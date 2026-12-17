package com.opencloudgaming.opennow

import android.content.Context
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The guest's original fixed pad, always offered next to the game's own gamepad profiles. */
internal const val DUO_GUEST_CLASSIC_PAD_ID = "duo_classic_pad"

/**
 * Presets of the host's game the guest can use. Keyboard presets need the host's permission for the
 * guest's keyboard and mouse ("Permitir teclado y ratón"); without it only gamepad presets show.
 */
internal fun duoGuestTouchPresets(
    gameTitle: String?,
    remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value,
    allowKeyboard: Boolean = false,
): List<TouchControlPreset> {
    val profile = curatedGameTouchProfileForTitle(gameTitle, remote) ?: return emptyList()
    return (listOf(profile.primaryPreset) + profile.alternatePresets)
        .filter { allowKeyboard || !it.controls.keyboardModeEnabled }
}

internal fun duoGuestHasKeyboardPresets(
    gameTitle: String?,
    remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value,
): Boolean {
    val profile = curatedGameTouchProfileForTitle(gameTitle, remote) ?: return false
    return (listOf(profile.primaryPreset) + profile.alternatePresets).any { it.controls.keyboardModeEnabled }
}

/** A saved choice wins while it still exists; otherwise the game's first gamepad profile. */
internal fun duoGuestSelectedPresetId(options: List<TouchControlPreset>, saved: String?): String = when {
    saved == DUO_GUEST_CLASSIC_PAD_ID -> DUO_GUEST_CLASSIC_PAD_ID
    saved != null && options.any { it.id == saved } -> saved
    else -> options.firstOrNull()?.id ?: DUO_GUEST_CLASSIC_PAD_ID
}

/** Per-game choice of the guest's touch profile, kept on the guest phone. */
internal object DuoGuestTouchChoiceStore {
    private const val PREFS = "duo_guest_touch_choice"

    private fun key(gameTitle: String) = gameTitle.trim().lowercase().ifBlank { "_" }

    fun load(context: Context, gameTitle: String): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(gameTitle), null)

    fun save(context: Context, gameTitle: String, presetId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key(gameTitle), presetId).apply()
    }
}

/** Where the guest's keyboard and mouse go (the Duo guest client). */
internal interface DuoGuestKbmSink {
    fun sendKey(virtualKey: Int, modifiers: Int, pressed: Boolean)
    fun sendMouseMove(dx: Int, dy: Int): Boolean
    fun sendMouseButton(button: Int, pressed: Boolean): Boolean
    fun sendMouseWheel(delta: Int)
}

/**
 * Android key codes held by touch buttons or a physical keyboard, sent as Windows virtual keys.
 * A key stays down while any source holds it, as in solo play.
 */
internal class DuoGuestKeyboardState(private val sink: DuoGuestKbmSink) {
    private val sources = mutableMapOf<Int, MutableSet<String>>()

    fun set(keyCode: Int, sourceId: String, pressed: Boolean) {
        val payload = InputEncoder.mapKeyboardPayload(keyCode, unicode = 0, scanCode = 0) ?: return
        val held = sources.getOrPut(keyCode) { mutableSetOf() }
        val wasDown = held.isNotEmpty()
        if (pressed) held.add(sourceId) else held.remove(sourceId)
        if (held.isEmpty()) sources.remove(keyCode)
        val isDown = held.isNotEmpty()
        if (wasDown == isDown) return
        sink.sendKey(payload.keycode, keyboardModifierMaskForKeys(sources.keys), isDown)
    }

    fun releaseAll() {
        val held = sources.keys.toList()
        sources.clear()
        held.forEach { keyCode ->
            InputEncoder.mapKeyboardPayload(keyCode, unicode = 0, scanCode = 0)?.let { sink.sendKey(it.keycode, 0, false) }
        }
    }
}

/** Mouse buttons held by touch sources; a button is down while any source holds it. */
internal class DuoGuestMouseButtons(private val sink: DuoGuestKbmSink) {
    private val sources = mutableMapOf<Int, MutableSet<String>>()

    fun set(button: Int, sourceId: String, pressed: Boolean): Boolean {
        if (button !in 1..3) return false
        val held = sources.getOrPut(button) { mutableSetOf() }
        val wasDown = held.isNotEmpty()
        if (pressed) held.add(sourceId) else held.remove(sourceId)
        if (held.isEmpty()) sources.remove(button)
        val isDown = held.isNotEmpty()
        if (wasDown == isDown) return true
        return sink.sendMouseButton(button, isDown)
    }

    fun releaseAll() {
        val held = sources.keys.toList()
        sources.clear()
        held.forEach { sink.sendMouseButton(it, false) }
    }
}

/** Touch mouse of the shared overlay (camera drags, taps, wheel) sent to the host as relative mouse. */
internal class DuoGuestTouchMouseOutput(
    private val sink: DuoGuestKbmSink,
    private val buttons: DuoGuestMouseButtons,
    private val scope: kotlinx.coroutines.CoroutineScope,
) : TouchMouseOutput {
    override val settings: StreamSettings = StreamSettings()
    override fun setTouchMouseButton(pressed: Boolean): Boolean = buttons.set(1, "touch-mouse-pad", pressed)
    override fun setDirectClickMouseButton(pressed: Boolean): Boolean = buttons.set(1, "touch-mouse-pad", pressed)
    // Direct click needs absolute positions, which Duo does not carry.
    override fun sendDirectClickMousePosition(position: AbsoluteMousePosition): Boolean = false
    override fun sendDirectClickMouseClick(position: AbsoluteMousePosition) = sendTouchMouseClick()
    override fun sendRawMouseMove(dx: Int, dy: Int): Boolean = sink.sendMouseMove(dx, dy)
    override fun sendTouchMouseClick() = click(1)
    override fun sendTouchMouseRightClick() = click(3)
    override fun sendTouchMouseWheel(delta: Int) = sink.sendMouseWheel(delta)

    private fun click(button: Int) {
        val sourceId = "touch-mouse-click-$button-${System.nanoTime()}"
        scope.launch {
            try {
                if (buttons.set(button, sourceId, true)) kotlinx.coroutines.delay(60L)
            } finally {
                buttons.set(button, sourceId, false)
            }
        }
    }
}

/**
 * Turns the shared touch overlay's calls into the guest's gamepad snapshot, and its keyboard and
 * mouse buttons into keyboard/mouse input for the host. Each button stays down while any on-screen
 * source holds it, as in solo play.
 */
internal class DuoGuestTouchInput(
    private val keyboard: DuoGuestKeyboardState? = null,
    private val mouseButtons: DuoGuestMouseButtons? = null,
    private val wheel: ((Int) -> Unit)? = null,
    private val onChange: (DuoGamepadSnapshot) -> Unit,
) : TouchOverlayInput {
    private val buttonSources = mutableMapOf<Int, MutableSet<String>>()
    private val leftTriggerSources = mutableSetOf<String>()
    private val rightTriggerSources = mutableSetOf<String>()
    private val leftStickSources = VirtualStickSourceState()
    private var leftStick = StickInput()
    private var rightStick = StickInput()

    var snapshot: DuoGamepadSnapshot = DuoGamepadSnapshot.Neutral
        private set

    private fun publish() {
        var mask = 0
        buttonSources.forEach { (button, sources) -> if (sources.isNotEmpty()) mask = mask or button }
        snapshot = DuoGamepadSnapshot(
            buttons = mask and 0xFFFF,
            leftTrigger = if (leftTriggerSources.isNotEmpty()) 255 else 0,
            rightTrigger = if (rightTriggerSources.isNotEmpty()) 255 else 0,
            leftStickX = axis(leftStick.x),
            leftStickY = axis(-leftStick.y),
            rightStickX = axis(rightStick.x),
            rightStickY = axis(-rightStick.y),
        )
        onChange(snapshot)
    }

    private fun axis(value: Float): Int = (virtualStickAxis(value) * 32767f).roundToInt()

    fun reset() {
        buttonSources.clear()
        leftTriggerSources.clear()
        rightTriggerSources.clear()
        leftStickSources.clear()
        leftStick = StickInput()
        rightStick = StickInput()
        keyboard?.releaseAll()
        mouseButtons?.releaseAll()
        publish()
    }

    override fun setVirtualButton(buttonMask: Int, pressed: Boolean) =
        setVirtualButtonFromSource(buttonMask, "primary-$buttonMask", pressed)

    override fun setVirtualButtonFromSource(buttonMask: Int, sourceId: String, pressed: Boolean) {
        val sources = buttonSources.getOrPut(buttonMask) { mutableSetOf() }
        val changed = if (pressed) sources.add(sourceId) else sources.remove(sourceId)
        if (changed) publish()
    }

    override fun setVirtualTrigger(left: Boolean, pressed: Boolean) =
        setVirtualTriggerFromSource(left, if (left) "primary-left" else "primary-right", pressed)

    override fun setVirtualTriggerFromSource(left: Boolean, sourceId: String, pressed: Boolean) {
        val sources = if (left) leftTriggerSources else rightTriggerSources
        val changed = if (pressed) sources.add(sourceId) else sources.remove(sourceId)
        if (changed) publish()
    }

    override fun setVirtualLeftStick(x: Float, y: Float) = setVirtualLeftStickFromSource("primary-left-stick", x, y)

    override fun setVirtualLeftStickFromSource(sourceId: String, x: Float, y: Float) {
        leftStick = leftStickSources.update(sourceId, virtualStickAxis(x), virtualStickAxis(y))
        publish()
    }

    override fun setVirtualRightStick(x: Float, y: Float) {
        rightStick = StickInput(virtualStickAxis(x), virtualStickAxis(y))
        publish()
    }

    override fun setVirtualKeyboardKeyFromSource(keyCode: Int, sourceId: String, pressed: Boolean) {
        keyboard?.set(keyCode, "touch-$sourceId", pressed)
    }

    override fun setVirtualMouseButtonFromSource(button: Int, sourceId: String, pressed: Boolean): Boolean =
        mouseButtons?.set(button, "touch-$sourceId", pressed) ?: false

    override fun sendVirtualMouseWheel(delta: Int) {
        wheel?.invoke(delta)
    }
}

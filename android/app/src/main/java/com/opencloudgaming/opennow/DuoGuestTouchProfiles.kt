package com.opencloudgaming.opennow

import android.content.Context
import kotlin.math.roundToInt

/** The guest's original fixed pad, always offered next to the game's own gamepad profiles. */
internal const val DUO_GUEST_CLASSIC_PAD_ID = "duo_classic_pad"

/**
 * Gamepad-mode presets of the host's game. The Android guest can only send gamepad input, so
 * keyboard presets are left out (they arrive with a guest keyboard bridge).
 */
internal fun duoGuestTouchPresets(
    gameTitle: String?,
    remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value,
): List<TouchControlPreset> {
    val profile = curatedGameTouchProfileForTitle(gameTitle, remote) ?: return emptyList()
    return (listOf(profile.primaryPreset) + profile.alternatePresets).filterNot { it.controls.keyboardModeEnabled }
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

/**
 * Turns the shared touch overlay's gamepad calls into the guest's gamepad snapshot. Each button
 * stays down while any on-screen source holds it, as in solo play.
 */
internal class DuoGuestTouchInput(private val onChange: (DuoGamepadSnapshot) -> Unit) : TouchOverlayInput {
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

    override fun setVirtualKeyboardKeyFromSource(keyCode: Int, sourceId: String, pressed: Boolean) = Unit

    override fun setVirtualMouseButtonFromSource(button: Int, sourceId: String, pressed: Boolean): Boolean = false
}

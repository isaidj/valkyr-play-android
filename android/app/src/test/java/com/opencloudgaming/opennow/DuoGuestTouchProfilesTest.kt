package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DuoGuestTouchProfilesTest {
    private fun remote(vararg presets: TouchControlPreset) = listOf(
        RemoteGameTouchProfile(
            id = "valheim",
            titleMatchers = listOf("valheim"),
            presets = presets.map { RemoteTouchPreset(1, it) },
        ),
    )

    private val kbm = TouchControlPreset("valheim_kbm", "Valheim · Teclado", AndroidTouchSettings(keyboardModeEnabled = true))
    private val pad = TouchControlPreset("valheim_gamepad", "Valheim · Mando", AndroidTouchSettings(keyboardModeEnabled = false))

    @Test
    fun guestOffersOnlyGamepadPresetsOfTheHostGame() {
        val options = duoGuestTouchPresets("Valheim", remote(kbm, pad))
        assertEquals(listOf("valheim_gamepad"), options.map { it.id })
    }

    @Test
    fun keyboardPresetsShowWhenTheHostAllowsKeyboardAndMouse() {
        val options = duoGuestTouchPresets("Valheim", remote(kbm, pad), allowKeyboard = true)
        assertEquals(listOf("valheim_kbm", "valheim_gamepad"), options.map { it.id })
    }

    @Test
    fun guestWithoutMatchingGameGetsNoPresets() {
        assertTrue(duoGuestTouchPresets("Some Other Game", remote(kbm, pad)).isEmpty())
        assertTrue(duoGuestTouchPresets("", remote(kbm, pad)).isEmpty())
    }

    @Test
    fun guestKnowsWhenTheGameHasKeyboardOnlyProfiles() {
        assertTrue(duoGuestHasKeyboardPresets("Valheim", remote(kbm, pad)))
        assertFalse(duoGuestHasKeyboardPresets("Valheim", remote(pad)))
    }

    @Test
    fun defaultChoiceIsFirstGamepadPresetUnlessSavedChoiceStillExists() {
        val options = duoGuestTouchPresets("Valheim", remote(kbm, pad))
        assertEquals("valheim_gamepad", duoGuestSelectedPresetId(options, saved = null))
        assertEquals(DUO_GUEST_CLASSIC_PAD_ID, duoGuestSelectedPresetId(options, saved = DUO_GUEST_CLASSIC_PAD_ID))
        assertEquals("valheim_gamepad", duoGuestSelectedPresetId(options, saved = "gone_preset"))
        assertEquals(DUO_GUEST_CLASSIC_PAD_ID, duoGuestSelectedPresetId(emptyList(), saved = null))
    }

    private class Recorder {
        var last: DuoGamepadSnapshot = DuoGamepadSnapshot.Neutral
        val input = DuoGuestTouchInput { last = it }
    }

    @Test
    fun buttonsStayPressedWhileAnySourceHoldsThem() {
        val r = Recorder()
        r.input.setVirtualButtonFromSource(GamepadButtonMapping.B, "face", true)
        r.input.setVirtualButtonFromSource(GamepadButtonMapping.B, "extra1", true)
        r.input.setVirtualButtonFromSource(GamepadButtonMapping.B, "face", false)
        assertEquals(GamepadButtonMapping.B, r.last.buttons and GamepadButtonMapping.B)
        r.input.setVirtualButtonFromSource(GamepadButtonMapping.B, "extra1", false)
        assertEquals(0, r.last.buttons)
    }

    @Test
    fun comboOfTriggerAndButtonReachesTheSnapshot() {
        val r = Recorder()
        r.input.setVirtualTriggerFromSource(true, "extra1", true)
        r.input.setVirtualButtonFromSource(GamepadButtonMapping.B, "extra1", true)
        assertEquals(255, r.last.leftTrigger)
        assertEquals(GamepadButtonMapping.B, r.last.buttons)
        r.input.setVirtualTriggerFromSource(true, "extra1", false)
        assertEquals(0, r.last.leftTrigger)
    }

    @Test
    fun touchStickDownIsNegativeOnTheWire() {
        val r = Recorder()
        r.input.setVirtualLeftStick(1f, 1f)
        assertEquals(32767, r.last.leftStickX)
        assertEquals(-32767, r.last.leftStickY)
        r.input.setVirtualRightStick(0f, -1f)
        assertEquals(32767, r.last.rightStickY)
        r.input.setVirtualLeftStick(0f, 0f)
        assertEquals(0, r.last.leftStickX)
    }

    @Test
    fun keyboardAndMouseWithoutASinkAreIgnored() {
        val r = Recorder()
        r.input.setVirtualKeyboardKeyFromSource(62, "kb", true)
        assertFalse(r.input.setVirtualMouseButtonFromSource(1, "kb", true))
        assertEquals(DuoGamepadSnapshot.Neutral, r.last)
    }

    private class KbmRecorder : DuoGuestKbmSink {
        val keys = mutableListOf<Triple<Int, Int, Boolean>>()
        val buttons = mutableListOf<Pair<Int, Boolean>>()
        val wheel = mutableListOf<Int>()
        override fun sendKey(virtualKey: Int, modifiers: Int, pressed: Boolean) { keys += Triple(virtualKey, modifiers, pressed) }
        override fun sendMouseMove(dx: Int, dy: Int) = true
        override fun sendMouseButton(button: Int, pressed: Boolean): Boolean { buttons += button to pressed; return true }
        override fun sendMouseWheel(delta: Int) { wheel += delta }
    }

    @Test
    fun profileKeysAndMouseButtonsReachTheHostAsWindowsKeys() {
        val sink = KbmRecorder()
        val keyboard = DuoGuestKeyboardState(sink)
        val mouse = DuoGuestMouseButtons(sink)
        val input = DuoGuestTouchInput(keyboard, mouse, { sink.sendMouseWheel(it) }) {}
        // W from two buttons: one press, one release.
        input.setVirtualKeyboardKeyFromSource(android.view.KeyEvent.KEYCODE_W, "walk", true)
        input.setVirtualKeyboardKeyFromSource(android.view.KeyEvent.KEYCODE_W, "sprint", true)
        input.setVirtualKeyboardKeyFromSource(android.view.KeyEvent.KEYCODE_W, "walk", false)
        assertEquals(listOf(Triple(0x57, 0, true)), sink.keys)
        // Shift held: the next key carries the shift modifier.
        input.setVirtualKeyboardKeyFromSource(android.view.KeyEvent.KEYCODE_SHIFT_LEFT, "run", true)
        input.setVirtualKeyboardKeyFromSource(android.view.KeyEvent.KEYCODE_E, "use", true)
        assertEquals(0x01, sink.keys.last().second and 0x01)
        assertTrue(input.setVirtualMouseButtonFromSource(3, "aim", true))
        input.sendVirtualMouseWheel(120)
        assertEquals(listOf(120), sink.wheel)
        // Switching profiles lets go of everything still held.
        input.reset()
        assertTrue(sink.keys.contains(Triple(0x57, 0, false)))
        assertTrue(sink.keys.any { it.first == 0x45 && !it.third })
        assertEquals(3 to false, sink.buttons.last())
    }

    @Test
    fun resetReleasesEverything() {
        val r = Recorder()
        r.input.setVirtualButton(GamepadButtonMapping.A, true)
        r.input.setVirtualTrigger(false, true)
        r.input.setVirtualLeftStick(0.5f, 0f)
        r.input.reset()
        assertEquals(DuoGamepadSnapshot.Neutral, r.last)
    }

    @Test
    fun titleLookupMatchesTheGameInfoLookup() {
        val remote = remote(pad)
        assertEquals("valheim", curatedGameTouchProfileForTitle("Valheim", remote)?.id)
        assertNull(curatedGameTouchProfileForTitle(null, remote))
    }
}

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
    fun keyboardAndMouseFromAProfileAreIgnored() {
        val r = Recorder()
        r.input.setVirtualKeyboardKeyFromSource(62, "kb", true)
        assertFalse(r.input.setVirtualMouseButtonFromSource(1, "kb", true))
        assertEquals(DuoGamepadSnapshot.Neutral, r.last)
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

package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StickSprintInputTest {
    private class Recorder {
        var last: DuoGamepadSnapshot = DuoGamepadSnapshot.Neutral
        val base = DuoGuestTouchInput { last = it }
        val input = StickSprintInput(base, touchExtraButtonBinding(TouchExtraButtonAction.LeftBumper))
        val running get() = last.buttons and GamepadButtonMapping.LEFT_SHOULDER != 0
    }

    // Overlay coordinates: y < 0 is up (forward).
    @Test
    fun fullForwardRuns() {
        val r = Recorder()
        r.input.setVirtualLeftStick(0f, -1f)
        assertTrue(r.running)
        assertEquals(32767, r.last.leftStickY)
    }

    @Test
    fun forwardDiagonalRuns() {
        val r = Recorder()
        r.input.setVirtualLeftStick(0.7f, -0.7f)
        assertTrue(r.running)
        r.input.setVirtualLeftStick(-0.7f, -0.7f)
        assertTrue(r.running)
    }

    @Test
    fun walkingSidewaysBackwardOrGentlyDoesNotRun() {
        val r = Recorder()
        r.input.setVirtualLeftStick(1f, 0f)
        assertFalse(r.running)
        r.input.setVirtualLeftStick(0f, 1f)
        assertFalse(r.running)
        r.input.setVirtualLeftStick(0f, -0.5f)
        assertFalse(r.running)
    }

    @Test
    fun hysteresisKeepsRunningJustBelowTheThreshold() {
        val r = Recorder()
        r.input.setVirtualLeftStick(0f, -1f)
        r.input.setVirtualLeftStick(0f, -0.8f)
        assertTrue(r.running)
        r.input.setVirtualLeftStick(0f, -0.6f)
        assertFalse(r.running)
    }

    @Test
    fun releasingTheStickStopsRunning() {
        val r = Recorder()
        r.input.setVirtualLeftStickFromSource("zone", 0f, -1f)
        assertTrue(r.running)
        r.input.setVirtualLeftStickFromSource("zone", 0f, 0f)
        assertFalse(r.running)
    }

    @Test
    fun runButtonHeldByAnotherSourceStaysHeld() {
        val r = Recorder()
        r.input.setVirtualButtonFromSource(GamepadButtonMapping.LEFT_SHOULDER, "lb-toggle", true)
        r.input.setVirtualLeftStick(0f, -1f)
        r.input.setVirtualLeftStick(0f, 0f)
        assertTrue(r.running)
    }

    @Test
    fun settingIsOffByDefaultAndRoundTripsThroughPresetJson() {
        assertEquals(TouchExtraButtonAction.None, AndroidTouchSettings().gamepadStickSprint)
        val preset = TouchControlPreset("p", "P", AndroidTouchSettings(gamepadStickSprint = TouchExtraButtonAction.LeftBumper))
        val back = importTouchPreset(exportTouchPresetJson(preset))!!
        assertEquals(TouchExtraButtonAction.LeftBumper, back.controls.gamepadStickSprint)
    }
}

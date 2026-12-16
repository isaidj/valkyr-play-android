package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StickSprintInputTest {
    private class Recorder {
        var last: DuoGamepadSnapshot = DuoGamepadSnapshot.Neutral
        val base = DuoGuestTouchInput { last = it }
        val lock = StickSprintLock(base, touchExtraButtonBinding(TouchExtraButtonAction.LeftBumper))
        val running get() = last.buttons and GamepadButtonMapping.LEFT_SHOULDER != 0
    }

    // Raw finger offset from the stick center in px; y < 0 is forward. The knob travels 100 px.
    private val ring = 100f

    @Test
    fun pushingHardInsideTheRingDoesNotRun() {
        val r = Recorder()
        r.lock.touchDown()
        assertFalse(r.lock.drag(0f, -100f, ring))
        assertFalse(r.lock.drag(0f, -200f, ring))
        assertFalse(r.running)
    }

    @Test
    fun fingerOutsideTheRingForwardRuns() {
        val r = Recorder()
        r.lock.touchDown()
        assertTrue(r.lock.drag(0f, -240f, ring))
        assertTrue(r.running)
    }

    @Test
    fun fingerOutsideTheRingOnAForwardDiagonalRuns() {
        val r = Recorder()
        r.lock.touchDown()
        assertTrue(r.lock.drag(170f, -170f, ring))
        r.lock.touchDown()
        assertTrue(r.lock.drag(-170f, -170f, ring))
    }

    @Test
    fun fingerOutsideTheRingSidewaysOrBackAlsoRuns() {
        val r = Recorder()
        r.lock.touchDown()
        assertTrue(r.lock.drag(300f, 0f, ring))
        r.lock.touchDown()
        assertTrue(r.lock.drag(0f, 300f, ring))
        assertTrue(r.running)
    }

    @Test
    fun runningBackwardLocksBackward() {
        val r = Recorder()
        r.lock.touchDown()
        r.lock.drag(0f, 250f, ring)
        assertTrue(r.lock.release())
        assertEquals(1f, r.lock.lockedDirection!!.second, 0.001f)
    }

    @Test
    fun comingBackInsideTheRingStopsRunning() {
        val r = Recorder()
        r.lock.touchDown()
        r.lock.drag(0f, -240f, ring)
        assertTrue(r.lock.drag(0f, -200f, ring))
        assertFalse(r.lock.drag(0f, -150f, ring))
        assertFalse(r.running)
    }

    @Test
    fun releasingOutsideTheRingLocksRunning() {
        val r = Recorder()
        r.lock.touchDown()
        r.lock.drag(0f, -240f, ring)
        assertTrue(r.lock.release())
        assertTrue(r.lock.locked)
        assertTrue(r.running)
    }

    @Test
    fun releasingInsideTheRingDoesNotLock() {
        val r = Recorder()
        r.lock.touchDown()
        r.lock.drag(0f, -100f, ring)
        assertFalse(r.lock.release())
        assertFalse(r.running)
    }

    @Test
    fun lockKeepsTheDirectionItWasReleasedIn() {
        val r = Recorder()
        r.lock.touchDown()
        r.lock.drag(-170f, -170f, ring)
        r.lock.release()
        val dir = r.lock.lockedDirection!!
        assertEquals(-0.7071f, dir.first, 0.001f)
        assertEquals(-0.7071f, dir.second, 0.001f)
    }

    @Test
    fun noDirectionWithoutALock() {
        val r = Recorder()
        r.lock.touchDown()
        r.lock.drag(0f, -100f, ring)
        r.lock.release()
        assertEquals(null, r.lock.lockedDirection)
    }

    @Test
    fun radialDpadPicksTheDirectionTheFingerLeansTo() {
        assertEquals(null, radialDpadDirection(5f, -5f, deadZone = 20f))
        assertEquals(RadialDpadDirection.Up, radialDpadDirection(10f, -60f, deadZone = 20f))
        assertEquals(RadialDpadDirection.Down, radialDpadDirection(-10f, 60f, deadZone = 20f))
        assertEquals(RadialDpadDirection.Left, radialDpadDirection(-60f, 20f, deadZone = 20f))
        assertEquals(RadialDpadDirection.Right, radialDpadDirection(60f, -20f, deadZone = 20f))
    }

    @Test
    fun actionArcLayoutIsOffByDefaultAndRoundTrips() {
        assertEquals(TouchGamepadLayout.Standard, AndroidTouchSettings().gamepadLayout)
        val preset = TouchControlPreset("p", "P", AndroidTouchSettings(gamepadLayout = TouchGamepadLayout.ActionArc))
        val back = importTouchPreset(exportTouchPresetJson(preset))!!
        assertEquals(TouchGamepadLayout.ActionArc, back.controls.gamepadLayout)
    }

    @Test
    fun touchingTheStickAgainCancelsTheLock() {
        val r = Recorder()
        r.lock.touchDown()
        r.lock.drag(0f, -240f, ring)
        r.lock.release()
        assertTrue(r.lock.touchDown())
        assertFalse(r.lock.locked)
        assertFalse(r.running)
    }

    @Test
    fun resetReleasesTheRunControl() {
        val r = Recorder()
        r.lock.touchDown()
        r.lock.drag(0f, -240f, ring)
        r.lock.release()
        r.lock.reset()
        assertFalse(r.lock.locked)
        assertFalse(r.running)
    }

    @Test
    fun runButtonHeldByAnotherSourceStaysHeld() {
        val r = Recorder()
        r.base.setVirtualButtonFromSource(GamepadButtonMapping.LEFT_SHOULDER, "lb-toggle", true)
        r.lock.touchDown()
        r.lock.drag(0f, -240f, ring)
        r.lock.drag(0f, 0f, ring)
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

package com.opencloudgaming.opennow

import kotlin.math.sqrt

private const val STICK_SPRINT_SOURCE = "stick-sprint"

/** The finger must leave the stick well behind: 2.2× the knob travel, past the drawn ring. */
internal const val SPRINT_LOCK_ARM_RING = 2.2f
private const val SPRINT_LOCK_DISARM_RING = 1.85f

/**
 * Two-thumb run for the left stick, the way mobile shooters do it: drag the finger out past the
 * stick's ring, in any direction, and the profile's run control is held. Let go out there and
 * running locks, the stick staying pushed that way with no thumb on it. Touching the stick again
 * cancels the lock. A hard push inside the ring only walks.
 */
internal class StickSprintLock(
    private val client: TouchOverlayInput,
    private val binding: TouchExtraButtonBinding,
) {
    var locked = false
        private set
    var armed = false
        private set
    /** Unit direction (x, y; y < 0 forward) the stick keeps pushing while locked. */
    var lockedDirection: Pair<Float, Float>? = null
        private set
    private var held = false
    private var lastX = 0f
    private var lastY = 0f

    /** A finger touched the stick. Returns true when this touch cancelled a lock. */
    fun touchDown(): Boolean {
        val wasLocked = locked
        locked = false
        armed = false
        lockedDirection = null
        setHeld(false)
        return wasLocked
    }

    /** Raw finger offset from the stick center in px (y < 0 forward), before any clamping. */
    fun drag(dx: Float, dy: Float, knobTravel: Float): Boolean {
        if (knobTravel <= 0f || !dx.isFinite() || !dy.isFinite()) return armed
        val distance = sqrt(dx * dx + dy * dy)
        lastX = dx
        lastY = dy
        val ring = if (armed) SPRINT_LOCK_DISARM_RING else SPRINT_LOCK_ARM_RING
        armed = distance >= knobTravel * ring
        setHeld(armed)
        return armed
    }

    /** The finger left the stick. Returns true when running is now locked on. */
    fun release(): Boolean {
        locked = armed
        armed = false
        val distance = sqrt(lastX * lastX + lastY * lastY)
        lockedDirection = if (locked && distance > 0f) (lastX / distance) to (lastY / distance) else null
        setHeld(locked)
        return locked
    }

    fun reset() {
        locked = false
        armed = false
        lockedDirection = null
        setHeld(false)
    }

    private fun setHeld(next: Boolean) {
        if (next == held) return
        held = next
        binding.buttonMasks.forEach { client.setVirtualButtonFromSource(it, STICK_SPRINT_SOURCE, next) }
        if (binding.leftTrigger) client.setVirtualTriggerFromSource(true, STICK_SPRINT_SOURCE, next)
        if (binding.rightTrigger) client.setVirtualTriggerFromSource(false, STICK_SPRINT_SOURCE, next)
    }
}

internal enum class RadialDpadDirection(val mask: Int) {
    Up(GamepadButtonMapping.DPAD_UP),
    Down(GamepadButtonMapping.DPAD_DOWN),
    Left(GamepadButtonMapping.DPAD_LEFT),
    Right(GamepadButtonMapping.DPAD_RIGHT),
}

/** Which arrow of the radial d-pad a finger offset (y < 0 up) leans to, or null near the center. */
internal fun radialDpadDirection(dx: Float, dy: Float, deadZone: Float): RadialDpadDirection? {
    if (!dx.isFinite() || !dy.isFinite() || sqrt(dx * dx + dy * dy) < deadZone) return null
    return if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
        if (dx < 0f) RadialDpadDirection.Left else RadialDpadDirection.Right
    } else {
        if (dy < 0f) RadialDpadDirection.Up else RadialDpadDirection.Down
    }
}

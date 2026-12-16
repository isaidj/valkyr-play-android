package com.opencloudgaming.opennow

import kotlin.math.sqrt

private const val STICK_SPRINT_SOURCE = "stick-sprint"
private const val SPRINT_ON_MAGNITUDE = 0.9f
private const val SPRINT_OFF_MAGNITUDE = 0.7f
/** Forward share of the push: 0.5 lets diagonals up to ~60° off straight ahead run. */
private const val SPRINT_FORWARD_SHARE = 0.5f

/**
 * Whether the stick asks to run. Overlay coordinates: y < 0 is forward. Once running, the push may
 * relax a little before it stops, so the edge of the threshold does not flicker.
 */
internal fun stickSprintEngaged(x: Float, y: Float, wasRunning: Boolean): Boolean {
    val magnitude = sqrt(x * x + y * y)
    if (magnitude <= 0f) return false
    val forward = -y / magnitude
    val needed = if (wasRunning) SPRINT_OFF_MAGNITUDE else SPRINT_ON_MAGNITUDE
    return magnitude >= needed && forward >= SPRINT_FORWARD_SHARE
}

/** Holds the profile's run control while the left stick is pushed past the run threshold. */
internal class StickSprintInput(
    private val delegate: TouchOverlayInput,
    private val binding: TouchExtraButtonBinding,
) : TouchOverlayInput by delegate {
    private val stickSources = VirtualStickSourceState()
    private var running = false

    override fun setVirtualLeftStick(x: Float, y: Float) = setVirtualLeftStickFromSource("primary-left-stick", x, y)

    override fun setVirtualLeftStickFromSource(sourceId: String, x: Float, y: Float) {
        delegate.setVirtualLeftStickFromSource(sourceId, x, y)
        val stick = stickSources.update(sourceId, virtualStickAxis(x), virtualStickAxis(y))
        val next = stickSprintEngaged(stick.x, stick.y, running)
        if (next == running) return
        running = next
        binding.buttonMasks.forEach { delegate.setVirtualButtonFromSource(it, STICK_SPRINT_SOURCE, next) }
        if (binding.leftTrigger) delegate.setVirtualTriggerFromSource(true, STICK_SPRINT_SOURCE, next)
        if (binding.rightTrigger) delegate.setVirtualTriggerFromSource(false, STICK_SPRINT_SOURCE, next)
    }
}

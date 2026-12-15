package com.opencloudgaming.opennow

internal enum class SurfacePresentationMode {
    Immediate,
    AdaptiveCadence,
    MediaCadence,
}

internal fun StreamVsyncMode.toSurfacePresentationMode(directJavaDecode: Boolean): SurfacePresentationMode =
    when (this) {
        StreamVsyncMode.Off -> SurfacePresentationMode.Immediate
        StreamVsyncMode.On -> SurfacePresentationMode.MediaCadence
        StreamVsyncMode.Adaptive ->
            if (directJavaDecode) SurfacePresentationMode.AdaptiveCadence
            else SurfacePresentationMode.Immediate
    }

/** WebRTC paces its sink callbacks; a direct NVST decoder needs its own bounded media clock. */
internal class SurfacePresentationClock(
    fps: Int,
    private val mode: SurfacePresentationMode = SurfacePresentationMode.MediaCadence,
) {
    private val frameNs = 1_000_000_000L / fps.coerceAtLeast(1)
    private val adaptiveHeadroomNs = (frameNs / 2L).coerceAtLeast(1L)
    private var mediaAnchorNs = 0L
    private var localAnchorNs = 0L
    private var lastMediaNs: Long? = null
    private var lastScheduledNs: Long = Long.MIN_VALUE

    fun next(mediaNs: Long, nowNs: Long): Long {
        if (mode == SurfacePresentationMode.Immediate) return nowNs
        val previous = lastMediaNs
        val target = localAnchorNs + (mediaNs - mediaAnchorNs)
        val reset = previous == null || mediaNs <= previous || target < nowNs
        lastMediaNs = mediaNs

        if (mode == SurfacePresentationMode.AdaptiveCadence) {
            // Adaptive VSync: smooth low-headroom cadence while frames arrive on time,
            // and immediate present (nowNs) on late frames so missed VBlanks never stall an extra frame.
            if (reset) {
                mediaAnchorNs = mediaNs
                val lateFrame = previous != null && mediaNs > previous && target < nowNs
                val scheduled = if (lateFrame) nowNs else nowNs + adaptiveHeadroomNs
                localAnchorNs = scheduled
                lastScheduledNs = maxOf(scheduled, lastScheduledNs)
                return lastScheduledNs
            }
            val horizon = nowNs + frameNs
            val bounded = if (target > horizon) {
                mediaAnchorNs = mediaNs
                localAnchorNs = horizon
                horizon
            } else {
                target
            }
            lastScheduledNs = maxOf(bounded, lastScheduledNs)
            return lastScheduledNs
        }

        // Strict MediaCadence (VSync On): one frame of headroom absorbs callback jitter.
        if (reset) {
            mediaAnchorNs = mediaNs
            localAnchorNs = nowNs + frameNs
            lastScheduledNs = localAnchorNs
            return localAnchorNs
        }
        if (target - nowNs > 2 * frameNs) {
            // A catch-up burst must not move presentation backwards from two frames ahead
            // to one frame ahead. Clamp the newest frame to the same bounded horizon,
            // allowing the Surface to replace stale scheduled output without sawtooth pacing.
            mediaAnchorNs = mediaNs
            localAnchorNs = nowNs + 2 * frameNs
            lastScheduledNs = localAnchorNs
            return localAnchorNs
        }
        lastScheduledNs = target
        return target
    }

    fun reset() {
        lastMediaNs = null
        lastScheduledNs = Long.MIN_VALUE
    }
}

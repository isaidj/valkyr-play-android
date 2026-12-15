package android.os
// Test stub: only the clock the encoder reads. Timestamps are excluded from the comparison.
object SystemClock {
    @JvmStatic fun elapsedRealtimeNanos(): Long = System.nanoTime()
    @JvmStatic fun elapsedRealtime(): Long = System.nanoTime() / 1_000_000
    @JvmStatic fun uptimeMillis(): Long = System.nanoTime() / 1_000_000
}

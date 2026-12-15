package com.opencloudgaming.opennow

import androidx.annotation.Keep

/**
 * Valkyr Play's Rust streaming engine (beta), built from the crates shared with the desktop app.
 * Loading never throws: a phone without the library simply reports the engine as unavailable
 * and keeps using the classic engine.
 */
internal object RustEngine {
    val available: Boolean by lazy {
        try {
            System.loadLibrary("opennow_engine")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** JSON with engine version and the desktop commit it was built from, or null if unavailable. */
    fun info(): String? = if (available) runCatching { RustEngineBridge.engineInfo() }.getOrNull() else null
}

@Keep
internal object RustEngineBridge {
    @JvmStatic external fun engineInfo(): String?
}

/** Which streaming engine runs the session. Unknown or missing values mean [Classic]. */
internal enum class StreamEngine(val wire: String) {
    Classic("classic"),
    Rust("rust"),
    ;

    companion object {
        fun fromWire(raw: String?): StreamEngine = entries.firstOrNull { it.wire == raw } ?: Classic
    }
}

internal val StreamSettings.engine: StreamEngine get() = StreamEngine.fromWire(streamEngine)

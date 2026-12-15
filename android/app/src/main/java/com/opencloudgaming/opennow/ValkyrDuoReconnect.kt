package com.opencloudgaming.opennow

import android.content.Context

/** The last Valkyr Duo room this guest joined, so leaving by mistake is one tap to undo. */
internal data class LastDuoSession(
    val roomCode: String,
    val relayUrl: String,
    val hostName: String,
    val savedAtMs: Long,
) {
    fun isFresh(nowMs: Long): Boolean =
        roomCode.isNotBlank() && relayUrl.isNotBlank() && nowMs - savedAtMs in 0..MAX_AGE_MS

    companion object {
        /** Rooms live as long as the host keeps Duo open; after half a day the code is surely stale. */
        const val MAX_AGE_MS: Long = 12L * 60 * 60 * 1000
    }
}

internal object LastDuoSessionStore {
    private const val PREFS = "valkyr_duo_guest"

    fun load(context: Context): LastDuoSession? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val code = p.getString("room", null) ?: return null
        return LastDuoSession(
            roomCode = code,
            relayUrl = p.getString("relay", "").orEmpty(),
            hostName = p.getString("host", "").orEmpty(),
            savedAtMs = p.getLong("savedAt", 0L),
        )
    }

    fun save(context: Context, session: LastDuoSession) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("room", session.roomCode)
            .putString("relay", session.relayUrl)
            .putString("host", session.hostName)
            .putLong("savedAt", session.savedAtMs)
            .apply()
    }
}

/** Automatic reconnection after an unexpected drop (Wi-Fi blip, app switch): ~30 s of retries. */
internal const val DUO_RECONNECT_ATTEMPTS = 8
internal const val DUO_RECONNECT_INTERVAL_MS = 4_000L

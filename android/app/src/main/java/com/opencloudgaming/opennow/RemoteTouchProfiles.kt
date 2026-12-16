package com.opencloudgaming.opennow

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

internal const val REMOTE_TOUCH_PROFILES_URL =
    "https://raw.githubusercontent.com/isaidj/valkyr-play-android/updates/touch-profiles.json"
internal const val MAX_REMOTE_TOUCH_PROFILES_BYTES = 512 * 1024
private const val REMOTE_TOUCH_PROFILES_FORMAT = "valkyr-touch-profiles"

internal data class RemoteTouchPreset(val revision: Int, val preset: TouchControlPreset)

internal data class RemoteGameTouchProfile(
    val id: String,
    val titleMatchers: List<String>,
    val presets: List<RemoteTouchPreset>,
)

private val remoteProfilesJson = Json { ignoreUnknownKeys = true }

/**
 * Parses touch-profiles.json. Returns null when the file as a whole is unusable (so the caller keeps
 * its last good copy); individual broken presets or profiles are skipped. Each preset uses the
 * existing `opennow-touch` share format, with its stable id and revision next to it.
 */
internal fun parseRemoteTouchProfiles(text: String): List<RemoteGameTouchProfile>? {
    if (text.isBlank() || text.length > MAX_REMOTE_TOUCH_PROFILES_BYTES) return null
    val root = runCatching { remoteProfilesJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
    if (root["format"]?.jsonPrimitive?.contentOrNull != REMOTE_TOUCH_PROFILES_FORMAT) return null
    if (root["version"]?.jsonPrimitive?.intOrNull != 1) return null
    val profiles = root["profiles"] as? JsonArray ?: return null
    return profiles.mapNotNull { element ->
        val profile = element as? JsonObject ?: return@mapNotNull null
        val id = profile.string("id")?.takeIf(::isValidRemoteId) ?: return@mapNotNull null
        val matchers = (profile["titleMatchers"] as? JsonArray).orEmpty()
            .mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull()?.trim()?.lowercase() }
            .filter { it.length in 3..80 }
        val presets = (profile["presets"] as? JsonArray).orEmpty().mapNotNull { entry ->
            val item = entry as? JsonObject ?: return@mapNotNull null
            val presetId = item.string("id")?.takeIf(::isValidRemoteId) ?: return@mapNotNull null
            val revision = runCatching { item["revision"]?.jsonPrimitive?.intOrNull }.getOrNull() ?: 1
            val preset = item["preset"]?.let { importTouchPreset(it.toString()) } ?: return@mapNotNull null
            RemoteTouchPreset(revision.coerceAtLeast(1), preset.copy(id = presetId))
        }.distinctBy { it.preset.id }
        RemoteGameTouchProfile(id, matchers, presets).takeIf { matchers.isNotEmpty() && presets.isNotEmpty() }
    }.distinctBy { it.id }
}

private fun JsonObject.string(key: String): String? =
    runCatching { this[key]?.jsonPrimitive?.contentOrNull?.trim() }.getOrNull()

private fun isValidRemoteId(id: String): Boolean =
    id.length in 1..64 && id.all { it.isLetterOrDigit() || it == '_' || it == '-' }

internal sealed interface RemoteTouchRefreshResult {
    data class Updated(val profileCount: Int) : RemoteTouchRefreshResult
    data object Unchanged : RemoteTouchRefreshResult
    data object Failed : RemoteTouchRefreshResult
}

/**
 * Per-game touch layouts published on the `updates` branch, so layouts can be added or tuned by
 * editing one JSON file instead of shipping an app build. The last valid copy is cached for
 * offline starts; a broken upload never replaces it.
 */
internal object RemoteTouchProfiles {
    private const val PREFS = "remote_touch_profiles"
    private const val KEY_BODY = "body"

    private val _profiles = MutableStateFlow<List<RemoteGameTouchProfile>>(emptyList())
    val profiles: StateFlow<List<RemoteGameTouchProfile>> = _profiles.asStateFlow()
    @Volatile private var loadedCache = false

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadCached(context: Context) {
        if (loadedCache) return
        loadedCache = true
        val cached = prefs(context).getString(KEY_BODY, null)?.let(::parseRemoteTouchProfiles)
        if (cached != null && _profiles.value.isEmpty()) _profiles.value = cached
    }

    /** [bypassCache] skips GitHub's ~5 minute CDN cache so a just-saved edit shows up at once. */
    suspend fun refresh(context: Context, bypassCache: Boolean = false): RemoteTouchRefreshResult {
        loadCached(context)
        val body = withContext(Dispatchers.IO) {
            runCatching {
                val url = if (bypassCache) "$REMOTE_TOUCH_PROFILES_URL?t=${System.currentTimeMillis()}" else REMOTE_TOUCH_PROFILES_URL
                val request = Request.Builder().url(url)
                    .apply { if (bypassCache) cacheControl(CacheControl.FORCE_NETWORK) }
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        } ?: return RemoteTouchRefreshResult.Failed
        val parsed = parseRemoteTouchProfiles(body) ?: return RemoteTouchRefreshResult.Failed
        if (parsed == _profiles.value) return RemoteTouchRefreshResult.Unchanged
        _profiles.value = parsed
        prefs(context).edit().putString(KEY_BODY, body).apply()
        return RemoteTouchRefreshResult.Updated(parsed.size)
    }
}

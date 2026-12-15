package com.opencloudgaming.opennow

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Which Valkyr Duo relay to use, without hardcoding it in the app:
 * 1. an address the user typed by hand (manual override),
 * 2. otherwise the relay published in client-config.json (changeable without app releases),
 * 3. otherwise the last relay that worked (cached for offline starts).
 */
internal object ValkyrDuoRemoteConfig {
    const val CONFIG_URL = "https://raw.githubusercontent.com/isaidj/valkyr-duo-relay/main/client-config.json"
    private const val PREFS = "valkyr_duo_remote_config"
    private const val KEY_REMOTE = "remote_relay"
    private const val KEY_MANUAL = "manual_relay"

    private val _remoteRelay = MutableStateFlow("")
    val remoteRelay: StateFlow<String> = _remoteRelay.asStateFlow()
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun manualRelay(context: Context): String = prefs(context).getString(KEY_MANUAL, "").orEmpty()

    /** Called when the user edits the relay field; blank clears the override. */
    fun setManualRelay(context: Context, url: String) {
        prefs(context).edit().putString(KEY_MANUAL, url.trim()).apply()
    }

    fun effectiveRelay(context: Context, lastUsed: String): String =
        manualRelay(context).ifBlank { _remoteRelay.value.ifBlank { prefs(context).getString(KEY_REMOTE, "").orEmpty() } }
            .ifBlank { lastUsed.trim() }

    suspend fun refresh(context: Context) {
        if (_remoteRelay.value.isEmpty()) {
            _remoteRelay.value = prefs(context).getString(KEY_REMOTE, "").orEmpty()
        }
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(Request.Builder().url(CONFIG_URL).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string() ?: return@use null
                    ValkyrDuoProtocol.parseJsonObject(body)?.get("relayUrl")?.jsonPrimitive?.content?.trim()
                }
            }.getOrNull()
        }
        if (!fetched.isNullOrBlank() && (fetched.startsWith("https://") || fetched.startsWith("http://"))) {
            _remoteRelay.value = fetched
            prefs(context).edit().putString(KEY_REMOTE, fetched).apply()
        }
    }
}

package com.opencloudgaming.opennow

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Valkyr Duo dice ("who plays?"): the engine's referee (opennow-duo `dice.rs`) sends `dice` events,
 * the 3D dice page in `assets/duo-dice` shows them. One session per Duo client (host or guest).
 */
internal class DuoDiceSession {
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible

    private val lock = Any()
    private val pending = ArrayDeque<String>()
    private var sink: ((String) -> Unit)? = null
    private var pageReady = false

    /** A `dice` event from the engine (any thread). */
    fun onEngineEvent(event: JsonObject) {
        when (event["action"]?.jsonPrimitive?.contentOrNull) {
            "open" -> _visible.value = true
            "close" -> _visible.value = false
        }
        val json = event.toString()
        val deliver = synchronized(lock) {
            if (pageReady && sink != null) sink else {
                if (event["action"]?.jsonPrimitive?.contentOrNull == "open") pending.clear()
                pending.addLast(json)
                while (pending.size > 16) pending.removeFirst()
                null
            }
        }
        deliver?.invoke(json)
    }

    fun attach(deliver: (String) -> Unit) = synchronized(lock) {
        sink = deliver
        pageReady = false
    }

    /** The page loaded its script: replay what arrived meanwhile. */
    fun pageReady() {
        val (deliver, queued) = synchronized(lock) {
            pageReady = true
            val q = pending.toList()
            pending.clear()
            sink to q
        }
        queued.forEach { deliver?.invoke(it) }
    }

    fun detach() = synchronized(lock) {
        sink = null
        pageReady = false
    }

    fun hideLocally() {
        _visible.value = false
    }

    fun reset() {
        hideLocally()
        synchronized(lock) { pending.clear() }
    }
}

/** Turns a page message (`{"op":...}`) into the engine's `dice` command, or null if not one. */
internal fun duoDiceCommandFromPage(text: String): String? {
    val msg = ValkyrDuoProtocol.parseJsonObject(text) ?: return null
    val op = msg["op"]?.jsonPrimitive?.contentOrNull ?: return null
    if (op !in setOf("open", "request", "throw", "close", "look")) return null
    return buildJsonObject {
        put("id", "dice")
        put("action", "dice")
        msg.forEach { (k, v) -> if (k != "action" && k != "id") put(k, v) }
    }.toString()
}

internal fun duoDicePageUrl(role: String, hostName: String, guestName: String, look: String = DuoDiceLook.DEFAULT): String =
    Uri.parse("file:///android_asset/duo-dice/index.html").buildUpon()
        .appendQueryParameter("duo", role)
        .appendQueryParameter("look", DuoDiceLook.sanitize(look))
        .appendQueryParameter("hn", hostName.take(24))
        .appendQueryParameter("gn", guestName.take(24))
        .build()
        .toString()

/**
 * Full-screen transparent dice table over the stream. [onCommand] receives engine commands
 * (`{"action":"dice","op":...}`) built from what the page posts.
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
internal fun DuoDiceOverlay(
    session: DuoDiceSession,
    role: String,
    hostName: String,
    guestName: String,
    onCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible by session.visible.collectAsState()
    if (!visible) return
    val context = LocalContext.current
    val url = remember(role, hostName, guestName) { duoDicePageUrl(role, hostName, guestName, DuoDiceLookStore.load(context)) }
    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                webViewRef[0] = this
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    // Only the bundled page: nothing navigates away from it.
                    override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = true
                }
                val view = this
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun post(text: String) {
                        val op = ValkyrDuoProtocol.parseJsonObject(text)?.get("op")?.jsonPrimitive?.contentOrNull
                        when (op) {
                            "ready" -> session.pageReady()
                            "close" -> {
                                session.hideLocally()
                                duoDiceCommandFromPage(text)?.let(onCommand)
                            }
                            else -> duoDiceCommandFromPage(text)?.let(onCommand)
                        }
                    }
                }, "ValkyrDiceBridge")
                session.attach { json ->
                    view.post { view.evaluateJavascript("window.valkyrDice&&window.valkyrDice.receive($json)", null) }
                }
                loadUrl(url)
            }
        },
    )
    DisposableEffect(session) {
        onDispose {
            session.detach()
            webViewRef[0]?.let { wv ->
                wv.removeJavascriptInterface("ValkyrDiceBridge")
                wv.destroy()
                webViewRef[0] = null
            }
        }
    }
}

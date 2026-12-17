package com.opencloudgaming.opennow

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The die each player picked in their Duo profile, as `skin.shape.faces` (ids of the dice page,
 * `assets/duo-dice`). It travels to the other player as the `look` dice message.
 */
internal object DuoDiceLook {
    const val DEFAULT = "marfil.redondo.puntos"

    val SKINS = linkedMapOf(
        "marfil" to "Marfil", "caramelo" to "Caramelo", "pastel" to "Pastel", "comic" to "Cómic",
        "oro" to "Oro", "acero" to "Acero", "obsidiana" to "Obsidiana", "sombra" to "Sombra",
        "oculto" to "Oculto", "calavera" to "Calavera", "runico" to "Rúnico", "galaxia" to "Galaxia",
        "neon" to "Neón", "lava" to "Lava", "hielo" to "Hielo", "gema" to "Gema", "mishu" to "Mishu",
    )
    private val SHAPES = setOf("redondo", "afilado", "gordito")
    private val FACES = setOf("puntos", "numeros")

    /** Unknown parts fall back to the default, so the page always gets a valid look. */
    fun sanitize(raw: String?): String {
        val parts = raw.orEmpty().split('.')
        val skin = parts.getOrNull(0)?.takeIf { it in SKINS } ?: "marfil"
        val shape = parts.getOrNull(1)?.takeIf { it in SHAPES } ?: "redondo"
        val faces = parts.getOrNull(2)?.takeIf { it in FACES } ?: "puntos"
        return "$skin.$shape.$faces"
    }

    /** `{"skin":..,"shape":..,"faces":..}` posted by the picker page. */
    fun fromJson(look: JsonObject?): String? {
        look ?: return null
        val part = { key: String -> look[key]?.jsonPrimitive?.contentOrNull.orEmpty() }
        return sanitize("${part("skin")}.${part("shape")}.${part("faces")}")
    }

    fun skinName(look: String): String = SKINS[sanitize(look).substringBefore('.')] ?: "Marfil"
}

internal object DuoDiceLookStore {
    private const val PREFS = "valkyr_duo_profile"
    private const val KEY = "dice_look"

    fun load(context: Context): String =
        DuoDiceLook.sanitize(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    fun save(context: Context, look: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, DuoDiceLook.sanitize(look)).apply()
    }
}

internal fun duoDicePickerUrl(look: String): String =
    Uri.parse("file:///android_asset/duo-dice/index.html").buildUpon()
        .appendQueryParameter("pick", "1")
        .appendQueryParameter("look", DuoDiceLook.sanitize(look))
        .build()
        .toString()

/** "🎲 Mi dado: Galaxia" in the Duo profile; opens the picker and saves the choice. */
@Composable
internal fun DuoDiceProfileButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var look by remember(context) { mutableStateOf(DuoDiceLookStore.load(context)) }
    var picking by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .clickable { picking = true }
            .semantics { contentDescription = "Elegir tu dado para decidir turnos" }
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Text(
            "🎲  Mi dado: ${DuoDiceLook.skinName(look)}  ·  cambiar",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (picking) {
        DuoDicePickerDialog(
            look = look,
            onDone = { picked ->
                look = picked
                DuoDiceLookStore.save(context, picked)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

/** Full-screen dice picker: the dice page's own panel with a live 3D preview. */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
internal fun DuoDicePickerDialog(look: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val url = remember { duoDicePickerUrl(look) }
    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    var current by remember { mutableStateOf(DuoDiceLook.sanitize(look)) }
    Dialog(
        onDismissRequest = { onDone(current) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    webViewRef[0] = this
                    // Fill the dialog from the first layout: a wrap-content WebView starts near 0 px tall.
                    layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = true
                    }
                    val view = this
                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun post(text: String) {
                            val msg = ValkyrDuoProtocol.parseJsonObject(text) ?: return
                            val picked = runCatching { msg["look"]?.jsonObject }.getOrNull()
                                ?.let(DuoDiceLook::fromJson)
                            when (msg["op"]?.jsonPrimitive?.contentOrNull) {
                                "pick" -> picked?.let { current = it }
                                "done" -> view.post { onDone(picked ?: current) }
                            }
                        }
                    }, "ValkyrDiceBridge")
                    loadUrl(url)
                }
            },
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            webViewRef[0]?.let { wv ->
                wv.removeJavascriptInterface("ValkyrDiceBridge")
                wv.destroy()
            }
            webViewRef[0] = null
        }
    }
}

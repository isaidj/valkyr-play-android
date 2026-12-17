package com.opencloudgaming.opennow

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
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
    /** Same groups as the dice page, in the same order. */
    val GROUPS = linkedMapOf(
        "Clásicos" to listOf("marfil", "caramelo", "pastel", "comic"),
        "Metales" to listOf("oro", "acero"),
        "Oscuros" to listOf("obsidiana", "sombra", "oculto", "calavera"),
        "Místicos" to listOf("runico", "galaxia", "neon"),
        "Elementos" to listOf("lava", "hielo", "gema"),
        "Mascotas" to listOf("mishu"),
    )
    val SHAPES = linkedMapOf("redondo" to "Redondeado", "afilado" to "Afilado", "gordito" to "Gordito")
    val FACES = linkedMapOf("puntos" to "Puntos", "numeros" to "Números")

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

    fun parts(look: String): Triple<String, String, String> {
        val (skin, shape, faces) = sanitize(look).split('.')
        return Triple(skin, shape, faces)
    }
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

internal fun duoDiceTryUrl(look: String): String =
    Uri.parse("file:///android_asset/duo-dice/index.html").buildUpon()
        .appendQueryParameter("try", "1")
        .appendQueryParameter("look", DuoDiceLook.sanitize(look))
        .build()
        .toString()

/** Pre-rendered picture of a die (`assets/duo-dice/thumbs`, made with the page's `?shot=1` mode). */
private object DuoDiceThumbs {
    private val cache = HashMap<String, ImageBitmap?>()

    fun get(context: Context, look: String): ImageBitmap? {
        val (skin, shape, faces) = DuoDiceLook.parts(look)
        val key = "dice_${skin}_${shape}_$faces"
        return cache.getOrPut(key) {
            runCatching {
                context.assets.open("duo-dice/thumbs/$key.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()
        }
    }
}

private val DicePanel = Color(0xFF111626)
private val DiceTile = Color(0xFF161C30)
private val DiceTileSelected = Color(0xFF1D2540)
private val DiceBorder = Color(0xFF2A3352)
private val DiceMuted = Color(0xFF98A2BD)
private val DiceGold = Color(0xFFFFD166)
private val DiceCrimson = Color(0xFFFF3B5C)

@Composable
private fun DieThumb(look: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(look) { DuoDiceThumbs.get(context, look) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap = bitmap, contentDescription = null, modifier = Modifier.fillMaxSize())
        } else {
            Text("🎲", fontSize = (size.value * 0.55f).sp)
        }
    }
}

/** "Mi dado" row in the Duo profile: picture of the die, its name, and a way to change it. */
@Composable
internal fun DuoDiceProfileButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var look by remember(context) { mutableStateOf(DuoDiceLookStore.load(context)) }
    var picking by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .clickable { picking = true }
            .semantics { contentDescription = "Mi dado: ${DuoDiceLook.skinName(look)}. Cambiar el dado para decidir turnos" }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DieThumb(look, 40.dp)
        Column(Modifier.weight(1f)) {
            Text("Mi dado", color = DiceMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(DuoDiceLook.skinName(look), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Text("Cambiar", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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

/**
 * Full-screen die picker, native: the dice available as pictures, shape and faces, and "Probar"
 * which opens the 3D table with only your die to throw it.
 */
@Composable
internal fun DuoDicePickerDialog(look: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val start = remember { DuoDiceLook.parts(look) }
    var skin by remember { mutableStateOf(start.first) }
    var shape by remember { mutableStateOf(start.second) }
    var faces by remember { mutableStateOf(start.third) }
    var trying by remember { mutableStateOf(false) }
    val current = "$skin.$shape.$faces"
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF171B2B), Color(0xFF090B11)))),
        ) {
            if (trying) {
                BackHandler { trying = false }
                DuoDiceTryView(look = current, onClose = { trying = false })
            } else {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Mi dado", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Con este dado decides a quién le toca", color = DiceMuted, fontSize = 13.sp)
                        }
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss)
                                .semantics { contentDescription = "Cerrar sin guardar" },
                            contentAlignment = Alignment.Center,
                        ) { Text("✕", color = DiceMuted, fontSize = 20.sp) }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 96.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            DicePreviewCard(
                                look = current,
                                name = DuoDiceLook.SKINS[skin] ?: "",
                                shape = shape,
                                faces = faces,
                                onShape = { shape = it },
                                onFaces = { faces = it },
                                onTry = { trying = true },
                            )
                        }
                        DuoDiceLook.GROUPS.forEach { (group, ids) ->
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    group,
                                    color = DiceMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 8.dp, start = 2.dp),
                                )
                            }
                            items(ids, key = { it }) { id ->
                                DiceSkinTile(
                                    look = "$id.$shape.$faces",
                                    name = DuoDiceLook.SKINS[id] ?: id,
                                    selected = id == skin,
                                    onClick = { skin = id },
                                )
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .height(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(DiceCrimson)
                            .clickable { onDone(current) }
                            .semantics { role = Role.Button },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Usar este dado", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DicePreviewCard(
    look: String,
    name: String,
    shape: String,
    faces: String,
    onShape: (String) -> Unit,
    onFaces: (String) -> Unit,
    onTry: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(DicePanel)
            .border(1.dp, DiceBorder, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            DieThumb(look, 112.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Box(
                    Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, DiceGold, RoundedCornerShape(20.dp))
                        .clickable(onClick = onTry)
                        .semantics { role = Role.Button; contentDescription = "Probar el dado en 3D" }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                ) {
                    Text("🎲  Probar en 3D", color = DiceGold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        DiceOptionRow("Forma", DuoDiceLook.SHAPES, shape, onShape)
        DiceOptionRow("Caras", DuoDiceLook.FACES, faces, onFaces)
    }
}

@Composable
private fun DiceOptionRow(label: String, options: Map<String, String>, selected: String, onPick: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = DiceMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (id, name) ->
                val on = id == selected
                Box(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (on) Color(0xFFF4F6FB) else Color.Transparent)
                        .border(1.dp, if (on) Color(0xFFF4F6FB) else DiceBorder, RoundedCornerShape(16.dp))
                        .clickable { onPick(id) }
                        .semantics { this.selected = on; role = Role.RadioButton }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(name, color = if (on) Color(0xFF0B0E17) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun DiceSkinTile(look: String, name: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) DiceTileSelected else DiceTile)
            .border(2.dp, if (selected) DiceGold else Color.Transparent, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .semantics { this.selected = selected; role = Role.RadioButton }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DieThumb(look, 64.dp)
        Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** The 3D table with only your die (`?try=1`); its "Volver" button comes back to the picker. */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
private fun DuoDiceTryView(look: String, onClose: () -> Unit) {
    val url = remember(look) { duoDiceTryUrl(look) }
    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                webViewRef[0] = this
                // Fill the screen from the first layout: a wrap-content WebView starts near 0 px tall.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(AndroidColor.parseColor("#0B0E17"))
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
                        if (msg["op"]?.jsonPrimitive?.contentOrNull == "close") view.post { onClose() }
                    }
                }, "ValkyrDiceBridge")
                loadUrl(url)
            }
        },
    )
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

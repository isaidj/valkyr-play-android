package com.opencloudgaming.opennow

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.delay
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import kotlin.math.hypot
import kotlin.math.roundToInt

private val ValkyrCrimson = Color(0xFFFF3B5C)
private val ValkyrViolet = Color(0xFF8B5CF6)
private val ValkyrCyan = Color(0xFF38BDF8)
private val ValkyrEmerald = Color(0xFF10B981)
private val ValkyrAmber = Color(0xFFF59E0B)
private val ValkyrObsidian = Color(0xFF090B11)
private val ValkyrCard = Color(0xEB111626)

private fun parseAccentColor(hex: String, fallback: Color = ValkyrEmerald): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(fallback)

private fun copyToClipboard(context: Context, label: String, text: String, toast: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}

private fun readClipboardText(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotBlank() }
}

private fun shareDuoInvite(context: Context, roomCode: String, inviteUrl: String, gameTitle: String) {
    val body = buildString {
        append("Únete a mi partida en Valkyr Duo")
        if (gameTitle.isNotBlank()) append(" ($gameTitle)")
        append("\nCódigo: $roomCode\n")
        append("Enlace: $inviteUrl")
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Valkyr Duo — Sala $roomCode")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Compartir invitación"))
    }
}

/**
 * Animated pulsing Laser Pointer Ping overlay shared by BOTH Android Host and Android Guest.
 */
@Composable
internal fun ValkyrDuoLaserCanvas(
    pings: List<DuoLaserPing>,
    modifier: Modifier = Modifier,
) {
    if (pings.isEmpty()) return
    var nowMs by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(pings.size) {
        while (true) {
            nowMs = android.os.SystemClock.elapsedRealtime()
            delay(32L)
        }
    }
    Box(modifier = modifier) {
        Canvas(Modifier.fillMaxSize()) {
            for (ping in pings) {
                val age = (nowMs - ping.createdAtMs).coerceIn(0L, 2_200L)
                val progress = age / 2_200f
                val alpha = (1f - progress).coerceIn(0f, 1f)
                val cx = ping.x * size.width
                val cy = ping.y * size.height
                val color = parseAccentColor(ping.colorHex, ValkyrCyan)
                val radius = (14.dp.toPx() + progress * 44.dp.toPx())
                drawCircle(
                    color = color.copy(alpha = alpha * 0.85f),
                    radius = radius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3.dp.toPx()),
                )
                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = 6.dp.toPx(),
                    center = Offset(cx, cy),
                )
            }
        }
    }
}

/**
 * Full-screen Android Guest experience for Valkyr Duo.
 * Works WITHOUT a GeForce NOW account! Accessible from the Home top bar, Login screen, or deep links.
 */
@Composable
internal fun ValkyrDuoGuestScreen(
    defaultRelayUrl: String,
    defaultNickname: String,
    initialCodeOrLink: String = "",
    onSavePreferences: (relayUrl: String, nickname: String) -> Unit,
    onExit: () -> Unit,
    /** Rust engine selected in Settings: join with the desktop guest inside the engine. */
    useRustEngine: Boolean = false,
) {
    val context = LocalContext.current
    val client = remember(context, useRustEngine) { ValkyrDuoGuestClient(context, useRustEngine) }
    val state by client.state.collectAsState()
    val stats by client.stats.collectAsState()
    var statsOpen by remember { mutableStateOf(false) }

    var codeOrLinkInput by remember(initialCodeOrLink) { mutableStateOf(initialCodeOrLink) }
    val remoteRelay by ValkyrDuoRemoteConfig.remoteRelay.collectAsState()
    LaunchedEffect(Unit) { ValkyrDuoRemoteConfig.refresh(context) }
    val resolvedRelay = remember(defaultRelayUrl, remoteRelay) { ValkyrDuoRemoteConfig.effectiveRelay(context, defaultRelayUrl) }
    var relayUrlInput by remember(resolvedRelay) { mutableStateOf(resolvedRelay) }
    // The name is asked up front (it used to hide under "Opciones") so the host sees who joins.
    var nicknameInput by remember(defaultNickname) {
        mutableStateOf(defaultNickname.takeUnless { it.isBlank() || it == "Invitado" || it == "Invitada" }.orEmpty())
    }
    var myAvatar by remember(context) { mutableStateOf(ValkyrDuoAvatarStore.load(context)) }
    var pickingAvatar by remember { mutableStateOf(false) }
    var controllerOnly by remember { mutableStateOf(false) }
    var optionsExpanded by remember { mutableStateOf(false) }
    var localHint by remember { mutableStateOf("") }
    var laserMode by remember { mutableStateOf(false) }
    var touchControlsVisible by remember { mutableStateOf(true) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }

    // Live touch + physical gamepad state merged cleanly on Android Guest
    var touchButtons by remember { mutableIntStateOf(0) }
    var touchLt by remember { mutableIntStateOf(0) }
    var touchRt by remember { mutableIntStateOf(0) }
    var touchLx by remember { mutableIntStateOf(0) }
    var touchLy by remember { mutableIntStateOf(0) }
    var touchRx by remember { mutableIntStateOf(0) }
    var touchRy by remember { mutableIntStateOf(0) }

    // Per-game touch profiles from touch-profiles.json; the guest can use the gamepad ones.
    val remoteTouchProfiles by RemoteTouchProfiles.profiles.collectAsState()
    LaunchedEffect(Unit) {
        RemoteTouchProfiles.loadCached(context)
        RemoteTouchProfiles.refresh(context, bypassCache = false)
    }
    val guestGameTitle = state.duo.gameTitle
    val guestKbmAllowed = state.duo.allowGuestKbMouse
    val guestTouchPresets = remember(guestGameTitle, remoteTouchProfiles, guestKbmAllowed) {
        duoGuestTouchPresets(guestGameTitle, remoteTouchProfiles, allowKeyboard = guestKbmAllowed)
    }
    val guestHasKeyboardPresets = remember(guestGameTitle, remoteTouchProfiles) {
        duoGuestHasKeyboardPresets(guestGameTitle, remoteTouchProfiles)
    }
    var guestSavedPresetId by remember(guestGameTitle) {
        mutableStateOf(DuoGuestTouchChoiceStore.load(context, guestGameTitle))
    }
    val guestSelectedPresetId = duoGuestSelectedPresetId(guestTouchPresets, guestSavedPresetId)
    val guestSelectedPreset = guestTouchPresets.firstOrNull { it.id == guestSelectedPresetId }
    val guestSelectedControls = remember(guestSelectedPreset) {
        guestSelectedPreset?.controls?.normalizedTouchControls()
    }
    var touchProfileMenuOpen by remember { mutableStateOf(false) }
    val guestTouchScope = rememberCoroutineScope()

    var physButtons by remember { mutableIntStateOf(0) }
    var physLt by remember { mutableIntStateOf(0) }
    var physRt by remember { mutableIntStateOf(0) }
    var physLx by remember { mutableIntStateOf(0) }
    var physLy by remember { mutableIntStateOf(0) }
    var physRx by remember { mutableIntStateOf(0) }
    var physRy by remember { mutableIntStateOf(0) }

    // Leaving by accident must be easy to undo: ask before leaving, remember the last room and
    // retry automatically when the connection drops without the guest choosing to leave.
    var confirmExit by remember { mutableStateOf(false) }
    var userLeft by remember { mutableStateOf(false) }
    var reconnecting by remember { mutableStateOf(false) }
    var wasConnected by remember { mutableStateOf(false) }
    var lastSession by remember(context) { mutableStateOf(LastDuoSessionStore.load(context)) }

    fun attemptJoin(rawInput: String) {
        localHint = ""
        if (nicknameInput.isBlank()) {
            localHint = "Escribe tu nombre para que tu anfitrión sepa quién entra."
            return
        }
        val parsed = ValkyrDuoProtocol.parseInviteOrCode(rawInput, relayUrlInput)
        val effectiveRelay = parsed.relayBaseUrl?.trim().orEmpty().ifBlank { relayUrlInput.trim() }
        if (parsed.roomCode.isBlank()) {
            localHint = "Escribe el código de 6 letras o pega el enlace de invitación."
            return
        }
        if (effectiveRelay.isBlank()) {
            codeOrLinkInput = parsed.roomCode
            localHint = "La primera vez pega el enlace completo que te compartieron o escanea el código QR."
            return
        }
        codeOrLinkInput = parsed.roomCode
        relayUrlInput = effectiveRelay
        onSavePreferences(effectiveRelay, nicknameInput.trim().ifBlank { "Invitado" })
        client.connect(
            relayUrl = effectiveRelay,
            roomCode = parsed.roomCode,
            nickname = nicknameInput.trim().ifBlank { "Invitado" },
            controllerOnly = controllerOnly,
            avatar = myAvatar,
        )
    }

    fun leaveSession() {
        userLeft = true
        reconnecting = false
        confirmExit = false
        client.disconnect()
    }

    fun rejoin(session: LastDuoSession) {
        relayUrlInput = session.relayUrl
        userLeft = false
        attemptJoin(session.roomCode)
    }

    // Remember the room once we are in it.
    LaunchedEffect(state.connected, state.duo.hostName) {
        if (state.connected && state.roomCode.isNotBlank() && state.relayBaseUrl.isNotBlank()) {
            val saved = LastDuoSession(state.roomCode, state.relayBaseUrl, state.duo.hostName, System.currentTimeMillis())
            LastDuoSessionStore.save(context, saved)
            lastSession = saved
            userLeft = false
            reconnecting = false
        }
    }

    // The connection dropped and the guest did not leave: try to get back in for ~30 s.
    LaunchedEffect(state.connected) {
        if (state.connected) {
            wasConnected = true
            return@LaunchedEffect
        }
        val session = lastSession
        if (!wasConnected || userLeft || session == null) return@LaunchedEffect
        wasConnected = false
        reconnecting = true
        for (attempt in 1..DUO_RECONNECT_ATTEMPTS) {
            if (userLeft || client.state.value.connected) break
            if (!client.state.value.connecting) rejoin(session)
            delay(DUO_RECONNECT_INTERVAL_MS)
        }
        reconnecting = false
    }

    // Auto-join if opened from a deep link or full invite URL
    LaunchedEffect(initialCodeOrLink) {
        if (initialCodeOrLink.isNotBlank()) {
            val parsed = ValkyrDuoProtocol.parseInviteOrCode(initialCodeOrLink, relayUrlInput)
            if (!parsed.relayBaseUrl.isNullOrBlank() && parsed.roomCode.isNotBlank()) {
                attemptJoin(initialCodeOrLink)
            }
        }
    }

    val qrScannerOptions = remember {
        GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
    }
    fun scanInviteQr() {
        runCatching {
            GmsBarcodeScanning
                .getClient(context.applicationContext, qrScannerOptions)
                .startScan()
        }.onSuccess { task ->
            task
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue?.trim().orEmpty()
                    if (raw.isNotBlank()) {
                        attemptJoin(raw)
                    }
                }
                .addOnFailureListener { err ->
                    localHint = err.message ?: "No se pudo abrir el escáner QR."
                }
        }.onFailure { err ->
            localHint = err.message ?: "El escáner QR no está disponible en este dispositivo."
        }
    }

    fun publishMergedGamepad() {
        val (lx, ly) = fuseDuoStickPair(physLx, physLy, touchLx, touchLy)
        val (rx, ry) = fuseDuoStickPair(physRx, physRy, touchRx, touchRy)
        client.sendGamepad(
            DuoGamepadSnapshot(
                buttons = (physButtons or touchButtons) and 0xFFFF,
                leftTrigger = maxOf(physLt, touchLt),
                rightTrigger = maxOf(physRt, touchRt),
                leftStickX = lx,
                leftStickY = ly,
                rightStickX = rx,
                rightStickY = ry,
            ),
        )
    }

    val guestKbmSink = remember(client) {
        object : DuoGuestKbmSink {
            override fun sendKey(virtualKey: Int, modifiers: Int, pressed: Boolean) = client.sendKey(virtualKey, modifiers, pressed)
            override fun sendMouseMove(dx: Int, dy: Int) = client.sendMouseMove(dx, dy)
            override fun sendMouseButton(button: Int, pressed: Boolean) = client.sendMouseButton(button, pressed)
            override fun sendMouseWheel(delta: Int) = client.sendMouseWheel(delta)
        }
    }
    val guestKeyboard = remember(guestKbmSink) { DuoGuestKeyboardState(guestKbmSink) }
    val guestMouseButtons = remember(guestKbmSink) { DuoGuestMouseButtons(guestKbmSink) }
    val guestTouchMouse = remember(guestKbmSink) { DuoGuestTouchMouseOutput(guestKbmSink, guestMouseButtons, guestTouchScope) }
    // Losing the turn or the host's permission lets go of every key and mouse button.
    LaunchedEffect(state.canControl, guestKbmAllowed) {
        if (!state.canControl || !guestKbmAllowed) {
            guestKeyboard.releaseAll()
            guestMouseButtons.releaseAll()
        }
    }
    val guestProfileInput = remember {
        DuoGuestTouchInput(
            keyboard = guestKeyboard,
            mouseButtons = guestMouseButtons,
            wheel = { guestKbmSink.sendMouseWheel(it) },
        ) { snap ->
            touchButtons = snap.buttons
            touchLt = snap.leftTrigger
            touchRt = snap.rightTrigger
            touchLx = snap.leftStickX
            touchLy = snap.leftStickY
            touchRx = snap.rightStickX
            touchRy = snap.rightStickY
            publishMergedGamepad()
        }
    }
    // Switching profiles must not leave a button held down from the old one.
    LaunchedEffect(guestSelectedPresetId) { guestProfileInput.reset() }

    // Periodic keepalive loop so held sticks never trip Host's 1.5s watchdog
    LaunchedEffect(state.connected, state.canControl) {
        while (state.connected) {
            if (state.canControl) publishMergedGamepad()
            delay(16L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { client.release() }
    }

    BackHandler {
        when {
            confirmExit -> confirmExit = false
            // Same as a normal stream: Back opens the stats panel; leaving is a button in it (or the ✕).
            state.connected -> statsOpen = !statsOpen
            state.connecting || reconnecting -> leaveSession()
            else -> onExit()
        }
    }

    if (pickingAvatar) {
        DuoAvatarPickerDialog(
            selectedId = myAvatar,
            onPick = { id ->
                myAvatar = id
                ValkyrDuoAvatarStore.save(context, id)
                pickingAvatar = false
            },
            onDismiss = { pickingAvatar = false },
        )
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            containerColor = Color(0xFF161B2E),
            title = { Text("¿Salir de la partida?", color = Color.White, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Podrás volver a entrar con «Reconectar» mientras la sala siga abierta.",
                    color = Color(0xFFB8C0D6),
                )
            },
            confirmButton = {
                TextButton(onClick = ::leaveSession) { Text("Salir", color = Color(0xFFFF6B8B), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExit = false }) { Text("Seguir jugando", color = Color.White) }
            },
        )
    }

    if (!state.connected && !state.connecting) {
        val isShortCode = !codeOrLinkInput.contains("://") && codeOrLinkInput.length <= 12
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF171B2B), ValkyrObsidian),
                        radius = 1200f,
                    ),
                )
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = ValkyrCard,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Clean Header with Group Icon & Close Button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ValkyrCrimson.copy(alpha = 0.16f))
                                    .border(1.dp, ValkyrCrimson.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Group,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = "Valkyr Duo",
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = "Únete a una partida compartida",
                                    color = Color(0xFF98A2BD),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        IconButton(onClick = onExit) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cerrar",
                                tint = Color(0xFF98A2BD),
                            )
                        }
                    }

                    // Back to the last room (or retrying it after a drop)
                    val resume = lastSession?.takeIf { it.isFresh(System.currentTimeMillis()) }
                    if (reconnecting && resume != null) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF1D2540), RoundedCornerShape(16.dp))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "Reconectando con ${resume.hostName.ifBlank { "el anfitrión" }}…",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = ::leaveSession) { Text("Cancelar", color = Color(0xFFB8C0D6)) }
                        }
                    } else if (resume != null) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF1D2540), RoundedCornerShape(16.dp))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Tu última partida", color = Color(0xFF98A2BD), fontSize = 12.sp)
                                Text(
                                    "Sala de ${resume.hostName.ifBlank { "tu anfitrión" }} · ${resume.roomCode}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Button(onClick = { rejoin(resume) }) { Text("Reconectar", fontWeight = FontWeight.Bold) }
                        }
                    }

                    // Profile: picture + name, shown to the host when joining.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { pickingAvatar = true }
                                .semantics { contentDescription = "Elegir tu foto de perfil" },
                        ) {
                            DuoAvatar(avatarId = myAvatar, fallbackName = nicknameInput, size = 58.dp)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(ValkyrCrimson),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("✎", color = Color.White, fontSize = 10.sp)
                            }
                        }
                        OutlinedTextField(
                            value = nicknameInput,
                            onValueChange = { nicknameInput = it.take(24) },
                            label = { Text("Tu nombre") },
                            placeholder = { Text("¿Cómo te llamas?") },
                            singleLine = true,
                            isError = localHint.startsWith("Escribe tu nombre"),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    DuoDiceProfileButton()

                    // Single Clean Code / Invite Input
                    OutlinedTextField(
                        value = codeOrLinkInput,
                        onValueChange = { value ->
                            localHint = ""
                            val parsed = ValkyrDuoProtocol.parseInviteOrCode(value, relayUrlInput)
                            if (!parsed.relayBaseUrl.isNullOrBlank() &&
                                (value.contains("/join/", ignoreCase = true) || value.contains("://duo/", ignoreCase = true))
                            ) {
                                relayUrlInput = parsed.relayBaseUrl
                                codeOrLinkInput = parsed.roomCode
                                onSavePreferences(parsed.relayBaseUrl, nicknameInput.trim().ifBlank { "Invitado" })
                            } else {
                                codeOrLinkInput = if (value.contains("://") || value.contains(' ')) {
                                    value
                                } else {
                                    value.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(12)
                                }
                            }
                        },
                        label = { Text("Código de sala o enlace") },
                        placeholder = { Text("Ej. K7M2P9") },
                        textStyle = if (isShortCode && codeOrLinkInput.isNotEmpty()) {
                            TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 22.sp,
                                letterSpacing = 4.sp,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            TextStyle(fontSize = 14.sp)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Effortless 1-Tap Helpers: Paste Invite + Scan QR
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clip = readClipboardText(context)
                                if (clip.isNullOrBlank()) {
                                    Toast.makeText(context, "No hay ningún enlace o código copiado", Toast.LENGTH_SHORT).show()
                                } else {
                                    attemptJoin(clip)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.White.copy(alpha = 0.06f),
                                contentColor = Color.White,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pegar enlace", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { scanInviteQr() },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.White.copy(alpha = 0.06f),
                                contentColor = Color.White,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Escanear QR", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }

                    // Friendly Status / Error Message
                    val displayNotice = state.errorMessage.ifBlank { localHint }
                    if (displayNotice.isNotBlank()) {
                        Text(
                            text = displayNotice,
                            color = Color(0xFFFECACA),
                            fontSize = 12.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(ValkyrCrimson.copy(alpha = 0.18f))
                                .padding(10.dp),
                        )
                    }

                    // Primary Join CTA
                    Button(
                        onClick = { attemptJoin(codeOrLinkInput) },
                        colors = ButtonDefaults.buttonColors(containerColor = ValkyrCrimson),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) {
                        Text("Unirme a la partida", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }

                    // Collapsible Optional Settings (Hidden by Default for Normal Users)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { optionsExpanded = !optionsExpanded }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = Color(0xFF98A2BD),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Opciones",
                                    color = Color(0xFFD0D7E8),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (relayUrlInput.isNotBlank()) {
                                    Text(
                                        text = "· Sala lista",
                                        color = ValkyrEmerald,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (optionsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = Color(0xFF98A2BD),
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        if (optionsExpanded) {
                            Column(
                                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text("Modo Solo Mando", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            "Actívalo si ya ves el juego por Discord u otra pantalla",
                                            color = Color(0xFF98A2BD),
                                            fontSize = 11.sp,
                                        )
                                    }
                                    Switch(checked = controllerOnly, onCheckedChange = { controllerOnly = it })
                                }
                                OutlinedTextField(
                                    value = relayUrlInput,
                                    onValueChange = {
                                        relayUrlInput = it
                                        ValkyrDuoRemoteConfig.setManualRelay(context, it)
                                    },
                                    label = { Text("Servidor (avanzado)") },
                                    placeholder = { Text("Se guarda automáticamente al usar un enlace") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    Text(
                        text = "¿Quieres invitar desde este dispositivo? Inicia cualquier juego y abre Valkyr Duo en el menú.",
                        color = Color(0xFF7B859E),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        return
    }

    // Active Live Session Stage (Video + Laser + HUD + Touch/Bluetooth Gamepad)
    val stageFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(state.connected) {
        if (state.connected) runCatching { stageFocusRequester.requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(stageFocusRequester)
            .focusable()
            .onSizeChanged { stageSize = it }
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val mask = when (native.keyCode) {
                    KeyEvent.KEYCODE_BUTTON_A -> GamepadButtonMapping.A
                    KeyEvent.KEYCODE_BUTTON_B -> GamepadButtonMapping.B
                    KeyEvent.KEYCODE_BUTTON_X -> GamepadButtonMapping.X
                    KeyEvent.KEYCODE_BUTTON_Y -> GamepadButtonMapping.Y
                    KeyEvent.KEYCODE_BUTTON_L1 -> GamepadButtonMapping.LEFT_SHOULDER
                    KeyEvent.KEYCODE_BUTTON_R1 -> GamepadButtonMapping.RIGHT_SHOULDER
                    KeyEvent.KEYCODE_BUTTON_START -> GamepadButtonMapping.START
                    KeyEvent.KEYCODE_BUTTON_SELECT -> GamepadButtonMapping.BACK
                    KeyEvent.KEYCODE_BUTTON_THUMBL -> GamepadButtonMapping.LEFT_THUMB
                    KeyEvent.KEYCODE_BUTTON_THUMBR -> GamepadButtonMapping.RIGHT_THUMB
                    KeyEvent.KEYCODE_BUTTON_MODE -> GamepadButtonMapping.GUIDE
                    KeyEvent.KEYCODE_DPAD_UP -> GamepadButtonMapping.DPAD_UP
                    KeyEvent.KEYCODE_DPAD_DOWN -> GamepadButtonMapping.DPAD_DOWN
                    KeyEvent.KEYCODE_DPAD_LEFT -> GamepadButtonMapping.DPAD_LEFT
                    KeyEvent.KEYCODE_DPAD_RIGHT -> GamepadButtonMapping.DPAD_RIGHT
                    else -> 0
                }
                val isTriggerKey = native.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || native.keyCode == KeyEvent.KEYCODE_BUTTON_R2
                if (mask == 0 && !isTriggerKey) {
                    // A physical keyboard on the phone plays when the host allows keyboard and mouse.
                    val fromKeyboard = native.device?.let { duoIsPhysicalKeyboard(it) } == true
                    if (!fromKeyboard || !guestKbmAllowed || !state.canControl || native.keyCode in DUO_SYSTEM_KEYS) {
                        return@onPreviewKeyEvent false
                    }
                    if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount > 0) return@onPreviewKeyEvent true
                    val down = native.action == KeyEvent.ACTION_DOWN
                    if (InputEncoder.mapKeyboardPayload(native.keyCode, unicode = 0, scanCode = 0) == null) {
                        return@onPreviewKeyEvent false
                    }
                    guestKeyboard.set(native.keyCode, "physical-keyboard", down)
                    return@onPreviewKeyEvent true
                }
                val down = native.action == KeyEvent.ACTION_DOWN
                if (mask != 0) {
                    physButtons = if (down) (physButtons or mask) else (physButtons and mask.inv())
                } else if (native.keyCode == KeyEvent.KEYCODE_BUTTON_L2) {
                    physLt = if (down) 255 else 0
                } else if (native.keyCode == KeyEvent.KEYCODE_BUTTON_R2) {
                    physRt = if (down) 255 else 0
                }
                publishMergedGamepad()
                true
            }
            .pointerInteropFilter { ev ->
                // Physical Bluetooth/USB controller analog sticks & triggers
                val isGamepad = (ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
                    (ev.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                if (!isGamepad) return@pointerInteropFilter false
                val (lx, ly) = applyDuoRadialDeadzone(
                    ev.getAxisValue(MotionEvent.AXIS_X),
                    -ev.getAxisValue(MotionEvent.AXIS_Y),
                )
                val (rx, ry) = applyDuoRadialDeadzone(
                    ev.getAxisValue(MotionEvent.AXIS_Z),
                    -ev.getAxisValue(MotionEvent.AXIS_RZ),
                )
                physLx = lx
                physLy = ly
                physRx = rx
                physRy = ry
                physLt = (maxOf(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER), ev.getAxisValue(MotionEvent.AXIS_BRAKE)) * 255f)
                    .roundToInt().coerceIn(0, 255)
                physRt = (maxOf(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER), ev.getAxisValue(MotionEvent.AXIS_GAS)) * 255f)
                    .roundToInt().coerceIn(0, 255)
                val hatX = ev.getAxisValue(MotionEvent.AXIS_HAT_X)
                val hatY = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
                var b = physButtons and (GamepadButtonMapping.DPAD_UP or GamepadButtonMapping.DPAD_DOWN or
                    GamepadButtonMapping.DPAD_LEFT or GamepadButtonMapping.DPAD_RIGHT).inv()
                if (hatX < -0.5f) b = b or GamepadButtonMapping.DPAD_LEFT
                if (hatX > 0.5f) b = b or GamepadButtonMapping.DPAD_RIGHT
                if (hatY < -0.5f) b = b or GamepadButtonMapping.DPAD_UP
                if (hatY > 0.5f) b = b or GamepadButtonMapping.DPAD_DOWN
                physButtons = b
                publishMergedGamepad()
                true
            }
            .pointerInput(laserMode) {
                if (!laserMode) return@pointerInput
                detectTapGestures { offset ->
                    if (stageSize.width > 0 && stageSize.height > 0) {
                        client.sendLaserPing(
                            x = (offset.x / stageSize.width.toFloat()).coerceIn(0f, 1f),
                            y = (offset.y / stageSize.height.toFloat()).coerceIn(0f, 1f),
                        )
                    }
                }
            },
    ) {
        val showVideo = !state.controllerOnly && state.duo.videoMode == DuoVideoMode.WebRtc
        if (showVideo) {
            // The renderer crops the frame to whatever size it is laid out at. Laid out at the
            // whole (wider) phone screen it cut off the top and bottom of a 16:9 stream, so let it
            // measure itself to the video's aspect (loose constraints) and center it: black bars
            // at the sides instead of a cropped picture.
            Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(
                modifier = Modifier.wrapContentSize(),
                factory = { ctx ->
                    SurfaceViewRenderer(ctx).apply {
                        init(client.eglBase.eglBaseContext, null)
                        setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                        setEnableHardwareScaler(true)
                        client.attachVideoRenderer(this)
                    }
                },
                onRelease = { renderer ->
                    client.attachVideoRenderer(null)
                    runCatching { renderer.release() }
                },
            )
            }
        }

        // Controller-Only or Waiting Backdrop
        if (!showVideo) {
            Box(
                modifier = Modifier.fillMaxSize().background(ValkyrObsidian),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SportsEsports,
                        contentDescription = null,
                        tint = ValkyrCrimson,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = state.duo.gameTitle.ifBlank { "Valkyr Duo · Solo Mando" },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = if (state.canControl) "Tienes el control activo" else "Esperando turno del anfitrión",
                        color = Color(0xFF98A2BD),
                        fontSize = 13.sp,
                    )
                }
            }
        } else if (!state.hasVideoFrame) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xE8090B11)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 32.dp),
                ) {
                    CircularProgressIndicator(color = ValkyrCrimson)
                    if (state.hostConnected && state.hostAvatar.isNotEmpty()) {
                        DuoAvatar(
                            avatarId = state.hostAvatar,
                            fallbackName = state.duo.hostName,
                            size = 84.dp,
                            ringColor = Color(0xFFD9DEEA),
                            ringWidth = 3.dp,
                        )
                    }
                    Text(
                        text = if (state.hostConnected) "Recibiendo video de ${state.duo.hostName}..." else "Sala ${state.roomCode} · Esperando al anfitrión...",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    if (state.videoStatusMessage.isNotBlank()) {
                        Text(
                            text = state.videoStatusMessage,
                            color = Color(0xFF98A2BD),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (state.hostConnected) {
                        OutlinedButton(
                            onClick = { client.setControllerOnlyLocal(true) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Usar Modo Solo Mando", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Laser Pointer Ripple Layer
        ValkyrDuoLaserCanvas(
            pings = state.laserPings,
            modifier = Modifier.fillMaxSize(),
        )

        // Built-in Responsive Touch Gamepad (Xbox Color-Coded + Dynamic Sticks)
        if (touchControlsVisible && !laserMode && guestSelectedControls != null) {
            TouchOverlay(
                client = guestProfileInput,
                mouseOutput = guestTouchMouse,
                touch = guestSelectedControls,
                onButtonTone = {},
                layoutEditing = false,
                onSaveAllOffsets = {},
                onButtonAppearanceChange = { _, _ -> },
                inputResetKey = guestSelectedPresetId,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (touchControlsVisible && !laserMode) {
            ValkyrDuoGuestTouchGamepad(
                onButtonChange = { mask, down ->
                    touchButtons = if (down) (touchButtons or mask) else (touchButtons and mask.inv())
                    publishMergedGamepad()
                },
                onTriggerChange = { isLeft, pressed ->
                    if (isLeft) touchLt = if (pressed) 255 else 0 else touchRt = if (pressed) 255 else 0
                    publishMergedGamepad()
                },
                onLeftStickChange = { x, y ->
                    touchLx = x
                    touchLy = y
                    publishMergedGamepad()
                },
                onRightStickChange = { x, y ->
                    touchRx = x
                    touchRy = y
                    publishMergedGamepad()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Top Floating Valkyr Duo Guest HUD
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Turn / Mode Status Pill
            val pillColor = when {
                !state.hostConnected -> ValkyrAmber
                state.duo.mode == DuoMode.CoPilot -> ValkyrViolet
                state.duo.mode == DuoMode.Player2 -> ValkyrCyan
                state.duo.turn == DuoTurn.Guest -> ValkyrEmerald
                else -> ValkyrAmber
            }
            val pillLabel = when {
                !state.hostConnected -> "Esperando anfitrión · ${state.roomCode}"
                state.duo.mode == DuoMode.CoPilot -> "Copiloto"
                state.duo.mode == DuoMode.Player2 -> "Jugador 2"
                state.duo.turn == DuoTurn.Guest -> "Tu turno · ${state.duo.guestChar.ifBlank { state.nickname }}"
                else -> "Turno de ${state.duo.hostChar.ifBlank { state.duo.hostName }}"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xCC0C101C))
                    .border(1.dp, pillColor.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(pillColor))
                Text(pillLabel, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (state.rttMs > 0) {
                    Text("${state.rttMs}ms", color = Color(0xFF98A2BD), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }

            // Action Buttons (Pedir Mando, ¡Sálvame!, Láser, Táctil, Salir)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.hostConnected && state.duo.mode == DuoMode.Relay && state.duo.turn == DuoTurn.Host) {
                    DuoHudChip(
                        label = if (state.pendingRequest) "Pidiendo..." else "Pedir",
                        icon = Icons.Rounded.PanTool,
                        bg = ValkyrAmber.copy(alpha = 0.35f),
                        border = ValkyrAmber,
                        onClick = { client.requestControl() },
                    )
                }
                if (state.hostConnected && client.diceAvailable) {
                    DuoHudChip(
                        label = "🎲",
                        bg = ValkyrAmber.copy(alpha = 0.35f),
                        border = ValkyrAmber,
                        onClick = { client.requestDice() },
                    )
                }
                if (state.hostConnected && state.duo.mode == DuoMode.Relay && state.duo.turn == DuoTurn.Guest) {
                    DuoHudChip(
                        label = "¡Sálvame!",
                        icon = Icons.Rounded.PriorityHigh,
                        bg = ValkyrCrimson.copy(alpha = 0.9f),
                        border = Color.White.copy(alpha = 0.4f),
                        onClick = { client.panicHandoff() },
                    )
                }
                Box {
                    DuoHudChip(
                        label = guestSelectedPreset?.name?.substringAfter("· ", guestSelectedPreset.name) ?: "Controles",
                        icon = Icons.Rounded.SportsEsports,
                        bg = Color(0xBB111626),
                        border = Color.White.copy(alpha = 0.2f),
                        onClick = { touchProfileMenuOpen = true },
                    )
                    DropdownMenu(expanded = touchProfileMenuOpen, onDismissRequest = { touchProfileMenuOpen = false }) {
                        guestTouchPresets.forEach { preset ->
                            DropdownMenuItem(
                                text = { Text((if (preset.id == guestSelectedPresetId) "● " else "○ ") + preset.name) },
                                onClick = {
                                    DuoGuestTouchChoiceStore.save(context, guestGameTitle, preset.id)
                                    guestSavedPresetId = preset.id
                                    touchControlsVisible = true
                                    touchProfileMenuOpen = false
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text((if (guestSelectedPresetId == DUO_GUEST_CLASSIC_PAD_ID) "● " else "○ ") + "Mando Valkyr (clásico)") },
                            onClick = {
                                DuoGuestTouchChoiceStore.save(context, guestGameTitle, DUO_GUEST_CLASSIC_PAD_ID)
                                guestSavedPresetId = DUO_GUEST_CLASSIC_PAD_ID
                                touchControlsVisible = true
                                touchProfileMenuOpen = false
                            },
                        )
                        if (guestHasKeyboardPresets && !guestKbmAllowed) {
                            DropdownMenuItem(
                                text = { Text("Perfiles de teclado: pide al anfitrión «Permitir teclado y ratón»", color = Color(0xFF98A2BD)) },
                                enabled = false,
                                onClick = {},
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("⟳ Recargar desde internet") },
                            onClick = {
                                touchProfileMenuOpen = false
                                guestTouchScope.launch {
                                    val result = RemoteTouchProfiles.refresh(context, bypassCache = true)
                                    val msg = when (result) {
                                        is RemoteTouchRefreshResult.Failed -> "No se pudieron recargar los controles."
                                        else -> "Controles recargados desde internet."
                                    }
                                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                }
                DuoHudChip(
                    label = "",
                    icon = Icons.Rounded.MyLocation,
                    bg = if (laserMode) ValkyrCyan.copy(alpha = 0.45f) else Color(0xBB111626),
                    border = if (laserMode) ValkyrCyan else Color.White.copy(alpha = 0.2f),
                    onClick = { laserMode = !laserMode },
                )
                DuoHudChip(
                    label = "",
                    icon = Icons.Rounded.TouchApp,
                    bg = if (touchControlsVisible) ValkyrViolet.copy(alpha = 0.4f) else Color(0xBB111626),
                    border = if (touchControlsVisible) ValkyrViolet else Color.White.copy(alpha = 0.2f),
                    onClick = { touchControlsVisible = !touchControlsVisible },
                )
                DuoHudChip(
                    label = "",
                    icon = Icons.Rounded.Close,
                    bg = ValkyrCrimson.copy(alpha = 0.32f),
                    border = ValkyrCrimson.copy(alpha = 0.6f),
                    onClick = { confirmExit = true },
                )
            }
        }

        // Animated Turn / Panic Banner
        if (state.bannerMessage.isNotBlank()) {
            val accent = parseAccentColor(state.bannerAccentHex, ValkyrEmerald)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE0F1422))
                    .border(1.5.dp, accent, RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(state.bannerMessage, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        if (statsOpen) {
            DuoGuestStatsPanel(
                state = state,
                stats = stats,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 56.dp),
                onClose = { statsOpen = false },
                onLeave = { statsOpen = false; confirmExit = true },
            )
        }

        DuoDiceOverlay(
            session = client.dice,
            role = "guest",
            hostName = state.duo.hostName.ifBlank { "Anfitrión" },
            guestName = state.nickname,
            onCommand = client::diceCommand,
        )
    }
}

@Composable
private fun DuoGuestStatsPanel(
    state: ValkyrDuoGuestUiState,
    stats: DuoGuestStats?,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    onLeave: () -> Unit,
) {
    val mono = FontFamily.Monospace
    @Composable
    fun row(label: String, value: String, warn: Boolean = false) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFF98A2BD), fontSize = 11.sp, fontFamily = mono)
            Spacer(Modifier.width(16.dp))
            Text(value, color = if (warn) ValkyrAmber else Color.White, fontSize = 11.sp, fontFamily = mono, fontWeight = FontWeight.Bold)
        }
    }
    Column(
        modifier = modifier
            .width(260.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xE60C101C))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Estadísticas Duo", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        if (stats == null) {
            Text("Sin datos (solo con la conexión nativa NVIDIA).", color = Color(0xFF98A2BD), fontSize = 11.sp)
        } else {
            val res = if (stats.width > 0) "${stats.width}×${stats.height}" else "—"
            row("Video", "${stats.codec.ifBlank { "—" }} · $res")
            row("FPS recibidos", "%.0f".format(stats.receivedFps))
            row("FPS en pantalla", "%.0f".format(stats.shownFps), warn = stats.receivedFps > 5 && stats.shownFps < stats.receivedFps * 0.85)
            row("Bitrate video", "%.1f Mbps".format(stats.videoMbps))
            row(
                "Decodif.+pantalla",
                if (stats.pipelineMsAvg >= 0) "${stats.pipelineMsAvg} ms (máx ${stats.pipelineMsMax})" else "—",
                warn = stats.pipelineMsAvg > 50,
            )
            row("Audio", "%.0f paq/s".format(stats.audioPacketsPerSec), warn = stats.audioPacketsPerSec < 1)
            row("Keyframes", stats.keyframes.toString())
            row("Huecos / descartados", "${stats.gaps} / ${stats.dropped}", warn = stats.dropped > 0)
        }
        row("Ping al anfitrión", if (state.rttMs > 0) "${state.rttMs} ms" else "—", warn = state.rttMs > 80)
        row("Cola en la red", if (state.networkExcessMs > 0) "+${state.networkExcessMs} ms" else "0 ms", warn = state.networkExcessMs > 100)
        row("Ruta", state.transportPath)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onClose) { Text("Cerrar", color = Color.White) }
            TextButton(onClick = onLeave) { Text("Salir de la partida", color = Color(0xFFFF6B8B), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun DuoHudChip(
    label: String,
    bg: Color,
    border: Color,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .pointerInput(onClick) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    onClick()
                }
            }
            .padding(horizontal = if (label.isEmpty()) 9.dp else 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label.ifEmpty { null },
                tint = Color.White,
                modifier = Modifier.size(15.dp),
            )
        }
        if (label.isNotEmpty()) {
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ValkyrDuoGuestTouchGamepad(
    onButtonChange: (mask: Int, pressed: Boolean) -> Unit,
    onTriggerChange: (isLeft: Boolean, pressed: Boolean) -> Unit,
    onLeftStickChange: (x: Int, y: Int) -> Unit,
    onRightStickChange: (x: Int, y: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        // Shoulders & Triggers
        Row(
            modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 56.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TouchPadTriggerBtn("LT") { onTriggerChange(true, it) }
            TouchPadMaskBtn("LB", GamepadButtonMapping.LEFT_SHOULDER, Color.White, onButtonChange)
        }
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 56.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TouchPadMaskBtn("RB", GamepadButtonMapping.RIGHT_SHOULDER, Color.White, onButtonChange)
            TouchPadTriggerBtn("RT") { onTriggerChange(false, it) }
        }

        // Left Dynamic Stick
        TouchPadStick(
            label = "L",
            onChange = onLeftStickChange,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 22.dp),
        )

        // Right Stick
        TouchPadStick(
            label = "R",
            onChange = onRightStickChange,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 186.dp, bottom = 20.dp),
            sizeDp = 104,
        )

        // Xbox Color-Coded Face Buttons (A green, B red, X blue, Y yellow)
        Box(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 22.dp).size(148.dp),
        ) {
            TouchPadFaceBtn("Y", GamepadButtonMapping.Y, Color(0xFFEAB308), onButtonChange, Modifier.align(Alignment.TopCenter))
            TouchPadFaceBtn("X", GamepadButtonMapping.X, Color(0xFF3B82F6), onButtonChange, Modifier.align(Alignment.CenterStart))
            TouchPadFaceBtn("B", GamepadButtonMapping.B, Color(0xFFEF4444), onButtonChange, Modifier.align(Alignment.CenterEnd))
            TouchPadFaceBtn("A", GamepadButtonMapping.A, Color(0xFF22C55E), onButtonChange, Modifier.align(Alignment.BottomCenter))
        }

        // Center VIEW / MENU
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TouchPadMaskBtn("VIEW", GamepadButtonMapping.BACK, Color.White, onButtonChange, compact = true)
            TouchPadMaskBtn("MENU", GamepadButtonMapping.START, Color.White, onButtonChange, compact = true)
        }
    }
}

@Composable
private fun TouchPadFaceBtn(
    label: String,
    mask: Int,
    accent: Color,
    onButtonChange: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = if (pressed) 0.65f else 0.26f))
            .border(2.dp, accent, CircleShape)
            .pointerInput(mask) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    onButtonChange(mask, true)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    pressed = false
                    onButtonChange(mask, false)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
    }
}

@Composable
private fun TouchPadMaskBtn(
    label: String,
    mask: Int,
    accent: Color,
    onButtonChange: (Int, Boolean) -> Unit,
    compact: Boolean = false,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(if (compact) 999.dp else 12.dp))
            .background(Color(0xAA111626).copy(alpha = if (pressed) 0.95f else 0.65f))
            .border(1.5.dp, accent.copy(alpha = if (pressed) 0.9f else 0.35f), RoundedCornerShape(if (compact) 999.dp else 12.dp))
            .pointerInput(mask) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    onButtonChange(mask, true)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    pressed = false
                    onButtonChange(mask, false)
                }
            }
            .padding(horizontal = if (compact) 14.dp else 18.dp, vertical = if (compact) 6.dp else 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (compact) 11.sp else 13.sp)
    }
}

@Composable
private fun TouchPadTriggerBtn(
    label: String,
    onChange: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (pressed) ValkyrCrimson.copy(alpha = 0.7f) else Color(0xAA111626))
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .pointerInput(label) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    onChange(true)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    pressed = false
                    onChange(false)
                }
            }
            .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun TouchPadStick(
    label: String,
    onChange: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    sizeDp: Int = 128,
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .pointerInput(label) {
                val maxR = size.width * 0.38f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val origin = Offset(size.width / 2f, size.height / 2f)
                    fun update(pos: Offset) {
                        val dx = pos.x - origin.x
                        val dy = pos.y - origin.y
                        val dist = hypot(dx, dy)
                        val clamped = dist.coerceAtMost(maxR)
                        val factor = if (dist > 0.001f) clamped / dist else 0f
                        val kx = dx * factor
                        val ky = dy * factor
                        knobOffset = Offset(kx, ky)
                        val nx = (kx / maxR).coerceIn(-1f, 1f)
                        val ny = (-ky / maxR).coerceIn(-1f, 1f) // Up = +32767
                        onChange((nx * 32767f).roundToInt(), (ny * 32767f).roundToInt())
                    }
                    update(down.position)
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change != null && change.pressed) {
                            change.consume()
                            update(change.position)
                        } else {
                            break
                        }
                    } while (true)
                    knobOffset = Offset.Zero
                    onChange(0, 0)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(Color(0x55111626), radius = size.minDimension * 0.44f, center = center)
            drawCircle(
                Color.White.copy(alpha = 0.28f),
                radius = size.minDimension * 0.44f,
                center = center,
                style = Stroke(2.dp.toPx()),
            )
            drawCircle(
                Color.White.copy(alpha = 0.42f),
                radius = size.minDimension * 0.21f,
                center = center + knobOffset,
            )
        }
        Text(label, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * In-Stream Host Overlay on Android (Status pill, Laser Pings, Turn Banner, Pedir Mando approval toast).
 */
@Composable
internal fun ValkyrDuoHostInStreamOverlay(
    hostClient: ValkyrDuoHostClient,
    onOpenPanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by hostClient.state.collectAsState()
    if (!state.active) return

    var laserMode by remember { mutableStateOf(false) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { stageSize = it }
            .then(
                if (laserMode) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures { offset ->
                            if (stageSize.width > 0 && stageSize.height > 0) {
                                hostClient.sendLaserPing(
                                    (offset.x / stageSize.width.toFloat()).coerceIn(0f, 1f),
                                    (offset.y / stageSize.height.toFloat()).coerceIn(0f, 1f),
                                )
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        ValkyrDuoLaserCanvas(pings = state.laserPings, modifier = Modifier.fillMaxSize())

        // Compact Top-Center Host Status Pill
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xD90C101C))
                .border(1.dp, ValkyrViolet.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val dotColor = if (state.guestConnected) {
                if (state.duo.turn == DuoTurn.Guest) ValkyrCyan else ValkyrEmerald
            } else ValkyrAmber
            Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            val text = when {
                !state.guestConnected -> "Valkyr Duo · ${state.roomCode}"
                state.duo.mode == DuoMode.CoPilot -> "Copiloto · ${state.guestName}"
                state.duo.mode == DuoMode.Player2 -> "Jugador 2 · ${state.guestName}"
                state.duo.turn == DuoTurn.Guest -> "Turno: ${state.duo.guestChar.ifBlank { state.guestName }}"
                else -> state.duo.hostChar.ifBlank { "Tu turno" }
            }
            Text(
                text = text,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.pointerInput(onOpenPanel) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        down.consume()
                        onOpenPanel()
                    }
                },
            )
            if (state.guestConnected && state.duo.mode == DuoMode.Relay) {
                DuoHudChip(
                    label = if (state.duo.turn == DuoTurn.Guest) "Recuperar" else "Ceder",
                    bg = if (state.duo.turn == DuoTurn.Guest) ValkyrEmerald.copy(alpha = 0.45f) else ValkyrCyan.copy(alpha = 0.45f),
                    border = Color.White.copy(alpha = 0.35f),
                    onClick = { hostClient.toggleTurn() },
                )
            }
            if (state.guestConnected && hostClient.diceAvailable) {
                DuoHudChip(
                    label = "🎲 Dados",
                    bg = ValkyrAmber.copy(alpha = 0.35f),
                    border = ValkyrAmber.copy(alpha = 0.8f),
                    onClick = { hostClient.openDice() },
                )
            }
            DuoHudChip(
                label = "",
                icon = Icons.Rounded.MyLocation,
                bg = if (laserMode) ValkyrCrimson.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
                border = if (laserMode) ValkyrCrimson else Color.White.copy(alpha = 0.25f),
                onClick = { laserMode = !laserMode },
            )
        }

        // Animated Turn / Panic Banner
        if (state.bannerMessage.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE0F1422))
                    .border(1.5.dp, parseAccentColor(state.bannerAccentHex), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(state.bannerMessage, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // Floating Pedir Mando Toast
        if (state.pendingRequestMessage.isNotBlank()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xF0111626))
                    .border(1.5.dp, ValkyrCyan, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(state.pendingRequestMessage, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                DuoHudChip("Ceder", ValkyrEmerald.copy(alpha = 0.85f), ValkyrEmerald) {
                    hostClient.respondControlRequest(true)
                }
                DuoHudChip("Espera", Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.3f)) {
                    hostClient.respondControlRequest(false)
                }
            }
        }

        DuoDiceOverlay(
            session = hostClient.dice,
            role = "host",
            hostName = state.duo.hostName,
            guestName = state.guestName.ifBlank { "Invitado" },
            onCommand = hostClient::diceCommand,
        )
    }
}

/**
 * Host Control Panel Dialog opened from the in-stream menu on Android.
 */
@Composable
internal fun ValkyrDuoHostDialog(
    hostClient: ValkyrDuoHostClient,
    gameTitle: String,
    defaultRelayUrl: String,
    defaultNickname: String,
    onSavePreferences: (relayUrl: String, nickname: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val state by hostClient.state.collectAsState()
    val remoteRelay by ValkyrDuoRemoteConfig.remoteRelay.collectAsState()
    LaunchedEffect(Unit) { ValkyrDuoRemoteConfig.refresh(context) }
    val resolvedRelay = remember(defaultRelayUrl, remoteRelay) { ValkyrDuoRemoteConfig.effectiveRelay(context, defaultRelayUrl) }
    var relayUrl by remember(resolvedRelay) { mutableStateOf(resolvedRelay) }
    var hostName by remember(defaultNickname) { mutableStateOf(defaultNickname.ifBlank { "Anfitrión" }) }
    var myAvatar by remember(context) { mutableStateOf(ValkyrDuoAvatarStore.load(context)) }
    var pickingAvatar by remember { mutableStateOf(false) }

    if (pickingAvatar) {
        DuoAvatarPickerDialog(
            selectedId = myAvatar,
            onPick = { id ->
                myAvatar = id
                ValkyrDuoAvatarStore.save(context, id)
                pickingAvatar = false
            },
            onDismiss = { pickingAvatar = false },
        )
    }
    var hostChar by remember(state.duo.hostChar) { mutableStateOf(state.duo.hostChar) }
    var guestChar by remember(state.duo.guestChar) { mutableStateOf(state.duo.guestChar) }
    var setupExpanded by remember(resolvedRelay) { mutableStateOf(resolvedRelay.isBlank()) }
    var roomOptionsExpanded by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ValkyrCard,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .padding(vertical = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (state.active && state.guestConnected) {
                            DuoAvatar(
                                avatarId = state.guestAvatar,
                                fallbackName = state.guestName,
                                size = 36.dp,
                                ringColor = ValkyrEmerald,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ValkyrCrimson.copy(alpha = 0.16f))
                                    .border(1.dp, ValkyrCrimson.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Group,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column {
                            Text("Valkyr Duo", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                text = if (state.active) "Sala ${state.roomCode} · ${if (state.guestConnected) state.guestName else "Esperando invitado"}"
                                else "Invita con código, enlace o QR",
                                color = if (state.guestConnected) ValkyrEmerald else Color(0xFF98A2BD),
                                fontSize = 12.sp,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Color(0xFF98A2BD))
                    }
                }

                if (state.errorMessage.isNotBlank()) {
                    Text(
                        state.errorMessage,
                        color = Color(0xFFFECACA),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ValkyrCrimson.copy(alpha = 0.25f))
                            .padding(10.dp),
                    )
                }

                if (!state.active) {
                    if (relayUrl.isBlank() || setupExpanded) {
                        OutlinedTextField(
                            value = relayUrl,
                            onValueChange = {
                                relayUrl = it
                                ValkyrDuoRemoteConfig.setManualRelay(context, it)
                            },
                            label = { Text("Servidor de sala (solo la primera vez)") },
                            placeholder = { Text("https://valkyr-duo-relay.tu-cuenta.workers.dev") },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        readClipboardText(context)?.let { clip ->
                                            val parsed = ValkyrDuoProtocol.parseInviteOrCode(clip, clip)
                                            relayUrl = parsed.relayBaseUrl ?: clip
                                        }
                                    },
                                ) {
                                    Icon(Icons.Rounded.ContentPaste, contentDescription = "Pegar", tint = Color(0xFF98A2BD))
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .clickable { setupExpanded = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Servidor listo · $hostName", color = ValkyrEmerald, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Editar", color = Color(0xFF98A2BD), fontSize = 12.sp)
                        }
                    }
                    // Who the guest will see: own picture and name.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { pickingAvatar = true }
                                .semantics { contentDescription = "Elegir tu foto de perfil" },
                        ) {
                            DuoAvatar(avatarId = myAvatar, fallbackName = hostName, size = 52.dp)
                        }
                        OutlinedTextField(
                            value = hostName,
                            onValueChange = { hostName = it.take(24) },
                            label = { Text("Tu nombre (lo verá tu invitado)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    DuoDiceProfileButton()
                    Button(
                        onClick = {
                            onSavePreferences(relayUrl.trim(), hostName.trim())
                            hostClient.start(
                                relayUrl = relayUrl.trim(),
                                hostName = hostName.trim(),
                                gameTitle = gameTitle,
                                hostChar = hostChar,
                                guestChar = guestChar,
                                hostAvatar = myAvatar,
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ValkyrCrimson),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("Crear sala", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                } else {
                    // Active Room Share Card with Scannable QR Code
                    val inviteQr = remember(state.inviteUrl) {
                        state.inviteUrl.takeIf { it.isNotBlank() }?.let(QrCode::encodeText)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("CÓDIGO DE SALA", color = Color(0xFF98A2BD), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                Text(
                                    text = state.roomCode,
                                    color = Color.White,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 4.sp,
                                )
                            }
                            OutlinedButton(
                                onClick = { hostClient.stop() },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                Text("Cerrar sala", color = Color(0xFFFECACA), fontSize = 12.sp)
                            }
                        }

                        if (inviteQr != null && !state.guestConnected) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White)
                                        .padding(10.dp),
                                ) {
                                    QrCodeView(inviteQr, Modifier.size(152.dp))
                                }
                            }
                        }

                        Button(
                            onClick = { shareDuoInvite(context, state.roomCode, state.inviteUrl, gameTitle) },
                            colors = ButtonDefaults.buttonColors(containerColor = ValkyrCrimson),
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Compartir invitación", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { copyToClipboard(context, "Valkyr Duo", state.inviteUrl, "Enlace copiado") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Link, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copiar enlace", color = Color.White, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { copyToClipboard(context, "Valkyr Duo", state.roomCode, "Código copiado") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copiar código", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }

                    // Mode Switcher
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(
                            DuoMode.Relay to "Relevo",
                            DuoMode.CoPilot to "Copiloto",
                            DuoMode.Player2 to "Jugador 2",
                        ).forEach { (m, lbl) ->
                            val selected = state.duo.mode == m
                            Button(
                                onClick = { hostClient.setMode(m) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selected) ValkyrCrimson else Color.White.copy(alpha = 0.08f),
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(lbl, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }

                    if (state.duo.mode == DuoMode.Relay) {
                        Button(
                            onClick = { hostClient.toggleTurn() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.duo.turn == DuoTurn.Guest) ValkyrEmerald else ValkyrCyan,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (state.duo.turn == DuoTurn.Guest) "Recuperar mando ahora"
                                else "Ceder mando a ${state.duo.guestChar.ifBlank { state.guestName.ifBlank { "Invitado" } }}",
                                color = Color.Black,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }

                    // Collapsible Room Options
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { roomOptionsExpanded = !roomOptionsExpanded }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, tint = Color(0xFF98A2BD), modifier = Modifier.size(16.dp))
                                Text("Opciones de video y teclado", color = Color(0xFFD0D7E8), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Icon(
                                imageVector = if (roomOptionsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = Color(0xFF98A2BD),
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        if (roomOptionsExpanded) {
                            Column(
                                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Video en vivo", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Switch(
                                        checked = state.duo.videoMode == DuoVideoMode.WebRtc,
                                        onCheckedChange = { enabled ->
                                            hostClient.setVideoMode(if (enabled) DuoVideoMode.WebRtc else DuoVideoMode.ControllerOnly)
                                        },
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Permitir teclado y ratón", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Switch(
                                        checked = state.duo.allowGuestKbMouse,
                                        onCheckedChange = { hostClient.setAllowGuestKbMouse(it) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Phone keys that stay with Android (Back opens the stats panel, volume, power...). */
private val DUO_SYSTEM_KEYS = setOf(
    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
    KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_MENU,
)

private fun duoIsPhysicalKeyboard(device: InputDevice): Boolean =
    !device.isVirtual && device.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC

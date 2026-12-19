package com.opencloudgaming.opennow

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

internal data class ValkyrDuoGuestUiState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val hostConnected: Boolean = false,
    val roomCode: String = "",
    val relayBaseUrl: String = "",
    val nickname: String = "Invitada",
    val avatar: String = "",
    val hostAvatar: String = "",
    val controllerOnly: Boolean = false,
    val hasVideoFrame: Boolean = false,
    val videoStatusMessage: String = "",
    val transportPath: String = "WSS",
    val rttMs: Int = -1,
    /** Extra delay queued in the network on the way to this phone (from the engine), ms. */
    val networkExcessMs: Int = 0,
    val healthSummary: String = "",
    val lowerRateSuggested: Boolean = false,
    val adaptiveKbps: Int = 0,
    val duo: DuoStateSnapshot = DuoStateSnapshot(),
    val pendingRequest: Boolean = false,
    val bannerMessage: String = "",
    val bannerAccentHex: String = "#10B981",
    val laserPings: List<DuoLaserPing> = emptyList(),
    val errorMessage: String = "",
) {
    val canControl: Boolean
        get() = hostConnected && (duo.mode != DuoMode.Relay || duo.turn == DuoTurn.Guest)
}

internal data class ValkyrDuoHostUiState(
    val active: Boolean = false,
    val connecting: Boolean = false,
    val roomCode: String = "",
    val inviteUrl: String = "",
    val guestConnected: Boolean = false,
    val guestName: String = "",
    val guestAvatar: String = "",
    val hostAvatar: String = "",
    val transportPath: String = "WSS",
    val rttMs: Int = -1,
    val duo: DuoStateSnapshot = DuoStateSnapshot(),
    val pendingRequestMessage: String = "",
    val bannerMessage: String = "",
    val bannerAccentHex: String = "#10B981",
    val laserPings: List<DuoLaserPing> = emptyList(),
    val errorMessage: String = "",
)

private fun parseIceServers(array: JsonArray?): List<PeerConnection.IceServer> {
    val result = mutableListOf<PeerConnection.IceServer>()
    array?.forEach { elem ->
        val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@forEach
        val urls = mutableListOf<String>()
        val urlsElem = obj["urls"]
        if (urlsElem is JsonArray) {
            urlsElem.forEach { u -> u.jsonPrimitive.contentOrNull?.let(urls::add) }
        } else {
            urlsElem?.jsonPrimitive?.contentOrNull?.let(urls::add)
        }
        if (urls.isEmpty()) return@forEach
        val builder = PeerConnection.IceServer.builder(urls)
        obj["username"]?.jsonPrimitive?.contentOrNull?.let(builder::setUsername)
        obj["credential"]?.jsonPrimitive?.contentOrNull?.let(builder::setPassword)
        result += builder.createIceServer()
    }
    if (result.isEmpty()) {
        result += PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
        result += PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
    }
    return result
}

private open class DuoSdpObserver(
    private val onCreated: (SessionDescription) -> Unit = {},
    private val onSet: () -> Unit = {},
    private val onFailure: (String) -> Unit = {},
) : SdpObserver {
    override fun onCreateSuccess(sdp: SessionDescription?) {
        if (sdp != null) onCreated(sdp)
    }

    override fun onSetSuccess() {
        onSet()
    }

    override fun onCreateFailure(error: String?) {
        onFailure(error ?: "SDP create failed")
    }

    override fun onSetFailure(error: String?) {
        onFailure(error ?: "SDP set failed")
    }
}

/**
 * Android Guest client for Valkyr Duo.
 * Requires NO GeForce NOW sign-in. Receives WebRTC video/audio from Mac or Android Host,
 * overlays touch/Bluetooth gamepad input, and supports Relevo / Copiloto / Jugador 2 / ¡Sálvame! / Láser.
 */
internal class ValkyrDuoGuestClient(
    context: Context,
    /** Rust engine selected: join with the desktop's guest inside the engine. */
    private val useRust: Boolean = false,
) {
    @Volatile private var rustMedia: RustDuoGuestMedia? = null
    private val rustActive: Boolean get() = rustMedia != null
    val dice = DuoDiceSession()
    /** Dice need the engine's referee (Rust guest and Rust host). */
    val diceAvailable: Boolean get() = rustActive
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _state = MutableStateFlow(ValkyrDuoGuestUiState())
    val state: StateFlow<ValkyrDuoGuestUiState> = _state.asStateFlow()

    /** Live stream stats of the Rust guest, refreshed every second; null when not receiving. */
    private val _stats = MutableStateFlow<DuoGuestStats?>(null)
    val stats: StateFlow<DuoGuestStats?> = _stats.asStateFlow()
    private var statsJob: Job? = null

    private fun startStatsTicker() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val collector = rustMedia?.stats
                val sample = collector?.snapshot()
                _stats.value = sample
                if (collector != null && collector.epoch > 0 && sample != null) {
                    val thermal = runCatching {
                        if (android.os.Build.VERSION.SDK_INT >= 29)
                            appContext.getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus
                        else null
                    }.getOrNull()
                    RustDuoGuestBridge.decoderStats(collector.epoch, sample.wire(thermal).toString())
                }
            }
        }
    }

    val eglBase: EglBase by lazy { EglBase.create() }
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var dataChannel: DataChannel? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var attachedRenderer: SurfaceViewRenderer? = null
    private val firstFrameSink = VideoSink {
        if (!_state.value.hasVideoFrame) {
            _state.update { it.copy(hasVideoFrame = true) }
        }
    }

    private var webSocket: WebSocket? = null
    private var iceServers: List<PeerConnection.IceServer> = parseIceServers(null)
    private val pendingIce = mutableListOf<IceCandidate>()
    private var remoteDescriptionSet = false
    private var pingJob: Job? = null
    private var bannerJob: Job? = null
    private var laserCleanupJob: Job? = null
    private var padSeq = 0
    private var inputChannel: DataChannel? = null
    private var inputReady = false
    private val nextPingId = AtomicLong(1L)
    private var lastSentPad = DuoGamepadSnapshot.Neutral
    private var lastPadSentMs = 0L

    private fun ensureFactory(): PeerConnectionFactory {
        factory?.let { return it }
        WebRtcRuntime.ensureInitialized(appContext)
        val created = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(OpenNowVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
        factory = created
        return created
    }

    fun attachVideoRenderer(renderer: SurfaceViewRenderer?) {
        val old = attachedRenderer
        if (old === renderer) return
        old?.let { r -> remoteVideoTrack?.removeSink(r) }
        attachedRenderer = renderer
        renderer?.let { r -> remoteVideoTrack?.addSink(r) }
    }

    fun connect(
        relayUrl: String,
        roomCode: String,
        nickname: String,
        controllerOnly: Boolean,
        avatar: String = "",
    ) {
        disconnect()
        val cleanCode = ValkyrDuoProtocol.normalizeRoomCode(roomCode)
        val cleanRelay = relayUrl.trim()
        if (cleanCode.isEmpty() || cleanRelay.isEmpty()) {
            _state.update {
                it.copy(errorMessage = "Ingresa el código de sala y la URL del servidor Valkyr Duo.")
            }
            return
        }
        val effectiveNick = nickname.trim().take(24).ifBlank { "Invitada" }
        if (guestUsesRust(useRust, RustEngine.available)) {
            connectRust(cleanRelay, cleanCode, effectiveNick, avatar, controllerOnly)
            return
        }
        val (wsUrl, _) = ValkyrDuoProtocol.buildRelayUrls(cleanRelay, cleanCode)

        _state.value = ValkyrDuoGuestUiState(
            connecting = true,
            roomCode = cleanCode,
            relayBaseUrl = cleanRelay,
            nickname = effectiveNick,
            avatar = ValkyrDuoProtocol.sanitizeAvatarId(avatar),
            controllerOnly = controllerOnly,
        )

        val request = Request.Builder().url(wsUrl).build()
        webSocket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    _state.update { it.copy(connected = true, connecting = false, errorMessage = "") }
                    webSocket.send(ValkyrDuoProtocol.encodeHello("guest", effectiveNick, "android", avatar = _state.value.avatar))
                    startHeartbeats()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val obj = ValkyrDuoProtocol.parseJsonObject(text) ?: return
                    handleIncomingMessage(obj)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (this@ValkyrDuoGuestClient.webSocket !== webSocket) return
                    cleanupPeer()
                    _state.update {
                        it.copy(
                            connected = false,
                            connecting = false,
                            hostConnected = false,
                            errorMessage = t.message ?: "No se pudo conectar a la sala",
                        )
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (this@ValkyrDuoGuestClient.webSocket !== webSocket) return
                    cleanupPeer()
                    _state.update { it.copy(connected = false, connecting = false, hostConnected = false) }
                }
            },
        )
    }

    fun disconnect() {
        dice.reset()
        rustMedia?.let { media ->
            rustCommand(RustDuoGuestCommands.simple("leave"))
            runCatching { RustDuoGuestBridge.stop() }
            media.close()
            rustMedia = null
            statsJob?.cancel()
            _stats.value = null
            laserCleanupJob?.cancel()
            _state.update {
                it.copy(connected = false, connecting = false, hostConnected = false, hasVideoFrame = false, pendingRequest = false, rttMs = -1, adaptiveKbps = 0)
            }
            return
        }
        sendNeutralGamepadNow()
        pingJob?.cancel()
        pingJob = null
        bannerJob?.cancel()
        laserCleanupJob?.cancel()
        cleanupPeer()
        val ws = webSocket
        webSocket = null
        ws?.close(1000, "Guest left")
        _state.update {
            it.copy(
                connected = false,
                connecting = false,
                hostConnected = false,
                hasVideoFrame = false,
                pendingRequest = false,
                rttMs = -1,
            )
        }
    }

    fun release() {
        disconnect()
        factory?.dispose()
        factory = null
        runCatching { eglBase.release() }
        scope.cancel()
    }

    private fun startHeartbeats() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive) {
                delay(2_000L)
                if (_state.value.connected) {
                    sendControl(ValkyrDuoProtocol.encodePing(System.currentTimeMillis()))
                }
            }
        }
        laserCleanupJob?.cancel()
        laserCleanupJob = scope.launch {
            while (isActive) {
                delay(250L)
                val cutoff = SystemClock.elapsedRealtime() - 2_200L
                val current = _state.value.laserPings
                if (current.any { it.createdAtMs < cutoff }) {
                    _state.update { st -> st.copy(laserPings = st.laserPings.filter { it.createdAtMs >= cutoff }) }
                }
            }
        }
    }

    private fun cleanupPeer() {
        remoteVideoTrack?.removeSink(firstFrameSink)
        attachedRenderer?.let { r -> remoteVideoTrack?.removeSink(r) }
        remoteVideoTrack = null
        runCatching { dataChannel?.close() }
        dataChannel = null
        runCatching { inputChannel?.close() }
        inputChannel = null
        inputReady = false
        runCatching { peerConnection?.close() }
        peerConnection = null
        pendingIce.clear()
        remoteDescriptionSet = false
        _state.update { it.copy(hasVideoFrame = false, transportPath = "WSS") }
    }

    private fun sendSignal(text: String) {
        webSocket?.send(text)
    }

    private var diagJob: Job? = null

    /** Full pad states are superseded by the next one, so they ride the unordered input channel. */
    private fun sendInput(text: String) {
        val ic = inputChannel
        if (inputReady && ic != null && ic.state() == DataChannel.State.OPEN) {
            val bytes = text.toByteArray(StandardCharsets.UTF_8)
            if (ic.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))) return
        }
        sendControl(text)
    }

    private fun sendControl(text: String) {
        val dc = dataChannel
        if (dc != null && dc.state() == DataChannel.State.OPEN) {
            val bytes = text.toByteArray(StandardCharsets.UTF_8)
            if (dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))) {
                return
            }
        }
        webSocket?.send(text)
    }

    private fun handleIncomingMessage(obj: JsonObject) {
        when (obj["type"]?.jsonPrimitive?.contentOrNull) {
            "host_caps" -> {
                inputReady = obj["inputChannel"]?.jsonPrimitive?.intOrNull == 42
            }
            "room_ready" -> {
                iceServers = parseIceServers(obj["iceServers"] as? JsonArray)
                val hostOnline = obj["peerConnected"]?.jsonPrimitive?.booleanOrNull == true
                val cachedState = (obj["state"] as? JsonObject)?.let { ValkyrDuoProtocol.decodeDuoState(it) }
                val peerAvatar = ValkyrDuoProtocol.sanitizeAvatarId(obj["peerAvatar"]?.jsonPrimitive?.contentOrNull)
                _state.update {
                    it.copy(
                        hostConnected = hostOnline,
                        hostAvatar = if (hostOnline) peerAvatar else it.hostAvatar,
                        duo = cachedState ?: it.duo,
                    )
                }
            }
            "peer_joined" -> {
                if (obj["role"]?.jsonPrimitive?.contentOrNull == "host") {
                    val hostName = obj["name"]?.jsonPrimitive?.contentOrNull
                    val hostAvatar = ValkyrDuoProtocol.sanitizeAvatarId(obj["avatar"]?.jsonPrimitive?.contentOrNull)
                    _state.update {
                        it.copy(
                            hostConnected = true,
                            hostAvatar = hostAvatar,
                            duo = if (!hostName.isNullOrBlank()) it.duo.copy(hostName = hostName) else it.duo,
                        )
                    }
                    showBanner("${hostName ?: "Anfitrión"} conectado", "#8B5CF6")
                }
            }
            "peer_left" -> {
                if (obj["role"]?.jsonPrimitive?.contentOrNull == "host") {
                    cleanupPeer()
                    _state.update { it.copy(hostConnected = false) }
                    showBanner("El anfitrión se desconectó", "#F59E0B")
                }
            }
            "duo_state" -> {
                val prev = _state.value.duo
                val next = ValkyrDuoProtocol.decodeDuoState(obj, prev)
                _state.update { it.copy(duo = next, pendingRequest = false) }
                if (prev.turn != next.turn && next.mode == DuoMode.Relay) {
                    if (next.turn == DuoTurn.Guest) {
                        val charLabel = next.guestChar.ifBlank { _state.value.nickname }
                        showBanner("🎮 ¡Es tu turno ($charLabel)!", "#10B981")
                    } else {
                        val hostLabel = next.hostChar.ifBlank { next.hostName }
                        showBanner("🔄 Turno de $hostLabel", "#F59E0B")
                    }
                } else if (prev.mode != next.mode) {
                    val modeName = when (next.mode) {
                        DuoMode.Relay -> "Modo Relevo (Turnos)"
                        DuoMode.CoPilot -> "Modo Copiloto"
                        DuoMode.Player2 -> "Modo Jugador 2"
                    }
                    showBanner("⚡ $modeName", "#8B5CF6")
                }
            }
            "sdp_offer" -> {
                val sdp = obj["sdp"]?.jsonPrimitive?.contentOrNull ?: return
                if (!_state.value.controllerOnly) {
                    handleSdpOffer(sdp)
                }
            }
            "ice_candidate" -> {
                val cand = obj["candidate"]?.jsonPrimitive?.contentOrNull ?: return
                val mid = obj["sdpMid"]?.jsonPrimitive?.contentOrNull ?: "0"
                val idx = obj["sdpMLineIndex"]?.jsonPrimitive?.intOrNull ?: 0
                val ice = IceCandidate(mid, idx, cand)
                val pc = peerConnection
                if (pc != null && remoteDescriptionSet) {
                    pc.addIceCandidate(ice)
                } else {
                    pendingIce += ice
                }
            }
            "request_response" -> {
                val accepted = obj["accepted"]?.jsonPrimitive?.booleanOrNull == true
                _state.update { it.copy(pendingRequest = false) }
                if (accepted) {
                    showBanner("🎮 ¡Te pasaron el mando!", "#10B981")
                } else {
                    showBanner("${_state.value.duo.hostName} pidió esperar un momento", "#F59E0B")
                }
            }
            "laser_ping" -> {
                val ping = ValkyrDuoProtocol.decodeLaserPing(
                    obj,
                    SystemClock.elapsedRealtime(),
                    nextPingId.getAndIncrement(),
                ) ?: return
                _state.update { it.copy(laserPings = (it.laserPings + ping).takeLast(8)) }
            }
            "ping" -> {
                val ts = ValkyrDuoProtocol.decodeTimestamp(obj) ?: System.currentTimeMillis()
                sendControl(ValkyrDuoProtocol.encodePong(ts))
            }
            "pong" -> {
                val ts = ValkyrDuoProtocol.decodeTimestamp(obj) ?: return
                val rtt = (System.currentTimeMillis() - ts).coerceAtLeast(1L).toInt()
                _state.update { it.copy(rttMs = rtt) }
            }
        }
    }

    private fun handleSdpOffer(sdp: String) {
        cleanupPeer()
        diagJob?.cancel()
        diagJob = scope.launch {
            // If video still has not shown up, report what the connection is doing.
            for (seconds in listOf(12L, 30L)) {
                delay(if (seconds == 12L) 12_000L else 18_000L)
                if (_state.value.hasVideoFrame) break
                peerConnection?.let { ValkyrDuoDiag.collect(it, "guest", "no_video_${seconds}s", send = ::sendSignal) }
            }
        }
        _state.update { it.copy(videoStatusMessage = "Negociando video con el anfitrión...") }
        val pcf = ensureFactory()
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
        }
        val pc = pcf.createPeerConnection(
            config,
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate?) {
                    if (candidate == null) return
                    sendSignal(
                        buildJsonObject {
                            put("type", "ice_candidate")
                            put("candidate", candidate.sdp)
                            put("sdpMid", candidate.sdpMid)
                            put("sdpMLineIndex", candidate.sdpMLineIndex)
                        }.toString(),
                    )
                }

                override fun onDataChannel(channel: DataChannel?) {
                    if (channel == null) return
                    dataChannel = channel
                    channel.registerObserver(
                        object : DataChannel.Observer {
                            override fun onBufferedAmountChange(previousAmount: Long) = Unit
                            override fun onStateChange() {
                                val path = if (channel.state() == DataChannel.State.OPEN) "P2P" else "WSS"
                                _state.update { it.copy(transportPath = path) }
                            }

                            override fun onMessage(buffer: DataChannel.Buffer?) {
                                val buf = buffer?.data ?: return
                                val bytes = ByteArray(buf.remaining())
                                buf.get(bytes)
                                val txt = String(bytes, StandardCharsets.UTF_8)
                                ValkyrDuoProtocol.parseJsonObject(txt)?.let(::handleIncomingMessage)
                            }
                        },
                    )
                }

                override fun onTrack(transceiver: RtpTransceiver?) {
                    val track = transceiver?.receiver?.track()
                    if (track is VideoTrack) {
                        remoteVideoTrack?.removeSink(firstFrameSink)
                        attachedRenderer?.let { r -> remoteVideoTrack?.removeSink(r) }
                        remoteVideoTrack = track
                        track.setEnabled(true)
                        track.addSink(firstFrameSink)
                        attachedRenderer?.let { r -> track.addSink(r) }
                        _state.update { it.copy(videoStatusMessage = "Esperando primer fotograma...") }
                        sendSignal(buildJsonObject { put("type", "keyframe_request") }.toString())
                    }
                }

                override fun onSignalingChange(s: PeerConnection.SignalingState?) = Unit
                override fun onIceConnectionChange(s: PeerConnection.IceConnectionState?) {
                    if (s == PeerConnection.IceConnectionState.CONNECTED || s == PeerConnection.IceConnectionState.FAILED ||
                        s == PeerConnection.IceConnectionState.DISCONNECTED
                    ) {
                        peerConnection?.let { ValkyrDuoDiag.collect(it, "guest", "ice_${s.name.lowercase()}", send = ::sendSignal) }
                    }
                    when (s) {
                        PeerConnection.IceConnectionState.CHECKING -> {
                            _state.update { it.copy(videoStatusMessage = "Conectando enlace P2P (ICE)...") }
                        }
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED,
                        -> {
                            _state.update {
                                it.copy(
                                    transportPath = if (dataChannel?.state() == DataChannel.State.OPEN) "P2P" else "WebRTC",
                                    videoStatusMessage = "Enlace P2P listo · Esperando video...",
                                )
                            }
                            sendSignal(buildJsonObject { put("type", "keyframe_request") }.toString())
                        }
                        PeerConnection.IceConnectionState.FAILED -> {
                            _state.update {
                                it.copy(
                                    transportPath = "WSS",
                                    videoStatusMessage = "La red bloqueó el video P2P (CGNAT/Firewall). Prueba mismo Wi-Fi, configura TURN o usa Modo Solo Mando.",
                                )
                            }
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            _state.update {
                                it.copy(
                                    transportPath = "WSS",
                                    videoStatusMessage = "Video P2P pausado · Reconectando...",
                                )
                            }
                        }
                        else -> Unit
                    }
                }

                override fun onIceConnectionReceivingChange(b: Boolean) = Unit
                override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) = Unit
                override fun onIceCandidatesRemoved(c: Array<out IceCandidate>?) = Unit
                override fun onAddStream(s: MediaStream?) = Unit
                override fun onRemoveStream(s: MediaStream?) = Unit
                override fun onRenegotiationNeeded() = Unit
                override fun onAddTrack(r: RtpReceiver?, s: Array<out MediaStream>?) = Unit
            },
        ) ?: return

        peerConnection = pc
        // Pre-negotiated (never announced) input channel on SCTP stream 42: unordered, no retransmits.
        // Used only after the host confirms it with "host_caps", so older hosts keep getting input reliably.
        inputReady = false
        inputChannel = runCatching {
            pc.createDataChannel(
                "valkyr-input",
                DataChannel.Init().apply {
                    negotiated = true
                    id = 42
                    ordered = false
                    maxRetransmits = 0
                },
            )
        }.getOrNull()
        pc.setRemoteDescription(
            DuoSdpObserver(
                onSet = {
                    remoteDescriptionSet = true
                    pendingIce.forEach { pc.addIceCandidate(it) }
                    pendingIce.clear()
                    pc.createAnswer(
                        DuoSdpObserver(
                            onCreated = { answer ->
                                pc.setLocalDescription(
                                    DuoSdpObserver(
                                        onSet = {
                                            _state.update { it.copy(videoStatusMessage = "Conectando enlace P2P (ICE)...") }
                                            sendSignal(
                                                buildJsonObject {
                                                    put("type", "sdp_answer")
                                                    put("sdp", answer.description)
                                                }.toString(),
                                            )
                                        },
                                        onFailure = { err ->
                                            _state.update { it.copy(videoStatusMessage = "Error local WebRTC: $err") }
                                        },
                                    ),
                                    answer,
                                )
                            },
                            onFailure = { err ->
                                _state.update { it.copy(videoStatusMessage = "Error al crear respuesta WebRTC: $err") }
                            },
                        ),
                        MediaConstraints(),
                    )
                },
                onFailure = { err ->
                    _state.update { it.copy(videoStatusMessage = "Error al aceptar oferta de video: $err") }
                },
            ),
            SessionDescription(SessionDescription.Type.OFFER, sdp),
        )
    }

    fun setControllerOnlyLocal(enabled: Boolean) {
        if (enabled && !rustActive) {
            cleanupPeer()
        }
        _state.update { it.copy(controllerOnly = enabled) }
    }

    fun sendGamepad(snapshot: DuoGamepadSnapshot) {
        if (!_state.value.canControl) return
        if (rustActive) {
            // The Rust guest sends on change, keeps pads alive and sends releases reliably.
            runCatching {
                RustDuoGuestBridge.gamepad(
                    0, 1, snapshot.buttons, snapshot.leftTrigger, snapshot.rightTrigger,
                    snapshot.leftStickX, snapshot.leftStickY, snapshot.rightStickX, snapshot.rightStickY,
                )
            }
            return
        }
        val now = SystemClock.elapsedRealtime()
        val changed = snapshot != lastSentPad
        val keepaliveDue = !snapshot.isNeutral && (now - lastPadSentMs) >= 220L
        if (!changed && !keepaliveDue) return
        lastSentPad = snapshot
        lastPadSentMs = now
        padSeq += 1
        val encoded = ValkyrDuoProtocol.encodeGamepad(snapshot, padSeq)
        // A neutral pad stays reliable so a lost "release" can never leave a button held.
        if (snapshot.isNeutral) sendControl(encoded) else sendInput(encoded)
    }

    /** The host lets this guest use keyboard and mouse, and it is the guest's turn. */
    val canUseKbMouse: Boolean
        get() = rustActive && _state.value.canControl && _state.value.duo.allowGuestKbMouse

    /** Windows virtual key + GFN modifier mask (see [InputEncoder.mapKeyboardPayload]). */
    fun sendKey(virtualKey: Int, modifiers: Int, pressed: Boolean) {
        // A release always goes out, so a key can't stay stuck if permission changes mid-press.
        if (!pressed && rustActive) {
            runCatching { RustDuoGuestBridge.key(virtualKey, modifiers, false) }
            return
        }
        if (canUseKbMouse) runCatching { RustDuoGuestBridge.key(virtualKey, modifiers, true) }
    }

    fun sendMouseMove(dx: Int, dy: Int): Boolean {
        if (!canUseKbMouse) return false
        return runCatching { RustDuoGuestBridge.mouseMove(dx, dy) }.isSuccess
    }

    fun sendMouseButton(button: Int, pressed: Boolean): Boolean {
        if (!pressed && rustActive) return runCatching { RustDuoGuestBridge.mouseButton(button, false) }.isSuccess
        if (!canUseKbMouse) return false
        return runCatching { RustDuoGuestBridge.mouseButton(button, true) }.isSuccess
    }

    fun sendMouseWheel(delta: Int) {
        if (canUseKbMouse) runCatching { RustDuoGuestBridge.mouseWheel(0, delta) }
    }

    fun sendNeutralGamepadNow() {
        lastSentPad = DuoGamepadSnapshot.Neutral
        padSeq += 1
        sendControl(ValkyrDuoProtocol.encodeGamepad(DuoGamepadSnapshot.Neutral, padSeq))
    }

    fun requestControl() {
        if (_state.value.pendingRequest) return
        _state.update { it.copy(pendingRequest = true) }
        if (rustActive) {
            rustCommand(RustDuoGuestCommands.simple("request-control") { put("message", "${_state.value.nickname} pide el mando") })
            return
        }
        sendControl(ValkyrDuoProtocol.encodeRequestControl("${_state.value.nickname} pide el mando"))
    }

    fun requestDice() {
        if (rustActive) rustCommand(RustDuoGuestCommands.simple("dice") { put("op", "request") })
    }

    /** A command built by the dice page (see [DuoDiceOverlay]). */
    fun diceCommand(json: String) {
        if (rustActive) rustCommand(json)
    }

    fun panicHandoff() {
        if (rustActive) {
            rustCommand(RustDuoGuestCommands.simple("panic-handoff") { put("reason", "salvame") })
            showBanner("🆘 ¡Sálvame! Control devuelto a ${_state.value.duo.hostName}", "#FF3B5C")
            return
        }
        sendNeutralGamepadNow()
        sendControl(ValkyrDuoProtocol.encodePanicHandoff("salvame"))
        showBanner("🆘 ¡Sálvame! Control devuelto a ${_state.value.duo.hostName}", "#FF3B5C")
    }

    fun sendLaserPing(x: Float, y: Float) {
        val label = _state.value.duo.guestChar.ifBlank { _state.value.nickname }
        val ping = DuoLaserPing(
            id = nextPingId.getAndIncrement(),
            x = x.coerceIn(0f, 1f),
            y = y.coerceIn(0f, 1f),
            colorHex = "#38BDF8",
            label = label,
            sender = "guest",
            createdAtMs = SystemClock.elapsedRealtime(),
        )
        _state.update { it.copy(laserPings = (it.laserPings + ping).takeLast(8)) }
        if (rustActive) {
            rustCommand(RustDuoGuestCommands.simple("laser-ping") {
                put("x", x.toDouble()); put("y", y.toDouble()); put("color", "#38BDF8"); put("label", label)
            })
            return
        }
        sendControl(ValkyrDuoProtocol.encodeLaserPing(x, y, "guest", "#38BDF8", label))
    }

    private fun connectRust(relayUrl: String, roomCode: String, nickname: String, avatar: String, controllerOnly: Boolean) {
        val cleanAvatar = ValkyrDuoProtocol.sanitizeAvatarId(avatar)
        _state.value = ValkyrDuoGuestUiState(
            connecting = true,
            roomCode = roomCode,
            relayBaseUrl = relayUrl,
            nickname = nickname,
            avatar = cleanAvatar,
            controllerOnly = controllerOnly,
            videoStatusMessage = "Conectando con el anfitrión...",
        )
        configureDuoSessionLogs(appContext)
        val media = RustDuoGuestMedia(eglBase, { attachedRenderer }, ::onRustEvent)
        if (!runCatching { RustDuoGuestBridge.start(media) }.getOrDefault(false)) {
            _state.update { it.copy(connecting = false, errorMessage = "No se pudo iniciar Valkyr Duo con la conexión nativa.") }
            return
        }
        rustMedia = media
        startStatsTicker()
        val reply = rustCommand(RustDuoGuestCommands.join(roomCode, relayUrl, nickname, cleanAvatar, controllerOnly))
        if (reply?.get("type")?.jsonPrimitive?.contentOrNull != "valkyr-duo-guest-joined") {
            val message = reply?.get("message")?.jsonPrimitive?.contentOrNull ?: "No se pudo unir a la sala."
            disconnect()
            _state.update { it.copy(errorMessage = message) }
            return
        }
        laserCleanupJob?.cancel()
        laserCleanupJob = scope.launch {
            while (isActive) {
                delay(300L)
                val cutoff = SystemClock.elapsedRealtime() - 2_200L
                if (_state.value.laserPings.any { it.createdAtMs < cutoff }) {
                    _state.update { st -> st.copy(laserPings = st.laserPings.filter { it.createdAtMs >= cutoff }) }
                }
            }
        }
    }

    private fun rustCommand(json: String): JsonObject? =
        runCatching { ValkyrDuoProtocol.parseJsonObject(RustDuoGuestBridge.command(json)) }.getOrNull()

    private fun onRustEvent(json: String) {
        val event = ValkyrDuoProtocol.parseJsonObject(json) ?: return
        if (event["event"]?.jsonPrimitive?.contentOrNull == "dice") {
            dice.onEngineEvent(event)
            return
        }
        _state.update { it.withRustGuestEvent(event, SystemClock.elapsedRealtime()) { nextPingId.getAndIncrement() } }
        if (event["event"]?.jsonPrimitive?.contentOrNull == "banner") {
            bannerJob?.cancel()
            bannerJob = scope.launch {
                delay(2_400L)
                _state.update { it.copy(bannerMessage = "") }
            }
        }
    }

    private fun showBanner(message: String, accentHex: String) {
        _state.update { it.copy(bannerMessage = message, bannerAccentHex = accentHex) }
        bannerJob?.cancel()
        bannerJob = scope.launch {
            delay(2_400L)
            _state.update { it.copy(bannerMessage = "") }
        }
    }
}

/**
 * Android Host client for Valkyr Duo.
 * Runs inside an active GeForce NOW stream on Android, taps GFN's decoded VideoTrack via VideoSink -> VideoSource
 * (hardware H.264 encoder) and routes Guest inputs cleanly through [ValkyrDuoArbiter].
 */
internal class ValkyrDuoHostClient(
    context: Context,
    val arbiter: ValkyrDuoArbiter,
    private val onRoutedInput: (DuoRoutedInput) -> Unit,
    /** True when the game runs on the Rust engine over NVST: host Duo there, without re-encoding. */
    private val useRustHost: () -> Boolean = { false },
) : VideoSink {
    @Volatile private var rustActive = false
    val dice = DuoDiceSession()
    val diceAvailable: Boolean get() = rustActive
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _state = MutableStateFlow(ValkyrDuoHostUiState())
    val state: StateFlow<ValkyrDuoHostUiState> = _state.asStateFlow()

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var dataChannel: DataChannel? = null
    private var webSocket: WebSocket? = null
    private var iceServers: List<PeerConnection.IceServer> = parseIceServers(null)
    private var watchdogJob: Job? = null
    private var bannerJob: Job? = null
    private var requestJob: Job? = null
    private val nextPingId = AtomicLong(1L)

    override fun onFrame(frame: VideoFrame) {
        val observer = videoSource?.capturerObserver ?: return
        if (!_state.value.active || !_state.value.guestConnected) return
        if (_state.value.duo.videoMode != DuoVideoMode.WebRtc) return
        frame.retain()
        try {
            observer.onFrameCaptured(frame)
        } finally {
            frame.release()
        }
    }

    fun start(
        relayUrl: String,
        hostName: String,
        gameTitle: String,
        mode: DuoMode = DuoMode.Relay,
        videoMode: DuoVideoMode = DuoVideoMode.WebRtc,
        hostChar: String = "",
        guestChar: String = "",
        allowGuestKbMouse: Boolean = true,
        hostAvatar: String = "",
    ) {
        stop()
        val cleanRelay = relayUrl.trim()
        if (cleanRelay.isEmpty()) {
            _state.update {
                it.copy(errorMessage = "Configura la URL del servidor Valkyr Duo Relay (Cloudflare Workers).")
            }
            return
        }
        if (useRustHost()) {
            startRust(cleanRelay, hostName, gameTitle, mode, videoMode, hostChar, guestChar, allowGuestKbMouse, hostAvatar)
            return
        }
        val roomCode = ValkyrDuoProtocol.generateRoomCode()
        val (wsUrl, inviteUrl) = ValkyrDuoProtocol.buildRelayUrls(cleanRelay, roomCode)
        val effectiveHost = hostName.trim().take(24).ifBlank { "Anfitrión" }
        val initialDuo = DuoStateSnapshot(
            mode = mode,
            turn = DuoTurn.Host,
            hostName = effectiveHost,
            guestName = "Invitado",
            hostChar = hostChar.trim().take(24),
            guestChar = guestChar.trim().take(24),
            gameTitle = gameTitle.trim().take(48),
            videoMode = videoMode,
            allowGuestKbMouse = allowGuestKbMouse,
        )
        arbiter.activate(mode, DuoTurn.Host, allowGuestKbMouse)

        _state.value = ValkyrDuoHostUiState(
            active = true,
            connecting = true,
            roomCode = roomCode,
            inviteUrl = inviteUrl,
            hostAvatar = ValkyrDuoProtocol.sanitizeAvatarId(hostAvatar),
            duo = initialDuo,
        )

        val request = Request.Builder().url(wsUrl).build()
        webSocket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    _state.update { it.copy(connecting = false, errorMessage = "") }
                    webSocket.send(ValkyrDuoProtocol.encodeHello("host", effectiveHost, "android", gameTitle, _state.value.hostAvatar))
                    startLoops()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val obj = ValkyrDuoProtocol.parseJsonObject(text) ?: return
                    handleIncoming(obj)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (this@ValkyrDuoHostClient.webSocket !== webSocket) return
                    handleStopInternal(t.message ?: "Error al conectar con el servidor Relay")
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (this@ValkyrDuoHostClient.webSocket !== webSocket) return
                    handleStopInternal("")
                }
            },
        )
    }

    fun stop() {
        handleStopInternal("")
    }

    private fun handleStopInternal(error: String) {
        dice.reset()
        if (rustActive) {
            rustActive = false
            RustDuoHostLink.active = false
            watchdogJob?.cancel()
            runCatching { RustDuoBridge.stop() }
            _state.update {
                it.copy(active = false, connecting = false, guestConnected = false, pendingRequestMessage = "", rttMs = -1, errorMessage = error)
            }
            return
        }
        watchdogJob?.cancel()
        watchdogJob = null
        bannerJob?.cancel()
        requestJob?.cancel()
        cleanupPeer()
        val ws = webSocket
        webSocket = null
        ws?.close(1000, "Host stopped")
        arbiter.deactivate().forEach(onRoutedInput)
        _state.update {
            it.copy(
                active = false,
                connecting = false,
                guestConnected = false,
                pendingRequestMessage = "",
                rttMs = -1,
                errorMessage = error,
            )
        }
    }

    fun release() {
        stop()
        factory?.dispose()
        factory = null
        runCatching { eglBase?.release() }
        eglBase = null
        scope.cancel()
    }

    private fun startLoops() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(150L)
                ticks += 1
                val now = SystemClock.elapsedRealtime()
                arbiter.watchdogTick(now).forEach(onRoutedInput)
                val cutoff = now - 2_200L
                if (_state.value.laserPings.any { it.createdAtMs < cutoff }) {
                    _state.update { st -> st.copy(laserPings = st.laserPings.filter { it.createdAtMs >= cutoff }) }
                }
                if (ticks % 13 == 0 && _state.value.guestConnected) {
                    sendControl(ValkyrDuoProtocol.encodePing(System.currentTimeMillis()))
                }
            }
        }
    }

    private fun sendControl(text: String) {
        val dc = dataChannel
        if (dc != null && dc.state() == DataChannel.State.OPEN) {
            val bytes = text.toByteArray(StandardCharsets.UTF_8)
            if (dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))) return
        }
        webSocket?.send(text)
    }

    private fun broadcastState() {
        sendControl(ValkyrDuoProtocol.encodeDuoState(_state.value.duo))
    }

    fun setMode(mode: DuoMode) {
        if (rustActive) {
            rustCommand(RustDuoCommands.simple("set-mode") { put("mode", mode.wire) })
            _state.update { it.copy(duo = it.duo.copy(mode = mode)) }
            return
        }
        arbiter.setMode(mode).forEach(onRoutedInput)
        _state.update { it.copy(duo = it.duo.copy(mode = mode)) }
        broadcastState()
    }

    fun setTurn(turn: DuoTurn) {
        if (rustActive) {
            rustCommand(RustDuoCommands.simple("set-turn") { put("turn", turn.wire) })
        } else {
            arbiter.setTurn(turn).forEach(onRoutedInput)
        }
        _state.update { it.copy(duo = it.duo.copy(turn = turn)) }
        if (!rustActive) broadcastState()
        val d = _state.value.duo
        if (turn == DuoTurn.Guest) {
            showBanner("🔄 Mando cedido a ${d.guestChar.ifBlank { d.guestName }}", "#38BDF8")
        } else {
            showBanner("🎮 Tu turno · ${d.hostChar.ifBlank { d.hostName }}", "#10B981")
        }
    }

    fun openDice() {
        if (rustActive) rustCommand(RustDuoCommands.simple("dice") { put("op", "open") })
    }

    /** A command built by the dice page (see [DuoDiceOverlay]). */
    fun diceCommand(json: String) {
        if (rustActive) rustCommand(json)
    }

    fun toggleTurn() {
        val next = if (_state.value.duo.turn == DuoTurn.Guest) DuoTurn.Host else DuoTurn.Guest
        setTurn(next)
    }

    fun setCharacters(hostChar: String, guestChar: String) {
        if (rustActive) {
            rustCommand(RustDuoCommands.simple("set-characters") { put("hostChar", hostChar); put("guestChar", guestChar) })
        }
        _state.update {
            it.copy(duo = it.duo.copy(hostChar = hostChar.trim().take(24), guestChar = guestChar.trim().take(24)))
        }
        if (!rustActive) broadcastState()
    }

    fun setVideoMode(videoMode: DuoVideoMode) {
        if (rustActive) {
            rustCommand(RustDuoCommands.simple("set-video-mode") { put("videoMode", videoMode.wire) })
            _state.update { it.copy(duo = it.duo.copy(videoMode = videoMode)) }
            return
        }
        _state.update { it.copy(duo = it.duo.copy(videoMode = videoMode)) }
        if (videoMode == DuoVideoMode.ControllerOnly) {
            cleanupPeer()
        } else if (_state.value.guestConnected && peerConnection == null) {
            startWebRtcOffer()
        }
        broadcastState()
    }

    fun setAllowGuestKbMouse(allow: Boolean) {
        if (rustActive) {
            rustCommand(RustDuoCommands.simple("set-allow-kb-mouse") { put("allow", allow) })
            _state.update { it.copy(duo = it.duo.copy(allowGuestKbMouse = allow)) }
            return
        }
        arbiter.setAllowGuestKbMouse(allow).forEach(onRoutedInput)
        _state.update { it.copy(duo = it.duo.copy(allowGuestKbMouse = allow)) }
        broadcastState()
    }

    fun respondControlRequest(accepted: Boolean) {
        requestJob?.cancel()
        _state.update { it.copy(pendingRequestMessage = "") }
        if (rustActive) {
            rustCommand(RustDuoCommands.simple("respond-request") { put("accepted", accepted) })
            if (accepted) _state.update { it.copy(duo = it.duo.copy(turn = DuoTurn.Guest)) }
            return
        }
        sendControl(ValkyrDuoProtocol.encodeRequestResponse(accepted))
        if (accepted) setTurn(DuoTurn.Guest)
    }

    fun sendLaserPing(x: Float, y: Float) {
        val d = _state.value.duo
        val label = d.hostChar.ifBlank { d.hostName }
        val ping = DuoLaserPing(
            id = nextPingId.getAndIncrement(),
            x = x.coerceIn(0f, 1f),
            y = y.coerceIn(0f, 1f),
            colorHex = "#FF3B5C",
            label = label,
            sender = "host",
            createdAtMs = SystemClock.elapsedRealtime(),
        )
        _state.update { it.copy(laserPings = (it.laserPings + ping).takeLast(8)) }
        if (rustActive) {
            rustCommand(RustDuoCommands.simple("laser-ping") {
                put("x", x.toDouble()); put("y", y.toDouble()); put("color", "#FF3B5C"); put("label", label)
            })
            return
        }
        sendControl(ValkyrDuoProtocol.encodeLaserPing(x, y, "host", "#FF3B5C", label))
    }

    private fun startRust(
        relayUrl: String, hostName: String, gameTitle: String, mode: DuoMode, videoMode: DuoVideoMode,
        hostChar: String, guestChar: String, allowGuestKbMouse: Boolean, hostAvatar: String,
    ) {
        val effectiveHost = hostName.trim().take(24).ifBlank { "Anfitrión" }
        val cleanAvatar = ValkyrDuoProtocol.sanitizeAvatarId(hostAvatar)
        _state.value = ValkyrDuoHostUiState(
            active = true,
            connecting = true,
            hostAvatar = cleanAvatar,
            duo = DuoStateSnapshot(
                mode = mode, turn = DuoTurn.Host, hostName = effectiveHost, hostChar = hostChar.trim().take(24),
                guestChar = guestChar.trim().take(24), gameTitle = gameTitle.trim().take(48), videoMode = videoMode,
                allowGuestKbMouse = allowGuestKbMouse,
            ),
        )
        configureDuoSessionLogs(appContext)
        val started = runCatching { RustDuoBridge.start(this) }.getOrDefault(false)
        if (!started) {
            _state.update { it.copy(active = false, connecting = false, errorMessage = "No se pudo iniciar Valkyr Duo con la conexión nativa.") }
            return
        }
        rustActive = true
        RustDuoHostLink.active = true
        val reply = rustCommand(
            RustDuoCommands.start(relayUrl, effectiveHost, cleanAvatar, gameTitle, mode, videoMode, hostChar, guestChar, allowGuestKbMouse),
        )
        val data = reply?.get("data") as? JsonObject
        if (reply?.get("type")?.jsonPrimitive?.contentOrNull != "valkyr-duo-started" || data == null) {
            val message = reply?.get("message")?.jsonPrimitive?.contentOrNull ?: "Valkyr Duo no pudo crear la sala."
            handleStopInternal(message)
            return
        }
        _state.update {
            it.copy(
                roomCode = data["roomCode"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                inviteUrl = data["inviteUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(300L)
                val cutoff = SystemClock.elapsedRealtime() - 2_200L
                if (_state.value.laserPings.any { it.createdAtMs < cutoff }) {
                    _state.update { st -> st.copy(laserPings = st.laserPings.filter { it.createdAtMs >= cutoff }) }
                }
            }
        }
    }

    private fun rustCommand(json: String): JsonObject? =
        runCatching { ValkyrDuoProtocol.parseJsonObject(RustDuoBridge.command(json)) }.getOrNull()

    /** Called by the Rust engine (any thread) with one `valkyr-duo-event` JSON object. */
    @androidx.annotation.Keep
    fun onDuoEvent(json: String) {
        val event = ValkyrDuoProtocol.parseJsonObject(json) ?: return
        if (event["event"]?.jsonPrimitive?.contentOrNull == "dice") {
            dice.onEngineEvent(event)
            return
        }
        val before = _state.value
        _state.update { it.withRustDuoEvent(event, SystemClock.elapsedRealtime()) { nextPingId.getAndIncrement() } }
        val after = _state.value
        if (!before.guestConnected && after.guestConnected) {
            showBanner("${after.guestName.ifBlank { "Invitado" }} se unió a Valkyr Duo", "#8B5CF6")
        } else if (before.guestConnected && !after.guestConnected) {
            showBanner("Invitado desconectado · Control asegurado", "#F59E0B")
        }
    }

    private fun handleIncoming(obj: JsonObject) {
        val now = SystemClock.elapsedRealtime()
        when (obj["type"]?.jsonPrimitive?.contentOrNull) {
            "room_ready" -> {
                iceServers = parseIceServers(obj["iceServers"] as? JsonArray)
                val guestHere = obj["peerConnected"]?.jsonPrimitive?.booleanOrNull == true
                if (guestHere) {
                    val gName = obj["peerName"]?.jsonPrimitive?.contentOrNull ?: "Invitado"
                    onGuestJoined(gName, obj["peerAvatar"]?.jsonPrimitive?.contentOrNull)
                }
            }
            "peer_joined" -> {
                if (obj["role"]?.jsonPrimitive?.contentOrNull == "guest") {
                    val gName = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Invitado"
                    onGuestJoined(gName, obj["avatar"]?.jsonPrimitive?.contentOrNull)
                }
            }
            "peer_left" -> {
                if (obj["role"]?.jsonPrimitive?.contentOrNull == "guest") {
                    cleanupPeer()
                    arbiter.setGuestConnected(false).forEach(onRoutedInput)
                    _state.update {
                        it.copy(
                            guestConnected = false,
                            duo = it.duo.copy(turn = DuoTurn.Host),
                            rttMs = -1,
                            pendingRequestMessage = "",
                        )
                    }
                    showBanner("Invitado desconectado · Control asegurado", "#F59E0B")
                }
            }
            "sdp_answer" -> {
                val sdp = obj["sdp"]?.jsonPrimitive?.contentOrNull ?: return
                peerConnection?.setRemoteDescription(
                    DuoSdpObserver(),
                    SessionDescription(SessionDescription.Type.ANSWER, sdp),
                )
            }
            "ice_candidate" -> {
                val cand = obj["candidate"]?.jsonPrimitive?.contentOrNull ?: return
                val mid = obj["sdpMid"]?.jsonPrimitive?.contentOrNull ?: "0"
                val idx = obj["sdpMLineIndex"]?.jsonPrimitive?.intOrNull ?: 0
                peerConnection?.addIceCandidate(IceCandidate(mid, idx, cand))
            }
            "gamepad" -> {
                val pad = ValkyrDuoProtocol.decodeGamepad(obj)
                arbiter.submitGuestGamepad(pad, now)?.let(onRoutedInput)
            }
            "key" -> {
                val vk = obj["vk"]?.jsonPrimitive?.intOrNull ?: return
                val mods = obj["mods"]?.jsonPrimitive?.intOrNull ?: 0
                val down = obj["down"]?.jsonPrimitive?.booleanOrNull ?: false
                arbiter.submitGuestKey(vk, mods, down, now)?.let(onRoutedInput)
            }
            "mouse_rel" -> {
                val dx = obj["dx"]?.jsonPrimitive?.intOrNull ?: 0
                val dy = obj["dy"]?.jsonPrimitive?.intOrNull ?: 0
                arbiter.submitGuestMouseRel(dx, dy)?.let(onRoutedInput)
            }
            "mouse_btn" -> {
                val btn = obj["button"]?.jsonPrimitive?.intOrNull ?: return
                val down = obj["down"]?.jsonPrimitive?.booleanOrNull ?: false
                arbiter.submitGuestMouseButton(btn, down, now)?.let(onRoutedInput)
            }
            "mouse_wheel" -> {
                val dx = obj["dx"]?.jsonPrimitive?.intOrNull ?: 0
                val dy = obj["dy"]?.jsonPrimitive?.intOrNull ?: 0
                arbiter.submitGuestMouseWheel(dx, dy)?.let(onRoutedInput)
            }
            "request_control" -> {
                val gName = _state.value.guestName.ifBlank { "Invitado" }
                _state.update { it.copy(pendingRequestMessage = "✋ $gName pide el mando") }
                requestJob?.cancel()
                requestJob = scope.launch {
                    delay(12_000L)
                    _state.update { it.copy(pendingRequestMessage = "") }
                }
            }
            "panic_handoff" -> {
                arbiter.panicHandoff().forEach(onRoutedInput)
                _state.update {
                    it.copy(
                        duo = it.duo.copy(turn = DuoTurn.Host),
                        pendingRequestMessage = "",
                    )
                }
                broadcastState()
                showBanner("🆘 ¡Sálvame! ${_state.value.guestName} te devolvió el mando", "#FF3B5C")
            }
            "laser_ping" -> {
                val ping = ValkyrDuoProtocol.decodeLaserPing(obj, now, nextPingId.getAndIncrement()) ?: return
                _state.update { it.copy(laserPings = (it.laserPings + ping).takeLast(8)) }
            }
            "ping" -> {
                val ts = ValkyrDuoProtocol.decodeTimestamp(obj) ?: System.currentTimeMillis()
                sendControl(ValkyrDuoProtocol.encodePong(ts))
            }
            "pong" -> {
                val ts = ValkyrDuoProtocol.decodeTimestamp(obj) ?: return
                val rtt = (System.currentTimeMillis() - ts).coerceAtLeast(1L).toInt()
                _state.update { it.copy(rttMs = rtt) }
            }
        }
    }

    private fun onGuestJoined(name: String, avatar: String?) {
        arbiter.setGuestConnected(true)
        _state.update {
            it.copy(
                guestConnected = true,
                guestName = name,
                guestAvatar = ValkyrDuoProtocol.sanitizeAvatarId(avatar),
                duo = it.duo.copy(guestName = name),
            )
        }
        broadcastState()
        showBanner("$name se unió a Valkyr Duo", "#8B5CF6")
        if (_state.value.duo.videoMode == DuoVideoMode.WebRtc) {
            startWebRtcOffer()
        }
    }

    private fun ensureFactory(): PeerConnectionFactory {
        factory?.let { return it }
        WebRtcRuntime.ensureInitialized(appContext)
        val egl = eglBase ?: EglBase.create().also { eglBase = it }
        val created = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
        factory = created
        return created
    }

    private fun cleanupPeer() {
        runCatching { dataChannel?.close() }
        dataChannel = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { videoSource?.dispose() }
        videoSource = null
        runCatching { peerConnection?.close() }
        peerConnection = null
        _state.update { it.copy(transportPath = "WSS") }
    }

    private var hostDiagJob: Job? = null

    private fun startWebRtcOffer() {
        cleanupPeer()
        hostDiagJob?.cancel()
        hostDiagJob = scope.launch {
            for (wait in listOf(12_000L, 18_000L)) {
                delay(wait)
                peerConnection?.let { pcNow ->
                    ValkyrDuoDiag.collect(pcNow, "host", "after_offer_${wait / 1000}s") { webSocket?.send(it) }
                }
            }
        }
        val pcf = ensureFactory()
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
        }
        val pc = pcf.createPeerConnection(
            config,
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate?) {
                    if (candidate == null) return
                    webSocket?.send(
                        buildJsonObject {
                            put("type", "ice_candidate")
                            put("candidate", candidate.sdp)
                            put("sdpMid", candidate.sdpMid)
                            put("sdpMLineIndex", candidate.sdpMLineIndex)
                        }.toString(),
                    )
                }

                override fun onIceConnectionChange(s: PeerConnection.IceConnectionState?) {
                    if (s == PeerConnection.IceConnectionState.CONNECTED || s == PeerConnection.IceConnectionState.FAILED ||
                        s == PeerConnection.IceConnectionState.DISCONNECTED
                    ) {
                        peerConnection?.let { pcNow ->
                            ValkyrDuoDiag.collect(pcNow, "host", "ice_${s.name.lowercase()}") { webSocket?.send(it) }
                        }
                    }
                    if (s == PeerConnection.IceConnectionState.CONNECTED || s == PeerConnection.IceConnectionState.COMPLETED) {
                        _state.update { it.copy(transportPath = if (dataChannel?.state() == DataChannel.State.OPEN) "P2P" else "WebRTC") }
                    }
                }

                override fun onSignalingChange(s: PeerConnection.SignalingState?) = Unit
                override fun onIceConnectionReceivingChange(b: Boolean) = Unit
                override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) = Unit
                override fun onIceCandidatesRemoved(c: Array<out IceCandidate>?) = Unit
                override fun onAddStream(s: MediaStream?) = Unit
                override fun onRemoveStream(s: MediaStream?) = Unit
                override fun onDataChannel(c: DataChannel?) = Unit
                override fun onRenegotiationNeeded() = Unit
                override fun onAddTrack(r: RtpReceiver?, s: Array<out MediaStream>?) = Unit
            },
        ) ?: return

        peerConnection = pc
        val source = pcf.createVideoSource(false)
        videoSource = source
        val track = pcf.createVideoTrack("valkyr-duo-video", source)
        track.setEnabled(true)
        localVideoTrack = track
        pc.addTrack(track, listOf("valkyr-duo"))

        val dcInit = DataChannel.Init().apply {
            ordered = true
        }
        val dc = pc.createDataChannel("valkyr-duo", dcInit)
        dataChannel = dc
        dc.registerObserver(
            object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) = Unit
                override fun onStateChange() {
                    val path = if (dc.state() == DataChannel.State.OPEN) "P2P" else "WSS"
                    _state.update { it.copy(transportPath = path) }
                }

                override fun onMessage(buffer: DataChannel.Buffer?) {
                    val buf = buffer?.data ?: return
                    val bytes = ByteArray(buf.remaining())
                    buf.get(bytes)
                    val txt = String(bytes, StandardCharsets.UTF_8)
                    ValkyrDuoProtocol.parseJsonObject(txt)?.let(::handleIncoming)
                }
            },
        )

        pc.createOffer(
            DuoSdpObserver(
                onCreated = { offer ->
                    pc.setLocalDescription(
                        DuoSdpObserver(
                            onSet = {
                                webSocket?.send(
                                    buildJsonObject {
                                        put("type", "sdp_offer")
                                        put("sdp", offer.description)
                                    }.toString(),
                                )
                            },
                        ),
                        offer,
                    )
                },
            ),
            MediaConstraints(),
        )
    }

    private fun showBanner(message: String, accentHex: String) {
        _state.update { it.copy(bannerMessage = message, bannerAccentHex = accentHex) }
        bannerJob?.cancel()
        bannerJob = scope.launch {
            delay(2_400L)
            _state.update { it.copy(bannerMessage = "") }
        }
    }
}

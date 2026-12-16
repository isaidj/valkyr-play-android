package com.opencloudgaming.opennow

import androidx.annotation.Keep
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.webrtc.EglBase
import org.webrtc.VideoCodecInfo
import org.webrtc.VideoCodecStatus
import org.webrtc.VideoDecoder
import org.webrtc.VideoSink
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/** The desktop's Valkyr Duo guest, running inside the Rust engine. */
@Keep
internal object RustDuoGuestBridge {
    @JvmStatic external fun start(callback: Any): Boolean
    @JvmStatic external fun command(json: String): String
    @JvmStatic external fun gamepad(
        controllerId: Int, bitmap: Int, buttons: Int, lt: Int, rt: Int, lx: Int, ly: Int, rx: Int, ry: Int,
    )
    /** 0 = needs a keyframe, 1 = first picture shown. */
    @JvmStatic external fun mediaFeedback(kind: Int): Boolean
    @JvmStatic external fun stop()
}

/** Rust guest only with the Rust engine selected and its library loaded. */
internal fun guestUsesRust(useRustEngine: Boolean, rustAvailable: Boolean): Boolean = useRustEngine && rustAvailable

/**
 * After a lost packet or a rejected frame the decoder has no reference picture: drop deltas until
 * a keyframe arrives and ask the host for one once (not on every frame).
 */
internal class GuestDecodeGate {
    private var needsKeyframe = true
    private var asked = false

    /** Returns whether to decode this frame; [askKeyframe] runs at most once per gap. */
    fun admit(keyframe: Boolean, contiguous: Boolean, askKeyframe: () -> Unit): Boolean {
        if (!contiguous) needsKeyframe = true
        if (needsKeyframe && !keyframe) {
            if (!asked) {
                asked = true
                askKeyframe()
            }
            return false
        }
        return true
    }

    fun decoded(accepted: Boolean) {
        needsKeyframe = !accepted
        if (accepted) asked = false
    }
}

/**
 * Receives the guest's frames from the engine (same callback signature as NVST): decodes video with
 * the app's hardware decoder into the guest renderer and plays Opus audio.
 */
internal class RustDuoGuestMedia(
    private val eglBase: EglBase,
    private val sink: () -> VideoSink?,
    private val onEvent: (String) -> Unit,
) {
    @Volatile private var stopped = false
    private var decoder: VideoDecoder? = null
    private var decoderCodec: String? = null
    private var input: NvstDecoderInput? = null
    private val audioLock = Any()
    private var audio: NvstAudioOutput? = null
    private val gate = GuestDecodeGate()
    private val firstPicture = AtomicBoolean(false)
    private val decodeInfo = VideoDecoder.DecodeInfo(false, 0)
    private val factory by lazy { OpenNowVideoDecoderFactory(eglBase.eglBaseContext) }

    @Keep fun onDuoEvent(json: String) {
        if (!stopped) onEvent(json)
    }

    @Keep fun onGuestMediaStart(codec: String) {
        stopped = false
        releaseDecoder()
        firstPicture.set(false)
        NativeInputDiagnostics.addRetained("duo.guest-media", "Rust guest media start codec=$codec")
    }

    @Keep fun onGuestMediaStop() {
        releaseDecoder()
        synchronized(audioLock) {
            runCatching { audio?.close() }
            audio = null
        }
    }

    /**
     * The engine calls this from two threads: one for audio and one for video. Each kind has its
     * own lock so a slow video decode never holds up the audio.
     */
    @Keep fun onNativeMedia(codec: String, bytes: ByteBuffer, timestampNs: Long, keyframe: Boolean, contiguous: Boolean): Boolean {
        if (stopped) return false
        if (codec.equals("opus", true)) {
            synchronized(audioLock) {
                val output = audio ?: NvstAudioOutput(lowLatencyGameAudio = true, recordingAudio = {}).also { audio = it }
                output.feed(bytes, timestampNs / 1000, false)
                output.drain()
            }
            return true
        }
        return decodeVideo(codec, bytes, timestampNs, keyframe, contiguous)
    }

    @Synchronized
    private fun decodeVideo(codec: String, bytes: ByteBuffer, timestampNs: Long, keyframe: Boolean, contiguous: Boolean): Boolean {
        if (!gate.admit(keyframe, contiguous) { RustDuoGuestBridge.mediaFeedback(0) }) return false
        val active = decoder?.takeIf { decoderCodec == codec } ?: run {
            releaseDecoder()
            val created = factory.createDecoder(VideoCodecInfo(codec, emptyMap(), emptyList())) ?: return false
            val status = created.initDecode(VideoDecoder.Settings(2, 1920, 1080), VideoDecoder.Callback { frame, _, _ ->
                if (!stopped) {
                    sink()?.onFrame(frame)
                    if (firstPicture.compareAndSet(false, true)) RustDuoGuestBridge.mediaFeedback(1)
                }
            })
            if (status != VideoCodecStatus.OK) {
                runCatching { created.release() }
                return false
            }
            decoder = created
            decoderCodec = codec
            // Always copy: the engine's buffer is only valid during this call.
            input = NvstDecoderInput(borrowInput = false)
            created
        }
        val image = checkNotNull(input).frame(bytes, timestampNs, keyframe)
        return try {
            val accepted = nvstDecodeAccepted(active.decode(image, decodeInfo))
            gate.decoded(accepted)
            if (!accepted) RustDuoGuestBridge.mediaFeedback(0)
            accepted
        } finally {
            image.release()
        }
    }

    @Synchronized
    private fun releaseDecoder() {
        runCatching { decoder?.release() }
        decoder = null
        decoderCodec = null
        input = null
    }

    fun close() {
        stopped = true
        onGuestMediaStop()
    }
}

internal object RustDuoGuestCommands {
    fun join(codeOrInvite: String, relayUrl: String, nickname: String, avatar: String, controllerOnly: Boolean): String =
        buildJsonObject {
            put("id", "join")
            put("action", "join")
            put("codeOrInvite", codeOrInvite)
            put("relayUrl", relayUrl)
            put("nickname", nickname)
            put("avatar", avatar)
            put("controllerOnly", controllerOnly)
        }.toString()

    fun simple(action: String, build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}): String =
        buildJsonObject {
            put("id", action)
            put("action", action)
            build()
        }.toString()
}

/** Applies one `valkyr-duo-guest-event` from the Rust guest to the state the guest screen renders. */
internal fun ValkyrDuoGuestUiState.withRustGuestEvent(event: JsonObject, nowMs: Long, nextPingId: () -> Long): ValkyrDuoGuestUiState {
    fun str(key: String) = event[key]?.jsonPrimitive?.contentOrNull
    fun bool(key: String) = event[key]?.jsonPrimitive?.booleanOrNull
    return when (str("event")) {
        "status" -> {
            val active = bool("active") ?: connected
            val hostConnected = bool("hostConnected") ?: hostConnected
            copy(
                connected = active,
                connecting = bool("connecting") ?: connecting,
                roomCode = str("roomCode")?.takeIf { it.isNotBlank() } ?: roomCode,
                relayBaseUrl = str("relayUrl")?.takeIf { it.isNotBlank() } ?: relayBaseUrl,
                hostConnected = hostConnected,
                hostAvatar = ValkyrDuoProtocol.sanitizeAvatarId(str("hostAvatar")),
                controllerOnly = bool("controllerOnly") ?: controllerOnly,
                hasVideoFrame = bool("hasVideo") ?: hasVideoFrame,
                transportPath = (str("transportPath") ?: transportPath).uppercase(),
                rttMs = event["rttMs"]?.jsonPrimitive?.intOrNull ?: if (hostConnected) rttMs else -1,
                duo = duo.copy(
                    mode = DuoMode.fromWire(str("mode") ?: duo.mode.wire),
                    turn = DuoTurn.fromWire(str("turn") ?: duo.turn.wire),
                    hostName = str("hostName")?.takeIf { it.isNotBlank() } ?: duo.hostName,
                    hostChar = str("hostChar") ?: duo.hostChar,
                    guestChar = str("guestChar") ?: duo.guestChar,
                    gameTitle = str("gameTitle") ?: duo.gameTitle,
                    videoMode = DuoVideoMode.fromWire(str("videoMode") ?: duo.videoMode.wire),
                    allowGuestKbMouse = bool("allowGuestKbMouse") ?: duo.allowGuestKbMouse,
                ),
            )
        }
        "rtt" -> copy(rttMs = event["rttMs"]?.jsonPrimitive?.intOrNull ?: rttMs)
        "banner" -> copy(bannerMessage = str("message").orEmpty(), bannerAccentHex = str("accent") ?: bannerAccentHex)
        "request-response" -> copy(pendingRequest = false)
        "error" -> copy(errorMessage = str("message").orEmpty(), connecting = false)
        "stopped" -> copy(connected = false, connecting = false, hostConnected = false, hasVideoFrame = false, pendingRequest = false, rttMs = -1)
        "laser-ping" -> {
            val ping = DuoLaserPing(
                id = nextPingId(),
                x = (event["x"]?.jsonPrimitive?.doubleOrNull ?: 0.5).toFloat().coerceIn(0f, 1f),
                y = (event["y"]?.jsonPrimitive?.doubleOrNull ?: 0.5).toFloat().coerceIn(0f, 1f),
                colorHex = str("color") ?: "#FF3B5C",
                label = str("label") ?: duo.hostName,
                sender = str("sender") ?: "host",
                createdAtMs = nowMs,
            )
            copy(laserPings = (laserPings + ping).takeLast(8))
        }
        else -> this
    }
}

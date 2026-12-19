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
import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** The desktop's Valkyr Duo guest, running inside the Rust engine. */
@Keep
internal object RustDuoGuestBridge {
    @JvmStatic external fun start(callback: Any): Boolean
    @JvmStatic external fun command(json: String): String
    @JvmStatic external fun gamepad(
        controllerId: Int, bitmap: Int, buttons: Int, lt: Int, rt: Int, lx: Int, ly: Int, rx: Int, ry: Int,
    )
    /** Keyboard and mouse; the host applies them only while it allows the guest's keyboard and mouse. */
    @JvmStatic external fun key(virtualKey: Int, modifiers: Int, pressed: Boolean)
    @JvmStatic external fun mouseMove(dx: Int, dy: Int)
    /** 1 left, 2 middle, 3 right. */
    @JvmStatic external fun mouseButton(button: Int, pressed: Boolean)
    /** 120 = one notch up. */
    @JvmStatic external fun mouseWheel(dx: Int, dy: Int)
    /** 0 = needs a keyframe, 1 = first picture shown. */
    @JvmStatic external fun mediaFeedback(kind: Int): Boolean
    @JvmStatic external fun decoderStats(epoch: Long, json: String)
    @JvmStatic external fun stop()
    /** Where the engine writes one JSON-lines log per Duo session (guest and host). */
    @JvmStatic external fun setLogDir(path: String)
}

/** Duo session logs: Android/data/<app>/files/duo-sessions, reachable over USB file transfer. */
internal fun configureDuoSessionLogs(context: android.content.Context) {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    runCatching { RustDuoGuestBridge.setLogDir(java.io.File(base, "duo-sessions").absolutePath) }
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

/** What the Duo guest is receiving and showing, refreshed about once a second. */
internal data class DuoGuestStats(
    val codec: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val receivedFps: Double = 0.0,
    val shownFps: Double = 0.0,
    val videoMbps: Double = 0.0,
    val audioPacketsPerSec: Double = 0.0,
    /** Kotlin video entry to decoder callback, before rendering. */
    val pipelineMsAvg: Long = -1,
    val pipelineMsMax: Long = -1,
    val keyframes: Long = 0,
    val gaps: Long = 0,
    val dropped: Long = 0,
    val waiting: Long = 0,
    val rejected: Long = 0,
    val initFailed: Long = 0,
    val samples: Long = 0,
    val windowMs: Long = 0,
)

// Periodic IO ticker only. Totals survive skipped samples within a media session.
internal fun DuoGuestStats.wire(thermal: Int?) = buildJsonObject {
    put("ms", windowMs)
    put("fps", Math.round(shownFps * 10) / 10.0)
    put("n", samples)
    if (samples > 0) {
        put("avg", pipelineMsAvg)
        put("max", pipelineMsMax)
    }
    if (codec.isNotEmpty()) put("codec", codec.take(12))
    if (width > 0 && height > 0) {
        put("w", width)
        put("h", height)
    }
    put("gaps", gaps)
    put("wait", waiting)
    put("reject", rejected)
    put("init", initFailed)
    if (thermal != null && thermal in 0..6) put("thermal", thermal)
}

internal enum class GuestDrop { WAIT, REJECT, INIT }

/** Counts frames on the media threads (lock-free) and turns them into [DuoGuestStats]. */
internal class DuoGuestStatsCollector(
    val epoch: Long = 0,
    private val nowMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private val videoFrames = AtomicLong()
    private val videoBytes = AtomicLong()
    private val audioPackets = AtomicLong()
    private val shownFrames = AtomicLong()
    private val keyframes = AtomicLong()
    private val gaps = AtomicLong()
    private val waiting = AtomicLong()
    private val rejected = AtomicLong()
    private val initFailed = AtomicLong()
    // Drain count (16 bits), sum (28) and maximum (20) together across threads.
    private val pipeline = AtomicLong()
    private val arrivals = ConcurrentHashMap<Long, Long>()
    @Volatile var codec: String = ""
    @Volatile private var width = 0
    @Volatile private var height = 0
    private var lastAt = nowMs()
    private var last = LongArray(4)

    fun onVideo(codec: String, bytes: Int, timestampNs: Long, keyframe: Boolean, contiguous: Boolean) {
        this.codec = codec
        videoFrames.incrementAndGet()
        videoBytes.addAndGet(bytes.toLong())
        if (keyframe) keyframes.incrementAndGet()
        if (!contiguous) gaps.incrementAndGet()
        if (arrivals.size > 512) arrivals.clear()
        arrivals[timestampNs / 1000] = nowMs()
    }

    fun onAudio() { audioPackets.incrementAndGet() }

    fun onDropped(timestampNs: Long, reason: GuestDrop) {
        when (reason) {
            GuestDrop.WAIT -> waiting
            GuestDrop.REJECT -> rejected
            GuestDrop.INIT -> initFailed
        }.incrementAndGet()
        arrivals.remove(timestampNs / 1000)
    }

    fun onShown(timestampNs: Long, width: Int, height: Int) {
        shownFrames.incrementAndGet()
        this.width = width
        this.height = height
        // MediaCodec carries presentation time in µs, so match on µs.
        val arrived = arrivals.remove(timestampNs / 1000) ?: return
        val ms = nowMs() - arrived
        pipeline.accumulateAndGet(ms) { packed, delay ->
            val count = packed and 0xffffL
            val sum = (packed ushr 16) and 0xfffffffL
            if (delay !in 0L..0xfffffL || count == 0xffffL || sum + delay > 0xfffffffL) packed
            else (maxOf(packed ushr 44, delay) shl 44) or
                ((sum + delay) shl 16) or (count + 1)
        }
    }

    /** Rates since the previous call. */
    @Synchronized
    fun snapshot(): DuoGuestStats {
        val now = nowMs()
        val elapsed = (now - lastAt).coerceAtLeast(1)
        val secs = elapsed / 1000.0
        val cur = longArrayOf(videoFrames.get(), shownFrames.get(), videoBytes.get(), audioPackets.get())
        val d = LongArray(4) { cur[it] - last[it] }
        last = cur
        lastAt = now
        val packed = pipeline.getAndSet(0)
        val count = packed and 0xffffL
        val sum = (packed ushr 16) and 0xfffffffL
        val max = packed ushr 44
        return DuoGuestStats(
            codec = codec,
            width = width,
            height = height,
            receivedFps = d[0] / secs,
            shownFps = d[1] / secs,
            videoMbps = d[2] * 8.0 / 1_000_000.0 / secs,
            audioPacketsPerSec = d[3] / secs,
            pipelineMsAvg = if (count > 0) sum / count else -1,
            pipelineMsMax = if (count > 0) max else -1,
            keyframes = keyframes.get(),
            gaps = gaps.get(),
            dropped = waiting.get() + rejected.get() + initFailed.get(),
            waiting = waiting.get(),
            rejected = rejected.get(),
            initFailed = initFailed.get(),
            samples = count,
            windowMs = elapsed,
        )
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
    @Volatile var stats = DuoGuestStatsCollector()
        private set

    @Keep fun onDuoEvent(json: String) {
        if (!stopped) onEvent(json)
    }

    @Keep fun onGuestMediaStart(codec: String, epoch: Long) {
        stopped = false
        releaseDecoder()
        stats = DuoGuestStatsCollector(epoch)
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
            stats.onAudio()
            synchronized(audioLock) {
                val output = audio ?: NvstAudioOutput(lowLatencyGameAudio = true, recordingAudio = {}).also { audio = it }
                // The engine marks the packet after a network gap: conceal what was lost.
                if (!contiguous) output.conceal(1)
                output.feed(bytes, timestampNs / 1000, false)
                output.drain()
            }
            return true
        }
        return decodeVideo(codec, bytes, timestampNs, keyframe, contiguous)
    }

    @Synchronized
    private fun decodeVideo(codec: String, bytes: ByteBuffer, timestampNs: Long, keyframe: Boolean, contiguous: Boolean): Boolean {
        val stats = this.stats
        stats.onVideo(codec, bytes.remaining(), timestampNs, keyframe, contiguous)
        if (!gate.admit(keyframe, contiguous) { RustDuoGuestBridge.mediaFeedback(0) }) {
            stats.onDropped(timestampNs, GuestDrop.WAIT)
            return false
        }
        val active = decoder?.takeIf { decoderCodec == codec } ?: run {
            releaseDecoder()
            val created = factory.createDecoder(VideoCodecInfo(codec, emptyMap(), emptyList())) ?: run {
                stats.onDropped(timestampNs, GuestDrop.INIT)
                return false
            }
            val status = created.initDecode(VideoDecoder.Settings(2, 1920, 1080), VideoDecoder.Callback { frame, _, _ ->
                if (!stopped) {
                    stats.onShown(frame.timestampNs, frame.rotatedWidth, frame.rotatedHeight)
                    sink()?.onFrame(frame)
                    if (firstPicture.compareAndSet(false, true)) RustDuoGuestBridge.mediaFeedback(1)
                }
            })
            if (status != VideoCodecStatus.OK) {
                stats.onDropped(timestampNs, GuestDrop.INIT)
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
            if (!accepted) {
                stats.onDropped(timestampNs, GuestDrop.REJECT)
                RustDuoGuestBridge.mediaFeedback(0)
            }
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
                adaptiveKbps = if (hostConnected) adaptiveKbps else 0,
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
        "quality" -> copy(
            adaptiveKbps = if (bool("adapted") == true) {
                event["kbps"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 6000) ?: 0
            } else 0,
        )
        "health" -> copy(
            healthSummary = "${str("videoGap")} / ${str("audioGap")} ms · ${str("inputBatch")}",
            lowerRateSuggested = bool("advise") == true,
        )
        "latency" -> copy(networkExcessMs = event["excessMs"]?.jsonPrimitive?.intOrNull ?: networkExcessMs)
        "banner" -> copy(bannerMessage = str("message").orEmpty(), bannerAccentHex = str("accent") ?: bannerAccentHex)
        "request-response" -> copy(pendingRequest = false)
        "error" -> copy(errorMessage = str("message").orEmpty(), connecting = false)
        "stopped" -> copy(adaptiveKbps = 0, healthSummary = "", lowerRateSuggested = false, connected = false, connecting = false, hostConnected = false, hasVideoFrame = false, pendingRequest = false, rttMs = -1)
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

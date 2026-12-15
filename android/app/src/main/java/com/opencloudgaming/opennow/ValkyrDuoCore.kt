package com.opencloudgaming.opennow

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.SecureRandom
import kotlin.math.hypot
import kotlin.math.roundToInt

internal const val VALKYR_DUO_PROTOCOL_VERSION = 1
internal const val VALKYR_DUO_WATCHDOG_MS = 1_500L
private const val ROOM_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

internal enum class DuoMode(val wire: String) {
    Relay("relay"),
    CoPilot("copilot"),
    Player2("player2"),
    ;

    companion object {
        fun fromWire(raw: String?): DuoMode = when (raw?.lowercase()) {
            "copilot" -> CoPilot
            "player2" -> Player2
            else -> Relay
        }
    }
}

internal enum class DuoTurn(val wire: String) {
    Host("host"),
    Guest("guest"),
    ;

    companion object {
        fun fromWire(raw: String?): DuoTurn = when (raw?.lowercase()) {
            "guest" -> Guest
            else -> Host
        }
    }
}

internal enum class DuoVideoMode(val wire: String) {
    WebRtc("webrtc"),
    ControllerOnly("controller_only"),
    ;

    companion object {
        fun fromWire(raw: String?): DuoVideoMode = when (raw?.lowercase()) {
            "controller_only" -> ControllerOnly
            else -> WebRtc
        }
    }
}

internal data class DuoGamepadSnapshot(
    val buttons: Int = 0,
    val leftTrigger: Int = 0,
    val rightTrigger: Int = 0,
    val leftStickX: Int = 0,
    val leftStickY: Int = 0,
    val rightStickX: Int = 0,
    val rightStickY: Int = 0,
) {
    val isNeutral: Boolean
        get() = buttons == 0 && leftTrigger == 0 && rightTrigger == 0 &&
            leftStickX == 0 && leftStickY == 0 && rightStickX == 0 && rightStickY == 0

    companion object {
        val Neutral = DuoGamepadSnapshot()
    }
}

internal data class DuoStateSnapshot(
    val mode: DuoMode = DuoMode.Relay,
    val turn: DuoTurn = DuoTurn.Host,
    val hostName: String = "Anfitrión",
    val guestName: String = "Invitado",
    val hostChar: String = "",
    val guestChar: String = "",
    val gameTitle: String = "",
    val videoMode: DuoVideoMode = DuoVideoMode.WebRtc,
    val allowGuestKbMouse: Boolean = false,
)

internal data class DuoLaserPing(
    val id: Long,
    val x: Float,
    val y: Float,
    val colorHex: String,
    val label: String,
    val sender: String,
    val createdAtMs: Long,
)

internal sealed class DuoRoutedInput {
    data class Gamepad(
        val controllerId: Int,
        val bitmap: Int,
        val snapshot: DuoGamepadSnapshot,
    ) : DuoRoutedInput()

    data class Key(
        val virtualKey: Int,
        val modifiers: Int,
        val pressed: Boolean,
    ) : DuoRoutedInput()

    data class MouseRel(val dx: Int, val dy: Int) : DuoRoutedInput()
    data class MouseButton(val button: Int, val pressed: Boolean) : DuoRoutedInput()
    data class MouseWheel(val dx: Int, val dy: Int) : DuoRoutedInput()
}

internal data class ParsedDuoInvite(
    val relayBaseUrl: String?,
    val roomCode: String,
)

internal object ValkyrDuoProtocol {
    private val secureRandom = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true }

    fun generateRoomCode(): String {
        val chars = CharArray(6) {
            ROOM_CODE_ALPHABET[secureRandom.nextInt(ROOM_CODE_ALPHABET.length)]
        }
        return String(chars)
    }

    fun normalizeRoomCode(raw: String): String {
        val cleaned = raw.trim().uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        return if (cleaned.length in 4..12) cleaned else ""
    }

    /**
     * Accepts a raw 6-char code ("VK492X"), a full invite URL
     * ("https://valkyr-duo.workers.dev/join/VK492X" or "http://192.168.1.50:47820/join/VK492X"),
     * a deep link ("valkyrplay://duo/VK492X?relay=..."), or an entire pasted WhatsApp message.
     */
    fun parseInviteOrCode(input: String, defaultRelayUrl: String): ParsedDuoInvite {
        val trimmed = input.trim()
        val fallbackRelay = defaultRelayUrl.trim().ifBlank { null }

        // 1. Direct or embedded HTTP(S)/WS(S) /join/<CODE> or /ws/<CODE> URL inside any message
        val joinRegex = Regex("""(https?://[^/\s]+|wss?://[^/\s]+)/(?:join|ws)/([A-Za-z0-9]{4,12})""", RegexOption.IGNORE_CASE)
        joinRegex.find(trimmed)?.let { match ->
            val base = match.groupValues[1].trimEnd('/')
            val code = normalizeRoomCode(match.groupValues[2])
            if (code.isNotEmpty()) {
                return ParsedDuoInvite(relayBaseUrl = base, roomCode = code)
            }
        }

        // 2. App deep link: valkyrplay://duo/<CODE>?relay=... or opennow://duo/<CODE>?relay=...
        val schemeRegex = Regex("""(?:valkyrplay|opennow)://duo/([A-Za-z0-9]{4,12})(?:\?([^\s]+))?""", RegexOption.IGNORE_CASE)
        schemeRegex.find(trimmed)?.let { schemeMatch ->
            val code = normalizeRoomCode(schemeMatch.groupValues[1])
            val query = schemeMatch.groupValues.getOrNull(2).orEmpty()
            val queryRelay = Regex("""(?:^|&)(?:relay|server)=([^&]+)""", RegexOption.IGNORE_CASE)
                .find(query)
                ?.groupValues
                ?.getOrNull(1)
                ?.let { raw -> runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw) }
                ?.trim()
                ?.ifBlank { null }
            if (code.isNotEmpty()) {
                return ParsedDuoInvite(
                    relayBaseUrl = queryRelay ?: fallbackRelay,
                    roomCode = code,
                )
            }
        }

        // 3. Explicit "Código: XXXXXX" / "Code: XXXXXX" label in pasted text
        val labeledCodeRegex = Regex("""(?:c[oó]digo|code|sala|room)\s*[:#-]?\s*([A-Za-z0-9]{4,12})\b""", RegexOption.IGNORE_CASE)
        labeledCodeRegex.find(trimmed)?.let { codeMatch ->
            val code = normalizeRoomCode(codeMatch.groupValues[1])
            if (code.isNotEmpty()) {
                return ParsedDuoInvite(relayBaseUrl = fallbackRelay, roomCode = code)
            }
        }

        // 4. Plain room code
        return ParsedDuoInvite(
            relayBaseUrl = fallbackRelay,
            roomCode = normalizeRoomCode(trimmed),
        )
    }

    fun buildRelayUrls(relayUrl: String, roomCode: String): Pair<String, String> {
        val trimmed = relayUrl.trim().trimEnd('/')
        val (httpBase, wsBase) = when {
            trimmed.startsWith("https://", ignoreCase = true) ->
                trimmed to ("wss://" + trimmed.removePrefix("https://"))
            trimmed.startsWith("http://", ignoreCase = true) ->
                trimmed to ("ws://" + trimmed.removePrefix("http://"))
            trimmed.startsWith("wss://", ignoreCase = true) ->
                ("https://" + trimmed.removePrefix("wss://")) to trimmed
            trimmed.startsWith("ws://", ignoreCase = true) ->
                ("http://" + trimmed.removePrefix("ws://")) to trimmed
            else ->
                "https://$trimmed" to "wss://$trimmed"
        }
        return "$wsBase/ws/$roomCode" to "$httpBase/join/$roomCode"
    }

    fun parseJsonObject(text: String): JsonObject? = runCatching {
        json.parseToJsonElement(text) as? JsonObject
    }.getOrNull()

    /** Avatar ids are the wire protocol shared by every client: short, lowercase `[a-z0-9-]`. */
    fun sanitizeAvatarId(raw: String?): String {
        val id = raw?.trim().orEmpty()
        return if (id.isNotEmpty() && id.length <= 32 && id.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) id else ""
    }

    fun encodeHello(
        role: String,
        name: String,
        platform: String = "android",
        game: String = "",
        avatar: String = "",
    ): String =
        buildJsonObject {
            put("type", "hello")
            put("role", role)
            put("name", name.trim().take(28).ifBlank { if (role == "host") "Anfitrión" else "Invitado" })
            val cleanAvatar = sanitizeAvatarId(avatar)
            if (cleanAvatar.isNotEmpty()) put("avatar", cleanAvatar)
            put("platform", platform)
            if (game.isNotBlank()) put("game", game.trim().take(48))
        }.toString()

    fun encodeDuoState(state: DuoStateSnapshot): String = buildJsonObject {
        put("type", "duo_state")
        put("version", VALKYR_DUO_PROTOCOL_VERSION)
        put("mode", state.mode.wire)
        put("turn", state.turn.wire)
        put("hostName", state.hostName)
        put("guestName", state.guestName)
        put("hostChar", state.hostChar)
        put("guestChar", state.guestChar)
        put("gameTitle", state.gameTitle)
        put("videoMode", state.videoMode.wire)
        put("allowGuestKbMouse", state.allowGuestKbMouse)
    }.toString()

    fun decodeDuoState(obj: JsonObject, fallback: DuoStateSnapshot = DuoStateSnapshot()): DuoStateSnapshot =
        DuoStateSnapshot(
            mode = obj["mode"]?.jsonPrimitive?.contentOrNull?.let(DuoMode::fromWire) ?: fallback.mode,
            turn = obj["turn"]?.jsonPrimitive?.contentOrNull?.let(DuoTurn::fromWire) ?: fallback.turn,
            hostName = obj["hostName"]?.jsonPrimitive?.contentOrNull?.take(28)?.ifBlank { null } ?: fallback.hostName,
            guestName = obj["guestName"]?.jsonPrimitive?.contentOrNull?.take(28)?.ifBlank { null } ?: fallback.guestName,
            hostChar = obj["hostChar"]?.jsonPrimitive?.contentOrNull?.take(24) ?: fallback.hostChar,
            guestChar = obj["guestChar"]?.jsonPrimitive?.contentOrNull?.take(24) ?: fallback.guestChar,
            gameTitle = obj["gameTitle"]?.jsonPrimitive?.contentOrNull?.take(48) ?: fallback.gameTitle,
            videoMode = obj["videoMode"]?.jsonPrimitive?.contentOrNull?.let(DuoVideoMode::fromWire) ?: fallback.videoMode,
            allowGuestKbMouse = obj["allowGuestKbMouse"]?.jsonPrimitive?.booleanOrNull ?: fallback.allowGuestKbMouse,
        )

    fun encodeGamepad(pad: DuoGamepadSnapshot, seq: Int): String = buildJsonObject {
        put("type", "gamepad")
        put("buttons", pad.buttons and 0xFFFF)
        put("lt", pad.leftTrigger.coerceIn(0, 255))
        put("rt", pad.rightTrigger.coerceIn(0, 255))
        put("lx", pad.leftStickX.coerceIn(-32767, 32767))
        put("ly", pad.leftStickY.coerceIn(-32767, 32767))
        put("rx", pad.rightStickX.coerceIn(-32767, 32767))
        put("ry", pad.rightStickY.coerceIn(-32767, 32767))
        put("seq", seq)
    }.toString()

    fun decodeGamepad(obj: JsonObject): DuoGamepadSnapshot = DuoGamepadSnapshot(
        buttons = (obj["buttons"]?.jsonPrimitive?.intOrNull ?: 0) and 0xFFFF,
        leftTrigger = (obj["lt"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(0, 255),
        rightTrigger = (obj["rt"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(0, 255),
        leftStickX = (obj["lx"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(-32767, 32767),
        leftStickY = (obj["ly"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(-32767, 32767),
        rightStickX = (obj["rx"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(-32767, 32767),
        rightStickY = (obj["ry"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(-32767, 32767),
    )

    fun encodeLaserPing(x: Float, y: Float, sender: String, colorHex: String, label: String): String =
        buildJsonObject {
            put("type", "laser_ping")
            put("x", x.coerceIn(0f, 1f).toDouble())
            put("y", y.coerceIn(0f, 1f).toDouble())
            put("sender", sender)
            put("color", colorHex)
            put("label", label.take(24))
        }.toString()

    fun decodeLaserPing(obj: JsonObject, nowMs: Long, nextId: Long): DuoLaserPing? {
        val x = obj["x"]?.jsonPrimitive?.doubleOrNull?.toFloat()?.coerceIn(0f, 1f) ?: return null
        val y = obj["y"]?.jsonPrimitive?.doubleOrNull?.toFloat()?.coerceIn(0f, 1f) ?: return null
        val sender = obj["sender"]?.jsonPrimitive?.contentOrNull ?: "guest"
        val color = obj["color"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { Regex("^#[0-9a-fA-F]{6}$").matches(it) }
            ?: if (sender == "host") "#FF3B5C" else "#38BDF8"
        val label = obj["label"]?.jsonPrimitive?.contentOrNull?.take(24).orEmpty()
        return DuoLaserPing(nextId, x, y, color, label, sender, nowMs)
    }

    fun encodeRequestControl(message: String): String = buildJsonObject {
        put("type", "request_control")
        put("message", message.take(64))
    }.toString()

    fun encodeRequestResponse(accepted: Boolean): String = buildJsonObject {
        put("type", "request_response")
        put("accepted", accepted)
    }.toString()

    fun encodePanicHandoff(reason: String = "salvame"): String = buildJsonObject {
        put("type", "panic_handoff")
        put("reason", reason.take(24))
    }.toString()

    fun encodePing(tsMs: Long): String = buildJsonObject {
        put("type", "ping")
        put("ts", tsMs)
    }.toString()

    fun encodePong(tsMs: Long): String = buildJsonObject {
        put("type", "pong")
        put("ts", tsMs)
    }.toString()

    fun decodeTimestamp(obj: JsonObject): Long? = obj["ts"]?.jsonPrimitive?.longOrNull
}

internal fun fuseDuoStickPair(hostX: Int, hostY: Int, guestX: Int, guestY: Int): Pair<Int, Int> {
    val hMag = hypot(hostX.toDouble(), hostY.toDouble())
    val gMag = hypot(guestX.toDouble(), guestY.toDouble())
    return if (hMag >= gMag) {
        hostX.coerceIn(-32767, 32767) to hostY.coerceIn(-32767, 32767)
    } else {
        guestX.coerceIn(-32767, 32767) to guestY.coerceIn(-32767, 32767)
    }
}

internal fun fuseDuoCoPilotGamepads(
    host: DuoGamepadSnapshot,
    guest: DuoGamepadSnapshot,
): DuoGamepadSnapshot {
    val (lx, ly) = fuseDuoStickPair(host.leftStickX, host.leftStickY, guest.leftStickX, guest.leftStickY)
    val (rx, ry) = fuseDuoStickPair(host.rightStickX, host.rightStickY, guest.rightStickX, guest.rightStickY)
    return DuoGamepadSnapshot(
        buttons = (host.buttons or guest.buttons) and 0xFFFF,
        leftTrigger = maxOf(host.leftTrigger, guest.leftTrigger).coerceIn(0, 255),
        rightTrigger = maxOf(host.rightTrigger, guest.rightTrigger).coerceIn(0, 255),
        leftStickX = lx,
        leftStickY = ly,
        rightStickX = rx,
        rightStickY = ry,
    )
}

internal fun isDangerousDuoGuestKey(virtualKey: Int, modifiers: Int): Boolean {
    val shift = 0x01
    val ctrl = 0x02
    val alt = 0x04
    val meta = 0x08
    if (virtualKey == 0x5B || virtualKey == 0x5C || (modifiers and meta) != 0) return true
    if (virtualKey == 0x73 && (modifiers and alt) != 0) return true // Alt+F4
    if (virtualKey == 0x51 && (modifiers and ctrl) != 0 && (modifiers and shift) != 0) return true // Ctrl+Shift+Q
    if (virtualKey == 0x2E && (modifiers and ctrl) != 0 && (modifiers and alt) != 0) return true // Ctrl+Alt+Del
    if (virtualKey == 0x09 && (modifiers and alt) != 0) return true // Alt+Tab
    return false
}

internal fun applyDuoRadialDeadzone(x: Float, y: Float, deadzone: Float = 0.08f): Pair<Int, Int> {
    val mag = hypot(x.toDouble(), y.toDouble()).toFloat()
    if (mag <= deadzone) return 0 to 0
    val scaled = ((mag - deadzone) / (1f - deadzone)).coerceIn(0f, 1f)
    val factor = scaled / mag
    return (x * factor * 32767f).roundToInt().coerceIn(-32767, 32767) to
        (y * factor * 32767f).roundToInt().coerceIn(-32767, 32767)
}

/**
 * Thread-safe Valkyr Duo input arbiter matching Desktop Rust & Web Relay behavior identically.
 */
internal class ValkyrDuoArbiter {
    private val lock = Any()
    @Volatile var active: Boolean = false
        private set
    private var mode: DuoMode = DuoMode.Relay
    private var turn: DuoTurn = DuoTurn.Host
    private var guestConnected: Boolean = false
    private var allowGuestKbMouse: Boolean = false
    private var hostBitmap: Int = 0x0001
    private var hostGamepad: DuoGamepadSnapshot = DuoGamepadSnapshot.Neutral
    private var guestGamepad: DuoGamepadSnapshot = DuoGamepadSnapshot.Neutral
    private var guestLastSeenMs: Long? = null
    private val guestHeldKeys = mutableSetOf<Int>()
    private val guestHeldMouseButtons = mutableSetOf<Int>()

    private fun canGuestControlLocked(): Boolean = when {
        !guestConnected -> false
        mode == DuoMode.Relay -> turn == DuoTurn.Guest
        else -> true
    }

    private fun effectiveBitmapLocked(): Int {
        val base = hostBitmap or 0x0001
        return if (guestConnected && mode == DuoMode.Player2) base or 0x0003 else base
    }

    private fun drainGuestReleasesLocked(): List<DuoRoutedInput> {
        val out = mutableListOf<DuoRoutedInput>()
        val bitmap = effectiveBitmapLocked()
        val wasActive = !guestGamepad.isNeutral
        guestGamepad = DuoGamepadSnapshot.Neutral
        guestLastSeenMs = null
        if (wasActive) {
            when (mode) {
                DuoMode.Relay -> out += DuoRoutedInput.Gamepad(0, bitmap, DuoGamepadSnapshot.Neutral)
                DuoMode.CoPilot -> out += DuoRoutedInput.Gamepad(0, bitmap, hostGamepad)
                DuoMode.Player2 -> out += DuoRoutedInput.Gamepad(1, bitmap, DuoGamepadSnapshot.Neutral)
            }
        }
        for (vk in guestHeldKeys) {
            out += DuoRoutedInput.Key(vk, 0, pressed = false)
        }
        guestHeldKeys.clear()
        for (btn in guestHeldMouseButtons) {
            out += DuoRoutedInput.MouseButton(btn, pressed = false)
        }
        guestHeldMouseButtons.clear()
        return out
    }

    fun activate(mode: DuoMode = DuoMode.Relay, turn: DuoTurn = DuoTurn.Host, allowKbMouse: Boolean = false) {
        synchronized(lock) {
            this.mode = mode
            this.turn = turn
            this.allowGuestKbMouse = allowKbMouse
            this.guestGamepad = DuoGamepadSnapshot.Neutral
            this.guestLastSeenMs = null
            this.guestHeldKeys.clear()
            this.guestHeldMouseButtons.clear()
            this.active = true
        }
    }

    fun deactivate(): List<DuoRoutedInput> = synchronized(lock) {
        val releases = drainGuestReleasesLocked()
        guestConnected = false
        turn = DuoTurn.Host
        mode = DuoMode.Relay
        active = false
        releases
    }

    fun setGuestConnected(connected: Boolean): List<DuoRoutedInput> = synchronized(lock) {
        guestConnected = connected
        if (!connected) {
            val releases = drainGuestReleasesLocked()
            turn = DuoTurn.Host
            releases
        } else {
            emptyList()
        }
    }

    fun setMode(newMode: DuoMode): List<DuoRoutedInput> = synchronized(lock) {
        if (mode == newMode) return emptyList()
        val releases = drainGuestReleasesLocked()
        mode = newMode
        releases
    }

    fun setTurn(newTurn: DuoTurn): List<DuoRoutedInput> = synchronized(lock) {
        if (turn == newTurn) return emptyList()
        val out = mutableListOf<DuoRoutedInput>()
        if (newTurn == DuoTurn.Host) {
            out += drainGuestReleasesLocked()
        } else if (mode == DuoMode.Relay && !hostGamepad.isNeutral) {
            hostGamepad = DuoGamepadSnapshot.Neutral
            out += DuoRoutedInput.Gamepad(0, effectiveBitmapLocked(), DuoGamepadSnapshot.Neutral)
        }
        turn = newTurn
        out
    }

    fun setAllowGuestKbMouse(allow: Boolean): List<DuoRoutedInput> = synchronized(lock) {
        allowGuestKbMouse = allow
        if (!allow) {
            val out = mutableListOf<DuoRoutedInput>()
            guestHeldKeys.forEach { out += DuoRoutedInput.Key(it, 0, false) }
            guestHeldKeys.clear()
            guestHeldMouseButtons.forEach { out += DuoRoutedInput.MouseButton(it, false) }
            guestHeldMouseButtons.clear()
            out
        } else {
            emptyList()
        }
    }

    fun panicHandoff(): List<DuoRoutedInput> = synchronized(lock) {
        val releases = drainGuestReleasesLocked()
        turn = DuoTurn.Host
        releases
    }

    fun filterHostGamepad(
        controllerId: Int,
        bitmap: Int,
        snapshot: DuoGamepadSnapshot,
    ): DuoRoutedInput.Gamepad? {
        if (!active) return DuoRoutedInput.Gamepad(controllerId, bitmap, snapshot)
        return synchronized(lock) {
            if (controllerId == 0) {
                hostBitmap = bitmap or 0x0001
                hostGamepad = snapshot
            }
            when (mode) {
                DuoMode.Relay -> {
                    if (turn == DuoTurn.Guest && guestConnected) null
                    else DuoRoutedInput.Gamepad(controllerId, bitmap, snapshot)
                }
                DuoMode.CoPilot -> {
                    if (controllerId == 0 && guestConnected) {
                        DuoRoutedInput.Gamepad(0, effectiveBitmapLocked(), fuseDuoCoPilotGamepads(hostGamepad, guestGamepad))
                    } else {
                        DuoRoutedInput.Gamepad(controllerId, bitmap, snapshot)
                    }
                }
                DuoMode.Player2 -> {
                    DuoRoutedInput.Gamepad(controllerId, effectiveBitmapLocked(), snapshot)
                }
            }
        }
    }

    fun submitGuestGamepad(snapshot: DuoGamepadSnapshot, nowMs: Long): DuoRoutedInput.Gamepad? {
        if (!active) return null
        return synchronized(lock) {
            if (!canGuestControlLocked()) return null
            guestGamepad = snapshot
            guestLastSeenMs = if (snapshot.isNeutral) null else nowMs
            val bitmap = effectiveBitmapLocked()
            when (mode) {
                DuoMode.Relay -> DuoRoutedInput.Gamepad(0, bitmap, snapshot)
                DuoMode.CoPilot -> DuoRoutedInput.Gamepad(0, bitmap, fuseDuoCoPilotGamepads(hostGamepad, snapshot))
                DuoMode.Player2 -> DuoRoutedInput.Gamepad(1, bitmap, snapshot)
            }
        }
    }

    fun submitGuestKey(vk: Int, modifiers: Int, pressed: Boolean, nowMs: Long): DuoRoutedInput.Key? {
        if (!active || isDangerousDuoGuestKey(vk, modifiers)) return null
        return synchronized(lock) {
            if (!allowGuestKbMouse || !canGuestControlLocked()) return null
            if (pressed) {
                guestHeldKeys += vk
                guestLastSeenMs = nowMs
            } else {
                guestHeldKeys -= vk
            }
            DuoRoutedInput.Key(vk, modifiers, pressed)
        }
    }

    fun submitGuestMouseRel(dx: Int, dy: Int): DuoRoutedInput.MouseRel? {
        if (!active) return null
        return synchronized(lock) {
            if (!allowGuestKbMouse || !canGuestControlLocked()) return null
            DuoRoutedInput.MouseRel(dx.coerceIn(-32767, 32767), dy.coerceIn(-32767, 32767))
        }
    }

    fun submitGuestMouseButton(button: Int, pressed: Boolean, nowMs: Long): DuoRoutedInput.MouseButton? {
        if (!active || button !in 1..5) return null
        return synchronized(lock) {
            if (!allowGuestKbMouse || !canGuestControlLocked()) return null
            if (pressed) {
                guestHeldMouseButtons += button
                guestLastSeenMs = nowMs
            } else {
                guestHeldMouseButtons -= button
            }
            DuoRoutedInput.MouseButton(button, pressed)
        }
    }

    fun submitGuestMouseWheel(dx: Int, dy: Int): DuoRoutedInput.MouseWheel? {
        if (!active) return null
        return synchronized(lock) {
            if (!allowGuestKbMouse || !canGuestControlLocked()) return null
            DuoRoutedInput.MouseWheel(dx.coerceIn(-32767, 32767), dy.coerceIn(-32767, 32767))
        }
    }

    fun watchdogTick(nowMs: Long): List<DuoRoutedInput> {
        if (!active) return emptyList()
        return synchronized(lock) {
            val seen = guestLastSeenMs ?: return emptyList()
            if (nowMs - seen >= VALKYR_DUO_WATCHDOG_MS) {
                drainGuestReleasesLocked()
            } else {
                emptyList()
            }
        }
    }
}

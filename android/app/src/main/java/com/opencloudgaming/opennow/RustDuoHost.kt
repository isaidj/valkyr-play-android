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

/**
 * Valkyr Duo host running inside the Rust engine (the desktop's opennow-duo host). It forwards the
 * NVST frames to the guest without re-encoding. Only used with the Rust engine on an NVST session.
 */
@Keep
internal object RustDuoBridge {
    @JvmStatic external fun start(callback: Any): Boolean
    @JvmStatic external fun command(json: String): String
    @JvmStatic external fun filterHostGamepad(
        controllerId: Int, bitmap: Int, buttons: Int, lt: Int, rt: Int, lx: Int, ly: Int, rx: Int, ry: Int,
    ): IntArray?
    @JvmStatic external fun active(): Boolean
    @JvmStatic external fun stop()
}

/**
 * Rust host only when the game itself runs on the Rust engine (an NVST session; NVST is only ever
 * chosen through the Rust engine) and the library loaded. Otherwise the Kotlin host re-encodes.
 */
internal fun duoHostUsesRust(nvstSession: Boolean, rustAvailable: Boolean): Boolean =
    nvstSession && rustAvailable

/** Read by the stream client on every host controller update; set while a Rust host is running. */
internal object RustDuoHostLink {
    @Volatile var active: Boolean = false

    /** Same contract as [ValkyrDuoArbiter.filterHostGamepad]: null keeps the input out of the game. */
    fun filterHostGamepad(controllerId: Int, bitmap: Int, snapshot: DuoGamepadSnapshot): DuoRoutedInput.Gamepad? {
        val out = runCatching {
            RustDuoBridge.filterHostGamepad(
                controllerId, bitmap, snapshot.buttons, snapshot.leftTrigger, snapshot.rightTrigger,
                snapshot.leftStickX, snapshot.leftStickY, snapshot.rightStickX, snapshot.rightStickY,
            )
        }.getOrElse { return DuoRoutedInput.Gamepad(controllerId, bitmap, snapshot) } ?: return null
        return DuoRoutedInput.Gamepad(
            controllerId = out[0],
            bitmap = out[1],
            snapshot = DuoGamepadSnapshot(out[2], out[3], out[4], out[5], out[6], out[7], out[8]),
        )
    }
}

internal object RustDuoCommands {
    fun start(
        relayUrl: String, hostName: String, hostAvatar: String, gameTitle: String, mode: DuoMode,
        videoMode: DuoVideoMode, hostChar: String, guestChar: String, allowGuestKbMouse: Boolean,
    ): String = buildJsonObject {
        put("id", "start")
        put("action", "start")
        put("relayUrl", relayUrl)
        put("hostName", hostName)
        put("hostAvatar", hostAvatar)
        put("gameTitle", gameTitle)
        put("mode", mode.wire)
        put("videoMode", videoMode.wire)
        put("hostChar", hostChar)
        put("guestChar", guestChar)
        put("allowGuestKbMouse", allowGuestKbMouse)
    }.toString()

    fun simple(action: String, build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}): String =
        buildJsonObject {
            put("id", action)
            put("action", action)
            build()
        }.toString()
}

/** Applies one `valkyr-duo-event` from the Rust host to the UI state the dialog already renders. */
internal fun ValkyrDuoHostUiState.withRustDuoEvent(event: JsonObject, nowMs: Long, nextPingId: () -> Long): ValkyrDuoHostUiState {
    fun str(key: String) = event[key]?.jsonPrimitive?.contentOrNull
    fun bool(key: String) = event[key]?.jsonPrimitive?.booleanOrNull
    return when (str("event")) {
        "status" -> {
            val guestConnected = bool("guestConnected") ?: guestConnected
            val guestName = str("guestName")?.takeIf { it.isNotBlank() } ?: this.guestName
            copy(
                active = bool("active") ?: active,
                connecting = false,
                roomCode = str("roomCode") ?: roomCode,
                inviteUrl = str("inviteUrl") ?: inviteUrl,
                guestConnected = guestConnected,
                guestName = guestName,
                guestAvatar = ValkyrDuoProtocol.sanitizeAvatarId(str("guestAvatar")),
                transportPath = (str("transportPath") ?: transportPath).uppercase(),
                rttMs = event["rttMs"]?.jsonPrimitive?.intOrNull ?: if (guestConnected) rttMs else -1,
                duo = duo.copy(
                    mode = DuoMode.fromWire(str("mode") ?: duo.mode.wire),
                    turn = DuoTurn.fromWire(str("turn") ?: duo.turn.wire),
                    hostChar = str("hostChar") ?: duo.hostChar,
                    guestChar = str("guestChar") ?: duo.guestChar,
                    guestName = guestName,
                    videoMode = DuoVideoMode.fromWire(str("videoMode") ?: duo.videoMode.wire),
                    allowGuestKbMouse = bool("allowGuestKbMouse") ?: duo.allowGuestKbMouse,
                ),
                pendingRequestMessage = if (guestConnected) pendingRequestMessage else "",
            )
        }
        "rtt" -> copy(rttMs = event["rttMs"]?.jsonPrimitive?.intOrNull ?: rttMs)
        "control-request" -> copy(pendingRequestMessage = str("message")?.ifBlank { null } ?: "${str("guestName") ?: guestName} pide el mando")
        "panic-handoff" -> copy(duo = duo.copy(turn = DuoTurn.Host), pendingRequestMessage = "")
        "laser-ping" -> {
            val ping = DuoLaserPing(
                id = nextPingId(),
                x = (event["x"]?.jsonPrimitive?.doubleOrNull ?: 0.5).toFloat().coerceIn(0f, 1f),
                y = (event["y"]?.jsonPrimitive?.doubleOrNull ?: 0.5).toFloat().coerceIn(0f, 1f),
                colorHex = str("color") ?: "#8B5CF6",
                label = str("label") ?: guestName,
                sender = str("sender") ?: "guest",
                createdAtMs = nowMs,
            )
            copy(laserPings = (laserPings + ping).takeLast(8))
        }
        else -> this
    }
}

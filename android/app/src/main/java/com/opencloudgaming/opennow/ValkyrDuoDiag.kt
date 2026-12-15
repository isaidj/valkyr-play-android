package com.opencloudgaming.opennow

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.webrtc.PeerConnection
import org.webrtc.RTCStats

/**
 * Compact WebRTC connection report sent to the relay as `duo_diag` (logged there, never relayed),
 * so a failed phone-to-phone session can be diagnosed without access to either phone.
 */
internal object ValkyrDuoDiag {
    fun collect(pc: PeerConnection, role: String, event: String, extra: Map<String, String> = emptyMap(), send: (String) -> Unit) {
        runCatching {
            pc.getStats { report ->
                val stats = report.statsMap.values
                val byId = report.statsMap
                fun str(s: RTCStats?, key: String): String = s?.members?.get(key)?.toString().orEmpty()
                fun cand(id: String): String {
                    val c = byId[id] ?: return "?"
                    return "${str(c, "candidateType")}/${str(c, "protocol")}${str(c, "relayProtocol").let { if (it.isNotEmpty()) "-$it" else "" }}"
                }
                val payload: JsonObject = buildJsonObject {
                    put("type", "duo_diag")
                    put("role", role)
                    put("event", event)
                    extra.forEach { (k, v) -> put(k, v) }
                    put("ice", pc.iceConnectionState().name)
                    put("conn", pc.connectionState().name)
                    put("local", stats.filter { it.type == "local-candidate" }.groupingBy { str(it, "candidateType") }.eachCount().toString())
                    put("remote", stats.filter { it.type == "remote-candidate" }.groupingBy { str(it, "candidateType") }.eachCount().toString())
                    put("pairs", buildJsonArray {
                        stats.filter { it.type == "candidate-pair" }
                            .sortedByDescending { str(it, "responsesReceived").toDoubleOrNull() ?: 0.0 }
                            .take(10)
                            .forEach { p ->
                                add(kotlinx.serialization.json.JsonPrimitive(
                                    "${cand(str(p, "localCandidateId"))}->${cand(str(p, "remoteCandidateId"))} " +
                                        "${str(p, "state")} nom=${str(p, "nominated")} req=${str(p, "requestsSent")} resp=${str(p, "responsesReceived")} " +
                                        "rx=${str(p, "bytesReceived")} tx=${str(p, "bytesSent")}",
                                ))
                            }
                    })
                    stats.firstOrNull { it.type == "outbound-rtp" && str(it, "kind") == "video" }?.let { o ->
                        put("videoOut", "enc=${str(o, "framesEncoded")} sent=${str(o, "framesSent")} bytes=${str(o, "bytesSent")} impl=${str(o, "encoderImplementation")} limit=${str(o, "qualityLimitationReason")} size=${str(o, "frameWidth")}x${str(o, "frameHeight")}")
                    }
                    stats.firstOrNull { it.type == "inbound-rtp" && str(it, "kind") == "video" }?.let { i ->
                        put("videoIn", "recv=${str(i, "framesReceived")} dec=${str(i, "framesDecoded")} drop=${str(i, "framesDropped")} bytes=${str(i, "bytesReceived")} impl=${str(i, "decoderImplementation")} pli=${str(i, "pliCount")} size=${str(i, "frameWidth")}x${str(i, "frameHeight")}")
                    }
                }
                send(payload.toString())
            }
        }
    }
}

package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RustDuoGuestTest {
    @Test
    fun rustGuestOnlyWithRustEngineAndLibrary() {
        assertTrue(guestUsesRust(useRustEngine = true, rustAvailable = true))
        assertFalse(guestUsesRust(useRustEngine = true, rustAvailable = false))
        assertFalse(guestUsesRust(useRustEngine = false, rustAvailable = true))
    }

    @Test
    fun guestDecoderAsksKeyframeAfterGap() {
        val gate = GuestDecodeGate()
        var asks = 0
        // Nothing decodes before the first keyframe; the host is asked once, not per frame.
        assertFalse(gate.admit(keyframe = false, contiguous = true) { asks++ })
        assertFalse(gate.admit(keyframe = false, contiguous = true) { asks++ })
        assertEquals(1, asks)
        assertTrue(gate.admit(keyframe = true, contiguous = true) { asks++ })
        gate.decoded(accepted = true)
        assertTrue(gate.admit(keyframe = false, contiguous = true) { asks++ })
        // A lost packet: drop until the next keyframe and ask again once.
        assertFalse(gate.admit(keyframe = false, contiguous = false) { asks++ })
        assertFalse(gate.admit(keyframe = false, contiguous = true) { asks++ })
        assertEquals(2, asks)
    }

    @Test
    fun rejectedKeyframeKeepsWaiting() {
        val gate = GuestDecodeGate()
        assertTrue(gate.admit(keyframe = true, contiguous = true) {})
        gate.decoded(accepted = false)
        assertFalse(gate.admit(keyframe = false, contiguous = true) {})
    }

    @Test
    fun guestStatusEventMapsToUiState() {
        // Same JSON the desktop guest emits (opennow_duo::guest emit_guest_status).
        val event = ValkyrDuoProtocol.parseJsonObject(
            """{"type":"valkyr-duo-guest-event","event":"status","active":true,"connecting":false,
               "roomCode":"VK492X","relayUrl":"https://relay","hostConnected":true,"hostName":"isai",
               "hostAvatar":"zorro-2","guestName":"Mishu","mode":"relay","turn":"guest","hostChar":"",
               "guestChar":"","gameTitle":"Fortnite","videoMode":"webrtc","controllerOnly":false,
               "allowGuestKbMouse":false,"canControl":true,"hasVideo":true,"transportPath":"p2p","rttMs":41}""",
        )!!
        val state = ValkyrDuoGuestUiState(connecting = true).withRustGuestEvent(event, 0L) { 1L }
        assertTrue(state.connected)
        assertFalse(state.connecting)
        assertTrue(state.hostConnected)
        assertEquals("zorro-2", state.hostAvatar)
        assertEquals("isai", state.duo.hostName)
        assertEquals(DuoTurn.Guest, state.duo.turn)
        assertTrue(state.canControl)
        assertTrue(state.hasVideoFrame)
        assertEquals(41, state.rttMs)
        assertEquals("P2P", state.transportPath)
    }

    @Test
    fun healthIsLocalAndClearsAtStop() {
        // Serialized by guest_kbm_e2e on a local control-only session.
        val captured = ValkyrDuoProtocol.parseJsonObject(
            """{"advise":false,"audioGap":0,"event":"health","inputBatch":6,"peak":0,"reports":0,"type":"valkyr-duo-guest-event","videoGap":0}""",
        )!!
        val initial = ValkyrDuoGuestUiState().withRustGuestEvent(captured, 0L) { 1L }
        assertEquals("0 / 0 ms · 6", initial.healthSummary)
        assertFalse(initial.lowerRateSuggested)
        val event = ValkyrDuoProtocol.parseJsonObject(
            """{"event":"health","videoGap":80,"audioGap":12,"inputBatch":4,"advise":true}""",
        )!!
        val active = ValkyrDuoGuestUiState().withRustGuestEvent(event, 0L) { 1L }
        assertEquals("80 / 12 ms · 4", active.healthSummary)
        assertTrue(active.lowerRateSuggested)
        val stop = ValkyrDuoProtocol.parseJsonObject("""{"event":"stopped"}""")!!
        val ended = active.withRustGuestEvent(stop, 0L) { 1L }
        assertFalse(ended.lowerRateSuggested)
        assertEquals("", ended.healthSummary)
    }

    @Test
    fun adaptiveRateTracksGuestOnlyAndClears() {
        fun apply(st: ValkyrDuoGuestUiState, json: String) =
            st.withRustGuestEvent(ValkyrDuoProtocol.parseJsonObject(json)!!, 0L) { 1L }
        val adapted = apply(ValkyrDuoGuestUiState(), """{"event":"quality","adapted":true,"kbps":3500}""")
        assertEquals(3500, adapted.adaptiveKbps)
        assertEquals(0, apply(adapted, """{"event":"quality","adapted":false}""").adaptiveKbps)
        assertEquals(0, apply(adapted, """{"event":"stopped"}""").adaptiveKbps)
    }

    @Test
    fun stoppedEventClearsTheSession() {
        val stopped = ValkyrDuoProtocol.parseJsonObject("""{"type":"valkyr-duo-guest-event","event":"stopped"}""")!!
        val state = ValkyrDuoGuestUiState(connected = true, hostConnected = true, hasVideoFrame = true, rttMs = 30)
            .withRustGuestEvent(stopped, 0L) { 1L }
        assertFalse(state.connected)
        assertFalse(state.hostConnected)
        assertFalse(state.hasVideoFrame)
        assertEquals(-1, state.rttMs)
    }
}

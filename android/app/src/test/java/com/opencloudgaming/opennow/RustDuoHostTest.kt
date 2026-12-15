package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RustDuoHostTest {
    @Test
    fun rustHostOnlyWithNvstSessionAndLibrary() {
        assertTrue(duoHostUsesRust(nvstSession = true, rustAvailable = true))
        assertFalse(duoHostUsesRust(nvstSession = false, rustAvailable = true))
        assertFalse(duoHostUsesRust(nvstSession = true, rustAvailable = false))
    }

    @Test
    fun statusEventMapsToHostUiState() {
        // Same JSON the desktop host emits (opennow_duo::host emit_status).
        val event = ValkyrDuoProtocol.parseJsonObject(
            """{"type":"valkyr-duo-event","event":"status","active":true,"roomCode":"VK492X",
               "inviteUrl":"https://relay/join/VK492X","transportMode":"relay","transportPath":"p2p",
               "guestConnected":true,"guestName":"Mishu","guestAvatar":"mago-2","mode":"copilot",
               "turn":"guest","hostChar":"","guestChar":"","videoMode":"webrtc",
               "allowGuestKbMouse":true,"rttMs":38}""",
        )!!
        val state = ValkyrDuoHostUiState(active = true, connecting = true).withRustDuoEvent(event, 0L) { 1L }
        assertTrue(state.guestConnected)
        assertFalse(state.connecting)
        assertEquals("VK492X", state.roomCode)
        assertEquals("Mishu", state.guestName)
        assertEquals("mago-2", state.guestAvatar)
        assertEquals(38, state.rttMs)
        assertEquals("P2P", state.transportPath)
        assertEquals(DuoMode.CoPilot, state.duo.mode)
        assertEquals(DuoTurn.Guest, state.duo.turn)
        assertTrue(state.duo.allowGuestKbMouse)
    }

    @Test
    fun guestLeavingClearsPendingRequestAndRtt() {
        val leave = ValkyrDuoProtocol.parseJsonObject(
            """{"type":"valkyr-duo-event","event":"status","active":true,"guestConnected":false,"guestName":"Mishu","rttMs":null}""",
        )!!
        val state = ValkyrDuoHostUiState(guestConnected = true, rttMs = 40, pendingRequestMessage = "Mishu pide el mando")
            .withRustDuoEvent(leave, 0L) { 1L }
        assertFalse(state.guestConnected)
        assertEquals(-1, state.rttMs)
        assertEquals("", state.pendingRequestMessage)
    }

    @Test
    fun badAvatarFromHostIsDropped() {
        val event = ValkyrDuoProtocol.parseJsonObject(
            """{"type":"valkyr-duo-event","event":"status","guestConnected":true,"guestAvatar":"<img>"}""",
        )!!
        assertEquals("", ValkyrDuoHostUiState().withRustDuoEvent(event, 0L) { 1L }.guestAvatar)
    }
}

package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValkyrDuoTest {

    @Test
    fun parseInviteOrCodeHandlesPlainCodeFullUrlAndDeepLink() {
        val fromUrl = ValkyrDuoProtocol.parseInviteOrCode(
            "https://valkyr-duo.workers.dev/join/vk492x?foo=1",
            "",
        )
        assertEquals("https://valkyr-duo.workers.dev", fromUrl.relayBaseUrl)
        assertEquals("VK492X", fromUrl.roomCode)

        val fromLan = ValkyrDuoProtocol.parseInviteOrCode(
            "http://192.168.1.44:47820/join/ab34cd",
            "",
        )
        assertEquals("http://192.168.1.44:47820", fromLan.relayBaseUrl)
        assertEquals("AB34CD", fromLan.roomCode)

        val fromCode = ValkyrDuoProtocol.parseInviteOrCode(" xy789z ", "https://relay.example.com")
        assertEquals("https://relay.example.com", fromCode.relayBaseUrl)
        assertEquals("XY789Z", fromCode.roomCode)

        val fromDeepLink = ValkyrDuoProtocol.parseInviteOrCode("valkyrplay://duo/mn45pq", "https://relay.example.com")
        assertEquals("https://relay.example.com", fromDeepLink.relayBaseUrl)
        assertEquals("MN45PQ", fromDeepLink.roomCode)

        val fromDeepLinkWithRelay = ValkyrDuoProtocol.parseInviteOrCode(
            "valkyrplay://duo/k7m2p9?relay=https%3A%2F%2Fduo.example.workers.dev",
            "",
        )
        assertEquals("https://duo.example.workers.dev", fromDeepLinkWithRelay.relayBaseUrl)
        assertEquals("K7M2P9", fromDeepLinkWithRelay.roomCode)

        val fromWhatsAppMessage = ValkyrDuoProtocol.parseInviteOrCode(
            "Únete a mi partida en Valkyr Duo (Detroit: Become Human)\nCódigo: K7M2P9\nEnlace: https://duo.example.workers.dev/join/K7M2P9",
            "",
        )
        assertEquals("https://duo.example.workers.dev", fromWhatsAppMessage.relayBaseUrl)
        assertEquals("K7M2P9", fromWhatsAppMessage.roomCode)

        val fromLabeledCode = ValkyrDuoProtocol.parseInviteOrCode(
            "Te paso el código: ab34cd para entrar",
            "https://saved.workers.dev",
        )
        assertEquals("https://saved.workers.dev", fromLabeledCode.relayBaseUrl)
        assertEquals("AB34CD", fromLabeledCode.roomCode)
    }

    @Test
    fun relayUrlsNormalizeHttpsAndHttpProperly() {
        val (ws, invite) = ValkyrDuoProtocol.buildRelayUrls("https://duo.valkyr.workers.dev/", "VK492X")
        assertEquals("wss://duo.valkyr.workers.dev/ws/VK492X", ws)
        assertEquals("https://duo.valkyr.workers.dev/join/VK492X", invite)

        val (lanWs, lanInvite) = ValkyrDuoProtocol.buildRelayUrls("http://192.168.1.10:47820", "AB34CD")
        assertEquals("ws://192.168.1.10:47820/ws/AB34CD", lanWs)
        assertEquals("http://192.168.1.10:47820/join/AB34CD", lanInvite)
    }

    @Test
    fun relayModeSwitchesTurnAndPanicResetsGuest() {
        val arbiter = ValkyrDuoArbiter()
        arbiter.activate(DuoMode.Relay, DuoTurn.Host, allowKbMouse = false)
        arbiter.setGuestConnected(true)

        val guestPad = DuoGamepadSnapshot(buttons = GamepadButtonMapping.A, leftStickY = 32_000)
        // Host turn -> Guest ignored
        assertNull(arbiter.submitGuestGamepad(guestPad, 1_000L))

        // Hand off to Guest -> Host suppressed, Guest gets slot 0
        arbiter.setTurn(DuoTurn.Guest)
        assertNull(arbiter.filterHostGamepad(0, 1, DuoGamepadSnapshot(buttons = GamepadButtonMapping.B)))
        val delivered = arbiter.submitGuestGamepad(guestPad, 1_100L)
        assertEquals(DuoRoutedInput.Gamepad(0, 1, guestPad), delivered)

        // Panic handoff immediately resets slot 0 to neutral and returns turn to Host
        val releases = arbiter.panicHandoff()
        assertEquals(listOf(DuoRoutedInput.Gamepad(0, 1, DuoGamepadSnapshot.Neutral)), releases)
        assertNull(arbiter.submitGuestGamepad(guestPad, 1_200L))
    }

    @Test
    fun coPilotModeFusesHostAndGuestGamepadsInSlot0() {
        val arbiter = ValkyrDuoArbiter()
        arbiter.activate(DuoMode.CoPilot, DuoTurn.Host, allowKbMouse = false)
        arbiter.setGuestConnected(true)

        val hostPad = DuoGamepadSnapshot(
            buttons = GamepadButtonMapping.A,
            leftTrigger = 150,
            leftStickX = 22_000,
        )
        val guestPad = DuoGamepadSnapshot(
            buttons = GamepadButtonMapping.X,
            rightTrigger = 255,
            rightStickY = 30_000,
        )
        arbiter.filterHostGamepad(0, 1, hostPad)
        val fused = arbiter.submitGuestGamepad(guestPad, 2_000L)
        assertEquals(
            DuoRoutedInput.Gamepad(
                controllerId = 0,
                bitmap = 1,
                snapshot = DuoGamepadSnapshot(
                    buttons = GamepadButtonMapping.A or GamepadButtonMapping.X,
                    leftTrigger = 150,
                    rightTrigger = 255,
                    leftStickX = 22_000,
                    leftStickY = 0,
                    rightStickX = 0,
                    rightStickY = 30_000,
                ),
            ),
            fused,
        )
    }

    @Test
    fun player2ModeRoutesGuestToSlot1WithDualControllerBitmap() {
        val arbiter = ValkyrDuoArbiter()
        arbiter.activate(DuoMode.Player2, DuoTurn.Host, allowKbMouse = false)
        arbiter.setGuestConnected(true)

        val guestPad = DuoGamepadSnapshot(buttons = GamepadButtonMapping.Y)
        val routed = arbiter.submitGuestGamepad(guestPad, 3_000L)
        assertEquals(DuoRoutedInput.Gamepad(1, 0x0003, guestPad), routed)
    }

    @Test
    fun dangerousGuestKeysBlockedAndWatchdogReleasesStuckInputs() {
        val arbiter = ValkyrDuoArbiter()
        arbiter.activate(DuoMode.Relay, DuoTurn.Guest, allowKbMouse = true)
        arbiter.setGuestConnected(true)

        assertTrue(isDangerousDuoGuestKey(0x73, 0x04)) // Alt+F4
        assertTrue(isDangerousDuoGuestKey(0x5B, 0x00)) // Win/Meta
        assertFalse(isDangerousDuoGuestKey(0x57, 0x00)) // W

        assertNull(arbiter.submitGuestKey(0x73, 0x04, pressed = true, nowMs = 5_000L))
        assertNotNull(arbiter.submitGuestKey(0x57, 0x00, pressed = true, nowMs = 5_000L))
        assertNotNull(
            arbiter.submitGuestGamepad(
                DuoGamepadSnapshot(buttons = GamepadButtonMapping.A),
                nowMs = 5_000L,
            ),
        )

        assertTrue(arbiter.watchdogTick(5_800L).isEmpty())
        val releases = arbiter.watchdogTick(6_600L)
        assertTrue(releases.contains(DuoRoutedInput.Gamepad(0, 1, DuoGamepadSnapshot.Neutral)))
        assertTrue(releases.contains(DuoRoutedInput.Key(0x57, 0, pressed = false)))
    }

    @Test
    fun duoStateAndLaserPingJsonRoundTrip() {
        val state = DuoStateSnapshot(
            mode = DuoMode.Relay,
            turn = DuoTurn.Guest,
            hostName = "Isai",
            guestName = "Novia",
            hostChar = "Connor",
            guestChar = "Kara",
            gameTitle = "Detroit: Become Human",
            videoMode = DuoVideoMode.WebRtc,
            allowGuestKbMouse = true,
        )
        val encoded = ValkyrDuoProtocol.encodeDuoState(state)
        val parsed = ValkyrDuoProtocol.decodeDuoState(ValkyrDuoProtocol.parseJsonObject(encoded)!!)
        assertEquals(state, parsed)

        val pingJson = ValkyrDuoProtocol.encodeLaserPing(0.42f, 0.77f, "guest", "#38BDF8", "Mira allá")
        val decodedPing = ValkyrDuoProtocol.decodeLaserPing(
            ValkyrDuoProtocol.parseJsonObject(pingJson)!!,
            nowMs = 999L,
            nextId = 7L,
        )
        assertNotNull(decodedPing)
        assertEquals(0.42f, decodedPing!!.x, 0.001f)
        assertEquals(0.77f, decodedPing.y, 0.001f)
        assertEquals("Mira allá", decodedPing.label)
    }

    @Test
    fun lastDuoSessionIsReconnectableOnlyWhileFresh() {
        val saved = LastDuoSession("K7M2P9", "https://relay.example", "Isai", savedAtMs = 1_000L)
        assertTrue(saved.isFresh(1_000L + 60_000L))
        assertTrue(saved.isFresh(1_000L + LastDuoSession.MAX_AGE_MS))
        assertFalse(saved.isFresh(1_000L + LastDuoSession.MAX_AGE_MS + 1))
        assertFalse("a clock that went backwards must not resurrect a session", saved.isFresh(0L))
        assertFalse(saved.copy(relayUrl = "").isFresh(2_000L))
        assertFalse(saved.copy(roomCode = "").isFresh(2_000L))
    }

    @Test
    fun avatarIdsAreSanitizedAndSentInHello() {
        assertEquals("zorro-2", ValkyrDuoProtocol.sanitizeAvatarId(" zorro-2 "))
        assertEquals("", ValkyrDuoProtocol.sanitizeAvatarId("Zorro"))
        assertEquals("", ValkyrDuoProtocol.sanitizeAvatarId("<img>"))
        assertEquals("", ValkyrDuoProtocol.sanitizeAvatarId("a".repeat(33)))
        assertEquals("", ValkyrDuoProtocol.sanitizeAvatarId(null))
        val hello = ValkyrDuoProtocol.parseJsonObject(
            ValkyrDuoProtocol.encodeHello("guest", "Mishu", avatar = "mago-2"),
        )!!
        assertEquals("\"mago-2\"", hello["avatar"].toString())
        val noAvatar = ValkyrDuoProtocol.parseJsonObject(
            ValkyrDuoProtocol.encodeHello("guest", "Mishu", avatar = "BAD"),
        )!!
        assertNull(noAvatar["avatar"])
        assertTrue(ValkyrDuoAvatars.ids.size >= 40)
        assertTrue(ValkyrDuoAvatars.ids.all { ValkyrDuoProtocol.sanitizeAvatarId(it) == it })
    }
}

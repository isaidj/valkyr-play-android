package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValkyrDuoDiceTest {
    @Test
    fun pageMessagesBecomeEngineDiceCommands() {
        val cmd = ValkyrDuoProtocol.parseJsonObject(
            duoDiceCommandFromPage("""{"op":"throw","round":3,"value":5,"launch":{"power":0.6},"action":"evil"}""")!!,
        )!!
        assertEquals("\"dice\"", cmd["action"].toString())
        assertEquals("\"throw\"", cmd["op"].toString())
        assertEquals("5", cmd["value"].toString())
        assertNull(duoDiceCommandFromPage("""{"op":"ready"}"""))
        assertNull(duoDiceCommandFromPage("""{"op":"set-turn"}"""))
        assertNull(duoDiceCommandFromPage("not json"))
    }

    @Test
    fun sessionShowsOnOpenAndBuffersUntilThePageIsReady() {
        val s = DuoDiceSession()
        val got = mutableListOf<String>()
        s.onEngineEvent(ValkyrDuoProtocol.parseJsonObject("""{"event":"dice","action":"open","round":1}""")!!)
        assertTrue(s.visible.value)
        s.attach { got += it }
        s.onEngineEvent(ValkyrDuoProtocol.parseJsonObject("""{"event":"dice","action":"throw","round":1,"who":"guest","value":2}""")!!)
        assertTrue(got.isEmpty())
        s.pageReady()
        assertEquals(2, got.size)
        s.onEngineEvent(ValkyrDuoProtocol.parseJsonObject("""{"event":"dice","action":"close","round":1}""")!!)
        assertFalse(s.visible.value)
        assertEquals(3, got.size)
    }

    @Test
    fun lookFromProfileIsSanitizedAndForwarded() {
        assertEquals("galaxia.afilado.numeros", DuoDiceLook.sanitize("galaxia.afilado.numeros"))
        assertEquals("marfil.redondo.puntos", DuoDiceLook.sanitize("<x>.bad"))
        assertEquals("oro.redondo.puntos", DuoDiceLook.sanitize("oro"))
        assertEquals(
            "neon.gordito.puntos",
            DuoDiceLook.fromJson(ValkyrDuoProtocol.parseJsonObject("""{"skin":"neon","shape":"gordito"}""")),
        )
        assertEquals("Galaxia", DuoDiceLook.skinName("galaxia.redondo.puntos"))
        val cmd = ValkyrDuoProtocol.parseJsonObject(
            duoDiceCommandFromPage("""{"op":"look","look":{"skin":"oro"}}""")!!,
        )!!
        assertEquals("\"look\"", cmd["op"].toString())
    }
}

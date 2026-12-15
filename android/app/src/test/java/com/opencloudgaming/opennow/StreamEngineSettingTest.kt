package com.opencloudgaming.opennow

import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class StreamEngineSettingTest {
    @Test
    fun legacySettingsWithoutEngineLoadAsClassic() {
        val settings = OpenNowJson.decodeFromString<StreamSettings>("""{"resolution":"1920x1080"}""")
        assertEquals(StreamEngine.Classic, settings.engine)
    }

    @Test
    fun unknownEngineValueFallsBackToClassic() {
        val settings = OpenNowJson.decodeFromString<StreamSettings>("""{"streamEngine":"vulkan"}""")
        assertEquals(StreamEngine.Classic, settings.engine)
    }

    @Test
    fun rustEngineRoundTrips() {
        val settings = StreamSettings(streamEngine = StreamEngine.Rust.wire)
        val decoded = OpenNowJson.decodeFromString<StreamSettings>(OpenNowJson.encodeToString(StreamSettings.serializer(), settings))
        assertEquals(StreamEngine.Rust, decoded.engine)
    }

    @Test
    fun rustEngineUnavailableDoesNotThrow() {
        // Plain JVM unit tests have no libopennow_engine.so: the loader must report unavailable.
        assertFalse(RustEngine.available)
        assertNull(RustEngine.info())
    }

    @Test
    fun legacyNvstOptInMigratesToRustEngine() {
        val legacy = AppSettings(stream = StreamSettings(experimentalNvst = true), nvstOptInVersion = 1)
        val migrated = legacy.withCurrentNvstOptInDefault()
        assertEquals(StreamEngine.Rust, migrated.stream.engine)
        assertEquals(true, migrated.stream.experimentalNvst)
        assertEquals(NVST_OPT_IN_VERSION, migrated.nvstOptInVersion)
    }

    @Test
    fun pre163AutomaticNvstOptInStaysClassic() {
        val auto = AppSettings(stream = StreamSettings(experimentalNvst = true), nvstOptInVersion = 0)
        assertEquals(StreamEngine.Classic, auto.withCurrentNvstOptInDefault().stream.engine)
        assertFalse(auto.withCurrentNvstOptInDefault().stream.experimentalNvst)
    }

    @Test
    fun rustEngineEnablesNvstAndClassicDisablesIt() {
        assertEquals(true, StreamSettings().withEngine(StreamEngine.Rust).experimentalNvst)
        assertFalse(StreamSettings(experimentalNvst = true).withEngine(StreamEngine.Classic).experimentalNvst)
    }

    @Test
    fun unavailableEngineRunsTheSessionOnTheClassicTransport() {
        val rust = AppSettings(stream = StreamSettings().withEngine(StreamEngine.Rust))
        assertFalse(rust.withEngineAvailability(false).stream.experimentalNvst)
        assertEquals(StreamEngine.Rust, rust.withEngineAvailability(false).stream.engine)
        assertEquals(rust, rust.withEngineAvailability(true))
    }
}

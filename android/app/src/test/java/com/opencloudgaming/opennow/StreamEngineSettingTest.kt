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
}

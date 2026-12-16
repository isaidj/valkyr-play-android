package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteTouchProfilesTest {
    private val presetJson = exportTouchPresetJson(
        TouchControlPreset("ignored", "Valheim · Teclado", AndroidTouchSettings(keyboardModeEnabled = true)),
    )

    private fun file(profiles: String, format: String = "valkyr-touch-profiles") =
        """{"format":"$format","version":1,"settings":{"future":true},"profiles":[$profiles]}"""

    private fun profile(id: String = "valheim", presets: String = """{"id":"valheim_kbm","revision":3,"preset":$presetJson}""") =
        """{"id":"$id","titleMatchers":["Valheim"],"presets":[$presets]}"""

    @Test fun parsesProfilesWithRevisionAndStableId() {
        val parsed = parseRemoteTouchProfiles(file(profile()))!!
        assertEquals(1, parsed.size)
        assertEquals("valheim", parsed[0].id)
        assertEquals(listOf("valheim"), parsed[0].titleMatchers)
        assertEquals(3, parsed[0].presets[0].revision)
        assertEquals("valheim_kbm", parsed[0].presets[0].preset.id)
        assertEquals("Valheim · Teclado", parsed[0].presets[0].preset.name)
    }

    @Test fun wrongFormatOrBrokenJsonIsInvalid() {
        assertNull(parseRemoteTouchProfiles(file(profile(), format = "other")))
        assertNull(parseRemoteTouchProfiles(file(profile()).dropLast(5)))
        assertNull(parseRemoteTouchProfiles(""))
    }

    @Test fun presetsWithoutIdOrBadControlsAreDropped() {
        val presets = """{"revision":1,"preset":$presetJson},{"id":"bad","revision":1,"preset":{"format":"nope"}}"""
        val parsed = parseRemoteTouchProfiles(file(profile(presets = presets) + "," + profile(id = "ok")))!!
        assertEquals(listOf("ok"), parsed.map { it.id })
    }

    @Test fun emptyProfileListIsValid() {
        assertTrue(parseRemoteTouchProfiles(file(""))!!.isEmpty())
    }

    @Test fun oversizedFileIsRejected() {
        assertNull(parseRemoteTouchProfiles(file(profile()) + " ".repeat(MAX_REMOTE_TOUCH_PROFILES_BYTES)))
    }

    @Test fun twoLetterMatchersAreIgnored() {
        val text = file("""{"id":"x","titleMatchers":["ow"],"presets":[{"id":"x_kbm","revision":1,"preset":$presetJson}]}""")
        assertTrue(parseRemoteTouchProfiles(text)!!.isEmpty())
    }
}

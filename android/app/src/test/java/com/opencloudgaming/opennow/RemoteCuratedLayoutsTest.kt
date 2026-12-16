package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCuratedLayoutsTest {
    private val valheim = GameInfo(id = "77", uuid = "valheim-uuid", title = "Valheim")
    private val key = valheim.touchLayoutKey()!!

    private fun remote(revision: Int, opacity: Float, presetId: String = "valheim_kbm", profileId: String = "valheim", matcher: String = "valheim") =
        listOf(RemoteGameTouchProfile(profileId, listOf(matcher), listOf(
            RemoteTouchPreset(revision, TouchControlPreset(presetId, "Valheim · Teclado", AndroidTouchSettings(opacity = opacity))),
        )))

    @Test fun remoteProfileSeedsAndSelectsLayout() {
        val settings = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
        val profile = settings.gameTouchLayouts.getValue(key)
        assertEquals("curated_valheim_kbm", profile.selected?.id)
        assertEquals(0.5f, profile.selected!!.controls.opacity)
        assertEquals(1, profile.selected!!.curatedRevision)
    }

    @Test fun higherRevisionReplacesUneditedLayout() {
        val seeded = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
        val updated = seeded.ensuringCuratedGameTouchLayouts(valheim, remote(2, 0.9f))
        val layout = updated.gameTouchLayouts.getValue(key).selected!!
        assertEquals(0.9f, layout.controls.opacity)
        assertEquals(2, layout.curatedRevision)
    }

    @Test fun deviceTogglesDoNotCountAsEdits() {
        val seeded = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
        val layoutId = seeded.gameTouchLayouts.getValue(key).selectedId
        val toggled = seeded.copy(androidTouch = seeded.androidTouch.copy(enabled = false))
            .updateTouchLayout(key, layoutId) { it }
        val updated = toggled.ensuringCuratedGameTouchLayouts(valheim, remote(2, 0.9f))
        assertEquals(0.9f, updated.gameTouchLayouts.getValue(key).selected!!.controls.opacity)
    }

    @Test fun playerEditsSurviveNewRevision() {
        val seeded = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
        val layoutId = seeded.gameTouchLayouts.getValue(key).selectedId
        val edited = seeded.updateTouchLayout(key, layoutId) { it.copy(opacity = 0.3f) }
        val updated = edited.ensuringCuratedGameTouchLayouts(valheim, remote(2, 0.9f))
        val layout = updated.gameTouchLayouts.getValue(key).selected!!
        assertEquals(0.3f, layout.controls.opacity)
    }

    @Test fun sameRevisionDoesNotTouchLayouts() {
        val seeded = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
        assertTrue(seeded === seeded.ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.9f)))
    }

    @Test fun remoteProfileWithBuiltinIdWins() {
        val witcher = GameInfo(id = "5", title = "The Witcher 3: Wild Hunt")
        val override = remote(1, 0.42f, presetId = "witcher3_remote", profileId = "witcher_3", matcher = "witcher 3")
        val profile = curatedGameTouchProfileFor(witcher, override)!!
        assertEquals("witcher3_remote", profile.primaryPreset.id)
    }

    @Test fun builtinProfilesStillWorkWithoutRemote() {
        val finals = GameInfo(id = "6", title = "THE FINALS")
        assertEquals("the_finals", curatedGameTouchProfileFor(finals, emptyList())?.id)
    }
}

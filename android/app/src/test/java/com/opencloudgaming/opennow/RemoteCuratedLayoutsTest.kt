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

    @Test fun resetRestoresTheLatestRemoteVersionOfAnEditedLayout() {
        val seeded = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
        val layoutId = seeded.gameTouchLayouts.getValue(key).selectedId!!
        val edited = seeded.updateTouchLayout(key, layoutId) { it.copy(opacity = 0.3f) }
            .ensuringCuratedGameTouchLayouts(valheim, remote(2, 0.9f))
        assertTrue(edited.canResetCuratedGameTouchLayout(valheim, layoutId, remote(2, 0.9f)))
        val reset = edited.resetCuratedGameTouchLayout(valheim, layoutId, remote(2, 0.9f))
        val layout = reset.gameTouchLayouts.getValue(key).selected!!
        assertEquals(0.9f, layout.controls.opacity)
        assertEquals(2, layout.curatedRevision)
        assertTrue(!reset.canResetCuratedGameTouchLayout(valheim, layoutId, remote(2, 0.9f)))
    }

    @Test fun playerLayoutsCannotBeReset() {
        val settings = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
            .createGameTouchLayout(key, "Mío")
        val mine = settings.gameTouchLayouts.getValue(key).selectedId!!
        assertTrue(!settings.canResetCuratedGameTouchLayout(valheim, mine, remote(1, 0.5f)))
        assertTrue(settings === settings.resetCuratedGameTouchLayout(valheim, mine, remote(1, 0.5f)))
    }

    @Test fun editFlagSurvivesAppUpdatesThatChangeSerializedDefaults() {
        val seeded = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
        val layoutId = seeded.gameTouchLayouts.getValue(key).selectedId!!
        val profile = seeded.gameTouchLayouts.getValue(key)
        // Simulates a stored layout whose serialized form no longer matches the seed (new fields/defaults).
        val drifted = seeded.copy(gameTouchLayouts = seeded.gameTouchLayouts + (key to profile.copy(
            layouts = profile.layouts.map { if (it.id == layoutId) it.copy(controls = it.controls.copy(buttonScale = 1.01f)) else it },
        )))
        val updated = drifted.ensuringCuratedGameTouchLayouts(valheim, remote(2, 0.9f))
        assertEquals(0.9f, updated.gameTouchLayouts.getValue(key).selected!!.controls.opacity)
    }

    @Test fun remoteMatchersNeedWholeWordsAndCannotStealBuiltinGames() {
        val sloppy = listOf(RemoteGameTouchProfile("oops", listOf("the"), listOf(
            RemoteTouchPreset(1, TouchControlPreset("oops_kbm", "Oops", AndroidTouchSettings())),
        )))
        assertEquals("the_finals", curatedGameTouchProfileFor(GameInfo(id = "6", title = "THE FINALS"), sloppy)?.id)
        val ark = remote(1, 0.5f, presetId = "ark_kbm", profileId = "ark", matcher = "ark")
        assertEquals(null, curatedGameTouchProfileFor(GameInfo(id = "8", title = "Darkest Dungeon"), ark))
        assertEquals("ark", curatedGameTouchProfileFor(GameInfo(id = "9", title = "ARK: Survival Ascended"), ark)?.id)
    }

    @Test fun defaultSelectionIsKeptWhenRemoteAddsPresets() {
        val seeded = AppSettings().ensuringCuratedGameTouchLayouts(valheim, remote(1, 0.5f))
            .selectGameTouchLayout(key, null)
        val withExtra = listOf(RemoteGameTouchProfile("valheim", listOf("valheim"), listOf(
            RemoteTouchPreset(1, TouchControlPreset("valheim_kbm", "Valheim · Teclado", AndroidTouchSettings(opacity = 0.5f))),
            RemoteTouchPreset(1, TouchControlPreset("valheim_pad", "Valheim · Mando", AndroidTouchSettings())),
        )))
        val updated = seeded.ensuringCuratedGameTouchLayouts(valheim, withExtra)
        assertEquals(2, updated.gameTouchLayouts.getValue(key).layouts.size)
        assertEquals(null, updated.gameTouchLayouts.getValue(key).selectedId)
    }
}

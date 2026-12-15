package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameTouchLayoutsTest {
    private val firstGame = GameInfo(id = "42", uuid = "game-uuid", title = "Example")
    private val secondGame = GameInfo(id = "9", title = firstGame.title)
    private val firstKey = firstGame.touchLayoutKey()!!
    private val secondKey = secondGame.touchLayoutKey()!!

    @Test fun layoutsAreIndependentAndSelectionsSurviveBackup() {
        val initial = AppSettings(androidTouch = AndroidTouchSettings(opacity = 0.72f))
        val first = initial.createGameTouchLayout(firstKey, "  Racing  ")
        val racing = first.gameTouchLayouts.getValue(firstKey).selected!!
        val withRacingEdit = first.updateTouchLayout(firstKey, racing.id) { it.copy(opacity = 0.54f) }
        val withSecondLayout = withRacingEdit.createGameTouchLayout(firstKey, "Menus")
        val menus = withSecondLayout.gameTouchLayouts.getValue(firstKey).selected!!
        assertEquals("Racing", racing.name)
        assertEquals(0.54f, menus.controls.opacity)
        assertNotEquals(racing.id, menus.id)

        val settings = withSecondLayout
            .updateTouchLayout(firstKey, menus.id) { it.copy(opacity = 0.29f) }
            .createGameTouchLayout(secondKey, "Racing")
            .selectGameTouchLayout(firstKey, racing.id)
        val restored = decodeSettingsBackup(encodeSettingsBackup(settings).inputStream())
        assertEquals(racing.id, restored.gameTouchLayouts.getValue(firstKey).selected?.id)
        assertEquals(0.54f, restored.gameTouchLayouts.getValue(firstKey).selected?.controls?.opacity)
        assertEquals(0.29f, restored.gameTouchLayouts.getValue(firstKey).layouts.last().controls.opacity)
        assertEquals(0.72f, restored.gameTouchLayouts.getValue(secondKey).selected?.controls?.opacity)
        assertEquals(0.72f, restored.androidTouch.opacity)
        assertEquals(firstKey, firstGame.copy(launchAppId = "123", selectedVariantIndex = 2).touchLayoutKey())
    }

    @Test fun delayedEditorSaveTargetsItsOriginalLayoutAndDeletedLayoutsCannotOverwriteDefault() {
        val initial = AppSettings().createGameTouchLayout(firstKey, "First")
        val first = initial.gameTouchLayouts.getValue(firstKey).selected!!
        val switched = initial.createGameTouchLayout(firstKey, "Second")
        val second = switched.gameTouchLayouts.getValue(firstKey).selected!!
        val edited = switched.updateTouchLayout(firstKey, first.id) {
            it.withOffset("face_landscape", 12f, 23f)
        }
        val profile = edited.gameTouchLayouts.getValue(firstKey)
        assertEquals(second, profile.selected)
        assertEquals(TouchOffset(12f, 23f), profile.layouts.first().controls.getOffset("face_landscape"))
        val deleted = edited.deleteGameTouchLayout(firstKey, second.id)
        assertNull(deleted.gameTouchLayouts.getValue(firstKey).selected)
        assertEquals(deleted, deleted.updateTouchLayout(firstKey, second.id) { it.copy(scale = 1.2f) })
        assertEquals(deleted.androidTouch, deleted.touchSettingsFor(null))
    }

    @Test fun perGameLayoutsOwnTheirInputModeAndNeverContaminateGlobalDefaults() {
        val initial = AppSettings().createGameTouchLayout(firstKey, "Keyboard")
        val layout = initial.gameTouchLayouts.getValue(firstKey).selected!!
        val button = KeyboardOverlayButton(id = "custom", actionId = "letter_d")
        val edited = initial.updateTouchLayout(firstKey, layout.id) {
            it.copy(keyboardModeEnabled = true, mouseButtonDragEnabled = true, aimMode = TouchAimMode.DragToRightStick)
                .withKeyboardButtonAdded(button)
                .withOffset("${button.positionKey()}_portrait", 10f, 20f)
                .withButtonAppearance(button.appearanceKey(), TouchButtonAppearance(label = "Custom"))
        }
        // Global default stays untouched (gamepad, LockJoystick, no custom buttons) for all other games!
        assertEquals(false, edited.androidTouch.keyboardModeEnabled)
        assertEquals(false, edited.androidTouch.mouseButtonDragEnabled)
        assertEquals(TouchAimMode.LockJoystick, edited.androidTouch.aimMode)
        assertEquals(false, edited.androidTouch.keyboardButtons.any { it.id == button.id })

        // Active firstGame layout keeps its own self-contained KB+M mode & buttons while inheriting enabled flag.
        val active = edited.touchSettingsFor(edited.gameTouchLayouts.getValue(firstKey).selected)
        assertEquals(true, active.keyboardModeEnabled)
        assertEquals(true, active.mouseButtonDragEnabled)
        assertEquals("Custom", active.buttonAppearances[button.appearanceKey()]?.label)
        assertEquals(TouchOffset(10f, 20f), active.getOffset("${button.positionKey()}_portrait"))
        assertEquals(true, active.keyboardButtons.any { it.id == button.id })

        // Auto-forking an uncustomized second game isolates its edit from global defaults.
        val forked = edited.updateTouchLayout(secondKey, null, autoCreateName = "Valheim") {
            it.copy(aimMode = TouchAimMode.DragToRightStick, joystickMode = TouchJoystickMode.Dynamic)
        }
        assertEquals(TouchAimMode.LockJoystick, forked.androidTouch.aimMode)
        assertEquals(TouchJoystickMode.Fixed, forked.androidTouch.joystickMode)
        val valheimLayout = forked.gameTouchLayouts.getValue(secondKey).selected!!
        assertEquals("Valheim", valheimLayout.name)
        assertEquals(TouchAimMode.DragToRightStick, forked.touchSettingsFor(valheimLayout).aimMode)
    }

    @Test fun settingsWithoutGameLayoutsKeepTheirExistingDefault() {
        val restored = loadAndroidSettings("""{"androidTouch":{"opacity":0.4}}""", playStoreRelease = false)
        assertEquals(0.4f, restored.touchSettingsFor(restored.gameTouchLayouts[firstKey]?.selected).opacity)
        assertEquals(emptyMap<String, GameTouchLayouts>(), restored.gameTouchLayouts)
    }

    @Test fun aSharedLayoutKeepsItsButtonsAndPositionsWhenImportedForAnotherGame() {
        val source = AppSettings(androidTouch = AndroidTouchSettings(mouseButtonDragEnabled = true))
            .createGameTouchLayout(firstKey, "Menus")
        val layout = source.gameTouchLayouts.getValue(firstKey).selected!!
        val edited = source.updateTouchLayout(firstKey, layout.id) {
            it.withGeneratedHud(listOf(GeneratedHudButton("Jump", "space", 0.85f, 0.65f)))
        }
        val shared = edited.gameTouchLayouts.getValue(firstKey).selected!!
        val imported = importTouchPreset(shared.shareCode())!!
        val settings = edited.addGameTouchLayout(secondKey, imported.name, imported.controls)
        val saved = settings.gameTouchLayouts.getValue(secondKey).selected!!

        assertNotEquals(shared.id, saved.id)
        assertEquals(shared, settings.gameTouchLayouts.getValue(firstKey).selected)
        assertEquals("Menus", saved.name)
        assertEquals(shared.controls.keyboardButtons, saved.controls.keyboardButtons)
        assertEquals(shared.controls.buttonAppearances, saved.controls.buttonAppearances)
        assertEquals(true, imported.controls.mouseButtonDragEnabled)
        assertEquals(true, settings.touchSettingsFor(saved).mouseButtonDragEnabled)
        val restored = decodeSettingsBackup(encodeSettingsBackup(settings).inputStream())
        assertEquals(settings.gameTouchLayouts, restored.gameTouchLayouts)
    }

    @Test fun generatedHudRejectsInvalidBindingsAndUsesEditableScaledPositions() {
        val hud = parseGeneratedHud("""
            [
              {"label":"Jump","actionId":"space","x":0.75,"y":0.5},
              {"label":"Duplicate","actionId":"letter_a","x":0.75,"y":0.5},
              {"label":"Bad binding","actionId":"launch_program","x":0.1,"y":0.1},
              {"label":"Out of bounds","actionId":"letter_b","x":1.1,"y":0.3}
            ]
        """.trimIndent())
        val buttons = AndroidTouchSettings().withGeneratedHud(hud).normalizedTouchControls().keyboardButtons
        val button = buttons.single()
        assertEquals("space", button.actionId)
        assertEquals(TouchOffset(0.75f, 0.5f), button.relativePosition)
        assertEquals(TouchOffset(-200f, -200f), keyboardButtonViewportOffset(
            button.layoutIndex, 50f, 48f, 848f, 448f, relativePosition = button.relativePosition,
        ))
        val edited = TouchOffset(-7f, -80f)
        assertEquals(edited, keyboardButtonViewportOffset(
            button.layoutIndex, 50f, 48f, 848f, 448f, storedOffset = edited, relativePosition = button.relativePosition,
        ))
    }
}

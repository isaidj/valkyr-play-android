package com.opencloudgaming.opennow

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class TheFinalsTouchProfileTest {
    @Test fun wasdStickAutoSprintEngagesOnlyOnFullForwardPush() {
        assertEquals(setOf(KeyEvent.KEYCODE_W), keyboardStickKeyCodes(0f, -0.95f))
        assertEquals(
            setOf(KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_SHIFT_LEFT),
            keyboardStickKeyCodes(0f, -0.95f, autoSprint = true),
        )
        assertEquals(
            setOf(KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_SHIFT_LEFT),
            keyboardStickKeyCodes(0.45f, -0.92f, autoSprint = true),
        )
        assertEquals(setOf(KeyEvent.KEYCODE_W), keyboardStickKeyCodes(0f, -0.70f, autoSprint = true))
        assertEquals(setOf(KeyEvent.KEYCODE_S), keyboardStickKeyCodes(0f, 0.95f, autoSprint = true))
        assertEquals(setOf(KeyEvent.KEYCODE_D), keyboardStickKeyCodes(0.95f, 0f, autoSprint = true))
    }

    @Test fun comboCatalogActionsEncodeAdsFireQuickSlideAndStrongAttack() {
        val adsFire = keyboardButtonOption("mouse_ads_fire")
        assertNotNull(adsFire)
        assertEquals(3, adsFire!!.mouseButton)
        assertEquals(listOf(1), adsFire.extraMouseButtons)

        val quickSlide = keyboardButtonOption("slide_sprint")
        assertNotNull(quickSlide)
        assertEquals(KeyEvent.KEYCODE_SHIFT_LEFT, quickSlide!!.keyCode)
        assertEquals(listOf(KeyEvent.KEYCODE_CTRL_LEFT), quickSlide.extraKeyCodes)

        val strongAttack = keyboardButtonOption("witcher_strong_attack")
        assertNotNull(strongAttack)
        assertEquals(KeyEvent.KEYCODE_SHIFT_LEFT, strongAttack!!.keyCode)
        assertEquals(1, strongAttack.mouseButton)
    }

    @Test fun allCuratedGameLayoutsAreValidKeepClearCameraZoneAndRoundTripYaml() {
        val builtins = builtinTouchPresets()
        val kbmIds = listOf(
            THE_FINALS_2F_KBM_PRESET_ID,
            THE_FINALS_3F_KBM_PRESET_ID,
            THE_FINALS_4F_KBM_PRESET_ID,
            WOW_FOREVER_MMO_PRESET_ID,
            WOW_FOREVER_CURSOR_PRESET_ID,
            WITCHER3_TOUCH_KBM_PRESET_ID,
            POE2_ARPG_WASD_KBM_PRESET_ID,
        )
        kbmIds.forEach { id ->
            val preset = builtins.first { it.id == id }
            assertTrue("Expected KB+M mode for $id", preset.controls.keyboardModeEnabled)
            assertEquals("Expected Dynamic joystick for $id", TouchJoystickMode.Dynamic, preset.controls.joystickMode)
            preset.controls.keyboardButtons.forEach { btn ->
                assertNotNull("Missing catalog option for ${btn.actionId} in $id", keyboardButtonOption(btn.actionId))
                val pos = btn.relativePosition
                assertNotNull("Missing relative position for ${btn.id} in $id", pos)
                assertTrue("Out-of-bounds pos for ${btn.id} in $id", pos!!.x in 0f..1f && pos.y in 0f..1f)
                assertNotNull("Missing appearance for ${btn.id} in $id", preset.controls.buttonAppearances[btn.appearanceKey()])
                // Keep the center-right camera-drag corridor (x=0.45..0.77, y=0.20..0.78) completely free!
                val inCameraCorridor = pos.x in 0.45f..0.77f && pos.y in 0.20f..0.78f
                assertFalse("Button ${btn.id} in $id encroaches into center-right camera corridor at $pos", inCameraCorridor)
            }
            val roundTripped = importTouchPreset(exportTouchPreset(preset))
            assertNotNull("YAML round-trip failed for $id", roundTripped)
            assertEquals(preset.controls.normalizedPresetControls(), roundTripped!!.controls)
        }

        // WoW Forever MMO preset must enable right-mouse camera drag; Cursor mode must disable it.
        assertTrue(builtins.first { it.id == WOW_FOREVER_MMO_PRESET_ID }.controls.cameraDragHoldsRightMouse)
        assertFalse(builtins.first { it.id == WOW_FOREVER_CURSOR_PRESET_ID }.controls.cameraDragHoldsRightMouse)

        // Gamepad shooter/action presets must use pure Xbox DragToRightStick (no mouse leakage) and round-trip cleanly.
        listOf(THE_FINALS_2F_GAMEPAD_PRESET_ID, WITCHER3_GAMEPAD_PRESET_ID).forEach { id ->
            val preset = builtins.first { it.id == id }
            assertFalse(preset.controls.keyboardModeEnabled)
            assertFalse(preset.controls.mousePad)
            assertFalse(preset.controls.mouseWithTouchController)
            assertEquals(TouchAimMode.DragToRightStick, preset.controls.aimMode)
            assertEquals(TouchJoystickMode.Dynamic, preset.controls.joystickMode)
            val roundTripped = importTouchPreset(exportTouchPreset(preset))
            assertNotNull("YAML round-trip failed for $id", roundTripped)
            assertEquals(preset.controls.normalizedPresetControls(), roundTripped!!.controls)
        }

        // PoE 2 dynamic ARPG preset must use ArpgSkillWheel, dynamic left stick, Xbox badges, fixed Portal/L3, and hybrid touch-mouse.
        val poe2Dynamic = builtins.first { it.id == POE2_ARPG_DYNAMIC_GAMEPAD_PRESET_ID }
        assertFalse(poe2Dynamic.controls.keyboardModeEnabled)
        assertEquals(TouchAimMode.ArpgSkillWheel, poe2Dynamic.controls.aimMode)
        assertEquals(TouchJoystickMode.Dynamic, poe2Dynamic.controls.joystickMode)
        assertEquals(TouchButtonBadgeMode.IconAndGamepad, poe2Dynamic.controls.touchButtonBadgeMode)
        assertTrue(poe2Dynamic.controls.mousePad)
        assertTrue(poe2Dynamic.controls.mouseWithTouchController)
        assertEquals(true, poe2Dynamic.controls.buttonAppearances["LT"]?.toggle)
        assertEquals(true, poe2Dynamic.controls.buttonAppearances["RB"]?.aimOnDrag)
        assertEquals(false, poe2Dynamic.controls.buttonAppearances["B"]?.aimOnDrag)
        assertEquals("Door", poe2Dynamic.controls.buttonAppearances["extra1"]?.icon)
        assertEquals("Build", poe2Dynamic.controls.buttonAppearances["extra2"]?.icon)
        assertEquals("Inventory", poe2Dynamic.controls.buttonAppearances["◀"]?.icon)
        assertEquals("Puzzle", poe2Dynamic.controls.buttonAppearances["LS"]?.icon)
        val poe2RoundTripped = importTouchPreset(exportTouchPreset(poe2Dynamic))
        assertNotNull("YAML round-trip failed for PoE 2 Dynamic ARPG", poe2RoundTripped)
        assertEquals(poe2Dynamic.controls.normalizedPresetControls(), poe2RoundTripped!!.controls)
    }

    @Test fun touchLayoutVisualPreviewClassifiesAllModesAndBuildsSummaryChips() {
        val poe2Arpg = poe2ArpgDynamicGamepadPreset().controls
        assertEquals(TouchLayoutPreviewKind.ArpgSkillWheel, touchLayoutPreviewKind(poe2Arpg))
        val arpgBadges = touchLayoutSummaryBadges(poe2Arpg)
        assertTrue(arpgBadges.contains("Rueda ARPG 360°"))
        assertTrue(arpgBadges.contains("Stick Dinámico"))
        assertTrue(arpgBadges.contains("Modo Menú INV"))
        assertTrue(arpgBadges.contains("Insignias Xbox"))

        val poe2Wasd = poe2ArpgWasdKbmPreset().controls
        assertEquals(TouchLayoutPreviewKind.KeyboardMouse, touchLayoutPreviewKind(poe2Wasd))
        assertTrue(touchLayoutSummaryBadges(poe2Wasd).contains("Teclado + Ratón"))

        val finalsPad = theFinals2FingerGamepadPreset().controls
        assertEquals(TouchLayoutPreviewKind.GamepadDragAim, touchLayoutPreviewKind(finalsPad))
        assertTrue(touchLayoutSummaryBadges(finalsPad).contains("Mando · Cámara Arrastre"))

        val classic = AndroidTouchSettings()
        assertEquals(TouchLayoutPreviewKind.GamepadClassic, touchLayoutPreviewKind(classic))
        assertTrue(touchLayoutSummaryBadges(classic).contains("Mando Xbox"))
    }

    @Test fun gamepadBadgeSpecsResolveXboxKeysAndDetectCustomVisuals() {
        assertEquals("A", gamepadBadgeSpecFor("A")?.code)
        assertEquals("B", gamepadBadgeSpecFor("B")?.code)
        assertEquals("X", gamepadBadgeSpecFor("X")?.code)
        assertEquals("Y", gamepadBadgeSpecFor("Y")?.code)
        assertEquals("RB", gamepadBadgeSpecFor("RB")?.code)
        assertEquals("RT", gamepadBadgeSpecFor("RT")?.code)
        assertEquals("LB", gamepadBadgeSpecFor("LB")?.code)
        assertEquals("LT", gamepadBadgeSpecFor("LT")?.code)
        assertEquals("L3", gamepadBadgeSpecFor("LS")?.code)
        assertEquals("R3", gamepadBadgeSpecFor("RS")?.code)
        assertEquals("VIEW", gamepadBadgeSpecFor("◀")?.code)
        assertEquals("MENU", gamepadBadgeSpecFor("▶")?.code)
        assertEquals("▲", gamepadBadgeSpecFor("DPAD_UP")?.code)
        assertEquals("▼", gamepadBadgeSpecFor("DPAD_DOWN")?.code)
        assertEquals("◀", gamepadBadgeSpecFor("DPAD_LEFT")?.code)
        assertEquals("▶", gamepadBadgeSpecFor("DPAD_RIGHT")?.code)
        assertNull(gamepadBadgeSpecFor("keyboard_custom_poe2_lmb"))

        val specX = gamepadBadgeSpecFor("X")
        assertFalse(hasCustomGamepadVisual(null, specX))
        assertFalse(hasCustomGamepadVisual(TouchButtonAppearance(label = "X"), specX))
        assertTrue(hasCustomGamepadVisual(TouchButtonAppearance(label = "Hab 1", icon = "Grenade"), specX))
        assertTrue(hasCustomGamepadVisual(TouchButtonAppearance(label = "Disparar"), specX))
    }

    @Test fun radialSkillOffsetToRightStickPreservesAutoTargetOnTapAndAims360OnDrag() {
        // Quick tap inside deadzone stays zero so PoE 2 uses native smart auto-targeting.
        val tap = radialSkillOffsetToRightStick(4f, -3f)
        assertEquals(0f, tap.x, 1e-4f)
        assertEquals(0f, tap.y, 1e-4f)

        // Dragging right beyond deadzone immediately clears controller aim deadzone (>= 0.40).
        val mildRight = radialSkillOffsetToRightStick(18f, 0f)
        assertTrue("Expected immediate aim engage >= 0.40, got ${mildRight.x}", mildRight.x >= 0.40f && mildRight.x < 0.75f)
        assertEquals(0f, mildRight.y, 1e-4f)

        // Full drag straight up reaches full -1.0 Y deflection.
        val fullUp = radialSkillOffsetToRightStick(0f, -80f)
        assertEquals(0f, fullUp.x, 1e-4f)
        assertEquals(-1f, fullUp.y, 1e-3f)

        // 45-degree upper-left drag outputs equal negative X & Y along the unit circle.
        val diag = radialSkillOffsetToRightStick(-60f, -60f)
        assertEquals(-0.7071f, diag.x, 1e-2f)
        assertEquals(-0.7071f, diag.y, 1e-2f)
    }

    @Test fun dragDeltaToRightStickConvertsVelocityClearsDeadzoneAndStopsAtZero() {
        val idle = dragDeltaToRightStickValue(0f, 0f, 16L, deadZone = 0.08f, sensitivity = 1.4f)
        assertEquals(0f, idle.x, 1e-4f)
        assertEquals(0f, idle.y, 1e-4f)

        val slowRight = dragDeltaToRightStickValue(1.5f, 0f, 16L, deadZone = 0.08f, sensitivity = 1.4f)
        assertTrue("Slow drag should clear inner deadzone", slowRight.x >= 0.15f && slowRight.x < 0.6f)
        assertEquals(0f, slowRight.y, 1e-4f)

        val fastLeft = dragDeltaToRightStickValue(-25f, 0f, 16L, deadZone = 0.08f, sensitivity = 1.4f)
        assertEquals(-1f, fastLeft.x, 1e-3f)
        assertEquals(0f, fastLeft.y, 1e-4f)

        val diagonal = dragDeltaToRightStickValue(6f, -6f, 16L, deadZone = 0.08f, sensitivity = 1.0f)
        assertTrue(diagonal.x > 0f && diagonal.y < 0f)
        assertEquals(diagonal.x, -diagonal.y, 1e-3f)
    }

    @Test fun curatedLayoutsAutoSeedForTheFinalsWowForeverWitcher3AndPoe2() {
        val theFinals = GameInfo(id = "finals", title = "THE FINALS", launchAppId = "2073850", imageUrl = "")
        val wowForever = GameInfo(id = "wow", title = "World of Warcraft: Forever", launchAppId = "wow-forever", imageUrl = "")
        val witcher3 = GameInfo(id = "w3", title = "The Witcher 3: Wild Hunt", launchAppId = "292030", imageUrl = "")
        val poe2 = GameInfo(id = "poe2", title = "Path of Exile 2", launchAppId = "2694490", imageUrl = "")
        val otherGame = GameInfo(id = "other", title = "Cyberpunk 2077", launchAppId = "1091500", imageUrl = "")

        assertTrue(AppSettings().ensuringCuratedGameTouchLayouts(otherGame).gameTouchLayouts.isEmpty())

        val seededFinals = AppSettings().ensuringCuratedGameTouchLayouts(theFinals)
        assertEquals(4, seededFinals.gameTouchLayouts[theFinals.touchLayoutKey()]?.layouts?.size)
        assertEquals("curated_$THE_FINALS_2F_KBM_PRESET_ID", seededFinals.gameTouchLayouts[theFinals.touchLayoutKey()]?.selectedId)

        val seededWow = AppSettings().ensuringCuratedGameTouchLayouts(wowForever)
        assertEquals(2, seededWow.gameTouchLayouts[wowForever.touchLayoutKey()]?.layouts?.size)
        assertEquals("curated_$WOW_FOREVER_MMO_PRESET_ID", seededWow.gameTouchLayouts[wowForever.touchLayoutKey()]?.selectedId)

        val seededWitcher = AppSettings().ensuringCuratedGameTouchLayouts(witcher3)
        assertEquals(2, seededWitcher.gameTouchLayouts[witcher3.touchLayoutKey()]?.layouts?.size)
        assertEquals("curated_$WITCHER3_TOUCH_KBM_PRESET_ID", seededWitcher.gameTouchLayouts[witcher3.touchLayoutKey()]?.selectedId)

        val seededPoe2 = AppSettings().ensuringCuratedGameTouchLayouts(poe2)
        val poe2Active = seededPoe2.touchSettingsFor(seededPoe2.gameTouchLayouts[poe2.touchLayoutKey()]?.selected)
        assertEquals(2, seededPoe2.gameTouchLayouts[poe2.touchLayoutKey()]?.layouts?.size)
        assertEquals("curated_$POE2_ARPG_DYNAMIC_GAMEPAD_PRESET_ID", seededPoe2.gameTouchLayouts[poe2.touchLayoutKey()]?.selectedId)
        assertFalse(poe2Active.keyboardModeEnabled)
        assertEquals(TouchAimMode.ArpgSkillWheel, poe2Active.aimMode)
        assertEquals(TouchJoystickMode.Dynamic, poe2Active.joystickMode)
        // Global androidTouch MUST stay clean (LockJoystick) so Valheim / other games never get PoE 2's ARPG HUD!
        assertEquals(TouchAimMode.LockJoystick, seededPoe2.androidTouch.aimMode)
        assertEquals(TouchJoystickMode.Fixed, seededPoe2.androidTouch.joystickMode)
        assertFalse(seededPoe2.androidTouch.keyboardModeEnabled)

        // Switching to Valheim immediately after PoE 2 & THE FINALS resolves clean standard Xbox gamepad!
        val valheim = GameInfo(id = "valheim", title = "Valheim", launchAppId = "892970", imageUrl = "")
        val afterBothCurated = seededPoe2
            .ensuringCuratedGameTouchLayouts(theFinals)
            .ensuringCuratedGameTouchLayouts(valheim)
        val valheimTouch = afterBothCurated.touchSettingsFor(afterBothCurated.gameTouchLayouts[valheim.touchLayoutKey()]?.selected)
        assertEquals(TouchAimMode.LockJoystick, valheimTouch.aimMode)
        assertFalse(valheimTouch.keyboardModeEnabled)
        assertEquals(TouchJoystickMode.Fixed, valheimTouch.joystickMode)

        // Switching PoE 2 to WASD + Keyboard affects ONLY PoE 2, never Valheim or global androidTouch.
        val poe2WasdSelected = afterBothCurated.selectGameTouchLayout(
            poe2.touchLayoutKey()!!,
            "curated_$POE2_ARPG_WASD_KBM_PRESET_ID",
        )
        assertTrue(poe2WasdSelected.touchSettingsFor(poe2WasdSelected.gameTouchLayouts[poe2.touchLayoutKey()]?.selected).keyboardModeEnabled)
        assertFalse(poe2WasdSelected.androidTouch.keyboardModeEnabled)
        assertFalse(poe2WasdSelected.touchSettingsFor(poe2WasdSelected.gameTouchLayouts[valheim.touchLayoutKey()]?.selected).keyboardModeEnabled)

        // Upgrading from v2.6.6 replaces legacy curated IDs while preserving custom user layouts.
        val gameKey = theFinals.touchLayoutKey()!!
        val userCustom = GameTouchLayout("user_custom_1", "Mi Layout", AndroidTouchSettings())
        val legacySettings = AppSettings(
            gameTouchLayouts = mapOf(
                gameKey to GameTouchLayouts(
                    layouts = listOf(
                        GameTouchLayout("curated_the_finals_fortnite_kbm", "Old KB", AndroidTouchSettings()),
                        userCustom,
                    ),
                    selectedId = "curated_the_finals_fortnite_kbm",
                ),
            ),
        )
        val upgraded = legacySettings.ensuringCuratedGameTouchLayouts(theFinals)
        val upgradedProfile = upgraded.gameTouchLayouts[gameKey]!!
        assertEquals(5, upgradedProfile.layouts.size)
        assertTrue(upgradedProfile.layouts.any { it.id == "user_custom_1" })
        assertEquals("curated_$THE_FINALS_2F_KBM_PRESET_ID", upgradedProfile.selectedId)

        // Upgrading PoE 2 from v2.7.1 (v2) replaces curated v2 with v3 while keeping custom layouts.
        val poe2Key = poe2.touchLayoutKey()!!
        val legacyPoe2Settings = AppSettings(
            gameTouchLayouts = mapOf(
                poe2Key to GameTouchLayouts(
                    layouts = listOf(
                        GameTouchLayout("curated_poe2_arpg_dynamic_gamepad_v2", "Old PoE2 v2", AndroidTouchSettings()),
                        GameTouchLayout("curated_$POE2_ARPG_WASD_KBM_PRESET_ID", "Old WASD", AndroidTouchSettings()),
                        userCustom,
                    ),
                    selectedId = "curated_poe2_arpg_dynamic_gamepad_v2",
                ),
            ),
        )
        val upgradedPoe2 = legacyPoe2Settings.ensuringCuratedGameTouchLayouts(poe2)
        val upgradedPoe2Profile = upgradedPoe2.gameTouchLayouts[poe2Key]!!
        assertEquals(3, upgradedPoe2Profile.layouts.size)
        assertTrue(upgradedPoe2Profile.layouts.any { it.id == "user_custom_1" })
        assertEquals("curated_$POE2_ARPG_DYNAMIC_GAMEPAD_PRESET_ID", upgradedPoe2Profile.selectedId)
        val newPoe2Layout = upgradedPoe2Profile.layouts.first { it.id == "curated_$POE2_ARPG_DYNAMIC_GAMEPAD_PRESET_ID" }
        assertEquals("Door", newPoe2Layout.controls.buttonAppearances["extra1"]?.icon)
        assertEquals("Inventory", newPoe2Layout.controls.buttonAppearances["◀"]?.icon)
        assertEquals("Puzzle", newPoe2Layout.controls.buttonAppearances["LS"]?.icon)
    }

    @Test fun legacyPollutedGlobalAndroidTouchSelfHealsOnceWithoutLosingPoe2Profile() {
        val poe2 = GameInfo(id = "poe2", title = "Path of Exile 2", launchAppId = "2694490", imageUrl = "")
        val valheim = GameInfo(id = "valheim", title = "Valheim", launchAppId = "892970", imageUrl = "")
        val poe2Key = poe2.touchLayoutKey()!!

        // Simulate a v2.7.0-v2.7.2 install whose global androidTouch was polluted by PoE 2's curated seeder.
        val polluted = AppSettings(
            touchLayoutIsolationVersion = 0,
            androidTouch = AndroidTouchSettings(
                aimMode = TouchAimMode.ArpgSkillWheel,
                joystickMode = TouchJoystickMode.Dynamic,
                mouseWithTouchController = true,
            ),
            gameTouchLayouts = mapOf(
                poe2Key to GameTouchLayouts(
                    layouts = listOf(
                        GameTouchLayout(
                            id = "curated_$POE2_ARPG_DYNAMIC_GAMEPAD_PRESET_ID",
                            name = "PoE 2",
                            controls = poe2ArpgDynamicGamepadPreset().controls,
                        ),
                    ),
                    selectedId = "curated_$POE2_ARPG_DYNAMIC_GAMEPAD_PRESET_ID",
                ),
            ),
        )

        val healed = polluted.normalizedForAndroid()
        assertEquals(TOUCH_LAYOUT_ISOLATION_VERSION, healed.touchLayoutIsolationVersion)
        // Global androidTouch (and thus Valheim) is repaired back to clean standard gamepad!
        assertEquals(TouchAimMode.LockJoystick, healed.androidTouch.aimMode)
        assertEquals(TouchJoystickMode.Fixed, healed.androidTouch.joystickMode)
        assertEquals(TouchAimMode.LockJoystick, healed.touchSettingsFor(healed.gameTouchLayouts[valheim.touchLayoutKey()]?.selected).aimMode)
        // PoE 2 retains its own ArpgSkillWheel layout completely intact!
        assertEquals(TouchAimMode.ArpgSkillWheel, healed.touchSettingsFor(healed.gameTouchLayouts[poe2Key]?.selected).aimMode)

        // Once migrated (version == 1), an explicit user choice to set global ArpgSkillWheel is preserved.
        val deliberateGlobal = healed.copy(
            androidTouch = healed.androidTouch.copy(aimMode = TouchAimMode.ArpgSkillWheel),
        ).normalizedForAndroid()
        assertEquals(TouchAimMode.ArpgSkillWheel, deliberateGlobal.androidTouch.aimMode)
    }
}

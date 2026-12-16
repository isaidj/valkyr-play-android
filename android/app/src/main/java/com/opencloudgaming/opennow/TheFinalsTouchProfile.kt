package com.opencloudgaming.opennow

internal const val THE_FINALS_2F_KBM_PRESET_ID = "the_finals_2f_ads_fire_kbm"
internal const val THE_FINALS_3F_KBM_PRESET_ID = "the_finals_3f_claw_kbm"
internal const val THE_FINALS_4F_KBM_PRESET_ID = "the_finals_4f_claw_kbm"
internal const val THE_FINALS_2F_GAMEPAD_PRESET_ID = "the_finals_2f_ads_fire_gamepad"

internal const val WOW_FOREVER_MMO_PRESET_ID = "wow_forever_mmo_camera_kbm"
internal const val WOW_FOREVER_CURSOR_PRESET_ID = "wow_forever_cursor_kbm"

internal const val WITCHER3_TOUCH_KBM_PRESET_ID = "witcher3_touch_kbm"
internal const val WITCHER3_GAMEPAD_PRESET_ID = "witcher3_touch_gamepad"

internal const val POE2_ARPG_DYNAMIC_GAMEPAD_PRESET_ID = "poe2_arpg_dynamic_gamepad_v3"
internal const val POE2_ARPG_WASD_KBM_PRESET_ID = "poe2_arpg_wasd_kbm"

// Legacy curated IDs so existing installs seamlessly upgrade to the latest layout suite.
private val LEGACY_CURATED_LAYOUT_IDS = setOf(
    "curated_the_finals_fortnite_kbm",
    "curated_the_finals_fortnite_gamepad",
    "curated_poe2_arpg_dynamic_gamepad",
    "curated_poe2_arpg_dynamic_gamepad_v2",
)

private val THE_FINALS_RED_ACCENT = ControllerThemeRgb(210, 31, 60)
private val WOW_GOLD_ACCENT = ControllerThemeRgb(240, 185, 58)
private val WITCHER_AMBER_ACCENT = ControllerThemeRgb(220, 132, 46)
private val POE2_EXILE_GOLD_ACCENT = ControllerThemeRgb(214, 156, 66)

internal data class CuratedGameTouchProfile(
    val id: String,
    val titleMatchers: List<String>,
    val primaryPreset: TouchControlPreset,
    val alternatePresets: List<TouchControlPreset> = emptyList(),
    /** Preset id -> revision for remote presets; built-ins are revision 0 and never replace layouts. */
    val revisions: Map<String, Int> = emptyMap(),
)

internal fun RemoteGameTouchProfile.toCuratedProfile(): CuratedGameTouchProfile = CuratedGameTouchProfile(
    id = id,
    titleMatchers = titleMatchers,
    primaryPreset = presets.first().preset,
    alternatePresets = presets.drop(1).map { it.preset },
    revisions = presets.associate { it.preset.id to it.revision },
)

/**
 * Built-in profiles first (a remote profile with the same id replaces one in place), then the other
 * remote profiles. Remote matchers only match whole words, so a short or mistyped matcher in the
 * JSON cannot take over unrelated games.
 */
private fun curatedProfileMatches(remoteIds: Set<String>): (CuratedGameTouchProfile, String) -> Boolean = { profile, title ->
    profile.titleMatchers.any { matcher ->
        if (profile.id in remoteIds) {
            Regex("(^|[^\\p{L}\\p{N}])${Regex.escape(matcher)}($|[^\\p{L}\\p{N}])").containsMatchIn(title)
        } else {
            title == matcher || title.startsWith("$matcher ") || title.startsWith("$matcher:") ||
                title.startsWith("$matcher -") || title.contains(matcher)
        }
    }
}

internal fun curatedGameTouchProfiles(remote: List<RemoteGameTouchProfile>): List<CuratedGameTouchProfile> {
    val remoteById = remote.associate { it.id to it.toCuratedProfile() }
    val builtins = curatedGameTouchProfiles()
    val builtinIds = builtins.map { it.id }.toSet()
    return builtins.map { remoteById[it.id] ?: it } + remoteById.values.filterNot { it.id in builtinIds }
}

private fun theFinalsHotbarButtons(startIndex: Int): List<KeyboardOverlayButton> = listOf(
    KeyboardOverlayButton("finals_slot_1", "digit_1", layoutIndex = startIndex, relativePosition = TouchOffset(0.32f, 0.92f)),
    KeyboardOverlayButton("finals_slot_2", "digit_2", layoutIndex = startIndex + 1, relativePosition = TouchOffset(0.40f, 0.92f)),
    KeyboardOverlayButton("finals_slot_3", "digit_3", layoutIndex = startIndex + 2, relativePosition = TouchOffset(0.48f, 0.92f)),
    KeyboardOverlayButton("finals_slot_4", "digit_4", layoutIndex = startIndex + 3, relativePosition = TouchOffset(0.56f, 0.92f)),
)

private fun theFinalsHotbarAppearances(): Map<String, TouchButtonAppearance> = mapOf(
    "keyboard_custom_finals_slot_1" to TouchButtonAppearance("1 · Gun", "Shoot", TouchButtonShape.Rounded, sizeScale = 0.80f, aimOnDrag = false),
    "keyboard_custom_finals_slot_2" to TouchButtonAppearance("2 · G1", "Grenade", TouchButtonShape.Rounded, sizeScale = 0.80f, aimOnDrag = false),
    "keyboard_custom_finals_slot_3" to TouchButtonAppearance("3 · G2", "Shield", TouchButtonShape.Rounded, sizeScale = 0.80f, aimOnDrag = false),
    "keyboard_custom_finals_slot_4" to TouchButtonAppearance("4 · G3", "Build", TouchButtonShape.Rounded, sizeScale = 0.80f, aimOnDrag = false),
)

private fun theFinalsUtilityButtons(startIndex: Int, scoreX: Float = 0.78f, menuX: Float = 0.93f): List<KeyboardOverlayButton> = listOf(
    KeyboardOverlayButton("finals_scoreboard", "tab", layoutIndex = startIndex, relativePosition = TouchOffset(scoreX, 0.09f)),
    KeyboardOverlayButton("finals_menu", "escape", layoutIndex = startIndex + 1, relativePosition = TouchOffset(menuX, 0.09f)),
)

private fun theFinalsUtilityAppearances(): Map<String, TouchButtonAppearance> = mapOf(
    "keyboard_custom_finals_scoreboard" to TouchButtonAppearance("Score", "Map", TouchButtonShape.Rounded, sizeScale = 0.70f, aimOnDrag = false),
    "keyboard_custom_finals_menu" to TouchButtonAppearance("Esc", "Menu", TouchButtonShape.Rounded, sizeScale = 0.70f, aimOnDrag = false),
)

/**
 * 1) THE FINALS · 2-FINGER THUMBS PRO (COD Mobile / Warzone Mobile style):
 * - Full left-half Minecraft-style dynamic WASD stick + Auto-Sprint.
 * - WIDE OPEN center-right camera-drag corridor (x = 0.45..0.78, y = 0.15..0.80 completely clear!).
 * - Giant 1-Tap ADS+Fire button (RMB+LMB + Drag-to-Aim + Gyro-on-Aim) on outer right edge.
 * - Toggle Scope, Quick Slide (Shift+Ctrl), Jump, Hipfire, Interact & Reload edge-tucked to avoid mis-taps.
 */
internal fun theFinals2FingerKbmPreset(): TouchControlPreset {
    val buttons = listOf(
        // Outer right & bottom-right edge (center-right camera zone x=0.45..0.78 y=0.15..0.80 stays 100% clear!)
        KeyboardOverlayButton("finals_ads_fire", "mouse_ads_fire", layoutIndex = 7, relativePosition = TouchOffset(0.84f, 0.68f)),
        KeyboardOverlayButton("finals_jump", "space", layoutIndex = 8, relativePosition = TouchOffset(0.95f, 0.56f)),
        KeyboardOverlayButton("finals_scope_toggle", "mouse_right", layoutIndex = 9, relativePosition = TouchOffset(0.94f, 0.41f)),
        KeyboardOverlayButton("finals_interact", "letter_f", layoutIndex = 10, relativePosition = TouchOffset(0.94f, 0.27f)),
        KeyboardOverlayButton("finals_slide", "slide_sprint", layoutIndex = 11, relativePosition = TouchOffset(0.93f, 0.87f)),
        KeyboardOverlayButton("finals_hipfire_right", "mouse_left", layoutIndex = 12, relativePosition = TouchOffset(0.82f, 0.89f)),
        KeyboardOverlayButton("finals_reload", "letter_r", layoutIndex = 13, relativePosition = TouchOffset(0.72f, 0.90f)),
        KeyboardOverlayButton("finals_melee", "letter_v", layoutIndex = 14, relativePosition = TouchOffset(0.64f, 0.91f)),
        // Top-left edge (clear of the full left-half dynamic stick)
        KeyboardOverlayButton("finals_hipfire_left", "mouse_left", layoutIndex = 15, relativePosition = TouchOffset(0.07f, 0.24f)),
        KeyboardOverlayButton("finals_spec", "letter_q", layoutIndex = 16, relativePosition = TouchOffset(0.17f, 0.24f)),
        KeyboardOverlayButton("finals_ping", "mouse_middle", layoutIndex = 17, relativePosition = TouchOffset(0.26f, 0.14f)),
    ) + theFinalsHotbarButtons(18) + theFinalsUtilityButtons(22)

    val appearances = mapOf(
        "keyboard_custom_finals_ads_fire" to TouchButtonAppearance("ADS+Fire", "Shoot", TouchButtonShape.Circle, sizeScale = 1.48f, aimOnDrag = true),
        "keyboard_custom_finals_hipfire_right" to TouchButtonAppearance("Cadera", "Shoot", TouchButtonShape.Circle, sizeScale = 0.94f, aimOnDrag = true),
        "keyboard_custom_finals_hipfire_left" to TouchButtonAppearance("Disparo", "Shoot", TouchButtonShape.Circle, sizeScale = 1.12f, aimOnDrag = false),
        "keyboard_custom_finals_scope_toggle" to TouchButtonAppearance("Mira", "Aim", TouchButtonShape.Trigger, toggle = true, sizeScale = 0.98f, aimOnDrag = true),
        "keyboard_custom_finals_jump" to TouchButtonAppearance("Saltar", "Jump", TouchButtonShape.Circle, sizeScale = 1.05f, aimOnDrag = true),
        "keyboard_custom_finals_slide" to TouchButtonAppearance("Slide", "Crouch", TouchButtonShape.Diamond, sizeScale = 1.02f, aimOnDrag = true),
        "keyboard_custom_finals_reload" to TouchButtonAppearance("Recarga", "Reload", TouchButtonShape.Circle, sizeScale = 0.86f, aimOnDrag = false),
        "keyboard_custom_finals_interact" to TouchButtonAppearance("Usar", "Interact", TouchButtonShape.Rounded, sizeScale = 0.90f, aimOnDrag = false),
        "keyboard_custom_finals_melee" to TouchButtonAppearance("Melee", "Melee", TouchButtonShape.Circle, sizeScale = 0.82f, aimOnDrag = true),
        "keyboard_custom_finals_spec" to TouchButtonAppearance("Spec", "Sprint", TouchButtonShape.Hexagon, sizeScale = 1.00f, aimOnDrag = true),
        "keyboard_custom_finals_ping" to TouchButtonAppearance("Ping", "Flag", TouchButtonShape.Circle, sizeScale = 0.78f, aimOnDrag = false),
    ) + theFinalsHotbarAppearances() + theFinalsUtilityAppearances()

    val controls = AndroidTouchSettings(
        enabled = true,
        mousePad = true,
        mouseWithTouchController = true,
        keyboardModeEnabled = true,
        keyboardButtons = buttons,
        opacity = 0.78f,
        buttonBackgroundOpacity = 0.66f,
        scale = 1f,
        buttonScale = 1.02f,
        stickScale = 1f,
        leftStickScale = 1.12f,
        joystickMode = TouchJoystickMode.Dynamic,
        wasdAutoSprint = true,
        cameraDragHoldsRightMouse = false,
        gyroscopeEnabled = false,
        gyroscopeOnlyWhileAiming = true,
        mouseButtonDragEnabled = true,
        touchControllerStyle = TouchControllerStyle.Neon,
        touchSkinTint = THE_FINALS_RED_ACCENT,
        touchButtonLabels = true,
        buttonAppearances = appearances,
    )

    return TouchControlPreset(
        id = THE_FINALS_2F_KBM_PRESET_ID,
        name = "THE FINALS · 2 Dedos (Apuntar+Disparar)",
        controls = controls,
        genre = TouchPresetGenre.Action,
        description = "2 pulgares con zona de cámara gigante, botón ADS+Fire con arrastre, Mira toggle, Slide y stick dinámico amplio",
    )
}

/**
 * 2) THE FINALS · 3-FINGER CLAW (Left Index Fires — open right-half camera!):
 */
internal fun theFinals3FingerClawPreset(): TouchControlPreset {
    val buttons = listOf(
        // Top-left index zone
        KeyboardOverlayButton("finals_3f_fire", "mouse_left", layoutIndex = 7, relativePosition = TouchOffset(0.09f, 0.17f)),
        KeyboardOverlayButton("finals_3f_ads_fire", "mouse_ads_fire", layoutIndex = 8, relativePosition = TouchOffset(0.21f, 0.17f)),
        KeyboardOverlayButton("finals_3f_ping", "mouse_middle", layoutIndex = 9, relativePosition = TouchOffset(0.31f, 0.12f)),
        // Outer right & bottom edge (wide-open center-right camera zone!)
        KeyboardOverlayButton("finals_3f_interact", "letter_f", layoutIndex = 10, relativePosition = TouchOffset(0.94f, 0.27f)),
        KeyboardOverlayButton("finals_3f_ads", "mouse_right", layoutIndex = 11, relativePosition = TouchOffset(0.93f, 0.43f)),
        KeyboardOverlayButton("finals_3f_jump", "space", layoutIndex = 12, relativePosition = TouchOffset(0.94f, 0.62f)),
        KeyboardOverlayButton("finals_3f_slide", "slide_sprint", layoutIndex = 13, relativePosition = TouchOffset(0.92f, 0.85f)),
        KeyboardOverlayButton("finals_3f_spec", "letter_q", layoutIndex = 14, relativePosition = TouchOffset(0.82f, 0.88f)),
        KeyboardOverlayButton("finals_3f_reload", "letter_r", layoutIndex = 15, relativePosition = TouchOffset(0.72f, 0.90f)),
        KeyboardOverlayButton("finals_3f_melee", "letter_v", layoutIndex = 16, relativePosition = TouchOffset(0.64f, 0.91f)),
    ) + theFinalsHotbarButtons(17) + theFinalsUtilityButtons(21, scoreX = 0.78f, menuX = 0.93f)

    val appearances = mapOf(
        "keyboard_custom_finals_3f_fire" to TouchButtonAppearance("Disparo", "Shoot", TouchButtonShape.Circle, sizeScale = 1.50f, aimOnDrag = false),
        "keyboard_custom_finals_3f_ads_fire" to TouchButtonAppearance("ADS+Fire", "Aim", TouchButtonShape.Rounded, sizeScale = 1.14f, aimOnDrag = false),
        "keyboard_custom_finals_3f_ping" to TouchButtonAppearance("Ping", "Flag", TouchButtonShape.Circle, sizeScale = 0.78f, aimOnDrag = false),
        "keyboard_custom_finals_3f_ads" to TouchButtonAppearance("Mira", "Aim", TouchButtonShape.Trigger, toggle = true, sizeScale = 1.12f, aimOnDrag = true),
        "keyboard_custom_finals_3f_jump" to TouchButtonAppearance("Saltar", "Jump", TouchButtonShape.Circle, sizeScale = 1.08f, aimOnDrag = true),
        "keyboard_custom_finals_3f_slide" to TouchButtonAppearance("Slide", "Crouch", TouchButtonShape.Diamond, sizeScale = 1.05f, aimOnDrag = true),
        "keyboard_custom_finals_3f_spec" to TouchButtonAppearance("Spec", "Sprint", TouchButtonShape.Hexagon, sizeScale = 0.98f, aimOnDrag = true),
        "keyboard_custom_finals_3f_reload" to TouchButtonAppearance("Recarga", "Reload", TouchButtonShape.Circle, sizeScale = 0.88f, aimOnDrag = false),
        "keyboard_custom_finals_3f_interact" to TouchButtonAppearance("Usar", "Interact", TouchButtonShape.Rounded, sizeScale = 0.90f, aimOnDrag = false),
        "keyboard_custom_finals_3f_melee" to TouchButtonAppearance("Melee", "Melee", TouchButtonShape.Circle, sizeScale = 0.82f, aimOnDrag = true),
    ) + theFinalsHotbarAppearances() + theFinalsUtilityAppearances()

    val controls = AndroidTouchSettings(
        enabled = true,
        mousePad = true,
        mouseWithTouchController = true,
        keyboardModeEnabled = true,
        keyboardButtons = buttons,
        opacity = 0.76f,
        buttonBackgroundOpacity = 0.64f,
        scale = 1f,
        buttonScale = 1.02f,
        stickScale = 1f,
        leftStickScale = 1.10f,
        joystickMode = TouchJoystickMode.Dynamic,
        wasdAutoSprint = true,
        cameraDragHoldsRightMouse = false,
        gyroscopeEnabled = false,
        gyroscopeOnlyWhileAiming = true,
        mouseButtonDragEnabled = true,
        touchControllerStyle = TouchControllerStyle.Neon,
        touchSkinTint = THE_FINALS_RED_ACCENT,
        touchButtonLabels = true,
        buttonAppearances = appearances,
    )

    return TouchControlPreset(
        id = THE_FINALS_3F_KBM_PRESET_ID,
        name = "THE FINALS · 3 Dedos Claw (Índice Izq)",
        controls = controls,
        genre = TouchPresetGenre.Action,
        description = "Índice izq dispara (Cadera o ADS+Fire); pulgar der tiene toda la zona central-derecha libre para cámara",
    )
}

/**
 * 3) THE FINALS · 4-FINGER CLAW PRO (CODM / PUBG / Fortnite competitive meta):
 */
internal fun theFinals4FingerClawPreset(): TouchControlPreset {
    val buttons = listOf(
        // Top-left index cluster
        KeyboardOverlayButton("finals_4f_fire", "mouse_left", layoutIndex = 7, relativePosition = TouchOffset(0.09f, 0.17f)),
        KeyboardOverlayButton("finals_4f_spec", "letter_q", layoutIndex = 8, relativePosition = TouchOffset(0.21f, 0.18f)),
        KeyboardOverlayButton("finals_4f_ping", "mouse_middle", layoutIndex = 9, relativePosition = TouchOffset(0.31f, 0.12f)),
        // Top-right index cluster
        KeyboardOverlayButton("finals_4f_ads", "mouse_right", layoutIndex = 10, relativePosition = TouchOffset(0.91f, 0.17f)),
        KeyboardOverlayButton("finals_4f_jump", "space", layoutIndex = 11, relativePosition = TouchOffset(0.80f, 0.18f)),
        KeyboardOverlayButton("finals_4f_slide", "slide_sprint", layoutIndex = 12, relativePosition = TouchOffset(0.93f, 0.36f)),
        // Bottom-right edge only (huge clear camera zone!)
        KeyboardOverlayButton("finals_4f_interact", "letter_f", layoutIndex = 13, relativePosition = TouchOffset(0.93f, 0.68f)),
        KeyboardOverlayButton("finals_4f_reload", "letter_r", layoutIndex = 14, relativePosition = TouchOffset(0.75f, 0.90f)),
        KeyboardOverlayButton("finals_4f_melee", "letter_v", layoutIndex = 15, relativePosition = TouchOffset(0.90f, 0.88f)),
    ) + theFinalsHotbarButtons(16) + theFinalsUtilityButtons(20, scoreX = 0.45f, menuX = 0.56f)

    val appearances = mapOf(
        "keyboard_custom_finals_4f_fire" to TouchButtonAppearance("Disparo", "Shoot", TouchButtonShape.Circle, sizeScale = 1.50f, aimOnDrag = false),
        "keyboard_custom_finals_4f_spec" to TouchButtonAppearance("Spec", "Sprint", TouchButtonShape.Hexagon, sizeScale = 1.08f, aimOnDrag = false),
        "keyboard_custom_finals_4f_ping" to TouchButtonAppearance("Ping", "Flag", TouchButtonShape.Circle, sizeScale = 0.78f, aimOnDrag = false),
        "keyboard_custom_finals_4f_ads" to TouchButtonAppearance("Mira", "Aim", TouchButtonShape.Trigger, toggle = false, sizeScale = 1.40f, aimOnDrag = false),
        "keyboard_custom_finals_4f_jump" to TouchButtonAppearance("Saltar", "Jump", TouchButtonShape.Circle, sizeScale = 1.12f, aimOnDrag = false),
        "keyboard_custom_finals_4f_slide" to TouchButtonAppearance("Slide", "Crouch", TouchButtonShape.Diamond, sizeScale = 1.08f, aimOnDrag = false),
        "keyboard_custom_finals_4f_interact" to TouchButtonAppearance("Usar", "Interact", TouchButtonShape.Rounded, sizeScale = 0.94f, aimOnDrag = false),
        "keyboard_custom_finals_4f_reload" to TouchButtonAppearance("Recarga", "Reload", TouchButtonShape.Circle, sizeScale = 0.92f, aimOnDrag = false),
        "keyboard_custom_finals_4f_melee" to TouchButtonAppearance("Melee", "Melee", TouchButtonShape.Circle, sizeScale = 0.90f, aimOnDrag = true),
    ) + theFinalsHotbarAppearances() + theFinalsUtilityAppearances()

    val controls = AndroidTouchSettings(
        enabled = true,
        mousePad = true,
        mouseWithTouchController = true,
        keyboardModeEnabled = true,
        keyboardButtons = buttons,
        opacity = 0.74f,
        buttonBackgroundOpacity = 0.62f,
        scale = 1f,
        buttonScale = 1.02f,
        stickScale = 1f,
        leftStickScale = 1.08f,
        joystickMode = TouchJoystickMode.Dynamic,
        wasdAutoSprint = true,
        cameraDragHoldsRightMouse = false,
        gyroscopeEnabled = false,
        gyroscopeOnlyWhileAiming = true,
        mouseButtonDragEnabled = true,
        touchControllerStyle = TouchControllerStyle.Neon,
        touchSkinTint = THE_FINALS_RED_ACCENT,
        touchButtonLabels = true,
        buttonAppearances = appearances,
    )

    return TouchControlPreset(
        id = THE_FINALS_4F_KBM_PRESET_ID,
        name = "THE FINALS · 4 Dedos Claw Pro",
        controls = controls,
        genre = TouchPresetGenre.Action,
        description = "Meta 4 dedos: índice izq dispara/Spec, índice der apunta/salta/slide, pulgar der cámara 100% despejada",
    )
}

/**
 * 4) THE FINALS · 2-FINGER GAMEPAD + AIM ASSIST (LT+RT combo):
 */
internal fun theFinals2FingerGamepadPreset(): TouchControlPreset {
    val base = AndroidTouchSettings(
        enabled = true,
        mousePad = false,
        mouseWithTouchController = false,
        keyboardModeEnabled = false,
        opacity = 0.78f,
        buttonBackgroundOpacity = 0.68f,
        joystickMode = TouchJoystickMode.Dynamic,
        aimMode = TouchAimMode.DragToRightStick,
        aimZoneScale = 1.45f,
        aimZoneSensitivity = 1.40f,
        gyroscopeEnabled = false,
        gyroscopeOnlyWhileAiming = true,
        mouseButtonDragEnabled = true,
        touchControllerStyle = TouchControllerStyle.Neon,
        touchSkinTint = THE_FINALS_RED_ACCENT,
        extraButtonActions = listOf(
            TouchExtraButtonAction.RightTrigger,
            TouchExtraButtonAction.RightTrigger,
            TouchExtraButtonAction.LeftTrigger,
            TouchExtraButtonAction.A,
            TouchExtraButtonAction.B,
            TouchExtraButtonAction.X,
            TouchExtraButtonAction.LeftBumper,
            TouchExtraButtonAction.RightStickClick,
        ),
        buttonAppearances = mapOf(
            "RT" to TouchButtonAppearance("Cadera", "Shoot", TouchButtonShape.Trigger, sizeScale = 1.20f, aimOnDrag = true),
            "LT" to TouchButtonAppearance("Mira", "Aim", TouchButtonShape.Trigger, toggle = true, sizeScale = 1.15f, aimOnDrag = true),
            "LB" to TouchButtonAppearance("Spec", "Sprint", TouchButtonShape.Hexagon),
            "RB" to TouchButtonAppearance("Ping", "Flag"),
            "A" to TouchButtonAppearance("Saltar", "Jump", TouchButtonShape.Circle, aimOnDrag = true),
            "B" to TouchButtonAppearance("Slide", "Crouch", TouchButtonShape.Diamond, aimOnDrag = true),
            "X" to TouchButtonAppearance("Usar/R", "Reload", TouchButtonShape.Circle),
            "Y" to TouchButtonAppearance("Arma", "Inventory", TouchButtonShape.Circle),
            "extra1" to TouchButtonAppearance("ADS+Fire", "Shoot", TouchButtonShape.Circle, sizeScale = 1.50f, aimOnDrag = true),
            "extra2" to TouchButtonAppearance("Cadera", "Shoot", TouchButtonShape.Circle, sizeScale = 1.00f, aimOnDrag = true),
            "extra3" to TouchButtonAppearance("Mira", "Aim", TouchButtonShape.Trigger, toggle = true, sizeScale = 1.05f, aimOnDrag = true),
            "extra4" to TouchButtonAppearance("Saltar", "Jump", TouchButtonShape.Circle, aimOnDrag = true),
            "extra5" to TouchButtonAppearance("Slide", "Crouch", TouchButtonShape.Diamond, aimOnDrag = true),
            "extra6" to TouchButtonAppearance("Recarga", "Reload", TouchButtonShape.Circle),
            "extra7" to TouchButtonAppearance("Spec", "Sprint", TouchButtonShape.Hexagon, aimOnDrag = true),
            "extra8" to TouchButtonAppearance("Melee", "Melee", TouchButtonShape.Circle, aimOnDrag = true),
        ),
    ).withExtraButtonCombo(
        0,
        listOf(TouchExtraButtonAction.LeftTrigger, TouchExtraButtonAction.RightTrigger),
    )

    return TouchControlPreset(
        id = THE_FINALS_2F_GAMEPAD_PRESET_ID,
        name = "THE FINALS · 2 Dedos Gamepad (Aim Assist)",
        controls = base,
        genre = TouchPresetGenre.Action,
        description = "Mando Xbox puro con Aim Assist real: Arrastre → Stick Der., botón ADS+Fire (LT+RT) y stick dinámico izq.",
    )
}

/**
 * 5) WORLD OF WARCRAFT: FOREVER · TOUCH MMO (Drag-to-Rotate Camera + Full Left Dynamic Stick!):
 * - Full left-half Minecraft-style dynamic WASD stick.
 * - Dragging anywhere on empty right half automatically holds Right-Click (RMB) to orbit camera
 *   smoothly like a native mobile MMO, while tapping sends Left-Click.
 * - Outer-right main combat arc (1-4, Jump, Interact F) + bottom-center skill bar (5-9) + top-left
 *   Tab-Target, Auto-Run (NumLock), and top-right Map/Bags/Quests/Esc.
 */
internal fun wowForeverMmoPreset(rmbCameraDrag: Boolean = true): TouchControlPreset {
    val buttons = listOf(
        // Top-left utility (clear of the full left-half dynamic stick)
        KeyboardOverlayButton("wow_target", "tab", layoutIndex = 7, relativePosition = TouchOffset(0.08f, 0.18f)),
        KeyboardOverlayButton("wow_autorun", "num_lock", layoutIndex = 8, relativePosition = TouchOffset(0.18f, 0.18f)),
        KeyboardOverlayButton("wow_rclick", "mouse_right", layoutIndex = 9, relativePosition = TouchOffset(0.08f, 0.33f)),
        // Outer right combat arc (keeps center-right camera area x=0.45..0.78 y=0.16..0.78 wide open!)
        KeyboardOverlayButton("wow_s1", "digit_1", layoutIndex = 10, relativePosition = TouchOffset(0.85f, 0.68f)),
        KeyboardOverlayButton("wow_s2", "digit_2", layoutIndex = 11, relativePosition = TouchOffset(0.95f, 0.56f)),
        KeyboardOverlayButton("wow_s3", "digit_3", layoutIndex = 12, relativePosition = TouchOffset(0.94f, 0.41f)),
        KeyboardOverlayButton("wow_s4", "digit_4", layoutIndex = 13, relativePosition = TouchOffset(0.94f, 0.27f)),
        KeyboardOverlayButton("wow_jump", "space", layoutIndex = 14, relativePosition = TouchOffset(0.93f, 0.86f)),
        KeyboardOverlayButton("wow_interact", "letter_f", layoutIndex = 15, relativePosition = TouchOffset(0.83f, 0.88f)),
        // Bottom-center secondary skill bar (5-9)
        KeyboardOverlayButton("wow_s5", "digit_5", layoutIndex = 16, relativePosition = TouchOffset(0.32f, 0.92f)),
        KeyboardOverlayButton("wow_s6", "digit_6", layoutIndex = 17, relativePosition = TouchOffset(0.41f, 0.92f)),
        KeyboardOverlayButton("wow_s7", "digit_7", layoutIndex = 18, relativePosition = TouchOffset(0.50f, 0.92f)),
        KeyboardOverlayButton("wow_s8", "digit_8", layoutIndex = 19, relativePosition = TouchOffset(0.59f, 0.92f)),
        KeyboardOverlayButton("wow_s9", "digit_9", layoutIndex = 20, relativePosition = TouchOffset(0.68f, 0.92f)),
        // Top-right MMO menus
        KeyboardOverlayButton("wow_map", "letter_m", layoutIndex = 21, relativePosition = TouchOffset(0.66f, 0.09f)),
        KeyboardOverlayButton("wow_bags", "letter_b", layoutIndex = 22, relativePosition = TouchOffset(0.75f, 0.09f)),
        KeyboardOverlayButton("wow_quests", "letter_l", layoutIndex = 23, relativePosition = TouchOffset(0.84f, 0.09f)),
        KeyboardOverlayButton("wow_menu", "escape", layoutIndex = 24, relativePosition = TouchOffset(0.93f, 0.09f)),
    )

    val appearances = mapOf(
        "keyboard_custom_wow_target" to TouchButtonAppearance("Target", "Aim", TouchButtonShape.Rounded, sizeScale = 1.00f, aimOnDrag = false),
        "keyboard_custom_wow_autorun" to TouchButtonAppearance("AutoRun", "Run", TouchButtonShape.Circle, sizeScale = 0.88f, aimOnDrag = false),
        "keyboard_custom_wow_rclick" to TouchButtonAppearance(if (rmbCameraDrag) "Botín" else "Cámara", "Interact", TouchButtonShape.Circle, sizeScale = 0.95f, aimOnDrag = true),
        "keyboard_custom_wow_s1" to TouchButtonAppearance("1", "Melee", TouchButtonShape.Circle, sizeScale = 1.32f, aimOnDrag = false),
        "keyboard_custom_wow_s2" to TouchButtonAppearance("2", "Sprint", TouchButtonShape.Circle, sizeScale = 1.08f, aimOnDrag = false),
        "keyboard_custom_wow_s3" to TouchButtonAppearance("3", "Grenade", TouchButtonShape.Circle, sizeScale = 1.02f, aimOnDrag = false),
        "keyboard_custom_wow_s4" to TouchButtonAppearance("4", "Heal", TouchButtonShape.Circle, sizeScale = 0.98f, aimOnDrag = false),
        "keyboard_custom_wow_jump" to TouchButtonAppearance("Saltar", "Jump", TouchButtonShape.Circle, sizeScale = 1.04f, aimOnDrag = false),
        "keyboard_custom_wow_interact" to TouchButtonAppearance("Usar", "Interact", TouchButtonShape.Rounded, sizeScale = 0.94f, aimOnDrag = false),
        "keyboard_custom_wow_s5" to TouchButtonAppearance("5", "Shield", TouchButtonShape.Rounded, sizeScale = 0.84f, aimOnDrag = false),
        "keyboard_custom_wow_s6" to TouchButtonAppearance("6", "Star", TouchButtonShape.Rounded, sizeScale = 0.84f, aimOnDrag = false),
        "keyboard_custom_wow_s7" to TouchButtonAppearance("7", "Sprint", TouchButtonShape.Rounded, sizeScale = 0.84f, aimOnDrag = false),
        "keyboard_custom_wow_s8" to TouchButtonAppearance("8", "Heal", TouchButtonShape.Rounded, sizeScale = 0.84f, aimOnDrag = false),
        "keyboard_custom_wow_s9" to TouchButtonAppearance("9", "Build", TouchButtonShape.Rounded, sizeScale = 0.84f, aimOnDrag = false),
        "keyboard_custom_wow_map" to TouchButtonAppearance("Mapa", "Map", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_wow_bags" to TouchButtonAppearance("Bolsas", "Inventory", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_wow_quests" to TouchButtonAppearance("Quests", "Flag", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_wow_menu" to TouchButtonAppearance("Esc", "Menu", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
    )

    val controls = AndroidTouchSettings(
        enabled = true,
        mousePad = true,
        mouseWithTouchController = true,
        keyboardModeEnabled = true,
        keyboardButtons = buttons,
        opacity = 0.78f,
        buttonBackgroundOpacity = 0.66f,
        scale = 1f,
        buttonScale = 1.00f,
        stickScale = 1f,
        leftStickScale = 1.12f,
        joystickMode = TouchJoystickMode.Dynamic,
        wasdAutoSprint = false,
        cameraDragHoldsRightMouse = rmbCameraDrag,
        gyroscopeEnabled = false,
        gyroscopeOnlyWhileAiming = false,
        mouseButtonDragEnabled = true,
        touchControllerStyle = TouchControllerStyle.Frost,
        touchSkinTint = WOW_GOLD_ACCENT,
        touchButtonLabels = true,
        buttonAppearances = appearances,
    )

    return if (rmbCameraDrag) {
        TouchControlPreset(
            id = WOW_FOREVER_MMO_PRESET_ID,
            name = "WoW Forever · Touch MMO (Cámara Drag)",
            controls = controls,
            genre = TouchPresetGenre.Action,
            description = "Arrastra la mitad derecha para rotar la cámara (RMB automático), stick dinámico en mitad izquierda, Target Tab y barra 1-9",
        )
    } else {
        TouchControlPreset(
            id = WOW_FOREVER_CURSOR_PRESET_ID,
            name = "WoW Forever · Cursor Libre (Menús/Bolsas)",
            controls = controls,
            genre = TouchPresetGenre.Action,
            description = "Mismo layout MMO pero arrastrar mueve el cursor libremente para misiones, subasta, talentos e inventario",
        )
    }
}

/**
 * 6) THE WITCHER 3: WILD HUNT · TOUCH ARPG (Drag Camera + Full Left Dynamic Stick + Auto-Sprint!):
 * - Full left-half Minecraft-style dynamic WASD stick with Auto-Sprint (also gallops Roach!).
 * - Huge open center-right camera-drag corridor.
 * - Outer-right combat arc: Fast Attack (LMB), 1-Tap Strong Attack (Shift+LMB), Sign (Q),
 *   Dodge (Alt), Roll/Jump (Space), Parry/Witcher Senses (RMB), Interact/Loot (E).
 * - Bottom-center bar: Steel (1), Silver (2), Potion (R), Food (F), Sign/Item Wheel (Tab).
 */
internal fun witcher3TouchKbmPreset(): TouchControlPreset {
    val buttons = listOf(
        // Top-left utility (clear of full left-half dynamic stick)
        KeyboardOverlayButton("w3_roach", "letter_x", layoutIndex = 7, relativePosition = TouchOffset(0.08f, 0.18f)),
        KeyboardOverlayButton("w3_crossbow", "mouse_middle", layoutIndex = 8, relativePosition = TouchOffset(0.18f, 0.18f)),
        KeyboardOverlayButton("w3_senses_toggle", "mouse_right", layoutIndex = 9, relativePosition = TouchOffset(0.08f, 0.33f)),
        // Outer right & bottom-right combat arc (center-right camera zone x=0.45..0.78 y=0.15..0.80 stays 100% clear!)
        KeyboardOverlayButton("w3_fast", "mouse_left", layoutIndex = 10, relativePosition = TouchOffset(0.85f, 0.67f)),
        KeyboardOverlayButton("w3_strong", "witcher_strong_attack", layoutIndex = 11, relativePosition = TouchOffset(0.95f, 0.54f)),
        KeyboardOverlayButton("w3_sign", "letter_q", layoutIndex = 12, relativePosition = TouchOffset(0.94f, 0.39f)),
        KeyboardOverlayButton("w3_interact", "letter_e", layoutIndex = 13, relativePosition = TouchOffset(0.94f, 0.25f)),
        KeyboardOverlayButton("w3_dodge", "alt_left", layoutIndex = 14, relativePosition = TouchOffset(0.93f, 0.86f)),
        KeyboardOverlayButton("w3_roll", "space", layoutIndex = 15, relativePosition = TouchOffset(0.82f, 0.88f)),
        KeyboardOverlayButton("w3_parry", "mouse_right", layoutIndex = 16, relativePosition = TouchOffset(0.72f, 0.90f)),
        // Bottom-center swords, potions & radial wheel
        KeyboardOverlayButton("w3_steel", "digit_1", layoutIndex = 17, relativePosition = TouchOffset(0.30f, 0.92f)),
        KeyboardOverlayButton("w3_silver", "digit_2", layoutIndex = 18, relativePosition = TouchOffset(0.38f, 0.92f)),
        KeyboardOverlayButton("w3_potion", "letter_r", layoutIndex = 19, relativePosition = TouchOffset(0.46f, 0.92f)),
        KeyboardOverlayButton("w3_food", "letter_f", layoutIndex = 20, relativePosition = TouchOffset(0.54f, 0.92f)),
        KeyboardOverlayButton("w3_wheel", "tab", layoutIndex = 21, relativePosition = TouchOffset(0.62f, 0.92f)),
        // Top-right menus
        KeyboardOverlayButton("w3_map", "letter_m", layoutIndex = 22, relativePosition = TouchOffset(0.73f, 0.09f)),
        KeyboardOverlayButton("w3_inv", "letter_i", layoutIndex = 23, relativePosition = TouchOffset(0.83f, 0.09f)),
        KeyboardOverlayButton("w3_menu", "escape", layoutIndex = 24, relativePosition = TouchOffset(0.93f, 0.09f)),
    )

    val appearances = mapOf(
        "keyboard_custom_w3_roach" to TouchButtonAppearance("Sardinilla", "Vehicle", TouchButtonShape.Circle, sizeScale = 0.90f, aimOnDrag = false),
        "keyboard_custom_w3_crossbow" to TouchButtonAppearance("Ballesta", "Aim", TouchButtonShape.Circle, sizeScale = 0.88f, aimOnDrag = true),
        "keyboard_custom_w3_senses_toggle" to TouchButtonAppearance("Sentidos", "Flashlight", TouchButtonShape.Rounded, toggle = true, sizeScale = 0.95f, aimOnDrag = true),
        "keyboard_custom_w3_fast" to TouchButtonAppearance("Ataque", "Knife", TouchButtonShape.Circle, sizeScale = 1.46f, aimOnDrag = true),
        "keyboard_custom_w3_strong" to TouchButtonAppearance("Fuerte", "Melee", TouchButtonShape.Hexagon, sizeScale = 1.08f, aimOnDrag = true),
        "keyboard_custom_w3_sign" to TouchButtonAppearance("Señal", "Grenade", TouchButtonShape.Circle, sizeScale = 1.04f, aimOnDrag = true),
        "keyboard_custom_w3_interact" to TouchButtonAppearance("Usar", "Interact", TouchButtonShape.Rounded, sizeScale = 0.92f, aimOnDrag = false),
        "keyboard_custom_w3_dodge" to TouchButtonAppearance("Esquivar", "Dodge", TouchButtonShape.Diamond, sizeScale = 1.06f, aimOnDrag = true),
        "keyboard_custom_w3_roll" to TouchButtonAppearance("Rodar", "Jump", TouchButtonShape.Circle, sizeScale = 1.00f, aimOnDrag = true),
        "keyboard_custom_w3_parry" to TouchButtonAppearance("Parry", "Shield", TouchButtonShape.Trigger, sizeScale = 0.92f, aimOnDrag = true),
        "keyboard_custom_w3_steel" to TouchButtonAppearance("Acero", "Knife", TouchButtonShape.Rounded, sizeScale = 0.78f, aimOnDrag = false),
        "keyboard_custom_w3_silver" to TouchButtonAppearance("Plata", "Star", TouchButtonShape.Rounded, sizeScale = 0.78f, aimOnDrag = false),
        "keyboard_custom_w3_potion" to TouchButtonAppearance("Poción", "Heal", TouchButtonShape.Rounded, sizeScale = 0.78f, aimOnDrag = false),
        "keyboard_custom_w3_food" to TouchButtonAppearance("Comida", "Heal", TouchButtonShape.Rounded, sizeScale = 0.78f, aimOnDrag = false),
        "keyboard_custom_w3_wheel" to TouchButtonAppearance("Rueda", "Build", TouchButtonShape.Rounded, sizeScale = 0.82f, aimOnDrag = false),
        "keyboard_custom_w3_map" to TouchButtonAppearance("Mapa", "Map", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_w3_inv" to TouchButtonAppearance("Inv", "Inventory", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_w3_menu" to TouchButtonAppearance("Esc", "Menu", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
    )

    val controls = AndroidTouchSettings(
        enabled = true,
        mousePad = true,
        mouseWithTouchController = true,
        keyboardModeEnabled = true,
        keyboardButtons = buttons,
        opacity = 0.78f,
        buttonBackgroundOpacity = 0.66f,
        scale = 1f,
        buttonScale = 1.02f,
        stickScale = 1f,
        leftStickScale = 1.12f,
        joystickMode = TouchJoystickMode.Dynamic,
        wasdAutoSprint = true,
        cameraDragHoldsRightMouse = false,
        gyroscopeEnabled = false,
        gyroscopeOnlyWhileAiming = false,
        mouseButtonDragEnabled = true,
        touchControllerStyle = TouchControllerStyle.Frost,
        touchSkinTint = WITCHER_AMBER_ACCENT,
        touchButtonLabels = true,
        buttonAppearances = appearances,
    )

    return TouchControlPreset(
        id = WITCHER3_TOUCH_KBM_PRESET_ID,
        name = "The Witcher 3 · Touch (Cámara Drag)",
        controls = controls,
        genre = TouchPresetGenre.Action,
        description = "Stick dinámico amplio + Auto-Sprint, cámara arrastrando libre, Ataque/Fuerte (Shift+LMB), Señal, Esquivar, Sentidos toggle y Sardinilla",
    )
}

internal fun witcher3GamepadPreset(): TouchControlPreset {
    val controls = AndroidTouchSettings(
        enabled = true,
        mousePad = false,
        mouseWithTouchController = false,
        keyboardModeEnabled = false,
        opacity = 0.78f,
        buttonBackgroundOpacity = 0.68f,
        joystickMode = TouchJoystickMode.Dynamic,
        aimMode = TouchAimMode.DragToRightStick,
        aimZoneScale = 1.45f,
        aimZoneSensitivity = 1.25f,
        touchControllerStyle = TouchControllerStyle.Frost,
        touchSkinTint = WITCHER_AMBER_ACCENT,
        extraButtonActions = listOf(
            TouchExtraButtonAction.X,
            TouchExtraButtonAction.Y,
            TouchExtraButtonAction.B,
            TouchExtraButtonAction.A,
            TouchExtraButtonAction.RightTrigger,
            TouchExtraButtonAction.LeftTrigger,
            TouchExtraButtonAction.LeftBumper,
            TouchExtraButtonAction.RightBumper,
        ),
        buttonAppearances = mapOf(
            "X" to TouchButtonAppearance("Ataque", "Knife"),
            "Y" to TouchButtonAppearance("Fuerte", "Melee"),
            "B" to TouchButtonAppearance("Esquivar", "Dodge"),
            "A" to TouchButtonAppearance("Rodar", "Jump"),
            "RT" to TouchButtonAppearance("Señal", "Grenade", TouchButtonShape.Trigger),
            "LT" to TouchButtonAppearance("Sentidos", "Flashlight", TouchButtonShape.Trigger, toggle = true),
            "LB" to TouchButtonAppearance("Rueda", "Build"),
            "RB" to TouchButtonAppearance("Ballesta", "Aim"),
            "extra1" to TouchButtonAppearance("Ataque", "Knife", TouchButtonShape.Circle, sizeScale = 1.30f),
            "extra2" to TouchButtonAppearance("Fuerte", "Melee", TouchButtonShape.Hexagon),
            "extra3" to TouchButtonAppearance("Esquivar", "Dodge", TouchButtonShape.Diamond),
            "extra4" to TouchButtonAppearance("Rodar", "Jump", TouchButtonShape.Circle),
            "extra5" to TouchButtonAppearance("Señal", "Grenade", TouchButtonShape.Circle),
            "extra6" to TouchButtonAppearance("Sentidos", "Flashlight", TouchButtonShape.Trigger, toggle = true),
            "extra7" to TouchButtonAppearance("Rueda", "Build", TouchButtonShape.Rounded),
            "extra8" to TouchButtonAppearance("Ballesta", "Aim", TouchButtonShape.Circle),
        ),
    )
    return TouchControlPreset(
        id = WITCHER3_GAMEPAD_PRESET_ID,
        name = "The Witcher 3 · Gamepad (Arrastre Stick)",
        controls = controls,
        genre = TouchPresetGenre.Action,
        description = "Mando Xbox nativo para The Witcher 3 con cámara Arrastre → Stick Der., stick dinámico izq. y Sentidos toggle",
    )
}

/**
 * PATH OF EXILE 2 · ARPG DINÁMICO (Diablo Immortal / Torchlight Infinite Native Feel):
 * - Uses PoE 2 1.0's native Controller Mode (360° analog movement + built-in Smart Auto-Targeting).
 * - Dedicated ARPG Skill Wheel HUD (`TouchAimMode.ArpgSkillWheel`):
 *   • Full left-half dynamic movement stick (44% x 82%) for effortless kiting.
 *   • Bottom-right curved skill fan: giant Primary Attack (`RB`), Skills `X` / `Y` / `RT` / `A` / `LB`.
 *   • Tap any skill = instant cast with PoE 2's Smart Auto-Target.
 *   • Hold + drag 360° on ANY skill button = continuous manual Right-Stick aim with glowing aim-ring!
 *   • Dedicated Dodge Roll / Hold-to-Sprint (`B`), toggleable `BAR 2 (LT)` with live gold Bar-2 badges,
 *     color-coded crimson Life Flask (`D-Pad Left`) & sapphire Mana Flask (`D-Pad Right`),
 *     compact top utility strip (Map, Wheel, Portal, Target Lock, Pause/Inv), and open center touch-mouse
 *     for PoE 2 1.0's hybrid inventory / stash / passive skill tree UI!
 */
internal fun poe2ArpgDynamicGamepadPreset(): TouchControlPreset {
    val controls = AndroidTouchSettings(
        enabled = true,
        mousePad = true,
        mouseWithTouchController = true,
        keyboardModeEnabled = false,
        opacity = 0.80f,
        buttonBackgroundOpacity = 0.70f,
        scale = 1f,
        buttonScale = 1.02f,
        stickScale = 1f,
        leftStickScale = 1.12f,
        joystickMode = TouchJoystickMode.Dynamic,
        aimMode = TouchAimMode.ArpgSkillWheel,
        touchControllerStyle = TouchControllerStyle.Neon,
        touchSkinTint = POE2_EXILE_GOLD_ACCENT,
        touchButtonLabels = true,
        touchButtonBadgeMode = TouchButtonBadgeMode.IconAndGamepad,
        extraButtonActions = listOf(
            TouchExtraButtonAction.DpadUp,
            TouchExtraButtonAction.DpadDown,
            TouchExtraButtonAction.DpadLeft,
            TouchExtraButtonAction.DpadRight,
            TouchExtraButtonAction.None,
            TouchExtraButtonAction.None,
            TouchExtraButtonAction.None,
            TouchExtraButtonAction.None,
        ),
        buttonAppearances = mapOf(
            "RB" to TouchButtonAppearance("Ataque", "Knife", TouchButtonShape.Circle, sizeScale = 1.0f, aimOnDrag = true),
            "X" to TouchButtonAppearance("Hab 1", "Grenade", TouchButtonShape.Circle, sizeScale = 1.0f, aimOnDrag = true),
            "Y" to TouchButtonAppearance("Hab 2", "Sprint", TouchButtonShape.Circle, sizeScale = 1.0f, aimOnDrag = true),
            "RT" to TouchButtonAppearance("Hab 3", "Star", TouchButtonShape.Hexagon, sizeScale = 1.0f, aimOnDrag = true),
            "A" to TouchButtonAppearance("Usar/H4", "Interact", TouchButtonShape.Circle, sizeScale = 1.0f, aimOnDrag = true),
            "LB" to TouchButtonAppearance("Hab 5", "Shield", TouchButtonShape.Circle, sizeScale = 1.0f, aimOnDrag = true),
            "B" to TouchButtonAppearance("Esquivar", "Dodge", TouchButtonShape.Diamond, sizeScale = 1.0f, aimOnDrag = false),
            "LT" to TouchButtonAppearance("SET 2", "Reload", TouchButtonShape.Rounded, toggle = true, sizeScale = 1.0f, aimOnDrag = false),
            "◀" to TouchButtonAppearance("Inv/Rueda", "Inventory", TouchButtonShape.Rounded),
            "▶" to TouchButtonAppearance("Menú", "Menu", TouchButtonShape.Rounded),
            "LS" to TouchButtonAppearance("Comparar", "Puzzle", TouchButtonShape.Rounded),
            "RS" to TouchButtonAppearance("Fijar", "Aim", TouchButtonShape.Rounded),
            "extra1" to TouchButtonAppearance("Portal", "Door", TouchButtonShape.Rounded),
            "extra2" to TouchButtonAppearance("Rueda", "Build", TouchButtonShape.Rounded),
            "extra3" to TouchButtonAppearance("Vida", "Heal", TouchButtonShape.Circle),
            "extra4" to TouchButtonAppearance("Maná", "Flashlight", TouchButtonShape.Circle),
        ),
    )
    return TouchControlPreset(
        id = POE2_ARPG_DYNAMIC_GAMEPAD_PRESET_ID,
        name = "PoE 2 · ARPG Dinámico (Rueda + Auto-Aim)",
        controls = controls,
        genre = TouchPresetGenre.Action,
        description = "HUD estilo Diablo Immortal con insignias Xbox a color, barra superior izquierda sin tapar minimapa, VIEW (toque Inventario / mantener Rueda), abanico 360°, SET 2 (LT), frascos elevados y Modo Menú INV/UI",
    )
}

/**
 * PATH OF EXILE 2 · WASD + TECLADO ARPG (PC WASD Players):
 * - Full left-half dynamic WASD stick (autoSprint off since Space-hold is Sprint in PoE 2).
 * - Curved bottom-right skill fan (`LMB`, `RMB`, `Q`, `E`, `R`, `T`) with drag-to-aim cursor support.
 * - Big `Space` (Dodge Roll / Hold to Sprint), dedicated `1` (Life Flask) & `2` (Mana Flask),
 *   `X` (Weapon Swap), and top utility strip (`Tab` Map, `I` Inventory, `G` Gems, `P` Passives, `Esc` Pause).
 * - Leaves center-right gameplay area (`x=0.45..0.77, y=0.20..0.78`) completely clear!
 */
internal fun poe2ArpgWasdKbmPreset(): TouchControlPreset {
    val buttons = listOf(
        // Bottom-right ARPG skill fan + Dodge (center corridor x=0.45..0.77 y=0.20..0.78 stays 100% open!)
        KeyboardOverlayButton("poe2_lmb", "mouse_left", layoutIndex = 7, relativePosition = TouchOffset(0.92f, 0.84f)),
        KeyboardOverlayButton("poe2_rmb", "mouse_right", layoutIndex = 8, relativePosition = TouchOffset(0.81f, 0.85f)),
        KeyboardOverlayButton("poe2_skill_q", "letter_q", layoutIndex = 9, relativePosition = TouchOffset(0.82f, 0.67f)),
        KeyboardOverlayButton("poe2_skill_e", "letter_e", layoutIndex = 10, relativePosition = TouchOffset(0.90f, 0.56f)),
        KeyboardOverlayButton("poe2_skill_r", "letter_r", layoutIndex = 11, relativePosition = TouchOffset(0.95f, 0.39f)),
        KeyboardOverlayButton("poe2_skill_t", "letter_t", layoutIndex = 12, relativePosition = TouchOffset(0.84f, 0.45f)),
        KeyboardOverlayButton("poe2_dodge", "space", layoutIndex = 13, relativePosition = TouchOffset(0.70f, 0.86f)),
        KeyboardOverlayButton("poe2_weapon_swap", "letter_x", layoutIndex = 14, relativePosition = TouchOffset(0.95f, 0.24f)),
        // Bottom-center quick flasks
        KeyboardOverlayButton("poe2_life_flask", "digit_1", layoutIndex = 15, relativePosition = TouchOffset(0.50f, 0.90f)),
        KeyboardOverlayButton("poe2_mana_flask", "digit_2", layoutIndex = 16, relativePosition = TouchOffset(0.59f, 0.90f)),
        // Top compact utility strip
        KeyboardOverlayButton("poe2_map", "tab", layoutIndex = 17, relativePosition = TouchOffset(0.56f, 0.09f)),
        KeyboardOverlayButton("poe2_inv", "letter_i", layoutIndex = 18, relativePosition = TouchOffset(0.66f, 0.09f)),
        KeyboardOverlayButton("poe2_gems", "letter_g", layoutIndex = 19, relativePosition = TouchOffset(0.75f, 0.09f)),
        KeyboardOverlayButton("poe2_passives", "letter_p", layoutIndex = 20, relativePosition = TouchOffset(0.84f, 0.09f)),
        KeyboardOverlayButton("poe2_menu", "escape", layoutIndex = 21, relativePosition = TouchOffset(0.94f, 0.09f)),
    )

    val appearances = mapOf(
        "keyboard_custom_poe2_lmb" to TouchButtonAppearance("Ataque", "Knife", TouchButtonShape.Circle, sizeScale = 1.46f, aimOnDrag = true),
        "keyboard_custom_poe2_rmb" to TouchButtonAppearance("Hab RMB", "Grenade", TouchButtonShape.Circle, sizeScale = 1.04f, aimOnDrag = true),
        "keyboard_custom_poe2_skill_q" to TouchButtonAppearance("Q", "Sprint", TouchButtonShape.Circle, sizeScale = 1.00f, aimOnDrag = true),
        "keyboard_custom_poe2_skill_e" to TouchButtonAppearance("E", "Star", TouchButtonShape.Circle, sizeScale = 1.00f, aimOnDrag = true),
        "keyboard_custom_poe2_skill_r" to TouchButtonAppearance("R", "Shield", TouchButtonShape.Hexagon, sizeScale = 1.00f, aimOnDrag = true),
        "keyboard_custom_poe2_skill_t" to TouchButtonAppearance("T", "Interact", TouchButtonShape.Circle, sizeScale = 0.94f, aimOnDrag = true),
        "keyboard_custom_poe2_dodge" to TouchButtonAppearance("Esquivar", "Dodge", TouchButtonShape.Diamond, sizeScale = 1.12f, aimOnDrag = false),
        "keyboard_custom_poe2_weapon_swap" to TouchButtonAppearance("Armas", "Reload", TouchButtonShape.Rounded, sizeScale = 0.80f, aimOnDrag = false),
        "keyboard_custom_poe2_life_flask" to TouchButtonAppearance("Vida", "Heal", TouchButtonShape.Circle, sizeScale = 0.96f, aimOnDrag = false),
        "keyboard_custom_poe2_mana_flask" to TouchButtonAppearance("Maná", "Flashlight", TouchButtonShape.Circle, sizeScale = 0.96f, aimOnDrag = false),
        "keyboard_custom_poe2_map" to TouchButtonAppearance("Mapa", "Map", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_poe2_inv" to TouchButtonAppearance("Inv", "Inventory", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_poe2_gems" to TouchButtonAppearance("Gemas", "Puzzle", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_poe2_passives" to TouchButtonAppearance("Pasivas", "Star", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
        "keyboard_custom_poe2_menu" to TouchButtonAppearance("Esc", "Menu", TouchButtonShape.Rounded, sizeScale = 0.72f, aimOnDrag = false),
    )

    val controls = AndroidTouchSettings(
        enabled = true,
        mousePad = true,
        mouseWithTouchController = true,
        keyboardModeEnabled = true,
        keyboardButtons = buttons,
        opacity = 0.78f,
        buttonBackgroundOpacity = 0.66f,
        scale = 1f,
        buttonScale = 1.00f,
        stickScale = 1f,
        leftStickScale = 1.12f,
        joystickMode = TouchJoystickMode.Dynamic,
        wasdAutoSprint = false,
        cameraDragHoldsRightMouse = false,
        gyroscopeEnabled = false,
        gyroscopeOnlyWhileAiming = false,
        mouseButtonDragEnabled = true,
        touchControllerStyle = TouchControllerStyle.Neon,
        touchSkinTint = POE2_EXILE_GOLD_ACCENT,
        touchButtonLabels = true,
        buttonAppearances = appearances,
    )

    return TouchControlPreset(
        id = POE2_ARPG_WASD_KBM_PRESET_ID,
        name = "PoE 2 · WASD + Teclado ARPG",
        controls = controls,
        genre = TouchPresetGenre.Action,
        description = "Modo PC WASD: stick dinámico izq., abanico LMB/RMB/Q/E/R/T con arrastre de cursor, Space Esquivar/Correr, Frascos 1/2 y accesos Mapa/Inv/Gemas/Pasivas",
    )
}

internal fun curatedBuiltinGamePresets(): List<TouchControlPreset> = listOf(
    theFinals2FingerKbmPreset(),
    theFinals3FingerClawPreset(),
    theFinals4FingerClawPreset(),
    theFinals2FingerGamepadPreset(),
    wowForeverMmoPreset(rmbCameraDrag = true),
    wowForeverMmoPreset(rmbCameraDrag = false),
    witcher3TouchKbmPreset(),
    witcher3GamepadPreset(),
    poe2ArpgDynamicGamepadPreset(),
    poe2ArpgWasdKbmPreset(),
)

internal fun curatedGameTouchProfiles(): List<CuratedGameTouchProfile> = listOf(
    CuratedGameTouchProfile(
        id = "the_finals",
        titleMatchers = listOf("the finals"),
        primaryPreset = theFinals2FingerKbmPreset(),
        alternatePresets = listOf(
            theFinals3FingerClawPreset(),
            theFinals4FingerClawPreset(),
            theFinals2FingerGamepadPreset(),
        ),
    ),
    CuratedGameTouchProfile(
        id = "wow_forever",
        titleMatchers = listOf("world of warcraft", "wow forever", "wow:"),
        primaryPreset = wowForeverMmoPreset(rmbCameraDrag = true),
        alternatePresets = listOf(
            wowForeverMmoPreset(rmbCameraDrag = false),
        ),
    ),
    CuratedGameTouchProfile(
        id = "witcher_3",
        titleMatchers = listOf("the witcher 3", "witcher 3", "the witcher: wild hunt"),
        primaryPreset = witcher3TouchKbmPreset(),
        alternatePresets = listOf(
            witcher3GamepadPreset(),
        ),
    ),
    CuratedGameTouchProfile(
        id = "path_of_exile_2",
        titleMatchers = listOf("path of exile 2", "poe 2", "poe2"),
        primaryPreset = poe2ArpgDynamicGamepadPreset(),
        alternatePresets = listOf(
            poe2ArpgWasdKbmPreset(),
        ),
    ),
)

internal fun curatedGameTouchProfileFor(
    game: GameInfo?,
    remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value,
): CuratedGameTouchProfile? = curatedGameTouchProfileForTitle(game?.title, remote)

/** Same lookup by bare title, for the Duo guest that only knows the host's game name. */
internal fun curatedGameTouchProfileForTitle(
    gameTitle: String?,
    remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value,
): CuratedGameTouchProfile? {
    val title = gameTitle?.trim()?.lowercase()?.takeIf(String::isNotBlank) ?: return null
    val matches = curatedProfileMatches(remote.map { it.id }.toSet())
    return curatedGameTouchProfiles(remote).firstOrNull { matches(it, title) }
}

private fun CuratedGameTouchProfile.seedLayouts(): List<GameTouchLayout> =
    (listOf(primaryPreset) + alternatePresets).map { preset ->
        val controls = preset.controls.normalizedTouchControls()
        GameTouchLayout(
            id = "curated_${preset.id}",
            name = preset.name,
            controls = controls,
            curatedRevision = revisions[preset.id] ?: 0,
        )
    }

private fun AppSettings.curatedSeedFor(
    game: GameInfo?,
    layoutId: String,
    remote: List<RemoteGameTouchProfile>,
): Pair<String, GameTouchLayout>? {
    val gameKey = game?.touchLayoutKey() ?: return null
    val seed = curatedGameTouchProfileFor(game, remote)?.seedLayouts()?.firstOrNull { it.id == layoutId } ?: return null
    val current = gameTouchLayouts[gameKey]?.layouts?.firstOrNull { it.id == layoutId } ?: return null
    val differs = current.curatedEdited ||
        current.controls.withoutDeviceTouchPreferences() != seed.controls.withoutDeviceTouchPreferences()
    return if (differs) gameKey to seed else null
}

/** True when [layoutId] is a curated layout whose controls differ from its latest published version. */
internal fun AppSettings.canResetCuratedGameTouchLayout(
    game: GameInfo?,
    layoutId: String,
    remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value,
): Boolean = curatedSeedFor(game, layoutId, remote) != null

/** Throws away the player's edits to a curated layout and restores its latest published version. */
internal fun AppSettings.resetCuratedGameTouchLayout(
    game: GameInfo?,
    layoutId: String,
    remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value,
): AppSettings {
    val (gameKey, seed) = curatedSeedFor(game, layoutId, remote) ?: return this
    val profile = gameTouchLayouts.getValue(gameKey)
    return copy(gameTouchLayouts = gameTouchLayouts + (gameKey to profile.copy(
        layouts = profile.layouts.map { if (it.id == layoutId) seed else it },
    )))
}

/**
 * Seeds curated layouts (built-in or from touch-profiles.json) strictly inside
 * `gameTouchLayouts[gameKey]` while keeping global [androidTouch] untouched, so other games never
 * inherit them. A layout seeded from a remote preset is replaced when the preset's revision goes
 * up, unless the player edited it.
 */
internal fun AppSettings.ensuringCuratedGameTouchLayouts(
    game: GameInfo?,
    remote: List<RemoteGameTouchProfile> = RemoteTouchProfiles.profiles.value,
): AppSettings {
    val gameKey = game?.touchLayoutKey() ?: return this
    val profile = curatedGameTouchProfileFor(game, remote) ?: return this

    val curatedLayouts = profile.seedLayouts()
    val existing = gameTouchLayouts[gameKey]
    if (existing == null) {
        val primary = curatedLayouts.first()
        return copy(
            gameTouchLayouts = gameTouchLayouts + (gameKey to GameTouchLayouts(curatedLayouts, primary.id)),
        )
    }

    val curatedById = curatedLayouts.associateBy { it.id }
    var replacedAny = false
    val refreshed = existing.layouts.map { layout ->
        val next = curatedById[layout.id] ?: return@map layout
        if (next.curatedRevision > layout.curatedRevision && !layout.curatedEdited) {
            replacedAny = true
            next
        } else {
            layout
        }
    }
    val existingIds = refreshed.map { it.id }.toSet()
    val hasLegacy = refreshed.any { it.id in LEGACY_CURATED_LAYOUT_IDS }
    val missingCurated = curatedLayouts.filter { it.id !in existingIds }
    if (!hasLegacy && missingCurated.isEmpty() && !replacedAny) return this

    val keptUserLayouts = refreshed.filterNot { it.id in LEGACY_CURATED_LAYOUT_IDS }
    val mergedLayouts = keptUserLayouts + missingCurated
    val nextSelectedId = when {
        existing.selectedId in LEGACY_CURATED_LAYOUT_IDS -> curatedLayouts.first().id
        existing.selectedId != null && mergedLayouts.any { it.id == existing.selectedId } -> existing.selectedId
        existing.selectedId == null && existing.layouts.isNotEmpty() -> null
        missingCurated.isEmpty() && !hasLegacy -> existing.selectedId
        else -> curatedLayouts.first().id
    }
    return copy(
        gameTouchLayouts = gameTouchLayouts + (gameKey to GameTouchLayouts(mergedLayouts, nextSelectedId)),
    )
}

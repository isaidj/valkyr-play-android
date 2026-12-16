package com.opencloudgaming.opennow

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source for the first version of the Valheim entry in touch-profiles.json (published on the
 * `updates` branch). After publishing, the JSON online is what gets edited; set
 * VALKYR_WRITE_TOUCH_PROFILES=<path> to regenerate the file from here.
 */
class ValheimTouchProfileTest {
    private val amber = ControllerThemeRgb(204, 146, 62)

    private fun kbm(): TouchControlPreset {
        val hotbar = (1..8).map { slot ->
            KeyboardOverlayButton("vh_slot_$slot", "digit_$slot", relativePosition = TouchOffset(0.03f + (slot - 1) * 0.04f, 0.07f))
        }
        val buttons = hotbar + listOf(
            KeyboardOverlayButton("vh_inventory", "tab", relativePosition = TouchOffset(0.38f, 0.07f)),
            KeyboardOverlayButton("vh_map", "letter_m", relativePosition = TouchOffset(0.45f, 0.07f)),
            KeyboardOverlayButton("vh_sheathe", "letter_r", relativePosition = TouchOffset(0.52f, 0.07f)),
            KeyboardOverlayButton("vh_power", "letter_f", relativePosition = TouchOffset(0.59f, 0.07f)),
            KeyboardOverlayButton("vh_sit", "letter_x", relativePosition = TouchOffset(0.66f, 0.07f)),
            KeyboardOverlayButton("vh_emote", "letter_t", relativePosition = TouchOffset(0.73f, 0.07f)),
            KeyboardOverlayButton("vh_menu", "escape", relativePosition = TouchOffset(0.80f, 0.07f)),
            KeyboardOverlayButton("vh_run", "shift_left", relativePosition = TouchOffset(0.06f, 0.44f)),
            KeyboardOverlayButton("vh_sneak", "ctrl_left", relativePosition = TouchOffset(0.06f, 0.63f)),
            KeyboardOverlayButton("vh_autorun", "letter_q", relativePosition = TouchOffset(0.16f, 0.30f)),
            KeyboardOverlayButton("vh_attack", "mouse_left", relativePosition = TouchOffset(0.88f, 0.73f)),
            KeyboardOverlayButton("vh_block", "mouse_right", relativePosition = TouchOffset(0.755f, 0.87f)),
            KeyboardOverlayButton("vh_jump", "space", relativePosition = TouchOffset(0.95f, 0.55f)),
            KeyboardOverlayButton("vh_dodge", "combo:mouse_right+space", relativePosition = TouchOffset(0.845f, 0.48f)),
            KeyboardOverlayButton("vh_secondary", "mouse_middle", relativePosition = TouchOffset(0.945f, 0.36f)),
            KeyboardOverlayButton("vh_use", "letter_e", relativePosition = TouchOffset(0.63f, 0.89f)),
            KeyboardOverlayButton("vh_rotate_left", "wheel_down", relativePosition = TouchOffset(0.46f, 0.90f)),
            KeyboardOverlayButton("vh_rotate_right", "wheel_up", relativePosition = TouchOffset(0.53f, 0.90f)),
        )
        fun look(label: String, icon: String?, shape: TouchButtonShape, size: Float, drag: Boolean = false, toggle: Boolean = false) =
            TouchButtonAppearance(label, icon, shape, toggle = toggle, sizeScale = size, aimOnDrag = drag)
        val appearances = hotbar.associate { "keyboard_custom_${it.id}" to look(it.actionId.removePrefix("digit_"), null, TouchButtonShape.Rounded, 0.62f) } + mapOf(
            "keyboard_custom_vh_inventory" to look("Inv", "Inventory", TouchButtonShape.Rounded, 0.70f),
            "keyboard_custom_vh_map" to look("Mapa", "Map", TouchButtonShape.Rounded, 0.70f),
            "keyboard_custom_vh_sheathe" to look("Arma", "Knife", TouchButtonShape.Rounded, 0.70f),
            "keyboard_custom_vh_power" to look("Poder", "Star", TouchButtonShape.Rounded, 0.70f),
            "keyboard_custom_vh_sit" to look("Sentar", null, TouchButtonShape.Rounded, 0.70f),
            "keyboard_custom_vh_emote" to look("Emote", "Communicator", TouchButtonShape.Rounded, 0.70f),
            "keyboard_custom_vh_menu" to look("Esc", "Menu", TouchButtonShape.Rounded, 0.70f),
            "keyboard_custom_vh_run" to look("Correr", "Run", TouchButtonShape.Circle, 0.95f, toggle = true),
            "keyboard_custom_vh_sneak" to look("Sigilo", "Crouch", TouchButtonShape.Circle, 0.95f),
            "keyboard_custom_vh_autorun" to look("Auto", "Sprint", TouchButtonShape.Circle, 0.82f),
            "keyboard_custom_vh_attack" to look("Atacar", "Melee", TouchButtonShape.Circle, 1.45f, drag = true),
            "keyboard_custom_vh_block" to look("Bloquear", "Shield", TouchButtonShape.Circle, 1.05f, drag = true),
            "keyboard_custom_vh_jump" to look("Saltar", "Jump", TouchButtonShape.Circle, 1.0f, drag = true),
            "keyboard_custom_vh_dodge" to look("Esquivar", "Dodge", TouchButtonShape.Diamond, 1.0f),
            "keyboard_custom_vh_secondary" to look("Ataque 2", "Grenade", TouchButtonShape.Circle, 0.88f, drag = true),
            "keyboard_custom_vh_use" to look("Usar", "Interact", TouchButtonShape.Circle, 0.95f),
            "keyboard_custom_vh_rotate_left" to look("⟲", null, TouchButtonShape.Circle, 0.72f),
            "keyboard_custom_vh_rotate_right" to look("⟳", null, TouchButtonShape.Circle, 0.72f),
        )
        val controls = AndroidTouchSettings(
            enabled = true,
            mousePad = true,
            mouseWithTouchController = true,
            keyboardModeEnabled = true,
            keyboardButtons = buttons,
            opacity = 0.78f,
            buttonBackgroundOpacity = 0.62f,
            leftStickScale = 1.12f,
            joystickMode = TouchJoystickMode.Dynamic,
            wasdAutoSprint = false,
            cameraDragHoldsRightMouse = false,
            gyroscopeEnabled = false,
            mouseButtonDragEnabled = true,
            touchControllerStyle = TouchControllerStyle.Frost,
            touchSkinTint = amber,
            touchButtonLabels = true,
            buttonAppearances = appearances,
        )
        return TouchControlPreset(
            "valheim_kbm", "Valheim · Teclado", controls, TouchPresetGenre.Survival,
            "Stick dinámico WASD, barra 1–8 sobre la del juego, Atacar/Bloquear con arrastre de cámara, Esquivar (bloquear+saltar) y rueda para girar piezas",
        )
    }

    private fun gamepad(): TouchControlPreset {
        val controls = AndroidTouchSettings(
            enabled = true,
            mousePad = false,
            mouseWithTouchController = false,
            keyboardModeEnabled = false,
            opacity = 0.78f,
            buttonBackgroundOpacity = 0.66f,
            joystickMode = TouchJoystickMode.Dynamic,
            aimMode = TouchAimMode.DragToRightStick,
            aimZoneScale = 1.4f,
            aimZoneSensitivity = 1.2f,
            touchControllerStyle = TouchControllerStyle.Frost,
            touchSkinTint = amber,
            extraButtonActions = listOf(
                TouchExtraButtonAction.None,
                TouchExtraButtonAction.Select,
                TouchExtraButtonAction.DpadDown,
                TouchExtraButtonAction.RightStickClick,
                TouchExtraButtonAction.LeftStickClick,
                TouchExtraButtonAction.DpadUp,
                TouchExtraButtonAction.Start,
                TouchExtraButtonAction.None,
            ),
            extraButtonCombos = mapOf(
                extraButtonComboKey(0) to TouchExtraButtonCombo(listOf(TouchExtraButtonAction.LeftTrigger, TouchExtraButtonAction.B)),
            ),
            buttonAppearances = mapOf(
                "RT" to TouchButtonAppearance("Atacar", "Melee", TouchButtonShape.Trigger),
                "LT" to TouchButtonAppearance("Bloquear", "Shield", TouchButtonShape.Trigger),
                "B" to TouchButtonAppearance("Saltar", "Jump"),
                "A" to TouchButtonAppearance("Usar", "Interact"),
                "X" to TouchButtonAppearance("Sentar"),
                "Y" to TouchButtonAppearance("Inv", "Inventory"),
                "LB" to TouchButtonAppearance("Correr", "Run", toggle = true),
                "RB" to TouchButtonAppearance("Ataque 2", "Grenade"),
                "extra1" to TouchButtonAppearance("Esquivar", "Dodge", TouchButtonShape.Diamond),
                "extra2" to TouchButtonAppearance("Mapa", "Map", TouchButtonShape.Rounded),
                "extra3" to TouchButtonAppearance("Poder", "Star", TouchButtonShape.Rounded),
                "extra4" to TouchButtonAppearance("Arma", "Knife", TouchButtonShape.Rounded),
                "extra5" to TouchButtonAppearance("Sigilo", "Crouch", TouchButtonShape.Circle),
                "extra6" to TouchButtonAppearance("Ítem", "Puzzle", TouchButtonShape.Rounded),
                "extra7" to TouchButtonAppearance("Menú", "Menu", TouchButtonShape.Rounded),
            ),
        )
        return TouchControlPreset(
            "valheim_gamepad", "Valheim · Mando", controls, TouchPresetGenre.Survival,
            "Mando Xbox nativo de Valheim: RT atacar, LT bloquear, B saltar, Esquivar = LT+B, arrastre → stick derecho",
        )
    }

    private fun profilesJson(): String {
        val json = Json { prettyPrint = true }
        fun entry(preset: TouchControlPreset) = buildJsonObject {
            put("id", preset.id)
            put("revision", 1)
            put("preset", json.parseToJsonElement(exportTouchPresetJson(preset)))
        }
        val root = buildJsonObject {
            put("format", "valkyr-touch-profiles")
            put("version", 1)
            put("settings", JsonObject(emptyMap()))
            put("profiles", buildJsonArray {
                add(buildJsonObject {
                    put("id", "valheim")
                    put("titleMatchers", JsonArray(listOf(JsonPrimitive("valheim"))))
                    put("presets", JsonArray(listOf(entry(kbm()), entry(gamepad()))))
                })
            })
        }
        return json.encodeToString(JsonObject.serializer(), root) + "\n"
    }

    @Test fun valheimProfileRoundTripsThroughTheRemoteParser() {
        val text = profilesJson()
        System.getenv("VALKYR_WRITE_TOUCH_PROFILES")?.let { File(it).writeText(text) }
        val parsed = parseRemoteTouchProfiles(text)!!
        assertEquals(listOf("valheim"), parsed.map { it.id })
        val kbm = parsed[0].presets[0].preset.controls
        assertEquals(kbm().controls.keyboardButtons.size, kbm.keyboardButtons.size)
        assertTrue(kbm.keyboardButtons.any { it.actionId == "combo:mouse_right+space" })
        assertEquals(listOf(TouchExtraButtonAction.LeftTrigger, TouchExtraButtonAction.B), parsed[0].presets[1].preset.controls.extraButtonCombo(0))
    }

    @Test fun valheimGameGetsTheKeyboardLayoutFirst() {
        val game = GameInfo(id = "1", title = "Valheim")
        val settings = AppSettings().ensuringCuratedGameTouchLayouts(game, parseRemoteTouchProfiles(profilesJson())!!)
        val selected = settings.gameTouchLayouts.getValue(game.touchLayoutKey()!!).selected!!
        assertEquals("Valheim · Teclado", selected.name)
        assertTrue(selected.controls.keyboardModeEnabled)
    }
}

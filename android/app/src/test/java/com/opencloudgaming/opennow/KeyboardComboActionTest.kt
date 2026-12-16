package com.opencloudgaming.opennow

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardComboActionTest {
    @Test fun comboPressesStepsInWrittenOrder() {
        val dodge = keyboardButtonOption("combo:mouse_right+space")!!
        assertEquals(listOf(KeyboardStep.Mouse(3), KeyboardStep.Key(KeyEvent.KEYCODE_SPACE)), dodge.steps)
        val reversed = keyboardButtonOption("combo:space+mouse_right")!!
        assertEquals(listOf(KeyboardStep.Key(KeyEvent.KEYCODE_SPACE), KeyboardStep.Mouse(3)), reversed.steps)
    }

    @Test fun existingOptionsKeepKeysBeforeMouse() {
        val strong = keyboardButtonOption("witcher_strong_attack")!!
        assertEquals(listOf(KeyboardStep.Key(KeyEvent.KEYCODE_SHIFT_LEFT), KeyboardStep.Mouse(1)), strong.steps)
    }

    @Test fun invalidCombosAreRejected() {
        assertNull(keyboardButtonOption("combo:foo+space"))
        assertNull(keyboardButtonOption("combo:space"))
        assertNull(keyboardButtonOption("combo:a+b+c+d+e".replace(Regex("[a-e]")) { "letter_${it.value}" }))
        assertNull(keyboardButtonOption("combo:combo:space+space+letter_e"))
        assertNull(keyboardButtonOption("combo:wheel_up+space"))
    }

    @Test fun normalizationDropsButtonsWithInvalidCombos() {
        val buttons = normalizeKeyboardOverlayButtons(listOf(
            KeyboardOverlayButton("ok", "combo:mouse_right+space"),
            KeyboardOverlayButton("bad", "combo:foo+space"),
        ))
        assertEquals(listOf("ok"), buttons.map { it.id })
    }

    @Test fun wheelActionsScrollOneNotch() {
        assertEquals(120, keyboardButtonOption("wheel_up")!!.wheelDelta)
        assertEquals(-120, keyboardButtonOption("wheel_down")!!.wheelDelta)
        assertTrue(keyboardButtonOption("wheel_up")!!.steps.isEmpty())
    }
}

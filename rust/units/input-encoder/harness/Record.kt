package com.opencloudgaming.opennow

// Records the ORIGINAL Kotlin encoder (android/app/.../StreamInputEncoder.kt, compiled with the
// stubs next to it) for a fixed set of inputs. Protocol v1 = the raw input packet, no v3 wrapper:
// the NVST transport accepts both, and the desktop encoder produces the raw form.
// Output: one JSON object per line with the inputs and the packet hex (timestamp included).

private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

fun main() {
    val enc = InputEncoder().apply { setProtocolVersion(1) }
    val out = StringBuilder()
    val sticks = listOf(0, 1, -1, 32767, -32768, 12345, -20000)
    val buttons = listOf(0, 0x0001, 0x1000, 0x8000, 0xffff, 0xf3ff)
    val triggers = listOf(0, 1, 128, 255)
    var n = 0
    for (controller in 0..3) for (b in buttons) for (t in triggers) {
        val lx = sticks[n % sticks.size]; val ly = sticks[(n + 3) % sticks.size]
        val rx = sticks[(n + 5) % sticks.size]; val ry = sticks[(n + 1) % sticks.size]
        val bitmap = listOf(1, 3, 0xf, 0x10)[n % 4]
        n++
        val p = enc.encodeGamepadState(controller, b, t, 255 - t, lx, ly, rx, ry, bitmap, partiallyReliable = false, timestampUs = 0L)
        out.append("""{"kind":"gamepad","controller":$controller,"bitmap":$bitmap,"buttons":$b,"lt":$t,"rt":${255 - t},"lx":$lx,"ly":$ly,"rx":$rx,"ry":$ry,"hex":"${hex(p)}"}""").append('\n')
    }
    for ((vk, mods, scan) in listOf(Triple(0x41, 0, 0x1e), Triple(0x20, 0, 0x39), Triple(0x1b, 0, 0x01), Triple(0x41, 1, 0x1e), Triple(0xa0, 0, 0x2a))) {
        for (pressed in listOf(true, false)) {
            val payload = InputEncoder.KeyboardPayload(vk, scan, mods, 0L)
            val p = if (pressed) enc.encodeKeyDown(payload) else enc.encodeKeyUp(payload)
            out.append("""{"kind":"key","vk":$vk,"modifiers":$mods,"scancode":$scan,"pressed":$pressed,"hex":"${hex(p)}"}""").append('\n')
        }
    }
    for ((dx, dy) in listOf(0 to 0, 1 to -1, 300 to 0, -32768 to 32767, 17 to 42)) {
        out.append("""{"kind":"mouse_move","dx":$dx,"dy":$dy,"hex":"${hex(enc.encodeMouseMove(dx, dy))}"}""").append('\n')
    }
    for (button in 1..5) for (pressed in listOf(true, false)) {
        val p = enc.encodeMouseButton(if (pressed) InputEncoder.INPUT_MOUSE_BUTTON_DOWN else InputEncoder.INPUT_MOUSE_BUTTON_UP, button)
        out.append("""{"kind":"mouse_button","button":$button,"pressed":$pressed,"hex":"${hex(p)}"}""").append('\n')
    }
    for (delta in listOf(120, -120, 1, -32768, 32767)) {
        out.append("""{"kind":"mouse_wheel","dy":$delta,"hex":"${hex(enc.encodeMouseWheel(delta))}"}""").append('\n')
    }
    print(out)
}

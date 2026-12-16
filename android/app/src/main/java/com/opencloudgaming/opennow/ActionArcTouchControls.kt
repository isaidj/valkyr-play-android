package com.opencloudgaming.opennow

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class SprintLockPhase { Idle, Armed, Locked }

/**
 * Draws the run ring around a left stick: faint and dashed while the thumb is inside, bright once
 * the finger is out past it (running) or the run is locked, with a small padlock on top.
 */
internal fun Modifier.sprintLockRing(
    visible: Boolean,
    phase: SprintLockPhase,
    radiusPx: () -> Float,
    center: () -> Offset,
): Modifier = drawWithContent {
    if (visible) {
        val radius = radiusPx()
        if (radius > 0f) {
            val hot = phase != SprintLockPhase.Idle
            val color = Color.White.copy(alpha = if (hot) 0.9f else 0.3f)
            val c = Offset(size.width / 2f, size.height / 2f) + center()
            val stroke = 2.5.dp.toPx()
            drawCircle(
                color = color,
                radius = radius,
                center = c,
                style = Stroke(
                    width = if (hot) stroke * 1.6f else stroke,
                    pathEffect = if (hot) null else PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 7.dp.toPx())),
                ),
            )
            // Padlock on top of the ring.
            val bodyW = 14.dp.toPx()
            val bodyH = 11.dp.toPx()
            val top = c.y - radius - bodyH / 2f
            val plate = 26.dp.toPx()
            drawCircle(
                color = Color.White.copy(alpha = if (hot) 0.85f else 0.18f),
                radius = plate / 2f,
                center = Offset(c.x, c.y - radius),
            )
            val ink = if (hot) Color(0xFF10181C) else Color.White.copy(alpha = 0.85f)
            drawRoundRect(
                color = ink,
                topLeft = Offset(c.x - bodyW / 2f, top + 2.dp.toPx()),
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            drawArc(
                color = ink,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(c.x - 4.5.dp.toPx(), top - 4.dp.toPx()),
                size = Size(9.dp.toPx(), 12.dp.toPx()),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
    drawContent()
}

private const val RADIAL_DPAD_SOURCE = "radial-dpad"
internal const val RADIAL_DPAD_HOLD_MS = 450

/**
 * One button standing in for the whole d-pad. Hold it and four arrows open around it; sliding onto
 * an arrow presses that direction, staying on it holds it (a bar fills while it turns into a hold),
 * sliding off or lifting the finger releases it.
 */
@Composable
internal fun RadialDpadButton(
    client: TouchOverlayInput,
    diameter: Dp,
    onButtonTone: () -> Unit,
) {
    val inputEnabled = LocalTouchInputEnabled.current
    val currentTone by rememberUpdatedState(onButtonTone)
    var open by remember { mutableStateOf(false) }
    var direction by remember { mutableStateOf<RadialDpadDirection?>(null) }
    val hold = remember { Animatable(0f) }
    LaunchedEffect(direction) {
        hold.snapTo(0f)
        if (direction != null) hold.animateTo(1f, tween(RADIAL_DPAD_HOLD_MS, easing = LinearEasing))
    }

    fun press(next: RadialDpadDirection?) {
        val previous = direction
        if (next == previous) return
        previous?.let { client.setVirtualButtonFromSource(it.mask, RADIAL_DPAD_SOURCE, false) }
        if (next != null) {
            client.setVirtualButtonFromSource(next.mask, RADIAL_DPAD_SOURCE, true)
            currentTone()
        }
        direction = next
    }

    DisposableEffect(client) {
        onDispose {
            RadialDpadDirection.entries.forEach { client.setVirtualButtonFromSource(it.mask, RADIAL_DPAD_SOURCE, false) }
        }
    }

    val spread = diameter * 1.15f
    val arrowSize = diameter * 0.8f
    Box(
        Modifier
            .size(diameter)
            .pointerInput(client, inputEnabled) {
                if (!inputEnabled) return@pointerInput
                val deadZone = size.width * 0.42f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    open = true
                    val middle = Offset(size.width / 2f, size.height / 2f)
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val d = change.position - middle
                            press(radialDpadDirection(d.x, d.y, deadZone))
                            change.consume()
                        }
                    } finally {
                        press(null)
                        open = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (open) {
            RadialDpadDirection.entries.forEach { dir ->
                val (dx, dy, glyph) = when (dir) {
                    RadialDpadDirection.Up -> Triple(0f, -1f, "▲")
                    RadialDpadDirection.Down -> Triple(0f, 1f, "▼")
                    RadialDpadDirection.Left -> Triple(-1f, 0f, "◀")
                    RadialDpadDirection.Right -> Triple(1f, 0f, "▶")
                }
                Box(Modifier.offset(x = spread * dx, y = spread * dy).size(arrowSize), contentAlignment = Alignment.Center) {
                    TouchCapFace(
                        label = glyph,
                        pressed = direction == dir,
                        diameter = arrowSize,
                        appearanceKey = RADIAL_DPAD_APPEARANCE_KEY,
                        showGamepadBadge = false,
                    )
                    if (direction == dir) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 4.dp)
                                .width(arrowSize * 0.6f)
                                .height(3.dp)
                                .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(2.dp)),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(hold.value)
                                    .background(Color.White, RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                }
            }
        }
        TouchCapFace(label = "✚", pressed = open, diameter = diameter, appearanceKey = RADIAL_DPAD_APPEARANCE_KEY, showGamepadBadge = false)
    }
}

private data class ArcSlot(
    val id: String,
    val appearanceKey: String,
    val actions: List<TouchExtraButtonAction>,
    val angleDeg: Float,
    val radius: Float,
    val size: Float,
    val badge: Boolean = false,
)

/** Center of an arc slot relative to the bottom-right corner, in dp: (x, y), both negative. */
internal fun actionArcSlotCenter(attackSize: Float, angleDeg: Float, radius: Float): Pair<Float, Float> {
    val a = angleDeg * PI.toFloat() / 180f
    return (-attackSize / 2f + radius * cos(a)) to (-attackSize / 2f - radius * sin(a))
}

/**
 * Landscape gamepad laid out like a mobile action game: the left stick floats on the left half,
 * a big attack sits in the bottom-right corner with the main actions fanned around it and the rest
 * on an outer arc, the d-pad is one radial button, and map, menu and sneak sit top-left. The centre
 * of the screen stays clear. Every control can still be moved in the layout editor.
 */
@Composable
internal fun BoxScope.ActionArcTouchControls(
    client: TouchOverlayInput,
    opacity: Float,
    layoutScale: Float,
    buttonScale: Float,
    stickScale: Float,
    leftStickScale: Float,
    extraButtonCombos: List<List<TouchExtraButtonAction>>,
    joystickMode: TouchJoystickMode,
    aimMode: TouchAimMode,
    aimZoneSensitivity: Float,
    joystickDeadZone: Float,
    layoutEditing: Boolean,
    getLocalOffset: (String) -> TouchOffset,
    onLocalOffsetChange: (String, Float, Float) -> Unit,
    onButtonTone: () -> Unit,
) {
    val s = buttonScale * layoutScale
    val leftStickDiameter = 112.dp * stickScale * leftStickScale * layoutScale
    val dynamicStick = joystickMode == TouchJoystickMode.Dynamic && !layoutEditing
    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (aimMode == TouchAimMode.DragToRightStick) {
            DragToRightStickAimSurface(
                id = "arc-aim-zone",
                client = client,
                opacity = 0f,
                deadZone = joystickDeadZone,
                sensitivity = aimZoneSensitivity,
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.5f).fillMaxHeight(),
            )
        }
        if (dynamicStick) {
            WideDynamicStickZone(
                id = "arc-lstick-zone",
                client = client,
                diameter = leftStickDiameter,
                deadZone = joystickDeadZone,
                restOffset = getLocalOffset("arc_lstick"),
                restStartPadding = 8.dp,
                onChange = client::setVirtualLeftStick,
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(0.42f).fillMaxHeight(0.78f),
                sprintLockEnabled = true,
            )
        } else {
            val o = getLocalOffset("arc_lstick")
            TouchControlGroup(
                id = "arc-lstick",
                layoutEditing = layoutEditing,
                offsetX = o.x.dp,
                offsetY = o.y.dp,
                onOffsetChange = { x, y -> onLocalOffsetChange("arc_lstick", x, y) },
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp),
            ) {
                VirtualStick(
                    label = "L",
                    client = client,
                    diameter = leftStickDiameter,
                    mode = joystickMode,
                    deadZone = joystickDeadZone,
                    onChange = client::setVirtualLeftStick,
                    sprintLockEnabled = true,
                )
            }
        }

        // Things used standing still, top-left.
        val utility = listOf(
            Triple("view", "◀", TouchExtraButtonAction.Select),
            Triple("menu", "▶", TouchExtraButtonAction.Start),
            Triple("ls", "LS", TouchExtraButtonAction.LeftStickClick),
        )
        val utilitySize = 46.dp * s
        utility.forEachIndexed { index, (id, key, action) ->
            val o = getLocalOffset("arc_$id")
            TouchControlGroup(
                id = "arc-$id",
                layoutEditing = layoutEditing,
                offsetX = o.x.dp,
                offsetY = o.y.dp,
                onOffsetChange = { x, y -> onLocalOffsetChange("arc_$id", x, y) },
                modifier = Modifier.align(Alignment.TopStart).offset(x = (utilitySize + 8.dp) * index),
            ) {
                GamepadActionButton(listOf(action), key, "arc-$id", client, utilitySize, onButtonTone, showGamepadBadge = false)
            }
        }

        val attack = 112f * s
        val inner = 102f * s
        val outer = 180f * s
        val slots = buildList {
            add(ArcSlot("rt", "RT", listOf(TouchExtraButtonAction.RightTrigger), 0f, 0f, attack))
            add(ArcSlot("b", "B", listOf(TouchExtraButtonAction.B), 180f, inner, 66f * s, badge = true))
            add(ArcSlot("lt", "LT", listOf(TouchExtraButtonAction.LeftTrigger), 135f, inner, 66f * s))
            add(ArcSlot("a", "A", listOf(TouchExtraButtonAction.A), 90f, inner, 66f * s, badge = true))
            extraButtonCombos.firstOrNull()?.takeIf { it.isNotEmpty() }?.let {
                add(ArcSlot("extra1", "extra1", it, 186f, outer, 54f * s))
            }
            add(ArcSlot("x", "X", listOf(TouchExtraButtonAction.X), 160f, outer, 54f * s, badge = true))
            add(ArcSlot("rb", "RB", listOf(TouchExtraButtonAction.RightBumper), 135f, outer, 54f * s))
            add(ArcSlot("y", "Y", listOf(TouchExtraButtonAction.Y), 110f, outer, 54f * s, badge = true))
            add(ArcSlot("rs", "RS", listOf(TouchExtraButtonAction.RightStickClick), 86f, outer, 54f * s))
        }
        slots.forEach { slot ->
            val (cx, cy) = actionArcSlotCenter(attack, slot.angleDeg, slot.radius)
            val o = getLocalOffset("arc_${slot.id}")
            TouchControlGroup(
                id = "arc-${slot.id}",
                layoutEditing = layoutEditing,
                offsetX = o.x.dp,
                offsetY = o.y.dp,
                onOffsetChange = { x, y -> onLocalOffsetChange("arc_${slot.id}", x, y) },
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = (cx + slot.size / 2f).dp, y = (cy + slot.size / 2f).dp),
            ) {
                GamepadActionButton(
                    actions = slot.actions,
                    appearanceKey = slot.appearanceKey,
                    sourceId = "arc-${slot.id}",
                    client = client,
                    size = slot.size.dp,
                    onPressTone = onButtonTone,
                    showGamepadBadge = slot.badge,
                )
            }
        }

        val dpadSize = 58f * s
        val (dx, dy) = actionArcSlotCenter(attack, 135f, 270f * s)
        val o = getLocalOffset("arc_dpad")
        TouchControlGroup(
            id = "arc-dpad",
            layoutEditing = layoutEditing,
            offsetX = o.x.dp,
            offsetY = o.y.dp,
            onOffsetChange = { x, y -> onLocalOffsetChange("arc_dpad", x, y) },
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = (dx + dpadSize / 2f).dp, y = (dy + dpadSize / 2f).dp),
        ) {
            RadialDpadButton(client, dpadSize.dp, onButtonTone)
        }
    }
}

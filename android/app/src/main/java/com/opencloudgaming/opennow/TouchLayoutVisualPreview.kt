package com.opencloudgaming.opennow

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal enum class TouchLayoutPreviewKind {
    ArpgSkillWheel,
    KeyboardMouse,
    GamepadDragAim,
    GamepadClassic,
}

internal fun touchLayoutPreviewKind(controls: AndroidTouchSettings): TouchLayoutPreviewKind = when {
    controls.keyboardModeEnabled -> TouchLayoutPreviewKind.KeyboardMouse
    controls.aimMode == TouchAimMode.ArpgSkillWheel -> TouchLayoutPreviewKind.ArpgSkillWheel
    controls.aimMode == TouchAimMode.DragToRightStick || controls.aimMode == TouchAimMode.LockZone ->
        TouchLayoutPreviewKind.GamepadDragAim
    else -> TouchLayoutPreviewKind.GamepadClassic
}

/** Concise feature pills shown under the visual layout preview so users grasp a layout in 1 second. */
internal fun touchLayoutSummaryBadges(controls: AndroidTouchSettings): List<String> = buildList {
    when (touchLayoutPreviewKind(controls)) {
        TouchLayoutPreviewKind.ArpgSkillWheel -> add("Rueda ARPG 360°")
        TouchLayoutPreviewKind.KeyboardMouse -> add("Teclado + Ratón")
        TouchLayoutPreviewKind.GamepadDragAim -> add("Mando · Cámara Arrastre")
        TouchLayoutPreviewKind.GamepadClassic -> add("Mando Xbox")
    }
    add(if (controls.joystickMode == TouchJoystickMode.Dynamic) "Stick Dinámico" else "Stick Fijo")
    if (controls.keyboardModeEnabled) {
        if (controls.cameraDragHoldsRightMouse) add("Cámara RMB")
        if (controls.wasdAutoSprint) add("Auto-Sprint")
        if (controls.keyboardButtons.isNotEmpty()) add("${controls.keyboardButtons.size} botones")
    } else {
        if (controls.aimMode == TouchAimMode.ArpgSkillWheel) {
            add("Modo Menú INV")
        }
        if (controls.touchButtonLabels && controls.touchButtonBadgeMode != TouchButtonBadgeMode.IconOnly) {
            add("Insignias Xbox")
        }
    }
    if (controls.gyroscopeEnabled) add("Giroscopio")
}

internal fun touchLayoutAccentColor(controls: AndroidTouchSettings): Color {
    val tint = controls.touchSkinTint
    if (tint != null) {
        return Color(tint.r.coerceIn(0, 255), tint.g.coerceIn(0, 255), tint.b.coerceIn(0, 255))
    }
    return when (touchLayoutPreviewKind(controls)) {
        TouchLayoutPreviewKind.ArpgSkillWheel -> Color(0xFFD69C42)
        TouchLayoutPreviewKind.KeyboardMouse -> Color(0xFF38BDF8)
        TouchLayoutPreviewKind.GamepadDragAim -> Color(0xFFEF4444)
        TouchLayoutPreviewKind.GamepadClassic -> Color(0xFF60A5FA)
    }
}

/**
 * Miniature visual blueprint of ANY [AndroidTouchSettings] configuration (ARPG Skill Wheel,
 * Keyboard + Mouse, Drag-to-Right-Stick Gamepad, or Classic Gamepad).
 * Scales proportionally to fit both compact summary cards and the full-screen Layout Studio.
 */
@Composable
internal fun TouchLayoutBlueprintPreview(
    controls: AndroidTouchSettings,
    modifier: Modifier = Modifier,
    showArpgMenuMode: Boolean = false,
    compact: Boolean = false,
) {
    val kind = touchLayoutPreviewKind(controls)
    val accent = touchLayoutAccentColor(controls)
    val shape = RoundedCornerShape(if (compact) 12.dp else 16.dp)

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF0A0F1A), Color(0xFF131C2D), Color(0xFF0D1320)),
                ),
            )
            .border(1.dp, accent.copy(alpha = 0.42f), shape),
    ) {
        val w = maxWidth
        val h = maxHeight
        val unit = min(w.value, h.value)

        // Subtle tactical blueprint grid & center horizon line.
        Canvas(Modifier.fillMaxSize()) {
            val gridColor = Color.White.copy(alpha = 0.045f)
            val cols = 8
            val rows = 4
            for (c in 1 until cols) {
                val x = size.width * c / cols
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            }
            for (r in 1 until rows) {
                val y = size.height * r / rows
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
        }

        when (kind) {
            TouchLayoutPreviewKind.ArpgSkillWheel -> ArpgBlueprintLayer(
                width = w,
                height = h,
                unit = unit,
                accent = accent,
                controls = controls,
                showMenuMode = showArpgMenuMode,
                compact = compact,
            )
            TouchLayoutPreviewKind.KeyboardMouse -> KeyboardBlueprintLayer(
                width = w,
                height = h,
                unit = unit,
                accent = accent,
                controls = controls,
                compact = compact,
            )
            TouchLayoutPreviewKind.GamepadDragAim,
            TouchLayoutPreviewKind.GamepadClassic -> GamepadBlueprintLayer(
                width = w,
                height = h,
                unit = unit,
                accent = accent,
                controls = controls,
                dragCamera = kind == TouchLayoutPreviewKind.GamepadDragAim,
                compact = compact,
            )
        }
    }
}

@Composable
private fun BoxScope.ArpgBlueprintLayer(
    width: Dp,
    height: Dp,
    unit: Float,
    accent: Color,
    controls: AndroidTouchSettings,
    showMenuMode: Boolean,
    compact: Boolean,
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
    // Subtle silhouettes of PoE 2's native HUD so users see zero overlap with minimap, orbs & skill bar.
    Canvas(Modifier.fillMaxSize()) {
        // Bottom-left Life orb silhouette
        drawCircle(
            color = Color(0xFFB91C1C).copy(alpha = 0.24f),
            radius = size.height * 0.14f,
            center = Offset(size.width * 0.07f, size.height * 0.87f),
        )
        // Bottom-right Mana orb silhouette
        drawCircle(
            color = Color(0xFF1D4ED8).copy(alpha = 0.24f),
            radius = size.height * 0.14f,
            center = Offset(size.width * 0.93f, size.height * 0.87f),
        )
        // Bottom-center PoE 2 native skill bar silhouette
        drawRoundRect(
            color = Color.White.copy(alpha = 0.08f),
            topLeft = Offset(size.width * 0.31f, size.height * 0.88f),
            size = Size(size.width * 0.38f, size.height * 0.10f),
            cornerRadius = CornerRadius(6f, 6f),
        )
        // Top-right PoE 2 Minimap silhouette (kept 100% clear!)
        drawCircle(
            color = Color(0xFF94A3B8).copy(alpha = 0.14f),
            radius = size.height * 0.11f,
            center = Offset(size.width * 0.91f, size.height * 0.14f),
            style = Stroke(width = 1.5f, pathEffect = dash),
        )
        if (!showMenuMode && controls.joystickMode == TouchJoystickMode.Dynamic) {
            drawRoundRect(
                color = accent.copy(alpha = 0.18f),
                topLeft = Offset(size.width * 0.02f, size.height * 0.20f),
                size = Size(size.width * 0.41f, size.height * 0.76f),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 1.5f, pathEffect = dash),
            )
        }
    }

    // Top-right minimap indicator caption
    if (!compact) {
        Text(
            text = "Mapa libre",
            color = Color(0xFF94A3B8).copy(alpha = 0.72f),
            fontSize = (unit * 0.042f).coerceIn(7f, 9.5f).sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = height * 0.10f, end = width * 0.04f),
        )
    }

    // Top-left utility strip (VIEW, ▲, ▼, L3, R3, MENU, INV/UI)
    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = width * 0.025f, top = height * 0.045f),
        horizontalArrangement = Arrangement.spacedBy((unit * 0.016f).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("VIEW", "▲", "▼", "L3", "R3", "MENU").forEach { code ->
            MiniPillChip(
                text = code,
                bg = Color(0xFF1B2230),
                border = accent.copy(alpha = 0.75f),
                textColor = Color.White,
                fontSizeSp = (unit * 0.036f).coerceIn(5.8f, 8.5f),
                hPad = (unit * 0.018f).dp,
                vPad = (unit * 0.010f).dp,
            )
        }
        MiniPillChip(
            text = if (showMenuMode) "✕ Combate" else "INV/UI",
            bg = if (showMenuMode) Color(0xFFFFB300) else Color(0xFF0F2435),
            border = if (showMenuMode) Color(0xFFFFE082) else Color(0xFF38BDF8),
            textColor = if (showMenuMode) Color.Black else Color(0xFFE0F2FE),
            fontSizeSp = (unit * 0.036f).coerceIn(5.8f, 8.5f),
            hPad = (unit * 0.022f).dp,
            vPad = (unit * 0.010f).dp,
        )
    }

    if (showMenuMode) {
        // Left: LB / LT / L3 + D-Pad cross
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = width * 0.04f, bottom = height * 0.08f),
            verticalArrangement = Arrangement.spacedBy((unit * 0.035f).dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((unit * 0.02f).dp)) {
                listOf("LB ◀", "LT", "L3").forEach {
                    MiniPillChip(it, Color(0xFF182030), Color.White.copy(alpha = 0.45f), Color(0xFFFDE68A), (unit * 0.04f).coerceIn(6.5f, 9f))
                }
            }
            MiniDpadCross(size = (unit * 0.34f).dp, accent = accent)
        }

        // Center open hint
        if (!compact) {
            Text(
                text = "Centro despejado\nInventario · Alijo · Pasivas",
                color = Color.White.copy(alpha = 0.42f),
                fontSize = (unit * 0.046f).coerceIn(7.5f, 10.5f).sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Right: RS Scroll + RB/RT + Xbox A/X/Y/B diamond
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = width * 0.04f, bottom = height * 0.08f),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy((unit * 0.04f).dp),
        ) {
            MiniStickBadge(size = (unit * 0.24f).dp, accent = Color(0xFF38BDF8), label = "RS")
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy((unit * 0.03f).dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy((unit * 0.02f).dp)) {
                    MiniPillChip("RB ▶", Color(0xFF182030), Color.White.copy(alpha = 0.45f), Color(0xFFFDE68A), (unit * 0.04f).coerceIn(6.5f, 9f))
                    MiniPillChip("RT", Color(0xFF182030), Color.White.copy(alpha = 0.45f), Color(0xFFFDE68A), (unit * 0.04f).coerceIn(6.5f, 9f))
                }
                MiniXboxDiamond(size = (unit * 0.36f).dp, showBadges = true)
            }
        }
        return
    }

    // Combat Mode: Left hex dynamic stick
    MiniStickBadge(
        size = (unit * 0.30f).dp,
        accent = accent,
        label = "L",
        hexagon = true,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = width * 0.09f, bottom = height * 0.14f),
    )

    // Elevated Life & Mana flasks clear above the skill bar
    val flaskSize = (unit * 0.145f).dp
    MiniBlueprintCap(
        text = "Vida",
        badge = "◀",
        badgeBg = Color(0xFF991B1B),
        size = flaskSize,
        border = Color(0xFFE53935),
        fill = Color(0xFFE53935).copy(alpha = 0.32f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.38f, bottom = height * 0.19f),
    )
    MiniBlueprintCap(
        text = "Maná",
        badge = "▶",
        badgeBg = Color(0xFF1D4ED8),
        size = flaskSize,
        border = Color(0xFF1E88E5),
        fill = Color(0xFF1E88E5).copy(alpha = 0.32f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.31f, bottom = height * 0.19f),
    )

    // LT · SET 2 pill
    MiniPillChip(
        text = "LT·SET2",
        bg = Color(0xFF14121B),
        border = Color.White.copy(alpha = 0.55f),
        textColor = Color.White,
        fontSizeSp = (unit * 0.038f).coerceIn(6f, 9f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.21f, bottom = height * 0.22f),
    )

    // Dodge B diamond
    val skillSize = (unit * 0.155f).dp
    MiniBlueprintCap(
        text = "B",
        badge = null,
        badgeBg = Color(0xFFD9383A),
        size = skillSize,
        border = Color(0xFFD9383A),
        fill = Color(0xFFD9383A).copy(alpha = 0.28f),
        shape = TouchButtonShape.Diamond,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.21f, bottom = height * 0.05f),
    )

    // Right curved skill fan: RB (primary), A (green), X (blue), Y (yellow), RT (hex), LB
    MiniBlueprintCap(
        text = "RB",
        badge = null,
        badgeBg = Color(0xFF282E3A),
        size = (unit * 0.195f).dp,
        border = accent,
        fill = accent.copy(alpha = 0.22f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.04f, bottom = height * 0.06f),
    )
    MiniBlueprintCap(
        text = "A",
        badge = null,
        badgeBg = Color(0xFF2E9E47),
        size = skillSize,
        border = Color(0xFF4ADE80),
        fill = Color(0xFF2E9E47).copy(alpha = 0.26f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.135f, bottom = height * 0.05f),
    )
    MiniBlueprintCap(
        text = "X",
        badge = null,
        badgeBg = Color(0xFF2B7CE9),
        size = skillSize,
        border = Color(0xFF60A5FA),
        fill = Color(0xFF2B7CE9).copy(alpha = 0.26f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.135f, bottom = height * 0.21f),
    )
    MiniBlueprintCap(
        text = "Y",
        badge = null,
        badgeBg = Color(0xFFEAB308),
        size = skillSize,
        border = Color(0xFFFACC15),
        fill = Color(0xFFEAB308).copy(alpha = 0.24f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.085f, bottom = height * 0.34f),
    )
    MiniBlueprintCap(
        text = "RT",
        badge = null,
        badgeBg = Color(0xFF333947),
        size = skillSize,
        border = accent,
        fill = accent.copy(alpha = 0.20f),
        shape = TouchButtonShape.Hexagon,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.025f, bottom = height * 0.44f),
    )
    MiniBlueprintCap(
        text = "LB",
        badge = null,
        badgeBg = Color(0xFF282E3A),
        size = (unit * 0.14f).dp,
        border = accent.copy(alpha = 0.9f),
        fill = Color(0xFF1E2636).copy(alpha = 0.72f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = width * 0.17f, bottom = height * 0.39f),
    )
}

@Composable
private fun BoxScope.KeyboardBlueprintLayer(
    width: Dp,
    height: Dp,
    unit: Float,
    accent: Color,
    controls: AndroidTouchSettings,
    compact: Boolean,
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
    Canvas(Modifier.fillMaxSize()) {
        if (controls.isControlVisible(TouchControlGroup.LeftStick) && controls.joystickMode == TouchJoystickMode.Dynamic) {
            drawRoundRect(
                color = accent.copy(alpha = 0.18f),
                topLeft = Offset(size.width * 0.02f, size.height * 0.18f),
                size = Size(size.width * 0.40f, size.height * 0.78f),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 1.5f, pathEffect = dash),
            )
        }
        // Highlight open center-right camera drag corridor
        drawRoundRect(
            color = Color(0xFF38BDF8).copy(alpha = 0.09f),
            topLeft = Offset(size.width * 0.45f, size.height * 0.22f),
            size = Size(size.width * 0.30f, size.height * 0.54f),
            cornerRadius = CornerRadius(12f, 12f),
        )
        drawRoundRect(
            color = Color(0xFF38BDF8).copy(alpha = 0.35f),
            topLeft = Offset(size.width * 0.45f, size.height * 0.22f),
            size = Size(size.width * 0.30f, size.height * 0.54f),
            cornerRadius = CornerRadius(12f, 12f),
            style = Stroke(width = 1.2f, pathEffect = dash),
        )
    }

    if (!compact) {
        Text(
            text = if (controls.cameraDragHoldsRightMouse) "Cámara RMB\n(arrastrar)" else "Cámara libre\n(arrastrar)",
            color = Color(0xFF7DD3FC).copy(alpha = 0.78f),
            fontSize = (unit * 0.044f).coerceIn(7f, 10f).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .offset(x = width * 0.46f, y = height * 0.42f)
                .width(width * 0.28f),
        )
    }

    if (controls.isControlVisible(TouchControlGroup.LeftStick)) {
        MiniStickBadge(
            size = (unit * 0.28f).dp,
            accent = accent,
            label = "WASD",
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = width * 0.09f, bottom = height * 0.14f),
        )
    }

    val baseBtnDp = (unit * 0.145f).coerceIn(14f, 34f)
    controls.keyboardButtons.forEachIndexed { idx, btn ->
        val appearance = controls.buttonAppearances[btn.appearanceKey()]
        val sizeScale = (appearance?.effectiveSizeScale() ?: 1f).coerceIn(0.68f, 1.45f)
        val btnSize = (baseBtnDp * sizeScale).dp
        val pos = btn.relativePosition ?: TouchOffset(
            x = (0.58f + (idx % 4) * 0.10f).coerceIn(0.08f, 0.92f),
            y = (0.28f + (idx / 4) * 0.18f).coerceIn(0.10f, 0.90f),
        )
        val rawLabel = appearance?.label?.takeIf(String::isNotBlank)
            ?: keyboardButtonOption(btn.actionId)?.label
            ?: btn.actionId.take(4).uppercase()
        val shortLabel = rawLabel.take(6)
        val btnX = (width * pos.x.coerceIn(0.05f, 0.95f)) - btnSize / 2f
        val btnY = (height * pos.y.coerceIn(0.07f, 0.93f)) - btnSize / 2f
        MiniBlueprintCap(
            text = shortLabel,
            badge = null,
            badgeBg = Color(0xFF1F2937),
            size = btnSize,
            border = accent.copy(alpha = 0.88f),
            fill = accent.copy(alpha = 0.20f),
            shape = appearance?.shape ?: TouchButtonShape.Circle,
            modifier = Modifier.offset(x = btnX, y = btnY),
        )
    }
}

@Composable
private fun BoxScope.GamepadBlueprintLayer(
    width: Dp,
    height: Dp,
    unit: Float,
    accent: Color,
    controls: AndroidTouchSettings,
    dragCamera: Boolean,
    compact: Boolean,
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
    Canvas(Modifier.fillMaxSize()) {
        if (controls.joystickMode == TouchJoystickMode.Dynamic && controls.isControlVisible(TouchControlGroup.LeftStick)) {
            drawRoundRect(
                color = accent.copy(alpha = 0.16f),
                topLeft = Offset(size.width * 0.02f, size.height * 0.24f),
                size = Size(size.width * 0.36f, size.height * 0.72f),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 1.4f, pathEffect = dash),
            )
        }
        if (dragCamera && controls.isControlVisible(TouchControlGroup.RightStick)) {
            drawRoundRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.10f),
                topLeft = Offset(size.width * 0.44f, size.height * 0.22f),
                size = Size(size.width * 0.30f, size.height * 0.56f),
                cornerRadius = CornerRadius(12f, 12f),
            )
            drawRoundRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.38f),
                topLeft = Offset(size.width * 0.44f, size.height * 0.22f),
                size = Size(size.width * 0.30f, size.height * 0.56f),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 1.3f, pathEffect = dash),
            )
        }
    }

    if (dragCamera && !compact && controls.isControlVisible(TouchControlGroup.RightStick)) {
        Text(
            text = "Arrastrar →\nStick Der.",
            color = Color(0xFF7DD3FC).copy(alpha = 0.80f),
            fontSize = (unit * 0.044f).coerceIn(7f, 10f).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .offset(x = width * 0.45f, y = height * 0.43f)
                .width(width * 0.28f),
        )
    }

    // Shoulders
    if (controls.isControlVisible(TouchControlGroup.ShoulderButtons)) {
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = width * 0.05f, top = height * 0.06f),
            horizontalArrangement = Arrangement.spacedBy((unit * 0.03f).dp),
        ) {
            MiniPillChip("LT", Color(0xFF1E2432), accent.copy(alpha = 0.8f), Color(0xFFFDE68A), (unit * 0.044f).coerceIn(6.5f, 9.5f))
            MiniPillChip("LB", Color(0xFF1E2432), accent.copy(alpha = 0.8f), Color.White, (unit * 0.044f).coerceIn(6.5f, 9.5f))
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = width * 0.05f, top = height * 0.06f),
            horizontalArrangement = Arrangement.spacedBy((unit * 0.03f).dp),
        ) {
            MiniPillChip("RB", Color(0xFF1E2432), accent.copy(alpha = 0.8f), Color.White, (unit * 0.044f).coerceIn(6.5f, 9.5f))
            MiniPillChip("RT", Color(0xFF1E2432), accent.copy(alpha = 0.8f), Color(0xFFFDE68A), (unit * 0.044f).coerceIn(6.5f, 9.5f))
        }
    }

    // Menu buttons
    if (controls.isControlVisible(TouchControlGroup.MenuButtons)) {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = height * 0.06f),
            horizontalArrangement = Arrangement.spacedBy((unit * 0.04f).dp),
        ) {
            MiniPillChip("VIEW", Color(0xFF182030), Color.White.copy(alpha = 0.45f), Color.White, (unit * 0.038f).coerceIn(6f, 8.5f))
            MiniPillChip("MENU", Color(0xFF182030), Color.White.copy(alpha = 0.45f), Color.White, (unit * 0.038f).coerceIn(6f, 8.5f))
        }
    }

    // Left stick + D-pad
    if (controls.isControlVisible(TouchControlGroup.LeftStick)) {
        MiniStickBadge(
            size = (unit * 0.27f).dp,
            accent = accent,
            label = "L",
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = width * 0.07f, bottom = height * 0.14f),
        )
    }
    if (controls.isControlVisible(TouchControlGroup.Dpad)) {
        MiniDpadCross(
            size = (unit * 0.24f).dp,
            accent = accent,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = width * 0.24f, bottom = height * 0.11f),
        )
    }

    // Right face buttons + Right stick
    if (controls.isControlVisible(TouchControlGroup.FaceButtons)) {
        MiniXboxDiamond(
            size = (unit * 0.34f).dp,
            showBadges = controls.touchButtonLabels && controls.touchButtonBadgeMode != TouchButtonBadgeMode.IconOnly,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = width * 0.05f, bottom = height * 0.16f),
        )
    }
    if (!dragCamera && controls.isControlVisible(TouchControlGroup.RightStick)) {
        MiniStickBadge(
            size = (unit * 0.26f).dp,
            accent = accent,
            label = "R",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = width * 0.24f, bottom = height * 0.11f),
        )
    }
}

@Composable
private fun MiniPillChip(
    text: String,
    bg: Color,
    border: Color,
    textColor: Color,
    fontSizeSp: Float,
    modifier: Modifier = Modifier,
    hPad: Dp = 5.dp,
    vPad: Dp = 2.dp,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .padding(horizontal = hPad, vertical = vPad),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = (fontSizeSp + 1.5f).sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun MiniBlueprintCap(
    text: String,
    badge: String?,
    badgeBg: Color,
    size: Dp,
    border: Color,
    fill: Color,
    modifier: Modifier = Modifier,
    shape: TouchButtonShape = TouchButtonShape.Circle,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            when (shape) {
                TouchButtonShape.Diamond -> {
                    val path = Path().apply {
                        moveTo(this@Canvas.size.width / 2f, 1.5f)
                        lineTo(this@Canvas.size.width - 1.5f, this@Canvas.size.height / 2f)
                        lineTo(this@Canvas.size.width / 2f, this@Canvas.size.height - 1.5f)
                        lineTo(1.5f, this@Canvas.size.height / 2f)
                        close()
                    }
                    drawPath(path, fill)
                    drawPath(path, border, style = Stroke(width = 1.6.dp.toPx()))
                }
                TouchButtonShape.Hexagon -> {
                    val path = Path()
                    val cx = this@Canvas.size.width / 2f
                    val cy = this@Canvas.size.height / 2f
                    val r = min(cx, cy) - 1.5f
                    for (i in 0 until 6) {
                        val angle = ((60f * i - 30f) * PI / 180f).toFloat()
                        val x = cx + r * cos(angle)
                        val y = cy + r * sin(angle)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    drawPath(path, fill)
                    drawPath(path, border, style = Stroke(width = 1.6.dp.toPx()))
                }
                TouchButtonShape.Rounded, TouchButtonShape.Square -> {
                    val cr = if (shape == TouchButtonShape.Square) 4f else this@Canvas.size.minDimension * 0.25f
                    drawRoundRect(fill, cornerRadius = CornerRadius(cr, cr))
                    drawRoundRect(border, cornerRadius = CornerRadius(cr, cr), style = Stroke(width = 1.5.dp.toPx()))
                }
                else -> {
                    drawCircle(fill)
                    drawCircle(border, style = Stroke(width = 1.6.dp.toPx()))
                }
            }
        }
        Text(
            text = text,
            color = Color.White,
            fontSize = (size.value * (if (text.length <= 2) 0.36f else 0.24f)).coerceIn(5.5f, 10.5f).sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier.offset(y = if (badge != null) (-2).dp else 0.dp),
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeBg)
                    .padding(horizontal = 3.dp, vertical = 0.5.dp),
            ) {
                Text(
                    text = badge,
                    color = Color.White,
                    fontSize = (size.value * 0.24f).coerceIn(5.2f, 7.8f).sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = 8.sp,
                )
            }
        }
    }
}

@Composable
private fun MiniStickBadge(
    size: Dp,
    accent: Color,
    label: String,
    modifier: Modifier = Modifier,
    hexagon: Boolean = false,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val r = min(cx, cy) - 2f
            if (hexagon) {
                val outer = Path()
                val inner = Path()
                for (i in 0 until 6) {
                    val a = ((60f * i) * PI / 180f).toFloat()
                    val ox = cx + r * cos(a)
                    val oy = cy + r * sin(a)
                    val ix = cx + r * 0.46f * cos(a)
                    val iy = cy + r * 0.46f * sin(a)
                    if (i == 0) { outer.moveTo(ox, oy); inner.moveTo(ix, iy) } else { outer.lineTo(ox, oy); inner.lineTo(ix, iy) }
                }
                outer.close(); inner.close()
                drawPath(outer, accent.copy(alpha = 0.08f))
                drawPath(outer, accent.copy(alpha = 0.55f), style = Stroke(width = 1.4.dp.toPx()))
                drawPath(inner, accent.copy(alpha = 0.36f))
                drawPath(inner, accent.copy(alpha = 0.85f), style = Stroke(width = 1.2.dp.toPx()))
            } else {
                drawCircle(accent.copy(alpha = 0.10f), radius = r)
                drawCircle(accent.copy(alpha = 0.55f), radius = r, style = Stroke(width = 1.4.dp.toPx()))
                drawCircle(accent.copy(alpha = 0.34f), radius = r * 0.48f)
                drawCircle(accent.copy(alpha = 0.85f), radius = r * 0.48f, style = Stroke(width = 1.2.dp.toPx()))
            }
        }
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = (size.value * (if (label.length > 2) 0.16f else 0.24f)).coerceIn(6f, 10f).sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun MiniDpadCross(
    size: Dp,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(size)) {
        val arm = this.size.minDimension * 0.33f
        val offset = (this.size.minDimension - arm) / 2f
        val fill = Color(0xFF1F2736)
        val stroke = accent.copy(alpha = 0.85f)
        drawRoundRect(fill, Offset(offset, 0f), Size(arm, this.size.height), CornerRadius(5f, 5f))
        drawRoundRect(fill, Offset(0f, offset), Size(this.size.width, arm), CornerRadius(5f, 5f))
        drawRoundRect(stroke, Offset(offset, 0f), Size(arm, this.size.height), CornerRadius(5f, 5f), style = Stroke(1.3.dp.toPx()))
        drawRoundRect(stroke, Offset(0f, offset), Size(this.size.width, arm), CornerRadius(5f, 5f), style = Stroke(1.3.dp.toPx()))
    }
}

@Composable
private fun MiniXboxDiamond(
    size: Dp,
    showBadges: Boolean,
    modifier: Modifier = Modifier,
) {
    val cap = size * 0.34f
    val spread = size * 0.32f
    Box(modifier.size(size)) {
        listOf(
            Triple("Y", Alignment.Center, Offset(0f, -spread.value)),
            Triple("X", Alignment.Center, Offset(-spread.value, 0f)),
            Triple("B", Alignment.Center, Offset(spread.value, 0f)),
            Triple("A", Alignment.Center, Offset(0f, spread.value)),
        ).forEach { (key, align, off) ->
            val spec = gamepadBadgeSpecFor(key)!!
            val color = if (showBadges) spec.background else Color(0xFF64748B)
            MiniBlueprintCap(
                text = if (showBadges) spec.code else "",
                badge = null,
                badgeBg = color,
                size = cap,
                border = color,
                fill = color.copy(alpha = 0.34f),
                modifier = Modifier.align(align).offset(x = off.x.dp, y = off.y.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TouchLayoutFeatureChips(
    controls: AndroidTouchSettings,
    modifier: Modifier = Modifier,
) {
    val accent = touchLayoutAccentColor(controls)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        touchLayoutSummaryBadges(controls).forEachIndexed { idx, chip ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (idx == 0) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                    .border(
                        1.dp,
                        if (idx == 0) accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = chip,
                    color = if (idx == 0) Color.White else Color.White.copy(alpha = 0.86f),
                    fontSize = 11.sp,
                    fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

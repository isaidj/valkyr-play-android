package com.opencloudgaming.opennow

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Colour of the "you play now" light; the other person's turn uses [DuoTheirsColor]. */
internal val DuoMineColor = Color(0xFF7FD4FF)
internal val DuoTheirsColor = Color(0xFFE6EAF5)

/**
 * Turn feedback without buttons over the game: when [turnKey] changes two beams run along the
 * screen edge from the top center and meet at the bottom, in [sweepColor]. While [resting] a
 * barely visible border stays (the other person plays).
 */
@Composable
internal fun DuoEdgeGlow(
    turnKey: String,
    sweepColor: Color,
    resting: Boolean,
    restColor: Color = DuoTheirsColor,
    modifier: Modifier = Modifier,
) {
    val progress = remember { Animatable(0f) }
    val beamAlpha = remember { Animatable(0f) }
    var firstKey by remember { mutableStateOf(true) }
    LaunchedEffect(turnKey) {
        if (firstKey) {
            firstKey = false
            if (turnKey.isBlank()) return@LaunchedEffect
        }
        if (turnKey.isBlank()) return@LaunchedEffect
        progress.snapTo(0f)
        beamAlpha.snapTo(0.8f)
        progress.animateTo(1f, tween(1600, easing = FastOutSlowInEasing))
        beamAlpha.animateTo(0f, tween(220))
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        val inset = 2.dp.toPx()
        if (resting) {
            drawRect(
                color = restColor.copy(alpha = 0.22f),
                topLeft = Offset(inset / 2, inset / 2),
                size = androidx.compose.ui.geometry.Size(size.width - inset, size.height - inset),
                style = Stroke(width = inset),
            )
        }
        val a = beamAlpha.value
        if (a <= 0f) return@Canvas
        val w = size.width
        val h = size.height
        // Where the two beams meet (bottom center) the light settles in a soft, flat bloom.
        val bloom = ((progress.value - 0.6f) / 0.4f).coerceIn(0f, 1f)
        if (bloom > 0f) {
            val strength = kotlin.math.sin(bloom * Math.PI.toFloat()) * 0.55f * a
            val radius = minOf(w * 0.28f, 360.dp.toPx()) * (0.45f + 0.55f * bloom)
            scale(scaleX = 1f, scaleY = 0.16f, pivot = Offset(w / 2, h)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to sweepColor.copy(alpha = strength),
                        0.45f to sweepColor.copy(alpha = strength * 0.33f),
                        1f to Color.Transparent,
                        center = Offset(w / 2, h),
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset(w / 2, h),
                )
            }
        }
        val i = 2.dp.toPx()
        val half = w + h - 2 * i
        val beam = maxOf(80.dp.toPx(), half * 0.34f)
        val head = progress.value * (half + beam)
        val start = (head - beam).coerceIn(0f, half)
        val end = head.coerceIn(0f, half)
        if (end <= start) return@Canvas
        for (side in listOf(1f, -1f)) {
            val path = Path().apply {
                moveTo(w / 2, i)
                lineTo(if (side > 0) w - i else i, i)
                lineTo(if (side > 0) w - i else i, h - i)
                lineTo(w / 2, h - i)
            }
            val measure = PathMeasure().apply { setPath(path, false) }
            val segment = Path()
            measure.getSegment(start, end, segment, true)
            drawPath(segment, sweepColor.copy(alpha = 0.10f * a), style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round))
            drawPath(segment, sweepColor.copy(alpha = a), style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** Short Valkyr Duo notice at the top; goes away on its own and never takes input. */
internal data class DuoNotice(val title: String, val detail: String = "", val color: Color = DuoMineColor, val id: Long = System.nanoTime())

@Composable
internal fun DuoNoticeToast(notice: DuoNotice?, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf<DuoNotice?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) { shown = null; return@LaunchedEffect }
        shown = notice
        delay(if (notice.detail.isBlank()) 1600L else 2400L)
        if (shown == notice) shown = null
    }
    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { -it / 3 },
        exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { -it / 3 },
        modifier = modifier,
    ) {
        val n = shown ?: return@AnimatedVisibility
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xE60E1018))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(n.color))
            Text(n.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (n.detail.isNotBlank()) {
                Text(n.detail, color = Color.White.copy(alpha = 0.64f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

internal data class DuoMenuEntry(
    val title: String,
    val subtitle: String = "",
    val icon: ImageVector? = null,
    /** "accent" (the action the menu suggests) or "danger" (leaving). */
    val tone: String = "",
    val switchOn: Boolean? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * The guest's Valkyr Duo menu: every session action in one place, same look as the stream
 * panels. Touch, or a controller: D-pad moves, A selects, B / Back closes.
 */
@Composable
internal fun DuoGuestMenu(
    title: String,
    status: String,
    entries: List<DuoMenuEntry>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun move(step: Int) {
        if (entries.isEmpty()) return
        var j = selected
        repeat(entries.size) {
            j = (j + step).coerceIn(0, entries.lastIndex)
            if (entries[j].enabled) { selected = j; return }
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.9f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFC0A0E15))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { ev ->
                    val native = ev.nativeKeyEvent
                    if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent native.keyCode in DUO_MENU_KEYS
                    when (native.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> { move(-1); true }
                        KeyEvent.KEYCODE_DPAD_DOWN -> { move(1); true }
                        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            entries.getOrNull(selected)?.takeIf { it.enabled }?.onClick?.invoke(); true
                        }
                        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_BUTTON_START -> { onDismiss(); true }
                        else -> false
                    }
                }
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, color = Color.White.copy(alpha = 0.64f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.size(4.dp))
            entries.forEachIndexed { index, entry ->
                DuoMenuRowItem(entry, focused = index == selected) {
                    selected = index
                    entry.onClick()
                }
            }
            Text(
                "Mando: ↑↓ moverse · A elegir · B cerrar",
                color = Color.White.copy(alpha = 0.4f),
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private val DUO_MENU_KEYS = setOf(
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER,
    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_BUTTON_START,
)

@Composable
private fun DuoMenuRowItem(entry: DuoMenuEntry, focused: Boolean, onClick: () -> Unit) {
    val tint = when (entry.tone) {
        "accent" -> DuoMineColor
        "danger" -> Color(0xFFFF8A80)
        else -> Color.White
    }
    val fill = if (entry.tone.isEmpty()) Color.White.copy(alpha = if (focused) 0.12f else 0.08f) else tint.copy(alpha = if (focused) 0.24f else 0.14f)
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .border(if (focused) 2.dp else 1.dp, if (focused) DuoMineColor else if (entry.tone.isEmpty()) Color.White.copy(alpha = 0.06f) else tint.copy(alpha = 0.42f), shape)
            .clickable(enabled = entry.enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (entry.icon != null) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (entry.tone.isEmpty()) Color.White.copy(alpha = 0.08f) else tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(entry.icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                entry.title,
                color = (if (entry.tone == "danger") tint else Color.White).copy(alpha = if (entry.enabled) 1f else 0.45f),
                fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (entry.subtitle.isNotBlank()) {
                Text(entry.subtitle, color = Color.White.copy(alpha = 0.64f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (entry.switchOn != null) {
            Switch(
                checked = entry.switchOn,
                onCheckedChange = { onClick() },
                colors = SwitchDefaults.colors(checkedTrackColor = DuoMineColor, checkedThumbColor = Color(0xFF0B0F1A)),
            )
        }
    }
}

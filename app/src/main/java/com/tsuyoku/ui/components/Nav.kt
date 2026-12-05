package com.tsuyoku.ui.components

import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.tsuSpring

/** The four tabs, in nav order. Tabs to the right of the current one slide in from the right. */
enum class AppTab(val label: String, val icon: String) {
    HOME("Home", "M4 11L12 4L20 11V20H14V15H10V20H4Z"),
    WORKOUT("Workout", "M3 10V14M6.5 7V17M6.5 12H17.5M17.5 7V17M21 10V14"),
    STEPS(
        "Steps",
        "M8 3C10.5 3 11 6 10.5 8.5C10 11 10 12 8 12C6 12 5.5 10 5.5 8C5.5 5 6 3 8 3ZM6 15.5H9.5V17A1.75 1.75 0 0 1 6 17Z" +
            "M16 8C18 8 18.5 10 18.5 13C18.5 15 18 17 16 17C14 17 14 16 13.5 13.5C13 11 13.5 8 16 8ZM14.5 20H18V21A1.75 1.75 0 0 1 14.5 21Z",
    ),
    WATER("Water", "M12 3C12 3 5.5 10.5 5.5 15A6.5 6.5 0 0 0 18.5 15C18.5 10.5 12 3 12 3Z"),
    /** Item 31: a target, two rings and a centre. */
    GOALS("Goals", "M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12ZM16.5 12A4.5 4.5 0 1 1 7.5 12A4.5 4.5 0 1 1 16.5 12ZM12.6 12A0.6 0.6 0 1 1 11.4 12A0.6 0.6 0 1 1 12.6 12Z"),
}

/** A 24-unit outline icon from an SVG path, stroked at 2.2 like the mockups. */
@Composable
fun LineIcon(path: String, color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val p = remember(path) { LogoPaths.path(path) }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(p, color, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Icon paths from the v2 mockups (24-unit, stroked). */
object IconPaths {
    /** Two sliders (Home.dc.html settings button). Circles drawn as arcs so one path holds it all. */
    const val SETTINGS = "M4 7H12.5M17.5 7H20M4 17H6.5M11.5 17H20" +
        "M17.5 7A2.5 2.5 0 1 1 12.5 7A2.5 2.5 0 1 1 17.5 7Z" +
        "M11.5 17A2.5 2.5 0 1 1 6.5 17A2.5 2.5 0 1 1 11.5 17Z"
    const val CLOSE = "M6 6L18 18M18 6L6 18"
    const val BACK = "M15 5L8 12L15 19"
    /** Cog (settings on Home). Eight teeth around a hub; drawn for this app. */
    const val COG = "M19.27 9.78L21.82 10.09L21.82 13.91L19.27 14.22L18.71 15.57L20.29 17.59L17.59 20.29L15.57 18.71" +
        "L14.22 19.27L13.91 21.82L10.09 21.82L9.78 19.27L8.43 18.71L6.41 20.29L3.71 17.59L5.29 15.57L4.73 14.22" +
        "L2.18 13.91L2.18 10.09L4.73 9.78L5.29 8.43L3.71 6.41L6.41 3.71L8.43 5.29L9.78 4.73L10.09 2.18L13.91 2.18" +
        "L14.22 4.73L15.57 5.29L17.59 3.71L20.29 6.41L18.71 8.43Z" +
        "M15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12Z"
    /** Circular arrow (refresh): most of a circle, clockwise, with the arrowhead at the top right. */
    const val REFRESH = "M19 12A7 7 0 1 1 16.95 7.05M17.4 3V7.4H13"
    /** Map pin (weather location). */
    const val PIN = "M12 21C12 21 5.5 14.6 5.5 9.8A6.5 6.5 0 0 1 18.5 9.8C18.5 14.6 12 21 12 21Z" +
        "M14.5 9.8A2.5 2.5 0 1 1 9.5 9.8A2.5 2.5 0 1 1 14.5 9.8Z"
}

/** A 44 dp round glass button holding a line icon (settings on Home, close on Settings). */
@Composable
fun RoundIconButton(path: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, dark: Boolean = false) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    PressHaptic(interaction)
    Box(
        modifier
            .size(44.dp)
            .pressScale(interaction)
            .then(if (dark) Modifier.background(TsuyokuColors.Ink, androidx.compose.foundation.shape.CircleShape) else Modifier.glass(androidx.compose.foundation.shape.CircleShape))
            .clickable(interactionSource = interaction, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { LineIcon(path, TsuyokuColors.White, size = 20.dp) }
}

/**
 * Round refresh button: on tap the arrow turns once, smoothly, easing out (not with "Remove
 * animations"). [failed] tints it and its ring, for when the last refresh didn't work.
 */
@Composable
fun RefreshButton(label: String, failed: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val reduce = rememberReduceMotion()
    val turn = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val limiter = remember { RefreshLimiter() }
    val view = androidx.compose.ui.platform.LocalView.current
    val tint = if (failed) RefreshFailed else TsuyokuColors.White
    Box(
        modifier
            .size(44.dp)
            .pressScale(interaction)
            .glass(androidx.compose.foundation.shape.CircleShape)
            .then(if (failed) Modifier.border(1.5.dp, RefreshFailed, androidx.compose.foundation.shape.CircleShape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = androidx.compose.ui.semantics.Role.Button) {
                // Limited: 2 s after a refresh, then 4, 8 ... up to 60 s while tapping keeps on.
                if (!limiter.tryRefresh(android.os.SystemClock.elapsedRealtime())) { Haptics.warning(view); return@clickable }
                Haptics.tap(view)
                onClick()
                if (!reduce) scope.launch {
                    val from = turn.value % 360f
                    turn.snapTo(from)
                    turn.animateTo(from + 360f, androidx.compose.animation.core.tween(750, easing = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { LineIcon(IconPaths.REFRESH, tint, Modifier.graphicsLayer { rotationZ = turn.value }, size = 20.dp) }
}

/** Soft coral for "that didn't work", readable on the blue. */
val RefreshFailed = Color(0xFFFFB4A8)

/** Space the floating nav takes at the bottom of a tab: 68 dp bar, 16 dp margin, a little air. */
val NavClearance = 96.dp

/**
 * The floating ink nav. [position] is the pager's live position (0..3, fractional mid-swipe), so
 * the bar follows a swipe exactly. The selected tab widens (weight 1 to 1.9) to show its label.
 * The lime pill is liquid: its leading edge rushes toward the new tab on a stiff spring while the
 * trailing edge follows on a softer, bouncier one, so it stretches and then settles with a bounce.
 * Icons and labels fade between white and ink as the pill passes, a beat behind it.
 */
@Composable
fun TabBar(position: () -> Float, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    val count = AppTab.entries.size
    val left = remember { androidx.compose.animation.core.Animatable(position()) }
    val right = remember { androidx.compose.animation.core.Animatable(position()) }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { position() }.collect { target ->
            val movingRight = target > (left.value + right.value) / 2
            val lead = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.9f, stiffness = 900f)
            val trail = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.55f, stiffness = 260f)
            launch { left.animateTo(target, if (movingRight) trail else lead) }
            launch { right.animateTo(target, if (movingRight) lead else trail) }
        }
    }
    val p = position()
    val weights = List(count) { i -> 1f + 0.9f * (1f - kotlin.math.abs(p - i)).coerceIn(0f, 1f) }
    BoxWithConstraintsTabs(modifier, weights, left.value, right.value) {
        for (tab in AppTab.entries) {
            val near = (1f - kotlin.math.abs(p - tab.ordinal)).coerceIn(0f, 1f)
            TabButton(tab, weights[tab.ordinal], near) { onSelect(tab) }
        }
    }
}

/** Lays out the tab row with the liquid pill drawn behind it, spanning [leftPos]..[rightPos]. */
@Composable
private fun BoxWithConstraintsTabs(modifier: Modifier, weights: List<Float>, leftPos: Float, rightPos: Float, tabs: @Composable RowScope.() -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.fillMaxWidth().background(TsuyokuColors.Ink, Corners.Nav).padding(8.dp),
    ) {
        val gap = 6.dp
        val avail = maxWidth - gap * (weights.size - 1)
        val total = weights.sum()
        fun startOf(i: Int) = (0 until i).fold(0.dp) { acc, j -> acc + avail * (weights[j] / total) + gap }
        fun widthOf(i: Int) = avail * (weights[i] / total)
        /** x of a fractional tab position (its left edge), interpolating between tabs. */
        fun edgeStart(pos: Float): androidx.compose.ui.unit.Dp {
            val i = pos.coerceIn(0f, (weights.size - 1).toFloat())
            val a = kotlin.math.floor(i).toInt(); val b = minOf(a + 1, weights.size - 1); val f = i - a
            return startOf(a) + (startOf(b) - startOf(a)) * f
        }
        fun edgeEnd(pos: Float): androidx.compose.ui.unit.Dp {
            val i = pos.coerceIn(0f, (weights.size - 1).toFloat())
            val a = kotlin.math.floor(i).toInt(); val b = minOf(a + 1, weights.size - 1); val f = i - a
            val ea = startOf(a) + widthOf(a); val eb = startOf(b) + widthOf(b)
            return ea + (eb - ea) * f
        }
        val x0 = edgeStart(minOf(leftPos, rightPos))
        val x1 = edgeEnd(maxOf(leftPos, rightPos))
        Box(
            Modifier
                .offset(x = x0)
                .width((x1 - x0).coerceAtLeast(52.dp))
                .height(52.dp)
                .background(TsuyokuColors.Lime, Corners.NavPill),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) { tabs() }
    }
}

@Composable
private fun RowScope.TabButton(tab: AppTab, weight: Float, near: Float, onClick: () -> Unit) {
    val fg = androidx.compose.ui.graphics.lerp(TsuyokuColors.White, TsuyokuColors.Ink, ((near - 0.35f) / 0.4f).coerceIn(0f, 1f))
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .weight(weight)
            .height(52.dp)
            .pressScale(interaction)
            .clip(Corners.NavPill)
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = tab.label; selected = near > 0.5f },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(tab.icon, fg)
        if (near > 0.2f) {
            Spacer(Modifier.width((8 * near).dp))
            Text(
                tab.label,
                // Large font: the label grows at most 1.15x so it stays inside the pill (the
                // tab's screen-reader name is the full label either way).
                style = MaterialTheme.typography.titleSmall.let { st ->
                    val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
                    if (fs <= 1.15f) st else st.copy(fontSize = st.fontSize * (1.15f / fs))
                },
                color = fg.copy(alpha = ((near - 0.2f) / 0.6f).coerceIn(0f, 1f)),
                maxLines = 1,
                overflow = TextOverflow.Clip,
                softWrap = false,
            )
        }
    }
}

/**
 * Screen header, 44 dp: (back arrow,) the animated logo mark and the screen title, with an
 * optional control on the right.
 */
@Composable
fun TsuHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TsuyokuColors.White)
            }
            Spacer(Modifier.width(2.dp))
        }
        // Item 18: tap the T 7 times for Overdrive (neon); 7 more to switch back.
        val logoTaps = remember { com.tsuyoku.ui.eggs.TapCounter(7, 3_000) }
        val logoView = androidx.compose.ui.platform.LocalView.current
        LogoMark(Modifier.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {
            if (logoTaps.tap(System.currentTimeMillis())) { com.tsuyoku.ui.eggs.Eggs.toggleOverdrive(); Haptics.play(logoView, HapticKind.SUCCESS) }
        })
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, maxLines = 1, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** A small glass pill for the header's right side (streak, percent of goal). */
@Composable
fun HeaderChip(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier.tsuyoPerch()
            .height(if (onClick != null) 44.dp else 36.dp)
            .padding(vertical = if (onClick != null) 4.dp else 0.dp)
            .glass(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp), color = TsuyokuColors.White) }
}


/**
 * Layout shared by the four tabs: status-bar padding, the 20 dp side margins and the header,
 * then the screen's content, leaving room at the bottom for the floating nav.
 */
@Composable
fun TabFrame(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    spacing: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        TsuHeader(title, trailing = trailing)
        content()
    }
}

/**
 * Refresh taps: the first goes through; the next must wait 2 s, and each refresh made while
 * still "busy tapping" doubles the wait (4, 8 ... 60 s). After a quiet spell of twice the
 * current wait it drops back to 2 s.
 */
class RefreshLimiter(private val baseMs: Long = 2_000, private val maxMs: Long = 60_000) {
    private var last = Long.MIN_VALUE / 2
    var waitMs = baseMs
        private set

    fun tryRefresh(nowMs: Long): Boolean {
        val since = nowMs - last
        if (since < waitMs) return false
        waitMs = if (since < waitMs * 2) (waitMs * 2).coerceAtMost(maxMs) else baseMs
        last = nowMs
        return true
    }
}

package com.tsuyoku.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min

/** Corner radii from DESIGN.md. */
object Corners {
    val Bar = RoundedCornerShape(9.dp)
    val Button = RoundedCornerShape(14.dp)
    val Card = RoundedCornerShape(20.dp)
    val Nav = RoundedCornerShape(18.dp)
    val NavPill = RoundedCornerShape(12.dp)
    val Toggle = RoundedCornerShape(12.dp)
    val ToggleItem = RoundedCornerShape(9.dp)
}

/** Ease-out with a soft landing: quick to start, never snaps at the end. */
private val DigitEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val DIGIT_MS = 260
/** Each changed place starts this much after the next-higher changed place. */
private const val DIGIT_STAGGER_MS = 55

/**
 * For each character of [text], how long to wait before it rolls: changed digits go from the
 * highest place to the lowest (thousands, then hundreds, tens, ones), each trailing the one
 * before. Unchanged digits don't move. Places are matched from the right.
 */
internal fun digitDelays(previous: String, text: String): List<Int?> {
    val shift = text.length - previous.length
    var rank = 0
    return text.mapIndexed { i, c ->
        val before = previous.getOrNull(i - shift)
        if (before == c) null else (rank++ * DIGIT_STAGGER_MS)
    }
}

/**
 * A number that rolls like a digital clock: each changed digit slides up and out while the new
 * one slides in from below, higher places first with the lower ones trailing. Unchanged digits
 * stay still. Digits are matched from the right, so 9 → 10 rolls the units and adds the tens.
 */
@Composable
fun RollingNumber(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val reduce = rememberReduceMotion()
    // Natural line height, so the whole glyph fits inside the clipped slot.
    val digitStyle = style.copy(lineHeight = TextUnit.Unspecified)
    var previous by remember { mutableStateOf(text) }
    val delays = remember(text) { digitDelays(previous, text) }
    SideEffect { previous = text }
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = text }) {
        val chars = text.toList()
        chars.forEachIndexed { i, c ->
            key(chars.size - i) {
                if (reduce) {
                    Text(c.toString(), style = digitStyle, color = color, maxLines = 1, softWrap = false)
                } else {
                    val delay = delays.getOrNull(i) ?: 0
                    // The slot clips, so the old digit vanishes as it slides up and out.
                    Box(Modifier.graphicsLayer { clip = true }) {
                        AnimatedContent(
                            targetState = c,
                            transitionSpec = {
                                (slideInVertically(tween(DIGIT_MS, delay, DigitEase)) { it } +
                                    fadeIn(tween(DIGIT_MS / 2, delay, DigitEase)) togetherWith
                                    slideOutVertically(tween(DIGIT_MS, delay, DigitEase)) { -it } +
                                    fadeOut(tween(DIGIT_MS / 2, delay + DIGIT_MS / 3, DigitEase)))
                                    .using(SizeTransform(clip = false))
                            },
                            label = "digit",
                        ) { ch ->
                            Text(ch.toString(), style = digitStyle, color = color, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The value to show for [target]: when it goes up, counts towards it in about ten steps
 * (180 ms apart) so the digits visibly roll; when it goes down, jumps straight there.
 */
@Composable
fun rememberSteppedCount(target: Int): Int {
    val reduce = rememberReduceMotion()
    var shown by remember { mutableIntStateOf(target) }
    LaunchedEffect(target) {
        if (reduce || target <= shown) {
            shown = target
            return@LaunchedEffect
        }
        val step = max(1, (target - shown + 9) / 10)
        while (shown < target) {
            delay(180)
            shown = min(target, shown + step)
        }
    }
    return shown
}

/** The ink card that holds each screen's main numbers and actions. */
@Composable
fun InkCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 18.dp),
    spacing: Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().background(TsuyokuColors.Ink, Corners.Card).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** White button with deep-blue text: the main action on ink cards and sheets. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 54.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = Corners.Button,
        colors = ButtonDefaults.buttonColors(
            containerColor = TsuyokuColors.White,
            contentColor = TsuyokuColors.Deep,
            disabledContainerColor = TsuyokuColors.White.copy(alpha = 0.35f),
            disabledContentColor = TsuyokuColors.Deep.copy(alpha = 0.6f),
        ),
        modifier = modifier.fillMaxWidth().height(height).pressScale(interaction),
    ) { Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp)) }
}

/** A quieter squarish button: [container] defaults to the toggle track used on ink cards. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = TsuyokuColors.Track,
    content: Color = TsuyokuColors.White,
    height: Dp = 48.dp,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = Corners.Button,
        contentPadding = PaddingValues(horizontal = 16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container.copy(alpha = 0.4f),
            disabledContentColor = content.copy(alpha = 0.45f),
        ),
        modifier = modifier.height(height).pressScale(interaction),
    ) {
        leading?.let {
            it()
            Spacer(Modifier.padding(start = 8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), maxLines = 1)
    }
}

enum class ChartRange(val short: String, val label: String) {
    DAY("D", "Day"),
    WEEK("W", "Week"),
    MONTH("M", "Month"),
}

/** The D / W / M segmented toggle on ink cards. */
@Composable
fun RangeToggle(selected: ChartRange, onSelect: (ChartRange) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().background(TsuyokuColors.Track, Corners.Toggle).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (range in ChartRange.entries) {
            val active = range == selected
            val bg by animateColorAsState(if (active) TsuyokuColors.White else Color.Transparent, tween(200), label = "toggleBg")
            val fg by animateColorAsState(if (active) TsuyokuColors.Ink else TsuyokuColors.White, tween(200), label = "toggleFg")
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .pressScale(interaction)
                    .clip(Corners.ToggleItem)
                    .background(bg)
                    .clickable(interactionSource = interaction, indication = null, role = Role.Button) { onSelect(range) }
                    .semantics { contentDescription = range.label; this.selected = active },
                contentAlignment = Alignment.Center,
            ) {
                Text(range.short, color = fg, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp))
            }
        }
    }
}

data class ChartBar(val label: String, val value: Int, val description: String)

/**
 * Tall squarish bars that grow up from the bottom when they first appear. The selected bar (or
 * every bar, when none is selected) is white, the rest pale blue. Tapping a bar selects it.
 */
@Composable
fun BarChart(
    bars: List<ChartBar>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    idle: Color = TsuyokuColors.BarIdle,
    gap: Dp = 10.dp,
) {
    val maxValue = max(1, bars.maxOfOrNull { it.value } ?: 0)
    val reduce = rememberReduceMotion()
    val grow = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        // Mockup: `up .8s cubic-bezier(.3,1.5,.5,1)`, an overshooting rise.
        if (!reduce) grow.animateTo(1f, tween(800, easing = CubicBezierEasing(0.3f, 1.5f, 0.5f, 1f)))
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        bars.forEachIndexed { i, bar ->
            val fraction = (bar.value.toFloat() / maxValue * 0.9f).coerceIn(0.03f, 0.9f)
            val height by animateFloatAsState(fraction, tween(400, easing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)), label = "barHeight")
            val color by animateColorAsState(if (selected == null || selected == i) TsuyokuColors.White else idle, tween(250), label = "barColor")
            val interaction = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(interactionSource = interaction, indication = null, role = Role.Button) { onSelect(i) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = bar.description
                        this.selected = selected == i
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(height)
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0.5f, 1f)
                                scaleY = grow.value
                            }
                            .background(color, Corners.Bar),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(bar.label, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.White, maxLines = 1)
            }
        }
    }
}

data class NavTab(val label: String, val route: String)

/** Deep-blue bottom navigation with a squarish pill behind the current tab. */
@Composable
fun BottomNav(tabs: List<NavTab>, current: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().background(TsuyokuColors.Deep, Corners.Nav).padding(6.dp),
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        for (tab in tabs) {
            val active = tab.route == current
            val bg by animateColorAsState(if (active) TsuyokuColors.Blue else Color.Transparent, tween(200), label = "navBg")
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .height(44.dp)
                    .pressScale(interaction)
                    .clip(Corners.NavPill)
                    .background(bg)
                    .clickable(interactionSource = interaction, indication = null, role = Role.Tab) { if (!active) onSelect(tab.route) }
                    .semantics { selected = active }
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tab.label,
                    color = TsuyokuColors.White,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, fontSize = 15.sp),
                )
            }
        }
    }
}

/** Dialogs in the same language: an ink card with squarish corners and a white main button. */
@Composable
fun TsuDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String = "Done",
    onConfirm: () -> Unit = onDismiss,
    dismissText: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().background(TsuyokuColors.Ink, Corners.Card).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
            content()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (dismissText != null) {
                    SecondaryButton(dismissText, onClick = onDismiss, modifier = Modifier.weight(1f), height = 52.dp)
                }
                PrimaryButton(confirmText, onClick = onConfirm, modifier = Modifier.weight(1f), height = 52.dp)
            }
        }
    }
}

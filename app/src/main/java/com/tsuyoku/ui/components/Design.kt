package com.tsuyoku.ui.components

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.tsuSpring
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min

/** Corner radii from DESIGN.md v2. */
object Corners {
    val Block = RoundedCornerShape(5.dp)
    val Bar = RoundedCornerShape(12.dp)
    val Chip = RoundedCornerShape(14.dp)
    val Button = RoundedCornerShape(18.dp)
    val Card = RoundedCornerShape(20.dp)
    val CardLarge = RoundedCornerShape(22.dp)
    val Sheet = RoundedCornerShape(26.dp)
    val Nav = RoundedCornerShape(24.dp)
    val NavPill = RoundedCornerShape(18.dp)
    val Toggle = RoundedCornerShape(15.dp)
    val ToggleItem = RoundedCornerShape(13.dp)
}

/** A glass surface: white 12% fill with a 1 dp white 18% border. */
fun Modifier.glass(shape: Shape = Corners.Card, fill: Color = TsuyokuColors.Glass): Modifier =
    clip(shape).background(fill, shape).border(1.dp, TsuyokuColors.GlassBorder, shape)

private const val DIGIT_MS = 130
/** Each changed place starts this much after the next-higher changed place. */
private const val DIGIT_STAGGER_MS = 35

/**
 * For each character of [text], how long to wait before it rolls: changed digits go from the
 * highest place to the lowest, each trailing the one before. Unchanged digits don't move.
 * Places are matched from the right.
 */
internal fun digitDelays(previous: String, text: String): List<Int?> {
    val shift = text.length - previous.length
    var rank = 0
    return text.mapIndexed { i, c ->
        val before = previous.getOrNull(i - shift)
        if (before == c) null else (rank++ * DIGIT_STAGGER_MS)
    }
}

/** Smooth in-and-out: both digits glide together, no snap at either end. */
private val DigitGlide = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/** Units roll quickly; each higher place takes longer, so thousands roll slowest. */
internal fun digitDurationMs(placeFromRight: Int): Int = 170 + 110 * placeFromRight.coerceAtMost(5)

/**
 * A number that rolls like a digital clock: the new digit glides in from below while the old
 * one glides out the top, in step. Units move fast and higher places progressively slower.
 * Unchanged digits stay still. Digits are matched from the right.
 */
@Composable
fun RollingNumber(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val reduce = rememberReduceMotion()
    val digitStyle = style.copy(lineHeight = TextUnit.Unspecified)
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = text }) {
        val chars = text.toList()
        chars.forEachIndexed { i, c ->
            val place = chars.size - 1 - i
            key(place) {
                if (reduce) {
                    Text(c.toString(), style = digitStyle, color = color, maxLines = 1, softWrap = false)
                } else {
                    val ms = digitDurationMs(place)
                    // The text box is taller than the digits (font ascent and descent), so mask to
                    // the digits' own band with short soft edges: the old digit fades out as it
                    // leaves the top and the new one fades in as it rises from the bottom.
                    var baseline by remember { mutableFloatStateOf(0f) }
                    Box(
                        Modifier
                            .graphicsLayer { clip = true; compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val h = size.height
                                if (baseline <= 0f || h <= 0f) return@drawWithContent
                                val em = digitStyle.fontSize.toPx()
                                // Fully visible from just above cap height to just below the
                                // baseline; the fades sit outside that, so resting digits are whole.
                                val fade = em * 0.12f
                                val top = (baseline - em * 0.80f - fade).coerceIn(0f, h)
                                val bottom = (baseline + em * 0.03f + fade).coerceIn(top + 2 * fade, h)
                                drawRect(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        top / h to Color.Transparent,
                                        (top + fade) / h to Color.Black,
                                        (bottom - fade) / h to Color.Black,
                                        bottom / h to Color.Transparent,
                                        1f to Color.Transparent,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                    ) {
                        AnimatedContent(
                            targetState = c,
                            transitionSpec = {
                                // Travel one digit height (about 70% of the text box), so the new
                                // digit follows right behind the old one.
                                (slideInVertically(tween(ms, easing = DigitGlide)) { (it * 0.7f).toInt() } togetherWith
                                    slideOutVertically(tween(ms, easing = DigitGlide)) { -(it * 0.7f).toInt() })
                                    .using(SizeTransform(clip = false))
                            },
                            label = "digit",
                        ) { ch ->
                            Text(ch.toString(), style = digitStyle, color = color, maxLines = 1, softWrap = false, onTextLayout = { baseline = it.firstBaseline })
                        }
                    }
                }
            }
        }
    }
}

/**
 * The value to show for [target]: when it goes up, counts towards it in about ten steps so the
 * digits visibly roll; when it goes down, jumps straight there.
 */
@Composable
fun rememberSteppedCount(target: Int, stepMs: Long = 140): Int {
    val reduce = rememberReduceMotion()
    var shown by remember { mutableIntStateOf(target) }
    LaunchedEffect(target) {
        if (reduce || target <= shown) {
            shown = target
            return@LaunchedEffect
        }
        val step = max(1, (target - shown + 9) / 10)
        while (shown < target) {
            delay(stepMs)
            shown = min(target, shown + step)
        }
    }
    return shown
}

/** Glass card that groups a screen's numbers. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    spacing: Dp = 6.dp,
    shape: Shape = Corners.Card,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().glass(shape).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Ink card, for content that sits over the camera or a map. */
@Composable
fun InkCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    spacing: Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().background(TsuyokuColors.Ink, Corners.CardLarge).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Lime button with ink text, 54 dp tall: the main action of a screen. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 54.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val view = androidx.compose.ui.platform.LocalView.current
    val alpha by animateFloatAsState(if (enabled) 1f else 0.5f, tween(300), label = "primaryAlpha")
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .pressScale(interaction)
            .graphicsLayer { this.alpha = alpha }
            .clip(Corners.Button)
            .background(TsuyokuColors.Lime)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, ) { onClick(); Haptics.tap(view) },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = TsuyokuColors.Ink, textAlign = TextAlign.Center)
    }
}

/** A quieter button: glass by default; pass [container] for a solid one. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color? = null,
    content: Color = TsuyokuColors.White,
    height: Dp = 46.dp,
    shape: Shape = Corners.Chip,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val view = androidx.compose.ui.platform.LocalView.current
    Row(
        modifier
            .heightIn(min = max(height.value, 44f).dp)
            .height(height)
            .pressScale(interaction)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(if (container == null) Modifier.glass(shape) else Modifier.clip(shape).background(container))
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, ) { onClick(); Haptics.tap(view) }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        leading?.let {
            it()
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = content, maxLines = 1)
    }
}

enum class ChartRange(val short: String, val label: String) {
    DAY("D", "Day"),
    WEEK("W", "Week"),
    MONTH("M", "Month"),
}

/**
 * The D / W / M segmented control: glass track with a white highlight that slides between the
 * options on a spring (44 × 42 dp each, as in the mockups).
 */
@Composable
fun RangeToggle(selected: ChartRange, onSelect: (ChartRange) -> Unit, modifier: Modifier = Modifier) {
    val index = ChartRange.entries.indexOf(selected)
    val x by animateDpAsState(44.dp * index, tsuSpring(), label = "segment")
    Box(modifier.glass(Corners.Toggle).padding(2.dp)) {
        Box(Modifier.offset(x = x).size(44.dp, 42.dp).background(TsuyokuColors.White, Corners.ToggleItem))
        Row {
            for (range in ChartRange.entries) {
                val active = range == selected
                val fg by animateColorAsState(if (active) TsuyokuColors.Ink else TsuyokuColors.White, tween(250), label = "segFg")
                Box(
                    Modifier
                        .size(44.dp, 42.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onSelect(range) }
                        .semantics { contentDescription = range.label; this.selected = active },
                    contentAlignment = Alignment.Center,
                ) { Text(range.short, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = fg) }
            }
        }
    }
}

data class ChartBar(val label: String, val value: Int, val description: String)

/**
 * Bars that grow up from the bottom with a spring when they first appear (each a little after
 * the one before). The selected bar, or every bar when none is selected, is lime.
 */
@Composable
fun BarChart(
    bars: List<ChartBar>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    idle: Color = TsuyokuColors.BarIdle,
    active: Color = TsuyokuColors.Lime,
    gap: Dp = 9.dp,
    shape: Shape = Corners.Bar,
    labelColor: Color = TsuyokuColors.White,
) {
    val maxValue = max(1, bars.maxOfOrNull { it.value } ?: 0)
    val reduce = rememberReduceMotion()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        bars.forEachIndexed { i, bar ->
            val fraction = (bar.value.toFloat() / maxValue).coerceIn(0.03f, 1f)
            val height by animateFloatAsState(fraction, tsuSpring(), label = "barHeight")
            val color by animateColorAsState(if (selected == null || selected == i) active else idle, tween(250), label = "barColor")
            val grow = remember { Animatable(if (reduce) 1f else 0f) }
            LaunchedEffect(Unit) {
                // Mockup: `stretch .7s cubic-bezier(.3,1.45,.5,1)` with a 45 ms stagger.
                if (!reduce) {
                    delay(i * 45L)
                    grow.animateTo(1f, tween(700, easing = CubicBezierEasing(0.3f, 1.45f, 0.5f, 1f)))
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onSelect(i) }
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
                            .background(color, shape),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(bar.label, style = MaterialTheme.typography.labelSmall, color = labelColor, maxLines = 1)
            }
        }
    }
}

/** Dialogs in the same language: an ink sheet with a lime main button. */
@Composable
fun TsuDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String = "Done",
    onConfirm: () -> Unit = onDismiss,
    dismissText: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().background(TsuyokuColors.Ink, Corners.Sheet).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = TsuyokuColors.White)
            content()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (dismissText != null) {
                    SecondaryButton(dismissText, onClick = onDismiss, modifier = Modifier.weight(1f), height = 54.dp, shape = Corners.Button)
                }
                PrimaryButton(confirmText, onClick = onConfirm, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** A − value + row for dialogs: glass buttons around a rolling value. */
@Composable
fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier, unit: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SecondaryButton("−", onClick = onMinus, height = 52.dp, modifier = Modifier.width(64.dp).semantics { contentDescription = "Less" })
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            RollingNumber(value, MaterialTheme.typography.headlineLarge, color = TsuyokuColors.White)
            unit?.let { Text(" $it", style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.Muted, modifier = Modifier.padding(bottom = 6.dp)) }
        }
        SecondaryButton("+", onClick = onPlus, height = 52.dp, modifier = Modifier.width(64.dp).semantics { contentDescription = "More" })
    }
}

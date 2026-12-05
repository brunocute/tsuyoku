package com.tsuyoku.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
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
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlinx.coroutines.launch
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

/** One character's part in a number change (FIXES.md item 24). */
internal data class CharMotion(
    val delayMs: Int, val durationMs: Int, val moves: Boolean, val zeroSlide: Boolean,
    /** The zero that travels between a lone 0 and a number with a zero (item 24 update): solid, no fade. */
    val carried: Boolean = false,
    /** The leaving copy of a carried zero: never drawn (there's no second zero). */
    val hidden: Boolean = false,
)

/**
 * How each character of a number change moves. Leftmost place first, [STAGGER_MS] apart, each
 * [DIGIT_MS] long. Same length: unchanged characters stay still. Different length: everything
 * moves (old and new are each centred for their own length). A units 0 inside a larger number
 * slides sideways from the leftmost place instead ([ZERO_MS]); a lone 0 changes like any digit.
 */
internal object NumberMotion {
    const val DIGIT_MS = 260
    const val STAGGER_MS = 50
    const val ZERO_MS = 360

    private fun slidingZero(s: String, i: Int) = i == s.lastIndex && s[i] == '0' && s.count { it.isDigit() } > 1

    const val CARRY_MS = 330
    /** Changes closer together than this, mid-roll, swap cleanly instead of stacking rolls. */
    const val SWAP_MS = 90L

    /**
     * Between a lone 0 and a number with a zero (1,110 to 0, or 0 to 1,110), the number's
     * rightmost zero and the lone 0 are one digit that slides: (index in [old], index in [new]).
     */
    fun carry(old: String, new: String): Pair<Int, Int>? = when {
        new == "0" && old.length > 1 && '0' in old -> old.lastIndexOf('0') to 0
        old == "0" && new.length > 1 && '0' in new -> 0 to new.lastIndexOf('0')
        else -> null
    }

    /**
     * For each character of [mine], compared with [other]. [leaving]: [mine] is the old number
     * (only matters for the carried zero).
     */
    fun plan(mine: String, other: String, leaving: Boolean = false): List<CharMotion> {
        val same = mine.length == other.length
        val c = if (leaving) carry(mine, other)?.first else carry(other, mine)?.second
        return mine.mapIndexed { i, ch ->
            if (i == c) return@mapIndexed CharMotion(0, CARRY_MS, true, false, carried = !leaving, hidden = leaving)
            val moves = !same || other[i] != ch
            val zero = moves && slidingZero(mine, i)
            CharMotion(i * STAGGER_MS, if (zero) ZERO_MS else DIGIT_MS, moves, zero)
        }
    }

    /** Total time for a change, so a newer change can tell whether this one is still running. */
    fun totalMs(old: String, new: String): Int =
        (plan(old, new, leaving = true) + plan(new, old)).filter { it.moves }.maxOfOrNull { it.delayMs + it.durationMs } ?: 0
}

private val NumberEase = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

/**
 * A number that changes digit by digit (FIXES.md item 24): leftmost place first, the old digit
 * moves down and fades out as the new one comes down from above and fades in. A units 0 inside
 * a larger number slides in sideways from the leftmost place. Centred, tabular digits, never
 * clipped. A change during a change starts from what's on screen, quicker, never queued.
 */
@Composable
fun RollingNumber(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val reduce = rememberReduceMotion()
    val digitStyle = style.copy(lineHeight = TextUnit.Unspecified, fontFeatureSettings = "tnum")
    if (reduce) {
        Text(text, style = digitStyle, color = color, maxLines = 1, softWrap = false, modifier = modifier.semantics { contentDescription = text })
        return
    }
    var shown by remember { mutableStateOf(text) }
    var old by remember { mutableStateOf<String?>(null) }
    val clock = remember { Animatable(0f) }
    var speed by remember { mutableFloatStateOf(1f) }
    // Item 28: never blurred or dimmed here (slider-driven numbers add Modifier.dragBlur).
    // A change mid-change retargets with a quicker roll; changes arriving very fast swap cleanly.
    val busyUntil = remember { longArrayOf(0L) }
    val lastAt = remember { longArrayOf(0L) }
    LaunchedEffect(text) {
        if (text == shown) return@LaunchedEffect
        val now = android.os.SystemClock.uptimeMillis()
        val busy = now < busyUntil[0]
        val rapid = now - lastAt[0] < NumberMotion.SWAP_MS
        lastAt[0] = now
        if (busy && rapid) {
            old = null
            shown = text
            busyUntil[0] = now + NumberMotion.SWAP_MS
            return@LaunchedEffect
        }
        speed = if (busy) 0.5f else 1f
        old = shown
        shown = text
        clock.snapTo(0f)
        val total = NumberMotion.totalMs(old!!, text) * speed
        busyUntil[0] = now + total.toLong()
        clock.animateTo(total, tween(total.toInt(), easing = LinearEasing))
        old = null
    }
    Box(
        modifier.semantics(mergeDescendants = true) { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        // Where each digit sits on screen, so a carried zero can slide from its old place.
        val xs = remember { mutableMapOf<Pair<Boolean, Int>, Float>() }
        val carry = old?.let { NumberMotion.carry(it, shown) }
        val carryFromX: () -> Float? = { carry?.let { (o, n) -> xs[true to o]?.let { a -> xs[false to n]?.let { b -> a - b } } } }
        old?.let { o -> NumberRow(o, NumberMotion.plan(o, shown, leaving = true), leaving = true, clock, speed, digitStyle, color, xs, carryFromX) }
        NumberRow(shown, old?.let { NumberMotion.plan(shown, it) }, leaving = false, clock, speed, digitStyle, color, xs, carryFromX)
    }
}

@Composable
private fun NumberRow(
    text: String, plan: List<CharMotion>?, leaving: Boolean, clock: Animatable<Float, *>, speed: Float, style: TextStyle, color: Color,
    xs: MutableMap<Pair<Boolean, Int>, Float>, carryFromX: () -> Float?,
) {
    var rowWidth by remember { mutableIntStateOf(0) }
    Row(Modifier.onSizeChanged { rowWidth = it.width }) {
        text.forEachIndexed { i, c ->
            val m = plan?.getOrNull(i)
            var w by remember { mutableIntStateOf(0) }
            Text(
                c.toString(), style = style, color = color, maxLines = 1, softWrap = false,
                modifier = Modifier.onSizeChanged { w = it.width }
                    .onPlaced { xs[leaving to i] = it.positionInRoot().x }
                    .graphicsLayer {
                    if (m == null) return@graphicsLayer
                    if (m.hidden) { alpha = 0f; return@graphicsLayer }
                    if (!m.moves) { alpha = if (leaving) 0f else 1f; return@graphicsLayer }
                    val raw = ((clock.value - m.delayMs * speed) / (m.durationMs * speed)).coerceIn(0f, 1f)
                    val p = NumberEase.transform(raw)
                    if (m.carried) { alpha = 1f; translationX = (carryFromX() ?: 0f) * (1f - p); return@graphicsLayer }
                    val away = if (leaving) p else 1f - p // 0 = in place, 1 = fully gone
                    alpha = 1f - away
                    if (m.zeroSlide) translationX = -(rowWidth - w) * away
                    else translationY = size.height * 0.45f * (if (leaving) away else -away)
                },
            )
        }
    }
}

/**
 * The value to show for [target]. It used to count up in steps; now [RollingNumber] animates
 * each change digit by digit (item 24), so this passes the value straight through.
 */
@Composable
fun rememberSteppedCount(target: Int, @Suppress("UNUSED_PARAMETER") stepMs: Long = 140): Int = target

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
        modifier.tsuyoPerch().fillMaxWidth().glass(shape).padding(padding),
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
    /** For the label only (for example [dragBlur] when a slider drives the number in it). */
    textModifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    PressHaptic(interaction)
    val alpha by animateFloatAsState(if (enabled) 1f else 0.5f, tween(300), label = "primaryAlpha")
    Box(
        modifier.tsuyoPerch()
            .fillMaxWidth()
            .height(height)
            .pressScale(interaction)
            .graphicsLayer { this.alpha = alpha }
            .clip(Corners.Button)
            .background(TsuyokuColors.Lime)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = TsuyokuColors.Ink, textAlign = TextAlign.Center, modifier = textModifier)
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
    PressHaptic(interaction)
    Row(
        modifier.tsuyoPerch()
            .heightIn(min = max(height.value, 44f).dp)
            .height(height)
            .pressScale(interaction)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(if (container == null) Modifier.glass(shape) else Modifier.clip(shape).background(container))
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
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
    Box(modifier.tsuyoPerch().glass(Corners.Toggle).padding(2.dp)) {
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
    // Item 8: the sheet rises from below and sinks back when it closes (a short fade with
    // "remove animations"). The action runs once it has gone, so nothing jumps under it.
    val reduce = rememberReduceMotion()
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var leaving by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.animateTo(1f, if (reduce) tween(120) else spring(dampingRatio = 0.86f, stiffness = 520f)) }
    fun leave(then: () -> Unit) {
        if (leaving) return
        leaving = true
        scope.launch {
            shown.animateTo(0f, tween(if (reduce) 100 else 170))
            then()
            // A dialog that stays open (its action kept it, e.g. a check failed) comes back.
            kotlinx.coroutines.delay(60)
            leaving = false
            shown.animateTo(1f, tween(150))
        }
    }
    Dialog(onDismissRequest = { leave(onDismiss) }) {
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer {
                    val v = shown.value
                    alpha = v.coerceIn(0f, 1f)
                    if (!reduce) translationY = (1f - v) * 120.dp.toPx()
                }
                .background(TsuyokuColors.Ink, Corners.Sheet).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = TsuyokuColors.White)
            content()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (dismissText != null) {
                    SecondaryButton(dismissText, onClick = { leave(onDismiss) }, modifier = Modifier.weight(1f), height = 54.dp, shape = Corners.Button)
                }
                PrimaryButton(confirmText, onClick = { leave(onConfirm) }, modifier = Modifier.weight(1f))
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

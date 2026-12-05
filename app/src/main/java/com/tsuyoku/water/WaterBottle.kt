package com.tsuyoku.water

import com.tsuyoku.ui.components.tsuyoPerch

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import com.tsuyoku.ui.eggs.drawFish
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tsuyoku.ui.components.LogoPaths
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.SpaceGrotesk
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

// Geometry from Water.dc.html, in its 180×374 viewBox.
private const val VIEW_W = 180f
private const val VIEW_H = 374f
private const val BOTTLE = "M68 50H112V74C112 98 144 104 144 140V344Q144 366 122 366H58Q36 366 36 344V140C36 104 68 98 68 74Z"
private const val BOTTOM_Y = 362f
/** Water surface at 0% and 100% of the goal (mockup: y = 360 - p * 2.5). */
private const val EMPTY_Y = 360f
private const val FULL_Y = 110f

/**
 * One of the mockup's six bubbles (Water.dc.html): x and diameter in the 170 dp overlay, rise
 * time, start offset, and which sideways wobble (A or B) it follows.
 */
private class Bubble(val x170: Float, val size: Float, val durationMs: Float, val offsetMs: Float, val wobbleA: Boolean)

private val Bubbles = listOf(
    Bubble(55f, 4f, 4_600f, 0f, true),
    Bubble(98f, 3f, 5_200f, 900f, false),
    Bubble(72f, 5f, 4_900f, 1_700f, true),
    Bubble(110f, 4f, 5_500f, 2_600f, false),
    Bubble(62f, 3f, 4_400f, 3_400f, false),
    Bubble(87f, 4f, 5_000f, 4_200f, true),
)

private val WobbleA = listOf(0f to 0f, .35f to 4f, .70f to -3f, 1f to 1f)
private val WobbleB = listOf(0f to 0f, .40f to -4f, .75f to 3f, 1f to -1f)

/**
 * The glass bottle from the mockup, filled to [fraction] of the goal. The water is only a little
 * darker than the screen, with two gentle waves, a thin light surface line and six small bubbles
 * rising from the bottom of the water to its surface. Each takes 4.4-5.5 s whatever the level, so
 * they move slower when the water is low. Each time [pourKey] changes, the cap lifts, a stream
 * pours in from above, the level rises and the surface sloshes (a damped spring) until it
 * settles. Animates only while the screen is resumed; still when system animations are off.
 */
@Composable
fun WaterBottle(fraction: Float, contentDescription: String, modifier: Modifier = Modifier, pourKey: Int = 0, active: Boolean = true, fish: Boolean = false, goldCap: Boolean = false) {
    val reduce = rememberReduceMotion()
    // Item 9: only the bottle on screen, on the tab on screen, moves or listens to the sensor.
    val onScreen = active && com.tsuyoku.ui.main.LocalTabVisible.current
    val tilt = rememberTilt(enabled = !reduce && onScreen)
    val level = remember { Animatable(fraction.coerceIn(0f, 1f)) }
    var nowMs by remember { mutableLongStateOf(0L) }
    var pourStart by remember { mutableLongStateOf(-1L) }
    val slosh = remember { Slosh() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // With "remove animations" the loop still runs for a slow, gentle idle wave (no slosh,
    // tilt or bubbles).
    if (onScreen) {
        LaunchedEffect(lifecycle, reduce) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val start = withFrameNanos { it } - nowMs * 1_000_000
                while (true) withFrameNanos {
                    val next = (it - start) / 1_000_000
                    val dt = ((next - nowMs).coerceIn(0, 50)) / 1000f
                    nowMs = next
                    if (reduce) return@withFrameNanos
                    // The stream lands 450 ms into a pour: kick the surface.
                    if (pourStart >= 0 && !slosh.kicked && nowMs - pourStart >= STREAM_HITS_MS) slosh.kick()
                    slosh.step(
                        dt, pouring = pourStart >= 0 && nowMs - pourStart in STREAM_HITS_MS..STREAM_ENDS_MS,
                        target = if (tilt.available) tilt.slope else 0f, sideways = tilt.sideways,
                    )
                }
            }
        }
    }
    LaunchedEffect(pourKey) {
        if (pourKey > 0 && !reduce) {
            pourStart = nowMs
            slosh.kicked = false
        }
    }
    LaunchedEffect(fraction) {
        val target = fraction.coerceIn(0f, 1f)
        if (reduce) {
            level.snapTo(target)
        } else if (pourStart >= 0 && nowMs - pourStart < STREAM_HITS_MS) {
            // Rise once the stream reaches the water, over the time it pours.
            kotlinx.coroutines.delay(STREAM_HITS_MS - (nowMs - pourStart))
            level.animateTo(target, tween((STREAM_ENDS_MS - STREAM_HITS_MS).toInt(), easing = FastOutSlowInEasing))
        } else {
            level.animateTo(target, tween(500, easing = FastOutSlowInEasing))
        }
    }

    val bottle = remember { LogoPaths.path(BOTTLE) }
    val mark = remember { LogoPaths.path(LogoPaths.FULL) }
    val measurer = rememberTextMeasurer()
    val brand = remember(measurer) {
        measurer.measure("TSUYOKU", TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 4.sp, color = Color.White))
    }

    Canvas(modifier.tsuyoPerch(center = true).aspectRatio(VIEW_W / VIEW_H).semantics { this.contentDescription = contentDescription }) {
        val s = size.width / VIEW_W
        withTransform({ scale(s, s, pivot = Offset.Zero) }) {
            val t = nowMs.toFloat()
            val surface = EMPTY_Y + (FULL_Y - EMPTY_Y) * level.value + slosh.bob
            val pour = if (pourStart >= 0) nowMs - pourStart else Long.MAX_VALUE

            // Shadow on the "table".
            drawOval(
                Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent), center = Offset(90f, 366f), radius = 74f),
                topLeft = Offset(16f, 358f), size = Size(148f, 16f),
            )
            // Glass body.
            drawPath(bottle, Brush.horizontalGradient(
                0f to Color.White.copy(alpha = .5f), .12f to Color.White.copy(alpha = .1f), .6f to Color.White.copy(alpha = .05f),
                .9f to Color.White.copy(alpha = .16f), 1f to Color.White.copy(alpha = .55f), startX = 36f, endX = 144f,
            ))

            clipPath(bottle) {
                if (level.value > 0.001f || pour < STREAM_ENDS_MS) {
                    if (reduce) drawWater(surface, t * 0.5f, nowMs, 0f, 0.6f, bubbles = false)
                    else drawWater(surface, t, nowMs, slosh.tilt, 1f + slosh.energy * 2.5f)
                }
                // Item 18: the bottle fish (shake the Water tab).
                if (fish) drawFish(if (reduce) 0f else nowMs / 1000f, surface)
                // Depth shading at the sides, the light base and the glass highlights.
                drawRect(Brush.horizontalGradient(
                    0f to Color(0xFF06246B).copy(alpha = .38f), .22f to Color.Transparent, .72f to Color.Transparent,
                    1f to Color(0xFF06246B).copy(alpha = .34f), startX = 36f, endX = 144f,
                ), topLeft = Offset(36f, 50f), size = Size(108f, 316f))
                drawRect(Color.White.copy(alpha = .35f), topLeft = Offset(36f, 350f), size = Size(108f, 16f))
                drawRoundRect(Color.White.copy(alpha = .28f), Offset(45f, 132f), Size(7f, 210f), CornerRadius(3.5f))
                drawRoundRect(Color.White.copy(alpha = .35f), Offset(59f, 140f), Size(2f, 196f), CornerRadius(1f))
                drawRoundRect(Color.White.copy(alpha = .22f), Offset(130f, 136f), Size(3f, 204f), CornerRadius(1.5f))
            }

            if (pour < CAP_BACK_MS) drawPour(pour, surface)

            // Outline, base curve and neck ring.
            drawPath(bottle, Color.White.copy(alpha = .9f), style = Stroke(2f))
            drawPath(Path().apply {
                moveTo(39f, 346f); quadraticTo(42f, 363f, 60f, 363f); lineTo(120f, 363f); quadraticTo(138f, 363f, 141f, 346f)
            }, Color.White.copy(alpha = .6f), style = Stroke(2f))
            drawRoundRect(Color.White.copy(alpha = .8f), Offset(66f, 48f), Size(48f, 8f), CornerRadius(3f))
            // Steel cap: lifts off while water pours, then drops back on.
            val lift = capLift(pour)
            translate(lift * 22f, -lift * 44f) {
                rotate(lift * 18f, pivot = Offset(90f, 29f)) {
                    // Item 18, golden cap: the water goal 7 days straight.
                    drawRoundRect(if (goldCap) Brush.horizontalGradient(
                        0f to Color(0xFF8A6210), .22f to Color(0xFFFFF0B3), .45f to Color(0xFFD9A520), .75f to Color(0xFFFFE07A), 1f to Color(0xFF7A560C),
                        startX = 63f, endX = 117f,
                    ) else Brush.horizontalGradient(
                        0f to Color(0xFF4A4A4C), .22f to Color(0xFFF4F4F5), .45f to Color(0xFF9D9DA1), .75f to Color(0xFFE2E2E5), 1f to Color(0xFF454548),
                        startX = 63f, endX = 117f,
                    ), Offset(63f, 8f), Size(54f, 42f), CornerRadius(9f))
                    drawLine(Color(0xFF333333).copy(alpha = .35f), Offset(64f, 38f), Offset(116f, 38f), 1f)
                    drawLine(Color(0xFF333333).copy(alpha = .35f), Offset(64f, 43f), Offset(116f, 43f), 1f)
                }
            }

            // Branding at the top of the bottle: the T mark and TSUYOKU.
            withTransform({ translate(59.7f, 105f); scale(.3f, .3f, pivot = Offset.Zero) }) {
                drawPath(mark, Color.White, style = Stroke(16f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            withTransform({ scale(1f / s, 1f / s, pivot = Offset.Zero) }) {
                // Text is measured in screen pixels, so place it outside the viewBox scale.
                drawText(brand, topLeft = Offset(92f * s - brand.size.width / 2f, 171f * s - brand.size.height * 0.78f))
            }
        }
    }
}

/** Two wave layers, the dark-blue body, a thin light surface line and the rising bubbles. */
private fun DrawScope.drawWater(surface: Float, t: Float, nowMs: Long, tilt: Float, ampScale: Float, bubbles: Boolean = true) {
    // Sloshing tilts the whole surface about the bottle's centre line.
    fun y(x: Float, base: Float) = surface + base + tilt * (x - 90f)
    fun wave(amp: Float, base: Float, shift: Float): Path = Path().apply {
        val a = amp * ampScale
        moveTo(-80f + shift, y(-80f + shift, base))
        var x = -80f + shift
        while (x < 260f) {
            quadraticTo(x + 20f, y(x + 20f, base) - a, x + 40f, y(x + 40f, base))
            quadraticTo(x + 60f, y(x + 60f, base) + a, x + 80f, y(x + 80f, base))
            x += 80f
        }
        lineTo(x, 400f); lineTo(-80f + shift, 400f); close()
    }
    // The back layer drifts right over 3.4 s, the front one left over 2.6 s (mockup `wave`).
    val back = ((t / 3_400f) % 1f) * 80f - 80f
    val front = -((t / 2_600f) % 1f) * 80f
    // Back layer, a touch lighter so the waves read as two.
    drawPath(wave(7f, 0f, back), TsuyokuColors.WaterBackWave)
    // Body: just darker than the screen, #231BC4 to #150F86 over 260 units from the surface.
    drawPath(wave(5f, 2f, front), Brush.verticalGradient(listOf(TsuyokuColors.WaterTop, TsuyokuColors.WaterBottom), startY = surface, endY = surface + 260f))

    // Six bubbles from the bottom of the water to its surface (mockup: bubA / bubB, ease-in).
    val bottom = BOTTOM_Y
    val top = surface + 7f
    if (bubbles && bottom - top > 4f) {
        for (b in Bubbles) {
            val p = ((nowMs + b.offsetMs) % b.durationMs) / b.durationMs
            val eased = p * p // ease-in
            val x = b.x170 * (VIEW_W / 170f) + com.tsuyoku.ui.components.keyframe(p, if (b.wobbleA) WobbleA else WobbleB, LinearEasing) * (VIEW_W / 170f)
            // Each bubble stops under the surface where it is, also when the surface leans.
            val localTop = (top + tilt * (x - 90f)).coerceAtMost(bottom - 4f)
            val y = bottom - (bottom - localTop) * eased
            val alpha = when {
                p < 0.12f -> p / 0.12f
                p > 0.90f -> (1f - p) / 0.10f
                else -> 1f
            }
            val r = b.size / 2f * (VIEW_H / 352f)
            drawCircle(Color.White.copy(alpha = .22f * alpha), r, Offset(x, y))
            drawCircle(Color(0xFFE1E2FF).copy(alpha = .85f * alpha), r - .5f, Offset(x, y), style = Stroke(1f))
        }
    }

    // Thin light line on the front wave so the surface reads against the blue.
    val line = Path().apply {
        val a = 5f * ampScale
        var x = -80f + front
        moveTo(x, y(x, 2f))
        while (x < 260f) {
            quadraticTo(x + 20f, y(x + 20f, 2f) - a, x + 40f, y(x + 40f, 2f))
            quadraticTo(x + 60f, y(x + 60f, 2f) + a, x + 80f, y(x + 80f, 2f))
            x += 80f
        }
    }
    drawPath(line, TsuyokuColors.WaterSurface, style = Stroke(1.4f))
}

// Pour timeline (ms from the tap): cap lifts, stream falls, pours, tail falls, cap returns.
private const val STREAM_STARTS_MS = 250L
private const val STREAM_HITS_MS = 450L
private const val STREAM_ENDS_MS = 1_150L
private const val STREAM_GONE_MS = 1_350L
private const val CAP_BACK_MS = 1_700L

/** How far the cap is lifted (0 on, 1 fully off). */
private fun capLift(pour: Long): Float = when {
    pour < 0 || pour >= CAP_BACK_MS -> 0f
    pour < STREAM_STARTS_MS -> FastOutSlowInEasing.transform(pour / STREAM_STARTS_MS.toFloat())
    pour < STREAM_GONE_MS -> 1f
    else -> 1f - FastOutSlowInEasing.transform((pour - STREAM_GONE_MS) / (CAP_BACK_MS - STREAM_GONE_MS).toFloat())
}

/** The falling stream and a few splash drops where it lands. */
private fun DrawScope.drawPour(pour: Long, surface: Float) {
    val topStart = -20f
    if (pour in STREAM_STARTS_MS until STREAM_GONE_MS) {
        val fall = ((pour - STREAM_STARTS_MS) / (STREAM_HITS_MS - STREAM_STARTS_MS).toFloat()).coerceIn(0f, 1f)
        val tail = ((pour - STREAM_ENDS_MS) / (STREAM_GONE_MS - STREAM_ENDS_MS).toFloat()).coerceIn(0f, 1f)
        val top = topStart + (surface - topStart) * (tail * tail)
        val bottom = topStart + (surface - topStart) * (fall * fall)
        if (bottom > top) {
            val wobble = kotlin.math.sin(pour / 40.0).toFloat() * 0.6f
            drawRoundRect(
                Brush.verticalGradient(listOf(TsuyokuColors.WaterSurface, TsuyokuColors.WaterTop), startY = top, endY = bottom),
                topLeft = Offset(87f + wobble, top), size = Size(6f, bottom - top), cornerRadius = CornerRadius(3f),
            )
            drawLine(Color.White.copy(alpha = .55f), Offset(88.5f + wobble, top), Offset(88.5f + wobble, bottom), 1f)
        }
    }
    // Splash: drops fly up and fall back for 450 ms after the stream lands.
    val e = (pour - STREAM_HITS_MS) / 1000f
    if (e in 0f..0.45f) {
        for (i in 0 until 5) {
            val vx = (i - 2) * 22f
            val vy = -70f - (i % 2) * 25f
            val x = 90f + vx * e
            val yy = surface + vy * e + 0.5f * 420f * e * e
            if (yy <= surface + 2f) drawCircle(TsuyokuColors.WaterSurface.copy(alpha = 1f - e / 0.45f), 1.6f, Offset(x, yy))
        }
    }
}

/**
 * The surface's slosh as two damped springs: a tilt (slope across the bottle) and a vertical bob.
 * A pour kicks both; while the stream runs it keeps stirring; then they ring down and settle.
 * Item 9: the tilt spring rests at [step]'s target (level with gravity as the phone leans), and
 * moving the phone sideways pushes it, so the water lags, sloshes and settles.
 */
private class Slosh {
    var tilt by mutableFloatStateOf(0f)
        private set
    var bob by mutableFloatStateOf(0f)
        private set
    private var tiltV = 0f
    private var bobV = 0f
    var kicked = false
    private var side = 1f

    private var target = 0f

    /** 0 when still, up to about 1 just after a pour or a shake; used to make the waves livelier. */
    val energy: Float get() = (kotlin.math.abs(tilt - target) / 0.12f + kotlin.math.abs(bob) / 6f).coerceIn(0f, 1f)

    fun kick() {
        kicked = true
        side = -side
        tiltV += 0.9f * side
        bobV += 38f
    }

    fun step(dt: Float, pouring: Boolean, target: Float = 0f, sideways: Float = 0f) {
        if (dt <= 0f) return
        this.target = target
        val w1 = 2f * Math.PI.toFloat() * 1.3f
        val w2 = 2f * Math.PI.toFloat() * 2.1f
        val stir = if (pouring) kotlin.math.sin(System.nanoTime() / 9e7).toFloat() * 0.35f else 0f
        // A sideways push (m/s²) leaves the water behind: it piles up on the trailing side.
        val push = (sideways * 0.09f).coerceIn(-2.5f, 2.5f)
        tiltV += (-w1 * w1 * (tilt - target) - 2f * 0.11f * w1 * tiltV + stir + push) * dt
        tilt += tiltV * dt
        bobV += (-w2 * w2 * bob - 2f * 0.18f * w2 * bobV) * dt
        bob += bobV * dt
        tilt = tilt.coerceIn(target - 0.2f, target + 0.2f).coerceIn(-WaterTilt.MAX_SLOPE - 0.2f, WaterTilt.MAX_SLOPE + 0.2f)
    }
}

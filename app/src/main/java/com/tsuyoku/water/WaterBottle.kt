package com.tsuyoku.water

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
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
 * they move slower when the water is low. Animates only while the screen is resumed; still when
 * system animations are off.
 */
@Composable
fun WaterBottle(fraction: Float, contentDescription: String, modifier: Modifier = Modifier) {
    val reduce = rememberReduceMotion()
    val level by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(500, easing = LinearEasing), label = "level")
    var nowMs by remember { mutableLongStateOf(0L) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (!reduce) {
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val start = withFrameNanos { it }
                while (true) withFrameNanos { nowMs = (it - start) / 1_000_000 }
            }
        }
    }

    val bottle = remember { LogoPaths.path(BOTTLE) }
    val mark = remember { LogoPaths.path(LogoPaths.FULL) }
    val measurer = rememberTextMeasurer()
    val brand = remember(measurer) {
        measurer.measure("TSUYOKU", TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 4.sp, color = Color.White))
    }

    Canvas(modifier.aspectRatio(VIEW_W / VIEW_H).semantics { this.contentDescription = contentDescription }) {
        val s = size.width / VIEW_W
        withTransform({ scale(s, s, pivot = Offset.Zero) }) {
            val t = nowMs.toFloat()
            val surface = EMPTY_Y + (FULL_Y - EMPTY_Y) * level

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
                if (level > 0.001f) drawWater(surface, t, nowMs)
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

            // Outline, base curve and neck ring.
            drawPath(bottle, Color.White.copy(alpha = .9f), style = Stroke(2f))
            drawPath(Path().apply {
                moveTo(39f, 346f); quadraticTo(42f, 363f, 60f, 363f); lineTo(120f, 363f); quadraticTo(138f, 363f, 141f, 346f)
            }, Color.White.copy(alpha = .6f), style = Stroke(2f))
            drawRoundRect(Color.White.copy(alpha = .8f), Offset(66f, 48f), Size(48f, 8f), CornerRadius(3f))
            // Steel cap.
            drawRoundRect(Brush.horizontalGradient(
                0f to Color(0xFF4A4A4C), .22f to Color(0xFFF4F4F5), .45f to Color(0xFF9D9DA1), .75f to Color(0xFFE2E2E5), 1f to Color(0xFF454548),
                startX = 63f, endX = 117f,
            ), Offset(63f, 8f), Size(54f, 42f), CornerRadius(9f))
            drawLine(Color(0xFF333333).copy(alpha = .35f), Offset(64f, 38f), Offset(116f, 38f), 1f)
            drawLine(Color(0xFF333333).copy(alpha = .35f), Offset(64f, 43f), Offset(116f, 43f), 1f)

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
private fun DrawScope.drawWater(surface: Float, t: Float, nowMs: Long) {
    fun wave(amp: Float, base: Float, shift: Float): Path = Path().apply {
        moveTo(-80f + shift, surface + base)
        var x = -80f + shift
        while (x < 260f) {
            quadraticTo(x + 20f, surface + base - amp, x + 40f, surface + base)
            quadraticTo(x + 60f, surface + base + amp, x + 80f, surface + base)
            x += 80f
        }
        lineTo(x, 380f); lineTo(-80f + shift, 380f); close()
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
    if (bottom - top > 4f) {
        for (b in Bubbles) {
            val p = ((nowMs + b.offsetMs) % b.durationMs) / b.durationMs
            val eased = p * p // ease-in
            val y = bottom - (bottom - top) * eased
            val x = b.x170 * (VIEW_W / 170f) + com.tsuyoku.ui.components.keyframe(p, if (b.wobbleA) WobbleA else WobbleB, LinearEasing) * (VIEW_W / 170f)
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
    translate(front, 0f) {
        val line = Path().apply {
            moveTo(-80f, surface + 2f)
            var x = -80f
            while (x < 260f) {
                quadraticTo(x + 20f, surface - 3f, x + 40f, surface + 2f)
                quadraticTo(x + 60f, surface + 7f, x + 80f, surface + 2f)
                x += 80f
            }
        }
        drawPath(line, TsuyokuColors.WaterSurface, style = Stroke(1.4f))
    }
}

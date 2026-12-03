package com.tsuyoku.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay

/** The looped T, in a 200×200 box (drawn translated by (-1, 8), stroke 18, round caps). */
object LogoPaths {
    const val FULL = "M40 60H140C168 60 168 24 138 24C108 24 96 52 96 86V124C96 164 134 172 162 138"
    /** The top bar and loop: bounces on landing in the idle animation. */
    const val LID = "M40 60H140C168 60 168 24 138 24C108 24 96 52 96 86"
    const val STEM = "M96 86V124C96 164 134 172 162 138"

    fun path(d: String): Path = PathParser().parsePathString(d).toPath()
}

/** True when the phone's "Remove animations" setting is on (animator duration scale 0). */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** CSS `cubic-bezier(.45,0,.35,1)`, applied per keyframe segment like the mockups. */
internal val MockupEase: Easing = CubicBezierEasing(0.45f, 0f, 0.35f, 1f)

/** Interpolates [stops] (time 0..1 to value) at [t], easing each segment separately. */
internal fun keyframe(t: Float, stops: List<Pair<Float, Float>>, easing: Easing = MockupEase): Float {
    if (t <= stops.first().first) return stops.first().second
    for (i in 1 until stops.size) {
        val (t1, v1) = stops[i]
        if (t <= t1) {
            val (t0, v0) = stops[i - 1]
            val f = if (t1 > t0) easing.transform((t - t0) / (t1 - t0)) else 1f
            return v0 + (v1 - v0) * f
        }
    }
    return stops.last().second
}

// Idle animation keyframes from Reps.dc.html (hop, spin, lid), as fractions of the 6.6 s cycle.
private val HopY = listOf(0f to 0f, .0455f to 0f, .1136f to -10f, .1818f to 0f, .2061f to 0f, .2424f to 0f, .2803f to 0f, 1f to 0f)
private val HopSx = listOf(0f to 1f, .0455f to 1.14f, .1136f to .95f, .1818f to 1f, .2061f to 1.16f, .2424f to .95f, .2803f to 1f, 1f to 1f)
private val HopSy = listOf(0f to 1f, .0455f to .82f, .1136f to 1.06f, .1818f to 1f, .2061f to .82f, .2424f to 1.06f, .2803f to 1f, 1f to 1f)
private val Spin = listOf(0f to 0f, .0455f to 0f, .1818f to 360f, 1f to 360f)
private val Lid = listOf(0f to 0f, .1818f to 0f, .2152f to 14f, .2576f to -12f, .2955f to 5f, .3258f to 0f, 1f to 0f)

/**
 * The logo mark: white rounded square (corner 28% of the size) with the blue looped T.
 * When [animated], it crouches, jumps with a full spin, squashes on landing and the top line
 * bounces, then rests until the 6.6 s cycle repeats. Still when animations are turned off.
 */
@Composable
fun LogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    animated: Boolean = true,
    tile: Color = TsuyokuColors.White,
    ink: Color = TsuyokuColors.Blue,
) {
    val reduce = rememberReduceMotion()
    val cycle = remember { Animatable(0f) }
    if (animated && !reduce) {
        LaunchedEffect(Unit) {
            delay(1_000)
            while (true) {
                cycle.snapTo(0f)
                cycle.animateTo(1f, tween(6_600, easing = LinearEasing))
            }
        }
    }
    val lid = remember { LogoPaths.path(LogoPaths.LID) }
    val stem = remember { LogoPaths.path(LogoPaths.STEM) }
    val t = cycle.value
    Canvas(
        modifier
            .size(size)
            .semantics { contentDescription = "Tsuyoku" }
            .graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 1f)
                translationY = keyframe(t, HopY) * this.size.height / 32f
                scaleX = keyframe(t, HopSx)
                scaleY = keyframe(t, HopSy)
            },
    ) {
        val s = this.size.width / 200f
        rotate(keyframe(t, Spin), pivot = center) {
            drawRoundRect(tile, cornerRadius = CornerRadius(56f * s))
            withTransform({
                scale(s, s, pivot = Offset.Zero)
                translate(-1f, 8f)
            }) {
                val stroke = Stroke(18f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(stem, ink, style = stroke)
                translate(0f, keyframe(t, Lid)) { drawPath(lid, ink, style = stroke) }
            }
        }
    }
}

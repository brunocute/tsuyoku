package com.tsuyoku.ui.intro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.tsuyoku.ui.components.LogoPaths
import com.tsuyoku.ui.components.keyframe
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

// Intro.dc.html runs a 9 s loop on a 390×844 artboard. The one-shot intro plays its first 88%
// (draw, switch, settle, tile), compressed to [PLAY_MS], holds briefly, then fades out.
private const val PLAY_MS = 4_600
private const val END_P = 0.88f
private const val HOLD_MS = 300L
private const val FADE_MS = 380

/** `cubic-bezier(.65,0,.2,1)`, the mockup's timing function, applied per keyframe segment. */
private val IntroEase = CubicBezierEasing(0.65f, 0f, 0.2f, 1f)

private val Knob = Color(0xFF0E1C52)

/** A stroked path whose visible length can be drawn from 0 to 1 across all its sub-paths. */
private class Trace(d: String) {
    val path: Path = LogoPaths.path(d)
    private val lengths: List<Float>
    val total: Float

    init {
        val measure = android.graphics.PathMeasure(path.asAndroidPath(), false)
        val list = mutableListOf<Float>()
        do list += measure.length while (measure.nextContour())
        lengths = list
        total = list.sum()
    }

    /** The first [fraction] of the path's total length, like an SVG stroke-dashoffset. */
    fun partial(fraction: Float): Path {
        if (fraction >= 1f) return path
        val out = android.graphics.Path()
        var remaining = total * fraction.coerceAtLeast(0f)
        val measure = android.graphics.PathMeasure(path.asAndroidPath(), false)
        var i = 0
        do {
            val len = lengths[i++]
            if (remaining <= 0f) break
            measure.getSegment(0f, minOf(len, remaining), out, true)
            remaining -= len
        } while (measure.nextContour())
        return out.asComposePath()
    }
}

/** One letter of TSUYOKU: its path, where it sits, and when it draws (fractions of the loop). */
private class Letter(d: String, val x: Float, val from: Float, val to: Float, val shift: Float) {
    val trace = Trace(d)
}

private val Letters by lazy {
    listOf(
        Letter("M0 0H28M14 0V40", 52f, .160f, .240f, -12f),
        Letter("M27 6C22-2 1-2 1 10C1 22 27 18 27 30C27 42 6 42 1 34", 93f, .195f, .275f, -12f),
        Letter("M0 0V26C0 45 28 45 28 26V0", 134f, .230f, .310f, -12f),
        Letter("M0 0L14 20L28 0M14 20V40", 175f, .265f, .345f, -12f),
        Letter("M20 0C31 0 40 9 40 20S31 40 20 40S0 31 0 20S9 0 20 0Z", 216f, .300f, .380f, 0f),
        Letter("M0 0V40M27 0L0 23M9 16L28 40", 269f, .335f, .415f, 12f),
        Letter("M0 0V26C0 45 28 45 28 26V0", 310f, .370f, .450f, 12f),
    )
}
private const val O_INDEX = 4

private fun k(p: Float, vararg stops: Pair<Float, Float>) = keyframe(p, stops.toList(), IntroEase)

/**
 * The launch intro from Intro.dc.html: a white line draws the looped T, then TSUYOKU letter by
 * letter; the O stretches into a switch whose knob slides across, then becomes the O again; the
 * T shrinks left and the name right, they settle side by side and the white tile appears behind
 * the T. About 5 s; a tap skips it; then it fades away to reveal the app.
 */
@Composable
fun IntroScreen(onReveal: () -> Unit, onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val mark = remember { Trace(LogoPaths.FULL) }

    suspend fun finish() {
        // The app starts composing underneath as the intro fades, so its own entrance plays.
        onReveal()
        fade.animateTo(0f, tween(FADE_MS))
        onFinished()
    }
    LaunchedEffect(Unit) {
        progress.animateTo(END_P, tween(PLAY_MS, easing = LinearEasing))
        kotlinx.coroutines.delay(HOLD_MS)
        finish()
    }

    Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(TsuyokuColors.Blue)
            .semantics { contentDescription = "Tsuyoku" }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                scope.launch {
                    progress.stop()
                    finish()
                }
            },
    ) {
        val s = minOf(size.width / 390f, size.height / 844f)
        val dx = (size.width - 390f * s) / 2f
        val dy = (size.height - 844f * s) / 2f
        withTransform({
            translate(dx, dy)
            scale(s, s, pivot = Offset.Zero)
        }) { drawIntro(progress.value, mark) }
    }
}

/** Applies a CSS `translate(tx,ty) scale(sc)` with the given transform-origin, then draws. */
private inline fun DrawScope.cssTransform(ox: Float, oy: Float, tx: Float, ty: Float, sc: Float, block: DrawScope.() -> Unit) {
    withTransform({
        translate(ox + tx, oy + ty)
        scale(sc, sc, pivot = Offset.Zero)
        translate(-ox, -oy)
    }, block)
}

private fun DrawScope.drawIntro(p: Float, mark: Trace) {
    val white = Color.White

    // Tile behind the mark (scales in at 81-86%).
    val tileScale = k(p, 0f to .6f, .81f to .6f, .86f to 1f, 1f to 1f)
    val tileAlpha = k(p, 0f to 0f, .81f to 0f, .86f to 1f, 1f to 1f)
    if (tileAlpha > 0f) {
        cssTransform(102f, 422f, 0f, 0f, tileScale) {
            drawRoundRect(white.copy(alpha = tileAlpha), Offset(74f, 394f), Size(56f, 56f), CornerRadius(16f))
        }
    }

    // The looped T: draws during 0-17%, then shrinks left and drops into the tile; turns blue.
    val mkX = k(p, 0f to 0f, .69f to 0f, .76f to -94f, 1f to -94f)
    val mkY = k(p, 0f to 0f, .76f to 0f, .82f to 68f, 1f to 68f)
    val mkS = k(p, 0f to 1f, .69f to 1f, .76f to .28f, 1f to .28f)
    val markDraw = k(p, 0f to 0f, .01f to 0f, .17f to 1f, 1f to 1f)
    val markAlpha = k(p, 0f to 0f, .01f to 0f, .015f to 1f, 1f to 1f)
    val inkT = k(p, 0f to 0f, .81f to 0f, .86f to 1f, 1f to 1f)
    val markColor = androidx.compose.ui.graphics.lerp(white, TsuyokuColors.Blue, inkT)
    val markWidth = 14f + 4f * inkT
    cssTransform(196f, 354f, mkX, mkY, mkS) {
        withTransform({ translate(95f, 262f) }) {
            if (markAlpha > 0f && markDraw > 0f) {
                drawPath(mark.partial(markDraw), markColor.copy(alpha = markAlpha), style = Stroke(markWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

    // TSUYOKU: each letter draws in turn; neighbours of the O step aside for the switch.
    val nmX = k(p, 0f to 0f, .69f to 0f, .76f to 35f, 1f to 35f)
    val nmY = k(p, 0f to 0f, .76f to 0f, .82f to -68f, 1f to -68f)
    val nmS = k(p, 0f to 1f, .69f to 1f, .76f to .6f, 1f to .6f)
    val aside = k(p, 0f to 0f, .47f to 0f, .53f to 1f, .62f to 1f, .67f to 0f, 1f to 0f)
    cssTransform(195f, 490f, nmX, nmY, nmS) {
        Letters.forEachIndexed { i, letter ->
            val draw = k(p, 0f to 0f, letter.from to 0f, letter.to to 1f, 1f to 1f)
            var alpha = k(p, 0f to 0f, letter.from to 0f, letter.from + .005f to 1f, 1f to 1f)
            // The O hides while it is the switch (47-67%).
            if (i == O_INDEX && p > .469f && p < .674f) alpha = 0f
            if (alpha <= 0f || draw <= 0f) return@forEachIndexed
            withTransform({ translate(letter.x + letter.shift * aside, 470f) }) {
                drawPath(letter.trace.partial(draw), white.copy(alpha = alpha), style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

    // The switch: the O's circle stretches into a pill, fills dark then white, and returns.
    if (p > .468f && p < .675f) {
        val left = k(p, 0f to 213.5f, .47f to 213.5f, .53f to 206f, .60f to 206f, .672f to 213.5f, 1f to 213.5f)
        val top = k(p, 0f to 467.5f, .47f to 467.5f, .53f to 474f, .60f to 474f, .672f to 467.5f, 1f to 467.5f)
        val w = k(p, 0f to 45f, .47f to 45f, .53f to 60f, .60f to 60f, .672f to 45f, 1f to 45f)
        val h = k(p, 0f to 45f, .47f to 45f, .53f to 32f, .60f to 32f, .672f to 45f, 1f to 45f)
        val dark = k(p, 0f to 0f, .47f to 0f, .53f to 1f, .56f to 1f, .60f to 0f, 1f to 0f)
        val light = k(p, 0f to 0f, .56f to 0f, .60f to 1f, .62f to 1f, .672f to 0f, 1f to 0f)
        val r = CornerRadius(minOf(w, h) / 2f)
        if (dark > 0f) drawRoundRect(Knob.copy(alpha = dark), Offset(left, top), Size(w, h), r)
        if (light > 0f) drawRoundRect(white.copy(alpha = light), Offset(left, top), Size(w, h), r)
        drawRoundRect(white, Offset(left + 2.5f, top + 2.5f), Size(w - 5f, h - 5f), CornerRadius(maxOf(0f, minOf(w, h) / 2f - 2.5f)), style = Stroke(5f))

        // Knob: grows in on the left, slides right turning blue, then shrinks away.
        val kSize = k(p, 0f to 0f, .48f to 0f, .53f to 18f, .62f to 18f, .66f to 0f, 1f to 0f)
        val kLeft = k(p, 0f to 236f, .48f to 236f, .53f to 213f, .56f to 213f, .60f to 241f, .62f to 241f, .66f to 236f, 1f to 236f)
        val kTop = k(p, 0f to 490f, .48f to 490f, .53f to 481f, .62f to 481f, .66f to 490f, 1f to 490f)
        val kBlue = k(p, 0f to 0f, .56f to 0f, .60f to 1f, 1f to 1f)
        if (kSize > 0.2f) {
            drawCircle(
                androidx.compose.ui.graphics.lerp(white, TsuyokuColors.Blue, kBlue),
                radius = kSize / 2f,
                center = Offset(kLeft + kSize / 2f, kTop + kSize / 2f),
            )
        }
    }
}

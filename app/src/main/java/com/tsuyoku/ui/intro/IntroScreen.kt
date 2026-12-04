package com.tsuyoku.ui.intro

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.tsuyoku.ui.components.LogoPaths
import com.tsuyoku.ui.components.keyframe
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max

// Intro.dc.html runs on a 9 s timeline on a 390×844 artboard; times here are fractions of it.
private const val LOOP_MS = 9_000f
/** The zoom into the O runs from 68% (6.12 s) to 78% (7.02 s); the intro ends at 7.08 s. */
private const val ZOOM_FROM = 0.68f
private const val ZOOM_TO = 0.78f
private const val END_MS = 7_080L
/** The drawing part plays at 60% of the mockup's time (the intro felt too slow). */
private const val SPEED = 0.6f

/** `cubic-bezier(.65,0,.2,1)` for drawing and the switch; `(.7,0,.25,1)` for the zoom. */
private val DrawEase = CubicBezierEasing(0.65f, 0f, 0.2f, 1f)
private val ZoomEase = CubicBezierEasing(0.7f, 0f, 0.25f, 1f)

private val SwitchDark = Color(0xFF14105A)
/** The O's centre on the artboard: the zoom and the reveal both happen around it. */
private const val OX = 236f
private const val OY = 490f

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

/** One letter of TSUYOKU: its path, where it sits, when it draws, and which way it steps aside. */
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

private fun k(p: Float, vararg stops: Pair<Float, Float>) = keyframe(p, stops.toList(), DrawEase)

/** 0 before the zoom, 1 once it has finished, eased like the mockup. */
private fun zoomProgress(p: Float) = ZoomEase.transform(((p - ZOOM_FROM) / (ZOOM_TO - ZOOM_FROM)).coerceIn(0f, 1f))

/** How the artboard maps onto this screen: scale, then offset so it sits centred. */
private data class Fit(val s: Float, val dx: Float, val dy: Float) {
    val ox get() = dx + OX * s
    val oy get() = dy + OY * s
}

private fun fit(size: Size): Fit {
    val s = minOf(size.width / 390f, size.height / 844f)
    return Fit(s, (size.width - 390f * s) / 2f, (size.height - 844f * s) / 2f)
}

/**
 * The launch intro from Intro.dc.html, around [content] (Setup on first launch, otherwise the
 * app). A white line draws the looped T, then TSUYOKU letter by letter; the O stretches into a
 * switch whose track turns lime, then becomes the O again; then the drawing zooms 34× into the
 * O while [content] appears through a circle growing out of it, scaling up from 0.55. A tap
 * skips straight to the zoom. With [play] false, [content] is shown at once.
 *
 * So the zoom is always seen, even on a slow first frame: [content] is composed and drawn
 * (clipped to an invisible circle) from the very first frame, the zoom only starts once it has
 * drawn, the timeline runs on the frame clock and during the zoom each frame advances it at most
 * 50 ms (a long frame slows the zoom down instead of skipping it), and progress is only read in the draw and
 * layer phases, so nothing recomposes while it plays. [content] keeps its place in the tree, so
 * it isn't recreated when the intro ends.
 */
@Composable
fun IntroHost(play: Boolean, content: @Composable () -> Unit) {
    var done by rememberSaveable { mutableStateOf(!play) }
    val progress = remember { mutableFloatStateOf(if (play) 0f else 1f) }
    val contentDrawn = remember { mutableStateOf(false) }
    val skip = remember { mutableStateOf(false) }
    val mark = remember { Trace(LogoPaths.FULL) }

    LaunchedEffect(Unit) {
        if (done) return@LaunchedEffect
        var last = withFrameNanos { it }
        /** [maxStepMs] caps how far one frame can move the timeline (a long frame slows it instead). */
        suspend fun runTo(target: Float, durationMs: Float, maxStepMs: Float) {
            val from = progress.floatValue
            var t = 0f
            while (t < durationMs) {
                val now = withFrameNanos { it }
                t += ((now - last) / 1_000_000f).coerceAtMost(maxStepMs)
                last = now
                if (skip.value && target == ZOOM_FROM) break
                progress.floatValue = from + (target - from) * (t / durationMs).coerceAtMost(1f)
            }
            progress.floatValue = target
        }
        // Let the first frames after launch pass (they're slow), so the first stroke doesn't jump.
        repeat(3) { withFrameNanos { } }
        last = withFrameNanos { it }
        // Drawing the T, the word and the switch: the mockup's 6.12 s played 40% faster (3.7 s).
        // A long frame slows the timeline (step capped at 34 ms) instead of skipping a stroke.
        runTo(ZOOM_FROM, (ZOOM_FROM - progress.floatValue) * LOOP_MS * SPEED, maxStepMs = 34f)
        // Wait until the app behind has really drawn, then give it a frame to settle.
        snapshotFlow { contentDrawn.value }.first { it }
        last = withFrameNanos { it }
        // The zoom through the O (0.9 s, never skipped).
        runTo(ZOOM_TO, (ZOOM_TO - ZOOM_FROM) * LOOP_MS * 0.8f, maxStepMs = 50f)
        delay(END_MS - (ZOOM_TO * LOOP_MS).toLong())
        done = true
    }

    Box(Modifier.fillMaxSize()) {
        if (!done) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Tsuyoku" }) {
                val p = progress.floatValue
                drawRect(TsuyokuColors.Blue)
                val f = fit(size)
                val z = 1f + 33f * zoomProgress(p)
                withTransform({
                    translate(f.ox, f.oy)
                    scale(z, z, pivot = Offset.Zero)
                    translate(-f.ox, -f.oy)
                    translate(f.dx, f.dy)
                    scale(f.s, f.s, pivot = Offset.Zero)
                }) { drawIntro(p, mark) }
            }
        }
        // The app, always composed here; during the intro it shows only through the growing circle.
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (done) Modifier else Modifier
                        .drawWithContent {
                            val p = progress.floatValue
                            val zp = zoomProgress(p)
                            // Before the zoom the circle has no size: drawn (so it's ready) but invisible.
                            val holeAlpha = ((p - ZOOM_FROM) / 0.02f).coerceIn(0f, 1f)
                            val f = fit(size)
                            val cover = max(
                                max(hypot(f.ox, f.oy), hypot(size.width - f.ox, f.oy)),
                                max(hypot(f.ox, size.height - f.oy), hypot(size.width - f.ox, size.height - f.oy)),
                            )
                            val r = if (holeAlpha <= 0f) 0.01f else 17f * f.s + (cover - 17f * f.s) * zp
                            val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(f.ox, f.oy), r)) }
                            clipPath(circle) { this@drawWithContent.drawContent() }
                            if (!contentDrawn.value) contentDrawn.value = true
                        }
                        .graphicsLayer {
                            val p = progress.floatValue
                            val f = fit(size)
                            val sc = 0.55f + 0.45f * zoomProgress(p)
                            scaleX = sc
                            scaleY = sc
                            alpha = ((p - ZOOM_FROM) / 0.02f).coerceIn(0f, 1f).coerceAtLeast(0.01f)
                            transformOrigin = TransformOrigin(f.ox / size.width, f.oy / size.height)
                        },
                ),
        ) { content() }
        if (!done) {
            // On top during the intro: the app underneath can't be touched yet; a tap skips to the zoom.
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { skip.value = true },
            )
        }
    }
}

private fun DrawScope.drawIntro(p: Float, mark: Trace) {
    val white = Color.White

    // The looped T draws during 1-17% (0.1-1.5 s).
    val markDraw = k(p, 0f to 0f, .01f to 0f, .17f to 1f, 1f to 1f)
    val markAlpha = k(p, 0f to 0f, .01f to 0f, .015f to 1f, 1f to 1f)
    withTransform({ translate(95f, 262f) }) {
        if (markAlpha > 0f && markDraw > 0f) {
            drawPath(mark.partial(markDraw), white.copy(alpha = markAlpha), style = Stroke(14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    // TSUYOKU, letter by letter (16-45%); neighbours of the O step 12 aside for the switch.
    val aside = k(p, 0f to 0f, .47f to 0f, .53f to 1f, .62f to 1f, .67f to 0f, 1f to 0f)
    Letters.forEachIndexed { i, letter ->
        val draw = k(p, 0f to 0f, letter.from to 0f, letter.to to 1f, 1f to 1f)
        var alpha = k(p, 0f to 0f, letter.from to 0f, letter.from + .005f to 1f, 1f to 1f)
        if (i == O_INDEX && p > .469f && p < .674f) alpha = 0f
        if (alpha <= 0f || draw <= 0f) return@forEachIndexed
        withTransform({ translate(letter.x + letter.shift * aside, 470f) }) {
            drawPath(letter.trace.partial(draw), white.copy(alpha = alpha), style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    // The switch (47-67%, 4.2-6.1 s): the O stretches into a pill, dark then lime, and back.
    if (p > .468f && p < .675f) {
        val left = k(p, 0f to 213.5f, .47f to 213.5f, .53f to 206f, .60f to 206f, .672f to 213.5f, 1f to 213.5f)
        val top = k(p, 0f to 467.5f, .47f to 467.5f, .53f to 474f, .60f to 474f, .672f to 467.5f, 1f to 467.5f)
        val w = k(p, 0f to 45f, .47f to 45f, .53f to 60f, .60f to 60f, .672f to 45f, 1f to 45f)
        val h = k(p, 0f to 45f, .47f to 45f, .53f to 32f, .60f to 32f, .672f to 45f, 1f to 45f)
        val dark = k(p, 0f to 0f, .47f to 0f, .53f to 1f, .56f to 1f, .60f to 0f, 1f to 0f)
        val lime = k(p, 0f to 0f, .56f to 0f, .60f to 1f, .62f to 1f, .672f to 0f, 1f to 0f)
        val r = CornerRadius(minOf(w, h) / 2f)
        if (dark > 0f) drawRoundRect(SwitchDark.copy(alpha = dark), Offset(left, top), Size(w, h), r)
        if (lime > 0f) drawRoundRect(TsuyokuColors.Lime.copy(alpha = lime), Offset(left, top), Size(w, h), r)
        drawRoundRect(white, Offset(left + 2.5f, top + 2.5f), Size(w - 5f, h - 5f), CornerRadius(maxOf(0f, minOf(w, h) / 2f - 2.5f)), style = Stroke(5f))

        // Knob: grows in on the left, slides right turning blue, then shrinks away.
        val kSize = k(p, 0f to 0f, .48f to 0f, .53f to 18f, .62f to 18f, .66f to 0f, 1f to 0f)
        val kLeft = k(p, 0f to 236f, .48f to 236f, .53f to 213f, .56f to 213f, .60f to 241f, .62f to 241f, .66f to 236f, 1f to 236f)
        val kTop = k(p, 0f to 490f, .48f to 490f, .53f to 481f, .62f to 481f, .66f to 490f, 1f to 490f)
        val kBlue = k(p, 0f to 0f, .56f to 0f, .60f to 1f, 1f to 1f)
        if (kSize > 0.2f) {
            drawCircle(lerp(white, TsuyokuColors.Blue, kBlue), radius = kSize / 2f, center = Offset(kLeft + kSize / 2f, kTop + kSize / 2f))
        }
    }
}

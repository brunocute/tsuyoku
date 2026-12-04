package com.tsuyoku.exercise

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.ui.theme.TsuyokuColors

/** A stick figure in a unit box: limbs as joint chains, plus the head and any bar or floor line. */
private class Figure(
    val wide: Boolean,
    val chains: List<List<Offset>>,
    val head: Offset,
    val headR: Float,
    val props: List<Pair<Offset, Offset>> = emptyList(),
)

private fun o(x: Float, y: Float) = Offset(x, y)

/** The start position for each camera exercise, as the outline the person should match. */
private fun figureFor(type: ExerciseType): Figure = when (type) {
    ExerciseType.PUSH_UP -> Figure(
        wide = true,
        chains = listOf(
            listOf(o(.2f, .42f), o(.56f, .48f), o(.73f, .52f), o(.9f, .56f)),
            listOf(o(.2f, .42f), o(.2f, .61f), o(.2f, .8f)),
        ),
        head = o(.12f, .38f), headR = .06f, props = listOf(o(.04f, .82f) to o(.96f, .82f)),
    )
    ExerciseType.PLANK -> Figure(
        wide = true,
        chains = listOf(
            listOf(o(.22f, .5f), o(.56f, .56f), o(.73f, .6f), o(.9f, .66f)),
            listOf(o(.22f, .5f), o(.22f, .78f), o(.34f, .78f)),
        ),
        head = o(.14f, .46f), headR = .06f, props = listOf(o(.04f, .8f) to o(.96f, .8f)),
    )
    ExerciseType.SIT_UP, ExerciseType.GLUTE_BRIDGE -> Figure(
        wide = true,
        chains = listOf(
            listOf(o(.22f, .72f), o(.5f, .74f), o(.66f, .5f), o(.8f, .74f)),
            listOf(o(.22f, .72f), o(.32f, .66f), o(.42f, .7f)),
        ),
        head = o(.13f, .7f), headR = .06f, props = listOf(o(.04f, .78f) to o(.96f, .78f)),
    )
    ExerciseType.PULL_UP, ExerciseType.MUSCLE_UP -> Figure(
        wide = false,
        chains = listOf(
            listOf(o(.33f, .08f), o(.36f, .2f), o(.4f, .32f), o(.6f, .32f), o(.64f, .2f), o(.67f, .08f)),
            listOf(o(.5f, .32f), o(.5f, .62f)),
            listOf(o(.5f, .62f), o(.46f, .78f), o(.46f, .95f)),
            listOf(o(.5f, .62f), o(.54f, .78f), o(.54f, .95f)),
        ),
        head = o(.5f, .25f), headR = .06f, props = listOf(o(.15f, .08f) to o(.85f, .08f)),
    )
    ExerciseType.DIP -> Figure(
        wide = false,
        chains = listOf(
            listOf(o(.5f, .3f), o(.5f, .43f), o(.5f, .55f)),
            listOf(o(.5f, .3f), o(.5f, .62f), o(.47f, .78f), o(.5f, .95f)),
        ),
        head = o(.5f, .19f), headR = .07f, props = listOf(o(.3f, .55f) to o(.7f, .55f)),
    )
    ExerciseType.WALL_SIT -> Figure(
        wide = false,
        chains = listOf(
            listOf(o(.35f, .3f), o(.35f, .58f), o(.62f, .58f), o(.62f, .9f)),
            listOf(o(.35f, .3f), o(.4f, .45f), o(.46f, .55f)),
        ),
        head = o(.35f, .19f), headR = .07f, props = listOf(o(.28f, .05f) to o(.28f, .92f)),
    )
    ExerciseType.SQUAT, ExerciseType.LUNGE -> Figure(
        wide = false,
        chains = listOf(
            listOf(o(.5f, .24f), o(.5f, .52f), o(.51f, .72f), o(.5f, .92f), o(.58f, .92f)),
            listOf(o(.5f, .24f), o(.52f, .38f), o(.53f, .5f)),
        ),
        head = o(.5f, .13f), headR = .07f,
    )
    else -> Figure( // standing, facing the camera (jumping jacks, high knees, auto-detect)
        wide = false,
        chains = listOf(
            listOf(o(.37f, .5f), o(.38f, .37f), o(.41f, .24f), o(.59f, .24f), o(.62f, .37f), o(.63f, .5f)),
            listOf(o(.5f, .24f), o(.5f, .52f)),
            listOf(o(.5f, .52f), o(.45f, .72f), o(.45f, .92f)),
            listOf(o(.5f, .52f), o(.55f, .72f), o(.55f, .92f)),
        ),
        head = o(.5f, .13f), headR = .07f,
    )
}

/**
 * Setup step over the camera while the counter waits for the start position: the outline of
 * the start pose inside a dashed frame that fills with lime as the pose is held (about a
 * second). The tracker's status line, on the card, says exactly what's wrong in plain words.
 * Fades away once counting is armed.
 */
@Composable
fun StartGuide(type: ExerciseType, progress: Float?, mirrored: Boolean, modifier: Modifier = Modifier) {
    val visible by animateFloatAsState(if (progress != null) 1f else 0f, tween(if (progress != null) 200 else 450), label = "guide")
    if (visible <= 0.01f) return
    val shown by animateFloatAsState(progress ?: 1f, tween(90), label = "hold")
    val figure = figureFor(type)
    Box(modifier.fillMaxSize().graphicsLayer { alpha = visible }.semantics {
        contentDescription = "Get into the start position shown and hold still for a second"
    }) {
        Canvas(Modifier.fillMaxSize()) {
            // Between the debug panel (top left) and the counter card (bottom).
            val area = Rect(size.width * .06f, size.height * .33f, size.width * .94f, size.height * .6f)
            val aspect = if (figure.wide) 1.9f else 0.6f
            val w = minOf(area.width, area.height * aspect)
            val h = w / aspect
            val box = Rect(Offset(area.center.x - w / 2, area.center.y - h / 2), Size(w, h))
            val holding = (progress ?: 0f) > 0f
            val ink = if (holding) TsuyokuColors.Lime else Color.White
            drawFrame(box, shown)
            drawFigure(figure, box, ink.copy(alpha = if (holding) 0.95f else 0.8f), mirrored)
            drawContext.canvas.nativeCanvas.drawText(
                if (holding) "Hold still…" else "Match this position and hold still",
                box.center.x, box.top - 12.dp.toPx(), labelPaint(16.sp.toPx()),
            )
        }
    }
}

private fun labelPaint(px: Float) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.WHITE
    textSize = px
    textAlign = android.graphics.Paint.Align.CENTER
    typeface = android.graphics.Typeface.DEFAULT_BOLD
    setShadowLayer(px * 0.35f, 0f, 0f, android.graphics.Color.argb(200, 0, 0, 0))
}

/** Dark halo under every stroke so the guide reads on bright and dark camera scenes alike. */
private val Halo = Color.Black.copy(alpha = 0.4f)

private fun DrawScope.drawFrame(box: Rect, progress: Float) {
    val r = 22f * density
    val path = Path().apply { addRoundRect(RoundRect(box, CornerRadius(r, r))) }
    val dash = PathEffect.dashPathEffect(floatArrayOf(14f * density, 10f * density))
    drawPath(path, Halo, style = Stroke(6f * density, pathEffect = dash))
    drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(2.5f * density, pathEffect = dash))
    if (progress > 0f) {
        val measure = PathMeasure().apply { setPath(path, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), part, true)
        drawPath(part, TsuyokuColors.Lime, style = Stroke(5f * density, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawFigure(f: Figure, box: Rect, color: Color, mirrored: Boolean) {
    fun map(p: Offset): Offset {
        val x = if (mirrored) 1f - p.x else p.x
        return Offset(box.left + x * box.width, box.top + p.y * box.height)
    }
    val unit = minOf(box.width, box.height)
    val stroke = maxOf(5f * density, unit * 0.035f)
    val halo = stroke + 5f * density
    for ((a, b) in f.props) {
        drawLine(Halo, map(a), map(b), strokeWidth = stroke * 0.6f + 4f * density, cap = StrokeCap.Round)
        drawLine(color.copy(alpha = color.alpha * 0.7f), map(a), map(b), strokeWidth = stroke * 0.6f, cap = StrokeCap.Round)
    }
    val join = androidx.compose.ui.graphics.StrokeJoin.Round
    for (chain in f.chains) {
        val path = Path()
        chain.forEachIndexed { i, p -> val m = map(p); if (i == 0) path.moveTo(m.x, m.y) else path.lineTo(m.x, m.y) }
        drawPath(path, Halo, style = Stroke(halo, cap = StrokeCap.Round, join = join))
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = join))
    }
    val headR = f.headR * box.height
    drawCircle(Halo, radius = headR, center = map(f.head), style = Stroke(halo))
    drawCircle(color, radius = headR, center = map(f.head), style = Stroke(stroke))
}

/** "Ready" over the camera when counting is armed. [flash] runs 1 → 0. */
@Composable
fun ReadyFlash(flash: Float, modifier: Modifier = Modifier) {
    if (flash <= 0.01f) return
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            "Ready",
            color = TsuyokuColors.Lime,
            fontSize = 64.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.graphicsLayer {
                alpha = (flash * 1.6f).coerceAtMost(1f)
                val s = 0.85f + 0.15f * (1f - flash).coerceAtMost(1f)
                scaleX = s; scaleY = s
                translationY = -size.height * 1.5f
            },
        )
    }
}

/** A short chime for "Ready" (alongside the spoken word), on the media volume. */
object ReadyChime {
    fun play() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 160)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tone.release() }, 400)
        }
    }
}

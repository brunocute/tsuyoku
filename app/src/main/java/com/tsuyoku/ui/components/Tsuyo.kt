package com.tsuyoku.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Tsuyo's four moods (item 29), shown only by the eyes. */
enum class TsuyoMood(val label: String) { READY("ready"), FOCUSED("focused"), CHEERING("cheering"), RESTING("resting") }

/**
 * Tsuyo (from tsuyoi, strong), drawn from design/Mascot.dc.html: a lime rounded-square body,
 * pointed ears with royal blue tips, two dark eyes, the logo's loop t as a tail and four short legs
 * (the far leg of each pair darker), in three-quarter view facing right. No mouth, cheeks or
 * stripes. Slow breathing, an occasional blink and, with idle, a calm idle moment now and then;
 * still with "remove animations". Mood changes crossfade the eyes.
 */
@Composable
fun Tsuyo(mood: TsuyoMood, modifier: Modifier = Modifier, width: Dp = 64.dp, still: Boolean = false, idle: Boolean = false) {
    val reduce = rememberReduceMotion() || still
    // [idle]: every 25-45 s a calm idle moment from TsuyoActs (motion and eyes only, in place, no
    // effects or sound). Never with "remove animations".
    var idleAct by remember { mutableStateOf<TsuyoAct?>(null) }
    val idleT = remember { Animatable(0f) }
    if (idle && !reduce) LaunchedEffect(Unit) {
        val rnd = kotlin.random.Random(System.nanoTime())
        while (true) {
            kotlinx.coroutines.delay(25_000L + rnd.nextLong(20_000L))
            val a = TsuyoActs.pick(TsuyoTrigger.IDLE, TsuyoSituation(), rnd, idleAct?.id) ?: continue
            idleAct = a
            idleT.snapTo(0f)
            idleT.animateTo(1f, tween(a.ms, easing = LinearEasing))
            idleAct = null
        }
    }
    // Breathing: scale(1.012, 0.988) about the feet, 4 s ease in and out (the mockup's "calm").
    val loop = rememberInfiniteTransition(label = "tsuyo")
    val breath by loop.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
    )
    // Blink: open for 93% of 5 s, shut to 12% at 96%, open again at 100%.
    val blink by loop.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes { durationMillis = 5_000; 1f at 4_650 using LinearEasing; 0.12f at 4_800 using LinearEasing; 1f at 5_000 }),
        label = "blink",
    )
    var shown by remember { mutableStateOf(mood) }
    var previous by remember { mutableStateOf<TsuyoMood?>(null) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(mood) {
        if (mood == shown) return@LaunchedEffect
        previous = shown
        shown = mood
        if (reduce) { fade.snapTo(1f); previous = null; return@LaunchedEffect }
        fade.snapTo(0f)
        fade.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        previous = null
    }
    // Tsuyo is 168 x 108 units (the mockup's viewBox); [width] sets the size.
    Canvas(modifier.size(width, width * (TsuyoArt.VIEW_H / TsuyoArt.VIEW_W)).semantics { contentDescription = "Tsuyo, ${shown.label}" }) {
        val b = if (reduce) 0f else breath
        val k = if (reduce) 1f else blink
        val a = idleAct
        if (a == null) drawTsuyo(shown, previous, fade.value, b, k)
        else drawTsuyo(shown, previous, fade.value, b, k, pose = TsuyoPose.of(a.motion, idleT.value), eyeStyle = a.eyes)
    }
}

object TsuyoArt {
    val Lime = Color(0xFFD4FF4F)
    val LimeFar = Color(0xFFA9D62B)
    val Royal = Color(0xFF2F27E0)
    val Ink = Color(0xFF12103A)
    const val VIEW_W = 168f
    const val VIEW_H = 108f
}

/** Draws Tsuyo in the mockup's own units (viewBox -22 0 168 108, mirrored to face right). */
fun DrawScope.drawTsuyo(
    mood: TsuyoMood, previous: TsuyoMood? = null, fade: Float = 1f, breath: Float = 0f, blink: Float = 1f,
    lime: Color = TsuyoArt.Lime, limeFar: Color = TsuyoArt.LimeFar, tips: Color = TsuyoArt.Royal, ink: Color = TsuyoArt.Ink,
    pose: TsuyoPose = TsuyoPose.REST, eyeStyle: TsuyoEyes? = null, drawTail: Boolean = true,
) {
    val s = size.width / TsuyoArt.VIEW_W
    withTransform({
        scale(s, s, pivot = Offset.Zero)
        translate(22f + 124f, 0f)
        scale(-1f, 1f, pivot = Offset.Zero)
        // Item 16: an act's pose (mirrored units, so +dx moves him toward his tail).
        translate(-pose.dx, pose.dy)
        rotate(-pose.rot, pivot = Offset(62f, 70f))
        scale(pose.sx, pose.sy, pivot = Offset(62f, 106f))
    }) {
        // Tail: the logo's loop t, behind (left once mirrored). It doesn't breathe.
        if (drawTail) withTransform({ rotate(pose.tail, pivot = Offset(98f, 82f)) }) {
            drawPath(TsuyoPaths.tail, lime, style = Stroke(9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val sx = 1f + 0.012f * breath
        val sy = 1f - 0.012f * breath
        withTransform({ scale(sx, sy, pivot = Offset(62f, 106f)) }) {
            // Ears tilt out from their bases (each side the opposite way).
            withTransform({ rotate(-pose.ear, pivot = Offset(40f, 40f)) }) { ear(0, lime, tips) }
            withTransform({ rotate(pose.ear, pivot = Offset(84f, 40f)) }) { ear(1, lime, tips) }
            leg(24f, limeFar); leg(37f, lime); leg(68f, limeFar); leg(83f, lime)
            drawRoundRect(lime, Offset(20f, 30f), Size(84f, 62f), CornerRadius(28f))
            // Eyes, shifted toward the face side.
            withTransform({ translate(-11f, 0f) }) {
                if (eyeStyle != null) moreEyes(eyeStyle, blink, ink)
                else {
                    if (previous != null && fade < 1f) eyes(previous, 1f - fade, blink, ink)
                    eyes(mood, if (previous != null) fade else 1f, blink, ink)
                }
            }
        }
    }
}

private fun DrawScope.ear(side: Int, lime: Color, tips: Color) {
    val e = if (side == 0) TsuyoPaths.earL else TsuyoPaths.earR
    val t = if (side == 0) TsuyoPaths.tipL else TsuyoPaths.tipR
    drawPath(e, lime, style = Fill); drawPath(e, lime, style = Stroke(8f, join = StrokeJoin.Round))
    drawPath(t, tips, style = Fill); drawPath(t, tips, style = Stroke(8f, join = StrokeJoin.Round))
}

/** Item 16's extra eye styles; the four moods map to the original eyes. */
private fun DrawScope.moreEyes(e: TsuyoEyes, blink: Float, ink: Color) {
    when (e) {
        TsuyoEyes.READY -> eyes(TsuyoMood.READY, 1f, blink, ink)
        TsuyoEyes.FOCUSED -> eyes(TsuyoMood.FOCUSED, 1f, blink, ink)
        TsuyoEyes.CHEERING -> eyes(TsuyoMood.CHEERING, 1f, blink, ink)
        TsuyoEyes.RESTING -> eyes(TsuyoMood.RESTING, 1f, blink, ink)
        TsuyoEyes.WIDE -> { drawCircle(ink, 8f, Offset(47f, 63f)); drawCircle(ink, 8f, Offset(77f, 63f)); drawCircle(Color.White, 2.4f, Offset(49f, 60f)); drawCircle(Color.White, 2.4f, Offset(79f, 60f)) }
        TsuyoEyes.WINK -> { drawCircle(ink, 6f, Offset(47f, 64f)); drawPath(Path().apply { moveTo(70f, 64f); quadraticTo(77f, 58f, 84f, 64f) }, ink, style = Stroke(4.5f, cap = StrokeCap.Round)) }
        TsuyoEyes.LOOK_LEFT -> { drawCircle(ink, 6f, Offset(43f, 64f)); drawCircle(ink, 6f, Offset(73f, 64f)) }
        TsuyoEyes.LOOK_RIGHT -> { drawCircle(ink, 6f, Offset(51f, 64f)); drawCircle(ink, 6f, Offset(81f, 64f)) }
        TsuyoEyes.LOOK_UP -> { drawCircle(ink, 6f, Offset(47f, 59f)); drawCircle(ink, 6f, Offset(77f, 59f)) }
        TsuyoEyes.DIZZY -> listOf(47f, 77f).forEach { x ->
            drawArc(ink, 0f, 300f, false, Offset(x - 6f, 58f), Size(12f, 12f), style = Stroke(3.5f, cap = StrokeCap.Round))
            drawCircle(ink, 1.6f, Offset(x, 64f))
        }
        TsuyoEyes.SQUINT_HAPPY -> drawPath(TsuyoPaths.happy, ink, style = Stroke(6f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.leg(x: Float, c: Color) = drawRoundRect(c, Offset(x, 80f), Size(12f, 26f), CornerRadius(6f))

private fun DrawScope.eyes(mood: TsuyoMood, alpha: Float, blink: Float, ink: Color) {
    if (alpha <= 0f) return
    val c = ink.copy(alpha = ink.alpha * alpha)
    when (mood) {
        TsuyoMood.READY -> withTransform({ scale(1f, blink, pivot = Offset(62f, 64f)) }) {
            drawCircle(c, 6f, Offset(47f, 64f)); drawCircle(c, 6f, Offset(77f, 64f))
        }
        TsuyoMood.FOCUSED -> {
            drawLine(c, Offset(40f, 64f), Offset(54f, 64f), 7f, StrokeCap.Round)
            drawLine(c, Offset(70f, 64f), Offset(84f, 64f), 7f, StrokeCap.Round)
        }
        TsuyoMood.CHEERING -> drawPath(TsuyoPaths.happy, c, style = Stroke(5f, cap = StrokeCap.Round))
        TsuyoMood.RESTING -> drawPath(TsuyoPaths.closed, c, style = Stroke(4.5f, cap = StrokeCap.Round))
    }
}

/** The mockup's paths, in its own units. */
object TsuyoPaths {
    val tail = Path().apply {
        moveTo(98f, 82f); cubicTo(118f, 90f, 128f, 80f, 127f, 66f); lineTo(126f, 52f)
        cubicTo(125f, 36f, 135f, 32f, 139f, 40f); cubicTo(141f, 48f, 132f, 54f, 114f, 54f)
    }
    val ears = Path().apply {
        moveTo(28f, 48f); lineTo(24f, 12f); lineTo(56f, 32f); close()
        moveTo(96f, 48f); lineTo(100f, 12f); lineTo(68f, 32f); close()
    }
    val earL = Path().apply { moveTo(28f, 48f); lineTo(24f, 12f); lineTo(56f, 32f); close() }
    val earR = Path().apply { moveTo(96f, 48f); lineTo(100f, 12f); lineTo(68f, 32f); close() }
    val tipL = Path().apply { moveTo(24f, 12f); lineTo(25f, 23f); lineTo(34f, 18f); close() }
    val tipR = Path().apply { moveTo(100f, 12f); lineTo(99f, 23f); lineTo(90f, 18f); close() }
    val tips = Path().apply {
        moveTo(24f, 12f); lineTo(25f, 23f); lineTo(34f, 18f); close()
        moveTo(100f, 12f); lineTo(99f, 23f); lineTo(90f, 18f); close()
    }
    val happy = Path().apply {
        moveTo(40f, 67f); quadraticTo(47f, 56f, 54f, 67f)
        moveTo(70f, 67f); quadraticTo(77f, 56f, 84f, 67f)
    }
    val closed = Path().apply {
        moveTo(40f, 62f); quadraticTo(47f, 70f, 54f, 62f)
        moveTo(70f, 62f); quadraticTo(77f, 70f, 84f, 62f)
    }
}

/**
 * Which mood fits the workout phase (item 29): Ready before starting, Focused while doing reps,
 * Cheering for a moment after a set or a goal, Resting in breaks and late at night (22:00-05:00)
 * when not counting.
 */
object TsuyoMoods {
    enum class Moment { BEFORE, COUNTING, JUST_FINISHED, BREAK, SUMMARY }
    fun forMoment(m: Moment, hour: Int): TsuyoMood = when (m) {
        Moment.COUNTING -> TsuyoMood.FOCUSED
        Moment.JUST_FINISHED, Moment.SUMMARY -> TsuyoMood.CHEERING
        Moment.BREAK -> TsuyoMood.RESTING
        Moment.BEFORE -> if (hour >= 22 || hour < 5) TsuyoMood.RESTING else TsuyoMood.READY
    }
}

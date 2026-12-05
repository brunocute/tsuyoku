package com.tsuyoku.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Headroom above Tsuyo (in his units) for hops and little effects. */
private const val HEAD = 46f

/**
 * Item 16: Tsuyo you can play with (Home, outside workouts). Tap, hold or drag him; he greets you
 * with what fits the moment and has small idle moments. Each tap has a 1 in 1000 chance of the
 * gold lap ([onRare]). Never blocks anything: he's small and the acts are short. With "remove
 * animations" he doesn't move; the eyes and effect still change briefly.
 */
@Composable
fun InteractiveTsuyo(
    situation: TsuyoSituation,
    modifier: Modifier = Modifier,
    width: Dp = 64.dp,
    onRare: () -> Unit = {},
    /** Debug menu: play this act now. */
    force: TsuyoAct? = null,
    forceKey: Int = 0,
) {
    val reduce = rememberReduceMotion()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val rnd = remember { Random(System.nanoTime()) }
    var act by remember { mutableStateOf<TsuyoAct?>(null) }
    val t = remember { Animatable(0f) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    val back = remember { Animatable(0f) }
    var taps by remember { mutableStateOf(listOf<Long>()) }
    var plays by remember { mutableIntStateOf(0) }
    val sit by rememberUpdatedState(situation)
    val rare by rememberUpdatedState(onRare)

    fun play(a: TsuyoAct?) {
        a ?: return
        act = a; plays++
        val token = plays
        scope.launch {
            t.snapTo(0f)
            if (reduce) { delay(a.ms.toLong()); if (plays == token) act = null; return@launch }
            t.animateTo(1f, tween(a.ms, easing = LinearEasing))
            if (plays == token) act = null
        }
    }

    LaunchedEffect(Unit) { delay(900); play(TsuyoActs.greeting(sit, rnd)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(25_000L + rnd.nextLong(20_000L))
            if (act == null && drag == Offset.Zero) play(TsuyoActs.pick(TsuyoTrigger.IDLE, sit, rnd, act?.id))
        }
    }
    LaunchedEffect(force, forceKey) { if (force != null) play(force) }

    fun tap() {
        val now = System.currentTimeMillis()
        if (TsuyoActs.rareTap(rnd)) { Haptics.play(view, HapticKind.SUCCESS); rare(); return }
        taps = (taps + now).filter { now - it < TsuyoActs.MANY_TAPS_MS }
        Haptics.play(view, HapticKind.TAP)
        if (taps.size >= TsuyoActs.MANY_TAPS) { taps = emptyList(); play(TsuyoActs.pick(TsuyoTrigger.MANY_TAPS, sit, rnd)) }
        else play(TsuyoActs.pick(TsuyoTrigger.TAP, sit, rnd, act?.id))
    }

    val textMeasurer = rememberTextMeasurer()
    Canvas(
        modifier
            .size(width, width * ((TsuyoArt.VIEW_H + HEAD) / TsuyoArt.VIEW_W))
            .semantics { contentDescription = "Tsuyo. Tap, hold or drag to play"; onClick("Play with Tsuyo") { tap(); true } }
            .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { Haptics.play(view, HapticKind.TICK); play(TsuyoActs.pick(TsuyoTrigger.HOLD, sit, rnd)) }) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { c, d -> c.consume(); drag = Offset((drag.x + d.x).coerceIn(-60f, 60f) , (drag.y + d.y).coerceIn(-40f, 20f)) },
                    onDragEnd = {
                        val from = drag
                        scope.launch {
                            back.snapTo(1f)
                            if (reduce) back.snapTo(0f) else back.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 300f)) { drag = from * value }
                            drag = Offset.Zero
                        }
                        play(TsuyoActs.pick(TsuyoTrigger.DRAG_RELEASE, sit, rnd))
                    },
                    onDragCancel = { drag = Offset.Zero },
                )
            },
    ) {
        val s = size.width / TsuyoArt.VIEW_W
        val a = act
        val p = if (reduce || a == null) TsuyoPose.REST else TsuyoPose.of(a.motion, t.value)
        // Dragging leans him toward your finger (px to his units).
        val dragged = if (reduce) p else p.copy(dx = p.dx + drag.x / s * 0.5f, dy = p.dy + drag.y / s * 0.5f, rot = p.rot + drag.x / s * 0.25f)
        withTransform({ translate(0f, HEAD * s) }) {
            drawTsuyo(TsuyoMood.READY, pose = dragged, eyeStyle = a?.eyes, blink = 1f)
        }
        a?.effect?.let { fx -> drawEffect(fx, if (reduce) 0.5f else t.value, s, sit.streak, textMeasurer) }
    }
}

private val White = Color.White
private val Lime = TsuyoArt.Lime

/** Little effects around his head, drawn in lime and white. [t] is the act's progress. */
private fun DrawScope.drawEffect(fx: TsuyoEffect, t: Float, s: Float, streak: Int, tm: androidx.compose.ui.text.TextMeasurer) {
    val fade = (sin(PI * t).toFloat() * 1.6f).coerceIn(0f, 1f)
    val hx = 92f * s; val hy = (HEAD + 4f) * s           // just above his head
    fun c(col: Color) = col.copy(alpha = col.alpha * fade)
    val rise = -14f * s * t
    when (fx) {
        TsuyoEffect.ZZZ -> listOf(0, 1, 2).forEach { i ->
            val x = hx + (10f + i * 9f) * s; val y = hy - (8f + i * 10f) * s + rise; val r = (4f + i * 1.5f) * s
            drawPath(Path().apply { moveTo(x - r, y - r); lineTo(x + r, y - r); lineTo(x - r, y + r); lineTo(x + r, y + r) }, c(White), style = Stroke(1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        TsuyoEffect.SPARKLES, TsuyoEffect.STAR -> repeat(if (fx == TsuyoEffect.STAR) 1 else 4) { i ->
            val ang = (i * 90f + 360f * t * 0.3f) * PI.toFloat() / 180f
            val r = if (fx == TsuyoEffect.STAR) 0f else 26f * s
            star(Offset(hx + r * cos(ang), hy - 10f * s + r * sin(ang) * 0.5f + rise), (if (fx == TsuyoEffect.STAR) 7f else 4f) * s, c(if (i % 2 == 0) Lime else White))
        }
        TsuyoEffect.NOTE -> listOf(0, 1).forEach { i ->
            val x = hx + (14f + i * 14f) * s; val y = hy - (6f + i * 8f) * s + rise + 3f * s * sin(t * 12f + i)
            drawCircle(c(White), 3f * s, Offset(x, y)); drawLine(c(White), Offset(x + 3f * s, y), Offset(x + 3f * s, y - 12f * s), 1.6f * s)
        }
        TsuyoEffect.DROP -> drop(Offset(hx - 22f * s, hy + 6f * s + 10f * s * t), 4f * s, c(White))
        TsuyoEffect.RAIN -> repeat(6) { i ->
            val x = hx - 40f * s + i * 15f * s; val y = (hy - 30f * s) + ((t * 3f + i * 0.37f) % 1f) * 50f * s
            drawLine(c(White.copy(alpha = 0.8f)), Offset(x, y), Offset(x - 2f * s, y + 7f * s), 1.5f * s, StrokeCap.Round)
        }
        TsuyoEffect.SNOW -> repeat(6) { i ->
            val x = hx - 40f * s + i * 15f * s + 4f * s * sin(t * 6f + i); val y = (hy - 30f * s) + ((t * 1.5f + i * 0.29f) % 1f) * 50f * s
            drawCircle(c(White), 2.2f * s, Offset(x, y))
        }
        TsuyoEffect.LEAF -> {
            val x = hx + 30f * s * sin(t * 5f); val y = hy - 34f * s + 60f * s * t
            withTransform({ rotate(40f * sin(t * 7f), Offset(x, y)) }) {
                drawOval(c(Lime), Offset(x - 6f * s, y - 3f * s), Size(12f * s, 6f * s))
            }
        }
        TsuyoEffect.EXCLAIM -> {
            drawLine(c(Lime), Offset(hx + 12f * s, hy - 26f * s), Offset(hx + 12f * s, hy - 12f * s), 3.5f * s, StrokeCap.Round)
            drawCircle(c(Lime), 2f * s, Offset(hx + 12f * s, hy - 6f * s))
        }
        TsuyoEffect.QUESTION -> {
            val x = hx + 12f * s; val y = hy - 22f * s
            drawArc(c(White), 180f, 270f, false, Offset(x - 5f * s, y - 5f * s), Size(10f * s, 10f * s), style = Stroke(2.4f * s, cap = StrokeCap.Round))
            drawLine(c(White), Offset(x, y + 5f * s), Offset(x, y + 9f * s), 2.4f * s, StrokeCap.Round)
            drawCircle(c(White), 1.5f * s, Offset(x, y + 14f * s))
        }
        TsuyoEffect.HEART -> heart(Offset(hx + 10f * s, hy - 16f * s + rise), 6f * s, c(Lime))
        TsuyoEffect.SUN -> {
            val o = Offset(hx + 34f * s, hy - 22f * s)
            drawCircle(c(Lime), 6f * s, o)
            repeat(8) { i -> val ang = i * PI.toFloat() / 4 + t; drawLine(c(Lime), o + Offset(cos(ang), sin(ang)) * 9f * s, o + Offset(cos(ang), sin(ang)) * 13f * s, 1.6f * s, StrokeCap.Round) }
        }
        TsuyoEffect.PUFF -> repeat(3) { i -> drawCircle(c(White.copy(alpha = 0.6f)), (3f + 4f * t) * s, Offset(hx + (16f + i * 8f) * s, (HEAD + 104f) * s - i * 2f * s)) }
        TsuyoEffect.CONFETTI, TsuyoEffect.FIREWORK -> repeat(10) { i ->
            val ang = i * 2 * PI.toFloat() / 10; val r = (6f + 30f * t) * s
            val o = Offset(hx + r * cos(ang), hy - 14f * s + r * sin(ang))
            if (fx == TsuyoEffect.FIREWORK) drawLine(c(if (i % 2 == 0) Lime else White), o, o - Offset(cos(ang), sin(ang)) * 5f * s, 1.8f * s, StrokeCap.Round)
            else drawRect(c(if (i % 2 == 0) Lime else White), o, Size(3f * s, 3f * s))
        }
        TsuyoEffect.RIPPLE -> drawCircle(c(White), (20f + 40f * t) * s, Offset(84f * s, (HEAD + 60f) * s), style = Stroke(1.5f * s))
        TsuyoEffect.STEAM -> repeat(2) { i ->
            val x = hx + (i * 10f - 6f) * s
            drawPath(Path().apply { moveTo(x, hy); cubicTo(x - 5f * s, hy - 8f * s, x + 5f * s, hy - 14f * s, x, hy - 22f * s) }, c(White.copy(alpha = 0.7f)), style = Stroke(1.8f * s, cap = StrokeCap.Round))
        }
        TsuyoEffect.MOON -> {
            val o = Offset(hx + 32f * s, hy - 22f * s)
            drawCircle(c(White), 7f * s, o); drawCircle(c(Color(0xFF2A20CC)), 6f * s, o + Offset(3f * s, -2f * s))
        }
        TsuyoEffect.BOLT -> drawPath(Path().apply { moveTo(hx + 30f * s, hy - 34f * s); lineTo(hx + 22f * s, hy - 18f * s); lineTo(hx + 30f * s, hy - 18f * s); lineTo(hx + 22f * s, hy - 2f * s) }, c(Lime), style = Stroke(2.6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        TsuyoEffect.FOG -> repeat(3) { i -> drawLine(c(White.copy(alpha = 0.45f)), Offset(10f * s + 20f * s * t, (HEAD + 40f + i * 18f) * s), Offset(size.width - 10f * s + 20f * s * t, (HEAD + 40f + i * 18f) * s), 4f * s, StrokeCap.Round) }
        TsuyoEffect.WIND -> repeat(3) { i ->
            val y = hy + (i * 12f - 8f) * s; val x0 = size.width * (1f - t) - 10f * s
            drawLine(c(White.copy(alpha = 0.7f)), Offset(x0, y), Offset(x0 + 28f * s, y), 1.6f * s, StrokeCap.Round)
        }
        TsuyoEffect.FLOWER -> {
            val o = Offset(hx + 30f * s, hy - 16f * s + rise)
            repeat(5) { i -> val ang = i * 2 * PI.toFloat() / 5; drawCircle(c(White), 3f * s, o + Offset(cos(ang), sin(ang)) * 4.5f * s) }
            drawCircle(c(Lime), 2.6f * s, o)
        }
        TsuyoEffect.PUMPKIN_GLOW -> drawCircle(c(Lime.copy(alpha = 0.25f)), 40f * s, Offset(84f * s, (HEAD + 66f) * s))
        TsuyoEffect.GIFT -> {
            val o = Offset(hx + 26f * s, hy - 20f * s + rise)
            drawRect(c(Lime), o, Size(14f * s, 12f * s)); drawLine(c(White), o + Offset(7f * s, 0f), o + Offset(7f * s, 12f * s), 2f * s)
            drawLine(c(White), o, o + Offset(14f * s, 0f), 2.5f * s)
        }
        TsuyoEffect.NUMBER -> {
            val text = if (streak > 0) "$streak" else "π"
            val layout = tm.measure(text, TextStyle(color = c(Lime), fontSize = (13f * s / 1.6f).sp, fontWeight = FontWeight.Bold))
            drawText(layout, topLeft = Offset(hx + 14f * s, hy - 30f * s + rise))
        }
    }
}

private fun DrawScope.star(o: Offset, r: Float, col: Color) {
    val p = Path()
    for (i in 0 until 8) {
        val ang = i * PI.toFloat() / 4 - PI.toFloat() / 2
        val rr = if (i % 2 == 0) r else r * 0.38f
        val pt = o + Offset(cos(ang), sin(ang)) * rr
        if (i == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
    }
    p.close(); drawPath(p, col)
}

private fun DrawScope.heart(o: Offset, r: Float, col: Color) {
    drawPath(Path().apply {
        moveTo(o.x, o.y + r)
        cubicTo(o.x - r * 1.6f, o.y - r * 0.2f, o.x - r * 0.6f, o.y - r * 1.4f, o.x, o.y - r * 0.4f)
        cubicTo(o.x + r * 0.6f, o.y - r * 1.4f, o.x + r * 1.6f, o.y - r * 0.2f, o.x, o.y + r)
    }, col)
}

private fun DrawScope.drop(o: Offset, r: Float, col: Color) {
    drawPath(Path().apply { moveTo(o.x, o.y - r * 2f); cubicTo(o.x + r * 1.2f, o.y - r * 0.2f, o.x + r, o.y + r, o.x, o.y + r); cubicTo(o.x - r, o.y + r, o.x - r * 1.2f, o.y - r * 0.2f, o.x, o.y - r * 2f) }, col)
}

/** Gold Tsuyo's colours (16b only). */
object GoldTsuyo {
    val Gold = Color(0xFFFFD34D)
    val GoldFar = Color(0xFFD9A520)
    const val BADGE = "secret_gold_lap"
}

/** Points along a path, for morphing one line into another. */
internal fun samplePath(p: Path, n: Int): List<Offset> {
    val m = android.graphics.PathMeasure(p.asAndroidPath(), false)
    val len = m.length
    val pos = FloatArray(2)
    return (0 until n).map { i -> m.getPosTan(len * i / (n - 1), pos, null); Offset(pos[0], pos[1]) }
}

/** The lap's position along the screen's edge at [u] (0..1, clockwise from top left). */
internal fun lapPoint(u: Float, w: Float, h: Float, inset: Float): Pair<Offset, Float> {
    val ww = w - 2 * inset; val hh = h - 2 * inset
    val per = 2 * (ww + hh)
    var d = (u.coerceIn(0f, 1f)) * per
    return when {
        d < ww -> Offset(inset + d, inset) to 0f
        d < ww + hh -> { d -= ww; Offset(w - inset, inset + d) to 90f }
        d < 2 * ww + hh -> { d -= ww + hh; Offset(w - inset - d, h - inset) to 180f }
        else -> { d -= 2 * ww + hh; Offset(inset, h - inset - d) to 270f }
    }
}

/**
 * 16b: Tsuyo's loop tail unrolls into the T logo, a switch flips ON, and a gold Tsuyo takes one
 * lap of the screen. Tap to skip. With "remove animations" it's a calm still card for a moment.
 * The secret badge is unlocked by the caller before this shows, so skipping keeps it.
 */
@Composable
fun GoldLap(onDone: () -> Unit) {
    val reduce = rememberReduceMotion()
    val view = LocalView.current
    val t = remember { Animatable(0f) }
    val done by rememberUpdatedState(onDone)
    var flipped by remember { mutableStateOf(false) }
    var corner by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (reduce) { t.snapTo(0.95f); delay(2_600); done(); return@LaunchedEffect }
        t.animateTo(1f, tween(7_000, easing = LinearEasing)) {
            if (!flipped && value > 0.3f) { flipped = true; Haptics.play(view, HapticKind.SUCCESS) }
            val c = ((value - 0.36f) / 0.54f * 4).toInt()
            if (value in 0.36f..0.9f && c != corner) { corner = c; Haptics.play(view, HapticKind.TICK) }
        }
        done()
    }
    val tm = rememberTextMeasurer()
    val tailPts = remember { samplePath(TsuyoPaths.tail, 48).map { Offset(146f - it.x, it.y) } }
    val logoPts = remember { samplePath(LogoPaths.path(LogoPaths.FULL), 48) }
    Dialog(onDismissRequest = done, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().background(TsuyokuColors.Ink.copy(alpha = 0.72f))
                .clickable(remember { MutableInteractionSource() }, null) { done() }
                .semantics { contentDescription = "Gold Tsuyo: a secret. Tap to close" },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val v = t.value
                val unit = min(size.width, size.height) / 300f
                val cx = size.width / 2; val cy = size.height * 0.42f
                val fadeOut = if (v > 0.9f) 1f - (v - 0.9f) / 0.1f else 1f
                // 1. The tail unrolls into the T logo above him (0–0.25).
                val m = keyframe(v, listOf(0.04f to 0f, 0.25f to 1f))
                val tsW = 150f * unit; val s = tsW / TsuyoArt.VIEW_W
                val bodyLeft = cx - tsW / 2; val bodyTop = cy - 40f * unit
                if (v < 0.36f || reduce) {
                    withTransform({ translate(bodyLeft, bodyTop) }) {
                        drawTsuyoAt(tsW, if (m < 1f) TsuyoArt.Lime else GoldTsuyo.Gold, if (m < 1f) TsuyoArt.LimeFar else GoldTsuyo.GoldFar, drawTail = m <= 0f)
                    }
                    val logoScale = 0.55f * unit; val logoOff = Offset(cx - 100f * logoScale, bodyTop - 100f * unit)
                    val line = Path()
                    for (i in tailPts.indices) {
                        val a = Offset(bodyLeft + tailPts[i].x * s, bodyTop + tailPts[i].y * s)
                        val b = logoOff + logoPts[i] * logoScale
                        val q = a + (b - a) * (if (reduce) 1f else m)
                        if (i == 0) line.moveTo(q.x, q.y) else line.lineTo(q.x, q.y)
                    }
                    drawPath(line, (if (m >= 1f) GoldTsuyo.Gold else TsuyoArt.Lime).copy(alpha = fadeOut), style = Stroke(9f * s * (1f + m * 1.6f), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                // 2. The switch flips ON (0.22–0.32).
                val on = if (reduce) 1f else keyframe(v, listOf(0.24f to 0f, 0.31f to 1f))
                val sw = Size(64f * unit, 34f * unit); val so = Offset(cx - sw.width / 2, cy + 90f * unit)
                if (v > 0.18f) {
                    drawRoundRect(lerpColor(Color.White.copy(alpha = 0.25f), GoldTsuyo.Gold, on).copy(alpha = fadeOut), so, sw, androidx.compose.ui.geometry.CornerRadius(sw.height / 2))
                    drawCircle(Color.White.copy(alpha = fadeOut), sw.height * 0.4f, Offset(so.x + sw.height / 2 + (sw.width - sw.height) * on, so.y + sw.height / 2))
                }
                // 3. Gold Tsuyo laps the screen (0.36–0.9) with a sparkle trail.
                if (!reduce && v in 0.36f..0.95f) {
                    val u = ((v - 0.36f) / 0.54f).coerceIn(0f, 1f)
                    val inset = 44f * unit
                    for (k in 1..10) {
                        val (tp, _) = lapPoint(u - k * 0.012f, size.width, size.height, inset)
                        star(tp, (5f - k * 0.35f) * unit, GoldTsuyo.Gold.copy(alpha = (1f - k / 11f) * 0.8f * fadeOut))
                    }
                    val (pt, ang) = lapPoint(u, size.width, size.height, inset)
                    val w = 70f * unit
                    withTransform({ translate(pt.x - w / 2, pt.y - w * 0.32f); rotate(ang, Offset(w / 2, w * 0.32f)) }) {
                        drawTsuyoAt(w, GoldTsuyo.Gold, GoldTsuyo.GoldFar, pose = TsuyoPose.of(TsuyoMotion.DOUBLE_HOP, (u * 8f) % 1f))
                    }
                }
                // 4. The secret.
                val label = keyframe(v, listOf(0.3f to 0f, 0.4f to 1f)) * fadeOut
                if (label > 0f || reduce) {
                    val layout = tm.measure("Secret badge: Gold lap", TextStyle(color = GoldTsuyo.Gold.copy(alpha = if (reduce) 1f else label), fontSize = 20.sp, fontWeight = FontWeight.Bold))
                    drawText(layout, topLeft = Offset(cx - layout.size.width / 2, so.y + sw.height + 24f * unit))
                    val small = tm.measure("1 tap in 1000. Tap to close.", TextStyle(color = Color.White.copy(alpha = 0.7f * if (reduce) 1f else label), fontSize = 13.sp))
                    drawText(small, topLeft = Offset(cx - small.size.width / 2, so.y + sw.height + 24f * unit + layout.size.height + 6f))
                }
            }
        }
    }
}

private fun lerpColor(a: Color, b: Color, f: Float) = androidx.compose.ui.graphics.lerp(a, b, f.coerceIn(0f, 1f))

/** Draws Tsuyo [w] pixels wide at the current origin, in any colours (gold for 16b). */
private fun DrawScope.drawTsuyoAt(w: Float, lime: Color, limeFar: Color, drawTail: Boolean = true, pose: TsuyoPose = TsuyoPose.REST) {
    val h = w * TsuyoArt.VIEW_H / TsuyoArt.VIEW_W
    drawContext.canvas.save()
    drawContext.canvas.clipRect(-w, -h, w * 2, h * 2)
    val oldSize = drawContext.size
    drawContext.size = Size(w, h)
    drawTsuyo(TsuyoMood.CHEERING, lime = lime, limeFar = limeFar, pose = pose, drawTail = drawTail)
    drawContext.size = oldSize
    drawContext.canvas.restore()
}

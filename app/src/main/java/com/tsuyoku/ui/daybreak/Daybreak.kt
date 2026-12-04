package com.tsuyoku.ui.daybreak

import android.graphics.RuntimeShader
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import com.tsuyoku.AppContainer
import com.tsuyoku.appContainer
import com.tsuyoku.data.Calories
import com.tsuyoku.data.Measure
import com.tsuyoku.data.WaterStats
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.data.plan
import com.tsuyoku.ui.components.LogoPaths
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Today's real numbers for the celebration, read once when it starts. */
data class DaybreakStats(
    /** Reps per day for the last 7 days, today last: which rep blocks are lit. */
    val weekReps: List<Int>,
    val reps: Int,
    val waterMl: Int,
    val steps: Int?,
    val kcal: Int?,
    val streak: Int,
) {
    companion object {
        fun now(container: AppContainer, stepsToday: Int?, today: LocalDate = LocalDate.now()): DaybreakStats {
            val sessions = container.workouts.log.value.sessions
            val runs = container.runs.log.value.runs
            fun repsOn(day: LocalDate) = sessions.filter { it.type.measure == Measure.REPS && WorkoutStats.localDate(it.startedAtMs) == day }.sumOf { it.reps }
            val active = sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet() + runs.map { WorkoutStats.localDate(it.startedAtMs) }
            return DaybreakStats(
                weekReps = (6 downTo 0).map { repsOn(today.minusDays(it.toLong())) },
                reps = repsOn(today),
                waterMl = WaterStats.totalOn(container.water.log.value, today),
                steps = stepsToday,
                kcal = Calories.forDay(today, container.profile.value, runs, sessions, stepsToday)?.total?.roundToInt(),
                streak = WorkoutStats.streakDays(active, today, container.settings.value.plan::isRest),
            )
        }
    }
}

/**
 * "Daybreak", the celebration. The full version plays the first time each day all goals are met
 * (and from Settings as a preview); the short one (the first three beats, 1.8 s) after a finished
 * set (walks and runs have their own finish animation). Anything can ask for it; [DaybreakHost] plays it on top of the app.
 */
object Daybreak {
    data class Request(val full: Boolean, val stats: DaybreakStats, val preview: Boolean = false, val id: Long = System.nanoTime())

    val requests = MutableStateFlow<Request?>(null)

    /** A full Daybreak asked for while a walk/run finish or a badge celebration plays waits for it to end. */
    private var pending: Request? = null

    /** A full request replaces a short one that is playing; a short one never interrupts. */
    fun play(request: Request) {
        if (com.tsuyoku.ui.finish.FinishShow.playing || com.tsuyoku.ui.badges.BadgeShow.playing) {
            if (request.full) pending = request
            return
        }
        val current = requests.value
        if (current == null || (request.full && !current.full)) requests.value = request
    }

    /** Called when the finish animation ends: plays the full Daybreak that waited, if any. */
    fun playPending() {
        pending?.let { pending = null; play(it) }
    }
}

/**
 * Sits above the app's screens: plays requests, and asks for the short version after a set.
 * Walks and runs get their own finish animation instead (see FinishShow).
 */
@Composable
fun DaybreakHost() {
    val container = LocalContext.current.appContainer
    val request by Daybreak.requests.collectAsState()
    LaunchedEffect(Unit) {
        val since = System.currentTimeMillis()
        var lastPlayed = since
        container.workouts.log.map { log -> log.sessions.filter { it.reps > 0 }.maxOfOrNull { it.endedAtMs } ?: 0L }.collect { ended ->
            // Only something that just finished (not old data loading in).
            if (ended > lastPlayed && System.currentTimeMillis() - ended < 20_000) {
                lastPlayed = ended
                Daybreak.play(Daybreak.Request(full = false, stats = DaybreakStats.now(container, null)))
            }
        }
    }
    request?.let { r ->
        key(r.id) { DaybreakOverlay(r, onDone = { if (Daybreak.requests.value?.id == r.id) Daybreak.requests.value = null }) }
    }
}

// The full timeline in ms. The short version maps its 1.8 s onto beats 1 to 3.
private const val NIGHT_IN = 700f
private const val LIFT_END = 900f
private const val VORTEX_END = 2300f
private const val COLLAPSE_END = 2750f
private const val SHOCK_FROM = 2450f
private const val SHOCK_TO = 3400f
private const val DASH_FROM = 2950f
private const val DASH_TO = 3250f
private const val ARC_TO = 4100f
private const val DAWN_FROM = 3000f
private const val DAWN_TO = 4400f
private const val WAVE_FROM = 3900f
private const val WAVE_TO = 5000f
private const val DRAW_FROM = 4900f
private const val DRAW_TO = 5600f
private const val TILT_TO = 5900f
private const val FLIP_AT = 5950f
private const val RIPPLE_TO = 7000f
private const val STATS_FROM = 6200f
private const val HOLD_AT = 7600f
private const val ZOOM_FROM = 7900f
/**
 * The last second before the hold is stretched over two and slows to a stop (ease-out), so
 * the final screen settles instead of freezing mid-motion. Same speed where it joins.
 */
private const val EASE_FROM = 6600f
private const val EASE_END = EASE_FROM + 2 * (HOLD_AT - EASE_FROM)
private fun easeIntoHold(t: Float): Float {
    if (t <= EASE_FROM) return t
    val x = ((t - EASE_FROM) / (EASE_END - EASE_FROM)).coerceIn(0f, 1f)
    return EASE_FROM + (HOLD_AT - EASE_FROM) * (1f - (1f - x) * (1f - x))
}
private const val FULL_END = 8600f
private const val SHORT_END = 1800f
private val ShortReal = floatArrayOf(0f, 350f, 1150f, 1500f, 1800f)
private val ShortVirtual = floatArrayOf(0f, LIFT_END, VORTEX_END, COLLAPSE_END, 3200f)
/** Longest step one frame may take: a slow frame slows the scene, it never skips a beat. */
private const val MAX_STEP_MS = 50f

private fun shortToVirtual(real: Float): Float {
    for (i in 1 until ShortReal.size) if (real <= ShortReal[i]) {
        val f = (real - ShortReal[i - 1]) / (ShortReal[i] - ShortReal[i - 1])
        return ShortVirtual[i - 1] + (ShortVirtual[i] - ShortVirtual[i - 1]) * f
    }
    return ShortVirtual.last()
}

@Composable
private fun DaybreakOverlay(request: Daybreak.Request, onDone: () -> Unit) {
    val reduce = rememberReduceMotion()
    if (reduce && !request.full) {
        // With animations off the short burst is simply left out.
        LaunchedEffect(Unit) { onDone() }
        return
    }
    val view = LocalView.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val typography = MaterialTheme.typography
    val scene = remember { DaybreakScene(request.stats, request.preview, density, measurer, typography.displaySmall, typography.labelMedium) }
    // Virtual time on the full timeline, and real time since the start (for the short fade).
    val clock = remember { mutableFloatStateOf(if (reduce) HOLD_AT else 0f) }
    val real = remember { mutableFloatStateOf(0f) }
    val exit = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val finished = remember { booleanArrayOf(false) }
    fun finish() { if (!finished[0]) { finished[0] = true; onDone() } }
    fun skip() {
        if (exit.isRunning || finished[0]) return
        scope.launch { exit.animateTo(0f, tween(220)); finish() }
    }

    // Full version (FIXES.md item 4): it stays on the final stats instead of zooming away. Two
    // seconds after it settles, "Tap to continue" fades in; a tap then plays the zoom back. A tap
    // before the final screen jumps to it. With animations off: the final screen, then a tap closes.
    val taps = remember { mutableIntStateOf(0) }
    val hint = remember { Animatable(0f) }
    val idle = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        if (!request.full) {
            var t = 0f
            var last = -1L
            var prevV = -1f
            while (t < SHORT_END) {
                withFrameNanos { now ->
                    if (last > 0) t += min((now - last) / 1_000_000f, MAX_STEP_MS)
                    last = now
                }
                val v = shortToVirtual(t)
                scene.haptics(prevV, v, view)
                prevV = v
                real.floatValue = t
                clock.floatValue = v
            }
            finish()
            return@LaunchedEffect
        }
        var seen = 0
        if (!reduce) {
            var t = 0f
            var last = -1L
            var prevV = -1f
            while (t < EASE_END) {
                withFrameNanos { now ->
                    if (last > 0) t += min((now - last) / 1_000_000f, MAX_STEP_MS)
                    last = now
                }
                if (taps.intValue > seen) { seen = taps.intValue; t = EASE_END; prevV = HOLD_AT }
                val v = easeIntoHold(t)
                scene.haptics(prevV, v, view)
                prevV = v
                real.floatValue = t
                clock.floatValue = v
            }
        }
        clock.floatValue = HOLD_AT
        // On the final screen the water keeps moving and the sun breathes, so it never looks frozen.
        val idleJob = if (reduce) null else launch {
            var last = -1L
            while (true) withFrameNanos { now ->
                if (last > 0) idle.floatValue += min((now - last) / 1_000_000f, MAX_STEP_MS)
                last = now
            }
        }
        val hintJob = launch {
            delay(2_000)
            hint.animateTo(1f, tween(if (reduce) 0 else 700))
        }
        snapshotFlow { taps.intValue }.first { it > seen }
        hintJob.cancel()
        if (reduce) { finish(); return@LaunchedEffect }
        idleJob?.cancel()
        launch { hint.animateTo(0f, tween(150)) }
        var t = ZOOM_FROM
        var last = -1L
        while (t < FULL_END) {
            withFrameNanos { now ->
                if (last > 0) t += min((now - last) / 1_000_000f, MAX_STEP_MS)
                last = now
            }
            clock.floatValue = t.coerceAtMost(FULL_END)
        }
        finish()
    }
    BackHandler { skip() }

    Box(Modifier.fillMaxSize()) {
    Canvas(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = scene.description + if (request.full) ". Tap to continue" else "" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    if (request.full) taps.intValue++ else skip()
                }
            }
            .graphicsLayer {
                val v = clock.floatValue
                var a = exit.value
                if (!request.full) a *= 1f - seg(real.floatValue, 1450f, SHORT_END)
                if (request.full && v > ZOOM_FROM) {
                    // The camera dives through the switch and lands back on Home.
                    val z = seg(v, ZOOM_FROM, FULL_END)
                    val s = 1f + 13f * easeIn(z)
                    scaleX = s; scaleY = s
                    transformOrigin = TransformOrigin(scene.originX, scene.originY)
                    a *= 1f - seg(v, ZOOM_FROM + 250f, FULL_END)
                }
                alpha = a
            },
    ) {
        scene.idle = idle.floatValue
        scene.draw(this, clock.floatValue)
    }
    if (request.full) {
        androidx.compose.material3.Text(
            "Tap to continue",
            style = typography.labelMedium,
            color = androidx.compose.ui.graphics.Color.White,
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp)
                .graphicsLayer { alpha = hint.value * 0.85f },
        )
    }
    }
}

/**
 * Everything the celebration draws, set up once: the particle pool, the rep block grid, the text
 * layouts for the flip digits and the paths. [draw] only reads these; nothing is allocated per frame.
 */
private class DaybreakScene(
    private val stats: DaybreakStats,
    preview: Boolean,
    private val density: Density,
    measurer: TextMeasurer,
    digitStyle: TextStyle,
    labelStyle: TextStyle,
) {
    private val dp = density.density

    val description = buildString {
        append(if (preview) "Daybreak preview. " else "All goals met. ")
        append("${stats.reps} reps, ${stats.waterMl} millilitres of water")
        stats.steps?.let { append(", $it steps") }
        stats.kcal?.let { append(", $it calories burned") }
        append(", ${stats.streak} day streak. Tap to close.")
    }

    // --- Sky: an AGSL shader on Android 13+, gradients below that.
    private val shader: RuntimeShader? = if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(SKY_AGSL) }.getOrNull() else null
    private val shaderBrush = shader?.let { ShaderBrush(it) }
    private val nightBrush = Brush.verticalGradient(listOf(Night1, Night2))
    private val dawnBrush = Brush.verticalGradient(0f to Dawn1, 0.45f to Dawn2, 0.62f to Dawn3, 1f to Dawn3)
    private val starX = FloatArray(STARS)
    private val starY = FloatArray(STARS)
    private val starR = FloatArray(STARS)

    // --- Particles (pool).
    private val pOrbit = FloatArray(PARTICLES)
    private val pSpin = FloatArray(PARTICLES)
    private val pKick = FloatArray(PARTICLES)
    private val pSize = FloatArray(PARTICLES)
    private val pDelay = FloatArray(PARTICLES)
    private val pAngle = FloatArray(PARTICLES)

    // --- Rep blocks: 7 days × 12 levels.
    private val lit = IntArray(7)
    private val sourceX = FloatArray(84)
    private val sourceY = FloatArray(84)
    private val sourceR = FloatArray(84)
    private val sourceA = FloatArray(84)
    private val sourceToday = BooleanArray(84)
    private var sources = 0
    private val litAny: Boolean

    // --- Bubbles.
    private val bubbleX = floatArrayOf(0.14f, 0.29f, 0.47f, 0.63f, 0.78f, 0.9f)
    private val bubbleSpeed = floatArrayOf(0.9f, 1.25f, 0.7f, 1.1f, 0.85f, 1.35f)
    private val bubbleR = floatArrayOf(3.5f, 2.5f, 4.5f, 3f, 2.2f, 3.8f)

    // --- Logo, switch and text.
    private val logoBase = LogoPaths.path(LogoPaths.FULL)
    private val logo = Path()
    private val logoPart = Path()
    private val measure = PathMeasure()
    private var logoLength = 0f
    private val wave = Path()
    private val moon = Path()
    private val dash = PathEffect.dashPathEffect(floatArrayOf(8f * dp, 8f * dp))
    private val digitStyle = digitStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", color = TsuyokuColors.White)
    private val digits: Array<TextLayoutResult> = Array(10) { measurer.measure("$it", this.digitStyle) }
    private val values: List<String>
    private val glyphs: Map<Char, TextLayoutResult>
    private val labels: List<TextLayoutResult>
    private val heading: TextLayoutResult
    private val digitW = digits.maxOf { it.size.width }.toFloat()
    private val digitH = digits.maxOf { it.size.height }.toFloat()

    // Layout, recomputed when the size changes.
    private var w = 0f
    private var h = 0f
    private var cx = 0f
    private var vy = 0f
    private var arcR = 0f
    private var sunX = 0f
    private var sunY = 0f
    private var sunAngle = 0f
    private var waterTop = 0f
    /** Milliseconds spent on the final screen: drives the water and the sun's breathing there. */
    var idle = 0f
    private var switchY = 0f
    private var tSize = 0f
    var originX = 0.5f; private set
    var originY = 0.4f; private set

    // Haptics: times on the full timeline and their kind (0 tick, 1 tap, 2 heavy).
    private val hapticAt: FloatArray
    private val hapticKind: IntArray

    init {
        val rnd = Random(20261204)
        for (i in 0 until PARTICLES) {
            pOrbit[i] = 0.06f + rnd.nextFloat() * 0.18f
            pSpin[i] = 0.8f + rnd.nextFloat() * 0.6f
            pKick[i] = (14f + rnd.nextFloat() * 60f) * dp
            pSize[i] = (1.2f + rnd.nextFloat() * 2.2f) * dp
            pDelay[i] = rnd.nextFloat() * 140f
            pAngle[i] = (rnd.nextFloat() - 0.5f) * 0.9f
        }
        for (i in 0 until STARS) {
            starX[i] = rnd.nextFloat(); starY[i] = rnd.nextFloat() * 0.6f; starR[i] = (0.6f + rnd.nextFloat() * 1.2f) * dp
        }
        val max = (stats.weekReps.maxOrNull() ?: 0).coerceAtLeast(1)
        stats.weekReps.forEachIndexed { i, v -> if (i < 7) lit[i] = if (v <= 0) 0 else ((v.toFloat() / max) * 12).toInt().coerceIn(1, 12) }
        litAny = lit.any { it > 0 }

        val fmt = { n: Int -> String.format(Locale.getDefault(), "%,d", n) }
        values = listOf(fmt(stats.reps), com.tsuyoku.data.Units.waterText(stats.waterMl), stats.steps?.let(fmt) ?: "–", stats.kcal?.let(fmt) ?: "–", fmt(stats.streak))
        glyphs = values.joinToString("").toSet().filter { !it.isDigit() }.associateWith { measurer.measure(it.toString(), this.digitStyle) }
        val ls = labelStyle.copy(color = TsuyokuColors.Muted)
        labels = listOf(
            if (stats.reps == 1) "rep" else "reps", "${com.tsuyoku.data.Units.waterUnit} water", "steps", "kcal burned", "day streak",
        ).map { measurer.measure(it, ls) }
        heading = measurer.measure(if (preview) "Today so far" else "All goals met today", labelStyle.copy(color = TsuyokuColors.White, fontSize = 18.sp, fontWeight = FontWeight.Bold))

        // Rising ticks while the vortex spins up, a thump as it collapses, one on the flip, one per stat.
        val at = ArrayList<Float>(); val kind = ArrayList<Int>()
        var t = LIFT_END + 40f; var gap = 170f
        while (t < VORTEX_END) { at += t; kind += if (gap < 80f) 1 else 0; t += gap; gap = (gap * 0.87f).coerceAtLeast(38f) }
        at += 2420f; kind += 2
        at += ARC_TO; kind += 0
        at += FLIP_AT + 60f; kind += 2
        for (i in 0 until 5) { at += statLand(i); kind += 0 }
        hapticAt = at.toFloatArray(); hapticKind = kind.toIntArray()
    }

    fun haptics(prev: Float, now: Float, view: View) {
        for (i in hapticAt.indices) if (hapticAt[i] > prev && hapticAt[i] <= now) {
            com.tsuyoku.ui.components.Haptics.play(
                view,
                when (hapticKind[i]) {
                    2 -> com.tsuyoku.ui.components.HapticKind.SUCCESS
                    1 -> com.tsuyoku.ui.components.HapticKind.TAP
                    else -> com.tsuyoku.ui.components.HapticKind.TICK
                },
            )
        }
    }

    private fun layout(width: Float, height: Float) {
        w = width; h = height
        cx = w / 2f; vy = h * 0.47f
        arcR = w * 0.38f
        sunAngle = (PI * 0.86).toFloat()
        sunX = cx + arcR * cos(sunAngle); sunY = vy - arcR * sin(sunAngle)
        waterTop = vy + h * 0.085f
        waterBrush = Brush.verticalGradient(listOf(TsuyokuColors.WaterTop, TsuyokuColors.WaterBottom), waterTop, h)
        tSize = w * 0.30f
        switchY = vy - arcR * 0.62f
        originX = 0.5f; originY = switchY / h

        // Rep grid centred on the vortex.
        val gw = w * 0.74f; val gh = h * 0.2f
        val gx = cx - gw / 2f; val gy = vy - gh / 2f + h * 0.03f
        val cw = gw / 7f; val ch = gh / 12f
        sources = 0
        for (c in 0 until 7) for (l in 0 until 12) {
            if (litAny && l >= lit[c]) continue
            val x = gx + c * cw + cw / 2f
            val y = gy + gh - l * ch - ch / 2f
            sourceX[sources] = x; sourceY[sources] = y
            sourceR[sources] = hypot(x - cx, y - vy); sourceA[sources] = atan2(y - vy, x - cx)
            sourceToday[sources] = c == 6
            sources++
        }
        blockW = cw * 0.76f; blockH = ch * 0.62f; gridX = gx; gridY = gy; cellW = cw; cellH = ch

        // The looped T, scaled into its box around the switch position.
        logo.reset(); logo.addPath(logoBase)
        val s = tSize / 200f
        val m = androidx.compose.ui.graphics.Matrix()
        m.translate(cx - tSize / 2f, switchY - tSize / 2f)
        m.scale(s, s)
        m.translate(-1f, 8f)
        logo.transform(m)
        measure.setPath(logo, false)
        logoLength = measure.length

        // A crescent moon, top right.
        val mx = w * 0.8f; val my = h * 0.15f; val mr = 20f * dp
        val a = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(mx, my), mr)) }
        val b = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(mx + mr * 0.45f, my - mr * 0.3f), mr * 0.9f)) }
        moon.reset(); moon.op(a, b, PathOperation.Difference)
    }

    private var waterBrush: Brush = nightBrush
    private var blockW = 0f
    private var blockH = 0f
    private var gridX = 0f
    private var gridY = 0f
    private var cellW = 0f
    private var cellH = 0f

    private fun liftStart(k: Int) = 80f + (k.toFloat() / sources.coerceAtLeast(1)) * 520f
    private fun burstAt(k: Int) = LIFT_END + (k.toFloat() / sources.coerceAtLeast(1)) * 380f

    private fun statStart(i: Int) = STATS_FROM + i * 150f
    private fun statLand(i: Int) = statStart(i) + 640f

    fun draw(d: DrawScope, v: Float) = with(d) {
        if (size.width != w || size.height != h) layout(size.width, size.height)
        val skyIn = easeOut(seg(v, 0f, NIGHT_IN))
        val dawn = easeInOut(seg(v, DAWN_FROM, DAWN_TO))
        val shock = seg(v, SHOCK_FROM, SHOCK_TO)
        val ripple = seg(v, FLIP_AT + 50f, RIPPLE_TO)
        val sunOn = seg(v, DASH_FROM, ARC_TO)

        // 1. Night, then dawn.
        if (shader != null && shaderBrush != null) {
            shader.setFloatUniform("res", w, h)
            shader.setFloatUniform("dawn", dawn)
            shader.setFloatUniform("sun", sunX, sunY)
            shader.setFloatUniform("sunOn", easeOut(seg(v, ARC_TO - 300f, DAWN_TO)))
            shader.setFloatUniform("ring1", cx, vy, if (shock in 0.001f..0.999f) easeOut(shock) * h * 1.1f else -1f)
            shader.setFloatUniform("ring1Amp", (1f - shock) * h * 0.035f)
            shader.setFloatUniform("ring2", cx + switchW() * 0.25f, switchY, if (ripple in 0.001f..0.999f) easeOut(ripple) * h * 1.2f else -1f)
            shader.setFloatUniform("ring2Amp", (1f - ripple) * h * 0.018f)
            shader.setFloatUniform("time", v / 1000f)
            drawRect(shaderBrush, alpha = skyIn)
        } else {
            drawRect(nightBrush, alpha = skyIn)
            if (dawn > 0f) drawRect(dawnBrush, alpha = skyIn * dawn)
            if (dawn < 1f) for (i in 0 until STARS) {
                val tw = 0.55f + 0.45f * sin(v / 380f + i * 1.7f)
                drawCircle(Color.White, starR[i], Offset(starX[i] * w, starY[i] * h), alpha = skyIn * (1f - dawn) * tw)
            }
            val rays = easeOut(seg(v, ARC_TO - 300f, DAWN_TO))
            if (rays > 0f) rotate(v / 120f, Offset(sunX, sunY)) {
                for (i in 0 until 9) {
                    val a = i * (2 * PI / 9).toFloat()
                    drawLine(SunLight, Offset(sunX, sunY), Offset(sunX + cos(a) * h, sunY + sin(a) * h), 26f * dp, alpha = 0.045f * rays)
                }
            }
        }
        val moonA = skyIn * (1f - seg(v, 3100f, 4000f))
        if (moonA > 0f) drawPath(moon, MoonColor, alpha = moonA)

        // 1b. The sun arc (as on Home) appears as the orb heads for it.
        val arcA = skyIn * easeOut(seg(v, 2800f, 3300f))
        if (arcA > 0f) {
            drawLine(Color.White, Offset(w * 0.06f, vy), Offset(w * 0.94f, vy), 1.5f * dp, alpha = 0.45f * arcA, pathEffect = dash)
            drawArc(Color.White, 180f, 180f, false, Offset(cx - arcR, vy - arcR), Size(arcR * 2, arcR * 2), alpha = 0.22f * arcA, style = Stroke(3f * dp))
        }

        // 1c. The rep grid: unlit blocks fade, lit ones lift one by one, then burst.
        if (v < VORTEX_END) drawBlocks(this, v, skyIn)

        // 2. Particles swirl into a vortex, then 3. collapse.
        if (v > LIFT_END && v < COLLAPSE_END + 60f && sources > 0) drawParticles(this, v)

        // 3. The orb and its shockwave.
        if (shock > 0f && shock < 1f) {
            val r = easeOut(shock) * h * 1.1f
            drawCircle(Color.White, r, Offset(cx, vy), alpha = 0.55f * (1f - shock), style = Stroke((1f + 7f * (1f - shock)) * dp))
            drawCircle(TsuyokuColors.Lime, r * 0.96f, Offset(cx, vy), alpha = 0.25f * (1f - shock), style = Stroke(2f * dp))
        }
        drawOrb(this, v)

        // 5. Water rises with a few bubbles and the sun's reflection.
        val rise = easeOut(seg(v, WAVE_FROM, WAVE_TO))
        if (rise > 0f) drawWater(this, v, rise)

        // 6. The looped T is drawn in light, tilts into the switch and flips on.
        if (v > DRAW_FROM) drawLogoAndSwitch(this, v)
        if (ripple > 0f && ripple < 1f) {
            drawCircle(TsuyokuColors.Lime, easeOut(ripple) * h * 1.2f, Offset(cx + switchW() * 0.25f, switchY), alpha = 0.4f * (1f - ripple), style = Stroke(3f * dp))
        }

        // 7. Today's numbers roll in like a flip clock.
        if (v > STATS_FROM) drawStats(this, v)
    }

    private fun drawBlocks(d: DrawScope, v: Float, skyIn: Float) = with(d) {
        val fade = 1f - seg(v, LIFT_END, LIFT_END + 500f)
        val radius = androidx.compose.ui.geometry.CornerRadius(blockH * 0.3f)
        // The faint grid of unlit blocks.
        if (litAny && fade > 0f) for (c in 0 until 7) for (l in lit[c] until 12) {
            val x = gridX + c * cellW + (cellW - blockW) / 2f
            val y = gridY + 12 * cellH - (l + 1) * cellH + (cellH - blockH) / 2f
            drawRoundRect(Color.White, Offset(x, y), Size(blockW, blockH), radius, alpha = 0.13f * fade * skyIn)
        }
        for (k in 0 until sources) {
            val lift = easeOut(seg(v, liftStart(k), liftStart(k) + 360f))
            val b = burstAt(k)
            val gone = seg(v, b, b + 110f)
            if (gone >= 1f) continue
            val s = 1f + 0.12f * lift + 0.35f * gone
            val bw = blockW * s; val bh = blockH * s
            val x = sourceX[k]; val y = sourceY[k] - lift * 16f * dp
            val start = if (litAny && sourceToday[k]) TsuyokuColors.Lime else Color.White
            val color = lerp(start, TsuyokuColors.Lime, lift * 0.7f + gone * 0.3f)
            val base = if (litAny) 1f else 0.13f + 0.55f * lift
            drawRoundRect(color, Offset(x - bw / 2f, y - bh / 2f), Size(bw, bh), radius, alpha = base * (1f - gone) * skyIn)
        }
    }

    /** Where particle [i] is at time [t]: from its block, out with a kick, round the vortex, in. */
    private fun particle(i: Int, t: Float): Offset {
        val k = i % sources
        val b = burstAt(k) + pDelay[i]
        val u = seg(t, b, VORTEX_END)
        val c = seg(t, VORTEX_END, COLLAPSE_END)
        val e = easeInOut(u)
        var r = lerp(sourceR[k], pOrbit[i] * w, e) + pKick[i] * sin(PI.toFloat() * u)
        r *= 1f - easeIn(c)
        val a = sourceA[k] + pAngle[i] * u + pSpin[i] * (u * u * 3f * PI.toFloat() + c * c * 2f * PI.toFloat())
        return Offset(cx + r * cos(a), vy + r * sin(a) * 0.82f)
    }

    private fun drawParticles(d: DrawScope, v: Float) = with(d) {
        val c = seg(v, VORTEX_END, COLLAPSE_END)
        for (i in 0 until PARTICLES) {
            val k = i % sources
            val b = burstAt(k) + pDelay[i]
            if (v < b) continue
            val head = particle(i, v)
            val tail = particle(i, (v - 40f).coerceAtLeast(b))
            val a = (0.35f + 0.65f * seg(v, b, b + 120f)) * (1f - c * 0.4f)
            drawLine(TsuyokuColors.Lime, tail, head, pSize[i], StrokeCap.Round, alpha = 0.42f * a, blendMode = BlendMode.Plus)
            if (i % 4 == 0) drawCircle(Color.White, pSize[i] * 0.5f, head, alpha = 0.55f * a)
        }
    }

    private fun drawOrb(d: DrawScope, v: Float) = with(d) {
        val appear = easeOut(seg(v, 2380f, COLLAPSE_END))
        if (appear <= 0f) return@with
        // Position: at the vortex, dashes left along the horizon, then climbs the arc to the sun's place.
        val dashT = easeIn(seg(v, DASH_FROM, DASH_TO))
        val climb = easeOut(seg(v, DASH_TO, ARC_TO))
        val angle = lerp(PI.toFloat(), sunAngle, climb)
        val x: Float; val y: Float
        if (v < DASH_TO) { x = lerp(cx, cx - arcR, dashT); y = vy } else { x = cx + arcR * cos(angle); y = vy - arcR * sin(angle) }
        val become = seg(v, DASH_TO, ARC_TO)
        val color = lerp(OrbCore, SunColor, become)
        // A quick flicker while it travels; once it's the sun, a slow gentle breath (about 3 s).
        val pulse = 1f + 0.08f * sin(v / 70f) * (1f - become) + 0.045f * become * sin((v + idle) / 480f)
        val r = lerp(12f, 24f, become) * dp * appear * pulse
        // Orange trail: along the horizon while dashing, then the lit part of the arc.
        if (v > DASH_FROM) {
            if (v < DASH_TO + 200f) {
                val ta = 1f - seg(v, DASH_TO, DASH_TO + 200f)
                drawLine(SunColor, Offset(cx, vy), Offset(if (v < DASH_TO) x else cx - arcR, vy), 5f * dp, StrokeCap.Round, alpha = 0.5f * ta * (1f - dashT * 0.3f))
            }
            if (v > DASH_TO) {
                val sweep = Math.toDegrees((PI - angle).toDouble()).toFloat()
                drawArc(SunColor, 180f, sweep, false, Offset(cx - arcR, vy - arcR), Size(arcR * 2, arcR * 2), style = Stroke(5f * dp, cap = StrokeCap.Round))
            }
        }
        // Glow, then the body.
        for (g in 3 downTo 1) drawCircle(color, r * (1f + g * 0.7f), Offset(x, y), alpha = (0.09f - 0.04f * become) * appear)
        drawCircle(color, r, Offset(x, y))
        drawCircle(Color.White, r * 0.55f, Offset(x, y), alpha = 0.6f * (1f - become * 0.6f))
    }

    private fun drawWater(d: DrawScope, vClock: Float, rise: Float) = with(d) {
        val top = lerp(h + 20f * dp, waterTop, rise)
        // Motion keeps going past the hold; the rise and glint timing still use the clock.
        val v = vClock + idle
        val amp = 9f * dp
        val phase = v / 520f
        // Back wave, lighter.
        buildWave(top - 6f * dp, amp * 0.8f, phase * 0.8f + 1.4f)
        drawPath(wave, TsuyokuColors.WaterBackWave)
        buildWave(top, amp, phase)
        drawPath(wave, waterBrush, alpha = 0.97f)
        drawPath(wave, TsuyokuColors.WaterSurface, alpha = 0.7f, style = Stroke(2f * dp))
        // The sun's reflection: shimmering dashes under it.
        val glint = seg(vClock, ARC_TO, DAWN_TO) * rise
        if (glint > 0f) for (i in 0 until 6) {
            val y = top + (14f + i * 14f) * dp
            val half = (30f - i * 4f) * dp * (0.75f + 0.25f * sin(v / 210f + i))
            drawLine(SunLight, Offset(sunX - half, y), Offset(sunX + half, y), 3f * dp, StrokeCap.Round, alpha = 0.5f * glint * (1f - i / 7f))
        }
        // Five or six small bubbles.
        for (i in bubbleX.indices) {
            val span = (h - top).coerceAtLeast(1f)
            val p = ((v - WAVE_FROM) / 1000f * bubbleSpeed[i] * 0.22f + i * 0.17f) % 1f
            val y = h - p * span
            if (y < top + 10f * dp) continue
            val x = bubbleX[i] * w + sin(v / 300f + i * 2f) * 5f * dp
            drawCircle(Color.White, bubbleR[i] * dp, Offset(x, y), alpha = 0.45f * rise, style = Stroke(1.3f * dp))
        }
    }

    /** Fills [wave] with a sine-topped shape from [top] to the bottom (reuses the path). */
    private fun buildWave(top: Float, amp: Float, phase: Float) {
        wave.reset()
        wave.moveTo(0f, h)
        val steps = 24
        for (i in 0..steps) {
            val x = w * i / steps
            wave.lineTo(x, top + amp * sin(phase + x / w * 2f * PI.toFloat() * 1.3f))
        }
        wave.lineTo(w, h)
        wave.close()
    }

    private fun switchW() = w * 0.36f
    private fun switchH() = w * 0.165f

    private fun drawLogoAndSwitch(d: DrawScope, v: Float) = with(d) {
        val tilt = easeInOut(seg(v, DRAW_TO, TILT_TO))
        // The T: a bright line drawing itself, thickening to the logo weight, then tilting away.
        if (tilt < 1f) {
            val p = easeInOut(seg(v, DRAW_FROM, DRAW_TO))
            logoPart.reset()
            measure.getSegment(0f, logoLength * p, logoPart, true)
            val weight = 18f * tSize / 200f
            val core = lerp(3f * dp, weight, seg(v, DRAW_TO - 250f, DRAW_TO))
            rotate(-28f * tilt, Offset(cx, switchY)) {
                scale(1f - 0.35f * tilt, Offset(cx, switchY)) {
                    drawPath(logoPart, TsuyokuColors.Lime, alpha = 0.3f * (1f - tilt), style = Stroke(core * 2.6f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
                    drawPath(logoPart, Color.White, alpha = 1f - tilt, style = Stroke(core, cap = StrokeCap.Round))
                    if (p in 0.001f..0.999f) {
                        val head = measure.getPosition(logoLength * p)
                        drawCircle(Color.White, 9f * dp, head, alpha = 0.35f, blendMode = BlendMode.Plus)
                        drawCircle(Color.White, 4f * dp, head)
                    }
                }
            }
        }
        // The switch grows out of it, tilting level, then flips on.
        if (tilt > 0f) {
            val sw = switchW(); val sh = switchH()
            val on = easeOut(seg(v, FLIP_AT, FLIP_AT + 160f))
            val knob = backOut(seg(v, FLIP_AT, FLIP_AT + 260f))
            rotate(18f * (1f - tilt), Offset(cx, switchY)) {
                scale(0.65f + 0.35f * tilt, Offset(cx, switchY)) {
                    val left = cx - sw / 2f; val top = switchY - sh / 2f
                    val track = lerp(SwitchDark, TsuyokuColors.Lime, on)
                    if (on > 0f) drawRoundRect(TsuyokuColors.Lime, Offset(left - 6f * dp, top - 6f * dp), Size(sw + 12f * dp, sh + 12f * dp), androidx.compose.ui.geometry.CornerRadius(sh), alpha = 0.25f * on * tilt, blendMode = BlendMode.Plus)
                    drawRoundRect(track, Offset(left, top), Size(sw, sh), androidx.compose.ui.geometry.CornerRadius(sh / 2f), alpha = tilt)
                    drawRoundRect(Color.White, Offset(left, top), Size(sw, sh), androidx.compose.ui.geometry.CornerRadius(sh / 2f), alpha = 0.35f * tilt, style = Stroke(1.5f * dp))
                    val kr = sh * 0.38f
                    val kx = lerp(left + sh / 2f, left + sw - sh / 2f, knob)
                    drawCircle(Color.White, kr, Offset(kx, switchY), alpha = tilt)
                }
            }
        }
    }

    private fun drawStats(d: DrawScope, v: Float) = with(d) {
        val pad = 4f * dp
        val tileW = digitW + pad * 2; val tileH = digitH + pad
        val gap = 3f * dp
        val headA = easeOut(seg(v, STATS_FROM - 150f, STATS_FROM + 200f))
        drawText(heading, topLeft = Offset(cx - heading.size.width / 2f, waterTop + h * 0.045f + (1f - headA) * 10f * dp), alpha = headA)
        val rowY = floatArrayOf(waterTop + h * 0.115f, waterTop + h * 0.115f + tileH + 46f * dp)
        for (i in 0 until 5) {
            val start = statStart(i)
            if (v < start) continue
            val appear = easeOut(seg(v, start, start + 220f))
            val row = if (i < 3) 0 else 1
            val cellW = if (row == 0) w / 3f else w / 3f
            val cellX = if (row == 0) cellW * i else w / 2f - cellW + cellW * (i - 3)
            val text = values[i]
            var width = 0f
            for (ch in text) width += (if (ch.isDigit()) tileW else (glyphs[ch]?.size?.width ?: 0).toFloat()) + gap
            width -= gap
            val fit = min(1f, cellW * 0.9f / width)
            val y = rowY[row] + (1f - appear) * 14f * dp
            scale(fit, Offset(cellX + cellW / 2f, y + tileH / 2f)) {
                var x = cellX + (cellW - width) / 2f
                val n = text.length
                for (j in text.indices) {
                    val ch = text[j]
                    if (ch.isDigit()) {
                        val digit = ch - '0'
                        // Rightmost digits land first; each spins at least once round the drum.
                        val from = start + (n - 1 - j) * 45f
                        val roll = (10 + digit) * backOut(seg(v, from, from + 560f))
                        val low = floor(roll).toInt()
                        val frac = roll - low
                        drawRoundRect(Color.White, Offset(x, y), Size(tileW, tileH), androidx.compose.ui.geometry.CornerRadius(5f * dp), alpha = 0.14f * appear)
                        clipRect(x, y, x + tileW, y + tileH) {
                            val dx = x + (tileW - digits[0].size.width) / 2f
                            drawText(digits[((low % 10) + 10) % 10], topLeft = Offset(dx, y + pad / 2f - frac * tileH), alpha = appear)
                            drawText(digits[(((low + 1) % 10) + 10) % 10], topLeft = Offset(dx, y + pad / 2f + (1f - frac) * tileH), alpha = appear)
                        }
                        drawLine(TsuyokuColors.Ink, Offset(x, y + tileH / 2f), Offset(x + tileW, y + tileH / 2f), 1f * dp, alpha = 0.3f * appear)
                        x += tileW + gap
                    } else {
                        val g = glyphs[ch]
                        if (g != null) { drawText(g, topLeft = Offset(x, y + pad / 2f), alpha = appear); x += g.size.width + gap }
                    }
                }
            }
            val label = labels[i]
            drawText(label, topLeft = Offset(cellX + (cellW - label.size.width) / 2f, y + tileH + 6f * dp), alpha = appear)
        }
    }

    companion object {
        const val PARTICLES = 420
        const val STARS = 70
        val Night1 = Color(0xFF070523)
        val Night2 = Color(0xFF1A1266)
        val Dawn1 = Color(0xFF2E66FF)
        val Dawn2 = Color(0xFF79AEFF)
        val Dawn3 = Color(0xFFFFC28C)
        val SunColor = Color(0xFFFFB547)
        val SunLight = Color(0xFFFFE2B0)
        val OrbCore = Color(0xFFEFFFC2)
        val MoonColor = Color(0xFFE9E9FF)
        val SwitchDark = Color(0xFF14105A)

        /** Night to dawn sky with stars, sun glow, slow rays and two rings that bend it. */
        const val SKY_AGSL = """
uniform float2 res;
uniform float dawn;
uniform float2 sun;
uniform float sunOn;
uniform float3 ring1;
uniform float ring1Amp;
uniform float3 ring2;
uniform float ring2Amp;
uniform float time;

float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }

float2 bend(float2 p, float3 r, float amp) {
    if (r.z <= 0.0) return p;
    float2 d = p - r.xy;
    float l = max(length(d), 0.001);
    float k = (l - r.z) / (res.y * 0.045);
    return p - (d / l) * exp(-k * k) * amp;
}

half4 main(float2 fc) {
    float2 p = bend(fc, ring1, ring1Amp);
    p = bend(p, ring2, ring2Amp);
    float y = clamp(p.y / res.y, 0.0, 1.0);
    float3 night = mix(float3(0.027, 0.020, 0.137), float3(0.102, 0.071, 0.400), y);
    float3 day;
    if (y < 0.45) day = mix(float3(0.180, 0.400, 1.0), float3(0.475, 0.682, 1.0), y / 0.45);
    else day = mix(float3(0.475, 0.682, 1.0), float3(1.0, 0.761, 0.549), clamp((y - 0.45) / 0.17, 0.0, 1.0));
    float3 c = mix(night, day, dawn);
    float2 cell = floor(p / 22.0);
    float h = hash(cell);
    if (h > 0.982 && y < 0.62) {
        float2 sp = (cell + float2(hash(cell + 3.1), hash(cell + 7.7))) * 22.0;
        float tw = 0.55 + 0.45 * sin(time * 2.6 + h * 60.0);
        c += float3(1.0) * (1.0 - dawn) * smoothstep(2.2, 0.0, length(p - sp)) * tw;
    }
    if (sunOn > 0.0) {
        float2 d = p - sun;
        float l = length(d);
        c += float3(1.0, 0.72, 0.40) * exp(-l / (res.x * 0.11)) * 0.34 * sunOn;
        float a = atan(d.y, d.x);
        float rays = pow(0.5 + 0.5 * sin(a * 9.0 + time * 0.22), 6.0) * exp(-l / (res.y * 0.42)) * smoothstep(0.0, res.x * 0.08, l);
        c += float3(1.0, 0.93, 0.80) * rays * 0.12 * sunOn;
    }
    return half4(half3(c), 1.0);
}
"""
    }
}

private fun seg(v: Float, a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)
private fun easeIn(t: Float) = t * t * t
private fun easeInOut(t: Float) = if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f
private fun backOut(t: Float): Float {
    val c1 = 1.4f; val c3 = c1 + 1f
    val u = t - 1f
    return 1f + c3 * u * u * u + c1 * u * u
}
private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

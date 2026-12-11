package com.tsuyoku.ui.finish

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.tsuyoku.appContainer
import com.tsuyoku.data.ActivityKind
import com.tsuyoku.run.RunPoint
import com.tsuyoku.data.SavedRun
import com.tsuyoku.run.FinishLines
import com.tsuyoku.run.RunMath
import com.tsuyoku.ui.components.formatDuration
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.daybreak.Daybreak
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min

/**
 * The finish animation for a walk or run (FIXES.md item 3): on black, the route draws itself as a
 * glowing blue-to-green line with a bright head, the start and finish pulse, distance, time and
 * pace count up with light haptics, a true line about the activity fades in, then it settles
 * into the summary (the map with the route and a Replay button). Tap skips to the end.
 *
 * It plays once per activity, the next time the app is open after it was stopped (also when it
 * was stopped from the lock screen or the notification), instead of the short Daybreak burst.
 * If all goals got completed, the full Daybreak plays after it.
 */
object FinishShow {
    /** [preview]: from Settings, nothing is changed and it doesn't open the summary. [replay]: from the summary. */
    data class Request(val run: SavedRun, val line: String, val preview: Boolean = false, val replay: Boolean = false, val id: Long = System.nanoTime())

    val requests = MutableStateFlow<Request?>(null)
    val playing: Boolean get() = requests.value != null

    /** Activities this old when the app opens don't play any more (stale). */
    const val FRESH_FOR_MS = 12 * 3_600_000L

    /** The newest activity that still needs its finish animation, if any. */
    fun due(runs: List<SavedRun>, shownFor: String?, nowMs: Long): SavedRun? {
        val latest = runs.maxByOrNull { it.endedAtMs } ?: return null
        if (latest.id == shownFor || nowMs - latest.endedAtMs > FRESH_FOR_MS) return null
        return latest
    }

    /** A route-shaped preview for Settings when nothing has been recorded yet (never saved). */
    fun previewRun(): SavedRun {
        val pts = (0..120).map { i ->
            val a = i / 120.0 * 2 * PI
            val r = 0.004 * (1 + 0.25 * cos(3 * a))
            RunPoint(51.5 + r * cos(a), -0.1 + r * 1.6 * kotlin.math.sin(a), i * 10_000L)
        }
        return SavedRun(id = "preview", startedAtMs = 0, endedAtMs = 1_200_000, activeDurationMs = 1_200_000, distanceM = 3_040.0,
            segments = listOf(pts), movingMs = 1_150_000, kind = ActivityKind.WALK)
    }
}

private val RouteBlue = Color(0xFF3D7BFF)
private val RouteGreen = Color(0xFF39F29A)

// Timeline, ms.
private const val FADE_IN = 250f
private const val DRAW_FROM = 300f
private const val DRAW_TO = 2600f
private const val START_PULSE_TO = 1100f
private const val FINISH_PULSE_TO = 3400f
private const val COUNT_FROM = 1100f
private const val COUNT_TO = 2900f
private const val LINE_FROM = 3000f
private const val LINE_TO = 3500f
private const val SETTLE_FROM = 5600f
private const val END = 6200f
private const val MAX_STEP_MS = 50f

/** Sits above the app: finds an activity that needs its finish animation, and plays requests. */
@Composable
fun FinishHost(onSettled: (runId: String) -> Unit) {
    val container = LocalContext.current.appContainer
    val request by FinishShow.requests.collectAsState()
    val runs by container.runs.log.collectAsState()
    // Each time the app comes to the front, and whenever a new activity is saved while it's open.
    fun check() {
        if (FinishShow.playing) return
        val all = container.runs.log.value.runs
        val due = FinishShow.due(all, container.settings.value.finishShownFor, System.currentTimeMillis()) ?: return
        container.appScope.launch { container.settings.update { it.copy(finishShownFor = due.id) } }
        FinishShow.requests.value = FinishShow.Request(due, FinishLines.pick(due, all))
    }
    LifecycleResumeEffect(Unit) { check(); onPauseOrDispose { } }
    LaunchedEffect(runs.runs.size) { check() }
    request?.let { r ->
        key(r.id) {
            FinishOverlay(r, onDone = {
                if (FinishShow.requests.value?.id == r.id) FinishShow.requests.value = null
                if (r.preview || r.replay) Daybreak.playPending()
                else container.appScope.launch {
                    com.tsuyoku.ui.badges.BadgeCenter.working = true
                    // Item 12: personal bests and new badges play after the finish, before the summary.
                    val items = com.tsuyoku.ui.badges.BadgeCenter.forRun(container, r.run)
                    container.badges.markCelebrated(items.mapNotNull { it.id }.toSet())
                    com.tsuyoku.ui.badges.BadgeCenter.working = false
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (items.isEmpty()) { onSettled(r.run.id); Daybreak.playPending() }
                        else com.tsuyoku.ui.badges.BadgeShow.play(com.tsuyoku.ui.badges.BadgeShow.Request(items, then = { onSettled(r.run.id) }))
                    }
                }
            })
        }
    }
}

/** What a run recorded with a mock location says about itself. */
internal fun mockNote(run: SavedRun): String =
    if (com.tsuyoku.data.RunBests.genuine(run)) "Mock location was on (counted in this debug build)."
    else "Mock location was on: no medals or personal bests."

/** Route points projected to 0..1 (aspect kept), plus cumulative lengths for drawing a fraction. */
internal class RouteShape(segments: List<List<RunPoint>>) {
    val xs: FloatArray
    val ys: FloatArray
    /** Index where each segment starts (gaps from pauses are not drawn). */
    val breaks: Set<Int>
    /** Indexes whose line from the previous point is an estimate across a signal gap. */
    val gaps: Set<Int>
    val cum: FloatArray
    val total: Float
    val aspect: Float
    /** The kept points' real positions, for placing the route on the finish map. */
    val lats: DoubleArray
    val lons: DoubleArray

    init {
        val raw = segments.filter { it.isNotEmpty() }
        val all = raw.flatten()
        // At most ~500 points: plenty for a phone-wide drawing, cheap at 120 Hz.
        val step = maxOf(1, all.size / 500)
        val kept = ArrayList<Pair<Int, RunPoint>>()
        val starts = HashSet<Int>()
        raw.forEach { seg ->
            starts += kept.size
            seg.forEachIndexed { i, p ->
                if (i % step == 0 || i == seg.lastIndex || p.gap || seg.getOrNull(i + 1)?.gap == true) kept += kept.size to p
            }
        }
        val lat0 = all.firstOrNull()?.lat ?: 0.0
        val kx = cos(Math.toRadians(lat0))
        val px = kept.map { (it.second.lon * kx).toFloat() }
        val py = kept.map { (-it.second.lat).toFloat() }
        val minX = px.minOrNull() ?: 0f; val maxX = px.maxOrNull() ?: 0f
        val minY = py.minOrNull() ?: 0f; val maxY = py.maxOrNull() ?: 0f
        val w = maxOf(maxX - minX, 1e-9f); val h = maxOf(maxY - minY, 1e-9f)
        val s = maxOf(w, h)
        aspect = w / h
        xs = FloatArray(px.size) { ((px[it] - minX) / s) + (1f - w / s) / 2f }
        ys = FloatArray(py.size) { ((py[it] - minY) / s) + (1f - h / s) / 2f }
        breaks = starts
        gaps = kept.indices.filterTo(HashSet()) { kept[it].second.gap }
        lats = DoubleArray(kept.size) { kept[it].second.lat }
        lons = DoubleArray(kept.size) { kept[it].second.lon }
        cum = FloatArray(xs.size)
        for (i in 1 until xs.size) {
            cum[i] = cum[i - 1] + if (i in breaks) 0f else hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        }
        total = cum.lastOrNull() ?: 0f
    }

    val drawable: Boolean get() = xs.size >= 2 && total > 0f
}

@Composable
private fun FinishOverlay(request: FinishShow.Request, onDone: () -> Unit) {
    val reduce = rememberReduceMotion()
    val view = LocalView.current
    val run = request.run
    // The smoothed line replaces the live one as soon as it's saved.
    val saved by LocalContext.current.appContainer.runs.log.collectAsState()
    val segments = saved.runs.firstOrNull { it.id == run.id }?.shownSegments ?: run.shownSegments
    val shape = remember(segments) { RouteShape(segments) }
    val clock = remember { mutableFloatStateOf(if (reduce) LINE_TO else 0f) }
    val done = remember { booleanArrayOf(false) }
    fun finish() { if (!done[0]) { done[0] = true; onDone() } }
    fun skip() {
        // Tap: straight to the end, then settle.
        if (clock.floatValue < SETTLE_FROM) clock.floatValue = SETTLE_FROM else finish()
    }

    LaunchedEffect(Unit) {
        if (reduce) {
            // Animations off: the finished picture, still, for a moment (tap continues).
            if (request.preview) return@LaunchedEffect // the preview waits for a tap
            kotlinx.coroutines.delay(3_500)
            finish()
            return@LaunchedEffect
        }
        var last = -1L
        var prev = 0f
        while (clock.floatValue < END) {
            withFrameNanos { now ->
                if (last > 0) clock.floatValue += min((now - last) / 1_000_000f, MAX_STEP_MS)
                last = now
                // The preview stops on the finished picture until a tap (which closes it).
                if (request.preview) clock.floatValue = min(clock.floatValue, SETTLE_FROM)
            }
            val t = clock.floatValue
            haptics(view, prev, t, shape.drawable)
            prev = t
        }
        finish()
    }
    BackHandler { finish() }
    var box by remember { mutableStateOf<Rect?>(null) }
    var onMap by remember { mutableStateOf<List<Offset>?>(null) }

    val pace = RunMath.paceSecPerKm(run.distanceM, run.activeDurationMs)
    val description = "${run.kind.label} finished: ${RunMath.formatKm(run.distanceM)} km in ${formatDuration(run.activeDurationMs)}" +
        (pace?.let { ", ${RunMath.formatPace(it)} per ${com.tsuyoku.data.Units.distUnit}" } ?: "") + ". ${request.line}. Tap to continue."

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val t = clock.floatValue
                alpha = if (t < FADE_IN) t / FADE_IN else 1f - seg(t, SETTLE_FROM, END)
            }
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { skip() }
            .semantics { contentDescription = description },
    ) {
        if (shape.drawable) FinishMap(shape, box, onPlaced = { onMap = it })
        // OpenStreetMap's licence asks for credit wherever its map is shown.
        if (shape.drawable) Text(
            "© OpenMapTiles © OpenStreetMap contributors",
            style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
        )
        Canvas(Modifier.fillMaxSize().onSizeChanged { box = routeBox(it.width.toFloat(), it.height.toFloat()) }) {
            drawRoute(shape, clock.floatValue, onMap)
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Text(
                run.kind.label.uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                color = RouteGreen,
                modifier = Modifier.graphicsLayer { alpha = seg(clock.floatValue, COUNT_FROM - 300, COUNT_FROM) },
            )
            CountUp(clock, 0) { f -> RunMath.formatKm(run.distanceM * f) to com.tsuyoku.data.Units.distUnit }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(Modifier.weight(1f)) { CountUp(clock, 1, small = true) { f -> formatDuration((run.activeDurationMs * f).toLong()) to "time" } }
                Box(Modifier.weight(1f)) {
                    CountUp(clock, 2, small = true) { f ->
                        // Pace counts down from slow to the real pace.
                        (pace?.let { RunMath.formatPace(it * (1 + 2 * (1 - f))) } ?: "–") to "min per ${com.tsuyoku.data.Units.distUnit}"
                    }
                }
            }
            // The smoothed run has the same figure; estimates are never passed off as measured.
            if (run.estimatedM >= 10) Text(
                "incl. ${RunMath.formatKm(run.estimatedM)} ${com.tsuyoku.data.Units.distUnit} estimated",
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.graphicsLayer { alpha = seg(clock.floatValue, COUNT_TO, LINE_FROM) },
            )
            if (run.mockLocation) Text(
                mockNote(run), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.graphicsLayer { alpha = seg(clock.floatValue, COUNT_TO, LINE_FROM) },
            )
            Text(
                request.line,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.padding(top = 18.dp).graphicsLayer {
                    val a = seg(clock.floatValue, LINE_FROM, LINE_TO)
                    alpha = a
                    translationY = (1f - a) * 12.dp.toPx()
                },
            )
            Text(
                if (request.preview) "Preview. Tap to close" else "Tap to continue",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp).graphicsLayer { alpha = seg(clock.floatValue, LINE_TO, LINE_TO + 600) },
            )
        }
        // Item 18, Lucky 777: a run of exactly 7.77 km gets confetti once the line is drawn.
        if (com.tsuyoku.ui.eggs.Eggs.lucky777(run.distanceM) && clock.floatValue >= LINE_TO) com.tsuyoku.ui.eggs.ConfettiBurst()
    }
}

/** A number that counts up with the timeline; [index] staggers the three stats. */
@Composable
private fun CountUp(clock: androidx.compose.runtime.FloatState, index: Int, small: Boolean = false, text: (Float) -> Pair<String, String>) {
    val from = COUNT_FROM + index * 180f
    val t = clock.floatValue
    val f = easeOut(seg(t, from, COUNT_TO))
    val (value, label) = text(f)
    Column(Modifier.graphicsLayer { alpha = seg(clock.floatValue, from - 200, from + 100) }.padding(top = if (small) 10.dp else 4.dp)) {
        Text(
            value,
            style = if (small) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp, lineHeight = 76.sp),
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f))
    }
}

private fun haptics(view: View, prev: Float, now: Float, route: Boolean) {
    fun crossed(at: Float) = prev < at && now >= at
    if (route && crossed(DRAW_FROM)) com.tsuyoku.ui.components.Haptics.tick(view)
    for (i in 0..2) if (crossed(COUNT_TO - (2 - i) * 120f)) com.tsuyoku.ui.components.Haptics.tick(view)
    if (crossed(DRAW_TO)) com.tsuyoku.ui.components.Haptics.success(view)
}

/** Where the route is framed: a square in the upper part, above the numbers. */
private fun routeBox(w: Float, h: Float): Rect {
    val boxSize = min(w * 0.84f, h * 0.46f)
    val left = (w - boxSize) / 2f
    val top = h * 0.08f + (h * 0.5f - boxSize) / 2f
    return Rect(left, top, left + boxSize, top + boxSize)
}

private fun DrawScope.drawRoute(shape: RouteShape, t: Float, onMap: List<Offset>?) {
    val b = routeBox(size.width, size.height)
    val boxSize = b.width
    val left = b.left
    val top = b.top
    // On the map, each point sits on its real street; offline, the plain square drawing.
    val placed = onMap?.takeIf { it.size == shape.xs.size }
    fun p(i: Int) = placed?.get(i) ?: Offset(left + shape.xs[i] * boxSize, top + shape.ys[i] * boxSize)
    val dp = density

    if (!shape.drawable) {
        // No route (indoors, very short): a single pulsing point.
        val c = Offset(size.width / 2f, top + boxSize / 2f)
        pulse(c, RouteGreen, seg(t, DRAW_FROM, DRAW_TO), dp)
        drawCircle(RouteGreen, 7f * dp, c)
        return
    }
    val drawn = easeInOut(seg(t, DRAW_FROM, DRAW_TO)) * shape.total
    var head = p(0)
    var headColor = RouteBlue
    // Glow underneath, then the line, colour running blue → green along the route.
    for (pass in 0..2) {
        val width = when (pass) { 0 -> 16f; 1 -> 8f; else -> 3.5f } * dp
        val alphaMul = when (pass) { 0 -> 0.14f; 1 -> 0.3f; else -> 1f }
        for (i in 1 until shape.xs.size) {
            if (i in shape.breaks) continue
            val a0 = shape.cum[i - 1]
            if (a0 >= drawn) break
            val a1 = shape.cum[i]
            val frac = if (a1 > drawn && a1 > a0) (drawn - a0) / (a1 - a0) else 1f
            val s = p(i - 1); val e0 = p(i)
            val e = Offset(s.x + (e0.x - s.x) * frac, s.y + (e0.y - s.y) * frac)
            val color = lerp(RouteBlue, RouteGreen, (a0 / shape.total).coerceIn(0f, 1f))
            // A signal gap is an estimate: dashed, with no glow.
            val gap = i in shape.gaps
            if (!gap || pass == 2) drawLine(
                color.copy(alpha = alphaMul), s, e, strokeWidth = width, cap = StrokeCap.Round,
                pathEffect = if (gap) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(7f * dp, 9f * dp)) else null,
            )
            if (pass == 2) { head = e; headColor = color }
        }
    }
    val start = p(0)
    val end = p(shape.xs.lastIndex)
    pulse(start, RouteBlue, seg(t, DRAW_FROM, START_PULSE_TO), dp)
    drawCircle(RouteBlue, 5f * dp, start)
    if (t < DRAW_TO + 150f) {
        // Bright head.
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), headColor.copy(alpha = 0.5f), Color.Transparent), head, 18f * dp), 18f * dp, head)
        drawCircle(Color.White, 4f * dp, head)
    }
    if (t >= DRAW_TO) {
        pulse(end, RouteGreen, seg(t, DRAW_TO, FINISH_PULSE_TO), dp)
        drawCircle(RouteGreen, 6f * dp, end)
    }
}

/** An expanding, fading ring; [f] runs 0 → 1. */
private fun DrawScope.pulse(c: Offset, color: Color, f: Float, dp: Float) {
    if (f <= 0f || f >= 1f) return
    val e = easeOut(f)
    drawCircle(color.copy(alpha = (1f - f) * 0.8f), (6f + 34f * e) * dp, c, style = Stroke(2.5f * dp))
    drawCircle(color.copy(alpha = (1f - f) * 0.25f), (6f + 20f * e) * dp, c)
}

private fun seg(v: Float, a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)
private fun easeInOut(t: Float) = if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f

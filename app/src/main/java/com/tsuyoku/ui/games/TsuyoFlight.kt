package com.tsuyoku.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlin.math.abs
import kotlin.random.Random

/**
 * Tsuyo Flight (Part 2): an original side-scrolling flyer starring Tsuyo. Tsuyo flies through
 * gaps between royal-blue pillars with lime caps. Pure model, no drawing: units are play-area
 * widths across (x) and down (y); the area is [height] widths tall.
 *
 * Two modes:
 *  - [Mode.TAP]: each tap gives a lift, gravity pulls down; touching a pillar or the floor ends
 *    the run. For waiting on GPS.
 *  - [Mode.REP]: your rep angle sets how high Tsuyo flies ([repHeight], 0 = start position,
 *    1 = your own full range, never more). Gaps are wide, the scroll is slow and Tsuyo's climb is
 *    speed-limited, so rushing reps or going deeper than your range never helps. Bumping a
 *    pillar only costs that gate: there is no game over in the middle of a set.
 *
 * The step is fixed (1/240 s), so it plays the same at 60, 90 or 120 Hz.
 */
class TsuyoFlight(val mode: Mode, height: Float = 1.6f, seed: Int = 1) {
    enum class Mode { TAP, REP }

    /** One gate: a pillar pair at [x] with an opening centred on [gapY]. */
    class Gate(var x: Float, val gapY: Float, val gap: Float, var passed: Boolean = false, var bumped: Boolean = false)

    var height: Float = height
        set(v) {
            val n = v.coerceAtLeast(0.6f)
            val changed = abs(n - field) > 0.01f
            field = n
            // The screen's real shape arrives after the first frame: lay the gates out again for it
            // if nothing has happened yet.
            if (changed && (waiting || time < 0.3f) && score == 0) reset()
        }
    private val rnd = Random(seed)

    /** Tsuyo's centre. */
    val x = TSUYO_X
    var y = height * 0.45f
        private set
    var vy = 0f
        private set
    val gates = ArrayList<Gate>()
    var score = 0
        private set
    var over = false
        private set
    /** Seconds since the run started; the first gate arrives after a calm lead-in. */
    var time = 0f
        private set
    /** Seconds since the last bump (REP), for a short blink. */
    var sinceBump = 99f
        private set
    /** True until the first tap (TAP mode waits for you). */
    var waiting = mode == Mode.TAP
        private set

    /** REP mode input, 0..1: where your rep is between the start position and your own full range. */
    var repHeight = 0f
        set(v) { field = v.coerceIn(0f, 1f) }

    val speed: Float get() = if (mode == Mode.TAP) TAP_SPEED else REP_SPEED
    val gapSize: Float get() = if (mode == Mode.TAP) TAP_GAP * height else REP_GAP * height
    private val spacing: Float get() = if (mode == Mode.TAP) TAP_SPACING else REP_SPACING

    init { reset() }

    fun reset() {
        gates.clear(); score = 0; over = false; time = 0f; vy = 0f; sinceBump = 99f
        y = height * 0.45f
        waiting = mode == Mode.TAP
        var gx = 1.25f
        var last = 0.5f
        repeat(4) { gates += newGate(gx, last).also { last = it.gapY / height }; gx += spacing }
    }

    /**
     * Gap centres, as a fraction of the height. TAP: random, but never further than a comfortable
     * climb from the last one. REP: alternating high and low, so each gate asks for one calm rep.
     */
    private fun newGate(atX: Float, lastFrac: Float): Gate {
        val frac = if (mode == Mode.REP) {
            if (lastFrac >= 0.5f) 0.24f + rnd.nextFloat() * 0.08f else 0.68f + rnd.nextFloat() * 0.08f
        } else {
            (lastFrac + (rnd.nextFloat() - 0.5f) * 0.5f).coerceIn(0.28f, 0.72f)
        }
        return Gate(atX, frac * height, gapSize)
    }

    /** A tap: starts the run, gives a lift, or restarts after a short pause once it's over. */
    fun tap(): Boolean {
        if (mode != Mode.TAP) return false
        if (over) {
            if (time < RESTART_AFTER) return false
            reset(); waiting = false; vy = FLAP
            return true
        }
        waiting = false
        vy = FLAP
        return true
    }

    /** What happened in a step, for haptics and sound. */
    enum class Event { NONE, PASSED, BUMPED, CRASHED }

    /** Advances [dt] seconds (any frame rate) in fixed steps. */
    fun step(dt: Float): Event {
        var out = Event.NONE
        var left = dt.coerceIn(0f, 0.1f)
        while (left > 0f) {
            val h = minOf(STEP, left)
            left -= h
            val e = fixedStep(h)
            if (e.ordinal > out.ordinal) out = e
        }
        return out
    }

    private fun fixedStep(h: Float): Event {
        if (over) { time += h; return Event.NONE }
        if (waiting) { time = 0f; y = height * 0.45f; return Event.NONE }
        time += h
        sinceBump += h
        // Vertical motion.
        if (mode == Mode.TAP) {
            vy = (vy + GRAVITY * h).coerceAtMost(MAX_FALL)
            y += vy * h
            if (y < RADIUS) { y = RADIUS; vy = 0f }
        } else {
            // Ease towards the height your rep asks for, at a capped speed: a fast rep is no faster here.
            val target = height * (REP_LOW - (REP_LOW - REP_HIGH) * repHeight)
            val want = (target - y) * REP_EASE
            vy = want.coerceIn(-REP_MAX_SPEED * height, REP_MAX_SPEED * height)
            y += vy * h
        }
        if (mode == Mode.TAP && y > height - RADIUS) { y = height - RADIUS; over = true; time = 0f; return Event.CRASHED }
        // Gates scroll left.
        var event = Event.NONE
        for (g in gates) {
            g.x -= speed * h
            val inX = abs(g.x - x) < PILLAR_W / 2 + RADIUS * 0.8f
            val inGap = abs(y - g.gapY) < g.gap / 2 - RADIUS * 0.8f
            if (inX && !inGap && !g.bumped) {
                if (mode == Mode.TAP) { over = true; time = 0f; return Event.CRASHED }
                g.bumped = true; sinceBump = 0f; event = Event.BUMPED
            }
            if (!g.passed && g.x + PILLAR_W / 2 < x - RADIUS) {
                g.passed = true
                if (!g.bumped) { score++; if (event == Event.NONE) event = Event.PASSED }
            }
        }
        if (gates.first().x < -PILLAR_W) {
            val last = gates.last()
            gates.removeAt(0)
            gates += newGate(last.x + spacing, last.gapY / height)
        }
        return event
    }

    companion object {
        const val STEP = 1f / 240f
        const val TSUYO_X = 0.3f
        /** Tsuyo's collision radius (widths); a little smaller than he looks, to be kind. */
        const val RADIUS = 0.045f
        const val PILLAR_W = 0.14f
        const val GRAVITY = 1.9f
        const val FLAP = -0.72f
        const val MAX_FALL = 1.2f
        const val TAP_SPEED = 0.30f
        const val TAP_GAP = 0.27f
        const val TAP_SPACING = 0.78f
        /** Rep mode: slow scroll and wide gaps (gentle), about one gate per 4 s rep. */
        const val REP_SPEED = 0.17f
        const val REP_GAP = 0.40f
        const val REP_SPACING = 0.7f
        const val REP_LOW = 0.80f
        const val REP_HIGH = 0.20f
        const val REP_EASE = 5f
        /** Fastest climb or drop in rep mode, in heights a second. */
        const val REP_MAX_SPEED = 0.55f
        const val RESTART_AFTER = 0.6f

        /**
         * Where a rep angle sits in your own range: 0 at the start position, 1 at your full range
         * (or further, which counts the same: deeper than your range earns nothing).
         */
        fun repHeight(angle: Double, start: Double, full: Double): Float {
            if (abs(start - full) < 1) return 0f
            return ((start - angle) / (start - full)).toFloat().coerceIn(0f, 1f)
        }
    }
}

/** Play limits for rep mode (Part 2): teens get a shorter, smaller session. */
object FlightLimits {
    fun maxSeconds(teen: Boolean) = if (teen) 180 else 300
    fun maxReps(teen: Boolean) = if (teen) 15 else 40
}

/** Local best scores (this phone only, never backed up): one per mode. */
object FlightScores {
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("tsuyo_flight", android.content.Context.MODE_PRIVATE)
    fun best(c: android.content.Context, mode: TsuyoFlight.Mode) = prefs(c).getInt(mode.name, 0)
    /** Saves [score] if it beats the best; returns true when it did. */
    fun offer(c: android.content.Context, mode: TsuyoFlight.Mode, score: Int): Boolean {
        if (score <= best(c, mode)) return false
        prefs(c).edit().putInt(mode.name, score).apply()
        return true
    }
}

/**
 * Tsuyo Flight on screen. TAP: tap anywhere to fly. REP: [repHeight] (0..1) steers, and
 * [onStop] shows a Stop button the whole time. A fixed-step model under a frame clock, so it's
 * smooth at 120 Hz; haptics on lift, gates and bumps. With "remove animations" there's no tilt,
 * no trail and no score pop, and a TAP game only moves once you tap.
 */
@androidx.compose.runtime.Composable
fun TsuyoFlightGame(
    mode: TsuyoFlight.Mode,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    repHeight: Float = 0f,
    onStop: (() -> Unit)? = null,
    caption: String? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val reduce = com.tsuyoku.ui.components.rememberReduceMotion()
    val game = androidx.compose.runtime.remember(mode) { TsuyoFlight(mode, seed = (System.nanoTime() % 10_000).toInt()) }
    var frame by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var best by androidx.compose.runtime.remember(mode) { androidx.compose.runtime.mutableIntStateOf(FlightScores.best(context, mode)) }
    var newBest by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val input by androidx.compose.runtime.rememberUpdatedState(repHeight)
    // Rep mode: the score is kept when you stop or leave.
    androidx.compose.runtime.DisposableEffect(game) { onDispose { FlightScores.offer(context, mode, game.score) } }
    GameLoop { dt ->
        if (mode == TsuyoFlight.Mode.REP) game.repHeight = input
        when (game.step(dt)) {
            TsuyoFlight.Event.PASSED -> com.tsuyoku.ui.components.Haptics.tick(view)
            TsuyoFlight.Event.BUMPED -> com.tsuyoku.ui.components.Haptics.tap(view)
            TsuyoFlight.Event.CRASHED -> {
                com.tsuyoku.ui.components.Haptics.warning(view)
                if (FlightScores.offer(context, mode, game.score)) { best = game.score; newBest = true } else newBest = false
            }
            TsuyoFlight.Event.NONE -> Unit
        }
        frame++
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier
            .semantics { contentDescription = "Tsuyo Flight. Score ${game.score}. Best $best." + if (mode == TsuyoFlight.Mode.TAP) " Tap to fly." else " Your reps steer Tsuyo." }
            .pointerInput(game) {
                if (mode == TsuyoFlight.Mode.TAP) detectTapGestures(onPress = { if (game.tap()) { com.tsuyoku.ui.components.Haptics.tick(view); newBest = false } })
            },
    ) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        if (wPx > 0) game.height = hPx / wPx
        Canvas(androidx.compose.ui.Modifier.fillMaxSize()) {
            frame // redraw every frame
            val u = size.width
            // Soft floor line and the pillars: royal blue with lime caps.
            drawLine(TsuyokuColors.Lime.copy(alpha = 0.25f), Offset(0f, size.height - 1.dp.toPx()), Offset(size.width, size.height - 1.dp.toPx()), 2.dp.toPx())
            for (g in game.gates) {
                val left = (g.x - TsuyoFlight.PILLAR_W / 2) * u
                val w = TsuyoFlight.PILLAR_W * u
                val topEnd = (g.gapY - g.gap / 2) * u
                val bottomStart = (g.gapY + g.gap / 2) * u
                val body = if (g.bumped) TsuyokuColors.GradientBottom.copy(alpha = 0.5f) else TsuyokuColors.GradientMid
                val r = CornerRadius(w * 0.3f)
                drawRoundRect(body, Offset(left, -r.x), Size(w, topEnd + r.x), r)
                drawRoundRect(body, Offset(left, bottomStart), Size(w, size.height - bottomStart + r.x), r)
                val cap = if (g.passed && !g.bumped) TsuyokuColors.Lime else TsuyokuColors.Lime.copy(alpha = 0.75f)
                val ch = 10.dp.toPx()
                drawRoundRect(cap, Offset(left - 3.dp.toPx(), topEnd - ch), Size(w + 6.dp.toPx(), ch), CornerRadius(ch / 2))
                drawRoundRect(cap, Offset(left - 3.dp.toPx(), bottomStart), Size(w + 6.dp.toPx(), ch), CornerRadius(ch / 2))
            }
            // A short trail behind Tsuyo while flying.
            if (!reduce && !game.waiting && !game.over) for (k in 1..4) {
                drawCircle(TsuyokuColors.Lime.copy(alpha = 0.16f - k * 0.03f), (5 - k).dp.toPx(), Offset((game.x - k * 0.035f) * u, (game.y - game.vy * k * 0.03f) * u))
            }
        }
        // Tsuyo himself: the real mascot, tilted with his speed.
        val size = maxWidth * (TsuyoFlight.RADIUS * 2.6f)
        val blink = game.sinceBump < 0.6f && ((game.sinceBump * 10).toInt() % 2 == 0)
        com.tsuyoku.ui.components.Tsuyo(
            if (game.over) com.tsuyoku.ui.components.TsuyoMood.RESTING else if (game.score > 0 && game.gates.any { it.passed && game.x - it.x < 0.25f }) com.tsuyoku.ui.components.TsuyoMood.CHEERING else com.tsuyoku.ui.components.TsuyoMood.FOCUSED,
            width = size, still = true,
            modifier = androidx.compose.ui.Modifier
                .offset { androidx.compose.ui.unit.IntOffset(((game.x * wPx) - size.toPx() / 2).toInt(), ((game.y * wPx) - size.toPx() / 2).toInt()) }
                .graphicsLayer { rotationZ = if (reduce) 0f else (game.vy * 40f).coerceIn(-25f, 40f); alpha = if (blink) 0.35f else 1f },
        )
        // Score, best, and what to do.
        androidx.compose.foundation.layout.Column(
            androidx.compose.ui.Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("${game.score}", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
            Text(
                when {
                    game.over -> if (newBest) "New best! Tap to fly again" else "Best $best · Tap to fly again"
                    game.waiting -> caption ?: "Tap to fly Tsuyo through the gaps"
                    else -> "Best $best"
                },
                style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Muted,
            )
        }
        if (onStop != null) Text(
            "Stop", color = TsuyokuColors.Ink, style = MaterialTheme.typography.titleSmall,
            modifier = androidx.compose.ui.Modifier.align(Alignment.TopEnd).padding(10.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(TsuyokuColors.Lime)
                .clickable(role = androidx.compose.ui.semantics.Role.Button) { onStop() }
                .padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

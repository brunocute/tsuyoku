package com.tsuyoku.run

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A location fix. [timeMs] must be monotonic (elapsed-realtime based), not wall clock. Speed,
 * its accuracy and bearing come from the GNSS Doppler measurement when the phone provides them.
 */
data class GpsFix(
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
    val timeMs: Long,
    val wallTimeMs: Long = timeMs,
    val speedMps: Float? = null,
    val speedAccMps: Float? = null,
    val bearingDeg: Float? = null,
    /** Seen by the run screen just before Start; set when reading a raw log back. */
    val warmup: Boolean = false,
    /** Satellites used, and mean signal of the four strongest, when this fix came (raw log only). */
    val satsUsed: Int? = null,
    val cn0Top4: Float? = null,
    /** The step counter's running total when this fix came, if the phone shares it. */
    val steps: Long? = null,
    /** Android says a mock location app made this position up. */
    val mock: Boolean = false,
)

/** A stretch of a run when it was recording, as the wall times of its first and last fix. */
@Serializable
data class TimeSpan(val fromMs: Long, val toMs: Long)

/** Where distance had been counted to, so a run Android interrupted can bridge the gap. */
@Serializable
data class LastFix(val lat: Double, val lon: Double, val wallMs: Long, val moving: Boolean, val bearingDeg: Double? = null, val steps: Long? = null)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class RunPoint(
    val lat: Double,
    val lon: Double,
    val tMs: Long,
    /** The line from the previous point to this one is an estimate across a signal gap. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val gap: Boolean = false,
    /** Metres counted for the gap this point ends (on the point the signal came back at). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val gapM: Double = 0.0,
)

/** The recorded stretches of a route, for drawing solid. */
fun solidLines(segments: List<List<RunPoint>>): List<List<RunPoint>> = segments.flatMap { seg ->
    val out = mutableListOf<MutableList<RunPoint>>()
    for (p in seg) if (p.gap || out.isEmpty()) out += mutableListOf(p) else out.last() += p
    out
}

/** The estimated lines across signal gaps, for drawing dashed. */
fun estimatedLines(segments: List<List<RunPoint>>): List<List<RunPoint>> =
    segments.flatMap { seg -> seg.zipWithNext().filter { it.second.gap }.map { listOf(it.first, it.second) } }

object RunMath {
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** Great-circle distance in metres. */
    fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Initial compass bearing from point 1 to point 2, in degrees 0..360 (0 = north). */
    fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(kotlin.math.atan2(y, x)) + 360.0) % 360.0
    }

    /** Seconds per kilometre, or null when there isn't enough distance to be meaningful. */
    fun paceSecPerKm(distanceM: Double, durationMs: Long, minDistanceM: Double = 20.0): Double? =
        if (distanceM < minDistanceM || durationMs <= 0) null else (durationMs / 1000.0) / (distanceM / 1000.0)

    /** 5'24" style pace, "–" when unknown or absurdly slow (walking breaks etc). */
    fun formatPace(secPerKm: Double?): String {
        if (secPerKm == null || !secPerKm.isFinite() || secPerKm > 60 * 60) return "–"
        val total = com.tsuyoku.data.Units.pace(secPerKm).roundToLong()
        return "%d'%02d\"".format(total / 60, total % 60)
    }

    /** Kilometres (or miles, with imperial units) to 2 decimals. */
    fun formatKm(distanceM: Double): String = com.tsuyoku.data.Units.distText(distanceM)
}

enum class RunState { IDLE, RUNNING, PAUSED, FINISHED }

/** A run in progress, saved every few seconds so it survives Android closing the app. */
@Serializable
data class RunCheckpoint(
    val runId: String,
    val startedAtWallMs: Long,
    val savedAtWallMs: Long,
    /** RUNNING or PAUSED when it was saved. */
    val state: RunState,
    val activeMs: Long,
    val distanceM: Double,
    val movingMs: Long,
    val segments: List<List<RunPoint>>,
    /** Moving time per speed bucket (decimetres per second → ms), for calories. */
    val speedBuckets: Map<Int, Long> = emptyMap(),
    val rawLogFile: String? = null,
    /** Walk, brisk walk or run (older checkpoints: run). */
    val kind: com.tsuyoku.data.ActivityKind = com.tsuyoku.data.ActivityKind.RUN,
    /** Item 11: the activity being raced, and when you crossed its finish (active ms). */
    val ghostId: String? = null,
    val ghostFinishedAtMs: Long? = null,
    val activeSpans: List<TimeSpan> = emptyList(),
    /** Part of [distanceM] that was estimated across signal gaps. */
    val estimatedM: Double = 0.0,
    val lastFix: LastFix? = null,
    /** GPS distance and steps over good stretches, for this run's stride. */
    val strideM: Double = 0.0,
    val strideSteps: Long = 0,
    val mockLocation: Boolean = false,
)

/**
 * Pure run bookkeeping: active time excluding pauses, smoothed distance from [GpsSmoother], the
 * route as segments (a pause or re-anchor starts a new one so the line doesn't jump), current
 * pace, and time spent moving at each speed. All times are monotonic milliseconds.
 */
class RunTracker(private val smoother: GpsSmoother = GpsSmoother()) {
    var state = RunState.IDLE
        private set
    var distanceM = 0.0
        private set
    /** Part of [distanceM] estimated across signal gaps. */
    var estimatedM = 0.0
        private set
    /** Faster than this across a gap was no walk or run; see [gapSpeedFor]. */
    var maxGapSpeedMps = RUN_GAP_MPS
    /** Any position of this run was mocked. */
    var mockLocation = false
        private set
    /** Step counter at the last accepted fix, and distance and steps over good stretches. */
    private var lastSteps: Long? = null
    private var strideM = 0.0
    private var strideSteps = 0L
    /** Metres per step on this run, once at least [STRIDE_MIN_M] of good GPS has been walked. */
    private val strideLength: Double?
        get() = if (strideM >= STRIDE_MIN_M && strideSteps > 0) (strideM / strideSteps).takeIf { it in 0.3..2.5 } else null
    /** Time actually moving (standing still and pauses excluded). */
    var movingMs = 0L
        private set
    private val _segments = mutableListOf<MutableList<RunPoint>>()
    val segments: List<List<RunPoint>> get() = _segments

    private var activeBeforeMs = 0L
    private var runningSinceMs: Long? = null
    /** (monotonic time, cumulative distance) for current pace. */
    private val recent = ArrayDeque<Pair<Long, Double>>()
    private var lastMovingMs: Long? = null
    private var lastAcceptedMs: Long? = null
    private var wasMoving = false
    /** Time of the last warm-up fix, until the first fix of the run is counted. */
    private var primedAtMs: Long? = null
    private val buckets = mutableMapOf<Int, Long>()
    /** (fix time, moving speed) over the last few minutes, for suggesting a different kind. */
    private val recentSpeeds = ArrayDeque<Pair<Long, Double>>()

    private val _activeSpans = mutableListOf<TimeSpan>()
    /** When the run was recording, for [RouteSmoother] to pick its fixes out of the raw log. */
    val activeSpans: List<TimeSpan> get() = _activeSpans.toList()
    private var spanOpen = false

    /** The newest smoothed position. */
    var position: GpsSmoother.Result.Accepted? = null
        private set
    var acceptedFixes = 0
        private set
    var rejectedFixes = 0
        private set
    var lastReason: String? = null
        private set
    val acquiring: Boolean get() = !smoother.locked
    val moving: Boolean get() = smoother.moving
    /** A fix (good or weak) has been used in the last few seconds. */
    fun fixUsedLately(nowMs: Long): Boolean = lastAcceptedMs?.let { nowMs - it <= STOPPED_AFTER_MS } == true

    /** Moving time per speed bucket (dm/s → ms). */
    val speedBuckets: Map<Int, Long> get() = buckets

    fun start(nowMs: Long) {
        check(state == RunState.IDLE) { "already started" }
        state = RunState.RUNNING
        runningSinceMs = nowMs
        _segments += mutableListOf<RunPoint>()
    }

    fun pause(nowMs: Long) {
        if (state != RunState.RUNNING) return
        activeBeforeMs += nowMs - (runningSinceMs ?: nowMs)
        runningSinceMs = null
        state = RunState.PAUSED
        spanOpen = false
        recent.clear()
        lastMovingMs = null
    }

    fun resume(nowMs: Long) {
        if (state != RunState.PAUSED) return
        state = RunState.RUNNING
        runningSinceMs = nowMs
        smoother.breakSegment()
        lastAcceptedMs = null
        wasMoving = false
        _segments += mutableListOf<RunPoint>()
    }

    fun stop(nowMs: Long) {
        if (state == RunState.RUNNING) pause(nowMs)
        state = RunState.FINISHED
    }

    fun activeDurationMs(nowMs: Long): Long = activeBeforeMs + (runningSinceMs?.let { nowMs - it } ?: 0L)

    /** A fix from just before Start (see [GpsWarmup]): helps lock, adds no distance or points. */
    fun prime(fix: GpsFix) {
        if (state != RunState.RUNNING || acceptedFixes > 0) return
        if (fix.mock) mockLocation = true
        smoother.prime(fix)
        primedAtMs = fix.timeMs
    }

    /** Returns true if the fix was accepted. Ignored unless running. */
    fun onFix(fix: GpsFix): Boolean {
        if (state != RunState.RUNNING) return false
        if (fix.mock) mockLocation = true
        val span = _activeSpans.lastOrNull()
        if (spanOpen && span != null) _activeSpans[_activeSpans.lastIndex] = span.copy(toMs = maxOf(span.toMs, fix.wallTimeMs))
        else _activeSpans += TimeSpan(fix.wallTimeMs, fix.wallTimeMs)
        spanOpen = true
        when (val r = smoother.offer(fix)) {
            is GpsSmoother.Result.Acquiring -> { lastReason = r.reason; return false }
            is GpsSmoother.Result.Rejected -> { rejectedFixes++; lastReason = r.reason; return false }
            is GpsSmoother.Result.Accepted -> {
                if (r.gap != null) { acrossGap(fix, r, r.gap); return true }
                // A reflected fix still moves the run on, but its position was thrown away.
                if (r.deadReckoned) rejectedFixes++ else acceptedFixes++
                position = r
                if (r.newSegment && _segments.last().isNotEmpty()) _segments += mutableListOf<RunPoint>()
                val dtMs = lastAcceptedMs?.let { fix.timeMs - it } ?: 0L
                // Setting off again: pace starts over, or the stop would drag it down for 20 s.
                // The window begins after this first step, which is a one-off catch-up.
                if (r.moving && !wasMoving) recent.clear()
                val steps = fix.steps
                val stepsBefore = lastSteps
                // Good stretches only: steadily moving, accurate positions, one second to the next.
                if (r.moving && wasMoving && !r.newSegment && !r.deadReckoned && dtMs in 1..3_000 &&
                    fix.accuracyM <= SmootherConfig().goodAccuracyM && steps != null && stepsBefore != null && steps >= stepsBefore
                ) {
                    strideM += r.stepM
                    strideSteps += steps - stepsBefore
                }
                lastSteps = steps
                wasMoving = r.moving
                lastAcceptedMs = fix.timeMs
                // Already moving at Start: the first step reaches back to the last warm-up fix,
                // so only its part after Start counts.
                val share = primedAtMs?.takeIf { fix.timeMs > it }
                    ?.let { ((fix.timeMs - (runningSinceMs ?: it)).toDouble() / (fix.timeMs - it)).coerceIn(0.0, 1.0) } ?: 1.0
                primedAtMs = null
                if (r.moving && !r.newSegment) {
                    distanceM += r.stepM * share
                    // A long gap (tunnel) still counts as moving time, up to two minutes.
                    val moveMs = dtMs.coerceIn(0, 120_000)
                    movingMs += moveMs
                    if (moveMs > 0) {
                        val bucket = ((r.stepM / (moveMs / 1000.0)) * 10).toInt().coerceIn(0, 120)
                        buckets[bucket] = (buckets[bucket] ?: 0L) + moveMs
                        if (moveMs <= 5_000) {
                            recentSpeeds.addLast(fix.timeMs to r.stepM / (moveMs / 1000.0))
                            while (fix.timeMs - recentSpeeds.first().first > SPEED_WINDOW_MS) recentSpeeds.removeFirst()
                        }
                    }
                    lastMovingMs = fix.timeMs
                }
                val seg = _segments.last()
                val last = seg.lastOrNull()
                if (last == null || r.newSegment || (r.moving && (RunMath.haversineM(last.lat, last.lon, r.lat, r.lon) >= 1.0))) {
                    seg += RunPoint(r.lat, r.lon, fix.wallTimeMs)
                }
                recent.addLast(fix.timeMs to distanceM)
                while (recent.size > 2 && fix.timeMs - recent.first().first > PACE_WINDOW_MS) recent.removeFirst()
                lastReason = if (r.deadReckoned) "reflected signal, using GPS speed" else null
                return true
            }
        }
    }

    /**
     * The fix is back after a gap. A stretch you could have walked or run is added as a straight
     * line in the same segment; anything else (a bus, a phone left lying) adds nothing and starts
     * a new one.
     */
    private fun acrossGap(fix: GpsFix, r: GpsSmoother.Result.Accepted, gap: GpsSmoother.Gap) {
        acceptedFixes++
        position = r
        val seg = _segments.last()
        val plausible = seg.isNotEmpty() && (gap.movingBefore || gap.movingAfter) && gap.dtMs <= MAX_GAP_MS &&
            gap.straightM <= maxGapSpeedMps * gap.dtMs / 1000.0
        val walked = fix.steps?.let { now -> lastSteps?.let { now - it } }?.takeIf { it >= 0 }
        lastSteps = fix.steps
        val metres = if (plausible) gapMetres(gap, walked) else 0.0
        val point = RunPoint(r.lat, r.lon, fix.wallTimeMs, gap = plausible, gapM = metres)
        if (plausible) {
            seg += point
            distanceM += metres
            estimatedM += metres
            // Moving for the whole gap, unless it covered too little for that.
            val moveMs = minOf(gap.dtMs, (metres / SmootherConfig().movingSpeedMps * 1000).toLong())
            movingMs += moveMs
            if (moveMs > 0) {
                val bucket = ((metres / (moveMs / 1000.0)) * 10).toInt().coerceIn(0, 120)
                buckets[bucket] = (buckets[bucket] ?: 0L) + moveMs
            }
            if (gap.movingAfter) lastMovingMs = fix.timeMs
        } else {
            if (seg.isEmpty()) seg += point else _segments += mutableListOf(point)
            lastMovingMs = null
        }
        recent.clear()
        recent.addLast(fix.timeMs to distanceM)
        wasMoving = r.moving
        lastAcceptedMs = fix.timeMs
        lastReason = null
    }

    /**
     * The straight line, unless you came out heading another way: then the way round was longer,
     * and the steps taken say how much (never less than the line or more than your top speed).
     */
    private fun gapMetres(gap: GpsSmoother.Gap, steps: Long?): Double {
        val stride = strideLength ?: return gap.straightM
        val before = gap.bearingBefore ?: return gap.straightM
        val after = gap.bearingAfter ?: return gap.straightM
        if (steps == null || abs(BearingSmoother.angleDiff(before, after)) <= TURN_DEG) return gap.straightM
        return (steps * stride).coerceIn(gap.straightM, maxGapSpeedMps * gap.dtMs / 1000.0)
    }

    /** Median moving speed over the last [SPEED_WINDOW_MS], or null with too little to go on. */
    fun recentSpeedMps(): Double? {
        if (recentSpeeds.size < 30) return null
        val sorted = recentSpeeds.map { it.second }.sorted()
        return sorted[sorted.size / 2]
    }

    fun averagePaceSecPerKm(nowMs: Long): Double? = RunMath.paceSecPerKm(distanceM, activeDurationMs(nowMs))

    /**
     * Pace over about the last 20 s, or null ("–") once you haven't moved for
     * [STOPPED_AFTER_MS], including when no fix has arrived for that long.
     */
    fun currentPaceSecPerKm(nowMs: Long): Double? {
        val moved = lastMovingMs ?: return null
        if (nowMs - moved > STOPPED_AFTER_MS) return null
        if (recent.size < 2) return null
        val (t0, d0) = recent.first()
        val (t1, d1) = recent.last()
        return RunMath.paceSecPerKm(d1 - d0, t1 - t0, minDistanceM = 10.0)
    }

    fun checkpoint(runId: String, startedAtWallMs: Long, nowWallMs: Long, nowMs: Long, rawLogFile: String?): RunCheckpoint =
        RunCheckpoint(
            runId = runId,
            startedAtWallMs = startedAtWallMs,
            savedAtWallMs = nowWallMs,
            state = if (state == RunState.PAUSED) RunState.PAUSED else RunState.RUNNING,
            activeMs = activeDurationMs(nowMs),
            distanceM = distanceM,
            movingMs = movingMs,
            segments = _segments.map { it.toList() },
            speedBuckets = buckets.toMap(),
            rawLogFile = rawLogFile,
            activeSpans = activeSpans,
            estimatedM = estimatedM,
            lastFix = smoother.anchor()?.let { LastFix(it.lat, it.lon, nowWallMs - (nowMs - it.timeMs), it.moving, it.bearingDeg, lastSteps) },
            strideM = strideM,
            strideSteps = strideSteps,
            mockLocation = mockLocation,
        )

    companion object {
        const val PACE_WINDOW_MS = 20_000L
        const val STOPPED_AFTER_MS = 5_000L
        const val SPEED_WINDOW_MS = 3 * 60_000L
        const val WALK_GAP_MPS = 2.5
        const val RUN_GAP_MPS = 7.0
        const val MAX_GAP_MS = 15 * 60_000L
        const val STRIDE_MIN_M = 200.0
        const val TURN_DEG = 30.0

        fun gapSpeedFor(kind: com.tsuyoku.data.ActivityKind): Double =
            if (kind == com.tsuyoku.data.ActivityKind.RUN) RUN_GAP_MPS else WALK_GAP_MPS

        /**
         * A tracker carrying on from [cp], paused. Time while the app was closed isn't counted;
         * resuming starts a new segment, so the line doesn't jump across the gap.
         */
        fun restore(cp: RunCheckpoint, smoother: GpsSmoother = GpsSmoother()): RunTracker = RunTracker(smoother).apply {
            state = RunState.PAUSED
            activeBeforeMs = cp.activeMs
            distanceM = cp.distanceM
            estimatedM = cp.estimatedM
            strideM = cp.strideM
            strideSteps = cp.strideSteps
            mockLocation = cp.mockLocation
            lastSteps = cp.lastFix?.steps
            movingMs = cp.movingMs
            _segments += cp.segments.map { it.toMutableList() }
            if (_segments.isEmpty()) _segments += mutableListOf<RunPoint>()
            buckets += cp.speedBuckets
            _activeSpans += cp.activeSpans
        }

        /**
         * Carries on a run Android interrupted. One that was running still is: the time away
         * counts, and the ground covered is judged like any other signal gap. After more than
         * [MAX_GAP_MS] away (or with no position to go from) it starts a new segment instead.
         */
        fun carryOn(cp: RunCheckpoint, nowMs: Long, nowWallMs: Long, smoother: GpsSmoother = GpsSmoother()): RunTracker =
            restore(cp, smoother).apply {
                if (cp.state != RunState.RUNNING) return@apply
                val away = (nowWallMs - cp.savedAtWallMs).coerceAtLeast(0)
                val last = cp.lastFix
                if (last == null || away > MAX_GAP_MS) {
                    resume(nowMs)
                    return@apply
                }
                state = RunState.RUNNING
                activeBeforeMs = cp.activeMs + away
                runningSinceMs = nowMs
                // The same span goes on, so smoothing the log later sees the same gap.
                spanOpen = _activeSpans.isNotEmpty()
                smoother.restoreLost(last.lat, last.lon, nowMs - (nowWallMs - last.wallMs), last.moving, last.bearingDeg)
            }
    }
}

/** Smooths the map's heading so noisy bearings don't spin the camera. */
class BearingSmoother(private val alpha: Double = 0.15, private val minSpeedMps: Double = 1.2, private val minChangeDeg: Double = 6.0) {
    var bearing: Double? = null
        private set
    private var shown: Double? = null

    /** Feed a raw bearing; returns the heading the camera should use (unchanged while slow). */
    fun update(rawDeg: Double?, speedMps: Double): Double? {
        if (rawDeg == null || speedMps < minSpeedMps) return shown
        val current = bearing
        bearing = if (current == null) rawDeg else (current + alpha * angleDiff(current, rawDeg) + 360) % 360
        val b = bearing!!
        val s = shown
        if (s == null || abs(angleDiff(s, b)) >= minChangeDeg) shown = b
        return shown
    }

    companion object {
        /** Signed shortest difference from [from] to [to], -180..180. */
        fun angleDiff(from: Double, to: Double): Double = ((to - from + 540) % 360) - 180
    }
}

/** GPS quality in plain words for the run screen. */
object GpsQuality {
    private val limits = SmootherConfig()

    /** No fix for half a minute of a run with GPS on: Android may be holding updates back. */
    fun stalled(running: Boolean, gpsOn: Boolean, fixAgeMs: Long?, activeMs: Long): Boolean =
        running && gpsOn && (fixAgeMs == null || fixAgeMs > 30_000) && activeMs > 30_000

    /** [counting] means a fix was used in the last few seconds, which matters for weak ones. */
    fun describe(accuracyM: Float?, fixAgeMs: Long?, gpsOn: Boolean, acquiring: Boolean, counting: Boolean = false, noSatsMs: Long = 0): String = when {
        !gpsOn -> "Location is off"
        // No satellite for 20 s and no good fix to contradict it: indoors, most likely.
        noSatsMs >= 20_000 && (accuracyM == null || fixAgeMs == null || fixAgeMs > 10_000 || accuracyM > limits.goodAccuracyM) -> "Go outside for GPS"
        accuracyM == null || fixAgeMs == null -> "Looking for GPS"
        fixAgeMs > 10_000 -> "GPS signal lost"
        accuracyM > limits.maxAccuracyM -> "Weak GPS, distance paused"
        accuracyM > limits.goodAccuracyM -> if (counting) "Weak GPS, still counting" else "Weak GPS"
        acquiring -> "Getting a steady GPS fix"
        accuracyM <= 8f -> "Strong GPS"
        accuracyM <= 15f -> "Good GPS"
        else -> "Fair GPS"
    }
}

package com.tsuyoku.run

import kotlinx.serialization.Serializable
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** A location fix. [timeMs] must be monotonic (elapsed-realtime based), not wall clock. */
data class GpsFix(
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
    val timeMs: Long,
    val wallTimeMs: Long = timeMs,
)

@Serializable
data class RunPoint(val lat: Double, val lon: Double, val tMs: Long)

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
        val total = secPerKm.roundToLong()
        return "%d'%02d\"".format(total / 60, total % 60)
    }

    fun formatKm(distanceM: Double): String = "%.2f".format(distanceM / 1000.0)
}

data class GpsFilterConfig(
    /** Fixes with a worse horizontal accuracy than this are ignored. */
    val maxAccuracyM: Float = 25f,
    /** Implied speed above this (≈ 43 km/h) is a GPS jump, not running. */
    val maxSpeedMps: Double = 12.0,
    /**
     * Movement below max(this, the fix accuracy) is treated as standing-still jitter. The
     * anchor only moves on accepted fixes, so slow real movement still adds up, in bigger steps.
     */
    val minStepM: Double = 4.0,
)

/**
 * Rejects bad GPS fixes and stationary jitter. Keeps an anchor (last accepted point); a new
 * fix is accepted only if it is accurate, moved far enough from the anchor to be real, and
 * didn't require an impossible speed to get there.
 */
class GpsFilter(private val config: GpsFilterConfig = GpsFilterConfig()) {
    private var anchor: GpsFix? = null

    sealed interface Result {
        /** Accepted; [stepM] is the distance from the previous accepted point (0 for a new segment). */
        data class Accepted(val stepM: Double) : Result
        data class Rejected(val reason: String) : Result
    }

    fun offer(fix: GpsFix): Result {
        if (fix.accuracyM > config.maxAccuracyM) return Result.Rejected("accuracy ${fix.accuracyM} m")
        val prev = anchor
        if (prev == null) {
            anchor = fix
            return Result.Accepted(0.0)
        }
        if (fix.timeMs <= prev.timeMs) return Result.Rejected("out of order")
        val d = RunMath.haversineM(prev.lat, prev.lon, fix.lat, fix.lon)
        val dt = (fix.timeMs - prev.timeMs) / 1000.0
        if (d / dt > config.maxSpeedMps) return Result.Rejected("jump ${"%.0f".format(d)} m in ${"%.1f".format(dt)} s")
        if (d < maxOf(config.minStepM, fix.accuracyM.toDouble())) return Result.Rejected("jitter")
        anchor = fix
        return Result.Accepted(d)
    }

    /** Start a new segment: the next good fix becomes the anchor without adding distance. */
    fun breakSegment() {
        anchor = null
    }
}

enum class RunState { IDLE, RUNNING, PAUSED, FINISHED }

/**
 * Pure run bookkeeping: active time excluding pauses, filtered distance, and the route as
 * segments (a pause starts a new segment so the line doesn't jump across where you walked).
 * All times are monotonic milliseconds.
 */
class RunTracker(private val filter: GpsFilter = GpsFilter()) {
    var state = RunState.IDLE
        private set
    var distanceM = 0.0
        private set
    private val _segments = mutableListOf<MutableList<RunPoint>>()
    val segments: List<List<RunPoint>> get() = _segments

    private var activeBeforeMs = 0L
    private var runningSinceMs: Long? = null
    /** Recent accepted points (monotonic time, cumulative distance) for current pace. */
    private val recent = ArrayDeque<Pair<Long, Double>>()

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
        recent.clear()
    }

    fun resume(nowMs: Long) {
        if (state != RunState.PAUSED) return
        state = RunState.RUNNING
        runningSinceMs = nowMs
        filter.breakSegment()
        _segments += mutableListOf<RunPoint>()
    }

    fun stop(nowMs: Long) {
        if (state == RunState.RUNNING) pause(nowMs)
        state = RunState.FINISHED
    }

    fun activeDurationMs(nowMs: Long): Long = activeBeforeMs + (runningSinceMs?.let { nowMs - it } ?: 0L)

    /** Returns true if the fix was accepted into the route. Ignored unless running. */
    fun onFix(fix: GpsFix): Boolean {
        if (state != RunState.RUNNING) return false
        val result = filter.offer(fix)
        if (result !is GpsFilter.Result.Accepted) return false
        distanceM += result.stepM
        _segments.last() += RunPoint(fix.lat, fix.lon, fix.wallTimeMs)
        recent.addLast(fix.timeMs to distanceM)
        while (recent.size > 2 && fix.timeMs - recent.first().first > RECENT_WINDOW_MS) recent.removeFirst()
        return true
    }

    fun averagePaceSecPerKm(nowMs: Long): Double? = RunMath.paceSecPerKm(distanceM, activeDurationMs(nowMs))

    /** Pace over roughly the last 30 s of accepted points. */
    fun currentPaceSecPerKm(): Double? {
        if (recent.size < 2) return null
        val (t0, d0) = recent.first()
        val (t1, d1) = recent.last()
        return RunMath.paceSecPerKm(d1 - d0, t1 - t0, minDistanceM = 10.0)
    }

    private companion object {
        const val RECENT_WINDOW_MS = 30_000L
    }
}

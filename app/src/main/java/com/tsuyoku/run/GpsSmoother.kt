package com.tsuyoku.run

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

data class SmootherConfig(
    /** Fixes this accurate or better are used in full. */
    val goodAccuracyM: Float = 25f,
    /**
     * Fixes between [goodAccuracyM] and this (tree cover) help only once locked, with trusted
     * Doppler speed and inside the jump gate. Anything worse is ignored.
     */
    val maxAccuracyM: Float = 50f,
    /** Moving faster than this (about 43 km/h) is a GPS jump, not running. */
    val maxSpeedMps: Double = 12.0,
    /** Consecutive consistent fixes needed before distance starts (also after a resume). */
    val lockFixes: Int = 3,
    /** Kalman process noise: how quickly speed may change, in m²/s³. Running pace changes are gentle. */
    val accelNoise: Double = 1.5,
    /** A fix this many standard deviations from where the filter expected is an outlier... */
    val gateSigma: Double = 3.5,
    /** ...but never reject a fix closer than this (metres). */
    val gateMinM: Double = 15.0,
    /** This many outliers in a row that agree with each other mean the anchor was wrong: re-anchor there. */
    val reanchorAfter: Int = 4,
    /** Once outliers have been judged reflections, this many are needed for the rest of the run. */
    val reanchorAfterReflections: Int = 10,
    /** Fixes with trusted Doppler speed since the anchor before it can overrule positions. */
    val provenFixes: Int = 10,
    /** After this many reflections in one go, positions are believed again. */
    val maxHeldFixes: Int = 60,
    /** Moving means at least this speed (m/s); slower is standing still. */
    val movingSpeedMps: Double = 0.5,
    /** The phone's own (Doppler) speed is trusted when its stated accuracy is this good or better. */
    val dopplerMaxSpeedAccMps: Float = 1.5f,
    /**
     * Without Doppler speed, movement must also show as net travel over [windowMs] of at least
     * this, and at least the fix accuracy. GPS error drifts slowly, so a short window can't tell
     * drift from slow walking; real phones nearly always give Doppler speed, which is exact.
     */
    val windowMinM: Double = 8.0,
    val windowMs: Long = 20_000,
    /** Fixes in a row that agree before switching between moving and still. */
    val toMovingFixes: Int = 2,
    val toStillFixes: Int = 3,
    /** No usable fix for longer than this is a gap: lock again, then report what was missed. */
    val gapMs: Long = 5_000,
)

/**
 * Turns raw GPS fixes into a smoothed position, the distance to add and whether you are moving.
 *
 * - **Stable start:** distance starts only after [SmootherConfig.lockFixes] accurate fixes that
 *   agree with each other, so a stale or wild first fix is skipped.
 * - **Kalman filter:** constant-velocity model per axis in local metres; each fix is weighted by
 *   its accuracy, and the phone's Doppler speed and bearing (very precise on real GNSS) update
 *   the velocity when available. This replaces the old "move more than the accuracy" rule, so the
 *   line follows every fix smoothly instead of jumping in big chunks.
 * - **Jumps:** a fix far outside what the filter expects (or needing over 43 km/h) is rejected.
 *   If several rejected fixes agree with each other, the start point was wrong: the filter
 *   re-anchors there and starts a new segment, adding no distance for the jump.
 * - **Weak fixes** (25-50 m, under trees): once locked they still steer the filter if they carry
 *   trusted Doppler speed and are no jump, weighted by their poor accuracy. They never lock,
 *   re-anchor or switch between moving and still.
 * - **Reflections** (between buildings): before re-anchoring, the position is dead-reckoned with
 *   Doppler speed and bearing over the rejected fixes. If they are far off that path, the anchor
 *   has proved itself and the phone's speed was trusted, they are reflections: no re-anchor, and
 *   the run carries on from Doppler until fixes agree again.
 * - **Distance:** while moving with Doppler speed, the speed over each second (immune to
 *   sideways position wobble); otherwise the smoothed path.
 * - **Gaps:** after [SmootherConfig.gapMs] with no usable fix (tunnel, indoors) the filter locks
 *   again from scratch and reports the [Gap], for [RunTracker] to judge; nothing is added here.
 * - **Standing still:** distance only adds while moving (Doppler speed, or filter speed plus net
 *   travel over a window). While still, the counted point stays put, so jitter adds nothing;
 *   when you move off, the straight line from it is added, so the first metres aren't lost.
 */
class GpsSmoother(private val config: SmootherConfig = SmootherConfig(), private val trace: MutableList<Step>? = null) {

    /**
     * One move of the filter, kept in [trace] for smoothing a finished run. The states hold
     * position, velocity and covariance (p, v, pp, pv, vv) for east then north.
     */
    class Step(
        val dt: Double,
        val wallTimeMs: Long,
        /** Before using the fix; null on the first of a segment. */
        val predicted: DoubleArray?,
        val filtered: DoubleArray,
        val newSegment: Boolean,
        val accepted: Boolean,
        val moving: Boolean,
        /** A warm-up fix: part of the filter's history, not of the run. */
        val primed: Boolean,
    )

    private var predicted: DoubleArray? = null
    private var predictedDt = 0.0
    private var priming = false

    sealed interface Result {
        /** Waiting for a stable first fix; nothing is counted. */
        data class Acquiring(val reason: String) : Result
        data class Rejected(val reason: String) : Result
        data class Accepted(
            val lat: Double,
            val lon: Double,
            /** Distance to add to the run (0 while still or on a new segment). */
            val stepM: Double,
            val moving: Boolean,
            /** True on the first point of a new segment (start, resume or re-anchor). */
            val newSegment: Boolean,
            val speedMps: Double,
            /** Direction of travel from the filter, degrees from north; null when too slow to know. */
            val bearingDeg: Double?,
            /** The fix's position was ignored; this comes from Doppler speed alone. */
            val deadReckoned: Boolean = false,
            /** Set on the first point after a stretch with no usable fix. */
            val gap: Gap? = null,
        ) : Result
    }

    /** What is known about both sides of a stretch with no usable fix. */
    data class Gap(
        /** Straight line from where distance was last counted to where the fix came back. */
        val straightM: Double,
        val dtMs: Long,
        val movingBefore: Boolean,
        val movingAfter: Boolean,
        /** Direction of travel on each side, degrees from north; null when not moving. */
        val bearingBefore: Double?,
        val bearingAfter: Double?,
    )

    /** Where things stood when the signal was lost. */
    private class Lost(val x: Double, val y: Double, val timeMs: Long, val moving: Boolean, val bearing: Double?)

    /** Where distance has been counted to, for a checkpoint. */
    class Anchor(val lat: Double, val lon: Double, val timeMs: Long, val moving: Boolean, val bearingDeg: Double?)

    private var lost: Lost? = null
    /** How far apart fixes come when the phone only sends them slowly (battery saver); else 0. */
    private var sparseMs = 0L
    /** A fix of the run itself (not warm-up) has been used since the last start or resume. */
    private var underWay = false

    private class Axis(var p: Double, var v: Double, var pp: Double, var pv: Double, var vv: Double) {
        fun predict(dt: Double, q: Double) {
            p += v * dt
            val dt2 = dt * dt
            val npp = pp + 2 * dt * pv + dt2 * vv + q * dt2 * dt / 3
            val npv = pv + dt * vv + q * dt2 / 2
            val nvv = vv + q * dt
            pp = npp; pv = npv; vv = nvv
        }

        fun updatePosition(z: Double, r: Double) {
            val s = pp + r
            val kp = pp / s
            val kv = pv / s
            val y = z - p
            p += kp * y
            v += kv * y
            val npp = (1 - kp) * pp
            val npv = (1 - kp) * pv
            val nvv = vv - kv * pv
            pp = npp; pv = npv; vv = nvv
        }

        fun updateVelocity(z: Double, r: Double) {
            val s = vv + r
            val kp = pv / s
            val kv = vv / s
            val y = z - v
            p += kp * y
            v += kv * y
            val npp = pp - kp * pv
            val npv = pv - kp * vv
            val nvv = (1 - kv) * vv
            pp = npp; pv = npv; vv = nvv
        }
    }

    /** The filter's position carried on from the last accepted fix by Doppler speed alone. */
    private class Reckoning(var x: Double, var y: Double, var vx: Double, var vy: Double, var timeMs: Long) {
        var fixes = 0
        var trusted = 0
        var off = 0
    }

    private var reckoning: Reckoning? = null
    private var reanchorAfter = config.reanchorAfter
    private var proven = 0
    /** Reflections ignored in a row, and how many of the latest had no trusted Doppler. */
    private var held = 0
    private var heldBlind = 0

    private var lat0 = 0.0
    private var lon0 = 0.0
    private var kx = 1.0
    private var hasOrigin = false

    private var x: Axis? = null
    private var y: Axis? = null
    private var lastTimeMs = 0L

    private val pending = ArrayDeque<GpsFix>()
    private val outliers = ArrayDeque<GpsFix>()
    private val window = ArrayDeque<Triple<Long, Double, Double>>()

    private var countedX = 0.0
    private var countedY = 0.0
    var moving = false
        private set
    private var streak = 0
    /** Trusted Doppler speed of the previous accepted fix (null when it had none). */
    private var prevDoppler: Double? = null
    /** When the phone last reported a trusted moving Doppler speed (tells a real stop from a stuck 0). */
    private var lastDopplerMovingMs: Long? = null

    val locked: Boolean get() = x != null

    /** Starts over (after a pause): the next fixes must lock again, and nothing bridges the gap. */
    fun breakSegment() {
        x = null; y = null
        pending.clear(); outliers.clear(); window.clear()
        moving = false; streak = 0
        prevDoppler = null; lastDopplerMovingMs = null
        forgetOutliers()
        proven = 0
        lost = null
        underWay = false
        sparseMs = 0
    }

    private fun forgetOutliers() {
        outliers.clear()
        reckoning = null
        held = 0; heldBlind = 0
    }

    /**
     * A fix from just before Start: it can lock the filter and keeps it up to date, but nothing
     * is counted from it, so distance starts from where the filter is now.
     */
    fun prime(fix: GpsFix) {
        priming = true
        offer(fix)
        priming = false
        countedX = x?.p ?: return
        countedY = y?.p ?: return
    }

    fun offer(fix: GpsFix): Result {
        predicted = null
        val result = filter(fix)
        if (result is Result.Accepted && !priming) underWay = true
        if (trace != null) {
            val accepted = result as? Result.Accepted
            val first = accepted?.newSegment == true
            if (first || predicted != null) {
                trace.add(Step(predictedDt, fix.wallTimeMs, predicted.takeUnless { first }, state(), first, accepted != null, moving, priming))
            }
        }
        return result
    }

    /** Null before the first lock. */
    fun anchor(): Anchor? {
        val gone = lost
        if (gone != null) {
            val (lat, lon) = toLatLon(gone.x, gone.y)
            return Anchor(lat, lon, gone.timeMs, gone.moving, gone.bearing)
        }
        if (!locked) return null
        val (lat, lon) = toLatLon(countedX, countedY)
        return Anchor(lat, lon, lastTimeMs, moving, heading())
    }

    /** Starts as if the signal had been lost at this point, for a run carried on after a restart. */
    fun restoreLost(lat: Double, lon: Double, timeMs: Long, wasMoving: Boolean, bearingDeg: Double?) {
        lat0 = lat; lon0 = lon; kx = cos(Math.toRadians(lat)); hasOrigin = true
        lost = Lost(0.0, 0.0, timeMs, wasMoving, bearingDeg)
        underWay = true
    }

    /** Direction of travel while moving, degrees from north. */
    private fun heading(): Double? {
        val a = x ?: return null
        val b = y ?: return null
        return if (moving && hypot(a.v, b.v) >= config.movingSpeedMps) (Math.toDegrees(atan2(a.v, b.v)) + 360) % 360 else null
    }

    private fun state(): DoubleArray {
        val a = x!!; val b = y!!
        return doubleArrayOf(a.p, a.v, a.pp, a.pv, a.vv, b.p, b.v, b.pp, b.pv, b.vv)
    }

    private fun filter(fix: GpsFix): Result {
        if (!fix.accuracyM.isFinite() || fix.accuracyM > config.maxAccuracyM) {
            return if (locked) Result.Rejected("weak GPS") else Result.Acquiring("waiting for a better GPS fix")
        }
        val weak = fix.accuracyM > config.goodAccuracyM
        if (!locked) return if (weak) Result.Acquiring("waiting for a better GPS fix") else acquire(fix)
        if (weak && trustedSpeed(fix) == null) return Result.Rejected("weak GPS")

        val ax = x!!; val ay = y!!
        val dt = (fix.timeMs - lastTimeMs) / 1000.0
        if (dt <= 0) return Result.Rejected("out of order")
        if (dt * 1000 <= config.gapMs) sparseMs = 0
        // A phone that is only slow isn't losing the signal: then a gap is a few missed fixes.
        if (underWay && !priming && dt * 1000 > maxOf(config.gapMs, 3 * sparseMs)) return if (weak) Result.Rejected("weak GPS") else lose(fix)
        val prevX = ax.p; val prevY = ay.p
        ax.predict(dt, config.accelNoise); ay.predict(dt, config.accelNoise)
        lastTimeMs = fix.timeMs
        if (trace != null) { predicted = state(); predictedDt = dt }

        val (zx, zy) = local(fix.lat, fix.lon)
        val r = fix.accuracyM.toDouble().let { it * it }
        val innovation = hypot(zx - ax.p, zy - ay.p)
        val gate = maxOf(config.gateMinM, config.gateSigma * sqrt((ax.pp + ay.pp) / 2 + r))
        val impliedSpeed = hypot(zx - prevX, zy - prevY) / dt
        // A weak fix is scattered by tens of metres, so only the gate (which allows for that)
        // judges it, and a rejected one is no evidence that the anchor was wrong.
        // The speed test measures to a noisy raw point (at 5 m/s a few metres of scatter already
        // reads as over 43 km/h), so like the gate it never rejects a fix closer than gateMinM.
        val tooFast = impliedSpeed > config.maxSpeedMps && innovation > config.gateMinM
        if (innovation > gate || (!weak && tooFast)) {
            if (held > 0) {
                held++
                heldBlind = if (trustedSpeed(fix) == null) heldBlind + 1 else 0
                // Too long, or no speed left to carry on from: the positions are all there is.
                return if (held > config.maxHeldFixes || heldBlind >= reanchorAfter) reanchor(fix) else deadReckon(fix, dt, catchUp = false)
            }
            if (weak) return Result.Rejected("weak GPS")
            val path = reckoning ?: Reckoning(prevX, prevY, ax.v, ay.v, fix.timeMs - (dt * 1000).toLong()).also { reckoning = it }
            val seconds = (fix.timeMs - path.timeMs) / 1000.0
            path.x += path.vx * seconds; path.y += path.vy * seconds; path.timeMs = fix.timeMs
            dopplerVelocity(fix)?.let { (vx, vy) -> path.vx = vx; path.vy = vy; path.trusted++ }
            path.fixes++
            if (hypot(zx - path.x, zy - path.y) > maxOf(15.0, 2.0 * fix.accuracyM)) path.off++

            outliers.addLast(fix)
            trimToConsistent(outliers)
            if (outliers.size < reanchorAfter) return Result.Rejected("jump of ${innovation.toInt()} m")
            val reflections = proven >= config.provenFixes && path.trusted >= 3 && path.off * 2 > path.fixes
            if (!reflections) return reanchor(fix)
            reanchorAfter = config.reanchorAfterReflections
            ax.p = path.x; ay.p = path.y; ax.v = path.vx; ay.v = path.vy
            outliers.clear(); reckoning = null
            held = 1
            return deadReckon(fix, dt, catchUp = true)
        }
        forgetOutliers()

        ax.updatePosition(zx, r); ay.updatePosition(zy, r)
        // Scattered weak positions stay out of the stillness window.
        if (!weak) window.addLast(Triple(fix.timeMs, zx, zy))
        while (window.isNotEmpty() && fix.timeMs - window.first().first > config.windowMs) window.removeFirst()
        // Doppler speed is exact on real GNSS, but some sources (the emulator, for one) send a
        // stuck 0. If it says "still" while the position has clearly travelled, ignore it.
        // A stuck source never reports movement, so a "still" reading is only doubted when
        // there was no moving Doppler reading for a whole window. Right after a real stop the
        // window still shows travel; the zero must be believed then (the walk replays found
        // ~12 m added while standing after a brisk walk when it wasn't).
        val travel = windowTravel()
        val raw = trustedSpeed(fix)
        if (raw != null) proven++
        if (raw != null && raw >= config.movingSpeedMps) lastDopplerMovingMs = fix.timeMs
        val stuckZero = raw != null && raw < config.movingSpeedMps && travel >= maxOf(15.0, 2.0 * fix.accuracyM) &&
            lastDopplerMovingMs.let { it == null || fix.timeMs - it > config.windowMs }
        val doppler = raw?.takeUnless { stuckZero }
        val rv = (fix.speedAccMps ?: 0.5f).toDouble().coerceAtLeast(0.2).let { it * it }
        if (doppler != null && fix.bearingDeg != null && doppler >= 0.3) {
            val b = Math.toRadians(fix.bearingDeg.toDouble())
            ax.updateVelocity(doppler * sin(b), rv)
            ay.updateVelocity(doppler * cos(b), rv)
        } else if (doppler != null && doppler < 0.3 && lastDopplerMovingMs != null) {
            // A believed stop: stop the filter coasting on. (Stuck zeros never get here; feeding
            // those made the filter lag a moving position, seen on the emulator.)
            ax.updateVelocity(0.0, rv)
            ay.updateVelocity(0.0, rv)
        }

        val speed = hypot(ax.v, ay.v)
        val wasMoving = moving
        val nowMoving = if (doppler != null) doppler >= config.movingSpeedMps
        else speed >= config.movingSpeedMps && travel >= maxOf(config.windowMinM, fix.accuracyM.toDouble())
        if (!weak) {
            if (nowMoving != moving) {
                streak++
                if (streak >= (if (nowMoving) config.toMovingFixes else config.toStillFixes)) {
                    moving = nowMoving
                    streak = 0
                }
            } else streak = 0
        }

        var step = 0.0
        // A weak fix adds distance only when its own Doppler says you are moving.
        if (moving && (!weak || (doppler != null && doppler >= config.movingSpeedMps))) {
            val path = hypot(ax.p - countedX, ay.p - countedY)
            // While moving with Doppler speed on both fixes a second apart, distance is the speed
            // over that second: GPS position wobble sideways adds path length (11% on the slow
            // walk replay), Doppler speed doesn't. Otherwise (first step after standing, a gap,
            // no Doppler) the smoothed path is used, which also catches up the first metres.
            val prev = prevDoppler
            step = if (wasMoving && doppler != null && prev != null && dt <= 3.0) (doppler + prev) / 2 * dt else path
            countedX = ax.p; countedY = ay.p
        }
        prevDoppler = doppler
        return accepted(fix, step, newSegment = false)
    }

    private fun reanchor(at: GpsFix): Result {
        start(at)
        return accepted(at, stepM = 0.0, newSegment = true)
    }

    /**
     * A reflected fix: its position is no use but its speed is, so the filter carries on from
     * that. [catchUp] adds the straight line over the fixes rejected before the verdict.
     */
    private fun deadReckon(fix: GpsFix, dt: Double, catchUp: Boolean): Result {
        val ax = x!!; val ay = y!!
        dopplerVelocity(fix)?.let { (vx, vy) -> ax.v = vx; ay.v = vy }
        val doppler = trustedSpeed(fix)
        var step = 0.0
        if (moving && (doppler == null || doppler >= config.movingSpeedMps)) {
            val prev = prevDoppler
            step = if (!catchUp && doppler != null && prev != null && dt <= 3.0) (doppler + prev) / 2 * dt
            else hypot(ax.p - countedX, ay.p - countedY)
            countedX = ax.p; countedY = ay.p
        }
        prevDoppler = doppler
        return accepted(fix, step, newSegment = false).copy(deadReckoned = true)
    }

    /** East and north speed from a trusted Doppler reading; null when it doesn't give them. */
    private fun dopplerVelocity(fix: GpsFix): Pair<Double, Double>? {
        val s = trustedSpeed(fix) ?: return null
        if (s < 0.3) return 0.0 to 0.0
        val b = Math.toRadians(fix.bearingDeg?.toDouble() ?: return null)
        return s * sin(b) to s * cos(b)
    }

    private fun acquire(fix: GpsFix): Result {
        val last = pending.lastOrNull()
        // A fix delivered twice, or late, says nothing new: ignore it.
        if (last != null && fix.timeMs <= last.timeMs) return Result.Acquiring("waiting for a steady GPS fix")
        if (last != null && !consistent(last, fix, config.maxSpeedMps)) pending.clear()
        pending.addLast(fix)
        if (pending.size < config.lockFixes) return Result.Acquiring("waiting for a steady GPS fix")
        val at = pending.last()
        val apart = pending.zipWithNext { a, b -> b.timeMs - a.timeMs }
        if (lost != null && apart.all { it > config.gapMs }) sparseMs = apart.max()
        pending.clear()
        start(at)
        val before = lost ?: return accepted(at, stepM = 0.0, newSegment = true)
        lost = null
        val a = x!!; val b = y!!
        val straight = hypot(a.p - before.x, b.p - before.y)
        val dtMs = at.timeMs - before.timeMs
        // Doppler speed says whether you are moving now; without it, only the ground covered can.
        val doppler = trustedSpeed(at)
        val movingAfter = if (doppler != null) doppler >= config.movingSpeedMps
        else straight >= config.windowMinM && straight / (dtMs / 1000.0) >= config.movingSpeedMps
        if (movingAfter) { moving = true; prevDoppler = doppler }
        val result = accepted(at, stepM = 0.0, newSegment = true)
        return result.copy(gap = Gap(straight, dtMs, before.moving, movingAfter, before.bearing, heading()))
    }

    /** The first fix after a gap: remember where we were and lock again from scratch. */
    private fun lose(fix: GpsFix): Result {
        lost = Lost(countedX, countedY, lastTimeMs, moving, heading())
        x = null; y = null
        pending.clear(); window.clear(); forgetOutliers()
        moving = false; streak = 0; prevDoppler = null
        return acquire(fix)
    }

    private fun start(fix: GpsFix) {
        if (!hasOrigin) {
            lat0 = fix.lat; lon0 = fix.lon; kx = cos(Math.toRadians(lat0)); hasOrigin = true
        }
        val (zx, zy) = local(fix.lat, fix.lon)
        val r = fix.accuracyM.toDouble().let { it * it }
        val doppler = trustedSpeed(fix)
        val b = fix.bearingDeg?.let { Math.toRadians(it.toDouble()) }
        val vx = if (doppler != null && b != null) doppler * sin(b) else 0.0
        val vy = if (doppler != null && b != null) doppler * cos(b) else 0.0
        x = Axis(zx, vx, r, 0.0, 4.0)
        y = Axis(zy, vy, r, 0.0, 4.0)
        lastTimeMs = fix.timeMs
        countedX = zx; countedY = zy
        prevDoppler = null
        window.clear()
        window.addLast(Triple(fix.timeMs, zx, zy))
        moving = false; streak = 0
        forgetOutliers()
        proven = 0
    }

    private fun accepted(fix: GpsFix, stepM: Double, newSegment: Boolean): Result.Accepted {
        val ax = x!!; val ay = y!!
        val speed = hypot(ax.v, ay.v)
        val (lat, lon) = toLatLon(ax.p, ay.p)
        val bearing = if (speed >= 1.0) (Math.toDegrees(atan2(ax.v, ay.v)) + 360) % 360 else null
        return Result.Accepted(lat, lon, stepM, moving, newSegment, speed, bearing)
    }

    /** Net travel across the window: centroid of its first half to centroid of its second half. */
    private fun windowTravel(): Double {
        if (window.size < 4) return 0.0
        val t0 = window.first().first
        val t1 = window.last().first
        if (t1 - t0 < config.windowMs / 3) return 0.0
        val mid = (t0 + t1) / 2
        val a = window.filter { it.first <= mid }
        val b = window.filter { it.first > mid }
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return hypot(b.map { it.second }.average() - a.map { it.second }.average(), b.map { it.third }.average() - a.map { it.third }.average())
    }

    private fun trustedSpeed(fix: GpsFix): Double? {
        val s = fix.speedMps ?: return null
        val acc = fix.speedAccMps ?: return null
        return if (acc <= config.dopplerMaxSpeedAccMps && s.isFinite()) s.toDouble() else null
    }

    private fun trimToConsistent(list: ArrayDeque<GpsFix>) {
        while (list.size >= 2 && !consistent(list[list.size - 2], list.last(), config.maxSpeedMps)) list.removeFirst()
    }

    private fun local(lat: Double, lon: Double): Pair<Double, Double> {
        if (!hasOrigin) return 0.0 to 0.0
        return (lon - lon0) * kx * M_PER_DEG to (lat - lat0) * M_PER_DEG
    }

    /** Latitude and longitude of a point in the filter's local metres. */
    internal fun toLatLon(px: Double, py: Double): Pair<Double, Double> =
        (lat0 + py / M_PER_DEG) to (lon0 + px / (kx * M_PER_DEG))

    companion object {
        /** Metres per degree on the same sphere as [RunMath.haversineM]. */
        private const val M_PER_DEG = 6_371_008.8 * Math.PI / 180.0

        /** Could you get from [a] to [b] at running speed, given both fixes' accuracy? */
        internal fun consistent(a: GpsFix, b: GpsFix, maxSpeedMps: Double): Boolean {
            val dt = (b.timeMs - a.timeMs) / 1000.0
            if (dt <= 0) return false
            val d = RunMath.haversineM(a.lat, a.lon, b.lat, b.lon)
            return d <= a.accuracyM + b.accuracyM + maxSpeedMps * dt
        }
    }
}

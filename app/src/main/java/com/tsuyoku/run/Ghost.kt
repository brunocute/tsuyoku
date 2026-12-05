package com.tsuyoku.run

import com.tsuyoku.data.SavedRun
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong

/**
 * A past walk or run replayed from its own timestamps (item 11). Time is active time: the gap
 * between segments (a pause) takes none, so pausing never lets the ghost run away. Distance is
 * the length of the ghost's route line, and you're compared by the length of yours
 * ([GhostRace.routeLength]): the same measure on both sides, so racing an identical walk is level
 * all the way. Leaving the route never breaks the comparison, it only shows as "off the route".
 */
class Ghost(val run: SavedRun) {
    private val ts: LongArray
    private val ds: DoubleArray
    private val lats: DoubleArray
    private val lons: DoubleArray
    val totalMs: Long
    val totalM: Double

    init {
        val t = ArrayList<Long>(); val d = ArrayList<Double>(); val la = ArrayList<Double>(); val lo = ArrayList<Double>()
        // Start the clock when the activity started, not at its first GPS point: you also press
        // Start before the GPS locks, so both of you begin together. (Point times are wall clock.)
        val firstT = run.segments.firstOrNull { it.isNotEmpty() }?.first()?.tMs
        var accT = if (firstT != null && run.startedAtMs > 0) (firstT - run.startedAtMs).coerceIn(0L, 120_000L) else 0L
        var accD = 0.0
        for (seg in run.segments) {
            if (seg.isEmpty()) continue
            val t0 = seg.first().tMs
            var prev: RunPoint? = null
            var lastT = 0L
            for (p in seg) {
                // Timestamps only go forward; a GPS gap is simply a longer step, crossed in a straight line.
                val rel = (p.tMs - t0).coerceAtLeast(lastT)
                if (prev != null) accD += RunMath.haversineM(prev.lat, prev.lon, p.lat, p.lon)
                t += accT + rel; d += accD; la += p.lat; lo += p.lon
                prev = p; lastT = rel
            }
            accT += lastT
        }
        val pathM = accD
        // Old or odd logs with no usable timestamps: spread the saved active time by distance.
        if (t.size >= 2 && accT < 1_000 && run.activeDurationMs > 0 && pathM > 0) {
            for (i in t.indices) t[i] = (d[i] / pathM * run.activeDurationMs).roundToLong()
            accT = run.activeDurationMs
        }
        ts = t.toLongArray(); ds = d.toDoubleArray(); lats = la.toDoubleArray(); lons = lo.toDoubleArray()
        totalMs = accT
        totalM = if (ds.isNotEmpty()) ds.last() else 0.0
    }

    val usable: Boolean get() = ts.size >= 2 && totalMs > 0 && totalM > 10

    /** The ghost's whole route, for the faint line on the map. */
    val route: List<List<RunPoint>> get() = run.segments.filter { it.size >= 2 }

    private fun indexAtTime(ms: Long): Int {
        var lo = 0; var hi = ts.lastIndex
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (ts[mid] <= ms) lo = mid else hi = mid - 1 }
        return lo
    }

    /** How far the ghost had got after [activeMs] of active time (capped at its finish). */
    fun distanceAt(activeMs: Long): Double {
        if (ts.isEmpty()) return 0.0
        if (activeMs >= totalMs) return totalM
        // Still waiting at the start (before its GPS had locked).
        if (activeMs <= ts.first()) return 0.0
        val i = indexAtTime(activeMs)
        if (i >= ts.lastIndex) return totalM
        val span = (ts[i + 1] - ts[i]).coerceAtLeast(1)
        return ds[i] + (ds[i + 1] - ds[i]) * (activeMs - ts[i]).toDouble() / span
    }

    /** Where the ghost was after [activeMs]: between its two nearest points. */
    fun positionAt(activeMs: Long): RunPoint? {
        if (ts.isEmpty()) return null
        val ms = activeMs.coerceIn(0, totalMs)
        val i = indexAtTime(ms)
        if (i >= ts.lastIndex) return RunPoint(lats.last(), lons.last(), ms)
        val span = (ts[i + 1] - ts[i]).coerceAtLeast(1)
        val f = ((ms - ts[i]).toDouble() / span).coerceIn(0.0, 1.0)
        // Two points in different segments (across a pause) share a time: the later one wins.
        return RunPoint(lats[i] + (lats[i + 1] - lats[i]) * f, lons[i] + (lons[i + 1] - lons[i]) * f, ms)
    }

    /** When the ghost reached [metres]; null past its finish. */
    fun timeAtDistance(metres: Double): Long? {
        if (ds.isEmpty() || metres > totalM) return null
        if (metres <= 0) return ts.first()
        var lo = 0; var hi = ds.lastIndex
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (ds[mid] <= metres) lo = mid else hi = mid - 1 }
        if (lo >= ds.lastIndex) return totalMs
        val span = ds[lo + 1] - ds[lo]
        if (span <= 0) return ts[lo]
        return ts[lo] + ((ts[lo + 1] - ts[lo]) * (metres - ds[lo]) / span).roundToLong()
    }

    /** Metres from [p] to the nearest part of the ghost's route. */
    fun distanceFromRoute(p: RunPoint): Double {
        if (lats.isEmpty()) return Double.MAX_VALUE
        val kx = cos(Math.toRadians(p.lat)) * 111_320.0
        val ky = 110_540.0
        var best = Double.MAX_VALUE
        var prevX = 0.0; var prevY = 0.0; var prevT = -1L
        for (i in lats.indices) {
            val x = (lons[i] - p.lon) * kx; val y = (lats[i] - p.lat) * ky
            // Only join points of the same stretch (a pause leaves the same time twice).
            if (i > 0 && ts[i] != prevT) {
                val dx = x - prevX; val dy = y - prevY
                val len2 = dx * dx + dy * dy
                val u = if (len2 == 0.0) 0.0 else (-(prevX * dx + prevY * dy) / len2).coerceIn(0.0, 1.0)
                val cx = prevX + u * dx; val cy = prevY + u * dy
                best = minOf(best, kotlin.math.sqrt(cx * cx + cy * cy))
            } else best = minOf(best, kotlin.math.sqrt(x * x + y * y))
            prevX = x; prevY = y; prevT = ts[i]
        }
        return best
    }
}

/** Where you stand against the ghost right now. */
data class GhostStatus(
    val ghostId: String,
    /** Positive: you're ahead by this many metres. */
    val aheadM: Double,
    /** Positive: you reached your distance this many seconds sooner than the ghost did; null once you're past its finish. */
    val aheadS: Long?,
    val ghostFinished: Boolean,
    /** Your active time when you passed the ghost's finish distance, if you have. */
    val youFinishedAtMs: Long?,
    /** The ghost's time at the finish line (see [GhostRace.finishLine]). */
    val ghostTotalMs: Long,
    val ghostTotalM: Double,
    val offRoute: Boolean,
    val ghostPosition: RunPoint?,
    /** +1 you lead, -1 the ghost leads, 0 level (within a few metres). */
    val leader: Int,
) {
    /** Final result once you've covered the ghost's distance: positive = you beat it by this many seconds. */
    val resultS: Long? get() = youFinishedAtMs?.let { (ghostTotalMs - it) / 1000 }

    /** One line for the screen, the notification and the lock screen. */
    fun line(): String {
        resultS?.let { r ->
            return when {
                r > 0 -> "You beat the ghost by ${GhostRace.time(r)}"
                r < 0 -> "The ghost was ${GhostRace.time(-r)} faster"
                else -> "Dead heat with the ghost"
            }
        }
        // The ghost is at its finish, so you're short of it by -aheadM.
        if (ghostFinished) return "Ghost finished · ${GhostRace.metres((-aheadM).coerceAtLeast(0.0))} to go"
        val m = GhostRace.metres(abs(aheadM))
        val s = aheadS?.let { " (${GhostRace.time(abs(it))})" } ?: ""
        return when (leader) {
            1 -> "$m$s ahead of the ghost"
            -1 -> "$m$s behind the ghost"
            else -> "Level with the ghost"
        } + if (offRoute) " · off its route" else ""
    }
}

/**
 * The race itself: holds what has to be remembered between fixes (when you crossed the ghost's
 * finish, who's leading with a little hysteresis so a wobble isn't a "lead change", and whether
 * you're off the ghost's route, also with hysteresis).
 */
class GhostRace(val ghost: Ghost) {
    /**
     * Two walks over the same ground rarely draw exactly the same length of line (a GPS re-anchor
     * drops the jump, about 1.5% on the test walk), so the finish is 2.5% (at most 30 m) before
     * the ghost's end, and the ghost's time is taken there too.
     */
    val finishLine: Double = ghost.totalM - minOf(30.0, ghost.totalM * 0.025)
    private val ghostFinishMs: Long = ghost.timeAtDistance(finishLine) ?: ghost.totalMs

    var finishedAtMs: Long? = null
        private set
    private var leader = 0
    private var offRoute = false

    /** A lead change since the last [update]: +1 you took the lead, -1 the ghost did. */
    var leadChange: Int = 0
        private set

    fun update(activeMs: Long, distanceM: Double, position: RunPoint?): GhostStatus {
        val ghostM = ghost.distanceAt(activeMs)
        val ahead = distanceM - ghostM
        if (finishedAtMs == null && ghost.totalM > 0 && distanceM >= finishLine) {
            // To the second is plenty. You're compared at the ghost's time for the same line.
            finishedAtMs = activeMs
        }
        val newLeader = when {
            ahead > LEAD_M -> 1
            ahead < -LEAD_M -> -1
            abs(ahead) < LEVEL_M -> 0
            else -> leader
        }
        leadChange = if (newLeader != leader && newLeader != 0 && finishedAtMs == null && activeMs > WARMUP_MS) newLeader else 0
        leader = newLeader
        if (position != null) {
            val off = ghost.distanceFromRoute(position)
            offRoute = if (offRoute) off > BACK_ON_M else off > OFF_ROUTE_M
        }
        val aheadS = ghost.timeAtDistance(distanceM)?.let { (it - activeMs) / 1000 }
        return GhostStatus(
            ghostId = ghost.run.id, aheadM = ahead, aheadS = aheadS,
            ghostFinished = activeMs >= ghost.totalMs, youFinishedAtMs = finishedAtMs,
            ghostTotalMs = ghostFinishMs, ghostTotalM = ghost.totalM,
            offRoute = offRoute, ghostPosition = ghost.positionAt(activeMs), leader = leader,
        )
    }

    /** The result for crossing the finish at [finishedAt] (active ms): positive = you beat it by this many seconds. */
    fun resultFor(finishedAt: Long): Long = (ghostFinishMs - finishedAt) / 1000

    /** Restores what was remembered (after Android closed the app mid-run). */
    fun restore(finishedAt: Long?) { finishedAtMs = finishedAt }

    companion object {
        const val LEAD_M = 5.0
        const val LEVEL_M = 2.0
        const val OFF_ROUTE_M = 60.0
        const val BACK_ON_M = 35.0
        /** No lead-change alerts in the first 20 s: both start together. */
        const val WARMUP_MS = 20_000L
        /** Past activities that start this close are suggested first. */
        const val NEARBY_M = 300.0

        /** Length of a route line (segments joined only within themselves): what both sides are measured by. */
        fun routeLength(segments: List<List<RunPoint>>): Double = segments.sumOf { seg ->
            seg.zipWithNext().sumOf { (a, b) -> RunMath.haversineM(a.lat, a.lon, b.lat, b.lon) }
        }

        fun metres(m: Double): String = if (com.tsuyoku.data.Units.imperial) "${(m * 1.09361).toLong()} yd" else "${m.toLong()} m"
        fun time(s: Long): String = if (s >= 60) "${s / 60}:%02d".format(s % 60) else "$s s"

        /** Past walks and runs to race, nearby starts first (then newest), with how far away each starts. */
        fun suggestions(runs: List<SavedRun>, here: RunPoint?): List<Pair<SavedRun, Double?>> =
            runs.filter { Ghost(it).usable }.map { r ->
                val s = r.segments.firstOrNull { it.isNotEmpty() }?.first()
                r to if (here != null && s != null) RunMath.haversineM(here.lat, here.lon, s.lat, s.lon) else null
            }.sortedWith(compareBy<Pair<SavedRun, Double?>> { (it.second ?: Double.MAX_VALUE) > NEARBY_M }.thenByDescending { it.first.startedAtMs })
    }
}

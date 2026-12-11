package com.tsuyoku.run

import kotlin.math.abs
import kotlin.math.hypot

/**
 * The saved route of a finished walk or run. While recording, each point only knows what came
 * before it; afterwards the later fixes can correct it too. The raw log is replayed through a
 * fresh filter (same pauses, same segment breaks), a Rauch-Tung-Striebel backward pass smooths
 * each segment, and the line is simplified. Distance stays the live figure.
 */
object RouteSmoother {
    /** A point stays if leaving it out would put you this far from where you were at that moment. */
    private const val TOLERANCE_M = 2.0

    internal class Point(val x: Double, val y: Double, val tMs: Long)

    /**
     * Smoothed segments from [fixes] (the raw log) over the [active] times the run was recording,
     * or null if the result can't be trusted: then keep the live line.
     */
    fun smooth(
        fixes: List<GpsFix>,
        active: List<TimeSpan>,
        liveDistanceM: Double,
        maxGapSpeedMps: Double = RunTracker.RUN_GAP_MPS,
    ): List<List<RunPoint>>? = runCatching {
        val steps = ArrayList<GpsSmoother.Step>()
        val smoother = GpsSmoother(trace = steps)
        val again = RunTracker(smoother).also { it.maxGapSpeedMps = maxGapSpeedMps }
        replay(fixes, active, again)
        // Each side of a gap is smoothed on its own; the estimated ones are joined up afterwards.
        val joins = again.segments.flatten().filter { it.gap }.associateBy { it.tMs }

        val chains = ArrayList<MutableList<GpsSmoother.Step>>()
        for (s in steps) {
            if (s.newSegment || chains.isEmpty()) chains.add(ArrayList())
            chains.last().add(s)
        }
        val pieces = chains.map { chain ->
            simplify(points(chain), TOLERANCE_M).map { p ->
                val (lat, lon) = smoother.toLatLon(p.x, p.y)
                require(lat.isFinite() && lon.isFinite())
                RunPoint(lat, lon, p.tMs)
            }
        }.filter { it.isNotEmpty() }
        val segments = ArrayList<List<RunPoint>>()
        for (piece in pieces) {
            if (segments.isEmpty() || piece.first().tMs !in joins) segments += piece
            else segments[segments.lastIndex] = segments.last() + piece.first().copy(gap = true, gapM = joins.getValue(piece.first().tMs).gapM) + piece.drop(1)
        }
        // A line far shorter or longer than what was measured means something went wrong.
        val off = abs(GhostRace.routeLength(solidLines(segments)) - (liveDistanceM - again.estimatedM))
        segments.takeIf { it.isNotEmpty() && off <= maxOf(50.0, 0.1 * liveDistanceM) }
    }.getOrNull()

    /** Feeds [tracker] the log as the live run saw it, pausing between the [active] spans. */
    private fun replay(fixes: List<GpsFix>, active: List<TimeSpan>, tracker: RunTracker) {
        fun spanOf(f: GpsFix) = active.indexOfFirst { f.wallTimeMs in it.fromMs..it.toMs }
        val live = fixes.filter { !it.warmup && spanOf(it) >= 0 }
        var span = spanOf(live.first())
        tracker.start(live.first().timeMs)
        fixes.filter { it.warmup }.forEach { tracker.prime(it) }
        for (f in live) {
            val now = spanOf(f)
            if (now != span) {
                tracker.pause(f.timeMs); tracker.resume(f.timeMs)
                span = now
            }
            tracker.onFix(f)
        }
    }

    /** The backward pass over one segment, keeping the points the live line would have drawn. */
    private fun points(chain: List<GpsSmoother.Step>): List<Point> {
        val smoothed = Array(chain.size) { chain[it].filtered.copyOf() }
        for (k in chain.size - 2 downTo 0) {
            val next = chain[k + 1]
            val predicted = next.predicted ?: continue
            // The state holds position, velocity and covariance for east (0) and north (5).
            for (o in intArrayOf(0, 5)) {
                val f = chain[k].filtered
                val pp = predicted[o + 2]; val pv = predicted[o + 3]; val vv = predicted[o + 4]
                val det = pp * vv - pv * pv
                if (det <= 1e-12) continue
                // Gain C = P(filtered) F' P(predicted)^-1.
                val m00 = f[o + 2] + f[o + 3] * next.dt; val m01 = f[o + 3]
                val m10 = f[o + 3] + f[o + 4] * next.dt; val m11 = f[o + 4]
                val dp = smoothed[k + 1][o] - predicted[o]
                val dv = smoothed[k + 1][o + 1] - predicted[o + 1]
                smoothed[k][o] = f[o] + ((m00 * vv - m01 * pv) * dp + (m01 * pp - m00 * pv) * dv) / det
                smoothed[k][o + 1] = f[o + 1] + ((m10 * vv - m11 * pv) * dp + (m11 * pp - m10 * pv) * dv) / det
            }
        }
        val out = ArrayList<Point>()
        chain.forEachIndexed { i, s ->
            if (s.accepted && !s.primed && (s.moving || out.isEmpty())) out += Point(smoothed[i][0], smoothed[i][5], s.wallTimeMs)
        }
        return out
    }

    /**
     * Douglas-Peucker with time: a point is measured against where the straight line would have
     * had you at its moment, so stops and changes of pace survive (the ghost and the personal
     * bests read them). Segment ends are kept.
     */
    internal fun simplify(points: List<Point>, toleranceM: Double): List<Point> {
        if (points.size <= 2) return points
        val keep = BooleanArray(points.size)
        keep[0] = true; keep[points.lastIndex] = true
        val todo = ArrayDeque(listOf(0 to points.lastIndex))
        while (todo.isNotEmpty()) {
            val (from, to) = todo.removeLast()
            val a = points[from]; val b = points[to]
            var worst = toleranceM
            var at = -1
            for (i in from + 1 until to) {
                val p = points[i]
                val f = if (b.tMs > a.tMs) (p.tMs - a.tMs).toDouble() / (b.tMs - a.tMs) else 0.0
                val d = hypot(p.x - (a.x + (b.x - a.x) * f), p.y - (a.y + (b.y - a.y) * f))
                if (d > worst) { worst = d; at = i }
            }
            if (at >= 0) {
                keep[at] = true
                todo.addLast(from to at); todo.addLast(at to to)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }
}

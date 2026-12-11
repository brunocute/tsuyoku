package com.tsuyoku.run

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Lays the saved route onto the roads and paths it followed (hidden Markov map matching, after
 * Newson and Krumm). Each point is on a nearby way or off them all, and consecutive choices must
 * agree on how far you could have gone between them. Where you were off the ways (across grass,
 * a path that isn't mapped) the GPS line stays. A signal gap is drawn along the ways joining its
 * two ends when that fits what was counted for it; otherwise it stays a straight line. Only the
 * drawing changes, never the distance.
 */
object RouteMatcher {
    private const val SPACING_M = 10.0
    /** How far GPS usually is from the truth, once smoothed. */
    private const val SIGMA_M = 5.0
    /** A way further off than this is less likely than no way at all. */
    private const val OFF_M = 12.0
    private const val BETA_M = 4.0
    private const val RADIUS_M = 25.0
    private const val CANDIDATES = 6
    /** Joining or leaving the ways. */
    private const val SWITCH_COST = 1.5
    /** Fewer points than this on a way is passing over it, not following it. */
    private const val MIN_ON = 3

    /** A point of the GPS line, [s] metres along it. */
    private class Obs(val x: Double, val y: Double, val tMs: Long, val s: Double)
    private class State(val near: PathGraph.Near?, val emission: Double)

    /** [segments] with the stretches that follow [graph] moved onto it, or null if none do. */
    fun snap(segments: List<List<RunPoint>>, graph: PathGraph, maxGapSpeedMps: Double = RunTracker.RUN_GAP_MPS): List<List<RunPoint>>? {
        var changed = false
        val out = segments.map { segment ->
            // A signal gap is an estimate already: match each recorded side of it on its own.
            val joined = ArrayList<RunPoint>()
            for (original in solidLines(listOf(segment))) {
                val piece = match(original, graph)?.also { changed = true } ?: original
                if (joined.isEmpty()) { joined += piece; continue }
                // The first point of every later piece is where the signal came back.
                val back = piece.first().copy(gap = true, gapM = original.first().gapM)
                acrossGap(joined.last(), back, graph, maxGapSpeedMps)?.let { joined += it; changed = true }
                joined += back
                joined += piece.drop(1)
            }
            joined.toList()
        }
        return out.takeIf { changed }
    }

    /**
     * The points of the way from [from] to [to] (both ends of a gap), marked as estimate, or null
     * if there is no way there that fits. With steps counted the way should be about that long;
     * with only the straight line, not much longer than it.
     */
    private fun acrossGap(from: RunPoint, to: RunPoint, graph: PathGraph, maxSpeedMps: Double): List<RunPoint>? {
        val (ax, ay) = graph.local(from.lat, from.lon)
        val (bx, by) = graph.local(to.lat, to.lon)
        val straight = hypot(bx - ax, by - ay)
        val seconds = (to.tMs - from.tMs) / 1000.0
        val fromSteps = to.gapM > straight * 1.05 + 5
        val most = minOf(maxSpeedMps * seconds + 10, if (fromSteps) to.gapM + maxOf(30.0, 0.25 * to.gapM) else maxOf(1.5 * straight, straight + 30))
        val least = if (fromSteps) to.gapM - maxOf(30.0, 0.25 * to.gapM) else 0.0
        var best: Triple<Double, PathGraph.Near, PathGraph.Near>? = null
        var nodes = IntArray(0)
        val ends = graph.near(bx, by, RADIUS_M).take(CANDIDATES)
        for (a in graph.near(ax, ay, RADIUS_M).take(CANDIDATES)) {
            val ways = Search(graph, a, most)
            for (b in ends) {
                val (length, through) = ways.to(b) ?: continue
                if (length + a.distance + b.distance !in least..most) continue
                val cost = length + 2 * (a.distance + b.distance)
                if (best == null || cost < best.first) { best = Triple(cost, a, b); nodes = through }
            }
        }
        val (_, a, b) = best ?: return null
        val way = listOf(a.x to a.y) + nodes.map { graph.nodeX[it] to graph.nodeY[it] } + (b.x to b.y)
        val total = way.zipWithNext { p, q -> hypot(q.first - p.first, q.second - p.second) }.sum()
        var along = 0.0
        return way.mapIndexed { i, (x, y) ->
            if (i > 0) along += hypot(x - way[i - 1].first, y - way[i - 1].second)
            val (lat, lon) = graph.latLon(x, y)
            RunPoint(lat, lon, from.tMs + ((to.tMs - from.tMs) * (if (total > 0) along / total else 0.0)).toLong(), gap = true)
        }
    }

    /** One recorded stretch, or null if no part of it follows a way. */
    private fun match(line: List<RunPoint>, graph: PathGraph): List<RunPoint>? {
        if (line.size < 2) return null
        var s = 0.0
        val gps = ArrayList<Obs>()
        for (p in line) {
            val (x, y) = graph.local(p.lat, p.lon)
            gps.lastOrNull()?.let { s += hypot(x - it.x, y - it.y) }
            gps += Obs(x, y, p.tMs, s)
        }
        val seen = resample(gps)
        val states = seen.map { o ->
            graph.near(o.x, o.y, RADIUS_M).take(CANDIDATES).map { State(it, emission(it.distance)) } + State(null, emission(OFF_M))
        }

        // Viterbi: the most likely run of choices.
        val back = Array(seen.size) { IntArray(states[it].size) }
        var score = DoubleArray(states[0].size) { states[0][it].emission }
        for (i in 1 until seen.size) {
            val straight = hypot(seen[i].x - seen[i - 1].x, seen[i].y - seen[i - 1].y)
            val next = DoubleArray(states[i].size) { Double.NEGATIVE_INFINITY }
            for ((k, from) in states[i - 1].withIndex()) {
                val ways = if (from.near != null) Search(graph, from.near, straight * 2 + 40) else null
                for ((j, to) in states[i].withIndex()) {
                    val move = when {
                        from.near == null && to.near == null -> 0.0
                        from.near == null || to.near == null -> -SWITCH_COST
                        else -> ways!!.to(to.near)?.let { -abs(it.first - straight) / BETA_M } ?: continue
                    }
                    val total = score[k] + move + to.emission
                    if (total > next[j]) { next[j] = total; back[i][j] = k }
                }
            }
            score = next
        }
        var best = score.indices.maxBy { score[it] }
        val chosen = arrayOfNulls<PathGraph.Near>(seen.size)
        for (i in seen.indices.reversed()) {
            chosen[i] = states[i][best].near
            best = back[i][best]
        }
        var run = 0
        for (i in 0..seen.size) {
            if (i < seen.size && chosen[i] != null) { run++; continue }
            if (run < MIN_ON) for (j in i - run until i) chosen[j] = null
            run = 0
        }
        if (chosen.all { it == null }) return null

        val points = ArrayList<RouteSmoother.Point>()
        for (i in seen.indices) {
            val on = chosen[i]
            val before = chosen.getOrNull(i - 1)
            if (i > 0 && on != null && before != null) {
                // Round the corners the way itself takes.
                val nodes = Search(graph, before, Double.MAX_VALUE).to(on)?.second ?: IntArray(0)
                var along = 0.0
                var x = before.x
                var y = before.y
                val at = nodes.map { n ->
                    along += hypot(graph.nodeX[n] - x, graph.nodeY[n] - y)
                    x = graph.nodeX[n]; y = graph.nodeY[n]
                    along
                }
                val length = along + hypot(on.x - x, on.y - y)
                val t0 = seen[i - 1].tMs
                nodes.forEachIndexed { k, n ->
                    val t = t0 + ((seen[i].tMs - t0) * (if (length > 0) at[k] / length else 1.0)).toLong()
                    points += RouteSmoother.Point(graph.nodeX[n], graph.nodeY[n], t)
                }
            } else if (i > 0 && on == null && before == null) {
                // Off the ways: the GPS line as it was.
                gps.filter { it.s > seen[i - 1].s && it.s < seen[i].s }.forEach { points += RouteSmoother.Point(it.x, it.y, it.tMs) }
            }
            points += RouteSmoother.Point(on?.x ?: seen[i].x, on?.y ?: seen[i].y, seen[i].tMs)
        }
        // Much longer or shorter than what the GPS drew means the match went astray.
        val length = points.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }.sum()
        if (length > s * 1.15 + 20 || length < s * 0.85 - 20) return null
        return RouteSmoother.simplify(points, 1.0).map { p ->
            val (lat, lon) = graph.latLon(p.x, p.y)
            RunPoint(lat, lon, p.tMs)
        }
    }

    private fun emission(distance: Double) = -0.5 * (distance / SIGMA_M) * (distance / SIGMA_M)

    /** A point every [SPACING_M] along the line, and both ends. */
    private fun resample(gps: List<Obs>): List<Obs> {
        val total = gps.last().s
        val count = maxOf(1, Math.round(total / SPACING_M).toInt())
        var i = 0
        return (0..count).map { k ->
            val s = total * k / count
            while (i < gps.size - 2 && gps[i + 1].s < s) i++
            val a = gps[i]
            val b = gps[i + 1]
            val f = if (b.s > a.s) ((s - a.s) / (b.s - a.s)).coerceIn(0.0, 1.0) else 0.0
            Obs(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f, a.tMs + ((b.tMs - a.tMs) * f).toLong(), s)
        }
    }

    /** Shortest ways from a point on the graph, no further than [limit] (Dijkstra, on demand). */
    internal class Search(private val graph: PathGraph, private val from: PathGraph.Near, private val limit: Double) {
        private val dist = HashMap<Int, Double>()
        private val prev = HashMap<Int, Int>()
        private val done = HashSet<Int>()
        private val queue = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })

        init {
            val length = graph.edgeLength[from.edge]
            reach(graph.edgeA[from.edge], from.t * length, -1)
            reach(graph.edgeB[from.edge], (1 - from.t) * length, -1)
        }

        private fun reach(node: Int, cost: Double, via: Int) {
            if (cost > limit || cost >= (dist[node] ?: Double.MAX_VALUE)) return
            dist[node] = cost
            prev[node] = via
            queue.add(cost to node)
        }

        /** Expands until [node] is settled; false if it is out of reach. */
        private fun settle(node: Int): Boolean {
            while (node !in done) {
                val (cost, n) = queue.poll() ?: return false
                if (!done.add(n)) continue
                for (e in graph.edgesAt[n]) {
                    reach(if (graph.edgeA[e] == n) graph.edgeB[e] else graph.edgeA[e], cost + graph.edgeLength[e], n)
                }
            }
            return true
        }

        /** Distance to [to] and the junctions passed on the way, or null if too far. */
        fun to(to: PathGraph.Near): Pair<Double, IntArray>? {
            val length = graph.edgeLength[to.edge]
            if (to.edge == from.edge) return abs(to.t - from.t) * length to IntArray(0)
            val ends = listOf(graph.edgeA[to.edge] to to.t * length, graph.edgeB[to.edge] to (1 - to.t) * length)
                .filter { settle(it.first) }
            val (end, rest) = ends.minByOrNull { dist.getValue(it.first) + it.second } ?: return null
            val total = dist.getValue(end) + rest
            if (total > limit) return null
            val nodes = generateSequence(end) { n -> prev.getValue(n).takeIf { it >= 0 } }.toList().asReversed()
            return total to nodes.toIntArray()
        }
    }
}

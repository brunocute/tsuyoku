package com.tsuyoku.run

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/** Web-map tile numbering at the zoom path data comes from. */
object Tiles {
    const val ZOOM = 14

    data class Id(val x: Int, val y: Int)
    class Placed(val id: Id, val roads: TileRoads)

    fun at(lat: Double, lon: Double): Id {
        val n = 1 shl ZOOM
        val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        return Id(floor((lon + 180) / 360 * n).toInt(), floor((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * n).toInt())
    }

    /** Every tile within [marginM] of the route, including along the lines between its points. */
    fun along(route: List<List<RunPoint>>, marginM: Double = 60.0): Set<Id> {
        val out = LinkedHashSet<Id>()
        fun around(lat: Double, lon: Double) {
            val dLat = marginM / METRES_PER_DEG
            val dLon = dLat / cos(Math.toRadians(lat))
            for (a in listOf(-dLat, dLat)) for (o in listOf(-dLon, dLon)) out += at(lat + a, lon + o)
        }
        for (segment in route) {
            segment.firstOrNull()?.let { around(it.lat, it.lon) }
            for ((a, b) in segment.zipWithNext()) {
                val steps = maxOf(1, (RunMath.haversineM(a.lat, a.lon, b.lat, b.lon) / 200).toInt() + 1)
                for (i in 1..steps) around(a.lat + (b.lat - a.lat) * i / steps, a.lon + (b.lon - a.lon) * i / steps)
            }
        }
        return out
    }

    private const val METRES_PER_DEG = 6_371_008.8 * PI / 180
}

/** Walkable roads and paths as a graph, in local metres around ([lat0], [lon0]). */
class PathGraph private constructor(
    private val lat0: Double,
    private val lon0: Double,
    val nodeX: DoubleArray,
    val nodeY: DoubleArray,
    val edgeA: IntArray,
    val edgeB: IntArray,
) {
    val edgeLength = DoubleArray(edgeA.size) { hypot(nodeX[edgeB[it]] - nodeX[edgeA[it]], nodeY[edgeB[it]] - nodeY[edgeA[it]]) }
    /** Edge numbers meeting at each node. */
    val edgesAt: Array<IntArray> = run {
        val lists = Array(nodeX.size) { ArrayList<Int>(2) }
        for (e in edgeA.indices) { lists[edgeA[e]].add(e); lists[edgeB[e]].add(e) }
        Array(nodeX.size) { lists[it].toIntArray() }
    }
    private val cells = HashMap<Long, MutableList<Int>>().also { cells ->
        for (e in edgeA.indices) {
            val a = edgeA[e]; val b = edgeB[e]
            forCells(minOf(nodeX[a], nodeX[b]), minOf(nodeY[a], nodeY[b]), maxOf(nodeX[a], nodeX[b]), maxOf(nodeY[a], nodeY[b]), CELL_M) {
                cells.getOrPut(it) { ArrayList() }.add(e)
            }
        }
    }

    /** The point on edge [edge] nearest to somewhere: [t] along it from its first node, [distance] away. */
    class Near(val edge: Int, val t: Double, val x: Double, val y: Double, val distance: Double)

    /** Edges within [radius] of a point, nearest first. */
    fun near(px: Double, py: Double, radius: Double): List<Near> {
        val seen = HashSet<Int>()
        val out = ArrayList<Near>()
        forCells(px - radius, py - radius, px + radius, py + radius, CELL_M) { cell ->
            cells[cell]?.forEach { e ->
                if (seen.add(e)) {
                    val a = edgeA[e]; val b = edgeB[e]
                    val t = project(px, py, nodeX[a], nodeY[a], nodeX[b], nodeY[b])
                    val x = nodeX[a] + (nodeX[b] - nodeX[a]) * t
                    val y = nodeY[a] + (nodeY[b] - nodeY[a]) * t
                    val d = hypot(px - x, py - y)
                    if (d <= radius) out += Near(e, t, x, y, d)
                }
            }
        }
        return out.sortedBy { it.distance }
    }

    fun local(lat: Double, lon: Double): Pair<Double, Double> =
        (lon - lon0) * cos(Math.toRadians(lat0)) * METRES_PER_DEG to (lat - lat0) * METRES_PER_DEG

    fun latLon(x: Double, y: Double): Pair<Double, Double> =
        lat0 + y / METRES_PER_DEG to lon0 + x / (cos(Math.toRadians(lat0)) * METRES_PER_DEG)

    companion object {
        private const val METRES_PER_DEG = 6_371_008.8 * PI / 180
        private const val CELL_M = 50.0
        /** Points this close (tile units, about 0.4 m each) are the same junction. */
        private const val SNAP = 3.0
        private const val GRID = 64.0

        private class Piece(val ax: Double, val ay: Double, val bx: Double, val by: Double, val level: Boolean) {
            val cuts = ArrayList<Double>()
        }

        /**
         * Joins the lines of [tiles] into one graph. Tiles drop junction points that don't change a
         * line's shape, so ground-level lines are also joined where they cross or one ends on another.
         */
        fun build(tiles: List<Tiles.Placed>, lat0: Double, lon0: Double): PathGraph {
            val extent = tiles.firstOrNull()?.roads?.extent ?: 4096
            val pieces = ArrayList<Piece>()
            for (tile in tiles) {
                val ox = tile.id.x.toDouble() * extent
                val oy = tile.id.y.toDouble() * extent
                val scale = extent.toDouble() / tile.roads.extent
                for (line in tile.roads.lines) for (i in 1 until line.xs.size) {
                    // Cut off the buffer, so neighbouring tiles meet exactly on their shared edge.
                    val c = clip(line.xs[i - 1] * scale, line.ys[i - 1] * scale, line.xs[i] * scale, line.ys[i] * scale, extent.toDouble()) ?: continue
                    pieces += Piece(ox + c[0], oy + c[1], ox + c[2], oy + c[3], line.level)
                }
            }
            join(pieces)

            val xs = ArrayList<Double>()
            val ys = ArrayList<Double>()
            val nodeCells = HashMap<Long, MutableList<Int>>()
            fun node(x: Double, y: Double): Int {
                var found = -1
                forCells(x - SNAP, y - SNAP, x + SNAP, y + SNAP, GRID) { cell ->
                    nodeCells[cell]?.forEach { n -> if (found < 0 && hypot(xs[n] - x, ys[n] - y) <= SNAP) found = n }
                }
                if (found >= 0) return found
                xs.add(x); ys.add(y)
                nodeCells.getOrPut(key(floor(x / GRID).toLong(), floor(y / GRID).toLong())) { ArrayList() }.add(xs.lastIndex)
                return xs.lastIndex
            }
            val edges = LinkedHashSet<Pair<Int, Int>>()
            for (p in pieces) {
                var last = node(p.ax, p.ay)
                for (t in p.cuts.sorted() + 1.0) {
                    val next = node(p.ax + (p.bx - p.ax) * t, p.ay + (p.by - p.ay) * t)
                    if (next != last) edges.add(minOf(last, next) to maxOf(last, next))
                    last = next
                }
            }

            val n = extent.toDouble() * (1 shl Tiles.ZOOM)
            val k = cos(Math.toRadians(lat0)) * METRES_PER_DEG
            val mx = DoubleArray(xs.size) { (xs[it] / n * 360 - 180 - lon0) * k }
            val my = DoubleArray(ys.size) { (Math.toDegrees(atan(sinh(PI * (1 - 2 * ys[it] / n)))) - lat0) * METRES_PER_DEG }
            val list = edges.toList()
            return PathGraph(lat0, lon0, mx, my, IntArray(list.size) { list[it].first }, IntArray(list.size) { list[it].second })
        }

        /** Marks where ground-level pieces need a junction in their middle. */
        private fun join(pieces: List<Piece>) {
            val cells = HashMap<Long, MutableList<Int>>()
            pieces.forEachIndexed { i, p ->
                if (p.level) forCells(minOf(p.ax, p.bx) - SNAP, minOf(p.ay, p.by) - SNAP, maxOf(p.ax, p.bx) + SNAP, maxOf(p.ay, p.by) + SNAP, GRID) {
                    cells.getOrPut(it) { ArrayList() }.add(i)
                }
            }
            val done = HashSet<Long>()
            for (group in cells.values) for (i in group) for (j in group) {
                if (i >= j || !done.add(key(i.toLong(), j.toLong()))) continue
                val a = pieces[i]; val b = pieces[j]
                endOn(a.ax, a.ay, b); endOn(a.bx, a.by, b); endOn(b.ax, b.ay, a); endOn(b.bx, b.by, a)
                val dx = a.bx - a.ax; val dy = a.by - a.ay
                val ex = b.bx - b.ax; val ey = b.by - b.ay
                val det = dx * ey - dy * ex
                if (det == 0.0) continue
                val t = ((b.ax - a.ax) * ey - (b.ay - a.ay) * ex) / det
                val u = ((b.ax - a.ax) * dy - (b.ay - a.ay) * dx) / det
                if (t > 0 && t < 1 && u > 0 && u < 1) { a.cuts.add(t); b.cuts.add(u) }
            }
        }

        /** A line ending on the middle of [p] joins it there. */
        private fun endOn(x: Double, y: Double, p: Piece) {
            val t = project(x, y, p.ax, p.ay, p.bx, p.by)
            if (t <= 0 || t >= 1) return
            if (hypot(p.ax + (p.bx - p.ax) * t - x, p.ay + (p.by - p.ay) * t - y) <= SNAP) p.cuts.add(t)
        }

        /** How far along a→b (0..1) the nearest point to (px, py) is. */
        private fun project(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
            val dx = bx - ax; val dy = by - ay
            val length = dx * dx + dy * dy
            return if (length == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / length).coerceIn(0.0, 1.0)
        }

        /** The part of a segment inside 0..[size] (Liang-Barsky), or null if none is. */
        private fun clip(ax: Double, ay: Double, bx: Double, by: Double, size: Double): DoubleArray? {
            var from = 0.0
            var to = 1.0
            val dx = bx - ax; val dy = by - ay
            for ((p, q) in listOf(-dx to ax, dx to size - ax, -dy to ay, dy to size - ay)) {
                if (p == 0.0) { if (q < 0) return null }
                else {
                    val r = q / p
                    if (p < 0) from = maxOf(from, r) else to = minOf(to, r)
                }
            }
            if (from >= to) return null
            return doubleArrayOf(ax + dx * from, ay + dy * from, ax + dx * to, ay + dy * to)
        }

        private fun key(x: Long, y: Long) = (x shl 32) xor (y and 0xffffffffL)

        private inline fun forCells(minX: Double, minY: Double, maxX: Double, maxY: Double, size: Double, use: (Long) -> Unit) {
            for (cx in floor(minX / size).toLong()..floor(maxX / size).toLong()) {
                for (cy in floor(minY / size).toLong()..floor(maxY / size).toLong()) use(key(cx, cy))
            }
        }
    }
}

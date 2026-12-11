package com.tsuyoku.run

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.tan

private const val METRES = 6_371_008.8 * PI / 180
private val KX = cos(Math.toRadians(51.5))

/** Metres east and north of the fixtures' origin, as a route point. */
fun at(x: Double, y: Double, tMs: Long = 0) = RunPoint(51.5 + y / METRES, -0.1 + x / (METRES * KX), tMs)

/** A path graph with ways along [lines] (metres east, north), written out as map tiles. */
fun streets(vararg lines: List<Pair<Double, Double>>): PathGraph {
    val points = lines.map { line -> line.map { at(it.first, it.second) } }
    val tiles = Tiles.along(points).map { id ->
        val n = 4096.0 * (1 shl Tiles.ZOOM)
        val roads = points.map { line ->
            TileWriter.Road("path", line.map { p ->
                val lat = Math.toRadians(p.lat)
                val gx = (p.lon + 180) / 360 * n
                val gy = (1 - ln(tan(lat) + 1 / cos(lat)) / PI) / 2 * n
                Math.round(gx - id.x * 4096.0).toInt() to Math.round(gy - id.y * 4096.0).toInt()
            })
        }
        Tiles.Placed(id, Mvt.roads(TileWriter.tile(roads)))
    }
    return PathGraph.build(tiles, 51.5, -0.1)
}

class RouteMatcherTest {
    /** A line through [corners], a point every 3 m a second apart, [off] metres to one side. */
    private fun run(vararg corners: Pair<Double, Double>, off: Double = 0.0): List<List<RunPoint>> {
        val out = ArrayList<RunPoint>()
        var t = 0L
        for ((a, b) in corners.toList().zipWithNext()) {
            val d = hypot(b.first - a.first, b.second - a.second)
            val nx = (b.second - a.second) / d
            val ny = -(b.first - a.first) / d
            for (i in 0 until (d / 3).toInt()) {
                val wobble = off + 1.5 * sin(t / 3000.0)
                out += at(a.first + (b.first - a.first) * i * 3 / d + nx * wobble, a.second + (b.second - a.second) * i * 3 / d + ny * wobble, t)
                t += 1000
            }
        }
        return listOf(out)
    }

    private fun xy(p: RunPoint) = (p.lon + 0.1) * METRES * KX to (p.lat - 51.5) * METRES
    private fun closest(line: List<List<RunPoint>>, x: Double, y: Double) = line.flatten().zipWithNext().minOf { (a, b) ->
        val (ax, ay) = xy(a)
        val (bx, by) = xy(b)
        val dx = bx - ax
        val dy = by - ay
        val f = if (dx == 0.0 && dy == 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        hypot(x - ax - f * dx, y - ay - f * dy)
    }

    @Test
    fun aRunBesideAStreetIsLaidOnIt() {
        val g = streets(listOf(0.0 to 0.0, 0.0 to 400.0))
        val snapped = RouteMatcher.snap(run(0.0 to 20.0, 0.0 to 380.0, off = 6.0), g)!!
        assertTrue(snapped.flatten().all { abs(xy(it).first) < 0.8 })
        assertTrue("times only go forward", snapped.single().zipWithNext().all { (a, b) -> b.tMs >= a.tMs })
    }

    @Test
    fun cornersFollowTheStreet() {
        val g = streets(listOf(0.0 to 0.0, 0.0 to 200.0, 200.0 to 200.0))
        // The GPS line rounds the corner off by several metres.
        val snapped = RouteMatcher.snap(run(4.0 to 10.0, 4.0 to 188.0, 12.0 to 196.0, 190.0 to 196.0), g)!!
        assertTrue("through the junction", closest(snapped, 0.0, 200.0) < 1.0)
    }

    @Test
    fun aShortcutAcrossTheGrassStaysAsItWas() {
        val g = streets(listOf(0.0 to 0.0, 200.0 to 0.0, 200.0 to 200.0))
        val walked = run(0.0 to 0.0, 80.0 to 0.0, 200.0 to 120.0, 200.0 to 200.0)
        val snapped = RouteMatcher.snap(walked, g)!!
        assertTrue("still across the grass", closest(snapped, 140.0, 60.0) < 2.5)
    }

    /** The gap_corner fixtures lose the signal round a corner of these streets. */
    private fun saved(name: String): List<List<RunPoint>> {
        val fixes = GpsLog.parse(java.io.File("src/test/resources/gps/$name.csv").readText())
        val live = GpsLog.replay(fixes)
        return RouteSmoother.smooth(fixes, live.activeSpans, live.distanceM)!!
    }

    @Test
    fun aGapIsDrawnAlongTheStreetsThatJoinItsEnds() {
        for ((name, corner) in listOf("gap_corner" to 300.0, "gap_corner_steps" to 400.0)) {
            val snapped = RouteMatcher.snap(saved(name), streets(listOf(0.0 to 0.0, 0.0 to corner, 300.0 to corner)))!!
            val dashed = estimatedLines(snapped)
            assertTrue("$name goes round the corner", dashed.size >= 2 && closest(dashed, 0.0, corner) < 2.0)
            assertTrue("$name: one run, no jumps", snapped.size == 1)
        }
    }

    @Test
    fun withNoWayBetweenOrOnlyALongOneTheGapStaysStraight() {
        val line = saved("gap_corner")
        val apart = streets(listOf(0.0 to 0.0, 0.0 to 220.0), listOf(85.0 to 300.0, 300.0 to 300.0))
        assertTrue(estimatedLines(RouteMatcher.snap(line, apart)!!).size == 1)
        val roundabout = streets(listOf(0.0 to 0.0, 0.0 to 600.0, 300.0 to 600.0, 300.0 to 300.0, 0.0 + 85.0 to 300.0))
        assertTrue(estimatedLines(RouteMatcher.snap(line, roundabout)!!).size == 1)
    }

    @Test
    fun nowhereNearAStreetNothingChanges() {
        val g = streets(listOf(500.0 to 0.0, 500.0 to 400.0))
        assertNull(RouteMatcher.snap(run(0.0 to 0.0, 0.0 to 300.0), g))
    }
}

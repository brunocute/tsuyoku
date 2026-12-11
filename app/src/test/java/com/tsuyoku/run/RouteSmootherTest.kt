package com.tsuyoku.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot

class RouteSmootherTest {
    private fun load(name: String) = GpsLog.parse(File("src/test/resources/gps/$name.csv").readText())

    private val metres = 6_371_008.8 * Math.PI / 180
    private fun xy(lat: Double, lon: Double) = (lon + 0.1) * cos(Math.toRadians(51.5)) * metres to (lat - 51.5) * metres

    /** The true track the fixture was generated from. */
    private fun truth(name: String): List<Pair<Double, Double>> =
        Regex("""<trkpt lat="([0-9.-]+)" lon="([0-9.-]+)">""").findAll(File("../tools/gpx/$name.gpx").readText())
            .map { xy(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) }.toList()

    /** Mean distance from the drawn line, sampled every metre, to the true track. */
    private fun meanError(route: List<List<RunPoint>>, truth: List<Pair<Double, Double>>): Double {
        val errors = ArrayList<Double>()
        for (seg in route) for ((a, b) in seg.zipWithNext()) {
            val (ax, ay) = xy(a.lat, a.lon); val (bx, by) = xy(b.lat, b.lon)
            val n = maxOf(1, hypot(bx - ax, by - ay).toInt())
            for (i in 0 until n) {
                val px = ax + (bx - ax) * i / n; val py = ay + (by - ay) * i / n
                errors += truth.zipWithNext().minOf { (c, d) ->
                    val dx = d.first - c.first; val dy = d.second - c.second
                    val f = if (dx == 0.0 && dy == 0.0) 0.0 else (((px - c.first) * dx + (py - c.second) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
                    hypot(px - c.first - f * dx, py - c.second - f * dy)
                }
            }
        }
        return errors.average()
    }

    @Test
    fun smootherLineIsCloserToTheTruthWithFarFewerPoints() {
        val md = StringBuilder("| fixture | mean error m (live → saved) | points | length vs live distance |\n|---|---|---|---|\n")
        for (name in listOf("loop_2laps", "out_and_back", "tree_cover")) {
            val fixes = load(name)
            val live = GpsLog.replay(fixes)
            val saved = RouteSmoother.smooth(fixes, live.activeSpans, live.distanceM)!!
            val truth = truth(name)
            val before = meanError(live.segments, truth)
            val after = meanError(saved, truth)
            val points = live.segments.sumOf { it.size } to saved.sumOf { it.size }
            val off = (GhostRace.routeLength(saved) / live.distanceM - 1) * 100
            md.appendLine(String.format(Locale.US, "| %s | %.2f → %.2f | %d → %d | %+.1f%% |", name, before, after, points.first, points.second, off))
            assertTrue("$name: error $before → $after", after < before)
            assertTrue("$name: points $points", points.second <= points.first / 2)
            assertTrue("$name: length off $off%", kotlin.math.abs(off) <= 2.0)
        }
        File("build/reports/route-smoother.md").apply { parentFile.mkdirs() }.writeText(md.toString())
    }

    @Test
    fun pausesStayBreaksAndPausedFixesStayOut() {
        val fixes = load("straight_1km")
        val t = RunTracker()
        t.start(fixes.first().timeMs)
        fixes.forEachIndexed { i, f ->
            if (i == 100) t.pause(f.timeMs)
            if (i == 160) t.resume(f.timeMs)
            t.onFix(f)
        }
        val saved = RouteSmoother.smooth(fixes, t.activeSpans, t.distanceM)!!
        assertEquals(2, saved.size)
        assertTrue(saved.flatten().none { it.tMs in fixes[100].wallTimeMs until fixes[160].wallTimeMs })
        assertEquals(t.activeSpans, RunTracker.restore(t.checkpoint("r", 0, 0, fixes.last().timeMs, null)).activeSpans)
    }

    /** Streets along the fixtures' true tracks: the matched line is closer to them still. */
    @Test
    fun snappingOntoTheStreetsGetsCloserStill() {
        val md = StringBuilder("| fixture | mean error m (smoothed → snapped) |\n|---|---|\n")
        for (name in listOf("loop_2laps", "out_and_back", "tree_cover")) {
            val fixes = load(name)
            val live = GpsLog.replay(fixes)
            val saved = RouteSmoother.smooth(fixes, live.activeSpans, live.distanceM)!!
            val truth = truth(name)
            val snapped = RouteMatcher.snap(saved, streets(truth))!!
            val before = meanError(saved, truth)
            val after = meanError(snapped, truth)
            md.appendLine(String.format(Locale.US, "| %s | %.2f → %.2f |", name, before, after))
            assertTrue("$name: error $before → $after", after < before)
            assertEquals("$name: length", GhostRace.routeLength(saved), GhostRace.routeLength(snapped), GhostRace.routeLength(saved) * 0.04)
        }
        File("build/reports/route-snapper.md").apply { parentFile.mkdirs() }.writeText(md.toString())
    }

    @Test
    fun anEstimatedGapStaysInTheSavedLine() {
        val fixes = load("gap_straight")
        val live = GpsLog.replay(fixes)
        val saved = RouteSmoother.smooth(fixes, live.activeSpans, live.distanceM)!!
        assertEquals(1, saved.size)
        val (from, to) = estimatedLines(saved).single()
        assertEquals(live.estimatedM, RunMath.haversineM(from.lat, from.lon, to.lat, to.lon), 10.0)
        assertEquals(2, solidLines(saved).size)
    }

    @Test
    fun keepsTheLiveLineWhenItCannotDoBetter() {
        val fixes = load("straight_1km")
        val live = GpsLog.replay(fixes)
        assertNull("no record of when it ran", RouteSmoother.smooth(fixes, emptyList(), live.distanceM))
        assertNull("a log that doesn't match the distance", RouteSmoother.smooth(fixes.take(60), live.activeSpans, live.distanceM))
    }
}

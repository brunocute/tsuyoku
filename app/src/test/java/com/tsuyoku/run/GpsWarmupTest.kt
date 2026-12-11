package com.tsuyoku.run

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class GpsWarmupTest {
    @After
    fun tidy() = GpsWarmup.clear()

    private fun load(name: String) = GpsLog.parse(File("src/test/resources/gps/$name.csv").readText())

    private fun fix(timeMs: Long, accuracyM: Float = 5f, speed: Float? = 0f) =
        GpsFix(51.5, -0.1, accuracyM, timeMs, speedMps = speed, speedAccMps = speed?.let { 0.4f })

    @Test
    fun primingCountsTheFirstMetresAndStartsTheRouteAtTheStart() {
        val fixes = load("straight_1km")
        val cold = GpsLog.replay(fixes)
        val warm = GpsLog.replay(warmUpBefore(fixes.first()) + fixes)
        assertTrue("warm ${warm.distanceM} vs cold ${cold.distanceM}", abs(warm.distanceM - 1000) < abs(cold.distanceM - 1000))
        val start = warm.segments.flatten().first()
        val off = RunMath.haversineM(start.lat, start.lon, 51.5, -0.1)
        assertTrue("route starts $off m from the start", off <= 10)
    }

    @Test
    fun primingAddsNoDistanceOrRoute() {
        val t = RunTracker()
        t.start(0)
        // Walking up to the start line while the run screen watched.
        for (i in -5..-1) t.prime(GpsFix(51.5 + i * 1.5 / 111_195, -0.1, 5f, i * 1000L, speedMps = 1.5f, speedAccMps = 0.4f, bearingDeg = 0f))
        assertFalse(t.acquiring)
        assertEquals(0.0, t.distanceM, 0.0)
        assertEquals(0, t.segments.sumOf { it.size })
        assertEquals(0, t.acceptedFixes)
        // Standing at the start: the walk up to it doesn't appear.
        for (i in 0..10) t.onFix(GpsFix(51.5, -0.1, 5f, i * 1000L, speedMps = 0f, speedAccMps = 0.4f))
        assertTrue("counted ${t.distanceM} m", t.distanceM < 1.0)
        assertEquals(1, t.segments.sumOf { it.size })

        // Already running at Start: the second before the first fix isn't counted either.
        val rolling = RunTracker()
        rolling.start(0)
        fun running(i: Int) = GpsFix(51.5 + i * 3.0 / 111_195, -0.1, 5f, i * 1000L, speedMps = 3f, speedAccMps = 0.4f, bearingDeg = 0f)
        for (i in -5..-1) rolling.prime(running(i))
        rolling.onFix(running(0))
        assertEquals(0.0, rolling.distanceM, 1e-9)
        rolling.onFix(running(1))
        assertEquals(3.0, rolling.distanceM, 0.1)
    }

    @Test
    fun warmUpRowsRoundTripThroughTheRawLog() {
        val text = GpsLog.HEADER + "\n" + GpsLog.line(fix(1000), provider = GpsLog.WARMUP) + "\n" + GpsLog.line(fix(2000), provider = "gps")
        assertEquals(listOf(true, false), GpsLog.parse(text).map { it.warmup })
    }

    @Test
    fun oldAndFusedFixesAreIgnored() {
        GpsWarmup.add(fix(1_000), "gps")
        GpsWarmup.add(fix(9_000), "fused")
        GpsWarmup.add(fix(9_500), "network")
        GpsWarmup.add(fix(10_000), "gps")
        GpsWarmup.add(fix(10_000), "gps") // the same fix delivered twice
        assertEquals(listOf(10_000L), GpsWarmup.recent(11_000).map { it.fix.timeMs })
        assertTrue(GpsWarmup.recent(16_000).isEmpty())
    }

    @Test
    fun readyNeedsThreeSteadyAccurateFixesWithDoppler() {
        GpsWarmup.add(fix(1_000), "gps")
        GpsWarmup.add(fix(2_000), "gps")
        assertFalse(GpsWarmup.ready(2_000))
        GpsWarmup.add(fix(3_000), "gps")
        assertTrue(GpsWarmup.ready(3_000))
        assertFalse("stale", GpsWarmup.ready(20_000))
        GpsWarmup.add(fix(4_000, accuracyM = 18f), "gps")
        assertFalse("inaccurate", GpsWarmup.ready(4_000))
        for (t in 5..7) GpsWarmup.add(fix(t * 1000L, speed = null), "gps")
        assertFalse("no Doppler", GpsWarmup.ready(7_000))
    }

    companion object {
        /**
         * Five accurate fixes just before [first]: the same motion run backwards from it (still if
         * it is still). GPS error changes slowly, so they share [first]'s offset.
         */
        fun warmUpBefore(first: GpsFix): List<GpsFix> = (5 downTo 1).map { i ->
            val back = (first.speedMps ?: 0f) * i.toDouble()
            val b = Math.toRadians((first.bearingDeg ?: 0f).toDouble())
            first.copy(
                lat = first.lat - back * cos(b) / M_PER_DEG,
                lon = first.lon - back * sin(b) / (M_PER_DEG * cos(Math.toRadians(first.lat))),
                accuracyM = 5f, timeMs = first.timeMs - i * 1000L, speedMps = first.speedMps ?: 0f, speedAccMps = 0.4f, warmup = true,
            )
        }

        private const val M_PER_DEG = 111_195.0
    }
}

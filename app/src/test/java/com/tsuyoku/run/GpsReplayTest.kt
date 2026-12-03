package com.tsuyoku.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Replays raw GPS logs (synthetic fixtures from tools/make_gps_fixtures.py, same format as
 * "Export raw GPS log") through the real tracker. Drop an exported log from the phone into
 * src/test/resources/gps to add a real-world case.
 */
class GpsReplayTest {
    private fun load(name: String): List<GpsFix> =
        GpsLog.parse(javaClass.classLoader!!.getResource("gps/$name.csv")!!.readText())

    private fun withoutDoppler(fixes: List<GpsFix>) = fixes.map { it.copy(speedMps = null, speedAccMps = null, bearingDeg = null) }

    private fun assertNear(expected: Double, actual: Double, fraction: Double, what: String) =
        assertTrue("$what: ${"%.1f".format(actual)} m, expected ${"%.0f".format(expected)} ±${(fraction * 100).toInt()}%",
            actual in expected * (1 - fraction)..expected * (1 + fraction))

    @Test
    fun logRoundTrips() {
        val fixes = load("straight_1km")
        assertEquals(fixes, GpsLog.parse(GpsLog.HEADER + "\n" + fixes.joinToString("\n") { GpsLog.line(it, provider = "gps") }))
    }

    @Test
    fun straightLine() {
        val t = GpsLog.replay(load("straight_1km"))
        assertNear(1000.0, t.distanceM, 0.03, "straight 1 km")
        assertEquals(1, t.segments.count { it.size >= 2 })
        val t2 = GpsLog.replay(withoutDoppler(load("straight_1km")))
        assertNear(1000.0, t2.distanceM, 0.05, "straight 1 km without Doppler speed")
    }

    /** Found on the emulator: it reports speed 0.00 (±0.5) while the position moves at 3 m/s. */
    @Test
    fun wrongZeroDopplerSpeedIsIgnoredWhenThePositionMoves() {
        val lying = load("straight_1km").map { it.copy(speedMps = 0f, speedAccMps = 0.5f, bearingDeg = 0f) }
        assertNear(1000.0, GpsLog.replay(lying).distanceM, 0.06, "straight 1 km with a stuck zero speed")
        // ...while real standing still (speed ~0, position wobbling) still adds nothing.
        assertTrue(GpsLog.replay(load("standing_5min")).distanceM < 3.0)
    }

    @Test
    fun loop() {
        val fixes = load("loop_2laps")
        val t = GpsLog.replay(fixes)
        assertNear(1005.0, t.distanceM, 0.04, "two 80 m laps")
        // The line closes: it ends near where it started.
        val route = t.segments.flatten()
        val gap = RunMath.haversineM(route.first().lat, route.first().lon, route.last().lat, route.last().lon)
        // Start is the lock point ~6 m in; both ends carry ~4 m of GPS error.
        assertTrue("loop ends $gap m from its start", gap < 30.0)
        // Position only: slowly drifting GPS error on a tight 80 m loop adds a few percent.
        assertNear(1005.0, GpsLog.replay(withoutDoppler(fixes)).distanceM, 0.08, "loop without Doppler speed")
    }

    @Test
    fun standingStillFiveMinutes() {
        val t = GpsLog.replay(load("standing_5min"))
        assertTrue("standing added ${t.distanceM} m", t.distanceM < 3.0)
        assertTrue("route grew to ${t.segments.sumOf { it.size }} points", t.segments.sumOf { it.size } <= 3)
        assertNull(t.currentPaceSecPerKm(300_000))
        // Without Doppler speed only the drifting position is left, which can't fully separate
        // drift from slow walking. Real GPS chips report Doppler speed (the debug view shows it);
        // this bounds the fallback (it added 250 m before the 20 s window).
        val t2 = GpsLog.replay(withoutDoppler(load("standing_5min")))
        assertTrue("standing without Doppler added ${t2.distanceM} m", t2.distanceM < 75.0)
    }

    @Test
    fun tunnelGap() {
        val t = GpsLog.replay(load("tunnel_gap"))
        // 400 m + 180 m in the tunnel (bridged in a straight line) + 400 m.
        assertNear(980.0, t.distanceM, 0.04, "tunnel")
        assertEquals("no false re-anchor at the exit", 1, t.segments.count { it.size >= 2 })
    }

    @Test
    fun badFirstFix() {
        val t = GpsLog.replay(load("bad_first_fix"))
        // 600 m run; the stale start ~160 m away must not add a jump.
        assertNear(600.0, t.distanceM, 0.04, "bad first fix")
        val route = t.segments.filter { it.size >= 2 }.flatten()
        val start = route.first()
        // The drawn route starts at the real start (within 20 m), not at the stale fix.
        assertTrue(RunMath.haversineM(start.lat, start.lon, 51.5, -0.1) < 20.0)
    }

    @Test
    fun pausedRunRestoresFromCheckpoint() {
        val fixes = load("straight_1km")
        val t = RunTracker()
        t.start(fixes.first().timeMs)
        fixes.take(150).forEach { t.onFix(it) }
        val cp = t.checkpoint("run1", 1_000L, 2_000L, fixes[149].timeMs, "run1.csv")
        val restored = RunTracker.restore(cp)
        assertEquals(RunState.PAUSED, restored.state)
        assertEquals(t.distanceM, restored.distanceM, 1e-9)
        assertEquals(t.activeDurationMs(fixes[149].timeMs), restored.activeDurationMs(0))
        restored.resume(fixes[150].timeMs)
        fixes.drop(150).forEach { restored.onFix(it) }
        // Resuming loses only the ~2 s lock, and no jump is added across the gap.
        assertNear(1000.0, restored.distanceM, 0.04, "restored run")
    }
}

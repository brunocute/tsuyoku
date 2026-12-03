package com.tsuyoku.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunMathTest {
    // ~1 degree of latitude ≈ 111.2 km; at the equator 1e-4 deg ≈ 11.1 m.
    private val metresPerDegLat = 111_195.0

    private fun north(fromLat: Double, metres: Double) = fromLat + metres / metresPerDegLat

    @Test
    fun haversineKnownDistances() {
        // London (51.5007, -0.1246) to Paris (48.8584, 2.2945) ≈ 341 km.
        assertEquals(341_000.0, RunMath.haversineM(51.5007, -0.1246, 48.8584, 2.2945), 2_000.0)
        assertEquals(100.0, RunMath.haversineM(0.0, 0.0, north(0.0, 100.0), 0.0), 0.5)
        assertEquals(0.0, RunMath.haversineM(10.0, 10.0, 10.0, 10.0), 1e-9)
    }

    @Test
    fun bearings() {
        assertEquals(0.0, RunMath.bearingDeg(0.0, 0.0, 1.0, 0.0), 1e-6)
        assertEquals(90.0, RunMath.bearingDeg(0.0, 0.0, 0.0, 1.0), 1e-6)
        assertEquals(180.0, RunMath.bearingDeg(1.0, 0.0, 0.0, 0.0), 1e-6)
        assertEquals(270.0, RunMath.bearingDeg(0.0, 1.0, 0.0, 0.0), 1e-6)
    }

    @Test
    fun paceAndFormatting() {
        assertEquals(300.0, RunMath.paceSecPerKm(1_000.0, 300_000)!!, 1e-9)
        assertNull(RunMath.paceSecPerKm(5.0, 60_000))
        assertEquals("5'00\"", RunMath.formatPace(300.0))
        assertEquals("4'05\"", RunMath.formatPace(245.4))
        assertEquals("–", RunMath.formatPace(null))
        assertEquals("–", RunMath.formatPace(10_000.0))
        assertEquals("1.23", RunMath.formatKm(1_234.0))
    }

    private fun fix(lat: Double, tSec: Double, acc: Float = 5f) = GpsFix(lat, 0.0, acc, (tSec * 1000).toLong())

    @Test
    fun smootherLocksThenRejectsWeakJumpsAndOutOfOrder() {
        val f = GpsSmoother()
        // Needs three agreeing fixes before anything counts.
        assertTrue(f.offer(fix(0.0, 0.0)) is GpsSmoother.Result.Acquiring)
        assertTrue(f.offer(fix(north(0.0, 1.0), 1.0)) is GpsSmoother.Result.Acquiring)
        val lock = f.offer(fix(north(0.0, 2.0), 2.0))
        assertTrue(lock is GpsSmoother.Result.Accepted && lock.newSegment && lock.stepM == 0.0)
        assertTrue(f.offer(fix(north(0.0, 20.0), 3.0, acc = 60f)) is GpsSmoother.Result.Rejected) // weak fix
        assertTrue(f.offer(fix(north(0.0, 200.0), 4.0)) is GpsSmoother.Result.Rejected) // ~100 m/s jump
        assertTrue(f.offer(fix(north(0.0, 3.0), 5.0)) is GpsSmoother.Result.Accepted)
        assertTrue(f.offer(fix(north(0.0, 4.0), 4.5)) is GpsSmoother.Result.Rejected) // out of order
    }

    @Test
    fun standingStillAccumulatesNoDistance() {
        val t = RunTracker()
        t.start(0)
        // 2 minutes of ±3 m wobble around one spot.
        for (i in 0 until 120) {
            val wobble = if (i % 2 == 0) 3.0 else -3.0
            t.onFix(fix(north(0.0, wobble), i.toDouble(), acc = 8f))
        }
        assertEquals(0.0, t.distanceM, 0.01)
    }

    @Test
    fun steadyRunDistanceTimeAndPace() {
        val t = RunTracker()
        t.start(0)
        // 3 m/s for 200 s = 600 m, one fix per second.
        for (i in 0..200) t.onFix(fix(north(0.0, 3.0 * i), i.toDouble()))
        // The first 2 s (6 m) are spent locking on to a steady fix.
        assertEquals(594.0, t.distanceM, 6.0)
        assertEquals(200_000L, t.activeDurationMs(200_000))
        assertEquals(336.7, t.averagePaceSecPerKm(200_000)!!, 5.0)
        assertEquals(333.3, t.currentPaceSecPerKm(200_000)!!, 8.0)
    }

    @Test
    fun pauseExcludesTimeAndDistanceAndStartsNewSegment() {
        val t = RunTracker()
        t.start(0)
        for (i in 0..60) t.onFix(fix(north(0.0, 3.0 * i), i.toDouble())) // 180 m in 60 s
        t.pause(60_000)
        // Walk 500 m while paused: ignored.
        assertFalse(t.onFix(fix(north(0.0, 680.0), 300.0)))
        t.resume(400_000)
        val base = north(0.0, 680.0)
        for (i in 0..60) t.onFix(fix(base + 3.0 * i / metresPerDegLat, 400.0 + i)) // another 180 m
        t.stop(460_000)
        assertEquals(348.0, t.distanceM, 10.0) // the 500 m gap isn't counted; 2 s lock per segment
        assertEquals(120_000L, t.activeDurationMs(999_999)) // 60 s + 60 s, pause excluded
        assertEquals(RunState.FINISHED, t.state)
        assertEquals(2, t.segments.size)
    }

    @Test
    fun fixesBeforeStartAreIgnored() {
        val t = RunTracker()
        assertFalse(t.onFix(fix(0.0, 0.0)))
        assertEquals(RunState.IDLE, t.state)
    }
}

package com.tsuyoku.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RunHelpersTest {
    @Test
    fun bearingSmootherIgnoresNoiseAndWrapsAroundNorth() {
        val s = BearingSmoother()
        val shown = mutableListOf<Double>()
        // Heading north with ±30° noise, crossing 0/360.
        repeat(60) { i -> s.update(((if (i % 2 == 0) 30.0 else -30.0) + 360) % 360, speedMps = 3.0)?.let(shown::add) }
        val last = shown.last()
        assertTrue("settled at $last", abs(BearingSmoother.angleDiff(0.0, last)) < 12)
        // The camera moves rarely: only when the smoothed heading changes by 4° or more.
        assertTrue(shown.zipWithNext().count { (a, b) -> a != b } < 30)
    }

    @Test
    fun bearingHeldWhileSlow() {
        val s = BearingSmoother()
        s.update(90.0, 3.0)
        assertEquals(90.0, s.update(270.0, 0.5)!!, 1e-9)
    }

    @Test
    fun gpsQualityInPlainWords() {
        assertEquals("Location is off", GpsQuality.describe(5f, 1_000, gpsOn = false, acquiring = false))
        assertEquals("Looking for GPS", GpsQuality.describe(null, null, gpsOn = true, acquiring = true))
        assertEquals("Strong GPS", GpsQuality.describe(5f, 1_000, gpsOn = true, acquiring = false))
        assertEquals("Good GPS", GpsQuality.describe(12f, 1_000, gpsOn = true, acquiring = false))
        assertEquals("Weak GPS, still counting", GpsQuality.describe(40f, 1_000, gpsOn = true, acquiring = false, counting = true))
        assertEquals("Weak GPS", GpsQuality.describe(40f, 1_000, gpsOn = true, acquiring = false))
        assertEquals("Weak GPS, distance paused", GpsQuality.describe(60f, 1_000, gpsOn = true, acquiring = false, counting = true))
        assertEquals("GPS signal lost", GpsQuality.describe(5f, 20_000, gpsOn = true, acquiring = false))
        assertEquals("Getting a steady GPS fix", GpsQuality.describe(6f, 1_000, gpsOn = true, acquiring = true))
    }
}

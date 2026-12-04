package com.tsuyoku.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class SolarTest {
    private fun minutes(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).let { it.hour * 60 + it.minute }

    @Test fun londonMidsummer() {
        val zone = ZoneId.of("Europe/London")
        val noon = ZonedDateTime.of(2024, 6, 21, 13, 0, 0, 0, zone).toInstant().toEpochMilli()
        val (rise, set) = Solar.riseSet(noon, 51.5074, -0.1278, zone)!!
        // Published: sunrise 04:43, sunset 21:21 (BST).
        assertEquals(4 * 60 + 43.0, minutes(rise, zone).toDouble(), 6.0)
        assertEquals(21 * 60 + 21.0, minutes(set, zone).toDouble(), 6.0)
        assertTrue(Solar.altitude(noon, 51.5074, -0.1278) in 60.0..63.0)
    }

    @Test fun delhiInDecember() {
        val zone = ZoneId.of("Asia/Kolkata")
        val t = ZonedDateTime.of(2026, 12, 5, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val (rise, set) = Solar.riseSet(t, 28.6139, 77.2090, zone)!!
        // Published: sunrise about 07:00, sunset about 17:24 (IST).
        assertEquals(7 * 60 + 0.0, minutes(rise, zone).toDouble(), 8.0)
        assertEquals(17 * 60 + 24.0, minutes(set, zone).toDouble(), 8.0)
        val f = Solar.dayFraction(t, 28.6139, 77.2090, zone)
        assertTrue("$f", f in 0.4..0.55)
        val night = ZonedDateTime.of(2026, 12, 5, 23, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertTrue(Solar.altitude(night, 28.6139, 77.2090) < -30)
    }

    @Test fun polarNightHasNoRiseOrSet() {
        val zone = ZoneId.of("Europe/Oslo")
        val t = ZonedDateTime.of(2024, 12, 21, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertNull(Solar.riseSet(t, 78.22, 15.65, zone)) // Svalbard
        assertEquals(-0.5, Solar.dayFraction(t, 78.22, 15.65, zone), 0.0)
        val summer = ZonedDateTime.of(2024, 6, 21, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(0.5, Solar.dayFraction(summer, 78.22, 15.65, zone), 0.0)
        assertNotNull(Solar.riseSet(summer, 51.5, 0.0, zone))
    }

    @Test fun moonPhases() {
        val full = Instant.parse("2024-04-23T23:49:00Z").toEpochMilli()
        val new = Instant.parse("2024-04-08T18:21:00Z").toEpochMilli()
        assertTrue(Solar.moonLit(full) > 0.97)
        assertTrue(Solar.moonLit(new) < 0.03)
        assertEquals(0.5, Solar.moonAge(full), 0.03)
    }

    @Test fun guessFollowsTheTimeZone() {
        val (_, lon) = Solar.guess(Instant.parse("2026-12-05T00:00:00Z").toEpochMilli(), ZoneId.of("Asia/Kolkata"))
        assertEquals(82.5, lon, 0.01)
    }
}

package com.tsuyoku.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SatelliteStatsTest {
    @Test
    fun averagesTheStrongestFourAndTimesNoSatellites() {
        val s = SatelliteStats()
        assertEquals(0L, s.noneForMs(60_000))
        s.update(1_000, 0, listOf(10f, 0f, 20f, 40f, 30f, 50f))
        assertEquals(35f, s.cn0Top4!!, 0.01f)
        s.update(15_000, 0, emptyList())
        assertEquals(24_000L, s.noneForMs(25_000))
        s.update(26_000, 7, listOf(30f))
        assertEquals(0L, s.noneForMs(60_000))
        assertEquals(7, s.used)
    }

    @Test
    fun asksYouOutsideAfterTwentySecondsWithoutSatellites() {
        fun words(noSats: Long, accuracy: Float? = null) = GpsQuality.describe(accuracy, accuracy?.let { 500 }, gpsOn = true, acquiring = true, noSatsMs = noSats)
        assertNotEquals("Go outside for GPS", words(19_000))
        assertEquals("Go outside for GPS", words(20_000))
        assertEquals("a good fix says otherwise", "Getting a steady GPS fix", words(60_000, 6f))
    }

    @Test
    fun logsKeepTheNewColumnsAndOldLogsStillRead() {
        val fix = GpsFix(51.5, -0.1, 5f, 1_000, satsUsed = 11, cn0Top4 = 34.5f)
        assertEquals(listOf(fix), GpsLog.parse(GpsLog.HEADER + "\n" + GpsLog.line(fix, provider = "gps")))
        val old = GpsLog.parse("1000,1000,51.5000000,-0.1000000,5.00,,,,,gps").single()
        assertEquals(null, old.satsUsed)
        assertEquals(null, old.cn0Top4)
    }
}

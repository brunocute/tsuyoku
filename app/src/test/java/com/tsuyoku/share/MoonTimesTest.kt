package com.tsuyoku.share

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** The moon rises opposite the sun when full and with it when new: a check that needs no network. */
class MoonTimesTest {
    private fun riseHour(date: LocalDate): Double {
        val rise = Solar.moonRiseSet(date, 0.0, 0.0, ZoneOffset.UTC).first!!
        return rise.hour + rise.minute / 60.0
    }

    @Test
    fun aFullMoonRisesAroundSunset() {
        assertTrue(riseHour(LocalDate.of(2000, 1, 21)) in 16.5..19.5)
    }

    @Test
    fun aNewMoonRisesAroundSunrise() {
        assertTrue(riseHour(LocalDate.of(2000, 1, 6)) in 4.5..7.5)
    }

    @Test
    fun aDayWithoutAMoonriseHappensAtMostTwiceAMonth() {
        val missing = (0L until 30L).count { Solar.moonRiseSet(LocalDate.of(2026, 12, 1).plusDays(it), 51.5, -0.13, ZoneOffset.UTC).first == null }
        assertTrue("$missing days without a moonrise", missing <= 2)
    }
}

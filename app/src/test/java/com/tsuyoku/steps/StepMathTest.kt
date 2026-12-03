package com.tsuyoku.steps

import com.tsuyoku.ui.components.ChartRange
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

class StepMathTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 12, 3)
    private fun ms(h: Int, m: Int = 0, d: LocalDate = day) = LocalDateTime.of(d, java.time.LocalTime.of(h, m)).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val boot = ms(0, 0, day.minusDays(1))

    @Test
    fun firstReadingIsOnlyABaseline() {
        val log = StepMath.sample(PhoneStepLog(), counter = 5_000, nowMs = ms(9), bootMs = boot, zone = zone)
        assertEquals(5_000L, log.lastCounter)
        assertEquals(0, log.hourly.values.sum())
    }

    @Test
    fun differencesLandInTheHoursTheyHappened() {
        var log = StepMath.sample(PhoneStepLog(), 1_000, ms(9), boot, zone)
        log = StepMath.sample(log, 1_600, ms(11), boot, zone) // 600 steps over 9:00-11:00
        val h = StepMath.history(log, day, zone)
        assertEquals(600, h.on(day))
        assertEquals(300, h.todayHours[9])
        assertEquals(300, h.todayHours[10])
    }

    @Test
    fun stepsAcrossMidnightAreSplitBetweenDays() {
        var log = StepMath.sample(PhoneStepLog(), 10_000, ms(23, 30, day.minusDays(1)), boot, zone)
        log = StepMath.sample(log, 10_400, ms(0, 30), boot, zone) // 400 steps 23:30-00:30
        val h = StepMath.history(log, day, zone)
        assertEquals(200, h.on(day.minusDays(1)))
        assertEquals(200, h.on(day))
    }

    @Test
    fun aLowerReadingMeansARebootAndCountsFromZero() {
        var log = StepMath.sample(PhoneStepLog(), 8_000, ms(8), boot, zone)
        log = StepMath.sample(log, 300, ms(9), boot, zone) // counter reset by a restart
        assertEquals(300, StepMath.history(log, day, zone).on(day))
    }

    @Test
    fun aNewBootTimeIsARebootEvenIfTheCounterIsHigher() {
        var log = StepMath.sample(PhoneStepLog(), 200, ms(8), boot, zone)
        val newBoot = ms(8, 30)
        log = StepMath.sample(log, 900, ms(9), newBoot, zone) // restarted at 8:30, walked 900 since
        val h = StepMath.history(log, day, zone)
        assertEquals(900, h.on(day))
        assertEquals(900, h.todayHours[8]) // only 8:30-9:00 counts, not 8:00-8:30
    }

    @Test
    fun spreadingKeepsTheTotalExact() {
        val out = StepMath.spread(emptyMap(), 1_001, ms(6, 10), ms(9, 50), zone)
        assertEquals(1_001, out.values.sum())
    }

    @Test
    fun longGapsOnlyFillTheLastTwelveHours() {
        var log = StepMath.sample(PhoneStepLog(), 0, ms(0, 0, day.minusDays(2)), boot, zone)
        log = StepMath.sample(log, 2_400, ms(12), boot, zone)
        val h = StepMath.history(log, day, zone)
        assertEquals(2_400, h.on(day))
        assertEquals(0, h.on(day.minusDays(1)))
    }

    @Test
    fun chartWindowsMatchTheWorkoutTab() {
        val history = StepHistory(
            daily = mapOf(day to 6_000, day.minusDays(6) to 1_000, day.minusDays(7) to 9_999),
            todayHours = mapOf(7 to 1_000, 10 to 2_000, 22 to 3_000),
        )
        assertEquals(listOf(1_000, 2_000, 0, 0, 0, 3_000), StepChart.periods(history, ChartRange.DAY, day, Locale.US).map { it.steps })
        val week = StepChart.periods(history, ChartRange.WEEK, day, Locale.US)
        assertEquals("Thu", week.last().label)
        assertEquals(6_000, week.last().steps)
        assertEquals(1_000, week.first().steps)
        assertEquals(listOf(0, 0, 9_999, 7_000), StepChart.periods(history, ChartRange.MONTH, day, Locale.US).map { it.steps })
    }

    @Test
    fun estimates() {
        assertEquals(7.5, StepMath.km(10_000), 1e-9)
        assertEquals(400, StepMath.kcal(10_000))
        assertEquals(91, StepMath.activeMinutes(10_000))
    }
}

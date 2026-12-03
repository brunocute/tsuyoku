package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class WaterStatsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 3)
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).toInstant(zone).toEpochMilli()

    private val log = WaterLog(
        goalMl = 2_000,
        entries = listOf(
            WaterEntry(atMs = at(today, 8), ml = 500),
            WaterEntry(atMs = at(today, 12), ml = 750),
            WaterEntry(atMs = at(today.minusDays(1), 9), ml = 2_000),
            WaterEntry(atMs = at(today.minusDays(2), 9), ml = 2_500),
            WaterEntry(atMs = at(today.minusDays(4), 9), ml = 3_000),
        ),
    )

    @Test
    fun totalsAndProgress() {
        assertEquals(1_250, WaterStats.totalOn(log, today, zone))
        assertEquals(0.625f, WaterStats.progress(1_250, 2_000), 1e-6f)
        assertEquals(1f, WaterStats.progress(5_000, 2_000), 1e-6f)
        assertEquals(0f, WaterStats.progress(100, 0), 1e-6f)
        assertEquals(listOf(750, 500), WaterStats.entriesOn(log, today, zone).map { it.ml })
    }

    @Test
    fun dailyTotalsIncludeEmptyDaysOldestFirst() {
        val totals = WaterStats.dailyTotals(log, today, 5, zone)
        assertEquals(listOf(3_000, 0, 2_500, 2_000, 1_250), totals.map { it.second })
        assertEquals(today, totals.last().first)
    }

    @Test
    fun goalStreakSkipsUnfinishedToday() {
        assertEquals(2, WaterStats.goalStreak(log, today, zone))
    }

    @Test
    fun goalIsClamped() {
        assertEquals(WaterStats.MIN_GOAL, WaterStats.clampGoal(0))
        assertEquals(WaterStats.MAX_GOAL, WaterStats.clampGoal(100_000))
        assertEquals(2_250, WaterStats.clampGoal(2_250))
    }
}

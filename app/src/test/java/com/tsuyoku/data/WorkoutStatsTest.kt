package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class WorkoutStatsTest {
    private val zone = ZoneOffset.UTC
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).toInstant(zone).toEpochMilli()
    private val today = LocalDate.of(2026, 12, 3)

    private fun s(type: ExerciseType, day: LocalDate, hour: Int, reps: Int) =
        WorkoutSession(type = type, startedAtMs = at(day, hour), endedAtMs = at(day, hour) + 60_000, reps = reps)

    private val sessions = listOf(
        s(ExerciseType.PUSH_UP, today, 9, 20),
        s(ExerciseType.PUSH_UP, today, 18, 15),
        s(ExerciseType.PULL_UP, today, 18, 6),
        s(ExerciseType.PUSH_UP, today.minusDays(1), 8, 25),
    )

    @Test
    fun repsOnDayAndBest() {
        assertEquals(35, WorkoutStats.repsOn(sessions, ExerciseType.PUSH_UP, today, zone))
        assertEquals(6, WorkoutStats.repsOn(sessions, ExerciseType.PULL_UP, today, zone))
        assertEquals(25, WorkoutStats.bestSet(sessions, ExerciseType.PUSH_UP))
        assertEquals(0, WorkoutStats.bestSet(sessions, ExerciseType.MUSCLE_UP))
        assertEquals(60, WorkoutStats.totalReps(sessions, ExerciseType.PUSH_UP))
    }

    @Test
    fun streakCountsBackFromTodayOrYesterday() {
        val days = setOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(4))
        assertEquals(3, WorkoutStats.streakDays(days, today))
        assertEquals(2, WorkoutStats.streakDays(days - today, today))
        assertEquals(0, WorkoutStats.streakDays(emptySet(), today))
    }

    @Test
    fun groupsByDayNewestFirst() {
        val grouped = WorkoutStats.byDay(sessions, zone)
        assertEquals(listOf(today, today.minusDays(1)), grouped.map { it.first })
        val todayReps = grouped.first().second.map { it.reps }
        // Newest first: both 18:00 sets (in either order), then the 09:00 set.
        assertEquals(setOf(15, 6), todayReps.take(2).toSet())
        assertEquals(20, todayReps.last())
    }
}

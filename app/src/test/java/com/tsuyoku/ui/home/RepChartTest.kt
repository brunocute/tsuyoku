package com.tsuyoku.ui.home

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.trainer.DayPlan
import com.tsuyoku.trainer.PlanItem
import com.tsuyoku.ui.components.ChartRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

class RepChartTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 3) // a Thursday

    private fun set(day: LocalDate, hour: Int, reps: Int, type: ExerciseType = ExerciseType.PUSH_UP) =
        WorkoutSession(type = type, startedAtMs = day.atTime(hour, 30).toInstant(zone).toEpochMilli(), endedAtMs = 0, reps = reps)

    @Test
    fun dayBucketsSplitTodayByTime() {
        val sessions = listOf(set(today, 7, 10), set(today, 10, 5), set(today, 22, 8), set(today.minusDays(1), 10, 99))
        val bars = RepChart.periods(sessions, ExerciseType.PUSH_UP, ChartRange.DAY, today, zone, Locale.US)
        assertEquals(listOf("6a", "9a", "12p", "3p", "6p", "9p"), bars.map { it.label })
        assertEquals(listOf(10, 5, 0, 0, 0, 8), bars.map { it.reps })
        assertEquals(23, bars.sumOf { it.reps })
    }

    @Test
    fun weekIsLastSevenDaysEndingToday() {
        val sessions = listOf(set(today, 9, 12), set(today, 18, 3), set(today.minusDays(6), 9, 7), set(today.minusDays(7), 9, 50))
        val bars = RepChart.periods(sessions, ExerciseType.PUSH_UP, ChartRange.WEEK, today, zone, Locale.US)
        assertEquals("Fri", bars.first().label)
        assertEquals("Thu", bars.last().label)
        assertEquals(7, bars.first().reps)
        assertEquals(15, bars.last().reps)
        assertEquals(2, bars.last().sets)
        assertEquals(22, bars.sumOf { it.reps })
    }

    @Test
    fun monthIsFourWeeksAndIgnoresOtherExercises() {
        val sessions = listOf(
            set(today, 9, 10),
            set(today.minusDays(7), 9, 20),
            set(today.minusDays(27), 9, 30),
            set(today.minusDays(28), 9, 40),
            set(today, 9, 6, ExerciseType.PULL_UP),
        )
        val bars = RepChart.periods(sessions, ExerciseType.PUSH_UP, ChartRange.MONTH, today, zone, Locale.US)
        assertEquals(listOf("W1", "W2", "W3", "W4"), bars.map { it.label })
        assertEquals(listOf(30, 0, 20, 10), bars.map { it.reps })
    }

    @Test
    fun plannedRepsComeOnlyFromTodaysTrainingItems() {
        val plan = DayPlan(
            today, isRest = false, title = "Push focus",
            items = listOf(
                PlanItem("Push-ups", 5, 6, exercise = ExerciseType.PUSH_UP),
                PlanItem("Pull-ups", 3, 2, exercise = ExerciseType.PULL_UP),
                PlanItem("Pull-up negatives", 2, 3),
            ),
            isDone = false,
        )
        assertEquals(30, RepChart.plannedReps(plan, ExerciseType.PUSH_UP))
        assertEquals(6, RepChart.plannedReps(plan, ExerciseType.PULL_UP))
        assertNull(RepChart.plannedReps(plan, ExerciseType.MUSCLE_UP))
        assertNull(RepChart.plannedReps(plan.copy(isRest = true), ExerciseType.PUSH_UP))
        assertNull(RepChart.plannedReps(null, ExerciseType.PUSH_UP))
    }
}

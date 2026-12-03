package com.tsuyoku.trainer

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.TrainerSettings
import com.tsuyoku.data.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class TrainerPlanTest {
    private val zone = ZoneOffset.UTC
    private val monday = LocalDate.of(2026, 11, 30) // a Monday
    private fun settings(push: Int = 20, pull: Int = 6, days: Int = 3) =
        TrainerSettings(startedOnEpochDay = monday.toEpochDay(), pushUpMax = push, pullUpMax = pull, daysPerWeek = days)

    private fun week(s: TrainerSettings, day: LocalDate = monday, sessions: List<WorkoutSession> = emptyList(), step: String? = null) =
        TrainerPlan.weekPlan(s, day, sessions, step, zone)

    @Test
    fun restDaysFillTheWeek() {
        for (n in 2..5) {
            val plan = week(settings(days = n))
            assertEquals(7, plan.size)
            assertEquals(n, plan.count { !it.isRest })
            assertEquals(7 - n, plan.count { it.isRest })
        }
    }

    @Test
    fun threeDaysAreSpreadWithRestBetween() {
        val plan = week(settings(days = 3))
        assertEquals(listOf(false, true, false, true, false, true, true), plan.map { it.isRest })
    }

    @Test
    fun repsRampThenDeload() {
        val s = settings(push = 20)
        fun pushRepsInWeek(w: Int) = week(s, monday.plusWeeks(w.toLong())).first { !it.isRest }
            .items.first { it.exercise == ExerciseType.PUSH_UP }.reps
        assertEquals(10, pushRepsInWeek(0)) // 50%
        assertEquals(11, pushRepsInWeek(1)) // 55%
        assertEquals(12, pushRepsInWeek(2)) // 60%
        assertEquals(8, pushRepsInWeek(3)) // 40% deload
        assertEquals(10, pushRepsInWeek(4)) // new cycle
        assertTrue(week(s, monday.plusWeeks(3)).first { !it.isRest }.title.contains("deload"))
    }

    @Test
    fun maxProgressesFromCountedSets() {
        val best = WorkoutSession(
            type = ExerciseType.PUSH_UP,
            startedAtMs = monday.minusDays(3).atStartOfDay().toInstant(zone).toEpochMilli(),
            endedAtMs = 0,
            reps = 40,
        )
        val reps = week(settings(push = 20), sessions = listOf(best)).first { !it.isRest }
            .items.first { it.exercise == ExerciseType.PUSH_UP }.reps
        assertEquals(20, reps) // 50% of the counted 40, not the entered 20

        val old = best.copy(startedAtMs = monday.minusDays(60).atStartOfDay().toInstant(zone).toEpochMilli())
        assertEquals(20, TrainerPlan.effectiveMax(20, listOf(old), ExerciseType.PUSH_UP, monday, zone))
    }

    @Test
    fun pullUpBeginnersGetNegatives() {
        val zero = week(settings(pull = 0)).first { !it.isRest }.items
        assertTrue(zero.any { it.label == "Pull-up negatives" })
        assertFalse(zero.any { it.label == "Pull-ups" })
        val low = week(settings(pull = 2)).first { !it.isRest }.items
        assertTrue(low.any { it.label == "Pull-ups" && it.reps == 1 })
        assertTrue(low.any { it.label == "Pull-up negatives" })
    }

    @Test
    fun alternatingFocusAndMuscleUpWork() {
        val plan = week(settings(pull = 10), step = "5 jumping muscle-ups").filter { !it.isRest }
        assertTrue(plan[0].title.startsWith("Push focus"))
        assertTrue(plan[1].title.startsWith("Pull focus"))
        assertEquals(5, plan[0].items.first { it.exercise == ExerciseType.PUSH_UP }.sets)
        assertNotNull(plan[1].items.firstOrNull { it.exercise == ExerciseType.MUSCLE_UP })
        assertNull(plan[0].items.firstOrNull { it.exercise == ExerciseType.MUSCLE_UP })
    }

    @Test
    fun repsNeverBelowOneAndDoneDaysMarked() {
        val s = settings(push = 1).copy(completedDays = setOf(monday.toEpochDay()))
        val plan = week(s)
        assertTrue(plan.flatMap { it.items }.all { it.reps >= 1 && it.sets >= 1 })
        assertTrue(plan.first().isDone)
        assertFalse(plan[2].isDone)
    }

    @Test
    fun daysBeforeThePlanStartedAreNotTrainingDays() {
        val thursdayStart = settings().copy(startedOnEpochDay = monday.plusDays(3).toEpochDay())
        val plan = week(thursdayStart, day = monday.plusDays(3))
        assertTrue(plan.take(3).all { it.isRest && it.items.isEmpty() })
        assertEquals(1, plan.count { !it.isRest }) // only Friday remains this week
    }

    @Test
    fun weekendRestSuggestsEasyRun() {
        val sunday = week(settings(days = 3)).last()
        assertTrue(sunday.isRest)
        assertTrue(sunday.items.any { it.label.contains("run") })
    }
}

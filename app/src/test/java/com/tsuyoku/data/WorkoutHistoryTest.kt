package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutHistoryTest {
    private val min = 60_000L
    private fun set(start: Long, reps: Int, type: ExerciseType = ExerciseType.SQUAT) = WorkoutSession(type = type, startedAtMs = start, endedAtMs = start + min, reps = reps)

    @Test fun setsCloseTogetherAreOneWorkout() {
        val w = WorkoutHistory.workouts(listOf(set(0, 10), set(3 * min, 12), set(5 * min, 8), set(200 * min, 5), set(1 * min, 9, ExerciseType.PUSH_UP)), ExerciseType.SQUAT)
        assertEquals(listOf(30, 5), w.map { it.reps })
        assertEquals(6 * min, w[0].durationMs)
        assertEquals(12, w[0].bestSet)
    }

    @Test fun comparesWithLastTime() {
        val past = listOf(PastWorkout(0, 100_000, 20, 2, 10), PastWorkout(0, 120_000, 24, 3, 8))
        assertEquals(
            listOf("+6 reps on last time (24 reps)", "4.0 s per rep, 1.0 s quicker", "Your best ever (was 24 reps)"),
            WorkoutHistory.compare(30, 120_000, past, seconds = false),
        )
    }

    @Test fun firstWorkout() {
        assertEquals(1, WorkoutHistory.compare(10, 1, emptyList(), false).size)
    }

    @Test fun timedUsesSeconds() {
        assertEquals(listOf("5s fewer than last time (60s)"), WorkoutHistory.compare(55, 60_000, listOf(PastWorkout(0, 60_000, 60, 1, 60)), seconds = true))
    }
}

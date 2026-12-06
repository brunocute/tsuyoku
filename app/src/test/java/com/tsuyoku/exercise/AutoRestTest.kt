package com.tsuyoku.exercise

import com.tsuyoku.data.ExerciseType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** NEXT2 5: auto rest across exercises and efforts. A plain formula; works with AI off. */
class AutoRestTest {
    @Test
    fun basesPerKindOfExercise() {
        assertEquals(45, AutoRest.seconds(ExerciseType.JUMPING_JACK, reps = 10, target = 10))
        assertEquals(60, AutoRest.seconds(ExerciseType.PUSH_UP, reps = 10, target = 10))
        assertEquals(75, AutoRest.seconds(ExerciseType.PULL_UP, reps = 5, target = 5))
        assertEquals(60, AutoRest.seconds(ExerciseType.SQUAT, reps = 10, target = 10))
        assertEquals(75, AutoRest.seconds(ExerciseType.LUNGE, reps = 10, target = 10))
        assertEquals(50, AutoRest.seconds(ExerciseType.PLANK, reps = 40, target = 40))
        assertEquals(60, AutoRest.seconds(ExerciseType.DEAD_HANG, reps = 20, target = 20))
    }

    @Test
    fun tenSecondsPerRepAboveTwelve() {
        assertEquals(80, AutoRest.seconds(ExerciseType.PUSH_UP, reps = 14, target = 14))
        // Holds count seconds, not reps: no extra.
        assertEquals(50, AutoRest.seconds(ExerciseType.PLANK, reps = 90, target = 90))
    }

    @Test
    fun nearFailureAddsFifteenAndEasyTakesTen() {
        assertEquals(75, AutoRest.seconds(ExerciseType.PUSH_UP, reps = 8, target = 10)) // below target
        assertEquals(75, AutoRest.seconds(ExerciseType.PUSH_UP, reps = 10, target = 10, effort = SetEffort.HARD))
        val slowing = listOf(1000L, 1000L, 1000L, 1100L, 1700L)
        assertTrue(AutoRest.nearFailure(5, 5, slowing))
        assertFalse(AutoRest.nearFailure(5, 5, listOf(1000L, 1050L, 980L, 1020L, 1000L)))
        assertEquals(50, AutoRest.seconds(ExerciseType.PUSH_UP, reps = 10, target = 10, effort = SetEffort.EASY))
    }

    @Test
    fun clampedAndRoundedToFive() {
        // 60 + 10 * 28 = 340 → 120.
        assertEquals(120, AutoRest.seconds(ExerciseType.PUSH_UP, reps = 40, target = 40))
        // Pull-ups at max effort may go to 150.
        assertEquals(150, AutoRest.seconds(ExerciseType.PULL_UP, reps = 20, target = 22))
        assertEquals(120, AutoRest.seconds(ExerciseType.PULL_UP, reps = 20, target = 20))
        assertEquals(30, AutoRest.seconds(ExerciseType.JUMPING_JACK, reps = 10, target = 10, effort = SetEffort.EASY, adjust = -60))
        assertEquals(0, AutoRest.seconds(ExerciseType.PUSH_UP, reps = 10, target = 10, adjust = 7) % 5)
    }

    @Test
    fun userOverridesAndTeenMinimumApply() {
        assertEquals(75, AutoRest.seconds(ExerciseType.PUSH_UP, reps = 10, target = 10, adjust = 15))
        assertEquals(90, AutoRest.seconds(ExerciseType.JUMPING_JACK, reps = 10, target = 10, minRest = 90))
        assertEquals("Rest 75 s (auto)", AutoRest.label(75))
    }
}

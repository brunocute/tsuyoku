package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class MilestonesTest {
    private fun set(type: ExerciseType, reps: Int, day: Int, edited: Int = 0): WorkoutSession {
        val ms = LocalDate.of(2026, 12, day).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        return WorkoutSession(id = "$type$day$reps", type = type, startedAtMs = ms, endedAtMs = ms + 1000, reps = reps, edited = edited)
    }

    private fun titles(vararg s: WorkoutSession) = Milestones.reached(s.toList(), ZoneOffset.UTC).map { it.title }

    @Test
    fun theFirstPullUpIsDatedWhenItHappened() {
        val m = Milestones.reached(listOf(set(ExerciseType.PULL_UP, 1, 3), set(ExerciseType.PULL_UP, 2, 8)), ZoneOffset.UTC)
        assertEquals(listOf(Milestones.Milestone("First pull-up", LocalDate.of(2026, 12, 3))), m)
    }

    @Test
    fun biggerSetsAddMilestonesNewestFirst() {
        assertEquals(listOf("First set of 10 push-ups", "First push-up"), titles(set(ExerciseType.PUSH_UP, 4, 1), set(ExerciseType.PUSH_UP, 12, 2)))
    }

    @Test
    fun repsAddedAfterwardsDontCount() {
        assertTrue(titles(set(ExerciseType.PULL_UP, 2, 1, edited = 2)).isEmpty())
    }
}

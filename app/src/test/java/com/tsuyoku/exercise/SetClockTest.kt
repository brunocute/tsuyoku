package com.tsuyoku.exercise

import com.tsuyoku.data.ExerciseType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SetClockTest {
    @Test
    fun setStartsWhenTheFirstRepBegan() {
        val clock = SetClock()
        clock.onRep(nowMs = 10_000, repDurationMs = 1_800)
        clock.onRep(nowMs = 12_000, repDurationMs = 1_700)
        val session = clock.finish(ExerciseType.PUSH_UP, reps = 2, recording = null, nowMs = 13_000)!!
        assertEquals(8_200, session.startedAtMs)
        assertEquals(13_000, session.endedAtMs)
    }

    @Test
    fun singleRepSetHasARealDuration() {
        val clock = SetClock()
        clock.onRep(nowMs = 5_000, repDurationMs = 1_500)
        val session = clock.finish(ExerciseType.PUSH_UP, reps = 1, recording = null, nowMs = 5_000)!!
        assertEquals(1_500, session.endedAtMs - session.startedAtMs)
    }

    @Test
    fun emptySetIsNotSavedAndClockResets() {
        val clock = SetClock()
        assertNull(clock.finish(ExerciseType.PUSH_UP, reps = 0, recording = null, nowMs = 1_000))
        clock.onRep(nowMs = 2_000, repDurationMs = 500)
        clock.finish(ExerciseType.PUSH_UP, reps = 1, recording = null, nowMs = 2_000)
        clock.onRep(nowMs = 9_000, repDurationMs = 1_000)
        val next = clock.finish(ExerciseType.PUSH_UP, reps = 1, recording = null, nowMs = 9_000)!!
        assertEquals(8_000, next.startedAtMs)
    }

    @Test
    fun recordingStartsTheSetEvenBeforeAnyRep() {
        val clock = SetClock()
        clock.onRecordingStarted(nowMs = 1_000)
        clock.onRep(nowMs = 4_000, repDurationMs = 1_000)
        val session = clock.finish(ExerciseType.PUSH_UP, reps = 1, recording = "a.mp4", nowMs = 6_000)!!
        assertEquals(1_000, session.startedAtMs)
        assertEquals("a.mp4", session.recording)
    }

    @Test
    fun setsAreSavedWithTheirStrictness() {
        val clock = SetClock()
        clock.onRep(nowMs = 10_000, repDurationMs = 2_000)
        val session = clock.finish(ExerciseType.PUSH_UP, reps = 1, recording = null, nowMs = 12_000, strictness = com.tsuyoku.data.Strictness.RELAXED)!!
        org.junit.Assert.assertEquals(com.tsuyoku.data.Strictness.RELAXED, session.strictness)
        org.junit.Assert.assertFalse(session.byHand)
    }
}

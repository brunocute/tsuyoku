package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbilityCheckTest {
    private val base = AppSettings(favourites = listOf(ExerciseType.PULL_UP, ExerciseType.PUSH_UP, ExerciseType.SQUAT))

    @Test
    fun offersOneFavouriteAtATime() {
        // Pull-ups have no range check, so push-ups come first.
        assertEquals(ExerciseType.PUSH_UP, PersonalRanges.nextOffer(base))
        assertEquals("Not tested", PersonalRanges.status(ExerciseType.PUSH_UP, base))
    }

    @Test
    fun normalCantAndSkipped() {
        val normal = base.copy(ranges = mapOf(ExerciseType.PUSH_UP to PersonalRange(96.4, 1)), abilities = mapOf(ExerciseType.PUSH_UP to Ability.CAN))
        assertFalse(PersonalRanges.needsCheck(ExerciseType.PUSH_UP, normal))
        assertEquals("Can · your range 96°", PersonalRanges.status(ExerciseType.PUSH_UP, normal))
        assertEquals(ExerciseType.SQUAT, PersonalRanges.nextOffer(normal))

        val cant = base.copy(abilities = mapOf(ExerciseType.PUSH_UP to Ability.CANT_YET))
        assertEquals("Can't yet", PersonalRanges.status(ExerciseType.PUSH_UP, cant))
        assertFalse(PersonalRanges.needsCheck(ExerciseType.PUSH_UP, cant))

        val skipped = base.copy(abilityAsked = setOf(ExerciseType.PUSH_UP, ExerciseType.SQUAT))
        assertNull(PersonalRanges.nextOffer(skipped))
        assertEquals("Not tested", PersonalRanges.status(ExerciseType.PUSH_UP, skipped))
    }

    @Test
    fun retestSuggestedAfterProgress() {
        val r = PersonalRange(100.0, 1_000)
        assertFalse(PersonalRanges.retestDue(r, 20, 1_020))
        assertFalse(PersonalRanges.retestDue(r, 5, 1_040))
        assertTrue(PersonalRanges.retestDue(r, 10, 1_028))
        assertFalse(PersonalRanges.retestDue(null, 50, 2_000))
    }

    @Test
    fun oldHistoryLoadsUnchanged() {
        val json = """{"sessions":[{"type":"PUSH_UP","reps":12,"startedAtMs":1000,"endedAtMs":5000}]}"""
        val log = AppJson.decodeFromString(WorkoutLog.serializer(), json)
        assertFalse(log.sessions.single().personalRange)
        assertEquals(12, log.sessions.single().reps)
    }
}

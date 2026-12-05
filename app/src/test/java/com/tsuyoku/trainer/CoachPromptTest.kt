package com.tsuyoku.trainer

import com.tsuyoku.data.ExerciseType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachPromptTest {
    private val day = CoachDay(listOf(CoachItem(ExerciseType.PUSH_UP, 3, 11, Change.UP, 10)), restDay = false)
    private val facts = CoachPrompt.facts(day, Feel.NORMAL, mapOf(ExerciseType.PUSH_UP to listOf(10, 10, 10)))

    @Test
    fun factsCarryThePlanAndTheReason() {
        assertTrue(facts.contains("Push-ups 3 sets of 11 reps"))
        assertTrue(facts.contains("last time: 10, 10, 10"))
        assertTrue(facts.contains("goes up a little"))
        assertTrue(CoachPrompt.STYLE.contains("Never invent numbers")) // sent as the system instruction
        assertTrue(CoachPrompt.intro(facts).contains(facts))
        assertTrue(CoachPrompt.facts(CoachDay(emptyList(), true, "Rest day in your timetable."), Feel.TIRED, emptyMap()).startsWith("Today is a rest day"))
    }

    @Test
    fun keepsAGoodReply() {
        assertEquals(
            "You hit all 10s last time, so today is 3 sets of 11. Nice and steady.",
            CoachPrompt.clean("  \"You hit all 10s last time, so today is 3 sets of 11.  Nice and steady.\" ", facts),
        )
    }

    @Test
    fun throwsAwayInventedNumbersPersonClaimsAndRambling() {
        assertNull(CoachPrompt.clean("Let's go for 20 push-ups today!", facts))
        assertNull(CoachPrompt.clean("As an AI, I think you should rest.", facts))
        assertNull(CoachPrompt.clean("Great job. ".repeat(40), facts))
        assertNull(CoachPrompt.clean("", facts))
        assertNull(CoachPrompt.clean(null, facts))
    }
}

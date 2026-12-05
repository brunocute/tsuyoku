package com.tsuyoku.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachWordsTest {
    private val hang = Move.of(Ladders.byId("pull_hang")!!, 3, 20, 60, "Builds the grip and shoulders you need to pull.")
    private val plank = Move.of(Ladders.byId("core_plank30")!!, 2, 25, 45, "A tight middle keeps you steady.")
    private val session = Session("Pull-up day", SessionKind.STRENGTH, 18, Warmup(5, "March on the spot."), listOf(hang, plank))

    @Test
    fun goodRewordingIsKept() {
        val r = "Today builds your grip with dead hangs and a steady plank. Keep 2 reps in reserve."
        assertEquals(r, CoachWords.clean(r, session))
    }

    @Test
    fun changedNumbersInventedExercisesAndLongRepliesAreDropped() {
        assertNull(CoachWords.clean("Do 5 sets of 30 seconds of dead hangs.", session)) // numbers not in the plan
        assertNull(CoachWords.clean("Finish with some burpees for fun.", session)) // not in the plan
        assertNull(CoachWords.clean("Add a few push-ups at the end.", session))
        assertNull(CoachWords.clean("word ".repeat(80), session))
        assertNull(CoachWords.clean("As an AI, I think this is good.", session))
        assertNull(CoachWords.clean(null, session))
    }

    @Test
    fun theTemplateNeedsNoModelAndMatchesThePlan() {
        val t = CoachWords.template(session)
        assertTrue(t.startsWith("Pull-up day: dead hang first."))
        assertEquals(t, CoachWords.clean(t, session) ?: t)
        val p = CoachWords.prompt(session)
        assertTrue(p.contains("Dead hang 3 × 20 s"))
        assertTrue(p.contains("rest 60 s"))
    }
}

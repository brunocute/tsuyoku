package com.tsuyoku.exercise

import com.tsuyoku.data.ExerciseType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** NEXT2 3: what the rules see in a saved set, and the checks every AI analysis must pass. */
class SetAnalysisTest {
    private val trace = SetTrace(
        type = ExerciseType.PUSH_UP, target = 12, reps = 11,
        repMs = listOf(1000, 1000, 1050, 1000, 1100, 1100, 1200, 1300, 1400, 1500, 1700),
        depth = listOf(80.0, 82.0, 81.0, 83.0, 85.0, 86.0, 88.0, 90.0, 95.0, 97.0, 99.0), deeperIsLower = true,
        notes = mapOf("Legs out of view" to 45, "Phone too close" to 10), frames = 200, pauses = emptyList(), restSec = 60, endedAtMs = 1L,
    )

    @Test
    fun factsComeFromTheTrace() {
        val f = SetFacts.facts(trace)
        assertTrue(f.sure.any { it.startsWith("Saw 11 reps") })
        assertTrue(f.sure.any { it.contains("Last 3 reps were shallower") })
        assertTrue(f.sure.any { it.contains("slower") })
        assertTrue(f.uncertain.any { it.contains("Legs out of view") })
        assertTrue(f.uncertain.none { it.contains("Phone too close") }) // too rare to mention
    }

    private fun json(next: Int = 11, rest: Int = 75, facts: String = "\"Saw 11 reps of 12.\"", range: String = "keep", pos: String = "\"Step back so your legs fit.\"") =
        """{"facts":[$facts],"uncertain":["Legs may have been out of view."],"position":$pos,"range":"$range","nextReps":$next,"restSec":$rest}"""

    @Test
    fun aGoodAnswerIsAccepted() {
        val r = SetAnalysisReader.read(json(), trace)
        assertNull(r.error)
        val a = r.analysis!!
        assertEquals(11, a.nextReps); assertEquals(75, a.restSec); assertEquals(RangeTip.KEEP, a.range)
        assertEquals("Step back so your legs fit.", a.position)
    }

    @Test
    fun outOfRangeNumbersAreAFailureNotFixed() {
        assertNotNull(SetAnalysisReader.read(json(next = 40), trace).error)
        assertNotNull(SetAnalysisReader.read(json(next = 0), trace).error)
        assertNotNull(SetAnalysisReader.read(json(rest = 400), trace).error)
        assertNotNull(SetAnalysisReader.read(json(rest = 10), trace).error)
    }

    @Test
    fun parseFailuresAreFailures() {
        assertNotNull(SetAnalysisReader.read(null, trace).error)
        assertNotNull(SetAnalysisReader.read("Sure! " + json(), trace).error)
        assertNotNull(SetAnalysisReader.read("""{"facts":[]}""", trace).error)
        assertNotNull(SetAnalysisReader.read(json(range = "sideways"), trace).error)
        // A fact with a number the set doesn't have is invented.
        assertNotNull(SetAnalysisReader.read(json(facts = "\"Saw 25 reps.\""), trace).error)
    }

    @Test
    fun restIsRoundedToFiveAndNullPositionIsFine() {
        val a = SetAnalysisReader.read(json(rest = 72, pos = "null"), trace).analysis!!
        assertEquals(70, a.restSec)
        assertNull(a.position)
    }

    @Test
    fun holdsUseSecondsBands() {
        val hold = trace.copy(type = ExerciseType.PLANK, target = 40, reps = 38, repMs = emptyList(), depth = emptyList(), deeperIsLower = null)
        assertNull(SetAnalysisReader.read(json(next = 45, facts = "\"Held 38 seconds.\""), hold).error)
        assertNotNull(SetAnalysisReader.read(json(next = 90, facts = "\"Held 38 seconds.\""), hold).error)
    }
}

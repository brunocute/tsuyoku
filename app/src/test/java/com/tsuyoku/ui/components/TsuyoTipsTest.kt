package com.tsuyoku.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TsuyoTipsTest {
    private val ml: (Int) -> String = { "$it ml" }
    private fun s(reps: Int = 10, goal: Int = 50, water: Int = 500, wGoal: Int = 2000, streak: Int = 3, rest: Boolean = false, hour: Int = 14) =
        TsuyoStatus(water, wGoal, reps, goal, "Push-ups", streak, rest, hour)

    @Test fun usefulLinesInTurn() {
        val l = TsuyoTips.lines(s(), ml)
        assertEquals("Push-ups: 10 of 50 today. 40 to go, in any sets you like.", l[0])
        assertEquals("Water: 500 ml of 2000 ml.", l[1])
        // 14:00 to 22:00 is 8 hours for 1500 ml.
        assertEquals("About 188 ml an hour gets you there by 10 PM.", l[2])
        assertTrue(l.contains("Day 3 of your streak."))
        assertEquals(l[0], TsuyoTips.tip(s(), l.size, ml).text)
        assertEquals(TsuyoTipAction.ADD_WATER, TsuyoTips.tips(s(), ml)[1].action)
    }

    @Test fun manyUsefulLinesEvenOnAQuietDay() {
        val quiet = TsuyoStatus(0, 2000, 0, 0, "Push-ups", 0, false, 14, formTip = TsuyoTips.form(com.tsuyoku.data.ExerciseType.PUSH_UP))
        val l = TsuyoTips.lines(quiet, ml)
        assertTrue("got ${l.size}: $l", l.size >= 6)
        assertEquals("No push-ups planned today. Any you do still count.", l[0])
        val busy = quiet.copy(nextBlock = "Run" to "6:00 PM", bestSet = 30, weekSets = 4, weekReps = 80)
        val b = TsuyoTips.lines(busy, ml)
        assertTrue(b.contains("Next today: Run at 6:00 PM."))
        assertTrue(b.contains("This week: 4 sets, 80 reps of push-ups."))
        assertTrue(b.contains("Your best push-ups set: 30 reps."))
    }

    @Test fun neverGuilty() {
        val all = listOf(s(rest = true), s(reps = 60), s(reps = 0, goal = 0), s(water = 3000), s(streak = 0), s(hour = 23), s(hour = 7))
            .flatMap { TsuyoTips.lines(it, ml) }
        all.forEach { line -> listOf("missed", "lazy", "should have", "failed", "behind").forEach { assertFalse(line, line.lowercase().contains(it)) } }
        assertTrue(TsuyoTips.lines(s(rest = true), ml).first().startsWith("Rest day"))
        assertTrue(TsuyoTips.lines(s(water = 3000), ml).contains("Water goal met today."))
    }
}

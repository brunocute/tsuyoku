package com.tsuyoku.coach

import com.tsuyoku.data.ExerciseType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Camera check of 5+ exercises, AI-made sessions checked by rules, run spacing, streak milestones. */
class AssessmentPlanTest {
    @Test
    fun atLeastFiveCameraTestsAndMoreWithTimeAndABar() {
        val short = Assessment.tests(setOf(Equipment.FLOOR), sessionMin = 10)
        assertEquals(5, short.size)
        assertTrue(short.all { it.camera })
        val bar = Assessment.tests(setOf(Equipment.FLOOR, Equipment.BAR), sessionMin = 30)
        assertTrue(bar.size in 6..7)
        assertTrue(ExerciseType.PULL_UP in bar && ExerciseType.DEAD_HANG in bar)
        assertTrue(ExerciseType.PULL_UP !in Assessment.tests(setOf(Equipment.FLOOR), 30))
    }

    @Test
    fun resultsSetTheStartAndWhatYouCantDoYet() {
        val m = mapOf(ExerciseType.PUSH_UP to 12, ExerciseType.SQUAT to 30, ExerciseType.PLANK to 50, ExerciseType.PULL_UP to 0, ExerciseType.DEAD_HANG to 25)
        val s = Assessment.startLevel(m)
        assertEquals(PushCheck(PushVariant.FULL, 12), s.pushUp)
        assertEquals(30, s.squats); assertEquals(50, s.plankSec); assertEquals(0, s.pullUps); assertEquals(25, s.deadHangSec)
        assertEquals(listOf(ExerciseType.PULL_UP), Assessment.cantYet(m))
        assertEquals(60, Assessment.testTarget(ExerciseType.PLANK, teen = false))
        assertTrue(Assessment.testTarget(ExerciseType.PUSH_UP, teen = true) <= 50)
    }

    private val measured = mapOf(ExerciseType.PUSH_UP to 10, ExerciseType.SQUAT to 25, ExerciseType.PLANK to 40, ExerciseType.SIT_UP to 15, ExerciseType.WALL_SIT to 30, ExerciseType.PULL_UP to 0)
    private val req = AiPlan.Request(days = listOf("MON", "WED"), measured = measured, best = emptyMap(), lastPlanned = emptyMap(), sessionMin = 20, teen = true, goal = "20 push-ups")

    private fun json(amount: Int = 8, ex: String = "push_up", sets: Int = 3, days: String = "\"MON\"", rest: Int = 60) =
        """{"days":[{"day":$days,"moves":[{"exercise":"$ex","sets":$sets,"amount":$amount,"restSec":$rest},{"exercise":"squat","sets":2,"amount":15,"restSec":60}]},{"day":"WED","moves":[{"exercise":"plank","sets":2,"amount":30,"restSec":45},{"exercise":"sit_up","sets":2,"amount":10,"restSec":45}]}]}"""

    @Test
    fun capsComeFromTheCameraAndGrowSlowly() {
        assertEquals(8, PlanCaps.cap(ExerciseType.PUSH_UP, measured = 10, best = null, lastPlanned = null, teen = false))
        assertEquals(10, PlanCaps.cap(ExerciseType.PUSH_UP, measured = 10, best = 20, lastPlanned = 8, teen = false)) // +2 a week at most
        assertEquals(32, PlanCaps.cap(ExerciseType.PLANK, measured = 40, best = null, lastPlanned = null, teen = false))
        assertEquals(0, PlanCaps.cap(ExerciseType.PULL_UP, measured = 0, best = null, lastPlanned = null, teen = false))
    }

    @Test
    fun aGoodAiWeekPasses() {
        val r = AiPlan.read(json(), req)
        assertNull(r.error)
        val mon = r.sessions!!["MON"]!!
        assertEquals(2, mon.moves.size)
        assertEquals(ExerciseType.PUSH_UP, mon.moves[0].exercise)
        assertEquals("Camera counted", mon.moves[0].tracking)
        assertTrue(mon.minutes <= 20)
    }

    @Test
    fun badAiWeeksAreFailuresNeverFixed() {
        assertNotNull(AiPlan.read(json(amount = 30), req).error) // above what the camera saw
        assertNotNull(AiPlan.read(json(ex = "pull_up", amount = 1), req).error) // can't do yet
        assertNotNull(AiPlan.read(json(ex = "burpee"), req).error) // not measurable in the app
        assertNotNull(AiPlan.read(json(sets = 9), req).error)
        assertNotNull(AiPlan.read(json(days = "\"TUE\""), req).error) // not a planned day
        assertNotNull(AiPlan.read(json(rest = 5), req).error)
        assertNotNull(AiPlan.read("Here you go: " + json(), req).error)
        assertNotNull(AiPlan.read(null, req).error)
        // Too long for 10 minutes.
        assertNotNull(AiPlan.read(json(), req.copy(sessionMin = 10)).error)
    }

    @Test
    fun runsAreNeverOnBackToBackDaysUnlessTheUserAsks() {
        val free = (0..6).toList()
        val safe = RunSpacing.days(free, strength = listOf(0, 2, 4), wanted = 7, daily = false)
        assertTrue(safe.size <= RunSpacing.MAX_SAFE)
        assertTrue(safe.zipWithNext().all { (a, b) -> b - a >= 2 })
        assertFalse(safe.contains(0) && safe.contains(6)) // the week wraps
        val daily = RunSpacing.days(free, strength = emptyList(), wanted = 7, daily = true)
        assertEquals(7, daily.size)
    }

    @Test
    fun streakMilestonesCelebrateOnce() {
        assertTrue(StreakMilestones.isMilestone(3)); assertTrue(StreakMilestones.isMilestone(7)); assertTrue(StreakMilestones.isMilestone(100))
        assertFalse(StreakMilestones.isMilestone(4)); assertFalse(StreakMilestones.isMilestone(0))
        assertTrue(StreakMilestones.celebrate(streak = 7, lastCelebrated = 3))
        assertFalse(StreakMilestones.celebrate(streak = 7, lastCelebrated = 7))
        assertFalse(StreakMilestones.celebrate(streak = 8, lastCelebrated = 7))
    }
}

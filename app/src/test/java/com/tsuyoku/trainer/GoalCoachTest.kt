package com.tsuyoku.trainer

import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.ExerciseGoal
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.GoalLog
import com.tsuyoku.data.GoalResult
import com.tsuyoku.data.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GoalCoachTest {
    private val pu = ExerciseType.PUSH_UP
    private val plank = ExerciseType.PLANK
    private fun r(targets: List<Int>, done: List<Int>, plus: Boolean = false, type: ExerciseType = pu, at: Long = 1L) =
        GoalResult(type, 0L, at, targets, done, plus)

    @Test
    fun finishingEverySetRaisesAtMostAboutTenPercent() {
        val s = GoalCoach.plan(pu, null, r(listOf(10, 10, 10), listOf(10, 10, 10)), emptyList(), Feel.NORMAL, false)
        assertEquals(11, s.perSet)
        assertEquals(Change.UP, s.change)
        assertTrue(s.why.contains("10 to 11"))
        // 40 reps: 10% is 4.
        assertEquals(44, GoalCoach.plan(pu, null, r(listOf(40, 40, 40), listOf(40, 40, 40)), emptyList(), Feel.NORMAL, false).perSet)
        // Holds step by five seconds at least.
        assertEquals(35, GoalCoach.plan(plank, null, r(listOf(30, 30, 30), listOf(30, 30, 30), type = plank), emptyList(), Feel.NORMAL, false).perSet)
        for (t in 1..300) assertTrue(GoalCoach.raise(pu, t) <= t + maxOf(1, t / 10))
    }

    @Test
    fun plusTwoRaisesTheNextTarget() {
        val s = GoalCoach.plan(pu, null, r(listOf(10, 12, 12), listOf(10, 12, 12), plus = true), emptyList(), Feel.NORMAL, false)
        assertEquals(11, s.perSet)
        assertTrue(s.why.startsWith("You asked for more"))
    }

    @Test
    fun stoppingEarlyLowersToWhatYouManaged() {
        val res = r(listOf(10, 10, 7), listOf(10, 7, 6))
        assertTrue(res.stoppedEarly)
        assertFalse(res.allHit)
        val s = GoalCoach.plan(pu, null, res, emptyList(), Feel.NORMAL, false)
        assertEquals(6, s.perSet)
        assertEquals(Change.DOWN_AFTER_HARD_SET, s.change)
        assertTrue(s.why.contains("6"))
        // Stopping at zero still plans at least one rep.
        assertEquals(1, GoalCoach.plan(pu, null, r(listOf(10), listOf(0)), emptyList(), Feel.NORMAL, false).perSet)
    }

    @Test
    fun teenCapsStillApply() {
        val s = GoalCoach.plan(pu, null, r(listOf(15, 15, 15), listOf(15, 15, 15)), emptyList(), Feel.NORMAL, true)
        assertEquals(Coach.TEEN_MAX_REPS, s.perSet)
        assertEquals(Change.CAPPED, s.change)
        val h = GoalCoach.plan(plank, null, r(listOf(45, 45), listOf(45, 45), type = plank), emptyList(), Feel.NORMAL, true)
        assertEquals(Coach.TEEN_MAX_SECONDS, h.perSet)
        // A big "can do now" from the edit sheet can't plan past the cap either.
        assertEquals(15, GoalCoach.plan(pu, ExerciseGoal(pu, 40, 60), null, emptyList(), Feel.NORMAL, true).perSet)
        assertTrue(GoalCoach.initialGoal(pu, 14, true) <= Coach.TEEN_MAX_REPS * Coach.SETS)
    }

    @Test
    fun neverPlansPastTheGoal() {
        val s = GoalCoach.plan(pu, ExerciseGoal(pu, 19, 20), r(listOf(19, 19, 19), listOf(19, 19, 19)), emptyList(), Feel.NORMAL, false)
        assertEquals(20, s.perSet)
        assertTrue(s.reached)
    }

    @Test
    fun withoutResultsItUsesTheTrainerThenABitUnderCanDo() {
        // Last sets from history: the trainer's rule.
        assertEquals(Coach.item(pu, listOf(10, 10, 10), Feel.NORMAL, false).perSet,
            GoalCoach.plan(pu, ExerciseGoal(pu, 20, 40), null, listOf(10, 10, 10), Feel.NORMAL, false).perSet)
        // Nothing yet: 75% of what you can do now, with the reason.
        val s = GoalCoach.plan(pu, ExerciseGoal(pu, 8, 20), null, emptyList(), Feel.NORMAL, false)
        assertEquals(6, s.perSet)
        assertEquals("A bit under your 8, so every rep stays clean.", s.why)
        assertEquals(8, GoalCoach.plan(pu, null, null, emptyList(), Feel.NORMAL, false).perSet)
        // Tired: easier.
        assertEquals(Change.EASIER_TIRED, GoalCoach.plan(pu, ExerciseGoal(pu, 20, 40), null, emptyList(), Feel.TIRED, false).change)
    }

    @Test
    fun canDoLearnsOnlyFromFullSets() {
        val g = ExerciseGoal(pu, 8, 20)
        assertEquals(11, GoalCoach.learnCanDo(g, r(listOf(10, 11, 11), listOf(10, 11, 11)), "4 Dec")!!.canDo)
        // A set stopped early (even if it's a high count) never raises it.
        assertNull(GoalCoach.learnCanDo(g, r(listOf(15, 15), listOf(5, 12)), "4 Dec"))
        assertNull(GoalCoach.learnCanDo(g, r(listOf(6, 6), listOf(6, 6)), "4 Dec"))
        assertNull(GoalCoach.learnCanDo(null, r(listOf(10), listOf(10)), "4 Dec"))
        assertEquals("From your full sets on 4 Dec.", GoalCoach.learnCanDo(g, r(listOf(9), listOf(9)), "4 Dec")!!.canDoWhy)
    }

    @Test
    fun oneSharedPlanForTrainerAndGoals() {
        val today = LocalDate.of(2026, 12, 4)
        val adult = Profile(ageYears = 30, ageSetOnEpochDay = today.toEpochDay())
        val s = AppSettings(favourites = listOf(ExerciseType.SQUAT, pu))
        val log = GoalLog(goals = listOf(ExerciseGoal(pu, 8, 20)), results = listOf(r(listOf(10, 10, 10), listOf(10, 10, 10)).copy(epochDay = today.minusDays(2).toEpochDay())))
        val day = Coach.day(s, adult, emptyList(), today, Feel.NORMAL, log)
        // The goal's exercise comes first and follows the goal plan.
        assertEquals(pu, day.items.first().type)
        assertEquals(GoalCoach.plan(pu, log.goals[0], log.results[0], emptyList(), Feel.NORMAL, false).perSet, day.items.first().perSet)
        // Without goals, the trainer is unchanged.
        assertEquals(Coach.day(s, adult, emptyList(), today, Feel.NORMAL).items, Coach.day(s, adult, emptyList(), today, Feel.NORMAL, GoalLog()).items)
    }

    @Test
    fun latestIsByTime() {
        val log = GoalLog(results = listOf(r(listOf(5), listOf(5), at = 9), r(listOf(9), listOf(2), at = 3)))
        assertEquals(9L, log.latest(pu)!!.atMs)
    }
}

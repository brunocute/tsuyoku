package com.tsuyoku.notify

import com.tsuyoku.data.ReminderSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ReminderPlannerTest {
    private val allOn = ReminderSettings(water = true, workouts = true, stepGoal = true, streak = true, weekly = true)
    private fun state(
        s: ReminderSettings = allOn, water: Int = 0, goal: Int = 2000, blocks: List<BlockDue> = emptyList(),
        steps: Int? = 0, streak: Int = 0, logged: Boolean = false, week: WeekSummary? = null, rest: Boolean = false,
    ) = ReminderState(s, water, goal, blocks, steps, 10_000, streak, logged, week, rest)

    // Thursday 3 Dec 2026.
    private fun at(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 3, h, m)

    @Test
    fun quietHoursSilenceEverythingIncludingAcrossMidnight() {
        val s = allOn
        assertTrue(ReminderPlanner.quiet(23 * 60, s))
        assertTrue(ReminderPlanner.quiet(3 * 60, s))
        assertTrue(ReminderPlanner.quiet(7 * 60 + 29, s))
        assertTrue(!ReminderPlanner.quiet(7 * 60 + 30, s))
        assertTrue(ReminderPlanner.plan(at(23), state(steps = 20_000, streak = 5), emptySet()).isEmpty())
    }

    @Test
    fun waterOnlyWhenBehindAtMostEveryTwoHoursAndNeverOnceMet() {
        // 09:00-21:00, goal 2000: by 15:00 the pace is 1000 ml.
        assertEquals(ReminderKind.WATER, ReminderPlanner.plan(at(15), state(water = 500), emptySet()).single { it.kind == ReminderKind.WATER }.kind)
        assertTrue(ReminderPlanner.plan(at(15), state(water = 900), emptySet()).none { it.kind == ReminderKind.WATER }) // within a glass of pace
        assertTrue(ReminderPlanner.plan(at(15), state(water = 2000), emptySet()).none { it.kind == ReminderKind.WATER }) // goal met
        assertTrue(ReminderPlanner.plan(at(8), state(water = 0), emptySet()).none { it.kind == ReminderKind.WATER })     // before its hours
        val first = ReminderPlanner.plan(at(15), state(water = 500), emptySet()).first { it.kind == ReminderKind.WATER }
        // 15:30 is in the same 2-hour block: not again. 17:00 starts the next block: again if still behind.
        assertTrue(ReminderPlanner.plan(at(15, 30), state(water = 500), setOf(first.key)).none { it.kind == ReminderKind.WATER })
        assertTrue(ReminderPlanner.plan(at(17), state(water = 500), setOf(first.key)).any { it.kind == ReminderKind.WATER })
    }

    @Test
    fun workoutAtItsBlockOnlyIfNotDone() {
        val push = BlockDue("b1", 18 * 60, "Push-ups + Pull-ups", 20, "pushups", done = false)
        val run = BlockDue("b2", 7 * 60 + 45, "Run", 25, "running", done = false)
        val blocks = listOf(push, run)
        val due = ReminderPlanner.plan(at(18, 5), state(blocks = blocks), emptySet()).single { it.kind == ReminderKind.WORKOUT }
        assertEquals("Push-ups + Pull-ups", due.title)
        assertEquals("pushups", due.route)
        assertTrue(ReminderPlanner.plan(at(18, 16), state(blocks = blocks), emptySet()).none { it.kind == ReminderKind.WORKOUT }) // window passed
        assertTrue(ReminderPlanner.plan(at(18, 5), state(blocks = listOf(push.copy(done = true), run)), emptySet()).none { it.kind == ReminderKind.WORKOUT })
        assertTrue(ReminderPlanner.plan(at(18, 10), state(blocks = blocks), setOf(due.key)).none { it.kind == ReminderKind.WORKOUT }) // never twice
        assertTrue(ReminderPlanner.plan(at(17, 59), state(blocks = blocks), emptySet()).none { it.kind == ReminderKind.WORKOUT })
    }

    @Test
    fun restDayHasNoStreakNudge() {
        assertTrue(ReminderPlanner.plan(at(20, 30), state(streak = 4), emptySet()).any { it.kind == ReminderKind.STREAK })
        assertTrue(ReminderPlanner.plan(at(20, 30), state(streak = 4, rest = true), emptySet()).none { it.kind == ReminderKind.STREAK })
    }

    @Test
    fun stepGoalOnceWhenReached() {
        val r = ReminderPlanner.plan(at(16), state(steps = 10_400), emptySet()).single { it.kind == ReminderKind.STEP_GOAL }
        assertTrue(r.text.startsWith("10,400 steps"))
        assertTrue(ReminderPlanner.plan(at(17), state(steps = 12_000), setOf(r.key)).none { it.kind == ReminderKind.STEP_GOAL })
        assertTrue(ReminderPlanner.plan(at(16), state(steps = 9_999), emptySet()).none { it.kind == ReminderKind.STEP_GOAL })
        assertTrue(ReminderPlanner.plan(at(16), state(steps = null), emptySet()).none { it.kind == ReminderKind.STEP_GOAL })
    }

    @Test
    fun streakOnlyInTheEveningWithAStreakAndNothingLogged() {
        assertTrue(ReminderPlanner.plan(at(20, 15), state(streak = 4), emptySet()).any { it.kind == ReminderKind.STREAK })
        assertTrue(ReminderPlanner.plan(at(19, 30), state(streak = 4), emptySet()).none { it.kind == ReminderKind.STREAK }) // too early
        assertTrue(ReminderPlanner.plan(at(20, 15), state(streak = 4, logged = true), emptySet()).none { it.kind == ReminderKind.STREAK })
        assertTrue(ReminderPlanner.plan(at(20, 15), state(streak = 0), emptySet()).none { it.kind == ReminderKind.STREAK })
    }

    @Test
    fun weeklySummaryOnItsDayOnce() {
        val week = WeekSummary(workoutSets = 12, reps = 340, runKm = 8.25, waterGoalDays = 5, steps = 61_000)
        val sunday = LocalDateTime.of(2026, 12, 6, 19, 10)
        val r = ReminderPlanner.plan(sunday, state(week = week), emptySet()).single { it.kind == ReminderKind.WEEKLY }
        assertEquals("12 sets, 340 reps, 8.3 km walked and run, water goal met on 5 of 7 days, 61,000 steps.", r.text)
        assertTrue(ReminderPlanner.plan(sunday.plusHours(1), state(week = week), setOf(r.key)).none { it.kind == ReminderKind.WEEKLY })
        assertTrue(ReminderPlanner.plan(at(19, 10), state(week = week), emptySet()).none { it.kind == ReminderKind.WEEKLY }) // Thursday
    }

    @Test
    fun offMeansNothing() {
        val r = ReminderPlanner.plan(at(15), state(s = ReminderSettings(), water = 0, steps = 20_000, streak = 3, blocks = listOf(BlockDue("w", 15 * 60, "Walk", 45, "walk", false))), emptySet())
        assertTrue(r.isEmpty())
    }
}

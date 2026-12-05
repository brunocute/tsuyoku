package com.tsuyoku.trainer

import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.ExerciseGoal
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.GoalLog
import com.tsuyoku.data.GoalResult
import com.tsuyoku.data.Profile
import com.tsuyoku.data.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** MOCK people, tests only: nothing here is saved anywhere. Each one runs Coach.day over weeks. */
class MockPeopleTest {
    private val start = LocalDate.of(2026, 1, 5)
    private val fav = AppSettings(favourites = listOf(ExerciseType.PUSH_UP, ExerciseType.SQUAT, ExerciseType.PLANK))
    private fun person(age: Int) = Profile(ageYears = age, ageSetOnEpochDay = start.toEpochDay())
    private fun at(day: LocalDate, min: Int) = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + min * 60_000L

    /** Runs [days] days: on training days the person does [does] of each planned set. */
    private fun simulate(p: Profile, days: Int, feel: (Int) -> Feel = { Feel.NORMAL }, trains: (Int) -> Boolean = { it % 2 == 0 },
                         does: (Int, Int) -> Int = { planned, _ -> planned }, history: MutableList<WorkoutSession> = mutableListOf(),
                         from: LocalDate = start): List<Pair<Int, CoachDay>> {
        val out = mutableListOf<Pair<Int, CoachDay>>()
        for (d in 0 until days) {
            val day = from.plusDays(d.toLong())
            if (!trains(d)) continue
            val plan = Coach.day(fav, p, history, day, feel(d))
            out += d to plan
            plan.items.forEach { i ->
                repeat(i.sets) { s -> history += WorkoutSession(type = i.type, startedAtMs = at(day, 600 + s * 3 + i.type.ordinal * 20), endedAtMs = at(day, 601 + s * 3 + i.type.ordinal * 20), reps = does(i.perSet, s)) }
            }
        }
        return out
    }

    private fun safe(plans: List<Pair<Int, CoachDay>>, teen: Boolean) = plans.forEach { (_, p) ->
        p.items.forEach { i ->
            assertTrue("never zero or less: $i", i.perSet >= 1)
            assertEquals(Coach.SETS, i.sets)
            if (teen) assertTrue("teen cap: $i", i.perSet <= if (i.type.measure == com.tsuyoku.data.Measure.SECONDS) Coach.TEEN_MAX_SECONDS else Coach.TEEN_MAX_REPS)
            i.last?.let { l -> if (i.change == Change.UP) assertTrue("max 10%/one step: $i", i.perSet <= l + maxOf(if (i.type.measure == com.tsuyoku.data.Measure.SECONDS) 5 else 1, Math.round(l * 0.1).toInt())) }
        }
    }

    @Test fun beginnerClimbsSlowly() {
        val plans = simulate(person(30), 60)
        safe(plans, false)
        val push = plans.map { it.second.items.first { i -> i.type == ExerciseType.PUSH_UP }.perSet }
        assertEquals(8, push.first())
        assertTrue("never drops while every set is hit", push.zipWithNext().all { (a, b) -> b >= a })
        assertTrue("about a rep a session over 30 sessions: ${push.last()}", push.last() in 30..40)
    }

    @Test fun strongPersonNeverJumpsMoreThanTenPercent() {
        val hist = mutableListOf<WorkoutSession>()
        repeat(3) { s -> hist += WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = at(start.minusDays(1), 600 + s), endedAtMs = at(start.minusDays(1), 601 + s), reps = 50) }
        val plans = simulate(person(28), 20, feel = { Feel.STRONG }, history = hist)
        safe(plans, false)
        // Strong adds one extra step (50 -> 52), under the 10% ceiling of 55.
        assertEquals(52, plans.first().second.items.first { it.type == ExerciseType.PUSH_UP }.perSet)
    }

    @Test fun tiredPersonGetsEasierAndNeverUp() {
        val plans = simulate(person(40), 30, feel = { Feel.TIRED }, does = { p, s -> if (s == 2) (p * 0.6).toInt() else p })
        safe(plans, false)
        plans.drop(1).forEach { (_, p) -> p.items.forEach { assertFalse("no step up when tired: $it", it.change == Change.UP) } }
    }

    @Test fun strugglingPersonBacksOffAfterHardSets() {
        val plans = simulate(person(35), 20, does = { p, s -> if (s == 2) maxOf(0, p / 2) else p })
        safe(plans, false)
        val push = plans.map { it.second.items.first { i -> i.type == ExerciseType.PUSH_UP } }
        // A last set at half (or zero) is a hard set every time, so it only ever steps down.
        assertTrue(push.drop(1).all { it.change == Change.DOWN_AFTER_HARD_SET })
        assertTrue(push.zipWithNext().all { (a, b) -> b.perSet <= a.perSet })
        assertEquals(1, push.last().perSet)
    }

    @Test fun teenIsCappedAndRestsAfterTwoDays() {
        val p = person(15)
        val plans = simulate(p, 120, trains = { true })
        safe(plans, true)
        val days = plans.map { it.first to it.second.restDay }
        // Never three training days in a row.
        val trained = plans.filter { !it.second.restDay }.map { it.first }.toSet()
        (0 until 118).forEach { d -> assertFalse("three in a row at $d", d in trained && d + 1 in trained && d + 2 in trained) }
        assertTrue(days.any { it.second })
        assertEquals(6, plans.first().second.items.first { it.type == ExerciseType.PUSH_UP }.perSet)
        assertTrue(plans.last { !it.second.restDay }.second.items.any { it.change == Change.CAPPED })
    }

    @Test fun teenWithOldBigNumbersIsStillCapped() {
        val hist = (0..2).map { s -> WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = at(start.minusDays(3), 600 + s), endedAtMs = at(start.minusDays(3), 601 + s), reps = 40) }
        val i = Coach.day(fav, person(16), hist, start, Feel.STRONG).items.first { it.type == ExerciseType.PUSH_UP }
        assertEquals(Coach.TEEN_MAX_REPS, i.perSet)
    }

    @Test fun returningAfterABreakEasesIn() {
        val hist = mutableListOf<WorkoutSession>()
        val before = simulate(person(30), 40, history = hist)
        val last = before.last().second.items.first { it.type == ExerciseType.PUSH_UP }.perSet
        // 3 months off, then back.
        val back = start.plusDays(40 + 90)
        val i = Coach.day(fav, person(30), hist, back, Feel.NORMAL).items.first { it.type == ExerciseType.PUSH_UP }
        assertEquals(Change.BACK_AFTER_BREAK, i.change)
        assertEquals(Math.round(last * 0.6).toInt(), i.perSet)
        assertTrue(RuleWriter.intro(Coach.day(fav, person(30), hist, back, Feel.NORMAL), Feel.NORMAL).startsWith("Welcome back"))
        // After coming back, it climbs again normally.
        val after = simulate(person(30), 10, history = hist, from = back)
        assertTrue(after.drop(1).all { (_, p) -> p.items.none { it.change == Change.BACK_AFTER_BREAK } })
    }

    @Test fun missedWeeksAreGentlerThanMissedMonths() {
        val hist = (0..2).map { s -> WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = at(start, 600 + s), endedAtMs = at(start, 601 + s), reps = 20) }
        fun plan(days: Long) = Coach.day(fav, person(30), hist, start.plusDays(days), Feel.NORMAL).items.first { it.type == ExerciseType.PUSH_UP }.perSet
        assertEquals(21, plan(5))   // under two weeks: normal
        assertEquals(16, plan(14))  // two weeks: 80%
        assertEquals(12, plan(35))  // five weeks: 60%
        // Tired after a break doesn't stack down twice: the lower of the two.
        assertEquals(12, Coach.day(fav, person(30), hist, start.plusDays(35), Feel.TIRED).items.first { it.type == ExerciseType.PUSH_UP }.perSet)
    }

    @Test fun goalWorkoutsAlsoEaseInAfterABreak() {
        val goals = GoalLog(listOf(ExerciseGoal(ExerciseType.PUSH_UP, canDo = 20, goal = 50)),
            listOf(GoalResult(ExerciseType.PUSH_UP, start.toEpochDay(), at(start, 600), listOf(20, 20, 20), listOf(20, 20, 20))))
        val soon = Coach.day(fav, person(30), emptyList(), start.plusDays(2), Feel.NORMAL, goals).items.first()
        val late = Coach.day(fav, person(30), emptyList(), start.plusDays(30), Feel.NORMAL, goals).items.first()
        assertEquals(Change.UP, soon.change)
        assertEquals(Change.BACK_AFTER_BREAK, late.change)
        assertEquals(12, late.perSet)
        val step = GoalCoach.afterBreak(GoalCoach.plan(ExerciseType.PUSH_UP, goals.goals[0], goals.results[0], emptyList(), Feel.NORMAL, false), 30)
        assertEquals(12, step.perSet)
    }

    @Test fun firstTimerAfterNothingIsNotABreak() {
        val i = Coach.day(fav, person(30), emptyList(), start, Feel.NORMAL).items.first()
        assertEquals(Change.FIRST, i.change)
    }
}

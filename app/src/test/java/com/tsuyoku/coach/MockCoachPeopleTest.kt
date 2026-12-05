package com.tsuyoku.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * The mock people of TRAINER.md section 10. Every plan is run through [assertSafe]: no session
 * inside a busy block (or its 30 min buffer) or within 1 h of sleep, a full rest day, no strength
 * on back-to-back days, equipment respected and every number inside the limits.
 */
class MockCoachPeopleTest {
    private val monday = LocalDate.of(2026, 12, 7)
    private val today = monday
    private val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    private val school = BusyBlock(weekdays, 8 * 60, 15 * 60, "School")

    private fun setup(
        goal: String,
        equipment: Set<Equipment> = setOf(Equipment.BAR),
        busy: List<BusyBlock> = listOf(school),
        sleep: Int = 22 * 60,
        minutes: Int = 20,
        preferred: TimeOfDay = TimeOfDay.EVENING,
        limits: Limits = Limits(),
    ) = CoachSetup(GoalReader.keywords(goal, today), equipment, busy, sleep, preferred, minutes, limits)

    private fun ready(r: WeekResult): WeekPlan = (r as? WeekResult.Ready)?.plan ?: error("expected a plan, got $r")

    /** The checks every plan must pass. */
    private fun assertSafe(plan: WeekPlan, s: CoachSetup, teen: Boolean = true) {
        assertEquals(7, plan.days.size)
        assertTrue("a full rest day", plan.days.count { it.session == null } >= 1)
        for (d in plan.days) {
            val sess = d.session ?: continue
            val start = d.startMin!!
            val end = start + sess.minutes
            for (b in s.busy.filter { d.date.dayOfWeek in it.days }) {
                assertTrue("${d.date} $start-$end clashes with ${b.label}", end + CoachRules.BUFFER_MIN <= b.startMin || start >= b.endMin + CoachRules.BUFFER_MIN)
            }
            assertTrue("${d.date} ends within 1 h of sleep", end <= CoachRules.sleepLine(s.sleepMin))
            assertTrue(start >= CoachRules.DAY_START_MIN)
            assertTrue(sess.minutes <= s.sessionMin)
            for (m in sess.moves) {
                m.step?.let { st -> assertTrue("${st.name} needs ${st.needs}", Ladders.allowed(st, s.equipment)) }
                assertTrue(m.sets in 1..CoachRules.MAX_SETS)
                assertTrue(m.restSec in 30..240)
                if (teen && m.unit == StepUnit.REPS) assertTrue("${m.name} ${m.amount}", m.amount in 1..CoachRules.TEEN_MAX_REPS)
                if (teen && m.unit == StepUnit.SECONDS) assertTrue("${m.name} ${m.amount}", m.amount in 5..CoachRules.TEEN_MAX_SECONDS)
                assertTrue(m.why.isNotBlank())
                assertTrue(m.tracking.isNotBlank())
                assertFalse("never a door or furniture as a bar", (m.name + m.note + m.why).lowercase().let { "door" in it })
            }
            if (sess.kind == SessionKind.STRENGTH) assertTrue(sess.moves.size in 2..5)
        }
        // Strength never on back-to-back days (the week wraps: Sunday then Monday).
        val strength = plan.days.map { it.session?.kind == SessionKind.STRENGTH }
        for (i in 0 until 7) assertFalse("strength on ${plan.days[i].date} and the next day", strength[i] && strength[(i + 1) % 7])
        assertTrue(plan.days.count { it.session?.kind == SessionKind.STRENGTH } <= 3)
    }

    // 1. Zero pull-ups, has a bar.
    @Test
    fun zeroPullUpsWithABarStartsAtDeadHangs() {
        val s = setup("I want to do my first pull-up by March")
        val st = CoachRules.begin(s, StartLevel(pullUps = 0, deadHangSec = 12), teen = true, today = today)
        assertEquals(0, st.ladder(LadderId.PULL_UP)!!.step)
        val plan = ready(CoachRules.week(st, monday, teen = true))
        assertSafe(plan, s)
        val moves = plan.days.mapNotNull { it.session }.flatMap { it.moves }
        assertTrue(moves.any { it.name == "Dead hang" && it.tracking == "Camera timed (beta)" })
        assertFalse(moves.any { it.step?.id == "pull_first" || it.step?.id == "pull_sets" })
        assertTrue(plan.days.count { it.session?.kind == SessionKind.STRENGTH } >= 2)
    }

    // 2. Zero pull-ups, no bar.
    @Test
    fun noBarLocksThePullUpLadderAndNeverAsksForOne() {
        val s = setup("first pull-up", equipment = setOf(Equipment.FLOOR))
        val st = CoachRules.begin(s, StartLevel(pullUps = 0), teen = true, today = today)
        val lock = Ladders.lockReason(LadderId.PULL_UP, s.equipment, st)
        assertNotNull(lock)
        assertTrue(lock!!.contains("bar"))
        assertFalse(lock.lowercase().contains("door"))
        val plan = ready(CoachRules.week(st, monday, teen = true))
        assertSafe(plan, s)
        val moves = plan.days.mapNotNull { it.session }.flatMap { it.moves }
        assertTrue(moves.none { it.step?.ladder == LadderId.PULL_UP })
        assertTrue("still something to train", moves.isNotEmpty())
    }

    // 3. Can't do a knee push-up.
    @Test
    fun cantDoAKneePushUpStartsAtTheWall() {
        val s = setup("20 push-ups", equipment = setOf(Equipment.FLOOR))
        val st = CoachRules.begin(s, StartLevel(pushUp = PushCheck(PushVariant.KNEE, 0)), teen = true, today = today)
        val push = st.ladder(LadderId.PUSH_UP)!!
        assertEquals("push_wall", Ladders.steps(LadderId.PUSH_UP)[push.step].id)
        assertTrue(push.sets <= 2) // new movement: 1 or 2 sets
        assertSafe(ready(CoachRules.week(st, monday, teen = true)), s)
        // "I can't do this" is a normal answer: same start as a skipped check.
        val skipped = CoachRules.begin(s, StartLevel(), teen = true, today = today)
        assertEquals(0, skipped.ladder(LadderId.PUSH_UP)!!.step)
    }

    // 4. Already does 10 pull-ups.
    @Test
    fun tenPullUpsStartsAtSetsAndKeepsMuscleUpsLocked() {
        val s = setup("muscle up", equipment = setOf(Equipment.BAR, Equipment.DIP_BARS))
        val st = CoachRules.begin(s, StartLevel(pullUps = 10), teen = true, today = today)
        val pull = st.ladder(LadderId.PULL_UP)!!
        assertEquals("pull_sets", Ladders.steps(LadderId.PULL_UP)[pull.step].id)
        assertTrue("no max test: below what you can do", pull.amount <= 8)
        // Muscle-ups wait for 8 pull-ups and 8 dips; dips are unknown.
        val lock = Ladders.lockReason(LadderId.MUSCLE_UP, s.equipment, st)
        assertNotNull(lock)
        assertTrue(lock!!.contains("8 dips"))
        val plan = ready(CoachRules.week(st, monday, teen = true))
        assertSafe(plan, s)
        assertTrue(plan.days.mapNotNull { it.session }.flatMap { it.moves }.none { it.step?.ladder == LadderId.MUSCLE_UP })
        // Unlocks once both are real.
        val strong = st.copy(bestPullUps = 8, bestDips = 8)
        assertNull(Ladders.lockReason(LadderId.MUSCLE_UP, s.equipment, strong))
    }

    // 5. School and tuition, one free evening.
    @Test
    fun schoolAndTuitionWithOneFreeEvening() {
        val tuition = BusyBlock(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY), 15 * 60 + 30, 21 * 60, "Tuition")
        val weekendClass = BusyBlock(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), 6 * 60, 12 * 60, "Classes")
        val s = setup("get stronger", busy = listOf(school, tuition, weekendClass))
        val st = CoachRules.begin(s, StartLevel(), teen = true, today = today)
        val plan = ready(CoachRules.week(st, monday, teen = true))
        assertSafe(plan, s)
        // Monday to Thursday have no free time; Friday evening and the weekend afternoons do.
        for (d in plan.days.take(4)) assertNull("${d.date} is full", d.session)
        val used = plan.days.filter { it.session != null }.map { it.date.dayOfWeek }
        assertTrue(DayOfWeek.FRIDAY in used)
        assertTrue(plan.days.count { it.session?.kind == SessionKind.STRENGTH } >= 2)
    }

    // 6. No free time: offer 10 minutes, don't force it.
    @Test
    fun noFreeTimeOffersTenMinutesWithoutForcingIt() {
        val allDay = BusyBlock(DayOfWeek.entries.toSet(), 6 * 60, 20 * 60 + 15, "Busy")
        val s = setup("get stronger", busy = listOf(allDay), minutes = 20)
        val st = CoachRules.begin(s, StartLevel(), teen = true, today = today)
        val r = CoachRules.week(st, monday, teen = true)
        assertTrue(r is WeekResult.NoTime)
        val offer = (r as WeekResult.NoTime).offer
        assertNotNull(offer)
        assertTrue(offer!!.days.mapNotNull { it.session }.all { it.minutes <= 10 })
        assertSafe(offer, s.copy(sessionMin = 10))
        assertEquals("the setup is not changed for you", 20, st.setup.sessionMin)
        // Truly no gap at all: nothing to offer, and it says so.
        val full = setup("get stronger", busy = listOf(BusyBlock(DayOfWeek.entries.toSet(), 6 * 60, 21 * 60, "Busy")))
        val r2 = CoachRules.week(CoachRules.begin(full, StartLevel(), true, today), monday, teen = true)
        assertNull((r2 as WeekResult.NoTime).offer)
    }

    // 7. Missed 3 weeks.
    @Test
    fun backAfterThreeWeeksRestartsOneStepDownAtLowVolume() {
        val s = setup("first pull-up")
        var st = CoachRules.begin(s, StartLevel(pullUps = 0, deadHangSec = 40), teen = true, today = today)
        st = st.withLadder(st.ladder(LadderId.PULL_UP)!!.copy(step = 2, sets = 3, amount = 6)).copy(lastSessionDay = today.toEpochDay())
        val back = CoachRules.afterBreak(st, today.plusDays(21))
        val pull = back.ladder(LadderId.PULL_UP)!!
        assertEquals(1, pull.step)
        assertTrue(pull.sets <= 2)
        // Under two weeks away: nothing changes.
        assertEquals(st, CoachRules.afterBreak(st, today.plusDays(10)))
    }

    @Test
    fun aMissedSessionMovesOnceAndNeverStacks() {
        val s = setup("get stronger", busy = emptyList())
        val st = CoachRules.begin(s, StartLevel(), teen = true, today = today)
        val plan = ready(CoachRules.week(st, monday, teen = true))
        val missed = plan.days.first { it.session?.kind == SessionKind.WALK }
        val moved = CoachRules.moveMissed(plan, missed.date, s)
        assertSafe(moved, s)
        assertNull(moved.days.first { it.date == missed.date }.session)
        assertEquals(plan.days.count { it.session != null }, moved.days.count { it.session != null })
        val newDay = moved.days.first { it.movedFrom == missed.date }
        assertTrue(newDay.date > missed.date)
        assertEquals(missed.session!!.moves, newDay.session!!.moves) // no extra volume
        // A moved session that's missed again is dropped, not moved twice.
        val again = CoachRules.moveMissed(moved, newDay.date, s)
        assertNull(again.days.first { it.date == newDay.date }.session)
        assertEquals(moved.days.count { it.session != null } - 1, again.days.count { it.session != null })
        // Strength with no safe day left this week is dropped, never squeezed next to other strength.
        for (d in plan.days.filter { it.session?.kind == SessionKind.STRENGTH }) {
            val m = CoachRules.moveMissed(plan, d.date, s)
            assertSafe(m, s)
            assertTrue(m.days.count { it.session != null } in plan.days.count { it.session != null } - 1..plan.days.count { it.session != null })
            m.days.firstOrNull { it.movedFrom == d.date }?.let { assertTrue(it.date > d.date) }
        }
    }

    // 8. Reports pain mid-plan.
    @Test
    fun painPausesThatExerciseForAWeekAndSaysWhoToTell() {
        val s = setup("first pull-up")
        val st = CoachRules.begin(s, StartLevel(pullUps = 0, deadHangSec = 15), teen = true, today = today)
        val hurt = CoachRules.reportPain(st, LadderId.PULL_UP, today)
        assertTrue(hurt.message.contains("parent or adult"))
        assertTrue(hurt.message.contains("doctor"))
        val after = hurt.state
        assertTrue(after.ladder(LadderId.PULL_UP)!!.pausedUntil!! >= today.plusDays(7).toEpochDay())
        val plan = ready(CoachRules.week(after, monday, teen = true))
        assertSafe(plan, s)
        assertTrue(plan.days.mapNotNull { it.session }.flatMap { it.moves }.none { it.step?.ladder == LadderId.PULL_UP })
        val later = ready(CoachRules.week(after, monday.plusDays(7), teen = true))
        assertTrue(later.days.mapNotNull { it.session }.flatMap { it.moves }.any { it.step?.ladder == LadderId.PULL_UP })
    }

    @Test
    fun aDoctorLimitMeansNoPlanUntilCleared() {
        val s = setup("get stronger", limits = Limits(doctor = true))
        val st = CoachRules.begin(s, StartLevel(), teen = true, today = today)
        val r = CoachRules.week(st, monday, teen = true)
        assertTrue(r is WeekResult.Blocked)
        assertTrue((r as WeekResult.Blocked).reason.contains("doctor"))
        val cleared = st.copy(setup = s.copy(limits = Limits(doctor = true, cleared = true)))
        assertTrue(CoachRules.week(cleared, monday, teen = true) is WeekResult.Ready)
        val sore = st.copy(setup = s.copy(limits = Limits(hurtsNow = true)))
        assertTrue(CoachRules.week(sore, monday, teen = true) is WeekResult.Blocked)
    }

    // 9. Exam week.
    @Test
    fun examWeekIsTenMinutesAndHoldsProgress() {
        val s = setup("20 push-ups", minutes = 30)
        val st = CoachRules.begin(s, StartLevel(pushUp = PushCheck(PushVariant.FULL, 6)), teen = true, today = today).copy(examWeek = true)
        val plan = ready(CoachRules.week(st, monday, teen = true))
        assertSafe(plan, s)
        assertTrue(plan.days.mapNotNull { it.session }.all { it.minutes <= 10 })
        val sess = plan.days.first { it.session?.kind == SessionKind.STRENGTH }.session!!
        val done = CoachRules.feedback(st, sess, Feel.TOO_EASY, sess.moves.map { m -> MoveResult(m.ladder, List(m.sets) { m.amount }) }, today)
        assertEquals(st.ladders, done.state.ladders) // held
    }

    // 10. Runner only.
    @Test
    fun runnerOnlyBuildsRunningTimeGently() {
        val s = setup("I want to run 5k", equipment = setOf(Equipment.FLOOR))
        var st = CoachRules.begin(s, StartLevel(), teen = true, today = today)
        var prev = 0
        var week = monday
        repeat(8) {
            val plan = ready(CoachRules.week(st, week, teen = true))
            assertSafe(plan, s)
            val runs = plan.days.mapNotNull { it.session }.filter { it.kind == SessionKind.RUN }
            assertTrue("week ${it + 1}: ${plan.days.map { d -> d.session?.title + " " + d.session?.moves?.map { m -> m.amountText } }}", runs.size in 2..3)
            val runMin = plan.runMinutes
            if (prev > 0) assertTrue("week ${it + 1}: $runMin after $prev", runMin <= CoachRules.runCap(prev))
            prev = runMin
            // Every run felt too easy and was finished: still only gentle growth.
            for ((i, d) in plan.days.withIndex()) {
                val sess = d.session ?: continue
                st = CoachRules.feedback(st, sess, Feel.TOO_EASY, sess.moves.map { m -> MoveResult(m.ladder, List(m.sets) { m.amount }) }, week.plusDays(i.toLong())).state
            }
            st = st.copy(lastWeekRunMinutes = runMin)
            week = week.plusDays(7)
        }
    }

    // One ladder step per week at most, and low-confidence counts never level up on their own.
    @Test
    fun atMostOneNewStepPerLadderPerWeek() {
        val s = setup("first pull-up", busy = emptyList())
        var st = CoachRules.begin(s, StartLevel(pullUps = 0, deadHangSec = 25), teen = true, today = today)
        val ups = mutableListOf<Long>()
        var last = st.ladder(LadderId.PULL_UP)!!.step
        for (day in 0L until 28L) {
            val date = today.plusDays(day)
            val l = st.ladder(LadderId.PULL_UP)!!
            val step = Ladders.steps(LadderId.PULL_UP)[l.step]
            val m = Move.of(step, step.passSets, Ladders.passAmount(step, true), 60, "x")
            st = CoachRules.feedback(st, Session("t", SessionKind.STRENGTH, 20, Warmup(5, "w"), listOf(m)), Feel.JUST_RIGHT,
                listOf(MoveResult(LadderId.PULL_UP, List(step.passSets) { Ladders.passAmount(step, true) })), date).state
            val now = st.ladder(LadderId.PULL_UP)!!.step
            if (now > last) ups += date.toEpochDay()
            last = now
        }
        assertTrue(ups.size >= 2)
        ups.zipWithNext().forEach { (a, b) -> assertTrue("steps $a and $b", b - a >= 7) }

        // Same, but every count was a low-confidence camera count: no step up.
        var low = CoachRules.begin(s, StartLevel(pullUps = 0, deadHangSec = 25), teen = true, today = today)
        for (day in 0L until 14L) {
            val step = Ladders.steps(LadderId.PULL_UP)[low.ladder(LadderId.PULL_UP)!!.step]
            val m = Move.of(step, step.passSets, step.passAmount, 60, "x")
            low = CoachRules.feedback(low, Session("t", SessionKind.STRENGTH, 20, Warmup(5, "w"), listOf(m)), Feel.JUST_RIGHT,
                listOf(MoveResult(LadderId.PULL_UP, List(step.passSets) { step.passAmount }, lowConfidence = true)), today.plusDays(day)).state
        }
        assertEquals(0, low.ladder(LadderId.PULL_UP)!!.step)
    }

    @Test
    fun belowTargetTwiceStepsDownKindly() {
        val s = setup("first pull-up", busy = emptyList())
        var st = CoachRules.begin(s, StartLevel(pullUps = 0, deadHangSec = 40), teen = true, today = today)
        st = st.withLadder(st.ladder(LadderId.PULL_UP)!!.copy(step = 2, sets = 3, amount = 6))
        val step = Ladders.steps(LadderId.PULL_UP)[2]
        val m = Move.of(step, 3, 6, 90, "x")
        val sess = Session("t", SessionKind.STRENGTH, 20, Warmup(5, "w"), listOf(m))
        val r1 = CoachRules.feedback(st, sess, Feel.REALLY_HARD, listOf(MoveResult(LadderId.PULL_UP, listOf(4, 3, 2))), today)
        assertEquals(2, r1.state.ladder(LadderId.PULL_UP)!!.step)
        assertEquals(2, r1.state.ladder(LadderId.PULL_UP)!!.sets) // one set less, same reps
        assertEquals(6, r1.state.ladder(LadderId.PULL_UP)!!.amount)
        val r2 = CoachRules.feedback(r1.state, sess, Feel.REALLY_HARD, listOf(MoveResult(LadderId.PULL_UP, listOf(3, 2))), today.plusDays(2))
        assertEquals(1, r2.state.ladder(LadderId.PULL_UP)!!.step)
        assertTrue(r2.next.contains("normal"))
    }

    @Test
    fun theSavedTimetableIsNeverTouchedByPlanning() {
        val t = com.tsuyoku.data.Timetable(blocks = listOf(com.tsuyoku.data.TimetableBlock("a", listOf(com.tsuyoku.data.BlockItem(com.tsuyoku.data.ItemKind.RUN)))))
        val before = com.tsuyoku.data.AppJson.encodeToString(com.tsuyoku.data.Timetable.serializer(), t)
        val s = setup("get stronger")
        val st = CoachRules.begin(s, StartLevel(), teen = true, today = today)
        val plan = ready(CoachRules.week(st, monday, teen = true))
        val pending = CoachSaved().propose(plan)
        assertNull(pending.accepted)
        assertEquals(plan, pending.pending)
        assertEquals(plan, pending.accept().accepted)
        assertEquals(before, com.tsuyoku.data.AppJson.encodeToString(com.tsuyoku.data.Timetable.serializer(), t))
    }
}

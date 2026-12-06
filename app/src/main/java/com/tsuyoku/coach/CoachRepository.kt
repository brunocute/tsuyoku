package com.tsuyoku.coach

import com.tsuyoku.data.JsonStore
import kotlinx.coroutines.flow.StateFlow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * The saved coach (coach.json): setup, ladders and the week. Building a week only proposes it;
 * [accept] makes it the plan. The user's timetable is never written from here.
 */
sealed interface GoalRead {
    data class Ok(val reading: GoalReading) : GoalRead
    data class Failed(val reason: String) : GoalRead
}

class CoachRepository(private val store: JsonStore<CoachSaved>, private val ai: com.tsuyoku.trainer.AiCoach?) {
    val saved: StateFlow<CoachSaved> = store.data

    /**
     * Reads the typed goal with the on-phone AI (TRAINER.md, 6 Dec: no rules fallback). A failed
     * run or an answer that doesn't pass the checks comes back as [GoalRead.Failed] with the reason.
     */
    suspend fun readGoal(text: String, today: LocalDate = LocalDate.now()): GoalRead {
        val ai = ai ?: return GoalRead.Failed("No AI on this phone.")
        return when (val o = ai.run(GoalReader.prompt(text, today), com.tsuyoku.trainer.AiCoach.GOAL_SYSTEM)) {
            is com.tsuyoku.trainer.AiOutcome.Failed -> GoalRead.Failed(o.reason)
            is com.tsuyoku.trainer.AiOutcome.Ok -> {
                val r = GoalReader.readAi(o.text, text, today)
                r.reading?.let { GoalRead.Ok(it) } ?: GoalRead.Failed("The AI's answer didn't pass the checks: ${r.error}.").also { ai.recordParseFailure(it.reason) }
            }
        }
    }

    /** Monday of the week [day] is in. */
    fun weekOf(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** First setup or "Edit setup": keeps the ladders already earned unless there were none. */
    suspend fun saveSetup(setup: CoachSetup, start: StartLevel?, teen: Boolean, today: LocalDate = LocalDate.now()) {
        store.update { s ->
            val old = s.state
            val st = if (old == null || start != null) CoachRules.begin(setup, start ?: StartLevel(), teen, today)
                .let { fresh -> if (old != null) fresh.copy(lastSessionDay = old.lastSessionDay, lastWeekRunMinutes = old.lastWeekRunMinutes) else fresh }
            else old.copy(setup = setup, teen = teen)
            s.copy(state = st)
        }
    }

    /**
     * Builds a week for approval. The rules pick the days (free time, rest days, run spacing);
     * the on-phone AI makes the strength sessions from the camera check, and the rules check
     * them ([AiPlan]). If the AI fails, the week isn't proposed: [WeekResult.AiFailed].
     * [best]: the best set per exercise from history, so targets grow as you do.
     */
    suspend fun propose(today: LocalDate = LocalDate.now(), best: Map<com.tsuyoku.data.ExerciseType, Int> = emptyMap()): WeekResult? {
        val st0 = saved.value.state ?: return null
        val st = CoachRules.afterBreak(st0, today)
        val r = CoachRules.week(st, weekOf(today))
        val out: WeekResult = when (r) {
            is WeekResult.Ready -> aiFill(st, r.plan, best)
            else -> r
        }
        store.update { s -> s.copy(state = st, pending = (out as? WeekResult.Ready)?.plan ?: s.pending) }
        return out
    }

    private suspend fun aiFill(st: CoachState, plan: WeekPlan, best: Map<com.tsuyoku.data.ExerciseType, Int>): WeekResult {
        val strengthDays = plan.days.filter { it.session?.kind == SessionKind.STRENGTH }
        if (strengthDays.isEmpty()) return WeekResult.Ready(plan)
        if (st.measured.isEmpty()) return WeekResult.AiFailed("Do the camera check first (Edit setup, last step), so the AI knows what you can do.")
        val ai = ai ?: return WeekResult.AiFailed("No AI on this phone.")
        val names = strengthDays.map { it.date.dayOfWeek.name.take(3) }
        val last = saved.value.accepted?.days.orEmpty().flatMap { it.session?.moves.orEmpty() }.mapNotNull { m -> m.exercise?.let { it to m.amount } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.max() }
        val req = AiPlan.Request(names, st.measured, best, last, plan.sessionMin, st.teen, GoalReader.understood(st.setup.goal))
        return when (val o = ai.run(AiPlan.prompt(req), com.tsuyoku.trainer.AiCoach.SET_SYSTEM)) {
            is com.tsuyoku.trainer.AiOutcome.Failed -> WeekResult.AiFailed(o.reason)
            is com.tsuyoku.trainer.AiOutcome.Ok -> {
                val read = AiPlan.read(o.text, req)
                val sessions = read.sessions ?: return WeekResult.AiFailed("The AI's week didn't pass the checks: ${read.error}.").also { ai.recordParseFailure(it.reason) }
                WeekResult.Ready(plan.copy(days = plan.days.map { d -> sessions[d.date.dayOfWeek.name.take(3)]?.let { d.copy(session = it) } ?: d }))
            }
        }
    }

    /** "Run every day anyway" and back to the safer plan. */
    suspend fun setRunDaily(on: Boolean) = store.update { s -> s.copy(state = s.state?.let { it.copy(setup = it.setup.copy(runDaily = on)) }) }

    /** Uses a 10 minute week the user picked after "no free time". */
    suspend fun proposePlan(plan: WeekPlan) = store.update { it.propose(plan) }

    suspend fun accept() = store.update { s ->
        val plan = s.pending ?: return@update s
        s.accept().copy(state = s.state?.copy(lastWeekRunMinutes = plan.runMinutes))
    }

    suspend fun discardPending() = store.update { it.copy(pending = null) }

    suspend fun setExamWeek(on: Boolean) = store.update { s -> s.copy(state = s.state?.copy(examWeek = on)) }

    /** The user says the doctor cleared them, or the pain has gone. */
    suspend fun setLimits(limits: Limits) = store.update { s -> s.copy(state = s.state?.let { it.copy(setup = it.setup.copy(limits = limits, goal = it.setup.goal.copy(pain = false))) }) }

    suspend fun feedback(session: Session, feel: Feel, results: List<MoveResult>, day: LocalDate = LocalDate.now()): FeedbackResult? {
        var out: FeedbackResult? = null
        store.update { s ->
            val st = s.state ?: return@update s
            val r = CoachRules.feedback(st, session, feel, results, day)
            out = r
            s.copy(state = r.state, lastNote = r.next)
        }
        return out
    }

    suspend fun reportPain(id: LadderId, day: LocalDate = LocalDate.now()): String? {
        var msg: String? = null
        store.update { s ->
            val st = s.state ?: return@update s
            val r = CoachRules.reportPain(st, id, day)
            msg = r.message
            s.copy(state = r.state)
        }
        return msg
    }

    /** A missed session moves once (or is dropped), in the accepted plan. */
    suspend fun missed(day: LocalDate) = store.update { s ->
        val plan = s.accepted ?: return@update s
        val setup = s.state?.setup ?: return@update s
        s.copy(accepted = CoachRules.moveMissed(plan, day, setup))
    }

    /** Today's planned session from the accepted week, if any. */
    fun today(day: LocalDate = LocalDate.now()): PlanDay? = saved.value.accepted?.days?.firstOrNull { it.date == day }

    /** "Make it easier", "Short on time" or a swap: changes only today's session in the accepted week. */
    suspend fun setToday(session: Session, day: LocalDate = LocalDate.now()) = store.update { s ->
        val plan = s.accepted ?: return@update s
        s.copy(accepted = plan.copy(days = plan.days.map { if (it.date == day) it.copy(session = session) else it }))
    }

    suspend fun reset() = store.update { CoachSaved() }
}

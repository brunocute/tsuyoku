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

    /** Builds a week for approval. The current plan stays until the user accepts. */
    suspend fun propose(today: LocalDate = LocalDate.now()): WeekResult? {
        var result: WeekResult? = null
        store.update { s ->
            val st0 = s.state ?: return@update s
            val st = CoachRules.afterBreak(st0, today)
            val r = CoachRules.week(st, weekOf(today))
            result = r
            val plan = (r as? WeekResult.Ready)?.plan
            s.copy(state = st, pending = plan ?: s.pending)
        }
        return result
    }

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

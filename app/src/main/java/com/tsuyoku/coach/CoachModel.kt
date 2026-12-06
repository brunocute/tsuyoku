@file:UseSerializers(LocalDateAsEpochDay::class, DayOfWeekAsNumber::class)

package com.tsuyoku.coach

import com.tsuyoku.data.ExerciseType
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.DayOfWeek
import java.time.LocalDate

/*
 * The coach (design/TRAINER.md): plain data. The rules in [CoachRules] decide every number; the
 * local AI only reads the typed goal ([GoalReader]) and rewords lines ([CoachWords]).
 */

object LocalDateAsEpochDay : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("EpochDay", PrimitiveKind.LONG)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeLong(value.toEpochDay())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.ofEpochDay(decoder.decodeLong())
}

object DayOfWeekAsNumber : KSerializer<DayOfWeek> {
    override val descriptor = PrimitiveSerialDescriptor("DayOfWeek", PrimitiveKind.INT)
    override fun serialize(encoder: Encoder, value: DayOfWeek) = encoder.encodeInt(value.value)
    override fun deserialize(decoder: Decoder): DayOfWeek = DayOfWeek.of(decoder.decodeInt())
}

/** The goals the coach supports. [id] is what the local AI must answer with. */
@Serializable
enum class GoalId(val id: String) {
    PULL_UP("pull_up"), PUSH_UP("push_up"), DIP("dip"), MUSCLE_UP("muscle_up"), RUN("run"), CORE("core"), SQUAT("squat"), GENERAL("general");

    companion object { fun byId(id: String) = entries.firstOrNull { it.id == id } }
}

@Serializable
enum class GoalSource { AI, KEYWORDS }

/** What the coach understood from the typed goal. Shown as "Coach understood: ..." and editable before anything is built. */
@Serializable
data class GoalReading(
    val text: String = "",
    val goals: List<GoalId> = emptyList(),
    /** Numbers that belong to a goal: reps, seconds for core, km for running. */
    val targets: Map<GoalId, Int> = emptyMap(),
    val byEpochDay: Long? = null,
    /** Set when the text was unclear: one short question. */
    val followUp: String? = null,
    /** A skill the coach can't train (a sport, a flip), named in the user's words. */
    val unsupported: String? = null,
    /** Weight, diet or body-shape: no targets, strength and running offered. */
    val weightGoal: Boolean = false,
    /** Pain or injury words: the safety rules come first. */
    val pain: Boolean = false,
    /** The number or date is far beyond safe progress: kept, but promised nothing. */
    val dateNotGuaranteed: Boolean = false,
    val source: GoalSource = GoalSource.KEYWORDS,
) {
    /** The number for the first goal. */
    val target: Int? get() = goals.firstOrNull()?.let { targets[it] }
}

/** Setup's equipment choices (Setup.dc.html). */
@Serializable
enum class Equipment(val label: String) {
    BAR("Pull-up bar"), BAND("Resistance band"), DIP_BARS("Dip bars or two sturdy surfaces"), FLOOR("Just the floor"),
}

/** A fixed busy time: school, tuition, practice. Minutes from midnight. */
@Serializable
data class BusyBlock(val days: Set<DayOfWeek>, val startMin: Int, val endMin: Int, val label: String = "Busy")

@Serializable
enum class TimeOfDay(val label: String) { MORNING("Morning"), AFTERNOON("Afternoon"), EVENING("Evening"), ANY("Any time") }

/** Pain or doctor limits from setup (TRAINER.md 8). */
@Serializable
data class Limits(
    /** A doctor has limited exercise: no plan until [cleared]. */
    val doctor: Boolean = false,
    val cleared: Boolean = false,
    /** Something hurts right now: rest it first. */
    val hurtsNow: Boolean = false,
)

@Serializable
data class CoachSetup(
    val goal: GoalReading = GoalReading(),
    val equipment: Set<Equipment> = setOf(Equipment.FLOOR),
    val busy: List<BusyBlock> = emptyList(),
    val sleepMin: Int = 22 * 60,
    val preferred: TimeOfDay = TimeOfDay.ANY,
    val sessionMin: Int = 20,
    val limits: Limits = Limits(),
    /** "Run every day anyway": off by default, so runs never fall on back-to-back days. */
    val runDaily: Boolean = false,
)

@Serializable
enum class PushVariant(val label: String) { WALL("Wall"), INCLINE("Incline"), KNEE("Knee"), FULL("Full") }

/** A push-up check: the hardest variant tried and clean reps, stopping with about 2 left. 0 reps = "I can't do this". */
@Serializable
data class PushCheck(val variant: PushVariant, val reps: Int)

/** The starting checks (TRAINER.md 3). Null = skipped: that ladder starts at step 1. */
@Serializable
data class StartLevel(
    val pushUp: PushCheck? = null,
    val squats: Int? = null,
    val plankSec: Int? = null,
    /** Only asked with a bar. */
    val deadHangSec: Int? = null,
    /** 0 = can't do one yet. */
    val pullUps: Int? = null,
    /** Camera check results (reps, or seconds for holds); 0 = can't do it yet. Empty in older files. */
    val measured: Map<ExerciseType, Int> = emptyMap(),
)

@Serializable
enum class LadderId(val label: String) {
    PULL_UP("Pull-up"), PUSH_UP("Push-up"), DIP("Dip"), MUSCLE_UP("Muscle-up"), SQUAT("Squat"), CORE("Core"), RUN("Run"),
}

@Serializable
enum class StepUnit(val short: String) { REPS(""), SECONDS("s"), INTERVALS("rounds"), MINUTES("min") }

enum class Muscle { PULL, PUSH, LEGS, CORE, CARDIO }

/**
 * One rung of a ladder. Pass = [passSets] × [passAmount] with clean form on 2 different days.
 * [needs]: any one of these equipment sets is enough; empty = nothing needed.
 * Run steps are intervals: [runSec] running then [walkSec] walking, [passAmount] times.
 */
data class Step(
    val id: String,
    val ladder: LadderId,
    val name: String,
    val passSets: Int,
    val passAmount: Int,
    val unit: StepUnit,
    val why: String,
    val muscle: Muscle,
    val restSec: Int,
    val needs: List<Set<Equipment>> = emptyList(),
    /** The camera counter or timer for it, if there is one. */
    val exercise: ExerciseType? = null,
    val note: String = "",
    val runSec: Int = 0,
    val walkSec: Int = 0,
)

/** Where you are on one ladder and what you do there now. */
@Serializable
data class LadderState(
    val ladder: LadderId,
    val step: Int = 0,
    val sets: Int = 2,
    val amount: Int = 1,
    val restSec: Int = 60,
    /** Days (epoch) the pass target was hit with clean form on this step. */
    val passDays: List<Long> = emptyList(),
    val lastStepUpDay: Long? = null,
    /** Sessions in a row under the session's target. */
    val belowStreak: Int = 0,
    /** Paused after pain until this day (epoch), at least a week. */
    val pausedUntil: Long? = null,
)

@Serializable
data class CoachState(
    val setup: CoachSetup = CoachSetup(),
    val ladders: List<LadderState> = emptyList(),
    val teen: Boolean = true,
    /** Exam week: 10 minute sessions, progress held. */
    val examWeek: Boolean = false,
    val lastSessionDay: Long? = null,
    /** Best clean sets, for the muscle-up lock (8 and 8). */
    val bestPullUps: Int? = null,
    val bestDips: Int? = null,
    /** Running minutes planned last week: this week rises at most about 10%. */
    val lastWeekRunMinutes: Int = 0,
    /** The camera check (Assessment); the AI plans only from these. Empty in older files. */
    val measured: Map<ExerciseType, Int> = emptyMap(),
) {
    fun ladder(id: LadderId): LadderState? = ladders.firstOrNull { it.ladder == id }
    fun withLadder(l: LadderState) = copy(ladders = ladders.map { if (it.ladder == l.ladder) l else it })
}

@Serializable
enum class SessionKind { STRENGTH, RUN, WALK }

/** One exercise in a session: what to do, how much, rest, why, and how it's tracked. */
@Serializable
data class Move(
    val stepId: String?,
    val name: String,
    val sets: Int,
    val amount: Int,
    val unit: StepUnit,
    val restSec: Int,
    val why: String,
    /** "Camera counted", "Camera timed", "GPS" or "Manual". */
    val tracking: String,
    val note: String = "",
    val ladder: LadderId? = null,
    val exercise: ExerciseType? = null,
    val runSec: Int = 0,
    val walkSec: Int = 0,
) {
    val step: Step? get() = stepId?.let(Ladders::byId)

    /** "3 × 20 s", "3 × 8", "6 × (1 min run, 2 min walk)", "20 min". */
    val amountText: String get() = when (unit) {
        StepUnit.REPS -> "$sets × $amount"
        StepUnit.SECONDS -> "$sets × $amount s"
        StepUnit.MINUTES -> "$amount min"
        StepUnit.INTERVALS -> if (walkSec == 0) "${runSec * amount / 60} min run" else "$amount × (${CoachRules.mins(runSec)} run, ${CoachRules.mins(walkSec)} walk)"
    }

    companion object {
        fun of(step: Step, sets: Int, amount: Int, restSec: Int, why: String) = Move(
            step.id, step.name, sets, amount, step.unit, restSec, why, Ladders.tracking(step), step.note, step.ladder, step.exercise, step.runSec, step.walkSec,
        )
    }
}

@Serializable
data class Warmup(val minutes: Int, val text: String)

@Serializable
data class Session(
    val title: String,
    val kind: SessionKind,
    val minutes: Int,
    val warmup: Warmup,
    val moves: List<Move>,
    val cooldown: String? = null,
)

@Serializable
data class PlanDay(
    val date: LocalDate,
    val startMin: Int? = null,
    val session: Session? = null,
    /** Set when a missed session was moved here; it isn't moved twice. */
    val movedFrom: LocalDate? = null,
)

@Serializable
data class WeekPlan(val weekStart: LocalDate, val days: List<PlanDay>, val sessionMin: Int = 20) {
    /** Minutes of actual running this week (walk breaks left out). */
    val runMinutes: Int get() = days.mapNotNull { it.session }.filter { it.kind == SessionKind.RUN }
        .sumOf { s -> s.moves.sumOf { m -> m.runSec * m.amount / 60 } }
}

sealed interface WeekResult {
    data class Ready(val plan: WeekPlan) : WeekResult
    /** No plan, and why (doctor limit, pain). */
    data class Blocked(val reason: String) : WeekResult
    /** No free slot. [offer]: a 10 minute week, only if the user picks it. */
    data class NoTime(val offer: WeekPlan?) : WeekResult
    /** The on-phone AI couldn't make the sessions (shown with Fix and Retry; no rules-made week). */
    data class AiFailed(val reason: String) : WeekResult
}

/** How the session felt (Feedback.dc.html). */
@Serializable
enum class Feel(val label: String) { TOO_EASY("Too easy"), JUST_RIGHT("Just right"), REALLY_HARD("Really hard"), HURT("Something hurt") }

/** What was actually done for one move: per set. [lowConfidence]: camera counts the app wasn't sure of. */
@Serializable
data class MoveResult(val ladder: LadderId?, val done: List<Int>, val lowConfidence: Boolean = false)

data class FeedbackResult(val state: CoachState, val next: String, val why: String)

data class PainResult(val state: CoachState, val message: String)

/**
 * The saved coach: the state and the week. A new week waits in [pending] until the user taps
 * "Use this week"; the user's own timetable is never written.
 */
@Serializable
data class CoachSaved(
    val state: CoachState? = null,
    val pending: WeekPlan? = null,
    val accepted: WeekPlan? = null,
    /** Lines the user can read back: the last feedback, why the plan changed. */
    val lastNote: String? = null,
) {
    fun propose(plan: WeekPlan) = copy(pending = plan)
    fun accept() = copy(accepted = pending ?: accepted, pending = null)
}

package com.tsuyoku.coach

import com.tsuyoku.data.ExerciseType

/**
 * The skill ladders (TRAINER.md 6). Each step names what it needs; a step your equipment can't
 * do is skipped, and a ladder with no step you can do is locked with the reason. Nothing here
 * ever uses a door or furniture that can tip as a bar.
 */
object Ladders {
    private val BAR = setOf(Equipment.BAR)
    private val SURFACE = setOf(Equipment.DIP_BARS)

    private fun s(
        id: String, ladder: LadderId, name: String, sets: Int, amount: Int, unit: StepUnit, why: String, muscle: Muscle, rest: Int,
        needs: List<Set<Equipment>> = emptyList(), exercise: ExerciseType? = null, note: String = "", runSec: Int = 0, walkSec: Int = 0,
    ) = Step(id, ladder, name, sets, amount, unit, why, muscle, rest, needs, exercise, note, runSec, walkSec)

    private val pull = listOf(
        s("pull_hang", LadderId.PULL_UP, "Dead hang", 3, 20, StepUnit.SECONDS, "Builds the grip and shoulders you need to pull.", Muscle.PULL, 60, listOf(BAR), ExerciseType.DEAD_HANG),
        s("pull_scap", LadderId.PULL_UP, "Scapular pulls", 3, 8, StepUnit.REPS, "Straight arms, pull your shoulders down. The first part of a pull-up.", Muscle.PULL, 75, listOf(BAR)),
        s("pull_assisted", LadderId.PULL_UP, "Assisted pull-ups", 3, 8, StepUnit.REPS, "The whole movement with help, so you learn it before you can lift all of you.", Muscle.PULL, 90,
            listOf(setOf(Equipment.BAR, Equipment.BAND), setOf(Equipment.BAR, Equipment.DIP_BARS)), note = "Band, or feet on a stable support"),
        s("pull_negative", LadderId.PULL_UP, "Slow negatives", 3, 4, StepUnit.REPS, "Lowering slowly builds the strength to pull up.", Muscle.PULL, 90, listOf(BAR), note = "About 4 s down"),
        s("pull_first", LadderId.PULL_UP, "First pull-up", 1, 1, StepUnit.REPS, "One clean rep, chin over the bar, full rest between tries.", Muscle.PULL, 120, listOf(BAR), ExerciseType.PULL_UP),
        s("pull_sets", LadderId.PULL_UP, "Sets of pull-ups", 3, 5, StepUnit.REPS, "Clean sets, stopping while you could do about 2 more.", Muscle.PULL, 120, listOf(BAR), ExerciseType.PULL_UP),
    )

    private val push = listOf(
        s("push_wall", LadderId.PUSH_UP, "Wall push-ups", 3, 15, StepUnit.REPS, "The push-up movement with most of your weight on your feet.", Muscle.PUSH, 45),
        s("push_incline", LadderId.PUSH_UP, "Incline push-ups", 3, 12, StepUnit.REPS, "Hands on a sturdy surface: a bit more of your weight each time.", Muscle.PUSH, 60, listOf(SURFACE), note = "Hands on a sturdy surface"),
        s("push_knee", LadderId.PUSH_UP, "Knee push-ups", 3, 12, StepUnit.REPS, "Full range on your knees before the full push-up.", Muscle.PUSH, 60),
        s("push_full", LadderId.PUSH_UP, "Push-ups", 3, 8, StepUnit.REPS, "Chest close to the floor, body in one line.", Muscle.PUSH, 75, exercise = ExerciseType.PUSH_UP),
        s("push_more", LadderId.PUSH_UP, "More push-ups", 3, 15, StepUnit.REPS, "More clean reps per set.", Muscle.PUSH, 75, exercise = ExerciseType.PUSH_UP),
        s("push_diamond", LadderId.PUSH_UP, "Diamond push-ups", 3, 8, StepUnit.REPS, "Hands close together: harder on the arms.", Muscle.PUSH, 90),
    )

    private val dip = listOf(
        s("dip_support_feet", LadderId.DIP, "Support hold, feet down", 3, 20, StepUnit.SECONDS, "Straight arms, shoulders down, feet helping.", Muscle.PUSH, 60, listOf(SURFACE)),
        s("dip_bench", LadderId.DIP, "Bench dips, knees bent", 3, 12, StepUnit.REPS, "The dip movement with your feet taking some weight.", Muscle.PUSH, 75, listOf(SURFACE), note = "Hands on a sturdy surface"),
        s("dip_support", LadderId.DIP, "Support hold on bars", 3, 20, StepUnit.SECONDS, "Holding all your weight on straight arms.", Muscle.PUSH, 75, listOf(SURFACE)),
        s("dip_negative", LadderId.DIP, "Slow negatives", 3, 4, StepUnit.REPS, "Lowering slowly builds the strength to press up.", Muscle.PUSH, 90, listOf(SURFACE), note = "About 4 s down"),
        s("dip_first", LadderId.DIP, "First dip", 1, 1, StepUnit.REPS, "One clean rep, full rest between tries.", Muscle.PUSH, 120, listOf(SURFACE), ExerciseType.DIP),
        s("dip_sets", LadderId.DIP, "Sets of dips", 3, 5, StepUnit.REPS, "Clean sets, stopping while you could do about 2 more.", Muscle.PUSH, 120, listOf(SURFACE), ExerciseType.DIP),
    )

    private val muscleUp = listOf(
        s("mu_high_pull", LadderId.MUSCLE_UP, "High pull-ups", 3, 4, StepUnit.REPS, "Chest to the bar: the pull a muscle-up needs.", Muscle.PULL, 120, listOf(BAR), note = "Chest to bar"),
        s("mu_transition", LadderId.MUSCLE_UP, "Low-bar transition", 3, 5, StepUnit.REPS, "Learn the turn over the bar with your feet helping.", Muscle.PULL, 120, listOf(BAR), note = "Low bar, feet helping"),
        s("mu_band", LadderId.MUSCLE_UP, "Band muscle-up", 3, 3, StepUnit.REPS, "The whole movement with help.", Muscle.PULL, 150, listOf(setOf(Equipment.BAR, Equipment.BAND))),
        s("mu_negative", LadderId.MUSCLE_UP, "Slow negative", 3, 2, StepUnit.REPS, "Lower slowly from the top.", Muscle.PULL, 150, listOf(BAR), note = "With someone around"),
        s("mu_first", LadderId.MUSCLE_UP, "First muscle-up", 1, 1, StepUnit.REPS, "One clean rep.", Muscle.PULL, 180, listOf(BAR), ExerciseType.MUSCLE_UP),
    )

    private val squat = listOf(
        s("squat_chair", LadderId.SQUAT, "Sit to chair", 3, 10, StepUnit.REPS, "Sit down slowly and stand up without your hands.", Muscle.LEGS, 45, listOf(SURFACE), note = "A sturdy chair against a wall"),
        s("squat_body", LadderId.SQUAT, "Squats", 3, 12, StepUnit.REPS, "Strong legs for running, jumping and everything else.", Muscle.LEGS, 60, exercise = ExerciseType.SQUAT),
        s("squat_pause", LadderId.SQUAT, "Pause squats", 3, 10, StepUnit.REPS, "Stop for a second at the bottom: control and strength.", Muscle.LEGS, 60),
        s("squat_split", LadderId.SQUAT, "Split squats", 3, 8, StepUnit.REPS, "One leg at a time, each side.", Muscle.LEGS, 75, note = "Each leg"),
        s("squat_single", LadderId.SQUAT, "Assisted single-leg squats", 3, 5, StepUnit.REPS, "Holding on for balance, one leg at a time.", Muscle.LEGS, 90, listOf(SURFACE), note = "Hold a sturdy support, each leg"),
    )

    private val core = listOf(
        s("core_knee", LadderId.CORE, "Knee plank", 3, 20, StepUnit.SECONDS, "A tight middle on your knees first.", Muscle.CORE, 45),
        s("core_plank30", LadderId.CORE, "Plank", 3, 30, StepUnit.SECONDS, "A tight middle keeps you steady in every exercise.", Muscle.CORE, 45, exercise = ExerciseType.PLANK),
        s("core_plank60", LadderId.CORE, "Longer plank", 3, 60, StepUnit.SECONDS, "Holding longer with a straight line.", Muscle.CORE, 60, exercise = ExerciseType.PLANK),
        s("core_hollow", LadderId.CORE, "Hollow hold", 3, 20, StepUnit.SECONDS, "Lower back pressed down, arms and legs long.", Muscle.CORE, 60),
    )

    private val run = listOf(
        s("run_1_2", LadderId.RUN, "Walk and run", 1, 6, StepUnit.INTERVALS, "Short runs with walks between: your body gets used to running.", Muscle.CARDIO, 60, runSec = 60, walkSec = 120),
        s("run_2_2", LadderId.RUN, "Walk and run", 1, 5, StepUnit.INTERVALS, "Longer runs, same walks.", Muscle.CARDIO, 60, runSec = 120, walkSec = 120),
        s("run_3_1", LadderId.RUN, "Walk and run", 1, 5, StepUnit.INTERVALS, "Longer runs, shorter walks.", Muscle.CARDIO, 60, runSec = 180, walkSec = 60),
        s("run_5_1", LadderId.RUN, "Walk and run", 1, 4, StepUnit.INTERVALS, "Almost continuous now.", Muscle.CARDIO, 60, runSec = 300, walkSec = 60),
        s("run_20", LadderId.RUN, "20 minute run", 1, 1, StepUnit.INTERVALS, "20 minutes without stopping, at a pace you can talk at.", Muscle.CARDIO, 60, runSec = 1_200),
        s("run_5k", LadderId.RUN, "Run 5 km", 1, 1, StepUnit.INTERVALS, "Your 5 km, at an easy pace.", Muscle.CARDIO, 60, runSec = 1_800),
    )

    private val all: Map<LadderId, List<Step>> = mapOf(
        LadderId.PULL_UP to pull, LadderId.PUSH_UP to push, LadderId.DIP to dip, LadderId.MUSCLE_UP to muscleUp,
        LadderId.SQUAT to squat, LadderId.CORE to core, LadderId.RUN to run,
    )
    private val byId: Map<String, Step> = all.values.flatten().associateBy { it.id }

    fun steps(id: LadderId): List<Step> = all.getValue(id)

    /** The ladder that is the goal itself (Progress shows how far up it you are). */
    fun forGoal(g: GoalId): LadderId? = when (g) {
        GoalId.PULL_UP -> LadderId.PULL_UP
        GoalId.PUSH_UP -> LadderId.PUSH_UP
        GoalId.DIP -> LadderId.DIP
        GoalId.MUSCLE_UP -> LadderId.MUSCLE_UP
        GoalId.CORE -> LadderId.CORE
        GoalId.SQUAT -> LadderId.SQUAT
        GoalId.RUN -> LadderId.RUN
        GoalId.GENERAL -> null
    }
    fun byId(id: String): Step? = byId[id]

    /** True when your equipment covers one of the step's needs. */
    fun allowed(step: Step, equipment: Set<Equipment>): Boolean = step.needs.isEmpty() || step.needs.any { equipment.containsAll(it) }

    /** How it's tracked, said honestly: the camera counter's own label, GPS for runs, else Manual. */
    fun tracking(step: Step): String = step.exercise?.trackLabel ?: if (step.ladder == LadderId.RUN) "GPS" else "Manual"

    /** The pass amount, inside the under-18 limits. */
    fun passAmount(step: Step, teen: Boolean): Int = when {
        !teen -> step.passAmount
        step.unit == StepUnit.REPS -> minOf(step.passAmount, CoachRules.TEEN_MAX_REPS)
        step.unit == StepUnit.SECONDS -> minOf(step.passAmount, CoachRules.TEEN_MAX_SECONDS)
        else -> step.passAmount
    }

    /** The nearest step at or above [from] that the equipment allows, or null. */
    fun allowedFrom(id: LadderId, from: Int, equipment: Set<Equipment>): Int? =
        steps(id).indices.firstOrNull { it >= from && allowed(steps(id)[it], equipment) }

    /** The nearest allowed step below [from], or null. */
    fun allowedBelow(id: LadderId, from: Int, equipment: Set<Equipment>): Int? =
        steps(id).indices.lastOrNull { it < from && allowed(steps(id)[it], equipment) }

    /** Why a ladder can't be used now, or null when it can. */
    fun lockReason(id: LadderId, equipment: Set<Equipment>, state: CoachState): String? {
        if (id == LadderId.MUSCLE_UP) {
            val p = state.bestPullUps ?: 0
            val d = state.bestDips ?: 0
            if (Equipment.BAR !in equipment) return "Needs a properly fixed pull-up bar. Nothing that could move or tip is ever used instead."
            if (p < 8 || d < 8) return "Unlocks at 8 pull-ups and 8 dips (you have ${p} and ${d})."
        }
        if (steps(id).none { allowed(it, equipment) }) return when (id) {
            LadderId.PULL_UP -> "Needs a properly fixed pull-up bar. Nothing that could move or tip is ever used instead."
            LadderId.DIP -> "Needs dip bars or two sturdy surfaces that can't tip."
            else -> "Needs equipment you haven't ticked."
        }
        return null
    }
}

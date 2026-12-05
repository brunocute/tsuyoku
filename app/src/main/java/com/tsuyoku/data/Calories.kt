package com.tsuyoku.data

import java.time.LocalDate

/**
 * Calories burned, calculated by Tsuyoku itself (never copied from Health Connect or other apps).
 *
 * **Resting energy (kcal/day)**
 * - 18 and over: Mifflin-St Jeor (Mifflin et al., Am J Clin Nutr 1990;51:241-247):
 *   10 × weight kg + 6.25 × height cm − 5 × age + 5 (male) or − 161 (female).
 * - Under 18: Schofield weight-only equations (Schofield 1985, used by FAO/WHO/UNU), kcal/day:
 *   boys 3-10: 22.706 W + 504.3, 10-18: 17.686 W + 658.2;
 *   girls 3-10: 20.315 W + 485.9, 10-18: 13.384 W + 692.6.
 *
 * **Activity**
 * - 18+: MET values from the 2024 Adult Compendium of Physical Activities (Herrmann et al.,
 *   J Sport Health Sci 2024; pacompendium.com, Running 12xxx, Walking 17xxx, Conditioning 02xxx).
 * - Under 18: METy values from the Youth Compendium (Butte et al., Med Sci Sports Exerc
 *   2018;50:246-256), by age group 6-9, 10-12, 13-15, 16-18. METy is defined relative to the
 *   child's Schofield BMR, and energy = METy × BMR × duration.
 * - For adults the MET is applied to the person's own resting rate (Mifflin-St Jeor) rather than
 *   the textbook 1 kcal/kg/h, the same structure as METy, so both ages work the same way.
 *
 * **Active calories** = (MET − 1) × resting kcal per minute × minutes: the energy on top of what
 * the body burns at rest anyway, so resting energy is never counted twice.
 *
 * All values are estimates and shown as "about N kcal". Strength sets are rougher still.
 */
object Calories {

    // ---- Resting energy ----

    /** Resting energy in kcal/day, or null when details are missing (or under 6). */
    fun restingKcalPerDay(p: Profile, day: LocalDate = LocalDate.now()): Double? {
        val age = p.ageOn(day) ?: return null
        val w = p.weightKg ?: return null
        val sex = p.sex ?: return null
        return when {
            age < Profile.MIN_AGE -> null
            age < 18 -> schofield(age, w, sex)
            else -> mifflin(age, w, p.heightCm ?: return null, sex)
        }
    }

    fun mifflin(age: Int, weightKg: Double, heightCm: Int, sex: Sex): Double =
        10 * weightKg + 6.25 * heightCm - 5 * age + if (sex == Sex.MALE) 5 else -161

    fun schofield(age: Int, weightKg: Double, sex: Sex): Double = when (sex) {
        Sex.MALE -> if (age < 10) 22.706 * weightKg + 504.3 else 17.686 * weightKg + 658.2
        Sex.FEMALE -> if (age < 10) 20.315 * weightKg + 485.9 else 13.384 * weightKg + 692.6
    }

    /** Active kcal for [minutes] at [met] on top of resting energy. */
    fun activeKcal(met: Double, restingPerDay: Double, minutes: Double): Double =
        (met - 1).coerceAtLeast(0.0) * restingPerDay / 1440.0 * minutes

    // ---- MET tables ----

    private const val MPS_PER_MPH = 0.44704

    /** Below this speed GPS movement counts as walking, at or above it as running (4.0 mph). */
    const val RUN_FROM_MPS = 4.0 * MPS_PER_MPH

    /** 2024 Adult Compendium, walking on a level firm surface (17151-17200), by lower speed bound in mph. */
    private val adultWalk = listOf(
        0.0 to 2.3, // 17151 < 2.0 mph
        2.0 to 2.8, // 17152 2.0-2.4
        2.5 to 3.0, // 17170 2.5
        2.8 to 3.8, // 17190 2.8-3.4
        3.5 to 4.8, // 17200 3.5-3.9, brisk
    )

    /**
     * Faster walking rows, used only for recordings marked as a walk or brisk walk (a run at
     * these speeds uses the running rows): 17220 4.0-4.4 mph very brisk 5.5, 17230 4.5-4.9 mph
     * very, very brisk 7.0, 2024 Adult Compendium (pacompendium.com/walking).
     */
    private val adultFastWalk = adultWalk + listOf(
        4.0 to 5.5, // 17220
        4.5 to 7.0, // 17230
    )

    /** 2024 Adult Compendium, running at a speed (12028-12135), by lower speed bound in mph. */
    private val adultRun = listOf(
        4.0 to 6.5,  // 12028 4-4.2
        4.3 to 7.8,  // 12029 4.3-4.8
        5.0 to 8.5,  // 12030 5.0-5.2
        5.5 to 9.0,  // 12045 5.5-5.8
        6.0 to 9.3,  // 12050 6-6.3
        6.7 to 10.5, // 12060 6.7
        7.0 to 11.0, // 12070 7
        7.5 to 11.8, // 12080 7.5
        8.0 to 12.0, // 12090 8
        8.6 to 12.5, // 12100 8.6
        9.0 to 13.0, // 12110 9
        9.3 to 14.8, // 12115 9.3-9.6 and 12120 10
        11.0 to 16.8, // 12130 11
        12.0 to 18.5, // 12132 12
        13.0 to 19.8, // 12134 13
        14.0 to 23.0, // 12135 14
    )

    /** Youth Compendium walking (80100X-80280X), METy for ages 6-9, 10-12, 13-15, 16-18, by mph. */
    private val youthWalk = listOf(
        0.5 to listOf(2.5, 2.5, 2.6, 2.6),
        1.0 to listOf(2.5, 2.6, 2.7, 2.8),
        1.5 to listOf(2.5, 2.7, 2.9, 3.1),
        2.0 to listOf(2.8, 3.0, 3.2, 3.4),
        2.5 to listOf(3.3, 3.5, 3.6, 3.7),
        3.0 to listOf(3.8, 4.1, 4.3, 4.5),
        3.5 to listOf(4.6, 5.0, 5.3, 5.5),
    )

    /** Youth Compendium running (60160X-60360X), METy by age group; "--" cells use the next speed up. */
    private val youthRun = listOf(
        4.0 to listOf(6.5, 7.2, 7.7, 8.3),
        4.5 to listOf(6.7, 7.4, 8.0, 8.6),
        5.0 to listOf(7.2, 8.0, 8.6, 9.3),
        5.5 to listOf(7.3, 8.1, 8.8, 9.5),
        6.0 to listOf(8.2, 9.1, 9.8, 10.5),
        6.5 to listOf(8.9, 9.9, 10.9, 11.8),
        7.0 to listOf(9.3, 10.2, 11.0, 11.8),
        7.5 to listOf(10.0, 10.7, 11.3, 11.9),
        8.0 to listOf(10.6, 11.5, 12.4, 13.2),
    )

    private fun youthGroup(age: Int): Int = when {
        age <= 9 -> 0
        age <= 12 -> 1
        age <= 15 -> 2
        else -> 3
    }

    /** The row with the largest lower speed bound not above [mph]. */
    private fun <T> pick(table: List<Pair<Double, T>>, mph: Double): T = (table.lastOrNull { mph >= it.first } ?: table.first()).second

    /**
     * MET (adults) or METy (under 18) for moving at [speedMps] on the flat. A recording marked as
     * a walk or brisk walk ([walking]) always uses the walking rows, even when fast (the youth
     * walking table stops at 3.5 mph, so faster walks use its top row); a run uses the walking
     * rows only below 4 mph (walking breaks) and the running rows above.
     */
    fun metForSpeed(speedMps: Double, age: Int, walking: Boolean = false): Double {
        val mph = speedMps / MPS_PER_MPH
        if (walking) {
            return if (age >= 18) pick(adultFastWalk, mph) else pick(youthWalk, mph.coerceAtLeast(0.5))[youthGroup(age)]
        }
        val running = speedMps >= RUN_FROM_MPS
        return if (age >= 18) {
            if (running) pick(adultRun, mph) else pick(adultWalk, mph)
        } else {
            val g = youthGroup(age)
            if (running) pick(youthRun, mph.coerceAtLeast(4.0))[g]
            else pick(youthWalk, mph.coerceAtLeast(0.5))[g]
        }
    }

    /** Activities without a measured speed. */
    enum class Kind { RUN_SELF_PACED, BRISK_WALK, WALK_STEPS, STRENGTH, CORE, VIGOROUS }

    /** Adult code / youth code noted for each. */
    fun metFor(kind: Kind, age: Int): Double {
        val g = youthGroup(age)
        return when (kind) {
            // 12145 Running, self-selected pace 10.5 / youth 60380X RUN SELF-PACED.
            Kind.RUN_SELF_PACED -> if (age >= 18) 10.5 else listOf(7.8, 8.5, 9.1, 9.8)[g]
            // 17200 brisk 4.8 / youth 80300X WALK SELF-PACED BRISK.
            Kind.BRISK_WALK -> if (age >= 18) 4.8 else listOf(4.6, 4.9, 5.1, 5.4)[g]
            // Everyday steps: 17190 moderate pace 3.8 / youth 80320X WALK SELF-PACED CASUAL.
            Kind.WALK_STEPS -> if (age >= 18) 3.8 else listOf(3.6, 3.9, 4.2, 4.4)[g]
            // 02022 calisthenics (push-ups, sit-ups, pull-ups, lunges), moderate 3.8 / youth 30300X push-ups.
            Kind.STRENGTH -> if (age >= 18) 3.8 else listOf(3.9, 4.0, 4.0, 4.1)[g]
            // 02024 calisthenics light (curl-ups, crunches, plank) 2.8 / youth 30280X curl-ups 2.4.
            Kind.CORE -> if (age >= 18) 2.8 else 2.4
            // 02020 calisthenics, vigorous (jumping jacks, burpees) 7.5. The Youth Compendium rows
            // read for this app have no jumping-jack entry, so under 18 uses the push-up row (rougher).
            Kind.VIGOROUS -> if (age >= 18) 7.5 else listOf(3.9, 4.0, 4.0, 4.1)[g]
        }
    }

    // ---- Activities ----

    /** Typical cadence used to turn walking or running time into steps (and back). */
    const val WALK_STEPS_PER_MIN = 110.0
    const val RUN_STEPS_PER_MIN = 165.0
    /** Everyday steps are assumed at this cadence to estimate how long you were walking. */
    const val EVERYDAY_STEPS_PER_MIN = 100.0

    /** Active kcal for a GPS walk or run from its moving time per speed bucket (dm/s → ms). */
    fun forSpeedBuckets(buckets: Map<Int, Long>, p: Profile, day: LocalDate = LocalDate.now(), kind: ActivityKind = ActivityKind.RUN): Double? {
        val rest = restingKcalPerDay(p, day) ?: return null
        val age = p.ageOn(day) ?: return null
        return buckets.entries.sumOf { (dms, ms) ->
            val speed = dms / 10.0 + 0.05
            if (speed < 0.5) 0.0 else activeKcal(metForSpeed(speed, age, kind.walking), rest, ms / 60_000.0)
        }
    }

    /** Steps a recording's moving time would have produced, so they aren't counted again as steps. */
    fun stepsDuring(buckets: Map<Int, Long>, kind: ActivityKind = ActivityKind.RUN): Double = buckets.entries.sumOf { (dms, ms) ->
        val speed = dms / 10.0 + 0.05
        val cadence = if (!kind.walking && speed >= RUN_FROM_MPS) RUN_STEPS_PER_MIN else WALK_STEPS_PER_MIN
        if (speed < 0.5) 0.0 else cadence * ms / 60_000.0
    }

    /** Active kcal for [steps] of everyday walking (null when profile details are missing). */
    fun forSteps(steps: Int, p: Profile, day: LocalDate = LocalDate.now()): Double? {
        val rest = restingKcalPerDay(p, day) ?: return null
        val age = p.ageOn(day) ?: return null
        return activeKcal(metFor(Kind.WALK_STEPS, age), rest, steps / EVERYDAY_STEPS_PER_MIN)
    }

    /** Estimated active time of a strength set: the counted set's own duration, else ~3 s per rep. */
    fun strengthMinutes(s: WorkoutSession): Double {
        val measured = (s.endedAtMs - s.startedAtMs) / 60_000.0
        val estimate = when (s.type.measure) {
            Measure.SECONDS -> s.reps / 60.0
            Measure.MINUTES -> s.reps.toDouble()
            Measure.REPS -> s.reps * 3.0 / 60.0
        }
        return (if (measured > 0.1) measured else estimate).coerceAtMost(30.0)
    }

    data class Breakdown(
        val runs: Double = 0.0,
        val steps: Double = 0.0,
        val loggedCardio: Double = 0.0,
        /** Rougher: reps and set times give only a loose idea of effort. */
        val strength: Double = 0.0,
    ) {
        val total: Double get() = runs + steps + loggedCardio + strength
        operator fun plus(o: Breakdown) = Breakdown(runs + o.runs, steps + o.steps, loggedCardio + o.loggedCardio, strength + o.strength)
    }

    /**
     * One day's active calories: recorded runs (GPS speed), hand-logged running and brisk walks,
     * strength sets, and steps outside all of those. Steps that a run or logged walk/run would
     * have produced are taken off the day's step count first, so they count once, never twice.
     * Null when profile details are missing.
     */
    fun forDay(
        day: LocalDate,
        p: Profile,
        runs: List<SavedRun>,
        sessions: List<WorkoutSession>,
        steps: Int?,
    ): Breakdown? {
        val rest = restingKcalPerDay(p, day) ?: return null
        val age = p.ageOn(day) ?: return null
        var runKcal = 0.0
        var stepsUsed = 0.0
        for (r in runs) {
            if (WorkoutStats.localDate(r.startedAtMs) != day) continue
            val b = r.speedBuckets
            if (b.isNotEmpty()) {
                runKcal += forSpeedBuckets(b, p, day, r.kind) ?: 0.0
                stepsUsed += stepsDuring(b, r.kind)
            } else if (r.movingMs > 0 || r.activeDurationMs > 0) {
                // Older runs saved before speed buckets: use their average speed.
                val ms = if (r.movingMs > 0) r.movingMs else r.activeDurationMs
                val speed = r.distanceM / (ms / 1000.0)
                if (speed >= 0.5) {
                    runKcal += activeKcal(metForSpeed(speed, age), rest, ms / 60_000.0)
                    stepsUsed += (if (speed >= RUN_FROM_MPS) RUN_STEPS_PER_MIN else WALK_STEPS_PER_MIN) * ms / 60_000.0
                }
            }
        }
        var cardio = 0.0
        var strength = 0.0
        for (s in sessions) {
            if (s.reps <= 0 || WorkoutStats.localDate(s.startedAtMs) != day) continue
            when (s.type) {
                ExerciseType.RUNNING -> {
                    cardio += activeKcal(metFor(Kind.RUN_SELF_PACED, age), rest, s.reps.toDouble())
                    stepsUsed += RUN_STEPS_PER_MIN * s.reps
                }
                ExerciseType.BRISK_WALK -> {
                    cardio += activeKcal(metFor(Kind.BRISK_WALK, age), rest, s.reps.toDouble())
                    stepsUsed += WALK_STEPS_PER_MIN * s.reps
                }
                ExerciseType.JUMPING_JACK, ExerciseType.HIGH_KNEES ->
                    strength += activeKcal(metFor(Kind.VIGOROUS, age), rest, strengthMinutes(s))
                ExerciseType.PLANK, ExerciseType.SIT_UP, ExerciseType.WALL_SIT, ExerciseType.DEAD_HANG ->
                    strength += activeKcal(metFor(Kind.CORE, age), rest, strengthMinutes(s))
                else -> strength += activeKcal(metFor(Kind.STRENGTH, age), rest, strengthMinutes(s))
            }
        }
        val extraSteps = ((steps ?: 0) - stepsUsed).coerceAtLeast(0.0)
        val stepKcal = activeKcal(metFor(Kind.WALK_STEPS, age), rest, extraSteps / EVERYDAY_STEPS_PER_MIN)
        return Breakdown(runs = runKcal, steps = stepKcal, loggedCardio = cardio, strength = strength)
    }

    /** "about 220 kcal", rounded to 10 above 100 so it doesn't look more precise than it is. */
    fun format(kcal: Double): String {
        val n = if (kcal >= 100) (Math.round(kcal / 10.0) * 10).toInt() else Math.round(kcal).toInt()
        return "about $n kcal"
    }
}

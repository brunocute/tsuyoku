package com.tsuyoku.data

import kotlinx.serialization.Serializable

/** What the ability check found for an exercise (FIXES.md item 21). Missing = not tested. */
@Serializable
enum class Ability { CAN, CANT_YET }

/**
 * A personal range (FIXES.md item 15): the median of three comfortable reps' deepest (or
 * highest) angle, and the day it was measured.
 */
@Serializable
data class PersonalRange(val bestDeg: Double, val epochDay: Long)

/**
 * Which exercises have a depth that a personal range can replace, and how. [deeperIsLower]:
 * a deeper rep is a smaller angle (elbow, knee); otherwise a bigger one (torso raise, hip).
 * [limitDeg]: a range that never gets past this is too small to count safely. [neverPastDeg]:
 * the personal threshold never asks for more than this (keeps it sensible for very deep movers).
 */
data class RangeRule(val deeperIsLower: Boolean, val limitDeg: Double, val neverPastDeg: Double)

object PersonalRanges {
    val rules: Map<ExerciseType, RangeRule> = mapOf(
        ExerciseType.PUSH_UP to RangeRule(true, limitDeg = 125.0, neverPastDeg = 60.0),
        ExerciseType.SQUAT to RangeRule(true, limitDeg = 130.0, neverPastDeg = 60.0),
        ExerciseType.LUNGE to RangeRule(true, limitDeg = 130.0, neverPastDeg = 70.0),
        ExerciseType.DIP to RangeRule(true, limitDeg = 125.0, neverPastDeg = 70.0),
        ExerciseType.SIT_UP to RangeRule(false, limitDeg = 40.0, neverPastDeg = 85.0),
        ExerciseType.GLUTE_BRIDGE to RangeRule(false, limitDeg = 150.0, neverPastDeg = 175.0),
    )

    /** Item 15 margins: how far inside your best point a rep still counts. */
    fun marginDeg(level: Strictness): Double = when (level) {
        Strictness.RELAXED -> 15.0
        Strictness.STANDARD -> 8.0
        Strictness.STRICT -> 3.0
    }

    /** Median of the reps' extremes; null with fewer than [needed] reps. One odd rep can't move a median of three. */
    fun median(extremes: List<Double>, needed: Int = 3): Double? {
        if (extremes.size < needed) return null
        val s = extremes.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /** Whether a measured best is too small a range to count (then suggest an easier variation). */
    fun tooSmall(type: ExerciseType, bestDeg: Double): Boolean {
        val r = rules[type] ?: return false
        return if (r.deeperIsLower) bestDeg > r.limitDeg else bestDeg < r.limitDeg
    }

    /**
     * The depth threshold to count at: [margin][marginDeg] inside your best, but never easier
     * than the safe limit (tiny movements never count) and never past [RangeRule.neverPastDeg].
     */
    fun threshold(type: ExerciseType, range: PersonalRange, level: Strictness): Double? {
        val r = rules[type] ?: return null
        val m = marginDeg(level)
        return if (r.deeperIsLower) (range.bestDeg + m).coerceIn(r.neverPastDeg, r.limitDeg)
        else (range.bestDeg - m).coerceIn(r.limitDeg, r.neverPastDeg)
    }

    /** An easier start when you can't do one yet (item 21). None of these have a camera counter yet: logged by hand. */
    fun easierVariation(type: ExerciseType): String? = when (type) {
        ExerciseType.PUSH_UP -> "Knee push-ups"
        ExerciseType.PULL_UP -> "Dead hangs (the Dead hang exercise)"
        ExerciseType.MUSCLE_UP -> "Pull-ups and dips"
        ExerciseType.SQUAT -> "Squats holding onto a chair"
        ExerciseType.LUNGE -> "Split squats holding onto a chair"
        ExerciseType.DIP -> "Bench dips with bent knees"
        ExerciseType.SIT_UP -> "Crunches"
        ExerciseType.PLANK -> "Knee plank"
        ExerciseType.WALL_SIT -> "A higher wall sit"
        ExerciseType.DEAD_HANG -> "Shorter hangs, 5 to 10 seconds"
        ExerciseType.GLUTE_BRIDGE -> "Smaller bridges"
        ExerciseType.JUMPING_JACK -> "Step jacks"
        ExerciseType.HIGH_KNEES -> "Marching on the spot"
        else -> null
    }

    /** Whether to run the check the first time an exercise opens: never tested, never skipped. */
    fun needsCheck(type: ExerciseType, s: AppSettings): Boolean =
        rules.containsKey(type) && s.ranges[type] == null && s.abilities[type] == null && type !in s.abilityAsked

    /** The next favourite to offer a check for on Home (one at a time), or null. */
    fun nextOffer(s: AppSettings): ExerciseType? = s.favourites.firstOrNull { needsCheck(it, s) }

    /** "Can · your range 95°", "Can't yet", "Not tested". */
    fun status(type: ExerciseType, s: AppSettings): String = when {
        s.abilities[type] == Ability.CANT_YET -> "Can't yet"
        s.ranges[type] != null -> "Can · your range ${s.ranges[type]!!.bestDeg.toInt()}°"
        s.abilities[type] == Ability.CAN -> "Can"
        else -> "Not tested"
    }

    /** A retest is worth suggesting once the range is 4 weeks old and you've done 10 sets since. */
    fun retestDue(range: PersonalRange?, setsSince: Int, today: Long): Boolean =
        range != null && today - range.epochDay >= 28 && setsSince >= 10
}

/**
 * Watches the main angle for three comfortable reps and keeps each rep's extreme (the lowest
 * angle for deeper-is-lower exercises). A rep is a move of at least [minMoveDeg] away from the
 * top and back to within [backDeg] of it; noise smaller than that is ignored. With timestamps
 * (Part 1f), reps quicker than [MIN_REP_MS] top to top aren't taken: the reference should be a
 * slow, controlled rep, not a bounce.
 */
class RangeRecorder(private val deeperIsLower: Boolean, private val minMoveDeg: Double = 25.0, private val backDeg: Double = 12.0) {
    enum class Result { NONE, REP, TOO_FAST }

    val extremes = mutableListOf<Double>()
    private var top: Double? = null
    private var extreme: Double? = null
    private var leftTopAt: Long? = null
    private var lastAtTop: Long? = null

    /** Feeds one smoothed angle; returns true when a rep finished on this frame. */
    fun add(angle: Double): Boolean = add(angle, null) == Result.REP

    /** Feeds one smoothed angle at [tMs]; a rep quicker than [MIN_REP_MS] returns [Result.TOO_FAST] and isn't kept. */
    fun add(angle: Double, tMs: Long?): Result {
        val v = if (deeperIsLower) angle else -angle // work as "smaller is deeper"
        val t = top
        if (t == null || (extreme == null && v > t)) { top = v; lastAtTop = tMs; return Result.NONE }
        if (extreme == null) {
            if (v >= t - backDeg / 2) lastAtTop = tMs
            if (v < t - minMoveDeg) { extreme = v; leftTopAt = lastAtTop }
            return Result.NONE
        }
        if (v < extreme!!) extreme = v
        if (v >= t - backDeg) {
            val took = if (tMs != null && leftTopAt != null) tMs - leftTopAt!! else null
            val e = extreme!!
            extreme = null
            top = v
            lastAtTop = tMs
            if (took != null && took < MIN_REP_MS) return Result.TOO_FAST
            extremes += if (deeperIsLower) e else -e
            return Result.REP
        }
        return Result.NONE
    }

    fun reset() { extremes.clear(); top = null; extreme = null; leftTopAt = null; lastAtTop = null }

    companion object {
        /** A slow reference rep: at least this long from leaving the top to getting back. */
        const val MIN_REP_MS = 1_500L
    }
}

/** Rest between sets (item 26), gentler for under-18s (item 23). */
object AgeRules {
    fun minRestSeconds(profile: Profile): Int = if (profile.isMinor()) 60 else 15
    fun restSeconds(profile: Profile): Int = if (profile.isMinor()) 75 else 45
}

/** Item 23: who can use the app. Minimum age 13; 13 to 17 with gentler rules. */
enum class AgeGroup { TOO_YOUNG, TEEN, ADULT }

object AgeGate {
    const val MIN_AGE = 13
    fun group(age: Int): AgeGroup = when {
        age < MIN_AGE -> AgeGroup.TOO_YOUNG
        age < 18 -> AgeGroup.TEEN
        else -> AgeGroup.ADULT
    }

    /** What the first screens still need, in order: the lock wins, then age, then the safety note. */
    fun next(s: AppSettings, p: Profile): String? = when {
        s.ageLocked -> "locked"
        p.ageYears == null -> "age"
        s.safetyAccepted < SAFETY_VERSION -> "safety"
        else -> null
    }

    /** Bump when the safety note changes enough to ask again. */
    const val SAFETY_VERSION = 1
}

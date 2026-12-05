package com.tsuyoku.data

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/**
 * Rep depth for one exercise (Part 1e): Relaxed, Normal or Strict (the three [Strictness]
 * levels), or Custom angles chosen with sliders inside safe limits.
 */
@Serializable
enum class DepthLevel(val label: String) {
    RELAXED("Relaxed"), NORMAL("Normal"), STRICT("Strict"), CUSTOM("Custom");

    /** The counting level the tracker starts from (Custom starts from Normal and then moves the angles). */
    val strictness: Strictness get() = when (this) {
        RELAXED -> Strictness.RELAXED
        STRICT -> Strictness.STRICT
        else -> Strictness.STANDARD
    }

    companion object {
        fun of(s: Strictness) = when (s) {
            Strictness.RELAXED -> RELAXED
            Strictness.STANDARD -> NORMAL
            Strictness.STRICT -> STRICT
        }
    }
}

/** Saved per exercise. [startDeg] / [targetDeg] are only used with [DepthLevel.CUSTOM]. */
@Serializable
data class RepDepth(val level: DepthLevel = DepthLevel.NORMAL, val startDeg: Double? = null, val targetDeg: Double? = null)

/** Which joint an exercise's depth is measured at (also what the animated figure bends). */
enum class DepthJoint(val label: String) { ELBOW("Elbow"), KNEE("Knee"), HIP("Hip"), TORSO("Back"), BODY("Body line") }

/**
 * One adjustable angle: its name, the value at each level, and the safe range a custom value
 * must stay in. [deeperIsLower]: a harder setting is a smaller angle.
 */
data class DepthAngle(
    val name: String,
    val relaxed: Double, val normal: Double, val strict: Double,
    val min: Double, val max: Double,
    val deeperIsLower: Boolean,
) {
    fun at(level: DepthLevel): Double = when (level) {
        DepthLevel.RELAXED -> relaxed
        DepthLevel.STRICT -> strict
        else -> normal
    }

    fun clamp(v: Double) = v.coerceIn(min, max)
}

/**
 * The angles of one exercise. [start] is the top (or start) position, [target] the depth a rep
 * must reach; either can be absent (pull-ups judge the top by chin and bar, not an angle).
 * [figureAt]: the angle that draws the figure fully at the start (0) and fully at depth (1).
 */
data class DepthSpec(
    val type: ExerciseType,
    val joint: DepthJoint,
    val start: DepthAngle?,
    val target: DepthAngle?,
    /** What the camera can't judge for this exercise, said plainly next to the sliders. */
    val cantDetect: String,
) {
    /** The smallest gap between start and target, so jitter can never flip a rep. */
    val minGap: Double get() = 25.0

    fun startAt(d: RepDepth): Double? = start?.let { if (d.level == DepthLevel.CUSTOM) it.clamp(d.startDeg ?: it.normal) else it.at(d.level) }
    fun targetAt(d: RepDepth): Double? = target?.let { if (d.level == DepthLevel.CUSTOM) it.clamp(d.targetDeg ?: it.normal) else it.at(d.level) }

    /**
     * A custom pair made safe: each inside its limits, and the target at least [minGap] past the
     * start (the target moves, never the start, so the figure never jumps under your finger).
     */
    fun safe(startDeg: Double?, targetDeg: Double?): Pair<Double?, Double?> {
        val s = startDeg?.let { start?.clamp(it) } ?: start?.normal
        var t = targetDeg?.let { target?.clamp(it) } ?: target?.normal
        if (s != null && t != null && target != null) {
            t = if (target.deeperIsLower) minOf(t, s - minGap) else maxOf(t, s + minGap)
            t = target.clamp(t)
        }
        return s to t
    }
}

object RepDepths {
    val specs: Map<ExerciseType, DepthSpec> = listOf(
        DepthSpec(ExerciseType.PUSH_UP, DepthJoint.ELBOW,
            DepthAngle("Top: elbows straight to", 135.0, 140.0, 150.0, 125.0, 170.0, deeperIsLower = false),
            DepthAngle("Bottom: elbows bent to", 100.0, 90.0, 85.0, 65.0, 115.0, deeperIsLower = true),
            "The camera sees one side, so it can't check your hands' width or a sagging back from the front."),
        DepthSpec(ExerciseType.SQUAT, DepthJoint.KNEE,
            DepthAngle("Standing: knees straight to", 160.0, 160.0, 160.0, 145.0, 175.0, deeperIsLower = false),
            DepthAngle("Bottom: knees bent to", 110.0, 100.0, 90.0, 65.0, 130.0, deeperIsLower = true),
            "It can't see a chair or bench. Sitting is spotted from balance: hips far behind your heels with an upright back, or a long still stop at the bottom. Heels lifting and knee direction aren't checked."),
        DepthSpec(ExerciseType.LUNGE, DepthJoint.KNEE,
            DepthAngle("Standing: knees straight to", 160.0, 160.0, 160.0, 145.0, 175.0, deeperIsLower = false),
            DepthAngle("Bottom: front knee bent to", 110.0, 100.0, 95.0, 70.0, 130.0, deeperIsLower = true),
            "It can't tell if your back knee touched the floor or how far forward your front knee went."),
        DepthSpec(ExerciseType.DIP, DepthJoint.ELBOW,
            DepthAngle("Top: elbows straight to", 145.0, 150.0, 160.0, 130.0, 170.0, deeperIsLower = false),
            DepthAngle("Bottom: elbows bent to", 100.0, 90.0, 80.0, 70.0, 120.0, deeperIsLower = true),
            "It can't see shoulder pain or how far you lean forward."),
        DepthSpec(ExerciseType.SIT_UP, DepthJoint.TORSO,
            DepthAngle("Down: back within", 25.0, 25.0, 25.0, 10.0, 35.0, deeperIsLower = true),
            DepthAngle("Up: back raised to", 55.0, 65.0, 75.0, 40.0, 85.0, deeperIsLower = false),
            "It can't tell if you pull on your neck or hold your feet down."),
        DepthSpec(ExerciseType.GLUTE_BRIDGE, DepthJoint.HIP,
            DepthAngle("Down: hips at", 135.0, 135.0, 135.0, 110.0, 150.0, deeperIsLower = true),
            DepthAngle("Up: hips straight to", 158.0, 165.0, 172.0, 150.0, 178.0, deeperIsLower = false),
            "It can't tell if your lower back arches instead of your hips lifting."),
        DepthSpec(ExerciseType.PULL_UP, DepthJoint.ELBOW,
            DepthAngle("Bottom: elbows straight to", 120.0, 130.0, 145.0, 110.0, 165.0, deeperIsLower = false),
            null,
            "The top is judged by your chin or shoulders reaching the bar, not an angle. It can't see your grip, and with your legs out of frame it can't tell a jump from a pull."),
        DepthSpec(ExerciseType.WALL_SIT, DepthJoint.KNEE,
            null,
            DepthAngle("Knees bent to at least", 115.0, 105.0, 97.0, 85.0, 120.0, deeperIsLower = true),
            "It can't see the wall itself: your back is judged from where your hips and shoulders are."),
        DepthSpec(ExerciseType.DEAD_HANG, DepthJoint.ELBOW,
            null,
            DepthAngle("Arms straight to", 140.0, 150.0, 160.0, 130.0, 170.0, deeperIsLower = false),
            "It can't feel your grip. Your feet are only checked when they're in frame, against where they stood before you grabbed the bar."),
        DepthSpec(ExerciseType.PLANK, DepthJoint.BODY,
            null,
            DepthAngle("Body straight to", 150.0, 160.0, 168.0, 145.0, 175.0, deeperIsLower = false),
            "It can't feel whether your core is braced, only the line from shoulders to ankles."),
    ).associateBy { it.type }

    /** Exercises with only levels (no angles to move): hand height and stance width, or knee lifts. */
    val levelsOnly = setOf(ExerciseType.JUMPING_JACK, ExerciseType.HIGH_KNEES, ExerciseType.MUSCLE_UP)

    /** The depth for [type]: its own choice, else the default level from the old app-wide setting. */
    fun of(type: ExerciseType, s: AppSettings): RepDepth = s.depths[type] ?: RepDepth(DepthLevel.of(s.strictness))

    /**
     * A key for "the same depth": bests and comparisons only line up sets with the same key, so a
     * Relaxed set never beats a Strict best. Hand-logged sets have their own key.
     */
    fun key(s: WorkoutSession): String = when {
        s.byHand -> "hand"
        s.customDepth != null -> "custom:${s.customDepth}"
        else -> (s.strictness ?: Strictness.STANDARD).name + if (s.personalRange) "+range" else ""
    }

    /** The key a new camera set of [type] will get with today's settings. */
    fun keyFor(type: ExerciseType, s: AppSettings): String {
        val d = of(type, s)
        val custom = customText(type, d)
        return if (custom != null) "custom:$custom" else d.level.strictness.name + if (s.ranges[type] != null && PersonalRanges.rules.containsKey(type)) "+range" else ""
    }

    /** "95/160" for a custom depth (target/start, rounded), saved with each set; null otherwise. */
    fun customText(type: ExerciseType, d: RepDepth): String? {
        if (d.level != DepthLevel.CUSTOM) return null
        val spec = specs[type] ?: return null
        val (s, t) = spec.safe(d.startDeg, d.targetDeg)
        return listOfNotNull(t, s).joinToString("/") { it.roundToInt().toString() }
    }

    /** "Normal", "Custom · knee 95°" for chips and history. */
    fun describe(type: ExerciseType, d: RepDepth): String {
        val spec = specs[type]
        if (d.level != DepthLevel.CUSTOM || spec == null) return d.level.label
        val t = spec.targetAt(d) ?: spec.startAt(d)
        return "Custom · ${spec.joint.label.lowercase()} ${t?.roundToInt()}°"
    }
}

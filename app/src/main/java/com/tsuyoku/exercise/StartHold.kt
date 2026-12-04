package com.tsuyoku.exercise

import com.google.mlkit.vision.pose.PoseLandmark
import com.tsuyoku.pushup.BodySide

/**
 * Accepts the start position only once it has been held steadily for [holdMs], then remembers
 * it through brief tracking loss.
 *
 * Why (FIXES.md item 1): the counters used to accept the start after two frames at the
 * exercise's lockout threshold. On a real phone that meant (a) Strict needed a fuller lockout
 * than ML Kit reports from many camera angles, so the start was never seen, (b) one jittery frame
 * restarted it, and (c) a second of tracking loss threw it away. Now:
 * - the start pose is judged by a lenient, safe floor ([StartHold] callers pass `inStart`
 *   from that floor), not the strictness threshold;
 * - it must be held for about a second, with short drops ([graceMs]) ignored and the measured
 *   value staying within [steadyBand] (so moving through the pose doesn't count as holding it);
 * - the median value over the hold is the calibration: callers derive the "back to the start"
 *   threshold from it ([calibrate]) so strictness judges the depth of a rep, not whether this
 *   camera angle can see a textbook lockout;
 * - once accepted, it stays accepted for [rememberMs] after the person was last seen, so
 *   coming back after tracking loss resumes without another hold.
 */
class StartHold(
    val steadyBand: Double,
    val holdMs: Long = 1_000,
    val graceMs: Long = 300,
    val rememberMs: Long = 5_000,
) {
    /** True once the start has been held; stays true through tracking loss up to [rememberMs]. */
    var accepted = false
        private set
    /** Median of the measured value while the start was held, or null before that. */
    var calibration: Double? = null
        private set
    /** 0..1 progress of the current hold (1 once accepted). */
    var progress = 0f
        private set

    private var holdStartMs: Long? = null
    private var lastInMs: Long? = null
    private var lastSeenMs: Long? = null
    private val samples = ArrayList<Double>()

    /**
     * Feed a frame where the person is measurable. [inStart] = in the start pose by the lenient
     * floor; [value] = the signal to calibrate (e.g. elbow angle). Returns true on the single
     * frame the start becomes accepted.
     */
    fun update(inStart: Boolean, value: Double, timestampMs: Long): Boolean {
        expireIfGone(timestampMs)
        lastSeenMs = timestampMs
        if (accepted) return false
        if (inStart) {
            if (holdStartMs == null) restart(timestampMs)
            samples += value
            if (samples.max() - samples.min() > 2 * steadyBand) {
                // Moving through the pose, not holding it: start the hold again from here.
                restart(timestampMs)
                samples += value
            }
            lastInMs = timestampMs
            val held = timestampMs - holdStartMs!!
            progress = (held.toFloat() / holdMs).coerceIn(0f, 1f)
            if (held >= holdMs) {
                accepted = true
                progress = 1f
                calibration = samples.sorted()[samples.size / 2]
                return true
            }
        } else {
            val lastIn = lastInMs
            if (lastIn == null || timestampMs - lastIn > graceMs) {
                holdStartMs = null
                samples.clear()
                progress = 0f
            }
        }
        return false
    }

    /** Feed a frame where the person can't be measured. */
    fun unseen(timestampMs: Long) {
        expireIfGone(timestampMs)
        if (!accepted) {
            val lastIn = lastInMs
            if (lastIn == null || timestampMs - lastIn > graceMs) {
                holdStartMs = null
                samples.clear()
                progress = 0f
            }
        }
    }

    /**
     * Arms without a hold or calibration (the level's own thresholds apply). Used when the
     * camera has already watched the person exercise for a while (auto-detect), so they never
     * stood still for a hold. Tracking loss longer than [rememberMs] still asks for one.
     */
    fun skip() {
        accepted = true
        progress = 1f
    }

    fun reset() {
        accepted = false
        calibration = null
        progress = 0f
        holdStartMs = null
        lastInMs = null
        lastSeenMs = null
        samples.clear()
    }

    private fun expireIfGone(t: Long) {
        val seen = lastSeenMs ?: return
        if (accepted && t - seen > rememberMs) reset()
    }

    private fun restart(t: Long) {
        holdStartMs = t
        samples.clear()
    }

    companion object {
        /**
         * Threshold for "back in the start position" when the start is a high value (e.g. elbow
         * lockout): the strictness level's threshold, lowered to just under this person's own
         * calibrated start when this camera reads less than that, but never below [floor].
         */
        fun calibrateHigh(level: Double, calibration: Double?, tolerance: Double, floor: Double): Double =
            if (calibration == null) level else minOf(level, maxOf(floor, calibration - tolerance))

        /** The mirror of [calibrateHigh] for a start that is a low value (e.g. torso flat on the floor). */
        fun calibrateLow(level: Double, calibration: Double?, tolerance: Double, ceiling: Double): Double =
            if (calibration == null) level else maxOf(level, minOf(ceiling, calibration + tolerance))

        /** Degrees below your own start that still count as back at the start, per strictness. */
        fun toleranceDeg(level: com.tsuyoku.data.Strictness) = when (level) {
            com.tsuyoku.data.Strictness.RELAXED -> 15.0
            com.tsuyoku.data.Strictness.STANDARD -> 10.0
            com.tsuyoku.data.Strictness.STRICT -> 6.0
        }
    }
}

/**
 * Keeps one body side (the one facing the camera) instead of picking the best-scoring side every
 * frame. Per-frame picking flipped between the near and the hidden far limb, whose position ML
 * Kit only guesses, so the smoothed angle mixed two different limbs.
 * Switches when the current side isn't visible, or when the other side has been clearly nearer
 * the camera (smaller z) for [switchFrames] frames in a row.
 */
class SideLock(private val switchFrames: Int = 8, private val depthMargin: Double = 0.25) {
    var side: BodySide? = null
        private set
    private var otherStreak = 0

    /** [visible] says whether a side's joints are usable; [depth] is its mean z (smaller = nearer), [scale] a limb length. */
    fun choose(visible: (BodySide) -> Boolean, depth: (BodySide) -> Double, scale: Double): BodySide? {
        val sides = BodySide.entries.filter(visible)
        if (sides.isEmpty()) return side
        val current = side
        if (current == null || current !in sides) {
            otherStreak = 0
            side = sides.minBy(depth)
            return side
        }
        val other = sides.firstOrNull { it != current }
        otherStreak = if (other != null && depth(current) - depth(other) > depthMargin * maxOf(scale, 10.0)) otherStreak + 1 else 0
        if (otherStreak >= switchFrames) { side = other; otherStreak = 0 }
        return side
    }

    fun reset() { side = null; otherStreak = 0 }
}

/** Plain-words framing checks: which body parts are missing or cut off by the picture edge. */
object FrameCheck {
    private val names = mapOf(
        PoseLandmark.NOSE to "head",
        PoseLandmark.LEFT_SHOULDER to "shoulders", PoseLandmark.RIGHT_SHOULDER to "shoulders",
        PoseLandmark.LEFT_ELBOW to "elbows", PoseLandmark.RIGHT_ELBOW to "elbows",
        PoseLandmark.LEFT_WRIST to "hands", PoseLandmark.RIGHT_WRIST to "hands",
        PoseLandmark.LEFT_HIP to "hips", PoseLandmark.RIGHT_HIP to "hips",
        PoseLandmark.LEFT_KNEE to "knees", PoseLandmark.RIGHT_KNEE to "knees",
        PoseLandmark.LEFT_ANKLE to "feet", PoseLandmark.RIGHT_ANKLE to "feet",
    )

    /**
     * [alternatives]: joint sets, any one of which is enough (e.g. the left arm or the right arm).
     * Returns null when one set is fully in frame, else a message naming what's missing in the
     * most complete set and what to do about it.
     */
    fun describe(frame: PoseFrame, alternatives: List<List<Int>>, minLikelihood: Float): String? {
        val p = frame.keypoints
        if (p.isEmpty()) return "No one in view. Step into the picture"
        val edge = 0.02f * maxOf(frame.imageWidth, frame.imageHeight)
        fun bad(id: Int): Boolean {
            val k = p[id] ?: return true
            if (k.likelihood < minLikelihood) return true
            if (frame.imageWidth <= 0 || frame.imageHeight <= 0) return false
            return k.x < edge || k.y < edge || k.x > frame.imageWidth - edge || k.y > frame.imageHeight - edge
        }
        val best = alternatives.minByOrNull { set -> set.count(::bad) } ?: return null
        val missing = best.filter(::bad).mapNotNull { names[it] }.distinct()
        if (missing.isEmpty()) return null
        val list = when (missing.size) {
            1 -> missing[0]
            else -> missing.dropLast(1).joinToString(", ") + " and " + missing.last()
        }
        val verb = if (missing.size == 1 && missing[0] == "head") "is" else "are"
        val fix = when {
            missing.any { it == "feet" || it == "knees" } && missing.any { it == "head" || it == "shoulders" || it == "hands" } ->
                "Move the phone further away"
            missing.any { it == "feet" || it == "knees" } -> "Move the phone back or tilt it down"
            missing.any { it == "head" || it == "hands" } -> "Move the phone back or tilt it up"
            else -> "Move the phone so your whole body fits"
        }
        return "Your $list $verb out of frame. $fix"
    }

    fun arm(side: BodySide) = listOf(
        if (side == BodySide.LEFT) PoseLandmark.LEFT_SHOULDER else PoseLandmark.RIGHT_SHOULDER,
        if (side == BodySide.LEFT) PoseLandmark.LEFT_ELBOW else PoseLandmark.RIGHT_ELBOW,
        if (side == BodySide.LEFT) PoseLandmark.LEFT_WRIST else PoseLandmark.RIGHT_WRIST,
    )

    fun leg(side: BodySide) = listOf(
        if (side == BodySide.LEFT) PoseLandmark.LEFT_HIP else PoseLandmark.RIGHT_HIP,
        if (side == BodySide.LEFT) PoseLandmark.LEFT_KNEE else PoseLandmark.RIGHT_KNEE,
        if (side == BodySide.LEFT) PoseLandmark.LEFT_ANKLE else PoseLandmark.RIGHT_ANKLE,
    )

    fun bothSides(f: (BodySide) -> List<Int>) = BodySide.entries.map(f)
}

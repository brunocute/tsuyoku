package com.tsuyoku.pushup

import com.google.mlkit.vision.pose.PoseLandmark
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * A landmark in upright-image pixel coordinates.
 *
 * [likelihood] is ML Kit's in-frame likelihood: whether the joint is inside the image, NOT
 * whether it is visible. An arm hidden behind the body still scores high.
 * [z] is ML Kit's relative depth, roughly in pixel units; smaller means closer to the camera.
 */
data class Keypoint(val x: Float, val y: Float, val likelihood: Float, val z: Float = 0f)

enum class BodySide { LEFT, RIGHT }

/** Landmark ids used by the counter (compile-time constants copied from ML Kit). */
object Landmarks {
    const val LEFT_SHOULDER = PoseLandmark.LEFT_SHOULDER
    const val RIGHT_SHOULDER = PoseLandmark.RIGHT_SHOULDER
    const val LEFT_ELBOW = PoseLandmark.LEFT_ELBOW
    const val RIGHT_ELBOW = PoseLandmark.RIGHT_ELBOW
    const val LEFT_WRIST = PoseLandmark.LEFT_WRIST
    const val RIGHT_WRIST = PoseLandmark.RIGHT_WRIST
    const val LEFT_HIP = PoseLandmark.LEFT_HIP
    const val RIGHT_HIP = PoseLandmark.RIGHT_HIP
    const val LEFT_KNEE = PoseLandmark.LEFT_KNEE
    const val RIGHT_KNEE = PoseLandmark.RIGHT_KNEE
    const val LEFT_ANKLE = PoseLandmark.LEFT_ANKLE
    const val RIGHT_ANKLE = PoseLandmark.RIGHT_ANKLE

    fun shoulder(side: BodySide) = if (side == BodySide.LEFT) LEFT_SHOULDER else RIGHT_SHOULDER
    fun elbow(side: BodySide) = if (side == BodySide.LEFT) LEFT_ELBOW else RIGHT_ELBOW
    fun wrist(side: BodySide) = if (side == BodySide.LEFT) LEFT_WRIST else RIGHT_WRIST
    fun hip(side: BodySide) = if (side == BodySide.LEFT) LEFT_HIP else RIGHT_HIP
    fun knee(side: BodySide) = if (side == BodySide.LEFT) LEFT_KNEE else RIGHT_KNEE
    fun ankle(side: BodySide) = if (side == BodySide.LEFT) LEFT_ANKLE else RIGHT_ANKLE
}

/**
 * Interior angle at [vertex] formed by [a]-[vertex]-[c], in degrees (0..180).
 * Returns null when either limb segment is degenerate. Uses 2D image coordinates:
 * from a side view the elbow bends in the image plane, and ML Kit's z is too noisy to help.
 */
fun angleDegrees(a: Keypoint, vertex: Keypoint, c: Keypoint): Double? {
    val v1x = (a.x - vertex.x).toDouble()
    val v1y = (a.y - vertex.y).toDouble()
    val v2x = (c.x - vertex.x).toDouble()
    val v2y = (c.y - vertex.y).toDouble()
    if (hypot(v1x, v1y) < 1e-3 || hypot(v2x, v2y) < 1e-3) return null
    val dot = v1x * v2x + v1y * v2y
    val cross = v1x * v2y - v1y * v2x
    return Math.toDegrees(atan2(abs(cross), dot))
}

/** How far the shoulder→hip line is from horizontal, in degrees (0 = flat, 90 = upright). */
fun torsoTiltDegrees(shoulder: Keypoint, hip: Keypoint): Double? {
    val dx = abs(hip.x - shoulder.x).toDouble()
    val dy = abs(hip.y - shoulder.y).toDouble()
    if (hypot(dx, dy) < 1e-3) return null
    return Math.toDegrees(atan2(dy, dx))
}

data class ArmReading(val side: BodySide, val elbowAngleDeg: Double, val confidence: Float)

data class FrameFeatures(
    /** The arm facing the camera, or null if neither arm is reliably visible. */
    val arm: ArmReading?,
    /** Torso tilt from horizontal, or null if shoulder/hip aren't visible. */
    val torsoTiltDeg: Double?,
    /** True when the body looks like a push-up position rather than standing/kneeling. */
    val bodyHorizontal: Boolean?,
)

/**
 * Turns raw landmarks into the features the counter needs.
 *
 * From a side view, one arm faces the camera and the other is hidden behind the body, where
 * ML Kit only guesses its position. In-frame likelihood can't tell them apart (both arms are
 * "in frame"), so we track the arm that ML Kit places nearer the camera (smaller z), and only
 * switch when the other arm is clearly nearer, so the angle doesn't flip between arms.
 */
class PushUpFeatureExtractor(
    private val minLikelihood: Float = 0.5f,
    /** Switch arms only when the other arm is nearer by this fraction of the upper-arm length. */
    private val sideSwitchDepthFraction: Double = 0.25,
    private val maxTorsoTiltDeg: Double = 60.0,
) {
    private var currentSide: BodySide? = null

    fun reset() {
        currentSide = null
    }

    fun extract(points: Map<Int, Keypoint>): FrameFeatures {
        val side = chooseSide(points)
        // Keep the last arm through frames where neither arm is reliable, so one blurred frame
        // doesn't throw away the switch hysteresis and let the hidden arm take over.
        if (side != null) currentSide = side

        val arm = side?.let {
            val shoulder = points.getValue(Landmarks.shoulder(it))
            val elbow = points.getValue(Landmarks.elbow(it))
            val wrist = points.getValue(Landmarks.wrist(it))
            angleDegrees(shoulder, elbow, wrist)?.let { angle ->
                ArmReading(it, angle, armScore(points, it))
            }
        }

        // Prefer the torso on the tracked side, fall back to the other side.
        val sides = listOfNotNull(side, side?.opposite()).ifEmpty { BodySide.entries }
        // Shoulder→hip first. When the hips are hidden (close to the phone, or cut off by the
        // picture edge), the shoulder→knee or shoulder→ankle line tells push-up position from
        // standing just as well, so the start isn't blocked by a hidden hip.
        fun ok(id: Int) = points[id]?.takeIf { it.likelihood >= minLikelihood }
        val tilt = listOf(Landmarks::hip, Landmarks::knee, Landmarks::ankle).firstNotNullOfOrNull { lower ->
            sides.firstNotNullOfOrNull { s ->
                val shoulder = ok(Landmarks.shoulder(s))
                val other = ok(lower(s))
                if (shoulder != null && other != null) torsoTiltDegrees(shoulder, other) else null
            }
        }

        return FrameFeatures(arm, tilt, tilt?.let { it <= maxTorsoTiltDeg })
    }

    private fun chooseSide(points: Map<Int, Keypoint>): BodySide? {
        val leftInFrame = armScore(points, BodySide.LEFT) >= minLikelihood
        val rightInFrame = armScore(points, BodySide.RIGHT) >= minLikelihood
        if (!leftInFrame && !rightInFrame) return null
        if (leftInFrame != rightInFrame) return if (leftInFrame) BodySide.LEFT else BodySide.RIGHT

        val leftDepth = armDepth(points, BodySide.LEFT)
        val rightDepth = armDepth(points, BodySide.RIGHT)
        val nearer = if (leftDepth <= rightDepth) BodySide.LEFT else BodySide.RIGHT
        val current = currentSide ?: return nearer
        if (nearer == current) return current

        val margin = sideSwitchDepthFraction * maxOf(upperArmLength(points, current), 10.0)
        return if (abs(leftDepth - rightDepth) > margin) nearer else current
    }

    /** Mean depth of the arm's joints; smaller is nearer the camera. */
    private fun armDepth(points: Map<Int, Keypoint>, side: BodySide): Double =
        listOf(Landmarks.shoulder(side), Landmarks.elbow(side), Landmarks.wrist(side))
            .map { points.getValue(it).z.toDouble() }
            .average()

    private fun upperArmLength(points: Map<Int, Keypoint>, side: BodySide): Double {
        val s = points.getValue(Landmarks.shoulder(side))
        val e = points.getValue(Landmarks.elbow(side))
        return hypot((s.x - e.x).toDouble(), (s.y - e.y).toDouble())
    }

    /** An arm is only as trustworthy as its least-visible joint. */
    private fun armScore(points: Map<Int, Keypoint>, side: BodySide): Float {
        val s = points[Landmarks.shoulder(side)] ?: return 0f
        val e = points[Landmarks.elbow(side)] ?: return 0f
        val w = points[Landmarks.wrist(side)] ?: return 0f
        return minOf(s.likelihood, e.likelihood, w.likelihood)
    }

    private fun BodySide.opposite() = if (this == BodySide.LEFT) BodySide.RIGHT else BodySide.LEFT
}

/**
 * Debounces the "in push-up position" check over time.
 *
 * On a real phone the torso landmarks glitch for a few frames at the bottom of a rep (tilt
 * jumps to 50-60 deg) and the hips drop out of frame when you're close. Gating each frame
 * individually threw away exactly the deepest frames, so reps were rejected as too shallow.
 * Once in position, it now takes a sustained upright reading, or hips missing for a while,
 * to count as having left the position.
 */
class PostureGate(
    private val leaveAfterUprightMs: Long = 700,
    private val leaveAfterUnknownMs: Long = 3_000,
) {
    var inPosition: Boolean = false
        private set
    private var lastHorizontalMs: Long? = null

    fun update(bodyHorizontal: Boolean?, timestampMs: Long): Boolean {
        val sinceHorizontal = lastHorizontalMs?.let { timestampMs - it } ?: Long.MAX_VALUE
        when (bodyHorizontal) {
            true -> {
                inPosition = true
                lastHorizontalMs = timestampMs
            }
            false -> if (sinceHorizontal > leaveAfterUprightMs) inPosition = false
            null -> if (sinceHorizontal > leaveAfterUnknownMs) inPosition = false
        }
        return inPosition
    }

    fun reset() {
        inPosition = false
        lastHorizontalMs = null
    }
}

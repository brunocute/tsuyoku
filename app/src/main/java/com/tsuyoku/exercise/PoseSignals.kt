package com.tsuyoku.exercise

import com.google.mlkit.vision.pose.PoseLandmark
import com.tsuyoku.pushup.BodySide
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import com.tsuyoku.pushup.angleDegrees
import kotlin.math.hypot

/** Front-view helpers shared by the bar exercises. Image y grows downwards. */
object PoseSignals {
    const val NOSE = PoseLandmark.NOSE

    private fun Map<Int, Keypoint>.visible(id: Int, minLikelihood: Float) =
        this[id]?.takeIf { it.likelihood >= minLikelihood }

    /** Elbow angle of one arm, or null if any of its joints isn't reliably in frame. */
    fun elbowAngle(points: Map<Int, Keypoint>, side: BodySide, minLikelihood: Float): Double? {
        val s = points.visible(Landmarks.shoulder(side), minLikelihood) ?: return null
        val e = points.visible(Landmarks.elbow(side), minLikelihood) ?: return null
        val w = points.visible(Landmarks.wrist(side), minLikelihood) ?: return null
        return angleDegrees(s, e, w)
    }

    /** Mean elbow angle over the arms that are visible (front view usually sees both). */
    fun meanElbowAngle(points: Map<Int, Keypoint>, minLikelihood: Float): Double? =
        BodySide.entries.mapNotNull { elbowAngle(points, it, minLikelihood) }.takeIf { it.isNotEmpty() }?.average()

    fun meanY(points: Map<Int, Keypoint>, ids: List<Int>, minLikelihood: Float): Double? =
        ids.mapNotNull { points.visible(it, minLikelihood)?.y?.toDouble() }.takeIf { it.isNotEmpty() }?.average()

    fun wristY(points: Map<Int, Keypoint>, minLikelihood: Float) =
        meanY(points, listOf(Landmarks.LEFT_WRIST, Landmarks.RIGHT_WRIST), minLikelihood)

    fun shoulderY(points: Map<Int, Keypoint>, minLikelihood: Float) =
        meanY(points, listOf(Landmarks.LEFT_SHOULDER, Landmarks.RIGHT_SHOULDER), minLikelihood)

    /**
     * Body-size yardstick so thresholds don't depend on distance from the camera: shoulder
     * width from the front, falling back to upper-arm length from the side.
     */
    fun bodyScale(points: Map<Int, Keypoint>, minLikelihood: Float): Double? {
        val ls = points.visible(Landmarks.LEFT_SHOULDER, minLikelihood)
        val rs = points.visible(Landmarks.RIGHT_SHOULDER, minLikelihood)
        val width = if (ls != null && rs != null) hypot((ls.x - rs.x).toDouble(), (ls.y - rs.y).toDouble()) else 0.0
        val upperArm = BodySide.entries.mapNotNull { side ->
            val s = points.visible(Landmarks.shoulder(side), minLikelihood) ?: return@mapNotNull null
            val e = points.visible(Landmarks.elbow(side), minLikelihood) ?: return@mapNotNull null
            hypot((s.x - e.x).toDouble(), (s.y - e.y).toDouble())
        }.maxOrNull() ?: 0.0
        return maxOf(width, upperArm).takeIf { it > 1.0 }
    }

    val bothArms: List<List<Int>> = BodySide.entries.map {
        listOf(Landmarks.shoulder(it), Landmarks.elbow(it), Landmarks.wrist(it))
    }
}

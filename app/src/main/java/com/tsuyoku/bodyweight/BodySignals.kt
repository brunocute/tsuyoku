package com.tsuyoku.bodyweight

import com.tsuyoku.pushup.BodySide
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import com.tsuyoku.pushup.angleDegrees
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Side-view body angles for the bodyweight counters. Image y grows downwards. */
object BodySignals {
    private fun Map<Int, Keypoint>.v(id: Int, lk: Float) = this[id]?.takeIf { it.likelihood >= lk }

    /** The side whose hip, knee and ankle are most confidently visible (the one facing the camera). */
    fun legSide(p: Map<Int, Keypoint>, lk: Float): BodySide? = BodySide.entries
        .filter { p.v(Landmarks.hip(it), lk) != null && p.v(Landmarks.knee(it), lk) != null && p.v(Landmarks.ankle(it), lk) != null }
        .maxByOrNull { s -> listOf(Landmarks.hip(s), Landmarks.knee(s), Landmarks.ankle(s)).sumOf { (p[it]?.likelihood ?: 0f).toDouble() } }

    /**
     * The leg side facing the camera, kept steady by [lock] (see [com.tsuyoku.exercise.SideLock]):
     * the hidden far leg is only ML Kit's guess, so it must not take over for single frames.
     */
    fun lockedLegSide(lock: com.tsuyoku.exercise.SideLock, p: Map<Int, Keypoint>, lk: Float): BodySide? = lock.choose(
        visible = { s -> p.v(Landmarks.hip(s), lk) != null && p.v(Landmarks.knee(s), lk) != null && p.v(Landmarks.ankle(s), lk) != null },
        depth = { s -> leg(s).map { (p[it]?.z ?: 0f).toDouble() }.average() },
        scale = thigh(p, BodySide.LEFT, lk) ?: thigh(p, BodySide.RIGHT, lk) ?: 0.0,
    )

    /** The arm side facing the camera, kept steady by [lock]. */
    fun lockedArmSide(lock: com.tsuyoku.exercise.SideLock, p: Map<Int, Keypoint>, lk: Float): BodySide? = lock.choose(
        visible = { s -> elbow(p, s, lk) != null },
        depth = { s -> arm(s).map { (p[it]?.z ?: 0f).toDouble() }.average() },
        scale = upperArm(p, BodySide.LEFT, lk) ?: upperArm(p, BodySide.RIGHT, lk) ?: 0.0,
    )

    /** The side whose shoulder, hip and ankle line faces the camera, kept steady by [lock]. */
    fun lockedLineSide(lock: com.tsuyoku.exercise.SideLock, p: Map<Int, Keypoint>, lk: Float): BodySide? = lock.choose(
        visible = { s -> bodyLine(p, s, lk) != null },
        depth = { s -> line(s).map { (p[it]?.z ?: 0f).toDouble() }.average() },
        scale = thigh(p, BodySide.LEFT, lk) ?: thigh(p, BodySide.RIGHT, lk) ?: 0.0,
    )

    /** Hip-knee-ankle angle (180 = straight leg). */
    fun knee(p: Map<Int, Keypoint>, side: BodySide, lk: Float): Double? {
        val h = p.v(Landmarks.hip(side), lk) ?: return null
        val k = p.v(Landmarks.knee(side), lk) ?: return null
        val a = p.v(Landmarks.ankle(side), lk) ?: return null
        return angleDegrees(h, k, a)
    }

    fun elbow(p: Map<Int, Keypoint>, side: BodySide, lk: Float): Double? {
        val s = p.v(Landmarks.shoulder(side), lk) ?: return null
        val e = p.v(Landmarks.elbow(side), lk) ?: return null
        val w = p.v(Landmarks.wrist(side), lk) ?: return null
        return angleDegrees(s, e, w)
    }

    /** Shoulder-hip-ankle angle (180 = body in a straight line). */
    fun bodyLine(p: Map<Int, Keypoint>, side: BodySide, lk: Float): Double? {
        val s = p.v(Landmarks.shoulder(side), lk) ?: return null
        val h = p.v(Landmarks.hip(side), lk) ?: return null
        val a = p.v(Landmarks.ankle(side), lk) ?: return null
        return angleDegrees(s, h, a)
    }

    /** Angle of the hip→shoulder line above horizontal: 0 = lying flat, 90 = sitting or standing upright. */
    fun torsoRaise(p: Map<Int, Keypoint>, side: BodySide, lk: Float): Double? {
        val s = p.v(Landmarks.shoulder(side), lk) ?: return null
        val h = p.v(Landmarks.hip(side), lk) ?: return null
        return Math.toDegrees(atan2((h.y - s.y).toDouble(), abs((s.x - h.x).toDouble())))
    }

    /** Angle of the shoulder→ankle line from horizontal (0 = level). */
    fun bodyTilt(p: Map<Int, Keypoint>, side: BodySide, lk: Float): Double? {
        val s = p.v(Landmarks.shoulder(side), lk) ?: return null
        val a = p.v(Landmarks.ankle(side), lk) ?: return null
        return Math.toDegrees(atan2(abs((a.y - s.y).toDouble()), abs((a.x - s.x).toDouble())))
    }

    /** Thigh length (hip to knee), a yardstick for leg exercises. */
    fun thigh(p: Map<Int, Keypoint>, side: BodySide, lk: Float): Double? {
        val h = p.v(Landmarks.hip(side), lk) ?: return null
        val k = p.v(Landmarks.knee(side), lk) ?: return null
        return hypot((h.x - k.x).toDouble(), (h.y - k.y).toDouble()).takeIf { it > 1.0 }
    }

    /** Upper-arm length, a yardstick for arm exercises. */
    fun upperArm(p: Map<Int, Keypoint>, side: BodySide, lk: Float): Double? {
        val s = p.v(Landmarks.shoulder(side), lk) ?: return null
        val e = p.v(Landmarks.elbow(side), lk) ?: return null
        return hypot((s.x - e.x).toDouble(), (s.y - e.y).toDouble()).takeIf { it > 1.0 }
    }

    fun y(p: Map<Int, Keypoint>, id: Int, lk: Float): Double? = p.v(id, lk)?.y?.toDouble()
    fun x(p: Map<Int, Keypoint>, id: Int, lk: Float): Double? = p.v(id, lk)?.x?.toDouble()

    fun arm(side: BodySide) = listOf(Landmarks.shoulder(side), Landmarks.elbow(side), Landmarks.wrist(side))
    fun leg(side: BodySide) = listOf(Landmarks.hip(side), Landmarks.knee(side), Landmarks.ankle(side))
    fun line(side: BodySide) = listOf(Landmarks.shoulder(side), Landmarks.hip(side), Landmarks.ankle(side))
}

package com.tsuyoku.bodyweight

import com.tsuyoku.data.Strictness
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseModel
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import com.tsuyoku.pushup.angleDegrees
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MoreTrackersTest {
    private fun kp(x: Double, y: Double) = Keypoint(x.toFloat(), y.toFloat(), 0.95f)

    private class Run(val tracker: ExerciseTracker) {
        var t = 0L
        val events = mutableListOf<TrackerEvent>()
        fun feed(p: Map<Int, Keypoint>, n: Int = 1) = repeat(n) {
            tracker.onFrame(PoseFrame(800, 800, p, t, PoseModel.ACCURATE, null)).event?.let(events::add); t += 33
        }
        fun reps(n: Int, frames: Int = 12, pose: (Double) -> Map<Int, Keypoint>) {
            feed(pose(0.0), 40)
            repeat(n) {
                for (i in 1..frames) feed(pose((1 - cos(PI * i / frames)) / 2)); feed(pose(1.0), 3)
                for (i in 1..frames) feed(pose(1 - (1 - cos(PI * i / frames)) / 2)); feed(pose(0.0), 4)
            }
        }
    }

    // ---- Jumping jacks: f 0 = closed, 1 = open; hands reach [hands] widths above the shoulders, feet [feet] widths apart ----
    private fun jack(f: Double, hands: Double = 1.0, feet: Double = 2.0): Map<Int, Keypoint> {
        val wy = 420.0 + (300.0 - hands * 100 - 420.0) * f
        val spread = 40.0 + (feet * 100 - 40.0) * f
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(350.0, 300.0), Landmarks.RIGHT_SHOULDER to kp(450.0, 300.0),
            Landmarks.LEFT_ELBOW to kp(320.0 - 60 * f, 360.0 - 120 * f), Landmarks.RIGHT_ELBOW to kp(480.0 + 60 * f, 360.0 - 120 * f),
            Landmarks.LEFT_WRIST to kp(330.0 - 80 * f, wy), Landmarks.RIGHT_WRIST to kp(470.0 + 80 * f, wy),
            Landmarks.LEFT_HIP to kp(370.0, 450.0), Landmarks.RIGHT_HIP to kp(430.0, 450.0),
            Landmarks.LEFT_KNEE to kp(400.0 - spread / 3, 550.0), Landmarks.RIGHT_KNEE to kp(400.0 + spread / 3, 550.0),
            Landmarks.LEFT_ANKLE to kp(400.0 - spread / 2, 650.0), Landmarks.RIGHT_ANKLE to kp(400.0 + spread / 2, 650.0),
        )
    }

    @Test
    fun jumpingJacksCountPerLevelAndArmsOnlyDont() {
        fun jacks(level: Strictness, hands: Double, feet: Double) = Run(JumpingJackTracker(JumpingJackConfig.forLevel(level))).also { it.reps(4) { f -> jack(f, hands, feet) } }.tracker.count
        assertEquals(listOf(4, 4, 4), Strictness.entries.map { jacks(it, 1.2, 2.0) })
        assertEquals(listOf(4, 0, 0), Strictness.entries.map { jacks(it, 0.4, 1.4) })
        val armsOnly = Run(JumpingJackTracker()).also { it.reps(4) { f -> jack(f, 1.2, 0.3) } }
        assertEquals(0, armsOnly.tracker.count)
        assertTrue(armsOnly.events.any { it is TrackerEvent.Feedback && it.message.contains("feet wider") })
        assertEquals(0, Run(JumpingJackTracker()).also { it.feed(jack(0.0), 300) }.tracker.count)
    }

    // ---- Glute bridges: hip angle a (shoulder-hip-knee) while lying ----
    private fun bridgePose(hipY: Double, standing: Boolean = false): Map<Int, Keypoint> =
        if (standing) mapOf(
            Landmarks.LEFT_SHOULDER to kp(400.0, 200.0), Landmarks.LEFT_HIP to kp(400.0, 350.0),
            Landmarks.LEFT_KNEE to kp(420.0, 450.0), Landmarks.LEFT_ANKLE to kp(400.0, 550.0),
        ) else mapOf(
            Landmarks.LEFT_SHOULDER to kp(200.0, 700.0), Landmarks.LEFT_HIP to kp(330.0, hipY),
            Landmarks.LEFT_KNEE to kp(450.0, 580.0), Landmarks.LEFT_ANKLE to kp(520.0, 700.0),
        )

    /** Hip height that gives hip angle [a] (binary search; lower hips = smaller angle, 638 ≈ 180°). */
    private fun hipYFor(a: Double): Double {
        var lo = 638.0; var hi = 800.0
        repeat(40) {
            val mid = (lo + hi) / 2
            val p = bridgePose(mid)
            val ang = angleDegrees(p[Landmarks.LEFT_SHOULDER]!!, p[Landmarks.LEFT_HIP]!!, p[Landmarks.LEFT_KNEE]!!)!!
            if (ang > a) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    @Test
    fun gluteBridgesHeightPerLevel() {
        val down = hipYFor(130.0)
        fun bridges(level: Strictness, top: Double): Int {
            val up = hipYFor(top)
            return Run(GluteBridgeTracker(GluteBridgeConfig.forLevel(level))).also { it.reps(3) { f -> bridgePose(down + (up - down) * f) } }.tracker.count
        }
        // From a 130° start, a big enough lift counts even below the fixed top (155° standard, 162° strict).
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { bridges(it, 161.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { bridges(it, 168.0) })
        assertEquals(listOf(0, 0, 0), Strictness.entries.map { bridges(it, 145.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { bridges(it, 176.0) })
    }

    @Test
    fun halfBridgesAndStandingDontCount() {
        val down = hipYFor(130.0); val half = hipYFor(150.0)
        val r = Run(GluteBridgeTracker()).also { it.reps(3) { f -> bridgePose(down + (half - down) * f) } }
        assertEquals(0, r.tracker.count)
        assertTrue(r.events.any { it is TrackerEvent.Feedback && it.rejected })
        assertEquals(0, Run(GluteBridgeTracker()).also { it.feed(bridgePose(0.0, standing = true), 200) }.tracker.count)
    }

    // ---- Wall sit: knee angle k, upright torso ----
    private fun sit(k: Double, leaning: Boolean = false): Map<Int, Keypoint> {
        val knee = 300.0 to 600.0
        val hip = knee.first - 100 * sin((180 - k) * PI / 180) to knee.second - 100 * cos((180 - k) * PI / 180)
        val shoulder = if (leaning) hip.first + 100 to hip.second - 60 else hip.first to hip.second - 120
        return mapOf(
            Landmarks.LEFT_HIP to kp(hip.first, hip.second), Landmarks.LEFT_KNEE to kp(knee.first, knee.second),
            Landmarks.LEFT_ANKLE to kp(300.0, 700.0), Landmarks.LEFT_SHOULDER to kp(shoulder.first, shoulder.second),
        )
    }

    @Test
    fun wallSitTimesOnlyTheHold() {
        val r = Run(WallSitTracker())
        r.feed(sit(170.0), 90)       // standing 3 s: no time
        r.feed(sit(92.0), 30 * 15)   // 15 s in position
        r.feed(sit(130.0), 30 * 5)   // too high: paused
        r.feed(sit(92.0), 30 * 5)
        assertEquals(20.0, r.tracker.count.toDouble(), 1.0)
        assertTrue(r.events.any { it is TrackerEvent.Feedback && it.message.contains("Slide lower") })
        assertEquals(0, Run(WallSitTracker()).also { it.feed(sit(92.0, leaning = true), 300) }.tracker.count)
    }

    /** Mirrors a pose left-right (facing the other way) and rotates it by [tiltDeg] (phone tilted). */
    private fun turn(p: Map<Int, Keypoint>, mirror: Boolean, tiltDeg: Double = 0.0): Map<Int, Keypoint> = p.mapValues { (_, k) ->
        val x0 = if (mirror) 800.0 - k.x else k.x.toDouble()
        val a = tiltDeg * PI / 180
        val dx = x0 - 400; val dy = k.y - 400.0
        kp(400 + dx * cos(a) - dy * sin(a), 400 + dx * sin(a) + dy * cos(a))
    }

    /** A free squat hold: shins lean forward so the hips sit over the feet, torso upright or leaning. */
    private fun freeSquat(torsoForward: Boolean): Map<Int, Keypoint> {
        val ankle = 300.0 to 700.0
        val knee = 345.0 to 610.0 // shin leaning forward
        val hip = 250.0 to 600.0  // thigh level, hip only ~0.5 thigh behind the heel
        val shoulder = if (torsoForward) 320.0 to 500.0 else 255.0 to 480.0
        return mapOf(
            Landmarks.LEFT_HIP to kp(hip.first, hip.second), Landmarks.LEFT_KNEE to kp(knee.first, knee.second),
            Landmarks.LEFT_ANKLE to kp(ankle.first, ankle.second), Landmarks.LEFT_SHOULDER to kp(shoulder.first, shoulder.second),
        )
    }

    @Test
    fun wallSitNeedsTheWallBehind() {
        // Real wall sit, facing either way and with the phone tilted 6°: times.
        for (mirror in listOf(false, true)) for (tilt in listOf(0.0, 6.0, -6.0)) {
            val r = Run(WallSitTracker()).also { it.feed(turn(sit(92.0), mirror, tilt), 30 * 12) }
            assertTrue("mirror=$mirror tilt=$tilt count=${r.tracker.count}", r.tracker.count in 10..13)
        }
        // A free squat hold (upright or leaning forward to balance) never times.
        for (fwd in listOf(false, true)) for (mirror in listOf(false, true)) {
            assertEquals(0, Run(WallSitTracker()).also { it.feed(turn(freeSquat(fwd), mirror), 30 * 10) }.tracker.count)
        }
        // Leaning forward off the wall, sliding too high, then back: pauses and resumes.
        val r = Run(WallSitTracker())
        r.feed(sit(92.0), 30 * 10)
        r.feed(sit(92.0, leaning = true), 30 * 4)
        r.feed(sit(150.0), 30 * 4)
        r.feed(sit(92.0), 30 * 6)
        assertTrue("${r.tracker.count}", r.tracker.count in 13..16)
    }

    @Test
    fun wallSitPausesWhenSteppingAwayAndRelearns() {
        val r = Run(WallSitTracker())
        r.feed(sit(92.0), 30 * 8)
        val before = r.tracker.count
        // Stepping away: the whole body shifts 0.6 thigh lengths forward.
        val away = sit(92.0).mapValues { (_, k) -> kp(k.x + 60.0, k.y.toDouble()) }
        r.feed(away, 15)
        assertTrue(r.events.any { it is TrackerEvent.Feedback && it.message.contains("Back on the wall") })
        val paused = r.tracker.count
        assertTrue(paused <= before + 1)
        // Settled in the new place: a fresh 1 s hold, then it times again from there.
        r.feed(away, 30 * 6)
        assertTrue("${r.tracker.count}", r.tracker.count >= paused + 5)
    }

    @Test
    fun wallSitDepthPerLevel() {
        fun held(level: Strictness) = Run(WallSitTracker(WallSitConfig.forLevel(level))).also { it.feed(sit(110.0), 30 * 10) }.tracker.count
        val r = Strictness.entries.map { held(it) }
        assertTrue("$r", r[0] >= 9 && r[1] == 0 && r[2] == 0)
    }

    // ---- High knees: left/right knee lifted to [lift] thigh lengths below the hip ----
    private fun knees(leftLift: Double, rightLift: Double, bent: Boolean = false): Map<Int, Keypoint> {
        val sy = if (bent) 420.0 else 250.0
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(350.0, sy), Landmarks.RIGHT_SHOULDER to kp(450.0, sy),
            Landmarks.LEFT_HIP to kp(380.0, 400.0), Landmarks.RIGHT_HIP to kp(420.0, 400.0),
            Landmarks.LEFT_KNEE to kp(380.0 + (1 - leftLift) * 40, 400.0 + 100 * leftLift), Landmarks.RIGHT_KNEE to kp(420.0 + (1 - rightLift) * 40, 400.0 + 100 * rightLift),
            Landmarks.LEFT_ANKLE to kp(380.0, 600.0 - (1 - leftLift) * 100), Landmarks.RIGHT_ANKLE to kp(420.0, 600.0 - (1 - rightLift) * 100),
        )
    }

    private fun highKnees(level: Strictness, lift: Double, lifts: Int = 6): Int {
        val r = Run(HighKneesTracker(HighKneesConfig.forLevel(level)))
        r.feed(knees(1.0, 1.0), 40)
        repeat(lifts) { i ->
            for (s in 1..6) { val v = 1 - (1 - lift) * s / 6; r.feed(if (i % 2 == 0) knees(v, 1.0) else knees(1.0, v)) }
            r.feed(if (i % 2 == 0) knees(lift, 1.0) else knees(1.0, lift)) // the top lasts at least two frames
            for (s in 1..6) { val v = lift + (1 - lift) * s / 6; r.feed(if (i % 2 == 0) knees(v, 1.0) else knees(1.0, v)) }
        }
        return r.tracker.count
    }

    @Test
    fun highKneesCountEachLiftPerLevel() {
        assertEquals(listOf(6, 6, 6), Strictness.entries.map { highKnees(it, -0.1) })
        assertEquals(listOf(6, 0, 0), Strictness.entries.map { highKnees(it, 0.3) })
        assertEquals(0, highKnees(Strictness.RELAXED, 0.8)) // marching, not high knees
    }

    @Test
    fun highKneesNeedUprightAndIdleCountsNothing() {
        val r = Run(HighKneesTracker())
        repeat(6) { r.feed(knees(-0.1, 1.0, bent = true), 6); r.feed(knees(1.0, 1.0, bent = true), 6) }
        r.feed(knees(1.0, 1.0), 300)
        assertEquals(0, r.tracker.count)
    }
}

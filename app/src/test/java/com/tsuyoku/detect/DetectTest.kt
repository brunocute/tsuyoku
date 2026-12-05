package com.tsuyoku.detect

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Strictness
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseModel
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class DetectTest {
    private fun kp(x: Double, y: Double) = Keypoint(x.toFloat(), y.toFloat(), 0.95f)
    private fun rad(d: Double) = d * PI / 180

    /** Frames at 30 fps for [seconds], pose given phase 0..1 of a [periodS] cycle. */
    private fun frames(seconds: Double, periodS: Double = 2.0, pose: (Double) -> Map<Int, Keypoint>): List<PoseFrame> =
        (0 until (seconds * 30).toInt()).map { i ->
            val phase = (1 - cos(2 * PI * (i / 30.0) / periodS)) / 2
            PoseFrame(800, 800, pose(phase), i * 33L, PoseModel.ACCURATE, null)
        }

    // Side view standing figure; [k] knee angle.
    private fun squat(f: Double): Map<Int, Keypoint> {
        val k = 175 - 90 * f
        // A real squat: the shin leans forward (40% of the bend) so the hips stay over the feet. Upright shins
        // with an upright back and hips a thigh behind the heels is sitting on a chair (Part 1g).
        val shinLean = (180 - k) * 0.4
        val knee = 300.0 + 100 * sin(rad(shinLean)) to 700.0 - 100 * cos(rad(shinLean))
        val hip = knee.first - 100 * sin(rad(180 - k - shinLean)) to knee.second - 100 * cos(rad(180 - k - shinLean))
        val sh = hip.first + 10 to hip.second - 120
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(sh.first, sh.second), Landmarks.LEFT_ELBOW to kp(sh.first + 20, sh.second + 60),
            Landmarks.LEFT_WRIST to kp(sh.first + 60, sh.second + 80),
            Landmarks.LEFT_HIP to kp(hip.first, hip.second), Landmarks.LEFT_KNEE to kp(knee.first, knee.second), Landmarks.LEFT_ANKLE to kp(300.0, 700.0),
        )
    }

    private fun pushUp(f: Double): Map<Int, Keypoint> {
        val e = 170 - 90 * f
        val wrist = 300.0 to 600.0
        val d = 2 * 80 * sin(rad(e / 2))
        val sh = wrist.first to wrist.second - d
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(sh.first, sh.second), Landmarks.LEFT_ELBOW to kp(sh.first + 40 * (1 - sin(rad(e / 2))), (sh.second + wrist.second) / 2),
            Landmarks.LEFT_WRIST to kp(wrist.first, wrist.second),
            Landmarks.LEFT_HIP to kp(450.0, sh.second + 10), Landmarks.LEFT_KNEE to kp(550.0, sh.second + 20), Landmarks.LEFT_ANKLE to kp(650.0, sh.second + 30),
        )
    }

    private fun pullUp(f: Double): Map<Int, Keypoint> {
        val sy = 260.0 - 130 * f
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(250.0, sy), Landmarks.RIGHT_SHOULDER to kp(350.0, sy),
            Landmarks.LEFT_ELBOW to kp(240.0 - 50 * f, (sy + 100) / 2), Landmarks.RIGHT_ELBOW to kp(360.0 + 50 * f, (sy + 100) / 2),
            Landmarks.LEFT_WRIST to kp(250.0, 100.0), Landmarks.RIGHT_WRIST to kp(350.0, 100.0),
            Landmarks.LEFT_HIP to kp(260.0, sy + 150), Landmarks.LEFT_KNEE to kp(262.0, sy + 250), Landmarks.LEFT_ANKLE to kp(264.0, sy + 350),
        )
    }

    private fun jack(f: Double): Map<Int, Keypoint> {
        val wy = 420.0 + (180.0 - 420.0) * f
        val spread = 40.0 + 160.0 * f
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(350.0, 300.0), Landmarks.RIGHT_SHOULDER to kp(450.0, 300.0),
            Landmarks.LEFT_ELBOW to kp(320.0 - 60 * f, 360.0 - 120 * f), Landmarks.RIGHT_ELBOW to kp(480.0 + 60 * f, 360.0 - 120 * f),
            Landmarks.LEFT_WRIST to kp(330.0 - 80 * f, wy), Landmarks.RIGHT_WRIST to kp(470.0 + 80 * f, wy),
            Landmarks.LEFT_HIP to kp(370.0, 450.0), Landmarks.RIGHT_HIP to kp(430.0, 450.0),
            Landmarks.LEFT_KNEE to kp(400.0 - spread / 3, 550.0), Landmarks.RIGHT_KNEE to kp(400.0 + spread / 3, 550.0),
            Landmarks.LEFT_ANKLE to kp(400.0 - spread / 2, 650.0), Landmarks.RIGHT_ANKLE to kp(400.0 + spread / 2, 650.0),
        )
    }

    /** Walking in place: knees swing (one at a time) but the hips stay level and knees stay low. */
    private fun walking(f: Double): Map<Int, Keypoint> {
        val k = 175 - 45 * f
        val knee = 300.0 to 600.0
        return squat(0.0).toMutableMap().apply {
            put(Landmarks.LEFT_KNEE, kp(knee.first + 30 * f, knee.second - 15 * f))
            put(Landmarks.LEFT_ANKLE, kp(300.0 - 10 * f, 700.0 - 40 * f + 0 * k))
        }
    }

    private fun detect(fr: List<PoseFrame>): ExerciseType? {
        val d = ExerciseDetector()
        var last: ExerciseType? = null
        fr.forEach { last = d.add(it) }
        return last
    }

    @Test
    fun recognisesExercises() {
        assertEquals(ExerciseType.SQUAT, detect(frames(5.0) { squat(it) }))
        assertEquals(ExerciseType.PUSH_UP, detect(frames(5.0) { pushUp(it) }))
        assertEquals(ExerciseType.PULL_UP, detect(frames(5.0) { pullUp(it) }))
        assertEquals(ExerciseType.JUMPING_JACK, detect(frames(5.0, periodS = 1.0) { jack(it) }))
    }

    @Test
    fun standingAndWalkingAreNothing() {
        assertNull(detect(frames(6.0) { squat(0.0) }))
        assertNull(detect(frames(6.0, periodS = 1.0) { walking(it) }))
        assertNull(detect(frames(4.0) { emptyMap() }))
    }

    @Test
    fun autoModeCountsNothingUntilSureThenKeepsTheEarlyReps() {
        val auto = AutoTracker(Strictness.STANDARD)
        val fr = frames(12.0) { squat(it) } // 6 squats
        var countWhenDetected = -1
        for (f in fr) {
            val u = auto.onFrame(f)
            if (auto.detected == null) assertEquals(0, u.count)
            else if (countWhenDetected < 0) countWhenDetected = u.count
        }
        assertEquals(ExerciseType.SQUAT, auto.detected)
        assertTrue("counted ${auto.count}", auto.count in 5..6) // the buffered first reps aren't lost
    }

    @Test
    fun autoModeNeverCountsStandingOrWalking() {
        val auto = AutoTracker(Strictness.STANDARD)
        (frames(10.0) { squat(0.0) } + frames(10.0, periodS = 1.0) { walking(it) }).forEach { auto.onFrame(it) }
        assertNull(auto.detected)
        assertEquals(0, auto.count)
    }

    @Test
    fun walkRunDecisions() {
        val d = WalkRunDetector()
        assertEquals(WalkRunDetector.Decision.Confirm(WalkRunDetector.Activity.RUNNING, 60_000), d.onEnter(WalkRunDetector.Activity.RUNNING, runInProgress = false))
        assertEquals(WalkRunDetector.Decision.Confirm(WalkRunDetector.Activity.WALKING, 300_000), d.onEnter(WalkRunDetector.Activity.WALKING, runInProgress = false))
        assertEquals(WalkRunDetector.Decision.Ignore, d.onEnter(WalkRunDetector.Activity.RUNNING, runInProgress = true))
        assertEquals(WalkRunDetector.Decision.Cancel, d.onExit())
        assertTrue(d.shouldPrompt(stillGoing = true, runInProgress = false, promptedRecently = false))
        assertTrue(!d.shouldPrompt(stillGoing = false, runInProgress = false, promptedRecently = false)) // short walk ended
        assertTrue(!d.shouldPrompt(stillGoing = true, runInProgress = true, promptedRecently = false))   // never a second run
        assertTrue(!d.shouldPrompt(stillGoing = true, runInProgress = false, promptedRecently = true))   // no nagging
    }
}

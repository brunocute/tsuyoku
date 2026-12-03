package com.tsuyoku.pullup

import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseModel
import com.tsuyoku.exercise.PoseSignals
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic front-view poses. Image y grows downwards; the bar is at y = 100, hands on it.
 * Shoulders are 100 px apart, so body scale = 100.
 */
class PullUpTrackerTest {
    private fun kp(x: Number, y: Number) = Keypoint(x.toFloat(), y.toFloat(), 0.95f)

    /** [lift] 0 = dead hang (straight arms), 1 = top (chin well over the bar). */
    private fun hangPose(lift: Double, handsUp: Boolean = true, wristJitter: Double = 0.0): Map<Int, Keypoint> {
        val handY = (if (handsUp) 100.0 else 420.0) + wristJitter
        // Dead hang: shoulders 160 px below hands, straight vertical arms. Top: shoulders at bar + 30.
        val shoulderY = if (handsUp) 260.0 - lift * 130.0 else 260.0
        val elbowOut = 10.0 + lift * 60.0 // elbows flare outward as you pull
        val elbowY = (handY + shoulderY) / 2
        val noseY = shoulderY - 60.0
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(250, shoulderY),
            Landmarks.RIGHT_SHOULDER to kp(350, shoulderY),
            Landmarks.LEFT_ELBOW to kp(250 - elbowOut, elbowY),
            Landmarks.RIGHT_ELBOW to kp(350 + elbowOut, elbowY),
            Landmarks.LEFT_WRIST to kp(250, handY),
            Landmarks.RIGHT_WRIST to kp(350, handY),
            PoseSignals.NOSE to kp(300, noseY),
        )
    }

    /**
     * Standing still with shoulders fixed at y = 260 and only the hands moving: the fake that
     * used to count. [handY] 60 = arms straight overhead, 200 = hands at nose height.
     */
    private fun standingPose(handY: Double): Map<Int, Keypoint> {
        val shoulderY = 260.0
        val reach = (shoulderY - handY) / 200.0 // 0.3 (hands at nose) .. 1 (straight up)
        val elbowOut = 10.0 + (1 - reach) * 80.0
        val elbowY = (handY + shoulderY) / 2
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(250, shoulderY),
            Landmarks.RIGHT_SHOULDER to kp(350, shoulderY),
            Landmarks.LEFT_ELBOW to kp(250 - elbowOut, elbowY),
            Landmarks.RIGHT_ELBOW to kp(350 + elbowOut, elbowY),
            Landmarks.LEFT_WRIST to kp(250, handY),
            Landmarks.RIGHT_WRIST to kp(350, handY),
            PoseSignals.NOSE to kp(300, shoulderY - 60.0),
        )
    }

    private class Harness {
        val tracker = PullUpTracker()
        var t = 0L
        val events = mutableListOf<TrackerEvent>()
        fun feed(pose: Map<Int, Keypoint>, frames: Int = 1) = repeat(frames) {
            tracker.onFrame(PoseFrame(600, 800, pose, t, PoseModel.ACCURATE, null)).event?.let(events::add)
            t += 33
        }
    }

    private fun Harness.move(from: Double, to: Double, frames: Int) {
        for (i in 1..frames) feed(hangPose(from + (to - from) * i / frames))
    }

    private fun Harness.rep(top: Double = 1.0, bottom: Double = 0.0) {
        move(bottom, top, 20); feed(hangPose(top), 5); move(top, bottom, 20); feed(hangPose(bottom), 8)
    }

    @Test
    fun countsFullPullUps() {
        val h = Harness()
        h.feed(hangPose(0.0), 20)
        repeat(3) { h.rep() }
        assertEquals(3, h.tracker.count)
    }

    @Test
    fun headBelowHandsIsNotARep() {
        val h = Harness()
        h.feed(hangPose(0.0), 20)
        repeat(2) { h.rep(top = 0.4) } // nose stays below the wrists
        assertEquals(0, h.tracker.count)
        assertTrue(h.events.any { it is TrackerEvent.Feedback && it.message.startsWith("Not counted") })
    }

    @Test
    fun notLockingOutAtTheBottomDoesNotCount() {
        val h = Harness()
        h.feed(hangPose(0.0), 20)
        h.move(0.0, 1.0, 20); h.move(1.0, 0.5, 20); h.move(0.5, 1.0, 20) // never back to straight arms
        assertEquals(0, h.tracker.count)
        h.move(1.0, 0.0, 20); h.feed(hangPose(0.0), 8)
        assertEquals(1, h.tracker.count)
    }

    @Test
    fun movingOnlyTheHandsNeverCounts() {
        val h = Harness()
        repeat(6) {
            // Hold each end still long enough for the hang detector to lock on.
            for (i in 0..20) h.feed(standingPose(60.0 + 140.0 * i / 20)); h.feed(standingPose(200.0), 20)
            for (i in 0..20) h.feed(standingPose(200.0 - 140.0 * i / 20)); h.feed(standingPose(60.0), 20)
        }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun movingOnlyTheHandsSlowlyNeverCounts() {
        val h = Harness()
        repeat(3) {
            for (i in 0..120) h.feed(standingPose(60.0 + 140.0 * i / 120))
            for (i in 0..120) h.feed(standingPose(200.0 - 140.0 * i / 120))
        }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun noRepsUntilHangingStill() {
        val h = Harness()
        // Straight into reps without a still hang first: the first pull can't count...
        h.move(0.0, 1.0, 8); h.move(1.0, 0.0, 8)
        assertEquals(0, h.tracker.count)
        // ...but once hanging, reps count.
        h.feed(hangPose(0.0), 20)
        h.rep()
        assertEquals(1, h.tracker.count)
    }

    @Test
    fun chinAtBarAndSoftLockoutCount() {
        val h = Harness()
        h.feed(hangPose(0.2), 20)
        // Nose stops 0.1 shoulder-widths below the hands; elbows only open to ~144° at the bottom.
        repeat(3) { h.rep(top = 0.69, bottom = 0.2) }
        assertEquals(3, h.tracker.count)
    }

    @Test
    fun wristJitterOnTheBarStillCounts() {
        val h = Harness()
        var k = 0
        fun jittered(lift: Double) = hangPose(lift, wristJitter = if (k++ % 2 == 0) 8.0 else -8.0)
        repeat(20) { h.feed(jittered(0.0)) }
        repeat(3) {
            for (i in 1..20) h.feed(jittered(i / 20.0))
            repeat(5) { h.feed(jittered(1.0)) }
            for (i in 1..20) h.feed(jittered(1.0 - i / 20.0))
            repeat(8) { h.feed(jittered(0.0)) }
        }
        assertEquals(3, h.tracker.count)
    }

    @Test
    fun handsDownNeverCounts() {
        val h = Harness()
        repeat(40) { h.feed(hangPose(0.0, handsUp = false)) }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun missingLandmarksDoNotCrashOrCount() {
        val h = Harness()
        h.feed(emptyMap(), 10)
        h.feed(hangPose(0.0) - PoseSignals.NOSE, 10)
        assertEquals(0, h.tracker.count)
    }
}

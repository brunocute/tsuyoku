package com.tsuyoku.pullup

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseModel
import com.tsuyoku.exercise.PoseSignals
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic front-view poses: bar at y = 100, shoulders 100 px apart (body scale 100).
 * Standing, the ankles are on the floor at y = 900; hanging, they rise with the body.
 */
class DeadHangTrackerTest {
    private fun kp(x: Number, y: Number) = Keypoint(x.toFloat(), y.toFloat(), 0.95f)

    /**
     * [onBar] hands up at the bar; [bentArms] elbows bent (flexed hang); [feetY] ankle height or
     * null when out of frame.
     */
    private fun pose(onBar: Boolean = true, bentArms: Boolean = false, feetY: Double? = 860.0, shoulderY: Double = 260.0): Map<Int, Keypoint> {
        val handY = if (onBar) 100.0 else 420.0
        val sY = if (onBar) shoulderY else 260.0
        val elbowOut = if (bentArms) 70.0 else 8.0
        val elbowY = (handY + sY) / 2
        val m = mutableMapOf(
            Landmarks.LEFT_SHOULDER to kp(250, sY),
            Landmarks.RIGHT_SHOULDER to kp(350, sY),
            Landmarks.LEFT_ELBOW to kp(250 - elbowOut, elbowY),
            Landmarks.RIGHT_ELBOW to kp(350 + elbowOut, elbowY),
            Landmarks.LEFT_WRIST to kp(250, handY),
            Landmarks.RIGHT_WRIST to kp(350, handY),
            PoseSignals.NOSE to kp(300, sY - 60),
        )
        if (feetY != null) { m[Landmarks.LEFT_ANKLE] = kp(270, feetY); m[Landmarks.RIGHT_ANKLE] = kp(330, feetY) }
        return m
    }

    private class Harness(val tracker: DeadHangTracker = DeadHangTracker()) {
        var t = 0L
        val events = mutableListOf<TrackerEvent>()
        var status = ""
        fun feed(pose: Map<Int, Keypoint>, ms: Long) {
            val end = t + ms
            while (t < end) {
                val u = tracker.onFrame(PoseFrame(600, 1000, pose, t, PoseModel.ACCURATE, null))
                u.event?.let(events::add); status = u.status
                t += 33
            }
        }
    }

    private fun standThenHang(h: Harness, hangMs: Long, feetY: Double? = 860.0) {
        h.feed(pose(onBar = false, feetY = 900.0), 1_000) // standing: the floor is learned
        h.feed(pose(feetY = feetY), hangMs)
    }

    @Test
    fun timesAStraightArmHangWithFeetUp() {
        val h = Harness()
        standThenHang(h, 12_000)
        // Lock (0.4 s) and the start hold (1 s) come out of the hang; the rest is timed.
        assertTrue("held ${h.tracker.count}", h.tracker.count in 10..12)
        assertTrue(h.tracker.feetChecked)
        assertTrue(h.events.any { it is TrackerEvent.Feedback && it.ready })
        assertTrue(h.events.any { it is TrackerEvent.Counted && it.count == 10 })
        assertEquals(ExerciseType.DEAD_HANG, h.tracker.type)
    }

    @Test
    fun feetOnTheGroundNeverCounts() {
        val h = Harness()
        standThenHang(h, 8_000, feetY = 900.0) // arms up on the bar but still standing
        assertEquals(0, h.tracker.count)
        assertEquals("Lift your feet off the ground", h.status)
    }

    @Test
    fun bentArmsDoNotCountAndPauseTheTimer() {
        val h = Harness()
        standThenHang(h, 5_000)
        val before = h.tracker.count
        assertTrue(before >= 3)
        h.feed(pose(bentArms = true), 4_000)
        assertTrue(h.tracker.count <= before + 1)
        assertTrue(h.events.any { it is TrackerEvent.Feedback && it.message.startsWith("Timer paused") })
    }

    @Test
    fun handsDownIsNotAHang() {
        val h = Harness()
        h.feed(pose(onBar = false), 6_000)
        assertEquals(0, h.tracker.count)
        assertEquals("Grab the bar and hang still for a moment", h.status)
    }

    @Test
    fun pulledUpHighIsNotADeadHang() {
        val h = Harness()
        h.feed(pose(onBar = false, feetY = 900.0), 1_000)
        // Arms straight is impossible this high in real life, but the gap rule alone must refuse it.
        h.feed(pose(shoulderY = 150.0), 5_000)
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun feetOutOfFrameAreTimedButSaidSo() {
        val h = Harness()
        h.feed(pose(onBar = false, feetY = null), 1_000)
        h.feed(pose(feetY = null), 6_000)
        assertTrue(h.tracker.count >= 3)
        assertFalse(h.tracker.feetChecked)
        assertTrue(h.status, h.status.contains("aren't checked"))
    }

    @Test
    fun resetClearsTheTime() {
        val h = Harness()
        standThenHang(h, 5_000)
        h.tracker.reset()
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun deadHangIsATimedCameraHold() {
        val d = ExerciseType.DEAD_HANG
        assertTrue(d.seconds)
        assertTrue(d.camera)
        assertEquals("Camera timed (beta)", d.trackLabel)
        assertEquals("Manual", ExerciseType.RUNNING.trackLabel)
        assertEquals("Camera counted", ExerciseType.SQUAT.trackLabel)
        assertEquals("Camera timed", ExerciseType.PLANK.trackLabel)
        assertTrue(com.tsuyoku.data.Badges.all.any { it.id == "hold_dead_hang_120" })
    }
}

class HoldClockTest {
    @Test
    fun startStopAndGoOnAddUp() {
        val c = com.tsuyoku.ui.components.HoldClock()
        assertEquals(0, c.seconds(5_000))
        c.start(1_000)
        assertEquals(4, c.seconds(5_400))
        assertEquals(20, c.stop(21_000))
        assertFalse(c.running)
        assertEquals(20, c.seconds(99_000)) // stopped: time doesn't run
        c.start(100_000); c.start(105_000) // a double tap doesn't restart
        assertEquals(30, c.stop(110_000))
        c.clear()
        assertEquals(0, c.seconds(200_000))
    }
}

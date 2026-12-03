package com.tsuyoku.muscleup

import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseModel
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Test

/** Front view, bar at y = 300, shoulders 100 px apart. Image y grows downwards. */
class MuscleUpTrackerTest {
    private fun kp(x: Number, y: Number) = Keypoint(x.toFloat(), y.toFloat(), 0.95f)

    /**
     * [t] 0 = straight-arm hang (shoulders 160 px below the bar), 0.5 = mid-transition with bent
     * arms at the bar, 1 = support on top (shoulders 90 px above the bar, arms straight down).
     */
    private fun pose(t: Double): Map<Int, Keypoint> {
        val barY = 300.0
        val shoulderY = barY + 160.0 - t * 250.0
        val bend = if (t in 0.15..0.85) 70.0 else 6.0 // elbows stick out mid-rep
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(250, shoulderY),
            Landmarks.RIGHT_SHOULDER to kp(350, shoulderY),
            Landmarks.LEFT_ELBOW to kp(250 - bend, (shoulderY + barY) / 2),
            Landmarks.RIGHT_ELBOW to kp(350 + bend, (shoulderY + barY) / 2),
            Landmarks.LEFT_WRIST to kp(250, barY),
            Landmarks.RIGHT_WRIST to kp(350, barY),
        )
    }

    private class Harness {
        val tracker = MuscleUpTracker()
        var t = 0L
        fun feed(p: Map<Int, Keypoint>, frames: Int = 1) = repeat(frames) {
            tracker.onFrame(PoseFrame(600, 900, p, t, PoseModel.ACCURATE, null))
            t += 33
        }
    }

    private fun Harness.move(from: Double, to: Double, frames: Int) {
        for (i in 1..frames) feed(pose(from + (to - from) * i / frames))
    }

    @Test
    fun countsHangToTopToHang() {
        val h = Harness()
        h.feed(pose(0.0), 10)
        repeat(3) {
            h.move(0.0, 1.0, 20); h.feed(pose(1.0), 6); h.move(1.0, 0.0, 20); h.feed(pose(0.0), 8)
        }
        assertEquals(3, h.tracker.count)
    }

    @Test
    fun pullUpWithoutTurnoverDoesNotCount() {
        val h = Harness()
        h.feed(pose(0.0), 10)
        repeat(3) { h.move(0.0, 0.5, 15); h.move(0.5, 0.0, 15); h.feed(pose(0.0), 6) }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun noLockoutOnTopDoesNotCount() {
        val h = Harness()
        h.feed(pose(0.0), 10)
        // Reach the top region but stay bent (t = 0.8 keeps the elbows out).
        repeat(2) { h.move(0.0, 0.8, 20); h.feed(pose(0.8), 6); h.move(0.8, 0.0, 20); h.feed(pose(0.0), 6) }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun stepsHaveUniqueIds() {
        assertEquals(MuscleUpSteps.size, MuscleUpSteps.map { it.id }.toSet().size)
    }
}

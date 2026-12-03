package com.tsuyoku.muscleup

import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseModel
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        h.feed(pose(0.0), 20)
        repeat(3) {
            h.move(0.0, 1.0, 20); h.feed(pose(1.0), 6); h.move(1.0, 0.0, 20); h.feed(pose(0.0), 8)
        }
        assertEquals(3, h.tracker.count)
    }

    @Test
    fun pullUpWithoutTurnoverDoesNotCount() {
        val h = Harness()
        h.feed(pose(0.0), 20)
        repeat(3) { h.move(0.0, 0.5, 15); h.move(0.5, 0.0, 15); h.feed(pose(0.0), 6) }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun noLockoutOnTopDoesNotCount() {
        val h = Harness()
        h.feed(pose(0.0), 20)
        // Reach the top region but stay bent (t = 0.8 keeps the elbows out).
        repeat(2) { h.move(0.0, 0.8, 20); h.feed(pose(0.8), 6); h.move(0.8, 0.0, 20); h.feed(pose(0.0), 6) }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun stepsHaveUniqueIds() {
        assertEquals(MuscleUpSteps.size, MuscleUpSteps.map { it.id }.toSet().size)
    }

    /** Standing, shoulders fixed at y = 400: arms straight overhead ([up] = true) or straight down. */
    private fun standing(up: Boolean, f: Double = if (up) 1.0 else 0.0): Map<Int, Keypoint> {
        val sy = 400.0
        val reach = -160.0 + 320.0 * (1 - f) // wrists 160 px above (up) to 160 px below (down)
        val wy = sy + reach
        val bend = if (f in 0.2..0.8) 40.0 else 4.0
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(250, sy), Landmarks.RIGHT_SHOULDER to kp(350, sy),
            Landmarks.LEFT_ELBOW to kp(250 - bend, (sy + wy) / 2), Landmarks.RIGHT_ELBOW to kp(350 + bend, (sy + wy) / 2),
            Landmarks.LEFT_WRIST to kp(250, wy), Landmarks.RIGHT_WRIST to kp(350, wy),
        )
    }

    /** Phase 2 bug: hang → support → hang looked the same as arms up → arms down → arms up. */
    @Test
    fun armRaisesWhileStandingNeverCount() {
        val h = Harness()
        repeat(4) {
            h.feed(standing(true), 20)
            for (i in 20 downTo 0) h.feed(standing(true, i / 20.0))
            h.feed(standing(false), 20)
            for (i in 0..20) h.feed(standing(true, i / 20.0))
        }
        assertEquals(0, h.tracker.count)
    }

    private fun Harness.rep() { move(0.0, 1.0, 20); feed(pose(1.0), 6); move(1.0, 0.0, 20); feed(pose(0.0), 8) }

    @Test
    fun sideViewWithOneArmCounts() {
        val h = Harness()
        fun side(t: Double) = pose(t).filterKeys { it in setOf(Landmarks.LEFT_SHOULDER, Landmarks.LEFT_ELBOW, Landmarks.LEFT_WRIST) }
        h.feed(side(0.0), 20)
        repeat(2) { for (i in 1..20) h.feed(side(i / 20.0)); h.feed(side(1.0), 6); for (i in 19 downTo 0) h.feed(side(i / 20.0)); h.feed(side(0.0), 8) }
        assertEquals(2, h.tracker.count)
    }

    @Test
    fun jointsHiddenByTheBarMidRepStillCount() {
        val h = Harness()
        h.feed(pose(0.0), 20)
        h.move(0.0, 0.45, 9)
        h.feed(emptyMap(), 12) // ~400 ms with nothing visible during the turnover
        h.move(0.6, 1.0, 8); h.feed(pose(1.0), 6); h.move(1.0, 0.0, 20); h.feed(pose(0.0), 8)
        assertEquals(1, h.tracker.count)
    }

    @Test
    fun dipsOnlyNeverCount() {
        // Support on bars, hands below shoulders the whole time; elbows bend and straighten.
        val h = Harness()
        repeat(5) { for (i in 0..30) h.feed(pose(0.85 + 0.15 * kotlin.math.sin(i / 30.0 * 2 * Math.PI))) }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun swingingWhileHangingNeverCounts() {
        val h = Harness()
        h.feed(pose(0.0), 20)
        repeat(6) { for (i in 0..30) h.feed(pose(0.08 + 0.08 * kotlin.math.sin(i / 30.0 * 2 * Math.PI))) }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun jumpingToSupportThenDroppingOffNeverCounts() {
        // Standing under the bar holding it, jump straight to support, then let go and land.
        val h = Harness()
        repeat(3) {
            h.feed(pose(0.0), 20)
            h.move(0.0, 1.0, 5); h.feed(pose(1.0), 10)
            h.feed(standing(false), 20) // hands off the bar, down by the sides
        }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun walkingPastNeverCounts() {
        val h = Harness()
        for (i in 0..150) {
            val dx = i * 4.0
            val swing = 60.0 * kotlin.math.sin(i / 8.0)
            h.feed(mapOf(
                Landmarks.LEFT_SHOULDER to kp(100 + dx, 400), Landmarks.RIGHT_SHOULDER to kp(160 + dx, 400),
                Landmarks.LEFT_ELBOW to kp(100 + dx + swing / 2, 480), Landmarks.RIGHT_ELBOW to kp(160 + dx - swing / 2, 480),
                Landmarks.LEFT_WRIST to kp(100 + dx + swing, 560), Landmarks.RIGHT_WRIST to kp(160 + dx - swing, 560),
            ))
        }
        assertEquals(0, h.tracker.count)
    }

    @Test
    fun rejectionsSayWhy() {
        val h = Harness()
        val events = mutableListOf<com.tsuyoku.exercise.TrackerEvent>()
        var t = 0L
        fun f(p: Map<Int, Keypoint>) { h.tracker.onFrame(PoseFrame(600, 900, p, t, PoseModel.ACCURATE, null)).event?.let(events::add); t += 33 }
        repeat(20) { f(pose(0.0)) }
        // Reach the bar but drop back without locking out on top.
        for (i in 1..20) f(pose(0.62 * i / 20)); repeat(6) { f(pose(0.62)) }; for (i in 19 downTo 0) f(pose(0.62 * i / 20)); repeat(8) { f(pose(0.0)) }
        assertEquals(0, h.tracker.count)
        assertTrue(events.any { it is com.tsuyoku.exercise.TrackerEvent.Feedback && it.rejected && it.message.contains("lock out") })
    }
}

package com.tsuyoku.exercise

import com.tsuyoku.data.Strictness
import com.tsuyoku.data.Strictness.RELAXED
import com.tsuyoku.data.Strictness.STANDARD
import com.tsuyoku.data.Strictness.STRICT
import com.tsuyoku.muscleup.MuscleUpConfig
import com.tsuyoku.muscleup.MuscleUpTracker
import com.tsuyoku.pullup.PullUpConfig
import com.tsuyoku.pullup.PullUpTracker
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import com.tsuyoku.pushup.PushUpConfig
import com.tsuyoku.pushup.PushUpCounter
import com.tsuyoku.pushup.PushUpTracker
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos

/** Strictness levels: exact thresholds from NEXT.md, Standard == the old defaults, and behaviour per level. */
class StrictnessTest {

    // ---- Thresholds ----

    @Test
    fun standardIsExactlyTheOldDefaults() {
        assertEquals(PushUpConfig(), PushUpConfig.forLevel(STANDARD))
        assertEquals(PullUpConfig(), PullUpConfig.forLevel(STANDARD))
        assertEquals(MuscleUpConfig(), MuscleUpConfig.forLevel(STANDARD))
        // And the defaults are the values the counters shipped with before strictness existed.
        assertEquals(140.0, PushUpConfig().upThresholdDeg, 0.0)
        assertEquals(90.0, PushUpConfig().downThresholdDeg, 0.0)
        assertEquals(130.0, PullUpConfig().extendedDeg, 0.0)
        assertEquals(-0.15, PullUpConfig().headAboveHandsMargin, 0.0)
        assertEquals(0.45, PullUpConfig().topShoulderGap, 0.0)
        assertEquals(145.0, MuscleUpConfig().extendedDeg, 0.0)
        assertEquals(0.3, MuscleUpConfig().topShouldersAbove, 0.0)
    }

    @Test
    fun thresholdsMatchTheTable() {
        fun push(l: Strictness) = PushUpConfig.forLevel(l).let { it.upThresholdDeg to it.downThresholdDeg }
        assertEquals(135.0 to 100.0, push(RELAXED))
        assertEquals(140.0 to 90.0, push(STANDARD))
        assertEquals(150.0 to 85.0, push(STRICT))

        fun pull(l: Strictness) = PullUpConfig.forLevel(l).let { Triple(it.extendedDeg, it.headAboveHandsMargin, it.topShoulderGap) }
        assertEquals(Triple(120.0, -0.25, 0.55), pull(RELAXED))
        assertEquals(Triple(130.0, -0.15, 0.45), pull(STANDARD))
        assertEquals(Triple(145.0, 0.0, 0.35), pull(STRICT))

        fun mu(l: Strictness) = MuscleUpConfig.forLevel(l).let { it.extendedDeg to it.topShouldersAbove }
        assertEquals(135.0 to 0.2, mu(RELAXED))
        assertEquals(145.0 to 0.3, mu(STANDARD))
        assertEquals(155.0 to 0.4, mu(STRICT))
    }

    @Test
    fun onlyThresholdsDifferBetweenLevels() {
        // Smoothing, timing and tracking-gap rules are shared, so a level only changes what counts.
        for (l in Strictness.entries) {
            // (The start tolerance is part of the level too: how close to your own start counts as back at the start.)
            assertEquals(PushUpConfig().copy(upThresholdDeg = 0.0, downThresholdDeg = -1.0, startToleranceDeg = 0.0),
                PushUpConfig.forLevel(l).copy(upThresholdDeg = 0.0, downThresholdDeg = -1.0, startToleranceDeg = 0.0))
            // (Part 1h: Lenient also accepts a small clear pull, a rule about what counts, like the thresholds.)
            assertEquals(PullUpConfig().copy(extendedDeg = 0.0, headAboveHandsMargin = 0.0, topShoulderGap = 0.0, startToleranceDeg = 0.0, smallPull = false),
                PullUpConfig.forLevel(l).copy(extendedDeg = 0.0, headAboveHandsMargin = 0.0, topShoulderGap = 0.0, startToleranceDeg = 0.0, smallPull = false))
            assertEquals(MuscleUpConfig().copy(extendedDeg = 0.0, topShouldersAbove = 0.0, startToleranceDeg = 0.0),
                MuscleUpConfig.forLevel(l).copy(extendedDeg = 0.0, topShouldersAbove = 0.0, startToleranceDeg = 0.0))
        }
    }

    @Test
    fun trackerForUsesTheLevel() {
        for (l in Strictness.entries) {
            assertEquals(PushUpConfig.forLevel(l), (trackerFor(com.tsuyoku.data.ExerciseType.PUSH_UP, l) as PushUpTracker).config)
            assertEquals(PullUpConfig.forLevel(l), (trackerFor(com.tsuyoku.data.ExerciseType.PULL_UP, l) as PullUpTracker).config)
            assertEquals(MuscleUpConfig.forLevel(l), (trackerFor(com.tsuyoku.data.ExerciseType.MUSCLE_UP, l) as MuscleUpTracker).config)
        }
        assertEquals(PushUpConfig(), (trackerFor(com.tsuyoku.data.ExerciseType.PUSH_UP) as PushUpTracker).config)
    }

    // ---- Push-ups: elbow angle series ----

    private fun hold(a: Double, n: Int) = List(n) { a }
    private fun move(from: Double, to: Double, n: Int) = List(n) { i -> from + (to - from) * (1 - cos(PI * (i + 1) / n)) / 2 }

    /** [start] is the lockout held for the start (defaults to [top], the lockout between reps). */
    private fun pushUps(level: Strictness, top: Double, bottom: Double, reps: Int = 3, start: Double = top): Int {
        val c = PushUpCounter(PushUpConfig.forLevel(level))
        var t = 0L
        val angles = hold(start, 40) + move(start, top, 6) + List(reps) { move(top, bottom, 18) + hold(bottom, 4) + move(bottom, top, 18) + hold(top, 6) }.flatten()
        for (a in angles) { c.update(a, t); t += 33 }
        return c.count
    }

    @Test
    fun pushUpDepthPerLevel() {
        // Bottom 95°: only Relaxed (≤ 100) counts. 88°: Relaxed and Standard (≤ 90). 80°: all.
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { pushUps(it, top = 170.0, bottom = 95.0) })
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { pushUps(it, top = 170.0, bottom = 88.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { pushUps(it, top = 170.0, bottom = 80.0) })
    }

    @Test
    fun pushUpLockoutPerLevel() {
        // Full lockout (170°) held at the start, then reps that only come back to 145°: Strict
        // (≥ 150) doesn't count them. Back to 138°: only Relaxed (≥ 135).
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { pushUps(it, top = 145.0, bottom = 70.0, start = 170.0) })
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { pushUps(it, top = 138.0, bottom = 70.0, start = 170.0) })
    }

    @Test
    fun strictStartsWhenThisCameraReadsLessThanATextbookLockout() {
        // FIXES.md 1, cause: Strict needed 150° to see the start. From the phone's angle a real
        // lockout read 145-148°, so Strict never started (old result [3, 3, 0]). Your held lockout
        // now calibrates the top, so all levels start and count, and strictness still judges depth.
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { pushUps(it, top = 146.0, bottom = 70.0) })
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { pushUps(it, top = 146.0, bottom = 88.0) })
        // Safe limit: a bent-arm "start" (125°, below the 130° floor) never arms the counter.
        assertEquals(listOf(0, 0, 0), Strictness.entries.map { pushUps(it, top = 125.0, bottom = 70.0) })
    }

    // ---- Pull-ups: synthetic front view, bar (hands) at y = 100, shoulders 100 px apart ----

    private fun kp(x: Number, y: Number) = Keypoint(x.toFloat(), y.toFloat(), 0.95f)

    /**
     * [lift] 0 = hang, 1 = chin well over the bar. [hangElbowOut] sets how bent the arms are at the
     * bottom (10 px ≈ 166°, 33 px ≈ 135°, 42 px ≈ 125°).
     */
    private fun hangPose(lift: Double, hangElbowOut: Double): Map<Int, Keypoint> {
        val handY = 100.0
        val shoulderY = 260.0 - lift * 130.0
        val elbowOut = hangElbowOut + lift * 60.0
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

    private fun pullUps(level: Strictness, top: Double, hangElbowOut: Double = 10.0, reps: Int = 3, startElbowOut: Double = hangElbowOut): Int {
        val tracker = PullUpTracker(PullUpConfig.forLevel(level))
        var t = 0L
        fun feed(p: Map<Int, Keypoint>) { tracker.onFrame(PoseFrame(600, 800, p, t, PoseModel.ACCURATE, null)); t += 33 }
        fun go(from: Double, to: Double, n: Int) { for (i in 1..n) feed(hangPose(from + (to - from) * i / n, hangElbowOut)) }
        repeat(60) { feed(hangPose(0.0, startElbowOut)) }
        repeat(reps) { go(0.0, top, 20); repeat(5) { feed(hangPose(top, hangElbowOut)) }; go(top, 0.0, 20); repeat(8) { feed(hangPose(0.0, hangElbowOut)) } }
        return tracker.count
    }

    @Test
    fun pullUpHeightPerLevel() {
        // Nose 20 px (0.2 shoulder widths) below the bar at the top, shoulders still 0.8 below:
        // only Relaxed (-0.25) counts. Nose 10 px below: Relaxed and Standard (-0.15). Nose 10 px over: all.
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { pullUps(it, top = (200.0 - 120.0) / 130.0) })
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { pullUps(it, top = (200.0 - 110.0) / 130.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { pullUps(it, top = (200.0 - 90.0) / 130.0) })
    }

    @Test
    fun pullUpBottomLockoutPerLevel() {
        // Straight hang (~166°) held at the start, then reps lowering only to about 135°: Relaxed
        // (120) and Standard (130) count, Strict (145) doesn't. About 125°: only Relaxed.
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { pullUps(it, top = 1.0, hangElbowOut = 33.0, startElbowOut = 10.0) })
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { pullUps(it, top = 1.0, hangElbowOut = 42.0, startElbowOut = 10.0) })
    }

    @Test
    fun strictPullUpsStartWhenYourHangReadsBent() {
        // FIXES.md 1, cause: Strict needed a 145° hang to start; a camera below the bar can read a
        // straight hang as ~135° (old result [3, 3, 0]). Your held hang now calibrates the bottom.
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { pullUps(it, top = 1.0, hangElbowOut = 33.0) })
    }

    // ---- Muscle-ups: bar at y = 300 ----

    /**
     * [shoulderAbove] px of shoulders above the bar (negative = below). [bend] px of elbow flare;
     * at the top (shoulders 90 px over the bar) 6 px ≈ 170°, 12 px ≈ 150°, 16.4 px ≈ 140°.
     */
    private fun muPose(shoulderAbove: Double, bend: Double): Map<Int, Keypoint> {
        val barY = 300.0
        val shoulderY = barY - shoulderAbove
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(250, shoulderY),
            Landmarks.RIGHT_SHOULDER to kp(350, shoulderY),
            Landmarks.LEFT_ELBOW to kp(250 - bend, (shoulderY + barY) / 2),
            Landmarks.RIGHT_ELBOW to kp(350 + bend, (shoulderY + barY) / 2),
            Landmarks.LEFT_WRIST to kp(250, barY),
            Landmarks.RIGHT_WRIST to kp(350, barY),
        )
    }

    private fun muscleUps(level: Strictness, topAbove: Double, topBend: Double, reps: Int = 3): Int {
        val tracker = MuscleUpTracker(MuscleUpConfig.forLevel(level))
        var t = 0L
        fun feed(p: Map<Int, Keypoint>) { tracker.onFrame(PoseFrame(600, 900, p, t, PoseModel.ACCURATE, null)); t += 33 }
        // Hang (shoulders 160 below, straight) → bent through the bar → support → back down.
        fun at(f: Double): Map<Int, Keypoint> {
            val above = -160.0 + (topAbove + 160.0) * f
            val bend = when {
                f < 0.15 -> 6.0
                f < 0.85 -> 70.0
                else -> topBend
            }
            return muPose(above, bend)
        }
        repeat(60) { feed(at(0.0)) } // hang still first so the bar lock and the start hold take
        repeat(reps) {
            for (i in 1..20) feed(at(i / 20.0))
            repeat(6) { feed(at(1.0)) }
            for (i in 19 downTo 0) feed(at(i / 20.0))
            repeat(8) { feed(at(0.0)) }
        }
        return tracker.count
    }

    @Test
    fun muscleUpHeightPerLevel() {
        // Shoulders 25 px (0.25) over the bar with straight arms: only Relaxed (0.2). 35 px: Relaxed and Standard.
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { muscleUps(it, topAbove = 25.0, topBend = 2.0) })
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { muscleUps(it, topAbove = 35.0, topBend = 2.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { muscleUps(it, topAbove = 90.0, topBend = 6.0) })
    }

    @Test
    fun muscleUpLockoutPerLevel() {
        // Support with elbows at about 150°: Strict (155) doesn't count. About 140°: only Relaxed (135).
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { muscleUps(it, topAbove = 90.0, topBend = 12.0) })
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { muscleUps(it, topAbove = 90.0, topBend = 16.4) })
    }
}

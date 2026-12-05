package com.tsuyoku.bodyweight

import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseModel
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Part 1a: fast jumping jacks seen at a phone's real frame rate, plus things that must count 0. */
class FastJacksTest {
    private fun kp(x: Double, y: Double, l: Float = 0.95f) = Keypoint(x.toFloat(), y.toFloat(), l)

    /**
     * [hf] / [ff]: how far open the arms and legs are (0 closed, 1 open). [blurHands] drops the
     * wrists' confidence (motion blur); [noFeet] takes the ankles out of frame.
     */
    private fun jack(hf: Double, ff: Double, blurHands: Boolean = false, noFeet: Boolean = false, jitter: Random? = null): Map<Int, Keypoint> {
        fun j() = jitter?.let { (it.nextDouble() - 0.5) * 12 } ?: 0.0
        val wy = 420.0 + (180.0 - 420.0) * hf
        val spread = 40.0 + (200.0 - 40.0) * ff
        val wl = if (blurHands) 0.2f else 0.95f
        val m = mutableMapOf(
            Landmarks.LEFT_SHOULDER to kp(350.0 + j(), 300.0 + j()), Landmarks.RIGHT_SHOULDER to kp(450.0 + j(), 300.0 + j()),
            Landmarks.LEFT_ELBOW to kp(320.0 - 60 * hf + j(), 360.0 - 120 * hf + j()), Landmarks.RIGHT_ELBOW to kp(480.0 + 60 * hf + j(), 360.0 - 120 * hf + j()),
            Landmarks.LEFT_WRIST to kp(330.0 - 80 * hf + j(), wy + j(), wl), Landmarks.RIGHT_WRIST to kp(470.0 + 80 * hf + j(), wy + j(), wl),
            Landmarks.LEFT_HIP to kp(370.0, 450.0), Landmarks.RIGHT_HIP to kp(430.0, 450.0),
            Landmarks.LEFT_KNEE to kp(400.0 - spread / 3 + j(), 550.0), Landmarks.RIGHT_KNEE to kp(400.0 + spread / 3 + j(), 550.0),
        )
        if (!noFeet) {
            m[Landmarks.LEFT_ANKLE] = kp(400.0 - spread / 2 + j(), 650.0 + j())
            m[Landmarks.RIGHT_ANKLE] = kp(400.0 + spread / 2 + j(), 650.0 + j())
        }
        return m
    }

    /**
     * Continuous jacks at [periodMs] per rep sampled at [fps]; the feet lag the hands by
     * [lagMs]. Wrists blur while the arms move fastest when [blur] is on.
     */
    private fun fastJacks(t: JumpingJackTracker, reps: Int, periodMs: Double, fps: Double, lagMs: Double = 80.0, blur: Boolean = false, noFeet: Boolean = false): Int {
        var time = 0L
        fun feed(p: Map<Int, Keypoint>) { t.onFrame(PoseFrame(800, 800, p, time, PoseModel.FAST, null)); time += (1000 / fps).toLong() }
        repeat((1.5 * fps).toInt()) { feed(jack(0.0, 0.0, noFeet = noFeet)) } // the start hold
        val start = time
        while (time - start < reps * periodMs) {
            val ms = (time - start).toDouble()
            fun open(x: Double) = (1 - cos(2 * PI * (x.coerceAtLeast(0.0)) / periodMs)) / 2
            val speed = abs(sin(2 * PI * ms / periodMs))
            feed(jack(open(ms), open(ms - lagMs), blurHands = blur && speed > 0.7, noFeet = noFeet))
        }
        repeat((0.5 * fps).toInt()) { feed(jack(0.0, 0.0, noFeet = noFeet)) }
        return t.count
    }

    @Test fun twoJacksASecondAtTwelveFramesASecondAllCount() {
        assertEquals(10, fastJacks(JumpingJackTracker(), 10, periodMs = 500.0, fps = 12.0))
    }

    @Test fun fastJacksAtFifteenAndThirtyFps() {
        assertEquals(12, fastJacks(JumpingJackTracker(), 12, periodMs = 550.0, fps = 15.0, lagMs = 110.0))
        assertEquals(12, fastJacks(JumpingJackTracker(), 12, periodMs = 450.0, fps = 30.0))
    }

    @Test fun blurredHandsFallBackToTheElbows() {
        assertEquals(10, fastJacks(JumpingJackTracker(), 10, periodMs = 550.0, fps = 15.0, blur = true))
    }

    @Test fun feetOutOfFrameCountFromTheKneesAndSaySo() {
        val t = JumpingJackTracker()
        assertEquals(8, fastJacks(t, 8, periodMs = 600.0, fps = 15.0, noFeet = true))
        assertTrue(t.source.contains("knees"))
    }

    @Test fun jitterWhileStandingStillCountsZero() {
        val t = JumpingJackTracker()
        val r = Random(7)
        var time = 0L
        repeat(600) { t.onFrame(PoseFrame(800, 800, jack(0.0, 0.0, jitter = r), time, PoseModel.FAST, null)); time += 66 }
        assertEquals(0, t.count)
    }

    @Test fun fastArmWavingWithFeetTogetherCountsZero() {
        val t = JumpingJackTracker()
        var time = 0L
        repeat(30) { t.onFrame(PoseFrame(800, 800, jack(0.0, 0.0), time, PoseModel.FAST, null)); time += 66 }
        repeat(300) { i ->
            val hf = (1 - cos(2 * PI * i / 7.0)) / 2
            t.onFrame(PoseFrame(800, 800, jack(hf, 0.05), time, PoseModel.FAST, null)); time += 66
        }
        assertEquals(0, t.count)
    }

    @Test fun legsBouncingWithArmsDownCountZero() {
        val t = JumpingJackTracker()
        var time = 0L
        repeat(30) { t.onFrame(PoseFrame(800, 800, jack(0.0, 0.0), time, PoseModel.FAST, null)); time += 66 }
        repeat(300) { i ->
            val ff = (1 - cos(2 * PI * i / 7.0)) / 2
            t.onFrame(PoseFrame(800, 800, jack(0.1, ff), time, PoseModel.FAST, null)); time += 66
        }
        assertEquals(0, t.count)
    }

    @Test fun noLegsInViewNeverCountsFromArmsAlone() {
        val t = JumpingJackTracker()
        var time = 0L
        repeat(300) { i ->
            val f = (1 - cos(2 * PI * i / 8.0)) / 2
            val p = jack(f, f).filterKeys { it !in listOf(Landmarks.LEFT_KNEE, Landmarks.RIGHT_KNEE, Landmarks.LEFT_ANKLE, Landmarks.RIGHT_ANKLE) }
            t.onFrame(PoseFrame(800, 800, p, time, PoseModel.FAST, null)); time += 66
        }
        assertEquals(0, t.count)
    }
}

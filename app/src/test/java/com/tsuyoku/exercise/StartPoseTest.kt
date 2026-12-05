package com.tsuyoku.exercise

import com.tsuyoku.bodyweight.PlankTracker
import com.tsuyoku.bodyweight.SquatTracker
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import com.tsuyoku.pushup.PushUpCounter
import com.tsuyoku.pushup.PushUpTracker
import com.tsuyoku.pushup.RepEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * FIXES.md item 1: the start position on a real phone. One test per cause found in the audit
 * (each failed with the old counters), plus clips that must not count.
 */
class StartPoseTest {
    private fun kp(x: Double, y: Double, l: Float = 0.95f, z: Float = 0f) = Keypoint(x.toFloat(), y.toFloat(), l, z)
    private fun rad(d: Double) = d * PI / 180

    private class Run(val tracker: ExerciseTracker) {
        var t = 0L
        val events = mutableListOf<TrackerEvent>()
        val updates = mutableListOf<TrackerUpdate>()
        fun feed(p: Map<Int, Keypoint>, n: Int = 1) = repeat(n) {
            val u = tracker.onFrame(PoseFrame(1000, 800, p, t, PoseModel.ACCURATE, null))
            updates += u
            u.event?.let(events::add)
            t += 33
        }
    }

    /** Side-view push-up with elbow angle [a]; [hips] false leaves the hips out (hidden or cut off). */
    private fun pushUp(a: Double, hips: Boolean = true): Map<Int, Keypoint> {
        val shoulderY = 400.0 + (180 - a) * 0.8 // the body lowers as the arm bends
        val elbow = 300.0 to shoulderY + 100
        val wrist = elbow.first + 100 * sin(rad(180 - a)) to elbow.second + 100 * cos(rad(180 - a))
        val m = mutableMapOf(
            Landmarks.LEFT_SHOULDER to kp(300.0, shoulderY), Landmarks.LEFT_ELBOW to kp(elbow.first, elbow.second),
            Landmarks.LEFT_WRIST to kp(wrist.first, wrist.second),
            Landmarks.LEFT_KNEE to kp(700.0, shoulderY + 30), Landmarks.LEFT_ANKLE to kp(880.0, shoulderY + 45),
        )
        if (hips) m[Landmarks.LEFT_HIP] = kp(520.0, shoulderY + 15)
        return m
    }

    private fun Run.pushUps(n: Int, hips: Boolean = true, topFrames: Int = 6) = repeat(n) {
        for (i in 1..18) feed(pushUp(170 - 100 * (1 - cos(PI * i / 18)) / 2, hips))
        feed(pushUp(70.0, hips), 4)
        for (i in 1..18) feed(pushUp(70 + 100 * (1 - cos(PI * i / 18)) / 2, hips))
        feed(pushUp(170.0, hips), topFrames)
    }

    @Test
    fun pushUpsStartAndCountWithTheHipsOutOfFrame() {
        // Cause: the push-up position check used only shoulder→hip. Close to the phone the hips
        // were missing, so the start was never accepted (old count 0).
        val r = Run(PushUpTracker())
        r.feed(pushUp(170.0, hips = false), 40)
        r.pushUps(3, hips = false)
        assertEquals(3, r.tracker.count)
        // Standing up with straight arms still never counts (shoulder→knee is vertical then).
    }

    @Test
    fun theStartIsHeldThenReadyIsAnnounced() {
        val r = Run(PushUpTracker())
        r.feed(pushUp(170.0), 15)
        assertTrue(r.events.none { it is TrackerEvent.Feedback && it.ready })
        val progress = r.updates.last().startProgress
        assertNotNull(progress)
        assertTrue("$progress", progress!! in 0.3f..0.7f)
        r.feed(pushUp(170.0), 20)
        assertEquals(1, r.events.count { it is TrackerEvent.Feedback && it.ready })
        assertNull(r.updates.last().startProgress)
    }

    @Test
    fun jitteryFramesDuringTheHoldDontRestartIt() {
        val c = PushUpCounter()
        var t = 0L
        // Lockout held 1.2 s, but every 6th frame the elbow landmark glitches to 110°.
        repeat(36) { i -> c.update(if (i % 6 == 5) 110.0 else 168.0, t); t += 33 }
        assertTrue(c.hold.accepted)
    }

    @Test
    fun movingThroughTheStartWithoutHoldingNeverCounts() {
        // Must not count: reps started straight away, never pausing at the top (e.g. someone
        // walking into frame mid-set or a clip of another person). Counting waits for a hold.
        val r = Run(PushUpTracker())
        r.pushUps(5, topFrames = 2)
        assertEquals(0, r.tracker.count)
    }

    @Test
    fun briefTrackingLossKeepsTheStartButALongAbsenceNeedsANewHold() {
        val c = PushUpCounter()
        var t = 0L
        fun feed(a: Double?, n: Int = 1) = repeat(n) { c.update(a, t); t += 33 }
        fun rep() {
            for (i in 1..18) feed(170 - 100 * (1 - cos(PI * i / 18)) / 2)
            feed(70.0, 4)
            for (i in 1..18) feed(70 + 100 * (1 - cos(PI * i / 18)) / 2)
            feed(170.0, 6)
        }
        feed(170.0, 40)
        feed(null, 75) // 2.5 s out of view
        feed(170.0, 3)  // back at the top: no new hold needed
        rep()
        assertEquals(1, c.count)
        feed(null, 200) // ~6.6 s away: start forgotten
        feed(170.0, 3)
        rep()
        assertEquals(1, c.count)
        feed(170.0, 34)
        rep()
        assertEquals(2, c.count)
    }

    @Test
    fun theHiddenFarLegDoesntTakeOverTheSquatAngle() {
        // Cause: the leg side was picked per frame by likelihood. ML Kit guesses the far leg and
        // often scores it as high, so the angle flipped to a straight ghost leg two frames in
        // three and squats never reached depth (old count 0). Now the nearer leg (smaller z) is kept.
        val r = Run(SquatTracker())
        var i = 0
        fun pose(k: Double): Map<Int, Keypoint> {
            val far = if (i++ % 3 == 2) 0.93f else 0.97f
            // A real squat: the shin leans forward (40% of the bend) so the hips stay over the feet. Upright shins
            // with an upright back and hips a thigh behind the heels is sitting on a chair (Part 1g).
            val shinLean = (180 - k) * 0.4
            val knee = 300.0 + 100 * sin(rad(shinLean)) to 700.0 - 100 * cos(rad(shinLean))
            val hip = knee.first - 100 * sin(rad(180 - k - shinLean)) to knee.second - 100 * cos(rad(180 - k - shinLean))
            return mapOf(
                Landmarks.LEFT_HIP to kp(hip.first, hip.second, z = -50f), Landmarks.LEFT_KNEE to kp(knee.first, knee.second, z = -50f),
                Landmarks.LEFT_ANKLE to kp(300.0, 700.0, z = -50f), Landmarks.LEFT_SHOULDER to kp(hip.first + 10, hip.second - 120, z = -50f),
                Landmarks.RIGHT_HIP to kp(320.0, 400.0, far, 50f), Landmarks.RIGHT_KNEE to kp(320.0, 550.0, far, 50f),
                Landmarks.RIGHT_ANKLE to kp(320.0, 700.0, far, 50f), Landmarks.RIGHT_SHOULDER to kp(330.0, 280.0, far, 50f),
            )
        }
        r.feed(pose(175.0), 40)
        repeat(3) {
            for (s in 1..18) r.feed(pose(175 - 90 * (1 - cos(PI * s / 18)) / 2))
            r.feed(pose(85.0), 4)
            for (s in 1..18) r.feed(pose(85 + 90 * (1 - cos(PI * s / 18)) / 2))
            r.feed(pose(175.0), 6)
        }
        assertEquals(3, r.tracker.count)
    }

    @Test
    fun oneGlitchyFrameDoesntPauseThePlank() {
        // Cause: a single bad frame paused a plank and said "Timer paused" (old: 5 times here).
        val good = mapOf(
            Landmarks.LEFT_SHOULDER to kp(200.0, 500.0), Landmarks.LEFT_HIP to kp(350.0, 505.0), Landmarks.LEFT_ANKLE to kp(500.0, 510.0),
            Landmarks.LEFT_ELBOW to kp(200.0, 580.0), Landmarks.LEFT_WRIST to kp(270.0, 580.0),
        )
        val glitch = good + (Landmarks.LEFT_HIP to kp(350.0, 590.0))
        val r = Run(PlankTracker())
        repeat(5) { r.feed(good, 60); r.feed(glitch) }
        r.feed(good, 30)
        assertTrue(r.events.none { it is TrackerEvent.Feedback && it.message.startsWith("Timer paused") })
        assertEquals(11.0, r.tracker.count.toDouble(), 1.0)
    }

    @Test
    fun framingMessagesSayExactlyWhatIsMissing() {
        val standing = mapOf(
            Landmarks.LEFT_SHOULDER to kp(500.0, 200.0), Landmarks.LEFT_HIP to kp(500.0, 450.0), Landmarks.LEFT_KNEE to kp(505.0, 620.0),
        )
        val frame = PoseFrame(1000, 800, standing, 0, PoseModel.ACCURATE, null)
        val msg = FrameCheck.describe(frame, FrameCheck.bothSides { FrameCheck.leg(it) }, 0.5f)
        assertEquals("Your feet are out of frame. Move the phone back or tilt it down", msg)
        // A joint on the very edge of the picture is treated as cut off.
        val atEdge = PoseFrame(1000, 800, standing + (Landmarks.LEFT_ANKLE to kp(505.0, 798.0)), 0, PoseModel.ACCURATE, null)
        assertTrue(FrameCheck.describe(atEdge, FrameCheck.bothSides { FrameCheck.leg(it) }, 0.5f)!!.contains("feet"))
        val inFrame = PoseFrame(1000, 800, standing + (Landmarks.LEFT_ANKLE to kp(505.0, 760.0)), 0, PoseModel.ACCURATE, null)
        assertNull(FrameCheck.describe(inFrame, FrameCheck.bothSides { FrameCheck.leg(it) }, 0.5f))
        // And the squat counter says it in its status line.
        val r = Run(SquatTracker())
        r.feed(standing)
        assertTrue(r.updates.last().status, r.updates.last().status.contains("feet"))
    }

    @Test
    fun calibrationStaysWithinSafeLimits() {
        // Your start can lower the top threshold, but never below the floor or above the level's own.
        assertEquals(150.0, StartHold.calibrateHigh(150.0, 175.0, 6.0, 130.0), 0.0)
        assertEquals(140.0, StartHold.calibrateHigh(150.0, 146.0, 6.0, 130.0), 0.0)
        assertEquals(130.0, StartHold.calibrateHigh(150.0, 120.0, 6.0, 130.0), 0.0)
        assertEquals(25.0, StartHold.calibrateLow(25.0, 10.0, 10.0, 35.0), 0.0)
        assertEquals(35.0, StartHold.calibrateLow(25.0, 30.0, 10.0, 35.0), 0.0)
        assertTrue(RepEvent.Ready is RepEvent)
    }
}

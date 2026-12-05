package com.tsuyoku.bodyweight

import com.tsuyoku.data.Strictness
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseModel
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Synthetic side views built from exact joint angles. Image y grows downwards. */
class BodyweightTrackersTest {
    private fun kp(x: Double, y: Double) = Keypoint(x.toFloat(), y.toFloat(), 0.95f)
    private fun rad(d: Double) = d * PI / 180

    private class Run(val tracker: ExerciseTracker) {
        var t = 0L
        val events = mutableListOf<TrackerEvent>()
        fun feed(p: Map<Int, Keypoint>, n: Int = 1) = repeat(n) {
            tracker.onFrame(PoseFrame(800, 800, p, t, PoseModel.ACCURATE, null)).event?.let(events::add); t += 33
        }
        fun sweep(from: Double, to: Double, n: Int, pose: (Double) -> Map<Int, Keypoint>) {
            for (i in 1..n) feed(pose(from + (to - from) * (1 - cos(PI * i / n)) / 2))
        }
        val rejected get() = events.filterIsInstance<TrackerEvent.Feedback>().filter { it.rejected }.map { it.message }
    }

    private fun reps(r: Run, top: Double, bottom: Double, n: Int, pose: (Double) -> Map<Int, Keypoint>) {
        r.feed(pose(top), 40)
        repeat(n) { r.sweep(top, bottom, 18, pose); r.feed(pose(bottom), 4); r.sweep(bottom, top, 18, pose); r.feed(pose(top), 6) }
    }

    // ---- Squats: knee angle k, upright torso unless [lying] ----
    private fun squat(k: Double, lying: Boolean = false): Map<Int, Keypoint> {
        // A real squat: the shin leans forward (40% of the bend) so the hips stay over the feet. Upright shins
        // with an upright back and hips a thigh behind the heels is sitting on a chair (Part 1g).
        val shinLean = (180 - k) * 0.4
        val knee = 300.0 + 100 * sin(rad(shinLean)) to 700.0 - 100 * cos(rad(shinLean))
        val ankle = 300.0 to 700.0
        val hip = knee.first - 100 * sin(rad(180 - k - shinLean)) to knee.second - 100 * cos(rad(180 - k - shinLean))
        val shoulder = if (lying) hip.first - 120 to hip.second else hip.first + 10 to hip.second - 120
        return mapOf(
            Landmarks.LEFT_HIP to kp(hip.first, hip.second), Landmarks.LEFT_KNEE to kp(knee.first, knee.second),
            Landmarks.LEFT_ANKLE to kp(ankle.first, ankle.second), Landmarks.LEFT_SHOULDER to kp(shoulder.first, shoulder.second),
        )
    }

    private fun squats(level: Strictness, bottom: Double): Int {
        val r = Run(SquatTracker(SquatConfig.forLevel(level)))
        reps(r, 175.0, bottom, 3) { squat(it) }
        return r.tracker.count
    }

    @Test
    fun squatsCountAndDepthPerLevel() {
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { squats(it, 105.0) })
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { squats(it, 95.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { squats(it, 80.0) })
    }

    @Test
    fun halfSquatsSayWhyAndIdleCountsNothing() {
        val r = Run(SquatTracker())
        reps(r, 175.0, 130.0, 3) { squat(it) }
        r.feed(squat(175.0), 300) // standing still for 10 s
        assertEquals(0, r.tracker.count)
        assertTrue(r.rejected.any { it.startsWith("Not counted: reached") })
    }

    @Test
    fun kneeBendsWhileLyingDontCount() {
        val r = Run(SquatTracker())
        reps(r, 175.0, 70.0, 3) { squat(it, lying = true) }
        assertEquals(0, r.tracker.count)
    }

    // ---- Sit-ups: torso raised a degrees, knee angle k ----
    private fun sitUp(a: Double): Map<Int, Keypoint> {
        // Knees bent (~106°): hip (300,700), knee (380,640), ankle (460,700).
        val shoulder = 300.0 - 120 * cos(rad(a)) to 700.0 - 120 * sin(rad(a))
        return mapOf(
            Landmarks.LEFT_HIP to kp(300.0, 700.0), Landmarks.LEFT_KNEE to kp(380.0, 640.0),
            Landmarks.LEFT_ANKLE to kp(460.0, 700.0), Landmarks.LEFT_SHOULDER to kp(shoulder.first, shoulder.second),
        )
    }

    private fun legStraight(a: Double) = sitUp(a).toMutableMap().apply {
        put(Landmarks.LEFT_KNEE, kp(400.0, 700.0)); put(Landmarks.LEFT_ANKLE, kp(500.0, 700.0))
    }

    private fun sitUps(level: Strictness, top: Double): Int {
        val r = Run(SitUpTracker(SitUpConfig.forLevel(level)))
        reps(r, 5.0, top, 3) { sitUp(it) }
        return r.tracker.count
    }

    @Test
    fun sitUpsCountAndHeightPerLevel() {
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { sitUps(it, 60.0) })
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { sitUps(it, 70.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { sitUps(it, 85.0) })
    }

    @Test
    fun crunchesAndStraightLegsDontCount() {
        val crunch = Run(SitUpTracker())
        reps(crunch, 5.0, 35.0, 3) { sitUp(it) }
        assertEquals(0, crunch.tracker.count)
        assertTrue(crunch.rejected.any { it.contains("sit up past") })
        val straight = Run(SitUpTracker())
        reps(straight, 5.0, 85.0, 3) { legStraight(it) }
        assertEquals(0, straight.tracker.count)
        assertTrue(straight.rejected.any { it.contains("bend your knees") })
    }

    // ---- Dips: elbow angle e with the wrist fixed on the bar, or moving (fake) ----
    private fun dip(e: Double, handsFixed: Boolean = true): Map<Int, Keypoint> {
        val arm = 80.0
        val d = 2 * arm * sin(rad(e / 2))
        val wrist = 300.0 to 400.0
        val shoulder = if (handsFixed) wrist.first to wrist.second - d else 300.0 to 241.0
        val w = if (handsFixed) wrist else shoulder.first to shoulder.second + d
        val midY = (shoulder.second + w.second) / 2
        val elbow = shoulder.first - sqrt((arm * arm - (d / 2) * (d / 2)).coerceAtLeast(0.0)) to midY
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(shoulder.first, shoulder.second), Landmarks.LEFT_ELBOW to kp(elbow.first, elbow.second),
            Landmarks.LEFT_WRIST to kp(w.first, w.second), Landmarks.LEFT_HIP to kp(shoulder.first - 10, shoulder.second + 140),
        )
    }

    private fun dips(level: Strictness, bottom: Double): Int {
        val r = Run(DipTracker(DipConfig.forLevel(level)))
        reps(r, 170.0, bottom, 3) { dip(it) }
        return r.tracker.count
    }

    @Test
    fun dipsCountAndDepthPerLevel() {
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { dips(it, 95.0) })
        assertEquals(listOf(3, 3, 0), Strictness.entries.map { dips(it, 85.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { dips(it, 70.0) })
    }

    @Test
    fun bendingArmsWithoutDippingDoesntCount() {
        // Shoulders stay put and the hands travel (like a curl): not a dip.
        val r = Run(DipTracker())
        reps(r, 170.0, 70.0, 3) { dip(it, handsFixed = false) }
        assertEquals(0, r.tracker.count)
    }

    // ---- Lunges: front knee f (left or right leg forward), back knee b, split stance or feet together ----
    private fun rot(v: Pair<Double, Double>, deg: Double): Pair<Double, Double> {
        val c = cos(rad(deg)); val sn = sin(rad(deg))
        return v.first * c - v.second * sn to v.first * sn + v.second * c
    }

    /** Knee and ankle for a leg whose thigh leans [thighDeg] from vertical (+ = forward) with knee angle [kneeDeg]. */
    private fun leg(hip: Pair<Double, Double>, thighDeg: Double, kneeDeg: Double, front: Boolean): Pair<Pair<Double, Double>, Pair<Double, Double>> {
        val d1 = sin(rad(thighDeg)) to cos(rad(thighDeg))
        // The shin turns the same way for both legs (forward thigh: shin drops down; back thigh: shin trails behind).
        val d2 = rot(d1, 180 - kneeDeg)
        val knee = hip.first + 100 * d1.first to hip.second + 100 * d1.second
        return knee to (knee.first + 100 * d2.first to knee.second + 100 * d2.second)
    }

    private fun lunge(f: Double, leftFront: Boolean = true, split: Boolean = true): Map<Int, Keypoint> {
        val hip = 400.0 to 400.0
        val t = ((175 - f) / 85).coerceIn(0.0, 1.0) // 0 standing .. 1 bottom
        val b = 175 - 75 * t
        val front = if (split) leg(hip, 90.0 * t, f, true) else leg(hip, 50.0 * t, f, true)
        val back = if (split) leg(hip, -25.0 * t, b, false) else front
        val (lf, lb) = if (leftFront) front to back else back to front
        return mapOf(
            Landmarks.LEFT_HIP to kp(hip.first, hip.second), Landmarks.RIGHT_HIP to kp(hip.first, hip.second),
            Landmarks.LEFT_KNEE to kp(lf.first.first, lf.first.second), Landmarks.LEFT_ANKLE to kp(lf.second.first, lf.second.second),
            Landmarks.RIGHT_KNEE to kp(lb.first.first, lb.first.second), Landmarks.RIGHT_ANKLE to kp(lb.second.first, lb.second.second),
        )
    }

    @Test
    fun lungesCountEachLeg() {
        val tracker = LungeTracker()
        val r = Run(tracker)
        reps(r, 175.0, 88.0, 2) { lunge(it, leftFront = true) }
        reps(r, 175.0, 88.0, 3) { lunge(it, leftFront = false) }
        assertEquals(5, tracker.count)
        assertEquals(2, tracker.leftCount)
        assertEquals(3, tracker.rightCount)
    }

    @Test
    fun lungeDepthPerLevelAndSquatsDontCount() {
        fun lunges(level: Strictness, bottom: Double) = Run(LungeTracker(LungeConfig.forLevel(level))).also { reps(it, 175.0, bottom, 3) { f -> lunge(f) } }.tracker.count
        assertEquals(listOf(3, 0, 0), Strictness.entries.map { lunges(it, 105.0) })
        assertEquals(listOf(3, 3, 3), Strictness.entries.map { lunges(it, 90.0) })
        val squat = Run(LungeTracker())
        reps(squat, 175.0, 85.0, 3) { lunge(it, split = false) }
        assertEquals(0, squat.tracker.count)
    }

    // ---- Plank ----
    private fun plank(hipDrop: Double = 0.0, supported: Boolean = true, upright: Boolean = false): Map<Int, Keypoint> {
        if (upright) return mapOf(
            Landmarks.LEFT_SHOULDER to kp(400.0, 200.0), Landmarks.LEFT_HIP to kp(400.0, 350.0), Landmarks.LEFT_ANKLE to kp(400.0, 500.0),
            Landmarks.LEFT_ELBOW to kp(400.0, 280.0), Landmarks.LEFT_WRIST to kp(400.0, 350.0),
        )
        val sy = 500.0
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(200.0, sy), Landmarks.LEFT_HIP to kp(350.0, sy + 5 + hipDrop), Landmarks.LEFT_ANKLE to kp(500.0, sy + 10),
            Landmarks.LEFT_ELBOW to kp(200.0, if (supported) sy + 80 else sy), Landmarks.LEFT_WRIST to kp(270.0, if (supported) sy + 80 else sy),
        )
    }

    @Test
    fun plankTimesOnlyGoodForm() {
        val r = Run(PlankTracker())
        r.feed(plank(), 30 * 20)        // 20 s good
        r.feed(plank(hipDrop = 60.0), 30 * 10) // 10 s sagging: paused
        r.feed(plank(), 30 * 5)         // 5 s good
        assertEquals(25.0, r.tracker.count.toDouble(), 1.0)
        assertTrue(r.events.any { it is TrackerEvent.Feedback && it.message.contains("sagging") })
        assertTrue(r.events.count { it is TrackerEvent.Counted } >= 2) // spoken at 10 and 20 s
    }

    @Test
    fun plankIdleCasesDontTime() {
        val lying = Run(PlankTracker()).also { it.feed(plank(supported = false), 300) }
        val standing = Run(PlankTracker()).also { it.feed(plank(upright = true), 300) }
        assertEquals(0, lying.tracker.count)
        assertEquals(0, standing.tracker.count)
    }

    @Test
    fun plankStraightnessPerLevel() {
        // A slight bend (~154°) times on Relaxed (150) only.
        fun held(level: Strictness) = Run(PlankTracker(PlankConfig.forLevel(level))).also { it.feed(plank(hipDrop = 35.0), 30 * 10) }.tracker.count
        val r = Strictness.entries.map { held(it) }
        assertTrue("$r", r[0] >= 9 && r[1] == 0 && r[2] == 0)
    }
}

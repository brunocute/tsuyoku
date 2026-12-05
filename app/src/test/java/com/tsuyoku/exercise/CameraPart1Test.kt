package com.tsuyoku.exercise

import com.tsuyoku.bodyweight.SquatConfig
import com.tsuyoku.bodyweight.SquatTracker
import com.tsuyoku.data.Badges
import com.tsuyoku.data.DepthLevel
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.RangeRecorder
import com.tsuyoku.data.RepDepth
import com.tsuyoku.data.RepDepths
import com.tsuyoku.data.Strictness
import com.tsuyoku.data.WorkoutHistory
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.pullup.PullUpConfig
import com.tsuyoku.pullup.PullUpTracker
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Part 1b-1h: framing notes, the after-set check, edits, depth, squat calibration, chairs and pull-ups. */
class CameraPart1Test {
    private fun kp(x: Double, y: Double, l: Float = 0.95f) = Keypoint(x.toFloat(), y.toFloat(), l)
    private fun rad(d: Double) = d * PI / 180

    // ---------- Squats, side view. Thigh and shin 100 px. ----------

    /**
     * Free squat at knee angle [k]: the shin leans forward and the thigh back (hips stay roughly
     * over the feet) and the back leans forward [lean] degrees. [chair]: shin upright and thigh
     * level, hips far behind the heels with an upright back, as when sitting on a chair.
     */
    private fun squat(k: Double, lean: Double = 40.0, chair: Boolean = false, sway: Double = 0.0): Map<Int, Keypoint> {
        val bend = 180 - k
        val ankle = 300.0 to 700.0
        val (fs, ft) = if (chair) (bend * 0.0) to bend else (bend * 0.4) to (bend * 0.6)
        val knee = (ankle.first + 100 * sin(rad(fs))) to (ankle.second - 100 * cos(rad(fs)))
        val hip = (knee.first - 100 * sin(rad(ft))) to (knee.second - 100 * cos(rad(ft)) + sway)
        val torso = if (chair) 0.0 else lean * bend / 90.0
        val shoulder = (hip.first + 120 * sin(rad(torso))) to (hip.second - 120 * cos(rad(torso)))
        return mapOf(
            Landmarks.LEFT_ANKLE to kp(ankle.first, ankle.second), Landmarks.LEFT_KNEE to kp(knee.first, knee.second),
            Landmarks.LEFT_HIP to kp(hip.first, hip.second), Landmarks.LEFT_SHOULDER to kp(shoulder.first, shoulder.second),
        )
    }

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

    @Test fun sittingOnAChairDoesNotCountAsASquat() {
        val r = Run(SquatTracker())
        r.feed(squat(175.0), 40)
        repeat(3) {
            // Lower onto a chair: the shin stays upright and the hips go far back, back upright.
            r.sweep(175.0, 95.0, 30) { k -> if (k < 130) squat(k, chair = true) else squat(k) }
            r.feed(squat(92.0, chair = true), 30)
            r.sweep(95.0, 175.0, 30) { k -> if (k < 130) squat(k, chair = true) else squat(k) }
            r.feed(squat(175.0), 10)
        }
        assertEquals(0, r.tracker.count)
        assertTrue(r.rejected.any { it.contains("sitting") })
    }

    @Test fun slowAndPausedSquatsStillCount() {
        val r = Run(SquatTracker())
        r.feed(squat(175.0), 40)
        // Slow: 3 s down, a 4 s pause at the bottom with a little sway, 3 s up.
        repeat(3) { i ->
            r.sweep(175.0, 85.0, 90) { squat(it) }
            for (f in 0 until 120) r.feed(squat(85.0, sway = 2 * sin(f / 5.0)))
            r.sweep(85.0, 175.0, 90) { squat(it) }
            r.feed(squat(175.0), 10)
            assertEquals(i + 1, r.tracker.count)
        }
    }

    @Test fun aVeryLongStillStopAtTheBottomLooksLikeSitting() {
        val r = Run(SquatTracker())
        r.feed(squat(175.0), 40)
        r.sweep(175.0, 85.0, 30) { squat(it) }
        r.feed(squat(85.0), (SquatConfig().sitStillMs / 33 + 20).toInt())
        r.sweep(85.0, 175.0, 30) { squat(it) }
        r.feed(squat(175.0), 10)
        assertEquals(0, r.tracker.count)
    }

    // ---------- Pull-ups, front view (bar at y 100, shoulders 100 px apart) ----------

    /** [lift] 0 hang .. 1 top. [shrug]: shoulders up by that many px with straight arms. [knee]: knee angle, null = legs out of frame. */
    private fun hang(lift: Double, shrug: Double = 0.0, knee: Double? = null): Map<Int, Keypoint> {
        val shoulderY = 260.0 - lift * 130.0 - shrug
        val elbowOut = 10.0 + lift * 60.0
        val elbowY = (100 + shoulderY) / 2
        val m = mutableMapOf(
            Landmarks.LEFT_SHOULDER to kp(250.0, shoulderY), Landmarks.RIGHT_SHOULDER to kp(350.0, shoulderY),
            Landmarks.LEFT_ELBOW to kp(250 - elbowOut, elbowY), Landmarks.RIGHT_ELBOW to kp(350 + elbowOut, elbowY),
            Landmarks.LEFT_WRIST to kp(250.0, 100.0), Landmarks.RIGHT_WRIST to kp(350.0, 100.0),
            PoseSignals.NOSE to kp(300.0, shoulderY - 60),
        )
        if (knee != null) for ((hipId, kneeId, ankleId, x) in listOf(
            listOf(Landmarks.LEFT_HIP, Landmarks.LEFT_KNEE, Landmarks.LEFT_ANKLE, 270), listOf(Landmarks.RIGHT_HIP, Landmarks.RIGHT_KNEE, Landmarks.RIGHT_ANKLE, 330),
        )) {
            val hipY = shoulderY + 200
            val kneeY = hipY + 120
            val b = 180 - knee
            m[hipId] = kp(x.toDouble(), hipY)
            m[kneeId] = kp(x.toDouble() + 120 * sin(rad(b / 2)), hipY + 120 * cos(rad(b / 2)))
            m[ankleId] = kp(x.toDouble(), kneeY + 120 * cos(rad(b)) - 0.0)
        }
        return m
    }

    private fun pulls(t: PullUpTracker, n: Int, pose: (Double) -> Map<Int, Keypoint>): Run {
        val r = Run(t)
        r.feed(pose(0.0), 60)
        repeat(n) { r.sweep(0.0, 1.0, 20, pose); r.feed(pose(1.0), 5); r.sweep(1.0, 0.0, 20, pose); r.feed(pose(0.0), 8) }
        return r
    }

    @Test fun lenientCountsASmallClearPullButNormalDoesNot() {
        val small = { f: Double -> hang(0.38 * f) }
        assertEquals(4, pulls(PullUpTracker(PullUpConfig.forLevel(Strictness.RELAXED)), 4, small).tracker.count)
        assertEquals(0, pulls(PullUpTracker(PullUpConfig.forLevel(Strictness.STANDARD)), 4, small).tracker.count)
    }

    @Test fun shrugsCountZeroEvenWhenLenient() {
        val shrug = { f: Double -> hang(0.0, shrug = 30 * f) }
        assertEquals(0, pulls(PullUpTracker(PullUpConfig.forLevel(Strictness.RELAXED)), 6, shrug).tracker.count)
    }

    @Test fun jumpingUpWithTheLegsCountsZero() {
        // The knees straighten from 95 to 175 degrees as the body rises: the legs did the work.
        val jump = { f: Double -> hang(f, knee = 95.0 + 80 * minOf(1.0, f * 2)) }
        val r = pulls(PullUpTracker(PullUpConfig.forLevel(Strictness.RELAXED)), 4, jump)
        assertEquals(0, r.tracker.count)
        // Still legs (knees slightly bent and steady) count as normal.
        assertEquals(4, pulls(PullUpTracker(), 4) { f -> hang(f, knee = 160.0) }.tracker.count)
    }

    // ---------- Part 1c: the after-set check ----------

    private fun frames(type: ExerciseType, poses: List<Map<Int, Keypoint>>, stepMs: Long = 66): List<PoseFrame> =
        poses.mapIndexed { i, p -> PoseFrame(800, 800, p, i * stepMs, PoseModel.ACCURATE, null) }

    @Test fun findsAFastRepTheLiveCounterMissed() {
        // Five squats; the fourth is a quick one seen in very few frames, which the live counter missed.
        val poses = ArrayList<Map<Int, Keypoint>>()
        repeat(20) { poses += squat(170.0) }
        repeat(5) { i ->
            val n = if (i == 3) 3 else 12
            for (j in 1..n) poses += squat(170 - 80 * sin(PI * j / n / 2))
            for (j in 1..n) poses += squat(90 + 80 * sin(PI * j / n / 2))
            repeat(4) { poses += squat(170.0) }
        }
        val th = SetReview.Thresholds(start = 152.0, target = 100.0, deeperIsLower = true)
        val fs = frames(ExerciseType.SQUAT, poses)
        val all = SetReview.findMissed(ExerciseType.SQUAT, fs, emptyList(), th)
        assertEquals(5, all.size)
        // The live counter counted the other four, two frames after each return.
        val live = all.filterIndexed { i, _ -> i != 3 }.map { it.endMs + 132 }
        val found = SetReview.findMissed(ExerciseType.SQUAT, fs, live, th)
        assertEquals(listOf(all[3]), found)
        assertTrue(found[0].extremeDeg <= 100.0)
        assertTrue(SetReview.findMissed(ExerciseType.SQUAT, fs, live + (all[3].endMs + 132), th).isEmpty())
    }

    @Test fun shallowMovesAndNoiseAreNeverOffered() {
        val poses = ArrayList<Map<Int, Keypoint>>()
        repeat(20) { poses += squat(170.0) }
        repeat(6) { for (j in 0..20) poses += squat(170 - 40 * sin(PI * j / 20)) } // down to 130 only
        val th = SetReview.Thresholds(152.0, 100.0, true)
        assertTrue(SetReview.findMissed(ExerciseType.SQUAT, frames(ExerciseType.SQUAT, poses), emptyList(), th).isEmpty())
    }

    @Test fun pullUpCheckIgnoresArmWaving() {
        // Standing and waving: the wrists move a lot, so nothing is offered.
        val poses = ArrayList<Map<Int, Keypoint>>()
        repeat(200) { i ->
            val f = (1 - cos(2 * PI * i / 25)) / 2
            poses += hang(f).mapValues { (id, k) -> if (id == Landmarks.LEFT_WRIST || id == Landmarks.RIGHT_WRIST) Keypoint(k.x, (100 + 90 * f).toFloat(), k.likelihood) else k }
        }
        val th = SetReview.Thresholds(122.0, 100.0, true)
        assertTrue(SetReview.findMissed(ExerciseType.PULL_UP, frames(ExerciseType.PULL_UP, poses), emptyList(), th).isEmpty())
    }

    @Test fun theCheckStopsAtItsDeadline() {
        val poses = List(5000) { squat(170 - 80 * sin(PI * (it % 30) / 30)) }
        var clock = 0L
        val found = SetReview.findMissed(ExerciseType.SQUAT, frames(ExerciseType.SQUAT, poses), emptyList(), SetReview.Thresholds(152.0, 100.0, true), deadlineMs = 10) { clock += 20; clock }
        assertTrue(found.size <= 1)
    }

    // ---------- Part 1d: edited and estimated reps ----------

    private fun set(reps: Int, estimated: Int = 0, edited: Int = 0, at: Long = 0, strict: Strictness = Strictness.STANDARD, custom: String? = null) =
        WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = at, endedAtMs = at + 60_000, reps = reps, estimated = estimated, edited = edited, strictness = strict, customDepth = custom)

    @Test fun addedRepsNeverMakeBestsOrBadges() {
        val counted = set(20)
        val padded = set(25, edited = 5, at = 100_000_000)
        assertEquals(20, padded.verifiedReps)
        assertEquals(20, WorkoutStats.bestSet(listOf(counted, padded), ExerciseType.PUSH_UP))
        val withMissed = set(24, estimated = 3, edited = 1)
        assertEquals(20, withMissed.verifiedReps)
        // Taking reps away lowers it.
        assertEquals(17, set(17, edited = -3).verifiedReps)
        // A badge for 100 push-ups in total isn't earned by edited reps.
        val sessions = List(4) { set(25, edited = 5, at = it * 86_400_000L) }
        val badges = Badges.evaluate(com.tsuyoku.data.BadgeInput(sessions = sessions, runs = emptyList(), water = com.tsuyoku.data.WaterLog(), zone = java.time.ZoneOffset.UTC))
        assertFalse(badges.first { it.def.id == "reps_push_up_100" }.earned)
    }

    @Test fun bestEverLineUsesVerifiedReps() {
        val past = listOf(
            com.tsuyoku.data.PastWorkout(0, 60_000, 30, 3, 10),
            com.tsuyoku.data.PastWorkout(100_000, 160_000, 30, 3, 10),
        )
        assertTrue(WorkoutHistory.compare(33, 60_000, past, false, verified = 33).any { it.startsWith("Your best ever") })
        assertFalse(WorkoutHistory.compare(33, 60_000, past, false, verified = 29).any { it.startsWith("Your best ever") })
    }

    // ---------- Part 1e: depth ----------

    @Test fun bestsOnlyCompareTheSameDepth() {
        val relaxed = set(40, strict = Strictness.RELAXED)
        val strict = set(25, strict = Strictness.STRICT, at = 5_000_000)
        val normal = set(30, at = 9_000_000)
        val all = listOf(relaxed, strict, normal)
        assertEquals(25, WorkoutStats.bestSet(all, ExerciseType.PUSH_UP, "STRICT"))
        assertEquals(30, WorkoutStats.bestSet(all, ExerciseType.PUSH_UP, "STANDARD"))
        val custom = set(50, custom = "95/150")
        assertEquals("custom:95/150", RepDepths.key(custom))
        assertEquals(0, WorkoutStats.bestSet(all, ExerciseType.PUSH_UP, "custom:95/150"))
    }

    @Test fun customAnglesStayInsideSafeLimits() {
        val spec = RepDepths.specs.getValue(ExerciseType.SQUAT)
        val (s, t) = spec.safe(200.0, 10.0)
        assertEquals(spec.start!!.max, s!!, 0.01)
        assertEquals(spec.target!!.min, t!!, 0.01)
        // The depth stays at least 25 degrees below the start.
        val (s2, t2) = spec.safe(150.0, 140.0)
        assertTrue(s2!! - t2!! >= spec.minGap - 0.01)
        // Sit-ups: bigger is deeper.
        val su = RepDepths.specs.getValue(ExerciseType.SIT_UP)
        val (s3, t3) = su.safe(30.0, 41.0)
        assertTrue(t3!! - s3!! >= su.minGap - 0.01)
    }

    @Test fun customDepthChangesWhatCounts() {
        // Squats to 105 degrees: Normal (100) says no, a custom 110 says yes.
        fun count(tracker: ExerciseTracker): Int {
            val r = Run(tracker)
            r.feed(squat(175.0), 40)
            repeat(3) { r.sweep(175.0, 105.0, 25) { squat(it) }; r.feed(squat(105.0), 4); r.sweep(105.0, 175.0, 25) { squat(it) }; r.feed(squat(175.0), 8) }
            return tracker.count
        }
        assertEquals(0, count(trackerFor(ExerciseType.SQUAT)))
        assertEquals(3, count(trackerFor(ExerciseType.SQUAT, depth = RepDepth(DepthLevel.CUSTOM, 160.0, 110.0))))
        assertEquals("110/160", RepDepths.customText(ExerciseType.SQUAT, RepDepth(DepthLevel.CUSTOM, 160.0, 110.0)))
    }

    @Test fun levelsMapToStrictness() {
        assertEquals(Strictness.RELAXED, DepthLevel.RELAXED.strictness)
        assertEquals(Strictness.STANDARD, DepthLevel.CUSTOM.strictness)
        assertEquals("Normal", Strictness.STANDARD.label)
    }

    // ---------- Part 1f: squat calibration ----------

    @Test fun quickRepsArentTakenForTheReference() {
        val rec = RangeRecorder(deeperIsLower = true)
        var t = 0L
        fun rep(ms: Long, bottom: Double): RangeRecorder.Result {
            var last = RangeRecorder.Result.NONE
            rec.add(170.0, t)
            val steps = 30
            for (i in 1..steps) { t += ms / steps; val r = rec.add(170 - (170 - bottom) * sin(PI * i / steps), t); if (r != RangeRecorder.Result.NONE) last = r }
            t += 300; rec.add(170.0, t)
            return last
        }
        assertEquals(RangeRecorder.Result.TOO_FAST, rep(700, 95.0))
        assertEquals(RangeRecorder.Result.REP, rep(2_200, 92.0))
        assertEquals(listOf(92.0), rec.extremes.map { Math.round(it).toDouble() })
    }

    // ---------- Part 1b: framing notes ----------

    @Test fun saysWhenFeetAreOutOfFrame() {
        val p = squat(170.0).filterKeys { it != Landmarks.LEFT_ANKLE }
        val note = FramingNote.check(ExerciseType.SQUAT, PoseFrame(800, 800, p, 0, PoseModel.ACCURATE, null))
        assertNotNull(note)
        assertTrue(note!!.startsWith("Count may be off"))
        assertTrue(note.contains("feet"))
        assertNull(FramingNote.check(ExerciseType.SQUAT, PoseFrame(800, 800, squat(170.0), 0, PoseModel.ACCURATE, null)))
        val w = FramingWatch()
        assertNull(w.update(note, 0))
        assertNull(w.update(note, 500))
        assertEquals(note, w.update(note, 1_100))
        assertNull(w.update(null, 1_200))
    }
}

package com.tsuyoku.detect

import com.tsuyoku.bodyweight.BodySignals
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Strictness
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseSignals
import com.tsuyoku.exercise.Tone
import com.tsuyoku.exercise.TrackerUpdate
import com.tsuyoku.exercise.trackerFor
import com.tsuyoku.pushup.BodySide
import com.tsuyoku.pushup.Landmarks
import kotlin.math.abs

/**
 * Works out which supported exercise someone is doing from about 3 s of pose: body orientation,
 * which joints move and by how much, whether the hands are fixed on a bar, foot spread and knee
 * height. Returns null while nothing exercise-like is happening (standing, walking around).
 * Heuristic, beta: tested on synthetic movement only.
 */
class ExerciseDetector(private val windowMs: Long = 3_000) {
    private data class F(
        val t: Long,
        val upright: Boolean?, val horizontal: Boolean?, val supported: Boolean?,
        val elbow: Double?, val knee: Double?, val torsoRaise: Double?, val hipAngle: Double?,
        val handsUp: Double?, val wristY: Double?, val shoulderY: Double?, val scale: Double?,
        val feet: Double?, val kneeLift: Double?, val hipY: Double?, val thigh: Double?, val bodyLine: Double?,
    )

    private val window = ArrayDeque<F>()

    fun reset() = window.clear()

    fun add(frame: PoseFrame): ExerciseType? {
        window.addLast(features(frame))
        while (window.isNotEmpty() && frame.timestampMs - window.first().t > windowMs) window.removeFirst()
        if (window.size < 15 || window.last().t - window.first().t < windowMs * 0.6) return null
        return classify()
    }

    private fun features(frame: PoseFrame): F {
        val p = frame.keypoints
        val lk = 0.5f
        val side = BodySignals.legSide(p, lk) ?: BodySide.entries.firstOrNull { BodySignals.elbow(p, it, lk) != null } ?: BodySide.LEFT
        val torso = BodySignals.torsoRaise(p, side, lk)
        val tilt = BodySignals.bodyTilt(p, side, lk)
        val scale = PoseSignals.bodyScale(p, lk)
        val sy = PoseSignals.shoulderY(p, lk)
        val wy = PoseSignals.wristY(p, lk)
        val ey = BodySignals.y(p, Landmarks.elbow(side), lk)
        val arm = BodySignals.upperArm(p, side, lk)
        val hipAngle = run {
            val s = p[Landmarks.shoulder(side)]; val h = p[Landmarks.hip(side)]; val k = p[Landmarks.knee(side)]
            if (s != null && h != null && k != null && minOf(s.likelihood, h.likelihood, k.likelihood) >= lk) com.tsuyoku.pushup.angleDegrees(s, h, k) else null
        }
        val la = BodySignals.x(p, Landmarks.LEFT_ANKLE, lk); val ra = BodySignals.x(p, Landmarks.RIGHT_ANKLE, lk)
        val thigh = BodySignals.thigh(p, side, lk)
        val feet = if (la != null && ra != null && scale != null) abs(la - ra) / scale else null
        val kneeLift = BodySide.entries.mapNotNull { s ->
            val hy = BodySignals.y(p, Landmarks.hip(s), lk); val ky = BodySignals.y(p, Landmarks.knee(s), lk)
            if (hy != null && ky != null && thigh != null) (ky - hy) / thigh else null
        }.minOrNull()
        return F(
            t = frame.timestampMs,
            upright = torso?.let { it >= 55 },
            horizontal = tilt?.let { it <= 35 },
            supported = if (sy != null && ey != null && arm != null) ey - sy >= 0.5 * arm else null,
            elbow = PoseSignals.meanElbowAngle(p, lk),
            knee = BodySignals.knee(p, side, lk),
            torsoRaise = torso,
            hipAngle = hipAngle,
            handsUp = if (sy != null && wy != null && scale != null) (sy - wy) / scale else null,
            wristY = wy, shoulderY = sy, scale = scale,
            feet = feet, kneeLift = kneeLift,
            hipY = BodySignals.y(p, Landmarks.hip(side), lk), thigh = thigh,
            bodyLine = BodySignals.bodyLine(p, side, lk),
        )
    }

    private fun range(sel: (F) -> Double?): Double {
        val v = window.mapNotNull(sel)
        return if (v.size < 5) 0.0 else v.max() - v.min()
    }
    private fun share(sel: (F) -> Boolean?): Double {
        val v = window.mapNotNull(sel)
        return if (v.isEmpty()) 0.0 else v.count { it }.toDouble() / v.size
    }
    private fun median(sel: (F) -> Double?): Double? = window.mapNotNull(sel).sorted().let { if (it.isEmpty()) null else it[it.size / 2] }

    private fun classify(): ExerciseType? {
        val scale = median { it.scale } ?: return null
        val thigh = median { it.thigh }
        val handsUp = median { it.handsUp }
        val wristRange = range { it.wristY } / scale
        val shoulderRange = range { it.shoulderY } / scale
        val elbowRange = range { it.elbow }
        val kneeRange = range { it.knee }
        val hipDrop = if (thigh != null) range { it.hipY } / thigh else 0.0

        // Hanging from a bar: hands up and fixed, the body travels.
        if (handsUp != null && handsUp > 0.4 && wristRange < 0.3 && shoulderRange > 0.6) {
            val topAbove = window.mapNotNull { f -> if (f.shoulderY != null && f.wristY != null) (f.wristY - f.shoulderY) / scale else null }.maxOrNull() ?: 0.0
            return if (topAbove > 0.15) ExerciseType.MUSCLE_UP else ExerciseType.PULL_UP
        }
        // Body level and held up on the arms: push-ups if the elbows work, plank if still.
        if (share { it.horizontal } > 0.7 && share { it.supported } > 0.7) {
            if (elbowRange > 30) return ExerciseType.PUSH_UP
            if (elbowRange < 15 && (median { it.bodyLine } ?: 0.0) > 145) return ExerciseType.PLANK
        }
        // Lying on the back.
        val torsoLow = window.mapNotNull { it.torsoRaise }.let { v -> v.isNotEmpty() && v.min() < 30 }
        if (torsoLow && share { it.supported } < 0.3) {
            if (range { it.torsoRaise } > 35) return ExerciseType.SIT_UP
            if (range { it.hipAngle } > 20 && (median { it.torsoRaise } ?: 90.0) < 35) return ExerciseType.GLUTE_BRIDGE
        }
        if (share { it.upright } > 0.7) {
            val feetRange = range { it.feet }
            val handsRange = range { it.handsUp }
            // Dips: hands below the shoulders and fixed, elbows bending, shoulders dropping.
            if (handsUp != null && handsUp < -0.2 && wristRange < 0.3 && elbowRange > 35 && shoulderRange > 0.3) return ExerciseType.DIP
            if (handsRange > 1.0 && feetRange > 0.6) return ExerciseType.JUMPING_JACK
            val lift = window.mapNotNull { it.kneeLift }.minOrNull()
            if (lift != null && lift < 0.35 && hipDrop < 0.4) return ExerciseType.HIGH_KNEES
            if (kneeRange > 40 && hipDrop > 0.4) {
                val splitAtBottom = window.filter { it.knee != null && it.knee < 120 }.mapNotNull { it.feet }.maxOrNull() ?: 0.0
                return if (splitAtBottom > 0.9) ExerciseType.LUNGE else ExerciseType.SQUAT
            }
            val knee = median { it.knee }
            if (knee != null && knee in 70.0..115.0 && kneeRange < 12) return ExerciseType.WALL_SIT
        }
        return null
    }
}

/**
 * The camera counter's "detect it for me" mode: counts nothing until the [ExerciseDetector]
 * gives the same answer for [confirmMs], then hands the buffered frames to that exercise's
 * counter (so the first reps aren't lost) and keeps it. [choose] picks one by hand at any time.
 */
class AutoTracker(private val strictness: Strictness, private val confirmMs: Long = 1_500) : ExerciseTracker {
    private val detector = ExerciseDetector()
    private val buffer = ArrayDeque<PoseFrame>()
    private var candidate: ExerciseType? = null
    private var candidateSince = 0L
    private var inner: ExerciseTracker? = null

    /** The exercise being counted, or null while still working it out. */
    val detected: ExerciseType? get() = inner?.type
    override val type: ExerciseType get() = inner?.type ?: ExerciseType.PUSH_UP
    override val setupHint = "Stand 2-3 m from the phone with your whole body in frame and start your exercise. The camera works out which one it is."
    override val betaNote: String = "BETA: detecting the exercise from your movement"
    override val count: Int get() = inner?.count ?: 0

    fun choose(t: ExerciseType) {
        inner = trackerFor(t, strictness)
        detector.reset(); buffer.clear(); candidate = null
    }

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        inner?.let { return it.onFrame(frame) }
        buffer.addLast(frame)
        while (buffer.isNotEmpty() && frame.timestampMs - buffer.first().timestampMs > 4_000) buffer.removeFirst()
        val guess = detector.add(frame)
        if (guess != candidate) { candidate = guess; candidateSince = frame.timestampMs }
        val c = candidate
        if (c != null && frame.timestampMs - candidateSince >= confirmMs) {
            val tracker = trackerFor(c, strictness)
            // The detector has watched you exercise for a while: no extra hold before counting.
            tracker.skipStartHold()
            var last: TrackerUpdate? = null
            val frames = buffer.toList()
            buffer.clear()
            for (f in frames) last = tracker.onFrame(f)
            inner = tracker
            return (last ?: tracker.onFrame(frame)).copy(status = "Looks like ${c.label.lowercase()}. Tap Change if not.")
        }
        return TrackerUpdate(
            count = 0,
            phaseLabel = "DETECTING",
            phaseTone = Tone.NEUTRAL,
            status = if (frame.keypoints.isEmpty()) "No person detected" else if (c != null) "Looks like ${c.label.lowercase()}…" else "Start your exercise; working out which one it is",
            trace = "guess=$guess candidate=$c",
        )
    }

    override fun reset() { inner?.reset() }
    override fun resetTracking() { inner?.resetTracking(); detector.reset(); buffer.clear() }
}

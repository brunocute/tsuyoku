package com.tsuyoku.muscleup

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Strictness
import com.tsuyoku.exercise.CycleConfig
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.Gauge
import com.tsuyoku.exercise.Highlight
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseSignals
import com.tsuyoku.exercise.StartHold
import com.tsuyoku.exercise.Tone
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.exercise.TrackerUpdate
import com.tsuyoku.pullup.BarLock
import com.tsuyoku.pushup.AngleSmoother
import com.tsuyoku.pushup.Landmarks
import kotlin.math.roundToInt

data class MuscleUpConfig(
    val extendedDeg: Double = 145.0,
    /** Hang: hands this far above the shoulders (in body-scale units). */
    val hangHandsAbove: Double = 0.5,
    /** Top: shoulders this far above the hands (in body-scale units). */
    val topShouldersAbove: Double = 0.3,
    val minLikelihood: Float = 0.5f,
    val smoothingTimeConstantMs: Double = 80.0,
    /** Frames to confirm a phase, tracking gap allowed (the bar hides joints mid-rep), minimum rep time. */
    val cycle: CycleConfig = CycleConfig(minRepDurationMs = 700),
    /**
     * Lowest elbow accepted as a straight-arm hang to start. The angle held during that hang
     * calibrates "straight" for the rest of the set (hang and lockout on top), within this floor
     * and [extendedDeg], so Strict's 155 doesn't block the start when this camera reads less.
     */
    val hangFloorDeg: Double = 130.0,
    val startToleranceDeg: Double = 10.0,
) {
    companion object {
        /** Lockout and shoulders-above-bar per strictness (NEXT.md). */
        fun forLevel(level: Strictness): MuscleUpConfig = when (level) {
            Strictness.RELAXED -> MuscleUpConfig(extendedDeg = 135.0, topShouldersAbove = 0.2, startToleranceDeg = StartHold.toleranceDeg(level))
            Strictness.STANDARD -> MuscleUpConfig()
            Strictness.STRICT -> MuscleUpConfig(extendedDeg = 155.0, topShouldersAbove = 0.4, startToleranceDeg = StartHold.toleranceDeg(level))
        }
    }
}

/** Where a muscle-up attempt is. The order must be followed for a rep to count. */
enum class MuscleUpPhase(val label: String) {
    /** Not on a bar yet (or hands left it): hang still with straight arms to start. */
    NO_BAR("READY?"),
    /** Straight-arm hang below a bar that the [BarLock] has fixed. */
    HANG("PULL"),
    /** Shoulders rising towards the bar. */
    PULL("TURN OVER"),
    /** Shoulders at bar height: turning over (joints are often hidden here). */
    TRANSITION("PRESS UP"),
    /** Shoulders above the bar with straight arms: the lockout. */
    SUPPORT("LOWER"),
    /** Coming back down from support to the hang. */
    LOWERING("HANG"),
}

/**
 * BETA muscle-up counter (front or side view). Uses the same [BarLock] as pull-ups: the bar
 * is where the hands were while you hung still, and a rep is the body moving around those
 * fixed hands. A rep counts only in this order: straight-arm hang → pull (shoulders rise) →
 * transition (shoulders at the bar) → support lockout (shoulders above the bar, arms straight)
 * → back to a straight-arm hang. Moving the hands away from the bar (arm raises while
 * standing, dropping off, walking past) releases the lock and drops any rep in progress, and
 * dips or swinging never pass the hang → support order. Joints may be hidden by the bar for up
 * to [CycleConfig.maxTrackingGapMs] without losing the rep.
 */
class MuscleUpTracker(internal val config: MuscleUpConfig = MuscleUpConfig()) : ExerciseTracker {
    override val type = ExerciseType.MUSCLE_UP
    override val setupHint = "Place the phone 3 m away, angled up so the bar and your whole upper body are in frame. Hang still for a moment to start."
    override val betaNote = "BETA counter: may miss or miscount fast reps"

    private val elbowSmoother = AngleSmoother(config.smoothingTimeConstantMs)
    private val shoulderSmoother = AngleSmoother(config.smoothingTimeConstantMs)
    private val barLock = BarLock()
    private val hold = StartHold(steadyBand = 8.0)

    override var count = 0
        private set
    var phase = MuscleUpPhase.NO_BAR
        private set

    private var repStartMs = 0L
    private var lastMeasurableMs: Long? = null
    private var candidate: MuscleUpPhase? = null
    private var candidateFrames = 0
    /** Highest the shoulders got this attempt (most negative = furthest above the bar). */
    private var peak = Double.MAX_VALUE
    private var lockedOut = false

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val p = frame.keypoints
        val lk = config.minLikelihood
        val elbowRaw = PoseSignals.meanElbowAngle(p, lk)
        val wristY = PoseSignals.wristY(p, lk)
        val shoulderYRaw = PoseSignals.shoulderY(p, lk)
        val scale = PoseSignals.bodyScale(p, lk)
        val t = frame.timestampMs
        var event: TrackerEvent? = null

        val measurable = wristY != null && shoulderYRaw != null && scale != null
        var elbow: Double? = null
        /** Shoulders relative to the bar: positive = below (hanging), negative = above (support). */
        var rel: Double? = null
        if (measurable) {
            lastMeasurableMs = t
            val shoulderY = shoulderSmoother.add(shoulderYRaw!!, t)
            elbow = elbowRaw?.let { elbowSmoother.add(it, t) }
            val handsUp = (shoulderY - wristY!!) / scale!! >= config.hangHandsAbove
            val wasLocked = barLock.locked
            barLock.update(wristY, scale, handsUp, t)
            if (wasLocked && !barLock.locked && phase != MuscleUpPhase.NO_BAR) {
                if (phase != MuscleUpPhase.HANG) event = TrackerEvent.Feedback("Hands left the bar, rep discarded", rejected = true)
                toPhase(MuscleUpPhase.NO_BAR)
            }
            rel = barLock.barY?.let { (shoulderY - it) / scale }
        } else {
            // The bar or the body hides joints mid-rep: keep the phase for a short gap only.
            val since = lastMeasurableMs?.let { t - it }
            if (since != null && since > config.cycle.maxTrackingGapMs && phase != MuscleUpPhase.NO_BAR) {
                if (phase != MuscleUpPhase.HANG) event = TrackerEvent.Feedback("Tracking lost, rep in progress discarded")
                barLock.release()
                elbowSmoother.reset(); shoulderSmoother.reset()
                toPhase(MuscleUpPhase.NO_BAR)
                lastMeasurableMs = null
            }
        }

        // Elbow unknown (hidden) counts as not straight, so a lockout must be seen.
        val straightDeg = StartHold.calibrateHigh(config.extendedDeg, hold.calibration, config.startToleranceDeg, config.hangFloorDeg)
        val straight = elbow != null && elbow >= straightDeg
        var justReady = false
        if (rel != null && elbow != null) {
            justReady = hold.update(elbow >= config.hangFloorDeg && rel >= config.hangHandsAbove, elbow, t)
        } else hold.unseen(t)
        if (justReady && phase == MuscleUpPhase.NO_BAR) {
            toPhase(MuscleUpPhase.HANG)
            candidate = null; candidateFrames = 0
            event = TrackerEvent.ready()
        } else if (rel != null) {
            peak = minOf(peak, rel)
            val hanging = straight && rel >= config.hangHandsAbove
            val atBar = rel <= TRANSITION_AT
            val inSupport = straight && rel <= -config.topShouldersAbove
            val next: MuscleUpPhase? = when (phase) {
                // The first hang needs the one-second hold above; after brief tracking loss it's remembered.
                MuscleUpPhase.NO_BAR -> if (hanging && hold.accepted) MuscleUpPhase.HANG else null
                MuscleUpPhase.HANG -> if (rel < config.hangHandsAbove - PULL_START) MuscleUpPhase.PULL else null
                MuscleUpPhase.PULL -> when {
                    atBar -> MuscleUpPhase.TRANSITION
                    hanging -> MuscleUpPhase.HANG
                    else -> null
                }
                MuscleUpPhase.TRANSITION -> when {
                    inSupport -> MuscleUpPhase.SUPPORT
                    hanging -> MuscleUpPhase.HANG
                    else -> null
                }
                MuscleUpPhase.SUPPORT -> if (rel > TRANSITION_AT) MuscleUpPhase.LOWERING else null
                MuscleUpPhase.LOWERING -> when {
                    hanging -> MuscleUpPhase.HANG
                    inSupport -> MuscleUpPhase.SUPPORT
                    else -> null
                }
            }
            if (next != null && next == candidate) candidateFrames++ else { candidate = next; candidateFrames = if (next != null) 1 else 0 }
            if (next != null && candidateFrames >= config.cycle.framesToConfirm) {
                event = transition(next, t) ?: event
                candidate = null; candidateFrames = 0
            }
        }

        val tone = when (phase) {
            MuscleUpPhase.SUPPORT -> Tone.TARGET
            MuscleUpPhase.HANG -> Tone.START
            MuscleUpPhase.NO_BAR -> Tone.NEUTRAL
            else -> Tone.BETWEEN
        }
        val status = when {
            p.isEmpty() -> "No person detected"
            !measurable -> com.tsuyoku.exercise.FrameCheck.describe(frame, PoseSignals.bothArms, lk)
                ?: "Shoulders and hands must be in frame"
            phase == MuscleUpPhase.NO_BAR && hold.progress > 0f -> "Good, keep hanging still"
            phase == MuscleUpPhase.NO_BAR -> "Hang still from the bar with straight arms to start"
            phase == MuscleUpPhase.HANG -> "Pull, turn over, lock out on top"
            phase == MuscleUpPhase.PULL -> "Pull higher, get your chest to the bar"
            phase == MuscleUpPhase.TRANSITION -> "Turn over and press to straight arms"
            phase == MuscleUpPhase.SUPPORT -> "Locked out. Lower back to a straight-arm hang"
            else -> "Lower all the way to a straight-arm hang"
        }
        fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "–"
        fun num(v: Double?) = v?.let { "%.2f".format(it) } ?: "–"
        return TrackerUpdate(
            count = count,
            phaseLabel = if (phase == MuscleUpPhase.NO_BAR && hold.progress > 0f) "HOLD STILL" else phase.label,
            startProgress = if (phase == MuscleUpPhase.NO_BAR && !hold.accepted) hold.progress else null,
            phaseTone = tone,
            status = status,
            event = event,
            highlight = Highlight(PoseSignals.bothArms, tone, elbow?.let { "${it.roundToInt()}°" }, Landmarks.LEFT_ELBOW),
            gauge = Gauge(elbow, elbowRaw, 180.0, listOf(straightDeg), tone),
            debugLines = listOf(
                "phase       $phase  bar ${if (barLock.locked) "locked" else "–"}",
                "elbow smth  ${deg(elbow)} (≥ ${deg(config.extendedDeg)})",
                "shoulders   ${num(rel)} vs bar (hang ≥ ${num(config.hangHandsAbove)}, top ≤ ${num(-config.topShouldersAbove)})",
            ),
            trace = "phase=$phase bar=${barLock.locked} elbow=${deg(elbow)} rel=${num(rel)} n=$count",
        )
    }

    /** Moves to [next]; returns the event that move causes (a counted rep or a rejection). */
    private fun transition(next: MuscleUpPhase, t: Long): TrackerEvent? {
        val from = phase
        val didLockOut = lockedOut
        val highest = peak
        toPhase(next)
        return when {
            next == MuscleUpPhase.HANG && from == MuscleUpPhase.LOWERING && didLockOut -> {
                val ms = t - repStartMs
                if (ms >= config.cycle.minRepDurationMs) {
                    count++
                    TrackerEvent.Counted(count, "Muscle-up $count", ms)
                } else TrackerEvent.Feedback("Too fast to be a muscle-up, not counted", rejected = true)
            }
            next == MuscleUpPhase.HANG && from == MuscleUpPhase.PULL && highest < config.hangHandsAbove - 0.6 ->
                TrackerEvent.Feedback("Not counted: pull higher and turn over the bar", rejected = true)
            next == MuscleUpPhase.HANG && from == MuscleUpPhase.TRANSITION ->
                TrackerEvent.Feedback("Not counted: lock out with straight arms on top of the bar", rejected = true)
            else -> null
        }
    }

    private fun toPhase(next: MuscleUpPhase) {
        if (next == MuscleUpPhase.HANG || next == MuscleUpPhase.NO_BAR) {
            peak = Double.MAX_VALUE
            lockedOut = false
        }
        if (next == MuscleUpPhase.PULL && phase == MuscleUpPhase.HANG) repStartMs = lastMeasurableMs ?: repStartMs
        if (next == MuscleUpPhase.SUPPORT) lockedOut = true
        phase = next
    }

    override fun skipStartHold() = hold.skip()

    override fun reset() {
        count = 0
        resetTracking()
    }

    override fun resetTracking() {
        hold.reset()
        barLock.release()
        elbowSmoother.reset()
        shoulderSmoother.reset()
        phase = MuscleUpPhase.NO_BAR
        candidate = null; candidateFrames = 0
        lastMeasurableMs = null
        peak = Double.MAX_VALUE
        lockedOut = false
    }

    private companion object {
        /** Shoulders within this of the bar (body-scale units) = at the bar, turning over. */
        const val TRANSITION_AT = 0.15
        /** Shoulders this much above the hang line = the pull has started. */
        const val PULL_START = 0.15
    }
}

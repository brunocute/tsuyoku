package com.tsuyoku.muscleup

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.exercise.CycleConfig
import com.tsuyoku.exercise.CycleCounter
import com.tsuyoku.exercise.CycleEvent
import com.tsuyoku.exercise.CyclePhase
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.Gauge
import com.tsuyoku.exercise.Highlight
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.PoseSignals
import com.tsuyoku.exercise.Tone
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.exercise.TrackerUpdate
import com.tsuyoku.pushup.AngleSmoother
import com.tsuyoku.pushup.Landmarks
import com.tsuyoku.data.Strictness
import kotlin.math.roundToInt

data class MuscleUpConfig(
    val extendedDeg: Double = 145.0,
    /** Hang: hands this far above the shoulders (in body-scale units). */
    val hangHandsAbove: Double = 0.5,
    /** Top: shoulders this far above the hands (in body-scale units). */
    val topShouldersAbove: Double = 0.3,
    val minLikelihood: Float = 0.5f,
    val smoothingTimeConstantMs: Double = 80.0,
    val cycle: CycleConfig = CycleConfig(minRepDurationMs = 700),
) {
    companion object {
        /** Lockout and shoulders-above-bar per strictness (NEXT.md). */
        fun forLevel(level: Strictness): MuscleUpConfig = when (level) {
            Strictness.RELAXED -> MuscleUpConfig(extendedDeg = 135.0, topShouldersAbove = 0.2)
            Strictness.STANDARD -> MuscleUpConfig()
            Strictness.STRICT -> MuscleUpConfig(extendedDeg = 155.0, topShouldersAbove = 0.4)
        }
    }
}

/**
 * BETA muscle-up counter (front or side view). A rep is: hang below the bar with straight
 * arms → shoulders above the hands with straight arms (support on top of the bar) → hang
 * again. The transition is fast and partly hidden by the bar, so this is less reliable than
 * the push-up and pull-up counters.
 */
class MuscleUpTracker(internal val config: MuscleUpConfig = MuscleUpConfig()) : ExerciseTracker {
    override val type = ExerciseType.MUSCLE_UP
    override val setupHint = "Place the phone 3 m away, angled up so the bar and your whole upper body are in frame."
    override val betaNote = "BETA counter: may miss or miscount fast reps"

    private val counter = CycleCounter(config.cycle)
    private val elbowSmoother = AngleSmoother(config.smoothingTimeConstantMs)
    private val handSmoother = AngleSmoother(config.smoothingTimeConstantMs)

    override val count get() = counter.count

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val p = frame.keypoints
        val lk = config.minLikelihood
        val elbowRaw = PoseSignals.meanElbowAngle(p, lk)
        val wristY = PoseSignals.wristY(p, lk)
        val shoulderY = PoseSignals.shoulderY(p, lk)
        val scale = PoseSignals.bodyScale(p, lk)
        val measurable = elbowRaw != null && wristY != null && shoulderY != null && scale != null

        var elbow: Double? = null
        /** Positive = hands above shoulders (hanging), negative = shoulders above hands (on top). */
        var handHeight: Double? = null
        if (measurable) {
            elbow = elbowSmoother.add(elbowRaw!!, frame.timestampMs)
            handHeight = handSmoother.add((shoulderY!! - wristY!!) / scale!!, frame.timestampMs)
        }
        val straight = elbow != null && elbow >= config.extendedDeg
        val atStart = if (measurable) straight && handHeight!! >= config.hangHandsAbove else null
        val atTarget = if (measurable) straight && handHeight!! <= -config.topShouldersAbove else null

        val event = when (val e = counter.update(atStart, atTarget, frame.timestampMs)) {
            is CycleEvent.Counted -> TrackerEvent.Counted(e.count, "Muscle-up ${e.count}")
            CycleEvent.Incomplete -> TrackerEvent.Feedback("Not counted: lock out on top of the bar")
            CycleEvent.TrackingLost -> {
                elbowSmoother.reset()
                handSmoother.reset()
                TrackerEvent.Feedback("Tracking lost, rep in progress discarded")
            }
            null -> null
        }
        val tone = when {
            atTarget == true -> Tone.TARGET
            atStart == true -> Tone.START
            measurable -> Tone.BETWEEN
            else -> Tone.NEUTRAL
        }
        val status = when {
            p.isEmpty() -> "No person detected"
            !measurable -> "Shoulders, elbows and hands must be in frame"
            counter.phase == CyclePhase.WAITING_FOR_START -> "Hang with straight arms to start"
            counter.phase == CyclePhase.READY -> "Pull, turn over, lock out on top"
            else -> "Lower back to a straight-arm hang"
        }
        fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "–"
        fun num(v: Double?) = v?.let { "%.2f".format(it) } ?: "–"

        return TrackerUpdate(
            count = counter.count,
            phaseLabel = when (counter.phase) {
                CyclePhase.WAITING_FOR_START -> "READY?"
                CyclePhase.READY -> "GO UP"
                CyclePhase.TARGET_REACHED -> "LOWER"
            },
            phaseTone = when (counter.phase) {
                CyclePhase.WAITING_FOR_START -> Tone.NEUTRAL
                CyclePhase.READY -> Tone.START
                CyclePhase.TARGET_REACHED -> Tone.TARGET
            },
            status = status,
            event = event,
            highlight = Highlight(PoseSignals.bothArms, tone, elbow?.let { "${it.roundToInt()}°" }, Landmarks.LEFT_ELBOW),
            gauge = Gauge(elbow, elbowRaw, 180.0, listOf(config.extendedDeg), tone),
            debugLines = listOf(
                "elbow smth  ${deg(elbow)} (≥ ${deg(config.extendedDeg)})",
                "hand height ${num(handHeight)}",
                "hang ≥ ${num(config.hangHandsAbove)}  top ≤ ${num(-config.topShouldersAbove)}",
            ),
            trace = "elbow=${deg(elbow)} hand=${num(handHeight)} start=$atStart target=$atTarget phase=${counter.phase} n=${counter.count}",
        )
    }

    override fun reset() {
        counter.reset()
        elbowSmoother.reset()
        handSmoother.reset()
    }

    override fun resetTracking() {
        counter.resetTracking()
        elbowSmoother.reset()
        handSmoother.reset()
    }
}

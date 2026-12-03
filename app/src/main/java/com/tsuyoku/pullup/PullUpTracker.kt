package com.tsuyoku.pullup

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
import kotlin.math.roundToInt

data class PullUpConfig(
    /** Smoothed mean elbow angle at or above this = arms extended (dead hang). */
    val extendedDeg: Double = 145.0,
    /**
     * How far the nose must be above the wrists, in body-scale units (shoulder width), to
     * count as "head above the hands". Slightly positive so a nose level with the bar doesn't count.
     */
    val headAboveHandsMargin: Double = 0.05,
    val minLikelihood: Float = 0.5f,
    val smoothingTimeConstantMs: Double = 80.0,
    val cycle: CycleConfig = CycleConfig(),
)

/**
 * Front-view pull-ups. A rep is: arms extended → head above the hands → arms extended again.
 * Both conditions also require the hands to be above the shoulders (actually hanging), so
 * standing in front of the phone with arms down can't count.
 */
class PullUpTracker(private val config: PullUpConfig = PullUpConfig()) : ExerciseTracker {
    override val type = ExerciseType.PULL_UP
    override val setupHint = "Face the camera from 2–3 m in front of the bar, angled up so your hands and head are in frame."

    private val counter = CycleCounter(config.cycle)
    private val elbowSmoother = AngleSmoother(config.smoothingTimeConstantMs)
    private val headSmoother = AngleSmoother(config.smoothingTimeConstantMs)

    override val count get() = counter.count

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val p = frame.keypoints
        val lk = config.minLikelihood
        val elbowRaw = PoseSignals.meanElbowAngle(p, lk)
        val wristY = PoseSignals.wristY(p, lk)
        val shoulderY = PoseSignals.shoulderY(p, lk)
        val noseY = p[PoseSignals.NOSE]?.takeIf { it.likelihood >= lk }?.y?.toDouble()
        val scale = PoseSignals.bodyScale(p, lk)

        val measurable = elbowRaw != null && wristY != null && shoulderY != null && noseY != null && scale != null
        var elbow: Double? = null
        var headMargin: Double? = null
        var hanging = false
        if (measurable) {
            elbow = elbowSmoother.add(elbowRaw!!, frame.timestampMs)
            headMargin = headSmoother.add((wristY!! - noseY!!) / scale!!, frame.timestampMs)
            hanging = wristY < shoulderY!!
        }
        val atStart = if (measurable) hanging && elbow!! >= config.extendedDeg else null
        val atTarget = if (measurable) hanging && headMargin!! >= config.headAboveHandsMargin else null

        val event = when (val e = counter.update(atStart, atTarget, frame.timestampMs)) {
            is CycleEvent.Counted -> TrackerEvent.Counted(e.count, "Rep ${e.count}")
            CycleEvent.Incomplete -> TrackerEvent.Feedback("Not counted: get your head above your hands")
            CycleEvent.TrackingLost -> {
                elbowSmoother.reset()
                headSmoother.reset()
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
            !measurable -> "Face the camera: hands, elbows and head must be in frame"
            !hanging -> "Hang from the bar, hands above shoulders"
            counter.phase == CyclePhase.WAITING_FOR_START -> "Hang with straight arms to start"
            counter.phase == CyclePhase.READY -> "Pull until your head is above your hands"
            else -> "Lower all the way to straight arms"
        }
        fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "–"
        fun num(v: Double?) = v?.let { "%.2f".format(it) } ?: "–"

        return TrackerUpdate(
            count = counter.count,
            phaseLabel = when (counter.phase) {
                CyclePhase.WAITING_FOR_START -> "READY?"
                CyclePhase.READY -> "PULL"
                CyclePhase.TARGET_REACHED -> "LOWER"
            },
            phaseTone = when (counter.phase) {
                CyclePhase.WAITING_FOR_START -> Tone.NEUTRAL
                CyclePhase.READY -> Tone.START
                CyclePhase.TARGET_REACHED -> Tone.TARGET
            },
            status = status,
            event = event,
            highlight = Highlight(
                chains = PoseSignals.bothArms,
                tone = tone,
                label = elbow?.let { "${it.roundToInt()}°" },
                labelAt = Landmarks.LEFT_ELBOW,
            ),
            gauge = Gauge(elbow, elbowRaw, 180.0, listOf(config.extendedDeg), tone),
            debugLines = listOf(
                "elbow raw   ${deg(elbowRaw)}",
                "elbow smth  ${deg(elbow)}",
                "extended ≥  ${deg(config.extendedDeg)}",
                "head-hands  ${num(headMargin)} (≥ ${num(config.headAboveHandsMargin)})",
                "hanging     ${if (measurable) (if (hanging) "yes" else "no") else "–"}",
            ),
            trace = "elbow=${deg(elbow)} head=${num(headMargin)} hanging=$hanging start=$atStart " +
                "target=$atTarget phase=${counter.phase} n=${counter.count}",
        )
    }

    override fun reset() {
        counter.reset()
        elbowSmoother.reset()
        headSmoother.reset()
    }

    override fun resetTracking() {
        counter.resetTracking()
        elbowSmoother.reset()
        headSmoother.reset()
    }
}

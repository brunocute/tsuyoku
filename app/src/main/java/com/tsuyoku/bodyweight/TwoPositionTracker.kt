package com.tsuyoku.bodyweight

import com.tsuyoku.exercise.CycleConfig
import com.tsuyoku.exercise.CycleCounter
import com.tsuyoku.exercise.CycleEvent
import com.tsuyoku.exercise.CyclePhase
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.Gauge
import com.tsuyoku.exercise.Highlight
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.Tone
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.exercise.TrackerUpdate
import kotlin.math.roundToInt

/**
 * Shared plumbing for bodyweight exercises defined by two positions (start → target → start):
 * subclasses turn a pose into a [Reading]; this runs the [CycleCounter] and builds the update.
 */
abstract class TwoPositionTracker(cycle: CycleConfig, steadyBand: Double = 8.0) : ExerciseTracker {
    /** What one frame shows. [blocker] explains why the target can't count right now (e.g. "bend your knees"). */
    protected data class Reading(
        val atStart: Boolean,
        val atTarget: Boolean,
        val value: Double,
        val raw: Double?,
        val marks: List<Double>,
        val chains: List<List<Int>>,
        val anchor: Int,
        val debug: List<String>,
        val blocker: String? = null,
        /** Lenient start check for the first, held start (null = same as [atStart]). */
        val startPose: Boolean? = null,
        /** The value calibrated while the start is held (null = [value]). */
        val startValue: Double? = null,
        /** Throw away the rep in progress, saying why (e.g. sitting on a chair). */
        val cancel: String? = null,
    )

    private val counter = CycleCounter(cycle, steadyBand)
    /** This person's start value, measured while they held the start (null until then). */
    protected val calibration: Double? get() = counter.hold.calibration
    /** Joint sets, any one of which is enough, for saying exactly what is out of frame. */
    protected open val requiredJoints: List<List<Int>> = emptyList()
    override val count get() = counter.count
    override val betaNote: String? get() = if (type in com.tsuyoku.data.ExerciseType.CONFIRMED) null else "BETA counter: confirm it counts right on your phone"

    /** Null when the joints needed aren't visible. */
    protected abstract fun read(frame: PoseFrame): Reading?
    protected abstract val notVisibleStatus: String
    protected abstract val startStatus: String
    protected abstract val goStatus: String
    protected abstract val returnStatus: String
    /** Why an attempt that went back to the start didn't count. */
    protected abstract fun incompleteMessage(): String
    protected abstract fun countedMessage(n: Int): String
    protected open fun onAttemptStart() = Unit
    protected open fun onCounted() = Unit
    protected open fun extraStatus(): String? = null
    protected open fun resetSignals() = Unit
    /** After [Reading.cancel]: clears per-rep state (default: nothing). */
    protected open fun resetSignalsOnCancel() = Unit

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val r = read(frame)
        val cancelled = r?.cancel?.takeIf { counter.phase != CyclePhase.WAITING_FOR_START }
        if (cancelled != null) { counter.cancelRep(); resetSignalsOnCancel() }
        val before = counter.phase
        val event = if (cancelled != null) TrackerEvent.Feedback(cancelled, rejected = true) else when (val e = counter.update(r?.atStart, r?.atTarget, frame.timestampMs, r?.startPose ?: r?.atStart, r?.startValue ?: r?.value)) {
            CycleEvent.Ready -> TrackerEvent.ready()
            is CycleEvent.Counted -> { onCounted(); TrackerEvent.Counted(e.count, countedMessage(e.count), e.durationMs) }
            CycleEvent.Incomplete -> TrackerEvent.Feedback(incompleteMessage(), rejected = true)
            CycleEvent.TrackingLost -> { resetSignals(); TrackerEvent.Feedback("Tracking lost, rep in progress discarded") }
            null -> null
        }
        if (before != CyclePhase.READY && counter.phase == CyclePhase.READY) onAttemptStart()
        val tone = when {
            r == null -> Tone.NEUTRAL
            r.atTarget -> Tone.TARGET
            r.atStart -> Tone.START
            else -> Tone.BETWEEN
        }
        val status = when {
            frame.keypoints.isEmpty() -> "No person detected"
            r == null -> com.tsuyoku.exercise.FrameCheck.describe(frame, requiredJoints, 0.5f) ?: notVisibleStatus
            r.blocker != null && counter.phase == CyclePhase.READY -> r.blocker
            else -> extraStatus() ?: when (counter.phase) {
                CyclePhase.WAITING_FOR_START -> if ((counter.startProgress ?: 0f) > 0f) "Good, hold that position" else startStatus
                CyclePhase.READY -> goStatus
                CyclePhase.TARGET_REACHED -> returnStatus
            }
        }
        return TrackerUpdate(
            count = counter.count,
            phaseLabel = when (counter.phase) {
                CyclePhase.WAITING_FOR_START -> if (counter.startProgress != null) "HOLD STILL" else "READY?"
                CyclePhase.READY -> "GO"
                CyclePhase.TARGET_REACHED -> "BACK UP"
            },
            phaseTone = when (counter.phase) {
                CyclePhase.WAITING_FOR_START -> Tone.NEUTRAL
                CyclePhase.READY -> Tone.START
                CyclePhase.TARGET_REACHED -> Tone.TARGET
            },
            status = status,
            event = event,
            highlight = r?.let { Highlight(it.chains, tone, "${it.value.roundToInt()}°", it.anchor) },
            gauge = r?.let { Gauge(it.value, it.raw, 180.0, it.marks, tone) },
            debugLines = r?.debug.orEmpty() + listOfNotNull(calibration?.let { "your start ${it.roundToInt()}" }),
            startProgress = counter.startProgress,
            trace = "value=${r?.value?.roundToInt()} start=${r?.atStart} target=${r?.atTarget} phase=${counter.phase} n=${counter.count}",
        )
    }

    override fun skipStartHold() = counter.hold.skip()

    override fun reset() {
        counter.reset()
        resetSignals()
    }

    override fun resetTracking() {
        counter.resetTracking()
        resetSignals()
    }
}

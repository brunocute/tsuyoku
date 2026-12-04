package com.tsuyoku.pushup

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.Gauge
import com.tsuyoku.exercise.Highlight
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.Tone
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.exercise.TrackerUpdate
import kotlin.math.roundToInt

/** Side-view push-ups: elbow angle of the arm nearest the camera, see [PushUpCounter]. */
class PushUpTracker(
    internal val config: PushUpConfig = PushUpConfig(),
    /** When true, an arm angle only counts if the torso is roughly horizontal (push-up position). */
    private val requireHorizontalBody: Boolean = true,
) : ExerciseTracker {
    override val type = ExerciseType.PUSH_UP
    override val setupHint = "Put the phone on the floor 1.5–2.5 m to your side, landscape works best."

    private val counter = PushUpCounter(config)
    private val extractor = PushUpFeatureExtractor()
    private val postureGate = PostureGate()

    override val count get() = counter.count

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val features = extractor.extract(frame.keypoints)
        val inPosition = postureGate.update(features.bodyHorizontal, frame.timestampMs)
        val postureOk = !requireHorizontalBody || inPosition
        val angle = features.arm?.elbowAngleDeg?.takeIf { postureOk }

        val event = when (val e = counter.update(angle, frame.timestampMs)) {
            is RepEvent.Counted -> TrackerEvent.Counted(e.count, "Rep ${e.count}, down to ${e.bottomAngleDeg.roundToInt()}°", e.durationMs)
            is RepEvent.TooShallow -> TrackerEvent.Feedback(
                "Not counted: reached ${e.bottomAngleDeg.roundToInt()}°, go below ${config.downThresholdDeg.roundToInt()}°",
                rejected = true,
            )
            RepEvent.TrackingLost -> TrackerEvent.Feedback("Tracking lost, rep in progress discarded")
            RepEvent.Ready -> TrackerEvent.ready()
            null -> null
        }

        val smoothed = counter.smoothedAngleDeg
        val tone = toneFor(smoothed)
        val side = features.arm?.side
        val up = counter.upThresholdDeg
        val status = when {
            frame.keypoints.isEmpty() -> "No person detected"
            features.arm == null -> com.tsuyoku.exercise.FrameCheck.describe(frame, com.tsuyoku.exercise.FrameCheck.bothSides { com.tsuyoku.exercise.FrameCheck.arm(it) }, 0.5f)
                ?: "Turn side-on so your near arm is visible"
            requireHorizontalBody && !inPosition && features.bodyHorizontal == null ->
                com.tsuyoku.exercise.FrameCheck.describe(frame, com.tsuyoku.exercise.FrameCheck.bothSides { listOf(Landmarks.shoulder(it), Landmarks.hip(it)) }, 0.5f)
                    ?: "Move back so your hips are in view"
            requireHorizontalBody && !inPosition -> "Get into push-up position: body level, side-on to the phone"
            counter.phase == RepPhase.WAITING_FOR_TOP && (counter.startProgress ?: 0f) > 0f -> "Good, hold the top position"
            counter.phase == RepPhase.WAITING_FOR_TOP && (smoothed ?: 0.0) < config.startFloorDeg -> "Straighten your arms to start"
            counter.phase == RepPhase.WAITING_FOR_TOP -> "Hold still at the top to start"
            counter.phase == RepPhase.DOWN -> "Good depth, push up"
            else -> "Go down"
        }

        fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "–"
        return TrackerUpdate(
            count = counter.count,
            phaseLabel = when (counter.phase) {
                RepPhase.WAITING_FOR_TOP -> if (counter.startProgress != null && counter.startProgress!! > 0f) "HOLD STILL" else "READY?"
                RepPhase.UP -> "UP"
                RepPhase.DOWN -> "DOWN"
            },
            phaseTone = when (counter.phase) {
                RepPhase.WAITING_FOR_TOP -> Tone.NEUTRAL
                RepPhase.UP -> Tone.START
                RepPhase.DOWN -> Tone.TARGET
            },
            status = status,
            event = event,
            highlight = side?.let {
                Highlight(
                    chains = listOf(listOf(Landmarks.shoulder(it), Landmarks.elbow(it), Landmarks.wrist(it))),
                    tone = tone,
                    label = smoothed?.let { a -> "${a.roundToInt()}°" },
                    labelAt = Landmarks.elbow(it),
                )
            },
            gauge = Gauge(smoothed, features.arm?.elbowAngleDeg, 180.0, listOf(config.downThresholdDeg, up), tone),
            startProgress = counter.startProgress,
            debugLines = listOf(
                "angle raw   ${deg(features.arm?.elbowAngleDeg)}",
                "angle smth  ${deg(smoothed)}",
                "rep bottom  ${deg(counter.currentRepBottomDeg)}",
                "up ≥ ${deg(up)}  down ≤ ${deg(config.downThresholdDeg)}",
                "your top    ${deg(counter.hold.calibration)}",
                "arm         ${side?.name?.lowercase() ?: "–"}",
                "torso tilt  ${deg(features.torsoTiltDeg)} ${if (inPosition) "✓" else "✗"}",
            ),
            trace = "side=${side ?: "-"} raw=${deg(features.arm?.elbowAngleDeg)} smooth=${deg(smoothed)} " +
                "phase=${counter.phase} n=${counter.count} tilt=${deg(features.torsoTiltDeg)} " +
                "horiz=${features.bodyHorizontal} gate=$inPosition",
        )
    }

    private fun toneFor(angle: Double?) = when {
        angle == null -> Tone.NEUTRAL
        angle >= counter.upThresholdDeg -> Tone.START
        angle <= config.downThresholdDeg -> Tone.TARGET
        else -> Tone.BETWEEN
    }

    override fun skipStartHold() = counter.hold.skip()

    override fun reset() {
        counter.reset()
        extractor.reset()
        postureGate.reset()
    }

    override fun resetTracking() {
        counter.resetTracking()
        extractor.reset()
        postureGate.reset()
    }
}

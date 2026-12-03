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
import com.tsuyoku.data.Strictness
import kotlin.math.roundToInt

data class PullUpConfig(
    /** Smoothed mean elbow angle at or above this = arms extended (bottom of the rep). Lenient: a soft lockout counts. */
    val extendedDeg: Double = 130.0,
    /** At the bottom, the shoulders must also be at least this far below the bar (body-scale units). */
    val bottomShoulderGap: Double = 0.8,
    /**
     * Top of the rep: the nose reaches the bar. Negative = it may stay this far below the hands
     * (body-scale units), so a chin at bar height counts.
     */
    val headAboveHandsMargin: Double = -0.15,
    /** Alternative top: shoulders within this distance of the bar, for when the head is hidden by the bar. */
    val topShoulderGap: Double = 0.45,
    /** Wrists must be this far above the shoulders (body-scale units) to start detecting a hang. */
    val handsAboveShoulders: Double = 0.3,
    val minLikelihood: Float = 0.4f,
    val smoothingTimeConstantMs: Double = 80.0,
    val cycle: CycleConfig = CycleConfig(maxTrackingGapMs = 2_000),
) {
    companion object {
        /** Bottom elbow, nose vs bar and the shoulders-near-bar alternative per strictness (NEXT.md). */
        fun forLevel(level: Strictness): PullUpConfig = when (level) {
            Strictness.RELAXED -> PullUpConfig(extendedDeg = 120.0, headAboveHandsMargin = -0.25, topShoulderGap = 0.55)
            Strictness.STANDARD -> PullUpConfig()
            Strictness.STRICT -> PullUpConfig(extendedDeg = 145.0, headAboveHandsMargin = 0.0, topShoulderGap = 0.35)
        }
    }
}

/**
 * Front-view pull-ups. First [BarLock] has to see you hanging: hands above the shoulders and
 * held still, which fixes the bar height. A rep is then the body moving relative to that fixed
 * bar: arms extended with shoulders well below the bar → nose up to the bar → extended again.
 * Moving the hands (standing and waving your arms) releases the lock and drops any rep in
 * progress, so it can't count.
 */
class PullUpTracker(internal val config: PullUpConfig = PullUpConfig()) : ExerciseTracker {
    override val type = ExerciseType.PULL_UP
    override val setupHint = "Face the camera from 2–3 m in front of the bar, angled up so your hands and head are in frame. Hang still for a moment to start."

    private val counter = CycleCounter(config.cycle)
    private val barLock = BarLock()
    private val elbowSmoother = AngleSmoother(config.smoothingTimeConstantMs)
    private val gapSmoother = AngleSmoother(config.smoothingTimeConstantMs)
    private val headSmoother = AngleSmoother(config.smoothingTimeConstantMs)

    override val count get() = counter.count

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val p = frame.keypoints
        val lk = config.minLikelihood
        val t = frame.timestampMs
        val elbowRaw = PoseSignals.meanElbowAngle(p, lk)
        val wristY = PoseSignals.wristY(p, lk)
        val shoulderY = PoseSignals.shoulderY(p, lk)
        val noseY = p[PoseSignals.NOSE]?.takeIf { it.likelihood >= lk }?.y?.toDouble()
        val scale = PoseSignals.bodyScale(p, lk)

        val measurable = elbowRaw != null && wristY != null && shoulderY != null && scale != null
        var elbow: Double? = null
        var shoulderGap: Double? = null
        var headMargin: Double? = null
        var released = false
        var atStart: Boolean? = null
        var atTarget: Boolean? = null
        if (measurable) {
            val wasLocked = barLock.locked
            val handsUp = wristY!! < shoulderY!! - config.handsAboveShoulders * scale!!
            barLock.update(wristY, scale, handsUp, t)
            elbow = elbowSmoother.add(elbowRaw!!, t)
            val bar = barLock.barY
            if (bar == null) {
                if (wasLocked) {
                    released = true
                    counter.resetTracking()
                }
                gapSmoother.reset()
                headSmoother.reset()
                atStart = false
                atTarget = false
            } else {
                // Measured against the remembered bar, not the current wrists: only body travel counts.
                shoulderGap = gapSmoother.add((shoulderY - bar) / scale, t)
                headMargin = noseY?.let { headSmoother.add((bar - it) / scale, t) }
                val bottom = elbow >= config.extendedDeg && shoulderGap >= config.bottomShoulderGap
                val top = (headMargin != null && headMargin >= config.headAboveHandsMargin) ||
                    shoulderGap <= config.topShoulderGap
                atStart = bottom
                atTarget = top && !bottom
            }
        }
        val hanging = barLock.locked

        val event = when (val e = counter.update(atStart, atTarget, t)) {
            is CycleEvent.Counted -> TrackerEvent.Counted(e.count, "Rep ${e.count}")
            CycleEvent.Incomplete -> TrackerEvent.Feedback("Not counted: pull until your chin reaches the bar")
            CycleEvent.TrackingLost -> {
                barLock.release()
                elbowSmoother.reset()
                gapSmoother.reset()
                headSmoother.reset()
                TrackerEvent.Feedback("Tracking lost, rep in progress discarded")
            }
            null -> if (released) TrackerEvent.Feedback("Hands moved: hang from the bar to count") else null
        }

        val tone = when {
            atTarget == true -> Tone.TARGET
            atStart == true -> Tone.START
            measurable -> Tone.BETWEEN
            else -> Tone.NEUTRAL
        }
        val status = when {
            p.isEmpty() -> "No person detected"
            !measurable -> "Face the camera: hands, elbows and shoulders must be in frame"
            !hanging -> "Grab the bar and hang still for a moment"
            counter.phase == CyclePhase.WAITING_FOR_START -> "Hang with straight arms to start"
            counter.phase == CyclePhase.READY -> "Pull until your chin reaches the bar"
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
                "head-bar    ${num(headMargin)} (≥ ${num(config.headAboveHandsMargin)})",
                "shldr-bar   ${num(shoulderGap)} (≥ ${num(config.bottomShoulderGap)} / ≤ ${num(config.topShoulderGap)})",
                "on bar      ${if (hanging) "yes" else "no"}",
            ),
            trace = "elbow=${deg(elbow)} head=${num(headMargin)} gap=${num(shoulderGap)} onBar=$hanging start=$atStart " +
                "target=$atTarget phase=${counter.phase} n=${counter.count}",
        )
    }

    override fun reset() {
        counter.reset()
        resetSignals()
    }

    override fun resetTracking() {
        counter.resetTracking()
        resetSignals()
    }

    private fun resetSignals() {
        barLock.release()
        elbowSmoother.reset()
        gapSmoother.reset()
        headSmoother.reset()
    }
}

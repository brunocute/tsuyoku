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
import com.tsuyoku.exercise.StartHold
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
    /** Lowest elbow accepted as a straight-arm hang to start; your own hang can lower [extendedDeg] to this. */
    val extendedFloorDeg: Double = 115.0,
    val startToleranceDeg: Double = 10.0,
    /**
     * Lenient (Part 1h): a small, clear pull also counts: the shoulders rise at least [pullRise]
     * (body-scale units) towards the bar from your hang AND the elbows bend at least
     * [pullFlexDeg] from it. A shrug lifts the shoulders with straight arms, so it never counts.
     */
    val smallPull: Boolean = false,
    val pullRise: Double = 0.35,
    val pullFlexDeg: Double = 30.0,
    /** Knees bending and straightening more than this during a rep means the legs drove it (a jump): 0. */
    val legDriveDeg: Double = 45.0,
) {
    /** Lowest shoulder-to-bar gap accepted as the hang; kept clear of the top so jitter can't flip between them. */
    val bottomGapFloor: Double get() = maxOf(0.5, topShoulderGap + 0.2)

    companion object {
        /** Bottom elbow, nose vs bar and the shoulders-near-bar alternative per strictness (NEXT.md). */
        fun forLevel(level: Strictness): PullUpConfig = when (level) {
            Strictness.RELAXED -> PullUpConfig(extendedDeg = 120.0, headAboveHandsMargin = -0.25, topShoulderGap = 0.55, startToleranceDeg = StartHold.toleranceDeg(level), smallPull = true)
            Strictness.STANDARD -> PullUpConfig()
            Strictness.STRICT -> PullUpConfig(extendedDeg = 145.0, headAboveHandsMargin = 0.0, topShoulderGap = 0.35, startToleranceDeg = StartHold.toleranceDeg(level))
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
    /** Shoulder-to-bar gaps seen while the start hang is held; their median calibrates the bottom. */
    private val gapSamples = ArrayList<Double>()
    private var gapCalibration: Double? = null
    /** Knee angles seen since leaving the hang (jump check), and whether this attempt was leg-driven. */
    private var kneeLow = 999.0
    private var kneeHigh = -1.0
    private var legDriven = false
    private val kneeHistory = ArrayDeque<Pair<Long, Double>>()
    /** This attempt's top was reached by a small pull only (see the bottom rule). */
    private var viaSmallPull = false
    private var fullThisRep = false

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
        var startPose: Boolean? = null
        val extendedNeeded = StartHold.calibrateHigh(config.extendedDeg, counter.hold.calibration, config.startToleranceDeg, config.extendedFloorDeg)
        val gapNeeded = StartHold.calibrateHigh(config.bottomShoulderGap, gapCalibration, 0.15, config.bottomGapFloor)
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
                startPose = false
            } else {
                // Measured against the remembered bar, not the current wrists: only body travel counts.
                shoulderGap = gapSmoother.add((shoulderY - bar) / scale, t)
                headMargin = noseY?.let { headSmoother.add((bar - it) / scale, t) }
                // After a top reached only by a small pull (Lenient), back at the bottom means back near
                // your own hang (within half a small pull): the soft-lockout line can sit right where
                // a small pull peaks. A full pull-up keeps the usual soft lockout.
                val ownHang = counter.hold.calibration
                val ownGap = gapCalibration
                val bottomElbow = if (viaSmallPull && ownHang != null) maxOf(extendedNeeded, ownHang - config.pullFlexDeg / 2) else extendedNeeded
                val bottomGap = if (viaSmallPull && ownGap != null) maxOf(gapNeeded, ownGap - config.pullRise / 2) else gapNeeded
                val bottom = elbow >= bottomElbow && shoulderGap >= bottomGap
                startPose = elbow >= config.extendedFloorDeg && shoulderGap >= config.bottomGapFloor
                if (startPose && counter.startProgress != null) gapSamples += shoulderGap
                val hangElbow = counter.hold.calibration
                val hangGap = gapCalibration
                val smallPull = config.smallPull && hangElbow != null && hangGap != null &&
                    hangGap - shoulderGap >= config.pullRise && elbow <= hangElbow - config.pullFlexDeg
                val fullTop = (headMargin != null && headMargin >= config.headAboveHandsMargin) || shoulderGap <= config.topShoulderGap
                val top = fullTop || smallPull
                when {
                    bottom -> { viaSmallPull = false; fullThisRep = false }
                    fullTop -> { viaSmallPull = false; fullThisRep = true }
                    smallPull && !fullThisRep -> viaSmallPull = true
                }
                // Jump check: knees that bend and straighten a lot during the rep mean the legs drove it.
                // A jump starts while the arms are still straight, so the window reaches back
                // [LEG_WINDOW_MS] before leaving the hang.
                val knee = kneeAngle(p, lk)
                if (knee != null) { kneeHistory.addLast(t to knee); while (kneeHistory.isNotEmpty() && t - kneeHistory.first().first > LEG_WINDOW_MS) kneeHistory.removeFirst() }
                if (bottom) { kneeLow = 999.0; kneeHigh = -1.0; legDriven = false }
                else {
                    if (kneeHigh < 0) kneeHistory.forEach { kneeLow = minOf(kneeLow, it.second); kneeHigh = maxOf(kneeHigh, it.second) }
                    if (knee != null) { kneeLow = minOf(kneeLow, knee); kneeHigh = maxOf(kneeHigh, knee) }
                    if (kneeHigh - kneeLow > config.legDriveDeg) legDriven = true
                }
                atStart = bottom
                atTarget = top && !bottom && !legDriven
            }
        }
        val hanging = barLock.locked

        val event = when (val e = counter.update(atStart, atTarget, t, startPose, elbow)) {
            CycleEvent.Ready -> {
                gapCalibration = gapSamples.sorted().getOrNull(gapSamples.size / 2)
                gapSamples.clear()
                TrackerEvent.ready()
            }
            is CycleEvent.Counted -> TrackerEvent.Counted(e.count, "Rep ${e.count}")
            CycleEvent.Incomplete -> TrackerEvent.Feedback(
                if (legDriven) "Not counted: your legs pushed that one. Hang with still legs" else "Not counted: pull until your chin reaches the bar", rejected = true,
            ).also { legDriven = false }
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
            !measurable -> com.tsuyoku.exercise.FrameCheck.describe(frame, PoseSignals.bothArms, lk)
                ?: "Face the camera: hands, elbows and shoulders must be in frame"
            !hanging -> "Grab the bar and hang still for a moment"
            counter.phase == CyclePhase.WAITING_FOR_START && (counter.startProgress ?: 0f) > 0f -> "Good, keep hanging still"
            counter.phase == CyclePhase.WAITING_FOR_START -> "Hang with straight arms to start"
            counter.phase == CyclePhase.READY -> "Pull until your chin reaches the bar"
            else -> "Lower all the way to straight arms"
        }
        fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "–"
        fun num(v: Double?) = v?.let { "%.2f".format(it) } ?: "–"

        return TrackerUpdate(
            count = counter.count,
            phaseLabel = when (counter.phase) {
                CyclePhase.WAITING_FOR_START -> if ((counter.startProgress ?: 0f) > 0f) "HOLD STILL" else "READY?"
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
            gauge = Gauge(elbow, elbowRaw, 180.0, listOf(extendedNeeded), tone),
            startProgress = if (hanging) counter.startProgress else counter.startProgress?.let { 0f },
            debugLines = listOf(
                "elbow raw   ${deg(elbowRaw)}",
                "elbow smth  ${deg(elbow)}",
                "extended ≥  ${deg(extendedNeeded)} (your hang ${deg(counter.hold.calibration)})",
                "head-bar    ${num(headMargin)} (≥ ${num(config.headAboveHandsMargin)})",
                "shldr-bar   ${num(shoulderGap)} (≥ ${num(gapNeeded)} / ≤ ${num(config.topShoulderGap)})",
                "on bar      ${if (hanging) "yes" else "no"}",
            ),
            trace = "elbow=${deg(elbow)} head=${num(headMargin)} gap=${num(shoulderGap)} onBar=$hanging start=$atStart " +
                "target=$atTarget phase=${counter.phase} n=${counter.count}",
        )
    }

    override fun skipStartHold() = counter.hold.skip()

    private companion object {
        /** How far back the jump check looks from the moment you leave the hang. */
        const val LEG_WINDOW_MS = 700L
    }

    override fun reset() {
        counter.reset()
        resetSignals()
    }

    override fun resetTracking() {
        counter.resetTracking()
        resetSignals()
    }

    /** Mean visible knee angle (hip-knee-ankle), or null when the legs are out of frame. */
    private fun kneeAngle(p: Map<Int, com.tsuyoku.pushup.Keypoint>, lk: Float): Double? =
        com.tsuyoku.pushup.BodySide.entries.mapNotNull { com.tsuyoku.bodyweight.BodySignals.knee(p, it, lk) }.takeIf { it.isNotEmpty() }?.average()

    private fun resetSignals() {
        kneeLow = 999.0; kneeHigh = -1.0; legDriven = false; viaSmallPull = false; fullThisRep = false; kneeHistory.clear()
        gapSamples.clear()
        gapCalibration = null
        barLock.release()
        elbowSmoother.reset()
        gapSmoother.reset()
        headSmoother.reset()
    }
}

package com.tsuyoku.bodyweight

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Strictness
import com.tsuyoku.exercise.CycleConfig
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.Gauge
import com.tsuyoku.exercise.Highlight
import com.tsuyoku.exercise.FrameCheck
import com.tsuyoku.exercise.PoseFrame
import com.tsuyoku.exercise.SideLock
import com.tsuyoku.exercise.StartHold
import com.tsuyoku.exercise.Tone
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.exercise.TrackerUpdate
import com.tsuyoku.pushup.AngleSmoother
import com.tsuyoku.pushup.BodySide
import com.tsuyoku.pushup.Landmarks
import kotlin.math.abs
import kotlin.math.roundToInt

private const val LK = 0.5f
private const val SMOOTH_MS = 80.0

// ---------------- Squats ----------------

/** Side view. Standing: knee at least [standDeg]; bottom: knee at or below [depthDeg]. */
data class SquatConfig(
    val standDeg: Double = 160.0,
    val depthDeg: Double = 100.0,
    /** Lowest standing knee accepted as the start; your own calibrated stand can lower [standDeg] to this. */
    val standFloorDeg: Double = 150.0,
    val startToleranceDeg: Double = 10.0,
    val cycle: CycleConfig = CycleConfig(),
    /** Sitting (Part 1g): back at least this upright... */
    val sitTorsoDeg: Double = 72.0,
    /** ...with the hips this many thigh lengths behind the heel, for [sitConfirmMs]. */
    val sitHipsBehind: Double = 0.6,
    val sitConfirmMs: Long = 400,
    /** Or a stop at the bottom this long with the hips moving less than [sitStillBand] thigh lengths. */
    val sitStillMs: Long = 8_000,
    val sitStillBand: Double = 0.04,
) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> SquatConfig(depthDeg = 110.0, startToleranceDeg = StartHold.toleranceDeg(l))
            Strictness.STANDARD -> SquatConfig()
            Strictness.STRICT -> SquatConfig(depthDeg = 90.0, startToleranceDeg = StartHold.toleranceDeg(l))
        }
    }
}

class SquatTracker(internal val config: SquatConfig = SquatConfig()) : TwoPositionTracker(config.cycle) {
    override val type = ExerciseType.SQUAT
    override val setupHint = "Put the phone at hip height 2-3 m to your side so your whole body, feet included, is in frame."
    private val smoother = AngleSmoother(SMOOTH_MS)
    private val sides = SideLock()
    private var deepest = 180.0
    /** When the supported (chair) pose started, and when the bottom stop started, with the hip height there. */
    private var supportedSince: Long? = null
    private var stillSince: Long? = null
    private var stillHipY = 0.0
    override val requiredJoints = FrameCheck.bothSides { FrameCheck.leg(it) + FrameCheck.arm(it).take(1) }

    override fun read(frame: PoseFrame): Reading? {
        val p = frame.keypoints
        val t = frame.timestampMs
        val side = BodySignals.lockedLegSide(sides, p, LK) ?: return null
        val raw = BodySignals.knee(p, side, LK) ?: return null
        // Upright torso: rules out counting knee bends while lying or sitting on the floor.
        val torso = BodySignals.torsoRaise(p, side, LK) ?: return null
        val knee = smoother.add(raw, t)
        deepest = minOf(deepest, knee)
        val upright = torso >= 45
        val stand = StartHold.calibrateHigh(config.standDeg, calibration, config.startToleranceDeg, config.standFloorDeg)
        val sitting = sittingCheck(p, side, knee, torso, t)
        return Reading(
            atStart = upright && knee >= stand,
            atTarget = upright && knee <= config.depthDeg && sitting == null,
            startPose = upright && knee >= config.standFloorDeg,
            value = knee, raw = raw, marks = listOf(config.depthDeg, config.standDeg),
            chains = listOf(BodySignals.leg(side)), anchor = Landmarks.knee(side),
            debug = listOf("knee ${knee.roundToInt()}° (stand ≥ ${config.standDeg.roundToInt()}, depth ≤ ${config.depthDeg.roundToInt()})", "torso ${torso.roundToInt()}°") +
                listOfNotNull(sitting?.let { "sitting: $it" }),
            blocker = if (!upright) "Stand up tall to start" else null,
            cancel = sitting?.let { "Not counted: $it" },
        )
    }

    /**
     * Part 1g: a chair or bench takes your weight, which the camera can't see. Two signs that
     * can be seen, neither of which a free squat (slow or paused) shows:
     *  - balance: hips far behind your heels while your back stays upright. Without support you
     *    would fall backwards; a free squat leans forward to keep its weight over the feet.
     *  - a long, motionless stop at the bottom ([SquatConfig.sitStillMs], much longer than a paused squat).
     * Returns why it looks like sitting, or null.
     */
    private fun sittingCheck(p: Map<Int, com.tsuyoku.pushup.Keypoint>, side: com.tsuyoku.pushup.BodySide, knee: Double, torso: Double, t: Long): String? {
        val thigh = BodySignals.thigh(p, side, LK) ?: return null
        val hipX = BodySignals.x(p, Landmarks.hip(side), LK) ?: return null
        val hipY = BodySignals.y(p, Landmarks.hip(side), LK) ?: return null
        val kneeX = BodySignals.x(p, Landmarks.knee(side), LK) ?: return null
        val ankleX = BodySignals.x(p, Landmarks.ankle(side), LK) ?: return null
        val low = knee <= config.depthDeg + 15
        val fwd = if (kneeX >= hipX) 1.0 else -1.0
        val behind = (ankleX - hipX) * fwd / thigh
        val supported = low && torso >= config.sitTorsoDeg && behind >= config.sitHipsBehind
        supportedSince = if (supported) supportedSince ?: t else null
        if (supportedSince != null && t - supportedSince!! >= config.sitConfirmMs) return "that looks like sitting on something. Squat without support"
        if (low && stillSince != null && kotlin.math.abs(hipY - stillHipY) <= config.sitStillBand * thigh) {
            if (t - stillSince!! >= config.sitStillMs) return "a long still stop at the bottom looks like sitting. Keep pauses under ${config.sitStillMs / 1000} s"
        } else if (low) { stillSince = t; stillHipY = hipY } else stillSince = null
        return null
    }

    override val notVisibleStatus = "Turn side-on so your hip, knee and ankle are in frame"
    override val startStatus = "Stand tall to start"
    override val goStatus = "Squat down"
    override val returnStatus = "Good depth, stand up"
    override fun incompleteMessage() = "Not counted: reached ${deepest.roundToInt()}°, go below ${config.depthDeg.roundToInt()}°".also { deepest = 180.0 }
    override fun countedMessage(n: Int) = "Squat $n".also { deepest = 180.0 }
    override fun resetSignalsOnCancel() { deepest = 180.0; supportedSince = null; stillSince = null }
    override fun resetSignals() { smoother.reset(); deepest = 180.0; sides.reset(); supportedSince = null; stillSince = null }
}

// ---------------- Sit-ups ----------------

/** Side view. Down: torso within [downDeg] of the floor; up: torso raised [upDeg]; knees bent to [kneeMaxDeg] or less. */
data class SitUpConfig(
    val downDeg: Double = 25.0,
    val upDeg: Double = 65.0,
    val kneeMaxDeg: Double = 130.0,
    /** Highest torso raise accepted as lying back at the start (your own calibration can raise [downDeg] to this). */
    val downCeilingDeg: Double = 35.0,
    val startToleranceDeg: Double = 10.0,
    val cycle: CycleConfig = CycleConfig(),
) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> SitUpConfig(upDeg = 55.0, startToleranceDeg = StartHold.toleranceDeg(l))
            Strictness.STANDARD -> SitUpConfig()
            Strictness.STRICT -> SitUpConfig(upDeg = 75.0, startToleranceDeg = StartHold.toleranceDeg(l))
        }
    }
}

class SitUpTracker(internal val config: SitUpConfig = SitUpConfig()) : TwoPositionTracker(config.cycle) {
    override val type = ExerciseType.SIT_UP
    override val setupHint = "Put the phone on the floor 2 m to your side so your head, hips and feet are in frame."
    private val smoother = AngleSmoother(SMOOTH_MS)
    private var highest = 0.0
    private var lastKnee: Double? = null
    private val sides = SideLock()
    override val requiredJoints = FrameCheck.bothSides { FrameCheck.arm(it).take(1) + FrameCheck.leg(it) }

    override fun read(frame: PoseFrame): Reading? {
        val p = frame.keypoints
        val side = BodySignals.lockedLegSide(sides, p, LK) ?: return null
        val raw = BodySignals.torsoRaise(p, side, LK) ?: return null
        val knee = BodySignals.knee(p, side, LK) ?: return null
        lastKnee = knee
        val torso = smoother.add(raw, frame.timestampMs)
        highest = maxOf(highest, torso)
        val bent = knee <= config.kneeMaxDeg
        val down = StartHold.calibrateLow(config.downDeg, calibration, config.startToleranceDeg, config.downCeilingDeg)
        return Reading(
            atStart = torso <= down,
            atTarget = bent && torso >= config.upDeg,
            startPose = torso <= config.downCeilingDeg,
            value = torso, raw = raw, marks = listOf(config.downDeg, config.upDeg),
            chains = listOf(listOf(Landmarks.shoulder(side), Landmarks.hip(side), Landmarks.knee(side))), anchor = Landmarks.hip(side),
            debug = listOf("torso ${torso.roundToInt()}° (down ≤ ${config.downDeg.roundToInt()}, up ≥ ${config.upDeg.roundToInt()})", "knee ${knee.roundToInt()}° (≤ ${config.kneeMaxDeg.roundToInt()})"),
            blocker = if (!bent) "Bend your knees, feet flat" else null,
        )
    }

    override val notVisibleStatus = "Lie side-on so your shoulder, hip, knee and ankle are in frame"
    override val startStatus = "Lie back, shoulders to the floor"
    override val goStatus = "Sit up"
    override val returnStatus = "Good, lower your shoulders back down"
    override fun incompleteMessage() = (if ((lastKnee ?: 0.0) > config.kneeMaxDeg) "Not counted: bend your knees"
        else "Not counted: raised ${highest.roundToInt()}°, sit up past ${config.upDeg.roundToInt()}°").also { highest = 0.0 }
    override fun countedMessage(n: Int) = "Sit-up $n".also { highest = 0.0 }
    override fun resetSignals() { smoother.reset(); highest = 0.0; sides.reset() }
}

// ---------------- Dips ----------------

/**
 * Dips on bars. The hands must stay put (they're on the bars) while the shoulders drop by at
 * least [dropMin] upper-arm lengths; top: elbows at [lockoutDeg]+, bottom: at [depthDeg] or less.
 */
data class DipConfig(
    val lockoutDeg: Double = 150.0,
    val depthDeg: Double = 90.0,
    val dropMin: Double = 0.35,
    /** Lowest elbow accepted as the start; your own calibrated lockout can lower [lockoutDeg] to this. */
    val lockoutFloorDeg: Double = 135.0,
    val startToleranceDeg: Double = 10.0,
    val cycle: CycleConfig = CycleConfig(),
) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> DipConfig(lockoutDeg = 145.0, depthDeg = 100.0, startToleranceDeg = StartHold.toleranceDeg(l))
            Strictness.STANDARD -> DipConfig()
            Strictness.STRICT -> DipConfig(lockoutDeg = 160.0, depthDeg = 80.0, startToleranceDeg = StartHold.toleranceDeg(l))
        }
    }
}

class DipTracker(internal val config: DipConfig = DipConfig()) : TwoPositionTracker(config.cycle) {
    override val type = ExerciseType.DIP
    override val setupHint = "Put the phone 2-3 m to your side at chest height so the bars, your arms and hips are in frame."
    private val smoother = AngleSmoother(SMOOTH_MS)
    private var deepest = 180.0
    /** Where the wrists and shoulders were at the last lockout (image y). */
    private var handsY: Double? = null
    private var topShoulderY: Double? = null
    private var handsMoved = false
    private val sides = SideLock()
    override val requiredJoints = FrameCheck.bothSides { FrameCheck.arm(it) }

    override fun read(frame: PoseFrame): Reading? {
        val p = frame.keypoints
        val side = BodySignals.lockedArmSide(sides, p, LK) ?: return null
        val raw = BodySignals.elbow(p, side, LK) ?: return null
        val wy = BodySignals.y(p, Landmarks.wrist(side), LK) ?: return null
        val sy = BodySignals.y(p, Landmarks.shoulder(side), LK) ?: return null
        val arm = BodySignals.upperArm(p, side, LK) ?: return null
        val elbow = smoother.add(raw, frame.timestampMs)
        deepest = minOf(deepest, elbow)
        val supporting = wy > sy // hands below the shoulders, as on dip bars
        val lockout = StartHold.calibrateHigh(config.lockoutDeg, calibration, config.startToleranceDeg, config.lockoutFloorDeg)
        val locked = supporting && elbow >= lockout
        if (locked) { handsY = wy; topShoulderY = sy; handsMoved = false }
        handsY?.let { if (abs(wy - it) > 0.5 * arm) handsMoved = true }
        val drop = topShoulderY?.let { (sy - it) / arm } ?: 0.0
        return Reading(
            atStart = locked,
            atTarget = supporting && !handsMoved && elbow <= config.depthDeg && drop >= config.dropMin,
            startPose = supporting && elbow >= config.lockoutFloorDeg,
            value = elbow, raw = raw, marks = listOf(config.depthDeg, config.lockoutDeg),
            chains = listOf(BodySignals.arm(side)), anchor = Landmarks.elbow(side),
            debug = listOf("elbow ${elbow.roundToInt()}° (top ≥ ${config.lockoutDeg.roundToInt()}, bottom ≤ ${config.depthDeg.roundToInt()})",
                "shoulder drop ${"%.2f".format(drop)} (≥ ${config.dropMin})", "hands ${if (handsMoved) "moved" else "fixed"}"),
            blocker = when {
                !supporting -> "Support yourself on the bars"
                handsMoved -> "Keep your hands on the bars"
                else -> null
            },
        )
    }

    override val notVisibleStatus = "Turn side-on so your shoulder, elbow and wrist are in frame"
    override val startStatus = "Lock out your arms on the bars to start"
    override val goStatus = "Lower down"
    override val returnStatus = "Good depth, press back up"
    override fun incompleteMessage() = when {
        handsMoved -> "Not counted: keep your hands on the bars"
        else -> "Not counted: reached ${deepest.roundToInt()}°, go below ${config.depthDeg.roundToInt()}°"
    }.also { deepest = 180.0 }
    override fun countedMessage(n: Int) = "Dip $n".also { deepest = 180.0 }
    override fun resetSignals() { smoother.reset(); deepest = 180.0; handsY = null; topShoulderY = null; handsMoved = false; sides.reset() }
}

// ---------------- Lunges ----------------

/**
 * Side view. Standing: both knees at [standDeg]+. Bottom: front knee at [depthDeg] or less, back
 * knee bent too, feet split at least [splitMin] thigh lengths apart. Each leg is counted.
 */
data class LungeConfig(
    val standDeg: Double = 160.0,
    val depthDeg: Double = 100.0,
    val backKneeMax: Double = 140.0,
    val splitMin: Double = 0.8,
    /** Lowest standing knee accepted as the start; your own calibrated stand can lower [standDeg] to this. */
    val standFloorDeg: Double = 150.0,
    val startToleranceDeg: Double = 10.0,
    val cycle: CycleConfig = CycleConfig(),
) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> LungeConfig(depthDeg = 110.0, startToleranceDeg = StartHold.toleranceDeg(l))
            Strictness.STANDARD -> LungeConfig()
            Strictness.STRICT -> LungeConfig(depthDeg = 95.0, startToleranceDeg = StartHold.toleranceDeg(l))
        }
    }
}

class LungeTracker(internal val config: LungeConfig = LungeConfig()) : TwoPositionTracker(config.cycle) {
    override val type = ExerciseType.LUNGE
    override val setupHint = "Put the phone at hip height 2-3 m to your side so both legs and feet are in frame."
    private val left = AngleSmoother(SMOOTH_MS)
    private val right = AngleSmoother(SMOOTH_MS)
    private var deepest = 180.0
    private var frontAtBottom: BodySide? = null
    var leftCount = 0
        private set
    var rightCount = 0
        private set
    private var lastSplit = 0.0
    override val requiredJoints = listOf(FrameCheck.leg(BodySide.LEFT) + FrameCheck.leg(BodySide.RIGHT))

    override fun read(frame: PoseFrame): Reading? {
        val p = frame.keypoints
        val lRaw = BodySignals.knee(p, BodySide.LEFT, LK) ?: return null
        val rRaw = BodySignals.knee(p, BodySide.RIGHT, LK) ?: return null
        val thigh = maxOf(BodySignals.thigh(p, BodySide.LEFT, LK) ?: 0.0, BodySignals.thigh(p, BodySide.RIGHT, LK) ?: 0.0).takeIf { it > 1.0 } ?: return null
        val la = BodySignals.x(p, Landmarks.LEFT_ANKLE, LK) ?: return null
        val ra = BodySignals.x(p, Landmarks.RIGHT_ANKLE, LK) ?: return null
        val l = left.add(lRaw, frame.timestampMs)
        val r = right.add(rRaw, frame.timestampMs)
        val front = if (l <= r) BodySide.LEFT else BodySide.RIGHT
        val frontKnee = minOf(l, r)
        val backKnee = maxOf(l, r)
        val split = abs(la - ra) / thigh
        lastSplit = split
        deepest = minOf(deepest, frontKnee)
        val atBottom = frontKnee <= config.depthDeg && backKnee <= config.backKneeMax && split >= config.splitMin
        if (atBottom) frontAtBottom = front
        val stand = StartHold.calibrateHigh(config.standDeg, calibration, config.startToleranceDeg, config.standFloorDeg)
        return Reading(
            atStart = l >= stand && r >= stand,
            atTarget = atBottom,
            startPose = l >= config.standFloorDeg && r >= config.standFloorDeg,
            startValue = minOf(l, r),
            value = frontKnee, raw = minOf(lRaw, rRaw), marks = listOf(config.depthDeg, config.standDeg),
            chains = listOf(BodySignals.leg(BodySide.LEFT), BodySignals.leg(BodySide.RIGHT)), anchor = Landmarks.knee(front),
            debug = listOf("left knee ${l.roundToInt()}°  right ${r.roundToInt()}°", "split ${"%.2f".format(split)} (≥ ${config.splitMin})", "left $leftCount  right $rightCount"),
            blocker = if (frontKnee <= config.depthDeg && split < config.splitMin) "Step one foot forward into a lunge" else null,
        )
    }

    override fun onCounted() {
        when (frontAtBottom) {
            BodySide.LEFT -> leftCount++
            BodySide.RIGHT -> rightCount++
            null -> Unit
        }
        frontAtBottom = null
    }

    override val notVisibleStatus = "Turn side-on so both legs and feet are in frame"
    override val startStatus = "Stand tall, feet together"
    override val goStatus = "Step and lower into a lunge"
    override val returnStatus = "Good depth, push back up"
    override fun incompleteMessage() = (if (lastSplit < config.splitMin && deepest <= config.depthDeg) "Not counted: step into a split stance, that was a squat"
        else "Not counted: front knee reached ${deepest.roundToInt()}°, go below ${config.depthDeg.roundToInt()}°").also { deepest = 180.0 }
    override fun countedMessage(n: Int) = "Lunge $n (left ${leftCount}, right ${rightCount})".also { deepest = 180.0 }
    override fun resetSignals() { left.reset(); right.reset(); deepest = 180.0; frontAtBottom = null }

    override fun reset() {
        super.reset()
        leftCount = 0
        rightCount = 0
    }
}

// ---------------- Plank ----------------

/**
 * Side view timer. Runs only while the body line (shoulder-hip-ankle) is at least
 * [straightDeg], the body is within [maxTiltDeg] of level, and the shoulders are over the
 * elbows or hands (so lying flat on the floor doesn't count). Count = whole seconds held.
 */
data class PlankConfig(val straightDeg: Double = 160.0, val maxTiltDeg: Double = 30.0) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> PlankConfig(straightDeg = 150.0)
            Strictness.STANDARD -> PlankConfig()
            Strictness.STRICT -> PlankConfig(straightDeg = 168.0)
        }
    }
}

class PlankTracker(internal val config: PlankConfig = PlankConfig()) : ExerciseTracker {
    override val type = ExerciseType.PLANK
    override val setupHint = "Put the phone on the floor 2 m to your side so your shoulders, hips and ankles are in frame."
    private val smoother = AngleSmoother(SMOOTH_MS)
    private val sides = SideLock()
    /** The timer starts once good form has been held for a second (that second is counted). */
    private val hold = StartHold(steadyBand = 10.0)
    private val brokenFor = FormGrace()
    private var heldMs = 0L
    private var lastMs: Long? = null
    private var holding = false
    private var lastAnnounced = 0
    override val count: Int get() = (heldMs / 1000).toInt()

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val p = frame.keypoints
        val t = frame.timestampMs
        val side = BodySignals.lockedLineSide(sides, p, LK)
        val raw = side?.let { BodySignals.bodyLine(p, it, LK) }
        val line = raw?.let { smoother.add(it, t) }
        val tilt = side?.let { BodySignals.bodyTilt(p, it, LK) }
        val supported = side?.let { s ->
            val sy = BodySignals.y(p, Landmarks.shoulder(s), LK)
            val ey = BodySignals.y(p, Landmarks.elbow(s), LK)
            val arm = BodySignals.upperArm(p, s, LK)
            if (sy != null && ey != null && arm != null) ey - sy >= 0.5 * arm else null
        }
        // Hips above or below the shoulder-ankle line, for the reason given when form breaks.
        val hipSag = side?.let { s ->
            val sx = BodySignals.x(p, Landmarks.shoulder(s), LK); val sy = BodySignals.y(p, Landmarks.shoulder(s), LK)
            val ax = BodySignals.x(p, Landmarks.ankle(s), LK); val ay = BodySignals.y(p, Landmarks.ankle(s), LK)
            val hx = BodySignals.x(p, Landmarks.hip(s), LK); val hy = BodySignals.y(p, Landmarks.hip(s), LK)
            if (sx != null && sy != null && ax != null && ay != null && hx != null && hy != null && ax != sx) {
                val lineY = sy + (ay - sy) * (hx - sx) / (ax - sx)
                hy - lineY // positive = hips below the line (sagging)
            } else null
        }
        val form = line != null && tilt != null && supported == true && line >= config.straightDeg && tilt <= config.maxTiltDeg
        var event: TrackerEvent? = null
        if (line != null) {
            if (hold.update(form, line, t)) { heldMs += hold.holdMs; event = TrackerEvent.ready("Ready, timing your plank") }
        } else hold.unseen(t)
        val ok = form && hold.accepted
        val prev = lastMs
        if (ok && holding && prev != null) heldMs += (t - prev).coerceIn(0, 500)
        holding = ok
        lastMs = t
        val why = when {
            p.isEmpty() -> "No person detected"
            line == null || tilt == null -> FrameCheck.describe(frame, FrameCheck.bothSides { listOf(FrameCheck.arm(it)[0], FrameCheck.leg(it)[0], FrameCheck.leg(it)[2]) }, LK)
                ?: "Turn side-on so your shoulders, hips and ankles are in frame"
            supported != true -> "Get up onto your forearms or hands"
            tilt > config.maxTiltDeg -> "Get your body level with the floor"
            line < config.straightDeg && (hipSag ?: 0.0) > 0 -> "Hips are sagging, lift them in line"
            line < config.straightDeg -> "Hips are too high, lower them in line"
            else -> null
        }
        // A jittery frame or two doesn't pause: form must stay broken for a moment first.
        if (brokenFor.update(hold.accepted && !form, t) && why != null && count > 0) event = TrackerEvent.Feedback("Timer paused: $why")
        // Speak every 10 seconds held.
        if (count >= lastAnnounced + 10) {
            lastAnnounced = count - count % 10
            event = TrackerEvent.Counted(count, "$count seconds", 10_000)
        }
        val tone = if (ok) Tone.TARGET else if (line != null) Tone.BETWEEN else Tone.NEUTRAL
        fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "–"
        return TrackerUpdate(
            count = count,
            phaseLabel = if (!hold.accepted) "HOLD STILL" else if (ok) "HOLD" else "PAUSED",
            phaseTone = if (ok) Tone.TARGET else Tone.NEUTRAL,
            status = why ?: if (hold.accepted) "Holding, keep a straight line" else "Good, hold it for a second to start",
            event = event,
            highlight = side?.let { Highlight(listOf(BodySignals.line(it)), tone, deg(line), Landmarks.hip(it)) },
            gauge = Gauge(line, raw, 180.0, listOf(config.straightDeg), tone),
            startProgress = if (hold.accepted) null else hold.progress,
            debugLines = listOf("body line ${deg(line)} (≥ ${config.straightDeg.roundToInt()})", "tilt ${deg(tilt)} (≤ ${config.maxTiltDeg.roundToInt()})", "supported $supported"),
            trace = "line=${deg(line)} tilt=${deg(tilt)} ok=$ok held=${heldMs}ms",
        )
    }

    override fun skipStartHold() = hold.skip()
    override fun reset() { heldMs = 0; lastAnnounced = 0; resetTracking() }
    override fun resetTracking() { smoother.reset(); lastMs = null; holding = false; hold.reset(); sides.reset(); brokenFor.reset() }
}

/**
 * True once (per break) when a hold's form has been broken for at least [graceMs]: single
 * jittery frames shouldn't announce "Timer paused".
 */
internal class FormGrace(private val graceMs: Long = 400) {
    private var since: Long? = null
    private var told = false
    fun update(broken: Boolean, t: Long): Boolean {
        if (!broken) { since = null; told = false; return false }
        val s = since ?: t.also { since = it }
        if (!told && t - s >= graceMs) { told = true; return true }
        return false
    }
    fun reset() { since = null; told = false }
}

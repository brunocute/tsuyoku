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
import com.tsuyoku.exercise.PoseSignals
import com.tsuyoku.exercise.Tone
import com.tsuyoku.exercise.TrackerEvent
import com.tsuyoku.exercise.TrackerUpdate
import com.tsuyoku.pushup.AngleSmoother
import com.tsuyoku.pushup.BodySide
import com.tsuyoku.pushup.Landmarks
import kotlin.math.abs
import kotlin.math.roundToInt

// Phase 4: exercises one phone camera can judge reliably (big, clear joint movements).
// Adding one = a config with forLevel, a tracker, a trackerFor line, an ExerciseType and tests.

private const val LK = 0.5f

// ---------------- Jumping jacks (front view) ----------------

/**
 * Closed: hands below the shoulders, feet within [closedFeet] shoulder widths. Open: hands
 * [handsAbove] shoulder widths above the shoulders, feet at least [openFeet] widths apart.
 *
 * Fast jacks (2 a second) can show the open position for a single camera frame, and the hands
 * usually peak a moment before the feet. So the open position is latched: once the hands and the
 * feet have each reached open since you left the closed stance, the rep is open, even if they
 * never did so in the same frame. Jitter can't fake that: both signals are median-filtered and
 * smoothed, and both must travel the whole way (hands from below the shoulders to overhead, feet
 * from together to wide).
 */
data class JumpingJackConfig(
    val handsAbove: Double = 0.6,
    val openFeet: Double = 1.5,
    val closedFeet: Double = 1.0,
    /**
     * The rep time is measured from leaving the closed stance to getting back to it, which is only
     * about half of a jack; 400 ms there dropped every jack faster than about 0.7 s. 200 ms is still
     * far quicker than anyone can jump out and back in.
     */
    val cycle: CycleConfig = CycleConfig(framesToConfirm = 1, minRepDurationMs = 200, minAttemptMs = 150),
) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> JumpingJackConfig(handsAbove = 0.3, openFeet = 1.3)
            Strictness.STANDARD -> JumpingJackConfig()
            Strictness.STRICT -> JumpingJackConfig(handsAbove = 0.9, openFeet = 1.8)
        }

        /** Knees sit about two thirds as far apart as the ankles in a jack: the scale used when the feet are out of frame. */
        const val KNEE_TO_ANKLE = 1.5
        /** The elbow is about half way from shoulder to hand: the scale used for a blurred hand. */
        const val ELBOW_TO_HAND = 2.0
    }
}

class JumpingJackTracker(internal val config: JumpingJackConfig = JumpingJackConfig()) : TwoPositionTracker(config.cycle, steadyBand = 0.15) {
    override val type = ExerciseType.JUMPING_JACK
    override val setupHint = "Face the phone from 2-3 m away so your whole body, hands and feet, is in frame."
    private val hands = AngleSmoother(45.0)
    private val feet = AngleSmoother(45.0)
    private var bestHands = -9.0
    private var bestFeet = 0.0
    /** Highest hands / widest feet since leaving the closed stance (the latch). */
    private var peakHands = -9.0
    private var peakFeet = 0.0
    /** Which body parts this frame was read from, for the "count may be off" note. */
    var source: String = ""
        private set
    override val requiredJoints = listOf(
        listOf(Landmarks.LEFT_SHOULDER, Landmarks.RIGHT_SHOULDER, Landmarks.LEFT_WRIST, Landmarks.RIGHT_WRIST, Landmarks.LEFT_ANKLE, Landmarks.RIGHT_ANKLE),
        listOf(Landmarks.LEFT_SHOULDER, Landmarks.RIGHT_SHOULDER, Landmarks.LEFT_ELBOW, Landmarks.RIGHT_ELBOW, Landmarks.LEFT_KNEE, Landmarks.RIGHT_KNEE),
    )

    /** One arm's raise in shoulder widths above the shoulders: the hand, or the elbow (scaled) when the hand is blurred. */
    private fun armRaise(p: Map<Int, com.tsuyoku.pushup.Keypoint>, side: BodySide, sy: Double, width: Double): Pair<Double, Boolean>? {
        BodySignals.y(p, Landmarks.wrist(side), LK)?.let { return (sy - it) / width to true }
        BodySignals.y(p, Landmarks.elbow(side), LK)?.let { return (sy - it) / width * JumpingJackConfig.ELBOW_TO_HAND to false }
        return null
    }

    override fun read(frame: PoseFrame): Reading? {
        val p = frame.keypoints
        val ls = p[Landmarks.LEFT_SHOULDER]?.takeIf { it.likelihood >= LK } ?: return null
        val rs = p[Landmarks.RIGHT_SHOULDER]?.takeIf { it.likelihood >= LK } ?: return null
        val sy = (ls.y + rs.y) / 2.0
        val width = abs(ls.x - rs.x).toDouble().takeIf { it > 1 } ?: return null
        val arms = BodySide.entries.mapNotNull { armRaise(p, it, sy, width) }
        if (arms.isEmpty()) return null
        val la = BodySignals.x(p, Landmarks.LEFT_ANKLE, LK)
        val ra = BodySignals.x(p, Landmarks.RIGHT_ANKLE, LK)
        val lk = BodySignals.x(p, Landmarks.LEFT_KNEE, LK)
        val rk = BodySignals.x(p, Landmarks.RIGHT_KNEE, LK)
        val fromFeet = la != null && ra != null
        val spread = when {
            fromFeet -> abs(la!! - ra!!)
            lk != null && rk != null -> abs(lk - rk) * JumpingJackConfig.KNEE_TO_ANKLE
            else -> return null // no legs in view: never count from the arms alone
        }
        val h = hands.add(arms.map { it.first }.average(), frame.timestampMs)
        val f = feet.add(spread / width, frame.timestampMs)
        source = buildString {
            if (arms.any { !it.second }) append("elbows")
            if (!fromFeet) { if (isNotEmpty()) append(" and "); append("knees") }
        }
        bestHands = maxOf(bestHands, h); bestFeet = maxOf(bestFeet, f)
        // Your own closed stance (calibrated while you stood still) may be a little wider than the default.
        val closedCeiling = minOf(1.25, config.openFeet - 0.25)
        val closed = StartHold.calibrateLow(config.closedFeet, calibration, 0.2, closedCeiling)
        val atStart = h < 0 && f <= closed
        if (atStart) { peakHands = -9.0; peakFeet = 0.0 } else { peakHands = maxOf(peakHands, h); peakFeet = maxOf(peakFeet, f) }
        val open = peakHands >= config.handsAbove && peakFeet >= config.openFeet
        return Reading(
            atStart = atStart,
            startPose = h < 0 && f <= closedCeiling,
            startValue = f,
            atTarget = open && !atStart,
            value = (h.coerceIn(-1.0, 2.0) + 1) * 60, raw = null, marks = listOf((config.handsAbove + 1) * 60),
            chains = PoseSignals.bothArms + listOf(BodySignals.leg(BodySide.LEFT), BodySignals.leg(BodySide.RIGHT)), anchor = Landmarks.LEFT_WRIST,
            debug = listOf("hands ${"%.2f".format(h)} (open ≥ ${config.handsAbove})", "feet ${"%.2f".format(f)} (open ≥ ${config.openFeet}, closed ≤ ${config.closedFeet})",
                "peak ${"%.2f".format(peakHands)} / ${"%.2f".format(peakFeet)}") + listOfNotNull(source.takeIf { it.isNotEmpty() }?.let { "from $it" }),
        )
    }

    override val notVisibleStatus = "Face the camera with your hands and feet in frame"
    override val startStatus = "Stand tall, arms by your sides, feet together"
    override val goStatus = "Jump out, hands overhead"
    override val returnStatus = "Back in, arms down"
    override fun incompleteMessage() = (if (bestHands < config.handsAbove) "Not counted: get your hands higher overhead"
        else "Not counted: jump your feet wider").also { bestHands = -9.0; bestFeet = 0.0 }
    override fun countedMessage(n: Int) = "Jumping jack $n".also { bestHands = -9.0; bestFeet = 0.0 }
    override fun resetSignals() { hands.reset(); feet.reset(); bestHands = -9.0; bestFeet = 0.0; peakHands = -9.0; peakFeet = 0.0; source = "" }
}

// ---------------- Glute bridges (side view, lying) ----------------

/** Down: hip (shoulder-hip-knee) at [downDeg] or less. Up: at [upDeg]+ with knees bent and shoulders on the floor. */
data class GluteBridgeConfig(
    val downDeg: Double = 135.0,
    val upDeg: Double = 165.0,
    val kneeMaxDeg: Double = 120.0,
    /** Highest hip angle accepted as hips down at the start (your own calibration can raise [downDeg] to this). Feet further away make a flatter start. */
    val downCeilingDeg: Double = 155.0,
    /** A rep also counts once the hips rise this far above your own start, if that is lower than [upDeg] (never below [minUpDeg]). */
    val liftDeg: Double = 25.0,
    val minUpDeg: Double = 150.0,
    val startToleranceDeg: Double = 10.0,
    val cycle: CycleConfig = CycleConfig(),
) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> GluteBridgeConfig(upDeg = 158.0, liftDeg = 20.0, startToleranceDeg = StartHold.toleranceDeg(l))
            Strictness.STANDARD -> GluteBridgeConfig()
            Strictness.STRICT -> GluteBridgeConfig(upDeg = 172.0, liftDeg = 32.0, minUpDeg = 160.0, startToleranceDeg = StartHold.toleranceDeg(l))
        }
    }
}

class GluteBridgeTracker(internal val config: GluteBridgeConfig = GluteBridgeConfig()) : TwoPositionTracker(config.cycle) {
    override val type = ExerciseType.GLUTE_BRIDGE
    override val setupHint = "Lie on your back, knees bent. Phone on the floor about 3 m to your side so your shoulders, hips and knees fit."
    private val smoother = AngleSmoother(80.0)
    private var highest = 0.0
    private val sides = SideLock()
    override val requiredJoints = FrameCheck.bothSides { FrameCheck.arm(it).take(1) + FrameCheck.leg(it) }

    override fun read(frame: PoseFrame): Reading? {
        val p = frame.keypoints
        val side = BodySignals.lockedLegSide(sides, p, LK) ?: return null
        val s = p[Landmarks.shoulder(side)]?.takeIf { it.likelihood >= LK } ?: return null
        val h = p[Landmarks.hip(side)]?.takeIf { it.likelihood >= LK } ?: return null
        val k = p[Landmarks.knee(side)]?.takeIf { it.likelihood >= LK } ?: return null
        val raw = com.tsuyoku.pushup.angleDegrees(s, h, k) ?: return null
        // Ankles on the floor are often hard to see: without them, don't insist on the knee check.
        val knee = BodySignals.knee(p, side, LK)
        val hip = smoother.add(raw, frame.timestampMs)
        highest = maxOf(highest, hip)
        // Lying: shoulders at about knee height or below, not standing or sitting up.
        val lying = s.y >= k.y - 0.6 * abs(h.x - k.x).coerceAtLeast(1f)
        val bent = knee == null || knee <= config.kneeMaxDeg
        val down = StartHold.calibrateLow(config.downDeg, calibration, config.startToleranceDeg, config.downCeilingDeg)
        val up = calibration?.let { minOf(config.upDeg, maxOf(config.minUpDeg, it + config.liftDeg)) } ?: config.upDeg
        return Reading(
            atStart = lying && bent && hip <= down,
            startPose = lying && bent && hip <= config.downCeilingDeg,
            atTarget = lying && bent && hip >= up,
            value = hip, raw = raw, marks = listOf(config.downDeg, config.upDeg),
            chains = listOf(listOf(Landmarks.shoulder(side), Landmarks.hip(side), Landmarks.knee(side))), anchor = Landmarks.hip(side),
            debug = listOf("hip ${hip.roundToInt()}° (down ≤ ${config.downDeg.roundToInt()}, up ≥ ${config.upDeg.roundToInt()})", "knee ${knee?.roundToInt() ?: "?"}°", "up ≥ ${up.roundToInt()}", "lying $lying"),
            blocker = when { !lying -> "Lie on your back to start"; !bent -> "Bend your knees, feet flat"; else -> null },
        )
    }

    override val notVisibleStatus = "Lie side-on so your shoulder, hip, knee and ankle are in frame"
    override val startStatus = "Lie back, knees bent, hips down"
    override val goStatus = "Drive your hips up"
    override val returnStatus = "Good, lower your hips"
    override fun incompleteMessage() = "Not counted: lift your hips a little higher".also { highest = 0.0 }
    override fun countedMessage(n: Int) = "Bridge $n".also { highest = 0.0 }
    override fun resetSignals() { smoother.reset(); highest = 0.0; sides.reset() }
}

// ---------------- Wall sit (side view timer) ----------------

/** Timer runs while the knee is between [minKneeDeg] and [maxKneeDeg] and the back is upright. Count = seconds. */
/**
 * [minHipBehind] / [minShoulderBehind]: how far behind the heel (in thigh lengths) the hip and
 * shoulder must be. With an upright back that can't be balanced without a wall behind you, so
 * a free squat (hips over the feet, or torso leaning forward) doesn't count. [driftThighs]: how
 * far the back or feet may move from where they were at the start before it pauses.
 */
data class WallSitConfig(
    val maxKneeDeg: Double = 105.0,
    val minKneeDeg: Double = 70.0,
    val minTorsoDeg: Double = 70.0,
    val minHipBehind: Double = 0.55,
    val minShoulderBehind: Double = 0.4,
    val driftThighs: Double = 0.3,
) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> WallSitConfig(maxKneeDeg = 115.0)
            Strictness.STANDARD -> WallSitConfig()
            Strictness.STRICT -> WallSitConfig(maxKneeDeg = 97.0)
        }
    }
}

class WallSitTracker(internal val config: WallSitConfig = WallSitConfig()) : ExerciseTracker {
    override val type = ExerciseType.WALL_SIT
    override val setupHint = "Put your back on the wall. Phone at knee height 2 m to your side, hips, knees and ankles in frame."
    private val smoother = AngleSmoother(80.0)
    private val sides = SideLock()
    /** The timer starts once the position has been held for a second (that second is counted). */
    private val hold = StartHold(steadyBand = 10.0)
    private val brokenFor = FormGrace()
    private var heldMs = 0L
    private var lastMs: Long? = null
    private var holding = false
    private var announced = 0
    /** Where hip, shoulder and ankle were when the hold was accepted (the wall line), in pixels. */
    private var wall: DoubleArray? = null
    override val count: Int get() = (heldMs / 1000).toInt()

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val p = frame.keypoints
        val t = frame.timestampMs
        val side = BodySignals.lockedLegSide(sides, p, LK)
        val raw = side?.let { BodySignals.knee(p, it, LK) }
        val knee = raw?.let { smoother.add(it, t) }
        val torso = side?.let { BodySignals.torsoRaise(p, it, LK) }
        // Support behind: hips and shoulders clearly behind the heel (inferred from the pose; the
        // camera can't see the wall itself).
        val xs = side?.let {
            listOf(Landmarks.hip(it), Landmarks.shoulder(it), Landmarks.ankle(it), Landmarks.knee(it)).map { id -> BodySignals.x(p, id, LK) }
        }
        val thighLen = side?.let { BodySignals.thigh(p, it, LK) }
        var behind = false
        var drifted = false
        if (xs != null && xs.all { it != null } && thighLen != null && thighLen > 1.0) {
            val (hipX, shX, ankX, kneeX) = xs.map { it!! }
            val fwd = if (kneeX >= hipX) 1.0 else -1.0
            behind = (ankX - hipX) * fwd >= config.minHipBehind * thighLen && (ankX - shX) * fwd >= config.minShoulderBehind * thighLen
            wall?.let { w ->
                val lim = config.driftThighs * thighLen
                drifted = abs(hipX - w[0]) > lim || abs(shX - w[1]) > lim || abs(ankX - w[2]) > lim
            }
        }
        val inPose = knee != null && torso != null && knee in config.minKneeDeg..config.maxKneeDeg && torso >= config.minTorsoDeg
        val form = inPose && behind && !drifted
        var event: TrackerEvent? = null
        if (drifted && hold.accepted) {
            // Back, feet or phone moved off the line: pause and learn it again once settled.
            hold.reset(); wall = null
            event = TrackerEvent.Feedback("Timer paused: Back on the wall")
        }
        if (knee != null) {
            if (hold.update(form, knee, t)) {
                heldMs += hold.holdMs
                event = TrackerEvent.ready("Ready, timing your wall sit")
                if (xs != null && xs.all { it != null }) wall = doubleArrayOf(xs[0]!!, xs[1]!!, xs[2]!!)
            }
        } else hold.unseen(t)
        val ok = form && hold.accepted
        val prev = lastMs
        if (ok && holding && prev != null) heldMs += (t - prev).coerceIn(0, 500)
        holding = ok; lastMs = t
        val why = when {
            p.isEmpty() -> "No person detected"
            knee == null || torso == null -> FrameCheck.describe(frame, FrameCheck.bothSides { FrameCheck.arm(it).take(1) + FrameCheck.leg(it) }, LK)
                ?: "Turn side-on so your hip, knee and ankle are in frame"
            knee > config.maxKneeDeg -> "Slide lower, thighs level with the floor"
            knee < config.minKneeDeg -> "Too low, come up to thighs level"
            torso < config.minTorsoDeg -> "Back on the wall, sit up straight"
            drifted || !behind -> "Back on the wall"
            else -> null
        }
        if (brokenFor.update(hold.accepted && !form, t) && why != null && count > 0) event = TrackerEvent.Feedback("Timer paused: $why")
        if (count >= announced + 10) { announced = count - count % 10; event = TrackerEvent.Counted(count, "$count seconds", 10_000) }
        val tone = if (ok) Tone.TARGET else if (knee != null) Tone.BETWEEN else Tone.NEUTRAL
        return TrackerUpdate(
            count = count,
            phaseLabel = if (!hold.accepted) "HOLD STILL" else if (ok) "HOLD" else "PAUSED",
            phaseTone = if (ok) Tone.TARGET else Tone.NEUTRAL,
            status = why ?: if (hold.accepted) "Holding, keep your back on the wall" else if (knee == null) "Put your back on the wall" else "Good, hold it for a second to start",
            startProgress = if (hold.accepted) null else hold.progress,
            event = event,
            highlight = side?.let { Highlight(listOf(BodySignals.leg(it)), tone, knee?.let { k -> "${k.roundToInt()}°" }, Landmarks.knee(it)) },
            gauge = Gauge(knee, raw, 180.0, listOf(config.maxKneeDeg), tone),
            debugLines = listOf("knee ${knee?.roundToInt()}° (${config.minKneeDeg.roundToInt()}-${config.maxKneeDeg.roundToInt()})", "torso ${torso?.roundToInt()}° (≥ ${config.minTorsoDeg.roundToInt()})"),
            trace = "knee=${knee?.roundToInt()} torso=${torso?.roundToInt()} ok=$ok held=$heldMs",
        )
    }

    override fun skipStartHold() = hold.skip()
    override fun reset() { heldMs = 0; announced = 0; resetTracking() }
    override fun resetTracking() { smoother.reset(); lastMs = null; holding = false; hold.reset(); sides.reset(); brokenFor.reset(); wall = null }
}

// ---------------- High knees ----------------

/**
 * Front or side view. Each knee lift counts: the knee rises to within [liftBelow] thigh lengths
 * below the hip (negative = above the hip), then comes back down, while standing upright.
 */
data class HighKneesConfig(val liftBelow: Double = 0.15, val downBelow: Double = 0.7) {
    companion object {
        fun forLevel(l: Strictness) = when (l) {
            Strictness.RELAXED -> HighKneesConfig(liftBelow = 0.35)
            Strictness.STANDARD -> HighKneesConfig()
            Strictness.STRICT -> HighKneesConfig(liftBelow = -0.05)
        }
    }
}

class HighKneesTracker(internal val config: HighKneesConfig = HighKneesConfig()) : ExerciseTracker {
    override val type = ExerciseType.HIGH_KNEES
    override val setupHint = "Face the phone or stand side-on 2-3 m away so your hips, knees and feet are in frame."
    private val up = BooleanArray(2)
    private val armed = BooleanArray(2)
    private var best = 9.0
    /**
     * Standing thigh length per leg. From the front, a lifted thigh points at the camera and
     * looks shorter, so the yardstick is the longest recent thigh, slowly decaying.
     */
    private val refThigh = DoubleArray(2)
    /** Consecutive frames each knee has been up: one glitchy frame mustn't count a lift. */
    private val upFrames = IntArray(2)
    /** Counting starts once you've stood still, both knees down, for a second. */
    private val hold = StartHold(steadyBand = 0.15)
    override var count = 0
        private set

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val p = frame.keypoints
        var event: TrackerEvent? = null
        var shown: Double? = null
        var visible = false
        var allDownUpright = true
        for ((i, side) in BodySide.entries.withIndex()) {
            val hy = BodySignals.y(p, Landmarks.hip(side), LK) ?: continue
            val ky = BodySignals.y(p, Landmarks.knee(side), LK) ?: continue
            val seen = BodySignals.thigh(p, side, LK) ?: continue
            refThigh[i] = maxOf(refThigh[i] * 0.998, seen)
            val thigh = refThigh[i]
            val sy = BodySignals.y(p, Landmarks.shoulder(side), LK) ?: continue
            visible = true
            val below = (ky - hy) / thigh // ~1 standing, 0 at hip height
            val upright = sy < hy - 0.8 * thigh
            shown = minOf(shown ?: 9.0, below)
            if (!upright || below < config.downBelow) allDownUpright = false
            if (!hold.accepted) continue
            if (!upright) { armed[i] = false; up[i] = false; continue }
            if (below >= config.downBelow) {
                if (up[i]) {
                    count++
                    event = TrackerEvent.Counted(count, "High knee $count", 300)
                } else if (armed[i] && best < config.downBelow - 0.2 && best > config.liftBelow) {
                    event = TrackerEvent.Feedback("Not counted: lift your knee to hip height", rejected = true)
                }
                up[i] = false; armed[i] = true; best = 9.0
            } else if (armed[i]) {
                best = minOf(best, below)
                upFrames[i] = if (below <= config.liftBelow) upFrames[i] + 1 else 0
                if (upFrames[i] >= 2) up[i] = true
            }
            if (below >= config.downBelow) upFrames[i] = 0
        }
        val t = frame.timestampMs
        if (visible && shown != null) {
            if (hold.update(allDownUpright, shown, t)) event = TrackerEvent.ready()
        } else hold.unseen(t)
        val tone = if (up.any { it }) Tone.TARGET else if (visible) Tone.START else Tone.NEUTRAL
        return TrackerUpdate(
            count = count,
            phaseLabel = if (!hold.accepted) "HOLD STILL" else if (up.any { it }) "DOWN" else "LIFT",
            phaseTone = tone,
            status = when {
                !visible -> FrameCheck.describe(frame, FrameCheck.bothSides { FrameCheck.arm(it).take(1) + FrameCheck.leg(it).take(2) }, LK)
                    ?: "Hips, knees and shoulders must be in frame"
                !hold.accepted -> if (hold.progress > 0f) "Good, hold still" else "Stand tall, both feet down, to start"
                else -> "Drive each knee up to hip height"
            },
            startProgress = if (hold.accepted) null else hold.progress,
            event = event,
            highlight = Highlight(listOf(BodySignals.leg(BodySide.LEFT), BodySignals.leg(BodySide.RIGHT)), tone),
            gauge = shown?.let { Gauge((1.2 - it).coerceIn(0.0, 1.5) * 120, null, 180.0, listOf((1.2 - config.liftBelow) * 120), tone) },
            debugLines = listOf("lowest knee ${shown?.let { "%.2f".format(it) }} thighs below hip (lift ≤ ${config.liftBelow})"),
            trace = "knee=${shown} up=${up.toList()} n=$count",
        )
    }

    override fun skipStartHold() = hold.skip()
    override fun reset() { count = 0; resetTracking() }
    override fun resetTracking() { up.fill(false); armed.fill(false); best = 9.0; refThigh.fill(0.0); upFrames.fill(0); hold.reset() }
}

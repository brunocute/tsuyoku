package com.tsuyoku.pullup

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Strictness
import com.tsuyoku.exercise.ExerciseTracker
import com.tsuyoku.exercise.FrameCheck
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
import kotlin.math.roundToInt

data class DeadHangConfig(
    /** Smoothed mean elbow angle at or above this = straight arms. */
    val straightDeg: Double = 150.0,
    /** Shoulders at least this far below the bar (body-scale units): hanging long, not pulled up. */
    val minShoulderGap: Double = 0.8,
    /** Wrists this far above the shoulders (body-scale units) to take the bar lock. */
    val handsAboveShoulders: Double = 0.3,
    /** Feet count as off the ground once the ankles are this far above where they stood (body-scale units). */
    val feetLift: Double = 0.2,
    val minLikelihood: Float = 0.4f,
    val smoothingTimeConstantMs: Double = 80.0,
) {
    companion object {
        fun forLevel(level: Strictness) = when (level) {
            Strictness.RELAXED -> DeadHangConfig(straightDeg = 140.0)
            Strictness.STANDARD -> DeadHangConfig()
            Strictness.STRICT -> DeadHangConfig(straightDeg = 160.0)
        }
    }
}

/**
 * Front-view dead hang timer (UX.md A12). The clock runs only while all of these hold:
 * hands on a bar ([BarLock]: wrists above the shoulders and still), arms straight, shoulders
 * hanging well below the bar, and feet off the ground.
 *
 * Feet: the camera can't see the floor, so it remembers where your ankles were while you stood
 * (before grabbing the bar). On the bar they must be [DeadHangConfig.feetLift] above that. When
 * your feet are out of frame, or you were already hanging when the camera started, it can't
 * check them: the status says so and the hang is timed from your arms and the bar alone.
 * Count = whole seconds held.
 */
class DeadHangTracker(internal val config: DeadHangConfig = DeadHangConfig()) : ExerciseTracker {
    override val type = ExerciseType.DEAD_HANG
    override val setupHint = "Face the camera from 2–3 m in front of the bar, angled up so the bar, your arms and shoulders are in frame. Feet in frame too if you can."
    override val betaNote: String get() = "Beta: the camera can only check your feet when they're in frame."

    private val elbowSmoother = AngleSmoother(config.smoothingTimeConstantMs)
    private val barLock = BarLock()
    private val hold = StartHold(steadyBand = 10.0)
    private var heldMs = 0L
    private var lastMs: Long? = null
    private var holding = false
    private var lastAnnounced = 0
    private var brokenSince: Long? = null
    private var toldBroken = false
    /** Ankle heights seen while standing (not on the bar) in the last few seconds: the floor. */
    private val standing = ArrayDeque<Pair<Long, Double>>()
    /** The floor taken when the bar lock was last taken, or null if feet weren't seen standing. */
    private var floorY: Double? = null

    override val count: Int get() = (heldMs / 1000).toInt()

    /** Whether the last frame could check the feet (for the status and tests). */
    var feetChecked = false
        private set

    override fun onFrame(frame: PoseFrame): TrackerUpdate {
        val p = frame.keypoints
        val lk = config.minLikelihood
        val t = frame.timestampMs
        val elbowRaw = PoseSignals.meanElbowAngle(p, lk)
        val wristY = PoseSignals.wristY(p, lk)
        val shoulderY = PoseSignals.shoulderY(p, lk)
        val scale = PoseSignals.bodyScale(p, lk)
        val ankleY = PoseSignals.meanY(p, listOf(Landmarks.LEFT_ANKLE, Landmarks.RIGHT_ANKLE), lk)
        val measurable = elbowRaw != null && wristY != null && shoulderY != null && scale != null

        var elbow: Double? = null
        var gap: Double? = null
        var onBar = false
        var feetOff: Boolean? = null
        if (measurable) {
            val wasLocked = barLock.locked
            val handsUp = wristY!! < shoulderY!! - config.handsAboveShoulders * scale!!
            barLock.update(wristY, scale, handsUp, t)
            elbow = elbowSmoother.add(elbowRaw!!, t)
            val bar = barLock.barY
            if (bar == null) {
                // Standing: remember where the feet are.
                if (ankleY != null) standing.addLast(t to ankleY)
                while (standing.isNotEmpty() && t - standing.first().first > FLOOR_WINDOW_MS) standing.removeFirst()
                floorY = null
            } else {
                if (!wasLocked) floorY = standing.maxOfOrNull { it.second }
                onBar = true
                gap = (shoulderY - bar) / scale
                val floor = floorY
                feetOff = if (ankleY != null && floor != null) ankleY < floor - config.feetLift * scale else null
            }
        } else {
            elbowSmoother.reset()
        }
        feetChecked = feetOff != null
        val armsStraight = elbow != null && elbow >= config.straightDeg
        val hangingLow = gap != null && gap >= config.minShoulderGap
        val form = onBar && armsStraight && hangingLow && feetOff != false

        var event: TrackerEvent? = null
        if (measurable && elbow != null) {
            if (hold.update(form, elbow, t)) { heldMs += hold.holdMs; event = TrackerEvent.ready("Ready, timing your hang") }
        } else hold.unseen(t)
        val ok = form && hold.accepted
        val prev = lastMs
        if (ok && holding && prev != null) heldMs += (t - prev).coerceIn(0, 500)
        holding = ok
        lastMs = t

        val why = when {
            p.isEmpty() -> "No person detected"
            !measurable -> FrameCheck.describe(frame, PoseSignals.bothArms, lk)
                ?: "Face the camera: the bar, your arms and shoulders must be in frame"
            !onBar -> "Grab the bar and hang still for a moment"
            feetOff == false -> "Lift your feet off the ground"
            !armsStraight -> "Straighten your arms all the way"
            !hangingLow -> "Let your shoulders hang below the bar"
            else -> null
        }
        // Form broken for a moment (not a single jittery frame) pauses the timer, said once.
        val broken = hold.accepted && !form
        if (!broken) { brokenSince = null; toldBroken = false } else if (brokenSince == null) brokenSince = t
        if (broken && !toldBroken && t - (brokenSince ?: t) >= GRACE_MS && why != null && count > 0) {
            toldBroken = true
            event = TrackerEvent.Feedback("Timer paused: $why")
        }
        if (count >= lastAnnounced + 10) {
            lastAnnounced = count - count % 10
            event = TrackerEvent.Counted(count, "$count seconds", 10_000)
        }
        val tone = if (ok) Tone.TARGET else if (onBar) Tone.BETWEEN else Tone.NEUTRAL
        fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "–"
        fun num(v: Double?) = v?.let { "%.2f".format(it) } ?: "–"
        val holdingText = if (feetChecked) "Hanging, keep your arms straight" else "Hanging. Feet out of view, so they aren't checked"
        return TrackerUpdate(
            count = count,
            phaseLabel = if (!hold.accepted) "HOLD STILL" else if (ok) "HANG" else "PAUSED",
            phaseTone = if (ok) Tone.TARGET else Tone.NEUTRAL,
            status = why ?: if (hold.accepted) holdingText else "Good, hang still for a second to start",
            event = event,
            highlight = Highlight(PoseSignals.bothArms, tone, elbow?.let { "${it.roundToInt()}°" }, Landmarks.LEFT_ELBOW),
            gauge = Gauge(elbow, elbowRaw, 180.0, listOf(config.straightDeg), tone),
            startProgress = if (hold.accepted) null else if (onBar) hold.progress else 0f,
            debugLines = listOf(
                "elbow ${deg(elbow)} (≥ ${config.straightDeg.roundToInt()})",
                "shldr-bar ${num(gap)} (≥ ${num(config.minShoulderGap)})",
                "on bar ${if (onBar) "yes" else "no"}",
                "feet ${when (feetOff) { true -> "off"; false -> "down"; null -> "not checked" }} (floor ${num(floorY)})",
            ),
            trace = "elbow=${deg(elbow)} gap=${num(gap)} onBar=$onBar feet=$feetOff ok=$ok held=${heldMs}ms",
        )
    }

    override fun skipStartHold() = hold.skip()
    override fun reset() { heldMs = 0; lastAnnounced = 0; resetTracking() }
    override fun resetTracking() {
        elbowSmoother.reset(); barLock.release(); hold.reset(); standing.clear(); floorY = null
        lastMs = null; holding = false; brokenSince = null; toldBroken = false
    }

    private companion object {
        const val FLOOR_WINDOW_MS = 3_000L
        const val GRACE_MS = 400L
    }
}

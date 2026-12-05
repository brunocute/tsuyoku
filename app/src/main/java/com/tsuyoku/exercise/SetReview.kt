package com.tsuyoku.exercise

import com.tsuyoku.bodyweight.BodySignals
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.pushup.BodySide
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/**
 * Part 1c: after a set, the saved pose points (never video) are looked at again with plain pose
 * maths to find reps the live counter may have missed: a fast rep seen in too few frames, or a
 * rep cut short by a moment of lost tracking. You then accept or reject each one.
 *
 * The live counter needs each position held for two frames and drops a rep after 1.5 s without
 * tracking. Here every frame is available at once, so the same start and depth angles are used
 * with one-frame confirmation and a longer gap allowance. Nothing is invented: a candidate needs
 * real frames at the start, at depth and back at the start.
 */
object SetReview {
    /** One possible missed rep: when it started and ended (frame timestamps) and its deepest angle. */
    data class Candidate(val startMs: Long, val endMs: Long, val extremeDeg: Double)

    /**
     * The angles a rep is judged by. [deeperIsLower]: depth is a smaller angle (elbow, knee).
     * [start] is the top position, [target] the depth.
     */
    data class Thresholds(val start: Double, val target: Double, val deeperIsLower: Boolean)

    /** Longest review: the analysis stops here and whatever was found is offered. */
    const val MAX_MS = 120_000L
    /** Tracking gaps up to this long are bridged (the live counter drops a rep after 1.5 s). */
    const val GAP_MS = 2_500L
    /** A lone frame this far from both neighbours is a landmark glitch. */
    const val SPIKE_DEG = 35.0
    /** Faster than this, start to start, is noise however clean the angles look. */
    const val MIN_REP_MS = 250L

    /** The exercises it can check: the angle-based reps, plus pull-ups with the bar check. */
    fun supports(type: ExerciseType) = type in signals.keys

    /** The main angle of [type] in one frame, from visible joints only (null when they aren't). */
    fun signal(type: ExerciseType, p: Map<Int, Keypoint>): Double? = signals[type]?.invoke(p)

    private const val LK = 0.5f

    private fun bestSide(p: Map<Int, Keypoint>, ids: (BodySide) -> List<Int>): BodySide? =
        BodySide.entries.filter { s -> ids(s).all { (p[it]?.likelihood ?: 0f) >= LK } }
            .maxByOrNull { s -> ids(s).sumOf { (p[it]?.likelihood ?: 0f).toDouble() } }

    private val signals: Map<ExerciseType, (Map<Int, Keypoint>) -> Double?> = mapOf(
        ExerciseType.PUSH_UP to { p -> bestSide(p, BodySignals::arm)?.let { BodySignals.elbow(p, it, LK) } },
        ExerciseType.DIP to { p -> bestSide(p, BodySignals::arm)?.let { BodySignals.elbow(p, it, LK) } },
        ExerciseType.SQUAT to { p -> bestSide(p, BodySignals::leg)?.let { BodySignals.knee(p, it, LK) } },
        // Lunges: the front knee is the more bent one.
        ExerciseType.LUNGE to { p -> BodySide.entries.mapNotNull { BodySignals.knee(p, it, LK) }.minOrNull() },
        ExerciseType.SIT_UP to { p -> bestSide(p) { listOf(Landmarks.shoulder(it), Landmarks.hip(it)) }?.let { BodySignals.torsoRaise(p, it, LK) } },
        ExerciseType.GLUTE_BRIDGE to { p ->
            bestSide(p) { listOf(Landmarks.shoulder(it), Landmarks.hip(it), Landmarks.knee(it)) }?.let { s ->
                com.tsuyoku.pushup.angleDegrees(p.getValue(Landmarks.shoulder(s)), p.getValue(Landmarks.hip(s)), p.getValue(Landmarks.knee(s)))
            }
        },
        // Pull-ups: the mean elbow, only while both hands are above the shoulders (on the bar).
        ExerciseType.PULL_UP to { p ->
            val wy = PoseSignals.wristY(p, LK); val sy = PoseSignals.shoulderY(p, LK)
            if (wy != null && sy != null && wy < sy) PoseSignals.meanElbowAngle(p, LK) else null
        },
    )

    /**
     * Possible missed reps in [frames], given the live counter's rep end times [counted]. Stops
     * looking when [clockMs] passes [deadlineMs] (the 2-minute limit). Pure: easy to test.
     */
    fun findMissed(
        type: ExerciseType,
        frames: List<PoseFrame>,
        counted: List<Long>,
        th: Thresholds,
        deadlineMs: Long = Long.MAX_VALUE,
        clockMs: () -> Long = { 0L },
    ): List<Candidate> {
        if (!supports(type) || frames.size < 4) return emptyList()
        // Work as "bigger = deeper". A median would erase the single deepest frame of a fast rep
        // (the very rep this looks for), so only lone spikes are removed: a frame more than
        // [SPIKE_DEG] away from both neighbours, on the same side, is a glitch.
        val sign = if (th.deeperIsLower) -1.0 else 1.0
        val startD = th.start * sign
        val targetD = th.target * sign
        // Pull-ups: frames where the hands dropped below the shoulders (off the bar) have no angle,
        // but the rep around them can't count, so each kept frame notes whether that happened before it.
        val offBefore = ArrayList<Boolean>()
        var off = false
        val seen = frames.mapNotNull { f ->
            val v = signal(type, f.keypoints)
            if (v == null) {
                if (type == ExerciseType.PULL_UP) {
                    val wy = PoseSignals.wristY(f.keypoints, LK); val sy = PoseSignals.shoulderY(f.keypoints, LK)
                    if (wy != null && sy != null && wy >= sy) off = true
                }
                null
            } else { offBefore += off; off = false; f to v * sign }
        }
        val clean = DoubleArray(seen.size) { i ->
            val v = seen[i].second
            val a = seen.getOrNull(i - 1)?.second; val b = seen.getOrNull(i + 1)?.second
            if (a != null && b != null && ((v - a > SPIKE_DEG && v - b > SPIKE_DEG) || (a - v > SPIKE_DEG && b - v > SPIKE_DEG))) (a + b) / 2 else v
        }
        var atStartSeen = false
        var leftAt: Long? = null
        var reached = false
        var extreme = 0.0
        var lastSeen: Long? = null
        val reps = ArrayList<Candidate>()
        // Pull-ups: the hands must stay on a still bar for the whole rep (waving arms count 0).
        var wristLow = Double.MAX_VALUE; var wristHigh = -Double.MAX_VALUE; var scale = 0.0
        // Pull-ups: knees bending and straightening a lot means the legs drove it (a jump).
        var kneeLow = Double.MAX_VALUE; var kneeHigh = -Double.MAX_VALUE
        var leftBar = false
        for ((i, entry) in seen.withIndex()) {
            if (i % 500 == 0 && clockMs() > deadlineMs) break
            val f = entry.first
            val last = lastSeen
            if (last != null && f.timestampMs - last > GAP_MS) { atStartSeen = false; leftAt = null; reached = false }
            lastSeen = f.timestampMs
            val d = clean[i]
            val atStart = d <= startD
            if (offBefore[i]) leftBar = true
            if (type == ExerciseType.PULL_UP) {
                PoseSignals.wristY(f.keypoints, LK)?.let { wristLow = minOf(wristLow, it); wristHigh = maxOf(wristHigh, it) }
                PoseSignals.bodyScale(f.keypoints, LK)?.let { scale = maxOf(scale, it) }
                BodySide.entries.mapNotNull { BodySignals.knee(f.keypoints, it, LK) }.takeIf { it.isNotEmpty() }?.average()?.let { kneeLow = minOf(kneeLow, it); kneeHigh = maxOf(kneeHigh, it) }
            }
            if (atStart) {
                val from = leftAt
                if (atStartSeen && reached && from != null && f.timestampMs - from >= MIN_REP_MS) {
                    val stillBar = type != ExerciseType.PULL_UP || (!leftBar && scale > 0 && wristHigh - wristLow <= 0.45 * scale)
                    val noJump = type != ExerciseType.PULL_UP || kneeHigh < kneeLow || kneeHigh - kneeLow <= 45.0
                    if (stillBar && noJump) reps += Candidate(from, f.timestampMs, extreme * sign)
                }
                atStartSeen = true; leftAt = null; reached = false; leftBar = false
                wristLow = Double.MAX_VALUE; wristHigh = -Double.MAX_VALUE; kneeLow = Double.MAX_VALUE; kneeHigh = -Double.MAX_VALUE
                continue
            }
            if (!atStartSeen) continue
            if (leftAt == null) { leftAt = f.timestampMs; extreme = d }
            extreme = maxOf(extreme, d)
            if (d >= targetD) reached = true
        }
        // A rep the live counter already counted ends near one of its counts.
        // (The live count comes a frame or two after the return, later still through its smoothing.)
        return reps.filter { c -> counted.none { it in (c.startMs + 1)..(c.endMs + 600) } }.take(10)
    }

    /** "0:14" from the set's start. */
    fun at(c: Candidate, setStartMs: Long): String {
        val s = ((c.endMs - setStartMs).coerceAtLeast(0) / 1000).toInt()
        return "%d:%02d".format(s / 60, s % 60)
    }

    /** True when two angles are within [tol] degrees (for tests and the UI's "about"). */
    fun near(a: Double, b: Double, tol: Double = 3.0) = abs(a - b) <= tol
}

/**
 * Part 1b: while counting, says when body parts needed for a reliable count are out of frame,
 * and how to fix the framing. Counting goes on from what is visible (trackers fall back to
 * visible joints, never invented ones), so this only warns that the count may be off.
 */
object FramingNote {
    private fun both(f: (BodySide) -> List<Int>) = BodySide.entries.map(f)
    private val arms = BodySide.entries.flatMap { listOf(Landmarks.shoulder(it), Landmarks.elbow(it), Landmarks.wrist(it)) }

    /** Joint sets, any one of which is a full view for an accurate count. */
    val full: Map<ExerciseType, List<List<Int>>> = mapOf(
        ExerciseType.PUSH_UP to both { listOf(Landmarks.shoulder(it), Landmarks.elbow(it), Landmarks.wrist(it), Landmarks.hip(it), Landmarks.ankle(it)) },
        ExerciseType.PULL_UP to listOf(arms + PoseSignals.NOSE),
        ExerciseType.MUSCLE_UP to listOf(arms),
        ExerciseType.DEAD_HANG to listOf(arms),
        ExerciseType.SQUAT to both { BodySignals.leg(it) + Landmarks.shoulder(it) },
        ExerciseType.LUNGE to listOf(BodySignals.leg(BodySide.LEFT) + BodySignals.leg(BodySide.RIGHT)),
        ExerciseType.DIP to both { BodySignals.arm(it) + Landmarks.hip(it) },
        ExerciseType.SIT_UP to both { listOf(Landmarks.shoulder(it)) + BodySignals.leg(it) },
        ExerciseType.PLANK to both { BodySignals.line(it) },
        ExerciseType.JUMPING_JACK to listOf(listOf(Landmarks.LEFT_SHOULDER, Landmarks.RIGHT_SHOULDER, Landmarks.LEFT_WRIST, Landmarks.RIGHT_WRIST, Landmarks.LEFT_ANKLE, Landmarks.RIGHT_ANKLE)),
        ExerciseType.GLUTE_BRIDGE to both { listOf(Landmarks.shoulder(it)) + BodySignals.leg(it) },
        ExerciseType.WALL_SIT to both { listOf(Landmarks.shoulder(it)) + BodySignals.leg(it) },
        ExerciseType.HIGH_KNEES to listOf(listOf(Landmarks.LEFT_SHOULDER, Landmarks.RIGHT_SHOULDER) + BodySignals.leg(BodySide.LEFT) + BodySignals.leg(BodySide.RIGHT)),
    )

    /** How long parts must be missing before saying so (one blurry frame isn't worth a warning). */
    const val AFTER_MS = 1_000L

    /** "Count may be off: your feet are out of frame. Move the phone back or tilt it down", or null. */
    fun check(type: ExerciseType, frame: PoseFrame): String? {
        val sets = full[type] ?: return null
        if (frame.keypoints.isEmpty()) return null
        val why = FrameCheck.describe(frame, sets, LK_NOTE) ?: return null
        return "Count may be off: " + why.replaceFirstChar { it.lowercase() }
    }

    private const val LK_NOTE = 0.5f
}

/** Debounces [FramingNote.check]: a note shows after [FramingNote.AFTER_MS] and clears as soon as the view is full. */
class FramingWatch {
    private var since: Long? = null
    fun update(note: String?, t: Long): String? {
        if (note == null) { since = null; return null }
        val s = since ?: t.also { since = it }
        return if (t - s >= FramingNote.AFTER_MS) note else null
    }
    fun reset() { since = null }
}

// ---------------- Part 1c / 1d: the after-set screens ----------------

/**
 * Possible missed reps: each one can be added or rejected. Closes by itself after
 * [SetReview.MAX_MS] (counted from when it opened), rejecting what wasn't decided.
 */
@androidx.compose.runtime.Composable
fun MissedRepsDialog(review: MissedReview, type: ExerciseType, onDecide: (Int, Boolean) -> Unit, onSkip: () -> Unit) {
    var left by androidx.compose.runtime.remember(review.openedAtMs) { androidx.compose.runtime.mutableLongStateOf(SetReview.MAX_MS) }
    androidx.compose.runtime.LaunchedEffect(review.openedAtMs) {
        while (true) {
            left = (SetReview.MAX_MS - (System.currentTimeMillis() - review.openedAtMs)).coerceAtLeast(0)
            if (left <= 0) { onSkip(); break }
            kotlinx.coroutines.delay(500)
        }
    }
    val spec = com.tsuyoku.data.RepDepths.specs[type]
    com.tsuyoku.ui.components.TsuDialog(title = "Possible missed reps", onDismiss = onSkip, confirmText = "Skip") {
        androidx.compose.material3.Text(
            "Looking again at your pose points, these may have been ${type.unitPlural} the camera didn't count. Add only the ones you did. Added reps don't count for badges or bests.",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = com.tsuyoku.ui.theme.TsuyokuColors.Muted,
        )
        review.candidates.forEachIndexed { i, c ->
            val d = review.decided[i]
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.fillMaxWidthCompat().padding(vertical = 4.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.Text(
                    "At ${SetReview.at(c, review.setStartMs)}" + (spec?.let { " · ${it.joint.label.lowercase()} ${c.extremeDeg.toInt()}°" } ?: ""),
                    color = androidx.compose.ui.graphics.Color.White, fontSize = 15.sp, modifier = androidx.compose.ui.Modifier.weight(1f),
                )
                ChoicePill("Add", d == true) { onDecide(i, true) }
                ChoicePill("No", d == false) { onDecide(i, false) }
            }
        }
        androidx.compose.material3.Text("Closes in ${left / 60_000}:${"%02d".format(left / 1000 % 60)}", style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = com.tsuyoku.ui.theme.TsuyokuColors.Muted)
    }
}

/** Fix the last set's count: up to 5 reps either way. */
@androidx.compose.runtime.Composable
fun FixCountDialog(set: com.tsuyoku.data.WorkoutSession, onEdit: (Int) -> Unit, onDismiss: () -> Unit) {
    val base = set.reps - set.edited
    com.tsuyoku.ui.components.TsuDialog(title = "Fix the count", onDismiss = onDismiss) {
        androidx.compose.material3.Text(
            "The camera counted $base${if (set.estimated > 0) " (with ${set.estimated} added from the check)" else ""}. Add or take away up to ${ExerciseViewModel.MAX_EDIT}. Added reps don't count for badges or bests.",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = com.tsuyoku.ui.theme.TsuyokuColors.Muted,
        )
        androidx.compose.foundation.layout.Row(
            androidx.compose.ui.Modifier.fillMaxWidthCompat(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
        ) {
            val canMinus = set.edited > -ExerciseViewModel.MAX_EDIT && set.reps > 0
            val canPlus = set.edited < ExerciseViewModel.MAX_EDIT
            ChoicePill("−1", false, enabled = canMinus, description = "Take one away") { onEdit(-1) }
            androidx.compose.material3.Text("${set.reps}", color = androidx.compose.ui.graphics.Color.White, fontSize = 40.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            ChoicePill("+1", false, enabled = canPlus, description = "Add one") { onEdit(1) }
        }
        if (set.edited != 0) androidx.compose.material3.Text(
            (if (set.edited > 0) "+${set.edited}" else "${set.edited}") + " by hand",
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = com.tsuyoku.ui.theme.TsuyokuColors.Lime,
        )
    }
}

@androidx.compose.runtime.Composable
private fun ChoicePill(text: String, on: Boolean, enabled: Boolean = true, description: String = text, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .background(if (on) com.tsuyoku.ui.theme.TsuyokuColors.Lime else androidx.compose.ui.graphics.Color.White.copy(alpha = if (enabled) 0.12f else 0.05f))
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        androidx.compose.material3.Text(
            text, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = if (on) com.tsuyoku.ui.theme.TsuyokuColors.Ink else androidx.compose.ui.graphics.Color.White.copy(alpha = if (enabled) 1f else 0.35f),
        )
    }
}

private fun androidx.compose.ui.Modifier.fillMaxWidthCompat() = this.then(androidx.compose.ui.Modifier.fillMaxWidth())

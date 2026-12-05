package com.tsuyoku.exercise

enum class CyclePhase {
    /** Tracking just started or was lost; waiting to see the start position. */
    WAITING_FOR_START,
    /** In (or moving away from) the start position, target not yet reached. */
    READY,
    /** Target position reached; waiting to return to the start position. */
    TARGET_REACHED,
}

sealed interface CycleEvent {
    data class Counted(val count: Int, val durationMs: Long) : CycleEvent
    /** Left the start position and came back without reaching the target. */
    data object Incomplete : CycleEvent
    data object TrackingLost : CycleEvent
    /** The start position was held steadily for [CycleConfig.startHoldMs]: counting is armed. */
    data object Ready : CycleEvent
}

data class CycleConfig(
    /** Consecutive frames a condition must hold before it is accepted. */
    val framesToConfirm: Int = 2,
    /** Without a measurable frame for this long, a rep in progress is discarded. */
    val maxTrackingGapMs: Long = 1_500,
    /** Start → target → start faster than this is treated as noise. */
    val minRepDurationMs: Long = 500,
    /** Away from the start position at least this long before returning counts as an attempt. */
    val minAttemptMs: Long = 400,
    /** The first start position must be held this long (see [StartHold]). */
    val startHoldMs: Long = 1_000,
    /** After tracking loss the start stays accepted this long, so no new hold is needed. */
    val rememberStartMs: Long = 5_000,
    /**
     * Frames the target must hold. Fast movements (jumping jacks at 2 a second, seen at 12-15
     * frames a second) may show the open position for a single frame, so trackers that latch the
     * target from smoothed signals can confirm it in one.
     */
    val targetFramesToConfirm: Int = framesToConfirm,
)

/**
 * Generic rep state machine for exercises defined by two positions: a rep is the start
 * position, then the target position, then the start position again. Each condition is
 * debounced over [CycleConfig.framesToConfirm] frames. Callers smooth their signals and apply
 * hysteresis when deciding the two booleans; this class only sequences them.
 *
 * Used for pull-ups (arms extended → head above hands → arms extended) and muscle-ups
 * (hang → support above the bar → hang). Not thread-safe.
 */
class CycleCounter(
    val config: CycleConfig = CycleConfig(),
    /** How far the start value may wander during the hold (in the value's units). */
    steadyBand: Double = 8.0,
) {
    /** The start hold and calibration; [StartHold.calibration] is this person's start value. */
    val hold = StartHold(steadyBand, config.startHoldMs, rememberMs = config.rememberStartMs)

    /** Hold progress while waiting for the first start position, null once armed. */
    val startProgress: Float?
        get() = if (phase == CyclePhase.WAITING_FOR_START && !hold.accepted) hold.progress else null

    var count = 0
        private set
    var phase = CyclePhase.WAITING_FOR_START
        private set

    private var startStreak = 0
    private var poseStreak = 0
    private var targetStreak = 0
    private var lastValidMs: Long? = null
    private var lastAtStartMs = 0L
    private var leftStartAtMs: Long? = null

    /**
     * [atStart] / [atTarget] are null when this frame can't be judged (person not visible).
     * [startPose] is the lenient start check used for the first, held start (defaults to
     * [atStart]); [startValue] is the value calibrated during that hold.
     * Returns an event when something notable happened.
     */
    fun update(
        atStart: Boolean?,
        atTarget: Boolean?,
        timestampMs: Long,
        startPose: Boolean? = atStart,
        startValue: Double? = null,
    ): CycleEvent? {
        val last = lastValidMs
        val gapExpired = last != null && timestampMs - last > config.maxTrackingGapMs
        if (atStart == null || atTarget == null) {
            hold.unseen(timestampMs)
            if (gapExpired) {
                val inProgress = phase != CyclePhase.WAITING_FOR_START
                dropRep()
                return if (inProgress) CycleEvent.TrackingLost else null
            }
            return null
        }

        var event: CycleEvent? = null
        if (gapExpired) {
            if (phase != CyclePhase.WAITING_FOR_START) event = CycleEvent.TrackingLost
            dropRep()
        }
        lastValidMs = timestampMs

        val pose = startPose ?: atStart
        val justAccepted = hold.update(pose, startValue ?: 0.0, timestampMs)
        startStreak = if (atStart) startStreak + 1 else 0
        poseStreak = if (pose) poseStreak + 1 else 0
        targetStreak = if (atTarget) targetStreak + 1 else 0
        val startConfirmed = startStreak >= config.framesToConfirm
        val targetConfirmed = targetStreak >= config.targetFramesToConfirm

        when (phase) {
            CyclePhase.WAITING_FOR_START -> when {
                justAccepted -> { enterStart(timestampMs); event = CycleEvent.Ready }
                // Back after brief tracking loss: the start is remembered, no new hold needed.
                hold.accepted && (startConfirmed || poseStreak >= config.framesToConfirm) -> enterStart(timestampMs)
            }

            CyclePhase.READY -> when {
                targetConfirmed -> phase = CyclePhase.TARGET_REACHED
                startConfirmed -> {
                    val left = leftStartAtMs
                    if (left != null && timestampMs - left >= config.minAttemptMs) event = CycleEvent.Incomplete
                    enterStart(timestampMs)
                }
                !atStart && leftStartAtMs == null -> leftStartAtMs = timestampMs
            }

            CyclePhase.TARGET_REACHED -> if (startConfirmed) {
                val duration = timestampMs - lastAtStartMs
                if (duration >= config.minRepDurationMs) {
                    count++
                    event = CycleEvent.Counted(count, duration)
                }
                enterStart(timestampMs)
            }
        }
        return event
    }

    fun reset() {
        resetTracking()
        count = 0
    }

    /** Drops any rep in progress and forgets the start (e.g. the camera was switched). */
    fun resetTracking() {
        dropRep()
        hold.reset()
    }

    /** Throws away the rep in progress (it didn't count) but keeps the remembered start. */
    fun cancelRep() = dropRep()

    /** Drops any rep in progress but keeps the remembered start. */
    private fun dropRep() {
        phase = CyclePhase.WAITING_FOR_START
        poseStreak = 0
        startStreak = 0
        targetStreak = 0
        lastValidMs = null
        leftStartAtMs = null
    }

    private fun enterStart(timestampMs: Long) {
        phase = CyclePhase.READY
        lastAtStartMs = timestampMs
        leftStartAtMs = null
    }
}

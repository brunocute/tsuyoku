package com.tsuyoku.pullup

import kotlin.math.abs

/**
 * Decides whether you're actually hanging from a bar, using the fact that the bar doesn't
 * move: during a real pull-up the hands stay put and the body travels; when you fake one by
 * waving your arms, the hands travel and the body stays put.
 *
 * Locks once the wrists have been held above the shoulders and still (within a band of
 * 2 × [stillTolerance]) for [settleMs], and
 * remembers that height as the bar. Releases when the wrists move away from the bar by more
 * than [releaseTolerance] for [releaseFrames] frames in a row. All distances are in body-scale
 * units (shoulder width), so they don't depend on how far you are from the camera.
 */
class BarLock(
    private val settleMs: Long = 400,
    private val stillTolerance: Double = 0.15,
    private val releaseTolerance: Double = 0.45,
    private val releaseFrames: Int = 3,
) {
    /** Image y of the bar (the wrists when the lock was taken), or null when not hanging. */
    var barY: Double? = null
        private set
    val locked get() = barY != null

    private var runStartMs = 0L
    private var runSum = 0.0
    private var runCount = 0
    private var runMin = 0.0
    private var runMax = 0.0
    private var offStreak = 0

    /**
     * [handsUp]: wrists clearly above the shoulders. Only needed to take the lock; once
     * locked, a high pull that brings the shoulders above the hands doesn't release it.
     * Returns true while locked.
     */
    fun update(wristY: Double, scale: Double, handsUp: Boolean, timestampMs: Long): Boolean {
        val bar = barY
        if (bar != null) {
            offStreak = if (abs(wristY - bar) > releaseTolerance * scale) offStreak + 1 else 0
            if (offStreak >= releaseFrames) release()
            return locked
        }

        if (!handsUp) {
            runCount = 0
            return false
        }
        // Still = the wrists stay within a band of 2 × stillTolerance; landmark jitter fits inside it.
        if (runCount == 0 || maxOf(runMax, wristY) - minOf(runMin, wristY) > 2 * stillTolerance * scale) {
            runStartMs = timestampMs
            runSum = 0.0
            runCount = 0
            runMin = wristY
            runMax = wristY
        }
        runSum += wristY
        runCount++
        runMin = minOf(runMin, wristY)
        runMax = maxOf(runMax, wristY)
        if (timestampMs - runStartMs >= settleMs) {
            barY = runSum / runCount
            offStreak = 0
        }
        return locked
    }

    fun release() {
        barY = null
        runCount = 0
        offStreak = 0
    }
}

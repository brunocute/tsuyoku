package com.tsuyoku.run

/** What the GPS chip last said about satellites while recording. All times are monotonic ms. */
class SatelliteStats {
    /** Satellites used in the last fix; null until the phone has reported. */
    var used: Int? = null
        private set
    /** Mean signal strength (C/N0, dB-Hz) of the four strongest satellites in view. */
    var cn0Top4: Float? = null
        private set
    private var noneSinceMs: Long? = null

    fun update(nowMs: Long, usedInFix: Int, cn0DbHz: List<Float>) {
        used = usedInFix
        cn0Top4 = cn0DbHz.filter { it > 0 }.sortedDescending().take(4).takeIf { it.isNotEmpty() }?.average()?.toFloat()
        noneSinceMs = if (usedInFix > 0) null else noneSinceMs ?: nowMs
    }

    /** How long no satellite has been usable (0 if some are, or if nothing was reported). */
    fun noneForMs(nowMs: Long): Long = noneSinceMs?.let { nowMs - it } ?: 0L
}

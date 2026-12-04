package com.tsuyoku.trainer

/** Signs a set is getting hard (item 22, beta). It can't see pain or injury. */
enum class StruggleCue { SLOWING, SHALLOWER, LONG_PAUSE, FAILING }

/**
 * Compares each rep with your own first three of the set, so a slow-on-purpose set is fine:
 * only a change from your own start counts. Two slow (or shallow) reps in a row, a pause of
 * [pauseMs] mid-set, or [fails] failed reps in a row give one cue, once per set.
 */
class StruggleDetector(
    private val deeperIsLower: Boolean?,
    private val slowRatio: Double = 1.6,
    private val shallowDeg: Double = 15.0,
    private val pauseMs: Long = 8_000,
    private val fails: Int = 3,
) {
    private var lastAt: Long? = null
    private val durations = mutableListOf<Long>()
    private val depths = mutableListOf<Double>()
    private var slowRun = 0
    private var shallowRun = 0
    private var failRun = 0
    var fired: StruggleCue? = null
        private set

    private fun fire(c: StruggleCue): StruggleCue? = if (fired == null) c.also { fired = it } else null

    fun start(atMs: Long) { lastAt = atMs }

    /** A counted rep at [atMs]; [depth] is its deepest main angle if known. */
    fun onRep(atMs: Long, depth: Double?): StruggleCue? {
        failRun = 0
        val prev = lastAt
        lastAt = atMs
        if (prev != null) durations += atMs - prev
        depth?.let { depths += it }
        val baseDur = durations.take(3).takeIf { it.size == 3 }?.sorted()?.get(1)
        if (baseDur != null && durations.size > 3) {
            slowRun = if (durations.last() > baseDur * slowRatio) slowRun + 1 else 0
            if (slowRun >= 2) return fire(StruggleCue.SLOWING)
        }
        val baseDepth = depths.take(3).takeIf { it.size == 3 }?.sorted()?.get(1)
        if (baseDepth != null && depths.size > 3 && deeperIsLower != null) {
            val d = depths.last()
            val shallower = if (deeperIsLower) d > baseDepth + shallowDeg else d < baseDepth - shallowDeg
            shallowRun = if (shallower) shallowRun + 1 else 0
            if (shallowRun >= 2) return fire(StruggleCue.SHALLOWER)
        }
        return null
    }

    fun onFailed(atMs: Long): StruggleCue? {
        lastAt = atMs
        failRun++
        return if (failRun >= fails) fire(StruggleCue.FAILING) else null
    }

    /** Called now and then while counting; a long gap after the set has started is a pause. */
    fun onTick(nowMs: Long): StruggleCue? {
        val at = lastAt ?: return null
        return if (durations.isNotEmpty() && nowMs - at >= pauseMs) fire(StruggleCue.LONG_PAUSE) else null
    }
}

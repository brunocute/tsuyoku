package com.tsuyoku.exercise

/** A line to show (and speak, unless [speak] is false) during a hold. */
data class HoldCue(val text: String, val speak: Boolean)

/** One pause in a hold: when, how long and why (for the summary and the after-set AI). */
data class HoldPause(val startMs: Long, val endMs: Long?, val reason: String)

/**
 * NEXT2 9: says why a plank, wall sit or dead hang paused, then "Resumed". The reason comes from
 * the hold tracker's own status. Form must stay broken for [graceMs] (no chatter on flicker) and a
 * pause is spoken at most once every [gapMs]; muted shows the text only.
 */
class HoldPauseVoice(
    private val graceMs: Long = 500,
    private val resumeMs: Long = 300,
    private val gapMs: Long = 4_000,
    private val muted: () -> Boolean = { false },
) {
    private var started = false
    private var badSince: Long? = null
    private var goodSince: Long? = null
    private var paused = false
    private var lastPauseSaid = Long.MIN_VALUE / 2
    private val log = mutableListOf<HoldPause>()
    val pauses: List<HoldPause> get() = log.toList()

    fun onFrame(t: Long, holding: Boolean, reason: String?): HoldCue? {
        if (holding) {
            started = true
            badSince = null
            if (!paused) return null
            val g = goodSince ?: t.also { goodSince = it }
            if (t - g < resumeMs) return null
            paused = false
            goodSince = null
            log[log.lastIndex] = log.last().copy(endMs = g)
            return HoldCue("Resumed", speak = !muted() && t - lastPauseSaid >= 1_000)
        }
        goodSince = null
        if (!started || paused || reason == null) return null
        val b = badSince ?: t.also { badSince = it }
        if (t - b < graceMs) return null
        paused = true
        val why = spoken(reason)
        log += HoldPause(b, null, why)
        val speak = !muted() && t - lastPauseSaid >= gapMs
        if (speak) lastPauseSaid = t
        return HoldCue("Paused. $why.", speak)
    }

    /** Time between [from] and [to] not spent paused. */
    fun heldMs(from: Long, to: Long): Long = (to - from) - log.sumOf { p -> ((p.endMs ?: to).coerceAtMost(to) - p.startMs.coerceAtLeast(from)).coerceAtLeast(0) }

    fun reset() { started = false; badSince = null; goodSince = null; paused = false; log.clear() }

    companion object {
        /** A short spoken reason from the tracker's status line. */
        fun spoken(status: String): String {
            val s = status.lowercase()
            return when {
                "sagging" in s -> "Your hips dropped"
                "too high, lower" in s -> "Your hips are too high"
                "grab the bar" in s -> "Hands off the bar"
                "back on the wall" in s -> "Back off the wall"
                "feet off" in s -> "Feet are on the ground"
                "straighten your arms" in s -> "Arms are bent"
                "shoulders hang" in s -> "Let your shoulders hang"
                "slide lower" in s -> "Slide a little lower"
                "too low" in s -> "Too low, come up a little"
                "forearms" in s -> "Get back on your arms"
                "level with the floor" in s -> "Keep your body level"
                "no person" in s -> "I can't see you"
                "step back" in s || "move back" in s || "too close" in s || "whole body" in s -> "Move back a little"
                "turn side-on" in s || "face the camera" in s -> "Turn so I can see you"
                "knee" in s || "ankle" in s || "leg" in s || "feet" in s -> "I can't see your legs"
                else -> status.substringBefore(',').trimEnd('.').ifBlank { "Form slipped" }
            }
        }
    }
}

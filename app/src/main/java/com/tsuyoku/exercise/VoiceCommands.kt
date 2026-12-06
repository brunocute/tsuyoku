package com.tsuyoku.exercise

/** A command heard on the rest screen. Nothing here can start a run, walk or workout, delete or change history. */
sealed interface VoiceCommand {
    /** Change the break by [sec]. */
    data class Rest(val sec: Int) : VoiceCommand
    /** Change the next set's target by [delta] reps (or seconds for a hold). */
    data class Target(val delta: Int) : VoiceCommand
    data object SkipRest : VoiceCommand
    /** Start the next set now (the same as skipping the rest). */
    data object Start : VoiceCommand
    data object Undo : VoiceCommand
}

/**
 * NEXT2 8: turns what the offline recogniser heard into a command, in English or Hinglish.
 * Steps are fixed: rest ±10 or ±5 s, holds ±5 s, reps ±5 or ±1. Anything else is not understood:
 * it never guesses.
 */
object VoiceCommands {
    data class Context(val hold: Boolean)
    data class Limits(val restMin: Int, val restMax: Int, val targetMin: Int, val targetMax: Int)
    data class Result(val rest: Int, val target: Int, val said: String, val changed: Boolean)

    private val numbers = mapOf(
        "one" to 1, "ek" to 1, "a" to 1, "1" to 1,
        "five" to 5, "paanch" to 5, "panch" to 5, "paach" to 5, "5" to 5,
        "ten" to 10, "das" to 10, "dus" to 10, "10" to 10,
    )
    private val more = setOf("more", "add", "plus", "aur", "extra", "badhao", "increase", "up")
    private val less = setOf("less", "minus", "fewer", "kam", "remove", "reduce", "down", "subtract")
    private val forbidden = setOf("run", "walk", "workout", "delete", "remove workout", "history", "erase", "clear")

    fun parse(heard: String, ctx: Context): VoiceCommand? {
        val words = heard.lowercase().replace(Regex("[^a-z0-9 ]"), " ").split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return null
        if (words.any { it in forbidden }) return null
        if (words.any { it == "undo" || it == "wapas" }) return VoiceCommand.Undo
        if (words.any { it == "skip" }) return VoiceCommand.SkipRest
        if (words.size <= 2 && words.any { it == "start" || it == "shuru" || it == "chalo" || it == "go" }) return VoiceCommand.Start

        val up = words.any { it in more }
        val down = words.any { it in less }
        if (up == down) return null
        val n = words.firstNotNullOfOrNull { numbers[it] }?.takeIf { it != 1 || words.any { w -> w == "one" || w == "ek" || w == "1" } } ?: return null
        val sign = if (up) 1 else -1
        val secondsWord = words.any { it.startsWith("sec") }
        val restWord = words.any { it == "rest" || it == "break" || it == "aaram" }
        val repWord = words.any { it.startsWith("rep") }
        return when {
            restWord -> if (n == 10 || n == 5) VoiceCommand.Rest(sign * n) else null
            repWord -> if (n == 1 || n == 5) VoiceCommand.Target(sign * n) else null
            ctx.hold && n == 5 -> VoiceCommand.Target(sign * 5)
            secondsWord || n == 10 -> if (n == 10 || n == 5) VoiceCommand.Rest(sign * n) else null
            !ctx.hold && (n == 1 || n == 5) -> VoiceCommand.Target(sign * n)
            else -> null
        }
    }

    /** Applies [c] within [lim]; when it can't, the reply says why (spoken and shown). */
    fun apply(c: VoiceCommand, rest: Int, target: Int, lim: Limits, hold: Boolean = false): Result {
        val unit = if (hold) "seconds" else "reps"
        return when (c) {
            is VoiceCommand.Rest -> {
                val next = (rest + c.sec).coerceIn(lim.restMin, lim.restMax)
                when {
                    next == rest -> Result(rest, target, "Can't: rest stays $rest seconds, the ${if (c.sec < 0) "shortest" else "longest"} allowed.", false)
                    else -> Result(next, target, "Rest $next seconds", true)
                }
            }
            is VoiceCommand.Target -> {
                val next = (target + c.delta).coerceIn(lim.targetMin, lim.targetMax)
                when {
                    next == target -> Result(rest, target, "Can't: next set stays $target $unit, the ${if (c.delta < 0) "least" else "most"} allowed.", false)
                    else -> Result(rest, next, "Next set $next $unit", true)
                }
            }
            VoiceCommand.SkipRest, VoiceCommand.Start -> Result(rest, target, "Starting the next set", true)
            VoiceCommand.Undo -> Result(rest, target, "Undone", true)
        }
    }

    const val NOT_UNDERSTOOD = "Sorry, I didn't catch that."
}

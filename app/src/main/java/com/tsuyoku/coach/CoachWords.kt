package com.tsuyoku.coach

import com.tsuyoku.ai.ReplyRules

/**
 * The coach's words (TRAINER.md 9). The local AI gets the finished session as facts and may only
 * reword it. A reply that changes a number, names an exercise that isn't in the plan, or runs
 * long is thrown away and the built-in template shows instead. Works without any model.
 */
object CoachWords {
    /** Exercise words a reply could invent. Any of these must already be in the facts. */
    private val exerciseWords = listOf(
        "burpee", "lunge", "deadlift", "bench press", "crunch", "sit-up", "situp", "jumping jack", "mountain climber", "pull-up", "pullup",
        "chin-up", "push-up", "pushup", "squat", "plank", "dip", "muscle-up", "hang", "negative", "sprint", "jump", "kettlebell", "dumbbell",
        "weights", "barbell", "row", "curl", "press", "bridge", "wall sit", "high knees", "hollow", "scapular", "lever", "handstand", "run", "walk",
    )

    fun facts(s: Session, goal: GoalReading? = null): String = buildString {
        goal?.takeIf { it.goals.isNotEmpty() }?.let { append("Goal: ").append(GoalReader.understood(it)).append(". ") }
        append(s.title).append(", ").append(s.minutes).append(" min. Warm-up: ").append(s.warmup.text).append(' ')
        append(s.moves.joinToString("; ") { m -> "${m.name} ${m.amountText}, rest ${m.restSec} s, ${m.tracking}: ${m.why}" })
        append(". Leave about 2 reps in every set. Stop if anything hurts.")
    }

    fun prompt(s: Session, goal: GoalReading? = null): String =
        "Facts: ${facts(s, goal)}\n\nIn one or two short sentences, tell the user what today's session is for. Use only exercise names and numbers from the facts."

    /** The built-in line: always available, always true to the plan. */
    fun template(s: Session): String {
        val first = s.moves.firstOrNull() ?: return "${s.title} today."
        return when (s.kind) {
            SessionKind.STRENGTH -> "${s.title}: ${first.name.lowercase()} first. ${first.why} Stop each set with about 2 left."
            SessionKind.RUN -> "Run day: ${first.amountText}. ${first.why}"
            SessionKind.WALK -> "An easy walk today. ${first.why}"
        }
    }

    /** The model's reply if it's safe to show, else null (the template shows). */
    fun clean(reply: String?, s: Session, goal: GoalReading? = null): String? {
        val f = facts(s, goal)
        val t = ReplyRules.clean(reply, f) ?: return null
        val lower = t.lowercase()
        val known = f.lowercase()
        if (exerciseWords.any { w -> Regex("""\b${Regex.escape(w)}""").containsMatchIn(lower) && w !in known }) return null
        return t
    }
}

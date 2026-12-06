package com.tsuyoku.coach

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import com.tsuyoku.exercise.AutoRest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The starting check, measured by the camera: at least 5 exercises (more with time and a bar).
 * Each is one set, stopping with about 2 left. 0 means "can't do it yet".
 */
object Assessment {
    private val base = listOf(ExerciseType.PUSH_UP, ExerciseType.SQUAT, ExerciseType.PLANK, ExerciseType.SIT_UP, ExerciseType.WALL_SIT)
    private val extra = listOf(ExerciseType.GLUTE_BRIDGE, ExerciseType.LUNGE)

    /** About 2 minutes a test, so the check fits the session length the user gave (5 to 7 tests). */
    fun tests(equipment: Set<Equipment>, sessionMin: Int): List<ExerciseType> {
        val n = (sessionMin / 4).coerceIn(5, 7)
        val bar = if (Equipment.BAR in equipment) listOf(ExerciseType.DEAD_HANG, ExerciseType.PULL_UP) else emptyList()
        return (base + bar + extra).take(maxOf(n, base.size + bar.size).coerceAtMost(7))
    }

    /** The camera ends the test here at most. */
    fun testTarget(t: ExerciseType, teen: Boolean): Int = if (t.measure == Measure.SECONDS) 60 else if (teen) 40 else 60

    /** The ladders' starting point from the camera results. */
    fun startLevel(m: Map<ExerciseType, Int>): StartLevel = StartLevel(
        pushUp = m[ExerciseType.PUSH_UP]?.let { PushCheck(PushVariant.FULL, it) },
        squats = m[ExerciseType.SQUAT],
        plankSec = m[ExerciseType.PLANK],
        deadHangSec = m[ExerciseType.DEAD_HANG],
        pullUps = m[ExerciseType.PULL_UP],
        measured = m,
    )

    /** Tested and got 0: not planned until it's tested again. */
    fun cantYet(m: Map<ExerciseType, Int>): List<ExerciseType> = m.filterValues { it <= 0 }.keys.toList()
}

/** How much the AI may plan per set: from the camera, rising slowly. */
object PlanCaps {
    fun cap(t: ExerciseType, measured: Int?, best: Int?, lastPlanned: Int?, teen: Boolean): Int {
        val base = maxOf(measured ?: 0, best ?: 0)
        if (base <= 0) return 0
        val hold = t.measure == Measure.SECONDS
        var c = maxOf(if (hold) 5 else 1, floor(base * 0.8).toInt())
        if (lastPlanned != null && lastPlanned > 0) c = minOf(c, lastPlanned + if (hold) 5 else 2)
        if (teen) c = minOf(c, if (hold) CoachRules.TEEN_MAX_SECONDS else CoachRules.TEEN_MAX_REPS)
        return c
    }

    fun maxSets(teen: Boolean) = if (teen) 3 else 4

    /** Same estimate as the rules: reps take about 4 s each. */
    fun seconds(t: ExerciseType, sets: Int, amount: Int, rest: Int): Int =
        sets * (if (t.measure == Measure.SECONDS) amount else amount * 4) + (sets - 1).coerceAtLeast(0) * rest + 30
}

/**
 * The on-phone AI makes the strength sessions; the rules pick the days (free time, rest days)
 * and check every move: only exercises the app can count, only what the camera saw you do,
 * sets, rest and time within limits. Anything off is "AI failed", never fixed up.
 */
object AiPlan {
    data class Request(
        val days: List<String>,
        val measured: Map<ExerciseType, Int>,
        val best: Map<ExerciseType, Int>,
        val lastPlanned: Map<ExerciseType, Int>,
        val sessionMin: Int,
        val teen: Boolean,
        val goal: String,
    ) {
        fun caps(): Map<ExerciseType, Int> = measured.keys.associateWith { t -> PlanCaps.cap(t, measured[t], best[t], lastPlanned[t], teen) }.filterValues { it > 0 }
    }

    data class Read(val sessions: Map<String, Session>?, val error: String?)

    fun id(t: ExerciseType) = t.name.lowercase()

    fun prompt(r: Request): String = buildString {
        append("Make strength sessions for a fitness app. Goal: ").append(r.goal.ifBlank { "get fitter" }).append(".\n")
        append("Days to fill: ").append(r.days.joinToString(", ")).append(". Each session must fit ").append(r.sessionMin).append(" minutes including a warm-up.\n")
        append("Allowed exercises with the most per set (reps, or seconds for holds): ")
        append(r.caps().entries.joinToString(", ") { (t, c) -> "${id(t)} up to $c" }).append(".\n")
        append("Use 2 to 4 different exercises a day, 1 to ").append(PlanCaps.maxSets(r.teen)).append(" sets each, rest 30 to 120 seconds. Balance the days.\n")
        append("Answer with one JSON object only, no other text:\n")
        append("""{"days":[{"day":"MON","moves":[{"exercise":"push_up","sets":3,"amount":8,"restSec":60}]}]}""")
    }

    fun read(raw: String?, r: Request): Read {
        fun fail(why: String) = Read(null, why)
        val text = raw?.trim()?.removePrefix("```json")?.removePrefix("```")?.removeSuffix("```")?.trim() ?: return fail("no answer")
        if (!text.startsWith("{") || !text.endsWith("}")) return fail("the answer wasn't only JSON")
        val o = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: return fail("the answer wasn't valid JSON")
        if (o.keys != setOf("days")) return fail("the JSON had the wrong keys")
        val days = o["days"] as? JsonArray ?: return fail("days wasn't a list")
        val caps = r.caps()
        val warm = Warmup(if (r.sessionMin <= CoachRules.EXAM_MIN) 3 else 5, "March or jog on the spot, arm circles, 5 easy wall push-ups.")
        val out = LinkedHashMap<String, Session>()
        for (d in days) {
            val day = d as? JsonObject ?: return fail("a day wasn't an object")
            if (day.keys != setOf("day", "moves")) return fail("a day had the wrong keys")
            val name = (day["day"] as? JsonPrimitive)?.contentOrNull ?: return fail("a day had no name")
            if (name !in r.days) return fail("it planned $name, which isn't a training day")
            if (name in out) return fail("it planned $name twice")
            val moves = day["moves"] as? JsonArray ?: return fail("moves wasn't a list")
            if (moves.size !in 2..4) return fail("$name had ${moves.size} exercises (2 to 4 allowed)")
            val built = ArrayList<Move>()
            var used = warm.minutes * 60
            for (mv in moves) {
                val m = mv as? JsonObject ?: return fail("a move wasn't an object")
                if (m.keys != setOf("exercise", "sets", "amount", "restSec")) return fail("a move had the wrong keys")
                val ex = (m["exercise"] as? JsonPrimitive)?.contentOrNull
                val t = ExerciseType.entries.firstOrNull { id(it) == ex } ?: return fail("$ex isn't an exercise the app can measure")
                val cap = caps[t] ?: return fail("${t.label.lowercase()} wasn't measured as something you can do yet")
                fun num(k: String) = (m[k] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
                val sets = num("sets") ?: return fail("sets wasn't a whole number")
                val amount = num("amount") ?: return fail("amount wasn't a whole number")
                val rest = num("restSec") ?: return fail("restSec wasn't a whole number")
                if (sets !in 1..PlanCaps.maxSets(r.teen)) return fail("$sets sets of ${t.label.lowercase()} is outside 1 to ${PlanCaps.maxSets(r.teen)}")
                if (amount !in 1..cap) return fail("$amount for ${t.label.lowercase()} is more than the safe $cap")
                if (rest !in AutoRest.MIN..AutoRest.MAX) return fail("rest of $rest s is outside ${AutoRest.MIN} to ${AutoRest.MAX} s")
                if (built.any { it.exercise == t }) return fail("${t.label.lowercase()} was planned twice on $name")
                used += PlanCaps.seconds(t, sets, amount, rest)
                val unit = if (t.measure == Measure.SECONDS) StepUnit.SECONDS else StepUnit.REPS
                built += Move(null, t.label, sets, amount, unit, rest, "Planned by the on-phone AI from what the camera saw you do.",
                    if (unit == StepUnit.SECONDS) "Camera timed" else "Camera counted", exercise = t)
            }
            if (used > r.sessionMin * 60) return fail("$name would take about ${ceil(used / 60.0).toInt()} minutes, more than ${r.sessionMin}")
            out[name] = Session("${built.first().name} day", SessionKind.STRENGTH, minOf(r.sessionMin, ceil(used / 60.0).toInt()), warm, built)
        }
        if (out.keys != r.days.toSet()) return fail("it left out ${(r.days - out.keys).joinToString()}")
        return Read(out, null)
    }
}

/**
 * Runs are never on back-to-back days and at most 3 a week, even if the user asked for every day,
 * unless they turned on "Run every day anyway" (which they can switch back).
 */
object RunSpacing {
    const val MAX_SAFE = 3

    fun days(free: List<Int>, strength: List<Int>, wanted: Int, daily: Boolean): List<Int> {
        val options = free.filter { it !in strength }.sorted()
        if (daily) return options.take(wanted)
        val chosen = ArrayList<Int>()
        for (d in options) {
            if (chosen.size >= minOf(wanted, MAX_SAFE)) break
            if (chosen.none { c -> val g = ((d - c) % 7 + 7) % 7; g == 1 || g == 6 }) chosen += d
        }
        return chosen
    }
}

/** The fire animation plays once on milestone streak days. */
object StreakMilestones {
    private val list = listOf(3, 7, 14, 21, 30, 50, 75, 100)
    fun isMilestone(n: Int): Boolean = n in list || (n > 100 && n % 50 == 0)
    fun celebrate(streak: Int, lastCelebrated: Int): Boolean = isMilestone(streak) && streak != lastCelebrated
}

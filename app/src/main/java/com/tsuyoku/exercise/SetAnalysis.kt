package com.tsuyoku.exercise

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.roundToInt

/**
 * A compact record of one set, kept after the camera closes so the on-phone AI can look at it
 * (NEXT2 3). No image: rep times, each rep's deepest angle, framing notes and hold pauses.
 */
@Serializable
data class SetTrace(
    val type: ExerciseType,
    val target: Int,
    /** Reps, or seconds held. */
    val reps: Int,
    val repMs: List<Long>,
    /** Each rep's deepest angle (degrees), when the exercise has one. */
    val depth: List<Double>,
    val deeperIsLower: Boolean?,
    /** Framing note → frames it showed in. */
    val notes: Map<String, Int>,
    val frames: Int,
    /** Hold pause reasons, in order. */
    val pauses: List<String>,
    val restSec: Int,
    val endedAtMs: Long,
)

/** What the rules can say for certain, and what they only suspect. */
data class SetFactList(val sure: List<String>, val uncertain: List<String>) {
    val text: String get() = (sure + uncertain.map { "Maybe: $it" }).joinToString(" ")
}

object SetFacts {
    fun facts(t: SetTrace): SetFactList {
        val sure = mutableListOf<String>()
        val unsure = mutableListOf<String>()
        val hold = t.type.measure == Measure.SECONDS
        sure += if (hold) "Held ${t.reps} seconds of ${t.target}." else "Saw ${t.reps} reps of ${t.target}."
        val dir = t.deeperIsLower
        if (!hold && dir != null && t.depth.size >= 6) {
            val first = t.depth.take(3).average(); val last = t.depth.takeLast(3).average()
            val shallower = if (dir) last - first else first - last
            if (shallower >= 8) sure += "Last 3 reps were shallower (about ${last.roundToInt()} degrees against ${first.roundToInt()})."
        }
        if (!hold && AutoRest.nearFailure(t.reps, t.reps, t.repMs)) sure += "The last reps were slower than the first."
        if (t.pauses.isNotEmpty()) sure += "Paused ${t.pauses.size} ${if (t.pauses.size == 1) "time" else "times"}: ${t.pauses.distinct().joinToString(", ").lowercase()}."
        if (t.frames > 0) t.notes.entries.sortedByDescending { it.value }.forEach { (note, n) ->
            val pct = n * 100 / t.frames
            if (pct >= 15) unsure += "$note in about $pct% of the set."
        }
        return SetFactList(sure, unsure)
    }

    fun prompt(t: SetTrace): String = buildString {
        val f = facts(t)
        append("Facts about one ").append(t.type.label.lowercase()).append(" set: ").append(f.text).append('\n')
        append("Rest now: ").append(t.restSec).append(" s.\n")
        append("Answer with one JSON object only, exactly these 6 keys, no other text:\n")
        append("""{"facts":[up to 3 short plain sentences using only the facts],"uncertain":[up to 2 short sentences for the Maybe facts],"position":"one camera position tip" or null,"range":"keep" or "easier" or "deeper","nextReps":number,"restSec":number}""").append('\n')
        append("Only use numbers from the facts. nextReps is the next set's target")
        append(if (t.type.measure == Measure.SECONDS) " in seconds" else "").append(". restSec is the next break in seconds.")
    }
}

enum class RangeTip(val id: String, val label: String) { KEEP("keep", "Keep your range"), EASIER("easier", "Try an easier depth"), DEEPER("deeper", "Try a deeper range") }

/** The AI's look at a set, after the rules checked it. Suggestions are only proposals. */
data class SetAnalysis(
    val facts: List<String>,
    val uncertain: List<String>,
    val position: String?,
    val range: RangeTip,
    val nextReps: Int,
    val restSec: Int,
)

data class AnalysisRead(val analysis: SetAnalysis?, val error: String?)

/**
 * Reads the model's JSON strictly. Anything missing, extra text, invented numbers or a suggestion
 * outside the limits is a failure ("AI failed"), never fixed up or replaced by a rules answer.
 */
object SetAnalysisReader {
    private val keys = setOf("facts", "uncertain", "position", "range", "nextReps", "restSec")

    fun bands(t: SetTrace): IntRange {
        val hold = t.type.measure == Measure.SECONDS
        val base = maxOf(t.reps, 1)
        val lo = maxOf(1, base - if (hold) 15 else 3)
        val hi = minOf(t.type.measure.max, maxOf(t.target, base) + if (hold) 15 else 3)
        return lo..hi
    }

    fun read(raw: String?, t: SetTrace): AnalysisRead {
        fun fail(why: String) = AnalysisRead(null, why)
        val text = raw?.trim()?.removePrefix("```json")?.removePrefix("```")?.removeSuffix("```")?.trim() ?: return fail("no answer")
        if (!text.startsWith("{") || !text.endsWith("}")) return fail("the answer wasn't only JSON")
        val o = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: return fail("the answer wasn't valid JSON")
        if (o.keys != keys) return fail("the JSON had the wrong keys")
        fun strings(k: String): List<String>? = (o[k] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: return null }
        val facts = strings("facts") ?: return fail("facts weren't a list of sentences")
        val unsure = strings("uncertain") ?: return fail("uncertain wasn't a list of sentences")
        if (facts.isEmpty() || facts.size > 3 || unsure.size > 2) return fail("too many or no facts")
        if ((facts + unsure).any { it.isBlank() || it.length > 160 }) return fail("a fact was empty or too long")
        val known = Regex("""\d+""").findAll(SetFacts.facts(t).text + " " + t.restSec).map { it.value }.toSet()
        if ((facts + unsure).any { s -> Regex("""\d+""").findAll(s).any { it.value !in known } }) return fail("it used a number the set doesn't have")
        val pos = when (val p = o["position"]) {
            is JsonNull -> null
            is JsonPrimitive -> p.contentOrNull?.takeIf { p.isString && it.isNotBlank() && it.length <= 160 } ?: return fail("the position tip was empty or too long")
            else -> return fail("the position tip wasn't text")
        }
        val range = RangeTip.entries.firstOrNull { it.id == (o["range"] as? JsonPrimitive)?.contentOrNull } ?: return fail("range wasn't keep, easier or deeper")
        val next = (o["nextReps"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: return fail("nextReps wasn't a whole number")
        val rest = (o["restSec"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: return fail("restSec wasn't a whole number")
        val band = bands(t)
        if (next !in band) return fail("its next target ($next) was outside the safe range ${band.first} to ${band.last}")
        if (rest !in AutoRest.MIN..AutoRest.MAX_PULL) return fail("its rest ($rest s) was outside ${AutoRest.MIN} to ${AutoRest.MAX_PULL} s")
        return AnalysisRead(SetAnalysis(facts, unsure, pos, range, next, (rest / 5.0).roundToInt() * 5), null)
    }
}

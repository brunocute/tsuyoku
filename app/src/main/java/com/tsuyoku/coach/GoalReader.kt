package com.tsuyoku.coach

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

import kotlin.math.min

/**
 * Reads the typed goal (TRAINER.md 2b). The local AI answers in strict JSON ([fromAi]); any
 * failure falls back to [keywords], which also always runs the safety checks (pain, weight) so a
 * model can never hide them. Handles Hindi/English mixed typing (Latin or Devanagari) and typos.
 * The text never leaves the phone.
 */
object GoalReader {
    // ---------- words ----------
    private val goalWords: Map<GoalId, List<String>> = mapOf(
        GoalId.MUSCLE_UP to listOf("muscleup", "muscleups", "मसलअप"),
        GoalId.PULL_UP to listOf("pullup", "pullups", "chinup", "chinups", "पुलअप", "चिनअप"),
        GoalId.PUSH_UP to listOf("pushup", "pushups", "pressup", "pressups", "dand", "पुशअप", "दंड"),
        GoalId.DIP to listOf("dip", "dips", "डिप"),
        GoalId.RUN to listOf("run", "runs", "running", "runner", "jog", "jogging", "5k", "5km", "10k", "marathon", "daud", "daudna", "daudne", "दौड़", "दौड़ना", "दौड", "दौडना", "bhagna", "bhaagna"),
        GoalId.CORE to listOf("core", "abs", "plank", "planks", "hollow", "प्लैंक"),
        GoalId.SQUAT to listOf("squat", "squats", "legs", "leg", "baithak", "बैठक", "स्क्वाट"),
        GoalId.GENERAL to listOf("fit", "fitness", "fitter", "strong", "stronger", "strength", "healthy", "health", "stamina", "taakat", "takat", "ताकत", "mazboot", "majboot", "मजबूत", "फिट"),
    )
    private val painWords = setOf("pain", "painful", "hurt", "hurts", "hurting", "injury", "injured", "injuries", "sprain", "sprained", "fracture", "fractured", "broken", "surgery", "operation", "dard", "दर्द", "chot", "चोट", "ache", "aching")
    private val weightWords = setOf("weight", "lose", "losing", "fat", "kg", "kgs", "kilo", "kilos", "slim", "diet", "belly", "calorie", "calories", "bmi", "skinny", "thin", "bulk", "toned", "sixpack", "vajan", "vazan", "wajan", "वजन", "motapa", "मोटापा", "patla", "पतला", "petkam", "पेटकम")
    /** Skills the coach can't train, with the closest goals it can. */
    private val unsupportedWords: Map<String, List<GoalId>> = mapOf(
        "football" to listOf(GoalId.RUN, GoalId.GENERAL), "soccer" to listOf(GoalId.RUN, GoalId.GENERAL), "cricket" to listOf(GoalId.RUN, GoalId.GENERAL),
        "basketball" to listOf(GoalId.RUN, GoalId.GENERAL), "badminton" to listOf(GoalId.RUN, GoalId.GENERAL), "tennis" to listOf(GoalId.RUN, GoalId.GENERAL),
        "hockey" to listOf(GoalId.RUN, GoalId.GENERAL), "kabaddi" to listOf(GoalId.RUN, GoalId.GENERAL), "volleyball" to listOf(GoalId.RUN, GoalId.GENERAL),
        "swimming" to listOf(GoalId.RUN, GoalId.GENERAL), "boxing" to listOf(GoalId.GENERAL, GoalId.RUN), "karate" to listOf(GoalId.GENERAL, GoalId.RUN),
        "dance" to listOf(GoalId.RUN, GoalId.GENERAL), "dancing" to listOf(GoalId.RUN, GoalId.GENERAL),
        "handstand" to listOf(GoalId.PUSH_UP, GoalId.CORE), "planche" to listOf(GoalId.PUSH_UP, GoalId.CORE), "frontlever" to listOf(GoalId.PULL_UP, GoalId.CORE),
        "backflip" to listOf(GoalId.SQUAT, GoalId.CORE), "frontflip" to listOf(GoalId.SQUAT, GoalId.CORE), "splits" to listOf(GoalId.CORE),
        "yoga" to listOf(GoalId.CORE), "benchpress" to listOf(GoalId.PUSH_UP), "deadlift" to listOf(GoalId.SQUAT),
    )
    private val hindiNumbers = mapOf("ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "das" to 10, "pandrah" to 15, "bees" to 20, "tees" to 30, "pachas" to 50, "pachaas" to 50, "sau" to 100)
    private val timeUnits = setOf("day", "days", "week", "weeks", "month", "months", "year", "years", "din", "hafte", "hafta", "mahine", "mahina", "saal", "min", "mins", "minute", "minutes", "sec", "secs", "second", "seconds")
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val fullMonths = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
    private val weekdays = mapOf(
        "monday" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY, "wednesday" to DayOfWeek.WEDNESDAY, "thursday" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "saturday" to DayOfWeek.SATURDAY, "sunday" to DayOfWeek.SUNDAY,
        "somvar" to DayOfWeek.MONDAY, "mangalvar" to DayOfWeek.TUESDAY, "budhvar" to DayOfWeek.WEDNESDAY, "guruvar" to DayOfWeek.THURSDAY,
        "shukravar" to DayOfWeek.FRIDAY, "shanivar" to DayOfWeek.SATURDAY, "ravivar" to DayOfWeek.SUNDAY,
    )

    const val FOLLOW_UP = "Do you mean getting stronger, a skill like a pull-up, or running?"

    // ---------- text helpers ----------
    private fun normalize(text: String): List<String> {
        val digits = nfc(text).map { c -> if (c in '०'..'९') '0' + (c - '०') else c }.joinToString("")
        return digits.lowercase().replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ").trim().split(' ').filter { it.isNotEmpty() }
    }

    /** Edit distance with swaps of neighbours counted as one (optimal string alignment). */
    internal fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }

    /** One form for Devanagari letters typed with or without a separate nukta. */
    private fun nfc(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC)

    /** Common words a typo match must never turn into a goal ("plans" is not "planks"). */
    private val noFuzzy = setOf("plans", "plane", "plant", "plate", "string", "strings", "fight", "lungs", "legal", "pushy", "pulls", "pushes", "pulled", "pushed", "stung", "strange", "scores", "squad", "court", "cores", "sport", "sports")

    /** Exact, plural, or a small typo for longer words. */
    private fun matches(rawToken: String, rawKey: String): Boolean {
        val token = nfc(rawToken)
        val key = nfc(rawKey)
        if (token == key) return true
        if (token.length > 3 && token.endsWith("s") && token.dropLast(1) == key) return true
        // Typos only for Latin words: in Devanagari one letter apart is often another word (पुल, पुश).
        if (token.length < 5 || key.length < 5 || token in noFuzzy || !token.all { it in 'a'..'z' }) return false
        val allowed = if (key.length >= 8) 2 else 1
        return distance(token, key) <= allowed || (token.endsWith("s") && distance(token.dropLast(1), key) <= allowed)
    }

    /** Index → the token, plus joined neighbours ("pull up" → "pullup") at the first word's index. */
    private fun candidates(tokens: List<String>): List<Pair<Int, String>> =
        tokens.mapIndexed { i, t -> i to t } + tokens.zipWithNext().mapIndexed { i, (a, b) -> i to a + b }

    private fun number(tok: String): Int? = tok.toIntOrNull() ?: hindiNumbers[tok]

    // ---------- keywords ----------
    fun keywords(text: String, today: LocalDate): GoalReading {
        val tokens = normalize(text)
        val cands = candidates(tokens)
        // Goals in the order they were typed; longer keys first so "muscle up" isn't read as a pull-up.
        val found = linkedMapOf<GoalId, Int>()
        val usedAt = HashSet<Int>()
        for ((goal, keys) in goalWords) {
            val hit = cands.filter { (_, c) -> keys.any { matches(c, it) } }.minByOrNull { it.first } ?: continue
            if (goal == GoalId.PULL_UP && GoalId.MUSCLE_UP in found && hit.first == found[GoalId.MUSCLE_UP]) continue
            found[goal] = hit.first
            usedAt += hit.first
        }
        if (found.size > 1) found.remove(GoalId.GENERAL)
        var goals = found.entries.sortedBy { it.value }.map { it.key }

        val pain = cands.any { (_, c) -> painWords.any { nfc(it) == c } }
        val weight = cands.any { (_, c) -> weightWords.any { nfc(it) == c } } || tokens.zipWithNext().any { (a, b) -> a == "six" && b.startsWith("pack") }
        val unsupported = cands.firstOrNull { (_, c) -> unsupportedWords.keys.any { k -> c == k || (k.length >= 6 && matches(c, k)) } }
            ?.let { (_, c) -> unsupportedWords.keys.first { k -> c == k || matches(c, k) } }

        // Numbers next to a goal word (not ones that are part of a date or a time span).
        val targets = HashMap<GoalId, Int>()
        for ((i, tok) in tokens.withIndex()) {
            if (tok == "5k" || tok == "5km") { targets[GoalId.RUN] = 5; continue }
            if (tok == "10k") { targets[GoalId.RUN] = 10; continue }
            val n = number(tok) ?: continue
            val next = tokens.getOrNull(i + 1)
            // Number words (das, bees) only count right before the goal word.
            if (tok.toIntOrNull() == null && goalAt(i + 1, found) == null) continue
            if (next != null && next in timeUnits) continue
            if (next == "km" || next == "k" || next == "kilometre" || next == "kilometres" || next == "kilometer" || next == "kilometers") {
                if (GoalId.RUN in goals || goals.isEmpty()) targets[GoalId.RUN] = n
                continue
            }
            val after = (1..3).firstNotNullOfOrNull { k -> goalAt(i + k, found) }
            val near = after ?: (1..2).firstNotNullOfOrNull { k -> goalAt(i - k, found) }
            if (near != null && n in 1..1_000 && near !in targets) targets[near] = n
        }

        val date = date(tokens, today)
        var followUp: String? = null
        if (weight) {
            goals = listOf(GoalId.GENERAL, GoalId.RUN)
            targets.clear()
        } else if (unsupported != null) {
            goals = (goals + unsupportedWords.getValue(unsupported)).distinct()
        } else if (goals.isEmpty() && !pain) {
            followUp = FOLLOW_UP
        }
        if (goals.isEmpty() && pain) goals = listOf(GoalId.GENERAL)
        val reading = GoalReading(text.trim(), goals, targets.filterKeys { it in goals }, date?.toEpochDay(), followUp, unsupported, weight, pain, source = GoalSource.KEYWORDS)
        return reading.copy(dateNotGuaranteed = unrealistic(reading, today))
    }

    private fun goalAt(i: Int, found: Map<GoalId, Int>): GoalId? = found.entries.firstOrNull { it.value == i }?.key

    private fun monthIndex(tok: String): Int? {
        fullMonths.indexOf(tok).takeIf { it >= 0 }?.let { return it }
        return months.indexOf(tok).takeIf { it >= 0 && tok != "may" && tok != "mar" }
    }

    /** "by Friday", "march tak", "15 march", "in 6 months", "2 hafte mein", "next week". */
    internal fun date(tokens: List<String>, today: LocalDate): LocalDate? {
        for ((i, tok) in tokens.withIndex()) {
            weekdays[tok]?.let { dow ->
                var d = today.with(TemporalAdjusters.next(dow))
                if (d == today) d = d.plusDays(7)
                return d
            }
            val m = monthIndex(tok) ?: if (tok == "may" && (tokens.getOrNull(i - 1) in setOf("by", "in", "till", "until", "before") || tokens.getOrNull(i + 1) == "tak")) 4 else null
            if (m != null) {
                var year = today.year
                if (m + 1 < today.monthValue) year++
                val day = (tokens.getOrNull(i - 1)?.toIntOrNull() ?: tokens.getOrNull(i + 1)?.toIntOrNull())?.takeIf { it in 1..31 }
                val first = LocalDate.of(year, m + 1, 1)
                val d = if (day != null) first.withDayOfMonth(min(day, first.lengthOfMonth())) else first.withDayOfMonth(first.lengthOfMonth())
                return if (d.isBefore(today)) d.plusYears(1) else d
            }
            val n = number(tok)
            val unit = tokens.getOrNull(i + 1)
            if (n != null && n in 1..36 && unit != null) {
                when (unit) {
                    "day", "days", "din" -> return today.plusDays(n.toLong())
                    "week", "weeks", "hafte", "hafta" -> return today.plusWeeks(n.toLong())
                    "month", "months", "mahine", "mahina" -> return today.plusMonths(n.toLong())
                    "year", "years", "saal" -> return today.plusYears(n.toLong())
                }
            }
            if (tok == "next" || tok == "agle" || tok == "agla") when (tokens.getOrNull(i + 1)) {
                "week", "hafte", "hafta" -> return today.plusWeeks(1)
                "month", "mahine", "mahina" -> return today.plusMonths(1)
                "year", "saal" -> return today.plusYears(1)
            }
            if (tok == "tomorrow") return today.plusDays(1)
        }
        return null
    }

    /** Weeks safe progress needs at the least (one ladder step a week, about a rep a week after). */
    private fun weeksNeeded(goal: GoalId, target: Int?): Double = when (goal) {
        GoalId.PULL_UP -> 6.0 + maxOf(0, (target ?: 1) - 1)
        GoalId.PUSH_UP -> 4.0 + maxOf(0, (target ?: 8) - 8) / 2.0
        GoalId.DIP -> 6.0 + maxOf(0, (target ?: 1) - 1)
        GoalId.MUSCLE_UP -> 16.0 + 2.0 * maxOf(0, (target ?: 1) - 1)
        GoalId.RUN -> 8.0 + 2.0 * maxOf(0, (target ?: 5) - 5)
        GoalId.CORE -> (target ?: 30) / 10.0
        GoalId.SQUAT -> (target ?: 15) / 5.0
        GoalId.GENERAL -> 0.0
    }

    private val hugeNumber = mapOf(GoalId.PULL_UP to 30, GoalId.PUSH_UP to 100, GoalId.DIP to 40, GoalId.MUSCLE_UP to 15, GoalId.RUN to 42, GoalId.SQUAT to 200, GoalId.CORE to 300)

    /** A date or number far beyond safe progress: kept, but the date is not guaranteed. */
    fun unrealistic(r: GoalReading, today: LocalDate): Boolean {
        if (r.goals.any { g -> r.targets[g]?.let { it > (hugeNumber[g] ?: Int.MAX_VALUE) } == true }) return true
        val by = r.byEpochDay ?: return false
        val weeks = (by - today.toEpochDay()) / 7.0
        return r.goals.any { weeksNeeded(it, r.targets[it]) > weeks }
    }

    // ---------- local AI ----------
    @Serializable
    private data class AiGoal(
        val goals: List<String>,
        val target: Int?,
        val date: String?,
        val unclear: Boolean,
        val unsupported: String?,
        val weight: Boolean,
        val pain: Boolean,
    )

    // Every key required, nothing extra: an answer that doesn't fit exactly is a failure, never guessed.
    private val strict = Json { ignoreUnknownKeys = false; isLenient = false; explicitNulls = true }

    /** The prompt for the local model: the text, the supported ids, the exact JSON shape and one example. */
    fun prompt(text: String, today: LocalDate): String = buildString {
        append("Today is ").append(today).append(". Read a fitness goal a teenager typed (it may mix Hindi and English or have typos).\n")
        append("Supported goal ids: ").append(GoalId.entries.joinToString(", ") { it.id }).append(".\n")
        append("Answer with one JSON object only, exactly these 7 keys, no other text:\n")
        append("""{"goals":[ids, most important first, at most 3],"target":number or null,"date":"YYYY-MM-DD" or null,"unclear":true or false,"unsupported":"the unsupported skill in 1-2 words" or null,"weight":true or false,"pain":true or false}""").append('\n')
        append("target is reps, plank seconds, or km for run, only if they typed a number. weight is true for weight, diet or body-shape goals. pain is true for any pain or injury.\n")
        append("Example. Goal text: 20 pushups\n")
        append("""{"goals":["push_up"],"target":20,"date":null,"unclear":false,"unsupported":null,"weight":false,"pain":false}""").append('\n')
        append("Goal text: ").append(text.trim())
    }

    /** The model's answer read strictly: a reading, or the exact reason it was rejected. */
    data class AiRead(val reading: GoalReading?, val error: String?)

    /** The model's reply, if it's strict JSON that passes every check; else null (shown as "AI failed"). */
    fun fromAi(reply: String?, text: String, today: LocalDate): GoalReading? = readAi(reply, text, today).reading

    fun readAi(reply: String?, text: String, today: LocalDate): AiRead {
        fun fail(why: String) = AiRead(null, why)
        var t = reply?.trim() ?: return fail("no answer")
        if (t.startsWith("```")) t = t.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        if (!t.startsWith("{") || !t.endsWith("}")) return fail("the answer wasn't only JSON")
        val ai = runCatching { strict.decodeFromString(AiGoal.serializer(), t) }.getOrElse { return fail("the JSON didn't match: ${it.message?.lineSequence()?.firstOrNull()?.take(120)}") }
        val goals = ai.goals.map { GoalId.byId(it) ?: return fail("unknown goal id \"$it\"") }
        if (goals.size > 3 || goals.distinct().size != goals.size) return fail("too many or repeated goals")
        if (goals.isEmpty() && !ai.unclear && !ai.weight && !ai.pain) return fail("no goal and not marked unclear")
        val target = ai.target
        if (target != null && (goals.isEmpty() || target !in 1..(if (goals.first() == GoalId.RUN) 50 else 1_000))) return fail("target $target is outside the safe range")
        val date = ai.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: return fail("date \"$it\" isn't a date") }
        if (date != null && (!date.isAfter(today) || date.isAfter(today.plusYears(3)))) return fail("date $date is in the past or too far ahead")
        val unsupported = ai.unsupported?.trim()?.lowercase()
        if (unsupported != null && (unsupported.length > 40 || !unsupported.all { it.isLetter() || it == ' ' || it == '-' })) return fail("unsupported skill text isn't plain words")

        // Safety never depends on the model: the keyword checks always run as well.
        val kw = keywords(text, today)
        val weight = ai.weight || kw.weightGoal
        val pain = ai.pain || kw.pain
        var g = goals
        var targets = if (target != null) mapOf(goals.first() to target) else emptyMap()
        if (weight) { g = listOf(GoalId.GENERAL, GoalId.RUN); targets = emptyMap() }
        if (g.isEmpty() && pain) g = listOf(GoalId.GENERAL)
        val r = GoalReading(text.trim(), g, targets, date?.toEpochDay(), if (ai.unclear && g.isEmpty()) FOLLOW_UP else null, unsupported?.takeIf { it.isNotEmpty() }, weight, pain, source = GoalSource.AI)
        return AiRead(r.copy(dateNotGuaranteed = unrealistic(r, today)), null)
    }

    // ---------- words shown ----------
    /** "First pull-up + Run 5 km". */
    fun understood(r: GoalReading): String {
        if (r.goals.isEmpty()) return "Not sure yet"
        return r.goals.joinToString(" + ") { g ->
            val n = r.targets[g]
            when (g) {
                GoalId.PULL_UP -> if (n == null || n == 1) "First pull-up" else "$n pull-ups"
                GoalId.PUSH_UP -> if (n == null) "More push-ups" else "$n push-ups"
                GoalId.DIP -> if (n == null || n == 1) "First dip" else "$n dips"
                GoalId.MUSCLE_UP -> if (n == null || n == 1) "First muscle-up" else "$n muscle-ups"
                GoalId.RUN -> "Run ${n ?: 5} km"
                GoalId.CORE -> if (n == null) "Stronger core" else "Hold a plank for $n s"
                GoalId.SQUAT -> if (n == null) "Stronger legs" else "$n squats"
                GoalId.GENERAL -> if (r.weightGoal) "Get fitter" else "General strength"
            }
        }
    }

    /** One plain line under "Coach understood" about the plan's shape. */
    fun planLine(r: GoalReading): String = r.goals.joinToString(" ") { g ->
        when (g) {
            GoalId.PULL_UP -> "Starts at dead hangs and works up the pull-up ladder."
            GoalId.MUSCLE_UP -> "Pull-ups and dips come first, then the transition."
            GoalId.DIP -> "Support holds, bench dips, then slow negatives."
            GoalId.PUSH_UP -> "Starts at the push-up step you can do now."
            GoalId.RUN -> "Walk and run intervals that slowly get longer."
            GoalId.CORE -> "Planks first, then harder holds."
            GoalId.SQUAT -> "Squat steps, then split squats."
            GoalId.GENERAL -> "A balanced week of strength and walking or running."
        }
    }.ifEmpty { "Tell the coach what you'd like to do." }

    /** Weight, unsupported, date and pain notes, or null. */
    fun note(r: GoalReading): String? = listOfNotNull(
        if (r.pain) "You mentioned pain. That comes first: rest it, tell a parent or adult, and see a doctor if it's sharp, swollen or doesn't go away." else null,
        if (r.weightGoal) "The coach doesn't set weight, diet or body-shape targets. It can build strength and running instead." else null,
        r.unsupported?.let { "The coach can't train $it itself. Closest: ${r.goals.joinToString(" and ") { g -> closestName(g) }}." },
        if (r.dateNotGuaranteed) "A date is a hope, not a promise: it's not guaranteed, and the plan won't rush to meet it." else null,
    ).joinToString(" ").ifEmpty { null }

    private fun closestName(g: GoalId) = when (g) {
        GoalId.PULL_UP -> "pull-ups"; GoalId.PUSH_UP -> "push-ups"; GoalId.DIP -> "dips"; GoalId.MUSCLE_UP -> "muscle-ups"
        GoalId.RUN -> "running"; GoalId.CORE -> "core"; GoalId.SQUAT -> "legs"; GoalId.GENERAL -> "general strength"
    }

}

package com.tsuyoku.data

import com.tsuyoku.run.RunMath
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** A distance with its unit, in the user's units: "6.20 km". */
internal fun dist(m: Double): String = "${RunMath.formatKm(m)} ${Units.distUnit}"

/** What a medal shows in its centre. */
enum class BadgeKind { FIRST, REPS, HOLD, DISTANCE, STREAK, WATER, TIME, SECRET }

/** Medal colour: bronze, silver, gold (in the app's own palette). */
enum class BadgeTier { BRONZE, SILVER, GOLD }

/**
 * One badge (item 12). [secret] ones hide their name and how to get them until earned. [beta]
 * ones come from camera counters still in beta and say so in their name.
 */
data class BadgeDef(
    val id: String,
    val name: String,
    val about: String,
    val kind: BadgeKind,
    val tier: BadgeTier,
    val secret: Boolean = false,
    val beta: Boolean = false,
)

/** Where a badge stands: earned on [earnedOn] (with the true [reason]), or [progress] of [target]. */
data class BadgeStatus(val def: BadgeDef, val earnedOn: LocalDate?, val reason: String, val progress: Int, val target: Int) {
    val earned: Boolean get() = earnedOn != null
}

/** Everything badges are computed from: the real history, nothing else. */
data class BadgeInput(
    val sessions: List<WorkoutSession>,
    val runs: List<SavedRun>,
    val water: WaterLog,
    val isRest: (LocalDate) -> Boolean = { false },
    val zone: ZoneId = ZoneId.systemDefault(),
    /** Secret badges earned by actions rather than history (e.g. the rare gold lap). */
    val unlockedSecrets: Map<String, Long> = emptyMap(),
)

/**
 * Badges from real history (item 12), recomputed in full each time, so past activity counts and
 * a deleted activity takes its badges with it. Nothing from calories, weight or training
 * without rest. Sets counted by a beta camera counter only count toward that exercise's own
 * badges, which are marked "(beta)". Runs only count from reliable GPS (see [RunBests]).
 */
object Badges {
    /** Camera counters still in beta (their picker names say so). */
    val BETA_COUNTERS = setOf(ExerciseType.MUSCLE_UP, ExerciseType.DIP, ExerciseType.LUNGE, ExerciseType.GLUTE_BRIDGE)

    private val repTiers = mapOf(
        ExerciseType.PUSH_UP to listOf(100, 500, 1_000),
        ExerciseType.PULL_UP to listOf(25, 100, 500),
        ExerciseType.MUSCLE_UP to listOf(10, 50, 100),
        ExerciseType.SQUAT to listOf(100, 500, 1_000),
        ExerciseType.SIT_UP to listOf(100, 500, 1_000),
        ExerciseType.DIP to listOf(50, 250, 1_000),
        ExerciseType.LUNGE to listOf(100, 500, 1_000),
        ExerciseType.JUMPING_JACK to listOf(100, 500, 2_000),
        ExerciseType.GLUTE_BRIDGE to listOf(100, 500, 1_000),
        ExerciseType.HIGH_KNEES to listOf(100, 500, 2_000),
    )
    private val holdTiers = mapOf(ExerciseType.PLANK to listOf(300, 1_800, 3_600), ExerciseType.WALL_SIT to listOf(300, 1_800, 3_600))
    private val tiers = BadgeTier.entries
    private fun holdText(s: Int) = if (s % 60 == 0) "${s / 60} minutes" else "$s seconds"

    val all: List<BadgeDef> = buildList {
        add(BadgeDef("first_set", "First set", "Finish your first set.", BadgeKind.FIRST, BadgeTier.BRONZE))
        add(BadgeDef("first_camera", "Counted by camera", "Let the camera count a whole set.", BadgeKind.FIRST, BadgeTier.BRONZE))
        add(BadgeDef("first_run", "First run", "Record a run with GPS.", BadgeKind.FIRST, BadgeTier.BRONZE))
        add(BadgeDef("first_walk", "First walk", "Record a walk with GPS.", BadgeKind.FIRST, BadgeTier.BRONZE))
        add(BadgeDef("first_brisk", "First brisk walk", "Record a brisk walk with GPS.", BadgeKind.FIRST, BadgeTier.BRONZE))
        add(BadgeDef("first_water", "Goal glass", "Reach your water goal for a day.", BadgeKind.WATER, BadgeTier.BRONZE))
        for ((type, ts) in repTiers) ts.forEachIndexed { i, n ->
            val beta = type in BETA_COUNTERS
            add(BadgeDef("reps_${type.name.lowercase()}_$n", "${"%,d".format(n)} ${type.label.lowercase()}" + if (beta) " (beta)" else "",
                "${"%,d".format(n)} ${type.unitPlural} in total" + if (beta) ", including sets the beta counter counted." else ".", BadgeKind.REPS, tiers[i], beta = beta))
        }
        for ((type, ts) in holdTiers) ts.forEachIndexed { i, s ->
            add(BadgeDef("hold_${type.name.lowercase()}_$s", "${holdText(s).replaceFirstChar { it.uppercase() }} of ${type.label.lowercase()}",
                "Hold ${type.label.lowercase()} for ${holdText(s)} in total.", BadgeKind.HOLD, tiers[i]))
        }
        listOf(10, 50, 100).forEachIndexed { i, km -> add(BadgeDef("km_total_$km", "$km km", "Walk and run $km km in total, with GPS.", BadgeKind.DISTANCE, tiers[i])) }
        add(BadgeDef("run_5k", "5 km run", "Run 5 km in one go.", BadgeKind.DISTANCE, BadgeTier.BRONZE))
        add(BadgeDef("run_10k", "10 km run", "Run 10 km in one go.", BadgeKind.DISTANCE, BadgeTier.SILVER))
        add(BadgeDef("run_half", "Half marathon", "Run 21.1 km in one go.", BadgeKind.DISTANCE, BadgeTier.GOLD))
        listOf(3, 7, 30).forEachIndexed { i, d -> add(BadgeDef("streak_$d", "$d-day streak", "Be active $d days in a row. Rest days in your timetable don't break it.", BadgeKind.STREAK, tiers[i])) }
        listOf(3, 7, 30).forEachIndexed { i, d -> add(BadgeDef("water_$d", "Water, $d days", "Reach your water goal $d days in a row.", BadgeKind.WATER, tiers[i])) }
        add(BadgeDef("early_bird", "Early bird", "Start a workout, walk or run before 7 am.", BadgeKind.TIME, BadgeTier.SILVER))
        add(BadgeDef("ghost_beaten", "Ghostbuster", "Race the ghost of a past walk or run, and beat it.", BadgeKind.TIME, BadgeTier.SILVER))
        add(BadgeDef("secret_hundred", "Exactly 100", "Exactly 100 reps of one exercise in a day.", BadgeKind.SECRET, BadgeTier.GOLD, secret = true))
        add(BadgeDef("secret_weekend", "Weekend warrior", "Be active on both days of one weekend.", BadgeKind.SECRET, BadgeTier.SILVER, secret = true))
        add(BadgeDef("secret_new_year", "First of the year", "Be active on 1 January.", BadgeKind.SECRET, BadgeTier.GOLD, secret = true))
        add(BadgeDef("secret_777", "Lucky 777", "A walk or run of exactly 7.77 km.", BadgeKind.SECRET, BadgeTier.GOLD, secret = true))
        add(BadgeDef("secret_gold_lap", "Gold lap", "Tsuyo's rarest trick: a 1 in 1000 tap.", BadgeKind.SECRET, BadgeTier.GOLD, secret = true))
    }

    private val byId = all.associateBy { it.id }
    fun def(id: String): BadgeDef? = byId[id]

    /** Sets that count for everything (not a beta counter's camera count). */
    private fun general(s: WorkoutSession) = s.reps > 0 && !(s.type in BETA_COUNTERS && !s.byHand)

    fun evaluate(input: BadgeInput): List<BadgeStatus> {
        val z = input.zone
        fun day(ms: Long) = WorkoutStats.localDate(ms, z)
        // Part 1d: reps added after a set (estimated or edited) never earn badges.
        val sessions = input.sessions.map { if (it.adjusted) it.copy(reps = it.verifiedReps) else it }.filter { it.reps > 0 }.sortedBy { it.startedAtMs }
        val gen = sessions.filter(::general)
        val runs = input.runs.filter { RunBests.reliable(it) }.sortedBy { it.startedAtMs }
        val out = HashMap<String, BadgeStatus>()
        fun put(id: String, on: LocalDate?, reason: String, progress: Int, target: Int) {
            val d = byId.getValue(id)
            out[id] = BadgeStatus(d, on, reason, progress.coerceAtMost(target), target)
        }

        // Firsts.
        gen.firstOrNull().let { put("first_set", it?.let { s -> day(s.startedAtMs) }, it?.let { s -> "${s.reps} ${s.type.amount(s.reps)}, your first set." } ?: "", if (it != null) 1 else 0, 1) }
        gen.firstOrNull { !it.byHand && it.type.camera }.let { put("first_camera", it?.let { s -> day(s.startedAtMs) }, it?.let { s -> "${s.reps} ${s.type.amount(s.reps)}, counted by the camera." } ?: "", if (it != null) 1 else 0, 1) }
        for ((id, kind) in listOf("first_run" to ActivityKind.RUN, "first_walk" to ActivityKind.WALK, "first_brisk" to ActivityKind.BRISK_WALK)) {
            val r = runs.firstOrNull { it.kind == kind }
            put(id, r?.let { day(it.startedAtMs) }, r?.let { "${dist(it.distanceM)}, your first ${kind.label.lowercase()}." } ?: "", if (r != null) 1 else 0, 1)
        }

        // Rep and hold totals: the day the running total first reached each tier.
        for ((type, ts) in repTiers + holdTiers) {
            val counted = sessions.filter { it.type == type && (type in BETA_COUNTERS || general(it)) }
            var total = 0
            val reachedOn = HashMap<Int, LocalDate>()
            for (s in counted) { total += s.reps; ts.filter { it <= total && it !in reachedOn }.forEach { reachedOn[it] = day(s.startedAtMs) } }
            for (n in ts) {
                val id = if (type in holdTiers) "hold_${type.name.lowercase()}_$n" else "reps_${type.name.lowercase()}_$n"
                val reason = if (type in holdTiers) "${holdText(n)} of ${type.label.lowercase()} held in total." else "$n ${type.unitPlural} in total."
                put(id, reachedOn[n], reason, total, n)
            }
        }

        // Distance: totals and single runs.
        var metres = 0.0
        val kmOn = HashMap<Int, LocalDate>()
        for (r in runs) { metres += r.distanceM; listOf(10, 50, 100).filter { it * 1000.0 <= metres && it !in kmOn }.forEach { kmOn[it] = day(r.startedAtMs) } }
        for (km in listOf(10, 50, 100)) put("km_total_$km", kmOn[km], "$km km walked and run in total.", (metres / 1000).toInt(), km)
        for ((id, m) in listOf("run_5k" to 5_000.0, "run_10k" to 10_000.0, "run_half" to 21_097.5)) {
            val r = runs.firstOrNull { it.kind == ActivityKind.RUN && it.distanceM >= m }
            val best = runs.filter { it.kind == ActivityKind.RUN }.maxOfOrNull { it.distanceM } ?: 0.0
            put(id, r?.let { day(it.startedAtMs) }, r?.let { "${dist(it.distanceM)} in one run." } ?: "", (best / 100).toInt(), (m / 100).toInt())
        }

        // Streaks: active days in a row; empty timetable rest days don't break it.
        val active = (gen.map { day(it.startedAtMs) } + runs.map { day(it.startedAtMs) }).toSortedSet()
        val streakOn = HashMap<Int, LocalDate>()
        var longest = 0
        if (active.isNotEmpty()) {
            var d = active.first()
            var run = 0
            while (!d.isAfter(active.last())) {
                when {
                    d in active -> { run++; longest = maxOf(longest, run); listOf(3, 7, 30).filter { it <= run && it !in streakOn }.forEach { streakOn[it] = d } }
                    input.isRest(d) -> Unit
                    else -> run = 0
                }
                d = d.plusDays(1)
            }
        }
        for (n in listOf(3, 7, 30)) put("streak_$n", streakOn[n], "$n active days in a row.", longest, n)

        // Water: days the goal was met, in a row.
        val waterByDay = input.water.entries.groupBy { day(it.atMs) }.mapValues { (_, e) -> e.sumOf { it.ml } }
        val met = waterByDay.filterValues { it >= input.water.goalMl }.keys.toSortedSet()
        put("first_water", met.firstOrNull(), met.firstOrNull()?.let { "${Units.water(waterByDay.getValue(it))} on your first goal day." } ?: "", if (met.isEmpty()) 0 else 1, 1)
        val waterOn = HashMap<Int, LocalDate>()
        var bestWater = 0
        var runW = 0
        var prev: LocalDate? = null
        for (d in met) {
            runW = if (prev != null && prev.plusDays(1) == d) runW + 1 else 1
            bestWater = maxOf(bestWater, runW)
            listOf(3, 7, 30).filter { it <= runW && it !in waterOn }.forEach { waterOn[it] = d }
            prev = d
        }
        for (n in listOf(3, 7, 30)) put("water_$n", waterOn[n], "Water goal met $n days in a row.", bestWater, n)

        // Early bird: started before 7 am (sets and GPS activities).
        val early = (gen.map { it.startedAtMs } + runs.map { it.startedAtMs }).sorted().firstOrNull { java.time.Instant.ofEpochMilli(it).atZone(z).hour < 7 }
        put("early_bird", early?.let { day(it) }, early?.let { "Started at ${java.time.Instant.ofEpochMilli(it).atZone(z).toLocalTime().withSecond(0).withNano(0)}." } ?: "", if (early != null) 1 else 0, 1)

        // Item 11: beat a ghost (any recording with a positive race result; not only "reliable" ones,
        // the race is its own measure).
        val ghost = input.runs.filter { (it.ghostResultS ?: 0) > 0 }.minByOrNull { it.startedAtMs }
        put("ghost_beaten", ghost?.let { day(it.startedAtMs) }, ghost?.let { "Beat your ghost by ${if (it.ghostResultS!! >= 60) "${it.ghostResultS / 60}:%02d".format(it.ghostResultS % 60) else "${it.ghostResultS} s"}." } ?: "", if (ghost != null) 1 else 0, 1)

        // Secrets.
        val hundred = gen.groupBy { day(it.startedAtMs) to it.type }.entries.filter { (k, v) -> k.second.measure == Measure.REPS && v.sumOf { it.reps } == 100 }.minByOrNull { it.key.first }
        put("secret_hundred", hundred?.key?.first, hundred?.let { "Exactly 100 ${it.key.second.unitPlural} on one day." } ?: "", if (hundred != null) 1 else 0, 1)
        val weekend = active.firstOrNull { it.dayOfWeek == DayOfWeek.SUNDAY && it.minusDays(1) in active }
        put("secret_weekend", weekend, if (weekend != null) "Active on Saturday and Sunday." else "", if (weekend != null) 1 else 0, 1)
        val ny = active.firstOrNull { it.monthValue == 1 && it.dayOfMonth == 1 }
        put("secret_new_year", ny, if (ny != null) "Active on 1 January ${ny.year}." else "", if (ny != null) 1 else 0, 1)
        val lucky = runs.firstOrNull { it.distanceM >= 7_765.0 && it.distanceM < 7_775.0 }
        put("secret_777", lucky?.let { day(it.startedAtMs) }, if (lucky != null) "${dist(lucky.distanceM)}, exactly." else "", if (lucky != null) 1 else 0, 1)

        // Action secrets (added by other features) keep their own day.
        for ((id, atMs) in input.unlockedSecrets) byId[id]?.let { put(id, day(atMs), it.about, 1, 1) }

        return all.mapNotNull { out[it.id] }
    }

    /** Ids earned now. */
    fun earnedIds(statuses: List<BadgeStatus>): Set<String> = statuses.filter { it.earned }.map { it.def.id }.toSet()
}

/**
 * Personal bests after a walk or run (item 12): longest, fastest 1 km and 5 km (runs), best
 * week, longest streak. Only from reliable GPS: a route with a jump faster than a car is ignored
 * for speed, and windows never cross a pause.
 */
object RunBests {
    /** Faster than this between two fixes is a GPS jump, not you. */
    const val MAX_MPS = 12.0

    data class Best(val title: String, val reason: String)

    /** No jumps at all and a sane overall pace: safe to award from. */
    fun reliable(r: SavedRun): Boolean {
        if (r.distanceM <= 0 || r.activeDurationMs <= 0) return false
        if (r.distanceM / (r.activeDurationMs / 1000.0) > 8.0) return false
        return r.segments.all { seg -> seg.zipWithNext().all { (a, b) -> speed(a, b) <= MAX_MPS } }
    }

    private fun speed(a: com.tsuyoku.run.RunPoint, b: com.tsuyoku.run.RunPoint): Double {
        val dt = (b.tMs - a.tMs) / 1000.0
        val d = RunMath.haversineM(a.lat, a.lon, b.lat, b.lon)
        return if (dt <= 0) (if (d > 5) Double.MAX_VALUE else 0.0) else d / dt
    }

    /** Fastest time (ms) over [metres] inside one segment, interpolated, or null. */
    fun fastestMs(r: SavedRun, metres: Double): Long? {
        var best: Double? = null
        for (seg in r.segments) {
            if (seg.size < 2) continue
            val cum = DoubleArray(seg.size)
            for (i in 1 until seg.size) cum[i] = cum[i - 1] + RunMath.haversineM(seg[i - 1].lat, seg[i - 1].lon, seg[i].lat, seg[i].lon)
            var j = 0
            for (i in seg.indices) {
                if (j < i) j = i
                while (j < seg.size && cum[j] - cum[i] < metres) j++
                if (j >= seg.size) break
                // Interpolate where exactly [metres] was reached between j-1 and j.
                val over = cum[j] - cum[i] - metres
                val stepD = cum[j] - cum[j - 1]
                val stepT = (seg[j].tMs - seg[j - 1].tMs).toDouble()
                val t = (seg[j].tMs - seg[i].tMs) - if (stepD > 0) stepT * over / stepD else 0.0
                if (t > 0 && (best == null || t < best)) best = t
            }
        }
        return best?.toLong()
    }

    private fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
    private fun diff(ms: Long): String { val s = ms / 1000; return if (s >= 60) "${s / 60} min ${s % 60} s" else "$s s" }

    /**
     * The bests [run] set against everything before it (empty if none, or if it isn't reliable).
     * [activeDaysBefore]: days with a set or activity that started before this run.
     */
    fun bests(run: SavedRun, all: List<SavedRun>, activeDaysBefore: Set<LocalDate>, isRest: (LocalDate) -> Boolean, zone: ZoneId = ZoneId.systemDefault()): List<Best> {
        if (!reliable(run)) return emptyList()
        val before = all.filter { it.id != run.id && it.startedAtMs < run.startedAtMs && reliable(it) }
        val out = mutableListOf<Best>()
        val same = before.filter { it.kind == run.kind }
        val longest = same.maxOfOrNull { it.distanceM }
        if (longest != null && run.distanceM > longest + 10) {
            out += Best("Longest ${run.kind.label.lowercase()}", "${dist(run.distanceM)}, ${dist(run.distanceM - longest)} further.")
        }
        if (run.kind == ActivityKind.RUN) for ((m, name) in listOf(1_000.0 to "1 km", 5_000.0 to "5 km")) {
            val mine = fastestMs(run, m) ?: continue
            val prevBest = same.mapNotNull { fastestMs(it, m) }.minOrNull() ?: continue
            if (mine < prevBest - 999) out += Best("Fastest $name", "${clock(mine)}, ${diff(prevBest - mine)} faster.")
        }
        // Best week (Monday to Sunday) by distance, once there's an earlier week to beat.
        fun weekOf(ms: Long) = WorkoutStats.localDate(ms, zone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val thisWeek = weekOf(run.startedAtMs)
        val weeks = (before + run).groupBy { weekOf(it.startedAtMs) }.mapValues { (_, v) -> v.sumOf { it.distanceM } }
        val mineWeek = weeks[thisWeek] ?: 0.0
        val prevWeeks = weeks.filterKeys { it < thisWeek }
        if (prevWeeks.isNotEmpty() && mineWeek > prevWeeks.values.max() + 10 && (weeks[thisWeek] ?: 0.0) - run.distanceM < prevWeeks.values.max()) {
            out += Best("Best week", "${dist(mineWeek)} this week, ${dist(mineWeek - prevWeeks.values.max())} more than your best.")
        }
        // Longest streak ever, reached by this activity (the first of its day).
        val today = WorkoutStats.localDate(run.startedAtMs, zone)
        if (today !in activeDaysBefore) {
            val now = WorkoutStats.streakDays(activeDaysBefore + today, today, isRest)
            var longestBefore = 0
            if (activeDaysBefore.isNotEmpty()) {
                var d = activeDaysBefore.min(); var r = 0
                val last = activeDaysBefore.max()
                while (!d.isAfter(last)) { when { d in activeDaysBefore -> { r++; longestBefore = maxOf(longestBefore, r) }; isRest(d) -> Unit; else -> r = 0 }; d = d.plusDays(1) }
            }
            if (now >= 3 && now > longestBefore) out += Best("Longest streak", "$now days in a row, your longest yet.")
        }
        return out
    }
}

/** Which badges have had their unlock animation (each plays once). */
@Serializable
data class BadgeState(
    val celebrated: Set<String> = emptySet(),
    /** Set once the first time badges are computed: past ones are marked without a flood of animations. */
    val initialised: Boolean = false,
    /** Secret badges from actions (id to when), e.g. the rare gold lap. */
    val secrets: Map<String, Long> = emptyMap(),
)

class BadgeRepository(private val store: JsonStore<BadgeState>) {
    val state: StateFlow<BadgeState> = store.data
    val value: BadgeState get() = store.value
    suspend fun markCelebrated(ids: Set<String>) = store.update { it.copy(celebrated = it.celebrated + ids, initialised = true) }
    /** Badges no longer earned (a set undone, data deleted) celebrate again when earned again. */
    suspend fun forget(ids: Set<String>) = store.update { it.copy(celebrated = it.celebrated - ids) }
    suspend fun unlockSecret(id: String, atMs: Long) = store.update { if (id in it.secrets) it else it.copy(secrets = it.secrets + (id to atMs)) }
}

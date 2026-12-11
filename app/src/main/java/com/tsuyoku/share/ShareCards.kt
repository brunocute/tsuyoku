package com.tsuyoku.share

import com.tsuyoku.data.BadgeKind
import com.tsuyoku.data.BadgeStatus
import com.tsuyoku.data.BadgeTier
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.SavedRun
import com.tsuyoku.data.Units
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.run.RunMath
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

/** Output sizes (item 10), in pixels. */
enum class ShareSize(val w: Int, val h: Int, val label: String) {
    STORY(1080, 1920, "9:16"),
    PORTRAIT(1080, 1350, "4:5"),
    SQUARE(1080, 1080, "1:1"),
}

/** The looks, in the order the picker swipes through them. */
enum class ShareStyle(val label: String) {
    NEON("Neon route"),
    SKY("Sky"),
    BLOCKS("Block tower"),
    SWITCH("Switch"),
    POSTER("Big type"),
    RECEIPT("Receipt"),
    TRADING("Trading card"),
    PHOTO("My photo"),
    STICKER("Sticker"),
    /** Item 18: hidden until found (tap the style name 7 times on the share screen). */
    RETRO("Retro pixel");

    companion object {
        fun shown(retro: Boolean) = entries.filter { it != RETRO || retro }
    }
}

enum class ShareKind { RUN, WORKOUT, WEEK, BADGE }

data class ShareStat(val label: String, val value: String)

/**
 * Everything a share card shows, worked out from real data only (item 10). The styles never
 * invent a number: each reads what's here and leaves out what's missing.
 */
data class ShareCard(
    val kind: ShareKind,
    /** "Evening run", "Push-ups", "This week", a badge name. */
    val title: String,
    /** The big number and its unit: "5.02" "km", "120" "push-ups". */
    val hero: String,
    val heroUnit: String,
    /** Up to four supporting numbers. */
    val stats: List<ShareStat>,
    /** "Sat 5 Dec 2026", "30 Nov – 6 Dec 2026". */
    val dateLine: String,
    /** When it happened (the sky style places the sun or moon for this moment). */
    val atMs: Long,
    /** Where, if known (a route's start, else the weather place), for the sky. */
    val lat: Double? = null,
    val lon: Double? = null,
    val zone: String = ZoneId.systemDefault().id,
    /** Route segments as (lat, lon), empty when there is none. */
    val route: List<List<Pair<Double, Double>>> = emptyList(),
    /** The block tower: how many blocks, and what one block is. */
    val blocks: Int = 0,
    val blockLabel: String = "",
    /** Receipt lines (item, amount). */
    val lines: List<ShareStat> = emptyList(),
    /** For badge cards (and the trading card's emblem). */
    val badgeKind: BadgeKind? = null,
    val badgeTier: BadgeTier? = null,
    /** Short words for the trading card's three ratings, from lifetime totals. */
    val ratings: List<ShareStat> = emptyList(),
) {
    val hasRoute: Boolean get() = route.any { it.size > 1 }
}

/** Lifetime numbers for the trading card, from the history. */
data class Lifetime(val reps: Int, val km: Double, val streakBest: Int, val badges: Int)

object ShareCards {
    private val day = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())
    private val dm = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val dmy = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val hm = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

    const val MAX_BLOCKS = 60

    private fun zoned(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone)

    fun partOfDay(hour: Int): String = when (hour) {
        in 5..11 -> "Morning"
        in 12..16 -> "Afternoon"
        in 17..20 -> "Evening"
        else -> "Night"
    }

    fun grouped(n: Int): String = "%,d".format(n)

    fun ratings(l: Lifetime) = listOf(
        ShareStat("REPS", grouped(l.reps)),
        ShareStat(Units.distUnit.uppercase(), Units.distText(l.km * 1000, 1)),
        ShareStat("BEST STREAK", "${l.streakBest}d"),
    )

    /**
     * One walk or run, marked "GPS tracked". [all] and [target] are kept for callers; the route is
     * left out of the card unless the share screen's "Show route" is on.
     */
    fun forRun(run: SavedRun, all: List<SavedRun>, target: Double?, life: Lifetime, zone: ZoneId = ZoneId.systemDefault()): ShareCard {
        val at = zoned(run.startedAtMs, zone)
        val pace = RunMath.formatPace(RunMath.paceSecPerKm(run.distanceM, run.activeDurationMs))
        val time = duration(run.activeDurationMs)
        // A block is a quarter of a km (or mile); a whole one for long distances.
        val bigBlocks = Units.dist(run.distanceM) >= 12
        val blockWord = if (bigBlocks) "1 ${Units.distUnit}" else "0.25 ${Units.distUnit}"
        val stats = buildList {
            add(ShareStat("Time", time))
            add(ShareStat("Pace ${Units.paceUnit}", pace))
            if (run.movingMs > 0) add(ShareStat("Moving", duration(run.movingMs)))
            run.kcal?.let { add(ShareStat("Active kcal", it.roundToInt().toString())) }
        }
        val first = run.segments.firstOrNull { it.isNotEmpty() }?.firstOrNull()
        return ShareCard(
            kind = ShareKind.RUN,
            title = "${partOfDay(at.hour)} ${run.kind.noun}",
            hero = Units.distText(run.distanceM),
            heroUnit = Units.distUnit,
            stats = stats,
            dateLine = "${at.format(day)}, ${at.format(hm)} · GPS tracked",
            atMs = run.startedAtMs,
            lat = first?.lat, lon = first?.lon, zone = zone.id,
            // Only what was recorded: signal gaps show as breaks.
            route = com.tsuyoku.run.solidLines(run.shownSegments).map { seg -> seg.map { it.lat to it.lon } },
            blocks = (if (bigBlocks) Units.dist(run.distanceM) else Units.dist(run.distanceM) * 4).toInt().coerceIn(0, MAX_BLOCKS),
            blockLabel = "1 block = $blockWord",
            lines = listOf(ShareStat(run.kind.label.uppercase(), "${Units.distText(run.distanceM)} ${Units.distUnit}"), ShareStat("TIME", time), ShareStat("PACE", "$pace${Units.paceUnit}")) +
                (if (run.movingMs > 0) listOf(ShareStat("MOVING", duration(run.movingMs))) else emptyList()) +
                (run.kcal?.let { listOf(ShareStat("ACTIVE KCAL", it.roundToInt().toString())) } ?: emptyList()),
            ratings = ratings(life),
        )
    }

    /** One exercise on one day: every set of [type] on [date]. [goal] is that day's goal. */
    fun forWorkout(type: ExerciseType, date: LocalDate, sessions: List<WorkoutSession>, goal: Int, life: Lifetime, place: Pair<Double, Double>?, zone: ZoneId = ZoneId.systemDefault()): ShareCard {
        val sets = sessions.filter { it.type == type && it.reps > 0 && WorkoutStats.localDate(it.startedAtMs) == date }.sortedBy { it.startedAtMs }
        val total = sets.sumOf { it.reps }
        val best = sets.maxOfOrNull { it.reps } ?: 0
        val last = sets.lastOrNull()?.startedAtMs ?: date.atStartOfDay(zone).toInstant().toEpochMilli()
        fun amount(n: Int) = if (type.seconds) durationS(n) else grouped(n)
        val per = if (type.seconds) 30 else if (total > MAX_BLOCKS * 5) (total + MAX_BLOCKS - 1) / MAX_BLOCKS else if (total > MAX_BLOCKS) 5 else 1
        return ShareCard(
            kind = ShareKind.WORKOUT,
            title = type.label,
            hero = if (type.seconds) durationS(total) else grouped(total),
            heroUnit = if (type.seconds) "held" else type.amount(total),
            stats = buildList {
                add(ShareStat(if (sets.size == 1) "Set" else "Sets", sets.size.toString()))
                add(ShareStat("Best set", amount(best)))
                if (sets.any { !it.byHand }) add(ShareStat("Camera counted", "${sets.count { !it.byHand }} of ${sets.size}"))
                changes(sets, type)?.let { add(ShareStat("Changed", it)) }
                if (goal > 0) add(ShareStat("Day's goal", amount(goal)))
            }.take(4),
            dateLine = "${date.format(day)} · ${proof(sets)}",
            atMs = last, lat = place?.first, lon = place?.second, zone = zone.id,
            blocks = (total / per).coerceIn(0, MAX_BLOCKS),
            blockLabel = if (type.seconds) "1 block = 30 s" else "1 block = $per ${type.amount(per)}",
            lines = sets.mapIndexed { i, s -> ShareStat("SET ${i + 1}  ${zoned(s.startedAtMs, zone).format(hm)}", amount(s.reps)) } + ShareStat("TOTAL", amount(total)),
            ratings = ratings(life),
        )
    }

    /** Monday to Sunday containing [date]: every set, walk and run. */
    fun forWeek(date: LocalDate, sessions: List<WorkoutSession>, runs: List<SavedRun>, isRest: (LocalDate) -> Boolean, life: Lifetime, place: Pair<Double, Double>?, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): ShareCard {
        val mon = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val days = (0..6).map { mon.plusDays(it.toLong()) }
        val inWeek = sessions.filter { it.reps > 0 && WorkoutStats.localDate(it.startedAtMs) in days }
        val weekRuns = runs.filter { WorkoutStats.localDate(it.startedAtMs) in days }
        val reps = inWeek.filter { !it.type.seconds }.sumOf { it.reps }
        val held = inWeek.filter { it.type.seconds }.sumOf { it.reps }
        val km = weekRuns.sumOf { it.distanceM }
        val active = days.filter { d -> inWeek.any { WorkoutStats.localDate(it.startedAtMs) == d } || weekRuns.any { WorkoutStats.localDate(it.startedAtMs) == d } }
        val counted = days.count { !it.isAfter(today) && !(isRest(it) && it !in active) }.coerceAtLeast(1)
        val byType = inWeek.groupBy { it.type }.mapValues { (t, s) -> s.sumOf { it.reps } to t }.values.sortedByDescending { it.first }
        val heroIsKm = reps == 0 && km > 0
        val end = days.last()
        return ShareCard(
            kind = ShareKind.WEEK,
            title = if (!today.isBefore(mon) && !today.isAfter(end)) "This week" else "Week of ${mon.format(dm)}",
            hero = if (heroIsKm) Units.distText(km) else grouped(reps),
            heroUnit = if (heroIsKm) Units.distUnit else if (reps == 1) "rep" else "reps",
            stats = buildList {
                add(ShareStat("Active days", "${active.size} of 7"))
                if (km > 0 && !heroIsKm) add(ShareStat(Units.distUnit, Units.distText(km)))
                if (weekRuns.isNotEmpty()) add(ShareStat(if (weekRuns.size == 1) "Walk or run" else "Walks and runs", weekRuns.size.toString()))
                if (held > 0) add(ShareStat("Held", durationS(held)))
                add(ShareStat("Sets", inWeek.size.toString()))
            }.take(4),
            dateLine = "${mon.format(dm)} – ${end.format(dmy)}",
            atMs = (inWeek.map { it.startedAtMs } + weekRuns.map { it.startedAtMs }).maxOrNull() ?: mon.atStartOfDay(zone).toInstant().toEpochMilli(),
            lat = weekRuns.firstNotNullOfOrNull { r -> r.segments.firstOrNull { it.isNotEmpty() }?.first()?.lat } ?: place?.first,
            lon = weekRuns.firstNotNullOfOrNull { r -> r.segments.firstOrNull { it.isNotEmpty() }?.first()?.lon } ?: place?.second,
            zone = zone.id,
            route = weekRuns.maxByOrNull { it.distanceM }?.let { r -> com.tsuyoku.run.solidLines(r.shownSegments).map { seg -> seg.map { it.lat to it.lon } } } ?: emptyList(),
            blocks = active.size * 8,
            blockLabel = "8 blocks = 1 active day",
            lines = days.map { d ->
                val r = inWeek.filter { WorkoutStats.localDate(it.startedAtMs) == d && !it.type.seconds }.sumOf { it.reps }
                val k = weekRuns.filter { WorkoutStats.localDate(it.startedAtMs) == d }.sumOf { it.distanceM }
                ShareStat(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()).uppercase(),
                    listOfNotNull(r.takeIf { it > 0 }?.let { "${grouped(it)} reps" }, k.takeIf { it > 0 }?.let { "${Units.distText(it)} ${Units.distUnit}" })
                        .joinToString(" + ").ifEmpty { if (isRest(d)) "rest" else "–" })
            } + byType.take(3).map { (n, t) -> ShareStat(t.label.uppercase(), if (t.seconds) durationS(n) else grouped(n)) },
            ratings = ratings(life),
        )
    }

    /** An earned badge, with its true day and reason. */
    fun forBadge(s: BadgeStatus, life: Lifetime, place: Pair<Double, Double>?, zone: ZoneId = ZoneId.systemDefault()): ShareCard {
        val date = s.earnedOn ?: LocalDate.now(zone)
        return ShareCard(
            kind = ShareKind.BADGE,
            title = s.def.name,
            hero = s.def.name,
            heroUnit = s.def.tier.name.lowercase().replaceFirstChar { it.uppercase() },
            stats = listOf(ShareStat("Earned", date.format(dmy)), ShareStat("Why", s.reason)),
            dateLine = date.format(day),
            atMs = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            lat = place?.first, lon = place?.second, zone = zone.id,
            blocks = (life.badges * 2).coerceIn(1, MAX_BLOCKS),
            blockLabel = "2 blocks = 1 badge",
            lines = listOf(ShareStat("BADGE", s.def.name.uppercase()), ShareStat("TIER", s.def.tier.name), ShareStat("EARNED", date.format(dmy).uppercase()), ShareStat("BADGES SO FAR", life.badges.toString())),
            badgeKind = s.def.kind, badgeTier = s.def.tier,
            ratings = ratings(life),
        )
    }

    /**
     * How the numbers were got, said plainly (UX.md A11): "Camera counted" only when the camera
     * counted every set and nothing was changed afterwards. Never "verified".
     */
    fun proof(sets: List<WorkoutSession>): String {
        val camera = sets.count { !it.byHand }
        val changed = sets.any { !it.byHand && it.adjusted }
        return when {
            sets.isEmpty() || camera == 0 -> "Logged by hand"
            camera < sets.size -> "Camera counted $camera of ${sets.size} sets"
            changed -> "Camera counted, then edited"
            else -> "Camera counted"
        }
    }

    /** "+2 edited, 1 estimated": reps changed after the camera counted them; null when none were. */
    fun changes(sets: List<WorkoutSession>, type: ExerciseType): String? {
        if (type.seconds) return null
        val edited = sets.filter { !it.byHand }.sumOf { it.edited }
        val estimated = sets.filter { !it.byHand }.sumOf { it.estimated }
        return listOfNotNull(
            edited.takeIf { it != 0 }?.let { (if (it > 0) "+$it" else "$it") + " edited" },
            estimated.takeIf { it > 0 }?.let { "$it estimated" },
        ).joinToString(", ").ifEmpty { null }
    }

    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    fun durationS(sec: Int): String = if (sec >= 60) "%d:%02d".format(sec / 60, sec % 60) else "${sec}s"

    /** The file name a shared or saved card gets. */
    fun fileName(card: ShareCard, style: ShareStyle, size: ShareSize): String =
        "tsuyoku-${card.kind.name.lowercase()}-${style.name.lowercase()}-${size.label.replace(':', 'x')}-${card.atMs / 1000}.png"
}

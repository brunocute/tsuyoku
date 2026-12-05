package com.tsuyoku.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate

/** What one item in a block is. Exercises name an [ExerciseType]; the rest stand alone. */
@Serializable
enum class ItemKind(val label: String) {
    EXERCISE("Exercise"),
    WALK("Walk"),
    BRISK_WALK("Brisk walk"),
    RUN("Run"),
    /** Water tracking was removed (5 Dec). Kept only so older saved timetables still load; never shown or counted. */
    WATER("Water"),
    STEPS("Steps"),
}

/**
 * One activity in a block, with an optional target: reps or seconds for an exercise (its own
 * measure), metres for a walk, brisk walk or run, steps for steps. No target means
 * the usual daily goal (or, for walks and runs, "do one").
 */
@Serializable
data class BlockItem(
    val kind: ItemKind,
    val exercise: ExerciseType? = null,
    val target: Int? = null,
) {
    val label: String get() = if (kind == ItemKind.EXERCISE) exercise?.label ?: "Exercise" else kind.label

    /** Screen that starts this item (a route MainActivity understands). */
    fun route(counterRoute: (ExerciseType) -> String?): String = when (kind) {
        ItemKind.EXERCISE -> exercise?.let { counterRoute(it) ?: "log/${it.name}" } ?: "tab/WORKOUT"
        ItemKind.WALK -> ActivityKind.WALK.route
        ItemKind.BRISK_WALK -> ActivityKind.BRISK_WALK.route
        ItemKind.RUN -> ActivityKind.RUN.route
        ItemKind.WATER -> "home"
        ItemKind.STEPS -> "tab/STEPS"
    }

    /** "50 reps", "3 km", "8,000 steps"; null with no target. */
    fun targetText(): String? {
        val t = target ?: return null
        return when (kind) {
            ItemKind.EXERCISE -> "$t ${exercise?.measure?.short ?: "reps"}"
            ItemKind.WALK, ItemKind.BRISK_WALK, ItemKind.RUN -> "${formatKm(t)} ${Units.distUnit}"
            ItemKind.WATER -> null
            ItemKind.STEPS -> "%,d steps".format(t)
        }
    }

    companion object {
        fun formatKm(m: Int): String = if (!Units.imperial && m % 1000 == 0) "${m / 1000}" else Units.distText(m.toDouble(), 1)
    }
}

/** Which set a block belongs to in Daily mode with the alternate repeat. */
@Serializable
enum class BlockSet { A, B }

/**
 * A block in the timetable: one or more activities, an optional start time and length, and
 * (Weekly mode) the weekdays it's on, or (Daily alternate) its set.
 */
@Serializable
data class TimetableBlock(
    val id: String,
    /** Everything saved in the block, including old water items (kept so nothing saved is lost). */
    @SerialName("items") val saved: List<BlockItem>,
    /** Start in minutes after midnight; null for "any time". */
    val minuteOfDay: Int? = null,
    val minutes: Int = 30,
    /** Weekly mode: 1 = Monday .. 7 = Sunday. */
    val weekdays: Set<Int> = (1..7).toSet(),
    /** Daily mode, alternate repeat. */
    val set: BlockSet = BlockSet.A,
) {
    /** What the block holds today: everything but old water items. */
    val items: List<BlockItem> get() = saved.filter { it.kind != ItemKind.WATER }
    /** Only old water items: hidden everywhere. */
    val hidden: Boolean get() = saved.isNotEmpty() && items.isEmpty()
    val title: String get() = items.joinToString(" + ") { it.label }.ifEmpty { "Empty block" }
    /** The block with [shown] as its items; old water items stay saved. */
    fun withItems(shown: List<BlockItem>): TimetableBlock = copy(saved = shown + saved.filter { it.kind == ItemKind.WATER })
}

@Serializable
enum class TimetableMode { DAILY, WEEKLY }

@Serializable
enum class DailyRepeat(val label: String) {
    EVERY_DAY("Every day"),
    ALTERNATE("Alternate A/B"),
    EVERY_2_DAYS("Every 2 days"),
}

/** What a day is in the timetable. SKIPPED: it had blocks, all skipped for that date (item 20). */
enum class DayKind { TRAINING, REST, SKIPPED, NONE }

/**
 * The timetable (FIXES.md item 5). An empty one (no blocks) plans nothing and has no rest days,
 * so everything behaves as if there were no timetable. Repeat dates are counted in whole local
 * days from [startEpochDay] (a calendar date, not a time), so month and year ends, daylight
 * saving and time zone changes can't shift them.
 */
@Serializable
data class Timetable(
    val mode: TimetableMode = TimetableMode.DAILY,
    val blocks: List<TimetableBlock> = emptyList(),
    val repeat: DailyRepeat = DailyRepeat.EVERY_DAY,
    /** First day of the daily repeat (day A). Null means the epoch, so the pattern is still fixed. */
    val startEpochDay: Long? = null,
    /**
     * Skipped dates (item 20): epoch day to the block ids skipped that day, [WHOLE_DAY] for all
     * of them. Only that date changes; the repeat pattern doesn't move.
     */
    val skips: Map<Long, Set<String>> = emptyMap(),
) {
    /** Blocks on [date] that aren't skipped, in timetable order. */
    fun blocksOn(date: LocalDate): List<TimetableBlock> = scheduledOn(date).filterNot { isSkipped(date, it.id) }

    fun isSkipped(date: LocalDate, blockId: String): Boolean =
        skips[date.toEpochDay()]?.let { WHOLE_DAY in it || blockId in it } == true

    /** Skips one block ([blockId]) or, with null, the whole day. */
    fun skip(date: LocalDate, blockId: String? = null): Timetable {
        val d = date.toEpochDay()
        return copy(skips = skips + (d to ((skips[d] ?: emptySet()) + (blockId ?: WHOLE_DAY))))
    }

    /** Takes a skip back (Undo): one block, or with null, everything skipped that day. */
    fun unskip(date: LocalDate, blockId: String? = null): Timetable {
        val d = date.toEpochDay()
        val left = if (blockId == null) emptySet() else (skips[d] ?: emptySet()) - blockId
        return copy(skips = if (left.isEmpty()) skips - d else skips + (d to left))
    }

    /** Blocks the pattern puts on [date], skipped or not. */
    /** Blocks that show (old water-only blocks stay saved but hidden). */
    val shownBlocks: List<TimetableBlock> get() = blocks.filterNot { it.hidden }

    fun scheduledOn(date: LocalDate): List<TimetableBlock> = when (mode) {
        TimetableMode.WEEKLY -> shownBlocks.filter { date.dayOfWeek.value in it.weekdays }
        TimetableMode.DAILY -> when (repeat) {
            DailyRepeat.EVERY_DAY -> shownBlocks
            DailyRepeat.ALTERNATE -> setOn(date).let { s -> shownBlocks.filter { it.set == s } }
            DailyRepeat.EVERY_2_DAYS -> if (parity(date) == 0L) shownBlocks else emptyList()
        }
    }

    /**
     * 0 on the start date and every second day from it, 1 between. Counted in whole calendar
     * days, and carried on backwards before the start (so past streaks see the same pattern).
     */
    fun parity(date: LocalDate): Long = Math.floorMod(date.toEpochDay() - (startEpochDay ?: 0L), 2L)

    /** Alternate repeat: A on the start date and every other day from it, B between. */
    fun setOn(date: LocalDate): BlockSet = if (parity(date) == 0L) BlockSet.A else BlockSet.B

    fun dayKind(date: LocalDate): DayKind = when {
        shownBlocks.isEmpty() -> DayKind.NONE
        scheduledOn(date).isEmpty() -> DayKind.REST
        blocksOn(date).isEmpty() -> DayKind.SKIPPED
        else -> DayKind.TRAINING
    }

    /**
     * A day off: a rest day or a skipped one. Neither breaks nor adds to the streak, sends no
     * workout reminders and has no percent box. Logging anyway still counts.
     */
    fun isRest(date: LocalDate): Boolean = dayKind(date).let { it == DayKind.REST || it == DayKind.SKIPPED }

    /** The next day after [from] (within 14) that has blocks. */
    fun nextTrainingDay(from: LocalDate): LocalDate? =
        (1L..14L).map { from.plusDays(it) }.firstOrNull { dayKind(it) == DayKind.TRAINING }

    companion object {
        /** Old timetables (one daily time per activity) become one Daily block per activity, every day. */
        fun fromSlots(slots: Map<SlotActivity, Int>): Timetable = Timetable(
            mode = TimetableMode.DAILY,
            repeat = DailyRepeat.EVERY_DAY,
            blocks = SlotActivity.entries.mapNotNull { a ->
                val at = slots[a] ?: return@mapNotNull null
                TimetableBlock(id = "slot-${a.name}", saved = listOf(a.item), minuteOfDay = at, minutes = a.minutes)
            },
        )

        val weekdayLetters = DayOfWeek.entries.map { it.name.first().toString() }
        const val WHOLE_DAY = "*"
    }
}

/** Whether this item is [type] (an exercise, or running / brisk walking as walk-run items). */
fun BlockItem.matches(type: ExerciseType): Boolean = when (kind) {
    ItemKind.EXERCISE -> exercise == type
    ItemKind.RUN -> type == ExerciseType.RUNNING
    ItemKind.BRISK_WALK -> type == ExerciseType.BRISK_WALK
    else -> false
}

/**
 * FIXES.md item 17: a percent of daily goal is only shown for something planned on [date]
 * (not on rest days, unplanned days or with no timetable).
 */
fun Timetable.plans(type: ExerciseType, date: LocalDate): Boolean = blocksOn(date).any { b -> b.items.any { it.matches(type) } }

/** The item an old slot activity becomes. */
val SlotActivity.item: BlockItem get() = when (this) {
    SlotActivity.WALK -> BlockItem(ItemKind.WALK)
    SlotActivity.RUN -> BlockItem(ItemKind.RUN)
    SlotActivity.PUSH_UPS -> BlockItem(ItemKind.EXERCISE, ExerciseType.PUSH_UP)
    SlotActivity.PULL_UPS -> BlockItem(ItemKind.EXERCISE, ExerciseType.PULL_UP)
}

/** The timetable to use: the saved one, or the old slot times migrated (nothing is lost). */
val AppSettings.plan: Timetable get() = timetable ?: Timetable.fromSlots(slotMinutes)

/** Today's real numbers, for how far each item has got. */
data class DayProgressData(
    val day: LocalDate,
    val sessions: List<WorkoutSession>,
    val runs: List<SavedRun>,
    val steps: Int?,
    val stepGoal: Int,
    /** Daily goal for an exercise when the item has no target. */
    val goalFor: (ExerciseType) -> Int,
)

object TimetableProgress {
    /** 0..1 for one item on [d].day. */
    fun item(item: BlockItem, d: DayProgressData): Float {
        fun frac(done: Number, goal: Int) = (done.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f)
        fun gps(kind: ActivityKind, hand: ExerciseType?): Float {
            val today = d.runs.filter { it.kind == kind && WorkoutStats.localDate(it.startedAtMs) == d.day }
            val handLogged = hand != null && WorkoutStats.repsOn(d.sessions, hand, d.day) > 0
            val t = item.target ?: return if (today.isNotEmpty() || handLogged) 1f else 0f
            return frac(today.sumOf { it.distanceM }, t)
        }
        return when (item.kind) {
            ItemKind.EXERCISE -> item.exercise?.let { frac(WorkoutStats.repsOn(d.sessions, it, d.day), item.target ?: d.goalFor(it)) } ?: 0f
            ItemKind.WALK -> if (item.target == null) {
                // Like the old daily walk slot: any walk recorded, or the step goal reached.
                if (d.runs.any { it.kind == ActivityKind.WALK && WorkoutStats.localDate(it.startedAtMs) == d.day }) 1f
                else frac(d.steps ?: 0, d.stepGoal)
            } else gps(ActivityKind.WALK, null)
            ItemKind.BRISK_WALK -> gps(ActivityKind.BRISK_WALK, ExerciseType.BRISK_WALK)
            ItemKind.RUN -> gps(ActivityKind.RUN, ExerciseType.RUNNING)
            ItemKind.WATER -> 1f // never reached: water items are filtered out of blocks
            ItemKind.STEPS -> frac(d.steps ?: 0, item.target ?: d.stepGoal)
        }
    }

    fun block(block: TimetableBlock, d: DayProgressData): Float =
        if (block.items.isEmpty()) 0f else block.items.map { item(it, d) }.average().toFloat()

    /**
     * Whether every one of [d].day's blocks is done; null when the day has none (no timetable,
     * or a rest day), so the caller falls back to its usual workout goal.
     */
    fun allBlocksDone(t: Timetable, d: DayProgressData): Boolean? =
        t.blocksOn(d.day).takeIf { it.isNotEmpty() }?.all { block(it, d) >= 1f }

    /** Today's timetable target for an exercise (summed over today's blocks), or null. */
    fun targetFor(type: ExerciseType, t: Timetable, day: LocalDate): Int? =
        t.blocksOn(day).flatMap { it.items }.filter { it.kind == ItemKind.EXERCISE && it.exercise == type }
            .mapNotNull { it.target }.takeIf { it.isNotEmpty() }?.sum()
}

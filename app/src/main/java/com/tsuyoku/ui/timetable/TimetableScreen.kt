package com.tsuyoku.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.BlockItem
import com.tsuyoku.data.BlockSet
import com.tsuyoku.data.DailyRepeat
import com.tsuyoku.data.DayKind
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.ItemKind
import com.tsuyoku.data.Timetable
import com.tsuyoku.data.TimetableBlock
import com.tsuyoku.data.TimetableMode
import com.tsuyoku.data.plan
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.Stepper
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.TsuHeader
import com.tsuyoku.ui.theme.appBackground
import com.tsuyoku.ui.components.glass
import com.tsuyoku.ui.settings.Heading
import com.tsuyoku.ui.settings.ToggleButton
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

/**
 * The timetable editor (FIXES.md item 5): Daily or Weekly, blocks of one or more activities with
 * an optional time and targets, the daily repeat and its start date, and the next 14 days.
 * Every change is saved straight away.
 */
@Composable
fun TimetableScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val t = settings.plan
    val scope = rememberCoroutineScope()
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val today = LocalDate.now()
    fun change(f: (Timetable) -> Timetable) { scope.launch { container.settings.setTimetable(f) } }
    var editing by remember { mutableStateOf<TimetableBlock?>(null) }

    Column(
        Modifier.fillMaxSize().appBackground().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TsuHeader("Timetable", onBack = onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleButton("Daily", t.mode == TimetableMode.DAILY, Modifier.weight(1f)) { change { it.copy(mode = TimetableMode.DAILY) } }
                ToggleButton("Weekly", t.mode == TimetableMode.WEEKLY, Modifier.weight(1f)) { change { it.copy(mode = TimetableMode.WEEKLY) } }
            }
            if (t.mode == TimetableMode.DAILY) {
                Heading("Repeat")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DailyRepeat.entries.forEach { r ->
                        ToggleButton(r.label, t.repeat == r, Modifier.weight(1f)) { change { it.copy(repeat = r, startEpochDay = it.startEpochDay ?: today.toEpochDay()) } }
                    }
                }
                Text(
                    when (t.repeat) {
                        DailyRepeat.EVERY_DAY -> "All blocks, every day. No rest days."
                        DailyRepeat.ALTERNATE -> "Blocks in set A on the start day, set B the next, then A again. Give each block a set below."
                        DailyRepeat.EVERY_2_DAYS -> "All blocks on the start day, then a rest day, and so on."
                    },
                    style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
                )
                if (t.repeat != DailyRepeat.EVERY_DAY) {
                    val start = t.startEpochDay?.let(LocalDate::ofEpochDay) ?: today
                    Row(
                        Modifier.fillMaxWidth().glass(Corners.Card).padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Starts", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White)
                            Text(dayLabel(start, today), style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                        }
                        SecondaryButton("−", onClick = { change { it.copy(startEpochDay = start.minusDays(1).toEpochDay()) } }, height = 44.dp, modifier = Modifier.width(52.dp).semantics { contentDescription = "Start a day earlier" })
                        SecondaryButton("Today", onClick = { change { it.copy(startEpochDay = today.toEpochDay()) } }, height = 44.dp, modifier = Modifier.padding(horizontal = 6.dp))
                        SecondaryButton("+", onClick = { change { it.copy(startEpochDay = start.plusDays(1).toEpochDay()) } }, height = 44.dp, modifier = Modifier.width(52.dp).semantics { contentDescription = "Start a day later" })
                    }
                }
            } else {
                Text("Give each block its weekdays. Days with no blocks are rest days.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }

            Heading("Blocks")
            if (t.shownBlocks.isEmpty()) {
                Text("No blocks yet. A block is one or more activities, with a time if you like.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
            }
            t.blocks.forEachIndexed { index, block ->
                if (block.hidden) return@forEachIndexed // an old water-only block: kept, not shown
                BlockCard(
                    block = block, t = t, is24 = is24,
                    canUp = index > 0, canDown = index < t.blocks.lastIndex,
                    onUp = { change { it.copy(blocks = it.blocks.move(index, index - 1)) } },
                    onDown = { change { it.copy(blocks = it.blocks.move(index, index + 1)) } },
                    onEdit = { editing = block },
                    onChange = { nb -> change { it.copy(blocks = it.blocks.map { b -> if (b.id == nb.id) nb else b }) } },
                )
            }
            SecondaryButton("Add block", onClick = {
                editing = TimetableBlock(id = "new-" + UUID.randomUUID(), saved = emptyList(), minuteOfDay = null)
            }, height = 48.dp, modifier = Modifier.fillMaxWidth())

            if (t.blocks.isNotEmpty()) {
                Heading("Next 14 days")
                Preview(t, today)
                SkipDay(t, today, change = ::change)
            }
        }
    }

    editing?.let { block ->
        BlockEditor(
            block = block,
            is24 = is24,
            onDismiss = { editing = null },
            onSave = { nb ->
                change { cur ->
                    if (cur.blocks.any { it.id == nb.id }) cur.copy(blocks = cur.blocks.map { if (it.id == nb.id) nb else it })
                    else cur.copy(blocks = cur.blocks + nb.copy(id = UUID.randomUUID().toString()))
                }
                editing = null
            },
            onDelete = if (t.blocks.any { it.id == block.id }) ({ change { cur -> cur.copy(blocks = cur.blocks.filter { it.id != block.id }) }; editing = null }) else null,
        )
    }
}

private fun <T> List<T>.move(from: Int, to: Int): List<T> =
    if (to !in indices) this else toMutableList().also { it.add(to, it.removeAt(from)) }

private fun dayLabel(d: LocalDate, today: LocalDate): String {
    val s = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
    return when (d) {
        today -> "Today, $s"
        today.plusDays(1) -> "Tomorrow, $s"
        today.minusDays(1) -> "Yesterday, $s"
        else -> s
    }
}

internal fun timeText(minute: Int, is24: Boolean): String {
    val t = LocalTime.of(minute / 60, minute % 60)
    return t.format(DateTimeFormatter.ofPattern(if (is24) "H:mm" else "h:mm a", Locale.getDefault()))
}

@Composable
private fun BlockCard(
    block: TimetableBlock, t: Timetable, is24: Boolean,
    canUp: Boolean, canDown: Boolean,
    onUp: () -> Unit, onDown: () -> Unit, onEdit: () -> Unit, onChange: (TimetableBlock) -> Unit,
) {
    GlassCard(spacing = 8.dp, padding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = onEdit)) {
                Text(block.title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White)
                val time = block.minuteOfDay?.let { "${timeText(it, is24)} · ${block.minutes} min" } ?: "Any time"
                Text(time, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
            }
            SmallButton("↑", "Move up", canUp, onUp)
            SmallButton("↓", "Move down", canDown, onDown)
            SmallButton("Edit", "Edit ${block.title}", true, onEdit)
        }
        // Item 20: every activity's reps, seconds or distance, right on the card.
        block.items.forEachIndexed { idx, item ->
            val (step, first) = targetStep(item)
            fun set(v: Int?) = onChange(block.withItems(block.items.mapIndexed { i, it -> if (i == idx) it.copy(target = v) else it }))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.label, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                SmallButton("−", "Less ${item.label}", item.target != null) { item.target?.let { set(if (it - step < step) null else it - step) } }
                Text(
                    item.targetText() ?: "no target",
                    style = MaterialTheme.typography.titleSmall, color = if (item.target != null) TsuyokuColors.Lime else TsuyokuColors.Muted,
                    textAlign = TextAlign.Center, modifier = Modifier.width(92.dp),
                )
                SmallButton("+", "More ${item.label}", true) { set(((item.target ?: (first - step)) + step).coerceAtMost(targetMax(item))) }
            }
        }
        when {
            t.mode == TimetableMode.WEEKLY -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..7).forEach { d ->
                    val on = d in block.weekdays
                    val name = java.time.DayOfWeek.of(d).getDisplayName(TextStyle.FULL, Locale.getDefault())
                    DayChip(java.time.DayOfWeek.of(d).getDisplayName(TextStyle.NARROW, Locale.getDefault()), on, "$name ${if (on) "on" else "off"}", Modifier.weight(1f)) {
                        onChange(block.copy(weekdays = if (on) block.weekdays - d else block.weekdays + d))
                    }
                }
            }
            t.repeat == DailyRepeat.ALTERNATE -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BlockSet.entries.forEach { s ->
                    DayChip(s.name, block.set == s, "Set ${s.name}", Modifier.width(56.dp)) { onChange(block.copy(set = s)) }
                }
            }
        }
    }
}

@Composable
private fun SmallButton(text: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    SecondaryButton(text, onClick = onClick, enabled = enabled, height = 44.dp, modifier = Modifier.padding(start = 4.dp).heightIn(min = 44.dp).semantics { contentDescription = description })
}

@Composable
private fun DayChip(text: String, on: Boolean, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(44.dp)
            .background(if (on) TsuyokuColors.Lime else TsuyokuColors.GlassFaint, Corners.Chip)
            .border(1.dp, TsuyokuColors.GlassBorder, Corners.Chip)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = description; selected = on },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleSmall, color = if (on) TsuyokuColors.Ink else TsuyokuColors.White) }
}

/** Two rows of seven: weekday, date, and A/B, the number of blocks, or Rest. */
@Composable
private fun Preview(t: Timetable, today: LocalDate) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (0 until 14).chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { i ->
                    val d = today.plusDays(i.toLong())
                    val kind = t.dayKind(d)
                    val blocks = t.blocksOn(d)
                    val tag = when {
                        kind == DayKind.REST -> "Rest"
                        kind == DayKind.SKIPPED -> "Skip"
                        t.mode == TimetableMode.DAILY && t.repeat == DailyRepeat.ALTERNATE -> t.setOn(d).name
                        else -> "${blocks.size}"
                    }
                    val training = kind == DayKind.TRAINING
                    Column(
                        Modifier.weight(1f)
                            .background(if (training) TsuyokuColors.White.copy(alpha = 0.16f) else TsuyokuColors.GlassFaint, Corners.Chip)
                            .then(if (i == 0) Modifier.border(1.5.dp, TsuyokuColors.Lime, Corners.Chip) else Modifier)
                            .padding(vertical = 6.dp)
                            .semantics(mergeDescendants = true) {
                                contentDescription = "${dayLabel(d, today)}: " + if (training) blocks.joinToString(", ") { it.title } else if (kind == DayKind.SKIPPED) "skipped" else "rest day"
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                        Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                        Text(tag, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = if (training) TsuyokuColors.Lime else TsuyokuColors.Muted, textAlign = TextAlign.Center, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Picking order for "Add activity": walks and runs, steps, then every exercise. */
private val Choices: List<BlockItem> = listOf(
    BlockItem(ItemKind.WALK), BlockItem(ItemKind.BRISK_WALK), BlockItem(ItemKind.RUN),
    BlockItem(ItemKind.STEPS),
) + ExerciseType.entries.filter { it != ExerciseType.RUNNING && it != ExerciseType.BRISK_WALK }.map { BlockItem(ItemKind.EXERCISE, it) }

/** Step and first value for an item's target picker. */
private fun targetStep(i: BlockItem): Pair<Int, Int> = when (i.kind) {
    ItemKind.EXERCISE -> (i.exercise?.measure?.goalStep ?: 5) to (i.exercise?.defaultGoal ?: 20)
    ItemKind.RUN -> 500 to 3000
    ItemKind.WALK, ItemKind.BRISK_WALK -> 500 to 2000
    ItemKind.WATER -> 0 to 0 // old saved items only; never offered
    ItemKind.STEPS -> 1000 to 10_000
}

private fun targetMax(i: BlockItem): Int = when (i.kind) {
    ItemKind.EXERCISE -> i.exercise?.measure?.max ?: 1000
    ItemKind.RUN, ItemKind.WALK, ItemKind.BRISK_WALK -> 100_000
    ItemKind.WATER -> 0
    ItemKind.STEPS -> 50_000
}

@Composable
private fun BlockEditor(block: TimetableBlock, is24: Boolean, onDismiss: () -> Unit, onSave: (TimetableBlock) -> Unit, onDelete: (() -> Unit)?) {
    var draft by remember(block.id) { mutableStateOf(block) }
    var picking by remember { mutableStateOf(block.items.isEmpty()) }
    TsuDialog(
        title = if (onDelete == null) "New block" else "Edit block",
        onDismiss = onDismiss,
        confirmText = "Save",
        dismissText = "Cancel",
        onConfirm = { if (draft.items.isNotEmpty()) onSave(draft) else picking = true },
    ) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            draft.items.forEachIndexed { idx, item ->
                Column(Modifier.fillMaxWidth().glass(Corners.Card).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.label, style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                        SmallButton("Remove", "Remove ${item.label}", true) { draft = draft.withItems(draft.items.filterIndexed { i, _ -> i != idx }) }
                    }
                    val (step, first) = targetStep(item)
                    fun set(v: Int?) { draft = draft.withItems(draft.items.mapIndexed { i, it -> if (i == idx) it.copy(target = v) else it }) }
                    Stepper(
                        value = item.targetText()?.substringBefore(' ') ?: "–",
                        unit = item.targetText()?.substringAfter(' ', "") ?: "no target",
                        onMinus = { item.target?.let { set(if (it - step < step) null else it - step) } },
                        onPlus = { set(((item.target ?: (first - step)) + step).coerceAtMost(targetMax(item))) },
                    )
                }
            }
            if (picking) {
                Text("Add an activity", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                Choices.filter { c -> draft.items.none { it.kind == c.kind && it.exercise == c.exercise } }.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { c ->
                            SecondaryButton(c.label, onClick = { draft = draft.withItems(draft.items + c.copy(target = c.target ?: targetStep(c).second.takeIf { c.kind != ItemKind.WALK })); picking = false }, height = 44.dp, modifier = Modifier.weight(1f))
                        }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            } else {
                SecondaryButton("Add activity", onClick = { picking = true }, height = 44.dp, modifier = Modifier.fillMaxWidth())
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Time", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                ToggleButton("Any time", draft.minuteOfDay == null, Modifier.width(110.dp)) { draft = draft.copy(minuteOfDay = null) }
                Box(Modifier.width(8.dp))
                ToggleButton("Set", draft.minuteOfDay != null, Modifier.width(80.dp)) { if (draft.minuteOfDay == null) draft = draft.copy(minuteOfDay = 18 * 60) }
            }
            draft.minuteOfDay?.let { m ->
                Stepper(
                    value = timeText(m, true).let { if (is24) it else timeText(m, false).substringBefore(' ') },
                    unit = if (is24) null else if (m < 12 * 60) "AM" else "PM",
                    onMinus = { draft = draft.copy(minuteOfDay = Math.floorMod(m - 15, 24 * 60)) },
                    onPlus = { draft = draft.copy(minuteOfDay = Math.floorMod(m + 15, 24 * 60)) },
                )
                Text("Lasts", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                Stepper(
                    value = "${draft.minutes}", unit = "min",
                    onMinus = { draft = draft.copy(minutes = (draft.minutes - 5).coerceAtLeast(5)) },
                    onPlus = { draft = draft.copy(minutes = (draft.minutes + 5).coerceAtMost(240)) },
                )
                Text("A workout reminder comes at this time, if it's on in Settings and the block isn't done.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }
            if (onDelete != null) {
                SecondaryButton("Delete block", onClick = onDelete, height = 44.dp, modifier = Modifier.fillMaxWidth(), content = androidx.compose.ui.graphics.Color(0xFFFFB4A8))
            }
        }
    }
}

/** A short summary for Settings and setup: "Daily, every day · 4 blocks". */
fun Timetable.summary(): String = when {
    blocks.isEmpty() -> "Not set up yet"
    mode == TimetableMode.WEEKLY -> "Weekly · ${blocks.size} block${if (blocks.size == 1) "" else "s"} · rest on ${
        (1..7).filter { d -> blocks.none { d in it.weekdays } }.let { r ->
            if (r.isEmpty()) "no days" else r.joinToString(", ") { java.time.DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
        }
    }"
    else -> "Daily, ${repeat.label.lowercase()} · ${blocks.size} block${if (blocks.size == 1) "" else "s"}"
}

/**
 * Item 20: skip a block or the whole day on a chosen date (today up to 8 weeks ahead), with
 * Undo. Only that date is skipped; the repeat pattern doesn't move.
 */
@Composable
private fun SkipDay(t: Timetable, today: LocalDate, change: ((Timetable) -> Timetable) -> Unit) {
    var offset by rememberSaveable { mutableStateOf(0) }
    val d = today.plusDays(offset.toLong())
    Heading("Skip a day")
    GlassCard(spacing = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dayLabel(d, today), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White, modifier = Modifier.weight(1f))
            SmallButton("−", "Earlier day", offset > 0) { offset-- }
            SmallButton("+", "Later day", offset < 56) { offset++ }
        }
        val scheduled = t.scheduledOn(d)
        if (scheduled.isEmpty()) {
            Text("Rest day, nothing to skip.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        } else {
            val whole = t.blocksOn(d).isEmpty()
            SecondaryButton(
                if (whole) "Unskip the whole day" else "Skip the whole day",
                onClick = {
                    if (whole) change { it.unskip(d) } else {
                        val before = t.skips[d.toEpochDay()]
                        change { it.skip(d) }
                        com.tsuyoku.ui.components.Notices.undo("Skipped ${dayLabel(d, today)}") {
                            change { cur -> cur.copy(skips = if (before == null) cur.skips - d.toEpochDay() else cur.skips + (d.toEpochDay() to before)) }
                        }
                    }
                },
                height = 44.dp, modifier = Modifier.fillMaxWidth(),
            )
            scheduled.forEach { b ->
                val skipped = t.isSkipped(d, b.id)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(b.title, style = MaterialTheme.typography.bodyMedium, color = if (skipped) TsuyokuColors.Muted else TsuyokuColors.White, modifier = Modifier.weight(1f))
                    SmallButton(if (skipped) "Unskip" else "Skip", "${if (skipped) "Unskip" else "Skip"} ${b.title}", !(skipped && t.skips[d.toEpochDay()]?.contains(Timetable.WHOLE_DAY) == true)) {
                        if (skipped) change { it.unskip(d, b.id) } else {
                            change { it.skip(d, b.id) }
                            com.tsuyoku.ui.components.Notices.undo("Skipped ${b.title}") { change { it.unskip(d, b.id) } }
                        }
                    }
                }
            }
        }
    }
}

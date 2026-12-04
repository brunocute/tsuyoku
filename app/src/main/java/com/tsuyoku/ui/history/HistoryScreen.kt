package com.tsuyoku.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.exercise.RecordingFiles
import com.tsuyoku.ui.Features
import com.tsuyoku.ui.Routes
import com.tsuyoku.ui.components.BarChart
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.ChartBar
import com.tsuyoku.ui.components.ChartRange
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.glass
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.LogoMark
import com.tsuyoku.ui.components.RangeToggle
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.Stat
import com.tsuyoku.ui.components.formatDuration
import com.tsuyoku.ui.home.RepChart
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * History: the same tall D / W / M bars as Reps, for every exercise together. Tap a bar to see
 * the sets saved in it; each set can be replayed (if it has a video) or deleted.
 */
@Composable
fun HistoryScreen(onBack: () -> Unit, onReplay: (WorkoutSession) -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val today = LocalDate.now()
    val all = log.sessions.filter { it.type in Features.visibleExercises }

    var range by rememberSaveable { mutableStateOf(ChartRange.WEEK) }
    var picked by rememberSaveable(range) { mutableStateOf(RepChart.defaultSelection(range)) }
    val periods = RepChart.periods(all, null, range, today)
    val selected = picked?.takeIf { it in periods.indices }
    val window = selected?.let { periods[it] }
    val rangeStart = periods.first().startMs
    val rangeEnd = periods.last().endMs
    val shown = all
        .filter { s -> if (window != null) s.startedAtMs in window.startMs until window.endMs else s.startedAtMs in rangeStart until rangeEnd }
        .sortedByDescending { it.startedAtMs }
    val periodName = window?.description ?: when (range) {
        ChartRange.DAY -> "Today"
        ChartRange.WEEK -> "Last 7 days"
        ChartRange.MONTH -> "Last 4 weeks"
    }
    val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val dayFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    val openShare = com.tsuyoku.share.LocalOpenShare.current
    ScreenScaffold(title = "History", onBack = onBack) { scaffoldPadding ->
        Column(Modifier.padding(scaffoldPadding).widthIn(max = 600.dp).fillMaxSize()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    BarChart(
                        bars = periods.map { ChartBar(it.label, it.reps, "${it.description}: ${it.reps} reps") },
                        selected = selected,
                        onSelect = { picked = if (picked == it && range == ChartRange.DAY) null else it },
                        modifier = Modifier.fillMaxWidth().height(220.dp).padding(top = 6.dp),
                    )
                }
                item {
                    GlassCard {
                        RangeToggle(range, onSelect = { range = it }, modifier = Modifier.padding(bottom = 8.dp))
                        RollingNumber((window?.reps ?: periods.sumOf { it.reps }).toString(), MaterialTheme.typography.displayLarge, color = TsuyokuColors.White)
                        Text("Reps · $periodName", style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White)
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            val sets = shown.count { it.reps > 0 }
                            Stat(sets.toString(), if (sets == 1) "Set" else "Sets")
                            Stat((shown.maxOfOrNull { it.reps } ?: 0).toString(), "Best set")
                            Stat(all.sumOf { it.reps }.toString(), "All time")
                        }
                        // Item 10: the week (Monday to Sunday) the picked bar is in, or this week.
                        val weekDay = window?.let { Instant.ofEpochMilli(it.startMs).atZone(ZoneId.systemDefault()).toLocalDate() } ?: today
                        com.tsuyoku.ui.components.SecondaryButton("Share this week", onClick = { openShare(com.tsuyoku.share.ShareRoutes.week(weekDay)) },
                            height = 44.dp, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            if (all.isEmpty()) "No sets yet. Count a set and it's saved here when you tap New set or leave the counter."
                            else "No sets in this period. Tap another bar.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TsuyokuColors.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                items(shown, key = { it.id }) { session ->
                    val start = Instant.ofEpochMilli(session.startedAtMs).atZone(ZoneId.systemDefault())
                    val dayText = if (start.toLocalDate() == today) "Today" else start.toLocalDate().format(dayFormat)
                    Row(
                        Modifier.fillMaxWidth().animateItem().glass(Corners.Card)
                            .padding(start = 18.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(session.reps.toString(), style = MaterialTheme.typography.headlineLarge, color = TsuyokuColors.White, modifier = Modifier.width(64.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (session.reps == 1) session.type.singular else session.type.label.lowercase(),
                                style = MaterialTheme.typography.titleMedium,
                                color = TsuyokuColors.White,
                            )
                            Text(
                                "$dayText ${start.toLocalTime().format(timeFormat)}, took ${formatDuration(session.endedAtMs - session.startedAtMs)}" +
                                    (session.strictness?.let { ", ${it.label.lowercase()} counting" } ?: "") +
                                    (if (session.personalRange) ", your range" else ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = TsuyokuColors.Muted,
                            )
                        }
                        if (session.reps > 0) IconButton(onClick = { openShare(com.tsuyoku.share.ShareRoutes.workout(session.type, start.toLocalDate())) }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share ${session.type.label.lowercase()} on this day", tint = TsuyokuColors.White)
                        }
                        if (session.recording != null) {
                            IconButton(onClick = { onReplay(session) }) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Replay set", tint = TsuyokuColors.White)
                            }
                        }
                        IconButton(onClick = {
                            Haptics.reject(view)
                            scope.launch { container.workouts.delete(session.id) }
                            com.tsuyoku.ui.components.Notices.undo("Deleted ${session.type.label.lowercase()} set") {
                                container.appScope.launch { container.workouts.restore(session) }
                            }
                            // Its recording goes too, once Undo can't bring the set back.
                            session.recording?.let { rec ->
                                com.tsuyoku.ui.components.deleteFileAfterUndo(container.appScope, RecordingFiles.file(context, rec)) {
                                    container.workouts.log.value.sessions.none { it.id == session.id }
                                }
                            }
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete set", tint = TsuyokuColors.Muted)
                        }
                    }
                }
            }
        }
    }
}

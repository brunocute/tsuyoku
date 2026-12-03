package com.tsuyoku.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.exercise.RecordingFiles
import com.tsuyoku.ui.Features
import com.tsuyoku.ui.components.GroupHeading
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.ScreenPadding
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.Stat
import com.tsuyoku.ui.components.formatDuration
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun HistoryScreen(onBack: () -> Unit, onReplay: (WorkoutSession) -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val sessions = log.sessions.filter { it.type in Features.visibleExercises }
    val days = WorkoutStats.byDay(sessions)
    val today = LocalDate.now()
    val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val dayFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    ScreenScaffold(title = "History", onBack = onBack) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding), contentPadding = ScreenPadding) {
            item {
                val todayReps = WorkoutStats.repsOn(sessions, ExerciseType.PUSH_UP, today)
                val best = WorkoutStats.bestSet(sessions, ExerciseType.PUSH_UP)
                val total = WorkoutStats.totalReps(sessions, ExerciseType.PUSH_UP)
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Stat(todayReps.toString(), "today", Modifier.weight(1f), quiet = todayReps == 0)
                    Stat(best.toString(), "best set", Modifier.weight(1f), quiet = best == 0)
                    Stat(total.toString(), "all time", Modifier.weight(1f), quiet = total == 0)
                }
            }
            if (days.isEmpty()) {
                item {
                    Text(
                        "Count a set and it's saved here when you tap New set or leave the counter.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
            for ((day, sessions) in days) {
                item(key = day.toString()) {
                    GroupHeading(
                        if (day == today) "Today" else day.format(dayFormat),
                        Modifier.animateItem(),
                    )
                }
                items(sessions, key = { it.id }) { session ->
                    val time = Instant.ofEpochMilli(session.startedAtMs).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormat)
                    Row(Modifier.fillMaxWidth().animateItem(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            session.reps.toString(),
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.width(56.dp),
                        )
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(if (session.reps == 1) session.type.singular else session.type.label.lowercase(), style = MaterialTheme.typography.titleMedium)
                            Text(
                                "$time, took ${formatDuration(session.endedAtMs - session.startedAtMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (session.recording != null) {
                            IconButton(onClick = { onReplay(session) }) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Replay set", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = {
                            Haptics.reject(view)
                            // Deleting a set also deletes its recording from the phone.
                            session.recording?.let { RecordingFiles.file(context, it).delete() }
                            scope.launch { container.workouts.delete(session.id) }
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete set", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

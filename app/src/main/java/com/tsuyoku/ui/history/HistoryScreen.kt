package com.tsuyoku.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.exercise.RecordingFiles
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.formatDuration
import com.tsuyoku.ui.home.SummaryStat
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun HistoryScreen(onBack: () -> Unit, onReplay: (WorkoutSession) -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val days = WorkoutStats.byDay(log.sessions)
    val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val dayFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    ScreenScaffold(title = "Workout history", onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        for (type in ExerciseType.entries) {
                            SummaryStat("${type.label} best", WorkoutStats.bestSet(log.sessions, type).toString())
                        }
                    }
                }
            }
            if (days.isEmpty()) {
                item {
                    Text(
                        "No sets yet. Counted sets are saved here automatically.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            for ((day, sessions) in days) {
                item(key = day.toString()) {
                    Text(
                        if (day == LocalDate.now()) "Today" else day.format(dayFormat),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                items(sessions, key = { it.id }) { session ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                                Text(
                                    "${session.reps} ${session.type.label.lowercase()}" + if (session.recording != null) "  ● video" else "",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                val time = java.time.Instant.ofEpochMilli(session.startedAtMs)
                                    .atZone(java.time.ZoneId.systemDefault()).toLocalTime().format(timeFormat)
                                Text(
                                    "$time · ${formatDuration(session.endedAtMs - session.startedAtMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (session.recording != null) {
                                IconButton(onClick = { onReplay(session) }) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Replay set")
                                }
                            }
                            IconButton(onClick = {
                                // Deleting a set also deletes its recording from the phone.
                                session.recording?.let { RecordingFiles.file(context, it).delete() }
                                scope.launch { container.workouts.delete(session.id) }
                            }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete set")
                            }
                        }
                    }
                }
            }
        }
    }
}

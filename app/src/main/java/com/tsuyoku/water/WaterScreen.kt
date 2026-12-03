package com.tsuyoku.water

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.WaterStats
import com.tsuyoku.ui.components.ProgressRing
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

val QuickAddMl = listOf(150, 250, 330, 500)

@Composable
fun WaterScreen(onBack: () -> Unit) {
    val repo = LocalContext.current.appContainer.water
    val log by repo.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val total = WaterStats.totalOn(log, today)
    val entries = WaterStats.entriesOn(log, today)
    val history = WaterStats.dailyTotals(log, today, 14)
    val streak = WaterStats.goalStreak(log, today)
    val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

    ScreenScaffold(title = "Water", onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                ProgressRing(progress = WaterStats.progress(total, log.goalMl), color = TsuyokuColors.Water, diameter = 220.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$total ml", style = MaterialTheme.typography.headlineLarge)
                        Text("of ${log.goalMl} ml", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (streak > 0) Text("$streak-day streak", color = TsuyokuColors.Water, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (ml in QuickAddMl) {
                        FilledTonalButton(onClick = { scope.launch { repo.add(ml) } }) { Text("+$ml") }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Daily goal", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { scope.launch { repo.setGoal(log.goalMl - 250) } }) { Text("−250") }
                    Text("${log.goalMl} ml", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = { scope.launch { repo.setGoal(log.goalMl + 250) } }) { Text("+250") }
                }
            }
            item { HistoryBars(history, log.goalMl) }
            item {
                Text(
                    if (entries.isEmpty()) "Nothing logged today yet." else "Today",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            items(entries, key = { it.id }) { entry ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${entry.ml} ml", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            Instant.ofEpochMilli(entry.atMs).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormat),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(onClick = { scope.launch { repo.delete(entry.id) } }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete entry")
                        }
                    }
                }
            }
            item {
                Text(
                    "Tip: add the Tsuyoku Water widget to your home screen for one-tap logging.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Last 14 days as bars; the line marks the goal. */
@Composable
private fun HistoryBars(history: List<Pair<LocalDate, Int>>, goalMl: Int) {
    val maxValue = maxOf(goalMl, history.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Last 14 days", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                for ((day, ml) in history) {
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Box(
                            Modifier.width(10.dp)
                                .fillMaxHeight((ml.toFloat() / maxValue).coerceIn(0.02f, 1f) * 0.85f)
                                .background(
                                    if (ml >= goalMl) TsuyokuColors.Water else TsuyokuColors.Water.copy(alpha = 0.4f),
                                    RoundedCornerShape(5.dp),
                                ),
                        )
                        Text(
                            day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                "Solid bars met the ${goalMl} ml goal.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

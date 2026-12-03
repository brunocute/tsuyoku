package com.tsuyoku.water

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import com.tsuyoku.ui.components.GroupHeading
import com.tsuyoku.ui.components.ProgressRing
import com.tsuyoku.ui.components.ScreenPadding
import com.tsuyoku.ui.components.ScreenScaffold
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
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding), contentPadding = ScreenPadding) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    ProgressRing(progress = WaterStats.progress(total, log.goalMl), color = MaterialTheme.colorScheme.primary, diameter = 232.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$total", style = MaterialTheme.typography.displayLarge)
                            Text("of ${log.goalMl} ml", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (streak > 0) {
                                Text(
                                    "Goal met $streak ${if (streak == 1) "day" else "days"} running",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (ml in QuickAddMl) {
                        FilledTonalButton(onClick = { scope.launch { repo.add(ml) } }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("+$ml") }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Daily goal", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { scope.launch { repo.setGoal(log.goalMl - 250) } }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("−250") }
                    Text(
                        "${log.goalMl}",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(72.dp),
                    )
                    OutlinedButton(onClick = { scope.launch { repo.setGoal(log.goalMl + 250) } }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("+250") }
                }
            }
            item { HistoryBars(history, log.goalMl) }
            item { GroupHeading("Today") }
            if (entries.isEmpty()) {
                item {
                    Text(
                        "Tap an amount above to log a drink.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(entries, key = { it.id }) { entry ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${entry.ml} ml", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(
                        Instant.ofEpochMilli(entry.atMs).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormat),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { scope.launch { repo.delete(entry.id) } }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete entry", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Text(
                    "Add the Tsuyoku Water widget to your home screen to log a glass in one tap.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        }
    }
}

/** Last 14 days as bars; solid bars met the goal. */
@Composable
private fun HistoryBars(history: List<Pair<LocalDate, Int>>, goalMl: Int) {
    val maxValue = maxOf(goalMl, history.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    val accent = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth()) {
        GroupHeading("Last 14 days")
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().height(112.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            for ((day, ml) in history) {
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Box(
                        Modifier.width(8.dp)
                            .fillMaxHeight((ml.toFloat() / maxValue).coerceIn(0.03f, 1f) * 0.82f)
                            .background(if (ml >= goalMl) accent else accent.copy(alpha = 0.28f), RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (day == LocalDate.now()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            "Solid bars met the $goalMl ml goal.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

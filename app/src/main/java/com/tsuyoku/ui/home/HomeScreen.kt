package com.tsuyoku.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WaterStats
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.ui.components.ProgressRing
import com.tsuyoku.ui.theme.TsuyokuColors
import java.time.LocalDate

data class HomeFeature(
    val title: String,
    val subtitle: String,
    val accent: Color,
    val route: String,
)

@Composable
fun HomeScreen(features: List<HomeFeature>, onOpen: (String) -> Unit, summary: @Composable () -> Unit = { TodaySummary() }) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Tsuyoku", style = MaterialTheme.typography.displayMedium)
                    Text(
                        " 強く",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Text("Become stronger.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                summary()
            }
        }
        items(features, key = { it.route }) { feature ->
            FeatureCard(feature, onClick = { onOpen(feature.route) })
        }
    }
}

@Composable
private fun FeatureCard(feature: HomeFeature, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.size(10.dp).background(feature.accent, CircleShape))
            Spacer(Modifier.height(12.dp))
            Text(feature.title, style = MaterialTheme.typography.titleMedium)
            Text(feature.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TodaySummary() {
    val container = LocalContext.current.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val water by container.water.log.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val activeDays = log.sessions.map { WorkoutStats.localDate(it.startedAtMs) }.toSet()
    val waterToday = WaterStats.totalOn(water, today)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                progress = WaterStats.progress(waterToday, water.goalMl),
                color = TsuyokuColors.Water,
                diameter = 72.dp,
                stroke = 8.dp,
            ) {
                Text("${(WaterStats.progress(waterToday, water.goalMl) * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.width(16.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
                SummaryStat("Push-ups", WorkoutStats.repsOn(log.sessions, ExerciseType.PUSH_UP, today).toString())
                SummaryStat("Pull-ups", WorkoutStats.repsOn(log.sessions, ExerciseType.PULL_UP, today).toString())
                SummaryStat("Streak", "${WorkoutStats.streakDays(activeDays, today)} d")
            }
        }
    }
}

@Composable
fun SummaryStat(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

package com.tsuyoku.muscleup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.ui.components.ProgressRing
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

@Composable
fun MuscleUpScreen(onBack: () -> Unit, onOpenCounter: () -> Unit) {
    val container = LocalContext.current.appContainer
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val done = MuscleUpSteps.count { it.id in progress.completedSteps }
    val nextStep = MuscleUpSteps.firstOrNull { it.id !in progress.completedSteps }

    ScreenScaffold(title = "Muscle-ups", onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(done.toFloat() / MuscleUpSteps.size, TsuyokuColors.Gold, diameter = 110.dp, stroke = 10.dp) {
                        Text("$done/${MuscleUpSteps.size}", style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("Progression", style = MaterialTheme.typography.titleLarge)
                        Text(
                            nextStep?.let { "Next: ${it.title}" } ?: "All steps done. Strong!",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Best counted set: ${WorkoutStats.bestSet(log.sessions, ExerciseType.MUSCLE_UP)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            item {
                Button(onClick = onOpenCounter, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(52.dp)) {
                    Text("Open automatic counter (beta)")
                }
            }
            itemsIndexed(MuscleUpSteps, key = { _, s -> s.id }) { index, step ->
                val checked = step.id in progress.completedSteps
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth().clickable {
                        scope.launch { container.progress.setStep(step.id, !checked) }
                    },
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = { scope.launch { container.progress.setStep(step.id, it) } })
                        Column(Modifier.padding(start = 4.dp)) {
                            Text("${index + 1}. ${step.title}", style = MaterialTheme.typography.titleMedium)
                            Text(step.tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

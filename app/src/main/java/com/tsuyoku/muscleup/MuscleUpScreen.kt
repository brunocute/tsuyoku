package com.tsuyoku.muscleup

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.tsuyoku.ui.components.GroupHeading
import com.tsuyoku.ui.components.ProgressLine
import com.tsuyoku.ui.components.ScreenPadding
import com.tsuyoku.ui.components.ScreenScaffold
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
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding), contentPadding = ScreenPadding) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$done/${MuscleUpSteps.size}", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "steps done",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp, bottom = 10.dp),
                        )
                    }
                    Text(
                        nextStep?.let { "Next: ${it.title}" } ?: "Every step done. Go for the full muscle-up.",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val best = WorkoutStats.bestSet(log.sessions, ExerciseType.MUSCLE_UP)
                    if (best > 0) {
                        Text("Best counted set $best", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(12.dp))
                    ProgressLine(done.toFloat() / MuscleUpSteps.size)
                }
            }
            item {
                OutlinedButton(onClick = onOpenCounter, modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp).height(52.dp)) {
                    Text("Count muscle-ups with camera (beta)")
                }
            }
            item { GroupHeading("Progression") }
            itemsIndexed(MuscleUpSteps, key = { _, s -> s.id }) { index, step ->
                val checked = step.id in progress.completedSteps
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { scope.launch { container.progress.setStep(step.id, !checked) } }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(36.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            step.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(step.tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Checkbox(checked = checked, onCheckedChange = { scope.launch { container.progress.setStep(step.id, it) } })
                }
            }
        }
    }
}

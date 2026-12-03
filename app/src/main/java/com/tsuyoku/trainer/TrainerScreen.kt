package com.tsuyoku.trainer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.muscleup.MuscleUpSteps
import com.tsuyoku.ui.components.ProgressRing
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun TrainerScreen(onBack: () -> Unit, onOpenExercise: (ExerciseType) -> Unit) {
    val container = LocalContext.current.appContainer
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val settings = progress.trainer
    val today = LocalDate.now()

    ScreenScaffold(title = "Trainer", onBack = onBack) { padding ->
        if (settings.startedOnEpochDay == null) {
            PlanSetup(
                initialPush = settings.pushUpMax,
                initialPull = settings.pullUpMax,
                initialDays = settings.daysPerWeek,
                modifier = Modifier.padding(padding),
            ) { push, pull, days ->
                scope.launch {
                    container.progress.updateTrainer {
                        it.copy(startedOnEpochDay = today.toEpochDay(), pushUpMax = push, pullUpMax = pull, daysPerWeek = days)
                    }
                }
            }
            return@ScreenScaffold
        }

        val nextStep = MuscleUpSteps.firstOrNull { it.id !in progress.completedSteps }?.title
        val week = TrainerPlan.weekPlan(settings, today, log.sessions, nextStep)
        val todayPlan = week.first { it.date == today }
        val trainingDays = week.filter { !it.isRest }
        val doneCount = trainingDays.count { it.isDone }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(
                        progress = if (trainingDays.isEmpty()) 0f else doneCount.toFloat() / trainingDays.size,
                        color = TsuyokuColors.Vermilion,
                        diameter = 96.dp,
                        stroke = 10.dp,
                    ) { Text("$doneCount/${trainingDays.size}", style = MaterialTheme.typography.titleMedium) }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("This week", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Week ${TrainerPlan.weekIndex(settings, today) + 1}" +
                                if (TrainerPlan.isDeloadWeek(TrainerPlan.weekIndex(settings, today))) " · deload" else "",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { WeekStrip(week, today) }
            item {
                DayCard(
                    plan = todayPlan,
                    onOpenExercise = onOpenExercise,
                    onToggleDone = {
                        scope.launch {
                            container.progress.updateTrainer {
                                val d = today.toEpochDay()
                                it.copy(completedDays = if (d in it.completedDays) it.completedDays - d else it.completedDays + d)
                            }
                        }
                    },
                )
            }
            item {
                Text(
                    "Your max updates automatically from your best counted set in the last 4 weeks. " +
                        "Push-up max now: ${TrainerPlan.effectiveMax(settings.pushUpMax, log.sessions, ExerciseType.PUSH_UP, today, java.time.ZoneId.systemDefault())}, " +
                        "pull-up max: ${TrainerPlan.effectiveMax(settings.pullUpMax, log.sessions, ExerciseType.PULL_UP, today, java.time.ZoneId.systemDefault())}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                TextButton(onClick = {
                    scope.launch { container.progress.updateTrainer { it.copy(startedOnEpochDay = null, completedDays = emptySet()) } }
                }) { Text("Change plan settings") }
            }
        }
    }
}

@Composable
private fun WeekStrip(week: List<DayPlan>, today: LocalDate) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (day in week) {
            val color = when {
                day.isRest -> MaterialTheme.colorScheme.surfaceVariant
                day.isDone -> TsuyokuColors.Run
                else -> TsuyokuColors.Vermilion
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier.size(36.dp)
                        .background(color.copy(alpha = if (day.isRest) 1f else 0.85f), CircleShape)
                        .then(if (day.date == today) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when {
                            day.isRest && day.items.isEmpty() -> "–"
                            day.isRest -> "R"
                            day.isDone -> "✓"
                            else -> day.date.dayOfMonth.toString()
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCard(plan: DayPlan, onOpenExercise: (ExerciseType) -> Unit, onToggleDone: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Today", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(plan.title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            for (item in plan.items) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val volume = when {
                            item.label.contains("run", ignoreCase = true) || item.label.contains("Mobility") -> "${item.reps} min"
                            item.reps == 1 && item.sets > 1 && item.exercise == ExerciseType.MUSCLE_UP -> "${item.sets} attempts"
                            else -> "${item.sets} × ${item.reps}"
                        }
                        Text("${item.label}  ·  $volume", style = MaterialTheme.typography.titleMedium)
                        if (item.note.isNotEmpty()) {
                            Text(item.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item.exercise?.let { type ->
                        OutlinedButton(onClick = { onOpenExercise(type) }) { Text("Count") }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onToggleDone, modifier = Modifier.fillMaxWidth()) {
                Text(if (plan.isDone) "Done ✓ (tap to undo)" else if (plan.isRest) "Mark rest day done" else "Mark workout done")
            }
        }
    }
}

@Composable
private fun PlanSetup(
    initialPush: Int,
    initialPull: Int,
    initialDays: Int,
    modifier: Modifier = Modifier,
    onStart: (push: Int, pull: Int, days: Int) -> Unit,
) {
    var push by remember { mutableIntStateOf(initialPush) }
    var pull by remember { mutableIntStateOf(initialPull) }
    var days by remember { mutableIntStateOf(initialDays) }
    Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Set up your plan", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Enter how many good reps you can do in one set right now. Not sure? Count a max set with the camera first.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Stepper("Push-up max", push, 1, 100) { push = it }
        Stepper("Pull-up max", pull, 0, 50) { pull = it }
        Text("Training days per week", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in 2..5) FilterChip(selected = days == n, onClick = { days = n }, label = { Text("$n") })
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { onStart(push, pull, days) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Start plan") }
        Text(
            "Rules: reps ramp 50→55→60% of your max over 3 weeks, then a 40% deload week. Rest days between training days.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Start,
        )
    }
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { onChange((value - 1).coerceAtLeast(min)) }) { Text("−") }
        Text("$value", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.width(56.dp), textAlign = TextAlign.Center)
        OutlinedButton(onClick = { onChange((value + 1).coerceAtMost(max)) }) { Text("+") }
    }
}

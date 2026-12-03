package com.tsuyoku.trainer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.muscleup.MuscleUpSteps
import com.tsuyoku.ui.components.Gutter
import com.tsuyoku.ui.components.Panel
import com.tsuyoku.ui.components.ProgressLine
import com.tsuyoku.ui.components.ScreenPadding
import com.tsuyoku.ui.components.ScreenScaffold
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

        val weekIndex = TrainerPlan.weekIndex(settings, today)
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = ScreenPadding,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$doneCount/${trainingDays.size}", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "workouts done this week",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp, bottom = 10.dp),
                        )
                    }
                    Text(
                        "Week ${weekIndex + 1}" + if (TrainerPlan.isDeloadWeek(weekIndex)) ", a lighter deload week" else "",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    ProgressLine(if (trainingDays.isEmpty()) 0f else doneCount.toFloat() / trainingDays.size)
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
                        "Push-up max now ${TrainerPlan.effectiveMax(settings.pushUpMax, log.sessions, ExerciseType.PUSH_UP, today, java.time.ZoneId.systemDefault())}, " +
                        "pull-up max ${TrainerPlan.effectiveMax(settings.pullUpMax, log.sessions, ExerciseType.PULL_UP, today, java.time.ZoneId.systemDefault())}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                TextButton(
                    onClick = {
                        scope.launch { container.progress.updateTrainer { it.copy(startedOnEpochDay = null, completedDays = emptySet()) } }
                    },
                    contentPadding = PaddingValues(0.dp),
                ) { Text("Change plan settings") }
            }
        }
    }
}

@Composable
private fun WeekStrip(week: List<DayPlan>, today: LocalDate) {
    val accent = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (day in week) {
            val isToday = day.date == today
            // Done days are filled indigo, planned days are outlined, rest days are blank.
            val fill = if (day.isDone && !day.isRest) accent else Color.Transparent
            val content = when {
                day.isDone && !day.isRest -> MaterialTheme.colorScheme.onPrimary
                day.isRest -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onSurface
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.size(38.dp)
                        .background(fill, CircleShape)
                        .then(
                            when {
                                isToday -> Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                !day.isRest && !day.isDone -> Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                else -> Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when {
                            day.isRest -> "–"
                            day.isDone -> "✓"
                            else -> day.date.dayOfMonth.toString()
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = content,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCard(plan: DayPlan, onOpenExercise: (ExerciseType) -> Unit, onToggleDone: () -> Unit) {
    Panel(padding = 20.dp) {
        Text("Today", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(plan.title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        for (item in plan.items) {
            val volume = when {
                item.label.contains("run", ignoreCase = true) || item.label.contains("Mobility") -> "${item.reps} min"
                item.reps == 1 && item.sets > 1 && item.exercise == ExerciseType.MUSCLE_UP -> "${item.sets} tries"
                else -> "${item.sets}×${item.reps}"
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(item.label, style = MaterialTheme.typography.titleMedium)
                    if (item.note.isNotEmpty()) {
                        Text(item.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    item.exercise?.let { type ->
                        TextButton(
                            onClick = { onOpenExercise(type) },
                            contentPadding = PaddingValues(0.dp),
                        ) { Text("Count with camera") }
                    }
                }
                Text(volume, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 12.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (plan.isDone) {
            OutlinedButton(onClick = onToggleDone, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Done. Tap to undo") }
        } else {
            Button(onClick = onToggleDone, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (plan.isRest) "Mark rest day done" else "Mark workout done")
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
    Column(modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Enter how many good reps you can do in one set right now. Not sure? Count a max set with the camera first.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Stepper("Push-up max", push, 1, 100) { push = it }
        Stepper("Pull-up max", pull, 0, 50) { pull = it }
        Text("Training days per week", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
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
        OutlinedIconButton(onClick = { onChange((value - 1).coerceAtLeast(min)) }) { Text("−", style = MaterialTheme.typography.titleLarge) }
        Text("$value", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.width(64.dp), textAlign = TextAlign.Center)
        OutlinedIconButton(onClick = { onChange((value + 1).coerceAtMost(max)) }) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

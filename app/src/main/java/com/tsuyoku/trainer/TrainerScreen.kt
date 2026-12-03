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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.theme.TsuyokuColors
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.tsuyoku.ui.components.Panel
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
                GlassCard {
                    Row(verticalAlignment = Alignment.Bottom) {
                        RollingNumber("$doneCount/${trainingDays.size}", MaterialTheme.typography.displayMedium, color = TsuyokuColors.White)
                        Text(
                            "workouts done this week",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TsuyokuColors.Muted,
                            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                        )
                    }
                    Text(
                        "Week ${weekIndex + 1}" + if (TrainerPlan.isDeloadWeek(weekIndex)) ", a lighter deload week" else "",
                        style = MaterialTheme.typography.titleSmall,
                        color = TsuyokuColors.White,
                    )
                    Spacer(Modifier.height(8.dp))
                    WeekStrip(week, today)
                }
            }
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
                    color = TsuyokuColors.White.copy(alpha = 0.85f),
                )
            }
            item {
                SecondaryButton(
                    "Change plan settings",
                    container = TsuyokuColors.Deep,
                    onClick = {
                        scope.launch { container.progress.updateTrainer { it.copy(startedOnEpochDay = null, completedDays = emptySet()) } }
                    },
                )
            }
        }
    }
}

@Composable
private fun WeekStrip(week: List<DayPlan>, today: LocalDate) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (day in week) {
            val isToday = day.date == today
            // Done training days are white, planned ones pale blue, rest days only a dash.
            val fill = when {
                day.isRest -> TsuyokuColors.Track
                day.isDone -> TsuyokuColors.White
                else -> TsuyokuColors.PillIdle
            }
            val content = if (!day.isRest && day.isDone) TsuyokuColors.Deep else TsuyokuColors.White
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) TsuyokuColors.White else TsuyokuColors.Muted,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.fillMaxWidth().height(40.dp)
                        .background(fill, Corners.Bar)
                        .then(if (isToday) Modifier.border(2.dp, TsuyokuColors.White, Corners.Bar) else Modifier),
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
    Panel(padding = 22.dp) {
        Text("Today", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.Muted)
        Text(plan.title, style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
        Spacer(Modifier.height(8.dp))
        for (item in plan.items) {
            val volume = when {
                item.label.contains("run", ignoreCase = true) || item.label.contains("Mobility") -> "${item.reps} min"
                item.reps == 1 && item.sets > 1 && item.exercise == ExerciseType.MUSCLE_UP -> "${item.sets} tries"
                else -> "${item.sets}×${item.reps}"
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(item.label, style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                    if (item.note.isNotEmpty()) {
                        Text(item.note, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                    }
                    item.exercise?.let { type ->
                        SecondaryButton("Count with camera", onClick = { onOpenExercise(type) }, height = 38.dp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                Text(volume, style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White, modifier = Modifier.padding(start = 12.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (plan.isDone) {
            SecondaryButton("Done. Tap to undo", onClick = onToggleDone, modifier = Modifier.fillMaxWidth(), height = 54.dp)
        } else {
            PrimaryButton(if (plan.isRest) "Mark rest day done" else "Mark workout done", onClick = onToggleDone)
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
    Column(modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            "Enter how many good reps you can do in one set right now. Not sure? Count a max set with the camera first.",
            style = MaterialTheme.typography.bodyLarge,
            color = TsuyokuColors.White,
        )
        GlassCard(spacing = 14.dp) {
            Stepper("Push-up max", push, 1, 100) { push = it }
            Stepper("Pull-up max", pull, 0, 50) { pull = it }
            Text("Training days per week", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, modifier = Modifier.padding(top = 4.dp))
            Row(
                Modifier.fillMaxWidth().background(TsuyokuColors.Track, Corners.Toggle).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (n in 2..5) {
                    val on = days == n
                    Box(
                        Modifier.weight(1f).height(44.dp)
                            .background(if (on) TsuyokuColors.White else Color.Transparent, Corners.ToggleItem)
                            .clickable(role = Role.Button) { days = n }
                            .semantics { selected = on; contentDescription = "$n days a week" },
                        contentAlignment = Alignment.Center,
                    ) { Text("$n", style = MaterialTheme.typography.labelLarge, color = if (on) TsuyokuColors.Ink else TsuyokuColors.White) }
                }
            }
            PrimaryButton("Start plan", onClick = { onStart(push, pull, days) }, modifier = Modifier.padding(top = 6.dp))
        }
        Text(
            "Rules: reps ramp 50→55→60% of your max over 3 weeks, then a 40% deload week. Rest days between training days.",
            style = MaterialTheme.typography.bodySmall,
            color = TsuyokuColors.White.copy(alpha = 0.85f),
            textAlign = TextAlign.Start,
        )
    }
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
        SecondaryButton("−", onClick = { onChange((value - 1).coerceAtLeast(min)) }, height = 44.dp)
        Box(Modifier.width(64.dp), contentAlignment = Alignment.Center) {
            RollingNumber("$value", MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
        }
        SecondaryButton("+", onClick = { onChange((value + 1).coerceAtMost(max)) }, height = 44.dp)
    }
}

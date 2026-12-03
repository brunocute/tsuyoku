package com.tsuyoku.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.muscleup.MuscleUpSteps
import com.tsuyoku.trainer.TrainerPlan
import com.tsuyoku.ui.Routes
import com.tsuyoku.ui.components.BarChart
import com.tsuyoku.ui.components.BottomNav
import com.tsuyoku.ui.components.ChartBar
import com.tsuyoku.ui.components.ChartRange
import com.tsuyoku.ui.components.InkCard
import com.tsuyoku.ui.components.LogoMark
import com.tsuyoku.ui.components.NavTab
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RangeToggle
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.Stat
import com.tsuyoku.ui.theme.TsuyokuColors
import java.time.LocalDate

/** The three tabs of the bottom navigation. */
val MainTabs = listOf(NavTab("Reps", Routes.HOME), NavTab("Water", Routes.WATER), NavTab("History", Routes.HISTORY))

/**
 * Reps: today's planned goal (when the trainer has one), tall bars of saved reps for the chosen
 * range, and the ink card with the rolling count, stats and Start set. All numbers come from the
 * workout log; nothing here is sample data.
 */
@Composable
fun HomeScreen(
    exercise: ExerciseType,
    onStartSet: (ExerciseType) -> Unit,
    onPickExercise: () -> Unit,
    onTab: (String) -> Unit,
) {
    val container = LocalContext.current.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val today = LocalDate.now()

    var range by rememberSaveable { mutableStateOf(ChartRange.WEEK) }
    var picked by rememberSaveable(range, exercise) { mutableStateOf(RepChart.defaultSelection(range)) }

    val periods = RepChart.periods(log.sessions, exercise, range, today)
    val selected = picked?.takeIf { it in periods.indices }
    val shownReps = selected?.let { periods[it].reps } ?: periods.sumOf { it.reps }
    val shownSets = selected?.let { periods[it].sets } ?: periods.sumOf { it.sets }
    val isDefault = selected == RepChart.defaultSelection(range)
    val periodName = if (selected == null || isDefault) RepChart.rangeName(range) else periods[selected].description

    val sets = log.sessions.filter { it.type == exercise }
    val activeDays = sets.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet()
    val todayReps = WorkoutStats.repsOn(log.sessions, exercise, today)

    val settings = progress.trainer
    val plan = settings.startedOnEpochDay?.let {
        val nextStep = MuscleUpSteps.firstOrNull { s -> s.id !in progress.completedSteps }?.title
        TrainerPlan.weekPlan(settings, today, log.sessions, nextStep).firstOrNull { p -> p.date == today }
    }
    val goal = RepChart.plannedReps(plan, exercise)

    Box(
        Modifier.fillMaxSize().background(TsuyokuColors.Blue).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Only the trainer knows a daily goal; without a plan for today there's nothing to show.
            if (goal != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        RollingNumber(goal.toString(), MaterialTheme.typography.headlineSmall, color = TsuyokuColors.White)
                        Text("Daily goal", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        RollingNumber("${todayReps * 100 / goal}%", MaterialTheme.typography.headlineSmall, color = TsuyokuColors.White)
                        Text("Completed", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
                    }
                }
            }

            BarChart(
                bars = periods.map { ChartBar(it.label, it.reps, "${it.description}: ${it.reps} ${exercise.label.lowercase()}") },
                selected = selected,
                onSelect = { picked = if (picked == it && range == ChartRange.DAY) null else it },
                modifier = Modifier.weight(1f).heightIn(min = 120.dp).fillMaxWidth(),
            )

            InkCard {
                RangeToggle(range, onSelect = { range = it }, modifier = Modifier.padding(bottom = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LogoMark()
                    Spacer(Modifier.weight(1f))
                    SecondaryButton(
                        text = "Exercises",
                        onClick = onPickExercise,
                        height = 36.dp,
                    )
                }
                RollingNumber(shownReps.toString(), MaterialTheme.typography.displayLarge, color = TsuyokuColors.White)
                Text("${exercise.label} · $periodName", style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Stat(shownSets.toString(), if (shownSets == 1) "Set" else "Sets")
                    Stat(WorkoutStats.bestSet(log.sessions, exercise).toString(), "Best set")
                    Stat(WorkoutStats.streakDays(activeDays, today).toString(), "Day streak")
                }
                if (exercise == ExerciseType.MUSCLE_UP) {
                    Text(
                        "Muscle-up counter is in beta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TsuyokuColors.Muted,
                        textAlign = TextAlign.Start,
                    )
                }
                PrimaryButton("Start set", onClick = { onStartSet(exercise) }, modifier = Modifier.padding(top = 12.dp))
            }

            BottomNav(MainTabs, current = Routes.HOME, onSelect = onTab)
        }
    }
}

package com.tsuyoku.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.muscleup.MuscleUpSteps
import com.tsuyoku.run.RunMath
import com.tsuyoku.trainer.TrainerPlan
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.InkCard
import com.tsuyoku.ui.components.ScreenPadding
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.theme.TsuyokuColors
import java.time.LocalDate

/**
 * Every exercise and tool, as squarish ink cards on blue. Picking an exercise makes it the one
 * the Reps screen shows and starts; Trainer, Run and the muscle-up steps open their own screens.
 */
@Composable
fun ExercisePickerScreen(
    current: ExerciseType,
    onPick: (ExerciseType) -> Unit,
    onOpenTrainer: () -> Unit,
    onOpenRun: () -> Unit,
    onOpenMuscleUpSteps: () -> Unit,
    onBack: () -> Unit,
) {
    val container = LocalContext.current.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val today = LocalDate.now()

    fun best(type: ExerciseType) = WorkoutStats.bestSet(log.sessions, type)
    val stepsDone = MuscleUpSteps.count { it.id in progress.completedSteps }
    val trainerLine = progress.trainer.startedOnEpochDay?.let {
        val nextStep = MuscleUpSteps.firstOrNull { s -> s.id !in progress.completedSteps }?.title
        val plan = TrainerPlan.weekPlan(progress.trainer, today, log.sessions, nextStep).first { p -> p.date == today }
        when {
            plan.isDone -> "Today's workout is done"
            plan.isRest -> "Rest day today"
            else -> plan.title.substringBefore(" ·") + " today"
        }
    } ?: "Set up a plan from your max reps"
    val lastRun = runs.runs.maxByOrNull { it.startedAtMs }

    ScreenScaffold(title = "Exercises", onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = ScreenPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                PickerCard(
                    title = "Push-ups",
                    detail = if (best(ExerciseType.PUSH_UP) > 0) "Best set ${best(ExerciseType.PUSH_UP)}" else "Camera counter, side view",
                    selected = current == ExerciseType.PUSH_UP,
                    onClick = { onPick(ExerciseType.PUSH_UP) },
                )
            }
            item {
                PickerCard(
                    title = "Pull-ups",
                    detail = if (best(ExerciseType.PULL_UP) > 0) "Best set ${best(ExerciseType.PULL_UP)}" else "Camera counter, front view",
                    selected = current == ExerciseType.PULL_UP,
                    onClick = { onPick(ExerciseType.PULL_UP) },
                )
            }
            item {
                PickerCard(
                    title = "Muscle-ups",
                    detail = "Counter in beta. $stepsDone of ${MuscleUpSteps.size} progression steps done",
                    selected = current == ExerciseType.MUSCLE_UP,
                    onClick = { onPick(ExerciseType.MUSCLE_UP) },
                ) {
                    SecondaryButton("Progression steps", onClick = onOpenMuscleUpSteps, height = 40.dp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            item { PickerCard(title = "Trainer", detail = trainerLine, selected = false, onClick = onOpenTrainer) }
            item {
                PickerCard(
                    title = "Run",
                    detail = lastRun?.let { "Last run ${RunMath.formatKm(it.distanceM)} km" } ?: "GPS time, distance and pace",
                    selected = false,
                    onClick = onOpenRun,
                )
            }
        }
    }
}

@Composable
private fun PickerCard(
    title: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    InkCard(
        Modifier
            .pressScale(interaction, 0.97f)
            .clip(Corners.Card)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
            if (selected) Text("On Reps", style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.BarIdle)
        }
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Muted)
        extra?.invoke()
    }
}

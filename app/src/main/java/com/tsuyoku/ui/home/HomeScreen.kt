package com.tsuyoku.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WaterStats
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.muscleup.MuscleUpSteps
import com.tsuyoku.run.RunMath
import com.tsuyoku.trainer.TrainerPlan
import com.tsuyoku.ui.Features
import com.tsuyoku.ui.Routes
import com.tsuyoku.ui.components.Gutter
import com.tsuyoku.ui.components.ProgressLine
import com.tsuyoku.ui.components.Stat
import com.tsuyoku.ui.components.pressScale
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class HomeFeature(
    val title: String,
    /** Shown when there is nothing live to say about this feature yet. */
    val subtitle: String,
    val route: String,
)

@Composable
fun HomeScreen(features: List<HomeFeature>, onOpen: (String) -> Unit) {
    val status = rememberHomeStatus()
    val showPushUps = features.any { it.route == Routes.PUSH_UPS }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item { Header() }
            item { Today(status) }
            if (showPushUps) {
                item { StartButton(onClick = { onOpen(Routes.PUSH_UPS) }) }
            }
            item { Spacer(Modifier.height(20.dp)) }
            items(features.filter { it.route != Routes.PUSH_UPS }, key = { it.route }) { feature ->
                FeatureRow(
                    title = feature.title,
                    detail = status.details[feature.route] ?: feature.subtitle,
                    progress = status.progress[feature.route],
                    onClick = { onOpen(feature.route) },
                )
            }
        }
    }
}

@Composable
private fun Header() {
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
    Row(
        Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(date, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text("強く", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** Today's work, as the first thing on screen. */
@Composable
private fun Today(status: HomeStatus) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(top = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Stat(status.pushUps.toString(), "push-ups today", Modifier.weight(1f), large = true, quiet = status.pushUps == 0)
        Stat(status.bestSet.toString(), "best set", Modifier.weight(1f), large = true, quiet = status.bestSet == 0)
        Stat(status.streak.toString(), "day streak", Modifier.weight(1f), large = true, quiet = status.streak == 0)
    }
}

@Composable
private fun StartButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Gutter)
            .padding(top = 32.dp)
            .height(64.dp)
            .pressScale(interaction, pressedScale = 0.96f),
    ) {
        Text("Count push-ups", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun FeatureRow(title: String, detail: String, progress: Float?, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = Gutter, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        if (progress != null) {
            Spacer(Modifier.height(10.dp))
            ProgressLine(progress, height = 3.dp)
        }
    }
}

data class HomeStatus(
    val pushUps: Int,
    val bestSet: Int,
    val streak: Int,
    val details: Map<String, String>,
    val progress: Map<String, Float>,
)

/** Live one-line status for each home row, read from what's saved on the phone. */
@Composable
private fun rememberHomeStatus(): HomeStatus {
    val container = LocalContext.current.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val water by container.water.log.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val today = LocalDate.now()

    // Only exercises the UI shows count towards the numbers and the streak.
    val sessions = log.sessions.filter { it.type in Features.visibleExercises }
    // A video-only set with no counted reps doesn't keep a streak alive.
    val activeDays = sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet()
    val waterToday = WaterStats.totalOn(water, today)
    val stepsDone = MuscleUpSteps.count { it.id in progress.completedSteps }
    val settings = progress.trainer

    val trainer = if (settings.startedOnEpochDay == null) {
        "Set up a plan"
    } else {
        val nextStep = MuscleUpSteps.firstOrNull { it.id !in progress.completedSteps }?.title
        val plan = TrainerPlan.weekPlan(settings, today, log.sessions, nextStep).first { it.date == today }
        when {
            plan.isDone -> "Done today"
            plan.isRest -> "Rest day"
            else -> plan.title.substringBefore(" ·")
        }
    }
    val lastRun = runs.runs.maxByOrNull { it.startedAtMs }

    val details = buildMap {
        put(Routes.TRAINER, trainer)
        WorkoutStats.bestSet(log.sessions, ExerciseType.PULL_UP).takeIf { it > 0 }?.let { put(Routes.PULL_UPS, "Best set $it") }
        put(Routes.MUSCLE_UPS, "$stepsDone of ${MuscleUpSteps.size} steps")
        lastRun?.let { put(Routes.RUN, "Last run ${RunMath.formatKm(it.distanceM)} km") }
        put(Routes.WATER, "$waterToday of ${water.goalMl} ml")
        if (sessions.isNotEmpty()) put(Routes.HISTORY, if (sessions.size == 1) "1 saved set" else "${sessions.size} saved sets")
    }
    return HomeStatus(
        pushUps = WorkoutStats.repsOn(sessions, ExerciseType.PUSH_UP, today),
        bestSet = WorkoutStats.bestSet(sessions, ExerciseType.PUSH_UP),
        streak = WorkoutStats.streakDays(activeDays, today),
        details = details,
        progress = mapOf(Routes.WATER to WaterStats.progress(waterToday, water.goalMl)),
    )
}

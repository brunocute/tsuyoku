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
import com.tsuyoku.ui.components.GroupHeading
import com.tsuyoku.ui.components.ProgressLine
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.InkCard
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.theme.TsuyokuColors
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = ScreenPadding,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                InkCard {
                    Row(verticalAlignment = Alignment.Bottom) {
                        RollingNumber("$done/${MuscleUpSteps.size}", MaterialTheme.typography.displayMedium, color = TsuyokuColors.White)
                        Text(
                            "steps done",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TsuyokuColors.Muted,
                            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                        )
                    }
                    Text(
                        nextStep?.let { "Next: ${it.title}" } ?: "Every step done. Go for the full muscle-up.",
                        style = MaterialTheme.typography.titleMedium,
                        color = TsuyokuColors.White,
                    )
                    val best = WorkoutStats.bestSet(log.sessions, ExerciseType.MUSCLE_UP)
                    if (best > 0) {
                        Text("Best counted set $best", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                    }
                    Spacer(Modifier.height(6.dp))
                    ProgressLine(done.toFloat() / MuscleUpSteps.size, color = TsuyokuColors.White, height = 8.dp)
                    PrimaryButton("Count with camera (beta)", onClick = onOpenCounter, modifier = Modifier.padding(top = 10.dp))
                }
            }
            item { GroupHeading("Progression") }
            itemsIndexed(MuscleUpSteps, key = { _, s -> s.id }) { index, step ->
                val checked = step.id in progress.completedSteps
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier.fillMaxWidth()
                        .pressScale(interaction, 0.98f)
                        .clip(Corners.Card)
                        .background(TsuyokuColors.Ink)
                        .clickable(interactionSource = interaction, indication = null, role = Role.Checkbox) {
                            scope.launch { container.progress.setStep(step.id, !checked) }
                        }
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (checked) TsuyokuColors.White else TsuyokuColors.PillIdle,
                        modifier = Modifier.width(36.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(step.title, style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                        Text(step.tip, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                    }
                    // Squarish tick box: white when done.
                    Box(
                        Modifier.padding(start = 12.dp).size(28.dp)
                            .background(if (checked) TsuyokuColors.White else TsuyokuColors.Track, Corners.ToggleItem),
                        contentAlignment = Alignment.Center,
                    ) { if (checked) Text("✓", style = MaterialTheme.typography.labelLarge, color = TsuyokuColors.Deep) }
                }
            }
        }
    }
}

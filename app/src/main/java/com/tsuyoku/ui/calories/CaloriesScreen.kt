package com.tsuyoku.ui.calories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.Calories
import com.tsuyoku.ui.components.BarChart
import com.tsuyoku.ui.components.ChartBar
import com.tsuyoku.ui.components.ChartRange
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RangeToggle
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.TsuHeader
import com.tsuyoku.ui.settings.ProfileDialog
import com.tsuyoku.ui.steps.rememberStepState
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.appBackground
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Active calories (Tsuyoku's own estimate, see [Calories]): today (D), the last 7 days (W) or the
 * last 30 days (M), with a breakdown by activity. Strength is marked as a rougher estimate.
 * There are no calorie targets, for anyone.
 */
@Composable
fun CaloriesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val profile by c.profile.state.collectAsStateWithLifecycle()
    val runs by c.runs.log.collectAsStateWithLifecycle()
    val log by c.workouts.log.collectAsStateWithLifecycle()
    val settings by c.settings.state.collectAsStateWithLifecycle()
    val steps = rememberStepState(settings.stepSource)?.history
    var range by rememberSaveable { mutableStateOf(ChartRange.WEEK) }
    var picked by remember(range) { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    val days = when (range) {
        ChartRange.DAY -> listOf(today)
        ChartRange.WEEK -> (6 downTo 0).map { today.minusDays(it.toLong()) }
        ChartRange.MONTH -> (29 downTo 0).map { today.minusDays(it.toLong()) }
    }
    val perDay = days.map { Calories.forDay(it, profile, runs.runs, log.sessions, steps?.on(it)) }
    val missing = profile.missing()

    Column(
        Modifier.fillMaxSize().appBackground().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TsuHeader("Calories", onBack = onBack, trailing = { RangeToggle(range, onSelect = { range = it }) })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (missing.isNotEmpty() || perDay.any { it == null }) {
                GlassCard(spacing = 10.dp) {
                    Text("Add your details to see calories", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                    Text(
                        "Tsuyoku needs your ${missing.joinToString(", ")} to estimate calories. It won't guess them.",
                        style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White,
                    )
                    PrimaryButton("Add details", onClick = { editing = true }, height = 48.dp)
                }
                return@Column
            }
            val shown = picked?.let { listOf(perDay[it]!!) } ?: perDay.filterNotNull()
            val total = shown.fold(Calories.Breakdown()) { a, b -> a + b }
            val label = when {
                picked != null -> days[picked!!].let { if (it == today) "today" else it.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + it.dayOfMonth }
                range == ChartRange.DAY -> "today"
                range == ChartRange.WEEK -> "in the last 7 days"
                else -> "in the last 30 days"
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text("about ", style = MaterialTheme.typography.headlineSmall, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 10.dp))
                RollingNumber(roundKcal(total.total).toString(), MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp()), color = TsuyokuColors.White)
                Text(" kcal", style = MaterialTheme.typography.headlineSmall, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 10.dp))
            }
            Text("Active calories $label, on top of what your body burns at rest.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)

            if (range != ChartRange.DAY) {
                BarChart(
                    bars = days.mapIndexed { i, d ->
                        val v = roundKcal(perDay[i]!!.total)
                        ChartBar(
                            if (range == ChartRange.WEEK) d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()) else if (d.dayOfMonth % 5 == 0) "${d.dayOfMonth}" else "",
                            v,
                            "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${d.dayOfMonth}: about $v kcal",
                        )
                    },
                    selected = picked,
                    onSelect = { picked = if (picked == it) null else it },
                    gap = if (range == ChartRange.WEEK) 8.dp else 3.dp,
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                )
            }

            GlassCard(spacing = 10.dp) {
                Part("Runs and walks (GPS)", total.runs, "From your speed, moving time only")
                Part("Everyday steps", total.steps, "Steps outside recorded or logged runs and walks")
                Part("Logged runs and brisk walks", total.loggedCardio, "Minutes you logged by hand")
                Part("Strength", total.strength, "Rougher estimate: from set times and reps")
            }
            Text(
                "How it's worked out: resting energy from your details (Mifflin-St Jeor, or Schofield under 18), " +
                    "times activity values from the 2024 Adult Compendium (or the Youth Compendium under 18), for the time you were active. " +
                    "Figures from Health Connect or other apps aren't used.",
                style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
            )
            if (profile.isMinor()) {
                Text("Under 18: calories burned only. Tsuyoku never sets calorie targets or weight goals.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }
        }
    }
    if (editing) ProfileDialog(onDismiss = { editing = false })
}

@Composable
private fun Part(title: String, kcal: Double, note: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
            Text(note, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
        }
        Text(if (kcal < 0.5) "–" else Calories.format(kcal).removePrefix("about "), style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
    }
}

private fun roundKcal(k: Double): Int = if (k >= 100) (Math.round(k / 10.0) * 10).toInt() else Math.round(k).toInt()

private fun Int.sp() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)

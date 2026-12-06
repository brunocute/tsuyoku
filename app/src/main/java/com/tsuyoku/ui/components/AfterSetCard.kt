package com.tsuyoku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.Measure
import com.tsuyoku.exercise.AfterSetAi
import com.tsuyoku.exercise.AutoRest
import com.tsuyoku.exercise.RangeTip
import com.tsuyoku.exercise.SetAnalysisReader
import com.tsuyoku.ui.theme.V3
import kotlinx.coroutines.launch

/**
 * NEXT2 3: after leaving the camera. "Tsuyo is looking at your set..." (not blocking), then what
 * it saw (uncertain items marked) and one-tap suggestions the user can edit first. AI failed shows
 * Fix and Retry; nothing rules-made appears in its place.
 */
@Composable
fun AfterSetCard(modifier: Modifier = Modifier, onlyFor: com.tsuyoku.data.ExerciseType? = null) {
    val container = LocalContext.current.appContainer
    val setAi = container.setAi
    val st by setAi.state.collectAsStateWithLifecycle()
    // Only about the exercise picked now: picking sit-ups hides the plank set's card.
    val about = when (val x = st) {
        is AfterSetAi.State.Ready -> x.trace; is AfterSetAi.State.Looking -> x.trace; is AfterSetAi.State.Skipped -> x.trace
        is AfterSetAi.State.Failed -> x.trace; is AfterSetAi.State.Done -> x.trace; AfterSetAi.State.Idle -> null
    }
    if (about == null || (onlyFor != null && about.type != onlyFor)) return
    val name = about.type.label.lowercase()
    val scope = rememberCoroutineScope()
    var fixing by remember { mutableStateOf(false) }
    val shell = modifier.fillMaxWidth().background(V3.Section, RoundedCornerShape(14.dp)).padding(16.dp)
    @Composable fun Body(t: String, muted: Boolean = true) = Text(t, style = MaterialTheme.typography.bodyMedium, color = if (muted) V3.Muted else V3.Text)
    when (val s = st) {
        AfterSetAi.State.Idle -> Unit
        is AfterSetAi.State.Ready -> Column(shell, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            V3Kicker("Your last $name set")
            Body("${s.trace.reps} ${s.trace.type.unitPlural}. The on-phone AI can look at it now.", muted = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LimePill("Analyse this set", onClick = { setAi.analyse(s.trace) }, modifier = Modifier.weight(1f), height = 46.dp)
                OutlinePill("Not now", onClick = { setAi.dismiss() }, modifier = Modifier.weight(1f))
            }
        }
        is AfterSetAi.State.Looking -> Column(shell, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            V3Kicker("After your $name set")
            Body("Tsuyo is looking at your set...", muted = false)
            OutlinePill("Cancel", onClick = { setAi.cancel() }, modifier = Modifier.fillMaxWidth())
        }
        is AfterSetAi.State.Skipped -> Column(shell, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            V3Kicker("After your $name set")
            Body(s.reason, muted = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinePill("Try now", onClick = { setAi.analyse(s.trace) }, modifier = Modifier.weight(1f))
                OutlinePill("Dismiss", onClick = { setAi.dismiss() }, modifier = Modifier.weight(1f))
            }
        }
        is AfterSetAi.State.Failed -> AiFailedCard(
            s.reason, fixing, modifier = modifier,
            onFix = {
                fixing = true
                scope.launch {
                    container.ai.activeModel()?.let { container.ai.repair(it) }
                    fixing = false
                    setAi.analyse(s.trace)
                }
            },
            onRetry = { setAi.analyse(s.trace) },
        )
        is AfterSetAi.State.Done -> {
            val a = s.analysis
            val t = s.trace
            val hold = t.type.measure == Measure.SECONDS
            val band = remember(t) { SetAnalysisReader.bands(t) }
            var next by remember(a) { mutableIntStateOf(a.nextReps) }
            var rest by remember(a) { mutableIntStateOf(a.restSec) }
            var used by remember(a) { mutableStateOf(setOf<String>()) }
            Column(shell, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V3Kicker("What Tsuyo saw: $name")
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    Text("Close", style = MaterialTheme.typography.labelLarge, color = V3.Muted, modifier = Modifier.clickable { setAi.dismiss() }.padding(4.dp))
                }
                a.facts.forEach { Body(it, muted = false) }
                a.uncertain.forEach { Body("Not sure: $it") }
                Text("Suggestions (you decide)", style = MaterialTheme.typography.titleSmall, color = V3.Text)
                a.position?.let { tip ->
                    SuggestionRow("Camera: $tip", if ("pos" in used) "Got it" else "OK") { used = used + "pos" }
                }
                if (a.range != RangeTip.KEEP) SuggestionRow(a.range.label, if ("range" in used) "Changed" else "Use") {
                    if ("range" !in used) scope.launch { setAi.useRange(t.type, a.range); used = used + "range" }
                }
                Stepper("Next set", "$next ${if (hold) "s" else "reps"}", onMinus = { next = (next - 1).coerceIn(band) }, onPlus = { next = (next + 1).coerceIn(band) })
                SuggestionRow("Use $next next time", if ("next" in used) "Saved" else "Use") { setAi.useNextTarget(t.type, next); used = used + "next" }
                Stepper("Rest", "$rest s (auto ${s.autoRest} s)", onMinus = { rest = (rest - 5).coerceIn(AutoRest.MIN, AutoRest.MAX_PULL) }, onPlus = { rest = (rest + 5).coerceIn(AutoRest.MIN, AutoRest.MAX_PULL) })
                SuggestionRow("Use $rest s rest for ${t.type.label.lowercase()}", if ("rest" in used) "Saved" else "Use") {
                    scope.launch { setAi.useRest(t, rest); used = used + "rest" }
                }
                Text("Suggested by the on-phone AI and checked against safe limits. Your history isn't changed.", style = MaterialTheme.typography.labelSmall, color = V3.Muted)
            }
        }
    }
}

@Composable
private fun SuggestionRow(text: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = V3.Text, modifier = Modifier.weight(1f))
        OutlinePill(action, onClick = onClick, height = 40.dp)
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = V3.Muted)
        Text(value, style = MaterialTheme.typography.titleSmall, color = V3.Lime, modifier = Modifier.weight(1f))
        OutlinePill("−", onClick = onMinus, height = 40.dp)
        OutlinePill("+", onClick = onPlus, height = 40.dp)
    }
}

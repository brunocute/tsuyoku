package com.tsuyoku.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.ai.LocalModel
import com.tsuyoku.appContainer
import com.tsuyoku.data.AiMode
import com.tsuyoku.trainer.AiGate
import com.tsuyoku.trainer.AiOutcome
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.setup.OptionCard
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** NEXT2 4: Off / after sets / ask each time, plus only-charging and only-cool. */
@Composable
fun AiModeSettings() {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AiMode.entries.forEach { m ->
            OptionCard(
                title = m.label,
                subtitle = when (m) {
                    AiMode.OFF -> "No AI. The coach and set analysis are hidden."
                    AiMode.AFTER_SETS -> "Looks at each set after you leave the camera, never while counting."
                    AiMode.ASK -> "Only when you tap Analyse this set."
                },
                selected = settings.aiMode == m, selectedColor = TsuyokuColors.White, height = 66, titleSize = 16, role = Role.RadioButton,
                onClick = { scope.launch { container.settings.setAiMode(m) } },
            )
        }
        container.ai.coachBlock(settings.aiMode)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Lime) }
        if (settings.aiMode != AiMode.OFF) {
            SwitchRow("Only while charging", "Skip the AI unless the phone is plugged in.", settings.aiOnlyCharging) { on -> scope.launch { container.settings.update { it.copy(aiOnlyCharging = on) } } }
            SwitchRow("Only when cool", "Skip the AI if the phone is even slightly warm. It always skips when warm or on low battery.", settings.aiOnlyCool) { on -> scope.launch { container.settings.update { it.copy(aiOnlyCool = on) } } }
        }
    }
}

/**
 * NEXT2 2: the AI status screen. Installed, size and checksum, loaded, last run, last error,
 * last raw answer and the phone's heat and battery, with Fix (check, reload) beside it.
 */
@Composable
fun AiStatusPanel() {
    val context = LocalContext.current
    val ai = context.appContainer.ai
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var fixMsg by remember { mutableStateOf<String?>(null) }
    var fixing by remember { mutableStateOf(false) }
    val st = remember(tick) { ai.status() }
    val thermal = remember(tick) { AiGate.thermal(context) }
    val battery = remember(tick) { AiGate.battery(context) }
    val saver = remember(tick) { AiGate.saver(context) }
    val charging = remember(tick) { AiGate.charging(context) }
    fun line(label: String, value: String) = label to value
    val rows = buildList {
        add(line("Installed", st.installed.joinToString { "${it.label} (${it.sizeText}, checksum OK)" }.ifEmpty { "No model" }))
        if (st.partial.isNotEmpty()) add(line("Incomplete", st.partial.joinToString { it.label + ": download not finished" }))
        add(line("In use", st.active?.label ?: "None"))
        add(line("Loaded now", st.loaded?.label ?: "Not loaded (loads on first use)"))
        st.setAside.forEach { (m, why) -> add(line("Set aside", "${m.label}: $why")) }
        add(line("Last run", st.lastRunAt?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) + (st.lastMs?.let { ms -> ", ${ms} ms" } ?: "") + if (st.lastOk) ", worked" else ", failed" } ?: "Never"))
        add(line("Last error", st.lastError ?: "None"))
        add(line("Phone heat", AiGate.thermalLabel(thermal)))
        add(line("Battery", "$battery%" + (if (charging) ", charging" else "") + (if (saver) ", saver on" else "")))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth()) {
                Text(k, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted, modifier = Modifier.weight(0.35f))
                Text(v, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White, modifier = Modifier.weight(0.65f))
            }
        }
        st.lastRaw?.let { Text("Last raw answer: ${it.take(400)}", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted) }
        fixMsg?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Lime) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                SecondaryButton(if (fixing) "Checking…" else "Fix: check and reload", enabled = !fixing, onClick = {
                    val m: LocalModel? = st.active ?: st.installed.firstOrNull() ?: st.setAside.keys.firstOrNull()
                    if (m == null) { fixMsg = "No model is installed. Download one above."; return@SecondaryButton }
                    fixing = true
                    scope.launch { fixMsg = ai.repair(m); fixing = false; tick++ }
                }, height = 44.dp)
            }
            Box(Modifier.weight(1f)) { SecondaryButton("Refresh", onClick = { tick++ }, height = 44.dp) }
        }
    }
}

/** Debug: load the model, run a tiny prompt, show success or the exact error and raw answer. */
@Composable
fun AiTinyTest() {
    val ai = LocalContext.current.appContainer.ai
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SecondaryButton(if (busy) "Running…" else "Run a tiny prompt", enabled = !busy, onClick = {
            busy = true; result = null
            scope.launch {
                result = when (val r = ai.run("Reply with the single word: ready")) {
                    is AiOutcome.Ok -> "Worked in ${r.ms} ms (${r.engine.label}): ${r.text.take(200)}"
                    is AiOutcome.Failed -> "Failed (${r.kind.name.lowercase()}): ${r.reason}"
                }
                busy = false
            }
        }, height = 44.dp)
        result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White) }
    }
}

package com.tsuyoku.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.tsuyoku.appContainer
import com.tsuyoku.data.OutdoorPref
import com.tsuyoku.data.ReminderSettings
import com.tsuyoku.data.UsageConsent
import com.tsuyoku.notify.NudgeLimits
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.setup.OptionCard
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

/** NEXT2 1: Run / Walk / Either / Neither, asked in setup and here. Neither = no outdoor nudges. */
@Composable
fun OutdoorChoice() {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Do you like to run or walk?", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutdoorPref.entries.forEach { p ->
                Box(Modifier.weight(1f)) {
                    OptionCard(p.label, "", settings.outdoor == p, TsuyokuColors.White, 52, onClick = { scope.launch { container.settings.setOutdoor(p) } }, titleSize = 14, role = Role.RadioButton)
                }
            }
        }
        if (settings.outdoor == OutdoorPref.NEITHER) Text("No walk or run nudges.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
    }
}

/** NEXT2 1: max per day, snooze and auto-quiet, shown under the reminder switches. */
@Composable
fun NudgeLimitsRow(r: ReminderSettings, onChange: ((ReminderSettings) -> ReminderSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Nudges a day: at most ${r.maxPerDay}", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
            SecondaryButton("−", onClick = { onChange { it.copy(maxPerDay = (it.maxPerDay - 1).coerceAtLeast(1)) } }, height = 40.dp)
            SecondaryButton("+", onClick = { onChange { it.copy(maxPerDay = (it.maxPerDay + 1).coerceAtMost(5)) } }, height = 40.dp)
        }
        val now = System.currentTimeMillis()
        when {
            r.snoozeUntil > now -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Snoozed for now.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime, modifier = Modifier.weight(1f))
                SecondaryButton("Unsnooze", onClick = { onChange { NudgeLimits.snooze(it, 0L) } }, height = 40.dp)
            }
            NudgeLimits.quiet(r) -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Gone quiet after ${NudgeLimits.QUIET_AFTER} nudges in a row were swiped away.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime, modifier = Modifier.weight(1f))
                SecondaryButton("Turn back on", onClick = { onChange(NudgeLimits::tapped) }, height = 40.dp)
            }
            else -> SecondaryButton("Snooze nudges for 3 hours", onClick = { onChange { NudgeLimits.snooze(it, System.currentTimeMillis() + 3 * 60 * 60_000L) } }, height = 40.dp)
        }
        Text("None during your busy blocks or quiet hours. Every nudge says what a tap does.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
    }
}

/** NEXT2 7: the switch, what would be sent, and delete. Nothing is sent in this version. */
@Composable
fun UsageSettings() {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showing by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val minor = profile.isMinor()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (minor) {
            Text("Off for under-18s. It stays off unless a parent says OK.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            return@Column
        }
        SwitchRow("Share anonymous usage", UsageConsent.WHAT, settings.usageShare == true) { on -> scope.launch { container.settings.setUsageShare(on) } }
        Text(UsageConsent.NOT_YET, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { SecondaryButton("See what would be sent", onClick = { showing = true }, height = 44.dp) }
            Box(Modifier.weight(1f)) { SecondaryButton("Delete what I sent", onClick = { container.usage.delete(); tick++ }, height = 44.dp) }
        }
    }
    if (showing) {
        val lines = remember(tick) { container.usage.read() }
        AlertDialog(
            onDismissRequest = { showing = false },
            confirmButton = { TextButton(onClick = { showing = false }) { Text("Close") } },
            title = { Text("What would be sent") },
            text = { Text(if (lines.isEmpty()) "Nothing yet." else lines.takeLast(30).joinToString("\n")) },
        )
    }
}

/** NEXT2 7: asked once, never pre-ticked, with a visible No thanks. */
@Composable
fun UsageAsk() {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    if (!UsageConsent.shouldAsk(settings.usageShare, profile.isMinor())) return
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = {},
        title = { Text(UsageConsent.QUESTION) },
        text = { Text(UsageConsent.WHAT + " " + UsageConsent.NOT_YET) },
        confirmButton = { TextButton(onClick = { scope.launch { container.settings.setUsageShare(true) } }) { Text("Share") } },
        dismissButton = { TextButton(onClick = { scope.launch { container.settings.setUsageShare(false) } }) { Text("No thanks") } },
    )
}

/** NEXT2 8: the voice commands switch. */
@Composable
fun VoiceCommandSettings(onNeedMic: () -> Unit) {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    SwitchRow(
        "Voice commands on breaks",
        "Say \"add 10 seconds\", \"one more rep\" or \"skip rest\" on the break screen. Works offline; the mic is only on during breaks.",
        settings.voiceCommands,
    ) { on -> if (on) onNeedMic() else scope.launch { container.settings.setVoiceCommands(false) } }
}

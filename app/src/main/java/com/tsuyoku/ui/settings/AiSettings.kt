package com.tsuyoku.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tsuyoku.ai.DownloadState
import com.tsuyoku.ai.LocalModel
import com.tsuyoku.ai.ModelDownloadWorker
import com.tsuyoku.ai.Recommendation
import com.tsuyoku.ai.Tier
import com.tsuyoku.appContainer
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

private fun mobileDataPref(ctx: android.content.Context) = ctx.getSharedPreferences("local_ai", android.content.Context.MODE_PRIVATE)

/**
 * Asks before any download: the model, its size, Wi-Fi only (default) or mobile data too.
 * [onConfirm] gets whether mobile data was allowed.
 */
@Composable
fun DownloadConfirm(m: LocalModel, onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    var mobile by remember { mutableStateOf(false) }
    com.tsuyoku.ui.components.TsuDialog(
        title = "Download ${m.label}?", onDismiss = onDismiss,
        confirmText = "Download ${m.sizeText}", onConfirm = { onConfirm(mobile) }, dismissText = "Cancel",
    ) {
        Text("${m.sizeText} from Hugging Face (${m.author}, ${m.licence}). It runs only on this phone; nothing you type or do is sent anywhere.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        Text(m.note, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        SwitchRow("Use mobile data too", if (mobile) "It may use ${m.sizeText} of your data plan." else "Off: waits for Wi-Fi.", mobile) { mobile = it }
        Text("You can pause or cancel any time, and it picks up where it stopped.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
    }
}

/** One model: what it is, its download or state, and Download / Pause / Cancel / Use / Remove. */
@Composable
fun ModelRow(m: LocalModel, rec: Recommendation, onChanged: () -> Unit) {
    val context = LocalContext.current
    val ai = context.appContainer.ai
    val scope = rememberCoroutineScope()
    val prefs = remember { mobileDataPref(context) }
    val state by remember(m) { ModelDownloadWorker.state(context, m) { prefs.getBoolean("mobile_${m.name}", false) } }.collectAsState(DownloadState.Idle)
    var asking by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val active = remember(state, tick) { ai.activeModel() }
    val aside = remember(state, tick) { ai.setAsideReason(m) }
    val recommended = rec.model == m
    LaunchedEffect(state) { if (state == DownloadState.Done) onChanged() }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(m.label + if (recommended) " · suggested for this phone" else "", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
        Text("${m.note} ${m.sizeText}.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        when (val s = state) {
            DownloadState.Done -> {
                Text(
                    when {
                        aside != null -> "Set aside: $aside The app uses the next option instead."
                        active == m -> "On your phone, and writing the coach's messages."
                        else -> "On your phone."
                    },
                    style = MaterialTheme.typography.bodyMedium, color = if (aside != null) TsuyokuColors.Muted else TsuyokuColors.Lime,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (aside != null) SecondaryButton("Try again", onClick = { ai.tryAgain(m); tick++; onChanged() }, height = 44.dp)
                    else if (active != m) SecondaryButton("Use this one", onClick = { ai.chosen = m; scope.launch { ai.release() }; tick++; onChanged() }, height = 44.dp)
                    SecondaryButton("Remove (free ${m.sizeText})", onClick = { scope.launch { ai.remove(m); tick++; onChanged() } }, height = 44.dp)
                }
            }
            is DownloadState.Running -> {
                Text("Downloading: ${LocalModel.sizeText(s.bytes)} of ${LocalModel.sizeText(s.total)}", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                LinearProgressIndicator(progress = { (s.bytes.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = TsuyokuColors.Lime)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Pause", onClick = { ModelDownloadWorker.stop(context, m, keepPart = true) }, height = 44.dp)
                    SecondaryButton("Cancel", onClick = { ModelDownloadWorker.stop(context, m, keepPart = false); tick++ }, height = 44.dp)
                }
                com.tsuyoku.ui.games.WaitingGames("Play something while it downloads:")
            }
            is DownloadState.Checking -> {
                Text("Checking the file is genuine…", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                LinearProgressIndicator(progress = { (s.bytes.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = TsuyokuColors.Lime)
                com.tsuyoku.ui.games.WaitingGames("Play something while it checks:")
            }
            is DownloadState.Waiting -> {
                Text(if (s.forWifi) "Waiting for Wi-Fi." else "Waiting for a connection.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.forWifi) SecondaryButton("Use mobile data", onClick = { prefs.edit().putBoolean("mobile_${m.name}", true).apply(); ModelDownloadWorker.start(context, m, true) }, height = 44.dp)
                    SecondaryButton("Cancel", onClick = { ModelDownloadWorker.stop(context, m, keepPart = false); tick++ }, height = 44.dp)
                }
            }
            is DownloadState.Failed, DownloadState.Idle -> {
                val part = remember(state, tick) { ai.files.partBytes(m) }
                if (s is DownloadState.Failed) Text(s.reason, style = MaterialTheme.typography.bodyMedium, color = com.tsuyoku.ui.components.RefreshFailed)
                else if (part > 0) Text("Paused at ${LocalModel.sizeText(part)} of ${m.sizeText}.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                val free = remember(tick) { ai.deviceFacts().freeBytes }
                val need = com.tsuyoku.ai.DeviceCheck.needed(m) - part
                if (free < need) Text("Not enough space: needs ${LocalModel.sizeText(need)}, ${LocalModel.sizeText(free)} free.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val label = when { s is DownloadState.Failed -> "Retry"; part > 0 -> "Resume"; else -> "Download ${m.sizeText}" }
                    if (recommended) PrimaryButton(label, enabled = free >= need, onClick = { asking = true }, height = 44.dp)
                    else SecondaryButton(label, enabled = free >= need, onClick = { asking = true }, height = 44.dp)
                    if (part > 0) SecondaryButton("Delete part", onClick = { ModelDownloadWorker.stop(context, m, keepPart = false); tick++ }, height = 44.dp)
                }
            }
        }
    }
    if (asking) DownloadConfirm(m, onDismiss = { asking = false }) { mobile ->
        asking = false
        prefs.edit().putBoolean("mobile_${m.name}", mobile).apply()
        ModelDownloadWorker.start(context, m, mobile)
    }
}

/** Settings > AI coach: the suggestion and why, both models, old files, Auto find, licences. */
@Composable
fun AiCoachSettings() {
    val context = LocalContext.current
    val ai = context.appContainer.ai
    var tick by remember { mutableIntStateOf(0) }
    val rec = remember(tick) { ai.recommend() }
    val active = remember(tick) { ai.activeModel() }
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "The coach's messages can be reworded by an AI model that runs on this phone: free, no account, nothing leaves the phone. The plan and every number always come from the app's tested rules; the model only rewords them.",
            style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
        )
        Text(
            "Now: " + (active?.label ?: "built-in messages") + ". " + when (rec.tier) {
                Tier.GEMMA -> "Suggested here: Gemma 4 E2B."
                Tier.QWEN -> "Suggested here: Qwen3 0.6B."
                Tier.BUILT_IN -> "Suggested here: the built-in messages."
            },
            style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White,
        )
        rec.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted) }
        // The suggested model first; the other one is there to switch to.
        val order = listOfNotNull(rec.model) + LocalModel.entries.filter { it != rec.model }
        order.forEach { m -> ModelRow(m, rec) { tick++ } }

        val old = remember(tick) { ai.oldFiles() }
        if (old.isNotEmpty()) {
            Text("An old Gemma 3 file from an earlier version (${LocalModel.sizeText(old.sumOf { it.length() })}) is no longer used.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            SecondaryButton("Remove the old file", onClick = { ai.removeOldFiles(); tick++ }, height = 44.dp)
        }

        AiAutoFind(onFound = { tick++ }) // temporary (Part 3)

        Text("Models: Gemma 4 E2B by Google and Qwen3 0.6B by the Qwen team, both under the Apache License 2.0, run by LiteRT-LM (Apache-2.0). AI can make mistakes.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LocalModel.entries.forEach { m ->
                Text("${m.label} source", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime, modifier = Modifier.clickable { open(m.licenceUrl) }.padding(vertical = 6.dp))
            }
        }
    }
}

/**
 * The Trainer's one-time offer: the suggested model with its size and a Download button that
 * asks first. Weak phones aren't offered anything.
 */
@Composable
fun AiDownloadOffer(onDone: () -> Unit) {
    val ai = LocalContext.current.appContainer.ai
    val rec = remember { ai.recommend() }
    val m = rec.model
    if (m == null) {
        Text("This phone works best with the built-in messages.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        return
    }
    rec.reasons.lastOrNull()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted) }
    ModelRow(m, rec, onChanged = { if (ai.files.ready(m)) onDone() })
}

/**
 * Developer menu (debug and USB builds): send the on-phone model any prompt and see the reply,
 * which engine wrote it and how long it took. Nothing leaves the phone.
 */
@Composable
fun AiDebugMenu() {
    val ai = LocalContext.current.appContainer.ai
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("Write one short, warm sentence encouraging someone before 3 sets of 10 squats.") }
    var reply by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var engine by remember { mutableStateOf<com.tsuyoku.trainer.AiEngine?>(null) }
    LaunchedEffect(Unit) { engine = ai.engine() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Engine now: ${engine?.label ?: "checking…"}", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        androidx.compose.material3.OutlinedTextField(
            value = prompt, onValueChange = { prompt = it }, label = { Text("Prompt") },
            modifier = Modifier.fillMaxWidth(), minLines = 2,
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedTextColor = TsuyokuColors.White, unfocusedTextColor = TsuyokuColors.White),
        )
        PrimaryButton(if (busy) "Thinking…" else "Ask the AI", enabled = !busy && prompt.isNotBlank(), onClick = {
            busy = true; reply = null; info = ""
            scope.launch {
                val t0 = System.currentTimeMillis()
                val r = ai.write(prompt)
                val ms = System.currentTimeMillis() - t0
                reply = r?.first ?: "No reply (no model on this phone, an error, or over 25 s)."
                info = if (r != null) "AI reply · ${r.second.label} · ${ms} ms" else "Not AI · ${ms} ms"
                busy = false
            }
        }, height = 44.dp)
        reply?.let {
            Text(info, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Lime)
            Text(it, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        }
    }
}

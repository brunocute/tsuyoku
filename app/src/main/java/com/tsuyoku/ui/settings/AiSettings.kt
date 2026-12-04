package com.tsuyoku.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.play.core.assetpacks.model.AssetPackStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.tsuyoku.BuildConfig
import com.tsuyoku.appContainer
import com.tsuyoku.trainer.AiCoach
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Gemini Nano's status on this phone (-1 while checking). */
@Composable
fun rememberNanoStatus(): Int {
    val ai = LocalContext.current.appContainer.ai
    var nano by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) { nano = ai.nanoStatus() }
    return nano
}

/**
 * The Gemma download from Google Play: button, progress, mobile-data confirmation, Remove.
 * [onReady] is told when the model is on the phone.
 */
@Composable
fun GemmaPackRow(compact: Boolean = false, onReady: () -> Unit = {}) {
    val context = LocalContext.current
    val ai = context.appContainer.ai
    val scope = rememberCoroutineScope()
    var status by remember { mutableIntStateOf(AssetPackStatus.UNKNOWN) }
    var pct by remember { mutableIntStateOf(0) }
    var hasPack by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        while (true) {
            val s = if (ai.fromPlay()) ai.packState() else null
            hasPack = s != null
            status = s?.status() ?: AssetPackStatus.UNKNOWN
            pct = s?.transferProgressPercentage() ?: 0
            if (status == AssetPackStatus.COMPLETED) onReady()
            if (status !in setOf(AssetPackStatus.PENDING, AssetPackStatus.DOWNLOADING, AssetPackStatus.TRANSFERRING, AssetPackStatus.WAITING_FOR_WIFI)) break
            delay(600)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val text = when {
            !hasPack -> "Gemma: this install has no Play download (USB build). Install from Google Play to get it."
            status == AssetPackStatus.COMPLETED -> "Gemma: on your phone, and in use."
            status == AssetPackStatus.PENDING -> "Gemma: starting the download…"
            status == AssetPackStatus.DOWNLOADING || status == AssetPackStatus.TRANSFERRING -> "Gemma: downloading, $pct%"
            status == AssetPackStatus.WAITING_FOR_WIFI -> "Gemma: waiting for Wi-Fi."
            status == AssetPackStatus.REQUIRES_USER_CONFIRMATION -> "Gemma: about ${AiCoach.SIZE_MB} MB over mobile data. Allow it?"
            status == AssetPackStatus.FAILED -> "Gemma: the download didn't finish. Try again."
            compact -> "Free, runs on your phone, about ${AiCoach.SIZE_MB} MB (Wi-Fi recommended)."
            else -> "Gemma: not downloaded. Free, runs on your phone, about ${AiCoach.SIZE_MB} MB (Wi-Fi recommended)."
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                !hasPack -> Unit
                status == AssetPackStatus.REQUIRES_USER_CONFIRMATION -> SecondaryButton("Allow", onClick = {
                    context.activity()?.let { a -> scope.launch { ai.confirmMobileData(a); tick++ } }
                }, height = 44.dp)
                status in setOf(AssetPackStatus.NOT_INSTALLED, AssetPackStatus.CANCELED, AssetPackStatus.FAILED, AssetPackStatus.UNKNOWN) ->
                    PrimaryButton("Download the AI coach", onClick = { scope.launch { ai.fetchPack(); tick++ } }, height = 44.dp)
                status == AssetPackStatus.COMPLETED && !compact -> SecondaryButton("Remove (free ${AiCoach.SIZE_MB} MB)", onClick = { scope.launch { ai.removePack(); tick++ } }, height = 44.dp)
            }
        }
    }
}

/** Settings > AI coach: Gemini Nano status, the Gemma download, the licence and (debug) a file import. */
@Composable
fun AiCoachSettings() {
    val context = LocalContext.current
    val ai = context.appContainer.ai
    val scope = rememberCoroutineScope()
    var nano by remember { mutableIntStateOf(-1) }
    var imported by remember { mutableStateOf(ai.gemmaFile.exists()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var noPack by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { nano = ai.nanoStatus(); noPack = !ai.fromPlay() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Copying the model…"
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = java.io.File(ai.gemmaFile.path + ".part")
                    context.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    tmp.renameTo(ai.gemmaFile)
                }.getOrDefault(false)
            }
            imported = ai.gemmaFile.exists(); busy = if (ok) null else "Couldn't copy that file."
        }
    }
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "The coach's messages can be written by an AI model that runs on this phone: free, no account, nothing leaves the phone. The plan itself always comes from simple, tested rules.",
            style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
        )
        Text(
            when (nano) {
                -1 -> "Gemini Nano: checking…"
                FeatureStatus.AVAILABLE -> "Gemini Nano: ready, and in use."
                FeatureStatus.DOWNLOADABLE -> "Gemini Nano: this phone supports it. Download it once (free)."
                FeatureStatus.DOWNLOADING -> "Gemini Nano: downloading…"
                else -> "Gemini Nano: not available on this phone."
            },
            style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White,
        )
        if (nano == FeatureStatus.DOWNLOADABLE) SecondaryButton("Download Gemini Nano", onClick = {
            nano = FeatureStatus.DOWNLOADING
            scope.launch { ai.downloadNano(); nano = ai.nanoStatus() }
        }, height = 44.dp)
        val dropped = remember { ai.droppedModel() != null }
        if (nano != FeatureStatus.AVAILABLE && nano != -1) {
            if (dropped) Text("Gemma: found model.task on this phone, and in use.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            else if (!noPack) GemmaPackRow()
        }
        if ((BuildConfig.DEBUG || noPack) && nano != FeatureStatus.AVAILABLE) {
            // USB installs have no Play pack: load the same file by hand.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(if (imported) "Replace Gemma file" else "Import Gemma file", onClick = { picker.launch(arrayOf("*/*")) }, height = 44.dp)
                if (imported) SecondaryButton("Remove", onClick = { ai.removeGemma(); imported = false }, height = 44.dp)
            }
        }
        busy?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime) }
        // Gemma licence notice (required when the app ships Gemma).
        Text(
            "This app can download Gemma, an open model by Google. Gemma is provided under and subject to the Gemma Terms of Use, and its use is subject to the Gemma Prohibited Use Policy.",
            style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Gemma Terms of Use", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime, modifier = Modifier.clickable { open("https://ai.google.dev/gemma/terms") }.padding(vertical = 6.dp))
            Text("Prohibited Use Policy", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime, modifier = Modifier.clickable { open("https://ai.google.dev/gemma/prohibited_use_policy") }.padding(vertical = 6.dp))
        }
    }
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

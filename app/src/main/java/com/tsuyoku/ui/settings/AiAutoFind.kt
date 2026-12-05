package com.tsuyoku.ui.settings

// TEMPORARY (Part 3): "Auto find" for the AI model. To remove it later, delete this file and the
// one AiAutoFind(...) line in AiSettings.kt; nothing else depends on it.

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tsuyoku.ai.Checksum
import com.tsuyoku.ai.DeviceCheck
import com.tsuyoku.ai.LocalModel
import com.tsuyoku.ai.Tier
import com.tsuyoku.appContainer
import com.tsuyoku.trainer.AiCoach
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

sealed interface FindState {
    data object Idle : FindState
    data class Searching(val what: String, val progress: Float?) : FindState
    data class Found(val model: LocalModel, val where: String) : FindState
    data class NotFound(val suggestion: String) : FindState
    data class Failed(val reason: String) : FindState
    data class NoSpace(val needed: Long, val free: Long) : FindState
}

/** Can this phone run [m]? Gemma needs a Gemma-tier phone; Qwen a Qwen-or-better phone. */
private fun compatible(ai: AiCoach, m: LocalModel): String? {
    val rec = ai.recommend()
    val ok = when (m) {
        LocalModel.GEMMA4_E2B -> rec.tier == Tier.GEMMA || (rec.tier == Tier.QWEN && ai.deviceFacts().totalRamBytes >= DeviceCheck.GEMMA_RAM)
        LocalModel.QWEN3_06B -> rec.tier != Tier.BUILT_IN
    }
    return if (ok) null else "Found ${m.label}, but this phone can't run it well: ${rec.reasons.lastOrNull() ?: ""}"
}

/** Copies [input] into the models folder while hashing; keeps it only if the checksum matches. */
private suspend fun install(ai: AiCoach, m: LocalModel, input: InputStream, onProgress: (Float) -> Unit): Boolean {
    val part = File(ai.files.dir, m.fileName + ".import")
    val md = MessageDigest.getInstance("SHA-256")
    try {
        input.use { i ->
            part.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                var done = 0L
                var last = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val n = i.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n); o.write(buf, 0, n); done += n
                    if (done - last > 20_000_000L) { last = done; onProgress(done.toFloat() / m.sizeBytes) }
                }
            }
        }
        val sum = md.digest().joinToString("") { "%02x".format(it) }
        if (sum != m.sha256) return false
        val dest = ai.files.file(m)
        dest.delete()
        if (!part.renameTo(dest)) return false
        ai.files.markReady(m)
        return true
    } finally {
        part.delete()
    }
}

/** Looks in the app's own folders (no all-files access) for a supported model. */
private suspend fun searchAppFolders(ctx: Context, ai: AiCoach, set: (FindState) -> Unit): FindState? {
    val dirs = listOfNotNull(ai.files.dir, ctx.getExternalFilesDir(null), ctx.getExternalFilesDir("models"), ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS))
    val candidates = dirs.flatMap { d -> d.walkTopDown().maxDepth(2).filter { it.isFile && LocalModel.bySize(it.length()) != null }.toList() }.distinct()
    for (f in candidates) {
        val m = LocalModel.bySize(f.length()) ?: continue
        if (ai.files.ready(m) && f == ai.files.file(m)) continue
        set(FindState.Searching("Checking ${f.name}…", 0f))
        val sum = Checksum.sha256(f) { b -> set(FindState.Searching("Checking ${f.name}…", b.toFloat() / m.sizeBytes)) }
        coroutineContext.ensureActive()
        if (sum != m.sha256) continue
        compatible(ai, m)?.let { return FindState.Failed(it) }
        if (f == ai.files.file(m)) { ai.files.markReady(m); return FindState.Found(m, "the app's folder") }
        val free = ai.deviceFacts().freeBytes
        if (free < m.sizeBytes + 200_000_000L) return FindState.NoSpace(m.sizeBytes + 200_000_000L, free)
        set(FindState.Searching("Copying ${m.label}…", 0f))
        val ok = install(ai, m, f.inputStream()) { p -> set(FindState.Searching("Copying ${m.label}…", p)) }
        return if (ok) FindState.Found(m, f.parent ?: "the app's folder") else FindState.Failed("The copy didn't pass its check.")
    }
    return null
}

private fun suggestion(ai: AiCoach): String {
    val rec = ai.recommend()
    val chip = ai.deviceFacts().chip.trim().takeIf { it.isNotBlank() }?.let { " Chip: $it." } ?: ""
    val what = rec.model?.let { "Suggested: ${it.label} (${it.sizeText}), offered above." } ?: "Suggested: the built-in messages."
    return "No supported model found. $what ${rec.reasons.joinToString(" ")}$chip" + if (!rec.enoughSpace) " Free up ${LocalModel.sizeText(rec.neededBytes)} first." else ""
}

@Composable
fun AiAutoFind(onFound: () -> Unit) {
    val context = LocalContext.current
    val ai = context.appContainer.ai
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<FindState>(FindState.Idle) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun go(block: suspend () -> FindState) {
        job?.cancel()
        job = scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { block() } }.getOrElse { e ->
                if (e is kotlinx.coroutines.CancellationException) FindState.Idle else FindState.Failed("Something went wrong: ${e.message ?: "unknown error"}.")
            }
            state = r
            if (r is FindState.Found) onFound()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        go {
            state = FindState.Searching("Reading the file…", null)
            val size = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L } ?: -1L
            val m = LocalModel.bySize(size) ?: return@go FindState.Failed("That file isn't a supported model (Gemma 4 E2B or Qwen3 0.6B .litertlm).")
            compatible(ai, m)?.let { return@go FindState.Failed(it) }
            val free = ai.deviceFacts().freeBytes
            if (free < m.sizeBytes + 200_000_000L) return@go FindState.NoSpace(m.sizeBytes + 200_000_000L, free)
            val input = context.contentResolver.openInputStream(uri) ?: return@go FindState.Failed("Couldn't open that file.")
            val ok = install(ai, m, input) { p -> state = FindState.Searching("Copying and checking ${m.label}…", p) }
            if (ok) FindState.Found(m, "the file you picked") else FindState.Failed("That file didn't match the official checksum, so it wasn't used.")
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Auto find (temporary)", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
        when (val s = state) {
            FindState.Idle -> Text("Looks for a supported model already in the app's folder, or one you pick. Otherwise it checks this phone and suggests one.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            is FindState.Searching -> {
                Text(s.what, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                if (s.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = TsuyokuColors.Lime)
                else LinearProgressIndicator(progress = { s.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = TsuyokuColors.Lime)
            }
            is FindState.Found -> Text("Found ${s.model.label} in ${s.where}. It passed its checksum and is ready.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Lime)
            is FindState.NotFound -> Text(s.suggestion, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
            is FindState.Failed -> Text(s.reason, style = MaterialTheme.typography.bodyMedium, color = com.tsuyoku.ui.components.RefreshFailed)
            is FindState.NoSpace -> Text("Not enough space: needs ${LocalModel.sizeText(s.needed)}, ${LocalModel.sizeText(s.free)} free.", style = MaterialTheme.typography.bodyMedium, color = com.tsuyoku.ui.components.RefreshFailed)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state is FindState.Searching) SecondaryButton("Cancel", onClick = { job?.cancel(); state = FindState.Idle }, height = 44.dp)
            else {
                SecondaryButton(if (state is FindState.Idle) "Auto find" else "Retry", onClick = {
                    state = FindState.Searching("Searching the app's folder…", null)
                    go { searchAppFolders(context, ai) { state = it } ?: FindState.NotFound(suggestion(ai)) }
                }, height = 44.dp)
                SecondaryButton("Pick a file", onClick = { picker.launch(arrayOf("*/*")) }, height = 44.dp)
            }
        }
    }
}

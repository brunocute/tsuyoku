package com.tsuyoku.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.genai.common.FeatureStatus
import com.tsuyoku.appContainer
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings > AI coach: status of Gemini Nano, importing a Gemma file, and removing it. */
@Composable
fun AiCoachSettings() {
    val context = LocalContext.current
    val ai = context.appContainer.ai
    val scope = rememberCoroutineScope()
    var nano by remember { mutableIntStateOf(-1) }
    var hasGemma by remember { mutableStateOf(ai.gemmaFile.exists()) }
    var busy by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { nano = ai.nanoStatus() }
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
            hasGemma = ai.gemmaFile.exists(); busy = if (ok) null else "Couldn't copy that file."
        }
    }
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
        if (nano != FeatureStatus.AVAILABLE) {
            Text(
                if (hasGemma) "Gemma: imported, and in use." else "Gemma: not added. Download a Gemma .task file (for example Gemma 3 1B from Hugging Face, after accepting Google's licence), then import it here. About 0.5 GB.",
                style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(if (hasGemma) "Replace Gemma file" else "Import Gemma file", onClick = { picker.launch(arrayOf("*/*")) }, height = 44.dp)
                if (hasGemma) SecondaryButton("Remove", onClick = { ai.removeGemma(); hasGemma = false }, height = 44.dp)
            }
        }
        busy?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime) }
    }
}

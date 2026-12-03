package com.tsuyoku.exercise

import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.theme.TsuyokuColors
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.clip
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Plays back a recorded set from app-private storage. */
@Composable
fun ReplayScreen(sessionId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val log by context.appContainer.workouts.log.collectAsStateWithLifecycle()
    val session = log.sessions.firstOrNull { it.id == sessionId }
    val file = session?.recording?.let { RecordingFiles.file(context, it) }

    ScreenScaffold(title = "Set video", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            if (session == null || file == null || !file.exists()) {
                GlassCard {
                    Text("This video isn't on the phone any more.", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                    Text("It may have been deleted with its set.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Muted)
                }
                return@Column
            }
            val format = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
            Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
                Text("${session.reps}", style = MaterialTheme.typography.displaySmall, color = TsuyokuColors.White)
                Column(Modifier.padding(start = 12.dp, bottom = 4.dp)) {
                    Text(if (session.reps == 1) session.type.singular else session.type.label.lowercase(), style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                    Text(
                        Instant.ofEpochMilli(session.startedAtMs).atZone(ZoneId.systemDefault()).format(format),
                        style = MaterialTheme.typography.bodySmall,
                        color = TsuyokuColors.White.copy(alpha = 0.8f),
                    )
                }
            }
            Box(Modifier.fillMaxSize().clip(Corners.Card).background(TsuyokuColors.Ink), contentAlignment = Alignment.Center) {
                val videoView = remember {
                    VideoView(context).apply {
                        val controls = MediaController(context)
                        controls.setAnchorView(this)
                        setMediaController(controls)
                        setVideoPath(file.absolutePath)
                        setOnPreparedListener { player ->
                            player.isLooping = true
                            start()
                        }
                    }
                }
                DisposableEffect(videoView) { onDispose { videoView.stopPlayback() } }
                AndroidView(factory = { videoView })
            }
        }
    }
}

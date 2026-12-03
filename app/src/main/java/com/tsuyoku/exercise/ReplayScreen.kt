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

    ScreenScaffold(title = "Replay", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (session == null || file == null || !file.exists()) {
                Text(
                    "This recording isn't available any more.",
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            val format = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
            Text(
                "${session.reps} ${session.type.label.lowercase()} · " +
                    Instant.ofEpochMilli(session.startedAtMs).atZone(ZoneId.systemDefault()).format(format),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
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

package com.tsuyoku.exercise

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TsuHeader
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.appBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * "Test with a video": runs a video from the phone through the same pose model and counter as
 * the camera screen (at the current strictness), then shows the count, the skeleton on each
 * frame, a phase timeline with counted (lime) and rejected (red) reps, and why reps were
 * rejected. "Export pose trace" shares the landmarks so the clip can become a unit test fixture.
 * Nothing is saved to history.
 */
@Composable
fun VideoTestScreen(type: ExerciseType, onBack: () -> Unit) {
    val context = LocalContext.current
    val strictness = remember { context.appContainer.settings.value.strictness }
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var frames by remember { mutableStateOf<List<PoseFrame>>(emptyList()) }
    var steps by remember { mutableStateOf<List<PoseTrace.Step>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    val retriever = remember { MediaMetadataRetriever() }
    DisposableEffect(Unit) { onDispose { runCatching { retriever.release() } } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked -> if (picked != null) uri = picked }

    LaunchedEffect(uri) {
        val u = uri ?: return@LaunchedEffect
        frames = emptyList(); steps = emptyList(); error = null; progress = 0f; index = 0
        val result = withContext(Dispatchers.Default) {
            runCatching { analyse(context, retriever, u) { progress = it } }
        }
        result.onSuccess { list ->
            frames = list
            steps = PoseTrace.replay(list, trackerFor(type, strictness))
            if (list.isEmpty()) error = "No frames could be read from this video."
        }.onFailure { error = "Couldn't read this video: ${it.message}" }
    }
    LaunchedEffect(index, frames) {
        val f = frames.getOrNull(index) ?: return@LaunchedEffect
        shown = withContext(Dispatchers.IO) { frameAt(retriever, f.timestampMs) }
    }

    Column(
        Modifier.fillMaxSize().appBackground().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TsuHeader("Test with a video", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "${type.label}, counted at ${strictness.label}. Pick a video of a set; it's analysed on this phone and nothing is saved to your history.",
                style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White,
            )
            PrimaryButton(if (uri == null) "Pick a video" else "Pick another video", onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            })
            error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFFB4A8)) }
            if (uri != null && steps.isEmpty() && error == null) {
                Text("Analysing… ${(progress * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                LinearProgressIndicator(progress = { progress }, color = TsuyokuColors.Lime, trackColor = TsuyokuColors.Track, modifier = Modifier.fillMaxWidth())
            }
            if (steps.isNotEmpty()) {
                val step = steps[index.coerceIn(steps.indices)]
                val frame = frames[index.coerceIn(frames.indices)]
                GlassCard(spacing = 4.dp) {
                    Text("${steps.last().count}", style = MaterialTheme.typography.displayLarge, color = TsuyokuColors.White)
                    Text("${type.amount(steps.last().count)} counted in ${formatSeconds(steps.last().timestampMs)}", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                }
                Box(Modifier.fillMaxWidth().heightIn(max = 420.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Box(Modifier.aspectRatio(frame.imageWidth.toFloat() / frame.imageHeight, matchHeightConstraintsFirst = true).clip(Corners.Card).background(Color.Black)) {
                    shown?.let { Image(it.asImageBitmap(), contentDescription = "Video frame", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
                    Skeleton(frame, step.tone.color, Modifier.fillMaxSize())
                    Text(
                        "${formatSeconds(step.timestampMs)}  ${step.phaseLabel}  ${step.count}",
                        style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Ink,
                        modifier = Modifier.padding(8.dp).background(TsuyokuColors.Lime, Corners.Chip).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                }
                Slider(
                    value = index.toFloat(), onValueChange = { index = it.roundToInt() }, valueRange = 0f..(steps.size - 1).coerceAtLeast(1).toFloat(),
                    colors = SliderDefaults.colors(thumbColor = TsuyokuColors.Lime, activeTrackColor = TsuyokuColors.Lime, inactiveTrackColor = TsuyokuColors.Track),
                )
                Timeline(steps, index, Modifier.fillMaxWidth().height(28.dp))
                Text("Green = start position, orange = target, yellow = in between. Lime ticks: counted. Red ticks: rejected.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                val events = steps.mapIndexedNotNull { i, s -> s.event?.let { i to it } }
                GlassCard(spacing = 6.dp) {
                    Text("What happened", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                    if (events.isEmpty()) Text("No reps started.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                    events.forEach { (i, e) ->
                        val text = when (e) {
                            is TrackerEvent.Counted -> e.message
                            is TrackerEvent.Feedback -> e.message
                        }
                        Text("${formatSeconds(steps[i].timestampMs)}  $text", style = MaterialTheme.typography.bodySmall,
                            color = if (e is TrackerEvent.Counted) TsuyokuColors.Lime else if ((e as TrackerEvent.Feedback).rejected) Color(0xFFFFB4A8) else TsuyokuColors.White)
                    }
                }
                SecondaryButton("Export pose trace", onClick = { scope.launch { exportTrace(context, type, frames) } }, modifier = Modifier.fillMaxWidth(), height = 48.dp)
            }
        }
    }
}

/** Decodes frames at 15 per second (scaled to 480 px wide) and runs pose detection on each. */
private suspend fun analyse(context: Context, retriever: MediaMetadataRetriever, uri: Uri, onProgress: (Float) -> Unit): List<PoseFrame> {
    retriever.setDataSource(context, uri)
    val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    val detector = PoseDetection.getClient(AccuratePoseDetectorOptions.Builder().setDetectorMode(AccuratePoseDetectorOptions.STREAM_MODE).build())
    val out = ArrayList<PoseFrame>()
    try {
        var t = 0L
        while (t <= durationMs && kotlinx.coroutines.currentCoroutineContext().isActive) {
            val bmp = frameAt(retriever, t)
            if (bmp != null) {
                val pose = Tasks.await(detector.process(InputImage.fromBitmap(bmp, 0)))
                val points = pose.allPoseLandmarks.associate { lm -> lm.landmarkType to Keypoint(lm.position.x, lm.position.y, lm.inFrameLikelihood, lm.position3D.z) }
                out += PoseFrame(bmp.width, bmp.height, points, t, PoseModel.ACCURATE, null)
            }
            onProgress(if (durationMs > 0) t.toFloat() / durationMs else 1f)
            t += FRAME_STEP_MS
        }
    } finally {
        detector.close()
    }
    return out
}

private const val FRAME_STEP_MS = 66L

private fun frameAt(retriever: MediaMetadataRetriever, ms: Long): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 27) {
        val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 480
        val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 640
        val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val (vw, vh) = if (rot == 90 || rot == 270) h to w else w to h
        val tw = minOf(480, vw)
        retriever.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, tw, (tw * vh / vw.toFloat()).toInt())
    } else retriever.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
}.getOrNull()

private val Bones = listOf(
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER, PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_ELBOW, PoseLandmark.LEFT_ELBOW to PoseLandmark.LEFT_WRIST,
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_ELBOW, PoseLandmark.RIGHT_ELBOW to PoseLandmark.RIGHT_WRIST,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_HIP to PoseLandmark.LEFT_KNEE, PoseLandmark.LEFT_KNEE to PoseLandmark.LEFT_ANKLE,
    PoseLandmark.RIGHT_HIP to PoseLandmark.RIGHT_KNEE, PoseLandmark.RIGHT_KNEE to PoseLandmark.RIGHT_ANKLE,
)

@Composable
private fun Skeleton(frame: PoseFrame, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val sx = size.width / frame.imageWidth
        val sy = size.height / frame.imageHeight
        fun at(k: Keypoint) = Offset(k.x * sx, k.y * sy)
        for ((a, b) in Bones) {
            val ka = frame.keypoints[a]?.takeIf { it.likelihood >= 0.5f } ?: continue
            val kb = frame.keypoints[b]?.takeIf { it.likelihood >= 0.5f } ?: continue
            drawLine(color, at(ka), at(kb), strokeWidth = 4.dp.toPx())
        }
        frame.keypoints.values.filter { it.likelihood >= 0.5f }.forEach { drawCircle(Color.White, 3.dp.toPx(), at(it)) }
    }
}

@Composable
private fun Timeline(steps: List<PoseTrace.Step>, index: Int, modifier: Modifier) {
    Canvas(modifier.clip(Corners.Bar)) {
        val w = size.width / steps.size
        steps.forEachIndexed { i, s -> drawRect(s.tone.color.copy(alpha = 0.75f), Offset(i * w, 0f), androidx.compose.ui.geometry.Size(w + 0.5f, size.height)) }
        steps.forEachIndexed { i, s ->
            val e = s.event ?: return@forEachIndexed
            val c = if (e is TrackerEvent.Counted) TsuyokuColors.Lime else if ((e as TrackerEvent.Feedback).rejected) Color(0xFFFF5A4E) else return@forEachIndexed
            drawRect(c, Offset(i * w - 2f, 0f), androidx.compose.ui.geometry.Size(4f, size.height))
        }
        drawRect(Color.White, Offset(index * w - 1.5f, 0f), androidx.compose.ui.geometry.Size(3f, size.height))
    }
}

private fun formatSeconds(ms: Long) = "%d:%04.1f".format(ms / 60_000, (ms % 60_000) / 1000.0)

private suspend fun exportTrace(context: Context, type: ExerciseType, frames: List<PoseFrame>) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "posetraces").apply { mkdirs() }
        File(dir, "${type.name.lowercase()}-${System.currentTimeMillis()}.csv").apply {
            writeText(PoseTrace.HEADER + "\n" + frames.joinToString("\n") { PoseTrace.line(it) } + "\n")
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "Tsuyoku pose trace (${type.label})").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Export pose trace"))
}

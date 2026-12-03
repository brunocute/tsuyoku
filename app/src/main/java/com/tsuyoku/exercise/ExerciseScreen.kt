package com.tsuyoku.exercise

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.camera.view.TransformExperimental
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tsuyoku.data.ExerciseType

/** Camera rep counter for any [ExerciseType]: asks for camera permission, then counts. */
@Composable
fun ExerciseRoute(type: ExerciseType, onBack: () -> Unit) {
    val viewModel: ExerciseViewModel = viewModel(key = "exercise-$type", factory = ExerciseViewModel.factory(type))
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    if (granted) {
        ExerciseScreen(viewModel, onBack)
    } else {
        PermissionRequest(onRequest = { launcher.launch(Manifest.permission.CAMERA) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@androidx.annotation.OptIn(TransformExperimental::class)
@Composable
private fun ExerciseScreen(viewModel: ExerciseViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var lensFacing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    val controller = rememberExerciseCameraController(lensFacing)
    val update = state.update
    val context = LocalContext.current
    val recorder = remember(controller) { SetRecorder(context, controller) }
    var recordingSinceMs by remember { mutableStateOf<Long?>(null) }
    var recordingNotice by remember { mutableStateOf<String?>(null) }

    fun toggleRecording() {
        if (recorder.isRecording) {
            recorder.stop()
            return
        }
        when (val outcome = recorder.start(state.type) { finished ->
            recordingSinceMs = null
            recordingNotice = null
            when (finished) {
                is SetRecorder.Finished.Saved -> viewModel.onRecordingSaved(finished.fileName)
                is SetRecorder.Finished.Failed -> viewModel.onRecordingMessage(finished.message)
            }
        }) {
            is SetRecorder.StartOutcome.Started -> {
                recordingSinceMs = System.currentTimeMillis()
                viewModel.onRecordingStarted()
                recordingNotice = if (outcome.tracking) null
                else "This phone can't record and count at once. Recording only; counting is paused."
            }
            is SetRecorder.StartOutcome.Unsupported -> viewModel.onRecordingMessage(outcome.message)
        }
    }

    // Some cameras accept the combination but stop delivering analysis frames: tell the user.
    LaunchedEffect(recordingSinceMs) {
        val since = recordingSinceMs ?: return@LaunchedEffect
        val before = viewModel.framesReceived()
        kotlinx.coroutines.delay(3_000)
        if (recordingSinceMs == since && recordingNotice == null && viewModel.framesReceived() == before) {
            recordingNotice = "Counting paused while recording on this phone. The video is still being saved."
        }
    }
    DisposableEffect(recorder) { onDispose { recorder.stop() } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CameraPreview(
            controller = controller,
            lensFacing = lensFacing,
            analyzer = viewModel.analyzer,
            analyzerExecutor = viewModel.analysisExecutor,
            onLensUnavailable = { lensFacing = it },
            onPreviewView = { previewView = it },
            modifier = Modifier.fillMaxSize(),
        )
        SkeletonOverlay(
            frame = state.frame,
            highlight = update?.highlight,
            mirrored = lensFacing == CameraSelector.LENS_FACING_FRONT,
            previewTransform = { previewView?.outputTransform },
            modifier = Modifier.fillMaxSize(),
        )

        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            Column(Modifier.align(Alignment.TopStart)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = PanelColor, contentColor = Color.White),
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    Text(
                        state.type.label,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                DebugPanel(state)
            }
            RepCount(state, Modifier.align(Alignment.TopEnd))
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                recordingSinceMs?.let { RecordingBadge(it, recordingNotice) }
                StatusBanner(state)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    FilledTonalButton(onClick = viewModel::newSet, enabled = recordingSinceMs == null) { Text("New set") }
                    Button(
                        onClick = ::toggleRecording,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (recordingSinceMs != null) Color.White else Color(0xFFEF4444),
                            contentColor = Color.Black,
                        ),
                    ) { Text(if (recordingSinceMs != null) "■ Stop rec" else "● Record") }
                    FilledTonalButton(onClick = viewModel::toggleMute) { Text(if (state.muted) "Unmute" else "Mute") }
                    FilledTonalButton(onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                            CameraSelector.LENS_FACING_BACK
                        } else {
                            CameraSelector.LENS_FACING_FRONT
                        }
                        viewModel.onCameraChanged()
                    }, enabled = recordingSinceMs == null) { Text("Flip") }
                    FilledTonalButton(onClick = viewModel::toggleModel) {
                        Text(if (state.model == PoseModel.ACCURATE) "Model: Accurate" else "Model: Fast")
                    }
                }
            }
        }
    }
}

internal val PanelShape = RoundedCornerShape(12.dp)
internal val PanelColor = Color.Black.copy(alpha = 0.55f)

@Composable
private fun RepCount(state: ExerciseUiState, modifier: Modifier = Modifier) {
    val update = state.update
    // Pop: each new rep punches the number up and springs it back, with a brief green flash.
    val scale = remember { Animatable(1f) }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(state.count) {
        if (state.count == 0) return@LaunchedEffect
        launch { flash.snapTo(1f); flash.animateTo(0f, tween(500)) }
        scale.snapTo(1.45f)
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
    }
    Column(
        modifier.background(PanelColor, PanelShape).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = state.count.toString(),
            color = lerp(Color.White, Tone.START.color, flash.value),
            modifier = Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
            fontSize = 72.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 72.sp,
        )
        Text(
            text = update?.phaseLabel ?: "READY?",
            color = (update?.phaseTone ?: Tone.NEUTRAL).color.let { if (it == Color.White) Color.LightGray else it },
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun DebugPanel(state: ExerciseUiState, modifier: Modifier = Modifier) {
    val update = state.update
    Column(modifier.width(212.dp).background(PanelColor, PanelShape).padding(10.dp)) {
        update?.gauge?.let {
            GaugeBar(it, Modifier.fillMaxWidth().height(18.dp))
            Spacer(Modifier.height(6.dp))
        }
        val lines = (update?.debugLines ?: emptyList()) + "fps ${"%.1f".format(state.fps)} ${state.model.name.lowercase()}"
        for (line in lines) {
            Text(line, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun GaugeBar(gauge: Gauge, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        fun xFor(v: Double) = (v / gauge.max).coerceIn(0.0, 1.0).toFloat() * size.width
        val radius = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = radius)
        gauge.value?.let { drawRoundRect(gauge.tone.color, size = Size(xFor(it), size.height), cornerRadius = radius) }
        for (marker in gauge.markers) {
            val x = xFor(marker)
            drawLine(Color.Black, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
        }
        gauge.raw?.let {
            val x = xFor(it)
            drawLine(Color.White, Offset(x, -2.dp.toPx()), Offset(x, size.height + 2.dp.toPx()), strokeWidth = 2.dp.toPx())
        }
    }
}

@Composable
private fun RecordingBadge(sinceMs: Long, notice: String?) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sinceMs) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(500)
        }
    }
    Column(
        Modifier.padding(bottom = 8.dp).background(Color(0xCCB91C1C), PanelShape).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("● REC ${com.tsuyoku.ui.components.formatDuration(now - sinceMs)}", color = Color.White, fontWeight = FontWeight.Bold)
        notice?.let { Text(it, color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center) }
        Text("Saved only on this phone", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
    }
}

@Composable
private fun StatusBanner(state: ExerciseUiState) {
    Column(
        Modifier.background(PanelColor, PanelShape).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        state.betaNote?.let {
            Text(it, color = Tone.TARGET.color, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
        Text(
            state.update?.status ?: state.setupHint,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        state.lastFeedback?.let {
            Text(it, color = Color.LightGray, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PermissionRequest(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Camera access needed", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(
            "Tsuyoku watches your reps through the camera to count them. Video is processed " +
                "on this device and never sent anywhere.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) { Text("Allow camera") }
        Spacer(Modifier.height(12.dp))
        Text(
            "If the prompt doesn't appear, enable Camera for Tsuyoku in system Settings → Apps.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
}

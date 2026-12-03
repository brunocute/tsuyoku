package com.tsuyoku.exercise

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.camera.view.TransformExperimental
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.formatDuration
import com.tsuyoku.ui.components.pressScale
import kotlinx.coroutines.launch

/** Camera rep counter for any [ExerciseType]: asks for camera permission, then counts. */
@Composable
fun ExerciseRoute(type: ExerciseType, onBack: () -> Unit) {
    val viewModel: ExerciseViewModel = viewModel(key = "exercise-$type", factory = ExerciseViewModel.factory(type))
    val context = LocalContext.current
    fun hasCamera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasCamera()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // After a refusal Android may stop showing the prompt at all; then only Settings can help.
    var blocked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        blocked = !ok && context.findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }

    // Camera access can be granted in Settings while this screen waits in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasCamera() }

    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    if (granted) {
        ExerciseScreen(viewModel, onBack)
    } else {
        PermissionRequest(
            title = type.label,
            blocked = blocked,
            onBack = onBack,
            onRequest = {
                if (blocked) {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                } else {
                    launcher.launch(Manifest.permission.CAMERA)
                }
            },
        )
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
    val view = LocalView.current
    val recorder = remember(controller) { SetRecorder(context, controller) }
    var recordingSinceMs by remember { mutableStateOf<Long?>(null) }
    var recordingNotice by remember { mutableStateOf<String?>(null) }

    // Pop and shake are driven by one-off signals, so they play once per rep and never replay
    // when the screen is recreated (rotation) with a count already on it.
    val pop = remember { Animatable(1f) }
    val flash = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(viewModel) {
        viewModel.signals.collect { signal ->
            when (signal) {
                is CounterSignal.Rep -> {
                    // No vibration here: the phone is lying on the floor, and a buzz would shake the camera.
                    launch { flash.snapTo(1f); flash.animateTo(0f, tween(650)) }
                    launch {
                        pop.snapTo(1.18f)
                        pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
                CounterSignal.NotCounted -> launch {
                    shake.animateTo(0f, keyframes {
                        durationMillis = 420
                        -14f at 60
                        12f at 140
                        -8f at 220
                        5f at 300
                        0f at 420
                    })
                }
                is CounterSignal.Saved -> if (signal.reps > 0) Haptics.confirm(view)
            }
        }
    }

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
                is SetRecorder.Finished.Failed -> viewModel.onRecordingFailed(finished.message)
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
            RepDial(
                state = state,
                pop = pop.value,
                flash = flash.value,
                shakeX = shake.value,
                modifier = Modifier.align(Alignment.TopEnd),
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                recordingSinceMs?.let { RecordingBadge(it, recordingNotice) }
                StatusBanner(state)
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PillButton("New set", enabled = recordingSinceMs == null) {
                        Haptics.tick(view)
                        viewModel.newSet()
                    }
                    PillButton(
                        if (recordingSinceMs != null) "Stop recording" else "Record",
                        container = if (recordingSinceMs != null) Color.White else RecordRed,
                        content = if (recordingSinceMs != null) Color.Black else Color.White,
                        dot = recordingSinceMs == null,
                    ) {
                        Haptics.tick(view)
                        toggleRecording()
                    }
                    PillButton(if (state.muted) "Unmute" else "Mute") {
                        Haptics.tick(view)
                        viewModel.toggleMute()
                    }
                    PillButton("Flip", enabled = recordingSinceMs == null) {
                        Haptics.tick(view)
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                            CameraSelector.LENS_FACING_BACK
                        } else {
                            CameraSelector.LENS_FACING_FRONT
                        }
                        viewModel.onCameraChanged()
                    }
                    PillButton(if (state.model == PoseModel.ACCURATE) "Accurate model" else "Fast model") {
                        Haptics.tick(view)
                        viewModel.toggleModel()
                    }
                }
            }
        }
    }
}

internal val PanelShape = RoundedCornerShape(14.dp)
internal val PanelColor = Color.Black.copy(alpha = 0.55f)
private val RecordRed = Color(0xFFE5484D)

/** A translucent pill over the camera that dips when pressed and springs back. */
@Composable
private fun PillButton(
    label: String,
    enabled: Boolean = true,
    container: Color = PanelColor,
    content: Color = Color.White,
    dot: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = PanelColor.copy(alpha = 0.3f),
            disabledContentColor = Color.White.copy(alpha = 0.4f),
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        modifier = Modifier.height(46.dp).pressScale(interaction),
    ) {
        if (dot) {
            Box(Modifier.size(9.dp).background(Color.White, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * The count, inside a ring that fills as you lower yourself: empty at the top of the rep,
 * full at counting depth. A counted rep flashes the ring and springs the number up; a rep that
 * wasn't deep enough shakes the dial.
 */
@Composable
private fun RepDial(state: ExerciseUiState, pop: Float, flash: Float, shakeX: Float, modifier: Modifier = Modifier) {
    val update = state.update
    val depth = depthFraction(update?.gauge)
    val ring by animateFloatAsState(
        targetValue = depth,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "depth",
    )
    val tone = update?.gauge?.tone ?: Tone.NEUTRAL
    val ringColor = lerp(if (tone == Tone.NEUTRAL) Color.White.copy(alpha = 0.7f) else tone.color, Tone.START.color, flash)
    val shownRing = maxOf(ring, flash)

    Box(
        modifier
            .graphicsLayer { translationX = shakeX * density }
            .size(156.dp)
            .background(PanelColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(156.dp).padding(8.dp)) {
            val w = 7.dp.toPx()
            val inset = w / 2
            val arc = Size(size.width - w, size.height - w)
            drawArc(Color.White.copy(alpha = 0.16f), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
            if (shownRing > 0.001f) {
                drawArc(ringColor, -90f, 360f * shownRing, false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                targetState = state.count,
                transitionSpec = {
                    if (targetState > initialState) {
                        (slideInVertically(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)) { it / 2 } + fadeIn(tween(160))) togetherWith
                            (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(160)))
                    } else {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                    }.using(SizeTransform(clip = false))
                },
                label = "count",
            ) { count ->
                Text(
                    text = count.toString(),
                    color = lerp(Color.White, Tone.START.color, flash),
                    style = MaterialTheme.typography.displayLarge,
                    modifier = Modifier.graphicsLayer { scaleX = pop; scaleY = pop },
                )
            }
            Text(
                text = update?.phaseLabel?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Ready?",
                color = (update?.phaseTone ?: Tone.NEUTRAL).color.let { if (it == Color.White) Color.LightGray else it },
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** 0 at the top threshold, 1 at the depth threshold, from the tracker's gauge. */
private fun depthFraction(gauge: Gauge?): Float {
    val value = gauge?.value ?: return 0f
    if (gauge.markers.size < 2) return 0f
    val bottom = gauge.markers.min()
    val top = gauge.markers.max()
    if (top <= bottom) return 0f
    return ((top - value) / (top - bottom)).toFloat().coerceIn(0f, 1f)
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
        Modifier.padding(bottom = 8.dp).background(RecordRed.copy(alpha = 0.85f), PanelShape).padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Recording ${formatDuration(now - sinceMs)}", color = Color.White, fontWeight = FontWeight.Bold)
        notice?.let { Text(it, color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center) }
        Text("Saved only on this phone", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
    }
}

@Composable
private fun StatusBanner(state: ExerciseUiState) {
    Column(
        Modifier.background(PanelColor, PanelShape).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        state.betaNote?.let {
            Text(it, color = Tone.TARGET.color, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
        AnimatedContent(
            targetState = state.update?.status ?: state.setupHint,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "status",
        ) { status ->
            Text(status, color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        state.lastFeedback?.let {
            Text(it, color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PermissionRequest(title: String, blocked: Boolean, onBack: () -> Unit, onRequest: () -> Unit) {
    ScreenScaffold(title = title, onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Camera access needed", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Tsuyoku watches your reps through the camera to count them. Video is processed " +
                    "on this phone and never sent anywhere.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val interaction = remember { MutableInteractionSource() }
            Button(
                onClick = onRequest,
                interactionSource = interaction,
                modifier = Modifier.fillMaxWidth().height(56.dp).pressScale(interaction, 0.96f),
            ) { Text(if (blocked) "Open Settings" else "Allow camera", style = MaterialTheme.typography.titleMedium) }
            if (blocked) {
                Text(
                    "Android won't ask again. In Settings, open Permissions, then Camera, and choose Allow.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

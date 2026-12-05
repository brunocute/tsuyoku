package com.tsuyoku.exercise

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.InkCard
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.LogoMark
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.theme.TsuyokuColors
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.formatDuration
import com.tsuyoku.ui.components.pressScale
import kotlinx.coroutines.launch

/** Camera rep counter for any [ExerciseType]: asks for camera permission, then counts. */
@Composable
fun ExerciseRoute(type: ExerciseType, onBack: () -> Unit, onVideoTest: (() -> Unit)? = null, auto: Boolean = false, preset: SetPlan? = null) {
    val viewModel: ExerciseViewModel = viewModel(key = "exercise-$type-$auto", factory = ExerciseViewModel.factory(type, auto))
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

    // The redesigned screen (item 15); the old one stays behind the hidden debug switch for Record.
    var classic by rememberSaveable { mutableStateOf(false) }
    if (granted) {
        if (auto || classic) ExerciseScreen(viewModel, onBack, onVideoTest)
        else CameraWorkoutScreen(viewModel, onBack, onVideoTest, onClassic = { classic = true }, preset = preset)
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
private fun ExerciseScreen(viewModel: ExerciseViewModel, onBack: () -> Unit, onVideoTest: (() -> Unit)?) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var lensFacing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    val controller = rememberExerciseCameraController(lensFacing)
    val update = state.update
    val context = LocalContext.current
    val view = LocalView.current
    val log by context.appContainer.workouts.log.collectAsStateWithLifecycle()
    val setsToday = log.sessions.count { it.type == viewModel.type && WorkoutStats.localDate(it.startedAtMs) == java.time.LocalDate.now() && it.reps > 0 }
    val bestSet = WorkoutStats.bestSet(log.sessions, viewModel.type, com.tsuyoku.data.RepDepths.keyFor(viewModel.type, context.appContainer.settings.value))
    val recorder = remember(controller) { SetRecorder(context, controller) }
    var recordingSinceMs by remember { mutableStateOf<Long?>(null) }
    var recordingNotice by remember { mutableStateOf<String?>(null) }

    // Pop and shake are driven by one-off signals, so they play once per rep and never replay
    // when the screen is recreated (rotation) with a count already on it.
    val pop = remember { Animatable(1f) }
    val flash = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    val ready = remember { Animatable(0f) }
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
                CounterSignal.Ready -> {
                    if (!state.muted) ReadyChime.play()
                    launch { ready.snapTo(1f); ready.animateTo(0f, tween(1100)) }
                }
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
        // Setup step: the start pose's outline until it has been held, then "Ready".
        StartGuide(
            type = state.type,
            progress = if (update == null) 0f else update.startProgress,
            mirrored = lensFacing == CameraSelector.LENS_FACING_FRONT,
            modifier = Modifier.safeDrawingPadding(),
        )
        ReadyFlash(ready.value)

        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            Column(Modifier.align(Alignment.TopStart)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = PanelColor, contentColor = Color.White),
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    Spacer(Modifier.width(10.dp))
                    LogoMark()
                }
                Spacer(Modifier.height(8.dp))
                DebugPanel(state)
            }
            Column(
                Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                recordingSinceMs?.let { RecordingBadge(it, recordingNotice) }
                CounterCard(
                    onChooseExercise = viewModel::chooseExercise,
                    state = state,
                    setNumber = setsToday + 1,
                    bestSet = bestSet,
                    pop = pop.value,
                    flash = flash.value,
                    shakeX = shake.value,
                ) {
                    SecondaryButton("New set", onClick = { Haptics.tap(view); viewModel.newSet() }, enabled = recordingSinceMs == null, height = 46.dp)
                    SecondaryButton(
                        if (recordingSinceMs != null) "Stop recording" else "Record",
                        onClick = { Haptics.tap(view); toggleRecording() },
                        container = if (recordingSinceMs != null) Color.White else RecordRed,
                        content = if (recordingSinceMs != null) TsuyokuColors.Ink else Color.White,
                        height = 46.dp,
                        leading = if (recordingSinceMs == null) {
                            { Box(Modifier.size(9.dp).background(Color.White, CircleShape)) }
                        } else null,
                    )
                    SecondaryButton(if (state.muted) "Unmute" else "Mute", onClick = { Haptics.tap(view); viewModel.toggleMute() }, height = 46.dp)
                    SecondaryButton("Flip", enabled = recordingSinceMs == null, height = 46.dp, onClick = {
                        Haptics.tap(view)
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                            CameraSelector.LENS_FACING_BACK
                        } else {
                            CameraSelector.LENS_FACING_FRONT
                        }
                        viewModel.onCameraChanged()
                    })
                    SecondaryButton(
                        if (state.model == PoseModel.ACCURATE) "Accurate model" else "Fast model",
                        onClick = { Haptics.tap(view); viewModel.toggleModel() },
                        height = 46.dp,
                    )
                    onVideoTest?.let { SecondaryButton("Test with a video", onClick = it, enabled = recordingSinceMs == null, height = 46.dp) }
                }
            }
        }
    }
}

internal val PanelShape = RoundedCornerShape(14.dp)
internal val PanelColor = Color.Black.copy(alpha = 0.55f)
private val RecordRed = Color(0xFFE5484D)

/**
 * The ink card over the camera: a huge rolling rep count (pops on a counted rep, shakes on one
 * that wasn't deep enough), set info, a depth bar that fills as you go down, the guidance line
 * and squarish buttons.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CounterCard(
    state: ExerciseUiState,
    setNumber: Int,
    bestSet: Int,
    pop: Float,
    flash: Float,
    shakeX: Float,
    onChooseExercise: (ExerciseType) -> Unit = {},
    buttons: @Composable () -> Unit,
) {
    val update = state.update
    val depth by animateFloatAsState(
        targetValue = depthFraction(update?.gauge),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "depth",
    )
    val tone = update?.gauge?.tone ?: Tone.NEUTRAL
    val barColor = lerp(if (tone == Tone.NEUTRAL) TsuyokuColors.White else tone.color, Tone.START.color, flash)
    InkCard(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RollingNumber(
                text = state.count.toString(),
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 96.sp, lineHeight = 96.sp),
                color = lerp(TsuyokuColors.White, Tone.START.color, flash),
                modifier = Modifier.graphicsLayer {
                    translationX = shakeX * density
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    scaleX = pop
                    scaleY = pop
                },
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = update?.phaseLabel?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Ready?",
                    color = (update?.phaseTone ?: Tone.NEUTRAL).color.let { if (it == Color.White) TsuyokuColors.Muted else it },
                    style = MaterialTheme.typography.titleSmall,
                )
                if (state.auto) {
                    var picking by remember { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.detected?.label ?: "Detecting…", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                        Spacer(Modifier.width(8.dp))
                        Text("Change", style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Lime,
                            modifier = Modifier.heightIn(min = 32.dp).clickable(role = Role.Button) { picking = true }.padding(horizontal = 6.dp, vertical = 6.dp))
                    }
                    if (picking) com.tsuyoku.ui.components.TsuDialog(title = "Which exercise?", onDismiss = { picking = false }, confirmText = "Cancel") {
                        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExerciseType.entries.filter { it.camera }.forEach { t ->
                                com.tsuyoku.ui.components.SecondaryButton(t.pickerLabel, onClick = { onChooseExercise(t); picking = false }, modifier = Modifier.fillMaxWidth(), height = 44.dp)
                            }
                        }
                    }
                } else Text("${state.type.label} · set $setNumber", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                if (bestSet > 0) Text("Best set $bestSet", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                Text(
                    "${state.strictness.label} counting",
                    style = MaterialTheme.typography.labelSmall,
                    color = TsuyokuColors.Ink,
                    modifier = Modifier.padding(top = 2.dp).background(if (state.strictness == com.tsuyoku.data.Strictness.STANDARD) TsuyokuColors.White else TsuyokuColors.Lime, Corners.Chip)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                        .semantics { contentDescription = "Counting strictness: ${state.strictness.label}. Change it in Settings." },
                )
                state.betaNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Tone.TARGET.color) }
            }
        }
        // Depth: empty at the top of a rep, full at counting depth.
        Box(Modifier.fillMaxWidth().height(8.dp).clip(Corners.Bar).background(TsuyokuColors.Track)) {
            val shown = maxOf(depth, flash)
            if (shown > 0.001f) Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(Corners.Bar).background(barColor))
        }
        AnimatedContent(
            targetState = update?.status ?: state.setupHint,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "status",
        ) { status -> Text(status, color = TsuyokuColors.White, style = MaterialTheme.typography.titleMedium) }
        state.lastFeedback?.let { Text(it, color = TsuyokuColors.Muted, style = MaterialTheme.typography.bodySmall) }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { buttons() }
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
internal fun DebugPanel(state: ExerciseUiState, modifier: Modifier = Modifier) {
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
private fun PermissionRequest(title: String, blocked: Boolean, onBack: () -> Unit, onRequest: () -> Unit) {
    ScreenScaffold(title = title, onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
            GlassCard(spacing = 12.dp) {
                Text("Camera access needed", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
                Text(
                    "Tsuyoku watches your reps through the camera to count them. Video is processed " +
                        "on this phone and never sent anywhere.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TsuyokuColors.Muted,
                )
                PrimaryButton(if (blocked) "Open Settings" else "Allow camera", onClick = onRequest, modifier = Modifier.padding(top = 8.dp))
                if (blocked) {
                    Text(
                        "Android won't ask again. In Settings, open Permissions, then Camera, and choose Allow.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TsuyokuColors.Muted,
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

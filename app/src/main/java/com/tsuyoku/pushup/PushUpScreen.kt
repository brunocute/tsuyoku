package com.tsuyoku.pushup

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.view.TransformExperimental
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.concurrent.Executor
import kotlin.math.roundToInt

@Composable
fun PushUpRoute(onBack: () -> Unit, viewModel: PushUpViewModel = viewModel()) {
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
        PushUpScreen(viewModel, onBack)
    } else {
        PermissionRequest(onRequest = { launcher.launch(Manifest.permission.CAMERA) })
    }
}

@androidx.annotation.OptIn(TransformExperimental::class)
@Composable
private fun PushUpScreen(viewModel: PushUpViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var lensFacing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CameraPreview(
            lensFacing = lensFacing,
            analyzer = viewModel.analyzer,
            analyzerExecutor = viewModel.analysisExecutor,
            onLensUnavailable = { lensFacing = it },
            onPreviewView = { previewView = it },
            modifier = Modifier.fillMaxSize(),
        )
        SkeletonOverlay(
            frame = state.frame,
            activeSide = state.side,
            angleDeg = state.smoothedAngleDeg,
            upThresholdDeg = state.upThresholdDeg,
            downThresholdDeg = state.downThresholdDeg,
            mirrored = lensFacing == CameraSelector.LENS_FACING_FRONT,
            previewTransform = { previewView?.outputTransform },
            modifier = Modifier.fillMaxSize(),
        )

        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            DebugPanel(state, Modifier.align(Alignment.TopStart))
            RepCount(state, Modifier.align(Alignment.TopEnd))
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StatusBanner(state)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = viewModel::newSet) { Text("New set") }
                    FilledTonalButton(onClick = viewModel::toggleMute) { Text(if (state.muted) "Unmute" else "Mute") }
                    FilledTonalButton(onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                            CameraSelector.LENS_FACING_BACK
                        } else {
                            CameraSelector.LENS_FACING_FRONT
                        }
                        viewModel.onCameraChanged()
                    }) { Text("Flip") }
                    FilledTonalButton(onClick = viewModel::toggleModel) {
                        Text(if (state.model == PoseModel.ACCURATE) "Model: Accurate" else "Model: Fast")
                    }
                }
            }
        }
    }
}

/**
 * Camera preview driven by a [LifecycleCameraController]. The controller handles binding,
 * display rotation and front-camera mirroring. Preview and analysis both use 4:3 so the
 * skeleton overlay lines up with what's on screen.
 */
@Composable
private fun CameraPreview(
    lensFacing: Int,
    analyzer: ImageAnalysis.Analyzer,
    analyzerExecutor: Executor,
    onLensUnavailable: (fallback: Int) -> Unit,
    onPreviewView: (PreviewView) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            val fourByThree = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
            previewResolutionSelector = fourByThree
            // Default analysis is 640x480, which loses people standing a couple of metres away.
            imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(
                    ResolutionStrategy(android.util.Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                )
                .build()
            // Start on the requested lens so the default (back) camera isn't opened first.
            cameraSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        }
    }

    LaunchedEffect(controller, lensFacing) {
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        controller.initializationFuture.addListener({
            if (controller.hasCamera(selector)) {
                controller.cameraSelector = selector
            } else {
                Log.w("CameraPreview", "No camera with lens facing $lensFacing")
                val other = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                    CameraSelector.LENS_FACING_BACK
                } else {
                    CameraSelector.LENS_FACING_FRONT
                }
                if (controller.hasCamera(CameraSelector.Builder().requireLensFacing(other).build())) {
                    onLensUnavailable(other)
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(controller, lifecycleOwner, analyzer) {
        controller.setImageAnalysisAnalyzer(analyzerExecutor, analyzer)
        controller.bindToLifecycle(lifecycleOwner)
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                keepScreenOn = true
                this.controller = controller
            }.also(onPreviewView)
        },
    )
}

private val PanelShape = RoundedCornerShape(12.dp)
private val PanelColor = Color.Black.copy(alpha = 0.55f)

@Composable
private fun RepCount(state: PushUpUiState, modifier: Modifier = Modifier) {
    Column(
        modifier.background(PanelColor, PanelShape).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = state.count.toString(),
            color = Color.White,
            fontSize = 72.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 72.sp,
        )
        Text(
            text = when (state.phase) {
                RepPhase.WAITING_FOR_TOP -> "READY?"
                RepPhase.UP -> "UP"
                RepPhase.DOWN -> "DOWN"
            },
            color = when (state.phase) {
                RepPhase.WAITING_FOR_TOP -> Color.LightGray
                RepPhase.UP -> ColorTop
                RepPhase.DOWN -> ColorBottom
            },
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun DebugPanel(state: PushUpUiState, modifier: Modifier = Modifier) {
    fun deg(v: Double?) = v?.let { "${it.roundToInt()}°" } ?: "–"
    val lines = listOf(
        "angle raw   ${deg(state.rawAngleDeg)}",
        "angle smth  ${deg(state.smoothedAngleDeg)}",
        "rep bottom  ${deg(state.repBottomDeg)}",
        "up ≥ ${deg(state.upThresholdDeg)}  down ≤ ${deg(state.downThresholdDeg)}",
        "arm         ${state.side?.name?.lowercase() ?: "–"}",
        "torso tilt  ${deg(state.torsoTiltDeg)} ${
            when (state.bodyHorizontal) {
                true -> "✓"
                false -> "✗"
                null -> ""
            }
        }",
        "fps         ${"%.1f".format(state.fps)} ${state.model.name.lowercase()}",
    )
    Column(modifier.width(196.dp).background(PanelColor, PanelShape).padding(10.dp)) {
        AngleGauge(state, Modifier.fillMaxWidth().height(18.dp))
        Spacer(Modifier.height(6.dp))
        for (line in lines) {
            Text(line, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** 0–180° bar: fill = smoothed angle, white tick = raw angle, markers = thresholds. */
@Composable
private fun AngleGauge(state: PushUpUiState, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        fun xFor(deg: Double) = (deg / 180.0).coerceIn(0.0, 1.0).toFloat() * size.width
        val radius = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = radius)
        state.smoothedAngleDeg?.let {
            drawRoundRect(
                color = angleColor(it, state.upThresholdDeg, state.downThresholdDeg),
                size = Size(xFor(it), size.height),
                cornerRadius = radius,
            )
        }
        for (threshold in listOf(state.downThresholdDeg, state.upThresholdDeg)) {
            val x = xFor(threshold)
            drawLine(Color.Black, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
        }
        state.rawAngleDeg?.let {
            val x = xFor(it)
            drawLine(Color.White, Offset(x, -2.dp.toPx()), Offset(x, size.height + 2.dp.toPx()), strokeWidth = 2.dp.toPx())
        }
    }
}

@Composable
private fun StatusBanner(state: PushUpUiState) {
    Column(
        Modifier.background(PanelColor, PanelShape).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(state.status, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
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
        Text("Camera access needed", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Spacer(Modifier.height(12.dp))
        Text(
            "Tsuyoku watches your push-ups through the camera to count reps. Video is processed " +
                "on this device and never stored or sent anywhere.",
            color = Color.LightGray,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) { Text("Allow camera") }
        Spacer(Modifier.height(12.dp))
        Text(
            "If the prompt doesn't appear, enable Camera for Tsuyoku in system Settings → Apps.",
            color = Color.Gray,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
}

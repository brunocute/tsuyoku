package com.tsuyoku.exercise

import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executor

/**
 * Camera controller for the exercise screens. Preview and analysis are both 4:3 so the
 * skeleton overlay lines up with what's on screen; analysis asks for up to 1280×960 because
 * the default 640×480 loses people standing a couple of metres away.
 */
@Composable
fun rememberExerciseCameraController(initialLensFacing: Int): LifecycleCameraController {
    val context = LocalContext.current
    return remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            previewResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
            imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(
                    ResolutionStrategy(android.util.Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                )
                .build()
            // Start on the requested lens so the default (back) camera isn't opened first.
            cameraSelector = CameraSelector.Builder().requireLensFacing(initialLensFacing).build()
        }
    }
}

@Composable
fun CameraPreview(
    controller: LifecycleCameraController,
    lensFacing: Int,
    analyzer: ImageAnalysis.Analyzer,
    analyzerExecutor: Executor,
    onLensUnavailable: (fallback: Int) -> Unit,
    onPreviewView: (PreviewView) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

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

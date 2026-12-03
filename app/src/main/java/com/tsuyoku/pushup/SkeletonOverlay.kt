package com.tsuyoku.pushup

import androidx.annotation.OptIn
import androidx.camera.view.TransformExperimental
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.OutputTransform
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.pose.PoseLandmark as L
import kotlin.math.max
import kotlin.math.roundToInt

private val POSE_CONNECTIONS = listOf(
    // Face
    L.NOSE to L.LEFT_EYE_INNER, L.LEFT_EYE_INNER to L.LEFT_EYE, L.LEFT_EYE to L.LEFT_EYE_OUTER,
    L.LEFT_EYE_OUTER to L.LEFT_EAR, L.NOSE to L.RIGHT_EYE_INNER, L.RIGHT_EYE_INNER to L.RIGHT_EYE,
    L.RIGHT_EYE to L.RIGHT_EYE_OUTER, L.RIGHT_EYE_OUTER to L.RIGHT_EAR, L.LEFT_MOUTH to L.RIGHT_MOUTH,
    // Torso
    L.LEFT_SHOULDER to L.RIGHT_SHOULDER, L.LEFT_SHOULDER to L.LEFT_HIP,
    L.RIGHT_SHOULDER to L.RIGHT_HIP, L.LEFT_HIP to L.RIGHT_HIP,
    // Arms and hands
    L.LEFT_SHOULDER to L.LEFT_ELBOW, L.LEFT_ELBOW to L.LEFT_WRIST,
    L.RIGHT_SHOULDER to L.RIGHT_ELBOW, L.RIGHT_ELBOW to L.RIGHT_WRIST,
    L.LEFT_WRIST to L.LEFT_PINKY, L.LEFT_WRIST to L.LEFT_INDEX, L.LEFT_WRIST to L.LEFT_THUMB,
    L.LEFT_PINKY to L.LEFT_INDEX, L.RIGHT_WRIST to L.RIGHT_PINKY, L.RIGHT_WRIST to L.RIGHT_INDEX,
    L.RIGHT_WRIST to L.RIGHT_THUMB, L.RIGHT_PINKY to L.RIGHT_INDEX,
    // Legs and feet
    L.LEFT_HIP to L.LEFT_KNEE, L.LEFT_KNEE to L.LEFT_ANKLE,
    L.RIGHT_HIP to L.RIGHT_KNEE, L.RIGHT_KNEE to L.RIGHT_ANKLE,
    L.LEFT_ANKLE to L.LEFT_HEEL, L.LEFT_HEEL to L.LEFT_FOOT_INDEX, L.LEFT_ANKLE to L.LEFT_FOOT_INDEX,
    L.RIGHT_ANKLE to L.RIGHT_HEEL, L.RIGHT_HEEL to L.RIGHT_FOOT_INDEX, L.RIGHT_ANKLE to L.RIGHT_FOOT_INDEX,
)

private const val MIN_DRAW_LIKELIHOOD = 0.3f

val ColorTop = Color(0xFF4ADE80)
val ColorBottom = Color(0xFFFB923C)
val ColorBetween = Color(0xFFFACC15)

fun angleColor(angle: Double?, up: Double, down: Double): Color = when {
    angle == null -> Color.White
    angle >= up -> ColorTop
    angle <= down -> ColorBottom
    else -> ColorBetween
}

/**
 * Draws the detected skeleton over the camera preview. The tracked arm is highlighted and
 * labelled with the current elbow angle.
 *
 * Landmarks are mapped with CameraX's [CoordinateTransform] between the analysis frame and the
 * PreviewView ([previewTransform]), which accounts for cropping, rotation and front-camera
 * mirroring exactly. The overlay must exactly cover the PreviewView. If the preview transform
 * isn't available yet, it falls back to assuming FILL_CENTER with matching aspect ratios.
 */
@OptIn(TransformExperimental::class)
@Composable
fun SkeletonOverlay(
    frame: PoseFrame?,
    activeSide: BodySide?,
    angleDeg: Double?,
    upThresholdDeg: Double,
    downThresholdDeg: Double,
    mirrored: Boolean,
    previewTransform: () -> OutputTransform?,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    Canvas(modifier) {
        if (frame == null || frame.keypoints.isEmpty() || frame.imageWidth == 0 || frame.imageHeight == 0) {
            return@Canvas
        }

        val source = frame.sourceTransform
        val target = previewTransform()
        val exact = if (source != null && target != null) CoordinateTransform(source, target) else null
        val scale = max(size.width / frame.imageWidth, size.height / frame.imageHeight)
        val offsetX = (size.width - frame.imageWidth * scale) / 2f
        val offsetY = (size.height - frame.imageHeight * scale) / 2f
        val point = FloatArray(2)
        fun toView(k: Keypoint): Offset {
            if (exact != null) {
                point[0] = k.x
                point[1] = k.y
                exact.mapPoints(point)
                return Offset(point[0], point[1])
            }
            val x = k.x * scale + offsetX
            return Offset(if (mirrored) size.width - x else x, k.y * scale + offsetY)
        }

        val points = frame.keypoints
        val thin = 3.dp.toPx()
        val thick = 8.dp.toPx()

        for ((a, b) in POSE_CONNECTIONS) {
            val pa = points[a] ?: continue
            val pb = points[b] ?: continue
            val likelihood = minOf(pa.likelihood, pb.likelihood)
            if (likelihood < MIN_DRAW_LIKELIHOOD) continue
            drawLine(
                color = Color.White.copy(alpha = 0.35f + 0.5f * likelihood),
                start = toView(pa),
                end = toView(pb),
                strokeWidth = thin,
                cap = StrokeCap.Round,
            )
        }
        for (p in points.values) {
            if (p.likelihood < MIN_DRAW_LIKELIHOOD) continue
            drawCircle(Color.White.copy(alpha = 0.4f + 0.6f * p.likelihood), radius = 4.dp.toPx(), center = toView(p))
        }

        if (activeSide == null) return@Canvas
        val shoulder = points[Landmarks.shoulder(activeSide)] ?: return@Canvas
        val elbow = points[Landmarks.elbow(activeSide)] ?: return@Canvas
        val wrist = points[Landmarks.wrist(activeSide)] ?: return@Canvas
        val armColor = angleColor(angleDeg, upThresholdDeg, downThresholdDeg)
        val s = toView(shoulder)
        val e = toView(elbow)
        val w = toView(wrist)
        drawLine(armColor, s, e, strokeWidth = thick, cap = StrokeCap.Round)
        drawLine(armColor, e, w, strokeWidth = thick, cap = StrokeCap.Round)
        for (p in listOf(s, e, w)) drawCircle(armColor, radius = 7.dp.toPx(), center = p)

        if (angleDeg != null) {
            val label = textMeasurer.measure(
                "${angleDeg.roundToInt()}°",
                TextStyle(color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold),
            )
            val pad = 6.dp.toPx()
            val topLeft = Offset(
                (e.x + 14.dp.toPx()).coerceIn(0f, max(0f, size.width - label.size.width - 2 * pad)),
                (e.y - label.size.height - 2 * pad - 10.dp.toPx()).coerceIn(0f, max(0f, size.height - label.size.height - 2 * pad)),
            )
            drawRoundRect(
                color = armColor,
                topLeft = topLeft,
                size = Size(label.size.width + 2 * pad, label.size.height + 2 * pad),
                cornerRadius = CornerRadius(pad, pad),
            )
            drawText(label, topLeft = topLeft + Offset(pad, pad))
        }
    }
}


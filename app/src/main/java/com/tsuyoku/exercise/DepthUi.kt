package com.tsuyoku.exercise

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.data.DepthJoint
import com.tsuyoku.data.DepthLevel
import com.tsuyoku.data.DepthSpec
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.RepDepth
import com.tsuyoku.data.RepDepths
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Part 1e: a side-view stick figure of [type] with its measured joint at [angleDeg]. [targetDeg]
 * (lime, dashed) shows where the joint has to get to. Pure drawing: the caller animates the angle.
 */
@Composable
fun DepthFigure(type: ExerciseType, angleDeg: Double, targetDeg: Double?, modifier: Modifier, body: Color = Color.White, target: Color = TsuyokuColors.Lime) {
    val joint = RepDepths.specs[type]?.joint ?: return
    Canvas(modifier) {
        targetDeg?.let { drawPose(type, joint, it, target.copy(alpha = 0.75f), dashed = true) }
        drawPose(type, joint, angleDeg, body, dashed = false)
    }
}

private fun rad(d: Double) = d * PI / 180.0

/** Unit-square geometry of each pose, scaled to the canvas. */
private fun DrawScope.drawPose(type: ExerciseType, joint: DepthJoint, a: Double, c: Color, dashed: Boolean) {
    val w = size.minDimension
    val ox = (size.width - w) / 2f
    val oy = (size.height - w) / 2f
    fun p(x: Double, y: Double) = Offset(ox + (x * w).toFloat(), oy + (y * w).toFloat())
    val sw = w * 0.055f
    val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(sw * 1.1f, sw * 0.9f)) else null
    fun line(a1: Pair<Double, Double>, b: Pair<Double, Double>) = drawLine(c, p(a1.first, a1.second), p(b.first, b.second), sw, StrokeCap.Round, effect)
    fun head(at: Pair<Double, Double>) = if (dashed) Unit else drawCircle(c, w * 0.06f, p(at.first, at.second))
    fun add(o: Pair<Double, Double>, len: Double, deg: Double) = (o.first + len * sin(rad(deg))) to (o.second - len * cos(rad(deg))) // deg from straight up, clockwise
    // The floor.
    if (!dashed) drawLine(c.copy(alpha = 0.25f), p(0.04, 0.95), p(0.96, 0.95), sw * 0.5f, StrokeCap.Round)
    when {
        joint == DepthJoint.KNEE -> {
            // Squat, lunge, wall sit: the shin leans forward, the thigh back; together they make the knee angle.
            val bend = (180 - a).coerceIn(0.0, 150.0)
            val ankle = 0.52 to 0.95
            val knee = add(ankle, 0.27, bend * 0.38)
            val hip = add(knee, 0.27, -bend * 0.62)
            val lean = if (type == ExerciseType.WALL_SIT) 0.0 else bend * 0.32
            val shoulder = add(hip, 0.3, lean)
            line(ankle, knee); line(knee, hip); line(hip, shoulder)
            if (!dashed) line(shoulder, add(shoulder, 0.2, 90 + lean * 0.4))
            head(add(shoulder, 0.09, lean))
            if (type == ExerciseType.WALL_SIT && !dashed) drawLine(c.copy(alpha = 0.3f), p(hip.first - 0.06, 0.05), p(hip.first - 0.06, 0.95), sw * 0.5f)
        }
        type == ExerciseType.PULL_UP -> {
            // Hanging from a bar: hands fixed, the elbows open and close as the body rises.
            if (!dashed) drawLine(c.copy(alpha = 0.4f), p(0.15, 0.08), p(0.85, 0.08), sw * 0.7f, StrokeCap.Round)
            val hand = 0.5 to 0.08
            val bend = (180 - a).coerceIn(0.0, 150.0)
            val elbow = add(hand, 0.2, 180 - bend / 2)
            val shoulder = add(elbow, 0.2, 180 + bend / 2)
            val hip = add(shoulder, 0.3, 180.0)
            line(hand, elbow); line(elbow, shoulder); line(shoulder, hip); line(hip, add(hip, 0.3, 180.0))
            head(add(shoulder, 0.09, 0.0))
        }
        type == ExerciseType.DIP -> {
            // Upright on bars: hands fixed at hip height, the shoulders drop as the elbows bend.
            val hand = 0.45 to 0.55
            val bend = (180 - a).coerceIn(0.0, 150.0)
            val elbow = add(hand, 0.2, -bend / 2)
            val shoulder = add(elbow, 0.2, bend / 2)
            val hip = add(shoulder, 0.3, 180.0)
            if (!dashed) drawLine(c.copy(alpha = 0.4f), p(0.25, 0.58), p(0.65, 0.58), sw * 0.7f, StrokeCap.Round)
            line(hand, elbow); line(elbow, shoulder); line(shoulder, hip); line(hip, add(hip, 0.28, 200.0))
            head(add(shoulder, 0.09, 0.0))
        }
        joint == DepthJoint.ELBOW -> {
            // Push-up: hands on the floor, feet fixed; the elbow angle lowers the chest.
            val hand = 0.3 to 0.95
            val bend = (180 - a).coerceIn(0.0, 150.0)
            val elbow = add(hand, 0.17, -bend * 0.25)
            val shoulder = add(elbow, 0.17, bend * 0.75)
            val feet = 0.92 to 0.93
            line(hand, elbow); line(elbow, shoulder); line(shoulder, feet)
            head(shoulder.first - 0.08 to shoulder.second - 0.04)
        }
        joint == DepthJoint.HIP -> {
            // Glute bridge: shoulders on the floor, knees up; the hips rise until shoulder-hip-knee opens to the angle.
            val shoulder = 0.14 to 0.9
            val knee = 0.66 to 0.6
            val foot = 0.8 to 0.93
            var lo = 0.0; var hi = 1.0
            fun hipAt(t: Double) = (0.42 to (0.92 - t * 0.34))
            fun angleAt(t: Double): Double {
                val h = hipAt(t)
                val v1 = shoulder.first - h.first to shoulder.second - h.second
                val v2 = knee.first - h.first to knee.second - h.second
                val cosv = (v1.first * v2.first + v1.second * v2.second) / (kotlin.math.hypot(v1.first, v1.second) * kotlin.math.hypot(v2.first, v2.second))
                return Math.toDegrees(kotlin.math.acos(cosv.coerceIn(-1.0, 1.0)))
            }
            repeat(24) { val m = (lo + hi) / 2; if (angleAt(m) < a) lo = m else hi = m }
            val hip = hipAt((lo + hi) / 2)
            line(shoulder, hip); line(hip, knee); line(knee, foot)
            head(shoulder.first - 0.07 to shoulder.second - 0.01)
        }
        joint == DepthJoint.TORSO -> {
            // Sit-up: hips on the floor, knees up; the back rises to the angle above the floor.
            val hip = 0.55 to 0.92
            val knee = 0.72 to 0.68
            val shoulder = add(hip, 0.32, -90 + a.coerceIn(0.0, 90.0))
            line(hip, knee); line(knee, 0.86 to 0.93); line(hip, shoulder)
            head(add(shoulder, 0.09, -90 + a.coerceIn(0.0, 90.0)))
        }
        else -> {
            // Plank: forearms down; the hips sag below the straight line as the body angle drops.
            val shoulder = 0.22 to 0.74
            val feet = 0.92 to 0.9
            val sag = (180 - a).coerceIn(0.0, 40.0) / 180.0
            val hip = ((shoulder.first + feet.first) / 2) to ((shoulder.second + feet.second) / 2 + sag * 0.9)
            line(0.2 to 0.95, shoulder); line(0.2 to 0.95, 0.36 to 0.95); line(shoulder, hip); line(hip, feet)
            head(shoulder.first - 0.08 to shoulder.second - 0.03)
        }
    }
}

/** The figure bending from the start angle to the target and back, slowly (still with "remove animations"). */
@Composable
fun LoopingDepthFigure(type: ExerciseType, start: Double?, target: Double?, size: Dp, modifier: Modifier = Modifier) {
    val reduce = rememberReduceMotion()
    val from = start ?: target ?: 160.0
    val to = target ?: start ?: 100.0
    val t = if (reduce) 1f else {
        val inf = rememberInfiniteTransition(label = "depthLoop")
        inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1_600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bend").value
    }
    // A change of level or slider eases the figure across instead of jumping.
    val fromA by animateFloatAsState(from.toFloat(), spring(stiffness = 300f), label = "from")
    val toA by animateFloatAsState(to.toFloat(), spring(stiffness = 300f), label = "to")
    DepthFigure(type, (fromA + (toA - fromA) * t).toDouble(), target, modifier.size(size))
}

/**
 * During a set: the figure at your live angle with the target, small, in one corner. The angle
 * eases between frames so it doesn't twitch.
 */
@Composable
fun LiveAngleChip(type: ExerciseType, liveDeg: Double?, depth: RepDepth, modifier: Modifier = Modifier) {
    val spec = RepDepths.specs[type] ?: return
    val target = spec.targetAt(depth) ?: spec.startAt(depth) ?: return
    val live = liveDeg ?: return
    val shown by animateFloatAsState(live.toFloat(), spring(stiffness = 600f), label = "live")
    val reached = if ((spec.target ?: spec.start)!!.deeperIsLower) live <= target else live >= target
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color(0x730A0828)).padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { contentDescription = "${spec.joint.label} ${live.roundToInt()} degrees, target ${target.roundToInt()}" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DepthFigure(type, shown.toDouble(), target, Modifier.size(38.dp))
        Column {
            Text("${live.roundToInt()}°", color = if (reached) TsuyokuColors.Lime else Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("→ ${target.roundToInt()}°", color = Color(0xFFC9CAFF), fontSize = 12.sp)
        }
    }
}

/**
 * Settings for one exercise's rep depth: the four levels, the animated figure, sliders for
 * Custom inside safe limits, Reset, and what the camera can't judge.
 */
@Composable
fun DepthEditor(type: ExerciseType, depth: RepDepth, onChange: (RepDepth?) -> Unit) {
    val spec: DepthSpec? = RepDepths.specs[type]
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DepthLevel.entries.filter { it != DepthLevel.CUSTOM || spec != null }.forEach { l ->
                val on = depth.level == l
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp))
                        .background(if (on) TsuyokuColors.Lime else Color.White.copy(alpha = 0.1f))
                        .clickable(role = Role.RadioButton) {
                            onChange(if (l == DepthLevel.CUSTOM) RepDepth(l, spec?.startAt(depth), spec?.targetAt(depth)) else RepDepth(l))
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(l.label, color = if (on) TsuyokuColors.Ink else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
        if (spec == null) {
            Text(
                if (type == ExerciseType.JUMPING_JACK) "Jumping jacks are judged by hand height and how wide your feet go, not an angle, so there are no sliders."
                else if (type == ExerciseType.HIGH_KNEES) "High knees are judged by how high each knee comes towards your hip, not an angle, so there are no sliders."
                else "This one has levels only.",
                style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
            )
            return@Column
        }
        val start = spec.startAt(depth)
        val target = spec.targetAt(depth)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoopingDepthFigure(type, start, target, 150.dp) }
        Text(
            listOfNotNull(start?.let { "${spec.start!!.name} ${it.roundToInt()}°" }, target?.let { "${spec.target!!.name} ${it.roundToInt()}°" }).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = Color.White,
        )
        if (depth.level == DepthLevel.CUSTOM) {
            spec.start?.let { a ->
                AngleSlider(a.name, start ?: a.normal, a.min, a.max) { v ->
                    val (s, t) = spec.safe(v, depth.targetDeg)
                    onChange(depth.copy(startDeg = s, targetDeg = t))
                }
            }
            spec.target?.let { a ->
                AngleSlider(a.name, target ?: a.normal, a.min, a.max) { v ->
                    val (s, t) = spec.safe(depth.startDeg, v)
                    onChange(depth.copy(startDeg = s, targetDeg = t))
                }
            }
            Text("Limits keep it safe and countable: the range stays at least ${spec.minGap.roundToInt()}° from the start.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        }
        Text(
            "Reset to Normal", color = TsuyokuColors.Lime, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { onChange(null) }.padding(vertical = 6.dp),
        )
        Text("Bests only compare sets counted at the same range of motion.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        Text("What the camera can't check: ${spec.cantDetect}", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
    }
}

@Composable
private fun AngleSlider(label: String, value: Double, min: Double, max: Double, onChange: (Double) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("${(dragging?.toDouble() ?: value).roundToInt()}°", color = TsuyokuColors.Lime, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = dragging ?: value.toFloat(),
            onValueChange = { dragging = it; onChange(it.roundToInt().toDouble()) },
            onValueChangeFinished = { dragging = null },
            valueRange = min.toFloat()..max.toFloat(),
            colors = SliderDefaults.colors(thumbColor = TsuyokuColors.Lime, activeTrackColor = TsuyokuColors.Lime, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
            modifier = Modifier.semantics { contentDescription = "$label, ${value.roundToInt()} degrees" },
        )
    }
}

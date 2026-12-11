package com.tsuyoku.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.data.ActivityKind
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import com.tsuyoku.data.SavedRun
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.run.RunMath
import com.tsuyoku.run.RunPoint
import com.tsuyoku.share.ShareRoutes
import com.tsuyoku.ui.theme.V3
import com.tsuyoku.ui.theme.V3Glyph
import com.tsuyoku.ui.theme.V3Icon
import com.tsuyoku.ui.theme.V3Icons
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A flat v3 section: full width, #141517, 16 dp sides. */
@Composable
fun V3Section(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().background(V3.Section).padding(padding), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
}

/** Small grey caps label ("TODAY'S PLAN"). */
@Composable
fun V3Kicker(text: String) = Text(text.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp), color = V3.Muted)

@Composable
fun V3Title(text: String, size: Int = 17) =
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontSize = size.sp, fontWeight = FontWeight.ExtraBold), color = V3.Text)

/** Up to three label/value pairs with thin dividers between (the mockups' stat grid). */
@Composable
fun V3Stats(stats: List<Pair<String, String>>, valueSize: Int = 22, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp)) {
        stats.forEachIndexed { i, (label, value) ->
            Row(Modifier.weight(1f)) {
                if (i > 0) Box(Modifier.width(1.dp).height((valueSize + 22).dp).background(V3.Divider))
                Column(Modifier.padding(start = if (i > 0) 14.dp else 0.dp).semantics(mergeDescendants = true) {}) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = V3.Muted, maxLines = 1)
                    Text(
                        value,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = valueSize.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
                        color = V3.Text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The lime pill (52 dp): Start, Use this week. */
@Composable
fun LimePill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, glyph: V3Glyph? = null, height: Dp = 52.dp, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    PressHaptic(interaction)
    Row(
        modifier.fillMaxWidth().heightIn(min = height).pressScale(interaction).clip(RoundedCornerShape(50))
            .background(if (enabled) V3.Lime else V3.Divider)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) { V3Icon(glyph, V3.Black, size = 18.dp); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) V3.Black else V3.Muted, maxLines = 2)
    }
}

/** The outline pill (46 dp, 1.5 dp #4A4C52 border). */
@Composable
fun OutlinePill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 46.dp, selected: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    PressHaptic(interaction)
    Box(
        modifier.heightIn(min = height).pressScale(interaction).clip(RoundedCornerShape(50))
            .background(if (selected) V3.Lime else Color.Transparent)
            .border(1.5.dp, if (selected) V3.Lime else V3.Outline, RoundedCornerShape(50))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) V3.Black else V3.Text, maxLines = 2) }
}

/** A 5 dp lime bar on #2A2B2F. */
@Composable
fun V3Bar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 5.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(V3.Divider)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(V3.Lime))
    }
}

/** A row that opens something: label left, value or chevron right. */
@Composable
fun V3Row(label: String, value: String = "", onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = V3.Text, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.titleSmall, color = V3.Text)
        if (onClick != null) Text("  ›", style = MaterialTheme.typography.titleMedium, color = V3.Muted)
    }
}

/** One thing you did, for the activity cards on Today and Progress. All from saved data. */
data class ActivityItem(
    val key: String,
    val title: String,
    val whenText: String,
    val stats: List<Pair<String, String>>,
    /** How it was tracked: "GPS tracked", "Camera counted", "Logged by hand" ... */
    val label: String,
    val route: List<List<RunPoint>> = emptyList(),
    val shareRoute: String,
    /** Opens the run's map, or null (sets open History). */
    val openRoute: String?,
    val atMs: Long,
)

object RecentActivity {
    private fun partOfDay(h: Int) = when { h < 5 -> "Night"; h < 12 -> "Morning"; h < 17 -> "Afternoon"; h < 21 -> "Evening"; else -> "Night" }

    fun whenText(ms: Long, today: LocalDate, is24: Boolean): String {
        val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
        val d = t.toLocalDate()
        val day = when (d) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
        }
        return "$day, " + t.format(DateTimeFormatter.ofPattern(if (is24) "H:mm" else "h:mm a", Locale.getDefault()))
    }

    private fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** How a day's sets of one workout were counted, honestly (UX.md A: no "verified"). */
    fun trackLabel(sets: List<WorkoutSession>, type: ExerciseType): String {
        val hand = sets.count { it.byHand }
        val cam = sets.size - hand
        val word = if (type.measure == Measure.SECONDS) "timed" else "counted"
        return when {
            cam == 0 -> "Logged by hand"
            hand > 0 -> "Camera $word and logged by hand"
            sets.any { it.adjusted } -> "Camera $word, edited"
            else -> "Camera $word"
        }
    }

    /** Runs and walks one card each; a day's sets of one workout one card. Newest first. */
    fun items(sessions: List<WorkoutSession>, runs: List<SavedRun>, today: LocalDate, is24: Boolean, limit: Int = Int.MAX_VALUE): List<ActivityItem> {
        val runItems = runs.map { r ->
            val h = java.time.Instant.ofEpochMilli(r.startedAtMs).atZone(java.time.ZoneId.systemDefault()).hour
            val moving = r.movingMs.takeIf { it > 0 } ?: r.activeDurationMs
            ActivityItem(
                key = "run-${r.id}",
                title = "${partOfDay(h)} ${r.kind.noun}",
                whenText = whenText(r.startedAtMs, today, is24),
                stats = listOf(
                    "Distance" to "${RunMath.formatKm(r.distanceM)} ${com.tsuyoku.data.Units.distUnit}",
                    "Pace" to RunMath.formatPace(RunMath.paceSecPerKm(r.distanceM, moving)),
                    "Time" to clock(r.activeDurationMs),
                ),
                label = "GPS tracked",
                route = r.shownSegments,
                shareRoute = ShareRoutes.run(r.id),
                openRoute = "run/show/${r.id}",
                atMs = r.startedAtMs,
            )
        }
        val setItems = sessions.filter { it.reps > 0 }
            .groupBy { it.type to WorkoutStats.localDate(it.startedAtMs) }
            .map { (k, sets) ->
                val (type, day) = k
                val total = sets.sumOf { it.reps }
                val first = sets.minOf { it.startedAtMs }
                val unit = type.measure.short
                ActivityItem(
                    key = "sets-${type.name}-${day.toEpochDay()}",
                    title = type.label,
                    whenText = whenText(first, today, is24),
                    stats = listOf(
                        (if (type.measure == Measure.SECONDS) "Total" else if (type.measure == Measure.MINUTES) "Minutes" else "Reps") to
                            (if (type.measure == Measure.REPS) "$total" else "$total $unit"),
                        "Sets" to "${sets.size}",
                        (if (type.measure == Measure.SECONDS) "Longest" else "Best set") to
                            sets.maxOf { it.reps }.let { if (type.measure == Measure.REPS) "$it" else "$it $unit" },
                    ),
                    label = trackLabel(sets, type),
                    shareRoute = ShareRoutes.workout(type, day),
                    openRoute = null,
                    atMs = sets.maxOf { it.startedAtMs },
                )
            }
        return (runItems + setItems).sortedByDescending { it.atMs }.take(limit)
    }
}

/** Tsuyo's face in a black circle: the "You" avatar on activity cards. */
@Composable
private fun Avatar() {
    Box(Modifier.size(38.dp).background(V3.Black, CircleShape), contentAlignment = Alignment.Center) {
        Tsuyo(TsuyoMoods.forMoment(TsuyoMoods.Moment.SUMMARY, 12), width = 26.dp, still = true)
    }
}

/** The activity card (Today.dc.html "Recent activity"). */
@Composable
fun ActivityCard(item: ActivityItem, onOpen: () -> Unit, onShare: () -> Unit) {
    V3Section(Modifier.clickable(role = Role.Button, onClick = onOpen), spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar()
            Spacer(Modifier.width(10.dp))
            Column {
                Text("You", style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = V3.Text)
                Text(item.whenText, style = MaterialTheme.typography.bodySmall, color = V3.Muted)
            }
        }
        Text(item.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), color = V3.Text)
        V3Stats(item.stats, valueSize = 18)
        if (item.route.any { it.size > 1 }) RouteSketch(item.route, Modifier.padding(horizontal = 0.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.label, style = MaterialTheme.typography.bodySmall, color = V3.Muted, modifier = Modifier.weight(1f))
            V3IconButton(V3Icons.Share, "Share ${item.title}", onClick = onShare)
        }
    }
}

/** The run's own GPS line on a dark panel (no map tiles): start white, finish lime. */
@Composable
fun RouteSketch(segments: List<List<RunPoint>>, modifier: Modifier = Modifier) {
    val pts = segments.flatten()
    if (pts.size < 2) return
    Canvas(modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF0C0D0F)).semantics { contentDescription = "Route" }) {
        val minLat = pts.minOf { it.lat }; val maxLat = pts.maxOf { it.lat }
        val minLon = pts.minOf { it.lon }; val maxLon = pts.maxOf { it.lon }
        val k = kotlin.math.cos(Math.toRadians((minLat + maxLat) / 2))
        val w = ((maxLon - minLon) * k).coerceAtLeast(1e-6); val h = (maxLat - minLat).coerceAtLeast(1e-6)
        val pad = 18.dp.toPx()
        val scale = minOf((size.width - pad * 2) / w, (size.height - pad * 2) / h)
        val ox = (size.width - w * scale) / 2; val oy = (size.height - h * scale) / 2
        fun at(p: RunPoint) = Offset((ox + (p.lon - minLon) * k * scale).toFloat(), (oy + (maxLat - p.lat) * scale).toFloat())
        com.tsuyoku.run.solidLines(segments).filter { it.size > 1 }.forEach { seg ->
            val path = Path().apply { moveTo(at(seg[0]).x, at(seg[0]).y); seg.drop(1).forEach { lineTo(at(it).x, at(it).y) } }
            drawPath(path, V3.Lime, style = Stroke(5.dp.toPx() * 0.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // Signal gaps, dashed.
        val dashes = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx()))
        com.tsuyoku.run.estimatedLines(segments).forEach { (a, b) -> drawLine(V3.Lime, at(a), at(b), 2.5.dp.toPx(), StrokeCap.Round, dashes) }
        drawCircle(Color.White, 5.dp.toPx(), at(pts.first()))
        drawCircle(Color.Black, 6.dp.toPx(), at(pts.last()))
        drawCircle(V3.Lime, 4.5.dp.toPx(), at(pts.last()))
    }
}

package com.tsuyoku.ui.progress

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.run.RunMath
import com.tsuyoku.ui.Routes
import com.tsuyoku.ui.components.ActivityCard
import com.tsuyoku.ui.components.OutlinePill
import com.tsuyoku.ui.components.RecentActivity
import com.tsuyoku.ui.components.V3Bar
import com.tsuyoku.ui.components.V3Header
import com.tsuyoku.ui.components.V3IconButton
import com.tsuyoku.ui.components.V3Row
import com.tsuyoku.ui.components.V3Section
import com.tsuyoku.ui.components.V3Stats
import com.tsuyoku.ui.components.V3Title
import com.tsuyoku.ui.theme.V3
import com.tsuyoku.ui.theme.V3Icons
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Weekly totals for the Progress graph, oldest first; pure so it can be tested. */
object ProgressMath {
    data class Week(val start: LocalDate, val reps: Int, val meters: Double, val minutes: Int)

    fun weeks(sessions: List<com.tsuyoku.data.WorkoutSession>, runs: List<com.tsuyoku.data.SavedRun>, today: LocalDate, count: Int = 12): List<Week> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return (count - 1 downTo 0).map { i ->
            val start = monday.minusWeeks(i.toLong())
            val end = start.plusDays(7)
            fun inWeek(ms: Long) = WorkoutStats.localDate(ms).let { !it.isBefore(start) && it.isBefore(end) }
            val s = sessions.filter { inWeek(it.startedAtMs) }
            val r = runs.filter { inWeek(it.startedAtMs) }
            Week(
                start,
                reps = s.filter { it.type.measure == Measure.REPS }.sumOf { it.reps },
                meters = r.sumOf { it.distanceM },
                minutes = ((s.sumOf { (it.endedAtMs - it.startedAtMs).coerceAtLeast(0) } + r.sumOf { it.activeDurationMs }) / 60_000).toInt(),
            )
        }
    }

    fun duration(min: Int): String = if (min >= 60) "${min / 60}h %02dm".format(min % 60) else "$min min"
}

/** The Progress tab (Progress.dc.html): Overview and Activities. Everything from saved data. */
@Composable
fun ProgressScreen(onOpenSettings: () -> Unit, onOpenRoute: (String) -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val goalLog by container.goals.log.collectAsStateWithLifecycle()
    val coach by container.coach.saved.collectAsStateWithLifecycle()
    val badgeState by container.badges.state.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val is24 = DateFormat.is24HourFormat(context)
    var tab by rememberSaveable { mutableStateOf(0) }
    var metric by rememberSaveable { mutableStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        V3Header("Progress", right = { V3IconButton(V3Icons.Settings, "Settings", onClick = onOpenSettings) })
        Row(Modifier.fillMaxWidth().background(V3.Section)) {
            listOf("Overview", "Activities").forEachIndexed { i, name ->
                val on = tab == i
                Column(
                    Modifier.weight(1f).heightIn(min = 44.dp).clickable(role = Role.Tab) { tab = i }.semantics { selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.weight(1f, fill = false).heightIn(min = 41.dp), contentAlignment = Alignment.Center) {
                        Text(name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = if (on) V3.Text else V3.Muted)
                    }
                    Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) V3.Lime else V3.Section))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(V3.Divider))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (tab == 1) {
                val items = remember(log, runs, today, is24) { RecentActivity.items(log.sessions, runs.runs, today, is24, limit = 60) }
                if (items.isEmpty()) V3Section { Text("Nothing yet. Counted sets, logged sets, walks and runs show here.", style = MaterialTheme.typography.bodyMedium, color = V3.Muted) }
                items.forEach { item -> ActivityCard(item, onOpen = { onOpenRoute(item.openRoute ?: Routes.HISTORY) }, onShare = { onOpenRoute(item.shareRoute) }) }
                V3Section(spacing = 0.dp) { V3Row("Every set, with replays", onClick = { onOpenRoute(Routes.HISTORY) }) }
                return@Column
            }

            // This week and the 12-week graph.
            val weeks = remember(log, runs, today) { ProgressMath.weeks(log.sessions, runs.runs, today) }
            val now = weeks.last()
            V3Section {
                V3Title("This week")
                V3Stats(listOf(
                    "Reps" to "${now.reps}",
                    "Distance" to "${RunMath.formatKm(now.meters).let { it.substringBefore('.') + "." + it.substringAfter('.').take(1) }} ${com.tsuyoku.data.Units.distUnit}",
                    "Time" to ProgressMath.duration(now.minutes),
                ))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Reps", "Distance", "Time").forEachIndexed { i, m ->
                        Text(
                            m, style = MaterialTheme.typography.labelMedium, color = if (metric == i) V3.Black else V3.Muted,
                            modifier = Modifier.heightIn(min = 32.dp).background(if (metric == i) V3.Lime else V3.Section, CircleShape)
                                .border(1.dp, if (metric == i) V3.Lime else V3.Outline, CircleShape)
                                .clickable(role = Role.Tab) { metric = i }.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
                val values = weeks.map { when (metric) { 0 -> it.reps.toFloat(); 1 -> it.meters.toFloat(); else -> it.minutes.toFloat() } }
                WeekBars(values, Modifier.fillMaxWidth().height(110.dp).semantics {
                    contentDescription = "Last 12 weeks of ${listOf("reps", "distance", "time")[metric]}, this week on the right"
                })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(weeks[0], weeks[4], weeks[8]).forEach {
                        Text(it.start.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = V3.Muted)
                    }
                    Text("Now", style = MaterialTheme.typography.labelSmall, color = V3.Muted)
                }
            }

            // Goals: the coach's ladders for your goal, then your own set goals.
            V3Section(spacing = 14.dp) {
                V3Title("Goals")
                val st = coach.state
                val ladders = st?.takeIf { com.tsuyoku.ui.Features.coachOn() }?.setup?.goal?.goals.orEmpty().mapNotNull { g -> com.tsuyoku.coach.Ladders.forGoal(g) }.distinct()
                ladders.forEach { id ->
                    val l = st?.ladder(id) ?: return@forEach
                    val steps = com.tsuyoku.coach.Ladders.steps(id)
                    val at = l.step.coerceIn(0, steps.lastIndex)
                    GoalLine(id.label, "step ${at + 1} of ${steps.size}", (at + 1f) / steps.size) { onOpenRoute("coach/ladder") }
                }
                goalLog.goals.forEach { g ->
                    val best = WorkoutStats.bestSet(log.sessions, g.type)
                    val u = if (g.type.measure == Measure.REPS) "" else " ${g.type.measure.short}"
                    GoalLine("${g.goal}$u ${g.type.label.lowercase()} in a set", "$best of ${g.goal}", best.toFloat() / maxOf(1, g.goal)) { onOpenRoute("goals") }
                }
                if (ladders.isEmpty() && goalLog.goals.isEmpty()) Text("No goals yet. Set one for a workout and get a next step each time.", style = MaterialTheme.typography.bodyMedium, color = V3.Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (com.tsuyoku.ui.Features.coachOn()) OutlinePill(if (st == null) "Set up coach" else "My coach", onClick = { onOpenRoute(if (st == null) "coach/setup" else "coach") }, modifier = Modifier.weight(1f))
                    OutlinePill("Set goals", onClick = { onOpenRoute("goals") }, modifier = Modifier.weight(1f))
                }
            }

            // Bests.
            val bests = remember(log, runs) {
                val sets = ExerciseType.entries.filter { it.measure != Measure.MINUTES }.mapNotNull { t ->
                    val b = WorkoutStats.bestSet(log.sessions, t)
                    if (b <= 0) null else Triple(t, if (t.seconds) "Longest ${t.label.lowercase()}" else "Most ${t.label.lowercase()} in a set", if (t.seconds) "$b s" else "$b")
                }.sortedByDescending { (t, _, _) -> log.sessions.filter { it.type == t }.maxOfOrNull { it.startedAtMs } ?: 0 }
                val run = runs.runs.maxByOrNull { it.distanceM }
                sets.take(4) to run
            }
            V3Section(spacing = 10.dp) {
                V3Title("Bests")
                Column {
                    bests.first.forEach { (t, label, v) ->
                        Box(Modifier.fillMaxWidth().height(1.dp).background(V3.Divider))
                        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(role = Role.Button) {
                            val day = log.sessions.filter { it.type == t }.maxByOrNull { it.reps }?.let { WorkoutStats.localDate(it.startedAtMs) } ?: today
                            onOpenRoute(com.tsuyoku.share.ShareRoutes.workout(t, day))
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text(label, style = MaterialTheme.typography.bodyLarge, color = V3.Text, modifier = Modifier.weight(1f))
                            Text(v, style = MaterialTheme.typography.titleSmall, color = V3.Text)
                        }
                    }
                    bests.second?.let { r ->
                        Box(Modifier.fillMaxWidth().height(1.dp).background(V3.Divider))
                        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(role = Role.Button) { onOpenRoute(com.tsuyoku.share.ShareRoutes.run(r.id)) }, verticalAlignment = Alignment.CenterVertically) {
                            Text("Longest ${r.kind.noun}", style = MaterialTheme.typography.bodyLarge, color = V3.Text, modifier = Modifier.weight(1f))
                            Text("${RunMath.formatKm(r.distanceM)} ${com.tsuyoku.data.Units.distUnit}", style = MaterialTheme.typography.titleSmall, color = V3.Text)
                        }
                    }
                }
                if (bests.first.isEmpty() && bests.second == null) Text("Your best sets and longest runs show here.", style = MaterialTheme.typography.bodyMedium, color = V3.Muted)
                else OutlinePill("Share my week", onClick = { onOpenRoute(com.tsuyoku.share.ShareRoutes.week(today)) }, modifier = Modifier.fillMaxWidth())
            }

            // Firsts: "first pull-up" and bigger sets, dated.
            val milestones = remember(log) { com.tsuyoku.data.Milestones.reached(log.sessions).take(5) }
            V3Section(spacing = 10.dp) {
                V3Title("Milestones")
                Column {
                    milestones.forEach { m ->
                        Box(Modifier.fillMaxWidth().height(1.dp).background(V3.Divider))
                        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                            Text(m.title, style = MaterialTheme.typography.bodyLarge, color = V3.Text, modifier = Modifier.weight(1f))
                            Text(m.day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())), style = MaterialTheme.typography.titleSmall, color = V3.Muted)
                        }
                    }
                }
                if (milestones.isEmpty()) Text("Your first push-up and first pull-up show here.", style = MaterialTheme.typography.bodyMedium, color = V3.Muted)
            }

            // Badges: earned first, then the next one to get.
            val statuses = remember(log, runs, badgeState) { com.tsuyoku.ui.badges.BadgeCenter.statuses(container) }
            V3Section(spacing = 14.dp) {
                V3Title("Badges")
                val shown = (statuses.filter { it.earned }.sortedByDescending { it.earnedOn } + statuses.filter { !it.earned && !it.def.secret }.sortedByDescending { it.progress.toFloat() / maxOf(1, it.target) }).take(4)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    shown.forEach { b ->
                        Column(
                            Modifier.weight(1f).clickable(role = Role.Button) { onOpenRoute(Routes.BADGES) }.semantics(mergeDescendants = true) {
                                contentDescription = "${b.def.name}, ${if (b.earned) "earned" else "${b.progress} of ${b.target}"}"
                            },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier.size(58.dp).then(
                                    if (b.earned) Modifier.border(3.dp, V3.Lime, CircleShape) else Modifier.dashed(),
                                ),
                                contentAlignment = Alignment.Center,
                            ) { Text(compact(b.target), style = MaterialTheme.typography.titleMedium, color = if (b.earned) V3.Text else V3.Muted) }
                            Text(b.def.name, style = MaterialTheme.typography.labelSmall, color = if (b.earned) V3.Text else V3.Muted, textAlign = TextAlign.Center, maxLines = 2)
                        }
                    }
                    repeat(4 - shown.size) { Box(Modifier.weight(1f)) }
                }
                OutlinePill("All badges", onClick = { onOpenRoute(Routes.BADGES) }, modifier = Modifier.fillMaxWidth())
            }

            // Everything else, one tap away.
            V3Section(spacing = 0.dp, padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                V3Row("History and replays", onClick = { onOpenRoute(Routes.HISTORY) })
                V3Row("Steps", onClick = { onOpenRoute("steps") })
                V3Row("Calories", onClick = { onOpenRoute(Routes.CALORIES) })
                V3Row("Workout details and daily goals", onClick = { onOpenRoute("workout") })
                V3Row("Muscle-up steps", onClick = { onOpenRoute(Routes.MUSCLE_UPS) })
                V3Row("Timetable", onClick = { onOpenRoute(Routes.TIMETABLE) })
            }
        }
    }
}

private fun compact(n: Int): String = when {
    n >= 1_000_000 -> "${n / 1_000_000}M"
    n >= 1_000 -> if (n % 1000 == 0) "${n / 1000}K" else "%.1fK".format(n / 1000.0)
    else -> "$n"
}

private fun Modifier.dashed(): Modifier = this.then(Modifier.drawDashedCircle())

private fun Modifier.drawDashedCircle(): Modifier = this.then(Modifier.drawBehindDashed())

private fun Modifier.drawBehindDashed(): Modifier = drawBehind {
    drawCircle(V3.Outline, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
}

@Composable
private fun GoalLine(name: String, value: String, fraction: Float, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = V3.Text, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodyLarge, color = V3.Muted)
        }
        V3Bar(fraction, height = 6.dp)
    }
}

/** Twelve weekly bars, this week lime. */
@Composable
private fun WeekBars(values: List<Float>, modifier: Modifier) {
    Canvas(modifier) {
        val max = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val gap = 6.dp.toPx()
        val w = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, v ->
            val h = (v / max * size.height).coerceAtLeast(3.dp.toPx())
            drawRoundRect(
                if (i == values.lastIndex) V3.Lime else V3.Outline,
                topLeft = Offset(i * (w + gap), size.height - h), size = Size(w, h), cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
    }
}

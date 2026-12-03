package com.tsuyoku.water

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.WaterStats
import com.tsuyoku.ui.Routes
import com.tsuyoku.ui.components.BarChart
import com.tsuyoku.ui.components.NavClearance
import com.tsuyoku.ui.components.ChartBar
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.HeaderChip
import com.tsuyoku.ui.components.TabFrame
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.components.rememberSteppedCount
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale


/** Amounts on the Water tab (Water.dc.html). */
private val Amounts = listOf(150, 250, 500, 750)

/**
 * The Water tab: percent of today's goal (tap it for the goal, today's drinks and history), the
 * glass bottle, a rolling total and four amounts to log.
 */
@Composable
fun WaterScreen() {
    val repo = LocalContext.current.appContainer.water
    val log by repo.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val today = LocalDate.now()
    val total = WaterStats.totalOn(log, today)
    val pct = (WaterStats.progress(total, log.goalMl) * 100).toInt()
    var amount by rememberSaveable { mutableIntStateOf(250) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val shownTotal = rememberSteppedCount(total)

    TabFrame("Water", trailing = {
        HeaderChip("$pct% of goal", onClick = { showDetails = true }, modifier = Modifier.semantics { contentDescription = "$pct percent of goal. Goal, today's drinks and history" })
    }) {
        WaterBottle(
            fraction = WaterStats.progress(total, log.goalMl),
            contentDescription = "Water bottle, $pct percent of your daily goal",
            modifier = Modifier.weight(1f, fill = false).heightIn(min = 160.dp, max = 352.dp).align(Alignment.CenterHorizontally),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            RollingNumber(shownTotal.toString(), MaterialTheme.typography.displaySmall, color = TsuyokuColors.White)
            Text("  of ${log.goalMl} ml", style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 7.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Amounts.forEach { ml ->
                val on = ml == amount
                val bg by animateColorAsState(if (on) TsuyokuColors.White else TsuyokuColors.GlassFaint, tween(250), label = "cupBg")
                val fg by animateColorAsState(if (on) TsuyokuColors.Ink else TsuyokuColors.White, tween(250), label = "cupFg")
                val interaction = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .weight(1f)
                        .height(66.dp)
                        .pressScale(interaction)
                        .clip(Corners.Button)
                        .background(bg)
                        .border(1.dp, Color.White.copy(alpha = 0.22f), Corners.Button)
                        .clickable(interactionSource = interaction, indication = null, role = Role.RadioButton) { amount = ml; Haptics.tick(view) }
                        .semantics { contentDescription = "$ml ml"; selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("$ml", style = MaterialTheme.typography.titleLarge, color = fg)
                    Text("ml", style = MaterialTheme.typography.labelSmall, color = fg)
                }
            }
        }
        PrimaryButton(
            "Log $amount ml",
            onClick = {
                scope.launch { repo.add(amount) }
                Haptics.confirm(view)
            },
            height = 56.dp,
        )
    }

    if (showDetails) WaterDetailsDialog(onDismiss = { showDetails = false })
}

/** Daily goal, today's drinks (with delete) and the last 14 days, in one dialog. */
@Composable
private fun WaterDetailsDialog(onDismiss: () -> Unit) {
    val repo = LocalContext.current.appContainer.water
    val log by repo.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val today = LocalDate.now()
    val entries = WaterStats.entriesOn(log, today)
    val history = WaterStats.dailyTotals(log, today, 14)
    val streak = WaterStats.goalStreak(log, today)
    val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    var picked by remember { mutableStateOf<Int?>(history.lastIndex) }

    TsuDialog(title = "Water", onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                RollingNumber("${log.goalMl}", MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
                Text("ml daily goal", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }
            SecondaryButton("−250", onClick = { scope.launch { repo.setGoal(log.goalMl - 250) } }, height = 44.dp)
            Spacer(Modifier.width(8.dp))
            SecondaryButton("+250", onClick = { scope.launch { repo.setGoal(log.goalMl + 250) } }, height = 44.dp)
        }
        if (streak > 0) {
            Text("Goal met $streak ${if (streak == 1) "day" else "days"} in a row", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.BarIdle)
        }

        Text("Last 14 days", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
        val sel = picked
        BarChart(
            bars = history.map { (day, ml) ->
                ChartBar(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), ml, "${day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}: $ml ml")
            },
            selected = sel,
            onSelect = { picked = it },
            idle = TsuyokuColors.BarIdle,
            gap = 4.dp,
            modifier = Modifier.fillMaxWidth().height(110.dp),
        )
        sel?.let {
            val (day, ml) = history[it]
            Text(
                "${if (day == today) "Today" else day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}: $ml ml",
                style = MaterialTheme.typography.bodyMedium,
                color = TsuyokuColors.Muted,
            )
        }

        Text("Today", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
        if (entries.isEmpty()) {
            Text("Nothing logged yet. Pick an amount and tap Log water.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Muted)
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
                items(entries.reversed(), key = { it.id }) { entry ->
                    Row(Modifier.fillMaxWidth().animateItem(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${entry.ml} ml", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                        Text(
                            Instant.ofEpochMilli(entry.atMs).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormat),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TsuyokuColors.Muted,
                            textAlign = TextAlign.End,
                        )
                        IconButton(onClick = {
                            Haptics.reject(view)
                            scope.launch { repo.delete(entry.id) }
                        }) { Icon(Icons.Filled.Delete, contentDescription = "Delete ${entry.ml} ml", tint = TsuyokuColors.Muted) }
                    }
                }
            }
        }
        Text(
            "Add the Tsuyoku Water widget to your home screen to log a glass in one tap.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = TsuyokuColors.Muted,
        )
    }
}

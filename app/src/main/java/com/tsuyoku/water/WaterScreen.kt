package com.tsuyoku.water

import com.tsuyoku.ui.components.dragBlur

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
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
import com.tsuyoku.ui.components.WaveSlider
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale


/** Each bottle holds a litre; more than that fills the next bottle. */
private const val BOTTLE_ML = 1000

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
    val settings by LocalContext.current.appContainer.settings.state.collectAsStateWithLifecycle()
    var amount by rememberSaveable { mutableIntStateOf(settings.waterAmountMl) }
    // Remember the last amount, saved once the finger settles (not on every step).
    val saveAmount = remember { mutableStateOf<Int?>(null) }
    var amountDragging by remember { mutableStateOf(false) }
    val settingsRepo = LocalContext.current.appContainer.settings
    LaunchedEffect(saveAmount.value) { saveAmount.value?.let { kotlinx.coroutines.delay(600); settingsRepo.setWaterAmount(it) } }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    // Rolls once to the new total: each place glides in its own time (units fastest).
    val shownTotal = total
    var pourKey by remember { mutableIntStateOf(0) }
    // Item 18: shake for the bottle fish (stays for the day); golden cap after 7 goal days.
    var fish by remember { mutableStateOf(com.tsuyoku.ui.eggs.Eggs.fishToday(today)) }
    com.tsuyoku.ui.eggs.ShakeListener(enabled = !fish && com.tsuyoku.ui.main.LocalTabVisible.current) {
        com.tsuyoku.ui.eggs.Eggs.addFish(today); fish = true
        com.tsuyoku.ui.components.Haptics.play(view, com.tsuyoku.ui.components.HapticKind.SUCCESS)
    }
    val goldCap = remember(log, today) { com.tsuyoku.ui.eggs.Eggs.goldCap(today) { d -> WaterStats.totalOn(log, d) >= log.goalMl } }

    TabFrame("Water", trailing = {
        HeaderChip("$pct% of goal", onClick = { showDetails = true }, modifier = Modifier.semantics { contentDescription = "$pct percent of goal. Goal, today's drinks and history" })
    }) {
        // One 1 L bottle per litre drunk today; swipe between them. A new log scrolls to the bottle
        // that receives it, which then pours.
        val bottles = maxOf(1, (total + BOTTLE_ML - 1) / BOTTLE_ML)
        val pager = rememberPagerState(initialPage = bottles - 1) { bottles }
        LaunchedEffect(bottles) { if (pager.currentPage != bottles - 1) pager.animateScrollToPage(bottles - 1) }
        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f, fill = false).heightIn(min = 160.dp, max = 352.dp).fillMaxWidth(),
            pageSpacing = 16.dp,
            beyondViewportPageCount = 1,
        ) { i ->
            val inBottle = (total - i * BOTTLE_ML).coerceIn(0, BOTTLE_ML)
            val receiving = i == bottles - 1
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                WaterBottle(
                    fish = fish && receiving, goldCap = goldCap,
                    fraction = inBottle / BOTTLE_ML.toFloat(),
                    contentDescription = "Bottle ${i + 1} of $bottles, ${com.tsuyoku.data.Units.water(inBottle)} of ${com.tsuyoku.data.Units.water(BOTTLE_ML)}. $pct percent of your daily goal",
                    pourKey = if (receiving) pourKey else 0,
                    active = i == pager.currentPage,
                )
            }
        }
        if (bottles > 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(bottles) { i ->
                    val on = i == pager.currentPage
                    val w by animateDpAsState(if (on) 18.dp else 6.dp, label = "bottleDot")
                    Box(
                        Modifier.padding(horizontal = 3.dp).height(6.dp).width(w).clip(Corners.Button)
                            .background(if (on) TsuyokuColors.Lime else TsuyokuColors.GlassBorder),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            RollingNumber(com.tsuyoku.data.Units.waterText(shownTotal), MaterialTheme.typography.displaySmall, color = TsuyokuColors.White)
            Text("  of ${com.tsuyoku.data.Units.water(log.goalMl)}", style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 7.dp))
        }
        WaveSlider(
            value = amount,
            onChange = { amount = it; saveAmount.value = it },
            onDragging = { amountDragging = it },
            min = 50, max = 1000, step = 50,
            label = "Amount to add",
            valueText = { com.tsuyoku.data.Units.water(it) },
        )
        PrimaryButton(
            "Add ${com.tsuyoku.data.Units.water(amount)}",
            textModifier = Modifier.dragBlur(amount, amountDragging),
            onClick = {
                pourKey++
                val entry = com.tsuyoku.data.WaterEntry(atMs = System.currentTimeMillis(), ml = amount)
                scope.launch { repo.add(entry) }
                com.tsuyoku.ui.components.Notices.undo("Added ${com.tsuyoku.data.Units.water(amount)}") { scope.launch { repo.delete(entry.id) } }
                // Tap for a drink; success when this one reaches the goal.
                if (total < log.goalMl && total + amount >= log.goalMl) Haptics.success(view) else Haptics.tap(view)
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
        // Goal: big centred number and the wave slider (item 25). Saved once the finger settles.
        var goal by remember(log.goalMl) { mutableIntStateOf(log.goalMl) }
        var goalDragging by remember { mutableStateOf(false) }
        LaunchedEffect(goal) { if (goal != log.goalMl) { kotlinx.coroutines.delay(500); repo.setGoal(goal) } }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            RollingNumber(com.tsuyoku.data.Units.waterText(goal), MaterialTheme.typography.displaySmall, color = TsuyokuColors.White, modifier = Modifier.dragBlur(goal, goalDragging))
            Text("${com.tsuyoku.data.Units.waterUnit} daily goal", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        }
        WaveSlider(value = goal.coerceIn(500, 5000), onChange = { goal = it }, onDragging = { goalDragging = it }, min = 500, max = 5000, step = 250, label = "Daily water goal", valueText = { com.tsuyoku.data.Units.water(it) })
        if (streak > 0) {
            Text("Goal met $streak ${if (streak == 1) "day" else "days"} in a row", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.BarIdle)
        }

        Text("Last 14 days", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
        val sel = picked
        BarChart(
            bars = history.map { (day, ml) ->
                ChartBar(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), ml, "${day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}: ${com.tsuyoku.data.Units.water(ml)}")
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
                "${if (day == today) "Today" else day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}: ${com.tsuyoku.data.Units.water(ml)}",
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
                        Text(com.tsuyoku.data.Units.water(entry.ml), style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                        Text(
                            Instant.ofEpochMilli(entry.atMs).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormat),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TsuyokuColors.Muted,
                            textAlign = TextAlign.End,
                        )
                        IconButton(onClick = {
                            Haptics.reject(view)
                            scope.launch { repo.delete(entry.id) }
                            com.tsuyoku.ui.components.Notices.undo("Deleted ${com.tsuyoku.data.Units.water(entry.ml)}") { scope.launch { repo.restore(entry) } }
                        }) { Icon(Icons.Filled.Delete, contentDescription = "Delete ${com.tsuyoku.data.Units.water(entry.ml)}", tint = TsuyokuColors.Muted) }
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

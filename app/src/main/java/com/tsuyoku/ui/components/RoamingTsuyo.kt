package com.tsuyoku.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.Goals
import com.tsuyoku.data.Units
import com.tsuyoku.data.plan
import com.tsuyoku.data.plans
import com.tsuyoku.data.WaterStats
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** What Tsuyo can tell you about today when you tap him. */
data class TsuyoStatus(
    val waterMl: Int, val waterGoalMl: Int,
    val repsToday: Int, val repGoal: Int, val repLabel: String,
    val streak: Int, val restDay: Boolean, val hour: Int,
    val minute: Int = 0,
    val glassMl: Int = 250,
    /** Today's later blocks: title and time ("6:00 PM"), soonest first. */
    val nextBlock: Pair<String, String>? = null,
    val bestSet: Int = 0,
    val weekSets: Int = 0,
    val weekReps: Int = 0,
    val unit: String = "reps",
    val daysSinceLast: Int? = null,
    val formTip: String? = null,
)

/** A line Tsuyo says, with an optional one-tap action. */
data class TsuyoTip(val text: String, val action: TsuyoTipAction? = null)
enum class TsuyoTipAction { ADD_WATER }

/** Short, kind, useful lines (never guilt): one per tap, in turn. Plain rules, tested. */
object TsuyoTips {
    /** Water goals are paced to finish by 10 PM. */
    const val WATER_BY_HOUR = 22

    fun tips(s: TsuyoStatus, water: (Int) -> String = Units::water): List<TsuyoTip> = buildList {
        val label = s.repLabel.lowercase()
        add(TsuyoTip(when {
            s.restDay -> "Rest day. Resting is how you get stronger."
            s.repGoal > 0 && s.repsToday >= s.repGoal -> "${s.repLabel} done for today: ${s.repsToday}. Nice."
            s.repGoal > 0 -> "${s.repLabel}: ${s.repsToday} of ${s.repGoal} today. ${s.repGoal - s.repsToday} to go, in any sets you like."
            s.repsToday > 0 -> "${s.repsToday} ${s.unit} of $label today."
            else -> "No $label planned today. Any you do still count."
        }))
        if (s.waterGoalMl > 0) {
            if (s.waterMl >= s.waterGoalMl) add(TsuyoTip("Water goal met today."))
            else {
                add(TsuyoTip("Water: ${water(s.waterMl)} of ${water(s.waterGoalMl)}.", TsuyoTipAction.ADD_WATER))
                val hoursLeft = WATER_BY_HOUR - s.hour - (if (s.minute >= 30) 1 else 0)
                if (hoursLeft >= 1) add(TsuyoTip("About ${water(Math.ceil((s.waterGoalMl - s.waterMl) / hoursLeft.toDouble()).toInt())} an hour gets you there by 10 PM.", TsuyoTipAction.ADD_WATER))
            }
        }
        add(TsuyoTip(s.nextBlock?.let { (t, at) -> "Next today: $t at $at." } ?: "Nothing else planned today."))
        if (s.weekSets > 0) add(TsuyoTip("This week: ${s.weekSets} ${if (s.weekSets == 1) "set" else "sets"}, ${s.weekReps} ${s.unit} of $label."))
        if (s.bestSet > 0) add(TsuyoTip("Your best $label set: ${s.bestSet} ${s.unit}."))
        add(TsuyoTip(when {
            s.streak >= 2 -> "Day ${s.streak} of your streak."
            s.daysSinceLast != null && s.daysSinceLast >= 14 -> "Welcome back. The trainer starts you a bit easier after a break."
            else -> "Log anything today and your streak starts."
        }))
        s.formTip?.let { add(TsuyoTip(it)) }
        add(TsuyoTip(when (s.hour) {
            in 5..10 -> "Morning tip: a few easy reps wake your body up."
            in 21..23, in 0..4 -> "Late: an easy stretch beats a hard set now."
            else -> "Tip: slow reps with full range count for more than fast ones."
        }))
    }

    fun lines(s: TsuyoStatus, water: (Int) -> String = Units::water): List<String> = tips(s, water).map { it.text }
    fun tip(s: TsuyoStatus, tap: Int, water: (Int) -> String = Units::water): TsuyoTip = tips(s, water).let { it[Math.floorMod(tap, it.size)] }

    /** One form cue per exercise, so a tap teaches something about what you train. */
    fun form(type: com.tsuyoku.data.ExerciseType): String = when (type) {
        com.tsuyoku.data.ExerciseType.PUSH_UP -> "Push-up form: body in one straight line, chest close to the floor."
        com.tsuyoku.data.ExerciseType.PULL_UP -> "Pull-up form: start from straight arms, chin over the bar, no swinging."
        com.tsuyoku.data.ExerciseType.SQUAT -> "Squat form: knees follow your toes, hips back like sitting in a chair."
        com.tsuyoku.data.ExerciseType.SIT_UP -> "Sit-up form: feet down, curl up slowly, don't pull on your neck."
        com.tsuyoku.data.ExerciseType.PLANK -> "Plank form: squeeze your glutes so your hips don't sag."
        com.tsuyoku.data.ExerciseType.WALL_SIT -> "Wall sit form: back flat on the wall, knees over ankles."
        com.tsuyoku.data.ExerciseType.LUNGE -> "Lunge form: front knee over the ankle, back knee toward the floor."
        com.tsuyoku.data.ExerciseType.DIP -> "Dip form: shoulders down, lower until elbows are about 90 degrees."
        com.tsuyoku.data.ExerciseType.MUSCLE_UP -> "Muscle-up tip: master pull-ups and dips first; the steps list helps."
        else -> "Tip: breathe out on the hard part of each rep."
    }
}

/**
 * Tsuyo on every tab (except Home, which has its own by the sky): he rests on the top edges of
 * boxes, buttons, sliders, chips and the water bottle's cap (the [tsuyoPerch] marks), always fully
 * on screen and clear of the tab bar, and hops to another perch when you change tabs or every
 * 30-60 s. Hidden while tabs slide. Tap him for a useful line about
 * today (some with a one-tap action, like adding water); his usual tap tricks still play. Off
 * with Settings > Tsuyo; no hopping with "remove animations".
 */
@Composable
fun RoamingTsuyo(page: Int, hidden: Boolean, perches: PerchHost, modifier: Modifier = Modifier, width: Dp = 36.dp) {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    if (!settings.tsuyo) return
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val water by container.water.log.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val reduce = rememberReduceMotion()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val view = androidx.compose.ui.platform.LocalView.current

    var tip by remember { mutableStateOf<TsuyoTip?>(null) }
    var taps by remember { mutableIntStateOf(0) }
    LaunchedEffect(tip) { if (tip != null) { delay(6_000); tip = null } }

    fun status(): TsuyoStatus {
        val today = LocalDate.now()
        val now = LocalTime.now()
        val fav = settings.favourites.first()
        val active = log.sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet() + runs.runs.map { WorkoutStats.localDate(it.startedAtMs) }
        val planned = settings.plan.plans(fav, today)
        val weekStart = today.minusDays(6)
        val week = log.sessions.filter { it.type == fav && it.reps > 0 && WorkoutStats.localDate(it.startedAtMs) >= weekStart }
        val fmt = java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT)
        val next = settings.plan.blocksOn(today).filter { (it.minuteOfDay ?: -1) > now.hour * 60 + now.minute }.minByOrNull { it.minuteOfDay!! }
        return TsuyoStatus(
            waterMl = WaterStats.totalOn(water, today), waterGoalMl = water.goalMl,
            repsToday = WorkoutStats.repsOn(log.sessions, fav, today), repGoal = if (planned) Goals.daily(fav, settings, null, today) else 0, repLabel = fav.label,
            streak = WorkoutStats.streakDays(active, today, settings.plan::isRest), restDay = settings.plan.isRest(today), hour = now.hour, minute = now.minute,
            glassMl = settings.waterAmountMl,
            nextBlock = next?.let { it.title to LocalTime.ofSecondOfDay(it.minuteOfDay!! * 60L).format(fmt) },
            bestSet = WorkoutStats.bestSet(log.sessions, fav), weekSets = week.size, weekReps = week.sumOf { it.reps },
            unit = when (fav.measure) { com.tsuyoku.data.Measure.SECONDS -> "seconds"; com.tsuyoku.data.Measure.MINUTES -> "minutes"; else -> "reps" },
            daysSinceLast = active.filter { it < today }.maxOrNull()?.let { (today.toEpochDay() - it.toEpochDay()).toInt() },
            formTip = TsuyoTips.form(fav),
        )
    }

    val density = androidx.compose.ui.platform.LocalDensity.current
    val wPx = with(density) { width.toPx() }
    val hPx = wPx * (TsuyoArt.VIEW_H + 46f) / TsuyoArt.VIEW_W
    var perchKey by remember { mutableStateOf<Any?>(null) }
    var leftEnd by remember { mutableStateOf(false) }
    var hopKey by remember { mutableIntStateOf(0) }
    // A new tab, or every 30-60 s: hop to another perch.
    LaunchedEffect(page) { delay(450); hopKey++ }
    LaunchedEffect(Unit) { while (true) { delay(30_000L + kotlin.random.Random.nextLong(30_000L)); if (tip == null) hopKey++ } }
    val pos = remember { Animatable(androidx.compose.ui.geometry.Offset.Unspecified, androidx.compose.ui.geometry.Offset.VectorConverter) }
    val hopT = remember { Animatable(1f) }
    var facingLeft by remember { mutableStateOf(false) }

    AnimatedVisibility(!hidden, modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screen = androidx.compose.ui.geometry.Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            val navBottom = with(density) { androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(this).toFloat() }
            val barTop = screen.bottom - navBottom - with(density) { (16.dp + 68.dp).toPx() }
            val minTop = with(density) { androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(this).toFloat() + 8.dp.toPx() }
            val margin = with(density) { 14.dp.toPx() }
            val fitting = perches.perches.entries.filter { Perches.fits(it.value, wPx, hPx, screen, barTop, minTop) }
            // Pick (or re-pick when ours scrolled away or the tab changed).
            LaunchedEffect(hopKey, fitting.isEmpty()) {
                val others = fitting.filter { it.key != perchKey }
                val next = (others.ifEmpty { fitting }).randomOrNull() ?: return@LaunchedEffect
                perchKey = next.key; leftEnd = kotlin.random.Random.nextBoolean()
            }
            val perch = perches.perches[perchKey]?.takeIf { Perches.fits(it, wPx, hPx, screen, barTop, minTop) }
            if (perch == null && fitting.isNotEmpty()) LaunchedEffect(Unit) { hopKey++ }
            val target = perch?.let { Perches.seat(it, wPx, hPx, leftEnd, margin) }
            LaunchedEffect(target, perchKey) {
                val t = target ?: return@LaunchedEffect
                val from = pos.value
                if (from == androidx.compose.ui.geometry.Offset.Unspecified || reduce || hopT.isRunning) { pos.snapTo(t); return@LaunchedEffect }
                if ((t - from).getDistance() < 3f * wPx && hopT.value >= 1f) { pos.snapTo(t); return@LaunchedEffect } // following a scroll
                facingLeft = t.x < from.x
                hopT.snapTo(0f)
                kotlinx.coroutines.coroutineScope {
                    launch { pos.animateTo(t, tween(750, easing = FastOutSlowInEasing)) }
                    launch { hopT.animateTo(1f, tween(750, easing = LinearEasing)) }
                }
                facingLeft = leftEnd.not() && !(perch?.center ?: false) && t.x > screen.center.x
            }
            val at = pos.value
            if (perch != null && at != androidx.compose.ui.geometry.Offset.Unspecified) {
                val lift = 4f * hopT.value * (1f - hopT.value) * with(density) { 60.dp.toPx() }
                Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(at.x.toInt(), (at.y - lift).toInt()) }.graphicsLayer { scaleX = if (facingLeft) -1f else 1f }) {
                    InteractiveTsuyo(
                        TsuyoSituation(hour = LocalTime.now().hour, date = LocalDate.now()),
                        modifier = Modifier.pointerInput(Unit) {
                            // Watches taps without taking them, so his own tap tricks still play.
                            awaitPointerEventScope {
                                while (true) {
                                    val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: continue
                                    if (!down.pressed) continue
                                    val t0 = down.uptimeMillis
                                    while (true) {
                                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                                        if (!c.pressed) { if (c.uptimeMillis - t0 < 300 && (c.position - down.position).getDistance() < 24f) { tip = TsuyoTips.tip(status(), taps); taps++ }; break }
                                    }
                                }
                            }
                        },
                        width = width,
                    )
                }
                // The tip bubble: above him (below his perch if he's near the top), on screen.
                var bubbleH by remember { mutableIntStateOf(0) }
                val bw = with(density) { 240.dp.toPx() }
                val bx = (at.x + wPx / 2 - bw / 2).coerceIn(margin, screen.right - margin - bw)
                val above = at.y - bubbleH - 6f
                val by = if (above > minTop) above else at.y + hPx + with(density) { 8.dp.toPx() }
                AnimatedVisibility(tip != null, Modifier.offset { androidx.compose.ui.unit.IntOffset(bx.toInt(), by.toInt()) }, enter = fadeIn(), exit = fadeOut()) {
                    val t = tip
                    Column(
                        Modifier.width(240.dp).onSizeChanged { bubbleH = it.height }
                            .background(TsuyokuColors.Ink, RoundedCornerShape(16.dp))
                            .border(1.dp, TsuyokuColors.Lime.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        Text(t?.text ?: "", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White, modifier = Modifier.clickable { tip = null })
                        if (t?.action == TsuyoTipAction.ADD_WATER) {
                            val ml = settings.waterAmountMl
                            Text(
                                "+ ${Units.water(ml)}",
                                style = MaterialTheme.typography.labelLarge, color = TsuyokuColors.Ink,
                                modifier = Modifier.padding(top = 8.dp).background(TsuyokuColors.Lime, RoundedCornerShape(12.dp))
                                    .clickable {
                                        Haptics.play(view, HapticKind.SUCCESS)
                                        scope.launch { container.water.add(ml) }
                                        tip = TsuyoTip("Added ${Units.water(ml)}. Nice.")
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                                    .semantics { contentDescription = "Add ${Units.water(ml)} of water" },
                            )
                        }
                    }
                }
            }
        }
    }
}

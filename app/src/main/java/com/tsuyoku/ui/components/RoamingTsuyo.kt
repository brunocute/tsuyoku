package com.tsuyoku.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import java.time.LocalDate
import java.time.LocalTime

/** What Tsuyo can tell you about today when you tap him. */
data class TsuyoStatus(
    val waterMl: Int, val waterGoalMl: Int,
    val repsToday: Int, val repGoal: Int, val repLabel: String,
    val streak: Int, val restDay: Boolean, val hour: Int,
)

/** Short, kind, useful lines (never guilt): one per tap, in turn. Plain rules, tested. */
object TsuyoTips {
    fun lines(s: TsuyoStatus, water: (Int) -> String = Units::water): List<String> = buildList {
        val label = s.repLabel.lowercase()
        when {
            s.restDay -> add("Rest day. Resting is how you get stronger.")
            s.repGoal > 0 && s.repsToday >= s.repGoal -> add("${s.repLabel} done for today: ${s.repsToday}. Nice.")
            s.repGoal > 0 -> add("${s.repLabel}: ${s.repsToday} of ${s.repGoal} today. ${s.repGoal - s.repsToday} to go, in any sets you like.")
            s.repsToday > 0 -> add("${s.repsToday} $label today.")
        }
        if (s.waterGoalMl > 0) {
            if (s.waterMl >= s.waterGoalMl) add("Water goal met today.")
            else add("Water: ${water(s.waterMl)} of ${water(s.waterGoalMl)}. A glass now helps.")
        }
        if (s.streak >= 2) add("Day ${s.streak} of your streak.")
        add(
            when (s.hour) {
                in 5..10 -> "Morning tip: a few easy reps wake your body up."
                in 21..23, in 0..4 -> "Late: an easy stretch beats a hard set now."
                else -> "Tip: slow reps with full range count for more than fast ones."
            },
        )
    }

    fun line(s: TsuyoStatus, tap: Int, water: (Int) -> String = Units::water): String = lines(s, water).let { it[Math.floorMod(tap, it.size)] }
}

/**
 * Tsuyo on every tab (except Home, which has its own by the sky): perched on the tab bar's top
 * edge in a corner, he hops to the other corner now and then when you change tabs. Tap him for a
 * useful line about today; his usual tap tricks still play. Only his small box takes touches, so
 * he never blocks anything; off with Settings > Tsuyo; no hopping with "remove animations".
 */
@Composable
fun RoamingTsuyo(page: Int, hidden: Boolean, modifier: Modifier = Modifier, width: Dp = 34.dp) {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    if (!settings.tsuyo) return
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val water by container.water.log.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val reduce = rememberReduceMotion()

    val side = remember { Animatable(1f) } // 0 = left corner, 1 = right corner
    var hopping by remember { mutableStateOf(false) }
    LaunchedEffect(page) {
        if (reduce || kotlin.random.Random.nextInt(2) == 0) return@LaunchedEffect
        delay(350)
        hopping = true
        side.animateTo(1f - side.targetValue, tween(800, easing = FastOutSlowInEasing))
        hopping = false
    }

    var tip by remember { mutableStateOf<String?>(null) }
    var taps by remember { mutableIntStateOf(0) }
    LaunchedEffect(tip) { if (tip != null) { delay(4_500); tip = null } }

    fun status(): TsuyoStatus {
        val today = LocalDate.now()
        val fav = settings.favourites.first()
        val active = log.sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet() + runs.runs.map { WorkoutStats.localDate(it.startedAtMs) }
        val planned = settings.plan.plans(fav, today)
        return TsuyoStatus(
            waterMl = WaterStats.totalOn(water, today), waterGoalMl = water.goalMl,
            repsToday = WorkoutStats.repsOn(log.sessions, fav, today), repGoal = if (planned) Goals.daily(fav, settings, null, today) else 0, repLabel = fav.label,
            streak = WorkoutStats.streakDays(active, today, settings.plan::isRest), restDay = settings.plan.isRest(today), hour = LocalTime.now().hour,
        )
    }

    AnimatedVisibility(!hidden, modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
        BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
            val inset = 22.dp
            val travel = maxWidth - inset * 2 - width
            val x = inset + travel * side.value
            // The hop: an arc over the bar while moving between corners.
            val p = side.value.let { if (side.targetValue >= 0.5f) it else 1f - it }
            val lift = if (hopping) (4f * p * (1f - p)) * 36f else 0f
            // Feet on the bar's top edge: the bar is 52 dp + 8 dp padding each side, 16 dp up.
            val barTop = 16.dp + 68.dp
            Box(Modifier.align(Alignment.BottomStart).offset(x = x).padding(bottom = barTop - 2.dp).graphicsLayer { translationY = -lift * density }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                                        if (!c.pressed) { if (c.uptimeMillis - t0 < 300 && (c.position - down.position).getDistance() < 24f) { tip = TsuyoTips.line(status(), taps); taps++ }; break }
                                    }
                                }
                            }
                        },
                        width = width,
                    )
                }
            }
            // The tip bubble, above him and clear of the bar; tap to close.
            AnimatedVisibility(tip != null, Modifier.align(Alignment.BottomStart).padding(bottom = barTop + 44.dp).offset(x = (x - 90.dp).coerceIn(12.dp, maxWidth - 252.dp)), enter = fadeIn(), exit = fadeOut()) {
                Text(
                    tip ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TsuyokuColors.White,
                    modifier = Modifier.widthIn(max = 240.dp).background(TsuyokuColors.Ink, RoundedCornerShape(16.dp))
                        .border(1.dp, TsuyokuColors.Lime.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).clickable { tip = null }
                        .padding(horizontal = 14.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

package com.tsuyoku.ui.badges

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import com.tsuyoku.appContainer
import com.tsuyoku.run.RunState
import com.tsuyoku.ui.components.Notices
import com.tsuyoku.ui.daybreak.Daybreak
import com.tsuyoku.ui.finish.FinishShow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext

/** When badges may be celebrated: never on the camera or during a walk or run. */
object BadgeTiming {
    private val busyRoutes = setOf("pushups", "pullups", "muscleups/counter", "run", "runstart", "running", "walk", "walkstart", "briskwalk", "briskwalkstart")

    fun busyRoute(route: String?): Boolean =
        route != null && (route in busyRoutes || route.startsWith("counter/") || route.startsWith("coach/") || route.startsWith("videotest/"))

    fun notice(count: Int) = if (count == 1) "1 badge from your history" else "$count badges from your history"
}

/**
 * Watches the data for newly earned badges (item 12) and celebrates them once you're off the
 * camera, out of a walk or run, and nothing else is playing. Walks and runs celebrate straight
 * after their finish animation instead (see FinishHost). The first time, badges already earned
 * from older history are filed quietly with a notice instead of a long celebration.
 */
@OptIn(FlowPreview::class)
@Composable
fun BadgeHost(route: String?, onOpen: () -> Unit) {
    val c = LocalContext.current.appContainer
    val currentRoute by rememberUpdatedState(route)
    val open by rememberUpdatedState(onOpen)
    LaunchedEffect(Unit) {
        val data = combine(c.workouts.log, c.runs.log, c.water.log, c.badges.state) { _, _, _, _ -> Unit }
        val busy = combine(
            snapshotFlow { BadgeTiming.busyRoute(currentRoute) },
            combine(FinishShow.requests, Daybreak.requests, BadgeShow.requests) { f, d, b -> f != null || d != null || b != null },
            c.runSession.snapshot,
            // An Undo (or any notice with a button) stays reachable: celebrate after it goes.
            Notices.current,
        ) { r, playing, s, n -> r || playing || (s.state == RunState.RUNNING || s.state == RunState.PAUSED) || n?.action != null }
        combine(data, busy) { _, b -> b }.debounce(1_200).collect { b ->
            if (b || BadgeCenter.working) return@collect
            if (FinishShow.due(c.runs.log.value.runs, c.settings.state.value.finishShownFor, System.currentTimeMillis()) != null) return@collect
            val statuses = withContext(Dispatchers.Default) { BadgeCenter.statuses(c) }
            if (!c.badges.value.initialised) {
                val earned = statuses.filter { it.earned }.map { it.def.id }.toSet()
                c.badges.markCelebrated(earned)
                if (earned.isNotEmpty()) Notices.show(BadgeTiming.notice(earned.size), "Open") { open() }
                return@collect
            }
            val lost = c.badges.value.celebrated - statuses.filter { it.earned }.map { it.def.id }.toSet()
            if (lost.isNotEmpty()) c.badges.forget(lost)
            val fresh = BadgeCenter.fresh(c, statuses)
            if (fresh.isEmpty()) return@collect
            c.badges.markCelebrated(fresh.map { it.def.id }.toSet())
            BadgeShow.play(BadgeShow.Request(fresh.map(BadgeCenter::item)))
        }
    }
}

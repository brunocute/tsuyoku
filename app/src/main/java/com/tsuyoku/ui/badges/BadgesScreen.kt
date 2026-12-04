package com.tsuyoku.ui.badges

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.AppContainer
import com.tsuyoku.appContainer
import com.tsuyoku.data.BadgeInput
import com.tsuyoku.data.BadgeKind
import com.tsuyoku.data.BadgeStatus
import com.tsuyoku.data.Badges
import com.tsuyoku.data.RunBests
import com.tsuyoku.data.SavedRun
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.data.plan
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.glass
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter

/** Badges from the app's data, and what to celebrate. */
object BadgeCenter {
    /** True while a finished walk or run's badges are being worked out (the watcher waits). */
    @Volatile var working = false

    fun input(c: AppContainer) = BadgeInput(
        sessions = c.workouts.log.value.sessions,
        runs = c.runs.log.value.runs,
        water = c.water.log.value,
        isRest = c.settings.state.value.plan::isRest,
        unlockedSecrets = c.badges.value.secrets,
    )

    fun statuses(c: AppContainer): List<BadgeStatus> = Badges.evaluate(input(c))

    fun item(s: BadgeStatus) = Celebration(s.def.name, s.reason, s.def.kind, s.def.tier, s.def.id, com.tsuyoku.share.ShareRoutes.badge(s.def.id))

    /** Earned and not yet celebrated. */
    fun fresh(c: AppContainer, statuses: List<BadgeStatus> = statuses(c)): List<BadgeStatus> {
        val done = c.badges.value.celebrated
        return statuses.filter { it.earned && it.def.id !in done }
    }

    /** What a just-finished walk or run earned: its personal bests, then new badges. */
    fun forRun(c: AppContainer, run: SavedRun): List<Celebration> {
        val sessions = c.workouts.log.value.sessions
        val runs = c.runs.log.value.runs
        val before = (sessions.filter { it.reps > 0 && it.startedAtMs < run.startedAtMs }.map { WorkoutStats.localDate(it.startedAtMs) } +
            runs.filter { it.startedAtMs < run.startedAtMs }.map { WorkoutStats.localDate(it.startedAtMs) }).toSet()
        val bests = RunBests.bests(run, runs, before, c.settings.state.value.plan::isRest).map {
            Celebration(it.title, it.reason, if (it.title.contains("streak")) BadgeKind.STREAK else BadgeKind.DISTANCE, com.tsuyoku.data.BadgeTier.GOLD, share = com.tsuyoku.share.ShareRoutes.run(run.id))
        }
        return bests + fresh(c).map(::item)
    }
}

/**
 * Badges (item 12): every badge, earned in colour with the day and the true reason, locked as
 * frosted glass with how far along you are. Secret ones stay hidden until earned. Tap one to
 * see it big and replay its animation (a preview: nothing changes).
 */
@Composable
fun BadgesScreen(onBack: () -> Unit) {
    val c = LocalContext.current.appContainer
    val sessions by c.workouts.log.collectAsStateWithLifecycle()
    val runs by c.runs.log.collectAsStateWithLifecycle()
    val water by c.water.log.collectAsStateWithLifecycle()
    val badgeState by c.badges.state.collectAsStateWithLifecycle()
    var statuses by remember { mutableStateOf<List<BadgeStatus>?>(null) }
    LaunchedEffect(sessions, runs, water, badgeState.secrets) { statuses = withContext(Dispatchers.Default) { BadgeCenter.statuses(c) } }
    var open by remember { mutableStateOf<BadgeStatus?>(null) }
    val openShare = com.tsuyoku.share.LocalOpenShare.current
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy") }

    ScreenScaffold(title = "Badges", onBack = onBack) { pad ->
        val list = statuses
        if (list == null) Box(Modifier.fillMaxSize().padding(pad))
        else LazyVerticalGrid(
            GridCells.Adaptive(104.dp),
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("${list.count { it.earned }} of ${list.size} earned. From your own history: sets, walks and runs, water.",
                    style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 6.dp))
            }
            val sorted = list.sortedWith(compareByDescending<BadgeStatus> { it.earned }.thenByDescending { it.earnedOn }.thenByDescending { it.progress.toFloat() / it.target })
            items(sorted, key = { it.def.id }) { s ->
                val hidden = s.def.secret && !s.earned
                Column(
                    Modifier.clip(RoundedCornerShape(20.dp)).glass(RoundedCornerShape(20.dp))
                        .clickable(role = Role.Button) { open = s }.padding(vertical = 10.dp, horizontal = 6.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (hidden) "Secret badge, locked" else if (s.earned) "${s.def.name}, earned ${s.earnedOn!!.format(fmt)}" else "${s.def.name}, locked, ${s.progress} of ${s.target}"
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BadgeMedal(s.def.kind, s.def.tier, s.earned, size = 56.dp, secret = s.def.secret)
                    Text(if (hidden) "Secret" else s.def.name, color = if (s.earned) TsuyokuColors.White else TsuyokuColors.Muted, fontSize = 12.sp,
                        textAlign = TextAlign.Center, maxLines = 2, fontWeight = if (s.earned) FontWeight.SemiBold else FontWeight.Normal)
                    if (!s.earned && !hidden && s.target > 1) {
                        Box(Modifier.padding(top = 4.dp).fillMaxWidth(0.7f).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                            Box(Modifier.fillMaxWidth(s.progress.toFloat() / s.target).height(4.dp).clip(CircleShape).background(TsuyokuColors.Lime))
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(16.dp)) }
        }
    }

    open?.let { s ->
        val hidden = s.def.secret && !s.earned
        TsuDialog(title = if (hidden) "Secret badge" else s.def.name, onDismiss = { open = null }, confirmText = "Close") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BadgeMedal(s.def.kind, s.def.tier, s.earned, size = 120.dp, secret = s.def.secret) }
            Text(
                when {
                    hidden -> "Keep going. This one shows itself when you earn it."
                    s.earned -> "${s.reason} Earned ${s.earnedOn!!.format(fmt)}."
                    else -> s.def.about + if (s.target > 1) " ${s.progress} of ${s.target} so far." else ""
                },
                color = TsuyokuColors.White, style = MaterialTheme.typography.bodyMedium,
            )
            if (s.def.beta) Text("Beta: sets counted by this camera counter, which is still being tested.", color = TsuyokuColors.Muted, fontSize = 12.sp)
            if (s.earned) androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Replay", onClick = {
                    open = null
                    BadgeShow.play(BadgeShow.Request(listOf(BadgeCenter.item(s)), preview = true))
                }, height = 44.dp, modifier = Modifier.weight(1f))
                SecondaryButton("Share", onClick = { open = null; openShare(com.tsuyoku.share.ShareRoutes.badge(s.def.id)) }, height = 44.dp, modifier = Modifier.weight(1f))
            }
        }
    }
}

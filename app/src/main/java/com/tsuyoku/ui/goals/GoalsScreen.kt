package com.tsuyoku.ui.goals

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.AppContainer
import com.tsuyoku.appContainer
import com.tsuyoku.data.Ability
import com.tsuyoku.data.ExerciseGoal
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import com.tsuyoku.trainer.Coach
import com.tsuyoku.trainer.Feel
import com.tsuyoku.trainer.GoalCoach
import com.tsuyoku.trainer.GoalStep
import com.tsuyoku.ui.components.LineIcon
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TabFrame
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.WheelPicker
import com.tsuyoku.ui.components.glass
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.components.sharedSource
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The lock chip's check (item 31): shown only while it's really true. */
object GoalPrivacy {
    fun staysOnPhone(context: Context, container: AppContainer): Boolean {
        val noAutoBackup = context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP == 0
        val notInCloud = container.backupStores.none { it.name == "goals.json" } && container.runsBackupStore.name != "goals.json"
        val abilitiesStripped = com.tsuyoku.account.BackupPrivacy.privateKeys["settings.json"]?.containsAll(listOf("abilities", "ranges")) == true
        return noAutoBackup && notInCloud && abilitiesStripped
    }
}

private fun amount(type: ExerciseType, n: Int) = if (type.measure == Measure.SECONDS) "$n s" else "$n"

/**
 * Goals (item 31, Goals.dc.html): per exercise what you can do now and your goal, a progress bar,
 * the next step with its reason and Start workout, and short "Need help?" answers. It shares one
 * plan with the trainer ([GoalCoach]) and everything stays on the phone.
 */
@Composable
fun GoalsScreen(onStart: (GoalStep) -> Unit, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val container = context.appContainer
    val log by container.goals.log.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    val workouts by container.workouts.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val teen = profile.isMinor(today)
    val private = remember { GoalPrivacy.staysOnPhone(context, container) }
    var editing by rememberSaveable { mutableStateOf<ExerciseType?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var focus by rememberSaveable { mutableStateOf<ExerciseType?>(null) }
    var help by rememberSaveable { mutableStateOf<Int?>(null) }

    val goals = log.goals
    val shown = goals.firstOrNull { it.type == focus } ?: goals.firstOrNull()
    val step = shown?.let { g ->
        GoalCoach.afterBreak(
            GoalCoach.plan(g.type, g, log.latest(g.type), Coach.lastDaySets(workouts.sessions, g.type, today), Feel.NORMAL, teen),
            Coach.lastTrained(workouts.sessions, log, g.type, today)?.let { today.toEpochDay() - it.toEpochDay() },
        )
    }

    TabFrame("Goals", onBack = onBack, trailing = {
        if (private) Row(
            Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LineIcon(LOCK, TsuyokuColors.White, size = 14.dp)
            Text("Stays on your phone", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.White)
        }
    }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (goals.isEmpty()) {
                Text(
                    "Set a goal for an exercise the camera counts. You'll see what you can do now, how far you've come, and the next small step.",
                    style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White,
                )
            }
            goals.forEach { g -> GoalCard(g, selected = g.type == shown?.type && goals.size > 1, onClick = { focus = g.type; editing = g.type }) }
            SecondaryButton("Add a goal", onClick = { adding = true }, modifier = Modifier.fillMaxWidth(), height = 50.dp)

            if (step != null && shown != null) NextStepCard(shown, step, goals, onPick = { focus = it }, onStart = { onStart(step) })

            Text("Need help?", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, modifier = Modifier.semantics { heading() })
            HELP.forEachIndexed { i, (q, a) ->
                HelpRow(q, a, open = help == i) { help = if (help == i) null else i }
            }
            Box(Modifier.height(8.dp))
        }
    }

    editing?.let { t ->
        // A goal just added may not be saved yet: the dialog opens once it is.
        val g = goals.firstOrNull { it.type == t }
        if (g != null) EditGoalDialog(g, teen, onDismiss = { editing = null }, onSave = { now, goal ->
            scope.launch {
                val why = if (now != g.canDo) "You set this on ${today.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))}." else g.canDoWhy
                container.goals.setGoal(g.copy(canDo = now, goal = goal, canDoWhy = why))
            }
            editing = null
        }, onRemove = { scope.launch { container.goals.removeGoal(t) }; editing = null })
    }
    if (adding) AddGoalDialog(
        options = ExerciseType.entries.filter { it.camera && goals.none { g -> g.type == it } },
        cantYet = settings.abilities.filterValues { it == Ability.CANT_YET }.keys,
        onDismiss = { adding = false },
    ) { t ->
        val now = GoalCoach.initialCanDo(t, settings, workouts.sessions, today, teen)
        scope.launch { container.goals.setGoal(ExerciseGoal(t, now, GoalCoach.initialGoal(t, now, teen))) }
        adding = false
        focus = t
        editing = t
    }
}

@Composable
private fun GoalCard(g: ExerciseGoal, selected: Boolean, onClick: () -> Unit) {
    val reduce = rememberReduceMotion()
    val pct by animateFloatAsState(GoalCoach.progress(g), if (reduce) tween(0) else tween(600), label = "goalPct")
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClickLabel = "Edit goal", onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${g.type.label}: ${amount(g.type, g.canDo)} now, goal ${amount(g.type, g.goal)}"
                stateDescription = "${(GoalCoach.progress(g) * 100).toInt()} percent"
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.type.label, color = TsuyokuColors.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (selected) Box(Modifier.clip(CircleShape).background(TsuyokuColors.Lime).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text("Next", color = TsuyokuColors.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text("${amount(g.type, g.canDo)} now · goal ${amount(g.type, g.goal)}", color = TsuyokuColors.Muted, fontSize = 14.sp)
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
            Box(Modifier.fillMaxWidth(pct).height(8.dp).clip(CircleShape).background(TsuyokuColors.Lime))
        }
        g.canDoWhy?.let { Text(it, color = TsuyokuColors.Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun NextStepCard(g: ExerciseGoal, step: GoalStep, goals: List<ExerciseGoal>, onPick: (ExerciseType) -> Unit, onStart: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(TsuyokuColors.Ink).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("NEXT STEP", color = TsuyokuColors.Lime, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        if (goals.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            goals.forEach { o ->
                val on = o.type == g.type
                Box(
                    Modifier.heightIn(min = 36.dp).clip(CircleShape).background(if (on) TsuyokuColors.Lime else Color.White.copy(alpha = 0.1f))
                        .clickable(role = Role.Tab) { onPick(o.type) }.padding(horizontal = 12.dp, vertical = 8.dp)
                        .semantics { stateDescription = if (on) "Selected" else "" },
                    contentAlignment = Alignment.Center,
                ) { Text(o.type.label, color = if (on) TsuyokuColors.Ink else TsuyokuColors.White, fontSize = 13.sp) }
            }
        }
        // "3 sets of 1 push-up", "3 sets of 20 seconds of plank".
        Text("${step.sets} sets of ${step.perSet} ${g.type.amount(step.perSet)}", color = TsuyokuColors.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(step.why, color = TsuyokuColors.Muted, fontSize = 14.sp)
        PrimaryButton("Start workout", onClick = onStart, modifier = Modifier.sharedSource(com.tsuyoku.ui.components.SharedKeys.CAMERA, com.tsuyoku.ui.components.Corners.Button))
    }
}

@Composable
private fun HelpRow(q: String, a: String, open: Boolean, onClick: () -> Unit) {
    val reduce = rememberReduceMotion()
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp).semantics { stateDescription = if (open) "Open" else "Closed" },
    ) {
        Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(q, color = TsuyokuColors.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (open) "−" else "+", color = TsuyokuColors.Lime, fontSize = 18.sp)
        }
        AnimatedVisibility(open, enter = if (reduce) fadeIn(tween(0)) else expandVertically() + fadeIn(), exit = if (reduce) fadeOut(tween(0)) else shrinkVertically() + fadeOut()) {
            Text(a, color = TsuyokuColors.Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun EditGoalDialog(g: ExerciseGoal, teen: Boolean, onDismiss: () -> Unit, onSave: (Int, Int) -> Unit, onRemove: () -> Unit) {
    val secs = g.type.measure == Measure.SECONDS
    val values = if (secs) (0..600 step 5).toList() else (0..200).toList()
    val goalValues = values.filter { it > 0 }
    var now by remember(g) { mutableStateOf(values.minBy { kotlin.math.abs(it - g.canDo) }) }
    var goal by remember(g) { mutableStateOf(goalValues.minBy { kotlin.math.abs(it - g.goal) }) }
    val unit = if (secs) "sec" else "reps"
    TsuDialog(title = g.type.label, onDismiss = onDismiss, confirmText = "Save", onConfirm = { onSave(now, maxOf(goal, now, 1)) }, dismissText = "Cancel") {
        Text("I can do now", color = TsuyokuColors.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        WheelPicker(values, now, { now = it }, { "$it" }, unit = unit, description = "I can do now", height = 76.dp)
        Text("My goal", color = TsuyokuColors.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        WheelPicker(goalValues, goal, { goal = it }, { "$it" }, unit = unit, description = "My goal", height = 76.dp)
        Text("Count only reps with good form. No need to push to your limit.", color = TsuyokuColors.Muted, fontSize = 13.sp)
        if (goal < now) Text("Your goal is below what you can do now, so it will be saved as ${amount(g.type, now)}.", color = TsuyokuColors.Lime, fontSize = 13.sp)
        if (teen) Text("Under 18, each set stays at ${amount(g.type, GoalCoach.cap(g.type, true))} at most.", color = TsuyokuColors.Muted, fontSize = 13.sp)
        Text("Remove this goal", color = TsuyokuColors.Muted, fontSize = 14.sp, modifier = Modifier.clickable(role = Role.Button, onClick = onRemove).padding(vertical = 8.dp))
    }
}

@Composable
private fun AddGoalDialog(options: List<ExerciseType>, cantYet: Set<ExerciseType>, onDismiss: () -> Unit, onPick: (ExerciseType) -> Unit) {
    TsuDialog(title = "Add a goal", onDismiss = onDismiss, confirmText = "Close") {
        if (options.isEmpty()) Text("Every exercise the camera counts already has a goal.", color = TsuyokuColors.White)
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { t ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).glass(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { onPick(t) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t.label, color = TsuyokuColors.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (t in cantYet) Text("not yet", color = TsuyokuColors.Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

private val HELP = listOf(
    "This is too hard" to "Try an easier version, like knee push-ups, and fewer reps. Stopping early is fine: next time starts where you stopped.",
    "I can do more" to "Tap +2 during a set. Next time starts a bit higher (never more than about 10%).",
    "Something hurts" to "Stop now. If it stays or feels sharp, tell an adult or see a doctor.",
)

/** A small padlock, 24-unit outline. */
private const val LOCK = "M7 11V8A5 5 0 0 1 17 8V11M5 11H19V20H5Z"

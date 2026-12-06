@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.tsuyoku.ui.coach

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.coach.BusyBlock
import com.tsuyoku.coach.CoachRules
import com.tsuyoku.coach.CoachSetup
import com.tsuyoku.coach.CoachWords
import com.tsuyoku.coach.Assessment
import com.tsuyoku.ui.components.AiFailedCard
import com.tsuyoku.coach.Equipment
import com.tsuyoku.coach.Feel
import com.tsuyoku.coach.FeedbackResult
import com.tsuyoku.coach.GoalReader
import com.tsuyoku.coach.GoalReading
import com.tsuyoku.coach.LadderId
import com.tsuyoku.coach.Ladders
import com.tsuyoku.coach.Limits
import com.tsuyoku.coach.Move
import com.tsuyoku.coach.MoveResult
import com.tsuyoku.coach.PushCheck
import com.tsuyoku.coach.PushVariant
import com.tsuyoku.coach.Session
import com.tsuyoku.coach.SessionKind
import com.tsuyoku.coach.StartLevel
import com.tsuyoku.coach.StepUnit
import com.tsuyoku.coach.TimeOfDay
import com.tsuyoku.coach.WeekPlan
import com.tsuyoku.coach.WeekResult
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.ui.components.LimePill
import com.tsuyoku.ui.components.OutlinePill
import com.tsuyoku.ui.components.Stepper
import com.tsuyoku.ui.components.V3Header
import com.tsuyoku.ui.components.V3IconButton
import com.tsuyoku.ui.components.V3Kicker
import com.tsuyoku.ui.components.V3Section
import com.tsuyoku.ui.components.V3Stats
import com.tsuyoku.ui.components.V3Title
import com.tsuyoku.ui.theme.V3
import com.tsuyoku.ui.theme.V3Icons
import com.tsuyoku.ui.workout.LogSetDialog
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private fun hm(min: Int, is24: Boolean): String {
    val h = min / 60 % 24; val m = min % 60
    return if (is24) "%d:%02d".format(h, m) else "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM")
}

private fun dayShort(d: DayOfWeek) = d.getDisplayName(TextStyle.SHORT, Locale.getDefault())

/** A v3 screen with a back arrow and a scrolling column of sections, plus an optional bottom bar. */
@Composable
private fun CoachFrame(title: String, onBack: () -> Unit, bottom: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(V3.Black)) {
        V3Header(title, left = { V3IconButton(V3Icons.Back, "Back", onClick = onBack) })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        if (bottom != null) Column(Modifier.fillMaxWidth().background(V3.Section).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = bottom)
    }
}

@Composable
private fun Body(text: String, muted: Boolean = true) = Text(text, style = MaterialTheme.typography.bodyMedium, color = if (muted) V3.Muted else V3.Text)

/** A big option row (Setup.dc.html): tick on the right when picked. */
@Composable
private fun Choice(text: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).background(V3.Section)
            .border(if (on) 2.dp else 0.dp, if (on) V3.Lime else V3.Section, RoundedCornerShape(14.dp))
            .clickable(role = Role.Checkbox, onClick = onClick).semantics { selected = on }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = V3.Text, modifier = Modifier.weight(1f))
        Box(Modifier.size(24.dp).clip(CircleShape).then(if (on) Modifier.background(V3.Lime) else Modifier.border(1.5.dp, V3.Outline, CircleShape)), contentAlignment = Alignment.Center) {
            if (on) Text("✓", color = V3.Black, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean = false, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp), color = if (on) V3.Black else V3.Text,
        modifier = Modifier.heightIn(min = 40.dp).clip(CircleShape).background(if (on) V3.Lime else V3.Section)
            .border(1.dp, if (on) V3.Lime else V3.Outline, CircleShape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    )
}

@Composable
private fun textColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = V3.Text, unfocusedTextColor = V3.Text, focusedBorderColor = V3.Lime, unfocusedBorderColor = V3.Outline,
    focusedLabelColor = V3.Lime, unfocusedLabelColor = V3.Muted, cursorColor = V3.Lime, focusedContainerColor = V3.Section, unfocusedContainerColor = V3.Section,
)

/** A time chosen in 15 minute steps. */
@Composable
private fun TimeStepper(label: String, min: Int, is24: Boolean, onChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = V3.Muted)
        Stepper(hm(min, is24), onMinus = { onChange(Math.floorMod(min - 15, 24 * 60)) }, onPlus = { onChange(Math.floorMod(min + 15, 24 * 60)) })
    }
}

// ---------------------------------------------------------------- Setup

private val EXAMPLES = listOf("My first pull-up by March", "20 push-ups in a row", "Run 5 km", "Get stronger", "Pull-up aur 5 km run")

/**
 * Coach setup (Setup.dc.html), one question a page: goal in your words (read on the phone),
 * equipment, busy times, when you like to train and sleep, session length, limits, then the
 * starting checks. Saving builds a week for you to approve; nothing is planned until you do.
 */
@Composable
fun CoachSetupScreen(onBack: () -> Unit, onDone: () -> Unit, onOpenRoute: (String) -> Unit = {}) {
    val context = LocalContext.current
    val container = context.appContainer
    val saved by container.coach.saved.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val old = saved.state?.setup
    val fresh = saved.state == null

    var page by rememberSaveable { mutableIntStateOf(0) }
    var text by rememberSaveable { mutableStateOf(old?.goal?.text.orEmpty()) }
    var reading by remember { mutableStateOf(old?.goal) }
    var reading_ by remember { mutableStateOf(false) }
    var equipment by remember { mutableStateOf(old?.equipment ?: setOf(Equipment.FLOOR)) }
    var busy by remember { mutableStateOf(old?.busy ?: emptyList()) }
    var sleep by rememberSaveable { mutableIntStateOf(old?.sleepMin ?: 22 * 60) }
    var preferred by remember { mutableStateOf(old?.preferred ?: TimeOfDay.ANY) }
    var length by rememberSaveable { mutableIntStateOf(old?.sessionMin ?: 20) }
    var limits by remember { mutableStateOf(old?.limits ?: Limits()) }
    // The camera check: results per exercise, and when each test was opened (to read its saved set back).
    var measured by rememberSaveable { mutableStateOf(saved.state?.measured.orEmpty().mapKeys { it.key.name }) }
    var testStarts by rememberSaveable { mutableStateOf(mapOf<String, Long>()) }
    var age by rememberSaveable { mutableIntStateOf(profile.ageYears ?: 15) }
    val log by container.workouts.log.collectAsStateWithLifecycle()
    LaunchedEffect(log, testStarts) {
        testStarts.forEach { (name, since) ->
            val got = log.sessions.filter { it.type.name == name && it.startedAtMs >= since }.maxOfOrNull { it.reps }
            if (got != null) measured = measured + (name to got)
        }
    }
    var editingBusy by remember { mutableStateOf<BusyBlock?>(null) }
    var saving by remember { mutableStateOf(false) }

    var aiError by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var fixing by remember { mutableStateOf(false) }
    // Read the goal when typing pauses. Only the on-phone AI reads it; if it fails, say so (no keyword answer).
    LaunchedEffect(text, retry) {
        if (text.isBlank()) { reading = null; aiError = null; return@LaunchedEffect }
        if (retry == 0) kotlinx.coroutines.delay(700)
        reading_ = true
        when (val r = container.coach.readGoal(text.trim())) {
            is com.tsuyoku.coach.GoalRead.Ok -> { reading = r.reading; aiError = null }
            is com.tsuyoku.coach.GoalRead.Failed -> { reading = null; aiError = r.reason }
        }
        reading_ = false
    }
    val pages = 7
    fun back() { if (page > 0) page-- else onBack() }
    BackHandler { back() }

    val q = listOf(
        "What do you want to do?" to "Type it like you would tell a friend. It's read on your phone.",
        "What can you use?" to "The coach never plans something you can't do.",
        "When are you busy?" to "School, tuition, anything fixed. Add the exact days and times.",
        "When do you like to train?" to "Sessions go in your free time, at least an hour before you sleep.",
        "How long can a session be?" to "Short and regular beats long and rare.",
        "Anything the coach should know?" to "If something hurts or a doctor has limited exercise, check with them first.",
        "Where are you starting?" to "The camera measures at least 5 exercises. One set each: stop while you could still do about 2 more.",
    )[page]
    val tests = Assessment.tests(equipment, length)
    val canGo = when (page) { 0 -> reading?.goals?.isNotEmpty() == true && !reading_; 1 -> equipment.isNotEmpty(); 6 -> tests.count { it.name in measured } >= 5; else -> true }

    CoachFrame("Set up coach", onBack = ::back, bottom = {
        LimePill(
            if (page < pages - 1) "Next" else if (saving) "Saving…" else "Build my week",
            enabled = canGo && !saving,
            onClick = {
                if (page < pages - 1) { page++; return@LimePill }
                saving = true
                scope.launch {
                    val setup = CoachSetup(reading ?: GoalReading(text), equipment, busy, sleep, preferred, length, limits, runDaily = old?.runDaily ?: false)
                    if (profile.ageYears == null) container.profile.setAge(age)
                    val m = measured.mapNotNull { (k, v) -> runCatching { com.tsuyoku.data.ExerciseType.valueOf(k) }.getOrNull()?.let { it to v } }.toMap()
                    val teen = container.profile.state.value.isMinor()
                    container.coach.saveSetup(setup, if (fresh || m != saved.state?.measured) Assessment.startLevel(m) else null, teen)
                    // Streak nudges come with the coach (they still need notifications allowed).
                    container.settings.update { it.copy(reminders = it.reminders.copy(streak = true)) }
                    container.coach.propose(best = bestSets(container))
                    saving = false
                    onDone()
                }
            },
        )
        if (page > 0) OutlinePill("Back", onClick = ::back, modifier = Modifier.fillMaxWidth())
    }) {
        V3Section(spacing = 6.dp) {
            V3Kicker("Step ${page + 1} of $pages")
            Text(q.first, style = MaterialTheme.typography.headlineSmall, color = V3.Text)
            Body(q.second)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (page) {
                0 -> {
                    OutlinedTextField(
                        value = text, onValueChange = { text = it.take(200) }, label = { Text("Your goal, in your words") },
                        modifier = Modifier.fillMaxWidth(), colors = textColors(), minLines = 2,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        EXAMPLES.forEach { e -> Chip(e) { text = e } }
                    }
                    val r = reading
                    val err = aiError
                    if (reading_) Body("Reading your goal…")
                    else if (err != null && r == null) AiFailedCard(err, fixing,
                        onFix = {
                            fixing = true
                            scope.launch {
                                val m = container.ai.activeModel()
                                aiError = if (m == null) "No model is installed. Download one in Settings, On-phone AI." else container.ai.repair(m)
                                fixing = false
                                retry++
                            }
                        },
                        onRetry = { retry++ })
                    else if (r != null) Column(
                        Modifier.fillMaxWidth().background(V3.Section, RoundedCornerShape(14.dp)).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        V3Kicker("Coach understood")
                        Text(GoalReader.understood(r), style = MaterialTheme.typography.titleMedium, color = V3.Lime)
                        Body(r.followUp ?: GoalReader.planLine(r), muted = false)
                        GoalReader.note(r)?.let { Body(it) }
                        Body("Read by the AI on your phone. Wrong? Edit your words above.")
                    }
                }
                1 -> Equipment.entries.forEach { e ->
                    Choice(e.label, e in equipment) { equipment = if (e in equipment) equipment - e else equipment + e }
                }
                2 -> {
                    busy.forEachIndexed { i, b ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).background(V3.Section, RoundedCornerShape(14.dp)).clickable(role = Role.Button) { editingBusy = b }.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(b.label, style = MaterialTheme.typography.titleSmall, color = V3.Text)
                                Body("${DayOfWeek.entries.filter { it in b.days }.joinToString(" ") { dayShort(it) }}, ${hm(b.startMin, is24)}–${hm(b.endMin, is24)}")
                            }
                            V3IconButton(V3Icons.Close, "Remove ${b.label}", onClick = { busy = busy.filterIndexed { j, _ -> j != i } })
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("+ School") { editingBusy = BusyBlock(DayOfWeek.entries.take(5).toSet(), 8 * 60, 15 * 60, "School") }
                        Chip("+ Tuition or classes") { editingBusy = BusyBlock(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), 17 * 60, 19 * 60, "Tuition") }
                        Chip("+ Sport practice") { editingBusy = BusyBlock(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), 16 * 60, 18 * 60, "Sport practice") }
                        Chip("+ Something else") { editingBusy = BusyBlock(setOf(DayOfWeek.SATURDAY), 10 * 60, 12 * 60, "Busy") }
                    }
                    if (busy.isEmpty()) Body("Nothing fixed? Leave this empty.")
                }
                3 -> {
                    TimeOfDay.entries.forEach { t -> Choice(t.label, preferred == t) { preferred = t } }
                    TimeStepper("Bedtime", sleep, is24) { sleep = it }
                }
                4 -> listOf(10, 20, 30).forEach { m -> Choice("$m minutes", length == m) { length = m } }
                5 -> {
                    Choice("All good", !limits.hurtsNow && !limits.doctor) { limits = Limits() }
                    Choice("Something hurts right now", limits.hurtsNow) { limits = limits.copy(hurtsNow = !limits.hurtsNow) }
                    Choice("A doctor has told me to limit exercise", limits.doctor) { limits = limits.copy(doctor = !limits.doctor, cleared = false) }
                    if (limits.hurtsNow || limits.doctor) Body("The coach won't plan training until you've checked with a doctor or the pain has gone. You can change this later in Edit setup.")
                    if (profile.ageYears == null) {
                        Text("How old are you?", style = MaterialTheme.typography.titleSmall, color = V3.Text)
                        Body("Under 18s get gentler limits: fewer reps per set and longer rests.")
                        Stepper("$age", unit = "years", onMinus = { age = (age - 1).coerceAtLeast(13) }, onPlus = { age = (age + 1).coerceAtMost(80) })
                    }
                }
                6 -> CameraChecks(tests, measured, profile.isMinor(),
                    onTest = { t -> testStarts = testStarts + (t.name to System.currentTimeMillis()); onOpenRoute("coach/${t.name}/1/${Assessment.testTarget(t, profile.isMinor())}") },
                    onCant = { t -> measured = measured + (t.name to 0) })
            }
        }
    }

    editingBusy?.let { b0 ->
        var b by remember(b0) { mutableStateOf(b0) }
        com.tsuyoku.ui.components.TsuDialog(
            title = "Busy time", onDismiss = { editingBusy = null }, confirmText = "Save", dismissText = "Cancel",
            onConfirm = {
                if (b.days.isNotEmpty() && b.endMin != b.startMin) busy = busy.filter { it !== b0 } + b
                editingBusy = null
            },
        ) {
            OutlinedTextField(b.label, { b = b.copy(label = it.take(30)) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = textColors())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { d -> Chip(dayShort(d), d in b.days) { b = b.copy(days = if (d in b.days) b.days - d else b.days + d) } }
            }
            TimeStepper("From", b.startMin, is24) { b = b.copy(startMin = it) }
            TimeStepper("To", b.endMin, is24) { b = b.copy(endMin = it) }
        }
    }
}

/** Best set per exercise from history, so the AI's targets grow as you do. */
internal fun bestSets(container: com.tsuyoku.AppContainer): Map<com.tsuyoku.data.ExerciseType, Int> =
    container.workouts.log.value.sessions.filter { it.reps > 0 }.groupBy { it.type }.mapValues { (_, v) -> v.maxOf { it.verifiedReps } }

/** The camera check: one set of each, read back from the saved set. "Can't yet" is a result too. */
@Composable
private fun CameraChecks(tests: List<com.tsuyoku.data.ExerciseType>, measured: Map<String, Int>, teen: Boolean, onTest: (com.tsuyoku.data.ExerciseType) -> Unit, onCant: (com.tsuyoku.data.ExerciseType) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Body("${tests.count { it.name in measured }} of ${tests.size} done. Each test ends by itself at ${if (teen) "40" else "60"} reps or 60 seconds, or tap Done.")
        tests.forEach { t ->
            val v = measured[t.name]
            Row(
                Modifier.fillMaxWidth().background(V3.Section, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t.label, style = MaterialTheme.typography.titleSmall, color = V3.Text)
                    Body(when { v == null -> "Not tested"; v <= 0 -> "Can't yet: not planned until you test again"; else -> t.amount(v) })
                }
                OutlinePill(if (v == null) "Test" else "Again", onClick = { onTest(t) }, height = 40.dp)
                if (v == null) OutlinePill("Can't", onClick = { onCant(t) }, height = 40.dp)
            }
        }
    }
}

// ---------------------------------------------------------------- Week

/** "Your week" (Coach.dc.html): the proposed or current week, busy times, the goal ladder and "Use this week". */
@Composable
fun CoachWeekScreen(onBack: () -> Unit, onSetup: () -> Unit, onSession: () -> Unit, onLadders: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val saved by container.coach.saved.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val st = saved.state
    var result by remember { mutableStateOf<WeekResult?>(null) }
    var planFixing by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    LaunchedEffect(st == null) { if (st == null) onSetup() }
    LaunchedEffect(Unit) {
        val week = container.coach.weekOf(today)
        // Build this week's proposal when nothing for this week is waiting or accepted yet.
        if (st != null && saved.pending?.weekStart != week && saved.accepted?.weekStart != week) result = container.coach.propose(today, bestSets(container))
        else if (st != null) result = CoachRules.blocked(st)?.let { WeekResult.Blocked(it) }
    }
    if (st == null) return
    val plan: WeekPlan? = saved.pending ?: saved.accepted
    val pending = saved.pending != null

    CoachFrame("Coach", onBack = onBack, bottom = if (pending) ({
        LimePill("Use this week", onClick = { scope.launch { container.coach.accept() } })
        OutlinePill("Not now", onClick = { scope.launch { container.coach.discardPending() } }, modifier = Modifier.fillMaxWidth())
    }) else null) {
        V3Section {
            Row(verticalAlignment = Alignment.CenterVertically) {
                V3Title(if (pending) "Your new week" else "Your week", 22)
                Spacer(Modifier.weight(1f))
                Text("Edit setup", style = MaterialTheme.typography.labelMedium, color = V3.Lime, modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onSetup).padding(top = 14.dp))
            }
            Body("Goal: ${GoalReader.understood(st.setup.goal)}")
            if (st.setup.busy.isNotEmpty()) Body("Busy: " + st.setup.busy.joinToString(", ") { "${it.label.lowercase()} ${hm(it.startMin, is24)}–${hm(it.endMin, is24)}" })
            when (val r = result) {
                is WeekResult.Blocked -> {
                    Body(r.reason, muted = false)
                    OutlinePill("I've been cleared / it's better", onClick = {
                        scope.launch { container.coach.setLimits(Limits(doctor = st.setup.limits.doctor, cleared = true)); result = container.coach.propose(today, bestSets(container)) }
                    }, modifier = Modifier.fillMaxWidth())
                }
                is WeekResult.AiFailed -> AiFailedCard(r.reason, planFixing,
                    onFix = {
                        planFixing = true
                        scope.launch {
                            container.ai.activeModel()?.let { container.ai.repair(it) }
                            planFixing = false
                            result = container.coach.propose(today, bestSets(container))
                        }
                    },
                    onRetry = { scope.launch { result = container.coach.propose(today, bestSets(container)) } })
                is WeekResult.NoTime -> {
                    Body("There's no free time this week with your busy times and a gap before sleep.", muted = false)
                    r.offer?.let { offer -> OutlinePill("Plan 10 minute sessions instead", onClick = { scope.launch { container.coach.proposePlan(offer) } }, modifier = Modifier.fillMaxWidth()) }
                }
                else -> {}
            }
            plan?.days?.sortedBy { it.date }?.let { days ->
                Column {
                    (0..6).map { plan.weekStart.plusDays(it.toLong()) }.forEach { d ->
                        val pd = days.firstOrNull { it.date == d }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(V3.Divider))
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(dayShort(d.dayOfWeek), style = MaterialTheme.typography.titleSmall, color = if (d == today) V3.Lime else V3.Muted, modifier = Modifier.width(52.dp))
                            Text(pd?.session?.title ?: "Rest", style = MaterialTheme.typography.titleSmall, color = if (pd?.session != null) V3.Text else V3.Muted, modifier = Modifier.weight(1f))
                            pd?.session?.let { s -> Text(listOfNotNull(pd.startMin?.let { hm(it, is24) }, "${s.minutes} min").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = V3.Muted) }
                        }
                    }
                }
            }
            if (com.tsuyoku.coach.GoalId.RUN in st.setup.goal.goals) {
                // Runs are spaced out even if you asked for every day; you can switch it, and switch back.
                Body(if (st.setup.runDaily) "You chose to run every day. Your legs need rest days to get faster; switch back any time."
                    else "Runs are never on back-to-back days (at most 3 a week), even if you asked for every day. Rest days are when you get faster.")
                OutlinePill(if (st.setup.runDaily) "Back to the safer plan" else "Run every day anyway", onClick = {
                    scope.launch { container.coach.setRunDaily(!st.setup.runDaily); result = container.coach.propose(today, bestSets(container)) }
                }, modifier = Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Exam week", style = MaterialTheme.typography.titleSmall, color = V3.Text)
                    Body("${CoachRules.EXAM_MIN} minute sessions; progress is held, not lost.")
                }
                Switch(st.examWeek, { on -> scope.launch { container.coach.setExamWeek(on); result = container.coach.propose(today, bestSets(container)) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = V3.Lime, checkedThumbColor = V3.Black, uncheckedTrackColor = V3.Divider, uncheckedBorderColor = V3.Outline, uncheckedThumbColor = V3.Muted))
            }
        }
        // The goal's ladder, as a preview.
        st.setup.goal.goals.firstNotNullOfOrNull { Ladders.forGoal(it) }?.let { id ->
            val l = st.ladder(id)
            V3Section(spacing = 8.dp) {
                V3Title("Your ${GoalReader.understood(st.setup.goal).lowercase()}")
                Ladders.steps(id).forEachIndexed { i, s ->
                    val here = l != null && i == l.step
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, style = MaterialTheme.typography.bodyLarge, color = if (here) V3.Lime else if (l != null && i < l.step) V3.Muted else V3.Text, modifier = Modifier.weight(1f))
                        Text(Move.of(s, s.passSets, s.passAmount, s.restSec, s.why).amountText, style = MaterialTheme.typography.bodySmall, color = V3.Muted)
                    }
                }
                Ladders.lockReason(id, st.setup.equipment, st)?.let { Body(it) }
                Body("Stop if something hurts.")
            }
        }
        V3Section(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinePill("Today's session", onClick = onSession, modifier = Modifier.weight(1f))
                OutlinePill("All ladders", onClick = onLadders, modifier = Modifier.weight(1f))
            }
        }
    }
}

// ---------------------------------------------------------------- Session and feedback

/** What was done for each move today, from saved sets and walks or runs. */
private fun results(session: Session, c: com.tsuyoku.AppContainer, day: LocalDate): List<MoveResult> {
    val sets = c.workouts.log.value.sessions.filter { WorkoutStats.localDate(it.startedAtMs) == day }
    val runs = c.runs.log.value.runs.filter { WorkoutStats.localDate(it.startedAtMs) == day }
    return session.moves.map { m ->
        when {
            m.exercise != null -> {
                val mine = sets.filter { it.type == m.exercise && it.reps > 0 }.sortedBy { it.startedAtMs }
                MoveResult(m.ladder, mine.map { it.reps }, lowConfidence = mine.any { it.adjusted })
            }
            m.unit == StepUnit.INTERVALS || m.unit == StepUnit.MINUTES -> {
                val kind = if (session.kind == SessionKind.WALK) com.tsuyoku.data.ActivityKind.WALK else com.tsuyoku.data.ActivityKind.RUN
                MoveResult(m.ladder, runs.filter { it.kind == kind || kind == com.tsuyoku.data.ActivityKind.WALK }.map { ((it.movingMs.takeIf { x -> x > 0 } ?: it.activeDurationMs) / 60_000).toInt() })
            }
            else -> MoveResult(m.ladder, emptyList())
        }
    }
}

/**
 * Today's session (Session.dc.html) and, after it, "Session done" (Feedback.dc.html). Each move
 * opens the camera with its sets and amount, or the hand log; the coach then learns from the
 * saved sets and how it felt.
 */
@Composable
fun CoachSessionScreen(onBack: () -> Unit, onOpenRoute: (String) -> Unit) {
    val container = LocalContext.current.appContainer
    val saved by container.coach.saved.collectAsStateWithLifecycle()
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val day = saved.accepted?.days?.firstOrNull { it.date == today }
    val session = day?.session
    val st = saved.state
    var done by rememberSaveable { mutableStateOf(false) }
    var feel by rememberSaveable { mutableStateOf<Feel?>(null) }
    var outcome by remember { mutableStateOf<FeedbackResult?>(null) }
    var logging by remember { mutableStateOf<Pair<ExerciseType, Int>?>(null) }
    var words by remember(session) { mutableStateOf<String?>(null) }
    var wordsError by remember(session) { mutableStateOf<String?>(null) }
    var wordsTry by remember { mutableIntStateOf(0) }
    var fixing by remember { mutableStateOf(false) }

    // The on-phone AI words the session. A reply that changes the plan is a failure (CoachWords.clean); no template.
    LaunchedEffect(session, wordsTry) {
        val s = session ?: return@LaunchedEffect
        when (val r = container.ai.run(CoachWords.prompt(s, st?.setup?.goal))) {
            is com.tsuyoku.trainer.AiOutcome.Ok -> {
                val t = CoachWords.clean(r.text, s, st?.setup?.goal)
                if (t != null) { words = t; wordsError = null }
                else { wordsError = "its answer changed the plan or ran long"; container.ai.recordParseFailure("The AI's session words didn't pass the checks.") }
            }
            is com.tsuyoku.trainer.AiOutcome.Failed -> wordsError = r.reason
        }
    }

    if (session == null || st == null) {
        CoachFrame("Today", onBack = onBack) {
            V3Section {
                V3Title("No session today", 22)
                Body(if (saved.accepted == null) "Approve a week first: open the coach and tap Use this week." else "Rest day. Resting is part of getting stronger.")
            }
        }
        return
    }
    val res = remember(session, log, runs) { results(session, container, today) }

    fun startMove(m: Move) {
        val t = m.exercise
        when {
            m.unit == StepUnit.INTERVALS || m.unit == StepUnit.MINUTES -> onOpenRoute(if (session.kind == SessionKind.WALK) com.tsuyoku.data.ActivityKind.WALK.route else com.tsuyoku.data.ActivityKind.RUN.route)
            t != null && t.camera -> onOpenRoute("coach/${t.name}/${m.sets}/${m.amount}")
            t != null -> logging = t to m.amount
            else -> logging = null
        }
    }

    if (done) {
        val totalReps = res.zip(session.moves).filter { (_, m) -> m.unit == StepUnit.REPS }.sumOf { (r, _) -> r.done.sum() }
        val todays = log.sessions.filter { WorkoutStats.localDate(it.startedAtMs) == today && session.moves.any { m -> m.exercise == it.type } }
        val minutes = ((todays.sumOf { (it.endedAtMs - it.startedAtMs).coerceAtLeast(0) }) / 60_000).toInt()
        val hold = res.zip(session.moves).filter { (_, m) -> m.unit == StepUnit.SECONDS }.flatMap { it.first.done }.maxOrNull()
        CoachFrame("Session done", onBack = { done = false }, bottom = {
            LimePill(if (outcome == null) "Save" else "Done", enabled = feel != null, onClick = {
                val f = feel ?: return@LimePill
                if (outcome != null) { onBack(); return@LimePill }
                scope.launch { outcome = container.coach.feedback(session, f, res, today) }
            })
        }) {
            V3Section { V3Stats(listOf("Time" to "$minutes min", "Reps" to "$totalReps", (if (hold != null) "Best hold" else "Moves") to (hold?.let { "$it s" } ?: "${res.count { it.done.isNotEmpty() }} of ${session.moves.size}"))) }
            V3Section(spacing = 10.dp) {
                V3Title("How did it feel?")
                Feel.entries.forEach { f ->
                    val on = feel == f
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).border(if (on) 2.dp else 1.5.dp, if (on) V3.Lime else V3.Outline, CircleShape)
                            .clickable(role = Role.RadioButton, enabled = outcome == null) { feel = f }.semantics { selected = on },
                        contentAlignment = Alignment.Center,
                    ) { Text(f.label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), color = V3.Text) }
                }
            }
            outcome?.let { o ->
                V3Section(spacing = 6.dp) {
                    V3Title("Next time")
                    Body(o.next, muted = false)
                    Body(o.why)
                }
            }
        }
        return
    }

    CoachFrame(session.title, onBack = onBack, bottom = {
        val next = session.moves.indices.firstOrNull { i ->
            val m = session.moves[i]
            if (m.unit == StepUnit.INTERVALS || m.unit == StepUnit.MINUTES) res[i].done.isEmpty() else res[i].done.size < m.sets
        }
        if (next != null) LimePill(if (res.all { it.done.isEmpty() }) "Start session" else "Next: ${session.moves[next].name}", glyph = V3Icons.Play, onClick = { startMove(session.moves[next]) })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (next == null || res.any { it.done.isNotEmpty() }) OutlinePill("Finish", onClick = { done = true }, modifier = Modifier.weight(1f))
            else {
                OutlinePill("Make it easier", onClick = { scope.launch { container.coach.setToday(session.copy(moves = session.moves.map { CoachRules.easier(st, it) })) } }, modifier = Modifier.weight(1f))
                OutlinePill("Short on time", onClick = { scope.launch { container.coach.setToday(CoachRules.shortOnTime(session)) } }, modifier = Modifier.weight(1f))
            }
        }
    }) {
        V3Section {
            val strength = session.kind == SessionKind.STRENGTH
            V3Stats(listOf("Time" to "${session.minutes} min", "Moves" to "${session.moves.size}", "Effort" to if (strength) "Leave 2" else "Easy"))
            Body(if (strength) "Stop each set while you could still do about 2 more." else "Easy enough to talk in short sentences. Walk whenever you need to.")
            words?.let { Body(it, muted = false) }
            val we = wordsError
            if (words == null && we != null) AiFailedCard(we, fixing,
                onFix = {
                    fixing = true
                    scope.launch {
                        container.ai.activeModel()?.let { wordsError = container.ai.repair(it) }
                        fixing = false
                        wordsTry++
                    }
                },
                onRetry = { wordsTry++ })
        }
        V3Section(spacing = 6.dp) {
            Row { V3Title("Warm-up"); Spacer(Modifier.weight(1f)); Text("${session.warmup.minutes} min", style = MaterialTheme.typography.titleSmall, color = V3.Muted) }
            Body(session.warmup.text)
        }
        session.moves.forEachIndexed { i, m ->
            val r = res[i]
            V3Section(Modifier.clickable(role = Role.Button) { startMove(m) }, spacing = 6.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V3Title("${i + 1}. ${m.name}")
                    Spacer(Modifier.weight(1f))
                    Text(m.amountText, style = MaterialTheme.typography.titleSmall, color = V3.Text)
                }
                Body(m.why)
                if (m.note.isNotEmpty()) Body(m.note)
                Body("${m.tracking} · rest ${m.restSec} s" + if (r.done.isNotEmpty()) " · done today: ${r.done.joinToString(", ")}" else "", muted = r.done.isEmpty())
                if (r.done.isEmpty() && m.exercise != null) Text(
                    "Swap", style = MaterialTheme.typography.labelMedium, color = V3.Lime,
                    modifier = Modifier.heightIn(min = 40.dp).clickable(role = Role.Button) {
                        CoachRules.swap(st, session, m, today)?.let { n -> scope.launch { container.coach.setToday(session.copy(moves = session.moves.map { if (it === m) n else it })) } }
                    }.padding(top = 10.dp),
                )
            }
        }
        V3Section(spacing = 6.dp) {
            Text(
                "Something hurts", style = MaterialTheme.typography.labelMedium, color = V3.WarnText,
                modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { feel = Feel.HURT; done = true }.padding(top = 12.dp),
            )
        }
    }
    logging?.let { (t, n) -> LogSetDialog(t, start = n, onDismiss = { logging = null }) }
}

// ---------------------------------------------------------------- Ladders

/** Skill ladders (Ladder.dc.html): every step, where you are, what unlocks next. */
@Composable
fun CoachLadderScreen(onBack: () -> Unit, onOpenRoute: (String) -> Unit) {
    val container = LocalContext.current.appContainer
    val saved by container.coach.saved.collectAsStateWithLifecycle()
    val st = saved.state
    val first = st?.setup?.goal?.goals?.firstNotNullOfOrNull { Ladders.forGoal(it) } ?: LadderId.PULL_UP
    var pick by rememberSaveable { mutableStateOf(first) }
    var logging by remember { mutableStateOf<Pair<ExerciseType, Int>?>(null) }
    val l = st?.ladder(pick)
    val lock = st?.let { Ladders.lockReason(pick, it.setup.equipment, it) }
    val steps = Ladders.steps(pick)
    val here = steps.getOrNull(l?.step ?: 0)

    CoachFrame("Skill ladders", onBack = onBack, bottom = if (lock == null && here != null && st != null) ({
        LimePill("Do this step now", onClick = {
            val t = here.exercise
            val sets = l?.sets ?: here.passSets; val amount = l?.amount ?: here.passAmount
            when {
                t != null && t.camera -> onOpenRoute("coach/${t.name}/$sets/$amount")
                t != null -> logging = t to amount
                else -> onOpenRoute(com.tsuyoku.data.ActivityKind.RUN.route)
            }
        })
    }) else null) {
        Row(Modifier.fillMaxWidth().background(V3.Section).horizontalScrollSafe()) {
            LadderId.entries.forEach { id ->
                val on = id == pick
                Column(Modifier.clickable(role = Role.Tab) { pick = id }.semantics { selected = on }.padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.heightIn(min = 41.dp), contentAlignment = Alignment.Center) { Text(id.label, style = MaterialTheme.typography.titleSmall, color = if (on) V3.Text else V3.Muted) }
                    Box(Modifier.width(48.dp).height(3.dp).background(if (on) V3.Lime else V3.Section))
                }
            }
        }
        V3Section(spacing = 0.dp) {
            steps.forEachIndexed { i, s ->
                val isDone = lock == null && l != null && i < l.step
                val now = lock == null && i == (l?.step ?: if (st == null) -1 else 0)
                val allowed = st == null || Ladders.allowed(s, st.setup.equipment)
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).then(
                            when { isDone -> Modifier.background(V3.Lime); now -> Modifier.border(2.dp, V3.Lime, CircleShape); else -> Modifier.border(1.5.dp, V3.Outline, CircleShape) },
                        ),
                        contentAlignment = Alignment.Center,
                    ) { Text(if (isDone) "✓" else "${i + 1}", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = if (isDone) V3.Black else if (now) V3.Text else V3.Muted) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall, color = if (now) V3.Text else if (isDone) V3.Muted else V3.Text)
                        Body("Pass: ${Move.of(s, s.passSets, s.passAmount, s.restSec, s.why).amountText}" + if (!allowed) " · needs equipment you don't have" else "")
                    }
                    Text(
                        when { isDone -> "Done"; now -> "You are here"; else -> "Locked" },
                        style = MaterialTheme.typography.labelMedium, color = if (now) V3.Lime else V3.Muted,
                    )
                }
                if (i < steps.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(V3.Divider))
            }
        }
        V3Section(spacing = 6.dp) {
            lock?.let { Body(it, muted = false) }
            Body("Move up after hitting the target on 2 different days with clean form. Struggle twice and you drop a step. That is normal.")
            if (st == null) Body("Set up the coach to see where you are.")
        }
    }
    logging?.let { (t, n) -> LogSetDialog(t, start = n, onDismiss = { logging = null }) }
}

@Composable
private fun Modifier.horizontalScrollSafe(): Modifier = this.horizontalScroll(rememberScrollState())

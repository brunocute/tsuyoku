package com.tsuyoku.ui.settings

import com.tsuyoku.BuildConfig

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.SlotActivity
import com.tsuyoku.data.plan
import com.tsuyoku.ui.timetable.summary
import com.tsuyoku.data.StepSource
import com.tsuyoku.steps.StepAccess
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.IconPaths
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.RoundIconButton
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.TsuHeader
import com.tsuyoku.ui.components.glass
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.setup.RiseIn
import com.tsuyoku.ui.setup.StrictnessOptions
import com.tsuyoku.ui.setup.SuggestedTimes
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.appBackground
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Settings (Settings.dc.html): rep counting strictness, step source, daily goals, the timetable,
 * weather, favourite workouts and "Run setup again". Every change saves at once. Running setup
 * again only reopens setup with your current choices; no history, goals or data are deleted.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenTimetable: () -> Unit = {}, onOpenRoute: (String) -> Unit = {}) {
    val context = LocalContext.current
    val container = context.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val water by container.water.log.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    var replacing by remember { mutableStateOf<Int?>(null) }
    var askAgain by remember { mutableStateOf(false) }
    var deletingGoals by remember { mutableStateOf(false) }

    // Walk/run detection: activity permission to notice, background location to record by itself.
    val activityPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        scope.launch { container.settings.update { it.copy(autoDetect = ok) } }
    }
    val backgroundLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        scope.launch { container.settings.update { it.copy(autoRecord = ok) } }
    }

    // Reminders ask for notification permission the first time one is turned on.
    var pendingReminder by remember { mutableStateOf<((com.tsuyoku.data.ReminderSettings) -> com.tsuyoku.data.ReminderSettings)?>(null) }
    var notificationsRefused by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val change = pendingReminder
        pendingReminder = null
        notificationsRefused = !ok
        if (ok && change != null) scope.launch { container.settings.update { it.copy(reminders = change(it.reminders)) } }
    }
    fun setReminder(turningOn: Boolean, change: (com.tsuyoku.data.ReminderSettings) -> com.tsuyoku.data.ReminderSettings) {
        if (turningOn && !com.tsuyoku.notify.Reminders.canPost(context)) {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                pendingReminder = change
                notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else notificationsRefused = true
            return
        }
        scope.launch { container.settings.update { it.copy(reminders = change(it.reminders)) } }
    }

    // Picking a step source asks for its permission, like setup; the Steps tab handles a refusal.
    val healthLauncher = rememberLauncherForActivityResult(StepAccess.healthConnectContract()) { }
    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun pickSource(source: StepSource) {
        scope.launch { container.settings.setStepSource(source) }
        Haptics.tick(view)
        when (source) {
            StepSource.HEALTH_CONNECT -> if (StepAccess.healthConnectProblem(context) == null) {
                runCatching { healthLauncher.launch(StepAccess.healthPermissions) }
            }
            StepSource.PHONE -> StepAccess.activityPermission?.let { if (!StepAccess.hasActivityPermission(context)) activityLauncher.launch(it) }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .appBackground()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TsuHeader("Settings", trailing = { RoundIconButton(IconPaths.CLOSE, "Close settings", onClick = onBack) })

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            var i = 0
            @Composable
            fun Section(title: String) = RiseIn(i++) { Heading(title) }

            Section("Account (optional)")
            AccountSection()

            Section("Rep depth")
            StrictnessOptions(settings.strictness, onPick = {
                scope.launch { container.settings.setStrictness(it) }
                Haptics.tick(view)
            }, cardHeight = 66)
            Text(
                "The default for every camera counter, from your next set. Pick a different depth for one exercise below. Each saved set keeps the depth it was counted at, and bests only compare the same depth.",
                style = MaterialTheme.typography.bodySmall,
                color = TsuyokuColors.Muted,
            )
            var depthFor by remember { mutableStateOf<com.tsuyoku.data.ExerciseType?>(null) }
            com.tsuyoku.data.ExerciseType.entries.filter { it.camera }.forEach { t ->
                val d = com.tsuyoku.data.RepDepths.of(t, settings)
                val own = settings.depths.containsKey(t)
                Row(
                    Modifier.fillMaxWidth().clip(com.tsuyoku.ui.components.Corners.Card).background(TsuyokuColors.Glass)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { depthFor = t }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t.label, style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                    Text(com.tsuyoku.data.RepDepths.describe(t, d) + if (own) "" else " (default)", style = MaterialTheme.typography.bodyMedium, color = if (own) TsuyokuColors.Lime else TsuyokuColors.Muted)
                }
            }
            SwitchRow("Live angle during a set", "A small figure in the corner shows your angle and the target while you count.", settings.liveAngle) {
                scope.launch { container.settings.setLiveAngle(it) }
            }
            depthFor?.let { t ->
                TsuDialog(title = "${t.label}: rep depth", onDismiss = { depthFor = null }) {
                    com.tsuyoku.exercise.DepthEditor(t, com.tsuyoku.data.RepDepths.of(t, settings)) { d ->
                        scope.launch { container.settings.setDepth(t, d) }
                        Haptics.tick(view)
                    }
                }
            }

            Section("Steps from")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleButton("Health Connect", settings.stepSource == StepSource.HEALTH_CONNECT, Modifier.weight(1f)) { pickSource(StepSource.HEALTH_CONNECT) }
                ToggleButton("This phone", settings.stepSource == StepSource.PHONE, Modifier.weight(1f)) { pickSource(StepSource.PHONE) }
            }

            Section("Daily goals")
            GoalWheel("Steps", StepGoals, settings.stepGoal.coerceIn(1_000, 40_000) / 500 * 500, { "%,d".format(it) }, "steps", 92.dp) {
                scope.launch { container.settings.setStepGoal(it) }
            }
            GoalWheel("Water", WaterGoals, water.goalMl.coerceIn(500, 6_000) / 250 * 250, { "%,d".format(it) }, "ml", 92.dp) {
                scope.launch { container.water.setGoal(it) }
            }

            Section("Timetable")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).glass(Corners.Card).clickable(role = Role.Button, onClick = onOpenTimetable)
                    .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Blocks and rest days", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White)
                    Text(settings.plan.summary(), style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                SecondaryButton("Edit", onClick = onOpenTimetable, height = 44.dp)
            }

            Section("My abilities")
            Text("What the camera learned from your range checks. Retest any time; your history stays as it is.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            com.tsuyoku.data.PersonalRanges.rules.keys.forEach { t ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.label, style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White)
                        Text(com.tsuyoku.data.PersonalRanges.status(t, settings), style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                    }
                    SecondaryButton(if (com.tsuyoku.data.PersonalRanges.status(t, settings) == "Not tested") "Test" else "Retest", onClick = {
                        scope.launch { container.settings.retestAbility(t); onOpenRoute("counter/${t.name}") }
                    }, height = 44.dp)
                }
            }
            Text(
                "Goals, what you can do now, range checks and what the coach learned stay on this phone. They're never in the cloud backup.",
                style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
            )
            SecondaryButton("Delete my goal data", onClick = { deletingGoals = true }, height = 44.dp)

            Section("AI coach")
            SwitchRow("AI-written messages", "When this phone can run a model. Off: the built-in messages.", settings.aiCoach) { on -> scope.launch { container.settings.setAiCoach(on) } }
            AiCoachSettings()
            if (BuildConfig.DEBUG || !container.ai.fromPlay()) {
                Section("Developer: test the AI")
                AiDebugMenu()
            }

            Section("Safety")
            com.tsuyoku.ui.safety.SafetyList()

            Section("Units")
            com.tsuyoku.ui.setup.UnitOptions()

            Section("About you")
            Text("For calorie estimates only. Stored on this phone.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            ProfileFields()
            if (profile.ageYears != null || profile.weightKg != null || profile.heightCm != null || profile.sex != null) {
                SecondaryButton("Clear details", onClick = { scope.launch { container.profile.clear() } }, height = 44.dp)
            }

            Section("Reminders")
            val r = settings.reminders
            if (notificationsRefused) {
                Row(Modifier.fillMaxWidth().glass(Corners.Card).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Notifications are off for Tsuyoku, so reminders can't show.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                    SecondaryButton("Settings", onClick = {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }, height = 44.dp)
                }
            }
            SwitchRow("Water", "Only when you're behind on your goal, at most every 2 hours, and never once it's met. +${com.tsuyoku.data.Units.water(250)} from the notification.", r.water) { on -> setReminder(on) { it.copy(water = on) } }
            if (r.water) TimeRangeRow("Between", r.waterFrom, r.waterUntil, is24, { m -> setReminder(false) { it.copy(waterFrom = m) } }, { m -> setReminder(false) { it.copy(waterUntil = m) } })
            SwitchRow("Workouts", "At the time of each block in your timetable, unless it's already done. None on rest days.", r.workouts) { on -> setReminder(on) { it.copy(workouts = on) } }
            SwitchRow("Step goal reached", "Once, when you pass your step goal.", r.stepGoal) { on -> setReminder(on) { it.copy(stepGoal = on) } }
            SwitchRow("Streak", "In the evening, only if you have a streak, nothing is logged today and it isn't a rest day.", r.streak) { on -> setReminder(on) { it.copy(streak = on) } }
            if (r.streak) TimeRangeRow("At", r.streakAt, null, is24, { m -> setReminder(false) { it.copy(streakAt = m) } }, null)
            SwitchRow("Weekly summary", "Your week in one line, on ${java.time.DayOfWeek.of(r.weeklyDay).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())}s.", r.weekly) { on -> setReminder(on) { it.copy(weekly = on) } }
            if (r.weekly) TimeRangeRow("At", r.weeklyAt, null, is24, { m -> setReminder(false) { it.copy(weeklyAt = m) } }, null)
            TimeRangeRow("Quiet hours", r.quietFrom, r.quietUntil, is24, { m -> setReminder(false) { it.copy(quietFrom = m) } }, { m -> setReminder(false) { it.copy(quietUntil = m) } })
            Text("Run controls always show while a run is recording.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)

            Section("Walks and runs")
            SwitchRow(
                "Notice walks and runs",
                "Asks \"Looks like you're running. Track it?\" after a minute of running or five of walking. Uses Android's activity recognition on this phone.",
                settings.autoDetect,
            ) { on ->
                if (on && !com.tsuyoku.detect.ActivityDetection.hasPermission(context) && android.os.Build.VERSION.SDK_INT >= 29) {
                    activityPermission.launch(android.Manifest.permission.ACTIVITY_RECOGNITION)
                } else scope.launch { container.settings.update { it.copy(autoDetect = on, autoRecord = it.autoRecord && on) } }
            }
            if (settings.autoDetect) {
                SwitchRow(
                    "Record runs automatically",
                    if (settings.autoRecord && !com.tsuyoku.detect.ActivityDetection.canAutoRecord(context))
                        "Also needs battery optimisation off for Tsuyoku (Allow on the run screen), or you'll get the question instead."
                    else "Starts recording a detected run without asking. Needs location \"Allow all the time\" and battery optimisation off.",
                    settings.autoRecord,
                ) { on ->
                    if (on && android.os.Build.VERSION.SDK_INT >= 29 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        backgroundLocation.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    } else scope.launch { container.settings.update { it.copy(autoRecord = on) } }
                }
            }

            Section("Weather")
            Row(
                Modifier.fillMaxWidth().glass(Corners.Card)
                    .clickable(role = Role.Switch) { scope.launch { container.settings.setWeatherOn(!settings.weatherOn) } }
                    .padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Show weather on Home", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White)
                    Text(
                        if (settings.weatherOn) "Uses your approximate location, rounded to about 1 km." else "Off: no location is used and no weather is requested.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TsuyokuColors.Muted,
                    )
                }
                Switch(
                    checked = settings.weatherOn,
                    onCheckedChange = { scope.launch { container.settings.setWeatherOn(it) } },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = TsuyokuColors.Ink,
                        checkedTrackColor = TsuyokuColors.Lime,
                        uncheckedThumbColor = TsuyokuColors.White,
                        uncheckedTrackColor = TsuyokuColors.GlassFaint,
                        uncheckedBorderColor = TsuyokuColors.GlassBorder,
                    ),
                )
            }

            Section("Home screen widgets")
            val widgetManager = remember { android.appwidget.AppWidgetManager.getInstance(context) }
            if (android.os.Build.VERSION.SDK_INT >= 26 && widgetManager.isRequestPinAppWidgetSupported) {
                Text("Add one straight to your home screen. You can also long-press the home screen and pick Tsuyoku.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                WidgetChoices.forEach { (label, cls) ->
                    Row(Modifier.fillMaxWidth().glass(Corners.Card).padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                        SecondaryButton("Add", onClick = {
                            runCatching { widgetManager.requestPinAppWidget(android.content.ComponentName(context, cls), null, null) }
                        }, height = 40.dp)
                    }
                }
            } else {
                Text("Long-press your home screen, choose Widgets and find Tsuyoku.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }

            Section("Feel")
            SwitchRow(
                "Haptics",
                "Light ticks, taps and a firmer buzz for saves and warnings. Works even with the phone's touch vibration off; turn it off here.",
                settings.haptics,
            ) { on ->
                if (on) { com.tsuyoku.ui.components.Haptics.enabled = true; Haptics.tick(view) }
                scope.launch { container.settings.update { it.copy(haptics = on) } }
            }
            Text("Ghost races", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White, modifier = Modifier.padding(top = 6.dp))
            Text("When you or the ghost take the lead, and at its finish. The screen and notification always show the race.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.tsuyoku.data.GhostAlert.entries.forEach { a ->
                    ToggleButton(a.label, settings.ghostAlert == a, Modifier.weight(1f), description = "Ghost race alerts: ${a.label}") {
                        scope.launch { container.settings.setGhostAlert(a) }
                    }
                }
            }
            SwitchRow("Tsuyo", "The little lime character beside the rep ring. It breathes, blinks and has a calm idle moment now and then, staying in its spot and never in the way.", settings.tsuyo) { on ->
                scope.launch { container.settings.update { it.copy(tsuyo = on) } }
            }

            if (com.tsuyoku.BuildConfig.DEBUG) {
                // Item 13 (debug builds only): every sky, changing no data.
                var skyPreview by remember { mutableStateOf(false) }
                SecondaryButton("Preview the weather sky", onClick = { skyPreview = true }, modifier = Modifier.fillMaxWidth(), height = 48.dp)
                if (skyPreview) com.tsuyoku.ui.home.SkyPreviewDialog(onDismiss = { skyPreview = false })
                // Item 14: try both mini games without waiting for GPS or a break.
                var gamePreview by remember { mutableStateOf<Int?>(null) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Tsuyo Flight", onClick = { gamePreview = 0 }, modifier = Modifier.weight(1f), height = 48.dp)
                    SecondaryButton("Block stack", onClick = { gamePreview = 1 }, modifier = Modifier.weight(1f), height = 48.dp)
                }
                gamePreview?.let { g ->
                    com.tsuyoku.ui.components.TsuDialog(title = if (g == 0) "Tsuyo Flight" else "Block stack", onDismiss = { gamePreview = null }) {
                        val m = Modifier.fillMaxWidth().height(380.dp).clip(Corners.Card).background(TsuyokuColors.Ink)
                        if (g == 0) com.tsuyoku.ui.games.TsuyoFlightGame(com.tsuyoku.ui.games.TsuyoFlight.Mode.TAP, m) else com.tsuyoku.ui.games.BlockStackGame(m.padding(12.dp))
                    }
                }
                DebugMenu()
            }

            Section("Daybreak")
            Text(
                "The celebration that plays the first time each day you meet all your goals, and briefly after each set. Previewing it changes nothing.",
                style = MaterialTheme.typography.bodySmall,
                color = TsuyokuColors.Muted,
            )
            val previewSteps = com.tsuyoku.ui.steps.rememberStepState(settings.stepSource)
            SecondaryButton("Preview Daybreak", onClick = {
                com.tsuyoku.ui.daybreak.Daybreak.play(
                    com.tsuyoku.ui.daybreak.Daybreak.Request(
                        full = true,
                        stats = com.tsuyoku.ui.daybreak.DaybreakStats.now(container, previewSteps?.history?.on(java.time.LocalDate.now())),
                        preview = true,
                    ),
                )
            }, height = 48.dp)

            Section("Lock screen during walks and runs")
            var fullScreenOk by remember { mutableStateOf(com.tsuyoku.run.LockScreenAccess.canUseFullScreen(context)) }
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                fullScreenOk = com.tsuyoku.run.LockScreenAccess.canUseFullScreen(context)
                onPauseOrDispose { }
            }
            Text(
                if (fullScreenOk) "When you wake the phone during a walk or run, big live stats show over the lock screen, with Pause and a hold-to-stop. Unlock for everything else."
                else "Android is blocking full-screen stats over the lock screen, so it shows the walk/run notification instead (same numbers, smaller). Allow \"full screen intents\" for Tsuyoku to get the big screen.",
                style = MaterialTheme.typography.bodySmall,
                color = TsuyokuColors.Muted,
            )
            if (!fullScreenOk) SecondaryButton("Allow full-screen stats", onClick = { com.tsuyoku.run.LockScreenAccess.openSettings(context) }, height = 48.dp)

            Section("Walk and run finish")
            Text(
                "Plays once after each walk or run, the next time you open the app. Previewing it uses your latest walk or run (or a made-up route if there's none) and changes nothing.",
                style = MaterialTheme.typography.bodySmall,
                color = TsuyokuColors.Muted,
            )
            SecondaryButton("Preview finish", onClick = {
                val all = container.runs.log.value.runs
                val run = all.maxByOrNull { it.endedAtMs } ?: com.tsuyoku.ui.finish.FinishShow.previewRun()
                com.tsuyoku.ui.finish.FinishShow.requests.value = com.tsuyoku.ui.finish.FinishShow.Request(
                    run, com.tsuyoku.run.FinishLines.pick(run, all), preview = true,
                )
            }, height = 48.dp)

            Section("Badges")
            Text(
                "Earned from your own history and celebrated once, never during a set or a walk or run. The preview plays your earned badges (or three examples if you have none) and changes nothing.",
                style = MaterialTheme.typography.bodySmall,
                color = TsuyokuColors.Muted,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Open badges", onClick = { onOpenRoute("badges") }, height = 48.dp, modifier = Modifier.weight(1f))
                SecondaryButton("Preview", onClick = {
                    container.appScope.launch {
                        val earned = com.tsuyoku.ui.badges.BadgeCenter.statuses(container).filter { it.earned }.sortedByDescending { it.earnedOn }.take(3)
                        val items = if (earned.isNotEmpty()) earned.map(com.tsuyoku.ui.badges.BadgeCenter::item)
                            else listOf("first_set", "run_5k", "streak_7").mapNotNull { com.tsuyoku.data.Badges.def(it) }
                                .map { com.tsuyoku.ui.badges.Celebration(it.name, "Example: ${it.about}", it.kind, it.tier) }
                        com.tsuyoku.ui.badges.BadgeShow.play(com.tsuyoku.ui.badges.BadgeShow.Request(items, preview = true))
                    }
                }, height = 48.dp, modifier = Modifier.weight(1f))
            }

            Section("Favourite workouts")
            Text("The three chips on the Workout tab. Tap one to change it.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                settings.favourites.forEachIndexed { slot, type ->
                    ToggleButton(type.chip, selected = false, modifier = Modifier.weight(1f), description = "${type.pickerLabel}, favourite ${slot + 1}. Change") { replacing = slot }
                }
            }

            Box(Modifier.padding(top = 8.dp)) {
                SecondaryButton(
                    if (askAgain) "Setup opens now" else "Run setup again",
                    onClick = {
                        askAgain = true
                        scope.launch { container.settings.runSetupAgain() }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                )
            }
            Text(
                "Setup starts from your current choices. Your history, goals and saved runs are kept.",
                style = MaterialTheme.typography.bodySmall,
                color = TsuyokuColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            // Version, so anyone reporting a problem can say which build they have.
            val versionTaps = remember { com.tsuyoku.ui.eggs.TapCounter(5, 3_000) }
            var credits by remember { mutableStateOf(false) }
            SecondaryButton("Licences", onClick = { onOpenRoute("licences") }, height = 44.dp, modifier = Modifier.padding(top = 12.dp))
            Text(
                "Tsuyoku ${com.tsuyoku.BuildConfig.VERSION_NAME} (build ${com.tsuyoku.BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.labelSmall,
                color = TsuyokuColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {
                    if (versionTaps.tap(System.currentTimeMillis())) credits = true
                },
            )
            // Item 18: tap the version 5 times.
            if (credits) Text(
                "Made by Arya, with Tsuyo keeping watch. 強く: become stronger, a little each day.",
                style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }

    if (deletingGoals) TsuDialog(
        title = "Delete goal data?", onDismiss = { deletingGoals = false }, dismissText = "Cancel", confirmText = "Delete",
        onConfirm = {
            deletingGoals = false
            scope.launch { container.goals.clear(); container.settings.clearAbilities(); container.progress.clearTrainer() }
        },
    ) {
        Text(
            "This deletes your goals, what you can do now, your range checks, and the set results the coach learned from. It can't be undone. Your workout history stays.",
            style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White,
        )
    }

    replacing?.let { slot ->
        TsuDialog(title = "Replace ${settings.favourites.getOrNull(slot)?.chip ?: ""}", onDismiss = { replacing = null }, confirmText = "Cancel") {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExerciseType.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { type ->
                        val current = settings.favourites.getOrNull(slot) == type
                        val other = !current && type in settings.favourites
                        ToggleButton(
                            type.chip,
                            selected = current,
                            modifier = Modifier.weight(1f),
                            description = type.pickerLabel + if (other) ", swaps with its slot" else "",
                        ) {
                            scope.launch { container.settings.replaceFavourite(slot, type) }
                            Haptics.tick(view)
                            replacing = null
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
internal fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp),
        color = TsuyokuColors.BarIdle,
        modifier = Modifier.padding(top = 10.dp),
    )
}

/** A 48 dp choice button: glass when off, white with ink text when on (Settings.dc.html sources). */
@Composable
internal fun ToggleButton(text: String, selected: Boolean, modifier: Modifier = Modifier, description: String = text, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) TsuyokuColors.White else Color.Transparent, tween(300), label = "toggleBg")
    val fg by animateColorAsState(if (selected) TsuyokuColors.Ink else TsuyokuColors.White, tween(300), label = "toggleFg")
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .height(48.dp)
            .pressScale(interaction)
            .clip(Corners.Chip)
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.22f), Corners.Chip)
            .clickable(interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected; contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp), color = fg, maxLines = 1)
    }
}

/** Label, lime − and + (44 dp) and a rolling value (Settings.dc.html daily goals). */
@Composable
private fun GoalRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass(Corners.Card).padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White, modifier = Modifier.weight(1f))
        LimeSquare("−", "Lower $label", onMinus)
        Box(Modifier.width(96.dp), contentAlignment = Alignment.Center) {
            RollingNumber(value, MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), color = TsuyokuColors.White)
        }
        LimeSquare("+", "Raise $label", onPlus)
    }
}

@Composable
private fun LimeSquare(text: String, description: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .width(44.dp)
            .height(44.dp)
            .pressScale(interaction)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .background(TsuyokuColors.Lime)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp), color = TsuyokuColors.Ink) }
}

/**
 * One activity's daily slot. Set: lime −/+ in 15 minute steps around the rolling time, and Clear.
 * Not set: "Set a time" (suggests one you can then adjust).
 */
@Composable
private fun TimeRow(activity: SlotActivity, minutes: Int?, is24: Boolean, onSet: (Int) -> Unit, onSuggest: () -> Unit, onClear: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).glass(Corners.Card).padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(activity.label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White)
            if (minutes != null) {
                Box(Modifier.heightIn(min = 32.dp).clickable(role = Role.Button, onClick = onClear), contentAlignment = Alignment.CenterStart) {
                    Text("${activity.minutes} min · Clear", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
            } else {
                Text("Not set", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
            }
        }
        if (minutes == null) {
            SecondaryButton("Set a time", onClick = onSuggest, height = 44.dp)
        } else {
            val t = LocalTime.of(minutes / 60, minutes % 60)
            LimeSquare("−", "${activity.label} earlier") { onSet(Math.floorMod(minutes - 15, 24 * 60)) }
            Row(Modifier.width(96.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                RollingNumber(t.format(DateTimeFormatter.ofPattern(if (is24) "H:mm" else "h:mm")), MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), color = TsuyokuColors.White)
                if (!is24) Text(if (t.hour < 12) " AM" else " PM", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 2.dp))
            }
            LimeSquare("+", "${activity.label} later") { onSet(Math.floorMod(minutes + 15, 24 * 60)) }
        }
    }
}

/** A glass row with a title, a line of explanation and a lime switch. */
@Composable
internal fun SwitchRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass(Corners.Card).clickable(role = Role.Switch) { onChange(!checked) }
            .padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White)
            Text(note, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TsuyokuColors.Ink, checkedTrackColor = TsuyokuColors.Lime,
                uncheckedThumbColor = TsuyokuColors.White, uncheckedTrackColor = TsuyokuColors.GlassFaint, uncheckedBorderColor = TsuyokuColors.GlassBorder,
            ),
        )
    }
}

/** A label and one or two times, each nudged by 30 minutes with lime − and +. */
@Composable
private fun TimeRangeRow(label: String, from: Int, until: Int?, is24: Boolean, onFrom: (Int) -> Unit, onUntil: ((Int) -> Unit)?) {
    fun fmt(m: Int): String {
        val t = LocalTime.of(m / 60, m % 60)
        return t.format(DateTimeFormatter.ofPattern(if (is24) "H:mm" else "h:mm a"))
    }
    Column(Modifier.fillMaxWidth().glass(Corners.Card).padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White)
        @Composable
        fun Stepper(m: Int, name: String, on: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
            if (until != null) Text(if (name == "start") "From" else "Until", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted, modifier = Modifier.width(44.dp))
            LimeSquare("−", "$label $name earlier") { on(Math.floorMod(m - 30, 24 * 60)) }
            Box(Modifier.width(96.dp), contentAlignment = Alignment.Center) {
                RollingNumber(fmt(m), MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = TsuyokuColors.White)
            }
            LimeSquare("+", "$label $name later") { on(Math.floorMod(m + 30, 24 * 60)) }
        }
        Stepper(from, "start", onFrom)
        if (until != null && onUntil != null) Stepper(until, "end", onUntil)
    }
}

/** The widgets, smallest first, for "Add" in Settings. */
private val WidgetChoices: List<Pair<String, Class<*>>> = listOf(
    "Quick water (1×1)" to com.tsuyoku.widgets.QuickWaterWidgetReceiver::class.java,
    "Streak (2×1)" to com.tsuyoku.widgets.StreakWidgetReceiver::class.java,
    "Water bottle (2×2)" to com.tsuyoku.water.WaterWidgetProvider::class.java,
    "Steps ring (2×2)" to com.tsuyoku.widgets.StepsRingWidgetReceiver::class.java,
    "Calories (2×2)" to com.tsuyoku.widgets.CaloriesWidgetReceiver::class.java,
    "Quick start (4×1)" to com.tsuyoku.widgets.QuickStartWidgetReceiver::class.java,
    "Today (4×2)" to com.tsuyoku.widgets.TodayWidgetReceiver::class.java,
    "Week (4×2)" to com.tsuyoku.widgets.WeekWidgetReceiver::class.java,
    "Sun and weather (4×2)" to com.tsuyoku.widgets.SkyWidgetReceiver::class.java,
    "Dashboard (4×4)" to com.tsuyoku.widgets.DashboardWidgetReceiver::class.java,
)

private val StepGoals = (1_000..40_000 step 500).toList()
private val WaterGoals = (500..6_000 step 250).toList()

/** A daily goal on a drag wheel (Settings.dc.html daily goals, as a wheel). */
@Composable
private fun GoalWheel(label: String, values: List<Int>, selected: Int, format: (Int) -> String, unit: String, itemWidth: androidx.compose.ui.unit.Dp, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().glass(Corners.Card).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TsuyokuColors.White)
        com.tsuyoku.ui.components.WheelPicker(values = values, selected = selected, onSelect = onSelect, label = format, unit = unit, itemWidth = itemWidth, description = "$label goal")
    }
}

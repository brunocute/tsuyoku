package com.tsuyoku

import com.tsuyoku.data.Profile
import com.tsuyoku.data.ProfileRepository
import android.app.Application
import android.content.Context
import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.JsonStore
import com.tsuyoku.data.SettingsRepository
import com.tsuyoku.data.WeatherRepository
import com.tsuyoku.data.ProgressRepository
import com.tsuyoku.data.ProgressState
import com.tsuyoku.data.RunLog
import com.tsuyoku.data.RunRepository
import com.tsuyoku.run.RunSession
import com.tsuyoku.data.WaterLog
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import com.tsuyoku.steps.PhoneStepLog
import com.tsuyoku.steps.StepsRepository
import kotlinx.coroutines.launch
import com.tsuyoku.data.WorkoutLog
import com.tsuyoku.data.WorkoutRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

class TsuyokuApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        com.tsuyoku.ui.eggs.Eggs.init(this)
        com.tsuyoku.notify.Reminders.removeOldChannels(this)
        container.startBackgroundSync(this)
    }
}

/** Manual dependency container: everything is local, so there's very little to wire. */
class AppContainer(private val context: Context) {
    private val dir = File(context.filesDir, "data")

    /** For work that must outlive a screen, such as saving a set when the user navigates away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val workoutsStore = JsonStore(File(dir, "workouts.json"), WorkoutLog.serializer(), WorkoutLog())
    val workouts = WorkoutRepository(workoutsStore)
    /** Old water.json (water tracking was removed): never shown, still backed up so nothing is lost. */
    private val waterStore = JsonStore(File(dir, "water.json"), WaterLog.serializer(), WaterLog())
    private val runsStore = JsonStore(File(dir, "runs.json"), RunLog.serializer(), RunLog())
    val runs = RunRepository(runsStore)
    val runSession = RunSession()
    /** A workout a shortcut asked to log by hand; the Workout tab opens it and clears this. */
    val pendingLog = kotlinx.coroutines.flow.MutableStateFlow<com.tsuyoku.data.ExerciseType?>(null)
    private val progressStore = JsonStore(File(dir, "progress.json"), ProgressState.serializer(), ProgressState())
    val progress = ProgressRepository(progressStore)
    private val settingsStore = JsonStore(File(dir, "settings.json"), AppSettings.serializer(), AppSettings())
    val settings = SettingsRepository(settingsStore)
    val weather = WeatherRepository(context.applicationContext, File(dir, "weather.json"))
    val profile = ProfileRepository(JsonStore(File(dir, "profile.json"), Profile.serializer(), Profile()))
    /** Goals and what the coach learned (item 31). Private: never in [backupStores]. */
    val goals = com.tsuyoku.data.GoalRepository(JsonStore(File(dir, "goals.json"), com.tsuyoku.data.GoalLog.serializer(), com.tsuyoku.data.GoalLog()))
    /** Which badges were celebrated and the secret ones found (item 12). Not backed up: badges come from history. */
    val badges = com.tsuyoku.data.BadgeRepository(JsonStore(File(dir, "badges.json"), com.tsuyoku.data.BadgeState.serializer(), com.tsuyoku.data.BadgeState()))
    /** What the optional cloud backup copies (item 27). Runs only with "Back up routes" on. */
    val backupStores: List<JsonStore<*>> get() = listOf(workoutsStore, waterStore, progressStore, settingsStore)
    val runsBackupStore: JsonStore<*> get() = runsStore
    /** Optional Google sign-in and cloud backup (item 27). Does nothing until Firebase is set up. */
    val account by lazy {
        com.tsuyoku.account.Account(context.applicationContext, appScope, backupStores, runsBackupStore) { settings.state.value.backupRoutes }
    }
    /** On-phone AI for the coach's words (Gemma, local only). */
    val ai by lazy { com.tsuyoku.trainer.AiCoach(context.applicationContext) }
    /** NEXT2 7: the local "would be sent" usage log. Nothing is sent anywhere. */
    val usage by lazy { com.tsuyoku.data.UsageLog(File(context.filesDir, "usage")) }
    /** NEXT2 3: after-set AI analysis, run once the camera is closed. */
    val setAi by lazy { com.tsuyoku.exercise.AfterSetAi(context.applicationContext, this) }
    /** The coach: setup, ladders and the week (TRAINER.md). Private like goals: never in [backupStores]. */
    val coach by lazy {
        com.tsuyoku.coach.CoachRepository(JsonStore(File(dir, "coach.json"), com.tsuyoku.coach.CoachSaved.serializer(), com.tsuyoku.coach.CoachSaved()), ai)
    }
    val steps = StepsRepository(context.applicationContext, JsonStore(File(dir, "steps_phone.json"), PhoneStepLog.serializer(), PhoneStepLog()))

    /** Keeps the widgets, shortcuts and background work in step with the data, whoever changed it. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun startBackgroundSync(context: Context) {
        val app = context.applicationContext
        account.start()
        appScope.launch {
            // Widgets redraw when anything they show changes (debounced so bursts redraw once).
            kotlinx.coroutines.flow.merge(workouts.log.drop(1), runs.log.drop(1), settings.state.drop(1), profile.state.drop(1))
                .debounce(500)
                .collect { com.tsuyoku.widgets.Widgets.refreshAll(app) }
        }
        // Walk/run detection is registered only while it's turned on.
        appScope.launch {
            settings.state.map { it.autoDetect }.distinctUntilChanged().collect { on ->
                if (on) com.tsuyoku.detect.ActivityDetection.register(app) else com.tsuyoku.detect.ActivityDetection.unregister(app)
            }
        }
        // The reminder check runs only while a reminder is on.
        appScope.launch {
            settings.state.map { it.reminders.anyOn }.distinctUntilChanged().collect {
                com.tsuyoku.notify.Reminders.schedule(app, it)
            }
        }
        // Launcher shortcuts follow the first favourite workout and the timetable.
        appScope.launch {
            settings.state.map { it.favourites.firstOrNull() to it.timetable }.distinctUntilChanged().collect {
                AppShortcuts.publish(app)
            }
        }
        appScope.launch {
            settings.state.map { it.haptics }.distinctUntilChanged().collect { com.tsuyoku.ui.components.Haptics.enabled = it }
        }
        appScope.launch {
            settings.state.map { it.units }.distinctUntilChanged().collect { com.tsuyoku.data.Units.system = it }
        }
        // Background step sampling runs only while "This phone" is the step source.
        appScope.launch {
            settings.state.map { it.stepSource }.distinctUntilChanged().collect { StepsRepository.schedule(app, it) }
        }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as TsuyokuApp).container

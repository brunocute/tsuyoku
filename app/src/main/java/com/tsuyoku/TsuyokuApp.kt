package com.tsuyoku

import android.app.Application
import android.content.Context
import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.JsonStore
import com.tsuyoku.data.SettingsRepository
import com.tsuyoku.data.ProgressRepository
import com.tsuyoku.data.ProgressState
import com.tsuyoku.data.RunLog
import com.tsuyoku.data.RunRepository
import com.tsuyoku.run.RunSession
import com.tsuyoku.data.WaterLog
import com.tsuyoku.data.WaterRepository
import com.tsuyoku.water.WaterWidgetProvider
import kotlinx.coroutines.flow.drop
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
        container.startBackgroundSync(this)
    }
}

/** Manual dependency container: everything is local, so there's very little to wire. */
class AppContainer(context: Context) {
    private val dir = File(context.filesDir, "data")

    /** For work that must outlive a screen, such as saving a set when the user navigates away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val workouts = WorkoutRepository(JsonStore(File(dir, "workouts.json"), WorkoutLog.serializer(), WorkoutLog()))
    val water = WaterRepository(JsonStore(File(dir, "water.json"), WaterLog.serializer(), WaterLog()))
    val runs = RunRepository(JsonStore(File(dir, "runs.json"), RunLog.serializer(), RunLog()))
    val runSession = RunSession()
    val progress = ProgressRepository(JsonStore(File(dir, "progress.json"), ProgressState.serializer(), ProgressState()))
    val settings = SettingsRepository(JsonStore(File(dir, "settings.json"), AppSettings.serializer(), AppSettings()))

    /** Keeps the home screen widget in step with the water log, whoever changed it. */
    fun startBackgroundSync(context: Context) {
        val app = context.applicationContext
        appScope.launch {
            water.log.drop(1).collect { WaterWidgetProvider.updateAll(app) }
        }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as TsuyokuApp).container

package com.tsuyoku

import android.app.Application
import android.content.Context
import com.tsuyoku.data.JsonStore
import com.tsuyoku.data.WorkoutLog
import com.tsuyoku.data.WorkoutRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

class TsuyokuApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}

/** Manual dependency container: everything is local, so there's very little to wire. */
class AppContainer(context: Context) {
    private val dir = File(context.filesDir, "data")

    /** For work that must outlive a screen, such as saving a set when the user navigates away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val workouts = WorkoutRepository(JsonStore(File(dir, "workouts.json"), WorkoutLog.serializer(), WorkoutLog()))
}

val Context.appContainer: AppContainer
    get() = (applicationContext as TsuyokuApp).container

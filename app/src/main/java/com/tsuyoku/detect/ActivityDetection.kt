package com.tsuyoku.detect

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.tsuyoku.MainActivity
import com.tsuyoku.R
import com.tsuyoku.appContainer
import com.tsuyoku.run.RunFiles
import com.tsuyoku.run.RunService
import com.tsuyoku.run.RunState
import java.util.concurrent.TimeUnit

/**
 * Walk/run detection with Android's Activity Recognition Transition API (on-device, Play
 * Services). Off until turned on in Settings. Vehicles and cycling aren't requested at all.
 */
object ActivityDetection {
    private const val PREFS = "walkrun"
    private const val WORK = "walkrun-confirm"
    const val CHANNEL = "detect"
    private const val NOTIFICATION_ID = 77

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 30, Intent(context, ActivityTransitionReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    @SuppressLint("MissingPermission")
    fun register(context: Context) {
        if (!hasPermission(context)) return
        val transitions = listOf(DetectedActivity.WALKING, DetectedActivity.RUNNING).flatMap { type ->
            listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map {
                ActivityTransition.Builder().setActivityType(type).setActivityTransition(it).build()
            }
        }
        runCatching { ActivityRecognition.getClient(context).requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), pendingIntent(context)) }
    }

    @SuppressLint("MissingPermission")
    fun unregister(context: Context) {
        if (!hasPermission(context)) return
        runCatching { ActivityRecognition.getClient(context).removeActivityTransitionUpdates(pendingIntent(context)) }
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    /** A run being recorded, or an interrupted one waiting to be resumed or saved. */
    fun runInProgress(context: Context): Boolean {
        val state = context.appContainer.runSession.snapshot.value.state
        return state == RunState.RUNNING || state == RunState.PAUSED || RunFiles.readCheckpoint(context) != null
    }

    internal fun onTransition(context: Context, activity: WalkRunDetector.Activity, enter: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val decision = if (enter) WalkRunDetector().onEnter(activity, runInProgress(context)) else WalkRunDetector().onExit()
        when (decision) {
            is WalkRunDetector.Decision.Confirm -> {
                prefs.edit().putString("current", activity.name).putLong("since", System.currentTimeMillis()).apply()
                val work = OneTimeWorkRequestBuilder<WalkRunConfirmWorker>()
                    .setInitialDelay(decision.delayMs, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf("activity" to activity.name))
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, work)
            }
            WalkRunDetector.Decision.Cancel -> {
                if (prefs.getString("current", null) == activity.name) prefs.edit().remove("current").apply()
                WorkManager.getInstance(context).cancelUniqueWork(WORK)
            }
            WalkRunDetector.Decision.Ignore -> Unit
        }
    }

    internal fun confirm(context: Context, activity: WalkRunDetector.Activity) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stillGoing = prefs.getString("current", null) == activity.name
        val recent = System.currentTimeMillis() - prefs.getLong("prompted", 0) < 30 * 60_000
        if (!WalkRunDetector().shouldPrompt(stillGoing, runInProgress(context), recent)) return
        prefs.edit().putLong("prompted", System.currentTimeMillis()).apply()
        val settings = context.appContainer.settings.value
        if (activity == WalkRunDetector.Activity.RUNNING && settings.autoRecord && canAutoRecord(context)) {
            val started = runCatching { RunService.send(context, RunService.ACTION_START, com.tsuyoku.data.ActivityKind.RUN) }.isSuccess
            if (started) return
        }
        prompt(context, activity)
    }

    /**
     * Android only lets an app start location tracking from the background when it has
     * background location ("Allow all the time") and is exempt from battery optimisation.
     */
    fun canAutoRecord(context: Context): Boolean {
        val bg = Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        val battery = context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
        return bg && battery
    }

    /** Walking is offered as a walk (switch to brisk walk on the map, or from the speed suggestion). */
    internal fun kindFor(activity: WalkRunDetector.Activity) =
        if (activity == WalkRunDetector.Activity.RUNNING) com.tsuyoku.data.ActivityKind.RUN else com.tsuyoku.data.ActivityKind.WALK

    private fun prompt(context: Context, activity: WalkRunDetector.Activity) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Walk and run detection", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Asks whether to track a walk or run it noticed"
        })
        val open = PendingIntent.getActivity(
            context, 31,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, kindFor(activity).startRoute)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val word = if (activity == WalkRunDetector.Activity.RUNNING) "running" else "out for a walk"
        val kind = kindFor(activity)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentTitle("Looks like you're $word")
            .setContentText("Track it as a ${kind.noun}? Tap to start recording.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(15 * 60_000)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) }
    }
}

class ActivityTransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!context.appContainer.settings.value.autoDetect) return
        val result = if (ActivityTransitionResult.hasResult(intent)) ActivityTransitionResult.extractResult(intent) else null
        result?.transitionEvents?.forEach { e ->
            val activity = when (e.activityType) {
                DetectedActivity.RUNNING -> WalkRunDetector.Activity.RUNNING
                DetectedActivity.WALKING -> WalkRunDetector.Activity.WALKING
                else -> return@forEach
            }
            ActivityDetection.onTransition(context, activity, e.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER)
        }
    }
}

class WalkRunConfirmWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val activity = runCatching { WalkRunDetector.Activity.valueOf(inputData.getString("activity").orEmpty()) }.getOrNull() ?: return Result.success()
        if (applicationContext.appContainer.settings.value.autoDetect) ActivityDetection.confirm(applicationContext, activity)
        return Result.success()
    }
}

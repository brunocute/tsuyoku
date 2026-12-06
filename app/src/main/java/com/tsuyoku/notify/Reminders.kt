package com.tsuyoku.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tsuyoku.MainActivity
import com.tsuyoku.R
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.DayProgressData
import com.tsuyoku.data.Goals
import com.tsuyoku.data.TimetableProgress
import com.tsuyoku.data.plan
import com.tsuyoku.ui.counterRoute
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.detect.ActivityDetection
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch

/** Posting, scheduling and actions for reminders. The decisions are in [ReminderPlanner]. */
object Reminders {
    private const val WORK = "reminders"
    private const val PREFS = "reminders"

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Runs the check every 15 minutes while any reminder is on (WorkManager keeps it across reboots). */
    fun schedule(context: Context, anyOn: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!anyOn) { wm.cancelUniqueWork(WORK); return }
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ReminderWorker>(15, TimeUnit.MINUTES).build())
        // Check once now too (turning a reminder on, app start), rather than up to 15 minutes later.
        wm.enqueueUniqueWork("$WORK-now", androidx.work.ExistingWorkPolicy.REPLACE, androidx.work.OneTimeWorkRequestBuilder<ReminderWorker>().build())
    }

    private fun channel(kind: ReminderKind) = when (kind) {
        ReminderKind.WORKOUT -> Triple("workout-reminders", "Workout reminders", "At the times in your timetable")
        ReminderKind.STEP_GOAL -> Triple("step-goal", "Step goal", "When you reach your step goal")
        ReminderKind.STREAK -> Triple("streak", "Streak", "In the evening if nothing is logged and a streak would break")
        ReminderKind.WEEKLY -> Triple("weekly", "Weekly summary", "Your week in one line")
        ReminderKind.OUTDOOR -> Triple("outdoor", "Walk and run nudges", "Asks if you'd like a walk or run. Never starts one.")
    }

    fun post(context: Context, r: Reminder) {
        if (!canPost(context)) return
        val (id, name, desc) = channel(r.kind)
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT).apply { description = desc })
        val nudge = r.kind in ReminderPlanner.NUDGES
        // NEXT2 1: a notification never opens a start route (NoAutoStart), and a tap on a nudge resets "ignored".
        fun open(route: String, code: Int) = PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, NoAutoStart.route(route)).putExtra(MainActivity.EXTRA_NUDGE, nudge)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(what: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, NudgeActionReceiver::class.java).setAction(what).putExtra("id", r.kind.ordinal + 100),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val nid = r.kind.ordinal + 100
        val b = NotificationCompat.Builder(context, id)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentTitle(r.title)
            .setContentText(r.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setContentIntent(open(r.route, 200 + r.kind.ordinal))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
        if (nudge) {
            b.setDeleteIntent(action(NudgeActionReceiver.IGNORED, 260 + r.kind.ordinal))
            b.addAction(0, "Snooze 3 h", action(NudgeActionReceiver.SNOOZE, 270 + r.kind.ordinal))
        }
        when (r.kind) {
            ReminderKind.WORKOUT -> {
                b.addAction(0, "Open", open(r.route, 210 + r.actionCode.coerceIn(0, 49)))
                b.setTimeoutAfter(60 * 60_000L)
            }
            ReminderKind.OUTDOOR -> b.setTimeoutAfter(2 * 60 * 60_000L)
            ReminderKind.STREAK -> b.setTimeoutAfter(4 * 60 * 60_000L)
            else -> Unit
        }
        runCatching { NotificationManagerCompat.from(context).notify(nid, b.build()) }
    }

    /** Gathers today's real data, asks the planner and posts what's due. */
    suspend fun check(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val c = context.appContainer
        val settings = c.settings.value
        val rs = settings.reminders
        if (!rs.anyOn) return
        val today = now.toLocalDate()
        val sessions = c.workouts.log.value.sessions
        val runs = c.runs.log.value.runs
        val history = settings.stepSource?.let { runCatching { c.steps.load(it, today).history }.getOrNull() }
        val timetable = settings.plan
        val progress = DayProgressData(
            day = today, sessions = sessions, runs = runs,
            steps = history?.on(today), stepGoal = settings.stepGoal,
            goalFor = { Goals.daily(it, settings, null, today) },
        )
        val blocks = timetable.blocksOn(today).mapNotNull { b ->
            val at = b.minuteOfDay ?: return@mapNotNull null
            val next = b.items.firstOrNull { TimetableProgress.item(it, progress) < 1f }
            BlockDue(b.id, at, b.title, b.minutes, (next ?: b.items.firstOrNull())?.route(::counterRoute) ?: "home", next == null)
        }
        val activeDays = sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet() + runs.map { WorkoutStats.localDate(it.startedAtMs) }
        val week = if (ReminderPlanner.weeklyDue(now, rs)) {
            val days = (0..6).map { today.minusDays(it.toLong()) }.toSet()
            val inWeek = sessions.filter { WorkoutStats.localDate(it.startedAtMs) in days && it.reps > 0 }
            WeekSummary(
                workoutSets = inWeek.size,
                reps = inWeek.filter { it.type.measure == com.tsuyoku.data.Measure.REPS }.sumOf { it.reps },
                runKm = runs.filter { WorkoutStats.localDate(it.startedAtMs) in days }.sumOf { it.distanceM } / 1000,
                steps = history?.let { h -> days.sumOf { h.on(it) } },
            )
        } else null
        val state = ReminderState(
            settings = rs,
            blocks = blocks,
            restToday = timetable.isRest(today),
            steps = history?.on(today),
            stepGoal = settings.stepGoal,
            // Same streak as Home: days with counted or logged reps, or a run.
            streakDays = WorkoutStats.streakDays(activeDays, today) { d -> timetable.isRest(d) || c.coach.saved.value.accepted?.days?.any { it.date == d && it.session == null } == true },
            loggedToday = today in activeDays,
            week = week,
        )
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sent = ReminderPlanner.prune(prefs.getStringSet("sent", emptySet()).orEmpty(), today)
        val nudgeKeys = listOf("block-", "streak-", "outdoor-")
        val minute = now.hour * 60 + now.minute
        val busy = c.coach.saved.value.state?.setup?.busy.orEmpty().any { b -> now.dayOfWeek in b.days && minute in b.startMin until b.endMin }
        val withNudges = state.copy(
            outdoorPref = settings.outdoor,
            movedOutdoorToday = runs.any { WorkoutStats.localDate(it.startedAtMs) == today },
            busyNow = busy,
            nudgesToday = sent.count { k -> nudgeKeys.any { k.startsWith(it) } && k.contains(today.toString()) },
            nowMs = System.currentTimeMillis(),
        )
        val due = ReminderPlanner.plan(now, withNudges, sent)
        due.forEach { post(context, it) }
        prefs.edit().putStringSet("sent", sent + due.map { it.key }).apply()
    }

    /** Water reminders were removed (5 Dec): drops their old notification channel, if any. */
    fun removeOldChannels(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java).deleteNotificationChannel("water-reminders") }
    }
}

/** Snooze and "ignored" on nudges (NEXT2 1). Swiping a nudge away counts as ignored; 3 in a row go quiet. */
class NudgeActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.appContainer
        val change: (com.tsuyoku.data.ReminderSettings) -> com.tsuyoku.data.ReminderSettings = when (intent.action) {
            SNOOZE -> { s -> NudgeLimits.snooze(s, System.currentTimeMillis() + 3 * 60 * 60_000L) }
            IGNORED -> NudgeLimits::ignored
            else -> return
        }
        if (intent.action == SNOOZE) NotificationManagerCompat.from(context).cancel(intent.getIntExtra("id", 0))
        val pending = goAsync()
        c.appScope.launch { try { c.settings.update { it.copy(reminders = change(it.reminders)) } } finally { pending.finish() } }
    }

    companion object {
        const val SNOOZE = "com.tsuyoku.notify.SNOOZE"
        const val IGNORED = "com.tsuyoku.notify.IGNORED"
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { Reminders.check(applicationContext) }
        return Result.success()
    }
}

/** After a reboot: re-register walk/run detection (Activity Recognition forgets it). Reminders are WorkManager work, which survives. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val s = context.appContainer.settings.value
        if (s.autoDetect) ActivityDetection.register(context)
        Reminders.schedule(context, s.reminders.anyOn)
    }
}


package com.tsuyoku

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.ui.counterRoute

/**
 * Long-press shortcuts on the launcher icon: start your first favourite workout, start a run or a walk,
 * log water, steps. They open screens the same way widgets and notifications do (the route
 * extra), skip the intro, show setup first if needed, and never end a run or set in progress.
 * Republished whenever the favourites change.
 */
object AppShortcuts {
    fun publish(context: Context, favourite: ExerciseType) {
        fun intent(route: String) = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun shortcut(id: String, short: String, long: String, icon: Int, route: String, rank: Int) =
            ShortcutInfoCompat.Builder(context, id)
                .setShortLabel(short)
                .setLongLabel(long)
                .setIcon(IconCompat.createWithResource(context, icon))
                .setIntent(intent(route))
                .setRank(rank)
                .build()
        // Camera workouts open the counter; hand-logged ones open the Workout tab's log dialog.
        val workoutRoute = counterRoute(favourite) ?: "log/${favourite.name}"
        val name = favourite.label.lowercase()
        val list = listOf(
            shortcut("workout", "Start $name", "Start $name", R.drawable.ic_shortcut_workout, workoutRoute, 0),
            shortcut("run", "Start run", "Open the map ready for a run", R.drawable.ic_shortcut_run, "running", 1),
            shortcut("walk", "Start walk", "Open the map ready for a walk", R.drawable.ic_shortcut_run, "walk", 2),
            shortcut("water", "Log water", "Log water", R.drawable.ic_shortcut_water, "tab/WATER", 3),
            shortcut("steps", "Steps", "Today's steps", R.drawable.ic_shortcut_steps, "tab/STEPS", 4),
        )
        // Launchers show 4-5; the lowest-ranked (steps) is dropped when there's no room.
        val max = runCatching { ShortcutManagerCompat.getMaxShortcutCountPerActivity(context) }.getOrDefault(4).coerceAtLeast(1)
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, list.take(max)) }
    }
}

package com.tsuyoku

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.ItemKind
import com.tsuyoku.data.TimetableBlock
import com.tsuyoku.data.plan
import com.tsuyoku.ui.counterRoute

/**
 * Long-press shortcuts on the launcher icon: today's next timetable block (if any), start your
 * first favourite workout, start a run or a walk, steps. They open screens the same way widgets and notifications do (the route
 * extra), skip the intro, show setup first if needed, and never end a run or set in progress.
 * Republished whenever the favourites or the timetable change, and each time the app comes to the front.
 */
object AppShortcuts {
    /** Publishes for the current settings: the favourite, and today's next timetable block. */
    fun publish(context: Context) {
        val s = context.appContainer.settings.value
        val fav = s.favourites.firstOrNull() ?: return
        val now = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
        val blocks = s.plan.blocksOn(java.time.LocalDate.now()).filter { it.items.isNotEmpty() }.sortedBy { it.minuteOfDay ?: Int.MAX_VALUE }
        val next = blocks.firstOrNull { (it.minuteOfDay ?: Int.MAX_VALUE) + it.minutes > now } ?: blocks.firstOrNull()
        publish(context, fav, next)
    }

    /** [next]: today's next timetable block, shown first and opening its first activity (none on rest days). */
    fun publish(context: Context, favourite: ExerciseType, next: TimetableBlock? = null) {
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
        val list = listOfNotNull(
            next?.let { b ->
                val first = b.items.first()
                val icon = when (first.kind) {
                    ItemKind.STEPS -> R.drawable.ic_shortcut_steps
                    ItemKind.EXERCISE -> R.drawable.ic_shortcut_workout
                    else -> R.drawable.ic_shortcut_run
                }
                shortcut("block", b.title.take(24), "Next in your timetable: ${b.title}", icon, first.route(::counterRoute), -1)
            },
            shortcut("workout", "Start $name", "Start $name", R.drawable.ic_shortcut_workout, workoutRoute, 0),
            shortcut("run", "Start run", "Open the map ready for a run", R.drawable.ic_shortcut_run, "running", 1),
            shortcut("walk", "Start walk", "Open the map ready for a walk", R.drawable.ic_shortcut_run, "walk", 2),
            shortcut("steps", "Steps", "Today's steps", R.drawable.ic_shortcut_steps, "tab/STEPS", 4),
        )
        // Launchers show 4-5; the lowest-ranked (steps) is dropped when there's no room.
        val max = runCatching { ShortcutManagerCompat.getMaxShortcutCountPerActivity(context) }.getOrDefault(4).coerceAtLeast(1)
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, list.take(max)) }
        // A "Log water" shortcut pinned before water tracking was removed now says so instead of opening.
        runCatching { ShortcutManagerCompat.disableShortcuts(context, listOf("water"), "Water tracking was removed from Tsuyoku") }
    }
}

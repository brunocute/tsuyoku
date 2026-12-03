package com.tsuyoku.water

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.tsuyoku.MainActivity
import com.tsuyoku.R
import com.tsuyoku.appContainer
import com.tsuyoku.data.WaterStats
import java.time.LocalDate

/**
 * Home screen widget: today's water total against the goal, with a one-tap +250 ml button.
 * The button broadcasts back to this provider, which writes to the same local store the app
 * uses; the app's container pushes widget refreshes whenever the water log changes.
 */
class WaterWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_ADD) {
            val ml = intent.getIntExtra(EXTRA_ML, DEFAULT_ADD_ML)
            val pending = goAsync()
            Thread {
                try {
                    // Updating the store triggers a widget refresh through AppContainer.
                    context.appContainer.water.addBlocking(ml)
                    updateAll(context)
                } finally {
                    pending.finish()
                }
            }.start()
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_ADD = "com.tsuyoku.water.ADD"
        const val EXTRA_ML = "ml"
        const val DEFAULT_ADD_ML = 250

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WaterWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val log = context.appContainer.water.value
            val total = WaterStats.totalOn(log, LocalDate.now())
            val percent = (WaterStats.progress(total, log.goalMl) * 100).toInt()

            val addIntent = Intent(context, WaterWidgetProvider::class.java)
                .setAction(ACTION_ADD)
                .putExtra(EXTRA_ML, DEFAULT_ADD_ML)
            val addPending = PendingIntent.getBroadcast(
                context, 0, addIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val openIntent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, "water")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val openPending = PendingIntent.getActivity(
                context, 1, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            for (id in ids) {
                val views = RemoteViews(context.packageName, R.layout.widget_water).apply {
                    setTextViewText(R.id.widget_water_total, "$total ml")
                    setTextViewText(R.id.widget_water_goal, "of ${log.goalMl} ml · $percent%")
                    setProgressBar(R.id.widget_water_progress, 100, percent, false)
                    setOnClickPendingIntent(R.id.widget_water_add, addPending)
                    setOnClickPendingIntent(R.id.widget_water_root, openPending)
                }
                manager.updateAppWidget(id, views)
            }
        }
    }
}

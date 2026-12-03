package com.tsuyoku.water

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.tsuyoku.widgets.BottleWidget
import com.tsuyoku.widgets.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The original water widget, keeping its class name so widgets already on a home screen keep
 * working: now the bottle widget (level, total and +250 ml) drawn with Glance.
 */
class WaterWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BottleWidget()

    companion object {
        /** Kept for callers from before the widget set: refreshes every Tsuyoku widget. */
        fun updateAll(context: Context) {
            CoroutineScope(Dispatchers.Default).launch { Widgets.refreshAll(context.applicationContext) }
        }
    }
}

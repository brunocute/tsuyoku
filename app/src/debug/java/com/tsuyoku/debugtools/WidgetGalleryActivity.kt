package com.tsuyoku.debugtools

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Debug only. Hosts each Tsuyoku widget at its target sizes so they can be checked on an
 * emulator whose launcher can't be driven. Needs `adb shell appwidget grantbind --package com.tsuyoku`.
 * Optional extra "page" (0..2) picks which widgets to show so each fits on screen.
 */
class WidgetGalleryActivity : Activity() {
    private lateinit var host: AppWidgetHost

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = AppWidgetHost(this, 4242)
        val manager = AppWidgetManager.getInstance(this)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 60, 24, 24); setBackgroundColor(Color.rgb(40, 50, 60)) }
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
        val all = listOf(
            Triple("com.tsuyoku.widgets.QuickWaterWidgetReceiver", 70, 70),
            Triple("com.tsuyoku.widgets.StreakWidgetReceiver", 160, 70),
            Triple("com.tsuyoku.water.WaterWidgetProvider", 160, 160),
            Triple("com.tsuyoku.widgets.StepsRingWidgetReceiver", 160, 160),
            Triple("com.tsuyoku.widgets.CaloriesWidgetReceiver", 160, 160),
            Triple("com.tsuyoku.widgets.QuickStartWidgetReceiver", 330, 70),
            Triple("com.tsuyoku.widgets.TodayWidgetReceiver", 330, 160),
            Triple("com.tsuyoku.widgets.WeekWidgetReceiver", 330, 160),
            Triple("com.tsuyoku.widgets.SkyWidgetReceiver", 330, 160),
            Triple("com.tsuyoku.widgets.DashboardWidgetReceiver", 330, 330),
        )
        val page = intent.getIntExtra("page", 0)
        val shown = when (page) { 0 -> all.subList(0, 5); 1 -> all.subList(5, 8); else -> all.subList(8, 10) }
        for ((cls, w, h) in shown) {
            val id = host.allocateAppWidgetId()
            val ok = manager.bindAppWidgetIdIfAllowed(id, ComponentName(this, cls))
            column.addView(TextView(this).apply { text = cls.substringAfterLast('.') + if (ok) "" else " (not bound: grantbind first)"; setTextColor(Color.WHITE) })
            if (!ok) continue
            val info = manager.getAppWidgetInfo(id)
            val view = host.createView(this, id, info)
            val opts = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
            }
            manager.updateAppWidgetOptions(id, opts)
            column.addView(view, LinearLayout.LayoutParams(dp(w), dp(h)).apply { bottomMargin = dp(12) })
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onStart() { super.onStart(); host.startListening() }
    override fun onStop() { super.onStop(); host.stopListening() }
}

package com.tsuyoku.widgets

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tsuyoku.MainActivity
import com.tsuyoku.R
import com.tsuyoku.appContainer
import com.tsuyoku.data.Calories
import com.tsuyoku.ui.counterRoute
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

// ---------------- Shared look ----------------

private val White = ColorProvider(Color.White)
private val Muted = ColorProvider(Color(0xFFD5D6FF))
private val InkText = ColorProvider(Color(0xFF12103A))
private val LimeC = ColorProvider(Color(0xFFD4FF4F))
private val Track = ColorProvider(Color(0x33FFFFFF))

private fun style(size: TextUnit, color: ColorProvider = White, bold: Boolean = true) =
    TextStyle(color = color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)

private fun openIntent(context: Context, route: String) =
    Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

/** The app's indigo gradient card that every widget sits on (readable on light or dark wallpapers). */
@Composable
private fun Card(route: String?, padding: Int = 12, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var m = GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_background)).cornerRadius(20.dp).padding(padding.dp)
    if (route != null) m = m.clickable(actionStartActivity(openIntent(context, route)))
    Box(m) { content() }
}

@Composable
private fun LimeButton(label: String, onAdd: Boolean, route: String? = null, modifier: GlanceModifier = GlanceModifier) {
    val context = LocalContext.current
    val action = if (onAdd) actionRunCallback<AddWaterAction>() else actionStartActivity(openIntent(context, route ?: "home"))
    Box(
        modifier.height(40.dp).background(ImageProvider(R.drawable.widget_button)).cornerRadius(18.dp).clickable(action),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = style(14.sp, InkText)) }
}

@Composable
private fun Bar(label: String, value: String, fraction: Float) {
    Column(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = style(12.sp, Muted, bold = false), modifier = GlanceModifier.defaultWeight())
            Text(value, style = style(13.sp))
        }
        LinearProgressIndicator(progress = fraction, modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp), color = LimeC, backgroundColor = Track)
    }
}

private fun fmt(n: Int) = String.format(Locale.getDefault(), "%,d", n)


// ---------------- Actions ----------------

/** "+${com.tsuyoku.data.Units.water(250)}" on any widget: logs a glass in the app's own store; widgets refresh from the data change. */
class AddWaterAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.appContainer.water.add(250)
        Widgets.refreshAll(context)
    }
}

// ---------------- Widgets ----------------

abstract class TsuWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = WidgetData.load(context)
        provideContent { Content(data) }
    }
    @Composable abstract fun Content(d: WidgetData)
}

/** 1. Quick add water, 1x1. */
class QuickWaterWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        Box(
            GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_background)).cornerRadius(20.dp).clickable(actionRunCallback<AddWaterAction>()),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(ImageProvider(R.drawable.ic_shortcut_water), contentDescription = "Add ${com.tsuyoku.data.Units.water(250)} of water", modifier = GlanceModifier.size(34.dp))
                Text("+250", style = style(13.sp))
                Text("${fmt(d.waterMl)} ml", style = style(10.sp, Muted, bold = false))
            }
        }
    }
}

/** 2. Water bottle with level and +250 ml, 2x2 (the original water widget, restyled). */
class BottleWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        val wide = LocalSize.current.width > 200.dp
        Card("water") {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(WidgetArt.bottle(d.waterFraction)), contentDescription = "Bottle ${(d.waterFraction * 100).toInt()} percent full",
                    modifier = GlanceModifier.width(if (wide) 64.dp else 48.dp).fillMaxHeight())
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text("Water", style = style(12.sp, Muted, bold = false))
                    Text(fmt(d.waterMl), style = style(if (wide) 30.sp else 24.sp))
                    Text("of ${com.tsuyoku.data.Units.water(d.waterGoal)}", style = style(12.sp, Muted, bold = false))
                    Spacer(GlanceModifier.height(8.dp))
                    LimeButton("+${com.tsuyoku.data.Units.water(250)}", onAdd = true, modifier = GlanceModifier.fillMaxWidth())
                }
            }
        }
    }
}

/** 3. Steps ring, 2x2. */
class StepsRingWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        Card("tab/STEPS") {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(ImageProvider(WidgetArt.ring(d.stepFraction)), contentDescription = null, modifier = GlanceModifier.fillMaxSize())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!d.stepsSetUp) {
                        Text("Steps", style = style(14.sp))
                        Text("Set up in the app", style = style(10.sp, Muted, bold = false))
                    } else {
                        Text(fmt(d.steps ?: 0), style = style(22.sp))
                        Text("of ${fmt(d.stepGoal)} steps", style = style(10.sp, Muted, bold = false))
                    }
                }
            }
        }
    }
}

/** 4. Streak, 2x1. */
class StreakWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        val tall = LocalSize.current.height > 90.dp
        Card("home", padding = 10) {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Text(d.streak.toString(), style = style(if (tall) 40.sp else 26.sp, LimeC), maxLines = 1)
                Spacer(GlanceModifier.width(10.dp))
                Column {
                    Text("day streak", style = style(14.sp), maxLines = 1)
                    Text(
                        when {
                            d.skippedToday -> "Skipped today"
                            d.restToday -> "Rest day"
                            d.nextBlock != null -> "Next: ${d.nextBlock}"
                            d.streak == 0 -> "Log a set to start"
                            d.favReps > 0 -> "Done today"
                            else -> "Keep it going"
                        },
                        style = style(11.sp, Muted, bold = false), maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 5. Quick start bar: workout, walk/brisk walk/run (the kind picked last), water. 4x1. */
class QuickStartWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        val context = LocalContext.current
        val workoutRoute = counterRoute(d.favourite) ?: "log/${d.favourite.name}"
        Card(null, padding = 8) {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                LimeButton(d.favourite.chip, onAdd = false, route = workoutRoute, modifier = GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(6.dp))
                Box(GlanceModifier.defaultWeight().height(40.dp).background(ImageProvider(R.drawable.widget_glass)).cornerRadius(18.dp)
                    .clickable(actionStartActivity(openIntent(context, d.activityKind.route))), contentAlignment = Alignment.Center) { Text(d.activityKind.label, style = style(14.sp), maxLines = 1) }
                Spacer(GlanceModifier.width(6.dp))
                Box(GlanceModifier.defaultWeight().height(40.dp).background(ImageProvider(R.drawable.widget_glass)).cornerRadius(18.dp)
                    .clickable(actionRunCallback<AddWaterAction>()), contentAlignment = Alignment.Center) { Text("+${com.tsuyoku.data.Units.water(250)}", style = style(14.sp)) }
            }
        }
    }
}

/** 6. Today overview, 4x2. */
class TodayWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        Card("home") {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Today", style = style(15.sp), modifier = GlanceModifier.defaultWeight())
                    Text("${d.streak} day streak", style = style(12.sp, LimeC))
                }
                Bar(d.favourite.label, d.favText, d.favFraction)
                Bar("Water", com.tsuyoku.data.Units.water(d.waterMl), d.waterFraction)
                Bar("Steps", if (d.stepsSetUp) fmt(d.steps ?: 0) else "Not set up", d.stepFraction)
                Text(d.kcal?.let { "Calories: ${Calories.format(it.total)} active" } ?: "Calories: add your details in Settings", style = style(12.sp, Muted, bold = false))
            }
        }
    }
}

/** 7. Weekly workout blocks like the Workout tab, 4x2. */
class WeekWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        Card("tab/WORKOUT") {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(d.favourite.label, style = style(14.sp), modifier = GlanceModifier.defaultWeight())
                    Text("${d.week.sumOf { it.second }} this week", style = style(12.sp, Muted, bold = false))
                }
                Spacer(GlanceModifier.height(6.dp))
                if (d.week.all { it.second == 0 }) {
                    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No ${d.favourite.label.lowercase()} this week yet", style = style(12.sp, Muted, bold = false))
                    }
                } else {
                    Image(ImageProvider(WidgetArt.weekBlocks(d.week.map { it.second })), contentDescription = "Last 7 days of ${d.favourite.label}",
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight())
                    Row(GlanceModifier.fillMaxWidth()) {
                        d.week.forEach { (day, _) ->
                            Text(day.dayOfWeek.getDisplayName(JTextStyle.NARROW, Locale.getDefault()), style = style(10.sp, Muted, bold = false), modifier = GlanceModifier.defaultWeight())
                        }
                    }
                }
            }
        }
    }
}

/** 8. Sun arc with weather, 4x2 (from the weather Home already loaded; no requests of its own). */
class SkyWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        val t = DateTimeFormatter.ofPattern("H:mm")
        Card("home") {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    when {
                        !d.weatherOn -> { Text("Weather off", style = style(16.sp)); Text("Turn it on in Settings", style = style(11.sp, Muted, bold = false)) }
                        d.tempC == null -> { Text("No weather yet", style = style(15.sp)); Text("Open Tsuyoku to load it", style = style(11.sp, Muted, bold = false)) }
                        else -> {
                            Text(com.tsuyoku.data.Units.temp(d.tempC.toDouble()), style = style(30.sp))
                            Text(listOfNotNull(d.condition, d.place).joinToString(" · "), style = style(12.sp, Muted, bold = false), maxLines = 1)
                        }
                    }
                    if (d.sunrise != null && d.sunset != null) Text("Sunrise ${d.sunrise.format(t)}  Sunset ${d.sunset.format(t)}", style = style(11.sp, Muted, bold = false))
                }
                Image(ImageProvider(WidgetArt.sunArc(d.sunrise, d.sunset, d.now)), contentDescription = null, modifier = GlanceModifier.width(150.dp).fillMaxHeight())
            }
        }
    }
}

/** 9. Calories burned, 2x2. */
class CaloriesWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        Card("calories") {
            Column(GlanceModifier.fillMaxSize()) {
                Text("Calories", style = style(12.sp, Muted, bold = false))
                val k = d.kcal
                if (k == null) {
                    Text("Add your details", style = style(16.sp))
                    Text("Age, height, weight and sex, in Settings", style = style(11.sp, Muted, bold = false))
                } else {
                    Text(Calories.format(k.total).removePrefix("about "), style = style(26.sp))
                    Text("active today (estimate)", style = style(11.sp, Muted, bold = false))
                    Spacer(GlanceModifier.height(6.dp))
                    if (k.runs >= 1) Text("Walk/run ${Math.round(k.runs)}", style = style(11.sp, bold = false))
                    if (k.steps >= 1) Text("Steps ${Math.round(k.steps)}", style = style(11.sp, bold = false))
                    if (k.strength + k.loggedCardio >= 1) Text("Workouts ${Math.round(k.strength + k.loggedCardio)}", style = style(11.sp, bold = false))
                }
            }
        }
    }
}

/** 10. Full dashboard, 4x4. */
class DashboardWidget : TsuWidget() {
    @Composable override fun Content(d: WidgetData) {
        val context = LocalContext.current
        Card("home") {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tsuyoku", style = style(16.sp), modifier = GlanceModifier.defaultWeight())
                    Text("${d.streak} day streak", style = style(12.sp, LimeC))
                }
                Spacer(GlanceModifier.height(6.dp))
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.defaultWeight().fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Image(ImageProvider(WidgetArt.ring(d.stepFraction)), contentDescription = null, modifier = GlanceModifier.fillMaxSize())
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (d.stepsSetUp) fmt(d.steps ?: 0) else "–", style = style(18.sp))
                            Text("steps", style = style(10.sp, Muted, bold = false))
                        }
                    }
                    Image(ImageProvider(WidgetArt.bottle(d.waterFraction)), contentDescription = "Water", modifier = GlanceModifier.width(56.dp).fillMaxHeight())
                    Column(GlanceModifier.defaultWeight().padding(start = 8.dp)) {
                        Text(d.favText, style = style(18.sp))
                        Text(d.favourite.label.lowercase(), style = style(10.sp, Muted, bold = false))
                        Spacer(GlanceModifier.height(4.dp))
                        Text(com.tsuyoku.data.Units.waterText(d.waterMl), style = style(18.sp))
                        Text("${com.tsuyoku.data.Units.waterUnit} water", style = style(10.sp, Muted, bold = false))
                        Spacer(GlanceModifier.height(4.dp))
                        Text(d.kcal?.let { Calories.format(it.total).removePrefix("about ") } ?: "–", style = style(14.sp))
                        Text("active, estimate", style = style(10.sp, Muted, bold = false))
                    }
                }
                Spacer(GlanceModifier.height(8.dp))
                Row(GlanceModifier.fillMaxWidth()) {
                    LimeButton(d.favourite.chip, onAdd = false, route = counterRoute(d.favourite) ?: "log/${d.favourite.name}", modifier = GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(6.dp))
                    Box(GlanceModifier.defaultWeight().height(40.dp).background(ImageProvider(R.drawable.widget_glass)).cornerRadius(18.dp)
                        .clickable(actionStartActivity(openIntent(context, d.activityKind.route))), contentAlignment = Alignment.Center) { Text(d.activityKind.label, style = style(14.sp), maxLines = 1) }
                    Spacer(GlanceModifier.width(6.dp))
                    Box(GlanceModifier.defaultWeight().height(40.dp).background(ImageProvider(R.drawable.widget_glass)).cornerRadius(18.dp)
                        .clickable(actionRunCallback<AddWaterAction>()), contentAlignment = Alignment.Center) { Text("+${com.tsuyoku.data.Units.water(250)}", style = style(14.sp)) }
                }
            }
        }
    }
}

// ---------------- Receivers (one per widget, as Android needs) ----------------

class QuickWaterWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = QuickWaterWidget() }
class StepsRingWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = StepsRingWidget() }
class StreakWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = StreakWidget() }
class QuickStartWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = QuickStartWidget() }
class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }
class WeekWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = WeekWidget() }
class SkyWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = SkyWidget() }
class CaloriesWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = CaloriesWidget() }
class DashboardWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = DashboardWidget() }

object Widgets {
    private val all: List<GlanceAppWidget> get() = listOf(
        QuickWaterWidget(), BottleWidget(), StepsRingWidget(), StreakWidget(), QuickStartWidget(),
        TodayWidget(), WeekWidget(), SkyWidget(), CaloriesWidget(), DashboardWidget(),
    )

    /** Redraws every placed Tsuyoku widget (only ones on the home screen do any work). */
    suspend fun refreshAll(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        for (w in all) {
            if (manager.getGlanceIds(w.javaClass).isNotEmpty()) runCatching { w.updateAll(context) }
        }
    }
}

private suspend fun GlanceAppWidget.updateAll(context: Context) {
    val manager = GlanceAppWidgetManager(context)
    manager.getGlanceIds(javaClass).forEach { update(context, it) }
}


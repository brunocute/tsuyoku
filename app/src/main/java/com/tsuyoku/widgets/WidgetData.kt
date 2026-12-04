package com.tsuyoku.widgets

import android.content.Context
import com.tsuyoku.appContainer
import com.tsuyoku.data.Calories
import com.tsuyoku.data.DayProgressData
import com.tsuyoku.data.TimetableProgress
import com.tsuyoku.data.plan
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Goals
import com.tsuyoku.data.plans
import com.tsuyoku.data.WaterStats
import com.tsuyoku.data.WeatherParse
import com.tsuyoku.data.WorkoutStats
import java.time.LocalDate
import java.time.LocalTime

/** Everything the widgets show, read from the app's own saved data (never sample data). */
data class WidgetData(
    val waterMl: Int,
    val waterGoal: Int,
    val favourite: ExerciseType,
    val favReps: Int,
    val favGoal: Int,
    val steps: Int?,
    val stepGoal: Int,
    val stepsSetUp: Boolean,
    val streak: Int,
    val kcal: Calories.Breakdown?,
    /** Last 7 days of the favourite workout, oldest first. */
    val week: List<Pair<LocalDate, Int>>,
    val weatherOn: Boolean,
    val tempC: Double?,
    val condition: String?,
    val sunrise: LocalTime?,
    val sunset: LocalTime?,
    val now: LocalTime,
    /** The kind last picked on the map (the widget's walk/run button opens that). */
    val activityKind: com.tsuyoku.data.ActivityKind = com.tsuyoku.data.ActivityKind.RUN,
    /** Where the weather is for: the picked place's name, or the current location's town. */
    val place: String? = null,
    /** Today is a timetable rest day. */
    val restToday: Boolean = false,
    val skippedToday: Boolean = false,
    /** Today's next unfinished timetable block, if any. */
    val nextBlock: String? = null,
) {
    val waterFraction: Float get() = (waterMl.toFloat() / waterGoal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val stepFraction: Float get() = ((steps ?: 0).toFloat() / stepGoal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val favFraction: Float get() = if (favGoal <= 0) 0f else (favReps.toFloat() / favGoal).coerceIn(0f, 1f)
    /** "12/40" when planned today, else just "12". */
    val favText: String get() = if (favGoal > 0) "$favReps/$favGoal" else "$favReps"

    companion object {
        suspend fun load(context: Context): WidgetData {
            val c = context.appContainer
            val today = LocalDate.now()
            val s = c.settings.value
            val water = c.water.log.value
            val sessions = c.workouts.log.value.sessions
            val runs = c.runs.log.value.runs
            val fav = s.favourites.firstOrNull() ?: ExerciseType.PUSH_UP
            val history = s.stepSource?.let { runCatching { c.steps.load(it, today).history }.getOrNull() }
            val activeDays = sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet() + runs.map { WorkoutStats.localDate(it.startedAtMs) }
            val timetable = s.plan
            val progress = DayProgressData(
                day = today, sessions = sessions, runs = runs,
                waterMl = WaterStats.totalOn(water, today), waterGoalMl = water.goalMl,
                steps = history?.on(today), stepGoal = s.stepGoal,
                goalFor = { Goals.daily(it, s, null, today) },
            )
            val next = timetable.blocksOn(today).sortedBy { it.minuteOfDay ?: Int.MAX_VALUE }
                .firstOrNull { TimetableProgress.block(it, progress) < 1f }
            // The picked place's forecast (or current location's), with sun and moon in its local time.
            val weather = if (s.weatherOn) c.weather.cachedFor(s.weatherPlace) else null
            val placeNow = weather?.localNow()
            val astro = weather?.astro(placeNow?.toLocalDate() ?: today)
            return WidgetData(
                waterMl = WaterStats.totalOn(water, today),
                waterGoal = water.goalMl,
                favourite = fav,
                favReps = WorkoutStats.repsOn(sessions, fav, today),
                // Item 17: 0 (no goal shown) unless the favourite is planned today.
                favGoal = if (s.plan.plans(fav, today)) Goals.daily(fav, s, null, today) else 0,
                steps = history?.on(today),
                stepGoal = s.stepGoal,
                stepsSetUp = s.stepSource != null && history != null,
                streak = WorkoutStats.streakDays(activeDays, today, timetable::isRest),
                kcal = Calories.forDay(today, c.profile.value, runs, sessions, history?.on(today)),
                week = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { it to WorkoutStats.repsOn(sessions, fav, it) },
                weatherOn = s.weatherOn,
                tempC = weather?.tempC,
                condition = weather?.condition,
                sunrise = WeatherParse.time(astro?.sunrise),
                sunset = WeatherParse.time(astro?.sunset),
                now = placeNow?.toLocalTime() ?: LocalTime.now(),
                activityKind = s.lastActivityKind,
                place = s.weatherPlace?.name ?: weather?.city,
                restToday = timetable.isRest(today),
                skippedToday = timetable.dayKind(today) == com.tsuyoku.data.DayKind.SKIPPED,
                nextBlock = next?.title,
            )
        }
    }
}

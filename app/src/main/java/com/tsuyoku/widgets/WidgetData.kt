package com.tsuyoku.widgets

import android.content.Context
import com.tsuyoku.appContainer
import com.tsuyoku.data.Calories
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Goals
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
) {
    val waterFraction: Float get() = (waterMl.toFloat() / waterGoal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val stepFraction: Float get() = ((steps ?: 0).toFloat() / stepGoal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val favFraction: Float get() = (favReps.toFloat() / favGoal.coerceAtLeast(1)).coerceIn(0f, 1f)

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
            val weather = if (s.weatherOn) c.weather.cached() else null
            val astro = weather?.astro(today)
            return WidgetData(
                waterMl = WaterStats.totalOn(water, today),
                waterGoal = water.goalMl,
                favourite = fav,
                favReps = WorkoutStats.repsOn(sessions, fav, today),
                favGoal = Goals.daily(fav, s, null),
                steps = history?.on(today),
                stepGoal = s.stepGoal,
                stepsSetUp = s.stepSource != null && history != null,
                streak = WorkoutStats.streakDays(activeDays, today),
                kcal = Calories.forDay(today, c.profile.value, runs, sessions, history?.on(today)),
                week = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { it to WorkoutStats.repsOn(sessions, fav, it) },
                weatherOn = s.weatherOn,
                tempC = weather?.tempC,
                condition = weather?.condition,
                sunrise = WeatherParse.time(astro?.sunrise),
                sunset = WeatherParse.time(astro?.sunset),
                now = LocalTime.now(),
                activityKind = s.lastActivityKind,
            )
        }
    }
}

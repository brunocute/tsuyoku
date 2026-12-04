package com.tsuyoku.data

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** Metric or imperial, picked in Settings (FIXES.md item 25). Everything is stored metric. */
@Serializable
enum class UnitSystem(val label: String, val about: String) {
    METRIC("Metric", "kg, cm, km, ml"),
    IMPERIAL("Imperial", "lb, ft, mi, fl oz"),
}

/**
 * Display and input conversions. [system] follows Settings (set in TsuyokuApp), so formatting
 * code anywhere can use it without passing settings around.
 */
object Units {
    @Volatile var system: UnitSystem = UnitSystem.METRIC
    val imperial get() = system == UnitSystem.IMPERIAL

    const val M_PER_MI = 1609.344
    const val ML_PER_FLOZ = 29.5735
    const val CM_PER_IN = 2.54
    const val KG_PER_LB = 0.45359237

    val distUnit get() = if (imperial) "mi" else "km"
    val paceUnit get() = "/$distUnit"
    val waterUnit get() = if (imperial) "fl oz" else "ml"
    val tempUnit get() = if (imperial) "°F" else "°C"

    /** Kilometres or miles for [m] metres, as a number. */
    fun dist(m: Double): Double = if (imperial) m / M_PER_MI else m / 1000.0
    fun distText(m: Double, decimals: Int = 2): String = "%.${decimals}f".format(dist(m))
    /** Seconds per km to seconds per km or mile. */
    fun pace(secPerKm: Double): Double = if (imperial) secPerKm * M_PER_MI / 1000.0 else secPerKm
    /** "250" ml or "8.5" fl oz (whole above 20 fl oz). */
    fun waterText(ml: Int): String {
        if (!imperial) return "%,d".format(ml)
        val oz = ml / ML_PER_FLOZ
        return if (oz >= 20) "%,d".format(oz.roundToInt()) else "%.1f".format(oz)
    }
    fun water(ml: Int): String = "${waterText(ml)} $waterUnit"
    fun temp(c: Double): String = "${(if (imperial) c * 9 / 5 + 32 else c).roundToInt()}$tempUnit"
    fun height(cm: Int): String = if (imperial) {
        val inches = (cm / CM_PER_IN).roundToInt()
        "${inches / 12}′ ${inches % 12}″"
    } else "$cm cm"
    fun weight(kg: Double): String = if (imperial) "${(kg / KG_PER_LB).roundToInt()} lb" else "${"%.1f".format(kg).removeSuffix(".0")} kg"
}

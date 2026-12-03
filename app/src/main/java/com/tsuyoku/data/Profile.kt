package com.tsuyoku.data

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
enum class Sex(val label: String) { MALE("Male"), FEMALE("Female") }

/**
 * Body details for calorie estimates, stored only on this phone (profile.json). Every field is
 * optional: with details missing, the app asks for them instead of guessing a number.
 */
@Serializable
data class Profile(
    /** Age in whole years on [ageSetOnEpochDay]; it ticks up by itself as time passes. */
    val ageYears: Int? = null,
    val ageSetOnEpochDay: Long? = null,
    val heightCm: Int? = null,
    val weightKg: Double? = null,
    val sex: Sex? = null,
    /** Asked once (setup or the one-time Home card), whatever the answer. */
    val asked: Boolean = false,
) {
    fun ageOn(day: LocalDate): Int? {
        val age = ageYears ?: return null
        val setOn = ageSetOnEpochDay ?: return age
        return age + ((day.toEpochDay() - setOn) / 365.25).toInt().coerceAtLeast(0)
    }

    /** Under 18: calories burned only, never targets, deficits or weight-loss goals. */
    fun isMinor(day: LocalDate = LocalDate.now()): Boolean = (ageOn(day) ?: 99) < 18

    /** What's still needed before calories can be estimated, in plain words; empty when complete. */
    fun missing(day: LocalDate = LocalDate.now()): List<String> = buildList {
        if (ageYears == null) add("age")
        if (sex == null) add("sex")
        if (weightKg == null) add("weight")
        // Height is only used by the adult (Mifflin-St Jeor) equation.
        if (heightCm == null && (ageOn(day) ?: 18) >= 18) add("height")
    }

    companion object {
        const val MIN_AGE = 6
        const val MAX_AGE = 100
    }
}

class ProfileRepository(private val store: JsonStore<Profile>) {
    val state: StateFlow<Profile> = store.data
    val value: Profile get() = store.value

    suspend fun update(transform: (Profile) -> Profile) {
        store.update(transform)
    }

    suspend fun setAge(years: Int, today: LocalDate = LocalDate.now()) = update {
        it.copy(ageYears = years.coerceIn(Profile.MIN_AGE, Profile.MAX_AGE), ageSetOnEpochDay = today.toEpochDay(), asked = true)
    }

    /** The current age, kept as "age today" so it keeps counting from now. */
    suspend fun setHeight(cm: Int) = update { it.copy(heightCm = cm.coerceIn(100, 230), asked = true) }
    suspend fun setWeight(kg: Double) = update { it.copy(weightKg = (Math.round(kg * 2) / 2.0).coerceIn(15.0, 250.0), asked = true) }
    suspend fun setSex(sex: Sex) = update { it.copy(sex = sex, asked = true) }
    suspend fun markAsked() = update { it.copy(asked = true) }
    suspend fun clear() = update { Profile(asked = true) }
}

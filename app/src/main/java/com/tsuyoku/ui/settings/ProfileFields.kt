package com.tsuyoku.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.Profile
import com.tsuyoku.data.Sex
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.WheelPicker
import com.tsuyoku.ui.components.glass
import androidx.compose.foundation.layout.padding
import com.tsuyoku.ui.setup.OptionCard
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

/**
 * Age, height, weight and sex for calorie estimates. Typed numbers save as soon as they're
 * valid; nothing is filled in for you. Stored only on this phone.
 */
@Composable
fun ProfileFields(modifier: Modifier = Modifier, showAge: Boolean = true) {
    val context = LocalContext.current
    val repo = context.appContainer.profile
    val profile by repo.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val settingsUnits = context.appContainer.settings.state.collectAsStateWithLifecycle().value.units

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val today = java.time.LocalDate.now()
        // Setup asks age on its own first screen, so there it shows only height and weight, bigger.
        val wheelW = if (showAge) WheelWidth else WheelWidthBig
        val wheelH = if (showAge) WheelHeight else WheelHeightBig
        if (showAge) WheelField("Age", profile.ageOn(today)?.let { "$it years" }) {
            WheelPicker(
                values = Ages, selected = profile.ageOn(today) ?: 30, label = { "$it" }, unit = "years", description = "Age", itemWidth = WheelWidth, height = WheelHeight,
                onSelect = { a ->
                    scope.launch {
                        if (com.tsuyoku.data.AgeGate.group(a) == com.tsuyoku.data.AgeGroup.TOO_YOUNG) { repo.clear(); context.appContainer.settings.lockForAge() }
                        else repo.setAge(a)
                    }
                },
            )
        }
        val imp = settingsUnits == com.tsuyoku.data.UnitSystem.IMPERIAL
        // Imperial wheels list whole inches and pounds; the values stay metric (item 25).
        val heights = if (imp) HeightsImp else Heights
        val weights = if (imp) WeightsImp else Weights
        WheelField("Height", profile.heightCm?.let { com.tsuyoku.data.Units.height(it) }) {
            WheelPicker(
                values = heights, selected = heights.minBy { kotlin.math.abs(it - (profile.heightCm ?: 170)) }, label = { if (imp) com.tsuyoku.data.Units.height(it) else "$it" }, unit = if (imp) "" else "cm", description = "Height", itemWidth = wheelW, height = wheelH,
                onSelect = { scope.launch { repo.setHeight(it) } },
            )
        }
        WheelField("Weight", profile.weightKg?.let { com.tsuyoku.data.Units.weight(it) }) {
            WheelPicker(
                values = weights, selected = weights.minBy { kotlin.math.abs(it - (profile.weightKg ?: 70.0)) }, label = { if (imp) com.tsuyoku.data.Units.weight(it).removeSuffix(" lb") else formatKg(it) }, unit = if (imp) "lb" else "kg", description = "Weight", itemWidth = wheelW, height = wheelH,
                onSelect = { scope.launch { repo.setWeight(it) } },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (sex in Sex.entries) {
                Column(Modifier.weight(1f)) {
                    OptionCard(
                        title = sex.label,
                        subtitle = "for the resting energy formula",
                        selected = profile.sex == sex,
                        selectedColor = TsuyokuColors.White,
                        height = if (showAge) 60 else 76,
                        role = androidx.compose.ui.semantics.Role.RadioButton,
                        onClick = { scope.launch { repo.setSex(sex) } },
                    )
                }
            }
        }
        val missing = profile.missing()
        Text(
            when {
                missing.isNotEmpty() -> "Still needed for calories: ${missing.joinToString(", ")}."
                profile.isMinor() -> "Under 18: use Tsuyoku with a parent or guardian's OK. It shows calories burned only, never targets or weight goals."
                else -> "Calories are estimates from these details, your activity and published values."
            },
            style = MaterialTheme.typography.bodySmall,
            color = TsuyokuColors.Muted,
        )
    }
}

/** One width for the age, height and weight wheels, wide enough for "72.5" and 5′ 11″. */
private val WheelWidth = 104.dp
/** Shorter wheels so all three cards fit the setup page at the same size, no scrolling. */
private val WheelHeight = 68.dp
/** Setup's About you page, without the age wheel: room for larger height and weight wheels. */
private val WheelWidthBig = 120.dp
private val WheelHeightBig = 104.dp
private val Ages = (Profile.MIN_AGE..Profile.MAX_AGE).toList()
private val Heights = (100..230).toList()
private val HeightsImp = (39..91).map { kotlin.math.round(it * 2.54).toInt() } // 3′3″ to 7′7″
private val WeightsImp = (33..550).map { kotlin.math.round(it * 0.45359237 * 1000) / 1000.0 } // whole pounds
private val Weights = (30..500).map { it / 2.0 } // 15.0 to 250.0 kg in half kilos

private fun formatKg(kg: Double) = if (kg % 1.0 == 0.0) kg.toInt().toString() else "%.1f".format(kg)

/** A title with the saved value (or "not set, drag or tap to choose") above its wheel. */
@Composable
private fun WheelField(title: String, value: String?, wheel: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().glass(com.tsuyoku.ui.components.Corners.Card).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
            Text(value ?: "Not set: drag or tap to choose", style = MaterialTheme.typography.labelSmall, color = if (value == null) TsuyokuColors.Lime else TsuyokuColors.Muted)
        }
        wheel()
    }
}

/** The details in a dialog (Home's one-time card, the Calories screen). */
@Composable
fun ProfileDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    TsuDialog(title = "About you", onDismiss = {
        scope.launch { context.appContainer.profile.markAsked() }
        onDismiss()
    }) {
        Text("Used only to estimate calories burned. Stored on this phone.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        ProfileFields()
    }
}

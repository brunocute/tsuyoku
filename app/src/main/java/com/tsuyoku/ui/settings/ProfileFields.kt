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
import com.tsuyoku.ui.setup.OptionCard
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

/**
 * Age, height, weight and sex for calorie estimates. Typed numbers save as soon as they're
 * valid; nothing is filled in for you. Stored only on this phone.
 */
@Composable
fun ProfileFields(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = context.appContainer.profile
    val profile by repo.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Age", profile.ageOn(java.time.LocalDate.now())?.toString(), "years", Modifier.weight(1f)) { text ->
                text.toIntOrNull()?.takeIf { it in Profile.MIN_AGE..Profile.MAX_AGE }?.let { scope.launch { repo.setAge(it) }; true } ?: false
            }
            NumberField("Height", profile.heightCm?.toString(), "cm", Modifier.weight(1f)) { text ->
                text.toIntOrNull()?.takeIf { it in 100..230 }?.let { scope.launch { repo.setHeight(it) }; true } ?: false
            }
            NumberField("Weight", profile.weightKg?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }, "kg", Modifier.weight(1f), decimal = true) { text ->
                text.replace(',', '.').toDoubleOrNull()?.takeIf { it in 15.0..250.0 }?.let { scope.launch { repo.setWeight(it) }; true } ?: false
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (sex in Sex.entries) {
                Column(Modifier.weight(1f)) {
                    OptionCard(
                        title = sex.label,
                        subtitle = "for the resting energy formula",
                        selected = profile.sex == sex,
                        selectedColor = TsuyokuColors.White,
                        height = 60,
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
                profile.isMinor() -> "Under 18: Tsuyoku shows calories burned only, never targets or weight goals."
                else -> "Calories are estimates from these details, your activity and published values."
            },
            style = MaterialTheme.typography.bodySmall,
            color = TsuyokuColors.Muted,
        )
    }
}

/** A number box that saves when the text is valid and shows a hint when it isn't. */
@Composable
private fun NumberField(label: String, value: String?, unit: String, modifier: Modifier, decimal: Boolean = false, onValid: (String) -> Boolean) {
    var text by remember(value) { mutableStateOf(value ?: "") }
    var bad by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            text = t.filter { it.isDigit() || (decimal && (it == '.' || it == ',')) }.take(5)
            bad = text.isNotEmpty() && !onValid(text)
        },
        label = { Text(label) },
        suffix = { Text(unit) },
        singleLine = true,
        isError = bad,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number, imeAction = ImeAction.Next),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TsuyokuColors.White, unfocusedTextColor = TsuyokuColors.White,
            focusedBorderColor = TsuyokuColors.Lime, unfocusedBorderColor = TsuyokuColors.GlassBorder,
            focusedLabelColor = TsuyokuColors.Lime, unfocusedLabelColor = TsuyokuColors.Muted,
            cursorColor = TsuyokuColors.Lime, focusedSuffixColor = TsuyokuColors.Muted, unfocusedSuffixColor = TsuyokuColors.Muted,
        ),
        modifier = modifier,
    )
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

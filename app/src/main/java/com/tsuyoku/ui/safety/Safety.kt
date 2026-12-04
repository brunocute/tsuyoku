package com.tsuyoku.ui.safety

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tsuyoku.appContainer
import com.tsuyoku.data.AgeGate
import com.tsuyoku.data.AgeGroup
import com.tsuyoku.data.Profile
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.WheelPicker
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

/** The safety note (item 23), on first launch and in Settings > Safety. */
val SafetyPoints = listOf(
    "Tsuyoku is not medical advice.",
    "The counters can be wrong. Ones marked beta are still being tuned.",
    "Stop if you feel pain, dizzy or faint, or have chest pain or are very short of breath.",
    "Ask a doctor first if you have a health condition or an injury, or were recently ill.",
    "Clear the space around you before a workout.",
    "Outdoors, watch traffic and your surroundings.",
)

@Composable
private fun GateFrame(title: String, text: String?, button: String?, onButton: () -> Unit, content: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Spacer(Modifier.height(40.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
            text?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White) }
            content()
        }
        button?.let { PrimaryButton(it, onClick = onButton, modifier = Modifier.fillMaxWidth(), height = 56.dp) }
    }
}

/** First screens before anything else: the age question, the safety note, or the lock. */
@Composable
fun FirstGate(step: String) {
    val container = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    when (step) {
        "locked" -> GateFrame(
            "You can't use Tsuyoku yet",
            "It's made for people a bit older. Nothing about you has been saved. See you in a few years!",
            "Back", { scope.launch { container.settings.unlockToAskAge() } },
        )
        "age" -> {
            // Asked neutrally: the wheel starts in the middle and nothing hints at a limit.
            var age by rememberSaveable { mutableIntStateOf(25) }
            GateFrame("How old are you?", "Calorie estimates and a few settings depend on it. Stored only on this phone.", "Continue", {
                scope.launch {
                    when (AgeGate.group(age)) {
                        AgeGroup.TOO_YOUNG -> { container.profile.clear(); container.settings.lockForAge() }
                        AgeGroup.TEEN -> { container.settings.setWeatherOn(false); container.profile.setAge(age) }
                        AgeGroup.ADULT -> container.profile.setAge(age)
                    }
                }
            }) {
                WheelPicker(values = (Profile.MIN_AGE..Profile.MAX_AGE).toList(), selected = age, onSelect = { age = it }, label = { "$it" }, unit = "years", description = "Age")
            }
        }
        else -> GateFrame("Before you start", null, "I understand", { scope.launch { container.settings.acceptSafety() } }) {
            SafetyList()
            val profile = container.profile.state.value
            if (profile.isMinor()) Text(
                "You're under 18: use Tsuyoku with a parent or guardian's OK. It shows calories burned only (no calorie or weight targets), keeps rest days and gentler limits, and weather stays off until you switch it on.",
                style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Lime,
            )
        }
    }
}

@Composable
fun SafetyList() {
    SafetyPoints.forEach { Text("•  $it", style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White) }
}

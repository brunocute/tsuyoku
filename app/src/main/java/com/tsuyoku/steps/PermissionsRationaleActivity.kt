package com.tsuyoku.steps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.TsuHeader
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.TsuyokuTheme
import com.tsuyoku.ui.theme.appBackground

/**
 * Shown by Health Connect (and the system's health permission settings) to explain why the app
 * asks for step access and what it does with it.
 */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TsuyokuTheme {
                Column(
                    Modifier.fillMaxSize().appBackground().safeDrawingPadding().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TsuHeader("Step access")
                    GlassCard(spacing = 10.dp) {
                        Text("What Tsuyoku reads", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                        Text(
                            "Only your step count, to show daily totals, your step goal and charts on the Steps and Home tabs. " +
                                "Tsuyoku never writes to Health Connect and reads nothing else.",
                            style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.Muted,
                        )
                        Text("Where it goes", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                        Text(
                            "Nowhere. Steps are read and shown on this phone only. There's no account and nothing is uploaded.",
                            style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.Muted,
                        )
                        Text("Changing your mind", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                        Text(
                            "You can remove access any time in Health Connect's settings. The Steps tab can switch to this phone's step sensor instead.",
                            style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.Muted,
                        )
                    }
                    PrimaryButton("Got it", onClick = { finish() })
                }
            }
        }
    }
}

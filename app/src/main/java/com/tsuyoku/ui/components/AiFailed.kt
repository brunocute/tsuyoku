package com.tsuyoku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.theme.V3

/**
 * "AI failed: <reason>" with Fix and Retry (NEXT2 2). Shown wherever the on-phone AI was asked
 * and did not give a usable answer. Nothing rules-made is shown in its place.
 */
@Composable
fun AiFailedCard(reason: String, fixing: Boolean, onFix: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().background(V3.Section, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        V3Kicker("AI failed")
        Text(reason, style = MaterialTheme.typography.bodyMedium, color = V3.Text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LimePill(if (fixing) "Fixing…" else "Fix", onClick = onFix, modifier = Modifier.weight(1f), height = 46.dp, enabled = !fixing)
            OutlinePill("Retry", onClick = onRetry, modifier = Modifier.weight(1f))
        }
    }
}

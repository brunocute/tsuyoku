package com.tsuyoku.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

/** Log a set by hand: a wheel, quick adds, and the hand timer for holds. Saved as one hand-logged set. */
@Composable
fun LogSetDialog(type: ExerciseType, onDismiss: () -> Unit, start: Int? = null, onSaved: (Int) -> Unit = {}) {
    val container = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val m = type.measure
    var amount by remember(type) { mutableIntStateOf(start ?: m.logStart) }
    TsuDialog(
        title = "Log ${type.label.lowercase()}",
        onDismiss = onDismiss,
        confirmText = "Save",
        dismissText = "Cancel",
        onConfirm = {
            val now = System.currentTimeMillis()
            val set = com.tsuyoku.data.WorkoutSession(type = type, startedAtMs = now, endedAtMs = now, reps = amount, byHand = true)
            scope.launch { container.workouts.add(set) }
            com.tsuyoku.ui.components.Notices.undo("Logged $amount ${type.measure.short}") {
                container.appScope.launch { container.workouts.delete(set.id) }
            }
            Haptics.confirm(view)
            onSaved(amount)
            onDismiss()
        },
    ) {
        if (type.seconds) com.tsuyoku.ui.components.HoldTimer(onTime = { if (it > 0) amount = it.coerceIn(1, m.max) })
        val logValues = remember(type) { (m.logStep..m.max step m.logStep).toList() }
        com.tsuyoku.ui.components.WheelPicker(
            values = logValues,
            selected = logValues.minByOrNull { kotlin.math.abs(it - amount) } ?: amount,
            onSelect = { amount = it },
            label = { it.toString() },
            unit = m.short,
            description = "Amount",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (add in m.quickAdds) {
                SecondaryButton("+$add", onClick = { amount = minOf(m.max, amount + add) }, modifier = Modifier.weight(1f), height = 44.dp)
            }
        }
        Text("Saved as one set, marked logged by hand, and shown in History.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
    }
}

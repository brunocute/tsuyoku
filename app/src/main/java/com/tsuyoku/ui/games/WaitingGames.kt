package com.tsuyoku.ui.games

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.theme.TsuyokuColors

/**
 * Item 19: a game to pass the time while the AI model downloads or writes. Only a link until
 * you tap it; Close any time. The download and the model run on their own, so playing never
 * slows them down, and nothing here is saved except each game's local high score.
 */
@Composable
fun WaitingGames(label: String, modifier: Modifier = Modifier) {
    var game by rememberSaveable { mutableStateOf(0) } // 0 none, 1 Tsuyo Flight, 2 block stack
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (game == 0) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            fun link(text: String, onClick: () -> Unit) = @Composable {
                Text(text, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Lime,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp))
            }
            if (game != 1) link("Tsuyo Flight") { game = 1 }()
            if (game != 2) link("Block stack") { game = 2 }()
            if (game != 0) link("Close") { game = 0 }()
        }
        when (game) {
            1 -> TsuyoFlightGame(TsuyoFlight.Mode.TAP, Modifier.fillMaxWidth().height(300.dp), caption = "Tap to fly. The download keeps going.")
            2 -> BlockStackGame(Modifier.fillMaxWidth().height(300.dp))
        }
    }
}

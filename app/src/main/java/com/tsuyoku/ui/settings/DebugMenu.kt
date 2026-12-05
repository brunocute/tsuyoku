package com.tsuyoku.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.tsuyoku.data.Badges
import com.tsuyoku.trainer.MockPeople
import com.tsuyoku.trainer.RuleWriter
import com.tsuyoku.ui.badges.BadgeShow
import com.tsuyoku.ui.badges.Celebration
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.GoldLap
import com.tsuyoku.ui.components.InteractiveTsuyo
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.TsuyoActs
import com.tsuyoku.ui.components.TsuyoSituation
import com.tsuyoku.ui.eggs.ConfettiBurst
import com.tsuyoku.ui.eggs.Eggs
import com.tsuyoku.ui.eggs.KanjiStamp
import com.tsuyoku.ui.eggs.MoonRabbit
import com.tsuyoku.ui.theme.TsuyokuColors
import java.time.LocalDate

/**
 * Item 20, debug builds only (the caller checks BuildConfig.DEBUG): triggers every Tsuyo act, the
 * gold lap, each easter egg and the badge show, and runs the trainer on MOCK people.
 * Previews change no records, badges or backup (the overdrive and retro switches are the eggs'
 * own on/off settings).
 */
@Composable
fun DebugMenu() {
    var open by remember { mutableStateOf<String?>(null) }
    @Composable fun btn(label: String, m: Modifier = Modifier, onClick: () -> Unit) = SecondaryButton(label, onClick = onClick, modifier = m, height = 44.dp)
    @Composable fun row(vararg items: Pair<String, () -> Unit>) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (l, f) -> btn(l, Modifier.weight(1f), f) }
    }
    @Composable fun note(t: String) = Text(t, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Debug menu", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
        note("Debug builds only. Nothing here is saved to your records, badges or backup.")

        // Tsuyo: every act, one at a time.
        var act by remember { mutableIntStateOf(0) }
        var key by remember { mutableIntStateOf(0) }
        val a = TsuyoActs.all[act]
        Row(Modifier.fillMaxWidth().clip(Corners.Card).background(TsuyokuColors.Ink).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(96.dp).height(110.dp), contentAlignment = Alignment.BottomCenter) {
                InteractiveTsuyo(TsuyoSituation(), width = 72.dp, force = a, forceKey = key)
            }
            Column(Modifier.weight(1f).padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${act + 1}/${TsuyoActs.all.size}  ${a.name}", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                Text("${a.trigger.name.lowercase()} · ${a.motion.name.lowercase()} · ${a.eyes.name.lowercase()} · ${a.effect?.name?.lowercase() ?: "no effect"}", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    btn("‹") { act = (act + TsuyoActs.all.size - 1) % TsuyoActs.all.size; key++ }
                    btn("Play") { key++ }
                    btn("›") { act = (act + 1) % TsuyoActs.all.size; key++ }
                }
            }
        }
        row("Gold lap (1 in ${TsuyoActs.RARE_ODDS})" to { open = "gold" })

        // Easter eggs (design/EGGS.md).
        row("Kanji stamp" to { open = "stamp" }, "Confetti 777" to { open = "confetti" })
        row("Moon rabbit" to { open = "rabbit" })
        row("Overdrive: ${if (Eggs.overdrive) "on" else "off"}" to { Eggs.toggleOverdrive() }, "Retro card: ${if (Eggs.retro) "on" else "off"}" to { Eggs.unlockRetro() })
        note("Also: 11:11 wish on the Home clock, 7 taps on the logo, 5 on the version line, 7 on a share card's label.")

        // Badge show.
        row("Badge show" to {
            val defs = Badges.all.filter { !it.secret }.shuffled().take(3) + Badges.all.first { it.id == com.tsuyoku.ui.components.GoldTsuyo.BADGE }
            BadgeShow.play(BadgeShow.Request(defs.map { Celebration(it.name, "Preview: ${it.about}", it.kind, it.tier, it.id) }, preview = true))
        })

        // Trainer on mock people.
        row("Trainer: MOCK people" to { open = "mock" })
    }

    val close = { open = null }
    when (open) {
        "gold" -> GoldLap(onDone = close)
        "stamp" -> KanjiStamp(onDone = close)
        "rabbit" -> MoonRabbit(onDone = close)
        "confetti" -> Box(Modifier.fillMaxSize()) { ConfettiBurst(Modifier.fillMaxSize(), onDone = close) }
        "mock" -> TsuDialog("Trainer: MOCK people", onDismiss = close) {
            val today = LocalDate.now()
            Column(Modifier.fillMaxWidth().height(460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Made-up people run through the real trainer. Nothing is saved.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                MockPeople.all(today).forEach { p ->
                    val d = MockPeople.plan(p, today)
                    Column(Modifier.fillMaxWidth().clip(Corners.Card).background(TsuyokuColors.Ink).padding(10.dp)) {
                        Text("MOCK · ${p.name} · ${p.feel.label}", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Lime)
                        Text(p.about, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                        Text(RuleWriter.intro(d, p.feel), style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
                        d.items.forEach { i ->
                            Text("${i.type.label}: ${i.sets} × ${i.perSet}  (${i.change.name.lowercase()}${i.last?.let { ", last $it" } ?: ""})", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
                        }
                    }
                }
            }
        }
    }
}


package com.tsuyoku.trainer

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.AgeRules
import com.tsuyoku.data.Measure
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * The trainer as a coach (Trainer.dc.html): a short message that explains itself, today's plan,
 * how you feel, Why this plan, Skip today and Start session. Runs on the phone, no cloud.
 */
@Composable
fun CoachScreen(onBack: () -> Unit, onStart: (CoachItem) -> Unit, onOldPlan: () -> Unit) {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val goalLog by container.goals.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val view = androidx.compose.ui.platform.LocalView.current
    val today = LocalDate.now()
    var feel by rememberSaveable { mutableStateOf(Feel.NORMAL) }
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    val writer: CoachWriter = RuleWriter
    val day = Coach.day(settings, profile, log.sessions, today, feel, goalLog)
    val restSec = AgeRules.restSeconds(profile)
    // AI words (item 22 + AI): the rule message shows at once; an on-phone model may reword it.
    val facts = CoachPrompt.facts(day, feel, day.items.associate { it.type to Coach.lastDaySets(log.sessions, it.type, today) })
    var aiText by remember(facts) { mutableStateOf<String?>(null) }
    var aiEngine by remember { mutableStateOf<AiEngine?>(null) }
    var askingWhy by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(facts, settings.aiCoach) {
        if (!settings.aiCoach || container.ai.activeModel() == null) return@LaunchedEffect
        writing = true
        try { container.ai.write(CoachPrompt.intro(facts))?.let { (t, e) -> CoachPrompt.clean(t, facts)?.let { aiText = it; aiEngine = e } } }
        finally { writing = false }
    }
    androidx.compose.runtime.LaunchedEffect(askingWhy) {
        if (!askingWhy) return@LaunchedEffect
        if (settings.aiCoach) container.ai.write(CoachPrompt.why(facts))?.let { (t, e) -> CoachPrompt.clean(t, facts)?.let { note = it; aiEngine = e } }
        askingWhy = false
    }
    // Today's sets per item, so finished ones tick off and Start goes to the next.
    val doneToday = day.items.associateWith { i -> log.sessions.count { it.type == i.type && it.reps > 0 && WorkoutStats.localDate(it.startedAtMs) == today } }
    val next = day.items.firstOrNull { (doneToday[it] ?: 0) < it.sets }

    ScreenScaffold(title = "Trainer", onBack = onBack) { pad ->
        Column(Modifier.fillMaxWidth().padding(pad).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("On your phone", style = MaterialTheme.typography.labelLarge, color = TsuyokuColors.Muted)
            // The message, with a breathing lime orb.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.1f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp)).padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Orb()
                Text(
                    note ?: aiText ?: writer.intro(day, feel), style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            // Item 19: the built-in message is already showing; a game while the model rewords it.
            if (writing) com.tsuyoku.ui.games.WaitingGames("The coach is rewording this on your phone. Play meanwhile?")
            // Always say who wrote the message: an AI model (which one) or the app's built-in rules.
            if (aiEngine == null) Text("Built-in message, not AI.", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
            aiEngine?.let { e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("AI-written by ${e.label} on your phone. AI can make mistakes; the plan itself comes from simple rules.", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted, modifier = Modifier.weight(1f))
                    // Play's AI-generated content policy: let people report a bad reply.
                    val ctx = LocalContext.current
                    Text("Report", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Lime, modifier = Modifier.clickable {
                        val shown = note ?: aiText.orEmpty()
                        reportAi(ctx, shown, e)
                        aiText = null; note = null; aiEngine = null
                    }.padding(8.dp))
                }
            }
            // One-time offer: AI-written coaching, once the on-phone model isn't here yet.
            if (settings.aiCoach && !settings.aiOfferSeen && container.ai.activeModel() == null) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Want AI-written coaching?", color = TsuyokuColors.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    com.tsuyoku.ui.settings.AiDownloadOffer(onDone = { scope.launch { container.settings.dismissAiOffer() } })
                    Text("No thanks", color = TsuyokuColors.Muted, modifier = Modifier.clickable { scope.launch { container.settings.dismissAiOffer() } }.padding(vertical = 6.dp))
                }
            }
            if (!day.restDay && day.items.isNotEmpty()) {
                Text("TODAY · ${day.minutes(restSec)} MIN", style = MaterialTheme.typography.labelLarge, color = TsuyokuColors.Muted, letterSpacing = 2.sp)
                day.items.forEach { i ->
                    val sets = doneToday[i] ?: 0
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(22.dp))
                            .background(if (sets >= i.sets) TsuyokuColors.Lime else Color.White.copy(alpha = 0.08f)).padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val fg = if (sets >= i.sets) TsuyokuColors.Ink else TsuyokuColors.White
                        Text(i.type.label, color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("${i.sets} × ${i.perSet}${if (i.type.measure == Measure.SECONDS) " s" else ""}", color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text("HOW DO YOU FEEL?", style = MaterialTheme.typography.labelLarge, color = TsuyokuColors.Muted, letterSpacing = 2.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Feel.entries.forEach { f ->
                        val on = f == feel
                        Box(
                            Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
                                .background(if (on) TsuyokuColors.Lime else Color.White.copy(alpha = 0.12f))
                                .clickable(role = Role.RadioButton) { feel = f; note = null; Haptics.tick(view) }
                                .semantics { selected = on },
                            contentAlignment = Alignment.Center,
                        ) { Text(f.label, color = if (on) TsuyokuColors.Ink else TsuyokuColors.White, fontWeight = FontWeight.Bold) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Why this plan?", color = TsuyokuColors.Lime, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { note = writer.why(day); askingWhy = true }.padding(8.dp))
                    Text("Skip today", color = TsuyokuColors.White, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                        scope.launch { container.settings.setTimetable { it.skip(today) } }
                        note = "Skipped. Your streak stays as it is. See you next session."
                        com.tsuyoku.ui.components.Notices.undo("Skipped today") { scope.launch { container.settings.setTimetable { it.unskip(today) } } }
                    }.padding(8.dp))
                }
                Spacer(Modifier.height(4.dp))
                if (next != null) PrimaryButton(
                    if (next == day.items.first() && (doneToday[next] ?: 0) == 0) "Start session" else "Next: ${next.type.label}",
                    onClick = { onStart(next.copy(sets = next.sets - (doneToday[next] ?: 0))) }, modifier = Modifier.fillMaxWidth(), height = 58.dp,
                ) else Text("All done for today. Nice work.", color = TsuyokuColors.Lime, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Struggle cues are beta: slower or shallower reps and long pauses. They can't detect pain. Stop if anything hurts.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }
            Text("Weekly plan (old trainer)", color = TsuyokuColors.Muted, modifier = Modifier.clickable(onClick = onOldPlan).padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun Orb() {
    val reduce = rememberReduceMotion()
    val s = if (reduce) 1f else rememberInfiniteTransition(label = "orb").animateFloat(1f, 1.1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "o").value
    Box(Modifier.size(34.dp).graphicsLayer { scaleX = s; scaleY = s }.shadow(18.dp, CircleShape, ambientColor = TsuyokuColors.Lime, spotColor = TsuyokuColors.Lime).clip(CircleShape).background(TsuyokuColors.Lime))
}

/** Sends a reported AI message to the developer (email, or the share sheet when none is set). */
private fun reportAi(context: android.content.Context, text: String, engine: AiEngine) {
    val body = "This AI coach message seemed wrong or offensive:\n\n$text\n\nModel: ${engine.label}, app ${com.tsuyoku.BuildConfig.VERSION_NAME}"
    val email = com.tsuyoku.BuildConfig.REPORT_EMAIL
    val intent = if (email.isNotBlank()) {
        android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:")).apply {
            putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(email))
            putExtra(android.content.Intent.EXTRA_SUBJECT, "Tsuyoku: AI message report")
            putExtra(android.content.Intent.EXTRA_TEXT, body)
        }
    } else android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, body), "Report this message")
    runCatching { context.startActivity(intent) }
}

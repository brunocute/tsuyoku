package com.tsuyoku.exercise

import android.content.Context
import com.tsuyoku.AppContainer
import com.tsuyoku.data.AiMode
import com.tsuyoku.data.DepthLevel
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.RepDepth
import com.tsuyoku.trainer.AiCoach
import com.tsuyoku.trainer.AiGate
import com.tsuyoku.trainer.AiOutcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * NEXT2 3: the on-phone AI looks at the last set only after the camera has closed, never while
 * counting. Skipped when the phone is warm, the battery is low or saver is on. The AI only words
 * facts and proposes; [SetAnalysisReader] checks every number, and the user taps to use one.
 * Nothing changes history.
 */
class AfterSetAi(private val context: Context, private val container: AppContainer) {
    sealed interface State {
        data object Idle : State
        /** Ask me each time: waiting for "Analyse this set". */
        data class Ready(val trace: SetTrace) : State
        data class Looking(val trace: SetTrace) : State
        data class Skipped(val trace: SetTrace, val reason: String) : State
        data class Failed(val trace: SetTrace, val reason: String) : State
        data class Done(val trace: SetTrace, val analysis: SetAnalysis, val autoRest: Int) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private val traces = mutableListOf<SetTrace>()
    private var job: Job? = null
    private val prefs = context.getSharedPreferences("after_set", Context.MODE_PRIVATE)

    /** From the camera's tracker thread when a set is saved. */
    @Synchronized fun add(t: SetTrace) { traces += t; while (traces.size > 12) traces.removeAt(0) }

    /** A new camera session: the last set's card is old news. */
    fun cameraOpened() { job?.cancel(); job = null; _state.value = State.Idle }

    /** From the camera's onCleared (after its last set is saved): now the AI may run. */
    fun cameraClosed() {
        val last = synchronized(this) { traces.lastOrNull() } ?: return
        val s = container.settings.value
        if (container.ai.coachBlock(s.aiMode) != null) { _state.value = State.Idle; return }
        when (s.aiMode) {
            AiMode.OFF -> _state.value = State.Idle
            AiMode.ASK -> _state.value = State.Ready(last)
            AiMode.AFTER_SETS -> analyse(last)
        }
    }

    /** "Analyse this set", Retry, or after-sets mode. Low priority, capped by the AI's own timeout, cancelable. */
    fun analyse(t: SetTrace) {
        job?.cancel()
        val s = container.settings.value
        AiGate.skipReason(context, s.aiOnlyCharging, s.aiOnlyCool)?.let { _state.value = State.Skipped(t, it); return }
        _state.value = State.Looking(t)
        job = container.appScope.launch {
            // Let the camera release first (never runs while it counts).
            delay(1_500)
            var waited = 0
            while (AiCoach.cameraBusy && waited < 20) { delay(500); waited++ }
            if (AiCoach.cameraBusy) { _state.value = State.Skipped(t, "Skipped: the camera is still open. Tap Try now after leaving it."); return@launch }
            val deeper = AiGate.charging(context) && AiGate.thermal(context) == 0
            val before = synchronized(this@AfterSetAi) { traces.filter { it.type == t.type && it !== t }.takeLast(3) }
            val prompt = SetFacts.prompt(t) + if (deeper && before.isNotEmpty()) "\nEarlier sets: " + before.joinToString(", ") { "${it.reps} of ${it.target}" } + "." else ""
            val outcome = container.ai.run(prompt, AiCoach.SET_SYSTEM)
            val next = when (outcome) {
                is AiOutcome.Failed -> State.Failed(t, outcome.reason)
                is AiOutcome.Ok -> {
                    val r = SetAnalysisReader.read(outcome.text, t)
                    val a = r.analysis
                    if (a == null) {
                        container.ai.recordParseFailure("The set analysis didn't pass the checks: ${r.error}")
                        State.Failed(t, "Its answer didn't pass the checks: ${r.error}.")
                    } else State.Done(t, a, AutoRest.seconds(t.type, t.reps, t.target, t.repMs, adjust = container.settings.value.restAdjust[t.type] ?: 0))
                }
            }
            log(t, outcome, next)
            _state.value = next
        }
    }

    fun cancel() { job?.cancel(); job = null; _state.value = State.Idle }
    fun dismiss() = cancel()

    /** The next target the user accepted for [type], used as the next workout's per-set amount. */
    fun nextTarget(type: ExerciseType): Int? = prefs.getInt("next_${type.name}", 0).takeIf { it > 0 }
    fun useNextTarget(type: ExerciseType, n: Int) { prefs.edit().putInt("next_${type.name}", n).apply() }

    /** The rest the user accepted: stored as their change on top of the auto rest. */
    suspend fun useRest(t: SetTrace, sec: Int) {
        val auto = AutoRest.seconds(t.type, t.reps, t.target, t.repMs)
        container.settings.setRestAdjust(t.type, sec - auto)
    }

    /** Easier or deeper range: one step of the depth level. */
    suspend fun useRange(type: ExerciseType, tip: RangeTip) {
        val now = com.tsuyoku.data.RepDepths.of(type, container.settings.value).level
        val order = listOf(DepthLevel.RELAXED, DepthLevel.NORMAL, DepthLevel.STRICT)
        val i = order.indexOf(now).takeIf { it >= 0 } ?: 1
        val next = when (tip) { RangeTip.EASIER -> order[maxOf(0, i - 1)]; RangeTip.DEEPER -> order[minOf(order.lastIndex, i + 1)]; RangeTip.KEEP -> return }
        container.settings.setDepth(type, RepDepth(next))
    }

    /** Each AI result with its source, on this phone only (ai/analysis.jsonl). */
    private fun log(t: SetTrace, o: AiOutcome, s: State) {
        runCatching {
            val f = File(context.filesDir, "ai/analysis.jsonl").apply { parentFile?.mkdirs() }
            val source = when (o) { is AiOutcome.Ok -> "on-phone AI (${o.engine.label}, ${o.ms} ms)"; is AiOutcome.Failed -> "on-phone AI failed (${o.kind.name.lowercase()})" }
            val result = when (s) { is State.Done -> "next ${s.analysis.nextReps}, rest ${s.analysis.restSec} s, range ${s.analysis.range.id}"; is State.Failed -> s.reason; else -> "" }
            f.appendText("""{"at":${System.currentTimeMillis()},"exercise":"${t.type.name}","reps":${t.reps},"source":"$source","result":"${result.replace("\"", "'")}"}""" + "\n")
        }
    }
}

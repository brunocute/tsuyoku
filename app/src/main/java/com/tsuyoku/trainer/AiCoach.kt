package com.tsuyoku.trainer

import android.content.Context
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.android.play.core.assetpacks.AssetPackManagerFactory
import com.google.android.play.core.assetpacks.AssetPackState
import com.google.android.play.core.ktx.requestCellularDataConfirmation
import com.google.android.play.core.ktx.requestFetch
import com.google.android.play.core.ktx.requestPackStates
import com.google.android.play.core.ktx.requestRemovePack
import com.tsuyoku.data.Measure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Which model writes the coach's words. The rules always decide the numbers. */
enum class AiEngine(val label: String) { NANO("Gemini Nano"), GEMMA("Gemma"), RULES("Built-in messages") }

/**
 * Prompts and safety checks for AI coach messages (item 22 + AI). The model only rewords a plan
 * the rules already made; a reply that adds a number the plan doesn't have, gets long, or
 * claims to be a person is thrown away and the rule message shows instead.
 */
object CoachPrompt {
    private const val STYLE = "You write one or two short, warm, plain sentences for a fitness app's on-phone coach. " +
        "Never invent numbers, never change the plan, never give medical advice, never say you are a person or a chatbot. " +
        "No emoji, no lists, no quotes. Under 45 words."

    fun facts(day: CoachDay, feel: Feel, history: Map<com.tsuyoku.data.ExerciseType, List<Int>>): String = buildString {
        if (day.restDay) { append("Today is a rest day: ${day.restReason}"); return@buildString }
        append("The user feels ${feel.label.lowercase()} today. Today's plan: ")
        append(day.items.joinToString("; ") { i ->
            val unit = if (i.type.measure == Measure.SECONDS) "seconds" else "reps"
            val last = history[i.type]?.takeIf { it.isNotEmpty() }?.joinToString(", ")
            "${i.type.label} ${i.sets} sets of ${i.perSet} $unit" + (last?.let { " (last time: $it)" } ?: " (first time)") + ", because ${why(i.change)}"
        })
        append(".")
    }

    private fun why(c: Change) = when (c) {
        Change.FIRST -> "it's the first time"
        Change.UP -> "every set was hit last time, so it goes up a little"
        Change.SAME -> "last time's sets dropped off a bit, so it stays the same"
        Change.DOWN_AFTER_HARD_SET -> "the last set was hard, so it goes down a little"
        Change.EASIER_TIRED -> "the user is tired, so it's easier"
        Change.CAPPED -> "it's at the safe limit"
    }

    fun intro(facts: String) = "$STYLE\n\nFacts: $facts\n\nWrite the coach's message for today."
    fun why(facts: String) = "$STYLE\n\nFacts: $facts\n\nExplain why the plan is what it is. End by saying to stop if anything hurts."

    /** The reply if it's safe to show, else null (then the rule message shows). */
    fun clean(reply: String?, facts: String): String? {
        val t = reply?.trim()?.trim('"')?.replace(Regex("""\s+"""), " ") ?: return null
        if (t.isEmpty() || t.length > 320) return null
        val lower = t.lowercase()
        if (listOf("i am a human", "i'm a human", "as an ai", "chatbot", "doctor says", "diagnos").any { it in lower }) return null
        val allowed = Regex("""\d+""").findAll(facts).map { it.value }.toSet()
        if (Regex("""\d+""").findAll(t).any { it.value !in allowed }) return null
        return t
    }
}

/**
 * Runs the model: Gemini Nano if the phone has it, else Gemma from the Play asset pack
 * (downloaded on demand), else nothing. Debug builds can also import a Gemma file, since USB
 * installs don't include asset packs.
 */
class AiCoach(private val context: Context) {
    companion object { const val PACK = "gemma_pack"; const val SIZE_MB = 690 }
    private val packs by lazy { runCatching { AssetPackManagerFactory.getInstance(context) }.getOrNull() }

    /** The Gemma model from Play, once downloaded. */
    fun packModel(): File? = runCatching { packs?.getPackLocation(PACK)?.assetsPath() }.getOrNull()
        ?.let { File(it, "gemma/model.task") }?.takeIf { it.exists() }

    /**
     * Auto-detected model: a `model.task` put in the app's own storage folder
     * (Android/data/com.tsuyoku/files/, e.g. copied over USB). No picker, no permission needed.
     */
    fun droppedModel(): File? = runCatching { context.getExternalFilesDir(null) }.getOrNull()
        ?.let { File(it, "model.task") }?.takeIf { it.exists() && it.length() > 100_000_000 }

    fun gemmaModel(): File? = gemmaFile.takeIf { it.exists() } ?: droppedModel() ?: packModel()

    /** Installed from Google Play (so the Gemma pack can come from Play); false for USB installs. */
    fun fromPlay(): Boolean = runCatching {
        val pm = context.packageManager
        val installer = if (android.os.Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(context.packageName).installingPackageName
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(context.packageName)
        installer == "com.android.vending"
    }.getOrDefault(false)

    /** The pack's download state from Play, or null when this install has no pack (USB builds). */
    suspend fun packState(): AssetPackState? = runCatching { packs?.requestPackStates(listOf(PACK))?.packStates()?.get(PACK) }.getOrNull()
    suspend fun fetchPack() { runCatching { packs?.requestFetch(listOf(PACK)) } }
    suspend fun confirmMobileData(activity: android.app.Activity) { runCatching { packs?.requestCellularDataConfirmation(activity) } }
    suspend fun removePack() { gemma?.close(); gemma = null; runCatching { packs?.requestRemovePack(PACK) } }

    private val lock = Mutex()
    private var gemma: LlmInference? = null
    private val nano by lazy { runCatching { Generation.getClient() }.getOrNull() }

    val gemmaFile get() = File(context.filesDir, "gemma.task")

    suspend fun nanoStatus(): Int = runCatching { nano?.checkStatus() ?: FeatureStatus.UNAVAILABLE }.getOrDefault(FeatureStatus.UNAVAILABLE)

    /** Asks Google's AICore to download Gemini Nano (free, on the phone). */
    suspend fun downloadNano() { runCatching { nano?.download()?.collect { } } }

    suspend fun engine(): AiEngine = when {
        nanoStatus() == FeatureStatus.AVAILABLE -> AiEngine.NANO
        gemmaModel() != null -> AiEngine.GEMMA
        else -> AiEngine.RULES
    }

    /** One reply, or null on any failure or after 25 s. */
    suspend fun write(prompt: String): Pair<String, AiEngine>? = lock.withLock {
        withTimeoutOrNull(25_000) {
            when (engine()) {
                AiEngine.NANO -> runCatching { nano!!.generateContent(prompt).candidates.firstOrNull()?.text }.getOrNull()?.let { it to AiEngine.NANO }
                AiEngine.GEMMA -> withContext(Dispatchers.Default) {
                    runCatching {
                        val m = gemma ?: LlmInference.createFromOptions(
                            context, LlmInference.LlmInferenceOptions.builder().setModelPath(gemmaModel()!!.path).setMaxTokens(512).build(),
                        ).also { gemma = it }
                        m.generateResponse(prompt)
                    }.getOrNull()?.let { it to AiEngine.GEMMA }
                }
                AiEngine.RULES -> null
            }
        }
    }

    fun removeGemma() { gemma?.close(); gemma = null; gemmaFile.delete() }
}

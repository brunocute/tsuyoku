package com.tsuyoku.trainer

import android.content.Context
import android.app.ActivityManager
import android.os.Build
import android.os.StatFs
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.tsuyoku.ai.DeviceCheck
import com.tsuyoku.ai.DeviceFacts
import com.tsuyoku.ai.LocalModel
import com.tsuyoku.ai.ModelFiles
import com.tsuyoku.ai.Recommendation
import com.tsuyoku.ai.ReplyRules
import com.tsuyoku.ai.ReplyText
import com.tsuyoku.ai.Tier
import com.tsuyoku.data.Measure
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Which model writes the coach's words. The rules always decide the numbers. */
enum class AiEngine(val label: String) { GEMMA("Gemma 4 E2B"), QWEN("Qwen3 0.6B"), RULES("Built-in messages") }

/**
 * Prompts and safety checks for AI coach messages (item 22 + AI). The model only rewords a plan
 * the rules already made; a reply that adds a number the plan doesn't have, gets long, or
 * claims to be a person is thrown away and the rule message shows instead.
 */
object CoachPrompt {
    const val STYLE = ReplyRules.STYLE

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
        Change.BACK_AFTER_BREAK -> "the user is back after a break, so it's under last time"
    }

    // [STYLE] goes in as the model's system instruction; the prompt carries only the facts.
    fun intro(facts: String) = "Facts: $facts\n\nWrite the coach's message for today."
    fun why(facts: String) = "Facts: $facts\n\nExplain why the plan is what it is. End by saying to stop if anything hurts."

    /** The reply if it's safe to show, else null (then the rule message shows). */
    fun clean(reply: String?, facts: String): String? = ReplyRules.clean(reply, facts)
}

/**
 * Part 3: the coach's words come from a model running on this phone through LiteRT-LM, or from
 * the built-in messages. Capable phones use Gemma 4 E2B, smaller ones Qwen3 0.6B (thinking off),
 * weak ones the built-in messages ([DeviceCheck]). Nothing is downloaded without a tap, nothing
 * leaves the phone, and no cloud AI or key is used.
 *
 * Fallback: a model that crashes the app (found on the next start by the "loading" mark), fails
 * to load, or is too slow twice is set aside, and the next tier is used. The model never runs
 * while the camera is counting ([cameraBusy]).
 */
class AiCoach(private val context: Context) {
    companion object {
        /** Longest wait for one reply before the built-in message stays. */
        const val TIMEOUT_MS = 25_000L
        /** System instruction for reading a typed goal: JSON only, checked by GoalReader.fromAi. */
        const val GOAL_SYSTEM = "You turn a typed fitness goal into JSON for an app. Reply with one JSON object only, no other text."
        /** Slower than this counts as a strike; two strikes set the model aside. */
        const val SLOW_MS = 15_000L
        /** Camera screens open (counting reps): the model must not compete for the CPU or memory. */
        private val cameraOpen = java.util.concurrent.atomic.AtomicInteger(0)
        val cameraBusy: Boolean get() = cameraOpen.get() > 0
        fun cameraOpened() { cameraOpen.incrementAndGet() }
        fun cameraClosed() { cameraOpen.updateAndGet { maxOf(0, it - 1) } }
    }

    val files = ModelFiles(context)
    private val prefs = context.getSharedPreferences("local_ai", Context.MODE_PRIVATE)
    private val lock = Mutex()
    /** One thread for the model, so a reply still running after a timeout never overlaps the next. */
    private val aiThread = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "local-ai").apply { isDaemon = true } }.asCoroutineDispatcher()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + aiThread)
    private var running: kotlinx.coroutines.Deferred<String?>? = null
    private var engine: Engine? = null
    private var engineModel: LocalModel? = null

    init {
        // The app died while a model was loading or writing last time: that model (on that
        // backend) is not tried again until you ask for it.
        prefs.getString("loading", null)?.let { mark ->
            val (id, backend) = mark.split('|').let { it[0] to it.getOrElse(1) { "cpu" } }
            if (!lastExitWasCrash()) { prefs.edit().remove("loading").apply(); return@let }
            if (backend == "gpu") prefs.edit().putBoolean("noGpu_$id", true).apply()
            else prefs.edit().putString("setAside_$id", "It closed the app last time it ran.").apply()
            prefs.edit().remove("loading").apply()
        }
    }

    /** Android 11+: only a crash or running out of memory counts, not swiping the app away. */
    private fun lastExitWasCrash(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return true
        val am = context.getSystemService(ActivityManager::class.java)
        val last = runCatching { am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() }.getOrNull() ?: return true
        return last.reason in setOf(
            android.app.ApplicationExitInfo.REASON_CRASH, android.app.ApplicationExitInfo.REASON_CRASH_NATIVE,
            android.app.ApplicationExitInfo.REASON_LOW_MEMORY, android.app.ApplicationExitInfo.REASON_ANR,
        )
    }

    /** Installed from Google Play; false for USB installs (which show the AI test menu). */
    fun fromPlay(): Boolean = runCatching {
        val pm = context.packageManager
        val installer = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(context.packageName).installingPackageName
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(context.packageName)
        installer == "com.android.vending"
    }.getOrDefault(false)

    fun deviceFacts(): DeviceFacts {
        val am = context.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val free = runCatching { StatFs(context.filesDir.path).availableBytes }.getOrDefault(0L)
        val chip = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        return DeviceFacts(mi.totalMem, am.isLowRamDevice, Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS.toList(), free, chip)
    }

    fun recommend(): Recommendation = DeviceCheck.recommend(deviceFacts())

    /** The model you picked (Switch), else the recommended one if it's here, else any that's here. */
    var chosen: LocalModel?
        get() = LocalModel.byId(prefs.getString("chosen", null))
        set(v) { prefs.edit().putString("chosen", v?.name).apply() }

    fun setAsideReason(m: LocalModel): String? = prefs.getString("setAside_${m.name}", null)
    fun tryAgain(m: LocalModel) { prefs.edit().remove("setAside_${m.name}").remove("slow_${m.name}").remove("noGpu_${m.name}").apply() }

    /** The model that writes now, or null for the built-in messages. */
    fun activeModel(): LocalModel? {
        val usable = files.installed().filter { setAsideReason(it) == null }
        if (usable.isEmpty()) return null
        chosen?.takeIf { it in usable }?.let { return it }
        val rec = recommend()
        if (rec.tier == Tier.BUILT_IN) return null
        // Prefer the recommended model, then the smaller one (a falling-back phone goes down a tier).
        return rec.model?.takeIf { it in usable } ?: usable.minByOrNull { it.sizeBytes }
    }

    fun engine(): AiEngine = when (activeModel()) {
        LocalModel.GEMMA4_E2B -> AiEngine.GEMMA
        LocalModel.QWEN3_06B -> AiEngine.QWEN
        null -> AiEngine.RULES
    }

    /** Old Gemma 3 files from earlier versions: no longer used; Settings offers to remove them. */
    fun oldFiles(): List<File> = listOfNotNull(
        File(context.filesDir, "gemma.task").takeIf { it.exists() },
        runCatching { context.getExternalFilesDir(null) }.getOrNull()?.let { File(it, "model.task") }?.takeIf { it.exists() },
    )

    fun removeOldFiles() { oldFiles().forEach { it.delete() } }

    /** Frees the model's memory (camera starting, model removed or switched). */
    suspend fun release() = lock.withLock { running?.await(); closeEngine() }

    private fun closeEngine() { runCatching { engine?.close() }; engine = null; engineModel = null }

    suspend fun remove(m: LocalModel) = lock.withLock {
        running?.await()
        if (engineModel == m) closeEngine()
        files.remove(m)
        if (chosen == m) chosen = null
    }

    private fun strike(m: LocalModel, why: String) {
        val n = prefs.getInt("slow_${m.name}", 0) + 1
        prefs.edit().putInt("slow_${m.name}", n).apply()
        if (n >= 2) prefs.edit().putString("setAside_${m.name}", why).apply()
    }

    /** One reply, or null (then the built-in message shows): no model, camera counting, error, or too slow. */
    suspend fun write(prompt: String, system: String = CoachPrompt.STYLE): Pair<String, AiEngine>? {
        if (cameraBusy) return null
        return lock.withLock {
            if (cameraBusy) return@withLock null
            val m = activeModel() ?: return@withLock null
            val kind = if (m == LocalModel.GEMMA4_E2B) AiEngine.GEMMA else AiEngine.QWEN
            // A reply from before is still being written (it went over time): wait, don't stack up.
            // A reply from before is still being written: wait for it to finish, then answer this one.
            running?.takeIf { it.isActive }?.let { withTimeoutOrNull(TIMEOUT_MS) { it.join() } }
            if (running?.isActive == true) return@withLock null
            val t0 = System.currentTimeMillis()
            val job = scope.async { runCatching { generate(m, prompt, system) }.getOrNull() }
            running = job
            val reply = withTimeoutOrNull(TIMEOUT_MS) { job.await() }
            val timedOut = reply == null && job.isActive
            val ms = System.currentTimeMillis() - t0
            when {
                timedOut -> strike(m, "It was too slow on this phone.")
                reply == null -> { prefs.edit().putString("setAside_${m.name}", "It failed to start on this phone.").apply(); closeEngine() }
                ms > SLOW_MS -> strike(m, "It was too slow on this phone.")
                else -> prefs.edit().remove("slow_${m.name}").apply()
            }
            reply?.let { ReplyText.tidy(it) }?.takeIf { it.isNotBlank() }?.let { it to kind }
        }
    }

    private fun generate(m: LocalModel, prompt: String, system: String): String {
        val e = engine?.takeIf { engineModel == m } ?: run {
            closeEngine()
            load(m)
        }
        val gpu = (e.engineConfig.backend is Backend.GPU)
        prefs.edit().putString("loading", "${m.name}|${if (gpu) "gpu" else "cpu"}").commit()
        try {
            val conv = e.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(system),
                    samplerConfig = if (system == GOAL_SYSTEM) SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0) else SamplerConfig(topK = 40, topP = 0.9, temperature = 0.6),
                ),
            )
            return conv.use { it.sendMessage(prompt).toString() }
        } finally {
            prefs.edit().remove("loading").commit()
        }
    }

    /** GPU first where it hasn't failed before (faster, less memory), else CPU. */
    private fun load(m: LocalModel): Engine {
        val path = files.file(m).path
        val cache = context.cacheDir.path
        if (!prefs.getBoolean("noGpu_${m.name}", false)) {
            prefs.edit().putString("loading", "${m.name}|gpu").commit()
            val gpu = runCatching { Engine(EngineConfig(modelPath = path, backend = Backend.GPU(), cacheDir = cache)).also { it.initialize() } }.getOrNull()
            prefs.edit().remove("loading").commit()
            if (gpu != null) { engine = gpu; engineModel = m; return gpu }
            prefs.edit().putBoolean("noGpu_${m.name}", true).apply()
        }
        prefs.edit().putString("loading", "${m.name}|cpu").commit()
        try {
            val cpu = Engine(EngineConfig(modelPath = path, backend = Backend.CPU(), cacheDir = cache)).also { it.initialize() }
            engine = cpu; engineModel = m
            return cpu
        } finally {
            prefs.edit().remove("loading").commit()
        }
    }
}

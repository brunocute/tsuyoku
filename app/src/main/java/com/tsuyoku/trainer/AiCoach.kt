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
import kotlinx.coroutines.withContext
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
        const val SET_SYSTEM = "You describe one exercise set for a fitness app as JSON. Reply with one JSON object only, no other text."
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

    /** The phone's memory in GB (for the usage log's low/mid/high class). */
    fun deviceRamGb(): Double = deviceFacts().totalRamBytes / 1_073_741_824.0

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

    /** One reply, or null on any failure. Older callers; new code uses [run] to show the reason. */
    suspend fun write(prompt: String, system: String = CoachPrompt.STYLE): Pair<String, AiEngine>? =
        (run(prompt, system) as? AiOutcome.Ok)?.let { it.text to it.engine }

    /**
     * Runs one prompt and says exactly what happened (NEXT2 2): the reply, or why there is none.
     * Every run is recorded for the AI status screen: time, duration, raw output, error.
     */
    suspend fun run(prompt: String, system: String = CoachPrompt.STYLE): AiOutcome {
        if (cameraBusy) return record(AiOutcome.Failed(AiFail.CAMERA_OPEN, "The camera is counting. AI runs after you leave it."))
        return lock.withLock {
            if (cameraBusy) return@withLock record(AiOutcome.Failed(AiFail.CAMERA_OPEN, "The camera is counting. AI runs after you leave it."))
            val m = activeModel() ?: return@withLock record(AiOutcome.Failed(AiFail.NO_MODEL, noModelReason()))
            val kind = if (m == LocalModel.GEMMA4_E2B) AiEngine.GEMMA else AiEngine.QWEN
            // A reply from before is still being written: wait for it, never stack runs.
            running?.takeIf { it.isActive }?.let { withTimeoutOrNull(TIMEOUT_MS) { it.join() } }
            if (running?.isActive == true) return@withLock record(AiOutcome.Failed(AiFail.BUSY, "The model is still busy with the last request."))
            val t0 = System.currentTimeMillis()
            var error: Throwable? = null
            val job = scope.async { runCatching { generate(m, prompt, system) }.onFailure { error = it }.getOrNull() }
            running = job
            val reply = withTimeoutOrNull(TIMEOUT_MS) { job.await() }
            val timedOut = reply == null && job.isActive
            val ms = System.currentTimeMillis() - t0
            prefs.edit().putString("lastRaw", reply?.take(2_000)).apply()
            when {
                timedOut -> { strike(m, "It was too slow on this phone."); record(AiOutcome.Failed(AiFail.TIMEOUT, "No answer within ${TIMEOUT_MS / 1000} s."), ms) }
                reply == null -> {
                    val why = error?.let { "${it.javaClass.simpleName}: ${it.message ?: "no message"}" } ?: "The model gave no output."
                    closeEngine()
                    record(AiOutcome.Failed(AiFail.ERROR, why.take(300)), ms)
                }
                else -> {
                    if (ms > SLOW_MS) strike(m, "It was too slow on this phone.") else prefs.edit().remove("slow_${m.name}").apply()
                    val text = ReplyText.tidy(reply)
                    if (text.isBlank()) record(AiOutcome.Failed(AiFail.EMPTY, "The model's answer was empty."), ms)
                    else record(AiOutcome.Ok(text, kind, ms), ms)
                }
            }
        }
    }

    private fun noModelReason(): String {
        val installed = files.installed()
        return when {
            installed.isEmpty() -> "No AI model is on this phone."
            else -> installed.joinToString(" ") { "${it.label}: ${setAsideReason(it) ?: "not usable"}" }
        }
    }

    private fun record(o: AiOutcome, ms: Long? = null): AiOutcome {
        val e = prefs.edit().putLong("lastRunAt", System.currentTimeMillis())
        if (ms != null) e.putLong("lastMs", ms) else e.remove("lastMs")
        when (o) {
            is AiOutcome.Ok -> e.remove("lastError").putBoolean("lastOk", true)
            is AiOutcome.Failed -> e.putString("lastError", o.reason).putBoolean("lastOk", false)
        }
        e.apply()
        return o
    }

    /** Saves a failure found after the model answered (its JSON didn't pass the checks). */
    fun recordParseFailure(reason: String) { prefs.edit().putString("lastError", reason).putBoolean("lastOk", false).apply() }

    /** Why the coach and AI analysis are hidden, or null when they can show (NEXT2 2). */
    fun coachBlock(mode: com.tsuyoku.data.AiMode): String? = CoachGate.blockReason(mode, activeModel() != null, recommend().model != null)

    /** What the AI status screen shows. */
    fun status(): AiStatus = AiStatus(
        installed = files.installed(),
        partial = LocalModel.entries.filter { files.partBytes(it) > 0 || (files.file(it).exists() && !files.ready(it)) },
        active = activeModel(),
        loaded = engineModel,
        setAside = LocalModel.entries.mapNotNull { m -> setAsideReason(m)?.let { m to it } }.toMap(),
        lastRunAt = prefs.getLong("lastRunAt", 0L).takeIf { it > 0 },
        lastMs = prefs.getLong("lastMs", -1L).takeIf { it >= 0 },
        lastOk = prefs.getBoolean("lastOk", false),
        lastError = prefs.getString("lastError", null),
        lastRaw = prefs.getString("lastRaw", null),
    )

    /** Fix: check the file again (size and SHA-256), clear set-asides and reload. */
    suspend fun repair(m: LocalModel): String = lock.withLock {
        closeEngine()
        val f = files.file(m)
        if (!f.exists()) return@withLock "The ${m.label} file is missing. Download it again in Settings, AI."
        if (f.length() != m.sizeBytes) { files.remove(m); return@withLock "The ${m.label} file was incomplete (${f.length()} of ${m.sizeBytes} bytes) and was removed. Download it again." }
        val sha = withContext(kotlinx.coroutines.Dispatchers.IO) {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input -> val buf = ByteArray(1 shl 16); while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        if (!sha.equals(m.sha256, ignoreCase = true)) { files.remove(m); return@withLock "The ${m.label} file was damaged (checksum didn't match) and was removed. Download it again." }
        files.markReady(m)
        tryAgain(m)
        val loaded = runCatching { withContext(aiThread) { load(m) } }
        loaded.exceptionOrNull()?.let { return@withLock "${m.label} is fine on disk but won't load: ${it.javaClass.simpleName}: ${it.message}".take(300) }
        "${m.label} checked and loaded."
    }

    private fun generate(m: LocalModel, prompt: String, system: String): String {
        if (AiGate.hot(context)) throw IllegalStateException("The phone is too hot. Let it cool, then retry.")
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
                    samplerConfig = if (system == GOAL_SYSTEM || system == SET_SYSTEM) SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0) else SamplerConfig(topK = 40, topP = 0.9, temperature = 0.6),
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


/** Why an AI run failed, for the "AI failed: <reason>" line and the status screen. */
enum class AiFail { NO_MODEL, CAMERA_OPEN, BUSY, TIMEOUT, ERROR, EMPTY, PARSE, HOT, BATTERY }

sealed interface AiOutcome {
    data class Ok(val text: String, val engine: AiEngine, val ms: Long) : AiOutcome
    data class Failed(val kind: AiFail, val reason: String) : AiOutcome
}

data class AiStatus(
    val installed: List<LocalModel>,
    val partial: List<LocalModel>,
    val active: LocalModel?,
    val loaded: LocalModel?,
    val setAside: Map<LocalModel, String>,
    val lastRunAt: Long?,
    val lastMs: Long?,
    val lastOk: Boolean,
    val lastError: String?,
    val lastRaw: String?,
)

/** Phone conditions for heavy AI work (NEXT2 3): too hot, battery low or saver on. */
object AiGate {
    /** PowerManager thermal status MODERATE or worse counts as hot. */
    fun thermal(context: Context): Int = if (Build.VERSION.SDK_INT >= 29) context.getSystemService(android.os.PowerManager::class.java).currentThermalStatus else 0
    fun hot(context: Context): Boolean = Build.VERSION.SDK_INT >= 29 && thermal(context) >= android.os.PowerManager.THERMAL_STATUS_MODERATE
    fun thermalLabel(status: Int): String = when (status) {
        0 -> "Cool"; 1 -> "Light"; 2 -> "Moderate (too hot for AI)"; 3 -> "Severe"; 4 -> "Critical"; 5 -> "Emergency"; 6 -> "Shutdown"; else -> "Unknown"
    }
    fun battery(context: Context): Int = context.getSystemService(android.os.BatteryManager::class.java).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    fun saver(context: Context): Boolean = context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
    fun charging(context: Context): Boolean = context.getSystemService(android.os.BatteryManager::class.java).isCharging

    /** Null when the phone is fine for AI after a set, else the plain reason it's skipped. */
    fun skipReason(context: Context, onlyCharging: Boolean = false, onlyCool: Boolean = false): String? =
        AiRules.skipReason(thermal(context), battery(context), saver(context), charging(context), onlyCharging, onlyCool)
}

/** Pure checks for when after-set AI may run; tested on mock phones. */
/** Whether the coach and AI analysis show (NEXT2 2). Pure, so it's tested. */
object CoachGate {
    const val NO_AI = "Coach needs the on-phone AI. This phone doesn't have it."

    fun blockReason(mode: com.tsuyoku.data.AiMode, hasWorkingModel: Boolean, phoneCanRun: Boolean): String? = when {
        mode == com.tsuyoku.data.AiMode.OFF -> "Coach and AI analysis are off because On-phone AI is set to Off."
        !hasWorkingModel && phoneCanRun -> "$NO_AI Download a model below to turn it on."
        !hasWorkingModel -> NO_AI
        else -> null
    }
}

object AiRules {
    const val LOW_BATTERY = 20

    fun skipReason(thermal: Int, battery: Int, saver: Boolean, charging: Boolean, onlyCharging: Boolean, onlyCool: Boolean): String? = when {
        thermal >= 2 -> "Skipped: the phone is warm. It'll run when it cools."
        onlyCool && thermal >= 1 -> "Skipped: you chose AI only when the phone is cool."
        saver -> "Skipped: battery saver is on."
        battery in 0 until LOW_BATTERY && !charging -> "Skipped: battery is low ($battery%)."
        onlyCharging && !charging -> "Skipped: you chose AI only while charging."
        else -> null
    }
}

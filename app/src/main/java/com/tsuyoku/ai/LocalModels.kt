package com.tsuyoku.ai

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * The on-phone models the coach can use (Part 3), both run by LiteRT-LM. Sources, sizes and
 * SHA-256 sums were read from the official Hugging Face listings (litert-community, the LiteRT
 * team's org) on 2026-12-05; both are Apache-2.0 and need no account or key.
 */
enum class LocalModel(
    val label: String,
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String,
    val licence: String,
    val licenceUrl: String,
    val author: String,
    /** Qwen3's "nothink" file has thinking switched off inside the file itself. */
    val note: String,
) {
    GEMMA4_E2B(
        "Gemma 4 E2B",
        "gemma-4-E2B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        2_588_147_712L,
        "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
        "Apache-2.0", "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm",
        "Google", "Best writing; for phones with 8 GB of memory or more.",
    ),
    QWEN3_06B(
        "Qwen3 0.6B",
        "qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
        "https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/main/qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
        347_251_840L,
        "2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139",
        "Apache-2.0", "https://huggingface.co/litert-community/Qwen3-0.6B-int4",
        "Alibaba Qwen team (converted by litert-community)", "Small and quick (int4, thinking off); for phones with less memory.",
    );

    val sizeText: String get() = sizeText(sizeBytes)

    companion object {
        fun sizeText(bytes: Long): String =
            if (bytes >= 1_000_000_000L) "%.1f GB".format(bytes / 1e9) else "${(bytes / 1e6).roundToInt()} MB"

        fun byId(id: String?): LocalModel? = entries.firstOrNull { it.name == id }

        /** A file is one of ours if its size matches exactly (the checksum then confirms it). */
        fun bySize(bytes: Long): LocalModel? = entries.firstOrNull { it.sizeBytes == bytes }
    }
}

/** What this phone should run, and why in plain words. */
enum class Tier { GEMMA, QWEN, BUILT_IN }

data class DeviceFacts(
    val totalRamBytes: Long,
    val lowRamDevice: Boolean,
    val sdk: Int,
    val abis: List<String>,
    val freeBytes: Long,
    val chip: String = "",
)

data class Recommendation(val tier: Tier, val model: LocalModel?, val reasons: List<String>, val enoughSpace: Boolean, val neededBytes: Long)

/**
 * Picks a tier from memory, Android version, chip and free storage. The code decides; nothing
 * here asks a model. Numbers come from the model cards: Gemma 4 E2B peaks near 1.7 GB of memory
 * on CPU, Qwen3 0.6B near 1 GB, so each needs a phone with room left for the app and system.
 */
object DeviceCheck {
    const val GIB = 1L shl 30
    /** 8 GB phones report about 7.2–7.6 GiB. */
    val GEMMA_RAM = (6.8 * GIB).toLong()
    /** 4 GB phones report about 3.5–3.8 GiB. */
    val QWEN_RAM = (3.3 * GIB).toLong()
    const val GEMMA_MIN_SDK = 31
    const val QWEN_MIN_SDK = 26
    /** Room to spare after the download, so the phone never fills up. */
    const val GEMMA_SPARE = 1_000_000_000L
    const val QWEN_SPARE = 300_000_000L

    fun needed(m: LocalModel) = m.sizeBytes + if (m == LocalModel.GEMMA4_E2B) GEMMA_SPARE else QWEN_SPARE

    private fun gib(b: Long) = "%.1f".format(b.toDouble() / GIB)

    fun recommend(d: DeviceFacts): Recommendation {
        val reasons = mutableListOf<String>()
        val is64 = d.abis.any { it == "arm64-v8a" || it == "x86_64" }
        if (!is64) return Recommendation(Tier.BUILT_IN, null, listOf("This phone's chip is 32-bit, and the AI library needs a 64-bit chip."), true, 0)
        if (d.lowRamDevice) return Recommendation(Tier.BUILT_IN, null, listOf("Android marks this phone as low on memory, so a model would slow it down."), true, 0)
        val gemmaRam = d.totalRamBytes >= GEMMA_RAM
        val gemmaSdk = d.sdk >= GEMMA_MIN_SDK
        if (gemmaRam && gemmaSdk) {
            reasons += "${gib(d.totalRamBytes)} GB of memory and Android ${android(d.sdk)}: enough for Gemma 4 E2B."
            val need = needed(LocalModel.GEMMA4_E2B)
            if (d.freeBytes >= need) return Recommendation(Tier.GEMMA, LocalModel.GEMMA4_E2B, reasons, true, need)
            reasons += "But only ${LocalModel.sizeText(d.freeBytes)} is free and Gemma needs ${LocalModel.sizeText(need)}, so the smaller Qwen3 is suggested."
        } else {
            if (!gemmaRam) reasons += "${gib(d.totalRamBytes)} GB of memory: Gemma 4 E2B needs about 8 GB phones."
            if (!gemmaSdk) reasons += "Android ${android(d.sdk)}: Gemma 4 E2B is set for Android 12 or newer."
        }
        if (d.totalRamBytes < QWEN_RAM) return Recommendation(Tier.BUILT_IN, null, reasons + "Under 4 GB of memory, so the built-in messages are used.", true, 0)
        if (d.sdk < QWEN_MIN_SDK) return Recommendation(Tier.BUILT_IN, null, reasons + "Android is too old for the AI library.", true, 0)
        val need = needed(LocalModel.QWEN3_06B)
        if (!(gemmaRam && gemmaSdk)) reasons += "Qwen3 0.6B fits: small, quick, about 1 GB of memory while writing."
        return Recommendation(Tier.QWEN, LocalModel.QWEN3_06B, reasons, d.freeBytes >= need, need)
    }

    fun android(sdk: Int) = when (sdk) {
        26 -> "8"; 27 -> "8.1"; 28 -> "9"; 29 -> "10"; 30 -> "11"; 31 -> "12"; 32 -> "12L"; 33 -> "13"; 34 -> "14"; 35 -> "15"; 36 -> "16"
        else -> if (sdk > 36) "${sdk - 20}" else "API $sdk"
    }
}

object Checksum {
    fun sha256(input: InputStream, onBytes: (Long) -> Unit = {}): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1 shl 16)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n); total += n
            onBytes(total)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256(f: File, onBytes: (Long) -> Unit = {}) = f.inputStream().use { sha256(it, onBytes) }

    /** Matches a file to a model by exact size, then checksum. Null if it isn't one of ours. */
    fun identify(f: File, onBytes: (Long) -> Unit = {}): LocalModel? {
        val m = LocalModel.bySize(f.length()) ?: return null
        return m.takeIf { sha256(f, onBytes) == it.sha256 }
    }
}

/** Range resume: what to ask for, and whether the server's answer lets us append. */
object Resume {
    fun rangeHeader(have: Long): String? = if (have > 0) "bytes=$have-" else null

    /** 206 with a Content-Range starting where we are: append. 200: start again. Else: error. */
    fun decide(code: Int, contentRange: String?, have: Long): Decision = when {
        code == 206 && contentRange?.startsWith("bytes $have-") == true -> Decision.APPEND
        code == 200 -> Decision.RESTART
        code == 416 -> Decision.RESTART
        else -> Decision.FAIL
    }

    enum class Decision { APPEND, RESTART, FAIL }
}

/** Strips anything a model adds around the message (thinking blocks, role tags). */
object ReplyText {
    fun tidy(raw: String): String = raw
        .replace(Regex("(?s)<think>.*?</think>"), "")
        .replace(Regex("<\\|[^|]*\\|>"), "")
        .replace(Regex("^(?i)(coach|assistant|model)\\s*:\\s*"), "")
        .trim()
}

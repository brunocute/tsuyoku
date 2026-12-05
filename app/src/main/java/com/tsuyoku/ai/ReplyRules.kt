package com.tsuyoku.ai

/**
 * The words the model is given and the checks every reply must pass (Part 3). Plain Kotlin with
 * no Android parts, so tools/ai-check runs the very same rules against the real models.
 * The code picks every number; a reply that adds one, gets long or claims to be a person is
 * thrown away and the built-in message shows instead.
 */
object ReplyRules {
    const val STYLE = "You write one or two short, warm, plain sentences for a fitness app's on-phone coach. " +
        "Never invent numbers, never change the plan, never give medical advice, never say you are a person or a chatbot. " +
        "No emoji, no lists, no quotes. Under 45 words."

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

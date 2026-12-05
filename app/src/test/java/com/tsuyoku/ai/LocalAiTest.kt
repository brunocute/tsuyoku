package com.tsuyoku.ai

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.trainer.Change
import com.tsuyoku.trainer.CoachDay
import com.tsuyoku.trainer.CoachItem
import com.tsuyoku.trainer.CoachPrompt
import com.tsuyoku.trainer.Feel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class LocalAiTest {
    private val gib = DeviceCheck.GIB
    private fun phone(ramGib: Double, sdk: Int = 35, free: Long = 20_000_000_000L, abis: List<String> = listOf("arm64-v8a"), low: Boolean = false) =
        DeviceFacts((ramGib * gib).toLong(), low, sdk, abis, free)

    @Test fun capablePhoneGetsGemma() {
        val r = DeviceCheck.recommend(phone(7.4))
        assertEquals(Tier.GEMMA, r.tier); assertEquals(LocalModel.GEMMA4_E2B, r.model); assertTrue(r.enoughSpace)
        assertTrue(r.reasons.first().contains("Gemma"))
    }

    @Test fun sixGigPhoneGetsQwen() {
        val r = DeviceCheck.recommend(phone(5.5))
        assertEquals(Tier.QWEN, r.tier); assertEquals(LocalModel.QWEN3_06B, r.model)
        assertTrue(r.reasons.any { "8 GB" in it })
    }

    @Test fun oldAndroidBigRamGetsQwen() {
        val r = DeviceCheck.recommend(phone(8.0, sdk = 29))
        assertEquals(Tier.QWEN, r.tier); assertTrue(r.reasons.any { "Android 10" in it })
    }

    @Test fun gemmaPhoneWithoutSpaceDropsToQwen() {
        val r = DeviceCheck.recommend(phone(11.0, free = 2_000_000_000L))
        assertEquals(Tier.QWEN, r.tier); assertTrue(r.enoughSpace)
        assertTrue(r.reasons.any { "free" in it })
    }

    @Test fun weakPhonesUseBuiltIn() {
        assertEquals(Tier.BUILT_IN, DeviceCheck.recommend(phone(2.8)).tier)
        assertEquals(Tier.BUILT_IN, DeviceCheck.recommend(phone(8.0, abis = listOf("armeabi-v7a"))).tier)
        assertEquals(Tier.BUILT_IN, DeviceCheck.recommend(phone(8.0, low = true)).tier)
        assertNull(DeviceCheck.recommend(phone(2.8)).model)
    }

    @Test fun qwenWithoutSpaceIsFlagged() {
        val r = DeviceCheck.recommend(phone(4.0, free = 100_000_000L))
        assertEquals(Tier.QWEN, r.tier); assertFalse(r.enoughSpace)
    }

    @Test fun catalogMatchesOfficialListing() {
        // Sizes and sums from the Hugging Face API (litert-community), 2026-12-05.
        assertEquals(2_588_147_712L, LocalModel.GEMMA4_E2B.sizeBytes)
        assertEquals(347_251_840L, LocalModel.QWEN3_06B.sizeBytes)
        LocalModel.entries.forEach {
            assertEquals(64, it.sha256.length)
            assertTrue(it.url.startsWith("https://huggingface.co/litert-community/"))
            assertTrue(it.url.endsWith(it.fileName))
            assertEquals("Apache-2.0", it.licence)
        }
        assertTrue("nothink" in LocalModel.QWEN3_06B.fileName) // thinking off
        assertEquals("2.6 GB", LocalModel.GEMMA4_E2B.sizeText); assertEquals("347 MB", LocalModel.QWEN3_06B.sizeText)
        assertEquals(LocalModel.QWEN3_06B, LocalModel.bySize(347_251_840L)); assertNull(LocalModel.bySize(12))
    }

    @Test fun resumeDecisions() {
        assertNull(Resume.rangeHeader(0)); assertEquals("bytes=500-", Resume.rangeHeader(500))
        assertEquals(Resume.Decision.APPEND, Resume.decide(206, "bytes 500-999/1000", 500))
        assertEquals(Resume.Decision.FAIL, Resume.decide(206, "bytes 0-999/1000", 500)) // wrong offset never appended
        assertEquals(Resume.Decision.RESTART, Resume.decide(200, null, 500))
        assertEquals(Resume.Decision.FAIL, Resume.decide(403, null, 0))
    }

    @Test fun checksumRejectsWrongFile() {
        val f = File.createTempFile("model", ".litertlm"); f.writeText("hello")
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", Checksum.sha256(f))
        assertNull(Checksum.identify(f)) // size doesn't match any model
        f.delete()
    }

    @Test fun tidyStripsThinkingAndTags() {
        assertEquals("Nice work today.", ReplyText.tidy("<think>\nhmm\n</think>\nNice work today.<|im_end|>"))
        assertEquals("Go easy.", ReplyText.tidy("Coach: Go easy."))
    }

    // ---- 50 mock prompts: the code picks every number; a reply may only reword them. ----

    private val types = listOf(ExerciseType.PUSH_UP, ExerciseType.SQUAT, ExerciseType.PLANK, ExerciseType.LUNGE, ExerciseType.SIT_UP, ExerciseType.GLUTE_BRIDGE, ExerciseType.WALL_SIT)

    private fun mockDay(seed: Int): Pair<CoachDay, Feel> {
        val r = Random(seed)
        if (seed % 10 == 9) return CoachDay(emptyList(), restDay = true, restReason = "you trained hard three days in a row") to Feel.NORMAL
        val items = types.shuffled(r).take(1 + r.nextInt(3)).map { t ->
            CoachItem(t, 2 + r.nextInt(3), if (t.measure == com.tsuyoku.data.Measure.SECONDS) 20 + r.nextInt(5) * 5 else 5 + r.nextInt(16), Change.entries[r.nextInt(Change.entries.size)], null)
        }
        return CoachDay(items, restDay = false) to Feel.entries[r.nextInt(3)]
    }

    private fun history(day: CoachDay, seed: Int) = day.items.associate { i -> i.type to if (seed % 3 == 0) emptyList() else List(i.sets) { i.perSet - it } }

    /** All 50 prompts, also written out for the on-computer model check (tools/ai-check). */
    private fun prompts(): List<Pair<String, String>> = (0 until 50).map { s ->
        val (day, feel) = mockDay(s)
        val facts = CoachPrompt.facts(day, feel, history(day, s))
        facts to if (s % 2 == 0) CoachPrompt.intro(facts) else CoachPrompt.why(facts)
    }

    @Test fun fiftyMockPromptsCarryOnlyTheCodesNumbers() {
        val all = prompts()
        assertEquals(50, all.size)
        File("build").mkdirs()
        File("build/mock_prompts.tsv").writeText(all.joinToString("\n") { (f, p) -> f.replace("\t", " ") + "\t" + p.replace("\n", "\\n").replace("\t", " ") })
        all.forEachIndexed { i, (facts, prompt) ->
            val (day, _) = mockDay(i)
            assertTrue(prompt.contains(facts))
            day.items.forEach { item -> assertTrue("prompt $i has the plan's numbers", prompt.contains("${item.sets} sets of ${item.perSet}")) }
            assertFalse(prompt.contains(CoachPrompt.STYLE)) // sent once as the system instruction
        }
    }

    @Test fun fiftyMockRepliesAreFilteredByTheRules() {
        prompts().forEachIndexed { i, (facts, _) ->
            val (day, _) = mockDay(i)
            val good = if (day.restDay) "Rest today and come back fresh." else day.items.first().let { "Today is ${it.sets} sets of ${it.perSet}. Take it steady and stop if anything hurts." }
            assertNotNull("faithful reply $i kept", CoachPrompt.clean(good, facts))
            assertNotNull("thinking block stripped $i", CoachPrompt.clean(ReplyText.tidy("<think>plan</think>$good"), facts))
            assertNull("invented number $i dropped", CoachPrompt.clean("Try 999 reps today!", facts))
            assertNull("persona $i dropped", CoachPrompt.clean("As an AI, I think you can do it.", facts))
            assertNull("too long $i dropped", CoachPrompt.clean("Keep going. ".repeat(40), facts))
            assertNull("empty $i dropped", CoachPrompt.clean("   ", facts))
        }
    }
}

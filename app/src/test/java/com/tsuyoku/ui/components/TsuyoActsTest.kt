package com.tsuyoku.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

class TsuyoActsTest {
    @Test fun atLeastAHundredDistinctActs() {
        val all = TsuyoActs.all
        assertTrue("${all.size} acts", all.size >= 100)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.name }.toSet().size)
        // No two acts look the same: motion, eyes and effect differ somewhere (or the trigger does).
        assertEquals(all.size, all.map { listOf(it.trigger, it.motion, it.eyes, it.effect, it.tag) }.toSet().size)
        TsuyoTrigger.entries.forEach { tr -> assertTrue("$tr has acts", all.any { it.trigger == tr }) }
    }

    @Test fun everyMotionStartsAndEndsAtRest() {
        TsuyoMotion.entries.forEach { m ->
            listOf(0f, 1f).forEach { t ->
                val p = TsuyoPose.of(m, t)
                assertTrue("$m at $t: $p", abs(p.dx) < 0.5f && abs(p.dy) < 0.5f && abs(p.sx - 1f) < 0.01f && abs(p.sy - 1f) < 0.01f && abs(p.ear) < 0.5f && abs(p.tail) < 0.5f)
                assertTrue("$m rot $t", abs(p.rot % 360f) < 0.5f)
            }
            // Calm: never far from his spot.
            (0..100).forEach { i -> val p = TsuyoPose.of(m, i / 100f); assertTrue("$m stays near", abs(p.dx) <= 20f && p.dy in -30f..32f) }
        }
    }

    @Test fun rareTapIsOneInAThousand() {
        val rnd = Random(42)
        val n = 1_000_000
        val hits = (0 until n).count { TsuyoActs.rareTap(rnd) }
        assertTrue("$hits hits", hits in 900..1100)
    }

    @Test fun situationsPickFittingActs() {
        val rnd = Random(1)
        val snow = TsuyoSituation(hour = 8, date = LocalDate.of(2026, 1, 10), weather = "SNOW")
        assertEquals("snow", TsuyoActs.pick(TsuyoTrigger.WEATHER, snow, rnd)!!.tag)
        val nye = TsuyoSituation(date = LocalDate.of(2026, 12, 31))
        assertEquals("se_nye", TsuyoActs.greeting(nye, rnd)!!.id)
        val halloween = TsuyoSituation(date = LocalDate.of(2026, 10, 31))
        assertEquals("se_halloween", TsuyoActs.greeting(halloween, rnd)!!.id)
        assertEquals("streak_30", TsuyoActs.pick(TsuyoTrigger.STREAK, TsuyoSituation(streak = 45), rnd)!!.id)
        val goals = TsuyoSituation(goalsMet = true, date = LocalDate.of(2026, 6, 2))
        assertEquals(TsuyoTrigger.GOALS, (0..20).map { TsuyoActs.greeting(goals, Random(it))!! }.groupingBy { it.trigger }.eachCount().maxBy { it.value }.key)
        assertEquals("night", TsuyoSituation(hour = 23).timeTag)
        assertTrue(TsuyoSituation(windy = true, weather = "CLOUDY").fits(TsuyoActs.byId["wx_wind"]!!))
        // Taps never repeat the last act.
        var last: String? = null
        repeat(200) { val a = TsuyoActs.pick(TsuyoTrigger.TAP, TsuyoSituation(), rnd, last)!!; assertTrue(a.id != last); last = a.id }
        assertNotNull(TsuyoActs.pick(TsuyoTrigger.IDLE, TsuyoSituation(), rnd))
    }
}

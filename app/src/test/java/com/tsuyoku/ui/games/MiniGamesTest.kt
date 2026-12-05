package com.tsuyoku.ui.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 14: the rules of both mini games. */
class MiniGamesTest {
    @Test fun bubblesRiseSlowlyAndKeepComing() {
        val g = BubbleGame(height = 1.6f, seed = 3)
        val first = g.bubbles.first()
        val y0 = first.y
        repeat(60) { g.step(1 / 60f) }
        val moved = y0 - first.y
        assertTrue("moved $moved in 1 s", moved > 0.03f && moved < 0.25f) // slow: several seconds to cross
        repeat(60 * 30) { g.step(1 / 60f) }
        assertTrue(g.bubbles.isNotEmpty())
        assertTrue(g.bubbles.size <= 9)
    }

    @Test fun tappingABubblePopsItAndMissingDoesNot() {
        val g = BubbleGame(height = 1.6f, seed = 5)
        val b = g.bubbles.last()
        assertTrue(g.tap(g.xOf(b), b.y))
        assertEquals(1, g.popped)
        assertFalse(g.bubbles.contains(b))
        assertEquals(1, g.pops.size)
        assertFalse(g.tap(-5f, -5f))
        assertEquals(1, g.popped)
        repeat(60) { g.step(1 / 60f) }
        assertTrue(g.pops.isEmpty()) // the burst fades out
    }

    @Test fun overhangIsCutOff() {
        val s = BlockStack(seed = 1)
        s.place(0.3f) // tower top is 0.2..0.8; block 0.3..0.9
        assertEquals(BlockStack.Drop.CUT, s.drop())
        val top = s.tower.last()
        assertEquals(0.3f, top.x, 1e-4f)
        assertEquals(0.5f, top.w, 1e-4f)
        assertEquals(1, s.falling.size)
        assertEquals(0.1f, s.falling.first().w, 1e-4f)
        assertEquals(0.5f, s.w, 1e-4f) // the next block is the new width
    }

    @Test fun perfectDropsSnapAndEveryThirdGrows() {
        val s = BlockStack(seed = 1)
        s.place(0.25f); s.drop() // cut to 0.25..0.8 (w 0.55)
        repeat(2) { s.place(s.tower.last().x + 0.005f); assertEquals(BlockStack.Drop.PERFECT, s.drop()) }
        assertEquals(0.55f, s.tower.last().w, 1e-4f)
        s.place(s.tower.last().x); assertEquals(BlockStack.Drop.PERFECT, s.drop())
        assertEquals(3, s.perfectStreak)
        assertEquals(0.6f, s.tower.last().w, 1e-4f) // grew back, never past the start width
    }

    @Test fun aMissStartsAgainAndKeepsTheBest() {
        val s = BlockStack(seed = 1)
        s.place(0.2f); s.drop(); s.place(0.2f); s.drop()
        assertEquals(2, s.height)
        s.place(0f)
        // Shrink the tower to the right so a block at the far left misses.
        val t = BlockStack(seed = 2)
        t.place(0.4f); t.drop() // 0.4..0.8
        t.place(0.4f + 0.39f); t.drop() // 0.79..0.8
        t.place(0f)
        assertEquals(BlockStack.Drop.MISS, t.drop())
        assertEquals(0, t.height)
        assertEquals(2, t.best)
        assertEquals(1, t.resets)
    }

    @Test fun theSlidingBlockStaysInsideAndSpeedsUp() {
        val s = BlockStack(seed = 4)
        val slow = s.speed
        repeat(600) { s.step(1 / 60f); assertTrue(s.x >= 0f && s.x + s.w <= 1f + 1e-5f) }
        repeat(10) { s.place(s.tower.last().x); s.drop() }
        assertTrue(s.speed > slow)
    }
}

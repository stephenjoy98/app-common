package io.github.stephenjoy98.common.haptics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of docs/HAPTICS.md, on the patterns and on what's played when. */
class BeatsTest {
    @Test
    fun `every kind feels different`() = assertEquals(Haptic.entries.size, Haptic.entries.map { it.beats }.distinct().size)

    @Test
    fun `strengths are ones a phone can play and nothing goes on for long`() {
        for (h in Haptic.entries) {
            assertTrue("$h", h.beats.all { it.strength in 0.2f..1f && it.after >= 0 })
            assertTrue("$h lasts ${h.beats.lasts} ms", h.beats.lasts <= if (h == Haptic.BURST) 1000 else 600)
        }
        for (h in listOf(Haptic.TAP, Haptic.SELECT, Haptic.STEP)) assertTrue("$h", h.beats.lasts <= 20)
    }

    @Test
    fun `what comes often is fainter than what matters`() {
        fun force(h: Haptic) = h.beats.sumOf { (it.strength * it.touch.lasts).toDouble() }
        val order = listOf(Haptic.STEP, Haptic.SELECT, Haptic.TAP, Haptic.ON, Haptic.CONFIRM, Haptic.REJECT)
        for ((a, b) in order.zipWithNext()) assertTrue("$a is fainter than $b", force(a) < force(b))
    }

    @Test
    fun `a poor motor is spared touches and not outcomes`() {
        for (h in listOf(Haptic.TAP, Haptic.SELECT, Haptic.ON, Haptic.OFF, Haptic.STEP, Haptic.DROP)) assertTrue("$h", h.beats.light)
        for (h in listOf(Haptic.CONFIRM, Haptic.REJECT, Haptic.DONE, Haptic.WARNING, Haptic.READY)) assertFalse("$h", h.beats.light)
    }

    @Test
    fun `a bar that fills in leaps is felt at every step`() {
        val bar = ProgressSteps(10)
        assertEquals("only sets the start", null, bar.next(0f))
        assertTrue(bar.waiting)
        assertEquals((1..10).map { it / 10f }, generateSequence { bar.next(1f) }.toList())
        assertFalse(bar.waiting)
        assertEquals("starting over", null, bar.next(0f))
        assertEquals(0.1f, bar.next(0.15f)!!, 0.001f)
        assertEquals("the same step", null, bar.next(0.19f))
        assertEquals("half full when it appears", null, ProgressSteps(10).next(0.5f))
        val each = (0..20).mapNotNull { progressBeats(it / 20f).single().strength }
        assertEquals(each.sorted().distinct(), each)
    }

    @Test
    fun `good news rises and a set gets firmer towards its end`() {
        for (h in listOf(Haptic.CONFIRM, Haptic.DONE)) {
            val clicks = h.beats.filter { it.touch == Touch.CLICK }.map { it.strength }
            assertEquals(clicks.sorted(), clicks)
            assertTrue(clicks.first() < clicks.last())
        }
        val steps = (1..9).map { towardBeats(it, 9).single().strength }
        assertEquals(steps.sorted().distinct(), steps)
        assertEquals(1f, steps.last(), 0.001f)
    }

    @Test
    fun `quick ticks don't become a buzz or cut anything short`() {
        val gate = HapticGate()
        assertEquals("a tick every 10 ms for a second", 25, (0L until 1000L step 10).count { gate.lets(it, 12, often = true) })
        assertTrue(gate.lets(2000, 210, often = false))
        assertFalse("while it plays", gate.lets(2100, 12, often = true))
        assertTrue("something that matters always plays", gate.lets(2150, 20, often = false))
        assertTrue(gate.lets(2400, 12, often = true))
    }

    @Test
    fun `notches tick once each and knock at the ends`() {
        val felt = mutableListOf<Haptic>()
        val notches = HapticNotches(4) { felt += it }
        for (i in 50..100) notches.at(i / 100f)
        assertEquals(listOf(Haptic.STEP, Haptic.EDGE), felt)
        felt.clear()
        repeat(5) { notches.at(1.2f) }
        assertEquals("staying at the end", emptyList<Haptic>(), felt)
        notches.reset()
        notches.at(0.1f)
        assertEquals("a finger put down elsewhere", emptyList<Haptic>(), felt)
    }

    @Test
    fun `a dial turned past its start has no ends`() {
        val felt = mutableListOf<Haptic>()
        val dial = HapticNotches(4, round = true) { felt += it }
        for (degrees in listOf(270, 300, 340, 359, 0, 20, 90)) dial.at(degrees / 360f)
        assertEquals(listOf(Haptic.STEP, Haptic.STEP), felt)
    }
}

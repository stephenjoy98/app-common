package io.github.stephenjoy98.common.winter

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How snow piles up and slides off, and which way it falls. */
class SnowPileTest {
    private fun SnowPile.snowFor(seconds: Int) {
        val r = Random(1)
        repeat(seconds * 30) {
            if (it % 10 == 0) land(r.nextFloat() * width)
            step(1 / 30f)
        }
    }

    @Test
    fun `it grows slowly and never past its height`() {
        val pile = SnowPile(388f, 24f, seed = 5, level = 0f)
        assertEquals(0f, pile.shown.max(), 0.001f)
        pile.snowFor(15)
        val early = pile.shown.average()
        pile.snowFor(45)
        val later = pile.shown.average()
        pile.snowFor(600)
        assertTrue("some after 15 s: $early", early in 0.5..4.0)
        assertTrue("more after a minute: $later", later > early * 1.5)
        assertTrue("the highest is ${pile.shown.max()}", pile.shown.max() <= SnowPile.HIGHEST)
        assertTrue("grown: ${pile.shown.average()}", pile.shown.average() > 4.0)
    }

    @Test
    fun `the top has no jagged edges`() = repeat(40) { seed ->
        for (seconds in listOf(0, 10, 90)) {
            val pile = SnowPile(388f, 24f, seed, level = if (seconds == 0) 0.8f else 0f)
            pile.snowFor(seconds)
            for (i in 1 until pile.columns - 1) {
                val bend = abs(pile.shown[i - 1] + pile.shown[i + 1] - 2 * pile.shown[i])
                assertTrue("pile $seed bends $bend dp at column $i after $seconds s", bend < 0.4f)
            }
        }
    }

    /** Where the middle of the snow is on the card. */
    private fun SnowPile.middle() = (0 until columns).sumOf { (x(it) * shown[it]).toDouble() } / shown.sum()

    @Test
    fun `it slides along the card in one piece and drops off the low end`() {
        for (toRight in listOf(true, false)) for (width in listOf(388f, 72f)) {
            val pile = SnowPile(width, 24f, seed = 5, level = 1f)
            val high = pile.shown.max()
            val clumps = mutableListOf<Float>()
            pile.slideOff(toRight)
            while (pile.sliding && abs(pile.middle() - width / 2) < width / 8) {
                pile.step(1 / 60f) { x, _, _, speed -> clumps += x; assertEquals(toRight, speed > 0) }
            }
            assertEquals("towards the low end", toRight, pile.middle() > width / 2)
            assertTrue("still as high: ${pile.shown.max()} of $high", pile.shown.max() > high * 0.8f)
            var steps = 0
            while (pile.sliding) { pile.step(1 / 60f) { x, _, _, _ -> clumps += x }; assertTrue(steps++ < 150) }
            assertTrue("clumps: ${clumps.size}", clumps.size > width / 8)
            assertTrue("only from the low end", clumps.all { if (toRight) it > width - 24 else it < 24 })
            assertEquals("nothing left on the card", 0f, pile.shown.max(), 0f)
            assertNull("nothing left to draw, not even at the corners", pile.covered())
            pile.snowFor(30)
            assertTrue("and it builds up again", pile.shown.average() > 0.5)
        }
    }

    @Test
    fun `a dusting too thin to see isn't drawn`() {
        val pile = SnowPile(388f, 24f, seed = 5, level = 0.01f)
        assertNull(pile.covered())
        pile.snowFor(60)
        assertTrue(pile.covered()!!.count() > pile.columns / 2)
    }

    private fun Down.held(ax: Float, ay: Float, rotation: Int = 0): Down {
        sensed(ax, ay, rotation)
        repeat(90) { step(1 / 30f) }
        return this
    }

    @Test
    fun `down follows the phone`() {
        assertEquals(0f, Down().held(0f, 9.8f).tilt, 1f)
        // The left edge down: the accelerometer's x is positive, and snow falls to the left.
        assertEquals(-30f, Down().held(4.9f, 8.49f).tilt, 1f)
        assertEquals(30f, Down().held(-4.9f, 8.49f).tilt, 1f)
        // Lying flat, whatever little the sensor says.
        assertEquals(0f, Down().held(0.6f, -0.4f).tilt, 1f)
        // Turned to landscape with the screen: upright again.
        assertEquals(0f, Down().held(9.8f, 0f, rotation = 1).tilt, 1f)
        assertEquals(0f, Down().held(0f, -9.8f, rotation = 2).tilt, 1f)
        assertEquals(0f, Down().held(-9.8f, 0f, rotation = 3).tilt, 1f)
        assertEquals(180f, abs(Down().held(0f, -9.8f).tilt), 1f)
    }

    @Test
    fun `snow stays until 60 degrees to either side`() {
        fun at(degrees: Double, from: Down = Down()) =
            from.held((-9.8 * Math.sin(Math.toRadians(degrees))).toFloat(), (9.8 * Math.cos(Math.toRadians(degrees))).toFloat())
        assertFalse(at(55.0).tipped)
        assertFalse(at(-55.0).tipped)
        assertTrue(at(65.0).tipped)
        assertTrue(at(-65.0).tipped)
        // Back at 55° it's still too steep, at 45° snow stays again.
        assertTrue(at(55.0, at(65.0)).tipped)
        assertFalse(at(45.0, at(65.0)).tipped)
        assertFalse("flat on a table", Down().held(1.4f, 0f).tipped)
    }
}

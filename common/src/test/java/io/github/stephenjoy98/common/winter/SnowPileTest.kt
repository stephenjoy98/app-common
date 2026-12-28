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

    private class Bit(val x: Float, val vx: Float, val vy: Float, val area: Double)

    /** Tilts [this] with [pull] for [seconds] and gives back what came off. */
    private fun SnowPile.tilted(pull: Float, seconds: Float, steep: Boolean = true): List<Bit> = buildList {
        repeat((seconds * 60).toInt()) { step(1 / 60f, pull, steep) { x, _, vx, vy, r -> add(Bit(x, vx, vy, Math.PI * r * r)) } }
    }

    private fun SnowPile.much() = shown.sum() * width / (columns - 1)

    @Test
    fun `some of it slides off the low end and some falls on the way`() {
        for (pull in listOf(0.95f, -0.95f)) for (width in listOf(388f, 72f)) {
            val pile = SnowPile(width, 24f, seed = 5, level = 1f)
            val much = pile.much()
            pile.letGo()
            val bits = pile.tilted(pull, if (width > 100) 1.1f else 0.6f)
            assertTrue("it moves towards the low end", if (pull > 0) pile.middle() > width / 2 else pile.middle() < width / 2)
            val all = bits + pile.tilted(pull, 4f)
            assertFalse("done", pile.sliding)
            val (ends, middle) = all.partition { if (pull > 0) it.x > width - 13 else it.x < 13 }
            fun share(l: List<Bit>) = l.sumOf { it.area } / much
            assertTrue("over the end: ${share(ends)}", share(ends) > 0.25)
            if (width > 100) assertTrue("on the way: ${share(middle)}", share(middle) in 0.25..0.75)
            assertEquals("no snow gets lost or made", 1.0, share(all), 0.15)
            assertTrue("all of it starts to fall", all.all { it.vy > 0 })
            assertEquals("nothing left on the card", 0f, pile.shown.max(), 0f)
            assertNull("nothing left to draw, not even at the corners", pile.covered())
            pile.snowFor(30)
            assertTrue("and it builds up again", pile.shown.average() > 0.5)
        }
    }

    @Test
    fun `it turns round when the phone does`() {
        val pile = SnowPile(388f, 24f, seed = 5, level = 1f)
        pile.letGo()
        pile.tilted(0.95f, 1.1f)
        assertTrue(pile.middle() > 200)
        val bits = pile.tilted(-0.95f, 5f)
        assertTrue("off the other end", bits.takeLast(10).all { it.x < 194 })
        assertTrue("moving that way", bits.takeLast(10).sumOf { it.vx.toDouble() } < 0)
        assertFalse(pile.sliding)
    }

    @Test
    fun `held upright again, what's left stays on the card`() {
        val pile = SnowPile(388f, 24f, seed = 5, level = 1f)
        val much = pile.much()
        pile.letGo()
        pile.tilted(0.95f, 0.6f)
        pile.tilted(0f, 1f, steep = false)
        assertFalse(pile.sliding)
        assertTrue("some is left: ${pile.much()} of $much", pile.much() in much * 0.2f..much * 0.95f)
    }

    @Test
    fun `falling snow turns with the phone`() {
        val bit = Clump(0f, 0f, 0f, 60f, 2f)
        repeat(60) { bit.step(1 / 60f, 0.9f, 0.44f) }
        assertTrue(bit.vx > 100 && bit.vy > 50)
        var frames = 0
        while (bit.vx > 0) { bit.step(1 / 60f, -0.9f, 0.44f); frames++ }
        assertTrue("turned within $frames frames, not at once", frames in 5..40)
        assertTrue("and still falls", bit.vy > 50)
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

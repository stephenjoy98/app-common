package io.github.stephenjoy98.common.sharing

import org.junit.Assert.assertEquals
import org.junit.Test

class ChoicesTest {
    private val old = Choice("a", 100)
    private val new = Choice("b", 200)

    @Test fun `the newest wins, whoever has it`() {
        assertEquals(new, Choices.newest(old, listOf(new)))
        assertEquals(new, Choices.newest(new, listOf(old)))
        assertEquals(Choice("c", 300), Choices.newest(old, listOf(new, Choice("c", 300))))
    }

    @Test fun `an app where nothing was chosen takes, and never overwrites`() {
        assertEquals(old, Choices.newest(null, listOf(old)))
        assertEquals(old, Choices.newest(old, emptyList()))
        assertEquals(null, Choices.newest(null, emptyList()))
    }

    @Test fun `two at the same moment end up the same in both apps`() {
        val x = Choice("x", 100)
        assertEquals(Choices.newest(old, listOf(x)), Choices.newest(x, listOf(old)))
    }

    @Test fun `sharing again takes what the others have, also when it is older`() {
        assertEquals(old, Choices.joining(new, listOf(old)))
        assertEquals(new, Choices.joining(new, emptyList()))
    }

    @Test fun `values it doesn't know and times that can't be are left out`() {
        val now = 1_000_000L
        val ok = Choice("a", now)
        assertEquals(listOf(ok), Choices.usable(listOf(ok, Choice("rubbish", now), Choice("a", 0), Choice("a", -5), Choice("a", Long.MAX_VALUE)), now) { it == "a" })
    }

    @Test fun `a new choice counts after the one it replaces, also with a clock that was put back`() {
        assertEquals(500, Choices.timeFor(500, old))
        assertEquals(101, Choices.timeFor(50, old))
        assertEquals(50, Choices.timeFor(50, null))
    }

    @Test fun `who it shares with`() {
        fun say(on: Boolean, vararg names: String) = SharedSettings.summary("MedicRx", on, names.map { Neighbour(it.trim('-'), !it.startsWith("-"), emptyMap()) })
        assertEquals("With Pulse", say(true, "Pulse"))
        assertEquals("With Pulse and Toolkit", say(true, "Pulse", "-Mycopi", "Toolkit"))
        assertEquals("With Mycopi, Pulse and Toolkit", say(true, "Mycopi", "Pulse", "Toolkit"))
        assertEquals("With Mycopi, Pulse and 2 more", say(true, "Mycopi", "Pulse", "Toolkit", "Waypoint"))
        assertEquals("Switched off in the others", say(true, "-Pulse"))
        assertEquals("No other app here shares yet", say(true))
        assertEquals("Only in MedicRx", say(false, "Pulse"))
    }
}

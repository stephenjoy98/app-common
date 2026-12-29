package io.github.stephenjoy98.common.names

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UsernamesTest {
    /** The same names as in server/test: both sides check. */
    @Test fun names() {
        for (n in listOf("maplefox", "Maple_Fox9", "abc", "a".repeat(20))) assertNull(n, Usernames.localProblem(n))
        for (n in listOf("ab", "a".repeat(21), "maple fox", "maple-fox", "m\u0430plefox", "<b>", "", "12345", "___", "maplefox\n")) assertNotNull(n, Usernames.localProblem(n))
    }

    @Test fun amongThem() {
        assertEquals(".", Usernames.among(Credited(), 4))
        assertEquals(", @maplefox among them.", Usernames.among(Credited(listOf("maplefox"), 1), 4))
        assertEquals(", @maplefox.", Usernames.among(Credited(listOf("maplefox"), 1), 1))
        assertEquals(", @a_1, @b_2 and @c_3 among them.", Usernames.among(Credited(listOf("a_1", "b_2", "c_3"), 5), 9))
    }
}

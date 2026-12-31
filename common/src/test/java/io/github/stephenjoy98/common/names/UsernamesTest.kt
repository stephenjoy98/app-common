package io.github.stephenjoy98.common.names

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UsernamesTest {
    /** The same names as in server/test: both sides check. */
    @Test fun names() {
        for (n in listOf("maplefox", "Maple_Fox9", "abc", "a".repeat(20))) assertNull(n, Usernames.localProblem(n))
        for (n in listOf("ab", "a".repeat(21), "maple fox", "maple-fox", "m\u0430plefox", "<b>", "", "12345", "___", "maplefox\n")) assertNotNull(n, Usernames.localProblem(n))
    }
}

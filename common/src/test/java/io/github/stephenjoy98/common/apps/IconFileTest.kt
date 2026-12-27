package io.github.stephenjoy98.common.apps

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** [IconFile] against a small web server that answers like GitHub: 304 when the ETag it's sent is still right. */
class IconFileTest {
    @get:Rule val folder = TemporaryFolder()

    @Volatile private var picture = "old"
    @Volatile private var broken = false
    private val answers = mutableListOf<Int>()
    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    private val url = "http://127.0.0.1:${server.localPort}/icon.png"

    init {
        thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use {
                    val asked = it.getInputStream().bufferedReader().lineSequence().takeWhile(String::isNotEmpty).toList()
                    val sent = asked.firstOrNull { l -> l.startsWith("If-None-Match:", true) }?.substringAfter(':')?.trim()
                    val tag = "\"$picture\""
                    val code = if (broken) 500 else if (sent == tag) 304 else 200
                    synchronized(answers) { answers += code }
                    val body = if (code == 200) picture else ""
                    it.getOutputStream().write(
                        "HTTP/1.1 $code X\r\nETag: $tag\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray(),
                    )
                }
            }
        }
    }

    @After fun stop() = server.close()

    private fun file() = File(folder.root, "app.png")

    @Test fun `a changed icon replaces the saved one, an unchanged one isn't downloaded again`() {
        val icon = IconFile(file())
        assertTrue(icon.update(url))
        assertFalse(icon.update(url))
        picture = "new"
        assertTrue(icon.update(url))
        assertEquals("new", file().readText())
        assertEquals(listOf(200, 304, 200), answers)
    }

    @Test fun `an icon saved by an older version is fetched again`() {
        file().writeText("from last week")
        assertTrue(IconFile(file()).update(url))
        assertEquals("old", file().readText())
    }

    @Test fun `the saved icon stays when the server fails`() {
        val icon = IconFile(file())
        icon.update(url)
        broken = true
        assertThrows(IOException::class.java) { icon.update(url) }
        assertEquals("old", file().readText())
    }

    @Test fun `a deleted icon is fetched again`() {
        val icon = IconFile(file())
        icon.update(url)
        icon.delete()
        assertTrue(icon.update(url))
        assertEquals("old", file().readText())
    }
}

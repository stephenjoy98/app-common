package io.github.stephenjoy98.common.apps

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * A picture kept in a file and replaced as soon as the one on the server changes.
 *
 * The server's ETag (its fingerprint of the picture) is kept beside it in `<file>.etag` and sent along when asking
 * again: while the picture is the same, the answer is an empty "304 Not Modified", so asking every time costs next
 * to nothing. Plain Java on purpose, so it can be unit tested without a phone.
 */
internal class IconFile(private val file: File) {
    private val etag = File(file.path + ".etag")

    /**
     * Asks [url] whether the picture changed and saves the new one if so. True if [file] was replaced. A picture
     * without an ETag file (saved by an app from before 2026-12-27) is always fetched again.
     */
    @Throws(IOException::class)
    fun update(url: String): Boolean {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        try {
            if (file.exists() && etag.exists()) c.setRequestProperty("If-None-Match", etag.readText())
            when (val code = c.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> return false
                HttpURLConnection.HTTP_OK -> Unit
                else -> throw IOException("HTTP $code")
            }
            val part = File(file.path + ".part")
            c.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
            // Forget the old fingerprint first: stopped halfway, the next check then fetches the picture again.
            etag.delete()
            if (!part.renameTo(file)) throw IOException("Couldn't save ${file.name}")
            c.getHeaderField("ETag")?.let(etag::writeText)
            return true
        } finally {
            c.disconnect()
        }
    }

    /** Drops the picture, e.g. when it can't be read, so the next [update] fetches it again. */
    fun delete() {
        etag.delete()
        file.delete()
    }
}

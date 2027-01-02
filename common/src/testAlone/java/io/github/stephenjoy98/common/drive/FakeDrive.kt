package io.github.stephenjoy98.common.drive

import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import kotlin.concurrent.thread

/** As much of Google Drive's hidden folder as [DriveFolder] uses, on this computer. */
class FakeDrive : AutoCloseable {
    class Held(val name: String, val bytes: ByteArray, val properties: JSONObject)

    val files = linkedMapOf<String, Held>()
    val asked = mutableListOf<String>()
    var goodToken = "good"
    var allowed = true
    var limit: Long? = 1_000
    var others = 500L
    /** Answers to give before any real one: a code and Google's word for the reason. */
    val trouble = ArrayDeque<Pair<Int, String>>()
    var spoil = false
    var onePerPage = false
    private var next = 1

    /** One request. Android's tests can't see Java's own little web server. */
    private class Asked(private val socket: Socket) {
        private val input = DataInputStream(socket.getInputStream().buffered())
        private val first = line().split(" ")
        val method = first[0]
        val uri: URI = URI.create(first[1])
        val headers = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(": ").lowercase() to it.substringAfter(": ") }
        val body = ByteArray(headers["content-length"]?.toInt() ?: 0).also { input.readFully(it) }

        private fun line() = buildString { while (true) { val c = input.readByte().toInt().toChar(); if (c == '\n') break; if (c != '\r') append(c) } }

        fun answer(code: Int, bytes: ByteArray) = socket.use {
            val length = if (code == 204) "" else "Content-Length: ${bytes.size}\r\n"
            it.getOutputStream().apply { write("HTTP/1.1 $code x\r\n${length}Connection: close\r\n\r\n".toByteArray() + bytes); flush() }
        }
    }

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                synchronized(this) { runCatching { answer(Asked(socket)) }.onFailure { it.printStackTrace(); socket.close() } }
            }
        }
    }

    var token = "good"
    val folder = DriveFolder { refused ->
        if (!allowed) throw DriveNotAllowed()
        if (refused != null) token = goodToken
        token
    }.apply { address = "http://127.0.0.1:${server.localPort}"; pause = 1 }

    override fun close() = server.close()

    fun put(name: String, text: String) { files["f${next++}"] = Held(name, text.toByteArray(), JSONObject()) }
    fun names() = files.values.map { it.name }

    private fun answer(x: Asked) {
        val method = x.headers["x-http-method-override"] ?: x.method
        val path = x.uri.path
        asked += "$method $path"
        val body = x.body
        val id = path.substringAfterLast('/')
        when {
            x.headers["authorization"] != "Bearer $goodToken" -> no(x, 401, "authError")
            trouble.isNotEmpty() -> trouble.removeFirst().let { no(x, it.first, it.second) }
            path.endsWith("/about") -> yes(x, JSONObject().put("storageQuota", JSONObject().put("usage", "${used()}").apply { limit?.let { put("limit", "$it") } }))
            method == "GET" && path.endsWith("/files") -> {
                check("spaces=appDataFolder" in x.uri.query) { "asked for more than the app's folder" }
                val from = Regex("pageToken=(\\d+)").find(x.uri.query)?.groupValues?.get(1)?.toInt() ?: 0
                val all = files.entries.reversed()
                val shown = if (onePerPage) all.drop(from).take(1) else all
                yes(x, JSONObject().put("files", JSONArray(shown.map { about(it.key) })).apply { if (onePerPage && from + 1 < all.size) put("nextPageToken", "${from + 1}") })
            }
            method == "POST" || method == "PATCH" -> {
                val (about, bytes) = parts(x.headers.getValue("content-type"), body)
                if (limit != null && used() + bytes.size > limit!!) return no(x, 403, "storageQuotaExceeded")
                val at = if (method == "PATCH") id else "f${next++}"
                check(method == "PATCH" || about.getJSONArray("parents").getString(0) == "appDataFolder")
                files[at] = Held(about.getString("name"), if (spoil) bytes.dropLast(1).toByteArray() else bytes, about.getJSONObject("appProperties"))
                yes(x, about(at))
            }
            id !in files -> no(x, 404, "notFound")
            method == "DELETE" -> { files.remove(id); send(x, 204, ByteArray(0)) }
            else -> send(x, 200, files.getValue(id).bytes)
        }
    }

    private fun used() = others + files.values.sumOf { it.bytes.size }

    private fun about(id: String) = files.getValue(id).let { f ->
        JSONObject().put("id", id).put("name", f.name).put("size", "${f.bytes.size}").put("appProperties", f.properties)
            .put("md5Checksum", MessageDigest.getInstance("MD5").digest(f.bytes).joinToString("") { "%02x".format(it) })
    }

    /** The two parts of an upload, as RFC 2387 has them. */
    private fun parts(type: String, body: ByteArray): Pair<JSONObject, ByteArray> {
        val text = String(body, Charsets.ISO_8859_1)
        val parts = text.split("--" + type.substringAfter("boundary="))
        check(parts.size == 4 && parts[3].startsWith("--"))
        fun content(i: Int) = parts[i].substringAfter("\r\n\r\n").removeSuffix("\r\n").toByteArray(Charsets.ISO_8859_1)
        return JSONObject(content(1).decodeToString()) to content(2)
    }

    private fun yes(x: Asked, o: JSONObject) = send(x, 200, o.toString().toByteArray())
    private fun no(x: Asked, code: Int, why: String) =
        send(x, code, JSONObject().put("error", JSONObject().put("code", code).put("message", "$why in project 12345").put("errors", JSONArray().put(JSONObject().put("reason", why)))).toString().toByteArray())

    private fun send(x: Asked, code: Int, bytes: ByteArray) {
        x.answer(code, bytes)
    }
}

package io.github.stephenjoy98.common.drive

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** Google Drive said no for a reason that trying again doesn't mend. The message can be shown as it is. */
sealed class DriveProblem(message: String) : Exception(message)

/** There is no room left in the person's Google storage. */
class DriveFull : DriveProblem("Your Google storage is full")

/** The person hasn't allowed the app its folder, or has taken that back in their Google account. */
class DriveNotAllowed : DriveProblem("Google Drive isn't allowed")

/**
 * The app's own Google project doesn't have the Drive API switched on: for the developer to mend, not the person. Google needs a few
 * minutes after that. [said] is Google's own message, which names the project it looked at; it's in the log too (DriveFolder).
 */
class DriveNotSetUp(val said: String = "") : DriveProblem("Google Drive isn't set up for this app yet")

/** A file in the app's folder. Drive allows two with the same [name]; [properties] are the app's own, small ones. */
class DriveFile(val id: String, val name: String, val bytes: Long, val md5: String?, val modified: String, val properties: Map<String, String>)

/** The person's Google storage, for everything they keep at Google: [limit] is null if it has none. */
class DriveSpace(val used: Long, val limit: Long?) {
    val free: Long? get() = limit?.let { (it - used).coerceAtLeast(0) }
}

/** What a backup needs of [DriveFolder], so that an app's own tests can put a few files in memory in its place. */
interface DriveFiles {
    suspend fun files(): List<DriveFile>
    suspend fun read(file: DriveFile): ByteArray
    suspend fun write(name: String, bytes: ByteArray, replaces: DriveFile? = null, properties: Map<String, String> = emptyMap()): DriveFile
    suspend fun delete(file: DriveFile)
}

/**
 * The app's hidden folder in the person's own Google Drive (`appDataFolder`), for backups. Only this app can open it, and with the
 * [SCOPE] it asks for it can't see anything else in their Drive. What's in it counts towards the person's own Google storage.
 * Nothing in it can be shared with other people.
 *
 * It talks to Drive itself, so app-common needs none of Google's libraries: [token] gives an access token for [SCOPE], which an app
 * gets from Google Play services. It's called with the token that was just refused, or null, and throws [DriveNotAllowed] if the
 * person has to be asked first.
 *
 * Two phones writing the same file at once: the last one wins, as Drive can't be asked to write only if nothing changed. Keep a file
 * per device, or merge what's there before writing (as Waypoint does), so that the next backup puts it right.
 */
class DriveFolder(private val token: suspend (refused: String?) -> String) : DriveFiles {
    /** Only a test asks elsewhere. */
    @Volatile var address = "https://www.googleapis.com"

    /** Only a test waits less between two tries. */
    @Volatile internal var pause = 1_000L

    /** Everything in the folder, newest first. */
    override suspend fun files(): List<DriveFile> {
        val all = mutableListOf<DriveFile>()
        var page: String? = null
        do {
            val r = json(
                "GET", "/drive/v3/files?spaces=appDataFolder&pageSize=1000&orderBy=modifiedTime%20desc" +
                    "&fields=nextPageToken,files($FIELDS)" + (page?.let { "&pageToken=" + URLEncoder.encode(it, "UTF-8") } ?: ""),
            )
            val files = r.optJSONArray("files") ?: JSONArray()
            repeat(files.length()) { all += file(files.getJSONObject(it)) }
            page = r.optString("nextPageToken").ifEmpty { null }
        } while (page != null)
        return all
    }

    override suspend fun read(file: DriveFile): ByteArray = ask("GET", "/drive/v3/files/${file.id}?alt=media")

    /**
     * Writes [bytes] as [name], over [replaces] if there is one, and checks that Drive got them as they are. At most [MAX_BYTES]: cut
     * bigger things up.
     */
    override suspend fun write(name: String, bytes: ByteArray, replaces: DriveFile?, properties: Map<String, String>): DriveFile {
        require(bytes.size <= MAX_BYTES) { "$name is too big for one file" }
        val about = JSONObject().put("name", name).put("appProperties", JSONObject(properties))
        if (replaces == null) about.put("parents", JSONArray().put("appDataFolder"))
        val mark = "app-common-" + bytes.md5()
        val body = "--$mark\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$about\r\n--$mark\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray() +
            bytes + "\r\n--$mark--\r\n".toByteArray()
        val path = "/upload/drive/v3/files${replaces?.let { "/" + it.id }.orEmpty()}?uploadType=multipart&fields=$FIELDS"
        val written = file(json(if (replaces == null) "POST" else "PATCH", path, body, "multipart/related; boundary=$mark"))
        if (written.md5 != bytes.md5()) throw IOException("Google Drive didn't get all of it")
        return written
    }

    /** Deletes it for good: this folder has no bin. One that's gone already is fine. */
    override suspend fun delete(file: DriveFile) {
        ask("DELETE", "/drive/v3/files/${file.id}", goneIsFine = true)
    }

    /** How full the person's Google storage is. */
    suspend fun space(): DriveSpace {
        val q = json("GET", "/drive/v3/about?fields=storageQuota").getJSONObject("storageQuota")
        return DriveSpace(q.optString("usage").toLongOrNull() ?: 0L, q.optString("limit").toLongOrNull())
    }

    private fun file(o: JSONObject): DriveFile {
        val p = o.optJSONObject("appProperties")
        return DriveFile(
            o.getString("id"), o.getString("name"), o.optString("size").toLongOrNull() ?: 0L, o.optString("md5Checksum").ifEmpty { null }, o.optString("modifiedTime"),
            p?.keys()?.asSequence()?.associateWith { p.getString(it) }.orEmpty(),
        )
    }

    private suspend fun json(method: String, path: String, body: ByteArray? = null, type: String? = null): JSONObject {
        val text = ask(method, path, body, type).decodeToString()
        // A sign-in page of a hotel's Wi-Fi is as good as no answer.
        return runCatching { JSONObject(text) }.getOrNull() ?: throw IOException("No answer from Google Drive")
    }

    /** One request: again with a new token if this one was refused, and a few times if Drive is busy. */
    private suspend fun ask(method: String, path: String, body: ByteArray? = null, type: String? = null, goneIsFine: Boolean = false): ByteArray {
        var token = token(null)
        var renewed = false
        var tries = 0
        while (true) {
            val (code, answer) = withContext(Dispatchers.IO) { once(method, path, token, body, type) }
            if (code in 200..299 || (code == 404 && goneIsFine)) return answer
            val error = runCatching { JSONObject(answer.decodeToString()).getJSONObject("error") }.getOrNull()
            val why = error?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
            when {
                code == 401 && !renewed -> { renewed = true; token = token(token) }
                code == 401 || why == "insufficientPermissions" || why == "insufficientScopes" -> throw DriveNotAllowed()
                why == "storageQuotaExceeded" -> throw DriveFull()
                why == "accessNotConfigured" -> {
                    val said = error?.optString("message").orEmpty()
                    Log.w("DriveFolder", "The Drive API is off: $said")
                    throw DriveNotSetUp(said)
                }
                (code == 429 || code >= 500 || why == "rateLimitExceeded" || why == "userRateLimitExceeded") && tries < 3 -> delay(pause shl tries++)
                else -> throw IOException("No answer from Google Drive ($code)")
            }
        }
    }

    private fun once(method: String, path: String, token: String, body: ByteArray?, type: String?): Pair<Int, ByteArray> {
        val c = URL(address + path).openConnection() as HttpURLConnection
        try {
            // Not every HttpURLConnection knows PATCH, so it goes the way Google's own library sends it.
            c.requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            return code to ((if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0))
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** All an app has to ask for. Google counts it as not sensitive, so the app needs no review. */
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"

        /** The most Drive takes in one request with its name. */
        const val MAX_BYTES = 5_000_000

        private const val FIELDS = "id,name,size,md5Checksum,modifiedTime,appProperties"
        private fun ByteArray.md5() = MessageDigest.getInstance("MD5").digest(this).joinToString("") { "%02x".format(it) }
    }
}

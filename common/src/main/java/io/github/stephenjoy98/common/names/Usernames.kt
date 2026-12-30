package io.github.stephenjoy98.common.names

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Whose names are on something: up to three, the first to share it first, and [many] in all. */
data class Credited(val names: List<String> = emptyList(), val many: Int = 0)

/** The service said no; [why] is its word for it ("taken", "changes", "no name"…, see server/README.md). */
class NameRefused(val why: String) : Exception(
    when (why) {
        "taken" -> "Somebody has this one"
        "changes" -> "You've changed it a lot lately. Try again in a few weeks."
        "sign in" -> "Sign in again first"
        "too many" -> "Too fast. Try again in a minute."
        "today" -> "That's a lot for one day. Try again tomorrow."
        "no name" -> "You don't have a username"
        else -> nameProblem(why)
    },
)

private fun nameProblem(why: String) = when (why) {
    "form" -> "3 to 20 letters, digits or _"
    "letters" -> "It needs a letter"
    "reserved" -> "This one can't be used"
    else -> "That didn't work"
}

/**
 * One username for every app by @stephenjoy98, by the service in this repo's `server/`. A person is known there by their Google
 * account, so somebody who made a name in one app has it in the others once they sign in.
 *
 * An app makes one of these, named [app] as in the service's list, with [token] giving a Firebase ID token, or null when nobody's signed
 * in. app-common knows nothing of Firebase.
 */
class Usernames(context: Context, private val app: String, private val token: suspend () -> String?) {
    private val prefs = context.applicationContext.getSharedPreferences("app_common_username", Context.MODE_PRIVATE)

    /** Only a test asks elsewhere. */
    @Volatile var address = "https://app-usernames.stephenjoy98.workers.dev"

    private val _name = MutableStateFlow(prefs.getString("name", null))

    /** The username as last known on this phone, null without one. */
    val name: StateFlow<String?> = _name

    private fun keep(name: String?) {
        _name.value = name
        prefs.edit().putString("name", name).apply()
    }

    /** Asks for the name again, as it may have been made or changed in another app. Says whether there was an answer. */
    suspend fun refresh(): Boolean = try {
        keep(ask("GET", "me").text("name"))
        true
    } catch (e: IOException) {
        false
    } catch (e: NameRefused) {
        false
    }

    /** Forgets it on this phone only, for signing out. */
    fun forget() = keep(null)

    /** Null when [name] can be had, else why not in words. */
    suspend fun problem(name: String): String? {
        localProblem(name)?.let { return it }
        val r = ask("GET", "names/" + name.inUrl())
        return if (r.optBoolean("free")) null else if (r.optString("why") == "taken") "Somebody has this one" else nameProblem(r.optString("why"))
    }

    /** Makes [name] this person's, instead of the one they have. */
    suspend fun take(name: String) = keep(ask("PUT", "me", JSONObject().put("name", name)).text("name"))

    /** Gives it up, and takes it off everything it's on, in every app. */
    suspend fun delete() {
        ask("DELETE", "me")
        keep(null)
    }

    /** What it's on in this app, newest first. */
    suspend fun mine(): List<String> = ask("GET", "mine").optJSONArray("items").strings()

    /** Puts it on [item], or takes it off. Again changes nothing. */
    suspend fun put(item: String, on: Boolean) {
        ask(if (on) "PUT" else "DELETE", "mine/" + item.inUrl())
    }

    /**
     * Whose names are on [item]; nobody's when there's no answer, when nobody's signed in, or after 300 items in a day. The service counts
     * how many were asked about, not which. Ask when somebody opens an item, never for a whole list.
     */
    suspend fun on(item: String): Credited = try {
        val r = ask("GET", "credits/$app/" + item.inUrl())
        // Shown to others, so only what a name can look like.
        val names = r.optJSONArray("names").strings().filter { localProblem(it) == null }
        Credited(names, maxOf(r.optInt("many"), names.size))
    } catch (e: IOException) {
        Credited()
    } catch (e: NameRefused) {
        Credited()
    }

    private suspend fun ask(method: String, path: String, body: JSONObject? = null): JSONObject {
        val token = token() ?: throw NameRefused("sign in")
        return withContext(Dispatchers.IO) {
            val c = URL("$address/v1/$path").openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 8_000
                c.readTimeout = 8_000
                c.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val code = c.responseCode
                val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                when {
                    code < 300 && json != null -> json
                    // An answer of the service's own; anything else (a sign-in page of a hotel's Wi-Fi) is as good as none.
                    code in 400..499 && json?.has("error") == true -> throw NameRefused(json.getString("error"))
                    else -> throw IOException("No answer ($code)")
                }
            } finally {
                c.disconnect()
            }
        }
    }

    companion object {
        /** The most letters a name has. */
        const val MAX = 20

        /** What's wrong with [name] that can be told without asking, or null. The service checks the same (server/src/names.ts). */
        fun localProblem(name: String): String? = when {
            name.length !in 3..MAX || !name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' } -> nameProblem("form")
            name.none { it in 'a'..'z' || it in 'A'..'Z' } -> nameProblem("letters")
            else -> null
        }

        /**
         * Adds whose names are on something to a line like "4 people checked it against their box": ", @maplefox among them." With
         * [people] no more than the names, they're all of them: ", @maplefox."
         */
        fun among(credited: Credited, people: Int): String {
            val at = credited.names.map { "@$it" }
            if (at.isEmpty()) return "."
            val list = if (at.size == 1) at[0] else at.dropLast(1).joinToString(", ") + " and " + at.last()
            return if (people <= at.size) ", $list." else ", $list among them."
        }

        private fun String.inUrl() = URLEncoder.encode(this, "UTF-8")
        private fun JSONObject.text(key: String) = if (isNull(key)) null else getString(key)
        private fun JSONArray?.strings() = if (this == null) emptyList() else List(length()) { getString(it) }
    }
}

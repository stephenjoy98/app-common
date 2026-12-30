package io.github.stephenjoy98.common.sharing

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/*
 * Settings that are the same in all of the owner's apps on one phone (user, 2026-12-29; mockup in MedicRx, docs/design/shared-settings-mockup.png). No account and no
 * service: each app keeps its own copy of every choice with when it was made, and lets the others read it (SharedSettingsProvider).
 * An app only ever writes its own copy, so uninstalling one loses nothing.
 *
 * Built in MedicRx, whose smoke test has a second app to share with (its tools/twin).
 */

/**
 * A setting that's shared under [key]; [key] and its values must mean the same in every app. [knows] says whether this app can use a value:
 * another app may have a newer list of choices, or be somebody else's. [onChange] gets the value when another app's is taken over, on
 * any thread.
 */
class SharedSetting(val key: String, val knows: (String) -> Boolean, val onChange: (String) -> Unit)

/** Another of the owner's apps on this phone that can share, and whether its switch is on. */
data class Neighbour(val name: String, val on: Boolean, internal val choices: Map<String, Choice>)

object SharedSettings {
    private const val SWITCH = "same_in_all_apps"
    /** All of the owner's apps start with this. Anyone could use it, so it keeps out accidents, not ill will: what's read is checked. */
    private const val OWNER = "io.github.stephenjoy98."

    private lateinit var prefs: SharedPreferences
    private var settings = emptyList<SharedSetting>()
    private val ready = CountDownLatch(1)

    private val _on = MutableStateFlow(true)
    /** The one switch, "Same in all my apps". Off: this app gives nothing and takes nothing. */
    val on: StateFlow<Boolean> = _on
    private val _neighbours = MutableStateFlow<List<Neighbour>?>(null)
    /** The other apps as they were at the last [pull], or null before the first. */
    val neighbours: StateFlow<List<Neighbour>?> = _neighbours

    /** Call once from the Application; `Localization.init` does it. The choices are kept in the app's own [store], as `key` and `key_at`. */
    fun init(store: SharedPreferences, vararg shared: SharedSetting) {
        prefs = store
        settings = shared.toList()
        _on.value = prefs.getBoolean(SWITCH, true)
        ready.countDown()
    }

    /** What's chosen here for [key], or null if nobody ever has. */
    fun choice(key: String): Choice? = prefs.getString(key, null)?.let { v -> prefs.getLong(key + "_at", 0).takeIf { it > 0 }?.let { Choice(v, it) } }

    /** The person chose [value] in this app. */
    @Synchronized
    fun choose(key: String, value: String) = keep(key, Choice(value, Choices.timeFor(System.currentTimeMillis(), choice(key))))

    /** Turns sharing on or off. Turned on, this app takes over what the others have. */
    suspend fun setOn(context: Context, v: Boolean) {
        prefs.edit().putBoolean(SWITCH, v).apply()
        _on.value = v
        if (v) pull(context, joining = true)
    }

    /**
     * Reads the other apps and takes over what's newer. Call it when the app comes to the front: a message to the others when something
     * changes wouldn't reach those that aren't running. Reading starts an app that isn't, so don't call it from the Application, or
     * each app would start all the others in turn.
     */
    suspend fun pull(context: Context, joining: Boolean = false) = withContext(Dispatchers.IO) {
        val found = read(context.applicationContext)
        synchronized(this@SharedSettings) {
            _neighbours.value = found
            if (_on.value) for (s in settings) {
                val mine = choice(s.key)
                val others = Choices.usable(found.filter { it.on }.mapNotNull { it.choices[s.key] }, System.currentTimeMillis(), s.knows)
                val wins = if (joining) Choices.joining(mine, others) else Choices.newest(mine, others)
                if (wins != null && wins != mine) { keep(s.key, wins); s.onChange(wins.value) }
            }
        }
    }

    private fun keep(key: String, c: Choice) = prefs.edit().putString(key, c.value).putLong(key + "_at", c.at).apply()

    /**
     * The apps are found by what they offer, so there's no list of them to keep. Android 11 and later only shows the ones this app may see:
     * this library's manifest asks for every app with an icon in the launcher.
     */
    private fun read(context: Context): List<Neighbour> =
        context.packageManager.queryIntentContentProviders(Intent(SharedSettingsProvider.ACTION), 0).map { it.providerInfo }
            .filter { it.packageName != context.packageName && it.packageName.startsWith(OWNER) && it.exported }
            // One that crashes or was just uninstalled mustn't stop the others.
            .mapNotNull { info -> runCatching { ask(context, info.authority.substringBefore(';'), info.applicationInfo.loadLabel(context.packageManager).toString()) }.getOrNull() }
            .sortedBy { it.name.lowercase() }

    private fun ask(context: Context, authority: String, name: String): Neighbour? =
        context.contentResolver.query(Uri.parse("content://$authority"), null, null, null, null)?.use { c ->
            val (key, value, at) = SharedSettingsProvider.COLUMNS.map(c::getColumnIndexOrThrow)
            val choices = buildMap { while (c.moveToNext()) put(c.getString(key), Choice(c.getString(value), c.getLong(at))) }
            Neighbour(name, c.extras.getBoolean(SharedSettingsProvider.ON), choices)
        }

    /** What the others get to see. The provider can be asked before the Application is done starting, so this waits for it. */
    internal fun offered(): Pair<Boolean, List<Pair<String, Choice>>> {
        if (!ready.await(5, TimeUnit.SECONDS) || !_on.value) return false to emptyList()
        return true to settings.mapNotNull { s -> choice(s.key)?.let { s.key to it } }
    }

    /** The line under the switch: who shares with [app] now. */
    fun summary(app: String, on: Boolean, neighbours: List<Neighbour>?): String {
        val names = neighbours.orEmpty().filter { it.on }.map { it.name }
        return when {
            !on -> "Only in $app"
            neighbours.isNullOrEmpty() -> "No other app here shares yet"
            names.isEmpty() -> "Switched off in the others"
            names.size <= 3 -> "With " + if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + " and " + names.last()
            else -> "With ${names[0]}, ${names[1]} and ${names.size - 2} more"
        }
    }
}

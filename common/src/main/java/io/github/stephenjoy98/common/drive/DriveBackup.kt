package io.github.stephenjoy98.common.drive

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Where a signed-in person's backup is, and its move from the app's own server (Firestore) to their Google Drive. It keeps that per
 * account, in its own preferences. The app does the copying; `BackupPage` shows all of it (docs/design/google-drive-backup.png).
 *
 * The app, whenever somebody signs in or out and on start: [account]. Before every backup: [find], and then
 * - [Place.OLD]: to the old place, as always, until the person chooses to move;
 * - [Place.DRIVE]: to [folder], inside [use];
 * - [Place.NOWHERE]: nothing, as somebody new hasn't allowed Drive yet.
 */
class DriveBackup(context: Context, val folder: DriveFolder) {
    enum class Place { UNKNOWN, OLD, NOWHERE, DRIVE }
    enum class Problem { FULL, NOT_ALLOWED }

    /**
     * [oldBytes] is about how much is still in the old place. [moving] is how far a move is, from 0 to 1, with [checking] at its end;
     * [failed] says why the last one didn't work. [held] and [space] are what the app and everything else take in the person's Google
     * storage, null until [measure] has asked ([unreachable] if it couldn't).
     */
    data class State(
        val place: Place = Place.UNKNOWN, val later: Boolean = false, val oldBytes: Long = 0,
        val moving: Float? = null, val checking: Boolean = false, val failed: String? = null,
        val problem: Problem? = null, val held: Long? = null, val space: DriveSpace? = null, val unreachable: Boolean = false,
    )

    private val prefs = context.applicationContext.getSharedPreferences("app_common_drive", Context.MODE_PRIVATE)
    // A move goes on when its page is left.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var who: String? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private val _moved = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

    /** True when a move just finished, false when it just failed. */
    val moved: SharedFlow<Boolean> = _moved

    /** Whose backup it is: an id that stays the same for the account, null for nobody. The same again changes nothing. */
    @Synchronized fun account(id: String?) {
        if (id == who) return
        who = id
        _state.value = if (id == null) State() else State(
            Place.entries.firstOrNull { it.name == prefs.getString("place:$id", null) } ?: Place.UNKNOWN,
            prefs.getBoolean("later:$id", false), prefs.getLong("old:$id", 0),
            problem = Problem.entries.firstOrNull { it.name == prefs.getString("problem:$id", null) },
        )
    }

    /** Changes the state of [id] and keeps it, unless somebody else has signed in since. */
    @Synchronized private fun change(id: String?, to: (State) -> State) {
        if (id == null || id != who) return
        _state.update(to)
        val s = _state.value
        prefs.edit().putString("place:$id", s.place.name).putBoolean("later:$id", s.later).putLong("old:$id", s.oldBytes)
            .putString("problem:$id", s.problem?.name).apply()
    }

    /**
     * Finds out where the backup is if that isn't known: in Drive if another phone of theirs has moved it, or they allowed it before;
     * else in the old place if [old] finds anything there (about how many bytes). Throws if [old] can't be asked, to try again later.
     */
    suspend fun find(old: suspend () -> Long): Place {
        val id = who
        val known = _state.value.place
        if (id == null || known == Place.DRIVE || known == Place.OLD) return known
        val bytes = old()
        val inDrive = try {
            // Files alone could be half a move that was cut off.
            val files = folder.files()
            bytes == 0L || files.any { it.name == MOVED }
        } catch (e: DriveProblem) {
            false
        }
        val place = if (inDrive) Place.DRIVE else if (bytes > 0) Place.OLD else Place.NOWHERE
        change(id) { it.copy(place = place, oldBytes = bytes) }
        return if (id == who) place else Place.UNKNOWN
    }

    /** "Not now": the card becomes one line. */
    fun notNow() = change(who) { it.copy(later = true) }

    /**
     * Moves the backup, once the person has allowed Drive. [copy] writes everything to [folder] and says how far it is, from 0 to 1;
     * [check] reads it back and throws if something's missing. Only then do backups go to Drive. The old one stays. It goes on when the
     * page is left; if it's cut off, nothing has changed and it can be started again.
     */
    fun move(copy: suspend (progress: (Float) -> Unit) -> Unit, check: suspend () -> Unit) {
        val id = who
        synchronized(this) {
            if (id == null || _state.value.moving != null) return
            change(id) { it.copy(moving = 0f, checking = false, failed = null) }
        }
        scope.launch {
            try {
                copy { f -> change(id) { it.copy(moving = f.coerceIn(0f, 1f) * COPYING) } }
                change(id) { it.copy(moving = COPYING, checking = true) }
                check()
                folder.write(MOVED, "1".toByteArray(), folder.files().firstOrNull { it.name == MOVED })
                change(id) { it.copy(place = Place.DRIVE, moving = null, checking = false, problem = null) }
                _moved.tryEmit(true)
                measure()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                change(id) { it.copy(moving = null, checking = false, failed = e.message ?: e.javaClass.simpleName) }
                _moved.tryEmit(false)
            }
        }
    }

    /** Somebody new has allowed Drive, or allowed it again. */
    fun allowed() = change(who) { it.copy(place = Place.DRIVE, problem = null) }

    /**
     * Everything the app does with [folder] after the move goes in here, so that the page can say why backups have stopped. [writing]
     * for what needs room: only that shows that there's some again.
     */
    suspend fun <T> use(writing: Boolean = false, block: suspend (DriveFolder) -> T): T {
        val id = who
        fun problem(p: Problem?) = change(id) { it.copy(problem = p) }
        try {
            val r = block(folder)
            val now = _state.value.problem
            if (now == Problem.NOT_ALLOWED || (writing && now == Problem.FULL)) problem(null)
            return r
        } catch (e: DriveFull) {
            problem(Problem.FULL)
            throw e
        } catch (e: DriveNotAllowed) {
            problem(Problem.NOT_ALLOWED)
            throw e
        }
    }

    /** Asks how much room the backup and everything else take, for the page. */
    suspend fun measure() {
        val id = who
        if (_state.value.place != Place.DRIVE) return
        try {
            val (held, space) = use { it.files().sumOf { f -> f.bytes } to it.space() }
            change(id) { it.copy(held = held, space = space, unreachable = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            change(id) { it.copy(unreachable = true) }
        }
    }

    /** The app has deleted what was left in the old place. */
    fun oldDeleted() = change(who) { it.copy(oldBytes = 0) }

    /** Deletes the whole backup from Drive. */
    suspend fun delete() {
        use { f -> f.files().forEach { f.delete(it) } }
        measure()
    }

    companion object {
        /** The file that says to the person's other phones that everything was moved. Apps leave it alone. */
        const val MOVED = "moved"

        /** The part of a move's bar that the copying takes; the rest is the checking. */
        private const val COPYING = 0.9f
    }
}

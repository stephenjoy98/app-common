package io.github.stephenjoy98.common.drive

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Where a signed-in person's backup is, and its move from the app's own server (Firestore) to their Google Drive. It keeps that per
 * account, in its own preferences. The app does the copying; `BackupPage` shows all of it (docs/design/google-drive-backup.png).
 *
 * [old] is about how many bytes the old place holds for who's signed in, 0 for none. It has to throw if that can't be asked, and not
 * answer from a cache: a backup that looks empty would be passed over.
 *
 * The app, whenever somebody signs in or out and on start: [account]. Before every backup: [find], and then
 * - [Place.OLD]: to the old place, as always, and then the move if it [mayMoveQuietly];
 * - [Place.DRIVE]: to [folder], inside [use];
 * - [Place.NOWHERE]: nothing, as somebody new hasn't allowed Drive yet.
 *
 * Google's question can't be skipped, but the rest goes by itself (owner, 2027-01-02, in Waypoint: "make this switch automatic"):
 * [signedIn] and [AskDriveAfterSignIn] ask it right after signing in, and [afterAllowed] does what follows.
 */
class DriveBackup(context: Context, val folder: DriveFolder, private val old: suspend () -> Long) {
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
     * Finds out where the backup is: in Drive if they allowed it before or another phone of theirs has moved it, which is looked for
     * each time as long as this phone uses the old place, or the two would stop seeing each other's backups. Else in the old place if
     * there's anything. Throws if it can't be told, to try again later; an old backup never waits for Drive, whatever is wrong there.
     */
    suspend fun find(): Place {
        val id = who
        val known = _state.value
        if (id == null || known.place == Place.DRIVE) return known.place
        val bytes = if (known.place == Place.OLD) known.oldBytes.coerceAtLeast(1) else old()
        val inDrive = try {
            // Files alone could be half a move that was cut off.
            val marked = folder.files().any { it.name == MOVED }
            if (marked && id == who) marked(id, true)
            marked || bytes == 0L
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (bytes == 0L && e !is DriveProblem) throw e
            false
        }
        val place = if (inDrive) Place.DRIVE else if (bytes > 0) Place.OLD else Place.NOWHERE
        if (place != known.place) change(id) { it.copy(place = place, oldBytes = bytes) }
        return if (id == who) place else Place.UNKNOWN
    }

    /** [find] and [measure] for the page, which has nothing to say if they can't be asked just now. */
    suspend fun look() {
        try {
            find()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        measure()
    }

    /** Whether Drive holds [MOVED], as far as this phone knows. */
    private fun marked(id: String, yes: Boolean) = prefs.edit().putBoolean("marked:$id", yes).apply()

    private suspend fun mark(id: String) {
        folder.write(MOVED, "1".toByteArray(), folder.files().firstOrNull { it.name == MOVED })
        marked(id, true)
    }

    /** "Not now": the card becomes one line. */
    fun notNow() = change(who) { it.copy(later = true) }

    /**
     * Moves the backup, once the person has allowed Drive. [copy] writes everything to [folder] and says how far it is, from 0 to 1;
     * [check] reads it back and throws if something's missing. Only then do backups go to Drive. The old one stays. It goes on when the
     * page is left; if it's cut off, nothing has changed and it can be started again. [lock] is held from beginning to end: give it
     * the one the app's backups take, so that none runs in between ([copy] and [check] must not take it again).
     */
    fun move(lock: Mutex = Mutex(), copy: suspend (progress: (Float) -> Unit) -> Unit, check: suspend () -> Unit) {
        val id = who
        synchronized(this) {
            if (id == null || _state.value.moving != null) return
            change(id) { it.copy(moving = 0f, checking = false, failed = null) }
        }
        scope.launch {
            try {
                lock.withLock {
                    copy { f -> change(id) { it.copy(moving = f.coerceIn(0f, 1f) * COPYING) } }
                    change(id) { it.copy(moving = COPYING, checking = true) }
                    check()
                    // Somebody else signed in meanwhile: their Drive isn't this one's to mark.
                    if (id == null || id != who) return@launch
                    mark(id)
                    change(id) { it.copy(place = Place.DRIVE, moving = null, checking = false, problem = null) }
                }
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

    /**
     * Whether the app may start its [move] without a tap, asked after each backup to the old place: Google lets this app into Drive
     * without a question, no move is going on, none has failed since the app started (that waits for "Try again"), and the person
     * didn't say "Not now". At most once a day, so that a move that's cut off each time doesn't send everything over and over.
     */
    suspend fun mayMoveQuietly(): Boolean {
        val id = who ?: return false
        val s = _state.value
        if (s.place != Place.OLD || s.later || s.moving != null || s.failed != null) return false
        if (System.currentTimeMillis() - prefs.getLong("quietly:$id", 0) in 0 until DAY_MS) return false
        try {
            folder.space()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        if (id != who) return false
        prefs.edit().putLong("quietly:$id", System.currentTimeMillis()).apply()
        return true
    }

    /** For the background worker, after a backup: stays while a move is going on, so that Android doesn't stop the app halfway. */
    suspend fun awaitMove(atMostMs: Long = 3 * 60_000L) {
        withTimeoutOrNull(atMostMs) { state.first { it.moving == null } }
    }

    private val _ask = MutableStateFlow(false)

    /** True from signing in until [AskDriveAfterSignIn] has taken it up. */
    val ask: StateFlow<Boolean> = _ask

    /** Somebody just signed in, as [id]: the same as [account], and Google's question for Drive comes next. */
    fun signedIn(id: String) {
        account(id)
        _ask.value = true
    }

    internal fun asked() { _ask.value = false }

    /**
     * Drive was just allowed, after signing in or on the page: an old backup moves with [move], the app's own call to [DriveBackup.move];
     * without one, backups go to Drive from now on. If it can't be told which, nothing changes and the page's card is still there.
     */
    suspend fun afterAllowed(move: () -> Unit) {
        val place = try {
            find()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        when (place) {
            Place.OLD -> move()
            Place.NOWHERE -> allowed()
            Place.DRIVE -> if (_state.value.problem == Problem.NOT_ALLOWED) allowed()
            Place.UNKNOWN -> Unit
        }
    }

    /** Somebody new has allowed Drive, or allowed it again. Google may have deleted the folder since, with [MOVED] in it. */
    fun allowed() {
        who?.let { marked(it, false) }
        change(who) { it.copy(place = Place.DRIVE, problem = null) }
    }

    /**
     * Everything the app does with [folder] after the move goes in here, so that the page can say why backups have stopped. [writing]
     * for what needs room: only that shows that there's some again.
     */
    suspend fun <T> use(writing: Boolean = false, block: suspend (DriveFolder) -> T): T {
        val id = who
        fun problem(p: Problem?) = change(id) { it.copy(problem = p) }
        try {
            val r = block(folder)
            if (writing && id != null && id == who && _state.value.place == Place.DRIVE && !prefs.getBoolean("marked:$id", false)) mark(id)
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
        who?.let { marked(it, false) }
        use { f -> f.files().forEach { f.delete(it) } }
        measure()
    }

    companion object {
        /** The file that says to the person's other phones that everything was moved. Apps leave it alone. */
        const val MOVED = "moved"

        /** One that stays in [state] and never asks Google anything, for an app's pictures of its Backup page. Debug builds only. */
        fun preview(context: Context, state: State) =
            DriveBackup(context, DriveFolder { throw DriveNotAllowed() }) { 0 }.apply { _state.value = state }

        /** The part of a move's bar that the copying takes; the rest is the checking. */
        private const val COPYING = 0.9f

        private const val DAY_MS = 24 * 3_600_000L
    }
}

/**
 * Asks Google's question for Drive right after [DriveBackup.signedIn], with [askNow], the app's own way to ask it, which goes on to
 * [DriveBackup.afterAllowed] on a yes. Put it at the activity's root: a page that closes when sign-in ends would lose the answer.
 */
@Composable
fun AskDriveAfterSignIn(backup: DriveBackup, askNow: () -> Unit) {
    val ask by backup.ask.collectAsState()
    LaunchedEffect(ask) {
        if (ask) {
            backup.asked()
            askNow()
        }
    }
}

package io.github.stephenjoy98.common.drive

import android.content.Context
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DriveTest {
    private val drive = FakeDrive()
    private val folder = drive.folder
    private val context: Context = RuntimeEnvironment.getApplication()
    @After fun close() = drive.close()

    private inline fun <reified E : Throwable> fails(crossinline block: suspend () -> Unit): E {
        val e = runCatching { runBlocking { block() } }.exceptionOrNull()
        assertTrue("$e", e is E)
        return e as E
    }

    /** Every byte comes back, line breaks and dashes like the upload's own among them. */
    @Test fun writesReadsReplacesAndDeletes() = runBlocking {
        val bytes = ByteArray(3_000) { it.toByte() }.copyOf(200) + "\r\n--app-common-\r\n".toByteArray()
        val a = folder.write("a \"ü\".json", bytes, properties = mapOf("device" to "x"))
        assertArrayEquals(bytes, folder.read(a))
        val b = folder.write("a", "two".toByteArray(), a)
        assertEquals(a.id, b.id)
        val only = folder.files().single()
        assertEquals("two", folder.read(only).decodeToString())
        folder.delete(only)
        folder.delete(only)
        assertTrue(folder.files().isEmpty())
    }

    @Test fun propertiesAndPagesComeBack() = runBlocking {
        drive.onePerPage = true
        repeat(3) { folder.write("$it", "x".toByteArray(), properties = mapOf("n" to "$it")) }
        assertEquals(listOf("2", "1", "0"), folder.files().map { it.properties["n"] })
    }

    @Test fun anOldTokenIsRenewedOnce() = runBlocking {
        drive.goodToken = "newer"
        assertTrue(folder.files().isEmpty())
        drive.goodToken = "never"
        drive.token = "old"
        val stuck = DriveFolder { "old" }.apply { address = folder.address }
        fails<DriveNotAllowed> { stuck.files() }
        Unit
    }

    @Test fun aBusyDriveIsAskedAgain() = runBlocking {
        drive.trouble += listOf(503 to "backendError", 403 to "userRateLimitExceeded", 429 to "")
        assertTrue(folder.files().isEmpty())
        assertEquals(4, drive.asked.size)
    }

    @Test fun reasonsAreTold() {
        drive.limit = 500
        fails<DriveFull> { folder.write("a", "x".toByteArray()) }
        drive.trouble += 403 to "accessNotConfigured"
        assertEquals("accessNotConfigured in project 12345", fails<DriveNotSetUp> { folder.files() }.said)
        drive.trouble += 403 to "insufficientPermissions"
        fails<DriveNotAllowed> { folder.files() }
        drive.limit = null
        drive.spoil = true
        assertEquals("Google Drive didn't get all of it", fails<java.io.IOException> { folder.write("a", "xy".toByteArray()) }.message)
        assertNull(runBlocking { folder.space() }.free)
    }

    private var old: suspend () -> Long = { 48 }
    private fun backup(id: String = "me") = DriveBackup(context, folder) { old() }.apply { account(id) }
    private suspend fun DriveBackup.moveAndWait(copy: suspend ((Float) -> Unit) -> Unit, check: suspend () -> Unit = {}) {
        move(copy = copy, check = check)
        withTimeout(5_000) { state.first { it.moving == null } }
    }

    @Test fun aMoveChangesThePlaceOnlyAtTheEnd() = runBlocking {
        val b = backup()
        assertEquals(DriveBackup.Place.OLD, b.find())
        b.moveAndWait({ folder.write("game", "x".toByteArray()) }, { error("half of it") })
        assertEquals(DriveBackup.Place.OLD, b.state.value.place)
        assertEquals("half of it", b.state.value.failed)
        // Another phone isn't fooled by what the cut-off move left.
        assertEquals(DriveBackup.Place.OLD, backup("other phone").find())
        b.moveAndWait({ folder.write("game", "x".toByteArray(), folder.files().first()) })
        assertEquals(DriveBackup.Place.DRIVE, b.state.value.place)
        assertNull(b.state.value.failed)
        assertEquals(48, b.state.value.oldBytes)
        assertEquals(DriveBackup.Place.DRIVE, backup("another phone").find())
        // Kept for the next start, and apart for each account.
        assertEquals(DriveBackup.Place.DRIVE, backup().state.value.place)
        assertEquals(DriveBackup.Place.UNKNOWN, backup("somebody else").state.value.place)
    }

    @Test fun somebodyNewIsAskedFirst() = runBlocking {
        drive.allowed = false
        old = { 0 }
        val b = backup()
        assertEquals(DriveBackup.Place.NOWHERE, b.find())
        // Asked again each time, as they may have allowed it on another phone.
        drive.allowed = true
        assertEquals(DriveBackup.Place.DRIVE, b.find())
    }

    /** Without a tap: only if Google asks nothing, once a day, and not after "Not now" or a move that failed. */
    @Test fun movesQuietlyOnlyWhenItMay() = runBlocking {
        drive.allowed = false
        val b = backup()
        assertEquals(DriveBackup.Place.OLD, b.find())
        assertEquals(false, b.mayMoveQuietly())
        drive.allowed = true
        b.notNow()
        assertEquals(false, b.mayMoveQuietly())
        val c = backup("c").apply { find() }
        assertEquals(true, c.mayMoveQuietly())
        assertEquals(false, c.mayMoveQuietly())
        val d = backup("d").apply { find() }
        d.moveAndWait({ error("cut off") })
        assertEquals(false, d.mayMoveQuietly())
        // In Drive already: nothing to move.
        d.moveAndWait({})
        d.awaitMove()
        assertEquals(false, d.mayMoveQuietly())
    }

    @Test fun aYesAfterSigningInDoesTheRest() = runBlocking {
        var moves = 0
        val b = backup("nobody yet")
        b.signedIn("me")
        assertTrue(b.ask.value)
        b.asked()
        assertEquals(false, b.ask.value)
        b.afterAllowed { moves++ }
        assertEquals(1, moves)
        // Can't be told: left alone.
        old = { throw java.io.IOException("offline") }
        backup("other").apply { afterAllowed { moves++ }; assertEquals(DriveBackup.Place.UNKNOWN, state.value.place) }
        old = { 0 }
        backup("new").apply { afterAllowed { moves++ }; assertEquals(DriveBackup.Place.DRIVE, state.value.place) }
        assertEquals(1, moves)
    }

    /** An old backup that can't be looked at isn't taken for none. */
    @Test fun notKnowingIsNotNone() {
        old = { throw java.io.IOException("offline") }
        val b = backup()
        fails<java.io.IOException> { b.find() }
        assertEquals(DriveBackup.Place.UNKNOWN, b.state.value.place)
    }

    /** The phone that stayed behind follows, or the two would back up to different places. */
    @Test fun theOtherPhoneFollows() = runBlocking {
        val other = backup("other")
        assertEquals(DriveBackup.Place.OLD, other.find())
        backup().apply { find() }.moveAndWait({ folder.write("game", "x".toByteArray()) })
        assertEquals(DriveBackup.Place.DRIVE, other.find())
        assertEquals(48, other.state.value.oldBytes)
    }

    /** Whatever is wrong at Google, an old backup goes on. */
    @Test fun anOldBackupNeverWaitsForDrive() = runBlocking {
        val broken = DriveFolder { error("Play services is out of date") }
        val b = DriveBackup(context, broken) { 48 }.apply { account("x") }
        assertEquals(DriveBackup.Place.OLD, b.find())
        assertEquals(DriveBackup.Place.OLD, b.find())
    }

    /** Google deletes the folder when access is taken back: the next backup says again that it's in Drive. */
    @Test fun theMarkComesBack() = runBlocking {
        val b = backup().apply { find() }
        b.moveAndWait({ folder.write("game", "x".toByteArray()) })
        drive.files.clear()
        b.allowed()
        b.use { it.files() }
        assertTrue(drive.files.isEmpty())
        repeat(2) { b.use(writing = true) { it.write("game$it", "x".toByteArray()) } }
        assertEquals(1, drive.names().count { it == DriveBackup.MOVED })
        assertEquals(DriveBackup.Place.DRIVE, backup("new phone").find())
    }

    @Test fun nobodyBacksUpInTheMiddle() = runBlocking {
        val lock = Mutex()
        val b = backup().apply { find() }
        val held = mutableListOf<Boolean>()
        b.move(lock, { held += lock.isLocked }, { held += lock.isLocked })
        withTimeout(5_000) { b.state.first { it.moving == null } }
        assertEquals(listOf(true, true), held)
        lock.withLock { assertEquals(DriveBackup.Place.DRIVE, b.state.value.place) }
    }

    @Test fun aPreviewStaysAsItIs() = runBlocking {
        val b = DriveBackup.preview(context, DriveBackup.State(DriveBackup.Place.DRIVE, held = 5, space = DriveSpace(9, 20)))
        b.look()
        assertEquals(5L, b.state.value.held)
        assertEquals(DriveBackup.Place.DRIVE, b.state.value.place)
        assertTrue(drive.asked.isEmpty())
    }

    @Test fun problemsStayUntilTheyAreMended() = runBlocking {
        val b = backup().apply { allowed() }
        drive.limit = 500
        fails<DriveFull> { b.use(writing = true) { it.write("a", "x".toByteArray()) } }
        assertEquals(DriveBackup.Problem.FULL, backup().state.value.problem)
        // Reading works on a full Drive, and says nothing about room.
        b.measure()
        assertEquals(DriveBackup.Problem.FULL, b.state.value.problem)
        assertEquals(0L, b.state.value.space?.free)
        drive.limit = 1_000
        b.use(writing = true) { it.write("a", "x".toByteArray()) }
        assertNull(b.state.value.problem)
        drive.allowed = false
        b.measure()
        assertEquals(DriveBackup.Problem.NOT_ALLOWED, b.state.value.problem)
        drive.allowed = true
        b.measure()
        assertNull(b.state.value.problem)
        b.delete()
        assertTrue(drive.files.isEmpty())
        assertEquals(0L, b.state.value.held)
    }
}

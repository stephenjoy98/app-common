package io.github.stephenjoy98.common.drive

import android.content.Context
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
        fails<DriveNotSetUp> { folder.files() }
        drive.trouble += 403 to "insufficientPermissions"
        fails<DriveNotAllowed> { folder.files() }
        drive.limit = null
        drive.spoil = true
        assertEquals("Google Drive didn't get all of it", fails<java.io.IOException> { folder.write("a", "xy".toByteArray()) }.message)
        assertNull(runBlocking { folder.space() }.free)
    }

    private fun backup(id: String = "me") = DriveBackup(context, folder).apply { account(id) }
    private suspend fun DriveBackup.moveAndWait(copy: suspend ((Float) -> Unit) -> Unit, check: suspend () -> Unit = {}) {
        move(copy, check)
        withTimeout(5_000) { state.first { it.moving == null } }
    }

    @Test fun aMoveChangesThePlaceOnlyAtTheEnd() = runBlocking {
        val b = backup()
        assertEquals(DriveBackup.Place.OLD, b.find { 48 })
        b.moveAndWait({ folder.write("game", "x".toByteArray()) }, { error("half of it") })
        assertEquals(DriveBackup.Place.OLD, b.state.value.place)
        assertEquals("half of it", b.state.value.failed)
        // Another phone isn't fooled by what the cut-off move left.
        assertEquals(DriveBackup.Place.OLD, backup("other phone").find { 48 })
        b.moveAndWait({ folder.write("game", "x".toByteArray(), folder.files().first()) })
        assertEquals(DriveBackup.Place.DRIVE, b.state.value.place)
        assertNull(b.state.value.failed)
        assertEquals(48, b.state.value.oldBytes)
        assertEquals(DriveBackup.Place.DRIVE, backup("another phone").find { 48 })
        // Kept for the next start, and apart for each account.
        assertEquals(DriveBackup.Place.DRIVE, backup().state.value.place)
        assertEquals(DriveBackup.Place.UNKNOWN, backup("somebody else").state.value.place)
    }

    @Test fun somebodyNewIsAskedFirst() = runBlocking {
        drive.allowed = false
        val b = backup()
        assertEquals(DriveBackup.Place.NOWHERE, b.find { 0 })
        // Asked again each time, as they may have allowed it on another phone.
        drive.allowed = true
        assertEquals(DriveBackup.Place.DRIVE, b.find { 0 })
    }

    /** An old backup that can't be looked at isn't taken for none. */
    @Test fun notKnowingIsNotNone() {
        val b = backup()
        fails<java.io.IOException> { b.find { throw java.io.IOException("offline") } }
        assertEquals(DriveBackup.Place.UNKNOWN, b.state.value.place)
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

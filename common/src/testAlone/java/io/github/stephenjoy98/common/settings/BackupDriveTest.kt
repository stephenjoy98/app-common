package io.github.stephenjoy98.common.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.stephenjoy98.common.drive.DriveBackup
import io.github.stephenjoy98.common.drive.FakeDrive
import io.github.stephenjoy98.common.theme.AppTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Backup page through the whole move, with the cards docs/design/google-drive-backup.png has. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h1600dp-xhdpi")
class BackupDriveTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val google = FakeDrive()
    @After fun close() = google.close()

    private val copied = CompletableDeferred<Unit>()
    private var oldThere = true
    private var automatic = true
    private lateinit var backup: DriveBackup

    private fun show(old: Long, known: Boolean = true) {
        backup = DriveBackup(rule.activity, google.folder) { old }.apply { account("me") }
        if (old == 0L) google.allowed = false
        if (known) runBlocking { backup.find() }
        val part = DrivePart(
            backup, "Your progress is",
            onMove = { backup.move(copy = { copied.await(); google.folder.write("gta6", "x".toByteArray()) }, check = {}) },
            onAllow = { google.allowed = true; backup.allowed(); runBlocking { backup.measure() } },
            onDeleteOld = { oldThere = false },
        )
        rule.setContent {
            AppTheme(dark = true, dynamicColor = false, expressive = true) {
                val bar = remember { SnackbarHostState() }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    BackupPage(
                        "Waypoint", rememberBackupWork(bar), true, "you@gmail.com", {}, 1L, "312 items ticked off", {}, {},
                        automatic, { automatic = it }, 24, {}, null, listOf(StoragePart("Backup", 48)), drive = part,
                    )
                    SnackbarHost(bar)
                }
            }
        }
    }

    private fun sees(text: String) = rule.onNodeWithText(text, substring = true).assertExists()
    private fun missing(text: String) = rule.onNodeWithText(text, substring = true).assertDoesNotExist()
    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()
    private fun until(what: () -> Boolean) = rule.waitUntil(5_000, what)

    @Test fun theMove() {
        show(old = 48)
        sees("Use your own Google Drive"); sees("In the cloud"); missing("Delete the")
        tap("Move to Drive")
        sees("Copying your backup")
        rule.onNodeWithText("Back up now").assertIsNotEnabled()
        copied.complete(Unit)
        until { backup.state.value.held != null }
        sees("Only Waypoint can open this backup"); sees("In your Google storage"); missing("In the cloud"); missing("Moving")
        rule.onNodeWithText("Back up now").assertIsEnabled()
        tap("Delete the old backup…")
        sees("Update Waypoint on your other phones first")
        assertTrue(oldThere)
        rule.onNodeWithText("Delete").performClick()
        until { backup.state.value.oldBytes == 0L }
        assertFalse(oldThere)
        rule.waitForIdle()
        missing("Delete the old backup…")
        tap("Delete the backup…")
        rule.onNodeWithText("Delete").performClick()
        until { google.files.isEmpty() }
        assertFalse(automatic)
    }

    @Test fun notNowLeavesOneLine() {
        show(old = 48)
        tap("Not now")
        missing("Move to Drive"); sees("Move your backup to your own Google storage"); sees("Backing up to you@gmail.com")
    }

    /** An app nobody signs in to: first whose Drive, then the page as ever, without a word about signing in. */
    @Test fun choosingAnAccount() {
        backup = DriveBackup(rule.activity, google.folder) { 0 }
        val chosen = androidx.compose.runtime.mutableStateOf<String?>(null)
        val part = DrivePart(
            backup, "Your packages are", {}, {}, {},
            choice = DriveChoice("Keeps your packages in your own Google Drive.") {
                backup.account("sam@example.com"); runBlocking { backup.find() }; chosen.value = "sam@example.com"
            },
        )
        rule.setContent {
            AppTheme(dark = true, dynamicColor = false, expressive = true) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    BackupPage(
                        "Package", rememberBackupWork(remember { SnackbarHostState() }), chosen.value != null, chosen.value, {}, 0L, null, {}, {},
                        true, {}, 24, {}, null, null, drive = part,
                    )
                }
            }
        }
        sees("Keeps your packages"); sees("Package can only open its own folder"); sees("On this phone"); missing("Back up now"); missing("In the cloud")
        tap("Choose an account")
        sees("Backing up to your Google Drive, sam@example.com"); sees("Back up now"); missing("Use your Google Drive"); missing("In the cloud")
    }

    @Test fun somebodyNew() {
        show(old = 0)
        sees("Allow Google Drive"); missing("Back up now"); missing("In the cloud")
        tap("Continue")
        sees("Back up now"); missing("Google asks you once")
    }

    /** The page finds out by itself: nobody has to press Back up now first. */
    @Test fun thePageLooks() {
        google.allowed = false
        show(old = 0, known = false)
        until { backup.state.value.place == DriveBackup.Place.NOWHERE }
        sees("Allow Google Drive"); missing("Back up now")
    }

    @Test fun fullAndNotAllowed() {
        show(old = 0)
        tap("Continue")
        google.limit = 500
        until { backup.state.value.held != null }
        runCatching { runBlocking { backup.use(writing = true) { it.write("a", "x".toByteArray()) } } }
        runBlocking { backup.measure() }
        sees("Your Google storage is full"); sees("0 B free of 500 B")
        google.allowed = false
        runBlocking { backup.measure() }
        sees("Google Drive isn't allowed any more"); sees("Your progress is still on this phone")
        rule.onNodeWithText("Back up now").assertIsNotEnabled()
        assertEquals(DriveBackup.Problem.NOT_ALLOWED, backup.state.value.problem)
    }
}

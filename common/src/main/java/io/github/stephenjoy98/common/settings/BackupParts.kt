package io.github.stephenjoy98.common.settings

// The account's page and the Backup page, the same in every app with a Google account (user, 2026-12-23: the account's as
// Pulse had it, the backup's as Location Ticker had it; docs/design/account-and-backup.png). app-common knows nothing of
// Firebase or of what an app backs up: the app does the work and hands over what to show.

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.drive.DriveBackup
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.IndeterminateHaptics
import io.github.stephenjoy98.common.haptics.ProgressHaptics
import io.github.stephenjoy98.common.haptics.rememberHaptic
import io.github.stephenjoy98.common.haptics.switched
import io.github.stephenjoy98.common.haptics.tapped
import io.github.stephenjoy98.common.localization.Dates
import io.github.stephenjoy98.common.ui.ConnectedButtonGroup
import io.github.stephenjoy98.common.ui.WideAlertDialog
import io.github.stephenjoy98.common.winter.LocalSnowRoomMade
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ---- The account ----

/**
 * The account's page, below the app's own bar with a back arrow: the picture, the name and the email in the middle, the
 * app's [own] rows if it has any, Backup with [more] rows about the account under it (Pulse's Devices), and Sign out,
 * alone, with [stays] saying that nothing is lost ("Counts stay on this phone").
 *
 * Signed out ([signedIn] false) it says so, and [signIn] (a [SignInRow]) takes Sign out's place. An app whose account
 * page can't be opened then may leave it out. With the backup in the person's own Google Drive ([drive]), Backup's row says so
 * when it has stopped.
 */
@Composable
fun AccountPage(
    signedIn: Boolean, name: String?, email: String?, pictureUrl: String?,
    lastBackup: Long, onBackup: () -> Unit,
    stays: String, onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    backupIsNew: Boolean = false,
    signIn: (@Composable () -> Unit)? = null,
    more: SettingsGroupScope.() -> Unit = {},
    drive: DriveBackup? = null,
    // Last, as apps give it as the block after the brackets.
    own: SettingsGroupScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val stopped = drive?.state?.collectAsStateWithLifecycle()?.value?.let(::stoppedText)
    CompositionLocalProvider(LocalSnowRoomMade provides true) { Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (signedIn) AccountHeader(name, email, pictureUrl)
        else Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AccountPicture(null, null, 76.dp)
            Text("Not signed in", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
            Text("Everything stays on this phone", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SettingsGroup(null, content = own)
        SettingsGroup(null) {
            section(R.drawable.ic_backup, "Backup", if (signedIn) stopped ?: backupStatus(context, lastBackup) else "Sign in to back up", new = backupIsNew, onOpen = onBackup)
            more()
        }
        if (signedIn) SettingsGroup(null) { tile { SettingRow(R.drawable.ic_logout, "Sign out", stays, onClick = onSignOut) } }
        else if (signIn != null) SettingsGroup(null) { tile(content = signIn) }
    } }
}

/**
 * When the last backup was ([last] in milliseconds, 0 for never), the same on the account's page and on Backup: "Last
 * backup: 18:02" today, "Sunday, 18:02" this week, "3 December" before.
 */
fun backupStatus(context: Context, last: Long): String {
    if (last == 0L) return "Not backed up yet"
    fun format(flags: Int) = DateUtils.formatDateTime(context, last, flags)
    val day = Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return "Last backup: " + when {
        day == today -> format(DateUtils.FORMAT_SHOW_TIME)
        day > today.minusDays(6) -> format(DateUtils.FORMAT_SHOW_WEEKDAY) + ", " + format(DateUtils.FORMAT_SHOW_TIME)
        Dates.chosenHere -> Dates.show(day)
        else -> format(DateUtils.FORMAT_SHOW_DATE)
    }
}

// ---- Backing up ----

/** How often an app can back up by itself, in hours, with the buttons' labels. */
val BACKUP_FREQUENCIES = listOf(6 to "6 hours", 12 to "12 hours", 24 to "Daily", 168 to "Weekly")

private fun frequencyText(hours: Int) = when (hours) {
    6 -> "Every 6 hours"
    12 -> "Every 12 hours"
    168 -> "Once a week"
    else -> "Once a day"
}

/**
 * One thing at a time that talks to the backup: what it's doing ([doing], shown with a spinner in [BackupPage], which also
 * turns its buttons off) and how it went, in a snackbar and as a buzz. From [rememberBackupWork].
 */
class BackupWork internal constructor(private val scope: CoroutineScope, private val snackbar: SnackbarHostState, private val haptic: (Haptic) -> Unit) {
    /** What it's doing now, such as "Backing up…", or null. Set it from within [start] to show progress. */
    var doing by mutableStateOf<String?>(null)

    /**
     * Runs [block] unless something else is going on. It returns what to say when it's done, or null to say nothing. If it
     * fails, the reason is shown after [failed] ("Backup failed"), or alone without it.
     */
    fun start(what: String, failed: String? = null, block: suspend () -> String?) {
        if (doing != null) return
        doing = what
        scope.launch {
            val (message, went) = try {
                block() to Haptic.CONFIRM
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                listOfNotNull(failed, e.message ?: e.javaClass.simpleName).joinToString(": ") to Haptic.REJECT
            } finally {
                doing = null
            }
            if (message != null) { haptic(went); snackbar.showSnackbar(message) }
        }
    }
}

/** A [BackupWork] that lasts as long as the page and tells how things went in [snackbar]. */
@Composable
fun rememberBackupWork(snackbar: SnackbarHostState): BackupWork {
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptic()
    return remember(snackbar) { BackupWork(scope, snackbar, haptic) }
}

/** Part of a storage bar: what it is and how much. */
class StoragePart(val label: String, val bytes: Long)

/** What the app takes on the phone ([parts], which add up to [appBytes]) and how full the phone is. See [measure]. */
class PhoneStorage private constructor(val parts: List<StoragePart>, val freeBytes: Long, val totalBytes: Long) {
    val appBytes: Long get() = parts.sumOf { it.bytes }

    companion object {
        /**
         * Measures all of the app's files. [own] are the parts the app names itself, such as its recipes. The cache is a part
         * of its own if it has a name ([cache]); [cached] are files outside the cache folder that belong to it. All else
         * is "Other app files". It reads folders: call it off the main thread.
         */
        fun measure(context: Context, own: List<StoragePart>, cache: String? = null, cached: List<File> = emptyList()): PhoneStorage {
            val outside = context.externalCacheDir?.let(::sizeOf) ?: 0L
            val all = sizeOf(File(context.applicationInfo.dataDir)) + outside
            val inCache = if (cache == null) 0L else sizeOf(context.cacheDir) + outside + cached.sumOf(::sizeOf)
            val other = (all - inCache - own.sumOf { it.bytes }).coerceAtLeast(0)
            val disk = StatFs(context.filesDir.absolutePath)
            return PhoneStorage(
                own + listOfNotNull(cache?.let { StoragePart(it, inCache) }, StoragePart("Other app files", other)), disk.availableBytes, disk.totalBytes,
            )
        }

        private fun sizeOf(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf(::sizeOf) ?: 0L
    }
}

/** "12.4 MB", "980 KB", "41.2 GB". */
fun formatBytes(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var u = 0
    while (v >= 1000 && u < units.lastIndex) {
        v /= 1024
        u++
    }
    return if (u == 0 || v >= 100) "${v.toInt()} ${units[u]}" else String.format(Locale.getDefault(), "%.1f %s", v, units[u])
}

/**
 * The Backup page, below the app's own bar: whose backup it is, then two cards. **Backup** has the last one ([held] says
 * what's in it, such as "38 recipes"), Back up now, Restore…, the switch and the frequency, and the app's own
 * [switches] ([BackupSwitch]). **Storage** has a bar for this phone ([phone], null while it's measured) and one for the
 * cloud ([cloud], of the 1 GB Firebase gives for free). [below] is for tiles under the cards, such as deleting the backup.
 *
 * Signed out ([signedIn] false), [signIn] (a [SignInRow]) takes the first card's place and the cloud isn't shown.
 *
 * With [drive], the backup is or can be in the person's own Google Drive (docs/design/google-drive-backup.png): a card on top offers
 * the move, asks for Drive or says why backups have stopped, Storage has their Google storage in place of [cloud], and the last
 * tiles delete the old backup and the one in Drive. An app without an account of its own gives [DrivePart.choice]: until somebody
 * has chosen a Google account ([signedIn] false) a card offers that in place of [signIn], and [email] is the chosen one.
 */
@Composable
fun BackupPage(
    appName: String, work: BackupWork,
    signedIn: Boolean, email: String?, signIn: @Composable () -> Unit,
    last: Long, held: String?, onBackUp: () -> Unit, onRestore: () -> Unit,
    automatic: Boolean, onAutomatic: (Boolean) -> Unit, everyHours: Int, onEveryHours: (Int) -> Unit,
    phone: PhoneStorage?, cloud: List<StoragePart>?,
    modifier: Modifier = Modifier,
    switches: (@Composable ColumnScope.() -> Unit)? = null,
    below: SettingsGroupScope.() -> Unit = {},
    drive: DrivePart? = null,
) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val onDrive = if (signedIn) drive?.backup?.state?.collectAsStateWithLifecycle()?.value else null
    val moved = onDrive?.place == DriveBackup.Place.DRIVE
    val nowhere = onDrive?.place == DriveBackup.Place.NOWHERE
    // Nothing can be backed up or read while it's being moved or Drive isn't allowed.
    val free = work.doing == null && onDrive?.moving == null && onDrive?.problem != DriveBackup.Problem.NOT_ALLOWED
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (signedIn) {
            val whose = email?.ifBlank { null }
            Text(
                when {
                    nowhere || onDrive?.problem == DriveBackup.Problem.NOT_ALLOWED -> "Your backup goes to your own Google Drive${whose?.let { ", $it" }.orEmpty()}."
                    moved -> "Backing up to your Google Drive${whose?.let { ", $it" }.orEmpty()}. Only $appName can open this backup."
                    else -> "Backing up to ${whose ?: "your Google account"}. Only you can see your backup."
                },
                style = MaterialTheme.typography.bodyMedium, color = grey,
                // Room for the snow on the card below.
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
            if (drive != null && onDrive != null) DriveCards(appName, drive, onDrive, work, onBackUp)
            if (!nowhere) PageCard("Backup") {
                Text(listOfNotNull(backupStatus(LocalContext.current, last), held.takeIf { last > 0 }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = grey)
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(tapped(onClick = onBackUp), enabled = free) { Text("Back up now") }
                    OutlinedButton(tapped(onClick = onRestore), enabled = free) { Text("Restore…") }
                }
                work.doing?.let {
                    IndeterminateHaptics()
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 10.dp))
                    }
                }
                HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                BackupSwitch("Back up automatically", "${frequencyText(everyHours)} when online", automatic, onChange = onAutomatic)
                if (automatic) {
                    Label("Frequency")
                    // Four options: no tick, so the labels fit.
                    ConnectedButtonGroup(
                        BACKUP_FREQUENCIES.map { it.second }, BACKUP_FREQUENCIES.indexOfFirst { it.first == everyHours },
                        { onEveryHours(BACKUP_FREQUENCIES[it].first) }, Modifier.fillMaxWidth(), showCheck = false,
                    )
                }
                if (switches != null) {
                    HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    switches()
                }
            }
        } else if (drive?.choice != null) {
            Text(drive.choice.keeps, style = MaterialTheme.typography.bodyMedium, color = grey, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
            PageCard("Use your Google Drive") {
                Soft("Pick a Google account on this phone; Google asks you once. $appName can only open its own folder there, not your other files.")
                Button(tapped { drive.choice.onChoose() }, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = work.doing == null) {
                    Icon(painterResource(R.drawable.ic_add_to_drive), null, Modifier.size(18.dp))
                    Text("Choose an account", Modifier.padding(start = 8.dp))
                }
            }
        } else {
            SettingsGroup(null) { tile(content = signIn) }
        }
        PageCard("Storage") {
            Label("On this phone")
            if (phone == null) Measuring() else {
                val others = (phone.totalBytes - phone.freeBytes - phone.appBytes).coerceAtLeast(0)
                Usage(phone.parts.zip(PHONE_COLOURS) + (StoragePart("Other apps and system", others) to GREY), phone.totalBytes)
                Text("$appName uses ${formatBytes(phone.appBytes)} in all.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                Text("${formatBytes(phone.freeBytes)} free of ${formatBytes(phone.totalBytes)} on the phone.", style = MaterialTheme.typography.bodySmall, color = grey,
                    modifier = Modifier.padding(top = 6.dp))
            }
            if (drive != null && onDrive != null && moved) GoogleStorage(appName, drive, onDrive)
            else if (signedIn && !nowhere) {
                Spacer(Modifier.height(10.dp))
                Label("In the cloud")
                if (cloud == null) Measuring() else {
                    Usage(cloud.zip(CLOUD_COLOURS), FREE_CLOUD_BYTES)
                    // About: Firebase can't be asked, so apps work it out from what they upload.
                    Text("About ${formatBytes(cloud.sumOf { it.bytes })} in all.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                    Text("Of the free 1 GB.", style = MaterialTheme.typography.bodySmall, color = grey, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        var asked by remember { mutableStateOf<Boolean?>(null) }
        SettingsGroup(null) {
            below()
            if (drive != null && onDrive != null && moved) {
                if (onDrive.oldBytes > 0) tile { SettingRow(R.drawable.ic_auto_delete, "Delete the old backup…", "Still kept from before the move · ${formatBytes(onDrive.oldBytes)}", onClick = { if (free) asked = true }) }
                if ((onDrive.held ?: 0) > 0) tile { SettingRow(R.drawable.ic_delete, "Delete the backup…", "Nothing on this phone changes", onClick = { if (free) asked = false }) }
            }
        }
        if (drive != null) asked?.let { old -> DeleteDialog(appName, old, { asked = null }) {
            asked = null
            work.start("Deleting…", "Couldn't delete it") {
                if (old) { drive.onDeleteOld(); drive.backup.oldDeleted(); "The old backup is deleted" }
                else { onAutomatic(false); drive.backup.delete(); drive.onDeleted(); "Your backup is deleted" }
            }
        } }
    }
}

// ---- The person's own Google Drive ----

/**
 * What [BackupPage] needs for a backup in Google Drive. [backup] knows where it is. [onMove] and [onAllow] ask the person for Drive
 * (with the app's own Google library) and then start the move, or back up for the first time or again. [onDeleteOld] deletes what's in
 * the old place and [onDeleted] is called once the one in Drive is gone. [stays] is what's still on the phone whatever happens
 * ("Your progress is"). [shared] is for things that stay online because other people see them, with why ([sharedWhy]).
 * [choice] is for an app without an account of its own (Package, which can't include Google's libraries).
 */
class DrivePart(
    val backup: DriveBackup, val stays: String,
    val onMove: () -> Unit, val onAllow: () -> Unit,
    val onDeleteOld: suspend () -> Unit, val onDeleted: suspend () -> Unit = {},
    val shared: StoragePart? = null, val sharedWhy: String = "",
    val choice: DriveChoice? = null,
)

/**
 * Choosing whose Drive, where nobody signs in to the app (Package's docs/design/backup-mockup.png). [keeps] is the line on top until then
 * ("Keeps your packages, with their names, notes and history, in your own Google Drive."); [onChoose] shows the phone's accounts. A way
 * to use another account goes in the page's `below`.
 */
class DriveChoice(val keeps: String, val onChoose: () -> Unit)

private fun stoppedText(s: DriveBackup.State) = when (s.problem) {
    DriveBackup.Problem.FULL -> "Stopped: your Google storage is full"
    DriveBackup.Problem.NOT_ALLOWED -> "Stopped: Google Drive isn't allowed any more"
    null -> if (s.place == DriveBackup.Place.NOWHERE) "Allow Google Drive to back up" else null
}

/** The card on top, if there's something to say or to ask. */
@Composable
private fun DriveCards(appName: String, drive: DrivePart, s: DriveBackup.State, work: BackupWork, onBackUp: () -> Unit) {
    val haptic = rememberHaptic()
    val context = LocalContext.current
    LaunchedEffect(drive.backup) { drive.backup.look() }
    LaunchedEffect(drive.backup) { drive.backup.moved.collect { haptic(if (it) Haptic.CONFIRM else Haptic.REJECT) } }
    val offer = MaterialTheme.colorScheme.primaryContainer
    // A dark red, not an alarm: nothing on the phone is lost.
    val error = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f).compositeOver(MaterialTheme.colorScheme.surfaceContainer)
    when {
        s.moving != null -> PageCard("Moving to Google Drive", offer) {
            ProgressHaptics(s.moving)
            MoveStep("Google Drive allowed", true)
            MoveStep("Copying your backup", s.checking)
            MoveStep("Checking the copy", if (s.checking) false else null)
            LinearProgressIndicator({ s.moving }, Modifier.fillMaxWidth().padding(vertical = 12.dp), trackColor = LocalContentColor.current.copy(alpha = 0.2f))
            Soft("You can leave this page. The old backup stays until you delete it.")
        }
        s.place == DriveBackup.Place.OLD && s.later && s.failed == null -> SettingsGroup(null) {
            tile { SettingRow(R.drawable.ic_backup, "Use your own Google Drive", "Move your backup to your own Google storage", onClick = drive.onMove) }
        }
        s.place == DriveBackup.Place.OLD -> PageCard("Use your own Google Drive", offer, new = true) {
            Soft("Your backup moves to your own Google storage. $appName can only open its own folder there, not your other files.")
            if (s.failed != null) Text("It wasn't moved: ${s.failed}. Your backup is where it was.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            CardButtons(if (s.failed == null) "Move to Drive" else "Try again", drive.onMove, "Not now", drive.backup::notNow, work.doing == null)
        }
        s.place == DriveBackup.Place.NOWHERE -> PageCard("Allow Google Drive") {
            Soft("Google asks you once. $appName can only open its own folder there, not your other files.")
            CardButtons("Continue", drive.onAllow, enabled = work.doing == null)
        }
        s.problem == DriveBackup.Problem.FULL -> PageCard("Your Google storage is full", error, R.drawable.ic_error) {
            Soft("The last backup is safe. New ones wait until there is room.")
            CardButtons("Free up space", { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://one.google.com/storage"))) } }, "Try again", onBackUp, work.doing == null)
        }
        s.problem == DriveBackup.Problem.NOT_ALLOWED -> PageCard("Google Drive isn't allowed any more", error, R.drawable.ic_error) {
            Soft("Backups have stopped, and Google may have deleted the last one. ${drive.stays} still on this phone.")
            CardButtons("Allow again", drive.onAllow, enabled = work.doing == null)
        }
    }
}

/** A line of the move: [done], under way (false) or still to come (null). */
@Composable
private fun MoveStep(text: String, done: Boolean?) = Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    when (done) {
        true -> Icon(painterResource(R.drawable.ic_check_circle), "Done", Modifier.size(20.dp))
        false -> CircularProgressIndicator(Modifier.size(20.dp).padding(1.dp), strokeWidth = 2.5.dp)
        null -> Icon(painterResource(R.drawable.ic_radio_button_unchecked), null, Modifier.size(20.dp), tint = LocalContentColor.current.copy(alpha = 0.6f))
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
}

@Composable
private fun Soft(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = 0.8f), modifier = Modifier.padding(top = 4.dp))

@Composable
private fun CardButtons(main: String, onMain: () -> Unit, second: String? = null, onSecond: () -> Unit = {}, enabled: Boolean = true) =
    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(tapped { onMain() }, enabled = enabled) { Text(main) }
        if (second != null) OutlinedButton(tapped { onSecond() }, enabled = enabled, border = BorderStroke(1.dp, LocalContentColor.current.copy(alpha = 0.35f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current)) { Text(second) }
    }

/** The person's Google storage: the backup, everything else they keep there, and what's left. */
@Composable
private fun ColumnScope.GoogleStorage(appName: String, drive: DrivePart, s: DriveBackup.State) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Spacer(Modifier.height(10.dp))
    Label("In your Google storage")
    val held = s.held
    val space = s.space
    if (held == null || space == null) {
        if (s.unreachable) Text("Google can't be asked just now.", style = MaterialTheme.typography.bodySmall) else Measuring()
    } else {
        val others = (space.used - held).coerceAtLeast(0)
        Usage(listOf(StoragePart("$appName's backup", held) to GREEN, StoragePart("Everything else", others) to GREY), space.limit ?: (space.used * 2))
        Text("$appName uses ${formatBytes(held)}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
        val left = space.free
        Text(
            if (left == null) "Your Google storage has no limit." else "${formatBytes(left)} free of ${formatBytes(space.limit ?: 0)} in your Google storage.",
            style = MaterialTheme.typography.bodySmall, color = if (left == 0L) MaterialTheme.colorScheme.error else grey, modifier = Modifier.padding(top = 6.dp),
        )
    }
    drive.shared?.let {
        Spacer(Modifier.height(10.dp))
        Label("Shared with friends")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(BLUE, CircleShape))
            Text(it.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 10.dp))
            Text(formatBytes(it.bytes), style = MaterialTheme.typography.bodyMedium, color = grey)
        }
        Text(drive.sharedWhy, style = MaterialTheme.typography.bodySmall, color = grey, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Asks before deleting the [old] backup, or the one in Drive. */
@Composable
private fun DeleteDialog(appName: String, old: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val haptic = rememberHaptic()
    LaunchedEffect(Unit) { haptic(Haptic.WARNING) }
    WideAlertDialog(
        onDismiss, if (old) "Delete the old backup?" else "Delete your backup?",
        confirm = { TextButton(tapped { onDelete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismiss = { TextButton(tapped { onDismiss() }) { Text("Keep it") } },
        icon = { Icon(painterResource(if (old) R.drawable.ic_auto_delete else R.drawable.ic_delete), null) },
        text = {
            Text(
                if (old) "Your backup is in your Google Drive now, and the copy was checked.\n\nUpdate $appName on your other phones first: older versions only know the old backup."
                else "It's deleted from your Google Drive for good, and automatic backup is turned off. Nothing on this phone changes.",
            )
        },
    )
}

/** A switch in [BackupPage]'s first card. The whole row turns it. */
@Composable
fun BackupSwitch(title: String, summary: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = switched(onChange)).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) Color.Unspecified else grey)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = grey)
        }
        Switch(checked, null, enabled = enabled)
    }
}

/** The free Spark plan's Firestore storage, for all of an app's Firebase project. */
private const val FREE_CLOUD_BYTES = 1L shl 30

// The colours Location Ticker had. They mark parts of a bar, so they aren't the theme's.
private val GREEN = Color(0xFF43A047)
private val BLUE = Color(0xFF2883FF)
private val PHONE_COLOURS = listOf(BLUE, Color(0xFFE5A635), Color(0xFFE535E5), GREEN, Color(0xFFFB8C00), Color(0xFFE53935))
private val CLOUD_COLOURS = listOf(GREEN, BLUE, Color(0xFFE5A635))
private val GREY = Color(0xFF8A8A8A)

@Composable
private fun PageCard(
    title: String, color: Color = MaterialTheme.colorScheme.surfaceContainer, icon: Int? = null, new: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) = TiledCard(Modifier.padding(horizontal = 12.dp), color) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 10.dp).size(22.dp), tint = MaterialTheme.colorScheme.error)
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
            if (new) NewBadge(Modifier.padding(start = 10.dp))
        }
        content()
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))

@Composable
private fun Measuring() = Text("Working it out…", style = MaterialTheme.typography.bodySmall)

/** A bar of [parts] out of [total], what's left of it being free, and under it what each colour is. */
@Composable
private fun Usage(parts: List<Pair<StoragePart, Color>>, total: Long) {
    Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        var left = 1f
        for ((part, colour) in parts) {
            if (part.bytes <= 0 || total <= 0) continue
            // Tiny parts still show as a sliver.
            val share = (part.bytes.toDouble() / total).toFloat().coerceAtLeast(0.01f).coerceAtMost(left)
            if (share <= 0f) continue
            left -= share
            Box(Modifier.fillMaxHeight().weight(share).background(colour))
        }
        if (left > 0.001f) Spacer(Modifier.weight(left))
    }
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((part, colour) in parts) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(colour, CircleShape))
            Text(part.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 10.dp))
            Text(formatBytes(part.bytes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

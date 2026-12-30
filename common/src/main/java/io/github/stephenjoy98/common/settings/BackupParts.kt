package io.github.stephenjoy98.common.settings

// The account's page and the Backup page, the same in every app with a Google account (user, 2026-12-23: the account's as
// Pulse had it, the backup's as Location Ticker had it; docs/design/account-and-backup.png). app-common knows nothing of
// Firebase or of what an app backs up: the app does the work and hands over what to show.

import android.content.Context
import android.os.StatFs
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.localization.Dates
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.IndeterminateHaptics
import io.github.stephenjoy98.common.haptics.rememberHaptic
import io.github.stephenjoy98.common.haptics.switched
import io.github.stephenjoy98.common.haptics.tapped
import io.github.stephenjoy98.common.ui.ConnectedButtonGroup
import io.github.stephenjoy98.common.winter.LocalSnowRoomMade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

// ---- The account ----

/**
 * The account's page, below the app's own bar with a back arrow: the picture, the name and the email in the middle, the
 * app's [own] rows if it has any, Backup with [more] rows about the account under it (Pulse's Devices), and Sign out,
 * alone, with [stays] saying that nothing is lost ("Counts stay on this phone").
 *
 * Signed out ([signedIn] false) it says so, and [signIn] (a [SignInRow]) takes Sign out's place. An app whose account
 * page can't be opened then may leave it out.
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
    own: SettingsGroupScope.() -> Unit = {},
) {
    val context = LocalContext.current
    CompositionLocalProvider(LocalSnowRoomMade provides true) { Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (signedIn) AccountHeader(name, email, pictureUrl)
        else Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AccountPicture(null, null, 76.dp)
            Text("Not signed in", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
            Text("Everything stays on this phone", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SettingsGroup(null, content = own)
        SettingsGroup(null) {
            section(R.drawable.ic_backup, "Backup", if (signedIn) backupStatus(context, lastBackup) else "Sign in to back up", new = backupIsNew, onOpen = onBackup)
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
) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (signedIn) {
            Text(
                "Backing up to ${email?.ifBlank { null } ?: "your Google account"}. Only you can see your backup.",
                style = MaterialTheme.typography.bodyMedium, color = grey,
                // Room for the snow on the card below.
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
            PageCard("Backup") {
                Text(listOfNotNull(backupStatus(LocalContext.current, last), held.takeIf { last > 0 }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = grey)
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(tapped(onClick = onBackUp), enabled = work.doing == null) { Text("Back up now") }
                    OutlinedButton(tapped(onClick = onRestore), enabled = work.doing == null) { Text("Restore…") }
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
            if (signedIn) {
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
        SettingsGroup(null, content = below)
    }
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
private fun PageCard(title: String, content: @Composable ColumnScope.() -> Unit) = TiledCard(Modifier.padding(horizontal = 12.dp)) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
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

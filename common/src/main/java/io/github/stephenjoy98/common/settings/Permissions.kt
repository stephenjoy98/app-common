package io.github.stephenjoy98.common.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.stephenjoy98.common.haptics.tapped

/**
 * Where a permission stands. Android only says allowed or not; [TURNED_OFF] (allowed once, then taken back) comes
 * from [PermissionMemory], which notes every permission it has seen allowed.
 */
enum class PermissionState(val label: String) {
    ALLOWED("Allowed"),
    NOT_YET("Not allowed yet"),
    TURNED_OFF("Turned off"),
    UNAVAILABLE("Not on this phone"),
}

/**
 * One row of the Permissions page: [key] is the app's own stable name for it (what [PermissionMemory] remembers),
 * [allowed] what Android says now (null: this phone doesn't have it), [onClick] where a tap goes (Android's dialog
 * or its settings page for this permission; null for nothing).
 */
class PermissionItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val allowed: Boolean?,
    val onClick: (() -> Unit)? = null,
)

/**
 * Remembers which permissions were ever allowed (app-common's own preferences "app_common_permissions"), so a
 * permission that's off now can be told apart: never allowed ([PermissionState.NOT_YET]) or taken back
 * ([PermissionState.TURNED_OFF]). It can only know what it saw: a permission taken back before the app first showed
 * it reads "Not allowed yet". Apps can call [note] wherever they check a permission anyway, to see more.
 */
object PermissionMemory {
    private fun prefs(context: Context) = context.getSharedPreferences("app_common_permissions", Context.MODE_PRIVATE)

    /** Records [allowed] for [key] and says where it stands. */
    fun note(context: Context, key: String, allowed: Boolean?): PermissionState {
        val p = prefs(context)
        return when (allowed) {
            null -> PermissionState.UNAVAILABLE
            true -> { if (!p.getBoolean(key, false)) p.edit().putBoolean(key, true).apply(); PermissionState.ALLOWED }
            false -> if (p.getBoolean(key, false)) PermissionState.TURNED_OFF else PermissionState.NOT_YET
        }
    }
}

/** "4 allowed · 1 not yet · 1 turned off", for the Permissions row in Settings. Unavailable ones aren't counted. */
fun permissionSummary(states: Collection<PermissionState>): String = listOfNotNull(
    states.count { it == PermissionState.ALLOWED }.takeIf { it > 0 }?.let { "$it allowed" },
    states.count { it == PermissionState.NOT_YET }.takeIf { it > 0 }?.let { "$it not yet" },
    states.count { it == PermissionState.TURNED_OFF }.takeIf { it > 0 }?.let { "$it turned off" },
).joinToString(" · ").ifEmpty { "Nothing to allow" }

/**
 * A number that goes up each time the screen comes back (from Android's settings, say), so a page can read its
 * permissions again: `val tick = rememberResumeTick(); val items = remember(tick) { … }`.
 */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}

/**
 * A group of permissions in the Permissions page's layout, the same in every app (Location Ticker's page was the model,
 * mockup in docs/design/permissions.png): tiles like [SettingsGroup], each with the name, a grey line saying what
 * it's for, and the state on the right (allowed in the primary colour, turned off in the error colour, not yet and
 * unavailable in grey). Rows with an [PermissionItem.onClick] take a tap.
 */
@Composable
fun PermissionsGroup(title: String?, items: List<PermissionItem>, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    SettingsGroup(title, modifier) {
        for (item in items) tile {
            val state = PermissionMemory.note(context, item.key, item.allowed)
            PermissionRow(item, state)
        }
    }
}

/** One permission inside a tile; [PermissionsGroup] builds these. */
@Composable
fun PermissionRow(item: PermissionItem, state: PermissionState) {
    val click = item.onClick?.takeIf { state != PermissionState.UNAVAILABLE }
    Row(
        Modifier.fillMaxWidth().let { m -> if (click != null) m.clickable(onClick = tapped(onClick = click)) else m }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge)
            Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = tileSubtitleColor())
        }
        Spacer(Modifier.width(12.dp))
        Text(
            state.label,
            style = MaterialTheme.typography.labelLarge,
            color = when (state) {
                PermissionState.ALLOWED -> MaterialTheme.colorScheme.primary
                PermissionState.TURNED_OFF -> MaterialTheme.colorScheme.error
                else -> tileSubtitleColor()
            },
        )
    }
}

/** Opens the app's page in Android's settings, where any permission can be changed or taken back. */
fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** Opens [action] (an Android settings screen), falling back to the app's page if this phone has no such screen. */
fun openSettingsScreen(context: Context, action: String, withPackage: Boolean = false) {
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
        if (withPackage) data = Uri.parse("package:${context.packageName}")
    }
    runCatching { context.startActivity(intent) }.onFailure { openAppSettings(context) }
}

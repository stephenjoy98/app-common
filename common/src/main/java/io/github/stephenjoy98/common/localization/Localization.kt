package io.github.stephenjoy98.common.localization

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.tapped
import io.github.stephenjoy98.common.settings.SettingRow
import io.github.stephenjoy98.common.settings.SettingsGroup
import io.github.stephenjoy98.common.settings.SettingsGroupScope
import io.github.stephenjoy98.common.sharing.SharedSetting
import io.github.stephenjoy98.common.sharing.SharedSettings
import io.github.stephenjoy98.common.ui.WideAlertDialog
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * Settings › Localization, the same in every app (user, 2026-12-29: "just a single toggle for sharing common for all the settings",
 * "move localization just above Updates"). Built and approved in MedicRx.
 */

/** The date in the examples: its day can't be taken for a month. */
private val EXAMPLE = LocalDate.of(2028, 1, 31)

/** What's chosen on the Localization page. Every date people see goes through [Dates]. */
object Localization {
    private const val DATE_FORMAT = "date_format"
    private const val DATE_TRIED = "date_format_tried"
    private const val SHARE_TRIED = "same_in_all_apps_tried"

    private var prefs: SharedPreferences? = null
    /** Whether the date format and the switch were ever used: each is marked as new until then. */
    internal var dateTried by mutableStateOf(true)
        private set
    internal var shareTried by mutableStateOf(true)
        private set

    /**
     * Call once from the Application, with the app's own preferences. [more] are the app's own settings for the page that other apps
     * have too, such as units. The app also needs [io.github.stephenjoy98.common.sharing.SharedSettingsProvider] in its manifest, and
     * [SharedSettings.pull] each time it comes to the front.
     */
    fun init(store: SharedPreferences, vararg more: SharedSetting) {
        prefs = store
        dateTried = store.getBoolean(DATE_TRIED, false)
        shareTried = store.getBoolean(SHARE_TRIED, false)
        Dates.chosenHere = true
        Dates.format = DateFormat.of(store.getString(DATE_FORMAT, null)) ?: DateFormat.ISO
        SharedSettings.init(store, SharedSetting(DATE_FORMAT, { DateFormat.of(it) != null }) { Dates.format = DateFormat.of(it) ?: DateFormat.ISO }, *more)
    }

    fun setDateFormat(f: DateFormat) {
        Dates.format = f
        SharedSettings.choose(DATE_FORMAT, f.pattern)
    }

    internal fun triedDates() { dateTried = true; prefs?.edit()?.putBoolean(DATE_TRIED, true)?.apply() }
    internal fun triedSharing() { shareTried = true; prefs?.edit()?.putBoolean(SHARE_TRIED, true)?.apply() }

    /** "Dates as 2028-01-31", for the Settings page. */
    val summary: String get() = "Dates as ${Dates.show(EXAMPLE)}"

    /** Whether something on the page is new to this person. */
    val new: Boolean get() = !dateTried
}

/**
 * What's on the Localization page: how dates are written, [more] of the app's own (units, a language), and last the one switch
 * for whether my other apps on this phone have the same. Put it in a page that scrolls, titled "Localization".
 */
@Composable
fun LocalizationTiles(appName: String, more: SettingsGroupScope.() -> Unit = {}) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val same by SharedSettings.on.collectAsStateWithLifecycle()
    val others by SharedSettings.neighbours.collectAsStateWithLifecycle()
    val dateNew = !Localization.dateTried
    val shareNew = !Localization.shareTried
    SettingsGroup(null) {
        tile(highlight = dateNew) { SettingRow(R.drawable.ic_event, "Date format", Dates.show(EXAMPLE), onClick = { Localization.triedDates(); choosing = true }, new = dateNew) }
        more()
        tile(highlight = shareNew) {
            SettingRow(
                R.drawable.ic_sync, "Same in all my apps", SharedSettings.summary(appName, same, others), checked = same, new = shareNew,
                onChecked = { Localization.triedSharing(); scope.launch { SharedSettings.setOn(context, it) } },
            )
        }
    }
    if (choosing) WideAlertDialog(
        { choosing = false }, "Date format",
        text = {
            Column(Modifier.selectableGroup()) {
                for (f in DateFormat.entries) Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .selectable(Dates.format == f, role = Role.RadioButton, onClick = tapped(Haptic.SELECT) { Localization.setDateFormat(f); choosing = false }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(Dates.format == f, onClick = null)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(f.show(EXAMPLE), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        if (f == DateFormat.ISO) Text("Year, month, day. The usual one", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirm = { TextButton(onClick = tapped { choosing = false }) { Text("Cancel") } },
    )
}

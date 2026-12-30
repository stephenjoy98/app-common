package io.github.stephenjoy98.common.settings

// Settings as a tree, the same in every app (user, 2026-12-22): one short page of sections, each with a page of its own.
// The order is decided here, not by the apps. First built in Pulse, whose mockup was approved the same day.

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.haptics.IndeterminateHaptics
import io.github.stephenjoy98.common.haptics.tapped
import io.github.stephenjoy98.common.localization.Localization
import io.github.stephenjoy98.common.theme.dynamicColorSupported
import io.github.stephenjoy98.common.ui.ConnectedButtonGroup
import io.github.stephenjoy98.common.winter.LocalSnowRoomMade
import io.github.stephenjoy98.common.winter.snowRoom
import io.github.stephenjoy98.common.winter.winterTile

/** The app's own sections in the middle of a [SettingsTree], in one or more groups. */
class SettingsTreeScope internal constructor() {
    internal val groups = mutableListOf<SettingsGroupScope.() -> Unit>()

    /** Sections that belong together, drawn as one block; fill it with [section]. */
    fun group(sections: SettingsGroupScope.() -> Unit) {
        groups += sections
    }
}

/**
 * A row that opens a section's page, or a page inside that. [summary] says what's in it or how it's set now, [dot]
 * marks something waiting there and [new] a new feature, which also highlights the tile.
 */
fun SettingsGroupScope.section(
    @DrawableRes icon: Int, title: String, summary: String? = null, dot: Boolean = false, new: Boolean = false, onOpen: () -> Unit,
) = tile(highlight = new) { SettingRow(icon, title, summary, onClick = onOpen, dot = dot, new = new, chevron = true) }

/**
 * The first page of Settings: a short list of sections that fits on one screen, in the same order in every app.
 * 1. [account]: an [AccountRow]; all that belongs to the account (backup, devices, signing out) is on its page. Null in
 *    an app without one, which then starts with Look and feel.
 * 2. Look and feel, a page with [lookTiles].
 * 3. The app's own sections, [middle].
 * 4. Localization, with [onLocalization]: a page with `LocalizationTiles` (user, 2026-12-29: "just above Updates").
 * 5. Updates and About, last.
 *
 * Put it in a page that scrolls. The app keeps its own page stack: each callback opens a page, and Back from it returns
 * here. [updateStatus] is a short line such as "Up to date", [updateWaiting] shows a dot for a version to install, and
 * [aboutWaiting] one for something new behind About, such as an unread changelog.
 */
@Composable
fun SettingsTree(
    appName: String, version: String, updateStatus: String, updateWaiting: Boolean,
    onLook: () -> Unit, onUpdates: () -> Unit, onAbout: () -> Unit,
    modifier: Modifier = Modifier,
    account: (@Composable () -> Unit)? = null,
    aboutWaiting: Boolean = false,
    onLocalization: (() -> Unit)? = null,
    middle: SettingsTreeScope.() -> Unit = {},
) {
    val own = SettingsTreeScope().apply(middle).groups
    CompositionLocalProvider(LocalSnowRoomMade provides true) { Column(modifier.snowRoom(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (account != null) SettingsGroup(null) { tile(content = account) }
        SettingsGroup(null) { section(R.drawable.ic_palette, "Look and feel", "Theme, colours, winter", onOpen = onLook) }
        for (group in own) SettingsGroup(null, content = group)
        if (onLocalization != null) SettingsGroup(null) {
            section(R.drawable.ic_language, "Localization", Localization.summary, new = Localization.new, onOpen = onLocalization)
        }
        SettingsGroup(null) {
            section(
                // "Couldn't check for updates: <the network's own words>": the reason is on the Updates page.
                R.drawable.ic_system_update, "Updates", "Version $version · ${updateStatus.substringBefore(": ").replaceFirstChar(Char::lowercase)}",
                dot = updateWaiting, onOpen = onUpdates,
            )
            section(R.drawable.ic_info, "About $appName", "Features, changelog, more apps", dot = aboutWaiting, onOpen = onAbout)
        }
    } }
}

/**
 * The account's row, for [SettingsTree]: a round picture, then the name and what's inside, or, signed out, an offer to
 * sign in. The picture is [picture], else [initial], else a person. While [busy] (signing in) it's a spinner and the row
 * can't be tapped; with [onClick] null it never can.
 */
@Composable
fun AccountRow(
    title: String, summary: String, onClick: (() -> Unit)?,
    picture: ImageBitmap? = null, initial: String? = null, busy: Boolean = false,
) {
    val click = onClick?.takeIf { !busy }
    Row(
        Modifier.fillMaxWidth().then(if (click != null) Modifier.clickable(onClick = tapped(onClick = click)) else Modifier)
            // Less room at the start than a SettingRow has: the picture is larger than an icon.
            .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountPicture(picture, initial, 44.dp, busy)
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = tileSubtitleColor())
        }
        if (click != null) Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = tileSubtitleColor(), modifier = Modifier.size(20.dp))
    }
}

/** The account's round picture, as in [AccountRow], also for the top of the account's own page. */
@Composable
fun AccountPicture(picture: ImageBitmap?, initial: String?, size: Dp, busy: Boolean = false) {
    val c = MaterialTheme.colorScheme
    if (busy) IndeterminateHaptics()
    Box(Modifier.size(size).clip(CircleShape).background(c.secondaryContainer), contentAlignment = Alignment.Center) {
        when {
            busy -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            picture != null -> Image(picture, null, Modifier.fillMaxSize())
            initial != null -> Text(
                initial, color = c.onSecondaryContainer,
                style = if (size > 60.dp) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleMedium,
            )
            else -> Icon(painterResource(R.drawable.ic_person), contentDescription = null, tint = c.onSecondaryContainer)
        }
    }
}

/** Light, dark or as the phone is, in the order the buttons are in every app. */
enum class ThemeOption(internal val label: String) { LIGHT("Light"), DARK("Dark"), SYSTEM("System") }

/**
 * All the tiles of the Look and feel page, the same in every app. Theme, wallpaper colours and expressive are kept by the
 * app; winter by app-common.
 */
fun SettingsGroupScope.lookTiles(
    theme: ThemeOption, onTheme: (ThemeOption) -> Unit,
    wallpaperColours: Boolean, onWallpaperColours: (Boolean) -> Unit,
    expressive: Boolean, onExpressive: (Boolean) -> Unit,
) {
    tile {
        Column(Modifier.padding(16.dp)) {
            Text("Theme", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 12.dp))
            ConnectedButtonGroup(ThemeOption.entries.map { it.label }, theme.ordinal, { onTheme(ThemeOption.entries[it]) })
        }
    }
    tile {
        SettingRow(
            R.drawable.ic_palette, "Colours from wallpaper", if (dynamicColorSupported) null else "Needs Android 12",
            checked = wallpaperColours && dynamicColorSupported, enabled = dynamicColorSupported, onChecked = onWallpaperColours,
        )
    }
    winterTile()
    tile { SettingRow(R.drawable.ic_auto_awesome, "Material expressive", "Rounder shapes and livelier motion", checked = expressive, onChecked = onExpressive) }
}

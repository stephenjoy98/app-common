package io.github.stephenjoy98.common.haptics

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.settings.SettingRow
import io.github.stephenjoy98.common.settings.SettingsGroupScope

/**
 * The Vibration switch, the same in every app's Settings: in a "Feel" group, highlighted with a NEW badge until it's
 * been switched once. `SettingsGroup("Feel") { vibrationTile() }`.
 */
fun SettingsGroupScope.vibrationTile() {
    tile(highlight = !Haptics.tried) { VibrationRow() }
}

/** The Vibration row alone, for a page built with `TiledCard`. */
@Composable
fun VibrationRow() {
    val context = LocalContext.current
    Haptics.init(context) // cheap after the first time
    SettingRow(
        R.drawable.ic_touch_app, "Vibration", "A different buzz for each kind of action: tap, switch, finish, fail…",
        checked = Haptics.enabled, new = !Haptics.tried,
        // SettingRow buzzes before calling this: switching off, that's the last buzz; switching on, it was still
        // off then, so buzz once now to show it works.
        onChecked = { Haptics.setEnabled(context, it); if (it) Haptics.play(context, Haptic.ON) },
    )
}

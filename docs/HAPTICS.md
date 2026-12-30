# Haptics in every app

One engine, `common.haptics`, so the same action feels the same everywhere. The patterns are in `Beats.kt`, how they're played in
`Haptics.kt`, and `BeatsTest` holds them to the rules below. They come from Google's guides:
[Android haptics (Material)](https://m2.material.io/design/platform-guidance/android-haptics.html#usage),
[haptics on Android](https://developer.android.com/develop/ui/views/haptics) and
[haptics design principles](https://developer.android.com/develop/ui/views/haptics/haptics-principles).

## Which one

| What happened | Kind | Feels like |
|---|---|---|
| A button, row, link or tile was tapped | `TAP` | a firm click |
| One of several was picked: tab, chip, segment, radio, a page swiped to | `SELECT` | a softer click |
| A switch or tick went on / off | `ON` / `OFF` | a tick into a click / a click and a softer tick |
| A press was held long enough | `LONG_PRESS` | one heavy thud |
| Saved, copied, backed up, imported | `CONFIRM` | two clicks, the second firmer |
| A question that can't be undone appears | `WARNING` | a slow swell into a click |
| Failed, deleted, reset | `REJECT` | two heavy thuds |
| A milestone, a set finished | `DONE` | a rise into three clicks, each firmer |
| Something downloaded by itself is ready | `READY` | a spin and a click |
| New data arrived in the background | `REFRESHED` | two ticks and a falling end |
| A slider, dial or finger on a graph passed a notch | `STEP` | a tick |
| It came to its end | `EDGE` | a dull knock |
| Something was picked up to drag / let go | `GRAB` / `DROP` | a quick lift / a settling click |
| A sheet slid up into view | `SHEET` | a quick lift that lands |
| Confetti burst | `BURST` | a pop and a patter that dies away |

Helpers: `tapped { }`, `switched { }`, `slid(value, range, notches) { }`, `slidRange(…)`, `rememberNotches(count)`,
`ProgressHaptics(fraction)`, `DownloadHaptics(fraction, done, failed)`, `IndeterminateHaptics()`, `SheetHaptics()`, `Haptics.play(…)` for outcomes, `Haptics.toward(context, done, of)` for one
more of a set.

## The rules

1. **Every touch that does something is felt, once.** Not twice: `SettingRow`, the About parts, the apps list, the dock and
   snackbars buzz by themselves. A row that opens a question that can't be undone: `SettingRow(…, feel = Haptic.WARNING)`, not a
   second buzz in its `onClick`. A sheet is the one exception: the tap is felt, then the sheet coming up.
2. **What comes often is lighter, what matters is stronger.** A slider's notch is the lightest there is; finishing something the
   strongest. Strong all in all (user, 2026-12-29): a tap is already the firmest single click, so more is said with more beats. Give a slider at most about 20 notches.
3. **An outcome plays when it happens**, not when the button was pressed: `TAP` for the press, `CONFIRM` or `REJECT` when the save
   is through. Something animated plays with the first frame of its animation.
4. **Good news rises, bad news is heavy and flat.** Nothing for things people didn't do and don't need to know.
5. **Clear, never buzzy.** Only effects the phone's maker tuned. Where a phone lacks one, its own predefined clicks play in the same
   rhythm; a motor that can only buzz stays silent for the light ones. No made-up waveforms (`createOneShot`, `createWaveform`).
6. **Short.** Under 0.6 s, except `BURST`, which goes along with the confetti.
7. **Every sheet is `AppSheet`**, never a bare `ModalBottomSheet`; one drawn some other way has `SheetHaptics()` in it. **Every
   download is `DownloadHaptics`**, called outside the `if` that shows the bar, so its end is felt too.
8. **The phone's own touch feedback setting is followed**, and there's no switch in the apps.
9. A new kind only for something none of the above says: people learn a few by feel, not many.

## Checking

An emulator can't be felt, but what's played can be read:

    adb shell setprop log.tag.Haptics VERBOSE
    adb logcat -s Haptics

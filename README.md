# app-common

Shared code for every Android app by [@stephenjoy98](https://github.com/stephenjoy98): Toolkit, Mycopi, Location
Ticker (heat-map), Cookbook Recipes, Waypoint, Pulse, MedicRx, Confetti Lab and Package (peek-fork, AGPL-3.0). Change something here and every app picks it up at its next submodule
update, so the apps keep one look.

**Usernames**: `server/` is the small service that gives people one username for all the apps; see [its README](server/README.md).

## What's inside (`common/`, package `io.github.stephenjoy98.common`)

| Package | What | Used as |
|---|---|---|
| `theme` | `AppTheme(dark, dynamicColor, expressive)`: the neutral dark and light schemes, white cards on grey in light themes, Monet "Colours from wallpaper" (Android 12+), "Material expressive" shapes, type and springs. `LocalExpressive`; Material 3 expressive motion: `spatialSpring()` (moves, sizes), `fastSpatialSpring()` (small parts, corners), `effectsSpring()` (colour, fades); `dynamicColorSupported`. `Gradients`: one-colour gradients from few to many (Teal, Blue, Green, Orange, Red, Purple), for the dark and the light theme. | Each app's own `XTheme` reads its prefs and calls `AppTheme`. |
| `settings` | `SettingsGroup(title) { tile(highlight) { SettingRow(…, new = true) } }`: Gmail-style tiles (own tile per row, 2 dp gaps, 24/16 dp outer corners, 4 dp inner). `TiledCard` + `TileGap()` for block-built pages. `NewBadge`, `LocalTileHighlighted`. | Every Settings page. |
| `settings` (tree) | **Settings as a tree**: `SettingsTree(appName, version, updateStatus, updateWaiting, onLook, onUpdates, onAbout, account = { AccountRow(…) }) { group { section(icon, title, summary) { open(…) } } }`: one short page of sections, each opening a page of its own. The order is fixed here: account (left out in an app without one), Look and feel, the app's own groups, Updates and About. `lookTiles(…)` is the whole Look and feel page; `SignedInRow` and `SignInRow` for an app with a Google account; call `forgetAccountPicture` when signing out. | The first page of Settings, in every app. |
| `settings` (account and backup) | **The account's page and Backup**, the same in every app with a Google account ([mockup](docs/design/account-and-backup.png)): `AccountPage(…)` (picture, name, email, the app's own rows, Backup, Sign out) and `BackupPage(…)` (last backup, Back up now, Restore…, automatic, frequency, the app's own `BackupSwitch`es, storage on the phone and in the cloud). `rememberBackupWork(snackbar)` runs one thing at a time, with a spinner, a buzz and a message at the end; `PhoneStorage.measure(…)` says what the app takes. Firebase stays in the app. | Location Ticker, Waypoint, Cookbook Recipes, Pulse. |
| `drive` | **A backup in the person's own Google Drive** ([mockup](docs/design/google-drive-backup.png)): `DriveFolder` (the app's hidden folder there: list, read, write with a check, delete, room left; no Google library needed, the app hands it an access token), `DriveBackup` (where somebody's backup is, the move from Firestore, why backups have stopped; the move by itself once Google allows it, and `AskDriveAfterSignIn`). `BackupPage(drive = DrivePart(…))` shows it all. |
| `about` | `AboutCard`, `LinkRow`, `FeaturesCard`, `FeatureRow`, `CreditsCard`/`Credit`, `MadeWith`, `ClaudeMark`, `GITHUB_USER`. | Each app's About page arranges them with its own text. |
| `apps` | `AppCatalog` (the list of apps below: bundled copy, then the newest from GitHub; installs with PackageInstaller), `AppsSection`, `CatalogInstallReceiver`. | "My apps" / "More apps" on About. |
| `assets/apps` | **The list of apps** itself: `apps.json` + `icons/<id>.png`. | Bundled in every APK and read live from GitHub. |
| `haptics` | **The haptics engine**: `Haptic` (TAP, SELECT, ON, OFF, LONG_PRESS, CONFIRM, WARNING, REJECT, DONE, READY, REFRESHED, STEP, EDGE, GRAB, DROP, SHEET, BURST, each with a pattern of its own, at firm strengths), `Haptics.play(h)` (outcomes, from anywhere, e.g. `Haptics.play(Haptic.CONFIRM)` after a save), `rememberHaptic()`, `tapped { }`, `switched { }`, `haptic.switch(…)`, `slid(value, range) { }` and `slidRange(…)` for sliders, `rememberNotches()` for other drags, `Haptics.toward(…)` for one more of a set, `ProgressHaptics(fraction)` and `IndeterminateHaptics()` for progress indicators. There's no switch for it: it follows the phone's own touch feedback setting. Played with [multihaptic](https://github.com/xfqwdsj/multihaptic): the phone's tuned primitives where it has them, its own predefined clicks elsewhere, never a buzz. Which one when: [docs/HAPTICS.md](docs/HAPTICS.md). `SettingRow`, the About parts, the apps list and snackbars already buzz. | Every app: wrap its own clicks and actions. |
| `settings` (permissions) | **The Permissions page**, the same in every app ([mockup](docs/design/permissions.png), Location Ticker's page was the model): `PermissionsGroup(title, listOf(PermissionItem(key, title, whatItsFor, allowed, onClick)))` draws tiles with the state on the right: Allowed, Not allowed yet, Turned off (allowed once, then taken back: `PermissionMemory` notes what it has seen allowed) or Not on this phone. `permissionSummary(states)` for the Settings row, `rememberResumeTick()` to read them again after Android's settings, `openAppSettings` / `openSettingsScreen`. Requesting stays in the app. | Toolkit; Location Ticker's own page came first. |
| `winter` | **The winter theme**: `ProvideSnow { }` (`AppTheme` has it, so every app does; provides `LocalSnow` from the Winter setting, `Snow`, kept in app-common's own preferences and on by itself from December to February), `winterTile()` / `WinterRow()` (part of `lookTiles`), `Snowfall(falling)` (falling snow over its area, towards whichever side of the phone is down (accelerometer, no permission), big flakes faster, takes no touches; put it over the app; fades with `falling = false`, still with Android's animations off) and `Modifier.snowCap(corner, seed, top)` (snow on a card's top edge that piles up from the flakes landing on it, its own shape per card, and lets go when the phone is tilted past 60°: part slides off whichever end is down, part falls over the card, and both turn when the phone does; put before the card's clip; `top` moves it down to a chip drawn inside its 48 dp touch area). `Modifier.snowRoom()` leaves room for it above the first card of a page that scrolls, which would cut it off; `SettingsTree` and a `SettingsGroup` without a title do that themselves. How snow behaves is in `SnowPile.kt`, without Android, and has unit tests. `Snow.set(context, on)` for a button of the app's own. `SettingsGroup`'s first tile, `TiledCard` and `AboutCard` cap themselves. An app only has to put `Snowfall()` over its pages, and `snowCap` on cards it draws itself. | Every app. |
| `changelog` | **The changelog and What's new**: `Changelog.load(context)` reads the app's bundled CHANGELOG.md (Keep a Changelog), `Changelog.whatsNew(all, lastSeen, current)`, `Changelog.short(note)`, `Release`, `SemVer`, `ReleaseNotes(release)` (one version in full) and `WhatsNewSheet(releases, onDismiss)`: after an update, each change in a few words with an icon per section, newest version first, six at most and then "and N more"; "All the notes" shows them in full in the same sheet. | Every app. |
| `changelog` (update notes) | **A new version's notes**: `UpdateNotes(markdown, maxHeight = 240.dp)`, a box a little lighter than the card it's on, with headings, bullets and bold from the GitHub release. Longer notes scroll inside it with a scrollbar that's always there; dragging them moves only them, not the page's title or the sheet. | Every app: the Updates page and the update sheet. |
| `ui` (dock) | **The dock**: `AppDock(home, settings, selected, onSelect, middle = …, actions = { DockButton(…) })`: the floating pill every app shares, its home tab always first (left) and Settings always last (right), the app's own tabs between and its own round buttons beside it; 88 dp per tab, less when they don't all fit (five tabs, a narrow screen), M3 expressive springs, haptics, snow. `DockTab(label, icon, badge)`, `LocalDockInset` / `dockInset()` (room to leave under pages), `dockColor()`. | Every app's main screen. |
| `ui` (text boxes) | `AppTextField(value, onValueChange, label = …, hint = …, note = …, problem = …)`: **every text box**: an outline with the label in it, and a background (the cards' colour on a page, the next shade in dialogs and sheets). `SearchField(query, onQuery, hint)`: **every search bar**: a filled pill without an outline, as in Waypoint. `fieldColors()`, `fieldColor()` and `FieldShape` for a box that needs more. | Forms, dialogs, searches. |
| `ui` | `SwipeSnackbarHost`: snackbars you can swipe away. `ConnectedButtonGroup(labels, selected, onSelect)`: Material 3 expressive's connected button group for one choice (separate buttons, 2 dp gaps, the chosen one filled and fully round; `icons` gives labels their own icon in place of the tick). `PredictiveBackPages(current, previous, canGoBack, backwards, onBack) { page -> }`: the app's page stack with M3 expressive motion and predictive back (the page stays solid, shrinks, rounds and leans with the finger over the darkened page it goes back to; a tap right after Back reaches the page shown). `WavyCircularProgress(progress)`: M3 expressive's wavy circular progress ring (a sine wave that travels round the filled arc and flattens at 0% and 100%, track with gaps; animated with `effectsSpring`); pair it with `ProgressHaptics`. | Snackbars; every single choice that was a segmented button row (Theme: Light · Dark · System, backup frequency…); every app's page stack (`MainActivity`); big progress rings (Toolkit's Video splitter). |
| `names` | **One username for every app**: `Usernames(context, app) { token }` asks the service in `server/` (`name`, `refresh`, `take`, `delete`, `put(item, on)`, `mine`); `usernameSection` for the account's page, `UsernameFormPage` to make or change it, `UsernameContent` for its own page, `ShareAs` (Anonymous or @name) wherever something is shared. Say there what the name gives away, start with anonymous, and call `forget()` on signing out. | MedicRx (0.5.0); the other apps with a sign-in next. |
| `localization`, `sharing` | **Settings › Localization**: `Localization.init(prefs)` in the Application, `LocalizationTiles(appName) { more }` on the page, `onLocalization` in `SettingsTree`, `Dates.show(date)` for **every date people see**. "Same in all my apps" shares the choices between the apps on one phone, without an account: `SharedSettingsProvider` in the app's manifest (see its KDoc) and `SharedSettings.pull(context)` when the app comes to the front. | Settings, every date. |
| `ui` (sheets) | `AppSheet(onDismissRequest, sheetState = …) { }`: **every sheet from the bottom**: Material's, felt when it comes up. | Every `ModalBottomSheet`. |
| `ui` (basics) | `MaterialIcon(res, description, tint)`, `TipIconButton(icon, label, onClick, kind = Haptic.TAP)` (a tooltip on a long press; `kind` for a button with a feel of its own), `WideAlertDialog(onDismiss, title, confirm, dismiss, text, icon)` (every pop-up is wide), `EmptyState(icon, title, body) { action }`, `BackButton(onBack)`, `PageScaffold(title, onBack, snackbar, navIcon, actions) { padding -> }` (a page with a large collapsing title), `SectionHeader(text)`. Every app had its own copy in `ui/Common.kt`; an app's own copy keeps winning until it's deleted, so they never clash. | Toolkit (1.4.1, the first four), Confetti Lab (1.6.1, all); the other apps when they switch. |
| `ui` (colours) | `ColourChoice(colours, colour, own, onColour, onOwn)`: circles to choose a colour from, the last for any other; `ColourMixer(start, onChange)`: that other one, from a box, a hue bar or its code. | Where people choose a colour. |
| `crop` | `PictureCropSheet(picture, onDismiss, onUse, onDone, shape, longSide, words, source, mayShrink, background, worked, shapes, onShape)`: a sheet to fit a picture in a frame by pinching and dragging, with lines at the thirds and dashed ones through the middle, where the picture snaps and the line turns green. `CropShape.Square`, `CropShape.Circle` (the result is the full square around it) or `CropShape.Rectangle(4f, 3f)`, any ratio. `shapes` with `onShape` lets people choose the frame in the sheet. `mayShrink = false` keeps the frame covered. `onUse` gets the bitmap on a background thread, never enlarged; reading and saving files is the app's, and `worked = { false }` after a save that failed plays the failed buzz. | Pictures of medicines (MedicRx); contact pictures (Mycopi); next, with a choice of frames, pictures for other apps (Toolkit). |
| `pictures` | **Giving something a picture**, from MedicRx: `PictureSheet(title, onDismiss, onUse, onDone, line, onSearch, searchOff, photoNote, more, onRemove, shape, …)`: take a photo, find one on Google Images, choose one of the phone's, the app's own rows, remove it; then it's fitted with `crop`. `FindPicturePage(query, onBack, onUse, onDone, editable, …)`: Google Images in the app, press and hold a picture; without a `query` the person types one. `ImageSearchPage(query, onBack, onPicked)` is the same without the frame: it gives the picture and its site (`ImageSearch.api` for smoke tests, which must not use Google). `rememberPhotos()` for the camera and photo picker alone, `uprightPicture(maxSide) { stream }` to read one. The camera permission is asked for only in apps that name it. | Wherever a person adds a picture. An app with `FindPicturePage` says in its privacy text what Google gets. |
| `res/drawable` | Every Material icon the apps use, all from the **Round** set (filled, rounded corners), as `ic_<name>.xml`. | `R.drawable.ic_<name>` from app code. |

The library manifest adds INTERNET, REQUEST_INSTALL_PACKAGES, VIBRATE, the launcher-apps `<queries>` and the receiver,
so apps don't repeat them.

## Using it in an app

The library is a git submodule, built from source with the app (no package registry, no extra step in CI):

```sh
git submodule add https://github.com/stephenjoy98/app-common.git app-common
```

`settings.gradle.kts`:

```kotlin
include(":common")
project(":common").projectDir = file("app-common/common")
```

Root `build.gradle.kts`: add `id("com.android.library") version "8.13.0" apply false` beside the app plugin.
`app/build.gradle.kts`: `implementation(project(":common"))`. `gradle.properties`: `android.nonTransitiveRClass=false`,
so the app's `R.drawable.ic_*` includes the library's icons. CI: `actions/checkout` with `submodules: recursive`
(this repo is public, so no token is needed). Dependabot's `gitsubmodule` ecosystem opens a PR when this repo moves.

Clone an app with `git clone --recurse-submodules`, or run `git submodule update --init` after cloning.

## The apps list

Every app shows the owner's apps at the bottom of its About page: installed ones under **My apps** (tap to open), the
others under **More apps** (tap for what it does, its GitHub releases, and Install).

| App | What it does | Releases |
| --- | --- | --- |
| <img src="common/src/main/assets/apps/icons/location-ticker.png" width="48"> Location Ticker | A heatmap of everywhere you've been | [heat-map](https://github.com/stephenjoy98/heat-map/releases) |
| <img src="common/src/main/assets/apps/icons/mycopi.png" width="48"> Mycopi | Pictures for contacts without one | [mycopi](https://github.com/stephenjoy98/mycopi/releases) |
| <img src="common/src/main/assets/apps/icons/toolkit.png" width="48"> Toolkit | Small, private tools for your phone | [toolkit](https://github.com/stephenjoy98/toolkit/releases) |
| <img src="common/src/main/assets/apps/icons/waypoint.png" width="48"> Waypoint | Track what you've found in your games | [waypoint](https://github.com/stephenjoy98/waypoint/releases) |
| <img src="common/src/main/assets/apps/icons/pulse.png" width="48"> Pulse | Your taps and swipes, as a heatmap | [pulse](https://github.com/stephenjoy98/pulse/releases) |

The list is `common/src/main/assets/apps/apps.json`. Each app ships the copy it was built with, so the list shows
offline from the first open, and fetches the newest from
`https://raw.githubusercontent.com/stephenjoy98/app-common/main/common/src/main/assets/apps/apps.json` when About
opens, so an app added here appears in builds that are already installed (and one taken out disappears).
Icons are checked at the same time and replaced as soon as they change here (`IconFile`). Builds from before
2026-12-27 check them once a week.

**Cookbook Recipes isn't listed**: it's still work in progress. Its entry and icon are in git, in the commit before
2026-12-27's.

**Adding an app:** add an entry to `apps.json`, a 256×256 PNG to `icons/` (full-bleed square, the app's adaptive icon
cropped to its 66 dp safe zone; the apps round the corners) and a row to the table above, then push `main`. Fields:

- `id`: short unique name; `name`; `package`: the Android application id (used to tell whether it's installed).
- `summary`: one line; `description`: a short paragraph for the details sheet.
- `icon`: path relative to `apps.json`.
- `repo`: `owner/name` on GitHub; Install takes the newest stable release (`releases/latest`) and downloads the asset
  whose name matches the regular expression `apk`.

Keep `"version": 1` unless the format changes in a way older apps can't read; apps ignore fields they don't know.
Versions released before 2026-12-13's move read the old list in `stephenjoy98/apps`, which is frozen with the
first four apps, Cookbook Recipes among them.

## Changing it

Shared changes go through one chat, which also tells the apps when to update: [docs/ROLLOUT.md](docs/ROLLOUT.md).
`python3 -I tools/app_versions.py` shows every app's version and how far behind app-common it is.

1. Edit here, build: `./gradlew :common:assembleRelease :common:lintRelease :common:testReleaseUnitTest` (needs the Android SDK in
   `local.properties`).
2. Push to `main`.
3. In each app: `git submodule update --remote app-common`, build, bump the app's version with a CHANGELOG entry
   if people will see the change, commit. (Or merge Dependabot's PR.)

Keep the API stable: renaming or removing something breaks every app at its next update. Add a parameter with a
default instead. A new icon: `python3 -I tools/make_icons.py <package/round> common/src/main/res/drawable NAME`
(from `npm pack @material-design-icons/svg`). UI changes still follow the house rule: mockup first, approved
before code.

## Licence

GPL-3.0-or-later (see LICENSE and NOTICE). Material icons Apache-2.0; JoyPixels flag under the JoyPixels Free
License with attribution (THIRD_PARTY_NOTICES.md).

## Fast CI

How every app splits its GitHub Actions work into parallel jobs (build, unit tests, emulator suites) and keeps it quick (cached emulator snapshot, Gradle caches, docs-only pushes skip the emulator): [docs/CI.md](docs/CI.md).

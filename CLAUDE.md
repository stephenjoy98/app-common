# CLAUDE.md — app-common

Working notes for Claude. Shared library for every Android app by @stephenjoy98 (Toolkit, Mycopi, heat-map,
Cookbook Recipes (paused), Waypoint, Pulse, MedicRx, Confetti Lab, Package), created 2026-12-13 at the user's request ("create app-common and move everything there") so one
change reaches every app. README.md explains the contents and how apps include it.

- Repo `stephenjoy98/app-common`, **public** (apps' CI checks it out as a submodule without a token), work on `main`.
  Commit trailers from the session's system reminder; no model names in commits or code. GPL-3.0-or-later.
- Toolchain = the apps': AGP 8.13.0, Kotlin 2.2.21, compileSdk 36, minSdk 26, Compose BOM 2025.09.01. Module `common`,
  namespace `io.github.stephenjoy98.common`.
- Apps include `:common` from `app-common/common` (submodule) and set `android.nonTransitiveRClass=false` so app code
  keeps writing `R.drawable.ic_*`. Library code uses `io.github.stephenjoy98.common.R`.
- Rules that live here now (also in each app's CLAUDE.md): neutral theme + "Colours from wallpaper" + "Material
  expressive" (`theme/AppTheme.kt`); Gmail-style settings tiles (`settings/SettingsGroup.kt`); About parts
  (`about/AboutParts.kt`: link rows, What it does, credits, MadeWith with JoyPixels 🇨🇦 and ClaudeMark); apps list
  (`apps/`; **the list itself is `common/src/main/assets/apps/apps.json` + `icons/`**, moved here from
  stephenjoy98/apps on 2026-12-13 so there's one shared repo: bundled in every APK and read live from GitHub; add a
  new app there with a 256 px icon and a README table row; the old repo is frozen for builds released before the move); icons = Material **Round** only (`tools/make_icons.py`).
- Keep the API stable (defaults for new parameters). After a change: build here, push, then update the submodule in
  each app, build it, bump its version + CHANGELOG if visible. UI changes need an approved mockup first.
- heat-map passes its own orange `lightScheme` to `AppTheme` (its light theme was orange before app-common); every
  other app uses the neutral schemes.
- **Progress in chat (user, 2026-12-24: "Show me the progress bar on every update and how long it will take when CI
  finishes; add this too")**: every progress update to the user, for any app, starts with a bar of 20 blocks (5% each)
  in backticks, which give it a background (user, 2026-12-28), the percentage
  and the time left, e.g. `▰▰▰▰▰▰▰▰▰▰▰▱▱▱▱▱▱▱▱▱` 57% · about 4 min left (done ~8:31 AM), in the time of the
  user's own phone, never UTC (user, 2026-12-28: put `TZ=<their zone>` in front of the script), then one line per job
  (✓ done, … running, ✗ failed). While CI runs, get it from `python3 -I app-common/tools/ci_progress.py <owner/repo>
  <sha or branch>` (time left = the median of recent successful work-branch runs). For local work (a build, a
  feature) estimate the share done yourself and still show the bar.
- **Fast CI in every app (user, 2026-12-24: "break down tests into smaller chunks and run in parallel", "add these to
  app-common as instructions")**: follow [docs/CI.md](docs/CI.md): `build` ‖ `unit-tests` ‖ the emulator smoke test as a
  matrix of suites (one emulator each, `emulator-smoke.sh <apk> <version> <out> <suite>`), one `screenshots` job that
  merges them onto ci-screenshots, `publish` on main after build + unit-tests. Toolkit's workflow (0.10.0) is the model.
  Plus the six speed-ups (user: "Try all six and, if it works, add them too"): cached emulator snapshot, Gradle build
  and configuration caches, debug-only builds on branches, docs-only pushes skip the emulator, newer pushes cancel
  older branch runs, one UI dump per tap. Every app has them since 2026-12-24 (user: "Apply the same CI setup to all
  other apps and all chats in the future"); new apps start this way.
- **Haptics engine (user, 2026-12-15: "Add the haptics engine to app-common and build all apps with the haptics.
  Different type of actions must have different haptic feel to it.")**: `haptics/Haptics.kt`, moved from Waypoint.
  Pick the kind by what an action means: TAP (buttons, rows, links, tiles), SELECT (tabs, chips, segments, radios),
  ON/OFF (switches, ticks; OFF is two ticks, the second softer, since a low tick wasn't felt), LONG_PRESS, CONFIRM (saved, backed up, imported), WARNING (a "can't be undone" dialog
  appears), REJECT (failed, deleted, reset), DONE (a milestone). multihaptic 0.2.2 (MIT) plays them with fallbacks.
  `SettingRow`, `LinkRow`, `FeaturesCard`, `CreditsCard`, `MadeWith` and the apps list buzz by themselves, so apps
  must not wrap those clicks again. **No Vibration switch** (user, 2026-12-23: "Remove the vibration
  buttons"): the apps always buzz, unless the phone's own touch feedback is off.
- **Haptics by Google's guides (user, 2026-12-28: "it is missing in some places in some apps. Follow these guidelines to design
  better haptic engine"; "Duolingo has the best haptic experience of any app I have ever used")**: the rules and which kind when
  are in [docs/HAPTICS.md](docs/HAPTICS.md); read it before adding a control. New: `STEP`/`EDGE` for drags (`slid`, `slidRange`,
  `rememberNotches`), `GRAB`/`DROP`, `BURST` for confetti, `Haptics.toward` for a set filling up; `CONFIRM` and `DONE` rise.
  Every slider gets `slid`. Duolingo publishes nothing on its haptics: rising good news and building towards the end of a set
  are our reading of it. Tried in Confetti Lab first.
- **Click handlers are lambdas (2026-12-28, from MedicRx, whose Save button did nothing)**: write `tapped { save() }`, not
  `tapped(onClick = ::save)`. Compose takes two references to one local function as equal and keeps the first, with the values it
  captured then. `tapped` and `switched` now take the latest anyway (`rememberLatest`, `LatestHandlerTest`), but a
  composable given `::save` can still be skipped, and nothing here can mend that.
- **Text boxes have a background (user, 2026-12-28: "without it, the input boxes look boring and weird"; then "Use the A style
  with background … add this input box style as default in app-common; except for the search bar, keep it in the same style
  used by waypoint app")**: `ui/Fields.kt`, mockup in MedicRx `docs/design/filled-fields-mockup.png` (A). `AppTextField` for
  every text box (outline, label in the outline, the cards' colour behind; the next shade in dialogs and sheets, which it
  finds out by itself), never a bare `OutlinedTextField`. `SearchField` for every search bar: Waypoint's filled pill, no
  outline. Every app has `AppTextField`; Waypoint's own search card is the model for `SearchField`.
- **Progress haptics (user, 2026-12-18: "whenever there is a progress bar on screen, provide a haptic feedback. If
  the progress bar is indeterminate provide a ticking feedback")**: next to every progress indicator that shows
  something happening (a download, a backup, an import; not bars that show counts, like "12 of 50 found"), put
  `ProgressHaptics(fraction)` for a determinate one (a tick at each tenth, faint to firm) or `IndeterminateHaptics()`
  for a spinner (a faint tick every 800 ms while it shows). READY when something downloaded by itself is ready and
  its prompt appears (an update); REFRESHED when new data arrived in the background and the page now shows it.
  The apps list does both for app installs.
  `ui/WavyProgress.kt` `WavyCircularProgress(progress)` (2026-12-24, Toolkit's Video splitter): M3 expressive wavy ring;
  material3 1.4.0 has no public one. `ProgressHaptics(fraction, steps = 100)` gives a tick each 1%.
- Build: `./gradlew --no-daemon -q :common:assembleRelease :common:lintRelease` (`local.properties` sdk.dir=/opt/android-sdk).
- **Winter theme (user, 2026-12-20, from a video; Waypoint mockup approved)**: `winter/Snow.kt`. In every app since
  2026-12-23 (user: "add the winter theme in app-common too"): `AppTheme` has `ProvideSnow`, `lookTiles` the switch; an
  app only puts `Snowfall()` over its pages. Flakes are placed from `SnowSky` alone (no per-canvas
  state), so pages drawn at once show the same snow. `snowCap` draws after the content: put it outside the card's clip.
  **2026-12-28 (user: smoother and lower piles, smaller flakes, "snow fall direction change when tilting the phone", past 60°
  "have the snow fall off of the top of the card", "pile up slowly", "procedural generation"; tested in Confetti Lab first, "the
  lightest app")**: `SnowPile.kt` is the behaviour (columns that flakes add to and that slump; `Down` = the tilt), `SnowSky` in
  Snow.kt the one sky per app. Past 60° it lets go: most flows along the card's top to whichever side is down at the time, the rest crumbles off and falls over the card, all of it turning when the phone
  does ("The snow completely flies off horizontally when tilted. Have some of it slide and some of it fall similar to the
  claude app", "Sort of like fluid motion"); held upright halfway, what's left stays.
  No snow left = nothing drawn (`covered()`), or its blue underside stays as a line in the corners. A page opened later starts with as much snow as has fallen since the app opened or last tipped.
  A page that scrolls cuts off snow on a card at its very top: `snowRoom()`.
- **Foldables and tablets, later (user, 2026-12-22: "we will adapt all these apps to folding phones and tablets sometime
  in the future"; the user has no foldable yet).** Not started, no date. Until then don't make it harder: no locked
  orientation, no sizes taken from one phone's screen, and pages that keep their state when the window changes size. The
  shared parts (window size, two panes, dock or rail) then belong here, so every app gets them.
- **Changelog + short What's new (owner, 2026-12-22: "make the changelog shorter / condensed on the first sheet when
  app update is completed. Add the winter theme, and changes to changelog in app-common")**: `changelog/` holds the
  parser every app had its own copy of (`Changelog`, `Release`, `SemVer`) plus `ReleaseNotes` and `WhatsNewSheet`
  (mockup approved in Waypoint, `docs/design/whats-new-short-mockup.png`). Section icons: Added `ic_add_circle`,
  Fixed `ic_build`, Removed `ic_remove_circle`, else `ic_autorenew`. Apps switch by deleting `data/Changelog.kt` and
  importing `io.github.stephenjoy98.common.changelog.*` (Waypoint 1.19.0 did).
- **Settings as a tree, in every app (user, 2026-12-22: "add this settings layout in app-common later (in a tree
  structure) so that all apps have the settings section in order"; "build the settings tree in app-common next").**
  `settings/SettingsTree.kt`, moved from Pulse (its `docs/design/settings-mockup.png`, approved). One short page of
  sections, each opening its own page, plain grey icons, no headings. Fixed here: the account first as in the Pixel's
  settings (Backup and Devices inside it), "Look and feel" second (`lookTiles`), the app's own sections in the middle,
  Updates and About last. The app keeps its page stack. Then "Build the settings
  tree as you suggested, have the same sequence, settings names and icons" (user, 2026-12-23): the other six apps, as drawn
  in `docs/design/settings-tree-1.png` and `-2.png` (`mock_tree.py`). `settings/AccountParts.kt` has what the account's row
  and page share. A new setting goes inside a section's page, never on the first one.
- **The account's page and Backup, the same in every app (user, 2026-12-23: "Make the accounts page standardized in this
  format and the backup page standardized too", with Pulse's account page and Location Ticker's Backup)**:
  `settings/BackupParts.kt`, mockup `docs/design/account-and-backup.png` (`mock_account.py`), approved. `AccountPage` and
  `BackupPage` hold the layout and the words; the app passes values and does the work. Location Ticker, Waypoint,
  Cookbook Recipes and Pulse use them. The frequencies, the storage colours and Firebase's free 1 GB are fixed there.
- **The dock (owner, 2026-12-22: "Move the dock to app-common ... the home button on the left hand side, the settings
  on the right. Keep these features same and all the apps and rest of the things let the individual apps decide",
  mockup approved in Waypoint `docs/design/dock-everywhere-mockup.png`)**: `ui/AppDock.kt`, from Waypoint's
  FloatingDock. Fixed: home first, Settings last, same pill/springs/haptics/snow, 88 dp tabs that all get narrower when they
  don't fit (user, 2026-12-28: "Shared dock should shrink as we have phones with narrower displays too"; Pulse has five). Each app: the middle
  tabs, round `DockButton`s beside it, and what its pages do. The top bar's gear goes once Settings is in the dock.
- **Saved gradients (user, 2026-12-23: "Use orange and keep these gradients saved")**: `theme/Gradients.kt`, six one-colour
  gradients from few to many, dark and light. Pulse's hourly report is orange, its keyboard teal. Keep the unused ones.
- **Apps list (user, 2026-12-27)**: "Remove recipe book from app-list as it is still work in progress": don't list Cookbook
  Recipes again until the user says so. "fix app icons from my apps list as it doesn't update the icons once it has been
  changed": icons were kept for a week; now `IconFile` asks GitHub with the ETag whenever About opens. When an app's
  launcher icon changes, change `icons/<id>.png` here too.
- **Update notes (user, 2026-12-28: "The changelog in the update card is hard to scroll through and is not easily identifiable as
  scrollable. Add a background and a scrollbar to it", then "Make the card a bit lighter")**: `changelog/UpdateNotes.kt`, mockup
  `docs/design/update-notes.png`, approved, tried in Confetti Lab 1.5.0 first. In the other apps replace both `Text(notesText(release), …)`
  (Updates page and update sheet; heat-map has `UpdatesSection` and `UpdateSheet`) with it and drop `notesText`.
- **Basics (2026-12-28, Toolkit chat: "build the rest")**: `ui/Basics.kt` = `MaterialIcon`, `TipIconButton`, `WideAlertDialog`,
  `EmptyState`, which every app copied into its `ui/Common.kt`. An app's copy in its own package wins over a `*` import, so
  nothing breaks before it switches; switch by deleting the copy and importing `io.github.stephenjoy98.common.ui.*`. Toolkit
  1.4.1 did. Same look as before, so no mockup. 2026-12-29, asked for by the apps' chats: `TipIconButton(kind = …)`,
  `WideAlertDialog(icon = …)`, and `BackButton`, `PageScaffold` and `SectionHeader`, which were word for word the same in seven apps.
- **One leader (owner, 2026-12-29: "All communications between other chat should go through you as you will be responsible for handling
  communication, version tracking, and keeping all the other apps updated and insync with app-common repo. All changes to app-common
  repo should go through this chat. Once, a feature is added and tested, you will instruct other chats to work on their respective
  apps")**: the chat named "app-common" is the leader; how it works is in [docs/ROLLOUT.md](docs/ROLLOUT.md). An app's chat never pushes
  or merges here: it asks the leader. Versions: `python3 -I tools/app_versions.py`.
- **Picture picker (user, 2026-12-29: "once approved, move it to app-common"; "Picture picker works as intended")**: `crop/`, built and approved
  in MedicRx (mockups there: `docs/design/center-lines-mockup.png`, `crop-shapes-mockup.png`). Square, circle, rectangle of any ratio.
  2026-12-31: `shapes`/`onShape` = a choice of frames in the sheet, for Toolkit's picker for other apps (mockup approved in Toolkit's chat).
- **Pictures and colours (user in MedicRx's chat, 2026-12-31: "Keep the drawn icons for yourself but share the rest")**: `pictures/` (picture menu, camera,
  photo picker, Google Images) and `ui/ColourMixer.kt`, from MedicRx with its look (its `docs/design/product-picture-mockup.png`, approved 2026-12-28). app-common's
  manifest has the FileProvider for the camera (`PhotoProvider`) but never the CAMERA permission: every app would get it. Mycopi has its own Find online, which
  `FindPicturePage(editable = true)` can replace.
- **Swiping back (mockup approved in MedicRx, `docs/design/predictive-back-mockup.png`, 2026-12-29)**: `PredictiveBackPages` keeps the
  page solid under the finger, smaller, with the page behind darkened; a tap right after Back reaches the page shown at once. Written
  and tested in MedicRx, with `PredictiveBackPagesTest` (Robolectric) here. A page with a map or camera (SurfaceView) that is left is gone
  at once instead of fading.
- **Stronger haptics, sheets and downloads (user, 2026-12-29: "make the vibrations stronger … missed vibrations when there is a
  progress bar in the update sheet, no vibration when any sheet pulls up to view")**: patterns in `Beats.kt` a step up; `AppSheet` in
  place of every `ModalBottomSheet`; `DownloadHaptics` for updates (every step of a quick download, a tick while it connects, READY or
  REJECT at the end). `ProgressHaptics` goes in 20 steps now, not 10. Tried in Confetti Lab first.
- **Sort arrows (user, 2026-12-29, in MedicRx's chat: "Atoz gets a down arrow and ztoa gets an up")**: in a sort list the arrow points down for an
  order's usual way (A to Z, soonest first, newest first) and up when it's reversed. The same in any app that gets one.
- **Localization (user, 2026-12-29, in MedicRx: "Show YYYY-MM-DD by default", "just a single toggle for sharing common for all the settings",
  "once approved and tested, move it to app-common"; then "Localization … work[s] as intended, move localization just above Updates")**:
  `localization/` and `sharing/`, from MedicRx, with the keys it stored under. Languages and units belong on this page too, once there are
  any. Only harmless choices may be shared: any app on the phone can read them.
- **Usernames (user, 2026-12-28: "once a username is created, it can be used across all our other apps"; then "Setup the cloudflare
  service")**: `server/`, a Worker `app-usernames` with D1, live at https://app-usernames.stephenjoy98.workers.dev; its README has the
  requests and rules. `PROJECTS` (the apps' Firebase project ids) and `PEPPER` are Worker secrets, never in the repo; never set `PEPPER`
  again. Deploy as Toolkit's (`CLOUDFLARE_API_TOKEN=proxy-injected CLOUDFLARE_ACCOUNT_ID=… npm run deploy`). Never let a smoke test write
  to it. The client and the pages are in `names/` (`Usernames`, `usernameSection`, `UsernameFormPage`, `UsernameContent`, `ShareAs`), MedicRx 0.5.0
  first (mockup there, `docs/design/username-mockup.png`, approved). An app gives it a Firebase ID token and forgets the name on signing out.
  **No lookups (user, 2026-12-31)**: whose names are on an item can't be asked at all; MedicRx shows only how many people checked a product, and in
  MedicRx a name on a product tells somebody's medicines. Who shared what is still kept, for the user's idea of 2026-12-30: "we can later credit the
  users for contributions, sort of like top contributors". That shows only counts, never which items, and only people who chose to be on it.
  Sharing starts as Anonymous.
- **Backups in the person's own Google Drive (user, 2027-01-02: "any way to switch users from using firestore and use their own google storage?",
  then "Yes, build it and try it in Waypoint first")**: `drive/`, mockup `docs/design/google-drive-backup.png` (`mock_drive.py`), approved. Drive's
  hidden app folder (scope `drive.appdata`, not sensitive, no review); sign-in, friends, shared routes and product details stay in Firebase, as
  that folder can't be shared. The old backup stays until its owner deletes it; older versions of an app only know that one. Each app's Google Cloud
  project needs the Drive API switched on and the scope added first, or nobody new can back up. Google may delete the folder when access is removed.
  The token comes from the app (`AuthorizationClient`), so app-common still has no Google library. Tests: `FakeDrive`.
  Works on the user's phone in Waypoint 1.24.0 (2027-01-02). "Isn't set up for this app yet" right after switching the API on: wait a few minutes.
  **The switch is automatic (user in Waypoint's chat, 2027-01-02: "Can you make this switch automatic without user input?")**: Google's one question comes right after
  signing in and can't be skipped; the move then goes by itself (`signedIn`, `AskDriveAfterSignIn`, `afterAllowed`, `mayMoveQuietly`). Waypoint 1.25.0 has its own copy of this.
- **Cookbook Recipes is paused (user, 2027-01-02: "Pause development on cookbook recipes and archive the chat")**: leave it out of roll-outs until the
  user says so; `tools/app_versions.py` still lists it, and being behind is fine.
- **The status icons follow the app's theme (2027-01-02, found by Package's chat)**: `AppTheme` sets their colour; with Dark in the app on a light phone they
  were black on black in seven apps. It never calls `enableEdgeToEdge` again: that takes the keyboard from a page that just asked for it.

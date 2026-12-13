# app-common

Shared code for every Android app by [@stephenjoy98](https://github.com/stephenjoy98): Toolkit, Mycopi, Location
Ticker (heat-map) and Cookbook Recipes. Change something here and every app picks it up at its next submodule
update, so the apps keep one look.

## What's inside (`common/`, package `io.github.stephenjoy98.common`)

| Package | What | Used as |
|---|---|---|
| `theme` | `AppTheme(dark, dynamicColor, expressive)`: the neutral dark and light schemes, white cards on grey in light themes, Monet "Colours from wallpaper" (Android 12+), "Material expressive" shapes, type and springs. `LocalExpressive`, `spatialSpring()`, `dynamicColorSupported`. | Each app's own `XTheme` reads its prefs and calls `AppTheme`. |
| `settings` | `SettingsGroup(title) { tile(highlight) { SettingRow(…, new = true) } }`: Gmail-style tiles (own tile per row, 2 dp gaps, 24/16 dp outer corners, 4 dp inner). `TiledCard` + `TileGap()` for block-built pages. `NewBadge`, `LocalTileHighlighted`. | Every Settings page. |
| `about` | `AboutCard`, `LinkRow`, `FeaturesCard`, `FeatureRow`, `CreditsCard`/`Credit`, `MadeWith`, `ClaudeMark`, `GITHUB_USER`. | Each app's About page arranges them with its own text. |
| `apps` | `AppCatalog` (reads [stephenjoy98/apps](https://github.com/stephenjoy98/apps) `apps.json` + icons, installs with PackageInstaller), `AppsSection`, `CatalogInstallReceiver`. | "My apps" / "More apps" on About. |
| `ui` | `SwipeSnackbarHost`: snackbars you can swipe away. | Wherever an app shows snackbars. |
| `res/drawable` | Every Material icon the apps use, all from the **Round** set (filled, rounded corners), as `ic_<name>.xml`. | `R.drawable.ic_<name>` from app code. |

The library manifest adds INTERNET, REQUEST_INSTALL_PACKAGES, the launcher-apps `<queries>` and the receiver,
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

## Changing it

1. Edit here, build: `./gradlew :common:assembleRelease :common:lintRelease` (needs the Android SDK in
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

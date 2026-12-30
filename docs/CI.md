# Fast CI for the apps

Every app (Location Ticker, Mycopi, Toolkit, Cookbook Recipes, Waypoint, Pulse…) builds, tests and smoke-tests itself
on GitHub Actions. To keep a push-to-result loop short, split the work into jobs that run **at the same time**,
not one after another. Toolkit's `.github/workflows/android.yml` (0.10.0) is the model: copy it and rename.

## The layout

```
push ─┬─ build        assembleDebug (+ assembleRelease on main), uploads the APKs ~2 min
      ├─ unit-tests   testDebugUnitTest (own Gradle run, beside build)          ~2 min
      │
      ├─ emulator (suite A) ┐  each needs: build, one emulator per suite,
      ├─ emulator (suite B) ├─ matrix with fail-fast: false                     ~as long as the slowest suite
      ├─ emulator (suite C) ┘
      │
      ├─ screenshots  needs: emulator, if: always(); merges every suite's       ~20 s
      │               results into one commit on ci-screenshots
      ├─ emulator     needs: emulator suites; the one check main's rule asks for
      └─ publish      main only, needs: build + unit-tests; beta or stable release
```

Rules:

1. **Unit tests never run inside the build job.** They get their own job so they add no time. `publish` waits for
   both, so a red test still stops a release.
2. **The emulator smoke test is cut into suites**, each a bash function in `tools/emulator-smoke.sh`, picked by a
   4th argument: `tools/emulator-smoke.sh <apk> <version> <out dir> <suite>` (`all` runs every suite, for local
   use). Each suite installs the APK itself and starts from the home screen (`open_home`), so it never depends on
   another suite having run. Data a suite needs (shared links, a test video, preset prefs) is set up inside it.
3. **Balance the suites**: an emulator takes ~2 min to boot, so a suite shorter than ~2 min isn't worth its own job;
   aim for 3–5 min each. When a suite grows past ~6 min, split it. A new tool or screen gets taps in the suite it
   belongs to, or a new suite added to the matrix.
4. **Screenshot names never clash between suites** (number ranges per suite, e.g. links 00–16, app 17–29 and 90–99,
   video 30–49), so the `screenshots` job can copy every PNG into one folder. It joins the suites' `steps.txt` with a
   `===== suite =====` header each and renames `logcat.txt`, `crash.txt`, `run.mp4` to `<name>-<suite>.<ext>`.
5. **Only one job pushes ci-screenshots** (the `screenshots` job), so parallel suites don't force-push over each other.
6. **The emulator runs on work branches only** (`if: github.ref != 'refs/heads/main'`): a merge to main brings code
   its pull request already checked, so main only builds, tests and publishes.
7. A flaky emulator download gets one second try inside the same job (`continue-on-error` + a step that runs on
   failure). Never more, and never skip a suite to get green.
   Keep the first try's output (`emulator-output/first-try`) instead of deleting it, or a failure that goes away can't be explained
   (Pulse, 2026-12-29).
8. `adb logcat -G 16M` before `adb logcat -c`: the emulator's log is small and drops its oldest lines, so what an app logged early in a long
   suite (the haptics it played) looks missing. It happened to Location Ticker 2.86.2.
9. **A look at the screen that failed leaves the old one.** When `uiautomator dump` fails, the `ui.xml` before it is still there: delete it
   before each look, and look again if there's none. On a busy emulator Android also finishes a swipe back well after `input swipe`
   returns; logcat says when (`ShellBackPreview: finishBackNavigation`).
10. **Pictures go with the last code change, not after it.** A docs-only push cancels the emulator run before it and then skips the
   emulator, so nothing has been tested (Pulse, 2026-12-30).

## Six more speed-ups (tried on Toolkit, 2026-12-24; in every app since)

8. **A cached emulator snapshot.** `actions/cache` keeps `~/.android/avd/*` and `~/.android/adb*` under a key like
   `avd-34-google_apis-x86_64-pixel_6-v1` (per API level when the matrix has several). On a cache miss one step boots
   the emulator with `force-avd-creation: false`, `disable-animations: false` and `script: echo` to save it; the
   test steps then use `force-avd-creation: false` and `-no-snapshot-save`, so every suite resumes the same booted
   emulator in seconds. Bump the key's last part to make a fresh one. Give the snapshot step `timeout-minutes: 10` and
   `continue-on-error: true`: an Android 16 emulator once hung there for 25 minutes; the test step then boots cold. Toolkit's video suite: 18 min cold → under 5.
   A suite now starts on a **fresh install**: make anything the app would have made first (e.g. `run-as <pkg> mkdir -p
   files` before copying a test file in; skipping that once sent the video suite to an empty picker).
9. **Gradle caches** in `gradle.properties`: `org.gradle.caching=true`, `org.gradle.configuration-cache=true`,
   `org.gradle.parallel=true` (Toolkit's clean rebuild 54 s → 8 s locally). Every app's build passed with them on.
10. **Branches build only the debug APK**: `RELEASE: ${{ github.ref == 'refs/heads/main' && 'assembleRelease' || '' }}`
    and `./gradlew assembleDebug $RELEASE`; `publish` finds the APKs with `find apk -name app-release.apk`.
11. **Docs-only pushes skip the emulator**: `build` checks out with `fetch-depth: 0`, a "What changed" step diffs
    `github.event.before..GITHUB_SHA` and sets the output `app_changed=false` when every file matches
    `\.md$|^docs/|^server/` and none is `CHANGELOG.md` (bundled as What's new); a new branch or a manual run counts as
    changed. `emulator` and `screenshots` add `&& needs.build.outputs.app_changed == 'true'`. Toolkit: 2 min 18 s.
12. **A newer push cancels the older run** on a work branch, never on main (each main run publishes):
    ```yaml
    concurrency:
      group: ${{ github.workflow }}-${{ github.ref }}
      cancel-in-progress: ${{ github.ref != 'refs/heads/main' }}
    ```
13. **Quicker taps**: one UI dump per look (check that same tree for a "not responding" dialog instead of dumping
    twice), `shot` waits 2 s and `back` 1 s by default; pass a longer wait where a screen needs it.

## One check for all suites

`main`'s protection rule asks for checks named exactly `build` and `emulator`. The matrix makes `emulator (<suite>)`, so
without the job below the rule is never met and every pull request shows as blocked (2026-12-27). Copy it into every app:

```yaml
  # One check named "emulator" for the whole matrix: main's protection rule asks for a check with exactly that name, and
  # the suites above are called "emulator (…)". Passes only when every suite passed. A push that only touched docs skips
  # the suites, so then the commit before it must have passed. If that one was never tested, run this workflow by hand
  # on the branch, which always runs the suites. always(): a skipped job would count as passed.
  emulator-passed:
    name: emulator
    needs: [build, emulator]
    if: always() && github.ref != 'refs/heads/main'
    runs-on: ubuntu-latest
    timeout-minutes: 5
    permissions:
      checks: read
    steps:
      - name: Did every suite pass?
        env:
          GH_TOKEN: ${{ github.token }}
          BUILD: ${{ needs.build.result }}
          SUITES: ${{ needs.emulator.result }}
          APP_CHANGED: ${{ needs.build.outputs.app_changed }}
          BEFORE: ${{ github.event.before }}
        run: |
          echo "Build: $BUILD. Suites: $SUITES. App changed: $APP_CHANGED."
          [ "$BUILD" = success ] || exit 1
          if [ "$APP_CHANGED" = false ]; then
            passed=$(gh api "repos/$GITHUB_REPOSITORY/commits/$BEFORE/check-runs?check_name=emulator" \
              --jq '[.check_runs[] | select(.conclusion == "success")] | length')
            echo "Only docs changed. Passed emulator checks on $BEFORE: $passed."
            [ "$passed" -gt 0 ]
          else
            [ "$SUITES" = success ]
          fi
```

Results on the first runs (old single emulator → suites): Toolkit 12 → 8 min (with a new 5-minute video suite),
Mycopi 15 → 8, Location Ticker 16 → 9½, Waypoint 18 → 11, Cookbook Recipes 9 → 7, before the snapshot cache was warm.

Maven Central sometimes answers 404 for files it has (seen 2026-12-24, on CI and locally; curl got 200, 404, 200 for
one jar). Re-run the failed job; locally, Gradle remembers the 404s, so read through Google's mirror
(`https://maven-central.storage-download.googleapis.com/maven2/`) with an init script and `--refresh-dependencies`.

## Matrix job, the part to copy

```yaml
  emulator:
    needs: build
    if: github.ref != 'refs/heads/main' && needs.build.outputs.app_changed == 'true'
    runs-on: ubuntu-latest
    timeout-minutes: 30
    strategy:
      fail-fast: false
      matrix:
        suite: [links, app, video]
    name: emulator (${{ matrix.suite }})
    steps:
      # checkout (submodules: recursive), download the APK artifact, enable KVM, the snapshot cache (8), then
      # reactivecircus/android-emulator-runner@v2 with force-avd-creation: false, -no-snapshot-save and
      #   script: bash tools/emulator-smoke.sh "$(find apk -name app-debug.apk | head -n1)" "<version>" emulator-output ${{ matrix.suite }}
      - uses: actions/upload-artifact@v4
        if: always()
        with:
          name: emulator-<version>-${{ matrix.suite }}
          path: emulator-output
```

The `screenshots` job downloads `pattern: emulator-<version>-*` into `suites/` (one folder per artifact) and takes
the suite name from the end of each folder name.

## Script shape

```bash
SUITE=${4:-all}
# helpers: note, shot, tap, tap_scrolling, back, open_home …
suite_links() { …; open_home; shot 01-home 4; … }
suite_app()   { open_home; … }
suite_video() { … }
case "$SUITE" in
    links) suite_links ;;  app) suite_app ;;  video) suite_video ;;
    all) suite_links; suite_app; suite_video ;;
    *) note "Unknown suite: $SUITE"; exit 2 ;;
esac
# then: stop the recording, pull logs, fail only on a crash
```

## Progress in chat

Every progress update starts with a bar and the time left (the owner's rule, in CLAUDE.md):

```
$ python3 -I app-common/tools/ci_progress.py stephenjoy98/toolkit claude/my-branch
`▰▰▰▰▰▰▰▰▰▰▱▱▱▱▱▱▱▱▱▱` 51% · about 6 min left (done ~8:33 AM)
  ✓ build 2m01s · … emulator (app) 3m53s · … emulator (links) 3m54s · … emulator (video) 3m53s · ✓ unit-tests 1m18s
```

The expected length is the median of the repository's last successful work-branch runs, so it learns as CI gets faster.

## Locally

- Build and unit tests together: `./gradlew --no-daemon -q assembleDebug testDebugUnitTest`.
- There's no emulator in Claude's cloud container (no KVM): push, then read the `ci-screenshots` branch.

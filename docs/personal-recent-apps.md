# Lawnchair Personal

This fork adds a recent-apps section to the personal drawer. App Drawer → Recent apps controls the section, its one to three rows, its heading, and whether to include apps opened outside Lawnchair. The defaults are enabled, two rows, heading shown, and device usage enabled when Android grants access.

## Source revisions

| Source | Commit |
| --- | --- |
| LawnchairLauncher/lawnchair `16-dev` | `f10a92d45246541964964dc5163532eaa868f1b1` |
| x-JOC/lawnchair `feat/drawer-suggestion-tabs`, PR [#7391](https://github.com/LawnchairLauncher/lawnchair/pull/7391) | `90d01404c33523b3b3aa21eecea07447afccae49` |
| PR comparison base | `eba9492be1070a5d68781dfbb870215d7f41af66` |
| Baseline SystemUI submodule | `233c33f3934cb364d997f42d989785d51d09530a` |

The four feature commits from x-JOC were cherry-picked with authorship and original hashes retained in their commit messages. The PR's old build-only import fix and merge commits were omitted because the newer base already compiles. The preference refresh requested in review is included. The later review discussion confirmed the store should retain an in-memory launch on a failed write so the next write can persist it. The inherited Apache 2.0 license applies.

The [upstream baseline run](https://github.com/LawnchairLauncher/lawnchair/actions/runs/48462104833) built the matching GitHub debug target. The [PR run](https://github.com/LawnchairLauncher/lawnchair/actions/runs/39628348900) built all three stock variants and published artifacts for them. Those artifacts predate the personal drawer and use stock package IDs.

## Build and sign

1. Initialize submodules with `git submodule update --init --recursive`.
2. Install JDK 21, Android SDK platform `android-37.2`, and Build Tools `37.0.0`. The checked-in Gradle wrapper selects and verifies Gradle 9.9.3. Builds need the declared Google, Maven Central, Gradle Plugin Portal, and JitPack repositories.
3. Run `bash scripts/test-recent-app-ranking.sh` and `./gradlew spotlessCheck`.
4. Build with `./gradlew -PpersonalLauncher=true assembleLawnWithQuickstepGithubDebug`. The unsigned APK is under `build/outputs/apk/lawnWithQuickstepGithub/debug/`. Verify package `app.lawnchair.personal.debug` with `aapt dump badging`.

The [Personal launcher APK workflow](https://github.com/daniel-bly/lawnchair/actions/workflows/personal-apk.yml) runs on pushes to `personal/recent-apps` and on manual dispatch after GitHub registers the workflow on the default branch. Until then, you can re-run an existing job from the Actions UI. Each run uploads an APK and SHA-256 checksum named for the commit. An artifact ending in `-unsigned` needs signing before installation. If a signed artifact is available, verify its SHA-256 and signer before installing.

Create a dedicated key once on a trusted computer and keep a protected backup. Use the same key for every update.

```sh
keytool -genkeypair -keystore "$HOME/lawnchair-personal.p12" -storetype PKCS12 \
  -alias lawnchair-personal -keyalg RSA -keysize 3072 -validity 10000
```

For CI signing, add repository Actions secrets `PERSONAL_KEYSTORE_B64` (base64-encoded keystore), `PERSONAL_KEYSTORE_PASSWORD`, and `PERSONAL_KEY_PASSWORD` (the same password for the PKCS12 command above). GitHub secrets can also be omitted when signing locally. Never check in the keystore or passwords. Do not give fork PRs access to the key or add a privileged PR trigger to the workflow.

To sign locally, use Build Tools 37.0.0 and let `apksigner` prompt for the keystore password. Use the Gradle APK directly because the Android Gradle plugin has already zip-aligned it.

```sh
sdk_tools="$ANDROID_HOME/build-tools/37.0.0"
"$sdk_tools/apksigner" sign --ks "$HOME/lawnchair-personal.p12" \
  --ks-key-alias lawnchair-personal --out lawnchair-personal.apk path/to/unsigned.apk
"$sdk_tools/apksigner" verify --verbose --print-certs lawnchair-personal.apk
"$sdk_tools/aapt" dump badging lawnchair-personal.apk
```

## Install alongside official Lawnchair

| Variant | Application ID from Gradle configuration |
| --- | --- |
| GitHub release and debug | `app.lawnchair`, `app.lawnchair.debug` |
| Play release and debug | `app.lawnchair.play`, `app.lawnchair.play.debug` |
| Nightly release and debug | `app.lawnchair.nightly`, `app.lawnchair.nightly.debug` |
| Personal GitHub debug | `app.lawnchair.personal.debug` |

Verify the exact artifact package before installing. Open the signed APK on the phone, or run `adb install -r lawnchair-personal.apk` with an authorized device. Select **Lawnchair Personal** under One UI's **Settings → Apps → Choose default apps → Home app** when ready. This leaves the official app installed with its own sandbox, widget host, settings, shortcuts and home layout. Subsequent APKs need the same package ID and certificate and a version code at least as high as the installed app's.

To import an official layout, first export a `.lawnchairbackup` from the official app and open it through Lawnchair Personal's own Backup & Restore screen. The archive reader uses a shared format and has no application ID check. The backup format and database schema still need to be compatible. Home widgets and some shortcuts may need to be re-added or rebound, and references to an app's own activities can still point to the official package. Android's app-data restore and widget host IDs belong to each app installation. No imported layout or widget restore has been tested on a Samsung device. Usage Access is an Android setting that must be granted separately to Personal.

The debug target compiles Quickstep. The service requires Android's privileged `STATUS_BAR_SERVICE` binding and system selection of the recents implementation. Installing this APK as the Home app gives it no new SystemUI privileges. On stock One UI, continue using Samsung's system recents, Edge panels, split-screen, and floating windows. Check gesture transitions and widget binding on your firmware. A rooted QuickSwitch setup would require separate compatibility checks and is outside this fork.

## Behaviour and verification

- The normal section is part of the personal drawer's existing RecyclerView. Icons use the same adapter, model and click/long-click bindings as the A–Z grid, including icon packs, labels, dots and drag behavior. Existing prediction settings and search tabs are still available. If enabled, the standard prediction header remains above the scrollable app grid. An empty history produces no section. The drawer's existing remember-position setting can restore a position below the section.
- On launcher resume the ranking is prepared in the background. Opening the drawer requests a fresh snapshot. Once the user interacts, later results are held for the next opening. Package/model updates can still remove an unavailable icon. Work and Private Space lists do not get a recent section.
- Android's [UsageStatsManager](https://developer.android.com/reference/android/app/usage/UsageStatsManager#queryEvents(long,%20long)) reports current-user foreground activity events and retains them for a limited time. The fork queries a seven-day window, merges the last foreground timestamp per known package with local Lawnchair launches, and uses one icon per package. Delayed or missing events can affect ordering. Samsung Edge, recents, split-screen, notifications and pop-up windows count only when One UI reports an activity resume. Locked or other profiles, screen overlays, and background-only activity are outside the query.
- The App Drawer settings link opens Android's Usage Access panel. Allow access for **Lawnchair Personal** there. If firmware hides the toggle or enforces restricted settings for sideloaded apps, follow Android's app-info guidance only for an APK you trust. Disabling the toggle or revoking access falls back to local Lawnchair launches. Device event history is never stored by this feature. Its bounded local launch log lives in the no-backup app directory.
- The JVM ranking checks exercise mixed sources, tie-breaking, duplicate packages, denied access fallback, empty history, invalid timestamps, and exclusion of packages absent from the eligible list. Spotless checks source style. Neither check exercises Samsung framework event delivery or renders the drawer.
- On device, install alongside the official package, open several apps from Lawnchair then from an Edge panel, notifications, and system recents. Open the personal drawer without touching search and compare order. Scroll, search, long-press, drag, set Borealis, and check dots and labels. Hide or uninstall an app, revoke Usage Access, change each setting, restart, and check that settings persist. Check Work/Private Space if present, then test Home selection, gestures, widgets and backup import. No emulator or physical device validation is claimed.

## Update or migrate back

Fetch the official `16-dev` ref and replay the personal commits onto a reviewed upstream revision on a new local branch. If PR #7391 or an equivalent feature has landed, drop the redundant cherry-picks while rebasing and review conflicts in the drawer, search, and preference code. Run the ranking, style and APK checks, verify the package and certificate, then install as an update. Existing commits separate the PR, feature, packaging, and instructions so each can be reviewed independently.

The changes are concentrated in `LawnchairAlphabeticalAppsList` and `BaseAllAppsAdapter` for the grid, `LawnchairLauncher` for drawer lifecycle, `allapps/suggestions` for history and ranking, and the drawer preferences and resources for controls. `build.gradle`, the personal Actions workflow and the JVM test script define packaging and verification.

Switch the default Home app back to official Lawnchair at any time. If desired, export from Personal before uninstalling it and import into a compatible official build, subject to the widget and activity limitations above. The official installation's original data remains available. Uninstalling Personal deletes its local data and launch history.

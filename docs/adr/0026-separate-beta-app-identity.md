# 0026 — The Android beta is its own app: a beta version name is the Beta app's identity

- **Status:** accepted and implemented (2026-12-20)
- **Supersedes:** ADR-0021 decisions 2 and 3 (the beta channel's contents and
  the opt-in preference) and its "separate beta applicationId" rejection.
  ADR-0021 decision 1 — the name-derived `versionCode` — and decisions 4–6
  stand unchanged.
- **Scope:** `app` (`build.gradle.kts` "App identity", `src/beta/res`,
  `src/tv` manifest), `app/src/store` (`DistributionPlatform`,
  `UpdateCoordinator`, `AppUpdateDecision`), `shared/core/network`
  (`GitHubReleasesApiImpl.selectBetaChannelRelease`), `shared/core/model`
  (`UpdateChannel`), `shared/core/datastore` (`self_update_channel` retired),
  `shared/feature/settings` (About), `.github/workflows` (`beta-release.yml`,
  `release.yml`, `kmp-release.yml`), `.github/scripts/android-beta-version.sh`

## Context

ADR-0021 made betas opt-in pre-releases that install over the stable app, and
rejected a separate beta applicationId because "not an install-over (a second
app with separate data) … was the whole requirement". Discussion #250 asks for
the opposite: a beta that leaves the main install alone — the everyday install
on the stable line with its data, and a second one on the beta line.

Two facts about how testers obtain builds settle which shape serves that ask
(read from Obtainium's source at v1.7.6):

- it hides pre-releases unless the user asks for them, per app;
- it keys apps by package name.

A side-by-side beta is therefore a second entry a tester adds on purpose,
and their stable entry is untouched by it. An install-over beta cannot be
expressed there at all: the one entry follows one package, and "include
pre-releases" switches the tester's only install onto the beta line.

The install-over also carried the cost ADR-0021 accepted: no way back without
uninstalling, and the pre-release's schema migrations running on the
tester's everyday data.

## Decision

1. **Identity follows the version name; there is no second flag.** A beta
   version name (`X.Y.Z-beta.N`) on the `release` build type IS the Beta app:
   `applicationIdSuffix = ".beta"` (`com.raulshma.jellyplay.beta`,
   `com.raulshma.jellyplay.tv.beta`) and `app_name = "JellyPlay Beta"`. A beta
   can never be built on the stable package, nor a stable on the beta one.
   Debug builds stay the Dev app whatever the name. The fdroid variants are
   disabled under a beta identity: F-Droid ships stables only (ADR-0013,
   ADR-0014), and there is no F-Droid Beta app.
2. **The build hands the runtime its facts** through `resValue`, the
   mechanism `app_name` already uses: `app_platform` (`phone` / `tv`, from the
   flavor) and `app_release_line` (`stable`, or `beta` under the identity).
   `DistributionPlatform` reads both. This replaces a
   `packageName.endsWith(".tv")` probe, which read every debug build as
   phone.
3. **The Beta app looks different.** `app/src/beta/res` is attached to the
   release variants only under the identity: the launcher icons drop their
   `<monochrome>` layer (a themed icon would otherwise render both apps
   identically), overlay a `BETA` badge (`ic_launcher_beta_badge`, composed
   over the shared foreground by `ic_launcher_foreground_beta`) and the brand
   surface behind the icon and the TV banner takes a beta colour. The TV
   DreamService label follows `@string/app_name`.
4. **Each app updates on its own line.** The stable app keeps
   `/releases/latest`, which cannot return a pre-release. The Beta app reads
   the releases list and keeps **beta tags only**: a stable is not that
   package's update, so the Beta app never rolls forward to the stable.
   `UpdateChannel` is a property of the build (`app_release_line`), handed to
   `UpdateCoordinator` at construction. The channel reactor is gone, and the
   opt-in preference (`self_update_channel`) is retired with its About toggle,
   its restore-review row and its strings.
5. **Asset names, the tag shape, the `versionCode` scheme and the workflow's
   trigger, ordinal and limits are unchanged.** The codes still order every
   Android build into one space (ADR-0021 decision 1), which keeps the Beta
   app's own updates strictly forward.

## Considered options

- **Keep the opt-in beside the Beta app** — rejected: two ways to be on a
  beta is a seam with nothing behind it. Every tester can reach the Beta app
  directly, so the opt-in would exist only to carry the install-over that
  #250 asked to stop.
- **A new `-PbetaApp` build property** — rejected: two inputs that must
  agree is a state the build can be left in. The name already decides the
  tag, the asset names and the `versionCode`; deciding the identity too
  leaves nothing to disagree about.
- **A second product flavor** — rejected: a flavor is a dimension of every
  variant, so a beta identity would add a dimension to the whole matrix, to
  the CI lane derivation and to F-Droid's reproducible build, to express what
  one build type already knows from its version name.
- **Rename the beta assets so old opt-in updaters cannot match them** —
  disproved while planning: the old picker's last-resort rule accepts any
  `-universal.apk`, and a tag with no matching asset still raises a sheet
  with a disabled Download button. See *Transition*.
- **Purge the stale `self_update_channel` row on upgrade** — rejected: a
  store only removes keys it owns, and the row is harmless once nothing reads
  it. What it must never do is roam. The sync adapter mirrors every key it is
  not told to skip, declared or not, so the key stays excluded for good in
  `PreferenceSyncPolicy.RETIRED_KEYS`.

## Consequences

- **Data is per app.** The Beta app starts empty: a tester signs in again, or
  imports a settings backup from the stable app (Settings → Backup &
  Restore).
- ADR-0021's freeze on migrations shipped in a beta (decision 6) stands — the
  Beta app has run them and is still forward-only — but it no longer reaches a
  tester's everyday data: that stays on the stable app.
- Testers no longer move stable → beta → stable on one install. The Beta app
  stays on `X.Y.Z-beta.N` when `X.Y.Z` ships, until the next version's beta.
- `UpdateChannel.fromName` stays; it parses the build's `app_release_line`
  case-insensitively and fails loudly on an unknown value (a lowercase
  `beta` must never fall back to `STABLE`).
- `AppUpdateDecision.shouldRestorePending` stays, read against the build's
  line — and now matches it exactly: a pending file is offered only on the
  line it was downloaded on, so the old allowance for a stable on the beta
  line is gone (a stable is not that package's update). It is what stops the
  stable app re-offering a beta APK that the old opt-in updater left in its
  `updates/` directory: the launch-time sweep
  (`cleanupDownloadedUpdate`) keeps any APK newer than the installed build,
  so without the discard the file would resurface on every check.
- `beta-release.yml` asserts the application id of every APK it uploads, and
  its release-notes preamble states the tester contract: separate app, own
  data, updates from betas only.
- F-Droid is unaffected. Its no-beta guard stands, and with the fdroid
  variants absent under a beta name nothing can build an F-Droid beta by hand
  either.
- The committed baseline profile text (`app/src/phoneStoreRelease/generated/
  baselineProfiles/`) still names the retired symbols until the next
  generate-baseline-profiles run; ART ignores rules for missing classes.

## Transition (one release cycle)

- **Ship this in a stable before the first Beta-app beta.** `0.12.1` carries
  it. After that, only devices still on `0.12.0` or older with "Beta updates"
  turned on are affected.
- **What those devices see.** The old updater has no package check, and its
  asset rule matches the beta's unchanged asset names, so the first Beta-app
  beta appears there as an in-app update — and installing it adds a second
  app. The old app goes on re-offering that APK until the user turns "Beta
  updates" off, or the stable app updates to a build that carries this change
  (whose `shouldRestorePending` discards the leftover file). The preamble
  carries a line for exactly these users; drop it after one release cycle.
- **The first end-to-end check** is a build-only `workflow_dispatch` of
  `beta-release.yml`: it runs the application-id assertion without publishing.

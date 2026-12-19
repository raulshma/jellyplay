# 0021 — Android betas are opt-in pre-releases on the self-updater, ordered by a name-derived versionCode

- **Status:** accepted; amended 2026-12-20 by ADR-0026 (see the note below)
- **Date:** 2026-12-06
- **Scope:** `app` (`build.gradle.kts` version resolution, store flavor's
  `UpdateCoordinator`), `.github/workflows` (`beta-release.yml`, `release.yml`,
  `fdroid-release.yml`, `kmp-build.yml`), `shared/core/model` (`UpdateChannel`,
  tag predicates), `shared/core/network` (`GitHubReleasesApi` channel),
  `shared/core/data` (`AppUpdateRepository`), `shared/core/datastore`
  (`self_update_channel`), `shared/feature/settings` (About)

> **Amendment (2026-12-20, ADR-0026 — the beta is its own app).** Discussion
> #250 asked for a beta that leaves the stable install alone, and that is now
> the shape: a beta version name on the release build type builds
> **JellyPlay Beta** (`com.raulshma.jellyplay.beta`), installed beside the
> stable app. Decisions 2 and 3 are superseded — the Beta app's channel keeps
> `X.Y.Z-beta.N` tags only (a stable is not that package's update), and the
> opt-in preference, its About toggle and the channel reactor are retired —
> and the "separate beta applicationId" option below is the one that was
> taken. Decision 1 (the name-derived `versionCode`), decision 4 (the
> workflow) and decisions 5–6 stand unchanged; so does the last considered
> option: a leftover beta APK is still discarded, never offered, by the
> stable app. See
> [0026-separate-beta-app-identity.md](0026-separate-beta-app-identity.md).

## Context

The store flavor self-updates from GitHub Releases, but only ever offered
stable builds. Testers had no way to get early builds, and a pre-release
published as-is was either invisible to the updater (`/releases/latest` hides
pre-releases) or, if it were made "latest", hijacked the updater for every
user.

Android installs a build over an existing one only when the applicationId and
the signing key match and the new `versionCode` is strictly higher; there is
no downgrade short of uninstalling (which loses the app's data). No single
code could express "above an F-Droid install, below a GitHub stable": GitHub
stables shipped `github.run_number` (low hundreds) while F-Droid ships
`major*100_000 + minor*1_000 + patch*10` (per-ABI `+1`/`+2`).

Everything else was already shaped for it: `compareVersions` is semver
pre-release aware, the asset picker's prefix rule matches
`jellyplay-vX.Y.Z-beta.N-phone-arm64-v8a.apk`, the allow-list gates are
channel-agnostic, and the installer handoff is untouched.

## Decision

1. **`versionCode` follows the version name** with 100 codes per patch
   from `0.12.0-beta.7` onward. The base is
   `major*1_000_000 + minor*10_000 + patch*100`. Earlier versions retain
   ADR-0013's ten-code spacing and `base − 8 + N` for betas. In particular,
   `0.12.0-beta.6` stays at 11998 and `0.12.0-beta.7` uses 119909.

   | Build | versionCode |
   |---|---|
   | Stable `X.Y.Z` | base |
   | Beta `X.Y.Z-beta.N`, N = 1..97 | base − 98 + N |
   | F-Droid arm64-v8a / x86_64 | base + 1 / base + 2 |

   `-PversionName` is the only build input (F-Droid keeps reading the
   committed `version.properties`); `-PversionCode` remains an override, but
   when a name is passed explicitly the two must agree. Any other name shape
   (`-rc.1`, `-alpha.3`) fails configuration, and a beta cannot be combined
   with `-PabiFilter` (those codes would collide with F-Droid's). From 0.11.18
   on, GitHub stables ship the base code — the `github.run_number` override is
   gone.
2. **Two release channels.** `STABLE` keeps the `/releases/latest` path.
   `BETA` reads the releases list (pre-releases are listed there), keeps
   `X.Y.Z` and `X.Y.Z-beta.N` tags only, and picks the newest by
   `compareVersions`. Stables are on both channels, so a beta device rolls
   forward to the stable the moment it publishes. The chosen beta goes
   through the same allow-list gates as a stable.
3. **Opt-in is a device-local preference** (`self_update_channel`): sticky
   across restarts and updates, excluded from live settings sync, carried by
   backup restore (and shown in the restore review). Joining takes a one-time
   confirmation; leaving is immediate.
4. **Betas are cut by pushing `release-beta/vX.Y.Z`.** The workflow runs the
   full CI gate (`kmp-build.yml`, reusable), mirrors the stable build job,
   and publishes straight to a pre-release with `make_latest: false`; the
   ordinal is the highest existing `vX.Y.Z-beta.*` plus one.
5. **What's New lists stables only** — the release-notes feed drops
   pre-release tags.
6. **A data migration shipped in any published beta is frozen; fix
   forward.** Devices already run the migrated schema and cannot go back.

## Considered options

- **Keep run-number codes and ship betas above them** — rejected: collides
  with the F-Droid code space. Either an F-Droid install could never take a
  GitHub build again, or the reverse.
- **A separate beta applicationId** — rejected: not an install-over (a second
  app with separate data), which was the whole requirement.
- **A Play testing track** — rejected: the project does not distribute
  through Play.
- **Sync the channel preference** — rejected: it is a statement about the
  build a device is on, not a taste. Syncing it would enrol every device on
  the account, including ones whose users never agreed to test.
- **Let the startup sweep remove a leftover beta APK** — disproved while
  implementing: `cleanupDownloadedUpdate()` deliberately keeps any APK newer
  than the installed build, so a downloaded-but-uninstalled beta would have
  resurfaced on every check after the device left the beta channel. The
  repository gained an explicit `discardPendingUpdate()`, and the shell
  offers a pending APK only when its channel allows it.

## Consequences

- Every ordering the scheme needs holds: all shipped run-number codes are far
  below the first beta code; F-Droid `0.11.17` < the `0.11.18` betas <
  `0.11.18` stable < the next version's betas.
- The `0.11.18` stable is the first GitHub release to carry the file's
  `versionCode`; a device on the previous (run-number) stable updates to it.
- Before the first beta of `0.11.18` is cut, confirm the highest
  `github.run_number` that `release.yml` ever used is below the first beta
  code — devices on those builds can take the betas only if their codes are
  lower.
- Desktop is unaffected by the channel (its check never passes one and reads
  `/releases/latest`), but its What's New archive also stops listing
  `-alpha.N` entries, because the feed filter is shared.
- F-Droid never meets a beta: `fdroid-release.yml` runs for stable,
  non-prerelease `release` events only, the fdroiddata `UpdateCheckMode` tag
  pattern (`^v[0-9]+\.[0-9]+\.[0-9]+$`) does not match beta tags, and the
  fdroid flavor has no self-updater.
- Forward-only is honored by omission: a device on a beta that turns betas
  off is offered nothing until the next stable publishes. A pending beta APK
  found on the stable channel is discarded, never offered, and a beta's
  update sheet is dropped the moment the device leaves the beta channel.
- An answer to an update check is good only on the line it was asked about.
  The check the user was waiting on is asked again on the new line, and a
  late answer from the old one is dropped where it lands — a slow beta answer
  must not offer a beta, or start downloading one, on a stable device.
- Editing a shipped migration after the first published beta of a version is
  forbidden; schema changes after that point are new migrations on top.
- The beta ordinal is capped at 97 because the 98th beta's code would equal
  the stable's; the workflow fails before building when the cap or an
  existing `vX.Y.Z` tag is hit.
- ADR-0014's "run_number must never leak into fdroid builds" note is moot:
  no lane passes `-PversionCode` any more.

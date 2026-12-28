# F-Droid distribution runbook

How JellyPlay ships to F-Droid, what the `fdroid` distribution flavor changes,
and how to cut an F-Droid release without re-deriving anything.

The reference fdroiddata metadata draft lives next to this file:
[`com.raulshma.jellyplay.yml`](./com.raulshma.jellyplay.yml).

## 1. Why a `fdroid` flavor exists, and what differs

F-Droid's inclusion policy forbids: Google Play Services / proprietary SDKs
(deps and code), non-free-licensed bundled code (the UnRAR license fails their
bar), and the `REQUEST_INSTALL_PACKAGES` permission path. The store/desktop
builds legitimately use all three, so the repo carries a `distribution`
product-flavor dimension (`store` / `fdroid`, alongside the existing
`platform` dimension `phone` / `tv` in `app/build.gradle.kts`) and the seams
live behind same-FQCN flavor objects — see
[ADR 0013](../adr/0013-distribution-flavor-dimension.md).

| Capability | store / Play + GitHub | fdroid |
| --- | --- | --- |
| Google Cast (`play-services-cast`) | yes | removed |
| In-app self-updater (`REQUEST_INSTALL_PACKAGES` + `api.github.com` download path) | yes | removed (F-Droid delivers updates; the read-only What's New feed stays) |
| Fonts | Google downloadable-fonts provider (GMS) | 10 OFL-licensed TTF families bundled in the APK |
| RAR comic archives (`junrar`, UnRAR license) | yes | dropped — CBZ unaffected |
| Android Auto metadata | yes | yes (inert `gms.car` string marker — no GMS dependency; `verify-apk.sh` check 1b allowlists exactly that marker) |
| Player engines (mpv / VLC / ffmpeg-decoder / ASS) | yes | yes — all on Maven Central, conditionally allowed per F-Droid policy |

## 2. Release flow (F-Droid portion)

The versioning scheme: committed `version.properties`
(`jellyplay.versionName=0.12.0`, `jellyplay.versionCode=120000`), scheme
`major*1000000 + minor*10000 + patch*100`. F-Droid gets one APK per ABI with
`versionCode = base + abiIndex`: `arm64-v8a = +1`, `x86_64 = +2`
(v0.12.0 → 120001 and 120002). GitHub releases sit on the same base
([ADR 0021](../adr/0021-android-beta-release-channel.md)): the stable `X.Y.Z`
is `base`, and its betas (`X.Y.Z-beta.N`, builds of the separate
**JellyPlay Beta** app — [ADR-0026](../adr/0026-separate-beta-app-identity.md))
are `base − 98 + N` — so an F-Droid install of one version sits above that
version's betas and below every build of the next, and never meets a beta
(the fdroid flavor has no self-updater, `NoopAppUpdateCoordinator`, the
metadata's `UpdateCheckMode` tag pattern,
`^v[0-9]+\.[0-9]+\.[0-9]+$`, does not match beta tags, and the fdroid
variants are not built under a beta name).

1. **Bump `version.properties` in the release commit** on the
   `release/vX.Y.Z` branch (name and code; the branch name still drives
   `release.yml`). This is part of the release skill flow — see
   `.agents/skills/release/SKILL.md` step 4.
2. **Write the F-Droid changelogs** for both ABI codes:
   `fastlane/metadata/android/en-US/changelogs/<code>.txt` — one file per code
   (`120101.txt`, `120102.txt` for v0.12.1), identical content, ≤500 chars, plain text.
   Until the inclusion MR merges, F-Droid ships exactly ONE version of the
   app, so the tag tree carries ONLY the current pair and its content is the
   INITIAL fdroid description (what the app is + the flavor deltas), not
   per-release notes; older pairs are pruned (old tags keep theirs — they're
   immutable and the buildserver reads the tag tree).
3. **Verify locally** before pushing the tag:
   ```bash
   ./gradlew :app:assemblePhoneFdroidRelease -PabiFilter=arm64-v8a
   ./gradlew :app:assemblePhoneFdroidRelease -PabiFilter=x86_64
   tools/fdroid/verify-apk.sh app/build/outputs/apk/phoneFdroid/release/*arm64-v8a*release.apk
   tools/fdroid/verify-apk.sh app/build/outputs/apk/phoneFdroid/release/*x86_64*release.apk
   ```
   `verify-apk.sh` proves the fdroid APK carries no cast/RAR/updater code and
   no forbidden permissions (dex + merged-manifest + permissions diff).
4. **Tag and push** per the normal release flow (tag `vX.Y.Z`; Play/GitHub
   publish unchanged). Record `git rev-parse vX.Y.Z` — it pins the fdroid
   `commit:` hashes. When the stable draft is published,
   [`fdroid-release.yml`](../../.github/workflows/fdroid-release.yml)
   automatically builds and attaches the signed fdroid binaries
   (`jellyplay-vX.Y.Z-fdroid-<code>.apk`) to that release — **the release is
   not done until that lane is green** (F-Droid's buildserver byte-compares
   against these; see §6).
5. **fdroiddata MR update** (after the tag is public and the lane is green).
   The inclusion MR is already open: fdroiddata !56862 ("New app:
   JellyPlay"), from fork `gitlab.com/raulshma/fdroiddata` branch
   `new-app-jellyplay`, file `metadata/com.raulshma.jellyplay.yml`. Per
   release:
   - copy `docs/fdroid/com.raulshma.jellyplay.yml` over that file, stripped
     of EVERY comment (the MR file is the lean canonical form
     `fdroid rewritemeta` emits — the reviewer notes from §3 already live in
     the MR description);
   - the MR carries ONLY the latest version: replace the Builds pair with
     the new one (arm64 first, x86_64 second) and bump
     `CurrentVersion`/`CurrentVersionCode`;
   - replace both `commit: TO-FILL-vX.Y.Z-tag-commit` placeholders with the
     tag hash from step 4;
   - sanity-check metadata:
     ```bash
     fdroid readmeta
     fdroid checkupdates com.raulshma.jellyplay   # expect the two vercodes
     fdroid build com.raulshma.jellyplay -t vX.Y.Z --on-server -v   # if you can
     ```
     and confirm the flavor fragment still matches: fdroidserver turns
     `gradle: [phoneFdroid]` into the task `assemblePhoneFdroidRelease`
     (task-name fragment joined into `assemble…Release`) — see the comments in
     the yml.

## 3. Reviewer-risk notes (paste into the MR description)

For v0.12.1 onward, keep the MR description in sync with the
[Fastlane listing](../../fastlane/metadata/android/en-US/full_description.txt).
The v0.12.0 APK reviewed in [!56862](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/56862#note_4577787401)
had different defaults. Update the live recipe and description together once
both new reference binaries have been verified.

- **External metadata** and **Automatic lyrics** are separate device preferences
  under Settings → Security → Privacy and external services. Both default to off.
  The recipe declares `NonFreeNet` for TMDB and YouTube.
- **TMDB** can receive media IDs and search terms with a built-in key after
  metadata opt-in. The same switch gates `image.tmdb.org` artwork and
  `img.youtube.com` thumbnails. Playing an embedded trailer opens YouTube in
  an Android WebView.
- **LRCLIB** can receive artist, title and duration after automatic lyrics
  opt-in when the cache and Jellyfin have no lyrics. Starting a track or
  advancing the queue can trigger it even with lyrics hidden. Manual searches
  send the query independently.
- **GitHub** serves release notes when the user opens the What's New archive.
  The Android launch prompt uses only cached notes. F-Droid has no self-updater
  or `REQUEST_INSTALL_PACKAGES` permission.
- **Other requests** include `speed.cloudflare.com` for a user-started speed
  test, `sub.wyzie.io` and `api.opensubtitles.com` for subtitle searches,
  configured Seerr and Radarr/Sonarr servers, and the installed UnifiedPush
  distributor. OpenSubtitles uses the registered consumer key shared with
  the Jellyfin plugin and the user's own account.
- **Packet capture** on a fresh install can show local discovery broadcasts
  and SSDP multicast. Check for no GitHub release feed at launch, no TMDB
  requests on movie details and no automatic LRCLIB requests on track changes
  with default settings. Plain HTTP is allowed for local Jellyfin servers.
- **junrar absent** — the fdroid APK must not contain `com.github.junrar`
  classes (UnRAR license is non-free by F-Droid standards); CBZ is unaffected.
  `verify-apk.sh` dex-scan output attached.
- **Android Auto media marker** — the fdroid merged manifest intentionally
  carries ONE `com.google.android.gms.*` string: the inert
  `com.google.android.gms.car.application` meta-data (`src/phone/AndroidManifest.xml`).
  It is a string marker, not a dependency — no GMS artifact or code rides it
  (`verify-apk.sh` proves the dex is gms-free) and Android Auto head units
  list the app's media service only when it is declared. Precedent:
  jellyfin-android (on F-Droid) declares the same marker.
- **OFL font bundling** — the fdroid build bundles 10 OFL-licensed TTF families
  instead of Google's GMS downloadable-fonts provider; licenses are
  OFL-allowed on F-Droid.

## 4. Known open verification items

- **AAR jniLibs ABI inventory** — RESOLVED (published AARs inspected on
  Maven Central, 2026-11-10; re-inspected 2026-11-30 after the 0.11.16
  dependency bump): `io.github.abdallahmehiz:mpv-android-lib:0.2.2` is a
  KMP publication — its root module carries no AAR and the Android target
  resolves as `io.github.abdallahmehiz:mpv-android-lib-android:0.2.2`
  (10 native libs per ABI: libmpv, libplayer, libc++_shared and the
  libav*/libsw* set; `libxml2.so` is gone since 0.1.12),
  `org.videolan.android:libvlc-all:3.7.8` (libc++_shared, libvlc,
  libvlcjni),
  `org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1` and
  `io.github.peerless2012:ass-kt:0.5.1` all package `arm64-v8a` + `x86_64`
  (plus armeabi-v7a/x86, unused under our abiFilter); `ass-media:0.5.1` is
  pure-JVM — the native libass rides ass-kt. Licenses: MIT (mpv wrapper;
  the bundled libmpv.so is GPLv2+, compatible with this GPLv3 app),
  LGPL-2.1 (libvlc), GPL-3.0 (jellyfin ffmpeg build), MIT (ass) — all
  F-Droid-acceptable free licenses.
- **fdroidserver flavor-name semantics** — RESOLVED (fdroidserver master
  `build.py`, 2026-11-10): `build_local` computes
  `assemble` + ''.join(first-letter-capitalized `gradle:` fragments) + `Release`
  → `gradle: [phoneFdroid]` yields `assemblePhoneFdroidRelease`. Also proven
  locally: `./gradlew :app:assemblePhoneFdroidRelease -PabiFilter=arm64-v8a`
  builds clean and `verify-apk.sh` passes on the artifact.
- **JDK on the build server** — RESOLVED: no `jvmToolchain` pin exists
  anywhere in the repo and the release lane already builds the signed APKs
  on Temurin 17 (`.github/workflows/release.yml:130`), so the daemon JDK
  requirement is 17 — buildserver defaults (bookworm: openjdk-17, trixie:
  openjdk-21) satisfy it and NO `sudo:` step is needed. (An earlier draft
  here claimed "requires JDK 21"; that was never verified and is
  contradicted by release.yml.)
- **NDK requirement** — RESOLVED (fdroidserver buildserver provisioning,
  2026-11-11): the buildserver preinstalls NO NDK; AGP auto-installs the
  requested version into its writable `/opt/android-sdk/ndk`. The repo pins
  `ndkVersion = "28.2.13676358"` (app/build.gradle.kts) from 0.11.10 —
  identical to AGP 9.5's unpinned default, so the v0.11.9 tag (frozen,
  pre-pin) converges on the same version on both sides — and
  `fdroid-release.yml` installs it explicitly. With an NDK present, release
  packaging runs llvm-strip over the bundled AAR `.so` files for
  `debugSymbolLevel = "SYMBOL_TABLE"` (`app/build.gradle.kts:240`); strip
  output bytes depend on the NDK version, hence the pin + lockstep workflow
  variable.
- **Screenshot orientation mix** — `video_player.png` is landscape
  (2280x1080) because the source WebP is; the other four are portrait
  1080x2280. If the fdroiddata review objects, swap in `media_detail`
  (portrait) instead.

## 5. Out of scope follow-ups

- **TV app on F-Droid** — the `com.raulshma.jellyplay.tv` applicationId is a
  separate package; a later MR adds it (fdroid metadata + TV screenshots) once
  the phone app is accepted.

## 6. Reproducible builds (`Binaries:`)

DECIDED (2026-11-11) — the fdroiddata metadata carries
[`Binaries:`](./com.raulshma.jellyplay.yml) pointing at developer-signed
reference binaries, from the **first** release. This is only available at
inclusion: the default F-Droid flow signs releases with the **F-Droid key**
and that lineage locks at first merge — switching to `Binaries:` afterwards
would break every installed user's update chain. See
[ADR 0014](../adr/0014-fdroid-reproducible-binaries.md) for the decision
record.

How it works: fdroidserver expands one template per build
(`%v` → versionName, `%c` → the build's versionCode), downloads our APK,
strips its signature via apksigcopier onto its own buildserver-built unsigned
APK, and requires `apksigner validate` to pass — i.e. the buildserver build
and our reference binary must be byte-identical in content. A mismatch marks
the build FAILED: the fdroid release is blocked (GitHub/Play unaffected)
until fixed; users are never shipped divergent bytes.

The producing lane is
[`fdroid-release.yml`](../../.github/workflows/fdroid-release.yml) and it
mirrors the buildserver environment point-for-point:

| Buildserver (fdroidserver) | `fdroid-release.yml` |
| --- | --- |
| debian/trixie64, `default-jdk-headless` → daemon JDK 21 | `debian:trixie` container, apt `default-jdk-headless` — the DEBIAN OpenJDK build, not a cross-vendor stand-in. The JDK build is byte-relevant: v0.11.10's first buildserver compare failed with identical class sets/string tables but different code bytes, and a local Debian-JDK rebuild reproduced the buildserver dex byte-for-byte (Temurin → one stable dex, Debian → another). |
| ONE job, BOTH ABIs SEQUENTIALLY: fresh source tree per build (fdroidserver copies the tree per build version), ONE persistent Gradle home (`/home/vagrant`) — build 2 (x86_64) always runs WARM from build 1 (arm64) | ONE container job, ONE path (`/job/tree`): clone, build arm64 (c1), wipe, re-clone into the SAME path, build x86_64 (c2), sharing one Gradle home, arm64 first (the metadata's build order). History: the dex output had TWO stable attractor states selected by build lineage/ordering — none of them a declared task input (a 11111-manifest build reproduced the 11112 CI dexes byte-for-byte locally; the differing bytes are R8 outlining decisions + the derived `pg-map-id` and the dex-checksum-dependent `assets/dexopt/baseline.prof`). v0.11.11 shipped a matrix lane (two parallel COLD containers) whose x86_64 binary landed in the cold state while the buildserver's warm build 2 landed in the warm one — identical class/string sets, a 44-byte code-region delta, a FAILED compare. Since the v0.11.12 re-cut the flip is eliminated at the ROOT: `systemProp.com.android.tools.r8.deterministicdebugging=true` in `gradle.properties` pins R8 to threadCount=1 + IdentityIROrdering on BOTH sides (R8 worklist-order bug, issuetracker.google.com 554586985). Topology parity is kept to mirror the buildserver; parallel cold builds remain forbidden on this lane. |
| no NDK preinstalled; AGP auto-installs the requested version into writable `/opt/android-sdk/ndk` | metadata `ndk:` field + explicit `sdkmanager "ndk;28.2.13676358"` (== the `ndkVersion` pin == AGP 9.5's unpinned default, so the pre-pin v0.11.9 tag converges too). Without an NDK, AGP logs `Unable to strip … packaging them as they are` and ships UNSTRIPPED libs — a guaranteed byte-compare miss |
| `prebuild:` seds + `rm apps/desktop` from the metadata | identical `sed` + `rm -rf` |
| `gradlew-fdroid`: `org.gradle.daemon=false`, JVM auto-download off | `--no-daemon -Porg.gradle.java.installations.auto-download=false`, foojay removed by the sed |
| `SOURCE_DATE_EPOCH` = `git log -n1 --pretty=%ct` (common.py `get_source_date_epoch`) | same expression |
| `LC_ALL=C.UTF-8` (buildserver `setup-env-vars`) | same |
| stable `res/raw/aboutlibraries.json` (the AboutLibraries plugin generates one per variant, and its GPL entry flips with a live spdx.org fetch — two builds of one commit produced different bytes) | COMMITTED OVERRIDE: `app/src/fdroid/res/raw/aboutlibraries.json` (copy of the committed assets file) — the fdroid source-set res beats the plugin's generated folder in the merger, so the packaged bytes no longer depend on the network. Effective from the first tag carrying it |

Rules that keep the two channels disjoint:

- fdroid binaries are named `jellyplay-v<version>-fdroid-<code>.apk` — the
  store updater's matcher requires a `-phone-`/`-tv-` flavor prefix
  (`GitHubReleasesApiImpl.selectAsset`), so it never sees them; the unit
  test `selectAsset ignores fdroid channel binaries` pins this. The
  corollary is load-bearing: the fdroid lane must **never** publish a
  `-universal.apk`-suffixed file — the matcher's last-resort tier matches
  ANY universal suffix regardless of flavor.
- fdroid builds never pass `-PversionCode`; the code comes from
  `version.properties` + abiIndex (11091/11092), matching the metadata's
  `VercodeOperation`. No other lane passes it either (ADR-0021): GitHub
  releases pass `-PversionName` and the code follows.
- `version.properties` and the tag must agree (`v<versionName> == tag`); the
  lane asserts it.
- A weekly watchdog (`fdroid-determinism.yml`) builds the same commit at two
  paths and byte-compares, so self-inflicted nondeterminism surfaces within
  a week rather than at the buildserver. (First catch, 2026-11-11: the
  AboutLibraries export downloads license texts at build time — the GPL-3.0
  body is a gnu.org fetch — so the fdroid lane now ships a COMMITTED
  `app/src/fdroid/assets/aboutlibraries.json` and the export wiring is
  store-only; kmp-build drift-checks the committed file against the live
  dependency graph every PR. Second catch, 2026-11-12: the plugin ALSO
  generates a per-variant `res/raw/aboutlibraries.json` whose GPL entry
  flips with a live spdx.org fetch — pinned by the committed
  `app/src/fdroid/res/raw/aboutlibraries.json` override. Third catch,
  2026-11-13: v0.11.12's buildserver compare failed AGAIN — the same
  44-byte closeFinally outline flip, this time in a LIBRARY-borne outline
  (class `hse`) that PR #211's app-side Response fix did not cover. Root
  cause pinned to R8 itself: worklist-order nondeterminism in phi-type
  recomputation during lens code rewriting (issuetracker.google.com
  554586985, sibling 565508292 — upgrading R8 is not a reliable fix).
  Fixed permanently by `systemProp.com.android.tools.r8.deterministicdebugging=true`
  in `gradle.properties` (threadCount=1 + IdentityIROrdering). Verified
  locally before the re-cut: flag-off parallel vs serial R8 runs reproduce
  BOTH attractor states (each byte-identical to one side of the failed
  buildserver compare); flag-on parallel, serial and x86_64 runs are all
  byte-identical.)

This whole check is automated by
[`tools/fdroid/verify-repro.sh`](../../tools/fdroid/verify-repro.sh), which
replicates the fdroiddata MR CI job-for-job in the official buildserver Docker
image (see its README for the full parity table). `meta-check` runs every MR
CI *test* job locally — `fdroid lint`, `fdroid rewritemeta` canonical-form
diff, JSON-schema validation, `fdroid checkupdates --auto` (the real
UpdateCheckData/VercodeOperation/AutoUpdateMode resolution), the git-redirect
check, the six fdroiddata tools scripts against a sparse fdroiddata master
clone with our metadata added (MR-branch semantics), and check-fastlane.
`env-check`/`local` run the MR CI's real `fdroid build` (plus its post-build
tail and the `check apk` gates: scanner, signing-key DN, manifest, ABI/R8), so
the local verdict is fdroidserver's own Binaries byte-compare — env-check
proves the machine reproduces the buildserver; local proves a pre-merge
commit's payload is byte-identical modulo AGP's VCS stamp.

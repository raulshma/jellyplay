# JellyPlay — agent pointers

This repo's steering docs are dense and deliberately opinionated; the pointers
below say when to reach for each. The docs are the source of truth — never
inline their content here.

- **Defect rules & vocabulary** → `GLOSSARY.md`. Read before adding a
  setting, a sync key, a cache, or a seam: most "obvious" refactors here are
  deliberately closed off by a pinned rule ("a second hand-fold is a
  defect").
- **Architecture orientation & domain index** → `CONTEXT.md` (index linking
  domain-scoped docs under `docs/context/`). Includes KMP tree layout and the
  `player-contract` package↔module anomaly (`shared/core/player-contract`
  uses package `com.raulshma.jellyplay.feature.player.video.engine`, not
  `core.data.video.engine`).
- **Judgement-call coding standards (review stage)** → `CODING_STANDARDS.md`.
  Non-mechanical conventions for state machines, Compose performance,
  feature-flag retirement, and i18n workflow.
- **Recorded decisions** (what was tried and rejected, so it is not
  re-litigated) → `docs/adr/`. `0006` governs where a test goes
  (commonTest / jvmTest / androidHostTest / test-fixtures); check it before
  placing a new test.
- **Device/E2E passes** (driving the app on real hardware) →
  `docs/e2e/device-qa-protocol.md` — read before the first adb tap of any
  pass. Pass reports land in `docs/e2e/`; standing pass scripts in
  `tools/e2e/`.
- **Companion plugin vocabulary** → `jellyfin-plugin-jellyplay/GLOSSARY.md`
  (separate file, not duplicated into the client glossary).
- **Git ops in `jellyfin-plugin-jellyplay/`**: separate git repo (submodule) —
  scope commands with `git -C jellyfin-plugin-jellyplay …`; check
  `git stash list` before any parent-repo `stash pop` (a pre-existing stash
  sits there and pops into the tree).

## Verify locally before claiming done

CI runs on PRs and `main`/`kmp-alpha` pushes only — **pushes to `dev/*`
branches are unverified**, so run the touched modules' lanes yourself:

- Shared module logic: `./gradlew <module>:jvmTest` (commonTest included).
- Code under `androidMain` / `androidHostTest`: `./gradlew <module>:testAndroidHostTest`
  plus `<module>:compileAndroidMain` (or `<module>:compileAndroidHostTest` for compile-only checks).
- App unit suites: `:app:testPhoneStoreDebugUnitTest :app:testTvStoreDebugUnitTest`
  plus touched `:shared:*:testAndroidHostTest` lanes.
- Desktop: `./gradlew :apps:desktop:test`.
- String resources (`strings*.xml`): `./gradlew checkStrings` (or `propagateStrings` to scaffold missing locale keys).
- Settings sync catalog changes: `./gradlew checkSettingsCatalog` (or `generateSettingsCatalog` to refresh the plugin artifact).

Combine 2–3 touched module tasks in a single `./gradlew` call to amortize
startup, but run at most two heavy lanes together — four heavy lanes at once
can OOM-kill the Gradle daemon (exit 137). Narrow iterative
debugging on one failing test with `--tests '*TestName*'` before running the
full module lane. Before pushing a multi-commit `dev/*` PR, include every
`:shared:*` module changed in `git diff --name-only main...HEAD`, not just the
current turn's edits.

Both the shared module lanes (`jvmJar`/`compileAndroidMain`/`jvmTest`) and the
`androidHostTest` lanes (every included `:shared:…` module declaring
`withHostTest {`) are derived in `.github/workflows/kmp-build.yml` and ratcheted
by `SharedModuleCiLaneGuardTest` — do not hand-maintain task lists.

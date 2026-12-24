# Coding standards (judgement-call rules)

Review-stage conventions for JellyPlay (read during `/code-review`; not required upfront during implementation).

Mechanical invariants are enforced deterministically by test suites rather than prose — see `BareRunCatchingRatchetTest`, `ImplicitStateRatchetTest`, `UnrememberedComposeStateRatchetTest`, `I18nParityRatchetTest`, `SharedModuleCiLaneGuardTest`, and `JellyPlayPluginApiIoDispatcherGuardTest`. Domain terms and pinned one-seam rules live in `GLOSSARY.md`.

## State machines & ViewModels

- **Prefer sealed phases over parallel booleans.** Model genuinely sequential lifecycles (loading, saving, connecting, dialogs/sheets) as one sealed phase or nullable-enum slot so illegal combinations are unrepresentable (see `StateManagementConventions.kt` and `docs/context/state-machines.md`). Keep orthogonal concerns as separate fields.
- **Delete dead flags.** A state flag with a reader and no writer must be deleted, not migrated or extended.
- **Dialogs clear before commands dispatch.** A confirmation/discard dialog clears its visibility slot *before* firing its mutating command so the dialog can never outlive the action.
- **Sync `.value` consumers need read-through projections.** When callers read `StateFlow.value` synchronously, project via a read-through flow rather than `stateIn(SharingStarted.Eagerly)` (which introduces an async stale window).
- **Every wake condition of a suspended loop must be an observable signal.** When converting a polling loop to `combine(...).first { ... }` or `snapshotFlow`, ensure every predicate input is a reactive `StateFlow`/`State` (never a plain `var` mutated elsewhere while suspended) and pin the wake predicate with a unit test.
- **Never silently "fix" pinned quirks.** If a doc/KDoc pins a suspected bug or deliberate quirk, preserve it verbatim unless the task explicitly scopes fixing it with pins.

## Composition shape vs behavior (ADR-0009)

- **Do not bundle composition/layout refactors with behavior changes.** Structural UI reshapes (extracting scaffolds, unifying chrome, changing composable signatures) land in their own reviewable commits separate from behavior/logic fixes.

## Compose & runtime performance

- **No per-card effects in scrolling containers.** Never attach `LaunchedEffect`, `DisposableEffect`, or lifecycle observers per item inside `LazyRow`/`LazyColumn`/`LazyVerticalGrid` cards; hoist shared observation to the list/screen host.
- **Keep I/O off the main/composition thread.** Blocking disk, Room, DataStore, or OkHttp calls (including `JellyfinRawRequester` consumers) must dispatch onto `Dispatchers.IO` (injectable for tests), never execute synchronously on the caller's dispatcher or during composition.
- **Tag heterogeneous lazy lists with `contentType`.** Any `Lazy*` container mixing distinct item layouts should provide `contentType` lambdas so Compose can reuse slots.
- **Avoid per-recomposition allocations.** Hoist static modifiers/lambdas/derivations or wrap derived computations in `remember(keys)` / `derivedStateOf` when inputs change more frequently than outputs.
- **Motion is tokens, never literals (ADR-0025).** Animation specs come from `MaterialTheme.motionScheme` or the named motion tokens in designsystem — no `tween`/`spring`/duration literals at call sites (the motion ratchet's allowlist is empty and only shrinks; growing it means amending ADR-0025). The same census discipline covers theme literals: `ThemeTokenRatchetTest` (designsystem `jvmTest`) tables every sanctioned residue with an exact count that only shrinks — a new literal or hand-fold within a censused arm at a screen site fails it, and lowering a count means editing the table in the same commit (arms verify censused shapes only — see the ratchet header for their limits). Material built-in components are never overridden for motion; custom components consume tier-2 interaction tokens. Infinite loops exist only as named loop tokens with a declared static fallback.
- **Suppression is one fold (ADR-0025).** Reduced/performance suppression resolves once (`LocalPerformanceConfig` posture → scheme + guards); call sites never add parallel motion gates. Suppression never applies to functional progress indication or finger-tracked direct manipulation (scrub/drag position follows the pointer 1:1; press/settle morph rides the fast-effects token; video-player chrome/overlay expressive settle rides named player tokens resolved from the level, and transport/seek/gesture feedback never bounces at any level — ADR-0025 video-player amendment P2/P5).
- **Continuous motion reads in draw phase.** Where a pattern allows (the `detailEntrance` precedent), read animated values inside `graphicsLayer`/draw lambdas rather than recomposing per frame, and keep one animation scalar per screen/list — never per lazy item.

## Feature-flag retirement & backup compatibility (ADR-0019)

When removing or graduating an experimental feature flag:
1. Check `ExperimentalStore` / preference specs and keep settings backup/import parsing tolerant of legacy exported keys (unknown or retired keys must not fail restore).
2. Remove stale entries from `ExperimentalSettingsSearchItems` and settings catalog/summaries.
3. Clean up all feature-module gate branches (`FeatureDisabledState`, nav guards, Koin bindings) so no dead gated screens or unused module dependencies remain.

## i18n & Compose string resources

- **Default + 8 locales (`de`, `es`, `fr`, `it`, `ja`, `ko`, `pt`, `zh`) stay in parity.** Either translate new strings across all 9 locale files in the change, or scaffold via `./gradlew propagateStrings` when deferring translation. `PENDING` entries still count as missing under `I18nParityRatchetTest`, and its baseline carries only deliberate accepted gaps (see the `baselineMissingKeys` KDoc), so a deferred key fails CI until it is translated or added to `baselineMissingKeys` as a deliberate accepted gap recorded in its KDoc.
- **Mark non-translatable strings explicitly.** Brand names, URLs, acronyms, and proper nouns take `translatable="false"`; intentionally default-locale-only diff keys use the `diff_` prefix.
- Always verify with `./gradlew checkStrings` after editing `strings*.xml`.

## Test placement (ADR-0006)

- Pure KMP logic → `commonTest`.
- JVM-only seams (threading, `java.time`, file IO, OkHttp `MockWebServer`, repo-wide source ratchets) → `jvmTest`.
- Android actuals / Robolectric Compose & worker suites → `androidHostTest` (ensure the module declares `withHostTest {` so CI picks it up automatically).
- Shared fakes/doubles → `:shared:core:test-fixtures` (test-scoped only).
- Whenever touching `androidMain`: run `<module>:testAndroidHostTest` locally if the module declares `withHostTest {`, or `<module>:compileAndroidMain` for `androidMain`-only modules without a host test lane — do not stop at `jvmTest`.

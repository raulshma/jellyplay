# Architecture context (index)

Orientation for engineers and coding agents working in JellyPlay. `GLOSSARY.md` is the companion vocabulary file (terms, idioms, defect rules), `CODING_STANDARDS.md` holds review-stage judgement standards, and user-facing docs live in `docs/`.

KMP migration is complete: features live in `shared/feature/*` (`commonMain` + platform actuals), core lives in `shared/core/*` (former legacy Android halves are `androidMain` source sets of `:shared:core:ui` / `:shared:core:data`, identical packages, Robolectric suites in `androidHostTest` lanes). The only Android-only module is the `:app` shell, beside `apps/desktop`. Room 3 (`androidx.room3`) runs on android/jvm. DI is Koin-only repo-wide. Paths are relative to repo root.

## Player package↔module anomaly (recorded decision)

Player code lives in two shared modules: `shared/core/player-contract` (engine-agnostic `MediaEngine` contract + engine-shared machinery) and `shared/feature/player-video` (VOD screen, VM, session collaborators).

- **With the three exceptions below, `shared/core/player-contract` `commonMain` files declare package `com.raulshma.jellyplay.feature.player.video.engine`** (zero import churn at the split — do NOT guess `core/data/video/engine/`).
- Three files borrow other packages: `PlayerLifecycleCallbacks` + `RemotePlayableEngine` borrow `com.raulshma.jellyplay.core.data`; `SessionPositionStore` keeps `com.raulshma.jellyplay.feature.player.video` so shared `FakePositionStore` satisfies it without a core→feature edge.
- Grepping by package cannot tell module — the module boundary lives in `shared/core/player-contract/build.gradle.kts`. New contract files keep the canonical feature package.
- `EngineStateChassis` (published flows, reset choreography, `updateConfig` dedup, buffer capacities as ctor params) is contract `commonMain`; `BasePlayerEngine` + `MpvDesktopEngine` extend it — a new published flow is declared once.
- Both shells register nav sections through `shared/feature/shell` (`appSections` + `ShellHostHooks` + registration ledger).

## Domain context docs (read only the doc matching your task)

Every original `CONTEXT.md` section lives verbatim under `docs/context/` so each area fits cleanly in a single read:

| When working on… | Read | Original sections inside |
|---|---|---|
| **Video playback, engines, subtitles, trickplay, SyncPlay** | [`docs/context/playback-video.md`](docs/context/playback-video.md) | Engine layer; Playback session (`PlaybackSession`); Playback source resolution; Direct Play ↔ Transcode; Player subtitles & trickplay; SyncPlay; State slices (`VideoPlayerUiState`) |
| **Audio playback, effects, cast, playback focus, book reader** | [`docs/context/audio-cast-books.md`](docs/context/audio-cast-books.md) | Playback focus (ADR-0004); Audio playback, effects & cast cores (core:data); Book reader (`shared/feature/player-book`) |
| **Local Library (SAF roots), manga/manhwa reader, CB7/CBT/raw folders, Reading Stats, PDF/EPUB upgrades** | [`docs/adr/0027-local-library-and-manga-manhwa-reader.md`](docs/adr/0027-local-library-and-manga-manhwa-reader.md) (Accepted design record; implemented — see its Implementation record) + [`docs/context/audio-cast-books.md`](docs/context/audio-cast-books.md) (Book reader section) + [`docs/book-reader.md`](docs/book-reader.md) (user guide) | LocalBookKeys / `local:*` namespace (D15), Series Reader Profile D12 fold, `PageRegionDecoder` tiling + `ByteBudgetedTileCache` protected viewport, chapter chaining, `ReadingSessionTracker`, PDF scroll/crop/filters, EPUB lightbox/footnotes/fonts |
| **Session identity, repositories, caches, concurrency, network, datastores** | [`docs/context/data-sync-network.md`](docs/context/data-sync-network.md) | Session identity; Core data repositories; Deferred user-data freshness; Concurrency (`shared/core/concurrency`); Library client policy (network); Preference stores (core:datastore) |
| **Feature screens & VMs (Home, Details, Seerr, Library, Live TV, Downloads, Admin, Editor)** | [`docs/context/features-media.md`](docs/context/features-media.md) | Home feature; Details feature; Seerr request state; Library & search filters; Live TV recording & music collections; Downloads & insights; Admin feature (`shared/feature/admin`); Editor feature (`shared/feature/editor`) |
| **Shared UI components, navigation, theme, TV focus, widgets, `:app` shell** | [`docs/context/ui-navigation-app.md`](docs/context/ui-navigation-app.md) | Shared UI vocabulary (core/ui + core/model); Navigation destinations; Theme variants; TV drawer and focus wiring; App widgets (`:app`); App shell (`:app`) |
| **Motion design — Material 3 expressive, system-wide** | [`docs/adr/0025-material3-expressive-motion.md`](docs/adr/0025-material3-expressive-motion.md) (Accepted design record; implemented — see its Implementation record) + [`docs/context/ui-navigation-app.md`](docs/context/ui-navigation-app.md) (Theme variants / Designsystem motion) | Governing decisions 1–20 + video-player amendment P1–P9 (2026-12-20): spec-first staging; RESTRAINED/EXPRESSIVE/INSTANT dial; named motion tokens (one home in designsystem); canonical M3 navigation + progress-driven predictive pop; container-transform fallback rule; two-tier component contract; canonical overlay/list/state/size motion; tempered players (video hybrid-expressive per amendment) + loop tokens; TV tempered / desktop same-kinds; one suppression fold; structural frame budget; shrinking-allowlist ratchet |
| **Settings search/visibility, self-updater, mTLS, What's New, companion plugin** | [`docs/context/settings-plugin-updates.md`](docs/context/settings-plugin-updates.md) | Settings search; Settings platform visibility; Update security & What's New; JellyPlay companion server plugin (ADR 0010) |
| **Sealed phase machines, migration recipe, `ImplicitStateRatchetTest`** | [`docs/context/state-machines.md`](docs/context/state-machines.md) | State machines (landed table, deferred tiers, residue, migration recipe) |
| **Per-machine state registry** | [`docs/context/state-machine-registry.md`](docs/context/state-machine-registry.md) | Every named machine + census clusters: owner, writers/readers, illegal combos, disposition |
| **Rejected/deferred designs & Build/CI architecture** | [`docs/context/decisions-and-ci.md`](docs/context/decisions-and-ci.md) | Rejected designs; Deferred designs; Build & CI |

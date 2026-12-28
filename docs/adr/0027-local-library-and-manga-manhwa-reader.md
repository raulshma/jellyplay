# ADR-0027: Local Library & Manga/Manhwa Reader

- **Status:** Accepted (implemented — 5-round `/grill-me` session confirmed 2026-12-23; all 5 phases landed — see [Implementation record (current state)](#implementation-record-current-state))
- **Date:** 2026-12-23
- **Scope:** `:shared:core:model`, `:shared:core:database`, `:shared:core:datastore`, `:shared:core:data`, `:shared:core:ui`, `:shared:feature:local-library` (new), `:shared:feature:player-book`, `:shared:feature:insights`, `:shared:feature:settings`, `:shared:feature:shell`, `:app`
- **Related ADRs:** [ADR-0003](./0003-local-first-reader-marks.md) (local-first reader marks), [ADR-0006](./0006-test-lane-selection.md) (test-lane selection), [ADR-0013](./0013-distribution-flavor-dimension.md) (store vs fdroid flavors), [ADR-0014](./0014-fdroid-reproducible-binaries.md) (F-Droid reproducibility)

## Context (verified baseline)

Baseline inspected at `JELLY_PLAY_DATABASE_VERSION = 66` ([JellyPlayDatabase.kt](../../shared/core/database/src/commonMain/kotlin/com/raulshma/jellyplay/core/database/JellyPlayDatabase.kt)):

- **Formats:** `BookFormat` ([BookFormat.kt](../../shared/core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/BookFormat.kt)) recognizes `CBZ`, `PDF`, `CBR`, and `EPUB` (`isReflowable = true` only for `EPUB`). `azw`, `azw3`, `mobi`, `cb7`, and `cbt` have no in-app reader today (see [docs/book-reader.md](../book-reader.md)).
- **Comic archive pipeline:** `ComicArchiveDocument` ([ComicArchiveDocument.kt](../../shared/feature/player-book/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/book/ComicArchiveDocument.kt)) wraps `java.util.zip.ZipFile(path.toFile())` (requires a filesystem `File`, not a SAF `content://` URI), filters `jpg/jpeg/png/gif/bmp/webp`, decodes under a fixed `COMIC_MAX_DECODE_EDGE = 4000` cap, and caches pages in a fixed 5-page `PageCache`. `CBR` uses a public `RarEntryReaderFactory` seam so `junrar` (`8.1.2`, UnRAR license) stays bound only on `store` and desktop, never `fdroid`.
- **Paged reader:** `PagedReaderContent` ([PagedReaderContent.kt](../../shared/feature/player-book/src/commonMain/kotlin/com/raulshma/jellyplay/feature/book/PagedReaderContent.kt)) provides `HorizontalPager` (LTR/RTL, `SINGLE`/`DOUBLE` via `SpreadSlots`), per-page pinch/double-tap zoom with settle re-raster (PDF only; comics stay capped at 4000 px), and PDF outline TOC + tick rail. No vertical webtoon strip mode, border crop, color filter, wide-page split, auto-spread, tap-zone presets, orientation lock, or chapter chaining exist.
- **Reader state & preferences:** `ReaderStore` + `ReaderPreferenceSpecs` ([ReaderPreferenceSpecs.kt](../../shared/core/datastore/src/commonMain/kotlin/com/raulshma/jellyplay/core/datastore/reader/ReaderPreferenceSpecs.kt)) hold global reflowable/behavior prefs plus four per-`itemId` JSON maps (`readingDirections`, `readingLayouts`, `perBookAppearance`, `lastCfis`). `ReaderPreferences` exposes one write-through `StateFlow<ReaderPrefsSnapshot>`. `BookReaderViewModel` is ratcheted by `BookReaderViewModelOwnershipTest` (`maxPublicInternalMembers = 45`).
- **Marks & TOC cache:** Room v66 already holds `book_bookmarks`, `book_annotations` (ADR-0003), and `book_toc_cache`, all keyed by opaque string `itemId`.
- **Navigation & signed-out shell:** `Route.BookReader(itemId, jumpHref, jumpPage)` ([NavKey.kt](../../shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/navigation/NavKey.kt)) enters `BookReaderScreen` through `BookSessionLoader`, which currently fetches metadata exclusively via `DetailFeed.getMediaDetail(itemId)`. Shared routes register in `appSections` ([AppSections.kt](../../shared/feature/shell/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/shell/navigation/AppSections.kt)) and are guarded by `RouteSectionTotalityTest`. Unauthenticated users land on `SignedOutAuthHost` ([SignedOutAuthHost.kt](../../shared/feature/shell/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/shell/navigation/SignedOutAuthHost.kt)).
- **Adaptive layout:** `core.ui.adaptive.WindowSizeClass` (`Compact`, `Medium`, `Expanded`) is already used across features.
- **External storage & archive libs:** No SAF `OpenDocumentTree` local library exists, and neither `commons-compress` nor `org.tukaani:xz` is currently in `gradle/libs.versions.toml`.

## Scope contract & non-goals

**In scope (5 phases, CBZ-first):**
1. Local, read-only book/manga/manhwa library in downloads-by-source, local-series, and generic-folder layouts, usable offline and signed out.
2. Best-in-class manga (paged) and manhwa (seamless vertical strip / webtoon) reading experience, optimized for Android smartphones and tablets while keeping `commonMain`/`jvmShared` KMP contracts clean.
3. Raw image folders plus `CB7` and `CBT` archive support with F-Droid-clean dependencies.
4. PDF vertical scroll / night mode / margin crop, EPUB image zoom / footnotes / custom fonts, and cross-source reading statistics & streaks.

**Explicit non-goals:**
- No `mobi`, `azw`, or `azw3` rendering (kept download-only for Jellyfin; skipped/unsupported in the local scanner).
- No writing, moving, renaming, or deleting files inside user-configured SAF folders (strictly read-only).
- No `MANAGE_EXTERNAL_STORAGE` permission.
- No companion-plugin profile sync (`books`/`reader` namespaces) for `local:*` items or local reading stats in this spec (manual JSON backup/export may follow in a future decision).
- No "Continue Reading (Local)" row injected onto the main Jellyfin Home screen.
- No AndroidView-hosted `WebtoonRecyclerView` / `SubsamplingScaleImageView` / native C++ image-decoder NDK stack.
- Desktop and TV feature parity is not required in the initial delivery, though shared KMP contracts must keep both building and working without regressions.

## Vocabulary

| Term | Definition |
| --- | --- |
| **Local Library Root** | A persisted read-only Android SAF `OpenDocumentTree` URI with a user-selected (or auto-detected) **Root Layout Mode**. Device-global across Jellyfin sign-out and server switches. |
| **Root Layout Mode** | `AUTO`, `DOWNLOADS_BY_SOURCE`, `LOCAL_BY_SERIES`, or `GENERIC`. Controls folder depth rules, `_tmp` / `.nomedia` filtering, Source extraction, and `_hash` cleanup. |
| **Local Series** | A grouped collection of **Local Chapters** (one manga/comic/book folder, or a standalone book parent bucket in generic folders). Unique per `(rootId, relativeSeriesPath)` — same-title series under different download sources remain distinct series. |
| **Local Chapter** | A single readable archive (`cbz`/`cbr`/`cb7`/`cbt`), raw image folder, `pdf`, or `epub` indexed under a Local Series. |
| **BookSource** | Sealed reader entry identity: `Jellyfin(itemId)` or `LocalChapter(chapterId)`. Maps to a canonical `bookKey` string (`itemId` vs `local:<chapterId>`) for marks, TOC cache, and stats. |
| **Series Reader Profile** | Per-series reader settings (reading mode, layout, cover offset, fit, border crop, color filter, tap-zone preset, webtoon width/gap, zoom lock) shared by all chapters in that series unless overridden per chapter. |
| **Reading Mode** | `PAGED_LTR`, `PAGED_RTL`, `WEBTOON` (gapless continuous vertical strip), or `WEBTOON_GAPS` (vertical strip with configurable gap). |
| **Chapter Transition** | Seamless interstitial card at the boundary of Chapter N that preloads Chapter N+1 and advances on scroll/tap past the end. |
| **Reading Session** | Active foreground reading interval in `BookReaderScreen` (paused on background or 2 minutes idle) recorded for both local and Jellyfin books. |

## Settled decisions (D1–D16)

1. **D1 — Three pillars, CBZ-first phasing:** Deliver full target architecture across local library, manga/manhwa reader, and EPUB/PDF/stats upgrades in 5 shippable phases, prioritizing CBZ zero-copy core and manga/manhwa reading before extra archive containers (`CBT`/`CB7`/raw) and EPUB/PDF/stats.
2. **D2 — Dedicated device-global Room tables + `local:<id>` namespace:** Local library state lives in dedicated Room tables (`local_library_roots`, `local_series`, `local_chapters`, metrics/cover caches, `reading_sessions`) rather than overloading `offline_media` or Jellyfin `UserData`. Reader marks (`book_bookmarks`, `book_annotations`), `book_toc_cache`, and reader prefs reuse existing string-keyed seams via the `local:<chapterId>` namespace. State is device-global: signing out or switching Jellyfin servers never hides or wipes local folders or progress.
3. **D3 — Read-only SAF + zero-copy `SeekableByteChannel`:** Access external folders exclusively via SAF `OpenDocumentTree` with persisted URI permissions. Open CBZ (and seekable CBT/CB7 where applicable) zero-copy via `ContentResolver.openFileDescriptor(uri, "r")` → `FileChannel` (`SeekableByteChannel`) backed by Apache Commons Compress (`apache-2.0`) and `org.tukaani:xz` (`0BSD`). Fall back to an app-cache temp copy only when a SAF provider returns a non-seekable fd (e.g., cloud storage providers).
4. **D4 — Sequential/solid archive extraction cache:** Zero-copy random access applies to CBZ and raw image folders. Sequential/solid `CBT` and `CB7` archives extract active chapter entries into a bounded LRU disk cache in app cache dir (default **512 MB** max, evicting least-recently-used chapters) rather than re-decompressing from offset 0 per page.
5. **D5 — Explicit per-root layout modes + source-grouped/local rules without cross-source merging:** Support `AUTO`, `DOWNLOADS_BY_SOURCE` (`downloads/<Source>/<Series>/<Chapter>_hash.cbz` or raw image folder), `LOCAL_BY_SERIES` (`local/<Series>/<Chapter>.cbz` or raw image folder, `cover.*`, `ComicInfo.xml`), and `GENERIC` (nested folders for CBZ/CBR/CB7/CBT/PDF/EPUB). Skip `_tmp` and `.nomedia`. Show Source as a badge/filter; never auto-merge identically titled series across different download sources.
6. **D6 — Chapter naming, numbering, and default sort:** In `DOWNLOADS_BY_SOURCE` (and `AUTO` when matched), strip trailing `_hash` suffixes for display. Determine sort order using `ComicInfo.xml` `<Volume>`/`<Number>` → regex fallback supporting decimals (`12.5`) → digit-aware natural filename sort. Default chapter order is **ascending** (oldest first) with a per-series toggle to descending.
7. **D7 — Incremental scan, unavailable roots, and safe removal:** Re-index incrementally on app launch/resume and on pull-to-refresh using a `size + lastModified` fingerprint. Never wipe history when a SAF root is revoked or SD card unmounted: mark it *Unavailable / Re-link*. Removing a root in Settings prompts with two choices: *"Remove folder (keep reading history)"* (default) vs *"Also delete progress & bookmarks"* (disk files are never touched).
8. **D8 — Cover & metrics caching in app cache only:** Series covers prefer `cover.*` in the series folder and fall back to page 0 of the first chapter, stored as downsampled thumbnails in app cache. Per-chapter page dimensions and border-crop rects are cached in an evictable Room table so reopening a chapter has zero layout jump and zero re-scan.
9. **D9 — Conditional Local Library tab + signed-out entry:** Hide the Local Library top-level tab until at least one root is configured (added via **Settings → Local Library** or the *"Browse local files"* entry on `SignedOutAuthHost`). The signed-out path works with zero Jellyfin server accounts; signing in exposes the exact same device-global library. Jellyfin Home remains Jellyfin-only; **Continue Reading** sits at the top of Local Library.
10. **D10 — Pure Compose Webtoon engine with whole-strip zoom & region tiling:** Implement vertical strip reading in pure Compose `LazyColumn` (gapless zero-spacing items) wrapped in a container-level zoom/pan transform (whole-strip `WebtoonFrame` behavior — zoom persists seamlessly across panel boundaries) + disable-zoom-out lock. Combine header-only dimension probing (exact placeholder heights, zero jump), vertical `BitmapRegionDecoder` tiling (viewport-width tiles, fixing the 4000 px blur and preventing OOM / `GL_MAX_TEXTURE_SIZE` hits on 20,000 px+ strips), fallback full decode for animated/non-region-decodable formats, and a byte-budgeted LRU tile cache + neighbor prefetch.
11. **D11 — GPU color filters & background image processing:** Apply grayscale, invert, sepia, warmth/contrast, AMOLED pure-black background, and custom dim via Compose GPU `ColorFilter` / overlay layers so static page bitmaps remain `Bitmap.Config.HARDWARE`. Compute white/black border auto-crop bounding boxes on `Dispatchers.Default` and cache them per chapter. Auto-split wide double-page scans on portrait phones, while keeping them full-width spanning both halves in tablet double-page spreads.
12. **D12 — Scoped reader inheritance + auto-detection:** Settings resolve strictly in order: `Per-chapter override → Series Reader Profile → Metadata/aspect heuristic → Global default`. Auto-detection reads `ComicInfo.xml` (`<Manga>YesAndRightToLeft</Manga>` → `PAGED_RTL`, `<Web>Yes</Web>` → `WEBTOON`) and falls back to average page aspect ratio (`height / width > 2.0` → `WEBTOON`) when no explicit user override exists.
13. **D13 — Chapter chaining across local and Jellyfin 12+ series:** Use a seamless **Chapter Transition** interstitial (scroll/tap past end of Chapter N → Chapter N+1) with background preloading of the next chapter. Local series resolve siblings from `local_chapters`. Jellyfin books chain siblings when the server exposes a shared Series/`parentId` (Jellyfin 12+); flat/standalone Jellyfin books disable auto-transition cleanly without filename guessing.
14. **D14 — Tablet/foldable & phone ergonomics:** Auto-spread on tablets/foldables (`Single` in portrait → `Double` in landscape), cover-offset toggle (shift spreads by 1), optional center gutter shadow, webtoon max-width / side-padding centering slider on large screens, centered/bounded floating reader pill chrome on `WindowSizeClass.Expanded`, two-pane Local Library / Series detail on `Expanded`, tap-zone presets (L-shaped, Edge, Kindle, Left-handed, Disabled) + invert + pan-to-turn-page while zoomed, configurable auto-mark-read on last page, volume/keyboard/stylus bindings, orientation lock (Portrait/Landscape/Free), and keep-screen-on.
15. **D15 — Install-local scope (no plugin sync yet):** Local library progress, series profiles, and reading stats stay install-local. `local:*` IDs must never enter Jellyfin progress outbox or companion-plugin profile sync namespaces.
16. **D16 — Cross-source Reading Stats + PDF & EPUB upgrades:** Track active foreground reading sessions (paused on background or 2 min idle), pages/chapters finished, and daily streaks for **both** local and Jellyfin books in one local Room table. Surface a Reading Stats entry card in Local Library **and** expose the full stats view (styled after `shared/feature/insights`) from Insights even when zero local folders are configured. Upgrade PDF with continuous vertical scroll, dark/invert/tint night mode, and margin crop; upgrade EPUB with tap-to-zoom illustrations, footnote popup sheets, and custom user `.ttf`/`.otf` fonts.

---

## Technical implementation specification

### 1. Module graph & KMP boundaries

```text
:shared:core:model         ← BookSource, BookFormat (+ CB7/CBT), LocalLibrary models, ComicInfo, ReadingMode enums (if shared across modules)
:shared:core:database      ← Room v68+ entities, DAOs, migrations
:shared:core:datastore     ← ReaderPreferenceSpecs extensions (series/chapter maps, new knobs)
:shared:core:data          ← LocalLibraryRepository, LocalLibraryScanner seam, ReadingStatsRepository, BookSourceKey helper
:shared:core:ui            ← Route.LocalLibrary, Route.LocalSeriesDetail, Route.LocalLibrarySettings, Route.ReadingStats, extended Route.BookReader
:shared:feature:local-library (NEW) ← Grid, filters, Series detail, adaptive two-pane UI, root management UI, Reading Stats card
:shared:feature:player-book ← BookSource session loader, Archive/Folder/Channel document engines, Webtoon + Paged + PDF + EPUB upgrades, ReadingSessionTracker
:shared:feature:insights   ← Entry row/navigation to Reading Stats screen
:shared:feature:settings   ← Settings → Local Library entry
:shared:feature:shell      ← Register localLibrarySection in AppSections; add local browse route/entry to SignedOutAuthHost; conditional tab visibility
:app                       ← Android SAF picker, ContentResolver FD opener, BitmapRegionDecoder actual, onTrimMemory hook, Work/resume scan trigger, custom font picker
```

- **Build & CI guardrails:** Register `:shared:feature:local-library` in `settings.gradle.kts` using `id("jellyplay.kmp.library.compose")`. Per `AGENTS.md`, `SharedModuleCiLaneGuardTest` derives CI lanes from included `:shared:*` modules automatically — do not hand-maintain task lists in `.github/workflows/kmp-build.yml`.
- **Route backwards compatibility:** Keep `Route.BookReader(itemId: String, jumpHref: String? = null, jumpPage: Int? = null, localChapterId: String? = null)` (or parse `BookSource.fromRoute(itemId, localChapterId)` with canonical `bookKey`: Jellyfin → `itemId`, Local → `"local:$chapterId"`). Existing Jellyfin call sites compile unchanged.
- **Canonical key helper:** Define `LocalBookKeys` once in `:shared:core:model` (`const val PREFIX = "local:"`, `forChapter(id)`, `isLocal(key)`, `chapterIdOrNull(key)`). Every consumer checks `LocalBookKeys` — never raw `startsWith("local:")` literals.
- **Signed-out host contract:** Add `"Browse local files"` on `SignedOutAuthHost`'s `ServerList` route, pushing `Route.LocalLibrary` (plus `Route.LocalSeriesDetail`, `Route.LocalLibrarySettings`, `Route.BookReader`, `Route.ReadingStats`) onto the signed-out `NavDisplay` via a shared `localLibrarySection` + `bookReaderSection` builder (registered once per host; `RouteSectionTotalityTest` stays green in `appSections`). Back from `Route.LocalLibrary` returns to `ServerList`; signing in swaps to the authenticated shell with the exact same Room-backed library.
- **ViewModel ownership guard:** `BookReaderViewModelOwnershipTest` caps `BookReaderViewModel` at `≤ 45` public+internal members. All new reader behavior (region tiling, border crop, chapter chaining, input presets, reading-session tracking, stats reporting, PDF/EPUB additions) lives in extracted collaborators wired through constructor hooks/lambdas — never inline on the VM.

### 2. Room schema specification (schema versions: `67`, then `68`)

Bump `JELLY_PLAY_DATABASE_VERSION` from `66` to `67` with a contiguous `Migration(66, 67)` registered in `allMigrations` (pinned by `allMigrations_coversContiguousRange`), exporting `67.json`. Version `68` (`Migration67To68`) is a value-only rename of the persisted layout tokens to `DOWNLOADS_BY_SOURCE` / `LOCAL_BY_SERIES`; the schema shape is unchanged.

#### `local_library_roots`
| Column | Type | Notes |
| --- | --- | --- |
| `id` | `TEXT PK` | Stable UUID |
| `treeUri` | `TEXT NOT NULL UNIQUE` | Persisted SAF tree URI string |
| `displayName` | `TEXT NOT NULL` | User-editable label (defaults to folder display name) |
| `layoutMode` | `TEXT NOT NULL` | `AUTO` / `DOWNLOADS_BY_SOURCE` / `LOCAL_BY_SERIES` / `GENERIC` |
| `detectedLayout` | `TEXT NULL` | Last resolved layout when `layoutMode = AUTO` |
| `status` | `TEXT NOT NULL` | `AVAILABLE` / `UNAVAILABLE` / `PERMISSION_REVOKED` |
| `detached` | `INTEGER NOT NULL DEFAULT 0` | `1` when user chose *"Remove folder (keep reading history)"* |
| `lastIndexedAtMs` | `INTEGER NULL` | Last completed scan epoch ms |
| `addedAtMs` | `INTEGER NOT NULL` | Creation timestamp |

#### `local_series`
| Column | Type | Notes |
| --- | --- | --- |
| `id` | `TEXT PK` | Stable hash of `(rootId, relativePath)` — preserved across re-links if root is re-attached to the same relative layout |
| `rootId` | `TEXT NOT NULL` | FK-logical link to `local_library_roots.id` (no CASCADE so history-preserving remove works cleanly) |
| `relativePath` | `TEXT NOT NULL` | Normalized POSIX path under root |
| `sourceName` | `TEXT NULL` | Download source dir name (e.g. `MangaDex`) for `DOWNLOADS_BY_SOURCE` |
| `title` | `TEXT NOT NULL` | `ComicInfo.xml` `<Series>` / `<Title>` else folder name |
| `summary` | `TEXT NULL` | From `ComicInfo.xml` |
| `authors` | `TEXT NULL` | JSON/comma-joined `<Writer>`, `<Penciller>`, `<Inker>`, `<Colorist>` |
| `genres` | `TEXT NULL` | Comma-separated `<Genre>` |
| `tags` | `TEXT NULL` | Comma-separated `<Tags>` |
| `statusText` | `TEXT NULL` | Optional status metadata if present |
| `languageIso` | `TEXT NULL` | From `<LanguageISO>` |
| `comicInfoManga` | `TEXT NULL` | Raw `<Manga>` tag (`Yes`, `YesAndRightToLeft`, `No`, etc.) |
| `comicInfoWeb` | `INTEGER NOT NULL DEFAULT 0` | `1` if `<Web>Yes</Web>` |
| `coverCacheKey` | `TEXT NULL` | App-cache filename for thumbnail |
| `coverFingerprint` | `TEXT NULL` | Source `cover.*` or chapter-0 fingerprint |
| `sortDescending` | `INTEGER NOT NULL DEFAULT 0` | Per-series chapter list order (`0` = asc default) |
| `lastReadAtMs` | `INTEGER NULL` | Drives Continue Reading sort |
| `lastReadChapterId` | `TEXT NULL` | Quick resume target |
| `missing` | `INTEGER NOT NULL DEFAULT 0` | `1` when disappeared on disk or root detached/unavailable |
| `UNIQUE(rootId, relativePath)` | | Prevents duplicate series under one root |

Indices: `(rootId, missing)`, `(sourceName)`, `(lastReadAtMs)`.

#### `local_chapters`
| Column | Type | Notes |
| --- | --- | --- |
| `id` | `TEXT PK` | Stable hash of `(seriesId, relativePath)` |
| `seriesId` | `TEXT NOT NULL` | Links to `local_series.id` |
| `relativePath` | `TEXT NOT NULL` | Relative path under root (file or raw image dir) |
| `documentUri` | `TEXT NOT NULL` | Last resolved SAF document URI |
| `format` | `TEXT NOT NULL` | `CBZ` / `CBR` / `CB7` / `CBT` / `RAW_DIR` / `PDF` / `EPUB` |
| `rawFileName` | `TEXT NOT NULL` | Original file or folder name |
| `displayTitle` | `TEXT NOT NULL` | Cleaned title (`_hash` stripped when applicable; prefers `ComicInfo.xml` `<Title>`) |
| `volumeNumber` | `REAL NULL` | Parsed from `ComicInfo.xml` `<Volume>` or filename regex |
| `chapterNumber` | `REAL NULL` | Parsed from `ComicInfo.xml` `<Number>` or filename regex (supports `12.5`) |
| `sortOrder` | `INTEGER NOT NULL` | Precomputed ascending rank inside series |
| `sizeBytes` | `INTEGER NOT NULL` | Fingerprint component (sum for `RAW_DIR`) |
| `lastModifiedMs` | `INTEGER NOT NULL` | Fingerprint component (max mtime for `RAW_DIR`) |
| `pageCount` | `INTEGER NOT NULL DEFAULT 0` | Populated lazily on probe/open |
| `positionTicks` | `INTEGER NOT NULL DEFAULT 0` | Same `BookProgressPolicy` encoding (page × 10,000 or percent × 10,000,000) |
| `isRead` | `INTEGER NOT NULL DEFAULT 0` | Manual or auto-mark-read state |
| `lastReadAtMs` | `INTEGER NULL` | Last open/progress timestamp |
| `readAtMs` | `INTEGER NULL` | Completion timestamp |
| `missing` | `INTEGER NOT NULL DEFAULT 0` | Disappeared or detached |
| `UNIQUE(seriesId, relativePath)` | | Prevents duplicate chapter rows |

Indices: `(seriesId, sortOrder)`, `(seriesId, isRead)`, `(lastReadAtMs)`.

#### `local_page_metrics_cache` (evictable cache table)
| Column | Type | Notes |
| --- | --- | --- |
| `bookKey` | `TEXT NOT NULL` | `local:<chapterId>` (or Jellyfin `itemId`) |
| `fingerprint` | `TEXT NOT NULL` | Invalidates automatically when file changes |
| `pageIndex` | `INTEGER NOT NULL` | 0-based page/entry index |
| `widthPx` | `INTEGER NOT NULL` | Intrinsic pixel width (from header probe) |
| `heightPx` | `INTEGER NOT NULL` | Intrinsic pixel height |
| `cropLeft` | `INTEGER NULL` | Cached auto-crop rect (`NULL` = not yet scanned) |
| `cropTop` | `INTEGER NULL` | |
| `cropRight` | `INTEGER NULL` | |
| `cropBottom` | `INTEGER NULL` | |
| `updatedAtMs` | `INTEGER NOT NULL` | Drives LRU eviction |
| `PRIMARY KEY(bookKey, pageIndex)` | | |

#### `reading_sessions` (cross-source: Local + Jellyfin)
| Column | Type | Notes |
| --- | --- | --- |
| `id` | `TEXT PK` | UUID |
| `bookKey` | `TEXT NOT NULL` | `itemId` or `local:<chapterId>` |
| `sourceKind` | `TEXT NOT NULL` | `LOCAL` / `JELLYFIN` |
| `seriesKey` | `TEXT NULL` | `local_series.id` or Jellyfin `seriesId` |
| `titleSnapshot` | `TEXT NOT NULL` | Display fallback if item removed later |
| `format` | `TEXT NOT NULL` | `CBZ` / `CBR` / `CB7` / `CBT` / `RAW_DIR` / `PDF` / `EPUB` |
| `startedAtMs` | `INTEGER NOT NULL` | Session start UTC epoch ms |
| `endedAtMs` | `INTEGER NOT NULL` | Last active tick UTC epoch ms |
| `activeDurationMs` | `INTEGER NOT NULL` | Sum of active intervals (excludes background & ≥ 2 min idle) |
| `localDayKey` | `INTEGER NOT NULL` | `YYYYMMDD` in device local timezone at session start (for streak queries) |
| `pagesTurned` | `INTEGER NOT NULL DEFAULT 0` | Count of distinct page/scroll transitions |
| `completedChapter` | `INTEGER NOT NULL DEFAULT 0` | `1` if finished during this session |

Indices: `(localDayKey)`, `(bookKey)`, `(startedAtMs)`.

#### Root removal semantics (transactional)
- **Option A (default — *"Remove folder (keep reading history)"*):** Set `local_library_roots.detached = 1`, `status = 'UNAVAILABLE'`, and `missing = 1` on child `local_series` / `local_chapters`. Retain all progress, `book_bookmarks`, `book_annotations`, `reading_sessions`, and `Series Reader Profile` entries. If the user later re-adds the same `treeUri`, re-attach (`detached = 0`, match rows by `relativePath`) and restore history seamlessly.
- **Option B (*"Also delete progress & bookmarks"*):** In one transaction, delete child `local_chapters`, `local_series`, `local_library_roots`, and matching `book_bookmarks` / `book_annotations` / `book_toc_cache` / `local_page_metrics_cache` rows for `bookKey = 'local:' || chapterId`, plus clear matching keys from `ReaderStore` maps and thumbnail files. (`reading_sessions` retain their `titleSnapshot` for historical streak accuracy, unless future UX explicitly offers wiping stats.) Neither option ever touches disk files.

### 3. Archive I/O, SAF access & scanner specification

#### 3.1 New dependencies (F-Droid clean, verify licenses at Gradle integration)
- `org.apache.commons:commons-compress` (Apache-2.0):
  - `org.apache.commons.compress.archivers.zip.ZipFile` over `SeekableByteChannel` for zero-copy random-access **CBZ**.
  - `TarArchiveInputStream` for **CBT**.
  - `SevenZFile` over `SeekableByteChannel` for **CB7**.
- `org.tukaani:xz` (0BSD / Public Domain): LZMA/LZMA2 codec required by `commons-compress` `SevenZFile`.
- `CBR` continues using the existing `RarEntryReaderFactory` seam (`junrar` store/desktop only; unbound on `fdroid`).
- Keep `BookFormat` extended cleanly (`CB7("cb7", false)`, `CBT("cbt", false)`) and introduce `LocalEntryFormat` (or `ComicContainerKind`) so `RAW_DIR` doesn't pretend to have a file extension on Jellyfin servers.

#### 3.2 `BookContentChannel` & `PageSource` seams (`jvmShared` + `androidMain`)
- **`PageSource`** (promoted out of `private` in `ComicArchiveDocument.kt` to `internal`):
  - `val pageCount: Int`, `val pageEntryNames: List<String>`
  - `fun readBytes(pageIndex: Int): ByteArray?`
  - `fun openEntryStream(pageIndex: Int): InputStream?` (for header-only dimension probe & `BitmapRegionDecoder` without loading full compressed bytes twice where supported)
  - `fun readComicInfoXml(): ByteArray?` (reads `ComicInfo.xml` case-insensitively at archive root when present)
  - `override fun close()`
- **Backends:**
  1. `CbzChannelPageSource` (Phase 1): `ContentResolver.openFileDescriptor(uri, "r")` → `FileInputStream(pfd.fileDescriptor).channel` (seekable check via `channel.size()` / `position()`). Non-seekable fallback streams once into app cache temp file (LRU-evicted) and opens `ZipFile(file)`. On local `java.io.File` paths (Jellyfin offline/cache + desktop), opens `FileChannel.open(path, READ)`.
  2. `RawDirPageSource` (Phase 4): Child image SAF URIs (or `File` entries) sorted via `ComicArchiveDocument.naturalCompare`; zero-copy `openInputStream` / `openFileDescriptor`.
  3. `CbtExtractionPageSource` & `Cb7ExtractionPageSource` (Phase 4): Extract image entries + `ComicInfo.xml` into `<cacheDir>/local-archive-extract/<chapterId>-<fingerprint>/` managed by a single `ArchiveExtractionCache` (512 MB default LRU cap, atomic write-then-rename marker `.complete`, safe cleanup on corrupt/interrupted extract).
  4. `RarPageSource` (existing): Continues riding `RarEntryReaderFactory` (store/desktop only; temp copy only if SAF fd isn't seekable for junrar).

#### 3.3 Scanner & layout rules (`LocalLibraryScanner`)
1. **Enumerate via `DocumentsContract.buildChildDocumentsUriUsingTree`** (avoid slow per-file `DocumentFile.fromTreeUri().listFiles()` wrappers — direct `ContentResolver.query` projection for `DOCUMENT_ID`, `DISPLAY_NAME`, `MIME_TYPE`, `SIZE`, `LAST_MODIFIED` is 10–50× faster on Android SAF with thousands of chapters).
2. **Global skips:** Ignore dotfiles (`.nomedia`, `.DS_Store`), entries ending with `_tmp` (incomplete downloads), and unsupported extensions (`mobi`, `azw`, `azw3`, `txt`, etc.).
3. **Layout resolution when `layoutMode = AUTO`:**
   - Root folder named `downloads` (case-insensitive) OR contains ≥ 2-level `<Source>/<Series>/<Chapter>` where chapters carry `_<hex/alnum>` suffixes or raw image dirs → `DOWNLOADS_BY_SOURCE`.
   - Root folder named `local` (case-insensitive) OR contains `<Series>/<Chapter>` with `cover.*` / `ComicInfo.xml` → `LOCAL_BY_SERIES`.
   - Otherwise → `GENERIC`.
4. **Hierarchy rules:**
   - **`LOCAL_BY_SERIES`:** Depth 1 = Series folder (skip standalone files at depth 1 only if unsupported; otherwise group standalone books under an implicit single-book series matching filename). Depth 2 = chapter archives (`cbz`/`cbr`/`cb7`/`cbt`/`pdf`/`epub`) or raw image folder (a directory containing ≥ 1 image entry and no nested chapter archives). Read `cover.(jpg|jpeg|png|webp)` and `ComicInfo.xml` at series root.
   - **`DOWNLOADS_BY_SOURCE`:** Depth 1 = `sourceName` folder. Depth 2 = Series folder (unique key includes `sourceName` path so two sources never merge). Depth 3 = chapter archives or raw image folders. Ignore `_tmp` siblings.
   - **`GENERIC`:** Walk nested directories; any directory containing readable archives/books (or raw image leaves) becomes a Series (preserving nested volume path in `volumeNumber`/title context when a folder holds sub-volume dirs).
5. **Incremental fingerprinting:** Compare `(sizeBytes, lastModifiedMs)` against existing `local_chapters` row. Skip archive open, `ComicInfo.xml` parse, and cover extraction for unchanged rows. After scanning a root, mark unseen rows `missing = 1` (never delete automatically; only explicit root-delete option B deletes).
6. **`ComicInfo.xml` parser (`jvmShared`, pure `XmlPullParser`/SAX with XXE disabled):**
   - Extract: `Title`, `Series`, `Summary`, `Writer`, `Penciller`, `Inker`, `Colorist`, `Genre`, `Tags`, `Volume`, `Number`, `Count`, `Manga`, `Web`, `Year`, `Month`, `Day`, `LanguageISO`, `Notes`.
   - Precedence: series-root `ComicInfo.xml` supplies series metadata; embedded `ComicInfo.xml` in the first chapter supplies fallback series metadata when no root file exists; each chapter's embedded `ComicInfo.xml` supplies chapter `<Title>`, `<Volume>`, `<Number>`.
7. **Display title & chapter number parsing (pure, `commonTest`-pinned):**
   - In `DOWNLOADS_BY_SOURCE` mode, strip trailing `_[a-zA-Z0-9]{6,}$` (before extension) when it looks like a source-download hash (never strip ordinary numeric suffixes like `_01`).
   - Parse `<Volume>` / `<Number>` from `ComicInfo.xml` first, then regex (`(?:vol\.?|v)\s*(\d+(?:\.\d+)?)` and `(?:ch\.?|chapter|ep\.?|c|#)\s*(\d+(?:\.\d+)?)`, falling back to trailing standalone decimal/number), then `ComicArchiveDocument.naturalCompare`.
8. **Cover thumbnail pipeline:**
   - Check series-root `cover.(jpg|jpeg|png|webp)` first; if absent, extract page 0 of the lowest-ordered chapter archive/folder.
   - Decode downsampled (`maxEdge = 600 px`) to JPEG/WebP in `<cacheDir>/local-covers/<seriesId>.webp` keyed by `coverFingerprint`. Never block the initial scan UI: publish series rows immediately and fill covers asynchronously with bounded concurrency (2–3 workers).

### 4. Reader settings & scoped inheritance

Extend `ReaderPreferenceSpecs` (respecting `ReaderSpecDerivationTest` — one row per key, static reset list, JSON-encoded maps):

- **New enums (in `core:datastore/reader`):**
  - `ComicReadingMode { PAGED_LTR, PAGED_RTL, WEBTOON, WEBTOON_GAPS }`
  - `AutoSpreadMode { OFF, LANDSCAPE_ONLY, ALWAYS }`
  - `ColorFilterPreset { NONE, GRAYSCALE, SEPIA, INVERT, CUSTOM }`
  - `TapZonePreset { L_SHAPED, EDGE, KINDLISH, LEFT_HANDED, DISABLED }`
  - `OrientationLock { FREE, PORTRAIT, LANDSCAPE }`
  - `ReaderBackground { BLACK, DARK_GRAY, WHITE, AUTO }` (`BLACK` = AMOLED pure black)
- **New preference rows:**
  - Global defaults: default `ComicReadingMode`, default `AutoSpreadMode`, `tapZonePreset`, `invertTapZones`, `panToTurnPage`, `autoCropBorders`, `splitWidePages`, `webtoonSidePaddingPct` (0–35%), `webtoonGapDp` (0–24), `webtoonDisableZoomOut`, `coverOffsetDefault`, `gutterShadow`, `background`, `colorFilterPreset`, `colorFilterWarmth`, `colorFilterContrast`, `orientationLock`, `keepScreenOn`, `autoMarkReadOnLastPage`, `autoMarkReadThresholdPct` (default 95), `showChapterTransition`, `preloadNextChapter`, `customEpubFonts` (JSON list of imported app-internal font refs).
  - Scoped maps (single atomic JSON write per map, matching existing `EncodedMapPreference` pattern):
    - `reader_series_profiles`: `Map<seriesKey, SeriesReaderProfile>` (nullable axes — unset inherits global/heuristic).
    - `reader_chapter_overrides`: `Map<bookKey, SeriesReaderProfile>` (nullable axes — unset inherits series profile).
- **One resolution fold (`resolveEffectiveComicProfile`, `commonTest`-pinned):**
  ```text
  chapterOverride.<axis>
    ?: seriesProfile.<axis>
    ?: autoDetected.<axis>   // ComicInfo <Manga>YesAndRightToLeft</Manga> → PAGED_RTL;
                             // <Web>Yes</Web> or avg(height/width) > 2.0 → WEBTOON
    ?: globalDefault.<axis>
  ```
- **Single-snapshot invariant:** `ReaderPreferences.snapshot` remains the single `StateFlow<ReaderPrefsSnapshot>` read by the reader; `attach(bookKey, seriesKey, autoHint)` re-points routing. Existing `readingDirections` / `readingLayouts` migrate read-compatibly (treated as chapter overrides when present, never silently discarded).

### 5. Manga & manhwa rendering pipeline

#### 5.1 Header-only dimension prober (`PageDimensionProber`)
- Probes intrinsic `(widthPx, heightPx)` from image headers only (on Android: `BitmapFactory.Options().apply { inJustDecodeBounds = true }` over `openEntryStream`; fallback to full header parse on JVM) — zero pixel allocation.
- Writes rows to `local_page_metrics_cache` on `Dispatchers.IO`.
- Computes the **aspect-ratio heuristic** lazily once the first N sample pages (e.g., up to 5 non-cover pages) are probed: median/mean `height / width > 2.0` signals `WEBTOON`.

#### 5.2 Tiled region decoder & byte-budgeted LRU cache
- **Seam (`commonMain`):**
  - `ComicTileKey(pageIndex, tileTopPx, tileHeightPx, targetWidthPx, splitHalf: SplitHalf)` where `SplitHalf { FULL, LEFT, RIGHT }`.
  - `PageRegionDecoder`: `suspend fun decodeRegion(key: ComicTileKey): ImageBitmap?` + `fun supportsRegionDecode(pageIndex): Boolean`.
- **Android actual (`androidMain`):**
  - Uses `BitmapRegionDecoder` (JPEG, PNG, WebP, HEIF where platform supports) for any page where `heightPx > TILE_SPLIT_THRESHOLD_PX` (default `2048` px) or zoomed past base scale.
  - Vertical strip tiles default to `1024–1536` px logical height at viewport display width (DPR-scaled, appropriate `inSampleSize` power-of-two).
  - Always requests `Bitmap.Config.HARDWARE` when no CPU pixel operation is pending — GPU `ColorFilter` keeps hardware bitmaps intact without software copies.
  - Non-region-decodable formats (GIF, BMP, fallback errors) use full bounded decode (`inSampleSize` capped safely under `GL_MAX_TEXTURE_SIZE`, e.g., 4096 px).
- **Cache (`ByteBudgetedTileCache`, `commonTest`-pinned eviction):**
  - Replaces `ComicArchiveDocument`'s fixed 5-page `PageCache` for tiled/comic rendering.
  - Default budget: `min(1/6 of app memoryClass, 192 MB)` on Android (injected knob for tests & desktop).
  - Tracks exact byte footprint (`allocationByteCount` on Android). Responds to `ComponentCallbacks2.onTrimMemory` by trimming to 50% (moderate) / clearing off-screen entries (critical).
  - Prefetches next/previous viewport-worth of tiles sequentially on `Dispatchers.IO` / `Dispatchers.Default`.

#### 5.3 Webtoon / Manhwa renderer (`WebtoonReaderContent.kt`)
- Pure Compose `LazyColumn` with `Arrangement.spacedBy(gapDp)` (`0.dp` in `WEBTOON`, user-configured in `WEBTOON_GAPS`), stable `key = { it }`, and centered horizontal padding (`webtoonSidePaddingPct` / max readable width clamp on `WindowSizeClass.Expanded` tablets).
- **Exact placeholder height:** Each page item reserves `aspectRatio(widthPx / heightPx)` immediately from `local_page_metrics_cache` (neutral fallback ratio until probed), eliminating scroll jump on decode.
- **Container-level whole-strip zoom (`WebtoonZoomContainer`):** Wraps the entire `LazyColumn` in a gesture/transform box (`graphicsLayer` scale + horizontal pan + vertical pass-through when at edge / 1×), mirroring whole-strip `WebtoonFrame` behavior:
  - Pinching zooms the whole strip smoothly across panel boundaries.
  - Double-tap toggles `1× ↔ 2×` (animated under M3 motion scheme).
  - `webtoonDisableZoomOut = true` clamps minimum scale to `1.0f`.
- **Progress reporting:** First/most-visible item index updates `currentPage` → `BookProgressPolicy.pageToTicks(page)` + triggers chapter-end transition detection when scrolling past the final item's bottom threshold.
- **Fast scroll & settle:** Debounce high-res tile upgrades briefly during rapid flings so frames stay locked to 60/120 Hz.

#### 5.4 Paged Manga renderer upgrades (`PagedReaderContent.kt`)
- **Auto-spread:** Pure fold `effectiveLayout(autoSpreadMode, userLayout, isLandscape, isExpanded)` drives `SpreadSlots` (`SINGLE` in portrait/phone → `DOUBLE` in landscape/tablet when `LANDSCAPE_ONLY`).
- **Cover offset:** `SpreadSlots` gains `coverOffset: Boolean` (default `true` = cover alone, `(1,2), (3,4)`; `false` = `(0,1), (2,3)` or shift-by-1).
- **Wide-page handling (`SplitWidePagesPolicy`, `commonTest`-pinned):**
  - Classify a page as wide when `widthPx / heightPx > WIDE_PAGE_ASPECT_RATIO` (default `1.2`).
  - **In `SINGLE` mode with `splitWidePages = true`:** Synthesize two virtual slots (`LEFT` and `RIGHT` halves, ordered RTL first for `PAGED_RTL`, LTR first for `PAGED_LTR`) via `PageRegionDecoder` — zero bitmap duplication.
  - **In `DOUBLE` mode:** Place a wide page alone spanning the full spread width (never squeeze it into half a tablet screen).
- **Gutter shadow:** Optional subtle center vertical gradient overlay between paired spread pages in `DOUBLE` mode.

#### 5.5 GPU Color filters & border auto-crop
- **`ReaderColorFilterPolicy` (`commonMain`):** Maps `ColorFilterPreset` + warmth + contrast to a single Compose 4×5 `ColorMatrix` applied via `ColorFilter.colorMatrix` on page `Image`s (`NONE` = null / zero cost). `AMOLED` pure black renders `#000000` behind pages; dim overlay remains above pages and below chrome.
- **`BorderCropDetector` (`androidMain` + pure bounding-box scanner in `commonMain`/`jvmShared`):**
  - Scans downsampled software copy (e.g., max 256–400 px edge) row-by-row / col-by-col for near-white (`luminance ≥ 245`) or near-black (`luminance ≤ 12`) uniform bands with a safety cap (never crop > 30% per edge or collapse tiny panels).
  - Runs lazily on `Dispatchers.Default`, stores `(cropLeft, cropTop, cropRight, cropBottom)` normalized to original dimensions in `local_page_metrics_cache`.
  - Applied cleanly at tile/draw source-rect level without altering original images on disk or disabling `HARDWARE` bitmaps during normal display.

### 6. Chapter chaining, input & adaptive chrome

- **`ChapterSequenceProvider` (`commonMain` seam):**
  - `LocalChapterSequenceProvider`: reads ordered `local_chapters` for the chapter's `seriesId` (respecting ascending narrative order — always next chapter in story order, regardless of list display sort).
  - `JellyfinChapterSequenceProvider`: queries sibling items sharing `parentId`/Series when the server reports book-series grouping (Jellyfin 12+); returns `null` prev/next on flat/standalone books (10.x or ungrouped).
- **Chapter transition interstitial:** Placed after the last page/slot (and optionally before page 0 for previous chapter). Shows finished chapter title → next chapter title + preload status indicator. A swipe/scroll past it (or explicit tap) transitions smoothly into the next chapter. When `preloadNextChapter = true`, opens the next chapter's metadata + first 2 pages/tiles in background once the user passes 80% of the current chapter.
- **Auto-mark-read:** When `autoMarkReadOnLastPage = true` and user reaches `≥ autoMarkReadThresholdPct` (or completes the chapter transition), mark `local_chapters.isRead = 1` (or Jellyfin `markPlayed` for server books). Never silently auto-complete non-chapter standalone EPUBs/PDFs without explicit user opt-in (keeps [docs/book-reader.md](../book-reader.md) contract intact for books).
- **Input & tap-zone presets (`TapZonePolicy`, `commonTest`-pinned):**
  - Presets: `L_SHAPED`, `EDGE`, `KINDLISH`, `LEFT_HANDED`, `DISABLED` (replaces the single hardcoded zone map in `readerNavDecision`, keeping one unified decision shared by touch, JS taps, and keys).
  - `invertTapZones` swaps prev/next zones without altering swipe direction.
  - **Pan-to-turn-page:** While zoomed in `PAGED_*` mode, dragging past the left/right edge past an overscroll threshold turns to the prev/next page.
  - **Bindings:** Volume up/down (existing), arrow keys / PageUp / PageDown / Space / Enter (keyboard), stylus barrel/primary click & scroll (Android `MotionEvent.TOOL_TYPE_STYLUS` mapping).
- **Window & chrome ops:** Extend `ReaderWindowOps` with `setOrientationLock(OrientationLock)` and `setKeepScreenOn(Boolean)`. On `WindowSizeClass.Expanded` tablets, render reader top/bottom chrome as centered, width-bounded floating pills (`maxWidth ≈ 640.dp`) rather than stretching edge-to-edge.

### 7. Local Library UI & adaptive navigation (`:shared:feature:local-library`)

- **Top-level tab visibility:** Shell observes `LocalLibraryRepository.hasConfiguredRoots(): Flow<Boolean>`. Tab appears **only** when `true`.
- **Signed-out entry:** `SignedOutAuthHost` renders a *"Browse local files"* action button on `ServerList` that navigates to `Route.LocalLibrary` without requiring authentication.
- **Main screen (`LocalLibraryScreen`):**
  - Empty state (only reachable from Settings or signed-out entry): clear onboarding card with *"Add folder"* + short visual diagram of the `local/` and `downloads/` layouts.
  - **Continue Reading** horizontal shelf at top (most recently read incomplete chapters).
  - **Reading Stats** summary card (total time, current streak, chapters read → opens `Route.ReadingStats`).
  - Filter & control bar: search input, reading status chips (`All` / `Unread` / `In Progress` / `Completed`), `Source` filter chip (shown when ≥ 1 download source exists), sort menu (`Title`, `Recently Read`, `Recently Added`, `Unread Count`).
  - Responsive poster grid (`Compact` 2–3 cols, `Medium` 4 cols, `Expanded` 5+ cols) with Source badge, unread chapter count pill, and *Unavailable* indicator when root is missing.
  - Pull-to-refresh triggers incremental scan; subtle non-blocking progress banner during background indexing.
- **Series Detail (`LocalSeriesDetailScreen`):**
  - Adaptive **two-pane layout on `WindowSizeClass.Expanded`** (left: cover hero, metadata, actions; right: chapter list); single scrolling column on `Compact`/`Medium`.
  - Metadata block: `ComicInfo.xml` summary, authors, genres, tags, Source badge, folder path info.
  - Primary actions: *Continue Ch. X* / *Read Ch. 1*, Series reader mode shortcut (opens series profile sheet without opening a chapter), sort toggle (Asc/Desc), overflow (*Bulk mark read / unread*, *Re-scan series*).
  - Chapter rows: cleaned display title, volume/chapter badge, page count / progress bar, read checkmark, manual toggle read/unread, long-press multi-select for bulk mark read/unread.
- **Settings → Local Library (`LocalLibrarySettingsScreen`):**
  - Add folder (`OpenDocumentTree`), view root list with status badge (`Available` / `Unavailable` / `Permission revoked`), change Root Layout Mode (triggers re-scan), Re-index now, Re-link folder, Remove folder (2-option dialog per §2), clear cover/metrics/extraction caches (showing disk usage).

### 8. General book upgrades (PDF, EPUB) & Reading Stats

- **PDF upgrades (in `PagedReaderContent` / `PdfDocument`):**
  - Continuous vertical scroll mode (reuses `LazyColumn` + `PageDimensionProber` / `ByteBudgetedTileCache` + container zoom!).
  - Dark / invert / sepia / warmth night mode via the exact same GPU `ColorFilter` policy as comics.
  - Margin crop reuses `BorderCropDetector` (cached in `local_page_metrics_cache`).
- **EPUB upgrades (`ReflowableReaderContent` + `reader.js`):**
  - **Tap-to-zoom images:** `reader.js` intercepts taps on `<img>`/`<svg>` illustrations inside chapters and posts an `imageTap` event (data URL or archive href + dimensions) → Compose opens a full-screen zoomable lightbox (`Zoomable` overlay). Update `EpubProtocolMirrorTest` for every added JS↔Kotlin message.
  - **Footnote popup sheets:** `reader.js` detects `epub:type="noteref"` / `#fn` anchor links, resolves target fragment text without navigating away, and posts `footnoteTap` → Compose renders a compact bottom sheet with *"Jump to footnote"* fallback.
  - **Custom user fonts:** User imports `.ttf`/`.otf` via SAF document picker into app-internal `<filesDir>/reader-fonts/`. `EpubReaderHtml` / `reader.js` serves fonts via local asset interception / base64 `@font-face` rules so `ReaderFontFamily` gains user-imported entries safely without external network calls.
- **Reading Stats (`ReadingSessionTracker` + `ReadingStatsScreen`):**
  - `ReadingSessionTracker` (`commonMain`, pure clock seam for virtual-time tests) runs inside `BookReaderScreen` for **both** `BookSource.Jellyfin` and `BookSource.LocalChapter`. Counts elapsed active foreground time, pauses on lifecycle background or 2 minutes without page/scroll/speech input, increments `pagesTurned` and `completedChapter`, and flushes cleanly on dispose/pause to `reading_sessions`.
  - **Daily streak calculation** (`ReadingStreakPolicy`, `commonTest`-pinned): consecutive local-calendar days (`localDayKey`) with `activeDurationMs ≥ 60_000` (1 minute threshold, tunable constant).
  - **UI:** Summary card in Local Library **plus** full `ReadingStatsScreen` (`Route.ReadingStats` — today/week/month totals, current & longest streak, daily activity bar/heatmap styled after `shared/feature/insights`, format breakdown, top series) reachable from both Local Library and `shared/feature/insights` even when zero local folders exist.

---

## Phased delivery plan

| Phase | Scope & key deliverables | Test lanes (`ADR-0006`) & verification |
| --- | --- | --- |
| **Phase 1 — Foundations & CBZ zero-copy core** | `LocalBookKeys`, `BookSource`, `BookFormat` (+ `CB7`/`CBT`), `commons-compress` + `xz` in `libs.versions.toml`, Room v67 migration (`local_library_roots`, `local_series`, `local_chapters`, `local_page_metrics_cache`, `reading_sessions`), `CbzChannelPageSource` (SAF FD zero-copy + non-seekable fallback), `PageDimensionProber`, `ComicInfo.xml` parser, chapter title/number parser, `LocalLibraryScanner`, cover extraction cache. | `:shared:core:model:jvmTest` (commonTest), `:shared:core:database:testAndroidHostTest`, `:shared:core:data:jvmTest`, `:shared:feature:player-book:jvmTest` (real zip + ComicInfo fixtures) & `testAndroidHostTest`. |
| **Phase 2 — Local Library feature & signed-out shell** | `:shared:feature:local-library` (empty onboarding, grid, filters, search, Continue Reading, Series Detail, bulk mark read/unread, root management + 2-option delete + re-link, two-pane `Expanded` layout), `Settings → Local Library`, conditional top-level tab, `SignedOutAuthHost` *"Browse local files"* entry, `localLibrarySection` in `appSections`, i18n strings. | `:shared:feature:local-library:jvmTest` & `testAndroidHostTest`, `:shared:feature:shell:jvmTest` (`RouteSectionTotalityTest`), `:apps:desktop:test` (`SharedModuleCiLaneGuardTest`), `./gradlew checkStrings`. |
| **Phase 3 — Manga & manhwa reader (CBZ-first)** | `ReaderPreferenceSpecs` extensions + series/chapter inheritance + auto-detect (`ComicInfo` + aspect heuristic), `ByteBudgetedTileCache` + `onTrimMemory`, `PageRegionDecoder` (`BitmapRegionDecoder` Android actual), `WebtoonReaderContent` (gapless `LazyColumn` + whole-strip zoom + disable-zoom-out + tablet padding), GPU `ColorFilter` + AMOLED bg, `BorderCropDetector`, `SplitWidePagesPolicy`, tablet auto-spread + cover offset + gutter shadow, bounded tablet chrome, `TapZonePolicy` presets + invert + pan-to-turn, auto-mark-read, orientation lock + keep-screen-on, `ChapterSequenceProvider` + transition interstitial + preload (local + Jellyfin 12+). | `:shared:core:datastore:jvmTest` (`ReaderSpecDerivationTest`), `:shared:feature:player-book:jvmTest` (`BookReaderViewModelOwnershipTest`, tiling/zoom/crop/spread/tap-zone/chain unit tests) & `testAndroidHostTest`. |
| **Phase 4 — Raw folders, CBT & CB7** | `RawDirPageSource`, `CbtExtractionPageSource`, `Cb7ExtractionPageSource`, `ArchiveExtractionCache` (512 MB LRU), F-Droid license audit + `fdroid` variant smoke build confirming zero `junrar` leakage. | `:shared:feature:player-book:jvmTest` (tar/7z/raw-dir fixtures + LRU eviction) & `testAndroidHostTest`; `:app:testPhoneStoreDebugUnitTest` + verify `fdroid` build classpath. |
| **Phase 5 — Reading Stats, PDF & EPUB upgrades** | `ReadingSessionTracker` + `ReadingStreakPolicy` + `ReadingStatsScreen` (linked from Local Library + `shared/feature/insights`), PDF continuous vertical scroll + night mode + margin crop, EPUB image tap-to-zoom lightbox + footnote popup sheet + custom `.ttf`/`.otf` font import (`reader.js` + `EpubProtocolMirrorTest`). | `:shared:feature:player-book:jvmTest` (`EpubProtocolMirrorTest`, `ReadingSessionTracker`, `ReadingStreakPolicy`), `:shared:feature:insights:jvmTest`, `:shared:feature:local-library:jvmTest`, `./gradlew checkStrings`. |

Per `AGENTS.md`, run at most two heavy Gradle lanes together, include every `:shared:*` module changed in `git diff --name-only main...HEAD`, and run `:app:testPhoneStoreDebugUnitTest :app:testTvStoreDebugUnitTest` before PR submission.

## Guardrails & tunable defaults

**Existing ratchets that must stay green:**
- `BookReaderViewModelOwnershipTest` (`≤ 45` public+internal members on `BookReaderViewModel`)
- `ReaderSpecDerivationTest` (every `ReaderStore` key declared once in `ReaderPreferenceSpecs`)
- `RouteSectionTotalityTest` (every `Route` registered in `appSections` / shell extras)
- `SharedModuleCiLaneGuardTest` (CI lanes auto-derived for `:shared:feature:local-library`)
- `EpubProtocolMirrorTest` (updated in Phase 5 for `imageTap` / `footnoteTap` / font messages)
- `allMigrations_coversContiguousRange` (Room `66 → 67`)
- `checkStrings` (all new string keys propagated across locales)
- `fdroid` classpath check (no `junrar`; only Apache-2.0 / 0BSD / MIT dependencies added)

**Implementation-time tunable defaults (safe to adjust with profiling without reopening this ADR):**
- Tile height target: `1024–1536` px; tile split threshold: `2048` px height.
- Tile cache budget: `min(memoryClass / 6, 192 MB)`.
- Extraction cache cap (CBT/CB7): `512 MB`.
- Auto-crop luminance thresholds: white `≥ 245`, black `≤ 12`, max crop `30%` per edge.
- Wide-page split aspect threshold: `width / height > 1.2`; webtoon auto-detect threshold: `height / width > 2.0`.
- Reading-session idle pause timeout: `2 min`; streak day minimum: `60 s` active reading.
- Next-chapter preload trigger: `80%` progress; auto-mark-read default: `95%` / last page.

## Considered and rejected alternatives

| Alternative | Why rejected |
| --- | --- |
| Reuse `offline_media` for local SAF files | Mixes Jellyfin downloads with external user files; risks orphan-cleanup deletion and server-sync collisions. |
| `MANAGE_EXTERNAL_STORAGE` for raw `File` access | Restricted on Google Play Store for media readers; intrusive permission compared to read-only SAF `OpenDocumentTree` + `SeekableByteChannel`. |
| Copy every CBZ into app cache on open | Duplicates multi-hundred-MB archives on disk and slows chapter open vs zero-copy `ZipFile(SeekableByteChannel)`. |
| Auto-merge same-title series across download sources | Collides duplicate/conflicting chapter numbers and different scanlation groups. |
| `AndroidView` + `WebtoonRecyclerView` + `SubsamplingScaleImageView` + `tachiyomiorg/image-decoder` | Adds heavy C++/NDK maintenance and fractures JellyPlay's KMP Compose architecture; pure Compose `LazyColumn` + whole-strip zoom + `BitmapRegionDecoder` + GPU `ColorFilter` achieves seamless reading without NDK deps. |
| `me.saket.telephoto` per-item zoom inside `LazyColumn` | Zooms per panel instead of seamlessly zooming the whole continuous vertical strip across panel boundaries. |
| WebView-based Webtoon strip renderer | Poor memory control and decode jank on huge CBZs; fights Compose chrome, gestures, and KMP portability. |
| Sync `local:*` progress/stats via companion plugin | Couples device-local SAF libraries to a specific Jellyfin server account and leaks synthetic IDs into server sync namespaces. |
| Always show Local Library tab or inject onto Jellyfin Home | Clutters navigation for video-only Jellyfin users; hiding the tab until ≥ 1 folder is configured keeps the shell clean while keeping signed-out access discoverable. |
| Guess sibling chapters by filename on Jellyfin 10.x | Fragile on arbitrary flat book folders; Jellyfin 12+ already exposes Series/`parentId` grouping. |
| Delete reading history automatically on root removal | Surprising data loss when users temporarily unmount or reorganize folders; two-option prompt defaults to preserving history. |

## Implementation record (current state)

All five phases landed on `dev/v0.12.1` and a full two-axis review (Standards +
Spec over `origin/dev/v0.12.1...HEAD`) closed with High/Medium fixes applied.
Decision numbers cite "Settled decisions (D1–D16)" above.

- **Commits & plugin pin:** Phase 1 storage/zero-copy CBZ core `f3bb7486c`;
  Phase 2 Local Library feature & conditional tab `97f140cdf`; Phase 3 manga &
  manhwa reader + chapter chaining `4377a4dad`; Phase 4 raw folders, CBT & CB7
  `b0ff744d0`; Phase 5 Reading Stats, PDF & EPUB upgrades `9a4fb7b5e`;
  settings-catalog submodule bumps `b0bf0c4f7` and `a0dd57ee5`. The parent
  gitlink pins `jellyfin-plugin-jellyplay` commit
  `374b000c16cb562879a1cef60c7fc6121a9d8300` on plugin `origin/main`
  (cherry-picked onto `f0d28f0`, keeping plugin `0.12.0.0` manifest/csproj
  version and the byte-identical settings catalog with comic/PDF keys).
  Two-axis review High/Medium closeout fixes landed in `55b76aedb`
  (local commit on `dev/v0.12.1`).
- **Room schema:** `JELLY_PLAY_DATABASE_VERSION = 68` (migration `66 → 67`
  adds `local_library_roots`, `local_series`, `local_chapters`,
  `local_page_metrics_cache`, `reading_sessions`; `67 → 68` renames the
  persisted layout tokens value-only; contiguous migration chain
  pinned by `allMigrations_coversContiguousRange`). The `v66` mention in
  *Context (verified baseline)* is the pre-implementation baseline.
- **Verification after review fixes:** touched-module lanes green headless
  (`55b76aedb`): `:shared:core:database:jvmTest`, `:shared:core:datastore:jvmTest`,
  `:shared:core:data:jvmTest`, `:shared:feature:local-library:jvmTest`,
  `:shared:feature:insights:jvmTest`, `:shared:feature:player-book:jvmTest`
  (558 tests), `:shared:feature:shell:jvmTest`, `compileAndroidMain` +
  `testAndroidHostTest` for `:shared:core:data`/`:shared:feature:player-book`,
  `checkSettingsCatalog` (527 entries) and `checkStrings` (31 roots), plus
  `:app:compilePhoneFdroidDebugKotlin` with zero `junrar` on
  `phoneFdroidDebugRuntimeClasspath` (the fdroid `aboutlibraries.json` is the
  store set minus the junrar/Play-services entries). Headless JVM runs used
  `DBUS_SESSION_BUS_ADDRESS=unix:path=/tmp/jp-nonexistent-dbus-socket` with
  `--no-daemon` so `DesktopSecureKeyValueStorage` cannot block on a locked
  GNOME keyring D-Bus prompt during `DataKoinModulesTest`.
- **Review closeout highlights (`55b76aedb`):**
  - **Install-local `prefs` map fields (D15):** `PlaybackOutboxRepositoryImpl`
    and `BookmarksSyncRepositoryImpl` already dropped `local:*` via
    `LocalBookKeys.isLocal`, and `books`/`reader` sync paths filter `local:*`;
    the remaining leak was inside `prefs` JSON map carriers
    (`reader_reading_directions`→`directions`, `reader_reading_layouts`→`layouts`,
    `reader_per_book_appearance`→`appearances`, `reader_last_cfis`→`cfis`).
    `PreferenceSyncPolicy.LOCAL_BOOK_SCOPED_JSON_MAP_FIELDS` now declares those
    inner fields once; `JellyPlayPreferencesSyncAdapter` strips `local:*` inner
    keys in `snapshot()`/`markSynced` (emitting `{"field":{}}` when only local
    entries exist), merges remote `applyRemote` values with local `local:*`
    entries winning (and drops remote `local:*`), and preserves local-only
    entries on `deleteRemote`. `SYNC_EXCLUDED_KEYS` and `perDeviceRowNames` are
    unchanged.
  - **Global vs scoped writes:** `ComicReaderController.setMode` writes global
    `comicMode` and `setLayout` writes `layout` + `autoSpread`
    (`DOUBLE`→`ALWAYS`, otherwise `OFF`) globally, never planting per-book
    `reader_reading_directions` / `reader_reading_layouts` rows.
    `ComicReaderSettingsSheet` `Double page` selection reflects
    `autoSpread == ALWAYS || (autoSpread == OFF && layout == DOUBLE)`.
  - **Session & extraction cache lifecycle:** `ComicReaderController` opens
    sessions and runs `readComicInfo` on `ioDispatcher`. Initial open+attach is
    one atomic `NonCancellable` section that publishes under `sessionLock` or
    closes the late handle if `close()` already ran; `preloadNextChapter` opens
    through `openSessionCancellableIo` (closes the captured handle on
    `CancellationException` from `withContext` exit while keeping tile preload
    outside `NonCancellable` for prompt cancellation). `close()` is non-blocking
    and idempotent. `ArchiveExtractionCache.clearAll`/`cacheSizeBytes` hop to
    `ioDispatcher`; prune uses consistent `pruneLock → stateLock` order with
    `evictingSlots` claims under `stateLock` and prunes outside `stateLock`.
  - **Non-seekable SAF fallback cache:** `AndroidSafArchiveOpener`
    materializes to `<uriPrefix>_<contentKey><ext>` keyed by `sha256(uri)` prefix
    and `(uri, effectiveSize, modified)`. Warm hits are trusted only when
    `modified > 0` and byte size matches; unknown `modified` always streams a
    fresh copy atomically over the target. Post-copy size is verified, stale
    same-URI revisions are deleted, and global LRU pruning runs last.
  - **Region tiles & protected viewport:** `ComicTileLoader` decodes via
    `PageRegionDecoder.decodeRegion` keyed by book/page/width/metrics +
    `fingerprint` + crop flag + `SplitHalf` (full-page `COMIC_MAX_DECODE_EDGE =
    4000` remains only on the non-region fallback in `ComicArchiveDocument`).
    `ByteBudgetedTileCache`/`ComicTileCacheRegistry` `protectedKeys` protect
    visible viewport tiles from `trim` and critical-trim eviction
    (`onTrimMemory` trims to 50% on `UI_HIDDEN`/`RUNNING_MODERATE`/`RUNNING_LOW`,
    evicts non-protected entries on critical/moderate/complete/background).
  - **Fingerprint-scoped crops & PDF crops:** `LocalPageMetricsRepository.updateCropRect`
    takes `fingerprint` and `putAll` uses `LocalPageMetricsCacheDao.putAllPreservingCrops`
    so null-crop inheritance and conflict handling never cross fingerprints.
    PDF emits `Ready` immediately with empty `pageAspects` and loads page
    aspects in batches of 32 on `ioDispatcher`-backed `pageSize` probes.
    Border-crop scan order is pure near-anchor first (`pdfBorderCropScanOrder`),
    is not restarted by page turns (`currentPage` is not a `LaunchedEffect` key;
    `onPageChanged` re-anchors the scanner before its same-page early return),
    yields between batches, and probes with `useCache = false` so probe bitmaps
    never evict display pages. `sourceFingerprint` is non-blank (`size:mtime` or
    `uri:` fallback locally; cached file `size:mtime` for Jellyfin PDFs).
    `pdfContentUriOrNull` restores okio-collapsed `content:/` URIs so Android
    PDF outlines load via `ContentResolver.openInputStream` on `content://`.
  - **Cover cache self-heal:** `LocalCoverCache.coverExists` (optimistic default
    `= true`, `AndroidLocalCoverCache` checks `isFile` with path-traversal
    rejection on `ioDispatcher`) lets `LocalLibraryScanner.buildCoverTask` skip
    unchanged-fingerprint cover writes only when the file is actually on disk;
    `coverFilePath` is pure path math with no `mkdirs`. `clearCaches` also calls
    `LocalLibraryRepository.clearAllCoverRefs()` (zero-default interface
    member), and `LocalCoverBox` sets Coil `diskCacheKey` with `coverFingerprint`
    and callers `remember(series.coverCacheKey)` the resolved path.
  - **Series siblings & chaining order:** `JellyfinBookSeriesSiblings` paginates
    with `startIndex`/`SIBLING_LIMIT = 500` (filtering `MediaType.BOOK && !isVirtual`,
    propagating failures) instead of truncating at one page.
    `JellyfinChapterSequenceProvider` orders chainable Jellyfin siblings by
    non-null `indexNumber` ascending (nulls last), then
    `LocalChapterNameParser.naturalCompare(name)`, then `id`.
  - **Input, EPUB, stats, fonts:**
    - `ReaderInput` `readerInput`/`readerKeys` default `isTv` from `LocalTvMode`:
      TV `Enter`/`DirectionCenter`/`Menu` toggles chrome, non-TV `Enter` pages
      forward. Stylus `ACTION_SCROLL` axis events use pure
      `stylusScrollNavDecision` + 300 ms debounce. Webtoon passes `isTv` and
      throttles activity pings (`WEBTOON_ACTIVITY_THROTTLE_MS = 10_000`).
    - `EpubCustomFontStore.listFonts`/`importFont`/`deleteFont` are `suspend`
      on `ioDispatcher` (`listFontsBlocking` checks `exists` explicitly) and
      `fileFor` is pure path math. `reader.js` footnote handling uses semantic
      `noteref`/`doc-noteref` or tight anchored fragment ids
      (`fn|note|footnote|endnote` + optional `-`/`_` + digits) and bails out
      unconsumed before `consumeSpecialTap` for external/fragment-less links or
      unpreviewable same-section notes, falling back to `rendition.display`
      navigation on cross-chapter preview failure (`EpubFootnoteScriptTest`
      source-pins line ordering alongside `EpubProtocolMirrorTest`).
    - `ReadingSessionTracker` resets its once-per-chapter `chapterCompleted`
      latch on `start()` and keeps `IDLE_TIMEOUT_MS = 120_000L`. Stats
      collectors live in per-chapter `LaunchedEffect`/`coroutineScope` blocks
      in `BookReaderScreen` (paged baseline + forward-turn delta + comic
      last-page completion; EPUB baseline skip + `remainingPages == 0 ||
      percent >= 0.995` completion), never on the ViewModel. Both
      `ReadingStatsViewModel` and `LocalLibraryViewModel` combine a local-midnight
      `dayTick` so badges/streaks roll over at midnight.

### Approved implementation adjustments & resolved Low items

- **EPUB custom font serving (adjustment to spec wording):** `reader.js`
  `injectCustomFontStyle` injects `@font-face { src: url(...) }` from
  `customFontSourceUrl`, **not** base64 data URLs. On Android,
  `customFontSourceUrl` is `https://jellyplay.local/__reader_fonts/<file>` served
  by `interceptEpubFontRequest` in `AndroidEpubReaderHost` with strict
  single-segment path + canonical-parent confinement under `fontsDir`,
  `.ttf`→`font/ttf` / `.otf`→`font/otf` MIME types, and
  `Access-Control-Allow-Origin: *` (`AndroidEpubFontInterceptTest` in
  `androidHostTest`). Off Android `customFontSourceUrl` is the local file path
  string. `EpubFontPicker` `isSupported` is `true` on Android (SAF
  `OpenDocument`, `.ttf`/`.otf` filter, bytes read on `Dispatchers.IO`) and
  `false` on Desktop — `ReflowableSettingsSheet` disables Import and shows the
  existing `book_reader_custom_font_desktop_unsupported` text there (no new
  string keys).
- **Series reading-mode shortcut:** Series detail `Reading mode` chips
  (`Default`, `Manga (RTL)`, `Manhwa (Webtoon)`, `Comics (LTR)`) call
  `LocalSeriesDetailViewModel.setSeriesReadingMode` (on `ioDispatcher`) → pure
  `seriesProfileWithReadingMode` → `ReaderStore.setSeriesReaderProfile`, i.e.
  they write the Series Reader Profile `mode` field (D12 `seriesProfile` tier)
  and clear it on `Default`, never chapter overrides.
- **`BookReaderViewModel` ceiling:** `BookReaderViewModelOwnershipTest` stays at
  `≤ 45` (verified at exactly 45); new comic/session orchestration lives in
  `ComicReaderController` owned by composition (`remember` + `DisposableEffect`).
- **Deferred Low items — resolved in `df4035b7f`:**
  - **L1 UI copy/layout polish:** folder-path line on `LocalSeriesDetailScreen`,
    formatted `Continue Ch. X` label, clearer `Webtoon with page gaps` chip
    label, and overflow-menu placement in Local Library chrome (the filter
    menus anchor to the full-width bar, not to chips inside the scrolling
    `LazyRow`).
  - **L2 SVG root lightbox:** `reader.js` `findTappableImage` also matches bare
    `<svg>` roots (`<img>`/`<image>` behavior unchanged); `imageSourceOf`
    serializes a namespaced clone to a capped `data:image/svg+xml` URL for the
    lightbox, with alt text falling back to the `<title>` child.
  - **L3 Auto-mark threshold slider:** `autoMarkReadThresholdPct` (persisted,
    coerced `50..100`, `ReaderStore.DEFAULT_AUTO_MARK_READ_THRESHOLD_PCT = 95`)
    now has a slider in the comic settings sheet, shown while auto-mark is on
    (global-only axis via `ComicReaderController.setAutoMarkReadThresholdPct`).
  - **L4 Incremental `chapter0Ci` fallback:** `LocalLibraryScanner` picks the
    first chapter `ComicInfo` carrying non-blank Series/Title metadata, so a
    blank parsed object — or an incremental chapter 0 with no fresh read — no
    longer shadows later chapters' metadata with `existingS?.title`; the Web
    flag resolves from the first chapter CI that declares one.

### Hardware pass closeout

Found by the first on-device pass (`docs/e2e/device-local-library-pass.md`);
the JVM lanes had been green throughout because the desktop JDK parser
accepts every hardening switch — and the Robolectric host lane resolves that
same JDK factory (`javax.*` is never acquired from the sandbox), so no JVM
lane can stand in for the Android parser. Hardware is the only place this
class of failure shows.

- **`ComicInfoParser` hardening:** the factory switches (DOCTYPE ban, external
  general/parameter entities, external DTD loading, XInclude, entity
  expansion, `accessExternal*`) are now applied per call and tolerated where
  the platform parser doesn't offer them. Android's platform factory throws
  for XInclude and every SAX/Xerces feature, and the old fail-closed abort
  silently returned `null` for EVERY `ComicInfo.xml` on Android (no series or
  chapter metadata, no reading-mode hint). The guarantee is carried by a
  platform-independent **prolog gate** instead: a payload is refused unless
  its prolog is only whitespace, closed comments and closed processing
  instructions up to the root start tag, so no DOCTYPE — and no entity
  declaration — can reach the parser; non-ASCII-compatible encodings (UTF-16)
  are refused rather than guessed at. JVM lanes stand in for Android with
  `AndroidPlatformDocumentBuilderFactory` (`:shared:core:test-fixtures`).
- **`EpubTocParser`** (the detail screen's never-opened-book TOC fallback)
  takes the same tolerant switches and became an injectable class. Its prolog
  walk never honors a DTD: the public/system DOCTYPE that XHTML nav documents
  and NCX files legitimately open with is dropped before the parse (the old
  `disallow-doctype-decl` emptied the TOC for nearly every real EPUB on
  desktop, while XInclude threw on Android), a DOCTYPE with an internal
  subset is refused, and the external DTD is never fetched.
- **D12 auto hint source (rule 6 precedence):** `ComicReaderController` feeds
  the `autoDetected` tier from the series-root `ComicInfo.xml` as the scanner
  recorded it on the series row (`comicInfoManga`/`comicInfoWeb`); the opened
  chapter's embedded file names a mode only when the root doesn't. Only the
  embedded file was read before, so the local-series convention (root
  `ComicInfo.xml`, bare archives) never produced a hint.
- **PDF paged ↔ scroll bodies share one `ReaderSheetStack`** (hoisted above
  the body branch in `PagedReaderContent`): a View mode change made inside
  the settings sheet no longer dismisses the sheet.

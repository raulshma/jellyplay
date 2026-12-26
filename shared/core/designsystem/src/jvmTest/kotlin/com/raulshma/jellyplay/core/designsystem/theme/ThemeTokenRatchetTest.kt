package com.raulshma.jellyplay.core.designsystem.theme

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Ratchet (ADR-0024/0025): screens render through the theme tokens —
 * [ShapeCache] smooth corners read the active variant's corner style, and
 * chrome colours come from the scheme / semantic designsystem objects —
 * never from per-screen literals. A literal `RoundedCornerShape(...)` or
 * `Color(0x…)` in UI source bypasses every variant (Synthwave squares,
 * Minimal's plain scale, OLED surfaces, the user's corner customization)
 * and reintroduces the own-design drift this guard exists to stop.
 *
 * Thirty-three test methods (several bundling sibling census arms), each a
 * per-file census table that only shrinks: a file absent
 * from its table must have zero hits, and a tabled file must match its
 * count exactly (lowering a count means editing the table in the same
 * commit that removes the literal). The designsystem module itself is the
 * token home and is not scanned; test source sets are not scanned.
 *
 * Shape arm — the four deliberate residues:
 * - PhotoFolderPoster (1): loop-built per-cell shapes, a documented
 *   perf idiom (16 precomputed masks at file level).
 * - PlayShuffleSplitButton (2): split radii derived from appearance
 *   tokens at composition time, not literals by value.
 * - WatchProgressHeatmapScreen (1): the radius is screen geometry
 *   (cell-derived), computed per layout.
 * - EpisodePickerSheet (1): asymmetric 2dp progress-tip corner.
 *
 * Hex arm — semantic/brand palettes stay literal by design, each in its
 * one canonical file: parental-rating tiers, media-tag tones, the accent
 * picker's own swatches, reader annotation ink, medal tints, DTDD
 * severity + award-ribbon brand colours, activity-kind/amber accents,
 * and the two settings preview gradients (fake artwork), plus the
 * media-tag overlay's dynamic `Color(0xFF000000L or value)` parse site.
 * Chrome colours
 * must come from `MaterialTheme.colorScheme` or the semantic objects in
 * `ExtendedColors.kt` — new hex belongs there, not at a call site.
 *
 * Font-size arm — text sizes come from the `MaterialTheme.typography`
 * slots (which carry each variant's scale); a bare `fontSize = N.sp`
 * freezes one variant's size into every theme. The residues are
 * deliberate micro-geometry: sub-slot axis/badge labels (8–10sp cells),
 * karaoke lyric display sizes (layout-stable across lines), the gesture
 * overlay's 15sp seek-offset labels, and the `monoStyleOr` fallback
 * sizes inside the stats/diagnostics overlays.
 * The sibling `lineHeight`/`letterSpacing` literals are arms of their
 * own below (same freeze-class); their residues span player-overlay
 * micro-labels over video, the companion dashboard's overview body
 * text, and details/home surfaces (Seerr detail screens, the media
 * options menu, the home hero/search overlay) — the tables below are
 * the census, this prose is orientation only.
 *
 * Mono arm — `FontFamily.Monospace` may only appear inside a
 * `monoStyleOr` fallback (the NONE arm); every other text style reads
 * the slot it names, so Expressive/Minimal mono treatments reach spec
 * chips and timestamps everywhere instead of only where a screen
 * remembered to fold them in.
 *
 * Chip-tint arm (zero census) — a selected container hand-folded as
 * `primary.copy(alpha = …)` bypasses the appearance chip token, so
 * SURFACE_STEP variants kept rendering accent washes after every other
 * chip went surface-step. Selected chips resolve through
 * `chipContainerColor`/`chipContentColor`/`chipSelectedBorderColor`
 * with the site's wash as the legacy ACCENT value. Scope is chip
 * containers (`selectedContainerColor` / conditional `containerColor`);
 * row/badge `.background(...)` selection washes are a separate
 * pre-existing pattern this arm does not census — the shared picker-row
 * chassis resolves through `selectionWashColor()`, other row washes
 * predate the arm and stay until a row-selection treatment covers them.
 *
 * Disabled-ink arm (zero census) — M3 disabled content is `onSurface`
 * at 38%; the one fold is `disabledContentColor()` in ExtendedColors.
 * The arm matches the exact `onSurface.copy(alpha = 0.38f)` spelling
 * only; the `DISABLED_CONTENT_ALPHA` constant spelling is invisible to
 * it and stays diff-review territory.
 *
 * Faded-divider arm — in-sheet section dividers are
 * `outlineVariant` at 30%; the one fold is `fadedOutlineVariantColor()`. The
 * arm is span-based (a modifier-first divider hand-folding the pair in
 * its `color=` cannot hide behind argument order), also counts the
 * 0.4/0.5 alpha hand-folds and the solid `outlineVariant` pick at the
 * same sites, and bans the divider-equivalent 1dp box painted with
 * `.background(outlineVariant@0.3f/0.4f/0.5f)` instead of a divider call.
 * Residues: the desktop window-chrome hairline (0.5dp at 0.5 alpha under
 * the caption bar) — window chrome, not an in-sheet section divider —
 * and the censused legacy-alpha dividers (0.4f/0.5f sites whose alpha
 * predates the fold; canonicalising them to 30% would restyle them),
 * plus the preference-diff list's solid divider — same legacy logic:
 * fading it to 30% would restyle an explicit solid pick on STANDARD.
 *
 * Switch arm (zero census) — switch colours resolve through
 * `settingsSwitchColors()`; a screen-level `SwitchDefaults.colors(`
 * reintroduces the collapsed unchecked thumb/track several schemes ship.
 *
 * Raw-primary arm — primary-action buttons fill through
 * `primaryActionColor()` (neutral CTA on Expressive, pinned or
 * surface-step elsewhere); a raw `colorScheme.primary` container
 * bypasses it. Residues: the two cast-player play/pause FABs, whose
 * scheme `primary`/`onPrimary` pairing is deliberate — transport-chrome
 * FABs stay on the scheme pair, not the button paint. The arm matches
 * the immediate `containerColor = …colorScheme.primary[,)]` spelling
 * only; conditional or `.copy(...)` spellings evade it (diff review).
 *
 * Field-border arm (zero census) — text-field borders resolve through
 * `fieldFocusedBorderColor()` / `fieldUnfocusedBorderColor(legacy)`, so
 * NEUTRAL-focus and hairline-bundle rows reach every field; a raw
 * `colorScheme.primary` focused border (or the outlineVariant@0.5
 * unfocused wash) pins the ACCENT/LEGACY row's values into every theme.
 * `BasicTextField(` sites are excluded: they carry no `colors=` border
 * pair (decoration is caller-built), so the bare-field span arm covers
 * `OutlinedTextField`/`TextField` only.
 *
 * Checkbox arm (zero census) — M3's default checked colour IS
 * `colorScheme.primary`; restating it in `CheckboxDefaults.colors(`
 * is a no-op hand-fold that reads as theme intent, as is an empty
 * `CheckboxDefaults.colors()` with no argument at all — its one
 * sanctioned site is the `SeasonEpisodeRowTints` null fallback in
 * core-ui's episode row.
 * Semantic checked colours (tertiary downloaded, error
 * delete-selection) stay.
 *
 * Slider arm — likewise, M3 slider thumb/active-track defaults ARE
 * `colorScheme.primary`; restating them freezes the reading without
 * changing it. Custom inactive/disabled colours stay. Residue: the
 * subtitle style controls' state-conditional thumb/track (4) — primary only
 * while a custom style is applied, `Color.Gray` otherwise; a
 * two-state pick, not a default restatement.
 *
 * Synthwave-branch arm (zero census) — screens must not branch on
 * `LocalIsSynthwave.current` for chrome decisions; gradient-backdrop
 * rows resolve through the appearance (e.g. `backgroundBrush()`), so
 * Aurora shares the Synthwave treatment instead of a surface band.
 *
 * Direct-circular arm (zero census) — progress spinners render through
 * `JellyPlayCircularProgressIndicator` (the house wavy indicator, track
 * hidden); a direct M3 `CircularProgressIndicator(` bypasses it. The
 * direct arms match the exact M3 names only; M3 `LoadingIndicator(`
 * sites sit outside both arms (pre-existing, diff-review territory).
 *
 * Direct-linear arm — linear bars likewise render through
 * `JellyPlayLinearProgressIndicator`, except bars carrying a custom
 * track colour or semantic/artwork ink (status-coloured queue bars,
 * error-inked delete progress, white-over-artwork session bars, the
 * ambient audio seek bar, paused-frame player bars), which stay direct
 * by design.
 *
 * Elevated-card arm (zero census) — `ElevatedCard` always paints its
 * 1dp shadow, including on flat-panel rows (Minimal) whose elevation
 * tokens are zero; cards render through `Card` with the elevation
 * gated on `flatPanels` instead.
 *
 * Direct-pull-refresh arm — pull-to-refresh hosts render through the
 * canonical `PullToRefreshBox` wrapper (core-ui), which owns the wheel
 * guard and shell refresh registry; importing M3's
 * `pulltorefresh.PullToRefreshBox` directly bypasses both. Residue:
 * the wrapper file itself, the one sanctioned import site. The arm
 * matches the M3 import substring only; a wildcard import plus call
 * evades it (diff review).
 *
 * Field-colors arm (zero census) — every text field carries explicit
 * `colors =` resolving its borders through `fieldFocusedBorderColor()` /
 * `fieldUnfocusedBorderColor(legacy)`; a field with no `colors=` silently
 * takes M3's accent-focused / solid-outline defaults on every variant,
 * bypassing the NEUTRAL-focus and hairline-bundle rows. This arm scans
 * balanced call spans rather than lines (a `colors=` dozens of lines
 * below the call head is the house style).
 *
 * Span-arm scope — the bare-component/divider/top-app-bar/card span
 * arms verify that an explicit `colors=`/`color=`/`containerColor=`
 * argument is present; paint correctness behind that argument is
 * guarded by the literal arms (card-low, chip-tint, slider-primary,
 * raw-primary, …) and by diff review, not by the span check itself.
 * Census arms count occurrences per file, not literal identity:
 * swapping one censused residue for another in the same file keeps
 * the count and is visible only in review.
 *
 * Card-low arm — the panel step is the one fold
 * `settingsGroupContainerColor()`; a screen hand-picking the literal
 * `colorScheme.surfaceContainerLow` repeats that decision per site, in
 * any spelling (direct `containerColor=`, the `else` branch of a
 * conditional pick, or a `val` alias), so the arm censuses the literal
 * per file rather than specific assignment shapes. (M3's own card
 * default in the pinned 1.5 beta is `surfaceContainerHighest`, so the
 * low step is a house pick, not a restatement to delete.)
 * Residues: SheetComponents' `SheetSection` — the canonical sheet paint
 * the fold mirrors — and the heatmap chip's legacy unselected wash,
 * which preserves that site's pre-token resting fill.
 *
 * Direct-sheet arm — bottom sheets render through the canonical sheet
 * hosts (`PlayerModalBottomSheet` in the player, sectioned sheets
 * elsewhere) which paint at `surface` with the variant top shape.
 * Direct M3 `ModalBottomSheet(` sites are censused to the sanctioned
 * implementations themselves: the TV-safe wrapper, the Seerr request
 * sheet, and the heatmap sheet.
 *
 * Kind-branch arm — screens must not branch on the censused token
 * `kind` fields (`transportKind`, `primaryAction.kind`,
 * `chips.selectionFill`), by `==` comparison or by `when (…kind)`
 * subject; the per-kind switch lives once in the designsystem
 * resolvers. Residues are sole-consumer folds with no resolver shape:
 * the detail action buttons' geometry picks and the stream picker's
 * resting/actionable pill tints. Other `kind` fields
 * (`directPlayBadgeKind`, `sectionHeaderKind`, `fieldFocusKind`,
 * `monoKind`, `miniPlayerKind`, `heroTitleKind`, …) are not censused
 * by this arm; pre-existing sole-consumer branches on them stay
 * diff-review territory until a resolver shape covers them.
 *
 * Bare-component span arm — a primary `Button` with no `colors=` fills
 * raw scheme primary on every variant, bypassing `primaryActionColor()`
 * (NEUTRAL_CTA/VARIANT_PINNED/SURFACE_STEP rows); a bare `Switch` takes
 * M3's collapsed unchecked thumb instead of `settingsSwitchColors()`; a
 * bare `FilterChip` takes M3's secondaryContainer selected fill instead
 * of the chip tokens; FABs stay bare by spec (M3 `primaryContainer`)
 * but are censused so a new one is a conscious choice.
 * FilledTonalButton/OutlinedButton/TextButton carry no requirement:
 * their M3 defaults are the secondary/tertiary spec (no token field
 * governs them), and sites customizing them already pass `colors=`.
 * A bare `AssistChip` likewise takes M3's surface container instead of
 * the chip tokens (zero census — it resolves through
 * `chipContainerColor`/`chipContentColor`); bare `SegmentedButton`s
 * are censused instead: no token field governs the segmented selected
 * fill either, so the M3 default row is the house form, pinned per
 * file so a new segmented row is a conscious choice.
 *
 * Motion specs are NOT guarded here: `MotionTokenRatchetTest`
 * (core-ui) owns that arm (ADR-0025 decisions 3+20) over the same
 * roots, stronger (spec constructors incl. `keyframes(`, literal and
 * conditional `durationMillis =`). A second copy here would drift
 * weaker; see that test.
 *
 * TextStyle arm — a literal `TextStyle(` freezes a full style outside
 * the typography slots (which carry each variant's scale). Residue:
 * the MPV subtitle overlay, whose style is built from the user's
 * subtitle preferences over video, not from a slot.
 *
 * Bare-divider arm (zero census) — a divider with no `color=` takes M3's
 * full-strength outlineVariant; every section divider resolves through
 * `fadedOutlineVariantColor()`. Span-based like the field-colors arm.
 *
 * Bare-topAppBar arm (zero census) — a top bar with no `colors=` takes
 * M3's surface container with a tonal scrolled step; house top bars pin
 * the container/scrolled pair through `TopAppBarDefaults.topAppBarColors`
 * (transparent over the background brush, surface where there is none).
 *
 * Direct-snackbar arm (zero census) — snackbars render through
 * `JellyPlaySnackbarContent`/`JellyPlaySnackbarHost` (core-ui); a direct
 * M3 `Snackbar(` takes the stock inverse paint.
 *
 * Zero-elevation arm — `tonalElevation`/`shadowElevation`/
 * `defaultElevation` literals of 0.dp restate the M3 defaults and freeze
 * the reading; flat-panel rows gate through `flatPanels` instead, and
 * always-flat surfaces simply omit the argument. Per the ADR-0024
 * amendment, elevations at previously unconditional sites now resolve
 * through `flatPanelElevation()`, so they flatten on flat-panel rows. Conditional spellings
 * (`= if (...) 0.dp else N.dp`) census too: EpisodePickerSheet's
 * selection-OR site is the one residue — its flat condition combines with
 * selection state, so the combined condition spells out explicitly
 * (the `flatPanelElevation` KDoc carve-out) instead of folding.
 * `Modifier.shadow(N.dp)` literals are outside this arm; panel shadows
 * gate through `flatPanelElevation()` (the trickplay seek-preview and
 * audio up-next cards are the folded sites) by diff review.
 *
 * Bare-tabRow arm — tab rows with no `containerColor=` take M3's surface
 * container; censused so a new tab row is a conscious choice (the five
 * residues are plain-surface filter/admin tabs; artwork-backed tab rows
 * already pin a transparent container).
 *
 * Bare-card arm (zero census) — a `Card`/`OutlinedCard` with no `colors=` paints M3's
 * `surfaceContainerHighest` default on every variant; house cards pin
 * the panel step through `settingsGroupContainerColor()`. Span-based.
 *
 * Bare-datePicker arm (zero census) — a `DatePickerDialog` with no
 * `colors=` paints M3's raised container, off-family with every other
 * dialog's surface paint; the container resolves through
 * `DatePickerDefaults.colors`.
 *
 * Raw-border arm — a literal `Modifier.border(N.dp, …)` hand-folds a
 * hairline outside the `bundleBorder`/`appearanceBorder` contract.
 * Residues are deliberate legibility rings: the accent picker's
 * selection rings (must separate from the container in every scheme,
 * Minimal included), a settings dot ring keeping pale preview dots
 * visible, and the trickplay peek's white ring over video.
 *
 * On-artwork ink (documented, not censused) — ink drawn directly on an
 * artwork/backdrop gradient resolves through `backdropInkColor()`
 * (ExtendedColors): black on a light backdrop tone, white on a dark one.
 * CompanionDashboard and PlayOnCompanionScreen thread one such ink
 * through their sub-composables (a legibility fix for light-theme
 * fallback gradients, where fixed white text vanished); no literal arm
 * guards it because the right ink is artwork-dependent — a new
 * on-artwork ink site folds through `backdropInkColor` instead of
 * `Color.White`/`onSurface`.
 *
 * Heuristic (accepted): comment-only lines are skipped; a literal inside
 * a trailing comment on a code line still counts.
 */
class ThemeTokenRatchetTest {

    private val shapeCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/image/PhotoFolderPoster.kt" to 1,
        "shared/feature/insights/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/insights/heatmap/WatchProgressHeatmapScreen.kt" to 1,
        "shared/feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/components/PlayShuffleSplitButton.kt" to 2,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/EpisodePickerSheet.kt" to 1,
    )

    private val hexCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/AccentColorPicker.kt" to 5,
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/ParentalRatingPalette.kt" to 18,
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/cards/MediaTagOverlay.kt" to 17,
        "shared/feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/statistics/detail/UserStatisticsDetailScreen.kt" to 3,
        "shared/feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/DownloadDetailsSheet.kt" to 1,
        "shared/feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/MediaDetailBodySections.kt" to 5,
        "shared/feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/ActivityFeedScreen.kt" to 2,
        "shared/feature/player-book/src/commonMain/kotlin/com/raulshma/jellyplay/feature/book/ReaderSelection.kt" to 4,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/TvControllableSeekBar.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/MediaTagSettingsScreen.kt" to 2,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SubtitleStylePreview.kt" to 2,
    )

    private val fontSizeCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/seerr/SeerrMediaCard.kt" to 1,
        "shared/feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/MediaOptionsMenu.kt" to 1,
        "shared/feature/insights/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/insights/heatmap/WatchProgressHeatmapScreen.kt" to 2,
        "shared/feature/player-audio/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/audio/lyrics/KaraokeLyricsView.kt" to 2,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/BufferingDiagnosticsPill.kt" to 2,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/ProgressiveLoadingHud.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/VideoStatsOverlay.kt" to 3,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/GestureOverlay.kt" to 2,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/CompanionDashboard.kt" to 1,
    )

    private val monoCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/MarkdownText.kt" to 2,
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/arr/ReleaseSearchSheet.kt" to 1,
        "shared/feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/logs/LogsScreen.kt" to 1,
        "shared/feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/QuickConnectScreen.kt" to 1,
        "shared/feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/DetailExternalLinks.kt" to 1,
        "shared/feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/MediaInfoSections.kt" to 1,
        "shared/feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/DownloadDetailsSheet.kt" to 3,
        "shared/feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/ManageMovieScreen.kt" to 1,
        "shared/feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/ManageSeriesScreen.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/VideoPlayerScreenGestures.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/AVSyncSheet.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/BufferingDiagnosticsPill.kt" to 2,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/ChapterPickerSheet.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/GestureOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/PauseIdleOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/PlaybackInfoOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/ProgressiveLoadingHud.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SubtitleCueSearchSheet.kt" to 4,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SubtitleDelayOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SubtitleManagerSection.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SubtitleStyleControls.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/TrickplayFilmstripOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/TrickplayFullscreenOverlay.kt" to 3,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/TrickplayOverlay.kt" to 2,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/TvControllableSeekBar.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/VideoStatsOverlay.kt" to 3,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/AppLogsScreen.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SeerrSettingsScreen.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SettingsPickers.kt" to 2,
    )

    private val chipTintCensus = emptyMap<String, Int>()
    private val disabledInkCensus = emptyMap<String, Int>()
    private val fadedDividerCensus = mapOf(
        "apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/DesktopTitleBar.kt" to 1,
        "shared/feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeSectionConfigSheet.kt" to 1,
        "shared/feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/SyncDetailsSheet.kt" to 1,
        "shared/feature/insights/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/insights/heatmap/WatchProgressHeatmapScreen.kt" to 4,
        "shared/feature/onboarding/src/commonMain/kotlin/com/raulshma/jellyplay/feature/onboarding/components/OnboardingControls.kt" to 1,
        "shared/feature/requests/src/commonMain/kotlin/com/raulshma/jellyplay/feature/requests/RequestsFilterBar.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/components/PreferenceDiffComponents.kt" to 1,
    )
    private val zeroElevationCensus = mapOf(
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/EpisodePickerSheet.kt" to 1,
    )
    private val switchColorsCensus = emptyMap<String, Int>()
    private val fieldBorderCensus = emptyMap<String, Int>()
    private val checkboxPrimaryCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/SeasonEpisodeRows.kt" to 1,
    )
    private val sliderPrimaryCensus = mapOf(
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SubtitleStyleControls.kt" to 4,
    )
    private val synthwaveBranchCensus = emptyMap<String, Int>()
    private val directCircularCensus = emptyMap<String, Int>()
    private val elevatedCardCensus = emptyMap<String, Int>()
    private val directPullRefreshCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/PullToRefreshBox.kt" to 1,
    )
    private val cardLowCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/sheets/SheetComponents.kt" to 1,
        "shared/feature/insights/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/insights/heatmap/WatchProgressHeatmapScreen.kt" to 1,
    )
    private val kindBranchCensus = mapOf(
        "shared/feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/MediaDetailActionButtons.kt" to 5,
        "shared/feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/MediaStreamPicker.kt" to 2,
    )
    private val directSheetCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/seerr/SeerrRequestDialog.kt" to 1,
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/sheets/TvSafeSheet.kt" to 1,
        "shared/feature/insights/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/insights/heatmap/WatchProgressHeatmapScreen.kt" to 1,
    )
    private val directLinearCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/downloads/DeleteDownloadedEpisodesSheet.kt" to 1,
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/downloads/SeriesDownloadSheet.kt" to 1,
        "shared/feature/arrqueue/src/commonMain/kotlin/com/raulshma/jellyplay/feature/arrqueue/ArrQueueScreen.kt" to 1,
        "shared/feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/DownloadDetailsSheet.kt" to 1,
        "shared/feature/newsletter/src/commonMain/kotlin/com/raulshma/jellyplay/feature/newsletter/NewsletterContinueWatching.kt" to 1,
        "shared/feature/player-audio/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/audio/AmbientScreen.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/ActiveDevicesRow.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/JellyPlaySyncScreen.kt" to 1,
        "shared/feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/channeldetail/ChannelDetailContent.kt" to 2,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/PauseDetailsOverlay.kt" to 1,
    )
    private val rawPrimaryCensus = mapOf(
        "app/src/main/java/com/raulshma/jellyplay/components/PlayOnCompanionScreen.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/CompanionDashboard.kt" to 1,
    )
    private val lineHeightCensus = mapOf(
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/CompanionDashboard.kt" to 1,
        "shared/feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/MediaOptionsMenu.kt" to 1,
        "shared/feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/SeerrDetailScreen.kt" to 1,
        "shared/feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/SeerrDetailSections.kt" to 2,
        "shared/feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/SeerrDetailSeasons.kt" to 1,
    )
    private val letterSpacingCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/seerr/SeerrMediaCard.kt" to 1,
        "shared/feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeHero.kt" to 1,
        "shared/feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeSearchOverlay.kt" to 1,
        "shared/feature/player-audio/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/audio/AudioPlayerTopBar.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/CastIndicatorOverlay.kt" to 2,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/NextEpisodeOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/PlaybackInfoOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/PlaybackMetadataRow.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SegmentSkipOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/StillWatchingOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/TrickplayOverlay.kt" to 1,
        "shared/feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/VideoStatsOverlay.kt" to 1,
    )
    private val segmentedButtonCensus = mapOf(
        "shared/feature/calendar/src/commonMain/kotlin/com/raulshma/jellyplay/feature/calendar/UpcomingCalendarScreen.kt" to 2,
        "shared/feature/downloads/src/commonMain/kotlin/com/raulshma/jellyplay/feature/downloads/DownloadGroupRows.kt" to 1,
        "shared/feature/onboarding/src/commonMain/kotlin/com/raulshma/jellyplay/feature/onboarding/components/SeerrStep.kt" to 3,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/ArrSettingsScreen.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/JellyPlayUserRatingsScreen.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SeerrSettingsScreen.kt" to 5,
        "shared/feature/subtitle-tester/src/androidMain/kotlin/com/raulshma/jellyplay/feature/subtitle/tester/SubtitleTesterScreen.kt" to 1,
    )
    private val textStyleCensus = mapOf(
        "shared/feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/MpvSubtitleOverlay.kt" to 2,
    )
    private val fabCensus = mapOf(
        "shared/feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/users/UsersScreen.kt" to 1,
        "shared/feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/ServerListScreen.kt" to 1,
        "shared/feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/UserSelectionScreen.kt" to 1,
        "shared/feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/moodplaylist/MoodPlaylistDetailScreen.kt" to 1,
        "shared/feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/playlists/PlaylistsScreen.kt" to 1,
        "shared/feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/smartplaylist/SmartPlaylistDetailScreen.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/UserManagementScreen.kt" to 1,
        "shared/feature/syncplay/src/commonMain/kotlin/com/raulshma/jellyplay/feature/syncplay/SyncPlayScreen.kt" to 1,
    )
    private val bareTabRowCensus = mapOf(
        "shared/feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/logs/LogsScreen.kt" to 1,
        "shared/feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/mediacleanup/MediaCleanupScaffold.kt" to 1,
        "shared/feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/plugins/PluginsScreen.kt" to 1,
        "shared/feature/downloads/src/commonMain/kotlin/com/raulshma/jellyplay/feature/downloads/OfflineLibraryScreen.kt" to 1,
        "shared/feature/editor/src/commonMain/kotlin/com/raulshma/jellyplay/feature/editor/EditorScreen.kt" to 1,
    )
    private val rawBorderCensus = mapOf(
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/AccentColorPicker.kt" to 6,
        "shared/core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/cards/TrickplayPeekOverlay.kt" to 1,
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SettingsPickers.kt" to 1,
    )

    private val shapeRegex = Regex("""RoundedCornerShape\(""")
    private val hexRegex = Regex("""Color\(0x[0-9A-Fa-f]+L?\s*(?:\)|\s+(?:or|and)\b)""")
    private val fontSizeRegex = Regex("""fontSize\s*=\s*\d+\.?\d*\.sp""")
    private val monoRegex = Regex("""FontFamily\.Monospace""")
    private val chipTintRegex = Regex(
        """selectedContainerColor\s*=\s*[\w.]*primary\.copy\(alpha|containerColor\s*=\s*if\s*\([^)]*\)\s*[\w.]*primary\.copy\(alpha""",
    )
    private val disabledInkRegex = Regex("""onSurface\.copy\(alpha\s*=\s*0\.38f\)""")
    private val fadedOutlineVariantColorArgRegex =
        Regex("""\bcolor\s*=\s*(?:MaterialTheme\.)?colorScheme\.outlineVariant(?:\.copy\(alpha\s*=\s*0\.[345]f\))?""")
    private val fadedDividerBackgroundRegex =
        Regex("""\.background\(\s*(?:MaterialTheme\.)?colorScheme\.outlineVariant\.copy\(alpha\s*=\s*0\.[345]f\)""")
    private val switchColorsRegex = Regex("""SwitchDefaults\.colors\(""")
    private val rawPrimaryRegex = Regex("""containerColor\s*=\s*(?:MaterialTheme\.)?colorScheme\.primary\s*[,)]""")
    private val fieldBorderRegex =
        Regex("""(?:focusedBorderColor\s*=\s*(?:MaterialTheme\.)?colorScheme\.primary|unfocusedBorderColor\s*=\s*(?:MaterialTheme\.)?colorScheme\.outlineVariant\.copy\(alpha\s*=\s*0\.5f\))\s*[,)]""")
    private val checkboxPrimaryRegex =
        Regex("""checkedColor\s*=\s*(?:MaterialTheme\.)?colorScheme\.primary\s*[,)]|CheckboxDefaults\.colors\(\s*\)""")
    private val sliderPrimaryRegex = Regex(
        """(?:thumbColor|activeTrackColor)\s*=\s*(?:MaterialTheme\.)?colorScheme\.primary\s*[,)]|""" +
            """(?:thumbColor|activeTrackColor)\s*=\s*if\s*\([^)]*\)\s*(?:MaterialTheme\.)?colorScheme\.primary\b""",
    )
    private val synthwaveBranchRegex = Regex("""LocalIsSynthwave\.current""")
    private val directCircularRegex = Regex("""(?<!JellyPlay)CircularProgressIndicator\(""")
    private val directLinearRegex = Regex("""(?<!JellyPlay)LinearProgressIndicator\(""")
    private val elevatedCardRegex = Regex("""ElevatedCard\(""")
    private val directPullRefreshRegex = Regex("""material3\.pulltorefresh\.PullToRefreshBox""")
    private val cardLowRegex =
        Regex("""colorScheme\.surfaceContainerLow\b""")
    private val kindBranchRegex = Regex(
        """(?:transportKind|primaryAction\.kind|selectionFill)\s*==|""" +
            """when\s*\([^)]*(?:transportKind|primaryAction\.kind|selectionFill)""",
    )
    private val directSheetRegex = Regex("""(?<!\w)ModalBottomSheet\(""")
    private val textFieldCallRegex = Regex("""(?<!\w)(?:OutlinedTextField|TextField)\(""")
    private val colorsArgRegex = Regex("""\bcolors\s*=""")
    private val lineHeightRegex = Regex("""lineHeight\s*=\s*-?\d+\.?\d*\.(?:sp|em)\b""")
    private val letterSpacingRegex = Regex("""letterSpacing\s*=\s*-?\d+\.?\d*\.(?:sp|em)\b""")
    private val textStyleRegex = Regex("""TextStyle\(""")
    private val buttonCallRegex = Regex("""(?<!\w)Button\(""")
    private val switchCallRegex = Regex("""(?<!\w)Switch\(""")
    private val filterChipCallRegex = Regex("""(?<!\w)FilterChip\(""")
    private val assistChipCallRegex = Regex("""(?<!\w)AssistChip\(""")
    private val segmentedButtonCallRegex = Regex("""(?<!\w)SegmentedButton\(""")
    private val fabCallRegex =
        Regex("""(?<!\w)(?:FloatingActionButton|ExtendedFloatingActionButton|SmallFloatingActionButton|LargeFloatingActionButton)\(""")
    private val containerColorArgRegex = Regex("""\bcontainerColor\s*=""")
    private val dividerCallRegex = Regex("""(?<!\w)(?:HorizontalDivider|VerticalDivider)\(""")
    private val dividerColorArgRegex = Regex("""\bcolor\s*=""")
    private val topAppBarCallRegex =
        Regex("""(?<!\w)(?:CenterAlignedTopAppBar|MediumTopAppBar|LargeTopAppBar|TopAppBar)\(""")
    private val snackbarCallRegex = Regex("""(?<!\w)Snackbar\(""")
    private val zeroElevationRegex =
        Regex("""(?:tonalElevation|shadowElevation|defaultElevation)\s*=\s*(?:if\s*\([^)]*\)\s*)?0\.dp\b""")
    private val tabRowCallRegex = Regex("""(?<!\w)(?:ScrollableTabRow|PrimaryTabRow|TabRow)\(""")
    private val cardCallRegex = Regex("""(?<!\w)(?:Card|OutlinedCard)\(""")
    private val datePickerDialogCallRegex = Regex("""(?<!\w)DatePickerDialog\(""")
    private val rawBorderRegex = Regex("""\.border\(\s*\d+\.?\d*\.dp\s*,""")
    private val borderStrokeArgRegex =
        Regex("""border\s*=\s*(?:androidx\.compose\.foundation\.)?BorderStroke\(""")
    private val monoFallbackCallRegex = Regex("""(?<!\w)monoStyleOr\(""")

    companion object {
        /**
         * Every UI source file, walked and read ONCE for the whole class
         * (companion-cached across test methods): each arm used to re-walk
         * the same roots. Root existence asserts + per-root floors keep
         * the scan from passing vacuously if the repo layout moves (the
         * MotionTokenRatchetTest idiom).
         */
        private val scannedSources: List<ScannedSource> by lazy {
            loadScannedSources(repoRoot())
        }

        private fun repoRoot(): File {
            var dir: File? = File(System.getProperty("user.dir")).absoluteFile
            while (dir != null && !File(dir, "settings.gradle.kts").isFile) dir = dir.parentFile
            return requireNotNull(dir) {
                "could not locate settings.gradle.kts from ${System.getProperty("user.dir")}"
            }
        }

        private fun loadScannedSources(root: File): List<ScannedSource> {
            val roots = listOf(
                "shared/feature" to 50,
                "shared/core/ui" to 50,
                "app/src" to 50,
                "apps/desktop/src" to 50,
            )
            val out = mutableListOf<ScannedSource>()
            for ((relativeRoot, floor) in roots) {
                val dir = File(root, relativeRoot)
                assertTrue(dir.isDirectory, "missing scan root $relativeRoot — repo layout changed?")
                val files = dir.walkTopDown().filter { file ->
                    if (!file.isFile || file.extension != "kt") return@filter false
                    val path = file.path.replace(File.separatorChar, '/')
                    !file.name.endsWith("Test.kt") &&
                        !path.contains("/commonTest/") &&
                        !path.contains("/jvmTest/") &&
                        !path.contains("/androidHostTest/") &&
                        !path.contains("/src/test/") &&
                        !path.contains("/build/")
                }.toList()
                assertTrue(
                    files.size >= floor,
                    "scan root $relativeRoot contributed only ${files.size} files (floor $floor) — " +
                        "the scan silently shrank; fix ThemeTokenRatchetTest instead of passing vacuously.",
                )
                for (file in files) {
                    val lines = file.readLines()
                    out += ScannedSource(
                        relativePath = file.relativeTo(root).path.replace(File.separatorChar, '/'),
                        lines = lines,
                        spanText = lines.joinToString("\n") { line ->
                            val trimmed = line.trimStart()
                            if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) "" else line
                        },
                    )
                }
            }
            assertTrue(out.size >= 1000, "scanned only ${out.size} UI files — the scan roots changed")
            return out
        }
    }

    private data class ScannedSource(
        val relativePath: String,
        val lines: List<String>,
        val spanText: String,
    )

    /**
     * Counts over the whole-file span text (comment-only lines blanked),
     * not per line: `\s*` in the arm regexes then also matches a newline,
     * so a value split onto the next line (`containerColor =\n…primary`)
     * cannot evade its arm by line-breaking.
     */
    private fun census(regex: Regex): Map<String, Int> {
        val result = sortedMapOf<String, Int>()
        for (source in scannedSources) {
            val count = regex.findAll(source.spanText).count()
            if (count > 0) {
                result[source.relativePath] = count
            }
        }
        return result
    }

    private fun assertCensus(label: String, actual: Map<String, Int>, expected: Map<String, Int>) {
        val problems = mutableListOf<String>()
        for (path in (actual.keys + expected.keys).sorted()) {
            val a = actual[path] ?: 0
            val e = expected[path] ?: 0
            if (a != e) problems += "  $path: expected $e literal(s), found $a"
        }
        assertTrue(
            problems.isEmpty(),
            "$label literals drifted from the theme-token census (use ShapeCache / scheme colours; " +
                "semantic hex belongs in designsystem ExtendedColors.kt):\n" + problems.joinToString("\n"),
        )
    }

    @Test
    fun roundedCornerShapeLiteralsStayAtCensus() {
        assertCensus("RoundedCornerShape", census(shapeRegex), shapeCensus)
    }

    @Test
    fun hardcodedHexColoursStayAtCensus() {
        assertCensus("Color(0x…)", census(hexRegex), hexCensus)
    }

    @Test
    fun bareFontSizeLiteralsStayAtCensus() {
        assertCensus("fontSize = N.sp", census(fontSizeRegex), fontSizeCensus)
    }

    @Test
    fun literalLineHeightsStayAtCensus() {
        assertCensus("lineHeight = N.sp/em", census(lineHeightRegex), lineHeightCensus)
    }

    @Test
    fun literalLetterSpacingsStayAtCensus() {
        assertCensus("letterSpacing = N.sp/em", census(letterSpacingRegex), letterSpacingCensus)
    }

    @Test
    fun rawMonospaceUsesStayAtCensus() {
        val monoUses = census(monoRegex)
        assertCensus("FontFamily.Monospace", monoUses, monoCensus)
        // Count alone cannot enforce the KDoc claim above (a swapped-in
        // residue nets the same count): every use must additionally lie
        // inside a monoStyleOr fallback span in the same file.
        val insideFallback = spanOccurrenceCounts(monoFallbackCallRegex, monoRegex)
        assertTrue(
            insideFallback == monoUses,
            "FontFamily.Monospace outside a monoStyleOr fallback (every use must sit " +
                "inside monoStyleOr(...), the NONE-arm fold):\n" +
                (monoUses.keys + insideFallback.keys).sorted().joinToString("\n") { path ->
                    "  $path: ${monoUses[path] ?: 0} total, ${insideFallback[path] ?: 0} inside monoStyleOr"
                },
        )
    }

    @Test
    fun tintedSelectedChipWashesStayAtCensus() {
        assertCensus("selectedContainerColor = primary.copy(alpha = …)", census(chipTintRegex), chipTintCensus)
    }

    @Test
    fun disabledInkHandFoldsStayAtCensus() {
        assertCensus("onSurface.copy(alpha = 0.38f)", census(disabledInkRegex), disabledInkCensus)
    }

    @Test
    fun fadedDividerHandFoldsStayAtCensus() {
        assertCensus(
            "Divider color = outlineVariant@0.3f (span-based, any argument order)",
            spanContentCounts(dividerCallRegex, fadedOutlineVariantColorArgRegex),
            fadedDividerCensus,
        )
        assertCensus(
            "divider-equivalent .background(outlineVariant@0.3f/0.4f/0.5f) boxes",
            census(fadedDividerBackgroundRegex),
            emptyMap(),
        )
    }

    @Test
    fun screenLevelSwitchColorsStayAtCensus() {
        assertCensus("SwitchDefaults.colors(", census(switchColorsRegex), switchColorsCensus)
    }

    @Test
    fun rawPrimaryButtonContainersStayAtCensus() {
        assertCensus("containerColor = colorScheme.primary", census(rawPrimaryRegex), rawPrimaryCensus)
    }

    @Test
    fun rawFieldBorderHandFoldsStayAtCensus() {
        assertCensus(
            "focusedBorderColor = colorScheme.primary / unfocused outlineVariant@0.5f",
            census(fieldBorderRegex),
            fieldBorderCensus,
        )
    }

    @Test
    fun primaryCheckboxRestatementsStayAtCensus() {
        assertCensus("checkedColor = colorScheme.primary", census(checkboxPrimaryRegex), checkboxPrimaryCensus)
    }

    @Test
    fun primarySliderRestatementsStayAtCensus() {
        assertCensus(
            "thumbColor/activeTrackColor = colorScheme.primary",
            census(sliderPrimaryRegex),
            sliderPrimaryCensus,
        )
    }

    @Test
    fun synthwaveChromeBranchesStayAtCensus() {
        assertCensus("LocalIsSynthwave.current", census(synthwaveBranchRegex), synthwaveBranchCensus)
    }

    @Test
    fun directCircularIndicatorsStayAtCensus() {
        assertCensus("CircularProgressIndicator(", census(directCircularRegex), directCircularCensus)
    }

    @Test
    fun directLinearIndicatorsStayAtCensus() {
        assertCensus("LinearProgressIndicator(", census(directLinearRegex), directLinearCensus)
    }

    @Test
    fun elevatedCardsStayAtCensus() {
        assertCensus("ElevatedCard(", census(elevatedCardRegex), elevatedCardCensus)
    }

    @Test
    fun directPullRefreshBoxesStayAtCensus() {
        assertCensus(
            "material3.pulltorefresh.PullToRefreshBox",
            census(directPullRefreshRegex),
            directPullRefreshCensus,
        )
    }

    @Test
    fun cardLowContainersStayAtCensus() {
        assertCensus(
            "surfaceContainerLow literals (panel picks resolve through settingsGroupContainerColor())",
            census(cardLowRegex),
            cardLowCensus,
        )
    }

    @Test
    fun tokenKindBranchesStayAtCensus() {
        assertCensus(
            "transportKind/primaryAction.kind/selectionFill ==",
            census(kindBranchRegex),
            kindBranchCensus,
        )
    }

    @Test
    fun directBottomSheetsStayAtCensus() {
        assertCensus("ModalBottomSheet(", census(directSheetRegex), directSheetCensus)
    }

    @Test
    fun literalTextStylesStayAtCensus() {
        assertCensus("TextStyle(", census(textStyleRegex), textStyleCensus)
    }

    /**
     * Span arm companion to the field-colors arm: a primary Button with no
     * `colors=` fills raw scheme primary on every variant, a bare Switch
     * takes M3's collapsed unchecked thumb, and a bare FilterChip takes
     * M3's secondaryContainer selected fill — each bypassing its resolver.
     * FABs may stay bare by spec but are censused (see header).
     */
    @Test
    fun bareButtonsSwitchesChipsAndFabsStayAtCensus() {
        val buttons = spanBareCounts(buttonCallRegex, colorsArgRegex)
        assertTrue(
            buttons.isEmpty(),
            "Buttons without colors= drifted from the theme-token census (every primary " +
                "button resolves through primaryActionColor()/primaryActionContentColor()):\n" +
                buttons.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare button(s)" },
        )
        val switches = spanBareCounts(switchCallRegex, colorsArgRegex)
        assertTrue(
            switches.isEmpty(),
            "Switches without colors= drifted from the theme-token census (every switch " +
                "resolves through settingsSwitchColors()):\n" +
                switches.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare switch(es)" },
        )
        val chips = spanBareCounts(filterChipCallRegex, colorsArgRegex)
        assertTrue(
            chips.isEmpty(),
            "FilterChips without colors= drifted from the theme-token census (every chip " +
                "resolves through chipContainerColor/chipContentColor):\n" +
                chips.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare chip(s)" },
        )
        assertCensus(
            "bare FABs (no containerColor=)",
            spanBareCounts(fabCallRegex, containerColorArgRegex),
            fabCensus,
        )
        val assistChips = spanBareCounts(assistChipCallRegex, colorsArgRegex)
        assertTrue(
            assistChips.isEmpty(),
            "AssistChips without colors= drifted from the theme-token census (every chip " +
                "resolves through chipContainerColor/chipContentColor):\n" +
                assistChips.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare assist chip(s)" },
        )
        assertCensus(
            "bare SegmentedButtons (no colors=)",
            spanBareCounts(segmentedButtonCallRegex, colorsArgRegex),
            segmentedButtonCensus,
        )
    }

    /**
     * Bare-divider span arm: a divider with no `color=` takes M3's
     * full-strength outlineVariant instead of `fadedOutlineVariantColor()`.
     */
    @Test
    fun bareDividersStayAtCensus() {
        val offenders = spanBareCounts(dividerCallRegex, dividerColorArgRegex)
        assertTrue(
            offenders.isEmpty(),
            "Dividers without color= drifted from the theme-token census (every section " +
                "divider resolves through fadedOutlineVariantColor()):\n" +
                offenders.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare divider(s)" },
        )
    }

    /**
     * Bare-topAppBar span arm: a top bar with no `colors=` takes M3's
     * surface container with a tonal scrolled step instead of the house
     * container/scrolled pair.
     */
    @Test
    fun bareTopAppBarsStayAtCensus() {
        val offenders = spanBareCounts(topAppBarCallRegex, colorsArgRegex)
        assertTrue(
            offenders.isEmpty(),
            "TopAppBars without colors= drifted from the theme-token census (every top bar " +
                "resolves through TopAppBarDefaults.topAppBarColors with the house " +
                "container/scrolled pair):\n" +
                offenders.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare top app bar(s)" },
        )
    }

    @Test
    fun directSnackbarsStayAtCensus() {
        assertCensus(
            "direct Snackbar(",
            census(snackbarCallRegex),
            emptyMap(),
        )
    }

    @Test
    fun literalZeroElevationsStayAtCensus() {
        assertCensus(
            "tonalElevation/shadowElevation/defaultElevation = 0.dp literals",
            census(zeroElevationRegex),
            zeroElevationCensus,
        )
    }

    @Test
    fun bareTabRowsStayAtCensus() {
        assertCensus(
            "bare TabRows (no containerColor=)",
            spanBareCounts(tabRowCallRegex, containerColorArgRegex),
            bareTabRowCensus,
        )
    }

    /**
     * Bare-card span arm: a `Card` with no `colors=` paints M3's
     * `surfaceContainerHighest` default instead of the house panel step.
     */
    @Test
    fun bareCardsStayAtCensus() {
        val offenders = spanBareCounts(cardCallRegex, colorsArgRegex)
        assertTrue(
            offenders.isEmpty(),
            "Cards without colors= drifted from the theme-token census (every card carries " +
                "explicit colors=; the house paint is settingsGroupCardColors(), and cards " +
                "with a custom content ink pass it through CardDefaults.cardColors(...)):\n" +
                offenders.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare card(s)" },
        )
    }

    @Test
    fun bareDatePickerDialogsStayAtCensus() {
        val offenders = spanBareCounts(datePickerDialogCallRegex, colorsArgRegex)
        assertTrue(
            offenders.isEmpty(),
            "DatePickerDialogs without colors= drifted from the theme-token census (the " +
                "dialog container resolves through DatePickerDefaults.colors):\n" +
                offenders.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare date picker dialog(s)" },
        )
    }

    @Test
    fun rawBorderLiteralsStayAtCensus() {
        assertCensus(
            "Modifier.border(N.dp, …) literals",
            census(rawBorderRegex),
            rawBorderCensus,
        )
        assertCensus(
            "direct border = BorderStroke(…) (wrap legacy strokes in bundleBorder(…))",
            census(borderStrokeArgRegex),
            emptyMap(),
        )
    }

    /**
     * Balanced-paren span extraction over [ScannedSource.spanText]
     * (comment-only lines blanked, so a commented-out call cannot count
     * either way). String/char/comment contents are blanked first
     * (offsets preserved), so a `"("` in a string cannot unbalance a
     * span or swallow a following call's `colors=`. An unbalanced call
     * (no closing paren found) fails safe: only its head is returned,
     * so a bare-check counts it instead of silently dropping it.
     */
    private fun callSpans(text: String, callRegex: Regex): List<String> {
        val cleaned = blankStringsAndComments(text)
        val spans = mutableListOf<String>()
        for (match in callRegex.findAll(cleaned)) {
            var depth = 0
            var end = -1
            for (i in match.range.first until cleaned.length) {
                when (cleaned[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) {
                            end = i
                            break
                        }
                    }
                }
            }
            spans += if (end < 0) {
                cleaned.substring(match.range.first, match.range.last + 1)
            } else {
                cleaned.substring(match.range.first, end + 1)
            }
        }
        return spans
    }

    /** Same-length copy with string/char/comment contents blanked (newlines kept). */
    private fun blankStringsAndComments(text: String): String {
        val out = text.toCharArray()
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("\"\"\"", i) -> {
                    val close = text.indexOf("\"\"\"", i + 3)
                    val stop = if (close < 0) text.length else close + 3
                    for (j in i until stop) if (out[j] != '\n') out[j] = ' '
                    i = stop
                }
                text[i] == '"' || text[i] == '\'' -> {
                    val quote = text[i]
                    out[i] = ' '
                    var j = i + 1
                    while (j < text.length && text[j] != '\n' && text[j] != quote) {
                        if (text[j] == '\\' && j + 1 < text.length) {
                            out[j] = ' '
                            if (out[j + 1] != '\n') out[j + 1] = ' '
                            j += 2
                        } else {
                            out[j] = ' '
                            j++
                        }
                    }
                    if (j < text.length && text[j] == quote) out[j] = ' '
                    i = if (j < text.length) j + 1 else j
                }
                text.startsWith("//", i) -> {
                    var j = i
                    while (j < text.length && text[j] != '\n') {
                        out[j] = ' '
                        j++
                    }
                    i = j
                }
                text.startsWith("/*", i) -> {
                    var depth = 1
                    var j = i + 2
                    while (j < text.length && depth > 0) {
                        when {
                            text.startsWith("/*", j) -> {
                                depth++
                                j += 2
                            }
                            text.startsWith("*/", j) -> {
                                depth--
                                j += 2
                            }
                            else -> j++
                        }
                    }
                    for (k in i until minOf(j, text.length)) if (out[k] != '\n') out[k] = ' '
                    i = j
                }
                else -> i++
            }
        }
        return String(out)
    }

    private fun spanBareCounts(
        callRegex: Regex,
        requiredArgRegex: Regex,
    ): Map<String, Int> {
        val result = sortedMapOf<String, Int>()
        for (source in scannedSources) {
            val bare = callSpans(source.spanText, callRegex)
                .count { !requiredArgRegex.containsMatchIn(it) }
            if (bare > 0) {
                result[source.relativePath] = bare
            }
        }
        return result
    }

    private fun spanContentCounts(
        callRegex: Regex,
        contentRegex: Regex,
    ): Map<String, Int> {
        val result = sortedMapOf<String, Int>()
        for (source in scannedSources) {
            val hits = callSpans(source.spanText, callRegex)
                .count { contentRegex.containsMatchIn(it) }
            if (hits > 0) {
                result[source.relativePath] = hits
            }
        }
        return result
    }

    /** Per-file count of [contentRegex] occurrences inside [callRegex] spans. */
    private fun spanOccurrenceCounts(
        callRegex: Regex,
        contentRegex: Regex,
    ): Map<String, Int> {
        val result = sortedMapOf<String, Int>()
        for (source in scannedSources) {
            val hits = callSpans(source.spanText, callRegex)
                .sumOf { contentRegex.findAll(it).count() }
            if (hits > 0) {
                result[source.relativePath] = hits
            }
        }
        return result
    }

    /**
     * Span arm: a text-field call whose balanced-paren span carries no
     * `colors =` argument renders M3's default borders on every variant.
     * `BasicTextField(` is excluded — no `colors=` border pair exists there.
     */
    @Test
    fun bareTextFieldsStayAtCensus() {
        val offenders = spanBareCounts(textFieldCallRegex, colorsArgRegex)
        assertTrue(
            offenders.isEmpty(),
            "Text fields without resolver colors= drifted from the theme-token census (every " +
                "field resolves borders through fieldFocusedBorderColor() / " +
                "fieldUnfocusedBorderColor(legacy)):\n" +
                offenders.entries.joinToString("\n") { "  ${it.key}: ${it.value} bare field(s)" },
        )
    }
}

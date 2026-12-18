package com.raulshma.jellyplay.feature.home

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.CuratedHeroEntry
import com.raulshma.jellyplay.core.model.Genre
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.HomeSection
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.OfflineMode
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSnapshot
import com.raulshma.jellyplay.core.model.seerr.DiscoverSectionType
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem

import com.raulshma.jellyplay.core.model.UserInfo

/**
 * The appearance/theme slice of [HomeUiState] — the fields that always
 * change together (one [AppearanceSlice] emission) and are read together (the
 * ArtworkThemeWrapper + backdrop pair). Embedded as one value, following the
 * [SeerrRequestState] precedent: the prefs fold stays a one-line copy instead
 * of a per-field hand-sync.
 */
@Immutable
data class AppearanceUiState(
    val dynamicTheming: Boolean = true,
    val oledMode: Boolean = false,
    val colorStyle: com.raulshma.jellyplay.core.model.ColorStyle = com.raulshma.jellyplay.core.model.ColorStyle.TONAL_SPOT,
    val accentColorSwatch: String = "dynamic",
    /**
     * The resolved posture's backdrop-blur row (the
     * `PerformanceConfigResolver` fold of level + overrides, resolved at the
     * VM's prefs emission) — the ambient-home-backdrop's render gate.
     * PERFORMANCE suppresses via AUTO; BALANCED keeps the backdrop. Default
     * true = the shipped OFF posture.
     */
    val backdropBlur: Boolean = true,
    /** The pull-to-refresh gesture master toggle. Default on. */
    val pullToRefreshEnabled: Boolean = true,
)

/**
 * The inline section-config sheet's whole input surface — the three pref
 * mirrors it reads (see [sectionConfigCapabilities]). Embedded as one value
 * so the prefs fold hands the sheet one slice instead of re-mirroring
 * [HomeSectionPrefs] field by field.
 */
@Immutable
data class SectionConfigState(
    val enabledHomeSectionTypes: Set<HomeSectionType> = HomeSectionType.CONFIGURABLE.toSet(),
    val homeSectionOrder: List<HomeSectionType> = HomeSectionType.CONFIGURABLE,
    /** Per-library DISABLED types keyed by library (folder) id. */
    val libraryHomeSectionOverrides: Map<String, Set<HomeSectionType>> = emptyMap(),
    /** The user's custom Discover rows (config order) — drives the dice affordance and inline row config. */
    val discoverRows: List<com.raulshma.jellyplay.core.model.DiscoverRowConfig> = emptyList(),
)

@Immutable
data class HomeUiState(
    /**
     * The rendered rows — a persistent list so the @Immutable bag's largest
     * field stays Compose-stable (a plain List parameter is unstable and
     * would un-skip every consumer). The refresher fold (the sole writer)
     * converts with `toImmutableList()` under an identity guard: the
     * refresher's own sections are a plain List rebuilt only on a real
     * sections change, so only genuinely new lists are re-wrapped.
     */
    val sections: ImmutableList<HomeSection> = persistentListOf(),
    /**
     * The plugin-curated hero billboards (the refresher's resolved
     * entries — see [HomeRefreshState.curatedHero]). The screen merges them
     * ahead of the local hero candidates and reads the headline/subhead
     * overrides for the featured item from here.
     */
    val curatedHero: List<CuratedHeroEntry> = emptyList(),
    /**
     * Continue Reading progress bars keyed by item id (the refresher's
     * book-fraction decodes — see [HomeRefreshState.bookProgressFractions]).
     * A book card missing from the map falls back to the percent reading of
     * its ticks, so the row renders even without a TOC cache.
     */
    val bookProgressFractions: Map<String, Float> = emptyMap(),
    /**
     * The offline twin of [bookProgressFractions]: the offline gate's decodes
     * from the local TOC cache, collected under the same gate as
     * [offlineLibrary]. The screen picks whichever map matches the active
     * render source, so the refresher stays the sole writer of the online
     * map and the gate of this one.
     */
    val offlineBookProgressFractions: Map<String, Float> = emptyMap(),
    /**
     * The load/refresh lifecycle as ONE mutually-exclusive phase, mirrored
     * from [HomeRefreshState.loadPhase] (the refresher is its sole writer,
     * like [sections]). The sealed migration of the former
     * `isLoading`/`isRefreshing`/`error` flag trio — see [HomeLoadPhase] for
     * what it replaced and the No-Content-flash invariant it makes
     * structurally impossible. The screen never reads flag combinations:
     * the verdicts below ([isLoading], [isRefreshing], [fetchFailed],
     * [isHardError]) are compiler-forced `when`s over this single carrier.
     */
    val loadPhase: HomeLoadPhase = HomeLoadPhase.ColdLoading,
    /**
     * True while a user-initiated offline→online transition is in progress,
     * so the Go-online affordances can show an inline spinner instead of
     * being silent. Mirrored from its single owner,
     * [com.raulshma.jellyplay.core.data.offline.OfflineModeManager.goingOnline].
     */
    val isGoingOnline: Boolean = false,
    /** Non-blocking notice shown when some (not all) home sections failed to load. */
    val partialLoadError: Boolean = false,
    val homeMode: HomeMode = HomeMode.VIDEO,
    /** The appearance/theme quintet — see [AppearanceUiState]. */
    val appearance: AppearanceUiState = AppearanceUiState(),
    val offlineMode: OfflineMode = OfflineMode.ONLINE,
    val offlineLibrary: List<OfflineMediaItem> = emptyList(),
    /**
     * Downloaded episodes (playback state joined, local artwork resolved),
     * collected under the same gate as [offlineLibrary]. Episodes are excluded
     * from the library itself by design — the offline library browse shows
     * series — so this is the offline home's only episode source, feeding the
     * Continue Watching and Next Up rows via [buildOfflineHomeSections].
     */
    val offlineEpisodes: List<OfflineMediaItem> = emptyList(),
    /**
     * The cached ONLINE home layout: section types, titles,
     * per-library rows and order from the last successful online fetch,
     * collected under the same gate as [offlineLibrary]. The offline home
     * mirrors it filtered to downloaded items (see buildOfflineHomeSections);
     * empty when no snapshot exists, in which case the generic derived rows
     * render instead.
     */
    val offlineLayoutSections: List<HomeSection> = emptyList(),
    /**
     * The CW/NextUp prefs the offline home rows must honor (enabled flags,
     * hidden CW items, excluded Next Up series, CW+NextUp merge). Built from
     * the same prefs snapshot that drives the online section query so the
     * offline home never contradicts the user's online home layout.
     */
    val offlineSectionPrefs: OfflineHomeSectionPrefs = OfflineHomeSectionPrefs(),
    /**
     * The hidden resume-row item ids (the client-side Continue Watching /
     * Next Up / Continue Reading overlay), mirrored from the same prefs
     * snapshot that drives the section query so the quick-action toggle can
     * resolve HIDE↔SHOW per card at long-press time. Restore lives in the
     * settings Home-display row and the detail ⋮ menu; the set roams via the
     * `cw` sync namespace.
     */
    val hiddenCwItemIds: Set<String> = emptySet(),
    /**
     * The single offline-render predicate, computed once per gate/library
     * emission by [computeHomeRenderSource] (see [HomeRenderSource]). The
     * screen branches and the VM's downloads-rendering gate read this value —
     * no site re-derives the predicate from [offlineMode] + error/sections.
     */
    val renderSource: HomeRenderSource = HomeRenderSource.Online,
    val discoverEnabled: Boolean = false,
    val homeHeroEnabled: Boolean = true,
    /** The hero block's presentation (`home_hero_style` pref mirror). */
    val homeHeroStyle: com.raulshma.jellyplay.core.model.HomeHeroStyle = com.raulshma.jellyplay.core.model.HomeHeroStyle.CAROUSEL,
    /** The hero's height scale (`home_hero_height` pref mirror). Default COMPACT. */
    val homeHeroHeight: com.raulshma.jellyplay.core.model.HomeHeroHeight = com.raulshma.jellyplay.core.model.HomeHeroHeight.COMPACT,
    /** The SLIDESHOW auto-advance pacing in seconds (`home_hero_slideshow_interval_sec` mirror). */
    val homeHeroSlideshowIntervalSec: Int = 8,
    val homeBackdropEnabled: Boolean = true,
    val showClock: Boolean = false,
    /**
     * Whether the home top header dock auto-hides on scroll-down and reappears
     * on scroll-up. Default `false` (current pinned behaviour). Read by
     * `HomeTopDockScrim`, which owns the hide animation so the orchestrator
     * never recomposes on scroll.
     */
    val hideTopHeaderOnScroll: Boolean = false,
    /** Time-aware greeting chip in the top dock. Default off. */
    val homeGreetingEnabled: Boolean = false,
    /** Hides the per-row "See All" pills. Default off. */
    val homeHideSeeAll: Boolean = false,
    /** The poster rows' card width scale. Default DEFAULT. */
    val homeCardScale: com.raulshma.jellyplay.core.model.HomeCardScale = com.raulshma.jellyplay.core.model.HomeCardScale.DEFAULT,
    /** The home cards' corner radius in dp (0-28). Default 12. */
    val homeCardCornerRadius: Int = 12,
    /** Whether the Video/Music mode switch renders in the top dock. Default on. */
    val homeShowModeSwitch: Boolean = true,
    /** Renders the date under the home clock. Default off. */
    val homeClockShowDate: Boolean = false,
    /** Always render the user switcher chip (even with a single user). Default off. */
    val homeAlwaysShowUserSwitcher: Boolean = false,
    /** Continue-watching progress display style. Default DEFAULT. */
    val homeCwProgressStyle: com.raulshma.jellyplay.core.model.HomeCwProgressStyle = com.raulshma.jellyplay.core.model.HomeCwProgressStyle.DEFAULT,
    /** The section rows' one-shot entrance fade/translate. Default on. */
    val homeRowsAnimations: Boolean = true,
    /** Renders the dock capsules opaque. Default off. */
    val homeOpaqueDock: Boolean = false,
    val continueWatchingClickBehavior: com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior = com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior.DETAILS,
    val discoverSections: Map<DiscoverSectionType, List<SeerrSearchItem>> = emptyMap(),
    /** True while the search field holds a non-blank query. This is the only
     * search-derived signal read at the [MainHomeContent] orchestrator level:
     * it flips at most twice per search session (blank↔nonblank) instead of
     * once per keystroke, so the ~510-line body recomposes far less. The live
     * query string and the results slice are read at their consumers via the
     * VM's `searchQuery`/`searchState` StateFlows. */
    val isSearchActive: Boolean = false,
    /** Whether to include settings results in the home search bar. Driven by Appearance prefs. */
    val showSettingsInHomeSearch: Boolean = true,
    val seerrRequestState: SeerrRequestState = SeerrRequestState(),
    val newsletterBannerVisible: Boolean = false,
    /** Rendered maintenance message while a window is active; null hides the banner. */
    val maintenanceBannerText: String? = null,
    val experimentalCardClippingEnabled: Boolean = false,
    /** Direct *arr "Recently Grabbed / Coming Soon" calendar row; empty when no *arr is configured. */
    val recentlyGrabbed: List<SeerrSearchItem> = emptyList(),
    val currentUser: UserInfo? = null,
    /**
     * The inline section-config sheet's three pref mirrors — see
     * [SectionConfigState]. Read only by the sheet's capabilities derivation.
     */
    val sectionConfig: SectionConfigState = SectionConfigState(),
    /**
     * Visit memory: the PREVIOUS home visit's stamp (epoch ms; 0 =
     * never stamped), read ONCE per home session — before this session's
     * dwell timer writes its own stamp — so the NEW-badge predicate compares
     * arrivals against the last visit, never against the in-progress one
     * (a live flow would clear every badge ~10s after it appeared). Feeds
     * the content list's arrival rows via [HomeContentState].
     */
    val homeLastVisitEpochMs: Long = 0L,
    /**
     * Personal stats card data — null hides the card. Loaded only while
     * the `home_stats_card` pref is on and a user is signed in; a load
     * failure resolves to null too (the card hides silently — no error
     * surface for an opt-in decoration).
     */
    val statsCard: HomeStatsCardData? = null,
    /** The `home_stats_card` pref mirror — the card's render gate. */
    val statsCardEnabled: Boolean = false,
    /**
     * Genre quick-access rail chips (server-ordered, top ~24). Empty
     * hides the rail: pref off, offline suppression, or a failed/empty
     * fetch.
     */
    val genreChips: List<Genre> = emptyList(),
    /** The `home_genre_rail` pref mirror — the rail's render gate. */
    val genreRailEnabled: Boolean = false,
    /**
     * The `home_focus_backdrop` pref mirror — the TV focus-driven
     * ambient backdrop's render gate. Default off; the backdrop region gates
     * the focus choreography on it (beside the existing backdrop gates).
     */
    val focusBackdropEnabled: Boolean = false,
    /**
     * The `home_trickplay_preview` pref mirror — the TV wide-card peek
     * loader's gate. Default on; TV-only behavior (non-TV never provides the
     * loader with a live gate).
     */
    val trickplayPreviewEnabled: Boolean = true,
    /** The pre-section block's user order (normalized tokens). */
    val homePreSectionOrder: List<String> = com.raulshma.jellyplay.core.model.HomeDiscoveryPreferenceSpecsDefaults.PRE_SECTION_ORDER_CANONICAL,
    /** The sections whose cards render the NEW badge (default the arrival trio). */
    val homeNewBadgeSections: Set<com.raulshma.jellyplay.core.model.HomeSectionType> =
        com.raulshma.jellyplay.core.model.HomeDiscoveryPreferenceSpecsDefaults.NEW_BADGE_SECTIONS_CANONICAL,
    /** The hero carousel's idle auto-rotation dwell in ms (3000-30000). */
    val homeHeroIdleRotationMs: Int = 8000,
    /** Whether hero rotation defers while the home list is scrolling. Default on. */
    val heroScrollDefer: Boolean = true,
    /** The hero starts at a random candidate instead of the first. Default off. */
    val homeHeroRandomStart: Boolean = false,
    /** The discover rows' partition pattern. Default DEFAULT. */
    val homeDiscoverPattern: com.raulshma.jellyplay.core.model.HomeDiscoverPattern =
        com.raulshma.jellyplay.core.model.HomeDiscoverPattern.DEFAULT,
    /** The My Media tiles row's visible-column count (0 = the shipped chassis width). */
    val homeMyMediaColumns: Int = 0,
    /** The stats card's visible metrics (subset of played/unplayed/minutes; default all). */
    val homeStatsMetrics: Set<String> = com.raulshma.jellyplay.core.model.HomeDiscoveryPreferenceSpecsDefaults.STATS_METRICS_CANONICAL,
    /**
     * The NEW-badge arrival cutoff (epoch ms): arrivals older than this stop
     * badgeing. Computed once per prefs emission as
     * `now - home_new_badge_days × day` — [Long.MIN_VALUE] means "no cutoff"
     * (the shipped pure visit-based predicate).
     */
    val homeNewBadgeCutoffEpochMs: Long = Long.MIN_VALUE,
    /** Unwatched counters in the section-row headers. Default off. */
    val homeRowUnwatchedCounters: Boolean = false,
    /** The home search results pane's height cap in dp (280-640). */
    val homeSearchResultsHeightDp: Int = 400,
    /** How long the TV trickplay peek holds before fading (1000-5000 ms). */
    val homeTrickplayPeekMs: Int = 2500,
    /**
     * Watch-party presence chips live outside [HomeUiState] — see the NOTE on
     * [HomeSearchState] for the pattern: the poll loop writes the whole
     * state on the home refresh cadence, so a per-tick field meant copying
     * the ~45-field object (and racing the refresher's emissions on the same
     * StateFlow) for a value one row reads. The source of truth is now the
     * VM's `presenceChips` StateFlow, collected at the chip row
     * ([HomeContentList]).
     *
     * Monotonic counter bumped once per forced refresh — mirrored from
     * [HomeRefreshState.imageReloadEpoch] (the refresher is its sole writer,
     * like [sections]). Provided to the content subtree as
     * [com.raulshma.jellyplay.core.ui.image.LocalImageReloadEpoch] so
     * [com.raulshma.jellyplay.core.ui.image.MediaImage] re-issues the failed
     * loads (cards stuck on their blurHash) on every forced refresh.
     */
    val imageReloadEpoch: Long = 0L,
) {
    /**
     * The full-screen-loader verdict, decided by a compiler-forced `when`
     * over [loadPhase]: the two phases that deliberately park a full-screen
     * spinner over the screen ([HomeLoadPhase.ColdLoading] — cold start,
     * manual refresh, identity reset — and [HomeLoadPhase.Handshaking] — the
     * going-online handshake). The content list renders it as the
     * DelayedLoadingScreen only while `sections` is empty, exactly as the
     * former `isLoading` flag behaved (a spinner phase whose SWR snapshot
     * paint has re-filled sections renders the rows, not the loader).
     */
    val isLoading: Boolean
        get() = when (loadPhase) {
            HomeLoadPhase.ColdLoading, HomeLoadPhase.Handshaking -> true
            HomeLoadPhase.Ready, HomeLoadPhase.InlineRefreshing -> false
            is HomeLoadPhase.Failed -> false
        }

    /**
     * The pull-to-refresh indicator verdict over [loadPhase] — true only for
     * [HomeLoadPhase.InlineRefreshing], the single phase that raises the
     * inline spinner.
     */
    val isRefreshing: Boolean
        get() = when (loadPhase) {
            HomeLoadPhase.InlineRefreshing -> true
            HomeLoadPhase.ColdLoading,
            HomeLoadPhase.Ready,
            HomeLoadPhase.Handshaking,
            -> false
            is HomeLoadPhase.Failed -> false
        }

    /**
     * The refresher's verdict — the ONE meaning of "the fetch failed"
     * (the single-carrier rule), the same derivation as
     * [HomeRefreshState.fetchFailed] carried through the refresher fold.
     * Readers (the header status chip) consume this named verdict instead of
     * restating a flag check from the raw phase.
     */
    val fetchFailed: Boolean
        get() = loadPhase is HomeLoadPhase.Failed

    /**
     * The hard-error surface verdict, computed ONCE here — the fold's output,
     * where [renderSource], [sections] and [loadPhase] are consistent in one
     * snapshot — instead of re-derived at each branch: the failed fetch over a
     * confirmed-empty feed that renders [HomeSurface.HardError]. The
     * offline-render corners stay excluded because [HomeRenderSource] already
     * folded them away (Explicit / FallbackPending / Implicit never equal
     * [HomeRenderSource.Online]); no reader restates the three-term predicate.
     * Lives here and not on [HomeRefreshState] because the render source is
     * the offline gate's fold, not the refresher's.
     */
    val isHardError: Boolean
        get() = fetchFailed && sections.isEmpty() && renderSource == HomeRenderSource.Online
}

/**
 * Data backing the offline home's series delete-episodes sheet (the same
 * `DeleteDownloadedEpisodesSheet` the media-detail screen uses). [episodes]
 * holds only downloaded episodes keyed by season id; [totalSizeBytes] is the
 * aggregate on-disk size used for the freed-space summary when the whole
 * series is selected; [episodeSizeBytes] carries the per-episode sizes read
 * from the offline store so the freed-space figure is exact for partial
 * selections too.
 */
@Immutable
data class HomeSeriesDeleteState(
    val seriesId: String,
    val seasons: List<MediaItem>,
    val episodesBySeason: Map<String, List<MediaItem>>,
    val totalSizeBytes: Long,
    val episodeSizeBytes: Map<String, Long> = emptyMap(),
    val isLoading: Boolean,
)

/**
 * Data backing the home series download sheet (the `SeriesDownloadSheet` the
 * media-detail screen also hosts). [episodesBySeason] is keyed by season id;
 * [loadingSeasons] carries the initial-load sentinel (the series id) plus any
 * lazily expanding season while the snapshot loads.
 */
@Immutable
data class HomeSeriesDownloadState(
    val seriesId: String,
    val seasons: List<MediaItem>,
    val episodesBySeason: Map<String, List<MediaItem>>,
    val loadingSeasons: Set<String>,
    val downloadedEpisodeIds: Set<String>,
    /** The series' stored policy override (null = Default), pre-loaded so the sheet's chips open on it. */
    val storedPolicy: AutoDownloadMode? = null,
)

@Immutable
data class HomeSearchState(
    val jellyfinResults: List<MediaItem> = emptyList(),
    val seerrResults: List<SeerrSearchItem> = emptyList(),
    val isSearching: Boolean = false,
) {
    // NOTE: the live query string does not live here. It is the per-keystroke
    // value of the search field, and holding it inside this @Immutable state
    // object meant _uiState changed equality on every keystroke, recomposing
    // the ~510-line MainHomeContent body. The source of truth is the VM's
    // `searchQuery` StateFlow (read in a leaf), with `isSearchActive` carrying
    // only the rarely-changing blank/nonblank signal to the orchestrator.
    //
    // NOTE: settings results also do not live here — the local
    // settings-search pipeline is computed in the UI layer
    // (HomeTopDockScrim via `settingsSearchResults`), which resolves the
    // registry's Compose-Resources strings through the suspend resolver.
}

/**
 * The request-sheet slice: the locally-chosen item plus the shared holder's
 * [SeerrRequestSnapshot] (request result, services, seasons, anime flag).
 * The snapshot is embedded rather than field-mirrored so the
 * SeerrRequestStateHolder fold stays a one-line copy — no per-field hand-sync.
 */
@Immutable
data class SeerrRequestState(
    val requestItem: SeerrSearchItem? = null,
    val snapshot: SeerrRequestSnapshot = SeerrRequestSnapshot(),
)

@Immutable
data class HomeScrollPosition(
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
)

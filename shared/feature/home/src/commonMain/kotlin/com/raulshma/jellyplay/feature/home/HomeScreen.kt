@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlinx.coroutines.FlowPreview::class)
package com.raulshma.jellyplay.feature.home

import androidx.compose.material3.MaterialTheme

import com.raulshma.jellyplay.core.ui.components.JellyPlayBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import com.raulshma.jellyplay.core.ui.components.clearFloatingNav
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.ui.components.LocalCardProgressStyle
import com.raulshma.jellyplay.core.ui.components.LocalCardShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.EnterExitState
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Download
import com.raulshma.jellyplay.feature.home.generated.resources.home_error_load_content
import com.raulshma.jellyplay.feature.home.generated.resources.home_go_online_action
import com.raulshma.jellyplay.feature.home.generated.resources.home_implicit_offline_banner
import com.raulshma.jellyplay.feature.home.generated.resources.home_new_sections_announcement
import com.raulshma.jellyplay.feature.home.generated.resources.home_new_sections_customize
import com.raulshma.jellyplay.feature.home.generated.resources.home_no_downloads_description
import com.raulshma.jellyplay.feature.home.generated.resources.home_no_downloads_yet
import com.raulshma.jellyplay.feature.home.generated.resources.Res
import com.raulshma.jellyplay.core.designsystem.theme.ArtworkThemeWrapper
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.DiscoverRowSource
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.MediaQuickActionScope
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.model.descriptor
import com.raulshma.jellyplay.core.model.hasPlaybackPosition
import com.raulshma.jellyplay.core.model.quickActions
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.model.seerr.DiscoverSectionType
import com.raulshma.jellyplay.core.ui.components.UndoableAction
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.downloads.DeleteDownloadedEpisodesSheet
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrCardLoadingState
import com.raulshma.jellyplay.core.ui.components.ScrollDirectionVisibility
import com.raulshma.jellyplay.core.ui.components.LocalMediaQuickActionController
import com.raulshma.jellyplay.core.ui.components.LocalNavigationBarColor
import com.raulshma.jellyplay.core.ui.components.LocalNetworkStatus
import com.raulshma.jellyplay.core.ui.components.LocalServerHealth
import com.raulshma.jellyplay.core.ui.components.MediaQuickActionHost
import com.raulshma.jellyplay.core.ui.components.QuickAction
import com.raulshma.jellyplay.core.ui.components.downloads.RemoveDownloadConfirmHost
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrRequestDialog
import com.raulshma.jellyplay.core.ui.components.downloads.SeriesDownloadSheet
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.UndoSnackbarOverlay
import com.raulshma.jellyplay.core.ui.components.rememberMediaQuickActionController
import com.raulshma.jellyplay.core.ui.components.downloads.rememberRemoveDownloadState
import com.raulshma.jellyplay.core.ui.components.seerr.rememberSeerrCardLoadingState
import com.raulshma.jellyplay.core.ui.components.resolveHeaderStatus
import com.raulshma.jellyplay.core.ui.components.HeaderStatus
import com.raulshma.jellyplay.core.ui.image.LocalImageReloadEpoch
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.navigation.withHighlightSettingId
import com.raulshma.jellyplay.core.ui.settingssearch.ResolvedSettingsItem
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus

/**
 * Aggregates every navigation callback the Home screen needs so that
 * (a) the public [HomeScreen] signature stays readable,
 * (b) [MainHomeContent] receives a single stable parameter (treated as skip-worthy
 * by the Compose compiler thanks to `@Immutable`) instead of ~20 individual
 * unstable lambda parameters, and
 * (c) the navigation call site can `remember` one instance, eliminating
 * cascading recompositions of children on every parent state change.
 *
 * Callers should construct via `remember(navigator) { HomeCallbacks(...) }` so
 * the same instance is reused across recompositions.
 */
@androidx.compose.runtime.Immutable
data class HomeCallbacks(
    val onItemClick: (itemId: String, mediaType: com.raulshma.jellyplay.core.model.MediaType, parentId: String?, itemName: String) -> Unit,
    val onPlayClick: (itemId: String, mediaSourceId: String?, startPosition: Long, mediaType: com.raulshma.jellyplay.core.model.MediaType, parentId: String?, itemName: String) -> Unit = { _, _, _, _, _, _ -> },
    val onOfflineLibraryClick: () -> Unit = {},
    /** Open an item's detail screen from the inline card long-press Download;
     * [openDownloadSheet] pre-presents the series download sheet there. */
    val onDownloadDetailClick: (itemId: String, openDownloadSheet: Boolean) -> Unit = { _, _ -> },
    val onSeerrItemClick: (tmdbId: Int, mediaType: String) -> Unit = { _, _ -> },
    val onModeChange: (HomeMode) -> Unit = {},
    val onSearchSeerrClick: (Int, String) -> Unit = { _, _ -> },
    /** Open a settings destination surfaced by the home search bar. The passed
     * [com.raulshma.jellyplay.core.ui.navigation.Route] already has its
     * `highlightSettingId` populated (via [withHighlightSettingId]) so the
     * destination screen scrolls to / focuses the matched setting row. */
    val onSettingsSearchItemClick: (com.raulshma.jellyplay.core.ui.navigation.Route) -> Unit = {},
    val onNewsletterClick: () -> Unit = {},
    /** Deep-link into Settings → Home Screen Layout. Reached from the inline
     * section-config sheet's "Configure Home Layout" action. */
    val onConfigureHomeLayout: () -> Unit = {},
    /** Deep-link into Settings → Configure Libraries (per-library section
     * overrides). Reached from the inline section-config sheet when a
     * per-library (LATEST_MEDIA) row is being configured. */
    val onConfigureLibraries: () -> Unit = {},
    /** Open Home Settings from the new-section announcement snackbar's
     * Customize action (the config hub where the just-enabled sections are
     * reordered/toggled). */
    val onCustomizeHome: () -> Unit = {},
    /** Open the full library screen for a home-section "See All" action.
     * Carries the section [HomeSectionType], the optional per-library id (non-null
     * only for LATEST_MEDIA), the optional per-library [collectionType] (used to
     * reproduce the home row's leaf item type + sort), and the resolved title. */
    val onSeeAllClick: (sectionType: HomeSectionType, libraryId: String?, collectionType: String?, title: String) -> Unit = { _, _, _, _ -> },
    /**
     * Navigate to a caller-constructed route — the in-feature routing:
     * the stats card's admin user-statistics detail and the genre rail's
     * filtered library section. Same Route-carrying shape as
     * [onSettingsSearchItemClick]; default no-op keeps every existing
     * constructor call site compiling.
     */
    val onOpenRoute: (com.raulshma.jellyplay.core.ui.navigation.Route) -> Unit = {},
    /**
     * Execute a header shortcut's shell action ([com.raulshma.jellyplay.core.ui.navigation.ShortcutAction])
     * — Surprise Me / Play On / offline toggle. Screen targets never reach
     * this (they navigate through [onOpenRoute]); actions dispatch to the
     * shell-owned handlers (MainViewModel / Play On controller) via the
     * section builder's shell hook. Default no-op keeps existing constructor
     * call sites compiling.
     */
    val onShortcutAction: (com.raulshma.jellyplay.core.ui.navigation.ShortcutAction) -> Unit = {},
    /** Open the Library-Wide Random Picker sheet from the Home header. */
    val onOpenRandomPicker: () -> Unit = {},
)

/**
 * The wiring-shaped values every rendered surface shares, bundled. The
 * former flat parameter list's adjacent string-returning lambdas
 * (`mediaImageUrlBuilder`/`mediaBackdropUrlBuilder` and friends) made
 * transposition a compile-passing bug, so the item-backed artwork slots are
 * now ONE typed resolver ([artwork]) — its slots are named methods
 * (`poster`/`backdrop`/`seriesPoster`), a call site can no longer transpose
 * them past the compiler — and only the genuinely screen-resolved lambdas
 * stay lambdas: the hero's online-vs-offline fold
 * ([heroBackdropUrlBuilder]), the raw id-level backdrop read
 * ([onlineBackdropResolver], the series-backdrop leg no [ArtworkUrls] slot
 * can carry), and the fallback chain ([fallbackImageUrlBuilder]). Built ONCE
 * in [MainHomeContent] (every member is already a remembered stable), passed
 * as one parameter beside the per-surface values (surface, state,
 * contentPad); `@Immutable` + value equality keep every consumer skippable —
 * the [HomeDockState]/[HomeDockCallbacks] bundling precedent.
 */
@Immutable
internal data class HomeRenderInputs(
    /** Media-card click funnel (details routing for every row/hero surface). */
    val mediaOnItemClick: (MediaItem) -> Unit,
    /** Media-card play funnel (overlay button, quick-action menu, ASK dialog). */
    val mediaOnPlayClick: (MediaItem) -> Unit,
    /**
     * The item/tag-aware artwork resolver behind every server-backed image
     * slot (the VM's [HomeViewModel.artwork] read). Rows derive their
     * remembered `(MediaItem) -> String` lambdas from it — remembered ONCE
     * per arm, never per item, so the rows' lambda params keep stable
     * identities and the rows stay skippable.
     */
    val artwork: ArtworkUrls,
    /** Backdrop URL for an item ID (online; the series-backdrop resolver's source). */
    val onlineBackdropResolver: (String) -> String,
    /**
     * The single hero backdrop builder — the parent resolves online-vs-offline
     * once, so children never re-branch. Item-based (the featured item is the
     * resolver's input), so the online URL carries the item's image tag.
     */
    val heroBackdropUrlBuilder: (MediaItem) -> String,
    /** Ordered fallback poster URLs for a [MediaItem] (see [fallbackImageUrls]). */
    val fallbackImageUrlBuilder: (MediaItem) -> List<String>,
    /** Seerr details prefetch (id + media type + completion callback). */
    val seerrPrefetch: (Int, String, () -> Unit) -> Unit,
    /** Shared Seerr-card loading mirror (row-Local shimmer state). */
    val seerrCardLoadingState: SeerrCardLoadingState,
    /** Focus requester attached to the hero row (D-pad enter routing). */
    val heroFocusRequester: FocusRequester,
    /**
     * The refresher's per-row spinner mirrors (edge-pull + dice-roll
     * in-flight sets — see [HomeRefreshSpinnerState]). The content rows
     * leaf-collect this at ROW scope (the `pendingSyncEntries` pattern), so
     * a single-row refresh's spin-up/data/spin-down emissions recompose only
     * the matching row — never the MainHomeContent orchestrator.
     */
    val refreshSpinners: StateFlow<HomeRefreshSpinnerState>,
)

@Composable
internal fun HomeScreen(
    callbacks: HomeCallbacks,
    homeMode: HomeMode = HomeMode.VIDEO,
    musicContent: @Composable () -> Unit = {},
    surpriseRequests: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // *arr download rings: ONE hoisted store read at the host;
    // cards consume the map synchronously (zero per-card effects).
    val arrProgressStore: com.raulshma.jellyplay.core.data.repository.ArrProgressStore = org.koin.compose.koinInject()
    val arrProgress by arrProgressStore.progress.collectAsStateWithLifecycle()
    // Existing badges are already visible. Refresh after navigation settles
    // without observing transition progress in the Home composition.
    val transition = LocalAnimatedVisibilityScope.current?.transition
    suspend fun awaitHomeVisible() {
        if (transition != null && transition.currentState != EnterExitState.Visible) {
            snapshotFlow { transition.currentState }.first { it == EnterExitState.Visible }
        }
    }
    LaunchedEffect(state.sections, transition) {
        awaitHomeVisible()
        val keys = state.sections.asSequence().flatMap { it.items }.mapNotNull { item ->
            com.raulshma.jellyplay.core.model.arrProgressKey(
                item.providerIds?.get("tmdb"),
                item.providerIds?.get("tvdb"),
            )
        }.take(48).toList()
        arrProgressStore.refresh(keys)
    }

    // Extended media tags: one hoisted store read at the host;
    // cards resolve entries synchronously (zero per-card effects).
    val mediaTagStore: com.raulshma.jellyplay.core.data.repository.MediaTagStore = org.koin.compose.koinInject()
    val mediaTagEntries by mediaTagStore.entries.collectAsStateWithLifecycle()
    val mediaTagEntriesByProvider by mediaTagStore.entriesByProvider.collectAsStateWithLifecycle()
    val mediaTagConfig by mediaTagStore.config.collectAsStateWithLifecycle()
    val mediaTagVerdicts by mediaTagStore.transcodeVerdicts.collectAsStateWithLifecycle()
    LaunchedEffect(state.sections, transition) {
        awaitHomeVisible()
        mediaTagStore.refresh()
    }
    val mediaTagHostState = androidx.compose.runtime.remember(
        mediaTagEntries, mediaTagEntriesByProvider, mediaTagConfig, mediaTagVerdicts,
    ) {
        com.raulshma.jellyplay.core.ui.components.MediaTagHostState(
            entriesById = mediaTagEntries,
            entriesByProvider = mediaTagEntriesByProvider,
            config = mediaTagConfig,
            transcodeVerdicts = mediaTagVerdicts,
        )
    }

    androidx.compose.runtime.CompositionLocalProvider(
        com.raulshma.jellyplay.core.ui.components.LocalArrProgress provides arrProgress,
        com.raulshma.jellyplay.core.ui.components.LocalMediaTags provides mediaTagHostState,
    ) {
        MainHomeContent(
            state = state,
            viewModel = viewModel,
            callbacks = callbacks,
            musicContent = musicContent,
            surpriseRequests = surpriseRequests,
        )
    }
}

@Composable
private fun MainHomeContent(
    state: HomeUiState,
    viewModel: HomeViewModel,
    callbacks: HomeCallbacks,
    musicContent: @Composable () -> Unit,
    surpriseRequests: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
) {
    val density = LocalDensity.current
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val focusManager = LocalFocusManager.current

    val networkStatus by LocalNetworkStatus.current.collectAsStateWithLifecycle()
    val serverHealth by LocalServerHealth.current.collectAsStateWithLifecycle()
    // The header chip reads the refresher's folded verdict
    // ([HomeUiState.fetchFailed]) — not the raw `error` field: the two stay
    // separate by design.
    val headerStatus = remember(state.isLoading, state.fetchFailed, networkStatus, serverHealth) {
        resolveHeaderStatus(
            isLoading = state.isLoading,
            hasError = state.fetchFailed,
            networkStatus = networkStatus,
            serverHealth = serverHealth,
        )
    }

    val reportFullyDrawn = rememberReportHomeFullyDrawn()
    var homeFullyDrawn by remember { mutableStateOf(false) }
    LaunchedEffect(state.currentUser != null, !state.isLoading) {
        if (!homeFullyDrawn && state.currentUser != null && !state.isLoading) {
            // Effect bodies run post-composition but before the frame is on
            // screen — wait for the first drawn frame so TTFD measures
            // content the user actually sees.
            withFrameNanos { }
            homeFullyDrawn = true
            reportFullyDrawn()
        }
    }

    var showSyncDetails by remember { mutableStateOf(false) }
    // Stabilize the user-switch lambda so HomeTopDock stays skippable on
    // recompositions that reach it (scroll, search focus). Mirrors the
    // dock lambda memoization above.
    val onUserSwitch = remember(viewModel) { { id: String -> viewModel.onEvent(HomeUiEvent.SwitchUser(id)) } }

    val seerrCardLoadingState = rememberSeerrCardLoadingState()
    val seerrPrefetch: (Int, String, () -> Unit) -> Unit = remember(viewModel) {
        { tmdbId, mediaType, onDone ->
            viewModel.onEvent(HomeUiEvent.PrefetchSeerrDetails(tmdbId, mediaType, onDone))
        }
    }

    // Offline home = the normal home content list fed with sections derived
    // from the offline library — no dedicated offline screen. The whole
    // render model (filtered lists, derived sections, id→item lookup) is
    // derived in ONE place (buildOfflineHomeContent) and passed down as a
    // single value; derived here (above the hero setup, not inside the content
    // lambda) so the hero rotates the same offline titles while offline.
    val offlineTitles = rememberOfflineHomeSectionTitles()
    // Render-relevant fingerprints over the two big offline lists —
    // remembered off each coarse list so the hashing runs only when a new
    // list arrives, while the key compare below is one Int per body
    // recomposition instead of deep-equals over every item. A
    // download-progress emission rebuilds these lists with unchanged
    // rendered fields (see [offlineHomeRenderFingerprint] for the field
    // set), and those re-instances are exactly what this key skips. The
    // remember sites downstream of [offlineContent] keep keying on the
    // aggregate itself: it now re-derives only on a real input change, so
    // their equals are same-instance O(1) in the steady state.
    val offlineLibraryFingerprint =
        remember(state.offlineLibrary) { offlineHomeRenderFingerprint(state.offlineLibrary) }
    val offlineEpisodesFingerprint =
        remember(state.offlineEpisodes) { offlineHomeRenderFingerprint(state.offlineEpisodes) }
    val offlineContent = remember(
        offlineLibraryFingerprint, offlineEpisodesFingerprint, state.homeMode, offlineTitles,
        state.offlineSectionPrefs, state.offlineLayoutSections,
    ) {
        buildOfflineHomeContent(
            library = state.offlineLibrary,
            episodes = state.offlineEpisodes,
            homeMode = state.homeMode,
            titles = offlineTitles,
            prefs = state.offlineSectionPrefs,
            cachedLayout = state.offlineLayoutSections,
        )
    }
    val offlineSections = offlineContent.sections
    // The screen's entire render-branch policy folded ONCE into a typed
    // surface (see [homeSurface]): which of the four surfaces renders, the
    // content feed, and the hero/banner/quick-action facts derived from the
    // render source — no site below re-derives the predicate from the
    // offlineMode mirror or a private mix of error/sections/mode inputs.
    val surface = remember(state, offlineContent) { homeSurface(state, offlineContent) }
    val contentSurface = surface as? HomeSurface.Content
    // The three render facts as reads of the ONE carried source — a new
    // offline flavour changes no shape here.
    val contentRenderSource = contentSurface?.renderSource
    val renderingOffline = contentRenderSource is HomeRenderSource.Offline
    val explicitOffline = contentRenderSource == HomeRenderSource.Offline.Explicit
    // Server fetch failed but downloads exist -> implicit offline: the same
    // integrated home plus a status banner so the fallback isn't silent.
    val implicitOfflineBanner = if (contentRenderSource == HomeRenderSource.Offline.Implicit) {
        stringResource(Res.string.home_implicit_offline_banner)
    } else null

    // Hero featured-candidate selection — single-pass (was up to 3x flatMap/filter).
    // The plugin-curated billboards merge ahead of the local pool (server
    // order, dedupe by item id, curated wins); offline rendering ignores them.
    val featuredCandidates = remember(renderingOffline, state.homeMode, state.sections, offlineSections, state.curatedHero) {
        selectHomeHeroCandidates(renderingOffline, state.homeMode, state.sections, offlineSections, state.curatedHero)
    }
    // The hero presentation fold — the ONE place the style pref meets the
    // form factor and the candidate pool ([homeHeroStyleDecision]). The
    // controller consumes the SLIDESHOW advance interval; the hero slot in
    // the content list consumes the render flags.
    val heroStyleDecision = remember(
        state.homeHeroStyle,
        state.homeHeroSlideshowIntervalSec,
        isTv,
        featuredCandidates.size,
    ) {
        homeHeroStyleDecision(state.homeHeroStyle, isTv, state.homeHeroSlideshowIntervalSec, featuredCandidates.size)
    }
    // The featured item's curated billboard copy, keyed by item id — the hero
    // reads the headline/subhead overrides for whichever candidate is
    // featured (curated or local; a miss renders the item's own metadata).
    val curatedHeroOverlay = remember(state.curatedHero) { state.curatedHero.associateBy { it.item.id } }
    val heroFocusRequester = remember { FocusRequester() }
    // The item/tag-aware artwork resolver behind every server-backed image
    // slot — remembered once off the VM (the detail screen's ArtworkCallbacks
    // wiring: `urls = viewModel.artwork`). The row arms derive their
    // remembered poster/backdrop lambdas from the bundle's
    // [HomeRenderInputs.artwork]; per-slot VM pass-throughs are gone.
    val artwork = remember(viewModel) { viewModel.artwork }
    // Hero artwork while offline resolves to the downloaded item's local
    // backdrop (falling back to its poster) instead of a server URL, which is
    // unreachable offline. Episodes are included so an all-episodes offline
    // library still features artwork. The lookup itself is built once per
    // emission inside [OfflineHomeContent]; the resolver keys on the id+path
    // triples (structurally equal across download-progress emissions) so its
    // identity is stable across ticks and the hero controller below is not
    // rebuilt — resetting its rotation state — while the CONTENT it reads
    // (via currentOfflineContent) is always fresh.
    val currentOfflineContent by rememberUpdatedState(offlineContent)
    val offlineResolverKey = remember(offlineContent) {
        offlineContent.library.map { Triple(it.id, it.backdropPath, it.posterPath) } +
            offlineContent.episodes.map { Triple(it.id, it.backdropPath, it.posterPath) }
    }
    val offlineBackdropResolver = remember(offlineResolverKey) {
        return@remember { item: com.raulshma.jellyplay.core.model.MediaItem ->
            currentOfflineContent.itemsById[item.id]?.let { it.backdropPath ?: it.posterPath } ?: ""
        }
    }
    // The raw id-level backdrop read — the series-backdrop leg of the
    // episode/season cards (a bare series id; the model carries no series
    // backdrop tag, so [ArtworkUrls] cannot resolve it). The ONE retained
    // raw getter's screen-side stabilization.
    val onlineBackdropResolver = remember(viewModel) { { id: String -> viewModel.getBackdropUrl(id) } }
    // The single hero backdrop builder the content list consumes — the parent
    // resolves online-vs-offline once, so the child never re-branches. Online
    // it is the item-level resolver (the URL carries the item's image tag);
    // offline it reads the local file paths.
    val onlineHeroBackdropBuilder = remember(artwork) { { item: MediaItem -> artwork.backdrop(item) } }
    val heroBackdropUrlBuilder: (MediaItem) -> String =
        if (renderingOffline) offlineBackdropResolver else onlineHeroBackdropBuilder

    // Scroll state must exist before the hero controller (auto-rotate reads
    // listState.isScrollInProgress). Both own Compose side-effects, so order
    // only matters for the data dependency, not for effect registration.
    val homeScrollState = rememberHomeScrollState(
        savePosition = remember(viewModel) { { index, offset -> viewModel.saveHomeScrollPosition(index, offset) } },
        initialPosition = viewModel.getHomeScrollPosition(),
    )
    val listState = homeScrollState.listState

    val heroController = rememberHeroController(
        featuredCandidates = featuredCandidates,
        listState = listState,
        getBackdropUrl = heroBackdropUrlBuilder,
        timedAdvanceMs = heroStyleDecision.autoAdvanceMs,
        idleRotationMs = state.homeHeroIdleRotationMs.toLong(),
        scrollDeferEnabled = state.heroScrollDefer,
        randomStart = state.homeHeroRandomStart,
    )

    // Global nav overflow "Surprise Me": the hero controller lives here
    // (it owns the hero LazyListState + featured candidates), so the app shell
    // emits a one-shot signal that Home forwards to it.
    androidx.compose.runtime.LaunchedEffect(heroController, surpriseRequests) {
        surpriseRequests.collect { heroController.toggleSurprise() }
    }

    val headerHeight = rememberHeroHeight(state.homeHeroHeight)

    val bgState = rememberHomeBackgroundState(
        dynamicTheming = state.appearance.dynamicTheming,
        backdropUrl = heroController.backdropUrl,
    )
    // Kept as State<Color> (never read in composition here) so dynamic-theme
    // color transitions animate purely in drawBehind / drawWithCache with zero
    // full-screen recompositions.
    val backgroundColorState = bgState.backgroundColorState
    val isLightTheme = bgState.isLightTheme

    // NOTE: scrollFraction / appBarIconColor / appBarIconColorFaded are no
    // longer read in this scope. Reading scrollFraction here (changes every
    // pixel over the first 140 dp of hero scroll) invalidated the entire
    // 450-line MainHomeContent body on every scroll frame. The color
    // computation now lives in HomeTopDockScrim, a leaf that reads
    // scrollFraction internally so only it (and HomeTopDock) recompose.

    val contentPad = remember(adaptiveInfo, isTv) { adaptiveInfo.contentPadding(isTv) }

    val currentOnItemClick by rememberUpdatedState(callbacks.onItemClick)
    val mediaOnItemClick = remember { { item: com.raulshma.jellyplay.core.model.MediaItem -> currentOnItemClick(item.id, item.mediaType, item.parentId, item.name) } }
    val currentOnPlayClick by rememberUpdatedState(callbacks.onPlayClick)
    // Single funnel for every play affordance on a media card (overlay button,
    // quick-action menu, continue-watching ASK dialog). A SERIES card must
    // never route its own folder id to the player — the VM resolves which
    // episode to start first (resume → next unplayed → replay, the detail
    // screen's smart-play rule), through the onEvent funnel like every other
    // intent; this lambda only maps the outcome onto the navigation callbacks.
    val mediaOnPlayClick = remember { { item: com.raulshma.jellyplay.core.model.MediaItem ->
        if (item.mediaType == MediaType.SERIES) {
            viewModel.onEvent(HomeUiEvent.PlaySeries(item) { resolution ->
                when (resolution) {
                    is SeriesPlayResolution.Episode -> currentOnPlayClick(
                        resolution.item.id,
                        null,
                        resolution.startPositionTicks,
                        resolution.item.mediaType,
                        resolution.item.parentId,
                        resolution.item.name,
                    )
                    is SeriesPlayResolution.Details -> currentOnItemClick(
                        resolution.series.id,
                        resolution.series.mediaType,
                        resolution.series.parentId,
                        resolution.series.name,
                    )
                }
            })
        } else {
            currentOnPlayClick(item.id, null, item.playbackPositionTicks ?: 0L, item.mediaType, item.parentId, item.name)
        }
    } }

    // Item awaiting a delete-confirm from the offline home's quick-action menu.
    // The shared holder (core/ui — see RemoveDownloadState) hoists the pending
    // item so the dialog survives the card leaving composition while it's open.
    val removeDownloadState = rememberRemoveDownloadState()

    // Held as State (not delegated with `by`) so MainHomeContent does not
    // recompose when downloadedIds flips; resolveActions reads `.value`
    // lazily inside MediaQuickActionHost when the quick-action sheet is open,
    // keeping download-completion updates reactive without widening root scope.
    val downloadedIdsState = viewModel.downloadedIds.collectAsStateWithLifecycle()

    // Quick actions on card long-press and the TV Menu key on the focused
    // card. Provided to every PosterCard in scope via
    // CompositionLocal — the cards wire their own long-press.
    val quickActionController = rememberMediaQuickActionController(
        resolveActions = remember(viewModel, downloadedIdsState, explicitOffline, state.hiddenCwItemIds) {
            { item: com.raulshma.jellyplay.core.model.MediaItem ->
                // Download/Remove-download are gated by real download state
                // (works online and off); the offline home additionally offers
                // remove-download for series/seasons via includeRemoveDownload
                // — Explicit offline only (pinned behaviour; see HomeSurface).
                // The resume-row toggle (Remove/Show in Continue Watching)
                // offers on in-progress video cards — the CW/Next Up rows'
                // content — and resolves its side off the hidden overlay set
                // (the same snapshot the section query rides).
                item.quickActions(
                    MediaQuickActionScope.HOME,
                    includeDownload = true,
                    includeRemoveDownload = explicitOffline,
                    isDownloaded = item.id in downloadedIdsState.value,
                    includeCwToggle = item.hasPlaybackPosition,
                    isHiddenFromContinueWatching = item.id in state.hiddenCwItemIds,
                )
            }
        },
        executeAction = remember(viewModel, mediaOnItemClick, mediaOnPlayClick, callbacks, removeDownloadState) {
            { item: com.raulshma.jellyplay.core.model.MediaItem, action: QuickAction ->
                // The routing table lives in homeQuickActionEffect (pure,
                // pinned by HomeQuickActionsTest); this dispatch is mechanical.
                when (
                    val effect = homeQuickActionEffect(
                        item,
                        action,
                        onOpenDetail = { itemId, openDownloadSheet ->
                            callbacks.onDownloadDetailClick(itemId, openDownloadSheet)
                        },
                    )
                ) {
                    is HomeQuickActionEffect.Play -> mediaOnPlayClick(effect.item)
                    is HomeQuickActionEffect.MarkPlayed ->
                        viewModel.onEvent(
                            if (effect.played) HomeUiEvent.MarkItemPlayed(effect.item)
                            else HomeUiEvent.MarkItemUnplayed(effect.item),
                        )
                    is HomeQuickActionEffect.ShowDetails -> mediaOnItemClick(effect.item)
                    is HomeQuickActionEffect.OpenSeriesDownloadSheet ->
                        viewModel.onEvent(HomeUiEvent.RequestSeriesDownload(effect.series))
                    is HomeQuickActionEffect.StartDownload ->
                        viewModel.onEvent(HomeUiEvent.DownloadItem(effect.item, effect.onOpenDetail))
                    is HomeQuickActionEffect.OpenSeriesDeleteSheet ->
                        viewModel.onEvent(HomeUiEvent.RequestSeriesDelete(effect.series))
                    is HomeQuickActionEffect.ConfirmDeleteDownload -> removeDownloadState.request(effect.item)
                    is HomeQuickActionEffect.HideFromContinueWatching ->
                        viewModel.onEvent(HomeUiEvent.HideFromContinueWatching(effect.item.id))
                    is HomeQuickActionEffect.ShowFromContinueWatching ->
                        viewModel.onEvent(HomeUiEvent.ShowFromContinueWatching(effect.item.id))
                    HomeQuickActionEffect.None -> Unit
                }
            }
        },
    )
    // TV-only: the card currently holding D-pad focus, so the Menu key can open
    // its quick actions. Rows report via HomeContentCallbacks.
    var tvFocusedItem by remember { mutableStateOf<com.raulshma.jellyplay.core.model.MediaItem?>(null) }
    val onFocusedMediaItem = remember { { item: MediaItem -> tvFocusedItem = item } }

    // Only photo-folder items are relevant to the prefetcher (it filters to
    // PHOTO_FOLDER internally), so narrow the list to those items. This keeps
    // both the per-emission allocation and the effect-key proportional to the
    // number of photo folders rather than every item across all sections.
    val photoFolderItems = remember(state.sections) { photoFolderPrefetchTargets(state.sections) }
    // Structural fingerprint so the effect only re-runs when the photo-folder
    // set actually changes, not on every partial-load emission that produces a
    // new list instance with the same ids. Computed once per sections change
    // (not per recomposition) so scrolling never allocates here.
    val photoFolderKey = remember(photoFolderItems) { photoFolderItems.map { it.id } }
    androidx.compose.runtime.LaunchedEffect(photoFolderKey) {
        viewModel.onEvent(HomeUiEvent.PrefetchPhotoFolderChildUrls(photoFolderItems))
    }

    val fallbackImageUrlBuilder = rememberFallbackUrls(artwork)

    // The shared render wiring, bundled once (see [HomeRenderInputs]) — every
    // member above is already a remembered stable, so the bundle's identity is
    // stable too and the surfaces below stay skippable.
    val renderInputs = remember(
        mediaOnItemClick,
        mediaOnPlayClick,
        artwork,
        onlineBackdropResolver,
        heroBackdropUrlBuilder,
        fallbackImageUrlBuilder,
        seerrPrefetch,
        seerrCardLoadingState,
        heroFocusRequester,
        viewModel.refreshSpinners,
    ) {
        HomeRenderInputs(
            mediaOnItemClick = mediaOnItemClick,
            mediaOnPlayClick = mediaOnPlayClick,
            artwork = artwork,
            onlineBackdropResolver = onlineBackdropResolver,
            heroBackdropUrlBuilder = heroBackdropUrlBuilder,
            fallbackImageUrlBuilder = fallbackImageUrlBuilder,
            seerrPrefetch = seerrPrefetch,
            seerrCardLoadingState = seerrCardLoadingState,
            heroFocusRequester = heroFocusRequester,
            refreshSpinners = viewModel.refreshSpinners,
        )
    }

    val discoverSectionOrder = remember {
        listOf(DiscoverSectionType.TRENDING, DiscoverSectionType.POPULAR_MOVIES, DiscoverSectionType.POPULAR_TV, DiscoverSectionType.UPCOMING_MOVIES, DiscoverSectionType.UPCOMING_TV)
    }
    val allDiscoverItems = remember(state.discoverSections) {
        discoverSectionOrder.flatMap { state.discoverSections[it] ?: emptyList() }.distinctBy { it.id }
    }
    val discoverRows = rememberDiscoverRows(allDiscoverItems, state.homeDiscoverPattern)

    // The search SESSION (expanded flag + close ordering) lives in one holder
    // — see HomeSearchSession. The data half stays in the VM's search holder;
    // `isSearchFocused` folds both: VM-active (a live query) OR locally
    // expanded (the field is open even before/after typing).
    val searchSession = remember(viewModel) { HomeSearchSession(viewModel::onEvent) }
    val closeSearch = remember(searchSession) { { searchSession.close { focusManager.clearFocus() } } }
    val currentState by rememberUpdatedState(state)
    val isSearchFocused by remember { derivedStateOf { currentState.isSearchActive || searchSession.isExpanded } }

    // The dialog SESSION (Seerr request dialog open/dismiss cascades, the sync
    // sheet's while-open details loading) — see HomeDialogSession. The dialog
    // state itself stays in the VM (it must survive config change); the session
    // owns only the event sequences around it.
    val dialogSession = remember(viewModel) { HomeDialogSession(viewModel::onEvent) }

    // Inline section-config sheet target — set by long-pressing a configurable
    // section title. Hoisted here (not in the LazyColumn item) so opening the
    // sheet doesn't recompose the content list, and so it survives the row
    // leaving composition while the sheet is open. Carries the optional
    // libraryId for per-library (LATEST_MEDIA) rows so the sheet can apply a
    // per-library override instead of a global toggle.
    var sectionConfigTarget by remember { mutableStateOf<SectionConfigTarget?>(null) }
    val onConfigureSection = remember { { type: HomeSectionType, libraryId: String? ->
        sectionConfigTarget = SectionConfigTarget(type, libraryId)
    } }
    val onConfigureHomeLayout = remember(callbacks) { { callbacks.onConfigureHomeLayout() } }
    val onConfigureLibraries = remember(callbacks) { { callbacks.onConfigureLibraries() } }
    val dismissSectionConfig = remember { { sectionConfigTarget = null } }

    JellyPlayBackHandler(enabled = isSearchFocused) {
        closeSearch()
    }

    // The image-reload epoch scopes MediaImage's retry contract to the home
    // content subtree: every forced refresh bumps the counter (HomeRefresher),
    // resetting image chains that failed on a transient error so the next
    // pull-to-refresh actually recovers cards stuck on their blurHash.
    // The row-chrome locals carry the display-QoL prefs (card scale/radius,
    // See-All visibility, CW progress style) to every row arm; the shape and
    // progress locals are the core-ui read sites of the same prefs.
    val rowChrome = remember(state.homeHideSeeAll, state.homeCardScale, state.homeCardCornerRadius, state.homeCwProgressStyle, state.homeRowsAnimations) {
        HomeRowChrome(
            hideSeeAll = state.homeHideSeeAll,
            cardScale = state.homeCardScale.toScaleFactor(),
            cornerRadius = state.homeCardCornerRadius.dp,
            cwProgressStyle = state.homeCwProgressStyle,
            rowsAnimations = state.homeRowsAnimations,
        )
    }
    // The home card-radius pref's override yields to an explicit Appearance
    // corner customization (the scaffold also guards this; providing null
    // here keeps the stale-remember case impossible). The appearance keys
    // are remember inputs because ShapeCache shapes resolve against the
    // active corner style at read time — a bundle flip must re-resolve.
    val appearanceCorners = LocalThemeAppearance.current.corners
    val cardShapeOverride = remember(
        state.homeCardCornerRadius,
        appearanceCorners.customized,
        appearanceCorners.style,
    ) {
        if (appearanceCorners.customized) null else homeCardShapeFor(state.homeCardCornerRadius)
    }
    CompositionLocalProvider(
        LocalImageReloadEpoch provides state.imageReloadEpoch,
        LocalHomeRowChrome provides rowChrome,
        LocalCardShape provides cardShapeOverride,
        LocalCardProgressStyle provides state.homeCwProgressStyle,
    ) {
    // The artwork theming seed freezes at the first hero shown during this
    // Home visit (V-13): the hero auto-rotates on its idle timer, and
    // re-deriving the whole Home scheme per rotation made the accents churn
    // (mint ↔ salmon) while the bottom nav — outside this wrapper — kept
    // the app scheme. Leaving Home disposes this composition, so re-entry
    // re-seeds from whatever hero is then featured.
    // Seed synchronously on return so a cached palette applies before the
    // feed is measured. A cold visit still waits for the first candidate.
    var themedBackdropUrl by remember { mutableStateOf(heroController.backdropUrl) }
    if (themedBackdropUrl.isNullOrBlank()) {
        val firstBackdrop = heroController.backdropUrl
        LaunchedEffect(firstBackdrop) { themedBackdropUrl = firstBackdrop }
    }
    ArtworkThemeWrapper(
        imageUrl = themedBackdropUrl,
        dynamicTheming = state.appearance.dynamicTheming,
        darkTheme = !isLightTheme,
        oledMode = state.appearance.oledMode,
        colorStyle = state.appearance.colorStyle,
        accentColorSwatch = state.appearance.accentColorSwatch,
    ) {
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { viewModel.onEvent(HomeUiEvent.PullToRefresh) },
            // The pull-to-refresh master toggle (appearance) ANDs the TV and
            // search gates.
            enabled = !isTv && !isSearchFocused && state.appearance.pullToRefreshEnabled,
            modifier = Modifier.fillMaxSize(),
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(backgroundColorState.value) }
                .onDpadKey(
                    onMenu = {
                        // TV remote Menu button: open the focused card's quick
                        // actions. Rows track the focused item via
                        // onFocusedMediaItem.
                        val focused = tvFocusedItem
                        if (focused != null) {
                            quickActionController.show(focused)
                            true
                        } else {
                            false
                        }
                    },
                ),
        ) {
            // Recovery path for search-history delete/clear. This is the
            // single SnackbarHost.
            // The new-section announcement rides the SAME host, mapped
            // here from the VM's structural event to localized text (the VM
            // has no resource access); its Customize action adds the
            // navigation onto the VM's stamp closure (the VM cannot route),
            // while the stamp itself stays on the action either way (button
            // tap or dismissal).
            val newOnHomeTemplate = stringResource(Res.string.home_new_sections_announcement)
            val customizeLabel = stringResource(Res.string.home_new_sections_customize)
            val snackbarActions = remember(viewModel, callbacks, newOnHomeTemplate, customizeLabel) {
                merge(
                    viewModel.undoActions,
                    viewModel.sectionAnnouncements.map { announcement ->
                        UndoableAction(
                            message = newOnHomeTemplate.replace(
                                "%1\$s",
                                announcement.addedSections.joinToString(", ") { it.descriptor.displayName },
                            ),
                            onUndo = {
                                announcement.stampAnnounced()
                                callbacks.onCustomizeHome()
                            },
                            actionLabel = customizeLabel,
                            duration = SnackbarDuration.Long,
                            onDismiss = announcement.stampAnnounced,
                        )
                    },
                )
            }
            UndoSnackbarOverlay(
                actions = snackbarActions,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            // Ambient backdrop: the hero artwork's BlurHash, or a palette-derived
            // gradient when no hero/blurhash is available. Sits behind all content
            // and above the flat background fill. Suppressed when the resolved
            // posture's backdrop row is off (PERFORMANCE via AUTO).
            //
            // While a TV card holds focus (and `home_focus_backdrop` is on),
            // the backdrop reads THE CARD's artwork instead — the in-memory
            // BlurHash crossfades in at focus arrival, the backdrop URL (the
            // ambient palette's source) only resolves after the settle window,
            // and focus exit folds back to the hero-driven inputs here. Offline
            // the URL half is skipped (a server URL is unreachable; blank folds
            // to the arrival blurhash alone).
            val focusBackdropUrlFor = if (renderingOffline) {
                remember { { _: MediaItem -> "" } }
            } else {
                remember(artwork) { { item: MediaItem -> artwork.backdrop(item) } }
            }
            val focusBackdrop = rememberFocusBackdropState(
                focusedItem = { tvFocusedItem },
                enabled = isTv && state.focusBackdropEnabled,
                backdropUrlFor = focusBackdropUrlFor,
            )
            HomeBackdrop(
                state = HomeBackdropState(
                    enabled = state.homeBackdropEnabled,
                    backdropBlur = state.appearance.backdropBlur,
                    oledMode = state.appearance.oledMode,
                    isLightTheme = isLightTheme,
                    blurHash = heroController.featuredItem?.blurHashes?.backdrop,
                    backdropUrl = heroController.backdropUrl,
                    backgroundColorState = backgroundColorState,
                ).withFocusBackdrop(focusBackdrop),
            )
            CompositionLocalProvider(
                LocalMediaQuickActionController provides quickActionController,
                // The wide-card trickplay peek's pref gate + hold time.
                LocalHomeTrickplayPreview provides state.trickplayPreviewEnabled,
                LocalHomeTrickplayPeekMs provides state.homeTrickplayPeekMs,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusProperties {
                            onEnter = {
                                if (isSearchFocused) {
                                    FocusRequester.Cancel
                                } else if (requestedFocusDirection == FocusDirection.Down && state.homeHeroEnabled && heroController.featuredItem != null) {
                                    heroFocusRequester
                                } else {
                                    FocusRequester.Default
                                }
                            }
                        }
                        .focusGroup()
                ) {
                // The render branch is one exhaustive `when` over the folded
                // surface (see [homeSurface]) — this scope decides nothing
                // about WHICH surface renders; each case only renders it.
                HomeSurfaceContent(
                    surface = surface,
                    state = state,
                    viewModel = viewModel,
                    callbacks = callbacks,
                    musicContent = musicContent,
                    contentPad = contentPad,
                    backgroundColorState = backgroundColorState,
                    isLightTheme = isLightTheme,
                    headerHeight = headerHeight,
                    heroController = heroController,
                    implicitOfflineBanner = implicitOfflineBanner,
                    heroStyleDecision = heroStyleDecision,
                    heroCandidates = featuredCandidates,
                    discoverRows = discoverRows,
                    allDiscoverItems = allDiscoverItems,
                    renderInputs = renderInputs,
                    onConfigureSection = onConfigureSection,
                    onConfigureHomeLayout = onConfigureHomeLayout,
                    onConfigureLibraries = onConfigureLibraries,
                    onFocusedMediaItem = onFocusedMediaItem,
                    clearFocusedMediaItem = remember { { tvFocusedItem = null } },
                    curatedHeroOverlay = curatedHeroOverlay,
                    listState = listState,
                    density = density,
                )
            }

                HomeDockArea(
                    viewModel = viewModel,
                    callbacks = callbacks,
                    state = state,
                    homeScrollState = homeScrollState,
                    isLightTheme = isLightTheme,
                    isTv = isTv,
                    isSearchFocused = isSearchFocused,
                    headerStatus = headerStatus,
                    heroHasFeaturedItem = heroController.featuredItem != null,
                    heroFocusRequester = heroFocusRequester,
                    onUserSwitch = onUserSwitch,
                    searchSession = searchSession,
                    closeSearch = closeSearch,
                    onShowSyncDetails = { showSyncDetails = true },
                )


        } // end CompositionLocalProvider(LocalMediaQuickActionController)
        }
    }
    }
    } // end CompositionLocalProvider(LocalImageReloadEpoch)

    // Long-press / TV-Menu quick actions for home cards.
    MediaQuickActionHost(quickActionController)

    // Delete-confirm for the offline home's quick-action "Delete download" —
    // the shared remove-download dialog every quick-action host renders. The
    // series delete-episodes sheet below is separate by design: series cards
    // keep their per-episode selection.
    RemoveDownloadConfirmHost(
        state = removeDownloadState,
        onConfirmRemove = { item -> viewModel.onEvent(HomeUiEvent.DeleteOfflineMedia(item)) },
    )

    // The home tail overlays: the advanced series delete-episodes /
    // download sheets, the Seerr request dialog, the pending playback-sync
    // details sheet and the inline section-config sheet.
    HomeTailSheets(
        state = state,
        viewModel = viewModel,
        dialogSession = dialogSession,
        showSyncDetails = showSyncDetails,
        onDismissSyncDetails = { showSyncDetails = false },
        sectionConfigTarget = sectionConfigTarget,
        onDismissSectionConfig = dismissSectionConfig,
        onConfigureHomeLayout = onConfigureHomeLayout,
        onConfigureLibraries = onConfigureLibraries,
    )
}

/** Renders whichever surface the [homeSurface] fold selected — each arm only renders, decides nothing. */
@Composable
private fun HomeSurfaceContent(
    surface: HomeSurface,
    state: HomeUiState,
    viewModel: HomeViewModel,
    callbacks: HomeCallbacks,
    musicContent: @Composable () -> Unit,
    contentPad: Dp,
    backgroundColorState: State<Color>,
    isLightTheme: Boolean,
    headerHeight: Dp,
    heroController: HeroController,
    /** The hero presentation fold (the screen's [homeHeroStyleDecision] output) the hero slot branches on. */
    heroStyleDecision: HomeHeroStyleDecision,
    /** The full rotation candidate pool — the TV_SLIDER hero's pager pages. */
    heroCandidates: List<MediaItem>,
    implicitOfflineBanner: String?,
    discoverRows: List<List<SeerrSearchItem>>,
    allDiscoverItems: List<SeerrSearchItem>,
    renderInputs: HomeRenderInputs,
    onConfigureSection: (HomeSectionType, String?) -> Unit,
    onConfigureHomeLayout: () -> Unit,
    onConfigureLibraries: () -> Unit,
    onFocusedMediaItem: (MediaItem) -> Unit,
    /** The focus-exit half: drops the screen's tracked card when focus
     * leaves the rows for the hero — the row reporting only ever names a card
     * that GAINED focus, so without this the tracked item (and the focus
     * backdrop) would go stale once the hero re-engages. */
    clearFocusedMediaItem: () -> Unit,
    /** The curated billboard copy, keyed by item id (null copy = item metadata). */
    curatedHeroOverlay: Map<String, com.raulshma.jellyplay.core.model.CuratedHeroEntry>,
    listState: LazyListState,
    density: Density,
) {
    FadeThroughAnimatedContent(
        targetState = surface,
        contentKey = { it::class },
        label = "homeSurface",
    ) { s ->
    when (s) {
        is HomeSurface.HardError -> {
            ErrorScreen(
                message = stringResource(Res.string.home_error_load_content),
                onRetry = { viewModel.onEvent(HomeUiEvent.Refresh) },
                modifier = Modifier.padding(horizontal = contentPad),
            )
        }
        // Explicitly offline (manual or auto) with nothing downloaded.
        is HomeSurface.NoDownloads -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(backgroundColorState.value) },
                contentAlignment = Alignment.Center,
            ) {
                ScreenEmptyState(
                    icon = Tabler.Outline.Download,
                    title = stringResource(Res.string.home_no_downloads_yet),
                    description = stringResource(Res.string.home_no_downloads_description),
                    actionLabel = stringResource(Res.string.home_go_online_action),
                    onAction = { viewModel.onEvent(HomeUiEvent.ToggleOfflineMode) },
                    actionLoading = s.isGoingOnline,
                    modifier = Modifier.padding(horizontal = contentPad),
                )
            }
        }
        HomeSurface.Music -> {
            musicContent()
        }
        is HomeSurface.Content -> {
            // ── non-section home content ────────────────────────
            // The newsletter banner is the precedent for non-section home
            // content; that banner mounts as a gated LazyColumn item inside
            // HomeContentList, which this agent does not own — so the stats
            // card + genre rail mount here instead, directly above the
            // content list (the closest HomeScreen-owned slot between the
            // hero and the first row). Both are ONLINE-FEED-ONLY:
            // `s.feed is HomeRenderFeed.Online` is the same suppression posture the
            // banner's `online?.newsletterBannerVisible` gate applies (that
            // gate reads HomeContentState.online = feed as? HomeRenderFeed.Online),
            // so an offline render (explicit or implicit) shows neither.
            val onlineFeed = s.feed is HomeRenderFeed.Online
            // Documented relative order: the stats card first, the genre
            // rail directly above the first row (the chips read as the
            // row-adjacent quick nav; the plan leaves the pair unordered).
            val statsCardData = state.statsCard
            val currentUser = state.currentUser
            val statsCardClick: (() -> Unit)? = if (currentUser != null && currentUser.isAdmin) {
                // Tap → the admin area's user-statistics detail for the
                // signed-in user (the route that exists is
                // UserStatisticsDetail);
                // hidden for non-admins, per the admin gate.
                remember(callbacks, currentUser.id) {
                    { callbacks.onOpenRoute(Route.UserStatisticsDetail(currentUser.id)) }
                }
            } else {
                null
            }
            HomeContentList(
                state = HomeContentState(
                    // The VM's slice, embedded as ONE value (the
                    // DetailContentState precedent) — readers qualify through
                    // state.core.X; the extras below are the screen's own
                    // resolutions.
                    core = HomeContentState.Core(
                        homeHeroEnabled = state.homeHeroEnabled,
                        homeBackdropEnabled = state.homeBackdropEnabled,
                        discoverEnabled = state.discoverEnabled,
                        experimentalCardClippingEnabled = state.experimentalCardClippingEnabled,
                        continueWatchingClickBehavior = state.continueWatchingClickBehavior,
                        recentlyGrabbed = state.recentlyGrabbed,
                        homeLastVisitEpochMs = state.homeLastVisitEpochMs,
                        statsCard = statsCardData,
                        statsCardEnabled = state.statsCardEnabled,
                        statsMetrics = state.homeStatsMetrics,
                        genreChips = state.genreChips,
                        genreRailEnabled = state.genreRailEnabled,
                        preSectionOrder = state.homePreSectionOrder,
                        newBadgeSections = state.homeNewBadgeSections,
                        newBadgeCutoffEpochMs = state.homeNewBadgeCutoffEpochMs,
                        discoverPattern = state.homeDiscoverPattern,
                        myMediaColumns = state.homeMyMediaColumns,
                        rowUnwatchedCounters = state.homeRowUnwatchedCounters,
                    ),
                    // WHAT renders was decided by the fold — the
                    // feed carries the online or offline surface
                    // with the offline-only masks (spinner,
                    // banners) and the FallbackPending loading
                    // window already applied.
                    feed = s.feed,
                    featuredItem = heroController.featuredItem,
                    curatedHeroOverlay = curatedHeroOverlay,
                    heroStyleDecision = heroStyleDecision,
                    heroCandidates = heroCandidates,
                    backgroundColorState = backgroundColorState,
                    contentPad = contentPad,
                    headerHeight = headerHeight,
                    // The CR progress bars ride the fold too —
                    // the surface carries whichever map belongs
                    // to the carried feed (online vs offline
                    // gate decodes, FallbackPending included).
                    bookProgressFractions = s.bookProgressFractions,
                    discoverRows = discoverRows,
                    allDiscoverItems = allDiscoverItems,
                    randomDiscoverRowIds = remember(state.sectionConfig.discoverRows) {
                        state.sectionConfig.discoverRows
                            .filter { it.enabled && it.source == DiscoverRowSource.JELLYFIN && it.filters.sortBy == SortOption.RANDOM }
                            .mapTo(mutableSetOf()) { it.id }
                    },
                    // Maintenance outranks the implicit-offline notice.
                    statusBanner = state.maintenanceBannerText ?: implicitOfflineBanner,
                ),
                callbacks = HomeContentCallbacks(
                    onRetrySectionLoad = remember(viewModel) { { viewModel.onEvent(HomeUiEvent.Refresh) } },
                    onDismissNewsletterBanner = remember(viewModel) { { viewModel.onEvent(HomeUiEvent.DismissNewsletterBanner) } },
                    onRememberAskContinueChoice = remember(viewModel) {
                        { behavior: com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior ->
                            viewModel.onEvent(HomeUiEvent.SetContinueWatchingClickBehavior(behavior))
                        }
                    },
                    onNewsletterClick = callbacks.onNewsletterClick,
                    onOfflineLibraryClick = callbacks.onOfflineLibraryClick,
                    onItemClick = remember(callbacks) { { id: String -> callbacks.onItemClick(id, MediaType.UNKNOWN, null, "") } },
                    // The hero re-engaging means no card holds focus —
                    // drop the tracked card (the focus backdrop reverts; the
                    // Menu key stops targeting a card the user left).
                    onFocusChange = remember {
                        { focused: Boolean ->
                            if (focused) clearFocusedMediaItem()
                            heroController.onFocusChange(focused)
                        }
                    },
                    // seriesPosterUrl rode here until the artwork fold moved
                    // series art onto HomeRenderInputs.artwork — the row arm
                    // derives its resolver lambda from the bundle now.
                    photoFolderChildUrlsFor = remember(viewModel) { { id: String -> viewModel.photoFolderChildUrlsFor(id) } },
                    onSeerrItemClick = callbacks.onSeerrItemClick,
                    onSeerrRequest = remember(viewModel) { { item: SeerrSearchItem -> viewModel.onEvent(HomeUiEvent.SelectSeerrRequestItem(item)) } },
                    onConfigureSection = onConfigureSection,
                    onConfigureHomeLayout = onConfigureHomeLayout,
                    onConfigureLibraries = onConfigureLibraries,
                    onSeeAllClick = remember(callbacks) { { type, libraryId, collectionType, title -> callbacks.onSeeAllClick(type, libraryId, collectionType, title) } },
                    onFocusedMediaItem = onFocusedMediaItem,
                    onRollDiscoverRow = remember(viewModel) { { rowId: String -> viewModel.onEvent(HomeUiEvent.RollDiscoverRow(rowId)) } },
                    onRefreshSection = remember(viewModel) { { sectionId: String -> viewModel.onEvent(HomeUiEvent.RefreshSection(sectionId)) } },
                    onPresenceChipClick = remember(callbacks) {
                        { chip: HomePresenceChip ->
                            callbacks.onItemClick(chip.itemId, chip.mediaType, null, chip.itemName)
                        }
                    },
                    onPresenceJoinClick = remember(viewModel, callbacks) {
                        { chip: HomePresenceChip ->
                            viewModel.onEvent(
                                HomeUiEvent.JoinPresenceWatchParty(chip) { startPositionTicks ->
                                    callbacks.onPlayClick(
                                        chip.itemId,
                                        null,
                                        startPositionTicks,
                                        chip.mediaType,
                                        null,
                                        chip.itemName,
                                    )
                                },
                            )
                        }
                    },
                    onPresenceDismiss = remember(viewModel) {
                        { chip: HomePresenceChip ->
                            viewModel.onEvent(HomeUiEvent.DismissPresenceChip(chip.sessionId))
                        }
                    },
                    onStatsCardClick = statsCardClick,
                    onGenreClick = remember(callbacks) {
                        { genre: String -> callbacks.onOpenRoute(homeGenreRoute(genre)) }
                    },
                ),
                renderInputs = renderInputs,
                heroController = heroController,
                listState = listState,
                density = density,
                // The chips' own flow (see HomeViewModel.presenceChips) —
                // collected at the chip row inside the content list, never
                // mirrored through the whole uiState.
                presenceChips = viewModel.presenceChips,
                activeStreams = viewModel.activeStreams,
            )
        }
    }
    }
}

/** The top dock scrim plus the hoisted search/dock lambdas only it consumes. */
@Composable
private fun HomeDockArea(
    viewModel: HomeViewModel,
    callbacks: HomeCallbacks,
    state: HomeUiState,
    homeScrollState: HomeScrollState,
    isLightTheme: Boolean,
    isTv: Boolean,
    isSearchFocused: Boolean,
    headerStatus: HeaderStatus,
    heroHasFeaturedItem: Boolean,
    heroFocusRequester: FocusRequester,
    onUserSwitch: (String) -> Unit,
    searchSession: HomeSearchSession,
    closeSearch: () -> Unit,
    onShowSyncDetails: () -> Unit,
) {
    // Lift the search-results-overlay lambdas (recreated per keystroke
    // below) into remembered locals so HomeSearchResultsOverlay's
    // results LazyColumn stops being re-scored each keystroke.
    val searchPosterUrlBuilder = remember(viewModel) { { item: MediaItem -> viewModel.artwork.poster(item) } }
    val searchOnJellyfinClick = remember(viewModel, callbacks, closeSearch) {
        { item: com.raulshma.jellyplay.core.model.MediaItem ->
            closeSearch()
            callbacks.onItemClick(item.id, item.mediaType, item.parentId, item.name)
        }
    }
    val searchOnSeerrClick = remember(viewModel, callbacks, closeSearch) {
        { item: SeerrSearchItem ->
            closeSearch()
            callbacks.onSearchSeerrClick(item.id, item.mediaType)
        }
    }
    val searchOnHistoryClick = remember(viewModel) {
        { query: String -> viewModel.onEvent(HomeUiEvent.UpdateSearchQuery(query)) }
    }
    val searchOnDeleteHistoryItem = remember(viewModel) {
        { id: Long -> viewModel.onEvent(HomeUiEvent.DeleteSearchHistoryItem(id)) }
    }
    val searchOnClearHistory = remember(viewModel) { { viewModel.onEvent(HomeUiEvent.ClearSearchHistory) } }
    val searchOnSettingsClick = remember(viewModel, callbacks, closeSearch) {
        { item: com.raulshma.jellyplay.core.ui.settingssearch.ResolvedSettingsItem ->
            closeSearch()
            viewModel.onEvent(HomeUiEvent.SettingsResultClicked(item))
            // Inject the matched setting's LANDING id as the deep-link
            // scroll/focus target so the destination screen scrolls to and
            // highlights it — same behavior as the in-settings search. A
            // group-card hit's landing id is its group's first member row
            // (the id its route already bakes); every row id lands on itself.
            callbacks.onSettingsSearchItemClick(
                item.route.withHighlightSettingId(viewModel.settingsLandingRowId(item.id)),
            )
        }
    }

    // Lift the HomeTopDock lambdas. The per-keystroke query string
    // does not flow through MainHomeContent (it's collected in the
    // HomeTopDockScrim leaf via viewModel.searchQuery), but the
    // lambdas are still hoisted so HomeTopDock stays skippable on
    // the recompositions that DO reach it (scroll, search focus).
    val dockOnSearchExpanded = remember(searchSession, closeSearch) {
        { v: Boolean -> if (v) searchSession.open() else closeSearch() }
    }
    val dockOnSearchQueryChange = remember(viewModel) {
        { q: String -> viewModel.onEvent(HomeUiEvent.UpdateSearchQuery(q)) }
    }
    val dockOnClearSearch = remember(viewModel, closeSearch) {
        { closeSearch() }
    }
    val dockOnToggleOffline = remember(viewModel) {
        { viewModel.onEvent(HomeUiEvent.ToggleOfflineMode) }
    }
    val dockOnShowSyncDetails = remember(viewModel) {
        { onShowSyncDetails() }
    }
    // Header shortcuts: collect the resolved list + fold clicks (screen →
    // route, action → the shell handler) and long-press → the editor.
    val headerShortcuts by viewModel.headerShortcuts.collectAsStateWithLifecycle()
    val dockOnShortcutClick = remember(callbacks) {
        { shortcut: com.raulshma.jellyplay.core.ui.navigation.ResolvedShortcut ->
            when (val target = shortcut.target) {
                is com.raulshma.jellyplay.core.ui.navigation.ShortcutCatalogTarget.Screen ->
                    callbacks.onOpenRoute(target.route)
                is com.raulshma.jellyplay.core.ui.navigation.ShortcutCatalogTarget.Action ->
                    callbacks.onShortcutAction(target.action)
            }
        }
    }
    val dockOnShortcutLongClick = remember(callbacks) {
        { _: com.raulshma.jellyplay.core.ui.navigation.ResolvedShortcut ->
            callbacks.onOpenRoute(
                com.raulshma.jellyplay.core.ui.navigation.Route.ShortcutsCustomize(
                    com.raulshma.jellyplay.core.model.ShortcutSurface.HEADER,
                ),
            )
        }
    }

    // The pending-sync count and server-user list flow straight to the leaves
    // that render them (badge icon / user switcher inside HomeTopDockScrim) —
    // collected there, not here, so outbox enqueue/drain ticks never recompose
    // this orchestrator. Same isolation discipline as searchQuery below.
    HomeTopDockScrim(
        settingsSearch = viewModel::settingsSearchResults,
        homeScrollState = homeScrollState,
        isLightTheme = isLightTheme,
        searchQuery = viewModel.searchQuery,
        pendingSyncCount = viewModel.pendingSyncCount,
        currentServerUsers = viewModel.currentServerUsers,
        includeSettingsResults = state.showSettingsInHomeSearch,
        isTv = isTv,
        dockState = HomeDockState(
            offlineMode = state.offlineMode,
            homeMode = state.homeMode,
            headerStatus = headerStatus,
            showClock = state.showClock,
            currentUser = state.currentUser,
            isSearchFocused = isSearchFocused,
            isGoingOnline = state.isGoingOnline,
            homeHeroEnabled = state.homeHeroEnabled,
            hasFeaturedItem = heroHasFeaturedItem,
            hideTopHeaderOnScroll = state.hideTopHeaderOnScroll,
            homeClockShowDate = state.homeClockShowDate,
            homeOpaqueDock = state.homeOpaqueDock,
            homeGreetingEnabled = state.homeGreetingEnabled,
            homeShowModeSwitch = state.homeShowModeSwitch,
            homeAlwaysShowUserSwitcher = state.homeAlwaysShowUserSwitcher,
            headerShortcuts = headerShortcuts,
        ),
        dockCallbacks = HomeDockCallbacks(
            onUserSwitch = onUserSwitch,
            onModeChange = callbacks.onModeChange,
            onSearchExpanded = dockOnSearchExpanded,
            onSearchQueryChange = dockOnSearchQueryChange,
            onClearSearch = dockOnClearSearch,
            onToggleOffline = dockOnToggleOffline,
            onShowSyncDetails = dockOnShowSyncDetails,
            onShortcutClick = dockOnShortcutClick,
            onShortcutLongClick = dockOnShortcutLongClick,
            onOpenRandomPicker = callbacks.onOpenRandomPicker,
        ),
        onHeroFocusDown = remember(heroFocusRequester) {
            { heroFocusRequester.tryRequestFocus("top_dock_down_hero") }
        },
        searchResultsMaxHeightDp = state.homeSearchResultsHeightDp.dp,
        searchResultsContent = { settingsResults ->
            // The results slice and search history are collected in this slot
            // (ONLY while the search overlay is expanded) so neither recomposes
            // MainHomeContent or runs Room collection while collapsed.
            val search by viewModel.searchState.collectAsStateWithLifecycle()
            val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
            if (state.isSearchActive || searchHistory.isNotEmpty()) {
                HomeSearchResultsOverlay(
                    jellyfinResults = search.jellyfinResults,
                    seerrResults = search.seerrResults,
                    isSearching = search.isSearching,
                    posterUrl = searchPosterUrlBuilder,
                    onJellyfinClick = searchOnJellyfinClick,
                    onSeerrClick = searchOnSeerrClick,
                    searchHistory = searchHistory,
                    onHistoryClick = searchOnHistoryClick,
                    onDeleteHistoryItem = searchOnDeleteHistoryItem,
                    onClearHistory = searchOnClearHistory,
                    settingsResults = settingsResults,
                    onSettingsClick = searchOnSettingsClick,
                )
            }
        },
    )
}

/** The home tail overlays: series delete/download sheets, Seerr request dialog, sync-details sheet, section-config sheet. */
@Composable
private fun HomeTailSheets(
    state: HomeUiState,
    viewModel: HomeViewModel,
    dialogSession: HomeDialogSession,
    showSyncDetails: Boolean,
    onDismissSyncDetails: () -> Unit,
    sectionConfigTarget: SectionConfigTarget?,
    onDismissSectionConfig: () -> Unit,
    onConfigureHomeLayout: () -> Unit,
    onConfigureLibraries: () -> Unit,
) {
    // Advanced series delete-episodes sheet — the same one the media-detail
    // screen uses. Shown when a series card's quick-action Delete is tapped;
    // the ViewModel loads the series' seasons/downloaded episodes. The state
    // is leaf-collected off its holder flow (the `pendingSyncEntries`
    // pattern — see the sync sheet below), not folded into HomeUiState: a
    // sheet emission (open, load, per-season expand) must not copy the bag
    // and re-run the orchestrator while a modal sheet covers the screen.
    val seriesDelete by viewModel.seriesDeleteSheet.collectAsStateWithLifecycle()
    seriesDelete?.let { sd ->
        HomeSeriesDeleteSheet(
            state = sd,
            onDelete = remember(viewModel) { { episodeIds: Set<String> -> viewModel.onEvent(HomeUiEvent.DeleteOfflineEpisodes(episodeIds)) } },
            onDeleteEntireSeries = remember(viewModel, sd.seriesId) { { viewModel.onEvent(HomeUiEvent.DeleteOfflineSeries(sd.seriesId)) } },
            onDismiss = remember(viewModel) { { viewModel.onEvent(HomeUiEvent.DismissSeriesDelete) } },
        )
    }

    // Series download sheet — the same one the media-detail screen uses. Shown
    // when a series card's quick-action Download is tapped; the ViewModel
    // assembles the series' seasons/episodes from the episode catalogue.
    // Leaf-collected off its holder flow like the delete sheet above.
    val seriesDownload by viewModel.seriesDownloadSheet.collectAsStateWithLifecycle()
    seriesDownload?.let { sd ->
        HomeSeriesDownloadSheet(
            state = sd,
            onLoadEpisodes = remember(viewModel) { { seasonId: String -> viewModel.onEvent(HomeUiEvent.LoadSeriesDownloadEpisodes(seasonId)) } },
            onDownload = remember(viewModel) { { selection: Map<String, List<String>>, policy: AutoDownloadMode? -> viewModel.onEvent(HomeUiEvent.DownloadSeries(selection, policy)) } },
            onDismiss = remember(viewModel) { { viewModel.onEvent(HomeUiEvent.DismissSeriesDownload) } },
        )
    }

    state.seerrRequestState.requestItem?.let { item ->
        androidx.compose.runtime.LaunchedEffect(item.id) {
            dialogSession.openSeerrRequest(item)
        }

        SeerrRequestDialog(
            item = item,
            snapshot = state.seerrRequestState.snapshot,
            onConfirm = { (serverId, profileId, rootFolder, tags, seasons, tvdbId) ->
                viewModel.onEvent(HomeUiEvent.RequestSeerrMedia(item, seasons, serverId, profileId, rootFolder, tags, tvdbId))
            },
            onDismiss = { dialogSession.dismissSeerrRequest() },
        )
    }

    // Pending playback-sync details sheet. Opened from the dedicated SyncStatusIcon
    // in the dock; closed via Back or the Close button. The "Sync now" action
    // enqueues the drain worker and dismisses (only enabled while online, since
    // the worker carries a NetworkType.CONNECTED constraint).
    if (showSyncDetails) {
        // Collect pendingSyncEntries / pendingItemDetails ONLY while the sheet
        // is open. Hoisting these collections out of MainHomeContent (and
        // gating them on showSyncDetails) keeps an outbox write from
        // re-subscribing / invalidating the ~510-line orchestrator body — the
        // VM's own StateFlow(WhileSubscribed(5_000)) even pauses the upstream
        // flow while the sheet is closed.
        val entries by viewModel.pendingSyncEntries.collectAsStateWithLifecycle()
        val itemDetails by viewModel.pendingItemDetails.collectAsStateWithLifecycle()
        // Resolve media metadata (offline-first) for the sheet's rows while it's
        // open — keeps the map pruned to the currently-queued ids and avoids any
        // lookup cost when the sheet is closed. The event shape/mapping lives in
        // the dialog session (pinned by HomeDialogSessionTest).
        LaunchedEffect(entries) {
            dialogSession.syncSheetOpened(entries)
        }
        SyncDetailsSheet(
            entries = entries,
            itemDetails = itemDetails,
            offlineMode = state.offlineMode,
            onSyncNow = { viewModel.onEvent(HomeUiEvent.SyncNow) },
            onDismiss = onDismissSyncDetails,
        )
    }

    // Inline section-config sheet (long-press a configurable section title).
    // Resolved against the current pref mirrors so toggle/move states are
    // always accurate even if the row that opened it has since recomposed.
    // Per-library (LATEST_MEDIA) rows branch to a per-library hide override
    // and hide the reorder controls, since per-library rows move as a group.
    val target = sectionConfigTarget
    if (target != null && target.type.isConfigurable) {
        val libraryId = target.libraryId
        val capabilities = remember(
            target, state.sectionConfig,
        ) {
            sectionConfigCapabilities(
                type = target.type,
                libraryId = target.libraryId,
                order = state.sectionConfig.homeSectionOrder,
                enabledTypes = state.sectionConfig.enabledHomeSectionTypes,
                libraryOverrides = state.sectionConfig.libraryHomeSectionOverrides,
            )
        }
        HomeSectionConfigSheet(
            sectionType = target.type,
            capabilities = capabilities,
            onToggleVisible = remember(viewModel, target) {
                { visible ->
                    if (libraryId != null) {
                        viewModel.onEvent(HomeUiEvent.SetLibrarySectionVisible(libraryId, target.type, visible))
                    } else {
                        viewModel.onEvent(HomeUiEvent.SetSectionVisible(target.type, visible))
                    }
                }
            },
            onMoveUp = remember(viewModel, target) { { viewModel.onEvent(HomeUiEvent.MoveSection(target.type, up = true)) } },
            onMoveDown = remember(viewModel, target) { { viewModel.onEvent(HomeUiEvent.MoveSection(target.type, up = false)) } },
            onConfigureLayout = if (capabilities.perLibrary) onConfigureLibraries else onConfigureHomeLayout,
            onDismiss = onDismissSectionConfig,
        )
    }
}

/**
 * Target of the inline section-config sheet. Carries the optional [libraryId]
 * so per-library (LATEST_MEDIA) rows can apply a per-library override instead
 * of a global toggle. UI-only — never persisted, never crosses module bounds.
 */
@androidx.compose.runtime.Immutable
private data class SectionConfigTarget(
    val type: HomeSectionType,
    val libraryId: String? = null,
)

/**
 * The offline home's series delete-episodes sheet — wraps the shared
 * [DeleteDownloadedEpisodesSheet] (the same one the media-detail screen uses)
 * in a [TvSafeSheet]. Renders a centered spinner while the series'
 * seasons/episodes are loading, then the selectable sheet.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun HomeSeriesDownloadSheet(
    state: HomeSeriesDownloadState,
    onLoadEpisodes: (seasonId: String) -> Unit,
    onDownload: (selectedEpisodes: Map<String, List<String>>, policy: AutoDownloadMode?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // The sheet-scoped policy chip state, SEEDED from the series' stored
    // override (null = Default): leaving the sheet's composition resets it,
    // same "close means reset" rule as the detail screen's session flag.
    var selectedPolicy by remember(state.seriesId) { mutableStateOf(state.storedPolicy) }
    TvSafeSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        SeriesDownloadSheet(
            seasons = state.seasons,
            episodes = state.episodesBySeason,
            loadingSeasons = state.loadingSeasons,
            downloadedEpisodeIds = state.downloadedEpisodeIds,
            onLoadEpisodes = onLoadEpisodes,
            isDownloading = false,
            selectedPolicy = selectedPolicy,
            onPolicySelect = { selectedPolicy = it },
            onDownload = onDownload,
            onDismiss = onDismiss,
        )
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun HomeSeriesDeleteSheet(
    state: HomeSeriesDeleteState,
    onDelete: (Set<String>) -> Unit,
    onDeleteEntireSeries: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    TvSafeSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        if (state.isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 48.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            DeleteDownloadedEpisodesSheet(
                seasons = state.seasons,
                episodes = state.episodesBySeason,
                totalSizeBytes = state.totalSizeBytes,
                episodeSizeBytes = state.episodeSizeBytes,
                onDelete = onDelete,
                onDeleteEntireSeries = onDeleteEntireSeries,
                onDismiss = onDismiss,
            )
        }
    }
}

/**
 * Leaf composable that owns the scroll-coupled app-bar icon colors.
 *
 * Reads `scrollFraction` (a per-pixel-changing value over the first 140 dp of
 * hero scroll) inside its own scope, so only this composable + [HomeTopDock]
 * + the menu button recompose during scroll — [MainHomeContent] (450+ lines)
 * is left untouched; otherwise every scroll frame re-executes the entire
 * function body.
 *
 * `scrollFraction` is passed as a `() -> Float` getter rather than a `Float`
 * so that reading it (a Compose snapshot read) happens inside this composable's
 * scope, not the caller's.
 */
@Composable
private fun HomeTopDockScrim(
    homeScrollState: HomeScrollState,
    isLightTheme: Boolean,
    searchQuery: StateFlow<String>,
    pendingSyncCount: StateFlow<Int>,
    currentServerUsers: StateFlow<List<UserInfo>>,
    includeSettingsResults: Boolean,
    isTv: Boolean,
    dockState: HomeDockState,
    dockCallbacks: HomeDockCallbacks,
    settingsSearch: (Flow<String>) -> Flow<List<ResolvedSettingsItem>>,
    onHeroFocusDown: () -> Boolean,
    searchResultsContent: @Composable (List<ResolvedSettingsItem>) -> Unit,
    /** The search overlay's results-pane height cap (the `home_search_results_height_dp` pref). */
    searchResultsMaxHeightDp: Dp = 400.dp,
) {
    val onSurface = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    // Light theme lerps onSurface → onSurface (constant), so short-circuit to
    // static State holders with zero scroll reads; dark theme defers the
    // scrollFraction read into derivedStateOf passed as State<Color> so
    // HomeTopDockScrim and HomeTopDock never recompose on scroll pixels.
    val appBarIconColorState: State<Color> = if (isLightTheme) {
        remember(onSurface) { StaticState(onSurface) }
    } else {
        val scrollFractionState = homeScrollState.rememberScrollFractionState()
        remember(onSurface, scrollFractionState) {
            derivedStateOf { lerp(Color.White, onSurface, scrollFractionState.value) }
        }
    }
    val appBarIconColorFadedState: State<Color> = if (isLightTheme) {
        remember(onSurface) { StaticState(onSurface.copy(alpha = 0.9f)) }
    } else {
        remember(appBarIconColorState) {
            derivedStateOf { appBarIconColorState.value.copy(alpha = 0.9f) }
        }
    }
    // Collect the per-keystroke query string here (a leaf), not in
    // MainHomeContent. Only this composable + HomeTopDock + the TextField
    // recompose on each keystroke; the orchestrator stays untouched. Mirrors
    // the scrollFraction deferral documented at the top of this KDoc.
    val query by searchQuery.collectAsStateWithLifecycle()

    // Local settings search also lives in this leaf: it is pure-local and
    // resolves the catalog's Compose-Resources strings itself, so the flow is
    // built from the VM-exposed seam (which injects the settings catalog
    // through core/ui's SettingsSearchProvider). Gated by the Appearance
    // toggle — when off, an empty flow keeps the slot idle while preserving
    // the (empty) settings row.
    val settingsResults by remember(includeSettingsResults, settingsSearch) {
        if (includeSettingsResults) {
            settingsSearch(searchQuery)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    // ── Auto-hide top header on scroll ──
    // Mirrors the floating nav-bar hide-on-scroll: hide on scroll-down, reveal
    // on scroll-up, always visible at the very top. The dock is an overlay
    // sibling of the LazyColumn (not a scroll ancestor), so it can't host a
    // NestedScrollConnection; direction is derived here from the shared
    // LazyListState via snapshotFlow. The policy itself (direction detection,
    // the 12dp threshold, the at-top force, the forced-visible gate) lives in
    // core/ui's ScrollDirectionVisibility — the same class the app-shell nav
    // bar feeds from its NestedScrollConnection — so this leaf is only the
    // feed + the animation. Kept inside this leaf so the 510-line
    // MainHomeContent orchestrator never recomposes on scroll — the same
    // isolation discipline as scrollFraction above. Forced visible while
    // search is focused and disabled entirely on TV.
    val listState = homeScrollState.listState
    val canHide = dockState.hideTopHeaderOnScroll && !isTv
    val hideThresholdPx = with(LocalDensity.current) { 12.dp.toPx() }
    // The gate lambda must observe the CURRENT settings/focus values (not the
    // first composition's), so it re-reads them through rememberUpdatedState;
    // the module itself stays one remembered instance (recreated only if the
    // density — and with it the px threshold — changes).
    val dockCanHideNow by rememberUpdatedState(canHide && !dockState.isSearchFocused)
    val scrollVisibility = remember(hideThresholdPx) {
        ScrollDirectionVisibility(
            thresholdPx = hideThresholdPx,
            forceVisibleAtTop = true,
            canHide = { dockCanHideNow },
        )
    }
    LaunchedEffect(canHide, dockState.isSearchFocused) {
        if (!canHide || dockState.isSearchFocused) {
            scrollVisibility.resetToVisible()
            return@LaunchedEffect
        }
        // Re-prime the module's tracking from the live list position — the
        // same per-effect prevIndex/prevOffset initialization as before — then
        // feed every emission through the shared policy.
        scrollVisibility.prime(
            index = listState.firstVisibleItemIndex,
            offsetPx = listState.firstVisibleItemScrollOffset.toFloat(),
        )
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            scrollVisibility.onListScrolled(index, offset.toFloat())
        }
    }
    val hideProgressState: State<Float> = if (canHide) {
        val isHeaderVisible = scrollVisibility.visible
        animateFloatAsState(
            targetValue = if (isHeaderVisible) 0f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "topHeaderHide",
        )
    } else {
        remember { StaticState(0f) }
    }
    var headerHeightPx by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize()) {
        HomeTopDock(
        appBarIconColorState = appBarIconColorState,
        appBarIconColorFadedState = appBarIconColorFadedState,
        searchQuery = query,
        pendingSyncCount = pendingSyncCount,
        currentServerUsers = currentServerUsers,
        state = dockState,
        callbacks = dockCallbacks,
        searchResultsContent = { searchResultsContent(settingsResults) },
        searchResultsMaxHeightDp = searchResultsMaxHeightDp,
        modifier = Modifier
            .then(
                if (isTv) {
                    Modifier.onDpadKey(
                        onDown = {
                            if (!dockState.isSearchFocused && dockState.homeHeroEnabled && dockState.hasFeaturedItem) {
                                onHeroFocusDown()
                            } else false
                        }
                    )
                } else Modifier
            )
            .then(
                if (canHide) {
                    Modifier
                        .onSizeChanged { headerHeightPx = it.height }
                        .graphicsLayer {
                            val hideProgress = hideProgressState.value
                            translationY = -headerHeightPx * hideProgress
                            alpha = 1f - hideProgress
                        }
                } else Modifier
            )
    )
    } // end Box(fillMaxSize) wrapper providing BoxScope for align()
}

/**
 * The card-image fallback-URL builder the rows consume — a thin remember over
 * the pure [fallbackImageUrls] (the policy lives there; see HomeMediaRows.kt).
 * Keyed on the resolver so the builder identity is stable and the rows don't
 * see a new lambda per recomposition.
 */
@Composable
private fun rememberFallbackUrls(
    artwork: ArtworkUrls,
): (com.raulshma.jellyplay.core.model.MediaItem) -> List<String> {
    return remember(artwork) {
        { item: com.raulshma.jellyplay.core.model.MediaItem ->
            fallbackImageUrls(item, artwork)
        }
    }
}

package com.raulshma.jellyplay.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.feature.home.generated.resources.Res
import com.raulshma.jellyplay.feature.home.generated.resources.home_active_stream_line
import com.raulshma.jellyplay.feature.home.generated.resources.home_active_streams_close
import com.raulshma.jellyplay.feature.home.generated.resources.home_active_streams_title
import com.raulshma.jellyplay.feature.home.generated.resources.home_because_you_watched
import com.raulshma.jellyplay.feature.home.generated.resources.home_coming_soon
import com.raulshma.jellyplay.feature.home.generated.resources.home_details
import com.raulshma.jellyplay.feature.home.generated.resources.home_discover
import com.raulshma.jellyplay.feature.home.generated.resources.home_discover_reroll
import com.raulshma.jellyplay.feature.home.generated.resources.home_no_content_available
import com.raulshma.jellyplay.feature.home.generated.resources.home_no_content_description
import com.raulshma.jellyplay.feature.home.generated.resources.home_refresh
import com.raulshma.jellyplay.feature.home.generated.resources.home_resume
import com.raulshma.jellyplay.feature.home.generated.resources.home_resume_or_details
import com.raulshma.jellyplay.feature.home.generated.resources.home_retry
import com.raulshma.jellyplay.feature.home.generated.resources.home_sections_load_failed
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.AlertCircle
import com.composables.icons.tabler.outline.Movie
import com.composables.icons.tabler.outline.PlayerPlay
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior
import com.raulshma.jellyplay.core.model.Genre
import com.raulshma.jellyplay.core.model.HomeSection
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.bookProgressFraction
import com.raulshma.jellyplay.core.model.descriptor
import com.raulshma.jellyplay.core.model.home.HomeRowModules
import com.raulshma.jellyplay.core.model.toMediaItem
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.animation.lazyItemPlacementSpec
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.itemSpacing
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.DelayedLoadingScreen
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrCardLoadingState
import com.raulshma.jellyplay.core.ui.components.mouseScroll
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * WHAT the content list renders, decided once at the construction site from
 * [HomeRenderSource]: the server feed ([Online]) or the offline-derived one
 * ([Offline]). The former pairing — a nullable `offlineContent` plus
 * `sections`/`isLoading`/banners that each had to be masked with
 * `!renderingOffline &&` at every construction — allowed the two halves to
 * disagree (silently empty rows); here each branch's constructor IS the mask,
 * and the banner fields simply do not exist on the offline feed.
 */
internal sealed interface HomeRenderFeed {

    /** The rendered section list — server sections online, derived offline. */
    val sections: List<HomeSection>

    /** True while this feed's content is still arriving (spinner). */
    val isLoading: Boolean

    /**
     * The server feed. [partialLoadError] and [newsletterBannerVisible] are
     * online-only surfaces — offline rendering short-circuits them by
     * construction, not by boolean masks at the read sites.
     */
    @Immutable
    data class Online(
        override val sections: List<HomeSection>,
        override val isLoading: Boolean,
        val partialLoadError: Boolean,
        val newsletterBannerVisible: Boolean,
    ) : HomeRenderFeed

    /**
     * The offline feed: the whole [OfflineHomeContent] render model.
     * [isLoading] covers the FallbackPending window after the gate opens but
     * before the first library emission (downloads may yet exist).
     */
    @Immutable
    data class Offline(
        val content: OfflineHomeContent,
        override val isLoading: Boolean = false,
    ) : HomeRenderFeed {
        override val sections: List<HomeSection> get() = content.sections
    }
}

/**
 * Bundles the home content list's flat parameters into a
 * single `@Immutable` value so the composable is skippable without relying on
 * every caller `remember`-ing dozens of unstable lambdas. Lambdas that must
 * remain stable across recompositions (image/url builders, click handlers) are
 * grouped into [HomeContentCallbacks].
 *
 * ## Shape: core + screen-resolved extras
 *
 * [core] is the tightest sub-bag of [HomeUiState] the content list actually
 * reads, embedded as one value (the DetailContentState precedent): readers
 * qualify through `state.core.X` — there are NO passthrough properties
 * restating core fields. The sub-bag is deliberately NOT the whole
 * [HomeUiState]: the screen orchestrator already recomposes on every uiState
 * emission, and carrying all ~45 fields would re-validate this list (and
 * every row) on churn the list never reads — spinner flips, sheet states,
 * search-active. The extras beside [core] are exactly the values the
 * ViewModel does NOT own — the screen's own resolutions:
 *
 *  - [feed]: the [homeSurface] fold's verdict carried whole — the online or
 *    offline feed with the offline-only masks (spinner, banners) and the
 *    FallbackPending loading window already applied,
 *  - [featuredItem]: the hero controller's featured pick,
 *  - [curatedHeroOverlay]: the curated billboard copy keyed by item id,
 *    merged screen-side ahead of the local hero candidates,
 *  - [backgroundColor] / [contentPad] / [headerHeight]: the screen's layout
 *    resolutions,
 *  - [bookProgressFractions]: whichever CR-fractions map belongs to the
 *    carried feed (the surface fold's pick — the refresher's decodes online,
 *    the offline gate's offline, FallbackPending included),
 *  - [discoverRows] / [allDiscoverItems] / [randomDiscoverRowIds]: the
 *    discover-grid derivations (rows, flattened items, the RANDOM-sorted ids),
 *  - [statusBanner]: the implicit-offline notice the screen folds.
 */
@Immutable
internal data class HomeContentState(
    /** The [HomeUiState] fields the content list reads — see [Core]. */
    val core: Core,
    val feed: HomeRenderFeed,
    val featuredItem: MediaItem?,
    /**
     * The plugin-curated billboard copy keyed by item id — the hero looks
     * its featured item up here; a hit's headline/subhead override the item's
     * own title/kicker slots, a miss renders item metadata as today.
     */
    val curatedHeroOverlay: Map<String, com.raulshma.jellyplay.core.model.CuratedHeroEntry> = emptyMap(),
    /**
     * The hero presentation fold ([homeHeroStyleDecision]) — the screen's
     * resolution of the style pref against the form factor and the candidate
     * pool. The hero slot branches on its render flags; the default instance
     * IS the CAROUSEL output, so a default renders exactly the shipped hero.
     */
    val heroStyleDecision: HomeHeroStyleDecision = HomeHeroStyleDecision(),
    /**
     * The full rotation candidate pool (the screen's [selectHomeHeroCandidates]
     * output) — the TV_SLIDER pager's pages; unused by every other style.
     */
    val heroCandidates: List<MediaItem> = emptyList(),
    val backgroundColorState: State<Color>,
    val contentPad: Dp,
    val headerHeight: Dp,
    /**
     * Continue Reading reading-progress bars keyed by item id —
     * [com.raulshma.jellyplay.core.model.bookProgressFraction] decodes with
     * TOC-cache page counts (the refresher's map online, the offline gate's
     * offline). Read by the online and offline CR rows.
     */
    val bookProgressFractions: Map<String, Float> = emptyMap(),
    val discoverRows: List<List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem>>,
    val allDiscoverItems: List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem>,
    /**
     * Row ids of the RANDOM-sorted custom discover rows — the only rows that
     * render the dice affordance in their header (a non-random sort re-fetch
     * would return the same order; pointless).
     */
    val randomDiscoverRowIds: Set<String> = emptySet(),
    /**
     * Non-blocking informational banner (e.g. the implicit-offline
     * "couldn't reach the server — showing your downloads" notice). Null hides it.
     */
    val statusBanner: String? = null,
) {
    /**
     * The [HomeUiState] slice the content list reads — one embedded value so
     * the fold at the construction site stays a one-line copy per field and
     * every reader qualifies through [HomeContentState.core]. The former shape
     * interleaved these eleven fields among the screen-derived extras; the
     * core/extras split is what keeps "which surface facts come from the VM"
     * answerable by looking at one type.
     */
    @Immutable
    data class Core(
        val homeHeroEnabled: Boolean,
        val homeBackdropEnabled: Boolean,
        val discoverEnabled: Boolean,
        val experimentalCardClippingEnabled: Boolean,
        val continueWatchingClickBehavior: ContinueWatchingClickBehavior,
        /** Direct *arr "Recently Grabbed / Coming Soon" calendar row. */
        val recentlyGrabbed: List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem> =
            emptyList(),
        /**
         * Visit memory: the PREVIOUS home visit's stamp (epoch ms; 0 =
         * never). Read once per home session before the dwell timer stamps the
         * new one, so this session's own stamp can never clear the badges it
         * just showed. Feeds the arrival rows' NEW-badge predicate
         * ([HomeMediaRow.showNewBadges]); 0 (the default) badges nothing.
         */
        val homeLastVisitEpochMs: Long = 0L,
        /** Personal stats card data — null hides the card. */
        val statsCard: HomeStatsCardData? = null,
        /** The `home_stats_card` pref mirror — the card's render gate. */
        val statsCardEnabled: Boolean = false,
        /** The stats card's visible metrics (the `home_stats_metrics` pref, normalized subset). */
        val statsMetrics: Set<String> = com.raulshma.jellyplay.core.model.HomeDiscoveryPreferenceSpecsDefaults.STATS_METRICS_CANONICAL,
        /** Genre quick-access rail chips (server-ordered, top ~24). */
        val genreChips: List<Genre> = emptyList(),
        /** The `home_genre_rail` pref mirror — the rail's render gate. */
        val genreRailEnabled: Boolean = false,
        /** The pre-section block's user order (the `home_pre_section_order` pref, normalized tokens). */
        val preSectionOrder: List<String> =
            com.raulshma.jellyplay.core.model.HomeDiscoveryPreferenceSpecsDefaults.PRE_SECTION_ORDER_CANONICAL,
        /** The sections whose cards render the NEW badge (the `home_new_badge_sections` pref). */
        val newBadgeSections: Set<HomeSectionType> =
            com.raulshma.jellyplay.core.model.HomeDiscoveryPreferenceSpecsDefaults.NEW_BADGE_SECTIONS_CANONICAL,
        /**
         * The NEW-badge arrival cutoff (the `home_new_badge_days` window,
         * computed VM-side): arrivals older than this stop badgeing.
         * [Long.MIN_VALUE] = no cutoff (the shipped predicate).
         */
        val newBadgeCutoffEpochMs: Long = Long.MIN_VALUE,
        /** The discover rows' partition pattern (the `home_discover_pattern` pref). */
        val discoverPattern: com.raulshma.jellyplay.core.model.HomeDiscoverPattern =
            com.raulshma.jellyplay.core.model.HomeDiscoverPattern.DEFAULT,
        /** The My Media tiles' visible-column count (0 = the shipped chassis width). */
        val myMediaColumns: Int = 0,
        /** Unwatched counters in the section-row headers (the `home_row_unwatched_counters` pref). */
        val rowUnwatchedCounters: Boolean = false,
    )

    /** The online feed, null while the offline branch renders. */
    val online: HomeRenderFeed.Online? get() = feed as? HomeRenderFeed.Online

    /** The offline render model, null while the online branch renders. */
    val offlineContent: OfflineHomeContent? get() = (feed as? HomeRenderFeed.Offline)?.content
}

/**
 * The content list's per-surface event sinks + the seams only it consumes
 * (the per-item photo-folder URL slice). The shared render wiring (the
 * artwork resolver, click funnels, prefetch/loading, hero focus) lives in
 * [HomeRenderInputs] — passed beside these callbacks so the two bundles never
 * re-thread the same lambdas; series art rode a `seriesPosterUrl` lambda here
 * until the artwork fold moved it onto [HomeRenderInputs.artwork] (the row
 * arms derive their resolver lambdas from the bundle now).
 */
@Immutable
internal data class HomeContentCallbacks(
    val onRetrySectionLoad: () -> Unit,
    val onDismissNewsletterBanner: () -> Unit,
    /** The ask-continue dialog's "remember this choice" write (null = never persists). */
    val onRememberAskContinueChoice: ((com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior) -> Unit)?,
    val onNewsletterClick: () -> Unit,
    val onOfflineLibraryClick: () -> Unit,
    val onItemClick: (String) -> Unit,
    val onFocusChange: (Boolean) -> Unit,
    /** Per-item slice of the photo-folder child-URL cache — collected at the
     * photo-folder card, not orchestrator scope, so a prefetch merge only
     * recomposes the card whose urls changed. */
    val photoFolderChildUrlsFor: (String) -> Flow<List<String>>,
    val onSeerrItemClick: (Int, String) -> Unit,
    val onSeerrRequest: (com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem) -> Unit,
    /** Open the inline section-config sheet for a given section. Carries the
     * optional [libraryId] for per-library sections (LATEST_MEDIA) so the sheet
     * can apply a per-library override instead of a global toggle. */
    val onConfigureSection: (HomeSectionType, String?) -> Unit,
    /** Deep-link into Settings → Home Screen Layout (global ordering / presets). */
    val onConfigureHomeLayout: () -> Unit,
    /** Deep-link into Settings → Configure Libraries (per-library overrides). */
    val onConfigureLibraries: () -> Unit,
    /** Open the full library screen for a home-section "See All" action. */
    val onSeeAllClick: (sectionType: HomeSectionType, libraryId: String?, collectionType: String?, title: String) -> Unit = { _, _, _, _ -> },
    /** TV-only: reports the D-pad-focused item so the Menu key can open its
     * quick actions */
    val onFocusedMediaItem: (MediaItem) -> Unit = {},
    /** Dice affordance: re-roll one RANDOM-sorted custom discover row (row id). */
    val onRollDiscoverRow: (String) -> Unit = {},
    /** Edge-pull refresh of ONE section row (section id) — see [HomeRefresher.refreshSectionRow]. */
    val onRefreshSection: (String) -> Unit = {},
    val onPresenceChipClick: (HomePresenceChip) -> Unit = {},
    val onPresenceJoinClick: (HomePresenceChip) -> Unit = {},
    val onPresenceDismiss: (HomePresenceChip) -> Unit = {},
    val onStatsCardClick: (() -> Unit)? = null,
    val onGenreClick: (String) -> Unit = {},
)

/**
 * Re-resolves an offline-derived section's [HomeSection.items] back to their
 * [OfflineMediaItem] originals by id (the shared [OfflineHomeContent.itemsById]
 * lookup) so the row cards render local artwork and clicks route offline.
 */
private fun offlineSectionItems(
    section: HomeSection,
    byId: Map<String, OfflineMediaItem>,
): List<OfflineMediaItem> = section.items.mapNotNull { byId[it.id] }

/**
 * A cheap, order-sensitive Int fingerprint over a section list's item
 * ids (sizes folded in) — the only thing the downloaded-row dedupe consumes.
 * Remembered off the coarse list, so the hashing runs once per new list
 * instance while the remember key comparing it is a single Int per body
 * recomposition.
 */
private fun sectionItemIdFingerprint(sections: List<HomeSection>): Int {
    var hash = sections.size
    for (section in sections) {
        hash = hash * 31 + section.items.size
        for (item in section.items) {
            hash = hash * 31 + item.id.hashCode()
        }
    }
    return hash
}

/**
 * The home LazyColumn: hero, partial-load / newsletter banners, media rows,
 * Seerr discover grid, *arr "Recently Grabbed" row, downloaded row, and the
 * continue-watching "Resume vs Details" dialog.
 *
 * Behaviour is identical to the former `HomeContentList`; extracted here and
 * refactored to (a) take a [HomeContentState] + [HomeContentCallbacks] bundle,
 * (b) render the discover + recently-grabbed rows via the shared
 * [SeerrDiscoverRow], and (c) route focus restoration through
 * [RestoreHomeRowFocus].
 */
@Composable
internal fun HomeContentList(
    state: HomeContentState,
    callbacks: HomeContentCallbacks,
    renderInputs: HomeRenderInputs,
    /**
     * The hero controller — the TV_SLIDER hero's pager syncs the settled page
     * into it ([HeroController.snapToSliderPage]) so the ambient backdrop and
     * the candidate state stay in step with what the slider shows.
     */
    heroController: HeroController,
    listState: LazyListState,
    density: Density,
    /**
     * Watch-party presence chips — the VM's dedicated flow (NOT a
     * [HomeContentState] field, the search-query precedent): the poll loop
     * writes it on the home refresh cadence, so collecting it HERE (the row
     * is this composable's only reader) keeps the per-tick write off the
     * whole-[HomeUiState] object.
     */
    presenceChips: StateFlow<List<HomePresenceChip>>,
    /**
     * Live sessions for the header Active Streams pill — same
     * dedicated-flow precedent as [presenceChips].
     */
    activeStreams: StateFlow<List<com.raulshma.jellyplay.core.model.LiveSession>> =
        kotlinx.coroutines.flow.MutableStateFlow(emptyList()),
) {
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current
    val sections = state.feed.sections
    // Structural/live split: HomeContentList only needs to know whether the
    // presence-chip slot is non-empty (to decide firstSectionFollowsHero and
    // emit the item). The live chip list itself is collected inside the
    // HomePresenceChipLeaf item so per-tick presence refreshes never recompose
    // the full LazyColumn body.
    val hasPresenceChips by remember(presenceChips) {
        presenceChips.map { it.isNotEmpty() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = presenceChips.value.isNotEmpty())

    // Discover-row dimensions computed once at the composable scope (not inside
    // the LazyColumn's LazyListScope, where the window-info read isn't typed).
    // KMP replacement for the Android-only LocalConfiguration.screenWidthDp:
    // the window container width in dp (settings AudioSettingsScreen precedent).
    val discoverScreenWidth = with(LocalDensity.current) {
        androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp()
    }
    val discoverRowWidth = discoverScreenWidth - state.contentPad * 2
    // Expressive discover carousels use the design's gutter-md (12dp) gap
    // on touch, matching the media-row metrics fold; Minimal uses its own
    // gutter-md, so the gap stays flat across window classes.
    val discoverSpacing = LocalThemeAppearance.current.spacing.itemSpacingOverride
        ?.takeIf { !isTv }
        ?: adaptiveInfo.itemSpacing(isTv)
    // The compact pre-section rhythm is a composable-scope read (the lazy
    // scope below is not one); captured here beside the spacing fold.
    val compactBannerRhythm = LocalThemeAppearance.current.chromeExtras.compactBanner
    val discoverPattern = discoverPatternFor(state.core.discoverPattern, adaptiveInfo.windowSizeClass)
    // The nine SeerrDiscoverRow arguments the discover and *arr rows share,
    // bundled once so both call sites pass only what differs (DiscoverRowSlot).
    val discoverSlotArgs = DiscoverRowSlotArgs(
        rowHorizontalPadding = state.contentPad,
        spacing = discoverSpacing,
        backgroundColorState = state.backgroundColorState,
        homeBackdropEnabled = state.core.homeBackdropEnabled,
        clippingEnabled = state.core.experimentalCardClippingEnabled,
        seerrCardLoadingState = renderInputs.seerrCardLoadingState,
        seerrPrefetch = renderInputs.seerrPrefetch,
        onSeerrItemClick = callbacks.onSeerrItemClick,
        onSeerrRequest = callbacks.onSeerrRequest,
    )

    var askContinueItem by remember { mutableStateOf<MediaItem?>(null) }

    // The resume-row sinks every CW / Continue Reading / Next Up row routes
    // through — built ONCE at composable scope (all rows hand the same
    // funnels; HomeContentCallbacks is a data class, so whole-callbacks keys
    // are stable) and handed to resumeRowClick / posterRowClick below, so no
    // render branch can rebuild a divergent triple.
    val resumeSinks = remember(callbacks, renderInputs) {
        ResumeRowSinks(
            onDetails = renderInputs.mediaOnItemClick,
            onPlay = renderInputs.mediaOnPlayClick,
            onAsk = { askContinueItem = it },
        )
    }

    // Per-row focus requesters so D-pad navigation can target each content row.
    var homeFocusRow by rememberInt(-1)
    val savedRowIsValid = homeFocusRow in 0..sections.lastIndex
    // Key on the sections list itself (part of the @Immutable HomeContentState,
    // so structural equality is cheap) rather than on sections.size: a refresh
    // that drops one section and adds another can produce a same-size list and
    // reallocate these requesters, losing any attached D-pad focus.
    val rowFocusRequesters = remember(sections) { List(sections.size) { FocusRequester() } }
    RestoreHomeRowFocus(
        listState = listState,
        savedRow = homeFocusRow,
        sectionCount = sections.size,
        newsletterBannerVisible = state.online?.newsletterBannerVisible == true,
        rowFocusRequesters = { rowFocusRequesters },
    )

    FadeThroughAnimatedContent(
        targetState = when {
            sections.isEmpty() && state.feed.isLoading -> "loading"
            sections.isEmpty() -> "empty"
            else -> "content"
        },
        label = "homeContent",
    ) { extracted ->
    when (extracted) {
        "loading" -> {
            // Initial online fetch with nothing to show yet — a real loading state
            // instead of a blank screen. Delayed so fast loads don't flicker.
            DelayedLoadingScreen(modifier = Modifier.padding(horizontal = state.contentPad))
        }
        "empty" -> {
            ScreenEmptyState(
                icon = Tabler.Outline.Movie,
                title = stringResource(Res.string.home_no_content_available),
                description = stringResource(Res.string.home_no_content_description),
                actionLabel = stringResource(Res.string.home_refresh),
                onAction = callbacks.onRetrySectionLoad,
                modifier = Modifier.padding(horizontal = state.contentPad),
            )
        }
        else -> {
        // De-duplicate the downloaded row against the online sections so a title
        // that already appears in Continue Watching / Latest / Recently Added
        // isn't shown twice. Reads the aggregate's (already mode-filtered)
        // library slice.
        val offlineContent = state.offlineContent
        // The dedupe consumes only the online sections' item ids, and the
        // sections list identity churns per refresher emission — so the
        // remember keys on a cheap ids fingerprint instead of the list, and
        // the fold below re-runs only when the online id set actually changes
        // (same idiom as the screen layer's offline fingerprints).
        val onlineSectionIdsFingerprint = remember(sections) { sectionItemIdFingerprint(sections) }
        val dedupedOfflineLibrary = remember(offlineContent, onlineSectionIdsFingerprint) {
            val library = offlineContent?.library.orEmpty()
            if (library.isEmpty()) library
            else {
                val onlineIds = buildSet {
                    for (section in sections) for (item in section.items) add(item.id)
                }
                if (onlineIds.isEmpty()) library else library.filter { it.id !in onlineIds }
            }
        }

        // Id→offline-item lookup for the offline hero's click routing and the
        // DOWNLOADED section rows — prebuilt inside [OfflineHomeContent] (one
        // build per offline emission, shared with the screen's hero backdrop
        // resolver). Read via [currentOfflineById] so the hero's click lambda
        // keeps its identity across download-progress emissions.
        val currentOfflineById by rememberUpdatedState(offlineContent?.itemsById ?: emptyMap())

        // Draw-phase modifiers so dynamic-theme background color animations
        // repaint without recomposing HomeContentList or any row.
        val backgroundColorState = state.backgroundColorState
        val heroTransitionModifier = remember(backgroundColorState, density) {
            val endYPx = with(density) { 10.dp.toPx() }
            Modifier.drawWithCache {
                val brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, backgroundColorState.value),
                    startY = 0f,
                    endY = endYPx,
                )
                onDrawBehind { drawRect(brush = brush) }
            }
        }
        val flatBackgroundModifier = remember(backgroundColorState) {
            Modifier.drawBehind { drawRect(backgroundColorState.value) }
        }

        // Standalone headers (discover / *arr) keep their flat fill when the
        // ambient backdrop is off — the behavior of the former private
        // SectionHeader.
        val headerModifier = if (state.core.homeBackdropEnabled) Modifier else flatBackgroundModifier

        // Reveal on first data arrival only. Replaying the feed translation
        // on back would move the target underneath the returning artwork.
        var feedShown by rememberSaveable { mutableStateOf(false) }
        val revealFeed = remember { !feedShown }
        val feedEntrance = if (revealFeed) {
            LaunchedEffect(Unit) { feedShown = true }
            val progress = rememberDetailEntrance()
            Modifier.detailEntrance(progress = { progress.value })
        } else Modifier

        // ONE derivedStateOf over the layout info checks whether the visible
        // item keys actually changed before allocating a new Set — avoiding a
        // fresh HashSet allocation on every scroll frame while keeping O(1)
        // per-section membership checks for entrance animations.
        val visibleSectionKeysState = remember(listState) {
            var lastKeys: Set<Any> = emptySet()
            derivedStateOf {
                val visible = listState.layoutInfo.visibleItemsInfo
                var same = visible.size == lastKeys.size
                if (same) {
                    for (i in visible.indices) {
                        if (visible[i].key !in lastKeys) {
                            same = false
                            break
                        }
                    }
                }
                if (same) {
                    lastKeys
                } else {
                    val next = HashSet<Any>(visible.size * 2)
                    for (i in visible.indices) next.add(visible[i].key)
                    lastKeys = next
                    next
                }
            }
        }

        CompositionLocalProvider(
            com.raulshma.jellyplay.core.ui.components.LocalScrollIdle provides
                remember(listState) { { !listState.isScrollInProgress } }
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(feedEntrance)
                // Desktop: mouse drag scrolls the page (the wheel already does
                // via the built-in scrollable; drag is touch-only there).
                .mouseScroll(listState, Orientation.Vertical),
            contentPadding = PaddingValues(bottom = adaptiveInfo.bottomPadding(isTv)),
        ) {
            if (state.featuredItem != null && state.core.homeHeroEnabled) {
                item(key = "hero") {
                    val featured = state.featuredItem
                    // The curated billboard copy for whichever candidate is
                    // featured — absent/null fields render the item's own
                    // metadata exactly as the local hero always has.
                    val curated = state.curatedHeroOverlay[featured.id]
                    // The presentation fold carried whole from the screen
                    // ([homeHeroStyleDecision]); its default instance is the
                    // CAROUSEL output, so the shipped hero is untouched.
                    val decision = state.heroStyleDecision
                    // The DETAILED spotlight renders taller than the adaptive base.
                    val heroHeight = if (decision.chromeVisibility == HomeHeroChromeVisibility.RICH) {
                        state.headerHeight + DetailedHeroHeightExtra
                    } else {
                        state.headerHeight
                    }
                    // Online and offline heroes alike open the unified detail
                    // tree — it renders remote and downloaded items alike, so
                    // the id is all the routing needs.
                    if (decision.isSlider) {
                        HeroSliderHeader(
                            candidates = state.heroCandidates,
                            controller = heroController,
                            getBackdropUrl = renderInputs.heroBackdropUrlBuilder,
                            height = heroHeight,
                            backgroundColorState = state.backgroundColorState,
                            contentPadding = state.contentPad,
                            homeBackdropEnabled = state.core.homeBackdropEnabled,
                            listState = listState,
                            curatedHeroOverlay = state.curatedHeroOverlay,
                            onItemClick = callbacks.onItemClick,
                            onDetailsClick = callbacks.onItemClick,
                            requestInitialFocus = !savedRowIsValid,
                            onFocusChange = callbacks.onFocusChange,
                            focusRequester = renderInputs.heroFocusRequester,
                        )
                    } else {
                        AnimatedHeroHeader(
                            featuredItem = featured,
                            headline = curated?.headline,
                            subhead = curated?.subhead,
                            getBackdropUrl = renderInputs.heroBackdropUrlBuilder,
                            height = heroHeight,
                            backgroundColorState = state.backgroundColorState,
                            contentPadding = state.contentPad,
                            homeBackdropEnabled = state.core.homeBackdropEnabled,
                            listState = listState,
                            onItemClick = callbacks.onItemClick,
                            onDetailsClick = callbacks.onItemClick,
                            requestInitialFocus = !savedRowIsValid,
                            onFocusChange = callbacks.onFocusChange,
                            focusRequester = renderInputs.heroFocusRequester,
                            chromeVisibility = decision.chromeVisibility,
                            fullBleed = decision.fullBleed,
                        )
                    }
                }
            } else {
                item(key = "hero_spacer") { Spacer(Modifier.height(100.dp)) }
            }

            // ── presence chips ("Alex is watching Dune — join") ──────
            val showPresenceChips = state.online != null && hasPresenceChips
            // The user-orderable pre-section items' admission booleans —
            // computed up front (the hero-merge derivation below reads them).
            val showStatsCard = state.online != null && state.core.statsCardEnabled && state.core.statsCard != null
            val showGenreRail = state.online != null && state.core.genreRailEnabled && state.core.genreChips.isNotEmpty()
            val showNewsletterBanner = state.online?.newsletterBannerVisible == true
            if (showPresenceChips) {
                item(key = "presence_chips") {
                    HomePresenceChipLeaf(
                        presenceChips = presenceChips,
                        onChipClick = callbacks.onPresenceChipClick,
                        onJoinClick = callbacks.onPresenceJoinClick,
                        onDismiss = callbacks.onPresenceDismiss,
                        contentPad = state.contentPad,
                        isPhone = isPhoneLayout(isTv, adaptiveInfo.windowSizeClass),
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    )
                }
            }
            // Active Streams pill: plugin live sessions, IP-redacted
            // for non-admins server-side; tap opens the session list.
            item(key = "active_streams_pill") {
                HomeActiveStreamsLeaf(
                    activeStreams = activeStreams,
                    onOpenItem = callbacks.onItemClick,
                    contentPad = state.contentPad,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                )
            }

            // ── the user-ordered pre-section trio (stats card / genre rail /
            //    newsletter banner) ─────────────────────────────────
            // The `home_pre_section_order` pref spells the order (normalized
            // at the store — unknown tokens dropped, missing ones appended in
            // canonical order); each token's item renders at its gate exactly
            // as before. The two system banners (below) keep their fixed
            // slots after the user-ordered block.
            for (preSectionToken in state.core.preSectionOrder) {
                when (preSectionToken) {
                    "stats_card" -> if (showStatsCard) {
                        item(key = "stats_card") {
                            HomeStatsCard(
                                data = state.core.statsCard,
                                visibleMetrics = state.core.statsMetrics,
                                onClick = callbacks.onStatsCardClick,
                            )
                        }
                    }
                    "genre_rail" -> if (showGenreRail) {
                        item(key = "genre_rail") {
                            HomeGenreRail(
                                genres = state.core.genreChips,
                                onGenreClick = callbacks.onGenreClick,
                                contentPad = state.contentPad,
                                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                            )
                        }
                    }
                    "newsletter_banner" -> if (showNewsletterBanner) {
                        item(key = "newsletter_banner") {
                            NewsletterBanner(
                                onClick = callbacks.onNewsletterClick,
                                onDismiss = callbacks.onDismissNewsletterBanner,
                            )
                        }
                    }
                }
            }

            // Non-blocking informational banner (implicit-offline fallback notice).
            val showStatusBanner = state.statusBanner != null
            if (showStatusBanner) {
                item(key = "status_banner") {
                    HomeStatusBannerRow(text = state.statusBanner, contentPad = state.contentPad)
                }
            }

            // Non-blocking notice when some home sections failed to load.
            val showPartialLoadBanner = state.online?.partialLoadError == true
            if (showPartialLoadBanner) {
                item(key = "partial_load_banner") {
                    HomeStatusBannerRow(
                        text = stringResource(Res.string.home_sections_load_failed),
                        onRetry = callbacks.onRetrySectionLoad,
                        contentPad = state.contentPad,
                    )
                }
            }

            // The hero-merge treatment (background gradient + zero top padding)
            // applies to the first section only when it directly follows the
            // hero — i.e. nothing above renders between the two. Derived from
            // the same admission booleans so the two can't drift apart.
            val firstSectionFollowsHero = state.featuredItem != null && state.core.homeHeroEnabled &&
                !showPresenceChips && !showStatsCard && !showGenreRail &&
                !showStatusBanner && !showPartialLoadBanner && !showNewsletterBanner

            // On compact-banner rows (Minimal), when a pre-section
            // card/banner renders between hero and the first section, the
            // first section takes the compact 8dp top pad
            // (instead of the section-to-section 16dp): card bottom (6dp) +
            // 8dp + the header's own 8dp top pad totals the same 22dp as the
            // hero's 16dp bottom inset + the card's 6dp top pad above it, so
            // the card sits in one consistent rhythm instead of a larger gap
            // below than above.
            val firstSectionFollowsPreSection = (showPresenceChips || showStatsCard || showGenreRail ||
                showStatusBanner || showPartialLoadBanner || showNewsletterBanner) &&
                compactBannerRhythm

            items(count = sections.size, key = { sections[it].id }, contentType = { "homeSection_${sections[it].type}" }) { index ->
                val section = sections[index]
                val isFirstAfterHero = index == 0 && firstSectionFollowsHero
                val rowsAnimations = LocalHomeRowChrome.current.rowsAnimations

                val entranceModifier = if (rowsAnimations) {
                    var hasBeenVisible by rememberSaveable { mutableStateOf(false) }
                    // The shared layout-info pass above (visibleSectionKeysState) —
                    // this item's one-shot latch reads its membership out of it
                    // instead of rescanning visibleItemsInfo per section. Once
                    // hasBeenVisible latches, the block leaves composition and the
                    // row stops tracking the visible-key set entirely.
                    if (!hasBeenVisible) {
                        val isCurrentlyVisible by remember(section.id) {
                            derivedStateOf { section.id in visibleSectionKeysState.value }
                        }
                        LaunchedEffect(isCurrentlyVisible) {
                            if (isCurrentlyVisible) hasBeenVisible = true
                        }
                    }

                    val sectionAnimationState = androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (hasBeenVisible) 1f else 0f,
                        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                        label = "sectionAnimation",
                    )
                    Modifier.graphicsLayer {
                        val anim = sectionAnimationState.value
                        alpha = anim
                        translationY = (1f - anim) * 16.dp.toPx()
                    }
                } else {
                    Modifier
                }

                val placementSpec = lazyItemPlacementSpec()
                val sectionModifier = Modifier
                    .animateItem(placementSpec = placementSpec)
                    .fillMaxWidth()
                    .then(
                        when {
                            // With the ambient backdrop on, sections stay transparent so the
                            // backdrop shows through between cards; the hero itself fades to
                            // transparent so no merge gradient is needed here.
                            state.core.homeBackdropEnabled -> Modifier
                            isFirstAfterHero -> heroTransitionModifier
                            else -> flatBackgroundModifier
                        }
                    )
                    .padding(
                        top = when {
                            isFirstAfterHero -> 0.dp
                            index == 0 && firstSectionFollowsPreSection -> 8.dp
                            else -> 16.dp
                        },
                    )
                    .then(entranceModifier)

                val seedItem = section.seedItem
                val sectionTitle = if (HomeRowModules[section.type].titleCarriesSeed && seedItem != null) {
                    stringResource(Res.string.home_because_you_watched, seedItem.name)
                } else {
                    section.title
                }

                // Long-press affordance only for user-configurable section
                // types; non-configurable rows (FAVORITES, PINNED, …) are
                // managed from their own surfaces and pass null.
                val sectionLongClick = remember(section.type, section.libraryId, callbacks) {
                    if (section.type.isConfigurable) {
                        { callbacks.onConfigureSection(section.type, section.libraryId) }
                    } else null
                }

                // "See All" pill for the poster rows: both the offline-mirrored
                // and the online branch render it, so the gate + click
                // lambda is built once above the chassis dispatch and handed to
                // whichever poster row runs. The hide-See-All chrome pref
                // drops the affordance entirely (the pill renders only when a
                // non-null lambda arrives).
                val hideSeeAll = LocalHomeRowChrome.current.hideSeeAll
                val seeAllClick = remember(callbacks, section.type, section.libraryId, section.collectionType, sectionTitle, hideSeeAll) {
                    if (sectionHasSeeAll(section.type) && !hideSeeAll) {
                        { callbacks.onSeeAllClick(section.type, section.libraryId, section.collectionType, sectionTitle) }
                    } else null
                }

                // The per-row spinner mirror, leaf-collected at row scope
                // (the `pendingSyncEntries` pattern): a single-row refresh's
                // spin-up/data/spin-down emissions invalidate only THIS
                // item's recompose scope, never the orchestrator above — and
                // the membership read is wrapped in a per-row derivedStateOf,
                // so only the row whose id entered/left the set recomposes
                // (see [HomeRefreshSpinnerState]).
                val spinners by renderInputs.refreshSpinners.collectAsStateWithLifecycle()
                val edgeRefreshing by remember(section.id) {
                    derivedStateOf { section.id in spinners.refreshingSectionIds }
                }

                // Edge-pull refresh wiring: online rows of the refreshable
                // types only ([isEdgeRefreshableSection] — the same gate the
                // refresher re-checks, so the gesture and the fetch cannot
                // disagree). Offline-derived and Seerr rows pass null and
                // render without the gesture.
                val edgeRefreshCtx = if (offlineContent == null && isEdgeRefreshableSection(section)) {
                    EdgeRefreshContext(
                        sectionId = section.id,
                        inProgress = edgeRefreshing,
                        onRefresh = { callbacks.onRefreshSection(section.id) },
                    )
                } else {
                    null
                }

                // Which row renders is the chassis dispatch's decision (see
                // homeRowChassis): the offline-mirror rule and the
                // wide-row source split live in one pure, pinned place, so
                // this `when` is exhaustive and decides nothing. Each branch
                // renders one row shape.
                //
                // Seerr-sourced custom discover rows bypass the chassis
                // entirely — they carry TMDB cards with request actions, not
                // server MediaItems. The plugin-sourced rows (PLUGIN_ROW)
                // bypass it the same way — a mixed list of resolved media
                // cards and fallback tiles neither poster arm can render.
                val armContext = HomeRowArmContext(
                    section = section,
                    title = sectionTitle,
                    modifier = sectionModifier,
                    onSectionLongClick = sectionLongClick,
                    onSeeAllClick = seeAllClick,
                    resumeSinks = resumeSinks,
                    focusRequester = rowFocusRequesters[index],
                    onRowFocused = { homeFocusRow = index },
                    currentOfflineById = currentOfflineById,
                    discoverSpacing = discoverSpacing,
                    seerrCardLoadingState = renderInputs.seerrCardLoadingState,
                    edgeRefresh = edgeRefreshCtx,
                )
                if (section.seerrItems.isNotEmpty()) {
                    HomeSectionSeerrRow(ctx = armContext, state = state, callbacks = callbacks, renderInputs = renderInputs)
                } else if (section.jellyPlayRowEntries.isNotEmpty()) {
                    HomeSectionJellyPlayRow(ctx = armContext, state = state, callbacks = callbacks, renderInputs = renderInputs)
                } else when (homeRowChassis(section, offlineContent != null)) {
                    is HomeRowChassis.OfflinePoster -> HomeSectionOfflinePosterRow(ctx = armContext, state = state, callbacks = callbacks, renderInputs = renderInputs)
                    is HomeRowChassis.OfflineWide -> HomeSectionOfflineWideRow(ctx = armContext, state = state, callbacks = callbacks, renderInputs = renderInputs)
                    is HomeRowChassis.OnlineWide -> HomeSectionOnlineWideRow(ctx = armContext, state = state, callbacks = callbacks, renderInputs = renderInputs)
                    is HomeRowChassis.OnlinePoster -> HomeSectionOnlinePosterRow(ctx = armContext, state = state, callbacks = callbacks, renderInputs = renderInputs)
                    is HomeRowChassis.OnlineTiles -> HomeSectionOnlineTilesRow(ctx = armContext, state = state, callbacks = callbacks, renderInputs = renderInputs)
                }
            }

            if (state.core.discoverEnabled && state.allDiscoverItems.isNotEmpty()) {
                item(key = "seerr_discover_header") {
                    HomeRowTitle(
                        title = stringResource(Res.string.home_discover),
                        contentPad = state.contentPad,
                        modifier = headerModifier,
                        standalone = true,
                    )
                }

                items(
                    count = state.discoverRows.size,
                    // Row content is positional (a reroll reorders items within
                    // the rows), so the key is the stable slot index — keying
                    // on the row's first item id re-keyed EVERY row the moment
                    // a roll reordered its items, forcing a full re-layout
                    // mid-repaint.
                    key = { rowIndex -> "seerr_row_$rowIndex" },
                    contentType = { "seerrRow" },
                ) { rowIndex ->
                    DiscoverRowSlot(
                        items = state.discoverRows[rowIndex],
                        targetSize = discoverPattern[rowIndex % discoverPattern.size],
                        rowWidth = discoverRowWidth,
                        args = discoverSlotArgs,
                        sharedElementScope = "discover_$rowIndex",
                    )
                }
            }

            // ── Direct *arr "Recently Grabbed / Coming Soon" calendar row ──
            // Reuses SeerrMediaCard (TMDB-keyed) so no new card UI is needed.
            // Empty (and thus hidden) when no *arr is configured or the
            // calendar window is empty.
            if (state.core.recentlyGrabbed.isNotEmpty()) {
                item(key = "arr_recently_grabbed_header") {
                    HomeRowTitle(
                        title = stringResource(Res.string.home_coming_soon),
                        contentPad = state.contentPad,
                        modifier = headerModifier,
                        standalone = true,
                    )
                }
                item(key = "arr_recently_grabbed_row") {
                    DiscoverRowSlot(
                        items = state.core.recentlyGrabbed,
                        targetSize = discoverPattern[0],
                        rowWidth = discoverRowWidth,
                        args = discoverSlotArgs,
                        sharedElementScope = "grabbed",
                    )
                }
            }

            // While offline (offlineContent != null — every rendered section is
            // offline-derived then), the offline library IS the section list
            // above, so the inline Downloaded row would duplicate every title.
            if (dedupedOfflineLibrary.isNotEmpty() && offlineContent == null) {
                item(key = "downloaded_row") {
                    // DownloadedSection renders its own "Downloaded" header, so we
                    // intentionally don't emit a separate header item here.
                    DownloadedSection(
                        offlineLibrary = dedupedOfflineLibrary,
                        onOfflineLibraryClick = callbacks.onOfflineLibraryClick,
                        contentPad = state.contentPad,
                        backgroundColorState = state.backgroundColorState,
                    )
                }
            }
        }
        } // end CompositionLocalProvider(LocalScrollIdle)
        }
    }
    }

    val askItem = askContinueItem
    if (askItem != null) {
        HomeAskContinueDialog(
            item = askItem,
            onDismissRequest = { askContinueItem = null },
            onPlay = {
                // The remember-choice pref: persist the picked action as the
                // new click behavior so the dialog stops re-asking.
                callbacks.onRememberAskContinueChoice?.invoke(
                    com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior.PLAY,
                )
                askContinueItem = null
                renderInputs.mediaOnPlayClick(askItem)
            },
            onDetails = {
                callbacks.onRememberAskContinueChoice?.invoke(
                    com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior.DETAILS,
                )
                askContinueItem = null
                renderInputs.mediaOnItemClick(askItem)
            },
        )
    }
}

/**
 * Active Streams pill leaf: the plugin live-sessions count pill;
 * tap opens the session list dialog (user · device · title · progress).
 * Renders nothing while the endpoint is unavailable or nobody is playing.
 */
@Composable
private fun HomeActiveStreamsLeaf(
    activeStreams: StateFlow<List<com.raulshma.jellyplay.core.model.LiveSession>>,
    onOpenItem: (String) -> Unit,
    contentPad: Dp,
    modifier: Modifier = Modifier,
) {
    val sessions by activeStreams.collectAsStateWithLifecycle()
    if (sessions.isEmpty()) return
    var dialogOpen by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .padding(horizontal = contentPad)
            .clip(ShapeCache.smooth16)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable { dialogOpen = true }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(
            Tabler.Outline.PlayerPlay,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = stringResource(Res.string.home_active_streams_title, sessions.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    if (dialogOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dialogOpen = false },
            title = { Text(stringResource(Res.string.home_active_streams_title, sessions.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sessions.forEach { session ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = session.itemId != null) {
                                    dialogOpen = false
                                    session.itemId?.let(onOpenItem)
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    Res.string.home_active_stream_line,
                                    session.userName.orEmpty(),
                                    session.itemName.orEmpty(),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val detail = listOfNotNull(
                                session.deviceName?.takeIf { it.isNotBlank() },
                                session.progressPercent?.let { "$it%" },
                                session.playMethod,
                                session.remoteEndPoint,
                            ).joinToString(" · ")
                            if (detail.isNotBlank()) {
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { dialogOpen = false }) {
                    Text(stringResource(Res.string.home_active_streams_close))
                }
            },
        )
    }
}

/** Leaf collector for presence chips so per-tick updates never recompose [HomeContentList]. */
@Composable
private fun HomePresenceChipLeaf(
    presenceChips: StateFlow<List<HomePresenceChip>>,
    onChipClick: (HomePresenceChip) -> Unit,
    onJoinClick: (HomePresenceChip) -> Unit,
    onDismiss: (HomePresenceChip) -> Unit,
    contentPad: Dp,
    isPhone: Boolean,
    modifier: Modifier = Modifier,
) {
    val chips by presenceChips.collectAsStateWithLifecycle()
    if (chips.isNotEmpty()) {
        HomePresenceChipRow(
            chips = chips,
            onChipClick = onChipClick,
            onJoinClick = onJoinClick,
            onDismiss = onDismiss,
            contentPad = contentPad,
            isPhone = isPhone,
            modifier = modifier,
        )
    }
}

/** Per-item locals every chassis arm renders with — see the dispatch in [HomeContentList]. */
private data class HomeRowArmContext(
    val section: HomeSection,
    val title: String,
    val modifier: Modifier,
    val onSectionLongClick: (() -> Unit)?,
    val onSeeAllClick: (() -> Unit)?,
    val resumeSinks: ResumeRowSinks,
    val focusRequester: FocusRequester,
    val onRowFocused: () -> Unit,
    val currentOfflineById: Map<String, OfflineMediaItem>,
    val discoverSpacing: Dp,
    val seerrCardLoadingState: SeerrCardLoadingState,
    /** Edge-pull refresh wiring; null on every row the gesture is off for. */
    val edgeRefresh: EdgeRefreshContext?,
)

/**
 * The edge-pull refresh wiring for one online row: the section id the
 * callback targets, whether that row's refetch is in flight (the edge
 * spinner), and the release callback. Built once per item in
 * [HomeContentList] — null on every row the gesture is disabled for
 * ([isEdgeRefreshableSection] excludes the type; the offline feed and Seerr
 * rows exclude themselves upstream).
 */
internal data class EdgeRefreshContext(
    val sectionId: String,
    val inProgress: Boolean,
    val onRefresh: () -> Unit,
)

/** Seerr-sourced custom discover row (TMDB cards with request actions) — bypasses the row chassis entirely. */
@Composable
private fun HomeSectionSeerrRow(
    ctx: HomeRowArmContext,
    state: HomeContentState,
    callbacks: HomeContentCallbacks,
    renderInputs: HomeRenderInputs,
) {
    Column(modifier = ctx.modifier) {
        HomeRowTitle(
            title = ctx.title,
            contentPad = state.contentPad,
            onLongClick = ctx.onSectionLongClick,
        )
        SeerrDiscoverRow(
            items = ctx.section.seerrItems,
            itemWidth = 120.dp,
            rowHorizontalPadding = state.contentPad,
            spacing = ctx.discoverSpacing,
            backgroundColorState = state.backgroundColorState,
            homeBackdropEnabled = state.core.homeBackdropEnabled,
            clippingEnabled = state.core.experimentalCardClippingEnabled,
            seerrCardLoadingState = ctx.seerrCardLoadingState,
            seerrPrefetch = renderInputs.seerrPrefetch,
            onSeerrItemClick = callbacks.onSeerrItemClick,
            onSeerrRequest = callbacks.onSeerrRequest,
            sharedElementScope = "section_${ctx.section.id}",
        )
    }
}

/**
 * Plugin-sourced row (PLUGIN_ROW — the companion plugin's seasonal row):
 * resolved entries as native poster cards, unmatched entries as compact
 * fallback tiles, dispatched here — ahead of the row chassis — for the same
 * reason the Seerr arm is: no chassis arm can render the mixed list. Clicks
 * ride the standard poster-row policy (plugin rows are not resume sections —
 * [posterRowClick] falls through to the plain click) and the row is
 * edge-refreshable like the other single-row types.
 */
@Composable
private fun HomeSectionJellyPlayRow(
    ctx: HomeRowArmContext,
    state: HomeContentState,
    callbacks: HomeContentCallbacks,
    renderInputs: HomeRenderInputs,
) {
    val rowItemClick: (MediaItem) -> Unit = remember(
        ctx.section.type, state.core.continueWatchingClickBehavior, renderInputs.mediaOnItemClick,
    ) {
        posterRowClick(
            sectionType = ctx.section.type,
            behavior = state.core.continueWatchingClickBehavior,
            toMediaItem = { it },
            sinks = ctx.resumeSinks,
            onPlainClick = renderInputs.mediaOnItemClick,
        )
    }
    JellyPlayHomeRow(
        sectionId = ctx.section.id,
        title = ctx.title,
        entries = ctx.section.jellyPlayRowEntries,
        // Artwork-backed lambdas are remembered ONCE per arm off the bundle's
        // resolver — never per item — so the rows' `(MediaItem) -> String`
        // params keep stable identities and the rows stay skippable.
        imageUrlBuilder = rememberHomePosterUrl(renderInputs.artwork),
        fallbackImageUrlBuilder = renderInputs.fallbackImageUrlBuilder,
        onItemClick = rowItemClick,
        onPlayClick = renderInputs.mediaOnPlayClick,
        modifier = ctx.modifier,
        focusRequester = ctx.focusRequester,
        onRowFocused = ctx.onRowFocused,
        clippingEnabled = state.core.experimentalCardClippingEnabled,
        onSectionLongClick = ctx.onSectionLongClick,
        onFocusedItemChange = callbacks.onFocusedMediaItem,
        edgeRefresh = ctx.edgeRefresh,
    )
}

/**
 * The My Media tiles row over the server feed — the chassis's
 * [HomeRowChassis.OnlineTiles] arm. The section's items are the assembler's
 * FOLDER-typed library tiles; a tile tap routes into the library screen
 * through the existing "See All" carrier ([HomeContentCallbacks.onSeeAllClick],
 * the one wired `Route.LibrarySection` construction — id + name, the dock
 * drawer's identity fields), and the tile long-press opens the inline
 * section-config sheet scoped to that library ([onConfigureSection], the
 * rows' existing long-press pattern — the same affordance the section title
 * carries, per-library here). No offline arm: the offline mirror drops the
 * row (library art is a server artifact).
 */
@Composable
private fun HomeSectionOnlineTilesRow(
    ctx: HomeRowArmContext,
    state: HomeContentState,
    callbacks: HomeContentCallbacks,
    renderInputs: HomeRenderInputs,
) {
    val section = ctx.section
    val tileClick: (MediaItem) -> Unit = remember(callbacks, section.type) {
        { tile -> callbacks.onSeeAllClick(section.type, tile.id, null, tile.name) }
    }
    val tileLongClick: (MediaItem) -> Unit = remember(callbacks, section.type) {
        { tile -> callbacks.onConfigureSection(section.type, tile.id) }
    }
    val discoverSpacingForTiles = LocalAdaptiveInfo.current.itemSpacing(LocalTvMode.current)
    // The `home_my_media_columns` pref: 0 keeps the chassis width; 1-6 size
    // the tiles so exactly that many fit the row width (the same formula the
    // discover rows use — N cards + their gaps fill the width). Values below
    // 2 collapse to the chassis width (a single full-width library tile is
    // not a useful render). The row width is computed here (the arm runs
    // outside the list scope's shared dimensions).
    val tilesWidthOverride = if (state.core.myMediaColumns in 2..6) {
        val screenWidth = with(LocalDensity.current) {
            androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp()
        }
        discoverItemWidth(screenWidth - state.contentPad * 2, discoverSpacingForTiles, state.core.myMediaColumns)
    } else {
        null
    }
    HomeLibraryTilesRow(
        title = ctx.title,
        items = section.items,
        imageUrlFor = rememberHomePosterUrl(renderInputs.artwork),
        onTileClick = tileClick,
        modifier = ctx.modifier,
        focusRequester = ctx.focusRequester,
        onRowFocused = ctx.onRowFocused,
        clippingEnabled = state.core.experimentalCardClippingEnabled,
        onTileLongClick = tileLongClick,
        onSectionLongClick = ctx.onSectionLongClick,
        onFocusedItemChange = callbacks.onFocusedMediaItem,
        tileWidthOverride = tilesWidthOverride,
    )
}

/** Offline-derived poster row: offline originals re-resolved by id, resume-row policy for Continue Reading. */
@Composable
private fun HomeSectionOfflinePosterRow(
    ctx: HomeRowArmContext,
    state: HomeContentState,
    callbacks: HomeContentCallbacks,
    renderInputs: HomeRenderInputs,
) {
    val section = ctx.section
    val sectionTitle = ctx.title
    val sectionModifier = ctx.modifier
    val sectionLongClick = ctx.onSectionLongClick
    val seeAllClick = ctx.onSeeAllClick
    // Offline-derived section (see buildOfflineHomeSections):
    // re-resolve the offline originals by id (shared lookup
    // above) so the cards render local artwork; clicks go to
    // the unified detail tree like any online item. The
    // mirrored Continue Reading row instead rides the
    // resume-row click policy (Details / Play / Ask) like
    // its online counterpart.
    val byId = ctx.currentOfflineById
    val offlineItems = remember(section, byId) { offlineSectionItems(section, byId) }
    // Percent fallback for books the TOC decode missed,
    // pre-lifted once per items change so the per-card
    // lookup below stays a map read — the toMediaItem
    // lift runs ≤20 times per items change, not per card
    // per recomposition.
    val bookFallbackFractions = if (section.type == HomeSectionType.CONTINUE_READING) {
        remember(offlineItems) {
            offlineItems.associate { it.id to it.toMediaItem().bookProgressFraction() }
        }
    } else {
        emptyMap()
    }
    // Continue Reading rides the resume-row click policy
    // (Details / Play / Ask); every other offline poster
    // row opens details by id — the selection lives in
    // posterRowClick so the online poster row cannot
    // drift from it.
    val rowItemClick: (OfflineMediaItem) -> Unit = remember(
        section.type, state.core.continueWatchingClickBehavior, callbacks,
    ) {
        posterRowClick(
            sectionType = section.type,
            behavior = state.core.continueWatchingClickBehavior,
            toMediaItem = { it.toMediaItem() },
            sinks = ctx.resumeSinks,
            onPlainClick = { item -> callbacks.onItemClick(item.id) },
        )
    }
    OfflineHomeMediaRow(
        sectionId = ctx.section.id,
        title = sectionTitle,
        items = offlineItems,
        onItemClick = rowItemClick,
        modifier = sectionModifier,
        focusRequester = ctx.focusRequester,
        onRowFocused = ctx.onRowFocused,
        clippingEnabled = state.core.experimentalCardClippingEnabled,
        // Mirrored rows keep their online counterparts'
        // long-press configure affordance (configurable types
        // only — same gate as the online branch).
        onSectionLongClick = sectionLongClick,
        // Mirrored RECENTLY_ADDED / LATEST_MEDIA rows keep the
        // online "See All" pill and play overlay.
        onSeeAllClick = seeAllClick,
        onPlayClick = remember(renderInputs.mediaOnPlayClick) {
            { item -> renderInputs.mediaOnPlayClick(item.toMediaItem()) }
        },
        onFocusedItemChange = callbacks.onFocusedMediaItem,
        // Book reading bars: the TOC-cache decodes picked
        // by render source at the HomeContentState build
        // (online: refresher; offline: the offline gate),
        // percent fallback for items the cache misses.
        progressFractionFor = if (section.type == HomeSectionType.CONTINUE_READING) {
            remember(state.bookProgressFractions, bookFallbackFractions) {
                bookProgressFractionFor(
                    fractions = state.bookProgressFractions,
                    idOf = { it.id },
                    fallback = { bookFallbackFractions[it.id] },
                )
            }
        } else {
            null
        },
    )
}

/** Offline-derived Continue Watching / Next Up wide row, re-resolved to offline originals by id. */
@Composable
private fun HomeSectionOfflineWideRow(
    ctx: HomeRowArmContext,
    state: HomeContentState,
    callbacks: HomeContentCallbacks,
    renderInputs: HomeRenderInputs,
) {
    val section = ctx.section
    val sectionTitle = ctx.title
    val sectionModifier = ctx.modifier
    val sectionLongClick = ctx.onSectionLongClick
    // Offline-derived Continue Watching / Next Up (see
    // buildOfflineHomeSections): same wide-card row and the
    // same Resume-vs-Details click behavior as the online
    // home, but re-resolved to the offline originals by id
    // (shared lookup above) so cards render local artwork.
    // Every sink — Details, PLAY, the ASK dialog — rides
    // the same unified funnels as online: MediaDetail and
    // the player resolve downloaded items themselves, so no
    // offline-specific routing exists.
    val byId = ctx.currentOfflineById
    val offlineItems = remember(section, byId) { offlineSectionItems(section, byId) }
    val rowItemClick: (OfflineMediaItem) -> Unit = remember(
        section.type, state.core.continueWatchingClickBehavior, callbacks,
    ) {
        resumeRowClick(
            sectionType = section.type,
            behavior = state.core.continueWatchingClickBehavior,
            toMediaItem = { it.toMediaItem() },
            sinks = ctx.resumeSinks,
        )
    }
    ContinueWatchingRow(
        sectionId = ctx.section.id,
        title = sectionTitle,
        items = offlineItems,
        toMediaItem = { it.toMediaItem() },
        imageUrl = { it.posterPath.orEmpty() },
        backdropUrl = { it.backdropPath.orEmpty() },
        key = { it.id },
        onItemClick = rowItemClick,
        onPlayClick = remember(renderInputs.mediaOnPlayClick) {
            { item -> renderInputs.mediaOnPlayClick(item.toMediaItem()) }
        },
        modifier = sectionModifier,
        focusRequester = ctx.focusRequester,
        onRowFocused = ctx.onRowFocused,
        clippingEnabled = state.core.experimentalCardClippingEnabled,
        onSectionLongClick = sectionLongClick,
        onFocusedItemChange = callbacks.onFocusedMediaItem,
    )
}

/** Online Continue Watching / Next Up wide row over the server feed. */
@Composable
private fun HomeSectionOnlineWideRow(
    ctx: HomeRowArmContext,
    state: HomeContentState,
    callbacks: HomeContentCallbacks,
    renderInputs: HomeRenderInputs,
) {
    val section = ctx.section
    val sectionTitle = ctx.title
    val sectionModifier = ctx.modifier
    val sectionLongClick = ctx.onSectionLongClick
    val rowItemClick: (MediaItem) -> Unit = remember(
        section.type, state.core.continueWatchingClickBehavior, renderInputs.mediaOnItemClick, renderInputs.mediaOnPlayClick,
    ) {
        resumeRowClick(
            sectionType = section.type,
            behavior = state.core.continueWatchingClickBehavior,
            toMediaItem = { it },
            sinks = ctx.resumeSinks,
        )
    }
    ContinueWatchingRow(
        sectionId = ctx.section.id,
        title = sectionTitle,
        items = section.items,
        toMediaItem = { it },
        imageUrl = rememberHomePosterUrl(renderInputs.artwork),
        backdropUrl = rememberHomeBackdropUrl(renderInputs.artwork),
        onItemClick = rowItemClick,
        onPlayClick = renderInputs.mediaOnPlayClick,
        modifier = sectionModifier,
        focusRequester = ctx.focusRequester,
        onRowFocused = ctx.onRowFocused,
        clippingEnabled = state.core.experimentalCardClippingEnabled,
        onSectionLongClick = sectionLongClick,
        onFocusedItemChange = callbacks.onFocusedMediaItem,
        edgeRefresh = ctx.edgeRefresh,
    )
}

/** Online poster row (Latest / Continue Reading / custom discover) over the server feed. */
@Composable
private fun HomeSectionOnlinePosterRow(
    ctx: HomeRowArmContext,
    state: HomeContentState,
    callbacks: HomeContentCallbacks,
    renderInputs: HomeRenderInputs,
) {
    val section = ctx.section
    val sectionTitle = ctx.title
    val sectionModifier = ctx.modifier
    val sectionLongClick = ctx.onSectionLongClick
    val seeAllClick = ctx.onSeeAllClick
    // Continue Reading rides the resume-row click policy
    // (Details / Play / Ask — the same pref as Continue
    // Watching; PLAY funnels to the reader through the
    // play fork's BOOK branch). Every other poster row
    // opens details — the selection lives in posterRowClick
    // so the offline poster row cannot drift from it.
    // (Same remember-key shape as the offline poster
    // branch: whole-bundle keys are stable.)
    val rowItemClick: (MediaItem) -> Unit = remember(
        section.type, state.core.continueWatchingClickBehavior, renderInputs.mediaOnItemClick,
    ) {
        posterRowClick(
            sectionType = section.type,
            behavior = state.core.continueWatchingClickBehavior,
            toMediaItem = { it },
            sinks = ctx.resumeSinks,
            onPlainClick = renderInputs.mediaOnItemClick,
        )
    }
    // The dice-roll in-flight mirror, leaf-collected at row scope (the
    // `pendingSyncEntries` pattern — see the content list's edge-pull
    // note): the membership read is wrapped in a per-row derivedStateOf,
    // so only the rolling row's arm recomposes when a roll spins up or
    // down — never the content list above it.
    val spinners by renderInputs.refreshSpinners.collectAsStateWithLifecycle()
    // Dice affordance: RANDOM-sorted custom discover rows only
    // (the descriptor resolves the row id back out of the
    // `discover_<rowId>` section id). Resolved once here so
    // the click, the tumble flag and the label key the SAME id.
    val diceRowId: String? = if (section.type == HomeSectionType.DISCOVER) {
        remember(section.id, state.randomDiscoverRowIds) {
            HomeSectionType.DISCOVER.descriptor.instanceIdFor(section.id)
                ?.takeIf { it in state.randomDiscoverRowIds }
        }
    } else null
    val rollDiscoverRow = remember(callbacks) { callbacks.onRollDiscoverRow }
    val diceRowAccessibilityLabel = if (diceRowId != null) {
        stringResource(Res.string.home_discover_reroll)
    } else null
    // The tumble flag, read off the derived state (keyed on diceRowId — the
    // closure captures it): recomposes this arm only when the row's
    // membership in the rolling set flips.
    val rollInProgress by remember(diceRowId) {
        derivedStateOf { diceRowId != null && diceRowId in spinners.rollingDiscoverRowIds }
    }
    HomeMediaRow(
        sectionId = ctx.section.id,
        title = sectionTitle,
        items = section.items,
        imageUrlBuilder = rememberHomePosterUrl(renderInputs.artwork),
        fallbackImageUrlBuilder = renderInputs.fallbackImageUrlBuilder,
        onItemClick = rowItemClick,
        onPlayClick = renderInputs.mediaOnPlayClick,
        modifier = sectionModifier,
        photoFolderChildUrlsFor = callbacks.photoFolderChildUrlsFor,
        focusRequester = ctx.focusRequester,
        onRowFocused = ctx.onRowFocused,
        clippingEnabled = state.core.experimentalCardClippingEnabled,
        showEpisodeSeriesBadge = section.type == HomeSectionType.LATEST_MEDIA,
        // NEW badges: the `home_new_badge_sections` gate (default the arrival
        // trio — the Upcoming row's items are also library arrivals, episodes
        // added for airing shows).
        showNewBadges = section.type in state.core.newBadgeSections,
        homeLastVisitEpochMs = state.core.homeLastVisitEpochMs,
        homeNewBadgeCutoffEpochMs = state.core.newBadgeCutoffEpochMs,
        // Unwatched header counters: the pref ANDed with the badge-capable
        // rows — the same rows whose fetch projects play state, so the count
        // is derivable from the loaded items with no new server queries.
        showUnwatchedCounters = state.core.rowUnwatchedCounters && section.type in state.core.newBadgeSections,
        // The air-date chip rides the Upcoming row's cards — its items
        // are unaired episodes, the premiere date being the point of the row.
        showAirDateChips = section.type == HomeSectionType.UPCOMING,
        onSectionLongClick = sectionLongClick,
        onSeeAllClick = seeAllClick,
        onRollClick = if (diceRowId != null) {
            { rollDiscoverRow(diceRowId) }
        } else null,
        rollInProgress = rollInProgress,
        rollAccessibilityLabel = diceRowAccessibilityLabel,
        onFocusedItemChange = callbacks.onFocusedMediaItem,
        // Book progress bars: exact page fractions from the
        // refresher's TOC-cache decodes, percent fallback for
        // items the cache doesn't know (see bookProgressFraction).
        progressFractionFor = if (section.type == HomeSectionType.CONTINUE_READING) {
            remember(state.bookProgressFractions) {
                bookProgressFractionFor(
                    fractions = state.bookProgressFractions,
                    idOf = { it.id },
                    fallback = { it.bookProgressFraction() },
                )
            }
        } else {
            null
        },
        // Item-level series-poster resolver (series id + image tag),
        // remembered once off the bundle's [ArtworkUrls] (the callbacks
        // bundle's former seriesPosterUrl lambda); the backdrop leg stays
        // id-level (the model carries no series backdrop tag) — the raw read
        // off [HomeRenderInputs.onlineBackdropResolver], passed as-is (the
        // bundle already stabilizes its identity).
        seriesPosterResolver = rememberHomeSeriesPosterUrl(renderInputs.artwork),
        seriesBackdropResolver = renderInputs.onlineBackdropResolver,
        edgeRefresh = ctx.edgeRefresh,
    )
}

/** The continue-watching "Resume vs Details" ask dialog for a partially-watched item. */
@Composable
private fun HomeAskContinueDialog(
    item: MediaItem,
    onDismissRequest: () -> Unit,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = { Icon(Tabler.Outline.PlayerPlay, contentDescription = null) },
        title = { Text(item.name) },
        text = { Text(stringResource(Res.string.home_resume_or_details)) },
        confirmButton = {
            TextButton(onClick = onPlay) { Text(stringResource(Res.string.home_resume)) }
        },
        dismissButton = {
            TextButton(onClick = onDetails) { Text(stringResource(Res.string.home_details)) }
        },
    )
}

/**
 * The content list's ONE non-blocking notice row, shared by the
 * implicit-offline banner and the partial-load banner.
 * [onRetry] optional: the partial-load variant carries a Retry button.
 */
@Composable
private fun HomeStatusBannerRow(
    text: String,
    contentPad: Dp,
    onRetry: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = contentPad, vertical = 4.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Tabler.Outline.AlertCircle,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = if (onRetry != null) Modifier.weight(1f) else Modifier,
        )
        if (onRetry != null) {
            TextButton(onClick = onRetry) {
                Text(stringResource(Res.string.home_retry))
            }
        }
    }
}

/**
 * The row arms' artwork-backed lambdas, remembered ONCE per arm off the
 * bundle's [ArtworkUrls] resolver — never per item — so the rows'
 * `(MediaItem) -> String` params keep stable identities and the rows stay
 * skippable. One helper per slot (poster, backdrop, series poster); a
 * hand-rolled `remember(artwork) { … }` at a call site is the duplication
 * this trio retires.
 */
@Composable
private fun rememberHomePosterUrl(artwork: ArtworkUrls): (MediaItem) -> String =
    remember(artwork) { { item: MediaItem -> artwork.poster(item) } }

/**
 * Server-side backdrop width for the wide-card rows: shared via
 * [ImageUrlProvider.WIDE_CARD_BACKDROP_WIDTH] (960 px) with `DetailBackdrop`'s
 * placeholder-key handoff so the URL matches Coil's memory cache on tap.
 */
@Composable
private fun rememberHomeBackdropUrl(artwork: ArtworkUrls): (MediaItem) -> String =
    remember(artwork) {
        { item: MediaItem ->
            artwork.backdrop(item, maxWidth = ImageUrlProvider.WIDE_CARD_BACKDROP_WIDTH)
        }
    }

@Composable
private fun rememberHomeSeriesPosterUrl(artwork: ArtworkUrls): (MediaItem) -> String =
    remember(artwork) { { item: MediaItem -> artwork.seriesPoster(item) } }

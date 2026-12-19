package com.raulshma.jellyplay.feature.search

import com.raulshma.jellyplay.core.ui.components.posterSharedElementKey
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DockedSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.DeferredRefreshEffect
import com.raulshma.jellyplay.core.ui.components.JellyPlayBackHandler
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.ui.components.PagedAppendRung
import com.raulshma.jellyplay.core.ui.components.PagedRefreshPhase
import com.raulshma.jellyplay.core.ui.components.pagedAppendRung
import com.raulshma.jellyplay.core.ui.components.rememberPagedCollectionStatus
import com.raulshma.jellyplay.core.ui.components.toPagedRefreshPhase
import com.raulshma.jellyplay.core.model.progressFraction
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.LibraryFilterDimension
import com.raulshma.jellyplay.core.model.MediaQuickActionScope
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlayedStatus
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.ui.model.mediaTypeDisplayName
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.data.repository.SearchHistoryItem
import com.raulshma.jellyplay.core.ui.components.AppendErrorFooter
import com.raulshma.jellyplay.core.ui.components.ActiveFiltersBar
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.ExpressiveToolbarIconButton
import com.raulshma.jellyplay.core.ui.components.GlassFilterChip
import com.raulshma.jellyplay.core.ui.components.LocalMediaQuickActionController
import com.raulshma.jellyplay.core.ui.components.PosterCard
import com.raulshma.jellyplay.core.ui.components.QuickActionAdapter
import com.raulshma.jellyplay.core.ui.components.QuickActionIntakeHost
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.rememberQuickActionIntake
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrMediaCard
import com.raulshma.jellyplay.core.model.seerr.CollectionRequestSlot
import com.raulshma.jellyplay.core.model.seerr.buildPosterUrl
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrCollectionRequestSheet
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrRequestDialog
import com.raulshma.jellyplay.core.ui.components.seerr.rememberSeerrCardLoadingState
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.adaptive.*
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.RequestOrRestoreFocus
import com.raulshma.jellyplay.core.ui.tv.TvFocusableGrid
import com.raulshma.jellyplay.core.ui.tv.TvFocusableItemRow
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import com.raulshma.jellyplay.core.ui.util.safeItemKey
import com.raulshma.jellyplay.feature.search.components.SearchFilterSheet
import com.raulshma.jellyplay.feature.search.components.SearchSortSheet
import com.raulshma.jellyplay.feature.search.components.SearchStatusSheet
import com.raulshma.jellyplay.feature.search.components.playedStatusLabel
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.chipContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.flow.StateFlow
import com.raulshma.jellyplay.feature.search.generated.resources.Res
import com.raulshma.jellyplay.feature.search.generated.resources.search_action_cancel
import com.raulshma.jellyplay.feature.search.generated.resources.search_action_clear
import com.raulshma.jellyplay.feature.search.generated.resources.search_action_filters
import com.raulshma.jellyplay.feature.search.generated.resources.search_clear_all
import com.raulshma.jellyplay.feature.search.generated.resources.search_clear_history_confirm
import com.raulshma.jellyplay.feature.search.generated.resources.search_clear_search
import com.raulshma.jellyplay.feature.search.generated.resources.search_clear_search_history
import com.raulshma.jellyplay.feature.search.generated.resources.search_did_you_mean
import com.raulshma.jellyplay.feature.search.generated.resources.search_failed
import com.raulshma.jellyplay.feature.search.generated.resources.search_failed_to_load_more
import com.raulshma.jellyplay.feature.search.generated.resources.search_filter_status
import com.raulshma.jellyplay.feature.search.generated.resources.search_no_results_found
import com.raulshma.jellyplay.feature.search.generated.resources.search_on_device
import com.raulshma.jellyplay.feature.search.generated.resources.search_placeholder
import com.raulshma.jellyplay.feature.search.generated.resources.search_recent_searches
import com.raulshma.jellyplay.feature.search.generated.resources.search_remove
import com.raulshma.jellyplay.feature.search.generated.resources.search_request_via_seerr
import com.raulshma.jellyplay.feature.search.generated.resources.search_seerr_collection_quota_stopped
import com.raulshma.jellyplay.feature.search.generated.resources.search_seerr_collection_requested
import com.raulshma.jellyplay.feature.search.generated.resources.search_seerr_collections
import com.raulshma.jellyplay.feature.search.generated.resources.search_seerr_only
import com.raulshma.jellyplay.feature.search.generated.resources.search_retry
import com.raulshma.jellyplay.feature.search.generated.resources.search_result_count
import com.raulshma.jellyplay.feature.search.generated.resources.search_search_your_library
import com.raulshma.jellyplay.feature.search.generated.resources.search_search_your_library_desc
import com.raulshma.jellyplay.feature.search.generated.resources.search_seerr_search_failed
import com.raulshma.jellyplay.feature.search.generated.resources.search_suggestions
import com.raulshma.jellyplay.feature.search.generated.resources.search_title
import com.raulshma.jellyplay.feature.search.generated.resources.search_try_adjusting_filters
import com.raulshma.jellyplay.feature.search.generated.resources.search_voice_prompt
import com.raulshma.jellyplay.feature.search.generated.resources.search_voice_search

/**
 * This screen's active-filter bar vocabulary: which dimensions render as
 * dismiss tags, and in which order — media types → genres → years → tags →
 * min rating → status; library passes its own list. The shared
 * [ActiveFiltersBar] renders whatever it is given, so per-screen subsets stay
 * explicit.
 */
private val searchActiveFilterDimensions = listOf(
    LibraryFilterDimension.MEDIA_TYPES,
    LibraryFilterDimension.GENRES,
    LibraryFilterDimension.YEARS,
    LibraryFilterDimension.TAGS,
    LibraryFilterDimension.MIN_RATING,
    LibraryFilterDimension.PLAYED_STATUS,
)

/**
 * Which composition-held auxiliary overlay the Search screen has open, if any:
 * the Sort / Status single-select sheets and the clear-history confirm. ONE
 * nullable slot behind the former three parallel `remember` booleans
 * (`openSortSheet` / `openStatusSheet` / `showClearHistoryDialog`) — the
 * StateManagementConventions "one of N" encoding, so opening one structurally
 * replaces any other (the modal overlays could never actually coexist — each
 * blocks the controls that raise the others — the booleans just allowed the
 * combination to be represented). Newest show() wins.
 *
 * Cross-owner relationship (deliberately loose, preserved verbatim): the
 * multi-dimension filter sheet is NOT in this slot — it stays VM-owned
 * ([SearchViewModel.showFilters], out of this consolidation's scope) — and
 * neither owner closes the other. A slot overlay can still open ON TOP of the
 * VM-owned filter sheet (the always-visible chips stay reachable while it is
 * up); the slot's render block sits after the filter sheet's, so the slot
 * overlay's window stacks above it — the same newest-window-wins order the
 * old separate `if`s produced.
 *
 * Back: slot overlays are deliberately NOT rungs of the screen's back ladder
 * (`isSearchFocused → queryHasText → hasActiveFilters`) — they never were.
 * Each overlay dismisses itself through its own window-level back handling
 * ([TvSafeSheet]'s Dialog `dismissOnBackPress` / ModalBottomSheet, and
 * [ConfirmDialog]'s `dismissOnBackPress` routed through its guarded
 * `onDismiss`), which takes the press before the screen handler sees it. The
 * ladder's semantics are preserved exactly, and the slot must not be added
 * to it.
 */
internal enum class SearchSheet { Sort, Status, ClearHistory }

/**
 * @param pendingSearchQuery the shell's prefill channel: a non-null value
 *   fires one search, then [onConsumeSearchQuery] must clear it — the armed
 *   value survives until consumed, so it never re-triggers on its own.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SearchScreen(
    pendingSearchQuery: StateFlow<String?>,
    onConsumeSearchQuery: () -> Unit,
    onItemClick: (itemId: String, mediaType: com.raulshma.jellyplay.core.model.MediaType, parentId: String?, itemName: String) -> Unit,
    onNavigate: (Route) -> Unit = {},
    viewModel: SearchViewModel = koinViewModel(),
) {
    val pendingQuery by pendingSearchQuery.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(pendingQuery) {
        pendingQuery?.let { query ->
            viewModel.onEvent(SearchUiEvent.Search(query))
            onConsumeSearchQuery()
        }
    }

    DeferredRefreshEffect(viewModel.deferredRefresher)

    val seerrSnapshot by viewModel.seerrSnapshot.collectAsStateWithLifecycle()
    val seerrDialogItem by viewModel.seerrDialogItem.collectAsStateWithLifecycle()
    val collectionSlot by viewModel.seerrExtras.collectionSlot.collectAsStateWithLifecycle()
    val collectionResult by viewModel.seerrExtras.collectionResult.collectAsStateWithLifecycle()
    val collectionSnackbarHostState = remember { SnackbarHostState() }
    val seerrLoadingState = rememberSeerrCardLoadingState()

    // The batch's outcome lands after the sheet closes — one snackbar per batch.
    LaunchedEffect(collectionResult) {
        val result = collectionResult ?: return@LaunchedEffect
        val text = getString(
            Res.string.search_seerr_collection_requested,
            result.requested,
            result.attempted,
        ) + if (result.quotaExceeded) getString(Res.string.search_seerr_collection_quota_stopped) else ""
        collectionSnackbarHostState.showSnackbar(text)
        viewModel.onEvent(SearchUiEvent.ClearCollectionResult)
    }

    // The live query string is only read inside leaf composables (the search
    // bar, the empty-state suggestions); the body sees this rarely-flipping
    // blank/nonblank signal so keystrokes don't recompose the whole screen.
    val queryState = viewModel.query.collectAsStateWithLifecycle()
    val queryHasText by remember { derivedStateOf { queryState.value.isNotBlank() } }
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val showFilters by viewModel.showFilters.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()

    val pagedResults = viewModel.pagedResults.collectAsLazyPagingItems()
    val refreshPhase = pagedResults.loadState.refresh.toPagedRefreshPhase()

    // Result-set entrance generation (bumped by the leaf below): the shared
    // entrance scalar is re-keyed per generation, so each settled search
    // reveals once — cards scrolled out and back inside one generation
    // compose settled instead of replaying the fade (decision 9).
    val entranceGeneration = remember { mutableIntStateOf(0) }
    SearchResultEntranceGeneration(
        pagedResults = pagedResults,
        viewModel = viewModel,
        generation = entranceGeneration,
    )

    // Only persist the query to "Recent Searches" once the pager confirms a
    // non-empty result set for it. See [SearchHistoryRecorder] — the effect
    // lives in a leaf so it can key on the live query without the screen body
    // recomposing per keystroke.
    SearchHistoryRecorder(pagedResults = pagedResults, viewModel = viewModel)

    val headerStatus = rememberPagedCollectionStatus(pagedResults)

    // Active-filter detection is the canonical [LibraryFilters.hasActiveFilters]
    // fold — the exact predicate the Library screen reads, so the badge,
    // BackHandler guard, and "Clear all" affordance all reflect the full
    // filter set and the two screens can't drift apart again.
    val hasActiveFilters = filters.hasActiveFilters()

    // Which immediate-apply single-select sheet / confirm is open (Sort /
    // Status / ClearHistory) — ONE slot ([SearchSheet]; newest show() replaces).
    // The full multi-dimension sheet is still VM-owned via [showFilters] below;
    // the Sort/Status chips are the two always-visible chips that mirror the
    // Library filter chip row. The slot also carries the destructive "Clear
    // all" recent-searches confirmation guard, since clearing is irreversible
    // and one tap away.
    var activeSheet by remember { mutableStateOf<SearchSheet?>(null) }

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var isSearchFocused by remember { mutableStateOf(false) }

    // Grab focus into the search field on entry (TV and touch alike, V-18):
    // without this the first D-pad press drifts to the drawer rail and
    // expands it (TV), and deeplink arrivals on touch land on a dead field
    // with no keyboard. LaunchedEffect(Unit) re-fires on every composition
    // entry (including back-nav from a detail page), which is the desired
    // behavior for a top-level screen.
    RequestOrRestoreFocus(
        focusRequester = focusRequester,
        debugKey = "search_field",
    )

    // The screen's back ladder: focus → query → filters. [SearchSheet] overlays
    // are deliberately NOT rungs — they never were: each dismisses itself via
    // its own window-level back handling, which takes a back press before this
    // handler sees it. Do not add the slot here (see [SearchSheet]'s KDoc).
    JellyPlayBackHandler(enabled = isSearchFocused || queryHasText || hasActiveFilters) {
        when {
            isSearchFocused -> focusManager.clearFocus()
            queryHasText -> viewModel.onEvent(SearchUiEvent.Search(""))
            hasActiveFilters -> viewModel.onEvent(SearchUiEvent.ClearFilters)
        }
    }

    val backgroundColorState = rememberScreenBackgroundColorState()

    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val contentPad = adaptiveInfo.contentPadding(isTv)
    val spacing = adaptiveInfo.itemSpacing(isTv)
    val bottomPad = adaptiveInfo.bottomPadding(isTv)
    val seerrCardWidth = adaptiveInfo.rowCardWidth(isTv)

    val gridPadding = PaddingValues(
        start = contentPad,
        end = contentPad,
        top = 8.dp,
        bottom = bottomPad,
    )

    val gridCellSize = adaptiveInfo.gridCellSize(isTv)

    // Collected (not read as a .value snapshot inside the intake's
    // isDownloaded lambda) so the resolver is rebuilt when the downloaded set
    // changes — a download completing flips the card's Download↔Remove-download
    // action without waiting for an unrelated recomposition. The set is
    // distinct-collapsed upstream, so active transfers don't churn it.
    val downloadedIds by viewModel.downloadedIds.collectAsStateWithLifecycle()

    // Long-press / TV-Menu quick actions for search result cards, on the
    // shared intake (core/ui — see QuickActionIntake). The controller is
    // provided to every PosterCard below via CompositionLocal; the TV Menu
    // key opens the focused card's actions. Download / Remove download ride
    // the same intake as the library grid: a downloaded result flips
    // the slot to "Remove download".
    val quickActionIntake = rememberQuickActionIntake(
        scope = MediaQuickActionScope.LIBRARY,
        includeDownload = viewModel.downloadSupported,
        isDownloaded = remember(downloadedIds) {
            { item: MediaItem -> downloadedIds.contains(item.id) }
        },
        adapter = remember(viewModel, onItemClick) {
            QuickActionAdapter(
                onPlay = { item -> onItemClick(item.id, item.mediaType, item.parentId, item.name) },
                onOpenDetail = { item -> onItemClick(item.id, item.mediaType, item.parentId, item.name) },
                onMarkPlayed = { item, played ->
                    viewModel.onEvent(SearchUiEvent.MarkItemPlayed(item, played))
                },
                // Result ids always echo the originating item (DownloadIntake),
                // so the captured metadata stays accurate.
                onDownload = { item ->
                    viewModel.onEvent(
                        SearchUiEvent.DownloadItem(item, onOpenDetail = { id ->
                            onItemClick(id, item.mediaType, item.parentId, item.name)
                        })
                    )
                },
                onRemoveDownload = { item -> viewModel.onEvent(SearchUiEvent.RemoveItemDownload(item)) },
            )
        },
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(backgroundColorState.value) }
            .onDpadKey(
                onMenu = {
                    quickActionIntake.openFocusedItem()
                    true
                },
            ),
    ) {
        CompositionLocalProvider(LocalMediaQuickActionController provides quickActionIntake.controller) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            // ── Header Section (cinematic dark, white-on-dark text) ──
            // The gradient brush is rebuilt in the draw cache only when the
            // animated background color actually changes, not per recomposition.
            val headlineLarge = MaterialTheme.typography.headlineLarge
            val screenTitleWeight = LocalThemeAppearance.current.typography.screenTitleWeight
            val headerTitleStyle = remember(headlineLarge, screenTitleWeight) {
                headlineLarge.copy(fontWeight = screenTitleWeight)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val color = backgroundColorState.value
                        val headerGradientBrush = Brush.verticalGradient(
                            colors = listOf(
                                color.copy(alpha = 0.95f),
                                color,
                            ),
                        )
                        onDrawBehind { drawRect(headerGradientBrush) }
                    }
                    .statusBarsPadding()
                    .padding(top = 16.dp),
            ) {
                // ── Title + action row ──
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(MaterialTheme.motionScheme.slowEffectsSpec()) + slideInVertically(
                        MaterialTheme.motionScheme.slowSpatialSpec(),
                        initialOffsetY = { -40 },
                    ),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { -40 })
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(Res.string.search_title),
                                style = headerTitleStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            com.raulshma.jellyplay.core.ui.components.HeaderStatusIndicator(
                                status = headerStatus,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box {
                                ExpressiveToolbarIconButton(
                                    onClick = { viewModel.onEvent(SearchUiEvent.ToggleFilters) },
                                    icon = Tabler.Outline.Filter,
                                    contentDescription = stringResource(Res.string.search_action_filters),
                                    highlighted = hasActiveFilters,
                                )
                                if (hasActiveFilters) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ── Search field (MD3 expressive DockedSearchBar) ──
                // Reads the live query in the leaf so per-keystroke
                // recomposition stays confined to the bar.
                SearchInputBar(
                    focusRequester = focusRequester,
                    viewModel = viewModel,
                    onFocusedChange = { isSearchFocused = it },
                )
                // ── Sort + Status chip row (parity with Library's filter chip row) ──
                // Always-visible immediate-apply chips: Sort shows the active sort
                // (highlighted when non-default), Status shows the active played
                // status (highlighted when not ALL). Tapping each opens its single-
                // select sheet. The full multi-dimension filter sheet is still
                // reachable via the toolbar filter icon.
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassFilterChip(
                        label = filters.sortBy.displayName,
                        selected = filters.sortBy != SortOption.YEAR_DESC,
                        onClick = { activeSheet = SearchSheet.Sort },
                    )
                    GlassFilterChip(
                        label = if (filters.playedStatus == PlayedStatus.ALL) {
                            stringResource(Res.string.search_filter_status)
                        } else {
                            filters.playedStatus.playedStatusLabel()
                        },
                        selected = filters.playedStatus != PlayedStatus.ALL,
                        onClick = { activeSheet = SearchSheet.Status },
                    )
                }

                // ── Active filters bar (dismissible glass tags) ──
                AnimatedVisibility(
                    visible = hasActiveFilters,
                    enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
                ) {
                    // The shared active-filter bar (core:ui) over the canonical
                    // [LibraryFilters.activeTags] fold — the same fold the
                    // library screen reads. Dismiss semantics are unchanged:
                    // each tag's clear() is the exact `filters.copy(...)` the
                    // hand-rolled lambdas performed (ToggleMediaType/
                    // SetPlayedStatus computed the identical copies), routed
                    // through the same UpdateFilters write. The clear-all chip
                    // gained Library's press-scale/shape-morph animation — the
                    // declared unification in ActiveFiltersBar's KDoc.
                    ActiveFiltersBar(
                        tags = filters.activeTags(searchActiveFilterDimensions),
                        onTagDismiss = { tag ->
                            viewModel.onEvent(SearchUiEvent.UpdateFilters(tag.clear()))
                        },
                        onClearAll = { viewModel.onEvent(SearchUiEvent.ClearFilters) },
                    )
                }

                // ── Result count ──
                AnimatedVisibility(
                    visible = pagedResults.itemCount > 0,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                ) {
                    Text(
                        text = pluralStringResource(Res.plurals.search_result_count, pagedResults.itemCount, pagedResults.itemCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = 24.dp,
                            vertical = 8.dp,
                        ),
                    )
                }
            }

            // ═══════════════════════════════════════════════════════════════
            // ── Grid Content
            // ═══════════════════════════════════════════════════════════════
            Column(modifier = Modifier.fillMaxSize()) {
                // Collect Seerr state (outside when block so it's always available)
                val seerrResults by viewModel.seerrResults.collectAsStateWithLifecycle()
                val isSeerrConnected by viewModel.isSeerrConnected.collectAsStateWithLifecycle()
                val isSeerrSearchEnabled by viewModel.isSeerrSearchEnabled.collectAsStateWithLifecycle()
                val seerrSearchError by viewModel.seerrSearchError.collectAsStateWithLifecycle()
                val seerrOnlyMode by viewModel.seerrExtras.onlyMode.collectAsStateWithLifecycle()
                val seerrCollections by viewModel.seerrExtras.collections.collectAsStateWithLifecycle()
                val seerrJellyfinIds by viewModel.seerrExtras.jellyfinIds.collectAsStateWithLifecycle()
                val showSeerr = isSeerrConnected && isSeerrSearchEnabled && seerrResults.isNotEmpty()
                val showSeerrError = isSeerrConnected && isSeerrSearchEnabled && seerrSearchError && !showSeerr

                // ── On-device (downloads) section ──
                // Surfaces downloaded items that match the current query. Always
                // rendered when non-empty so the user can play even without a
                // server connection. Placed above Seerr/Library because on-device
                // results are immediately playable.
                val offlineResults by viewModel.offlineResults.collectAsStateWithLifecycle()
                // De-duplicate against the library grid below so a downloaded item
                // that also exists in the library isn't rendered twice (Home already
                // does this for its downloaded row) — the pure fold in
                // [dedupeOfflineAgainstLibrary]. Keyed on the fold's actual inputs
                // — the offline list plus the loaded snapshot's size and refresh
                // generation — not on the snapshot list itself: its identity
                // changes on every load-state churn between appends, and each of
                // those re-ran the O(loaded) id-set rebuild for an unchanged id
                // set (count only moves on an append/refresh, and a refresh
                // generation swap re-keys the fold even at an equal count).
                val dedupedOfflineResults = remember(
                    offlineResults,
                    pagedResults.itemCount,
                    pagedResults.loadState.refresh,
                ) {
                    dedupeOfflineAgainstLibrary(offlineResults, pagedResults.itemSnapshotList)
                }
                val showOffline = dedupedOfflineResults.isNotEmpty() && queryHasText && !seerrOnlyMode
                if (showOffline) {
                    OfflineSearchSection(
                        items = dedupedOfflineResults,
                        contentPadding = contentPad,
                        spacing = spacing,
                        cardWidth = seerrCardWidth,
                        onItemClick = { item ->
                            onItemClick(item.id, item.mediaType, item.seriesId, item.name)
                        },
                    )
                }

                // Seerr-only mode toggle — hides the on-device section above
                // and the library grid below behind the Seerr pane.
                if (isSeerrConnected && isSeerrSearchEnabled && queryHasText) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = contentPad, end = contentPad, top = 12.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        FilterChip(
                            selected = seerrOnlyMode,
                            onClick = {
                                viewModel.onEvent(SearchUiEvent.SetSeerrOnlyMode(!seerrOnlyMode))
                            },
                            label = { Text(stringResource(Res.string.search_seerr_only)) },
                            modifier = Modifier.focusIndicator(),
                        )
                    }
                }

                // Seerr results horizontal section (shown independently of library results)
                if (showSeerr) {
                    val uniqueSeerrResults = remember(seerrResults) { seerrResults.distinctBy { it.id } }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = contentPad, end = contentPad, top = 12.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.search_request_via_seerr),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        TvFocusableItemRow(
                            items = uniqueSeerrResults,
                            key = { it.id },
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            contentPadding = PaddingValues(end = contentPad),
                        ) { _, seerrItem, itemModifier ->
                            // An available result with a resolved Jellyfin id links
                            // straight to the library item (the poster-link pref);
                            // everything else opens the Seerr detail as before.
                            val jellyfinItemId = seerrJellyfinIds[seerrItem.id]
                            val onClick = remember(seerrItem.id, seerrItem.mediaType, jellyfinItemId, onNavigate) {
                                {
                                    if (jellyfinItemId != null) {
                                        onNavigate(Route.MediaDetail(jellyfinItemId))
                                    } else {
                                        seerrLoadingState.startLoading(seerrItem.id)
                                        viewModel.onEvent(
                                            SearchUiEvent.PrefetchSeerrDetails(seerrItem.id, seerrItem.mediaType) {
                                                seerrLoadingState.stopLoading(seerrItem.id)
                                                onNavigate(Route.SeerrDetail(seerrItem.id, seerrItem.mediaType))
                                            }
                                        )
                                    }
                                }
                            }
                            // Keyed on the whole item, not just id: a refreshed
                            // list can return a new object for the same id,
                            // and the request dialog must show that object.
                            // The open cascade itself is the holder's.
                            val onRequestClick = remember(seerrItem) {
                                { viewModel.onEvent(SearchUiEvent.OpenSeerrRequestDialog(seerrItem)) }
                            }
                            SeerrMediaCard(
                                item = seerrItem,
                                imageUrl = seerrItem.posterUrl,
                                isLoading = seerrLoadingState.isLoading(seerrItem.id),
                                sharedElementKey = if (!seerrItem.posterUrl.isNullOrBlank()) {
                                    com.raulshma.jellyplay.core.ui.components.seerrPosterSharedElementKey(
                                        tmdbId = seerrItem.id,
                                        mediaType = seerrItem.mediaType,
                                        scope = "search",
                                    )
                                } else {
                                    null
                                },
                                onClick = onClick,
                                onRequestClick = onRequestClick,
                                modifier = itemModifier.width(seerrCardWidth),
                            )
                        }
                    }
                }

                if (showSeerrError) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = contentPad, end = contentPad, top = 8.dp)
                            .clip(ShapeCache.smooth12)
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Tabler.Outline.AlertCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                            )
                            Text(
                                text = stringResource(Res.string.search_seerr_search_failed),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(ShapeCache.smooth8)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                
                                    .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                                        viewModel.onEvent(SearchUiEvent.RetrySeerrSearch)
                                    }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Tabler.Outline.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(Res.string.search_retry),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Collections derived from the matching Seerr movies — tapping
                // one opens the batch missing-movies request sheet.
                if (seerrCollections.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = contentPad, end = contentPad, top = 12.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.search_seerr_collections),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        TvFocusableItemRow(
                            items = seerrCollections,
                            key = { it.id },
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            contentPadding = PaddingValues(end = contentPad),
                        ) { _, collection, itemModifier ->
                            val onClick = remember(collection.id) {
                                {
                                    viewModel.onEvent(
                                        SearchUiEvent.OpenCollectionRequests(collection.id),
                                    )
                                }
                            }
                            Column(
                                modifier = itemModifier
                                    .width(seerrCardWidth)
                                    .clip(ShapeCache.smooth12)
                                    .focusIndicator()
                                    .clickable(onClick = onClick),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(seerrCardWidth * 1.5f)
                                        .clip(ShapeCache.smooth10)
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                                ) {
                                    val posterUrl = remember(collection.posterPath) {
                                        collection.posterPath?.let { buildPosterUrl(it) }
                                    }
                                    if (posterUrl != null) {
                                        MediaImage(
                                            url = posterUrl,
                                            contentDescription = collection.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop,
                                            size = rememberDpDecodeSize(seerrCardWidth, seerrCardWidth * 1.5f),
                                        )
                                    }
                                }
                                Text(
                                    text = collection.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Library content (grid, empty state, or initial state). The
                // WHICH-surface decision is folded once (SearchSurface.kt,
                // the HomeSurface precedent); this `when` is exhaustive and
                // renders only.
                val surface = computeSearchSurface(
                    itemCount = if (seerrOnlyMode) 0 else pagedResults.itemCount,
                    queryHasText = queryHasText,
                    refreshPhase = refreshPhase,
                    showSeerr = showSeerr,
                    showSeerrError = showSeerrError,
                    showOffline = showOffline,
                )
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    when (surface) {
                        SearchSurface.NoResults -> {
                            // Typo tolerance fallback: with no results for the typed
                            // query, surface "Did you mean?" suggestions derived from
                            // the user's own recent searches — the pure client-side
                            // prefix heuristic in [didYouMeanSuggestions], no extra
                            // fetches. (The former inline derivedStateOf added nothing:
                            // both of its snapshot inputs were already this block's
                            // remember keys.)
                            val query by viewModel.query.collectAsStateWithLifecycle()
                            val didYouMean = remember(query, searchHistory) {
                                didYouMeanSuggestions(query, searchHistory)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                ScreenEmptyState(
                                    icon = Tabler.Outline.Search,
                                    title = stringResource(Res.string.search_no_results_found),
                                    description = if (hasActiveFilters) stringResource(Res.string.search_try_adjusting_filters) else null,
                                )
                                if (didYouMean.isNotEmpty()) {
                                    Text(
                                        text = stringResource(Res.string.search_did_you_mean),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                                    )
                                    FlowRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        didYouMean.forEach { suggestion ->
                                            val suggestionFocusState = rememberTvFocusState()
                                            Row(
                                                modifier = Modifier
                                                    .then(suggestionFocusState.focusModifier)
                                                    .tvFocusIndicator(suggestionFocusState, CircleShape)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                                    .clickable { viewModel.onEvent(SearchUiEvent.Search(suggestion)) }
                                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = suggestion,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        SearchSurface.Initial -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                // ── Discovery suggestions (favorited/liked items) ──
                                // Mirrors the official jellyfin-web empty state: a row of
                                // suggestions the user has favorited/liked, surfaced in random
                                // order. Clicking navigates to the item's detail page.
                                if (suggestions.isNotEmpty()) {
                                    SuggestionSection(
                                        items = suggestions,
                                        contentPadding = contentPad,
                                        spacing = spacing,
                                        cardWidth = seerrCardWidth,
                                        posterUrl = viewModel::posterUrl,
                                        onItemClick = { item ->
                                            onItemClick(item.id, item.mediaType, item.parentId, item.name)
                                        },
                                        onFocusedItemChange = { item -> quickActionIntake.tvFocusedItem = item },
                                    )
                                }

                                if (searchHistory.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                    ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.search_recent_searches),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        val clearHistoryFocusState = rememberTvFocusState()
                                        Text(
                                            text = stringResource(Res.string.search_clear_all),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .then(clearHistoryFocusState.focusModifier)
                                                .tvFocusIndicator(clearHistoryFocusState, CircleShape)
                                                .clip(CircleShape)
                                                .clickable { activeSheet = SearchSheet.ClearHistory }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        searchHistory.forEach { item ->
                                            val historyRowFocusState = rememberTvFocusState()
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .then(historyRowFocusState.focusModifier)
                                                    .tvFocusIndicator(historyRowFocusState, MaterialTheme.shapes.small)
                                                    .clip(MaterialTheme.shapes.small)
                                                    .clickable {
                                                        viewModel.onEvent(SearchUiEvent.Search(item.query))
                                                    }
                                                    // Tighter rows (V-18): 10dp
                                                    // vertical padding + stack
                                                    // spacing read airy against
                                                    // the rest of the screen.
                                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Icon(
                                                        Tabler.Outline.Clock,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text = item.query,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                val deleteFocusState = rememberTvFocusState()
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .then(deleteFocusState.focusModifier)
                                                        .tvFocusIndicator(deleteFocusState, CircleShape)
                                                        .clip(CircleShape)
                                                        .clickable {
                                                            viewModel.onEvent(
                                                                SearchUiEvent.DeleteSearchHistoryItem(item.id)
                                                            )
                                                        },
                                                ) {
                                                    Icon(
                                                        Tabler.Outline.X,
                                                        contentDescription = stringResource(Res.string.search_remove),
                                                        modifier = Modifier.size(16.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                ScreenEmptyState(
                                    icon = Tabler.Outline.Search,
                                    title = stringResource(Res.string.search_search_your_library),
                                    description = stringResource(Res.string.search_search_your_library_desc),
                                )
                            }
                            } // close verticalScroll Column
                        }
                        is SearchSurface.Content -> {
                            // Deliberately NOT core:ui's PagedCollectionGrid — the
                            // chassis decisions ARE shared (the fold's refresh phase
                            // and the append states below speak pagedCollectionRung/
                            // pagedAppendRung), but this renderer overlays refresh
                            // loading/error ON TOP of the settled grid instead of
                            // swapping rungs, fades its append footer in over a
                            // gradient, and wraps each result in the shared detailEntrance —
                            // none of which the shared grid variants compose.
                            // ── Library grid ──
                            // One entrance scalar per settled generation
                            // (decision 9): re-keyed by the generation so a
                            // new result set replays the reveal once, while
                            // scrolled-in cards compose settled at 1f.
                            val entrance = key(entranceGeneration.intValue) { rememberDetailEntrance() }
                            TvFocusableGrid(
                                itemCount = pagedResults.itemCount,
                                // The shared bounds-safe paging key (Library's
                                // grid precedent) instead of the hand-rolled
                                // bounds-check + peek + try/catch ladder.
                                key = pagedResults.safeItemKey { it.id },
                                columns = GridCells.Adaptive(gridCellSize),
                                contentPadding = gridPadding,
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                                verticalArrangement = Arrangement.spacedBy(spacing),
                                modifier = Modifier.fillMaxSize(),
                                contentType = { "mediaItem" },
                                onFocusedIndexChange = { index ->
                                    if (index in 0 until pagedResults.itemCount) {
                                        try {
                                            quickActionIntake.tvFocusedItem = pagedResults[index]
                                        } catch (_: IndexOutOfBoundsException) {
                                            quickActionIntake.tvFocusedItem = null
                                        }
                                    } else {
                                        quickActionIntake.tvFocusedItem = null
                                    }
                                },
                            ) { index, itemModifier ->
                                val item = if (index in 0 until pagedResults.itemCount) {
                                    try {
                                        pagedResults[index]
                                    } catch (_: IndexOutOfBoundsException) {
                                        null
                                    }
                                } else {
                                    null
                                }
                                if (item != null) {
                                    Box(modifier = Modifier.detailEntrance(progress = { entrance.value }, itemIndex = index)) {
                                        val itemProgress = item.progressFraction()
                                        // Memoize the per-item URL + click lambda (LibraryScreen
                                        // already does this) so a results re-emit (paging,
                                        // typing) doesn't recompute posterUrl or allocate a
                                        // fresh onClick lambda per visible item. Keyed on the
                                        // item (not its id): the URL carries the item's image
                                        // tag, so a refreshed result with new artwork must
                                        // re-resolve it.
                                        val imageUrl = remember(item) { viewModel.posterUrl(item) }
                                        val onClick = remember(item.id, item.mediaType, item.parentId, item.name) {
                                            { onItemClick(item.id, item.mediaType, item.parentId, item.name) }
                                        }
                                        PosterCard(
                                            item = item,
                                            imageUrl = imageUrl,
                                            onClick = onClick,
                                            showProgress = itemProgress != null && itemProgress > 0f,
                                            progressPercent = itemProgress ?: 0f,
                                            blurHash = item.blurHashes.primary,
                                            sharedElementKey = posterSharedElementKey(item.id),
                                            modifier = itemModifier,
                                        )
                                    }
                                }
                            }

                            // ── Append loading (gradient fade + progress bar) ──
                            if (pagedAppendRung(pagedResults.loadState.append.toPagedRefreshPhase()) == PagedAppendRung.Loading) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .drawWithCache {
                                            val brush = Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    backgroundColorState.value,
                                                ),
                                            )
                                            onDrawBehind { drawRect(brush) }
                                        }
                                        .padding(vertical = 20.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    JellyPlayLinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth(0.4f)
                                            .clip(ShapeCache.smooth4),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            // ── Append error ──
                            if (pagedAppendRung(pagedResults.loadState.append.toPagedRefreshPhase()) == PagedAppendRung.Retry) {
                                AppendErrorFooter(
                                    message = UserErrorMessages.resolve(
                                        (pagedResults.loadState.append as LoadState.Error).error,
                                        stringResource(Res.string.search_failed_to_load_more),
                                    ),
                                    onRetry = { pagedResults.retry() },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(16.dp)
                                        .fillMaxWidth(),
                                )
                            }

                            // ── Refresh loading / error (the fold's phase) ──
                            when (surface.refresh) {
                                PagedRefreshPhase.LOADING -> {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                    JellyPlayLinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth(0.4f)
                                                .clip(ShapeCache.smooth4),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                PagedRefreshPhase.ERROR -> {
                                    ErrorScreen(
                                        message = UserErrorMessages.resolve(
                                            (pagedResults.loadState.refresh as LoadState.Error).error,
                                            stringResource(Res.string.search_failed),
                                        ),
                                        onRetry = { pagedResults.refresh() },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                PagedRefreshPhase.SETTLED -> Unit
                            }
                        }
                    }
                } // close Box(library content)
            } // close Column(Grid Content)
        } // close Column
        } // close CompositionLocalProvider

        // Batch collection-request result snackbar (bottom-anchored in the root Box).
        SnackbarHost(
            hostState = collectionSnackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp),
        )
    } // close Box
    // Quick-action sheet + remove-download confirm — the shared intake hosts
    // both (removal only ever deletes the local download; the server copy is
    // untouched).
    QuickActionIntakeHost(quickActionIntake)

    // Seerr request dialog — gated on the dialog holder's frozen-at-open
    // item; the open/dismiss choreography is the holder's.
    seerrDialogItem?.let { item ->
        SeerrRequestDialog(
            item = item,
            snapshot = seerrSnapshot,
            onConfirm = { (serverId, profileId, rootFolder, tags, seasons, tvdbId) ->
                viewModel.onEvent(
                    SearchUiEvent.RequestSeerrMedia(
                        item, seasons, serverId, profileId, rootFolder, tags, tvdbId,
                    )
                )
            },
            onDismiss = { viewModel.onEvent(SearchUiEvent.DismissSeerrRequestDialog) },
        )
    }

    // Batch collection-request sheet — gated on the holder's slot.
    SeerrCollectionRequestSheet(
        slot = collectionSlot,
        onToggle = { tmdbId, picked ->
            viewModel.onEvent(SearchUiEvent.SetCollectionPicked(tmdbId, picked))
        },
        onToggleAll = { viewModel.onEvent(SearchUiEvent.SetAllCollectionPicked(it)) },
        onRequest = { viewModel.onEvent(SearchUiEvent.RequestPickedCollection) },
        onDismiss = { viewModel.onEvent(SearchUiEvent.DismissCollectionRequests) },
        onRetry = {
            (collectionSlot as? CollectionRequestSlot.Open)?.collectionId?.let { collectionId ->
                viewModel.onEvent(SearchUiEvent.OpenCollectionRequests(collectionId))
            }
        },
    )

    if (showFilters) {
        SearchFilterSheet(
            currentFilters = filters,
            genres = genres,
            availableTags = tags,
            onApply = { newFilters ->
                viewModel.onEvent(SearchUiEvent.UpdateFilters(newFilters))
                viewModel.onEvent(SearchUiEvent.ToggleFilters)
            },
            onDismiss = { viewModel.onEvent(SearchUiEvent.ToggleFilters) },
        )
    }

    // The slot's render site: ONE overlay at a time (the slot IS the mutual
    // exclusion), composed after the VM-owned filter sheet so a slot overlay's
    // window stacks above it — the same newest-window-wins order the former
    // separate `if`s produced when Sort/Status opened on top of the filter
    // sheet.
    when (activeSheet) {
        SearchSheet.Sort -> SearchSortSheet(
            current = filters.sortBy,
            onApply = { viewModel.onEvent(SearchUiEvent.SetSortBy(it)) },
            onDismiss = { activeSheet = null },
        )

        SearchSheet.Status -> SearchStatusSheet(
            current = filters.playedStatus,
            onApply = { viewModel.onEvent(SearchUiEvent.SetPlayedStatus(it)) },
            onDismiss = { activeSheet = null },
        )

        SearchSheet.ClearHistory -> ConfirmDialog(
            title = stringResource(Res.string.search_clear_search_history),
            message = stringResource(Res.string.search_clear_history_confirm),
            confirmText = stringResource(Res.string.search_action_clear),
            dismissText = stringResource(Res.string.search_action_cancel),
            tone = ConfirmTone.DESTRUCTIVE,
            icon = Tabler.Outline.Trash,
            onConfirm = {
                activeSheet = null
                viewModel.onEvent(SearchUiEvent.ClearSearchHistory)
            },
            onDismiss = { activeSheet = null },
        )

        null -> Unit
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ── Subcomponents (matching LibraryScreen / MediaDetailScreen design language)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * The MD3 expressive search field. Reads the live query here — not in the
 * screen body — so per-keystroke recomposition is confined to this bar.
 * Voice search rides the expect/actual [rememberVoiceSearchLauncher] seam:
 * the returned launcher is null where the platform has no speech
 * recognition, hiding the mic affordance.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchInputBar(
    focusRequester: FocusRequester,
    viewModel: SearchViewModel,
    onFocusedChange: (Boolean) -> Unit,
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    // Voice-search seam (expect/actual): null when the platform has no speech
    // recognition activity, hiding the mic affordance below.
    val voiceSearchLauncher = rememberVoiceSearchLauncher(
        prompt = stringResource(Res.string.search_voice_prompt),
        onResult = { spokenText -> spokenText?.let { viewModel.onEvent(SearchUiEvent.Search(it)) } },
    )
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(MaterialTheme.motionScheme.slowEffectsSpec()) + slideInVertically(
            MaterialTheme.motionScheme.slowSpatialSpec(),
            initialOffsetY = { 40 },
        ),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { 40 })
    ) {
        DockedSearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    query = query,
                    onQueryChange = { viewModel.onEvent(SearchUiEvent.Search(it)) },
                    onSearch = {
                        // The IME "Search"/"Done" action: clear focus so the
                        // soft keyboard dismisses. The debounced query already
                        // covers the actual search; this only improves the
                        // keyboard ergonomics for hardware/IME submit.
                        focusManager.clearFocus()
                    },
                    expanded = false,
                    onExpandedChange = { },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusEvent { onFocusedChange(it.isFocused) }
                        ,
                        placeholder = {
                        Text(
                            stringResource(Res.string.search_placeholder),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Tabler.Outline.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        if (query.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(ShapeCache.smooth8)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                                    .clickable { viewModel.onEvent(SearchUiEvent.Search("")) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Tabler.Outline.X,
                                    contentDescription = stringResource(Res.string.search_clear_search),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else if (voiceSearchLauncher != null) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(ShapeCache.smooth8)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                                    .clickable { voiceSearchLauncher() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Tabler.Outline.Microphone,
                                    contentDescription = stringResource(Res.string.search_voice_search),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    },
                )
            },
            expanded = false,
            onExpandedChange = { },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = LocalThemeAppearance.current.shape(AppearanceShape.SMALL, ShapeCache.smooth16),
            colors = SearchBarDefaults.colors(
                containerColor = LocalThemeAppearance.current.chipContainerColor(
                    selected = false,
                    legacyUnselected = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                ),
            ),
        ) { }
    }
}

/**
 * Result-gated writer of "Recent Searches". Runs in a leaf keyed on the live
 * query so the screen body doesn't recompose per keystroke.
 */
@Composable
private fun SearchHistoryRecorder(
    pagedResults: LazyPagingItems<MediaItem>,
    viewModel: SearchViewModel,
) {
    // Only persist the query to "Recent Searches" once the pager confirms a
    // non-empty result set for it. This prevents typo'd queries (zero matches)
    // from polluting search history. Keyed on refresh state + query so it
    // re-evaluates when a new search settles; the item count is read inside
    // the effect so page appends don't re-record the same query.
    val query by viewModel.query.collectAsStateWithLifecycle()
    val refreshLoadState = pagedResults.loadState.refresh
    LaunchedEffect(refreshLoadState, query) {
        val settled = refreshLoadState is LoadState.NotLoading && pagedResults.itemCount > 0
        if (settled && query.isNotBlank()) {
            viewModel.onEvent(SearchUiEvent.SearchResultsShown(query))
        }
    }
}

/**
 * Bumps the result-set generation each time a search settles (query change or
 * refresh completion — the refresh LoadState always transits Loading in
 * between, so the effect re-runs per result set but not per page append).
 * Lives in a leaf so it can key on the live query without the screen body
 * recomposing per keystroke — the same split as [SearchHistoryRecorder].
 */
@Composable
private fun SearchResultEntranceGeneration(
    pagedResults: LazyPagingItems<MediaItem>,
    viewModel: SearchViewModel,
    generation: MutableIntState,
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val refreshLoadState = pagedResults.loadState.refresh
    LaunchedEffect(refreshLoadState, query) {
        if (refreshLoadState is LoadState.NotLoading) {
            generation.intValue++
        }
    }
}

/**
 * Discovery suggestions shown in the empty search state — a horizontal row of
 * the user's favorited/liked items surfaced in random order (mirrors the
 * official jellyfin-web behavior). Clicking a suggestion opens the item's
 * detail page rather than filling the search box.
 */
@Composable
private fun SuggestionSection(
    items: List<com.raulshma.jellyplay.core.model.MediaItem>,
    contentPadding: androidx.compose.ui.unit.Dp,
    spacing: androidx.compose.ui.unit.Dp,
    cardWidth: androidx.compose.ui.unit.Dp,
    /** Poster URL for a suggestion — resolved from the item so its image tag rides along. */
    posterUrl: (com.raulshma.jellyplay.core.model.MediaItem) -> String,
    onItemClick: (com.raulshma.jellyplay.core.model.MediaItem) -> Unit,
    onFocusedItemChange: (com.raulshma.jellyplay.core.model.MediaItem?) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = contentPadding, end = contentPadding, top = 12.dp, bottom = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Tabler.Outline.Star,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(Res.string.search_suggestions),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
        }
        TvFocusableItemRow(
            items = items,
            key = { it.id },
            horizontalArrangement = Arrangement.spacedBy(spacing),
            contentPadding = PaddingValues(end = contentPadding),
            onFocusedIndexChange = { index -> onFocusedItemChange(items.getOrNull(index)) },
        ) { _, item, itemModifier ->
            // Keyed on the item (not its id): the URL carries the item's
            // image tag, so a refreshed suggestion with new artwork must
            // re-resolve it.
            val imageUrl = remember(item) { posterUrl(item) }
            PosterCard(
                item = item,
                imageUrl = imageUrl,
                onClick = { onItemClick(item) },
                sharedElementKey = posterSharedElementKey(item.id),
                modifier = itemModifier.width(cardWidth),
            )
        }
    }
}

/**
 * Horizontal row of on-device (downloaded) items matching the current query.
 * Rendered above the library grid and Seerr row because offline results are
 * immediately playable, even without a server connection. Uses
 * [TvFocusableItemRow] so the same code path handles touch and D-pad entry.
 */
@Composable
private fun OfflineSearchSection(
    items: List<OfflineMediaItem>,
    contentPadding: androidx.compose.ui.unit.Dp,
    spacing: androidx.compose.ui.unit.Dp,
    cardWidth: androidx.compose.ui.unit.Dp,
    onItemClick: (OfflineMediaItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = contentPadding, end = contentPadding, top = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Tabler.Outline.DeviceTv,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(Res.string.search_on_device),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        TvFocusableItemRow(
            items = items,
            key = { it.id },
            horizontalArrangement = Arrangement.spacedBy(spacing),
            contentPadding = PaddingValues(end = contentPadding),
        ) { _, item, itemModifier ->
            OfflineSearchCard(
                item = item,
                onClick = { onItemClick(item) },
                modifier = itemModifier.width(cardWidth),
            )
        }
    }
}

@Composable
private fun OfflineSearchCard(
    item: OfflineMediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusState = rememberTvFocusState()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, ShapeCache.smooth12)
            .clip(ShapeCache.smooth12)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        val imageModifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(ShapeCache.smooth12)
            .then(rememberSharedElementModifier(posterSharedElementKey(item.id)))
        if (!item.posterPath.isNullOrBlank()) {
            MediaImage(
                url = item.posterPath!!,
                contentDescription = item.name,
                blurHash = item.blurHashPrimary,
                modifier = imageModifier,
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                modifier = imageModifier.background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item.name.take(2).uppercase(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Tabler.Outline.Download,
                contentDescription = null,
                modifier = Modifier.size(10.dp),
                tint = MaterialTheme.colorScheme.tertiary,
            )
        Text(
            text = item.mediaType.mediaTypeDisplayName(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    }
}

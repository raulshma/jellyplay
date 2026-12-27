package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Books
import com.composables.icons.tabler.outline.ChartBar
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.ChevronRight
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Plus
import com.composables.icons.tabler.outline.Search
import com.composables.icons.tabler.outline.Settings
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.data.local.LocalScanState
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.flatPanelElevation
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.ui.adaptive.LocalJellyPlayUi
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import com.raulshma.jellyplay.core.ui.animation.lazyHorizontalFadingEdges
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.components.GlassDismissTag
import com.raulshma.jellyplay.core.ui.components.GlassFilterChip
import com.raulshma.jellyplay.core.ui.components.floatingNavClearanceDp
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.tv.TvFocusableColumn
import com.raulshma.jellyplay.core.ui.tv.TvFocusableGrid
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.Res
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_add_folder
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_clear_filters
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_clear_search
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_continue
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapters_header
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_continue_reading
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_dismiss
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_duration_hm
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_duration_m
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_empty_description
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_empty_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_filter_source_all
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_folder_permission_denied
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_group_by_source
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_no_series_found_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_no_series_found_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_poster_size_large
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_poster_size_medium
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_poster_size_prefix
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_poster_size_small
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_retry
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_view_grid
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_view_list
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_view_prefix
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_guide_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_no_results_description
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_no_results_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_open_settings
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_picker_android_only
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_chapters
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_streak
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_open_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reindex
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_today
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_search_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_scanning_all
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_scanning_progress
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_search_hint
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_series_count
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_prefix
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_source_unknown
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_source_prefix
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_unavailable
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_unread_count
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LocalLibraryScreen(
    onOpenSeries: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChapter: (String) -> Unit = {},
    onBack: (() -> Unit)? = null,
    onOpenReadingStats: () -> Unit = {},
    viewModel: LocalLibraryViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isTv = LocalJellyPlayUi.current.isTv

    var searchFieldVisible by rememberSaveable { mutableStateOf(false) }
    var statsDismissed by rememberSaveable { mutableStateOf(false) }
    var addFolderCandidate by remember { mutableStateOf<LocalAddFolderCandidate?>(null) }
    var folderAccessDenied by remember { mutableStateOf(false) }
    var openFilterMenu by remember { mutableStateOf<LocalLibraryFilterMenu?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(searchFieldVisible) {
        if (searchFieldVisible && !isTv) searchFocusRequester.tryRequestFocus("local_search")
    }

    val picker = rememberLocalFolderPicker(
        onFolderPicked = { treeUri, displayName ->
            folderAccessDenied = false
            addFolderCandidate = LocalAddFolderCandidate(treeUri, displayName)
        },
        onPermissionError = { folderAccessDenied = true },
    )

    val clearFilters: () -> Unit = { viewModel.clearFilters() }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.local_library_title),
        onBack = onBack,
        actions = {
            IconButton(
                onClick = {
                    if (searchFieldVisible) viewModel.setSearchQuery("")
                    searchFieldVisible = !searchFieldVisible
                },
            ) {
                Icon(
                    imageVector = if (searchFieldVisible) Tabler.Outline.X else Tabler.Outline.Search,
                    contentDescription = stringResource(
                        if (searchFieldVisible && state.query.searchText.isNotEmpty()) {
                            Res.string.local_library_clear_search
                        } else {
                            Res.string.local_library_search_cd
                        },
                    ),
                )
            }
            // Add/Settings leave the bar while searching — finishing the
            // search task shouldn't sit next to unrelated exits.
            if (!searchFieldVisible && picker.isSupported) {
                IconButton(onClick = { picker.launch() }) {
                    Icon(
                        imageVector = Tabler.Outline.Plus,
                        contentDescription = stringResource(Res.string.local_library_add_folder),
                    )
                }
            }
            if (!searchFieldVisible) {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Tabler.Outline.Settings,
                        contentDescription = stringResource(Res.string.local_library_open_settings),
                    )
                }
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding(),
        ) {
            // While the very first scan runs on an empty library, the empty
            // state below carries the progress — the banner would duplicate it.
            if (!(state.series.isEmpty() && state.scanState is LocalScanState.Scanning)) {
                LocalScanStateBanner(
                    scanState = state.scanState,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    onRetry = { viewModel.refresh() },
                )
            }

            if (folderAccessDenied) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.local_library_folder_permission_denied),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    if (picker.isSupported) {
                        TextButton(onClick = { picker.launch() }) {
                            Text(stringResource(Res.string.local_library_retry))
                        }
                    }
                    TextButton(onClick = { folderAccessDenied = false }) {
                        Text(stringResource(Res.string.local_library_dismiss))
                    }
                }
            }

            if (searchFieldVisible || state.query.searchText.isNotEmpty()) {
                OutlinedTextField(
                    value = state.query.searchText,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text(stringResource(Res.string.local_library_search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                    colors = houseTextFieldColors(),
                    trailingIcon = {
                        if (state.query.searchText.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(
                                    imageVector = Tabler.Outline.X,
                                    contentDescription = stringResource(Res.string.local_library_clear_search),
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            val filtersActive = state.query.searchText.isNotEmpty() ||
                state.query.statusFilter != LocalReadingStatusFilter.ALL ||
                state.query.sourceFilter != null
            val statsBadge = state.readingStatsBadge
            AnimatedVisibility(
                visible = !statsDismissed && !filtersActive && statsBadge != null,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                statsBadge?.let { badge ->
                    LocalReadingStatsCard(
                        badge = badge,
                        onClick = onOpenReadingStats,
                        onDismiss = { statsDismissed = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }

            if (state.series.isEmpty()) {
                PullToRefreshBox(
                    isRefreshing = state.scanState is LocalScanState.Scanning,
                    onRefresh = { viewModel.refresh() },
                    enabled = !isTv,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (state.roots.isEmpty()) {
                        val emptyDescription = buildString {
                            append(stringResource(Res.string.local_library_empty_description))
                            append("\n\n")
                            append(stringResource(Res.string.local_library_layout_guide_title))
                            if (!picker.isSupported) {
                                append("\n\n")
                                append(stringResource(Res.string.local_library_picker_android_only))
                            }
                        }
                        ScreenEmptyState(
                            icon = Tabler.Outline.Books,
                            title = stringResource(Res.string.local_library_empty_title),
                            description = emptyDescription,
                            actionLabel = if (picker.isSupported) stringResource(Res.string.local_library_add_folder) else null,
                            onAction = if (picker.isSupported) ({ picker.launch() }) else null,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (state.scanState is LocalScanState.Scanning) {
                        val scanning = state.scanState as LocalScanState.Scanning
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Tabler.Outline.Books,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = if (scanning.totalSeries > 0) {
                                    stringResource(
                                        Res.string.local_library_scanning_progress,
                                        scanning.rootDisplayName,
                                        scanning.processedSeries,
                                        scanning.totalSeries,
                                    )
                                } else {
                                    stringResource(Res.string.local_library_scanning_all)
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            if (scanning.totalSeries > 0) {
                                JellyPlayLinearProgressIndicator(
                                    progress = {
                                        scanning.processedSeries.toFloat() / scanning.totalSeries.toFloat()
                                    },
                                    modifier = Modifier.width(200.dp),
                                )
                            } else {
                                JellyPlayLinearProgressIndicator(modifier = Modifier.width(200.dp))
                            }
                        }
                    } else {
                        ScreenEmptyState(
                            icon = Tabler.Outline.Books,
                            title = stringResource(Res.string.local_library_no_series_found_title),
                            description = stringResource(Res.string.local_library_no_series_found_desc),
                            actionLabel = stringResource(Res.string.local_library_open_settings),
                            onAction = onOpenSettings,
                            secondaryActionLabel = stringResource(Res.string.local_library_reindex),
                            onSecondaryAction = { viewModel.refresh() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            } else {
                LocalLibraryFilterBar(
                    query = state.query,
                    sources = state.sources,
                    statusCounts = state.statusCounts,
                    sourceCounts = state.sourceCounts,
                    viewMode = state.viewMode,
                    posterDensity = state.posterDensity,
                    groupBySource = state.query.groupBySource,
                    openMenu = openFilterMenu,
                    onOpenMenuChange = { openFilterMenu = it },
                    onStatusFilterChange = viewModel::setStatusFilter,
                    onSourceFilterChange = viewModel::setSourceFilter,
                    onSortChange = viewModel::setSort,
                    onViewModeChange = viewModel::setViewMode,
                    onPosterDensityChange = viewModel::setPosterDensity,
                    onGroupBySourceChange = viewModel::setGroupBySource,
                )

                LocalActiveFiltersRow(
                    query = state.query,
                    resultCount = state.visibleSeries.size,
                    onClearSearch = { viewModel.setSearchQuery("") },
                    onClearStatus = { viewModel.setStatusFilter(LocalReadingStatusFilter.ALL) },
                    onClearSource = { viewModel.setSourceFilter(null) },
                    onClearSort = { viewModel.setSort(LocalLibrarySort.TITLE) },
                    onClearAll = clearFilters,
                )

                PullToRefreshBox(
                    isRefreshing = state.scanState is LocalScanState.Scanning,
                    onRefresh = { viewModel.refresh() },
                    enabled = !isTv,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (state.visibleSeries.isEmpty()) {
                        ScreenEmptyState(
                            icon = Tabler.Outline.Search,
                            title = stringResource(Res.string.local_library_no_results_title),
                            description = stringResource(Res.string.local_library_no_results_description),
                            actionLabel = stringResource(Res.string.local_library_clear_filters),
                            onAction = clearFilters,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val browseKey = "${state.query.searchText}|${state.query.statusFilter}" +
                            "|${state.query.sourceFilter}|${state.query.sort}" +
                            "|${state.query.groupBySource}|${state.viewMode}|${state.posterDensity}"
                        // Changes iff browseKey changes, so TvFocusable*
                        // restarts its focus cursor for the new browse.
                        val browseRefreshGeneration = remember(browseKey) { browseKey.hashCode() }
                        Column(modifier = Modifier.fillMaxSize()) {
                            val isLandscape = LocalAdaptiveInfo.current.isLandscape
                            val railVisible = state.continueReading.isNotEmpty()
                            // Grouped containers take the rail as their first
                            // scroll item; the ungrouped TV-focus containers
                            // can't interleave it (their focus cursor indexes
                            // series positions), so there it stays pinned.
                            val continueRail: @Composable () -> Unit = {
                                Column {
                                    Text(
                                        text = stringResource(Res.string.local_library_continue_reading),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        items(
                                            items = state.continueReading,
                                            key = { it.id },
                                            contentType = { "continue_card" },
                                        ) { series ->
                                            LocalContinueReadingCard(
                                                series = series,
                                                coverPath = remember(series.coverCacheKey) { viewModel.coverPath(series.coverCacheKey) },
                                                onClick = { onOpenSeries(series.id) },
                                                onContinueClick = {
                                                    val chapterId = series.lastReadChapterId
                                                    if (chapterId != null) {
                                                        onOpenChapter(chapterId)
                                                    } else {
                                                        onOpenSeries(series.id)
                                                    }
                                                },
                                                isLandscape = isLandscape,
                                            )
                                        }
                                    }
                                }
                            }
                            if (!state.query.groupBySource && railVisible) {
                                continueRail()
                            }
                            when (state.viewMode) {
                                LocalLibraryViewMode.GRID -> {
                                    if (state.query.groupBySource) {
                                        LazyVerticalGrid(
                                            columns = GridCells.Adaptive(state.posterDensity.cellMinSize()),
                                            modifier = Modifier.fillMaxWidth().weight(1f),
                                            contentPadding = PaddingValues(
                                                start = 12.dp,
                                                top = 8.dp,
                                                end = 12.dp,
                                                bottom = floatingNavClearanceDp + 8.dp,
                                            ),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            if (railVisible) {
                                                item(
                                                    key = "continue_rail",
                                                    span = { GridItemSpan(maxLineSpan) },
                                                    contentType = "continue_rail",
                                                ) {
                                                    continueRail()
                                                }
                                            }
                                            state.sections.forEach { section ->
                                                item(
                                                    key = "section-${section.sourceName ?: "none"}",
                                                    span = { GridItemSpan(maxLineSpan) },
                                                    contentType = "section_header",
                                                ) {
                                                    LocalSectionHeader(sourceName = section.sourceName)
                                                }
                                                items(
                                                    items = section.series,
                                                    key = { it.id },
                                                    contentType = { "poster" },
                                                ) { series ->
                                                    LocalSeriesPosterCard(
                                                        series = series,
                                                        coverPath = remember(series.coverCacheKey) { viewModel.coverPath(series.coverCacheKey) },
                                                        onClick = { onOpenSeries(series.id) },
                                                        groupedTvFocus = isTv,
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        TvFocusableGrid(
                                            items = state.gridSeries,
                                            key = { it.id },
                                            columns = GridCells.Adaptive(state.posterDensity.cellMinSize()),
                                            refreshGeneration = browseRefreshGeneration,
                                            contentPadding = PaddingValues(
                                                start = 12.dp,
                                                top = 8.dp,
                                                end = 12.dp,
                                                bottom = floatingNavClearanceDp + 8.dp,
                                            ),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth().weight(1f),
                                            contentType = { "poster" },
                                        ) { _, series, itemModifier ->
                                            LocalSeriesPosterCard(
                                                series = series,
                                                coverPath = remember(series.coverCacheKey) { viewModel.coverPath(series.coverCacheKey) },
                                                onClick = { onOpenSeries(series.id) },
                                                modifier = itemModifier,
                                            )
                                        }
                                    }
                                }
                                LocalLibraryViewMode.LIST -> {
                                    if (state.query.groupBySource) {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxWidth().weight(1f),
                                            contentPadding = PaddingValues(
                                                start = 16.dp,
                                                top = 8.dp,
                                                end = 16.dp,
                                                bottom = floatingNavClearanceDp + 8.dp,
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (railVisible) {
                                                item(
                                                    key = "continue_rail",
                                                    contentType = "continue_rail",
                                                ) {
                                                    continueRail()
                                                }
                                            }
                                            state.sections.forEach { section ->
                                                item(
                                                    key = "section-${section.sourceName ?: "none"}",
                                                    contentType = "section_header",
                                                ) {
                                                    LocalSectionHeader(sourceName = section.sourceName)
                                                }
                                                items(
                                                    items = section.series,
                                                    key = { it.id },
                                                    contentType = { "series_row" },
                                                ) { series ->
                                                    LocalSeriesListRow(
                                                        series = series,
                                                        coverPath = remember(series.coverCacheKey) { viewModel.coverPath(series.coverCacheKey) },
                                                        onClick = { onOpenSeries(series.id) },
                                                        groupedTvFocus = isTv,
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        TvFocusableColumn(
                                            items = state.gridSeries,
                                            key = { it.id },
                                            refreshGeneration = browseRefreshGeneration,
                                            contentPadding = PaddingValues(
                                                start = 16.dp,
                                                top = 8.dp,
                                                end = 16.dp,
                                                bottom = floatingNavClearanceDp + 8.dp,
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth().weight(1f),
                                            contentType = { _, _ -> "series_row" },
                                        ) { _, series, itemModifier ->
                                            LocalSeriesListRow(
                                                series = series,
                                                coverPath = remember(series.coverCacheKey) { viewModel.coverPath(series.coverCacheKey) },
                                                onClick = { onOpenSeries(series.id) },
                                                modifier = itemModifier,
                                                showSource = true,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    addFolderCandidate?.let { candidate ->
        LocalAddFolderDialog(
            candidate = candidate,
            onDismiss = { addFolderCandidate = null },
            onConfirm = { displayName, layoutMode ->
                viewModel.addFolder(candidate.treeUri, displayName, layoutMode)
            },
        )
    }
}

private enum class LocalLibraryFilterMenu { Source, Sort, View, Density }

@Composable
private fun LocalReadingStatsCard(
    badge: ReadingStatsBadge,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = ShapeCache.smooth12
    Card(
        modifier = modifier
            .clip(cardShape)
            .clickable(
                onClickLabel = stringResource(Res.string.local_library_reading_stats_open_cd),
                onClick = onClick,
            ),
        shape = cardShape,
        colors = settingsGroupCardColors(),
        elevation = CardDefaults.cardElevation(defaultElevation = flatPanelElevation(1.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Tabler.Outline.ChartBar,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.local_library_reading_stats_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val todayText = stringResource(
                    Res.string.local_library_reading_stats_today,
                    localReadingDurationText(badge.todayDurationMs),
                )
                val streakText = stringResource(Res.string.local_library_reading_stats_streak, badge.currentStreakDays)
                val chaptersText = stringResource(Res.string.local_library_reading_stats_chapters, badge.chaptersCompleted)
                Text(
                    text = "$todayText  ·  $streakText  ·  $chaptersText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Tabler.Outline.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Tabler.Outline.X,
                    contentDescription = stringResource(Res.string.local_library_dismiss),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun localReadingDurationText(durationMs: Long): String {
    val totalMinutes = durationMs.coerceAtLeast(0L) / 60_000L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L -> stringResource(Res.string.local_library_duration_hm, hours.toInt(), mins.toInt())
        else -> stringResource(Res.string.local_library_duration_m, totalMinutes.toInt())
    }
}

@Composable
private fun LocalActiveFiltersRow(
    query: LocalLibraryQuery,
    resultCount: Int,
    onClearSearch: () -> Unit,
    onClearStatus: () -> Unit,
    onClearSource: () -> Unit,
    onClearSort: () -> Unit,
    onClearAll: () -> Unit,
) {
    // The shared ActiveFiltersBar is bound to the Jellyfin LibraryFilters
    // tag model, so this row reuses its tag primitive (GlassDismissTag)
    // with local labels/clears instead of inventing a second tag visual.
    val tags = buildList {
        if (query.searchText.isNotEmpty()) add(query.searchText to onClearSearch)
        if (query.statusFilter != LocalReadingStatusFilter.ALL) {
            add(readingStatusLabel(query.statusFilter) to onClearStatus)
        }
        query.sourceFilter?.let { source ->
            add(stringResource(Res.string.local_library_source_prefix, source) to onClearSource)
        }
        if (query.sort != LocalLibrarySort.TITLE) {
            add(librarySortLabel(query.sort) to onClearSort)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Text(
            text = pluralStringResource(Res.plurals.local_library_series_count, resultCount, resultCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        )
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tags.forEach { (label, dismiss) ->
                    GlassDismissTag(label = label, onDismiss = dismiss)
                }
                TextButton(onClick = onClearAll) {
                    Text(stringResource(Res.string.local_library_clear_filters))
                }
            }
        }
    }
}

@Composable
private fun localViewModeLabel(mode: LocalLibraryViewMode): String = when (mode) {
    LocalLibraryViewMode.GRID -> stringResource(Res.string.local_library_view_grid)
    LocalLibraryViewMode.LIST -> stringResource(Res.string.local_library_view_list)
}

@Composable
private fun localPosterDensityLabel(density: LocalPosterDensity): String = when (density) {
    LocalPosterDensity.SMALL -> stringResource(Res.string.local_library_poster_size_small)
    LocalPosterDensity.MEDIUM -> stringResource(Res.string.local_library_poster_size_medium)
    LocalPosterDensity.LARGE -> stringResource(Res.string.local_library_poster_size_large)
}

@Composable
private fun LocalLibraryFilterBar(
    query: LocalLibraryQuery,
    sources: List<String>,
    statusCounts: Map<LocalReadingStatusFilter, Int>,
    sourceCounts: List<LocalSourceCount>,
    viewMode: LocalLibraryViewMode,
    posterDensity: LocalPosterDensity,
    groupBySource: Boolean,
    openMenu: LocalLibraryFilterMenu?,
    onOpenMenuChange: (LocalLibraryFilterMenu?) -> Unit,
    onStatusFilterChange: (LocalReadingStatusFilter) -> Unit,
    onSourceFilterChange: (String?) -> Unit,
    onSortChange: (LocalLibrarySort) -> Unit,
    onViewModeChange: (LocalLibraryViewMode) -> Unit,
    onPosterDensityChange: (LocalPosterDensity) -> Unit,
    onGroupBySourceChange: (Boolean) -> Unit,
) {
    // Overflow menus anchor to their own chip (per-chip Box below) so the
    // menu opens at the trigger the user tapped; the popup blocks row
    // scrolling while open, so placement can't drift mid-interaction.
    Box(modifier = Modifier.fillMaxWidth()) {
        val rowState = rememberLazyListState()
        LazyRow(
            state = rowState,
            modifier = Modifier
                .fillMaxWidth()
                .lazyHorizontalFadingEdges(rowState),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = LocalReadingStatusFilter.entries,
                key = { it.name },
                contentType = { "status_filter" },
            ) { filter ->
                val label = readingStatusLabel(filter)
                val count = statusCounts[filter] ?: 0
                GlassFilterChip(
                    label = statusCounts[filter]?.let { "$label \u00B7 $it" } ?: label,
                    selected = query.statusFilter == filter,
                    // A zero-match bucket can't be entered (the selected one
                    // stays enabled so its own row never greys out).
                    enabled = query.statusFilter == filter || count > 0,
                    onClick = { onStatusFilterChange(filter) },
                )
            }

            if (sources.isNotEmpty()) {
                item(key = "source_filter", contentType = "source_filter") {
                    val countBySource = remember(sourceCounts) {
                        sourceCounts.associateBy { it.name.lowercase() }
                    }
                    Box {
                        GlassFilterChip(
                            label = query.sourceFilter?.let { source ->
                                stringResource(Res.string.local_library_source_prefix, source)
                            } ?: stringResource(Res.string.local_library_filter_source_all),
                            selected = query.sourceFilter != null,
                            showTrailingChevron = true,
                            onClick = { onOpenMenuChange(LocalLibraryFilterMenu.Source) },
                        )
                        DropdownMenu(
                            expanded = openMenu == LocalLibraryFilterMenu.Source,
                            onDismissRequest = { onOpenMenuChange(null) },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.local_library_filter_source_all)) },
                                leadingIcon = { LocalMenuCheckIcon(selected = query.sourceFilter == null) },
                                modifier = Modifier.semantics { selected = query.sourceFilter == null },
                                onClick = {
                                    onOpenMenuChange(null)
                                    onSourceFilterChange(null)
                                },
                            )
                            sources.forEach { source ->
                                val count = countBySource[source.lowercase()]?.count
                                DropdownMenuItem(
                                    text = { Text(if (count != null) "$source \u00B7 $count" else source) },
                                    leadingIcon = { LocalMenuCheckIcon(selected = query.sourceFilter == source) },
                                    modifier = Modifier.semantics { selected = query.sourceFilter == source },
                                    onClick = {
                                        onOpenMenuChange(null)
                                        onSourceFilterChange(source)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "sort_filter", contentType = "sort_filter") {
                Box {
                    GlassFilterChip(
                        label = stringResource(
                            Res.string.local_library_sort_prefix,
                            librarySortLabel(query.sort),
                        ),
                        // Highlight means "filter active" row-wide; the sort
                        // value lives in the label, so this chip never fills.
                        selected = false,
                        showTrailingChevron = true,
                        onClick = { onOpenMenuChange(LocalLibraryFilterMenu.Sort) },
                    )
                    DropdownMenu(
                        expanded = openMenu == LocalLibraryFilterMenu.Sort,
                        onDismissRequest = { onOpenMenuChange(null) },
                    ) {
                        LocalLibrarySort.entries.forEach { sort ->
                            DropdownMenuItem(
                                text = { Text(librarySortLabel(sort)) },
                                leadingIcon = { LocalMenuCheckIcon(selected = query.sort == sort) },
                                modifier = Modifier.semantics { selected = query.sort == sort },
                                onClick = {
                                    onOpenMenuChange(null)
                                    onSortChange(sort)
                                },
                            )
                        }
                    }
                }
            }

            item(key = "view_filter", contentType = "view_filter") {
                Box {
                    GlassFilterChip(
                        label = stringResource(
                            Res.string.local_library_view_prefix,
                            localViewModeLabel(viewMode),
                        ),
                        selected = false,
                        showTrailingChevron = true,
                        onClick = { onOpenMenuChange(LocalLibraryFilterMenu.View) },
                    )
                    DropdownMenu(
                        expanded = openMenu == LocalLibraryFilterMenu.View,
                        onDismissRequest = { onOpenMenuChange(null) },
                    ) {
                        LocalLibraryViewMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(localViewModeLabel(mode)) },
                                leadingIcon = { LocalMenuCheckIcon(selected = viewMode == mode) },
                                modifier = Modifier.semantics { selected = viewMode == mode },
                                onClick = {
                                    onOpenMenuChange(null)
                                    onViewModeChange(mode)
                                },
                            )
                        }
                    }
                }
            }

            if (viewMode == LocalLibraryViewMode.GRID) {
                item(key = "density_filter", contentType = "density_filter") {
                    Box {
                        GlassFilterChip(
                            label = stringResource(
                                Res.string.local_library_poster_size_prefix,
                                localPosterDensityLabel(posterDensity),
                            ),
                            selected = false,
                            showTrailingChevron = true,
                            onClick = { onOpenMenuChange(LocalLibraryFilterMenu.Density) },
                        )
                        DropdownMenu(
                            expanded = openMenu == LocalLibraryFilterMenu.Density,
                            onDismissRequest = { onOpenMenuChange(null) },
                        ) {
                            LocalPosterDensity.entries.forEach { density ->
                                DropdownMenuItem(
                                    text = { Text(localPosterDensityLabel(density)) },
                                    leadingIcon = { LocalMenuCheckIcon(selected = posterDensity == density) },
                                    modifier = Modifier.semantics { selected = posterDensity == density },
                                    onClick = {
                                        onOpenMenuChange(null)
                                        onPosterDensityChange(density)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (sources.size > 1) {
                item(key = "group_filter", contentType = "group_filter") {
                    GlassFilterChip(
                        label = stringResource(Res.string.local_library_group_by_source),
                        selected = groupBySource,
                        onClick = { onGroupBySourceChange(!groupBySource) },
                    )
                }
            }
        }

    }
}
@Composable
private fun LocalSeriesPosterCard(
    series: LocalSeries,
    coverPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    groupedTvFocus: Boolean = false,
) {
    val cardShape = MaterialTheme.shapes.medium
    val readFraction = remember(series.chapterCount, series.unreadCount) {
        LocalLibraryFilterPolicy.seriesReadFraction(series)
    }
    // Grouped grids bypass TvFocusableGrid, so on TV the card carries its
    // own focus indicator; ungrouped, the wrapper's itemModifier does.
    val focusState = rememberTvFocusState()
    val groupedFocusModifier = if (groupedTvFocus) {
        Modifier.then(focusState.focusModifier).tvFocusIndicator(focusState, cardShape)
    } else {
        Modifier
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = if (groupedTvFocus) focusState.scale else 1f
                scaleX = s
                scaleY = s
            }
            .clip(cardShape)
            .then(groupedFocusModifier)
            .clickable(onClick = onClick),
        shape = cardShape,
        colors = settingsGroupCardColors(),
        elevation = CardDefaults.cardElevation(defaultElevation = flatPanelElevation(1.dp)),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.7f),
            ) {
                LocalCoverBox(
                    coverPath = coverPath,
                    coverFingerprint = series.coverFingerprint,
                    // Adjacent title text carries the label; a cover
                    // description would double-announce it.
                    contentDescription = null,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxSize(),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    series.sourceName?.takeIf { it.isNotBlank() }?.let { source ->
                        LocalBadge(text = source)
                    }
                }
                if (series.missing) {
                    LocalBadge(
                        text = stringResource(Res.string.local_library_unavailable),
                        warning = true,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp),
                    )
                }
                if (!series.missing && series.unreadCount > 0) {
                    LocalBadge(
                        text = stringResource(Res.string.local_library_unread_count, series.unreadCount),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                    )
                }
            }
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    // Fixed two-line slot so 1-line titles don't ragged the grid rows.
                    modifier = Modifier.heightIn(min = 40.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(Res.string.local_library_chapters_header, series.chapterCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (readFraction > 0f && readFraction < 1f) {
                        Text(
                            text = "${(readFraction * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (readFraction > 0f && readFraction < 1f) {
                    JellyPlayLinearProgressIndicator(
                        progress = { readFraction },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalSeriesListRow(
    series: LocalSeries,
    coverPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    groupedTvFocus: Boolean = false,
    showSource: Boolean = false,
) {
    val cardShape = MaterialTheme.shapes.medium
    val readFraction = remember(series.chapterCount, series.unreadCount) {
        LocalLibraryFilterPolicy.seriesReadFraction(series)
    }
    val focusState = rememberTvFocusState()
    val groupedFocusModifier = if (groupedTvFocus) {
        Modifier.then(focusState.focusModifier).tvFocusIndicator(focusState, cardShape)
    } else {
        Modifier
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = if (groupedTvFocus) focusState.scale else 1f
                scaleX = s
                scaleY = s
            }
            .clip(cardShape)
            .then(groupedFocusModifier)
            .clickable(onClick = onClick),
        shape = cardShape,
        colors = settingsGroupCardColors(),
        elevation = CardDefaults.cardElevation(defaultElevation = flatPanelElevation(1.dp)),
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LocalCoverBox(
                coverPath = coverPath,
                coverFingerprint = series.coverFingerprint,
                contentDescription = null,
                shape = cardShape,
                decodeWidthPx = 240,
                modifier = Modifier.size(width = 52.dp, height = 74.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val chaptersText = stringResource(Res.string.local_library_chapters_header, series.chapterCount)
                val subtitleParts = buildList {
                    add(chaptersText)
                    if (!series.missing && series.unreadCount > 0) {
                        add(stringResource(Res.string.local_library_unread_count, series.unreadCount))
                    }
                    if (readFraction > 0f && readFraction < 1f) {
                        add("${(readFraction * 100).roundToInt()}%")
                    }
                    // Ungrouped rows carry no section header, so the source
                    // rides in the subtitle or same-title series collide.
                    if (showSource) {
                        series.sourceName?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
                val subtitle = subtitleParts.joinToString(" \u00B7 ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                series.authors?.takeIf { it.isNotBlank() }?.let { authors ->
                    Text(
                        text = authors,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                if (readFraction > 0f && readFraction < 1f) {
                    JellyPlayLinearProgressIndicator(
                        progress = { readFraction },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
            when {
                series.missing -> LocalBadge(
                    text = stringResource(Res.string.local_library_unavailable),
                    warning = true,
                )
                series.unreadCount > 0 -> LocalBadge(
                    text = stringResource(Res.string.local_library_unread_count, series.unreadCount),
                )
                else -> Unit
            }
        }
    }
}

@Composable
private fun LocalSectionHeader(sourceName: String?) {
    val label = sourceName?.takeIf { it.isNotBlank() }
    Text(
        text = label ?: stringResource(Res.string.local_library_source_unknown),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

private fun LocalPosterDensity.cellMinSize(): androidx.compose.ui.unit.Dp = when (this) {
    LocalPosterDensity.SMALL -> 84.dp
    LocalPosterDensity.MEDIUM -> 104.dp
    LocalPosterDensity.LARGE -> 132.dp
}

@Composable
private fun LocalContinueReadingCard(
    series: LocalSeries,
    coverPath: String?,
    onClick: () -> Unit,
    onContinueClick: () -> Unit,
    isLandscape: Boolean = false,
) {
    val cardShape = MaterialTheme.shapes.medium
    val readFraction = remember(series.chapterCount, series.unreadCount) {
        LocalLibraryFilterPolicy.seriesReadFraction(series)
    }
    Card(
        modifier = Modifier
            // Same 0.7 cover ratio as the grid; narrower in landscape so the
            // pinned rail (ungrouped) costs less scarce height.
            .width(if (isLandscape) 104.dp else 120.dp)
            .clip(cardShape)
            .clickable(onClick = onClick),
        shape = cardShape,
        colors = settingsGroupCardColors(),
        elevation = CardDefaults.cardElevation(defaultElevation = flatPanelElevation(1.dp)),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.7f),
            ) {
                LocalCoverBox(
                    coverPath = coverPath,
                    coverFingerprint = series.coverFingerprint,
                    contentDescription = null,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxSize(),
                )
                // Resume sits on the cover, clear of the title row — no more
                // title truncation or play-vs-open mis-taps. A plain
                // clickable circle (not IconButton) so the disc is exactly
                // the size drawn, inside the cover bounds.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(40.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClick = onContinueClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Tabler.Outline.PlayerPlay,
                        contentDescription = stringResource(Res.string.local_library_continue),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(Res.string.local_library_unread_count, series.unreadCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JellyPlayLinearProgressIndicator(
                        progress = { readFraction },
                        modifier = Modifier.weight(1f),
                    )
                    if (readFraction > 0f && readFraction < 1f) {
                        Text(
                            text = "${(readFraction * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

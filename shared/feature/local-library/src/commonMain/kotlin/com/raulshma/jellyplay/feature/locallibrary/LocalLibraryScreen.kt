package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Books
import com.composables.icons.tabler.outline.ChartBar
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
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.LocalJellyPlayUi
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.components.GlassFilterChip
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.Res
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_add_folder
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_clear_filters
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_clear_search
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_continue
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_continue_reading
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_dismiss
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_duration_hm
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_duration_m
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_empty_description
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_empty_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_filter_source_all
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_folder_permission_denied
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_guide_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_no_results_description
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_no_results_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_open_settings
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_picker_android_only
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_chapters
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_streak
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_stats_today
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_search_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_search_hint
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_prefix
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_source_prefix
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_unavailable
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_unread_count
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
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalJellyPlayUi.current.isTv

    var searchFieldVisible by remember { mutableStateOf(false) }
    var addFolderCandidate by remember { mutableStateOf<LocalAddFolderCandidate?>(null) }
    var folderAccessDenied by remember { mutableStateOf(false) }
    var openFilterMenu by remember { mutableStateOf<LocalLibraryFilterMenu?>(null) }

    val picker = rememberLocalFolderPicker(
        onFolderPicked = { treeUri, displayName ->
            folderAccessDenied = false
            addFolderCandidate = LocalAddFolderCandidate(treeUri, displayName)
        },
        onPermissionError = { folderAccessDenied = true },
    )

    val clearFilters: () -> Unit = {
        viewModel.setSearchQuery("")
        viewModel.setStatusFilter(LocalReadingStatusFilter.ALL)
        viewModel.setSourceFilter(null)
    }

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
                    contentDescription = stringResource(Res.string.local_library_search_cd),
                )
            }
            if (picker.isSupported) {
                IconButton(onClick = { picker.launch() }) {
                    Icon(
                        imageVector = Tabler.Outline.Plus,
                        contentDescription = stringResource(Res.string.local_library_add_folder),
                    )
                }
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Tabler.Outline.Settings,
                    contentDescription = stringResource(Res.string.local_library_open_settings),
                )
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            LocalScanStateBanner(
                scanState = state.scanState,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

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
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            state.readingStatsBadge?.let { badge ->
                LocalReadingStatsCard(
                    badge = badge,
                    onClick = onOpenReadingStats,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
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
                }
            } else {
                LocalLibraryFilterBar(
                    query = state.query,
                    sources = state.sources,
                    openMenu = openFilterMenu,
                    onOpenMenuChange = { openFilterMenu = it },
                    onStatusFilterChange = viewModel::setStatusFilter,
                    onSourceFilterChange = viewModel::setSourceFilter,
                    onSortChange = viewModel::setSort,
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
                        val columns = when (adaptiveInfo.windowSizeClass) {
                            WindowSizeClass.Compact -> 3
                            WindowSizeClass.Medium -> 4
                            WindowSizeClass.Expanded -> if (adaptiveInfo.isLandscape) 6 else 5
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (state.continueReading.isNotEmpty()) {
                                item(
                                    key = "continue_reading_section",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "continue_section",
                                ) {
                                    Column {
                                        Text(
                                            text = stringResource(Res.string.local_library_continue_reading),
                                            style = MaterialTheme.typography.titleMedium,
                                            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                                        )
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            items(
                                items = state.visibleSeries,
                                key = { it.id },
                                contentType = { "poster" },
                            ) { series ->
                                LocalSeriesPosterCard(
                                    series = series,
                                    coverPath = remember(series.coverCacheKey) { viewModel.coverPath(series.coverCacheKey) },
                                    onClick = { onOpenSeries(series.id) },
                                )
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

private enum class LocalLibraryFilterMenu { Source, Sort }

@Composable
private fun LocalReadingStatsCard(
    badge: ReadingStatsBadge,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = ShapeCache.smooth12
    Card(
        modifier = modifier
            .clip(cardShape)
            .clickable(onClick = onClick),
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
private fun LocalLibraryFilterBar(
    query: LocalLibraryQuery,
    sources: List<String>,
    openMenu: LocalLibraryFilterMenu?,
    onOpenMenuChange: (LocalLibraryFilterMenu?) -> Unit,
    onStatusFilterChange: (LocalReadingStatusFilter) -> Unit,
    onSourceFilterChange: (String?) -> Unit,
    onSortChange: (LocalLibrarySort) -> Unit,
) {
    // The overflow menus anchor to this full-width bar rather than to chips
    // inside the horizontally scrolling LazyRow: a chip's window position
    // follows the row's scroll state, which would make menu placement vary
    // with where the row happens to be scrolled to.
    Box(modifier = Modifier.fillMaxWidth()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = LocalReadingStatusFilter.entries,
                key = { it.name },
                contentType = { "status_filter" },
            ) { filter ->
                GlassFilterChip(
                    label = readingStatusLabel(filter),
                    selected = query.statusFilter == filter,
                    onClick = { onStatusFilterChange(filter) },
                )
            }

            if (sources.isNotEmpty()) {
                item(key = "source_filter", contentType = "source_filter") {
                    GlassFilterChip(
                        label = query.sourceFilter?.let { source ->
                            stringResource(Res.string.local_library_source_prefix, source)
                        } ?: stringResource(Res.string.local_library_filter_source_all),
                        selected = query.sourceFilter != null,
                        onClick = { onOpenMenuChange(LocalLibraryFilterMenu.Source) },
                    )
                }
            }

            item(key = "sort_filter", contentType = "sort_filter") {
                GlassFilterChip(
                    label = stringResource(
                        Res.string.local_library_sort_prefix,
                        librarySortLabel(query.sort),
                    ),
                    selected = query.sort != LocalLibrarySort.TITLE,
                    onClick = { onOpenMenuChange(LocalLibraryFilterMenu.Sort) },
                )
            }
        }

        if (sources.isNotEmpty()) {
            DropdownMenu(
                expanded = openMenu == LocalLibraryFilterMenu.Source,
                onDismissRequest = { onOpenMenuChange(null) },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.local_library_filter_source_all)) },
                    onClick = {
                        onOpenMenuChange(null)
                        onSourceFilterChange(null)
                    },
                )
                sources.forEach { source ->
                    DropdownMenuItem(
                        text = { Text(source) },
                        onClick = {
                            onOpenMenuChange(null)
                            onSourceFilterChange(source)
                        },
                    )
                }
            }
        }

        DropdownMenu(
            expanded = openMenu == LocalLibraryFilterMenu.Sort,
            onDismissRequest = { onOpenMenuChange(null) },
        ) {
            LocalLibrarySort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(librarySortLabel(sort)) },
                    onClick = {
                        onOpenMenuChange(null)
                        onSortChange(sort)
                    },
                )
            }
        }
    }
}
@Composable
private fun LocalSeriesPosterCard(
    series: LocalSeries,
    coverPath: String?,
    onClick: () -> Unit,
) {
    val cardShape = MaterialTheme.shapes.medium
    Card(
        modifier = Modifier
            .fillMaxWidth()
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
                    contentDescription = series.title,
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
            Text(
                text = series.title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun LocalContinueReadingCard(
    series: LocalSeries,
    coverPath: String?,
    onClick: () -> Unit,
    onContinueClick: () -> Unit,
) {
    val cardShape = MaterialTheme.shapes.medium
    val readFraction = remember(series.chapterCount, series.unreadCount) {
        LocalLibraryFilterPolicy.seriesReadFraction(series)
    }
    Card(
        modifier = Modifier.width(132.dp),
        shape = cardShape,
        colors = settingsGroupCardColors(),
        elevation = CardDefaults.cardElevation(defaultElevation = flatPanelElevation(1.dp)),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(cardShape)
                    .clickable(onClick = onClick),
            ) {
                LocalCoverBox(
                    coverPath = coverPath,
                    coverFingerprint = series.coverFingerprint,
                    contentDescription = series.title,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = series.title,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onContinueClick,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Tabler.Outline.PlayerPlay,
                            contentDescription = stringResource(Res.string.local_library_continue),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(Res.string.local_library_unread_count, series.unreadCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                )
                JellyPlayLinearProgressIndicator(
                    progress = { readFraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

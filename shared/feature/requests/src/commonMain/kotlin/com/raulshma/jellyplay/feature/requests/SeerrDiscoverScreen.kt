package com.raulshma.jellyplay.feature.requests

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Bookmark
import com.composables.icons.tabler.outline.Filter
import com.composables.icons.tabler.outline.Inbox
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.seerr.SeerrMediaCard
import com.raulshma.jellyplay.core.ui.tv.TvFocusableGrid
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_cd_filters
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_cd_saved
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_empty_subtitle
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_empty_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_feed_popular
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_feed_trending
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_feed_upcoming
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_media_movies
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_media_tv
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Which hub sheet is open (one slot — the screens' single-open discipline). */
private enum class DiscoverSheet { FILTERS, SAVED }

/**
 * The standalone Seerr discover hub: trending / popular /
 * upcoming feeds, a categorized preset (genre/studio/network/keyword) or a
 * person feed, the full filter bundle (the filters sheet) and named
 * saved-filter profiles (the saved sheet). Cards open the Seerr detail
 * exactly like the home discover rows' tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeerrDiscoverScreen(
    mediaType: String = "movie",
    category: String? = null,
    categoryId: Int = 0,
    title: String = "",
    onBack: () -> Unit,
    onNavigateToDetail: (tmdbId: Int, mediaType: String) -> Unit = { _, _ -> },
    viewModel: SeerrDiscoverViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<DiscoverSheet?>(null) }

    LaunchedEffect(mediaType, category, categoryId, title) {
        viewModel.configure(mediaType, category, categoryId, title)
    }
    LaunchedEffect(sheet) {
        if (sheet == DiscoverSheet.FILTERS) viewModel.ensureFilterOptions()
    }

    val heading = state.presetTitle.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.requests_discover_title)

    JellyPlayScreenScaffold(
        title = heading,
        onBack = onBack,
        actions = {
            IconButton(onClick = { sheet = DiscoverSheet.SAVED }) {
                Icon(
                    Tabler.Outline.Bookmark,
                    contentDescription = stringResource(Res.string.requests_discover_cd_saved),
                )
            }
            Box {
                IconButton(onClick = { sheet = DiscoverSheet.FILTERS }) {
                    Icon(
                        Tabler.Outline.Filter,
                        contentDescription = stringResource(Res.string.requests_discover_cd_filters),
                    )
                }
                if (state.params.hasActiveFilters()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 11.dp, top = 11.dp)
                            .size(8.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (!state.isPreset) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DiscoverFeedChip(
                        selected = state.feed is SeerrDiscoverFeed.Trending,
                        label = stringResource(Res.string.requests_discover_feed_trending),
                        onClick = { viewModel.setFeed(SeerrDiscoverFeed.Trending) },
                    )
                    DiscoverFeedChip(
                        selected = state.feed is SeerrDiscoverFeed.Popular,
                        label = stringResource(Res.string.requests_discover_feed_popular),
                        onClick = { viewModel.setFeed(SeerrDiscoverFeed.Popular) },
                    )
                    DiscoverFeedChip(
                        selected = state.feed is SeerrDiscoverFeed.Upcoming,
                        label = stringResource(Res.string.requests_discover_feed_upcoming),
                        onClick = { viewModel.setFeed(SeerrDiscoverFeed.Upcoming) },
                    )
                }
            }
            if (state.showsMediaTabs) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DiscoverFeedChip(
                        selected = state.mediaType == "movie",
                        label = stringResource(Res.string.requests_media_movies),
                        onClick = { viewModel.setMediaType("movie") },
                    )
                    DiscoverFeedChip(
                        selected = state.mediaType == "tv",
                        label = stringResource(Res.string.requests_media_tv),
                        onClick = { viewModel.setMediaType("tv") },
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = state.isLoading && state.items.isNotEmpty(),
                onRefresh = { viewModel.refresh() },
                modifier = Modifier.weight(1f),
            ) {
FadeThroughAnimatedContent(
    targetState = when {
        state.isLoading && state.items.isEmpty() -> "loading"
        state.error != null && state.items.isEmpty() -> "error"
        state.items.isEmpty() -> "empty"
        else -> "content"
    },
    label = "seerrDiscover",
) { extracted ->
when (extracted) {
                    "loading" -> ScreenLoadingState()
                    "error" -> ErrorScreen(
                        message = state.error ?: "",
                        onRetry = { viewModel.refresh() },
                    )
                    "empty" -> ScreenEmptyState(
                        icon = Tabler.Outline.Inbox,
                        title = stringResource(Res.string.requests_discover_empty_title),
                        description = stringResource(Res.string.requests_discover_empty_subtitle),
                    )
                    else -> DiscoverGrid(
                        state = state,
                        onItemClick = onNavigateToDetail,
                        onLoadMore = { viewModel.loadNextPage() },
                    )
                }
}
            }
        }
    }

    when (sheet) {
        DiscoverSheet.FILTERS -> SeerrDiscoverFiltersSheet(
            state = state,
            onSearchKeywords = { viewModel.searchKeywords(it) },
            onApply = { params ->
                viewModel.updateParams(params)
                sheet = null
            },
            onDismiss = { sheet = null },
        )
        DiscoverSheet.SAVED -> SeerrDiscoverSavedSheet(
            state = state,
            onSaveCurrent = { viewModel.saveCurrentFilter(it) },
            onApply = { filter ->
                viewModel.applySavedFilter(filter)
                sheet = null
            },
            onDelete = { viewModel.deleteSavedFilter(it) },
            onClearCapFlag = { viewModel.clearSavedFilterCapFlag() },
            onDismiss = { sheet = null },
        )
        null -> Unit
    }
}

@Composable
private fun DiscoverFeedChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        colors = houseFilterChipColors(),
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

/** The results grid with near-end paging (the last items approaching the viewport loads the next page). */
@Composable
private fun DiscoverGrid(
    state: SeerrDiscoverUiState,
    onItemClick: (tmdbId: Int, mediaType: String) -> Unit,
    onLoadMore: () -> Unit,
) {
    val gridState = rememberLazyGridState()
    val nearEnd by remember(state.items.size, state.endReached) {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= state.items.size - 6
        }
    }
    LaunchedEffect(nearEnd, state.endReached, state.isLoadingMore) {
        if (nearEnd && !state.endReached && !state.isLoadingMore) onLoadMore()
    }
    TvFocusableGrid(
        items = state.items,
        key = { "discover_${it.mediaType}_${it.id}" },
        columns = GridCells.Adaptive(140.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
        contentType = { "seerrCard" },
    ) { _, item, _ ->
        val wire = when (SeerrMediaKind.fromWire(item.mediaType)) {
            SeerrMediaKind.MOVIE -> "movie"
            SeerrMediaKind.TV -> "tv"
            SeerrMediaKind.UNKNOWN -> item.mediaType
        }
        SeerrMediaCard(
            item = item,
            imageUrl = item.posterUrl,
            onClick = { onItemClick(item.id, wire) },
        )
    }
}

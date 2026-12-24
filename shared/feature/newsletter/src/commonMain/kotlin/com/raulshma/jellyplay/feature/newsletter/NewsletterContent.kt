package com.raulshma.jellyplay.feature.newsletter

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.NewsletterSectionType
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer

@Composable
fun NewsletterContent(
    state: NewsletterUiState,
    viewModel: NewsletterViewModel,
    onItemClick: (MediaItem) -> Unit,
    onPlayClick: (String, String?, Long) -> Unit,
    onViewAllFreshPicks: () -> Unit = {},
    listFocusRequester: FocusRequester,
) {
    val hasAnyContent = state.recentlyAdded.isNotEmpty() ||
        state.activityDigest.isNotEmpty() ||
        state.libraryStats != null ||
        state.continueWatching.isNotEmpty() ||
        state.nextUp.isNotEmpty() ||
        state.curatedPicks.isNotEmpty()

    if (!hasAnyContent && state.loadPhase !is NewsletterLoadPhase.Loading) return

    val contentPadding = PaddingValues(bottom = 24.dp)

    // One shared scalar drives the section reveal in the draw phase
    // (ADR-0025 decisions 9/19): sections composed later after scrolling
    // render settled and own no animation state or coroutines.
    val sectionEntrance = rememberDetailEntrance()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .tvFocusGroupRestorer()
            .focusRequester(listFocusRequester),
        contentPadding = contentPadding,
    ) {
        item {
            NewsletterHeader(
                serverName = state.serverName,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            )
        }

        if (state.libraryStats != null) {
            item(key = "aggregated_stats") {
                NewsletterAggregatedStats(
                    stats = state.libraryStats,
                    recentlyAddedCount = state.recentlyAdded.size,
                    activityCount = state.activityDigest.size,
                    continueWatchingCount = state.continueWatching.size,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .detailEntrance(progress = { sectionEntrance.value }),
                )
            }
        }

        items(
            count = state.sectionOrder.size,
            key = { index -> state.sectionOrder[index].name },
            contentType = { "newsletterSection" },
        ) { index ->
            val sectionType = state.sectionOrder[index]

            val hasContent = when (sectionType) {
                NewsletterSectionType.RECENTLY_ADDED -> state.recentlyAdded.isNotEmpty()
                NewsletterSectionType.ACTIVITY_DIGEST -> state.activityDigest.isNotEmpty()
                NewsletterSectionType.LIBRARY_STATS -> false
                NewsletterSectionType.CONTINUE_WATCHING -> state.continueWatching.isNotEmpty()
                NewsletterSectionType.NEXT_UP -> state.nextUp.isNotEmpty()
                NewsletterSectionType.CURATED_PICKS -> state.curatedPicks.isNotEmpty()
            }
            if (!hasContent) return@items

            val sectionModifier = Modifier.detailEntrance(
                progress = { sectionEntrance.value },
                itemIndex = index + 1,
            )

            when (sectionType) {
                NewsletterSectionType.RECENTLY_ADDED -> {
                    NewsletterRecentlyAdded(
                        items = state.recentlyAdded,
                        imageUrlBuilder = rememberSectionPosterBuilder(state.recentlyAdded, viewModel),
                        onItemClick = onItemClick,
                        modifier = sectionModifier,
                    )
                }
                NewsletterSectionType.ACTIVITY_DIGEST -> {
                    NewsletterActivityDigest(
                        entries = state.activityDigest,
                        modifier = sectionModifier.padding(horizontal = 16.dp),
                    )
                }
                NewsletterSectionType.LIBRARY_STATS -> {}
                NewsletterSectionType.CONTINUE_WATCHING -> {
                    NewsletterContinueWatching(
                        items = state.continueWatching,
                        imageUrlBuilder = rememberSectionPosterBuilder(state.continueWatching, viewModel),
                        onItemClick = onItemClick,
                        onPlayClick = { item ->
                            onPlayClick(item.id, null, item.playbackPositionTicks ?: 0L)
                        },
                        modifier = sectionModifier,
                    )
                }
                NewsletterSectionType.NEXT_UP -> {
                    NewsletterNextUp(
                        items = state.nextUp,
                        imageUrlBuilder = rememberSectionPosterBuilder(state.nextUp, viewModel),
                        onItemClick = onItemClick,
                        modifier = sectionModifier,
                    )
                }
                NewsletterSectionType.CURATED_PICKS -> {
                    NewsletterCuratedPicks(
                        items = state.curatedPicks,
                        imageUrlBuilder = rememberSectionPosterBuilder(state.curatedPicks, viewModel),
                        backdropUrlBuilder = rememberSectionBackdropBuilder(state.curatedPicks, viewModel),
                        onItemClick = onItemClick,
                        onViewAllClick = onViewAllFreshPicks,
                        modifier = sectionModifier,
                    )
                }
            }
        }
    }
}

/**
 * The `(itemId) -> url` shape the section rows take, resolved through the
 * [items] the section itself renders so each card's URL carries that item's
 * image tag (the etag cache-buster — the row holds the [MediaItem], only its
 * id crosses this legacy seam). The id→item index is remembered off the list,
 * so a section re-render looks the URL up in O(1) instead of re-indexing.
 */
@Composable
private fun rememberSectionPosterBuilder(
    items: List<MediaItem>,
    viewModel: NewsletterViewModel,
): (String) -> String = rememberSectionUrlBuilder(items, viewModel) { viewModel.posterUrl(it) }

/** The backdrop-slot twin of [rememberSectionPosterBuilder] (the Fresh Picks featured card). */
@Composable
private fun rememberSectionBackdropBuilder(
    items: List<MediaItem>,
    viewModel: NewsletterViewModel,
): (String) -> String = rememberSectionUrlBuilder(items, viewModel) { viewModel.backdropUrl(it) }

@Composable
private fun rememberSectionUrlBuilder(
    items: List<MediaItem>,
    viewModel: NewsletterViewModel,
    urlFor: (MediaItem) -> String,
): (String) -> String {
    val byId = remember(items) { items.associateBy { it.id } }
    return remember(byId, viewModel, urlFor) {
        { id -> byId[id]?.let(urlFor) ?: viewModel.getImageUrl(id) }
    }
}

package com.raulshma.jellyplay.feature.details.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreProvider
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.feature.details.CollectionDetailScreen
import com.raulshma.jellyplay.feature.details.CastAndCrewScreen
import com.raulshma.jellyplay.feature.details.ManageMovieScreen
import com.raulshma.jellyplay.feature.details.ManageSeriesScreen
import com.raulshma.jellyplay.feature.details.MediaDetailScreen
import com.raulshma.jellyplay.feature.details.MediaInfoScreen
import com.raulshma.jellyplay.feature.details.PersonDetailScreen
import com.raulshma.jellyplay.feature.details.ReviewsScreen
import com.raulshma.jellyplay.feature.details.VideoBookmarksScreen
import com.raulshma.jellyplay.feature.details.SeerrDetailScreen
import com.raulshma.jellyplay.feature.details.rememberMediaTagHostState
import com.raulshma.jellyplay.core.ui.components.LocalMediaTags
import androidx.compose.runtime.CompositionLocalProvider

private const val MEDIA_DETAIL_STORE = "jellyplay.mediaDetailStore"

// A covered detail must keep its loaded rows until its own entry is popped.
// Limit the store override to media details so other destinations retain their existing scope.
@Composable
fun rememberMediaDetailDecorator(): NavEntryDecorator<NavKey> {
    val stores = rememberViewModelStoreProvider()
    return remember(stores) {
        NavEntryDecorator(
            onPop = { stores.clearKey(it) },
            decorate = { entry ->
                if (entry.metadata[MEDIA_DETAIL_STORE] == true) {
                    val owner = remember(entry.contentKey) { stores.getOrCreateOwner(entry.contentKey) }
                    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { entry.Content() }
                } else {
                    entry.Content()
                }
            },
        )
    }
}

fun EntryProviderScope<NavKey>.detailsSection(
    navigator: Navigator,
) {
    entry<Route.SeerrDetail> { key ->
        SeerrDetailScreen(
            tmdbId = key.tmdbId,
            mediaType = key.mediaType,
            onNavigate = { route -> navigator.navigate(route) },
            onBack = { navigator.goBack() }
        )
    }

    entry<Route.MediaDetail>(metadata = mapOf(MEDIA_DETAIL_STORE to true)) { key ->
        CompositionLocalProvider(LocalMediaTags provides rememberMediaTagHostState()) {
        MediaDetailScreen(
            itemId = key.itemId,
            onPlayClick = { itemId, mediaSourceId, startPosition, subtitleStreamIndex, audioStreamIndex ->
                navigator.navigate(
                    Route.VideoPlayer(
                        itemId = itemId,
                        mediaSourceId = mediaSourceId,
                        startPositionTicks = startPosition,
                        subtitleStreamIndex = subtitleStreamIndex,
                        audioStreamIndex = audioStreamIndex,
                    )
                )
            },
            onAudioClick = { itemId ->
                navigator.navigate(Route.AudioPlayer(itemId))
            },
            onReadClick = { itemId, jumpHref, jumpPage ->
                navigator.navigate(Route.BookReader(itemId, jumpHref, jumpPage))
            },
            onItemClick = { itemId -> navigator.navigate(Route.MediaDetail(itemId)) },
            onPersonClick = { personId -> navigator.navigate(Route.PersonDetail(personId)) },
            onNavigateToSeries = { seriesId -> navigator.navigate(Route.MediaDetail(seriesId)) },
            onManageSeries = { seriesId -> navigator.navigate(Route.ManageSeries(seriesId)) },
            onManageMovie = { itemId -> navigator.navigate(Route.ManageMovie(itemId)) },
            onNavigate = { route -> navigator.navigate(route) },
            onEditClick = { itemId -> navigator.navigate(Route.MetadataEditor(itemId)) },
            openDownloadSheetOnEntry = key.openDownloadSheet,
            onBack = { navigator.goBack() },
        )
        }
    }

    entry<Route.ManageSeries> { key ->
        ManageSeriesScreen(
            seriesId = key.seriesId,
            onBack = { navigator.goBack() },
        )
    }

    entry<Route.ManageMovie> { key ->
        ManageMovieScreen(
            itemId = key.itemId,
            onBack = { navigator.goBack() },
        )
    }

    entry<Route.MediaInfo> { key ->
        MediaInfoScreen(
            itemId = key.itemId,
            onBack = { navigator.goBack() },
        )
    }

    entry<Route.PersonDetail> { key ->
        CompositionLocalProvider(LocalMediaTags provides rememberMediaTagHostState()) {
        PersonDetailScreen(
            personId = key.personId,
            onItemClick = { itemId -> navigator.navigate(Route.MediaDetail(itemId)) },
            // Co-star tap-through: same person jump the detail cast row takes.
            onPersonClick = { personId -> navigator.navigate(Route.PersonDetail(personId)) },
            onBack = { navigator.goBack() },
            onSeerrItemClick = { tmdbId, mediaType ->
                navigator.navigate(Route.SeerrDetail(tmdbId, mediaType))
            },
            onOpenDiscover = { route -> navigator.navigate(route) },
        )
        }
    }

    entry<Route.CastAndCrew> { key ->
        CompositionLocalProvider(LocalMediaTags provides rememberMediaTagHostState()) {
        CastAndCrewScreen(
            itemId = key.itemId,
            onPersonClick = { personId -> navigator.navigate(Route.PersonDetail(personId)) },
            onBack = { navigator.goBack() },
        )
        }
    }

    entry<Route.Reviews> { key ->
        ReviewsScreen(
            itemId = key.itemId,
            onBack = { navigator.goBack() },
        )
    }

    entry<Route.VideoBookmarks> {
        VideoBookmarksScreen(
            onBack = { navigator.goBack() },
            onNavigate = { route -> navigator.navigate(route) },
        )
    }

    entry<Route.CollectionDetail> { key ->
        CollectionDetailScreen(
            collectionId = key.collectionId,
            onItemClick = { itemId -> navigator.navigate(Route.MediaDetail(itemId)) },
            onBack = { navigator.goBack() },
            onSeerrItemClick = { tmdbId, mediaType ->
                navigator.navigate(Route.SeerrDetail(tmdbId, mediaType))
            },
        )
    }
}

package com.raulshma.jellyplay.feature.library.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.raulshma.jellyplay.core.model.LibrarySectionContext
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.navigation.navigatePhotoAware
import com.raulshma.jellyplay.feature.library.FavoritesScreen
import com.raulshma.jellyplay.feature.library.LibraryScreen
import com.raulshma.jellyplay.feature.library.StudioDetailScreen

/**
 * The [LibraryScreen] wiring every library entry shares — the tab
 * ([Route.Library]), the browse deep-link ([Route.LibraryBrowse]) and the
 * section deep-link ([Route.LibrarySection]). The `HomeCallbacks` precedent,
 * bundle shape: the
 * navigator-derived lambdas are written once and remembered per navigator
 * lifetime so the screen subtree sees one stable instance instead of fresh
 * lambda allocations on every recomposition.
 */
private class LibraryEntryCallbacks(
    val onItemClick: (itemId: String, mediaType: MediaType, parentId: String?, itemName: String) -> Unit,
    val onSmartPlaylistsClick: () -> Unit,
    val onMoodPlaylistsClick: () -> Unit,
    val onPlaylistsClick: () -> Unit,
    val onOpenDownloadDetail: (itemId: String, openDownloadSheet: Boolean) -> Unit,
    val onBack: () -> Unit,
)

/** Renders [LibraryScreen] over the shared wiring; only the section entry adds [sectionContext] (and with it a back affordance — the tab and browse entries are top-level, no back). [onOpenRandomPicker] opens the shell-rooted Random Picker sheet (a remembered shell lambda — passed straight through). */
@Composable
private fun LibraryEntry(
    navigator: Navigator,
    sectionContext: LibrarySectionContext? = null,
    onOpenRandomPicker: () -> Unit = {},
) {
    val onSeerrItemClick: (Int, String) -> Unit = remember(navigator) {
        { tmdbId, mediaType -> navigator.navigate(Route.SeerrDetail(tmdbId, mediaType)) }
    }
    val onOpenDiscover: (Route.SeerrDiscover) -> Unit = remember(navigator) {
        { route -> navigator.navigate(route) }
    }
    val callbacks = remember(navigator) {
        LibraryEntryCallbacks(
            onItemClick = { itemId, mediaType, parentId, itemName ->
                navigator.navigatePhotoAware(itemId, mediaType, parentId, itemName)
            },
            onSmartPlaylistsClick = { navigator.navigate(Route.SmartPlaylists) },
            onMoodPlaylistsClick = { navigator.navigate(Route.MoodPlaylists) },
            onPlaylistsClick = { navigator.navigate(Route.Playlists) },
            onOpenDownloadDetail = { itemId, openDownloadSheet ->
                navigator.navigate(Route.MediaDetail(itemId, openDownloadSheet))
            },
            onBack = { navigator.goBack() },
        )
    }
    LibraryScreen(
        onItemClick = callbacks.onItemClick,
        onSmartPlaylistsClick = callbacks.onSmartPlaylistsClick,
        onMoodPlaylistsClick = callbacks.onMoodPlaylistsClick,
        onPlaylistsClick = callbacks.onPlaylistsClick,
        onOpenDownloadDetail = callbacks.onOpenDownloadDetail,
        sectionContext = sectionContext,
        onBack = callbacks.onBack.takeIf { sectionContext != null },
        onOpenRandomPicker = onOpenRandomPicker,
        onSeerrItemClick = onSeerrItemClick,
        onOpenDiscover = onOpenDiscover,
    )
}

fun EntryProviderScope<NavKey>.librarySection(
    navigator: Navigator,
    onOpenRandomPicker: () -> Unit = {},
) {
    entry<Route.Library> {
        LibraryEntry(navigator, onOpenRandomPicker = onOpenRandomPicker)
    }

    entry<Route.LibraryBrowse> {
        LibraryEntry(navigator, onOpenRandomPicker = onOpenRandomPicker)
    }

    entry<Route.LibrarySection> { key ->
        // Decode the route's stringly-typed mediaTypes into the domain enum once,
        // at the navigation boundary, so the VM only sees the typed context.
        val sectionContext = remember(key) {
            LibrarySectionContext(
                title = key.title,
                parentId = key.parentId,
                collectionType = key.collectionType,
                sortBy = key.sortBy,
                mediaTypes = key.mediaTypes.mapNotNull { name ->
                    runCatching { MediaType.valueOf(name) }.getOrNull()
                },
                genre = key.genre,
                tag = key.tag,
            )
        }
        LibraryEntry(navigator, sectionContext, onOpenRandomPicker = onOpenRandomPicker)
    }

    entry<Route.Favorites> {
        FavoritesScreen(
            onItemClick = { itemId, mediaType, parentId, itemName ->
                navigator.navigatePhotoAware(itemId, mediaType, parentId, itemName)
            },
            onBack = { navigator.goBack() },
        )
    }

    // Route.PhotoAlbum / Route.PhotoViewer entries live in feature/photos'
    // photosSection (appSections registers
    // it right after this builder).

    entry<Route.StudioDetail> { key ->
        StudioDetailScreen(
            studioName = key.studioName,
            onItemClick = { itemId ->
                navigator.navigate(Route.MediaDetail(itemId))
            },
            onBack = { navigator.goBack() },
            onSeerrItemClick = { tmdbId, mediaType ->
                navigator.navigate(Route.SeerrDetail(tmdbId, mediaType))
            },
            onOpenDiscover = { route -> navigator.navigate(route) },
        )
    }
}

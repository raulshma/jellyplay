package com.raulshma.jellyplay.feature.home.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.model.isPhotoType
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.navigation.navigatePhotoAware
import com.raulshma.jellyplay.feature.home.ActivityFeedScreen
import com.raulshma.jellyplay.feature.home.HomeCallbacks
import com.raulshma.jellyplay.feature.home.HomeScreen
import com.raulshma.jellyplay.feature.home.MyMediaHiddenScreen
import com.raulshma.jellyplay.feature.home.HiddenContentScreen

fun EntryProviderScope<NavKey>.homeSection(
    navigator: Navigator,
    homeMode: HomeMode = HomeMode.VIDEO,
    onModeChange: (HomeMode) -> Unit,
    playOnStrategy: HomePlayOnRedirect? = null,
    musicContent: @Composable () -> Unit,
    surpriseRequests: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
    onShortcutAction: (com.raulshma.jellyplay.core.ui.navigation.ShortcutAction) -> Unit = {},
    onOpenRandomPicker: () -> Unit = {},
) {
    entry<Route.Home> {
        // Build the callbacks once per navigator lifetime so the HomeScreen subtree
        // sees a single stable `HomeCallbacks` instance (treated as @Immutable by
        // the Compose compiler) instead of fresh lambda allocations on every
        // recomposition — eliminates cascading recompositions of the home content.
        val callbacks = remember(navigator, onShortcutAction, onOpenRandomPicker) {
            homeCallbacks(
                navigator = navigator,
                onModeChange = onModeChange,
                playOnStrategy = playOnStrategy,
                onShortcutAction = onShortcutAction,
                onOpenRandomPicker = onOpenRandomPicker,
            )
        }
        HomeScreen(
            callbacks = callbacks,
            homeMode = homeMode,
            musicContent = musicContent,
            surpriseRequests = surpriseRequests,
        )
    }

    // The route keeps its persisted NextUpExcluded name (back-stack compat);
    // the unified Hidden Content screen absorbs the former Next-Up manager.
    entry<Route.NextUpExcluded> {
        HiddenContentScreen(onBack = { navigator.goBack() })
    }

    entry<Route.MyMediaHidden> {
        MyMediaHiddenScreen(onBack = { navigator.goBack() })
    }

    entry<Route.ActivityFeed> {
        ActivityFeedScreen(
            onBack = { navigator.goBack() },
            onOpenItem = { itemId -> navigator.navigate(Route.MediaDetail(itemId)) },
        )
    }

    entry<Route.CatchUp> {
        com.raulshma.jellyplay.feature.home.CatchUpScreen(
            onBack = { navigator.goBack() },
            onOpenItem = { itemId -> navigator.navigate(Route.MediaDetail(itemId)) },
        )
    }

    entry<Route.LeavingSoon> {
        com.raulshma.jellyplay.feature.home.LeavingSoonScreen(
            onBack = { navigator.goBack() },
            onOpenItem = { itemId -> navigator.navigate(Route.MediaDetail(itemId)) },
        )
    }
}

/**
 * The home entry's ONE production [HomeCallbacks] binding, extracted off the
 * composable body (plain function, no composition) so the navigation tests
 * invoke THESE lambdas — a routing change here fails its test instead of
 * drifting silently against a hand-rolled test copy.
 */
internal fun homeCallbacks(
    navigator: Navigator,
    onModeChange: (HomeMode) -> Unit,
    playOnStrategy: HomePlayOnRedirect? = null,
    onShortcutAction: (com.raulshma.jellyplay.core.ui.navigation.ShortcutAction) -> Unit = {},
    onOpenRandomPicker: () -> Unit = {},
): HomeCallbacks {
    return HomeCallbacks(
        onItemClick = { itemId, mediaType, parentId, itemName ->
            navigator.navigatePhotoAware(itemId, mediaType, parentId, itemName)
        },
        onPlayClick = { itemId, mediaSourceId, startPosition, mediaType, parentId, itemName ->
            if (mediaType.isPhotoType) {
                navigator.navigatePhotoAware(itemId, mediaType, parentId, "")
            } else if (playOnStrategy?.playOn(
                    itemId = itemId,
                    startPositionMs = startPosition / 10_000,
                ) == true
            ) {
                // "Play On" active: fling to the connected remote session
                // instead of opening the local video player. Mirrors
                // jellyfin-web's "remote is current player" routing.
                // (Probe + fling live behind the HomePlayOnRedirect
                // seam — see its KDoc.)
            } else if (mediaType == MediaType.CHANNEL || mediaType == MediaType.LIVE_TV) {
                // Live channels must go through the live TV player (tuner
                // playback), not the generic video player. Mirrors the
                // dedicated LiveTvScreen's onChannelClick routing.
                navigator.navigate(Route.LiveTvChannelPlayer(itemId, itemName))
            } else if (mediaType == MediaType.BOOK) {
                // Books ride the reader, never the video player — the
                // same fork the downloads screen's play button makes.
                navigator.navigate(Route.BookReader(itemId))
            } else {
                navigator.navigate(Route.VideoPlayer(itemId, mediaSourceId, startPosition))
            }
        },
        onOfflineLibraryClick = { navigator.navigate(Route.OfflineLibrary) },
        onDownloadDetailClick = { itemId, openDownloadSheet ->
            navigator.navigate(Route.MediaDetail(itemId, openDownloadSheet))
        },
        onSeerrItemClick = { tmdbId, mediaType ->
            navigator.navigate(Route.SeerrDetail(tmdbId, mediaType))
        },
        onModeChange = onModeChange,
        onSearchSeerrClick = { tmdbId, mediaType ->
            navigator.navigate(Route.SeerrDetail(tmdbId, mediaType))
        },
        onSettingsSearchItemClick = { route -> navigator.navigate(route) },
        // In-feature routing (stats card → admin user detail,
        // genre chips → filtered library section) — one generic
        // Route-carrier beside the settings-search carrier above.
        onOpenRoute = { route -> navigator.navigate(route) },
        onShortcutAction = onShortcutAction,
        onOpenRandomPicker = onOpenRandomPicker,
        onNewsletterClick = { navigator.navigate(Route.Newsletter) },
        // The shortcut opens the row the highlight names — after
        // ADR-0017's split, pinned_home_sections lives on the
        // Rows & layout leaf, not the hub (the hub would land with
        // no highlight).
        onConfigureHomeLayout = { navigator.navigate(Route.HomeRowsSettings("pinned_home_sections")) },
        onConfigureLibraries = { navigator.navigate(Route.LibraryHomeSections("configure_libraries")) },
        // The announcement snackbar's Customize — the Rows & layout
        // leaf with the Home Screen Layout group open on arrival: the
        // highlight id names a home.layout row, so the group arrives
        // expanded (the same destination-state carrier the shortcut
        // above uses). The hub route stays the ordinary Home settings
        // entrance.
        onCustomizeHome = { navigator.navigate(Route.HomeRowsSettings("pinned_home_sections")) },
        onSeeAllClick = { _, libraryId, collectionType, title ->
            // Per-library "Latest X" sorts by DateLastContentAdded so a
            // compound item that just gained a child (a TV series with a
            // new episode) rises to the top — the user's mental model of
            // "Latest" (#113). The global Recently Added row
            // (libraryId == null) is reproduced by the library VM via a
            // per-folder /Items/Latest aggregation, so the DateCreated
            // sortBy here is ignored for that branch — kept only so the
            // route stays self-describing if the branch is removed.
            val sortBy = if (libraryId != null) {
                SortOption.DATE_LAST_CONTENT_ADDED.apiValue
            } else {
                SortOption.DATE_ADDED.apiValue
            }
            navigator.navigate(
                Route.LibrarySection(
                    title = title,
                    parentId = libraryId,
                    collectionType = collectionType,
                    sortBy = sortBy,
                )
            )
        },
    )
}

package com.raulshma.jellyplay.core.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins [visibleTopLevelRoutes] — the top-level-route composition fold both
 * shells render through (the former Android-shell-only test, retargeted):
 * the offline hide-set (Live TV — no offline fallback), the user's nav
 * customization (hidden items + stored order), and the three composed in that
 * order. The base set is the caller's display-order policy — the tests pass
 * the two published tables the way the Android shell does; the desktop rail
 * passes its own.
 */
class VisibleTopLevelRoutesTest {

    private val nothingHidden: Set<String> = emptySet()
    private val noOrder: List<String> = emptyList()

    private fun videoRoutes(
        hiddenNavItems: Set<String> = nothingHidden,
        navItemOrder: List<String> = noOrder,
        isOffline: Boolean = false,
        hiddenDynamicKeys: Set<String> = nothingHidden,
    ) = visibleTopLevelRoutes(
        VIDEO_TOP_LEVEL_ROUTES,
        hiddenNavItems,
        navItemOrder,
        isOffline,
        hiddenDynamicKeys,
    )

    @Test
    fun `online video mode shows the full video route set in base order when Local has roots`() {
        assertEquals(
            linkedMapOf(
                Route.Home to "Home",
                Route.Library to "Library",
                Route.Search to "Search",
                Route.LiveTv to "Live TV",
                Route.LocalLibrary to "Local",
            ),
            videoRoutes(isOffline = false),
        )
    }

    @Test
    fun `offline hides only Live TV — Local stays when configured and hides only via hiddenDynamicKeys`() {
        val routes = videoRoutes(isOffline = true)
        assertEquals(
            listOf(Route.Home, Route.Library, Route.Search, Route.LocalLibrary),
            routes.keys.toList(),
        )
        // Library deliberately stays: its grid auto-switches to the offline
        // store (#147), and Local is device-global offline (ADR-0027 D9).
        assertEquals(
            listOf(Route.Home, Route.Library, Route.Search),
            videoRoutes(
                isOffline = true,
                hiddenDynamicKeys = setOf(Route.LocalLibrary.navKey),
            ).keys.toList(),
        )
    }

    @Test
    fun `hiddenDynamicKeys hides Local even when online and reveals it once removed`() {
        val localHidden = setOf(Route.LocalLibrary.navKey)
        assertEquals(
            listOf(Route.Home, Route.Library, Route.Search, Route.LiveTv),
            videoRoutes(isOffline = false, hiddenDynamicKeys = localHidden).keys.toList(),
        )
        assertEquals(
            listOf(Route.Home, Route.Library, Route.Search, Route.LiveTv, Route.LocalLibrary),
            videoRoutes(isOffline = false, hiddenDynamicKeys = nothingHidden).keys.toList(),
        )
        assertEquals(
            listOf(Route.Home, Route.MusicBrowse, Route.Search, Route.LocalLibrary),
            visibleTopLevelRoutes(
                MUSIC_TOP_LEVEL_ROUTES,
                nothingHidden,
                noOrder,
                isOffline = false,
            ).keys.toList(),
        )
        assertEquals(
            listOf(Route.Home, Route.MusicBrowse, Route.Search),
            visibleTopLevelRoutes(
                MUSIC_TOP_LEVEL_ROUTES,
                nothingHidden,
                noOrder,
                isOffline = false,
                hiddenDynamicKeys = localHidden,
            ).keys.toList(),
        )
    }

    @Test
    fun `the music base set swaps the input — and offline leaves it untouched`() {
        val online = visibleTopLevelRoutes(
            MUSIC_TOP_LEVEL_ROUTES,
            nothingHidden,
            noOrder,
            isOffline = false,
            hiddenDynamicKeys = setOf(Route.LocalLibrary.navKey),
        )
        assertEquals(
            listOf(Route.Home, Route.MusicBrowse, Route.Search),
            online.keys.toList(),
        )
        // LiveTv is not in the music set, so the offline hide-set is a no-op.
        assertEquals(
            online.keys.toList(),
            visibleTopLevelRoutes(
                MUSIC_TOP_LEVEL_ROUTES,
                nothingHidden,
                noOrder,
                isOffline = true,
                hiddenDynamicKeys = setOf(Route.LocalLibrary.navKey),
            ).keys.toList(),
        )
    }

    @Test
    fun `user-hidden items are filtered by navKey`() {
        val routes = videoRoutes(
            hiddenNavItems = setOf(Route.Library.navKey),
        )
        assertEquals(
            listOf(Route.Home, Route.Search, Route.LiveTv, Route.LocalLibrary),
            routes.keys.toList(),
        )
    }

    @Test
    fun `stored nav order reorders while keeping unlisted routes in input order`() {
        val routes = videoRoutes(
            navItemOrder = listOf("Search", "Home"),
        )
        // Search and Home follow the stored rank; Library/LiveTv/Local were
        // never listed, so they keep their relative input order after them.
        assertEquals(
            listOf(Route.Search, Route.Home, Route.Library, Route.LiveTv, Route.LocalLibrary),
            routes.keys.toList(),
        )
    }

    @Test
    fun `offline + user-hidden + custom order compose`() {
        val routes = videoRoutes(
            hiddenNavItems = setOf(Route.Search.navKey, Route.LocalLibrary.navKey),
            navItemOrder = listOf("LiveTv", "Home"),
            isOffline = true,
        )
        // LiveTv is hidden offline despite ranking first in the stored order;
        // Library (unlisted, unhidden) keeps its input-order slot.
        assertEquals(
            listOf(Route.Home, Route.Library),
            routes.keys.toList(),
        )
        // The full offline+hidden+order combination in one map pin.
        assertEquals(
            linkedMapOf(
                Route.Home to "Home",
                Route.Library to "Library",
            ),
            routes,
        )
    }

    @Test
    fun `the list form applies the same offline-hide and hiddenDynamicKeys policies`() {
        // The desktop rail's shape: items carry more than a label, so the
        // list form filters/orders the items themselves. Offline drops ONLY
        // the LiveTv descriptor; hiddenDynamicKeys drops Local independently.
        val rail = VIDEO_TOP_LEVEL_ROUTES.keys.map { route ->
            NAV_DESTINATION_BY_ROUTE.getValue(route)
        }
        val descriptors = visibleTopLevelRoutes(
            rail,
            { it.route.navKey },
            hiddenNavItems = nothingHidden,
            navItemOrder = noOrder,
            isOffline = true,
        )
        assertEquals(
            listOf(Route.Home, Route.Library, Route.Search, Route.LocalLibrary),
            descriptors.map { it.route },
        )
        val onlineNoRoots = visibleTopLevelRoutes(
            rail,
            { it.route.navKey },
            hiddenNavItems = nothingHidden,
            navItemOrder = noOrder,
            isOffline = false,
            hiddenDynamicKeys = setOf(Route.LocalLibrary.navKey),
        )
        assertEquals(
            listOf(Route.Home, Route.Library, Route.Search, Route.LiveTv),
            onlineNoRoots.map { it.route },
        )
    }
}

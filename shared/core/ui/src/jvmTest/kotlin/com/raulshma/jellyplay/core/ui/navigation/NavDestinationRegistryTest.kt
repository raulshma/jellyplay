package com.raulshma.jellyplay.core.ui.navigation

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * Pins the [NAV_DESTINATIONS] registry — the one home for destination facts.
 * The registry is what both shells render icons/labels/groups from, and the
 * persisted-vocabulary table is derived from it, so a route appearing in the
 * customization UI without a registry row (or with a duplicate key) must fail
 * here, not drift silently in a shell.
 */
class NavDestinationRegistryTest {

    @Test
    fun registryCoversEveryCustomizableRouteExactlyOnce() {
        assertEquals(
            CUSTOMIZABLE_TOP_LEVEL_ROUTES.toSet(),
            NAV_DESTINATIONS.map { it.route }.toSet(),
            "every customizable top-level route needs exactly one registry row",
        )
        assertEquals(
            NAV_DESTINATIONS.size,
            NAV_DESTINATIONS.map { it.route }.distinct().size,
            "registry rows must be route-distinct",
        )
    }

    @Test
    fun registryKeysMatchThePersistedNavKeyVocabulary() {
        // NAV_KEYS_BY_ROUTE is derived from the registry; pin the join so a
        // registry edit can never silently re-key an existing install's
        // stored hiddenNavItems/navItemOrder.
        NAV_DESTINATIONS.forEach { destination ->
            assertEquals(destination.key, destination.route.navKey, "registry key must equal ${destination.route::class.simpleName}.navKey")
        }
    }

    @Test
    fun registryKeysAndRailLabelsAreUnique() {
        assertEquals(
            NAV_DESTINATIONS.size,
            NAV_DESTINATIONS.map { it.key }.distinct().size,
            "persisted keys must be unique",
        )
        assertEquals(
            NAV_DESTINATIONS.size,
            NAV_DESTINATIONS.map { it.railLabel }.distinct().size,
            "rail labels must be unique",
        )
    }

    @Test
    fun lookupResolvesEveryRegistryRow() {
        NAV_DESTINATIONS.forEach { destination ->
            assertEquals(destination, NAV_DESTINATION_BY_ROUTE[destination.route])
        }
    }

    @Test
    fun navIconResolvesForEveryRegistryRoute() {
        // The icon fallback is only for non-registered (detail) routes; a
        // registered route rendering the fallback Home icon would be the
        // silent-mislabel drift this registry killed.
        NAV_DESTINATIONS.forEach { destination ->
            assertEquals(
                destination.icon,
                destination.route.navIcon,
                "${destination.route::class.simpleName} must render its registry icon",
            )
        }
    }

    @Test
    fun everyTopLevelTableRouteHasARegistryRow() {
        // (a), core half: the per-shell tables below carry membership/order
        // only — their labels DERIVE from the registry via topLevelLabel,
        // which errors on an unregistered route. The belt-and-braces check
        // keeps the failure message pointed at the offending route. (The
        // desktop rail's half of this assertion lives in
        // apps/desktop's DesktopRailRegistryContractTest — the desktop rail
        // list is invisible to this test set because the module graph runs
        // desktop → core:ui, never the reverse.)
        (VIDEO_TOP_LEVEL_ROUTES.keys + MUSIC_TOP_LEVEL_ROUTES.keys).forEach { route ->
            assertTrue(
                route in NAV_DESTINATION_BY_ROUTE,
                "${route::class.simpleName} appears in a top-level route table but has no NAV_DESTINATIONS row",
            )
        }
    }

    @Test
    fun topLevelGroupFlags_pinPerSurfaceMembershipAndOrder() {
        // VIDEO_TOP_LEVEL_ROUTES / MUSIC_TOP_LEVEL_ROUTES are DERIVED from the
        // rows' topLevelGroups flags now, so the flags — not the published
        // tables — are the source of truth: pin them row by row (RouteClassificationTest
        // separately pins that the derivation lands on the published order),
        // and pin the per-surface positions dense so a future row can't leave
        // a silent gap or collide on the same position.
        val expectedFlags = mapOf(
            Route.Home to mapOf(TopLevelGroup.Video to 0, TopLevelGroup.Music to 0),
            Route.Library to mapOf(TopLevelGroup.Video to 1),
            Route.Search to mapOf(TopLevelGroup.Video to 2, TopLevelGroup.Music to 2),
            Route.LiveTv to mapOf(TopLevelGroup.Video to 3),
            Route.MusicBrowse to mapOf(TopLevelGroup.Music to 1),
            Route.LocalLibrary to mapOf(TopLevelGroup.Video to 4, TopLevelGroup.Music to 3),
        )
        NAV_DESTINATIONS.forEach { row ->
            assertEquals(
                expectedFlags[row.route] ?: emptyMap(),
                row.topLevelGroups,
                "${row.route::class.simpleName} carries unexpected topLevelGroups flags",
            )
        }
        TopLevelGroup.entries.forEach { group ->
            val positions = NAV_DESTINATIONS.mapNotNull { it.topLevelGroups[group] }.sorted()
            assertEquals(
                List(positions.size) { it },
                positions,
                "$group positions must be dense 0..n-1 — a gap or duplicate breaks the derived order",
            )
        }
    }

    @Test
    fun primarySurfaces_pinPerSurfacePlacement() {
        // The placement descriptor is what the TV drawer candidates, the
        // desktop rail eligibility filter and the customization row fork
        // derive from, so pin every row's effective set against today's
        // behavior: bar tabs are primary everywhere; rail-only destinations
        // default to the rail; Shortcuts is the one explicit deviation
        // (TV-drawer primary, never a phone-bar tab).
        val everywhere = setOf(
            NavPrimarySurface.PhoneBar,
            NavPrimarySurface.TvDrawer,
            NavPrimarySurface.DesktopRail,
        )
        val railOnly = setOf(NavPrimarySurface.DesktopRail)
        val expectedPlacements = mapOf(
            Route.Home to everywhere,
            Route.Library to everywhere,
            Route.Search to everywhere,
            Route.LiveTv to everywhere,
            Route.MusicBrowse to everywhere,
            Route.LocalLibrary to everywhere,
            Route.Shortcuts to setOf(NavPrimarySurface.TvDrawer, NavPrimarySurface.DesktopRail),
            Route.Downloads to railOnly,
            Route.Newsletter to railOnly,
            Route.WatchProgressHeatmap to railOnly,
            Route.SyncPlay to railOnly,
            Route.Requests to railOnly,
            Route.UpcomingCalendar to railOnly,
            Route.ArrQueue to railOnly,
            Route.ActivityFeed to railOnly,
            Route.SeerrDiscover() to railOnly,
            Route.Settings to railOnly,
            Route.AdminDashboard to railOnly,
            Route.CatchUp to railOnly,
            Route.LeavingSoon to railOnly,
        )
        NAV_DESTINATIONS.forEach { row ->
            assertEquals(
                expectedPlacements[row.route],
                row.primarySurfaces,
                "${row.route::class.simpleName} carries unexpected primarySurfaces",
            )
        }
        // Exactly one row deviates from the derived default — a second
        // explicit placement must be a conscious registry decision.
        assertEquals(
            setOf(Route.Shortcuts),
            NAV_DESTINATIONS.filter { it.topLevelGroups.isEmpty() && NavPrimarySurface.TvDrawer in it.primarySurfaces }
                .map { it.route }.toSet(),
            "only Shortcuts may be TV-drawer primary without being a bar tab",
        )
    }

    @Test
    fun hiddenOfflineFlags_pinTheOfflineHideSet() {
        // The offline hide-set derives from these flags now (visibleTopLevelRoutes
        // and the shortcut catalog both read them), so the flag set is pinned row
        // by row: exactly LiveTv lacks an offline fallback — a second flag must
        // be a conscious registry decision.
        assertEquals(
            listOf(Route.LiveTv),
            NAV_DESTINATIONS.filter { it.hiddenOffline }.map { it.route },
            "exactly LiveTv may be hiddenOffline — a second row needs an offline-fallback rationale",
        )
    }

    @Test
    fun railOrderPresenceEqualsDesktopRailPlacement() {
        // The desktop rail derives its items from the rows' railOrder
        // positions, so the presence of an order IS the rail membership: a
        // DesktopRail-placed row without an order would silently drop off the
        // rail, and an ordered row without the placement is dead order data.
        // (The exact sequence is apps/desktop's DesktopRailRegistryContractTest
        // pin — this module cannot see that derivation.)
        val ordered = NAV_DESTINATIONS.filter { it.railOrder != null }.map { it.route }.toSet()
        val railPlaced = NAV_DESTINATIONS
            .filter { NavPrimarySurface.DesktopRail in it.primarySurfaces }
            .map { it.route }.toSet()
        assertEquals(
            railPlaced,
            ordered,
            "railOrder presence must equal the DesktopRail placement set — " +
                "a placed row without an order drops off the rail, an order without the placement is dead data",
        )
    }

    @Test
    fun railOrderPositionsAreDense() {
        // Same density rule as topLevelGroups: the rail's derived order sorts
        // these positions, so a gap or duplicate would silently re-order or
        // collide on the rail.
        val positions = NAV_DESTINATIONS.mapNotNull { it.railOrder }.sorted()
        assertEquals(
            List(positions.size) { it },
            positions,
            "railOrder positions must be dense 0..n-1 — a gap or duplicate breaks the derived rail order",
        )
    }

    @Test
    fun everyLabelOverrideTargetsARegisteredRoute() {
        // (b): an override whose key has no registry row would be dead at
        // best and a silent re-label of a route the registry doesn't know at
        // worst — topLevelLabel errors before the override is ever consulted,
        // but this pins the contract at the table itself.
        TOP_LEVEL_LABEL_OVERRIDES.keys.forEach { route ->
            assertTrue(
                route in NAV_DESTINATION_BY_ROUTE,
                "${route::class.simpleName} has a TOP_LEVEL_LABEL_OVERRIDES entry but no NAV_DESTINATIONS row",
            )
        }
    }

    @Test
    fun labelOverridesOnlyTargetKnownTopLevelRoutes() {
        // (c): TOP_LEVEL_LABEL_OVERRIDES feeds topLevelLabel, which only the
        // phone/TV top-level tables resolve through (the desktop rail reads
        // the registry railLabel directly), so an override keyed to a route no
        // table renders is dead configuration that must not accumulate.
        TOP_LEVEL_LABEL_OVERRIDES.keys.forEach { route ->
            assertTrue(
                route in ALL_TOP_LEVEL_ROUTE_KEYS,
                "${route::class.simpleName} has a TOP_LEVEL_LABEL_OVERRIDES entry but appears in no top-level route table",
            )
        }
    }
}

package com.raulshma.jellyplay.core.ui.navigation

/**
 * The offline hide-set — the [NAV_DESTINATIONS] rows whose destination has no
 * offline fallback ([NavDestination.hiddenOffline]), as persisted navKeys.
 * The fact's ONE owner is the registry row; this derivation is the only
 * consumer shape the nav-bar fold needs.
 */
private val offlineHiddenNavKeys: Set<String> =
    NAV_DESTINATIONS.filter { it.hiddenOffline }.map { it.route.navKey }.toSet()

/**
 * The top-level-route composition policy every browse shell renders through —
 * the former Android-shell-only `visibleTopLevelRoutes` fold, now shared:
 *
 *  1. the caller picks the BASE SET — the shell's own display-order policy
 *     (Android: the homeMode-selected [VIDEO_TOP_LEVEL_ROUTES] /
 *     [MUSIC_TOP_LEVEL_ROUTES] bar set; desktop: the full
 *     `DESKTOP_RAIL_ROUTES` rail). Membership+order tables stay per-shell;
 *  2. while offline, the destinations with no offline fallback are hidden
 *     (the registry rows' [NavDestination.hiddenOffline] flag — [Route.LiveTv]
 *     today: live streams always degrade to a dead-end ErrorScreen; Library
 *     is NOT hidden here, its grid auto-switches to the offline store, and
 *     Home/Search/Shortcuts/MusicBrowse all keep offline paths);
 *  3. the caller's runtime state hides dynamic destinations via
 *     [hiddenDynamicKeys] (e.g. `Route.LocalLibrary.navKey` while 0 roots are
 *     configured — ADR-0027 D9);
 *  4. the user's nav customization filters (hidden items, which may include
 *     the offline hide-set and dynamic keys) and reorders (stored nav-item
 *     order) the remainder.
 *
 * Keys are [Route.navKey] literals (never `simpleName`, which R8 obfuscates).
 * Two shapes, mirroring [applyNavCustomization]'s dual form: the map form for
 * shells whose items are route→label (Android's bottom bar/drawer), the list
 * form for shells whose items carry more than a label (the desktop rail's
 * [NavDestination] descriptors).
 */
fun visibleTopLevelRoutes(
    baseRoutes: Map<Route, String>,
    hiddenNavItems: Set<String>,
    navItemOrder: List<String>,
    isOffline: Boolean,
    hiddenDynamicKeys: Set<String> = emptySet(),
): LinkedHashMap<Route, String> {
    val offlineHidden = if (isOffline) offlineHiddenNavKeys else emptySet()
    return applyNavCustomization(baseRoutes, hiddenNavItems + offlineHidden + hiddenDynamicKeys, navItemOrder)
}

/** List form of the map-based fold — see the map form's KDoc. */
fun <T> visibleTopLevelRoutes(
    baseRoutes: List<T>,
    keyOf: (T) -> String,
    hiddenNavItems: Set<String>,
    navItemOrder: List<String>,
    isOffline: Boolean,
    hiddenDynamicKeys: Set<String> = emptySet(),
): List<T> {
    val offlineHidden = if (isOffline) offlineHiddenNavKeys else emptySet()
    return applyNavCustomization(baseRoutes, keyOf, hiddenNavItems + offlineHidden + hiddenDynamicKeys, navItemOrder)
}

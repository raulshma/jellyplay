package com.raulshma.jellyplay.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import com.raulshma.jellyplay.PlayOnViewModel
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Wifi
import com.composables.icons.tabler.outline.WifiOff
import com.raulshma.jellyplay.R
import com.raulshma.jellyplay.core.data.playback.ShellAudioSurface
import com.raulshma.jellyplay.core.designsystem.theme.Dimensions
import com.raulshma.jellyplay.core.designsystem.theme.backgroundBrush
import com.raulshma.jellyplay.core.ui.components.ScrollDirectionVisibility
import com.raulshma.jellyplay.core.ui.components.clearFloatingNav
import com.raulshma.jellyplay.core.ui.navigation.ALL_TOP_LEVEL_ROUTE_KEYS
import com.raulshma.jellyplay.core.ui.navigation.NavigationState
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.navigation.navIcon
import com.raulshma.jellyplay.core.ui.tv.TvScaffold
import com.raulshma.jellyplay.feature.shell.navigation.ShellHostHooks
import com.raulshma.jellyplay.navigation.components.ExpressiveFloatingNavigationBar
import com.raulshma.jellyplay.navigation.components.MoreToggleIcon
import androidx.tv.material3.MaterialTheme as TvMaterial3Theme
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme

/**
 * The shell-wide parameter bundle (the HomeCallbacks / MusicNavActions
 * idiom): the nav plumbing MainContent drills identically into all three
 * layout branches — [TvContent], [PhoneContent], [FullScreenContent] — and
 * that every branch forwards to [MainNavDisplay]. Extracted from the former
 * ~20-parameter composables so each branch takes this one @Immutable value
 * plus its genuinely layout-specific state.
 *
 * A constructor-arg bundle, not an interface: MainContent builds it inline
 * from locals it already holds, without any member-name shadowing. Every
 * field is a remembered/stable value or a Compose-memoized lambda, so the
 * data class compares equal across recompositions and the branches stay
 * skippable. The per-section hook values (logout, home mode, the audio
 * pair, …) deliberately live ONLY on [shellHost] — carrying them here too
 * duplicated ShellHostHooks byte-identically; branches read them through
 * the bundle. This carries UI wiring only — the session
 * policy it participates in (onLogout → ShellSessionController) stays
 * per-shell.
 */
@Immutable
data class ShellNavParams(
    val navigationState: NavigationState,
    /** The selected top-level tab, read once per MainContent recomposition. */
    val currentTopLevel: NavKey,
    /** Pure fold (core/ui VisibleTopLevelRoutes): the active route→label map. */
    val activeTopLevelRoutes: LinkedHashMap<Route, String>,
    val navigator: Navigator,
    /** Hoisted in MainContent so saveable state survives layout-branch switches. */
    val saveableStateHolder: SaveableStateHolder,
    val entryDecorator: NavEntryDecorator<NavKey>,
    /** Play On controller — MainContent's single construction site. */
    val playOn: PlayOnViewModel,
    /**
     * The shell-host hooks behind the shared section graph — built once in
     * MainContent from the activity-scoped MainViewModel, so no type below
     * this bundle names that ViewModel. The sections' hook values are read
     * through its groups (shellHost.audio.onNowPlayingClick, …).
     */
    val shellHost: ShellHostHooks,
)

/**
 * TV form-factor layout:_TV Material3 theme + [TvNavigationDrawer] host wrapping a single
 * [MainNavDisplay]. Extracted from [MainContent] so the per-form-factor scaffolding stays
 * isolated and the orchestrator stays a clean when-branch picker.
 */
@Composable
internal fun TvContent(
    shellParams: ShellNavParams,
    tvDrawerState: androidx.tv.material3.DrawerState,
    tvDrawerListState: androidx.compose.foundation.lazy.LazyListState,
    libraryFolders: List<com.raulshma.jellyplay.core.model.LibraryFolder>,
    tvOverscan: com.raulshma.jellyplay.core.model.TvOverscan,
    hiddenNavItems: Set<String> = emptySet(),
    navItemOrder: List<String> = emptyList(),
    nowPlayingEnabled: Boolean,
    showMiniPlayer: Boolean,
    audioPlaybackManager: ShellAudioSurface,
    onDismissMiniPlayer: () -> Unit,
) {
    val navigationState = shellParams.navigationState
    val currentTopLevel = shellParams.currentTopLevel
    val activeTopLevelRoutes = shellParams.activeTopLevelRoutes
    val navigator = shellParams.navigator
    val onNowPlayingClick = shellParams.shellHost.audio.onNowPlayingClick
    val audioTitle by audioPlaybackManager.title.collectAsStateWithLifecycle()
    val nowPlayingTitle = audioTitle.takeIf { nowPlayingEnabled }
    TvMaterial3Theme(
        colorScheme = tvDarkColorScheme(
            background = MaterialTheme.colorScheme.background,
            surface = MaterialTheme.colorScheme.surfaceContainer,
            onBackground = MaterialTheme.colorScheme.onSurface,
            onSurface = MaterialTheme.colorScheme.onSurface,
            primary = MaterialTheme.colorScheme.primary,
            onPrimary = MaterialTheme.colorScheme.onPrimary,
            secondary = MaterialTheme.colorScheme.secondary,
            onSecondary = MaterialTheme.colorScheme.onSecondary,
            border = MaterialTheme.colorScheme.outline,
            borderVariant = MaterialTheme.colorScheme.outlineVariant,
        )
    ) {
        // The overscan safe area: TvScaffold is the one wrapper of
        // ALL TV chrome (drawer + screens + mini-player), so the calibration
        // applies here once. Full-screen routes (the video/live players,
        // onboarding, …) never compose through this branch — MainContent
        // routes them to FullScreenContent's bare Box — so playback surfaces
        // stay edge-to-edge by construction.
        TvScaffold(overscan = tvOverscan) {
            val tvCurrentRoute = navigationState.backStacks[currentTopLevel]?.lastOrNull()
            val tvIsSubPage = tvCurrentRoute != null && tvCurrentRoute !in activeTopLevelRoutes.keys

            // Hoist the nav-item list so it is only reallocated when the route
            // set changes, not on every MainContent recomposition (which fires
            // frequently — it reads audio title/artist/artwork for the mini-
            // player). Re-running .map{} here would allocate a fresh list + N
            // fresh TvNavItem instances each time, invalidating the drawer.
            // Shortcuts is not a top-level tab on phone (it lives in the
            // ⋮ overflow); the TV drawer has no overflow, so tvPrimaryRoutes
            // derives it from the registry's placement descriptor
            // (NavPrimarySurface.TvDrawer) and ranks it by the stored nav
            // order like every other item.
            val shortcutsLabel = stringResource(R.string.menu_shortcuts)
            val primaryNavItems = remember(activeTopLevelRoutes, shortcutsLabel, hiddenNavItems, navItemOrder) {
                tvPrimaryRoutes(
                    baseRoutes = activeTopLevelRoutes.keys.toList(),
                    hiddenNavItems = hiddenNavItems,
                    navItemOrder = navItemOrder,
                ).map { route ->
                    TvNavItem(
                        route = route,
                        // The base routes' labels arrive pre-resolved inside
                        // activeTopLevelRoutes; the placement extras ride
                        // outside that map, so Shortcuts resolves its label
                        // HERE — per-destination presentation (a localized
                        // resource; the registry railLabels are English
                        // constants), not placement eligibility, which is why
                        // it stays at the call site instead of the registry.
                        label = if (route == Route.Shortcuts) {
                            shortcutsLabel
                        } else {
                            activeTopLevelRoutes.getValue(route)
                        },
                        icon = route.navIcon,
                    )
                }
            }
            TvNavigationDrawer(
                primaryItems = primaryNavItems,
                libraryFolders = libraryFolders,
                currentTopLevel = currentTopLevel,
                isSubPage = tvIsSubPage,
                onNavigate = { navigator.navigate(it) },
                onBack = { navigator.goBack() },
                drawerState = tvDrawerState,
                drawerListState = tvDrawerListState,
                currentRoute = tvCurrentRoute,
                nowPlayingTitle = nowPlayingTitle,
                nowPlayingEnabled = nowPlayingEnabled,
                onNowPlayingClick = onNowPlayingClick,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    MainNavDisplay(shellParams = shellParams)
                    // TV mini-player transport: the drawer's "Now Playing" row only opens the
                    // full player, so without this overlay backgrounded audio has no D-pad-
                    // reachable pause/skip/close bar on TV. The components are already TV-aware
                    // (MiniPlayer applies tvFocusIndicator); this is the host
                    // wiring gap for TV navigation.
                    if (showMiniPlayer) {
                        AppMiniPlayerHost(
                            audioPlaybackManager = audioPlaybackManager,
                            title = audioTitle,
                            onNowPlayingClick = onNowPlayingClick,
                            onDismissMiniPlayer = onDismissMiniPlayer,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Phone (and large-screen NavigationRail) layout: [NavigationSuiteScaffold] hosting
 * [MainNavDisplay] with floating mini-player(s) and the [ExpressiveFloatingNavigationBar].
 * All scroll-coupled bottom-nav state is owned here.
 */
@Composable
internal fun PhoneContent(
    shellParams: ShellNavParams,
    isAudioPlayerScreen: Boolean,
    isExpanded: Boolean,
    bottomNavScrollVisibility: ScrollDirectionVisibility,
    hideBottomNavOnScroll: Boolean,
    bottomNavOffsetHeightPx: androidx.compose.runtime.MutableFloatState,
    showMiniPlayer: Boolean,
    audioPlaybackManager: ShellAudioSurface,
    audioItemId: String?,
    onDismissMiniPlayer: () -> Unit,
    animatedNavBarColorState: State<Color>,
    showNavBarLabels: Boolean,
    offlineMode: com.raulshma.jellyplay.core.model.OfflineMode = com.raulshma.jellyplay.core.model.OfflineMode.ONLINE,
    isGoingOnline: Boolean = false,
    downloadCount: Int = 0,
    /** The user's resolved overflow shortcuts (MainContent resolves; this wiring clicks). */
    overflowShortcuts: List<com.raulshma.jellyplay.core.ui.navigation.ResolvedShortcut> = emptyList(),
    /** Increments when a shortcut (or elsewhere) requests the Play On device sheet. */
    playOnOpenRequests: Int = 0,
) {
    val navigationState = shellParams.navigationState
    val currentTopLevel = shellParams.currentTopLevel
    val activeTopLevelRoutes = shellParams.activeTopLevelRoutes
    val navigator = shellParams.navigator
    val playOn = shellParams.playOn
    val onNowPlayingClick = shellParams.shellHost.audio.onNowPlayingClick
    val systemNavBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // Play On (cast-to-Jellyfin-session) lives at the app shell so the mini
    // transport persists across tabs. The controller is the parameter
    // threaded from MainContent's single construction site — this wiring
    // (mini bar + device sheet), MainNavDisplay's companion entry and the
    // Home redirect all read that one instance; nothing resolves it here.
    // uiState is the LOW-FREQUENCY slice only (connection, metadata,
    // play/pause): the per-tick position/duration/volume streams pass to the
    // mini bar as narrow flows and are collected at its leaf sliders, so the
    // ~1 Hz cast position tick does not recompose this whole shell scope.
    val playOnState by playOn.uiState.collectAsStateWithLifecycle()
    var showPlayOnSheet by remember { mutableStateOf(false) }
    val playOnContext = LocalContext.current
    // Current top-of-stack route — hides the persistent Play On mini bar
    // while its full-screen companion is open (avoid a bar floating over its own
    // expanded view).
    val currentRoute = navigationState.backStacks[navigationState.topLevelRoute.value]?.lastOrNull()
    val isPlayOnCompanionOpen = currentRoute is Route.PlayOnCompanion
    // The floating nav bar paints only at a tab root (V-05): on pushed routes
    // (detail, settings, album, admin…) it covered primary content while
    // showing a stale selected tab. Pushed routes also drop the clearance
    // reservation shell-wide via LocalFloatingNavPresent (MainContent gates
    // on this same predicate), so content gets the full height.
    val isTopLevelRoute = (currentRoute as? Route)?.let { it in ALL_TOP_LEVEL_ROUTE_KEYS } == true
    val showFloatingNav = !isExpanded && isTopLevelRoute
    // Arriving on any route starts with the bar shown (V-04): the
    // hide-on-scroll state must not leak across pushes/deeplinks, where
    // taps at the bar's coordinates would land on the content beneath it.
    androidx.compose.runtime.LaunchedEffect(currentRoute) {
        bottomNavScrollVisibility.resetToVisible()
    }
    androidx.compose.runtime.LaunchedEffect(showPlayOnSheet) {
        if (showPlayOnSheet) playOn.startDiscovery(playOnContext)
    }
    // Header-shortcut Play On requests land here (the sheet state lives in
    // this scope; the shell handler only bumps the counter).
    androidx.compose.runtime.LaunchedEffect(playOnOpenRequests) {
        if (playOnOpenRequests > 0) showPlayOnSheet = true
    }

    // Global "More" overflow — a DotsVertical toggle docked in the nav bar
    // (both Classic and Expressive styles) that expands an animated list of
    // destinations upward, so Settings/Downloads/SyncPlay/Play On are reachable
    // from anywhere. The expanded items render as an overlay above the
    // nav bar (see OverflowMenuItems / OverflowMenuScrim below).
    var isOverflowExpanded by remember { mutableStateOf(false) }
    val onOverflowToggle: (Boolean) -> Unit = { isOverflowExpanded = it }
    // Close the overflow on system/gesture back instead of navigating. Registered
    // only while the menu is open, so when it's disabled the global handler at
    // the call site (back = goBack / exit) takes over again. This also gives the
    // predictive-back system a real OnBackInvokedCallback for the overlay, which
    // stops the back-gesture preview indicator from freezing mid-screen when the
    // scrim's full-screen clickable intercepts the edge swipe.
    BackHandler(enabled = isOverflowExpanded) { isOverflowExpanded = false }
    // The overlay belongs to the destination it was opened on: any tab switch
    // or back-stack push/pop dismisses it, so it never floats over a screen
    // the user already navigated to.
    LaunchedEffect(currentTopLevel, currentRoute) {
        isOverflowExpanded = false
    }

    // The customized overflow entries: resolved shortcuts folded with this
    // scope's click wiring + the shared decoration fold (OverflowShortcutDecoration
    // — the offline icon/label/progress trio, downloads badge, highlight and
    // menu-dismiss policy). Remembered on every captured input — the build-site
    // half of the @Immutable OverflowMenuItem convention (the ShellNavParams
    // idiom): without it the list identity changed on every PhoneContent
    // recomposition (audio ticks, nav color) and re-executed every pill entry.
    // The closures stay live between rebuilds: isOverflowExpanded is captured
    // through its delegate, and navigator/shortcutActions are identity-stable.
    // The action EXECUTION is the shell's ShortcutActionSurface
    // (shellHost.home.shortcutActions) — the same dispatcher the header dock
    // uses; the only per-action nuance left here is the going-online re-tap
    // guard, which reads presentation state this scope owns.
    val isOfflineActive = offlineMode != com.raulshma.jellyplay.core.model.OfflineMode.ONLINE
    val shortcutActions = shellParams.shellHost.home.shortcutActions
    val overflowEntries = remember(
        overflowShortcuts,
        isOfflineActive,
        isGoingOnline,
        downloadCount,
        navigator,
        shortcutActions,
    ) {
        overflowShortcuts.map { shortcut ->
            val closeMenu = { isOverflowExpanded = false }
            val decoration = overflowShortcutDecoration(
                target = shortcut.target,
                isOfflineActive = isOfflineActive,
                isGoingOnline = isGoingOnline,
                downloadCount = downloadCount,
            )
            com.raulshma.jellyplay.navigation.components.OverflowMenuItem(
                key = shortcut.id,
                shortcut = shortcut,
                onClick = {
                    if (decoration.closesMenu) closeMenu()
                    when (val target = shortcut.target) {
                        is com.raulshma.jellyplay.core.ui.navigation.ShortcutCatalogTarget.Screen ->
                            navigator.navigate(target.route)
                        is com.raulshma.jellyplay.core.ui.navigation.ShortcutCatalogTarget.Action -> {
                            // Guard re-taps while the offline→online transition is
                            // in flight (the spinner pill is already up — a second
                            // tap would flip the direction mid-flight).
                            if (target.action != com.raulshma.jellyplay.core.ui.navigation.ShortcutAction.TOGGLE_OFFLINE ||
                                !isGoingOnline
                            ) {
                                shortcutActions.execute(target.action)
                            }
                        }
                    }
                },
                iconOverride = when (decoration.iconSlot) {
                    OverflowOfflineIcon.Wifi -> Tabler.Outline.Wifi
                    OverflowOfflineIcon.WifiOff -> Tabler.Outline.WifiOff
                    null -> null
                },
                labelOverrideRes = decoration.labelOverrideRes,
                badgeCount = decoration.badgeCount,
                isHighlighted = decoration.isHighlighted,
                isProgressing = decoration.isProgressing,
            )
        }
    }

    // When hide-on-scroll is disabled, keep the nav bar permanently visible
        //. The nestedScrollConnection is still constructed so its
        // identity stays stable, but it is only attached to the tree when the
        // setting is on.
        androidx.compose.runtime.LaunchedEffect(hideBottomNavOnScroll) {
            if (!hideBottomNavOnScroll) bottomNavScrollVisibility.resetToVisible()
        }
        val nestedScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val delta = available.y
                    // The policy (15px dead zone, hide on scroll-down / show
                    // on scroll-up, no at-top rule, no per-update gate) lives
                    // in the shared ScrollDirectionVisibility; this connection
                    // is only the feed.
                    bottomNavScrollVisibility.onScrollDelta(delta)
                    return Offset.Zero
                }
            }
        }

        NavigationSuiteScaffold(
            navigationSuiteType = if (!isExpanded) NavigationSuiteType.None else NavigationSuiteType.NavigationRail,
            navigationItems = {
                activeTopLevelRoutes.forEach { (route, label) ->
                    // Wrap in key(route) so per-item slot identity survives
                    // route reordering instead of being positional only.
                    androidx.compose.runtime.key(route) {
                        NavigationSuiteItem(
                            selected = route == currentTopLevel,
                            onClick = { navigator.navigate(route) },
                            icon = { NavIcon(route, label, selected = route == currentTopLevel) },
                            label = { Text(label) },
                        )
                    }
                }
                // Tablet NavigationRail has no floating nav bar, so the "More"
                // overflow toggle that phones carry in the nav bar is absent
                // here. Append it as a rail item so Settings/Downloads/SyncPlay/
                // Play On/Shortcuts/Surprise/Offline stay reachable.
                // On phones navigationSuiteType is None, so this never renders.
                if (isExpanded) {
                    NavigationSuiteItem(
                        selected = isOverflowExpanded,
                        onClick = { onOverflowToggle(!isOverflowExpanded) },
                        icon = {
                            MoreToggleIcon(
                                isExpanded = isOverflowExpanded,
                                tint = androidx.compose.material3.LocalContentColor.current,
                                badgeCount = downloadCount,
                            )
                        },
                        label = { Text(stringResource(R.string.nav_more)) },
                    )
                }
            },
            navigationSuiteColors = NavigationSuiteDefaults.colors(
                navigationBarContainerColor = if (isAudioPlayerScreen) Color.Transparent else MaterialTheme.colorScheme.surface,
                navigationRailContainerColor = animatedNavBarColorState.value,
            ),
        ) {
            // Gradient variants (Synthwave, Aurora) paint a full-bleed vertical
            // gradient instead of the flat M3 background colour.
            val variantBrush = com.raulshma.jellyplay.core.designsystem.theme.LocalThemeVariant.current
                .backgroundBrush()
            val appBackgroundModifier = if (variantBrush != null) {
                Modifier.background(variantBrush)
            } else {
                Modifier.background(MaterialTheme.colorScheme.background)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(appBackgroundModifier)
                    .then(if (!isExpanded && hideBottomNavOnScroll) Modifier.nestedScroll(nestedScrollConnection) else Modifier)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    MainNavDisplay(shellParams = shellParams)
                }
                // Status-bar scrim (V-06): scrolled content must not run
                // bare legibility-wise under the system clock/battery. A
                // background-colored gradient fades over the status inset
                // plus a small tail — content-only (no touch target), drawn
                // under every floating chrome element below.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(statusBarTop + 24.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.9f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
                if (showMiniPlayer) {
                    if (isExpanded) {
                        MiniPlayerTitleHost(
                            audioPlaybackManager = audioPlaybackManager,
                            onNowPlayingClick = onNowPlayingClick,
                            onDismissMiniPlayer = onDismissMiniPlayer,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(
                                    bottom = systemNavBarBottom + shellChromeBottomClearance(
                                        ShellChromeElement.MiniPlayer,
                                        isExpanded = true,
                                    )
                                )
                        )
                    } else {
                        MiniPlayerTitleHost(
                            audioPlaybackManager = audioPlaybackManager,
                            onNowPlayingClick = onNowPlayingClick,
                            onDismissMiniPlayer = onDismissMiniPlayer,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(
                                    bottom = systemNavBarBottom + shellChromeBottomClearance(
                                        ShellChromeElement.MiniPlayer,
                                        isExpanded = false,
                                        floatingNavPresent = showFloatingNav,
                                    )
                                )
                                .offset {
                                    IntOffset(
                                        x = 0,
                                        // No painted bar (pushed route, V-05):
                                        // nothing to ride with — dock still.
                                        y = if (showFloatingNav) {
                                            miniPlayerNavCoupledOffsetYpx(
                                                bottomNavHideOffsetPx = bottomNavOffsetHeightPx.floatValue,
                                                floatingNavHeightPx = Dimensions.floatingNavHeight.toPx(),
                                            )
                                        } else {
                                            0
                                        },
                                    )
                                }
                        )
                    }
                }
                // Play On persistent transport bar — visible while a Jellyfin
                // remote session is active and the full-screen companion is not
                // already open. Sits above the floating nav bar. The per-tick
                // transport streams pass through as narrow flows (collected at
                // the bar's leaf sliders) so this scope only recomposes on the
                // low-frequency slice — connection, metadata, play/pause.
                if (playOnState.isConnected && !isPlayOnCompanionOpen) {
                    com.raulshma.jellyplay.components.PlayOnMiniBar(
                        isVisible = playOnState.isConnected,
                        targetDeviceName = playOnState.targetDeviceName,
                        title = playOnState.title,
                        subtitle = playOnState.artist,
                        isPlaying = playOnState.isPlaying,
                        positionMsFlow = playOn.positionMsFlow,
                        durationMsFlow = playOn.durationMsFlow,
                        volumeFlow = playOn.volumeFlow,
                        onPlayPause = {
                            if (playOnState.isPlaying) playOn.castPause() else playOn.castPlay()
                        },
                        onSeek = { playOn.castSeekTo(it) },
                        onVolume = { playOn.setCastVolume(it) },
                        onDisconnect = { playOn.disconnect(playOnContext) },
                        onExpand = { navigator.navigate(Route.PlayOnCompanion) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(
                                bottom = systemNavBarBottom +
                                    shellChromeBottomClearance(
                                        ShellChromeElement.PlayOnMiniBar,
                                        isExpanded,
                                        floatingNavPresent = showFloatingNav,
                                    )
                            ),
                    )
                }
                if (showPlayOnSheet) {
                    com.raulshma.jellyplay.components.PlayOnDeviceSheet(
                        devices = playOnState.devices,
                        onSelect = { device ->
                            playOn.connectAndFling(playOnContext, device)
                            // The select path must stop discovery exactly like
                            // the dismiss path — a discovery left running after
                            // a connect kept scanning (and refreshing the dead
                            // sheet's device list) for the whole session
                            // (v0.11.10 cohort fix).
                            playOn.stopDiscovery()
                            showPlayOnSheet = false
                        },
                        onDismiss = {
                            playOn.stopDiscovery()
                            showPlayOnSheet = false
                        },
                    )
                }
                // Global "More" overflow — a DotsVertical toggle in the nav bar
                // (both Classic and Expressive styles) expands an animated list
                // of destinations upward, so Settings/Downloads/SyncPlay/Play On
                // are reachable from anywhere. The items render as an
                // overlay above the nav bar with macOS dock item maximize/minimize
                // transitions anchored at the 3-dot icon (see OverflowMenuItems below).
                // On tablet the toggle lives in the NavigationRail (left edge),
                // so the pills dock top-start beside the rail and flow top-down;
                // on phone they dock bottom-end beside the floating nav toggle.
                com.raulshma.jellyplay.navigation.components.OverflowMenuScrim(
                    visible = isOverflowExpanded,
                    exitDurationMillis = com.raulshma.jellyplay.navigation.components.overflowMenuTotalExitDurationMs(overflowEntries.size),
                    onDismiss = { isOverflowExpanded = false },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
                // The placement fold (ShellChromePlacement): the bare
                // numbers below are named there; the alignment fork
                // (top-start beside the rail vs bottom-end beside the
                // nav toggle) stays here — a compose-side concern.
                val overflowInsets = overflowMenuInsets(isExpanded = isExpanded, statusBarTop = statusBarTop)
                com.raulshma.jellyplay.navigation.components.OverflowMenuItems(
                    entries = overflowEntries,
                    visible = isOverflowExpanded,
                    alignToStart = isExpanded,
                    modifier = if (isExpanded) {
                        // The scaffold body already starts beside the rail, so the
                        // folded margin keeps the pills flush to the drawer. Anchor
                        // at the top (under the status bar) so the list flows
                        // top-down.
                        Modifier.align(Alignment.TopStart)
                            .padding(start = overflowInsets.start, top = overflowInsets.top)
                    } else {
                        Modifier.align(Alignment.BottomEnd)
                            .clearFloatingNav(extraBottom = 0.dp)
                            .padding(end = overflowInsets.end, bottom = overflowInsets.bottom)
                    },
                )
                if (showFloatingNav) {
                    val navBarModifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            bottom = systemNavBarBottom +
                                shellChromeBottomClearance(ShellChromeElement.FloatingNavBar, isExpanded = false)
                        )
                        .padding(horizontal = 16.dp)
                        .offset {
                            IntOffset(x = 0, y = floatingNavBarOffsetYpx(bottomNavOffsetHeightPx.floatValue))
                        }
                    ExpressiveFloatingNavigationBar(
                        routes = activeTopLevelRoutes,
                        currentTopLevel = currentTopLevel,
                        onNavigate = { navigator.navigate(it) },
                        showLabels = showNavBarLabels,
                        containerColor = animatedNavBarColorState.value,
                        isOverflowExpanded = isOverflowExpanded,
                        onOverflowToggle = onOverflowToggle,
                        downloadCount = downloadCount,
                        modifier = navBarModifier,
                    )
                }
            }
        }
}

/**
 * Mini-player host leaf: collects the track title here so a track change
 * recomposes only this composable, never the surrounding phone layout scope —
 * the same leaf-collection discipline as the Play On bar's per-tick streams.
 */
@Composable
private fun MiniPlayerTitleHost(
    audioPlaybackManager: ShellAudioSurface,
    onNowPlayingClick: () -> Unit,
    onDismissMiniPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val audioTitle by audioPlaybackManager.title.collectAsStateWithLifecycle()
    AppMiniPlayerHost(
        audioPlaybackManager = audioPlaybackManager,
        title = audioTitle,
        onNowPlayingClick = onNowPlayingClick,
        onDismissMiniPlayer = onDismissMiniPlayer,
        modifier = modifier,
    )
}

/**
 * Full-screen layout (player / onboarding / ambient / photo viewer): bare [Box] with
 * [MainNavDisplay]. Deliberately
 * omits drawer / nav-bar / mini-player chrome.
 */
@Composable
internal fun FullScreenContent(shellParams: ShellNavParams) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        MainNavDisplay(shellParams = shellParams)
    }
}

@Composable
internal fun NavIcon(
    route: Route,
    label: String,
    selected: Boolean = false,
    tint: Color = androidx.compose.material3.LocalContentColor.current,
    iconSize: Dp = 24.dp,
) {
    val scaleState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1.15f else 1.0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "iconScale",
    )
    Icon(
        imageVector = route.navIcon,
        contentDescription = label,
        tint = tint,
        modifier = androidx.compose.ui.Modifier
            .size(iconSize)
            .graphicsLayer {
                val scale = scaleState.value
                scaleX = scale
                scaleY = scale
            },
    )
}

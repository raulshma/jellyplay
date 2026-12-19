package com.raulshma.jellyplay.desktop

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.awt.ComposeWindow
import com.raulshma.jellyplay.feature.details.navigation.rememberMediaDetailDecorator
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.raulshma.jellyplay.core.data.playback.DesktopAudioQueueManager
import com.raulshma.jellyplay.core.model.ServerHealth
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.LocalJellyPlayUi
import com.raulshma.jellyplay.core.ui.adaptive.applyOverride
import com.raulshma.jellyplay.core.ui.adaptive.rememberAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.rememberJellyPlayUiEnvironment
import com.raulshma.jellyplay.core.ui.components.LocalNetworkStatus
import com.raulshma.jellyplay.core.ui.components.LocalPullToRefreshRegistry
import com.raulshma.jellyplay.core.ui.components.LocalServerHealth
import com.raulshma.jellyplay.core.ui.components.PullToRefreshRegistry
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.designsystem.theme.LocalPerformanceConfig
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.ui.animation.DefaultNavTransitionPolicy
import com.raulshma.jellyplay.core.ui.animation.NavDirection
import com.raulshma.jellyplay.core.ui.animation.NavTransitionContext
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.animation.toTransition
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.LocalSharedTransitionScope
import com.raulshma.jellyplay.core.ui.components.currentNavAnimatedContentScope
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.navigation.ShortcutAction
import com.raulshma.jellyplay.core.ui.navigation.navKey
import com.raulshma.jellyplay.core.ui.navigation.searchPrefillQuery
import com.raulshma.jellyplay.core.ui.navigation.toNavRouteClass
import com.raulshma.jellyplay.core.ui.navigation.rememberNavigationState
import com.raulshma.jellyplay.core.ui.navigation.visibleTopLevelRoutes
import com.raulshma.jellyplay.desktop.harness.DesktopSessionHarness
import com.raulshma.jellyplay.desktop.player.MpvSoftwareSurfaceSupport
import com.raulshma.jellyplay.feature.library.random.RandomPickerSheetHost
import com.raulshma.jellyplay.feature.player.video.DesktopPlayerKeyBridge
import com.raulshma.jellyplay.feature.player.video.DesktopPipHostBridge
import com.raulshma.jellyplay.feature.player.video.DesktopVideoSurfaceBridge
import com.raulshma.jellyplay.feature.player.video.VideoPlayerScreen
import com.raulshma.jellyplay.feature.player.video.session.SessionRestorePromptApplier
import com.raulshma.jellyplay.feature.player.video.session.toPlayerRoute
import com.raulshma.jellyplay.feature.shell.UserMessageDuration
import com.raulshma.jellyplay.feature.shell.navigation.ShellCompositionArms
import com.raulshma.jellyplay.feature.shell.navigation.shellEntryProvider
import com.raulshma.jellyplay.feature.shell.navigation.rememberShellComposition
import com.raulshma.jellyplay.feature.shell.rememberShellUserMessages
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * The nav scaffold: rail on the left, NavDisplay on the right, snackbar for
 * the dead-end guard. One back stack per top-level route (the phone app's
 * tab pattern), Esc / Alt+Left mapped to [Navigator.goBack].
 *
 * The scaffold's SERVICE WIRING lives in [rememberDesktopShellServices] —
 * the remembered [DesktopShellServices] holder owning construction +
 * collection of the session controller (the shell-session pattern), the
 * About update check, the dead-end guarded navigator + section registry, the
 * user-message source list, the remote-nav collector and the idle-ambient
 * controller; this composable reads them through the holder's properties and
 * keeps only the chrome: rail, NavDisplay, snackbar surface, key handling,
 * the idle overlay's rendering. ALL of this composition's
 * Koin reads ride the holder too — this composition carries no Koin read of
 * its own
 * (only DesktopAppRoot's pre-scaffold window does, per the
 * composition-order contract on [rememberDesktopShellServices]).
 *
 * The scaffold's DECISIONS live in test-pinned top-level declarations:
 *  - the dead-end guard adapter: [desktopGuardedNavigator] /
 *    [desktopDeadEndMessage] (constructed by [DesktopShellServices]);
 *  - the first-run onboarding gate's one-shot read:
 *    [runDesktopOnboardingGateOnce] (the effect stays HERE — a one-shot
 *    navigation choreography, not a service);
 *  - the UserMessageHost source assembly: [desktopUserMessageSources]
 *    (assembled by [DesktopShellServices]); the host call below supplies
 *    only the snackbar present adapter;
 *  - the remote MoveFocus direction mapping: [composeFocusDirection]
 *    (DesktopRemoteNavigation.kt);
 *  - the idle ambient seam: [DesktopIdleAmbientController] (held by
 *    [DesktopShellServices]) + [resolveIdleOverlayIdentity] (the overlay's
 *    identity fold, collected HERE beside the overlay's rendering);
 *  - the About update row: DesktopUpdateCheckController (held by
 *    [DesktopShellServices]).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun DesktopNavScaffold(
    menuRefreshRequests: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
    randomPickRequests: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
    // The ComposeWindow handle (Main.kt's AWT ref) — the remote
    // navigation ladder's select synthesis posts AWT key events through it.
    windowRef: AtomicReference<ComposeWindow?>? = null,
    //  open-with: Main.kt's pending link-open queue — the argv seed,
    // the Ctrl+Shift+V clipboard accelerator and the second-instance forward
    // watcher all feed it; the drain effect below is its ONE consumer.
    linkOpens: DesktopLinkOpenQueue? = null,
) {
    val navigation = rememberNavigationState(
        startRoute = Route.Home,
        topLevelRoutes = DESKTOP_TOP_LEVEL_ROUTES,
        savedStateConfiguration = desktopNavSavedStateConfiguration(),
    )
    val snackbarHostState = remember { SnackbarHostState() }

    // File→Refresh / Ctrl+R dispatch (see DesktopAppRoot KDoc): pull-to-refresh
    // screens self-register into this registry via PullToRefreshBox while they
    // are composed and enabled, so a menu refresh lands on the active screen's
    // own onRefresh — Library, Live TV, Music, Admin, Home, all of them — with
    // the same spinner/forced-fetch semantics as the gesture. No registration
    // (e.g. Settings is on top) → nothing to refresh; dropped silently.
    val refreshRegistry = remember { PullToRefreshRegistry() }
    LaunchedEffect(menuRefreshRequests, refreshRegistry) {
        menuRefreshRequests.collect { refreshRegistry.refreshActive() }
    }

    //  session harness: publish the live back stack (nav3 is the
    // source of truth) so DesktopSessionHarness can push the player route and
    // assert pops after Esc injection. Provider form reads the CURRENT tab's
    // stack; attaching here is a lambda store, no behavior for normal boots.
    remember(navigation) {
        DesktopSessionHarness.attachBackStackProvider {
            navigation.backStacks[navigation.topLevelRoute.value]
        }
        true
    }

    // Wire the software-surface prober before any route guard reads
    // it (the Route.VideoPlayer entry registration below asks it while the
    // entry provider graph is built; the guard derives the same predicate
    // from the graph's ledger). The probe itself is lazy and cached
    // inside MpvSoftwareSurfaceSupport — the first VideoPlayer-guard read pays
    // the one-time libmpv/sw-context smoke test; any failure degrades to
    // "unsupported", never crashes boot. This remember deliberately stays in
    // the scaffold (not inside DesktopShellServices): the graph build below
    // is what reads the probe, and keeping probe-then-graph adjacent in ONE
    // composition makes that ordering impossible to break by moving the
    // holder call.
    remember {
        DesktopVideoSurfaceBridge.registerSoftwareSurfaceProbe {
            MpvSoftwareSurfaceSupport.isSupported
        }
        true
    }

    // App-level composition locals the shared screens read. Server health
    // stays a static Unknown — deliberate: the desktop shell performs no
    // server health polling, and only StudioDetailScreen reads
    // LocalServerHealth today.
    val serverHealth = remember { MutableStateFlow(ServerHealth.Unknown) }

    // ── the shell services (DesktopShellServices) ───────────────────
    // Everything between here and the graph build that constructs, collects
    // or guards a shell SERVICE — the shell-session controller, the About
    // update check, the dead-end guarded navigator + its section registry,
    // the user-message source list (receiver DisplayMessages included), the
    // remote-nav collector and the idle-ambient controller — is owned by
    // the holder; the reads below are the states this chrome renders.
    // ORDER: after the probe above, before the graph build at the bottom —
    // the graph attaches into the holder's registry (see
    // rememberDesktopShellServices's contract).
    val services = rememberDesktopShellServices(
        navigation = navigation,
        snackbarHostState = snackbarHostState,
        windowRef = windowRef,
    )
    val sessionController = services.sessionController
    val guardedNavigator = services.guardedNavigator
    val idleAmbientController = services.idleAmbientController
    val homeMode by sessionController.homeMode.collectAsState()
    // Bottom-nav customization: the same NavigationStore the phone
    // settings write through drives which items this rail shows and in what
    // order (see the rail composition below).
    val navigationStore = services.navigationStore

    // Network status is LIVE: the flow comes from :core:data's
    // DesktopNetworkMonitor (desktopDataModule single — NetworkInterface
    // probing with a 15 s re-probe and a synchronous construction-time seed),
    // so offline banners reflect real connectivity. Read through the
    // holder like every other Koin collaborator of this composition.
    val networkMonitor = services.networkMonitor

    // Live desktop audio core — the Home music pane's Now Playing / Ambient
    // cards read the current item + metadata from it (same source the tray
    // and title bar observe; flows are read at click time, not collected).
    // Exposed by the holder (its idle controller reads the same single).
    val audioQueueManager: DesktopAudioQueueManager = services.audioQueueManager

    // First-run onboarding gate: the persisted `onboarding_completed` flag
    // is read ONCE per scaffold composition — i.e. once per authenticated
    // session entry — and a not-yet-onboarded session gets the shared wizard
    // pushed (the same Route.Onboarding the Shortcuts entry and the settings
    // "rerun setup" row open). The read + dispatch live in
    // [runDesktopOnboardingGateOnce] (pinned by
    // DesktopOnboardingGateTest) — the one-shot isOnboardingCompleted() read
    // (not the eagerly-shared state flow, whose seed is all-defaults before
    // the prefs file lands) is what keeps an already-onboarded user from
    // seeing the wizard at every boot. Completion flows back through the
    // shared OnboardingViewModel — same pref on both platforms — so the gate
    // never re-fires for a completer.
    val appRuntimeStateStore = services.appRuntimeStateStore
    LaunchedEffect(appRuntimeStateStore) {
        runDesktopOnboardingGateOnce(
            readOnboardingCompleted = appRuntimeStateStore::isOnboardingCompleted,
            navigate = guardedNavigator::navigate,
        )
    }

    // Search-prefill channel (ShellHostHooks.pendingSearchQuery): armed by
    // deep links / clipboard links carrying a search query (`?q=...`).
    val pendingSearchQuery = remember { MutableStateFlow<String?>(null) }

    //  open-with drain: the ONE consumer of Main.kt's pending link-open
    // queue. Parsed targets route through the guarded navigator (top-level
    // destinations switch the tab; details push on the current stack) and a
    // parsed-but-unroutable target (SyncPlayJoin — the Discord Rich Presence
    // join payload, see DesktopLinkOpenPolicy.targetRoute) or a clipboard
    // miss surfaces as this scaffold's own snackbar, so the accelerator never
    // feels dead. Events that arrived BEFORE this composition (the argv seed
    // waiting out session restore) are delivered on the first pass — the
    // channel's replay is the point; the signed-out branch drops its events
    // instead (see DesktopAppRoot), so nothing stale replays across a
    // sign-in.
    LaunchedEffect(linkOpens, guardedNavigator, services) {
        linkOpens?.pending?.collect { event ->
            val gate = services.readDeepLinkGate()
            when (event) {
                is DesktopOpenLinkEvent.Link -> {
                    if (!gate.deepLinksEnabled) {
                        if (event.isFromClipboard) {
                            snackbarHostState.showSnackbar(DesktopLinkOpenMessages.DEEP_LINKS_DISABLED)
                        }
                        return@collect
                    }
                    val route = DesktopLinkOpenPolicy.targetRoute(event.target)
                    if (route != null) {
                        event.target.searchPrefillQuery()?.let { pendingSearchQuery.value = it }
                        guardedNavigator.navigate(route)
                    } else {
                        snackbarHostState.showSnackbar(DesktopLinkOpenMessages.NO_DESKTOP_ROUTE)
                    }
                }
                is DesktopOpenLinkEvent.ExternalUrlCandidate -> {
                    if (!gate.deepLinksEnabled) {
                        if (event.isFromClipboard) {
                            snackbarHostState.showSnackbar(DesktopLinkOpenMessages.DEEP_LINKS_DISABLED)
                        }
                        return@collect
                    }
                    val resolvedTarget = if (gate.externalWebDeepLinksEnabled) {
                        DesktopLinkOpenPolicy.parse(event.rawUrl, gate.externalUrlConfig)
                    } else {
                        null
                    }
                    val route = DesktopLinkOpenPolicy.targetRoute(resolvedTarget)
                    if (route != null && resolvedTarget != null) {
                        resolvedTarget.searchPrefillQuery()?.let { pendingSearchQuery.value = it }
                        guardedNavigator.navigate(route)
                    } else if (event.isFromClipboard) {
                        snackbarHostState.showSnackbar(DesktopLinkOpenMessages.NO_LINK_IN_CLIPBOARD)
                    }
                }
                DesktopOpenLinkEvent.NoLinkFound ->
                    snackbarHostState.showSnackbar(DesktopLinkOpenMessages.NO_LINK_IN_CLIPBOARD)
            }
        }
    }

    // User-message host (the shared seam): ONE collector behind every message
    // source this shell shows — the shared [UserMessageBus] flow, the
    // DesktopMusicMessageBus relay AND the remote-control receiver's
    // server-pushed DisplayMessages, assembled in [desktopUserMessageSources]
    // (pinned by DesktopUserMessagesTest; constructed by
    // [DesktopShellServices]). The present adapter — the snackbar below with
    // withDismissAction, matching the Android collector — is this shell's
    // share; the severity→duration policy stays in the shared module.
    val sharedUserMessageBus = services.sharedUserMessageBus
    rememberShellUserMessages(
        { text, duration ->
            snackbarHostState.showSnackbar(
                message = text,
                withDismissAction = true,
                duration = when (duration) {
                    UserMessageDuration.Short -> SnackbarDuration.Short
                    UserMessageDuration.Long -> SnackbarDuration.Long
                },
            )
        },
        *services.userMessageSources.toTypedArray(),
    )

    val currentTopLevel by navigation.topLevelRoute
    val backStack = checkNotNull(navigation.backStacks[currentTopLevel]) {
        "no back stack for top-level route $currentTopLevel"
    }

    // ── idle "Ready to play" ambient reads ──────────────────────────
    // The controller (monitor + idle-gated active-remote-session count),
    // its start/stop effect and the input-hook wiring below; the overlay's
    // identity lines follow.
    val isIdle by idleAmbientController.isIdle.collectAsState()
    val activeRemoteSessions by idleAmbientController.activeRemoteSessionCount.collectAsState()

    // The overlay's identity lines: current server + user (the two-key
    // server match folds in resolveIdleOverlayIdentity, pinned by its test).
    // ONE owner: the holder's authRepository (the same instance the session
    // controller wraps) — no Koin read of its own in the scaffold.
    val currentUser by services.authRepository.currentUser.collectAsState(initial = null)
    val servers by services.authRepository.servers.collectAsState(initial = emptyList())
    val idleOverlayIdentity = remember(currentUser, servers) {
        resolveIdleOverlayIdentity(currentUser, servers)
    }

    // Shell-supplied arms behind the shared section graph (ShellHostHooks),
    // built through the shared rememberShellComposition — the ONE
    // construction site for the audio clicks, the admin gate's lazy reads,
    // the ShortcutActionSurface and the six hook bundles (Android's
    // MainContent feeds the same arms through its ShellHostArms holder; the
    // construction lives in shared/feature/shell beside the rememberShellHost
    // factory). The arms are remembered on their captures (the
    // ShellCompositionArms stability contract — a fresh lambda per
    // recomposition would rebuild the hooks and the section graph behind
    // them), so the graph below rebuilds only when these identities change
    // (the guarded navigator, homeMode, a DesktopShellServices rebuild
    // re-issuing them):
    //  - the audio bundle comes from the shared composition over the desktop
    //    audio core — DesktopAudioQueueManager, which IS the shared
    //    NowPlayingSurface (click-time reads, never collected values);
    //  - the admin reads are the shared rememberShellAdminGate outputs — LAZY
    //    on purpose ("Lazy reads — admin refreshes don't rebuild the graph"):
    //    the read lambdas capture the collected State (the gate remembers on
    //    them), so admin refreshes re-compose entries without rebuilding the
    //    hooks or the section graph;
    //  - the shortcut-action surface's REAL desktop arms —
    //    SURPRISE_ME: the shell-owned buffered channel below, fed into
    //    ShellHomeHooks.surpriseRequests (the same shape Android's
    //    MainViewModel flow has; the home hero collects it — the surface's
    //    focusHome-before-arm invariant keeps Home composed when the signal
    //    lands);
    //    TOGGLE_OFFLINE: the platform OfflineModeManager's manual toggle
    //    (its documented only path to OFFLINE_MANUAL on desktop);
    //    PLAY_ON: NOT armed — this shell has no cast strategy
    //    (HomePlayOnRedirect stays null), so the action is unsupported: the
    //    customize editor never offers it, and a stored definition that
    //    predates the capability surfaces a snackbar instead of silently
    //    doing nothing (the dead-end-guard philosophy);
    //    RANDOM_PICK: armed by the shared composition itself (the
    //    shell-owned request stream + the library feature's picker host
    //    composed below — nothing per shell to decide).
    val isAdminState = sessionController.isAdmin.collectAsState()
    val isRefreshingAdminState = sessionController.isRefreshingAdmin.collectAsState()
    val shortcutActionScope = rememberCoroutineScope()
    val surpriseRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val shellHost = rememberShellComposition(
        navigator = guardedNavigator,
        arms = ShellCompositionArms(
            audioSurface = audioQueueManager,
            surpriseRequests = surpriseRequests,
            armSurprise = remember(surpriseRequests) { { surpriseRequests.tryEmit(Unit) } },
            // Android-only slots: no cast strategy on desktop — the Play On
            // redirect stays null and the PLAY_ON arm is unarmed (the
            // shortcut-action surface owns the Play On capability verdict now).
            playOnRedirect = null,
            requestPlayOn = null,
            toggleOffline = remember(services) { services.offlineModeManager::toggleManualOffline },
            onUnsupportedShortcutAction = remember(shortcutActionScope, snackbarHostState) {
                { action: ShortcutAction ->
                    shortcutActionScope.launch {
                        snackbarHostState.showSnackbar(desktopUnsupportedShortcutActionMessage(action))
                    }
                }
            },
            homeMode = homeMode,
            onHomeModeChange = remember(sessionController) { sessionController::setHomeMode },
            isAdminState = isAdminState,
            isRefreshingAdminState = isRefreshingAdminState,
            onRefreshAdmin = remember(sessionController) {
                sessionController::refreshAdminStatusNow
            },
            onLogout = remember(sessionController) { sessionController::logout },
            onCheckForUpdates = remember(services) {
                services.updateCheckController::checkForUpdate
            },
            pendingSearchQuery = pendingSearchQuery,
            onConsumeSearchQuery = remember(pendingSearchQuery) {
                { pendingSearchQuery.value = null }
            },
        ),
    )

    // Remember the entry provider graph so the ~20 shared section builders
    // aren't re-invoked (allocating fresh lambdas + entry objects) on every
    // recomposition of this scaffold (same memoization the Android shell
    // applies). The graph — and with it the sectionRegistry the guard (in
    // [DesktopShellServices]) reads — is the shared appSections canonical
    // order (nav3 resolves by key, so per-shell ordering carries no routing
    // behaviour) plus the one desktop-side registration below.
    val shellSections = remember(guardedNavigator, shellHost) {
        shellEntryProvider(
            navigator = guardedNavigator,
            host = shellHost,
            registry = services.sectionRegistry,
        ) {
            // …player-video — live where a surface story exists: the
            // commonMain VideoPlayerScreen renders the
            // software-render pane wherever its probe smoke-passed (primary —
            // the video sits inside the compose tree, so controls and clicks
            // work), falling back to the SwingPanel/HWND mpv surface, and the
            // per-session engine resolves through PlayerEngineFactory
            // (desktopPlayerModule). OSes with neither story keep the
            // dead-end guard above. The subtitle-tester overlay stays
            // Android-only: its push target dead-ends in the guard above.
            if (DesktopVideoSurfaceBridge.isWindowsVideoSurfaceSupported ||
                DesktopVideoSurfaceBridge.isSoftwareVideoSurfaceSupported
            ) {
                entry<Route.VideoPlayer> { key ->
                    VideoPlayerScreen(
                        itemId = key.itemId,
                        mediaSourceId = key.mediaSourceId,
                        startPositionTicks = key.startPositionTicks,
                        subtitleStreamIndex = key.subtitleStreamIndex,
                        audioStreamIndex = key.audioStreamIndex,
                        forceStream = key.forceStream,
                        onBack = { guardedNavigator.goBack() },
                        onEnterPip = { DesktopPipHostBridge.controller?.enterPip(automatic = false) },
                    )
                }
            }
        }
    }

    // The shell-rooted Random Picker host — ONE per shell, above the section
    // graph, so the RANDOM_PICK shortcut action reaches it from every screen
    // (the sheet itself is a window-level overlay; no layout node here).
    RandomPickerSheetHost(
        requests = shellHost.randomPicker.requests,
        navigator = guardedNavigator,
    )
    LaunchedEffect(randomPickRequests, shellHost) {
        randomPickRequests.collect {
            shellHost.home.shortcutActions.execute(ShortcutAction.RANDOM_PICK)
        }
    }

    Row(
        Modifier
            .fillMaxSize()
            // Passive pointer observation — every pointer event of
            // any kind feeds the idle controller's debounce WITHOUT consuming
            // or transforming the event (the gesture layers below see it
            // unchanged).
            .pointerInput(idleAmbientController) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        idleAmbientController.onUserInput()
                    }
                }
            }
            // Back handling: Esc and Alt+Left pop the current stack when
            // there is anything to pop (nav3's predictive back is
            // Android-only; this is the whole desktop story).
            //
            // Deterministic media-key delivery: this preview is the
            // TOPMOST key-input chain, so it receives EVERY key with or
            // without any Compose focus owner (the null-focus fallback;
            // ESC arrives through it too). When the video player route is
            // current, every non-back key is offered to the player screen's
            // OWN handler through DesktopPlayerKeyBridge — the screen stays
            // the single interpreter of media-key semantics (this shell never
            // decodes a media key), and the sink declines when the focused
            // dispatch chain owns the key or a sheet is open, so a key is
            // interpreted exactly once either way. This closes the
            // flap gap: a SPACE/arrow/M/F/J/L pressed (or injected) while the
            // AWT/Compose focus shuffle left the player Box focus-less used
            // to die in this Row's fallback; now it reaches the player
            // deterministically.
            .onPreviewKeyEvent { event ->
                // Every key resets the idle debounce (and dismisses
                // a shown overlay) before anything else runs.
                idleAmbientController.onUserInput()
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // desktopBackKeyDecision folds the Esc/Alt+Left test AND the
                // root-refuse; the same fold runs in the signed-out shell's
                // shared SignedOutAuthHost frame.
                if (desktopBackKeyDecision(event.key, event.isAltPressed, backStack.size)) {
                    guardedNavigator.goBack()
                    true
                } else {
                    backStack.lastOrNull() is Route.VideoPlayer &&
                        DesktopPlayerKeyBridge.deliver(event)
                }
            },
    ) {
        // Fullscreen routes (the video player) take the whole content area:
        // hide the rail while one is on top; Esc/back pops out of it.
        //
        // DELIBERATE DELTA vs the Android shell's shared
        // isFullScreenRouteActive fold (navigation/FullScreenRoutePolicy.kt):
        // this shell reads the TOP entry only (desktopTopRouteIsFullscreen,
        // pinned by DesktopLayoutPolicyTest). The Android whole-stack scan
        // exists for hazards this shell doesn't have — one always-composed
        // NavDisplay never re-registers NavKeys against this read flipping,
        // and the subtitle tester is not registered here, so no full-screen
        // route can sit below the top. Recorded so the next reader doesn't
        // "fix" the mismatch in either direction.
        val topRouteIsFullscreen = desktopTopRouteIsFullscreen(backStack.lastOrNull())
        if (!topRouteIsFullscreen) {
            NavigationRail(
                // No header: branding lives in the custom title bar
                // (DesktopTitleBar) — a second "JellyPlay" here duplicated it.
                header = null,
            ) {
                // The rail holds 15 destinations (~1100dp of items) — far more
                // than the default 800dp window height. NavigationRail's own
                // column never scrolls, so without this scrollable wrapper the
                // lower destinations (Requests…Admin) are clipped and
                // unreachable. weight(1f) keeps the header pinned and scrolls
                // only the item list.
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                // Breathing room at the rail's top (its own vertical padding
                // is only 4dp) and under the last item when the list is
                // scrolled to the bottom.
                Spacer(Modifier.height(12.dp))
                // Rail items come from the shared composition policy (core/ui
                // VisibleTopLevelRoutes — by construction the same rules the
                // Android bar renders through): while offline the server-bound
                // LiveTv destination drops off, then the stored nav
                // customization (Appearance → Navigation) hides/reorders, the
                // rest keeping the default order. The BASE SET — the rail's
                // own full display order — stays this shell's policy (desktop
                // has no homeMode set-selection).
                // Group spacers are preserved between consecutive items whose
                // group changes, so a custom order can interleave groups.
                val navPrefs by navigationStore.navigation.collectAsState()
                val networkStatus by networkMonitor.networkStatus.collectAsState()
                val railDescriptors = remember(navPrefs, networkStatus) {
                    visibleTopLevelRoutes(
                        DESKTOP_RAIL_ITEMS,
                        { it.route.navKey },
                        hiddenNavItems = navPrefs.hiddenNavItems,
                        navItemOrder = navPrefs.navItemOrder,
                        isOffline = networkStatus.isOffline,
                    )
                }
                railDescriptors.forEachIndexed { index, descriptor ->
                    if (index > 0 && descriptor.railGroup != railDescriptors[index - 1].railGroup) {
                        Spacer(Modifier.height(12.dp))
                    }
                    DesktopRailItem(
                        descriptor.route,
                        descriptor.railLabel,
                        descriptor.icon,
                        currentTopLevel,
                        guardedNavigator,
                    )
                }
                Spacer(Modifier.height(12.dp))
                }
            }
        }

        // Adaptive shell wiring: the shared screens read the live measurement
        // (the Compose window frame) plus the stored layout override, and the
        // same DeviceClass/InputMode tokens Android's shell derives — without
        // this provider they would fall back to LocalAdaptiveInfo's Compact
        // default (permanent phone-layout regardless of window size).
        // isTv=false — the TV branch never runs on this shell.
        val appearanceStore = services.appearanceStore
        val layoutMode by appearanceStore.layoutMode.collectAsState()
        val desktopAdaptiveInfo = layoutMode.applyOverride(rememberAdaptiveInfo())
        val desktopUiEnvironment = rememberJellyPlayUiEnvironment(
            adaptiveInfo = desktopAdaptiveInfo,
            isTv = false,
        )
        CompositionLocalProvider(
            LocalNetworkStatus provides networkMonitor.networkStatus,
            LocalServerHealth provides serverHealth,
            LocalPullToRefreshRegistry provides refreshRegistry,
            LocalAdaptiveInfo provides desktopAdaptiveInfo,
            LocalJellyPlayUi provides desktopUiEnvironment,
            // The shared screens post one-shot messages through the commonMain
            // message.LocalUserMessageBus; provide the SAME bus instance the
            // UserMessageHost above collects, so those messages reach this
            // shell's snackbar (desktop's severity semantics are unchanged —
            // everything still flows through the shared host's policy).
            LocalUserMessageBus provides sharedUserMessageBus,
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // Canonical motion kinds in the rail scaffold (ADR-0025
                // decision 16): same policy + mapper as the Android shell,
                // read once in composable scope (the spec lambdas below
                // are not composable scopes).
                val desktopMotionScheme = MaterialTheme.motionScheme
                val desktopMotionLevel = LocalThemeAppearance.current.motion.level
                val desktopSuppressed = isMotionSuppressed()
                val desktopReducedMotion = desktopSuppressed ||
                    LocalPerformanceConfig.current.navTransitionsInstant
                val desktopSharedElements = LocalPerformanceConfig.current.sharedElements && !desktopSuppressed
                // Shared-element scope for every entry — the desktop twin of
                // MainNavDisplay's decorator (ADR-0025 decision 6): without
                // it, no destination on this shell can pair a card morph.
                val desktopSharedElementScopeDecorator = androidx.compose.runtime.remember {
                    NavEntryDecorator<NavKey>(
                        decorate = { entry ->
                            CompositionLocalProvider(
                                LocalAnimatedVisibilityScope provides currentNavAnimatedContentScope(),
                            ) {
                                entry.Content()
                            }
                        }
                    )
                }
                androidx.compose.animation.SharedTransitionLayout {
                    CompositionLocalProvider(
                        LocalSharedTransitionScope provides if (desktopSharedElements) this else null,
                    ) {
                        NavDisplay(
                            backStack = backStack,
                            onBack = { guardedNavigator.goBack() },
                            entryDecorators = listOf(
                                rememberSaveableStateHolderNavEntryDecorator(),
                                rememberMediaDetailDecorator(),
                                desktopSharedElementScopeDecorator,
                            ),
                            transitionSpec = {
                                resolveDesktopTransition(
                                    desktopMotionScheme, desktopMotionLevel, desktopReducedMotion, NavDirection.FORWARD,
                                )
                            },
                            popTransitionSpec = {
                                resolveDesktopTransition(
                                    desktopMotionScheme, desktopMotionLevel, desktopReducedMotion, NavDirection.POP,
                                )
                            },
                            predictivePopTransitionSpec = { _ ->
                                // ADR-0025 decision 16: no predictive pop on
                                // desktop (Esc/Alt+Left commit). The policy
                                // resolves the request to the committed pop.
                                resolveDesktopTransition(
                                    desktopMotionScheme, desktopMotionLevel, desktopReducedMotion, NavDirection.PREDICTIVE_POP,
                                )
                            },
                            entryProvider = shellSections.entryProvider,
                        )
                    }
                }
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                )
                // The idle ambient overlay — cross-faded over the
                // whole content area with the SAME fade pair
                // NavTransitionPolicy gives ambient routes (defaultFade in,
                // fastFade out). NOT a route: an in-scaffold overlay keeps
                // the desktop-only surface out of the shared NavKey contract.
                androidx.compose.animation.AnimatedVisibility(
                    visible = isIdle,
                    enter = androidx.compose.animation.fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = androidx.compose.animation.fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                ) {
                    DesktopIdleOverlay(
                        serverName = idleOverlayIdentity.serverName,
                        userName = idleOverlayIdentity.userName,
                        activeSessionCount = activeRemoteSessions,
                        onAnyInput = idleAmbientController::onUserInput,
                    )
                }
            }
        }
    }

    // ── cold-start session restoration ("resume last watched?") ─────
    // ONE evaluation per process (the controller's latch), applied by the
    // shared applier — the prompt lives HERE, over everything the scaffold
    // renders (a window dialog — tree placement carries no visual weight;
    // rendered last like the AppRoot About dialog), not in the player screen.
    // Launch fact: an argv link at boot is an explicit launch destination
    // that must never be hijacked by the prompt; a plain launch is ColdStart.
    // Two deliberate skips ride the gate, in the effect's original order:
    // (1) no video surface story — an AutoRestore would push an unregistered
    // Route.VideoPlayer into the dead-end guard; (2) a not-yet-onboarded
    // session — the first-run wizard push above owns that boot. Either skip
    // is total for the session (the effect runs once per process — the
    // latch).
    SessionRestorePromptApplier(
        controller = services.sessionRestoration,
        launchedWithExplicitDestination = linkOpens?.launchCarriedLink == true,
        navigate = { snapshot -> guardedNavigator.navigate(snapshot.toPlayerRoute()) },
        gate = {
            (DesktopVideoSurfaceBridge.isWindowsVideoSurfaceSupported ||
                DesktopVideoSurfaceBridge.isSoftwareVideoSurfaceSupported) &&
                services.appRuntimeStateStore.isOnboardingCompleted()
        },
    )
}

/**
 * The desktop adapter for the shared canonical policy (ADR-0025 decision
 * 16): the decision + mapper are the Android shell's one fold; only this
 * context-building seam is per-shell. No predictive scrub on desktop —
 * Esc/Alt+Left commit, and Nav3 scrubs the returned pop transform if a
 * predictive event ever arrives.
 */
private fun AnimatedContentTransitionScope<Scene<NavKey>>.resolveDesktopTransition(
    motionScheme: MotionScheme,
    level: com.raulshma.jellyplay.core.designsystem.theme.MotionLevel,
    reducedMotion: Boolean,
    direction: NavDirection,
): ContentTransform {
    val targetRoute = targetState.entries.lastOrNull()?.contentKey as? Route
    val initialRoute = initialState.entries.lastOrNull()?.contentKey as? Route
    val context = NavTransitionContext(
        targetClass = targetRoute.toNavRouteClass,
        initialClass = initialRoute.toNavRouteClass,
        direction = direction,
        isReducedMotion = reducedMotion,
        supportsPredictivePop = false,
    )
    val kind = DefaultNavTransitionPolicy.kind(context)
    val transition = kind.toTransition(motionScheme, level, temperFast = false)
    return transition.enter togetherWith transition.exit
}

@Composable
private fun DesktopRailItem(
    route: Route,
    label: String,
    icon: ImageVector,
    currentTopLevel: NavKey,
    navigator: Navigator,
) {
    NavigationRailItem(
        selected = currentTopLevel == route,
        onClick = { navigator.navigate(route) },
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) },
    )
}

/**
 * The unsupported shortcut action's snackbar wording — the last line behind a
 * stored action definition this shell cannot execute (the customize editor
 * filters unsupported actions; the editor's open-prune clears the stragglers,
 * and until then a click says so instead of doing nothing silently). Pure, in
 * the [desktopDeadEndMessage] idiom.
 */
internal fun desktopUnsupportedShortcutActionMessage(action: ShortcutAction): String = when (action) {
    ShortcutAction.PLAY_ON -> "Play On is not available on desktop."
    ShortcutAction.SURPRISE_ME -> "Surprise Me is not available on desktop."
    ShortcutAction.RANDOM_PICK -> "Random Pick is not available on desktop."
    ShortcutAction.TOGGLE_OFFLINE -> "Offline mode is not available on desktop."
}

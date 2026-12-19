package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.designsystem.theme.loopTweenSpec

import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Surface
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.UserAvatar
import com.raulshma.jellyplay.core.ui.components.avatarColorPair
import com.raulshma.jellyplay.core.ui.components.avatarColorsFor
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.RequestOrRestoreFocus
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.chromeBorder
import com.raulshma.jellyplay.core.designsystem.theme.dockAlpha
import com.raulshma.jellyplay.core.designsystem.theme.flatPanels
import com.raulshma.jellyplay.core.designsystem.theme.hairlineBorderColor
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.OfflineMode
import com.raulshma.jellyplay.core.ui.navigation.ResolvedShortcut
import com.raulshma.jellyplay.core.ui.navigation.ShortcutAction
import com.raulshma.jellyplay.core.ui.navigation.ShortcutCatalogTarget
import com.raulshma.jellyplay.core.ui.components.HeaderStatus
import com.raulshma.jellyplay.core.ui.components.HeaderStatusIndicator
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.components.rememberWallClockDateString
import com.raulshma.jellyplay.core.ui.components.rememberWallClockHour
import com.raulshma.jellyplay.core.ui.components.rememberWallClockTimeString
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowLeft
import com.composables.icons.tabler.outline.Cast
import com.composables.icons.tabler.outline.ArrowsShuffle
import com.composables.icons.tabler.outline.Download
import com.composables.icons.tabler.outline.Search
import com.composables.icons.tabler.outline.Settings
import com.composables.icons.tabler.outline.Users
import com.composables.icons.tabler.outline.Wand
import com.composables.icons.tabler.outline.Wifi
import com.composables.icons.tabler.outline.WifiOff
import com.composables.icons.tabler.outline.X
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import org.jetbrains.compose.resources.stringResource
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Refresh
import com.raulshma.jellyplay.feature.home.generated.resources.sync_icon_content_description
import com.raulshma.jellyplay.feature.home.generated.resources.home_switch_user
import com.raulshma.jellyplay.feature.home.generated.resources.home_search_placeholder
import com.raulshma.jellyplay.feature.home.generated.resources.home_search
import com.raulshma.jellyplay.feature.home.generated.resources.home_random_picker
import com.raulshma.jellyplay.feature.home.generated.resources.home_go_online
import com.raulshma.jellyplay.feature.home.generated.resources.home_clear_search
import com.raulshma.jellyplay.feature.home.generated.resources.home_back
import com.raulshma.jellyplay.feature.home.generated.resources.home_greeting_morning
import com.raulshma.jellyplay.feature.home.generated.resources.home_greeting_afternoon
import com.raulshma.jellyplay.feature.home.generated.resources.home_greeting_evening
import com.raulshma.jellyplay.feature.home.generated.resources.Res

/** Translucency of the home app-bar capsules and the expanded-search surface scrim. */
private const val AppBarScrimAlpha = 0.85f

/**
 * The capsules' surface alpha for [HomeDockState.homeOpaqueDock] — the
 * opaque-dock pref renders the capsules fully solid (1f) for readability on
 * bright backdrops; the default keeps the shipped 0.85f translucent scrim.
 */
internal fun dockScrimAlpha(opaqueDock: Boolean): Float = if (opaqueDock) 1f else AppBarScrimAlpha

/**
 * The dock's whole data surface, bundled — the former 15 flat params (plus
 * the callbacks' 7 lambdas) meant every dock feature was a 3-signature
 * lockstep edit (screen → scrim → dock); same disease [HomeContentState]
 * cured for the content list. Constructed inline at the call site:
 * `@Immutable` + value equality keep the dock skippable.
 */
@Immutable
internal data class HomeDockState(
    val offlineMode: OfflineMode,
    val homeMode: HomeMode,
    val headerStatus: HeaderStatus,
    val showClock: Boolean,
    val currentUser: UserInfo?,
    /** True while the search field is focused/expanded (branch + dpad routing). */
    val isSearchFocused: Boolean,
    val isGoingOnline: Boolean = false,
    /** Scrim-side D-pad-down-to-hero gate; not read by the dock body itself. */
    val homeHeroEnabled: Boolean = true,
    /** Scrim-side D-pad-down-to-hero gate; not read by the dock body itself. */
    val hasFeaturedItem: Boolean = false,
    /** Scrim-side auto-hide gate; not read by the dock body itself. */
    val hideTopHeaderOnScroll: Boolean = false,
    /** Renders the date under the header clock. */
    val homeClockShowDate: Boolean = false,
    /** Renders the dock capsules opaque (fully readable on bright backdrops). */
    val homeOpaqueDock: Boolean = false,
    /** Renders the time-aware greeting chip in the status capsule. */
    val homeGreetingEnabled: Boolean = false,
    /** Whether the Video/Music mode switch renders in the end capsule. */
    val homeShowModeSwitch: Boolean = true,
    /** Always render the user switcher chip (even with a single user). */
    val homeAlwaysShowUserSwitcher: Boolean = false,
    /** The user's header shortcuts, resolved (ordered, gated, icon/label final) by the ViewModel. */
    val headerShortcuts: List<ResolvedShortcut> = emptyList(),
)

/** The dock's whole interaction surface — see [HomeDockState]. */
@Immutable
internal data class HomeDockCallbacks(
    val onUserSwitch: (String) -> Unit,
    val onModeChange: (HomeMode) -> Unit,
    val onSearchExpanded: (Boolean) -> Unit,
    val onSearchQueryChange: (String) -> Unit,
    val onClearSearch: () -> Unit,
    val onToggleOffline: () -> Unit,
    val onShowSyncDetails: () -> Unit = {},
    /** Launch a header shortcut (screen → navigate, action → the shell handler). */
    val onShortcutClick: (ResolvedShortcut) -> Unit = {},
    /** Long-press a header shortcut (touch) — opens the shortcuts editor. */
    val onShortcutLongClick: (ResolvedShortcut) -> Unit = {},
    /** Open the Library-Wide Random Picker configuration sheet from the home header. */
    val onOpenRandomPicker: () -> Unit = {},
)

@Composable
internal fun HomeTopDock(
    appBarIconColorState: State<Color>,
    appBarIconColorFadedState: State<Color>,
    searchQuery: String,
    pendingSyncCount: StateFlow<Int>,
    currentServerUsers: StateFlow<List<UserInfo>>,
    state: HomeDockState,
    callbacks: HomeDockCallbacks,
    searchResultsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The search overlay's results-pane height cap (the
     * `home_search_results_height_dp` pref, clamped 280-640 at the setter;
     * default the shipped 400 dp).
     */
    searchResultsMaxHeightDp: Dp = 400.dp,
) {
    val isTv = LocalTvMode.current
    // Dock insets are spacing tokens: Expressive paints the dock inset on
    // the design's page margin (16dp) with a 16dp top clearance; Minimal
    // opens the top clearance to T3 Code's own 8dp chrome gap.
    val appearance = LocalThemeAppearance.current
    val panelStroke = appearance.panelHairline()
    val dockScrim = dockScrimAlpha(state.homeOpaqueDock)
    val expandedAlpha = if (appearance.flatPanels) 1f else dockScrim

    // The pending-sync count and server-user list are collected here, not by
    // the caller's orchestrator: only the dock (and for the count, only the
    // badge leaf that renders it) recomposes on an outbox enqueue/drain tick.
    // The count folds to a boolean for the indicator-presence checks so
    // badge-number ticks don't re-execute this body — only the 0↔N flips do.
    val pendingSyncCountState = pendingSyncCount.collectAsStateWithLifecycle()
    val hasPendingSync by remember { derivedStateOf { pendingSyncCountState.value > 0 } }

    val hasStatusIndicators = state.headerStatus !is HeaderStatus.None || state.showClock ||
        hasPendingSync || state.offlineMode != OfflineMode.ONLINE ||
        (state.homeGreetingEnabled && state.currentUser != null)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (!isTv) Modifier.statusBarsPadding() else Modifier)
            // Lift the whole dock (field + results) above the soft keyboard.
            // Must sit OUTSIDE the results box's heightIn cap: applying
            // imePadding below that cap lets the keyboard consume the results
            // budget (400dp − ~368dp inset = a 32dp sliver that only fits the
            // section header).
            .imePadding()
            .padding(
                start = appearance.spacing.pageMargin,
                top = appearance.spacing.dockTopPadding ?: 4.dp,
                end = appearance.spacing.pageMargin,
                bottom = 0.dp,
            )
            // Back while the search field is focused collapses it. The
            // teardown ordering (collapse → clear query → drop keyboard
            // focus) lives in the caller's HomeSearchSession — the dock only
            // forwards, it never re-implements parts of the sequence.
            .onDpadKey(
                onBack = {
                    if (state.isSearchFocused) {
                        callbacks.onClearSearch()
                        true
                    } else false
                },
            ),
        contentAlignment = Alignment.TopStart
    ) {
        if (state.isSearchFocused) {
            Surface(
                shape = appearance.shape(AppearanceShape.LARGE, ShapeCache.smooth24),
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = expandedAlpha),
                tonalElevation = if (appearance.flatPanels) 0.dp else 3.dp,
                shadowElevation = if (appearance.flatPanels) 0.dp else 6.dp,
                border = panelStroke ?: BorderStroke(
                    width = 1.dp,
                    color = hairlineBorderColor(),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(appearance.floatingChrome.capsuleHeight ?: 52.dp)
                            .padding(
                                start = 4.dp,
                                top = 0.dp,
                                end = 4.dp,
                                bottom = 0.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                        SearchExpandedContent(
                            searchQuery = searchQuery,
                            appBarIconColor = appBarIconColorState.value,
                            appBarIconColorFaded = appBarIconColorFadedState.value,
                            // Both forward to the caller's HomeSearchSession
                            // close (collapse + clear + defocus as ONE
                            // ordered sequence).
                            onBack = { callbacks.onSearchExpanded(false) },
                            onQueryChange = callbacks.onSearchQueryChange,
                            onClear = callbacks.onClearSearch,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = searchResultsMaxHeightDp)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = expandedAlpha),
                            ),
                    ) {
                        searchResultsContent()
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (!hasStatusIndicators) Arrangement.End else Arrangement.SpaceBetween,
            ) {
                CollapsedDockContent(
                    hasStatusIndicators = hasStatusIndicators,
                    hasPendingSync = hasPendingSync,
                    pendingSyncCount = pendingSyncCount,
                    currentServerUsers = currentServerUsers,
                    state = state,
                    callbacks = callbacks,
                    appBarIconColorFadedState = appBarIconColorFadedState,
                )
            }
        }
    }
}

@Composable
private fun RowScope.SearchExpandedContent(
    searchQuery: String,
    appBarIconColor: Color,
    appBarIconColorFaded: Color,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }

    val backFocusState = rememberTvFocusState()
    Box(
        modifier = Modifier
            .then(backFocusState.focusModifier)
            .tvFocusIndicator(backFocusState, CircleShape)
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                Tabler.Outline.ArrowLeft,
                contentDescription = stringResource(Res.string.home_back),
                tint = appBarIconColorFaded,
                modifier = Modifier.size(22.dp),
            )
        }
    }

    BasicTextField(
        value = searchQuery,
        onValueChange = onQueryChange,
        modifier = Modifier
            .weight(1f)
            .padding(horizontal = 8.dp)
            .focusRequester(focusRequester),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = appBarIconColor,
        ),
        singleLine = true,
        cursorBrush = SolidColor(appBarIconColor),
        decorationBox = { innerTextField ->
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.home_search_placeholder),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                innerTextField()
            }
        },
    )

    RequestOrRestoreFocus(focusRequester, "home_search")

    if (searchQuery.isNotEmpty()) {
        val clearFocusState = rememberTvFocusState()
        Box(
            modifier = Modifier
                .then(clearFocusState.focusModifier)
                .tvFocusIndicator(clearFocusState, CircleShape)
        ) {
            IconButton(
                onClick = onClear,
                shapes = androidx.compose.material3.IconButtonDefaults.shapes(),
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    Tabler.Outline.X,
                    contentDescription = stringResource(Res.string.home_clear_search),
                    tint = appBarIconColorFaded,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OfflineToggleIcon(
    isGoingOnline: Boolean,
    onToggleOffline: () -> Unit,
) {
    IconButton(
        onClick = onToggleOffline,
        enabled = !isGoingOnline,
        modifier = Modifier.size(44.dp),
    ) {
        if (isGoingOnline) {
            LoadingIndicator(
                modifier = Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Icon(
                Tabler.Outline.Download,
                contentDescription = stringResource(Res.string.home_go_online),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Dedicated affordance for pending playback-progress sync. Shown as a sibling
 * of the offline toggle only when there are queued events. Uses the project's
 * established sync icon (Tabler.Outline.Refresh) plus a count badge; rotates
 * while draining to signal active progress. Opens the sync details sheet.
 */
@Composable
private fun SyncStatusIcon(
    pendingCountFlow: StateFlow<Int>,
    isDraining: Boolean,
    tintState: State<Color>,
    onClick: () -> Unit,
) {
    // The raw count is collected in this leaf, not at the dock scope: badge
    // ticks (count N → N+1 while queued) recompose only this icon.
    val pendingCount by pendingCountFlow.collectAsStateWithLifecycle()
    val syncFocusState = rememberTvFocusState()
    val motionSuppressed = isMotionSuppressed()
    // One remembered fallback rotation shared by both branches — the
    // non-draining branch (badge visible, motor idle: the common state) used
    // to allocate a fresh, un-remembered MutableState per recomposition. The
    // transition is created only while draining; while draining the delegate
    // is still the animation's own State, so frames land in the draw phase
    // exactly as before.
    val fallbackRotation = remember { mutableStateOf(0f) }
    val rotationState: State<Float> = if (isDraining && !motionSuppressed) {
        val infiniteTransition = rememberInfiniteTransition(label = "sync_draining")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = loopTweenSpec(LoopMotionTokens.HOME_APP_BAR_ROTATION_MILLIS, LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "sync_draining_rotation",
        )
    } else fallbackRotation
    val contentDescription = stringResource(
        Res.string.sync_icon_content_description,
        pendingCount,
    )
    Box(
        modifier = Modifier
            .then(syncFocusState.focusModifier)
            .tvFocusIndicator(syncFocusState, CircleShape)
    ) {
        BadgedBox(
            badge = {
                Badge { Text(pendingCount.coerceAtMost(99).toString()) }
            },
        ) {
            IconButton(
                onClick = onClick,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Tabler.Outline.Refresh,
                    contentDescription = contentDescription,
                    tint = if (isDraining) MaterialTheme.colorScheme.primary else tintState.value,
                    modifier = Modifier
                        .size(22.dp)
                        .then(
                            if (isDraining) Modifier.graphicsLayer { rotationZ = rotationState.value }
                            else Modifier,
                        ),
                )
            }
        }
    }
}

/**
 * One user shortcut in the dock's end capsule — the same 44dp/22dp icon-button
 * grammar as the search button beside it (TV focus glow included). Long-press
 * (touch only) opens the shortcuts editor; TV uses plain select.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HeaderShortcutIcon(
    shortcut: ResolvedShortcut,
    tintState: State<Color>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val focusState = rememberTvFocusState()
    val contentDescription = shortcut.labelOverride ?: stringResource(shortcut.labelRes)
    // One combinedClickable surface for both arms. An IconButton here (the
    // original shape) is its own clickable and consumes every touch, so the
    // Box's long-press never fires — the icon must be a bare child instead.
    Box(
        modifier = Modifier
            .size(44.dp)
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, CircleShape)
            .clip(CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        DockTintedIcon(
            imageVector = shortcut.icon,
            contentDescription = contentDescription,
            tintState = tintState,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun DockTintedIcon(
    imageVector: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    tintState: State<Color>,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tintState.value,
        modifier = modifier,
    )
}

@Composable
private fun DockTintedHeaderStatus(
    status: HeaderStatus,
    tintState: State<Color>,
) {
    HeaderStatusIndicator(
        status = status,
        tint = tintState.value,
    )
}

@Composable
private fun DockTintedText(
    text: String,
    tintState: State<Color>,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text = text,
        color = tintState.value,
        style = style,
        modifier = modifier,
        maxLines = maxLines,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CollapsedDockContent(
    hasStatusIndicators: Boolean,
    hasPendingSync: Boolean,
    pendingSyncCount: StateFlow<Int>,
    currentServerUsers: StateFlow<List<UserInfo>>,
    state: HomeDockState,
    callbacks: HomeDockCallbacks,
    appBarIconColorFadedState: State<Color>,
) {
    // The user list changes rarely (login/logout on this server); the badge
    // count flows straight into [SyncStatusIcon] instead — see below.
    val serverUsers by currentServerUsers.collectAsStateWithLifecycle()
    // Expressive floating chrome: 80% surfaceContainer under a 1dp
    // outlineVariant/40 ghost border with no shadow (tonal layering); the
    // opaque-dock pref still wins (fully solid). The mode pill replaces the
    // morphing thumb + standalone search button in the end capsule.
    val appearance = LocalThemeAppearance.current
    // Flat-panel rows (Minimal): T3 Code renders no translucent and no
    // elevated surface, so the capsules are fully opaque under a solid
    // hairline on the plain radius scale. The opaque-dock pref is a no-op
    // there (opaque ∩ opaque) — a redundancy, not a contradiction
    // (ADR-0023, "chrome floor, not ceiling").
    val dockAlpha = appearance.dockAlpha(
        opaquePref = state.homeOpaqueDock,
        legacyScrimAlpha = dockScrimAlpha(state.homeOpaqueDock),
    )
    val dockBorder = appearance.chromeBorder(hairlineBorderColor())
    val dockTonal = if (appearance.floatingChrome.flatCapsules) 0.dp else 2.dp
    val dockShadow = if (appearance.floatingChrome.flatCapsules) 0.dp else 6.dp
    val dockShape = appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smoothPill)
    // Compact capsule/button tokens (Minimal 48/40dp); legacy 52/44dp else.
    val dockHeight = appearance.floatingChrome.capsuleHeight ?: 52.dp
    val utilitySize = appearance.floatingChrome.utilityButtonSize ?: 44.dp
    val showModeSwitchPill = appearance.floatingChrome.showModeSwitch && state.homeShowModeSwitch
    // ── Start Side: Connectivity & Status Expressive Capsule (Only shown when indicators exist) ──
    if (hasStatusIndicators) {
        Surface(
            shape = dockShape,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = dockAlpha),
            tonalElevation = dockTonal,
            shadowElevation = dockShadow,
            border = dockBorder,
            modifier = Modifier.height(dockHeight),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.headerStatus !is HeaderStatus.None) {
                    DockTintedHeaderStatus(
                        status = state.headerStatus,
                        tintState = appBarIconColorFadedState,
                    )
                }
                if (state.homeGreetingEnabled && state.currentUser != null) {
                    DockTintedText(
                        text = homeGreetingText(state.currentUser.name),
                        tintState = appBarIconColorFadedState,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.padding(horizontal = 4.dp),
                        maxLines = 1,
                    )
                }
                if (state.showClock) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        DockTintedIcon(
                            imageVector = Tabler.Outline.Clock,
                            contentDescription = null,
                            tintState = appBarIconColorFadedState,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            DockTintedText(
                                text = rememberWallClockTimeString(),
                                tintState = appBarIconColorFadedState,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                            if (state.homeClockShowDate) {
                                DockTintedText(
                                    text = rememberWallClockDateString(),
                                    tintState = appBarIconColorFadedState,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
                if (hasPendingSync) {
                    SyncStatusIcon(
                        pendingCountFlow = pendingSyncCount,
                        isDraining = state.offlineMode == OfflineMode.ONLINE,
                        tintState = appBarIconColorFadedState,
                        onClick = callbacks.onShowSyncDetails,
                    )
                }
                if (state.offlineMode != OfflineMode.ONLINE) {
                    val onlineFocusState = rememberTvFocusState()
                    Box(
                        modifier = Modifier
                            .then(onlineFocusState.focusModifier)
                            .tvFocusIndicator(onlineFocusState, CircleShape)
                    ) {
                        OfflineToggleIcon(
                            isGoingOnline = state.isGoingOnline,
                            onToggleOffline = callbacks.onToggleOffline,
                        )
                    }
                }
            }
        }
    }

    // ── End Side: Navigation, Actions & User Expressive Capsule ──
    Surface(
        shape = dockShape,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = dockAlpha),
        tonalElevation = dockTonal,
        shadowElevation = dockShadow,
        border = dockBorder,
        modifier = Modifier.height(dockHeight),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (state.currentUser != null &&
                (state.homeAlwaysShowUserSwitcher || serverUsers.size >= 2)
            ) {
                UserSwitcherChip(
                    currentUser = state.currentUser,
                    users = serverUsers,
                    onUserSwitch = callbacks.onUserSwitch,
                )
            }
            if (showModeSwitchPill) {
                // The design's floating mode pill (music / movie / search);
                // the search segment replaces the standalone search button
                // below, which renders only when this pill is absent.
                ExpressiveModeSwitcherPill(
                    currentMode = state.homeMode,
                    onModeChange = callbacks.onModeChange,
                    onSearch = { callbacks.onSearchExpanded(true) },
                )
            } else if (state.homeShowModeSwitch) {
                ModeSwitch(
                    currentMode = state.homeMode,
                    onModeChange = callbacks.onModeChange,
                )
            }
            state.headerShortcuts.forEach { shortcut ->
                val onShortcutClick = remember(callbacks, shortcut) { { callbacks.onShortcutClick(shortcut) } }
                val onShortcutLongClick = remember(callbacks, shortcut) { { callbacks.onShortcutLongClick(shortcut) } }
                HeaderShortcutIcon(
                    shortcut = shortcut,
                    tintState = appBarIconColorFadedState,
                    onClick = onShortcutClick,
                    onLongClick = onShortcutLongClick,
                )
            }
            val hasRandomPickerShortcut = remember(state.headerShortcuts) {
                state.headerShortcuts.any {
                    (it.target as? ShortcutCatalogTarget.Action)?.action == ShortcutAction.RANDOM_PICK
                }
            }
            if (state.offlineMode == OfflineMode.ONLINE && !hasRandomPickerShortcut) {
                val randomPickerFocusState = rememberTvFocusState()
                Box(
                    modifier = Modifier
                        .then(randomPickerFocusState.focusModifier)
                        .tvFocusIndicator(randomPickerFocusState, CircleShape)
                ) {
                    IconButton(
                        onClick = callbacks.onOpenRandomPicker,
                        modifier = Modifier.size(utilitySize),
                    ) {
                        DockTintedIcon(
                            // Shuffle arrows, not the dice face: the old glyph
                            // read as a generic grid at dock size (V-12).
                            imageVector = Tabler.Outline.ArrowsShuffle,
                            contentDescription = stringResource(Res.string.home_random_picker),
                            tintState = appBarIconColorFadedState,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            if (!showModeSwitchPill) {
                val searchFocusState = rememberTvFocusState()
                Box(
                    modifier = Modifier
                        .then(searchFocusState.focusModifier)
                        .tvFocusIndicator(searchFocusState, CircleShape)
                ) {
                    IconButton(
                        onClick = remember(callbacks) { { callbacks.onSearchExpanded(true) } },
                        modifier = Modifier.size(utilitySize),
                    ) {
                        DockTintedIcon(
                            imageVector = Tabler.Outline.Search,
                            contentDescription = stringResource(Res.string.home_search),
                            tintState = appBarIconColorFadedState,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Which platform's user-switcher menu the app-bar chip has open, if any: the
 * touch [DropdownMenu] idiom ([Touch]) or the TV [TvSafeSheet] ([Tv]). ONE
 * nullable slot behind the former `menuExpanded` / `showTvMenu` boolean fork
 * — two independent flags, so a mid-session TV-mode flip could leave both
 * armed (a flip doesn't close the other platform's flag; each flag only
 * guarded its own renderer). The fork stays at the RENDER site — which arm
 * renders per [LocalTvMode] (the `!isTv` dropdown arm, the `isTv &&` sheet
 * arm, both preserved verbatim) — not in the state, so both-armed is now
 * unrepresentable: the chip's single open path arms exactly one variant of
 * one slot per the mode it observes, and the dismiss paths all null it. The
 * flip edge is structurally moot as a result: a flip mid-open leaves the
 * now-foreign arm unrendered (its platform guard fails) and the slot inert
 * until the next chip click re-arms it with the current mode — the same
 * nothing-renders outcome the old guards produced, minus the state that
 * could describe both menus open at once.
 */
internal enum class AppBarMenu { Touch, Tv }

/**
 * The home app-bar quick user switcher chip. Renders the current user's
 * initials avatar + name; tapping opens a [DropdownMenu] (mobile) or a
 * [TvSafeSheet] (TV) listing every persisted user for the server. Mirrors the
 * `DetailTopBar` overflow-menu idiom (single shared option list, dual
 * renderer); which of the two renders is the [AppBarMenu] slot's arm, chosen
 * at the chip's single open path per the current mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UserSwitcherChip(
    currentUser: UserInfo,
    users: List<UserInfo>,
    onUserSwitch: (String) -> Unit,
) {
    val isTv = LocalTvMode.current
    // Which menu is open — ONE [AppBarMenu] slot (newest arm wins; every
    // open path arms exactly one variant and every dismissal nulls it).
    var activeMenu by remember { mutableStateOf<AppBarMenu?>(null) }

    val colorScheme = MaterialTheme.colorScheme
    val (containerTriplet, onContainerTriplet) = remember(colorScheme) {
        avatarColorPair(colorScheme)
    }
    val (avatarColor, onAvatarColor) = remember(currentUser.name, containerTriplet, onContainerTriplet) {
        avatarColorsFor(currentUser.name, containerTriplet, onContainerTriplet)
    }
    val currentUserAvatarUrl = remember(currentUser.id, currentUser.serverAddress, currentUser.primaryImageTag) {
        userAvatarUrl(currentUser)
    }

    val chipFocusState = rememberTvFocusState()
    Box {
        Row(
            modifier = Modifier
                .then(chipFocusState.focusModifier)
                .tvFocusIndicator(chipFocusState, CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                .appearanceBorder(
                    LocalThemeAppearance.current.bundleBorder(
                        BorderStroke(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                        ),
                    ),
                    CircleShape,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    activeMenu = if (isTv) AppBarMenu.Tv else AppBarMenu.Touch
                }
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            UserAvatar(
                name = currentUser.name,
                size = 20.dp,
                avatarColor = avatarColor,
                onAvatarColor = onAvatarColor,
                imageUrl = currentUserAvatarUrl,
            )
            Text(
                text = currentUser.name.ifBlank { "?" },
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }

        if (!isTv) {
            DropdownMenu(
                expanded = activeMenu == AppBarMenu.Touch,
                onDismissRequest = { activeMenu = null },
            ) {
                val options = rememberUserSwitchOptions(
                    users = users,
                    currentUserId = currentUser.id,
                    onClose = { activeMenu = null },
                    onUserSwitch = onUserSwitch,
                )
                options.forEach { option -> UserSwitchDropdownItem(option) }
            }
        }
    }

    if (isTv && activeMenu == AppBarMenu.Tv) {
        val options = rememberUserSwitchOptions(
            users = users,
            currentUserId = currentUser.id,
            onClose = { activeMenu = null },
            onUserSwitch = onUserSwitch,
        )
        TvSafeSheet(
            onDismissRequest = { activeMenu = null },
            title = stringResource(Res.string.home_switch_user),
        ) {
            options.forEach { option -> UserSwitchTvRow(option) }
        }
    }
}

// The avatar palette helpers live in HomeUserSwitchMenu.kt (avatarColorPair /
// avatarColorsFor) — the single home of that logic for both surfaces.

/**
 * The dock greeting's localized text: a time-of-day prefix (5-12 morning,
 * 12-18 afternoon, otherwise evening) around the user's display name. Pure
 * over its inputs so the pinned-content test can exercise the fold.
 */
@Composable
internal fun homeGreetingText(userName: String): String {
    val hour = rememberWallClockHour()
    val name = userName.ifBlank { "?" }
    val template = when {
        hour in 5..11 -> Res.string.home_greeting_morning
        hour in 12..17 -> Res.string.home_greeting_afternoon
        else -> Res.string.home_greeting_evening
    }
    return stringResource(template, name)
}

package com.raulshma.jellyplay.feature.admin.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Refresh
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.model.JellyPlayContractMismatch
import com.raulshma.jellyplay.core.ui.components.AnimatedSectionEntrance
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusRestorer
import com.raulshma.jellyplay.feature.admin.dashboard.components.ActiveSessionsSection
import com.raulshma.jellyplay.core.model.SessionInfo
import com.raulshma.jellyplay.feature.admin.dashboard.components.BroadcastDialog
import com.raulshma.jellyplay.feature.admin.dashboard.components.LibraryStatsRow
import com.raulshma.jellyplay.feature.admin.dashboard.components.QuickActionsSection
import com.raulshma.jellyplay.feature.admin.dashboard.components.RecentActivityTimeline
import com.raulshma.jellyplay.feature.admin.dashboard.components.RunningTasksCard
import com.raulshma.jellyplay.feature.admin.dashboard.components.ServerHeroHeader
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_plugin_contract_mismatch
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_cancel
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_dashboard_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_refresh
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_restart
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_restart_server_body
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_restart_server_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_shutdown
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_shutdown_server_body
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_shutdown_server_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stop
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stop_session_body
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_stop_session_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_unknown_error
import com.raulshma.jellyplay.feature.admin.generated.resources.jellyplay_bc_sent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    onBack: () -> Unit,
    onScheduledTasks: () -> Unit,
    onDevices: () -> Unit,
    onLogs: () -> Unit,
    onUserStatistics: () -> Unit = {},
    onStaleMedia: () -> Unit = {},
    onWatchedMediaCleanup: () -> Unit = {},
    onPlugins: () -> Unit = {},
    onUsers: () -> Unit = {},
    onBackups: () -> Unit = {},
    /** Gated on the companion plugin's `transcodes` feature; off = no tile. */
    onTranscodes: () -> Unit = {},
    /** Gated on the companion plugin's `analytics` feature; off = no tile. */
    onAnalytics: () -> Unit = {},
    /** Gated on the companion plugin's `hidden-content` feature; off = no tile. */
    onHiddenContent: () -> Unit = {},
    /** Gated on the companion plugin's `maintenance-mode` feature; off = no tile. */
    onMaintenance: () -> Unit = {},
    /** Gated on the companion plugin's `seerr-automations` feature; off = no tile. */
    onSeerrAutomations: () -> Unit = {},
    /** Gated on the companion plugin's `catch-up` feature; off = no tile. */
    onCatchUp: () -> Unit = {},
    /** What's New tile (Wave 4.4), gated on plugin presence. */
    onWhatsNew: () -> Unit = {},
    /** Usage Stats tile (Wave 4.4), gated on `usage-stats`. */
    onUsageStats: () -> Unit = {},
    viewModel: AdminDashboardViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val transcodesEnabled by viewModel.jellyPlayTranscodesEnabled.collectAsStateWithLifecycle()
    val broadcastEnabled by viewModel.jellyPlayBroadcastEnabled.collectAsStateWithLifecycle()
    val analyticsEnabled by viewModel.jellyPlayAnalyticsEnabled.collectAsStateWithLifecycle()
    val hiddenContentEnabled by viewModel.jellyPlayHiddenContentEnabled.collectAsStateWithLifecycle()
    val maintenanceEnabled by viewModel.jellyPlayMaintenanceEnabled.collectAsStateWithLifecycle()
    val seerrAutomationsEnabled by viewModel.jellyPlaySeerrAutomationsEnabled.collectAsStateWithLifecycle()
    val catchUpEnabled by viewModel.jellyPlayCatchUpEnabled.collectAsStateWithLifecycle()
    val whatsNewEnabled by viewModel.jellyPlayWhatsNewEnabled.collectAsStateWithLifecycle()
    val usageStatsEnabled by viewModel.jellyPlayUsageStatsEnabled.collectAsStateWithLifecycle()
    val contractMismatch by viewModel.jellyPlayContractMismatch.collectAsStateWithLifecycle()
    val pluginVersion by viewModel.jellyPlayPluginVersion.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val backgroundColorState = rememberScreenBackgroundColorState()
    val bus = LocalUserMessageBus.current

    // Resolve the companion-plugin gate when the dashboard becomes visible —
    // UNKNOWN → one probe (no-op once AVAILABLE/UNAVAILABLE, re-armed by the
    // store's identity reset). Without this the Quick Actions tile would stay
    // hidden until the user visited settings.
    LaunchedEffect(Unit) {
        viewModel.refreshJellyPlayPluginStatus()
    }

    // TV focus-on-launch: focus the first quick action once content arrives so D-pad input lands on
    // content, not the navigation drawer.
    val contentFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = contentFocusRequester,
        itemCount = if (state.isLoading || state.error != null) 0 else 1,
        tag = "admin_dashboard_init",
    )

    var showRestartDialog by remember { mutableStateOf(false) }
    var showShutdownDialog by remember { mutableStateOf(false) }

    // The "Send broadcast" composer state: the three fields live
    // here so reopening keeps the draft, the in-flight flag spans the request
    // (Send/Cancel disabled until it settles), and a failure keeps the dialog
    // open over its inline error line. Success closes + posts the bus message
    // (the admin module's toast/snackbar idiom).
    var showBroadcastDialog by remember { mutableStateOf(false) }
    var broadcastTitle by remember { mutableStateOf("") }
    var broadcastBody by remember { mutableStateOf("") }
    var broadcastUrl by remember { mutableStateOf("") }
    var isBroadcasting by remember { mutableStateOf(false) }
    var broadcastFailed by remember { mutableStateOf(false) }
    val broadcastSentMessage = stringResource(Res.string.jellyplay_bc_sent)

    if (showBroadcastDialog) {
        BroadcastDialog(
            title = broadcastTitle,
            body = broadcastBody,
            url = broadcastUrl,
            isSending = isBroadcasting,
            sendFailed = broadcastFailed,
            onTitleChange = { broadcastTitle = it; broadcastFailed = false },
            onBodyChange = { broadcastBody = it; broadcastFailed = false },
            onUrlChange = { broadcastUrl = it; broadcastFailed = false },
            onConfirm = {
                isBroadcasting = true
                viewModel.submitBroadcast(
                    title = broadcastTitle.trim(),
                    body = broadcastBody.trim(),
                    url = broadcastUrl.trim().takeIf { it.isNotBlank() },
                ) { success ->
                    isBroadcasting = false
                    if (success) {
                        showBroadcastDialog = false
                        broadcastTitle = ""
                        broadcastBody = ""
                        broadcastUrl = ""
                        bus.info(broadcastSentMessage)
                    } else {
                        broadcastFailed = true
                    }
                }
            },
            onDismiss = {
                if (!isBroadcasting) {
                    showBroadcastDialog = false
                    broadcastFailed = false
                }
            },
        )
    }

    if (showRestartDialog) {
        ConfirmDialog(
            title = stringResource(Res.string.admin_restart_server_title),
            message = stringResource(Res.string.admin_restart_server_body),
            confirmText = stringResource(Res.string.admin_restart),
            dismissText = stringResource(Res.string.admin_cancel),
            tone = ConfirmTone.NEUTRAL,
            onConfirm = {
                showRestartDialog = false
                viewModel.restartServer()
            },
            onDismiss = { showRestartDialog = false },
        )
    }

    if (showShutdownDialog) {
        ConfirmDialog(
            title = stringResource(Res.string.admin_shutdown_server_title),
            message = stringResource(Res.string.admin_shutdown_server_body),
            confirmText = stringResource(Res.string.admin_shutdown),
            dismissText = stringResource(Res.string.admin_cancel),
            tone = ConfirmTone.NEUTRAL,
            onConfirm = {
                showShutdownDialog = false
                viewModel.shutdownServer()
            },
            onDismiss = { showShutdownDialog = false },
        )
    }

    // Stop active playback confirm dialog. Session to stop is held in VM
    // state so it survives recomposition; dismissed on confirm/cancel/away-tap.
    state.pendingStopSession.item?.let { session ->
        ConfirmDialog(
            title = stringResource(Res.string.admin_stop_session_title),
            message = stringResource(
                Res.string.admin_stop_session_body,
                session.userName.ifBlank { session.deviceName },
            ),
            confirmText = stringResource(Res.string.admin_stop),
            dismissText = stringResource(Res.string.admin_cancel),
            tone = ConfirmTone.DESTRUCTIVE,
            confirmLoading = state.isStoppingSession,
            onConfirm = { viewModel.stopSession() },
            onDismiss = { viewModel.dismissStopSessionDialog() },
        )
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_dashboard_title),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        actions = {
            Box(
                modifier = Modifier
                    .padding(4.dp)
                    .focusIndicator(CircleShape)
                    .clip(CircleShape)
                    .clickable(onClick = { viewModel.loadDashboard() }),
            ) {
                Icon(
                    Tabler.Outline.Refresh,
                    contentDescription = stringResource(Res.string.admin_refresh),
                    modifier = Modifier.padding(12.dp).size(20.dp),
                )
            }
        },
    ) {
        when {
            state.isLoading -> {
                ScreenLoadingState(modifier = Modifier.fillMaxSize())
            }
            state.error != null -> {
                ErrorScreen(
                    message = state.error ?: stringResource(Res.string.admin_unknown_error),
                    onRetry = { viewModel.loadDashboard() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            else -> {
                val useGrid = adaptiveInfo.windowSizeClass == WindowSizeClass.Expanded
                DashboardContent(
                    state = state,
                    useGrid = useGrid,
                    contentPadding = adaptiveInfo.contentPadding(false) - 8.dp,
                    bottomPadding = adaptiveInfo.bottomPadding(isTv),
                    onRestart = { showRestartDialog = true },
                    onShutdown = { showShutdownDialog = true },
                    onScanLibrary = viewModel::scanLibrary,
                    onScheduledTasks = onScheduledTasks,
                    onDevices = onDevices,
                    onLogs = onLogs,
                    onUserStatistics = onUserStatistics,
                    onStaleMedia = onStaleMedia,
                    onWatchedMediaCleanup = onWatchedMediaCleanup,
                    onPlugins = onPlugins,
                    onUsers = onUsers,
                    onBackups = onBackups,
                    onTranscodes = onTranscodes,
                    showTranscodes = transcodesEnabled,
                    onBroadcast = { showBroadcastDialog = true },
                    showBroadcast = broadcastEnabled,
                    onAnalytics = onAnalytics,
                    showAnalytics = analyticsEnabled,
                    onHiddenContent = onHiddenContent,
                    showHiddenContent = hiddenContentEnabled,
                    onMaintenance = onMaintenance,
                    showMaintenance = maintenanceEnabled,
                    onSeerrAutomations = onSeerrAutomations,
                    showSeerrAutomations = seerrAutomationsEnabled,
                    onCatchUp = onCatchUp,
                    showCatchUp = catchUpEnabled,
                    onWhatsNew = onWhatsNew,
                    showWhatsNew = whatsNewEnabled,
                    onUsageStats = onUsageStats,
                    showUsageStats = usageStatsEnabled,
                    contractMismatch = contractMismatch,
                    pluginVersion = pluginVersion,
                    onStopSession = { viewModel.showStopSessionDialog(it) },
                    contentFocusRequester = contentFocusRequester,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun DashboardContent(
    state: AdminDashboardState,
    useGrid: Boolean,
    contentPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onRestart: () -> Unit,
    onShutdown: () -> Unit,
    onScanLibrary: () -> Unit,
    onScheduledTasks: () -> Unit,
    onDevices: () -> Unit,
    onLogs: () -> Unit,
    onUserStatistics: () -> Unit = {},
    onStaleMedia: () -> Unit = {},
    onWatchedMediaCleanup: () -> Unit = {},
    onPlugins: () -> Unit = {},
    onUsers: () -> Unit = {},
    onBackups: () -> Unit = {},
    onTranscodes: () -> Unit = {},
    showTranscodes: Boolean = false,
    /** Gated on the companion plugin's `events` feature; off = no tile. */
    onBroadcast: () -> Unit = {},
    showBroadcast: Boolean = false,
    /** Gated on the companion plugin's `analytics` feature; off = no tile. */
    onAnalytics: () -> Unit = {},
    showAnalytics: Boolean = false,
    /** Gated on the companion plugin's `hidden-content` feature; off = no tile. */
    onHiddenContent: () -> Unit = {},
    /** Gated on the companion plugin's `maintenance-mode` feature; off = no tile. */
    onMaintenance: () -> Unit = {},
    showHiddenContent: Boolean = false,
    showMaintenance: Boolean = false,
    /** Gated on the companion plugin's `seerr-automations` feature; off = no tile. */
    onSeerrAutomations: () -> Unit = {},
    showSeerrAutomations: Boolean = false,
    /** Gated on the companion plugin's `catch-up` feature; off = no tile. */
    onCatchUp: () -> Unit = {},
    showCatchUp: Boolean = false,
    /** What's New tile (Wave 4.4), gated on plugin presence. */
    onWhatsNew: () -> Unit = {},
    showWhatsNew: Boolean = false,
    /** Usage Stats tile (Wave 4.4), gated on `usage-stats`. */
    onUsageStats: () -> Unit = {},
    showUsageStats: Boolean = false,
    /** Non-null when the probe decoded a payload this client's contract gate refuses — the one-line drift hint (the plugin tiles gate closed). */
    contractMismatch: JellyPlayContractMismatch? = null,
    /** The plugin's served version from the last decoded probe (names the server's build in the hint). */
    pluginVersion: String? = null,
    onStopSession: (SessionInfo) -> Unit = {},
    contentFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .tvFocusRestorer()
            .focusGroup()
            .focusRequester(contentFocusRequester)
            .verticalScroll(rememberScrollState())
            .padding(
                start = contentPadding,
                end = contentPadding,
                top = 8.dp,
                bottom = bottomPadding,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        state.systemInfo?.let { info ->
            AnimatedSectionEntrance(visible = true) {
                ServerHeroHeader(
                    systemInfo = info,
                    isRestarting = state.isRestarting,
                    isShuttingDown = state.isShuttingDown,
                    libraryScanState = state.libraryScanState,
                    onRestart = onRestart,
                    onShutdown = onShutdown,
                    onScanLibrary = onScanLibrary,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }

        state.itemCounts?.let { counts ->
            AnimatedSectionEntrance(visible = true) {
                LibraryStatsRow(counts = counts)
            }
        }

        if (useGrid) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.runningTasks.isNotEmpty()) {
                        AnimatedSectionEntrance(visible = true) {
                            RunningTasksCard(
                                tasks = state.runningTasks,
                                onViewAll = onScheduledTasks,
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.sessions.isNotEmpty()) {
                        AnimatedSectionEntrance(visible = true) {
                            ActiveSessionsSection(
                                sessions = state.sessions,
                                onViewAll = onDevices,
                                onStop = onStopSession,
                            )
                        }
                    }
                }
            }
        } else {
            if (state.runningTasks.isNotEmpty()) {
                AnimatedSectionEntrance(visible = true) {
                    RunningTasksCard(
                        tasks = state.runningTasks,
                        onViewAll = onScheduledTasks,
                    )
                }
            }

            if (state.sessions.isNotEmpty()) {
                AnimatedSectionEntrance(visible = true) {
                    ActiveSessionsSection(
                        sessions = state.sessions,
                        onViewAll = onDevices,
                        onStop = onStopSession,
                    )
                }
            }
        }

        if (state.recentActivity.isNotEmpty()) {
            AnimatedSectionEntrance(visible = true) {
                RecentActivityTimeline(
                    entries = state.recentActivity,
                    onViewAll = onLogs,
                )
            }
        }

        // The one face a refused contract gets here: the plugin tiles above
        // all gate closed, so without this line the drift would look like a
        // stock server (the settings screen carries the full banner).
        val mismatch = contractMismatch
        if (mismatch != null) {
            val supported = mismatch.supportedRangeLabel
            Text(
                text = stringResource(
                    Res.string.admin_plugin_contract_mismatch,
                    mismatch.servedContractVersion.toString(),
                    supported,
                    pluginVersion ?: "",
                ),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        AnimatedSectionEntrance(visible = true) {
            QuickActionsSection(
                onScheduledTasks = onScheduledTasks,
                onDevices = onDevices,
                onLogs = onLogs,
                onUserStatistics = onUserStatistics,
                onStaleMedia = onStaleMedia,
                onWatchedMediaCleanup = onWatchedMediaCleanup,
                onPlugins = onPlugins,
                onUsers = onUsers,
                onBackups = onBackups,
                showTranscodes = showTranscodes,
                onTranscodes = onTranscodes,
                showBroadcast = showBroadcast,
                onBroadcast = onBroadcast,
                showAnalytics = showAnalytics,
                onAnalytics = onAnalytics,
                showHiddenContent = showHiddenContent,
                onHiddenContent = onHiddenContent,
                showMaintenance = showMaintenance,
                onMaintenance = onMaintenance,
                showSeerrAutomations = showSeerrAutomations,
                onSeerrAutomations = onSeerrAutomations,
                showCatchUp = showCatchUp,
                onCatchUp = onCatchUp,
                showWhatsNew = showWhatsNew,
                onWhatsNew = onWhatsNew,
                showUsageStats = showUsageStats,
                onUsageStats = onUsageStats,
            )
        }
    }
}

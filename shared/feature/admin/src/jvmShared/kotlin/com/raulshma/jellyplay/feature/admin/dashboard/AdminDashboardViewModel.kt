package com.raulshma.jellyplay.feature.admin.dashboard

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.data.session.JellyPlayCapabilityState
import com.raulshma.jellyplay.core.model.ItemCounts
import com.raulshma.jellyplay.core.model.PendingConfirmation
import com.raulshma.jellyplay.core.model.ScheduledTaskInfo
import com.raulshma.jellyplay.core.model.SessionInfo
import com.raulshma.jellyplay.core.model.SystemInfo
import com.raulshma.jellyplay.core.model.TaskState
import com.raulshma.jellyplay.core.network.realtime.StampedList
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@Immutable
data class AdminDashboardState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val systemInfo: SystemInfo? = null,
    val itemCounts: ItemCounts? = null,
    val runningTasks: List<ScheduledTaskInfo> = emptyList(),
    val sessions: List<SessionInfo> = emptyList(),
    val recentActivity: List<com.raulshma.jellyplay.core.model.ActivityLogEntry> = emptyList(),
    val isRestarting: Boolean = false,
    val isShuttingDown: Boolean = false,
    val libraryScanState: LibraryScanState = LibraryScanState.Idle,
    /**
     * Stop-confirmation machine (replaces the old nullable pendingStopSession).
     * Settle arm: clears on SUCCESS only — a failed stop keeps the dialog open
     * over the "Stop failed" error. Guard source: the machine's dismiss/
     * confirm rule; [isStoppingSession] is the caller-owned in-flight fact.
     */
    val pendingStopSession: PendingConfirmation<SessionInfo> = PendingConfirmation(),
    /** True while a stop request is in flight (disables the confirm button). */
    val isStoppingSession: Boolean = false,
)

class AdminDashboardViewModel(
    private val adminRepository: AdminRepository,
    /**
     * The dashboard's live session feed seam, nullable-with-default (the
     * plugin seams' pattern) so the direct-construction test harnesses
     * compile. Backs the session list's WS push — a null feed (direct
     * construction) keeps the pre-feed behavior: the REST snapshot seeds the
     * list and pull-to-refresh / stop-session re-read it.
     */
    private val sessionFeed: com.raulshma.jellyplay.core.data.repository.AdminSessionFeed? = null,
    /**
     * The JellyPlay companion-plugin seam, nullable-with-default
     * (SettingsViewModel pattern) so the direct-construction test harnesses
     * compile. Backs the Quick Actions "Transcodes" tile's gate — the tile is
     * offered only when the probe reports AVAILABLE **and** the `transcodes`
     * feature key is present; a null store (or a stock server) never shows it.
     */
    private val jellyPlayStatusStore: com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore? = null,
    /**
     * The per-feature gate seam (probe AND the user's toggle) over the store
     * above. Nullable-with-default; without it the gate's probe-only fallback
     * keeps the pre-toggle behavior.
     */
    private val jellyPlayFeatureGate: com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate? = null,
    /**
     * The plugin api client behind the "Send broadcast" composer (POST
     * jellyplay/broadcast, riding the `events` stream). Nullable-with-
     * default like the seams above; the send is refused while either gate is
     * unwired, so direct construction (tests) simply can't broadcast.
     */
    private val jellyPlayPluginApiClient: com.raulshma.jellyplay.core.network.api.JellyPlayEventsRoutes? = null,
) : JellyPlayViewModel() {

    private val _uiState = stateFlow(AdminDashboardState())
    val uiState: StateFlow<AdminDashboardState> = _uiState.flow

    /**
     * The shared capability gate (the plugin capability gate module) — the
     * probe-once-while-UNKNOWN / re-arm-on-identity-reset / gate-reads-the-
     * store discipline that the tiles' gates would otherwise re-wire per
     * flow. Null with
     * the store: tiles whose seams are unwired (direct construction, tests)
     * simply never render.
     */
    private val capabilityGate = jellyPlayStatusStore?.let {
        com.raulshma.jellyplay.core.data.session.JellyPlayCapabilityGate(it, scope)
    }

    /**
     * The nullable-seam gate every plugin tile rides (the shared capability
     * gate's tri-state mapped onto the tile's Boolean): the gate's verdict —
     * the ONE gate seam when wired, its probe-only fallback when the toggle
     * seam is absent, else constant false.
     */
    private fun pluginFeatureEnabled(featureKey: String): StateFlow<Boolean> {
        val gate = capabilityGate
            ?: return MutableStateFlow(false)
        // Eagerly: the sendBroadcast backstop reads `.value` without holding a
        // collector — the pre-gate-module flow was eagerly shared too.
        return gate.state(featureKey, jellyPlayFeatureGate)
            .map { it == JellyPlayCapabilityState.Available }
            .stateIn(scope, SharingStarted.Eagerly, false)
    }

    /**
     * Whether the dashboard may offer the companion-plugin transcodes monitor:
     * plugin AVAILABLE + [com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.Transcodes]
     * + the user's per-feature toggle (the ONE gate seam's reactive arm).
     * Always false without the plugin seam — the tile simply never renders.
     */
    val jellyPlayTranscodesEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.Transcodes)

    /**
     * Whether the dashboard may offer the "Send broadcast" composer: the
     * transcodes tile's gate shape over the `events` feature key (broadcasts
     * fan out to connected clients over the plugin's events stream — no
     * stream, no broadcast). Always false without the plugin seam.
     */
    val jellyPlayBroadcastEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.Events)

    /**
     * Whether the dashboard may offer the analytics dashboard tile: the
     * transcodes tile's gate shape over the `analytics` feature key (an
     * admin-only aggregate surface, gated on probe AND the per-feature toggle
     * like its siblings). Always false without the plugin seam.
     */
    val jellyPlayAnalyticsEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.Analytics)

    /**
     * Whether the dashboard may offer the cross-user Hidden Content editor
     * tile: the analytics tile's gate shape over the `hidden-content` key.
     */
    val jellyPlayHiddenContentEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.HiddenContent)

    /**
     * Whether the dashboard may offer the Maintenance Mode tile: the
     * hidden-content tile's gate shape over the `maintenance-mode` key.
     */
    val jellyPlayMaintenanceEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.MaintenanceMode)

    /**
     * Whether the dashboard may offer the Seerr automations tile: the
     * maintenance tile's gate shape over the `seerr-automations` key.
     */
    val jellyPlaySeerrAutomationsEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.SeerrAutomations)

    /**
     * Whether the dashboard may offer the Catch Up admin tile: the
     * seerr-automations tile's gate shape over the `catch-up` key.
     */
    val jellyPlayCatchUpEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.CatchUp)

    /** What's New tile: rides plugin presence via the settings-sync meta key. */
    val jellyPlayWhatsNewEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.SettingsSync)

    /** Usage Stats tile: the `usage-stats` opt-in gate. */
    val jellyPlayUsageStatsEnabled: StateFlow<Boolean> =
        pluginFeatureEnabled(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.UsageStats)

    /**
     * The plugin's own version from the last decoded probe (null before it) —
     * the dashboard's contract-mismatch line names it.
     */
    val jellyPlayPluginVersion: StateFlow<String?> =
        jellyPlayStatusStore?.servedPluginVersion
            ?: MutableStateFlow(null)

    /**
     * Non-null when the last probe decoded a capabilities payload whose
     * contractVersion this client refuses — the dashboard's one-line drift
     * hint (the settings screen carries the full banner; here the plugin
     * tiles simply never render). Null without the plugin seam.
     */
    val jellyPlayContractMismatch: StateFlow<com.raulshma.jellyplay.core.model.JellyPlayContractMismatch?> =
        jellyPlayStatusStore?.contractMismatch
            ?: MutableStateFlow(null)

    /**
     * Sends the composer's broadcast (POST jellyplay/broadcast; the server
     * answers 202 and fans the toast-style event out over the events stream).
     * Refused while either plugin seam is unwired or the gate is closed —
     * the [jellyPlayBroadcastEnabled] gate keeps the tile hidden, this is the
     * send-time backstop (the transcodes VM's gate discipline). The Result is
     * returned so the caller posts the success/error feedback through the
     * shared user-message bus (the admin module's toast/snackbar idiom).
     */
    suspend fun sendBroadcast(title: String, body: String, url: String?): Result<Unit> {
        val client = jellyPlayPluginApiClient ?: return Result.failure(IllegalStateException("JellyPlay plugin unavailable"))
        if (jellyPlayBroadcastEnabled.value != true) {
            return Result.failure(IllegalStateException("JellyPlay broadcast gate closed"))
        }
        return client.broadcast(title, body, url?.takeIf { it.isNotBlank() })
    }

    /**
     * The screen's fire-and-forget entry: [sendBroadcast] on the VM scope with
     * the settled outcome folded into a single boolean callback (true = the
     * 202 accepted, false = any refusal/failure).
     */
    fun submitBroadcast(title: String, body: String, url: String?, onResult: (Boolean) -> Unit) {
        launch {
            onResult(sendBroadcast(title, body, url).isSuccess)
        }
    }

    /**
     * One capabilities probe; called when the dashboard becomes visible so the
     * plugin tiles' gates resolve without a settings detour. The shared
     * capability gate's arm — the store itself only acts while UNKNOWN — a
     * stock server eats exactly one probe per visit.
     */
    fun refreshJellyPlayPluginStatus() {
        capabilityGate?.arm()
    }

    /**
     * The optimistic grace-window machine ([LibraryScanWindow], extracted):
     * armed when the user triggers a scan, disarmed the moment the WS
     * confirms RUNNING, and cleared when it expires unconfirmed. The former
     * private AtomicLong + constants moved with the machine.
     */
    private val scanWindow = LibraryScanWindow()

    /** The WS-push freshness rule ([WsTaskFreshness], extracted). */
    private val wsTasksFreshness = WsTaskFreshness()

    /**
     * The session push's freshness arm — the same [WsTaskFreshness] 30s-of-
     * silence heuristic over the session feed's push stamp.
     */
    private val wsSessionsFreshness = WsTaskFreshness()

    // The last stamped snapshots actually received by this VM's collectors
    // (null = no push received yet). The stamp is read from the SAME emission
    // that painted the list, recorded in that collector turn — a replayed
    // snapshot therefore carries its original push time, never the
    // collection time and never a fresher stamp than its own payload.
    // Written by the collectors and read by loadDashboard, all on the
    // viewModelScope (main-confined), so no synchronization is needed.
    private var latestTasksPush: StampedList<ScheduledTaskInfo>? = null
    private var latestSessionsPush: StampedList<SessionInfo>? = null

    init {
        loadDashboard()
        observeScheduledTasks()
        observeScanLibraryTask()
        observeSessions()
    }

    /**
     * Tasks currently executing — shared by the REST seed and the WS push
     * below. Hidden tasks are excluded on both paths: the REST fetch asks for
     * all tasks (`isHidden = null`), so the filter must live here rather than
     * only in the WS collector, or a hidden RUNNING task from the seed would
     * vanish on the first WS push.
     */
    private fun List<ScheduledTaskInfo>.running() =
        filter { !it.isHidden && it.state == TaskState.RUNNING }

    fun loadDashboard() {
        launch {
            // Access control is enforced by AdminRouteContainer before this
            // screen is reached; the server still 403s as a backstop.
            // Declared variant (see loadInto): this VM's historical ladder was
            // try/catch + getOrThrow with a persisted-error settle — expressed
            // here as a getOrThrow fetch over runCatchingRethrowingCancellation
            // so a thrown exception lands in the failure arm exactly like the
            // old catch did, while cancellation propagates instead of settling
            // as a persisted error.
            loadInto(
                start = { _uiState.update { it.copy(isLoading = true, error = null) } },
                fetch = { runCatchingRethrowingCancellation { adminRepository.getDashboardSummary().getOrThrow() } },
                onSuccess = { summary ->
                    val running = summary.tasks.running()
                    // Seed the scan state from the initial REST snapshot so the
                    // button reflects an in-progress scan before the first WS
                    // push lands. Subsequent updates come from [observeScanLibraryTask].
                    applyScanTask(summary.tasks.firstOrNull { it.key == KEY_SCAN_LIBRARY })
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            systemInfo = summary.systemInfo,
                            itemCounts = summary.itemCounts,
                            // Initial snapshot only: seeds the running-task card
                            // before the first WS push. While pushes land
                            // (replay = 1 + 1 Hz cadence) the socket owns this
                            // field — but a silent socket must not freeze it
                            // either; see [wsTasksFresh].
                            runningTasks = if (wsTasksFresh()) it.runningTasks else running,
                            // Same seeding rule as the running-task card: the
                            // REST snapshot seeds the session list only while
                            // session pushes are stale/absent ([wsSessionsFresh]) —
                            // a live feed must not be rolled back by a slow REST
                            // read.
                            sessions = if (wsSessionsFresh()) it.sessions else summary.sessions,
                            recentActivity = summary.recentActivity,
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isLoading = false, error = e.message) }
                },
            )
        }
    }

    /**
     * True while WS task pushes are recent enough to be trusted over a REST
     * snapshot — the extracted [WsTaskFreshness] rule (1 Hz cadence; 30 s of
     * silence means the socket is dead). Freshness is judged from the stamp
     * carried by the last stamped snapshot this VM received, not from
     * collection: the shared flow replays its last emission to every new
     * collector, and that replay can be arbitrarily old.
     */
    private fun wsTasksFresh(): Boolean =
        latestTasksPush?.let { wsTasksFreshness.isFresh(it.pushedAtMs) } ?: false

    /**
     * Live running-task list from the WebSocket `ScheduledTasksInfo` push
     * (full list, 1 Hz, over the shared socket — the same single source of
     * truth [observeScanLibraryTask] reads). Replaces the prior 15 s REST
     * polling loop, which raced the socket as a second source of truth.
     *
     * [loadDashboard]'s REST snapshot seeds
     * [AdminDashboardState.runningTasks] only while pushes are landing
     * ([wsTasksFresh]); afterwards the socket owns the field, so a slow
     * REST response can never flicker the UI back to older data. Hidden
     * tasks are filtered out by [running], on both the REST seed and the
     * WS push.
     *
     * Each push passes the [RunningTasksGate] before it can publish: a push
     * that changed nothing the running-task card renders (the common case —
     * a running task's progress double drifting sub-percent at the 1 Hz
     * cadence) leaves the state untouched, so the dashboard neither rebuilds
     * its state object nor recomposes.
     */
    private fun observeScheduledTasks() {
        launch {
            adminRepository.scheduledTasks.collect { stamped ->
                // Record the snapshot before the gate: freshness advances on
                // every push, even one the gate suppresses as presentationally
                // unchanged.
                latestTasksPush = stamped
                val running = stamped.value.running()
                _uiState.update { current ->
                    if (RunningTasksGate.presentationChanged(current.runningTasks, running)) {
                        current.copy(runningTasks = running)
                    } else {
                        current
                    }
                }
            }
        }
    }

    /**
     * Live session list from the WebSocket `Sessions` push (the full array,
     * server cadence, over the shared socket — the feed the task list already
     * rides). Replaces the stale-until-refresh behavior: the REST snapshot
     * seeds ([loadDashboard], [stopSession]'s sessions-only re-read) and the
     * feed reconciles the list as pushes land.
     *
     * Each push passes the [SessionsGate] before it can publish — a push that
     * changed nothing the session card renders (a playing session's position
     * ticks drifting, the common case) leaves the state untouched.
     */
    private fun observeSessions() {
        val feed = sessionFeed ?: return
        launch {
            feed.sessions.collect { stamped ->
                // Record the snapshot before the gate (see observeScheduledTasks).
                latestSessionsPush = stamped
                val sessions = stamped.value
                _uiState.update { current ->
                    if (SessionsGate.presentationChanged(current.sessions, sessions)) {
                        current.copy(sessions = sessions)
                    } else {
                        current
                    }
                }
            }
        }
    }

    /** The session feed's freshness arm (see [wsTasksFresh] for the rule). */
    private fun wsSessionsFresh(): Boolean =
        latestSessionsPush?.let { wsSessionsFreshness.isFresh(it.pushedAtMs) } ?: false

    fun restartServer() {
        launch {
            _uiState.update { it.copy(isRestarting = true) }
            val result = adminRepository.restartServer()
            if (result.isSuccess) {
                delay(3000)
                _uiState.update { it.copy(isRestarting = false, error = null) }
                loadDashboard()
            } else {
                _uiState.update {
                    it.copy(
                        isRestarting = false,
                        error = "Restart failed: ${UserErrorMessages.resolve(result, "unknown error")}",
                    )
                }
            }
        }
    }

    fun shutdownServer() {
        launch {
            _uiState.update { it.copy(isShuttingDown = true) }
            val result = adminRepository.shutdownServer()
            if (result.isSuccess) {
                _uiState.update { it.copy(isShuttingDown = false, error = null) }
            } else {
                _uiState.update {
                    it.copy(
                        isShuttingDown = false,
                        error = "Shutdown failed: ${UserErrorMessages.resolve(result, "unknown error")}",
                    )
                }
            }
        }
    }

    /** Opens the "stop this session's playback?" confirm dialog. */
    fun showStopSessionDialog(session: SessionInfo) {
        _uiState.update { it.copy(pendingStopSession = it.pendingStopSession.hold(session)) }
    }

    /**
     * Refused while a stop is in flight (machine rule; [AdminDashboardState.isStoppingSession]
     * is the caller-owned fact) — the dialog stays open until the request settles.
     */
    fun dismissStopSessionDialog() {
        _uiState.update { it.copy(pendingStopSession = it.pendingStopSession.dismiss(it.isStoppingSession)) }
    }

    /**
     * Stops active playback on the session currently pending confirmation.
     * Issues Jellyfin's play-state STOP command, then refreshes ONLY the
     * sessions read — the stop changed nothing else on the dashboard (system
     * info, item counts, tasks, activity are untouched server-side), so the
     * full summary ladder's 4–5 round trips would be spent to re-read data
     * that did not move. A failed sessions refetch leaves the stale list on
     * screen without an error (the next pull-to-refresh reconciles it — the
     * stop itself succeeded and its settle arm ran).
     *
     * Settle arm: clears on SUCCESS only — the failure arm leaves the pending
     * session held so the dialog stays open over the "Stop failed" error.
     * [AdminDashboardState.isStoppingSession] spans the request so a second
     * confirm and a dismiss are refused.
     */
    fun stopSession() {
        val session = _uiState.value.pendingStopSession.confirm(inFlight = _uiState.value.isStoppingSession) ?: return
        launch {
            _uiState.update { it.copy(isStoppingSession = true) }
            val result = adminRepository.stopSession(session.id)
            if (result.isSuccess) {
                _uiState.update {
                    it.copy(
                        isStoppingSession = false,
                        pendingStopSession = it.pendingStopSession.clear(),
                        error = null,
                    )
                }
                adminRepository.getSessions().onSuccess { sessions ->
                    _uiState.update { it.copy(sessions = sessions) }
                }
            } else {
                _uiState.update {
                    it.copy(
                        isStoppingSession = false,
                        error = "Stop failed: ${UserErrorMessages.resolve(result, "unknown error")}",
                    )
                }
            }
        }
    }

    /**
     * Starts a media-library scan by triggering Jellyfin's built-in
     * "Scan media library" scheduled task ([KEY_SCAN_LIBRARY]). Live progress
     * then flows in over WebSocket via the repository's task channel
     * (the same `ScheduledTasksInfo` push jellyfin-web relies on).
     *
     * We set an optimistic grace window because the server takes a beat to
     * flip the task IDLE → RUNNING after the start request, and a WS push
     * landing in that window would report IDLE and collapse the UI. Once the
     * WS confirms RUNNING the window is cleared; a later IDLE means "done".
     */
    fun scanLibrary() {
        if (_uiState.value.libraryScanState is LibraryScanState.Running) return
        scanWindow.start()
        launch {
            _uiState.update { it.copy(libraryScanState = LibraryScanState.Running(progress = null)) }
            adminRepository.startLibraryScan()
        }
    }

    /**
     * Live library-scan state from the WebSocket `ScheduledTasksInfo` push.
     * Replaces the prior REST polling loop, which could not deliver progress
     * updates faster than its 2s interval and raced the server's IDLE→RUNNING
     * flip.
     */
    private fun observeScanLibraryTask() {
        launch {
            adminRepository.libraryScanTask.collect { task -> applyScanTask(task) }
        }
    }

    /**
     * Reflects the "Scan media library" task's [ScheduledTaskInfo] into
     * [libraryScanState], honoring the optimistic window started by [scanLibrary].
     * The window machine is the extracted [LibraryScanWindow]; the
     * `state == TaskState.RUNNING` comparisons here deliberately stay raw-enum
     * code — they read the domain fact "the server reports the task running",
     * not a presentation decision.
     */
    private fun applyScanTask(scanTask: ScheduledTaskInfo?) {
        // Server has actually started running — no more optimistic hold.
        if (scanTask?.state == TaskState.RUNNING) {
            scanWindow.confirmRunning()
        }
        val nextState = when {
            scanTask?.state == TaskState.RUNNING ->
                LibraryScanState.Running(progress = scanTask.currentProgressPercentage)
            // Server still IDLE but within the grace window following a user
            // tap: preserve the optimistic Running(null) state.
            scanWindow.isActive() -> LibraryScanState.Running(progress = null)
            else -> LibraryScanState.Idle
        }
        // If the grace window expired without ever observing RUNNING, give up
        // the optimistic hold so the UI can settle to Idle.
        if (nextState is LibraryScanState.Idle) {
            scanWindow.clear()
        }
        _uiState.update { it.copy(libraryScanState = nextState) }
    }

    private companion object {
        // Jellyfin scheduled-task key for "Scan media library".
        const val KEY_SCAN_LIBRARY = "RefreshLibrary"
    }
}

/**
 * State of the media-library scan surfaced on the dashboard hero card.
 */
@Immutable
sealed interface LibraryScanState {
    data object Idle : LibraryScanState
    data class Running(val progress: Double?) : LibraryScanState
}

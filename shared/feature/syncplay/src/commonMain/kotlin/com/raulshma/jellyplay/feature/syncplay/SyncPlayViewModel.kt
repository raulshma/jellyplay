package com.raulshma.jellyplay.feature.syncplay

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.concurrency.PollSpec
import com.raulshma.jellyplay.core.concurrency.RefreshCycle
import com.raulshma.jellyplay.core.data.repository.SyncPlayRepository
import com.raulshma.jellyplay.core.data.syncplay.SyncPlayEvent
import com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastStore
import com.raulshma.jellyplay.core.model.wallNowMillis
import com.raulshma.jellyplay.core.model.PendingConfirmation
import com.raulshma.jellyplay.core.model.SyncPlayGroup
import com.raulshma.jellyplay.core.model.SyncPlayGroupInfo
import com.raulshma.jellyplay.core.model.SyncPlayJoinBehavior
import com.raulshma.jellyplay.core.model.SyncPlayRepeatMode
import com.raulshma.jellyplay.core.model.SyncPlayShuffleMode
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import com.raulshma.jellyplay.feature.syncplay.generated.resources.Res
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_error_create_group
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_error_join_group
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_error_leave_group
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_error_load_groups
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_join_disabled
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * The group-list load phase — the sealed machine that replaced the former
 * `isLoading` / `error` / `groups` boolean-and-nullable soup (convention §1;
 * the Analytics/Transcodes precedent shape, with one evidence-driven
 * widening): those fields could hold combinations the screen re-derived
 * precedence for at every render site (a shown `error` over a visible list,
 * `isLoading` raised by three different verbs over the same list). One
 * phase, one render decision; membership ([SyncPlayGroupsUiState.currentGroup]
 * / [SyncPlayGroupsUiState.isInGroup]), the join guard
 * ([SyncPlayGroupsUiState.isJoining]) and the dialogs stay orthogonal fields
 * beside it.
 *
 * [Failed] carries [Failed.staleGroups]: the background poll
 * ([SyncPlayViewModel.refreshGroups]) and the join/create/leave verbs land
 * their failures on the error field while KEEPING the stale list visible
 * (pinned in SyncPlayViewModelTest — a payload-less Failed arm would drop
 * the list behind the error face where today only the header flags it).
 * The screen's rung precedence is preserved exactly: the error face shows
 * only when [staleGroups] is empty.
 */
@Immutable
sealed interface SyncPlayGroupsPhase {
    /** No group fetch has settled yet (the init load is in flight) — the list face over an empty payload. */
    data object Loading : SyncPlayGroupsPhase

    /**
     * A verb (group load / join / create) is in flight — the pre-flight
     * [staleGroups] stay visible underneath and the header shows loading,
     * exactly as the former shared `isLoading` flag behaved over the list.
     * Raised from [Loaded] and [Failed] alike (both starts cleared the
     * shown error and raised loading over the retained list).
     */
    data class Refreshing(val staleGroups: List<SyncPlayGroup>) : SyncPlayGroupsPhase

    /** The last fetch settled — [groups] is the list face's payload. */
    data class Loaded(val groups: List<SyncPlayGroup>) : SyncPlayGroupsPhase

    /**
     * The last verb failed — [message] is the surfaced error (the former
     * `error` field, same [UiMessage] mapping) and [staleGroups] the list
     * the failure retained: empty renders the error face, non-empty keeps
     * the list visible with the header flagging the error.
     */
    data class Failed(
        val message: SyncPlayMessage,
        val staleGroups: List<SyncPlayGroup> = emptyList(),
    ) : SyncPlayGroupsPhase
}

/** The groups the phase currently holds — the stale payload under Loaded/Refreshing/Failed, empty under Loading. */
internal fun SyncPlayGroupsPhase.effectiveGroups(): List<SyncPlayGroup> = when (this) {
    is SyncPlayGroupsPhase.Loaded -> groups
    is SyncPlayGroupsPhase.Refreshing -> staleGroups
    is SyncPlayGroupsPhase.Failed -> staleGroups
    SyncPlayGroupsPhase.Loading -> emptyList()
}

/**
 * The in-flight arm a verb start raises: Loaded/Failed → Refreshing over
 * the retained groups (the former starts cleared the error and raised the
 * shared loading flag over whatever list was showing); Loading stays
 * Loading (nothing settled to retain) and Refreshing stays Refreshing.
 */
internal fun SyncPlayGroupsPhase.asRefreshing(): SyncPlayGroupsPhase = when (this) {
    is SyncPlayGroupsPhase.Loaded -> SyncPlayGroupsPhase.Refreshing(groups)
    is SyncPlayGroupsPhase.Failed -> SyncPlayGroupsPhase.Refreshing(staleGroups)
    SyncPlayGroupsPhase.Loading, is SyncPlayGroupsPhase.Refreshing -> this
}

/**
 * GROUP-LIST state for the SyncPlay screen (renamed from `SyncPlayUiState`:
 * that bare name also exists in player-video's `state/SyncPlayUiState.kt`
 * for the in-session playback state — unrelated types, no longer homonyms).
 */
@Immutable
data class SyncPlayGroupsUiState(
    val loadPhase: SyncPlayGroupsPhase = SyncPlayGroupsPhase.Loading,
    val currentGroup: SyncPlayGroupInfo? = null,
    val isInGroup: Boolean = false,
    val showCreateDialog: Boolean = false,
    /** Join-confirmation machine behind [pendingJoin]. */
    val joinConfirmation: PendingConfirmation<SyncPlayGroup> = PendingConfirmation(),
    /** True while a joinGroup call is in flight — the confirm/dismiss guard fact. */
    val isJoining: Boolean = false,
) {
    /** Group awaiting join confirmation, if any. Null hides the dialog. */
    val pendingJoin: SyncPlayGroup?
        get() = joinConfirmation.item
}

/**
 * Group list + join/leave state for the SyncPlay screen.
 *
 * Player opening on group playback is NOT handled here — the app shell
 * (MainViewModel.syncPlayOpenRequests) owns it so the player opens regardless
 * of which screen is foreground.
 */
class SyncPlayViewModel(
    private val syncPlayRepository: SyncPlayRepository,
    private val syncPlaySession: SyncPlaySession,
    private val syncPlayCastStore: SyncPlayCastStore,
) : JellyPlayViewModel() {

    private val _uiState = stateFlow(SyncPlayGroupsUiState())
    val uiState: StateFlow<SyncPlayGroupsUiState> = _uiState.flow

    private val _notifications = MutableSharedFlow<SyncPlayMessage>(extraBufferCapacity = 10)
    val notifications: SharedFlow<SyncPlayMessage> = _notifications.asSharedFlow()

    private var commandJob: Job? = null
    private var autoJoinGroupId: String? = null

    /**
     * The 5s→30s group-list backoff poll, registered once — the loop lived IN
     * the screen composable (`LaunchedEffect(isInGroup)`) before the refresh
     * cycle module; the VM owns it now and the screen binds it to visibility.
     * Polling runs only while NOT in a group: the screen keys its
     * LifecycleStartEffect on membership, so joining stops the cycle and
     * leaving re-arms it from the base 5s gap (the composable loop's exact
     * restart semantics). A failed poll surfaces on the tab's error field
     * ([refreshGroups]' fold) and the backoff carries on.
     */
    private val groupRefreshCycle = RefreshCycle(
        scope = scope,
        poll = PollSpec(
            intervalMs = GROUP_POLL_INTERVAL_MS,
            backoffFactor = GROUP_POLL_BACKOFF_FACTOR,
            maxIntervalMs = GROUP_POLL_MAX_INTERVAL_MS,
        ),
        fetch = { refreshGroups() },
    )

    /**
     * Starts the group-list backoff poll — the screen's LifecycleStartEffect
     * binding calls this on STARTED while the user is not in a group.
     */
    fun startGroupAutoRefresh() {
        groupRefreshCycle.start()
    }

    /** Stops the group-list poll started by [startGroupAutoRefresh]. */
    fun stopGroupAutoRefresh() {
        groupRefreshCycle.stop()
    }

    init {
        // Seed membership from the session's live truth BEFORE the first group
        // load: re-opening the screen while a session is already active (the
        // manager is a process-wide single) must show the in-group UI and —
        // critically — must not let the auto-accept-invites machinery below
        // auto-join `result.first()` on top of the existing membership (the
        // former guard read this VM's never-seeded mirror, always false at
        // init). loadCurrentGroup + the event listener ride the same arms the
        // join success path runs.
        if (syncPlaySession.activeGroupId != null) {
            _uiState.update { it.copy(isInGroup = true) }
            launch {
                loadCurrentGroup()
                startEventListener()
            }
        }
        loadGroups()
    }

    fun loadGroups() {
        launch {
            loadInto(
                // Start clears any shown error and raises the in-flight arm
                // over the retained list (Loaded/Failed → Refreshing).
                start = { _uiState.update { it.copy(loadPhase = it.loadPhase.asRefreshing()) } },
                fetch = { syncPlayRepository.getSyncPlayGroups() },
                onSuccess = { result ->
                    _uiState.update { state ->
                        val currentGroup = if (state.isInGroup) state.currentGroup else null
                        state.copy(
                            loadPhase = SyncPlayGroupsPhase.Loaded(result),
                            currentGroup = currentGroup,
                        )
                    }
                    autoJoinGroupId?.let { gid ->
                        val target = result.find { g -> g.groupId == gid }
                        if (target != null) {
                            autoJoinGroupId = null
                            joinGroup(target.groupId)
                        }
                    }
                    if (autoJoinGroupId == null && result.isNotEmpty() && syncPlaySession.activeGroupId == null) {
                        // The guard reads the SESSION's live membership, not a
                        // VM mirror: a user already inside group A (joined
                        // from the player bridge or a previous screen) can
                        // never be auto-joined onto `result.first()` here.
                        val prefs = syncPlayCastStore.syncPlayCast.value
                        if (prefs.syncPlayAutoAcceptInvites) {
                            joinGroup(result.first().groupId)
                        }
                    }
                },
                onFailure = {
                    _uiState.update { state ->
                        state.copy(
                            loadPhase = SyncPlayGroupsPhase.Failed(
                                message = UiMessage.of(it, Res.string.syncplay_error_load_groups),
                                staleGroups = state.loadPhase.effectiveGroups(),
                            ),
                        )
                    }
                },
            )
        }
    }

    /**
     * Initiates a join request honouring the [SyncPlayJoinBehavior] preference:
     * - [SyncPlayJoinBehavior.ALWAYS_JOIN] joins immediately.
     * - [SyncPlayJoinBehavior.ASK] surfaces a confirmation dialog via [SyncPlayGroupsUiState.pendingJoin].
     * - [SyncPlayJoinBehavior.NEVER_JOIN] emits a notification instead of joining.
     */
    fun requestJoin(group: SyncPlayGroup) {
        when (syncPlayCastStore.syncPlayCast.value.syncPlayJoinBehavior) {
            SyncPlayJoinBehavior.ALWAYS_JOIN -> joinGroup(group.groupId)
            SyncPlayJoinBehavior.ASK -> _uiState.update { it.copy(joinConfirmation = it.joinConfirmation.hold(group)) }
            SyncPlayJoinBehavior.NEVER_JOIN -> _notifications.tryEmit(UiMessage.Resource(Res.string.syncplay_join_disabled))
        }
    }

    /**
     * Confirm never clears — this site's settle arm is clear-before-action:
     * [PendingConfirmation.clear] the moment the item is handed to
     * [joinGroup]. [SyncPlayGroupsUiState.isJoining] is the guard fact, so a
     * confirm while a join is in flight is a refused no-op.
     */
    fun confirmJoin() {
        val state = _uiState.value
        val pending = state.joinConfirmation.confirm(state.isJoining)
        if (pending != null) {
            _uiState.update { it.copy(joinConfirmation = it.joinConfirmation.clear()) }
            joinGroup(pending.groupId)
        }
    }

    /** Dismiss fold: the machine's in-flight guard, fed the site's [SyncPlayGroupsUiState.isJoining] flag. */
    fun cancelJoin() {
        _uiState.update { it.copy(joinConfirmation = it.joinConfirmation.dismiss(it.isJoining)) }
    }

    fun joinGroup(groupId: String) {
        launch {
            loadInto(
                // Flavour start (see loadInto): a join raises BOTH the
                // confirm-dialog guard flag and the in-flight phase arm over
                // the visible list (Loaded/Failed → Refreshing), clearing any
                // shown error exactly as the former start did.
                start = {
                    _uiState.update {
                        it.copy(isJoining = true, loadPhase = it.loadPhase.asRefreshing())
                    }
                },
                fetch = { syncPlaySession.joinGroup(groupId) },
                onSuccess = {
                    _uiState.update { it.copy(isInGroup = true) }
                    loadCurrentGroup()
                    startEventListener()
                    _uiState.update { state ->
                        state.copy(loadPhase = SyncPlayGroupsPhase.Loaded(state.loadPhase.effectiveGroups()))
                    }
                },
                onFailure = {
                    _uiState.update { state ->
                        state.copy(
                            loadPhase = SyncPlayGroupsPhase.Failed(
                                message = UiMessage.of(it, Res.string.syncplay_error_join_group),
                                staleGroups = state.loadPhase.effectiveGroups(),
                            ),
                        )
                    }
                },
            )
            _uiState.update { it.copy(isJoining = false) }
        }
    }

    fun leaveGroup() {
        launch {
            syncPlaySession.leaveGroup()
                .onSuccess {
                    _uiState.update { it.copy(isInGroup = false, currentGroup = null) }
                    commandJob?.cancel()
                    loadGroups()
                }
                .onFailure {
                    _uiState.update { state ->
                        state.copy(
                            loadPhase = SyncPlayGroupsPhase.Failed(
                                message = UiMessage.of(it, Res.string.syncplay_error_leave_group),
                                staleGroups = state.loadPhase.effectiveGroups(),
                            ),
                        )
                    }
                }
        }
    }

    /**
     * Creates a group and lands the user in it with ONE repository call: the
     * deepened [SyncPlayRepository.createSyncPlayGroup] owns the whole
     * create→join-MY-group choreography (the old name-match of a refetched
     * group list after a blind `delay(500)` could misjoin a same-named group
     * or strand the user on a slow server — that recovery lives below now).
     * What remains here is state writes: close the dialog, mark membership,
     * load the current group, attach the event listener — the same success
     * arms [joinGroup]'s funnel runs. The invite autoJoin machinery in
     * [loadGroups] stays (it serves invites, not creation).
     */
    fun createGroup(name: String) {
        launch {
            // Start clears any shown error and raises the in-flight arm over
            // the visible list (Loaded/Failed → Refreshing), exactly as the
            // former shared loading flag behaved.
            _uiState.update { it.copy(loadPhase = it.loadPhase.asRefreshing()) }
            syncPlayRepository.createSyncPlayGroup(name)
                .onSuccess {
                    _uiState.update { it.copy(showCreateDialog = false, isInGroup = true) }
                    loadCurrentGroup()
                    startEventListener()
                    // The legacy flow refreshed the visible group list with
                    // its post-create refetch; refreshGroups keeps that
                    // freshness without the join machinery (membership is
                    // already true, so no invite autoJoin can fire).
                    refreshGroups()
                    _uiState.update { state ->
                        state.copy(loadPhase = SyncPlayGroupsPhase.Loaded(state.loadPhase.effectiveGroups()))
                    }
                }
                .onFailure {
                    _uiState.update { state ->
                        state.copy(
                            loadPhase = SyncPlayGroupsPhase.Failed(
                                message = UiMessage.of(it, Res.string.syncplay_error_create_group),
                                staleGroups = state.loadPhase.effectiveGroups(),
                            ),
                        )
                    }
                }
        }
    }

    private fun startEventListener() {
        commandJob?.cancel()
        commandJob = launch {
            syncPlaySession.events.collect { event ->
                when (event) {
                    is SyncPlayEvent.PlayQueueUpdate -> {
                        _uiState.update { state ->
                            val current = state.currentGroup ?: SyncPlayGroupInfo(
                                groupId = "",
                                groupName = "",
                            )
                            state.copy(
                                currentGroup = current.copy(
                                    playingItemId = event.data.playingItemId,
                                    isPlaying = event.data.isPlaying,
                                    positionTicks = event.data.startPositionTicks,
                                ),
                            )
                        }
                    }
                    is SyncPlayEvent.StateUpdate -> {
                        _uiState.update { state ->
                            state.copy(currentGroup = state.currentGroup?.copy(isPlaying = event.isPlaying))
                        }
                    }
                    is SyncPlayEvent.GroupUpdate -> {
                        if (event.groupName.isBlank() && event.participantCount == 0) {
                            // An empty GroupUpdate normally means the server ejected us.
                            // But this arm is NOT pure mirror-masking: the session's
                            // activeGroupId does NOT model reconnect races — the manager
                            // keeps activeGroupId set across a WebSocket drop while its
                            // reconnect watcher re-asserts membership, and the server can
                            // emit a transient empty update inside that window. An empty
                            // update there is a soft signal, not an ejection: within the
                            // grace window below we re-confirm via the live group info
                            // instead of flipping to "left" (outside the window, or when
                            // the re-confirm fails, we treat it as the ejection it is —
                            // the dedicated GroupLeft event clears the session itself,
                            // so a real ejection without the empty update is covered
                            // upstream too).
                            val lastReconnect = syncPlaySession.lastReconnectMs
                            val recentlyReconnected = lastReconnect > 0L &&
                                wallNowMillis() - lastReconnect < RECONNECT_GRACE_MS
                            if (recentlyReconnected) {
                                loadCurrentGroup()
                            } else {
                                _uiState.update { it.copy(isInGroup = false, currentGroup = null) }
                                commandJob?.cancel()
                            }
                        } else {
                            loadCurrentGroup()
                        }
                    }
                    is SyncPlayEvent.GroupLeft -> {
                        // The manager already tore the session down (activeGroupId
                        // nulled); the mirror must follow or the screen renders
                        // in-group UI over a dead group.
                        _uiState.update { it.copy(isInGroup = false, currentGroup = null) }
                        commandJob?.cancel()
                    }
                    is SyncPlayEvent.Notification -> {
                        _notifications.tryEmit(UiMessage.Raw(event.message))
                    }
                    else -> {}
                }
            }
        }
    }

    // ── transport commands ────────────────────────────────────────────────
    // Fire-and-forget: the ignored-Result SyncPlayRepository.syncPlay* twins
    // were retired by the wire census; these ride SyncPlaySession →
    // SyncPlayController.safe(), which logs failures instead of throwing.

    fun togglePlayback() {
        launch {
            val group = _uiState.value.currentGroup ?: return@launch
            if (group.isPlaying) {
                syncPlaySession.pause()
            } else {
                syncPlaySession.unpause()
            }
        }
    }

    fun seekTo(positionTicks: Long) {
        launch {
            syncPlaySession.seek(positionTicks)
        }
    }

    fun stop() {
        launch {
            syncPlaySession.stop()
        }
    }

    fun setRepeatMode(mode: SyncPlayRepeatMode) {
        launch {
            syncPlaySession.setRepeatMode(mode)
        }
    }

    fun setShuffleMode(mode: SyncPlayShuffleMode) {
        launch {
            syncPlaySession.setShuffleMode(mode)
        }
    }

    fun setIgnoreWait(ignore: Boolean) {
        launch {
            syncPlaySession.setIgnoreWait(ignore)
        }
    }

    fun updateShowCreateDialog(show: Boolean) {
        _uiState.update { it.copy(showCreateDialog = show) }
    }

    fun refreshGroups() {
        launch {
            syncPlayRepository.getSyncPlayGroups()
                .onSuccess { groups ->
                    _uiState.update { state ->
                        // A poll success lands the fresh list but — exactly as
                        // the former field writes did — never clears a shown
                        // error and never drops an in-flight indicator: under
                        // Failed only the retained payload refreshes (the
                        // error face / header flag persists until a verb
                        // start clears it); under Refreshing the fresh list
                        // becomes the new stale payload and the phase STAYS
                        // Refreshing (settling Loaded here would drop the
                        // header loading indicator mid-join, while the verb
                        // that raised Refreshing is still in flight and will
                        // settle the phase itself); every other arm settles
                        // Loaded. (Under Loading this settles the phase early
                        // in that race — the payload has nowhere else to
                        // live; the in-flight verb's own settle overwrites
                        // it.)
                        when (val phase = state.loadPhase) {
                            is SyncPlayGroupsPhase.Failed -> state.copy(
                                loadPhase = phase.copy(staleGroups = groups),
                            )
                            is SyncPlayGroupsPhase.Refreshing -> state.copy(
                                loadPhase = SyncPlayGroupsPhase.Refreshing(groups),
                            )
                            else -> state.copy(loadPhase = SyncPlayGroupsPhase.Loaded(groups))
                        }
                    }
                }
                .onFailure {
                    // Surfaced on the tab's error phase (the loadGroups fold):
                    // a silent background poll can hide a dead server behind a
                    // stale list forever. The screen renders the error face
                    // only over an empty group list, so a stale-but-nonempty
                    // list still shows with the header status flagging it —
                    // Failed carries that stale list (pinned in
                    // SyncPlayViewModelTest.refreshGroups_*).
                    _uiState.update { state ->
                        state.copy(
                            loadPhase = SyncPlayGroupsPhase.Failed(
                                message = UiMessage.of(it, Res.string.syncplay_error_load_groups),
                                staleGroups = state.loadPhase.effectiveGroups(),
                            ),
                        )
                    }
                }
        }
    }

    private suspend fun loadCurrentGroup() {
        val groupId = syncPlaySession.activeGroupId ?: return
        syncPlayRepository.getSyncPlayInfo(groupId)
            .onSuccess { currentGroup -> _uiState.update { it.copy(currentGroup = currentGroup) } }
            .onFailure { _uiState.update { it.copy(currentGroup = null) } }
    }

    override fun onCleared() {
        super.onCleared()
        commandJob?.cancel()
    }

    companion object {
        /**
         * Window after a WebSocket reconnect during which an empty GroupUpdate is
         * treated as a transient server hiccup rather than an ejection.
         */
        private const val RECONNECT_GRACE_MS = 5_000L

        /** The group-list poll's base gap (the composable loop's 5s start). */
        private const val GROUP_POLL_INTERVAL_MS = 5_000L

        /** Per-round multiplicative growth of the group-list poll's gap. */
        private const val GROUP_POLL_BACKOFF_FACTOR = 1.5

        /** The group-list poll's gap cap (the composable loop's 30s ceiling). */
        private const val GROUP_POLL_MAX_INTERVAL_MS = 30_000L
    }
}

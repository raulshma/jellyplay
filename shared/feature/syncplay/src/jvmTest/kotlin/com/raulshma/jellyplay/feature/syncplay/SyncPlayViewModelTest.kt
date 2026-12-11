package com.raulshma.jellyplay.feature.syncplay

import com.raulshma.jellyplay.core.data.repository.SyncPlayRepository
import com.raulshma.jellyplay.core.data.syncplay.SyncPlayEvent
import com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastSlice
import com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastStore
import com.raulshma.jellyplay.core.model.SyncPlayGroup
import com.raulshma.jellyplay.core.model.SyncPlayGroupInfo
import com.raulshma.jellyplay.core.model.SyncPlayJoinBehavior
import com.raulshma.jellyplay.core.model.SyncPlayQueueUpdateData
import com.raulshma.jellyplay.core.model.SyncPlayRepeatMode
import com.raulshma.jellyplay.core.model.SyncPlayShuffleMode
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.feature.syncplay.generated.resources.Res
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_error_create_group
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_error_join_group
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_error_leave_group
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_error_load_groups
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_join_disabled
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import com.raulshma.jellyplay.core.ui.message.UiMessage
import org.junit.Rule

/**
 * SyncPlay ViewModel coverage (downloads conveyor test style): group loading
 * with the message-seam fallbacks, the join-behavior preference fan-out, the
 * create→auto-join flow, the WebSocket event projection (incl. the empty
 * GroupUpdate reconnect-grace branch) and transport delegation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncPlayViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mediaRepository: SyncPlayRepository
    private lateinit var syncPlaySession: SyncPlaySession
    private lateinit var syncPlayCastStore: SyncPlayCastStore

    /** Backing flow behind SyncPlaySession.events so tests can push events. */
    private lateinit var eventsFlow: MutableSharedFlow<SyncPlayEvent>

    /** Backing flow behind SyncPlayCastStore.syncPlayCast. */
    private lateinit var castPrefs: MutableStateFlow<SyncPlayCastSlice>

    @BeforeTest
    fun setUp() {
        mediaRepository = mockk()
        syncPlaySession = mockk()
        syncPlayCastStore = mockk()
        eventsFlow = MutableSharedFlow(extraBufferCapacity = 64)
        castPrefs = MutableStateFlow(SyncPlayCastSlice())
        every { syncPlaySession.events } returns eventsFlow
        // Non-suspend val reads → `every`, not `coEvery`.
        every { syncPlaySession.activeGroupId } returns null
        every { syncPlaySession.lastReconnectMs } returns 0L
        every { syncPlayCastStore.syncPlayCast } returns castPrefs
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(emptyList())
    }

    private fun newViewModel() = SyncPlayViewModel(
        syncPlayRepository = mediaRepository,
        syncPlaySession = syncPlaySession,
        syncPlayCastStore = syncPlayCastStore,
    )

    /** The Failed arm's message, or fails the test if the phase is anything else. */
    private fun SyncPlayGroupsUiState.failedMessage(): SyncPlayMessage =
        (loadPhase as SyncPlayGroupsPhase.Failed).message

    /** The Loaded payload groups, or fails the test if the phase is anything else. */
    private fun SyncPlayGroupsUiState.loadedGroups(): List<SyncPlayGroup> =
        (loadPhase as SyncPlayGroupsPhase.Loaded).groups

    /**
     * Stubs `groupId` end-to-end (manager success + group info) so the
     * event-listener path is live. The session's activeGroupId flips INSIDE
     * the joinGroup answer — the real manager sets it as part of the join, so
     * a VM constructed before the join sees the not-in-group truth (the
     * init-seed + auto-accept guard read it).
     */
    private fun joinActive(
        groupId: String = "g1",
        groupName: String = "Party",
        isPlaying: Boolean = false,
    ) {
        coEvery { syncPlaySession.joinGroup(groupId) } answers {
            every { syncPlaySession.activeGroupId } returns groupId
            Result.success(Unit)
        }
        coEvery { mediaRepository.getSyncPlayInfo(groupId) } returns Result.success(
            SyncPlayGroupInfo(groupId = groupId, groupName = groupName, isPlaying = isPlaying),
        )
    }

    /**
     * Pre-seeds the session as ALREADY in `groupId` (the create flow's shape:
     * the deepened repository call joined server-side without the VM ever
     * calling session.joinGroup — and the re-open screen test's shape).
     */
    private fun seedActiveGroup(
        groupId: String,
        groupName: String = "Party",
    ) {
        every { syncPlaySession.activeGroupId } returns groupId
        coEvery { mediaRepository.getSyncPlayInfo(groupId) } returns Result.success(
            SyncPlayGroupInfo(groupId = groupId, groupName = groupName),
        )
    }

    private fun group(id: String, name: String = "Group $id") =
        SyncPlayGroup(groupId = id, groupName = name, participantCount = 1)

    private fun queueUpdate(
        playingItemId: String = "item1",
        startPositionTicks: Long = 42L,
        isPlaying: Boolean = true,
    ) = SyncPlayQueueUpdateData(
        playlistItemIds = emptyList(),
        itemIds = emptyList(),
        playingItemIndex = 0,
        playingItemId = playingItemId,
        playingPlaylistItemId = "pl-$playingItemId",
        startPositionTicks = startPositionTicks,
        isPlaying = isPlaying,
        whenMs = 0L,
        lastUpdateMs = 0L,
        repeatMode = SyncPlayRepeatMode.REPEAT_NONE,
        shuffleMode = SyncPlayShuffleMode.SORTED,
        reason = "",
    )

    // ── group loading ─────────────────────────────────────────────────────

    @Test
    fun init_loads_groups_and_clears_loading() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1")))

        val viewModel = newViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(listOf("g1"), state.loadedGroups().map { it.groupId })
        assertFalse(state.isInGroup)
    }

    @Test
    fun init_load_failure_without_message_falls_back_to_resource() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns
            Result.failure(RuntimeException(null as String?))

        val viewModel = newViewModel()
        advanceUntilIdle()

        assertSame(
            Res.string.syncplay_error_load_groups,
            (viewModel.uiState.value.failedMessage() as UiMessage.Resource).res,
        )
    }

    @Test
    fun init_load_failure_with_message_maps_to_raw() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.failure(RuntimeException("boom"))

        val viewModel = newViewModel()
        advanceUntilIdle()

        assertEquals("boom", (viewModel.uiState.value.failedMessage() as UiMessage.Raw).text)
    }

    // ── join behaviour preference fan-out ────────────────────────────────

    @Test
    fun auto_accept_invites_joins_first_group_on_load() = runTest(mainDispatcherRule.testDispatcher) {
        castPrefs.value = SyncPlayCastSlice(syncPlayAutoAcceptInvites = true)
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1"), group("g2")))
        joinActive("g1")

        val viewModel = newViewModel()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isInGroup)
        assertEquals("g1", viewModel.uiState.value.currentGroup?.groupId)
        coVerify(exactly = 1) { syncPlaySession.joinGroup("g1") }
    }

    @Test
    fun reopen_while_already_in_a_group_shows_in_group_and_never_auto_joins() = runTest(mainDispatcherRule.testDispatcher) {
        // The session is live (joined elsewhere — the player bridge or a
        // previous screen); the screen re-opens on top of it.
        seedActiveGroup("g1", groupName = "Party")
        castPrefs.value = SyncPlayCastSlice(syncPlayAutoAcceptInvites = true)
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1"), group("g2")))

        val viewModel = newViewModel()
        advanceUntilIdle()

        // The seeded truth wins: in-group UI with the live group loaded, and
        // the auto-accept machinery (whose stale-mirror guard used to read
        // always-false here) never fires a second join.
        assertTrue(viewModel.uiState.value.isInGroup)
        assertEquals("g1", viewModel.uiState.value.currentGroup?.groupId)
        assertEquals("Party", viewModel.uiState.value.currentGroup?.groupName)
        coVerify(exactly = 0) { syncPlaySession.joinGroup(any()) }
    }

    @Test
    fun without_auto_accept_no_group_is_joined_automatically() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1")))

        val viewModel = newViewModel()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isInGroup)
        coVerify(exactly = 0) { syncPlaySession.joinGroup(any()) }
    }

    @Test
    fun requestJoin_always_join_joins_immediately() = runTest(mainDispatcherRule.testDispatcher) {
        castPrefs.value = SyncPlayCastSlice(syncPlayJoinBehavior = SyncPlayJoinBehavior.ALWAYS_JOIN)
        joinActive("g1")
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.requestJoin(group("g1"))
        advanceUntilIdle()

        coVerify(exactly = 1) { syncPlaySession.joinGroup("g1") }
        assertNull(viewModel.uiState.value.pendingJoin)
    }

    @Test
    fun requestJoin_ask_surfaces_pendingJoin_without_joining() = runTest(mainDispatcherRule.testDispatcher) {
        castPrefs.value = SyncPlayCastSlice(syncPlayJoinBehavior = SyncPlayJoinBehavior.ASK)
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.requestJoin(group("g1", "Party"))

        assertEquals("g1", viewModel.uiState.value.pendingJoin?.groupId)
        coVerify(exactly = 0) { syncPlaySession.joinGroup(any()) }
    }

    @Test
    fun requestJoin_never_join_emits_disabled_notification() = runTest(mainDispatcherRule.testDispatcher) {
        castPrefs.value = SyncPlayCastSlice(syncPlayJoinBehavior = SyncPlayJoinBehavior.NEVER_JOIN)
        val viewModel = newViewModel()
        advanceUntilIdle()
        val received = mutableListOf<SyncPlayMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.notifications.collect { received += it }
        }

        viewModel.requestJoin(group("g1"))
        advanceUntilIdle()

        assertEquals(
            listOf<SyncPlayMessage>(UiMessage.Resource(Res.string.syncplay_join_disabled)),
            received,
        )
        coVerify(exactly = 0) { syncPlaySession.joinGroup(any()) }
    }

    @Test
    fun confirmJoin_clears_pending_and_joins() = runTest(mainDispatcherRule.testDispatcher) {
        castPrefs.value = SyncPlayCastSlice(syncPlayJoinBehavior = SyncPlayJoinBehavior.ASK)
        joinActive("g1")
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.requestJoin(group("g1", "Party"))

        viewModel.confirmJoin()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingJoin)
        assertTrue(viewModel.uiState.value.isInGroup)
        coVerify(exactly = 1) { syncPlaySession.joinGroup("g1") }
    }

    @Test
    fun cancelJoin_clears_pending_without_joining() = runTest(mainDispatcherRule.testDispatcher) {
        castPrefs.value = SyncPlayCastSlice(syncPlayJoinBehavior = SyncPlayJoinBehavior.ASK)
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.requestJoin(group("g1"))

        viewModel.cancelJoin()

        assertNull(viewModel.uiState.value.pendingJoin)
        coVerify(exactly = 0) { syncPlaySession.joinGroup(any()) }
    }

    // ── join / leave flows ────────────────────────────────────────────────

    @Test
    fun joinGroup_success_sets_in_group_and_loads_current_group() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1", groupName = "Party")
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.joinGroup("g1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isInGroup)
        assertEquals("Party", state.currentGroup?.groupName)
        assertTrue(state.loadPhase is SyncPlayGroupsPhase.Loaded)
    }

    @Test
    fun joinGroup_failure_falls_back_to_resource_and_raw_message() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        coEvery { syncPlaySession.joinGroup("g1") } returns Result.failure(RuntimeException(null as String?))
        coEvery { syncPlaySession.joinGroup("g2") } returns Result.failure(RuntimeException("nope"))

        viewModel.joinGroup("g1")
        advanceUntilIdle()
        assertSame(
            Res.string.syncplay_error_join_group,
            (viewModel.uiState.value.failedMessage() as UiMessage.Resource).res,
        )
        assertFalse(viewModel.uiState.value.isInGroup)

        viewModel.joinGroup("g2")
        advanceUntilIdle()
        assertEquals("nope", (viewModel.uiState.value.failedMessage() as UiMessage.Raw).text)
    }

    @Test
    fun leaveGroup_success_resets_state_and_reloads_groups() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1")
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isInGroup)
        coEvery { syncPlaySession.leaveGroup() } returns Result.success(Unit)

        viewModel.leaveGroup()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isInGroup)
        assertNull(state.currentGroup)
        // init load + the post-leave reload.
        coVerify(exactly = 2) { mediaRepository.getSyncPlayGroups() }
    }

    @Test
    fun leaveGroup_failure_maps_error() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        coEvery { syncPlaySession.leaveGroup() } returns Result.failure(RuntimeException(null as String?))

        viewModel.leaveGroup()
        advanceUntilIdle()

        assertSame(
            Res.string.syncplay_error_leave_group,
            (viewModel.uiState.value.failedMessage() as UiMessage.Resource).res,
        )
    }

    // ── create flow ───────────────────────────────────────────────────────
    // The deepened seam: ONE repository call owns create→join-MY-group (the
    // old delay(500) + name-match is gone), and the VM only writes state.

    @Test
    fun createGroup_success_applies_membership_state_on_the_deepened_call() = runTest(mainDispatcherRule.testDispatcher) {
        seedActiveGroup("g9", groupName = "Party")
        coEvery { mediaRepository.createSyncPlayGroup("Party") } returns
            Result.success(SyncPlayGroupInfo(groupId = "g9", groupName = "Party"))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.createGroup("Party")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.showCreateDialog)
        assertTrue(state.isInGroup)
        assertEquals("g9", state.currentGroup?.groupId)
        // The join happened inside the deepened call — the VM never re-joins.
        coVerify(exactly = 0) { syncPlaySession.joinGroup(any()) }
    }

    @Test
    fun createGroup_success_needs_no_artificial_wait_before_the_state_lands() = runTest(mainDispatcherRule.testDispatcher) {
        seedActiveGroup("g9", groupName = "Party")
        coEvery { mediaRepository.createSyncPlayGroup("Party") } returns
            Result.success(SyncPlayGroupInfo(groupId = "g9", groupName = "Party"))
        val viewModel = newViewModel()
        advanceUntilIdle()

        // Virtual-time pin: only the current dispatch runs — no advanceTimeBy.
        // The legacy flow was still inside its delay(500) here; the deepened
        // call resolves and the state writes land immediately.
        viewModel.createGroup("Party")
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertFalse(state.showCreateDialog)
        assertTrue(state.isInGroup)
        assertTrue(state.loadPhase is SyncPlayGroupsPhase.Loaded)
    }

    @Test
    fun createGroup_failure_falls_back_to_resource() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.createSyncPlayGroup("Party") } returns
            Result.failure(RuntimeException(null as String?))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.createGroup("Party")
        advanceUntilIdle()

        assertSame(
            Res.string.syncplay_error_create_group,
            (viewModel.uiState.value.failedMessage() as UiMessage.Resource).res,
        )
        assertTrue(viewModel.uiState.value.loadPhase is SyncPlayGroupsPhase.Failed)
        assertFalse(viewModel.uiState.value.isInGroup)
    }

    // ── WebSocket event projection ────────────────────────────────────────

    @Test
    fun playQueueUpdate_synthesizes_group_info_when_absent() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1")
        // Group info fetch fails → currentGroup stays null until the event.
        coEvery { mediaRepository.getSyncPlayInfo("g1") } returns Result.failure(RuntimeException("offline"))
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.currentGroup)

        eventsFlow.tryEmit(SyncPlayEvent.PlayQueueUpdate(queueUpdate()))
        advanceUntilIdle()

        assertEquals(
            SyncPlayGroupInfo(groupId = "", groupName = "", playingItemId = "item1", isPlaying = true, positionTicks = 42L),
            viewModel.uiState.value.currentGroup,
        )
    }

    @Test
    fun stateUpdate_toggles_isPlaying_on_current_group() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1", isPlaying = false)
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.currentGroup!!.isPlaying)

        eventsFlow.tryEmit(SyncPlayEvent.StateUpdate(isPlaying = true, state = "Playing", reason = ""))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.currentGroup!!.isPlaying)
    }

    @Test
    fun non_empty_groupUpdate_refreshes_current_group() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1")
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()

        eventsFlow.tryEmit(SyncPlayEvent.GroupUpdate(groupName = "Party", participantCount = 3))
        advanceUntilIdle()

        assertEquals("g1", viewModel.uiState.value.currentGroup?.groupId)
        assertTrue(viewModel.uiState.value.isInGroup)
    }

    @Test
    fun empty_groupUpdate_after_grace_window_marks_group_left() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1")
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isInGroup)

        eventsFlow.tryEmit(SyncPlayEvent.GroupUpdate(groupName = "", participantCount = 0))
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isInGroup)
        assertNull(viewModel.uiState.value.currentGroup)
    }

    @Test
    fun empty_groupUpdate_within_reconnect_grace_keeps_group() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1")
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isInGroup)
        // Reconnect "just happened": inside the 5 s grace window.
        every { syncPlaySession.lastReconnectMs } returns System.currentTimeMillis() - 1_000

        eventsFlow.tryEmit(SyncPlayEvent.GroupUpdate(groupName = "", participantCount = 0))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isInGroup)
        assertEquals("g1", viewModel.uiState.value.currentGroup?.groupId)
    }

    @Test
    fun groupLeft_event_clears_membership_mirror_and_rearms_the_poll() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1")
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isInGroup)
        assertEquals("g1", viewModel.uiState.value.currentGroup?.groupId)
        coVerify(exactly = 1) { mediaRepository.getSyncPlayGroups() } // the init load only

        eventsFlow.tryEmit(SyncPlayEvent.GroupLeft)
        advanceUntilIdle()

        // The dedicated ejection event clears the mirror even without a
        // coincident empty GroupUpdate (the outside-grace arm's exact shape).
        assertFalse(viewModel.uiState.value.isInGroup)
        assertNull(viewModel.uiState.value.currentGroup)
        // The screen's LifecycleStartEffect(isInGroup) restarts on the flip,
        // re-arming the group-list poll from the base gap (the leaveGroup path's
        // restart semantics — the poll start/stop pattern above).
        viewModel.startGroupAutoRefresh()
        mainDispatcherRule.testDispatcher.scheduler.advanceTimeBy(5_000)
        mainDispatcherRule.testDispatcher.scheduler.runCurrent()
        coVerify(exactly = 2) { mediaRepository.getSyncPlayGroups() }
        viewModel.stopGroupAutoRefresh()
        mainDispatcherRule.testDispatcher.scheduler.advanceUntilIdle()
        coVerify(exactly = 2) { mediaRepository.getSyncPlayGroups() } // nothing further
    }

    @Test
    fun notification_event_emits_raw_message() = runTest(mainDispatcherRule.testDispatcher) {
        joinActive("g1")
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()
        val received = mutableListOf<SyncPlayMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.notifications.collect { received += it }
        }

        eventsFlow.tryEmit(SyncPlayEvent.Notification(message = "server says hi"))
        advanceUntilIdle()

        assertEquals(listOf<SyncPlayMessage>(UiMessage.Raw("server says hi")), received)
    }

    // ── transport delegation ──────────────────────────────────────────────
    // The ignored-Result repository transport twins were retired by the wire
    // census; the VM fires these through SyncPlaySession (whose JVM adapter
    // delegates to SyncPlayController.safe()).

    @Test
    fun togglePlayback_pauses_when_playing_unpauses_when_paused() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { syncPlaySession.pause() } returns Unit
        coEvery { syncPlaySession.unpause() } returns Unit
        joinActive("g1", isPlaying = true)
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.joinGroup("g1")
        advanceUntilIdle()

        viewModel.togglePlayback()
        advanceUntilIdle()
        coVerify(exactly = 1) { syncPlaySession.pause() }
        coVerify(exactly = 0) { syncPlaySession.unpause() }

        eventsFlow.tryEmit(SyncPlayEvent.StateUpdate(isPlaying = false, state = "Paused", reason = ""))
        advanceUntilIdle()
        viewModel.togglePlayback()
        advanceUntilIdle()
        coVerify(exactly = 1) { syncPlaySession.unpause() }
    }

    @Test
    fun togglePlayback_without_current_group_is_a_noop() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.togglePlayback()
        advanceUntilIdle()

        coVerify(exactly = 0) { syncPlaySession.pause() }
        coVerify(exactly = 0) { syncPlaySession.unpause() }
    }

    @Test
    fun transport_actions_delegate_to_session() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { syncPlaySession.seek(123L) } returns Unit
        coEvery { syncPlaySession.stop() } returns Unit
        coEvery { syncPlaySession.setRepeatMode(SyncPlayRepeatMode.REPEAT_ALL) } returns Unit
        coEvery { syncPlaySession.setShuffleMode(SyncPlayShuffleMode.SHUFFLE) } returns Unit
        coEvery { syncPlaySession.setIgnoreWait(true) } returns Unit
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.seekTo(123L)
        viewModel.stop()
        viewModel.setRepeatMode(SyncPlayRepeatMode.REPEAT_ALL)
        viewModel.setShuffleMode(SyncPlayShuffleMode.SHUFFLE)
        viewModel.setIgnoreWait(true)
        advanceUntilIdle()

        coVerify(exactly = 1) { syncPlaySession.seek(123L) }
        coVerify(exactly = 1) { syncPlaySession.stop() }
        coVerify(exactly = 1) { syncPlaySession.setRepeatMode(SyncPlayRepeatMode.REPEAT_ALL) }
        coVerify(exactly = 1) { syncPlaySession.setShuffleMode(SyncPlayShuffleMode.SHUFFLE) }
        coVerify(exactly = 1) { syncPlaySession.setIgnoreWait(true) }
    }

    // ── misc state ────────────────────────────────────────────────────────

    @Test
    fun refreshGroups_updates_list_and_surfaces_failure_as_error() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1")))
        viewModel.refreshGroups()
        advanceUntilIdle()
        assertEquals(listOf("g1"), viewModel.uiState.value.loadedGroups().map { it.groupId })

        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.failure(RuntimeException("offline"))
        viewModel.refreshGroups()
        advanceUntilIdle()
        // The poll's failure lands on the tab's error phase (the loadGroups
        // fold); the stale list is kept on the Failed arm (the header flags
        // the error over the visible list).
        val failed = viewModel.uiState.value.loadPhase as SyncPlayGroupsPhase.Failed
        assertEquals(listOf("g1"), failed.staleGroups.map { it.groupId })
        assertEquals("offline", (failed.message as UiMessage.Raw).text)
    }

    @Test
    fun refreshGroups_poll_success_under_Refreshing_keeps_Refreshing_with_the_fresh_stale() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1")))
        val viewModel = newViewModel()
        advanceUntilIdle()

        // A join in flight raises Refreshing over the visible list.
        val gate = kotlinx.coroutines.CompletableDeferred<Result<Unit>>()
        coEvery { syncPlaySession.joinGroup("g1") } coAnswers { gate.await() }
        coEvery { mediaRepository.getSyncPlayInfo("g1") } returns Result.success(
            SyncPlayGroupInfo(groupId = "g1", groupName = "Party"),
        )
        viewModel.joinGroup("g1")
        runCurrent()
        assertEquals(
            SyncPlayGroupsPhase.Refreshing(listOf(group("g1"))),
            viewModel.uiState.value.loadPhase,
        )

        // The background poll lands mid-join: the fresh list becomes the new
        // stale payload and the phase STAYS Refreshing — settling Loaded
        // would drop the header loading indicator while the join is still
        // in flight.
        coEvery { mediaRepository.getSyncPlayGroups() } returns
            Result.success(listOf(group("g1"), group("g2")))
        viewModel.refreshGroups()
        advanceUntilIdle()
        assertEquals(
            SyncPlayGroupsPhase.Refreshing(listOf(group("g1"), group("g2"))),
            viewModel.uiState.value.loadPhase,
        )

        // The join's own settle lands Loaded over the polled payload.
        gate.complete(Result.success(Unit))
        advanceUntilIdle()
        assertEquals(listOf("g1", "g2"), viewModel.uiState.value.loadedGroups().map { it.groupId })
    }

    // ── load-phase transitions (the sealed SyncPlayGroupsPhase) ───────────

    @Test
    fun loadGroups_from_loaded_raises_refreshing_over_the_stale_list() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1")))
        val viewModel = newViewModel()
        advanceUntilIdle()

        val gate = kotlinx.coroutines.CompletableDeferred<Result<List<SyncPlayGroup>>>()
        coEvery { mediaRepository.getSyncPlayGroups() } coAnswers { gate.await() }
        viewModel.loadGroups()
        runCurrent()

        assertEquals(
            SyncPlayGroupsPhase.Refreshing(listOf(group("g1"))),
            viewModel.uiState.value.loadPhase,
        )

        gate.complete(Result.success(listOf(group("g2"))))
        advanceUntilIdle()
        assertEquals(listOf("g2"), viewModel.uiState.value.loadedGroups().map { it.groupId })
    }

    @Test
    fun joinGroup_raises_refreshing_and_the_joining_guard_while_in_flight() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1")))
        val viewModel = newViewModel()
        advanceUntilIdle()

        val gate = kotlinx.coroutines.CompletableDeferred<Result<Unit>>()
        coEvery { syncPlaySession.joinGroup("g1") } coAnswers { gate.await() }
        coEvery { mediaRepository.getSyncPlayInfo("g1") } returns Result.success(
            SyncPlayGroupInfo(groupId = "g1", groupName = "Party"),
        )
        viewModel.joinGroup("g1")
        runCurrent()

        // Loaded → Refreshing(stale) — the join raises the in-flight arm over
        // the visible list (the former shared isLoading over the list) plus
        // the orthogonal isJoining guard.
        assertEquals(
            SyncPlayGroupsPhase.Refreshing(listOf(group("g1"))),
            viewModel.uiState.value.loadPhase,
        )
        assertTrue(viewModel.uiState.value.isJoining)

        gate.complete(Result.success(Unit))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.loadPhase is SyncPlayGroupsPhase.Loaded)
        assertFalse(viewModel.uiState.value.isJoining)
    }

    @Test
    fun joinGroup_failure_keeps_the_stale_list_on_the_failed_arm() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1")))
        val viewModel = newViewModel()
        advanceUntilIdle()
        coEvery { syncPlaySession.joinGroup("g1") } returns Result.failure(RuntimeException("nope"))

        viewModel.joinGroup("g1")
        advanceUntilIdle()

        val failed = viewModel.uiState.value.loadPhase as SyncPlayGroupsPhase.Failed
        assertEquals(listOf("g1"), failed.staleGroups.map { it.groupId })
        assertEquals("nope", (failed.message as UiMessage.Raw).text)
        assertFalse(viewModel.uiState.value.isInGroup)
    }

    @Test
    fun createGroup_raises_refreshing_while_in_flight() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSyncPlayGroups() } returns Result.success(listOf(group("g1")))
        val viewModel = newViewModel()
        advanceUntilIdle()

        val gate = kotlinx.coroutines.CompletableDeferred<Result<SyncPlayGroupInfo>>()
        coEvery { mediaRepository.createSyncPlayGroup("Party") } coAnswers { gate.await() }
        every { syncPlaySession.activeGroupId } returns "g9"
        coEvery { mediaRepository.getSyncPlayInfo("g9") } returns Result.success(
            SyncPlayGroupInfo(groupId = "g9", groupName = "Party"),
        )
        viewModel.createGroup("Party")
        runCurrent()

        assertEquals(
            SyncPlayGroupsPhase.Refreshing(listOf(group("g1"))),
            viewModel.uiState.value.loadPhase,
        )

        gate.complete(Result.success(SyncPlayGroupInfo(groupId = "g9", groupName = "Party")))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.loadPhase is SyncPlayGroupsPhase.Loaded)
        assertTrue(viewModel.uiState.value.isInGroup)
    }

    // ── group-list backoff poll (the refresh cycle module) ────────────────

    @Test
    fun groupAutoRefresh_polls_on_the_5s_to_30s_backoff_and_stops() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        coVerify(exactly = 1) { mediaRepository.getSyncPlayGroups() } // the init load

        // NOTE: no advanceUntilIdle until the stop — the cycle is a
        // self-rescheduling loop, which would spin the idle-advance forever.
        viewModel.startGroupAutoRefresh()
        mainDispatcherRule.testDispatcher.scheduler.advanceTimeBy(5_000)
        mainDispatcherRule.testDispatcher.scheduler.runCurrent() // poll 1 — the base gap
        mainDispatcherRule.testDispatcher.scheduler.advanceTimeBy(7_500) // 5s * 1.5
        mainDispatcherRule.testDispatcher.scheduler.runCurrent() // poll 2
        mainDispatcherRule.testDispatcher.scheduler.advanceTimeBy(11_250) // 7.5s * 1.5
        mainDispatcherRule.testDispatcher.scheduler.runCurrent() // poll 3
        coVerify(exactly = 4) { mediaRepository.getSyncPlayGroups() }

        viewModel.stopGroupAutoRefresh()
        mainDispatcherRule.testDispatcher.scheduler.advanceTimeBy(60_000)
        mainDispatcherRule.testDispatcher.scheduler.advanceUntilIdle()
        coVerify(exactly = 4) { mediaRepository.getSyncPlayGroups() } // nothing further
    }

    @Test
    fun a_repeated_startGroupAutoRefresh_does_not_stack_a_second_loop() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.startGroupAutoRefresh()
        viewModel.startGroupAutoRefresh() // replaces, never stacks
        mainDispatcherRule.testDispatcher.scheduler.advanceTimeBy(5_000)
        mainDispatcherRule.testDispatcher.scheduler.runCurrent()
        viewModel.stopGroupAutoRefresh()
        mainDispatcherRule.testDispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 2) { mediaRepository.getSyncPlayGroups() } // init load + exactly one poll tick
    }

    @Test
    fun updateShowCreateDialog_toggles_flag() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.updateShowCreateDialog(true)
        assertTrue(viewModel.uiState.value.showCreateDialog)

        viewModel.updateShowCreateDialog(false)
        assertFalse(viewModel.uiState.value.showCreateDialog)
    }
}

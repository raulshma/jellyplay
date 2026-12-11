package com.raulshma.jellyplay.feature.arrqueue

import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.model.arr.ArrDownloadStatus
import com.raulshma.jellyplay.core.model.arr.ArrQueueDeleteOptions
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.Res
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_grab_sent
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_import_sent
import com.raulshma.jellyplay.feature.arrqueue.generated.resources.arrqueue_unknown_error
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * ArrQueue ViewModel coverage: the no-servers gate on refresh (ADR-0019: the
 * retired experimental flag's replacement — servers configured or none),
 * the queue-flow mirror, selection state (toggle/selectAll/clear incl. the
 * rowKey format with the empty-serverId fallback), pending-action dialog state,
 * the single-row delete's flag hand-off to the repository's deep deleteQueueRow
 * (the option mapping and follow-up search are pinned in
 * ArrRepositoryImplTest), the bulk delete-options mapping
 * (removeFromClient=true, skipRedownload=!searchAgain) with its
 * searchAgain→searchForTmdb fan-out (tmdbId-null rows skipped), bulk
 * filtering, and the ArrQueueMessage seal emissions per action outcome
 * (identity asserts on the generated StringResource; cold first() works
 * because the channel is BUFFERED).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ArrQueueViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var arrRepository: ArrRepository


    /** Backing flow behind ArrRepository.queue() (the queue mirror source). */
    private lateinit var queueFlow: MutableStateFlow<List<ArrQueueItem>>

    @BeforeTest
    fun setUp() {
        arrRepository = mockk()
        queueFlow = MutableStateFlow(emptyList())
        every { arrRepository.queue() } returns queueFlow
        coEvery { arrRepository.refreshQueue() } returns Result.success(Unit)
        coEvery { arrRepository.resolveServers() } returns Result.success(ArrServiceSummary())
    }

    private fun newViewModel(): ArrQueueViewModel = ArrQueueViewModel(
        arrRepository = arrRepository,
    )

    private fun item(
        queueId: Int,
        title: String = "Item $queueId",
        tmdbId: Int? = queueId,
        kind: ArrServiceKind = ArrServiceKind.RADARR,
        serverId: String = "server-$kind",
    ) = ArrQueueItem(
        queueId = queueId,
        tmdbId = tmdbId,
        title = title,
        status = ArrDownloadStatus.DOWNLOADING,
        serverKind = kind,
        serverId = serverId,
    )

    // ── server gate + refresh ────────────────────────────────────────────

    @Test
    fun init_refresh_drives_load_and_error() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.refreshQueue() } returns Result.failure(RuntimeException("offline"))

        val viewModel = newViewModel()
        advanceUntilIdle()

        coVerify(exactly = 1) { arrRepository.refreshQueue() }
        val state = viewModel.state.value
        assertEquals(ArrQueueLoadPhase.Failed("offline"), state.loadPhase)
    }

    @Test
    fun stale_refresh_failure_and_settle_never_land_over_a_newer_refresh() = runTest(mainDispatcherRule.testDispatcher) {
        // The R-FEAT-9 pin: the init refresh parks in flight, a newer
        // refresh supersedes it (bumping the RefreshEpoch) and settles,
        // then the stale one fails late — its error arm and its settle
        // (phase + noServers) must neither land over the newer state.
        val gate = CompletableDeferred<Unit>()
        var refreshCalls = 0
        coEvery { arrRepository.refreshQueue() } coAnswers {
            refreshCalls++
            if (refreshCalls == 1) {
                gate.await()
                Result.failure(RuntimeException("stale boom"))
            } else {
                Result.success(Unit)
            }
        }

        val viewModel = newViewModel()
        advanceUntilIdle()
        assertEquals(ArrQueueLoadPhase.Loading, viewModel.state.value.loadPhase, "the init refresh is parked in flight")

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(ArrQueueLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertTrue(viewModel.state.value.noServers, "the newer refresh settled against the empty summary")

        // Arm the stale tail's server summary to disagree with the newer
        // settle, so an unguarded settle is observable, not a rewrite.
        coEvery { arrRepository.resolveServers() } returns Result.success(
            ArrServiceSummary(sonarrServers = listOf(mockk())),
        )
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(ArrQueueLoadPhase.Ready, viewModel.state.value.loadPhase, "a stale failure must not land Failed over the newer refresh")
        assertTrue(viewModel.state.value.noServers, "a stale settle must not overwrite the newer refresh's gate")
    }

    @Test
    fun refresh_failure_holds_Loading_through_the_server_resolution_tail_then_settles_Failed() = runTest(mainDispatcherRule.testDispatcher) {
        // The fetch fails immediately, but the settle tail (resolveServers)
        // is gated: mid-tail the face is still Loading (the former
        // isLoading-rung-before-error precedence kept the spinner up beside
        // the parked error); Failed is minted only when the tail settles.
        coEvery { arrRepository.refreshQueue() } returns Result.failure(RuntimeException("offline"))
        val gate = CompletableDeferred<Result<ArrServiceSummary>>()
        coEvery { arrRepository.resolveServers() } coAnswers { gate.await() }

        val viewModel = newViewModel()
        advanceUntilIdle()

        assertEquals(ArrQueueLoadPhase.Loading, viewModel.state.value.loadPhase)

        gate.complete(Result.success(ArrServiceSummary()))
        advanceUntilIdle()
        assertEquals(ArrQueueLoadPhase.Failed("offline"), viewModel.state.value.loadPhase)
    }

    @Test
    fun no_servers_refresh_marks_the_gate_without_a_cold_start_flash() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        // Before the first resolution lands the gate reads "not resolved"
        // (false), never "no servers".
        assertFalse(viewModel.state.value.noServers)

        advanceUntilIdle()
        assertTrue(viewModel.state.value.noServers)
        assertEquals(ArrQueueLoadPhase.Ready, viewModel.state.value.loadPhase)
    }

    @Test
    fun configured_servers_clear_the_gate_on_the_next_refresh() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.noServers)

        coEvery { arrRepository.resolveServers() } returns Result.success(
            ArrServiceSummary(sonarrServers = listOf(mockk())),
        )
        viewModel.refresh()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.noServers)
    }

    // ── queue-flow mirror ─────────────────────────────────────────────────

    @Test
    fun queue_flow_mirrors_into_state() = runTest(mainDispatcherRule.testDispatcher) {
        val first = item(1)
        queueFlow.value = listOf(first)

        val viewModel = newViewModel()
        advanceUntilIdle()
        assertEquals(listOf(first), viewModel.state.value.queue)

        val second = item(2, kind = ArrServiceKind.SONARR)
        queueFlow.value = listOf(first, second)
        advanceUntilIdle()
        assertEquals(listOf(first, second), viewModel.state.value.queue)
    }

    // ── selection + rowKey format ─────────────────────────────────────────

    @Test
    fun selection_toggle_select_all_and_clear_drive_selection_state() = runTest(mainDispatcherRule.testDispatcher) {
        queueFlow.value = listOf(item(1), item(2))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.toggleSelection(item(1))
        assertEquals(setOf("RADARR|1|server-RADARR"), viewModel.state.value.selectedIds)
        assertTrue(viewModel.state.value.selectionMode)

        viewModel.toggleSelection(item(1))
        assertEquals(emptySet(), viewModel.state.value.selectedIds)
        assertFalse(viewModel.state.value.selectionMode)

        viewModel.selectAll()
        assertEquals(2, viewModel.state.value.selectedIds.size)
        assertTrue(viewModel.state.value.selectionMode)

        viewModel.clearSelection()
        assertEquals(emptySet(), viewModel.state.value.selectedIds)
        assertFalse(viewModel.state.value.selectionMode)
    }

    @Test
    fun rowKey_formats_kind_queueid_serverid_with_underscore_fallback() = runTest(mainDispatcherRule.testDispatcher) {
        queueFlow.value = listOf(
            item(1, kind = ArrServiceKind.RADARR, serverId = "srv-a"),
            item(2, kind = ArrServiceKind.SONARR, serverId = ""),
        )
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.selectAll()

        assertEquals(
            setOf("RADARR|1|srv-a", "SONARR|2|_"),
            viewModel.state.value.selectedIds,
        )
    }

    // ── pending-action dialog state ───────────────────────────────────────

    @Test
    fun pending_action_dialog_state_transitions() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        assertNull(viewModel.state.value.pendingAction)

        val delete = item(1)
        viewModel.showDeleteDialog(delete)
        assertEquals(ArrQueueAction.Delete(delete), viewModel.state.value.pendingAction)

        viewModel.showBulkDeleteDialog()
        assertEquals(ArrQueueAction.BulkDelete, viewModel.state.value.pendingAction)

        val grab = item(2)
        viewModel.showGrabDialog(grab)
        assertEquals(ArrQueueAction.Grab(grab), viewModel.state.value.pendingAction)

        val import = item(3)
        viewModel.showImportDialog(import)
        assertEquals(ArrQueueAction.Import(import), viewModel.state.value.pendingAction)

        viewModel.dismissAction()
        assertNull(viewModel.state.value.pendingAction)
    }

    // ── delete options mapping + searchAgain fan-out ──────────────────────
    // The dialog-flag → ArrQueueDeleteOptions mapping and the tmdb-ful
    // replacement-search follow-up live in the repository's deep
    // deleteQueueRow (pinned in ArrRepositoryImplTest); this seam pins
    // the flag hand-off and the guard ladder around it.

    @Test
    fun deleteItem_hands_the_dialog_flags_to_the_deep_delete() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.deleteQueueRow(any(), any(), any()) } returns Result.success(Unit)
        val viewModel = newViewModel()
        advanceUntilIdle()
        val target = item(1)

        viewModel.deleteItem(target, blocklist = false, searchAgain = true)
        advanceUntilIdle()
        coVerify(exactly = 1) { arrRepository.deleteQueueRow(target, blocklist = false, searchAgain = true) }

        viewModel.deleteItem(target, blocklist = true, searchAgain = false)
        advanceUntilIdle()
        coVerify(exactly = 1) { arrRepository.deleteQueueRow(target, blocklist = true, searchAgain = false) }
        assertFalse(viewModel.state.value.actionInProgress)
    }

    @Test
    fun deleteItem_passes_each_row_through_regardless_of_tmdb() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.deleteQueueRow(any(), any(), any()) } returns Result.success(Unit)
        val viewModel = newViewModel()
        advanceUntilIdle()

        // The tmdbId-null skip is the repository's decision now (it owns the
        // follow-up search); the VM hands every row over as-is.
        val noTmdb = item(1, tmdbId = null)
        viewModel.deleteItem(noTmdb, blocklist = false, searchAgain = true)
        advanceUntilIdle()
        coVerify(exactly = 1) { arrRepository.deleteQueueRow(noTmdb, blocklist = false, searchAgain = true) }

        val withTmdb = item(2, tmdbId = 42, kind = ArrServiceKind.SONARR)
        viewModel.deleteItem(withTmdb, blocklist = false, searchAgain = true)
        advanceUntilIdle()
        coVerify(exactly = 1) { arrRepository.deleteQueueRow(withTmdb, blocklist = false, searchAgain = true) }
    }

    @Test
    fun deleteSelected_filters_to_selected_rows_fans_out_searches_and_clears() = runTest(mainDispatcherRule.testDispatcher) {
        queueFlow.value = listOf(item(1, tmdbId = 11), item(2, tmdbId = 22), item(3, tmdbId = 33))
        val itemsSlot = slot<List<ArrQueueItem>>()
        coEvery { arrRepository.deleteQueueItems(capture(itemsSlot), any()) } returns Result.success(Unit)
        coEvery { arrRepository.searchForTmdb(any(), any()) } returns Result.success(emptyList())
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.toggleSelection(item(1))
        viewModel.toggleSelection(item(2))

        viewModel.deleteSelected(blocklist = true, searchAgain = true)
        advanceUntilIdle()

        // Only the selected rows are sent, with the mapped options.
        assertEquals(listOf(1, 2), itemsSlot.captured.map { it.queueId })
        coVerify(exactly = 1) {
            arrRepository.deleteQueueItems(any(), ArrQueueDeleteOptions(removeFromClient = true, blocklist = true, skipRedownload = false))
        }
        // Fire-and-forget per-item searches: selected tmdbIds only.
        coVerify(exactly = 1) { arrRepository.searchForTmdb(11, ArrServiceKind.RADARR) }
        coVerify(exactly = 1) { arrRepository.searchForTmdb(22, ArrServiceKind.RADARR) }
        coVerify(exactly = 0) { arrRepository.searchForTmdb(33, any()) }
        // Selection cleared + progress flag reset after the bulk action.
        assertEquals(emptySet(), viewModel.state.value.selectedIds)
        assertFalse(viewModel.state.value.selectionMode)
        assertFalse(viewModel.state.value.actionInProgress)
    }

    @Test
    fun deleteSelected_without_selection_is_a_noop() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.deleteSelected(blocklist = false, searchAgain = false)
        advanceUntilIdle()

        coVerify(exactly = 0) { arrRepository.deleteQueueItems(any(), any()) }
    }

    // ── message seal emissions ────────────────────────────────────────────

    @Test
    fun deleteItem_failure_with_message_emits_raw() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.deleteQueueRow(any(), any(), any()) } returns Result.failure(RuntimeException("boom"))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.deleteItem(item(1), blocklist = false, searchAgain = false)
        advanceUntilIdle()

        assertEquals(ArrQueueMessage.Raw("boom"), viewModel.messages.first())
    }

    @Test
    fun deleteItem_failure_without_message_emits_unknown_error_resource() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.deleteQueueRow(any(), any(), any()) } returns Result.failure(RuntimeException(null as String?))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.deleteItem(item(1), blocklist = false, searchAgain = false)
        advanceUntilIdle()

        assertEquals(ArrQueueMessage.Error(Res.string.arrqueue_unknown_error), viewModel.messages.first())
    }

    @Test
    fun grabItem_success_emits_info_with_title_arg_and_refreshes() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.grabQueueItem(any()) } returns Result.success(Unit)
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.grabItem(item(1, title = "Movie 4K"))
        advanceUntilIdle()

        assertEquals(
            ArrQueueMessage.Info(Res.string.arrqueue_grab_sent, listOf("Movie 4K")),
            viewModel.messages.first(),
        )
        // init's ungated refresh() + the post-action refresh (ADR-0019).
        coVerify(exactly = 2) { arrRepository.refreshQueue() }
    }

    @Test
    fun grabItem_failure_emits_error_fallback() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.grabQueueItem(any()) } returns Result.failure(RuntimeException(null as String?))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.grabItem(item(1))
        advanceUntilIdle()

        assertEquals(ArrQueueMessage.Error(Res.string.arrqueue_unknown_error), viewModel.messages.first())
    }

    @Test
    fun importItem_success_emits_info_with_title_arg_and_refreshes() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.importQueueItem(any()) } returns Result.success(Unit)
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.importItem(item(1, title = "Episode 1"))
        advanceUntilIdle()

        assertEquals(
            ArrQueueMessage.Info(Res.string.arrqueue_import_sent, listOf("Episode 1")),
            viewModel.messages.first(),
        )
        coVerify(exactly = 2) { arrRepository.refreshQueue() }
    }

    @Test
    fun importItem_failure_emits_raw_message() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.importQueueItem(any()) } returns Result.failure(RuntimeException("stuck"))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.importItem(item(1))
        advanceUntilIdle()

        assertEquals(ArrQueueMessage.Raw("stuck"), viewModel.messages.first())
        assertFalse(viewModel.state.value.actionInProgress)
    }

    @Test
    fun successful_delete_emits_no_message() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { arrRepository.deleteQueueRow(any(), any(), any()) } returns Result.success(Unit)
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.deleteItem(item(1), blocklist = false, searchAgain = false)
        advanceUntilIdle()

        val message = withTimeoutOrNull(50) { viewModel.messages.first() }
        assertNull(message)
    }
}

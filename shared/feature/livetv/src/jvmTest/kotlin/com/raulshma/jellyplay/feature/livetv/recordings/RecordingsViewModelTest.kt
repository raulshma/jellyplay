package com.raulshma.jellyplay.feature.livetv.recordings

import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.network.api.MediaInfoApiClient
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.LiveTvRecording
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.feature.livetv.components.LiveTvTabPhase
import com.raulshma.jellyplay.feature.livetv.components.payloadOrEmpty
import com.raulshma.jellyplay.feature.livetv.components.payloadOrNull
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class RecordingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mediaRepository: LiveTvApiClient
    private lateinit var mediaInfoApiClient: MediaInfoApiClient
    private lateinit var imageUrlProvider: ImageUrlProvider
    private lateinit var viewModel: RecordingsViewModel

    @BeforeTest
    fun setUp() {
        mediaRepository = mockk(relaxed = true)
        mediaInfoApiClient = mockk(relaxed = true)
        imageUrlProvider = mockk(relaxed = true)
        coEvery { mediaRepository.getRecordings(any(), any()) } returns Result.success(emptyList())
        viewModel = RecordingsViewModel(mediaRepository, mediaInfoApiClient, imageUrlProvider)
    }

    @Test
    fun load_fetches_recordings_with_limit() = runTest(mainDispatcherRule.testDispatcher) {
        advanceUntilIdle()
        coVerify { mediaRepository.getRecordings(limit = 24, isInProgress = null) }
    }

    /** The phase payload the screen renders (Loaded.data / Refreshing.stale). */
    private val RecordingsUiState.recordings: List<LiveTvRecording>
        get() = phase.payloadOrEmpty(emptyList())

    private fun RecordingsUiState.failed(errorText: String) {
        val phase = phase
        assertTrue(phase is LiveTvTabPhase.Failed, "expected Failed, got $phase")
        assertEquals(errorText, (phase.error as UiMessage.Raw).text)
    }

    @Test
    fun load_populates_state_from_results() = runTest(mainDispatcherRule.testDispatcher) {
        val recordings = listOf(LiveTvRecording(id = "r1", name = "Recording 1"))
        coEvery { mediaRepository.getRecordings(any(), any()) } returns Result.success(recordings)

        viewModel.load()
        advanceUntilIdle()

        assertEquals(recordings, viewModel.uiState.value.recordings)
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
    }

    @Test
    fun load_surfaces_error_when_getRecordings_fails() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getRecordings(any(), any()) } returns Result.failure(RuntimeException("boom"))
        viewModel.load()
        advanceUntilIdle()

        viewModel.uiState.value.failed("boom")
    }

    @Test
    fun load_failure_clears_the_previous_list_into_Failed() = runTest(mainDispatcherRule.testDispatcher) {
        // Declared Recordings semantics, preserved verbatim: the legacy
        // settle ran getOrDefault(emptyList()) unconditionally — a failure
        // CLEARS the previous list (Failed carries no payload).
        val recordings = listOf(LiveTvRecording(id = "r1", name = "Recording 1"))
        coEvery { mediaRepository.getRecordings(any(), any()) } returns Result.success(recordings)
        viewModel.load()
        advanceUntilIdle()
        assertEquals(recordings, viewModel.uiState.value.recordings)

        coEvery { mediaRepository.getRecordings(any(), any()) } returns Result.failure(RuntimeException("boom"))
        viewModel.load()
        advanceUntilIdle()

        viewModel.uiState.value.failed("boom")
        assertEquals(null, viewModel.uiState.value.phase.payloadOrNull)
        assertTrue(viewModel.uiState.value.recordings.isEmpty())
    }

    @Test
    fun reload_over_content_is_Refreshing_not_Loading() = runTest(mainDispatcherRule.testDispatcher) {
        val recordings = listOf(LiveTvRecording(id = "r1", name = "Recording 1"))
        coEvery { mediaRepository.getRecordings(any(), any()) } returns Result.success(recordings)
        viewModel.load()
        advanceUntilIdle()

        val gate = kotlinx.coroutines.CompletableDeferred<Result<List<LiveTvRecording>>>()
        coEvery { mediaRepository.getRecordings(any(), any()) } coAnswers { gate.await() }
        viewModel.load()
        testScheduler.runCurrent() // runs the start arm, parks in the fetch

        val phase = viewModel.uiState.value.phase
        assertTrue(phase is LiveTvTabPhase.Refreshing, "expected Refreshing, got $phase")
        assertEquals(recordings, phase.stale)

        gate.complete(Result.success(recordings))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
        assertEquals(recordings, viewModel.uiState.value.recordings)
    }

    @Test
    fun initial_load_over_an_empty_tab_is_Loading() = runTest(mainDispatcherRule.testDispatcher) {
        // Start-arm pin: over an empty payload the load rides Loading (the
        // spinner rung), never Refreshing.
        val gate = kotlinx.coroutines.CompletableDeferred<Result<List<LiveTvRecording>>>()
        coEvery { mediaRepository.getRecordings(any(), any()) } coAnswers { gate.await() }
        val vm = RecordingsViewModel(mediaRepository, mediaInfoApiClient, imageUrlProvider)
        testScheduler.runCurrent() // runs the init load's start arm, parks in the fetch

        assertTrue(vm.uiState.value.phase is LiveTvTabPhase.Loading)

        gate.complete(Result.success(emptyList()))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.phase is LiveTvTabPhase.Loaded)
    }

    // ── Delete confirmation flow ─────────────────────────────────────────────

    private fun recording(id: String, seriesTimerId: String? = null) =
        LiveTvRecording(id = id, name = "Recording $id", seriesTimerId = seriesTimerId)

    @Test
    fun showDeleteDialog_and_dismissDeleteDialog_round_trip() = runTest(mainDispatcherRule.testDispatcher) {
        val rec = recording("r1")
        viewModel.showDeleteDialog(rec)
        assertEquals(rec, viewModel.deleteConfirmation.item)

        viewModel.dismissDeleteDialog()

        assertEquals(null, viewModel.deleteConfirmation.item)
    }

    @Test
    fun deleteRecording_deletes_then_reloads() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaInfoApiClient.deleteItem("r1") } returns Result.success(Unit)
        viewModel.showDeleteDialog(recording("r1"))

        viewModel.deleteRecording()
        advanceUntilIdle()

        coVerify(exactly = 1) { mediaInfoApiClient.deleteItem("r1") }
        assertEquals(null, viewModel.deleteConfirmation.item)
        assertFalse(viewModel.uiState.value.isDeleting)
        // The former `error = null` settle: after the post-delete reload the
        // phase is Loaded, never Failed.
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
        // init load + post-delete reload.
        coVerify(exactly = 2) { mediaRepository.getRecordings(any(), any()) }
    }

    @Test
    fun deleteRecording_cancels_the_series_timer_first_when_one_is_attached() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.cancelSeriesTimer("st-1") } returns Result.success(Unit)
        coEvery { mediaInfoApiClient.deleteItem("r1") } returns Result.success(Unit)
        viewModel.showDeleteDialog(recording("r1", seriesTimerId = "st-1"))

        viewModel.deleteRecording()
        advanceUntilIdle()

        coVerify(exactly = 1) { mediaRepository.cancelSeriesTimer("st-1") }
        coVerify(exactly = 1) { mediaInfoApiClient.deleteItem("r1") }
    }

    @Test
    fun deleteRecording_failure_surfaces_the_error_and_keeps_the_dialog_open() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaInfoApiClient.deleteItem("r1") } returns Result.failure(RuntimeException("locked"))
        val rec = recording("r1")
        viewModel.showDeleteDialog(rec)

        viewModel.deleteRecording()
        advanceUntilIdle()

        // Over the (empty) loaded tab the delete failure is the Failed arm;
        // the dialog stays open over it.
        viewModel.uiState.value.failed("locked")
        assertFalse(viewModel.uiState.value.isDeleting)
        assertEquals(rec, viewModel.deleteConfirmation.item)
    }

    @Test
    fun deleteRecording_without_a_pending_confirmation_is_a_no_op() = runTest(mainDispatcherRule.testDispatcher) {
        viewModel.deleteRecording()
        advanceUntilIdle()

        coVerify(exactly = 0) { mediaInfoApiClient.deleteItem(any()) }
    }

    @Test
    fun dismissDeleteDialog_is_blocked_while_a_delete_is_in_flight() = runTest(mainDispatcherRule.testDispatcher) {
        // Park the delete inside the repository so isDeleting is observable.
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        coEvery { mediaInfoApiClient.deleteItem("r1") } coAnswers { gate.await(); Result.success(Unit) }
        viewModel.showDeleteDialog(recording("r1"))

        viewModel.deleteRecording()
        testScheduler.runCurrent() // runs up to the parked repository call
        assertTrue(viewModel.uiState.value.isDeleting)

        viewModel.dismissDeleteDialog()
        assertEquals(recording("r1"), viewModel.deleteConfirmation.item)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(null, viewModel.deleteConfirmation.item)
    }

    // The null-tag policy itself lives on the interface default now (pinned
    // in ImageUrlProviderImplTest); this pins the VM forwarding both tag
    // shapes through it instead of re-deciding the fold.

    @Test
    fun getImageUrl_forwards_both_tag_shapes_to_the_interface_fold() {
        every { imageUrlProvider.getImageUrlOrNull("r1", null) } returns ""
        every { imageUrlProvider.getImageUrlOrNull("r1", "tag") } returns "http://img/r1"

        assertEquals("", viewModel.getImageUrl("r1", null))
        assertEquals("http://img/r1", viewModel.getImageUrl("r1", "tag"))
        verify(exactly = 1) { imageUrlProvider.getImageUrlOrNull("r1", null) }
        verify(exactly = 1) { imageUrlProvider.getImageUrlOrNull("r1", "tag") }
    }
}

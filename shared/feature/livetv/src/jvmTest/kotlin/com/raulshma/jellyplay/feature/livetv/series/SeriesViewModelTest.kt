package com.raulshma.jellyplay.feature.livetv.series

import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.model.DvrSeriesTimer
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.feature.livetv.components.LiveTvTabPhase
import com.raulshma.jellyplay.feature.livetv.components.payloadOrEmpty
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class SeriesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mediaRepository: LiveTvApiClient
    private lateinit var viewModel: SeriesViewModel

    @BeforeTest
    fun setUp() {
        mediaRepository = mockk(relaxed = true)
        coEvery { mediaRepository.getSeriesTimers(any()) } returns Result.success(emptyList())
        viewModel = SeriesViewModel(mediaRepository)
    }

    @Test
    fun getSeriesTimers_called_with_SortName_on_init() = runTest(mainDispatcherRule.testDispatcher) {
        advanceUntilIdle()
        coVerify { mediaRepository.getSeriesTimers(sortBy = "SortName") }
    }

    @Test
    fun showDetail_exposes_the_selected_series_timer() = runTest(mainDispatcherRule.testDispatcher) {
        advanceUntilIdle()
        val timer = DvrSeriesTimer(id = "st-1", name = " nightly News")
        viewModel.showDetail(timer)
        assertEquals(timer, viewModel.uiState.value.selectedTimer)
    }

    @Test
    fun cancelSeries_calls_cancelSeriesTimer_and_reloads() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.cancelSeriesTimer("st-1") } returns Result.success(Unit)
        viewModel.cancelSeries("st-1")
        advanceUntilIdle()

        coVerify(atLeast = 1) { mediaRepository.cancelSeriesTimer("st-1") }
        assertNull(viewModel.uiState.value.selectedTimer)
    }

    /** The phase payload the screen renders (Loaded.data / Refreshing.stale). */
    private val SeriesUiState.seriesTimers: List<DvrSeriesTimer>
        get() = phase.payloadOrEmpty(emptyList())

    private fun SeriesUiState.failed(errorText: String) {
        val phase = phase
        assertTrue(phase is LiveTvTabPhase.Failed, "expected Failed, got $phase")
        assertEquals(errorText, (phase.error as UiMessage.Raw).text)
    }

    @Test
    fun load_surfaces_error_when_getSeriesTimers_fails_over_an_empty_tab() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.getSeriesTimers(any()) } returns Result.failure(RuntimeException("boom"))
        viewModel.load()
        advanceUntilIdle()

        viewModel.uiState.value.failed("boom")
    }

    @Test
    fun load_failure_over_content_settles_Loaded_with_the_stale_timers() = runTest(mainDispatcherRule.testDispatcher) {
        // Former arm kept the list beside the error; over non-empty content
        // the error never rendered, so the phase keeps the stale payload.
        val timers = listOf(DvrSeriesTimer(id = "st-1", name = "Nightly News"))
        coEvery { mediaRepository.getSeriesTimers(any()) } returns Result.success(timers)
        viewModel.load()
        advanceUntilIdle()
        assertEquals(timers, viewModel.uiState.value.seriesTimers)

        coEvery { mediaRepository.getSeriesTimers(any()) } returns Result.failure(RuntimeException("boom"))
        viewModel.load()
        advanceUntilIdle()

        val phase = viewModel.uiState.value.phase
        assertTrue(phase is LiveTvTabPhase.Loaded, "expected Loaded(stale), got $phase")
        assertEquals(timers, viewModel.uiState.value.seriesTimers)
    }

    @Test
    fun reload_over_content_is_Refreshing_not_Loading() = runTest(mainDispatcherRule.testDispatcher) {
        val timers = listOf(DvrSeriesTimer(id = "st-1", name = "Nightly News"))
        coEvery { mediaRepository.getSeriesTimers(any()) } returns Result.success(timers)
        viewModel.load()
        advanceUntilIdle()

        val gate = CompletableDeferred<Result<List<DvrSeriesTimer>>>()
        coEvery { mediaRepository.getSeriesTimers(any()) } coAnswers { gate.await() }
        viewModel.load()
        testScheduler.runCurrent() // runs the start arm, parks in the fetch

        val phase = viewModel.uiState.value.phase
        assertTrue(phase is LiveTvTabPhase.Refreshing, "expected Refreshing, got $phase")
        assertEquals(timers, phase.stale)

        gate.complete(Result.success(timers))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
    }

    // ── Detail sheet round trip ──────────────────────────────────────────────

    @Test
    fun dismissDetail_clears_the_selected_series_timer() = runTest(mainDispatcherRule.testDispatcher) {
        val timer = DvrSeriesTimer(id = "st-1", name = "Nightly News")
        viewModel.showDetail(timer)
        assertEquals(timer, viewModel.uiState.value.selectedTimer)

        viewModel.dismissDetail()

        assertNull(viewModel.uiState.value.selectedTimer)
    }

    // ── Cancel paths ─────────────────────────────────────────────────────────

    @Test
    fun cancelSeries_failure_surfaces_the_error_and_keeps_the_sheet_open() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { mediaRepository.cancelSeriesTimer("st-1") } returns Result.failure(RuntimeException("denied"))
        val timer = DvrSeriesTimer(id = "st-1", name = "Nightly News")
        viewModel.showDetail(timer)

        viewModel.cancelSeries("st-1")
        advanceUntilIdle()

        // Over the (empty) loaded tab the cancel failure is the Failed arm;
        // the sheet stays open over it.
        viewModel.uiState.value.failed("denied")
        assertEquals(timer, viewModel.uiState.value.selectedTimer)
    }

    @Test
    fun cancelSeries_success_clears_the_selection_and_reloads_the_list() = runTest(mainDispatcherRule.testDispatcher) {
        val timers = listOf(DvrSeriesTimer(id = "st-1", name = "Nightly News"))
        coEvery { mediaRepository.getSeriesTimers(any()) } returns Result.success(timers)
        coEvery { mediaRepository.cancelSeriesTimer("st-1") } returns Result.success(Unit)

        viewModel.cancelSeries("st-1")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.selectedTimer)
        assertEquals(timers, viewModel.uiState.value.seriesTimers)
        assertTrue(viewModel.uiState.value.phase is LiveTvTabPhase.Loaded)
        // init load + post-cancel reload.
        coVerify(exactly = 2) { mediaRepository.getSeriesTimers(any()) }
    }
}

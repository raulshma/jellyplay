package com.raulshma.jellyplay.feature.requests

import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestCount
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestPage
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestMedia
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Load-pipeline guard gaps in [RequestsViewModel] NOT pinned by
 * [RequestsViewModelTest] / [RequestsViewModelQueryGapsTest]:
 *
 * 1. The load-phase re-entrancy guard: a [RequestsViewModel.loadRequests]
 *    call while another load is in flight returns immediately — one repository
 *    query per settle, and the skipped caller never flips the load phase
 *    (a dropped refresh over rows leaves `Refreshing` to its owner load).
 * 2. The mediaInfo already-seen guard in enrichment: once a tmdbId's details
 *    are in [RequestsUiState.mediaInfo], a subsequent list load must not
 *    re-fetch them (the *arr download-progress enrichment deliberately has no
 *    such guard — pinned the other way in the main suite).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RequestsViewModelLoadGuardTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var seerrRepository: SeerrRepository
    private lateinit var arrRepository: ArrRepository

    /** getRequests invocation count, incremented inside the stub. */
    private val requestCalls = mutableListOf<Int>()

    /** getMovieDetails invocation count, incremented inside the stub. */
    private val movieDetailCalls = mutableListOf<Int>()

    @BeforeTest
    fun setUp() {
        seerrRepository = mockk()
        arrRepository = mockk()
        every { seerrRepository.currentUser } returns MutableStateFlow(null)
        every { seerrRepository.pendingRequestCount } returns MutableStateFlow(0)
        every { seerrRepository.startPolling() } just Runs
        every { seerrRepository.stopPolling() } just Runs
        coEvery { seerrRepository.getRequestCount() } returns Result.success(SeerrRequestCount(pending = 1))
        coEvery {
            seerrRepository.getMovieDetails(any())
        } coAnswers {
            movieDetailCalls += firstArg<Int>()
            Result.success(SeerrMovieDetails(title = "Movie 42"))
        }
        coEvery { seerrRepository.getTvDetails(any()) } returns Result.success(SeerrTvDetails())
        coEvery {
            seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            requestCalls += 1
            Result.success(
                SeerrRequestPage(
                    totalResults = 1,
                    totalPages = 1,
                    items = listOf(item(1, tmdbId = 42)),
                ),
            )
        }
    }

    private fun item(id: Int, tmdbId: Int = id, type: String = "movie") = SeerrRequestItem(
        id = id,
        type = type,
        media = SeerrRequestMedia(id = id, tmdbId = tmdbId),
    )

    private fun newViewModel(): RequestsViewModel =
        requestsViewModel(seerrRepository, arrRepository)

    @Test
    fun null_message_load_failure_settles_Ready_not_Failed() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery {
            seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any())
        } returns Result.failure(RuntimeException(null as String?))

        val viewModel = newViewModel()
        advanceUntilIdle()

        // The former `error = null` fell through to the empty face — a
        // null-message failure mints no Failed arm (Ready → EMPTY rung).
        assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertEquals(RequestsListPhase.EMPTY, viewModel.state.value.listPhase())
    }

    @Test
    fun loadRequests_whileALoadIsInFlight_isSkippedByTheLoadingGuard() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        coEvery {
            seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            requestCalls += 1
            gate.await()
            Result.success(SeerrRequestPage())
        }

        val viewModel = newViewModel()
        advanceUntilIdle() // init load suspends on the gate; the debounce echo hits the guard

        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()

        // Only the init load ever queried; the overlapping call was dropped.
        assertEquals(1, requestCalls.size)
        // The phase still belongs to the in-flight init load (over an empty
        // list: Loading) — the skipped caller neither clobbered it nor reset it.
        assertEquals(RequestsLoadPhase.Loading, viewModel.state.value.loadPhase)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)

        // A post-settle load runs normally again.
        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()
        assertEquals(2, requestCalls.size)
    }

    @Test
    fun loadRequests_whileARefreshIsInFlight_isDroppedWithoutStrandingRefreshing() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = newViewModel()
            advanceUntilIdle() // init load + debounce echo settled over one row
            val settledCalls = requestCalls.size
            assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)

            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            coEvery {
                seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any())
            } coAnswers {
                requestCalls += 1
                gate.await()
                Result.success(
                    SeerrRequestPage(
                        totalResults = 1,
                        totalPages = 1,
                        items = listOf(item(1, tmdbId = 42)),
                    ),
                )
            }

            viewModel.loadRequests(refresh = true)
            advanceUntilIdle() // the refresh parks on the gate, over the settled row
            assertEquals(RequestsLoadPhase.Refreshing, viewModel.state.value.loadPhase)
            assertTrue(viewModel.state.value.pullRefreshing())

            // The overlapping call is dropped by the guard: no second query,
            // and the phase stays Refreshing under its owner load — neither
            // reset to Ready nor stranded there past the owner's settle.
            viewModel.loadRequests(refresh = true)
            advanceUntilIdle()
            assertEquals(settledCalls + 1, requestCalls.size)
            assertEquals(RequestsLoadPhase.Refreshing, viewModel.state.value.loadPhase)

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)
            assertFalse(viewModel.state.value.pullRefreshing())
        }

    @Test
    fun enrichRequests_skipsAlreadyEnrichedTmdbIds_onSubsequentLoads() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        // Init load + debounce echo both ran; only the FIRST one fetched the
        // details — by the time the echo's enrichment checks mediaInfo, the
        // initial enrichment has already landed (single-threaded test
        // dispatcher, non-suspending stubs).
        assertEquals(1, movieDetailCalls.size)
        assertNotNull(viewModel.mediaInfo.value[42])

        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()

        // The seen-guard: mediaInfo already holds tmdb 42 → no re-fetch.
        assertEquals(1, movieDetailCalls.size)
        assertNotNull(viewModel.mediaInfo.value[42])
    }
}

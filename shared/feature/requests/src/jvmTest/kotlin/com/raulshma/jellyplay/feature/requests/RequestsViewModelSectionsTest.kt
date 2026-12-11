package com.raulshma.jellyplay.feature.requests

import androidx.compose.runtime.snapshots.Snapshot
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.seerr.ArrDownloadHistoryReader
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingBoard
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingBoardLoader
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingQuery
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingRow
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestApprover
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate
import com.raulshma.jellyplay.core.data.seerr.SeerrServiceDetailsResult
import com.raulshma.jellyplay.core.model.arr.ArrDownloadOutcome
import com.raulshma.jellyplay.core.model.arr.ArrHistoryEntry
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.SeerrApproveOptions
import com.raulshma.jellyplay.core.model.seerr.SeerrCurrentUser
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueComment
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueMedia
import com.raulshma.jellyplay.core.model.seerr.SeerrIssuePage
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestCount
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestMedia
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestPage
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSort
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrUser
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * The moderation sections of [RequestsViewModel] — the lists that are not
 * the request list read through `getRequests`: the Processing board (either
 * half), the issue tabs and the history window — plus the stale-landing rule
 * every list read answers to ([RequestsViewModel] KDoc on `settle`), the
 * orphaned mark, the approve-with-options sheet and the issue thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RequestsViewModelSectionsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var seerrRepository: SeerrRepository
    private lateinit var arrRepository: ArrRepository
    private lateinit var issueTracker: SeerrIssueTracker
    private lateinit var requestSupport: SeerrRequestSupport
    private lateinit var requestDelegate: SeerrRequestDelegate
    private lateinit var requestApprover: SeerrRequestApprover
    private lateinit var boardLoader: SeerrProcessingBoardLoader
    private lateinit var historyReader: ArrDownloadHistoryReader
    private lateinit var currentUserFlow: MutableStateFlow<SeerrCurrentUser?>

    /** Every getRequests() call, most-recent-last. */
    private val listCalls = mutableListOf<ListCall>()
    private val requestSkips get() = listCalls.map { it.skip }

    /** Every board read's query, most-recent-last. */
    private val boardQueries = mutableListOf<SeerrProcessingQuery>()

    /** Every issue-list read, most-recent-last. */
    private val issueCalls = mutableListOf<IssueCall>()

    private data class ListCall(val skip: Int, val filter: String)

    private data class IssueCall(val take: Int, val skip: Int, val filter: String, val sort: String)

    @BeforeTest
    fun setUp() {
        seerrRepository = mockk()
        arrRepository = mockk()
        issueTracker = mockk()
        requestSupport = mockk()
        requestDelegate = mockk()
        requestApprover = mockk()
        boardLoader = mockk()
        historyReader = mockk()
        currentUserFlow = MutableStateFlow(null)

        every { seerrRepository.currentUser } returns currentUserFlow
        every { seerrRepository.pendingRequestCount } returns MutableStateFlow(0)
        every { seerrRepository.startPolling() } just Runs
        every { seerrRepository.stopPolling() } just Runs
        coEvery { seerrRepository.getRequestCount() } returns Result.success(SeerrRequestCount(pending = 1))
        coEvery { seerrRepository.getMovieDetails(any()) } returns Result.success(SeerrMovieDetails(title = "Movie"))
        coEvery { seerrRepository.getTvDetails(any()) } returns Result.success(SeerrTvDetails(name = "Show"))
        coEvery { arrRepository.getQueueForTmdb(any()) } returns null
        coEvery { boardLoader.orphanedIds(any()) } returns emptySet()
        coEvery { historyReader.load() } returns Result.success(emptyList())
        stubRequests { Result.success(SeerrRequestPage()) }
    }

    /** Routes every getRequests call into [listCalls] and answers [response] with the call's skip. */
    private fun stubRequests(response: suspend (skip: Int) -> Result<SeerrRequestPage>) {
        coEvery {
            seerrRepository.getRequests(any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            val skip: Int = arg(1)
            listCalls += ListCall(skip = skip, filter = arg(2))
            response(skip)
        }
    }

    private fun stubBoard(response: suspend () -> Result<SeerrProcessingBoard>) {
        coEvery { boardLoader.load(any()) } coAnswers {
            boardQueries += firstArg<SeerrProcessingQuery>()
            response()
        }
    }

    private fun stubIssues(response: suspend () -> Result<SeerrIssuePage>) {
        coEvery { issueTracker.getIssues(any(), any(), any(), any()) } coAnswers {
            issueCalls += IssueCall(take = arg(0), skip = arg(1), filter = arg(2), sort = arg(3))
            response()
        }
    }

    private fun newViewModel() = RequestsViewModel(
        seerrRepository = seerrRepository,
        arrRepository = arrRepository,
        issueTracker = issueTracker,
        requestSupport = requestSupport,
        requestDelegate = requestDelegate,
        requestApprover = requestApprover,
        boardLoader = boardLoader,
        historyReader = historyReader,
    )

    private fun item(id: Int, tmdbId: Int = id, type: String = "movie") = SeerrRequestItem(
        id = id,
        type = type,
        media = SeerrRequestMedia(id = id, tmdbId = tmdbId),
    )

    private fun rows(range: IntRange, sortDate: (Int) -> LocalDate? = { null }) =
        range.map { SeerrProcessingRow(item(it), sortDate = sortDate(it)) }

    private fun page(items: List<SeerrRequestItem>, pages: Int = 1) = SeerrRequestPage(
        items = items,
        totalResults = items.size,
        totalPages = pages,
    )

    private fun issue(id: Int, tmdbId: Int = 0, mediaType: String = "movie") = SeerrIssue(
        id = id,
        status = SeerrIssueStatus.OPEN,
        media = SeerrIssueMedia(id = id, tmdbId = tmdbId, mediaType = mediaType).takeIf { tmdbId > 0 },
        message = "Broken $id",
    )

    private fun historyRows(count: Int) = (1..count).map {
        ArrHistoryEntry(
            key = "h$it",
            service = ArrServiceKind.SONARR,
            outcome = ArrDownloadOutcome.IMPORTED,
            title = "Title $it",
            dateUtc = null,
        )
    }

    private fun ids(viewModel: RequestsViewModel) = viewModel.state.value.requests.map { it.id }

    // ── The Processing board ──────────────────────────────────────────────────

    @Test
    fun the_processing_filter_reads_the_board_and_never_the_request_list() = runTest(mainDispatcherRule.testDispatcher) {
        stubBoard { Result.success(SeerrProcessingBoard(processing = rows(1..3))) }
        val viewModel = newViewModel()
        advanceUntilIdle() // the init read + its debounce echo, both on the request list
        val listReads = requestSkips.size

        viewModel.setFilter(SeerrRequestFilter.PROCESSING)
        advanceUntilIdle()

        assertEquals(listReads, requestSkips.size)
        assertEquals(1, boardQueries.size)
        assertEquals(listOf(1, 2, 3), ids(viewModel))
        val state = viewModel.state.value
        assertEquals(3, state.totalResults)
        assertEquals(1, state.totalPages)
        assertTrue(state.notes.isEmpty())
        assertEquals(RequestsLoadPhase.Ready, state.loadPhase)
        // The board's rows enrich like any other request rows, and never
        // ask the orphan lookup — the split leaves orphaned rows out.
        assertEquals("Movie", viewModel.mediaInfo.value.getValue(2).title)
        coVerify(exactly = 0) { boardLoader.orphanedIds(any()) }
    }

    @Test
    fun the_board_read_carries_the_search_sort_media_type_and_mine_axes() = runTest(mainDispatcherRule.testDispatcher) {
        currentUserFlow.value = SeerrCurrentUser(id = 7, displayName = "Requester")
        stubBoard { Result.success(SeerrProcessingBoard()) }
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setMediaType("tv")
        advanceUntilIdle()
        viewModel.setSort(SeerrRequestSort.MODIFIED)
        advanceUntilIdle()
        viewModel.toggleSortDirection()
        advanceUntilIdle()
        viewModel.toggleMyRequestsOnly()
        advanceUntilIdle()
        viewModel.setSearchQuery("dune")
        Snapshot.sendApplyNotifications()
        advanceTimeBy(400)
        advanceUntilIdle()
        viewModel.setFilter(SeerrRequestFilter.PROCESSING)
        advanceUntilIdle()

        assertEquals(
            listOf(
                SeerrProcessingQuery(
                    requestedBy = 7,
                    mediaType = "tv",
                    search = "dune",
                    sort = SeerrRequestSort.MODIFIED.value,
                    sortDirection = "asc",
                ),
            ),
            boardQueries,
        )
    }

    @Test
    fun the_coming_soon_section_shows_the_dated_half_with_release_notes() = runTest(mainDispatcherRule.testDispatcher) {
        stubBoard {
            Result.success(
                SeerrProcessingBoard(
                    comingSoon = rows(1..2) { LocalDate(2031, 1, it) },
                    processing = rows(3..4),
                ),
            )
        }
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.showSection(RequestsSection.ComingSoon)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(RequestsSection.ComingSoon, state.section)
        assertEquals(listOf(1, 2), state.requests.map { it.id })
        assertEquals(
            mapOf(
                1 to RequestNote.Releases(LocalDate(2031, 1, 1), null, null, null),
                2 to RequestNote.Releases(LocalDate(2031, 1, 2), null, null, null),
            ),
            state.notes,
        )
        assertEquals(2, state.totalResults)
        assertEquals(1, state.totalPages)
    }

    @Test
    fun the_board_pages_in_memory_without_another_read() = runTest(mainDispatcherRule.testDispatcher) {
        stubBoard { Result.success(SeerrProcessingBoard(processing = rows(1..12))) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.setFilter(SeerrRequestFilter.PROCESSING)
        advanceUntilIdle()
        assertEquals((1..10).toList(), ids(viewModel))
        assertEquals(2, viewModel.state.value.totalPages)

        viewModel.nextPage()
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.currentPage)
        assertEquals(listOf(11, 12), ids(viewModel))
        assertEquals(1, boardQueries.size)

        viewModel.nextPage()
        assertEquals(2, viewModel.state.value.currentPage) // terminal at the last page

        viewModel.prevPage()
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.currentPage)
        assertEquals((1..10).toList(), ids(viewModel))
        assertEquals(1, boardQueries.size)
    }

    @Test
    fun a_board_refresh_keeps_the_page_showing_and_clamps_once_the_board_shrinks() = runTest(mainDispatcherRule.testDispatcher) {
        var shrunk = false
        stubBoard { Result.success(SeerrProcessingBoard(processing = rows(if (shrunk) 1..3 else 1..12))) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.setFilter(SeerrRequestFilter.PROCESSING)
        advanceUntilIdle()
        viewModel.nextPage()
        advanceUntilIdle()

        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()

        // The page is sliced after the read, so a refresh keeps it — unlike
        // the server-paged request list, whose refresh lands on page 1.
        assertEquals(2, viewModel.state.value.currentPage)
        assertEquals(listOf(11, 12), ids(viewModel))
        assertEquals(2, boardQueries.size)

        shrunk = true
        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()

        assertEquals(1, viewModel.state.value.currentPage)
        assertEquals(1, viewModel.state.value.totalPages)
        assertEquals(listOf(1, 2, 3), ids(viewModel))
    }

    @Test
    fun a_failed_board_read_surfaces_its_message_and_a_retry_reads_again() = runTest(mainDispatcherRule.testDispatcher) {
        var failing = true
        stubBoard {
            if (failing) Result.failure(IllegalStateException("board down"))
            else Result.success(SeerrProcessingBoard(processing = rows(1..1)))
        }
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setFilter(SeerrRequestFilter.PROCESSING)
        advanceUntilIdle()
        assertEquals(RequestsLoadPhase.Failed("board down"), viewModel.state.value.loadPhase)

        failing = false
        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()
        assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertEquals(listOf(1), ids(viewModel))
    }

    // ── The issue tabs ────────────────────────────────────────────────────────

    @Test
    fun the_issue_tabs_are_read_page_by_page_newest_first() = runTest(mainDispatcherRule.testDispatcher) {
        stubIssues {
            Result.success(SeerrIssuePage(items = listOf(issue(1, tmdbId = 42)), totalResults = 25, totalPages = 3))
        }
        val viewModel = newViewModel()
        advanceUntilIdle()
        val listReads = requestSkips.size

        viewModel.showSection(RequestsSection.Issues(open = true))
        advanceUntilIdle()

        // Leaving the request list reads nothing more from it.
        assertEquals(listReads, requestSkips.size)
        assertEquals(
            listOf(IssueCall(take = 10, skip = 0, filter = "open", sort = SeerrRequestSort.ADDED.value)),
            issueCalls,
        )
        assertEquals(IssuesPhase.Ready(listOf(issue(1, tmdbId = 42))), viewModel.state.value.issues)
        assertEquals(25, viewModel.state.value.totalResults)
        assertEquals(3, viewModel.state.value.totalPages)
        // Issue rows enrich their title like request rows.
        assertEquals("Movie", viewModel.mediaInfo.value.getValue(42).title)

        viewModel.nextPage()
        advanceUntilIdle()
        assertEquals(IssueCall(take = 10, skip = 10, filter = "open", sort = SeerrRequestSort.ADDED.value), issueCalls.last())

        viewModel.showSection(RequestsSection.Issues(open = false))
        advanceUntilIdle()
        assertEquals(IssueCall(take = 10, skip = 0, filter = "resolved", sort = SeerrRequestSort.ADDED.value), issueCalls.last())
        assertEquals(1, viewModel.state.value.currentPage)
    }

    @Test
    fun a_failed_issue_read_shows_its_message_or_a_fallback_and_retries() = runTest(mainDispatcherRule.testDispatcher) {
        var answer: Result<SeerrIssuePage> = Result.failure(IllegalStateException("issues down"))
        stubIssues { answer }
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.showSection(RequestsSection.Issues())
        advanceUntilIdle()
        assertEquals(IssuesPhase.Failed("issues down"), viewModel.state.value.issues)
        // The section failure rides IssuesPhase; the main slot settles Ready.
        assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)

        // A failure with no text of its own still names the tab.
        answer = Result.failure(IllegalStateException())
        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()
        assertEquals(IssuesPhase.Failed("Failed to load issues"), viewModel.state.value.issues)

        answer = Result.success(SeerrIssuePage(items = listOf(issue(1))))
        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()
        assertEquals(IssuesPhase.Ready(listOf(issue(1))), viewModel.state.value.issues)
    }

    @Test
    fun landing_on_the_issue_section_drops_the_request_rows_before_its_read() = runTest(mainDispatcherRule.testDispatcher) {
        stubRequests { Result.success(page(listOf(item(1)))) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        assertEquals(listOf(1), ids(viewModel))

        var read = false
        stubIssues {
            read = true
            Result.success(SeerrIssuePage())
        }

        viewModel.showSection(RequestsSection.Issues())

        assertTrue(ids(viewModel).isEmpty())
        assertFalse(read)
        advanceUntilIdle()
        assertTrue(read)
    }

    @Test
    fun a_filter_chip_leaves_the_section_and_reads_the_list_under_that_filter() = runTest(mainDispatcherRule.testDispatcher) {
        stubIssues { Result.success(SeerrIssuePage(items = listOf(issue(1)))) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.showSection(RequestsSection.Issues())
        advanceUntilIdle()
        assertEquals(IssuesPhase.Ready(listOf(issue(1))), viewModel.state.value.issues)

        viewModel.setFilter(SeerrRequestFilter.APPROVED)
        advanceUntilIdle()

        assertNull(viewModel.state.value.section)
        assertEquals(IssuesPhase.Ready(), viewModel.state.value.issues)
        assertEquals(SeerrRequestFilter.APPROVED.value, listCalls.last().filter)
    }

    // ── The history window ────────────────────────────────────────────────────

    @Test
    fun the_history_section_reads_the_window_once_and_pages_in_memory() = runTest(mainDispatcherRule.testDispatcher) {
        val entries = historyRows(12)
        coEvery { historyReader.load() } returns Result.success(entries)
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.showSection(RequestsSection.History)
        advanceUntilIdle()

        assertEquals(HistoryPhase.Ready(entries), viewModel.state.value.history)
        assertEquals(12, viewModel.state.value.totalResults)
        assertEquals(2, viewModel.state.value.totalPages)
        assertEquals(entries.take(10), viewModel.state.value.historyPage())

        viewModel.nextPage()
        advanceUntilIdle()
        assertEquals(entries.drop(10), viewModel.state.value.historyPage())
        coVerify(exactly = 1) { historyReader.load() }
        coVerify(exactly = 0) { boardLoader.load(any()) }
    }

    @Test
    fun a_failed_history_read_shows_its_message_or_a_fallback() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { historyReader.load() } returns Result.failure(IllegalStateException("radarr down"))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.showSection(RequestsSection.History)
        advanceUntilIdle()
        assertEquals(HistoryPhase.Failed("radarr down"), viewModel.state.value.history)
        assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertTrue(viewModel.state.value.historyPage().isEmpty())

        coEvery { historyReader.load() } returns Result.failure(IllegalStateException())
        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()
        assertEquals(HistoryPhase.Failed("Failed to load history"), viewModel.state.value.history)
    }

    // ── The orphaned mark ─────────────────────────────────────────────────────

    @Test
    fun filtered_rows_the_orphan_lookup_flags_are_marked() = runTest(mainDispatcherRule.testDispatcher) {
        stubRequests { Result.success(page(listOf(item(1), item(2), item(3)))) }
        coEvery { boardLoader.orphanedIds(any()) } returns setOf(2)
        val viewModel = newViewModel()
        advanceUntilIdle()

        assertEquals(mapOf(2 to RequestNote.Orphaned), viewModel.state.value.notes)
    }

    @Test
    fun an_orphan_answer_for_a_list_left_behind_is_dropped() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Set<Int>>()
        coEvery { boardLoader.orphanedIds(any()) } coAnswers { gate.await() }
        stubRequests { Result.success(page(listOf(item(1), item(2)))) }
        val viewModel = newViewModel()
        advanceUntilIdle() // the read landed; the lookup is parked

        viewModel.showSection(RequestsSection.History)
        runCurrent()
        gate.complete(setOf(2))
        advanceUntilIdle()

        assertTrue(viewModel.state.value.notes.isEmpty())
    }

    // ── The stale-landing rule ────────────────────────────────────────────────

    @Test
    fun a_list_read_landing_after_the_tab_moved_is_discarded_and_the_tab_read() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Result<SeerrRequestPage>>()
        var parked = true
        stubRequests { if (parked) gate.await() else Result.success(page(listOf(item(99)))) }
        stubIssues { Result.success(SeerrIssuePage(items = listOf(issue(5)))) }
        val viewModel = newViewModel()
        advanceUntilIdle() // the init read parks on the gate; the debounce echo hits the guard

        viewModel.showSection(RequestsSection.Issues())
        advanceUntilIdle() // the tab's own read hits the same guard
        assertEquals(listOf(0), requestSkips)
        assertTrue(issueCalls.isEmpty())
        // The init read is still in flight over an empty list: Loading.
        assertEquals(RequestsLoadPhase.Loading, viewModel.state.value.loadPhase)

        parked = false
        gate.complete(Result.success(page(listOf(item(1)))))
        advanceUntilIdle()

        // The stale rows never render under the Issues tab; the tab is read.
        assertTrue(ids(viewModel).isEmpty())
        assertEquals(IssuesPhase.Ready(listOf(issue(5))), viewModel.state.value.issues)
        assertEquals(listOf(0), requestSkips)
        assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)
    }

    @Test
    fun an_issue_read_landing_after_a_filter_chip_tap_is_discarded_and_the_list_read() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Result<SeerrIssuePage>>()
        stubIssues { gate.await() }
        stubRequests { Result.success(page(listOf(item(7)))) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        val listReads = requestSkips.size

        viewModel.showSection(RequestsSection.Issues())
        runCurrent() // the tab's read parks
        viewModel.setFilter(SeerrRequestFilter.APPROVED)
        advanceUntilIdle() // the chip's own read hits the guard
        assertNull(viewModel.state.value.section)
        assertEquals(listReads, requestSkips.size)

        gate.complete(Result.success(SeerrIssuePage(items = listOf(issue(5)))))
        advanceUntilIdle()

        assertEquals(IssuesPhase.Ready(), viewModel.state.value.issues)
        assertEquals(listOf(7), ids(viewModel))
        assertEquals(listReads + 1, requestSkips.size)
        assertEquals(SeerrRequestFilter.APPROVED.value, listCalls.last().filter)
    }

    @Test
    fun a_board_read_landing_after_a_sort_change_is_discarded_and_sorted_again() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Result<SeerrProcessingBoard>>()
        var parked = true
        stubBoard { if (parked) gate.await() else Result.success(SeerrProcessingBoard(processing = rows(9..9))) }
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setFilter(SeerrRequestFilter.PROCESSING)
        runCurrent() // the board read parks
        viewModel.setSort(SeerrRequestSort.MODIFIED)
        advanceUntilIdle() // the sorted read hits the guard
        assertEquals(1, boardQueries.size)

        parked = false
        gate.complete(Result.success(SeerrProcessingBoard(processing = rows(1..2))))
        advanceUntilIdle()

        assertEquals(2, boardQueries.size)
        assertEquals(SeerrRequestSort.MODIFIED.value, boardQueries.last().sort)
        assertEquals(listOf(9), ids(viewModel))
    }

    @Test
    fun a_page_read_landing_after_a_prev_tap_is_discarded_and_the_page_read() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        stubRequests { skip ->
            if (skip == 20) gate.await()
            Result.success(SeerrRequestPage(totalResults = 30, totalPages = 3, items = listOf(item(skip / 10 + 1))))
        }
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.nextPage()
        advanceUntilIdle()
        viewModel.nextPage()
        runCurrent() // the page-3 read parks
        assertEquals(listOf(0, 0, 10, 20), requestSkips)
        // The page-3 read is in flight over page 2's rows: Refreshing.
        assertEquals(RequestsLoadPhase.Refreshing, viewModel.state.value.loadPhase)

        viewModel.prevPage() // its own read hits the guard
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.currentPage)

        gate.complete(Unit)
        advanceUntilIdle()

        // The page-3 rows never render under a pager reading 2: page 2 is read.
        assertEquals(listOf(0, 0, 10, 20, 10), requestSkips)
        assertEquals(2, viewModel.state.value.currentPage)
        assertEquals(listOf(2), ids(viewModel))
        assertEquals(RequestsLoadPhase.Ready, viewModel.state.value.loadPhase)
    }

    @Test
    fun a_refresh_of_the_request_list_lands_on_page_one() = runTest(mainDispatcherRule.testDispatcher) {
        stubRequests { skip ->
            Result.success(SeerrRequestPage(totalResults = 30, totalPages = 3, items = listOf(item(skip / 10 + 1))))
        }
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.nextPage()
        advanceUntilIdle()
        viewModel.nextPage()
        advanceUntilIdle()
        assertEquals(3, viewModel.state.value.currentPage)

        viewModel.loadRequests(refresh = true)
        advanceUntilIdle()

        assertEquals(1, viewModel.state.value.currentPage)
        assertEquals(listOf(1), ids(viewModel))
        assertEquals(listOf(0, 0, 10, 20, 0), requestSkips)
    }

    // ── Approve with options ──────────────────────────────────────────────────

    @Test
    fun the_sheet_reads_the_services_and_no_users_for_a_non_administrator() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<SeerrServiceDetailsResult>()
        coEvery { requestDelegate.fetchServiceDetails("movie") } coAnswers { gate.await() }
        currentUserFlow.value = SeerrCurrentUser(id = 3, displayName = "Requester")
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.openApproveOptions(item(5))
        runCurrent()
        assertEquals(ApproveOptionsSlot.Loading(item(5)), viewModel.state.value.approveOptions)

        val radarr = SeerrRadarrServiceDetail(id = 4, name = "Radarr")
        gate.complete(SeerrServiceDetailsResult(radarrServers = listOf(radarr)))
        advanceUntilIdle()

        assertEquals(ApproveOptionsSlot.Ready(item(5), radarrServers = listOf(radarr)), viewModel.state.value.approveOptions)
        coVerify(exactly = 0) { requestSupport.getUsers(any()) }
    }

    @Test
    fun an_administrators_sheet_also_reads_the_users() = runTest(mainDispatcherRule.testDispatcher) {
        currentUserFlow.value = SeerrCurrentUser(
            id = 1,
            displayName = "Admin",
            permissions = SeerrCurrentUser.PERMISSION_ADMIN,
        )
        coEvery { requestDelegate.fetchServiceDetails(any()) } returns SeerrServiceDetailsResult()
        val requester = SeerrUser(id = 9, username = "requester")
        coEvery { requestSupport.getUsers(1000) } returns Result.success(listOf(requester))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.openApproveOptions(item(5))
        advanceUntilIdle()

        assertEquals(
            ApproveOptionsSlot.Ready(item(5), users = listOf(requester)),
            viewModel.state.value.approveOptions,
        )
    }

    @Test
    fun a_service_read_landing_after_the_sheet_closed_is_dropped() = runTest(mainDispatcherRule.testDispatcher) {
        val gate = CompletableDeferred<SeerrServiceDetailsResult>()
        coEvery { requestDelegate.fetchServiceDetails(any()) } coAnswers { gate.await() }
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.openApproveOptions(item(5))
        runCurrent()
        viewModel.dismissApproveOptions()
        gate.complete(SeerrServiceDetailsResult(radarrServers = listOf(SeerrRadarrServiceDetail(id = 4))))
        advanceUntilIdle()

        assertEquals(ApproveOptionsSlot.Closed, viewModel.state.value.approveOptions)
    }

    @Test
    fun approving_with_options_closes_the_sheet_before_the_command_dispatches() = runTest(mainDispatcherRule.testDispatcher) {
        val options = SeerrApproveOptions(serverId = 4, userId = 9)
        val gate = CompletableDeferred<Result<Unit>>()
        coEvery { requestApprover.approve(5, options) } coAnswers { gate.await() }
        coEvery { requestDelegate.fetchServiceDetails(any()) } returns SeerrServiceDetailsResult()
        stubRequests { Result.success(page(listOf(item(5)))) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.openApproveOptions(item(5))
        advanceUntilIdle()

        viewModel.approveWithOptions(item(5), options)
        assertEquals(ApproveOptionsSlot.Closed, viewModel.state.value.approveOptions)

        runCurrent() // the command parks
        assertTrue(viewModel.state.value.actionInProgress)
        assertEquals(ApproveOptionsSlot.Closed, viewModel.state.value.approveOptions)

        gate.complete(Result.success(Unit))
        advanceUntilIdle()

        coVerify(exactly = 1) { requestApprover.approve(5, options) }
        assertFalse(viewModel.state.value.actionInProgress)
    }

    @Test
    fun a_failed_approve_with_options_surfaces_its_message() = runTest(mainDispatcherRule.testDispatcher) {
        val options = SeerrApproveOptions(serverId = 4)
        coEvery { requestApprover.approve(5, options) } returns Result.failure(IllegalStateException("quota spent"))
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.approveWithOptions(item(5), options)
        advanceUntilIdle()

        assertEquals("quota spent", viewModel.state.value.actionError)
        assertFalse(viewModel.state.value.actionInProgress)
    }

    // ── The issue thread ──────────────────────────────────────────────────────

    @Test
    fun opening_an_issue_shows_its_thread_and_a_comment_reloads_the_tab() = runTest(mainDispatcherRule.testDispatcher) {
        val thread = SeerrIssue(
            id = 3,
            status = SeerrIssueStatus.OPEN,
            message = "Broken",
            comments = listOf(
                SeerrIssueComment(id = 1, message = "Broken"),
                SeerrIssueComment(id = 2, message = "Same here"),
            ),
        )
        coEvery { issueTracker.getIssue(3) } returns Result.success(thread)
        coEvery { issueTracker.commentOnIssue(3, "Fixed?") } returns Result.success(Unit)
        stubIssues { Result.success(SeerrIssuePage(items = listOf(issue(3, tmdbId = 42)))) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.showSection(RequestsSection.Issues())
        advanceUntilIdle()
        val readsBefore = issueCalls.size

        viewModel.openIssue(issue(3, tmdbId = 42))
        advanceUntilIdle()

        // Opening reads the thread — not the list — and enriches its title.
        assertEquals(thread, viewModel.issueThread.value?.issue)
        assertEquals(readsBefore, issueCalls.size)
        assertEquals("Movie", viewModel.mediaInfo.value.getValue(42).title)

        viewModel.commentOnIssue("  Fixed? ")
        advanceUntilIdle()

        coVerify(exactly = 1) { issueTracker.commentOnIssue(3, "Fixed?") }
        assertEquals(readsBefore + 1, issueCalls.size) // the tab reloaded behind the thread
        coVerify(exactly = 2) { issueTracker.getIssue(3) } // and the thread re-read

        viewModel.dismissIssue()
        assertNull(viewModel.issueThread.value)
    }

    @Test
    fun closing_an_issue_from_the_thread_posts_resolved_and_reloads_the_tab() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { issueTracker.getIssue(3) } returns Result.success(
            SeerrIssue(id = 3, status = SeerrIssueStatus.OPEN, message = "Broken"),
        )
        coEvery { issueTracker.setIssueStatus(3, false) } returns Result.success(Unit)
        stubIssues { Result.success(SeerrIssuePage(items = listOf(issue(3)))) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.showSection(RequestsSection.Issues())
        advanceUntilIdle()
        viewModel.openIssue(issue(3))
        advanceUntilIdle()
        val readsBefore = issueCalls.size

        viewModel.setIssueOpen(false)
        advanceUntilIdle()

        coVerify(exactly = 1) { issueTracker.setIssueStatus(3, false) }
        assertEquals(readsBefore + 1, issueCalls.size)
    }
}

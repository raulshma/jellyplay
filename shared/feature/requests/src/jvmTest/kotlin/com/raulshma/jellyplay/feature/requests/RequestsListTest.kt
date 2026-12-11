package com.raulshma.jellyplay.feature.requests

import com.raulshma.jellyplay.core.model.arr.ArrDownloadOutcome
import com.raulshma.jellyplay.core.model.arr.ArrHistoryEntry
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.SeerrComingSoonWait
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestMedia
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_arr_status_imported
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_coming_soon_subtitle
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_coming_soon_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_history_subtitle
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_history_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_issues_open_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_issues_resolved_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_issues_subtitle
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_subtitle
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_empty_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_history_import_failed
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_history_partial
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_note_airs
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_note_digital
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_note_in_theaters
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_note_releases
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins what the requests screen's list area derives from [RequestsUiState]
 * ([RequestsList.kt]): the row count, phase, failure and empty copy of
 * whichever list is showing, the filter bar's options row, and the labels the
 * Coming Soon and history rows carry.
 */
class RequestsListTest {

    private fun item(id: Int) = SeerrRequestItem(
        id = id,
        type = "movie",
        createdAt = "2031-01-01T00:00:00.000Z",
        updatedAt = "2031-01-01T00:00:00.000Z",
        media = SeerrRequestMedia(tmdbId = 100 + id),
    )

    private fun issue(id: Int) = SeerrIssue(id = id)

    private fun historyRow(key: String) = ArrHistoryEntry(
        key = key,
        service = ArrServiceKind.RADARR,
        outcome = ArrDownloadOutcome.IMPORTED,
        title = "Movie $key",
        dateUtc = null,
    )

    private fun releases(
        sortDate: LocalDate?,
        nextAirDate: String?,
        digitalReleaseDate: String?,
        theatricalReleaseDate: String?,
    ) = RequestNote.Releases(sortDate, nextAirDate, digitalReleaseDate, theatricalReleaseDate)

    // ── row count ─────────────────────────────────────────────────────────────

    @Test
    fun `the row count is the showing list's`() {
        val requests = (1..3).map(::item)
        assertEquals(3, RequestsUiState(requests = requests).rowCount())
        // The board halves page through the same field.
        assertEquals(3, RequestsUiState(requests = requests, section = RequestsSection.ComingSoon).rowCount())
        assertEquals(
            2,
            RequestsUiState(
                section = RequestsSection.Issues(),
                issues = IssuesPhase.Ready(listOf(issue(1), issue(2))),
            ).rowCount(),
        )
        assertEquals(0, RequestsUiState(section = RequestsSection.Issues(), issues = IssuesPhase.Failed("boom")).rowCount())
    }

    @Test
    fun `the history page counts its share of the window`() {
        val rows = (1..25).map { historyRow("row-$it") }
        val window = RequestsUiState(section = RequestsSection.History, history = HistoryPhase.Ready(rows))

        assertEquals(10, window.rowCount())
        assertEquals(5, window.copy(currentPage = 3).rowCount())
        // A page past the window's end holds nothing.
        assertEquals(0, window.copy(currentPage = 4).rowCount())
        // The window is sliced, never re-read: page 3 is the last five rows.
        assertEquals(rows.drop(20), window.copy(currentPage = 3).historyPage())
    }

    // ── phase and failure ─────────────────────────────────────────────────────

    @Test
    fun `the list area shows loading, failure, empty or the rows - rows already on screen stay`() {
        val rows = listOf(item(1))
        assertEquals(RequestsListPhase.LOADING, RequestsUiState(loadPhase = RequestsLoadPhase.Loading).listPhase())
        assertEquals(RequestsListPhase.LOADING, RequestsUiState(loadPhase = RequestsLoadPhase.Refreshing).listPhase())
        assertEquals(
            RequestsListPhase.ROWS,
            RequestsUiState(loadPhase = RequestsLoadPhase.Loading, requests = rows).listPhase(),
        )
        assertEquals(
            RequestsListPhase.ROWS,
            RequestsUiState(loadPhase = RequestsLoadPhase.Refreshing, requests = rows).listPhase(),
        )
        assertEquals(RequestsListPhase.FAILED, RequestsUiState(loadPhase = RequestsLoadPhase.Failed("boom")).listPhase())
        // A failure over live rows stays invisible behind them — preserved
        // exactly; surfacing it is a separate declared fix.
        assertEquals(
            RequestsListPhase.ROWS,
            RequestsUiState(loadPhase = RequestsLoadPhase.Failed("boom"), requests = rows).listPhase(),
        )
        // A message-less Failed reads as Ready: the former `error = null`
        // fell through to the empty face (and the loaders mint no Failed
        // for a null-message failure) — EMPTY here, not FAILED.
        assertEquals(RequestsListPhase.EMPTY, RequestsUiState(loadPhase = RequestsLoadPhase.Failed(null)).listPhase())
        assertEquals(RequestsListPhase.EMPTY, RequestsUiState().listPhase())
    }

    @Test
    fun `the pull indicator shows only for a refreshing load over rows`() {
        val rows = listOf(item(1))
        assertTrue(RequestsUiState(loadPhase = RequestsLoadPhase.Refreshing, requests = rows).pullRefreshing())
        assertFalse(RequestsUiState(loadPhase = RequestsLoadPhase.Refreshing).pullRefreshing())
        assertFalse(RequestsUiState(loadPhase = RequestsLoadPhase.Loading, requests = rows).pullRefreshing())
        assertFalse(RequestsUiState(requests = rows).pullRefreshing())
        assertFalse(RequestsUiState(loadPhase = RequestsLoadPhase.Failed("boom"), requests = rows).pullRefreshing())
    }

    @Test
    fun `a section reports its own read's failure, the request list its error`() {
        val issues = RequestsUiState(section = RequestsSection.Issues(), issues = IssuesPhase.Failed("no issues"))
        assertEquals("no issues", issues.listFailure())
        assertEquals(RequestsListPhase.FAILED, issues.listPhase())

        val history = RequestsUiState(section = RequestsSection.History, history = HistoryPhase.Failed("no history"))
        assertEquals("no history", history.listFailure())

        assertEquals("boom", RequestsUiState(loadPhase = RequestsLoadPhase.Failed("boom")).listFailure())
        assertNull(RequestsUiState(loadPhase = RequestsLoadPhase.Failed(null)).listFailure())
        assertNull(RequestsUiState().listFailure())
    }

    // ── empty copy ────────────────────────────────────────────────────────────

    @Test
    fun `every list has its own empty copy`() {
        assertEquals(
            RequestsEmptyCopy(Res.string.requests_empty_title, Res.string.requests_empty_subtitle),
            RequestsUiState().emptyCopy(),
        )
        assertEquals(
            RequestsEmptyCopy(Res.string.requests_empty_coming_soon_title, Res.string.requests_empty_coming_soon_subtitle),
            RequestsUiState(section = RequestsSection.ComingSoon).emptyCopy(),
        )
        assertEquals(
            RequestsEmptyCopy(Res.string.requests_empty_issues_open_title, Res.string.requests_empty_issues_subtitle),
            RequestsUiState(section = RequestsSection.Issues()).emptyCopy(),
        )
        assertEquals(
            RequestsEmptyCopy(Res.string.requests_empty_issues_resolved_title, Res.string.requests_empty_issues_subtitle),
            RequestsUiState(section = RequestsSection.Issues(open = false)).emptyCopy(),
        )
        assertEquals(
            RequestsEmptyCopy(Res.string.requests_empty_history_title, Res.string.requests_empty_history_subtitle),
            RequestsUiState(section = RequestsSection.History).emptyCopy(),
        )
    }

    // ── filter bar ────────────────────────────────────────────────────────────

    @Test
    fun `the filter bar's options follow the section showing`() {
        assertEquals(RequestsBarRow.FILTERS, RequestsBarRow.of(null))
        assertEquals(RequestsBarRow.COMING_SOON, RequestsBarRow.of(RequestsSection.ComingSoon))
        assertEquals(RequestsBarRow.ISSUE_TABS, RequestsBarRow.of(RequestsSection.Issues()))
        assertEquals(RequestsBarRow.NONE, RequestsBarRow.of(RequestsSection.History))

        assertTrue(RequestsBarRow.FILTERS.searchable)
        assertTrue(RequestsBarRow.COMING_SOON.searchable)
        assertFalse(RequestsBarRow.ISSUE_TABS.searchable)
        assertFalse(RequestsBarRow.NONE.searchable)
    }

    @Test
    fun `the request lists carry the action error, the sections do not`() {
        assertTrue(RequestsSource.FILTERED.listsRequests)
        assertTrue(RequestsSource.PROCESSING.listsRequests)
        assertTrue(RequestsSource.COMING_SOON.listsRequests)
        assertFalse(RequestsSource.ISSUES.listsRequests)
        assertFalse(RequestsSource.HISTORY.listsRequests)
    }

    // ── Coming Soon release line ──────────────────────────────────────────────

    @Test
    fun `a coming soon row's release line is the board's own wait over its dates`() {
        val today = LocalDate(2031, 5, 1)

        assertEquals(
            SeerrComingSoonWait.NextAir(LocalDate(2031, 6, 1)),
            releaseWait(releases(LocalDate(2031, 6, 1), "2031-06-01", null, null), "tv", today),
        )
        assertEquals(
            SeerrComingSoonWait.Premiere(LocalDate(2031, 6, 1)),
            releaseWait(releases(LocalDate(2031, 6, 1), null, "2031-08-01", "2031-06-01"), "movie", today),
        )
        assertEquals(
            SeerrComingSoonWait.Digital(LocalDate(2031, 8, 1)),
            releaseWait(releases(LocalDate(2031, 8, 1), null, "2031-08-01", "2031-04-01"), "movie", today),
        )
        assertEquals(
            SeerrComingSoonWait.InTheaters,
            releaseWait(releases(null, null, null, "2031-04-01"), "movie", today),
        )
        assertNull(releaseWait(releases(null, null, "2031-04-01", "2031-03-01"), "movie", today))
    }

    @Test
    fun `each wait has its wording`() {
        val date = LocalDate(2031, 6, 1)
        assertEquals(Res.string.requests_note_airs, SeerrComingSoonWait.NextAir(date).resource())
        assertEquals(Res.string.requests_note_releases, SeerrComingSoonWait.Premiere(date).resource())
        assertEquals(Res.string.requests_note_digital, SeerrComingSoonWait.Digital(date).resource())
        assertEquals(Res.string.requests_note_in_theaters, SeerrComingSoonWait.InTheaters.resource())
    }

    // ── history rows ──────────────────────────────────────────────────────────

    @Test
    fun `a history row's outcome reads imported, partially imported or failed`() {
        assertEquals(
            Res.string.requests_arr_status_imported,
            historyRow("a").copy(outcome = ArrDownloadOutcome.IMPORTED).outcomeLabelRes(),
        )
        assertEquals(
            Res.string.requests_history_partial,
            historyRow("b").copy(outcome = ArrDownloadOutcome.PARTIAL).outcomeLabelRes(),
        )
        assertEquals(
            Res.string.requests_history_import_failed,
            historyRow("c").copy(outcome = ArrDownloadOutcome.FAILED).outcomeLabelRes(),
        )
    }

    @Test
    fun `a history row says where in the title it landed`() {
        // A movie: its year, or nothing.
        assertEquals("1999", historyRow("m").copy(year = 1999).let(::historyEpisodeLabel))
        assertNull(historyRow("m").let(::historyEpisodeLabel))

        // An episode, a folded season pack and a bare season — the one SxxExx derivation.
        assertEquals("S1E2", historyRow("e").copy(seasonNumber = 1, episodeNumber = 2).let(::historyEpisodeLabel))
        assertEquals(
            "S2E3–E5",
            historyRow("p").copy(seasonNumber = 2, firstEpisode = 3, lastEpisode = 5).let(::historyEpisodeLabel),
        )
        assertEquals("S4", historyRow("s").copy(seasonNumber = 4).let(::historyEpisodeLabel))
    }

    @Test
    fun `only an absolute poster path is an image source`() {
        assertEquals("https://media.example/poster.jpg", absoluteHttpUrl("https://media.example/poster.jpg"))
        assertEquals("http://media.example/poster.jpg", absoluteHttpUrl("http://media.example/poster.jpg"))
        // The bare filesystem path the *arr clients return for some rows.
        assertNull(absoluteHttpUrl("/config/posters/tv123.jpg"))
        assertNull(absoluteHttpUrl(""))
        assertNull(absoluteHttpUrl(null))
    }
}

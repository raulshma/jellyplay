package com.raulshma.jellyplay.feature.requests

import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingRow
import com.raulshma.jellyplay.core.model.SelectionState
import com.raulshma.jellyplay.core.model.arr.ArrDownloadOutcome
import com.raulshma.jellyplay.core.model.arr.ArrHistoryEntry
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestMedia
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSort
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The moderation-section algebra of [RequestsUiState] (RequestsSections.kt)
 * — which list a state shows, what a section switch clears, what a list
 * read must still match to land, and the in-memory paging the board halves
 * and the history window slice with. Pure, so the rules are pinnable
 * without the VM.
 */
class RequestsSectionsTest {

    @Test
    fun the_source_is_the_section_first_then_the_processing_filter() {
        assertEquals(RequestsSource.FILTERED, RequestsUiState().source())
        assertEquals(
            RequestsSource.PROCESSING,
            RequestsUiState(filter = SeerrRequestFilter.PROCESSING).source(),
        )
        assertEquals(RequestsSource.COMING_SOON, RequestsUiState(section = RequestsSection.ComingSoon).source())
        assertEquals(RequestsSource.HISTORY, RequestsUiState(section = RequestsSection.History).source())
        // A section wins over the filter it was left on.
        assertEquals(
            RequestsSource.ISSUES,
            RequestsUiState(section = RequestsSection.Issues(), filter = SeerrRequestFilter.PROCESSING).source(),
        )
    }

    @Test
    fun only_the_request_list_and_the_issue_list_are_fetched_page_by_page() {
        assertEquals(
            setOf(RequestsSource.FILTERED, RequestsSource.ISSUES),
            RequestsSource.entries.filter { it.isServerPaged }.toSet(),
        )
    }

    @Test
    fun landing_on_a_section_resets_the_pager_and_the_selection() {
        val picked = RequestsUiState(
            currentPage = 4,
            totalPages = 9,
            totalResults = 85,
            selection = SelectionState<Int>().toggled(7),
        )

        val landed = picked.withSection(RequestsSection.History)

        assertEquals(RequestsSection.History, landed.section)
        assertEquals(1, landed.currentPage)
        assertFalse(landed.selectionMode)
        // Leaving a section for the request list resets the same two.
        val back = landed.copy(currentPage = 3, selection = SelectionState<Int>().toggled(1)).withSection(null)
        assertNull(back.section)
        assertEquals(1, back.currentPage)
        assertFalse(back.selectionMode)
    }

    @Test
    fun the_issue_and_history_sections_drop_the_request_rows_left_behind() {
        val listed = RequestsUiState(
            requests = listOf(item(1)),
            notes = mapOf(1 to RequestNote.Orphaned),
            totalResults = 30,
            totalPages = 3,
            currentPage = 2,
        )

        for (section in listOf(RequestsSection.Issues(), RequestsSection.History)) {
            val landed = listed.withSection(section)

            assertTrue(landed.requests.isEmpty(), "$section still lists requests")
            assertTrue(landed.notes.isEmpty(), "$section still carries notes")
            assertEquals(0, landed.totalResults)
            assertEquals(1, landed.totalPages)
        }
    }

    @Test
    fun leaving_the_issue_and_history_sections_drops_their_rows() {
        val onIssues = RequestsUiState(
            section = RequestsSection.Issues(),
            issues = IssuesPhase.Failed("boom"),
            history = HistoryPhase.Ready(listOf(historyRow("h1"))),
        )

        val back = onIssues.withSection(null)

        assertEquals(IssuesPhase.Ready(), back.issues)
        assertEquals(HistoryPhase.Ready(), back.history)
    }

    @Test
    fun the_read_key_names_the_list_its_tab_its_axes_and_its_page() {
        val base = RequestsUiState(filter = SeerrRequestFilter.APPROVED, currentPage = 3)
        assertEquals(RequestsReadKey(RequestsSource.FILTERED, null, base.filters, 3), base.readKey())

        // The issue tab is part of the key: open and resolved are two reads.
        assertNotEquals(
            RequestsUiState(section = RequestsSection.Issues(open = true)).readKey(),
            RequestsUiState(section = RequestsSection.Issues(open = false)).readKey(),
        )
        // So are the filter axes and the page.
        assertNotEquals(base.readKey(), base.copy(sort = SeerrRequestSort.MODIFIED).readKey())
        assertNotEquals(base.readKey(), base.copy(searchQuery = "dune").readKey())
        assertNotEquals(base.readKey(), base.copy(currentPage = 4).readKey())
        // And the Processing board is its own list, not the request list.
        assertNotEquals(base.readKey(), base.copy(filter = SeerrRequestFilter.PROCESSING).readKey())
    }

    @Test
    fun the_page_count_never_drops_below_one_and_rounds_up() {
        assertEquals(1, pageCount(0, 10))
        assertEquals(1, pageCount(10, 10))
        assertEquals(2, pageCount(11, 10))
    }

    @Test
    fun a_page_is_numbered_from_one_and_empty_past_the_end() {
        val rows = (1..25).toList()

        assertEquals((1..10).toList(), rows.pageAt(1, 10))
        assertEquals((11..20).toList(), rows.pageAt(2, 10))
        assertEquals(listOf(21, 22, 23, 24, 25), rows.pageAt(3, 10))
        assertTrue(rows.pageAt(4, 10).isEmpty())
    }

    @Test
    fun release_notes_carry_each_coming_soon_row_dates_by_request_id() {
        val dated = SeerrProcessingRow(
            request = item(1),
            sortDate = LocalDate(2031, 5, 1),
            theatricalReleaseDate = "2031-05-01",
        )
        val undated = SeerrProcessingRow(request = item(2))

        val notes = listOf(dated, undated).releaseNotes()

        assertEquals(setOf(1, 2), notes.keys)
        assertEquals(RequestNote.Releases(LocalDate(2031, 5, 1), null, null, "2031-05-01"), notes.getValue(1))
        assertEquals(RequestNote.Releases(null, null, null, null), notes.getValue(2))
    }

    @Test
    fun the_history_page_slices_the_window_that_was_read() {
        val rows = (1..12).map { historyRow("h$it") }
        val state = RequestsUiState(section = RequestsSection.History, history = HistoryPhase.Ready(rows))

        assertEquals(rows.take(10), state.historyPage())
        assertEquals(rows.drop(10), state.copy(currentPage = 2).historyPage())
        // A failed read, or none yet, lists nothing.
        assertTrue(state.copy(history = HistoryPhase.Failed("boom")).historyPage().isEmpty())
        assertTrue(RequestsUiState(section = RequestsSection.History).historyPage().isEmpty())
    }

    private fun item(id: Int) = SeerrRequestItem(
        id = id,
        type = "movie",
        media = SeerrRequestMedia(id = id, tmdbId = id),
    )

    private fun historyRow(key: String) = ArrHistoryEntry(
        key = key,
        service = ArrServiceKind.RADARR,
        outcome = ArrDownloadOutcome.IMPORTED,
        title = "Title $key",
        dateUtc = null,
    )
}

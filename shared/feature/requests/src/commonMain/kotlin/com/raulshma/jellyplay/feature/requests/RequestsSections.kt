package com.raulshma.jellyplay.feature.requests

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.SelectionState
import com.raulshma.jellyplay.core.model.arr.ArrHistoryEntry
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrUser
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingRow
import kotlinx.datetime.LocalDate

/**
 * The moderation sections of the requests screen — the lists that are not
 * the Seerr request list under a filter. [RequestsUiState.section] is null
 * on that list and one of these on a section.
 */
@Immutable
sealed interface RequestsSection {
    /** The approved rows with a future release — the other half of Processing. */
    data object ComingSoon : RequestsSection

    /** Every reported issue, [open] or resolved. */
    @Immutable
    data class Issues(val open: Boolean = true) : RequestsSection

    /** The merged *arr import / failure history. */
    data object History : RequestsSection
}

/** Which list a load reads from — the section first, then the request filter. */
internal enum class RequestsSource {
    /** The Seerr request list under a filter — server-paged. */
    FILTERED,

    /** Approved and queued in *arr, released or undated — the Processing half of the board. */
    PROCESSING,

    /** Approved with a future release — the other half of the board. */
    COMING_SOON,

    ISSUES,

    HISTORY,
    ;

    /** True for the lists whose pages are fetched one at a time; the others slice a window already in memory. */
    val isServerPaged: Boolean
        get() = this == FILTERED || this == ISSUES

    /** True for the lists of request rows — the lists the request actions act on and report against. */
    val listsRequests: Boolean
        get() = this != ISSUES && this != HISTORY
}

/**
 * The list behind the screen: [RequestsUiState.section] when one is showing,
 * otherwise the request list — board-backed on the Processing filter, whose
 * rows the reference splits into Processing and Coming Soon client-side.
 */
internal fun RequestsUiState.source(): RequestsSource = when (val section = section) {
    RequestsSection.ComingSoon -> RequestsSource.COMING_SOON
    is RequestsSection.Issues -> RequestsSource.ISSUES
    RequestsSection.History -> RequestsSource.HISTORY
    null -> if (filter == SeerrRequestFilter.PROCESSING) RequestsSource.PROCESSING else RequestsSource.FILTERED
}

/**
 * Copy landed on [section]: page 1, the bulk selection cleared, and the rows
 * of the list left behind dropped — a section never shows another list's
 * rows while its own load, and no request sheet projects against a section
 * that lists none.
 */
internal fun RequestsUiState.withSection(section: RequestsSection?): RequestsUiState {
    val landed = copy(section = section, currentPage = 1, selection = SelectionState())
    return when (landed.source()) {
        RequestsSource.ISSUES, RequestsSource.HISTORY ->
            landed.copy(requests = emptyList(), notes = emptyMap(), totalResults = 0, totalPages = 1)
        else -> landed.copy(issues = IssuesPhase.Ready(), history = HistoryPhase.Ready())
    }
}

/**
 * What a list read must still match when it lands: the list showing, the
 * axes it was asked under, and its page. A landing that no longer matches is
 * discarded (the ViewModel's stale-load rule) — the guard drops the load a
 * chip, tab or page change asks for while another is in flight, and the
 * in-flight one must not answer for a selection that moved.
 */
internal data class RequestsReadKey(
    val source: RequestsSource,
    /** The issue tab showing; null on every other list. */
    val openIssues: Boolean? = null,
    val filters: RequestsFilterState,
    val page: Int,
)

internal fun RequestsUiState.readKey(): RequestsReadKey = RequestsReadKey(
    source = source(),
    openIssues = (section as? RequestsSection.Issues)?.open,
    filters = filters,
    page = currentPage,
)

/** Pages of [pageSize] it takes to show [count] rows — never fewer than one. */
internal fun pageCount(count: Int, pageSize: Int): Int = maxOf(1, (count + pageSize - 1) / pageSize)

/** The rows of [pageSize] one page holds, numbered from 1. */
internal fun <T> List<T>.pageAt(page: Int, pageSize: Int): List<T> =
    drop((page - 1) * pageSize).take(pageSize)

/**
 * A moderation mark on one request row. [Orphaned] — approved, past the
 * grace period and missing from every *arr instance. [Releases] — when a
 * Coming Soon row releases.
 */
@Immutable
sealed interface RequestNote {
    data object Orphaned : RequestNote

    @Immutable
    data class Releases(
        /** What the row sorts by; null when undated. */
        val sortDate: LocalDate?,
        val nextAirDate: String?,
        val digitalReleaseDate: String?,
        val theatricalReleaseDate: String?,
    ) : RequestNote
}

/**
 * The issue list's rows or the read's failure. Loading is the screen-wide
 * [RequestsUiState.isLoading] — one list load runs at a time, whichever list
 * it reads — and the pager fields sit on the ui state like every list's.
 */
@Immutable
sealed interface IssuesPhase {
    @Immutable
    data class Ready(val items: List<SeerrIssue> = emptyList()) : IssuesPhase

    @Immutable
    data class Failed(val message: String) : IssuesPhase
}

/** The history window — every row at once, paged in memory — or the read's failure. */
@Immutable
sealed interface HistoryPhase {
    @Immutable
    data class Ready(val rows: List<ArrHistoryEntry> = emptyList()) : HistoryPhase

    @Immutable
    data class Failed(val message: String) : HistoryPhase
}

/**
 * The approve-with-options sheet: which request it is open for and, once
 * read, what it offers — the *arr services for the request's media type and
 * (a Seerr administrator's) the users a request may be filed under. The
 * request itself sits in the slot, not its id: a refresh that drops the row
 * from the list must not leave an open sheet with nothing to approve.
 */
@Immutable
sealed interface ApproveOptionsSlot {
    data object Closed : ApproveOptionsSlot

    /** The slot while open — always for one request, read or still loading. */
    sealed interface Open : ApproveOptionsSlot {
        val request: SeerrRequestItem
    }

    @Immutable
    data class Loading(override val request: SeerrRequestItem) : Open

    @Immutable
    data class Ready(
        override val request: SeerrRequestItem,
        val radarrServers: List<SeerrRadarrServiceDetail> = emptyList(),
        val sonarrServers: List<SeerrSonarrServiceDetail> = emptyList(),
        val users: List<SeerrUser> = emptyList(),
    ) : Open
}

/** The release dates each Coming Soon row carries beside its status, by request id. */
internal fun List<SeerrProcessingRow>.releaseNotes(): Map<Int, RequestNote> = associate {
    it.request.id to RequestNote.Releases(it.sortDate, it.nextAirDate, it.digitalReleaseDate, it.theatricalReleaseDate)
}

/** The rows on the current page of the history window ([HistoryPhase.Ready.rows]). */
internal fun RequestsUiState.historyPage(): List<ArrHistoryEntry> =
    (history as? HistoryPhase.Ready)?.rows.orEmpty().pageAt(currentPage, pageSize)

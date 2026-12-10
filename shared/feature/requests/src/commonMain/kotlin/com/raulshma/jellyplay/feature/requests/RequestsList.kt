package com.raulshma.jellyplay.feature.requests

import com.raulshma.jellyplay.core.model.arr.ArrDownloadOutcome
import com.raulshma.jellyplay.core.model.arr.ArrHistoryEntry
import com.raulshma.jellyplay.core.model.seerr.SeerrComingSoonWait
import com.raulshma.jellyplay.core.model.seerr.seerrComingSoonWait
import com.raulshma.jellyplay.core.ui.components.episodeCode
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
import org.jetbrains.compose.resources.StringResource

/**
 * What the requests screen's list area derives from [RequestsUiState] — the
 * row count, phase, failure and empty copy of whichever list is showing (the
 * request list, a board half, an issue tab or the history page), plus the
 * labels its rows carry. Pure, so the rules are pinnable without the VM.
 */

/** How many rows the list on screen holds, whichever list it is. */
internal fun RequestsUiState.rowCount(): Int = when (source()) {
    RequestsSource.ISSUES -> (issues as? IssuesPhase.Ready)?.items?.size ?: 0
    // The history window is one read paged in memory: the page's share of it.
    RequestsSource.HISTORY -> {
        val rows = (history as? HistoryPhase.Ready)?.rows.orEmpty().size
        (rows - (currentPage - 1) * pageSize).coerceIn(0, pageSize)
    }
    else -> requests.size
}

/** The failure of the list on screen: a section's own read, or the request list's error. */
internal fun RequestsUiState.listFailure(): String? = when (source()) {
    RequestsSource.ISSUES -> (issues as? IssuesPhase.Failed)?.message
    RequestsSource.HISTORY -> (history as? HistoryPhase.Failed)?.message
    else -> error
}

internal enum class RequestsListPhase { LOADING, FAILED, EMPTY, ROWS }

/**
 * What the list area shows: loading while the list reads with nothing to
 * show yet, then its failure, its empty state or its rows. Rows already on
 * screen stay under a reload (the pull-to-refresh indicator's cue).
 */
internal fun RequestsUiState.listPhase(): RequestsListPhase {
    val failure = listFailure()
    return when {
        isLoading && rowCount() == 0 -> RequestsListPhase.LOADING
        failure != null && rowCount() == 0 -> RequestsListPhase.FAILED
        rowCount() == 0 -> RequestsListPhase.EMPTY
        else -> RequestsListPhase.ROWS
    }
}

/** An empty state's two lines, by the list showing. */
internal data class RequestsEmptyCopy(val title: StringResource, val subtitle: StringResource)

/** The filter bar's options row, by the list showing. */
internal enum class RequestsBarRow {
    /** Media type, sort and "mine" — the request list. */
    FILTERS,

    /** Media type and "mine" — Coming Soon always orders by release, so it offers no sort. */
    COMING_SOON,

    /** Open / Resolved — the Issues tabs. */
    ISSUE_TABS,

    /** Nothing — the history window takes no options. */
    NONE,
    ;

    /** Whether the list takes the free-text search: every one but the issues and the history. */
    val searchable: Boolean
        get() = this != ISSUE_TABS && this != NONE

    companion object {
        fun of(section: RequestsSection?): RequestsBarRow = when (section) {
            RequestsSection.ComingSoon -> COMING_SOON
            is RequestsSection.Issues -> ISSUE_TABS
            RequestsSection.History -> NONE
            null -> FILTERS
        }
    }
}

internal fun RequestsUiState.emptyCopy(): RequestsEmptyCopy = when (val showing = section) {
    RequestsSection.ComingSoon -> RequestsEmptyCopy(
        Res.string.requests_empty_coming_soon_title,
        Res.string.requests_empty_coming_soon_subtitle,
    )
    is RequestsSection.Issues -> if (showing.open) {
        RequestsEmptyCopy(Res.string.requests_empty_issues_open_title, Res.string.requests_empty_issues_subtitle)
    } else {
        RequestsEmptyCopy(Res.string.requests_empty_issues_resolved_title, Res.string.requests_empty_issues_subtitle)
    }
    RequestsSection.History -> RequestsEmptyCopy(
        Res.string.requests_empty_history_title,
        Res.string.requests_empty_history_subtitle,
    )
    null -> RequestsEmptyCopy(Res.string.requests_empty_title, Res.string.requests_empty_subtitle)
}

// ── Coming Soon release labels ──────────────────────────────────────────────

/**
 * What a Coming Soon row's release line says: the board's own derivation
 * ([seerrComingSoonWait] — the rule the split and the sort date read) over
 * the note's dates, at the row's [today]. Never a second read of which
 * release is next.
 */
internal fun releaseWait(note: RequestNote.Releases, type: String, today: LocalDate): SeerrComingSoonWait? =
    seerrComingSoonWait(type, note.nextAirDate, note.digitalReleaseDate, note.theatricalReleaseDate, today)

/** The release line's wording; [SeerrComingSoonWait.InTheaters] carries no date to fill in. */
internal fun SeerrComingSoonWait.resource(): StringResource = when (this) {
    is SeerrComingSoonWait.NextAir -> Res.string.requests_note_airs
    is SeerrComingSoonWait.Premiere -> Res.string.requests_note_releases
    is SeerrComingSoonWait.Digital -> Res.string.requests_note_digital
    SeerrComingSoonWait.InTheaters -> Res.string.requests_note_in_theaters
}

// ── History row labels ──────────────────────────────────────────────────────

internal fun ArrHistoryEntry.outcomeLabelRes(): StringResource = when (outcome) {
    ArrDownloadOutcome.IMPORTED -> Res.string.requests_arr_status_imported
    ArrDownloadOutcome.PARTIAL -> Res.string.requests_history_partial
    ArrDownloadOutcome.FAILED -> Res.string.requests_history_import_failed
}

/**
 * Where in the title a history row landed: a movie's year, an episode's
 * `S1E2`, a folded season pack's `S1E1–E5`, or a bare season — every leg
 * through the one [episodeCode] derivation.
 */
internal fun historyEpisodeLabel(entry: ArrHistoryEntry): String? = when {
    entry.seasonNumber == null -> entry.year?.toString()
    entry.episodeNumber != null -> episodeCode(entry.seasonNumber, entry.episodeNumber, padded = false)
    entry.firstEpisode != null && entry.lastEpisode != null -> {
        val start = episodeCode(entry.seasonNumber, entry.firstEpisode, padded = false)
        val end = episodeCode(null, entry.lastEpisode, padded = false)
        if (start == null || end == null) null else "$start–$end"
    }
    else -> episodeCode(entry.seasonNumber, null, padded = false)
}

/** An absolute http(s) URL, or null — a bare filesystem path is no image source. */
internal fun absoluteHttpUrl(path: String?): String? =
    path?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

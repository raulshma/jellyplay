package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.model.PlaylistEntry

/**
 * Reads a playlist's entry list to the end, one page at a time, handing the
 * accumulated list to [onPage] as each page lands so the rows render
 * progressively. The screen sweeps the whole list on open (the former
 * "Load more" button retired): the header's runtime total, Shuffle and the
 * download checklist all need every entry, so a partial list would be a
 * second source of truth beside the batch's own read. Stops at the server's
 * total or at an empty page — whichever comes first — so a server that
 * under-reports its total cannot loop this (the rule the playlist download
 * batch reads by). The sweep steps by the server's own page count
 * ([PlaylistEntriesPage.serverPageCount]), never by the rows the parental
 * rating filter left: a page holding a withheld entry is shorter than what
 * the server read, and stepping by it would read that tail twice.
 *
 * Each [onPage] hands the accumulated list — the server's view, in order —
 * and answers whether it landed. A page that does not (its sweep was
 * superseded — [sweepPlaylistEntriesIntoState]) ends the sweep right there:
 * every page after it was requested against the same stale rows, so reading
 * them would only burn requests.
 *
 * @return null when the sweep ran out of pages or [onPage] refused one; the
 * read failure otherwise — the pages that landed stay, and the caller marks
 * the sweep failed so the section can offer a retry of the remainder.
 */
internal suspend fun sweepPlaylistEntries(
    read: suspend (startIndex: Int, limit: Int) -> Result<PlaylistEntriesPage>,
    onPage: (accumulated: List<PlaylistEntry>, totalCount: Int) -> Boolean,
): Throwable? {
    val entries = mutableListOf<PlaylistEntry>()
    var startIndex = 0
    while (true) {
        val page = read(startIndex, PLAYLIST_ITEMS_PAGE_SIZE).getOrElse { return it }
        entries += page.entries
        startIndex += page.serverPageCount
        val total = page.totalRecordCount
        val landed = onPage(entries.toList(), total)
        if (!landed || page.serverPageCount == 0 || startIndex >= total) return null
    }
}

/**
 * Runs one sweep of a playlist's entry list into the content state — the one
 * spelling of the sweep's state rule, shared by both of its callers (the
 * open-time enrichment arm and the orchestrator's reload/retry):
 *
 * - **Opens** with [PlaylistEntriesState.openSweep]: the phase is
 *   [PlaylistEntriesPhase.Loading] for the whole run, on the fresh
 *   [PlaylistEntriesState.sweepEpoch] this sweep captures from the state it
 *   wrote.
 * - **Lands** each page — wholesale, the server's view — only while that
 *   epoch is still the current one and [isCurrent] holds. Otherwise the
 *   sweep stops ([sweepPlaylistEntries]) and writes nothing more.
 * - **Closes** with [PlaylistEntriesPhase.Loaded], or
 *   [PlaylistEntriesPhase.Failed] over the rows that landed when a page does
 *   not — the section's "load the rest" retry.
 *
 * [write] is the content-state funnel and returns the state it wrote: that
 * is how a refused page is recognized — the superseder's state comes back,
 * on another epoch. [isCurrent] is the item-identity guard, the same check
 * every enrichment arm makes at a suspension-point write.
 */
internal suspend fun sweepPlaylistEntriesIntoState(
    write: ((DetailUiState) -> DetailUiState) -> DetailUiState,
    isCurrent: () -> Boolean,
    read: suspend (startIndex: Int, limit: Int) -> Result<PlaylistEntriesPage>,
) {
    fun land(change: (PlaylistEntriesState) -> PlaylistEntriesState): PlaylistEntriesState =
        write { it.copy(playlistState = change(it.playlistState)) }.playlistState

    val epoch = land { it.openSweep() }.sweepEpoch
    val failure = sweepPlaylistEntries(read) { accumulated, total ->
        isCurrent() &&
            land {
                it.landSweep(epoch) { s -> s.copy(entries = accumulated, totalCount = total) }
            }.sweepEpoch == epoch
    }
    if (isCurrent()) {
        land {
            it.landSweep(epoch) { s ->
                s.copy(
                    phase = if (failure == null) PlaylistEntriesPhase.Loaded else PlaylistEntriesPhase.Failed(failure.message),
                )
            }
        }
    }
}

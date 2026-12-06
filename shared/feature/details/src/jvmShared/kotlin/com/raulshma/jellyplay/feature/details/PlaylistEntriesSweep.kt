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
 * batch reads by).
 *
 * Each [onPage] hands the accumulated list — the server's view, in order.
 * A page landing after an optimistic move/remove during the sweep replaces
 * the rows with that view, which is the truth the mutation is driving at
 * anyway; the mutation's own completion leaves the list consistent.
 *
 * @return null when every page landed; the failure otherwise — the pages that
 * landed stay, and the caller marks the sweep failed so the section can
 * offer a retry of the remainder.
 */
internal suspend fun sweepPlaylistEntries(
    read: suspend (startIndex: Int, limit: Int) -> Result<PlaylistEntriesPage>,
    onPage: (accumulated: List<PlaylistEntry>, totalCount: Int) -> Unit,
): Throwable? {
    val entries = mutableListOf<PlaylistEntry>()
    var startIndex = 0
    while (true) {
        val page = read(startIndex, PLAYLIST_ITEMS_PAGE_SIZE).getOrElse { return it }
        entries += page.entries
        startIndex += page.entries.size
        val total = page.totalRecordCount
        onPage(entries.toList(), total)
        if (page.entries.isEmpty() || startIndex >= total) return null
    }
}

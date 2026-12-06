package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.PlaylistEntriesPage

/**
 * The saved entry list of an offline playlist copy — the local twin of
 * [PlaylistEntriesReader]. `DownloadIntake.startPlaylist` is the list's one
 * writer: every entry in playlist order, downloaded or not. The detail
 * screen's entries role picks between this and the remote reader by origin,
 * so a downloaded playlist opens offline as that playlist, in order.
 *
 * Pages slice by playlist position exactly like the remote reader, so the
 * screen's Load more runs unchanged offline.
 */
interface OfflinePlaylistEntries {

    /**
     * One page of the saved list in playlist order. A playlist with no saved
     * list reads as an empty page.
     */
    suspend fun getPlaylistEntries(
        playlistId: String,
        startIndex: Int = 0,
        limit: Int = 200,
    ): PlaylistEntriesPage

    /** Every saved entry's item id in playlist order — one per position, so an item listed twice appears twice. */
    suspend fun entryItemIds(playlistId: String): List<String>
}

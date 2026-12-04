package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.database.dao.OfflinePlaylistEntryDao
import com.raulshma.jellyplay.core.database.entity.OfflinePlaylistEntryEntity
import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.model.PlaylistEntry

/**
 * The `offline_playlist_entries` store behind the [OfflinePlaylistEntries]
 * seam, plus the table's one write edge: [replaceAll], which the playlist
 * batch verb calls once after enumerating every page. Positions are dense
 * (`0..n-1`) because only that verb writes, and it always swaps the list
 * wholesale — so paging by position is paging the playlist's order.
 *
 * The class is public only because the batch core's constructor names it; the
 * write edge stays `internal`, so nothing outside this module can write the
 * table through the store.
 */
class OfflinePlaylistStore(
    private val entryDao: OfflinePlaylistEntryDao,
) : OfflinePlaylistEntries {

    override suspend fun getPlaylistEntries(
        playlistId: String,
        startIndex: Int,
        limit: Int,
    ): PlaylistEntriesPage {
        val entries = entryDao.getEntries(playlistId, startIndex, limit).mapNotNull(::decode)
        return PlaylistEntriesPage(entries = entries, totalRecordCount = entryDao.countEntries(playlistId))
    }

    override suspend fun entryItemIds(playlistId: String): List<String> =
        entryDao.getItemIds(playlistId)

    /** Swaps [playlistId]'s saved list for [entries], in the order given. */
    internal suspend fun replaceAll(playlistId: String, entries: List<PlaylistEntry>) {
        entryDao.replaceAll(
            playlistId,
            entries.mapIndexed { position, entry ->
                OfflinePlaylistEntryEntity(
                    playlistId = playlistId,
                    position = position,
                    itemId = entry.item.id,
                    entryJson = offlineJson.encodeToString(PlaylistEntry.serializer(), entry),
                )
            },
        )
    }

    // The offline JSON-blob columns' tolerant-decode rule: a row whose blob no
    // longer decodes is dropped (logged), never surfaced as a broken entry.
    private fun decode(entity: OfflinePlaylistEntryEntity): PlaylistEntry? =
        runCatching { offlineJson.decodeFromString(PlaylistEntry.serializer(), entity.entryJson) }
            .onFailure { Log.w(TAG, "Undecodable saved playlist entry at position ${entity.position}", it) }
            .getOrNull()

    private companion object {
        const val TAG = "OfflinePlaylistStore"
    }
}

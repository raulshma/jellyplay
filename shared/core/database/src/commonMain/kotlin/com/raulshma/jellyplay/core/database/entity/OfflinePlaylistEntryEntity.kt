package com.raulshma.jellyplay.core.database.entity

import androidx.room3.Entity

/**
 * One saved entry of an offline playlist copy.
 *
 * A downloaded playlist opens offline as that playlist, in playlist order, so
 * the entry list is content the copy has to carry itself: the server is not
 * reachable offline, and the entries' own `offline_media` rows exist only for
 * the downloaded ones. Each row therefore keeps the entry as the playlist
 * batch saw it ([entryJson], a kotlinx-serialized `PlaylistEntry`) beside its
 * [position]. Rows are written ONLY by the batch verb, wholesale, after it
 * has enumerated every server page — the online detail never touches this
 * table.
 *
 * Keyed by (`playlistId`, `position`) rather than by item: a playlist may
 * list the same item twice, and the saved order is the copy's play order.
 * FK-by-convention like the rest of the schema: the playlist's own
 * `offline_media` row is the container (it has no `downloads` row of its own
 * — the album precedent), and `OfflineMediaDao.cleanupOrphans` drops the pair
 * once no saved entry has a download row left.
 */
@Entity(
    tableName = "offline_playlist_entries",
    primaryKeys = ["playlistId", "position"],
)
data class OfflinePlaylistEntryEntity(
    val playlistId: String,
    val position: Int,
    /** The entry's item id, promoted out of [entryJson] for the set-style joins (download hygiene, delete sweep). */
    val itemId: String,
    val entryJson: String,
)

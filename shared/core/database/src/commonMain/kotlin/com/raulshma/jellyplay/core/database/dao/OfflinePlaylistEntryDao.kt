package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import com.raulshma.jellyplay.core.database.entity.OfflinePlaylistEntryEntity

/**
 * DAO for the saved entry lists of offline playlist copies
 * (`offline_playlist_entries`). Follows the suspend-for-read / suspend-for-
 * write convention of the lifecycle DAOs; the playlist batch verb owns the
 * write decision ([replaceAll]) and the offline detail read seam owns the
 * JSON decode — this surface only persists and reads rows. Orphan hygiene
 * lives with the rest of it, in [OfflineMediaDao.cleanupOrphans].
 */
@Dao
interface OfflinePlaylistEntryDao {

    /** One page of a playlist copy's saved list, in playlist order. */
    @Query(
        """
        SELECT * FROM offline_playlist_entries
        WHERE playlistId = :playlistId
        ORDER BY position ASC
        LIMIT :limit OFFSET :startIndex
        """
    )
    suspend fun getEntries(playlistId: String, startIndex: Int, limit: Int): List<OfflinePlaylistEntryEntity>

    @Query("SELECT COUNT(*) FROM offline_playlist_entries WHERE playlistId = :playlistId")
    suspend fun countEntries(playlistId: String): Int

    /**
     * Item ids of a playlist copy's saved list, in playlist order — the
     * driving list for the copy's delete-downloads sweep and its
     * downloaded-marker overlay, without shipping the entry blobs.
     */
    @Query("SELECT itemId FROM offline_playlist_entries WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getItemIds(playlistId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<OfflinePlaylistEntryEntity>)

    @Query("DELETE FROM offline_playlist_entries WHERE playlistId = :playlistId")
    suspend fun deleteForPlaylist(playlistId: String)

    /**
     * Replaces a playlist copy's saved list wholesale, in one transaction.
     * Re-running Download on the playlist lands here with the freshly
     * enumerated list, so a stale tail can never survive a refresh.
     */
    @Transaction
    suspend fun replaceAll(playlistId: String, entries: List<OfflinePlaylistEntryEntity>) {
        deleteForPlaylist(playlistId)
        if (entries.isNotEmpty()) insertAll(entries)
    }
}

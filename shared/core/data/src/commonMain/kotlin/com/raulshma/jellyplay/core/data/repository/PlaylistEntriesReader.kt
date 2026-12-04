package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.PlaylistEntriesPage

/**
 * Narrow collaborator over [com.raulshma.jellyplay.core.network.api.PlaylistEntriesApiClient]
 * for reading rich playlist entries ([PlaylistEntriesPage]) without expanding
 * the ratcheted [PlaylistRepository] surface.
 */
interface PlaylistEntriesReader {
    suspend fun getPlaylistEntries(
        playlistId: String,
        startIndex: Int = 0,
        limit: Int = 200,
    ): Result<PlaylistEntriesPage>
}

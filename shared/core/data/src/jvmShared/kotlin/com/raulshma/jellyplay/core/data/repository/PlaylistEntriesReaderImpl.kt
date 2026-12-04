package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.network.api.PlaylistEntriesApiClient

internal class PlaylistEntriesReaderImpl(
    private val apiClient: PlaylistEntriesApiClient,
) : PlaylistEntriesReader {
    override suspend fun getPlaylistEntries(
        playlistId: String,
        startIndex: Int,
        limit: Int,
    ): Result<PlaylistEntriesPage> = apiClient.getPlaylistEntries(playlistId, startIndex, limit)
}

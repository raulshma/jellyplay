package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.VideoBookmark
import kotlinx.coroutines.flow.StateFlow

/**
 * Video bookmark state seam (Wave 3.3): the signed-in user's timestamped
 * playback pins — server-owned via the plugin, mirrored locally so the
 * player pins and the management screen work offline. Deliberately
 * separate from the book-reader bookmarks sync.
 */
interface VideoBookmarksRepository {
    /** Every bookmark in the local mirror (the management screen's universe). */
    val bookmarks: StateFlow<List<VideoBookmark>>

    /** Pulls the full server list into the mirror (silent no-op when gated off). */
    suspend fun refresh()

    /**
     * Resolved bookmarks for one playback item (exact + provider fallback,
     * match kinds recomputed). Pulls fresh server rows when gated open;
     * falls back to the mirror offline.
     */
    suspend fun forItem(
        itemId: String,
        tmdbId: String? = null,
        tvdbId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): List<VideoBookmark>

    /** Creates (id null) or updates one bookmark (optimistic local first). */
    suspend fun upsert(
        id: String?,
        itemId: String,
        timestampTicks: Long,
        label: String,
        tmdbId: String? = null,
        tvdbId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): VideoBookmark

    /** Deletes one bookmark (local + gated server). */
    suspend fun delete(id: String)

    /** Merges duplicates to the earliest-created primary; returns the survivor (null when none resolve). */
    suspend fun mergeDuplicates(ids: List<String>): VideoBookmark?

    /** Batch time offset (by ids, or every bookmark of [itemId] when ids is empty). */
    suspend fun shift(ids: List<String>, itemId: String?, deltaTicks: Long)

    /** Re-links an orphaned bookmark to its replacement item. */
    suspend fun relink(id: String, newItemId: String, tmdbId: String? = null, tvdbId: String? = null): VideoBookmark?
}

/** No-op seam for graphs constructed without the plugin routes. */
object NoopVideoBookmarksRepository : VideoBookmarksRepository {
    override val bookmarks: StateFlow<List<VideoBookmark>> =
        kotlinx.coroutines.flow.MutableStateFlow(emptyList())

    override suspend fun refresh() = Unit
    override suspend fun forItem(
        itemId: String,
        tmdbId: String?,
        tvdbId: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): List<VideoBookmark> = emptyList()

    override suspend fun upsert(
        id: String?,
        itemId: String,
        timestampTicks: Long,
        label: String,
        tmdbId: String?,
        tvdbId: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): VideoBookmark = VideoBookmark(
        id = id ?: "",
        itemId = itemId,
        timestampTicks = timestampTicks,
        label = label,
        tmdbId = tmdbId,
        tvdbId = tvdbId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )

    override suspend fun delete(id: String) = Unit
    override suspend fun mergeDuplicates(ids: List<String>): VideoBookmark? = null
    override suspend fun shift(ids: List<String>, itemId: String?, deltaTicks: Long) = Unit
    override suspend fun relink(id: String, newItemId: String, tmdbId: String?, tvdbId: String?): VideoBookmark? = null
}

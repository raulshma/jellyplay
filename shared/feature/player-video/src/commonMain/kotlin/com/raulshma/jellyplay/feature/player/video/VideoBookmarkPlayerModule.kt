package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.VideoBookmarksRepository
import com.raulshma.jellyplay.core.model.VideoBookmarkPin
import com.raulshma.jellyplay.core.model.videoBookmarkPinsFor
import com.raulshma.jellyplay.core.model.videoBookmarkTicksFromMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The player's video-bookmark module (Wave 3.3) — an extracted collaborator
 * built from constructor seams (the VM line-ceiling law): resolves the
 * playing item's pins (exact + provider fallback) for the seek bar and
 * writes "bookmark at current position" against the repository.
 *
 * Refresh is item-scoped and idempotent per item id: opening the same item
 * twice does not re-pull; [addAt] reloads its own item's pins after writing.
 */
class VideoBookmarkPlayerModule(
    private val repository: VideoBookmarksRepository,
    private val detailFeed: DetailFeed,
    private val scope: CoroutineScope,
) {
    private val _pins = MutableStateFlow<List<VideoBookmarkPin>>(emptyList())

    /** Seek-bar pins for the currently loaded item (exact vs fallback coloring). */
    val pins: StateFlow<List<VideoBookmarkPin>> = _pins.asStateFlow()

    private var loadedItemId: String? = null

    /** Loads (once per item id) the playing item's resolved pins. */
    fun refreshFor(itemId: String) {
        if (loadedItemId == itemId) return
        loadedItemId = itemId
        scope.launch { reload(itemId) }
    }

    /** Adds a bookmark at [positionMs] on [itemId], then reloads its pins. */
    fun addAt(itemId: String, positionMs: Long) {
        scope.launch {
            val item = detailFeed.getMediaDetail(itemId, force = false).getOrNull()?.item
            repository.upsert(
                id = null,
                itemId = itemId,
                timestampTicks = videoBookmarkTicksFromMs(positionMs),
                label = "",
                tmdbId = item?.providerIds?.get("tmdb"),
                tvdbId = item?.providerIds?.get("tvdb"),
                seasonNumber = item?.seasonNumber,
                episodeNumber = item?.episodeNumber,
            )
            loadedItemId = itemId
            reload(itemId)
        }
    }

    private suspend fun reload(itemId: String) {
        val item = detailFeed.getMediaDetail(itemId, force = false).getOrNull()?.item
        val resolved = repository.forItem(
            itemId = itemId,
            tmdbId = item?.providerIds?.get("tmdb"),
            tvdbId = item?.providerIds?.get("tvdb"),
            seasonNumber = item?.seasonNumber,
            episodeNumber = item?.episodeNumber,
        )
        // The shared fold recomputes exact/fallback so a stale stored
        // matchKind never colors a pin wrong.
        _pins.value = pinsOf(resolved, itemId)
    }

    companion object {
        /** Pin projection for a resolved list (the module's one fold, pinned by tests). */
        fun pinsOf(
            bookmarks: List<com.raulshma.jellyplay.core.model.VideoBookmark>,
            itemId: String,
        ): List<VideoBookmarkPin> = videoBookmarkPinsFor(bookmarks, itemId)
    }
}

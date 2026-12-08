package com.raulshma.jellyplay.core.network.cache

import com.raulshma.jellyplay.core.model.TimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.channels.BufferOverflow

/**
 * The write→read seam behind every "a list still shows what I just changed"
 * report: Jellyfin's browse lists (`/Items?ParentId=…`, `?includeItemTypes=
 * Playlist…`) are served from the OkHttp response cache for the browse
 * max-age, and a write reaches the server through OTHER URIs (`POST
 * /Playlists`, `DELETE /Items/{id}`), which RFC 7234 §4.4 invalidation never
 * touches — so a playlist created a moment ago was missing from the next
 * Add-to-Playlist picker, and a deleted one still stood in the library, until
 * the entry expired on its own.
 *
 * Two consequences of one event, owned here so no caller can forget either:
 *  - the POISON: [StructureWriteInterceptor] calls [onStructureWrite] after
 *    every successful non-idempotent write that is not session control
 *    (playback telemetry, SyncPlay group commands — per-second writes that
 *    change no list). For one browse max-age window after it,
 *    [BrowseCacheFreshnessInterceptor] sends every cached browse list read
 *    with `Cache-Control: no-cache`: OkHttp refetches and overwrites the
 *    entry. Every entry a write can have left stale was stored at or before
 *    the write, so it expires on its own within the same window — a read
 *    past the window cannot meet a pre-write entry. Per-entry eviction is
 *    not an option: OkHttp 5 keeps `Cache.remove` internal.
 *  - the FEED: [changes] emits the written path, re-exported by core:data as
 *    the catalog-change trigger that marks paged grids stale (the deferred
 *    regenerate-on-return idiom) so a grid that was off-screen during the
 *    write does not keep its pre-write pages.
 *
 * Process-wide and in-memory on purpose: the response cache is a
 * freshness optimization for lists the server still owns, and a restart
 * starts both halves clean.
 */
class StructureWriteFeed(private val timeSource: TimeSource) {

    private val _changes = MutableSharedFlow<String>(
        extraBufferCapacity = CHANGES_BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** The written request path per successful structure write. */
    val changes: Flow<String> = _changes.asSharedFlow()

    @Volatile
    private var browseCachePoisonedUntilMs = 0L

    /** Marks a confirmed structure write: poisons the browse cache window and announces on [changes]. */
    fun onStructureWrite(path: String) {
        browseCachePoisonedUntilMs = timeSource.nowEpochMillis() + HttpCachePolicy.BROWSE_MAX_AGE_SECONDS * 1000L
        _changes.tryEmit(path)
    }

    /** Whether a cached browse list read must bypass the response cache right now. */
    fun isBrowseCachePoisoned(): Boolean = timeSource.nowEpochMillis() < browseCachePoisonedUntilMs

    private companion object {
        /** A burst of writes (a batch fan-out) must never suspend the OkHttp thread; oldest drop is fine for a trigger. */
        const val CHANGES_BUFFER = 64
    }
}

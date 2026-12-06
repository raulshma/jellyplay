package com.raulshma.jellyplay.core.data.repository

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow

/** A confirmed structure write through the Jellyfin API on this device, carrying the request path it went through. */
@Immutable
data class CatalogChange(val path: String)

/**
 * The catalog-change feed every list surface can subscribe to instead of
 * trusting its own copy of a server-owned list (ADR-0022): one emission per
 * confirmed non-idempotent write that is not session control — playlist and
 * collection create/update/delete, item add/remove/move, item deletion,
 * metadata edits, played/favorite flips. The network layer's write
 * interceptor is the one choke point every write passes through, so the
 * feed fires for a write made from any screen (detail ⋮, Music Playlists,
 * the editor) and no writer has to remember to announce.
 *
 * Consumers: the paged grids' deferred refresher (an off-screen grid marked
 * stale regenerates on return, the [UserDataChange] idiom), beside the HTTP
 * browse-cache poison the same write opens. Reads that simply re-fetch (the
 * Add-to-Playlist picker) need no subscription — the poison already sends
 * their next read past the response cache.
 */
interface CatalogChanges {
    val catalogChanges: Flow<CatalogChange>
}

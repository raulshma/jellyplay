package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.CatchUpDeckFilters
import com.raulshma.jellyplay.core.model.CatchUpEntry
import com.raulshma.jellyplay.core.model.CatchUpSummary
import com.raulshma.jellyplay.core.model.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Catch Up data face (Wave 4.3): deck-action recording against the plugin
 * log (with a local dismissed mirror so the deck works plugin-less),
 * random-batch deck sampling over the library API, and the admin
 * feed/summary reads.
 */
interface CatchUpRepository {
    /** Locally mirrored dismissed ids in record order (oldest first). */
    val localDismissed: StateFlow<List<String>>

    /** Records one deck action locally-first, then best-effort to the plugin log. */
    suspend fun record(itemId: String, action: CatchUpAction, itemName: String?): Boolean

    /** Undo on both tiers (server row delete + local mirror pop). */
    suspend fun undo(): Boolean

    /** The exclusion set for sampling: server dismissed ∪ local mirror. */
    suspend fun dismissedIds(): Set<String>

    /** One random deck batch (≤40 candidates after the local fold). */
    suspend fun sampleDeck(filters: CatchUpDeckFilters): Result<List<MediaItem>>

    /** A series' seasons for the picker (regular seasons = indexNumber > 0 / null-safe). */
    suspend fun seasonsOf(seriesId: String): Result<List<MediaItem>>

    /** Admin feed (non-admins get their own rows server-side). */
    suspend fun feed(
        userId: String? = null,
        action: CatchUpAction? = null,
        search: String? = null,
        since: Long? = null,
        limit: Int = 50,
    ): List<CatchUpEntry>

    /** Admin summary; null when gated off / not an admin. */
    suspend fun summary(): CatchUpSummary?
}

/** No-op seam for graphs constructed without the plugin routes. */
object NoopCatchUpRepository : CatchUpRepository {
    override val localDismissed: StateFlow<List<String>> = MutableStateFlow(emptyList())

    override suspend fun record(itemId: String, action: CatchUpAction, itemName: String?): Boolean = false

    override suspend fun undo(): Boolean = false

    override suspend fun dismissedIds(): Set<String> = emptySet()

    override suspend fun sampleDeck(filters: CatchUpDeckFilters): Result<List<MediaItem>> =
        Result.success(emptyList())

    override suspend fun seasonsOf(seriesId: String): Result<List<MediaItem>> =
        Result.success(emptyList())

    override suspend fun feed(
        userId: String?,
        action: CatchUpAction?,
        search: String?,
        since: Long?,
        limit: Int,
    ): List<CatchUpEntry> = emptyList()

    override suspend fun summary(): CatchUpSummary? = null
}

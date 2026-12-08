package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.network.cache.StructureWriteFeed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * [CatalogChanges] over the network layer's [StructureWriteFeed]: the
 * interceptor that flags the write is the feed's only writer, so the data
 * layer just retypes the path — a second detector here would be a second
 * hand-fold that could disagree about what counts as a structure write.
 */
class CatalogChangesImpl(
    feed: StructureWriteFeed,
) : CatalogChanges {
    override val catalogChanges: Flow<CatalogChange> = feed.changes.map { CatalogChange(it) }
}

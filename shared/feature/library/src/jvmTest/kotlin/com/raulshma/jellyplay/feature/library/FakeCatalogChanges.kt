package com.raulshma.jellyplay.feature.library

import com.raulshma.jellyplay.core.data.repository.CatalogChange
import com.raulshma.jellyplay.core.data.repository.CatalogChanges
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * The catalog-structure feed double for the paged-grid view models (ADR-0022):
 * a hot flow the test emits a write through, the way the network layer's
 * structure-write interceptor announces one.
 */
internal class FakeCatalogChanges : CatalogChanges {
    val emissions = MutableSharedFlow<CatalogChange>(extraBufferCapacity = 16)
    override val catalogChanges: Flow<CatalogChange> = emissions
    fun write(path: String) {
        emissions.tryEmit(CatalogChange(path))
    }
}

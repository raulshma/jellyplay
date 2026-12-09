package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.model.seerr.CollectionRequestSlot
import com.raulshma.jellyplay.core.model.seerr.isPickable
import com.raulshma.jellyplay.core.model.seerr.openCollectionId
import com.raulshma.jellyplay.core.model.seerr.seerrCollectionDefaultSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val FAILED_TO_LOAD = "Failed to load collection"

/**
 * Deep module for the batch collection request: the ONLY state is [slot] —
 * the sheet closed, loading, failed or ready with its member movies and the
 * ones picked — plus [result], the outcome of the last batch. Every pickable
 * member starts picked; the available and already-requested ones are listed
 * but never picked ([seerrCollectionDefaultSelection]).
 *
 * [requestPicked] closes the sheet before the batch runs (a dialog never
 * outlives its action): the movies are then asked for one after another and
 * the outcome lands on [result].
 *
 * Not a Koin type: each ViewModel constructs it over its own scope, the
 * [SeerrRequestStateHolder] shape.
 */
class SeerrCollectionRequests(
    private val scope: CoroutineScope,
    private val support: SeerrRequestSupport,
    private val delegate: SeerrRequestDelegate,
) {
    private val _slot = MutableStateFlow<CollectionRequestSlot>(CollectionRequestSlot.Closed)

    /** The sheet's single slot; [CollectionRequestSlot.Closed] when no collection is showing. */
    val slot: StateFlow<CollectionRequestSlot> = _slot.asStateFlow()

    private val _result = MutableStateFlow<SeerrCollectionBatchResult?>(null)

    /** How the last batch ended — what the "Requested N of M movies" message reads; null once cleared. */
    val result: StateFlow<SeerrCollectionBatchResult?> = _result.asStateFlow()

    /** Opens the sheet for [collectionId] and reads its member movies. */
    fun open(collectionId: Int) {
        _result.value = null
        _slot.value = CollectionRequestSlot.Loading(collectionId)
        scope.launch {
            val collection = support.getCollection(collectionId)
            // A sheet dismissed, or reopened for another collection, while the
            // read ran is left alone.
            if (_slot.value.openCollectionId != collectionId) return@launch
            _slot.value = collection.fold(
                onSuccess = {
                    CollectionRequestSlot.Ready(collectionId, it, seerrCollectionDefaultSelection(it.parts))
                },
                onFailure = { CollectionRequestSlot.Failed(collectionId, it.message ?: FAILED_TO_LOAD) },
            )
        }
    }

    fun dismiss() {
        _slot.value = CollectionRequestSlot.Closed
    }

    /** Picks or unpicks one member; a disabled member is never picked. */
    fun setPicked(tmdbId: Int, picked: Boolean) {
        val ready = _slot.value as? CollectionRequestSlot.Ready ?: return
        if (!ready.isPickable(tmdbId)) return
        _slot.value = ready.copy(
            selection = if (picked) ready.selection + tmdbId else ready.selection - tmdbId,
        )
    }

    /** Picks or unpicks every pickable member — "Select All Movies". */
    fun setAllPicked(picked: Boolean) {
        val ready = _slot.value as? CollectionRequestSlot.Ready ?: return
        _slot.value = ready.copy(selection = if (picked) ready.requestable.map { it.id }.toSet() else emptySet())
    }

    /**
     * Requests the picked members in the collection's order and closes the
     * sheet first; the batch then runs on its own and its outcome lands on
     * [result]. [stopOnQuotaExceeded] is the user's quota info: with it on, a
     * spent quota ends the batch and the outcome says so.
     */
    fun requestPicked(stopOnQuotaExceeded: Boolean) {
        val ready = _slot.value as? CollectionRequestSlot.Ready ?: return
        val picked = ready.collection.parts.filter { it.id in ready.selection }.map { it.id }
        if (picked.isEmpty()) return
        _slot.value = CollectionRequestSlot.Closed
        scope.launch { _result.value = delegate.requestCollection(picked, stopOnQuotaExceeded) }
    }

    fun clearResult() {
        _result.value = null
    }
}

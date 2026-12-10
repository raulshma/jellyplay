package com.raulshma.jellyplay.feature.search

import com.raulshma.jellyplay.core.data.seerr.SeerrCollectionBatchResult
import com.raulshma.jellyplay.core.data.seerr.SeerrCollectionRequests
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.seerr.CollectionRequestSlot
import com.raulshma.jellyplay.core.model.seerr.SeerrCollection
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.isAvailable
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The Seerr search extras' extracted module (the ownership-ratchet shape):
 * Seerr-only mode, the derived collections row, the Jellyfin-id resolution
 * cache behind the available-poster links and library exclusion, and the
 * batch collection-request holder. The VM wires it once behind ONE accessor
 * ([SearchViewModel.seerrExtras]) and routes the events; all state and the
 * filter/resolution logic live here.
 */
internal class SearchSeerrExtras(
    private val scope: CoroutineScope,
    private val libraryApiClient: LibraryApiClient,
    private val seerrRepository: SeerrRepository,
    private val collectionRequestsHolder: SeerrCollectionRequests?,
) {
    private val _onlyMode = MutableStateFlow(false)

    /** Seerr-only mode: the library grid + on-device section hide behind the Seerr pane. */
    val onlyMode: StateFlow<Boolean> = _onlyMode.asStateFlow()

    private val _collections = MutableStateFlow<List<SeerrCollection>>(emptyList())

    /** Collections derived from the matching Seerr movies (the search collections row). */
    val collections: StateFlow<List<SeerrCollection>> = _collections.asStateFlow()

    private val _jellyfinIds = MutableStateFlow<Map<Int, String>>(emptyMap())

    /** Resolved Jellyfin item ids by TMDB id — the available-poster direct links. */
    val jellyfinIds: StateFlow<Map<Int, String>> = _jellyfinIds.asStateFlow()

    /** TMDB-id → Jellyfin-id resolution cache across search rounds in this session. */
    private val jellyfinIdCache = mutableMapOf<String, String?>()

    /** The collection sheet's slot (Closed = hidden) — the render gate. */
    val collectionSlot: StateFlow<CollectionRequestSlot> =
        collectionRequestsHolder?.slot ?: MutableStateFlow(CollectionRequestSlot.Closed)

    /** How the last batch ended — the result snackbar's read; null once cleared. */
    val collectionResult: StateFlow<SeerrCollectionBatchResult?> =
        collectionRequestsHolder?.result ?: MutableStateFlow(null)

    fun setOnlyMode(enabled: Boolean) {
        _onlyMode.value = enabled
    }

    /** Clears the per-query transients (collections + resolved ids) on a blank query. */
    fun clearTransient() {
        _collections.value = emptyList()
        _jellyfinIds.value = emptyMap()
    }

    /**
     * The Seerr-side result filters, in order: the `Title (YYYY)` [year], the
     * blocklist exclusion, then the Jellyfin-library exclusion (which also
     * resolves the available-poster direct links, cached per title).
     */
    suspend fun filterResults(
        items: List<SeerrSearchItem>,
        prefs: SeerrPreferences,
        year: Int?,
    ): List<SeerrSearchItem> {
        var filtered = items
        if (year != null) {
            filtered = filtered.filter { it.year == year }
        }
        if (prefs.searchExcludeBlocklistedItems) {
            filtered = filtered.filter { it.mediaInfo?.status != SeerrMediaStatus.BLOCKLISTED }
        }
        if (!prefs.searchExcludeLibraryItems && !prefs.availablePosterLinksToJellyfin) {
            _jellyfinIds.value = emptyMap()
            return filtered
        }
        val jellyfinIds = mutableMapOf<Int, String>()
        val inLibraryKeys = mutableSetOf<String>()
        for (item in filtered) {
            val resolveForExclude = prefs.searchExcludeLibraryItems
            val resolveForPoster = prefs.availablePosterLinksToJellyfin &&
                item.mediaInfo?.status?.isAvailable == true
            if (!resolveForExclude && !resolveForPoster) continue
            val jellyfinId = resolveJellyfinId(item) ?: continue
            jellyfinIds[item.id] = jellyfinId
            if (resolveForExclude) inLibraryKeys += jellyfinKey(item)
        }
        _jellyfinIds.value = jellyfinIds
        if (inLibraryKeys.isNotEmpty()) {
            filtered = filtered.filter { jellyfinKey(it) !in inLibraryKeys }
        }
        return filtered
    }

    /** The cache/exclusion key for a Seerr item — TMDB ids collide across kinds. */
    private fun jellyfinKey(item: SeerrSearchItem): String = "${item.mediaType}:${item.id}"

    /**
     * Resolves (and caches) the Jellyfin item id for a Seerr result by its
     * TMDB id; null when the library does not hold it (or the read failed).
     */
    private suspend fun resolveJellyfinId(item: SeerrSearchItem): String? {
        val key = jellyfinKey(item)
        if (jellyfinIdCache.containsKey(key)) return jellyfinIdCache[key]
        val resolved = libraryApiClient.findItemByProviderId("tmdb", item.id.toString()).getOrNull()
        jellyfinIdCache[key] = resolved
        return resolved
    }

    /**
     * Derives the search collections row off [items]: the distinct TMDB
     * collections of the matching movies (each detail read names its
     * collection). Runs off the search round; a round superseded
     * mid-derivation ([currentQuery] moved on) drops its landing.
     */
    fun deriveCollections(
        items: List<SeerrSearchItem>,
        showCollections: Boolean,
        currentQuery: () -> String,
    ) {
        if (!showCollections) {
            _collections.value = emptyList()
            return
        }
        val queryAtStart = currentQuery()
        scope.launch {
            val seen = LinkedHashMap<Int, SeerrCollection>()
            for (item in items.filter { it.mediaType.equals("movie", ignoreCase = true) }.take(10)) {
                val collection = seerrRepository.getMovieDetails(item.id).getOrNull()?.collection ?: continue
                if (collection.id > 0) seen.putIfAbsent(collection.id, collection)
            }
            if (currentQuery() == queryAtStart) {
                _collections.value = seen.values.toList()
            }
        }
    }

    // ── batch collection-request commands (the holder's, nullable seam) ─────

    fun openCollection(collectionId: Int) {
        collectionRequestsHolder?.open(collectionId)
    }

    fun dismissCollection() {
        collectionRequestsHolder?.dismiss()
    }

    fun setCollectionPicked(tmdbId: Int, picked: Boolean) {
        collectionRequestsHolder?.setPicked(tmdbId, picked)
    }

    fun setAllCollectionPicked(picked: Boolean) {
        collectionRequestsHolder?.setAllPicked(picked)
    }

    fun requestPickedCollection(stopOnQuotaExceeded: Boolean) {
        collectionRequestsHolder?.requestPicked(stopOnQuotaExceeded)
    }

    fun clearCollectionResult() {
        collectionRequestsHolder?.clearResult()
    }
}

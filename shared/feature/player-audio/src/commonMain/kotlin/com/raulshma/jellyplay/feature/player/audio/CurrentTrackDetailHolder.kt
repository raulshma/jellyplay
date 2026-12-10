package com.raulshma.jellyplay.feature.player.audio

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.model.lruMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/**
 * Deep module for the audio player's per-track detail landing: ONE
 * [DetailFeed.getMediaDetail] fetch per track deriving both
 * `AudioPlayerUiState.isFavorite` and `albumArtBlurHash`, landed through
 * [onTrackDetail] as a single callback (the VM owns the uiState write).
 * Extracted from [AudioPlayerViewModel], which fetched the detail TWICE per
 * track (the flow-driven favorite fetch + the play()-driven blur-hash fetch),
 * let a superseded blur-hash fetch overwrite the new track unguarded, and
 * never fetched a blur hash on skip/auto-advance (no play() call).
 *
 * The current track arrives from TWO sources into one seeded
 * [MutableStateFlow]: the queue's `currentPlayingItemId` flow (auto-advance,
 * skips) collected here, and the imperative [prime] the VM fires from play()
 * — `engine.play()` does NOT set the queue flow synchronously (the
 * now-playing tracker publishes after its async resolve), so a flow-only
 * design would miss the just-played track until the tracker echoed.
 * StateFlow conflation dedupes that echo (equal values never re-emit), so
 * each track fetches and lands exactly once however the two sources
 * interleave.
 *
 * [flatMapLatest] is the stale fence: a skip cancels the superseded inner
 * fetch, and the post-suspend [ensureActive] before landing drops a late
 * completion whose fetch ignored cancellation — a stale detail can never
 * overwrite the new track's favorite/blur hash. A fetch failure lands
 * nothing and caches nothing (the former onSuccess-only writes); cancellation
 * propagates untouched.
 *
 * The blur-hash LRU (50) and its `§null§` sentinel keep the former VM cache's
 * exact semantics: a hit — sentinel included, landing a null hash — emits
 * with NO fetch, and the sentinel is written when the detail carries no
 * hash. The favorite is cached beside it so a replay-after-skip lands the
 * replayed track's own favorite instead of the intervening track's;
 * [noteFavorite] keeps that cache honest across an in-player toggle.
 *
 * A null current id lands `(null, false, null)` — the VM reads it as the
 * former favorite collector's null arm (favorite reset, blur hash untouched).
 * Null favorite on a non-null id means "not cached — leave the field".
 * Not a Koin type: the ViewModel constructs it directly over its own scope.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CurrentTrackDetailHolder(
    private val scope: CoroutineScope,
    // A supplier, accessed inside the collector launch below — never at
    // construction: reading the queue's flow property eagerly would force
    // the queue manager's flow surface into existence at VM build time (the
    // lazy radioState precedent; strict-mock tests stub it only later).
    currentPlayingItemId: () -> StateFlow<String?>,
    private val detailFeed: DetailFeed,
    private val onTrackDetail: (itemId: String?, favorite: Boolean?, blurHash: String?) -> Unit,
) {
    /** The one current-track seed, fed by BOTH the tracker flow and [prime]. */
    private val currentId = MutableStateFlow<String?>(null)

    private val blurHashCache = lruMapOf<String, String?>(50)
    private val favoriteCache = lruMapOf<String, Boolean>(50)

    init {
        scope.launch {
            currentPlayingItemId().collect { currentId.value = it }
        }
        scope.launch {
            currentId
                .flatMapLatest { itemId ->
                    flow {
                        if (itemId == null) {
                            emit(Landing(null, false, null))
                            return@flow
                        }
                        if (blurHashCache.get(itemId) != null || blurHashCache[keySentinel(itemId)] != null) {
                            emit(Landing(itemId, favoriteCache[itemId], blurHashCache.get(itemId)))
                            return@flow
                        }
                        val detail = detailFeed.getMediaDetail(itemId, force = false).getOrNull()
                            ?: return@flow
                        val favorite = detail.item.isFavorite
                        val hash = detail.item.blurHashes.primary
                        // Superseded while suspended: drop the landing AND
                        // the cache puts — a dropped fetch must not replay
                        // its (possibly stale) favorite/hash on a later
                        // return to this track without a fresh read.
                        currentCoroutineContext().ensureActive()
                        favoriteCache.put(itemId, favorite)
                        if (hash != null) blurHashCache.put(itemId, hash)
                        else blurHashCache.put(keySentinel(itemId), "")
                        emit(Landing(itemId, favorite, hash))
                    }
                }
                .collect { landing -> onTrackDetail(landing.itemId, landing.favorite, landing.blurHash) }
        }
    }

    /**
     * Seeds [itemId] as the current track NOW — the play() leg. The tracker
     * echo of the same id later is deduped by StateFlow conflation.
     */
    fun prime(itemId: String) {
        currentId.value = itemId
    }

    /**
     * Records an in-player favorite toggle so a later replay lands the toggled
     * value from [favoriteCache] instead of the pre-toggle fetch's.
     */
    fun noteFavorite(itemId: String, favorite: Boolean) {
        favoriteCache.put(itemId, favorite)
    }

    private fun keySentinel(id: String) = "§null§$id"

    private data class Landing(
        val itemId: String?,
        val favorite: Boolean?,
        val blurHash: String?,
    )
}

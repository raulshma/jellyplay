package com.raulshma.jellyplay.core.ui.components

import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.size.Size as CoilSize

/**
 * The tap-time artwork handoff that makes the card → detail shared-element
 * morph (ADR-0025 decision 6) seamless.
 *
 * A tapped [PosterCard] knows the exact artwork URL string and decode size
 * its tile already decoded; the detail destination knows neither until its
 * item loads (the resolver needs the loaded `MediaItem` for the tagged
 * URL). Without this handoff the destination poster can only start from the
 * untagged id-level URL during the nav transition, so its
 * `placeholderMemoryCacheKey` misses the tile's cached bitmap and the morph
 * flies the blurHash/placeholder instead of the real image (found in
 * on-device QA, 2026-12-14).
 *
 * Shape mirrors the peek-preview seam ([com.raulshma.jellyplay.core.ui.preview.MediaPreview]):
 * the card stashes on tap, the destination peeks on its first composition
 * and renders from the entry until the tagged/local asset resolves (the
 * existing precedence — on-disk asset, then the loaded item's tagged URL —
 * wins from that point, so a stale entry only ever paints the tile's own
 * bitmap for a frame or two).
 *
 * Main-thread confined (taps and composition both run there); bounded so a
 * tap-and-back-out habit cannot grow it. [peek] does not consume: the
 * destination may recompose before its item loads, and a re-entry to the
 * same item re-stashing the same URL is harmless.
 */
object SharedArtworkHandoff {

    /** One tapped card's artwork, exactly as the tile requested it. */
    data class Entry(
        /** The tile's primary image URL — the string its Coil request decoded. */
        val url: String,
        /** The tile's decode bounds, for byte-identical placeholder cache keys. */
        val decodeSize: CoilSize,
        /**
         * Optional caller-resolved shared-element key when multiple cards for
         * the same logical item can coexist on screen (e.g. duplicated TMDB
         * items across Home Seerr discover rows) so the destination binds to
         * the exact tapped tile.
         */
        val sharedElementKey: String? = null,
    )

    private const val MAX_ENTRIES = 4

    // Insertion-ordered; re-put removes first so the map stays LRU by tap recency.
    private val entries = LinkedHashMap<String, Entry>(MAX_ENTRIES)

    fun put(itemId: String, entry: Entry) {
        if (itemId.isBlank() || entry.url.isBlank()) return
        entries.remove(itemId)
        entries[itemId] = entry
        while (entries.size > MAX_ENTRIES) {
            entries.remove(entries.keys.first())
        }
    }

    fun peek(itemId: String): Entry? = entries[itemId]

    /** Drops [itemId]'s entry — tests and any future explicit invalidation. */
    fun clear(itemId: String) {
        entries.remove(itemId)
    }

    /** Drops every entry — tests only; production taps simply overwrite. */
    internal fun clearAll() {
        entries.clear()
    }

    internal val size: Int get() = entries.size
}

/**
 * Targetless preload of the destination poster's decode (the home-hero
 * rotation prefetch's posture): enqueued at tap time, it races the detail
 * screen's first-frame request by the nav-transition window and usually
 * lands the memory-cache entry before the morph lands, so the destination
 * request paints the real bitmap instead of the tile-sized placeholder.
 * Same URL + same decode size as the destination's first request → same
 * Coil cache keys. No-op on a blank URL.
 */
fun prefetchSharedArtwork(context: PlatformContext, url: String, decodeSize: CoilSize) {
    if (url.isBlank()) return
    SingletonImageLoader.get(context).enqueue(
        ImageRequest.Builder(context)
            .data(url)
            .size(decodeSize)
            .build()
    )
}

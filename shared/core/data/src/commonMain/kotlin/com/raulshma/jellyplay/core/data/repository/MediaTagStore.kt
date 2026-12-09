package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.MediaTagConfig
import com.raulshma.jellyplay.core.model.MediaTagEntry
import com.raulshma.jellyplay.core.model.TagLookOverride
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Hoisted extended-media-tags store (Wave 4.1): ONE owner for the plugin
 * tag-cache deltas + the user's Poster & Media Tags config, collected once
 * at list/detail hosts and provided down synchronously (zero per-card
 * effects). [entries] is keyed by normalized item id
 * ([com.raulshma.jellyplay.core.model.mediaTagKey]); [entriesByProvider]
 * indexes the same entries by `"tmdb:{id}"` / `"tvdb:{id}"` for cards whose
 * projection carries no Jellyfin id. When the plugin is absent the flows
 * stay empty and cards fall back to locally derived tags — the store never
 * blocks rendering.
 */
interface MediaTagStore {
    /** Server entries by normalized item id (mirror-persisted for offline). */
    val entries: StateFlow<Map<String, MediaTagEntry>>

    /** The same entries by provider key (`tmdb:{id}` / `tvdb:{id}`). */
    val entriesByProvider: StateFlow<Map<String, MediaTagEntry>>

    /** The user's media-tag config (driven by the library slice when wired). */
    val config: StateFlow<MediaTagConfig>

    /** Facet counts from the last facets pull (resolution/source/status buckets). */
    val facets: StateFlow<Map<String, Map<String, Int>>>

    /** Opt-in PlaybackInfo verdicts by normalized item id (tier-7 Status tag input). */
    val transcodeVerdicts: StateFlow<Map<String, Boolean>>

    /** Synchronous entry lookup for cards (null = not synced; local fallback applies). */
    fun entryFor(itemId: String): MediaTagEntry?

    /** Synchronous provider-key lookup (`tmdb`/`tvdb` + raw provider id). */
    fun entryForProvider(kind: String, providerId: String): MediaTagEntry?

    /** Pulls one incremental delta page into the store (gated on tag-cache; silent when off). */
    suspend fun refresh()

    /** Pulls facet counts (gated; silent when off). */
    suspend fun refreshFacets()

    /** Fetches (and caches) one item's entry on demand — person items for cast cards. */
    suspend fun ensureEntry(itemId: String): MediaTagEntry?

    /** Records an idle-viewport PlaybackInfo verdict (won direct play?) for tier 7. */
    fun recordTranscodeVerdict(itemId: String, wonPlayDirectly: Boolean)

    /**
     * Tier-7 probe (opt-in via config): PlaybackInfo-checks up to a bounded
     * batch of not-yet-verdicted [itemIds] and records each verdict. No-op
     * while the probe pref is off (the default) or the plugin gate is shut.
     */
    suspend fun probeTranscodeVerdicts(itemIds: Collection<String>)

    /** Admin look overrides (server-wide, ≤500 keys server-side). */
    suspend fun lookOverrides(): List<TagLookOverride>

    /** Sets one admin look override; null when gated off or rejected. */
    suspend fun putLookOverride(itemId: String, scope: String, lookJson: String): TagLookOverride?

    /** Deletes one admin look override. */
    suspend fun deleteLookOverride(itemId: String, scope: String): Boolean

    /** Forces a full server rebuild (admin only); returns the built count. */
    suspend fun rebuildCache(): Int
}

/** No-op seam for graphs constructed without the plugin routes. */
object NoopMediaTagStore : MediaTagStore {
    override val entries: StateFlow<Map<String, MediaTagEntry>> =
        MutableStateFlow(emptyMap())
    override val entriesByProvider: StateFlow<Map<String, MediaTagEntry>> =
        MutableStateFlow(emptyMap())
    override val config: StateFlow<MediaTagConfig> =
        MutableStateFlow(MediaTagConfig())
    override val facets: StateFlow<Map<String, Map<String, Int>>> =
        MutableStateFlow(emptyMap())
    override val transcodeVerdicts: StateFlow<Map<String, Boolean>> =
        MutableStateFlow(emptyMap())

    override fun entryFor(itemId: String): MediaTagEntry? = null

    override fun entryForProvider(kind: String, providerId: String): MediaTagEntry? = null

    override suspend fun refresh() = Unit

    override suspend fun refreshFacets() = Unit

    override suspend fun ensureEntry(itemId: String): MediaTagEntry? = null

    override fun recordTranscodeVerdict(itemId: String, wonPlayDirectly: Boolean) = Unit

    override suspend fun probeTranscodeVerdicts(itemIds: Collection<String>) = Unit

    override suspend fun lookOverrides(): List<TagLookOverride> = emptyList()

    override suspend fun putLookOverride(itemId: String, scope: String, lookJson: String): TagLookOverride? = null

    override suspend fun deleteLookOverride(itemId: String, scope: String): Boolean = false

    override suspend fun rebuildCache(): Int = 0
}

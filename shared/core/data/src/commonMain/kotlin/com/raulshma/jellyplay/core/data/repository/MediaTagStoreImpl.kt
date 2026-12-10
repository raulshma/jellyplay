package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginGateCall
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.datastore.identity.ServerIdentityStore
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.MediaTagConfig
import com.raulshma.jellyplay.core.model.MediaTagEntry
import com.raulshma.jellyplay.core.model.TagLookOverride
import com.raulshma.jellyplay.core.model.mediaTagKey
import com.raulshma.jellyplay.core.network.api.JellyPlayMediaTagsRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/**
 * Plugin-backed [MediaTagStore]: incremental tag-cache deltas
 * merged into a hoisted map, mirrored into the shared user-preferences
 * DataStore (cursor + filter revision + strip digest + a capped entry
 * snapshot) so cards keep their tags offline and across restarts. The
 * user's [MediaTagConfig] rides the library slice when wired. Every server
 * call rides the `tag-cache` imperative gate; a closed gate leaves the
 * mirrored snapshot (or local fallback) standing.
 */
class MediaTagStoreImpl(
    private val routes: JellyPlayMediaTagsRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
    private val identityStore: ServerIdentityStore? = null,
    private val libraryStore: LibraryStore? = null,
    private val dataStore: DataStore<Preferences>? = null,
    private val scope: CoroutineScope? = null,
    private val playbackClient: com.raulshma.jellyplay.core.network.api.PlaybackApiClient? = null,
) : MediaTagStore {

    private val gatedCall = JellyPlayPluginGateCall(statusStore, featureGate)

    private val _entries = MutableStateFlow<Map<String, MediaTagEntry>>(emptyMap())
    override val entries: StateFlow<Map<String, MediaTagEntry>> = _entries

    private val _entriesByProvider = MutableStateFlow<Map<String, MediaTagEntry>>(emptyMap())
    override val entriesByProvider: StateFlow<Map<String, MediaTagEntry>> = _entriesByProvider

    private val _config = MutableStateFlow(MediaTagConfig())
    override val config: StateFlow<MediaTagConfig> = _config

    private val _facets = MutableStateFlow<Map<String, Map<String, Int>>>(emptyMap())
    override val facets: StateFlow<Map<String, Map<String, Int>>> = _facets

    private val _transcodeVerdicts = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    override val transcodeVerdicts: StateFlow<Map<String, Boolean>> = _transcodeVerdicts

    private val json = Json { ignoreUnknownKeys = true }

    private val mutex = Mutex()
    private var cursor: Long = 0L
    private var filterRevision: String? = null
    private var stripDigest: String? = null

    init {
        val appScope = scope
        if (appScope != null) {
            libraryStore?.let { library ->
                appScope.launch {
                    library.library.collect { slice ->
                        _config.value = slice.mediaTagConfig
                    }
                }
            }
            dataStore?.let { store ->
                appScope.launch {
                    runCatchingRethrowingCancellation {
                        val prefs = store.data.first()
                        prefs[KEY_SNAPSHOT_JSON]?.let { text ->
                            runCatchingRethrowingCancellation {
                                json.decodeFromString<Map<String, MediaTagEntry>>(text)
                            }.getOrNull()?.let { snapshot ->
                                _entries.value = snapshot
                                _entriesByProvider.value = providerIndex(snapshot.values)
                            }
                        }
                        cursor = prefs[KEY_CURSOR] ?: 0L
                        filterRevision = prefs[KEY_FILTER_REVISION]
                        stripDigest = prefs[KEY_STRIP_DIGEST]
                    }
                }
            }
        }
    }

    override fun entryFor(itemId: String): MediaTagEntry? = _entries.value[mediaTagKey(itemId)]

    override fun entryForProvider(kind: String, providerId: String): MediaTagEntry? =
        _entriesByProvider.value[providerKey(kind, providerId)]

    override suspend fun refresh() {
        // userId first (the former ladder's order): no gate probe is spent
        // on a call that cannot be made without a signed-in user.
        val userId = currentUserId() ?: return
        gatedCall.call(routes, JellyPlayPluginFeatures.TagCache, Unit) { api ->
            mutex.withLock {
                val delta = api.getTagCache(
                    userId = userId,
                    since = cursor,
                    filterRevision = filterRevision,
                    knownStrip = stripDigest,
                ).getOrNull()
                if (delta != null) {
                    val merged = if (delta.full) {
                        delta.entries.associateBy { mediaTagKey(it.itemId) }
                    } else {
                        _entries.value + delta.entries.associateBy { mediaTagKey(it.itemId) }
                    }
                    applyEntries(merged)
                    cursor = delta.headRevision.takeIf { it > 0 } ?: merged.values.maxOfOrNull { it.revision } ?: cursor
                    filterRevision = delta.filterRevision.takeIf { it.isNotEmpty() }
                    stripDigest = delta.stripDigest.takeIf { it.isNotEmpty() }
                    delta.facets?.let { _facets.value = it }
                    persistLocked()
                }
            }
        }
    }

    override suspend fun refreshFacets() {
        val userId = currentUserId() ?: return
        gatedCall.call(routes, JellyPlayPluginFeatures.TagCache, Unit) { api ->
            val delta = api.getTagCache(
                userId = userId,
                since = cursor,
                filterRevision = filterRevision,
                knownStrip = stripDigest,
                facets = true,
                limit = 1,
            ).getOrNull()
            delta?.facets?.let { _facets.value = it }
        }
    }

    override suspend fun ensureEntry(itemId: String): MediaTagEntry? {
        entryFor(itemId)?.let { return it }
        return gatedCall.call(routes, JellyPlayPluginFeatures.TagCache, null) { api ->
            val entry = api.getTagCacheItem(itemId).getOrNull()
            if (entry != null) {
                mutex.withLock {
                    applyEntries(_entries.value + (mediaTagKey(entry.itemId) to entry))
                    persistLocked()
                }
            }
            entry
        }
    }

    override fun recordTranscodeVerdict(itemId: String, wonPlayDirectly: Boolean) {
        _transcodeVerdicts.value = _transcodeVerdicts.value + (mediaTagKey(itemId) to wonPlayDirectly)
    }

    override suspend fun probeTranscodeVerdicts(itemIds: Collection<String>) {
        if (!_config.value.transcodeProbeEnabled) return
        val client = playbackClient ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.TagCache)) return
        val pending = itemIds.distinct()
            .filter { mediaTagKey(it) !in _transcodeVerdicts.value }
            .take(MAX_PROBE_BATCH)
        for (itemId in pending) {
            val result = runCatchingRethrowingCancellation {
                client.fetchPlaybackInfo(
                    itemId = itemId,
                    mediaSourceId = "",
                    startTimeTicks = 0L,
                    audioStreamIndex = null,
                    subtitleStreamIndex = null,
                    maxStreamingBitrateBits = null,
                    mode = com.raulshma.jellyplay.core.model.PlaybackMode.AUTO,
                    playerType = com.raulshma.jellyplay.core.model.PlayerType.EXO_PLAYER,
                )
            }.getOrNull()?.getOrNull() ?: continue
            val source = result.mediaSources.firstOrNull() ?: continue
            recordTranscodeVerdict(
                itemId,
                source.supportsDirectPlay || source.supportsDirectStream,
            )
        }
    }

    override suspend fun lookOverrides(): List<TagLookOverride> {
        val api = routes ?: return emptyList()
        if (!gatedCall.openNow(JellyPlayPluginFeatures.TagCache)) return emptyList()
        return api.getTagLookOverrides().getOrNull().orEmpty()
    }

    override suspend fun putLookOverride(itemId: String, scope: String, lookJson: String): TagLookOverride? {
        val api = routes ?: return null
        if (!gatedCall.openNow(JellyPlayPluginFeatures.TagCache)) return null
        return api.putTagLookOverride(itemId, scope, lookJson).getOrNull()
    }

    override suspend fun deleteLookOverride(itemId: String, scope: String): Boolean {
        val api = routes ?: return false
        if (!gatedCall.openNow(JellyPlayPluginFeatures.TagCache)) return false
        return api.deleteTagLookOverride(itemId, scope).isSuccess
    }

    override suspend fun rebuildCache(): Int {
        val api = routes ?: return 0
        if (!gatedCall.openNow(JellyPlayPluginFeatures.TagCache)) return 0
        return api.rebuildTagCache().getOrNull() ?: 0
    }

    // ── Internals ─────────────────────────────────────────────────────────

    private suspend fun currentUserId(): String? =
        identityStore?.activeUserId?.first()?.takeIf { it.isNotBlank() }

    private fun applyEntries(merged: Map<String, MediaTagEntry>) {
        _entries.value = merged
        _entriesByProvider.value = providerIndex(merged.values)
    }

    private fun providerIndex(entries: Collection<MediaTagEntry>): Map<String, MediaTagEntry> {
        val index = mutableMapOf<String, MediaTagEntry>()
        for (entry in entries) {
            entry.tmdbId?.let { index[providerKey("tmdb", it)] = entry }
            entry.seriesTmdbId?.let { index[providerKey("tmdb", it)] = index[providerKey("tmdb", it)] ?: entry }
            entryId(entry.itemId).let { index[providerKey("self", it)] = entry }
        }
        return index
    }

    private fun entryId(itemId: String): String = itemId

    private fun providerKey(kind: String, providerId: String): String =
        kind.lowercase() + ":" + providerId.lowercase()

    /** Persists cursor + a capped newest-first snapshot (the offline mirror). Caller holds [mutex]. */
    private suspend fun persistLocked() {
        val store = dataStore ?: return
        val capped = if (_entries.value.size > MAX_PERSISTED_ENTRIES) {
            _entries.value.entries
                .sortedByDescending { it.value.revision }
                .take(MAX_PERSISTED_ENTRIES)
                .associate { it.key to it.value }
        } else {
            _entries.value
        }
        val snapshotText = runCatchingRethrowingCancellation {
            json.encodeToString(capped)
        }.getOrNull() ?: return
        store.edit { prefs ->
            prefs[KEY_SNAPSHOT_JSON] = snapshotText
            prefs[KEY_CURSOR] = cursor
            filterRevision?.let { prefs[KEY_FILTER_REVISION] = it }
            stripDigest?.let { prefs[KEY_STRIP_DIGEST] = it }
        }
    }

    companion object {
        private val KEY_SNAPSHOT_JSON = stringPreferencesKey("media_tags.snapshot_json")
        private val KEY_CURSOR = longPreferencesKey("media_tags.cursor")
        private val KEY_FILTER_REVISION = stringPreferencesKey("media_tags.filter_revision")
        private val KEY_STRIP_DIGEST = stringPreferencesKey("media_tags.strip_digest")

        /** Offline mirror cap (newest revisions kept; the server re-serves the rest on delta). */
        const val MAX_PERSISTED_ENTRIES = 3000

        /** Tier-7 probe batch cap per host idle pass. */
        const val MAX_PROBE_BATCH = 12
    }
}

package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.data.session.isAvailableNowOrProbe
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.CatchUpDeckFilters
import com.raulshma.jellyplay.core.model.CatchUpEntry
import com.raulshma.jellyplay.core.model.CatchUpSummary
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.PlayedStatus
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.model.catchUpDeckCandidates
import com.raulshma.jellyplay.core.network.api.JellyPlayCatchUpRoutes
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Plugin-backed [CatchUpRepository] with a DataStore dismissed mirror
 * (the HiddenContentRepository precedent): dismissals land locally first
 * so the deck sampler excludes them offline, then ride the gated plugin
 * log best-effort.
 */
class CatchUpRepositoryImpl(
    private val routes: JellyPlayCatchUpRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
    private val libraryApiClient: LibraryApiClient? = null,
    private val dataStore: DataStore<Preferences>? = null,
    private val scope: CoroutineScope? = null,
) : CatchUpRepository {

    private val _localDismissed = MutableStateFlow<List<String>>(emptyList())
    override val localDismissed: StateFlow<List<String>> = _localDismissed

    private val json = Json { ignoreUnknownKeys = true }

    init {
        val store = dataStore
        val appScope = scope
        if (store != null && appScope != null) {
            appScope.launch {
                runCatchingRethrowingCancellation {
                    val prefs = store.data.first()
                    prefs[KEY_DISMISSED_JSON]?.let { text ->
                        runCatchingRethrowingCancellation {
                            json.decodeFromString<List<String>>(text)
                        }.getOrNull()?.let { _localDismissed.value = it }
                    }
                }
            }
        }
    }

    override suspend fun record(itemId: String, action: CatchUpAction, itemName: String?): Boolean {
        if (itemId.isBlank()) return false
        if (action == CatchUpAction.DISMISSED && itemId !in _localDismissed.value) {
            _localDismissed.value = _localDismissed.value + itemId
            persistDismissed()
        }
        val api = routes ?: return true
        val store = statusStore ?: return true
        store.ensureAvailable()
        if (!featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.CatchUp)) return true
        return api.recordCatchUp(itemId, action, itemName).isSuccess
    }

    override suspend fun undo(): Boolean {
        var undone = false
        val api = routes
        val store = statusStore
        if (api != null && store != null) {
            store.ensureAvailable()
            if (featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.CatchUp)) {
                undone = api.undoCatchUp().isSuccess
            }
        }
        // Local mirror pop is unconditional: the deck's undo always retreats locally.
        if (_localDismissed.value.isNotEmpty()) {
            _localDismissed.value = _localDismissed.value.dropLast(1)
            persistDismissed()
            undone = true
        }
        return undone
    }

    override suspend fun dismissedIds(): Set<String> {
        val local = _localDismissed.value.toSet()
        val api = routes ?: return local
        val store = statusStore ?: return local
        store.ensureAvailable()
        if (!featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.CatchUp)) return local
        val server = api.getCatchUpDismissed().getOrNull() ?: return local
        return local + server
    }

    override suspend fun sampleDeck(filters: CatchUpDeckFilters): Result<List<MediaItem>> {
        val client = libraryApiClient ?: return Result.success(emptyList())
        val sampled = client.getMediaItems(
            parentId = null,
            filters = LibraryFilters(
                mediaTypes = filters.mediaTypes(),
                sortBy = SortOption.RANDOM,
                playedStatus = if (filters.unwatchedOnly) PlayedStatus.UNPLAYED else PlayedStatus.ALL,
            ),
            startIndex = 0,
            limit = DECK_SAMPLE_LIMIT,
        ).getOrElse { return Result.failure(it) }.items
        val dismissed = dismissedIds()
        return Result.success(catchUpDeckCandidates(sampled, dismissed, filters).take(DECK_BATCH_SIZE))
    }

    override suspend fun seasonsOf(seriesId: String): Result<List<MediaItem>> {
        val client = libraryApiClient ?: return Result.success(emptyList())
        return client.getSeasons(seriesId)
    }

    override suspend fun feed(
        userId: String?,
        action: CatchUpAction?,
        search: String?,
        since: Long?,
        limit: Int,
    ): List<CatchUpEntry> {
        val api = routes ?: return emptyList()
        if (!gate()) return emptyList()
        return api.getCatchUpFeed(userId, action, search, since, limit).getOrNull().orEmpty()
    }

    override suspend fun summary(): CatchUpSummary? {
        val api = routes ?: return null
        if (!gate()) return null
        return api.getCatchUpSummary().getOrNull()
    }

    private suspend fun gate(): Boolean {
        val store = statusStore ?: return false
        store.ensureAvailable()
        return featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.CatchUp)
    }

    private suspend fun persistDismissed() {
        val store = dataStore ?: return
        val text = runCatchingRethrowingCancellation {
            json.encodeToString(_localDismissed.value)
        }.getOrNull() ?: return
        store.edit { prefs -> prefs[KEY_DISMISSED_JSON] = text }
    }

    companion object {
        private val KEY_DISMISSED_JSON = stringPreferencesKey("catchup.dismissed_json")

        /** Raw random sample pulled per batch (the fold then cuts it to the deck size). */
        const val DECK_SAMPLE_LIMIT = 100

        /** Deck batch size (JE parity: 40-item batches). */
        const val DECK_BATCH_SIZE = 40
    }
}

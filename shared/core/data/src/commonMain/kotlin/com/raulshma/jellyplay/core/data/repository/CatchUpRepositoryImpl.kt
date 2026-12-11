package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginGateCall
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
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

    private val gatedCall = JellyPlayPluginGateCall(statusStore, featureGate)

    private val json = Json { ignoreUnknownKeys = true }

    private val mirror = JsonSnapshotMirror(
        dataStore = dataStore,
        scope = scope,
        key = KEY_DISMISSED_JSON,
        serializer = ListSerializer(String.serializer()),
        json = json,
        initial = emptyList(),
    )

    override val localDismissed: StateFlow<List<String>> = mirror.value

    override suspend fun record(itemId: String, action: CatchUpAction, itemName: String?): Boolean {
        if (itemId.isBlank()) return false
        if (action == CatchUpAction.DISMISSED && itemId !in localDismissed.value) {
            mirror.update { current -> if (itemId in current) current else current + itemId }
        }
        // Unwired/gated-off falls back to true (fail-open — the local
        // dismissal above already landed).
        return gatedCall.call(routes, JellyPlayPluginFeatures.CatchUp, true) { api ->
            api.recordCatchUp(itemId, action, itemName).isSuccess
        }
    }

    override suspend fun undo(): Boolean {
        val serverUndone = gatedCall.call(routes, JellyPlayPluginFeatures.CatchUp, false) { api ->
            api.undoCatchUp().isSuccess
        }
        // Local mirror pop is unconditional: the deck's undo always retreats locally.
        val hasLocal = mirror.updateWithResult { current ->
            val hadLocal = current.isNotEmpty()
            (if (hadLocal) current.dropLast(1) else current) to hadLocal
        }
        return serverUndone || hasLocal
    }

    override suspend fun dismissedIds(): Set<String> {
        val local = localDismissed.value.toSet()
        return gatedCall.call(routes, JellyPlayPluginFeatures.CatchUp, local) { api ->
            api.getCatchUpDismissed().getOrNull()?.let { server -> local + server } ?: local
        }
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
        if (!gatedCall.openNow(JellyPlayPluginFeatures.CatchUp)) return emptyList()
        return api.getCatchUpFeed(userId, action, search, since, limit).getOrNull().orEmpty()
    }

    override suspend fun summary(): CatchUpSummary? {
        val api = routes ?: return null
        if (!gatedCall.openNow(JellyPlayPluginFeatures.CatchUp)) return null
        return api.getCatchUpSummary().getOrNull()
    }

    companion object {
        private val KEY_DISMISSED_JSON = stringPreferencesKey("catchup.dismissed_json")

        /** Raw random sample pulled per batch (the fold then cuts it to the deck size). */
        const val DECK_SAMPLE_LIMIT = 100

        /** Deck batch size (40-item batches). */
        const val DECK_BATCH_SIZE = 40
    }
}

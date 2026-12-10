package com.raulshma.jellyplay.core.data.random

import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.PlayedStatus
import com.raulshma.jellyplay.core.model.RandomPickOutcome
import com.raulshma.jellyplay.core.model.RandomPickerConfig
import com.raulshma.jellyplay.core.model.RandomPickerContainerKind
import com.raulshma.jellyplay.core.model.RandomPickerContainerRef
import com.raulshma.jellyplay.core.model.RandomPickerSelection
import com.raulshma.jellyplay.core.model.RandomPickerSource
import com.raulshma.jellyplay.core.model.SortOption
import com.raulshma.jellyplay.core.network.api.CollectionApiClient
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.network.api.PlaylistApiClient
import com.raulshma.jellyplay.core.network.api.PlaylistEntriesApiClient
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Library-wide Random Picker controller: samples up to 100 matching items from
 * the configured source (currently viewed Playlist/Collection first, a pinned
 * Playlist or Collection, or the whole library) using [SortOption.RANDOM] and
 * navigates to a single random item's detail screen without auto-playing.
 */
interface RandomPickerController {
    val config: Flow<RandomPickerConfig>

    /** One-shot launch-intent signal (e.g. Android launcher shortcut) consumed by the picker host. */
    val pendingExternalPick: StateFlow<Boolean>

    fun requestExternalPick()

    fun consumeExternalPick()

    suspend fun updateConfig(config: RandomPickerConfig)

    suspend fun listContainers(): Result<List<RandomPickerContainerRef>>

    suspend fun pickRandom(
        activeContext: RandomPickerContainerRef? = null,
        excludeItemId: String? = null,
        overrideConfig: RandomPickerConfig? = null,
        activeItemId: String? = null,
    ): Result<RandomPickOutcome>
}

class RandomPickerControllerImpl(
    private val libraryApiClient: LibraryApiClient,
    private val collectionApiClient: CollectionApiClient,
    private val playlistApiClient: PlaylistApiClient,
    private val playlistEntriesApiClient: PlaylistEntriesApiClient,
    private val libraryStore: LibraryStore,
    private val random: Random = Random.Default,
) : RandomPickerController {

    private var lastPickedItemId: String? = null
    private var cachedContainers: List<RandomPickerContainerRef>? = null

    private val _pendingExternalPick = MutableStateFlow(false)
    override val pendingExternalPick: StateFlow<Boolean> = _pendingExternalPick.asStateFlow()

    override fun requestExternalPick() {
        _pendingExternalPick.value = true
    }

    override fun consumeExternalPick() {
        _pendingExternalPick.value = false
    }

    override val config: Flow<RandomPickerConfig> =
        libraryStore.library.map { it.randomPickerConfig }.distinctUntilChanged()

    override suspend fun updateConfig(config: RandomPickerConfig) {
        libraryStore.setRandomPickerConfig(config)
    }

    override suspend fun listContainers(): Result<List<RandomPickerContainerRef>> {
        val collectionsResult = collectionApiClient.getCollections(limit = 100)
        val playlistsResult = playlistApiClient.getPlaylists(limit = 100)
        if (collectionsResult.isFailure && playlistsResult.isFailure) {
            return Result.failure(
                collectionsResult.exceptionOrNull()
                    ?: playlistsResult.exceptionOrNull()
                    ?: IllegalStateException("Failed to load playlists and collections"),
            )
        }
        val refs = buildList {
            collectionsResult.getOrDefault(emptyList()).forEach { col ->
                add(
                    RandomPickerContainerRef(
                        id = col.id,
                        name = col.name,
                        kind = RandomPickerContainerKind.COLLECTION,
                    ),
                )
            }
            playlistsResult.getOrDefault(emptyList()).forEach { pl ->
                add(
                    RandomPickerContainerRef(
                        id = pl.id,
                        name = pl.name,
                        kind = RandomPickerContainerKind.PLAYLIST,
                    ),
                )
            }
        }.sortedBy { it.name.lowercase() }
        cachedContainers = refs
        return Result.success(refs)
    }

    override suspend fun pickRandom(
        activeContext: RandomPickerContainerRef?,
        excludeItemId: String?,
        overrideConfig: RandomPickerConfig?,
        activeItemId: String?,
    ): Result<RandomPickOutcome> {
        val effectiveConfig = overrideConfig ?: libraryStore.library.value.randomPickerConfig
        val avoidId = excludeItemId ?: lastPickedItemId

        val resolvedActiveContext = when {
            effectiveConfig.source != RandomPickerSource.CURRENT_CONTEXT_FIRST -> null
            activeContext != null -> enrichContainerName(activeContext)
            !activeItemId.isNullOrBlank() -> resolveContainerById(activeItemId)
            else -> null
        }

        val preferredContainers = buildList {
            when (effectiveConfig.source) {
                RandomPickerSource.CURRENT_CONTEXT_FIRST -> {
                    if (resolvedActiveContext != null) add(resolvedActiveContext)
                    effectiveConfig.pinnedContainer
                        ?.takeIf { it.id != resolvedActiveContext?.id }
                        ?.let { add(it) }
                }
                RandomPickerSource.PINNED_CONTAINER -> {
                    effectiveConfig.pinnedContainer?.let { add(it) }
                }
                RandomPickerSource.WHOLE_LIBRARY -> Unit
            }
        }

        var triedScopedContainer = false
        for (container in preferredContainers) {
            triedScopedContainer = true
            val sampled = sampleFromContainer(container, effectiveConfig)
            val chosen = RandomPickerSelection.pick(sampled, excludeItemId = avoidId, random = random)
            if (chosen != null) {
                lastPickedItemId = chosen.id
                return Result.success(
                    RandomPickOutcome(
                        item = chosen,
                        sourceLabel = container.name.ifBlank { null },
                        fellBackToLibrary = false,
                    ),
                )
            }
        }

        // Whole-library query (primary when source == WHOLE_LIBRARY, or graceful fallback when scoped container had 0 matches).
        val filters = LibraryFilters(
            mediaTypes = effectiveConfig.effectiveMediaTypes,
            sortBy = SortOption.RANDOM,
            playedStatus = if (effectiveConfig.unwatchedOnly) PlayedStatus.UNPLAYED else PlayedStatus.ALL,
        )
        val libraryResult = libraryApiClient.getMediaItems(
            parentId = null,
            filters = filters,
            startIndex = 0,
            limit = RandomPickerSelection.SAMPLE_LIMIT,
        )
        val items = libraryResult.getOrElse { return Result.failure(it) }.items
        val candidates = RandomPickerSelection.filterCandidates(items, effectiveConfig)
            .ifEmpty { items }
        val chosen = RandomPickerSelection.pick(candidates, excludeItemId = avoidId, random = random)
            ?: return Result.failure(NoSuchElementException("No matching library items found"))

        lastPickedItemId = chosen.id
        return Result.success(
            RandomPickOutcome(
                item = chosen,
                sourceLabel = null,
                fellBackToLibrary = triedScopedContainer,
            ),
        )
    }

    private suspend fun sampleFromContainer(
        container: RandomPickerContainerRef,
        config: RandomPickerConfig,
    ): List<com.raulshma.jellyplay.core.model.MediaItem> {
        val rawItems = when (container.kind) {
            RandomPickerContainerKind.COLLECTION -> collectionApiClient
                .getCollectionItems(container.id, startIndex = 0, limit = RandomPickerSelection.SAMPLE_LIMIT)
                .getOrNull()
                ?.items
                .orEmpty()

            RandomPickerContainerKind.PLAYLIST -> playlistEntriesApiClient
                .getPlaylistEntries(container.id, startIndex = 0, limit = RandomPickerSelection.SAMPLE_LIMIT)
                .getOrNull()
                ?.entries
                ?.map { it.item }
                .orEmpty()
        }
        return RandomPickerSelection.filterCandidates(rawItems, config)
    }

    private fun enrichContainerName(container: RandomPickerContainerRef): RandomPickerContainerRef {
        if (container.name.isNotBlank()) return container
        val matchedName = cachedContainers?.firstOrNull { it.id == container.id }?.name
        return if (!matchedName.isNullOrBlank()) container.copy(name = matchedName) else container
    }

    private suspend fun resolveContainerById(itemId: String): RandomPickerContainerRef? {
        cachedContainers?.firstOrNull { it.id == itemId }?.let { return it }
        return listContainers().getOrNull()?.firstOrNull { it.id == itemId }
    }
}

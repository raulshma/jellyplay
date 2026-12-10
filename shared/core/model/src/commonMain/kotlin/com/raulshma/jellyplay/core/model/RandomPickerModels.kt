package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlin.random.Random
import kotlinx.serialization.Serializable

/**
 * Source preference for the Library-Wide Random Picker:
 * - [WHOLE_LIBRARY]: sample across all matching movies/shows in the library.
 * - [PINNED_CONTAINER]: sample from [RandomPickerConfig.pinnedContainer] first,
 *   falling back to the whole library if empty or unset.
 * - [CURRENT_CONTEXT_FIRST]: when invoked while browsing a Playlist or
 *   Collection, sample from that container first; otherwise use
 *   [RandomPickerConfig.pinnedContainer] or the whole library.
 */
@Serializable
enum class RandomPickerSource {
    WHOLE_LIBRARY,
    PINNED_CONTAINER,
    CURRENT_CONTEXT_FIRST,
}

@Serializable
enum class RandomPickerContainerKind {
    PLAYLIST,
    COLLECTION,
}

@Immutable
@Serializable
data class RandomPickerContainerRef(
    val id: String,
    val name: String,
    val kind: RandomPickerContainerKind,
)

@Immutable
@Serializable
data class RandomPickerConfig(
    val includeMovies: Boolean = true,
    val includeShows: Boolean = true,
    val unwatchedOnly: Boolean = false,
    val source: RandomPickerSource = RandomPickerSource.CURRENT_CONTEXT_FIRST,
    val pinnedContainer: RandomPickerContainerRef? = null,
) {
    /**
     * Effective media types to request from the library. If the user untoggles
     * both movies and shows, treat as both enabled so picking stays actionable.
     */
    val effectiveMediaTypes: List<MediaType>
        get() = buildList {
            if (includeMovies) add(MediaType.MOVIE)
            if (includeShows) add(MediaType.SERIES)
            if (isEmpty()) {
                add(MediaType.MOVIE)
                add(MediaType.SERIES)
            }
        }
}

@Immutable
data class RandomPickOutcome(
    val item: MediaItem,
    val sourceLabel: String? = null,
    val fellBackToLibrary: Boolean = false,
)

/**
 * Pure filtering and selection algebra for the Library-Wide Random Picker:
 * filters container candidates by [RandomPickerConfig] (movies/shows/unwatched)
 * and selects a random item, avoiding immediate repeats when another candidate
 * exists.
 */
object RandomPickerSelection {
    const val SAMPLE_LIMIT: Int = 100

    fun filterCandidates(
        items: List<MediaItem>,
        config: RandomPickerConfig,
    ): List<MediaItem> {
        val allowedTypes = config.effectiveMediaTypes.toSet()
        return items.filter { item ->
            item.mediaType in allowedTypes && (!config.unwatchedOnly || !item.isPlayed)
        }
    }

    fun pick(
        candidates: List<MediaItem>,
        excludeItemId: String? = null,
        random: Random = Random.Default,
    ): MediaItem? {
        if (candidates.isEmpty()) return null
        val pool = if (excludeItemId != null && candidates.size > 1) {
            candidates.filterNot { it.id == excludeItemId }.ifEmpty { candidates }
        } else {
            candidates
        }
        return pool[random.nextInt(pool.size)]
    }
}

package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.PlaylistEntry

/** The playlist header's stats over the swept entry list: the server's item count and the summed runtime. */
@Immutable
data class PlaylistStats(
    val itemCount: Int,
    /** Summed runtime over every entry; null while the sweep is incomplete or no entry carries a runtime. */
    val runtimeTicks: Long?,
)

/**
 * The header's "N items · runtime" line (pure, beside the header that renders
 * it): the count is the server's total — exact from the first page — while
 * the runtime is the sum over the entries on screen and therefore published
 * only once the sweep is complete ([PlaylistEntriesState.hasMore] false): a
 * runtime over a prefix would read as the playlist's.
 */
internal fun playlistStats(state: PlaylistEntriesState): PlaylistStats = PlaylistStats(
    itemCount = maxOf(state.totalCount, state.entries.size),
    runtimeTicks = state.entries.sumOf { it.item.runTimeTicks ?: 0L }
        .takeIf { it > 0L && !state.hasMore },
)

/**
 * The entries a playlist's Shuffle dispatches with: the Play set
 * ([playlistPlaybackEntries]) in a random order — the same playable/downloaded
 * filter, so an undownloaded row of the offline copy is never shuffled in.
 * [random] is injected so the test pins the permutation source; the screen
 * passes [kotlin.random.Random.Default].
 */
internal fun shuffledPlaylistPlaybackEntries(
    entries: List<PlaylistEntry>,
    isLocal: Boolean,
    downloadedIds: Set<String>,
    random: kotlin.random.Random,
): List<PlaylistEntry> = playlistPlaybackEntries(entries, isLocal, downloadedIds).shuffled(random)

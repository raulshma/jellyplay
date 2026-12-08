package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.isAudioType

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

/** The audio queue a playlist dispatch starts: the tracks, and where playback begins among them. */
@Immutable
data class PlaylistAudioQueue(
    val tracks: List<MediaItem>,
    /** A position in [tracks] — the dispatch's start entry, counted among the tracks. */
    val startIndex: Int,
)

/**
 * The audio queue for a Play or Shuffle dispatch whose start entry is a
 * track: the dispatch list's ([entries]) audio entries IN THE LIST'S ORDER,
 * so Shuffle's permutation ([shuffledPlaylistPlaybackEntries]) is the queue,
 * and the seat of the entry at [startIndex] among them. The screen hands the
 * result to the VM as given — a queue rebuilt from the saved list would play
 * Shuffle in order. Null when the start entry is not a track or the list is
 * empty (a video start queues nothing here).
 */
internal fun playlistAudioQueue(entries: List<PlaylistEntry>, startIndex: Int): PlaylistAudioQueue? {
    val start = startIndex.coerceAtMost(entries.lastIndex)
    if (start < 0 || !entries[start].item.mediaType.isAudioType) return null
    return PlaylistAudioQueue(
        tracks = entries.filter { it.item.mediaType.isAudioType }.map { it.item },
        startIndex = entries.take(start).count { it.item.mediaType.isAudioType },
    )
}

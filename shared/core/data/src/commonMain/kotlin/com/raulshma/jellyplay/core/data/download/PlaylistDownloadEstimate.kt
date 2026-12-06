package com.raulshma.jellyplay.core.data.download

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.maxBitrate

/** Jellyfin's time unit: 10,000,000 ticks per second. */
private const val TICKS_PER_SECOND = 10_000_000L

/**
 * One playlist entry's download footprint, as [DownloadIntake.estimatePlaylist]
 * resolved it from the entry's detail: the media source's size and the item's
 * runtime, either of which the server may withhold (null).
 */
@Immutable
data class PlaylistItemFootprint(
    val itemId: String,
    val sizeBytes: Long?,
    val runTimeTicks: Long?,
)

/**
 * The entry's estimated bytes at [quality]: the smaller of the source size
 * and the quality's bitrate cap over the runtime — a transcode is bounded
 * by its cap, so a 4K remux at 720p reads roughly cap × runtime, while an
 * entry already under the cap (or an unknown one, size withheld) reads its
 * source size. Null when neither is known. Pure arithmetic over the resolved
 * footprint, so a quality-chip tap re-estimates without another fetch.
 */
fun PlaylistItemFootprint.estimatedBytesAt(quality: DownloadQuality): Long? {
    val size = sizeBytes
    val cap = quality.maxBitrate ?: return size
    val ticks = runTimeTicks ?: return size
    val capBytes = cap.toLong() * ticks / TICKS_PER_SECOND / 8L
    return if (size == null) capBytes else minOf(size, capBytes)
}

/**
 * The playlist batch's byte estimate at [quality]: the sum over every
 * footprint that knows anything. Null while nothing is known yet ("Unknown"),
 * a lower bound while some entries are unknown (the caller shows that count
 * beside the total).
 */
fun playlistEstimateBytes(footprints: Collection<PlaylistItemFootprint>, quality: DownloadQuality): Long? =
    footprints.mapNotNull { it.estimatedBytesAt(quality) }.takeIf { it.isNotEmpty() }?.sumOf { it }

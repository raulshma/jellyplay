package com.raulshma.jellyplay.core.data.download

import androidx.compose.runtime.Immutable

/**
 * One playlist entry's download footprint, as [DownloadIntake.estimatePlaylist]
 * resolved it from the entry's detail: the media source's size, which the
 * server may withhold (null).
 *
 * The quality chips do not enter it. A download transfers the ORIGINAL file —
 * its URL is `/Videos/{id}/stream?static=true`, which the server answers with
 * the file itself and no transcode (and the `maxBitrate` the URL also carries
 * is not a parameter of that route) — so every quality moves the same bytes
 * and the size is the whole footprint.
 */
@Immutable
data class PlaylistItemFootprint(
    val itemId: String,
    val sizeBytes: Long?,
)

/**
 * The playlist batch's byte estimate: the sum over every footprint that
 * knows a size. Null while nothing is known ("Unknown"), a lower bound while
 * some entries are unknown.
 */
fun playlistEstimateBytes(footprints: Collection<PlaylistItemFootprint>): Long? =
    footprints.mapNotNull { it.sizeBytes }.takeIf { it.isNotEmpty() }?.sumOf { it }

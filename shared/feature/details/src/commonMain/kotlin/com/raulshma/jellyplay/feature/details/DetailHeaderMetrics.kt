package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.preferredMediaSource
import kotlinx.datetime.LocalDate

internal enum class DetailWatchProgressMode {
    PERCENT,
    WATCHED,
    REMAINING,
    ;

    fun next(): DetailWatchProgressMode = when (this) {
        PERCENT -> WATCHED
        WATCHED -> REMAINING
        REMAINING -> PERCENT
    }
}

@Immutable
internal data class DetailWatchProgressInfo(
    val watchedCount: Int,
    val totalCount: Int,
    val watchedTicks: Long,
    val remainingTicks: Long,
    val totalTicks: Long,
    val percentInt: Int,
    val isContainer: Boolean,
)

@Immutable
internal data class DetailMediaMetrics(
    val fileSizeBytes: Long? = null,
    val videoBitrateBps: Long? = null,
    val totalBitrateBps: Long? = null,
)

@Immutable
internal data class DetailAudioLanguageChip(
    val rawLanguage: String,
    val displayName: String,
    val filterTag: String,
)

@Immutable
internal data class SeriesAirDates(
    val nextAirDate: String? = null,
    val lastAirDate: String? = null,
)

internal fun resolveDetailWatchProgress(
    state: DetailUiState,
    detail: MediaDetail,
): DetailWatchProgressInfo? {
    val item = detail.item
    return when (item.mediaType) {
        MediaType.SERIES -> {
            val pool = state.sortedEpisodes.ifEmpty { state.episodes.values.flatten() }
            aggregateContainerProgress(
                items = pool.filterNot { it.isVirtual },
                fallbackTotalCount = item.recursiveItemCount ?: item.childCount,
                fallbackUnplayedCount = item.unplayedItemCount,
            )
        }
        MediaType.SEASON -> {
            val pool = state.episodes[item.id].orEmpty().filterNot { it.isVirtual }
            aggregateContainerProgress(
                items = pool,
                fallbackTotalCount = item.recursiveItemCount ?: item.childCount,
                fallbackUnplayedCount = item.unplayedItemCount,
            )
        }
        MediaType.COLLECTION -> {
            aggregateContainerProgress(
                items = state.collectionItems,
                fallbackTotalCount = item.childCount ?: item.recursiveItemCount,
                fallbackUnplayedCount = item.unplayedItemCount,
            )
        }
        MediaType.PLAYLIST -> {
            aggregateContainerProgress(
                items = state.playlistState.entries.map { it.item },
                fallbackTotalCount = state.playlistState.totalCount.takeIf { it > 0 } ?: item.childCount,
                fallbackUnplayedCount = item.unplayedItemCount,
            )
        }
        MediaType.MOVIE, MediaType.EPISODE, MediaType.MUSIC_VIDEO, MediaType.AUDIO -> {
            val totalTicks = item.runTimeTicks?.takeIf { it > 0L } ?: 0L
            val watchedTicks = when {
                item.isPlayed -> totalTicks
                totalTicks > 0L -> (item.playbackPositionTicks ?: 0L).coerceIn(0L, totalTicks)
                else -> 0L
            }
            val remainingTicks = (totalTicks - watchedTicks).coerceAtLeast(0L)
            val percentInt = when {
                item.isPlayed -> 100
                totalTicks > 0L -> ((watchedTicks * 100L) / totalTicks).toInt().coerceIn(0, 100)
                else -> return null
            }
            if (totalTicks <= 0L && !item.isPlayed) return null
            DetailWatchProgressInfo(
                watchedCount = if (item.isPlayed) 1 else 0,
                totalCount = 1,
                watchedTicks = watchedTicks,
                remainingTicks = remainingTicks,
                totalTicks = totalTicks,
                percentInt = percentInt,
                isContainer = false,
            )
        }
        else -> null
    }
}

private fun aggregateContainerProgress(
    items: List<MediaItem>,
    fallbackTotalCount: Int?,
    fallbackUnplayedCount: Int?,
): DetailWatchProgressInfo? {
    if (items.isNotEmpty()) {
        val totalCount = items.size
        val watchedCount = items.count { it.isPlayed }
        var totalTicks = 0L
        var watchedTicks = 0L
        for (entry in items) {
            val rt = entry.runTimeTicks?.takeIf { it > 0L } ?: 0L
            totalTicks += rt
            watchedTicks += when {
                entry.isPlayed -> rt
                rt > 0L -> (entry.playbackPositionTicks ?: 0L).coerceIn(0L, rt)
                else -> 0L
            }
        }
        val remainingTicks = (totalTicks - watchedTicks).coerceAtLeast(0L)
        val percentInt = when {
            totalTicks > 0L -> ((watchedTicks * 100L) / totalTicks).toInt().coerceIn(0, 100)
            else -> ((watchedCount * 100) / totalCount).coerceIn(0, 100)
        }
        return DetailWatchProgressInfo(
            watchedCount = watchedCount,
            totalCount = totalCount,
            watchedTicks = watchedTicks,
            remainingTicks = remainingTicks,
            totalTicks = totalTicks,
            percentInt = percentInt,
            isContainer = true,
        )
    }

    val total = fallbackTotalCount?.takeIf { it > 0 } ?: return null
    val unplayed = fallbackUnplayedCount?.coerceIn(0, total) ?: return null
    val watched = (total - unplayed).coerceIn(0, total)
    return DetailWatchProgressInfo(
        watchedCount = watched,
        totalCount = total,
        watchedTicks = 0L,
        remainingTicks = 0L,
        totalTicks = 0L,
        percentInt = ((watched * 100) / total).coerceIn(0, 100),
        isContainer = true,
    )
}

internal fun resolveDetailMediaMetrics(
    detail: MediaDetail,
    selectedVersionId: String?,
): DetailMediaMetrics? {
    val source = detail.preferredMediaSource(selectedVersionId) ?: return null
    val fileSize = source.size?.takeIf { it > 0L }
    val videoBitrate = source.mediaStreams
        .firstOrNull { it.type == StreamType.VIDEO }
        ?.bitRate
        ?.takeIf { it > 0L }
    val totalBitrate = source.bitrate?.takeIf { it > 0L }
    if (fileSize == null && videoBitrate == null && totalBitrate == null) return null
    return DetailMediaMetrics(
        fileSizeBytes = fileSize,
        videoBitrateBps = videoBitrate,
        totalBitrateBps = totalBitrate,
    )
}

internal fun resolveDetailAudioLanguages(
    detail: MediaDetail,
    selectedVersionId: String?,
    languageName: (String) -> String?,
): List<DetailAudioLanguageChip> {
    val source = detail.preferredMediaSource(selectedVersionId) ?: return emptyList()
    val seenCodes = LinkedHashSet<String>()
    val chips = mutableListOf<DetailAudioLanguageChip>()
    for (stream in source.mediaStreams) {
        if (stream.type != StreamType.AUDIO) continue
        val raw = stream.language?.trim()?.takeIf {
            it.isNotBlank() && !it.equals("und", ignoreCase = true) && !it.equals("unknown", ignoreCase = true)
        } ?: continue
        val normalized = raw.lowercase()
        if (!seenCodes.add(normalized)) continue
        val display = languageName(raw)?.takeIf { it.isNotBlank() } ?: raw.uppercase()
        val matchingTag = detail.item.tags.firstOrNull { tag ->
            tag.equals(display, ignoreCase = true) || tag.equals(raw, ignoreCase = true)
        } ?: display
        chips += DetailAudioLanguageChip(
            rawLanguage = raw,
            displayName = display,
            filterTag = matchingTag,
        )
    }
    return chips
}

internal fun resolveSeriesAirDates(
    item: MediaItem,
    upcomingEpisodes: List<MediaItem>,
    episodes: Map<String, List<MediaItem>>,
    sortedEpisodes: List<MediaItem>,
    today: LocalDate,
): SeriesAirDates? {
    if (item.mediaType != MediaType.SERIES && item.mediaType != MediaType.SEASON) return null

    val episodePool = if (item.mediaType == MediaType.SEASON) {
        episodes[item.id].orEmpty()
    } else {
        sortedEpisodes.ifEmpty { episodes.values.flatten() }
    }
    val upcomingPool = if (item.mediaType == MediaType.SEASON) {
        upcomingEpisodes.filter { it.seasonId == item.id || it.seasonNumber == item.seasonNumber }
    } else {
        upcomingEpisodes
    }

    val nextDate = (upcomingPool + episodePool)
        .asSequence()
        .mapNotNull { ep -> parseIsoDatePrefix(ep.premiereDate)?.let { it to ep } }
        .filter { (date, ep) -> date >= today || (ep.isVirtual && date >= today) }
        .minByOrNull { (date, _) -> date }
        ?.first

    val lastDate = episodePool
        .asSequence()
        .filterNot { it.isVirtual }
        .mapNotNull { ep -> parseIsoDatePrefix(ep.premiereDate) }
        .filter { date -> date <= today }
        .maxOrNull()

    if (nextDate == null && lastDate == null) return null
    return SeriesAirDates(
        nextAirDate = nextDate?.toString(),
        lastAirDate = lastDate?.toString(),
    )
}

internal fun parseIsoDatePrefix(raw: String?): LocalDate? {
    val prefix = raw?.trim()?.take(10) ?: return null
    if (prefix.length < 10) return null
    return try {
        LocalDate.parse(prefix)
    } catch (_: IllegalArgumentException) {
        null
    }
}

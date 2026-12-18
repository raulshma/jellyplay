package com.raulshma.jellyplay.core.model.arr

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.sortedWithCachedKey
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/*
 * The Download History tab's read models — the reference's merged *arr
 * "recently downloaded" window (imports and failures only), mirrored
 * client-side. The wire rows arrive as [ArrDownloadEvent]; [ArrHistoryEntry]
 * is what the list renders.
 */

/**
 * The newest rows each *arr instance contributes before the merge — a bounded
 * window, not a full archive browser (the reference's `HistoryWindowSize`).
 */
const val ARR_DOWNLOAD_HISTORY_WINDOW: Int = 200

/** Wire `eventType` of a completed library import. */
const val ARR_EVENT_IMPORTED: String = "downloadFolderImported"

/** Wire `eventType` of a failed download. */
const val ARR_EVENT_FAILED: String = "downloadFailed"

/**
 * One raw `/api/v3/history` record. Both clients return only the two terminal
 * events the tab keeps (see [arrDownloadOutcomeOf]); grabs, renames and
 * upgrades never leave the client seam.
 */
@Immutable
@Serializable
data class ArrDownloadEvent(
    val historyId: Int = 0,
    /** The wire `eventType`, verbatim. */
    val eventType: String = "",
    val dateUtc: String? = null,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    val title: String = "",
    /** Release year (Radarr rows). */
    val year: Int? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val episodeTvdbId: Int? = null,
    /** The download-client guid the episodes of one season-pack grab share. */
    val downloadId: String? = null,
    val posterPath: String? = null,
)

/** How a history row ended. */
enum class ArrDownloadOutcome {
    IMPORTED,
    FAILED,
    /** A season pack whose episodes split between imported and failed. */
    PARTIAL,
}

/**
 * The outcome a wire `eventType` maps to, or null for an event the Download
 * History tab drops. Case-insensitive: the reference folds the wire value to
 * lower case before matching.
 */
fun arrDownloadOutcomeOf(eventType: String): ArrDownloadOutcome? = when {
    eventType.equals(ARR_EVENT_IMPORTED, ignoreCase = true) -> ArrDownloadOutcome.IMPORTED
    eventType.equals(ARR_EVENT_FAILED, ignoreCase = true) -> ArrDownloadOutcome.FAILED
    else -> null
}

/** One row of the merged Download History tab. */
@Immutable
data class ArrHistoryEntry(
    /** Stable list key: the source instance plus the underlying history record ids. */
    val key: String,
    val service: ArrServiceKind,
    val outcome: ArrDownloadOutcome,
    val title: String,
    val dateUtc: String?,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    val episodeTvdbId: Int? = null,
    /** Release year (Radarr rows). */
    val year: Int? = null,
    /** Season of a Sonarr row; null for movies. */
    val seasonNumber: Int? = null,
    /** A single-episode row's number; null for a multi-episode fold or a movie. */
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    /** The folded episode span's first and last numbers (multi-episode Sonarr rows). */
    val firstEpisode: Int? = null,
    val lastEpisode: Int? = null,
    val episodeCount: Int = 1,
    val importedCount: Int = 0,
    val failedCount: Int = 0,
    val posterPath: String? = null,
)

/**
 * One Radarr history record as a history row: an event is a whole movie, so
 * there is nothing to fold. Null for an event the tab drops. [instanceKey]
 * names the source instance in the row key.
 */
fun ArrDownloadEvent.toRadarrHistoryEntry(instanceKey: String): ArrHistoryEntry? {
    val outcome = arrDownloadOutcomeOf(eventType) ?: return null
    return ArrHistoryEntry(
        key = "${ArrServiceKind.RADARR}-$instanceKey-$historyId",
        service = ArrServiceKind.RADARR,
        outcome = outcome,
        title = title,
        dateUtc = dateUtc,
        tmdbId = tmdbId,
        year = year,
        importedCount = if (outcome == ArrDownloadOutcome.IMPORTED) 1 else 0,
        failedCount = if (outcome == ArrDownloadOutcome.FAILED) 1 else 0,
        posterPath = posterPath,
    )
}

/**
 * Sonarr writes one history record per episode, even for a single season-pack
 * grab — this folds them back into one row per shared
 * [ArrDownloadEvent.downloadId], so a partial import (some episodes imported,
 * some failed) reads as one event, not N. A record without a download id
 * stands alone. Groups keep first-occurrence order, and a group reads as its
 * FIRST record's title, season and poster; its date is the newest among its
 * records. An event the tab drops never reaches a group.
 *
 * [events] is one instance's records; [instanceKey] names that instance in the
 * row keys.
 */
fun groupSonarrDownloadEvents(events: List<ArrDownloadEvent>, instanceKey: String): List<ArrHistoryEntry> {
    val kept = events.mapNotNull { event -> arrDownloadOutcomeOf(event.eventType)?.let { event to it } }
    val groups = LinkedHashMap<String, MutableList<Pair<ArrDownloadEvent, ArrDownloadOutcome>>>()
    kept.forEachIndexed { index, pair ->
        val key = pair.first.downloadId?.takeIf { it.isNotEmpty() } ?: "__single_$index"
        groups.getOrPut(key) { mutableListOf() }.add(pair)
    }
    return groups.values.map { group ->
        val (first, firstOutcome) = group.first()
        val base = ArrHistoryEntry(
            key = "${ArrServiceKind.SONARR}-$instanceKey-${group.joinToString("-") { it.first.historyId.toString() }}",
            service = ArrServiceKind.SONARR,
            outcome = firstOutcome,
            title = first.title,
            dateUtc = first.dateUtc,
            tmdbId = first.tmdbId,
            tvdbId = first.tvdbId,
            seasonNumber = first.seasonNumber,
            posterPath = first.posterPath,
        )
        if (group.size == 1) {
            base.copy(
                episodeTvdbId = first.episodeTvdbId,
                episodeNumber = first.episodeNumber,
                episodeTitle = first.episodeTitle,
                importedCount = if (firstOutcome == ArrDownloadOutcome.IMPORTED) 1 else 0,
                failedCount = if (firstOutcome == ArrDownloadOutcome.FAILED) 1 else 0,
            )
        } else {
            val imported = group.count { it.second == ArrDownloadOutcome.IMPORTED }
            val failed = group.count { it.second == ArrDownloadOutcome.FAILED }
            val episodeNumbers = group.mapNotNull { it.first.episodeNumber }.sorted()
            base.copy(
                outcome = when {
                    imported > 0 && failed > 0 -> ArrDownloadOutcome.PARTIAL
                    failed > 0 -> ArrDownloadOutcome.FAILED
                    else -> ArrDownloadOutcome.IMPORTED
                },
                dateUtc = group.mapNotNull { it.first.dateUtc }.maxByOrNull(::arrHistoryEpochMs),
                firstEpisode = episodeNumbers.firstOrNull(),
                lastEpisode = episodeNumbers.lastOrNull(),
                episodeCount = group.size,
                importedCount = imported,
                failedCount = failed,
            )
        }
    }
}

/**
 * The merged window: every instance's rows newest first (a row without a
 * date, or with an unparseable one, sorts last), capped at
 * [ARR_DOWNLOAD_HISTORY_WINDOW].
 */
fun mergeArrDownloadHistory(entries: List<ArrHistoryEntry>): List<ArrHistoryEntry> =
    entries.sortedWithCachedKey(
        keySelector = { it.dateUtc?.let(::arrHistoryEpochMs) ?: Long.MIN_VALUE },
        comparator = compareByDescending<Pair<ArrHistoryEntry, Long>> { it.second },
    ).take(ARR_DOWNLOAD_HISTORY_WINDOW)

private fun arrHistoryEpochMs(date: String): Long =
    Instant.parseOrNull(date)?.toEpochMilliseconds() ?: Long.MIN_VALUE

/**
 * The rows a user whose visibility is scoped to their own requests may see:
 * a row stays when its tmdb id is among [allowed] for its service (Sonarr
 * rows are TV, Radarr rows movies). A null [allowed] means unscoped — every
 * row stays; a row without a tmdb id never matches a scope.
 */
fun List<ArrHistoryEntry>.scopedToOwnRequests(
    allowed: Set<Pair<Int, ArrServiceKind>>?,
): List<ArrHistoryEntry> {
    if (allowed == null) return this
    return filter { entry -> entry.tmdbId?.let { (it to entry.service) in allowed } == true }
}

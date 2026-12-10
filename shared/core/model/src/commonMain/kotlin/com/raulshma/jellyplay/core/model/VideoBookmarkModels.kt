package com.raulshma.jellyplay.core.model

import kotlinx.serialization.Serializable

/** Label cap (contract) — client clamps on write; the server rejects longer. */
const val VIDEO_BOOKMARK_MAX_LABEL_LENGTH: Int = 100

/** Ticks per second (100ns units) — the one ms↔ticks conversion for player bookmarks. */
const val VIDEO_BOOKMARK_TICKS_PER_MS: Long = 10_000L

/** How a bookmark matched the item being played (pin colors differ). */
@Serializable
enum class VideoBookmarkMatchKind(val wireKey: String) {
    EXACT("exact"),
    PROVIDER_FALLBACK("provider"),
    ;

    companion object {
        fun fromWireKey(wireKey: String?): VideoBookmarkMatchKind =
            entries.firstOrNull { it.wireKey == wireKey?.lowercase() } ?: EXACT
    }
}

/** One timestamped playback pin with its fallback coordinates. */
@Serializable
data class VideoBookmark(
    val id: String,
    val itemId: String,
    val timestampTicks: Long,
    val label: String = "",
    val tmdbId: String? = null,
    val tvdbId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val matchKind: VideoBookmarkMatchKind = VideoBookmarkMatchKind.EXACT,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

/** A seek-bar pin projection (position + exact/fallback verdict for coloring). */
data class VideoBookmarkPin(
    val timestampTicks: Long,
    val exact: Boolean,
)

/** Clamps a label into the contract cap (the write-side fold). */
fun clampVideoBookmarkLabel(label: String): String = label.take(VIDEO_BOOKMARK_MAX_LABEL_LENGTH)

/** Millis → Jellyfin ticks (the player reads ms; the store speaks ticks). */
fun videoBookmarkTicksFromMs(positionMs: Long): Long = positionMs * VIDEO_BOOKMARK_TICKS_PER_MS

/** Ticks → millis (the seek targets speak ms). */
fun videoBookmarkMsFromTicks(timestampTicks: Long): Long = timestampTicks / VIDEO_BOOKMARK_TICKS_PER_MS

/**
 * Resolution fold (client mirror of the server rule): exact item-id matches
 * first, then provider fallbacks narrowed by season/episode when both
 * sides carry them. Recomputes [VideoBookmark.matchKind] so a stale stored
 * verdict never colors a pin wrong.
 */
fun resolveVideoBookmarks(
    bookmarks: List<VideoBookmark>,
    itemId: String,
    tmdbId: String? = null,
    tvdbId: String? = null,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
): List<VideoBookmark> {
    val exact = bookmarks.filter { it.itemId == itemId }
        .map { it.copy(matchKind = VideoBookmarkMatchKind.EXACT) }
    val exactIds = exact.map { it.id }.toSet()
    val fallback = bookmarks
        .filter { bookmark ->
            bookmark.id !in exactIds &&
                bookmark.itemId != itemId &&
                ((!tmdbId.isNullOrBlank() && bookmark.tmdbId == tmdbId) ||
                    (!tvdbId.isNullOrBlank() && bookmark.tvdbId == tvdbId)) &&
                (seasonNumber == null || bookmark.seasonNumber == null || bookmark.seasonNumber == seasonNumber) &&
                (episodeNumber == null || bookmark.episodeNumber == null || bookmark.episodeNumber == episodeNumber)
        }
        .map { it.copy(matchKind = VideoBookmarkMatchKind.PROVIDER_FALLBACK) }
    return (exact + fallback).sortedBy { it.timestampTicks }
}

/** Seek-bar pins for one playback item (resolution fold → pin projections). */
fun videoBookmarkPinsFor(
    bookmarks: List<VideoBookmark>,
    itemId: String,
    tmdbId: String? = null,
    tvdbId: String? = null,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
): List<VideoBookmarkPin> =
    resolveVideoBookmarks(bookmarks, itemId, tmdbId, tvdbId, seasonNumber, episodeNumber)
        .map { VideoBookmarkPin(it.timestampTicks, it.matchKind == VideoBookmarkMatchKind.EXACT) }

/**
 * Duplicate groups for Merge Duplicates: same item + same timestamp,
 * earliest-created first (the primary is each group's first element).
 */
fun duplicateVideoBookmarkGroups(bookmarks: List<VideoBookmark>): List<List<VideoBookmark>> =
    bookmarks
        .groupBy { it.itemId to it.timestampTicks }
        .values
        .filter { it.size > 1 }
        .map { group -> group.sortedBy { it.createdAt } }

/** Batch-offset fold: shift every listed bookmark by [deltaTicks], clamped at zero. */
fun shiftVideoBookmarks(bookmarks: List<VideoBookmark>, deltaTicks: Long): List<VideoBookmark> =
    bookmarks.map { it.copy(timestampTicks = maxOf(0L, it.timestampTicks + deltaTicks)) }

/** `HH:MM:SS` rendering for the management screen's time column. */
fun formatVideoBookmarkTimestamp(timestampTicks: Long): String {
    val totalSeconds = timestampTicks / (VIDEO_BOOKMARK_TICKS_PER_MS * 1000L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return "%02d:%02d:%02d".format(hours, minutes, seconds)
}

/**
 * Parses `HH:MM:SS` or `MM:SS` (also bare seconds) into ticks; null when
 * the shape or a field is invalid (the edit dialog's rejection signal).
 */
fun parseVideoBookmarkTimestamp(text: String): Long? {
    val parts = text.trim().split(":")
    if (parts.size !in 1..3) return null
    val values = parts.map { it.toLongOrNull() ?: return null }
    if (values.any { it < 0 }) return null
    val seconds = when (parts.size) {
        1 -> values[0]
        2 -> {
            if (values[1] >= 60) return null
            values[0] * 60 + values[1]
        }
        else -> {
            if (values[1] >= 60 || values[2] >= 60) return null
            values[0] * 3600 + values[1] * 60 + values[2]
        }
    }
    return seconds * VIDEO_BOOKMARK_TICKS_PER_MS * 1000L
}

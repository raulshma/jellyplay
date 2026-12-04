package com.raulshma.jellyplay.core.model

/**
 * The canonical top-level grouping of offline items. Every surface that
 * partitions the offline store by "video vs music vs books" — the home's mode
 * filter, the downloads screen's filter chips — reads THIS enum instead of
 * declaring its own media-type set (three copies would disagree: the home
 * kept ARTIST rows in music mode while the downloads
 * screen's MUSIC filter didn't).
 *
 * Deliberately Kotlin-side only: the DAO's SQL literals stay as they are —
 * `getTopLevelItems` matches `('SERIES','MOVIE','AUDIO','MUSIC','BOOK','PLAYLIST')`
 * and deliberately omits ALBUM/ARTIST there, so a divergence in this enum cannot
 * silently change what a query returns. The DAO's type list is the storage
 * contract; this enum is the presentation partition (and [typeGroup] stays
 * the single lookup).
 */
enum class OfflineMediaTypeGroup(val mediaTypes: Set<MediaType>) {
    VIDEO(setOf(MediaType.SERIES, MediaType.MOVIE)),
    MUSIC(setOf(MediaType.AUDIO, MediaType.MUSIC, MediaType.ALBUM, MediaType.ARTIST)),
    BOOK(setOf(MediaType.BOOK)),
}

/**
 * Which [OfflineMediaTypeGroup] an offline row belongs to. Null for rows
 * with no home-shelf presence (photos, folders, …) and for a downloaded
 * playlist, which is on the shelf but in no group — it is non-music, so it
 * surfaces under All and in the video home's downloaded rows only.
 */
val OfflineMediaItem.typeGroup: OfflineMediaTypeGroup?
    get() = OfflineMediaTypeGroup.entries.firstOrNull { mediaType in it.mediaTypes }

/**
 * The name/series/season substring match every offline search shares — the
 * repository's `searchOffline` (as SQL LIKE) and client-side query filters
 * (as this predicate) must agree on WHICH fields count. Callers own the
 * minimum-length policy.
 */
fun OfflineMediaItem.matchesOfflineQuery(query: String): Boolean {
    val q = query.trim()
    return name.contains(q, ignoreCase = true) ||
        seriesName?.contains(q, ignoreCase = true) == true ||
        seasonName?.contains(q, ignoreCase = true) == true
}

/**
 * [OFFLINE_WATCHED_THRESHOLD] on the stored 0–100 percent scale
 * (`playback_state.playedPercentage`) — the SQL-facing form of
 * [isFinishedOffline]'s comparison. DAO count queries take this value instead
 * of re-deriving `threshold * 100` per module, so the unplayed-count SQL and
 * the display normalization can't drift apart.
 */
val OFFLINE_WATCHED_THRESHOLD_PERCENT: Double = OFFLINE_WATCHED_THRESHOLD * 100

/**
 * True when a played percentage counts as watched — the one comparison every
 * surface holding a raw percentage should use, so it cannot drift from
 * [isFinishedOffline]'s rule.
 */
fun isWatchedPercentage(percentage: Double): Boolean = percentage >= OFFLINE_WATCHED_THRESHOLD_PERCENT

/**
 * Finished by the same rule the display normalization
 * ([OfflineMediaItem.toMediaItem]) and the player's watched trigger use —
 * one fact, owned by [OFFLINE_WATCHED_THRESHOLD]; read it instead of
 * re-deriving the percentage math per surface.
 */
val OfflineMediaItem.isFinishedOffline: Boolean
    get() = isWatchedPercentage(playedPercentage)

/**
 * The offline-row "counts as watched" test — the derived flip of the row's
 * raw flags: played outright, OR finished by [isFinishedOffline]'s
 * threshold. Every offline surface partitioning watched vs unwatched
 * (badges, unplayed counts, download filters) reads this instead of
 * re-deriving `isPlayed || isFinishedOffline` and drifting from the rule.
 */
val OfflineMediaItem.isWatchedOffline: Boolean
    get() = isPlayed || isFinishedOffline

/**
 * The offline row's copy of [MediaItem.hasPlaybackPosition] — true when the
 * row carries a non-zero playback position, regardless of played state. Same
 * null handling (`null`/zero/negative ticks → false) and same ticks unit as
 * the [MediaItem] predicate, so resume/progress surfaces stay one concept
 * across the online and offline models.
 */
val OfflineMediaItem.hasPlaybackPosition: Boolean
    get() = playbackPositionTicks != null && playbackPositionTicks > 0

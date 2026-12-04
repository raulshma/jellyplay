package com.raulshma.jellyplay.core.database.dao

import androidx.room3.DatabaseView
import androidx.room3.Embedded
import com.raulshma.jellyplay.core.database.entity.OfflineMediaEntity

/**
 * View + SQL defined as constants so the [DatabaseView] annotation and the
 * v46→v47 migration's `CREATE VIEW` execute byte-identical SQL. Room validates
 * a migrated database by comparing `sqlite_master.sql` against the expected
 * view string verbatim, so the two must match exactly (same name, same body,
 * backtick quoting). Defining both from one source guarantees that.
 */
internal const val OFFLINE_MEDIA_WITH_PLAYBACK_VIEW_NAME = "offline_media_with_playback"
internal const val OFFLINE_MEDIA_WITH_PLAYBACK_SQL =
    "SELECT m.*, p.playbackPositionTicks AS playbackPositionTicks, " +
        "p.playedPercentage AS playedPercentage, p.isPlayed AS isPlayed, " +
        "p.isFavorite AS isFavorite, p.lastPlayedDate AS lastPlayedDate " +
        "FROM offline_media m LEFT JOIN playback_state p ON p.id = m.id"

/**
 * Read-only join of an [OfflineMediaEntity] with its optional playback state —
 * the single shape every browse / detail / search query reads. Defined once as
 * a [DatabaseView] so the `offline_media ⟕ playback_state` join lives in one
 * place: adding or renaming a playback column is a one-line edit here, not a
 * seven-query shotgun-surgery.
 *
 * The LEFT JOIN yields null playback columns for a row that has never been
 * seeded or interacted with; the repository maps those nulls to the same
 * "not started" defaults the old single-table row carried.
 */
@DatabaseView(
    viewName = OFFLINE_MEDIA_WITH_PLAYBACK_VIEW_NAME,
    value = OFFLINE_MEDIA_WITH_PLAYBACK_SQL,
)
data class OfflineMediaWithPlayback(
    @Embedded val media: OfflineMediaEntity,
    val playbackPositionTicks: Long?,
    val playedPercentage: Double?,
    val isPlayed: Boolean?,
    val isFavorite: Boolean?,
    val lastPlayedDate: String?,
)

/**
 * Lightweight list/browse projection over [OFFLINE_MEDIA_WITH_PLAYBACK_VIEW_NAME]
 * that omits the four detail-only JSON blob columns (`peopleJson`,
 * `providerIdsJson`, `externalUrlsJson`, `chaptersJson`) and write-only
 * ordering columns (`parentId`, `indexNumber`, `premiereDate`).
 *
 * Keeps the Room [DatabaseView] SQL verbatim (preserving migration validation)
 * while letting list queries (`getTopLevelItems`, `getDownloadedEpisodes`,
 * seasons/episodes, search, local-related) avoid transferring multi-KB JSON
 * blobs across SQLite and decoding them on every Room emission. Single-item
 * detail reads ([OfflineMediaDao.getByIdWithPlayback] /
 * [OfflineMediaDao.getByIdWithPlaybackFlow]) keep the full
 * [OfflineMediaWithPlayback] row.
 */
data class OfflineMediaListWithPlayback(
    val id: String,
    val name: String,
    val mediaType: String,
    val overview: String? = null,
    val year: Int? = null,
    val communityRating: Float? = null,
    val officialRating: String? = null,
    val runTimeTicks: Long? = null,
    val seriesId: String? = null,
    val seasonId: String? = null,
    val seriesName: String? = null,
    val seasonName: String? = null,
    val episodeNumber: Int? = null,
    val seasonNumber: Int? = null,
    val childCount: Int? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val blurHashPrimary: String? = null,
    val blurHashBackdrop: String? = null,
    val genres: String? = null,
    val createdAt: Long = 0L,
    val originalTitle: String? = null,
    val criticRating: Float? = null,
    val studios: String? = null,
    val tagline: String? = null,
    val playbackPositionTicks: Long? = null,
    val playedPercentage: Double? = null,
    val isPlayed: Boolean? = null,
    val isFavorite: Boolean? = null,
    val lastPlayedDate: String? = null,
)

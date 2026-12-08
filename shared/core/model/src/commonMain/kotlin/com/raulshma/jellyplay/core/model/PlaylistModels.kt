package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val overview: String? = null,
    val itemCount: Int = 0,
    val imageTag: String? = null,
    val userId: String? = null,
    val isReadOnly: Boolean = false,
    val isPublic: Boolean = false,
    val canEdit: Boolean = true,
    val canDelete: Boolean = true,
    val createdAt: String? = null,
)

@Immutable
@Serializable
data class PlaylistItem(
    val id: String,
    val playlistItemId: String? = null,
    val name: String,
    val artist: String? = null,
    val album: String? = null,
    val mediaType: MediaType = MediaType.AUDIO,
    val runTimeTicks: Long? = null,
)

/**
 * Rich playlist entry pairing the resolved [MediaItem] (artwork tags,
 * episode/series context, watch progress, stream badges) with the server's
 * playlist entry id ([playlistItemId]) used by remove/move mutations.
 */
@Immutable
@Serializable
data class PlaylistEntry(
    val item: MediaItem,
    val playlistItemId: String? = null,
)

/**
 * Paged slice of [PlaylistEntry] rows plus the server's total item count.
 * [serverPageCount] is how many rows the server put on THIS page, before the
 * parental-rating filter a reader applies: the number a reader advances its
 * start index by. The filtered [entries] can be shorter, and a reader stepping
 * by that would re-read the tail of the page.
 */
@Immutable
@Serializable
data class PlaylistEntriesPage(
    val entries: List<PlaylistEntry>,
    val totalRecordCount: Int = entries.size,
    val serverPageCount: Int = entries.size,
)

@Immutable
@Serializable
data class MoodPlaylistPreference(
    val playlistId: String,
    val isEnabled: Boolean = true,
    val isFavorite: Boolean = false,
    val lastPlayedAt: Long = 0L,
)

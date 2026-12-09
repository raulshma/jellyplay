package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Catch Up triage (Wave 4.3): the deck-action vocabulary shared by the
 * plugin log (`catchup_log`), the client deck sampler, and the admin
 * feed/summary. Dismissed ids persist server-side (and mirror locally so
 * the deck keeps working plugin-less).
 */

@Immutable
@Serializable
enum class CatchUpAction(val wireKey: String) {
    WATCHED("watched"),
    DISMISSED("dismissed"),
    WATCHLISTED("watchlisted");

    companion object {
        fun fromWireKey(wireKey: String?): CatchUpAction? =
            entries.firstOrNull { it.wireKey.equals(wireKey?.trim(), ignoreCase = true) }
    }
}

@Immutable
@Serializable
data class CatchUpEntry(
    val id: Long,
    val userId: String,
    val userName: String = "",
    val itemId: String,
    val itemName: String = "",
    val action: CatchUpAction,
    val ts: Long = 0,
)

@Immutable
@Serializable
data class CatchUpUserSummary(
    val userId: String,
    val userName: String = "",
    val watched: Int = 0,
    val dismissed: Int = 0,
    val watchlisted: Int = 0,
)

@Immutable
@Serializable
data class CatchUpTopTitle(
    val itemId: String,
    val title: String = "",
    val count: Int = 0,
)

@Immutable
@Serializable
data class CatchUpSummary(
    val users: List<CatchUpUserSummary> = emptyList(),
    val topWatched: List<CatchUpTopTitle> = emptyList(),
    val topDismissed: List<CatchUpTopTitle> = emptyList(),
    val topWatchlisted: List<CatchUpTopTitle> = emptyList(),
)

/** Deck sampling filters (the deck header toggles). */
@Immutable
@Serializable
data class CatchUpDeckFilters(
    val includeMovies: Boolean = true,
    val includeShows: Boolean = true,
    val unwatchedOnly: Boolean = true,
) {
    /** Media kinds to sample (null = both movie and series kinds). */
    fun mediaTypes(): List<MediaType> = buildList {
        if (includeMovies) add(MediaType.MOVIE)
        if (includeShows) add(MediaType.SERIES)
    }
}

/**
 * The deck candidate fold (pure): drops dismissed ids, imageless cards
 * (no primary/backdrop tag), played items when unwatched-only, and kinds
 * the filters exclude. Server sampling already honors kind/unwatched; this
 * fold is the local guarantee (and the plugin-less path's only filter).
 */
fun catchUpDeckCandidates(
    items: List<MediaItem>,
    dismissedIds: Set<String>,
    filters: CatchUpDeckFilters,
): List<MediaItem> {
    val kinds = filters.mediaTypes().toSet()
    return items.filter { item ->
        item.id !in dismissedIds &&
            (kinds.isEmpty() || item.mediaType in kinds) &&
            (!filters.unwatchedOnly || !item.isPlayed) &&
            (!item.imageTags.primary.isNullOrBlank() || !item.imageTags.backdrop.isNullOrBlank())
    }
}

/** Whether a series needs the season picker before marking watched (≥2 regular seasons). */
fun catchUpNeedsSeasonPicker(item: MediaItem, regularSeasonCount: Int): Boolean =
    item.mediaType == MediaType.SERIES && regularSeasonCount >= 2

/** The season numbers a picker choice auto-selects (1..N, specials excluded). */
fun catchUpSeasonSelection(upToSeason: Int): List<Int> =
    if (upToSeason < 1) emptyList() else (1..upToSeason).toList()

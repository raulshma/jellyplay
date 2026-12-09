package com.raulshma.jellyplay.core.model

import kotlinx.serialization.Serializable

/** One live *arr queue progress row, keyed by provider key ("tmdb:{id}" / "tvdb:{id}"). */
@Serializable
data class ArrItemProgress(
    val key: String,
    val fraction: Float = 0f,
    val state: String = "",
    val kind: String = "",
)

/** An import-pickup arrival broadcast (Wave 3.6): [jellyfinItemId] null = not yet resolvable in the library. */
@Serializable
data class ArrArrival(
    val key: String,
    val kind: String = "",
    val jellyfinItemId: String? = null,
    val ts: Long = 0L,
)

/** The tmdb watchlist/progress key for an item's provider ids (tmdb preferred). */
fun arrProgressKey(tmdbId: String?, tvdbId: String?): String? = when {
    !tmdbId.isNullOrBlank() -> "tmdb:$tmdbId"
    !tvdbId.isNullOrBlank() -> "tvdb:$tvdbId"
    else -> null
}

/** Progress lookup by provider ids over a store snapshot (null when not downloading). */
fun Map<String, ArrItemProgress>.progressFor(tmdbId: String?, tvdbId: String?): ArrItemProgress? =
    arrProgressKey(tmdbId, tvdbId)?.let { this[it] }

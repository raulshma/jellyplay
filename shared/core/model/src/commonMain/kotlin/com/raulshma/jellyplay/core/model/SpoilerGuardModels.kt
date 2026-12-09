package com.raulshma.jellyplay.core.model

import kotlinx.serialization.Serializable

/**
 * Spoiler Guard domain (Wave 3.1) — the client mirror of the plugin's
 * `spoiler-guard` contract area. The server middleware enforces the same
 * policy on library payloads; these types + folds are the local half:
 * repository state, Seerr-side pending pre-arms, per-user category reveals,
 * and the surface-suppression decisions screens read synchronously.
 */

/** The overview every guarded item shows instead of its real description (byte-identical with the plugin's fold). */
const val SPOILER_GUARDED_OVERVIEW: String = "Spoiler Guard activated"

/** Protectable item kinds (wire spellings are the plugin contract's). */
@Serializable
enum class SpoilerProtectionKind(val wireKey: String) {
    SERIES("series"),
    MOVIE("movie"),
    COLLECTION("collection"),
    ;

    companion object {
        fun fromWireKey(wireKey: String?): SpoilerProtectionKind? =
            entries.firstOrNull { it.wireKey == wireKey?.lowercase() }
    }
}

/** One protection row: [enabled] false is the per-title "off" switch (intent survives). */
@Serializable
data class SpoilerGuardEntry(
    val itemId: String,
    val kind: SpoilerProtectionKind,
    val tmdbId: String? = null,
    val tvdbId: String? = null,
    val enabled: Boolean = true,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

/** One pending Seerr pre-arm: [providerKey] is `"tmdb:{id}"` or `"tvdb:{id}"`. */
@Serializable
data class SpoilerPendingEntry(
    val providerKey: String,
    val mediaType: String,
    val title: String? = null,
    val createdAt: Long = 0L,
)

/**
 * Per-user reveal categories (wire spellings are the plugin contract's):
 * fields a user individually reveals despite admin protection, plus the
 * advanced-mode scope that reveals just the next unwatched episode.
 */
@Serializable
enum class SpoilerOverrideCategory(val wireKey: String) {
    DESCRIPTIONS("descriptions"),
    EPISODE_TITLES("episodeTitles"),
    SEASON_TITLES("seasonTitles"),
    CHAPTER_TITLES("chapterTitles"),
    CAST("cast"),
    RATINGS("ratings"),
    AIR_DATES("airDates"),
    TAGS("tags"),
    REVIEWS("reviews"),
    SEEK_PREVIEWS("seekPreviews"),
    SEASON_POSTERS("seasonPosters"),
    ADVANCED_NEXT_EPISODE("advancedNextEpisode"),
    ;

    companion object {
        fun fromWireKey(wireKey: String?): SpoilerOverrideCategory? =
            entries.firstOrNull { it.wireKey.equals(wireKey, ignoreCase = true) }
    }
}

/** One recorded category override for the signed-in user. */
@Serializable
data class SpoilerOverrideState(
    val category: SpoilerOverrideCategory,
    val reveal: Boolean,
    val updatedAt: Long = 0L,
)

/** The overrides face: every recorded row plus the advanced-mode verdict folded from them. */
@Serializable
data class SpoilerOverrides(
    val overrides: List<SpoilerOverrideState> = emptyList(),
    val advancedMode: Boolean = false,
) {
    /** Categories currently revealed for this user (the suppression folds' input set). */
    val revealedCategories: Set<SpoilerOverrideCategory>
        get() = overrides.filter { it.reveal }.map { it.category }.toSet()

    /** Whether [category] is revealed (advanced scope is NOT a category reveal — see [advancedMode]). */
    fun reveals(category: SpoilerOverrideCategory): Boolean = category in revealedCategories
}

/** The repository's whole local state: protections + pending pre-arms + overrides. */
@Serializable
data class SpoilerGuardSnapshot(
    val guard: List<SpoilerGuardEntry> = emptyList(),
    val pending: List<SpoilerPendingEntry> = emptyList(),
    val overrides: SpoilerOverrides = SpoilerOverrides(),
) {
    /** Enabled entries only — the suppression predicate's universe. */
    val enabledGuard: List<SpoilerGuardEntry> get() = guard.filter { it.enabled }

    /** Whether any enabled protection matches the item, its series, its collections, or its provider ids. */
    fun isProtected(
        itemId: String?,
        seriesId: String? = null,
        collectionIds: Collection<String> = emptyList(),
        tmdbId: String? = null,
        tvdbId: String? = null,
    ): Boolean = isSpoilerProtected(enabledGuard, itemId, seriesId, collectionIds, tmdbId, tvdbId)

    /** Whether a pending pre-arm already covers this Seerr item (the "pending" badge). */
    fun isPending(tmdbId: String?, tvdbId: String?): Boolean =
        pending.any { entry ->
            entry.providerKey == tmdbProviderKey(tmdbId) && !tmdbId.isNullOrBlank() ||
                entry.providerKey == tvdbProviderKey(tvdbId) && !tvdbId.isNullOrBlank()
        }
}

/** `"tmdb:{id}"` pending key spelling (the plugin contract's grammar — one home here). */
fun tmdbProviderKey(tmdbId: String?): String = "tmdb:$tmdbId"

/** `"tvdb:{id}"` pending key spelling. */
fun tvdbProviderKey(tvdbId: String?): String = "tvdb:$tvdbId"

/**
 * The protection predicate (client mirror of the plugin store's): an enabled
 * entry matches by exact item id, by series id (episodes/seasons inherit),
 * by any parent collection id, or by provider id (replacement survival).
 */
fun isSpoilerProtected(
    entries: List<SpoilerGuardEntry>,
    itemId: String?,
    seriesId: String? = null,
    collectionIds: Collection<String> = emptyList(),
    tmdbId: String? = null,
    tvdbId: String? = null,
): Boolean {
    if (entries.none { it.enabled }) return false
    val itemCandidates = listOfNotNull(itemId, seriesId) + collectionIds
    return entries.any { entry ->
        entry.enabled &&
            (entry.itemId in itemCandidates ||
                (!tmdbId.isNullOrBlank() && entry.tmdbId == tmdbId) ||
                (!tvdbId.isNullOrBlank() && entry.tvdbId == tvdbId))
    }
}

/** `"Season X, Episode Y"` positional placeholder (parts omitted when unknown) — mirrors the server fold. */
fun spoilerEpisodePlaceholder(seasonNumber: Int?, episodeNumber: Int?): String {
    val parts = listOfNotNull(
        seasonNumber?.let { "Season $it" },
        episodeNumber?.let { "Episode $it" },
    )
    return parts.joinToString(", ").ifEmpty { "Episode" }
}

/** `"Season N"` positional placeholder — mirrors the server fold. */
fun spoilerSeasonPlaceholder(seasonNumber: Int?): String =
    seasonNumber?.let { "Season $it" } ?: "Season"

/**
 * The protection target an item maps to: (targetItemId, kind) — movies,
 * series and collections protect themselves; episodes/seasons protect
 * their series; everything else is not protectable (null).
 */
fun spoilerTargetFor(
    mediaType: MediaType,
    itemId: String,
    seriesId: String?,
): Pair<String, SpoilerProtectionKind>? = when (mediaType) {
    MediaType.MOVIE -> itemId to SpoilerProtectionKind.MOVIE
    MediaType.SERIES -> itemId to SpoilerProtectionKind.SERIES
    MediaType.COLLECTION -> itemId to SpoilerProtectionKind.COLLECTION
    MediaType.EPISODE, MediaType.SEASON -> seriesId?.let { it to SpoilerProtectionKind.SERIES }
    else -> null
}

/** One episode's facts for the advanced-mode fold (plain values — no media types cross into the fold). */
data class SpoilerEpisodeRef(
    val itemId: String,
    val seriesId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val played: Boolean = false,
)

/**
 * Advanced mode's reveal scope: per series, the first unplayed episode in
 * (season, episode) order. Returns item ids to reveal.
 */
fun nextUnwatchedEpisodeIds(episodes: List<SpoilerEpisodeRef>): Set<String> =
    episodes
        .filter { !it.played }
        .groupBy { it.seriesId ?: it.itemId }
        .values
        .mapNotNull { group ->
            group.minWithOrNull(
                compareBy<SpoilerEpisodeRef> { it.seasonNumber ?: Int.MAX_VALUE }
                    .thenBy { it.episodeNumber ?: Int.MAX_VALUE },
            )?.itemId
        }
        .toSet()

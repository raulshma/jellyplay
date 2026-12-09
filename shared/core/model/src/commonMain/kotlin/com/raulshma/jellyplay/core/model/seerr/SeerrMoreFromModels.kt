package com.raulshma.jellyplay.core.model.seerr

/**
 * The "More from…" strip vocabulary (Wave 2.2) — the feed a host page binds,
 * the rows it resolves to, and the state it renders in. The resolver lives
 * in core:data (`SeerrMoreFromStrip`); these types live here because the
 * strip composable (core:ui) renders them and core:ui does not depend on
 * core:data (the `SeerrTitleIssuesState` placement precedent).
 */
sealed interface SeerrMoreFromFeed {
    /** A video genre page (TMDB genre table resolves the name, per kind). */
    data class Genre(val name: String) : SeerrMoreFromFeed

    /** The studio page (TMDB company search by name; network search as the TV fallback). */
    data class Studio(val name: String) : SeerrMoreFromFeed

    /** A tag page (Seerr keyword search by name). */
    data class Tag(val name: String) : SeerrMoreFromFeed

    /** The person page ([tmdbId] from provider ids when the page carries it, else a name search). */
    data class Person(val tmdbId: Int? = null, val name: String) : SeerrMoreFromFeed

    /**
     * The collection page: the TMDB collection's parts that are missing —
     * not already Seerr-known-present (available or in-flight) and not among
     * the page's own library items ([libraryTmdbIds], empty when the page's
     * items carry no provider ids).
     */
    data class Collection(
        val tmdbCollectionId: Int?,
        val libraryTmdbIds: Set<Int> = emptySet(),
    ) : SeerrMoreFromFeed
}

/** Which row of a strip an item list is — the label vocabulary the strip renders. */
enum class SeerrMoreFromRowKind { MOVIES, TV, PERSON, COLLECTION }

/** One rendered row: its items plus the kind its label answers to. */
data class SeerrMoreFromRow(
    val kind: SeerrMoreFromRowKind,
    val items: List<SeerrSearchItem>,
)

/**
 * The strip's state. [Ready.rows] are never all-empty; [Hidden] is every
 * degradation (Seerr unconfigured, an unresolvable name, a failed read) —
 * strips are garnish and never surface an error.
 *
 * The see-all preset rides [Ready] route-free (category wire + id + media
 * kind + title): the UI layer folds it into `Route.SeerrDiscover`, keeping
 * the resolver free of the navigation vocabulary.
 */
sealed interface SeerrMoreFromState {
    data object Hidden : SeerrMoreFromState
    data object Loading : SeerrMoreFromState
    data class Ready(
        val feed: SeerrMoreFromFeed,
        val rows: List<SeerrMoreFromRow>,
        val seeAllCategory: String? = null,
        val seeAllCategoryId: Int = 0,
        val seeAllMediaType: String = "movie",
        val seeAllTitle: String = "",
    ) : SeerrMoreFromState
}

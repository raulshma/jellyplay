package com.raulshma.jellyplay.core.model.seerr

/**
 * The person-preset category token: the wire value `Route.SeerrDiscover`'s
 * category field and the strip state's see-all preset carry for the person
 * feed (it is not a [SeerrDiscoverCategory] — person credits are their own
 * route).
 */
const val SEERR_PERSON_CATEGORY = "person"

/**
 * The discover hub's client-side filter decisions (Wave 2.2) — the pure half
 * of the filters Seerr/TMDB discover cannot express server-side, mirroring
 * the reference's `notExcluded` / `keepByFilters`:
 *
 *  - **without genres / without original languages** are checked against what
 *    a loaded title says of itself ([SeerrSearchItem.genreIds] /
 *    [SeerrSearchItem.originalLanguage]); a title with no language metadata
 *    is NOT excluded by a language exclusion (unknown ≠ matching).
 *  - **crew roles** filter a person's credits by acting-vs-department
 *    ([SeerrPersonCredit.role]).
 *  - The person feed's year/score/votes/genre/language checks run over the
 *    already-fetched credits (a person's credits have no runtime, rating,
 *    services or keywords to offer those filters on — the reference doesn't
 *    offer them there either).
 *
 * The wire-expressible dimensions never reach this file: they ride
 * [SeerrDiscoverParams] into the path builder.
 */

/**
 * Whether [item] survives [params]' client-side exclusions: in none of the
 * without-genres, and originally in none of the without-languages.
 */
fun seerrDiscoverKeep(item: SeerrSearchItem, params: SeerrDiscoverParams): Boolean {
    if (params.withoutGenreIds.isNotEmpty() &&
        item.genreIds.any { it in params.withoutGenreIds }
    ) {
        return false
    }
    val language = item.originalLanguage
    return language == null || language !in params.withoutOriginalLanguages
}

/** Drops every item [seerrDiscoverKeep] rejects (unchanged list when nothing is excluded). */
fun List<SeerrSearchItem>.seerrDiscoverKept(params: SeerrDiscoverParams): List<SeerrSearchItem> =
    if (params.withoutGenreIds.isEmpty() && params.withoutOriginalLanguages.isEmpty()) {
        this
    } else {
        filter { seerrDiscoverKeep(it, params) }
    }

/**
 * Whether [item] survives the full client-side pass the feeds whose routes
 * take no filter params (upcoming, categorized, person) apply to loaded
 * titles: the without-exclusions, the year window (folded to that year's
 * Jan 1 / Dec 31; an undated title is outside every period), vote-average
 * and vote-count bounds (a missing value reads as 0 — under every minimum),
 * genres all-of, and language inclusion. The wire-expressible remainder
 * (runtime, certifications, providers, keywords) cannot be checked on a
 * loaded title and is not offered against these feeds.
 */
fun seerrDiscoverItemMatches(item: SeerrSearchItem, params: SeerrDiscoverParams): Boolean {
    if (!seerrDiscoverKeep(item, params)) return false

    val date = (item.releaseDate ?: item.firstAirDate)?.take(10).orEmpty()
    params.yearFrom?.let { if (date.isEmpty() || date < "$it-01-01") return false }
    params.yearTo?.let { if (date.isEmpty() || date > "$it-12-31") return false }

    val voteAverage = item.voteAverage ?: 0f
    if (params.minVoteAverage > 0f && voteAverage < params.minVoteAverage) return false
    if (params.maxVoteAverage > 0f && voteAverage > params.maxVoteAverage) return false

    val voteCount = item.voteCount ?: 0
    params.minVoteCount?.let { if (voteCount < it) return false }
    params.maxVoteCount?.let { if (voteCount > it) return false }

    if (params.genreIds.isNotEmpty() && !item.genreIds.containsAll(params.genreIds)) return false
    if (params.originalLanguages.isNotEmpty() && item.originalLanguage !in params.originalLanguages) {
        return false
    }
    return true
}

/** Drops every item [seerrDiscoverItemMatches] rejects. */
fun List<SeerrSearchItem>.seerrDiscoverMatched(params: SeerrDiscoverParams): List<SeerrSearchItem> =
    filter { seerrDiscoverItemMatches(it, params) }

/**
 * Whether [credit] survives the full client-side pass for a person feed:
 * crew role plus [seerrDiscoverItemMatches] over the credit's own payload.
 */
fun seerrPersonCreditKeep(credit: SeerrPersonCredit, params: SeerrDiscoverParams): Boolean {
    if (params.crewRoles.isNotEmpty() && credit.role !in params.crewRoles) return false
    return seerrDiscoverItemMatches(credit.item, params)
}

/**
 * Orders a person feed by [SeerrDiscoverParams.sortBy]'s TMDB vocabulary:
 * vote average / vote count and release/air date, either direction;
 * anything else (popularity, null) keeps the credits' server order (cast
 * then crew). Undated titles sort last in ascending date order, first in
 * descending — the nulls-first/last mirror.
 */
fun List<SeerrPersonCredit>.seerrPersonCreditsSorted(sortBy: String?): List<SeerrPersonCredit> =
    when (sortBy) {
        "vote_average.desc" -> sortedByDescending { it.item.voteAverage ?: 0f }
        "vote_average.asc" -> sortedBy { it.item.voteAverage ?: 0f }
        "vote_count.desc" -> sortedByDescending { it.item.voteCount ?: 0 }
        "vote_count.asc" -> sortedBy { it.item.voteCount ?: 0 }
        "release_date.desc", "first_air_date.desc" -> sortedByDescending {
            it.item.releaseDate ?: it.item.firstAirDate.orEmpty()
        }
        "release_date.asc", "first_air_date.asc" -> sortedBy {
            it.item.releaseDate ?: it.item.firstAirDate.orEmpty()
        }
        else -> this
    }

/** Drops every credit [seerrPersonCreditKeep] rejects. */
fun List<SeerrPersonCredit>.seerrPersonCreditsKept(
    params: SeerrDiscoverParams,
): List<SeerrPersonCredit> = filter { seerrPersonCreditKeep(it, params) }

/**
 * The crew-role list a person's credits offer, in display order: acting
 * first (when any cast credit exists), then crew departments by descending
 * credit count (the catch-all "Crew" department last) — the reference's
 * `rolesOf` ordering.
 */
fun seerrCrewRolesOf(credits: List<SeerrPersonCredit>): List<String> {
    val counts = credits.filterNot { it.isCast }
        .groupingBy { it.department.orEmpty() }
        .eachCount()
    val departments = counts.entries
        .filter { it.key.isNotBlank() }
        .sortedWith(
            compareBy<Map.Entry<String, Int>> { it.key == "Crew" }
                .thenByDescending { it.value }
                .thenBy { it.key },
        )
        .map { it.key }
    return if (credits.any { it.isCast }) listOf(SEERR_CAST_ROLE) + departments else departments
}

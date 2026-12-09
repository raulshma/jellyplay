package com.raulshma.jellyplay.feature.search

/**
 * A search query decomposed for the `Title (YYYY)` convention: [text] with a
 * trailing parenthesized release year stripped, and that [year] (null when
 * the query carries none).
 */
internal data class ParsedTitleQuery(
    val text: String,
    val year: Int?,
)

/** A trailing `(YYYY)` group — exactly four digits, optional inner padding. */
private val TITLE_YEAR_SUFFIX = Regex("""^(.*?)\s*\(\s*(\d{4})\s*\)\s*$""")

/**
 * Parses the `Title (YYYY)` release-year filter out of [query]. The year is
 * only a filter when a non-empty title precedes it; a bare `(2021)` stays a
 * literal query. The stripped text is what both engines search — Jellyfin
 * titles never carry the suffix — while [ParsedTitleQuery.year] filters the
 * Seerr results (whose items carry a release year).
 */
internal fun parseSeerrTitleYear(query: String): ParsedTitleQuery {
    val match = TITLE_YEAR_SUFFIX.matchEntire(query.trim()) ?: return ParsedTitleQuery(query, null)
    val title = match.groupValues[1].trim()
    if (title.isEmpty()) return ParsedTitleQuery(query, null)
    return ParsedTitleQuery(
        text = title,
        year = match.groupValues[2].toIntOrNull(),
    )
}

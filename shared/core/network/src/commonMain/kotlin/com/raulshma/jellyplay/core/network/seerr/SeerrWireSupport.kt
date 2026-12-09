package com.raulshma.jellyplay.core.network.seerr

import com.raulshma.jellyplay.core.model.seerr.SeerrCredentials
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrTvdbCandidate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Pure, commonMain wire helpers for the Seerr/TMDB client —
 * every byte-level convention of the jvmShared `SeerrApiClientImpl`
 * (OkHttp) extracted so
 * commonTest can pin them. The jvmShared impl keeps its own private copies;
 * the two MUST stay in sync (same paths, same error strings, same encodings).
 *
 * The Radarr/Sonarr clients reuse [arrSeerrWireJson] and the arr siblings in
 * `com.raulshma.jellyplay.core.network.arr` (they share this seam's shape;
 * see `ArrWireSupport.kt`).
 */

/**
 * The exact commonMain twin of `SeerrApiClientImpl.lenientJson` (jvmShared):
 * `ignoreUnknownKeys + coerceInputValues + isLenient`, and kotlinx's default
 * `encodeDefaults = false` — which is load-bearing on the encode side: the
 * JVM builds `SeerrRequestPayload`/`SeerrEditRequestPayload` and encodes them
 * with THIS configuration, so `is4k = false` and every null field are
 * omitted from the POST body.
 */
internal val arrSeerrWireJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    isLenient = true
}

/** `SeerrApiClientImpl.buildUrl`: `$base/api/v1$path` with the base trailing slash trimmed. */
internal fun seerrApiUrl(baseUrl: String, path: String): String {
    val base = baseUrl.trimEnd('/')
    return "$base/api/v1$path"
}

/**
 * `SeerrApiClientImpl.parseErrorMessage`, verbatim: JSON-object bodies give up
 * their `message` field (toString + quote-trim, so non-string messages pass
 * through raw), blank messages echo the whole body, and anything that does
 * not parse as a JSON object falls back to the first 200 chars of the body.
 */
internal fun seerrHttpErrorMessage(code: Int, body: String): String {
    return try {
        val errorJson = arrSeerrWireJson.parseToJsonElement(body).jsonObject
        val message = errorJson["message"]?.toString()?.trim('"') ?: ""
        if (message.isNotBlank()) "HTTP $code: $message" else "HTTP $code: $body"
    } catch (_: Exception) {
        "HTTP $code: ${body.take(200)}"
    }
}

/**
 * `SeerrApiClientImpl.executeRequestWithCookie`'s Set-Cookie join, verbatim:
 * every `Set-Cookie` header is cut at the first `;` (attributes dropped) and
 * the name=value pairs are re-joined with `"; "`; a blank result is null.
 */
internal fun joinSetCookieHeader(setCookieValues: List<String>): String? =
    setCookieValues.joinToString("; ") { it.substringBefore(";") }.ifBlank { null }

/**
 * commonMain stand-in for the `java.net.URLEncoder.encode(value, "UTF-8")`
 * calls the jvmShared Seerr client uses when appending `search` /
 * `primaryReleaseDateGte` / `firstAirDateGte` into hand-built query strings.
 * Same rules as URLEncoder: alphanumerics plus `.`, `-`, `*`, `_` pass
 * through, space becomes `+`, everything else is emitted as uppercase `%XX`
 * per UTF-8 byte (multi-byte chars encoded whole — surrogate halves are never
 * split because the whole string is encoded to bytes up front).
 */
internal fun urlFormEncode(value: String): String {
    val bytes = value.encodeToByteArray()
    val sb = StringBuilder(bytes.size)
    for (b in bytes) {
        val c = b.toInt() and 0xFF
        when {
            c in 0x41..0x5A || c in 0x61..0x7A || c in 0x30..0x39 -> sb.append(c.toChar())
            c == '.'.code || c == '-'.code || c == '*'.code || c == '_'.code -> sb.append(c.toChar())
            c == ' '.code -> sb.append('+')
            else -> {
                sb.append('%')
                sb.append("0123456789ABCDEF"[(c shr 4) and 0xF])
                sb.append("0123456789ABCDEF"[c and 0xF])
            }
        }
    }
    return sb.toString()
}

/**
 * `SeerrApiClientImpl.withAuth` as data: `X-Api-Key` for
 * [SeerrCredentials.ApiKey], `Cookie` for [SeerrCredentials.SessionCookie].
 */
internal fun seerrAuthHeaders(credentials: SeerrCredentials): List<Pair<String, String>> =
    when (credentials) {
        is SeerrCredentials.ApiKey -> listOf("X-Api-Key" to credentials.apiKey)
        is SeerrCredentials.SessionCookie -> listOf("Cookie" to credentials.cookie)
    }

/**
 * `getRequests`' hand-assembled path, verbatim (string concatenation, not a
 * query builder — the JVM impl embeds take/skip/filter/sort/sortDirection
 * unencoded, appends the optional params in exactly this order, and
 * URLEncoder-encodes only `search`, which is skipped entirely when blank).
 */
internal fun seerrRequestsPath(
    take: Int,
    skip: Int,
    filter: String,
    sort: String,
    sortDirection: String,
    requestedBy: Int?,
    mediaType: String?,
    search: String?,
): String = buildString {
    append("/request?take=$take&skip=$skip&filter=$filter&sort=$sort&sortDirection=$sortDirection")
    requestedBy?.let { append("&requestedBy=$it") }
    mediaType?.let { append("&mediaType=$it") }
    search?.takeIf { it.isNotBlank() }?.let {
        append("&search=")
        append(urlFormEncode(it))
    }
}

/**
 * `getDiscoverMovies`' path: `page` always; `primaryReleaseDateGte`
 * URLEncoder-encoded when present; custom-row [params] (genre / vote floor /
 * sort / year window folded into date bounds) appended after. Param names are
 * Seerr/Overseerr's camelCase discover vocabulary.
 */
internal fun seerrDiscoverMoviesPath(
    page: Int,
    primaryReleaseDateGte: String?,
    params: SeerrDiscoverParams? = null,
): String = buildString {
    append("/discover/movies?page=$page")
    if (primaryReleaseDateGte != null) {
        append("&primaryReleaseDateGte=")
        append(urlFormEncode(primaryReleaseDateGte))
    }
    appendSeerrDiscoverParams(
        dateGteName = "primaryReleaseDateGte",
        dateLteName = "primaryReleaseDateLte",
        explicitGte = primaryReleaseDateGte,
        params = params,
    )
}

/** `getDiscoverTv`' path: the TV twin of [seerrDiscoverMoviesPath] (firstAirDate bounds). */
internal fun seerrDiscoverTvPath(
    page: Int,
    firstAirDateGte: String?,
    params: SeerrDiscoverParams? = null,
): String = buildString {
    append("/discover/tv?page=$page")
    if (firstAirDateGte != null) {
        append("&firstAirDateGte=")
        append(urlFormEncode(firstAirDateGte))
    }
    appendSeerrDiscoverParams(
        dateGteName = "firstAirDateGte",
        dateLteName = "firstAirDateLte",
        explicitGte = firstAirDateGte,
        params = params,
    )
}

/**
 * Appends the custom-row discover params common to the movie/TV endpoints.
 * The year window folds into the SAME date-bound params Seerr already
 * understands (ISO yyyy-MM-dd compares lexicographically): the effective gte
 * is the LATER of the explicit bound and Jan 1 of [SeerrDiscoverParams.yearFrom];
 * the effective lte the EARLIER of the explicit bound and Dec 31 of yearTo.
 */
private fun StringBuilder.appendSeerrDiscoverParams(
    dateGteName: String,
    dateLteName: String,
    explicitGte: String?,
    params: SeerrDiscoverParams?,
) {
    if (params == null) return
    val yearFromBound = params.yearFrom?.let { "$it-01-01" }
    val yearToBounds = params.yearTo?.let { "$it-12-31" }
    val effectiveGte = listOfNotNull(explicitGte ?: params.releaseDateGte, yearFromBound).maxOrNull()
    val effectiveLte = listOfNotNull(params.releaseDateLte, yearToBounds).minOrNull()
    // The explicit gte (if any) was already appended by the caller — only
    // append when the fold changed it.
    if (effectiveGte != null && effectiveGte != explicitGte) {
        append('&').append(dateGteName).append('=').append(urlFormEncode(effectiveGte))
    }
    if (effectiveLte != null) {
        append('&').append(dateLteName).append('=').append(urlFormEncode(effectiveLte))
    }
    if (params.genreIds.isNotEmpty()) {
        append("&genre=")
        append(urlFormEncode(params.genreIds.joinToString(",")))
    }
    if (params.minVoteAverage > 0f) {
        append("&voteAverageGte=").append(params.minVoteAverage)
    }
    params.sortBy?.let {
        append("&sortBy=")
        append(urlFormEncode(it))
    }
}

/**
 * `getIssues`' path, verbatim: take/skip/filter/sort embedded unencoded the
 * way [seerrRequestsPath] does. `filter` is Seerr's `all` / `open` / `resolved`;
 * `sort` its `added` / `modified`.
 */
internal fun seerrIssuesPath(take: Int, skip: Int, filter: String, sort: String): String =
    "/issue?take=$take&skip=$skip&filter=$filter&sort=$sort"

/**
 * The discover routes' own plural: `movies` for the movie kind, `tv` for
 * everything else — the routes' spelling, not the wire discriminator's.
 */
internal fun seerrDiscoverRouteType(mediaType: String): String =
    if (SeerrMediaKind.fromWire(mediaType) == SeerrMediaKind.MOVIE) "movies" else "tv"

/**
 * The categorized discover routes — `/discover/{movies|tv}/{category}/{id}`
 * (genre, studio, keyword on both kinds; network on TV only) — which share
 * the plain discover envelope. [type] is the route's own plural (`movies`/`tv`).
 */
internal fun seerrDiscoverCategoryPath(
    type: String,
    category: SeerrDiscoverCategory,
    id: Int,
    page: Int,
): String = "/discover/$type/${category.wire}/$id?page=$page"

/** `/discover/{movies|tv}/upcoming`. */
internal fun seerrDiscoverUpcomingPath(type: String, page: Int): String = "/discover/$type/upcoming?page=$page"

/**
 * `lookupSonarrByTmdb`'s decode: Sonarr's series lookup answers a bare array
 * (the current Seerr shape); older builds wrapped the same rows in a `series`
 * object — both read here, anything else is an empty list. Rows without a
 * positive TVDB id carry nothing to match and are dropped (the reference's
 * `tvdbId > 0` filter).
 */
internal fun seerrTvdbCandidatesFromLookup(payload: JsonElement): List<SeerrTvdbCandidate> {
    val rows: List<JsonElement> = when (payload) {
        is JsonArray -> payload
        is JsonObject -> payload["series"] as? JsonArray ?: return emptyList()
        else -> return emptyList()
    }
    return rows.mapNotNull { row ->
        runCatching { arrSeerrWireJson.decodeFromJsonElement(WireSeerrSonarrSeries.serializer(), row) }
            .getOrNull()
            ?.toModel()
            ?.takeIf { it.tvdbId > 0 }
    }
}

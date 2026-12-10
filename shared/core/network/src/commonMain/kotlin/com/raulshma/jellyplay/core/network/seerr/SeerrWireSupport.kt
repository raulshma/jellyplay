package com.raulshma.jellyplay.core.network.seerr

import com.raulshma.jellyplay.core.model.seerr.SeerrCertificationOption
import com.raulshma.jellyplay.core.model.seerr.SeerrCredentials
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrTvdbCandidate
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Pure, commonMain wire helpers for the Seerr/TMDB client —
 * the byte-level conventions of the jvmShared `SeerrApiClientImpl`
 * (OkHttp), extracted so commonTest can pin them and the JVM impl can
 * delegate to them (single home: same paths, same error strings, same
 * encodings — no second copy to keep in sync).
 *
 * The Radarr/Sonarr clients reuse [arrSeerrWireJson] and the arr siblings in
 * `com.raulshma.jellyplay.core.network.arr` (they share this seam's shape;
 * see `ArrWireSupport.kt`).
 */

/**
 * The one lenient wire Json: `ignoreUnknownKeys + coerceInputValues +
 * isLenient`, and kotlinx's default `encodeDefaults = false` — which is
 * load-bearing on the encode side: the JVM builds
 * `SeerrRequestPayload`/`SeerrEditRequestPayload` and encodes them with
 * THIS configuration, so `is4k = false` and every null field are omitted
 * from the POST body. `SeerrApiClientImpl.lenientJson` aliases this
 * instance (its historical name, kept for existing callers).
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
    if (params.maxVoteAverage > 0f) {
        append("&voteAverageLte=").append(params.maxVoteAverage)
    }
    params.sortBy?.let {
        append("&sortBy=")
        append(urlFormEncode(it))
    }
    // Hub dimensions, in a fixed order (the request path is also
    // the cache key). Joins follow Seerr's convention: comma = all-of
    // (genres above, keywords), bar = any-of (languages, certifications,
    // watch providers). The client-side fields (withoutGenreIds,
    // withoutOriginalLanguages, crewRoles) deliberately never append.
    params.minVoteCount?.let { append("&voteCountGte=").append(it) }
    params.maxVoteCount?.let { append("&voteCountLte=").append(it) }
    params.minRuntimeMinutes?.let { append("&withRuntimeGte=").append(it) }
    params.maxRuntimeMinutes?.let { append("&withRuntimeLte=").append(it) }
    if (params.originalLanguages.isNotEmpty()) {
        append("&language=")
        append(urlFormEncode(params.originalLanguages.joinToString("|")))
    }
    if (params.certifications.isNotEmpty()) {
        append("&certification=")
        append(urlFormEncode(params.certifications.joinToString("|")))
        params.certificationCountry?.let {
            append("&certificationCountry=")
            append(urlFormEncode(it))
        }
    }
    if (params.watchProviderIds.isNotEmpty()) {
        append("&watchProviders=")
        append(urlFormEncode(params.watchProviderIds.joinToString("|")))
        params.watchRegion?.let {
            append("&watchRegion=")
            append(urlFormEncode(it))
        }
    }
    if (params.keywordRefs.isNotEmpty()) {
        append("&keywords=")
        append(urlFormEncode(params.keywordRefs.joinToString(",") { it.id.toString() }))
    }
    if (params.withoutKeywordRefs.isNotEmpty()) {
        append("&excludeKeywords=")
        append(urlFormEncode(params.withoutKeywordRefs.joinToString(",") { it.id.toString() }))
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

/** `/person/{tmdbId}/combined_credits` — the person-feed read. */
internal fun seerrPersonCreditsPath(personId: Int): String = "/person/$personId/combined_credits"

/**
 * `/certifications/{movie|tv}` — the path's kind is the wire discriminator
 * (`movie`/`tv`), NOT the discover route plural.
 */
internal fun seerrCertificationsPath(mediaType: String): String =
    "/certifications/${seerrDiscoverKind(mediaType)}"

/** `/watchproviders/{movies|tv}?watchRegion={region}` — route-plural kind, region form-encoded. */
internal fun seerrWatchProvidersPath(mediaType: String, region: String): String =
    "/watchproviders/${seerrDiscoverRouteType(mediaType)}?watchRegion=${urlFormEncode(region)}"

/** `/languages` — the original-language option list. */
internal fun seerrLanguagesPath(): String = "/languages"

/** `/search/keyword?query=` — TMDB keyword typeahead through Seerr. */
internal fun seerrKeywordSearchPath(query: String): String =
    "/search/keyword?query=${urlFormEncode(query)}"

/** The certifications route's kind spelling: `movie` for the movie kind, `tv` otherwise. */
private fun seerrDiscoverKind(mediaType: String): String =
    if (SeerrMediaKind.fromWire(mediaType) == SeerrMediaKind.MOVIE) "movie" else "tv"

/**
 * `getCertifications`' decode: the payload is a country → certifications
 * map; the seam picks [country]'s list (missing country = empty), in server
 * order. Malformed rows are skipped, never thrown — option lists degrade to
 * "no chips" instead of failing the hub.
 */
internal fun seerrCertificationsFromPayload(
    payload: JsonElement,
    country: String,
): List<SeerrCertificationOption> {
    val rows = (payload as? JsonObject)?.get(country) as? JsonArray ?: return emptyList()
    return rows.mapNotNull { row ->
        runCatching { arrSeerrWireJson.decodeFromJsonElement(WireSeerrCertificationOption.serializer(), row) }
            .getOrNull()
            ?.toModel()
            ?.takeIf { it.certification.isNotBlank() }
    }
}

/**
 * `getWatchProvidersList`'s decode: groups by country; the seam picks
 * [region]'s flatrate list (Seerr answers every region in one payload when
 * asked without one, or just the asked one — either reads here).
 */
internal fun seerrWatchProvidersFromPayload(
    payload: JsonElement,
    region: String,
): List<SeerrWatchProviderOption> {
    val groups = runCatching {
        arrSeerrWireJson.decodeFromJsonElement(WireSeerrWatchProvidersResponse.serializer(), payload)
    }.getOrNull() ?: return emptyList()
    val group = groups.watchProviders.firstOrNull { it.iso31661.equals(region, ignoreCase = true) }
        ?: groups.watchProviders.singleOrNull()
        ?: return emptyList()
    return group.flatrate
        .map { SeerrWatchProviderOption(id = it.id, name = it.name, logoPath = it.logoPath) }
        .filter { it.id > 0 && it.name.isNotBlank() }
}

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

package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.TmdbNamedRef
import com.raulshma.jellyplay.core.model.TmdbReleaseDates
import com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProvider
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderRegion
import com.raulshma.jellyplay.core.model.seerr.TmdbDetails
import com.raulshma.jellyplay.core.model.seerr.TmdbReview
import com.raulshma.jellyplay.core.network.RetryPolicy
import com.raulshma.jellyplay.core.network.seerr.SeerrApiClientImpl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

@Serializable
private data class TmdbReviewsResponse(
    val results: List<TmdbReview> = emptyList()
)

/** Parses a TMDB `/reviews` response body. Top-level so parsing is unit-testable. */
internal fun parseTmdbReviews(json: Json, text: String): List<TmdbReview> =
    json.decodeFromString<TmdbReviewsResponse>(text).results

@Serializable
private data class TmdbNamedSearchResponse(
    val results: List<TmdbNamedSearchItem> = emptyList()
)

@Serializable
private data class TmdbNamedSearchItem(
    val id: Int = 0,
    val name: String = "",
)

/**
 * Parses a TMDB `/search/{company|network|person}` body: rows with a
 * positive id and a name, in server order (relevance). Top-level so parsing
 * is unit-testable.
 */
internal fun parseTmdbNamedSearch(json: Json, text: String): List<TmdbNamedRef> =
    json.decodeFromString<TmdbNamedSearchResponse>(text).results
        .filter { it.id > 0 && it.name.isNotBlank() }
        .map { TmdbNamedRef(id = it.id, name = it.name) }

@Serializable
private data class TmdbDetailsResponse(
    val overview: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
)

/** Parses a TMDB `/3/{movie|tv}/{id}` details body. Top-level so parsing is unit-testable. */
internal fun parseTmdbDetails(json: Json, text: String): TmdbDetails {
    val dto = json.decodeFromString<TmdbDetailsResponse>(text)
    return TmdbDetails(
        voteAverage = dto.voteAverage,
        voteCount = dto.voteCount,
        overview = dto.overview,
    )
}

@Serializable
private data class TmdbWatchProviderItemDto(
    @SerialName("display_priority") val displayPriority: Int = 0,
    @SerialName("logo_path") val logoPath: String? = null,
    @SerialName("provider_id") val providerId: Int = 0,
    @SerialName("provider_name") val providerName: String = "",
)

@Serializable
private data class TmdbWatchProviderRegionDto(
    val link: String? = null,
    val flatrate: List<TmdbWatchProviderItemDto> = emptyList(),
    val buy: List<TmdbWatchProviderItemDto> = emptyList(),
    val rent: List<TmdbWatchProviderItemDto> = emptyList(),
)

@Serializable
private data class TmdbWatchProvidersResponse(
    val results: Map<String, TmdbWatchProviderRegionDto> = emptyMap(),
)

/** Parses a TMDB `/watch/providers` body into a map keyed by uppercase ISO-3166-1 code. */
internal fun parseTmdbWatchProviders(
    json: Json,
    text: String,
): Map<String, SeerrWatchProviderRegion> {
    val response = json.decodeFromString<TmdbWatchProvidersResponse>(text)
    fun TmdbWatchProviderItemDto.toDomain() = SeerrWatchProvider(
        displayPriority = displayPriority,
        logoPath = logoPath,
        id = providerId,
        name = providerName,
    )
    return buildMap {
        response.results.forEach { (iso, region) ->
            val code = iso.trim().uppercase()
            if (code.isNotEmpty()) {
                put(
                    code,
                    SeerrWatchProviderRegion(
                        iso31661 = code,
                        link = region.link,
                        streaming = region.flatrate.map { it.toDomain() },
                        buy = region.buy.map { it.toDomain() },
                        rent = region.rent.map { it.toDomain() },
                    ),
                )
            }
        }
    }
}

@Serializable
private data class TmdbReleaseDateEntryDto(
    @SerialName("release_date") val releaseDate: String = "",
    val type: Int = 0,
)

@Serializable
private data class TmdbReleaseDateCountryDto(
    @SerialName("iso_3166_1") val iso31661: String = "",
    @SerialName("release_dates") val releaseDates: List<TmdbReleaseDateEntryDto> = emptyList(),
)

@Serializable
private data class TmdbReleaseDatesResponse(
    val results: List<TmdbReleaseDateCountryDto> = emptyList(),
)

/**
 * Parses a TMDB `/3/movie/{id}/release_dates` body, extracting earliest
 * Cinema (type 3, falling back to type 2 limited theatrical), Digital (type 4),
 * and Physical (type 5) ISO date strings (`YYYY-MM-DD`) for [preferredRegion]
 * with graceful fallback to `"US"` then any region.
 */
internal fun parseTmdbMovieReleaseDates(
    json: Json,
    text: String,
    preferredRegion: String = "US",
): TmdbReleaseDates {
    val response = json.decodeFromString<TmdbReleaseDatesResponse>(text)
    val preferred = preferredRegion.trim().uppercase().ifEmpty { "US" }
    val byRegion = response.results.associateBy { it.iso31661.trim().uppercase() }

    fun List<TmdbReleaseDateEntryDto>.earliestFor(vararg types: Int): String? =
        filter { it.type in types && it.releaseDate.length >= 10 }
            .map { it.releaseDate.substring(0, 10) }
            .minOrNull()

    fun pickDate(vararg types: Int): Pair<String?, String?> {
        val preferredEntry = byRegion[preferred]?.releaseDates?.earliestFor(*types)
        if (preferredEntry != null) return preferredEntry to preferred
        val usEntry = byRegion["US"]?.releaseDates?.earliestFor(*types)
        if (usEntry != null) return usEntry to "US"
        for (country in response.results) {
            val found = country.releaseDates.earliestFor(*types)
            if (found != null) return found to country.iso31661.uppercase()
        }
        return null to null
    }

    val (cinema, cinemaRegion) = pickDate(3, 2)
    val (digital, digitalRegion) = pickDate(4)
    val (physical, physicalRegion) = pickDate(5)
    val resolvedRegion = cinemaRegion ?: digitalRegion ?: physicalRegion ?: preferred
    return TmdbReleaseDates(
        cinemaDate = cinema,
        digitalDate = digital,
        physicalDate = physical,
        region = resolvedRegion,
    )
}

class TmdbApiClientImpl(
    okHttpClient: OkHttpClient,
) : TmdbApiClient {

    private val json = SeerrApiClientImpl.lenientJson

    private val apiKey = "1f54bd990f1cd6ca033b09cc0412a4d5" // Community TMDB API Key

    @Serializable
    private data class TmdbVideosResponse(
        val results: List<TmdbVideo> = emptyList()
    )

    @Serializable
    private data class TmdbVideo(
        val key: String? = null,
        val name: String? = null,
        val size: Int = 0,
        val type: String? = null,
        val site: String? = null,
    )

    /**
     * The shared OkHttp execute chassis. TMDB's declared deltas ride the
     * Options: a body-ignoring HTTP-failure text, its own network/parse
     * texts, the IOException-backed "Empty response from TMDB" arm, and
     * Retry-After capture (new with the chassis fold — TMDB rate-limits, and
     * [RetryPolicy] now floors its backoff at the server's advice). Retry
     * rides [tmdbFetch] itself at [HttpExecutor.MAX_RETRIES], replacing the
     * deleted `ResilientTmdbApiClient` DI wrapper.
     */
    private val http = HttpExecutor(
        okHttpClient = okHttpClient,
        options = HttpExecutor.Options(
            parseErrorMessage = { code, _ -> "TMDB request failed: $code" },
            formatNetworkError = { e -> "TMDB network error: ${e.message ?: ""}" },
            captureRetryAfter = true,
            emptyBodyText = "Empty response from TMDB",
        ),
    )

    override suspend fun getVideos(tmdbId: Int, mediaType: MediaType): Result<List<SeerrRelatedVideo>> =
        tmdbFetch(tmdbId, mediaType, "videos") { text ->
            json.decodeFromString<TmdbVideosResponse>(text).results.map {
                SeerrRelatedVideo(
                    key = it.key,
                    name = it.name,
                    size = it.size,
                    type = it.type,
                    site = it.site,
                    url = if (it.site?.lowercase() == "youtube") "https://www.youtube.com/watch?v=${it.key}" else null
                )
            }
        }

    override suspend fun getReviews(tmdbId: Int, mediaType: MediaType): Result<List<TmdbReview>> =
        tmdbFetch(tmdbId, mediaType, "reviews") { parseTmdbReviews(json, it) }

    override suspend fun getDetails(tmdbId: Int, mediaType: MediaType): Result<TmdbDetails> =
        tmdbFetch(tmdbId, mediaType, endpoint = "") { parseTmdbDetails(json, it) }

    override suspend fun getWatchProviders(
        tmdbId: Int,
        mediaType: MediaType,
    ): Result<Map<String, SeerrWatchProviderRegion>> =
        tmdbFetch(tmdbId, mediaType, endpoint = "watch/providers") { parseTmdbWatchProviders(json, it) }

    override suspend fun getSeasonWatchProviders(
        tmdbId: Int,
        seasonNumber: Int,
    ): Result<Map<String, SeerrWatchProviderRegion>> =
        tmdbFetch(tmdbId, MediaType.SERIES, endpoint = "season/$seasonNumber/watch/providers") {
            parseTmdbWatchProviders(json, it)
        }

    override suspend fun getMovieReleaseDates(
        tmdbId: Int,
        preferredRegion: String,
    ): Result<TmdbReleaseDates> =
        tmdbFetch(tmdbId, MediaType.MOVIE, endpoint = "release_dates") {
            parseTmdbMovieReleaseDates(json, it, preferredRegion)
        }

    override suspend fun searchCompanies(query: String): Result<List<TmdbNamedRef>> =
        tmdbSearchFetch("company", query)

    override suspend fun searchNetworks(query: String): Result<List<TmdbNamedRef>> =
        tmdbSearchFetch("network", query)

    override suspend fun searchPeople(query: String): Result<List<TmdbNamedRef>> =
        tmdbSearchFetch("person", query)

    /**
     * Shared GET `/3/search/{kind}?query=` plumbing — the [tmdbFetch] chassis
     * over a query URL instead of an id path (same retry + failure texts).
     */
    private suspend fun tmdbSearchFetch(kind: String, query: String): Result<List<TmdbNamedRef>> {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val url = "https://api.themoviedb.org/3/search/$kind?query=$encoded&api_key=$apiKey"
        val request = Request.Builder().url(url).get().build()
        return RetryPolicy.executeWithRetry(maxRetries = HttpExecutor.MAX_RETRIES) {
            try {
                withContext(Dispatchers.IO) {
                    Result.success(parseTmdbNamedSearch(json, http.executeForBodyText(request)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                Result.failure(e)
            } catch (e: IOException) {
                Result.failure(ApiException.fromNetwork(e, "TMDB network error: ${e.message ?: ""}"))
            } catch (e: Exception) {
                Result.failure(
                    ApiException(
                        isRetryable = false,
                        message = "TMDB parse error: ${e.message ?: ""}",
                        cause = e,
                    ),
                )
            }
        }
    }

    /**
     * Shared GET `/3/{movie|tv}/{id}/{endpoint}` plumbing: builds the URL and
     * runs ONE retry-wrapped execution on the [HttpExecutor] chassis — the
     * body text via [HttpExecutor.executeForBodyText] (HTTP-status failures
     * throw the Options-shaped [ApiException], an absent body the
     * "Empty response from TMDB" arm), then [parse] maps it. Transport
     * failures map onto [ApiException] fromNetwork; parse failures surface
     * as the non-retryable "TMDB parse error" instead of throwing
     * SerializationException raw. A blank [endpoint] targets the item itself
     * (`/3/{movie|tv}/{id}`) — the details read.
     */
    private suspend fun <T> tmdbFetch(
        tmdbId: Int,
        mediaType: MediaType,
        endpoint: String,
        parse: (String) -> T,
    ): Result<T> {
        val typeStr = if (mediaType == MediaType.MOVIE) "movie" else "tv"
        val endpointSegment = if (endpoint.isBlank()) "" else "/$endpoint"
        val url = "https://api.themoviedb.org/3/$typeStr/$tmdbId$endpointSegment?api_key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .get()
            .build()

        return RetryPolicy.executeWithRetry(maxRetries = HttpExecutor.MAX_RETRIES) {
            try {
                withContext(Dispatchers.IO) {
                    val text = http.executeForBodyText(request)
                    Result.success(parse(text))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                // Already classified by the chassis (HTTP status / empty body).
                Result.failure(e)
            } catch (e: IOException) {
                Result.failure(ApiException.fromNetwork(e, "TMDB network error: ${e.message ?: ""}"))
            } catch (e: Exception) {
                Result.failure(
                    ApiException(
                        isRetryable = false,
                        message = "TMDB parse error: ${e.message ?: ""}",
                        cause = e,
                    ),
                )
            }
        }
    }
}

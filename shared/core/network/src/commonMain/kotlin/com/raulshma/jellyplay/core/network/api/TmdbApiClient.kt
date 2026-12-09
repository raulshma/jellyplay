package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.TmdbNamedRef
import com.raulshma.jellyplay.core.model.TmdbReleaseDates
import com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderRegion
import com.raulshma.jellyplay.core.model.seerr.TmdbDetails
import com.raulshma.jellyplay.core.model.seerr.TmdbReview

interface TmdbApiClient {
    suspend fun getVideos(tmdbId: Int, mediaType: MediaType): Result<List<SeerrRelatedVideo>>

    /** Reviews for a movie/series, straight from TMDB (independent of Seerr). */
    suspend fun getReviews(tmdbId: Int, mediaType: MediaType): Result<List<TmdbReview>>

    /**
     * Details for a movie/series, straight from TMDB (`/3/{movie|tv}/{id}`) —
     * the vote aggregate + overview: the ratings strip's no-plugin,
     * no-Seerr source. Null vote fields mean the item has no votes yet.
     */
    suspend fun getDetails(tmdbId: Int, mediaType: MediaType): Result<TmdbDetails>

    /**
     * Streaming/rent/buy providers per ISO-3166-1 country code from TMDB
     * (`/3/{movie|tv}/{id}/watch/providers`) — feeds Elsewhere on library
     * Movie and Series detail screens.
     */
    suspend fun getWatchProviders(
        tmdbId: Int,
        mediaType: MediaType,
    ): Result<Map<String, SeerrWatchProviderRegion>> = Result.success(emptyMap())

    /**
     * Season-scoped streaming providers per ISO-3166-1 country code from TMDB
     * (`/3/tv/{id}/season/{seasonNumber}/watch/providers`) — feeds per-season
     * Elsewhere grouping on library Series and Season detail screens.
     */
    suspend fun getSeasonWatchProviders(
        tmdbId: Int,
        seasonNumber: Int,
    ): Result<Map<String, SeerrWatchProviderRegion>> = Result.success(emptyMap())

    /**
     * Movie release dates by type (3=Cinema, 4=Digital, 5=Physical) from TMDB
     * (`/3/movie/{id}/release_dates`) with regional fallback.
     */
    suspend fun getMovieReleaseDates(
        tmdbId: Int,
        preferredRegion: String = "US",
    ): Result<TmdbReleaseDates> = Result.success(TmdbReleaseDates(region = preferredRegion))

    /**
     * TMDB name searches (`/3/search/{company|network|person}`) — resolve a
     * Jellyfin page's display name to the numeric TMDB id the categorized
     * discover routes take. Default empty: name resolution is best-effort
     * garnish on the "More from…" strips, never a hard dependency.
     */
    suspend fun searchCompanies(query: String): Result<List<TmdbNamedRef>> =
        Result.success(emptyList())

    suspend fun searchNetworks(query: String): Result<List<TmdbNamedRef>> =
        Result.success(emptyList())

    suspend fun searchPeople(query: String): Result<List<TmdbNamedRef>> =
        Result.success(emptyList())
}

package com.raulshma.jellyplay.core.network.seerr

import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.*

/**
 * The Seerr/Overseerr transport seam. Read members return core/model READ
 * models — the wire shapes (page envelopes, raw status ints, TMDB-only
 * fields) decode into this package's internal `SeerrWireDtos` and map at the
 * seam: search/discover/trending/recommendations/similar fold their envelope
 * to the item list, the requests page folds to [com.raulshma.jellyplay.core.model.seerr.SeerrRequestPage],
 * and every status column arrives enum-interpreted.
 */
interface SeerrApiClient {

    suspend fun loginJellyfin(
        baseUrl: String,
        username: String,
        password: String,
    ): Result<String>

    suspend fun loginLocal(
        baseUrl: String,
        email: String,
        password: String,
    ): Result<String>

    suspend fun testConnection(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<SeerrStatusResponse>

    suspend fun search(
        baseUrl: String,
        credentials: SeerrCredentials,
        query: String,
        page: Int = 1,
    ): Result<List<SeerrSearchItem>>

    suspend fun getMovieDetails(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
    ): Result<SeerrMovieDetails>

    suspend fun getTvDetails(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
    ): Result<SeerrTvDetails>

    suspend fun getTvSeasonDetails(
        baseUrl: String,
        credentials: SeerrCredentials,
        tvId: Int,
        seasonNumber: Int,
    ): Result<SeerrSeasonDetail>

    suspend fun getMovieRatings(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
    ): Result<SeerrRatings>

    suspend fun getTvRatings(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
    ): Result<SeerrRatings>

    suspend fun getMovieRatingsCombined(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
    ): Result<SeerrRatings>

    suspend fun getMovieRecommendations(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
        page: Int = 1,
    ): Result<List<SeerrSearchItem>>

    suspend fun getMovieSimilar(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
        page: Int = 1,
    ): Result<List<SeerrSearchItem>>

    suspend fun getTvRecommendations(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
        page: Int = 1,
    ): Result<List<SeerrSearchItem>>

    suspend fun getTvSimilar(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
        page: Int = 1,
    ): Result<List<SeerrSearchItem>>

    suspend fun requestMedia(
        baseUrl: String,
        credentials: SeerrCredentials,
        mediaType: String,
        mediaId: Int,
        tvdbId: Int? = null,
        seasons: List<Int>? = null,
        serverId: Int? = null,
        profileId: Int? = null,
        rootFolder: String? = null,
        tags: List<Int>? = null,
    ): Result<SeerrMediaRequest>

    suspend fun getRadarrSettings(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<List<SeerrRadarrSettings>>

    suspend fun getSonarrSettings(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<List<SeerrSonarrSettings>>

    suspend fun getRadarrServiceDetail(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
    ): Result<SeerrRadarrServiceDetail>

    suspend fun getSonarrServiceDetail(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
    ): Result<SeerrSonarrServiceDetail>

    suspend fun getServiceRadarrServers(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<List<SeerrServiceServer>>

    suspend fun getServiceSonarrServers(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<List<SeerrServiceServer>>

    /**
     * One `/service/{radarr,sonarr}/{id}` detail fetch — the kind-paired
     * members folded onto [ArrServiceKind]; the payload decodes to the
     * concrete [SeerrServiceDetail] subclass for [kind].
     */
    suspend fun getServiceDetail(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
        kind: ArrServiceKind,
    ): Result<SeerrServiceDetail>

    suspend fun getTrending(
        baseUrl: String,
        credentials: SeerrCredentials,
        page: Int = 1,
    ): Result<List<SeerrSearchItem>>

    suspend fun getDiscoverMovies(
        baseUrl: String,
        credentials: SeerrCredentials,
        page: Int = 1,
        primaryReleaseDateGte: String? = null,
        params: SeerrDiscoverParams? = null,
    ): Result<List<SeerrSearchItem>>

    suspend fun getDiscoverTv(
        baseUrl: String,
        credentials: SeerrCredentials,
        page: Int = 1,
        firstAirDateGte: String? = null,
        params: SeerrDiscoverParams? = null,
    ): Result<List<SeerrSearchItem>>

    suspend fun getRequests(
        baseUrl: String,
        credentials: SeerrCredentials,
        take: Int = 10,
        skip: Int = 0,
        filter: String = "pending",
        sort: String = "added",
        sortDirection: String = "desc",
        requestedBy: Int? = null,
        mediaType: String? = null,
        search: String? = null,
    ): Result<SeerrRequestPage>

    suspend fun getRequest(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
    ): Result<SeerrRequestItem>

    suspend fun approveRequest(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
    ): Result<SeerrRequestItem>

    suspend fun declineRequest(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
    ): Result<SeerrRequestItem>

    suspend fun retryRequest(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
    ): Result<SeerrRequestItem>

    suspend fun deleteRequest(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
    ): Result<Unit>

    suspend fun deleteMedia(
        baseUrl: String,
        credentials: SeerrCredentials,
        mediaId: Int,
        is4k: Boolean = false,
    ): Result<Unit>

    suspend fun editRequest(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
        mediaType: String,
        mediaId: Int,
        serverId: Int?,
        profileId: Int?,
        rootFolder: String?,
        tags: List<Int>?,
        seasons: List<Int>?,
        languageProfileId: Int? = null,
        userId: Int? = null,
    ): Result<SeerrRequestItem>

    suspend fun getRequestCount(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<SeerrRequestCount>

    suspend fun getCurrentUser(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<SeerrCurrentUser>

    // ── issues ──────────────────────────────────────────────────────────────

    /**
     * One page of the issues list — `GET /issue`. `filter` is Seerr's
     * `all` / `open` / `resolved`; `sort` its `added` / `modified`. The list
     * is global (every title), so callers filter rows by `media` client-side.
     */
    suspend fun getIssues(
        baseUrl: String,
        credentials: SeerrCredentials,
        take: Int = 20,
        skip: Int = 0,
        filter: String = "open",
        sort: String = "added",
    ): Result<SeerrIssuePage>

    /** One issue with its comments populated — `GET /issue/{id}`. */
    suspend fun getIssue(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
    ): Result<SeerrIssue>

    /**
     * Reports an issue — `POST /issue`. [mediaId] is Seerr's INTERNAL media id
     * (`/movie|tv/{tmdbId}` → `mediaInfo.id`), never the TMDB id.
     */
    suspend fun reportIssue(
        baseUrl: String,
        credentials: SeerrCredentials,
        mediaId: Int,
        issueType: SeerrIssueType,
        problemSeason: Int = 0,
        problemEpisode: Int = 0,
        message: String = "",
    ): Result<SeerrIssue>

    /** Adds a comment — `POST /issue/{id}/comment`. */
    suspend fun commentOnIssue(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
        message: String,
    ): Result<Unit>

    /** Reopens (`POST /issue/{id}/open`) or resolves (`POST /issue/{id}/resolved`) an issue. */
    suspend fun setIssueStatus(
        baseUrl: String,
        credentials: SeerrCredentials,
        id: Int,
        open: Boolean,
    ): Result<Unit>

    // ── quota / settings / users ────────────────────────────────────────────

    /** The user's rolling-window request quota — `GET /user/{id}/quota` (both sides null for admins). */
    suspend fun getUserQuota(
        baseUrl: String,
        credentials: SeerrCredentials,
        userId: Int,
    ): Result<SeerrQuota>

    /** `GET /settings/main`, read for its two request-relevant flags. */
    suspend fun getRequestSettings(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<SeerrRequestSettings>

    /** `GET /user` — the requester list behind edit-before-approve (managers only). */
    suspend fun getUsers(
        baseUrl: String,
        credentials: SeerrCredentials,
        take: Int = 1000,
    ): Result<List<SeerrUser>>

    // ── collection / TVDB match ─────────────────────────────────────────────

    /** A TMDB collection with its member movies — `GET /collection/{id}`. */
    suspend fun getCollection(
        baseUrl: String,
        credentials: SeerrCredentials,
        collectionId: Int,
    ): Result<SeerrCollectionDetails>

    /**
     * Sonarr's series candidates for a TV show — `GET /service/sonarr/lookup/{tmdbId}`,
     * the manual TVDB match list. 404 = Seerr has no Sonarr configured.
     */
    suspend fun lookupSonarrByTmdb(
        baseUrl: String,
        credentials: SeerrCredentials,
        tmdbId: Int,
    ): Result<List<SeerrTvdbCandidate>>

    // ── categorized discover ────────────────────────────────────────────────

    /**
     * `/discover/{movies|tv}/{category}/{id}` — genre, studio and keyword on
     * both kinds, network on TV only. [mediaType] is the wire discriminator
     * (`movie` / `tv`); the route's plural is derived from it.
     */
    suspend fun discoverByCategory(
        baseUrl: String,
        credentials: SeerrCredentials,
        mediaType: String,
        category: SeerrDiscoverCategory,
        id: Int,
        page: Int = 1,
    ): Result<List<SeerrSearchItem>>

    /** `/discover/{movies|tv}/upcoming`. */
    suspend fun getUpcoming(
        baseUrl: String,
        credentials: SeerrCredentials,
        mediaType: String,
        page: Int = 1,
    ): Result<List<SeerrSearchItem>>

    // ── person credits + discover filter options (Wave 2.2) ─────────────────

    /** `/person/{tmdbId}/combined_credits` — cast then crew, each in server order. */
    suspend fun getPersonCombinedCredits(
        baseUrl: String,
        credentials: SeerrCredentials,
        personId: Int,
    ): Result<List<SeerrPersonCredit>>

    /** `/certifications/{movie|tv}` — [country]'s certifications, in server order. */
    suspend fun getCertifications(
        baseUrl: String,
        credentials: SeerrCredentials,
        mediaType: String,
        country: String,
    ): Result<List<SeerrCertificationOption>>

    /** `/watchproviders/{movies|tv}?watchRegion=` — [region]'s flatrate providers. */
    suspend fun getWatchProviderOptions(
        baseUrl: String,
        credentials: SeerrCredentials,
        mediaType: String,
        region: String,
    ): Result<List<SeerrWatchProviderOption>>

    /** `/languages` — the original-language option list. */
    suspend fun getDiscoverLanguages(
        baseUrl: String,
        credentials: SeerrCredentials,
    ): Result<List<SeerrLanguageOption>>

    /** `/search/keyword?query=` — TMDB keyword typeahead through Seerr. */
    suspend fun searchKeywords(
        baseUrl: String,
        credentials: SeerrCredentials,
        query: String,
    ): Result<List<SeerrKeywordRef>>
}

package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface SeerrRepository {

    suspend fun testConnection(): Result<SeerrStatusResponse>

    suspend fun search(query: String, page: Int = 1): Result<List<SeerrSearchItem>>

    suspend fun getMovieDetails(tmdbId: Int): Result<SeerrMovieDetails>

    suspend fun getTvDetails(tmdbId: Int): Result<SeerrTvDetails>

    suspend fun getTvSeasonDetails(tvId: Int, seasonNumber: Int): Result<SeerrSeasonDetail>

    suspend fun getRatings(tmdbId: Int, mediaType: String): Result<SeerrRatings>

    suspend fun getRecommendations(tmdbId: Int, mediaType: MediaType): Result<List<SeerrSearchItem>>

    suspend fun getSimilar(tmdbId: Int, mediaType: MediaType): Result<List<SeerrSearchItem>>

    /**
     * Related videos (trailers) fetched straight from TMDB — the fallback used
     * for the details screen's extras when Seerr itself is not connected.
     */
    suspend fun getTmdbVideos(tmdbId: Int, mediaType: MediaType): Result<List<SeerrRelatedVideo>>

    /**
     * Reviews fetched straight from TMDB — shown on the details screen's
     * reviews section independent of whether Seerr itself is connected.
     */
    suspend fun getTmdbReviews(tmdbId: Int, mediaType: MediaType): Result<List<TmdbReview>>

    /**
     * Requests a title. [tvdbId] is TheTVDB id Seerr hands Sonarr — resolved
     * by Seerr itself unless the request dialog pins one for a manual TVDB
     * match (a show TMDB maps to no TVDB id).
     */
    suspend fun requestMedia(
        tmdbId: Int,
        mediaType: String,
        seasons: List<Int>? = null,
        serverId: Int? = null,
        profileId: Int? = null,
        rootFolder: String? = null,
        tags: List<Int>? = null,
        tvdbId: Int? = null,
    ): Result<SeerrMediaRequest>

    // ── /service/ endpoints (used by request modal) ──

    suspend fun getServiceRadarrServers(): Result<List<SeerrServiceServer>>

    suspend fun getServiceSonarrServers(): Result<List<SeerrServiceServer>>

    /**
     * One `/service/{radarr,sonarr}/{id}` detail fetch — the kind-paired
     * `getServiceRadarrDetail`/`getServiceSonarrDetail` members folded onto
     * [ArrServiceKind] (the two endpoints differ only in path, and the two
     * payloads mirror field-for-field under the [SeerrServiceDetail] sealed
     * parent). Callers narrow with `filterIsInstance` when a typed list is
     * needed (see [com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate]).
     */
    suspend fun getServiceDetail(id: Int, kind: ArrServiceKind): Result<SeerrServiceDetail>

    /**
     * The one Seerr preference store flow, warm from the moment the impl
     * singleton is materialised (the backing store shares Eagerly). The six
     * boolean lenses this used to carry — `isConnected`, `isEnabled`,
     * `isSearchEnabled`, `isRecommendationsEnabled`, `isDiscoverEnabled`,
     * `isAdmin` — folded onto it: every one was a `.map` over this flow (or
     * over [currentUser], for `isAdmin`), so consumers now derive
     * (`preferences.map { it.serverUrl.isNotBlank() }` for the old
     * `isConnected`, `.map { it.enabled }` for `isEnabled`, etc.) with the
     * same initial-value/timing semantics as before.
     */
    val preferences: StateFlow<SeerrPreferences>

    // ── Discover endpoints ──

    suspend fun getTrending(page: Int = 1): Result<List<SeerrSearchItem>>

    /**
     * One `/discover/movies` page. The release-date lower bound rides the
     * [params][SeerrDiscoverParams] bundle's `releaseDateGte` (the former
     * standalone `primaryReleaseDateGte` parameter folded in — the wire path
     * builder already treated the two as one bound via
     * `explicitGte ?: params.releaseDateGte`, so callers passing the bound
     * through [SeerrDiscoverParams] produce byte-identical requests; the
     * year-window fold's "explicit wins" precedence is unchanged, with the
     * bundle's bound simply always being the explicit one).
     */
    suspend fun getDiscoverMovies(
        page: Int = 1,
        params: com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams? = null,
    ): Result<List<SeerrSearchItem>>

    /**
     * [getDiscoverMovies]' TV twin — the bundle's `releaseDateGte` folds onto
     * the wire's `firstAirDateGte` bound (same precedence rule as there).
     */
    suspend fun getDiscoverTv(
        page: Int = 1,
        params: com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams? = null,
    ): Result<List<SeerrSearchItem>>

    suspend fun getRequests(
        take: Int = 10,
        skip: Int = 0,
        filter: String = "pending",
        sort: String = "added",
        sortDirection: String = "desc",
        requestedBy: Int? = null,
        mediaType: String? = null,
        search: String? = null,
    ): Result<SeerrRequestPage>

    suspend fun getRequest(id: Int): Result<SeerrRequestItem>

    suspend fun approveRequest(id: Int): Result<SeerrRequestItem>

    suspend fun declineRequest(id: Int): Result<SeerrRequestItem>

    suspend fun retryRequest(id: Int): Result<SeerrRequestItem>

    suspend fun deleteRequest(id: Int): Result<Unit>

    suspend fun deleteMedia(mediaId: Int, is4k: Boolean = false): Result<Unit>

    suspend fun getRequestCount(): Result<SeerrRequestCount>

    suspend fun getCurrentUser(): Result<SeerrCurrentUser>

    val currentUser: StateFlow<SeerrCurrentUser?>

    val pendingRequestCount: StateFlow<Int>

    /**
     * Starts/stops the background polling that refreshes [pendingRequestCount]
     * and [currentUser]. Consumers (e.g. RequestsViewModel) should call
     * [startPolling] when their UI is active and [stopPolling] when cleared to
     * avoid background battery drain for users who never enter the requests
     * screen.
     *
     * Calls are refcounted per starter: each [startPolling] must be paired
     * with a [stopPolling], and the shared loop stops only when the LAST
     * starter has stopped — one surface's teardown cannot cut polling out
     * from under another that is still active. An unpaired [stopPolling] is
     * a no-op. The loop also self-gates: it polls at the fast cadence only
     * while a UI collector watches [pendingRequestCount] (lifecycle-aware
     * collection), slows to an idle cadence otherwise, and skips polls
     * while the device is offline.
     */
    fun startPolling()
    fun stopPolling()
}

/**
 * The *arr service-discovery family seam of [SeerrRepository]: the
 * credential-bearing `/settings/{radarr,sonarr}` reads plus the `/service/`
 * server + detail trio the request modal rides. Clean sole consumer:
 * [ArrRepositoryImpl]'s Seerr-discovery merge (it calls only the settings
 * pair) — it injects this seam now, and that pair retired from the wide
 * interface with the migration. [SeerrRequestDelegate] still reaches the
 * `/service/` trio through the wide interface (it mixes in requestMedia and
 * the TMDB detail reads), so the trio stays on [SeerrRepository] with
 * [SeerrRepositoryImpl] satisfying both declarations (the
 * [SonarrSeriesOperations] over-the-impl pattern).
 */
interface SeerrServiceDirectory {

    suspend fun getRadarrSettings(): Result<List<SeerrRadarrSettings>>

    suspend fun getSonarrSettings(): Result<List<SeerrSonarrSettings>>

    suspend fun getServiceRadarrServers(): Result<List<SeerrServiceServer>>

    suspend fun getServiceSonarrServers(): Result<List<SeerrServiceServer>>

    /**
     * One `/service/{radarr,sonarr}/{id}` detail fetch — the kind-paired
     * `getServiceRadarrDetail`/`getServiceSonarrDetail` members folded onto
     * [ArrServiceKind] (the two endpoints differ only in path, and the two
     * payloads mirror field-for-field under the [SeerrServiceDetail] sealed
     * parent). Callers narrow with `filterIsInstance` when a typed list is
     * needed (see [com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate]).
     */
    suspend fun getServiceDetail(id: Int, kind: ArrServiceKind): Result<SeerrServiceDetail>
}

/**
 * The request-lifecycle family seam of [SeerrRepository]: the moderation
 * commands (approve/decline/retry/delete/edit plus the media remove) and the
 * shared poll loop's refcounted start/stop. The named consumer is the
 * requests feature, which today is a MIXED consumer — the same screen reads
 * the badge streams ([SeerrRepository.pendingRequestCount] /
 * [SeerrRepository.currentUser]), the request list and the TMDB enrich
 * details — so it keeps injecting [SeerrRepository], and every still-called
 * member here remains on the wide interface with [SeerrRepositoryImpl]
 * satisfying both. [editRequest] (zero callers repo-wide) retired to this
 * seam alone. [com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate]
 * / `SeerrRequestStateHolder` deliberately do NOT own these: they carry the
 * request-MODAL flow (requestMedia + service details + prefetch), not the
 * moderation commands.
 */
interface SeerrRequestLifecycle {

    suspend fun approveRequest(id: Int): Result<SeerrRequestItem>

    suspend fun declineRequest(id: Int): Result<SeerrRequestItem>

    suspend fun retryRequest(id: Int): Result<SeerrRequestItem>

    suspend fun deleteRequest(id: Int): Result<Unit>

    suspend fun deleteMedia(mediaId: Int, is4k: Boolean): Result<Unit>

    suspend fun editRequest(
        id: Int,
        mediaType: String,
        mediaId: Int,
        serverId: Int? = null,
        profileId: Int? = null,
        rootFolder: String? = null,
        tags: List<Int>? = null,
        seasons: List<Int>? = null,
        /** TV only — Sonarr's language profile. */
        languageProfileId: Int? = null,
        /** Reassigns the request to another user — only a manager may move a request. */
        userId: Int? = null,
    ): Result<SeerrRequestItem>

    /** See [SeerrRepository.startPolling] for the refcount + cadence contract. */
    fun startPolling()

    /** See [SeerrRepository.stopPolling]. */
    fun stopPolling()
}

/**
 * The auth family seam of [SeerrRepository]: the three credential-exchange
 * members the Seerr settings screen's connection probe drives. Sole
 * consumer: `SeerrSettingsViewModel` (clean — it touches nothing else on the
 * repository), migrated to this seam; the three members retired from the
 * wide interface with it. [SeerrRepository.testConnection] stays on the
 * core's connection/prefs family — nothing calls it through the repository
 * today, making it the next retirement candidate the ratchet records.
 */
interface SeerrAuthenticator {

    suspend fun loginJellyfin(username: String, password: String): Result<SeerrStatusResponse>

    suspend fun loginLocal(email: String, password: String): Result<SeerrStatusResponse>

    suspend fun testApiKeyConnection(): Result<SeerrStatusResponse>
}

/**
 * The issue family seam of [SeerrRepository]: the issue list, the report
 * command and the moderation trio (comment / reopen / resolve). It rides the
 * same single as the union — the over-the-impl pattern every Seerr family
 * uses — and stays OFF the union: the list is global and the per-title badge
 * and the Requests tab filter it client-side, so no wide-interface consumer
 * ever needed these members. No member carries a default argument (the
 * family-seam rule, kept for mockk captures) — seam-typed callers pass
 * defaults explicitly.
 */
interface SeerrIssueTracker {

    /**
     * One page of the issues list — `GET /issue`. [filter] is Seerr's
     * `all` / `open` / `resolved`; [sort] its `added` / `modified`. The list
     * is global (every title), so callers filter rows by `media` client-side.
     */
    suspend fun getIssues(take: Int, skip: Int, filter: String, sort: String): Result<SeerrIssuePage>

    /** One issue with its comments populated — `GET /issue/{id}`. */
    suspend fun getIssue(id: Int): Result<SeerrIssue>

    /**
     * Reports an issue — `POST /issue`. [mediaId] is Seerr's INTERNAL media id
     * (`/movie|tv/{tmdbId}` → `mediaInfo.id`), never the TMDB id; the season
     * and episode numbers locate an episode-level problem (0 for none).
     */
    suspend fun reportIssue(
        mediaId: Int,
        issueType: SeerrIssueType,
        problemSeason: Int,
        problemEpisode: Int,
        message: String,
    ): Result<SeerrIssue>

    /** Adds a comment — `POST /issue/{id}/comment`. */
    suspend fun commentOnIssue(id: Int, message: String): Result<Unit>

    /** Reopens (`POST /issue/{id}/open`) or resolves (`POST /issue/{id}/resolved`) an issue. */
    suspend fun setIssueStatus(id: Int, open: Boolean): Result<Unit>
}

/**
 * The request-support family seam of [SeerrRepository]: the reads that
 * surround a request without being one — the user's quota (the request
 * dialog's chip), the two request-relevant settings flags, the requester list
 * behind edit-before-approve, a collection's member movies (the batch
 * collection request) and Sonarr's candidates for a manual TVDB match. Same
 * single as the union, off the union (no wide-interface consumer calls
 * these); no default arguments (the family-seam rule).
 */
interface SeerrRequestSupport {

    /** The user's rolling-window request quota — `GET /user/{id}/quota` (both sides null for admins). */
    suspend fun getUserQuota(userId: Int): Result<SeerrQuota>

    /** `GET /settings/main`, read for its two request-relevant flags. */
    suspend fun getRequestSettings(): Result<SeerrRequestSettings>

    /** `GET /user` — the requester list behind edit-before-approve (managers only). */
    suspend fun getUsers(take: Int): Result<List<SeerrUser>>

    /** A TMDB collection with its member movies — `GET /collection/{id}`. */
    suspend fun getCollection(collectionId: Int): Result<SeerrCollectionDetails>

    /**
     * Sonarr's series candidates for a TV show — `GET /service/sonarr/lookup/{tmdbId}`,
     * the manual TVDB match list. A 404 means Seerr has no Sonarr configured.
     */
    suspend fun lookupSonarrByTmdb(tmdbId: Int): Result<List<SeerrTvdbCandidate>>
}

/**
 * The categorized-discover family seam of [SeerrRepository]: the
 * `/discover/{movies|tv}/{category}/{id}` and `/upcoming` reads behind the
 * "More from…" rows and the discover hub. Same single as the union, off the
 * union (the surface ratchet keeps these off the wide interface); no
 * default arguments (the family-seam rule).
 */
interface SeerrCategorizedDiscover {

    /**
     * Genre, studio, keyword (both kinds) and network (TV only) discovery —
     * the "More from…" rows' read.
     */
    suspend fun discoverByCategory(
        mediaType: String,
        category: SeerrDiscoverCategory,
        id: Int,
        page: Int,
    ): Result<List<SeerrSearchItem>>

    /** The upcoming leg of the discover hub (`/discover/{movies|tv}/upcoming`). */
    suspend fun getUpcomingDiscover(
        mediaType: String,
        page: Int,
    ): Result<List<SeerrSearchItem>>

    /**
     * A person's combined credits — the person feed's read (cast then crew).
     * [personId] is the TMDB person id.
     */
    suspend fun getPersonCredits(personId: Int): Result<List<SeerrPersonCredit>>

    /** [country]'s content certifications for the hub's rating filter (`/certifications/{kind}`). */
    suspend fun getCertifications(mediaType: String, country: String): Result<List<SeerrCertificationOption>>

    /** [region]'s flatrate watch providers for the hub's services filter. */
    suspend fun getWatchProviderOptions(
        mediaType: String,
        region: String,
    ): Result<List<SeerrWatchProviderOption>>

    /** The original-language option list for the hub's language filters. */
    suspend fun getDiscoverLanguages(): Result<List<SeerrLanguageOption>>

    /** TMDB keyword typeahead through Seerr (`/search/keyword`) for the hub's keyword picks. */
    suspend fun searchKeywords(query: String): Result<List<SeerrKeywordRef>>
}

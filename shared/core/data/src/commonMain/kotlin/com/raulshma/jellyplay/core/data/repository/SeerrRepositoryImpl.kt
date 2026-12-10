package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.data.cache.getOrFetchTyped
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.SessionIdentityProvider
import com.raulshma.jellyplay.core.data.session.SessionCacheRegistry
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.datastore.SeerrSecureCredentialsStore
import com.raulshma.jellyplay.core.model.FreshnessCeilings
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.TtlCache
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.*
import com.raulshma.jellyplay.core.network.api.TmdbApiClient
import com.raulshma.jellyplay.core.network.seerr.SeerrApiClient
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Cadence of the Seerr pending-request / current-user background poll while
 * a UI is actively collecting [SeerrRepositoryImpl.pendingRequestCount] —
 * the badge surfaces collect lifecycle-aware, so a collector attached is the
 * poll-loop equivalent of HomeRefresher's "app in foreground".
 */
private const val POLL_INTERVAL_MS = 60_000L

/**
 * Idle cadence for the same poll while NO collector watches the badge flow
 * (app backgrounded, or polling kept alive by a consumer with no badge on
 * screen): 15 minutes, matching HomeRefresher's background-refresh
 * discipline — the singleton keeps the shared count warm, but at 1/15th of
 * the foreground rate.
 */
private const val POLL_INTERVAL_IDLE_MS = 15 * 60_000L

/** The one failure message every session-bound member reports when Seerr is unconfigured. */
private const val NOT_CONFIGURED_MESSAGE = "Seerr not configured"

/** The interceptor-swapped base marker; see [withSeerrSession]'s bridge arm. */
private const val BRIDGE_PLACEHOLDER_BASE = "https://jellyplay.bridge.invalid"

class SeerrRepositoryImpl(
    private val seerrApiClient: SeerrApiClient,
    private val tmdbApiClient: TmdbApiClient,
    private val seerrPreferencesStore: SeerrPreferencesStore,
    private val secureCredentialsStore: SeerrSecureCredentialsStore,
    /**
     * Identity source for the detail cache's composite keys (see
     * [SessionIdentityProvider.cacheIdentity]): a bare-String key previously
     * let the previous Jellyfin user's Seerr view survive a switch for the
     * full TTL. jvmShared DI binds [HomeSession].
     */
    private val sessionIdentity: SessionIdentityProvider,
    /** Registers the detail cache for wholesale clears on identity change. */
    private val sessionCacheRegistry: SessionCacheRegistry,
    /**
     * Shared application scope for the background poll loop (the
     * `@ApplicationScope` binding — same lifetime discipline as
     * `ServerIdentityStore`; never cancelled for this singleton).
     */
    private val cacheScope: CoroutineScope,
    /**
     * Offline gate for the background poll — the SAME signal
     * `HomeRefresher`'s periodic loop consults (`isOffline` skip), resolved
     * by the jvmShared DI module from the platform OfflineModeManager
     * binding. Nullable; a null manager skips the offline gate.
     */
    private val offlineModeManager: OfflineModeManager? = null,
    /**
     * The per-feature gate seam (probe AND the user's toggle) for the bridge
     * arm below. Nullable-with-default (direct-construction tests) — without
     * it the saved-mode pref alone governs, the pre-toggle behavior.
     */
    private val featureGate: JellyPlayFeatureGate? = null,
) : SeerrRepository,
    // Family seams (the SonarrSeriesOperations over-the-impl pattern): the
    // same single carries the service-directory, request-lifecycle, auth,
    // issue, request-support and categorized-discover families alongside the
    // union — [SeerrServiceDirectory] / [SeerrRequestLifecycle] /
    // [SeerrAuthenticator] / [SeerrIssueTracker] / [SeerrRequestSupport] /
    // [SeerrCategorizedDiscover].
    SeerrServiceDirectory,
    SeerrRequestLifecycle,
    SeerrAuthenticator,
    SeerrIssueTracker,
    SeerrRequestSupport,
    SeerrCategorizedDiscover {

    // Both fields carried @Volatile on the pre-15B JVM sources; the promotion
    // keeps it via kotlin.concurrent.Volatile (common;
    // the same annotation this repo already uses in commonMain,
    // e.g. WidgetDataStore).
    @Volatile
    private var cachedCredentials: SeerrCredentials? = null
    @Volatile
    private var lastCredsHash: Int = 0

    private val _currentUser = MutableStateFlow<SeerrCurrentUser?>(null)
    override val currentUser: StateFlow<SeerrCurrentUser?> = _currentUser

    private val _pendingRequestCount = MutableStateFlow(0)
    override val pendingRequestCount: StateFlow<Int> = _pendingRequestCount

    // SeerrPreferencesStore.preferences is itself a SharingStarted.Eagerly
    // StateFlow, so .value is warm from the moment the singleton is
    // materialised — no local cache layer needed here.

    private val detailCache = TtlCache<Any>(ttlMs = FreshnessCeilings.SEERR_TTL_MS)

    init {
        sessionCacheRegistry.registerCaches("seerr", detailCache)
    }

    private suspend fun getCredentials(): SeerrCredentials? {
        val prefs = seerrPreferencesStore.preferences.value
        val apiKey = secureCredentialsStore.getApiKey()
        val cookie = secureCredentialsStore.getSessionCookie()
        val hash = 31 * prefs.serverUrl.hashCode() + apiKey.hashCode() + cookie.hashCode() + prefs.authMethod.hashCode()
        if (hash == lastCredsHash) {
            cachedCredentials?.let { return it }
        }
        if (prefs.serverUrl.isBlank()) return null
        val creds = when (prefs.authMethod) {
            SeerrAuthMethod.API_KEY -> {
                if (apiKey.isBlank()) return null
                SeerrCredentials.ApiKey(apiKey)
            }
            SeerrAuthMethod.JELLYFIN,
            SeerrAuthMethod.LOCAL -> {
                if (cookie.isBlank()) return null
                SeerrCredentials.SessionCookie(cookie)
            }
        }
        cachedCredentials = creds
        lastCredsHash = hash
        return creds
    }

    private fun serverUrl(): String? {
        val prefs = seerrPreferencesStore.preferences.value
        return prefs.serverUrl.ifBlank { null }
    }

    /**
     * The Seerr session guard: resolves the server URL and credentials once
     * and hands both to [block]; either half missing short-circuits with the
     * one canonical not-configured failure. Replaces the two-line ladder that
     * was hand-copied at every session-bound member (with drifted messages —
     * "Server URL is required" / "Authentication credentials are required" /
     * "Seerr not configured" — now a single [IllegalStateException]). Inside
     * a `getOrFetchTyped` fetch lambda the failure is returned as-is, and the
     * cache-through only stores successes, so nothing about what gets cached
     * changes.
     */
    private suspend fun <T> withSeerrSession(
        block: suspend (url: String, credentials: SeerrCredentials) -> Result<T>,
    ): Result<T> {
        // Bridge mode (ADR 0010): the plugin proxy carries its own
        // server-side session — no direct URL/credentials to resolve. The
        // base passed here is a placeholder; the OkHttp bridge interceptor
        // rewrites every URL to `{jellyfin}/jellyplay/seerr/...` and swaps
        // the auth to the Jellyfin token before the call leaves the client.
        // Gated on the ONE feature seam (probe AVAILABLE + the user's
        // `seerr-bridge` toggle): switch-off forces DIRECT mode — the saved
        // via-server pref stays put (flipping the toggle back on restores it)
        // but no call ever rides the plugin proxy while the feature is off.
        if (seerrPreferencesStore.preferences.value.useServerBridge && bridgeGateOpen()) {
            return block(BRIDGE_PLACEHOLDER_BASE, SeerrCredentials.ApiKey(apiKey = ""))
        }
        val url = serverUrl() ?: return Result.failure(IllegalStateException(NOT_CONFIGURED_MESSAGE))
        val credentials = getCredentials() ?: return Result.failure(IllegalStateException(NOT_CONFIGURED_MESSAGE))
        return block(url, credentials)
    }

    /**
     * The bridge arm's gate. Fail-CLOSED on the unwired seam
     * (direct-construction tests): the registry is the only gating mechanism
     * (ADR 0010 §6), so a missing gate must read "bridge off" — direct mode —
     * never open.
     */
    private suspend fun bridgeGateOpen(): Boolean =
        featureGate?.isAvailableNow(com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.SeerrBridge) ?: false

    override suspend fun testConnection(): Result<SeerrStatusResponse> =
        withSeerrSession { url, credentials ->
            seerrApiClient.testConnection(url, credentials)
        }

    /**
     * Shared login flow for the cookie-creating members: [login] exchanges
     * form credentials for a session cookie, which is stored before the
     * follow-up [testConnection][seerrApiClient.testConnection] check. A full
     * session guard would reject the pre-login state, so only the URL half is
     * resolved here — with the one canonical not-configured failure.
     */
    private suspend fun loginWithCookie(
        login: suspend (url: String) -> Result<String>,
    ): Result<SeerrStatusResponse> {
        val url = serverUrl() ?: return Result.failure(IllegalStateException(NOT_CONFIGURED_MESSAGE))
        login(url)
            .onSuccess { cookie ->
                secureCredentialsStore.setSessionCookie(cookie)
                cachedCredentials = SeerrCredentials.SessionCookie(cookie)
                lastCredsHash = 0
            }
            .onFailure { return Result.failure(it) }
        return seerrApiClient.testConnection(url, SeerrCredentials.SessionCookie(secureCredentialsStore.getSessionCookie()))
    }

    override suspend fun loginJellyfin(username: String, password: String): Result<SeerrStatusResponse> =
        loginWithCookie { url -> seerrApiClient.loginJellyfin(url, username, password) }

    override suspend fun loginLocal(email: String, password: String): Result<SeerrStatusResponse> =
        loginWithCookie { url -> seerrApiClient.loginLocal(url, email, password) }

    override suspend fun testApiKeyConnection(): Result<SeerrStatusResponse> {
        val url = serverUrl() ?: return Result.failure(IllegalStateException(NOT_CONFIGURED_MESSAGE))
        val apiKey = secureCredentialsStore.getApiKey()
        if (apiKey.isBlank()) return Result.failure(Exception("API key is required"))
        return seerrApiClient.testConnection(url, SeerrCredentials.ApiKey(apiKey))
    }

    override suspend fun search(query: String, page: Int): Result<List<SeerrSearchItem>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.search(url, credentials, query, page)
        }

    override suspend fun getMovieDetails(tmdbId: Int): Result<SeerrMovieDetails> =
        detailCache.getOrFetchTyped({ sessionIdentity.cacheIdentity() }, "movie_details_$tmdbId") {
            withSeerrSession { url, credentials ->
                seerrApiClient.getMovieDetails(url, credentials, tmdbId)
            }
        }

    override suspend fun getTvDetails(tmdbId: Int): Result<SeerrTvDetails> =
        detailCache.getOrFetchTyped({ sessionIdentity.cacheIdentity() }, "tv_details_$tmdbId") {
            withSeerrSession { url, credentials ->
                seerrApiClient.getTvDetails(url, credentials, tmdbId)
            }
        }

    override suspend fun getTvSeasonDetails(tvId: Int, seasonNumber: Int): Result<SeerrSeasonDetail> =
        detailCache.getOrFetchTyped({ sessionIdentity.cacheIdentity() }, "tv_season_${tvId}_$seasonNumber") {
            withSeerrSession { url, credentials ->
                seerrApiClient.getTvSeasonDetails(url, credentials, tvId, seasonNumber)
            }
        }

    override suspend fun getRatings(tmdbId: Int, mediaType: String): Result<SeerrRatings> =
        detailCache.getOrFetchTyped({ sessionIdentity.cacheIdentity() }, "ratings_${tmdbId}_$mediaType") {
            withSeerrSession { url, credentials ->
                // The kind fork reads the model's SeerrMediaKind (one
                // ignoreCase parse): the former `== "movie"` was case-sensitive,
                // so a "Movie" payload hit the tv-ratings leg — the fold's
                // declared fix.
                SeerrMediaKind.fromWire(mediaType).pick(
                    movie = { seerrApiClient.getMovieRatingsCombined(url, credentials, tmdbId) },
                    tv = { seerrApiClient.getTvRatings(url, credentials, tmdbId) },
                )
            }
        }

    /**
     * The shared body of [getRecommendations] and [getSimilar]: one cached,
     * session-guarded call whose only per-site parts are the cache-key prefix
     * and the movie/TV client calls. Non-movie/TV media types fail without
     * touching the network.
     */
    private suspend fun cachedBackfilledList(
        keyPrefix: String,
        tmdbId: Int,
        mediaType: MediaType,
        unsupportedMessage: String,
        movieCall: suspend (url: String, credentials: SeerrCredentials) -> Result<List<SeerrSearchItem>>,
        tvCall: suspend (url: String, credentials: SeerrCredentials) -> Result<List<SeerrSearchItem>>,
    ): Result<List<SeerrSearchItem>> =
        detailCache.getOrFetchTyped({ sessionIdentity.cacheIdentity() }, "${keyPrefix}_${tmdbId}_${mediaType.name}") {
            withSeerrSession { url, credentials ->
                val typeStr = if (mediaType == MediaType.MOVIE) "movie" else "tv"
                (when (mediaType) {
                    MediaType.MOVIE -> movieCall(url, credentials)
                    MediaType.SERIES -> tvCall(url, credentials)
                    else -> Result.failure(Exception(unsupportedMessage))
                }).map { items -> backfillMediaType(items, typeStr) }
            }
        }

    override suspend fun getRecommendations(tmdbId: Int, mediaType: MediaType): Result<List<SeerrSearchItem>> =
        cachedBackfilledList(
            "recommendations", tmdbId, mediaType,
            unsupportedMessage = "Unsupported media type for recommendations",
            movieCall = { url, credentials -> seerrApiClient.getMovieRecommendations(url, credentials, tmdbId) },
            tvCall = { url, credentials -> seerrApiClient.getTvRecommendations(url, credentials, tmdbId) },
        )

    override suspend fun getSimilar(tmdbId: Int, mediaType: MediaType): Result<List<SeerrSearchItem>> =
        cachedBackfilledList(
            "similar", tmdbId, mediaType,
            unsupportedMessage = "Unsupported media type for similar items",
            movieCall = { url, credentials -> seerrApiClient.getMovieSimilar(url, credentials, tmdbId) },
            tvCall = { url, credentials -> seerrApiClient.getTvSimilar(url, credentials, tmdbId) },
        )

    override suspend fun getTmdbVideos(tmdbId: Int, mediaType: MediaType): Result<List<SeerrRelatedVideo>> =
        tmdbApiClient.getVideos(tmdbId, mediaType)

    override suspend fun getTmdbReviews(tmdbId: Int, mediaType: MediaType): Result<List<TmdbReview>> =
        detailCache.getOrFetchTyped({ sessionIdentity.cacheIdentity() }, "tmdb_reviews_${tmdbId}_${mediaType.name}") {
            tmdbApiClient.getReviews(tmdbId, mediaType)
        }

    override suspend fun requestMedia(
        tmdbId: Int,
        mediaType: String,
        seasons: List<Int>?,
        serverId: Int?,
        profileId: Int?,
        rootFolder: String?,
        tags: List<Int>?,
        tvdbId: Int?,
    ): Result<SeerrMediaRequest> =
        withSeerrSession { url, credentials ->
            seerrApiClient.requestMedia(
                url, credentials, mediaType, tmdbId,
                tvdbId = tvdbId,
                seasons = seasons, serverId = serverId, profileId = profileId,
                rootFolder = rootFolder, tags = tags,
            )
        }

    override suspend fun getRadarrSettings(): Result<List<SeerrRadarrSettings>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getRadarrSettings(url, credentials)
        }

    override suspend fun getSonarrSettings(): Result<List<SeerrSonarrSettings>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getSonarrSettings(url, credentials)
        }

    override suspend fun getServiceRadarrServers(): Result<List<SeerrServiceServer>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getServiceRadarrServers(url, credentials)
        }

    override suspend fun getServiceSonarrServers(): Result<List<SeerrServiceServer>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getServiceSonarrServers(url, credentials)
        }

    override suspend fun getServiceDetail(id: Int, kind: ArrServiceKind): Result<SeerrServiceDetail> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getServiceDetail(url, credentials, id, kind)
        }

    override val preferences: StateFlow<SeerrPreferences> get() = seerrPreferencesStore.preferences

    override suspend fun getTrending(page: Int): Result<List<SeerrSearchItem>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getTrending(url, credentials, page)
        }

    override suspend fun getDiscoverMovies(
        page: Int,
        params: com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams?,
    ): Result<List<SeerrSearchItem>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getDiscoverMovies(url, credentials, page, params?.releaseDateGte, params)
                .map { items -> backfillMediaType(items, "movie") }
        }

    override suspend fun getDiscoverTv(
        page: Int,
        params: com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams?,
    ): Result<List<SeerrSearchItem>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getDiscoverTv(url, credentials, page, params?.releaseDateGte, params)
                .map { items -> backfillMediaType(items, "tv") }
        }

    override suspend fun discoverByCategory(
        mediaType: String,
        category: com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory,
        id: Int,
        page: Int,
    ): Result<List<SeerrSearchItem>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.discoverByCategory(url, credentials, mediaType, category, id, page)
                .map { items -> backfillMediaType(items, mediaType) }
        }

    override suspend fun getUpcomingDiscover(
        mediaType: String,
        page: Int,
    ): Result<List<SeerrSearchItem>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getUpcoming(url, credentials, mediaType, page)
                .map { items -> backfillMediaType(items, mediaType) }
        }

    override suspend fun getPersonCredits(personId: Int): Result<List<SeerrPersonCredit>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getPersonCombinedCredits(url, credentials, personId)
        }

    override suspend fun getCertifications(
        mediaType: String,
        country: String,
    ): Result<List<SeerrCertificationOption>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getCertifications(url, credentials, mediaType, country)
        }

    override suspend fun getWatchProviderOptions(
        mediaType: String,
        region: String,
    ): Result<List<SeerrWatchProviderOption>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getWatchProviderOptions(url, credentials, mediaType, region)
        }

    override suspend fun getDiscoverLanguages(): Result<List<SeerrLanguageOption>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getDiscoverLanguages(url, credentials)
        }

    override suspend fun searchKeywords(query: String): Result<List<SeerrKeywordRef>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.searchKeywords(url, credentials, query)
        }

    override suspend fun getRequests(
        take: Int,
        skip: Int,
        filter: String,
        sort: String,
        sortDirection: String,
        requestedBy: Int?,
        mediaType: String?,
        search: String?,
    ): Result<SeerrRequestPage> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getRequests(url, credentials, take, skip, filter, sort, sortDirection, requestedBy, mediaType, search)
        }

    override suspend fun getRequest(id: Int): Result<SeerrRequestItem> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getRequest(url, credentials, id)
        }

    override suspend fun approveRequest(id: Int): Result<SeerrRequestItem> =
        withSeerrSession { url, credentials ->
            seerrApiClient.approveRequest(url, credentials, id)
        }

    override suspend fun declineRequest(id: Int): Result<SeerrRequestItem> =
        withSeerrSession { url, credentials ->
            seerrApiClient.declineRequest(url, credentials, id)
        }

    override suspend fun retryRequest(id: Int): Result<SeerrRequestItem> =
        withSeerrSession { url, credentials ->
            seerrApiClient.retryRequest(url, credentials, id)
        }

    override suspend fun deleteRequest(id: Int): Result<Unit> =
        withSeerrSession { url, credentials ->
            seerrApiClient.deleteRequest(url, credentials, id)
        }

    override suspend fun deleteMedia(mediaId: Int, is4k: Boolean): Result<Unit> =
        withSeerrSession { url, credentials ->
            seerrApiClient.deleteMedia(url, credentials, mediaId, is4k)
        }

    override suspend fun editRequest(
        id: Int,
        mediaType: String,
        mediaId: Int,
        serverId: Int?,
        profileId: Int?,
        rootFolder: String?,
        tags: List<Int>?,
        seasons: List<Int>?,
        languageProfileId: Int?,
        userId: Int?,
    ): Result<SeerrRequestItem> =
        withSeerrSession { url, credentials ->
            seerrApiClient.editRequest(
                url, credentials, id, mediaType, mediaId, serverId, profileId, rootFolder, tags, seasons,
                languageProfileId, userId,
            )
        }

    // ── issues (SeerrIssueTracker) ───────────────────────────────────────────

    override suspend fun getIssues(take: Int, skip: Int, filter: String, sort: String): Result<SeerrIssuePage> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getIssues(url, credentials, take, skip, filter, sort)
        }

    override suspend fun getIssue(id: Int): Result<SeerrIssue> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getIssue(url, credentials, id)
        }

    override suspend fun reportIssue(
        mediaId: Int,
        issueType: SeerrIssueType,
        problemSeason: Int,
        problemEpisode: Int,
        message: String,
    ): Result<SeerrIssue> =
        withSeerrSession { url, credentials ->
            seerrApiClient.reportIssue(url, credentials, mediaId, issueType, problemSeason, problemEpisode, message)
        }

    override suspend fun commentOnIssue(id: Int, message: String): Result<Unit> =
        withSeerrSession { url, credentials ->
            seerrApiClient.commentOnIssue(url, credentials, id, message)
        }

    override suspend fun setIssueStatus(id: Int, open: Boolean): Result<Unit> =
        withSeerrSession { url, credentials ->
            seerrApiClient.setIssueStatus(url, credentials, id, open)
        }

    // ── request support (SeerrRequestSupport) ────────────────────────────────

    override suspend fun getUserQuota(userId: Int): Result<SeerrQuota> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getUserQuota(url, credentials, userId)
        }

    override suspend fun getRequestSettings(): Result<SeerrRequestSettings> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getRequestSettings(url, credentials)
        }

    override suspend fun getUsers(take: Int): Result<List<SeerrUser>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getUsers(url, credentials, take)
        }

    override suspend fun getCollection(collectionId: Int): Result<SeerrCollectionDetails> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getCollection(url, credentials, collectionId)
        }

    override suspend fun lookupSonarrByTmdb(tmdbId: Int): Result<List<SeerrTvdbCandidate>> =
        withSeerrSession { url, credentials ->
            seerrApiClient.lookupSonarrByTmdb(url, credentials, tmdbId)
        }

    override suspend fun getRequestCount(): Result<SeerrRequestCount> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getRequestCount(url, credentials)
        }.also { result ->
            // Stamp the shared badge StateFlow on success — the same
            // contract as getCurrentUser below — so ONE-SHOT callers
            // (Settings' badge refresh, RequestsViewModel's init) refresh
            // every surface watching the count, not just their own result.
            result.getOrNull()?.let { _pendingRequestCount.value = it.pending }
        }

    override suspend fun getCurrentUser(): Result<SeerrCurrentUser> =
        withSeerrSession { url, credentials ->
            seerrApiClient.getCurrentUser(url, credentials)
        }.also { result ->
            result.getOrNull()?.let { _currentUser.value = it }
        }

    private var pollingJob: kotlinx.coroutines.Job? = null

    /**
     * Pairing refcount for [startPolling]/[stopPolling]: the poll loop stops
     * only when the LAST starter has stopped. A plain var on purpose — it
     * follows [pollingJob]'s access discipline (touched only from the VM
     * init/onCleared main-dispatcher call sites, never from inside the loop).
     */
    private var pollingConsumers = 0

    /**
     * Starts the background poll that refreshes [pendingRequestCount] and
     * [currentUser]. No-op for the loop if already running. Safe to call
     * repeatedly; [stopPolling] is refcounted against these calls (see
     * [pollingConsumers]).
     *
     * Polling is intentionally NOT auto-started from `init {}` — the
     * repository is a Singleton instantiated at app start, so auto-starting
     * would wake up on a timer for users who have never configured Seerr.
     * Callers (currently [com.raulshma.jellyplay.feature.requests.RequestsViewModel])
     * start polling when their UI is entered and stop it when cleared.
     * Settings' Activity Insights badge does NOT poll — it refetches once
     * per badge activation via [getRequestCount] (which stamps
     * [pendingRequestCount]) instead of keeping this loop alive.
     *
     * The timer cadence is decoupled from the preferences collector: a `delay`
     * inside `collect {}` would serialize pref emissions and fire back-to-back
     * network calls after a burst of unrelated Seerr-pref edits, instead of
     * coalescing. The latest enabled flag is tracked reactively and the poll
     * loop runs on its own cadence gated on that flag.
     *
     * Cadence + offline gating mirror HomeRefresher's periodic-loop
     * discipline (60s foreground / 15min background / skip offline), but the
     * repository layer has no lifecycle owner — HomeRefresher is told
     * foreground/background by its VM's start/stop, which no core consumer
     * can hand us here. The foreground signal is therefore flow-driven: the
     * badge StateFlow's [MutableStateFlow.subscriptionCount]. Badge surfaces
     * collect lifecycle-aware (`collectAsStateWithLifecycle` through a
     * `WhileSubscribed` chain), so an attached collector means a UI is on
     * screen and the app is foregrounded, and backgrounding drops the
     * subscription — the exact 60s/15min switch without a new lifecycle
     * abstraction. The offline skip consults the injected
     * [OfflineModeManager] (HomeRefresher's gate) inside [doPoll].
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun startPolling() {
        pollingConsumers++
        if (pollingJob?.isActive == true) return
        pollingJob = cacheScope.launch {
            // Track the latest enabled flag without delaying the collector.
            var enabled = false
            val prefsJob = launch {
                seerrPreferencesStore.preferences
                    .map { it.enabled }
                    .distinctUntilChanged()
                    .collect { enabledValue ->
                        enabled = enabledValue
                        // Refresh immediately when Seerr is (re)enabled so the
                        // UI doesn't wait a full interval for the first poll.
                        // The distinctUntilChanged confines this to the actual
                        // enable EDGES: while enabled, ANY other
                        // pref emission (URL, apiKey, badge toggles) used to
                        // re-fire doPoll() here — 1-2 network calls per edit,
                        // against the KDoc's decouple-cadence-from-prefs
                        // intent.
                        if (enabledValue) doPoll()
                    }
            }
            try {
                while (isActive) {
                    // 60s while a UI watches the badge, 15min otherwise —
                    // re-read per tick so a collector arriving mid-delay
                    // restores the fast cadence on the next one (same
                    // per-iteration interval pick as HomeRefresher's
                    // fg/bg loop).
                    val interval =
                        if (_pendingRequestCount.subscriptionCount.value > 0) POLL_INTERVAL_MS
                        else POLL_INTERVAL_IDLE_MS
                    kotlinx.coroutines.delay(interval)
                    if (enabled) doPoll()
                }
            } finally {
                prefsJob.cancel()
            }
        }
    }

    private suspend fun doPoll() {
        // Skip while the device is offline — the same gate HomeRefresher's
        // periodic loop applies (`if (offlineModeManager.isOffline)
        // continue`), placed here rather than in the loop so the prefs
        // collector's immediate-on-enable poll is gated too. Null manager =
        // the offline gate is skipped.
        if (offlineModeManager?.isOffline == true) return
        // getRequestCount stamps _pendingRequestCount on success (its own
        // .also) — the badge StateFlow is the poll's output channel.
        getRequestCount()
        if (_currentUser.value == null) {
            getCurrentUser()
        }
    }

    /**
     * Stops the poll loop started by [startPolling] — but only once every
     * starter has stopped: the loop is shared singleton state, so one
     * surface's teardown (e.g. a ViewModel's onCleared) must not cut the
     * poll out from under surfaces still using it. A stop without a
     * matching start is a no-op (the count floors at zero).
     */
    override fun stopPolling() {
        if (pollingConsumers == 0) return
        pollingConsumers--
        if (pollingConsumers == 0) {
            pollingJob?.cancel()
            pollingJob = null
        }
    }

    /**
     * Discover/recommendations/similar rows come back from Seerr without a
     * mediaType; stamp the endpoint's own type onto the blank ones so callers
     * can route by it.
     */
    private fun backfillMediaType(items: List<SeerrSearchItem>, mediaType: String): List<SeerrSearchItem> =
        items.map { item ->
            if (item.mediaType.isBlank()) item.copy(mediaType = mediaType) else item
        }
}

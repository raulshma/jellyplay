package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.datastore.ArrPreferencesStore
import com.raulshma.jellyplay.core.model.TtlCache
import com.raulshma.jellyplay.core.model.arr.ArrAddMovieRequest
import com.raulshma.jellyplay.core.model.arr.ArrAddSeriesRequest
import com.raulshma.jellyplay.core.model.arr.ArrBlocklistItem
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrCommand
import com.raulshma.jellyplay.core.model.arr.ArrCommandName
import com.raulshma.jellyplay.core.model.arr.ArrDiscoveryError
import com.raulshma.jellyplay.core.model.arr.ArrDownloadSummary
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrMovieResolution
import com.raulshma.jellyplay.core.model.arr.ArrQueueDeleteOptions
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrRedownloadResult
import com.raulshma.jellyplay.core.model.arr.ArrRelease
import com.raulshma.jellyplay.core.model.arr.ArrReleaseHistoryStatus
import com.raulshma.jellyplay.core.model.arr.SonarrReleaseIdentity
import com.raulshma.jellyplay.core.model.arr.ArrSeriesEpisode
import com.raulshma.jellyplay.core.model.arr.ArrSeriesResolution
import com.raulshma.jellyplay.core.model.arr.ArrRedownloadStep
import com.raulshma.jellyplay.core.model.arr.ArrRedownloadStepResult
import com.raulshma.jellyplay.core.model.arr.ArrRedownloadStepStatus
import com.raulshma.jellyplay.core.data.session.JellyPlayCapabilityGate
import com.raulshma.jellyplay.core.data.session.JellyPlayCapabilityState
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.arr.ArrBridgeExternalServer
import com.raulshma.jellyplay.core.model.arr.ArrPathMapping
import com.raulshma.jellyplay.core.model.arr.ShokoCalendarEpisode
import com.raulshma.jellyplay.core.network.api.JellyPlayArrProbe
import com.raulshma.jellyplay.core.network.api.JellyPlayArrRoutes
import com.raulshma.jellyplay.core.network.arr.ArrReleaseCacheMiss
import com.raulshma.jellyplay.core.network.arr.RadarrApiClient
import com.raulshma.jellyplay.core.network.arr.SonarrApiClient
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServerOptions
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.arr.ArrTitleStatus
import com.raulshma.jellyplay.core.model.arr.ArrTitleStatusRow
import com.raulshma.jellyplay.core.model.arr.mapArrPathToJellyfinPath
import com.raulshma.jellyplay.core.concurrency.mapConcurrent
import com.raulshma.jellyplay.core.concurrency.withDeadlineMs
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrSettings
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrSettings
import com.raulshma.jellyplay.core.model.seerr.arrBaseUrl
import com.raulshma.jellyplay.core.network.api.ApiException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * Default [ArrRepository]. See the interface KDoc for the overall contract;
 * this impl owns three concerns:
 *
 * 1. **Server resolution** ([resolveServers]). Merges Seerr's
 *    `/settings/{radarr,sonarr}` auto-discovered servers with the manual
 *    override list from [ArrPreferencesStore], de-duplicating by canonical
 *    base URL so a server present in both is fetched once. Discovery reads
 *    the `/settings` endpoints (not `/service`) because only the settings
 *    endpoints return the real `apiKey` + `hostname` — the `/service/{id}`
 *    endpoint is non-sensitive and redacts credentials. This means the Seerr
 *    account must have Admin permission; a 401/403 is surfaced as
 *    [ArrDiscoveryError.NoAdminPermission]. Resolution is bounded by a
 *    [Semaphore] (4 concurrent client calls), mirroring
 *    `RequestsViewModel.enrichRequests`. Cached for
 *    [ArrRepository.SERVER_CACHE_TTL_MS] via [TtlCache].
 *
 * 2. **Queue/calendar fan-out** ([refreshQueue], [refreshCalendar]). For each
 *    resolved server the matching client is called concurrently; per-server
 *    failures are caught and swallowed so one bad instance cannot blank the
 *    feature. Results are concatenated and pushed into hot [MutableStateFlow]s.
 *
 * 3. **Per-tmdb lookup** ([getQueueForTmdb]). Triggers a queue refresh (subject
 *    to the in-memory cache) then returns the first match. Used by Requests to
 *    enrich a single row.
 *
 * All public methods are safe to call when no server is configured —
 * they degrade to empty results without throwing, so the consuming ViewModels
 * do not need their own try/catch around *arr.
 *
 * Concurrency note: the cache scope is the shared `@ApplicationScope`
 * application scope (never cancelled — this singleton lives for the process
 * lifetime); its `SupervisorJob` context keeps a failure in one fan-out
 * branch from cancelling siblings.
 *
 * Also implements [SonarrSeriesOperations] — the Manage-Series-only Sonarr
 * series-management seam split out of the aggregate interface — and
 * [ArrReleaseOperations], the release sheet's search & grab seam (the same
 * over-the-impl pattern: the members and their guard clusters live unchanged
 * below; dataSeerrArrModule binds both seams over this same single).
 */
class ArrRepositoryImpl(
    private val radarrApiClient: RadarrApiClient,
    private val sonarrApiClient: SonarrApiClient,
    private val seerrServiceDirectory: SeerrServiceDirectory,
    private val arrPreferencesStore: ArrPreferencesStore,
    private val cacheScope: CoroutineScope,
    /** The plugin bridge role; null in direct-construction tests = direct-only resolution. */
    private val pluginArrRoutes: JellyPlayArrRoutes? = null,
    /** The probe-only capability gate for `arr-bridge`/`shoko`; null = fetch attempted whenever the role is wired. */
    private val bridgeGate: JellyPlayCapabilityGate? = null,
) : ArrRepository,
    ArrCalendarUnmonitoredRefresher,
    SonarrSeriesOperations,
    ArrReleaseOperations,
    ArrPluginCatalog,
    RadarrMovieOperations,
    ArrAddOperations,
    ArrItemReleaseOperations,
    ArrTitleStatusOperations {

    /** The held `arr-bridge` verdict flow (one build per impl — the gate's stateIn contract). */
    private val arrBridgeState: StateFlow<JellyPlayCapabilityState>? =
        bridgeGate?.state(JellyPlayPluginFeatures.ArrBridge)

    /** The held `shoko` verdict flow, same one-build rule. */
    private val shokoState: StateFlow<JellyPlayCapabilityState>? =
        bridgeGate?.state(JellyPlayPluginFeatures.Shoko)

    /** Bounded concurrency for Seerr detail fan-out during server resolution. */
    private val resolveSemaphore = Semaphore(4)

    private val serverCache = TtlCache<ArrServiceSummary>(ttlMs = ArrRepository.SERVER_CACHE_TTL_MS)

    private val _queue = MutableStateFlow<List<ArrQueueItem>>(emptyList())
    override fun queue(): Flow<List<ArrQueueItem>> = _queue

    private val _blocklist = MutableStateFlow<List<ArrBlocklistItem>>(emptyList())
    override fun blocklist(): Flow<List<ArrBlocklistItem>> = _blocklist

    /**
     * Calendar cache holder. The [windowKey] encodes the `[from_to]` bounds so
     * a window change is detectable; [items] is the raw merged list. Consumers
     * read via [calendar] which filters to the requested bounds.
     */
    private data class CalendarCache(val windowKey: String, val items: List<ArrCalendarItem>)
    private val _calendar = MutableStateFlow(CalendarCache("", emptyList()))

    override fun calendar(from: LocalDate, to: LocalDate): Flow<List<ArrCalendarItem>> {
        val key = windowKey(from, to)
        return _calendar.map { cache ->
            if (cache.windowKey == key) {
                cache.items
            } else {
                cache.items.filter { matchesWindow(it, from, to) }
            }
        }
    }

    override suspend fun resolveServers(): Result<ArrServiceSummary> = withContext(cacheScope.coroutineContext) {
        serverCache.get(SERVERS_KEY)?.let { return@withContext Result.success(it) }

        val prefs = arrPreferencesStore.preferences.value
        val manualRadarr = prefs.manualServers.filter { it.kind == ArrServiceKind.RADARR }
        val manualSonarr = prefs.manualServers.filter { it.kind == ArrServiceKind.SONARR }

        // Discovery outcomes carry an error type so a 401/403 (non-admin Seerr
        // account) surfaces as a distinct UI message instead of an empty list.
        // Both discoveries are independent — run them concurrently.
        val (radarrOutcome, sonarrOutcome) = coroutineScope {
            val radarrDeferred = async { if (prefs.useSeerrDiscovery) discoverRadarrServers() else DiscoveryOutcome.success() }
            val sonarrDeferred = async { if (prefs.useSeerrDiscovery) discoverSonarrServers() else DiscoveryOutcome.success() }
            radarrDeferred.await() to sonarrDeferred.await()
        }

        // Plugin-brokered servers merge FIRST: the bridge is the
        // preferred source when the `arr-bridge` capability is open, and its
        // instances shadow direct twins of the same canonical baseUrl below.
        // Distinct direct servers (manual/discovered instances the plugin does
        // not broker) still join — the merge is a preference, not a switch.
        val bridgeServers = pluginBridgeServers()
        val bridgeRadarr = bridgeServers.filter { it.kind == ArrServiceKind.RADARR }
        val bridgeSonarr = bridgeServers.filter { it.kind == ArrServiceKind.SONARR }

        // De-dup by canonical baseUrl in merge order: bridge instances win
        // their twins, then manual overrides win over discovered ones.
        val radarr = dedupByBaseUrl(bridgeRadarr + manualRadarr + radarrOutcome.servers)
        val sonarr = dedupByBaseUrl(bridgeSonarr + manualSonarr + sonarrOutcome.servers)
        val summary = ArrServiceSummary(
            radarrServers = radarr,
            sonarrServers = sonarr,
            discoveryError = primaryDiscoveryError(radarrOutcome, sonarrOutcome),
        )
        serverCache.put(SERVERS_KEY, summary)
        Result.success(summary)
    }

    override fun invalidateServers() {
        serverCache.remove(SERVERS_KEY)
    }

    /**
     * The bridge gate verdict for one held flow: arms the probe once while
     * UNKNOWN and awaits the landing verdict (bounded — a wedged probe reads
     * as closed and the direct merge below proceeds). No gate wired (tests)
     * reads as open so a wired role still fetches.
     */
    private suspend fun bridgeOpen(state: StateFlow<JellyPlayCapabilityState>?): Boolean {
        if (bridgeGate == null) return true
        bridgeGate.arm()
        if (state?.value == JellyPlayCapabilityState.Available) return true
        return withDeadlineMs(BRIDGE_GATE_TIMEOUT_MS) {
            state?.first { it != JellyPlayCapabilityState.Unknown }
        } == JellyPlayCapabilityState.Available
    }

    /**
     * The bridge gate every plugin-brokered face shares: no wired routes or
     * a closed [state] verdict short-circuits to [fallback] (called with
     * "arr bridge not wired" / "arr bridge unavailable" respectively — the
     * empty-success faces ignore the reason, [probeBridgeServer] maps it to
     * its failure message); an open gate runs [block] over the routes.
     */
    private suspend fun <T> withBridge(
        state: StateFlow<JellyPlayCapabilityState>?,
        fallback: (String) -> Result<T>,
        block: suspend (JellyPlayArrRoutes) -> Result<T>,
    ): Result<T> {
        val routes = pluginArrRoutes ?: return fallback("arr bridge not wired")
        if (!bridgeOpen(state)) return fallback("arr bridge unavailable")
        return block(routes)
    }

    /** The plugin-brokered Sonarr/Radarr configs when the bridge is open; empty (direct fallback) otherwise or on any fetch failure. */
    private suspend fun pluginBridgeServers(): List<ArrServerConfig> =
        withBridge(arrBridgeState, fallback = { Result.success(emptyList()) }) { routes ->
            routes.getPluginArrServers()
        }.getOrDefault(emptyList())

    // ── ArrPluginCatalog (the bridge's key-free faces) ─────────────────────

    override suspend fun pathMappings(): Result<List<ArrPathMapping>> =
        withBridge(arrBridgeState, fallback = { Result.success(emptyList()) }) { routes ->
            routes.getArrPathMappings()
        }

    override suspend fun bazarrServers(): Result<List<ArrBridgeExternalServer>> =
        withBridge(arrBridgeState, fallback = { Result.success(emptyList()) }) { routes ->
            routes.getPluginExternalServers().map { all -> all.filter { it.kind == "bazarr" } }
        }

    override suspend fun shokoServers(): Result<List<ArrBridgeExternalServer>> =
        withBridge(shokoState, fallback = { Result.success(emptyList()) }) { routes ->
            routes.getPluginExternalServers().map { all -> all.filter { it.kind == "shoko" } }
        }

    override suspend fun shokoEpisodes(
        pluginServerId: String,
        from: LocalDate,
        to: LocalDate,
    ): Result<List<ShokoCalendarEpisode>> =
        withBridge(shokoState, fallback = { Result.success(emptyList()) }) { routes ->
            routes.getShokoEpisodes(pluginServerId, from.toString(), to.toString())
        }

    override suspend fun probeBridgeServer(pluginServerId: String): Result<JellyPlayArrProbe> =
        withBridge(
            arrBridgeState,
            fallback = { reason -> Result.failure(IllegalStateException(reason)) },
        ) { routes ->
            routes.probeArrServer(pluginServerId)
        }

    /**
     * The all-servers fan-out the hot feeds share: resolve once, then fetch
     * every Radarr+Sonarr server concurrently under [resolveSemaphore],
     * flattening in server order. An empty summary yields [emptyList] —
     * callers still own their flow write + success return, so the empty arm
     * lands identically per feed. Per-server failure policy stays in
     * [fetch] (the refresh sites degrade a failed fetch to empty via
     * `getOrElse`).
     */
    private suspend fun <T> fanOutAllServers(
        fetch: suspend (ArrServiceClient, ArrServerConfig) -> List<T>,
    ): List<T> {
        val summary = resolveServers().getOrDefault(ArrServiceSummary())
        if (summary.isEmpty) return emptyList()
        return resolveSemaphore.mapConcurrent(summary.radarrServers + summary.sonarrServers) { srv ->
            fetch(clientFor(srv), srv)
        }.flatten()
    }

    override suspend fun refreshQueue(): Result<Unit> = withContext(cacheScope.coroutineContext) {
        _queue.value = fanOutAllServers { client, srv ->
            client.getQueue()
                .getOrElse { emptyList() }
                .map { it.tagged(srv.id, srv.kind) }
        }
        Result.success(Unit)
    }

    override suspend fun refreshCalendar(from: LocalDate, to: LocalDate): Result<Unit> =
        refreshCalendar(from, to, includeUnmonitored = false)

    override suspend fun refreshCalendar(
        from: LocalDate,
        to: LocalDate,
        includeUnmonitored: Boolean,
    ): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            val key = windowKey(from, to)
            // LocalDate.toString() == ISO-8601 yyyy-MM-dd == the old
            // DateTimeFormatter.ISO_LOCAL_DATE output (byte-identical query
            // params to the Radarr/Sonarr `/api/v3/calendar` endpoints).
            val startStr = from.toString()
            val endStr = to.toString()
            val combined = fanOutAllServers { client, _ ->
                val result = if (includeUnmonitored) {
                    client.getCalendar(startStr, endStr, unmonitored = true)
                } else {
                    client.getCalendar(startStr, endStr)
                }
                result.getOrElse { emptyList() }
            }
            // Two *arr instances tracking the same title (or one instance
            // reachable under two canonical base URLs) yield byte-identical
            // rows; without this the merged list carries them twice and the
            // Upcoming calendar crashes on duplicate LazyColumn keys. The
            // identity is ArrCalendarItem.rowKey — the same tuple the list
            // keys on.
            .distinctBy { it.rowKey() }
            _calendar.value = CalendarCache(key, combined)
            Result.success(Unit)
        }

    override suspend fun getQueueForTmdb(tmdbId: Int): ArrQueueItem? {
        // Refresh if the in-memory queue is empty; otherwise the existing
        // (possibly stale by ≤ poll interval) snapshot is fine for an
        // individual row lookup.
        if (_queue.value.isEmpty()) {
            refreshQueue()
        }
        return _queue.value.firstOrNull { it.tmdbId == tmdbId }
    }

    override suspend fun getDownloadSummaryForTmdb(tmdbId: Int): ArrDownloadSummary? {
        val item = getQueueForTmdb(tmdbId) ?: return null
        return ArrDownloadSummary(
            status = item.status,
            percent = item.percent,
            sizeLeft = item.sizeLeft,
            timeLeft = item.timeLeft,
        )
    }

    override suspend fun refreshBlocklist(): Result<Unit> = withContext(cacheScope.coroutineContext) {
        _blocklist.value = fanOutAllServers { client, srv ->
            client.getBlocklist()
                .getOrElse { emptyList() }
                .map { it.tagged(srv.id, srv.kind) }
        }
        Result.success(Unit)
    }

    override suspend fun testServer(server: ArrServerConfig): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            clientFor(server).testConnection()
        }

    // ── Management actions ─────────────────────────────────────────────────

    override suspend fun deleteQueueItem(item: ArrQueueItem, options: ArrQueueDeleteOptions): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            withServer(item.serverId, item.serverKind, refresh = { refreshQueue() }) { client ->
                client.deleteQueueItem(item.queueId, options)
            }
        }

    override suspend fun deleteQueueItems(items: List<ArrQueueItem>, options: ArrQueueDeleteOptions): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            if (items.isEmpty()) return@withContext Result.success(Unit)
            val summary = resolveServers().getOrDefault(ArrServiceSummary())
            // Group by (serverId, kind) so each server gets one bulk call.
            val byServer = items.groupBy { it.serverId to it.serverKind }
            val results = coroutineScope {
                byServer.map { (key, group) ->
                    val (serverId, kind) = key
                    val server = (if (kind == ArrServiceKind.RADARR) summary.radarrServers else summary.sonarrServers)
                        .firstOrNull { it.id == serverId }
                    async {
                        if (server == null) return@async Result.failure<Unit>(noServerException())
                        val ids = group.map { it.queueId }
                        clientFor(server).deleteQueueItems(ids, options)
                    }
                }.awaitAll()
            }
            if (results.any { it.isFailure }) {
                // Report the first failure but still refresh so successful deletes show.
                refreshQueue()
                results.first { it.isFailure }
            } else {
                refreshQueue()
                Result.success(Unit)
            }
        }

    /**
     * The deep single-row delete the two queue screens share — see the
     * interface KDoc for the invariant. The delete leg IS the
     * [deleteQueueItem] choreography (owning-server routing + hot-feed
     * refresh via the [withServer] seam); the replacement search rides only
     * a successful delete and its own result is folded away (both call sites
     * treated a failed follow-up search as silent, so the folded shape is
     * behavior-identical to the two hand-copied ViewModel bodies).
     */
    override suspend fun deleteQueueRow(item: ArrQueueItem, blocklist: Boolean, searchAgain: Boolean): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            val deleted = withServer(item.serverId, item.serverKind, refresh = { refreshQueue() }) { client ->
                client.deleteQueueItem(
                    item.queueId,
                    ArrQueueDeleteOptions(
                        removeFromClient = true,
                        blocklist = blocklist,
                        skipRedownload = !searchAgain,
                    ),
                )
            }
            val tmdb = item.tmdbId
            if (deleted.isSuccess && searchAgain && tmdb != null) {
                searchForTmdb(tmdb, item.serverKind)
            }
            deleted
        }

    override suspend fun grabQueueItem(item: ArrQueueItem): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            val server = findServer(item.serverId, item.serverKind) ?: return@withContext noServer()
            clientFor(server).grabQueueItem(item.queueId)
        }

    override suspend fun importQueueItem(item: ArrQueueItem): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            val server = findServer(item.serverId, item.serverKind) ?: return@withContext noServer()
            // Import drives the manualimport flow keyed off the download-client
            // guid, not the queue row id. Rows without one (rare; legacy/
            // untracked) cannot be force-imported via this path.
            val downloadId = item.downloadId
                ?: return@withContext Result.failure(
                    ApiException.fromHttp(404, "Download id missing — cannot trigger manual import.")
                )
            clientFor(server).importQueueItem(downloadId)
        }

    override suspend fun deleteBlocklistItem(item: ArrBlocklistItem): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            withServer(item.serverId, item.serverKind, refresh = { refreshBlocklist() }) { client ->
                client.deleteBlocklistItem(item.id)
            }
        }

    override suspend fun searchForTmdb(tmdbId: Int, kind: ArrServiceKind): Result<List<ArrCommand>> =
        withContext(cacheScope.coroutineContext) {
            val summary = resolveServers().getOrDefault(ArrServiceSummary())
            if (summary.isEmpty) return@withContext Result.success(emptyList())
            val command = when (kind) {
                ArrServiceKind.RADARR -> ArrCommandName.SEARCH_MOVIE
                ArrServiceKind.SONARR -> ArrCommandName.SEARCH_SERIES
            }
            coroutineScope {
                val servers = if (kind == ArrServiceKind.RADARR) summary.radarrServers else summary.sonarrServers
                servers.map { srv ->
                    async {
                        val client = clientFor(srv)
                        if (kind == ArrServiceKind.RADARR) {
                            // Radarr's MoviesSearch keys off the internal movie id, not the tmdbId.
                            // Resolve tmdbId → Radarr movie id first; if the movie isn't tracked
                            // (lookup returns null), fall back to a global MissingMoviesSearch
                            // rather than silently no-op'ing.
                            val movieId = radarrApiClient.findMovieIdByTmdb(srv, tmdbId)
                                .getOrNull()
                            if (movieId != null) {
                                client.postCommand(command, movieIds = listOf(movieId))
                            } else {
                                client.postCommand(ArrCommandName.MISSING_SEARCH)
                            }
                        } else {
                            // Sonarr identifies by internal seriesId, not tmdbId; passing tmdbId
                            // as seriesId is wrong. Fall back to a global MissingEpisodeSearch
                            // which the user can trigger; a tmdb→seriesId lookup would need the
                            // /series lookup endpoint (future enhancement).
                            client.postCommand(ArrCommandName.MISSING_EPISODES)
                        }.getOrNull()
                    }
                }.awaitAll().filterNotNull()
            }.let { Result.success(it) }
    }

    override suspend fun redownloadMedia(
        tmdbId: Int,
        kind: ArrServiceKind,
        tvdbId: Int?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): Result<ArrRedownloadResult> = withContext(cacheScope.coroutineContext) {
        val summary = resolveServers().getOrDefault(ArrServiceSummary())
        val servers = if (kind == ArrServiceKind.RADARR) summary.radarrServers else summary.sonarrServers
        if (servers.isEmpty()) {
            // No relevant server configured — can't do anything. Report as a
            // DELETE_FILE failure so the UI shows an actionable message.
            return@withContext Result.success(
                ArrRedownloadResult(
                    steps = listOf(
                        ArrRedownloadStepResult(
                            ArrRedownloadStep.DELETE_FILE,
                            ArrRedownloadStepStatus.FAILED,
                            "No ${if (kind == ArrServiceKind.RADARR) "Radarr" else "Sonarr"} server configured.",
                        ),
                    ),
                    isComplete = false,
                ),
            )
        }

        // Fan out across servers. The first server whose DELETE_FILE step
        // succeeds (or is skipped because there's no file) wins; its full step
        // list becomes the result. A DELETE_FILE failure on one server falls
        // through to the next; only when ALL fail do we report the failure.
        val perServer = servers.map { srv ->
            async {
                redownloadLadder(
                    clientFor(srv),
                    kind,
                    ArrRedownloadRef(tmdbId, tvdbId, seasonNumber, episodeNumber),
                )
            }
        }.awaitAll()

        // Pick the first result that got past the DELETE_FILE gate (i.e. its
        // DELETE step is not FAILED). If none did, return the first failure.
        val winner = perServer.firstOrNull { result ->
            result.steps.firstOrNull { it.step == ArrRedownloadStep.DELETE_FILE }
                ?.status != ArrRedownloadStepStatus.FAILED
        } ?: perServer.first()
        Result.success(winner)
    }

    // ── Release search & grab (the ArrReleaseOperations seam) ─────────────
    // The release sheet's exclusive family, keyed by the queue row it was
    // opened from. Every member routes through the same findServer dispatch
    // as the management actions above, resolves the *arr-internal ids on
    // demand when the row predates them, and fails with the shared no-server
    // / actionable-message 404s rather than throwing.

    override suspend fun searchReleases(item: ArrQueueItem): Result<List<ArrRelease>> =
        withContext(cacheScope.coroutineContext) {
            val server = findServer(item.serverId, item.serverKind)
                ?: return@withContext Result.failure(noServerException())
            val tagged: Result<List<ArrRelease>> = when (item.serverKind) {
                ArrServiceKind.RADARR -> {
                    val movieId = resolveRadarrMovieId(server, item)
                        ?: return@withContext Result.failure(
                            ApiException.fromHttp(
                                404,
                                "Cannot resolve this movie's Radarr id — refresh the queue and try again.",
                            ),
                        )
                    radarrApiClient.searchReleases(server, movieId)
                }
                ArrServiceKind.SONARR -> {
                    // Sonarr's /release keys off the episode id (the season
                    // pair needs a season number the queue row does not carry).
                    // A fresh row always has one (includeEpisode=true); a
                    // stale one without it can only be fixed by a refresh.
                    val episodeId = item.arrEpisodeId
                        ?: return@withContext Result.failure(
                            ApiException.fromHttp(
                                404,
                                "This row predates the internal episode ids — refresh the queue and try again.",
                            ),
                        )
                    sonarrApiClient.searchReleases(server, episodeId = episodeId)
                }
            }
            tagged
                .map { rows -> rows.map { it.tagged(server.id, server.kind) } }
                .foldReleaseCacheMiss()
        }

    override suspend fun grabRelease(item: ArrQueueItem, release: ArrRelease, override: Boolean): Result<Unit> =
        withContext(cacheScope.coroutineContext) {
            val server = findServer(item.serverId, item.serverKind)
                ?: return@withContext Result.failure(noServerException())
            val result = when (item.serverKind) {
                ArrServiceKind.RADARR -> {
                    // The override arm requires Radarr's movie id (its identity
                    // field); resolve it on demand when the row predates the id.
                    val movieId = if (override) {
                        resolveRadarrMovieId(server, item)
                            ?: return@withContext Result.failure(
                                ApiException.fromHttp(
                                    404,
                                    "Cannot resolve this movie's Radarr id for an override grab — refresh the queue and try again.",
                                ),
                            )
                    } else {
                        item.arrMovieId
                    }
                    radarrApiClient.grabRelease(server, release, movieId = movieId, shouldOverride = override)
                        .foldReleaseCacheMiss()
                }
                ArrServiceKind.SONARR -> {
                    // The override arm requires Sonarr's series id; resolve it
                    // on demand via the tvdbId (the resolveSonarrSeriesForSeries
                    // probe the Manage-Series seam uses).
                    val seriesId = if (override) {
                        item.arrSeriesId
                            ?: item.tvdbId?.let { tvdb -> resolveSonarrSeriesForSeries(tvdb)?.seriesId }
                            ?: return@withContext Result.failure(
                                ApiException.fromHttp(
                                    404,
                                    "Cannot resolve this series' Sonarr id for an override grab — refresh the queue and try again.",
                                ),
                            )
                    } else {
                        item.arrSeriesId
                    }
                    sonarrApiClient.grabRelease(
                        server, release,
                        identity = SonarrReleaseIdentity(
                            seriesId = seriesId,
                            episodeIds = listOfNotNull(item.arrEpisodeId),
                            episodeId = item.arrEpisodeId,
                        ),
                        shouldOverride = override,
                    ).foldReleaseCacheMiss()
                }
            }
            // The grab just mutated the download queue — refresh the hot feed
            // (the same fetch-then-notify ordering withServer applies to the
            // single-item management deletes) so the new row appears.
            if (result.isSuccess) refreshQueue()
            result
        }

    /**
     * Radarr's /release keys off the internal movie id. The row's own id
     * wins; older snapshots fall back to the tmdbId lookup (same
     * translate-first rule as searchForTmdb's MoviesSearch arm). Null when
     * neither resolves — the callers fail with their own actionable 404
     * (the grab arm's message adds the override context).
     */
    private suspend fun resolveRadarrMovieId(server: ArrServerConfig, item: ArrQueueItem): Int? =
        item.arrMovieId
            ?: item.tmdbId?.let { tmdb -> radarrApiClient.findMovieIdByTmdb(server, tmdb).getOrNull() }

    /**
     * The wire-level cache-miss marker folds into the seam's typed failure —
     * the features branch on [ArrReleaseCacheUnavailable] and never import
     * the network type. Shared by the queue-keyed and media-keyed searches
     * AND the grab arms (the decision cache can expire between the search
     * that listed the rows and the grab that consumes one).
     */
    private fun <T> Result<T>.foldReleaseCacheMiss(): Result<T> =
        recoverCatching { e ->
            val miss = e as? ArrReleaseCacheMiss ?: throw e
            throw ArrReleaseCacheUnavailable(miss.serviceName, miss)
        }

    override suspend fun releaseHistoryStatuses(item: ArrQueueItem): Result<Map<String, ArrReleaseHistoryStatus>> =
        withContext(cacheScope.coroutineContext) {
            val server = findServer(item.serverId, item.serverKind)
                ?: return@withContext Result.failure(noServerException())
            historyStatusesOn(server, item.serverKind)
        }

    /**
     * The grabbed/failed guid fold over one server's `/history` — shared by
     * the queue-keyed sheet and the media-keyed item-menu sheet.
     */
    private suspend fun historyStatusesOn(
        server: ArrServerConfig,
        kind: ArrServiceKind,
    ): Result<Map<String, ArrReleaseHistoryStatus>> {
        val history = when (kind) {
            ArrServiceKind.RADARR -> radarrApiClient.getHistory(server)
            ArrServiceKind.SONARR -> sonarrApiClient.getHistory(server)
        }
        return history.map { rows ->
            // The grabbed (eventType 1) and download-failed (eventType 3)
            // rows both carry the release guid in their `data` map — the
            // wire eventType is a numeric enum, decoded to its string form
            // by the lenient JSON. FAILED outranks GRABBED regardless of
            // history order (a grabbed-then-failed release reads failed).
            val merged = mutableMapOf<String, ArrReleaseHistoryStatus>()
            rows.forEach { row ->
                val guid = row.data["guid"] ?: return@forEach
                val status = when (row.eventType.trim()) {
                    HISTORY_EVENT_GRABBED -> ArrReleaseHistoryStatus.GRABBED
                    HISTORY_EVENT_FAILED -> ArrReleaseHistoryStatus.FAILED
                    else -> return@forEach
                }
                merged[guid] = if (status == ArrReleaseHistoryStatus.FAILED ||
                    merged[guid] == ArrReleaseHistoryStatus.FAILED
                ) {
                    ArrReleaseHistoryStatus.FAILED
                } else {
                    ArrReleaseHistoryStatus.GRABBED
                }
            }
            merged
        }
    }

    // ── Radarr movie management (the RadarrMovieOperations seam) ─────────
    // The Manage-Movie screen's family — the SonarrSeriesOperations mirror
    // for movies, keyed by tmdb id and guarded by the same resolve-once seam.

    /** Private carrier for a resolved Radarr movie + its owning server connection. */
    private data class ResolvedRadarrMovie(
        val server: ArrServerConfig,
        val movie: ArrMovieResolution,
    )

    private suspend fun resolveRadarrMovieForTmdb(tmdbId: Int): ResolvedRadarrMovie? {
        val summary = resolveServers().getOrDefault(ArrServiceSummary())
        for (srv in summary.radarrServers) {
            val movie = radarrApiClient.getMovieFullInfo(srv, tmdbId).getOrNull()
            if (movie != null) return ResolvedRadarrMovie(srv, movie)
        }
        return null
    }

    private suspend fun <T> withResolvedRadarrMovie(
        tmdbId: Int,
        action: suspend (ResolvedRadarrMovie) -> Result<T>,
    ): Result<T> = withContext(cacheScope.coroutineContext) {
        val target = resolveRadarrMovieForTmdb(tmdbId)
            ?: return@withContext Result.failure(noServerException())
        action(target)
    }

    override suspend fun resolveRadarrMovie(tmdbId: Int): Result<ArrMovieResolution> =
        withResolvedRadarrMovie(tmdbId) { target -> Result.success(target.movie) }

    override suspend fun updateRadarrMovie(
        tmdbId: Int,
        monitored: Boolean?,
        qualityProfileId: Int?,
        minimumAvailability: ArrMinimumAvailability?,
    ): Result<ArrMovieResolution> = withResolvedRadarrMovie(tmdbId) { target ->
        radarrApiClient.updateMovie(
            target.server, target.movie.movieId,
            monitored = monitored,
            qualityProfileId = qualityProfileId,
            minimumAvailability = minimumAvailability,
        )
    }

    override suspend fun refreshRadarrMovie(tmdbId: Int): Result<Unit> =
        withResolvedRadarrMovie(tmdbId) { target ->
            radarrApiClient.postCommand(
                target.server, ArrCommandName.REFRESH_MOVIE, movieIds = listOf(target.movie.movieId),
            ).map { }
        }

    override suspend fun rescanRadarrMovie(tmdbId: Int): Result<Unit> =
        withResolvedRadarrMovie(tmdbId) { target ->
            radarrApiClient.postCommand(
                target.server, ArrCommandName.RESCAN_MOVIE, movieIds = listOf(target.movie.movieId),
            ).map { }
        }

    override suspend fun searchRadarrMovie(tmdbId: Int): Result<Unit> =
        withResolvedRadarrMovie(tmdbId) { target ->
            radarrApiClient.postCommand(
                target.server, ArrCommandName.SEARCH_MOVIE, movieIds = listOf(target.movie.movieId),
            ).map { }
        }

    // ── Add to *arr (the ArrAddOperations seam) ───────────────────────────

    override suspend fun serverOptions(
        kind: ArrServiceKind,
        serverId: String?,
    ): Result<List<ArrServerOptions>> = withContext(cacheScope.coroutineContext) {
        val summary = resolveServers().getOrDefault(ArrServiceSummary())
        val pool = (if (kind == ArrServiceKind.RADARR) summary.radarrServers else summary.sonarrServers)
            .filter { serverId == null || it.id == serverId }
        val options = resolveSemaphore.mapConcurrent(pool) { srv ->
            val folders = if (kind == ArrServiceKind.RADARR) {
                radarrApiClient.getRootFolders(srv)
            } else {
                sonarrApiClient.getRootFolders(srv)
            }.getOrDefault(emptyList())
            val profiles = if (kind == ArrServiceKind.RADARR) {
                radarrApiClient.getQualityProfiles(srv)
            } else {
                sonarrApiClient.getQualityProfiles(srv)
            }.getOrDefault(emptyList())
            ArrServerOptions(
                serverId = srv.id,
                serverName = srv.name,
                kind = srv.kind,
                rootFolders = folders,
                qualityProfiles = profiles,
            )
        }
        Result.success(options)
    }

    override suspend fun addMovie(request: ArrAddMovieRequest): Result<ArrMovieResolution> =
        withContext(cacheScope.coroutineContext) {
            val summary = resolveServers().getOrDefault(ArrServiceSummary())
            val server = request.serverId?.let { id -> summary.radarrServers.firstOrNull { it.id == id } }
                ?: summary.radarrServers.firstOrNull()
                ?: return@withContext Result.failure(
                    ApiException.fromHttp(404, "No Radarr server configured."),
                )
            radarrApiClient.addMovie(server, request)
        }

    override suspend fun addSeries(request: ArrAddSeriesRequest): Result<ArrSeriesResolution> =
        withContext(cacheScope.coroutineContext) {
            val summary = resolveServers().getOrDefault(ArrServiceSummary())
            val server = request.serverId?.let { id -> summary.sonarrServers.firstOrNull { it.id == id } }
                ?: summary.sonarrServers.firstOrNull()
                ?: return@withContext Result.failure(
                    ApiException.fromHttp(404, "No Sonarr server configured."),
                )
            sonarrApiClient.addSeries(server, request).map { info ->
                ArrSeriesResolution(
                    serverId = server.id,
                    seriesId = info.id,
                    title = info.title,
                    monitored = info.monitored,
                    path = info.path,
                )
            }
        }

    // ── Media-keyed release search (the ArrItemReleaseOperations seam) ────
    // The item-menu twin of the queue-keyed family above: resolution starts
    // from the title's provider ids instead of a queue row, and the failures
    // name the not-tracked state the menu user can act on (add it first).

    override suspend fun searchReleasesForMovie(tmdbId: Int): Result<List<ArrRelease>> =
        withContext(cacheScope.coroutineContext) {
            val target = resolveRadarrMovieForTmdb(tmdbId)
                ?: return@withContext Result.failure(
                    ApiException.fromHttp(404, "This movie isn't tracked in Radarr yet — add it first."),
                )
            radarrApiClient.searchReleases(target.server, target.movie.movieId)
                .map { rows -> rows.map { it.tagged(target.server.id, target.server.kind) } }
                .foldReleaseCacheMiss()
        }

    override suspend fun searchReleasesForEpisode(
        tvdbId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
    ): Result<List<ArrRelease>> = withContext(cacheScope.coroutineContext) {
        val target = resolveSonarrSeriesForSeries(tvdbId)
            ?: return@withContext Result.failure(
                ApiException.fromHttp(404, "This series isn't tracked in Sonarr yet — add it first."),
            )
        val episode = sonarrApiClient.getEpisodeInfo(target.server, target.seriesId, seasonNumber, episodeNumber)
            .getOrNull()
            ?: return@withContext Result.failure(
                ApiException.fromHttp(404, "Sonarr has no S${seasonNumber}E${episodeNumber} for this series."),
            )
        sonarrApiClient.searchReleases(target.server, episodeId = episode.id)
            .map { rows -> rows.map { it.tagged(target.server.id, target.server.kind) } }
            .foldReleaseCacheMiss()
    }

    override suspend fun searchReleasesForSeason(tvdbId: Int, seasonNumber: Int): Result<List<ArrRelease>> =
        withContext(cacheScope.coroutineContext) {
            val target = resolveSonarrSeriesForSeries(tvdbId)
                ?: return@withContext Result.failure(
                    ApiException.fromHttp(404, "This series isn't tracked in Sonarr yet — add it first."),
                )
            sonarrApiClient.searchReleases(target.server, seriesId = target.seriesId, seasonNumber = seasonNumber)
                .map { rows -> rows.map { it.tagged(target.server.id, target.server.kind) } }
                .foldReleaseCacheMiss()
        }

    override suspend fun grabReleaseForMovie(
        tmdbId: Int,
        release: ArrRelease,
        override: Boolean,
    ): Result<Unit> = withContext(cacheScope.coroutineContext) {
        val target = resolveRadarrMovieForTmdb(tmdbId)
            ?: return@withContext Result.failure(
                ApiException.fromHttp(404, "This movie isn't tracked in Radarr yet — add it first."),
            )
        val result = radarrApiClient.grabRelease(
            target.server, release,
            movieId = target.movie.movieId,
            shouldOverride = override,
        ).foldReleaseCacheMiss()
        if (result.isSuccess) refreshQueue()
        result
    }

    override suspend fun grabReleaseForEpisode(
        tvdbId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        release: ArrRelease,
        override: Boolean,
    ): Result<Unit> = withContext(cacheScope.coroutineContext) {
        val target = resolveSonarrSeriesForSeries(tvdbId)
            ?: return@withContext Result.failure(
                ApiException.fromHttp(404, "This series isn't tracked in Sonarr yet — add it first."),
            )
        val episode = sonarrApiClient.getEpisodeInfo(target.server, target.seriesId, seasonNumber, episodeNumber)
            .getOrNull()
            ?: return@withContext Result.failure(
                ApiException.fromHttp(404, "Sonarr has no S${seasonNumber}E${episodeNumber} for this series."),
            )
        val result = sonarrApiClient.grabRelease(
            target.server, release,
            identity = SonarrReleaseIdentity(
                seriesId = target.seriesId,
                episodeIds = listOf(episode.id),
                episodeId = episode.id,
            ),
            shouldOverride = override,
        ).foldReleaseCacheMiss()
        if (result.isSuccess) refreshQueue()
        result
    }

    override suspend fun grabReleaseForSeason(
        tvdbId: Int,
        seasonNumber: Int,
        release: ArrRelease,
        override: Boolean,
    ): Result<Unit> = withContext(cacheScope.coroutineContext) {
        val target = resolveSonarrSeriesForSeries(tvdbId)
            ?: return@withContext Result.failure(
                ApiException.fromHttp(404, "This series isn't tracked in Sonarr yet — add it first."),
            )
        // The override arm keys off the pack's episode identities; resolve
        // the release's episode numbers to Sonarr ids (one read, override only).
        val episodeIds = if (override) {
            sonarrApiClient.getEpisodesForSeries(target.server, target.seriesId)
                .getOrDefault(emptyList())
                .filter { it.seasonNumber == seasonNumber && release.episodeNumbers.contains(it.episodeNumber) }
                .map { it.id }
        } else {
            emptyList()
        }
        val result = sonarrApiClient.grabRelease(
            target.server, release,
            identity = SonarrReleaseIdentity(
                seriesId = if (override) target.seriesId else null,
                episodeIds = episodeIds,
            ),
            shouldOverride = override,
        ).foldReleaseCacheMiss()
        if (result.isSuccess) refreshQueue()
        result
    }

    override suspend fun releaseHistoryStatusesForMovie(
        tmdbId: Int,
    ): Result<Map<String, ArrReleaseHistoryStatus>> = withContext(cacheScope.coroutineContext) {
        val target = resolveRadarrMovieForTmdb(tmdbId)
            ?: return@withContext Result.failure(noServerException())
        historyStatusesOn(target.server, ArrServiceKind.RADARR)
    }

    override suspend fun releaseHistoryStatusesForSeries(
        tvdbId: Int,
    ): Result<Map<String, ArrReleaseHistoryStatus>> = withContext(cacheScope.coroutineContext) {
        val target = resolveSonarrSeriesForSeries(tvdbId)
            ?: return@withContext Result.failure(noServerException())
        historyStatusesOn(target.server, ArrServiceKind.SONARR)
    }

    // ── Title status (the ArrTitleStatusOperations seam) ──────────────────

    override suspend fun titleStatus(
        kind: ArrServiceKind,
        tmdbId: Int?,
        tvdbId: Int?,
    ): Result<List<ArrTitleStatusRow>> = withContext(cacheScope.coroutineContext) {
        val summary = resolveServers().getOrDefault(ArrServiceSummary())
        val mappings = pathMappings().getOrDefault(emptyList())
        fun mapped(path: String?): String? =
            path?.let { mappings.mapArrPathToJellyfinPath(it) ?: it }

        val rows = when (kind) {
            ArrServiceKind.RADARR -> {
                val tmdb = tmdbId ?: return@withContext Result.success(emptyList())
                resolveSemaphore.mapConcurrent(summary.radarrServers) { srv ->
                    radarrApiClient.getMovieFullInfo(srv, tmdb).fold(
                        onSuccess = { movie ->
                            if (movie == null) {
                                ArrTitleStatusRow(
                                    serverId = srv.id, serverName = srv.name, kind = srv.kind,
                                    state = ArrTitleStatus.UNTRACKED,
                                )
                            } else {
                                ArrTitleStatusRow(
                                    serverId = srv.id, serverName = srv.name, kind = srv.kind,
                                    state = if (movie.hasFile) ArrTitleStatus.DOWNLOADED else ArrTitleStatus.MISSING,
                                    fileSizeBytes = movie.fileSizeBytes,
                                    path = mapped(movie.path),
                                    webPath = "/movie/${movie.movieId}",
                                )
                            }
                        },
                        onFailure = {
                            ArrTitleStatusRow(
                                serverId = srv.id, serverName = srv.name, kind = srv.kind,
                                state = ArrTitleStatus.UNREACHABLE,
                            )
                        },
                    )
                }
            }
            ArrServiceKind.SONARR -> {
                val tvdb = tvdbId ?: return@withContext Result.success(emptyList())
                resolveSemaphore.mapConcurrent(summary.sonarrServers) { srv ->
                    val infoResult = sonarrApiClient.getSeriesInfo(srv, tvdb)
                    val info = infoResult.getOrNull()
                    when {
                        info == null && infoResult.isFailure -> ArrTitleStatusRow(
                            serverId = srv.id, serverName = srv.name, kind = srv.kind,
                            state = ArrTitleStatus.UNREACHABLE,
                        )
                        info == null -> ArrTitleStatusRow(
                            serverId = srv.id, serverName = srv.name, kind = srv.kind,
                            state = ArrTitleStatus.UNTRACKED,
                        )
                        else -> sonarrApiClient.getEpisodesForSeries(srv, info.id).fold(
                            onSuccess = { episodes ->
                                val total = episodes.count { it.monitored }
                                val downloaded = episodes.count { it.hasFile }
                                ArrTitleStatusRow(
                                    serverId = srv.id, serverName = srv.name, kind = srv.kind,
                                    state = if (total > 0 && downloaded >= total) {
                                        ArrTitleStatus.DOWNLOADED
                                    } else {
                                        ArrTitleStatus.MISSING
                                    },
                                    fileSizeBytes = episodes.sumOf { it.fileSizeBytes ?: 0L }.takeIf { downloaded > 0 },
                                    downloadedEpisodes = downloaded,
                                    totalEpisodes = total,
                                    path = mapped(info.path),
                                    webPath = "/series/${info.id}",
                                )
                            },
                            onFailure = {
                                ArrTitleStatusRow(
                                    serverId = srv.id, serverName = srv.name, kind = srv.kind,
                                    state = ArrTitleStatus.UNREACHABLE,
                                    path = mapped(info.path),
                                    webPath = "/series/${info.id}",
                                )
                            },
                        )
                    }
                }
            }
        }
        Result.success(rows)
    }

    // ── Sonarr series management (the SonarrSeriesOperations seam) ───────
    // The Manage-Series screen's exclusive family — split out of
    // ArrRepository as its own consumer seam; the overrides below satisfy
    // SonarrSeriesOperations, which dataSeerrArrModule binds over this single.

    override suspend fun resolveSonarrSeries(tvdbId: Int): Result<ArrSeriesResolution> =
        withResolvedSonarrSeries(tvdbId) { target ->
            Result.success(
                ArrSeriesResolution(
                    serverId = target.server.id,
                    seriesId = target.seriesId,
                    title = target.title,
                    monitored = target.monitored,
                    path = target.path,
                ),
            )
        }

    override suspend fun getSonarrEpisodes(tvdbId: Int): Result<List<ArrSeriesEpisode>> =
        withResolvedSonarrSeries(tvdbId) { target ->
            sonarrApiClient.getEpisodesForSeries(target.server, target.seriesId)
        }

    override suspend fun monitorSonarrEpisodes(
        tvdbId: Int,
        episodeIds: List<Int>,
        monitored: Boolean,
    ): Result<Unit> = withResolvedSonarrSeries(tvdbId) { target ->
        if (episodeIds.isEmpty()) Result.success(Unit)
        else sonarrApiClient.monitorEpisodes(target.server, episodeIds, monitored)
    }

    override suspend fun deleteSonarrEpisodeFile(tvdbId: Int, episodeFileId: Int): Result<Unit> =
        withResolvedSonarrSeries(tvdbId) { target ->
            sonarrApiClient.deleteEpisodeFile(target.server, episodeFileId)
        }

    override suspend fun searchSonarrEpisodes(tvdbId: Int, episodeIds: List<Int>): Result<Unit> =
        withResolvedSonarrSeries(tvdbId) { target ->
            if (episodeIds.isEmpty()) {
                Result.success(Unit)
            } else {
                sonarrApiClient.postCommand(
                    target.server,
                    ArrCommandName.SEARCH_EPISODES, episodeIds = episodeIds,
                ).map { }
            }
        }

    override suspend fun searchMonitoredSonarrSeason(tvdbId: Int, seasonNumber: Int): Result<Unit> =
        withResolvedSonarrSeries(tvdbId) { target ->
            sonarrApiClient.postCommand(
                target.server,
                ArrCommandName.SEASON_SEARCH,
                seriesId = target.seriesId,
                seasonNumber = seasonNumber,
            ).map { }
        }

    override suspend fun refreshSonarrSeries(tvdbId: Int): Result<Unit> =
        withResolvedSonarrSeries(tvdbId) { target ->
            sonarrApiClient.postCommand(
                target.server,
                ArrCommandName.REFRESH_SERIES, seriesId = target.seriesId,
            ).map { }
        }

    override suspend fun rescanSonarrSeries(tvdbId: Int): Result<Unit> =
        withResolvedSonarrSeries(tvdbId) { target ->
            sonarrApiClient.postCommand(
                target.server,
                ArrCommandName.RESCAN_SERIES, seriesId = target.seriesId,
            ).map { }
        }

    override suspend fun searchSonarrSeries(tvdbId: Int): Result<Unit> =
        withResolvedSonarrSeries(tvdbId) { target ->
            sonarrApiClient.postCommand(
                target.server,
                ArrCommandName.SEARCH_SERIES, seriesId = target.seriesId,
            ).map { }
        }

    /**
     * The Sonarr members' guard seam (the `withSeerrSession` precedent):
     * resolves the owning Sonarr server + internal series id for [tvdbId]
     * once and hands it to [action] inside the cache scope; an unresolved
     * series (no configured server tracks it / resolution failed) fails with
     * the shared no-server 404 — the exact outcome the nine hand-copied
     * `resolveSonarrSeriesForSeries(tvdbId) ?: return@withContext …` ladders
     * produced. Members stay one-line command declarations over it.
     */
    private suspend fun <T> withResolvedSonarrSeries(
        tvdbId: Int,
        action: suspend (ResolvedSonarrSeries) -> Result<T>,
    ): Result<T> = withContext(cacheScope.coroutineContext) {
        val target = resolveSonarrSeriesForSeries(tvdbId)
            ?: return@withContext Result.failure(noServerException())
        action(target)
    }

    /**
     * Resolves the owning Sonarr server + internal series id for [tvdbId] by
     * probing each configured Sonarr server. Returns the first server that
     * tracks the series (its [ResolvedSonarrSeries]), or null when no server
     * tracks it / none are configured / server resolution fails. Reuses the
     * cached [resolveServers] (TTL-bounded).
     */
    private suspend fun resolveSonarrSeriesForSeries(tvdbId: Int): ResolvedSonarrSeries? {
        val summary = resolveServers().getOrDefault(ArrServiceSummary())
        for (srv in summary.sonarrServers) {
            val info = sonarrApiClient.getSeriesInfo(srv, tvdbId).getOrNull()
            if (info != null) {
                return ResolvedSonarrSeries(
                    server = srv,
                    seriesId = info.id,
                    title = info.title,
                    monitored = info.monitored,
                    path = info.path,
                )
            }
        }
        return null
    }

    /** Private carrier for a resolved Sonarr series + its owning server connection. */
    private data class ResolvedSonarrSeries(
        val server: ArrServerConfig,
        val seriesId: Int,
        val title: String,
        val monitored: Boolean,
        val path: String? = null,
    )

    /**
     * The redownload step-ladder lives in [ArrRedownloadEngine] (one
     * engine per server, constructed over the resolved [ArrServiceClient]);
     * this impl keeps the server resolution, the fan-out arbitration and
     * the `clientFor` dispatch.
     */
    private suspend fun redownloadLadder(
        client: ArrServiceClient,
        kind: ArrServiceKind,
        ref: ArrRedownloadRef,
    ): ArrRedownloadResult = ArrRedownloadEngine(client, kind, ref).run()

    // ── Routing helpers ────────────────────────────────────────────────────

    /**
     * The dispatch seam's entry point: routes one server to the shared
     * [ArrServiceClient] over its own client, replacing the per-call-site
     * `if (kind == RADARR) radarr... else sonarr...` ladder.
     */
    private fun clientFor(server: ArrServerConfig): ArrServiceClient =
        if (server.kind == ArrServiceKind.RADARR) {
            RadarrServiceClient(radarrApiClient, server)
        } else {
            SonarrServiceClient(sonarrApiClient, server)
        }

    private suspend fun findServer(serverId: String, kind: ArrServiceKind): ArrServerConfig? {
        val summary = resolveServers().getOrDefault(ArrServiceSummary())
        val pool = if (kind == ArrServiceKind.RADARR) summary.radarrServers else summary.sonarrServers
        return pool.firstOrNull { it.id == serverId }
    }

    /**
     * Fetch-then-notify ordering for the single-item management deletes,
     * owned once: resolve the owning server for [serverId]/[kind], run
     * [action] with its client, and on success run [refresh] so the deleted
     * row leaves the hot feed. A missing owner fails with the shared
     * no-server 404.
     */
    private suspend fun withServer(
        serverId: String,
        kind: ArrServiceKind,
        refresh: suspend () -> Unit,
        action: suspend (ArrServiceClient) -> Result<Unit>,
    ): Result<Unit> {
        val server = findServer(serverId, kind) ?: return noServer()
        val result = action(clientFor(server))
        if (result.isSuccess) refresh()
        return result
    }

    private fun noServer(): Result<Unit> = Result.failure(noServerException())

    /**
     * ApiException (non-retryable 404) for routing failures where the owning
     * server is no longer configured. Uses the shared [ApiException] contract
     * so callers that inspect `result.exceptionOrNull() as? ApiException` see
     * the same type the network layer returns, rather than a bare Exception.
     */
    private fun noServerException(): ApiException =
        ApiException.fromHttp(404, "Owning server no longer configured")

    /** Tags a queue row with its source server so actions can route back. */
    private fun ArrQueueItem.tagged(serverId: String, kind: ArrServiceKind): ArrQueueItem =
        copy(serverId = serverId, serverKind = kind)

    /** Tags a blocklist row with its source server. */
    private fun ArrBlocklistItem.tagged(serverId: String, kind: ArrServiceKind): ArrBlocklistItem =
        copy(serverId = serverId, serverKind = kind)

    /** Tags a release row with its source server. */
    private fun ArrRelease.tagged(serverId: String, kind: ArrServiceKind): ArrRelease =
        copy(serverId = serverId, serverKind = kind)

    // ── Seerr discovery helpers ────────────────────────────────────────────

    /**
     * Typed result of one service's discovery pass: the resolved servers plus an
     * optional error. Separated from [Result] so the caller can distinguish
     * "Seerr has no servers configured" (success, empty) from "Seerr rejected
     * the call" (failure), which require different UI messages.
     */
    private data class DiscoveryOutcome(
        val servers: List<ArrServerConfig> = emptyList(),
        val error: ArrDiscoveryError? = null,
    ) {
        companion object {
            fun success(servers: List<ArrServerConfig> = emptyList()) = DiscoveryOutcome(servers)
        }
    }

    /**
     * Reduces two discovery outcomes to the single [ArrDiscoveryError] (if any)
     * the UI should surface. `NoAdminPermission` is the most actionable and is
     * hoisted regardless of which service hit it; otherwise the first concrete
     * error wins. A successful (even empty) outcome never contributes an error.
     */
    private fun primaryDiscoveryError(
        radarr: DiscoveryOutcome,
        sonarr: DiscoveryOutcome,
    ): ArrDiscoveryError? {
        if (radarr.error is ArrDiscoveryError.NoAdminPermission ||
            sonarr.error is ArrDiscoveryError.NoAdminPermission
        ) return ArrDiscoveryError.NoAdminPermission
        return radarr.error ?: sonarr.error
    }

    /**
     * Reads Seerr's `/settings/radarr` — a flat array of every configured Radarr
     * server with the real `apiKey` + `hostname`. This is the only Seerr
     * endpoint that exposes credentials; the `/service/radarr/{id}` endpoint
     * redacts them. The `/settings` endpoints require Admin permission, so an
     * HTTP 401/403 is classified as [ArrDiscoveryError.NoAdminPermission] for a
     * tailored UI hint.
     */
    private suspend fun discoverRadarrServers(): DiscoveryOutcome {
        return seerrServiceDirectory.getRadarrSettings().fold(
            onSuccess = { list -> DiscoveryOutcome(list.mapNotNull { it.toArrServerConfig() }) },
            onFailure = { DiscoveryOutcome(error = it.toDiscoveryError()) },
        )
    }

    private suspend fun discoverSonarrServers(): DiscoveryOutcome {
        return seerrServiceDirectory.getSonarrSettings().fold(
            onSuccess = { list -> DiscoveryOutcome(list.mapNotNull { it.toArrServerConfig() }) },
            onFailure = { DiscoveryOutcome(error = it.toDiscoveryError()) },
        )
    }

    /**
     * Maps an [ApiException] from a `/settings` call to the user-facing
     * [ArrDiscoveryError]. 401/403 → [ArrDiscoveryError.NoAdminPermission];
     * anything else → [ArrDiscoveryError.Other] carrying the friendly message.
     */
    private fun Throwable.toDiscoveryError(): ArrDiscoveryError {
        val code = (this as? ApiException)?.httpCode
        return if (code == 401 || code == 403) {
            ArrDiscoveryError.NoAdminPermission
        } else {
            ArrDiscoveryError.Other(message ?: "Discovery failed.")
        }
    }

    private fun SeerrRadarrSettings.toArrServerConfig(): ArrServerConfig? {
        val url = arrBaseUrl(externalUrl, useSsl, hostname, port, baseUrl) ?: return null
        if (apiKey.isBlank()) return null
        return ArrServerConfig(
            id = "radarr-$id",
            baseUrl = url,
            apiKey = apiKey,
            name = name.ifBlank { "Radarr $id" },
            kind = ArrServiceKind.RADARR,
            isManual = false,
        )
    }

    private fun SeerrSonarrSettings.toArrServerConfig(): ArrServerConfig? {
        val url = arrBaseUrl(externalUrl, useSsl, hostname, port, baseUrl) ?: return null
        if (apiKey.isBlank()) return null
        return ArrServerConfig(
            id = "sonarr-$id",
            baseUrl = url,
            apiKey = apiKey,
            name = name.ifBlank { "Sonarr $id" },
            kind = ArrServiceKind.SONARR,
            isManual = false,
        )
    }

    private fun dedupByBaseUrl(servers: List<ArrServerConfig>): List<ArrServerConfig> {
        // Preserve encounter order (manual first per call-site construction),
        // keeping the first occurrence of each canonical baseUrl.
        val seen = HashSet<String>()
        return servers.filter { seen.add(canonicalBaseUrl(it.baseUrl)) }
    }

    private fun matchesWindow(item: ArrCalendarItem, from: LocalDate, to: LocalDate): Boolean {
        // The parse is the item's own [ArrCalendarItem.airDateDay] — the one
        // home of the rule (the Upcoming calendar's day grouping reads the
        // same method). Comparison via Comparable — kotlinx LocalDate has no
        // isBefore/isAfter; the operators express the same inclusive window
        // the old `!date.isBefore(from) && !date.isAfter(to)` did.
        val date = item.airDateDay() ?: return false
        return from <= date && date <= to
    }

    private fun windowKey(from: LocalDate, to: LocalDate): String = "${from}_$to"

    companion object {
        private const val SERVERS_KEY = "arr_servers"

        /** Bounded wait for the capabilities probe verdict before the bridge reads as closed. */
        private const val BRIDGE_GATE_TIMEOUT_MS = 5_000L

        /** *arr `/history` eventType for a release grab (both services' numeric enum). */
        private const val HISTORY_EVENT_GRABBED = "1"

        /** *arr `/history` eventType for a download failure (both services' numeric enum). */
        private const val HISTORY_EVENT_FAILED = "3"

        /** Lowercases + trims trailing slash for stable de-dup comparison. */
        fun canonicalBaseUrl(url: String): String =
            url.trimEnd('/').lowercase()
    }
}

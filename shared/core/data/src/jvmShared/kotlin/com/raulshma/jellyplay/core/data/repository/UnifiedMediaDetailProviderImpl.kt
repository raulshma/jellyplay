package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogue
import com.raulshma.jellyplay.core.data.catalogue.sortedByPlaybackOrder
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.playback.PlaybackSourceResolver
import com.raulshma.jellyplay.core.model.DetailCapabilities
import com.raulshma.jellyplay.core.model.DetailContext
import com.raulshma.jellyplay.core.model.DetailOrigin
import com.raulshma.jellyplay.core.model.DownloadAttachment
import com.raulshma.jellyplay.core.model.TimeSource
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetailSnapshot
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.OfflineMode
import com.raulshma.jellyplay.core.model.OfflineSyncState
import com.raulshma.jellyplay.core.model.RemoteConnectivity
import com.raulshma.jellyplay.core.model.seriesIdForDetail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Production adapter for [MediaDetailProvider]. Owns the session lifecycle and
 * the source-dependent read graph: the projected [MediaDetail], seasons/episodes
 * (always via [EpisodeCatalogue] — the online/offline fork is not recreated one
 * level down), album children, local external subtitles, local presentation
 * artwork, the reactive download/sync attachment, and the capability set derived
 * once per snapshot. The remote/local resolution ladder itself — the dispatch
 * decision, both resolve halves and the stream-probe memo — lives on the
 * per-session [DetailContentResolver] collaborator (same module, constructed
 * with this class's own dependencies).
 *
 * Reactivity: a per-item [Session] combines a content resolution (re-resolved
 * on refresh or a relevant connectivity change) with reactive Room attachments
 * (download progress, sync state, local row) so attachment updates re-emit
 * without re-fetching content. Content sections are stable across attachment
 * ticks (same references, same [MediaDetailSnapshot.contentGeneration]) so a
 * consumer's optimistic UI mutations between resolutions are not clobbered.
 *
 * Manual/auto offline mode never issues a server request; a remote failure with
 * a local row falls back in place; reconnect after a fallback retries remote
 * resolution. `NetworkStatus.Local` still permits the remote attempt because
 * `OfflineModeManager` keeps [OfflineMode.ONLINE] on a LAN.
 */
//  MediaRepository cluster flip: moved verbatim from the legacy
// core:data shim (same package/name). Ctor-level transforms only — method
// bodies are byte-identical:
//  - `@Singleton` / `@Inject` stripped (one framework per type — Koin's
//    dataJvmModule constructs this single; every consumer resolves it
//    straight from Koin).
//  - the `@ApplicationScope` qualifier dropped from the scope param (the
//    javax qualifier lives in the legacy Hilt graph; the dataJvmModule def
//    passes the same Koin `named("applicationScope")` single every other
//    moved scope-taking type receives).
//  - `internal` widened to public: its Robolectric suite stayed in the
//    legacy module (like the other cluster impls' suites), and `internal`
//    no longer crosses the module boundary after this move
//    (MultiConnectionDownloadStrategy precedent).
class UnifiedMediaDetailProviderImpl(
    /** The detail fetch (the detail-read family seam). */
    private val detailFeed: DetailFeed,
    /** The album-tracks read (the music-catalogue family seam). */
    private val musicCatalogue: MusicCatalogue,
    // The per-type "which caches does this detail affect" dispatch is
    // owned by the repository; this internal seam (same module) is how the
    // force-refresh path reaches it without the repo exporting cache knobs.
    private val cacheInvalidation: MediaRepositoryCacheInvalidation,
    private val offlineRepository: OfflineRepository,
    private val downloadRepository: DownloadRepository,
    /** The artifact-write port (the resolver's local-subtitle reads ride it). */
    private val downloadWriter: OfflineDownloadWriter,
    private val episodeCatalogue: EpisodeCatalogue,
    private val playbackSourceResolver: PlaybackSourceResolver,
    private val offlineModeManager: OfflineModeManager,
    private val localStreamProbe: LocalStreamProbe,
    private val appScope: CoroutineScope,
    /** Monotonic clock for the fresh-seed TTL (injected so the expiry branch is testable). */
    private val timeSource: TimeSource,
) : MediaDetailProvider {

    private val sessions = ConcurrentHashMap<String, Session>()
    private val sessionsMutex = Mutex()

    /**
     * Item id → the monotonic stamp of the last COMPLETED [refresh] for that
     * item that CREATED its session. Consumed ONCE (and only within
     * [FRESH_SEED_WINDOW_MS]) by the next session CREATION for the item: the
     * load path's refresh→observe sequence releases + destroys the refresh's
     * session before the observe runs, so without this the observe's
     * brand-new session would force a SECOND full fan-out for content the
     * refresh just fetched. Seeding the new session's tick collector past the
     * initial tick makes its first resolve take the resolver's non-forced
     * (cache-through) path — the caches hold the refresh's own data. Stamping
     * is gated on creation so a refresh landing on a LIVE session (the
     * offline-mutation path — no observe follows, the screen's collector
     * holds the session) never leaves a marker a genuine re-entry would
     * wrongly consume. One-shot + time-boxed so a genuine later re-entry
     * still revalidates: the seed only ever stands in for content the
     * refresh itself fetched moments ago, never for aged TTL state.
     */
    private val recentRefreshes = ConcurrentHashMap<String, Long>()

    override fun observe(itemId: String): Flow<DetailLoadState> = flow {
        val session = acquireSession(itemId).session
        try {
            emitAll(session.snapshots)
        } finally {
            // NonCancellable so a collector cancelled mid-flight (e.g. the VM
            // reusing its scope across navigations) cannot strand the session —
            // refCount must always decrement + destroy() when it hits zero.
            withContext(NonCancellable) { releaseSession(itemId) }
        }
    }

    override suspend fun refresh(itemId: String) {
        // revalidate = false: refresh() forces its own re-resolve below (and
        // awaits it), so the reuse-path revalidation would only duplicate it.
        val acquired = acquireSession(itemId, revalidate = false)
        try {
            acquired.session.refresh()
            // Seed the freshness marker for the observe() that follows (the
            // load path's refresh→observe sequence) — see [recentRefreshes].
            // Creation-gated: a refresh landing on a live session has no
            // observe following it, so its marker would only be wrongly
            // consumed by a genuine later re-entry.
            if (acquired.created) {
                val now = timeSource.nowElapsedRealtimeMillis()
                // Sweep expired markers while stamping — a refresh whose
                // observe never followed otherwise lingers forever.
                recentRefreshes.entries.removeIf { now - it.value > FRESH_SEED_WINDOW_MS }
                recentRefreshes[itemId] = now
            }
        } finally {
            releaseSession(itemId)
        }
    }

    override suspend fun applyOptimisticSeasonRewrite(
        itemId: String,
        seasonId: String,
        transform: (List<MediaItem>) -> List<MediaItem>,
    ) {
        val session = sessions[itemId]
            ?: sessions.values.firstOrNull { it.matchesSeriesOrSeason(itemId) || it.matchesSeriesOrSeason(seasonId) }
            ?: return
        val seriesIdToInvalidate = session.rewriteSeason(seasonId, transform) ?: return
        // Drop the catalogue cache for re-entry freshness, outside the session
        // resolve lock so a concurrent resolution isn't blocked on the (fast)
        // cache drop. The active session already holds the optimistic snapshot
        // in its content flow, so consumers see the flip via [observe].
        episodeCatalogue.invalidateSeries(seriesIdToInvalidate)
    }

    override suspend fun applyOptimisticItemState(
        itemId: String,
        isFavorite: Boolean?,
        isPlayed: Boolean?,
    ) {
        val session = sessions[itemId]
            ?: sessions.values.firstOrNull { it.containsItem(itemId) }
        session?.rewriteItemState(itemId, isFavorite, isPlayed)
    }

    override suspend fun expandSeason(itemId: String, seasonId: String): List<MediaItem> {
        val session = sessions[itemId] ?: return emptyList()
        return session.expandSeason(seasonId)
    }

    override suspend fun canonicalEpisodeIds(seriesId: String): List<String> {
        // Serve from an active session whose content is loaded for this series
        // (avoids a catalogue round-trip when the series is on screen but the
        // consumer's local snapshot is cold/stale); otherwise cold-load.
        val cached = sessions.values.firstNotNullOfOrNull { session ->
            (session.content.value as? ContentResolution.Resolved)
                ?.takeIf { it.detail.item.seriesIdForDetail == seriesId }
                ?.sortedEpisodes
                ?.takeIf { it.isNotEmpty() }
                ?.map { it.id }
        }
        if (cached != null) return cached
        return episodeCatalogue.loadSeriesEpisodes(seriesId)
            .getOrNull()
            ?.allEpisodeIds
            ?: emptyList()
    }

    override fun invalidate(seriesId: String) {
        episodeCatalogue.invalidateSeries(seriesId)
    }

    /**
     * Resolves the [Session] for [itemId], creating + starting one on first use.
     * On reuse, [revalidate] (default true) bumps the refresh tick so the running
     * [Session.start] collector force-re-resolves instead of replaying the cached
     * snapshot — the DetailViewModel is Activity-scoped (Navigation3 has no
     * per-entry ViewModelStore), so a back→home→detail trip reuses this session,
     * and without revalidation every re-entry would serve stale state. Pass
     * [revalidate] = false when the caller drives its own re-resolve (see
     * [refresh]).
     *
     * A session CREATED right after a completed [refresh] (the load path's
     * refresh→observe sequence — the refresh's own session was released and
     * destroyed) instead consumes the freshness marker ([recentRefreshes]) and
     * starts with its initial force suppressed: the caches hold the refresh's
     * just-fetched content, so the first resolve runs the resolver's non-forced
     * path rather than repeating the fan-out. A genuine later re-entry — marker
     * consumed or expired — revalidates as documented above.
     */
    private suspend fun acquireSession(itemId: String, revalidate: Boolean = true): AcquiredSession =
        sessionsMutex.withLock {
            val existing = sessions[itemId]
            if (existing != null) {
                existing.acquire()
                if (revalidate) existing.requestRevalidate()
                AcquiredSession(existing, created = false)
            } else {
                val session = Session(itemId)
                sessions[itemId] = session
                session.start(seedFresh = consumeFreshSeed(itemId))
                session.acquire() // count the caller holding this session
                AcquiredSession(session, created = true)
            }
        }

    /** The session plus whether [acquireSession] created it (the fresh-seed stamp gate). */
    private inner class AcquiredSession(val session: Session, val created: Boolean)

    /**
     * Consumes the freshness marker [refresh] left for [itemId], if any. The
     * marker is one-shot (removed on read) and honored only within
     * [FRESH_SEED_WINDOW_MS] of the refresh. Past that window it is dead —
     * a later re-entry revalidates — but a genuine re-entry WITHIN the window
     * of a refresh no observe ever followed would consume it and take the
     * cache-through path once; self-healing (the caches hold the refresh's
     * own data) and bounded by the window. See [recentRefreshes].
     */
    private fun consumeFreshSeed(itemId: String): Boolean {
        val stampedAt = recentRefreshes[itemId] ?: return false
        recentRefreshes.remove(itemId, stampedAt)
        return timeSource.nowElapsedRealtimeMillis() - stampedAt <= FRESH_SEED_WINDOW_MS
    }

    private suspend fun releaseSession(itemId: String) {
        val toRemove = sessionsMutex.withLock {
            val session = sessions[itemId] ?: return
            if (session.release()) {
                sessions.remove(itemId)
                session
            } else {
                null
            }
        }
        toRemove?.destroy()
    }

    private inner class Session(val itemId: String) {
        private val scope = CoroutineScope(appScope.coroutineContext + SupervisorJob(appScope.coroutineContext[Job]))
        private val resolveMutex = Mutex()
        private val generation = AtomicLong(0L)
        private val refreshTick = MutableStateFlow(0L)
        private val refCount = AtomicLong(0L)
        @Volatile private var started = false
        @Volatile private var lastTick = -1L
        // Previous offline mode seen by the [start] collector. An offline→
        // online transition must re-resolve with force=true: the 2-minute
        // detail cache can hold a pre-drain snapshot (fetched while offline
        // networking flapped), and the outbox drain that just ran changed the
        // server's view. Without this, an already-open detail screen keeps
        // serving the stale entry for up to the cache TTL.
        @Volatile private var lastMode: OfflineMode? = null

        /**
         * The resolution ladder collaborator (see [DetailContentResolver]):
         * constructed per session so its stream-probe memo keeps the session
         * scope — a shared provider-level instance would leak the memo across
         * sessions. Receives this class's own dependencies unchanged.
         */
        private val resolver = DetailContentResolver(
            itemId = itemId,
            detailFeed = detailFeed,
            musicCatalogue = musicCatalogue,
            cacheInvalidation = cacheInvalidation,
            offlineRepository = offlineRepository,
            downloadWriter = downloadWriter,
            episodeCatalogue = episodeCatalogue,
            playbackSourceResolver = playbackSourceResolver,
            localStreamProbe = localStreamProbe,
        )

        val content: MutableStateFlow<ContentResolution> = MutableStateFlow(ContentResolution.Initial)

        /** Reactive download/sync/local-row attachment for this item. */
        private val attachments: Flow<Attachment> = combine(
            offlineModeManager.offlineMode,
            offlineRepository.getOfflineDetail(itemId),
            downloadRepository.getDownloadByMediaItemIdFlow(itemId),
            offlineRepository.getOfflineSyncState(itemId),
        ) { mode, localItem, download, syncState ->
            Attachment(mode, localItem, download, syncState)
        }.distinctUntilChanged()

        /** Snapshot stream: Loading until first content resolution, then Loaded/Error. */
        val snapshots: Flow<DetailLoadState> = combine(content, attachments) { c, a ->
            buildState(c, a)
        }.distinctUntilChanged()
            .shareIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), replay = 1)

        fun acquire() {
            refCount.incrementAndGet()
        }

        fun release(): Boolean {
            val remaining = refCount.decrementAndGet()
            return remaining <= 0
        }

        fun containsItem(targetItemId: String): Boolean {
            val current = content.value as? ContentResolution.Resolved ?: return false
            return current.detail.item.id == targetItemId ||
                current.episodesBySeason.values.any { episodes ->
                    episodes.any { episode -> episode.id == targetItemId }
                }
        }

        fun matchesSeriesOrSeason(seriesOrSeasonId: String): Boolean {
            val current = content.value as? ContentResolution.Resolved ?: return false
            return current.detail.item.id == seriesOrSeasonId ||
                current.detail.item.seriesIdForDetail == seriesOrSeasonId ||
                current.seasons.any { it.id == seriesOrSeasonId } ||
                current.episodesBySeason.containsKey(seriesOrSeasonId)
        }

        fun start(seedFresh: Boolean = false) {
            if (started) return
            started = true
            // A fresh-seeded session (created right after refresh() completed —
            // see [recentRefreshes]) starts its collector PAST the initial tick:
            // the first pass then computes force=false and takes the resolver's
            // non-forced (cache-through) path instead of repeating the refresh's
            // fan-out. Every later tick (revalidate, refresh) still forces.
            if (seedFresh) lastTick = 0L
            scope.launch {
                combine(refreshTick, offlineModeManager.offlineMode) { tick, mode -> tick to mode }
                    .distinctUntilChanged()
                    .collect { (tick, mode) ->
                        val cameOnline = lastMode != null &&
                            lastMode != OfflineMode.ONLINE && mode == OfflineMode.ONLINE
                        val force = tick != lastTick || cameOnline
                        lastTick = tick
                        lastMode = mode
                        resolveFor(mode, force)
                    }
            }
            scope.launch { watchDownloadCompletion() }
        }

        fun destroy() {
            scope.cancel()
        }

        /**
         * Bumps the refresh tick so the running [start] collector runs its next
         * resolve with force=true (drops the detail cache + re-fetches). Returns
         * the new generation. Shared by [requestRevalidate] (fire-and-forget,
         * used on session re-entry) and [refresh] (which additionally awaits the
         * new generation).
         */
        private fun bumpRefreshTick(): Long {
            val gen = generation.incrementAndGet()
            refreshTick.value = gen
            return gen
        }

        /**
         * Fire-and-forget content re-resolve used on session re-entry — see
         * [acquireSession]. Non-suspending: callers (observe) are not delayed;
         * they pick up the fresh emission through [snapshots].
         */
        fun requestRevalidate() {
            bumpRefreshTick()
        }

        /**
         * Forces a content re-resolution and waits for the new generation to land.
         */
        suspend fun refresh() {
            val gen = bumpRefreshTick()
            // Wait for the resolver to publish a resolution for this generation.
            withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
                content.first { it.contentGen >= gen }
            }
        }

        /**
         * Optimistic in-place rewrite of one season's episodes, serialized
         * against [resolveMutex] so it cannot race a concurrent content
         * re-resolution. Rebuilds the season's episodes and sorted playback
         * order in-place from the session's active content resolution, then
         * projects the rebuilt sections into this session's content with a
         * bumped content generation. The content flow re-emits, so the consumer
         * adopts the rewritten content sections via its normal reducer path.
         *
         * Also performs a best-effort update of the episode catalogue cache if
         * present.
         *
         * Returns the series id (so the caller drops the catalogue cache for
         * re-entry freshness), or null if there was nothing to rewrite: session
         * not resolved, no parent series, or the season is absent/empty.
         */
        suspend fun rewriteSeason(
            seasonId: String,
            transform: (List<MediaItem>) -> List<MediaItem>,
        ): String? = resolveMutex.withLock {
            val current = content.value
            if (current !is ContentResolution.Resolved) return@withLock null
            val seriesId = current.detail.item.seriesIdForDetail ?: return@withLock null
            val currentEpisodes = current.episodesBySeason[seasonId]
            if (currentEpisodes.isNullOrEmpty()) return@withLock null

            val updatedEpisodes = transform(currentEpisodes)
            val updatedEpisodesBySeason = current.episodesBySeason + (seasonId to updatedEpisodes)
            val updatedSortedEpisodes = updatedEpisodesBySeason.values.flatten().distinctBy { it.id }.sortedByPlaybackOrder()

            // Best-effort update to episodeCatalogue cache if present
            episodeCatalogue.updateSeasonEpisodes(seriesId, seasonId, transform)

            // Optimistically reconcile the series-header watched state from the
            // rebuilt episode set so the header (not just the episode cards)
            // reflects the flip on the current screen. Only when every season is
            // loaded, so a partial fetch can't push a misleading unplayed count.
            // A subsequent re-entry re-resolve (see acquireSession) authoritatively
            // reconciles it regardless.
            val allSeasonsLoaded = current.seasons.isNotEmpty() &&
                current.seasons.all { it.id in current.fetchedSeasonIds }
            val updatedDetail = if (allSeasonsLoaded && updatedSortedEpisodes.isNotEmpty()) {
                val unplayed = updatedSortedEpisodes.count { !it.isPlayed }
                current.detail.copy(
                    item = current.detail.item.copy(
                        isPlayed = unplayed == 0,
                        unplayedItemCount = unplayed,
                    ),
                )
            } else {
                current.detail
            }
            val targetGen = generation.incrementAndGet()
            content.value = current.copy(
                contentGen = targetGen,
                detail = updatedDetail,
                seasons = current.seasons,
                episodesBySeason = updatedEpisodesBySeason,
                fetchedSeasonIds = current.fetchedSeasonIds,
                sortedEpisodes = updatedSortedEpisodes,
            )
            seriesId
        }

        /**
         * Rewrites the targeted detail item or episode projections shown in the
         * same screen. A series played flip cascades to its episodes. Keeping
         * this in the provider means a re-emitted snapshot cannot overwrite the
         * ViewModel's optimistic state with the pre-action content.
         */
        suspend fun rewriteItemState(
            itemId: String,
            isFavorite: Boolean?,
            isPlayed: Boolean?,
        ) = resolveMutex.withLock {
            val current = content.value as? ContentResolution.Resolved ?: return@withLock
            if (isFavorite == null && isPlayed == null) return@withLock

            val currentItem = current.detail.item
            val isDetailItem = currentItem.id == itemId
            val hasEpisode = current.episodesBySeason.values.any { episodes ->
                episodes.any { episode -> episode.id == itemId }
            }
            if (!isDetailItem && !hasEpisode) return@withLock

            val updatedItem = currentItem.copy(
                isFavorite = if (isDetailItem) isFavorite ?: currentItem.isFavorite else currentItem.isFavorite,
                isPlayed = if (isDetailItem) isPlayed ?: currentItem.isPlayed else currentItem.isPlayed,
                playbackPositionTicks = if (isDetailItem && isPlayed != null) 0L
                else currentItem.playbackPositionTicks,
            )
            val updateEpisode: (MediaItem) -> MediaItem = { episode ->
                if (isPlayed == null || (!isDetailItem && episode.id != itemId)) {
                    if (isFavorite != null && episode.id == itemId) {
                        episode.copy(isFavorite = isFavorite)
                    } else {
                        episode
                    }
                } else {
                    episode.copy(
                        isPlayed = isPlayed,
                        playbackPositionTicks = 0L,
                        isFavorite = if (episode.id == itemId && isFavorite != null) {
                            isFavorite
                        } else {
                            episode.isFavorite
                        },
                    )
                }
            }
            val cascadePlayedState = isDetailItem && isPlayed != null && currentItem.mediaType == MediaType.SERIES
            // Guard above guarantees isPlayed/isFavorite are not both null, so the
            // per-episode rewrite always runs for the present projection(s).
            val updatedEpisodesBySeason = current.episodesBySeason.mapValues { (_, episodes) ->
                episodes.map { episode ->
                    if (cascadePlayedState) {
                        episode.copy(isPlayed = isPlayed, playbackPositionTicks = 0L)
                    } else {
                        updateEpisode(episode)
                    }
                }
            }
            val updatedSortedEpisodes = current.sortedEpisodes.map { episode ->
                if (cascadePlayedState) {
                    episode.copy(isPlayed = isPlayed, playbackPositionTicks = 0L)
                } else {
                    updateEpisode(episode)
                }
            }

            content.value = current.copy(
                contentGen = generation.incrementAndGet(),
                detail = if (isDetailItem) current.detail.copy(item = updatedItem) else current.detail,
                episodesBySeason = updatedEpisodesBySeason,
                sortedEpisodes = updatedSortedEpisodes,
            )
        }

        /**
         * On-demand per-season expand. Fetches via the shared catalogue (serving
         * from its cached snapshot when present, else fetching the one season),
         * merges the result into this session's content with a bumped generation
         * (re-emits through [snapshots]), and returns the episodes for callers
         * that need them synchronously. Idempotent: a re-expand of a season
         * already present at the same size is a no-op.
         */
        suspend fun expandSeason(seasonId: String): List<MediaItem> {
            val seriesId = (content.value as? ContentResolution.Resolved)
                ?.detail?.item?.seriesIdForDetail ?: return emptyList()
            val result = episodeCatalogue.loadSeasonEpisodes(seriesId, seasonId)
            val episodes = result.getOrElse { return emptyList() }
            resolveMutex.withLock {
                val current = content.value
                if (current !is ContentResolution.Resolved) return@withLock
                // Skip if already present and marked fetched (idempotent re-expand).
                if (seasonId in current.fetchedSeasonIds &&
                    current.episodesBySeason[seasonId]?.size == episodes.size
                ) {
                    return@withLock
                }
                val mergedMap = current.episodesBySeason + (seasonId to episodes)
                val mergedSorted = mergedMap.values.flatten().distinctBy { it.id }.sortedByPlaybackOrder()
                val targetGen = generation.incrementAndGet()
                content.value = current.copy(
                    contentGen = targetGen,
                    episodesBySeason = mergedMap,
                    fetchedSeasonIds = current.fetchedSeasonIds + seasonId,
                    sortedEpisodes = mergedSorted,
                )
            }
            return episodes
        }

        private suspend fun resolveFor(mode: OfflineMode, force: Boolean) {
            resolveMutex.withLock {
                // The dispatch decision + both resolve halves live on the
                // resolver (constructed with this session); the session keeps
                // the mutex (so a resolution still serializes against the
                // optimistic rewrites) and the content write. A null result is
                // the resolver's "keep the current resolution" verdict (the
                // already-remote-through-a-blip branch).
                val resolution = resolver.resolve(mode, force, generation.get(), content.value)
                    ?: return@withLock
                // Every published resolution is new content, so it takes the
                // same stamp the optimistic rewrites take: a fresh generation.
                // A mode flip re-resolves without a refresh tick, so without
                // the stamp a remote→local flip published a different detail
                // under the outgoing resolution's generation; the consumer,
                // which tells a re-resolution from an attachment tick by the
                // generation alone, adopted the capability slice and kept the
                // stale origin. The verdict above still reads the outgoing
                // generation (its keep test compares against it).
                content.value = when (resolution) {
                    is ContentResolution.Resolved -> resolution.copy(contentGen = generation.incrementAndGet())
                    is ContentResolution.Failed -> resolution.copy(contentGen = generation.incrementAndGet())
                    ContentResolution.Initial -> resolution
                }
            }
        }

        /**
         * Re-checks the on-disk completed-file predicate when a download flips to
         * COMPLETED, so local-playback/deletion capabilities advertise without a
         * full content re-resolution.
         */
        private suspend fun watchDownloadCompletion() {
            var lastStatus: DownloadStatus? = null
            downloadRepository.getDownloadByMediaItemIdFlow(itemId).collect { download ->
                val status = download?.status
                if (status == DownloadStatus.COMPLETED && lastStatus != DownloadStatus.COMPLETED) {
                    val usable = playbackSourceResolver.resolveUsableDownload(itemId) != null
                    // Serialize with resolves so the confirmed-file flag cannot
                    // race a concurrent content re-resolution.
                    resolveMutex.withLock {
                        val current = content.value
                        if (current is ContentResolution.Resolved) {
                            content.value = current.copy(confirmedUsable = usable)
                        }
                    }
                }
                lastStatus = status
            }
        }
    }

    // ------------------------------------------------------------------
    // Resolution — moved to [DetailContentResolver] (the remote/local ladder,
    // the dispatch decision and the probe memo). The session constructs one
    // per session and publishes its verdict under resolveMutex (see
    // [Session.resolveFor]).
    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    // Snapshot construction
    // ------------------------------------------------------------------

    private fun buildState(content: ContentResolution, attachment: Attachment): DetailLoadState = when (content) {
        ContentResolution.Initial -> DetailLoadState.Loading
        is ContentResolution.Failed -> DetailLoadState.Error(content.error)
        is ContentResolution.Resolved -> DetailLoadState.Loaded(buildSnapshot(content, attachment))
    }

    private fun buildSnapshot(
        content: ContentResolution.Resolved,
        attachment: Attachment,
    ): MediaDetailSnapshot {
        val mode = attachment.mode
        val connectivity = if (mode == OfflineMode.ONLINE) RemoteConnectivity.AVAILABLE else RemoteConnectivity.BLOCKED
        val download = buildAttachment(attachment, content.confirmedUsable)
        val isRemote = content.origin == DetailOrigin.REMOTE
        val isCompletedLocal = download?.isCompleted == true
        val capabilities = DetailCapabilities(
            remoteDiscovery = isRemote,
            remoteStreamSelection = isRemote,
            localSubtitleSelection = content.localSubtitles.isNotEmpty(),
            localStreamInfo = !isRemote &&
                content.detail.mediaSources.firstOrNull()?.mediaStreams?.isNotEmpty() == true,
            personNavigation = isRemote,
            studioNavigation = isRemote && content.detail.studios.isNotEmpty(),
            smartPlay = isRemote,
            remoteWorkAllowed = connectivity == RemoteConnectivity.AVAILABLE,
            localDownloadManagement = isCompletedLocal,
            tagNavigation = isRemote,
            // Chapters work for both origins: remote details fetch them live
            // and local projections carry the download-time snapshot (the
            // tile row degrades to a placeholder when its server thumbnail
            // URL can't load offline). Legacy rows persist no chapters and
            // stay gated off via the emptiness check.
            chapters = content.detail.chapters.isNotEmpty(),
        )
        val context = DetailContext(
            origin = content.origin,
            connectivity = connectivity,
            download = download,
            syncState = attachment.syncState,
            seriesAggregate = content.seriesAggregate,
        )
        return MediaDetailSnapshot(
            detail = content.detail,
            context = context,
            capabilities = capabilities,
            assets = content.assets,
            seasons = content.seasons,
            episodesBySeason = content.episodesBySeason,
            fetchedSeasonIds = content.fetchedSeasonIds,
            sortedEpisodes = content.sortedEpisodes,
            albumTracks = content.albumTracks,
            localSubtitles = content.localSubtitles,
            contentGeneration = content.contentGen,
        )
    }

    private fun buildAttachment(attachment: Attachment, confirmedUsable: Boolean): DownloadAttachment? {
        val download = attachment.download ?: return null
        val local = attachment.localItem
        val status = download.status
        val totalSize = if (download.totalSizeBytes > 0) download.totalSizeBytes else local?.totalSizeBytes ?: 0L
        return DownloadAttachment(
            status = status,
            downloadedBytes = download.downloadedBytes,
            totalSizeBytes = totalSize,
            mediaSourceId = download.mediaSourceId,
            container = download.container,
            downloadPath = download.downloadPath,
            createdAtEpochMillis = local?.createdAt ?: 0L,
            isCompletedFilePresent = confirmedUsable && status == DownloadStatus.COMPLETED,
        )
    }

    private data class Attachment(
        val mode: OfflineMode,
        val localItem: OfflineMediaItem?,
        val download: DownloadItem?,
        val syncState: OfflineSyncState?,
    )

    // ContentResolution (the session's content state machine value) moved to
    // DetailContentResolver.kt as a module-internal top-level type — produced
    // by the resolver, held/rewritten here.

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val REFRESH_TIMEOUT_MS = 15_000L

        /**
         * How long after a completed [refresh] the next session creation may
         * start with its initial force suppressed ([recentRefreshes]). Far
         * wider than the refresh→observe gap (one suspension apart), so only
         * the intended sequence consumes it; a genuine re-entry — user
         * navigation time — lands past it and revalidates.
         */
        const val FRESH_SEED_WINDOW_MS = 10_000L
    }
}

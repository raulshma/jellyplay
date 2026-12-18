package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.data.playback.VideoPerformanceResolver
import com.raulshma.jellyplay.core.data.repository.OfflinePlaybackFacade
import com.raulshma.jellyplay.core.data.syncplay.SyncPlayManager
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerAggregate
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerAggregateStore
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlayMethod
import com.raulshma.jellyplay.core.model.PlayerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The arguments of one session load. Mirrors [PlaybackSession.initialize]'s
 * post-routing parameters — everything the ordered load stages need after the
 * synchronous prefix (latch resets, transport re-arm, routing early-returns)
 * has run.
 */
data class LoadRequest(
    val itemId: String,
    val mediaSourceId: String?,
    val startPositionTicks: Long,
    val allowCinemaMode: Boolean,
    val subtitleStreamIndex: Int?,
    val audioStreamIndex: Int?,
    /**
     * "Play (with pre-rolls)": forces the cinema gate past the global
     * `cinemaModeEnabled` pref for THIS load (the per-invocation override the
     * detail screen's ⋮ action arms through [CinemaModeOverride]). Every
     * other veto of [shouldAttemptCinemaMode] still applies — fresh start,
     * external player, SyncPlay, item type. Default false = today's behavior.
     */
    val forceCinemaMode: Boolean = false,
    /**
     * "Stream instead": resolve the session to [PlaybackSource.Online] even
     * when a completed download exists (the downloads row's stream action).
     * Default false keeps the Auto resolution — local file wins when usable.
     */
    val forceStream: Boolean = false,
)

/** Terminal state of one session load. */
sealed interface LoadOutcome {
    /** The full ordered spine ran to completion. */
    data object Completed : LoadOutcome

    /** Cinema Mode pre-roll took over; the main feature loads via the hook. */
    data class CinemaIntro(val introItemId: String) : LoadOutcome
}

/**
 * The ui-state → ui-state transform [SessionLoadOutputs.onPrefsProjected]
 * carries. Internal alias so implementers of the outputs seam (formerly the
 * deleted [VideoSessionHost]; then the deleted `PlayerWiring` builder; today
 * [PlaybackSession], the composition root the builder collapsed into
 * that implements it) can take the transform through the command-lambda
 * split: ControllerOwnershipTest's migrated-controller guard forbids the
 * literal type name in the migrated controllers (KDoc prose is exempt; the
 * builder — the VM's construction surface — is not guard-listed, so its
 * override spells the alias for continuity). The alias is transparent —
 * overrides may spell either form. This is the guard's ONE declared
 * state-transformer exception (see that suite's KDoc): the projection is
 * the pipeline's load-stage vocabulary — the seed the implementer forwards
 * for the VM to apply — not state the implementer reads or owns.
 */
internal typealias PrefsProjection = VideoPlayerUiState.() -> VideoPlayerUiState

/**
 * UiState-shaped load outputs. Implemented by [PlaybackSession] (the
 * composition root that owns the collaborator graph — the ViewModel's
 * former object-literal, then the deleted VideoSessionHost, then the deleted
 * `PlayerWiring` builder) — uiState ownership stays with the ViewModel. Each method is called at a
 * defined point of the [SessionLoadPipeline] spine; the interface exists so
 * the *order* of the stages is testable against a fake.
 */
interface SessionLoadOutputs {
    /** Applies a prefs-derived transform to the residual uiState. */
    fun onPrefsProjected(ui: VideoPlayerUiState.() -> VideoPlayerUiState)

    /** Raises/lowers the loading screen. */
    fun onInitializing(visible: Boolean)

    /** Pre-seeds the seek-bar denominator from the server-reported runtime. */
    fun onDurationSeeded(runtimeMs: Long)

    /**
     * Seeds the seek-bar playhead from the RESOLVED start ticks (explicit
     * request ticks, or the offline-mirror resume position they resolve to).
     * Display-only — the engine is started at the same ticks by `loadMedia`.
     */
    fun onPlayheadSeeded(startPositionTicks: Long)

    /** Surfaces the resolved stream URL. */
    fun onStreamUrlResolved(url: String)
}

/**
 * Injected ViewModel operations the pipeline calls at defined points of its
 * spine. The pipeline owns *the order stages run in*; these hooks own the
 * VM-bound bodies (controllers, session bookkeeping, reporting choreography)
 * that must not move into a load-ordering module. (Since the
 * [VideoSessionHost] deletion, the three stage bodies with real logic are
 * pipeline members below — [fetchMediaSegments], [shouldAttemptCinemaMode]
 * and [restoreRememberedMuted] — instead of hooks; the server start report
 * lives on [PlaybackSession] beside its stop-report twin, and its hook is a
 * one-line delegate.)
 *
 * Every hook is a required constructor parameter — there are no silent no-op
 * defaults; a caller that ignores a stage says so at the construction site.
 */
class SessionLoadHooks(
    /** SyncPlay queue reconciliation before any prefs/load work. */
    val reconcileSyncPlayQueue: suspend (
        itemId: String,
        mediaSourceId: String?,
        startPositionTicks: Long,
    ) -> Unit,
    /** Takes over playback with the first pre-roll intro. */
    val beginCinemaMode: (intros: List<MediaItem>, request: LoadRequest) -> Unit,
    /** Offline-start resolution (completed-download resume ticks). */
    val resolveOfflineResumeTicks: suspend (itemId: String, startPositionTicks: Long) -> Long,
    /** Applies aggregate prefs to session-owned controllers (autoplay…). */
    val onSessionPrefsApplied: (agg: VideoPlayerAggregate) -> Unit,
    /** Per-item hydration after loadMedia (video filters, subtitle delay). */
    val onItemHydrated: (itemId: String, hydrated: VideoPlayerAggregate) -> Unit,
    /** Media-session factory. */
    val createMediaSession: (itemId: String, title: String, subtitle: String) -> Unit,
    /** Applies the resolved detail to uiState (title, chapters, artwork…). */
    val applyMediaDetail: (detail: MediaDetail) -> Unit,
    /** Trickplay three-way selection (offline cache / local bundled / server). */
    val initializeTrickplay: suspend (itemId: String, source: MediaSource?) -> Unit,
    /** Server start report (incognito-gated, session-id aware). */
    val reportPlaybackStart: suspend (
        itemId: String,
        mediaSource: MediaSource?,
        playMethod: PlayMethod,
    ) -> Unit,
    val startPositionTracking: () -> Unit,
    val startProgressReporting: () -> Unit,
    val fetchAdjacentEpisodes: (detail: MediaDetail) -> Unit,
    val loadSeriesEpisodes: (detail: MediaDetail) -> Unit,
    /** Terminal outcome observer. */
    val onOutcome: (outcome: LoadOutcome) -> Unit,
)

/**
 * Owns the ordered load choreography that used to be inlined in
 * [VideoPlayerViewModel.initializeInternal].
 * The previously-unwritten ordering constraints become this class's spine:
 *
 *  1. SyncPlay queue reconciliation (before anything session-shaped runs)
 *  2. prefs projection + session-pref application (aspect ratio, modes…)
 *  3. remembered-muted restore
 *  4. cinema gate — early return with [LoadOutcome.CinemaIntro]
 *  5. offline-start resolution → playhead seed (resolved ticks) →
 *     `sessionManager.loadMedia`
 *  6. per-item hydration from the *hydrated* aggregate (fresh
 *     `aggregateRaw.first()`, not the cold-start snapshot)
 *  7. stream URL → duration seed → detail apply
 *  7b. load settlement wait — ONLY a Ready phase continues; the media
 *     session is created after it (never for a load that failed or timed out)
 *  8. loading-screen lift (seek bar's first paint is the resume fraction)
 *  9. trickplay selection
 * 10. start report → position/progress tracking → segments → episodes
 * 11. `finally`: loading screen always lifts, even on failure or the cinema
 *     early return
 *
 * A parameterized pipeline **that the ViewModel calls and that calls
 * [PlayerSessionManager]** — not one PSM calls. PSM owns *what a load means*
 * (source resolution, engine creation, request building); this pipeline owns
 * *the order stages run in*. Cancellation semantics are unchanged: `start`
 * returns the launched [Job] which the VM assigns to its `loadJob` and
 * cancels before the next load's `releaseInternals()`.
 */
internal class SessionLoadPipeline(
    private val sessionManager: PlayerSessionManager,
    /**
     * The performance-profile resolver (issue #186 §5.8): the prefs-seed
     * stage resolves the effective profile ONCE per load — bounded (see
     * [PERFORMANCE_SEED_RESOLVE_TIMEOUT_MS]) so a pathological probe cannot
     * wedge the load — and hands it to [PlayerPrefsSeed] for the
     * detected-tier / tuning leaves. The manager's own §5.7 resolve calls
     * re-resolve through the sticky cache, so the two see the same tier.
     */
    private val videoPerformanceResolver: VideoPerformanceResolver,
    /**
     * The item-attached extras seam — the pipeline's one repository read is the
     * Cinema Mode intros lookup, which left the wide union for
     * [LibraryApiClient] (uncached forward, no cache state).
     */
    private val libraryApiClient: LibraryApiClient,
    private val aggregateStore: VideoPlayerAggregateStore,
    private val networkOfflineStore: NetworkOfflineStore,
    /**
     * The offline facade behind [fetchMediaSegments]' offline-first
     * precedence (the segments bundled with a download win over a server
     * round-trip so skip controls work without a connection). Moved here from
     * the deleted [VideoSessionHost]: the pipeline owns WHEN the segments
     * stage runs, and the mini-player reclaim's hydration
     * ([PlaybackSession.loadReclaimedEngine] → `hydrateReclaimedItem`) shares
     * this one fetch through it.
     */
    private val offlinePlaybackFacade: OfflinePlaybackFacade,
    /** The SyncPlay session flag — a [shouldAttemptCinemaMode] veto. */
    private val syncPlayManager: SyncPlayManager,
    /**
     * The VM's media-detail holder — [shouldAttemptCinemaMode]'s item-type
     * guard reads it (intros are only meaningful for movies/episodes).
     */
    private val getMediaDetail: () -> MediaDetail?,
    /** The server segments read behind [fetchMediaSegments]' fallback arm. */
    private val playbackRepository: com.raulshma.jellyplay.core.data.repository.PlaybackRepository,
    /** The remembered-muted uiState mirror write ([restoreRememberedMuted]). */
    private val setMutedMirror: (Boolean) -> Unit,
    /** The segments fetch's uiState write (the overlay's segment list). */
    private val onSegmentsFetched: (List<MediaSegment>) -> Unit,
    private val outputs: SessionLoadOutputs,
    private val hooks: SessionLoadHooks,
) {

    /**
     * Launches the ordered load spine in [scope]; the returned job is the
     * caller's `loadJob`. Cancel semantics unchanged from the inlined
     * coroutine this replaces.
     */
    fun start(scope: CoroutineScope, request: LoadRequest): Job = scope.launch {
        try {
            runStages(scope, request)
        } finally {
            // Guarantee the loading screen lifts even if the load throws or
            // takes the cinema-intro early return — otherwise the player is
            // stranded behind a permanent black overlay. A no-op on the happy
            // path (the mid-spine lift already cleared it before trickplay).
            outputs.onInitializing(false)
        }
    }

    private suspend fun runStages(scope: CoroutineScope, request: LoadRequest) {
        hooks.reconcileSyncPlayQueue(request.itemId, request.mediaSourceId, request.startPositionTicks)

        var agg = aggregateStore.aggregateRaw.first()

        // Prefs → uiState seed. The field-by-field mapping (which pref feeds
        // which leaf) lives in [PlayerPrefsSeed]; this spine only owns WHEN the
        // seed runs — before session-pref application, remembered-muted restore
        // and the cinema gate. The performance profile resolves here (§5.8),
        // with the same bounded wait the manager's §5.7 resolve uses: on a
        // timeout the resolver's warmed value (the AUTO/MEDIUM seed) seeds the
        // leaves — the load proceeds, never wedged on a pathological probe.
        val seedResolved = withTimeoutOrNull(PERFORMANCE_SEED_RESOLVE_TIMEOUT_MS) {
            videoPerformanceResolver.resolve(agg.playback.videoPerformanceProfile)
        }
        val performance = seedResolved ?: videoPerformanceResolver.resolved.value
        // Resolution may suspend while settings change. Re-snapshot before the
        // non-suspending seed so its unguarded writes cannot restore stale prefs.
        agg = aggregateStore.aggregateRaw.first()
        // Hand the seed's successful resolve to the manager's caps/engine
        // stages only when it still matches the re-snapshotted preference;
        // timeouts and settings changes keep the bounded re-resolve path.
        val preResolvedPerformance = seedResolved
            ?.takeIf { it.requested == agg.playback.videoPerformanceProfile }
        outputs.onPrefsProjected(
            PlayerPrefsSeed.seededProjection(
                agg = agg,
                adaptiveBitrateEnabled = networkOfflineStore.networkOffline.value.adaptiveBitrateEnabled,
                performance = performance,
            ),
        )
        hooks.onSessionPrefsApplied(agg)

        // Volume is driven by the device media stream, which Android itself
        // persists across sessions — no app-level restore needed. Mute is
        // still reapplied here when "remember muted" is on.
        restoreRememberedMuted(agg)

        if (request.allowCinemaMode &&
            // the per-invocation override ORs past the global pref — the
            // session-level gate and the remaining vetoes below still apply.
            (agg.videoPlayer.cinemaModeEnabled || request.forceCinemaMode) &&
            shouldAttemptCinemaMode(agg, request.itemId, request.startPositionTicks)
        ) {
            val intros = libraryApiClient.getIntros(request.itemId).getOrDefault(emptyList())
            if (intros.isNotEmpty()) {
                // NO SUSPENSIONS AFTER beginCinemaMode — the pinning comment
                // from the 2026-11-17 regression analysis (R5): beginCinemaMode
                // → loadCinemaIntro REPLACES the LOAD slot whose current
                // occupant IS this pipeline coroutine (TaskBundle.replace is
                // cancel-then-launch WITHOUT joining), so this job is killed
                // mid-execution right here. The tail below — onOutcome +
                // start's `finally` veil lift + this `return` — is safe ONLY
                // while it stays fully synchronous: any future suspension
                // added between this comment and the return would be shot by
                // its own cancellation with the loading veil stuck up.
                hooks.beginCinemaMode(intros, request)
                hooks.onOutcome(LoadOutcome.CinemaIntro(intros.first().id))
                return
            }
        }

        val resolvedStartTicks = hooks.resolveOfflineResumeTicks(request.itemId, request.startPositionTicks)

        // Seed the playhead from the resolved ticks BEFORE the engine starts:
        // zero-tick entries (Downloads, episode browser) resolve their resume
        // position here, so seeding from the raw request ticks would paint the
        // bar at 0 and jump to resume on the engine's first tick.
        outputs.onPlayheadSeeded(resolvedStartTicks)

        // Force-stream loads skip the Auto resolution entirely — a completed
        // download must not win the source decision. The offline-resume hook
        // still runs (its mirror position is the correct entry point even when
        // streaming); the online gate inside loadMedia still applies, so a
        // force-stream while offline fails fast with the offline-stream error
        // rather than silently falling back to the file.
        if (request.forceStream) {
            sessionManager.loadMedia(
                source = PlaybackSource.Online(request.itemId, request.mediaSourceId),
                startPositionTicks = resolvedStartTicks,
                preHydratedAgg = agg,
                preResolvedPerformance = preResolvedPerformance,
            )
        } else {
            sessionManager.loadMedia(
                itemId = request.itemId,
                mediaSourceId = request.mediaSourceId,
                startPositionTicks = resolvedStartTicks,
                preHydratedAgg = agg,
                preResolvedPerformance = preResolvedPerformance,
            )
        }

        // loadMedia reports its own failures (offline gate, detail-fetch miss,
        // vanished offline file) by landing LoadPhase.Failed. Continuing would
        // create a media session and report playback START for an item that
        // never started, so stop here; the finally lifts the loading veil.
        // (`isReady` is the derived projection of the phase — Loading/Failed
        // are distinguishable through loadPhase itself.)
        if (sessionManager.sessionState.value.loadPhase is LoadPhase.Failed) return

        val sessionState = sessionManager.sessionState.value
        val source = sessionState.currentMediaSource
        val detail = sessionState.mediaDetail

        // Re-snapshot after loadMedia: preferences may have changed while the
        // earlier stages suspended. Per-item maps must use the latest hydrated
        // values so subtitle delay and video effects cannot clobber what the
        // engine booted with. Global UI seeding above keeps its earlier `agg`;
        // downstream collectors reconcile later changes.
        val hydratedAgg = aggregateStore.aggregateRaw.first()

        hooks.onItemHydrated(request.itemId, hydratedAgg)

        sessionState.streamUrl?.let { outputs.onStreamUrlResolved(it) }

        if (detail != null) {
            // Pre-seed the seek-bar denominator from the server-reported
            // runtime so the playhead fraction is correct from open. The guard
            // (never clobber an engine-resolved duration) lives in the output
            // implementation, which owns the duration flow.
            val runtimeMs = (detail.item.runTimeTicks ?: 0L) / 10_000
            if (runtimeMs > 0L) {
                outputs.onDurationSeeded(runtimeMs)
            }
            hooks.applyMediaDetail(detail)
        }

        // Hold loading veil in PrimingBuffer until the engine reaches READY with primed buffer.
        // Awaits the engine settlement; for external player or pre-settled loads this returns instantly.
        // ONLY a Ready settlement continues the spine: a Failed load must not
        // create a media session or report playback start, and a release
        // during the wait (Idle) means the session is dead — starting
        // position/progress tracking for it would resurrect a released
        // session. The budget renews across engine replacements during
        // priming — reloadWithEngine re-arms the manager's watchdog, not this
        // wait.
        if (sessionManager.sessionState.value.loadPhase is LoadPhase.Loading) {
            var settledPhase = sessionManager.sessionState.value.loadPhase
            val settleDeadlineMs = System.currentTimeMillis() + LOAD_SETTLE_TOTAL_BUDGET_MS
            while (settledPhase is LoadPhase.Loading) {
                val remainingMs = settleDeadlineMs - System.currentTimeMillis()
                if (remainingMs <= 0L) break
                settledPhase = sessionManager.awaitLoadReadyOrFailed(remainingMs)
            }
            if (settledPhase !is LoadPhase.Ready) {
                // The gate's timeout arm is TERMINATING, never abandoning:
                // the manager's awaitLoadReadyOrFailed fails its own expiry
                // (land Failed + stop the engine) so a wait can no longer
                // return Loading with the active engine and readiness watcher
                // still running; the re-check here covers the budget boundary
                // — a settlement that raced the expiry is honored, a
                // genuinely stalled load is failed, and either way the spine
                // stops before media-session creation / playback-start
                // reporting / tracking.
                if (sessionManager.sessionState.value.loadPhase is LoadPhase.Loading) {
                    sessionManager.failStalledLoad()
                }
                return
            }
        } else if (sessionManager.sessionState.value.loadPhase !is LoadPhase.Ready) {
            return
        }

        // Settled-state re-snapshot: a recovery quality/mode switch during
        // priming re-POSTs PlaybackInfo and can write a NEW playMethod into
        // the session state, so the start report below reflects the settled
        // session — the pre-wait snapshot's playMethod may be stale.
        val settledState = sessionManager.sessionState.value

        // Media session AFTER the settlement gate: only a Ready load ever
        // publishes one — the former pre-wait creation built a media session
        // for loads that failed or timed out during priming, and a
        // media-notification for dead air. Loads already Ready past the gate
        // (external player, pre-settled engines) still reach it.
        hooks.createMediaSession(request.itemId, sessionState.title, sessionState.subtitle)

        // Position & duration are now seeded, and buffer is primed; lift the loading screen so the
        // seek bar's first paint is the correct resume fraction (no 0-flicker or secondary stall).
        outputs.onInitializing(false)

        // Launch trickplay setup concurrently on the caller's scope so a slow
        // Arm 3 server manifest fetch (or offline timeout) never blocks
        // position tracking, progress reporting, segments, or Up Next.
        scope.launch {
            hooks.initializeTrickplay(request.itemId, source)
        }

        // Fire-and-forget start report: the POST runs on the caller's scope
        // (the same outlive-the-load-coroutine pattern as fetchMediaSegments
        // below) so a slow server cannot gate position tracking — the seekbar
        // and the media session — behind the round-trip. Failure behavior is
        // unchanged: the repository's report-or-stage folds a failed send into
        // the outbox and returns a Result this caller discards, exactly as the
        // awaited form did. The report's first progress post still follows it:
        // the progress loop's first cycle runs after its interval delay, and
        // both run FIFO on the same main dispatcher.
        scope.launch {
            hooks.reportPlaybackStart(request.itemId, source, settledState.playMethod)
        }

        hooks.startPositionTracking()
        hooks.startProgressReporting()
        fetchMediaSegments(scope, request.itemId)
        if (detail != null) {
            coroutineScope {
                launch { hooks.fetchAdjacentEpisodes(detail) }
                launch { hooks.loadSeriesEpisodes(detail) }
            }
        }
        hooks.onOutcome(LoadOutcome.Completed)
    }

    // ── The three stage bodies with real logic ──────────────────────────────
    //
    // These lived on the deleted [VideoSessionHost] as load-hook bodies; they
    // moved here because this spine owns WHEN each of them runs (and the
    // mini-player reclaim's hydration reuses [fetchMediaSegments] through the
    // session). Their uiState writes arrive as the [setMutedMirror] /
    // [onSegmentsFetched] commands; the detail holder read arrives as
    // [getMediaDetail] — the command-lambda split, unchanged.

    /**
     * The segments fetch behind the load spine's stage 10 and the reclaim's
     * hydration: offline-first — prefer segments bundled with the download so
     * skip controls (intro/outro/recap) work without a server round-trip.
     * Fire-and-forget on the caller's scope (the VM scope — the fetch must
     * outlive this load coroutine's siblings only as long as the VM lives,
     * exactly as the former host's launch did).
     */
    internal fun fetchMediaSegments(scope: CoroutineScope, itemId: String) {
        scope.launch {
            val local = offlinePlaybackFacade.loadSegments(itemId)
            if (local != null) {
                onSegmentsFetched(local)
                return@launch
            }
            val segments = playbackRepository.getMediaSegments(itemId).getOrDefault(emptyList())
            onSegmentsFetched(segments)
        }
    }

    /**
     * Cinema Mode is only attempted on fresh starts (never on resume /
     * next-episode auto-advance / SyncPlay / external player / mini-mode
     * reclaim). The global pref / force-flag admission is decided by the
     * single caller (the `cinemaModeEnabled || forceCinemaMode` OR) — not
     * re-checked here. Server-side intros are best-effort: any failure
     * returns an empty list and falls back to normal playback.
     */
    private fun shouldAttemptCinemaMode(
        agg: VideoPlayerAggregate,
        itemId: String,
        startPositionTicks: Long,
    ): Boolean {
        if (startPositionTicks != 0L) return false
        if (agg.playback.preferredPlayer == PlayerType.EXTERNAL) return false
        if (syncPlayManager.isInSyncPlaySession) return false
        // Skip for non-video items — intros are only meaningful for movies/episodes.
        val existingDetail = getMediaDetail()
        if (existingDetail != null && existingDetail.item.id == itemId) {
            val type = existingDetail.item.mediaType
            if (type != MediaType.MOVIE &&
                type != MediaType.EPISODE &&
                type != MediaType.UNKNOWN
            ) {
                return false
            }
        }
        return true
    }

    /**
     * Reapplies the remembered-muted preference: the uiState mirror first,
     * then the engine — order preserved from the former inline hook body.
     */
    private fun restoreRememberedMuted(agg: VideoPlayerAggregate) {
        if (agg.videoPlayer.videoRememberMuted && agg.videoPlayer.videoMuted) {
            setMutedMirror(true)
            sessionManager.engine?.setMuted(true)
        }
    }

    private companion object {
        /**
         * The §5.7/§5.8 budget for the prefs-seed's profile resolve (~1 s):
         * a pathological device probe must never wedge the load spine — on
         * timeout the resolver's warmed `resolved.value` (the AUTO/MEDIUM
         * seed) seeds the leaves instead. Mirrors the session manager's
         * bounded resolve.
         */
        const val PERFORMANCE_SEED_RESOLVE_TIMEOUT_MS = 1_000L

        /**
         * The settlement gate's terminal budget: the manager's initial 20 s
         * PrimingBuffer watchdog window plus one replacement engine's fresh
         * 20 s window (a mid-priming reloadWithEngine re-arms the manager's
         * watchdog, not this wait) — one deadline for the whole gate.
         */
        const val LOAD_SETTLE_TOTAL_BUDGET_MS = 40_000L
    }
}

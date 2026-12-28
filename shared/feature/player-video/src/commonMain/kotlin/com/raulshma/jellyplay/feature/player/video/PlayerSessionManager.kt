package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.download.ContainerSniffer
import com.raulshma.jellyplay.core.data.playback.PipController
import com.raulshma.jellyplay.core.data.playback.PlaybackCapResolver
import com.raulshma.jellyplay.core.data.playback.PlaybackIdentity
import com.raulshma.jellyplay.core.data.playback.PlayerLifecycleManager
import com.raulshma.jellyplay.core.data.playback.TranscodeReasonsRefresher
import com.raulshma.jellyplay.core.data.playback.VideoPerformanceResolver
import com.raulshma.jellyplay.core.data.playback.isReusableFor
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.data.util.DefaultArtworkUrls
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerAggregate
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerAggregateStore
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaStreamSelection
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlayMethod
import com.raulshma.jellyplay.core.model.PlaybackResolution
import com.raulshma.jellyplay.core.model.PlaybackResolveRequest
import com.raulshma.jellyplay.core.model.preferredMediaSource
import com.raulshma.jellyplay.core.model.toMediaDetail
import com.raulshma.jellyplay.core.model.toMediaItem
import com.raulshma.jellyplay.core.model.PlaybackCaps
import com.raulshma.jellyplay.core.model.PlaybackMode
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.ResolvedPerformanceProfile
import com.raulshma.jellyplay.core.model.ResolvedPlayback
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.EngineSpecificConfig
import com.raulshma.jellyplay.feature.player.video.engine.EnginePlaybackState
import com.raulshma.jellyplay.core.model.monotonicNowMillis
import com.raulshma.jellyplay.core.ui.components.episodePlayerSubtitle
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import org.jetbrains.compose.resources.getString
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_error_loading_media
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_error_offline_file_missing
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_error_offline_stream


import com.raulshma.jellyplay.feature.player.video.engine.LoadEpochEngine
import com.raulshma.jellyplay.feature.player.video.engine.TerminalStateProofEngine
import com.raulshma.jellyplay.feature.player.video.engine.MediaEngine
import com.raulshma.jellyplay.feature.player.video.engine.PlaybackRequest
import com.raulshma.jellyplay.feature.player.video.engine.PlayerEngineFactory
import com.raulshma.jellyplay.feature.player.video.engine.SubtitleSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The VOD session's load lifecycle: one machine replacing the former
 * `isReady` Boolean (which could not distinguish Loading from Failed — every
 * reader had to guess). Transitions are owned by [PlayerSessionManager]:
 * `loadMedia` arms [Loading] up front, the success sites land [Ready]
 * (including the offline missing-file and engine-bind paths), and every
 * failure converges on [failLoad] → [Failed]. [Failed] carries the reason so
 * consumers never read it out of a metadata field.
 */

/**
 * Session state for the VOD player: resolved item metadata, stream info, and
 * the play-method badge fields surfaced by the player chrome.
 */
data class PlayerSessionState(
    val currentItemId: String? = null,
    val mediaDetail: MediaDetail? = null,
    val currentMediaSource: MediaSource? = null,
    val mediaStreams: List<MediaStream> = emptyList(),
    val title: String = "",
    val subtitle: String = "",
    val playMethodString: String = "Direct Play",
    val playMethod: PlayMethod = PlayMethod.DIRECT_PLAY,
    /** Server-reported transcode reasons for the current stream; empty when
     *  direct playing (or when the client forced its own fallback URL). */
    val transcodeReasons: List<String> = emptyList(),
    val isDirectPlayForced: Boolean = false,
    /**
     * The server-issued play session id returned by the `PlaybackInfo`
     * endpoint. Used for progress reporting so the server can associate
     * reports with (possibly transcoded) streams. `null` for offline
     * playback or when the client falls back to a static direct URL.
     */
    val playSessionId: String? = null,
    val loadPhase: LoadPhase = LoadPhase.Idle,
    val streamUrl: String? = null,
    /**
     * True when the current item is playing from a local download (resolved
     * via [PlaybackSource.Offline]). The ViewModel uses this to branch
     * episode/season resolution toward the offline store so next-episode
     * discovery and autoplay work without a server round-trip.
     */
    val isOffline: Boolean = false,
) {
    /**
     * Derived projection of [loadPhase] — the `SessionLoadPipeline` gate and
     * the tests read the same Boolean as before. Deliberately a getter, NOT a
     * stored field: the stored Boolean could not distinguish Loading from
     * Failed, which is exactly what [LoadPhase] fixes.
     */
    val isReady: Boolean get() = loadPhase is LoadPhase.Ready
}

/**
 * The settled next-item warm slot, published for the ViewModel's next-stream
 * byte pre-warm ([NextStreamByteWarmer]): the resolved stream facts the slot's
 * PlaybackInfo resolution produced for the Up Next card's item — the same
 * shape [loadOnline] would rebuild at advance time. [playMethod] is
 * normalized exactly like the live path folds it ([loadOnline]'s
 * `resolved?.playMethod ?: DIRECT_PLAY` — the StaticFallback arm IS the
 * client-built direct URL); [container] is the server-reported media-source
 * container (`null` for VOD sources, so the eligibility gate infers HLS from
 * the URL, the same way the engine does for VOD requests).
 */
data class WarmNextStream(
    val itemId: String,
    val streamUrl: String,
    val playMethod: PlayMethod,
    val playerType: PlayerType,
    val container: String?,
)

internal class PlayerSessionManager(
    private val scope: CoroutineScope,
    /** The detail-read family seam. */
    private val detailFeed: DetailFeed,
    private val playbackRepository: PlaybackRepository,
    /** Detail artwork URL for the external-player hand-off (the ImageUrlProvider seam). */
    private val imageUrlProvider: ImageUrlProvider,
    private val playbackIdentity: PlaybackIdentity,
    private val offlineRepository: OfflineRepository,
    private val aggregateStore: VideoPlayerAggregateStore,
    private val playerLifecycleManager: PlayerLifecycleManager,
    /** The shared core:data PiP port (process singleton impl on Android). */
    private val pipController: PipController,
    private val adaptiveBitrateManager: com.raulshma.jellyplay.core.data.playback.AdaptiveBitrateManager,
    /**
     * The performance-profile resolver (issue #186 §5.5/§5.7): every resolve
     * path below re-resolves the effective tier through its sticky cache with
     * a bounded wait (see [PROFILE_RESOLVE_TIMEOUT_MS]) so a pathological
     * device probe cannot wedge playback — the timeout falls back to the
     * resolver's warmed [VideoPerformanceResolver.resolved] value (the
     * AUTO/MEDIUM seed).
     */
    private val videoPerformanceResolver: VideoPerformanceResolver,
    /**
     * The single profile-ceiling layer over the stream caps (§5.7): the
     * manager feeds it the persisted-quality path
     * ([PlaybackCapResolver.forPersistedQuality] — `buildResolveRequest`,
     * `reloadForStreamChange`, `switchMediaSource`) and the user-quality
     * path ([PlaybackCapResolver.forUserQuality] — `reloadPlayback`), always
     * through the same bounded wrapper.
     */
    private val playbackCapResolver: PlaybackCapResolver,
    private val playerEngineFactory: PlayerEngineFactory,
    private val playbackSourceResolver: com.raulshma.jellyplay.core.data.playback.PlaybackSourceResolver,
    /**
     * The session's subtitle-sourcing collaborator (beside [SubtitleManager],
     * which owns the user-facing subtitle workflow): owns the side-load
     * sourcing bodies the load spine calls — the streaming-store, offline-
     * manifest and server-stream subtitle builders plus the attach-new diff.
     * The side-loaded-set mutation stays HERE ([addExternalSubtitle], the
     * `lastPlaybackRequest` + engine write) and is handed to the collaborator
     * as a constructor lambda; the session's sourcing call sites stay
     * one-liners.
     */
    private val sessionSubtitleSources: SessionSubtitleSources,
    /**
     * Offline-media probe seam: duration extraction
     * (MediaMetadataRetriever on Android) + container→MIME mapping — the
     * androidMain actual owns the platform bits, the desktop actual no-ops.
     */
    private val offlineMediaProbe: OfflineMediaProbe,
    /**
     * Fail-fast gate for online resolution: without it a dead network
     * made every load stage block on full OkHttp timeouts before silently
     * bailing, which read as "the Next button did nothing".
     */
    private val offlineModeManager: com.raulshma.jellyplay.core.data.offline.OfflineModeManager,
    private val userMessageBus: PlayerVideoMessageBus,
    /**
     * Preferred-version memory seam (multi-version items): resolves the
     * media-source id this item/series should start on when the navigation
     * arg doesn't pin one, consulted in [loadOnline] before the
     * `firstOrNull()` fallback. Default null (nothing remembered) so tests
     * that don't exercise persistence compile unchanged.
     */
    private val getPreferredMediaSourceId: suspend (itemId: String, seriesId: String?) -> String? = { _, _ -> null },
    /**
     * The app-wide now-playing seam (feature 4.2): every load-ready
     * transition publishes the item's title/subtitle/duration so shell-level
     * consumers (desktop Discord Rich Presence, playback-event hooks) see
     * what is on screen without reaching into this manager. Tests pass a
     * bare instance (the class is inert without publishers/consumers).
     * End/stop events stay with the ViewModel — [release] also runs on every
     * per-item re-initialization (auto-advance), where a Stopped would be
     * noise.
     */
    private val nowPlayingReporter: com.raulshma.jellyplay.core.data.playback.NowPlayingReporter,
    private val onLoadTimeout: () -> Unit = {},
) {
    private val _sessionState = MutableStateFlow(PlayerSessionState())
    val sessionState: StateFlow<PlayerSessionState> = _sessionState.asStateFlow()

    private val _engine = MutableStateFlow<MediaEngine?>(null)
    val engineFlow: StateFlow<MediaEngine?> = _engine.asStateFlow()
    val engine: MediaEngine? get() = _engine.value

    private var lastPlaybackRequest: PlaybackRequest? = null

    /**
     * The artwork resolver over [imageUrlProvider]: the engine hand-off's
     * artwork URI carries the item's own primary image tag, so a re-uploaded
     * poster mints a new URL (and a new cache key) on the next load.
     */
    private val artworkUrls: ArtworkUrls = DefaultArtworkUrls(imageUrlProvider)

    /**
     * The position the current load started at (ms) — the now-playing
     * publication's position snapshot (the shell hooks' `{position_ms}`
     * input at start). Written by [loadMedia], read by [publishNowPlayingMeta].
     */
    private var lastLoadStartPositionMs = 0L

    /**
     * Owns the in-flight offline sidecar-subtitle catch-up fetch; cancelled on
     * every load and on release so a late landing can never attach into a
     * session it no longer belongs to. The item-id guard inside the job stays
     * as belt-and-braces (same-item reload).
     */
    private var sidecarCatchUpJob: Job? = null

    /** Owns stage latency tracking and slow-load watchdog checks during session load. */
    private val sessionLoadWatchdog = SessionLoadWatchdog(
        scope = scope,
        primingTimeoutMs = ::primingTimeoutMs,
        primingProgress = { (_engine.value as? PrimingProgress)?.bufferPercent },
        onWarning = { warning -> userMessageBus.info(warning) },
        onTimeout = { stage -> timeoutLoad(stage) },
    )

    // Cold LibVLC startup can take ~30 s. Keep the early warnings and the
    // pipeline's overall deadline, and leave other engines' deadlines alone.
    private fun primingTimeoutMs(): Long =
        if (lastPlayerType == PlayerType.LIBVLC) 35_000L else SessionLoadWatchdog.STAGE_TOTAL_TIMEOUT_MS

    /**
     * The terminal timeout fold shared by the PrimingBuffer watchdog's
     * [SessionLoadWatchdog] callback and the settle gate's expiry
     * ([awaitLoadReadyOrFailed] / [SessionLoadPipeline]): land Failed AND
     * stop the engine. A timed-out load may still be priming — a late READY
     * would start playback while the session sits in Failed with no position
     * tracking or progress reporting (the pipeline returns early on Failed).
     * stop() (not release()) keeps the engine instance reusable by the retry
     * path's load(); failLoad's own cleanup (watchdog + readiness-watcher
     * cancel) is unchanged.
     */
    private fun timeoutLoad(stageName: String) {
        if (_sessionState.value.loadPhase !is LoadPhase.Loading) return
        failLoad("Playback timed out during $stageName", notify = false)
        _engine.value?.stop()
        // stop() can move the engine to IDLE before the buffering watchdog
        // fires. The terminating path must itself offer a retry.
        onLoadTimeout()
    }

    /**
     * The settle gate's expiry verb ([SessionLoadPipeline]'s budget): a wait
     * that ended with the load still [LoadPhase.Loading] must not leave the
     * engine priming and the readiness watcher armed with nobody left to
     * complete the load — terminate the attempt through [timeoutLoad]. A
     * no-op unless the phase is STILL Loading (a settlement that raced the
     * expiry is honored, never killed).
     */
    fun failStalledLoad() {
        val current = _sessionState.value.loadPhase
        if (current is LoadPhase.Loading) timeoutLoad(current.stageName)
    }

    /** A terminal engine error already has a dialog. Cancel its pending deadline. */
    fun onStartupError(message: String) {
        if (_sessionState.value.loadPhase is LoadPhase.Loading) failLoad(message, notify = false)
    }

    private var engineReadyJob: Job? = null

    /**
     * Subscription handshake for the readiness watcher: [armEngineReadyWatcher]
     * completes it once the watcher has captured its engine + baseline AND
     * entered the playbackState waits (or when it exits without arming) — the
     * load sites await it before `eng.load`. The guarantee is request-aware
     * by construction: the current load's request cannot be issued before the
     * watcher is subscribed, so no state THIS load produces can be conflated
     * away before observation. A StateFlow keeps only the latest value, so a
     * READY landing on an un-subscribed watcher — a fast cached same-engine
     * load can run the whole BUFFERING→READY ladder inside one dispatch
     * window — would be indistinguishable from the previous item's terminal
     * baseline and park the baseline drop forever.
     */
    private var engineWatcherArmed = CompletableDeferred<Unit>()

    /**
     * The engine playback state observed JUST before the current load's
     * `eng.load(request)` — the stale transport value the readiness watcher
     * must discount (a reused engine keeps the prior item's terminal
     * READY/ENDED until the new request's first state lands). Written by
     * [initializeEngine] and [reloadWithEngine], read by [armEngineReadyWatcher].
     */
    private var loadBaselinePlaybackState: EnginePlaybackState? = null

    /** Owns the in-flight transcode-reason lookup; cancelled/replaced per resolution. */
    private val transcodeReasonsRefresher =
        TranscodeReasonsRefresher(scope, playbackRepository::fetchActiveTranscodeReasons)

    /**
     * Populates [PlayerSessionState.transcodeReasons] from the server's live
     * session (`TranscodingInfo`) when the resolution chose [PlayMethod.TRANSCODE],
     * and clears it otherwise. The server registers the transcoding session a
     * beat after playback starts, so the fetch waits, then retries once —
     * reasons are diagnostics and a miss simply leaves the list empty.
     */
    private fun scheduleTranscodeReasonsRefresh(itemId: String?, playMethod: PlayMethod) {
        transcodeReasonsRefresher.refresh(
            itemId,
            isTranscode = playMethod == PlayMethod.TRANSCODE,
            isCurrent = { _sessionState.value.currentItemId == itemId },
            clear = { _sessionState.update { it.copy(transcodeReasons = emptyList()) } },
            onReasons = { reasons ->
                _sessionState.update { it.copy(transcodeReasons = reasons) }
            },
        )
    }

    /**
     * The external (side-loaded) subtitle sources for the current session, or
     * null when no media is loaded. Exposed so features like the subtitle-sync
     * preview can resolve and parse the active track's bytes. The backing
     * [PlaybackRequest] is immutable — external subs are replaced wholesale
     * (see [addExternalSubtitle]).
     */
    val currentExternalSubtitles: List<SubtitleSource>?
        get() = lastPlaybackRequest?.externalSubtitles

    /**
     * The request headers (auth etc., e.g. Jellyfin `Authorization`) for the
     * current session, or null when no media is loaded. Used to authenticate
     * HTTP-fetched external subtitle bytes (see [SubtitlePreviewRepository]).
     */
    val currentPlaybackHeaders: Map<String, String>?
        get() = lastPlaybackRequest?.headers
    private var lastPlayerType: PlayerType? = null

    /**
     * Builds the secondary line shown beneath the episode title in the player
     * chrome. For a series episode this renders the show name followed by the
     * season/episode marker in `SxxExx` form (e.g. "The Show · S1E5"). When
     * neither a series name nor season/episode data is available, falls back
     * to a trimmed overview — preserving the historical behaviour for movies
     * and other non-episodic items. The subtitle shape is core/ui's
     * [episodePlayerSubtitle] — the ONE derivation the chrome and the
     * next-episode overlay render (the two previously carried near-identical
     * buildStrings and had split on the blank-series-name edge).
     */
    private fun buildEpisodeSubtitle(
        seriesName: String?,
        overview: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): String = episodePlayerSubtitle(seriesName, seasonNumber, episodeNumber)
        ?: (overview?.take(60) ?: "")

    /**
     * Publishes the current session's item onto the app-wide now-playing
     * seam (feature 4.2). Called by [bindReclaimedEngine], [onEngineReady],
     * and the external-player settle branches of [loadOffline]/[loadOnline];
     * a same-item refresh (subtitle re-attach, engine swap) is a silent
     * state update, a new item emits [com.raulshma.jellyplay.core.data.playback.NowPlayingReporter.NowPlayingEvent.Started].
     * No-op with no loaded detail.
     */
    private fun publishNowPlayingMeta() {
        val state = _sessionState.value
        val detail = state.mediaDetail ?: return
        val durationTicks = state.currentMediaSource?.runTimeTicks?.takeIf { it > 0 }
            ?: detail.item.runTimeTicks?.takeIf { it > 0 }
        nowPlayingReporter.publish(
            com.raulshma.jellyplay.core.data.playback.NowPlayingReporter.NowPlayingMeta(
                itemId = detail.item.id,
                title = state.title,
                subtitle = state.subtitle,
                kind = com.raulshma.jellyplay.core.data.playback.NowPlayingReporter.Kind.VIDEO,
                positionMs = lastLoadStartPositionMs,
                durationMs = durationTicks?.let { it / 10_000 },
            )
        )
    }

    /**
     * The settle choreography every load-ready transition shares — the ONE
     * spelling of it: watchdog `complete()` FIRST (it folds the final stage's
     * latency, so the snapshot after it sees the completed map), then the
     * elapsed-from-[startedAtMs] and latency snapshot, then ONE state write
     * landing [LoadPhase.Ready.Settled] (with [withSettledState]'s extras
     * folded into that same write, so a post-settle second write can never
     * publish stale state), then [publishNowPlayingMeta] reading the settled
     * state. Callers who must settle only from Loading ([onEngineReady])
     * keep that guard at the call site; the external-player arms settle
     * unconditionally, as before.
     *
     * Deliberately NOT routed here: [bindReclaimedEngine]'s bare
     * `Ready.Settled()` — a reclaim binds an already-playing engine with no
     * load lifecycle armed (no `startedAtMs`, no watchdog stage clock to
     * complete/snapshot), so there are no metrics to settle with.
     */
    private fun settleReady(
        playMethod: PlayMethod,
        playerType: PlayerType,
        startedAtMs: Long,
        withSettledState: PlayerSessionState.() -> PlayerSessionState = { this },
    ) {
        sessionLoadWatchdog.complete()
        val totalElapsed = monotonicNowMillis() - startedAtMs
        val latencies = sessionLoadWatchdog.snapshotLatencies()
        _sessionState.update { state ->
            state.copy(
                loadPhase = LoadPhase.Ready.Settled(
                    playMethod = playMethod,
                    playerType = playerType,
                    totalLoadDurationMs = totalElapsed,
                    stageLatenciesMs = latencies,
                ),
            ).withSettledState()
        }
        publishNowPlayingMeta()
    }

    /**
     * The PrimingBuffer tail both load paths share after `initializeEngine`:
     * `recordStage` BEFORE the phase write, and the no-demote guard — a READY
     * settled by the readiness watcher before this tail runs must not be
     * demoted back to priming. Deliberately NOT the shape of
     * [reloadWithEngine]'s two arms: its Loading arm is `recordStage` only
     * (no phase write) and its Failed arm restores Loading unconditionally
     * via watchdog `start()` — neither is a no-demote prime.
     */
    private fun primeBuffer(playerType: PlayerType, playMethod: PlayMethod, startedAtMs: Long) {
        sessionLoadWatchdog.recordStage("PrimingBuffer")
        _sessionState.update {
            it.copy(
                // A READY settled before this tail runs must not be demoted back to priming.
                loadPhase = if (it.loadPhase is LoadPhase.Loading) {
                    LoadPhase.Loading.PrimingBuffer(
                        startedAtMs = startedAtMs,
                        stageStartedAtMs = monotonicNowMillis(),
                        playerType = playerType,
                        playMethod = playMethod,
                    )
                } else {
                    it.loadPhase
                },
            )
        }
    }

    fun bindReclaimedEngine(engine: MediaEngine, itemId: String, detail: MediaDetail) {
        // Same stale-fetch hazard as loadMedia: a reclaimed engine for the
        // same item must not inherit the previous session's in-flight fetch.
        transcodeReasonsRefresher.cancel()
        _engine.value = engine
        activateEngine(engine)
        _sessionState.update {
            it.copy(
                currentItemId = itemId,
                mediaDetail = detail,
                title = detail.item.name,
                subtitle = buildEpisodeSubtitle(
                    seriesName = detail.item.seriesName,
                    overview = detail.item.overview,
                    seasonNumber = detail.item.seasonNumber,
                    episodeNumber = detail.item.episodeNumber,
                ),
                transcodeReasons = emptyList(),
                // Deliberately bare, NOT settleReady: a reclaim promotes an
                // already-playing engine (no loadMedia lifecycle, hence no
                // startedAtMs and no armed watchdog stage clock for this
                // bind) — there is no elapsed/latency snapshot to settle
                // with, and completing a watchdog never started for this
                // item would invent metrics. publishNowPlayingMeta below
                // still runs, as before.
                loadPhase = LoadPhase.Ready.Settled(),
            )
        }
        publishNowPlayingMeta()
    }

    /**
     * Completes stage latency tracking and lands [LoadPhase.Ready.Settled]
     * when the media engine reaches [EnginePlaybackState.READY].
     */
    fun onEngineReady(bufferedDurationMs: Long = 0L) {
        val current = _sessionState.value.loadPhase
        if (current is LoadPhase.Loading) {
            settleReady(
                playMethod = _sessionState.value.playMethod,
                playerType = lastPlayerType ?: PlayerType.EXO_PLAYER,
                startedAtMs = current.startedAtMs,
            )
        }
    }

    /**
     * The tolerant pre-load transport read behind [loadBaselinePlaybackState]:
     * an engine that cannot report a state yet (fresh instances, test
     * doubles) yields null — the watcher then keeps its plain
     * settle-on-first-terminal semantics.
     */
    private fun baselinePlaybackStateOf(eng: MediaEngine): EnginePlaybackState? =
        try {
            eng.playbackState.value
        } catch (_: Exception) {
            null
        }

    private fun armEngineReadyWatcher() {
        engineReadyJob?.cancel()
        val armed = CompletableDeferred<Unit>()
        engineWatcherArmed = armed
        engineReadyJob = scope.launch {
            try {
                val eng = _engine.value
                // A REUSED engine keeps the previous item's terminal
                // READY/ENDED until this request's first state lands (ExoPlayer's
                // reuse path deliberately leaves the transport leaf alone; mpv
                // and libVLC reset it only via async events) — the fast path's
                // old `value == READY` check settled the new load on the prior
                // item's READY. Drop exactly [loadBaselinePlaybackState], the
                // state captured JUST BEFORE eng.load, so the settlement below
                // can only fire on a state THIS load produced. A fresh engine
                // (or one that synchronously reset inside load) has a
                // non-terminal baseline, the drop is skipped, and an
                // already-READY value still settles immediately as before.
                val baseline = loadBaselinePlaybackState
                // Snapshot the per-request epoch BEFORE the handshake: the
                // moment the handshake completes, the caller may issue
                // eng.load — and on an unconfined dispatcher that resume even
                // nests INSIDE the completion call below — so the pre-request
                // value must be captured before the request can bump it.
                val armedAtEpoch = (eng as? LoadEpochEngine)?.loadEpoch?.value
                // Handshake BEFORE any suspension: the moment this completes,
                // the caller may issue eng.load, so the baseline-drop wait
                // below must be entered before the request can emit.
                armed.complete(Unit)
                if (eng == null) return@launch
                if (baseline == EnginePlaybackState.READY || baseline == EnginePlaybackState.ENDED) {
                    val epochFlow = (eng as? LoadEpochEngine)?.loadEpoch
                    val proofFlow = (eng as? TerminalStateProofEngine)?.terminalStateProofEpoch
                    if (epochFlow != null && armedAtEpoch != null) {
                        // Request-aware drop: the epoch bumps at eng.load entry
                        // and NEVER returns to the pre-request value, so this
                        // wait ALWAYS completes (it cannot conflate the way a
                        // repeated value can). It marks the request issued; the
                        // wait below then keeps provenance.
                        val requestEpoch = epochFlow.first { it > armedAtEpoch }
                        // Proof can shorten the grace, but a missing callback must
                        // not strand a conflated READY/ENDED until the watchdog.
                        withTimeoutOrNull(REUSED_ENGINE_BASELINE_GRACE_MS) {
                            if (proofFlow == null) {
                                eng.playbackState.first { it != baseline }
                            } else {
                                combine(eng.playbackState, proofFlow) { state, provenEpoch ->
                                    state != baseline || provenEpoch == requestEpoch
                                }.first { it }
                            }
                        }
                    } else {
                        // Engines without the epoch capability (NoOpEngine,
                        // bare test doubles): the value-based departure wait.
                        eng.playbackState.first { it != baseline }
                    }
                }
                eng.playbackState.first { it == EnginePlaybackState.READY || it == EnginePlaybackState.ENDED }
                onEngineReady()
            } catch (_: Exception) {
                // Ignore cancellation
            } finally {
                // The caller's await must never hang — including the no-engine
                // exit and a cancel racing a failLoad/release.
                armed.complete(Unit)
            }
        }
    }

    /**
     * Suspends until the session's active load settles on [LoadPhase.Ready]
     * or fails into [LoadPhase.Failed]. The wait's own expiry CANNOT return a
     * still-[LoadPhase.Loading] phase: a timeout with the engine able to
     * become Ready later would leave the gate's caller with a live engine and
     * an armed readiness watcher and nobody left to complete the load — the
     * expiry terminates the attempt through [timeoutLoad] instead (fail +
     * engine stop, the PrimingBuffer watchdog's terminal semantics), so
     * media-session creation, playback-start reporting and tracking are never
     * silently skipped for a load that is dead, and never raced by a late
     * READY for one that timed out.
     */
    suspend fun awaitLoadReadyOrFailed(timeoutMs: Long = primingTimeoutMs()): LoadPhase {
        val settled = withTimeoutOrNull(timeoutMs) {
            _sessionState.map { it.loadPhase }.first { it !is LoadPhase.Loading }
        }
        if (settled != null) return settled
        failStalledLoad()
        return _sessionState.value.loadPhase
    }

    /**
     * Convenience overload for [VideoPlayerViewModel.initializeInternal] and
     * [VideoPlayerViewModel.loadCinemaIntro]: delegates to [loadMedia] with a
     * [PlaybackSource.Auto].
     */
    suspend fun loadMedia(
        itemId: String,
        mediaSourceId: String?,
        startPositionTicks: Long,
        preHydratedAgg: VideoPlayerAggregate? = null,
        preResolvedPerformance: ResolvedPerformanceProfile? = null,
    ) {
        loadMedia(
            PlaybackSource.Auto(itemId, mediaSourceId),
            startPositionTicks,
            preHydratedAgg,
            preResolvedPerformance,
        )
    }

    /**
     * Unified media loader. Dispatches to [loadOffline] or [loadOnline] based
     * on the resolved [PlaybackSource]. The [PlaybackSource.Auto] variant is
     * resolved via [PlaybackSource.Auto.resolve] using the downloads DB,
     * the offline-source preference and the live network status: a usable
     * download wins by default, or serves offline mode; `PREFER_STREAMING`
     * streams the server copy instead while the device is online.
     *
     * The completed-download predicate is owned by
     * [PlaybackSourceResolver.resolveUsableDownload] (the shared core routine
     * every call-site converges on); here it doubles as the Auto resolution
     * input and the metadata source for [loadOffline]. `Auto.resolve` then
     * maps a non-null download → Offline, null → Online.
     */
    suspend fun loadMedia(
        source: PlaybackSource,
        startPositionTicks: Long,
        preHydratedAgg: VideoPlayerAggregate? = null,
        preResolvedPerformance: ResolvedPerformanceProfile? = null,
    ) {
        val itemId = source.itemId
        // Kill any in-flight reasons fetch up front: reloading the *same*
        // item (watch-again, offline switch) would let the old fetch's
        // isCurrent guard pass and land the previous session's reasons in
        // the fresh session before the resolve path re-arms or clears them.
        transcodeReasonsRefresher.cancel()
        sidecarCatchUpJob?.cancel()
        engineReadyJob?.cancel()
        val startMs = monotonicNowMillis()
        sessionLoadWatchdog.start("Preparing")
        lastLoadStartPositionMs = startPositionTicks / 10_000
        _sessionState.update { it.copy(currentItemId = itemId, loadPhase = LoadPhase.Loading.Preparing(startMs)) }

        // Only Auto and Offline sources consult the download row; force-stream
        // (PlaybackSource.Online) skips the DB + filesystem lookup entirely.
        val download = if (source is PlaybackSource.Online) {
            null
        } else {
            playbackSourceResolver.resolveUsableDownload(itemId)
        }

        // Reuse the caller's hydrated aggregate when provided (avoiding
        // back-to-back aggregateRaw.first() snapshots inside one load spine);
        // direct callers without one still await the hydrated DataStore value.
        val hydratedAgg = preHydratedAgg ?: aggregateStore.aggregateRaw.first()
        // Reuse the pipeline's single resolve only when it still matches the
        // hydrated preference; a timeout fallback or live change re-resolves.
        val resolvedPerformance = preResolvedPerformance
            ?.takeIf { it.requested == hydratedAgg.playback.videoPerformanceProfile }

        val resolved = when (source) {
            is PlaybackSource.Auto -> {
                // The Auto resolution consults the offline-source preference
                // (prefer the stored download vs stream whenever online) and
                // the live network status — the same flow the offline gate
                // below reads, so the two agree on "is the server reachable".
                val preference = hydratedAgg.playback.offlinePlaybackPreference
                source.resolve(
                    download = download,
                    online = offlineModeManager.networkStatus.value.hasNetwork,
                    offlinePlaybackPreference = preference,
                )
            }
            is PlaybackSource.Offline -> source
            is PlaybackSource.Online -> source
        }

        // Offline gate: an Online-resolved item cannot play without the server.
        // Fail fast with feedback instead of dead-airing through every network
        // stage's timeout. Offline (download) sources are unaffected —
        // that is exactly the path offline mode exists for.
        // KMP seam: compose-resources' suspend resolver replaces
        // context.getString (loadMedia is suspend).
        if (resolved is PlaybackSource.Online && offlineModeManager.isOffline) {
            failLoad(getString(Res.string.player_video_error_offline_stream))
            return
        }

        when (resolved) {
            is PlaybackSource.Offline -> loadOffline(
                itemId = itemId,
                download = download,
                downloadPath = resolved.downloadPath,
                startPositionTicks = startPositionTicks,
                agg = hydratedAgg,
                resolvedPerformance = resolvedPerformance,
            )
            is PlaybackSource.Online -> loadOnline(
                itemId = itemId,
                mediaSourceId = resolved.mediaSourceId,
                startPositionTicks = startPositionTicks,
                agg = hydratedAgg,
                resolvedPerformance = resolvedPerformance,
            )
            is PlaybackSource.Auto -> error("PlaybackSource.Auto must be resolved before dispatch")
        }
    }

    /**
     * Fail a load: land the [LoadPhase.Failed] outcome and surface the reason
     * to the user. Every [loadMedia] failure path converges here so the state
     * write and the feedback emission cannot drift apart.
     *
     * Declared fix (v0.11.10 cohort): the former write put [message] into
     * [PlayerSessionState.title] — the projector mirrors `title` into
     * uiState unguarded, so the error text rendered as the media title in the
     * player chrome, tripped the pause-details `hasDetails` gate (the message
     * is non-blank), and leaked into screenshot filenames. The reason now
     * lives ONLY in [LoadPhase.Failed.message] + the message bus; `title`
     * keeps whatever the item metadata had (blank for a never-resolved item).
     */
    private fun failLoad(message: String, notify: Boolean = true) {
        val current = _sessionState.value.loadPhase
        val startMs = (current as? LoadPhase.Loading)?.startedAtMs ?: monotonicNowMillis()
        val failedStage = (current as? LoadPhase.Loading)?.stageName
        val elapsed = monotonicNowMillis() - startMs
        sessionLoadWatchdog.cancel()
        engineReadyJob?.cancel()
        _sessionState.update { it.copy(loadPhase = LoadPhase.Failed(message = message, failedStage = failedStage, totalElapsedMs = elapsed)) }
        if (notify) userMessageBus.error(message)
    }

    private suspend fun loadOffline(
        itemId: String,
        download: com.raulshma.jellyplay.core.model.DownloadItem?,
        downloadPath: String,
        startPositionTicks: Long,
        agg: VideoPlayerAggregate,
        resolvedPerformance: ResolvedPerformanceProfile? = null,
    ) {
        val localFile = java.io.File(downloadPath).takeIf { it.exists() }
        if (localFile == null) {
            // The file vanished after resolution — surface an error rather
            // than silently falling back online (callers that want fallback
            // should use [PlaybackSource.Auto]). Converges on [failLoad] like
            // every other failure path: the former inline arm wrote the
            // message into `title` only (the reason leaked into the chrome as
            // the media title) and never reached the message bus, so no error
            // dialog ever explained the dead air.
            // KMP seam: compose-resources' suspend resolver
            // replaces context.getString (loadOffline is already suspend).
            failLoad(getString(Res.string.player_video_error_offline_file_missing))
            return
        }

        val offlineItem = offlineRepository.getOfflineItem(itemId)
        val title = offlineItem?.name ?: download?.name ?: itemId
        val subtitle = buildEpisodeSubtitle(
            seriesName = offlineItem?.seriesName,
            overview = offlineItem?.overview,
            seasonNumber = offlineItem?.seasonNumber,
            episodeNumber = offlineItem?.episodeNumber,
        )
        val url = fileUriString(localFile)

        var runTimeTicks = offlineItem?.runTimeTicks
        if (runTimeTicks == null || runTimeTicks <= 0L) {
            //  seam: the MediaMetadataRetriever read moved behind
            // OfflineMediaProbe (androidMain actual runs it verbatim).
            val extractedDurationMs = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                offlineMediaProbe.extractDurationMs(localFile.absolutePath)
            }
            if (extractedDurationMs != null && extractedDurationMs > 0) {
                runTimeTicks = extractedDurationMs * 10_000
            }
        }

        // Resolve the real container so ExoPlayer gets the right MIME type and
        // selects the correct extractor. Precedence:
        //   1. Container persisted at download time (new downloads).
        //   2. Magic-byte sniffing fallback (legacy downloads whose on-disk
        //      extension was hardcoded to .mp4 even when the bytes are MKV/TS/...).
        // Without this, MKV-in-.mp4 hangs ExoPlayer silently in STATE_BUFFERING
        // with no error dialog (only MPV plays, because libavformat sniffs content).
        val containerHint = download?.container
            ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                sniffDownloadedContainer(localFile)
            }
        val mimeHint = containerHint?.let { offlineMediaProbe.mapContainerToMime(it) }

        _sessionState.update {
            it.copy(
                title = title,
                subtitle = subtitle,
                playMethodString = "Offline",
                playMethod = PlayMethod.DIRECT_PLAY,
                transcodeReasons = emptyList(),
                streamUrl = url,
            )
        }

        val playerType = agg.playback.preferredPlayer

        // Build the session detail through the canonical offline adapter
        // (toMediaDetail) so every persisted field — chapters, provider ids,
        // external urls, cast, taglines, critic rating — flows exactly as it
        // does online. Falls back to a bare-detail MediaDetail when only the
        // download row (no offline_media metadata) is present. runTimeTicks is
        // overridden with the locally-extracted value so seek/duration math
        // matches the actual file. mediaSources stays empty on both paths
        // (toMediaDetail maps it null and the bare default is emptyList)
        // because the offline track-restore ladder depends on it (see
        // refreshMediaDetail).
        val detail = (offlineItem?.toMediaDetail() ?: MediaDetail(
            item = MediaItem(
                id = itemId,
                name = title,
                mediaType = download?.mediaType ?: MediaType.UNKNOWN,
            ),
        )).let { base ->
            base.copy(item = base.item.copy(runTimeTicks = runTimeTicks))
        }

        val startMs = (sessionState.value.loadPhase as? LoadPhase.Loading)?.startedAtMs ?: monotonicNowMillis()
        if (playerType == PlayerType.EXTERNAL) {
            // Per-site extras (the online arm has none): the offline detail +
            // flag fold into the settle's own write so the publish inside
            // settleReady reads them — no second settle spelling.
            settleReady(
                playMethod = PlayMethod.DIRECT_PLAY,
                playerType = playerType,
                startedAtMs = startMs,
            ) {
                copy(mediaDetail = detail, isOffline = true)
            }
            return
        }

        sessionLoadWatchdog.recordStage("InitializingEngine")
        _sessionState.update {
            it.copy(
                mediaDetail = detail,
                isOffline = true,
                loadPhase = LoadPhase.Loading.InitializingEngine(
                    startedAtMs = startMs,
                    stageStartedAtMs = monotonicNowMillis(),
                    playerType = playerType,
                    playMethod = PlayMethod.DIRECT_PLAY,
                    streamUrl = url,
                ),
            )
        }

        // The #198 regression: this call is the ONLY thing that builds the
        // engine and issues the PlaybackRequest for a downloaded item —
        // dropping it (as the persisted-subtitle refactor did in v0.11.9)
        // leaves the session "Ready" with dead air: no eng.load(), a null
        // lastPlaybackRequest (so reloadWithEngine/addExternalSubtitle
        // no-op forever), and engine switching can never recover. It also
        // re-attaches the provider-sourced subtitles (OpenSubtitles/Wyzie)
        // persisted for this item in the streaming-subtitle store:
        // `SubtitleManager` always writes provider downloads there
        // regardless of online/offline playback, so offline (downloaded)
        // media must restore them too — otherwise a subtitle downloaded
        // once vanishes on reopen. persistedSubtitleStreams=null is the
        // offline semantic: no server stream list exists to reconcile
        // deletion against, so every persisted entry reloads.
        initializeEngine(
            playerType = playerType,
            detail = detail,
            source = null,
            url = url,
            startPositionTicks = startPositionTicks,
            agg = agg,
            mimeType = mimeHint,
            persistedSubtitleStreams = null,
            resolvedPerformance = resolvedPerformance,
        )

        // Attach external subtitles bundled with the download (offline subs).
        // AFTER initializeEngine: the sidecar gate reads the live engine's
        // capabilities (bitmap subs are mpv-only) and attaches through the
        // live engine, both of which need the request loaded above.
        sessionSubtitleSources.loadOfflineSubtitles(itemId, downloadPath)

        // Best-effort catch-up for sidecar subtitles added on the server AFTER
        // the download was made: the bundle is a download-time snapshot,
        // so a newly added .srt never reached it, and offline sessions (empty
        // server streams, engine-tracks-only picker) would never show it. When
        // the server is reachable, re-fetch the detail in the background and
        // side-load every external stream not already attached — bundled subs
        // dedupe by their `offline:{index}` id inside attachNewSubtitleStreams.
        // Deliberately background: offline playback must start instantly, and
        // the tracks pop in when the fetch lands. This never publishes server
        // streams into session state — the offline track-restore ladder depends
        // on `mediaStreams` staying empty (see refreshMediaDetail).
        if (!offlineModeManager.isOffline) {
            sidecarCatchUpJob = scope.launch {
                val detail = detailFeed.getMediaDetail(itemId, force = true).getOrNull()
                // The session may have moved on (item switch, release) while the
                // fetch was in flight — attachNewSubtitleStreams re-checks the
                // item id, but skip the work entirely when it is no longer ours.
                if (detail != null && _sessionState.value.currentItemId == itemId) {
                    sessionSubtitleSources.attachNewSubtitleStreams(detail)
                }
            }
        }

        // The engine may still be IDLE/buffering at this point: mirror
        // loadOnline's tail — publish the PrimingBuffer stage; the readiness
        // watcher armed in initializeEngine (before eng.load, so no READY
        // this request emits can be lost to StateFlow conflation) settles
        // the load when the engine reaches READY. The external-player
        // hand-off above keeps its synchronous settle.
        primeBuffer(playerType = playerType, playMethod = PlayMethod.DIRECT_PLAY, startedAtMs = startMs)
    }

    // ── Next-episode warm resolve ────────────────────────────────────────────

    /**
     * Single-slot warm resolve behind the Up-Next card (the autoplay handoff).
     * While the card is visible, [warmNextEpisode] pre-runs the next item's
     * media-detail and segments fetches through the same repository caches
     * [loadOnline] reads (their cost lands during the countdown, not after),
     * and stores the PlaybackInfo resolution for single-consume reuse in
     * [loadOnline] — removing the server round-trips from the
     * episode-to-episode switch. Engine-agnostic: mpv/VLC ride the same
     * pipeline. Byte pre-caching stays out of THIS slot's scope (the resolve
     * is still metadata-only); the settled resolution is mirrored through
     * [warmNextStream] so the ViewModel can pre-warm the next item's first
     * bytes into the stream cache on its own trigger.
     *
     * One slot, keyed by item: a new warm call replaces the previous one.
     * The stored resolution is consumed only when the freshly-built
     * [PlaybackResolveRequest] equals the warmed one — any input drift
     * (bitrate estimate, playback mode, player type) silently re-resolves.
     * A stale entry for an item the user never plays is harmless: it is
     * overwritten by the next warm call and never read otherwise.
     */
    private var warmNextJob: Job? = null
    private var warmNextItemId: String? = null
    private var warmNextResolution: Pair<PlaybackResolveRequest, PlaybackResolution>? = null

    /**
     * The slot's settled resolution, mirrored as a [WarmNextStream] snapshot
     * for the ViewModel's byte pre-warm (the resolve itself stays
     * single-consume for the advance — this mirror is read-only and never
     * consumed). Cleared wherever the slot clears: a new warm target, a
     * resolve miss, and the advance's single-consume take (the handover —
     * the real load owns the item from there).
     */
    private val _warmNextStream = MutableStateFlow<WarmNextStream?>(null)
    val warmNextStream: StateFlow<WarmNextStream?> = _warmNextStream.asStateFlow()

    fun warmNextEpisode(itemId: String) {
        if (itemId == warmNextItemId) return
        warmNextJob?.cancel()
        warmNextItemId = itemId
        warmNextResolution = null
        _warmNextStream.value = null
        warmNextJob = scope.launch { warmNextNow(itemId) }
    }

    private suspend fun warmNextNow(itemId: String) {
        // Detail + segments warm through the repository's own per-item caches
        // (single-flight detail read, session-scoped segments cache), so the
        // warming call is the exact call loadOnline/fetchMediaSegments make —
        // they hit the warm entries with no integration.
        val detail = detailFeed.getMediaDetail(itemId, force = false).getOrNull()
        // A → B → A can reuse the item ID while the first A is still returning.
        currentCoroutineContext().ensureActive()
        if (detail == null) {
            // Offline miss / vanished item: drop the slot so a later trigger
            // can re-attempt, and stay silent (autoplay re-resolves anyway).
            if (warmNextItemId == itemId) {
                warmNextItemId = null
                _warmNextStream.value = null
            }
            return
        }
        if (warmNextItemId != itemId) return
        coroutineScope {
            // The segments fetch has no dependency on the resolve request:
            // start it as soon as detail succeeds, in parallel with caps and
            // PlaybackInfo, and only join it at the end so the resolution is
            // still published as soon as it lands. Failures are carried in
            // the Result for the session's normal segment consumer.
            val segmentsDeferred = async { playbackRepository.getMediaSegments(itemId) }

            val agg = aggregateStore.aggregateRaw.first()
            val source = detail.preferredMediaSource(
                getPreferredMediaSourceId(itemId, detail.item.seriesId),
            )
            // The auto-advance path always starts at 0.
            val request = buildResolveRequest(itemId, source, startTimeTicks = 0L, agg = agg)
            val resolution = playbackRepository.resolvePlayable(request)
            ensureActive()
            // A replacement warm target cancels this job; the guard keeps a
            // non-cancellable/racing resolve from writing into the new slot.
            if (warmNextItemId != itemId) {
                segmentsDeferred.cancel()
                return@coroutineScope
            }
            warmNextResolution = request to resolution
            // Publish the byte-warm snapshot: the same play-method fold the live
            // path applies (Resolved rides as-is; StaticFallback is the client-
            // built direct URL, i.e. the DIRECT_PLAY default; Unplayable clears).
            when (resolution) {
                is PlaybackResolution.Resolved -> _warmNextStream.value = WarmNextStream(
                    itemId = itemId,
                    streamUrl = resolution.playback.streamUrl,
                    playMethod = resolution.playback.playMethod,
                    playerType = request.playerType,
                    container = resolution.playback.container,
                )
                is PlaybackResolution.StaticFallback -> _warmNextStream.value = WarmNextStream(
                    itemId = itemId,
                    streamUrl = resolution.streamUrl,
                    playMethod = PlayMethod.DIRECT_PLAY,
                    playerType = request.playerType,
                    container = null,
                )
                PlaybackResolution.Unplayable -> _warmNextStream.value = null
            }
            segmentsDeferred.await()
        }
    }

    /** Single-consume: reuse the warmed resolution only on an exact request match. */
    private fun takeWarmResolution(request: PlaybackResolveRequest): PlaybackResolution? {
        val (warmRequest, resolution) = warmNextResolution ?: return null
        if (warmRequest != request) return null
        warmNextResolution = null
        warmNextItemId = null
        _warmNextStream.value = null
        return resolution
    }

    /**
     * One builder for the resolve request, called by both the warm slot and
     * the live path — the warm hit is an exact-equality guard, so the two
     * sites must never drift apart on how the request is shaped.
     *
     * The stream caps ride the §5.7 profile ceiling
     * ([PlaybackCapResolver.forPersistedQuality]): the quality/bitrate ladder
     * is unchanged (the cellular tier on metered connections, the wifi tier
     * otherwise; the server host's #19 home-tier split), with the
     * performance-profile tier min-folded on top — the stricter value wins,
     * nothing is ever raised.
     */
    private suspend fun buildResolveRequest(
        itemId: String,
        source: MediaSource?,
        startTimeTicks: Long,
        agg: VideoPlayerAggregate,
        resolvedPerformance: ResolvedPerformanceProfile? = null,
    ): PlaybackResolveRequest {
        val caps = persistedQualityCaps(agg.playback.playbackMode, agg, resolvedPerformance)
        return PlaybackResolveRequest(
            itemId = itemId,
            mediaSourceId = source?.id ?: "",
            startTimeTicks = startTimeTicks,
            maxStreamingBitrateBits = caps.maxBitrate,
            maxVideoHeight = caps.maxHeight,
            mode = agg.playback.playbackMode,
            playerType = agg.playback.preferredPlayer,
            staticFallbackLiveStreamId = source?.liveStreamId,
        )
    }

    /**
     * The pure host parse of the session's server URL — the #19 input to the
     * bitrate resolution (a LOCAL host honours the home tier). One read for
     * every resolve path so they cannot drift.
     */
    private fun sessionServerHost(): String? =
        com.raulshma.jellyplay.core.model.serverHostOf(playbackIdentity.serverUrl())

    // ── The §5.7 profile-ceiling resolve helpers ─────────────────────────────
    //
    //    Every resolve path resolves the effective profile ONCE with a
    //    bounded wait, then folds the caps through the pure
    //    [PlaybackCapResolver.applyProfileCeiling]. On timeout the base
    //    caps re-fold over the resolver's WARMED tuning (the AUTO/MEDIUM
    //    seed) — playback proceeds, never wedged on a pathological probe.

    /**
     * The persisted-quality caps (the default path): the full
     * [com.raulshma.jellyplay.core.data.playback.AdaptiveBitrateManager]
     * fold (home tier on a LOCAL host, data saver, metered ceiling, manual
     * bandwidth) + the active wifi/cellular quality tier, with the profile
     * ceiling min-folded on top.
     */
    private suspend fun persistedQualityCaps(
        mode: PlaybackMode,
        agg: VideoPlayerAggregate,
        resolvedPerformance: ResolvedPerformanceProfile? = null,
    ): PlaybackCaps =
        withTimeoutOrNull(PROFILE_RESOLVE_TIMEOUT_MS) {
            playbackCapResolver.forPersistedQuality(sessionServerHost(), mode, resolvedPerformance)
        } ?: playbackCapResolver.applyProfileCeiling(
            // The timeout fallback: identical base inputs, warmed tuning.
            baseBitrate = adaptiveBitrateManager.resolveEffectiveMaxBitrate(sessionServerHost()),
            baseHeight = adaptiveBitrateManager.effectiveQuality(
                agg.playback.streamingQuality,
                agg.playback.cellularStreamingQuality,
            ).maxHeight,
            tuning = videoPerformanceResolver.resolved.value.tuning,
            mode = mode,
        )

    /**
     * The user-quality caps (the in-player quality reload): the quality's
     * own ladder — deliberately NOT the home tier (§5.7's last paragraph:
     * the user just picked an explicit quality; the home tier is a persisted
     * preference for the default path) — with the profile ceiling on top.
     */
    private suspend fun userQualityCaps(
        quality: com.raulshma.jellyplay.core.model.StreamingQuality,
        mode: PlaybackMode,
    ): PlaybackCaps = withTimeoutOrNull(PROFILE_RESOLVE_TIMEOUT_MS) {
        playbackCapResolver.forUserQuality(quality, sessionServerHost(), mode)
    } ?: playbackCapResolver.applyProfileCeiling(
        baseBitrate = adaptiveBitrateManager.resolveMaxBitrate(quality),
        baseHeight = quality.maxHeight,
        tuning = videoPerformanceResolver.resolved.value.tuning,
        mode = mode,
    )

    /**
     * The effective profile for the engine/request builds: bounded resolve,
     * warmed fallback. The engine-config fold (§5.8) and the request plan's
     * buffer ceiling + AUTO-mode bitrate (§5.7/§5.9) both read this. The
     * profile is passed EXPLICITLY from the caller's aggregate snapshot (the
     * same one the request builds from) — one consistent read per load, not
     * the resolver's own store point-read.
     */
    private suspend fun resolvedProfileOrWarmed(agg: VideoPlayerAggregate): ResolvedPerformanceProfile =
        withTimeoutOrNull(PROFILE_RESOLVE_TIMEOUT_MS) {
            videoPerformanceResolver.resolve(agg.playback.videoPerformanceProfile)
        }
            ?: videoPerformanceResolver.resolved.value

    private suspend fun loadOnline(
        itemId: String,
        mediaSourceId: String?,
        startPositionTicks: Long,
        agg: VideoPlayerAggregate,
        resolvedPerformance: ResolvedPerformanceProfile? = null,
    ) {
        val startMs = (sessionState.value.loadPhase as? LoadPhase.Loading)?.startedAtMs ?: monotonicNowMillis()
        sessionLoadWatchdog.recordStage("FetchingMetadata")
        _sessionState.update {
            it.copy(loadPhase = LoadPhase.Loading.FetchingMetadata(startMs, monotonicNowMillis(), itemId))
        }

        val detailResult = detailFeed.getMediaDetail(itemId, force = false)
        val detail = detailResult.getOrElse {
            // Surface the failure rather than leaving the user staring
            // at a "loading" veil that has lifted over nothing.
            // KMP seam: compose-resources' suspend resolver replaces
            // context.getString (loadOnline is suspend).
            failLoad(getString(Res.string.player_video_error_loading_media))
            return
        }

        val warmHit = warmNextResolution?.first?.itemId == itemId
        sessionLoadWatchdog.recordStage("ResolvingStream")
        _sessionState.update {
            it.copy(
                loadPhase = LoadPhase.Loading.ResolvingStream(
                    startedAtMs = startMs,
                    stageStartedAtMs = monotonicNowMillis(),
                    itemId = itemId,
                    mediaSourceId = mediaSourceId,
                    isWarmHit = warmHit,
                ),
            )
        }

        val source = if (mediaSourceId != null) {
            detail.mediaSources.find { it.id == mediaSourceId }
        } else {
            // Preferred-version memory: the item/series row's remembered
            // source wins before the plain first-sources fallback. A stale
            // id (version merged away server-side) falls through silently.
            detail.preferredMediaSource(getPreferredMediaSourceId(itemId, detail.item.seriesId))
        }
        val streams = source?.mediaStreams ?: emptyList()

        val playerType = agg.playback.preferredPlayer

        // Consult the PlaybackInfo endpoint so the server decides Direct
        // Play / Direct Stream / Transcode based on the device profile and
        // the user's PlaybackMode. One repository member owns the whole
        // ladder now: when the server cannot resolve a playable method, the
        // request falls through to the static direct URL with the
        // DIRECT_PLAY default (preserving the historical behaviour for
        // non-conforming sources).
        val resolveRequest = buildResolveRequest(
            itemId = itemId,
            source = source,
            startTimeTicks = startPositionTicks,
            agg = agg,
            resolvedPerformance = resolvedPerformance,
        )
        // Warm-slot first (the Up-Next card pre-resolved this exact request
        // during the countdown); any input drift falls through to the live
        // resolve, so this is never a correctness rung — only a latency one.
        val resolution = takeWarmResolution(resolveRequest)
            ?: playbackRepository.resolvePlayable(resolveRequest)
        // Resolved rides as-is; StaticFallback is the fold above; Unplayable
        // is a live-only miss and cannot reach a request without a
        // liveStreamOption — the empty sentinel keeps the type exhaustive.
        val resolved = (resolution as? PlaybackResolution.Resolved)?.playback
        val url = resolved?.streamUrl
            ?: (resolution as? PlaybackResolution.StaticFallback)?.streamUrl
            ?: ""
        val playMethod = resolved?.playMethod ?: PlayMethod.DIRECT_PLAY

        sessionLoadWatchdog.recordStage("InitializingEngine")
        _sessionState.update {
            it.copy(
                title = detail.item.name,
                subtitle = buildEpisodeSubtitle(
                    seriesName = detail.item.seriesName,
                    overview = detail.item.overview,
                    seasonNumber = detail.item.seasonNumber,
                    episodeNumber = detail.item.episodeNumber,
                ),
                mediaDetail = detail,
                currentMediaSource = source,
                mediaStreams = streams,
                playMethodString = playMethod.displayName(),
                playMethod = playMethod,
                isDirectPlayForced = agg.playback.playbackMode == PlaybackMode.FORCE_DIRECT_PLAY,
                playSessionId = resolved?.playSessionId,
                streamUrl = url,
                loadPhase = LoadPhase.Loading.InitializingEngine(
                    startedAtMs = startMs,
                    stageStartedAtMs = monotonicNowMillis(),
                    playerType = playerType,
                    playMethod = playMethod,
                    streamUrl = url,
                ),
            )
        }
        scheduleTranscodeReasonsRefresh(itemId, playMethod)

        if (playerType == PlayerType.EXTERNAL) {
            settleReady(
                playMethod = playMethod,
                playerType = playerType,
                startedAtMs = startMs,
            )
            return
        }

        initializeEngine(
            playerType = playerType,
            detail = detail,
            source = source,
            url = url,
            startPositionTicks = startPositionTicks,
            agg = agg,
            playMethod = playMethod,
            // Re-attach subtitles previously saved from an external provider
            // (OpenSubtitles/Wyzie) for this streaming item. These persist
            // across replays on-device, so a subtitle downloaded once (even
            // offline) is available on the next playback without a server
            // round-trip.
            persistedSubtitleStreams = streams,
            resolvedPerformance = resolvedPerformance,
        )

        primeBuffer(playerType = playerType, playMethod = playMethod, startedAtMs = startMs)
    }

    private suspend fun initializeEngine(
        playerType: PlayerType,
        detail: MediaDetail,
        source: MediaSource?,
        url: String,
        startPositionTicks: Long,
        agg: VideoPlayerAggregate,
        playMethod: PlayMethod = PlayMethod.DIRECT_PLAY,
        mimeType: String? = null,
        /** The server stream list the persisted provider subs reconcile against (null offline). */
        persistedSubtitleStreams: List<MediaStream>? = null,
        resolvedPerformance: ResolvedPerformanceProfile? = null,
    ) {
        // Reuse the live engine when the player type is unchanged (the common
        // binge-watch/autoplay case): every engine's load() resets per-item
        // state, and ExoPlayerEngine fast-paths an unchanged-config load with
        // setMediaItem+prepare instead of a full teardown/rebuild — keeping the
        // media-session wiring and audio-effect chain attached and avoiding a
        // rebuffer at every episode boundary. First creation, an engine
        // switch, or a released engine takes the release+create path.
        val existingEngine = _engine.value
        val eng = if (existingEngine != null && playerType == lastPlayerType) {
            existingEngine
        } else {
            createReplacementEngine(playerType)
        }
        // §5.8: reuse the pipeline's single resolve for this load when it
        // still matches the aggregate snapshot; direct loads and preference
        // drift keep the bounded resolve path, so the config fold, the
        // AUTO-mode bitrate cap and the §5.9 buffer ceiling still agree.
        val performanceProfile = resolvedPerformance
            ?.takeIf { it.isReusableFor(agg.playback.videoPerformanceProfile, videoPerformanceResolver) }
            ?: resolvedProfileOrWarmed(agg)
        adoptEngine(
            playerType = playerType,
            eng = eng,
            agg = agg,
            itemId = detail.item.id,
            playbackSpeed = agg.videoPlayer.videoDefaultSpeed,
            performanceTuning = performanceProfile.tuning,
        )

        val externalSubtitles = sessionSubtitleSources.buildExternalSubtitles(detail, source, playMethod)

        // Persisted provider subtitles (OpenSubtitles/Wyzie). On ExoPlayer they
        // ride the INITIAL request: its per-sub side-load path rebuilds the
        // media (setMediaItem + prepare) after the first prepare, once per sub,
        // discarding the buffered ranges each time. Engines with a cheap
        // incremental side-load (mpv sub-add, libVLC addSlave) keep it — and
        // must, because libVLC's side-loaded-id registration is diff-based
        // against the post-start track list and cannot pair load-time slaves
        // without misregistering concurrently surfacing embedded tracks.
        val persistedSubtitles = sessionSubtitleSources.loadStreamingSubtitles(
            itemId = detail.item.id,
            currentStreams = persistedSubtitleStreams,
        )
        val mergedExternalSubtitles = if (playerType == PlayerType.EXO_PLAYER) {
            val knownUrls = externalSubtitles.mapTo(HashSet()) { it.url }
            externalSubtitles + persistedSubtitles
                .filter { it.url !in knownUrls }
                .distinctBy { it.url }
        } else {
            externalSubtitles
        }

        val artworkUri = artworkUrls.poster(detail.item, maxWidth = 300)

        // The 20-field request as one pure fold (the MpvLoadOptionsPlan
        // precedent, PlaybackRequestPlan.kt): header/token resolution, the
        // language-rule resolution with its subtitle-disabled fallback, the
        // AUTO-mode profile-capped bitrate, the §5.9 buffer sizing and the
        // engineSpecific payload are the plan's; the impure projections (the
        // identity reads, the side-loaded subtitle set, the capped-bitrate
        // source) arrive as plain inputs, captured once per request exactly
        // as the inline form read them.
        val request = PlaybackRequestPlan.of(
            PlaybackRequestPlan.Inputs(
                url = url,
                startPositionTicks = startPositionTicks,
                playMethod = playMethod,
                mimeType = mimeType,
                detail = detail,
                agg = agg,
                streams = _sessionState.value.mediaStreams,
                externalSubtitles = mergedExternalSubtitles,
                artworkUri = artworkUri,
                serverUrl = playbackIdentity.serverUrl(),
                token = playbackIdentity.accessToken(),
                clientTls = playbackIdentity.clientTls(),
                authorizationHeader = playbackIdentity::authorizationHeader,
                // §5.7: the profile-capped effective bitrate — the same
                // min-fold the resolve request carries (network/user cap ∨
                // profile cap; the plan still gates it to AUTO mode, the
                // forced-mode bypass is deliberate).
                resolvedMaxBitrate = playbackCapResolver.applyProfileCeiling(
                    baseBitrate = adaptiveBitrateManager.resolveEffectiveMaxBitrate(sessionServerHost()),
                    baseHeight = null,
                    tuning = performanceProfile.tuning,
                    mode = agg.playback.playbackMode,
                ).maxBitrate,
                performanceTuning = performanceProfile.tuning,
            ),
        )

        maybeNotifyVlcClientCertificateUnsupported(playerType)
        lastPlaybackRequest = request
        loadBaselinePlaybackState = baselinePlaybackStateOf(eng)
        // Arm the readiness watcher BEFORE eng.load: the watcher must be
        // subscribed to playbackState before the request can emit so no READY
        // this load produces — including one landing while a caller's
        // offline subtitle loading suspends after initializeEngine — can be
        // missed by StateFlow conflation. The baseline snapshot above still
        // discounts a previous item's terminal READY/ENDED on a reused engine.
        // Arming alone only QUEUES the watcher; the handshake await below
        // holds the request until the subscription is real (see
        // [engineWatcherArmed]) — a cached same-engine load can otherwise run
        // its whole BUFFERING→READY ladder before the watcher's first
        // dispatch, and the conflated-away intermediate would park the
        // baseline drop on the prior item's READY forever.
        armEngineReadyWatcher()
        engineWatcherArmed.await()
        eng.load(request)

        // Non-Exo engines keep the incremental side-load path, post-load as
        // before (see the merge note above).
        if (playerType != PlayerType.EXO_PLAYER) {
            persistedSubtitles.forEach { addExternalSubtitle(it) }
        }
    }

    /**
     * LibVLC's Android TLS-client-cert support is unreliable, so a
     * client certificate is DOCUMENTED-unsupported on the VLC engine. When
     * one is active and VLC was selected, surface a one-time (per session
     * manager) informational notice recommending ExoPlayer/mpv — playback is
     * NOT blocked (the server decides whether the certificate-less
     * connection lives).
     */
    private fun maybeNotifyVlcClientCertificateUnsupported(playerType: PlayerType) {
        if (playerType != PlayerType.LIBVLC || vlcClientCertNoticeShown) return
        if (playbackIdentity.clientTls() == null) return
        vlcClientCertNoticeShown = true
        userMessageBus.info(PlayerVideoMessage.VlcClientCertUnsupported)
    }

    /** See [maybeNotifyVlcClientCertificateUnsupported]. */
    private var vlcClientCertNoticeShown = false

    private fun resolveEngineConfig(
        playerType: PlayerType,
        agg: VideoPlayerAggregate,
    ): EngineSpecificConfig? = when (playerType) {
        PlayerType.MPV -> agg.engine.mpvConfig
        PlayerType.LIBVLC -> agg.engine.libVlcConfig
        PlayerType.EXO_PLAYER -> agg.engine.exoPlayerConfig
        PlayerType.EXTERNAL -> null
    }

    /**
     * The release-null-create half of an engine swap: releases the live engine
     * (if any) and nulls the reference BEFORE creating the replacement, so a
     * failure in create()/setup can never leave the field pointing at an
     * already-released engine. Shared by the first-creation/switch branch of
     * [initializeEngine] and [reloadWithEngine]'s unconditional swap.
     */
    private suspend fun createReplacementEngine(playerType: PlayerType): MediaEngine {
        // A stale READY/ENDED from the outgoing engine must not settle the
        // replacement's session or complete its watchdog during the
        // release/factory suspend window below.
        engineReadyJob?.cancel()
        // The OUTGOING load's watchdog schedule dies here, BEFORE the first
        // suspension: a PrimingBuffer deadline expiring mid-swap would land
        // Failed and stop() whatever engine is live at that moment — the
        // replacement itself once the factory returns. Schedule-only
        // invalidation (not cancel()): the replacement's fresh PrimingBuffer
        // ladder re-arms through recordStage at the reloadWithEngine tail,
        // which isCancelled would block, and the load's stage latencies
        // survive for the settled snapshot.
        sessionLoadWatchdog.cancelSchedule()
        try {
            _engine.value?.release()
        } finally {
            _engine.value = null
        }
        val resourcePrepJob = scope.launch {
            playerEngineFactory.isPreparingResources.collect { preparing ->
                _sessionState.update { state ->
                    val phase = state.loadPhase
                    if (phase is LoadPhase.Loading.InitializingEngine && phase.isPreparingResources != preparing) {
                        state.copy(loadPhase = phase.copy(isPreparingResources = preparing))
                    } else {
                        state
                    }
                }
            }
        }
        return try {
            playerEngineFactory.create(playerType).also { created ->
                _engine.value = created
            }
        } finally {
            resourcePrepJob.cancel()
        }
    }

    /**
     * Wires [eng] in as THE engine of the active session: lifecycle callbacks
     * re-route to it and the PiP auto-enter capability is re-armed from its
     * capabilities. The one piece of the adoption ritual that
     * [bindReclaimedEngine] shares with [adoptEngine] — it binds an engine it
     * did not create and must not reconfigure.
     */
    private fun activateEngine(eng: MediaEngine) {
        playerLifecycleManager.activeCallbacks = eng
        pipController.requestAutoEnterPip(eng.capabilities.supportsPip)
    }

    /**
     * The engine-adoption ritual shared by [initializeEngine] and
     * [reloadWithEngine]: record [playerType] as the live one, wire callbacks
     * + PiP ([activateEngine]), then push the preference-derived
     * [EngineConfig] and [playbackSpeed] into the engine before it loads.
     * [agg] is the caller's aggregate snapshot — the initial-load path awaits
     * the hydrated raw flow (a `.value` point read there would be the empty
     * cold-start default), while the reload path reads the live value — and
     * [itemId] keys the per-item video effects. [performanceTuning] is the
     * §5.8 profile ceiling folded into the engine-specific config (the
     * initial-load path resolves it per load; the reload path reads the
     * resolver's just-refreshed warmed value — its own caps helper resolved
     * moments before).
     */
    private fun adoptEngine(
        playerType: PlayerType,
        eng: MediaEngine,
        agg: VideoPlayerAggregate,
        itemId: String?,
        playbackSpeed: Float,
        performanceTuning: com.raulshma.jellyplay.core.model.VideoPerformanceTuning,
    ) {
        lastPlayerType = playerType
        activateEngine(eng)
        eng.updateConfig(
            EngineConfigBuilder.buildFromPreferences(
                agg = agg,
                mediaStreams = _sessionState.value.mediaStreams,
                itemId = itemId,
                engineSpecific = resolveEngineConfig(playerType, agg),
                performanceTuning = performanceTuning,
            )
        )
        eng.setPlaybackSpeed(playbackSpeed)
    }

    /**
     * Re-resolves playback for the current item under [mode] and reloads the
     * engine with the resulting URL at [currentPositionMs]. Used when the
     * user toggles [PlaybackMode] or [com.raulshma.jellyplay.core.model.StreamingQuality]
     * mid-playback so a switch to/from transcode swaps the underlying stream
     * without restarting the item.
     *
     * [selection] carries the currently-selected server streams into the
     * re-POST: the server bakes a single audio track into the transcoded
     * manifest and burns in image subs, so dropping the indices would silently
     * reset those choices to the server defaults. Text subs are side-loaded
     * regardless (see [SessionSubtitleSources.buildExternalSubtitles]) — for
     * them the indices are echoed for the server's DefaultSubtitleStreamIndex
     * bookkeeping; the client-side selection is restored by the track ladder.
     *
     * Returns the resolved [ResolvedPlayback] (or `null` on failure) so the
     * caller can react — e.g. fall back to transcode when a forced direct
     * play request yields no playable method.
     */
    suspend fun reloadPlayback(
        mode: PlaybackMode,
        quality: com.raulshma.jellyplay.core.model.StreamingQuality,
        currentPositionMs: Long,
        selection: MediaStreamSelection? = null,
    ): ResolvedPlayback? {
        if (_sessionState.value.currentItemId == null) return null
        // §5.7: the in-player quality reload rides the USER-quality ladder
        // (the quality's own bitrate, NOT the home tier — the user just
        // picked it) with the profile ceiling min-folded on top.
        val caps = userQualityCaps(quality, mode)
        return reresolveAndSwap(
            mode = mode,
            maxBitrate = caps.maxBitrate,
            quality = quality,
            selection = selection,
            startPositionMs = currentPositionMs,
            // The mode/quality reload owns the forced-direct-play badge: it is
            // re-evaluated from the requested mode on every re-resolve.
            markForced = true,
        )
    }

    /**
     * Reload playback for the current item at [currentPositionMs] with a new
     * audio/subtitle stream [selection]. Used when the user selects a
     * server-origin audio/subtitle track during transcoded playback
     * — mpv cannot switch audio in-place on an HLS manifest, and embedded subs
     * aren't delivered in the transcode, so the server must re-issue the
     * stream with the chosen index baked in (standard Jellyfin PlaybackInfo
     * re-POST).
     *
     * The current playback mode / quality / max-bitrate are preserved from the
     * existing session; only the stream indices change. Subtitles are rebuilt
     * via [SessionSubtitleSources.buildExternalSubtitles] so the side-loaded
     * set matches the new play method.
     */
    suspend fun reloadForStreamChange(
        selection: MediaStreamSelection,
        currentPositionMs: Long,
    ): ResolvedPlayback? {
        if (_sessionState.value.currentItemId == null) return null
        val agg = aggregateStore.aggregate.value
        val persistedMode = agg.playback.playbackMode
        return reresolveAndSwap(
            mode = persistedMode,
            // §5.7: the stream-index re-POST keeps the persisted-quality
            // caps (the full network fold + the profile ceiling).
            maxBitrate = persistedQualityCaps(persistedMode, agg).maxBitrate,
            selection = selection,
            startPositionMs = currentPositionMs,
            // A stream-index re-POST is orthogonal to the forced-direct-play
            // badge — the reload must not touch it (historical behaviour:
            // only [reloadPlayback] ever wrote it).
            markForced = false,
        )
    }

    /**
     * Swaps the session onto [mediaSourceId] (a different version of the
     * SAME item) at [currentPositionMs] — the Version sheet's pick. Publishes
     * the new source + its streams into the session state FIRST so
     * [reresolveAndSwap] re-resolves against it (it reads the source id from
     * the current state) and the side-loaded subtitle set rebuilds from the
     * new version's streams; the mode/quality/max-bitrate inputs are
     * preserved from the live session, mirroring [reloadForStreamChange].
     * No-ops (null) when there is no session, the detail is missing, or the
     * id is unknown / already current.
     */
    suspend fun switchMediaSource(
        mediaSourceId: String,
        currentPositionMs: Long,
    ): ResolvedPlayback? {
        val state = _sessionState.value
        if (state.currentItemId == null || state.isOffline) return null
        val target = state.mediaDetail?.mediaSources?.firstOrNull { it.id == mediaSourceId }
            ?: return null
        if (state.currentMediaSource?.id == mediaSourceId) return null
        _sessionState.update {
            it.copy(currentMediaSource = target, mediaStreams = target.mediaStreams)
        }
        val agg = aggregateStore.aggregate.value
        val persistedMode = agg.playback.playbackMode
        return reresolveAndSwap(
            mode = persistedMode,
            // §5.7: same as reloadForStreamChange — the persisted-quality
            // caps (the full network fold + the profile ceiling).
            maxBitrate = persistedQualityCaps(persistedMode, agg).maxBitrate,
            selection = null,
            startPositionMs = currentPositionMs,
            markForced = false,
        )
    }

    /**
     * The shared re-resolve-and-swap ladder behind [reloadPlayback] and
     * [reloadForStreamChange]: item/source extraction → PlaybackInfo re-POST
     * → stream-URL / play-method fallback → session-state publish →
     * transcode-reasons re-arm → engine reload at [startPositionMs] with the
     * rebuilt side-loaded subtitle set.
     *
     * The callers contribute only the inputs that genuinely differ: [mode]
     * (the requested mode vs. the persisted preference), [maxBitrate]
     * (quality-derived vs. network-effective) and [markForced] — the declared
     * form of the historical divergence where only the mode/quality reload
     * wrote [PlayerSessionState.isDirectPlayForced]
     * (`mode == PlaybackMode.FORCE_DIRECT_PLAY`) while the stream-index reload
     * silently preserved it. `markForced = true` re-evaluates the badge from
     * [mode]; `false` leaves the current value untouched.
     *
     * Returns the resolved [ResolvedPlayback] (or `null` when no item is
     * loaded or the resolution failed) — see [reloadPlayback].
     */
    private suspend fun reresolveAndSwap(
        mode: PlaybackMode,
        maxBitrate: Long?,
        selection: MediaStreamSelection?,
        startPositionMs: Long,
        markForced: Boolean,
        quality: com.raulshma.jellyplay.core.model.StreamingQuality = adaptiveBitrateManager.effectiveQuality(
            aggregateStore.aggregate.value.playback.streamingQuality,
            aggregateStore.aggregate.value.playback.cellularStreamingQuality,
        ),
    ): ResolvedPlayback? {
        val itemId = _sessionState.value.currentItemId ?: return null
        val sourceId = _sessionState.value.currentMediaSource?.id ?: ""
        val agg = aggregateStore.aggregate.value
        val playerType = lastPlayerType ?: agg.playback.preferredPlayer

        // The same one-member ladder as loadOnline: PlaybackInfo re-POST,
        // with the repository's static fold (static URL + DIRECT_PLAY
        // default) taking over when the server offers nothing playable.
        val resolution = playbackRepository.resolvePlayable(
            PlaybackResolveRequest(
                itemId = itemId,
                mediaSourceId = sourceId,
                startTimeTicks = startPositionMs * 10_000,
                audioStreamIndex = selection?.audioStreamIndex,
                subtitleStreamIndex = selection?.subtitleStreamIndex,
                maxStreamingBitrateBits = maxBitrate,
                maxVideoHeight = quality.maxHeight,
                mode = mode,
                playerType = playerType,
            ),
        )
        // A static direct URL is a successful swap too. Returning null after
        // loading it prevents the caller from rebinding position/stats tracking.
        val resolved = when (resolution) {
            is PlaybackResolution.Resolved -> resolution.playback
            is PlaybackResolution.StaticFallback -> ResolvedPlayback(
                mediaSourceId = sourceId,
                streamUrl = resolution.streamUrl,
                playMethod = PlayMethod.DIRECT_PLAY,
                playSessionId = null,
                maxStreamingBitrate = maxBitrate,
            )
            PlaybackResolution.Unplayable -> return null
        }
        val url = resolved.streamUrl
        val playMethod = resolved.playMethod

        _sessionState.update {
            it.copy(
                playMethodString = playMethod.displayName(),
                playMethod = playMethod,
                isDirectPlayForced =
                    if (markForced) mode == PlaybackMode.FORCE_DIRECT_PLAY else it.isDirectPlayForced,
                playSessionId = resolved.playSessionId,
                streamUrl = url,
            )
        }
        scheduleTranscodeReasonsRefresh(itemId, playMethod)

        // Swap the engine onto the freshly resolved URL. The engine-level
        // bitrate cap is only meaningful for AUTO (server-side cap drives
        // transcode; direct play is uncapped). Rebuild the side-loaded
        // subtitle set for the new play method so the subtitle picker stays
        // populated when switching to/from a transcode.
        val engineMaxBitrate = if (mode == PlaybackMode.AUTO) maxBitrate?.toInt() else null
        val state = _sessionState.value
        val rebuiltSubtitles = state.mediaDetail?.let { detail ->
            sessionSubtitleSources.buildExternalSubtitles(detail, state.currentMediaSource, playMethod)
        } ?: emptyList()
        reloadWithEngine(
            playerType = playerType,
            currentPositionMs = startPositionMs,
            playbackSpeed = agg.videoPlayer.videoDefaultSpeed,
            maxVideoBitrate = engineMaxBitrate,
            uriOverride = url,
            externalSubtitlesOverride = rebuiltSubtitles,
            playMethodOverride = playMethod,
        )
        return resolved
    }

    suspend fun reloadWithEngine(
        playerType: PlayerType,
        currentPositionMs: Long,
        playbackSpeed: Float = 1.0f,
        maxVideoBitrate: Int? = null,
        uriOverride: String? = null,
        externalSubtitlesOverride: List<SubtitleSource>? = null,
        playMethodOverride: PlayMethod? = null,
    ) {
        val last = lastPlaybackRequest ?: return

        // A URL swap never reuses the live engine: always release+create (the
        // re-resolve may have changed the player type), then re-adopt. The
        // §5.8 tuning reads the resolver's warmed value: every reloadWithEngine
        // caller resolves through a §5.7 caps helper first, so the flow's
        // last resolution is this reload's own.
        val eng = createReplacementEngine(playerType)
        adoptEngine(
            playerType = playerType,
            eng = eng,
            agg = aggregateStore.aggregate.value,
            itemId = _sessionState.value.currentItemId,
            playbackSpeed = playbackSpeed,
            performanceTuning = videoPerformanceResolver.resolved.value.tuning,
        )

        val request = last.copy(
            startPositionMs = currentPositionMs,
            maxVideoBitrate = maxVideoBitrate,
            uri = uriOverride ?: last.uri,
            externalSubtitles = externalSubtitlesOverride ?: last.externalSubtitles,
            // A URL swap (mode/quality/stream-index reload) re-resolves the
            // play method with it; without this the stale Direct-Play method
            // would survive a switch to a transcode URL.
            playMethod = playMethodOverride ?: last.playMethod,
        )
        lastPlaybackRequest = request
        loadBaselinePlaybackState = baselinePlaybackStateOf(eng)
        // Tracking for the replacement, decided BEFORE eng.load (the watcher
        // arming + handshake below must precede the request) and independent
        // of one another:
        //  - a retry landing on a TERMINAL phase (the priming-timeout
        //    failure) starts a FRESH load lifecycle: restore Loading and
        //    restart the priming watchdog from scratch — onEngineReady only
        //    settles a Loading phase, so without the restore the replacement's
        //    READY would land on a forever-Failed session, and without the
        //    fresh watchdog (start() re-arms after failLoad's cancel, which
        //    recordStage cannot) nothing would guard the new window;
        //  - a reload DURING the initial priming window (the error dialog's
        //    engine retry, a recovery switch) re-arms the priming ladder so
        //    the original load's in-flight timeout can neither fail the
        //    session nor stop() this replacement engine — the outgoing
        //    schedule was already invalidated in createReplacementEngine, and
        //    the re-entered PrimingBuffer stage ACCUMULATES its latency;
        //  - a mid-playback replacement also needs its own startup deadline.
        when (_sessionState.value.loadPhase) {
            is LoadPhase.Loading -> sessionLoadWatchdog.recordStage("PrimingBuffer")
            is LoadPhase.Ready, is LoadPhase.Failed -> {
                val startMs = monotonicNowMillis()
                sessionLoadWatchdog.start("PrimingBuffer")
                _sessionState.update {
                    it.copy(
                        loadPhase = LoadPhase.Loading.PrimingBuffer(
                            startedAtMs = startMs,
                            stageStartedAtMs = startMs,
                            playerType = playerType,
                            playMethod = it.playMethod,
                        ),
                    )
                }
            }
            else -> {}
        }
        // (createReplacementEngine always yields a fresh engine, never READY,
        // so the watcher's baseline drop is a no-op here.) Readiness and
        // settlement come from THIS engine — never the released engine's
        // terminal state.
        armEngineReadyWatcher()
        engineWatcherArmed.await()
        eng.load(request)
    }

    fun addExternalSubtitle(source: SubtitleSource) {
        val last = lastPlaybackRequest ?: return
        val updatedSubtitles = last.externalSubtitles + source
        lastPlaybackRequest = last.copy(externalSubtitles = updatedSubtitles)
        _engine.value?.addExternalSubtitle(source)
    }

    /**
     * The [MediaSource] of [detail] corresponding to the session's playing
     * source, matched by id so multi-version items keep the playing version's
     * streams (falling back to the CURRENT session source, never to a
     * same-position different-version stream). With [fallbackToFirst], a
     * session without a source (offline) resolves to the detail's first
     * source; without it the result stays null so offline sessions keep their
     * source-less state. Single home for the "which of this detail's sources
     * is ours?" walk used by refresh/attach paths and the ViewModel fold.
     */
    fun matchedMediaSource(detail: MediaDetail, fallbackToFirst: Boolean): MediaSource? {
        val current = _sessionState.value.currentMediaSource
        return when {
            current != null -> detail.mediaSources.firstOrNull { it.id == current.id } ?: current
            fallbackToFirst -> detail.mediaSources.firstOrNull()
            else -> null
        }
    }

    /**
     * Applies a refreshed [MediaDetail] after a mid-session metadata change
     * (subtitle download/upload). Merges into session state FIRST so mode/
     * quality/stream-index reloads rebuild the side-loaded subtitle set from
     * the refreshed detail instead of the pre-change snapshot, and the session
     * collector re-publishes the refreshed streams instead of reverting them;
     * then optionally side-loads newly attached subtitle streams into the live
     * engine ([attachToEngine] = false when the caller already side-loaded a
     * local copy itself — attaching again would duplicate the track). One
     * entry point so this ordering contract lives here, not in callers.
     */
    fun applyRefreshedDetail(detail: MediaDetail, attachToEngine: Boolean) {
        refreshMediaDetail(detail)
        if (attachToEngine) sessionSubtitleSources.attachNewSubtitleStreams(detail)
    }

    /**
     * Merges a re-fetched [MediaDetail] into the session state after a
     * mid-session metadata change (subtitle download/upload). Without this,
     * [reloadPlayback] / [reloadForStreamChange] rebuild the side-loaded
     * subtitle set from the stale pre-change [PlayerSessionState.mediaDetail],
     * silently dropping a just-downloaded subtitle on the next mode/quality/
     * stream-index switch, and the ViewModel's session collector re-publishes
     * the stale stream list over the refreshed one.
     *
     * Offline sessions keep their null source and empty stream list — their
     * side-loaded subs are keyed by the offline id contract, and the
     * track-restore ladder depends on `mediaStreams` staying empty offline.
     */
    fun refreshMediaDetail(detail: MediaDetail) {
        val itemId = _sessionState.value.currentItemId ?: return
        if (detail.item.id != itemId) return
        val source = matchedMediaSource(detail, fallbackToFirst = false)
        val streams = source?.mediaStreams ?: emptyList()
        _sessionState.update {
            it.copy(
                mediaDetail = detail,
                currentMediaSource = source,
                mediaStreams = streams,
            )
        }
    }

    /**
     * Magic-byte container sniffing glue for the offline fallback path above:
     * reads the first [ContainerSniffer.SNIFF_HEADER_BYTES] bytes of [file]
     * and delegates to the pure byte-level [ContainerSniffer] (moved to
     * shared:core:data commonMain). Behavior is byte-identical to the
     * ContainerSniffer that used to live in this module's engine package:
     * missing/unreadable/short/unrecognized files return null. The glue stays
     * here because core:data's commonMain is java.io-free and
     * this module's commonMain is JVM-only by design.
     */
    private fun sniffDownloadedContainer(file: java.io.File): String? {
        if (!file.exists() || !file.canRead()) return null
        val buf = ByteArray(ContainerSniffer.SNIFF_HEADER_BYTES)
        return try {
            file.inputStream().use { input ->
                var total = 0
                while (total < buf.size) {
                    val n = input.read(buf, total, buf.size - total)
                    if (n < 0) break
                    total += n
                }
                if (total < ContainerSniffer.MIN_SNIFF_BYTES) null else ContainerSniffer.sniff(buf, total)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun release() {
        sessionLoadWatchdog.cancel()
        engineReadyJob?.cancel()
        transcodeReasonsRefresher.cancel()
        sidecarCatchUpJob?.cancel()
        _engine.value?.release()
        _engine.value = null
        lastPlaybackRequest = null
        lastPlayerType = null
        _sessionState.update { PlayerSessionState() }
    }

    fun detachEngine() {
        _engine.value = null
    }

    private companion object {
        /**
         * The §5.7/§5.8 budget for every performance-profile resolve in this
         * manager (~1 s): a pathological device probe must never wedge
         * playback — on timeout the resolver's warmed `resolved.value`
         * (the AUTO/MEDIUM seed) carries the request.
         */
        const val PROFILE_RESOLVE_TIMEOUT_MS = 1_000L

        /**
         * How long the readiness watcher keeps looking for a departure from a
         * reused engine's stale terminal baseline after the request epoch has
         * marked the request issued. Every real engine dispatches its load
         * asynchronously and writes a non-terminal state well inside this
         * window; expiry means the load's whole BUFFERING→READY ladder has
         * already conflated into the currently-published terminal value, so
         * the settlement below reads THIS request's READY (see
         * [armEngineReadyWatcher]). Invisible under the load veil.
         */
        const val REUSED_ENGINE_BASELINE_GRACE_MS = 500L
    }
}

/**
 * `file` URI string for a local path (seam transform): replaces
 * `android.net.Uri.fromFile(file).toString()`. `java.nio.file.Path.toUri()`
 * emits the identical `file:///<abs-path>` form with matching percent-
 * encoding on Android (Linux filesystem, UTF-8 — spaces and non-ASCII are
 * percent-encoded exactly like `Uri.fromFile`) while being commonMain-legal
 * for the android+jvm targets. (On a Windows JVM the encoder leaves
 * non-ASCII raw — a platform with no playback path; see FileUriStringTest.)
 */
internal fun fileUriString(file: java.io.File): String = file.toPath().toUri().toString()

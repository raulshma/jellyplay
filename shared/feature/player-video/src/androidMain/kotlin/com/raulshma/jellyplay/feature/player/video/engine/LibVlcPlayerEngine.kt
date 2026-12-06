package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context

import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.View
import com.raulshma.jellyplay.core.model.AudioNormalizationMode
import com.raulshma.jellyplay.core.model.ChannelMixMode
import com.raulshma.jellyplay.core.model.DecoderMode
import com.raulshma.jellyplay.core.model.LibVlcEngineConfig
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.TrackType
import com.raulshma.jellyplay.core.model.VideoEffectsConfig
import com.raulshma.jellyplay.core.model.parseLanguageFromLabel
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import com.raulshma.jellyplay.feature.player.video.subtitle.SubtitleDefaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.RendererItem
import org.videolan.libvlc.util.VLCVideoLayout

class LibVlcPlayerEngine(
    private val context: Context,
    private val fontProvider: AndroidFontProvider,
) : ReloadablePlayerEngine(context), AndroidSurfaceProvider {

    companion object {
        private const val TAG = "LibVlcPlayerEngine"
        // libVLC uses 0 for the weakest slave priority and 4 for the strongest.
        // The tester's external track must win auto-selection immediately.
        private const val EXTERNAL_SUBTITLE_PRIORITY = 4
        // Poll cadence + budget while waiting for a just-added slave subtitle to
        // materialize as a new spu track (see VlcSlaveRegistration).
        private const val SLAVE_TRACK_POLL_DELAY_MS = 250L
        private const val SLAVE_TRACK_REGISTRATION_ATTEMPTS = 16

        // Upper bound on how long the stats change-guard's sample may suppress
        // the full track re-read (the mpv adapter's same-named cadence): the
        // hedge for a track movement libVLC never announced through an ES*
        // event.
        private const val FULL_STATS_REREAD_MS = 2_000L

        // The deferred-play verify window (mpv's LOAD_CONFIRM_MS precedent —
        // a healthy loadfile→start-file hop measured 0.5–1.2 s there): a
        // healthy surface attach + play completes well inside it. Past this
        // with the pendingPlay latch still armed, the surface never attached
        // and mp.play() will never have run — the silent-dead-air case the
        // verifier turns into a published, retryable failure.
        private const val DEFERRED_PLAY_CONFIRM_MS = 3_000L
    }

    private val isLowRamDevice by lazy { EngineDeviceProfile.isLowRamDevice(context) }

    override val capabilities = EngineCapabilityMatrix.LIBVLC
    override val displayName: String = PlayerType.LIBVLC.displayName

    // ── Cached libVLC handle + background native release ───────────────────
    // The engine object is reused across items by PlayerSessionManager
    // (unchanged player type → same engine, `initializeEngine`), so the libVLC
    // instance does not have to die with each item: a libvlc_new is a plugin
    // scan + full native allocation on the main thread, and the binge case
    // replays it per episode only to arrive at the very same option list. The
    // cache below keys the live handle on the EXACT option list that produced
    // it ([buildLibVlcInstanceOptions]; structural equality — every input the
    // instance config depends on (language prefs, passthrough, filters, cache
    // settings, renderer posture, low-RAM tier) is folded into that list), so
    // an identical next load reuses the handle and creates only the fresh
    // `MediaPlayer` + `Media` it actually needs, and any option delta retires
    // the old handle instead.
    //
    // Retirement — and the terminal `release()` teardown — never calls
    // `LibVLC.release()` on the main thread: libvlc_release synchronously
    // destroys the whole instance (module unloads, thread joins) and blocks
    // for tens to hundreds of ms, which the mpv adapter already routes onto a
    // dedicated release HandlerThread. The two pieces are deliberately split:
    // EVERYTHING MediaPlayer-side (stop / detachViews / MediaPlayer.release)
    // stays on the main thread, because those calls land in libVLC's
    // VideoHelper / AWindow / SurfaceHelper, which remove layout listeners and
    // surface-holder callbacks — Android View-tree work that must run where
    // the views live — while `LibVLC.release()` is pure native teardown with
    // no Android surface involvement and is the expensive half of the stall.
    private val handleCache = VlcHandleCache<LibVLC>()

    private var releaseThreadGeneration: HandlerThread? = null

    /**
     * Dedicated background thread for native libVLC teardown. Mirrors mpv's
     * `MpvRelease` thread: self-healing, because every release quits the
     * thread, so each read must return a live generation — a Handler cached
     * across releases would post into the quit looper, which silently
     * discards the message and skips the destroy entirely. Created lazily so
     * a session that never retires a handle pays nothing.
     *
     * The quit check at the end of [release] deliberately reads the FIELD (not
     * this self-healing accessor): a dying engine must not spawn a thread just
     * to quit it. Re-use resurrects the thread on the next retire, exactly as
     * the accessor guarantees.
     */
    private val releaseThread: HandlerThread
        get() = releaseThreadGeneration
            ?.takeIf { it.isAlive }
            ?: HandlerThread("VlcRelease", android.os.Process.THREAD_PRIORITY_BACKGROUND)
                .also { it.start() }
                .also { releaseThreadGeneration = it }
    private val releaseHandler: Handler get() = Handler(releaseThread.looper)

    /**
     * The serialized retire scheduler over [releaseHandler]. Wired eagerly:
     * the lambdas defer every accessor read to retire time, so each schedule
     * lands on the CURRENT thread generation (never a quit looper).
     */
    private val vlcReleaseQueue = VlcHandleReleaseQueue<LibVLC>(
        dispatch = { release -> releaseHandler.post(release) },
        destroy = { vlc -> try { vlc.release() } catch (_: Exception) {} },
        onSuperseded = { scheduled, current ->
            Log.w(TAG, "Superseded libVLC release running: scheduled gen $scheduled, current gen $current")
        },
    )

    private var mediaPlayer: MediaPlayer? = null
    private var videoLayout: VLCVideoLayout? = null
    private var currentPlaybackRequest: PlaybackRequest? = null

    /**
     * The coalesced track rebuild (the mpv adapter's [TrackRefreshCoalescer]
     * shape): the ES* events arrive in bursts — a selection fires select-side
     * and enumeration events within ~50 ms — and each used to run its own
     * synchronous `getAudioTracks`/`getSpuTracks` JNI sweep on the main
     * thread. A burst now collapses into one rebuild once it settles. The
     * rebuild runs on the main dispatcher ([engineScope], like mpv's
     * buildTracks-on-main rationale): the JNI reads stay serialized against
     * the per-media teardown, which also runs on main.
     */
    private val trackRefresh = TrackRefreshCoalescer(
        scopeProvider = { engineScope },
        onRefresh = ::refreshTracksCoalesced,
    )

    /**
     * The coalesced rebuild's landing. Guarded on the live player like mpv's
     * coalesced host: a refresh that raced the per-media teardown must not
     * publish an empty sweep over the next media's half-initialized state.
     */
    private fun refreshTracksCoalesced() {
        if (mediaPlayer == null) return
        val tracks = buildTracks()
        if (tracks != _availableTracks.value) {
            _availableTracks.value = tracks
        }
    }

    /**
     * Whether the track-derived stats inputs (`videoResolution` /
     * `audioCodec`) must be re-read. Armed by the ES* event arms (the only
     * way the track list moves mid-media) and by the per-media teardown
     * ([resetForNextMedia] / [onResetItemScopedState]) — a fresh media's
     * first stats tick must read. The 1 Hz stats tick skips its JNI track
     * reads entirely while this is clear and the buffered input has not
     * moved; the guard's cadence arm is the hedge for a track movement
     * libVLC never announced.
     */
    @Volatile
    private var statsInputsDirty = true

    /**
     * The shared stats change-guard (the Exo/mpv [StatsPublishGuard] host):
     * the cheap sample is the event-cached buffered position, the cadence
     * arm bounds how long a frozen sample suppresses the full read.
     */
    private val statsGuard = StatsPublishGuard(
        fullRereadCadenceMs = FULL_STATS_REREAD_MS,
        nowMs = android.os.SystemClock::elapsedRealtime,
    )

    /**
     * The last buffering percentage applied to the buffered-state flows,
     * quantized to whole percent ([MediaPlayer.Event.Buffering]'s arm) —
     * `-1` after a media switch so the new media's first (0%) event
     * publishes even though it quantizes to 0.
     */
    private var lastAppliedBufferPercent = -1

    private var pendingPlay = false
    private var hasRenderer = false
    private var pendingRendererItem: RendererItem? = null
    @Volatile
    private var cachedPlaybackSpeed: Float = 1f

    /**
     * The deferred-play verify machine for [pendingPlay] — the mpv
     * load-verify cluster's mirror ([DeferredPlayVerifier], pure commonMain;
     * the v0.11.8 black-screen fix's libVLC twin). The latch arms on [load]
     * and its only consumers are the inline attach+play arm and the
     * surface-attach listener; if the surface never attaches, `mp.play()` is
     * never issued, no VLC event ever arrives and `playbackState` stays at
     * its pre-start value forever with nothing surfaced — and the session
     * guard cannot catch it (EngineEventCoordinator's buffering watchdog
     * arms only on BUFFERING, a state the stranded latch never reaches).
     *
     * Verdict execution ([DEFERRED_PLAY_CONFIRM_MS] elapsed, latch still
     * armed): the latch clears (one-shot) and `EngineError.Timeout` publishes
     * on [_errorFlow] — the channel EngineEventCoordinator's errors policy
     * consumes, surfacing a user-visible, retryable failure (or the automatic
     * transcode fallback under FORCE_DIRECT_PLAY with the one-shot latch
     * unspent). Timeout is the taxonomy-appropriate code: its own contract is
     * "playback failed to start … the engine never reached READY" — literally
     * this failure's observable — and it is retryable, which a stranded
     * surface attach may genuinely reward. Decoder/Unknown would publish
     * non-retryable affordances for a failure with no codec evidence; mpv's
     * verify arm publishes `Source` for its command-drop shape (the loadfile
     * was ISSUED and silently dropped), while this shape is "play never
     * issued at all" — the same never-started family the coordinator's 20 s
     * buffering watchdog publishes `EngineError.Timeout` for.
     *
     * The stalled-vs-stopped guard (mpv's verify closes its record on
     * START_FILE): this engine's equivalents — `Event.Playing` (playback
     * began), `Event.Stopped` (deliberately stopped) and
     * `Event.EncounteredError` (an error is already surfacing; never stack
     * the synthetic timeout behind a real one) — stand the verifier down via
     * [deferredPlayTimeoutTick]'s siblings in [eventListener]. DECLARED:
     * `pendingPlay` itself is NOT cleared by those events (the stop→detach→
     * re-attach replay nuance stays exactly as it was) — only the verify
     * record closes, so the latch can outlive a disarmed verifier and a
     * later re-attach still replays the play.
     *
     * DECLARED residuals: pre-play the engine has no richer "accepted" signal
     * than the latch, so the timeout gates on the same state the
     * inline-consume arm checks (latch armed + live player) — a deliberate
     * `stop()` before the surface ever attached emits no Stopped event (the
     * player was never playing) and will surface the timeout; a renderer-only
     * load whose local layout never attaches follows the same window (the old
     * behavior stayed silent there too). The timeout does not write
     * `playbackState` (mpv's verify arm doesn't either) — the published error
     * drives the dialog.
     *
     * Transport: the timeout post rides [mainHandler] (the slave-registration
     * poll's scheduling idiom) — one shared runnable token below, so both the
     * machine's cancel seam and [resetForNextMedia]'s existing
     * `removeCallbacksAndMessages(null)` sweep address the same post.
     */
    private val deferredPlayVerifier: DeferredPlayVerifier = DeferredPlayVerifier(
        confirmMs = DEFERRED_PLAY_CONFIRM_MS,
        nowMs = android.os.SystemClock::elapsedRealtime,
        scheduleTimeout = { delayMs -> mainHandler.postDelayed(deferredPlayTimeoutTick, delayMs) },
        cancelTimeout = { mainHandler.removeCallbacks(deferredPlayTimeoutTick) },
    )

    /**
     * The verify timeout's transport token. The body only EXECUTES the
     * machine's verdict — the decision (armed? window elapsed? one-shot?)
     * stays in the pure verifier, the latch clear + error publish are the
     * engine half. (The explicit [Runnable] type breaks the mutual
     * property-initializer inference cycle with [deferredPlayVerifier] above
     * — its schedule/cancel seams capture this token, its body calls back
     * into the machine.)
     */
    private val deferredPlayTimeoutTick: Runnable = Runnable {
        when (val verdict = deferredPlayVerifier.evaluate()) {
            is DeferredPlayVerifier.Verdict.TimedOut -> {
                // Gate the execution on the same state the inline-consume arm
                // checks (its `mediaPlayer ?: return` + latch read): the
                // machine's armed record structurally implies a live player
                // (the only mediaPlayer-nulling sites are the ones that disarm
                // via reset), but the gate is stated literally so the
                // declared residual stays honest if that invariant ever
                // drifts.
                if (mediaPlayer == null) return@Runnable
                // The stranded latch: the surface never attached, so mp.play()
                // never ran and no VLC event will ever arrive. Clear the latch
                // (one-shot — the machine already disarmed) and surface the
                // failure: the silent dead air becomes a user-visible,
                // retryable error.
                pendingPlay = false
                Log.w(TAG, "Deferred play never consumed within ${DEFERRED_PLAY_CONFIRM_MS}ms — surfacing timeout")
                _errorFlow.tryEmit(
                    EngineError.Timeout(
                        IllegalStateException(
                            "libVLC deferred play latch was never consumed (no surface attach within ${DEFERRED_PLAY_CONFIRM_MS}ms)",
                        ),
                    ),
                )
            }
            DeferredPlayVerifier.Verdict.Quiet -> {}
        }
    }
    private var cachedDurationMs: Long = 0L
    private var lengthProbeExhausted: Boolean = false

    /**
     * Event-cached playhead (ms), maintained by the `TimeChanged` listener —
     * the mpv `cachedPositionMs` mirror: the position getter and the ticker's
     * per-tick readbacks read this instead of issuing a JNI `MediaPlayer.time`
     * read 3–4× per tick. VLC emits `TimeChanged` on every clock update
     * (including through a seek's flush), so the cache tracks the playhead
     * with the event cadence; a 0 event keeps the getter on the pending
     * start/seek hold (the cached value only wins once it is real).
     */
    private var cachedPositionMs: Long = 0L

    /**
     * Side-loaded-subtitle id registry: libVLC spu track id → [SubtitleSource.id].
     *
     * libVLC offers no handle linking an `addSlave` call to the spu track it
     * produces (tracks surface as bare `TrackDescription`s with synthetic ids),
     * so without this registry a side-loaded subtitle's stable id was lost and
     * [buildTracks] could only stamp `"vlc_sub_${desc.id}"` — meaning
     * [com.raulshma.jellyplay.feature.player.video.TrackSelectionHelper] could
     * never resolve a downloaded subtitle by its `external:{index}` /
     * `provider:` id and the picker's "Use" action silently failed. The
     * registration decision (the diff against the pre-add baseline, the poll
     * budget, the serialization and the generation guard) lives in
     * [VlcSlaveRegistration]; this engine executes its verdicts here.
     * [resetForNextMedia] clears the map since track ids don't survive a media
     * change.
     */
    @Volatile
    private var sideLoadedSubtitleIds: Map<Int, String> = emptyMap()

    private val slaveRegistration = VlcSlaveRegistration(
        attemptsPerSlave = SLAVE_TRACK_REGISTRATION_ATTEMPTS,
        schedulePoll = { generation ->
            mainHandler.postDelayed({ slavePollTick(generation) }, SLAVE_TRACK_POLL_DELAY_MS)
        },
    )

    /**
     * Incremented on every teardown ([resetForNextMedia]); scheduled polls carry
     * their generation and abort when it moves, so a late tick can never
     * register a stale diff against the NEXT media's track ids.
     */
    @Volatile
    private var mediaGeneration = 0

    // Activity pause/resume: the remember-+pause / restore template is final in
    // BasePlayerEngine; libVLC contributes only the view churn around it —
    // detach after the pause, re-attach before the play restore.
    override fun onPausedNative() {
        try { mediaPlayer?.detachViews() } catch (_: Exception) {}
    }

    override fun onResumingNative() {
        videoLayout?.let { layout ->
            try {
                mediaPlayer?.attachPreviewViews(layout)
            } catch (e: Exception) {
                Log.e(TAG, "attachViews failed on resume", e)
            }
        }
    }

    private val eventListener = MediaPlayer.EventListener { event ->
        when (event.type) {
            MediaPlayer.Event.Playing -> {
                // Playback actually began — close the deferred-play verify
                // record (the mpv START_FILE-close analog). The latch itself
                // is untouched: pendingPlay survives this event by declaration
                // (the verifier's KDoc carries the nuance).
                deferredPlayVerifier.standDown()
                _isPlaying.value = true
                _playbackState.value = EnginePlaybackState.READY
                // Apply saved subtitle delay after tracks are initialized.
                // LibVLC resets SPU state during playback startup, so
                // setSpuDelay() called before play() has no effect.
                // VLC Android does the same in PlaylistManager.loadMediaMeta().
                mediaPlayer?.let { applySpuDelay(it) }
            }
            MediaPlayer.Event.Paused -> {
                _isPlaying.value = false
                _playbackState.value = EnginePlaybackState.READY
            }
            MediaPlayer.Event.Stopped -> {
                // A deliberately stopped player must not error via the verify
                // timeout (the stalled-vs-stopped guard); the latch replay
                // nuance is declared in the verifier's KDoc.
                deferredPlayVerifier.standDown()
                _isPlaying.value = false
                _playbackState.value = EnginePlaybackState.IDLE
            }
            MediaPlayer.Event.EndReached -> {
                _isPlaying.value = false
                _playbackState.value = EnginePlaybackState.ENDED
            }
            MediaPlayer.Event.Buffering -> {
                // Quantize the libVLC percentage to 1% steps BEFORE it enters
                // state: the events arrive in bursts during caching, each a
                // fraction of a percent apart, and every event used to
                // allocate a fresh ranges list and rewrite both buffered
                // flows for a sub-percent move. A quantized value equal to
                // the last applied one reuses the cached state wholesale —
                // no allocation, no write. (The band's start pins to the
                // applying event's position; during a caching burst the
                // playhead barely advances, so the 1% quantization loses
                // nothing visible.)
                val quantizedPercent = event.buffering.toInt().coerceIn(0, 100)
                if (quantizedPercent != lastAppliedBufferPercent) {
                    lastAppliedBufferPercent = quantizedPercent
                    _playbackState.value =
                        if (quantizedPercent < 100) EnginePlaybackState.BUFFERING else EnginePlaybackState.READY
                    val dur = durationMs
                    if (dur > 0) {
                        _bufferedPositionMs.value = (quantizedPercent / 100f * dur).toLong()
                    }
                    // libVLC exposes only a 0..100 buffering percentage —
                    // the fraction-ahead approximation bands [position, position +
                    // fraction * duration]. Full (100%) buffering shades through
                    // the end of the item.
                    _bufferedRanges.value = BufferedRanges.aheadOfPosition(
                        positionMs = currentPositionMs,
                        fraction = quantizedPercent / 100f,
                        durationMs = dur,
                    )
                }
            }
            MediaPlayer.Event.TimeChanged -> {
                cachedPositionMs = event.timeChanged
                // A real position consumes the pending start/seek hold (the
                // getter's former read-consume, moved to the event that owns
                // the truth); a 0 event leaves the hold armed.
                if (event.timeChanged > 0L) {
                    pendingStartPositionMs = 0L
                }
            }
            MediaPlayer.Event.LengthChanged -> {
                val len = event.lengthChanged
                if (len > 0L) {
                    cachedDurationMs = len
                    lengthProbeExhausted = false
                }
            }
            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESDeleted,
            MediaPlayer.Event.ESSelected -> {
                // The track list is also the stats model's input — arm the
                // stats tick's full read before the coalesced rebuild lands.
                statsInputsDirty = true
                trackRefresh.request()
            }
            MediaPlayer.Event.EncounteredError -> {
                // An error is already surfacing on this load — stand the
                // verify record down so the synthetic timeout never stacks a
                // second failure behind a real one.
                deferredPlayVerifier.standDown()
                _playbackState.value = EnginePlaybackState.ERROR
                _errorFlow.tryEmit(VlcErrorMapper.fromMessage("VLC encountered an error during playback"))
            }
        }
    }

    override fun load(request: PlaybackRequest) {
        // Per-request epoch first (see bumpLoadEpoch): the session watcher's
        // stale-baseline drop reads it, so it must move before any state write.
        bumpLoadEpoch()
        ensureLiveEngineScope()
        // Per-media teardown only: the previous item's MediaPlayer dies here;
        // the libVLC handle survives when the option list computed below is
        // unchanged (the common binge advance) — see the cache block comment.
        resetForNextMedia()

        currentPlaybackRequest = request
        pendingStartPositionMs = request.startPositionMs.coerceAtLeast(0L)

        // The instance config as one pure fold: everything libvlc_new consumes
        // is folded into this list, and the list IS the cache key — equal list,
        // equal instance, so the previous handle is reused verbatim.
        val options = buildLibVlcInstanceOptions(
            config = currentConfig,
            preferredAudioLanguage = request.preferredAudioLanguage,
            preferredSubtitleLanguage = request.preferredSubtitleLanguage,
            hasRenderer = hasRenderer,
            isLowRamDevice = isLowRamDevice,
        )

        val vlc = obtainVlcHandle(options) ?: return

        val mp = MediaPlayer(vlc)
        mp.setEventListener(eventListener)
        // VLC's VideoHelper otherwise uses the Activity orientation when it
        // calculates the child SurfaceView bounds. A 16:9 preview inside this
        // portrait screen is then treated as portrait and its width/height are
        // swapped, leaving a small centred video. Use the actual view bounds.
        mp.setUseOrientationFromBounds(true)
        mediaPlayer = mp

        pendingRendererItem?.let { renderer ->
            try { mp.setRenderer(renderer) } catch (_: Exception) {}
        }
        
        val media = buildMedia(
            vlc = vlc,
            request = request,
            subtitleStyle = currentConfig.subtitleStyle,
            startPositionMs = request.startPositionMs,
        )

        if (hasRenderer) {
            try { media.parse() } catch (_: Exception) {}
        }

        mp.media = media
        media.release()

        // Apply pre-set speed
        cachedPlaybackSpeed = 1f
        mp.rate = 1f
        // Note: subtitle delay (setSpuDelay) is NOT applied here — LibVLC
        // resets SPU state when it initialises tracks during mp.play().
        // The delay is applied in the MediaPlayer.Event.Playing callback
        // after tracks are loaded (matching VLC Android behaviour).

        pendingPlay = true
        // The verify record opens with the latch: if neither the inline arm
        // below nor the surface-attach listener consumes the latch within
        // DEFERRED_PLAY_CONFIRM_MS, the timeout surfaces the stranded load.
        deferredPlayVerifier.arm()

        // Consume the latch inline when the seam's layout already sits in a
        // window: that view is attached for good (one per engine instance —
        // see [resetForNextMedia]), so the attach listener will NOT fire again
        // for it. Two ways to get here: the seam's factory ran in a
        // suspension window between this engine's publication and its load
        // (the listener then found no player yet), or the engine object was
        // reused for the next media. A layout that is not in a window yet
        // stays deferred for its attach listener.
        videoLayout
            ?.takeIf { it.isAttachedToWindow }
            ?.let { layout ->
                try {
                    mp.attachPreviewViews(layout)
                    mp.play()
                    pendingPlay = false
                    deferredPlayVerifier.consume()
                } catch (e: Exception) {
                    Log.e(TAG, "attachViews/play failed", e)
                }
            }
    }

    override fun release() {
        engineScope.cancel()
        resetForNextMedia()
        // The seam-owned layout dies with the engine: nothing re-attaches to
        // it after a terminal release, and the seam drops its view when the
        // engine instance leaves composition.
        videoLayout = null
        // Terminal teardown stays DESTRUCTIVE for the handle: the cache is
        // dropped here too, so a defensive re-use of a released engine can
        // never adopt the retiring instance (it observes an empty cache and
        // builds a fresh one).
        retireCachedVlcHandle()
        hasRenderer = false
        pendingRendererItem = null
        // Published-flow resets live in BasePlayerEngine. Its cue reset
        // is a same-value write here — libVLC never publishes cues — so the
        // observable reset set is unchanged.
        resetPublishedEngineState()
        // Stop the dedicated release thread once the engine is fully torn
        // down. The retire scheduled just above has already captured its
        // handle and will run to completion — quitSafely dispatches messages
        // that are already due before the looper dies, and the retire's
        // closure holds its own object reference — but no new work can be
        // enqueued onto a dying thread. The self-healing accessor resurrects
        // the thread if the engine is ever re-used.
        val releaseThread = releaseThreadGeneration
        if (releaseThread?.isAlive == true) {
            runCatching { releaseThread.quitSafely() }
        }
    }

    /** The libVLC residue cleared alongside the base published-state reset: the cached duration. */
    override fun onResetItemScopedState() {
        cachedDurationMs = 0L
        lengthProbeExhausted = false
        // The stats model dies with the item too — the new item's first stats
        // tick must read + publish fresh, never suppressed by the previous
        // item's sample (the Exo/mpv resetStatsGuard arm).
        statsInputsDirty = true
        resetStatsGuard()
    }

    /**
     * Per-media teardown: everything tied to the CURRENT media/player, shared
     * verbatim by [load] (next item) and [release] (session end).
     *
     * MediaPlayer-side only, and deliberately main-thread: `stop()`,
     * `detachViews()` and `MediaPlayer.release()` each descend into libVLC's
     * VideoHelper/AWindow/SurfaceHelper, which remove layout listeners,
     * surface-holder callbacks and TextureView listeners — View-tree writes
     * that must run where the views live (the engine is main-thread-affine,
     * matching BasePlayerEngine's threading contract). What this does NOT do
     * is destroy the libVLC instance: that is the retired-handle path
     * ([retireCachedVlcHandle] / [obtainVlcHandle]) and it runs on the
     * serialized release thread.
     */
    private fun resetForNextMedia() {
        // A pending coalesced rebuild must never fire against the NEXT
        // media's half-initialized player (or after teardown nulls it) — the
        // same cancel-before-teardown order mpv's release runs its coalescer
        // through.
        trackRefresh.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        // Invalidate in-flight polls and drop per-media registration state:
        // track ids are meaningless for the next media.
        mediaGeneration++
        slaveRegistration.reset()
        sideLoadedSubtitleIds = emptyMap()
        pendingPlay = false
        // The verify record dies with the media too — the handler sweep above
        // already removed its post; this closes the machine's half.
        deferredPlayVerifier.reset()
        currentPlaybackRequest = null
        pendingStartPositionMs = 0L
        // The event caches die with the media too: on a reused engine a stale
        // playhead/duration must never bleed into the next item's first reads
        // (the getter would serve the previous item's values until the new
        // media's first events land).
        cachedPositionMs = 0L
        cachedDurationMs = 0L
        lengthProbeExhausted = false
        // The buffering quantization's last-applied stamp ditto: the new
        // media's first (0%) event must publish even though it quantizes to
        // the same whole percent the previous media ended on.
        lastAppliedBufferPercent = -1
        statsInputsDirty = true
        mediaPlayer?.let { mp ->
            mediaPlayer = null
            // The event listener must not outlive the player it was bound to:
            // a release dispatched here clears VLCObject's handler, so no
            // queued native event can fire into a half-torn-down player — and
            // the next media's fresh MediaPlayer installs its own listener
            // anyway.
            mp.setEventListener(null)
            try { if (mp.isPlaying) mp.stop() } catch (_: Exception) {}
            try { mp.detachViews() } catch (_: Exception) {}
            try { mp.release() } catch (_: Exception) {}
        }
        mediaPlayer = null
        // The seam-owned layout deliberately SURVIVES the per-media reset (it
        // dies with the ENGINE, in [release]): the screen seam creates ONE
        // VLCVideoLayout per engine instance (key(currentEngine) — the factory
        // never re-runs for a later load on the same object), so dropping the
        // reference here strands the next media's deferred play on an attach
        // event that never fires: dead air until the deferred-play timeout on
        // every same-engine load (a binge advance, or a load that ran after
        // the factory's suspension window). It equally left [onResumingNative]
        // with no layout to re-attach.
    }

    /**
     * Cache lookup + fill for the libVLC instance. An option-identical load
     * returns the cached handle untouched (no native work); any delta retires
     * the old handle onto the release thread and builds a fresh instance.
     *
     * The evict-before-create ordering is what makes the retire safe: the slot
     * is emptied synchronously HERE, on the main thread, so from this moment
     * no other main-thread call (a concurrent-looking [load], a session
     * [release], the reload paths' cache reads) can observe — and adopt — a
     * handle whose destruction is already scheduled. The retired closure only
     * ever touches the object IT captured, never the slot, so a stale
     * release can structurally never destroy a handle a newer load is using.
     *
     * The retired handle and its replacement may coexist briefly (old instance
     * still draining down on the release thread while the new one scans
     * plugins) — independent libvlc instances in one process are supported
     * (VLC's own thumbnailer does this), and the overlap is exactly what keeps
     * the option-delta transition off the main thread instead of serializing
     * destroy-then-create on it.
     */
    private fun obtainVlcHandle(options: List<String>): LibVLC? {
        handleCache.reusableFor(options)?.let { return it }
        handleCache.evict()?.let { retired -> vlcReleaseQueue.retire(retired) }
        return try {
            val vlc = LibVLC(context.applicationContext, options)
            handleCache.install(vlc, options)
            vlc
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create LibVLC", e)
            currentPlaybackRequest = null
            _errorFlow.tryEmit(EngineError.Render(e))
            null
        }
    }

    /** Retires whatever handle is cached — the terminal [release] path. */
    private fun retireCachedVlcHandle() {
        handleCache.evict()?.let { retired -> vlcReleaseQueue.retire(retired) }
    }

    override fun play() {
        try {
            val mp = mediaPlayer ?: return
            val wasEnded = _playbackState.value == EnginePlaybackState.ENDED
            mp.play()
            // After EndReached VLC is in stopped state; setTime() on a
            // stopped player silently fails, so restart playback first then
            // seek to 0. The old order (time=0 then play) re-fired EndReached
            // immediately because the seek was a no-op.
            if (wasEnded) {
                mp.time = 0L
                // Mirror the seek's cache write-through: the restart-from-end
                // must not report the previous item run's tail position until
                // the first TimeChanged lands.
                cachedPositionMs = 0L
            }
        } catch (_: Exception) {}
    }

    override fun pause() {
        try { mediaPlayer?.pause() } catch (_: Exception) {}
    }

    override fun stop() {
        try { mediaPlayer?.stop() } catch (_: Exception) {}
    }

    override fun seekTo(positionMs: Long) {
        // Hold the target as pending until libvlc reports it — a pre-output
        // `time` write can be dropped by a stopped player, and the display
        // must not fall back to 0 meanwhile.
        pendingStartPositionMs = positionMs.coerceAtLeast(0L)
        // Write the target through the event cache so the display snaps to it
        // immediately; the TimeChanged stream re-syncs during the seek's
        // flush, and a dropped write self-corrects on the next event.
        cachedPositionMs = pendingStartPositionMs
        try { mediaPlayer?.time = positionMs } catch (_: Exception) {}
    }

    override fun setPlaybackSpeed(speed: Float) {
        cachedPlaybackSpeed = speed
        try { mediaPlayer?.rate = speed } catch (_: Exception) {}
    }

    override fun onConfigChanged(oldConfig: EngineConfig, newConfig: EngineConfig) {
        try {
            val mp = mediaPlayer ?: return
            val delta = EngineConfigDelta.of(oldConfig, newConfig)

            // Audio delay and subtitle delay apply live via libvlc setters.
            if (delta.audioDelayChanged) {
                mp.setAudioDelay(newConfig.audioDelayMs)
            }
            if (delta.subtitleDelayChanged) {
                mp.setSpuDelay(newConfig.subtitleDelayMs * 1000L)
            }

            // Known limitation: channel-mix mode, audio-normalization, night
            // mode, decoder mode, audio passthrough, and subtitle style are
            // load-time `--stereo-mode` / `--audio-filter` / `--avcodec` VLC
            // options — libvlc's runtime API surface on Android does not
            // expose setters for these. Subtitle style AND the audio-effects
            // group (channel-mix / normalization / night mode) force a reload
            // below; decoder mode and passthrough still require the user to
            // back out and re-enter the player. Documented here so future
            // contributors don't assume the toggle is silently dropped.
            //
            // Subtitle delay is excluded from this reload decision: it rides on
            // SubtitleStyle.offsetMs (mirrored into subtitleDelayMs by
            // EngineConfigBuilder), but is applied live via setSpuDelay() above,
            // so a delay-only change must NOT rebuild the media. This mirrors
            // VLC for Android, which calls MediaPlayer.setSpuDelay() at runtime
            // without reloading (see scratch vlc-android: PlayerController/
            // PlaylistManager setSpuDelay — no stop/seek).
            if (delta.subtitleStyleChangedExcludingDelay ||
                delta.videoEffectsChanged ||
                delta.audioEffectsChanged
            ) {
                reloadMediaForSubtitleStyleChange()
            }
        } catch (_: Exception) {}
    }

    override fun selectTrack(type: TrackType, index: Int) {
        try {
            val mp = mediaPlayer ?: return
            if (type == TrackType.AUDIO) {
                val tracks = mp.getAudioTracks()?.filter { it.id != -1 } ?: return
                if (index < 0) {
                    if (tracks.isNotEmpty()) {
                        mp.audioTrack = tracks[0].id
                    }
                    return
                }
                if (index in tracks.indices) {
                    mp.audioTrack = tracks[index].id
                }
            } else {
                if (index < 0) {
                    mp.spuTrack = -1
                    return
                }
                val tracks = mp.getSpuTracks()?.filter { it.id != -1 } ?: return
                if (index in tracks.indices) {
                    mp.spuTrack = tracks[index].id
                }
            }
        } catch (_: Exception) {}
    }

    override fun addExternalSubtitle(source: SubtitleSource) {
        val mp = mediaPlayer ?: return
        try {
            mp.addSlave(
                org.videolan.libvlc.interfaces.IMedia.Slave.Type.Subtitle,
                Uri.parse(source.url),
                true,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to add external subtitle: ${source.url}", e)
            return
        }
        if (source.id.isBlank()) return
        if (slaveRegistration.acceptsBegin) {
            slaveRegistration.begin(source.id, readSpuTrackIds(), mediaGeneration)
        } else {
            slaveRegistration.enqueue(source.id)
        }
    }

    /** The fresh spu id list (invalid `-1` ids filtered), empty on a read failure. */
    private fun readSpuTrackIds(): Set<Int> = try {
        mediaPlayer?.getSpuTracks()?.filter { it.id != -1 }?.map { it.id }?.toSet()
    } catch (_: Exception) {
        null
    } ?: emptySet()

    /**
     * One tick of the serialized registration loop: execute the holder's
     * verdict. A pairing stamps the registry and republishes (the ESAdded
     * event may have fired before this registration landed, leaving the
     * picker without the id); a budget exhaustion logs; a reschedule or an
     * abandoned tick (no pending registration, stale generation, released
     * player) does nothing.
     */
    private fun slavePollTick(generation: Int) {
        if (mediaPlayer == null) return
        val spuTrackIds = readSpuTrackIds()
        when (val verdict = slaveRegistration.tick(
            generation = generation,
            currentGeneration = mediaGeneration,
            spuTrackIds = spuTrackIds,
            claimedTrackIds = sideLoadedSubtitleIds.keys,
        )) {
            is SlaveTickVerdict.Register -> {
                sideLoadedSubtitleIds = sideLoadedSubtitleIds + (verdict.vlcTrackId to verdict.sourceId)
                Log.d("SubtitleUse", "vlc slave registered: vlcTrackId=${verdict.vlcTrackId} ← id=${verdict.sourceId}")
                // Republish: the ESAdded event may have fired before this
                // registration landed, leaving the picker without the id.
                _availableTracks.value = buildTracks()
                slaveRegistration.advance(spuTrackIds, mediaGeneration)
            }
            is SlaveTickVerdict.Exhausted -> {
                Log.w(TAG, "Side-loaded subtitle did not surface as a track: id=${verdict.sourceId}")
                slaveRegistration.advance(spuTrackIds, mediaGeneration)
            }
            SlaveTickVerdict.PollRescheduled, SlaveTickVerdict.Abandoned -> {}
        }
    }

    override fun setMaxVideoBitrate(bps: Int?) {
        // VLC does not support mid-stream bitrate changes for non-adaptive streams.
        // The value is stored and applied when the next load() is called.
    }

    override val volume: Float
        get() = try {
            (mediaPlayer?.volume ?: 100).coerceIn(0, 200) / 100f
        } catch (_: Exception) { 1f }

    // ── Volume / mute seams ────────────────────────────────────────────
    // The four command bodies are final templates in ReloadablePlayerEngine;
    // libVLC contributes the int-percent write/read (with amplification
    // headroom to 200), the zero-on-mute / remembered-level-on-unmute
    // vocabulary (VLC mutes by zeroing its volume, so unmute must write the
    // remembered level back — not full loudness), the delta/mute no-handle
    // aborts, and the swallow-all dispatch containment. setVolume keeps the
    // former null-tolerant write (system-stream sync still runs pre-load).

    override fun dispatchVolumeCommand(command: () -> Unit) {
        try { command() } catch (_: Exception) {}
    }

    override val volumeBoostCeiling: Float
        get() = PlaybackVolumePolicy.MAX_BOOST_VLC

    override fun readNativeVolume(): Float? = try {
        mediaPlayer?.let { it.volume.coerceIn(0, 200) / 100f }
    } catch (_: Exception) { null }

    override fun applyNativeVolume(normalized: Float) {
        mediaPlayer?.volume = normalized.toVlcVolumePercent()
    }

    override fun nativeVolumeRestore(muted: Boolean): PlaybackVolumePolicy.NativeVolumeRestore =
        if (muted) PlaybackVolumePolicy.NativeVolumeRestore.ZERO
        else PlaybackVolumePolicy.NativeVolumeRestore.REMEMBERED_LEVEL

    override fun muteTemplateEnabled(): Boolean = mediaPlayer != null

    /** libVLC's software volume is an int percent with amplification headroom to 200. */
    private fun Float.toVlcVolumePercent(): Int = (this * 100).toInt().coerceIn(0, 200)

    override fun createSurfaceView(context: Context): View {
        val layout = VLCVideoLayout(context)
        videoLayout = layout

        layout.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                val mp = mediaPlayer ?: return
                try {
                    mp.attachPreviewViews(layout)
                    if (pendingPlay) {
                        pendingPlay = false
                        // The deferred play verified — close the record before
                        // the play issues (the site's existing order: the
                        // latch clears first, a throwing play() still swallows
                        // into the catch below).
                        deferredPlayVerifier.consume()
                        mp.play()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "attachViews/play failed", e)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                try { mediaPlayer?.detachViews() } catch (_: Exception) {}
            }
        })

        return layout
    }

    /**
     * Attaches LibVLC after the Compose-hosted surface has entered the view tree.
     * The delayed surface update is necessary because VLC's initial layout event
     * can arrive before the 16:9 preview receives its final height.
     */
    private fun MediaPlayer.attachPreviewViews(layout: VLCVideoLayout) {
        // The third argument makes VideoHelper inflate and bind its transparent
        // subtitle SurfaceView as well as the video SurfaceView.
        attachViews(layout, null, true, false)
        layout.post {
            if (videoLayout === layout) updateVideoSurfaces()
        }
    }

    override fun applySubtitleStyle(style: SubtitleStyle) {
        // Always keep currentConfig in sync with the incoming style so the
        // engine's snapshot matches the ViewModel's, but only rebuild the
        // Media object for genuine visual-style changes (font/color/margins).
        // Delay-only changes are applied live via setSpuDelay() in
        // onConfigChanged — they must NOT trigger a reload here.
        if (currentConfig.subtitleStyle == style) return
        val needsReload = styleChangedExcludingDelay(currentConfig.subtitleStyle, style)
        currentConfig = currentConfig.copy(subtitleStyle = style)
        if (needsReload) {
            reloadMediaForSubtitleStyleChange()
        }
    }

    /**
     * Re-asserts the configured subtitle delay on [mp]. Playback startup and
     * media rebuilds reset LibVLC's SPU state, so every site that starts play
     * or reassigns the Media must call this afterwards. No-op while the saved
     * delay is zero; the live route for user edits (delay != old delay) is
     * [onConfigChanged]'s direct `setSpuDelay`, which must also propagate 0.
     */
    private fun applySpuDelay(mp: MediaPlayer) {
        if (currentConfig.subtitleDelayMs == 0L) return
        try { mp.setSpuDelay(currentConfig.subtitleDelayMs * 1000L) } catch (_: Exception) {}
    }

    private fun reloadMediaForSubtitleStyleChange() {
        val mp = mediaPlayer ?: return
        val vlc = handleCache.current ?: return
        val request = currentPlaybackRequest ?: return
        withPreservedPlayback { snap ->
            rebuildMediaForReload(mp, vlc, request, snap)
            // Re-assert the subtitle delay after rebuilding the Media: the spu
            // delay is a player-level setting that may not survive the media
            // reassignment, so a saved correction would otherwise reset to zero
            // on a genuine style/font change. Delay-only changes never reach
            // this path (onConfigChanged routes them through setSpuDelay live).
            applySpuDelay(mp)
        }
    }

    internal fun reloadForRenderer(renderer: Any?) {
        val item = renderer as? RendererItem
        reloadForRendererInternal(item)
    }

    private fun reloadForRendererInternal(renderer: RendererItem?) {
        val mp = mediaPlayer ?: return
        val vlc = handleCache.current ?: return
        val request = currentPlaybackRequest ?: return
        try {
            mp.setRenderer(renderer)
            hasRenderer = renderer != null
            pendingRendererItem = renderer
        } catch (e: Exception) {
            Log.w(TAG, "Failed to set renderer", e)
        }
        if (!hasRenderer) return
        withPreservedPlayback { snap ->
            rebuildMediaForReload(mp, vlc, request, snap)
        }
    }

    /**
     * Shared media-rebuild core for reload paths. Builds a new [Media] from
     * [request] at [snap.positionMs], parses it when a renderer is attached
     * (required so the Cast session picks up the new item), assigns it to
     * [mp] and seeks to the snapshot position. Play-state and speed are
     * restored by the caller's [withPreservedPlayback] — not here — so the
     * 5× duplication claimed in [ReloadablePlayerEngine]'s KDoc stays hoisted.
     *
     * Unification note: before the hoist, subtitle-style reload already parsed
     * when `hasRenderer` was true and renderer reload always parsed; this
     * helper keeps the conditional `hasRenderer` gate for both. Renderer reload
     * previously did not restore speed; now both paths preserve it via
     * [withPreservedPlayback] — intentional fix, not a silent delta.
     */
    private fun rebuildMediaForReload(
        mp: MediaPlayer,
        vlc: LibVLC,
        request: PlaybackRequest,
        snap: PlaybackSnapshot,
    ) {
        try {
            val media = buildMedia(
                vlc = vlc,
                request = request,
                subtitleStyle = currentConfig.subtitleStyle,
                startPositionMs = snap.positionMs,
            )
            if (hasRenderer) {
                try { media.parse() } catch (_: Exception) {}
            }
            mp.media = media
            media.release()
            if (snap.positionMs > 0) {
                pendingStartPositionMs = snap.positionMs
                try { mp.time = snap.positionMs } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to reload media", e)
        }
    }

    private fun buildMedia(
        vlc: LibVLC,
        request: PlaybackRequest,
        subtitleStyle: SubtitleStyle,
        startPositionMs: Long,
    ): Media {
        val media = Media(vlc, Uri.parse(request.uri))
        val hwDecoding = currentConfig.decoderMode != DecoderMode.SW_ONLY
        media.setHWDecoderEnabled(hwDecoding, hwDecoding)

        // Apply video effects options
        val effects = currentConfig.videoEffects
        val hasAdjust = effects.brightness != 0f || effects.contrast != 1f || effects.saturation != 1f || effects.hue != 0f
        val filters = mutableListOf<String>()
        if (hasAdjust) {
            filters.add("adjust")
        }
        if (effects.rotationDegrees != 0f) {
            val rawDiscrete = kotlin.math.round(effects.rotationDegrees / 90f).toInt() * 90
            val discrete = ((rawDiscrete % 360) + 360) % 360
            if (discrete != 0) {
                filters.add("transform")
                media.addOption(":transform-type=$discrete")
            }
        }
        if (filters.isNotEmpty()) {
            media.addOption(":video-filter=${filters.joinToString(":")}")
        }
        if (hasAdjust) {
            val brightnessVal = (1.0f + effects.brightness).coerceIn(0.0f, 2.0f)
            val contrastVal = effects.contrast.coerceIn(0.0f, 2.0f)
            val saturationVal = effects.saturation.coerceIn(0.0f, 3.0f)
            val hueVal = effects.hue.toInt().coerceIn(0, 360)
            media.addOption(":brightness=$brightnessVal")
            media.addOption(":contrast=$contrastVal")
            media.addOption(":saturation=$saturationVal")
            media.addOption(":hue=$hueVal")
        }

        if (isLowRamDevice) {
            // Mirrors the load() options above; see the low-RAM comment there.
            media.addOption(":clock-jitter=0")
            media.addOption(":clock-synchro=0")
        }

        if (startPositionMs > 0) {
            media.addOption(":start-time=${startPositionMs / 1000.0}")
        }

        if (request.headers.isNotEmpty()) {
            media.addOption(":http-user-agent=JellyPlay")
            request.headers.forEach { (key, value) ->
                media.addOption(":http-header=${key}: ${value}")
            }
        }

        request.externalSubtitles.forEach { sub ->
            try {
                media.addSlave(org.videolan.libvlc.interfaces.IMedia.Slave(
                    org.videolan.libvlc.interfaces.IMedia.Slave.Type.Subtitle,
                    EXTERNAL_SUBTITLE_PRIORITY,
                    sub.url,
                ))
            } catch (e: Exception) {
                Log.w(TAG, "Failed to add subtitle: ${sub.url}", e)
            }
        }

        if (request.title.isNotBlank()) {
            media.addOption(":meta-title=${request.title}")
        }
        if (!request.artworkUri.isNullOrBlank()) {
            media.addOption(":meta-artworkurl=${request.artworkUri}")
        }

        if (hasRenderer) {
            media.addOption(":sout-chromecast-audio-passthrough=true")
            media.addOption(":sout-chromecast-conversion-quality=2")
        }

        media.applySubtitleStyle(subtitleStyle)
        return media
    }

    private fun Media.applySubtitleStyle(style: SubtitleStyle) {
        // All `:freetype-*` color/size/opacity options come from the tested
        // pure mapping — this is the single source, so the shipped path is the
        // tested path (no inline shadow). Branching on applyCustomStyle lives
        // inside freetypeOptions; the dispatcher picks custom vs default.
        LibVlcSubtitleStyleMapping.freetypeOptions(style).forEach(::addOption)

        // The freetype module accepts a font file path. Supplying the same
        // bundled fallback used by the other engines makes its synthetic
        // bold/italic variants deterministic instead of depending on the
        // device's generic sans-serif family.
        LibVlcSubtitleStyleMapping
            .typefaceOptions(style, fontProvider.bundledFallbackPath())
            .forEach(::addOption)

        // Vertical margin in pixels from the bottom of the frame. subMarginPixels
        // clamps verticalPosition to [0, 0.4] — the inline copy previously used
        // an unclamped raw fraction, which could push captions off-screen.
        val screenHeight = context.resources.displayMetrics.heightPixels
        addOption(LibVlcSubtitleStyleMapping.subMarginPixels(style, screenHeight))
    }

    override fun setAspectRatio(ratio: AspectRatio) {
        try {
            val mp = mediaPlayer ?: return
            val plan = AspectRatioMapping.vlcPlan(ratio)
            mp.aspectRatio = plan.aspectRatioOverride
            if (plan.resetScale) mp.scale = 0f
        } catch (_: Exception) {}
    }

    /**
     * Start position requested for the current load, held until libvlc reports
     * a real position. `MediaPlayer.time` reads 0 until playback output begins
     * even when a `:start-time` media option is set, so `currentPositionMs` /
     * `positionFlow`'s first emission would otherwise report 0 for resumed
     * media and clobber the seeded resume playhead (the 0 → resume seek-bar
     * jump). Mirrors MPV's `cachedPositionMs` load-seed; ExoPlayer holds the
     * pending seek position natively.
     */
    private var pendingStartPositionMs = 0L

    override val currentPositionMs: Long
        get() {
            // The event cache (TimeChanged) is the position source — the JNI
            // read is gone from the hot path. The pending start/seek hold
            // covers the window before the first real event lands: a 0 cached
            // value (fresh media, or a restart from ENDED) never outranks it.
            val cached = cachedPositionMs
            return if (cached > 0L) cached else pendingStartPositionMs
        }

    override val durationMs: Long
        get() {
            // Event-cached (LengthChanged) first; until the event lands, the
            // legacy JNI length read fills the cache — once active playback
            // reports no length, stop polling JNI on every tick for live streams.
            cachedDurationMs.takeIf { it > 0L }?.let { return it }
            if (lengthProbeExhausted) return 0L
            return try {
                val len = (mediaPlayer?.length ?: 0L).coerceAtLeast(0L)
                if (len > 0) {
                    cachedDurationMs = len
                    len
                } else {
                    if (cachedPositionMs > 0L) {
                        lengthProbeExhausted = true
                    }
                    0L
                }
            } catch (_: Exception) { 0L }
        }

    override val playbackSpeed: Float
        get() = cachedPlaybackSpeed

    override val audioSessionId: Int
        // LibVLC 3.7.x MediaPlayer exposes no audio-session-id API (only
        // audio *track* ids). Returning the track id here previously made
        // Android AudioEffect consumers attach to a non-existent session.
        // Return the unset sentinel (0 == C.AUDIO_SESSION_ID_UNSET) so the
        // helpers' `if (sid == UNSET) return` guard short-circuits cleanly.
        get() = 0

    override val positionFlow: Flow<Long> = positionFlowWithTicker {
        // Per-tick readbacks are wrapped in runCatching because currentPositionMs/durationMs
        // touch the native mediaPlayer, which can throw if it is torn down concurrently.
        runCatching {
            _bufferedPositionMs.value = durationMs.coerceAtLeast(0L).let { dur ->
                if (dur > 0 && _bufferedPositionMs.value <= currentPositionMs) dur
                else _bufferedPositionMs.value
            }
            if (_videoStatsEnabled.value) {
                updateVideoStats()
            }
        }
    }

    private fun updateVideoStats() {
        val mp = mediaPlayer ?: return
        try {
            // The change guard first (the Exo/mpv mirror): the track reads
            // below are JNI round-trips, worth paying only once an input
            // actually moved. The cheap sample is the event-cached buffered
            // position; the track-derived inputs ride [statsInputsDirty]
            // (event-announced); the cadence arm forces a periodic full
            // read even if neither moved. publishStatsIfChanged stays the
            // final emit guard.
            if (!statsInputsDirty && !statsGuard.admit(_bufferedPositionMs.value)) return
            statsInputsDirty = false
            val videoTrack = try { mp.currentVideoTrack } catch (_: Exception) { null }
            val newStats = EngineVideoStats(
                videoResolution = videoTrack?.let { vt ->
                    val w = vt.width
                    val h = vt.height
                    if (w > 0 && h > 0) "${w}x${h}" else null
                },
                audioCodec = try {
                    val tracks = mp.getAudioTracks()
                    val currentId = mp.audioTrack
                    tracks?.find { it.id == currentId }?.name
                } catch (_: Exception) { null },
                bufferedPositionMs = _bufferedPositionMs.value,
            )
            publishStatsIfChanged(newStats)
        } catch (_: Exception) {}
    }

    private fun buildTracks(): List<MediaTrack> {
        val mp = mediaPlayer ?: return emptyList()
        val result = mutableListOf<MediaTrack>()
        
        try {
            val audioTracks = mp.getAudioTracks()?.filter { it.id != -1 }
            if (audioTracks != null) {
                val currentId = try { mp.audioTrack } catch (_: Exception) { -1 }
                audioTracks.forEachIndexed { index, desc ->
                    val info = TrackLabelInfo(title = desc.name)
                    result.add(
                        MediaTrack(
                            id = "vlc_audio_${desc.id}",
                            index = index,
                            label = TrackLabelFormatter.primary(info).ifBlank { "Audio ${index + 1}" },
                            language = parseLanguageFromLabel(desc.name),
                            isSelected = desc.id == currentId,
                            type = TrackType.AUDIO,
                            badges = TrackLabelFormatter.badges(info),
                        )
                    )
                }
            }
            
            val spuTracks = mp.getSpuTracks()?.filter { it.id != -1 }
            if (spuTracks != null) {
                val currentId = try { mp.spuTrack } catch (_: Exception) { -1 }
                spuTracks.forEachIndexed { index, desc ->
                    val info = TrackLabelInfo(title = desc.name)
                    result.add(
                        MediaTrack(
                            // Prefer the side-loaded subtitle's stable
                            // SubtitleSource.id (registered by the post-add
                            // diff in VlcSlaveRegistration) over the
                            // synthetic vlc id — mirrors ExoPlayer's
                            // SubtitleConfiguration.id and mpv's label registry,
                            // and is what lets a downloaded subtitle be resolved
                            // (and thus "Use"-activated) by id.
                            id = sideLoadedSubtitleIds[desc.id] ?: "vlc_sub_${desc.id}",
                            index = index,
                            label = TrackLabelFormatter.primary(info).ifBlank { "Subtitle ${index + 1}" },
                            language = parseLanguageFromLabel(desc.name),
                            isSelected = desc.id == currentId,
                            type = TrackType.SUBTITLE,
                            badges = TrackLabelFormatter.badges(info),
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        
        return result
    }

}

// ── Pure policy surface ──────────────────────────────────────────────────────
// The three declarations below are the decision half of the engine's
// handle-cache work, extracted as pure, libVLC-free logic so the shipped
// decisions are the tested decisions (the LibVlcAudioMappings /
// VlcSlaveRegistration precedent). They reference no Android API and no
// org.videolan type; the engine is the sole caller.

/**
 * The libVLC instance option list for one load — the single source of the
 * `libvlc_new` argv, and therefore the exact cache key the handle cache
 * compares (structural list equality: an equal list means an identical native
 * instance config, so reusing the cached handle is observationally equivalent
 * to rebuilding it).
 *
 * Total and deterministic: every input is a plain config value or a Boolean —
 * no context, no native reads — which is what makes both the list content and
 * the equality policy host-test-pinnable without a LibVLC instance. The
 * per-Media options (video filters, subtitle freetype rows, headers, start
 * time) are NOT part of this list — they ride [Media.addOption] in
 * `LibVlcPlayerEngine.buildMedia` and never affect instance identity.
 *
 * Option order is load-bearing only in one spot (the channel cap is appended
 * AFTER the channel-mix mode so the stricter `--stereo-mode` wins VLC's
 * last-wins duplicate resolution) but is kept fully deterministic everywhere:
 * the list doubles as the reuse key, and a stable order is what makes the
 * binge advance a bit-identical match.
 */
internal fun buildLibVlcInstanceOptions(
    config: EngineConfig,
    preferredAudioLanguage: String?,
    preferredSubtitleLanguage: String?,
    hasRenderer: Boolean,
    isLowRamDevice: Boolean,
): List<String> {
    val vlcCfg = (config.engineSpecific as? LibVlcEngineConfig) ?: LibVlcEngineConfig()

    val options = arrayListOf(
        "--aout=${vlcCfg.audioOutput.key}",
    )

    preferredAudioLanguage?.takeIf { it.isNotBlank() }?.let { language ->
        options.add("--audio-language=$language")
    }
    preferredSubtitleLanguage?.takeIf { it.isNotBlank() }?.let { language ->
        options.add("--sub-language=$language")
    }

    if (vlcCfg.audioTimeStretch) {
        options.add("--audio-time-stretch")
    }

    if (vlcCfg.skipLoopFilter > 0) {
        options.add("--avcodec-skiploopfilter")
        options.add(vlcCfg.skipLoopFilter.toString())
    }
    if (vlcCfg.skipFrame > 0) {
        options.add("--avcodec-skip-frame")
        options.add(vlcCfg.skipFrame.toString())
    }
    options.add("--avcodec-skip-idct")
    options.add("0")

    if (vlcCfg.decoderThreads > 0) {
        options.add("--avcodec-threads=${vlcCfg.decoderThreads}")
    }

    val networkCaching = when {
        vlcCfg.networkCaching > 0 -> vlcCfg.networkCaching
        isLowRamDevice -> 1500
        else -> 3000
    }
    options.add("--network-caching=$networkCaching")

    if (isLowRamDevice) {
        // Low-RAM tradeoff: VLC's clock synchronisation periodically
        // adjusts the playback clock to keep audio/video aligned, which
        // costs CPU on memory-constrained devices. Disabling it here
        // reduces decode contention (avoiding stutter / dropped frames)
        // at the cost of potential long-term A/V drift on long streams.
        // Revisit if drift reports surface for the low-RAM tier; the
        // escape hatch is to lower `decoderThreads`/`skipFrame` instead.
        options.add("--clock-jitter=0")
        options.add("--clock-synchro=0")
    }

    if (vlcCfg.dropLateFrames) {
        options.add("--drop-late-frames")
    }
    if (vlcCfg.skipFrames) {
        options.add("--skip-frames")
    }

    if (config.audioDelayMs != 0L) {
        options.add("--audio-desync=${config.audioDelayMs.toInt()}")
    }

    if (config.audioPassthrough && !hasRenderer) {
        // The enabled-codec allowlist replaces the legacy fixed list;
        // an empty set composes nothing (no bitstreaming) — see
        // libVlcPassthroughCodecList.
        libVlcPassthroughCodecList(config.audioPassthroughCodecs)?.let { codecs ->
            options.add("--codec=$codecs")
        }
    }

    if (hasRenderer) {
        options.add("--sout-keep")
        options.add("--sout-chromecast-conversion-quality=2")
    }

    when (config.audioEffects.channelMixMode) {
        ChannelMixMode.STEREO_DOWNMIX -> options.add("--stereo-mode=stereo")
        ChannelMixMode.MONO -> options.add("--stereo-mode=mono")
        ChannelMixMode.SURROUND_UPMIX -> options.add("--stereo-mode=surround")
        ChannelMixMode.AUTO -> {}
    }

    // The channel cap AFTER the channel-mix mode: when both want a
    // --stereo-mode value the stricter cap wins (VLC resolves duplicate
    // options last-wins).
    libVlcChannelCapOption(config.audioEffects.maxAudioChannels)?.let { options.add(it) }

    // Night mode + audio normalization share the ONE `--audio-filter`
    // option (a duplicate `--audio-filter` resolves last-wins, so the
    // filters compose into a single comma list), and when both want the
    // compressor filter — libVLC exposes a single filter instance — ONE
    // param set applies, night mode's (the deliberate user choice; the
    // DYNAMIC arm's fixed pair below is skipped). Like every other audio
    // effect here this is a load-time option: a mid-playback toggle takes
    // the documented reload path (see LibVlcPlayerEngine.onConfigChanged).
    val audioFilters = LinkedHashSet<String>()
    if (config.audioEffects.nightModeEnabled) {
        audioFilters += "compressor"
    }
    if (config.audioEffects.audioNormalizationEnabled) {
        when (config.audioEffects.audioNormalizationMode) {
            AudioNormalizationMode.DYNAMIC -> audioFilters += "compressor"
            AudioNormalizationMode.TRACK, AudioNormalizationMode.ALBUM -> audioFilters += "normvol"
            AudioNormalizationMode.NONE -> {}
        }
    }
    if (audioFilters.isNotEmpty()) {
        options.add("--audio-filter=${audioFilters.joinToString(separator = ",")}")
    }
    if (config.audioEffects.nightModeEnabled) {
        options.addAll(libVlcNightModeCompressorOptions(config.audioEffects.nightModeStrength))
    }
    if (config.audioEffects.audioNormalizationEnabled &&
        !config.audioEffects.nightModeEnabled &&
        config.audioEffects.audioNormalizationMode == AudioNormalizationMode.DYNAMIC
    ) {
        options.add("--compressor-ratio=3")
        options.add("--compressor-threshold=-18")
    }
    if (config.audioEffects.audioNormalizationEnabled &&
        (config.audioEffects.audioNormalizationMode == AudioNormalizationMode.TRACK ||
            config.audioEffects.audioNormalizationMode == AudioNormalizationMode.ALBUM)
    ) {
        options.add("--norm-max-level=0.8")
    }

    return options
}

/**
 * The cached-handle slot behind `LibVlcPlayerEngine`'s libVLC reuse: holds the
 * live instance together with the option list that produced it, and answers
 * the two questions each load asks — is the cached handle good for these
 * options, and what must be retired before a new one is installed.
 *
 * Pure and generic (no Android, no org.videolan type) so the reuse/retire
 * policy is pinnable without a LibVLC instance, the VlcSlaveRegistration
 * precedent. NOT thread-safe by design: every call runs on the engine's main
 * thread; the serialized release thread receives only the retired object the
 * engine hands it — it never touches this slot, which is the invariant that
 * makes "a stale release can never destroy a handle a newer load is reusing"
 * structural rather than guarded.
 */
internal class VlcHandleCache<H : Any> {

    private var handle: H? = null
    private var producingOptions: List<String>? = null

    /** The live handle regardless of options — the reload paths' handle read. */
    val current: H? get() = handle

    /**
     * The cached handle when it was produced by EXACTLY [options] (structural
     * list equality), else null. Null also when the cache is empty — a retired
     * or never-filled slot never serves a load.
     */
    fun reusableFor(options: List<String>): H? {
        val cached = handle ?: return null
        return cached.takeIf { producingOptions == options }
    }

    /**
     * Installs [handle] as the product of [options]. The key is stored as a
     * defensive copy: the list handed to `LibVLC`'s constructor is iterated
     * (not mutated) by libVLC, but the slot outlives the load call, so its key
     * must not alias a list a caller could keep mutating.
     */
    fun install(handle: H, options: List<String>) {
        this.handle = handle
        this.producingOptions = options.toList()
    }

    /**
     * Drops the cached handle and returns it for the caller's release
     * schedule (null when the slot was empty). After this call the handle can
     * no longer be reached through the cache — no later lookup, reload or
     * load can adopt an instance whose destruction is already scheduled.
     */
    fun evict(): H? {
        val retired = handle
        handle = null
        producingOptions = null
        return retired
    }
}

/**
 * The serialized retire scheduler for retired libVLC handles — the decision
 * half of the `VlcRelease` HandlerThread machinery (the `MpvRelease` twin),
 * extracted as pure logic so the generation policy is pinnable without
 * Android threading: the engine supplies [dispatch] (`Handler.post` on the
 * release thread), [destroy] (`LibVLC.release`) and [onSuperseded]
 * (`Log.w`) as seams.
 *
 * Generation policy — the ordering guarantee behind the whole retire path:
 * every [retire] bumps a monotone counter and posts a closure carrying the
 * generation it was scheduled under; the closure re-reads the counter when it
 * runs (the release thread serializes closures, so they observe the counter
 * in schedule order). The check is an ordering ASSERTION, not a skip-guard:
 * each closure captured its own handle object, and the engine cleared the
 * cache slot synchronously BEFORE this schedule could even be posted — so a
 * superseded generation can only mean a newer retire queued behind this one
 * on the same serialized thread, holding a DIFFERENT object. Skipping a
 * superseded closure would leak its handle; every closure therefore destroys
 * its capture unconditionally, and the generation surfaces the supersede
 * order through [onSuperseded] for diagnosis. ("Superseded" here is expected
 * on a rapid option flip-flop — two retires in one load burst — not an
 * error.)
 *
 * Memory visibility: the counter is `@Volatile` — written on the main thread
 * in [retire], read on the release thread inside the closures; monotone
 * increments make any observed value sound (a closure never sees a generation
 * older than everything scheduled before it).
 *
 * Not thread-safe beyond that contract: [retire] must be called from the
 * engine's main thread (the callers are `load` and `release`), which is what
 * keeps generation assignment and cache-slot eviction in one place.
 */
internal class VlcHandleReleaseQueue<H : Any>(
    /** Submits a release closure — `releaseHandler.post` on Android. */
    private val dispatch: (release: () -> Unit) -> Unit,
    /** Destroys one retired handle — `LibVLC.release` on Android. */
    private val destroy: (H) -> Unit,
    /** Supersede telemetry, carrying (scheduled, current) — `Log.w` on Android. */
    private val onSuperseded: (scheduled: Int, current: Int) -> Unit = { _, _ -> },
) {

    @Volatile
    private var generation = 0

    /**
     * Schedules [handle] for destruction on the serialized release thread.
     * Call-side contract: the handle must already be unreachable through the
     * engine's cache (the eviction happens synchronously before this call).
     */
    fun retire(handle: H) {
        generation += 1
        val scheduled = generation
        dispatch {
            if (scheduled != generation) {
                onSuperseded(scheduled, generation)
            }
            destroy(handle)
        }
    }
}

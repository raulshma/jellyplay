package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context

import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.SurfaceHolder
import android.view.View
import `is`.xyz.mpv.BaseMPVView
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import com.raulshma.jellyplay.core.data.playback.DialogueBoostHelper
import com.raulshma.jellyplay.core.data.playback.EqualizerHelper
import com.raulshma.jellyplay.core.data.playback.NightModeHelper
import com.raulshma.jellyplay.core.model.DecoderMode
import com.raulshma.jellyplay.core.model.MpvAudioOutput
import com.raulshma.jellyplay.core.model.MpvEngineConfig
import com.raulshma.jellyplay.core.model.MpvFrameDrop
import com.raulshma.jellyplay.core.model.MpvHwdec
import com.raulshma.jellyplay.core.model.MpvScaler
import com.raulshma.jellyplay.core.model.MpvSkipLoopFilter
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.formatFixed
import com.raulshma.jellyplay.core.model.parseMpvConfigOptions
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.TrackType
import com.raulshma.jellyplay.core.model.VideoEffectsConfig
import com.raulshma.jellyplay.feature.player.video.engine.EnginePlaybackState
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvBinding
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvCore
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvEndFileError
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvIntakeHost
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvIntakeValue
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvLoadOptionsPlan
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvProperties
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvStatsProjection
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvStatsReads
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvStallRecoveryAction
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvSubtitleOwnership
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvSubtitleSideLoadPlan
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvSubtitleStyleApplier
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvSubtitleStylePhase
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvUserSubtitleKeys
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvVideoEffectChain
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvPropertySurface
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvSurfaceReattachDecision
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvSurfaceReattachPolicy
import com.raulshma.jellyplay.feature.player.video.engine.mpv.resolveMpvFramePresentation

internal fun applyMpvAdmissionIntent(core: MpvCore, pauseRequested: Boolean) {
    if (pauseRequested) core.pause() else core.play()
}

class MpvPlayerEngine(
    private val context: Context,
    private val fontProvider: AndroidFontProvider,
) : ReloadablePlayerEngine(context), AndroidSurfaceProvider {

    companion object {
        private const val TAG = "MpvPlayerEngine"
        // The reattach vo-restore's last-resort fallback (both stashes null —
        // unreachable while the view initializes normally). Matches the
        // engine's default output (MpvVideoOutput.GPU_NEXT).
        private const val DEFAULT_VO = "gpu-next"
        // The stall watchdog's pulse cadence — matches the position ticker's
        // 1 Hz default the watchdog's confirm windows were tuned against.
        private const val WATCHDOG_TICK_MS = 1_000L
        // The load-verification window: a healthy loadfile produces its
        // start-file well inside one second (the green runs: 0.5-1.2s);
        // past this, a deferred or dropped loadfile needs the direct bridge.
        private const val LOAD_CONFIRM_MS = 3_000L
        private const val LOAD_RETRIES_MAX = 2
        // Upper bound on how long the cheap-scalar guard in
        // updateVideoStatsOnly may skip the full property re-read.
        private const val FULL_STATS_REREAD_MS = 2_000L
        private val STATIC_STATS_STRING_KEYS = setOf(
            "video-format",
            "hwdec-current",
            "current-tracks/audio/codec",
            "audio-codec-name",
            "audio-codec",
        )
        private val STATIC_STATS_DOUBLE_KEYS = setOf(
            "video-params/w",
            "video-params/h",
            "container-fps",
            "audio-params/samplerate",
            "audio-params/channel-count",
        )
        // Prefix/text filter for which verbose (below WARN) mpv messages are
        // surfaced in debug builds. Covers the subtitle/font/render pipeline
        // (sub/ass/libass/vtt/srt) plus the demux/vo/decode paths that feed it,
        // so a no-render bug can be traced end-to-end without logcat drowning.
        private val MPV_SUBTITLE_LOG_PATTERN =
            Regex("(?i)(sub|subtitle|libass|webvtt|vtt|srt|ssa|ass|ffmpeg|http|stream|vo/|demux|cplayer|vd)")
        // Split pattern for [executeUserCommand]'s raw command line — hoisted
        // because the split compiles it on every mpv command dispatch.
        private val WHITESPACE_REGEX = Regex("\\s+")
    }

    private val isLowRamDevice by lazy { EngineDeviceProfile.isLowRamDevice(context) }

    // KMP seam: the legacy module's BuildConfig.DEBUG gate, replaced
    // by the runtime FLAG_DEBUGGABLE read (DataBuildFlags.android precedent —
    // the KMP library plugin generates no BuildConfig). Same value for every
    // standard build type; the three call sites are debug-logging gates.
    private val debugBuild by lazy {
        (context.applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    override val capabilities = EngineCapabilityMatrix.MPV
    override val zoomSafeSubtitleStrategy = ZoomSafeSubtitleStrategy.COMPOSE_CUE
    override val displayName: String = PlayerType.MPV.displayName

    // Read side of the ownership gate (the snapshot lives on [core] — the
    // shared MpvCore ownership choreography): the subtitle-style UI renders
    // its custom-config notice (owned keys, ASS case, quoting trap) from this
    // snapshot, so the explanation always matches what the writes skip.
    override val subtitleStyleOwnership: MpvSubtitleOwnership
        get() = core.ownershipSnapshot

    // The currently-displayed subtitle line, exposed to the screen for the
    // zoom-safe Compose overlay (zoomSafeSubtitleStrategy = COMPOSE_CUE).
    // Distinct from the accumulated [currentCues] history: this is the single
    // live line, cleared on blank/track-switch/stop. Driven by mpv's `sub-text`
    // property (ASS override tags already stripped by mpv).
    // Backing flow: the state chassis's `_liveSubtitleCue` (written by the
    // shared [MpvCore] fold machinery).

    private var mpvView: PlayerMPVView? = null
    private var pendingRequest: PlaybackRequest? = null
    // Transport commands can arrive before the Compose video surface creates
    // the native handle. Replay pause and speed after playFile instead of losing them.
    private var pauseRequested = false
    private var requestedPlaybackSpeed = 1f

    // ── time-pos dispatch dedupe (see the postInitOptions observe KDoc) ─────
    // The observer events and the reset sites below all run on the main
    // looper, so the stateful dedupe needs no synchronization.
    private val timePosDedupe = TimePosDedupe()

    // ── Stall watchdog (the mpv recovery choreography) ──────────────────────
    // The wedged-session rescues live on [MpvCore] now (the ratified term's
    // wiring home): the per-load decision state, the mpv log evidence that
    // the zero-copy hwdec path is implicated, the session-sticky hwdec
    // override and the precedence ladder it tops. This engine keeps only the
    // wiring call sites (initOptions ladder, per-load reset via beginLoad,
    // onConfigChanged retirement, the ticker tick, the log-detector feed)
    // and the platform residue the core's Hosts callbacks carry — the
    // throwing `hwdec` write and the shipped Log.w/Log.e recovery lines.

    // Android audio session id generated via AudioManager and pushed into
    // mpv's audiotrack/aaudio outputs so Android AudioEffects (dialogue
    // boost, night mode) can bind to mpv's output. Previously read back
    // the string property "audio-device-id" as an int, which always
    // threw and returned 0 — leaving the effect chain unbound.
    @Volatile private var generatedAudioSessionId: Int = 0

    // mpv handles its own internal EQ via af filters; this helper exists
    // solely to host the dialogue-boost overlay (see DialogueBoostHelper
    // kdoc) on the engine's audio session. User EQ settings never flow
    // through it — the helper stays at FLAT base levels with only the
    // boost offsets overlaid.
    private val equalizerHelper = EqualizerHelper()
    private val dialogueBoost = DialogueBoostHelper(equalizerHelper)
    private val nightMode = NightModeHelper()

    // The engine-agnostic session-effect trio over the generated session id
    // (attach/apply/release + the equalizer/dialogue-boost co-enabling
    // call) — the same choreography AudioEffectChain composes on the Exo
    // path; mpv's normalization and rumble-cut DSP stays in the af chain.
    private val sessionTrio = AudioSessionEffectTrio(
        equalizerHelper = equalizerHelper,
        dialogueBoost = dialogueBoost,
        nightMode = nightMode,
    )

    // The Android [MpvBinding] over this view's mpv handle — the platform
    // seam of the shared [MpvCore] choreography (writes absorb this JNI
    // wrapper's throw-on-failure contract with the shipped log; commands
    // propagate the throw so the core's transport-error seam keeps the
    // shipped per-op logs; reads default exactly like the former
    // inline try/getProperty/catch bodies).
    private val binding = AndroidMpvBinding()

    /**
     * The host residue: the callbacks only THIS engine implements (the
     * debug-only logs, the `postDelayed` delayed-track-refresh slots, the
     * `sub-reload` style extra, the audio-session-less transport logs). The
     * shared choreography invokes them exactly where the former hand-mirrored
     * bodies ran their platform extras.
     */
    private val coreHosts = object : MpvCore.Hosts() {
        override fun onTransportError(op: String, error: Throwable) {
            Log.w(TAG, "Failed to $op", error)
        }

        override fun onSubVisibilityObserved(visible: Boolean) {
            Log.d(TAG, "MPV subtitle visibility changed to $visible")
        }

        override fun scheduleTrackRefresh(reason: String, delayMs: Long) {
            // Delayed refreshes enumerate late-arriving tracks on
            // HLS/transcoded streams and must NOT be cancelled by an
            // intervening immediate refresh, so they keep their own
            // postDelayed slot.
            //
            // buildTracks() runs on the MAIN thread (not Dispatchers.IO):
            // release() also runs on main and posts mpv_terminate_destroy to
            // a background thread. Reading on main serialises the
            // getPropertyNode JNI call against destroy — a main-thread read
            // that has already started always finishes before release() can
            // post destroy, so the mpv handle is never used concurrently from
            // two threads. Offloading to Dispatchers.IO previously widened a
            // use-after-free window that hung the player during
            // subtitle-reload engine swaps (ANR).
            val action = Runnable {
                if (core.released) return@Runnable
                val tracks = try {
                    core.buildTracks()
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to refresh MPV tracks ($reason)", e); return@Runnable
                }
                // The delayed slot's own landing (same change-guard the
                // immediate/coalesced path gets from the core's flow write).
                if (tracks != _availableTracks.value) {
                    _availableTracks.value = tracks
                }
                if (debugBuild) {
                    Log.d(TAG, "MPV tracks refreshed ($reason): ${describeTracks(tracks)}")
                }
            }
            mainHandler.postDelayed(action, delayMs)
        }

        override fun onTracksPublished(tracks: List<MediaTrack>, reason: String) {
            invalidateStaticStatsCache()
            // The landing is the core's (change-guarded against the same flow
            // value the former guard compared); this log is the shipped extra.
            if (debugBuild) {
                Log.d(TAG, "MPV tracks refreshed ($reason): ${describeTracks(tracks)}")
            }
        }

        private fun describeTracks(tracks: List<MediaTrack>): String {
            val audio = tracks.filter { it.type == TrackType.AUDIO }
            val subtitles = tracks.filter { it.type == TrackType.SUBTITLE }
            val selectedSubtitle = subtitles.firstOrNull { it.isSelected }?.let { "${it.index}:${it.label}" } ?: "none"
            return "audio=${audio.size}, subtitles=${subtitles.size}, selectedSubtitle=$selectedSubtitle, " +
                "subtitleTracks=${subtitles.take(8).joinToString { "${it.index}:${it.label}${if (it.isSelected) "*" else ""}" }}" +
                if (subtitles.size > 8) ", ..." else ""
        }

        override fun onTrackBuildFailed(reason: String, error: Throwable) {
            Log.w(TAG, "Failed to refresh MPV tracks ($reason)", error)
        }

        override fun onStartFile() {
            // Surface side-loaded subs + early track entries. mpv's
            // track-list observer does not reliably fire for externally added
            // (sub-add) tracks or for the demuxer entries of an
            // HLS/transcoded stream that resolve slightly after start-file,
            // so re-poll explicitly. (The two delayed slots moved ahead of
            // the fold application here; their bodies run >= 200 ms later
            // either way — the fold does not touch tracks.)
            core.flushPendingSubtitles()
            core.refreshTracks("start-file", delayMs = 200)
            core.refreshTracks("start-file-late", delayMs = 800)
        }

        override fun onBeforeFileLoaded() {
            // For HLS/transcoded streams the demuxer populates audio
            // track-list entries asynchronously after FILE_LOADED; a single
            // immediate read races ahead of that and yields an empty audio
            // picker. Re-poll after a short delay so late-arriving
            // audio/subtitle tracks are enumerated.
            core.refreshTracks("file-loaded")
            core.refreshTracks("file-loaded-late", delayMs = 500)
        }

        override fun onStyleApplied(style: SubtitleStyle) {
            // Runtime extra of the style-apply funnel: debug render-state log
            // (the shared applier owns live property writes, so no sub-reload
            // is needed and issuing one flushes stacked mid-window ASS cues).
            logSubtitleRenderState("style")
        }

        override fun onUnsalvageableConfKeys(keys: Set<String>) {
            Log.w(
                TAG,
                "mpv.conf: values dropped by mpv's conf parser (unquoted # starts a comment; " +
                    "quote values like sub-color=\"#FF0000\"): $keys",
            )
        }

        override fun emitSubAdd(add: MpvSubtitleSideLoadPlan.SubAdd): Boolean {
            val m = mpvView?.mpv ?: return false
            val sub = add.source
            Log.d(
                TAG,
                "Adding Jellyfin subtitle to MPV: id=${sub.id}, label='${add.label}', lang=${sub.language}, " +
                    "codec=${sub.codec}, default=${sub.isDefault}, forced=${sub.isForced}, flags=${add.flags}, " +
                    "url=${redactSensitive(sub.url)}"
            )
            return try {
                // Android transport spelling: mpv cannot open File.toURI()'s
                // single-slash file:/ URIs ([mpvOpenableUrl]), and a blank
                // language OMITS the `lang` arg entirely (desktop passes "").
                val language = sub.language?.takeIf { it.isNotBlank() }
                if (language == null) {
                    m.command(MpvProperties.CMD_SUB_ADD, mpvOpenableUrl(sub.url), add.flags, add.label)
                } else {
                    m.command(MpvProperties.CMD_SUB_ADD, mpvOpenableUrl(sub.url), add.flags, add.label, language)
                }
                true
            } catch (e: Exception) {
                // Per-row containment lives here (inside the executor seam) so
                // one bad add never aborts the rest of the batch.
                Log.e(TAG, "Failed to add Jellyfin subtitle: ${redactSensitive(add.source.url)}", e)
                false
            }
        }

        override fun onSubAddOk(source: SubtitleSource, add: MpvSubtitleSideLoadPlan.SubAdd) {
            Log.d("SubtitleUse", "mpv sub-add ok: id=${source.id}, label='${add.label}', url=${redactSensitive(source.url)}")
            core.refreshTracks("addExternalSubtitle", delayMs = 500)
        }

        override fun onSubAddSkipped(reason: String) {
            Log.d(TAG, "Skipping duplicate subtitle ($reason)")
        }

        override fun onPendingSubtitlesFlushed() {
            logSubtitleRenderState("sub-add")
        }

        override fun subtitleDelayMs(): Long = currentConfig.subtitleDelayMs

        override fun fallbackFontFamily(): String? = fontProvider.bundledFallbackFamilyName()

        override fun subStartSeconds(): Double? = core.cachedSubStartSec.takeIf { it >= 0 }

        // ── mpv recovery choreography residue (the shared wiring is the core's;
        // these are this engine's shipped transports + log lines, verbatim). ──

        override fun writeStallHwdec(value: String) {
            // The THROWING raw write (not the absorbing binding): a failed
            // switch must abort the recovery — the shipped single-try body
            // skipped the kick when the hwdec write failed.
            mpvView?.mpv?.setPropertyString(MpvProperties.HWDEC, value)
        }

        override fun onStallRecoveryIssued(
            action: MpvStallRecoveryAction,
            appliedHwdecValue: String?,
            frozenPositionMs: Long,
        ) {
            if (appliedHwdecValue != null) {
                Log.w(
                    TAG,
                    "Stall watchdog: zero-copy hwdec implicated — switching hwdec to " +
                        "$appliedHwdecValue and kicking the play loop"
                )
            } else {
                Log.w(
                    TAG,
                    "Stall watchdog: play loop wedged at ${frozenPositionMs}ms " +
                        "(position frozen while playing) — kicking with a seek restart"
                )
            }
        }

        override fun onStallRecoveryFailed(action: MpvStallRecoveryAction, error: Throwable) {
            Log.e(TAG, "Stall watchdog recovery failed", error)
        }

        override fun writeTargetColorspaceHint(value: String) {
            // The local-handle write with the shipped silent-absorb contract:
            // a throw (an older bundled libmpv without the property) reaches
            // the core's catch, which leaves the change-cache unset so the
            // write retries — the probe then reports SDR and the tone-mapping
            // preset stands. `mpvView` null is a no-op write that still
            // caches (the shipped shape).
            mpvView?.mpv?.setPropertyString(MpvProperties.TARGET_COLORSPACE_HINT, value)
        }
    }

    /**
     * The shared mpv choreography ([MpvCore], player-video commonMain) over
     * this engine's [binding] and [coreHosts]: the property-intake funnel +
     * cached playback scalars, the fold wiring, the track/side-load
     * machinery, the transport + subtitle-style + aspect choreography and
     * the config-ownership snapshot. `by lazy` because the [MpvCore.Hosts]
     * callbacks close over `core` (and [MpvCore] takes the hosts) — lazy
     * breaks the reference cycle; every access happens post-construction.
     */
    private val core: MpvCore by lazy {
        MpvCore(
            host = MpvIntakeHost.ANDROID,
            binding = binding,
            isPlayingFlow = _isPlaying,
            playbackStateFlow = _playbackState,
            currentCuesSink = _currentCues,
            liveSubtitleCueSink = _liveSubtitleCue,
            bufferedRangesSink = _bufferedRanges,
            availableTracksSink = _availableTracks,
            errorSink = { error -> _errorFlow.tryEmit(error) },
            // Android publishes the buffered scalar from its ticker (clamped
            // to the duration) — no observer-cadence sink.
            bufferedSink = null,
            scopeProvider = { engineScope },
            hosts = coreHosts,
            // The Android seek path has always waited for the `time-pos`
            // observer (no write-through); speed is observed and write-through
            // cached so playbackSpeed never pays a synchronous JNI read.
            eagerSeekPositionCache = false,
            cacheSpeedPropertyWrites = true,
            // The START_FILE flush covers the load-time batch; runtime adds
            // plan immediately (the shipped shape).
            queueSubtitlesBeforeFileLoaded = false,
        )
    }

    // The observer-cached playback scalars (`cachedPositionMs` family), the
    // side-loaded-subtitle id registry, the fold applier and the track
    // coalescer live on [MpvCore] now — the former private field mirrors were
    // the last hand-maintained twins.

    /**
     * Dedicated background thread for native mpv teardown. [release] is invoked
     * from the Compose `onDispose` on the main thread; `BaseMPVView.destroy()`
     * runs `mpv_terminate_destroy()` which synchronously tears down the GPU
     * context, demuxer, network threads, and libass — blocking for hundreds of
     * ms to seconds. Routing stop+destroy onto this thread keeps the main
     * looper responsive on
     * player close. Created lazily so non-mpv engines pay nothing.
     *
     * Self-healing like [BasePlayerEngine.engineScope]: every release quits the
     * thread, so each read must return a live generation — a Handler cached
     * across releases would post into the quit looper, which silently discards
     * the message and skips the destroy entirely.
     */
    private var releaseThreadGeneration: HandlerThread? = null

    private val releaseThread: HandlerThread
        get() = releaseThreadGeneration
            ?.takeIf { it.isAlive }
            ?: HandlerThread("MpvRelease", android.os.Process.THREAD_PRIORITY_BACKGROUND)
                .also { it.start() }
                .also { releaseThreadGeneration = it }
    private val releaseHandler: Handler get() = Handler(releaseThread.looper)

    private inner class PlayerMPVView(
        ctx: Context,
    ) : BaseMPVView(ctx, null) {

        // ── Surface-reload policy state (issue #220 guard) ─────────────────
        // Both live on the VIEW because they describe THIS mpv handle's
        // session epoch; every surfaceCreated consults them through
        // [MpvSurfaceReattachPolicy]. Main-looper only (the surface
        // callbacks and the observer both run there) — no sync needed.

        /**
         * A `playFile` load has been issued or armed on this handle and its
         * start-file has not arrived yet. With a surface, libmpv 0.2.2 issues
         * loadfile immediately; otherwise surfaceCreated issues it. Armed in
         * [playDirect], closed by the observer's START_FILE arm below.
         */
        var awaitingInitialStartFile: Boolean = false

        /**
         * At least one file has fully started on this handle — the
         * initial-load window has closed at least once; every LATER surface
         * recreation is a mid-session re-attach that must never reload.
         */
        var hasEverStartedFile: Boolean = false

        private val surfaceReattachPolicy = MpvSurfaceReattachPolicy()

        // The video output the reattach arm restores. Most-truthful first:
        // the live `vo` property read the moment the surface dies (the ACTIVE
        // driver, captured before the lib's `surfaceDestroyed` nulls it), then
        // the app's configured output recorded at view creation, then the
        // engine default.
        private var voAtSurfaceLoss: String? = null
        var configuredVo: String? = null

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            // Stash the ACTIVE video output before the lib's surfaceDestroyed
            // nulls it (setPropertyString("vo", "null")) — the reattach arm
            // restores exactly this driver. Reading the property (not the
            // config) honors anything that legitimately moved vo at runtime.
            voAtSurfaceLoss = runCatching { mpv.getPropertyString("vo") }
                .getOrNull()
                ?.takeUnless { it.isBlank() || it == "null" }
            // The counter sample deliberately stays OUT of the destroy path:
            // the VO is being torn down, and a teardown-time miss must not
            // latch the watchdog's "counter unavailable" state. The
            // reattach-side capture owns the epoch.
            Log.d(TAG, "MPV surface destroyed: vo stash '${voAtSurfaceLoss ?: "<none>"}'")
            super.surfaceDestroyed(holder)
        }

        /**
         * The issue-#220 guard. In libmpv 0.2.2, `playFile` issues `loadfile`
         * immediately when a surface exists; otherwise it records the path for
         * `surfaceCreated`. The policy keeps that initial-load window narrow
         * and makes every later surface recreation a no-reload re-attach:
         *
         * - RESTART: a deferred initial load must be consumed by the first
         *   surfaceCreated, but a surface re-create after START_FILE must never
         *   reload the item or lose its position.
         *
         * - BLACK (device-proven on the POCO F1, round 2): `surfaceDestroyed`
         *   writes the runtime property `vo=null`, and a re-attach that does
         *   not restore `vo` leaves the video output DOWN —
         *   `VO: [null] 1920x804 nv12`, `h264_mediacodec: Both surface and
         *   native_window are NULL` — the playhead advances and audio plays
         *   over a black screen. And even with the VO back, a PAUSED session
         *   pushes no frame on its own.
         *
         * The policy splits the events: until START_FILE it delegates a deferred
         * initial load to the lib; every mid-session re-attach attaches WITHOUT
         * any loadfile, restores the video output stashed at destroy, and
         * re-presents the paused frame explicitly.
         */
        override fun surfaceCreated(holder: SurfaceHolder) {
            // The kick gate is READY-paused, not just "not playing":
            // - ENDED (keep-open holds EOF paused): the kick's absolute seek
            //   would flip mpv's eof-reached and silently break core.play()'s
            //   designed seek-to-0 restart — the frame is re-presented by
            //   that flow instead.
            // - BUFFERING: mpv is not actually paused — it pushes frames the
            //   moment the buffer fills, so the re-attach presents on its own.
            // - IDLE / ERROR: nothing presentable / the error veil owns the
            //   screen; a seek there is noise.
            val pausedMidFile = !_isPlaying.value &&
                _playbackState.value == EnginePlaybackState.READY
            val decision = surfaceReattachPolicy.onSurfaceCreated(
                awaitingInitialStartFile = awaitingInitialStartFile,
                hasEverStartedFile = hasEverStartedFile,
                paused = pausedMidFile,
            )
            when (decision) {
                MpvSurfaceReattachDecision.LibraryInitialLoad -> {
                    super.surfaceCreated(holder)
                    // After a real destroy, the lib's loadfile arm does NOT
                    // restore vo (its `vo = voInUse` restore lives only in the
                    // no-path arm of surfaceCreated — bytecode-verified), so a
                    // destroy→create INSIDE the initial-load window would fire
                    // the one-shot loadfile with runtime `vo` still null and
                    // render audio over black — issue #220's BLACK half inside
                    // the very window it was supposed to cover. Restore the
                    // stashed driver AFTER delegating: the lib has attached
                    // the new surface by now, and a runtime vo write re-inits
                    // the VO and renders the current track (the same
                    // choreography the Reattach arm relies on). Gated on the
                    // stash so the virgin pre-playFile attach — where the
                    // lib's own no-path restore applies — is not double-written.
                    voAtSurfaceLoss?.let { stash ->
                        // Same force-window the destroy half flipped to "no".
                        runCatching { mpv.setOptionString("force-window", "yes") }
                        runCatching { mpv.setPropertyString("vo", stash) }
                            .onFailure { Log.w(TAG, "MPV initial-load reattach: vo restore failed", it) }
                        Log.d(TAG, "MPV initial-load reattach: restored video output '$stash'")
                    }
                }
                is MpvSurfaceReattachDecision.Reattach -> {
                    Log.i(
                        TAG,
                        "MPV surface re-created mid-session (paused=${decision.rePresentFrame}) — " +
                            "re-attaching without reload (issue #220 guard)",
                    )
                    runCatching { mpv.attachSurface(holder.surface) }
                        .onFailure { Log.w(TAG, "MPV reattach: attachSurface failed", it) }
                    // Same force-window the lib's own surfaceCreated writes —
                    // the detach half (surfaceDestroyed) flipped it to "no".
                    runCatching { mpv.setOptionString("force-window", "yes") }
                    // Restore the video output the lib's surfaceDestroyed tore
                    // down (its `vo=null` runtime write). This mirrors the
                    // lib's own no-reload surfaceCreated arm (`vo = voInUse`),
                    // but with the ACTIVE driver stashed at destroy — the
                    // app's real configured output, not the lib's tracked
                    // default. Device-proven (POCO F1): without this the VO
                    // re-initializes as `[null]` and the screen stays black
                    // with a live playhead — the playhead+audio half of
                    // issue #220.
                    val voRestore = voAtSurfaceLoss ?: configuredVo ?: DEFAULT_VO
                    runCatching { mpv.setPropertyString("vo", voRestore) }
                        .onFailure { Log.w(TAG, "MPV reattach: vo restore failed", it) }
                    Log.d(TAG, "MPV reattach: restored video output '$voRestore'")
                    // Open the presentation epoch for the stall watchdog: the
                    // displayed-frame-count is cumulative for the handle, so
                    // pre-lock frames must not read as "frames presented".
                    // Null when the counter cannot answer on this libmpv
                    // build — no epoch then: an epoch against an unreadable
                    // counter deltas nothing and would suppress every
                    // post-reattach frame (see [displayedFrameCountUnavailable]).
                    reattachFrameEpoch = readDisplayedFrameCount(mpv)
                    Log.d(
                        TAG,
                        "MPV reattach: captured presentation epoch=${reattachFrameEpoch ?: "<counter unavailable>"}",
                    )
                    if (decision.rePresentFrame) {
                        val posMs = core.cachedPositionMs
                        if (posMs >= 0L) {
                            Log.d(TAG, "MPV reattach: paused session — re-presenting frame at ${posMs}ms")
                            // Frame-exact absolute seek: re-decodes and
                            // presents exactly the paused frame through the
                            // re-created video output. Inaudible — audio is
                            // paused. This is the SAME kick the stall
                            // watchdog's recovery uses, at the SAME position.
                            core.seekTo(posMs)
                        } else {
                            Log.d(TAG, "MPV reattach: paused session with no cached position — no re-present kick")
                        }
                    }
                }
            }
        }

        /**
         * The observer is a pure TRANSLATOR now: native callback shapes →
         * the shared [MpvCore.onPropertyChange] / event entries. Extraction
         * quirks (the typed overloads, the released guards, the eof arm's
         * live pause read, the sid/aid debug log) stay — every DECISION is
         * the core's.
         */
        private val observer = object : MPV.EventObserver {
            override fun eventProperty(property: String) {}
            override fun eventProperty(property: String, value: Long) {
                core.onPropertyChange(property, MpvIntakeValue.Whole(value))
            }
            override fun eventProperty(property: String, value: Double) {
                // The per-frame time-pos stream is deduped at dispatch — see
                // the observe-site KDoc in postInitOptions for the SyncPlay
                // constraint that pins the 50 ms window.
                if (property == MpvProperties.TIME_POS && !timePosDedupe.accept(value)) return
                core.onPropertyChange(property, MpvIntakeValue.Decimal(value))
            }
            override fun eventProperty(property: String, value: Boolean) {
                if (core.released) return
                core.onPropertyChange(
                    property,
                    MpvIntakeValue.Flag(value),
                    // Only the eof-reached arm's shipped body paid the live
                    // pause read (the fold's eof=false re-derivation input) —
                    // the conditional keeps the other flag arms JNI-free.
                    livePaused = if (property == MpvProperties.EOF_REACHED) {
                        binding.readFlag(MpvProperties.PAUSE)
                    } else {
                        true
                    },
                )
            }
            override fun eventProperty(property: String, value: String) {
                if (property == MpvProperties.SID || property == MpvProperties.AID) {
                    Log.d(TAG, "MPV $property changed to ${redactSensitive(value)}")
                    // A track change is one of the dedupe-resetting state
                    // changes — the next time-pos must land unthrottled.
                    timePosDedupe.reset()
                    invalidateStaticStatsCache()
                }
                core.onPropertyChange(property, MpvIntakeValue.Text(value))
            }
            override fun eventProperty(property: String, value: MPVNode) {
                when (property) {
                    // the range-level buffered surface. Node arrives parsed;
                    // only the three keys the shared decode reads are
                    // extracted (see [asBufferedRangesPayload]) — mpv emits
                    // this property several times per second on the main
                    // looper, and a whole-tree flatten deep-copied every
                    // range/cache subtree per event for keys nothing reads.
                    MpvProperties.DEMUXER_CACHE_STATE ->
                        core.onPropertyChange(
                            property,
                            MpvIntakeValue.Node,
                            nodePayload = value.asBufferedRangesPayload(),
                        )
                    else -> core.onPropertyChange(property, MpvIntakeValue.Node)
                }
            }
            override fun event(eventId: Int, data: MPVNode) {
                if (core.released) return
                when (eventId) {
                    MPV.mpvEvent.MPV_EVENT_START_FILE -> {
                        Log.d(TAG, "MPV start file; adding ${core.pendingSubtitles.size} Jellyfin subtitle source(s)")
                        // The loadfile landed — the verification record closes
                        // and the retry budget resets for the next load.
                        loadVerify = null
                        loadRetryCount = 0
                        // The surface-reload policy's initial-load window
                        // closes with the start-file: every LATER surface
                        // recreation is a mid-session re-attach that must
                        // never reload (see MpvSurfaceReattachPolicy).
                        awaitingInitialStartFile = false
                        hasEverStartedFile = true
                        // Fold first so play() cannot seek an old ENDED item to 0.
                        core.onStartFile()
                        applyMpvAdmissionIntent(core, pauseRequested)
                    }
                    MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> {
                        Log.d(TAG, "MPV file loaded")
                        invalidateStaticStatsCache()
                        core.onFileLoaded()
                    }
                    MPV.mpvEvent.MPV_EVENT_END_FILE -> {
                        // END_FILE is NOT end-of-content with keep-open=yes:
                        // true EOF keeps the file open and flips eof-reached
                        // (handled above). END_FILE here means mpv closed the
                        // demuxer mid-stream — a transcode session abort,
                        // network drop, HTTP redirect, or stop command. The
                        // data node carries {reason, error}; only act on it
                        // to avoid the previous bug where every END_FILE was
                        // treated as completion → playback stopped after a few
                        // seconds on transcoded/flaky HLS streams.
                        handleEndFile(data)
                    }
                }
            }
        }

        private val logObserver = object : MPV.LogObserver {
            override fun logMessage(prefix: String, level: Int, text: String) {
                logMpvMessage(prefix, level, text)
            }
        }

        override fun initOptions() {
            val configDir = mpvConfigDir
            mpv.setOptionString(MpvProperties.CONFIG, "yes")
            mpv.setOptionString(MpvProperties.CONFIG_DIR, configDir.absolutePath)

            val fontsDir = fontProvider.provideFontsDir()
            // App default, but yields to a user-owned sub-fonts-dir (mpv.conf
            // or the in-app advanced config): power users may point libass at
            // their own font folder — see the provider note below.
            mpv.safeSetOptionUnlessUserOwned(MpvProperties.SUB_FONTS_DIR, fontsDir.absolutePath)
            // Force the libass font provider off — the app DEFAULT, and like
            // sub-fonts-dir above it yields to a user-owned key. On some
            // devices libass's fontconfig provider fails to initialize ("can't
            // find selected font provider" — observed on Adreno 509 / Nokia
            // 6.1 Plus under app isolation, with OR without a FONTCONFIG_FILE
            // env override), and EVERY subtitle then rasterizes to an empty
            // bitmap. With "none", libass resolves fonts solely from
            // sub-fonts-dir (the bundled subfont.ttf + any user-installed
            // .ttf) plus the ASS `sub-font` default set below. System
            // fontconfig aliasing is lost, but that is strictly better than no
            // subtitles at all, and ASS tracks usually embed their own fonts
            // (mkv attachments), which libass loads via the demuxer regardless
            // of provider. A user who overrides the provider owns the
            // consequence: system fonts (e.g. Roboto) resolve only if the
            // provider can actually see them.
            mpv.safeSetOptionUnlessUserOwned(MpvProperties.SUB_FONT_PROVIDER, "none")
            // Default the requested family to the bundled fallback's own family
            // so libass matches it exactly under the none provider. Overridden
            // per-style by the shared MpvSubtitleStyleApplier when the user picks a
            // font, and ASS tracks ignore sub-font unless sub-ass-override=force.
            // Yields to a user-owned sub-font like every other styling key —
            // this is an init option, so an ungated write would beat mpv.conf.
            fontProvider.bundledFallbackFamilyName()?.let { mpv.safeSetOptionUnlessUserOwned(MpvProperties.SUB_FONT, it) }

            val mpvCfg = (currentConfig.engineSpecific as? MpvEngineConfig) ?: MpvEngineConfig()

            // The watchdog's stall override wins: once the zero-copy path has
            // wedged on this engine instance, every fresh handle starts on the
            // copy path (the sticky value survives release-as-reset re-inits
            // precisely so the next item doesn't re-wedge for another confirm
            // window). The ladder (override > user config) is the core's
            // [MpvCore.stallAwareHwdecValue]; user config below is the
            // default when no override is armed.
            val hwdecValue = core.stallAwareHwdecValue(
                mpvCfg.hwdecOverride?.key
                    ?: decoderModeToHwdec(currentConfig.decoderMode),
            )
            mpv.setOptionString(MpvProperties.HWDEC, hwdecValue)
            mpv.setOptionString(MpvProperties.HWDEC_CODECS, "all")

            val aoValue = buildString {
                append(mpvCfg.audioOutput.key)
                mpvCfg.audioFallback?.let { append(",").append(it.key) }
            }
            mpv.setOptionString(MpvProperties.AO, aoValue)
            // gpu-context / opengl-es are NOT set: the is.xyz.mpv BaseMPVView
            // binding (io.github.abdallahmehiz:mpv-android-lib) creates its own
            // GLES context internally, so these options are redundant and can
            // race with the binding's own context setup. mpvkt — the reference
            // app for this exact binding — sets neither.
            // Size subtitles against the video frame, not the OS window. With
            // "yes" (window-relative), rotating to portrait grows the window
            // height ~2x and blows the captions up, while the video itself is
            // letterboxed; "no" keeps captions proportional to the video, so
            // they stay correct and consistent across rotation — matching how
            // ExoPlayer (fixed SP) and VLC (video-relative freetype) behave.
            //
            // These static sub-* options yield to user-owned keys (mpv.conf /
            // extra config) — sub-visibility and the margin pair are always
            // app-owned (runtime/UI-driven) and skip the check.
            mpv.safeSetOptionUnlessUserOwned(MpvProperties.SUB_SCALE_WITH_WINDOW, "no")
            mpv.safeSetOptionUnlessUserOwned(MpvProperties.SUB_AUTO, "fuzzy")
            mpv.setOptionString(MpvProperties.SUB_VISIBILITY, "yes")
            mpv.safeSetOptionUnlessUserOwned(MpvUserSubtitleKeys.ASS_OVERRIDE_KEY, "scale")
            mpv.setOptionString(MpvProperties.KEEP_OPEN, "yes")
            mpv.setOptionString(MpvProperties.DEMUXER_MKV_SUBTITLE_PREROLL, "yes")
            // The init-time half of the shared subtitle-style choreography:
            // option-string writes (the handle takes no runtime properties
            // yet), ownership-gated, reference-pinned font size —
            // [MpvSubtitleStyleApplier] owns the full table. This runs INSIDE
            // BaseMPVView.initialize(), before the view is published to
            // [mpvView] — so the writes go through the LOCAL handle via
            // [MpvSurface], not through [binding] (whose getter reads
            // mpvView). The runtime half of the choreography (applySubtitleStyle,
            // configureMpvForRequest) routes through the core instead.
            core.applySubtitleStyleWithSurface(
                surface = MpvSurface(mpv),
                style = currentConfig.subtitleStyle,
                phase = MpvSubtitleStylePhase.INIT,
            )
            mpv.setOptionString(MpvProperties.PANSCAN, "0.0")
            mpv.setOptionString(MpvProperties.SUB_USE_MARGINS, "no")
            mpv.setOptionString(MpvProperties.SUB_ASS_FORCE_MARGINS, "no")

            // The structured MpvEngineConfig → mpv mapping lives in the shared
            // MpvConfigMapping (desktop parity — this engine is no longer the
            // sole consumer): scale/deband/interpolation(+video-sync)/framedrop/
            // skiploopfilter/demuxer budgets/audio trio/extras, in that order,
            // with the user's mpvExtraConfig lines LAST (a raw line overrides
            // its structured counterpart). Init seeds the shared applier's
            // runtime diff cache (see onConfigChanged) with exactly the pairs
            // written here so a runtime push of an unchanged config performs
            // zero writes.
            val configPairs = MpvConfigMapping.configPairs(
                config = mpvCfg,
                audioPassthrough = currentConfig.audioPassthrough,
                passthroughCodecs = currentConfig.audioPassthroughCodecs,
                lowRamDevice = isLowRamDevice,
                deinterlace = currentConfig.deinterlace,
            )
            for (option in configPairs) {
                try {
                    mpv.setOptionString(option.key, option.value)
                } catch (e: Exception) {
                    // One bad line must not abort init — only the free-form
                    // extra-config lines can realistically land here (unknown
                    // option / bad value throw from setOptionString).
                    Log.w(TAG, "mpv config: rejected '${option.key}=${option.value}' (${e.message})")
                }
            }
            configApplier.seedAppliedConfigProps(configPairs.associate { it.key to it.value })

            // Force CPU-side AV1 film-grain synthesis. The GPU film-grain path
            // (default on hwdec) stalls on several drivers — frames back up and
            // playback stutters even though the decoder is keeping up. This is
            // the documented workaround for https://github.com/mpv-player/mpv/issues/14651
            // and is what mpvkt sets unconditionally.
            mpv.setOptionString(MpvProperties.VD_LAVC_FILM_GRAIN, "cpu")

            // Debug builds surface libass/vo/demuxer trace messages so subtitle
            // render/decode issues (font-provider death, empty bitmaps) are
            // visible without recompiling; release keeps warn to stay quiet and
            // cheap. Mirrors mpvkt's per-build msg-level (all=v debug / all=warn
            // release). A debug-build sub/ass trace is what pinpointed the
            // "can't find selected font provider" → empty-bitmap subtitle bug.
            val msgLevel = if (debugBuild) "all=v" else "all=warn"
            mpv.setOptionString(MpvProperties.MSG_LEVEL, msgLevel)

            // `fast` bundles vd-lavc-fast (skips some loop-filter / ref-frame
            // work) and cheap scaler defaults — a steady per-frame decode/render
            // saving mpvkt applies unconditionally. Previously gated to SW_ONLY
            // only, so the dominant HW path paid the full-quality decode cost
            // that ExoPlayer's MediaCodec pipeline never does.
            mpv.setOptionString(MpvProperties.PROFILE, "fast")
            if (currentConfig.decoderMode == DecoderMode.SW_ONLY && isLowRamDevice) {
                mpv.setOptionString(MpvProperties.VF, "format=yuv420p")
            }

            // Tag the output stream so Android routes it correctly (movie role →
            // speaker, ignores notifications).
            mpv.setOptionString(MpvProperties.AUDIO_SET_MEDIA_ROLE, "yes")

            mpv.setOptionString(
                MpvProperties.AUDIO_CHANNELS,
                MpvConfigMapping.effectiveAudioChannels(
                    mpvCfg.audioOutputMode,
                    currentConfig.audioEffects.channelMixMode,
                    currentConfig.audioEffects.channelMixEnabled,
                    currentConfig.audioEffects.maxAudioChannels,
                ),
            )

            val afFilters = mutableListOf<String>()
            // Normalization filters (DYNAMIC compression / TRACK-ALBUM loudnorm).
            if (currentConfig.audioEffects.audioNormalizationEnabled) {
                audioNormalizationModeToAfFilter(currentConfig.audioEffects.audioNormalizationMode)?.let {
                    afFilters.add(it)
                }
            }
            // Dialogue-boost voice-band de-noise: cut sub-bass rumble below
            // the ~85 Hz voice fundamental. Mirrors the HighPassFilterAudioProcessor
            // stage on the ExoPlayer path. The EQ vocal-band lift is applied
            // separately via the EqualizerHelper overlay (no af filter needed).
            if (currentConfig.audioEffects.dialogueBoostEnabled) {
                afFilters.add("highpass=f=80")
            }
            if (afFilters.isNotEmpty()) {
                mpv.setOptionString(MpvProperties.AF, afFilters.joinToString(","))
            }

            // Free-form, user-authored options — applied LAST so a power user
            // can override any curated structured value above (intent: the user
            // is explicitly opting out of the app's default). One bad line must
            // not abort init, so each is applied in its own try/catch and the
            // failure is logged (unknown options / bad values throw an exception
            // from setOptionString). See MpvEngineConfig.mpvExtraConfig.
            val rawOptions = parseMpvConfigOptions(mpvCfg.mpvExtraConfig)
            for (option in rawOptions) {
                try {
                    mpv.setOptionString(option.key, option.value)
                } catch (e: Exception) {
                    Log.w(TAG, "mpv extra config: rejected '${option.key}=${option.value}' (${e.message})")
                }
            }
        }

        override fun postInitOptions() {
            mpv.addObserver(observer)
            mpv.addLogObserver(logObserver)
            // time-pos MUST be observed as DOUBLE: as INT64, mpv emits
            // a property change only when the whole-second value
            // changes (1 update/sec), so currentPositionMs quantizes
            // to 1000ms steps. SyncPlay's correction loop compares it
            // against a continuously-advancing server clock and read
            // the 0..1000ms quantization gap as drift, SkipToSync-
            // seeking (and pulsing "Syncing") on most 2s correction
            // ticks — the endless syncing/synced cycle on mpv. DOUBLE
            // updates per frame, giving ms precision. (The DECISION for
            // each observed property lives in the shared MpvPropertyIntake
            // table; only the observe formats live here.)
            //
            // The per-frame DOUBLE stream is deduped at DISPATCH (the
            // observer's [TimePosDedupe]): a value is handed to the core only
            // when it moved >= 50 ms since the last ACCEPTED one, and the
            // first observation after a seek/pause/play/track change lands
            // unthrottled. 50 ms keeps 2x headroom under SyncPlay's 100 ms
            // correction threshold (SYNC_CORRECTION_THRESHOLD_MS): the cached
            // position lags the demuxer by at most the dedupe window plus one
            // frame — never enough for the correction loop to read as drift.
            mpv.observeProperty(MpvProperties.PAUSE, MPV.mpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty(MpvProperties.SPEED, MPV.mpvFormat.MPV_FORMAT_DOUBLE)
            mpv.observeProperty(MpvProperties.PAUSED_FOR_CACHE, MPV.mpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty(MpvProperties.EOF_REACHED, MPV.mpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty(MpvProperties.TIME_POS, MPV.mpvFormat.MPV_FORMAT_DOUBLE)
            mpv.observeProperty(MpvProperties.DURATION, MPV.mpvFormat.MPV_FORMAT_DOUBLE)
            mpv.observeProperty(MpvProperties.DEMUXER_CACHE_DURATION, MPV.mpvFormat.MPV_FORMAT_DOUBLE)
            mpv.observeProperty(MpvProperties.DEMUXER_CACHE_TIME, MPV.mpvFormat.MPV_FORMAT_INT64)
            // range-level buffered surface alongside the scalar
            // demuxer-cache-time observer above. NODE delivery — the Android
            // binding hands the parsed tree, no JNI re-read needed.
            mpv.observeProperty(MpvProperties.DEMUXER_CACHE_STATE, MPV.mpvFormat.MPV_FORMAT_NODE)
            mpv.observeProperty(MpvProperties.SID, MPV.mpvFormat.MPV_FORMAT_STRING)
            mpv.observeProperty(MpvProperties.AID, MPV.mpvFormat.MPV_FORMAT_STRING)
            mpv.observeProperty(MpvProperties.TRACK_LIST, MPV.mpvFormat.MPV_FORMAT_NODE)
            mpv.observeProperty(MpvProperties.SUB_VISIBILITY, MPV.mpvFormat.MPV_FORMAT_FLAG)
            // G10: subtitle-sync preview for embedded subs. sub-text fires on
            // each displayed-line change; sub-start gives its media-time start.
            // Both together let us accumulate a TimedCue list as subs play.
            mpv.observeProperty(MpvProperties.SUB_TEXT, MPV.mpvFormat.MPV_FORMAT_STRING)
            mpv.observeProperty(MpvProperties.SUB_START, MPV.mpvFormat.MPV_FORMAT_DOUBLE)
            assignAudioSessionId(mpv)
        }

        override fun observeProperties() {}

        fun removeObserver() {
            try { mpv.removeObserver(observer) } catch (_: Exception) {}
            try { mpv.removeLogObserver(logObserver) } catch (_: Exception) {}
        }
    }

    /**
     * Allocates a real Android audio session id and pushes it into mpv's
     * audiotrack / aaudio outputs so Android [android.media.audiofx.AudioEffect]
     * instances (dialogue boost, night mode) can bind to mpv's output.
     * Must run after [PlayerMPVView.initialize] has created the mpv handle
     * and before playback starts.
     */
    private fun assignAudioSessionId(mpv: MPV) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val sid = audioManager?.generateAudioSessionId() ?: AudioManager.ERROR
            if (sid == AudioManager.ERROR) {
                generatedAudioSessionId = 0
                return
            }
            generatedAudioSessionId = sid
            try { mpv.setPropertyInt(MpvProperties.AUDIOTRACK_SESSION_ID, sid) } catch (_: Exception) {}
            try { mpv.setPropertyInt(MpvProperties.AAUDIO_SESSION_ID, sid) } catch (_: Exception) {}
        } catch (e: Exception) {
            Log.w(TAG, "Failed to assign MPV audio session id", e)
        }
    }

    /** Applies effects implemented through Android's per-session AudioEffect API. */
    private fun applyAndroidAudioEffects() {
        val sid = audioSessionId
        if (sid == 0) return
        // The shared [AudioSessionEffectTrio] owns the attach ladder and the
        // equalizer/dialogue-boost co-enabling call — the former hand-copy
        // of Exo's AudioEffectChain choreography is gone.
        sessionTrio.attach(sid)
        sessionTrio.apply(currentConfig.audioEffects)
    }

    override fun load(request: PlaybackRequest) {
        // Per-request epoch first (see bumpLoadEpoch): the session watcher's
        // stale-baseline drop reads it, so it must move before any state write.
        bumpLoadEpoch()
        pauseRequested = false
        startWatchdogTicker()
        // Engine may have been release()d and is being reused — beginLoad
        // clears the teardown guard + per-item state (pending batch, fold
        // latches, side-load registry, server duration rung, cue flows) so
        // observer callbacks are honoured again with fresh fold state. The
        // per-file watchdog state (window, budget, log-detector flag) rides
        // the same reset (the sticky hwdec override survives — once this
        // instance has proven the zero-copy path wedges, later items start
        // directly on the copy path).
        core.beginLoad(request)
        // Reset the observer-cached playback scalars for the new item; the
        // first time-pos / duration observations repopulate them as the
        // demuxer resolves. The playhead seeds from the request's start.
        core.resetPlaybackCaches(positionMs = request.startPositionMs)
        timePosDedupe.reset()
        // The new item's presentation story starts fresh — a re-attach epoch
        // from the previous item must not delta-suppress this one's frames,
        // and the missing-counter latch is re-probed once per item (a libmpv
        // build that registers the property gets a fresh answer).
        reattachFrameEpoch = null
        displayedFrameCountUnavailable = false
        pendingRequest = request
        Log.d(
            TAG,
            "MPV load requested: uri=${redactSensitive(request.uri)}, start=${request.startPositionMs}ms, " +
                "externalSubtitles=${request.externalSubtitles.size}, headers=${request.headers.keys}, " +
                "serverDurationMs=${request.serverDurationMs}"
        )

        mpvView?.let { view ->
            playDirect(view, request)
            pendingRequest = null
        }
    }

    /**
     * The load-verification record: the request whose loadfile was handed to
     * mpv and when it was issued. Cleared by the observer's START_FILE event
     * (mpv accepted the file); the watchdog ticker re-issues loadfile when no
     * start-file arrives within [LOAD_CONFIRM_MS] — a loadfile can land
     * inside mpv's initialization tail and be silently dropped (JNI success,
     * no playback, no error surfaced: the engine-side probes caught the
     * v0.11.8 black-screen repro in exactly that state), so the engine
     * verifies its own play commands instead of trusting the return code.
     */
    private val loadVerifyFlow = MutableStateFlow<Pair<PlaybackRequest, Long>?>(null)
    private var loadVerify: Pair<PlaybackRequest, Long>?
        get() = loadVerifyFlow.value
        set(value) {
            loadVerifyFlow.value = value
        }
    private var loadRetryCount = 0

    /**
     * The presentation epoch opened by a mid-session surface re-attach (issue
     * #220 guard): the `displayed-frame-count` read at the moment the new
     * surface attached, or null when no re-attach is in flight — and also null
     * when the counter is unreadable on this libmpv build (the 2026-11-17
     * POCO F1 capture: `property not found` on every read; see
     * [displayedFrameCountUnavailable]). An epoch against a counter that can
     * never answer would delta nothing and suppress every post-reattach frame
     * — the same false video-only wedge the missing-counter path fixes.
     *
     * When the counter DOES resolve, the delta makes "presenting" mean the
     * count ADVANCED past the re-attach checkpoint. A session that wedges ON
     * the re-attached surface (the fresh zero-copy hwdec pipeline is exactly
     * the AImageReader wedge class) would read as healthy without it: the
     * pre-lock frames already made the count non-zero. The watchdog's
     * consumption re-baselines the epoch whenever the count reads BELOW it
     * (the re-created VO's counter reset — unreachable under the cumulative
     * assumption, hence a no-op there), and the epoch retires the moment
     * frames present again (back to the cheap flag-gated read) and resets per
     * item with [load]. Main-thread only (the surface callback and the
     * watchdog ticker share the main dispatcher). The resolution itself is
     * the shared [resolveMpvFramePresentation].
     */
    private var reattachFrameEpoch: Int? = null

    /**
     * `displayed-frame-count` is absent from the bundled libmpv build — the
     * 2026-11-17 POCO F1 capture showed
     * `mpv_get_property(displayed-frame-count) format 4 returned error
     * property not found` once per watchdog tick while playback was healthy.
     * The first failed read latches this flag so the gated read stops paying
     * a failing JNI call (and its native error-log line) every second, and
     * the re-attach epoch never opens against a counter that cannot answer.
     *
     * Unreadable is UNKNOWN presentation, NOT "no frames presented": the
     * ticker hands the watchdog `videoFramesPresented = true` for it. The
     * shipped `?: 0` mapped the absence to zero, so a transient `aimagereader`
     * log armed the video-only wedge window on a healthy zero-copy session
     * and the recovery downgraded it to `mediacodec-copy` — the v0.11.13
     * report: smooth for ~9 s, then ~6 display FPS and A/V desync. Reset per
     * [load] and on [release], so a libmpv build that registers the property
     * is re-probed once per item.
     */
    private var displayedFrameCountUnavailable = false

    /**
     * The gated `displayed-frame-count` read behind the video-only wedge
     * detector: the counter when this build resolves it, null when it cannot
     * answer (latched via [displayedFrameCountUnavailable]) or no handle is up
     * yet. Null is UNKNOWN — the caller feeds the watchdog through
     * [resolveMpvFramePresentation], never a synthetic zero.
     */
    private fun readDisplayedFrameCount(mpv: MPV? = mpvView?.mpv): Int? {
        if (displayedFrameCountUnavailable || mpv == null) return null
        val count = runCatching { mpv.getPropertyInt("displayed-frame-count") }.getOrNull()
        if (count == null) {
            displayedFrameCountUnavailable = true
            Log.w(
                TAG,
                "displayed-frame-count is unavailable on this libmpv build — " +
                    "video-only stall detection disarmed (unknown presentation is not a stall)",
            )
        }
        return count
    }

    /**
     * The direct-play path shared by [load] and the pending-surface arm:
     * audio effects, the per-request option ladder, playFile, speed + pause.
     * The ticker bridges a dropped load directly; both paths share the
     * START_FILE admission intent. Arms the load-verification record on success.
     */
    private fun playDirect(view: PlayerMPVView, request: PlaybackRequest) {
        try {
            applyAndroidAudioEffects()
            configureMpvForRequest(view, request)
            view.playFile(request.uri)
            // Arm the surface-reload policy's initial-load window: until this
            // load's start-file arrives, a surfaceCreated may still need to
            // consume the deferred load (see MpvSurfaceReattachPolicy).
            view.awaitingInitialStartFile = true
            loadVerify = request to android.os.SystemClock.elapsedRealtime()
            core.setPlaybackSpeed(requestedPlaybackSpeed)
            if (pauseRequested) core.pause()
        } catch (e: Exception) {
            Log.e(TAG, "playFile failed", e)
            loadVerify = null
            _errorFlow.tryEmit(EngineError.Source(httpStatus = null, cause = e))
        }
    }

    override fun release() {
        // Mark torn-down first so any observer callback that races in during
        // the async native destroy bails at the core's `released` guard
        // instead of mutating state (e.g. a late `pause=false` would otherwise
        // flip _isPlaying back true on a half-destroyed engine).
        core.released = true
        pendingRequest = null
        loadVerify = null
        loadRetryCount = 0
        reattachFrameEpoch = null
        displayedFrameCountUnavailable = false
        core.clearPendingSubtitles()
        core.resetSideLoadedRegistry()
        core.resetFoldLatches()
        // Note: there is no AudioManager.releaseAudioSessionId() —
        // Android's AudioSystem reclaims unreferenced session ids, so the
        // prior allocation via generateAudioSessionId() has no manual release.
        // Just drop our handle so the next load() allocates a fresh one.
        generatedAudioSessionId = 0
        mainHandler.removeCallbacksAndMessages(null)
        // Cancel the coalescer's pending debounce before the scope cancel so a
        // not-yet-fired buildTracks() can never race mpv_terminate_destroy.
        // Because buildTracks() now runs on the main thread (see the
        // scheduleTrackRefresh host), any read that already started is
        // guaranteed to finish before this release() runs — the main looper
        // is single-threaded.
        core.cancelTrackRefresh()
        sessionTrio.release()
        // Stop the watchdog pulse before the scope teardown — it reads the mpv
        // handle, which the release thread is about to destroy.
        watchdogTickerJob?.cancel()
        watchdogTickerJob = null
        // Stop the display-event refreshes: the probe's listener is held
        // strongly by DisplayManager, so it must not outlive the engine.
        displayHdrProbe.release()
        engineScope.cancel()
        val view = mpvView
        mpvView = null
        view?.let {
            // Native teardown (stop + mpv_terminate_destroy) is synchronous and
            // can block for hundreds of ms. Run it on the dedicated release
            // thread so the main looper (which invoked release() from the
            // Compose onDispose) stays responsive. Safe because: scope is
            // cancelled, observers removed, mpvView already nulled — this is
            // the final operation on the handle.
            it.removeObserver()
            releaseHandler.post {
                try { it.mpv.command(MpvProperties.CMD_STOP) } catch (_: Exception) {}
                try { it.destroy() } catch (e: Exception) { Log.w(TAG, "destroy", e) }
            }
        }
        // Published-flow resets live in BasePlayerEngine; mpv's residue
        // (live-subtitle mirror + cached position/duration/buffer reads) goes
        // through the hook that reset fires.
        resetPublishedEngineState()
        core.serverDurationMs = 0L
        // The scope stays cancelled here; a re-used engine gets a fresh live
        // generation from BasePlayerEngine's self-healing engineScope on its
        // next read, so the former post-release revive is not needed.
        // Stop the dedicated release thread only if one was actually spawned.
        // Calling the self-healing `releaseThread` getter here when no view
        // was ever created would spawn a fresh thread just to quit it.
        releaseThreadGeneration?.takeIf { it.isAlive }?.let { thread ->
            runCatching { thread.quitSafely() }
        }
    }

    /**
     * The mpv residue cleared alongside the base published-state reset:
     * the live-subtitle-text mirror (the one engine that publishes it) and
     * the cached native position/duration/buffer reads the ticker seeds from.
     */
    override fun onResetItemScopedState() {
        _liveSubtitleCue.value = null
        core.resetPlaybackCaches()
        resetStatsGuard()
        invalidateStaticStatsCache()
        // The change-guard's sample dies with the item too — the new item's
        // first stats tick must never be suppressed by the previous one
        // (the [StatsPublishGuard] contract's reset-on-item-switch arm, the
        // Exo adapter's site mirrored).
        statsGuard.reset()
    }

    override fun play() {
        pauseRequested = false
        core.play()
        timePosDedupe.reset()
    }

    override fun pause() {
        pauseRequested = true
        core.pause()
        timePosDedupe.reset()
    }

    override fun stop() {
        core.commandStop()
        timePosDedupe.reset()
    }

    override fun seekTo(positionMs: Long) {
        core.seekTo(positionMs)
        timePosDedupe.reset()
    }

    override fun setPlaybackSpeed(speed: Float) {
        requestedPlaybackSpeed = speed
        core.cachedSpeed = speed
        core.setPlaybackSpeed(speed)
    }

    /**
     * Live demuxer retune: mpv has no min-buffer surface, so the boost maps
     * `maxBufferMs` onto `demuxer-readahead-secs` (seconds) and lands it on
     * the live handle through the absorbing binding write. Android never
     * writes this property per request (see [configureMpvForRequest]), so the
     * write is a pure raise from mpv's own default.
     */
    override fun setBufferConfiguration(minBufferMs: Int, maxBufferMs: Int) {
        binding.setPropertyDouble(MpvProperties.DEMUXER_READAHEAD_SECS, maxBufferMs / 1000.0)
    }

    // The structured-config runtime diff cache lives on the shared
    // [MpvConfigApplier] below (`lastAppliedConfigProps` — seeded by
    // initOptions with the pairs it wrote, so onConfigChanged writes only
    // actual CHANGES). Same discipline as the desktop engine's former
    // lastApplied* caches — an unchanged re-write is at best noise and at
    // worst (af/vf-class properties) a pipeline re-init.

    /** mpv's config-dir (`<filesDir>/mpv`); the user's `mpv.conf` lives here. */
    private val mpvConfigDir: java.io.File get() = java.io.File(context.filesDir, "mpv")

    private var cachedMpvConfExists: Boolean? = null
    private var cachedMpvConfLastModified: Long = 0L
    private var cachedMpvConfLength: Long = 0L
    private var cachedMpvConfText: String? = null

    /**
     * Reads the user's mpv.conf (the Android ownership source — the desktop
     * runs config=no) and hands it plus the in-app extra config to the shared
     * [MpvCore.refreshUserOwnedSubtitleKeys], which owns the snapshot + the
     * unsalvageable-key report. Cached by (exists, lastModified, length) so
     * repeated refreshes do not re-read unchanged disk contents.
     */
    private fun refreshUserOwnedSubtitleKeys() {
        val confFile = java.io.File(mpvConfigDir, "mpv.conf")
        val exists = confFile.isFile
        val lastMod = if (exists) confFile.lastModified() else 0L
        val length = if (exists) confFile.length() else 0L
        val confText = if (
            cachedMpvConfExists == exists &&
            cachedMpvConfLastModified == lastMod &&
            cachedMpvConfLength == length
        ) {
            cachedMpvConfText
        } else {
            val text = if (exists) {
                try { confFile.readText() } catch (_: Exception) { null }
            } else null
            cachedMpvConfExists = exists
            cachedMpvConfLastModified = lastMod
            cachedMpvConfLength = length
            cachedMpvConfText = text
            text
        }
        val mpvCfg = (currentConfig.engineSpecific as? MpvEngineConfig) ?: MpvEngineConfig()
        core.refreshUserOwnedSubtitleKeys(confText, mpvCfg.mpvExtraConfig)
    }

    // ── Platform display-HDR probe (the Exo engine's identical helper) ──
    // The mpv OUTPUT verdict stays per-target (video-target-params — its
    // per-file probe CACHE is the core's HDR probe machine now; the stats
    // tick below delivers reads and derives the published fields), but the
    // DISPLAY capability fact — "this display accepts HDR10, HLG" — is the
    // same Android display-managed fact Exo reads, so the stats share it for
    // the HDR sheet's elaborate diagnosis rows
    // (EngineVideoStats.displayHdrTypes). Owned for the engine's lifetime
    // (the probe's own KDoc covers the listener discipline); reads are
    // main-thread, matching the stats tick.

    private val displayHdrProbe = DisplayHdrCapabilitiesProbe(context)

    private val configApplier = MpvConfigApplier(
        surface = { if (binding.isAlive()) binding else null },
        extras = {
            MpvConfigApplier.Extras(
                lowRamDevice = isLowRamDevice,
                // While HDR passthrough is ACTIVE (setting on + HDR item + HDR
                // display target) `tone-mapping` falls to mpv's `auto` default
                // — HDR→HDR, the colorspace-hint path owns the output. Before
                // the target probe lands the gate is open (the preset is
                // written): the safe fallback for SDR displays. The intent
                // fold + the target verdict live on the shared core (the
                // former desktop-twin duplication).
                toneMappingSuppressed =
                    MpvCore.hdrPassthroughRequested(currentConfig) && core.hdrTargetIsHdr,
            )
        },
        refreshOwnedKeys = ::refreshUserOwnedSubtitleKeys,
        hwdecValue = { cfg ->
            (cfg.engineSpecific as? MpvEngineConfig)?.hwdecOverride?.key
                ?: decoderModeToHwdec(cfg.decoderMode)
        },
        applySubtitleStyle = { cfg -> core.applySubtitleStyleRuntime(cfg.subtitleStyle) },
        applyAudioEffects = { old, new, delta, _ -> applyAndroidAudioArms(old, new, delta) },
        applyVideoEffects = { cfg -> applyVideoFilters(cfg.videoEffects) },
    )

    override fun onConfigChanged(oldConfig: EngineConfig, newConfig: EngineConfig) {
        // A user-authored hwdec move retires the watchdog's stall override —
        // their explicit choice governs (and if that choice wedges again, the
        // log detector re-implicates it and the watchdog re-arms). When the
        // configured value EQUALS the sticky one (the watchdog already moved
        // it here, or the user picked copy themselves) the sticky survives —
        // identical value, nothing to decide. The retirement rule is the
        // core's ([MpvCore.onHwdecConfigured]); the configured-value
        // derivation is this engine's dialect (unchanged).
        core.onHwdecConfigured(
            (newConfig.engineSpecific as? MpvEngineConfig)?.hwdecOverride?.key
                ?: decoderModeToHwdec(newConfig.decoderMode),
        )
        configApplier.applyDelta(oldConfig, newConfig)
        // Engine-side HDR arm: a passthrough/vo/hdrSource flip re-evaluates the
        // colorspace hint (the shared applier has no native arm for it — the
        // desktop carries it in its factory instead). The derivation +
        // change-cached write are the core's.
        core.applyTargetColorspaceHint(MpvCore.targetColorspaceHintRequested(newConfig))
    }

    /**
     * This engine's audio arms inside the shared dispatch's audio hook —
     * the bodies (and their internal arm conditions) are Android-native and
     * stay here verbatim; only their ORDER-anchored position moved into the
     * applier (they always ran after the subtitle-style re-apply, which is
     * where the applier invokes the hook).
     */
    private fun applyAndroidAudioArms(oldConfig: EngineConfig, newConfig: EngineConfig, delta: EngineConfigDelta) {
        try {
            val mpv = mpvView?.mpv ?: return
            val mpvCfg = newConfig.engineSpecific as? MpvEngineConfig ?: MpvEngineConfig()
            val oldMpvCfg = oldConfig.engineSpecific as? MpvEngineConfig

            if (oldMpvCfg?.audioOutput != mpvCfg.audioOutput || oldMpvCfg?.audioFallback != mpvCfg.audioFallback) {
                val aoValue = buildString {
                    append(mpvCfg.audioOutput.key)
                    mpvCfg.audioFallback?.let { append(",").append(it.key) }
                }
                mpv.setPropertyString(MpvProperties.AO, aoValue)
            }

            if (delta.channelMixChanged || oldMpvCfg?.audioOutputMode != mpvCfg.audioOutputMode) {
                // The output mode's STEREO forced downmix folds into the same
                // audio-channels write (the effects chain stays the single
                // writer of this pipeline re-initing property); the channel
                // cap rides along when the effects chain has no opinion.
                mpv.setPropertyString(
                    MpvProperties.AUDIO_CHANNELS,
                    MpvConfigMapping.effectiveAudioChannels(
                        mpvCfg.audioOutputMode,
                        newConfig.audioEffects.channelMixMode,
                        newConfig.audioEffects.channelMixEnabled,
                        newConfig.audioEffects.maxAudioChannels,
                    ),
                )
            }

            val newAudioFx = newConfig.audioEffects
            // Rebuild the af chain when normalization OR dialogue-boost changes,
            // since dialogue boost contributes a highpass stage to the chain.
            if (delta.audioAfChainChanged) {
                val afFilters = mutableListOf<String>()
                if (newAudioFx.audioNormalizationEnabled) {
                    audioNormalizationModeToAfFilter(newAudioFx.audioNormalizationMode)?.let {
                        afFilters.add(it)
                    }
                }
                // Dialogue-boost rumble cut (mirrors ExoPlayer HighPassFilterAudioProcessor).
                if (newAudioFx.dialogueBoostEnabled) {
                    afFilters.add("highpass=f=80")
                }
                val filterString = afFilters.joinToString(",")
                if (filterString.isNotEmpty()) {
                    mpv.setPropertyString(MpvProperties.AF, filterString)
                } else {
                    mpv.command(MpvProperties.CMD_AF_CLR, "clr", "")
                }
            }

            if (delta.audioSessionEffectsChanged) {
                applyAndroidAudioEffects()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to reconfigure MPV audio effects", e)
        }
    }

    /**
     * Pushes the video-effects config onto mpv. The chain body is the shared
     * [MpvVideoEffectChain] (the desktop builder moved to player-contract —
     * one parity table, one stage order, one number format for both hosts);
     * this engine keeps only its transport writes and the declared
     * rotation-write divergence (FORMAT_DOUBLE here — this binding accepts
     * it; the desktop's JNA transport needs the string form). The caller's
     * `delta.videoEffectsChanged` guard is the diff discipline (this engine
     * has no vf diff cache — the delta fires only on a real slice change).
     */
    private fun applyVideoFilters(effects: VideoEffectsConfig) {
        try {
            val chain = MpvVideoEffectChain.buildVfChain(effects)
            val rawDiscrete = kotlin.math.round(effects.rotationDegrees / 90f).toInt() * 90
            val discrete = ((rawDiscrete % 360) + 360) % 360
            mpvView?.mpv?.setPropertyDouble(MpvProperties.VIDEO_ROTATE, discrete.toDouble())

            if (chain != null) {
                mpvView?.mpv?.setPropertyString(MpvProperties.VF, chain)
            } else {
                mpvView?.mpv?.command(MpvProperties.CMD_VF_CLR, "clr", "")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply MPV video filters", e)
        }
    }

    override fun selectTrack(type: TrackType, index: Int) {
        Log.d(TAG, "Selecting MPV ${type.name.lowercase()} track id=$index")
        // The selection DECISIONS (deselect arms, int-then-string, the
        // subtitle arm's sub-visibility re-enable) are the core's; this
        // engine keeps the log + the immediate refresh + the debug
        // render-state log that shipped around them.
        core.selectTrack(type, index)
        core.refreshTracks("select-${type.name.lowercase()}")
        logSubtitleRenderState("select-${type.name.lowercase()}")
    }

    /**
     * Selects a secondary subtitle track rendered alongside the primary (G4).
     * mpv supports this natively via `secondary-sid`; the secondary track renders
     * above the primary by default. An [index] < 0 clears it ("no").
     */
    override fun setSecondarySubtitleTrack(index: Int) {
        Log.d(TAG, "Selecting MPV secondary subtitle track id=$index")
        core.setSecondarySubtitleTrack(index)
    }

    override fun setMaxVideoBitrate(bps: Int?) {
        // Intentional no-op. MPV plays single-URL streams (not adaptive
        // manifests), so there is no variant ladder to cap — the only lever
        // would be requesting a transcode from the server, which the
        // ViewModel already negotiates via PlaybackRepository before load().
    }

    override val volume: Float
        get() = try {
            ((mpvView?.mpv?.getPropertyDouble(MpvProperties.VOLUME) ?: 100.0) / 100.0).toFloat().coerceIn(0f, 1f)
        } catch (_: Exception) { 1f }

    // ── Volume / mute seams ────────────────────────────────────────────
    // The four command bodies are final templates in ReloadablePlayerEngine;
    // mpv contributes the percent-scaled property write/read, its real mute
    // flag, and the LEAVE_UNCHANGED vocabulary (the flag silences; the native
    // volume stays untouched on both transitions — the system-stream sync is
    // the mute's other surface and runs even without a handle, matching the
    // former body). Dispatch keeps the former swallow-all containment.

    override fun dispatchVolumeCommand(command: () -> Unit) {
        try { command() } catch (_: Exception) {}
    }

    override fun readNativeVolume(): Float? = try {
        val m = mpvView?.mpv ?: return null
        // A missing property read defaults to full loudness — only a missing
        // handle or a thrown read aborts the delta templates.
        ((m.getPropertyDouble(MpvProperties.VOLUME) ?: 100.0) / 100.0).toFloat()
    } catch (_: Exception) { null }

    override fun applyNativeVolume(normalized: Float) {
        // Throws through to dispatchVolumeCommand's catch on a failed write —
        // the former bodies skipped the system-stream sync in that case too.
        mpvView?.mpv?.setPropertyDouble(MpvProperties.VOLUME, normalized * 100.0)
    }

    override fun nativeVolumeRestore(muted: Boolean): PlaybackVolumePolicy.NativeVolumeRestore =
        PlaybackVolumePolicy.NativeVolumeRestore.LEAVE_UNCHANGED

    override fun applyNativeMuteFlag(muted: Boolean) {
        try { mpvView?.mpv?.setPropertyBoolean(MpvProperties.MUTE, muted) } catch (_: Exception) {}
    }

    override fun createSurfaceView(context: Context): View {
        // mpv-android-lib pins a JNI global ref to whatever Context flows
        // through BaseMPVView.initialize() → MPV.create() → nativeCreate(),
        // and that ref can outlive destroy() (MPV.destroy runs
        // destroySession() before nativeDestroy(), so a throw from the former
        // skips the ref cleanup). The Compose AndroidView factory hands us the
        // Activity here — feeding it in pinned every destroyed PlayerActivity
        // under "GC Root: Global variable in native code" (853 kB per close,
        // LeakCanary-verified). The application context is process-lifetime,
        // so a surviving native ref on it is harmless.
        val viewContext = context.applicationContext
        val fontsDir = fontProvider.provideFontsDir()
        val configDir = mpvConfigDir
        if (!configDir.exists()) {
            configDir.mkdirs()
        }

        // The user's input.conf (issue #26): synced into the config dir
        // BEFORE initialize() — mpv reads `input.conf` from `config-dir` once,
        // during mpv_initialize (this engine runs `config=yes`). A blank pref
        // clears a stale file; a failed write logs and skips (playback
        // continues without the custom bindings). Mid-session edits land on
        // the next engine rebuild — no live keybinding reload is attempted.
        val mpvCfgForInput = (currentConfig.engineSpecific as? MpvEngineConfig) ?: MpvEngineConfig()
        if (MpvInputConfFile.sync(configDir, mpvCfgForInput.userInputConf) is MpvInputConfFile.SyncResult.Failed) {
            Log.w(TAG, "mpv input.conf: write failed — custom key bindings skipped for this session")
        }

        // NOTE: do NOT set FONTCONFIG_FILE / FONTCONFIG_PATH. Pointing fontconfig
        // at a minimal app-written fonts.conf breaks libass's font-provider init
        // on some devices (e.g. Adreno 509 / Nokia 6.1 Plus: "can't find selected
        // font provider"), which makes every subtitle rasterize to an empty
        // bitmap. libass uses the system fontconfig by default, which resolves
        // the ASS/SRT font families against /system/fonts; the bundled fallback
        // is still picked up via sub-fonts-dir above. This matches mpvkt, which
        // sets neither env var.

        val view = try {
            PlayerMPVView(viewContext)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create PlayerMPVView", e)
            return View(viewContext).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        }

        try {
            val mpvCfg = (currentConfig.engineSpecific as? MpvEngineConfig) ?: MpvEngineConfig()
            // Conf ownership must be known BEFORE initialize(): initOptions'
            // setOptionString writes run inside it and already have
            // command-line priority over mpv.conf, so they are the first
            // writer that must yield to user-owned sub-* keys.
            refreshUserOwnedSubtitleKeys()
            view.initialize(configDir.absolutePath, context.cacheDir.absolutePath)
            view.setVo(mpvCfg.videoOutput.key)
            // The reattach vo-restore's config fallback — mirrors the value
            // the lib tracks as voInUse (setVo is final; record it ourselves).
            view.configuredVo = mpvCfg.videoOutput.key
            // No style apply here: initialize()'s initOptions ran the INIT
            // phase for the pre-load window, and EVERY playFile goes through
            // configureMpvForRequest (the pendingRequest arm below, or a later
            // load()), whose RUNTIME pass writes the full style table straight
            // before the file starts. The former surface-create runtime apply
            // re-wrote that table and fired a sub-reload against a handle with
            // no file loaded.
        } catch (e: Exception) {
            Log.e(TAG, "MPV initialize failed", e)
            return view
        }
        // Publish only after initialize() succeeded — otherwise every later
        // op on the engine throws repeatedly against a half-initialized view.
        mpvView = view
        // The fresh mpv handle starts with mpv's option defaults — the
        // change-cache of applyTargetColorspaceHint must not believe the old
        // handle's value carried over.
        core.clearTargetColorspaceHintCache()
        // postInitOptions has now allocated the audio session on the concrete
        // MPV handle. Bind the Android effects before the first file starts so
        // persisted dialogue boost/night mode settings are audible immediately.
        applyAndroidAudioEffects()

        pendingRequest?.let { request ->
            pendingRequest = null
            playDirect(view, request)
        }

        return view
    }

    override fun applySubtitleStyle(style: SubtitleStyle) {
        // mpv applies styles via properties, not via a View. The RUNTIME
        // funnel of the shared choreography ([MpvCore]): the
        // [MpvSubtitleStyleApplier] writes, the re-prime of a native ASS track
        // a changed `sub-ass-override` flushed, and this engine's
        // render-state-log extra via [MpvCore.Hosts.onStyleApplied].
        core.applySubtitleStyleRuntime(style)
    }

    override fun setAspectRatio(ratio: AspectRatio) {
        core.setAspectRatio(ratio)
    }

    /**
     * Toggles mpv's native subtitle rendering via the live `sub-visibility`
     * property — the shared [MpvCore] write (the screen hides native subs
     * (`visible = false`) while it renders the zoom-safe Compose overlay from
     * [liveSubtitleCue], so captions aren't double-drawn, and restores them
     * the moment zoom returns to 1 — full libass fidelity).
     */
    override fun setNativeSubtitlesVisible(visible: Boolean) {
        core.setNativeSubtitlesVisible(visible)
    }

    /**
     * The custom on-screen buttons' command seam (issue #27): splits the raw
     * mpv command line on whitespace and runs it through the binding. The
     * Android JNI transport throws on a rejected command — contained here and
     * reported as `false`, per the contract's "absorb failures into the
     * Boolean" rule (a custom command must never break playback).
     */
    override fun executeUserCommand(command: String): Boolean {
        val mpv = mpvView?.mpv ?: return false
        val args = command.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (args.isEmpty()) return false
        return try {
            // The JNI transport throws on a rejected command and returns an
            // untyped Any? on success — the absence of a throw IS the success
            // signal (the same containment the config writes use).
            mpv.command(*args.toTypedArray())
            true
        } catch (_: Exception) {
            false
        }
    }

    override val currentPositionMs: Long
        get() = core.cachedPositionMs

    // G10: the sub-text cue accumulation is the shared [MpvCore.accumulateSubText]
    // (the fold's onLiveSubtitleLine sink); this engine's declared start-time
    // source — the EVENT-CACHED `sub-start` — is the [MpvCore.Hosts.subStartSeconds]
    // override above.

    override val durationMs: Long
        // The shared engine→server fallback ladder ([MpvCore.effectiveDurationMs]):
        // the mpv demuxer's duration when available; the server-reported
        // runTimeTicks otherwise (HLS/transcoded streams where `duration`
        // resolves 0/partial).
        get() = core.effectiveDurationMs

    override val playbackSpeed: Float
        get() = core.cachedSpeed

    override val audioSessionId: Int
        get() = generatedAudioSessionId

    override val positionFlow: Flow<Long> = positionFlowWithTicker {
        // Push the observer-cached position downstream. No JNI here:
        // time-pos / demuxer-cache-duration / duration are observed properties
        // whose callbacks populate [MpvCore]'s cached fields. This is the hot
        // path (fires every poll) so keeping it allocation- and JNI-free
        // eliminates the primary source of main-thread jank during mpv
        // playback.
        val posMs = core.cachedPositionMs
        val dur = durationMs
        if (dur > 0L) {
            _bufferedPositionMs.value = core.cachedBufferedPositionMs.coerceAtMost(dur)
        } else {
            _bufferedPositionMs.value = core.cachedBufferedPositionMs
        }
        // The stall watchdog is NOT fed here: this lambda only runs while some
        // UI subtree collects positionFlow, and the wedged states the watchdog
        // exists for (buffering veil / black screen) never compose those
        // collectors — the feed starved exactly when it was needed. Its
        // guaranteed 1 Hz pulse lives in [startWatchdogTicker] on engine-owned
        // scope instead.
        if (_videoStatsEnabled.value) {
            // Stats require ~12 property reads. Run them on the MAIN thread (the
            // ticker's onActive already runs on engineScope = Dispatchers.Main) to
            // serialise against mpv_terminate_destroy.
            updateVideoStatsOnly(posMs)
        }
    }

    /** The stall watchdog's independent pulse — one job per [load]. */
    private var watchdogTickerJob: Job? = null

    /**
     * The stall watchdog's guaranteed 1 Hz pulse on engine-owned scope. The
     * historical feed rode the positionFlow ticker, whose collection is
     * UI-owned: the wedged session's buffering/black state never composes the
     * collecting subtree, and even a healthy session stops collecting when the
     * controls fade — the watchdog starved exactly when it was needed (the
     * v0.11.8 black-screen regression). The tick therefore runs on a job this
     * engine owns: one per [load] (the watchdog resets per file with
     * [MpvCore.beginLoad]), cancelled by [release]'s scope teardown. The
     * decision state + recovery hand stay in the core; this host supplies its
     * monotonic clock and the flag-gated `displayed-frame-count` read that
     * feeds the video-only wedge detector (zero JNI on the healthy path — the
     * perf bar; the read only runs once the log detector has implicated the
     * zero-copy path for this file). An unreadable counter is UNKNOWN
     * presentation, never a stall — the bundled libmpv has no
     * `displayed-frame-count`, and treating its absence as zero false-fired
     * the hwdec downgrade (v0.11.13 lag regression); see
     * [readDisplayedFrameCount] + [resolveMpvFramePresentation].
     */
    private fun startWatchdogTicker() {
        watchdogTickerJob?.cancel()
        watchdogTickerJob = engineScope.launch {
            while (isActive) {
                if (!shouldWatchdogRun(
                        hasPendingLoadVerify = loadVerify != null,
                        isPlaying = _isPlaying.value,
                        playbackState = _playbackState.value,
                    )
                ) {
                    // Let the watchdog clear its stall windows once, then
                    // suspend until playback resumes or a deferred surface load
                    // arms loadVerify (so pendingRequest -> createView() ->
                    // playDirect() wakes the load-verification check even when
                    // mpv drops loadfile before playback becomes READY).
                    core.onStallWatchdogTick(nowMs = android.os.SystemClock.elapsedRealtime())
                    combine(_isPlaying, _playbackState, loadVerifyFlow) { playing, state, verify ->
                        shouldWatchdogRun(
                            hasPendingLoadVerify = verify != null,
                            isPlaying = playing,
                            playbackState = state,
                        )
                    }.first { it }
                    continue
                }
                delay(WATCHDOG_TICK_MS)
                // The load-verification arm runs before the stall watchdog:
                // a loadfile whose start-file never arrived gets re-issued
                // (bounded), because mpv can silently drop the command when
                // it lands inside the initialization tail — playFile's JNI
                // succeeds and nothing plays, nothing errors (the shipped
                // v0.11.8 black screen).
                loadVerify?.let { (request, issuedAt) ->
                    val view = mpvView
                    if (view == null) {
                        loadVerify = null
                    } else {
                        val elapsed = android.os.SystemClock.elapsedRealtime() - issuedAt
                        if (elapsed > LOAD_CONFIRM_MS) {
                            if (loadRetryCount < LOAD_RETRIES_MAX) {
                                loadRetryCount++
                                Log.w(
                                    TAG,
                                    "Load verification: no start-file ${elapsed}ms after playFile — issuing loadfile directly " +
                                        "(attempt $loadRetryCount/$LOAD_RETRIES_MAX)",
                                )
                                // playFile issues immediately when a surface exists
                                // and otherwise defers to surfaceCreated. If neither
                                // path produced START_FILE, re-attach the current
                                // surface and issue loadfile directly. The shared
                                // START_FILE handler applies the same pause/play intent.
                                runCatching { view.holder.surface?.let { view.mpv.attachSurface(it) } }
                                    .onFailure { Log.w(TAG, "Load verification: attachSurface in bridge failed", it) }
                                runCatching { view.mpv.command("loadfile", request.uri) }
                                    .onFailure {
                                        Log.w(TAG, "Load verification: bridge loadfile failed", it)
                                        _errorFlow.tryEmit(EngineError.Source(httpStatus = null, cause = it))
                                    }
                                loadVerify = request to android.os.SystemClock.elapsedRealtime()
                            } else {
                                Log.w(TAG, "Load verification: load never started after $LOAD_RETRIES_MAX retries — surfacing error")
                                loadVerify = null
                                _errorFlow.tryEmit(
                                    EngineError.Source(
                                        httpStatus = null,
                                        cause = IllegalStateException("mpv never started the file (no start-file after retries)"),
                                    ),
                                )
                            }
                        }
                    }
                }
                val framesPresented = if (!core.hasObservedAimagereaderFailure && reattachFrameEpoch == null) {
                    true
                } else {
                    // Delta-aware when a re-attach epoch is open (the counter
                    // is ASSUMED cumulative for the handle — the raw >0 check
                    // cannot see a wedge that started ON the re-attached
                    // surface); the epoch retires the moment frames present
                    // again. A null read is UNKNOWN presentation mapped to
                    // true (never arms the window): the bundled libmpv has no
                    // displayed-frame-count, and the old `?: 0` made that
                    // absence read as a stall — see [displayedFrameCountUnavailable].
                    val count = readDisplayedFrameCount()
                    val epoch = reattachFrameEpoch
                    val presentation = resolveMpvFramePresentation(count = count, epoch = epoch)
                    when {
                        epoch != null && count != null && count > epoch ->
                            Log.d(TAG, "MPV reattach epoch retired: count=$count > epoch=$epoch — frame presented")
                        epoch != null && count != null && count < epoch ->
                            // The counter went BACKWARDS: displayed-frame-count
                            // reset with the re-created VO (or a JNI read
                            // glitch). Holding the stale epoch would suppress
                            // every post-reattach frame until the fresh count
                            // re-climbed past it — forever on a paused+kicked
                            // session — false-firing the video-only wedge
                            // window's SwitchHwdecThenKick hwdec downgrade.
                            // Re-baseline to the fresh counter (the helper
                            // returns it as nextEpoch). Under the cumulative
                            // assumption this arm is unreachable, so it is a
                            // no-op if the assumption holds.
                            Log.w(
                                TAG,
                                "MPV reattach: displayed-frame-count went backwards " +
                                    "(count=$count < epoch=$epoch) — counter reset on VO re-init; re-baselining epoch",
                            )
                    }
                    reattachFrameEpoch = presentation.nextEpoch
                    presentation.framesPresented
                }
                core.onStallWatchdogTick(
                    nowMs = android.os.SystemClock.elapsedRealtime(),
                    videoFramesPresented = framesPresented,
                )
            }
        }
    }

    // The shared stats change-guard ([StatsPublishGuard], player-contract —
    // the Exo/mpv hand copies unified), armed with this host's cadence: the
    // scalar set can freeze while paused (frame counters stop, bitrates drop
    // to 0), so the full property re-read — the only path that picks up
    // fields the guard never sees move (hwdec switches, avsync, vo-delayed,
    // track changes) — is forced at least every FULL_STATS_REREAD_MS anyway.
    private val statsGuard = StatsPublishGuard(
        fullRereadCadenceMs = FULL_STATS_REREAD_MS,
        nowMs = android.os.SystemClock::elapsedRealtime,
    )

    private fun updateVideoStatsOnly(posMs: Long) {
        val m = mpvView?.mpv ?: return
        try {
            // The shared property-name table + sanitize fold lives in
            // [MpvStatsProjection] (player-contract, desktop parity); this
            // adapter owns only the reads seam — the change-guard and its
            // cadence are the shared guard's now.
            val reads = MpvStatsReadSource(m)
            val scalars = MpvStatsProjection.readGuardScalars(reads)
            val bufferedPositionMs = _bufferedPositionMs.value

            // Cheap-scalar change guard first (mirrors the Exo adapter): the
            // ~10 string/track reads further down are worth paying only once a
            // scalar actually moved. publishStatsIfChanged stays the final emit
            // guard; the cadence arm forces the periodic full re-read described
            // on [statsGuard] above. The sample is scalar-only BY DECLARATION:
            // the HDR fold below needs JNI reads, so it rides AFTER the guard
            // and lets the cadence catch its flips (the Exo adapter computes
            // its fold BEFORE the guard instead — same guard, declared
            // per-host sample).
            if (!statsGuard.admit(
                    scalars.videoBitrateBps,
                    scalars.audioBitrateBps,
                    bufferedPositionMs,
                    scalars.droppedFrames,
                    scalars.totalVideoFrames,
                )
            ) {
                return
            }

            // The per-file display-target probe (the desktop's probeHdrTarget
            // twin): read `video-target-params/gamma` once per file, at the
            // first stats tick where it resolves after FILE_LOADED. pq/HLG
            // means the output actually switched to HDR (the colorspace hint
            // worked / the display chose HDR); anything else stays SDR. The
            // probe CACHE is the core's ([MpvCore.observeHdrTargetGamma]);
            // this engine delivers only the read.
            if (core.hdrProbePending) {
                core.observeHdrTargetGamma(reads.readString(MpvProperties.VIDEO_TARGET_PARAMS_GAMMA))
            }

            val hdrDecision = resolveMpvHdrOutput(
                content = currentConfig.hdrContent,
                passthroughRequested = MpvCore.hdrPassthroughRequested(currentConfig),
                targetIsHdr = core.hdrTargetIsHdr,
            )
            publishStatsIfChanged(
                MpvStatsProjection.project(
                    reads = reads,
                    scalars = scalars,
                    positionMs = posMs,
                    bufferedPositionMs = bufferedPositionMs,
                    // The desktop HDR badge fields — always derived on the
                    // Android host now that the target probe rides the stats
                    // read seam (the contract KDoc's old "Android always
                    // false" note is obsolete).
                ).copy(
                    hdrOutputActive = hdrDecision.hdrOutputExpected,
                    hdrOutputNotice = hdrDecision.notice,
                    // The display capability fact — the same platform probe
                    // Exo reads. Null while the probe has no answer
                    // (UNKNOWN, not SDR), letting the sheet/stats fall back
                    // to the output spot-check.
                    displayHdrTypes = displayHdrProbe.support.value?.displayHdrTypesSummary(),
                ),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read MPV video stats", e)
        }
    }

    // Static/per-track stats properties cached across ticks and invalidated on
    // FILE_LOADED, track switches, item resets, or FULL_STATS_REREAD_MS so
    // adaptive HLS rendition / hwdec switches still refresh within 2 seconds.
    private val staticStatsStringCache = HashMap<String, String?>()
    private val staticStatsDoubleCache = HashMap<String, Double?>()
    private var staticStatsCacheAtMs: Long = 0L

    private fun invalidateStaticStatsCache() {
        staticStatsStringCache.clear()
        staticStatsDoubleCache.clear()
        staticStatsCacheAtMs = 0L
    }

    /**
     * The Android [MpvStatsReads] over the mpv wrapper: each read absorbs the
     * wrapper's throw-on-unavailable contract, short-circuits
     * `displayed-frame-count` once known unavailable on this libmpv build, and
     * caches per-item/per-track static properties between cadence refreshes.
     */
    private inner class MpvStatsReadSource(private val mpv: MPV) : MpvStatsReads {
        private val nowMs = android.os.SystemClock.elapsedRealtime()

        init {
            if (staticStatsCacheAtMs == 0L || nowMs - staticStatsCacheAtMs >= FULL_STATS_REREAD_MS) {
                staticStatsStringCache.clear()
                staticStatsDoubleCache.clear()
                staticStatsCacheAtMs = nowMs
            }
        }

        override fun readString(name: String): String? {
            if (name in STATIC_STATS_STRING_KEYS) {
                if (staticStatsStringCache.containsKey(name)) {
                    val cached = staticStatsStringCache[name]
                    // Retry codec/hwdec until the decoder first resolves them.
                    if (cached != null || name != "video-format") return cached
                }
                val value = try { mpv.getPropertyString(name) } catch (_: Exception) { null }
                if (value != null || name != "video-format") {
                    staticStatsStringCache[name] = value
                }
                return value
            }
            return try { mpv.getPropertyString(name) } catch (_: Exception) { null }
        }

        override fun readDouble(name: String): Double? {
            if (name in STATIC_STATS_DOUBLE_KEYS) {
                if (staticStatsDoubleCache.containsKey(name)) {
                    val cached = staticStatsDoubleCache[name]
                    if (cached != null && cached > 0.0) return cached
                }
                val value = try { mpv.getPropertyDouble(name) } catch (_: Exception) { null }
                if (value != null && value > 0.0) {
                    staticStatsDoubleCache[name] = value
                }
                return value
            }
            return try { mpv.getPropertyDouble(name) } catch (_: Exception) { null }
        }

        override fun readLong(name: String): Long? {
            if (name == "displayed-frame-count") {
                if (displayedFrameCountUnavailable) return null
                val count = try { mpv.getPropertyInt(name)?.toLong() } catch (_: Exception) { null }
                if (count == null) {
                    displayedFrameCountUnavailable = true
                }
                return count
            }
            return try { mpv.getPropertyInt(name)?.toLong() } catch (_: Exception) { null }
        }
    }

    // The track machinery (buildTracks / readTrackEntries / the MPVNode
    // flattening / existingSubLabels / the live pause read) lives on
    // [MpvCore] over [binding] — the former private twins were byte-for-byte
    // the desktop's [MpvLib.readNode] shapes.

    /**
     * Handle an [MPV.mpvEvent.MPV_EVENT_END_FILE] event: this engine keeps
     * only the node decode (the payload's `reason` int + `error` string) and
     * hands both to the shared [MpvCore.onEndFile] — the fold, the
     * error-emission ordering and the taxonomy mapping live there (see
     * [MpvPlaybackEvent.EndFileReason] for the shared per-reason semantics).
     *
     * The old code unconditionally set ENDED on every END_FILE, which — for
     * transcoded HLS streams where the server closes the session, drops the
     * connection, or returns a redirect — stopped playback after a few seconds.
     */
    private fun handleEndFile(data: MPVNode) {
        val map = try { data.asMap() } catch (_: Exception) { null }
        val reason = map?.let { it["reason"]?.asInt()?.toInt() }
        val errorCode = map?.let { it["error"]?.asString() }
        Log.d(TAG, "MPV end file: reason=$reason, error=${errorCode ?: "none"}")
        core.onEndFile(reason, MpvEndFileError.StringCode(errorCode))
    }

    private fun configureMpvForRequest(view: PlayerMPVView, request: PlaybackRequest) {
        // Per-file HDR state: re-arm the target probe (the next stats tick
        // re-reads video-target-params for THIS file) and re-evaluate the
        // colorspace hint for the fresh item's hdrSource (a stale "yes" from a
        // previous HDR item must not leak onto an SDR one). Both halves are
        // the core's HDR probe machine; the hint's requested derivation is
        // the shared companion helper.
        core.rearmHdrTargetProbe()
        core.applyTargetColorspaceHint(MpvCore.targetColorspaceHintRequested(currentConfig))
        // The per-request option ladder is the shared [MpvLoadOptionsPlan]
        // (player-video commonMain, desktop parity): the plan owns the
        // DECISIONS (TLS reset trio, the UA extraction out of the headers,
        // language normalization + blank-skip, the header persistence
        // discipline, the start/readahead compositions); this adapter owns
        // only the transport — property writes on the live handle. All of it
        // runs on an initialized handle, where an option write IS a property
        // write, so every row lands through setPropertyString except the
        // language rows, which keep their setOptionString call shape.
        // Android has never written demuxer-readahead-secs per request —
        // `maxBufferMs` stays unconsumed here (null), a declared host
        // divergence, not drift.
        val plan = MpvLoadOptionsPlan.plan(
            MpvLoadOptionsPlan.Request(
                headers = request.headers,
                preferredAudioLanguage = request.preferredAudioLanguage,
                preferredSubtitleLanguage = request.preferredSubtitleLanguage,
                startPositionMs = request.startPositionMs,
                tls = request.requestSpecific?.tls,
                maxBufferMs = null,
            ),
            headerFields = MpvLoadOptionsPlan.HeaderFieldsSpelling.REPLACE_LIST,
        )

        fun applyWrite(option: String, value: String) {
            try {
                when (option) {
                    MpvProperties.ALANG, MpvProperties.SLANG -> view.mpv.setOptionString(option, value)
                    else -> view.mpv.setPropertyString(option, value)
                }
            } catch (_: Exception) {}
        }
        plan.optionWrites.forEach { (option, value) -> applyWrite(option, value) }
        if (request.headers.isNotEmpty()) {
            Log.d(TAG, "Applied MPV HTTP headers: ${request.headers.keys}")
        }
        // The start value rides the `start` property on this host (the
        // desktop's twin passes it in loadfile's options slot instead — the
        // plan composes the value, the host maps it to its transport).
        plan.start?.let { start ->
            try { view.mpv.setPropertyString(MpvProperties.START, start) } catch (_: Exception) {}
        }

        view.mpv.setPropertyBoolean(MpvProperties.SUB_VISIBILITY, true)

        try {
            // Runtime choreography via the shared applier (no sub-reload /
            // render-state log here — those extras belong to the explicit
            // style-apply funnel). The local-handle surface (not [binding]):
            // this can run before the view is published to mpvView.
            core.applySubtitleStyleWithSurface(
                surface = MpvSurface(view.mpv),
                style = currentConfig.subtitleStyle,
                phase = MpvSubtitleStylePhase.RUNTIME,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply subtitle style inside configureMpvForRequest", e)
        }
    }

    // The pending-subtitle flush (the START_FILE batch) is the shared
    // [MpvCore.flushPendingSubtitles] — planBatch (dedupe against the live
    // track-list, same-title uniquify, isDefault→"select"), the registry
    // store-back BEFORE any add executes, each planned add through
    // [MpvCore.Hosts.emitSubAdd] (this engine's `sub-add` transport spelling),
    // then the render-state debug log via onPendingSubtitlesFlushed.

    override fun addExternalSubtitle(source: SubtitleSource) {
        // The shared plan skips true re-adds (double-tap, re-attach after a
        // config reload) and uniquifies same-label different-source subs —
        // see [MpvSubtitleSideLoadPlan.planRuntimeAdd] for why skipping those
        // would strand the row. The ok extras (the SubtitleUse log + the
        // delayed track re-poll) ride [MpvCore.Hosts.onSubAddOk].
        core.addExternalSubtitle(source)
    }

    // normalizeLanguageList (the `de; en_US` → `de,en-US` mpv language-list
    // composition) moved to the shared [MpvLoadOptionsPlan] with the rest of
    // the per-request ladder decisions.

    /**
     * The one Android-side node-transport seam of the shared parses (the
     * desktop's `MpvLib.readNode` produces this shape natively): this JNI
     * binding's [MPVNode] tree flattened to plain Kotlin values
     * (Map/List/String/Long/Double/Boolean). `asMap`/`asArray` discriminate
     * the container nodes (the scalar accessors return null off-type, the
     * shape the former inline asTrackEntry extraction relied on too);
     * byte-array nodes have no plain form in a track-list and flatten to null.
     * Shared by the observer's event-carried nodes and the binding's
     * property re-reads.
     */
    private fun MPVNode.asPlainValue(): Any? {
        asMap()?.let { map -> return map.mapValues { it.value.asPlainValue() } }
        asArray()?.let { array -> return array.map { it.asPlainValue() } }
        return asString() ?: asInt() ?: asDouble() ?: asBoolean()
    }

    /**
     * The `demuxer-cache-state` slice [MpvCore.decodeBufferedRanges] reads —
     * `seekable-ranges` (each entry's `start`/`end`) plus the two scalars —
     * extracted directly into a typed [MpvCore.DemuxerCacheStateSnapshot]
     * without allocating intermediate maps on hot observer events.
     */
    private fun MPVNode.asBufferedRangesPayload(): Any? {
        val map = asMap() ?: return asPlainValue()
        val seekableRanges = map["seekable-ranges"]?.asArray()?.mapNotNull { range ->
            val entry = range.asMap() ?: return@mapNotNull null
            val start = entry["start"]?.asNumber()?.toDouble() ?: return@mapNotNull null
            val end = entry["end"]?.asNumber()?.toDouble() ?: return@mapNotNull null
            start to end
        }
        return MpvCore.DemuxerCacheStateSnapshot(
            seekableRangesSec = seekableRanges,
            demuxerStartTimeSec = map["demuxer-start-time"]?.asNumber()?.toDouble(),
            cacheEndSec = map["cache-end"]?.asNumber()?.toDouble(),
        )
    }

    /** The numeric payload the shared decode coerces through `Number` (Int/Double nodes). */
    private fun MPVNode.asNumber(): Number? = asInt() ?: asDouble()

    /**
     * The Android [MpvBinding] over the `is.xyz.mpv` wrapper: the platform
     * seam of the shared [MpvCore]. Absorbs the wrapper's throw-on-failure
     * contract (log + no rethrow) exactly the way the former private
     * safe-setter family and `MpvSurface` did, so the shared choreography is
     * exception-free; commands propagate their throw (the core's
     * transport-error seam keeps the shipped per-op logs); reads default
     * exactly where the former inline try/getProperty/catch bodies did.
     */
    private inner class AndroidMpvBinding : MpvBinding {

        private val mpv: MPV? get() = mpvView?.mpv

        override fun isAlive(): Boolean = mpv != null

        private inline fun safely(what: String, block: () -> Unit) {
            try {
                block()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to set $what", e)
            }
        }

        override fun setOptionString(name: String, value: String) =
            safely("option $name to $value") { mpv?.setOptionString(name, value) }

        override fun setPropertyString(name: String, value: String) =
            safely("property $name to $value") { mpv?.setPropertyString(name, value) }

        override fun setPropertyDouble(name: String, value: Double) =
            safely("property $name to $value") { mpv?.setPropertyDouble(name, value) }

        override fun setPropertyInt(name: String, value: Int) =
            safely("property $name to $value") { mpv?.setPropertyInt(name, value) }

        override fun setPropertyBoolean(name: String, value: Boolean) =
            safely("property $name to $value") { mpv?.setPropertyBoolean(name, value) }

        override fun command(vararg args: String): Boolean {
            val m = mpv ?: return false
            m.command(*args)   // throws on rejection — the caller's catch owns the log
            return true
        }

        override fun readFlag(name: String): Boolean = try {
            mpv?.getPropertyBoolean(name) ?: true
        } catch (_: Exception) {
            true
        }

        override fun readDouble(name: String): Double? = try {
            mpv?.getPropertyDouble(name)
        } catch (_: Exception) {
            null
        }

        override fun readString(name: String): String? = try {
            mpv?.getPropertyString(name)
        } catch (_: Exception) {
            null
        }

        override fun readNode(name: String): Any? = try {
            mpv?.getPropertyNode(name)?.asPlainValue()
        } catch (_: Exception) {
            null
        }

        override fun writeIntOrString(name: String, value: Int): Boolean {
            val m = mpv ?: return false
            return try {
                m.setPropertyInt(name, value)
                true
            } catch (_: Exception) {
                m.setPropertyString(name, value.toString())
                false
            }
        }
    }

    /**
     * The absorbing [MpvPropertySurface] over a LOCAL mpv handle — the
     * init-time and per-request write seam (BaseMPVView.initialize's
     * initOptions and configureMpvForRequest run before/around the view being
     * published to [mpvView], so [binding]'s getter cannot see the handle
     * yet). The runtime choreography routes through [binding] instead.
     */
    private inner class MpvSurface(private val mpv: MPV) : MpvPropertySurface {
        private inline fun safely(what: String, block: () -> Unit) {
            try {
                block()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to set $what", e)
            }
        }

        override fun setOptionString(name: String, value: String) =
            safely("option $name to $value") { mpv.setOptionString(name, value) }

        override fun setPropertyString(name: String, value: String) =
            safely("property $name to $value") { mpv.setPropertyString(name, value) }

        override fun setPropertyDouble(name: String, value: Double) =
            safely("property $name to $value") { mpv.setPropertyDouble(name, value) }

        override fun setPropertyInt(name: String, value: Int) =
            safely("property $name to $value") { mpv.setPropertyInt(name, value) }

        override fun setPropertyBoolean(name: String, value: Boolean) =
            safely("property $name to $value") { mpv.setPropertyBoolean(name, value) }
    }

    /**
     * Diagnostic-only snapshot of the subtitle render state. Each call performs
     * ~7 synchronous mpv property reads on the MAIN thread — never call this
     * from the hot observer/refresh path. Runs on main to serialise against
     * mpv_terminate_destroy (same reasoning as buildTracks in refreshTracks);
     * debug-only and restricted to explicit user-action entry points (selectTrack,
     * subtitle style apply, external sub-add).
     */
    private fun logSubtitleRenderState(reason: String) {
        if (!debugBuild) return
        if (core.released) return
        val m = mpvView?.mpv ?: return
        try {
            val sid = m.getPropertyString(MpvProperties.SID)
            val visible = m.getPropertyBoolean(MpvProperties.SUB_VISIBILITY)
            val subText = try { m.getPropertyString(MpvProperties.SUB_TEXT) } catch (_: Exception) { null }
            val selected = _availableTracks.value.firstOrNull { it.type == TrackType.SUBTITLE && it.isSelected }
            Log.d(
                TAG,
                "MPV subtitle render state ($reason): sid=$sid, visible=$visible, " +
                    "fontSize=${m.getPropertyDouble(MpvProperties.SUB_FONT_SIZE)}, marginY=${m.getPropertyInt(MpvProperties.SUB_MARGIN_Y)}, " +
                    "pos=${m.getPropertyInt(MpvProperties.SUB_POS)}, selected=${selected?.index}:${selected?.label}, " +
                    "activeText=${subText?.take(80).orEmpty()}"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read MPV subtitle render state ($reason)", e)
        }
    }

    private fun logMpvMessage(prefix: String, level: Int, text: String) {
        // The stall watchdog's log evidence — checked BEFORE any level filter
        // so the detection never depends on the build's msg-level (the WARN
        // "Waiting for frame timed out!" and ERROR "acquireLatestImage
        // failed" lines pass this filter anyway, but the guarantee belongs to
        // the detector, not the logger). The flag itself is the core's.
        core.onMpvLogLine(prefix, text)
        if (!debugBuild && level > MPV.mpvLogLevel.MPV_LOG_LEVEL_WARN) return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (level > MPV.mpvLogLevel.MPV_LOG_LEVEL_WARN &&
            !MPV_SUBTITLE_LOG_PATTERN.containsMatchIn(prefix) &&
            !MPV_SUBTITLE_LOG_PATTERN.containsMatchIn(trimmed)
        ) {
            return
        }
        val cleanText = redactSensitive(trimmed)

        val message = "MPV ${mpvLogLevelName(level)} [$prefix] $cleanText"
        when {
            level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_ERROR -> Log.e(TAG, message)
            level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_WARN -> Log.w(TAG, message)
            level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_INFO -> Log.i(TAG, message)
            else -> Log.d(TAG, message)
        }
    }

    private fun mpvLogLevelName(level: Int): String = when {
        level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_FATAL -> "fatal"
        level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_ERROR -> "error"
        level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_WARN -> "warn"
        level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_INFO -> "info"
        level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_V -> "verbose"
        level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_DEBUG -> "debug"
        else -> "trace"
    }

    // The regex set lives in MpvLogRedaction (commonMain) so it is
    // test-pinned; this alias keeps the engine's call sites unchanged.
    private fun redactSensitive(value: String): String = MpvLogRedaction.redact(value)

    // The former safe-setter family died with the shared choreography: every
    // subtitle-style write now runs through [MpvSurface] /
    // [MpvSubtitleStyleApplier] (player-contract), which owns the typed writes
    // AND the issue-#165 ownership gating. These two option-string helpers
    // remain for initOptions' static sub-* options (sub-font seed,
    // sub-scale-with-window, sub-auto, sub-ass-override), which predate the
    // applier's style-shaped choreography.
    private fun MPV.safeSetOption(name: String, value: String) {
        try {
            setOptionString(name, value)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to set option $name to $value", e)
        }
    }

    // Ownership-gated variant: a no-op when the key is user-owned
    // via mpv.conf / extra config, so no scalar write site can forget the
    // check the pair lists get from MpvUserSubtitleKeys.filterOwned. Keys the
    // app functionally drives at runtime (sub-visibility, sub-delay) never
    // route through this. The snapshot lives on the shared [MpvCore].
    private fun MPV.safeSetOptionUnlessUserOwned(name: String, value: String) {
        if (name in core.ownedStyleKeys) return
        safeSetOption(name, value)
    }
}

// The pure option/property mapping helpers (decoderModeToHwdec,
// channelMixModeToAudioChannels, audioNormalizationModeToAfFilter) moved to
// commonMain (MpvAudioMappings.kt) so the tables stay unit-testable from
// jvmTest; same package, call-sites unchanged.

/**
 * Pure wake/run predicate for [MpvPlayerEngine]'s watchdog ticker: stays
 * awake while a `loadfile` confirmation (`loadVerify`) is armed (including
 * before playback reaches `READY` after a deferred surface attach) or while
 * active playback is `READY`, and suspends with zero 1 Hz ticks when idle,
 * paused, or ended with no pending load verification.
 */
internal fun shouldWatchdogRun(
    hasPendingLoadVerify: Boolean,
    isPlaying: Boolean,
    playbackState: EnginePlaybackState,
): Boolean = hasPendingLoadVerify || (isPlaying && playbackState == EnginePlaybackState.READY)

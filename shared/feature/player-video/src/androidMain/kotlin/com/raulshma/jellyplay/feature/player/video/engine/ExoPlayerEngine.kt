package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context

import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.exoplayer.NoSampleRenderer
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import com.raulshma.jellyplay.core.data.playback.BassBoostHelper
import com.raulshma.jellyplay.core.data.playback.ChannelMixAudioProcessor
import com.raulshma.jellyplay.core.data.playback.DialogueBoostHelper
import com.raulshma.jellyplay.core.data.playback.DynamicsCompressorAudioProcessor
import com.raulshma.jellyplay.core.data.playback.EqualizerHelper
import com.raulshma.jellyplay.core.data.playback.HighPassFilterAudioProcessor
import com.raulshma.jellyplay.core.data.playback.inSinkAudioChain
import com.raulshma.jellyplay.core.data.playback.isSessionKeyedUrl
import com.raulshma.jellyplay.core.data.playback.LoudnessEnhancerHelper
import com.raulshma.jellyplay.core.data.playback.NightModeHelper
import com.raulshma.jellyplay.core.data.playback.ReplayGainAudioProcessor
import com.raulshma.jellyplay.core.data.playback.ReverbHelper
import com.raulshma.jellyplay.core.data.playback.VirtualizerHelper
import com.raulshma.jellyplay.core.model.ExoFrameRateStrategy
import com.raulshma.jellyplay.core.model.ExoPlayerEngineConfig
import com.raulshma.jellyplay.core.model.ExoVideoScalingMode
import com.raulshma.jellyplay.core.model.PlayMethod
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.SubtitleEdgeType
import com.raulshma.jellyplay.core.model.SubtitleRenderDefaults
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.TrackType
import com.raulshma.jellyplay.core.network.auth.JellyfinAuthorizationHeader
import com.raulshma.jellyplay.feature.player.video.subtitle.AssStyleHeaderRewriter
import com.raulshma.jellyplay.feature.player.video.subtitle.AssStyleOverrideParserFactory
import com.raulshma.jellyplay.feature.player.video.subtitle.AssStyleOverrideExtractorsFactory
import com.raulshma.jellyplay.feature.player.video.subtitle.AssSupport
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import com.raulshma.jellyplay.feature.player.video.subtitle.CueCapturingExtractorsFactory
import com.raulshma.jellyplay.feature.player.video.subtitle.ExoCueCollisionResolver
import com.raulshma.jellyplay.feature.player.video.subtitle.OffsettingSubtitleParserFactory
import com.raulshma.jellyplay.feature.player.video.subtitle.SubtitleFormatCatalog
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory
import io.github.peerless2012.ass.media.type.AssRenderType
import io.github.peerless2012.ass.media.widget.AssSubtitleView
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient

// The position-polling bounded paused-wait now lives in [EnginePositionTicker].

/**
 * Default subtitle text size for the embedded-style path. A fixed SP value keeps
 * captions stable across orientation changes (a height-fraction scales against the
 * view height, which grows dramatically in portrait).
 *
 * Sourced from [SubtitleRenderDefaults.EXOPLAYER_OVERRIDE]
 * — ExoPlayer's documented divergence from the shared 24sp default. See that
 * override's KDoc for why ExoPlayer keeps a distinct size/edge here.
 */
private val DEFAULT_SUBTITLE_SIZE_SP =
    SubtitleRenderDefaults.EXOPLAYER_OVERRIDE.fontSizeSp.toFloat()
private const val TAG = "ExoPlayerEngine"

/**
 * The buffered-band publish gate's start-step (see the positionFlow tick body):
 * a start move smaller than this keeps the previous band published.
 */
private const val BUFFERED_BAND_START_STEP_MS = 500L
private const val SUBTITLE_STACK_GAP_DP = 4f
private const val CUE_GROUP_TIME_ALIGNMENT_TOLERANCE_US = 1_000_000L

class ExoPlayerEngine(
    private val context: Context,
    private val streamingOkHttpClient: OkHttpClient,
    bandwidthMeter: DefaultBandwidthMeter? = null,
    private val fontProvider: AndroidFontProvider,
    // Nullable + defaulted so non-Hilt constructions (contract tests) compile
    // unchanged; a null cache simply disables byte caching (passthrough).
    private val videoStreamCache: VideoStreamCache? = null,
) : ReloadablePlayerEngine(context), AndroidSurfaceProvider, Media3PlayerHost, TerminalStateProofEngine {

    @Volatile
    private var cachedVolume: Float = 1f

    private val _terminalStateProofEpoch = MutableStateFlow<Long?>(null)
    override val terminalStateProofEpoch: StateFlow<Long?> = _terminalStateProofEpoch.asStateFlow()

    @Volatile
    private var lastAppliedAudioSessionId: Int = -1

    private inline fun runOnPlayerThread(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    /**
     * ExoPlayer requires application-thread access for every mutation. The VM
     * calls [load]/[release] from `viewModelScope` (Default + Main) which is
     * safe, but tests or off-Main callers can violate the precondition and
     * corrupt the player silently. Fail fast with a clear cause instead.
     */
    private fun ensurePlayerThread(op: String) {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "ExoPlayerEngine.$op must run on the main thread; was ${Thread.currentThread()}"
        }
    }

    override val capabilities = EngineCapabilityMatrix.EXO_PLAYER
    override val zoomSafeSubtitleStrategy = ZoomSafeSubtitleStrategy.NATIVE_PINNED
    override val displayName: String = PlayerType.EXO_PLAYER.displayName

    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var playerView: PlayerView? = null
    private var frameSizeListener: android.view.View.OnLayoutChangeListener? = null
    // Pins the subtitle views to the content frame's *current* letterbox rect
    // when [externalSubtitleHost] is attached: a video-size/aspect change moves
    // that rect without resizing the PlayerView, so the rect itself needs a
    // layout listener (see reparentSubtitleViews). Detached with the view.
    private var contentFrameLayoutListener: android.view.View.OnLayoutChangeListener? = null
    private var subtitleContentFrame: android.view.View? = null
    // Engine-owned SubtitleView receiving collision-resolved cues (PlayerView's
    // built-in SubtitleView stays View.GONE so simultaneous cues never draw on
    // top of one another).
    private var managedSubtitleView: SubtitleView? = null
    private var subtitleViewSizeListener: android.view.View.OnLayoutChangeListener? = null
    private var latestRawCues: List<Cue> = emptyList()
    private val cueWindowCacheLock = Any()
    private val cueWindowCache = CueWindowCache<List<Cue>>()
    private var awaitingPostSeekEmptyClear: Boolean = false
    private var lastSeekWasBackward: Boolean = false
    private var needsPostSeekWindowRecheck: Boolean = false
    private var showingSeekRestoredCues: Boolean = false
    private var lastSeekDiscontinuityPositionMs: Long? = null
    private var seekRestoreExpiryRunnable: Runnable? = null

    /**
     * The renderer's last reported active cue set, valid until the next
     * position reset (seek / track change / empty `onCues`).
     *
     * A cue Media3 is rendering right now is authoritative. [cueWindowCache]
     * exists to ADD cues the renderer missed after a seek; it must never veto
     * or displace a renderer-live cue. Two cache-driven publishes used to do
     * exactly that — the reconciliation rejected incoming cues that merely
     * matched an inactive cache window, and every cache-only refresh
     * (expiry tick, play state, stale-position recheck) replaced the displayed
     * set with the cache's alone — so a live cue the cache disagreed with
     * vanished until the next cue boundary.
     */
    private var rendererLiveCues: List<Cue> = emptyList()
    private val cueCollisionResolver = ExoCueCollisionResolver(context)
    private var lastLoadedRequest: PlaybackRequest? = null
    // Optional screen-pinned host. When non-null, [reparentSubtitleViews]
    // parents the SubtitleView/AssSubtitleView here (a sibling of the zoomed
    // video surface, outside the pinch/crop transform), sized to the
    // letterboxed `exo_content_frame` rect, so captions stay put under
    // zoom/crop at exactly their unzoomed geometry. Set via
    // [setExternalSubtitleHost]; cleared on detach/release.
    private var externalSubtitleHost: android.view.ViewGroup? = null

    // --- libass (ass-media) overlay state ---
    // Only one of these is populated per session: when AssSupport detects an
    // ASS/SSA subtitle source, assHandler/assOverlayView are created and the
    // native SubtitleView is hidden in favour of the libass overlay. Non-ASS
    // sessions leave all three null/false and run the unchanged DefaultSubtitle
    // ParserFactory path.
    private var assHandler: AssHandler? = null
    private var assOverlayView: AssSubtitleView? = null
    private var assEnabledForSession: Boolean = false
    // Reflects whether the *currently selected* text track is ASS. Drives the
    // SubtitleView/AssSubtitleView visibility toggle in applySubtitleStyle.
    private var activeTrackIsAss: Boolean = false
    // Cached id of the currently selected text track group, so onTracksChanged
    // can detect a *subtitle* track switch (vs an audio-only change) and reset
    // the accumulated cue list rather than mixing cues from two tracks.
    private var lastSelectedTextTrackId: String? = null
    // Latched once a malformed text track has been auto-disabled so further
    // onCues callbacks are ignored until the user selects a different subtitle
    // track (which clears this in onTracksChanged). Prevents a bad track from
    // re-triggering the disable / re-enabling itself on the next render tick.
    private var subtitleTrackAutoDisabled: Boolean = false
    private var lastFrameW = -1
    private var lastFrameH = -1
    @Volatile
    private var currentMediaItem: MediaItem? = null
    private val bandwidthMeter = bandwidthMeter ?: DefaultBandwidthMeter.Builder(context).build()

    /**
     * Server-reported total runtime (ms), captured from [PlaybackRequest.serverDurationMs]
     * in [load]. Used as a fallback in [durationMs] when the ExoPlayer demuxer cannot
     * resolve a duration for HLS/transcoded manifests (where `player.duration` is
     * frequently `C.TIME_UNSET`). Mirrors [MpvPlayerEngine.serverDurationMs].
     */
    @Volatile
    private var serverDurationMs: Long = 0L

    /**
     * Mutated from [load] and [release] (both asserted on the player
     * thread) and from [addExternalSubtitle] via [runOnPlayerThread], but read
     * by [buildMediaItem] which may be invoked on a coroutine. CopyOnWrite
     * guarantees safe iteration without ever blocking the player thread, and
     * sidesteps `ConcurrentModificationException` if a subtitle-add lands
     * during a reload.
     */
    private val currentSubtitleConfigs =
        java.util.concurrent.CopyOnWriteArrayList<MediaItem.SubtitleConfiguration>()

    override val media3Player: Player? get() = player

    @androidx.annotation.VisibleForTesting
    internal var activeTrackKeyOverrideForTesting: (() -> CueTrackKey?)? = null

    @androidx.annotation.VisibleForTesting
    internal val playerListenerForTesting: Player.Listener get() = listener

    @androidx.annotation.VisibleForTesting
    internal val managedSubtitleViewForTesting: SubtitleView? get() = managedSubtitleView

    @androidx.annotation.VisibleForTesting
    internal val assOverlayViewForTesting: AssSubtitleView? get() = assOverlayView

    @androidx.annotation.VisibleForTesting
    internal val displayedRawCuesForTesting: List<Cue> get() = latestRawCues

    @androidx.annotation.VisibleForTesting
    internal fun recordCueWindowForTesting(
        trackKey: CueTrackKey,
        startTimeUs: Long,
        durationUs: Long,
        cues: List<Cue>,
    ) {
        synchronized(cueWindowCacheLock) {
            cueWindowCache.record(trackKey, startTimeUs, durationUs, cues)
        }
    }

    /**
     * Per-track ReplayGain (dB) from the current [PlaybackRequest], used
     * for TRACK/ALBUM loudness normalization via [replayGainProcessor].
     * `null` until [load] is called.
     */
    private var currentNormalizationGain: Float? = null

    private val equalizerHelper = EqualizerHelper()

    // The in-sink DSP set below is rebuilt per full player rebuild (see
    // [rebuildAudioEffectSet]): the released player's drain on the release
    // thread owns the old instances exclusively, so the new player's
    // playback thread never shares an AudioProcessor with a draining one.
    private var highPassFilter = HighPassFilterAudioProcessor()
    private var dialogueBoost = DialogueBoostHelper(equalizerHelper, highPassFilter)
    private val nightMode = NightModeHelper()
    private val bassBoostHelper = BassBoostHelper()
    private val virtualizerHelper = VirtualizerHelper()
    private val reverbHelper = ReverbHelper()
    private val loudnessEnhancerHelper = LoudnessEnhancerHelper()

    // In-sink AudioProcessors for the video ExoPlayer path — these run
    // real DSP (channel matrixing, dynamic compression, ReplayGain,
    // sub-bass high-pass) that the android.media.audiofx helpers above
    // cannot do. Installed via the custom renderers factory in load().
    private var channelMixProcessor = ChannelMixAudioProcessor()
    private var dynamicsProcessor = DynamicsCompressorAudioProcessor()
    private var replayGainProcessor = ReplayGainAudioProcessor()

    /**
     * The platform spatializer facts + observer (API-32-guarded; query-only —
     * there is no app-side enable, see [resolveEffectiveSpatialState]).
     * Callbacks arrive on the main handler; the engine folds them into the
     * effective state and, while spatial audio is EFFECTIVE, neutralizes the
     * in-sink downmix/speaker cap and holds the Virtualizer off (spatial wins
     * — the recorded supersession is [spatialSupersededVirtualizer]).
     */
    private val spatializerHelper = SpatializerHelper(context) { evaluation ->
        onSpatialEvaluation(evaluation)
    }

    /**
     * The display's HDR capability facts (`Display.HdrCapabilities` types,
     * display-event-refreshed) behind [resolveExoHdrOutput]. Read per decision
     * via [DisplayHdrCapabilitiesProbe.support]; a null snapshot (probe
     * unavailable) keeps the native output path — unknown is not SDR.
     */
    private val displayHdrProbe = DisplayHdrCapabilitiesProbe(context)

    /**
     * Memo for the stats tick's display-HDR label: the tick
     * computes the joined display-name string BEFORE the dedup guard, so the
     * join re-ran per tick even when the result was discarded. Keyed on the
     * probe snapshot's IDENTITY — a new display snapshot invalidates it.
     */
    private var displayHdrTypesCache: Pair<Any?, String?>? = null

    /**
     * The pure (content × display × setting) decision for the current config —
     * the single definition both the load-time engagement and the stats fold
     * read, so the two can never disagree.
     */
    private fun resolveHdrDecision(): HdrOutputDecision = resolveExoHdrOutput(
        content = currentConfig.hdrContent,
        display = displayHdrProbe.support.value,
        mode = currentExoConfig.hdrToneMapping,
    )

    /**
     * Whether the CURRENT session is in the spatial-neutralized shape
     * (downmix + speaker cap held off, virtualizer suppressed). Drives the
     * apply-path override and the flip-triggered audio-pipeline
     * reconfiguration; reset on release.
     */
    private var spatialNeutralizationActive: Boolean = false

    /**
     * Set while spatial audio is effective AND the user also had the
     * Virtualizer enabled — spatial wins, and this records it for the stats
     * surface. Cleared whenever the evaluation no longer supersedes.
     */
    @Volatile
    private var spatialSupersededVirtualizer: Boolean = false

    /**
     * Set by [reconfigureAudioPipeline], cleared when the rebuilt media period
     * reports a selected audio format again (or on release). While set, the
     * transient empty-track window's null-format evaluation is suppressed in
     * [updateSpatialState] — otherwise one spatial flip cascades into up to
     * three media-period rebuilds (flip → rebuild → empty tracks → UNAVAILABLE
     * → flip back → rebuild → tracks restored → flip again → rebuild).
     */
    private var audioPipelineReconfiguring: Boolean = false

    /**
     * Collapses the prior 7-helper + 3-processor sprawl behind a single
     * attach/apply/release surface. Owns the bookkeeping
     * (`audioEffectsAttached`, `lastAudioEffectsConfig`,
     * `lastAppliedReverbPreset`) that used to live on the engine.
     *
     * Rebuilt alongside the processors it wraps on every full player rebuild
     * ([rebuildAudioEffectSet]) — its processor references must be the same
     * instances the new renderers factory installs into the new sink.
     */
    private var audioEffectChain = AudioEffectChain(
        dialogueBoost = dialogueBoost,
        nightMode = nightMode,
        equalizerHelper = equalizerHelper,
        bassBoostHelper = bassBoostHelper,
        virtualizerHelper = virtualizerHelper,
        reverbHelper = reverbHelper,
        loudnessEnhancerHelper = loudnessEnhancerHelper,
        channelMixProcessor = channelMixProcessor,
        dynamicsProcessor = dynamicsProcessor,
        replayGainProcessor = replayGainProcessor,
    )

    /**
     * Live decoder counters captured from the video renderer's
     * [AnalyticsListener.onVideoEnabled] callback. Held by reference so
     * [updateVideoStats] can read the renderer's running dropped/rendered
     * frame tallies (after [DecoderCounters.ensureUpdated]) — without this,
     * the "Stats for Nerds" dropped-frame and total-frame rows are stuck at
     * 0 because ExoPlayer doesn't surface them through the plain
     * [Player.Listener] API.
     */
    @Volatile
    private var videoDecoderCounters: DecoderCounters? = null
    private var videoDecoderName: String? = null
    // audioEffectsAttached / lastAudioEffectsConfig / lastAppliedReverbPreset
    // moved into AudioEffectChain.

    private val positionDiscontinuitySignals = MutableSharedFlow<Long>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (showingSeekRestoredCues) {
                if (isPlaying) {
                    refreshSeekRestoredCuesFromCache()
                } else {
                    cancelSeekRestoreExpiry()
                }
            }
        }

        override fun onPlaybackParametersChanged(
            playbackParameters: androidx.media3.common.PlaybackParameters,
        ) {
            if (showingSeekRestoredCues && player?.isPlaying == true) {
                refreshSeekRestoredCuesFromCache()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            player?.let { positionDiscontinuitySignals.tryEmit(it.currentPosition) }
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                val targetMs = newPosition.positionMs.coerceAtLeast(0L)
                lastSeekDiscontinuityPositionMs = targetMs
                lastSeekWasBackward = oldPosition.positionMs > targetMs + 500L
                awaitingPostSeekEmptyClear = true
                needsPostSeekWindowRecheck = true
                // The reset flushes the renderer's resolver: its next group
                // describes the NEW position, so the old live set is void.
                rendererLiveCues = emptyList()
                refreshSeekRestoredCuesFromCache(overridePositionMs = newPosition.positionMs)
            }
        }

        override fun onPlaybackStateChanged(state: Int) {
            _playbackState.value = when (state) {
                Player.STATE_IDLE -> EnginePlaybackState.IDLE
                Player.STATE_BUFFERING -> EnginePlaybackState.BUFFERING
                Player.STATE_READY -> EnginePlaybackState.READY
                Player.STATE_ENDED -> EnginePlaybackState.ENDED
                else -> EnginePlaybackState.IDLE
            }
            terminalProofEpochForCallback(
                callbackState = state,
                playerState = player?.playbackState,
                itemTag = player?.currentMediaItem?.localConfiguration?.tag,
                currentRequestEpoch = loadEpoch.value,
            )?.let { _terminalStateProofEpoch.value = it }
        }

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            val snapshot = buildTracks()
            _availableTracks.value = snapshot.tracks
            // Keep the ASS-render toggle in lockstep with the OBSERVED
            // selection, not just the selectTrack() command: the selector can
            // activate a side-loaded ASS track on its own (preferredTextLanguage
            // match or the stream's default flag) without engine.selectTrack
            // ever running. A stale activeTrackIsAss would then keep the libass
            // overlay hidden and the (blank — its text renderer was replaced)
            // native SubtitleView shown for the whole session: the track plays,
            // nothing renders.
            if (assEnabledForSession) {
                val newlyAss = snapshot.selectedTextIsAss
                if (newlyAss != activeTrackIsAss) {
                    activeTrackIsAss = newlyAss
                    // Diagnostics for the transcode side-load render chain: the
                    // flip plus overlay presence pinpoint where the pipeline
                    // stops when subtitles don't show.
                    Log.d(
                        TAG,
                        "ASS render toggle: activeTrackIsAss=$newlyAss, overlayView=${assOverlayView != null}",
                    )
                    applySubtitleStyle(currentConfig.subtitleStyle)
                }
            }
            // Reset the accumulated cue list when the *selected* subtitle track
            // changes, so cues from a prior track don't bleed into the preview.
            // An audio-only track change leaves the text selection untouched.
            val currentTextId = snapshot.selectedTextTrackId
            if (currentTextId != lastSelectedTextTrackId) {
                lastSelectedTextTrackId = currentTextId
                resetSeekRestoreState()
                rendererLiveCues = emptyList()
                _currentCues.value = emptyList()
                latestRawCues = emptyList()
                managedSubtitleView?.setCues(emptyList())
                // Clear the malformed-track latch only when a subtitle track
                // becomes *selected* (null → non-null). The auto-disable path
                // sets TRACK_TYPE_TEXT disabled, which itself fires this
                // callback with the text id going non-null → null; clearing on
                // that transition would self-clear the guard it just set. Only
                // a fresh selection (user re-enabling / picking a track, or the
                // first auto-select on load) should clear the latch.
                if (currentTextId != null) {
                    subtitleTrackAutoDisabled = false
                    if (!(assEnabledForSession && activeTrackIsAss)) {
                        needsPostSeekWindowRecheck = true
                        refreshSeekRestoredCuesFromCache()
                    }
                }
            }
            // The selected audio track defines the playing format the spatial
            // qualification answers for. The rebuilt media period re-selects
            // its tracks here — clear the reconfigure guard once a playing
            // audio format is back, or once the rebuilt selection is known to
            // be audio-less: a null format is then the settled answer, not
            // the reconfigure transient, and holding the guard would freeze
            // the prior session's evaluation into an audio-less item.
            val rebuiltSelectionKnown = tracks.groups.isNotEmpty()
            val audioTrackPresent = tracks.groups.any {
                it.getType() == androidx.media3.common.C.TRACK_TYPE_AUDIO
            }
            if (player?.audioFormat != null || (rebuiltSelectionKnown && !audioTrackPresent)) {
                audioPipelineReconfiguring = false
            }
            updateSpatialState()
            // The active audio codec just resolved (or moved) — reconcile the
            // passthrough offload posture with the per-codec allow-list.
            refreshAudioOffloadSelection()
        }

        override fun onCues(cueGroup: CueGroup) {
            accumulateCues(cueGroup)
            if (subtitleTrackAutoDisabled) {
                resetSeekRestoreState()
                rendererLiveCues = emptyList()
                latestRawCues = emptyList()
                publishResolvedCuesToView()
                return
            }
            if (assEnabledForSession && activeTrackIsAss) {
                resetSeekRestoreState()
                latestRawCues = cueGroup.cues
                publishResolvedCuesToView()
                return
            }
            val p = player
            if (cueGroup.cues.isEmpty()) {
                // The renderer declaring nothing active (a position reset is
                // the same declaration, for the NEW position).
                rendererLiveCues = emptyList()
                if (awaitingPostSeekEmptyClear) {
                    awaitingPostSeekEmptyClear = false
                    refreshSeekRestoredCuesFromCache(overridePositionMs = lastSeekDiscontinuityPositionMs)
                    return
                }
                if (showingSeekRestoredCues) {
                    refreshSeekRestoredCuesFromCache()
                    return
                }
                val trackKey = p?.let(::activeTextTrackKey)
                val queryUs = p?.let { resolveCueQueryPositionUs(it, cueGroup.presentationTimeUs) }
                val match = if (trackKey != null && queryUs != null) {
                    synchronized(cueWindowCacheLock) { cueWindowCache.activeAt(trackKey, queryUs) }
                } else {
                    null
                }
                if (match != null && queryUs != null) {
                    applyCachedCueMatch(match, queryUs)
                    return
                }
                latestRawCues = emptyList()
                publishResolvedCuesToView()
                return
            }

            if (awaitingPostSeekEmptyClear && p != null) {
                val seekPosUs = lastSeekDiscontinuityPositionMs?.times(1000L)
                val cuePosUs = cueGroup.presentationTimeUs
                if (lastSeekWasBackward &&
                    seekPosUs != null &&
                    cuePosUs != C.TIME_UNSET &&
                    cuePosUs != Long.MIN_VALUE &&
                    cuePosUs > seekPosUs + CUE_GROUP_TIME_ALIGNMENT_TOLERANCE_US
                ) {
                    // Stale pre-backward-seek CueGroup queued before onPositionReset():
                    // keep the seek-target window active instead of flashing old cues.
                    refreshSeekRestoredCuesFromCache(overridePositionMs = lastSeekDiscontinuityPositionMs)
                    return
                }
                awaitingPostSeekEmptyClear = false
                lastSeekWasBackward = false
            }

            val trackKey = p?.let(::activeTextTrackKey)
            val queryUs = p?.let { resolveCueQueryPositionUs(it, cueGroup.presentationTimeUs) }
            val match = if (trackKey != null && queryUs != null) {
                synchronized(cueWindowCacheLock) { cueWindowCache.activeAt(trackKey, queryUs) }
            } else {
                null
            }
            if (match != null && queryUs != null && trackKey != null) {
                // Renderer-live for this position: never dropped, whatever the
                // cache holds. The cache only fills in what the renderer missed.
                rendererLiveCues = cueGroup.cues
                publishRestoredCues(flattenPayloads(match.payloads))
                scheduleSeekRestoreExpiry(match.nextReevaluationTimeUs, queryUs)
                return
            }

            resetSeekRestoreState()
            rendererLiveCues = cueGroup.cues
            latestRawCues = cueGroup.cues
            publishResolvedCuesToView()
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackState.value = EnginePlaybackState.ERROR
            _errorFlow.tryEmit(error.toEngineError())
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (audioSessionId != lastAppliedAudioSessionId) {
                lastAppliedAudioSessionId = audioSessionId
                // The audio session id changed mid-playback (e.g. track
                // switch). AudioEffect handles are bound to the *old*
                // session id, which is now dead. Detach everything so the
                // chain re-binds to the new session instead of short-
                // circuiting on the cached config.
                audioEffectChain.release()
                audioEffectChain.apply(
                    audioSessionId,
                    currentConfig.audioEffects,
                    currentNormalizationGain,
                    spatialAudioActive = spatialNeutralizationActive,
                )
            }
            // A track switch can move the playing audio format — the
            // canBeSpatialized answer rides the format.
            updateSpatialState()
            refreshAudioOffloadSelection()
        }

        override fun onVolumeChanged(volume: Float) {
            cachedVolume = volume
        }

        // NOTE: onMediaMetadataChanged is intentionally NOT overridden here.
        // Previously a pinned title/artwork re-apply path called
        // `player.replaceMediaItem(0, ...)` whenever Media3 reported an empty
        // metadata — which it does repeatedly for HLS/transcoded manifests
        // (Jellyfin transcode playlists carry no metadata). Mutating the
        // currently-playing MediaItem from inside that callback disrupts
        // ExoPlayer's HLS timeline/seek state and was the root cause of
        // seeks restarting playback from 0 on transcoded media. Metadata
        // pinning for the system MediaSession is now handled externally via
        // a ForwardingPlayer in VideoPlayerViewModel.createVideoMediaSession.
    }

    /**
     * Captures the video renderer's [DecoderCounters] the moment the video
     * stream is enabled, so [updateVideoStats] can read live dropped/rendered
     * frame counts. Reset on disable/release.
     */
    private val decoderCountersListener = object : AnalyticsListener {
        override fun onVideoEnabled(eventTime: AnalyticsListener.EventTime, decoderCounters: DecoderCounters) {
            videoDecoderCounters = decoderCounters
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            videoDecoderName = decoderName
        }

        override fun onVideoDisabled(eventTime: AnalyticsListener.EventTime, decoderCounters: DecoderCounters) {
            videoDecoderCounters = null
            videoDecoderName = null
        }
    }

    // LoadRebuildInputs + the reuse-vs-rebuild decision moved to commonMain
    // (ExoPlayerReusePolicy.kt) so the equality set — including the
    // drmProvider identity semantics and the stream-cache eligibility flag —
    // is jvmTest-pinned; this engine keeps only the field below.

    private var lastRebuildInputs: LoadRebuildInputs? = null

    /**
     * The current config's [ExoPlayerEngineConfig] payload, or the default
     * when the config carries none — the single home for that fallback read
     * (the load path and the spatial-state refresh both need it).
     */
    private val currentExoConfig: ExoPlayerEngineConfig
        get() = (currentConfig.engineSpecific as? ExoPlayerEngineConfig) ?: ExoPlayerEngineConfig()

    /**
     * Fresh in-sink processor instances (and the chain/dialogue-boost
     * wrappers that hold them) for a rebuilt player. Called on the full
     * rebuild path of [load] after [release] tears down the previous player.
     * Every processor knob is config-derived ([AudioEffectChain.apply]
     * re-applies the full surface from `currentConfig` at the end of [load]),
     * so the fresh instances need no state carried over.
     */
    private fun rebuildAudioEffectSet() {
        highPassFilter = HighPassFilterAudioProcessor()
        dialogueBoost = DialogueBoostHelper(equalizerHelper, highPassFilter)
        channelMixProcessor = ChannelMixAudioProcessor()
        dynamicsProcessor = DynamicsCompressorAudioProcessor()
        replayGainProcessor = ReplayGainAudioProcessor()
        audioEffectChain = AudioEffectChain(
            dialogueBoost = dialogueBoost,
            nightMode = nightMode,
            equalizerHelper = equalizerHelper,
            bassBoostHelper = bassBoostHelper,
            virtualizerHelper = virtualizerHelper,
            reverbHelper = reverbHelper,
            loudnessEnhancerHelper = loudnessEnhancerHelper,
            channelMixProcessor = channelMixProcessor,
            dynamicsProcessor = dynamicsProcessor,
            replayGainProcessor = replayGainProcessor,
        )
    }

    override fun load(request: PlaybackRequest) {
        // Per-request epoch first (see bumpLoadEpoch): the session watcher's
        // stale-baseline drop reads it, so it must move before any state write.
        bumpLoadEpoch()
        _terminalStateProofEpoch.value = null
        ensurePlayerThread("load")

        currentNormalizationGain = request.requestSpecific?.normalizationGain

        val exoCfg = currentExoConfig
        val assForRequest = AssSupport.hasAssSubtitles(request)
        val streamCacheEligible = isStreamCacheEligible(request)
        // The HDR output posture is a CONSTRUCTION-time input: engagement of
        // the GL video-graph path is sticky for the built player (see
        // LoadRebuildInputs.hdrGlEngaged). DRM sessions never engage —
        // `setVideoEffects` explicitly does not support DRM content.
        val hdrDecision = resolveHdrDecision()
        val hdrGlEngaged = hdrDecision.toneMappingActive &&
            currentConfig.drmSessionManagerProvider == null
        val inputs = LoadRebuildInputs(
            decoderMode = currentConfig.decoderMode,
            exoCfg = exoCfg,
            minBufferMs = request.minBufferMs,
            maxBufferMs = request.maxBufferMs,
            serverUrl = request.serverUrl,
            authToken = request.authToken,
            headers = request.headers,
            assSession = assForRequest,
            drmProvider = currentConfig.drmSessionManagerProvider,
            streamCacheEligible = streamCacheEligible,
            hdrGlEngaged = hdrGlEngaged,
        )

        val existingPlayer = player
        // The null check stays local so Kotlin can smart-cast for the reuse
        // call; the presence flag inside the predicate exists for the pure
        // commonMain test seam (no Media3 type crosses the boundary).
        if (existingPlayer != null && shouldReuseExistingPlayer(
                existingPlayerPresent = true,
                lastInputs = lastRebuildInputs,
                newInputs = inputs,
            )
        ) {
            lastLoadedRequest = request
            reusePlayerForRequest(existingPlayer, request, exoCfg, assForRequest)
            return
        }

        // Full teardown-as-reset before the rebuild. release() cancels the
        // prior engineScope generation (stopping any active ticker / shared
        // collector tied to the outgoing player); ensureLiveEngineScope() at
        // the tail of load() revives engineScope and advances scopeEpoch once
        // the new player is built so active and future position collectors
        // rebind cleanly.
        //
        // EXCEPT the UI-owned surface wiring must survive this reset:
        // createReplacementEngine publishes the engine object BEFORE this
        // load() builds the player (the desktop mpv wid contract needs the
        // embed target mounted first), so the screen's PlayerView factory can
        // run inside any suspension window between publication and here —
        // createSurfaceView assigns playerView, and the release() below
        // discards it. A view created that way never receives the rebuilt
        // player (the factory runs once per engine instance, key(currentEngine)
        // never re-runs it), PlayerView keeps player=null for the engine's
        // lifetime, media3 routes the decoded frames to a dummy surface, and
        // playback looks fine while the video is black — position advancing,
        // audio playing, zero frames composited. Snapshot the UI-owned triple
        // and restore it when the teardown dropped it and no newer view took
        // its place; the rebuilt player re-attaches further down.
        val preservedView = playerView
        val preservedListener = frameSizeListener
        val preservedSubtitleHost = externalSubtitleHost
        release()
        if (preservedView != null && playerView == null) {
            playerView = preservedView
            frameSizeListener = preservedListener
            externalSubtitleHost = preservedSubtitleHost
            preservedListener?.let { preservedView.addOnLayoutChangeListener(it) }
        }
        // Rebuild audio-effect set + store the active request for mid-session
        // side-loaded ASS rebuilds after release() clears the prior one.
        rebuildAudioEffectSet()
        lastRebuildInputs = inputs
        lastLoadedRequest = request

        // The rebuild's ordered build decisions, folded once (the plan owns
        // the DECISIONS — sink shape, ASS session, extractor pairing, buffer
        // numbers — jvmTest-pinned in ExoBuildPlanTest; this body is the
        // plan executor: a when per verdict over Exo API assembly).
        val plan = ExoBuildPlan.of(
            ExoBuildInputs(
                decoderMode = currentConfig.decoderMode,
                audioPassthrough = currentConfig.audioPassthrough,
                assSession = assForRequest,
                minBufferMs = request.minBufferMs,
                maxBufferMs = request.maxBufferMs,
                backBufferDurationMs = exoCfg.backBufferDurationMs,
                // The playback-slice buffer rows arrive folded into exoCfg
                // (EngineConfigBuilder's Exo arm — direct engine inputs,
                // defaults = the historical posture below), so the plan's
                // start/target numbers trace to prefs like every other input.
                bufferPosture = exoCfg.exoBufferPosture,
            ),
        )

        val selector = DefaultTrackSelector(context)
        applyRequestTrackSelection(selector, request, exoCfg)
        trackSelector = selector

        // Custom renderers factory injects the in-sink AudioProcessor chain
        // (channel mix → dynamics → ReplayGain → high-pass) into the video
        // ExoPlayer path. Kept as the base; the ASS path wraps it below so the
        // AudioProcessor chain is preserved on both paths.
        val baseRenderersFactory = object : DefaultRenderersFactory(context) {
            init {
                setExtensionRendererMode(
                    when (plan.extensionRendererMode) {
                        ExoBuildPlan.ExtensionRendererMode.ON -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                        ExoBuildPlan.ExtensionRendererMode.OFF -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                        ExoBuildPlan.ExtensionRendererMode.PREFER -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                    },
                )
                setEnableDecoderFallback(exoCfg.enableDecoderFallback)
            }

            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): DefaultAudioSink {
                // The plan's sink shape (see ExoBuildPlan.SinkShape): the
                // passthrough arm builds the bare sink, the in-sink arm the
                // processor chain. CONSTRUCTION-time split: the renderer set
                // (and its sink) is fixed at player build, so a mid-session
                // passthrough flip applies on the next player rebuild (the
                // mode/decoder reload path), while the track-selection half
                // re-pushes live.
                return when (plan.sinkShape) {
                    ExoBuildPlan.SinkShape.PassthroughBitstream ->
                        DefaultAudioSink.Builder(context)
                            .setEnableFloatOutput(enableFloatOutput)
                            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                            .build()
                    ExoBuildPlan.SinkShape.InSinkProcessorChain ->
                        DefaultAudioSink.Builder(context)
                            // ONE in-sink chain order, shared with the music sink
                            // (core:data `inSinkAudioChain`): channel mix first — it
                            // may change the channel count, so every downstream
                            // processor must see the remixed layout — then
                            // dynamics/ReplayGain and the dialogue-boost high-pass.
                            // No balance processor: video has no L/R balance surface
                            // (the declared divergence from music's in-sink balance,
                            // recorded on the factory's KDoc).
                            .setAudioProcessors(
                                inSinkAudioChain(
                                    channelMixProcessor = channelMixProcessor,
                                    dynamicsProcessor = dynamicsProcessor,
                                    replayGainProcessor = replayGainProcessor,
                                    highPassProcessor = highPassFilter,
                                ),
                            )
                            .setEnableFloatOutput(enableFloatOutput)
                            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                            .build()
                }
            }
        }

        val loadControl = with(plan.loadControl) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    minBufferMs,
                    maxBufferMs,
                    bufferPosture.initialBufferMs,
                    bufferPosture.rebufferBufferMs,
                )
                .setTargetBufferBytes(bufferPosture.targetBufferBytes)
                .setBackBuffer(backBufferDurationMs, bufferPosture.retainBackBuffer)
                .build()
        }

        // The plan's ASS session verdict executes: only the engage arm creates
        // the handler; non-ASS sessions keep the existing
        // DefaultSubtitleParserFactory path untouched, so the existing engine
        // tests (which never carry ASS sources) are unaffected.
        assEnabledForSession = when (plan.assSession) {
            ExoBuildPlan.AssSessionVerdict.LibassEngages -> true
            ExoBuildPlan.AssSessionVerdict.Discharges -> false
        }
        // Reset the active-track ASS flag: a reused engine (load() called again
        // without release()) must not carry over stale activeTrackIsAss=true from
        // a prior ASS track, which would hide subtitles until the next select.
        activeTrackIsAss = false

        val offsetUsProvider: () -> Long = { currentConfig.subtitleDelayMs * 1000L }

        // Construct the AssHandler FIRST (before the delegate parser factory)
        // so AssSubtitleParserFactory can reference it. On the non-ASS path the
        // handler stays null and the DefaultSubtitleParserFactory is used.
        if (assEnabledForSession) {
            val renderType = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P)
                AssRenderType.OVERLAY_CANVAS else AssRenderType.OVERLAY_OPEN_GL
            assHandler = AssHandler(renderType)
        }

        // One offset mechanism covers both paths: the OffsettingSubtitleParser
        // Factory wraps whichever delegate is active, so the subtitle-delay slider
        // shifts cues on the ASS path too (libass reads the shifted start times).
        // On the ASS path the delegate chain is the AssStyleOverrideParserFactory
        // (FORCE-mode header rewrite, reads currentConfig lazily) wrapping the
        // concrete AssSubtitleParserFactory; the same wrapper is handed to
        // [AssStyleOverrideExtractorsFactory] below for embedded-MKV ASS, while
        // the offset wrapper handles side-loaded external ASS subs.
        val assParserFactory: AssSubtitleParserFactory? =
            if (assEnabledForSession) AssSubtitleParserFactory(assHandler!!) else null
        val delegateParserFactory: androidx.media3.extractor.text.SubtitleParser.Factory =
            assParserFactory?.let {
                AssStyleOverrideParserFactory(it) { currentConfig.subtitleStyle }
            } ?: DefaultSubtitleParserFactory()
        val recordCueWindow: (CueTrackKey, Long, Long, List<Cue>) -> Unit = { trackKey, startTimeUs, durationUs, cues ->
            synchronized(cueWindowCacheLock) {
                cueWindowCache.record(trackKey, startTimeUs, durationUs, cues)
            }
        }
        val recheckPostSeekWindow: (CueTrackKey) -> Unit = { _ ->
            if (needsPostSeekWindowRecheck) {
                runOnPlayerThread {
                    if (needsPostSeekWindowRecheck &&
                        (showingSeekRestoredCues || awaitingPostSeekEmptyClear || latestRawCues.isEmpty())
                    ) {
                        needsPostSeekWindowRecheck = false
                        refreshSeekRestoredCuesFromCache(overridePositionMs = lastSeekDiscontinuityPositionMs)
                    } else {
                        needsPostSeekWindowRecheck = false
                    }
                }
            }
        }
        val extractorTranscodedTracks = java.util.concurrent.ConcurrentHashMap.newKeySet<CueTrackKey>()
        val offsetFactory = OffsettingSubtitleParserFactory(
            delegate = delegateParserFactory,
            offsetUsProvider = offsetUsProvider,
            onCuesParsed = recordCueWindow,
            onBatchParsed = recheckPostSeekWindow,
            shouldCaptureTrack = { key -> key !in extractorTranscodedTracks },
        )

        val baseExtractorsFactory = DefaultExtractorsFactory().apply {
            setSubtitleParserFactory(offsetFactory)
            // Embedded cover art (MP4 `covr`, fMP4, MP3/FLAC pictures) is never
            // read on this path: the session's title/artwork are pinned from the
            // request (see the onMediaMetadataChanged note above), so parsing
            // the bitmaps only holds their bytes for the file's duration. A
            // build constant, not a plan verdict — no input varies it.
            setDisableArtworkMetadata(true)
        }
        val extractorsFactory = CueCapturingExtractorsFactory(
            delegate = baseExtractorsFactory,
            onCuesCaptured = recordCueWindow,
            onSampleCaptured = recheckPostSeekWindow,
            onTrackConfigured = { key -> extractorTranscodedTracks += key },
        )

        val dataSourceFactory = createAuthenticatedDataSourceFactory(
            serverUrl = request.serverUrl,
            token = request.authToken,
            headers = request.headers,
            enableStreamCache = streamCacheEligible,
        )

        // The plan's extractor pairing: on the ASS arm, wrap the extractors
        // with Matroska+ASS support (for ASS embedded in MKV) and the
        // renderers with the libass text renderer; the plain arm reproduces
        // the pre-ASS build exactly. The extractor swap mirrors ass-media's
        // withAssMkvSupport extension but takes the style-override wrapper:
        // AssMatroskaExtractor accepts the SubtitleParser.Factory INTERFACE,
        // so the FORCE-mode header rewrite reaches embedded ASS too (the
        // library's extension only accepts the concrete
        // AssSubtitleParserFactory).
        val (finalRenderersFactory, msf) = when (plan.extractorPairing) {
            ExoBuildPlan.ExtractorPairing.AssAwareExtractors -> {
                val assExtractors = CueCapturingExtractorsFactory(
                    delegate = AssStyleOverrideExtractorsFactory(
                        baseExtractorsFactory,
                        delegateParserFactory,
                        assHandler!!,
                    ),
                    onCuesCaptured = recordCueWindow,
                    onSampleCaptured = recheckPostSeekWindow,
                    onTrackConfigured = { key -> extractorTranscodedTracks += key },
                )
                // Own clock-pump factory instead of ass-media's AssRenderersFactory:
                // the library's appended AssRenderer derives the render clock from
                // the renderer position minus a hardcoded 10¹² µs base, and the
                // player's own position cannot be queried from the playback thread —
                // see [AssClockPumpRenderersFactory] for the delta-integration
                // approach used instead.
                val renderers = AssClockPumpRenderersFactory(
                    assHandler!!,
                    baseRenderersFactory,
                    startMediaTimeUs = request.startPositionMs * 1000L,
                )
                val sourceFactory = DefaultMediaSourceFactory(dataSourceFactory, assExtractors)
                    .setSubtitleParserFactory(offsetFactory)
                renderers to sourceFactory
            }
            ExoBuildPlan.ExtractorPairing.PlainExtractors -> {
                // setSubtitleParserFactory on the MediaSourceFactory so that side-
                // loaded (side-car SubtitleConfiguration) text subs are also parsed
                // through the offset wrapper. The extractors-level factory set above
                // only covers embedded text tracks; side-car subs are parsed by the
                // MSF's own factory, which must be the offset factory too.
                baseRenderersFactory to DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
                    .setSubtitleParserFactory(offsetFactory)
            }
        }

        // DRM: attach a DrmSessionManager only when the caller supplied one via
        // EngineConfig.drmSessionManagerProvider. This is the single extension
        // point for content protection — the engine never hard-codes Widevine
        // or any scheme, so it stays testable without a DRM framework. A `null`
        // manager (clear content) leaves Media3's default no-DRM path in place.
        // The provider's return is type-erased (`Any?`, common-ization);
        // only a media3 DrmSessionManager attaches — anything else is ignored.
        currentConfig.drmSessionManagerProvider?.provide()?.let { raw ->
            (raw as? DrmSessionManager)?.let { drmManager ->
                msf.setDrmSessionManagerProvider { drmManager }
            }
        }

        val audioAttrs = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // WAKE_MODE_NETWORK additionally acquires a Wi-Fi multicast lock so the
        // CPU/Wi-Fi stay awake during backgrounded HTTP streaming playback (the
        // common JellyPlay case — request carries serverUrl/authToken/headers).
        // WAKE_MODE_LOCAL is intended for local file playback. Using LOCAL for
        // HTTP streams risks buffering/drops when the screen is off on battery-
        // conscious devices. Requires android.permission.WAKE_LOCK to take
        // effect (declared in the manifest).
        val isNetworkStream = request.uri.startsWith("http", ignoreCase = true) ||
            request.uri.startsWith("rtmp", ignoreCase = true)

        // handleAudioFocus is FORCED OFF (the video focus slice): the OS
        // audio-focus seat belongs to core:data's PlaybackFocus module now —
        // a second, engine-internal request would fight that seat exactly
        // like the music migration's crossfade-secondary case. Focus prefs
        // (pause-on-loss / duck-on-transient) ride the module's
        // VideoFocusPolicyInput, never this builder.
        // setHandleAudioBecomingNoisy stays true: the headphone-unplug
        // auto-pause is focus-independent and media3-native.
        val exo = ExoPlayer.Builder(context)
            .setRenderersFactory(finalRenderersFactory)
            .setMediaSourceFactory(msf)
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, false)
            .setWakeMode(if (isNetworkStream) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
            .setHandleAudioBecomingNoisy(true)
            .setBandwidthMeter(bandwidthMeter)
            .setVideoScalingMode(exoCfg.videoScalingMode.value)
            .setVideoChangeFrameRateStrategy(exoCfg.frameRateStrategy.value)
            .setSkipSilenceEnabled(exoCfg.skipSilence)
            .build()

        exo.addListener(listener)
        exo.addAnalyticsListener(decoderCountersListener)
        player = exo
        // The view must mirror the engine's player under any ordering: a
        // PlayerView created before this point (factory ran while player was
        // still null — see the preserved view in the teardown above) holds
        // player=null until this re-attach. When the ordering is the usual
        // one — player built before the factory ran — this is a no-op.
        playerView?.let { pv ->
            if (pv.player !== exo) pv.player = exo
        }

        // Engage the GL video-graph path for HDR→SDR tone mapping. Media3
        // 1.11.1 has no force-tone-map lever (`setRequestOpenGlToneMapping` is
        // instance-level on an unreachable wrapper), so this only REQUESTS the
        // path: frames route through DefaultVideoFrameProcessor, whose
        // SDR-output branch applies the HDR→SDR tone map exactly when the
        // output surface's EGL context cannot present the content's transfer.
        // Must be called at least once before prepare(); media3-effect is on
        // the classpath (the implementation reflection-checks it) — a
        // pathological failure is absorbed, leaving the native path (and the
        // stats decision as-is, since the resolver reports expectations).
        if (hdrGlEngaged) {
            runCatching { exo.setVideoEffects(emptyList()) }
                .onFailure { Log.w(TAG, "HDR GL tone-mapping path engagement failed", it) }
        }

        // Wire the AssHandler to the player and inject the bundled fallback
        // font (and any user-installed fonts) so libass can resolve families.
        // ass-media's font API is per-file byte[] (AssHandler.addFont), not a
        // directory path. FontProvider's cache serves the bytes — the startup
        // pre-warm loads them on IO once per process, so this Main-thread path
        // (which runs on every load()/track change) does no disk I/O.
        assHandler?.let { handler ->
            handler.init(exo)
            runCatching {
                fontProvider.cachedFontBytes().forEach { (name, bytes) ->
                    runCatching { handler.addFont(name, bytes) }
                }
            }
        }
        // Attach/re-create subtitle overlays when PlayerView survived a rebuild
        // (createSurfaceView does not re-run when preservedView was reused).
        playerView?.let { pv -> ensureSubtitleViews(pv) }

        // Build media item
        val subtitleConfigs = buildSubtitleConfigurations(request)
        val mediaItem = buildRequestMediaItem(request, subtitleConfigs)
        attachMediaItemAndPrepare(exo, mediaItem, subtitleConfigs, request)

        applyAudioEffects()
        // The fresh session's inputs (config + offload mode); the format
        // arrives with the first tracks/session-id callbacks.
        updateSpatialState()
        ensureLiveEngineScope()
    }

    /**
     * Fast path for an unchanged-config reload on a live player (the
     * binge-watch/autoplay case): swap the media item and prepare instead of
     * tearing down and rebuilding the whole ExoPlayer — no DefaultRenderers
     * reflection scan, no re-created LoadControl/media-source factories, and
     * the player keeps its state (buffers may partially survive where the
     * timeline allows). Rendered behavior matches a fresh engine; only
     * construction latency and the inter-item rebuffer disappear.
     */
    private fun reusePlayerForRequest(
        exo: ExoPlayer,
        request: PlaybackRequest,
        exoCfg: ExoPlayerEngineConfig,
        assForRequest: Boolean,
    ) {
        assEnabledForSession = assForRequest
        // Reset the active-track ASS flag: the reused engine must not carry
        // over stale activeTrackIsAss=true from a prior ASS track.
        activeTrackIsAss = false
        // Mirror the per-item state resets of release()+rebuild for the fields
        // the fresh path re-establishes. The item-scoped granularity (no
        // transport-leaf flip) — release() adds those via
        // [resetPublishedEngineState].
        resetItemScopedPublishedState()

        trackSelector?.let { applyRequestTrackSelection(it, request, exoCfg) }

        val subtitleConfigs = buildSubtitleConfigurations(request)
        val mediaItem = buildRequestMediaItem(request, subtitleConfigs)
        attachMediaItemAndPrepare(exo, mediaItem, subtitleConfigs, request)

        applyAudioEffects()
        updateSpatialState()
    }

    /**
     * The ExoPlayer residue cleared alongside the base resets: stale
     * cues from the previous item would linger into the new one's loading
     * window, and the previous episode's buffered position, decoder counters,
     * and "Stats for Nerds" snapshot would surface briefly on the new item.
     * The flow resets themselves live in [BasePlayerEngine].
     */
    override fun onResetItemScopedState() {
        lastSelectedTextTrackId = null
        subtitleTrackAutoDisabled = false
        resetSeekRestoreState()
        rendererLiveCues = emptyList()
        synchronized(cueWindowCacheLock) { cueWindowCache.clear() }
        latestRawCues = emptyList()
        managedSubtitleView?.setCues(emptyList())
        resetStatsGuard()
        // The change-guard's sample dies with the item too — the new item's
        // first stats tick must never be suppressed by the previous one.
        statsGuard.reset()
        videoDecoderCounters = null
        videoDecoderName = null
        wasPlayingBeforeActivityPause = false
    }

    /**
     * Common tail of the rebuild ([load]) and reuse ([reusePlayerForRequest])
     * paths: record the item-scoped state, then start playback with the resume
     * position folded into the prepare — `setMediaItem(item, startPositionMs)`
     * → `prepare()` → `play()`, one path for every load shape.
     *
     * Why the position is ALWAYS folded into `setMediaItem` and never applied
     * as a post-prepare seek: preparation then starts AT the resume position
     * instead of resolving position 0 first and immediately seeking away — on
     * direct play that erases the initial HTTP range fetch at 0 (its bytes are
     * thrown away the moment the correction seek lands), and on HLS/transcode
     * it saves the extra playlist/segment fetch at 0 plus the position
     * discontinuity that seek fires. One prepare, no double-buffer, and one
     * fewer client-visible seek event. The subtitle-delay boot case keeps
     * working unchanged through the same fold: a delay configured before
     * load() (updateConfig fires before load() creates the player, so the
     * refreshSubtitlesForOffsetChange reload no-ops) is applied by the initial
     * parse through the OffsettingSubtitleParserFactory at the folded
     * position — the same proven path the live slider uses.
     *
     * [PlaybackRequest.startPositionMs] passes through untouched, including
     * 0: Media3's two-arg overload reads the value as an explicit absolute
     * start (only `C.TIME_UNSET` would mean "default position"), and `0`
     * resolves to the same position-0 start the former `setMediaItem(item)` +
     * skip-the-seek path produced for these plain, unclipped items (no
     * clippingConfiguration/liveConfiguration default-position offset).
     * Keeping the value raw — never rewriting it to `C.TIME_UNSET` — means a
     * future clipping-aware MediaItem cannot silently turn an explicit
     * "start at 0" into "start at the clipped default".
     */
    private fun attachMediaItemAndPrepare(
        exo: ExoPlayer,
        mediaItem: MediaItem,
        subtitleConfigs: List<MediaItem.SubtitleConfiguration>,
        request: PlaybackRequest,
    ) {
        currentMediaItem = mediaItem
        serverDurationMs = request.serverDurationMs
        currentSubtitleConfigs.clear()
        currentSubtitleConfigs.addAll(subtitleConfigs)
        exo.setMediaItem(mediaItem, request.startPositionMs)
        exo.prepare()
        exo.play()
    }

    /**
     * Request-scoped track-selection parameters. Built from bare defaults —
     * not `buildUponParameters()` — so a reused selector never carries
     * preferred languages, a bitrate cap, or overrides from the previous
     * item; a fresh selector in the rebuild path gets the same base.
     */
    private fun applyRequestTrackSelection(
        selector: DefaultTrackSelector,
        request: PlaybackRequest,
        exoCfg: ExoPlayerEngineConfig,
    ) {
        val params = DefaultTrackSelector.Parameters.Builder(context)
        if (request.preferredAudioLanguage != null) {
            params.setPreferredAudioLanguage(request.preferredAudioLanguage)
        }
        if (request.preferredSubtitleLanguage != null) {
            params.setPreferredTextLanguage(request.preferredSubtitleLanguage)
        }
        if (request.preferAudioDescription) {
            // Engine-level AD bias: prefer narrated tracks without removing the
            // plain track from contention (no AD track → the language match
            // stands). The selection policy's title-bridge remains the
            // authoritative rung; this only aligns the platform selector.
            params.setPreferredAudioRoleFlags(C.ROLE_FLAG_DESCRIBES_VIDEO)
        }
        if (request.maxVideoBitrate != null) {
            // Local val captures the non-null value: maxVideoBitrate now lives
            // in :feature:player:core (different module), so Kotlin can no
            // longer smart-cast the cross-module public property. We are inside
            // the null-check branch, so !! is provably safe.
            params.setMaxVideoBitrate(request.maxVideoBitrate!!)
        }
        // The HDR delivery posture (HdrFormatPreference) owns the preferred
        // MIME ordering when set — it is the finer settings surface over the
        // raw list. See ExoPassthroughOffload.preferredMimeTypes for the
        // fold (DV / HEVC ordering; SDR_ONLY and AUTO leave the raw list).
        val mimeOrder = ExoPassthroughOffload.preferredMimeTypes(
            pref = exoCfg.hdrFormatPreference,
            base = exoCfg.preferredVideoMimeTypes,
        )
        if (mimeOrder.isNotEmpty()) {
            params.setPreferredVideoMimeTypes(*mimeOrder.toTypedArray())
        }
        // Media3 surfaces audio offload through the track selector, not the
        // ExoPlayer.Builder. The mode composes the user's plain offload pref
        // with the bitstream-passthrough gate (passthrough requested + the
        // active codec allow-listed → REQUIRED). The sink half of the
        // posture is construction-time (see buildAudioSink); the selection
        // half is re-pushed live as the active codec resolves (see
        // refreshAudioOffloadSelection).
        val offloadMode = ExoPassthroughOffload.offloadMode(
            passthroughRequested = currentConfig.audioPassthrough,
            passthroughCodecs = currentConfig.audioPassthroughCodecs,
            activeAudioMime = null, // nothing is selected yet at apply time
            configuredMode = exoCfg.audioOffloadMode,
        )
        if (offloadMode != androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED) {
            params.setAudioOffloadPreferences(
                androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.Builder()
                    .setAudioOffloadMode(offloadMode)
                    .build(),
            )
        }
        selector.setParameters(params)
    }

    /**
     * The live half of the passthrough posture: re-pushes the track
     * selector's offload mode once the ACTIVE audio codec resolves (tracks
     * changed / audio session re-bound). When the resolved codec is excluded
     * from the passthrough allow-list, the REQUIRED posture drops back to
     * the plain pref (or disabled) so decode-to-PCM stands; when the codec
     * is allow-listed, REQUIRED pursues the bitstream path. Change-guarded
     * on the selector's current mode so an unrelated parameter push does not
     * churn selections.
     */
    private fun refreshAudioOffloadSelection() {
        val selector = trackSelector ?: return
        val exoCfg = currentExoConfig
        val mode = ExoPassthroughOffload.offloadMode(
            passthroughRequested = currentConfig.audioPassthrough,
            passthroughCodecs = currentConfig.audioPassthroughCodecs,
            activeAudioMime = player?.audioFormat?.sampleMimeType,
            configuredMode = exoCfg.audioOffloadMode,
        )
        if (selector.parameters.audioOffloadPreferences.audioOffloadMode == mode) return
        selector.setParameters(
            selector.buildUponParameters()
                .setAudioOffloadPreferences(
                    androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.Builder()
                        .setAudioOffloadMode(mode)
                        .build(),
                ),
        )
    }

    private fun buildSubtitleConfigurations(
        request: PlaybackRequest,
    ): List<MediaItem.SubtitleConfiguration> =
        request.externalSubtitles.mapNotNull { sub ->
            val mimeType = sub.mimeType ?: SubtitleFormatCatalog.mapCodecToMime(sub.codec ?: sub.label) ?: return@mapNotNull null
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setId(sub.id)
                .setMimeType(mimeType)
                .setLanguage(sub.language)
                .setLabel(sub.label)
                .setSelectionFlags(
                    (if (sub.isDefault) C.SELECTION_FLAG_DEFAULT else 0) or
                        (if (sub.isForced) C.SELECTION_FLAG_FORCED else 0)
                )
                .build()
        }

    private fun buildRequestMediaItem(
        request: PlaybackRequest,
        subtitleConfigs: List<MediaItem.SubtitleConfiguration>,
    ): MediaItem {
        val metadataBuilder = MediaMetadata.Builder().setTitle(request.title)
        if (request.artworkUri != null) {
            metadataBuilder.setArtworkUri(Uri.parse(request.artworkUri))
        }

        return MediaItem.Builder()
            .setUri(request.uri)
            .setTag(loadEpoch.value)
            .apply {
                // MIME-type hint so DefaultMediaSourceFactory selects the right
                // MediaSource (HlsMediaSource vs progressive extractor):
                //  - Caller-provided hint wins (offline container sniffing).
                //  - Transcoded streams are served as Jellyfin HLS master
                // playlists (master.m3u8) — without the hint ExoPlayer
                // relies on extension detection, which is fragile when the
                // query string trails the .m3u8 path. The official Jellyfin
                // Android client pins APPLICATION_M3U8 the same way. This is
                // also what makes native HLS seeking (segment + EXTINF
                // resolution) reliable on a transcode.
                val callerMime = request.requestSpecific?.mimeType
                val inferredMime = when {
                    callerMime != null -> callerMime
                    isHlsRequest(request) -> MimeTypes.APPLICATION_M3U8
                    else -> null
                }
                inferredMime?.let { setMimeType(it) }
            }
            .setSubtitleConfigurations(subtitleConfigs)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    /**
     * Builds the media [DataSource.Factory] chain:
     * `[VideoStreamCache] → auth ResolvingDataSource → Default → OkHttp`.
     *
     * The OkHttp/UA/auth-header/DefaultDataSource prologue is the shared
     * [authenticatedDataSourceFactory] seam (player-contract androidMain —
     * the same factory ExoLiveEngine consumes; this engine's former
     * hand-typed copy of those lines is gone). The request's headers ride
     * through [authenticatedDataSourceFactory]'s extraRequestHeaders slot —
     * the session manager already folds the identical
     * [JellyfinAuthorizationHeader.tokenOnlyHeader] pair for this token into
     * them, so the seam's own auth-pair construction merges idempotently and
     * the default request properties are byte-identical to the former body.
     *
     * Route media streams through the shared app OkHttp stack rather than a
     * standalone HttpURLConnection: the injected client carries the shared
     * connection pool, the BandwidthInterceptor that feeds adaptive bitrate
     * selection, and HTTP/2 multiplexing — so the highest-bandwidth traffic
     * reuses the same wiring as every other request. OkHttp follows
     * cross-protocol redirects by default, and the "streaming" qualifier
     * already sets a >=30s read timeout. The ResolvingDataSource auth wrapper
     * composes unchanged.
     *
     * Constraint: the shared client's OkHttp disk Cache does NOT cover media
     * bytes — ExoPlayer's progressive source issues `206 Partial Content`
     * range requests, which OkHttp's Cache never stores (it only caches
     * complete 200 responses). Backward seeks and re-opened segments would
     * therefore re-fetch from the network. [enableStreamCache] (see
     * [isStreamCacheEligible]) adds the [VideoStreamCache] CacheDataSource
     * layer around the HTTP base factory for content-stable URLs only, which
     * serves and fills a byte-range cache with volatile-param-stripped keys
     * (the seam's [authenticatedDataSourceFactory] `composeBase` slot). The
     * layer sits below [DefaultDataSource]'s scheme routing (and the auth
     * resolver above it), so side-loaded local/content subtitle URIs bypass
     * the cache entirely — only media bytes are ever pinned.
     */
    private fun createAuthenticatedDataSourceFactory(
        serverUrl: String?,
        token: String?,
        headers: Map<String, String>,
        enableStreamCache: Boolean,
    ): DataSource.Factory {
        var factory: DataSource.Factory = authenticatedDataSourceFactory(
            context = context,
            okHttpClient = streamingOkHttpClient,
            authToken = token,
            extraRequestHeaders = headers,
            composeBase = { httpDataSourceFactory ->
                // Cache the HTTP base only: DefaultDataSource routes
                // file/content/asset URIs through its own non-base sources,
                // keeping them out of the cache. Passthrough (returns the
                // upstream unchanged) when the cache directory cannot be
                // opened — playback never breaks.
                if (enableStreamCache && videoStreamCache != null) {
                    videoStreamCache.getCacheDataSourceFactory(httpDataSourceFactory)
                } else {
                    httpDataSourceFactory
                }
            },
        )

        val authority = serverUrl?.let { Uri.parse(it).authority }
        if (authority != null && token != null) {
            val authHeader = JellyfinAuthorizationHeader.tokenOnlyHeader(token)
            // The auth pair is request-invariant, and the resolve lambda runs
            // per HTTP media chunk — hoist the singleton header map out of it
            // so each invocation doesn't rebuild the map (+ merge).
            val authHeaderMap = mapOf(authHeader)
            factory = ResolvingDataSource.Factory(factory) { dataSpec ->
                if (dataSpec.uri.authority.equals(authority, ignoreCase = true)) {
                    // putIfAbsent keeps the `mapOf(authHeader) +
                    // httpRequestHeaders` precedence: existing per-request
                    // headers win on key conflicts.
                    val headers = if (dataSpec.httpRequestHeaders.isEmpty()) {
                        authHeaderMap
                    } else {
                        LinkedHashMap(dataSpec.httpRequestHeaders).apply {
                            putIfAbsent(authHeader.first, authHeader.second)
                        }
                    }
                    dataSpec.withRequestHeaders(headers)
                } else {
                    dataSpec
                }
            }
        }

        return factory
    }

    /**
     * Scopes the video byte cache to content-stable, cacheable requests only:
     *
     *  - **DRM**: a configured [EngineDrmSessionManagerProvider] skips the
     *    cache entirely — DRM content must not have ciphertext (or license
     *    boundaries) pinned in a shared byte cache, and offline license
     *    semantics are out of scope here.
     *  - **Direct Play / Direct Stream only**: transcode URLs are
     *    session-keyed (a fresh PlaybackInfo re-POST mints a new one), so
     *    caching them would churn the LRU for single-use entries. The same
     *    rejection applies to DIRECT_STREAM URLs resolved from the server's
     *    transcode endpoint: they carry `PlaySessionId`/`TranscodingJobId`
     *    even when the play method says direct stream, while the client-built
     *    `?static=true` direct URLs never do.
     *  - **No HLS**: Jellyfin serves transcodes/remuxes as `.m3u8` master
     *    playlists (mirrors the MIME inference in [buildRequestMediaItem]);
     *    their segment URLs churn the cache the same way.
     *  - **No live streams**: `LiveStreamId` direct streams grow at the live
     *    edge — cached spans would never complete and go stale.
     *  - **HTTP(S) only**: local/offline files must not copy bytes into the
     *    cache directory.
     *
     * A `null` [PlaybackRequest.playMethod] (no server resolution) is treated
     * as non-cacheable. Offline/local files carry a `DIRECT_PLAY` default
     * (the PlayerSessionManager offline path) and are excluded by the
     * HTTP(S) check above.
     */
    private fun isStreamCacheEligible(request: PlaybackRequest): Boolean {
        if (currentConfig.drmSessionManagerProvider != null) return false
        val uri = request.uri
        if (!uri.startsWith("http", ignoreCase = true)) return false
        val playMethod = request.playMethod ?: return false
        if (playMethod != PlayMethod.DIRECT_PLAY && playMethod != PlayMethod.DIRECT_STREAM) return false
        if (isHlsRequest(request)) return false
        // Session-scoped params (PlaySessionId/TranscodingJobId/LiveStreamId)
        // are defined once in SESSION_SCOPED_QUERY_PARAMS and rejected here —
        // they are never key-normalized: VideoStreamCache's key factory keeps
        // them intact as the backstop.
        if (isSessionKeyedUrl(uri)) return false
        return true
    }

    /**
     * True when the request points at an HLS playlist: an explicit
     * `application/vnd.apple.mpegurl` MIME hint or a `.m3u8` path (the query
     * string can trail the extension, defeating extension detection). Single
     * source for the MIME inference in [buildRequestMediaItem] and the
     * stream-cache rejection in [isStreamCacheEligible].
     */
    private fun isHlsRequest(request: PlaybackRequest): Boolean =
        request.requestSpecific?.mimeType == MimeTypes.APPLICATION_M3U8 ||
            request.uri.contains(".m3u8", ignoreCase = true)

    override fun release() {
        ensurePlayerThread("release")
        engineScope.cancel()
        // Detach the instance from every main-thread surface FIRST, then hand
        // the blocking release join to the release thread (see the thread's
        // KDoc). Nulling the field before the listener removals mirrors mpv's
        // released-first ordering: no main-thread path can reach the instance
        // once its teardown is scheduled.
        val releasedPlayer = player
        player = null
        releasedPlayer?.removeListener(listener)
        releasedPlayer?.removeAnalyticsListener(decoderCountersListener)
        frameSizeListener?.let { playerView?.removeOnLayoutChangeListener(it) }
        frameSizeListener = null
        // Detach the screen-pinned host first so subtitle views are released from
        // it before the PlayerView is torn down. Without this, reparented views
        // (now living outside the PlayerView subtree) would orphan in a host the
        // engine no longer feeds. The screen's onRelease normally does this, but
        // release() must be safe to call without it.
        externalSubtitleHost = null
        playerView?.player = null
        playerView = null
        releasedPlayer?.let { exo ->
            // Media3 1.11.1 defaults ExoPlayerImpl.throwsWhenUsingWrongThread to
            // true, so calling release() on a background thread aborts in
            // verifyApplicationThread() before tearing down internalPlayer,
            // codecs, or wakelocks. release() already asserts main-thread entry
            // via ensurePlayerThread("release"), matching exo.applicationLooper.
            try {
                exo.release()
            } catch (e: Exception) {
                Log.w(TAG, "ExoPlayer release failed", e)
            }
        }
        trackSelector = null
        currentMediaItem = null
        _terminalStateProofEpoch.value = null
        serverDurationMs = 0L
        currentSubtitleConfigs.clear()
        releaseAudioEffects()
        // The spatial session machinery: stop observing the platform (the
        // callbacks would otherwise fire into a player-less engine) and reset
        // the neutralization so the next load re-derives it from a fresh
        // evaluation.
        spatializerHelper.release()
        // Stop the display-event refreshes: the probe's listener is held
        // strongly by DisplayManager, so it must not outlive the engine.
        displayHdrProbe.release()
        spatialNeutralizationActive = false
        spatialSupersededVirtualizer = false
        audioPipelineReconfiguring = false
        cachedVolume = 1f
        // The remembered unmute level lives in the volume chassis now — reset
        // it with the rest of the per-item state (the former
        // `lastUnmuteVolume = 1f` line).
        volumeChassis.resetUnmuteMemory()
        resetPublishedEngineState()

        // Drop the libass overlay + handler and the managed SubtitleView so
        // the next load() rebuilds them fresh (including detaching from any
        // preserved PlayerView contentFrame / externalSubtitleHost).
        (assOverlayView?.parent as? ViewGroup)?.removeView(assOverlayView)
        assOverlayView = null
        assHandler = null
        assEnabledForSession = false
        activeTrackIsAss = false

        subtitleViewSizeListener?.let { managedSubtitleView?.removeOnLayoutChangeListener(it) }
        subtitleViewSizeListener = null
        detachContentFrameLayoutListener()
        (managedSubtitleView?.parent as? ViewGroup)?.removeView(managedSubtitleView)
        managedSubtitleView = null
        resetSeekRestoreState()
        rendererLiveCues = emptyList()
        synchronized(cueWindowCacheLock) { cueWindowCache.clear() }
        latestRawCues = emptyList()
        lastLoadedRequest = null
    }

    override fun play() = runOnPlayerThread {
        val p = player ?: return@runOnPlayerThread
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0)
        }
        p.play()
    }
    override fun pause() = runOnPlayerThread { player?.pause() }

    // Activity pause/resume rides the final BasePlayerEngine template
    // (remember isPlaying → pause; restore-on-resume only if it was playing).
    // ExoPlayer needs no [onPausedNative]/[onResumingNative] work — PlayerView
    // handles the surface lifecycle itself, and pausing keeps the seek position.

    override fun stop() = runOnPlayerThread { player?.stop() }
    override fun seekTo(positionMs: Long) = runOnPlayerThread { player?.seekTo(positionMs) }
    override fun setPlaybackSpeed(speed: Float) = runOnPlayerThread { player?.setPlaybackSpeed(speed) }

    override fun onScrubbingChanged(active: Boolean) = runOnPlayerThread {
        player?.setScrubbingModeEnabled(active)
    }

    override val volume: Float get() = cachedVolume

    // ── Volume / mute seams ────────────────────────────────────────────
    // The four command bodies are final templates in ReloadablePlayerEngine;
    // ExoPlayer contributes only the native write/read, the Media3 mute
    // vocabulary (zero the handle on mute, restore it to full on unmute — the
    // system stream carries the remembered level), and the player-thread
    // dispatch with its former `player ?: return` abort.

    override fun dispatchVolumeCommand(command: () -> Unit) = runOnPlayerThread {
        if (player != null) command()
    }

    override fun readNativeVolume(): Float? = player?.volume

    override fun applyNativeVolume(normalized: Float) {
        player?.volume = normalized
    }

    override fun nativeVolumeRestore(muted: Boolean): PlaybackVolumePolicy.NativeVolumeRestore =
        if (muted) PlaybackVolumePolicy.NativeVolumeRestore.ZERO
        else PlaybackVolumePolicy.NativeVolumeRestore.FULL

    override fun snapshotIsPlaying(): Boolean = player?.isPlaying ?: super.snapshotIsPlaying()

    override fun onConfigChanged(oldConfig: EngineConfig, newConfig: EngineConfig) {
        val delta = EngineConfigDelta.of(oldConfig, newConfig)
        // decoderMode change: decoding changes require a reload, which is
        // handled by the upper layer recreating the player — nothing to do here.
        //
        // subtitleDelayMs change: the OffsettingSubtitleParserFactory's
        // wrapper reads currentConfig.subtitleDelayMs on each parse() call. A
        // delay adjustment is applied live by refreshSubtitlesForOffsetChange(),
        // which reloads the current MediaItem so Media3 re-parses the subtitles
        // through the offset wrapper with the new value. mpv and libVLC
        // re-evaluate the delay continuously (sub-delay / setSpuDelay), so no
        // reload is needed there.

        if (delta.audioEffectsChanged) {
            applyAudioEffects()
            // The pipeline-reconfiguration gate is exactly the three delta
            // flags (channel-mix trio ‖ normalization pair + dialogue-boost
            // enabled ‖ spatial toggle) — the equivalence with the former
            // `requiresAudioPipelineReconfiguration` re-diff is pinned by
            // `EngineConfigDeltaTest`.
            if (delta.channelMixChanged || delta.audioAfChainChanged || delta.spatialAudioChanged) {
                reconfigureAudioPipeline()
            }
            // The spatial inputs (advisory toggle, headphones-only
            // qualification, virtualizer claim) may have moved; the flip
            // itself re-applies + reconfigures inside the evaluation callback.
            updateSpatialState()
        }

        if (delta.subtitleStyleChanged) {
            runOnPlayerThread { applySubtitleStyle(newConfig.subtitleStyle) }
            // The delay rides SubtitleStyle.offsetMs and is mirrored into
            // subtitleDelayMs by EngineConfigBuilder, so delta.subtitleDelayChanged
            // is exactly the old inner offsetMs re-diff. Media3 caches parsed
            // cues for the active text track and will not re-invoke the
            // OffsettingSubtitleParserFactory for the cached sample — so the
            // overlay would look like it does nothing until the next
            // reload/seek. Rebuild the media item so the subtitle is parsed
            // through the offset wrapper with the new value.
            if (delta.subtitleDelayChanged) {
                refreshSubtitlesForOffsetChange()
            }
        }

        if (delta.sharedPairsChanged) {
            // The HDR delivery posture's preferred-MIME ordering — the one
            // shared pair a RUNNING Exo session can honor (Issue #11 / test
            // 3.18). Without this arm the delta was recorded and silently
            // dropped, so the posture only ever reached the engine on the
            // next load.
            applyHdrMimePreference()
        }
    }

    /**
     * Live re-push of the HDR posture's preferred video MIME ordering: the
     * same fold [applyRequestTrackSelection] stamps at load, rewritten through
     * the running track selector (the [setMaxVideoBitrate] live-selector
     * shape). The posture's GL tone-mapping engagement half is deliberately
     * NOT re-evaluated here — it is load-time and sticky per rebuild
     * ([LoadRebuildInputs.hdrGlEngaged]); the MIME ordering is the part a
     * running session can adopt without one.
     */
    private fun applyHdrMimePreference() {
        runOnPlayerThread {
            // Read on the player thread: a config flip racing the hop must not
            // stamp a stale snapshot into the running selector.
            val exoCfg = currentExoConfig
            val selector = trackSelector ?: return@runOnPlayerThread
            val mimeOrder = ExoPassthroughOffload.preferredMimeTypes(
                pref = exoCfg.hdrFormatPreference,
                base = exoCfg.preferredVideoMimeTypes,
            )
            val params = selector.buildUponParameters()
            // Empty order = CLEAR the preference (AUTO / SDR_ONLY fall back to
            // the engine's default negotiation). The load path skips when
            // empty because a fresh builder holds no preference; the running
            // selector may still carry one stamped at load, so flipping back
            // must remove it.
            params.setPreferredVideoMimeTypes(*mimeOrder.toTypedArray())
            selector.setParameters(params)
        }
    }

    /**
     * Reloads the current MediaItem so Media3 re-parses the subtitles through
     * the [OffsettingSubtitleParserFactory] with the new offset.
     *
     * Media3 caches parsed cues for the active text track: neither a track
     * reselection nor a same-position seek reliably re-invokes the parser for
     * the already-parsed sample (the two-phase disable/re-enable collapses into
     * a net-zero parameter diff before the renderer re-evaluates; a small seek
     * reuses the cached sample). The only reliable nudge is a media-period
     * reset, which tears down the text renderer stream and rebuilds it from
     * scratch — re-running the offset wrapper.
     *
     * Mirrors [reconfigureAudioPipeline] / [addExternalSubtitle]: preserve the
     * position and play state, then [setMediaItem] + [prepare] + resume. The
     * [SubtitleDelayOverlay]'s 250 ms flush debounce coalesces rapid taps into
     * fewer [VideoPlayerViewModel.setSubtitleDelay] calls, and that method
     * further debounces the engine apply (~500 ms) so a whole fine-tune burst
     * triggers a single reload / rebuffer.
     */
    private fun refreshSubtitlesForOffsetChange() {
        val exo = player ?: return
        val mediaItem = currentMediaItem ?: return
        runOnPlayerThread {
            synchronized(cueWindowCacheLock) { cueWindowCache.clear() }
            rendererLiveCues = emptyList()
            cancelSeekRestoreExpiry()
            showingSeekRestoredCues = false
            awaitingPostSeekEmptyClear = true
            needsPostSeekWindowRecheck = true
            withPreservedPlayback { snap ->
                exo.setMediaItem(mediaItem, snap.positionMs)
                exo.prepare()
            }
        }
    }

    override fun selectTrack(type: TrackType, index: Int) = runOnPlayerThread {
        val selector = trackSelector ?: return@runOnPlayerThread
        val p = player ?: return@runOnPlayerThread
        val params = selector.buildUponParameters()
        val exoType = if (type == TrackType.AUDIO) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT

        if (index < 0) {
            if (type == TrackType.SUBTITLE) {
                params.setTrackTypeDisabled(exoType, true)
            }
            params.clearOverridesOfType(exoType)
        } else {
            if (type == TrackType.SUBTITLE) {
                params.setTrackTypeDisabled(exoType, false)
            }
            // Resolve the TrackGroup by type-filtered positional index — the same
            // indexing [buildTracks] uses to publish [MediaTrack.index], so the
            // two stay in sync without the engine-agnostic contract having to
            // carry the opaque (ExoPlayer-specific) TrackGroup reference.
            val groups = p.currentTracks.groups.filter { it.type == exoType }
            if (groups.isEmpty()) {
                selector.setParameters(params)
                return@runOnPlayerThread
            }
            val groupIndex = index.coerceIn(groups.indices)
            if (groupIndex in groups.indices) {
                val group = groups[groupIndex].mediaTrackGroup
                params.setOverrideForType(
                    TrackSelectionOverride(group, (0 until group.length).toList())
                )
            }
        }
        selector.setParameters(params)

        // Track-type toggle for ASS vs non-ASS visibility. Only relevant on the
        // ASS-enabled session: detect whether the *selected* subtitle track is
        // an ASS/SSA track and flip the SubtitleView/AssSubtitleView visibility
        // accordingly. Shares the mime predicate with [selectedTextTrackIsAss]
        // via [isAssFormat] so both stay in lockstep.
        if (type == TrackType.SUBTITLE && assEnabledForSession) {
            val newlyAss = if (index < 0) {
                false
            } else {
                val groups = p.currentTracks.groups.filter { it.type == exoType }
                val groupIndex = index.coerceIn(groups.indices)
                if (groupIndex in groups.indices) {
                    // The override targets every track in the group; ASS tracks
                    // are homogeneous within a group, so the first format's mime
                    // is representative.
                    groups[groupIndex].getTrackFormat(0).let(::isAssFormat)
                } else {
                    false
                }
            }
            if (newlyAss != activeTrackIsAss) {
                activeTrackIsAss = newlyAss
                applySubtitleStyle(currentConfig.subtitleStyle)
            }
        }
    }

    override fun setMaxVideoBitrate(bps: Int?) = runOnPlayerThread {
        val selector = trackSelector ?: return@runOnPlayerThread
        val params = selector.buildUponParameters()
        if (bps != null) {
            params.setMaxVideoBitrate(bps)
        } else {
            params.setMaxVideoBitrate(Int.MAX_VALUE)
        }
        selector.setParameters(params)
    }

    override fun createSurfaceView(context: Context): View {
        // Idempotent teardown. A second call (e.g. recomposition after a
        // surface recycle) used to leak the previous PlayerView — it kept the
        // (possibly released) ExoPlayer and its layout listener alive. Detach
        // both before constructing the replacement.
        playerView?.let { old ->
            old.player = null
            frameSizeListener?.let { old.removeOnLayoutChangeListener(it) }
        }
        frameSizeListener = null
        subtitleViewSizeListener?.let { managedSubtitleView?.removeOnLayoutChangeListener(it) }
        subtitleViewSizeListener = null
        detachContentFrameLayoutListener()
        (managedSubtitleView?.parent as? ViewGroup)?.removeView(managedSubtitleView)
        managedSubtitleView = null
        (assOverlayView?.parent as? ViewGroup)?.removeView(assOverlayView)
        assOverlayView = null

        val pv = PlayerView(context).apply {
            this.player = this@ExoPlayerEngine.player
            useController = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            // Keep PlayerView's built-in SubtitleView hidden: it receives raw
            // unstacked cues directly from PlayerView.ComponentListener, while
            // managedSubtitleView renders collision-resolved cues.
            subtitleView?.visibility = View.GONE
        }
        pv.post { reparentSubtitleViews(pv) }
        // Re-parent the subtitle views into the (re-laid-out) target after every
        // layout pass. By default that target is the AspectRatioFrameLayout
        // content frame: in portrait the PlayerView letterboxes the video into
        // it, and the SubtitleView must live inside that frame (not the
        // full-screen PlayerView) so captions sit at the bottom of the *video*,
        // and setBottomPaddingFraction / fractional text sizes compute against
        // the video height. When an [externalSubtitleHost] is attached it
        // replaces the content frame so captions pin to the screen under zoom.
        //
        // Layout passes fire frequently during playback (controls show/hide,
        // seekbar interaction, immersive transitions, video-size callbacks);
        // only reparent on genuine geometry changes to suppress no-op work.
        lastFrameW = -1
        lastFrameH = -1
        val layoutListener = android.view.View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val w = right - left
            val h = bottom - top
            if (w == lastFrameW && h == lastFrameH) return@OnLayoutChangeListener
            lastFrameW = w
            lastFrameH = h
            pv.post {
                reparentSubtitleViews(pv)
                // ASS coordinates are absolute to the video frame; with an
                // external host the overlay is sized to the content-frame
                // rect (see reparentSubtitleViews), so re-running the pin
                // above already tracks letterbox changes — force a
                // re-layout to be safe.
                assOverlayView?.requestLayout()
            }
        }
        frameSizeListener = layoutListener
        pv.addOnLayoutChangeListener(layoutListener)
        playerView = pv

        ensureSubtitleViews(pv)
        return pv
    }

    /**
     * Ensures [managedSubtitleView] and (for ASS sessions) [assOverlayView] exist
     * for [pv], are parented into their targets, and carry the current style.
     * Shared by [createSurfaceView] and [load]'s preserved-view rebuild path.
     */
    private fun ensureSubtitleViews(pv: PlayerView) {
        pv.subtitleView?.visibility = View.GONE
        if (managedSubtitleView == null) {
            var lastSubW = -1
            var lastSubH = -1
            val subView = SubtitleView(pv.context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            val sizeListener = android.view.View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                val w = right - left
                val h = bottom - top
                if (w == lastSubW && h == lastSubH) return@OnLayoutChangeListener
                lastSubW = w
                lastSubH = h
                subView.post { publishResolvedCuesToView() }
            }
            subView.addOnLayoutChangeListener(sizeListener)
            subtitleViewSizeListener = sizeListener
            managedSubtitleView = subView
        }

        // libass overlay: only created for ASS-enabled sessions. Inserted into
        // the content frame alongside the native SubtitleView so ASS coordinates
        // map to the letterboxed video rectangle, not the full screen.
        if (assEnabledForSession && assHandler != null && assOverlayView == null) {
            val handler = assHandler!!
            val assView = AssSubtitleView(pv.context, handler).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                // Hidden until an ASS track is selected (see applySubtitleStyle /
                // selectTrack toggle). Non-ASS tracks keep using the native SubtitleView.
                visibility = if (activeTrackIsAss) View.VISIBLE else View.GONE
            }
            assOverlayView = assView
        }

        reparentSubtitleViews(pv)
        pv.post { reparentSubtitleViews(pv) }
        applySubtitleStyle(currentConfig.subtitleStyle)
    }

    private fun cancelSeekRestoreExpiry() {
        seekRestoreExpiryRunnable?.let { mainHandler.removeCallbacks(it) }
        seekRestoreExpiryRunnable = null
    }

    private fun resetSeekRestoreState() {
        cancelSeekRestoreExpiry()
        awaitingPostSeekEmptyClear = false
        lastSeekWasBackward = false
        needsPostSeekWindowRecheck = false
        showingSeekRestoredCues = false
        lastSeekDiscontinuityPositionMs = null
    }

    private fun activeTextTrackKey(p: Player): CueTrackKey? {
        activeTrackKeyOverrideForTesting?.invoke()?.let { return it }
        val groups = p.currentTracks.groups
        for (i in groups.indices) {
            val group = groups[i]
            if (group.type != C.TRACK_TYPE_TEXT) continue
            val selected = (0 until group.length).any { group.isTrackSelected(it) }
            if (!selected) continue
            val format = group.getTrackFormat(0)
            return CueTrackKey(
                id = format.id?.takeIf { it.isNotBlank() },
                mimeType = (format.codecs ?: format.sampleMimeType)?.takeIf { it.isNotBlank() },
                language = format.language?.takeIf { it.isNotBlank() },
                label = format.label?.takeIf { it.isNotBlank() },
            )
        }
        return null
    }

    private fun scheduleSeekRestoreExpiry(earliestEndTimeUs: Long, currentPositionUs: Long) {
        cancelSeekRestoreExpiry()
        val p = player ?: return
        if (!p.isPlaying) return
        val speed = p.playbackParameters.speed.coerceAtLeast(0.1f)
        val remainingMediaMs = ((earliestEndTimeUs - currentPositionUs) / 1000L).coerceAtLeast(0L)
        val delayMs = (remainingMediaMs / speed).toLong().coerceAtLeast(16L)
        val runnable = Runnable {
            seekRestoreExpiryRunnable = null
            refreshSeekRestoredCuesFromCache()
        }
        seekRestoreExpiryRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun refreshSeekRestoredCuesFromCache(overridePositionMs: Long? = null) {
        val p = player ?: return
        if (subtitleTrackAutoDisabled) {
            resetSeekRestoreState()
            return
        }
        if (assEnabledForSession && activeTrackIsAss) {
            // ASS rendering bypasses the cue cache (libass draws the overlay),
            // but a paused seek still has to move libass's clock: the clock
            // pump may tick only once for the seek's single frame, and
            // AssHandler fires its redraw callback on just every Nth
            // setVideoTime call (its frame-index throttle) — the tick is
            // usually gated and the overlay keeps showing the pre-seek cue
            // (verified on device: backward paused seeks left the stale cue
            // or blank). Force the time with a guaranteed callback landing
            // and invalidate the overlay so it redraws at the seek target.
            //
            // Known remaining limitation (ass-media segment feeding): a
            // dialogue whose sample lies BEFORE the seek/resume cluster is
            // never delivered by the extractor, so libass never receives it
            // and no redraw can show it (e.g. resume mid-cue with the cue
            // start behind the load cluster). Fixing that needs ahead-demux
            // of the embedded subtitle track — tracked as a follow-up, not
            // attempted here; every dialogue that WAS delivered (played
            // across, or in the seek cluster's preroll range) renders.
            val targetUs = ((overridePositionMs ?: p.currentPosition).coerceAtLeast(0L)) * 1000L
            assHandler?.let { forceAssVideoTimeUs(it, targetUs) }
            assOverlayView?.invalidate()
            resetSeekRestoreState()
            return
        }
        val trackKey = activeTextTrackKey(p) ?: return
        val positionUs = ((overridePositionMs ?: p.currentPosition).coerceAtLeast(0L)) * 1000L
        val match = synchronized(cueWindowCacheLock) {
            cueWindowCache.activeAt(trackKey, positionUs)
        }
        val live = rendererLiveCues
        if (match != null) {
            applyCachedCueMatch(match, positionUs)
        } else if (live.isNotEmpty()) {
            // No cache window covers this position while the renderer is still
            // reporting live cues: the renderer is the authority (a recheck at
            // a stale seek target must not blank cues the renderer is drawing).
            resetSeekRestoreState()
            latestRawCues = live
            publishResolvedCuesToView()
        } else if (showingSeekRestoredCues || awaitingPostSeekEmptyClear) {
            showingSeekRestoredCues = false
            cancelSeekRestoreExpiry()
            latestRawCues = emptyList()
            publishResolvedCuesToView()
        }
    }

    private fun applyCachedCueMatch(
        match: ActiveCueWindowMatch<List<Cue>>,
        positionUs: Long,
    ) {
        publishRestoredCues(flattenPayloads(match.payloads))
        scheduleSeekRestoreExpiry(match.nextReevaluationTimeUs, positionUs)
    }

    /**
     * Publishes the seek-restore set: the cache's [activeFromCache] windows
     * plus every renderer-live cue. Membership is decided by the renderer —
     * the cache can only add cues the renderer missed after a seek, never
     * remove one it is drawing ([rendererLiveCues]).
     */
    private fun publishRestoredCues(activeFromCache: List<Cue>) {
        val live = rendererLiveCues
        val merged = if (live.isEmpty()) {
            activeFromCache
        } else {
            activeFromCache + live.filter { incoming ->
                activeFromCache.none { isEquivalentCue(it, incoming) }
            }
        }
        showingSeekRestoredCues = true
        latestRawCues = merged
        publishResolvedCuesToView()
    }

    private fun resolveCueQueryPositionUs(player: Player, cuePresentationTimeUs: Long): Long {
        val playerPosUs = player.currentPosition.coerceAtLeast(0L) * 1000L
        if (cuePresentationTimeUs == C.TIME_UNSET || cuePresentationTimeUs == Long.MIN_VALUE) {
            return playerPosUs
        }
        if (playerPosUs == 0L && cuePresentationTimeUs > 0L) {
            return cuePresentationTimeUs
        }
        return if (kotlin.math.abs(cuePresentationTimeUs - playerPosUs) <= CUE_GROUP_TIME_ALIGNMENT_TOLERANCE_US) {
            maxOf(playerPosUs, cuePresentationTimeUs)
        } else {
            playerPosUs
        }
    }

    private fun flattenPayloads(payloads: List<List<Cue>>): List<Cue> {
        if (payloads.size == 1) return payloads[0]
        val merged = ArrayList<Cue>(payloads.sumOf { it.size })
        for (batch in payloads) {
            for (cue in batch) {
                if (merged.none { isEquivalentCue(it, cue) }) {
                    merged += cue
                }
            }
        }
        return merged
    }

    private fun isEquivalentCue(a: Cue, b: Cue): Boolean =
        a == b || (
            a.text?.toString() == b.text?.toString() &&
                a.bitmap == b.bitmap &&
                a.line == b.line &&
                a.position == b.position
            )

    private fun publishResolvedCuesToView() {
        val sv = managedSubtitleView ?: return
        val raw = latestRawCues
        if (raw.size < 2) {
            sv.setCues(raw)
            return
        }
        val style = currentConfig.subtitleStyle
        val contentW = sv.width - sv.paddingLeft - sv.paddingRight
        val contentH = sv.height - sv.paddingTop - sv.paddingBottom
        val fontSizeSp = if (style.applyCustomStyle) {
            style.fontSize.toFloat()
        } else {
            DEFAULT_SUBTITLE_SIZE_SP
        }
        val typeface = if (style.applyCustomStyle) {
            fontProvider.typefaceFor(style)
        } else {
            android.graphics.Typeface.SANS_SERIF
        }
        val metrics = sv.resources.displayMetrics
        val gapPx = (SUBTITLE_STACK_GAP_DP * metrics.density).toInt()
        val resolved = cueCollisionResolver.resolve(
            cues = raw,
            parentWidth = contentW,
            parentHeight = contentH,
            fontSizeSp = fontSizeSp,
            typeface = typeface,
            bottomPaddingFraction = style.verticalPosition,
            displayMetrics = metrics,
            gapPx = gapPx,
        )
        sv.setCues(resolved)
    }

    /**
     * Parents the native [SubtitleView] and the libass [AssSubtitleView]
     * (when present) into their subtitle target:
     *
     * - **No external host**: both views live in PlayerView's
     *   `exo_content_frame` (the letterboxed video rectangle), MATCH_PARENT —
     *   their layout fractions (bottom padding, fractional text size) compute
     *   against the video height, so in portrait the captions sit on the
     *   video instead of in the bottom black bar.
     * - **External host attached** (the screen-pinned sibling the screen
     *   composes outside the pinch-zoom `graphicsLayer`): both views move
     *   into the host but are sized/positioned to the content frame's exact
     *   rect ([contentFrameRectInHostCoords]) — NOT full-screen MATCH_PARENT.
     *   This is load-bearing for the ASS overlay: ass-media hands libass the
     *   *view's own size* as the frame size (`AssSubtitleCanvasView
     *   .onSizeChanged` → `AssHandler.computeRenderSize(w, h)` →
     *   `AssRender.setFrameSize`), and libass scales PlayResX/PlayResY to
     *   that frame independently per axis, so hosting the overlay full-screen
     *   stretched every glyph whenever the screen aspect differed from the
     *   video (the failure that got ASS excluded from the host entirely,
     *   leaving it to zoom with the video). At the content rect the frame
     *   libass sees is pixel-identical to the unzoomed rendering, for every
     *   view — the native view's fractions likewise resolve against the
     *   video rect exactly as they do at zoom == 1. The host itself never
     *   inherits the zoom transform, so the captions stay put while the
     *   video scales beneath them.
     *
     * Re-run on every PlayerView/content-frame layout pass (see the listeners
     * in [createSurfaceView] / [ensureContentFrameLayoutListener]) so a
     * rotation, resize-mode or video-size change re-pins the rect. Idempotent:
     * a view already in its target with unchanged params is left alone.
     */
    private fun reparentSubtitleViews(pv: PlayerView) {
        // A queued post from a since-replaced/released PlayerView must not
        // re-parent (or re-wire listeners onto) the dead hierarchy.
        if (playerView !== pv) return
        pv.subtitleView?.visibility = View.GONE
        val contentFrame: android.view.ViewGroup =
            pv.findViewById(androidx.media3.ui.R.id.exo_content_frame) ?: return
        ensureContentFrameLayoutListener(pv, contentFrame)
        val host = externalSubtitleHost
        if (host == null) {
            reparentInto(managedSubtitleView, contentFrame)
            reparentInto(assOverlayView, contentFrame)
            return
        }
        val rect = contentFrameRectInHostCoords(pv, contentFrame)
        if (rect == null) {
            // Content frame not laid out yet (zero size, or a detached
            // hierarchy): park both views in the host full-screen for this
            // pass; the layout listeners re-run this once geometry exists.
            reparentInto(managedSubtitleView, host)
            reparentInto(assOverlayView, host)
            return
        }
        reparentSizedInto(managedSubtitleView, host, rect)
        reparentSizedInto(assOverlayView, host, rect)
    }

    /**
     * The content frame's rect in host coordinates, or null while it has no
     * laid-out geometry.
     *
     * The rect is computed in PlayerView coordinates (layout offsets walked
     * from the content frame up to — but not including — the PlayerView) and
     * used directly as host coordinates: the only host implementation
     * (`NativePinnedSubtitleHost`) is a fillMaxSize sibling of the PlayerView
     * in the same Box, so the two origins coincide. The walk deliberately
     * stops at the PlayerView and never continues to a shared root: Compose's
     * AndroidView interop *repositions the PlayerView's holder* by the
     * zoom-compensating offset while pinched (measured on device: holder at
     * (-1604,-771) at 2.4×), so any origin delta derived from ancestors above
     * the PlayerView changes with zoom — feeding it into the margins moved
     * the pinned ASS view off-screen whenever a layout pass ran mid-pinch.
     * Within-PlayerView offsets are zoom-invariant, so a re-pin at any zoom
     * reproduces the identical rect.
     */
    private fun contentFrameRectInHostCoords(
        pv: PlayerView,
        contentFrame: android.view.View,
    ): android.graphics.Rect? {
        val w = contentFrame.width
        val h = contentFrame.height
        if (w <= 0 || h <= 0) return null
        var left = 0
        var top = 0
        var node: android.view.View? = contentFrame
        while (node != null && node !== pv) {
            left += node.left
            top += node.top
            node = node.parent as? android.view.View
        }
        if (node !== pv) return null
        return android.graphics.Rect(left, top, left + w, top + h)
    }

    /**
     * Keeps a layout listener on the content frame so letterbox-rect changes
     * that do NOT resize the PlayerView (video size / aspect-ratio / resize
     * mode changes) still re-pin the subtitle views to the new rect.
     */
    private fun ensureContentFrameLayoutListener(pv: PlayerView, contentFrame: android.view.View) {
        if (subtitleContentFrame === contentFrame && contentFrameLayoutListener != null) return
        detachContentFrameLayoutListener()
        val listener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            pv.post { reparentSubtitleViews(pv) }
        }
        contentFrameLayoutListener = listener
        subtitleContentFrame = contentFrame
        contentFrame.addOnLayoutChangeListener(listener)
    }

    private fun detachContentFrameLayoutListener() {
        contentFrameLayoutListener?.let { subtitleContentFrame?.removeOnLayoutChangeListener(it) }
        contentFrameLayoutListener = null
        subtitleContentFrame = null
    }

    /**
     * Moves [view] into [target] MATCH_PARENT if it isn't already sized so;
     * no-op otherwise. The view is added WITHOUT explicit params so the target
     * generates its own params type (the same host-generic discipline as
     * [reparentSizedInto] — never a foreign `FrameLayout.LayoutParams`), then
     * MATCH_PARENT is applied to whatever params were generated.
     */
    private fun reparentInto(view: android.view.View?, target: android.view.ViewGroup) {
        val view = view ?: return
        val currentParent = view.parent as? android.view.ViewGroup
        if (currentParent !== target) {
            currentParent?.removeView(view)
            // Append (not index 0): in the content-frame target the video surface is
            // the first child, so a 0-index insert would render captions behind it.
            // For the screen-pinned host the host has no other children, so the index
            // is irrelevant.
            target.addView(view)
        }
        val lp = view.layoutParams ?: return
        if (lp.width != android.view.ViewGroup.LayoutParams.MATCH_PARENT ||
            lp.height != android.view.ViewGroup.LayoutParams.MATCH_PARENT
        ) {
            lp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
            view.layoutParams = lp
        }
    }

    /**
     * Moves [view] into [host] sized to [rect] (the content frame's rect), or
     * re-sizes it in place when the rect changed under an already-parented
     * view.
     *
     * Host-agnostic by construction: the view is added WITHOUT explicit params
     * so the host generates its own layout-params type (never a foreign
     * `FrameLayout.LayoutParams` handed to a non-FrameLayout parent, whose
     * `onLayout` would cast and fail). Positioning then uses whatever the
     * generated params support — left/top margins on any
     * [android.view.ViewGroup.MarginLayoutParams] host (the screen's
     * FrameLayout host included), plus gravity on FrameLayout params. A host
     * whose params carry neither still gets the exact size; only the offset
     * is unavailable there (see the `setExternalSubtitleHost` contract).
     *
     * Gravity is physical ([android.view.Gravity.LEFT]), matching the
     * physical [rect] and margins: `Gravity.START` would resolve to the
     * right edge under an RTL layout direction and anchor the view by its
     * (zero) right margin instead.
     */
    private fun reparentSizedInto(
        view: android.view.View?,
        host: android.view.ViewGroup,
        rect: android.graphics.Rect,
    ) {
        val view = view ?: return
        val currentParent = view.parent as? android.view.ViewGroup
        if (currentParent !== host) {
            currentParent?.removeView(view)
            host.addView(view)
        }
        // addView above always generates params, so this is non-null in
        // practice; if a host somehow leaves it unset, the next layout pass
        // re-runs this pin and retries.
        val lp = view.layoutParams ?: return
        val marginLp = lp as? android.view.ViewGroup.MarginLayoutParams
        val frameLp = lp as? android.widget.FrameLayout.LayoutParams
        val gravity = android.view.Gravity.TOP or android.view.Gravity.LEFT
        val marginsStale = marginLp != null &&
            (marginLp.leftMargin != rect.left || marginLp.topMargin != rect.top)
        val gravityStale = frameLp != null && frameLp.gravity != gravity
        if (lp.width != rect.width() || lp.height != rect.height() ||
            marginsStale || gravityStale
        ) {
            lp.width = rect.width()
            lp.height = rect.height()
            if (marginLp != null) {
                marginLp.leftMargin = rect.left
                marginLp.topMargin = rect.top
            }
            frameLp?.gravity = gravity
            view.layoutParams = lp
        }
    }

    override fun setExternalSubtitleHost(host: android.view.ViewGroup?) {
        externalSubtitleHost = host
        // Re-parent into the new target (or back into the content frame when
        // host == null so the views don't orphan if PlayerView outlives it).
        // Called on the main thread by the screen's AndroidView factory/onRelease.
        playerView?.let { pv -> pv.post { reparentSubtitleViews(pv) } }
    }

    override fun applySubtitleStyle(style: SubtitleStyle) = runOnPlayerThread {
        val pv = playerView ?: return@runOnPlayerThread
        // Bitmap-subtitle (PGS/VobSub) scale mode (issue #29): the Exo side is
        // FIT-ONLY. Media3 1.11.1's SubtitleView draws Cue.bitmap planes at
        // intrinsic size inside its package-private CanvasSubtitleOutput /
        // SubtitlePainter, and its public surface (text size + style only)
        // exposes no scaling hook — honoring STRETCH/COVER here would mean
        // forking Media3 internals, which JellyPlay deliberately does not do.
        // The pref still folds into ExoPlayerEngineConfig.bitmapSubtitleScaleMode
        // (see the field's KDoc) so the seam is symmetric with mpv — which
        // fully honors the mode via `sub-scale-with-window` — and a future
        // Media3 hook can consume it without another fold change. Nothing to
        // read at this site: FIT is Media3's own behavior, so the correct
        // implementation is the absence of any scaling write.
        val bgAlpha = (style.backgroundOpacity * 255).toInt()
        val bgColorWithAlpha = (bgAlpha shl 24) or
            (com.raulshma.jellyplay.feature.player.video.subtitle.SubtitleColorResolver.resolveBackgroundColor(style) and 0x00FFFFFF)
        pv.subtitleView?.visibility = View.GONE
        managedSubtitleView?.let { sv ->
            if (style.applyCustomStyle) {
                sv.setApplyEmbeddedStyles(false)
                sv.setStyle(
                    CaptionStyleCompat(
                        com.raulshma.jellyplay.feature.player.video.subtitle.SubtitleColorResolver.resolveTextColor(style),
                        bgColorWithAlpha,
                        Color.TRANSPARENT,
                        when (style.edgeType) {
                            com.raulshma.jellyplay.core.model.SubtitleEdgeType.OUTLINE -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            com.raulshma.jellyplay.core.model.SubtitleEdgeType.DROP_SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                            com.raulshma.jellyplay.core.model.SubtitleEdgeType.RAISED -> CaptionStyleCompat.EDGE_TYPE_RAISED
                            com.raulshma.jellyplay.core.model.SubtitleEdgeType.DEPRESSED -> CaptionStyleCompat.EDGE_TYPE_DEPRESSED
                            else -> CaptionStyleCompat.EDGE_TYPE_NONE
                        },
                        com.raulshma.jellyplay.feature.player.video.subtitle.SubtitleColorResolver.resolveEdgeColor(style),
                        fontProvider.typefaceFor(style),
                    )
                )
                sv.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, style.fontSize.toFloat())
            } else {
                // Keep embedded colors/positioning but force a stable font size.
                sv.setApplyEmbeddedStyles(true)
                // Without this, cues that carry an embedded font size make Media3
                // size text as a fraction of the (full-screen) SubtitleView height.
                // On rotation to portrait that height grows dramatically and the
                // captions become huge, while mpv (libass, sizes against the video
                // frame) stays correct.
                sv.setApplyEmbeddedFontSizes(false)
                // ExoPlayer's default branch uses the engine's documented divergence
                // from the shared table (SubtitleRenderDefaults.EXOPLAYER_OVERRIDE):
                // 18sp + DROP_SHADOW rather than the 24sp + OUTLINE other engines use.
                // The divergence is a conscious Media3-specific choice (see the
                // override's KDoc), not silent drift.
                sv.setStyle(
                    CaptionStyleCompat(
                        Color.WHITE,
                        Color.TRANSPARENT,
                        Color.TRANSPARENT,
                        when (SubtitleRenderDefaults.EXOPLAYER_OVERRIDE.edgeType) {
                            SubtitleEdgeType.DROP_SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                            SubtitleEdgeType.OUTLINE -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            else -> CaptionStyleCompat.EDGE_TYPE_NONE
                        },
                        Color.BLACK,
                        android.graphics.Typeface.SANS_SERIF
                    )
                )
                sv.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, DEFAULT_SUBTITLE_SIZE_SP)
            }
            sv.setBottomPaddingFraction(style.verticalPosition)
            // Track-type visibility toggle: when the active subtitle track is
            // ASS, libass owns rendering via [assOverlayView] and the native
            // SubtitleView must be hidden (and vice-versa). Non-ASS sessions and
            // sessions without an ASS handler always show the native view.
            sv.setVisibility(if (activeTrackIsAss && assOverlayView != null) View.GONE else View.VISIBLE)
        }
        publishResolvedCuesToView()

        // libass (AssSubtitleView) styling — two mechanisms, per override mode.
        //
        // SCALE / embedded-default: AssRender.setFontScale scales the whole
        // render by style.fontSize / 24 (the same PlayRes-relative ratio mpv's
        // sub-scale uses).
        //
        // FORCE: the user style is baked into the track itself at parse time —
        // AssStyleOverrideParserFactory rewrites the header's `Style: Default`
        // line (colors, borders, bold/italic, installed font, Fontsize scaled
        // by style.fontSize / 24) before AssHandler.createTrack feeds libass.
        // ass-media 0.5.0 binds no style-override JNI (no ass_track_set_style /
        // ass_set_style_overrides), so the header text is the only non-fork
        // seam — which makes FORCE apply-at-load: the track (and header) is
        // built when the subtitle source is parsed, so a style edit mid-playback
        // takes effect on the NEXT track load (media item change / engine
        // rebuild), not live like mpv's --ass-override=force. In FORCE mode the
        // render-level scale must be neutral (the rewritten header already
        // carries style.fontSize; a stale SCALE-mode scale on a reused handler
        // would double-scale), hence the 1f reset.
        // The render is created lazily on the first frame (createRenderIfNeeded),
        // so it may be null here until playback starts — guard accordingly.
        // Non-ASS tracks use the native SubtitleView path sized above.
        if (activeTrackIsAss && assEnabledForSession) {
            runCatching {
                val render = assHandler?.render
                if (AssStyleHeaderRewriter.isForceOverride(style)) {
                    render?.setFontScale(1f)
                } else {
                    render?.setFontScale(style.fontSize / 24f)
                }
            }.onFailure { e ->
                Log.w(TAG, "setFontScale on AssRender failed", e)
            }
        }
        // The overlay renders ASS; its visibility is driven by [activeTrackIsAss]
        // (set by selectTrack and by onTracksChanged's selection observation),
        // mirrored by the native SubtitleView toggling above so exactly one of
        // the two is shown.
        assOverlayView?.setVisibility(if (activeTrackIsAss) View.VISIBLE else View.GONE)
        if (activeTrackIsAss && assEnabledForSession) {
            // Becoming visible (track/style flip) while paused has the same
            // one-tick redraw-gating hazard as a paused seek: force libass's
            // clock to the current position with a guaranteed callback so
            // the newly-shown overlay draws the frame for *now*, not a stale
            // texture from before the flip.
            val targetUs = player?.currentPosition?.coerceAtLeast(0L)?.times(1000L)
            if (targetUs != null) {
                assHandler?.let { forceAssVideoTimeUs(it, targetUs) }
                assOverlayView?.invalidate()
            }
        }
    }

    override fun setAspectRatio(ratio: AspectRatio) {
        val plan = AspectRatioMapping.exoPlan(ratio)
        // Map the policy's neutral selector to the media3 constants here, inside
        // the only adapter that uses media3's AspectRatioFrameLayout, so no
        // media3 constant crosses the engine seam.
        val resizeMode = when (plan.resizeMode) {
            AspectRatioMapping.ResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            AspectRatioMapping.ResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            AspectRatioMapping.ResizeMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            AspectRatioMapping.ResizeMode.FIXED_WIDTH -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
        }
        playerView?.setResizeMode(resizeMode)
        // PlayerView delegates resize-mode changes to its content frame; the
        // forced aspect ratio has to be set on that same frame. There is no
        // public accessor for it in media3 1.11 (and the PlayerView itself is
        // never an AspectRatioFrameLayout), so resolve the frame view directly
        // — same lookup [reparentSubtitleViews] uses.
        playerView
            ?.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
            ?.setAspectRatio(plan.aspectValue)
    }

    override val currentPositionMs: Long get() = player?.currentPosition ?: 0L
    override val durationMs: Long
        get() {
            // Prefer the ExoPlayer-resolved duration when available; fall back
            // to the server-reported runTimeTicks (see resolveDurationMs).
            // Mirrors [MpvPlayerEngine.durationMs] via the shared ladder.
            val engine = player?.duration ?: C.TIME_UNSET
            return resolveDurationMs(engine, serverDurationMs)
        }
    override val playbackSpeed: Float get() = player?.playbackParameters?.speed ?: 1f
    override val audioSessionId: Int get() = player?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET

    override val positionFlow: Flow<Long> = positionFlowWithTicker(
        isReady = { player != null },
        isCurrentlyPlaying = { player?.isPlaying == true },
        extraPositions = positionDiscontinuitySignals,
    ) {
        val p = player ?: return@positionFlowWithTicker
        val pos = p.currentPosition
        val buffered = p.bufferedPosition.coerceAtLeast(0L)
        if (buffered != _bufferedPositionMs.value) {
            _bufferedPositionMs.value = buffered
        }
        // conservative single range [position, buffered] v1 —
        // DefaultLoadControl's back-buffer extent is not exposed
        // per-range, so the contiguous ahead-window is the honest
        // band. Normalizes + dedups into the shared flow.
        //
        // Only the band's start creeps tick-to-tick (the buffered end
        // moves on buffer events), so re-derive and publish only when
        // the end point moved or the start jumped >= 500 ms in either
        // direction; otherwise the previous publication stands. The
        // consumers (seek bar band shading, stats ranges readout)
        // tolerate sub-half-second start staleness, and the gate keeps
        // the ticker off a fresh List<LongRange> allocation per tick.
        // The empty-band steady state (buffered <= position) stays
        // allocation-free: contiguous() returns the shared emptyList.
        val previous = _bufferedRanges.value.singleOrNull()
        if (previous == null ||
            buffered != previous.last ||
            kotlin.math.abs(pos - previous.first) >= BUFFERED_BAND_START_STEP_MS
        ) {
            _bufferedRanges.value = BufferedRanges.contiguous(
                startMs = pos,
                endMs = buffered,
                durationMs = durationMs,
            )
        }
        if (_videoStatsEnabled.value) {
            updateVideoStats()
        }
    }

    // The shared stats change-guard ([StatsPublishGuard], player-contract —
    // the Exo/mpv hand copies unified). No cadence arm: nothing behind this
    // adapter's guard is expensive enough to gate (the counters and format
    // reads are in-memory), so a moved scalar is the only admit path.
    private val statsGuard = StatsPublishGuard(
        fullRereadCadenceMs = null,
        nowMs = android.os.SystemClock::elapsedRealtime,
    )

    private fun updateVideoStats() {
        val p = player ?: return
        val bufferedPos = p.bufferedPosition.coerceAtLeast(0L)
        val bandwidthEstimate = bandwidthMeter.bitrateEstimate

        val counters = videoDecoderCounters
        counters?.ensureUpdated()
        // droppedBufferCount includes input and output drops; droppedToKeyframeCount counts events.
        val dropped = (counters?.droppedBufferCount ?: 0).toLong()
        val rendered = (counters?.renderedOutputBufferCount ?: 0).toLong()

        // The HDR fold is computed BEFORE the dedup guard and compared by its
        // PUBLISHED shape: the observed-SDR downgrade (below) can flip
        // hdrOutputActive while every counter stays frozen, and a guard keyed
        // on the decision's expectation would swallow that flip. The fold is
        // exactly why the guard takes VALUES, not a read source — the folded
        // trio below is what the shared guard compares.
        val hdrDecision = resolveHdrDecision()
        val videoFormat = p.videoFormat
        // The OBSERVED content transfer (the selected track's color metadata —
        // what is actually decoding, not what the server metadata claimed). A
        // clearly-SDR observed format downgrades the decision's passthrough
        // expectation (the classic case: an adaptive transcode rendition that
        // is SDR even though the item's streams said HDR).
        val observedHdr = videoFormat?.let { f ->
            f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION ||
                f.colorInfo?.hdrStaticInfo != null ||
                f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG ||
                f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084
        }
        val hdrOutputActive =
            if (observedHdr == false) false else hdrDecision.hdrOutputExpected
        // Memoized on the probe snapshot's identity - the join is
        // pure churn while the display list is unchanged.
        val displayHdrProbeValue = displayHdrProbe.support.value
        val displayHdrTypes = displayHdrTypesCache
            ?.takeIf { it.first === displayHdrProbeValue }
            ?.second
            ?: displayHdrProbeValue
                ?.let { it.displayHdrTypesSummary() }
                ?.also { displayHdrTypesCache = displayHdrProbeValue to it }
        // The dedup guard over the PUBLISHED-shape values (the folded HDR
        // trio included — see the comment above); [publishStatsIfChanged]
        // stays the final emit funnel.
        if (!statsGuard.admit(
                bufferedPos,
                bandwidthEstimate,
                dropped,
                rendered,
                hdrOutputActive,
                hdrDecision.notice,
                displayHdrTypes,
            )
        ) {
            return
        }

        val audioFormat = p.audioFormat

        val combinedBitrate = (videoFormat?.bitrate ?: 0) + (audioFormat?.bitrate ?: 0)
        val bufferHealthMs = (bufferedPos - p.currentPosition).coerceAtLeast(0L)
        // Approximate buffered bytes from buffer health and the active stream
        // bitrate (bytes = bits/8 * seconds). Falls back to 0 when the formats
        // don't expose a bitrate.
        val bufferSizeBytes = if (combinedBitrate > 0) combinedBitrate * bufferHealthMs / 8000 else 0L

        val newStats = EngineVideoStats(
            videoCodec = videoFormat?.sampleMimeType?.let { codecFromMime(it) },
            videoDecoder = videoDecoderName,
            videoResolution = videoFormat?.let { f ->
                val w = f.width
                val h = f.height
                if (w > 0 && h > 0) "${w}x${h}" else null
            },
            videoFrameRate = videoFormat?.frameRate?.let { if (it > 0f) it else null },
            videoBitrate = videoFormat?.bitrate?.let { if (it > 0) it else null },
            videoColorRange = videoFormat?.colorInfo?.let { ci ->
                when (ci.colorRange) {
                    C.COLOR_RANGE_LIMITED -> "Limited"
                    C.COLOR_RANGE_FULL -> "Full"
                    else -> null
                }
            },
            videoHdrType = videoFormat?.let { f ->
                val ci = f.colorInfo
                // Dolby Vision is identified by codec/MIME, not transfer
                // function — ST2084/PQ is shared by HDR10 and DV, so the prior
                // mapping mislabeled every HDR10 stream as "Dolby Vision".
                when {
                    f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
                    ci?.hdrStaticInfo != null -> "HDR10"
                    ci?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
                    ci?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
                    ci?.colorTransfer == C.COLOR_TRANSFER_SDR -> null
                    else -> null
                }
            },
            videoColorDepth = videoFormat?.colorInfo?.let { ci ->
                val depth = ci.lumaBitdepth
                if (depth > 0 && depth != Format.NO_VALUE) "$depth-bit" else null
            },
            audioCodec = audioFormat?.sampleMimeType?.let { codecFromMime(it) },
            audioSampleRate = audioFormat?.sampleRate?.let { if (it > 0) it else null },
            audioChannels = audioFormat?.channelCount?.let { if (it > 0) it else null },
            audioBitrate = audioFormat?.bitrate?.let { if (it > 0) it else null },
            audioSpatialState = spatialStatsState(),
            audioSpatialSuperseded = spatialSupersededVirtualizer,
            // The HDR output rows — the decision's expectation, downgraded
            // when the observed track's transfer is clearly SDR (see
            // [observedHdr]); the notice rides the decision unchanged.
            hdrOutputActive = hdrOutputActive,
            hdrOutputNotice = hdrDecision.notice,
            displayHdrTypes = displayHdrTypes,
            estimatedBandwidthBps = bandwidthEstimate,
            droppedFrames = dropped,
            totalVideoFrames = rendered,
            bufferedPositionMs = bufferedPos,
            bufferSizeBytes = bufferSizeBytes,
        )

        publishStatsIfChanged(newStats)
    }

    private fun codecFromMime(mime: String): String = when {
        mime.startsWith("video/") -> mime.removePrefix("video/")
        mime.startsWith("audio/") -> mime.removePrefix("audio/")
        else -> mime
    }

    /**
     * The stats-for-nerds spatial state: the effective [SpatialAudioState].
     * Null while the platform reports no spatializer support (pre-API-32
     * devices, devices without the feature) — a row that explains nothing is
     * not shown. The supersession note rides the separate
     * [EngineVideoStats.audioSpatialSuperseded] flag, not this value.
     */
    private fun spatialStatsState(): SpatialAudioState? {
        val evaluation = spatializerHelper.evaluation.value
        if (!evaluation.supported) return null
        return evaluation.state
    }

    private fun applyAudioEffects() {
        // The supersession record tracks two inputs: the spatial evaluation
        // (refreshed in [onSpatialEvaluation]) and the virtualizer claim
        // (refreshed here). Toggling the Virtualizer while spatial stays
        // ACTIVE doesn't re-fire the evaluation — virtualizerEnabled is not
        // an evaluation input — so the stats note would keep the pre-toggle
        // answer without this refresh.
        spatialSupersededVirtualizer = spatialSupersedesVirtualizer(
            spatializerHelper.evaluation.value.state,
            currentConfig.audioEffects.virtualizerEnabled,
        )
        audioEffectChain.apply(
            audioSessionId,
            currentConfig.audioEffects,
            currentNormalizationGain,
            spatialAudioActive = spatialNeutralizationActive,
        )
    }

    private fun releaseAudioEffects() {
        audioEffectChain.release()
    }

    /**
     * Pushes the current session inputs into the [SpatializerHelper] and
     * re-evaluates the effective spatial state. Cheap: the platform
     * canBeSpatialized query is memoized per playing format. Called on every
     * path that can move an input — load (format/config), config change,
     * audio-session change (track switch) and tracks change (audio format).
     */
    private fun updateSpatialState() {
        val format = player?.audioFormat
        // The reconfigure transient: replacing the media item momentarily
        // clears the track selection, and a null-format evaluation would
        // report UNAVAILABLE — flipping the neutralization off and cascading
        // into another rebuild. Hold the last evaluation until the rebuilt
        // period reports a format (cleared in onTracksChanged above).
        if (audioPipelineReconfiguring && format == null) return
        spatializerHelper.update(
            format = format,
            inputs = SpatialAudioInputs(
                userEnabled = currentConfig.audioEffects.spatialAudioEnabled,
                onlyHeadphones = currentConfig.audioEffects.spatialAudioOnlyHeadphones,
                // The same composed posture the track selector runs (the
                // plain offload pref OR the passthrough gate) — an offloaded
                // (or bitstreamed) session disqualifies spatialization.
                offloadActive = ExoPassthroughOffload.offloadMode(
                    passthroughRequested = currentConfig.audioPassthrough,
                    passthroughCodecs = currentConfig.audioPassthroughCodecs,
                    activeAudioMime = format?.sampleMimeType,
                    configuredMode = currentExoConfig.audioOffloadMode,
                ) != androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED,
            ),
        )
    }

    /**
     * The [SpatializerHelper] evaluation callback (main handler thread).
     *
     * The spatial state's effect on the engine is binary — while EFFECTIVE
     * (ACTIVE) the in-sink downmix/cap + virtualizer are held off; when it
     * stops being effective the configured values return. A flip changes what
     * [DefaultAudioSink] must configure, so it re-runs the audio pipeline
     * ([reconfigureAudioPipeline], the same lever the channel-mix knobs use).
     * The supersession record (spatial winning over a concurrently-enabled
     * virtualizer) is refreshed on every evaluation for the stats surface.
     */
    private fun onSpatialEvaluation(evaluation: SpatialAudioEvaluation) {
        val neutralize = evaluation.state == SpatialAudioState.ACTIVE
        spatialSupersededVirtualizer = spatialSupersedesVirtualizer(
            evaluation.state,
            currentConfig.audioEffects.virtualizerEnabled,
        )
        if (neutralize != spatialNeutralizationActive) {
            spatialNeutralizationActive = neutralize
            // Re-apply so the chain writes the overridden (or restored)
            // processor state, then rebuild the media period so the sink
            // reconfigures with the new channel layout.
            applyAudioEffects()
            reconfigureAudioPipeline()
        }
    }

    /**
     * Recreates the active media period without releasing the player so
     * [DefaultAudioSink] re-runs AudioProcessor.configure(). This is required
     * when an effect changes processor activation or channel count (for
     * example, enabling 5.1 -> stereo downmix); merely mutating the processor
     * instance cannot alter Media3's already-configured pipeline.
     */
    private fun reconfigureAudioPipeline() {
        val exo = player ?: return
        val mediaItem = currentMediaItem ?: return
        audioPipelineReconfiguring = true
        withPreservedPlayback { snap ->
            exo.setMediaItem(mediaItem, snap.positionMs)
            exo.prepare()
        }
    }

    /**
     * Maps the cues in [cueGroup] to [TimedCue]s and folds them into the
     * accumulated list via [mergeAccumulatedCues]. ExoPlayer surfaces only the
     * *currently displayed* cue(s) per callback, so the preview is built
     * incrementally as subs play — it covers the played range only (no
     * ahead-lookahead for forward offsets).
     */
    private fun accumulateCues(cueGroup: CueGroup) {
        // Malformed-text-track guard: a single onCues batch carrying an
        // implausibly large number of simultaneous cues is the signature of a
        // broken SRT/VTT (e.g. timestamp/index lines parsed as simultaneous
        // cues). Media3 would hand all of them to SubtitleView, which lays
        // them out every frame — the "subtitle wall" that freezes the UI and
        // crashes the app. Disable the text track at source and notify.
        if (isPathologicalCueBatch(cueGroup.cues.size)) {
            disableTextTrackForMalformedCues()
            return
        }
        // Once disabled, ignore further callbacks until the user selects a
        // different subtitle track (onTracksChanged clears the latch).
        if (subtitleTrackAutoDisabled) return
        val posUs = cueGroup.presentationTimeUs
        val mapped = cueGroup.cues.mapNotNull { cue: Cue ->
            val text = cue.text
            if (text.isNullOrBlank()) null else TimedCue(posUs, Long.MAX_VALUE, text)
        }
        if (mapped.isEmpty()) return
        _currentCues.value = mergeAccumulatedCues(_currentCues.value, mapped)
    }

    /**
     * Disables the text renderer (mirroring the `selectTrack(SUBTITLE, -1)`
     * disable path), clears the accumulated cue list, latches the auto-disable
     * guard, and emits a [SubtitleEvent.MalformedTrackDisabled] so the UI can
     * tell the user subs were turned off. Called from [accumulateCues] when a
     * pathological cue batch is detected. Runs on the player thread (onCues).
     */
    private fun disableTextTrackForMalformedCues() {
        val selector = trackSelector ?: return
        Log.w(TAG, "Disabling subtitle track: malformed cue batch detected (${">"}$MAX_INCOMING_CUES_PER_BATCH simultaneous cues)")
        subtitleTrackAutoDisabled = true
        _currentCues.value = emptyList()
        rendererLiveCues = emptyList()
        latestRawCues = emptyList()
        managedSubtitleView?.setCues(emptyList())
        try {
            val params = selector.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            selector.setParameters(params)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to disable malformed subtitle track", e)
        }
        _subtitleEvents.tryEmit(SubtitleEvent.MalformedTrackDisabled)
    }

    /** Everything [onTracksChanged] needs from one pass over the track graph. */
    private data class TrackSnapshot(
        val tracks: List<MediaTrack>,
        val selectedTextIsAss: Boolean,
        val selectedTextTrackId: String?,
    )

    /**
     * Single order-preserving pass over `currentTracks` producing the
     * publishable [MediaTrack] list (audio groups first, then subtitle groups,
     * each in group order — the indexing [selectTrack] resolves by), whether
     * the *selected* text track is ASS/SSA (the [selectedTextTrackIsAss]
     * predicate via [isAssFormat]), and the id of the currently *selected*
     * text track group (raw `Format.id` when non-blank, else the synthetic
     * group-hash id) used to detect a subtitle track switch.
     */
    private fun buildTracks(): TrackSnapshot {
        val p = player ?: return TrackSnapshot(emptyList(), false, null)
        val tracks = p.currentTracks
        val audio = mutableListOf<MediaTrack>()
        val subtitles = mutableListOf<MediaTrack>()
        var selectedTextTrackId: String? = null
        // Known side-loaded configuration ids — the stable-id recovery in
        // [resolveStableSideloadedTrackId] only strips a merge prefix when
        // the suffix matches one of THESE, so container-demuxed formats
        // (whose ids happen to share the "{n}:{m}" shape) pass through.
        val configIds = currentSubtitleConfigs.mapNotNull { it.id }.toSet()
        for (i in tracks.groups.indices) {
            val group = tracks.groups[i]
            val trackType: TrackType
            val target: MutableList<MediaTrack>
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    trackType = TrackType.AUDIO
                    target = audio
                }
                C.TRACK_TYPE_TEXT -> {
                    trackType = TrackType.SUBTITLE
                    target = subtitles
                }
                else -> continue
            }
            val isSelected = (0 until group.length).any { group.isTrackSelected(it) }
            val format = group.getTrackFormat(0)
            if (trackType == TrackType.SUBTITLE && isSelected) {
                if (selectedTextTrackId == null) {
                    selectedTextTrackId = format.id?.takeIf { it.isNotBlank() }
                        ?: "SUBTITLE_${group.mediaTrackGroup.hashCode()}"
                }
            }
            val selFlags = format.selectionFlags
            val info = TrackLabelInfo(
                title = format.label,
                language = format.language,
                codec = format.sampleMimeType,
                channels = if (trackType == TrackType.AUDIO) format.channelCount else null,
                // Forced/default are selection flags in Media3 (not role flags).
                isForced = selFlags and C.SELECTION_FLAG_FORCED != 0,
                isDefault = selFlags and C.SELECTION_FLAG_DEFAULT != 0,
                // SDH/closed-caption tracks carry ROLE_FLAG_CAPTION.
                isHearingImpaired = format.roleFlags and C.ROLE_FLAG_CAPTION != 0,
            )
            target.add(
                MediaTrack(
                    // For side-loaded subtitles prefer the stable
                    // SubtitleSource.id over the synthetic group index — the
                    // subtitle-sync preview and the track-selection ladder
                    // resolve side-loaded sources by that id. See
                    // [resolveStableSideloadedTrackId] for why this is NOT
                    // simply `format.id`.
                    id = resolveStableSideloadedTrackId(format.id, configIds)
                        ?: "${trackType.name}_${target.size}",
                    index = target.size,
                    label = TrackLabelFormatter.primary(info),
                    language = format.language,
                    isSelected = isSelected,
                    type = trackType,
                    badges = TrackLabelFormatter.badges(info),
                )
            )
        }
        // ASS-ness of the selected text track is resolved through the same
        // [selectedTextTrackIsAss] predicate the tests cover, so the snapshot
        // and the standalone decision cannot drift.
        return TrackSnapshot(audio + subtitles, selectedTextTrackIsAss(tracks), selectedTextTrackId)
    }

    override fun addExternalSubtitle(source: SubtitleSource) = runOnPlayerThread {
        val exo = player ?: return@runOnPlayerThread
        val item = currentMediaItem ?: return@runOnPlayerThread
        val mimeType = source.mimeType
            ?: SubtitleFormatCatalog.mapCodecToMime(source.codec ?: source.label)
            ?: run {
                // A silent drop here used to strand the subtitle-download flow:
                // the row flipped to "Use" but no track ever surfaced, so the
                // activation could never resolve it. Log loudly instead.
                Log.w(TAG, "Dropping external subtitle with unmappable codec: codec=${source.codec}, label=${source.label}")
                return@runOnPlayerThread
            }

        val updatedRequest = lastLoadedRequest?.let { req ->
            req.copy(
                externalSubtitles = req.externalSubtitles + source,
                startPositionMs = currentPositionMs,
            )
        }
        lastLoadedRequest = updatedRequest

        // Side-loading an ASS/SSA subtitle onto a session built without
        // libass requires rebuilding ExoPlayer with AssHandler/AssSubtitleView.
        if ((AssSupport.isAssCodec(source.codec) || mimeType == MimeTypes.TEXT_SSA) &&
            !assEnabledForSession &&
            updatedRequest != null
        ) {
            Log.d("SubtitleUse", "exo side-load ASS requires libass rebuild: id=${source.id}")
            load(updatedRequest)
            return@runOnPlayerThread
        }

        val newSubConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(source.url))
            .setId(source.id)
            .setMimeType(mimeType)
            .setLanguage(source.language)
            .setLabel(source.label)
            .setSelectionFlags(
                (if (source.isDefault) C.SELECTION_FLAG_DEFAULT else 0) or
                (if (source.isForced) C.SELECTION_FLAG_FORCED else 0)
            )
            .build()

        currentSubtitleConfigs.add(newSubConfig)

        val newItem = item.buildUpon()
            .setSubtitleConfigurations(currentSubtitleConfigs.toList())
            .build()
        currentMediaItem = newItem

        Log.d("SubtitleUse", "exo side-load: id=${source.id}, mime=$mimeType, url=${source.url}, configs=${currentSubtitleConfigs.size}")

        withPreservedPlayback { snap ->
            exo.setMediaItem(newItem, snap.positionMs)
            exo.prepare()
        }
    }

}

/**
 * True when the currently *selected* text track is an ASS/SSA one — the signal
 * that libass owns rendering via [io.github.peerless2012.ass.media.AssSubtitleView]
 * and the native SubtitleView must hide.
 *
 * Matches the format BOTH on `sampleMimeType` and `codecs`: Media3 re-labels
 * source-parsed text tracks to `application/x-media3-cues` in `sampleMimeType`
 * and carries the original format mime in `codecs` — for a side-loaded ASS that
 * means `codecs == "text/x-ssa"` while `sampleMimeType` is the cues type
 * (observed on a Jellyfin HLS transcode).
 *
 * Derived from the OBSERVED [androidx.media3.common.Tracks] state, not from the
 * [ExoPlayerEngine.selectTrack] command: `DefaultTrackSelector` auto-selects
 * side-loaded text tracks on its own (preferredTextLanguage match or the
 * stream's default flag) without the command path ever running. Top-level so
 * the decision is unit-testable without an engine instance.
 */
internal fun selectedTextTrackIsAss(tracks: androidx.media3.common.Tracks): Boolean =
    tracks.groups.any { group ->
        group.type == C.TRACK_TYPE_TEXT &&
            (0 until group.length).any { group.isTrackSelected(it) } &&
            isAssFormat(group.getTrackFormat(0))
    }

// [resolveStableSideloadedTrackId] moved to commonMain
// (StableSideloadedTrackId.kt) so the pure string logic stays unit-testable
// from jvmTest; same package, call-sites unchanged.

/**
 * ASS/SSA format predicate shared by the selectTrack visibility toggle and
 * [selectedTextTrackIsAss]. Matches BOTH `sampleMimeType` and `codecs`:
 * Media3 re-labels source-parsed text tracks to
 * `application/x-media3-cues` in `sampleMimeType` and carries the original
 * format mime in `codecs` — checking only one field misses one of the two
 * delivery paths.
 */
internal fun isAssFormat(format: Format): Boolean =
    format.sampleMimeType == MimeTypes.TEXT_SSA || format.codecs == MimeTypes.TEXT_SSA

/**
 * Renderers factory for the libass overlay path: the base renderers plus a
 * no-sample "clock pump" that feeds the playback media time into
 * [AssHandler.videoTime]. This reproduces ass-media's `AssRenderersFactory`
 * with one decisive difference — how the clock is derived.
 *
 * The renderer-position `positionUs` passed to `render()` is NOT the media
 * position: on a Jellyfin HLS/TS transcode it carries a constant +10¹² µs base
 * (observed: `positionUs = 1_000_860_429_000` at an 860 s resume point).
 * ass-media's own `AssRenderer` subtracts exactly 10¹² — correct for that
 * stack, but an undocumented assumption. Querying the player's
 * `currentPosition` instead is not an option either: render() runs on the
 * playback thread and media3 throws "Player is accessed on the wrong thread".
 *
 * The pump therefore ANCHORS at the load's start position (media time, from
 * the PlaybackRequest) and integrates the renderer-position DELTAS — deltas
 * are base-independent by construction, so seeks (either direction), pauses
 * and playback-rate changes all track the media timeline without any
 * assumption about the stream's position base.
 */
@OptIn(androidx.media3.common.util.UnstableApi::class)
internal class AssClockPumpRenderersFactory(
    private val assHandler: AssHandler,
    private val base: RenderersFactory,
    private val startMediaTimeUs: Long,
) : RenderersFactory {
    override fun createRenderers(
        eventHandler: Handler,
        videoRendererEventListener: VideoRendererEventListener,
        audioRendererEventListener: AudioRendererEventListener,
        textRendererOutput: TextOutput,
        metadataRendererOutput: MetadataOutput,
    ): Array<Renderer> =
        base.createRenderers(
            eventHandler,
            videoRendererEventListener,
            audioRendererEventListener,
            textRendererOutput,
            metadataRendererOutput,
        ).let { baseRenderers ->
            baseRenderers.toMutableList().also { it.add(AssClockPumpRenderer(assHandler, startMediaTimeUs)) }.toTypedArray()
        }

    override fun createSecondaryRenderer(
        renderer: Renderer,
        eventHandler: Handler,
        videoRendererEventListener: VideoRendererEventListener,
        audioRendererEventListener: AudioRendererEventListener,
        textRendererOutput: TextOutput,
        metadataRendererOutput: MetadataOutput,
    ): Renderer? =
        base.createSecondaryRenderer(
            renderer,
            eventHandler,
            videoRendererEventListener,
            audioRendererEventListener,
            textRendererOutput,
            metadataRendererOutput,
        )
}

/** Renderer-position delta at/above which the clock pump treats a tick as a seek discontinuity. */
private const val ASS_SEEK_JUMP_THRESHOLD_US = 1_000_000L

/**
 * Sets [AssHandler.videoTime] to [targetUs] GUARANTEEING its redraw callback
 * fires. The handler invokes the callback only when its internal frame index
 * is 0 — every `videoFramePeriod`-th set with a changed value (ass-media
 * 0.5.1 bytecode) — so a single set, e.g. the one clock-pump tick after a
 * paused seek, usually stores the time WITHOUT redrawing and the overlay
 * keeps showing the pre-seek cue (device-verified: backward paused seeks
 * into an already-fed cue window stayed blank/stale). [period] consecutive
 * microsecond-stepped sets cycle the index through every value exactly
 * once, so precisely one lands on 0 and fires the callback at ≈[targetUs]
 * (at most `period` µs off — far below libass's ms event granularity). The
 * final stored time is `targetUs + period - 1` µs, likewise negligible; the
 * next pump tick rewrites the exact integrated time.
 */
private fun forceAssVideoTimeUs(handler: AssHandler, targetUs: Long) {
    val period = handler.videoFramePeriod.coerceAtLeast(1)
    for (step in 0 until period) {
        handler.videoTime = targetUs + step
    }
}

/**
 * Drives [AssHandler.videoTime] with the anchored + integrated media time each
 * render loop; the handler's change-detection + every-Nth-tick throttle then
 * paces the overlay views' renders.
 */
@OptIn(androidx.media3.common.util.UnstableApi::class)
private class AssClockPumpRenderer(
    private val assHandler: AssHandler,
    startMediaTimeUs: Long,
) : NoSampleRenderer() {
    private var mediaTimeUs = startMediaTimeUs
    private var lastRendererUs: Long? = null
    private var loggedFirstTick = false

    override fun getName(): String = "AssClockPumpRenderer"

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        // Deltas of the renderer position equal deltas of the media time for
        // any constant position base — see the factory KDoc. Both directions
        // are integrated so backward seeks track too.
        val previousRendererUs = lastRendererUs
        if (previousRendererUs != null) {
            mediaTimeUs += positionUs - previousRendererUs
        }
        lastRendererUs = positionUs
        val jumped = previousRendererUs == null ||
            kotlin.math.abs(positionUs - previousRendererUs) >= ASS_SEEK_JUMP_THRESHOLD_US
        if (jumped) {
            // First tick / seek discontinuity: the handler's redraw callback
            // is throttled to every Nth set, and a paused seek may tick only
            // once — force a callback landing so the overlay redraws at the
            // new time instead of keeping the pre-seek cue. (The engine
            // forces the same on its seek-discontinuity path, covering
            // seeks whose single-frame render never reaches this pump.)
            forceAssVideoTimeUs(assHandler, mediaTimeUs)
        } else {
            assHandler.videoTime = mediaTimeUs
        }
        if (!loggedFirstTick) {
            // First tick proves the pump renderer was appended and is driving
            // AssHandler.videoTime — if subtitles still don't render after
            // this line, the remaining suspect is glyph rasterization (fonts).
            loggedFirstTick = true
            Log.d(TAG, "ASS clock pump started: mediaTimeUs=$mediaTimeUs")
        }
    }
}

/**
 * Attributes a Media3 playback-state callback to the current request only
 * when the callback's state is terminal, the player still reports that same
 * state, and the current media item was built for [currentRequestEpoch].
 * Stale queued callbacks from a replaced item or earlier request fail at
 * least one guard and return `null`.
 */
internal fun terminalProofEpochForCallback(
    callbackState: Int,
    playerState: Int?,
    itemTag: Any?,
    currentRequestEpoch: Long,
): Long? {
    if (callbackState != Player.STATE_READY && callbackState != Player.STATE_ENDED) return null
    if (playerState != callbackState) return null
    val tagEpoch = itemTag as? Long ?: return null
    return tagEpoch.takeIf { it == currentRequestEpoch }
}

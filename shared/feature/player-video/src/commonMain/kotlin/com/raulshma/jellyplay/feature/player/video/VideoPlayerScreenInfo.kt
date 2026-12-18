package com.raulshma.jellyplay.feature.player.video

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.core.designsystem.theme.AlphaEasing
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.model.DecoderMode
import com.raulshma.jellyplay.core.model.PlaybackMode
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.formatFixed
import com.raulshma.jellyplay.feature.player.video.components.CapsBypassSource
import com.raulshma.jellyplay.feature.player.video.components.CastIndicatorOverlay
import com.raulshma.jellyplay.feature.player.video.components.VideoStatsOverlay
import com.raulshma.jellyplay.feature.player.video.engine.AspectRatio
import com.raulshma.jellyplay.feature.player.video.engine.MediaEngine
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.state.ResumeChipPolicy
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_ab_repeat_badge_a_set
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_ab_repeat_badge_active
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_ab_repeat_badge_cleared
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_ab_repeat_badge_enabled
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_aspect_auto

// ── Section host: status / info tier ─────────────────────────────────────
// Owns the "Stats for Nerds" overlay, the transient badge family (auto
// aspect-ratio, pinch-zoom, A/B repeat — all anchored top-center), the cast
// indicator, and both snackbar hosts (bottom toast host + the top resume
// chip). Moved verbatim from VideoPlayerScreen.kt as a composition-only
// section-host split: declarations are unchanged except `private` →
// `internal` where the root file calls the symbol. See the section-host map
// on VideoPlayerScreen.kt.

/** How long the AutoAspectRatio badge is shown before auto-dismissing. */
private const val ASPECT_BADGE_DURATION_MS = 5_000L

/** How long the zoom badge is shown before auto-dismissing. */
private const val ZOOM_BADGE_DURATION_MS = 2_000L
/** How long A/B repeat confirmation badges (point captured, loop active, cleared) are shown. */
private const val AB_REPEAT_BADGE_DURATION_MS = 3_000L
/** How long A/B repeat step-guidance badges (enable hint, A-set hint) linger — they instruct the next action. */
private const val AB_REPEAT_BADGE_HINT_DURATION_MS = 4_000L

// ── Bottom-control clearances for overlays anchored above the controls ───
/** Snackbar offset above the bottom controls (landscape/TV layout). */
private const val SNACKBAR_BOTTOM_CLEARANCE_DP = 200
/**
 * Resume chip offset below the top bar. The host is additionally offset by
 * `WindowInsets.statusBars` (see the call site), so this covers only the top
 * bar's own height — the 40dp back-button row + 8dp vertical scrim padding
 * (top+bottom) — plus a small gap so the chip clears the title row.
 */
private const val RESUME_CHIP_TOP_CLEARANCE_DP = 60

/**
 * Input bundle for [PlayerStatusOverlayTier] (the
 * [com.raulshma.jellyplay.feature.player.video.components.PlayerEffectsControls]
 * idiom): the 12 values the status tier reads — the stats-overlay render
 * inputs, the engine/cast context, both snackbar hosts, and the aspect/zoom
 * badge feeds — riding one `@Immutable` carrier remembered on exactly these
 * fields at the call wall, so the tier keeps skipping until one flips.
 */
@Immutable
internal data class StatusOverlayInputs(
    val durationMs: Long,
    val playbackSpeed: Float,
    val isPlaying: Boolean,
    val decoderMode: DecoderMode,
    val engine: MediaEngine?,
    val isCastConnected: Boolean,
    val isCastConnecting: Boolean,
    val snackbarHostState: SnackbarHostState,
    val resumeChipHostState: SnackbarHostState,
    val detectedAspectRatio: AspectRatio?,
    val aspectRatio: AspectRatio,
    val videoZoom: Float,
)

/** Stats/badges/snackbar tier: "Stats for Nerds", aspect/AB-repeat/zoom badges, cast indicator, both snackbar hosts. */
@Composable
internal fun BoxScope.PlayerStatusOverlayTier(
    viewModel: VideoPlayerViewModel,
    uiState: VideoPlayerUiState,
    inputs: StatusOverlayInputs,
) {
    if (uiState.uiPrefs.showVideoStats) {
        // The master Level + the effective Exo buffer posture — collected at
        // this leaf like the §5.12 profile mirrors (both are distinct-until-
        // changed pref mirrors, so they do not tick with the stats cadence).
        val performanceLevel by viewModel.performanceLevel.collectAsStateWithLifecycle()
        val exoBufferPosture by viewModel.exoBufferPosture.collectAsStateWithLifecycle()
        VideoStatsOverlay(
            statsFlow = viewModel.videoStats,
            onClose = { viewModel.onEvent(VideoPlayerUiEvent.ToggleVideoStats) },
            currentPositionFlow = viewModel.currentPositionMs,
            // the ranges readout row's source, collected at
            // this leaf like statsFlow.
            bufferedRangesFlow = viewModel.bufferedRanges,
            durationMs = inputs.durationMs,
            playbackSpeed = inputs.playbackSpeed,
            isPlaying = inputs.isPlaying,
            playbackState = when {
                uiState.playbackError != null -> "Error"
                !inputs.isPlaying -> "Paused"
                else -> "Playing"
            },
            playMethod = uiState.media.playMethod,
            isOfflineSource = uiState.media.showDownloadedBadge,
            streamingQuality = uiState.preferredPlayerType.name,
            playerType = uiState.preferredPlayerType.name,
            decoderMode = inputs.decoderMode.displayName,
            transcodeReasons = rememberFormattedTranscodeReasons(uiState.media.transcodeReasons),
            // The §5.12 performance block (issue #186): the uiPrefs mirror
            // (kept fresh by the resolver collector) + the §5.13 bypass fold
            // over session state — forced direct play, the downloaded badge,
            // the current source's live-stream id — and the resolver's
            // sticky detection for the reasons row.
            performanceProfile = uiState.uiPrefs.videoPerformanceProfile,
            detectedPerformanceTier = uiState.uiPrefs.detectedPerformanceTier,
            performanceTuning = uiState.uiPrefs.performanceTuning,
            // The master LEVEL row + the Exo buffer posture (collected here
            // like the profile mirrors — low-frequency pref state, so the
            // tier only recomposes when one flips). The buffer rows gate on
            // the active engine: numbers only when ExoPlayer is bound.
            performanceLevel = performanceLevel,
            exoBuffer = exoBufferPosture.takeIf {
                uiState.preferredPlayerType == PlayerType.EXO_PLAYER
            },
            capsBypassed = buildList {
                if (uiState.uiPrefs.playbackMode == PlaybackMode.FORCE_DIRECT_PLAY) {
                    add(CapsBypassSource.FORCE_DIRECT_PLAY)
                }
                if (uiState.media.showDownloadedBadge) add(CapsBypassSource.DOWNLOAD)
                if (uiState.media.currentMediaSource?.liveStreamId != null) {
                    add(CapsBypassSource.LIVE_TV)
                }
            },
            detectionFlow = viewModel.performanceDetection,
            // Engines expose a real audio session id (ExoPlayer: live
            // session; mpv: generated id; VLC: 0 — capabilities gate the
            // row). Read the collected engine so a swap refreshes it.
            audioSessionId = inputs.engine?.audioSessionId ?: 0,
            // Drop below the CastIndicator when both are visible so
            // they don't stack on the same (60dp, 16dp) anchor.
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = if (inputs.isCastConnected || inputs.isCastConnecting) 92.dp else 60.dp)
                .width(280.dp),
        )
    }

    AutoAspectRatioBadge(
        detectedAspectRatio = inputs.detectedAspectRatio,
        aspectRatio = inputs.aspectRatio,
    )
    // The A/B repeat badge's one-shot event feed rides the status session
    // slice (the GLOSSARY "Session slice" seam — the badge leaf is its only
    // consumer in this tier).
    AbRepeatBadge(events = viewModel.sessionSlices.status.abRepeatEvents)

    ZoomBadge(videoZoom = inputs.videoZoom)

    if (inputs.isCastConnected || inputs.isCastConnecting) {
        CastIndicatorOverlay(
            isConnecting = inputs.isCastConnecting,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 60.dp, start = 16.dp),
        )
    }

    com.raulshma.jellyplay.core.ui.components.JellyPlaySnackbarHost(
        hostState = inputs.snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = SNACKBAR_BOTTOM_CLEARANCE_DP.dp),
    )

    // "Resumed from where you left off" chip — anchored under the top bar.
    com.raulshma.jellyplay.core.ui.components.JellyPlaySnackbarHost(
        hostState = inputs.resumeChipHostState,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = RESUME_CHIP_TOP_CLEARANCE_DP.dp),
    )
}

/**
 * Transient top-center pill badge that fades in when [show] turns true. The
 * show/hide timing is owned by each caller's `LaunchedEffect` (see
 * [AutoAspectRatioBadge] / [ZoomBadge]); this composable only renders the pill.
 * Shared by the Auto-aspect-ratio and zoom badges, which were previously two
 * ~40-line near-identical composables.
 */
@Composable
private fun BoxScope.PlayerBadge(
    show: Boolean,
    text: String,
    topPadding: Dp,
) {
    AnimatedVisibility(
        visible = show,
        enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = topPadding),
    ) {
        Surface(
            shape = ShapeCache.smoothPill,
            color = playerOnScrim().copy(alpha = 0.12f),
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }
    }
}

/**
 * Transient badge shown when the player auto-selects a detected aspect ratio
 * (e.g. cropping letterboxed content to fill the screen). Auto-dismisses after
 * [ASPECT_BADGE_DURATION_MS].
 */
@Composable
private fun BoxScope.AutoAspectRatioBadge(
    detectedAspectRatio: AspectRatio?,
    aspectRatio: AspectRatio,
) {
    var showBadge by remember { mutableStateOf(false) }
    LaunchedEffect(detectedAspectRatio, aspectRatio) {
        if (detectedAspectRatio != null && detectedAspectRatio != AspectRatio.FIT && aspectRatio == AspectRatio.AUTO) {
            showBadge = true
            delay(ASPECT_BADGE_DURATION_MS)
            showBadge = false
        } else {
            showBadge = false
        }
    }

    PlayerBadge(
        show = showBadge,
        text = stringResource(Res.string.player_video_aspect_auto, detectedAspectRatio?.displayName ?: ""),
        topPadding = 60.dp,
    )
}

/**
 * Transient badge shown after a pinch-to-zoom gesture. Surfaces the current zoom level
 * (which is otherwise invisible) and — at the default 1× — hints that double-tapping the
 * centre resets it. Auto-dismisses like [AutoAspectRatioBadge].
 */
@Composable
private fun BoxScope.ZoomBadge(videoZoom: Float) {
    var showBadge by remember { mutableStateOf(false) }
    LaunchedEffect(videoZoom) {
        if (videoZoom != 1f) {
            showBadge = true
            delay(ZOOM_BADGE_DURATION_MS)
            showBadge = false
        } else {
            showBadge = false
        }
    }

    // Format once per distinct zoom value rather than per badge recompose.
    val zoomText = remember(videoZoom) { "${formatFixed(videoZoom.toDouble(), 1)}×" }

    PlayerBadge(
        show = showBadge,
        text = zoomText,
        topPadding = 100.dp,
    )
}

/**
 * Transient badge walking the user through the A/B repeat workflow, driven by
 * the controller's one-shot events: enabling hints at the next step ("seek,
 * then Set A Point"), each captured point confirms with its timestamp, and the
 * completed loop announces its window. Auto-dismisses like
 * [AutoAspectRatioBadge]; step-guidance messages linger a beat longer.
 */
@Composable
private fun BoxScope.AbRepeatBadge(events: SharedFlow<AbRepeatEvent>) {
    var event by remember { mutableStateOf<AbRepeatEvent?>(null) }
    var showBadge by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        events.collect { e ->
            event = e
            showBadge = true
            delay(
                if (e is AbRepeatEvent.Enabled || e is AbRepeatEvent.PointASet) {
                    AB_REPEAT_BADGE_HINT_DURATION_MS
                } else {
                    AB_REPEAT_BADGE_DURATION_MS
                }
            )
            showBadge = false
        }
    }

    val text = when (val e = event) {
        AbRepeatEvent.Enabled -> stringResource(Res.string.player_video_ab_repeat_badge_enabled)
        is AbRepeatEvent.PointASet -> stringResource(
            Res.string.player_video_ab_repeat_badge_a_set,
            formatDuration(e.aMs),
        )
        is AbRepeatEvent.PointBSet -> stringResource(
            Res.string.player_video_ab_repeat_badge_active,
            formatDuration(e.aMs),
            formatDuration(e.bMs),
        )
        AbRepeatEvent.Cleared -> stringResource(Res.string.player_video_ab_repeat_badge_cleared)
        null -> null
    }

    if (text != null) {
        PlayerBadge(
            show = showBadge,
            text = text,
            topPadding = 60.dp,
        )
    }
}

// ── Resume-chip reminder wiring (the cluster the screen root carried) ─────

/**
 * The resume chip's snackbar dance — the wiring half of the cluster
 * `VideoPlayerScreen`'s root carried inline beside its state declarations
 * (hoisted beside the tier that renders the chip's TopCenter host, the
 * [rememberTrickplayFeeds] placement precedent). The reminder collector
 * shows the "Resumed — Restart" chip Indefinite, arms the pref-window
 * auto-dismiss alongside it, and joins the show job — so exactly one chip is
 * ever up and the collection stays serialized. Everything the dance DECIDES
 * (the off arm, the window math, the tap semantics) lives in the state
 * module's [ResumeChipPolicy]; this holder owns only the registration.
 *
 * The gate read arrives as a getter lambda (the trickplay-feeds convention):
 * the collector invokes it per emission, so a pref change applies to the
 * NEXT reminder without restarting this effect. Keyed on the reminder flow —
 * one VM, one collector, exactly the former `LaunchedEffect(viewModel)`.
 */
@Composable
internal fun rememberResumeChipEffect(
    reminder: SharedFlow<Long>,
    resumeChipHostState: SnackbarHostState,
    message: String,
    actionLabel: String,
    resumeChipMs: () -> Long,
    onRestartRequested: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(reminder) {
        reminder.collect {
            // One read per emission — the captured window feeds BOTH the
            // gate and the auto-dismiss job, exactly the former
            // `val chipDisplayMs = uiState.uiPrefs.resumeChipMs`.
            val chipDisplayMs = resumeChipMs()
            // 0 = never show the chip (the pref's documented off arm).
            if (!ResumeChipPolicy.shouldShow(chipDisplayMs)) return@collect
            // SnackbarDuration has no 3s preset (Short ≈ 1.5s), so show it
            // Indefinite and auto-dismiss after the pref's window unless the
            // user taps "Restart" first.
            val snackbarJob = scope.launch {
                val result = resumeChipHostState.showSnackbar(
                    message = message,
                    actionLabel = actionLabel,
                    duration = SnackbarDuration.Indefinite,
                )
                if (ResumeChipPolicy.restartRequested(result == SnackbarResult.ActionPerformed)) {
                    onRestartRequested()
                }
            }
            scope.launch {
                delay(ResumeChipPolicy.autoDismissWindowMs(chipDisplayMs))
                resumeChipHostState.currentSnackbarData?.dismiss()
            }
            snackbarJob.join()
        }
    }
}

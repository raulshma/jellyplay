package com.raulshma.jellyplay.feature.player.video.components

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedVisibility
import com.raulshma.jellyplay.feature.player.video.PlatformBitmap
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.TransportKind
import com.raulshma.jellyplay.core.designsystem.theme.transportShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.model.AudioNormalizationMode
import com.raulshma.jellyplay.core.model.ChannelMixMode
import com.raulshma.jellyplay.core.model.ChapterInfo
import com.raulshma.jellyplay.core.model.ControlLayout
import com.raulshma.jellyplay.core.model.EffectStrength
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.PlayerSeekBarStyle
import com.raulshma.jellyplay.core.model.StreamingQuality
import com.raulshma.jellyplay.core.model.PlaybackMode
import com.raulshma.jellyplay.feature.player.video.PlatformCastButton
import com.raulshma.jellyplay.feature.player.video.session.CastRouteButton
import com.raulshma.jellyplay.feature.player.video.rememberIsPortraitOrientation
import com.raulshma.jellyplay.core.ui.animation.horizontalFadingEdges
import com.raulshma.jellyplay.core.ui.player.PlayerIconButton
import com.raulshma.jellyplay.core.ui.player.playerBottomControlsEnter
import com.raulshma.jellyplay.core.ui.player.playerBottomControlsExit
import com.raulshma.jellyplay.core.ui.player.playerBottomScrim
import com.raulshma.jellyplay.core.ui.player.playerPlayButtonEnter
import com.raulshma.jellyplay.core.ui.player.playerPlayButtonExit
import com.raulshma.jellyplay.core.ui.player.playerTopControlsEnter
import com.raulshma.jellyplay.core.ui.player.playerTopControlsExit
import com.raulshma.jellyplay.core.ui.player.playerTopScrim
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.ifElse
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.ui.tv.tvFocusRestorer
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import com.raulshma.jellyplay.core.ui.components.rememberWallClockTimeString
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_back
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_current_time
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_group
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_jump_back
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_lock_screen
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_more_options
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_next_episode
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_pause
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_play
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_previous_episode
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_rotate_screen


















import com.raulshma.jellyplay.feature.player.video.AbRepeatState
import com.raulshma.jellyplay.feature.player.video.HdrSheetModule
import com.raulshma.jellyplay.feature.player.video.PlayerSheet
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.feature.player.video.engine.AspectRatio
import com.raulshma.jellyplay.feature.player.video.engine.EngineCapabilities
import com.raulshma.jellyplay.feature.player.video.engine.EngineVideoStats
import com.raulshma.jellyplay.feature.player.video.engine.SpatialAudioState
import com.raulshma.jellyplay.feature.player.video.TrackOption


/**
 * Effects-family bundle for [PlayerControls] (the VideoEffectsController
 * slice): the dialogue-boost / night-mode / passthrough / normalization /
 * channel-mix values plus their callbacks ride one `@Immutable` carrier, so
 * the controls tree's skippability compares one per-concern equality instead
 * of eighteen flat leaves and the call wall remembers ONE lambda-bearing
 * bundle (the openSheet funnel's rationale, extended to this family).
 */
@Immutable
internal data class PlayerEffectsControls(
    val dialogueBoostEnabled: Boolean = false,
    val dialogueBoostStrength: EffectStrength = EffectStrength.NONE,
    val nightModeEnabled: Boolean = false,
    val nightModeStrength: EffectStrength = EffectStrength.NONE,
    val audioPassthrough: Boolean = false,
    val audioNormalizationMode: AudioNormalizationMode = AudioNormalizationMode.NONE,
    val audioNormalizationEnabled: Boolean = false,
    val channelMixMode: ChannelMixMode = ChannelMixMode.AUTO,
    val channelMixEnabled: Boolean = false,
    val spatialAudioEnabled: Boolean = false,
    /** The live platform state name ([SpatialAudioState]); null when the engine reports none. */
    val spatialAudioState: SpatialAudioState? = null,
    val onDialogueBoostClick: () -> Unit = {},
    val onDialogueBoostStrengthChange: (EffectStrength) -> Unit = {},
    val onNightModeClick: () -> Unit = {},
    val onNightModeStrengthChange: (EffectStrength) -> Unit = {},
    val onPassthroughClick: () -> Unit = {},
    val onAudioNormalizationClick: () -> Unit = {},
    val onAudioNormalizationModeChange: (AudioNormalizationMode) -> Unit = {},
    val onChannelMixClick: () -> Unit = {},
    val onChannelMixModeChange: (ChannelMixMode) -> Unit = {},
    val onSpatialAudioClick: () -> Unit = {},
)

/**
 * Sleep-timer display bundle for [PlayerControls]: the trio the overflow
 * menu's sleep-timer row reads. The click itself routes through the
 * [PlayerControls] `openSheet` funnel (PlayerSheet.SleepTimer), so this is
 * values-only — equality-skippable with no remembered lambdas.
 */
@Immutable
internal data class SleepTimerControls(
    val active: Boolean = false,
    val endOfEpisode: Boolean = false,
    val remainingFlow: StateFlow<Long> = MutableStateFlow(0L),
)

/**
 * SyncPlay header/bottom-bar indicator bundle for [PlayerControls]: the
 * quintet the header pill and the primary-row SyncPlay button render. Like
 * [SleepTimerControls], values-only — clicks go through `openSheet`.
 */
@Immutable
internal data class SyncPlayIndicator(
    val inSession: Boolean = false,
    val groupName: String? = null,
    val participantCount: Int = 0,
    val isSynced: Boolean = false,
    val isSyncing: Boolean = false,
)

/**
 * Transport bundle for [PlayerControls]: the play/pause pair, the seek triple
 * the seek bar dispatches, the episode-stepping pair (+ enablement), the
 * seek-bar trickplay scrub preview, and the mute toggle — the playback
 * transport surface the center cluster and the seek bar render.
 */
@Immutable
internal data class TransportControls(
    val isPlaying: Boolean = false,
    val onPlayPause: () -> Unit = {},
    val onSeekStart: () -> Unit = {},
    val onSeekEnd: () -> Unit = {},
    val onSeekPositionChange: (Long) -> Unit = {},
    val hasPreviousEpisode: Boolean = false,
    val hasNextEpisode: Boolean = false,
    val onPreviousEpisode: () -> Unit = {},
    val onNextEpisode: () -> Unit = {},
    val tvTrickplayBitmap: PlatformBitmap? = null,
    val isMuted: Boolean = false,
    val onMuteClick: () -> Unit = {},
    val lastJumpBackPositionFlow: StateFlow<Long?> = MutableStateFlow(null),
    val onJumpBackClick: () -> Unit = {},
)

/**
 * Chrome-interaction bundle for [PlayerControls]: the screen-observed
 * interactions with the controls surface itself (control-row scroll → auto-hide
 * reset, focus tracking, overflow open/close mirroring) plus the chrome
 * actions that are neither transport nor sheet openers (back, lock, PiP,
 * orientation toggle).
 */
@Immutable
internal data class GestureControls(
    val onBack: () -> Unit = {},
    val onLockClick: () -> Unit = {},
    val onPipClick: () -> Unit = {},
    val onToggleOrientation: () -> Unit = {},
    val onControlRowScrolled: () -> Unit = {},
    val onControlsFocusChange: (Boolean) -> Unit = {},
    val onOverflowMenuChange: (Boolean) -> Unit = {},
)

/**
 * Sheet/overflow bundle for [PlayerControls]: the `openSheet` funnel plus every
 * dedicated opener that carries side effects beyond the sheet id (the
 * subtitle-hub pair, the subtitle-delay overlay, the render sheet), the
 * overflow panel's toggle/state wiring (video stats, video filters,
 * screenshot, A/B repeat actions, audio-only, incognito mark-and-exit,
 * render/deinterlace, the input-binding quick toggles and their flip
 * callback), and the Episodes entry's gates. Everything here either
 * opens a [PlayerSheet]-shaped surface or is dispatched from inside one.
 *
 * The [openSheet] funnel used to be the whole story: every control that opens
 * a PlayerSheet and nothing else routes through it, because ~13 separate
 * no-arg `on*Click` params each had to be remembered at the call site or
 * PlayerControls' skippability broke (a fresh lambda per recomposition forced
 * the ~1500-line controls tree to recompose on every position tick) — one
 * remembered `(PlayerSheet) -> Unit` restores that guarantee structurally
 * (now one remembered [SheetControls] carries it). Openers with side effects
 * beyond the sheet id (the subtitle hub's reset-first flag) stay dedicated
 * members.
 */
@Immutable
internal data class SheetControls(
    val openSheet: (PlayerSheet) -> Unit = {},
    val onSubtitleClick: () -> Unit = {},
    val onSubtitleHubClick: () -> Unit = {},
    /**
     * The playback-metadata row's mpv-config chip: the hub must land on its
     * Style tab (the full ownership notice), so the screen sets the
     * initial-tab intent before opening — beyond what [openSheet] carries.
     */
    val onMpvConfigNoticeClick: () -> Unit = {},
    /**
     * The subtitle-visibility toggle (CC button's long-press): off
     * remembers the last non-Off track in-session, on silently restores it.
     * Short-press keeps opening the hub.
     */
    val onSubtitleToggle: () -> Unit = {},
    val onSubtitleDelayClick: () -> Unit = {},
    val hasEpisodes: Boolean = false,
    val episodeBrowserEnabled: Boolean = true,
    val showVideoStats: Boolean = false,
    val onVideoStatsClick: () -> Unit = {},
    val videoFiltersActive: Boolean = false,
    val onScreenshotClick: () -> Unit = {},
    /** Saves a video bookmark at the current position. */
    val onAddVideoBookmark: () -> Unit = {},
    val onAbRepeatToggle: () -> Unit = {},
    val onAbRepeatSetA: () -> Unit = {},
    val onAbRepeatSetB: () -> Unit = {},
    val onAbRepeatClear: () -> Unit = {},
    val audioOnly: Boolean = false,
    val onToggleAudioOnly: () -> Unit = {},
    val incognitoModeEnabled: Boolean = false,
    val onMarkWatchedAndSkip: () -> Unit = {},
    val onMarkUnwatchedAndQuit: () -> Unit = {},
    val supportsRenderPanel: Boolean = false,
    val onRenderClick: () -> Unit = {},
    val deinterlaceMode: com.raulshma.jellyplay.core.model.DeinterlaceMode? = null,
    val onDeinterlaceCycle: () -> Unit = {},
    /** Opens the Version sheet (multi-version items only — the overflow menu gates on the track fact). */
    val onVersionClick: () -> Unit = {},
    // The manual up-next queue. Its two entry points — the control bar's
    // queue button and the ⋮ menu's row — open the same sheet behind the one
    // gate below: the queue holds items and no SyncPlay group session owns
    // the order (its server-side queue replaces it).
    val queueItemCount: Int = 0,
    val isInSyncPlaySession: Boolean = false,
    val onQueueClick: () -> Unit = {},
    // Input-binding quick toggles — forwarded to the overflow
    // menu's tap-to-flip section. Defaulted empty so previews/tests are
    // unaffected.
    val inputQuickToggles: List<PlayerOverflowMenuInputToggle> = emptyList(),
    val onInputQuickToggle: (String, Boolean) -> Unit = { _, _ -> },
) {
    /** The queue's one gate: both entry points read it, neither re-derives it. */
    val queueAvailable: Boolean get() = queueItemCount > 0 && !isInSyncPlaySession
}

/**
 * Track/metadata bundle for [PlayerControls]: the stream/track facts the
 * playback-metadata row and the quality/audio sheet entries render — stream
 * list, audio tracks, play method (+ forced-direct flag), HDR type, metered
 * connection, subtitle delay, streaming quality, playback mode, the row's
 * visibility toggle, and the aspect ratio the primary cluster's aspect entry
 * renders.
 */
@Immutable
internal data class TrackControls(
    val streamingQuality: StreamingQuality = StreamingQuality.AUTO,
    val playbackMode: PlaybackMode = PlaybackMode.AUTO,
    val currentAspectRatio: AspectRatio = AspectRatio.AUTO,
    val playMethod: String = "Direct Play",
    val isDirectPlayForced: Boolean = false,
    val hdrType: String? = null,
    val mediaStreams: List<MediaStream> = emptyList(),
    val audioTracks: List<TrackOption> = emptyList(),
    val isConnectionMetered: Boolean = false,
    val subtitleDelayMs: Long = 0L,
    val showPlaybackMetadata: Boolean = true,
    /** The playing item exposes more than one version (media source). */
    val hasMultipleVersions: Boolean = false,
    /**
     * The engine's custom-mpv-config subtitle ownership is active (user-owned
     * `sub-*` keys): the metadata row renders its warning chip, clicking
     * through to the subtitle hub's full notice.
     */
    val mpvConfigNoticeActive: Boolean = false,
    val showOsdRatings: Boolean = true,
    val officialRating: String? = null,
    val communityRating: Float? = null,
    val criticRating: Float? = null,
)

@Composable
internal fun PlayerControls(
    title: String,
    subtitle: String,
    // High-frequency playback streams collected here so the seek bar /
    // time labels recompose at 4 Hz without invalidating the whole screen.
    currentPositionFlow: StateFlow<Long>,
    duration: Long,
    // the range-level buffered surface that drives the seek bar's
    // shaded bands (replaces the single scalar band). Kept defaulted so
    // previews/tests render without one; empty = no shading.
    bufferedRangesFlow: StateFlow<List<LongRange>> = MutableStateFlow(emptyList()),
    videoStatsFlow: StateFlow<EngineVideoStats>,
    playbackSpeed: Float,
    chapters: List<ChapterInfo>,
    effectsControls: PlayerEffectsControls = PlayerEffectsControls(),
    segments: List<MediaSegment> = emptyList(),
    // The four callback/value families (the [PlayerEffectsControls] idiom):
    // transport (play/seek/episodes/trickplay/mute), chrome gestures &
    // interaction reporting, sheet/overflow wiring, and track/metadata facts.
    transport: TransportControls = TransportControls(),
    gestures: GestureControls = GestureControls(),
    sheets: SheetControls = SheetControls(),
    tracks: TrackControls = TrackControls(),
    isVisible: Boolean,
    // Passed whole (the SubtitleStyleControls capabilities precedent): the
    // per-engine gates ride the @Immutable EngineCapabilities data class
    // instead of twelve supportsX booleans flattened at every call site.
    capabilities: EngineCapabilities = EngineCapabilities(),
    syncPlay: SyncPlayIndicator = SyncPlayIndicator(),
    sleepTimer: SleepTimerControls = SleepTimerControls(),
    abRepeat: AbRepeatState = AbRepeatState(),
    // The cast slice's route-button projection (availability + click): null
    // on a platform with no cast stack (desktop) and the cast button hides.
    // The former opaque platform handle (Any?) is retired — the chrome
    // programs against the session-slice projection.
    castRouteButton: CastRouteButton? = null,
    showClock: Boolean = false,
    showTimeRemaining: Boolean = false,
    tvSkipSegmentFocusRequester: FocusRequester? = null,
    tvNextEpisodeFocusRequester: FocusRequester? = null,
    isSkipSegmentVisible: Boolean = false,
    isNextEpisodeVisible: Boolean = false,
    // -- The player-chrome customization cluster (prefs mirrors; all defaulted
    //    so previews/tests render the stock chrome). --
    /** The control-overlay enter/exit animations; off snaps the transitions. */
    overlayAnimations: Boolean = true,
    /** The center prev/play/next cluster; off renders only the play button. */
    showPrevNextButtons: Boolean = true,
    /** Picture-in-Picture button visibility in the control bar. */
    pipButtonEnabled: Boolean = true,
    /** Quick Jump-Back (seek undo) button visibility in the control bar. */
    jumpBackButtonEnabled: Boolean = true,
    /**
     * The button clusters' arrangement (the control-layout pref): DEFAULT
     * keeps prev|play|next and the full secondary cluster, SWAPPED_SEEK
     * mirrors the center row, MINIMAL drops the secondary cluster's
     * non-essential buttons (PiP, rotate — the ⋮ menu carries their verbs).
     */
    controlLayout: ControlLayout = ControlLayout.DEFAULT,
    /** The active-engine chip in the top bar; null (or off) hides it. */
    showEngineBadge: Boolean = false,
    /** The engine chip's label — the caller resolves the active engine's name. */
    engineBadgeLabel: String = "",
    /** The seek bar's thickness. */
    seekBarStyle: PlayerSeekBarStyle = PlayerSeekBarStyle.DEFAULT,
    /** The seek bar's buffered bands. */
    showBufferedRange: Boolean = true,
    /** The seek bar's chapter markers. */
    showChapterMarkers: Boolean = true,
    /** Video bookmark pins: (ticks, exact-match) projections. */
    bookmarkPins: List<com.raulshma.jellyplay.core.model.VideoBookmarkPin> = emptyList(),
    /** The seek bar's elapsed/total labels. */
    showSeekTimestamps: Boolean = true,
    /** The buffered-percentage readout beside the seek bar's time row. */
    showBufferPercent: Boolean = false,
    /** The seek-scrub preview's target timestamp. */
    seekPreviewTime: Boolean = true,
    modifier: Modifier = Modifier,
) {
    // High-frequency position/buffered streams are collected in the leaf
    // composables that actually need them (TvControllableSeekBar and
    // EndsAtLabel), NOT here. Collecting at the root invalidated this entire
    // ~670-line body on every 4 Hz position tick and was a primary driver of
    // the MPV playback ANR. videoStatsFlow is likewise passed through to its
    // only reader — PlaybackMetadataRow collects + projects it at the leaf
    // (a root collect re-executed this whole body per deduped stats
    // publication while stats-for-nerds was on);
    // sleepTimerRemainingMs is collected inside PlayerOverflowMenu, its only reader.

    val isTv = LocalTvMode.current
    val isPortrait = rememberIsPortraitOrientation()
    // In portrait every control lives in one horizontally scrollable row, with
    // PiP, Rotate and the More (⋮) menu pinned at the right edge. Landscape/TV
    // keep the asymmetric layout: a scrolling primary row + fixed right cluster.
    val splitBottomControlsEvenly = !isTv && isPortrait
    // Hoisted scroll state so the fade indicator and horizontalScroll share
    // the same position and stay in sync.
    val bottomLeftScrollState = rememberScrollState()
    val tvPlayPauseFocusRequester = remember { FocusRequester() }
    val tvBackFocusRequester = remember { FocusRequester() }
    val tvSeekbarFocusRequester = remember { FocusRequester() }
    val tvBottomButtonsFocusRequester = remember { FocusRequester() }
    // The metadata chip row above the seek bar — the first focusable chip is
    // the play-method pill (always present when the row renders).
    val tvMetadataFocusRequester = remember { FocusRequester() }
    // The ⋮ button: restored when the overflow panel is dismissed.
    val tvMoreOptionsFocusRequester = remember { FocusRequester() }
    val tvBackFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)

    LaunchedEffect(bottomLeftScrollState) {
        snapshotFlow { bottomLeftScrollState.isScrollInProgress }
            .filter { it }
            .collect { gestures.onControlRowScrolled() }
    }

    // Overflow menu open/close state. Hoisted to the PlayerControls scope (rather
    // than the local button Box) so the in-window panel can be hosted in the root
    // Box below, where it has room for a full-size dismiss interceptor and can be
    // anchored to TopEnd. Rendering it in-window (instead of a DropdownMenu popup)
    // keeps it in the player's immersive window so the system bars never appear.
    var showOverflow by remember { mutableStateOf(false) }
    // Only a DISMISS (back / tap outside) returns focus to ⋮; a row that opens
    // a sheet hands focus to that sheet instead.
    var restoreOverflowFocus by remember { mutableStateOf(false) }
    LaunchedEffect(showOverflow) {
        gestures.onOverflowMenuChange(showOverflow)
        if (!showOverflow && restoreOverflowFocus) {
            restoreOverflowFocus = false
            if (isTv) {
                // The panel leaves composition during this frame — grab after
                // it, or the requester is still attached to the dying node.
                withFrameNanos { }
                tvMoreOptionsFocusRequester.tryRequestFocus("player_more_restore")
            }
        }
    }

    LaunchedEffect(isVisible, isTv) {
        if (isTv && isVisible) {
            tvPlayPauseFocusRequester.tryRequestFocus()
        }
    }

    Box(
        modifier = modifier
            .onFocusChanged { focusState ->
                if (isTv) {
                    gestures.onControlsFocusChange(focusState.hasFocus)
                }
            }
    ) {
        AnimatedVisibility(
            visible = isVisible,
            enter = playerTopControlsEnter(overlayAnimations),
            exit = playerTopControlsExit(overlayAnimations),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(
                    if (isTv) Modifier.focusRequester(tvBackFocusRequester) else Modifier
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .ifElse(isTv, Modifier.tvFocusRestorer())
                    .then(
                        if (isTv) {
                            Modifier.focusProperties {
                                down = tvPlayPauseFocusRequester
                            }
                        } else Modifier
                    )
                    .playerTopScrim()
                    .statusBarsPadding()
                    // Player chrome inset is a spacing token: Expressive at
                    // gutter-xl (24dp), Minimal at T3's 16dp, legacy 8dp else.
                    .padding(
                        horizontal = LocalThemeAppearance.current.spacing.playerInset ?: 8.dp,
                        vertical = 8.dp,
                    ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = gestures.onBack,
                        modifier = Modifier
                            .size(40.dp)
                            .then(tvBackFocusState.focusModifier)
                            .tvFocusIndicator(tvBackFocusState, IconButtonDefaults.smallRoundShape),
                    ) {
                        Icon(
                            Tabler.Outline.ArrowLeft,
                            stringResource(Res.string.player_video_back),
                            // On-scrim ink (V-34): theme onSurface is paired
                            // with the light scrim in light mode but washed
                            // out over bright frames in dark mode.
                            tint = playerOnScrim(),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = playerOnScrim(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle.isNotBlank() || tracks.showOsdRatings) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = playerOnScrim().copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                }
                                if (tracks.showOsdRatings) {
                                    OsdRatingsRow(
                                        officialRating = tracks.officialRating,
                                        communityRating = tracks.communityRating,
                                        criticRating = tracks.criticRating,
                                    )
                                }
                            }
                        }
                    }
                    // The active-engine chip: a passive identity label (the
                    // user asked for it; it renders nothing when off or when
                    // the label resolves empty).
                    if (showEngineBadge && engineBadgeLabel.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = ShapeCache.smoothPill,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ) {
                            Text(
                                text = engineBadgeLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    val showEndsAt = duration > 0
                    if (showClock || showEndsAt) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            // Start gap only when the engine badge precedes this
                            // cluster: the badge carries its own leading spacer,
                            // but nothing separated it from the clock/"ends at"
                            // readout (the cluster's end padding never applied
                            // at its start edge).
                            modifier = Modifier.padding(
                                start = if (showEngineBadge && engineBadgeLabel.isNotBlank()) 8.dp else 0.dp,
                                end = 12.dp,
                            )
                        ) {
                            if (showClock) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Tabler.Outline.Clock,
                                        contentDescription = stringResource(Res.string.player_video_current_time),
                                        tint = playerOnScrim().copy(alpha = 0.9f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = rememberWallClockTimeString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = playerOnScrim().copy(alpha = 0.9f),
                                    )
                                }
                            }
                            if (showClock && showEndsAt) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = playerOnScrim().copy(alpha = 0.55f),
                                )
                            }
                            if (showEndsAt) {
                                EndsAtLabel(
                                    currentPositionFlow = currentPositionFlow,
                                    duration = duration,
                                    playbackSpeed = playbackSpeed,
                                    controlsVisible = isVisible,
                                )
                            }
                        }
                    }
                    if (syncPlay.inSession) {
                        Spacer(Modifier.width(8.dp))
                        SyncPlayHeaderIndicator(
                            groupName = syncPlay.groupName ?: stringResource(Res.string.player_video_group),
                            participantCount = syncPlay.participantCount,
                            isSynced = syncPlay.isSynced,
                            isSyncing = syncPlay.isSyncing,
                            onClick = { sheets.openSheet(PlayerSheet.SyncPlay) },
                        )
                    }
                    if (castRouteButton != null) {
                        Spacer(Modifier.width(8.dp))
                        PlatformCastButton(routeButton = castRouteButton)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isVisible,
            enter = playerPlayButtonEnter(overlayAnimations),
            exit = playerPlayButtonExit(overlayAnimations),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .ifElse(isTv, Modifier.tvFocusRestorer())
                    .then(
                        if (isTv) {
                            Modifier.focusProperties {
                                up = tvBackFocusRequester
                                // Down lands on the metadata chips when they
                                // render (they sit between this row and the
                                // seek bar), the scrubber otherwise.
                                down = if (tracks.showPlaybackMetadata) {
                                    tvMetadataFocusRequester
                                } else {
                                    tvSeekbarFocusRequester
                                }
                            }
                        } else Modifier
                    ),
            ) {
                // The full prev/play/next row renders on every form factor.
                // TV needs it: D-pad episode skipping requires focusable
                // targets. Touch keeps it too — the buttons only intercept
                // taps while the controls are visible (they auto-hide), and
                // the double-tap seek zones stay reachable whenever the
                // chrome is dismissed. The ⋮ menu carries the same episode
                // verbs (previous-episode item; next rides mark-watched-&-skip).
                // The customization toggle drops the episode pair (the ⋮ menu
                // still carries the verbs); the play button always renders.
                // The control-layout pref's SWAPPED_SEEK arm mirrors the row
                // (next | play | prev); DEFAULT keeps prev | play | next.
                val tvPreviousEpisodeFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
                val tvPlayPauseFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
                val tvNextEpisodeFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)

                val previousEpisodeButton: @Composable () -> Unit = {
                    if (showPrevNextButtons) {
                        FilledTonalIconButton(
                            onClick = transport.onPreviousEpisode,
                            enabled = transport.hasPreviousEpisode,
                            modifier = Modifier
                                .size(IconButtonDefaults.mediumContainerSize())
                                .then(tvPreviousEpisodeFocusState.focusModifier)
                                .tvFocusIndicator(tvPreviousEpisodeFocusState, IconButtonDefaults.largeRoundShape),
                            shape = IconButtonDefaults.largeRoundShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                // Disabled stays READABLE (V-35): the default
                                // disabled tonal wash vanished over bright
                                // frames, so the previous-episode button at
                                // episode 1 read as a missing/broken control.
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            ),
                        ) {
                            Icon(
                                Tabler.Outline.PlayerSkipBack, stringResource(Res.string.player_video_previous_episode),
                                modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
                            )
                        }
                    }
                }

                val playPauseButton: @Composable () -> Unit = {
                    // Transport shape/fill/glyph are player tokens:
                    // Expressive morphs the paused state to a squircle on
                    // primaryContainer; Minimal takes T3's primary button
                    // (accent fill, variant 2xl radius); legacy circle else.
                    val appearance = LocalThemeAppearance.current
                    val expressiveTransport =
                        appearance.player.transportKind == TransportKind.PRIMARY_CONTAINER_MORPH
                    val transportShape = appearance.transportShape(transport.isPlaying)
                    FilledIconButton(
                        onClick = transport.onPlayPause,
                        modifier = Modifier
                            .size(80.dp)
                            .then(tvPlayPauseFocusState.focusModifier)
                            .tvFocusIndicator(tvPlayPauseFocusState, transportShape)
                            .ifElse(isTv, Modifier.focusRequester(tvPlayPauseFocusRequester)),
                        shape = transportShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (expressiveTransport) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            contentColor = if (expressiveTransport) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            },
                        ),
                    ) {
                        Icon(
                            if (transport.isPlaying) Tabler.Outline.PlayerPause else Tabler.Outline.PlayerPlay,
                            if (transport.isPlaying) stringResource(Res.string.player_video_pause) else stringResource(Res.string.player_video_play),
                            modifier = Modifier.size(appearance.player.transportIconSize ?: 40.dp),
                        )
                    }
                }

                val nextEpisodeButton: @Composable () -> Unit = {
                    if (showPrevNextButtons) {
                        FilledTonalIconButton(
                            onClick = transport.onNextEpisode,
                            enabled = transport.hasNextEpisode,
                            modifier = Modifier
                                .size(IconButtonDefaults.mediumContainerSize())
                                .then(tvNextEpisodeFocusState.focusModifier)
                                .tvFocusIndicator(tvNextEpisodeFocusState, IconButtonDefaults.largeRoundShape),
                            shape = IconButtonDefaults.largeRoundShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                // Disabled stays READABLE (V-35) — see the
                                // previous-episode button above.
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            ),
                        ) {
                            Icon(
                                Tabler.Outline.PlayerSkipForward, stringResource(Res.string.player_video_next_episode),
                                modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
                            )
                        }
                    }
                }

                if (controlLayout == ControlLayout.SWAPPED_SEEK) {
                    nextEpisodeButton()
                    playPauseButton()
                    previousEpisodeButton()
                } else {
                    previousEpisodeButton()
                    playPauseButton()
                    nextEpisodeButton()
                }
            }
        }

        AnimatedVisibility(
            visible = isVisible,
            enter = playerBottomControlsEnter(overlayAnimations),
            exit = playerBottomControlsExit(overlayAnimations),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .playerBottomScrim()
                    .navigationBarsPadding()
                    .padding(
                        start = LocalThemeAppearance.current.spacing.playerInset ?: 12.dp,
                        end = LocalThemeAppearance.current.spacing.playerInset ?: 12.dp,
                        top = 16.dp,
                    ),
            ) {
                if (tracks.showPlaybackMetadata) {
                    PlaybackMetadataRow(
                        playMethod = tracks.playMethod,
                        isDirectPlayForced = tracks.isDirectPlayForced,
                        hdrType = tracks.hdrType,
                        mediaStreams = tracks.mediaStreams,
                        videoStatsFlow = videoStatsFlow,
                        audioTracks = tracks.audioTracks,
                        isConnectionMetered = tracks.isConnectionMetered,
                        subtitleDelayMs = tracks.subtitleDelayMs,
                        onSubtitleDelayClick = sheets.onSubtitleDelayClick,
                        onPlayMethodClick = { sheets.openSheet(PlayerSheet.PlaybackMode) },
                        // The chip entry declares through the HDR sheet module's registered key.
                        onHdrClick = { sheets.openSheet(HdrSheetModule.sheet) },
                        mpvConfigNoticeActive = tracks.mpvConfigNoticeActive,
                        onMpvConfigNoticeClick = sheets.onMpvConfigNoticeClick,
                        tvFocusRequester = if (isTv) tvMetadataFocusRequester else null,
                        tvUpFocusRequester = if (isTv) tvPlayPauseFocusRequester else null,
                        tvDownFocusRequester = if (isTv) tvSeekbarFocusRequester else null,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                TvControllableSeekBar(
                    currentPositionFlow = currentPositionFlow,
                    duration = duration,
                    chapters = chapters,
                    segments = segments,
                    bufferedRangesFlow = bufferedRangesFlow,
                    trickplayBitmap = transport.tvTrickplayBitmap,
                    playbackSpeed = playbackSpeed,
                    showTimeRemaining = showTimeRemaining,
                    abRepeatStartMs = abRepeat.aMs,
                    abRepeatEndMs = abRepeat.bMs,
                    style = seekBarStyle,
                    showBufferedRange = showBufferedRange,
                    showChapterMarkers = showChapterMarkers,
                    bookmarkPins = bookmarkPins,
                    showTimestamps = showSeekTimestamps,
                    showBufferPercent = showBufferPercent,
                    seekPreviewTime = seekPreviewTime,
                    onSeekStart = transport.onSeekStart,
                    onSeekEnd = transport.onSeekEnd,
                    onSeekPositionChange = transport.onSeekPositionChange,
                    tvFocusRequester = tvSeekbarFocusRequester,
                    // Up lands on the metadata chip row when it renders; the
                    // chips hand focus back down to this bar.
                    tvUpFocusRequester = if (tracks.showPlaybackMetadata) {
                        tvMetadataFocusRequester
                    } else {
                        tvPlayPauseFocusRequester
                    },
                    tvDownFocusRequester = tvBottomButtonsFocusRequester,
                )



                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .ifElse(isTv, Modifier.tvFocusRestorer())
                        .then(
                            if (isTv) {
                                Modifier
                                    .focusRequester(tvBottomButtonsFocusRequester)
                                    .focusProperties {
                                        up = tvSeekbarFocusRequester
                                    }
                            } else Modifier
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The primary control cluster (quality / speed / audio / subtitle
                    // / chapters / episodes / queue / syncplay / aspect / info) is
                    // identical in both layouts — hoist it once so the call lives
                    // in a single place. The portrait vs landscape branches differ
                    // only in which Row wraps it and which right-cluster buttons
                    // pin. The queue button is the ⋮ menu's entry without the menu:
                    // the same [SheetControls.queueAvailable] gate, the same opener.
                    val primaryControls: @Composable () -> Unit = {
                        PrimaryMediaControls(
                            supportsLiveQualitySwitch = capabilities.supportsLiveQualitySwitch,
                            streamingQuality = tracks.streamingQuality,
                            playbackSpeed = playbackSpeed,
                            openSheet = sheets.openSheet,
                            onSubtitleClick = sheets.onSubtitleClick,
                            onSubtitleToggle = sheets.onSubtitleToggle,
                            chapters = chapters,
                            hasEpisodes = sheets.hasEpisodes,
                            episodeBrowserEnabled = sheets.episodeBrowserEnabled,
                            queueAvailable = sheets.queueAvailable,
                            queueItemCount = sheets.queueItemCount,
                            onQueueClick = sheets.onQueueClick,
                            isInSyncPlaySession = syncPlay.inSession,
                            currentAspectRatio = tracks.currentAspectRatio,
                        )
                    }
                    if (splitBottomControlsEvenly) {
                        // PORTRAIT: one horizontally scrollable row holds every
                        // control; PiP, Rotate and the More (⋮) menu stay pinned at
                        // the right edge so the "exit portrait" and overflow actions
                        // can never scroll out of view.
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(bottomLeftScrollState)
                                .horizontalFadingEdges(bottomLeftScrollState, 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            primaryControls()
                            if (jumpBackButtonEnabled) {
                                JumpBackButton(
                                    lastJumpBackPositionFlow = transport.lastJumpBackPositionFlow,
                                    onClick = transport.onJumpBackClick,
                                )
                            }
                            PlayerIconButton(
                                icon = Tabler.Outline.Lock,
                                contentDescription = stringResource(Res.string.player_video_lock_screen),
                                onClick = gestures.onLockClick,
                            )
                            MuteButton(isMuted = transport.isMuted, onClick = transport.onMuteClick)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // MINIMAL drops the non-essential conveniences
                            // (PiP, rotate) — the ⋮ menu carries their verbs;
                            // Lock / ⋮ always render, Mute follows.
                            if (pipButtonEnabled && controlLayout != ControlLayout.MINIMAL) {
                                PipButton(onClick = gestures.onPipClick)
                            }
                            if (controlLayout != ControlLayout.MINIMAL) {
                                PlayerIconButton(
                                    icon = Tabler.Outline.Rotate,
                                    contentDescription = stringResource(Res.string.player_video_rotate_screen),
                                    onClick = gestures.onToggleOrientation,
                                )
                            }
                            PlayerIconButton(
                                icon = Tabler.Outline.DotsVertical,
                                contentDescription = stringResource(Res.string.player_video_more_options),
                                onClick = { showOverflow = true },
                            )
                        }
                    } else {
                        // LANDSCAPE / TV: asymmetric layout — a scrolling primary
                        // row on the left and a fixed cluster (Lock, Mute, PiP,
                        // Rotate, More) on the right.
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (!isTv) {
                                        Modifier
                                            .horizontalScroll(bottomLeftScrollState)
                                            .horizontalFadingEdges(bottomLeftScrollState, 12.dp)
                                    } else Modifier
                                ),
                            horizontalArrangement = if (isTv) Arrangement.spacedBy(2.dp) else Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            primaryControls()
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (jumpBackButtonEnabled) {
                                JumpBackButton(
                                    lastJumpBackPositionFlow = transport.lastJumpBackPositionFlow,
                                    onClick = transport.onJumpBackClick,
                                )
                            }
                            if (!isTv) {
                                PlayerIconButton(
                                    icon = Tabler.Outline.Lock,
                                    contentDescription = stringResource(Res.string.player_video_lock_screen),
                                    onClick = gestures.onLockClick,
                                )
                            }
                            if (!isTv) {
                                MuteButton(isMuted = transport.isMuted, onClick = transport.onMuteClick)
                            }
                            // MINIMAL drops the non-essential conveniences
                            // (PiP, rotate) — same arm as the portrait cluster.
                            if (!isTv && pipButtonEnabled && controlLayout != ControlLayout.MINIMAL) {
                                PipButton(onClick = gestures.onPipClick)
                            }
                            if (!isTv && controlLayout != ControlLayout.MINIMAL) {
                                PlayerIconButton(
                                    icon = Tabler.Outline.Rotate,
                                    contentDescription = stringResource(Res.string.player_video_rotate_screen),
                                    onClick = gestures.onToggleOrientation,
                                )
                            }

                            PlayerIconButton(
                                icon = Tabler.Outline.DotsVertical,
                                contentDescription = stringResource(Res.string.player_video_more_options),
                                onClick = { showOverflow = true },
                                modifier = Modifier
                                    .then(
                                        if (isTv) Modifier.focusRequester(tvMoreOptionsFocusRequester) else Modifier
                                    )
                                    .then(
                                        if (isTv) {
                                            Modifier.focusProperties {
                                                right = when {
                                                    isNextEpisodeVisible && tvNextEpisodeFocusRequester != null -> tvNextEpisodeFocusRequester
                                                    isSkipSegmentVisible && tvSkipSegmentFocusRequester != null -> tvSkipSegmentFocusRequester
                                                    else -> FocusRequester.Default
                                                }
                                            }
                                        } else Modifier
                                    )
                            )
                        }
                    }
                }
            }
        }

        // In-window overflow panel (hosted in the root Box so the dismiss
        // interceptor can cover the full area and the panel anchors to TopEnd).
        // Rendered in-window — not a DropdownMenu popup — so it inherits the
        // player's immersive mode and the system bars never appear.
        // The action bundle is remembered on exactly the bundles its lambdas
        // route through (the [PlayerEffectsControls] idiom): every capture is
        // a key, so the instance cannot go stale, and between flips it stays
        // equal — the closed panel's cost is one early return.
        val overflowActions = remember(sheets, effectsControls, transport) {
            PlayerOverflowMenuActions(
                onSubtitleHubClick = {
                    showOverflow = false
                    sheets.onSubtitleHubClick()
                },
                onDialogueBoostClick = {
                    showOverflow = false
                    effectsControls.onDialogueBoostClick()
                },
                onDialogueBoostStrengthChange = effectsControls.onDialogueBoostStrengthChange,
                onNightModeClick = {
                    showOverflow = false
                    effectsControls.onNightModeClick()
                },
                onNightModeStrengthChange = effectsControls.onNightModeStrengthChange,
                onAVSyncClick = {
                    showOverflow = false
                    sheets.openSheet(PlayerSheet.AVSync)
                },
                onPlaybackModeClick = {
                    showOverflow = false
                    sheets.openSheet(PlayerSheet.PlaybackMode)
                },
                onVersionClick = {
                    showOverflow = false
                    sheets.onVersionClick()
                },
                onDecoderClick = {
                    showOverflow = false
                    sheets.openSheet(PlayerSheet.Decoder)
                },
                onPassthroughClick = {
                    showOverflow = false
                    effectsControls.onPassthroughClick()
                },
                onSpatialAudioClick = {
                    showOverflow = false
                    effectsControls.onSpatialAudioClick()
                },
                onVideoStatsClick = {
                    showOverflow = false
                    sheets.onVideoStatsClick()
                },
                onAudioNormalizationClick = {
                    showOverflow = false
                    effectsControls.onAudioNormalizationClick()
                },
                onAudioNormalizationModeChange = {
                    showOverflow = false
                    effectsControls.onAudioNormalizationModeChange(it)
                },
                onChannelMixClick = {
                    showOverflow = false
                    effectsControls.onChannelMixClick()
                },
                onChannelMixModeChange = {
                    showOverflow = false
                    effectsControls.onChannelMixModeChange(it)
                },
                onSleepTimerClick = {
                    showOverflow = false
                    sheets.openSheet(PlayerSheet.SleepTimer)
                },
                onVideoFilterClick = {
                    showOverflow = false
                    sheets.openSheet(PlayerSheet.VideoFilter)
                },
                onScreenshotClick = {
                    showOverflow = false
                    sheets.onScreenshotClick()
                },
                onAddVideoBookmark = {
                    showOverflow = false
                    sheets.onAddVideoBookmark()
                },
                onAbRepeatToggle = {
                    showOverflow = false
                    sheets.onAbRepeatToggle()
                },
                onAbRepeatSetA = {
                    showOverflow = false
                    sheets.onAbRepeatSetA()
                },
                onAbRepeatSetB = {
                    showOverflow = false
                    sheets.onAbRepeatSetB()
                },
                onAbRepeatClear = {
                    showOverflow = false
                    sheets.onAbRepeatClear()
                },
                onToggleAudioOnly = {
                    showOverflow = false
                    sheets.onToggleAudioOnly()
                },
                onPreviousEpisode = {
                    showOverflow = false
                    transport.onPreviousEpisode()
                },
                onQueueClick = {
                    showOverflow = false
                    sheets.onQueueClick()
                },
                onMarkWatchedAndSkip = {
                    showOverflow = false
                    sheets.onMarkWatchedAndSkip()
                },
                onMarkUnwatchedAndQuit = {
                    showOverflow = false
                    sheets.onMarkUnwatchedAndQuit()
                },
                onRenderClick = {
                    showOverflow = false
                    sheets.onRenderClick()
                },
                // The cycle closes the panel: the item's label reads the session
                // mode, and reopening is the cheap way to re-derive it fresh.
                onDeinterlaceCycle = {
                    showOverflow = false
                    sheets.onDeinterlaceCycle()
                },
                onInputQuickToggle = sheets.onInputQuickToggle,
            )
        }
        PlayerOverflowMenu(
            expanded = showOverflow,
            onDismiss = {
                showOverflow = false
                restoreOverflowFocus = true
            },
            capabilities = capabilities,
            menu = overflowActions,
            inputQuickToggles = sheets.inputQuickToggles,
            dialogueBoostEnabled = effectsControls.dialogueBoostEnabled,
            dialogueBoostStrength = effectsControls.dialogueBoostStrength,
            nightModeEnabled = effectsControls.nightModeEnabled,
            nightModeStrength = effectsControls.nightModeStrength,
            audioPassthrough = effectsControls.audioPassthrough,
            spatialAudioEnabled = effectsControls.spatialAudioEnabled,
            spatialAudioState = effectsControls.spatialAudioState,
            showVideoStats = sheets.showVideoStats,
            audioNormalizationMode = effectsControls.audioNormalizationMode,
            audioNormalizationEnabled = effectsControls.audioNormalizationEnabled,
            channelMixMode = effectsControls.channelMixMode,
            channelMixEnabled = effectsControls.channelMixEnabled,
            sleepTimerActive = sleepTimer.active,
            sleepTimerEndOfEpisode = sleepTimer.endOfEpisode,
            sleepTimerRemainingFlow = sleepTimer.remainingFlow,
            playbackMode = tracks.playbackMode,
            hasMultipleVersions = tracks.hasMultipleVersions,
            supportsRenderPanel = sheets.supportsRenderPanel,
            deinterlaceMode = sheets.deinterlaceMode,
            videoFiltersActive = sheets.videoFiltersActive,
            abRepeat = abRepeat,
            audioOnly = sheets.audioOnly,
            hasNextEpisode = transport.hasNextEpisode,
            hasPreviousEpisode = transport.hasPreviousEpisode,
            queueItemCount = sheets.queueItemCount,
            queueVisible = sheets.queueAvailable,
            incognitoModeEnabled = sheets.incognitoModeEnabled,
        )
    }
}

/**
 * Leaf-collected quick Jump-Back button: only appears when the session's seek
 * history stack holds a previous position so [PlayerControls] never recomposes
 * when seek history mutates.
 */
@Composable
private fun JumpBackButton(
    lastJumpBackPositionFlow: StateFlow<Long?>,
    onClick: () -> Unit,
) {
    val lastPositionMs by lastJumpBackPositionFlow.collectAsStateWithLifecycle()
    if (lastPositionMs != null) {
        PlayerIconButton(
            icon = Tabler.Outline.ArrowBackUp,
            contentDescription = stringResource(Res.string.player_video_jump_back),
            onClick = onClick,
        )
    }
}


// ── Section-host map (the VideoPlayerScreenOverlays.kt split precedent) ───
// The controls tree's private siblings live in sibling files under
// components/; declarations are unchanged except `private` → `internal`:
//  - PrimaryMediaControls.kt — the bottom bar's primary control cluster
//    (quality / speed / audio / subtitles / chapters / episodes / queue /
//    SyncPlay / aspect / info), shared by the portrait and landscape/TV layouts.
//  - TvControllableSeekBar.kt — the scrubber + trickplay preview (band
//    shading, segment/chapter/A-B markers, D-pad + drag seek wiring, the
//    time labels).
//  - PlayerControlsHeader.kt — the header row's SyncPlay indicator pill and
//    the "Ends at" label (+ its private wall-clock helper).
// The overflow host itself (PlayerOverflowMenu) was already its own file;
// its call site stays in the root composable above. The seven @Immutable
// bundle carriers below the imports stay HERE — they are the root
// composable's parameter vocabulary (VideoPlayerScreen constructs them at
// the call site), not section hosts.

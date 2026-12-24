package com.raulshma.jellyplay.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowLeft
import com.composables.icons.tabler.outline.Cast
import com.composables.icons.tabler.outline.Disc
import com.composables.icons.tabler.outline.PlayerPause
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.PlayerSkipBack
import com.composables.icons.tabler.outline.PlayerSkipForward
import com.composables.icons.tabler.outline.PlayerTrackNext
import com.composables.icons.tabler.outline.PlayerTrackPrev
import com.composables.icons.tabler.outline.Power
import com.composables.icons.tabler.outline.Volume
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.PlayOnViewModel
import com.raulshma.jellyplay.R
import com.raulshma.jellyplay.core.designsystem.theme.CastColors
import com.raulshma.jellyplay.core.designsystem.theme.backdropInkColor
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.imageCrossfadeMillis
import com.raulshma.jellyplay.core.designsystem.theme.rememberArtworkColors
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.formatDurationMs
import com.raulshma.jellyplay.core.ui.tv.RequestOrRestoreFocus
import kotlinx.coroutines.flow.StateFlow

/**
 * Full-screen remote-control companion for an active "Play On" (Jellyfin remote
 * session) cast. Reached by tapping the persistent [PlayOnMiniBar].
 *
 * Visually mirrors the video-cast [CompanionDashboard] (artwork-tinted gradient
 * backdrop, large transport cluster) but drives the deliberately-isolated Play
 * On path — [PlayOnViewModel] / JellyfinRemotePlayCastStrategy — rather than the
 * shared [com.raulshma.jellyplay.core.data.cast.CastManager] the video player
 * reads. Reusing CompanionDashboard directly is unsafe: it is hard-coupled to
 * VideoPlayerViewModel / CastManager types and Play On is walled off from
 * CastManager by design.
 *
 * State arrives through the explicit shell seam: [playOn] is the ONE
 * controller instance MainContent constructs (JellyPlayApp) and threads
 * through MainNavDisplay's route entry — the same instance the persistent
 * mini bar and the device sheet read. The former `koinViewModel()` default
 * resolved a second reference by convention (it held only while both sites
 * sat under MainActivity's ViewModelStoreOwner); hosting this screen
 * anywhere else would have silently forked its state.
 */
@Composable
fun PlayOnCompanionScreen(
    onBack: () -> Unit,
    playOn: PlayOnViewModel,
    modifier: Modifier = Modifier,
) {
    // Low-frequency slice only (connection, metadata, play/pause): the
    // per-tick position/duration/volume streams pass to the leaf rows below
    // as narrow flows, so the ~1 Hz cast position tick recomposes just those
    // rows — not this screen root (same leaf-collection rule as the video
    // player's CompanionControlBar / ChapterPickerBinder binders).
    val uiState by playOn.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Land initial focus on the play/pause transport button so the first D-pad press
    // acts on content instead of falling to the navigation drawer rail.
    val playFocusRequester = remember { FocusRequester() }
    RequestOrRestoreFocus(playFocusRequester, debugKey = "play_on_play")

    // If the session drops while we're open (disconnect elsewhere, remote left),
    // pop back to where we came from instead of stranding a control surface over
    // nothing.
    LaunchedEffect(uiState.isConnected) {
        if (!uiState.isConnected) onBack()
    }

    // Backdrop palette: derive from artwork when present, else theme fallback.
    val artworkColors = rememberArtworkColors(uiState.artworkUri)
    val dominant = artworkColors?.dominant ?: MaterialTheme.colorScheme.primaryContainer
    val darkMuted = artworkColors?.darkMuted ?: MaterialTheme.colorScheme.background

    val animatedBgStart by animateColorAsState(
        targetValue = dominant,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "companionBgStart",
    )
    val animatedBgEnd by animateColorAsState(
        targetValue = darkMuted,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "companionBgEnd",
    )
    // Ink derives from the backdrop tone, never the scheme ink: this screen
    // mirrors CompanionDashboard's artwork gradient, where scheme onSurface
    // (dark in light themes) vanishes on a dark darkMuted stop and vice
    // versa. Every ink directly on the gradient reads this pair.
    val ink = backdropInkColor(animatedBgEnd)
    val inkSecondary = ink.copy(alpha = 0.7f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        animatedBgEnd,
                        animatedBgStart.copy(alpha = 0.35f),
                        animatedBgEnd,
                    ),
                ),
            ),
    ) {
        // Ambient artwork colour blob — same treatment as CompanionDashboard.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.5f)
                .align(Alignment.TopCenter)
                .blur(80.dp)
                .graphicsLayer { alpha = 0.45f }
                .background(
                    Brush.radialGradient(
                        colors = listOf(dominant, Color.Transparent),
                        radius = 800f,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                    bottom = WindowInsets.navigationBars.asPaddingValues()
                        .calculateBottomPadding() + 24.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CompanionHeader(
                targetName = uiState.targetDeviceName,
                onBack = onBack,
                ink = ink,
            )

            // Artwork — remote session poster. Box backdrop gives a tonal
            // placeholder while loading or when the session reports no art.
            Box(
                modifier = Modifier
                    .padding(horizontal = 40.dp, vertical = 16.dp)
                    .size(width = 280.dp, height = 280.dp)
                    .clip(ShapeCache.smooth24)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                if (uiState.artworkUri.isNullOrBlank()) {
                    Icon(
                        imageVector = Tabler.Outline.Disc,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(72.dp),
                    )
                } else {
                    val companionCrossfadeMillis = if (com.raulshma.jellyplay.core.ui.components.LocalPerformanceConfig.current.imageCrossfade) imageCrossfadeMillis() else 0
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(uiState.artworkUri)
                            .crossfade(companionCrossfadeMillis)
                            .build(),
                        contentDescription = uiState.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Text(
                text = uiState.title.ifBlank { stringResource(R.string.cast_title) },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = ink,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            uiState.artist.takeIf { it.isNotBlank() }?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = inkSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }

            CompanionSeekRow(
                positionMsFlow = playOn.positionMsFlow,
                durationMsFlow = playOn.durationMsFlow,
                onSeek = playOn::castSeekTo,
                ink = ink,
                inkSecondary = inkSecondary,
            )

            CompanionTransportRow(
                isPlaying = uiState.isPlaying,
                playFocusRequester = playFocusRequester,
                onPlayPause = {
                    if (uiState.isPlaying) playOn.castPause() else playOn.castPlay()
                },
                onSeekBack = {
                    // Click-time reads off the narrow flows — the seek delta
                    // needs the live position, which no longer rides uiState.
                    // The seek row above keeps them subscribed (hot) on this
                    // screen, so `.value` is current.
                    val target = (playOn.positionMsFlow.value - SEEK_BACK_MS).coerceAtLeast(0L)
                    playOn.castSeekTo(target)
                },
                onSeekForward = {
                    val max = playOn.durationMsFlow.value.coerceAtLeast(0L)
                    val target = (playOn.positionMsFlow.value + SEEK_FORWARD_MS).coerceAtMost(max)
                    playOn.castSeekTo(target)
                },
                onPrevious = playOn::castPreviousTrack,
                onNext = playOn::castNextTrack,
                ink = ink,
            )

            CompanionVolumeRow(
                volumeFlow = playOn.volumeFlow,
                onVolume = playOn::setCastVolume,
                ink = ink,
                inkSecondary = inkSecondary,
            )

            CompanionFooter(
                onStop = { playOn.castStop(context) },
                onDisconnect = { playOn.disconnect(context) },
            )
        }
    }
}

@Composable
private fun CompanionHeader(
    targetName: String?,
    onBack: () -> Unit,
    ink: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.focusIndicator(),
        ) {
            Icon(
                imageVector = Tabler.Outline.ArrowLeft,
                contentDescription = stringResource(R.string.media_close),
                tint = ink,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Tabler.Outline.Cast,
                contentDescription = null,
                tint = CastColors.connected,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = targetName?.let { stringResource(R.string.cast_title_to, it) } ?: stringResource(R.string.cast_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = ink,
            )
        }
        // Balance the leading icon so the title stays centred.
        Spacer(Modifier.size(48.dp))
    }
}

@Composable
private fun CompanionSeekRow(
    positionMsFlow: StateFlow<Long>,
    durationMsFlow: StateFlow<Long>,
    onSeek: (Long) -> Unit,
    ink: Color,
    inkSecondary: Color,
) {
    // The ~1 Hz cast position tick is collected at this row — inside
    // [PlayOnCastSeekSlider] for the thumb and here for the time labels —
    // instead of arriving as pre-collected Longs from the screen root, so
    // the per-tick recomposition stays confined to this row (same rule as
    // the video player's CompanionControlBar / ChapterPickerBinder binders).
    // The seek slider itself (collection + drag arbitration) is the shared
    // [PlayOnCastSeekSlider]; the labels read the server position.
    val positionMs by positionMsFlow.collectAsStateWithLifecycle()
    val durationMs by durationMsFlow.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        PlayOnCastSeekSlider(
            positionMsFlow = positionMsFlow,
            durationMsFlow = durationMsFlow,
            onSeek = onSeek,
            colors = companionSliderColors(ink),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDurationMs(positionMs),
                style = MaterialTheme.typography.labelSmall,
                color = inkSecondary,
            )
            Text(
                text = formatDurationMs(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = inkSecondary,
            )
        }
    }
}

@Composable
private fun CompanionTransportRow(
    isPlaying: Boolean,
    playFocusRequester: FocusRequester,
    onPlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    ink: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        IconButton(
            onClick = onPrevious,
            modifier = Modifier.focusIndicator(),
        ) {
            Icon(
                imageVector = Tabler.Outline.PlayerTrackPrev,
                contentDescription = stringResource(R.string.media_previous),
                tint = ink,
                modifier = Modifier.size(28.dp),
            )
        }
        IconButton(
            onClick = onSeekBack,
            modifier = Modifier.focusIndicator(),
        ) {
            Icon(
                imageVector = Tabler.Outline.PlayerSkipBack,
                contentDescription = stringResource(R.string.cast_back_seconds),
                tint = ink,
                modifier = Modifier.size(26.dp),
            )
        }
        FloatingActionButton(
            onClick = onPlayPause,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = CircleShape,
            modifier = Modifier
                .size(64.dp)
                .focusRequester(playFocusRequester)
                .focusIndicator(CircleShape),
        ) {
            Icon(
                imageVector = if (isPlaying) Tabler.Outline.PlayerPause else Tabler.Outline.PlayerPlay,
                contentDescription = if (isPlaying) stringResource(R.string.media_pause) else stringResource(R.string.media_play),
                modifier = Modifier.size(32.dp),
            )
        }
        IconButton(
            onClick = onSeekForward,
            modifier = Modifier.focusIndicator(),
        ) {
            Icon(
                imageVector = Tabler.Outline.PlayerSkipForward,
                contentDescription = stringResource(R.string.cast_forward_seconds),
                tint = ink,
                modifier = Modifier.size(26.dp),
            )
        }
        IconButton(
            onClick = onNext,
            modifier = Modifier.focusIndicator(),
        ) {
            Icon(
                imageVector = Tabler.Outline.PlayerTrackNext,
                contentDescription = stringResource(R.string.media_next),
                tint = ink,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun CompanionVolumeRow(
    volumeFlow: StateFlow<Float>,
    onVolume: (Float) -> Unit,
    ink: Color,
    inkSecondary: Color,
) {
    // Volume rides the same play-state push as the position tick; the flow
    // is collected inside the shared leaf slider below, so volume updates
    // recompose only this row. Same rule as [CompanionSeekRow].
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Tabler.Outline.Volume,
            contentDescription = null,
            tint = inkSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        PlayOnCastVolumeSlider(
            volumeFlow = volumeFlow,
            onVolume = onVolume,
            colors = companionSliderColors(ink),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CompanionFooter(
    onStop: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onStop,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.focusIndicator(CircleShape),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Tabler.Outline.Power,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.media_stop), style = MaterialTheme.typography.labelLarge)
            }
        }
        Surface(
            onClick = onDisconnect,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.focusIndicator(CircleShape),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Tabler.Outline.X,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.media_disconnect), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun companionSliderColors(ink: Color) = SliderDefaults.colors(
    inactiveTrackColor = ink.copy(alpha = 0.3f),
)

private const val SEEK_BACK_MS = 10_000L
private const val SEEK_FORWARD_MS = 30_000L

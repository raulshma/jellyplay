package com.raulshma.jellyplay.feature.music.smartplaylist

import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import com.raulshma.jellyplay.core.ui.components.clearFloatingNav
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.formatDurationMs
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.feature.music.components.TrackRow
import com.raulshma.jellyplay.feature.music.generated.resources.Res
import com.raulshma.jellyplay.feature.music.generated.resources.music_no_tracks_criteria
import com.raulshma.jellyplay.feature.music.generated.resources.music_play_all
import com.raulshma.jellyplay.feature.music.generated.resources.music_smart_playlist
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent

@Composable
fun SmartPlaylistDetailScreen(
    playlistId: String,
    onTrackClick: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: SmartPlaylistsViewModel = koinViewModel(),
) {
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val contentPad = adaptiveInfo.contentPadding(isTv)

    val playlist = viewModel.playlists.find { it.id == playlistId }

    LaunchedEffect(playlistId) {
        if (playlist != null) {
            viewModel.generatePlaylist(playlist)
        }
    }

    // TV focus-on-launch: focus the first track once data arrives so D-pad input lands on content,
    // not the navigation drawer.
    val listFocusRequester = androidx.compose.runtime.remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = viewModel.generatedItems.size,
        tag = "smart_playlist_detail_init",
    )

    JellyPlayScreenScaffold(
        title = if (playlist != null) smartPlaylistDisplayName(playlist) else stringResource(Res.string.music_smart_playlist),
        onBack = onBack,
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
FadeThroughAnimatedContent(
    targetState = when {
        viewModel.isLoading && viewModel.generatedItems.isEmpty() -> "loading"
        viewModel.error != null && viewModel.generatedItems.isEmpty() -> "error"
        viewModel.generatedItems.isEmpty() -> "empty"
        else -> "content"
    },
    label = "smartPlaylist",
) { extracted ->
when (extracted) {
                "loading" -> {
                    ScreenLoadingState()
                }
                "error" -> {
                    ErrorScreen(
                        message = viewModel.error.orEmpty(),
                        onRetry = {
                            if (playlist != null) viewModel.generatePlaylist(playlist)
                        },
                    )
                }
                "empty" -> {
                    ScreenEmptyState(
                        icon = Tabler.Outline.Wand,
                        title = stringResource(Res.string.music_no_tracks_criteria),
                    )
                }
                else -> {
                    val entrance = rememberDetailEntrance()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .detailEntrance(progress = { entrance.value })
                            .tvFocusGroupRestorer()
                            .focusRequester(listFocusRequester),
                        contentPadding = PaddingValues(
                            top = 8.dp,
                            bottom = adaptiveInfo.bottomPadding(isTv) + innerPadding.calculateBottomPadding(),
                            start = contentPad,
                            end = contentPad,
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(viewModel.generatedItems.size, key = { viewModel.generatedItems[it].id }, contentType = { "mediaItem" }) { index ->
                            val track = viewModel.generatedItems[index]
                            // Per-row derived values are remembered per track
                            // id, so a list-wide recomposition (playback state,
                            // scroll-driven slot churn) doesn't recompute the
                            // image-URL assembly and duration render for every
                            // visible row on long playlists.
                            val duration = remember(track.id) {
                                track.runTimeTicks?.let { formatDurationMs(it / 10_000) }
                            }
                            val imageUrl = remember(track, viewModel.artworkUrls) { viewModel.artworkUrls.poster(track) }
                            TrackRow(
                                name = track.name,
                                artist = track.albumArtist,
                                album = track.album,
                                duration = duration,
                                imageUrl = imageUrl,
                                onClick = { viewModel.playAll(index) },
                                blurHash = track.blurHashes.primary,
                            )
                        }
                    }
                }
            }
}

            val firstTrack = viewModel.generatedItems.firstOrNull()
            if (firstTrack != null && !viewModel.isLoading) {
                val playAllFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                ExtendedFloatingActionButton(
                    onClick = { viewModel.playAll() },
                    icon = { Icon(Tabler.Outline.PlayerPlay, contentDescription = null) },
                    text = { Text(stringResource(Res.string.music_play_all)) },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .then(playAllFocusState.focusModifier)
                        .tvFocusIndicator(playAllFocusState, ShapeCache.smooth16)
                        .padding(end = 16.dp)
                        .clearFloatingNav(),
                )
            }
        }
    }
}

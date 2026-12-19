package com.raulshma.jellyplay.feature.music.albumdetail

import androidx.compose.animation.EnterExitState
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import com.raulshma.jellyplay.core.ui.components.DeferredRefreshEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import com.raulshma.jellyplay.feature.music.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import com.raulshma.jellyplay.core.ui.generated.resources.core_delete
import com.raulshma.jellyplay.core.ui.message.asText
import com.raulshma.jellyplay.feature.music.generated.resources.music_add_to_queue
import com.raulshma.jellyplay.feature.music.generated.resources.music_delete_album_downloads_confirm_message
import com.raulshma.jellyplay.feature.music.generated.resources.music_delete_album_downloads_confirm_title
import com.raulshma.jellyplay.feature.music.generated.resources.music_download_album
import com.raulshma.jellyplay.feature.music.generated.resources.music_download_track
import com.raulshma.jellyplay.feature.music.generated.resources.music_instant_mix
import com.raulshma.jellyplay.feature.music.generated.resources.music_play_all
import com.raulshma.jellyplay.feature.music.generated.resources.music_tracks
import androidx.compose.foundation.shape.CircleShape
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.ui.components.CircleBgBackButton
import com.raulshma.jellyplay.core.ui.components.ConfirmState
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.rememberConfirmState
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.artworkTransitionsEnabled
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    albumId: String,
    onTrackClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: AlbumDetailViewModel = koinViewModel(),
) {
    LaunchedEffect(albumId) {
        viewModel.loadAlbum(albumId)
    }

    DeferredRefreshEffect(viewModel.deferredRefresher)

    // Stable resolver ref (MediaDetailScreen's rememberedGetImageUrl idiom, now
    // the tag-aware ArtworkUrls instance) so AlbumDetailContent can skip
    // recomposition while trackDownloads re-emits a fresh Map on every
    // download-progress tick.
    val artworkUrls = viewModel.artworkUrls

    // One collected mix snapshot drives both the isStartingMix progress gate
    // and the first-track navigation one-shot (InstantMixStateHolder fold).
    val mixState by viewModel.mixState.collectAsStateWithLifecycle()

    LaunchedEffect(mixState.firstTrackId) {
        mixState.firstTrackId?.let {
            viewModel.consumeMixEvent()
            onTrackClick(it)
        }
    }

    val trackDownloads by viewModel.trackDownloads.collectAsStateWithLifecycle()
    // TV focus-on-launch: focus the first track once content arrives so D-pad input lands on
    // content, not the navigation drawer.
    val listFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = if (viewModel.isLoading || viewModel.error != null || viewModel.detail == null) 0 else viewModel.tracks.size.coerceAtLeast(1),
        tag = "album_detail_init",
    )

    val tapped = remember(albumId) { SharedArtworkHandoff.peek(albumId) }
    val artwork = tapped?.takeIf { it.sharedElementKey != null && artworkTransitionsEnabled() }
    val detail = viewModel.detail
    val returning = remember(albumId) { detail != null }
    val entering = !returning && artwork != null &&
        LocalAnimatedVisibilityScope.current?.transition?.currentState == EnterExitState.PreEnter
    val contentVisible = detail != null && !entering

    val backgroundColorState = rememberScreenBackgroundColorState()
    val surfaceColor = MaterialTheme.colorScheme.surface
    val headerScrimBrush = remember(surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                surfaceColor.copy(alpha = 0.3f),
                Color.Transparent,
                surfaceColor.copy(alpha = 0.7f),
                surfaceColor,
            )
        )
    }
    val heroUrl = when {
        detail != null -> artworkUrls.backdrop(detail.item).ifBlank {
            artwork?.url ?: artworkUrls.poster(detail.item)
        }
        else -> artwork?.url.orEmpty()
    }
    val sharedHeroModifier = rememberSharedElementModifier(
        key = artwork?.sharedElementKey,
        crossfade = true,
        renderInOverlay = false,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(backgroundColorState.value) }
    ) {
        MediaImage(
            url = heroUrl,
            contentDescription = null,
            blurHash = detail?.item?.blurHashes?.backdrop,
            placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(artwork?.url ?: heroUrl),
            crossfade = artwork == null || artwork.url != heroUrl,
            size = coil3.size.Size(1280, 720),
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .then(sharedHeroModifier),
            contentScale = ContentScale.Crop,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(headerScrimBrush)
        )

        PullToRefreshBox(
            isRefreshing = viewModel.isLoading && detail != null,
            onRefresh = {
                viewModel.refreshAlbum(albumId)
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            FadeThroughAnimatedContent(
                targetState = when {
                    contentVisible -> "content"
                    viewModel.isLoading && detail == null -> "loading"
                    viewModel.error != null && detail == null -> "error"
                    else -> "blank"
                },
                label = "albumDetail",
            ) { extracted ->
                when (extracted) {
                    "loading" -> {
                        ScreenLoadingState()
                    }
                    "error" -> {
                        ErrorScreen(
                            message = viewModel.error?.asText().orEmpty(),
                            onRetry = { viewModel.loadAlbum(albumId) },
                        )
                    }
                    "content" -> {
                        val snapshotDetail = detail ?: return@FadeThroughAnimatedContent
                        AlbumDetailContent(
                            detail = snapshotDetail,
                            tracks = viewModel.tracks,
                            trackDownloads = trackDownloads,
                            onTrackClick = onTrackClick,
                            onPlayAlbum = { tracks, startIndex ->
                                viewModel.playAlbum(tracks, startIndex)
                                tracks.getOrNull(startIndex)?.let { firstTrack ->
                                    onTrackClick(firstTrack.id)
                                }
                            },
                            onAddToQueue = { track -> viewModel.addToQueue(track) },
                            onInstantMix = { viewModel.startInstantMix(albumId) },
                            isStartingMix = mixState.isStarting,
                            onDownloadTrack = { track -> viewModel.downloadTrack(track) },
                            onDownloadAlbum = { viewModel.downloadAlbum() },
                            onDeleteAlbum = { viewModel.deleteAlbumDownloads() },
                            onArtistClick = onArtistClick,
                            listFocusRequester = listFocusRequester,
                        )
                    }
                }
            }
        }

        // No explicit iconColor: the default hero path (white icon + the
        // ArtworkIconScrim chip) keeps the arrow legible over bright artwork,
        // where the surface-based header gradient offers no contrast.
        CircleBgBackButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding(),
        )
    }
}

@Composable
private fun AlbumDetailContent(
    detail: MediaDetail,
    tracks: List<MediaItem>,
    trackDownloads: Map<String, DownloadItem>,
    onTrackClick: (String) -> Unit,
    onPlayAlbum: (List<MediaItem>, Int) -> Unit,
    onAddToQueue: (MediaItem) -> Unit,
    onInstantMix: () -> Unit,
    isStartingMix: Boolean,
    onDownloadTrack: (MediaItem) -> Unit,
    onDownloadAlbum: () -> Unit,
    onDeleteAlbum: () -> Unit,
    onArtistClick: (String) -> Unit,
    listFocusRequester: FocusRequester,
) {
    val item = detail.item

    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val contentPad = adaptiveInfo.contentPadding(isTv)

    val deleteAlbumConfirm = rememberConfirmState()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 250.dp)
                .tvFocusGroupRestorer()
                .focusRequester(listFocusRequester),
            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        ) {
            item {
                Column(modifier = Modifier.padding(horizontal = contentPad)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item.albumArtist?.let { artistName ->
                            val artistId = item.artistItems.firstOrNull()?.id
                            Text(
                                text = artistName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable {
                                    if (artistId != null) onArtistClick(artistId)
                                },
                            )
                        }
                        item.year?.let {
                            Text(
                                text = it.toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    val playAllFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
                    val instantMixFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleHero)
                    val downloadAlbumFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleHero)

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (tracks.isNotEmpty()) {
                                    onPlayAlbum(tracks, 0)
                                }
                            },
                            enabled = tracks.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .then(playAllFocusState.focusModifier)
                                .tvFocusIndicator(playAllFocusState, ShapeCache.smooth12),
                        ) {
                            Icon(Tabler.Outline.PlayerPlay, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(Res.string.music_play_all))
                        }

                        androidx.compose.material3.IconButton(
                            onClick = onInstantMix,
                            enabled = !isStartingMix,
                            modifier = Modifier
                                .then(instantMixFocusState.focusModifier)
                                .tvFocusIndicator(instantMixFocusState, CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                .size(40.dp)
                        ) {
                            if (isStartingMix) {
                                JellyPlayCircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Tabler.Outline.Sparkles,
                                    contentDescription = stringResource(Res.string.music_instant_mix),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        val allDownloaded = remember(tracks, trackDownloads) {
                            tracks.isNotEmpty() && tracks.all { trackDownloads[it.id]?.status == DownloadStatus.COMPLETED }
                        }
                        val anyDownloading = remember(tracks, trackDownloads) {
                            tracks.any { trackDownloads[it.id]?.status == DownloadStatus.DOWNLOADING || trackDownloads[it.id]?.status == DownloadStatus.PENDING }
                        }

                        androidx.compose.material3.IconButton(
                            onClick = {
                                if (allDownloaded) {
                                    deleteAlbumConfirm.request { onDeleteAlbum() }
                                } else {
                                    onDownloadAlbum()
                                }
                            },
                            modifier = Modifier
                                .then(downloadAlbumFocusState.focusModifier)
                                .tvFocusIndicator(downloadAlbumFocusState, CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                .size(40.dp)
                        ) {
                            if (anyDownloading) {
                                JellyPlayCircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = if (allDownloaded) Tabler.Outline.Check else Tabler.Outline.Download,
                                    contentDescription = stringResource(Res.string.music_download_album),
                                    tint = if (allDownloaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    item.overview?.let { overview ->
                        Text(
                            text = overview,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                    }

                    Text(
                        text = stringResource(Res.string.music_tracks),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            itemsIndexed(tracks, key = { _, track -> track.id }, contentType = { _, _ -> "mediaItem" }) { index, track ->
                // Memoize per-track so the click lambdas aren't rebuilt on
                // every recomposition of the visible row.
                val onClick = remember(track.id) { { onTrackClick(track.id) } }
                val onAddToQueue = remember(track.id) { { onAddToQueue(track) } }
                val onDownloadClick = remember(track.id) { { onDownloadTrack(track) } }
                TrackItem(
                    track = track,
                    index = index + 1,
                    downloadItem = trackDownloads[track.id],
                    onClick = onClick,
                    onAddToQueue = onAddToQueue,
                    onDownloadClick = onDownloadClick,
                )
            }

            item {
                Spacer(Modifier.height(32.dp))
            }
        }

        deleteAlbumConfirm.ConfirmDialog(
            title = stringResource(Res.string.music_delete_album_downloads_confirm_title),
            message = stringResource(Res.string.music_delete_album_downloads_confirm_message),
            confirmText = stringResource(CoreUiRes.string.core_delete),
            dismissText = stringResource(CoreUiRes.string.core_cancel),
        )
    }
}

@Composable
private fun TrackItem(
    track: MediaItem,
    index: Int,
    downloadItem: DownloadItem?,
    onClick: () -> Unit,
    onAddToQueue: (() -> Unit)? = null,
    onDownloadClick: (() -> Unit)? = null,
) {
    val tvFocusState = rememberTvFocusState()
    val downloadFocusState = rememberTvFocusState()
    val addToQueueFocusState = rememberTvFocusState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, ShapeCache.smooth8)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$index",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(24.dp),
        )

        // No per-row cover thumb or artist line (V-43): on an album page
        // both repeat the header's art and artist on every row, and the
        // thumb's 48dp + gaps were what truncated long titles here while
        // the queue sheet (no thumb) fit them whole.
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
            // Featuring credits only ("feat. …" in the artist string): a
            // plain album-artist repeat under every title is noise (V-43).
            track.albumArtist
                ?.takeIf { it.contains("feat", ignoreCase = true) }
                ?.let { artist ->
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
        }

        if (onDownloadClick != null) {
            androidx.compose.material3.IconButton(
                onClick = onDownloadClick,
                modifier = Modifier.then(downloadFocusState.focusModifier).tvFocusIndicator(downloadFocusState, CircleShape),
            ) {
                if (downloadItem?.status == DownloadStatus.DOWNLOADING || downloadItem?.status == DownloadStatus.PENDING) {
                    val progressVal = if (downloadItem.totalSizeBytes > 0) {
                        downloadItem.downloadedBytes.toFloat() / downloadItem.totalSizeBytes
                    } else 0f
                    if (progressVal > 0f) {
                        JellyPlayCircularProgressIndicator(
                            progress = { progressVal },
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        JellyPlayCircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    Icon(
                        imageVector = if (downloadItem?.status == DownloadStatus.COMPLETED) Tabler.Outline.Check else Tabler.Outline.Download,
                        contentDescription = stringResource(Res.string.music_download_track),
                        tint = if (downloadItem?.status == DownloadStatus.COMPLETED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (onAddToQueue != null) {
            androidx.compose.material3.IconButton(
                onClick = { onAddToQueue() },
                modifier = Modifier.then(addToQueueFocusState.focusModifier).tvFocusIndicator(addToQueueFocusState, CircleShape),
            ) {
                Icon(
                    Tabler.Outline.Playlist,
                    contentDescription = stringResource(Res.string.music_add_to_queue),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        track.runTimeTicks?.let { ticks ->
            val durationText = remember(ticks) {
                com.raulshma.jellyplay.core.ui.components.formatDurationMs(ticks / 10_000)
            }
            Text(
                text = durationText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

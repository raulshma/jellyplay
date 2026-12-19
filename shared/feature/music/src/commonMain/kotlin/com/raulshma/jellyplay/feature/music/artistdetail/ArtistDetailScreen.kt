package com.raulshma.jellyplay.feature.music.artistdetail

import androidx.compose.animation.EnterExitState
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.raulshma.jellyplay.core.ui.components.DeferredRefreshEffect
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import com.raulshma.jellyplay.feature.music.generated.resources.Res
import com.raulshma.jellyplay.core.ui.message.asText
import com.raulshma.jellyplay.feature.music.generated.resources.music_albums
import com.raulshma.jellyplay.feature.music.generated.resources.music_creating_mix
import com.raulshma.jellyplay.feature.music.generated.resources.music_instant_mix
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.ui.components.CircleBgBackButton
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.artworkTransitionsEnabled
import com.raulshma.jellyplay.core.ui.components.posterSharedElementKey
import com.raulshma.jellyplay.core.ui.components.rememberCardArtwork
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.animation.pressScaleProgressValue
import com.raulshma.jellyplay.core.ui.animation.rememberHoverScale
import com.raulshma.jellyplay.core.ui.animation.rememberPressProgress
import com.raulshma.jellyplay.core.ui.tv.TvFocusableItemRow
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailCardBorder
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    artistId: String,
    onAlbumClick: (String) -> Unit,
    onTrackClick: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: ArtistDetailViewModel = koinViewModel(),
) {
    LaunchedEffect(artistId) {
        viewModel.loadArtist(artistId)
    }

    DeferredRefreshEffect(viewModel.deferredRefresher)

    // One collected mix snapshot drives both the isStartingMix progress gate
    // and the first-track navigation one-shot (InstantMixStateHolder fold).
    val mixState by viewModel.mixState.collectAsStateWithLifecycle()

    LaunchedEffect(mixState.firstTrackId) {
        mixState.firstTrackId?.let {
            viewModel.consumeMixEvent()
            onTrackClick(it)
        }
    }

    val tapped = remember(artistId) { SharedArtworkHandoff.peek(artistId) }
    val artwork = tapped?.takeIf { it.sharedElementKey != null && artworkTransitionsEnabled() }
    val hasContent = viewModel.artistName.isNotEmpty()
    val returning = remember(artistId) { hasContent }
    val entering = !returning && artwork != null &&
        LocalAnimatedVisibilityScope.current?.transition?.currentState == EnterExitState.PreEnter
    val contentVisible = hasContent && !entering

    val adaptiveInfo = LocalAdaptiveInfo.current
    val isExpanded = adaptiveInfo.windowSizeClass != WindowSizeClass.Compact
    val heroHeight = if (adaptiveInfo.isLandscape && isExpanded) 220.dp else 300.dp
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
    val heroUrl = if (hasContent) {
        viewModel.getBackdropUrl(artistId).ifBlank { artwork?.url.orEmpty() }
    } else {
        artwork?.url.orEmpty()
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
            placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(artwork?.url ?: heroUrl),
            crossfade = artwork == null || artwork.url != heroUrl,
            size = coil3.size.Size(1280, 720),
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .then(sharedHeroModifier),
            contentScale = ContentScale.Crop,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .background(headerScrimBrush)
        )

        PullToRefreshBox(
            isRefreshing = viewModel.isLoading && hasContent,
            onRefresh = {
                viewModel.refreshArtist(artistId)
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            FadeThroughAnimatedContent(
                targetState = when {
                    contentVisible -> "content"
                    viewModel.isLoading && !hasContent -> "loading"
                    viewModel.error != null && !hasContent -> "error"
                    else -> "blank"
                },
                label = "artistDetail",
            ) { extracted ->
                when (extracted) {
                    "loading" -> {
                        ScreenLoadingState()
                    }
                    "error" -> {
                        ErrorScreen(
                            message = viewModel.error?.asText().orEmpty(),
                            onRetry = { viewModel.loadArtist(artistId) },
                        )
                    }
                    "content" -> {
                        ArtistDetailContent(
                            artistName = viewModel.artistName,
                            albums = viewModel.albums,
                            artworkUrls = viewModel.artworkUrls,
                            onAlbumClick = onAlbumClick,
                            onInstantMix = { viewModel.startInstantMix(artistId) },
                            isStartingMix = mixState.isStarting,
                            onTrackClick = onTrackClick,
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
private fun ArtistDetailContent(
    artistName: String,
    albums: List<MediaItem>,
    /** The tag-aware artwork resolver — album cards carry the album's own tag. */
    artworkUrls: ArtworkUrls,
    onAlbumClick: (String) -> Unit,
    onInstantMix: () -> Unit,
    isStartingMix: Boolean,
    onTrackClick: (String) -> Unit,
) {
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isExpanded = adaptiveInfo.windowSizeClass != WindowSizeClass.Compact
    val albumCardWidth = if (isExpanded) 180.dp else 150.dp

    Box(modifier = Modifier.fillMaxSize()) {
        if (adaptiveInfo.isLandscape && isExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 180.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.4f)
                        .padding(horizontal = 16.dp)
                ) {
                    androidx.compose.material3.Text(
                        text = artistName,
                        style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(12.dp))
                    InstantMixButton(
                        isStartingMix = isStartingMix,
                        onClick = onInstantMix,
                    )
                    Spacer(Modifier.height(16.dp))
                    if (albums.isNotEmpty()) {
                        androidx.compose.material3.Text(
                            text = stringResource(Res.string.music_albums),
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                TvFocusableItemRow(
                    items = albums,
                    key = { it.id },
                    modifier = Modifier
                        .weight(0.6f)
                        .padding(top = 40.dp),
                    contentType = { _, _ -> "album" },
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) { _, album, itemModifier ->
                    AlbumCard(
                        album = album,
                        imageUrl = artworkUrls.poster(album),
                        onClick = { onAlbumClick(album.id) },
                        cardWidth = albumCardWidth,
                        modifier = itemModifier,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 250.dp)
                    .tvFocusGroupRestorer(),
                contentPadding = WindowInsets.navigationBars.asPaddingValues(),
            ) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        androidx.compose.material3.Text(
                            text = artistName,
                            style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Spacer(Modifier.height(12.dp))

                        InstantMixButton(
                            isStartingMix = isStartingMix,
                            onClick = onInstantMix,
                        )

                        Spacer(Modifier.height(16.dp))

                        if (albums.isNotEmpty()) {
                            androidx.compose.material3.Text(
                                text = stringResource(Res.string.music_albums),
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }

                if (albums.isNotEmpty()) {
                    item {
                        TvFocusableItemRow(
                            items = albums,
                            key = { it.id },
                            contentType = { _, _ -> "album" },
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) { _, album, itemModifier ->
                            AlbumCard(
                                album = album,
                                imageUrl = artworkUrls.poster(album),
                                onClick = { onAlbumClick(album.id) },
                                cardWidth = albumCardWidth,
                                modifier = itemModifier,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }

                item {
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}

@Composable
private fun AlbumCard(
    album: MediaItem,
    imageUrl: String,
    onClick: () -> Unit,
    cardWidth: androidx.compose.ui.unit.Dp = 150.dp,
    modifier: Modifier = Modifier,
) {
    val tvFocusState = rememberTvFocusState()
    val interactionSource = remember { MutableInteractionSource() }
    val motionSuppressed = isMotionSuppressed()
    val pressProgress = rememberPressProgress(
        interactionSource = interactionSource,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
    )
    val hoverScale = rememberHoverScale(interactionSource)
    val clickIndication = if (motionSuppressed) LocalIndication.current else null
    val decodeSize = rememberDpDecodeSize(cardWidth)

    val transitionsEnabled = artworkTransitionsEnabled()
    val artworkKey = remember(album.id, imageUrl, transitionsEnabled) {
        if (transitionsEnabled && imageUrl.isNotBlank()) posterSharedElementKey(album.id) else null
    }
    val artwork = rememberCardArtwork(album.id, artworkKey, imageUrl)
    val sharedModifier = rememberSharedElementModifier(
        key = artwork.activeKey(),
        crossfade = true,
        overlayShape = ShapeCache.smooth8,
    )

    val detailBorder = com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance.current.rememberDetailCardBorder()
    val borderModifier = detailBorder?.let {
        Modifier.border(it, ShapeCache.smooth8)
    } ?: Modifier

    Column(
        modifier = modifier
            .width(cardWidth)
            .then(tvFocusState.focusModifier)
            .tvFocusIndicator(tvFocusState, ShapeCache.smooth8)
            .graphicsLayer {
                val scale = pressScaleProgressValue(
                    pressProgress.value,
                    AnimationTokens.CardPressScale,
                ) * hoverScale.value
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = clickIndication,
                onClick = {
                    artwork.handOff(
                        size = decodeSize,
                        item = album,
                        target = SharedArtworkHandoff.Target.CROSSFADE_POSTER,
                    )
                    onClick()
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(borderModifier)
                .clip(ShapeCache.smooth8),
        ) {
            MediaImage(
                url = imageUrl,
                contentDescription = album.name,
                blurHash = album.blurHashes.primary,
                placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(artwork.returningUrl),
                onDisplayedUrlChanged = if (artworkKey != null) artwork.onDisplayedUrlChanged else null,
                crossfade = false,
                size = decodeSize,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(ShapeCache.smooth8)
                    .then(sharedModifier),
                contentScale = ContentScale.Crop,
            )
        }
        Spacer(Modifier.height(4.dp))
        androidx.compose.material3.Text(
            text = album.name,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
        )
        album.year?.let {
            androidx.compose.material3.Text(
                text = it.toString(),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InstantMixButton(
    isStartingMix: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
    Button(
        onClick = onClick,
        enabled = !isStartingMix,
        modifier = modifier
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, ShapeCache.smooth12),
    ) {
        if (isStartingMix) {
            JellyPlayCircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.size(8.dp))
            Text(stringResource(Res.string.music_creating_mix))
        } else {
            Icon(Tabler.Outline.Sparkles, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(Res.string.music_instant_mix))
        }
    }
}

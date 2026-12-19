package com.raulshma.jellyplay.feature.music.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.PlayerPlay
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.animation.pressScaleProgressValue
import com.raulshma.jellyplay.core.ui.animation.rememberHoverScale
import com.raulshma.jellyplay.core.ui.animation.rememberPressProgress
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.artworkTransitionsEnabled
import com.raulshma.jellyplay.core.ui.components.posterSharedElementKey
import com.raulshma.jellyplay.core.ui.components.rememberCardArtwork
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.music.generated.resources.Res
import com.raulshma.jellyplay.feature.music.generated.resources.music_play
import org.jetbrains.compose.resources.stringResource

@Composable
fun HeartShapeArtistCard(
    artist: MediaItem,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    imageUrl: String,
    modifier: Modifier = Modifier,
) {
    val focusState = rememberTvFocusState()
    val interactionSource = remember { MutableInteractionSource() }
    val playInteractionSource = remember { MutableInteractionSource() }
    val motionSuppressed = isMotionSuppressed()
    val pressProgress = rememberPressProgress(interactionSource)
    val hoverScale = rememberHoverScale(interactionSource)
    val decodeSize = rememberDpDecodeSize(120.dp)

    val transitionsEnabled = artworkTransitionsEnabled()
    val artworkKey = remember(artist.id, imageUrl, transitionsEnabled) {
        if (transitionsEnabled && imageUrl.isNotBlank()) posterSharedElementKey(artist.id) else null
    }
    val artwork = rememberCardArtwork(artist.id, artworkKey, imageUrl)
    val sharedModifier = rememberSharedElementModifier(
        key = artwork.activeKey(),
        crossfade = true,
        overlayShape = cachedHeartShape,
    )
    val clickIndication = if (motionSuppressed) LocalIndication.current else null

    Column(
        modifier = modifier
            .width(140.dp)
            .graphicsLayer {
                val scale = pressScaleProgressValue(
                    pressProgress.value,
                    AnimationTokens.CardPressScale,
                ) * hoverScale.value
                scaleX = scale
                scaleY = scale
            }
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, ShapeCache.smooth20)
            .clip(ShapeCache.smooth20)
            .clickable(
                interactionSource = interactionSource,
                indication = clickIndication,
                onClick = {
                    artwork.handOff(
                        size = decodeSize,
                        item = artist,
                        target = SharedArtworkHandoff.Target.CROSSFADE_POSTER,
                    )
                    onClick()
                }
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(120.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(cachedHeartShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (imageUrl.isNotBlank()) {
                    MediaImage(
                        url = imageUrl,
                        contentDescription = artist.name,
                        blurHash = artist.blurHashes.primary,
                        placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(artwork.returningUrl),
                        onDisplayedUrlChanged = if (artworkKey != null) artwork.onDisplayedUrlChanged else null,
                        crossfade = false,
                        size = decodeSize,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(120.dp)
                            .clip(cachedHeartShape)
                            .then(sharedModifier),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = (-8).dp)
                    .size(36.dp)
                    .pressScale(
                        interactionSource = playInteractionSource,
                        defaultScale = AnimationTokens.IconPressScale,
                    )
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(
                        interactionSource = playInteractionSource,
                        indication = clickIndication,
                        onClick = onPlayClick
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Tabler.Outline.PlayerPlay,
                    contentDescription = stringResource(Res.string.music_play),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(120.dp),
        )
    }
}

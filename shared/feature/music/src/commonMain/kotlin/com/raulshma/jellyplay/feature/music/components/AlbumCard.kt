package com.raulshma.jellyplay.feature.music.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Disc
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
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
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

@Composable
fun AlbumCard(
    itemId: String,
    name: String,
    artist: String?,
    year: Int?,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    blurHash: String? = null,
) {
    val appearance = LocalThemeAppearance.current
    val albumShape = appearance.shape(AppearanceShape.EXTRA_SMALL, ShapeCache.smooth12)
    val tvFocusState = rememberTvFocusState()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val motionSuppressed = isMotionSuppressed()
    val pressProgress = rememberPressProgress(
        interactionSource = interactionSource,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
    )
    val hoverScale = rememberHoverScale(interactionSource)
    val decodeSize = rememberDpDecodeSize(114.dp)

    val transitionsEnabled = artworkTransitionsEnabled()
    val artworkKey = remember(itemId, imageUrl, transitionsEnabled) {
        if (transitionsEnabled && !imageUrl.isNullOrBlank()) posterSharedElementKey(itemId) else null
    }
    val artwork = rememberCardArtwork(itemId, artworkKey, imageUrl.orEmpty())
    val sharedModifier = rememberSharedElementModifier(
        key = artwork.activeKey(),
        crossfade = true,
        overlayShape = albumShape,
    )
    val clickIndication = if (motionSuppressed) LocalIndication.current else null
    val pressOverlayColor = MaterialTheme.colorScheme.onSurface

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(tvFocusState.focusModifier)
            .graphicsLayer {
                val progress = pressProgress.value
                val scale = pressScaleProgressValue(progress, AnimationTokens.CardPressScale) * hoverScale.value
                scaleX = scale
                scaleY = scale
                rotationZ = -1f * progress
            }
            .tvFocusIndicator(tvFocusState, appearance.shape(AppearanceShape.EXTRA_SMALL, ShapeCache.smooth8))
            .clickable(
                interactionSource = interactionSource,
                indication = clickIndication,
                onClick = {
                    artwork.handOff(decodeSize, target = SharedArtworkHandoff.Target.CROSSFADE_POSTER)
                    onClick()
                },
            )
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            val isPeekExpanded = tvFocusState.isFocused || isPressed

            if (!imageUrl.isNullOrBlank()) {
                VinylRecordPeek(
                    isHoveredOrFocused = isPeekExpanded,
                    size = 114.dp,
                    labelColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 4.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(114.dp)
                    .graphicsLayer {
                        val scale = pressScaleProgressValue(
                            pressProgress.value,
                            AnimationTokens.CompactRowPressScale,
                        )
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(albumShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .drawWithContent {
                        drawContent()
                        val alpha = 0.08f * pressProgress.value
                        if (alpha > 0f) {
                            drawRect(color = pressOverlayColor.copy(alpha = alpha), size = size)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (!imageUrl.isNullOrBlank()) {
                    MediaImage(
                        url = imageUrl,
                        contentDescription = name,
                        blurHash = blurHash,
                        placeholderIcon = Tabler.Outline.Disc,
                        placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(artwork.returningUrl),
                        onDisplayedUrlChanged = if (artworkKey != null) artwork.onDisplayedUrlChanged else null,
                        crossfade = false,
                        size = decodeSize,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(albumShape)
                            .then(sharedModifier),
                    )
                } else {
                    Text(
                        text = name.take(2).uppercase(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 8.dp)
                .enableMarqueeOnFocus(focused = tvFocusState.isFocused),
        )

        if (artist != null || year != null) {
            Text(
                text = listOfNotNull(artist, year?.toString()).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

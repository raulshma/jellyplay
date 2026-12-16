package com.raulshma.jellyplay.feature.photos.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.gridCellSize
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.ui.animation.pressScaleTarget
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

/**
 * @param sharedElementKey when set (and both transition scopes are live),
 * the tile image flies into the photo viewer as a shared element — the
 * album-side half of the morph [com.raulshma.jellyplay.feature.photos.PhotoViewerScreen]
 * claims with the same key.
 * @param handoffItemId the photo's id for the tap-time
 * [SharedArtworkHandoff] stash (the tile's exact URL + decode size, so the
 * viewer can paint this tile's cached bitmap from its first frame). Only
 * stashed when [sharedElementKey] is set, mirroring PosterCard.
 */
@Composable
fun PhotoGridCard(
    imageUrl: String?,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    blurHash: String? = null,
    isSelected: Boolean = false,
    sharedElementKey: String? = null,
    handoffItemId: String? = null,
) {
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current
    val decodeSize = rememberDpDecodeSize(
        width = adaptiveInfo.gridCellSize(isTv),
        maxPx = 384,
    )
    val tvFocusState = rememberTvFocusState()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val baseScale by animateFloatAsState(
        targetValue = pressScaleTarget(isPressed = isPressed, defaultScale = AnimationTokens.CardPressScale),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "photoGridScale",
    )
    val scale by animateFloatAsState(
        targetValue = baseScale * tvFocusState.scale,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "photoGridCombinedScale",
    )

    // Shared-element modifier for the tile image (null scope/posture → plain
    // Modifier, unchanged rendering — see rememberSharedElementModifier).
    val sharedModifier = rememberSharedElementModifier(sharedElementKey)
    // Tap-time artwork handoff (PosterCard precedent): stash this tile's
    // exact URL + decode size so the viewer paints the cached bitmap during
    // the flight. Remembered so the clickable's gesture detector is not
    // restarted on every recomposition.
    val handoffClick = remember(handoffItemId, sharedElementKey, imageUrl, decodeSize, onClick) {
        {
            if (sharedElementKey != null && handoffItemId != null && !imageUrl.isNullOrBlank()) {
                SharedArtworkHandoff.put(
                    handoffItemId,
                    SharedArtworkHandoff.Entry(url = imageUrl, decodeSize = decodeSize),
                )
            }
            onClick()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .then(tvFocusState.focusModifier)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .tvFocusIndicator(tvFocusState, ShapeCache.smooth8)
            .clip(ShapeCache.smooth8)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = handoffClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )

        if (imageUrl != null) {
            MediaImage(
                url = imageUrl,
                contentDescription = contentDescription,
                blurHash = blurHash,
                contentScale = ContentScale.Crop,
                size = decodeSize,
                modifier = Modifier.fillMaxSize().then(sharedModifier),
            )
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(ShapeCache.smooth8)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
            )
        }

        if (isPressed) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            )
        }
    }
}

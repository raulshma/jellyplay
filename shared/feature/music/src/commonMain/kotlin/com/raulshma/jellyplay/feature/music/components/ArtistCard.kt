package com.raulshma.jellyplay.feature.music.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.User
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.FancyTransitionEasing
import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens
import com.raulshma.jellyplay.core.designsystem.theme.loopTweenSpec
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
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.image.rowCardDecodeSize
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

@Composable
fun ArtistCard(
    itemId: String,
    name: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    blurHash: String? = null,
) {
    val motionSuppressed = isMotionSuppressed()
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleHero)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressProgress = rememberPressProgress(
        interactionSource = interactionSource,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
    )
    val hoverScale = rememberHoverScale(interactionSource)
    val decodeSize = rowCardDecodeSize(width = 360, aspectRatio = 1f)

    val transitionsEnabled = artworkTransitionsEnabled()
    val artworkKey = remember(itemId, imageUrl, transitionsEnabled) {
        if (transitionsEnabled && !imageUrl.isNullOrBlank()) posterSharedElementKey(itemId) else null
    }
    val artwork = rememberCardArtwork(itemId, artworkKey, imageUrl.orEmpty())
    val sharedModifier = rememberSharedElementModifier(
        key = artwork.activeKey(),
        crossfade = true,
        overlayShape = CircleShape,
    )
    val clickIndication = if (motionSuppressed) LocalIndication.current else null
    val pressOverlayColor = MaterialTheme.colorScheme.onSurface

    val ringRotationState: State<Float>?
    val ringPulseState: State<Float>?
    val ringActive = isPressed || tvFocusState.isFocused
    if (!motionSuppressed && ringActive) {
        val ringTransition = rememberInfiniteTransition(label = "artist_ring")
        ringRotationState = ringTransition.animateFloat(
            initialValue = 0f,
            targetValue = if (isPressed) 360f else 0f,
            animationSpec = infiniteRepeatable(
                animation = loopTweenSpec(LoopMotionTokens.ARTIST_CARD_DRIFT_MILLIS, LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rotation"
        )
        ringPulseState = ringTransition.animateFloat(
            initialValue = 2.dp.value,
            targetValue = 3.5.dp.value,
            animationSpec = infiniteRepeatable(
                animation = loopTweenSpec(LoopMotionTokens.ARTIST_CARD_PULSE_MILLIS, FancyTransitionEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse"
        )
    } else {
        ringRotationState = null
        ringPulseState = null
    }
    val restingRingRotation = 0f
    val restingRingPulse = 2.dp.value

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(tvFocusState.focusModifier)
            .graphicsLayer {
                val progress = pressProgress.value
                val scale = pressScaleProgressValue(progress, AnimationTokens.CardPressScale) * hoverScale.value
                scaleX = scale
                scaleY = scale
                rotationZ = -2f * progress
            }
            .tvFocusIndicator(tvFocusState, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = clickIndication,
                onClick = {
                    artwork.handOff(decodeSize, target = SharedArtworkHandoff.Target.CROSSFADE_POSTER)
                    onClick()
                },
            )
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val primaryColor = MaterialTheme.colorScheme.primary
        val secondaryColor = MaterialTheme.colorScheme.secondary
        val tertiaryColor = MaterialTheme.colorScheme.tertiary

        val ringBrush = remember(primaryColor, secondaryColor, tertiaryColor) {
            Brush.sweepGradient(
                colors = listOf(primaryColor, secondaryColor, tertiaryColor, primaryColor)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .padding(6.dp)
                .graphicsLayer {
                    val scale = pressScaleProgressValue(
                        pressProgress.value,
                        AnimationTokens.PressExpandScale,
                    )
                    scaleX = scale
                    scaleY = scale
                }
                .drawBehind {
                    val ringRotation = ringRotationState?.value ?: restingRingRotation
                    val ringPulse = ringPulseState?.value ?: restingRingPulse
                    rotate(ringRotation) {
                        drawCircle(
                            brush = ringBrush,
                            radius = size.minDimension / 2f + 4.dp.toPx(),
                            style = Stroke(width = ringPulse.dp.toPx())
                        )
                    }
                }
                .clip(CircleShape)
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
                    placeholderIcon = Tabler.Outline.User,
                    placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(artwork.returningUrl),
                    onDisplayedUrlChanged = if (artworkKey != null) artwork.onDisplayedUrlChanged else null,
                    crossfade = false,
                    size = decodeSize,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(CircleShape)
                        .then(sharedModifier),
                )
            } else {
                Text(
                    text = name.take(1).uppercase(),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
    }
}

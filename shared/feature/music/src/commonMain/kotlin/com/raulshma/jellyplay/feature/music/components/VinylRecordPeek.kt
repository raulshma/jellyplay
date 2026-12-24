package com.raulshma.jellyplay.feature.music.components

import com.raulshma.jellyplay.core.designsystem.theme.loopTweenSpec

import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed

@Composable
fun VinylRecordPeek(
    isHoveredOrFocused: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    labelColor: Color = MaterialTheme.colorScheme.primary,
) {
    val motionSuppressed = isMotionSuppressed()
    val slideFraction = animateFloatAsState(
        targetValue = if (!motionSuppressed && isHoveredOrFocused) 0.35f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "vinylSlide"
    )
    val slideDistancePx = with(LocalDensity.current) { size.toPx() }
    val rotationState = if (!motionSuppressed && isHoveredOrFocused) {
        rememberInfiniteTransition(label = "vinylRotationTransition").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = loopTweenSpec(LoopMotionTokens.VINYL_ROTATION_MILLIS, LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vinylRotation"
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val slide = slideFraction.value
                translationX = slideDistancePx * slide
                rotationZ = if (slide > 0.05f) rotationState?.value ?: 0f else 0f
            }
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        contentAlignment = Alignment.Center
    ) {
        val grooveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.toPx() / 2f, size.toPx() / 2f)
            val maxRadius = size.toPx() / 2f

            val grooveSpacing = 12f
            var currentRadius = maxRadius - 10f
            while (currentRadius > maxRadius * 0.42f) {
                drawCircle(
                    color = grooveColor,
                    radius = currentRadius,
                    center = center,
                    style = Stroke(width = 1f)
                )
                currentRadius -= grooveSpacing
            }
        }

        Box(
            modifier = Modifier
                .size(size * 0.35f)
                .clip(CircleShape)
                .background(labelColor),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(size * 0.08f)
                    .clip(CircleShape)
                    .background(Color.Black)
            )
        }
    }
}

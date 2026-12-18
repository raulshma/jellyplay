package com.raulshma.jellyplay.screensaver

import com.raulshma.jellyplay.core.designsystem.theme.loopTweenSpec

import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.raulshma.jellyplay.core.designsystem.theme.imageCrossfadeMillis
import kotlin.random.Random

data class KenBurnsTransform(
    val scaleFrom: Float,
    val scaleTo: Float,
    val panFromX: Float,
    val panToX: Float,
    val panFromY: Float,
    val panToY: Float,
) {
    companion object {
        fun random(): KenBurnsTransform {
            val scaleTo = Random.nextFloat() * 0.15f + 1.05f
            return KenBurnsTransform(
                scaleFrom = 1f,
                scaleTo = scaleTo,
                panFromX = Random.nextFloat() * 0.1f - 0.05f,
                panToX = Random.nextFloat() * 0.1f - 0.05f,
                panFromY = Random.nextFloat() * 0.1f - 0.05f,
                panToY = Random.nextFloat() * 0.1f - 0.05f,
            )
        }
    }
}

@Composable
fun KenBurnsImage(
    imageUrl: String,
    durationMs: Long,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val transform = remember(imageUrl) { KenBurnsTransform.random() }

    // Build the ImageRequest once per imageUrl. Previously this was constructed
    // inline in the composable body, so the per-frame `progress` recomposition
    // (driven by rememberInfiniteTransition at ~60 Hz) rebuilt thousands of
    // short-lived ImageRequest/Size/data-wrapper objects per minute while the
    // screensaver was active. Coil dedupes by URL, so the rebuild was wasted.
    val context = LocalContext.current
    val screensaverMotion = com.raulshma.jellyplay.core.ui.components.LocalPerformanceConfig.current.screensaverMotion
    // Crossfade folds like the pan/zoom (DreamSlideshow parity): the
    // screensaver-motion row and the reduced posture both snap it.
    val crossfadeMillis = if (com.raulshma.jellyplay.core.ui.components.LocalPerformanceConfig.current.imageCrossfade && screensaverMotion) imageCrossfadeMillis() else 0
    val imageRequest = remember(imageUrl, crossfadeMillis) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(1920, 1080)
            .crossfade(crossfadeMillis)
            .build()
    }

    // The resolved posture's screensaver-motion row gates the pan/zoom (the
    // dream service provides LocalPerformanceConfig beside the motion locals —
    // it composes OUTSIDE JellyPlayPreferenceTheme, so without that provision
    // the locals would silently read their defaults). The reduced-motion leg
    // stays as the accessibility arm.
    val reducedMotion = com.raulshma.jellyplay.core.ui.components.LocalReducedMotion.current
    if (enabled && screensaverMotion && !reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "kenBurns")
        val progress by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = loopTweenSpec(
                    durationMs.toInt(),
                    LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "kenBurnsProgress",
        )

        val scale = transform.scaleFrom + (transform.scaleTo - transform.scaleFrom) * progress
        val panX = transform.panFromX + (transform.panToX - transform.panFromX) * progress
        val panY = transform.panFromY + (transform.panToY - transform.panFromY) * progress

        Box(
            modifier = modifier
                .fillMaxSize()
                .clipToBounds()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = size.width * panX
                    translationY = size.height * panY
                },
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        AsyncImage(
            model = imageRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxSize(),
        )
    }
}

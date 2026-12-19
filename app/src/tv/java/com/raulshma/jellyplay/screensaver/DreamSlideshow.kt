package com.raulshma.jellyplay.screensaver

import androidx.compose.animation.core.FastOutSlowInEasing

import com.raulshma.jellyplay.core.designsystem.theme.fadeTweenSpec

import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MotionScheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.datastore.screensaver.MAX_DREAM_DIM_PERCENT
import com.raulshma.jellyplay.core.model.DreamImage
import com.raulshma.jellyplay.core.model.DreamImageCategory
import com.raulshma.jellyplay.core.model.DreamTransitionStyle
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import kotlinx.coroutines.delay
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*

@Composable
fun DreamSlideshow(
    images: List<DreamImage>,
    intervalMs: Long,
    kenBurnsEnabled: Boolean,
    transitionStyle: DreamTransitionStyle,
    showTitle: Boolean,
    dimAfterMs: Long,
    dimPercent: Int,
    modifier: Modifier = Modifier,
) {
    // One advance machine keyed on the payload size (DECLARED FIX — cold
    // path): the payload arrives via the dream service's async fetch, so the
    // first composition always renders empty; keying the reset AND the
    // advance loop on [images.size] means the fetch's 0 → N transition
    // restarts the effect and STARTS the cadence. The former shape keyed the
    // loop on a never-written `isAnimating` flag: its coroutine completed
    // against the empty first frame and was never restarted — the dream was
    // pinned to images[0] on the normal cold path. `isAnimating` had zero
    // writers (grep-verified) and is deleted, not migrated: a flag with a
    // reader and no writer is worse than flag soup (the recorded
    // AuthViewModel.isLoading rule). Once images exist, the cadence (one
    // advance per intervalMs) and the reset-on-size-change behavior are
    // unchanged.
    val advancer = remember { DreamSlideshowAdvancer(intervalMs) }
    LaunchedEffect(images.size) {
        advancer.run(images.size)
    }

    // The dim scrim's timer runs on slideshow runtime; any wake tears the
    // whole dream down, so there is no un-dim path.
    val dimState = remember(dimAfterMs) { DreamDimState(dimAfterMs) }
    LaunchedEffect(dimState) {
        dimState.run()
    }

    // Capture in composable scope; AnimatedContent's transitionSpec is not composable.
    val motionScheme = MaterialTheme.motionScheme
    // The resolved posture's screensaver-motion row + the reduced-motion fold
    // (the dream service provides LocalPerformanceConfig beside the motion
    // locals — it composes OUTSIDE JellyPlayPreferenceTheme): either arm
    // collapses the slide/crossfade to a near-instant cut.
    val screensaverMotion = com.raulshma.jellyplay.core.ui.components.LocalPerformanceConfig.current.screensaverMotion
    val reducedMotion = com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed()

    Box(modifier = modifier.fillMaxSize()) {
        if (images.isEmpty()) {
            DreamEmptyState()
        } else {
            AnimatedContent(
                targetState = advancer.currentIndex,
                transitionSpec = {
                    // Under the reduced-motion fold or a suppressed
                    // screensaver-motion row, collapse to a near-instant cut.
                    val effectiveStyle = if (reducedMotion || !screensaverMotion) {
                        DreamTransitionStyle.NONE
                    } else {
                        transitionStyle
                    }
                    transitionSpecFor(effectiveStyle, motionScheme)
                },
                label = "dreamSlideshow",
            ) { index ->
                val image = images[index % images.size]
                KenBurnsImage(
                    imageUrl = image.imageUrl,
                    durationMs = intervalMs,
                    enabled = kenBurnsEnabled,
                )
            }

            if (showTitle) {
                val currentImage = images[advancer.currentIndex % images.size]
                DreamTitleOverlay(
                    image = currentImage,
                    animateTitle = !(reducedMotion || !screensaverMotion),
                )
            }
        }

        // The dim scrim sits over the whole dream view (content keeps running
        // beneath) and crossfades in after the dim delay. Under the
        // suppression fold (or a suppressed screensaver-motion row) the
        // crossfade collapses to an instant cut, matching the slide style.
        val dimCrossfadeMillis = if (reducedMotion || !screensaverMotion) {
            0
        } else {
            LoopMotionTokens.DREAM_DIM_CROSSFADE_MILLIS
        }
        AnimatedVisibility(
            visible = dimState.isActive,
            enter = fadeIn(animationSpec = fadeTweenSpec(motionScheme, dimCrossfadeMillis, FastOutSlowInEasing)),
            exit = fadeOut(animationSpec = fadeTweenSpec(motionScheme, dimCrossfadeMillis, FastOutSlowInEasing)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dimPercent.coerceIn(0, MAX_DREAM_DIM_PERCENT) / 100f)),
            )
        }
    }
}

/**
 * The dim-scrim timing state: arms a timer for [dimAfterMs] of slideshow
 * runtime, then flips [isActive] — the scrim the composable crossfades in.
 * A 0 [dimAfterMs] is off (never activates). Pure coroutines over Compose
 * state so the virtual-time test can drive it with no Android fixtures.
 */
internal class DreamDimState(private val dimAfterMs: Long) {
    var isActive: Boolean by mutableStateOf(false)
        private set

    suspend fun run() {
        isActive = false
        if (dimAfterMs > 0) {
            delay(dimAfterMs)
            isActive = true
        }
    }
}

/**
 * The slideshow advance machine (the [DreamDimState] pattern: pure
 * coroutines over Compose state so the virtual-time test can drive it with
 * no Android fixtures): owns the cursor, resets it on every (re)start, and
 * advances one frame per [intervalMs] with wraparound while the payload is
 * non-empty. The caller keys ONE LaunchedEffect on the payload size and runs
 * [run] — restarting on the async fetch's 0 → N transition is what keeps the
 * cadence alive across the empty first frame (see the composable's DECLARED
 * FIX note). The interval is captured at machine creation (the pre-fix loop
 * froze its first composition's intervalMs the same way), while the payload
 * size is read per (re)start.
 */
internal class DreamSlideshowAdvancer(private val intervalMs: Long) {
    var currentIndex: Int by mutableIntStateOf(0)
        private set

    suspend fun run(imageCount: Int) {
        currentIndex = 0
        while (imageCount > 0) {
            delay(intervalMs)
            currentIndex = (currentIndex + 1) % imageCount
        }
    }
}

/** The dim scrim's crossfade duration — slow enough to read as a fade, not a cut. */

// Constant inputs, so the title scrim isn't re-allocated on every slideshow advance.
private val DreamTitleScrimBrush = Brush.verticalGradient(
    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)),
)

@Composable
private fun DreamTitleOverlay(
    image: DreamImage,
    animateTitle: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentAlignment = Alignment.BottomStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .background(DreamTitleScrimBrush),
        )
        if (animateTitle) {
            FadeThroughAnimatedContent(
                targetState = image,
                contentKey = { it.itemId },
                modifier = Modifier.align(Alignment.BottomStart),
                label = "dreamTitle",
            ) { frame ->
                DreamTitleContent(frame)
            }
        } else {
            DreamTitleContent(image, Modifier.align(Alignment.BottomStart))
        }
    }
}

@Composable
private fun DreamTitleContent(
    image: DreamImage,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = dreamCategoryLabel(image.type).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
        )
        Text(
            text = image.title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 2,
        )
    }
}

private fun dreamCategoryLabel(category: DreamImageCategory): String = when (category) {
    DreamImageCategory.MOVIES -> "Movie"
    DreamImageCategory.SERIES -> "TV Show"
    DreamImageCategory.MUSIC -> "Music"
    DreamImageCategory.PHOTOS -> "Photos"
}

@Composable
private fun DreamEmptyState() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Tabler.Outline.Movie,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Text(
                text = "JellyPlay",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun AnimatedContentTransitionScope<Int>.transitionSpecFor(
    style: DreamTransitionStyle,
    motionScheme: MotionScheme,
): ContentTransform {
    val slowEffects = motionScheme.slowEffectsSpec<Float>()
    val fastEffects = motionScheme.fastEffectsSpec<Float>()
    val slowSlide = motionScheme.slowSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    return when (style) {
        DreamTransitionStyle.CROSSFADE -> fadeIn(animationSpec = slowEffects) togetherWith
            fadeOut(animationSpec = slowEffects)
        DreamTransitionStyle.SLIDE -> (
            slideInHorizontally(
                animationSpec = slowSlide,
                initialOffsetX = { it },
            ) + fadeIn(animationSpec = motionScheme.defaultEffectsSpec())
            ) togetherWith (
            slideOutHorizontally(
                animationSpec = slowSlide,
                targetOffsetX = { -it },
            ) + fadeOut(animationSpec = motionScheme.defaultEffectsSpec())
            )
        DreamTransitionStyle.NONE -> fadeIn(animationSpec = fastEffects) togetherWith
            fadeOut(animationSpec = fastEffects)
    }
}

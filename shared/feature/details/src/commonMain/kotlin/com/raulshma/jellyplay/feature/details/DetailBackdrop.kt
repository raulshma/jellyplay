package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.InScreenTransitionTokens
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.size.Size as CoilSize
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode

/**
 * How BOOK items (which ship no 16:9 backdrop — their one asset is the
 * portrait cover) render the hero band:
 *  - [NONE] — non-book items; the hero shows the 16:9 backdrop.
 *  - [BLURRED] — the cover over-scaled 1.25× and blurred 28dp (the book-app
 *    hero on tablet/TV/desktop, where the poster card also shows).
 *  - [SHARP] — the cover cropped edge-to-edge with no blur (compact phones,
 *    where the hero replaces the poster card entirely).
 */
internal enum class BookCoverHero {
    NONE,
    BLURRED,
    SHARP,
}

/**
 * Caches a gradient [Brush] keyed solely on [Color], avoiding allocations when
 * background colour animates without recomposing the backdrop tree.
 */
private class ColorScrimBrushCache {
    private var cachedColor: Color = Color.Unspecified
    private var cachedBrush: Brush? = null

    inline fun getOrBuild(color: Color, build: (Color) -> Brush): Brush {
        val existing = cachedBrush
        if (existing != null && cachedColor == color) return existing
        return build(color).also {
            cachedColor = color
            cachedBrush = it
        }
    }
}

/**
 * The full-bleed parallax backdrop behind the detail content: animated image
 * swap on item change, an optional muted autoplay trailer, and the scrim
 * gradient that fades the backdrop into the body background.
 */
@Composable
internal fun DetailBackdrop(
    targetBackdropId: String,
    backdropBlurHash: String?,
    getBackdropUrl: (String) -> String,
    trailers: List<DetailUiState.TrailerEntry>,
    preferences: DetailPreferences,
    scrollState: DetailScrollState,
    modifier: Modifier = Modifier,
    /**
     * List-card backdrop URL matching the Home wide-row request (`maxWidth = 960`)
     * for [rememberMediaImageMemoryCacheKey]. Defaults to [getBackdropUrl].
     */
    getPlaceholderBackdropUrl: (String) -> String = getBackdropUrl,
    /**
     * On-disk backdrop path for the current item (DetailAssets.backdropPath).
     * Preferred over the server [getBackdropUrl] so a LOCAL origin renders
     * without a network round-trip. Null for REMOTE (behavior unchanged).
     */
    localBackdropPath: String? = null,
    coverHero: BookCoverHero = BookCoverHero.NONE,
    /**
     * The resolved server ThemeVideo stream URL (the `themeVideo`
     * enrichment's write; null = none resolved). When present — and the
     * platform can render ambient video — it is preferred OVER the YouTube
     * embed (the muted ExoPlayer surface degrades to the static backdrop on
     * desktop, where the URL is simply never fetched).
     */
    themeVideoStreamUrl: String? = null,
    /**
     * The play-target focus port (DetailContent provides the instance
     * the Play button writes). Null = no gating wired — the non-gated
     * posture, so a call site that never heard of the port keeps today's
     * immediate mount.
     */
    trailerFocusPreview: TrailerFocusPreviewState? = null,
    /**
     * Holds the ambient trailer/theme-video mount while an overlay (the
     * options menu) is up (V-29): the hero must not change its artwork
     * behind a panel the user is reading. The mount resumes on dismiss.
     */
    suppressAmbientPreview: Boolean = false,
    handoff: SharedArtworkHandoff.Entry? = null,
) {
    val baseBackdropHeight = scrollState.baseBackdropHeight
    val backdropHeight = scrollState.backdropHeight
    // Capture the State refs once so the graphicsLayer/drawBehind lambdas read
    // snapshot state *inside* the lambda. This defers invalidation to the draw
    // phase only — the backdrop subtree is NOT recomposed every scroll frame.
    val scrollOffsetState = scrollState.scrollOffsetState
    val scrollFractionState = scrollState.scrollFractionState
    val backgroundColorState = scrollState.backgroundColorState

    val trailerPick = remember(trailers, preferences.preferLocalTrailers) {
        pickBackdropTrailerEntry(trailers, preferences.preferLocalTrailers)
    }
    val trailerVideo = (trailerPick as? DetailUiState.TrailerEntry.Remote)?.video
    var autoplayEmbedFailed by remember(targetBackdropId) { mutableStateOf(false) }

    val isTv = LocalTvMode.current
    val windowVisible = rememberWindowVisible()
    val mountPreview = !suppressAmbientPreview && trailerPreviewShouldMount(
        trailerAutoplayEnabled = preferences.trailerAutoplay,
        focusPreviewEnabled = preferences.trailerPreviewOnFocus,
        isTv = isTv,
        playTargetFocused = trailerFocusPreview?.playTargetFocused ?: false,
        windowVisible = windowVisible,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(backdropHeight)
            // Clip the scaled artwork to this band: the parallax zoom and the
            // swap scale-in grow the image past its bounds (center-scaled),
            // and unclipped it bled sideways over the tablet navigation rail
            // beside the content column.
            .clipToBounds()
            .drawBehind { drawRect(backgroundColorState.value) }
            .graphicsLayer {
                if (preferences.backdropParallax) {
                    val scrollOffset = scrollOffsetState.value
                    translationY = -scrollOffset * 0.5f
                }
                alpha = 1f - (scrollFractionState.value * 0.8f)
            },
    ) {
        // Keep ONE target outside the id swap (episode → parent series).
        // Its image shares the card's animated crop, but stays in place under
        // the scrims, poster and app bar, inheriting the screen's fade. Only
        // the outgoing/incoming tile needs to escape its row into the overlay.
        val sharedBackdrop = rememberSharedElementModifier(
            key = handoff?.sharedElementKey,
            crossfade = true,
            renderInOverlay = false,
        )

        // Capture in composable scope; AnimatedContent's transitionSpec is not composable.
        val backdropFadeIn = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val backdropScaleIn = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        val backdropFadeOut = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        val backdropScaleOut = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

        AnimatedContent(
            targetState = targetBackdropId,
            modifier = Modifier.fillMaxSize().then(sharedBackdrop),
            contentAlignment = Alignment.Center,
            transitionSpec = {
                fadeIn(
                    animationSpec = backdropFadeIn,
                ) + scaleIn(
                    initialScale = InScreenTransitionTokens.BACKDROP_ENTER_SCALE,
                    animationSpec = backdropScaleIn,
                ) togetherWith fadeOut(
                    animationSpec = backdropFadeOut,
                ) + scaleOut(
                    targetScale = InScreenTransitionTokens.BACKDROP_EXIT_SCALE,
                    animationSpec = backdropScaleOut,
                )
            },
            label = "detailBackdrop",
        ) { backdropId ->
            val backdropModifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val parallaxScale = if (preferences.backdropParallax) {
                        1f + (scrollOffsetState.value * 0.001f).coerceAtLeast(0f)
                    } else {
                        1f
                    }
                    // Blur mode over-scales so the blur edges never show.
                    val coverBoost = if (coverHero == BookCoverHero.BLURRED) 1.25f else 1f
                    scaleX = parallaxScale * coverBoost
                    scaleY = parallaxScale * coverBoost
                }
            MediaImage(
                url = localBackdropPath ?: getBackdropUrl(backdropId),
                contentDescription = null,
                blurHash = backdropBlurHash,
                placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(
                    url = localBackdropPath ?: getPlaceholderBackdropUrl(backdropId),
                ),
                modifier = backdropModifier.then(
                    if (coverHero == BookCoverHero.BLURRED) Modifier.blur(28.dp)
                    else Modifier,
                ),
                contentScale = ContentScale.Crop,
                crossfade = true,
                size = CoilSize(
                    preferences.backdropResolution.decodeWidth,
                    preferences.backdropResolution.decodeHeight,
                ),
            )
        }

        if (mountPreview) {
            val themeVideoUrl = themeVideoStreamUrl
            val trailerKey = trailerVideo?.key
            when {
                themeVideoUrl != null ->
                    AmbientThemeVideoSurface(
                        url = themeVideoUrl,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val scale = 1f + (scrollOffsetState.value * 0.001f).coerceAtLeast(0f)
                                scaleX = scale
                                scaleY = scale
                            },
                    )

                trailerVideo != null && trailerKey != null && !autoplayEmbedFailed ->
                    InlineTrailerPlayerHost(
                        videoKey = trailerKey,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val scale = 1f + (scrollOffsetState.value * 0.001f).coerceAtLeast(0f)
                                scaleX = scale
                                scaleY = scale
                            },
                        muted = true,
                        showControls = false,
                        autoplay = true,
                        focusable = false,
                        cropToFill = true,
                        onEmbedFailed = { autoplayEmbedFailed = true },
                    )
            }
        }

        val backdropDim = com.raulshma.jellyplay.core.ui.components.LocalBackdropDim.current
        val fadeSpanFraction = remember(backdropHeight, baseBackdropHeight) {
            val fadeSpan = (backdropHeight - (baseBackdropHeight - 200.dp)).coerceAtLeast(0.dp)
            if (backdropHeight > 0.dp) (fadeSpan / backdropHeight).coerceIn(0f, 1f) else 0.5f
        }
        val bottomScrimCache = remember(backdropDim.multiplier, fadeSpanFraction) {
            ColorScrimBrushCache()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val backgroundColor = backgroundColorState.value
                    val dim = backdropDim.multiplier
                    val scrimBrush = bottomScrimCache.getOrBuild(backgroundColor) { color ->
                        val startStop = (1f - fadeSpanFraction).coerceIn(0f, 1f)
                        val span = 1f - startStop
                        Brush.verticalGradient(
                            startStop to Color.Transparent,
                            (startStop + span / 3f) to color.copy(alpha = (0.4f * dim).coerceIn(0f, 1f)),
                            (startStop + span * 2f / 3f) to color.copy(alpha = (0.9f * dim).coerceIn(0f, 1f)),
                            1f to color,
                        )
                    }
                    drawRect(brush = scrimBrush)
                },
        )

        // Top-edge scrim behind the status bar.
        val topScrimCache = remember { ColorScrimBrushCache() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .drawBehind {
                    val topScrimBrush = topScrimCache.getOrBuild(backgroundColorState.value) { color ->
                        Brush.verticalGradient(
                            colors = listOf(
                                color.copy(alpha = 0.45f),
                                Color.Transparent,
                            ),
                        )
                    }
                    drawRect(brush = topScrimBrush)
                },
        )
    }
}

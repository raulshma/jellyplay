package com.raulshma.jellyplay.feature.details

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.size.Size as CoilSize
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.image.rowCardDecodeSize
import com.raulshma.jellyplay.core.ui.image.wideCardDecodeSize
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
 * The full-bleed parallax backdrop behind the detail content: animated image
 * swap on item change, an optional muted autoplay trailer, and the scrim
 * gradient that fades the backdrop into the body background.
 *
 * Extracted verbatim from the former `DetailContent` in `MediaDetailScreen.kt`;
 * behaviour is identical.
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
) {
    val baseBackdropHeight = scrollState.baseBackdropHeight
    val backdropHeight = scrollState.backdropHeight
    // Capture the State refs once so the graphicsLayer/drawBehind lambdas read
    // snapshot state *inside* the lambda. This defers invalidation to the draw
    // phase only — the backdrop subtree is NOT recomposed every scroll frame.
    val scrollOffsetState = scrollState.scrollOffsetState
    val scrollFractionState = scrollState.scrollFractionState
    val backgroundColorState = scrollState.backgroundColorState

    // The autoplay pick runs over the MERGED trailer list. With
    // `preferLocalTrailers` on, a local clip wins the pick — but only the
    // pick: the embed below is the WebView YouTube mount and cannot play a
    // local file, and the ThemeVideo mount below takes only the server
    // ThemeVideo clip, so a Local pick leaves the hero on the backdrop image
    // (mounting local file clips stays with the later video-hero batch).
    // Off (or no local) → the historical YouTube trailer/teaser rule.
    val trailerPick = remember(trailers, preferences.preferLocalTrailers) {
        pickBackdropTrailerEntry(trailers, preferences.preferLocalTrailers)
    }
    val trailerVideo = (trailerPick as? DetailUiState.TrailerEntry.Remote)?.video
    var autoplayEmbedFailed by remember(targetBackdropId) { mutableStateOf(false) }

    // The focus-gated mount decision (a no-op off TV — the pure
    // machine mounts immediately whenever `trailerAutoplay` holds and the
    // focus-preview semantic is not gating). The port being absent counts
    // as NOT focus-gated: an unwired call site keeps today's mount.
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current
    val placeholderDecodeSize = remember(adaptiveInfo, isTv, coverHero) {
        if (coverHero != BookCoverHero.NONE) {
            rowCardDecodeSize(width = 360, aspectRatio = 2f / 3f)
        } else {
            wideCardDecodeSize(adaptiveInfo, isTv)
        }
    }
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
            .graphicsLayer {
                // The alpha fade always runs; the translate/zoom parallax is
                // the detail_backdrop_parallax pref (off = a static backdrop
                // under the arriving content).
                if (preferences.backdropParallax) {
                    val scrollOffset = scrollOffsetState.value
                    translationY = -scrollOffset * 0.5f
                }
                alpha = 1f - (scrollFractionState.value * 0.8f)
            },
    ) {
        // Capture in composable scope; AnimatedContent's transitionSpec is not composable.
        val backdropFadeIn = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val backdropScaleIn = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        val backdropFadeOut = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        val backdropScaleOut = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        AnimatedContent(
            targetState = targetBackdropId,
            transitionSpec = {
                fadeIn(
                    animationSpec = backdropFadeIn,
                ) + scaleIn(
                    initialScale = 1.035f,
                    animationSpec = backdropScaleIn,
                ) togetherWith fadeOut(
                    animationSpec = backdropFadeOut,
                ) + scaleOut(
                    targetScale = 0.99f,
                    animationSpec = backdropScaleOut,
                )
            },
            label = "detailBackdrop",
        ) { backdropId ->
            val backdropModifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // The scroll-driven zoom is part of the parallax posture —
                    // off renders the backdrop at its fixed scale (blur mode's
                    // cover boost still applies so the blur edges never show).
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
            // Prefer the on-disk backdrop (DetailAssets.backdropPath, or the
            // book cover's poster path) for a LOCAL origin; fall back to the
            // server URL for REMOTE or when no local path was resolved.
            // The placeholder handoff reuses the wide-row tile's cached decode
            // (matching Home's `maxWidth = 960` URL and `wideCardDecodeSize`, or
            // PosterCard's 360×540 cover for books) while this full-bleed decode
            // runs, so the artwork stays on screen across navigation instead of
            // dropping to the blurHash.
            MediaImage(
                url = localBackdropPath ?: getBackdropUrl(backdropId),
                contentDescription = null,
                blurHash = backdropBlurHash,
                placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(
                    url = localBackdropPath ?: getPlaceholderBackdropUrl(backdropId),
                    size = placeholderDecodeSize,
                ),
                modifier = backdropModifier
                    .then(
                        if (coverHero == BookCoverHero.BLURRED) Modifier.blur(28.dp)
                        else Modifier,
                    ),
                contentScale = ContentScale.Crop,
                // Full-bleed hero backdrop: decode large enough for 4K TV width
                // (3840 px). The default 384² produces visible blur on TV.
                // performanceModeAware stays true: MediaImage now tiers the
                // clamp so a ≥1080 request decodes at 768² in performance mode
                // (crisp full-screen on phones) instead of 256².
                // The decode target is the detail_backdrop_resolution pref —
                // the shipped FHD_1920 keeps today's 1920x1080 request.
                size = CoilSize(preferences.backdropResolution.decodeWidth, preferences.backdropResolution.decodeHeight),
            )
        }

        // Trailer/clip preview rendered outside AnimatedContent so it composes
        // independently when the merged trailer list loads asynchronously.
        // The whole preview family is gated by [mountPreview] — autoplay
        // off mounts nothing, TV focus-gating unmounts on focus-exit (the
        // embed's own lifecycle observer handles an app backgrounding while
        // mounted). Within the family the server ThemeVideo clip is
        // preferred over the embed (both are muted, crop-to-fill fills).
        // Mounted only for a Remote pick (the embed cannot play a local
        // clip — see the pick note above).
        if (mountPreview) {
            // mountPreview already carries the `trailerAutoplay` leg (the
            // pure machine returns false without it), so both branches below
            // are the autoplay-on posture.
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

        // The appearance row's backdrop-dim multiplier: read in composable
        // context (a CompositionLocal read can't happen inside drawWithCache).
        val backdropDim = com.raulshma.jellyplay.core.ui.components.LocalBackdropDim.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                // drawWithCache rebuilds the scrim Brush only when the snapshot-
                // read background colour actually changes, instead of allocating
                // a fresh gradient on every draw pass of the colour animation.
                .drawWithCache {
                    val backgroundColor = backgroundColorState.value
                    // The dim multiplier scales the gradient's alpha stops (NONE
                    // lifts the dim entirely, HEAVIER deepens it); DEFAULT (1f)
                    // reproduces the shipped fade. Stops clamp so HEAVIER can't
                    // overshoot opaque.
                    val dim = backdropDim.multiplier
                    // Bottom-anchored fade, identical on every window size class.
                    // The scroll spacer puts body content at baseBackdropHeight
                    // - 150dp on every tier, so starting the gradient 50dp earlier
                    // dissolves the artwork into the background colour under the
                    // arriving content on phones, tablets and TV alike. Landscape
                    // tablets previously got a full-height 0.5→1.0 wash instead,
                    // which read as a dimmed backdrop rather than a fade.
                    val scrimBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            backgroundColor.copy(alpha = (0.4f * dim).coerceIn(0f, 1f)),
                            backgroundColor.copy(alpha = (0.9f * dim).coerceIn(0f, 1f)),
                            backgroundColor,
                        ),
                        startY = (baseBackdropHeight - 200.dp).toPx(),
                        endY = backdropHeight.toPx(),
                    )
                    onDrawBehind {
                        drawRect(scrimBrush)
                    }
                },
        )

        // Top-edge scrim behind the status bar: the system time/battery
        // icons draw over this backdrop's top strip with no app scrim
        // behind them, so a bright-topped artwork washed them out
        // (device pass). A 64dp fade in the animated body colour — inside
        // the parallax Box, so it fades with the backdrop as the top bar
        // solidifies over it. Deliberately independent of the backdrop-dim
        // multiplier for the same reason as the tier-2 identity scrim.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .drawWithCache {
                    val topScrimColor = backgroundColorState.value
                    val topScrimBrush = Brush.verticalGradient(
                        colors = listOf(
                            topScrimColor.copy(alpha = 0.45f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = size.height,
                    )
                    onDrawBehind {
                        drawRect(topScrimBrush)
                    }
                },
        )
    }
}

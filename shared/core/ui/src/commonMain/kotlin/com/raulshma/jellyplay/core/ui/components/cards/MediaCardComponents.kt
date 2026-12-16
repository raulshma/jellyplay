package com.raulshma.jellyplay.core.ui.components
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_play
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_read

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsMonochromeTheme
import com.raulshma.jellyplay.core.model.MediaCardSurface
import com.raulshma.jellyplay.core.model.MediaTagAnchor
import com.raulshma.jellyplay.core.model.MediaTagLayout
import com.raulshma.jellyplay.core.model.effectiveFor
import com.raulshma.jellyplay.core.ui.components.cards.MediaTagOverlay
import com.raulshma.jellyplay.core.ui.components.cards.mediaTagLayoutFor
import com.raulshma.jellyplay.core.ui.components.cards.mediaTagOverlayPlacement
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsSoothingTheme
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsSynthwave
import com.raulshma.jellyplay.core.designsystem.theme.LocalPerformanceConfig
import com.raulshma.jellyplay.core.designsystem.theme.RatingColors
import com.raulshma.jellyplay.core.designsystem.theme.isLightColor
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.cardBorder
import coil3.compose.LocalPlatformContext
import coil3.size.Size as CoilSize
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.progressFor

import com.raulshma.jellyplay.core.ui.animation.fastEffectsSpec
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.adaptive.LocalJellyPlayUi
import com.raulshma.jellyplay.core.ui.animation.pressScaleTarget
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.PhotoFolderPoster
import com.raulshma.jellyplay.core.ui.image.mediaImageUrl
import com.raulshma.jellyplay.core.ui.image.rowCardDecodeSize
import com.raulshma.jellyplay.core.ui.preview.rememberMediaPeek
import com.raulshma.jellyplay.core.ui.preview.rememberReleaseDismiss
import com.raulshma.jellyplay.core.ui.tv.TvFocusableItemRow
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private val dominantColorCache = DominantColorLruCache(500)

@Composable
fun rememberDominantColor(
    imageUrl: String?,
    fallback: Color = MaterialTheme.colorScheme.surfaceContainer,
    itemId: String? = null
): Color {
    val context = LocalPlatformContext.current
    // The lean-render gate reads the resolved posture's animation suppression
    // (the closest resolved field to the legacy performance-mode boolean this
    // gate used): swatch extraction is exactly the kind of background work the
    // aggressive posture opts out of. At all-AUTO this is byte-identical to
    // the old performanceMode read.
    val suppressAnimations = LocalPerformanceConfig.current.suppressAnimations
    val qualityCap = LocalImageQualityCap.current
    val isScrollIdle = LocalScrollIdle.current
    // Apply the same quality cap MediaImage attaches to display URLs so the
    // palette request reuses Coil's URL-keyed disk cache entry instead of
    // triggering a second full-quality download under reduced presets.
    // PlatformDominantColor keeps its separate `#palette-dominant` memory key
    // on top of this URL so the 64 px decode never evicts a display bitmap.
    val effectiveUrl = remember(imageUrl, qualityCap) {
        imageUrl?.takeIf { it.isNotBlank() }?.let { mediaImageUrl(it, qualityCap) }
    }
    val cacheKey = itemId ?: effectiveUrl
    val cachedColor = remember(cacheKey) { cacheKey?.let { dominantColorCache.get(it) } }
    var color by remember(cacheKey) { mutableStateOf(cachedColor ?: fallback) }

    // Skip swatch extraction entirely under the aggressive posture or on cache hit:
    // every unseen poster otherwise launches a Coil request + classify pass on
    // Dispatchers.Default, competing with the visible image decodes for CPU
    // during scroll. Cached values (from a prior session) are still returned.
    //
    // Defer until scroll settles (isScrollIdle) inside the coroutine via
    // snapshotFlow instead of reading isScrollIdle() in composition, so fling
    // start/stop transitions do not recompose every visible card on screen.
    if (cachedColor == null && !suppressAnimations && effectiveUrl != null) {
        LaunchedEffect(effectiveUrl, cacheKey) {
            if (cacheKey != null) {
                dominantColorCache.get(cacheKey)?.let {
                    color = it
                    return@LaunchedEffect
                }
            }
            if (!isScrollIdle()) {
                snapshotFlow { isScrollIdle() }.first { it }
            }
            withContext(Dispatchers.Default) {
                try {
                    extractDominantColor(context, effectiveUrl)?.let { c ->
                        if (cacheKey != null) {
                            dominantColorCache.put(cacheKey, c)
                        }
                        color = c
                    }
                } catch (_: Exception) {
                }
            }
        }
    }
    return color
}

@Composable
fun PlayButtonWithProgress(
    progressPercent: Float,
    dominantColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 36.dp,
    icon: ImageVector = Tabler.Outline.PlayerPlay,
    contentDescription: String = stringResource(Res.string.core_ui_play),
) {
    val focusInteraction = rememberJellyFocusableInteraction(focusedScale = AnimationTokens.TvFocusScaleEmphasis)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    // Single animation toward the combined press × focus target; the animated
    // value is read only inside the graphicsLayer lambda below so animation
    // frames don't recompose the button.
    val scale = animateFloatAsState(
        targetValue = pressScaleTarget(isPressed = isPressed, defaultScale = AnimationTokens.ButtonPressScale) * focusInteraction.scale,
        animationSpec = fastEffectsSpec(),
        label = "playBtnScale",
    )

    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
    val progressColor = dominantColor

    Box(
        modifier = modifier
            .size(buttonSize)
            .then(focusInteraction.modifier)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .jellyFocusIndicator(focusInteraction, ShapeCache.smooth10)
            .clip(ShapeCache.smooth10)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    ShapeCache.smooth10,
                )
        )

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val strokeWidth = 2.5.dp.toPx()
                    val halfStroke = strokeWidth / 2f
                    val cornerRadius = 10.dp.toPx()
                    val rectTopLeft = Offset(halfStroke, halfStroke)
                    val rectSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    val rectCornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerRadius)
                    val trackStroke = Stroke(width = strokeWidth)

                    val clampedProgress = progressPercent.coerceIn(0f, 1f)
                    val progressStroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    val progressPath = if (clampedProgress > 0f) {
                        val w = size.width - strokeWidth
                        val h = size.height - strokeWidth
                        val r = cornerRadius.coerceAtMost(minOf(w, h) / 2f)
                        val ox = halfStroke
                        val oy = halfStroke

                        val outlinePath = androidx.compose.ui.graphics.Path().apply {
                            moveTo(ox + w / 2f, oy)
                            lineTo(ox + w - r, oy)
                            arcTo(
                                rect = androidx.compose.ui.geometry.Rect(ox + w - 2 * r, oy, ox + w, oy + 2 * r),
                                startAngleDegrees = -90f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false,
                            )
                            lineTo(ox + w, oy + h - r)
                            arcTo(
                                rect = androidx.compose.ui.geometry.Rect(ox + w - 2 * r, oy + h - 2 * r, ox + w, oy + h),
                                startAngleDegrees = 0f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false,
                            )
                            lineTo(ox + r, oy + h)
                            arcTo(
                                rect = androidx.compose.ui.geometry.Rect(ox, oy + h - 2 * r, ox + 2 * r, oy + h),
                                startAngleDegrees = 90f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false,
                            )
                            lineTo(ox, oy + r)
                            arcTo(
                                rect = androidx.compose.ui.geometry.Rect(ox, oy, ox + 2 * r, oy + 2 * r),
                                startAngleDegrees = 180f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false,
                            )
                            lineTo(ox + w / 2f, oy)
                        }
                        val pathMeasure = androidx.compose.ui.graphics.PathMeasure()
                        pathMeasure.setPath(outlinePath, false)
                        val progressLength = pathMeasure.length * clampedProgress
                        androidx.compose.ui.graphics.Path().also { seg ->
                            pathMeasure.getSegment(0f, progressLength, seg, true)
                        }
                    } else {
                        null
                    }

                    onDrawBehind {
                        drawRoundRect(
                            color = trackColor,
                            topLeft = rectTopLeft,
                            size = rectSize,
                            cornerRadius = rectCornerRadius,
                            style = trackStroke,
                        )
                        if (progressPath != null) {
                            drawPath(
                                path = progressPath,
                                color = progressColor,
                                style = progressStroke,
                            )
                        }
                    }
                }
        )

        Icon(
            icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(buttonSize * 0.55f),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The empty-artwork glyph for a poster card, by media kind (V-31/V-40): a
 * missing poster previously rendered a bare dark rectangle; the card now
 * states what kind of thing is missing instead of showing a void.
 */
private fun posterPlaceholderIcon(type: MediaType): ImageVector = when (type) {
    MediaType.BOOK -> Tabler.Outline.Book
    MediaType.SERIES, MediaType.SEASON, MediaType.EPISODE,
    MediaType.LIVE_TV, MediaType.CHANNEL -> Tabler.Outline.DeviceTv
    MediaType.MUSIC, MediaType.AUDIO, MediaType.ALBUM,
    MediaType.ARTIST, MediaType.MUSIC_VIDEO -> Tabler.Outline.Disc
    MediaType.PHOTO, MediaType.PHOTO_FOLDER -> Tabler.Outline.Photo
    else -> Tabler.Outline.Movie
}

/**
 * The portrait detail hero poster's decode bounds — MUST mirror
 * `DetailHeroPoster`'s `MediaImage` size in feature:details, so the
 * tap-time preload lands in the same Coil memory-cache entry the
 * destination's first request reads.
 */
internal val PosterCardDetailDecodeSize = CoilSize(480, 600)

@Composable
fun PosterCard(
    item: MediaItem,
    imageUrl: String,
    fallbackUrls: List<String> = emptyList(),
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // 2:3 for the uniform grid; the masonry view passes the item's intrinsic
    // Primary aspect ratio so each card's height is sized independently.
    aspectRatio: Float = 2f / 3f,
    showProgress: Boolean = false,
    progressPercent: Float = 0f,
    blurHash: String? = null,
    onPlayClick: (() -> Unit)? = null,
    sharedElementKey: String? = null,
    photoFolderChildImageUrls: List<String> = emptyList(),
    clipToShape: Boolean = false,
    showEpisodeSeriesBadge: Boolean = false,
    gradientBrush: Brush? = null,
    /**
     * Reading-progress override for BOOK footer labels: rows that decoded the
     * item's fraction against the TOC cache's page count (Continue Reading)
     * pass it here so the "% complete" label agrees with the card's progress
     * bar. Null (default) falls back to the item's own percent decode
     * ([bookProgressFraction]) — exact for EPUB percent ticks, approximate
     * for paged books.
     */
    bookProgressFractionOverride: Float? = null,
    /**
     * Render the [NewBadge] arrival chip (the row resolved the flag —
     * section type + visit-stamp predicate + the composition local's
     * [CardDisplayPreferences.showNewBadges]; the card stays a pure renderer).
     */
    showNewBadge: Boolean = false,
    /**
     * Optional badge rendered in the poster's top-left overlay stack above
     * ratings and quality chips (e.g. the air-date badge on Upcoming cards).
     */
    topStartBadge: (@Composable () -> Unit)? = null,
) {
    val isTv = LocalJellyPlayUi.current.isTv
    val cardPrefs = LocalCardDisplayPreferences.current
    // Anti-spoiler: the one decision fold the overlays and the footer
    // both consume (see [spoilerSafeCardState]).
    val spoilerSafe = remember(cardPrefs) { spoilerSafeCardState(cardPrefs) }
    val needsDominantColor = onPlayClick != null ||
        (spoilerSafe.showWatchedBadges && item.isPlayed && cardPrefs.showWatchedCheckmark)
    val dominantColor = rememberDominantColor(
        imageUrl = if (needsDominantColor) imageUrl else null,
        itemId = if (needsDominantColor) item.id else null,
    )
    val playButtonSize = if (isTv) 44.dp else 36.dp
    // Books get a reading affordance instead of the play triangle — the tap
    // still opens the reader, the glyph just shouldn't claim "play".
    val isBook = item.mediaType == MediaType.BOOK
    // Quality chips: gated on the card prefs AND the resolved posture's
    // qualityBadges row (shown when true; PERFORMANCE suppresses via AUTO).
    // Null badges (an unprojected fetch) render nothing inside the row itself.
    val qualityBadges = if (
        LocalPerformanceConfig.current.qualityBadges &&
        cardPrefs.showQualityBadges
    ) {
        item.qualityBadges
    } else {
        null
    }

    // Extended media tags: the hoisted store snapshot resolves
    // synchronously (server entry or local fallback inside the overlay);
    // when active, the overlay's quality chips supersede [QualityBadgeRow].
    val mediaTagHost = LocalMediaTags.current
    val mediaTagEntry = remember(item.id, mediaTagHost.entriesById, mediaTagHost.entriesByProvider) {
        mediaTagHost.entryFor(item)
    }
    val mediaTagConfig = mediaTagHost.config.effectiveFor(mediaTagEntry, item)
    val mediaTagLayout = mediaTagLayoutFor(mediaTagConfig, item, MediaCardSurface.GRID)
    val mediaTagsActive = mediaTagConfig.enabled
    val mediaTagsInTopLeftStack =
        mediaTagsActive && mediaTagLayout == MediaTagLayout.CORNERS &&
            mediaTagConfig.anchor == MediaTagAnchor.TOP_START

    // For episode cards in Latest Media rows, show the series name as the title
    // (the episode title alone doesn't identify the show); the season/episode
    // chip on the image carries the S# E# context. Seasons use displayTitle so a
    // flat season row shows "S01 - Series" instead of an ambiguous "Season 1".
    val titleText = remember(item, showEpisodeSeriesBadge) {
        if (showEpisodeSeriesBadge && item.mediaType == MediaType.EPISODE) {
            item.seriesName?.takeIf { it.isNotBlank() } ?: item.displayTitle()
        } else {
            item.displayTitle()
        }
    }

    // Short-circuit the peek factory when no controller is wired: avoids the
    // per-card peek composition allocations in contexts that can't use it
    // (e.g. a library grid without the experimental preview enabled).
    val mediaPreviewController = com.raulshma.jellyplay.core.ui.preview.LocalMediaPreviewController.current
    // When the host screen provides a quick-action controller,
    // long-press opens the action sheet instead of the peek preview — the
    // action sheet supersedes peek so both never fight over one gesture.
    val quickActionController = LocalMediaQuickActionController.current
    val previewFactory = if (quickActionController != null) null else if (mediaPreviewController != null) {
        remember(item, imageUrl, fallbackUrls, blurHash) {
            { sourceBounds: androidx.compose.ui.geometry.Rect? ->
                com.raulshma.jellyplay.core.ui.preview.MediaPreview(
                    item = item,
                    posterUrl = imageUrl,
                    backdropUrl = fallbackUrls.firstOrNull(),
                    blurHash = blurHash,
                    sourceBounds = sourceBounds,
                )
            }
        }
    } else null

    // Stable per-item lambda so combinedClickable's gesture detector isn't
    // restarted mid-press. Reads the controller from composition scope so the
    // sheet target is always this card's exact item.
    val onQuickActionsLongPress = quickActionController?.let { controller ->
        remember(item, controller) { { controller.show(item) } }
    }

    // The tile's decode bounds, resolved once so the tap-time handoff (below)
    // records the exact size this tile requested — the detail destination's
    // placeholder cache key must reproduce it byte-for-byte, aspect included
    // (masonry tiles decode at the item's intrinsic ratio, not 2:3).
    val posterDecodeSize = rowCardDecodeSize(width = 360, aspectRatio = aspectRatio)
    val platformContext = LocalPlatformContext.current

    MediaCardScaffold(
        // Tap-time artwork handoff + destination-decode prefetch (shared-
        // element journeys only): stash this tile's exact URL/decode size so
        // the detail poster can paint the tile's cached bitmap from its
        // first frame, and preload the destination's 480×600 decode while
        // the nav transition runs. Ungated cards (no shared key) navigate
        // exactly as before.
        onClick = {
            if (sharedElementKey != null) {
                SharedArtworkHandoff.clear(backdropSharedElementKey(item.id))
                SharedArtworkHandoff.put(
                    item.id,
                    SharedArtworkHandoff.Entry(
                        url = imageUrl,
                        decodeSize = posterDecodeSize,
                    ),
                )
                prefetchSharedArtwork(platformContext, imageUrl, PosterCardDetailDecodeSize)
            }
            onClick()
        },
        image = { imageModifier ->
            if (item.mediaType == MediaType.PHOTO_FOLDER && photoFolderChildImageUrls.isNotEmpty()) {
                PhotoFolderPoster(
                    imageUrls = photoFolderChildImageUrls,
                    modifier = imageModifier,
                    contentDescription = item.name,
                )
            } else {
                MediaImage(
                    url = imageUrl,
                    fallbackUrls = fallbackUrls,
                    contentDescription = item.name,
                    blurHash = blurHash,
                    placeholderIcon = posterPlaceholderIcon(item.mediaType),
                    modifier = imageModifier,
                    contentScale = ContentScale.Crop,
                    crossfade = false,
                    // Poster cards fill a dynamic column width. Decode bounds
                    // follow the card's aspect ratio (360 ≈ 2× density for
                    // typical grid card sizes ≤180 dp wide, clamped against
                    // extreme ratios) — the shared rowCardDecodeSize policy.
                    size = posterDecodeSize,
                )
            }
        },
        title = titleText,
        modifier = modifier,
        aspectRatio = aspectRatio,
        clipToShape = clipToShape,
        play = onPlayClick?.let { onPlay ->
            PlayAffordance(
                onClick = onPlay,
                dominantColor = dominantColor,
                buttonSize = playButtonSize,
                icon = if (isBook) Tabler.Outline.Book else Tabler.Outline.PlayerPlay,
                contentDescription = stringResource(if (isBook) Res.string.core_ui_read else Res.string.core_ui_play),
            )
        },
        sharedElementKey = sharedElementKey,
        scrim = gradientBrush?.let { CardScrim(brush = it) },
        previewFactory = previewFactory,
        onLongPress = onQuickActionsLongPress,
        showProgress = showProgress,
        progressFraction = progressPercent,
        overlays = {
            // Watched/unwatched corner: the anti-spoiler mode force-hides
            // both regardless of their individual prefs; the checkmark /
            // badge / row-filtering semantics are otherwise unchanged.
            if (spoilerSafe.showWatchedBadges) {
                if (item.isPlayed && cardPrefs.showWatchedCheckmark) {
                    WatchedBadge(
                        accentTint = dominantColor,
                        iconColor = remember(dominantColor) {
                            if (isLightColor(dominantColor)) Color.Black else Color.White
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                    )
                } else if (!item.isPlayed && cardPrefs.showUnwatchedBadge) {
                    val unplayedCount = item.unplayedItemCount
                    // Unwatched-count badge for series/seasons/collections. Only
                    // rendered when the user has enabled the unwatched badge
                    // and the underlying MediaItem exposes a non-zero count.
                    if (unplayedCount != null && unplayedCount > 0) {
                        UnwatchedCountBadge(
                            count = unplayedCount,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp),
                        )
                    }
                }
            }

            // Top-left info stack: optional top-start badge (e.g. air date),
            // the NEW arrival chip above the rating and the quality chips,
            // in one column so the corner's badges coexist (a lone child renders
            // exactly where the former standalone rating badge sat). Rating
            // badges are never spoilers — they render in anti-spoiler mode too.
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            ) {
                topStartBadge?.invoke()
                if (showNewBadge) {
                    NewBadge()
                }
                if (item.communityRating != null) {
                    RatingBadge(rating = item.communityRating)
                }
                QualityBadgeRow(badges = if (mediaTagsActive) null else qualityBadges)
                if (mediaTagsInTopLeftStack) {
                    // The ★ RatingBadge above already shows the community
                    // score — dedupe the tag system's restatement (V-01).
                    MediaTagOverlay(item = item, surface = MediaCardSurface.GRID, imageUrl = imageUrl, dedupeCommunityRating = true)
                }
            }

            // Extended media tags outside the top-left stack:
            // other corners anchors, bands, caption strip, summary/minimal.
            if (mediaTagsActive && !mediaTagsInTopLeftStack) {
                MediaTagOverlay(
                    item = item,
                    surface = MediaCardSurface.GRID,
                    imageUrl = imageUrl,
                    dedupeCommunityRating = true,
                    modifier = mediaTagOverlayPlacement(mediaTagConfig, mediaTagLayout),
                )
            }

            // *arr download ring: reads the hoisted store map
            // synchronously — no per-card effects; absent progress renders nothing.
            ArrProgressRing(
                progress = LocalArrProgress.current.progressFor(
                    item.providerIds?.get("tmdb"),
                    item.providerIds?.get("tvdb"),
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 6.dp),
            )

            // Bottom-left S#/E# chip on the artwork for EVERY episode poster:
            // the chip reads at a glance in grids, search, favorites and
            // detail rows alike (the footer meta repeats the code as text
            // where the surface shows it). EpisodeChip renders nothing when
            // both numbers are absent, so unnumbered episodes stay clean.
            // (The showEpisodeSeriesBadge param still gates only the
            // series-name title + footer code, not this artwork chip.)
            if (item.mediaType == MediaType.EPISODE) {
                EpisodeChip(
                    seasonNumber = item.seasonNumber,
                    episodeNumber = item.episodeNumber,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                )
            }
        },
        footer = {
            // Items with no year/runtime (e.g. freshly-added episodes) would
            // otherwise render an empty Row (0 height), making the card shorter
            // than its neighbours that show a meta line. Reserve one line of the
            // footer text style so every card's image+title+footer block is the
            // same total height.
            val footerStyle = if (isTv) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall
            val footerLineHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
                footerStyle.lineHeight.toDp()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.heightIn(min = footerLineHeight),
            ) {
                // For episode cards the title shows the series name (see
                // showEpisodeSeriesBadge); carry the S# E# context into the
                // footer too, so the reserved line shows something useful
                // instead of an empty gap (matches WideMediaCard's subtitle).
                if (showEpisodeSeriesBadge && item.mediaType == MediaType.EPISODE) {
                    val episodeSubtitle = remember(item.seasonNumber, item.episodeNumber) {
                        episodeCardCode(item.seasonNumber, item.episodeNumber, separator = " ")
                    }
                    if (episodeSubtitle != null) {
                        Text(
                            text = episodeSubtitle,
                            style = footerStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                } else if (item.year != null) {
                    Text(
                        text = item.year.toString(),
                        style = footerStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // The whole book-vs-time meta decision is [mediaCardFooterMeta]'s
                // (see MediaCardFooters.kt); this shell only renders it — always
                // with the "•" divider and the poster footer's text style. The
                // Anti-spoiler mode drops the "Xm left" segment.
                val footerMeta = remember(item, bookProgressFractionOverride, spoilerSafe) {
                    mediaCardFooterMeta(
                        item,
                        bookProgressFractionOverride,
                        showTimeLeft = spoilerSafe.showTimeLeft,
                    )
                }
                if (footerMeta != null) {
                    MediaCardFooterMetaRow(
                        footerMeta = footerMeta,
                        style = footerStyle,
                        showDivider = true,
                        dividerColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

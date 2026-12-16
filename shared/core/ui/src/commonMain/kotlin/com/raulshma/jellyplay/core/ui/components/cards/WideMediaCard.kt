package com.raulshma.jellyplay.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.model.MediaCardSurface
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaTagAnchor
import com.raulshma.jellyplay.core.model.MediaTagLayout
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.effectiveFor
import com.raulshma.jellyplay.core.ui.components.cards.MediaTagOverlay
import com.raulshma.jellyplay.core.ui.components.cards.mediaTagLayoutFor
import com.raulshma.jellyplay.core.ui.components.cards.mediaTagOverlayPlacement
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.LocalJellyPlayUi
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.image.wideCardDecodeSize
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus

/**
 * Picks the URL that [WideMediaCard] actually displays (and caches in Coil's
 * memory cache) for the tap-time [SharedArtworkHandoff]:
 * - Local file paths and items with a server backdrop tag load [backdropUrl].
 * - Online items without a backdrop tag (e.g. Jellyfin episodes, whose
 *   `/Backdrop` URL 404s and falls back to the episode's 16:9 Primary still)
 *   land on [imageUrl], so the handoff matches the cached fallback bitmap.
 */
internal fun wideCardHandoffUrl(
    item: MediaItem,
    backdropUrl: String,
    imageUrl: String,
): String = when {
    backdropUrl.isBlank() -> imageUrl
    item.imageTags.backdrop != null -> backdropUrl
    !backdropUrl.startsWith("http", ignoreCase = true) || imageUrl.isBlank() -> backdropUrl
    else -> imageUrl
}

/**
 * Fallback chain for the card's primary request when the card displays
 * [wideCardHandoffUrl] directly: the image fallback only rides along when
 * the primary is still the backdrop URL (tagged items keep today's
 * backdrop→primary chain). Untagged remote items (episodes) display their
 * Primary still, so the backdrop URL — a guaranteed 404 whose error hop
 * delayed the bitmap on the pop journey's fresh recomposition — never
 * enters the chain.
 */
internal fun wideCardFallbackUrls(
    backdropUrl: String,
    imageUrl: String,
    handoffUrl: String,
): List<String> = when {
    handoffUrl != backdropUrl -> emptyList()
    imageUrl.isNotBlank() -> listOf(imageUrl)
    else -> emptyList()
}

/**
 * Returns `true` when [WideMediaCard] and Media Detail's [DetailBackdrop]
 * display the same unblurred artwork so the tap-time [SharedArtworkHandoff]
 * cache entry can warm the detail hero's first frame safely:
 * - Books render a blurred or portrait-crop cover in detail.
 * - Local file backdrops (`backdropUrl` non-blank and non-HTTP) match
 *   `DetailAssets.backdropPath` verbatim.
 * - Online items match only when the item does not defer its detail backdrop
 *   to a parent series (`EPISODE`/`SEASON` with a `seriesId`) AND carries its
 *   own backdrop tag (`imageTags.backdrop != null`).
 */
internal fun wideCardMatchesDetailBackdrop(
    item: MediaItem,
    backdropUrl: String,
): Boolean {
    if (item.mediaType == MediaType.BOOK) return false
    if (backdropUrl.isBlank()) return false
    val isLocalFile = !backdropUrl.startsWith("http", ignoreCase = true)
    if (isLocalFile) return true
    val usesParentSeriesBackdrop =
        (item.mediaType == MediaType.EPISODE || item.mediaType == MediaType.SEASON) &&
            !item.seriesId.isNullOrBlank()
    if (usesParentSeriesBackdrop) return false
    return item.imageTags.backdrop != null
}

/**
 * Wide (16:9 landscape) media card for Home continue-watching / next-up rows.
 * A thin specialization over [MediaCardScaffold]: supplies a backdrop image,
 * a row-hoisted [scrimBrush], a rating badge, and a series/episode + runtime
 * meta footer. Delegates all card chrome (focus, press, border, scrim, play,
 * progress bar) to the scaffold.
 *
 * Lives in `core/ui` so any feature can host a wide media row (previously it
 * was private to `feature/home`).
 *
 * @param cardWidth fixed card width (the row computes this from adaptive info).
 * @param surfaceScrimBrush bottom scrim brush — hoisted and shared across every
 *  card in the row to avoid allocating a [Brush] per scrolling card.
 * @param bookProgressFractionOverride TOC-accurate book fraction for the
 *  footer's "% complete" label (the [PosterCard] parity param; the whole
 *  book-vs-time meta decision — admission, percent math, remaining/total
 *  ladder — lives in [mediaCardFooterMeta]).
 * @param trickplayPeek the loaded preview tile for the TV focus peek; null
 *  (the default — touch never loads one) renders nothing. The overlay mounts
 *  on TV whenever the row passes a loader, so its fade-out survives the peek
 *  flipping to null.
 */
@Composable
fun WideMediaCard(
    item: MediaItem,
    imageUrl: String,
    backdropUrl: String,
    onClick: () -> Unit,
    onPlayClick: (() -> Unit)? = null,
    cardWidth: Dp,
    surfaceScrimBrush: Brush,
    modifier: Modifier = Modifier,
    clipToShape: Boolean = false,
    bookProgressFractionOverride: Float? = null,
    trickplayPeek: TrickplayPeekTile? = null,
) {
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current
    val dominantColor = rememberDominantColor(backdropUrl.ifBlank { imageUrl }, itemId = item.id)
    // Memoized on the item's identity and its playback position/runtime ticks
    // (was recomputed on every recomposition of the card).
    val progressPercent = item.rememberProgressFraction() ?: 0f
    val playButtonSize = if (isTv) 44.dp else 36.dp
    // Anti-spoiler: the one decision fold the title and the footer both
    // consume (see [spoilerSafeCardState]) — episode titles on resume/next-up
    // cards are watch-state spoilers, so the title degrades to the series
    // name when the mode is on.
    val cardPrefs = LocalCardDisplayPreferences.current
    val spoilerSafe = remember(cardPrefs) { spoilerSafeCardState(cardPrefs) }
    // Remembered title fold (the PosterCard idiom): a pure function of the
    // item + the anti-spoiler state, not worth re-running per recomposition.
    val title = remember(item, spoilerSafe) {
        if (spoilerSafe.showEpisodeTitles || item.mediaType != MediaType.EPISODE) {
            item.displayTitle()
        } else {
            item.seriesName.orEmpty()
        }
    }
    // Quality chips: gated on the card prefs AND the resolved posture's
    // qualityBadges row (shown when true; PERFORMANCE suppresses via AUTO).
    val qualityBadges = if (LocalPerformanceConfig.current.qualityBadges && cardPrefs.showQualityBadges) {
        item.qualityBadges
    } else {
        null
    }

    // Extended media tags: hoisted snapshot read; the episode
    // shape override applies to these landscape thumbs.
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

    // Same rule as PosterCard: when the host screen provides a quick-action
    // controller, long-press opens the action sheet. Wide cards never wired the
    // peek preview, so there is no previewFactory to supersede here.
    val quickActionController = LocalMediaQuickActionController.current
    val onQuickActionsLongPress = quickActionController?.let { controller ->
        remember(item, controller) { { controller.show(item) } }
    }

    val wideDecodeSize = wideCardDecodeSize(adaptiveInfo, isTv)
    val handoffUrl = remember(item.imageTags.backdrop, backdropUrl, imageUrl) {
        wideCardHandoffUrl(item = item, backdropUrl = backdropUrl, imageUrl = imageUrl)
    }

    MediaCardScaffold(
        onClick = {
            SharedArtworkHandoff.clear(item.id)
            if (wideCardMatchesDetailBackdrop(item = item, backdropUrl = backdropUrl)) {
                SharedArtworkHandoff.put(
                    backdropSharedElementKey(item.id),
                    SharedArtworkHandoff.Entry(
                        url = handoffUrl,
                        decodeSize = wideDecodeSize,
                    ),
                )
            } else {
                SharedArtworkHandoff.clear(backdropSharedElementKey(item.id))
            }
            onClick()
        },
        image = { imageModifier ->
            // One render pipeline for online and offline cards alike: the
            // backdrop fills the 16:9 frame (Crop) and falls back to the
            // primary image — the same chain the online row drives with
            // server URLs and the offline row with local file paths. Episode
            // primaries are landscape thumbs, so the fallback crop is
            // full-bleed both ways; a portrait poster without any backdrop
            // center-crops exactly like the online card does. (A letterbox
            // variant here made offline episode cards render blurred bands +
            // a fitted image instead of the online full-bleed — removed for
            // offline/online parity.)
            MediaImage(
                // Display the handoff URL directly (see wideCardHandoffUrl):
                // untagged episodes load their Primary still as the PRIMARY
                // request instead of error-hopping through the 404 backdrop
                // URL — the hop left the BlurHash stretched across the
                // full-width morph rect for the pop journey's first frames,
                // after Home's fresh recomposition reset this painter.
                url = handoffUrl,
                fallbackUrls = remember(backdropUrl, imageUrl, handoffUrl) {
                    wideCardFallbackUrls(backdropUrl, imageUrl, handoffUrl)
                },
                contentDescription = item.name,
                blurHash = item.blurHashes.backdrop,
                // Self-seed from Coil's memory cache: this tile's own request
                // key, derived by the one-definition contract. On the pop
                // journey's fresh recomposition the cached bitmap paints as
                // the placeholder from the first frame instead of dropping
                // to the BlurHash under the morphing rect; a cold miss keeps
                // the BlurHash exactly as before.
                placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(
                    url = handoffUrl,
                    size = wideDecodeSize,
                ),
                modifier = imageModifier,
                contentScale = ContentScale.Crop,
                crossfade = false,
                // Aspect-correct decode bounds shared with DetailBackdrop's
                // placeholderMemoryCacheKey handoff (wideCardDecodeSize, ~2×
                // density of the tier's base wide-card width): without a
                // shared key the detail backdrop drops to blurHash on tap.
                size = wideDecodeSize,
            )
        },
        title = title,
        modifier = modifier,
        aspectRatio = 16f / 9f,
        clipToShape = clipToShape,
        cardWidth = cardWidth,
        play = onPlayClick?.let { onPlay ->
            PlayAffordance(
                onClick = onPlay,
                dominantColor = dominantColor,
                buttonSize = playButtonSize,
            )
        },
        scrim = CardScrim(brush = surfaceScrimBrush, height = 50.dp),
        onLongPress = onQuickActionsLongPress,
        titleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
        showProgress = progressPercent > 0f,
        progressFraction = progressPercent,
        overlays = {
            // The TV focus peek, anchored just above the progress bar
            // (z-order: under the bar itself, same stack as the badges — the
            // bar draws last in the scaffold). TV-only mount; the peek fades
            // itself out, so it stays mounted while [trickplayPeek] is null.
            if (isTv) {
                TrickplayPeekOverlay(
                    peek = trickplayPeek,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = TrickplayPeekBottomPadding),
                )
            }
            // Top-left stack: the quality chips below the rating badge
            // (the poster card's column shape — a lone child renders exactly
            // where the former standalone rating badge sat). Rating badges
            // are never spoilers; quality chips are pre-suppressed via the
            // null [qualityBadges] when the pref is off / performance mode.
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            ) {
                if (item.communityRating != null) {
                    RatingBadge(rating = item.communityRating)
                }
                QualityBadgeRow(badges = if (mediaTagsActive) null else qualityBadges)
                if (mediaTagsInTopLeftStack) {
                    MediaTagOverlay(item = item, surface = MediaCardSurface.GRID, imageUrl = backdropUrl, dedupeCommunityRating = true)
                }
            }
            if (mediaTagsActive && !mediaTagsInTopLeftStack) {
                MediaTagOverlay(
                    item = item,
                    surface = MediaCardSurface.GRID,
                    imageUrl = backdropUrl,
                    dedupeCommunityRating = true,
                    modifier = mediaTagOverlayPlacement(mediaTagConfig, mediaTagLayout),
                )
            }
        },
        footer = {
            // The whole book-vs-time meta decision is [mediaCardFooterMeta]'s
            // (see MediaCardFooters.kt); this shell only renders it — with the
            // wide card's "•"-only-after-leading-text rule and labelSmall style.
            // The anti-spoiler mode drops the "Xm left" segment.
            val footerMeta = remember(item, bookProgressFractionOverride, spoilerSafe) {
                mediaCardFooterMeta(
                    item,
                    bookProgressFractionOverride,
                    showTimeLeft = spoilerSafe.showTimeLeft,
                )
            }

            val subtitleText = remember(item.seriesName, item.seasonNumber, item.episodeNumber) {
                val parts = mutableListOf<String>()
                item.seriesName?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
                item.seasonNumber?.let { season ->
                    episodeCardCode(season, item.episodeNumber)?.let { parts.add(it) }
                }
                parts.joinToString(" · ")
            }

            val hasLeadingText = subtitleText.isNotEmpty() || item.year != null

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (subtitleText.isNotEmpty()) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                } else if (item.year != null) {
                    Text(
                        text = item.year.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (footerMeta != null) {
                    MediaCardFooterMetaRow(
                        footerMeta = footerMeta,
                        style = MaterialTheme.typography.labelSmall,
                        showDivider = hasLeadingText,
                        dividerColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        },
    )
}

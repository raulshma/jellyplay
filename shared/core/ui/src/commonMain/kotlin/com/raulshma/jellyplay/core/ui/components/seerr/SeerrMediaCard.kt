package com.raulshma.jellyplay.core.ui.components.seerr
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_request
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_available
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_pending
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_processing
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_requested
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_upcoming
import com.raulshma.jellyplay.core.ui.components.GlassBadge
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.components.MediaCardScaffold
import com.raulshma.jellyplay.core.ui.components.RatingBadge
import com.raulshma.jellyplay.core.ui.components.isoDateIsAfterToday

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.isLightColor
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.isAvailable
import com.raulshma.jellyplay.core.model.seerr.isPending
import com.raulshma.jellyplay.core.model.seerr.isProcessing

import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.artworkTransitionsEnabled
import com.raulshma.jellyplay.core.ui.components.rememberCardArtwork
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.components.seerrPosterSharedElementKey
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rowCardDecodeSize
import com.raulshma.jellyplay.core.ui.preview.LocalMediaPreviewController
import com.raulshma.jellyplay.core.ui.preview.toMediaPreview
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

private val SeerrPosterDecodeSize = rowCardDecodeSize(width = 360, aspectRatio = 2f / 3f)

@Composable
fun SeerrMediaCard(
    item: SeerrSearchItem,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestClick: (() -> Unit)? = null,
    isLoading: Boolean = false,
    clipToShape: Boolean = false,
    sharedElementKey: String? = null,
) {
    val isTv = LocalTvMode.current

    // --- Derived display state ----------------------------------------------
    val isUpcoming = remember(item.releaseDate, item.firstAirDate) {
        val dateStr = item.releaseDate ?: item.firstAirDate
        if (dateStr.isNullOrBlank()) false
        else {
            isoDateIsAfterToday(dateStr)
        }
    }

    // Status decisions fold through core/model's SeerrStatusDecisions (the ONE
    // table) — the card used to hand-roll isAvailable and merge PROCESSING
    // into isPending, rendering an in-flight download under the pending glyph.
    val mediaStatus = remember(item.mediaInfo?.status) {
        item.mediaInfo?.status ?: SeerrMediaStatus.UNKNOWN
    }
    val isAvailable = remember(mediaStatus) { mediaStatus.isAvailable }
    val isProcessing = remember(mediaStatus) { mediaStatus.isProcessing }
    val isPending = remember(mediaStatus) { mediaStatus.isPending }
    val hasRequest = item.mediaInfo?.requests?.isNotEmpty() == true

    // --- Peek preview via the generalized factory overload ------------------
    val previewController = LocalMediaPreviewController.current
    val previewFactory = if (previewController != null) {
        remember(item, imageUrl) {
            { sourceBounds: androidx.compose.ui.geometry.Rect? ->
                item.toMediaPreview(
                    posterUrl = imageUrl,
                    backdropUrl = item.backdropUrl,
                    sourceBounds = sourceBounds,
                )
            }
        }
    } else null

    val key = sharedElementKey?.takeIf { artworkTransitionsEnabled() }
    val itemKey = seerrPosterSharedElementKey(item.id, item.mediaType)
    val artwork = rememberCardArtwork(itemKey, key, imageUrl.orEmpty())
    MediaCardScaffold(
        onClick = {
            if (key != null && !imageUrl.isNullOrBlank()) {
                SharedArtworkHandoff.put(
                    itemKey,
                    SharedArtworkHandoff.Entry(
                        url = imageUrl,
                        decodeSize = SeerrPosterDecodeSize,
                        sharedElementKey = key,
                    ),
                )
            }
            onClick()
        },
        image = { imageModifier ->
            if (imageUrl != null) {
                MediaImage(
                    url = imageUrl,
                    placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(artwork.returningUrl),
                    contentDescription = item.displayName,
                    modifier = imageModifier,
                    contentScale = ContentScale.Crop,
                    crossfade = false,
                    // Poster card (2:3, fillMaxWidth) — the shared
                    // rowCardDecodeSize policy; 360 ≈ 2× density for typical
                    // grid card widths, resolving to the same 360×540 as the
                    // former fixed size (without the 512×512 over-decode).
                    size = SeerrPosterDecodeSize,
                )
            } else {
                Box(
                    modifier = imageModifier
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.displayName.take(2),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        title = item.displayName,
        modifier = modifier,
        aspectRatio = 2f / 3f,
        enabled = !isLoading,
        clipToShape = clipToShape,
        sharedElementKey = key,
        titleColor = if (isLoading) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        previewFactory = previewFactory,
        overlays = {
            if (isLoading) {
                // Spinner overlay: a dimming scrim plus the shared loading
                // indicator, drawn on top of the poster while the detail
                // prefetch is in flight.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)),
                )
                JellyPlayLoadingIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (!isLoading) {
                if (item.voteAverage != null) {
                    RatingBadge(
                        rating = item.voteAverage,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                    )
                }

                // Kind pill + upcoming marker as SEPARATE badges (V-50):
                // the single pill previously switched meaning between
                // MOVIE/SERIES (kind) and UPCOMING (release state).
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SeerrMediaLabelBadge(mediaType = item.mediaType)
                    if (isUpcoming) {
                        SeerrUpcomingBadge()
                    }
                }

                if (isAvailable || isProcessing || isPending || hasRequest) {
                    SeerrStatusBadge(
                        mediaStatus = mediaStatus,
                        hasRequest = hasRequest,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                    )
                }

                if (onRequestClick != null && !isAvailable && !hasRequest) {
                    val requestBtnFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleProminent)
                    IconButton(
                        onClick = onRequestClick,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 4.dp, bottom = 4.dp)
                            .then(requestBtnFocusState.focusModifier)
                            .tvFocusIndicator(requestBtnFocusState, ShapeCache.smooth8)
                            .clip(ShapeCache.smooth8)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            Tabler.Outline.Plus,
                            contentDescription = stringResource(Res.string.core_ui_request),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(2.dp),
                        )
                    }
                }
            }
        },
        footer = {
            if (item.year != null) {
                Text(
                    text = item.year.toString(),
                    style = if (isTv) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/**
 * Bottom-left SERIES / MOVIE kind label for Seerr cards (V-50: kind ONLY —
 * the upcoming state rides its own marker beside it, so this pill's
 * meaning never switches). Routes through [GlassBadge] (the shared badge
 * primitive) instead of a hand-rolled background box, so badge styling
 * stays consistent with the rest of the app. The kind reads the model's
 * [SeerrMediaKind.fromWire] (the one ignoreCase parse); an exotic
 * mediaType keeps the raw uppercase passthrough.
 */
@Composable
private fun SeerrMediaLabelBadge(
    mediaType: String,
    modifier: Modifier = Modifier,
) {
    val label = remember(mediaType) {
        when (SeerrMediaKind.fromWire(mediaType)) {
            SeerrMediaKind.TV -> "SERIES"
            SeerrMediaKind.MOVIE -> "MOVIE"
            SeerrMediaKind.UNKNOWN -> mediaType.uppercase()
        }
    }
    val surface = MaterialTheme.colorScheme.surface
    GlassBadge(
        modifier = modifier,
        background = surface.copy(alpha = 0.6f),
        borderColor = Color.White.copy(alpha = 0.18f),
        shape = ShapeCache.smooth4,
        horizontalPadding = 6.dp,
        verticalPadding = 2.dp,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp,
                letterSpacing = 0.5.sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The upcoming-release marker beside the kind pill (V-50): tertiary-tinted
 * calendar glyph with a screen-reader label, kept separate from the kind
 * so neither badge's meaning ever changes.
 */
@Composable
private fun SeerrUpcomingBadge(modifier: Modifier = Modifier) {
    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
    val label = stringResource(Res.string.core_ui_seerr_upcoming)
    GlassBadge(
        modifier = modifier.semantics { contentDescription = label },
        background = tertiaryContainer.copy(alpha = 0.9f),
        borderColor = tertiaryContainer.copy(alpha = 0.7f),
        shape = ShapeCache.smooth4,
        horizontalPadding = 5.dp,
        verticalPadding = 3.dp,
    ) {
        Icon(
            imageVector = Tabler.Outline.CalendarEvent,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(11.dp),
        )
    }
}

/**
 * The Seerr card's status-corner presentation table — (icon, badge color,
 * label) per media status, the card-badge counterpart of the requests
 * feature's `requestStatusPresentation` and the Seerr detail screen's
 * action-button `when`: every branch is a static [StatusColors] value,
 * PROCESSING renders as its own in-flight state (info blue, matching both
 * of those tables) instead of masquerading as pending. Precedence:
 * available (partial counts) > processing > pending > bare "requested"
 * (a request entry without a recognizable media status).
 *
 * Icons, not text glyphs (V-50): the ✓/⟳/⏳/→ characters read as a tiny
 * unlabeled sticker; the vector glyphs + screen-reader label state the
 * meaning plainly.
 */
/** One status-corner badge decision: glyph, badge [color], screen-reader [labelRes]; a null [icon] renders nothing. */
internal data class SeerrStatusBadgePresentation(
    val icon: ImageVector?,
    val color: Color,
    val labelRes: StringResource?,
)

internal fun seerrStatusBadgePresentation(
    mediaStatus: SeerrMediaStatus,
    hasRequest: Boolean,
): SeerrStatusBadgePresentation = when {
    mediaStatus.isAvailable -> SeerrStatusBadgePresentation(
        Tabler.Outline.Check,
        StatusColors.available,
        Res.string.core_ui_seerr_collection_status_available,
    )
    mediaStatus.isProcessing -> SeerrStatusBadgePresentation(
        Tabler.Outline.Refresh,
        StatusColors.info,
        Res.string.core_ui_seerr_collection_status_processing,
    )
    mediaStatus.isPending -> SeerrStatusBadgePresentation(
        Tabler.Outline.Clock,
        StatusColors.pending,
        Res.string.core_ui_seerr_collection_status_pending,
    )
    hasRequest -> SeerrStatusBadgePresentation(
        Tabler.Outline.ArrowRight,
        StatusColors.requested,
        Res.string.core_ui_seerr_collection_status_requested,
    )
    else -> SeerrStatusBadgePresentation(null, Color.Transparent, null)
}

/**
 * Top-end availability/status badge (check available, refresh processing,
 * clock pending, arrow requested) for Seerr cards. Built on [GlassBadge];
 * the decision is [seerrStatusBadgePresentation]'s.
 */
@Composable
private fun SeerrStatusBadge(
    mediaStatus: SeerrMediaStatus,
    hasRequest: Boolean,
    modifier: Modifier = Modifier,
) {
    val (icon, badgeColor, labelRes) = seerrStatusBadgePresentation(mediaStatus, hasRequest)
    if (icon == null || badgeColor == Color.Transparent) return
    val badgeTextColor = remember(badgeColor) {
        if (isLightColor(badgeColor)) Color.Black else Color.White
    }
    val label = labelRes?.let { stringResource(it) }
    GlassBadge(
        modifier = modifier.then(
            if (label != null) Modifier.semantics { contentDescription = label } else Modifier,
        ),
        background = badgeColor.copy(alpha = 0.9f),
        shape = ShapeCache.smooth4,
        horizontalPadding = 5.dp,
        verticalPadding = 3.dp,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = badgeTextColor,
            modifier = Modifier.size(12.dp),
        )
    }
}

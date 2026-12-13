package com.raulshma.jellyplay.feature.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.Checks
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Heart
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrMediaType
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.calendar.generated.resources.Res
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_badge_downloaded
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_badge_missing
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_badge_monitored
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_badge_requested
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_badge_unmonitored
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_badge_watched
import com.raulshma.jellyplay.feature.calendar.generated.resources.calendar_badge_watchlist
import org.jetbrains.compose.resources.stringResource

/**
 * Horizontal calendar row (`LIST` presentation): poster + metadata column,
 * enhanced with optional air-time clock, episode code (`S02E05`), and Watchlist /
 * Watched / Requested / Unmonitored status pills.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarCard(
    item: ArrCalendarItem,
    enrichedPosterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    flags: CalendarItemFlags = CalendarItemFlags(),
    use24hTime: Boolean = false,
) {
    val focusState = rememberTvFocusState()
    val episodeTag = formatEpisodeTag(item)
    val airTime = formatAirTimeLabel(item.airDateUtc, use24hTime)
    val borderStroke = when {
        flags.isWatchlist -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        flags.isWatched -> BorderStroke(1.dp, StatusColors.available.copy(alpha = 0.45f))
        else -> null
    }
        ?.let { LocalThemeAppearance.current.bundleBorder(it) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (enabled) focusState.focusModifier else Modifier)
            .then(if (enabled) Modifier.tvFocusIndicator(focusState, ShapeCache.smooth12) else Modifier)
            .then(if (enabled) Modifier.combinedClickable(onClick = onClick) else Modifier)
            .then(if (!enabled) Modifier.alpha(0.55f) else Modifier),
        shape = ShapeCache.smooth12,
        border = borderStroke,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(modifier = Modifier.padding(10.dp)) {
            MediaImage(
                url = item.posterPath ?: "",
                fallbackUrls = listOfNotNull(enrichedPosterUrl),
                contentDescription = item.title,
                size = rememberDpDecodeSize(54.dp, 80.dp),
                modifier = Modifier
                    .size(width = 54.dp, height = 80.dp)
                    .clip(ShapeCache.smooth8),
                placeholderIcon = Tabler.Outline.Checks,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (airTime != null) {
                        AirTimeBadge(airTime)
                    }
                }
                if (episodeTag != null || !item.episodeTitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    val sub = listOfNotNull(episodeTag, item.episodeTitle).joinToString(" · ")
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(5.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ServiceBadge(item = item)
                    StatusPill(hasFile = item.hasFile, monitored = item.monitored)
                    if (flags.isWatchlist) {
                        HighlightBadge(
                            label = stringResource(Res.string.calendar_badge_watchlist),
                            color = MaterialTheme.colorScheme.primary,
                            icon = Tabler.Outline.Heart,
                        )
                    }
                    if (flags.isWatched) {
                        HighlightBadge(
                            label = stringResource(Res.string.calendar_badge_watched),
                            color = StatusColors.available,
                            icon = Tabler.Outline.Check,
                        )
                    }
                    if (flags.isRequested) {
                        HighlightBadge(
                            label = stringResource(Res.string.calendar_badge_requested),
                            color = StatusColors.requested,
                        )
                    }
                }
                val overview = item.overview
                if (!overview.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = overview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Wide 16:9 backdrop card (`BACKDROP` presentation mode) with gradient scrim,
 * release time/episode header, and status/watchlist/watched badges.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarBackdropCard(
    item: ArrCalendarItem,
    enrichedPosterUrl: String?,
    enrichedBackdropUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    flags: CalendarItemFlags = CalendarItemFlags(),
    use24hTime: Boolean = false,
) {
    val focusState = rememberTvFocusState()
    val episodeTag = formatEpisodeTag(item)
    val airTime = formatAirTimeLabel(item.airDateUtc, use24hTime)
    val primaryBg = item.backdropPath ?: enrichedBackdropUrl ?: item.posterPath ?: enrichedPosterUrl ?: ""
    val fallbacks = listOfNotNull(enrichedBackdropUrl, item.posterPath, enrichedPosterUrl).distinct()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (enabled) focusState.focusModifier else Modifier)
            .then(if (enabled) Modifier.tvFocusIndicator(focusState, ShapeCache.smooth12) else Modifier)
            .then(if (enabled) Modifier.combinedClickable(onClick = onClick) else Modifier)
            .then(if (!enabled) Modifier.alpha(0.55f) else Modifier),
        shape = ShapeCache.smooth12,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            MediaImage(
                url = primaryBg,
                fallbackUrls = fallbacks,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholderIcon = Tabler.Outline.Checks,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.15f),
                            0.45f to Color.Black.copy(alpha = 0.35f),
                            1.0f to Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (airTime != null) {
                    AirTimeBadge(airTime)
                }
                if (flags.isWatchlist) {
                    HighlightBadge(
                        label = stringResource(Res.string.calendar_badge_watchlist),
                        color = MaterialTheme.colorScheme.primary,
                        icon = Tabler.Outline.Heart,
                    )
                }
                if (flags.isWatched) {
                    HighlightBadge(
                        label = stringResource(Res.string.calendar_badge_watched),
                        color = StatusColors.available,
                        icon = Tabler.Outline.Check,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ServiceBadge(item = item)
                    StatusPill(hasFile = item.hasFile, monitored = item.monitored)
                    if (flags.isRequested) {
                        HighlightBadge(
                            label = stringResource(Res.string.calendar_badge_requested),
                            color = StatusColors.requested,
                        )
                    }
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOfNotNull(episodeTag, item.episodeTitle ?: item.overview)
                    .joinToString(" · ")
                    .takeIf { it.isNotBlank() }
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Compact 2:3 poster grid card (`CARDS` presentation mode).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarPosterGridCard(
    item: ArrCalendarItem,
    enrichedPosterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    flags: CalendarItemFlags = CalendarItemFlags(),
    use24hTime: Boolean = false,
) {
    val focusState = rememberTvFocusState()
    val episodeTag = formatEpisodeTag(item)
    val airTime = formatAirTimeLabel(item.airDateUtc, use24hTime)
    val borderStroke = when {
        flags.isWatchlist -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        flags.isWatched -> BorderStroke(1.dp, StatusColors.available.copy(alpha = 0.6f))
        else -> null
    }?.let { LocalThemeAppearance.current.bundleBorder(it) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (enabled) focusState.focusModifier else Modifier)
            .then(if (enabled) Modifier.tvFocusIndicator(focusState, ShapeCache.smooth12) else Modifier)
            .then(if (enabled) Modifier.combinedClickable(onClick = onClick) else Modifier)
            .then(if (!enabled) Modifier.alpha(0.55f) else Modifier),
        shape = ShapeCache.smooth12,
        border = borderStroke,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f),
            ) {
                MediaImage(
                    url = item.posterPath ?: "",
                    fallbackUrls = listOfNotNull(enrichedPosterUrl),
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholderIcon = Tabler.Outline.Checks,
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusPill(hasFile = item.hasFile, monitored = item.monitored)
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (flags.isWatchlist) {
                        Surface(
                            shape = ShapeCache.smoothPill,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        ) {
                            Icon(
                                imageVector = Tabler.Outline.Heart,
                                contentDescription = stringResource(Res.string.calendar_badge_watchlist),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(4.dp).size(12.dp),
                            )
                        }
                    }
                    if (flags.isWatched) {
                        Surface(
                            shape = ShapeCache.smoothPill,
                            color = StatusColors.available.copy(alpha = 0.9f),
                        ) {
                            Icon(
                                imageVector = Tabler.Outline.Check,
                                contentDescription = stringResource(Res.string.calendar_badge_watched),
                                tint = Color.Black,
                                modifier = Modifier.padding(4.dp).size(12.dp),
                            )
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(episodeTag, airTime).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AirTimeBadge(timeLabel: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Tabler.Outline.Clock,
                contentDescription = null,
                modifier = Modifier.size(11.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HighlightBadge(
    label: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.18f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(11.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ServiceBadge(item: ArrCalendarItem) {
    val (label, color) = when {
        item.shokoServerId != null -> "Shoko" to StatusColors.info
        item.mediaType == ArrMediaType.MOVIE -> "Radarr" to StatusColors.requested
        else -> "Sonarr" to StatusColors.pending
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.15f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun StatusPill(hasFile: Boolean, monitored: Boolean) {
    val (label, color) = when {
        hasFile -> stringResource(Res.string.calendar_badge_downloaded) to StatusColors.available
        monitored -> stringResource(Res.string.calendar_badge_monitored) to StatusColors.info
        else -> stringResource(Res.string.calendar_badge_unmonitored) to StatusColors.warning
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.15f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            fontWeight = FontWeight.Medium,
        )
    }
}

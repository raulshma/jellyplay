package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Star
import com.raulshma.jellyplay.core.designsystem.theme.RatingColors
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.SyncStatusColors
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import com.raulshma.jellyplay.core.ui.components.ParentalRatingPill
import com.raulshma.jellyplay.core.ui.components.formatOneDecimal
import com.raulshma.jellyplay.core.ui.components.rememberIs24HourFormat
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_ends_at
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import org.jetbrains.compose.resources.stringResource

// ── Section split: the header row's indicator + time labels ───────────────
// The SyncPlay header pill and the "Ends at HH:mm" label (+ its wall-clock
// helper). Moved verbatim from PlayerControls.kt as a composition-only
// section split (the VideoPlayerScreenOverlays.kt precedent): declarations
// are unchanged except `private` → `internal` where the root file calls the
// symbol (rememberEndsAtTime stays private — its only consumer,
// EndsAtLabel, moved with it). See the section-host map on PlayerControls.kt.

@Composable
internal fun SyncPlayHeaderIndicator(
    groupName: String,
    participantCount: Int,
    isSynced: Boolean,
    isSyncing: Boolean = false,
    onClick: () -> Unit,
) {
    val statusColor = when {
        isSynced -> SyncStatusColors.synced
        isSyncing -> SyncStatusColors.syncing
        else -> SyncStatusColors.else_
    }

    Surface(
        shape = ShapeCache.smoothPill,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = statusColor,
                modifier = Modifier.size(7.dp),
            ) {}
            Text(
                text = when {
                    isSynced -> "Synced"
                    isSyncing -> "Syncing"
                    else -> "Buffering"
                },
                color = statusColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = groupName,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = "$participantCount",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/**
 * Renders the "Ends at HH:mm" header label. Collects a minute-bucketed
 * projection of [currentPositionFlow] merged with a wall-clock minute timer
 * (only while [controlsVisible]) so steady 1x playback emits zero updates and
 * seeks, speed changes, or paused minute boundaries update accurately.
 */
@Composable
internal fun EndsAtLabel(
    currentPositionFlow: StateFlow<Long>,
    duration: Long,
    playbackSpeed: Float,
    controlsVisible: Boolean,
) {
    val endsAtMinuteFlow = remember(currentPositionFlow, duration, playbackSpeed, controlsVisible) {
        if (!controlsVisible) {
            emptyFlow()
        } else {
            val minuteTick = flow {
                while (true) {
                    val now = System.currentTimeMillis()
                    emit(Unit)
                    val msToNextMinute = 60_000L - (now % 60_000L)
                    delay(msToNextMinute.coerceAtLeast(1_000L))
                }
            }
            merge(
                currentPositionFlow.map { Unit },
                minuteTick,
            ).map {
                computeEndsAtMinute(currentPositionFlow.value, duration, playbackSpeed)
            }.distinctUntilChanged()
        }
    }
    val initialMinute = computeEndsAtMinute(currentPositionFlow.value, duration, playbackSpeed)
    val endsAtMinute by endsAtMinuteFlow.collectAsStateWithLifecycle(initialValue = initialMinute)
    val is24Hour = rememberIs24HourFormat()
    val pattern = if (is24Hour) "HH:mm" else "h:mm a"
    val formatter = remember(pattern) { SimpleDateFormat(pattern, Locale.getDefault()) }
    val endsAt = remember(endsAtMinute, formatter) {
        formatter.format(Date(endsAtMinute * 60_000L))
    }
    Text(
        text = stringResource(Res.string.player_video_ends_at, endsAt),
        style = MaterialTheme.typography.bodyMedium,
        // On-scrim ink (V-34): theme onSurface@0.8 washed out over bright
        // frames at the header's right edge.
        color = playerOnScrim().copy(alpha = 0.9f),
    )
}

private fun computeEndsAtMinute(
    currentPositionMs: Long,
    durationMs: Long,
    playbackSpeed: Float,
): Long {
    val remainingMs = (durationMs - currentPositionMs).coerceAtLeast(0L)
    val realRemainingMs = if (playbackSpeed > 0f) (remainingMs / playbackSpeed).toLong() else remainingMs
    return (System.currentTimeMillis() + realRemainingMs) / 60_000L
}

private val OsdCriticColor = StatusColors.error

/**
 * Compact header OSD rating cluster: board-aware parental rating pill,
 * community star score (e.g. `★ 8.4`), and critic percentage (e.g. `92%`).
 */
@Composable
internal fun OsdRatingsRow(
    officialRating: String?,
    communityRating: Float?,
    criticRating: Float?,
    modifier: Modifier = Modifier,
) {
    val rating = officialRating?.trim()?.takeIf { it.isNotEmpty() }
    val hasCommunity = communityRating != null && communityRating > 0f
    val hasCritic = criticRating != null && criticRating > 0f
    if (rating == null && !hasCommunity && !hasCritic) return

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (rating != null) {
            ParentalRatingPill(rating = rating)
        }
        if (hasCommunity) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = Tabler.Outline.Star,
                    contentDescription = null,
                    tint = RatingColors.starOnMedia,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = remember(communityRating) { formatOneDecimal(communityRating.toDouble()) },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                )
            }
        }
        if (hasCritic) {
            Text(
                text = "${criticRating.roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = OsdCriticColor,
            )
        }
    }
}

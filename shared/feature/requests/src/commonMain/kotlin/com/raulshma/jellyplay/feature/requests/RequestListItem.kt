package com.raulshma.jellyplay.feature.requests

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.flatPanelElevation
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestStatus
import com.raulshma.jellyplay.core.model.seerr.effectiveMediaStatus
import com.raulshma.jellyplay.core.model.seerr.kind
import com.raulshma.jellyplay.core.model.seerr.seerrToday
import com.raulshma.jellyplay.core.ui.components.DotLabel
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberInlineConfirm
import com.raulshma.jellyplay.core.ui.components.shortMonthDayYear
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_approve
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_cancel
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_decline
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_delete
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_delete_confirm
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_retry
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_dialog_approve_message
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_dialog_approve_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_dialog_decline_message
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_dialog_decline_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_fallback_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_metadata_modified
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_note_orphaned
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_time_days_ago
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_time_hours_ago
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_time_just_now
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_time_minutes_ago
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_time_months_ago
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_time_years_ago
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource

@Composable
fun RequestListItem(
    request: SeerrRequestItem,
    mediaInfo: RequestMediaInfo?,
    isAdmin: Boolean,
    actionInProgress: Boolean,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    /**
     * A moderation mark ([RequestNote]): an orphaned row ([RequestNote.Orphaned])
     * reads "Orphaned" where its status sits; a Coming Soon row carries its
     * release date under its title. Null — on every other list — adds nothing.
     */
    note: RequestNote? = null,
    onApprove: () -> Unit = {},
    onDecline: () -> Unit = {},
    onRetry: () -> Unit = {},
    onDelete: () -> Unit = {},
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val requestStatus = request.status
    var pendingApproval by remember(request.id) { mutableStateOf<SeerrRequestStatus?>(null) }
    val deleteConfirm = rememberInlineConfirm(request.id)

    val mediaStatus = remember(request.is4k, request.media.status, request.media.status4k) {
        request.effectiveMediaStatus()
    }
    val displayTitle = mediaInfo?.title ?: stringResource(Res.string.requests_fallback_title, request.media.tmdbId)

    val (statusLabelRes, statusColor) = requestStatusPresentation(
        requestStatus = requestStatus,
        mediaStatus = mediaStatus,
        unknownStatusColor = colorScheme.onSurfaceVariant,
    )
    // An orphaned row's status label (Processing, Available…) is exactly
    // what it no longer is — the mark takes its place.
    val orphaned = note is RequestNote.Orphaned
    val statusLabel = stringResource(if (orphaned) Res.string.requests_note_orphaned else statusLabelRes)
    val statusDotColor = if (orphaned) StatusColors.warning else statusColor
    // A Coming Soon row's release line. "Today" is read once per note while
    // it is on screen — it only has to be as fresh as the board the row was
    // sliced from.
    val releases = note as? RequestNote.Releases
    val releaseWait = remember(releases, request.type) {
        releases?.let { releaseWait(it, request.type, seerrToday(Clock.System.now())) }
    }
    val releaseText = releaseWait?.let { wait ->
        val date = wait.date
        if (date == null) stringResource(wait.resource()) else stringResource(wait.resource(), shortMonthDayYear(date))
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .focusIndicator(ShapeCache.smooth16)
            .clip(ShapeCache.smooth16)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = ShapeCache.smooth16,
        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.5f)
        else colorScheme.surfaceContainer.copy(alpha = 0.6f),
        tonalElevation = flatPanelElevation(1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Selection checkbox — only rendered while in selection mode.
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) colorScheme.primary else colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Text(
                            "✓",
                            color = colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
            }
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 72.dp)
                    .clip(ShapeCache.smooth8)
                    .background(colorScheme.onSurface.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center,
            ) {
                if (mediaInfo?.posterUrl != null) {
                    MediaImage(
                        url = mediaInfo.posterUrl,
                        contentDescription = displayTitle,
                        size = rememberDpDecodeSize(48.dp, 72.dp),
                        modifier = Modifier.size(width = 48.dp, height = 72.dp),
                        contentScale = ContentScale.Crop,
                        crossfade = true,
                    )
                } else {
                    Text(
                        text = if (request.kind == SeerrMediaKind.MOVIE) "🎬" else "📺",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colorScheme.onSurface,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    DotLabel(
                        text = statusLabel,
                        dotColor = statusDotColor,
                        labelColor = statusDotColor,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = request.type.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                    if (mediaInfo?.year != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = mediaInfo.year.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (request.seasons.isNotEmpty()) {
                    // Remembered join (the metadataText idiom below): a pure
                    // function of the request, not re-built per recomposition.
                    val seasonsText = remember(request) {
                        request.seasons.joinToString(", ") { "S${it.seasonNumber}" }
                    }
                    Text(
                        text = seasonsText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // A Coming Soon row's release line — what it is still waiting on.
                if (releaseText != null) {
                    Text(
                        text = releaseText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val metadataSeparator = " · "
                val modifiedPrefix = stringResource(Res.string.requests_metadata_modified, "").trim()
                val relativeTimeFormats = rememberRelativeTimeFormats()
                val metadataText = remember(request, modifiedPrefix, relativeTimeFormats) {
                    buildString {
                        append(request.requestedBy.username ?: request.requestedBy.email)
                        val requestedAgo = formatRelativeTime(request.createdAt, relativeTimeFormats)
                        if (requestedAgo != null) {
                            append(metadataSeparator)
                            append(requestedAgo)
                        }
                        if (request.modifiedBy != null && request.updatedAt != request.createdAt) {
                            val modifiedAgo = formatRelativeTime(request.updatedAt, relativeTimeFormats)
                            if (modifiedAgo != null) {
                                append(metadataSeparator)
                                append(if (modifiedPrefix.isEmpty()) modifiedAgo else "$modifiedPrefix $modifiedAgo")
                            }
                        }
                        val profileName = request.profileName
                        if (profileName != null) {
                            append(metadataSeparator)
                            append(profileName)
                        }
                    }
                }
                Text(
                    text = metadataText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isAdmin) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    // The action ladder comes from the shared table; the compact
                    // row keeps ONE button, so a FAILED request's delete leg is
                    // dropped here (the bottom sheet offers both).
                    val rowActions = requestActionsFor(requestStatus, isAdmin).let { actions ->
                        if (actions.size > 1) actions - RequestAction.DELETE else actions
                    }
                    when {
                        RequestAction.RETRY in rowActions -> {
                            FilledTonalButton(
                                onClick = onRetry,
                                enabled = !actionInProgress,
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .height(28.dp)
                                    .focusIndicator(),
                            ) {
                                Text(stringResource(Res.string.requests_action_retry), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        RequestAction.APPROVE in rowActions -> {
                            FilledTonalButton(
                                onClick = { pendingApproval = SeerrRequestStatus.APPROVED },
                                enabled = !actionInProgress,
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .height(28.dp)
                                    .focusIndicator(),
                            ) {
                                Text(stringResource(Res.string.requests_action_approve), style = MaterialTheme.typography.labelSmall)
                            }
                            FilledTonalButton(
                                onClick = { pendingApproval = SeerrRequestStatus.DECLINED },
                                enabled = !actionInProgress,
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .height(28.dp)
                                    .focusIndicator(),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colorScheme.errorContainer,
                                    contentColor = colorScheme.onErrorContainer,
                                ),
                            ) {
                                Text(stringResource(Res.string.requests_action_decline), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        RequestAction.DELETE in rowActions -> {
                            // Quiet at rest (V-48): a saturated error pill on
                            // every row dominated the trailing edge and
                            // invited mis-taps. The red fill now appears only
                            // in the armed confirm state.
                            FilledTonalButton(
                                onClick = {
                                    if (deleteConfirm.isConfirming) deleteConfirm.confirm(onDelete)
                                    else deleteConfirm.arm()
                                },
                                enabled = !actionInProgress,
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .height(28.dp)
                                    .focusIndicator(),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (deleteConfirm.isConfirming) {
                                        colorScheme.errorContainer
                                    } else {
                                        colorScheme.surfaceVariant
                                    },
                                    contentColor = if (deleteConfirm.isConfirming) {
                                        colorScheme.onErrorContainer
                                    } else {
                                        colorScheme.error
                                    },
                                ),
                            ) {
                                Text(
                                    stringResource(if (deleteConfirm.isConfirming) Res.string.requests_action_delete_confirm else Res.string.requests_action_delete),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingApproval?.let { approval ->
        val isApprove = approval == SeerrRequestStatus.APPROVED
        com.raulshma.jellyplay.core.ui.components.ConfirmDialog(
            title = stringResource(if (isApprove) Res.string.requests_dialog_approve_title else Res.string.requests_dialog_decline_title),
            message = stringResource(if (isApprove) Res.string.requests_dialog_approve_message else Res.string.requests_dialog_decline_message),
            confirmText = stringResource(if (isApprove) Res.string.requests_action_approve else Res.string.requests_action_decline),
            dismissText = stringResource(Res.string.requests_action_cancel),
            tone = if (isApprove) ConfirmTone.PRIMARY else ConfirmTone.DESTRUCTIVE,
            onConfirm = {
                if (isApprove) onApprove() else onDecline()
            },
            onDismiss = { pendingApproval = null },
        )
    }
}

/**
 * Locale-aware relative-time formats, resolved once per recomposition via
 * [stringResource] and threaded into [formatRelativeTime].
 */
internal class RelativeTimeFormats(
    val justNow: String,
    val minutesAgo: String,
    val hoursAgo: String,
    val daysAgo: String,
    val monthsAgo: String,
    val yearsAgo: String,
)

@Composable
internal fun rememberRelativeTimeFormats(): RelativeTimeFormats {
    return RelativeTimeFormats(
        justNow = stringResource(Res.string.requests_time_just_now),
        minutesAgo = stringResource(Res.string.requests_time_minutes_ago),
        hoursAgo = stringResource(Res.string.requests_time_hours_ago),
        daysAgo = stringResource(Res.string.requests_time_days_ago),
        monthsAgo = stringResource(Res.string.requests_time_months_ago),
        yearsAgo = stringResource(Res.string.requests_time_years_ago),
    )
}

/**
 * the java.time body moved to the [requestAgeMinutes] seam (routed through
 * core:ui's DateLabels actuals — the verbatim `OffsetDateTime`/`Duration`
 * pipeline is the jvmShared actual; see RequestTime.kt). The buckets
 * are integer-math over whole minutes and provably match the old
 * `Duration`-based thresholds:
 *  - `toMinutes() < 1`            -> minutes < 1 (also absorbs every negative
 *    "future stamp" duration, so the JVM truncate-vs-floor division delta
 *    below can never be observed);
 *  - `toHours() < 24`             -> minutes < 1440, label minutes / 60
 *    (floor-division equal to `toHours()` for all non-negative values);
 *  - `toDays() < 30` / `< 365`    -> minutes < 43200 / 525600;
 *  - `toDays() / 30` / `/ 365`    -> minutes / 43200 / 525600
 *    (nested floor division: floor(floor(m/1440)/30) == floor(m/43200)).
 */
internal fun formatRelativeTime(dateStr: String, formats: RelativeTimeFormats): String? {
    val minutes = requestAgeMinutes(dateStr) ?: return null
    return when {
        minutes < 1 -> formats.justNow
        minutes < 60 -> formatCount(formats.minutesAgo, minutes)
        minutes < 1_440 -> formatCount(formats.hoursAgo, minutes / 60)
        minutes < 43_200 -> formatCount(formats.daysAgo, minutes / 1_440)
        minutes < 525_600 -> formatCount(formats.monthsAgo, minutes / 43_200)
        else -> formatCount(formats.yearsAgo, minutes / 525_600)
    }
}

/**
 * The moderation rows' shared poster box: a 48x72 thumb where an absolute
 * [posterUrl] exists, else the kind's glyph on a tinted plate.
 */
@Composable
internal fun RequestsRowPoster(posterUrl: String?, kind: SeerrMediaKind, contentDescription: String) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 72.dp)
            .clip(ShapeCache.smooth8)
            .background(colorScheme.onSurface.copy(alpha = 0.1f)),
        contentAlignment = Alignment.Center,
    ) {
        if (posterUrl != null) {
            MediaImage(
                url = posterUrl,
                contentDescription = contentDescription,
                size = rememberDpDecodeSize(48.dp, 72.dp),
                modifier = Modifier.size(width = 48.dp, height = 72.dp),
                contentScale = ContentScale.Crop,
                crossfade = true,
            )
        } else {
            Text(
                text = if (kind == SeerrMediaKind.MOVIE) "🎬" else "📺",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
    }
}

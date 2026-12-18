package com.raulshma.jellyplay.feature.requests

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Adjustments
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.DownloadOff
import com.composables.icons.tabler.outline.ExternalLink
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.Trash
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.model.arr.ArrDownloadSummary
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestStatus
import com.raulshma.jellyplay.core.model.seerr.effectiveMediaStatus
import com.raulshma.jellyplay.core.model.seerr.kind
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberInlineConfirm
import com.raulshma.jellyplay.core.ui.components.downloads.QueueDeleteConfirmActions
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_approve
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_blocklist_search
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_decline
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_delete_confirm
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_delete_request
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_remove_from_service
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_remove_search
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_retry_request
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_action_view_media_details
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_approve_options_action
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_download
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_quality_profile
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_request_id
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_requested
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_requested_by
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_root_folder
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_seasons
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_tmdb_id
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_row_type
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_detail_year_type
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_download_in_queue
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_download_time_left
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_fallback_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_service_radarr
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_service_sonarr
import org.jetbrains.compose.resources.stringResource

/**
 * Request detail + admin actions sheet, hosted by [TvSafeSheet] (the
 * canonical TV/phone adapter). Declared pixel delta vs the former
 * hand-rolled phone branch: phone containerColor surfaceContainer →
 * surface — the core adapter's documented rule that the sheet matches the
 * app/screen background in every mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestDetailBottomSheet(
    request: SeerrRequestItem,
    mediaInfo: RequestMediaInfo?,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onApprove: () -> Unit = {},
    onDecline: () -> Unit = {},
    onRetry: () -> Unit = {},
    onDelete: () -> Unit = {},
    onRemoveFromService: () -> Unit = {},
    onNavigateToDetail: (tmdbId: Int, mediaType: String) -> Unit = { _, _ -> },
    /** Direct *arr download progress; null when no *arr server is configured or no download exists. */
    downloadProgress: ArrDownloadSummary? = null,
    /**
     * When non-null + [downloadProgress] present, renders queue-management
     * actions (remove / blocklist + search). Receives whether to add the
     * release to the blocklist and whether to search for a replacement.
     */
    onRemoveFromQueue: ((blocklist: Boolean, searchAgain: Boolean) -> Unit)? = null,
    /**
     * Opens "Approve with options" under the Approve / Decline row (null hides
     * it) — the edit-before-approve sheet, where a manager settles the server,
     * profile, folder, tags and requester before the approve goes out.
     */
    onApproveWithOptions: (() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val requestStatus = request.status
    val deleteConfirm = rememberInlineConfirm(request.id)
    val removeFromServiceConfirm = rememberInlineConfirm(request.id)
    // Overview expand-on-tap (V-49): the synopsis was permanently ellipsized
    // at 3 lines with no way to read the rest.
    var overviewExpanded by remember(request.id) { mutableStateOf(false) }
    val mediaStatus = remember(request.is4k, request.media.status, request.media.status4k) {
        request.effectiveMediaStatus()
    }
    val displayTitle = mediaInfo?.title ?: stringResource(Res.string.requests_fallback_title, request.media.tmdbId)

    val (statusLabelRes, statusColor) = requestStatusPresentation(
        requestStatus = requestStatus,
        mediaStatus = mediaStatus,
        unknownStatusColor = colorScheme.onSurfaceVariant,
    )
    val statusLabel = stringResource(statusLabelRes)

    // The java.time read moved to the [formatRequestedDate] seam
    // (verbatim `LocalDateTime.parse` + "MMM d, yyyy" on core:ui's jvmShared
    // actual — RequestTime.kt documents the equivalence).
    // The take(10) fallback is the original catch path.
    val formattedDate = remember(request.createdAt) {
        formatRequestedDate(request.createdAt) ?: request.createdAt.take(10)
    }

    val content: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 72.dp, height = 108.dp)
                        .clip(ShapeCache.smooth10)
                        .background(colorScheme.onSurface.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (mediaInfo?.posterUrl != null) {
                        MediaImage(
                            url = mediaInfo.posterUrl,
                            contentDescription = displayTitle,
                            modifier = Modifier.size(width = 72.dp, height = 108.dp),
                            contentScale = ContentScale.Crop,
                            crossfade = true,
                            size = rememberDpDecodeSize(72.dp, 108.dp),
                        )
                    } else {
                        Text(
                            text = if (request.kind == SeerrMediaKind.MOVIE) "🎬" else "📺",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    if (mediaInfo?.year != null) {
                        Text(
                            text = stringResource(
                                Res.string.requests_detail_year_type,
                                mediaInfo.year,
                                request.type.replaceFirstChar { it.uppercase() },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (!mediaInfo?.overview.isNullOrBlank()) {
                Text(
                    text = mediaInfo!!.overview!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = if (overviewExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { overviewExpanded = !overviewExpanded },
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow(stringResource(Res.string.requests_detail_row_request_id), "#${request.id}")
                DetailRow(stringResource(Res.string.requests_detail_row_type), request.type.replaceFirstChar { it.uppercase() })
                DetailRow(stringResource(Res.string.requests_detail_row_tmdb_id), request.media.tmdbId.toString())
                request.requestedBy.username?.let { DetailRow(stringResource(Res.string.requests_detail_row_requested_by), it) }
                DetailRow(stringResource(Res.string.requests_detail_row_requested), formattedDate)
                request.profileName?.let { DetailRow(stringResource(Res.string.requests_detail_row_quality_profile), it) }
                request.rootFolder?.let { DetailRow(stringResource(Res.string.requests_detail_row_root_folder), it) }
                if (request.seasons.isNotEmpty()) {
                    DetailRow(
                        stringResource(Res.string.requests_detail_row_seasons),
                        request.seasons.joinToString(", ") { "S${it.seasonNumber}" },
                    )
                }
                if (downloadProgress != null) {
                    // Direct *arr: show live percent + time-left.
                    val arrStatusText = stringResource(arrStatusPresentation(downloadProgress.status))
                    val text = buildString {
                        append(arrStatusText)
                        append(" · ")
                        append(downloadProgress.percent)
                        append('%')
                        downloadProgress.timeLeft?.takeIf { it.isNotBlank() }?.let {
                            append(" · ")
                            append(stringResource(Res.string.requests_download_time_left, it))
                        }
                    }
                    DetailRow(stringResource(Res.string.requests_detail_row_download), text)
                } else if (request.media.downloadStatus.isNotEmpty()) {
                    val downloadStatusText = request.media.downloadStatus
                        .mapNotNull { it.status }
                        .joinToString(", ")
                        .ifBlank { stringResource(Res.string.requests_download_in_queue) }
                    DetailRow(stringResource(Res.string.requests_detail_row_download), downloadStatusText)
                }
            }

            // ── Direct *arr queue management actions ──
            // Shown only when a live queue item exists for this request and
            // the caller wires the callbacks. The two legs are core:ui's
            // shared QueueDeleteConfirmActions cluster rendered horizontally
            // (the arrqueue screen stacks the same cluster's three legs inside
            // its confirm dialog) — this host's labels differ per locale, so
            // they stay this side's resources.
            if (downloadProgress != null && onRemoveFromQueue != null) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))
                QueueDeleteConfirmActions(
                    onChoose = onRemoveFromQueue,
                    removeSearchLabel = stringResource(Res.string.requests_action_remove_search),
                    blocklistSearchLabel = stringResource(Res.string.requests_action_blocklist_search),
                    horizontal = true,
                    searchActionIcon = Tabler.Outline.X,
                    buttonShape = ShapeCache.smooth12,
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))

            OutlinedButton(
                onClick = { onNavigateToDetail(request.media.tmdbId, request.type) },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusIndicator(),
                shape = ShapeCache.smooth12,
            ) {
                Icon(
                    Tabler.Outline.ExternalLink,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.requests_action_view_media_details))
            }

            if (isAdmin) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // The action ladder comes from the shared table (the same
                    // one the compact list row reads); placement/styling stay
                    // this surface's own — the sheet offers a FAILED request
                    // BOTH its retry and delete legs.
                    val actions = requestActionsFor(requestStatus, isAdmin)
                    if (RequestAction.RETRY in actions) {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusIndicator(),
                            shape = ShapeCache.smooth12,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StatusColors.info,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        ) {
                            Icon(Tabler.Outline.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.requests_action_retry_request), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (RequestAction.APPROVE in actions) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Button(
                                onClick = onApprove,
                                modifier = Modifier
                                    .weight(1f)
                                    .focusIndicator(),
                                shape = ShapeCache.smooth12,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StatusColors.available,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(Res.string.requests_action_approve), style = MaterialTheme.typography.labelLarge)
                            }
                            Button(
                                onClick = onDecline,
                                modifier = Modifier
                                    .weight(1f)
                                    .focusIndicator(),
                                shape = ShapeCache.smooth12,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StatusColors.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            ) {
                                Icon(Tabler.Outline.X, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(Res.string.requests_action_decline), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (onApproveWithOptions != null) {
                            OutlinedButton(
                                onClick = onApproveWithOptions,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusIndicator(),
                                shape = ShapeCache.smooth12,
                            ) {
                                Icon(Tabler.Outline.Adjustments, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(Res.string.requests_approve_options_action), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    if (RequestAction.DELETE in actions) {
                        OutlinedButton(
                            onClick = {
                                if (deleteConfirm.isConfirming) deleteConfirm.confirm(onDelete)
                                else deleteConfirm.arm()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusIndicator(),
                            shape = ShapeCache.smooth12,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = colorScheme.error,
                            ),
                        ) {
                            Icon(Tabler.Outline.Trash, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(
                                    if (deleteConfirm.isConfirming) Res.string.requests_action_delete_confirm
                                    else Res.string.requests_action_delete_request
                                )
                            )
                        }
                    }

                    // "Remove from Radarr/Sonarr" is only valid when Seerr reports
                    // the media as removable (canRemove). It is intentionally NOT
                    // gated on request status: a user may want to remove the
                    // download files even while a request is still pending.
                    //
                    // Hierarchy (V-49): this deletes the downloaded FILES
                    // (the wider blast radius), so it carries the filled
                    // error treatment + a distinct icon; "Delete Request"
                    // above deletes only the request record and stays
                    // outlined. The twin identical salmon outlines gave the
                    // two scopes no visual rank.
                    if (request.canRemove) {
                        val serviceLabel = stringResource(
                            if (request.kind == SeerrMediaKind.MOVIE) Res.string.requests_service_radarr
                            else Res.string.requests_service_sonarr
                        )
                        FilledTonalButton(
                            onClick = {
                                if (removeFromServiceConfirm.isConfirming) removeFromServiceConfirm.confirm(onRemoveFromService)
                                else removeFromServiceConfirm.arm()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusIndicator(),
                            shape = ShapeCache.smooth12,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colorScheme.errorContainer,
                                contentColor = colorScheme.onErrorContainer,
                            ),
                        ) {
                            Icon(Tabler.Outline.DownloadOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(
                                    if (removeFromServiceConfirm.isConfirming) Res.string.requests_action_delete_confirm
                                    else Res.string.requests_action_remove_from_service,
                                    serviceLabel
                                )
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
    TvSafeSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        content = content,
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

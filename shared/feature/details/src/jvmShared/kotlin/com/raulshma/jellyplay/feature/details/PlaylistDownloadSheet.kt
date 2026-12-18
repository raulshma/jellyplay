package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.size.Size
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.Download
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.adaptive.LocalJellyPlayUi
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_available_storage
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cancel
import com.raulshma.jellyplay.feature.details.generated.resources.detail_download_quality
import com.raulshma.jellyplay.feature.details.generated.resources.detail_estimated_size
import com.raulshma.jellyplay.feature.details.generated.resources.detail_not_enough_storage
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_all_downloaded
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_confirm
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_estimating
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_loading_all
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_none_selected
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_save_copy
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_selected
import com.raulshma.jellyplay.feature.details.generated.resources.detail_playlist_download_sheet_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_size_unknown
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.detail_deselect_all
import com.raulshma.jellyplay.core.ui.generated.resources.detail_downloaded_status
import com.raulshma.jellyplay.core.ui.generated.resources.detail_select_all

/**
 * The playlist download sheet: every swept entry as a checklist row
 * (already-downloaded entries locked, everything else selected until
 * deselected, Select all / Deselect all), the lazy byte estimate over the
 * resolved footprints of the QUEUED entries (re-folded per checklist toggle)
 * with the available-storage gate, and the Advanced quality chips — the
 * movie picker's storage line and Advanced block, over the series sheet's
 * checklist. Confirm hands the batch its selection ([playlistSheetBatchIds])
 * through the VM; it stays disabled while the sweep is incomplete (the batch
 * needs the whole list), a queued entry's footprint is still resolving (the
 * metered warning would be priced short), nothing is selected, or the
 * estimate exceeds the free space. Every entry already on the device still
 * confirms: nothing downloads, and the batch writes the playlist's offline
 * copy.
 *
 * State lives in [DownloadLifecycleActions] (`playlistSheet`); the entries
 * and downloaded ids arrive live from the screen so rows appended by a later
 * page join the open sheet. [sweepIncomplete] is the list's own "not final
 * yet" read (`PlaylistEntriesState.hasMore`) — never a row count against the
 * server's total, which includes entries a parental rating withholds.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistDownloadSheet(
    entries: List<PlaylistEntry>,
    sweepIncomplete: Boolean,
    downloadedIds: Set<String>,
    sheet: PlaylistDownloadSheetState,
    availableStorageProvider: suspend (isAudio: Boolean) -> StorageVolumeReading,
    posterUrl: (MediaItem) -> String,
    onToggle: (itemId: String) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onQualityChange: (DownloadQuality) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val queueIds = remember(entries, sheet.deselectedItemIds, downloadedIds) {
        playlistSheetQueueIds(entries, sheet.deselectedItemIds, downloadedIds)
    }
    val batchIds = remember(entries, sheet.deselectedItemIds, downloadedIds) {
        playlistSheetBatchIds(entries, sheet.deselectedItemIds, downloadedIds)
    }
    // Nothing to queue because every entry is on the device: Confirm's job is
    // the playlist's offline copy.
    val savesOnly = batchIds.isNotEmpty() && queueIds.isEmpty()
    val queueResolved = remember(sheet, queueIds) { playlistSheetQueueResolved(sheet, queueIds) }
    val videoStorage by produceState(initialValue = StorageVolumeReading(0L, "video")) {
        value = availableStorageProvider(false)
    }
    val audioStorage by produceState(initialValue = StorageVolumeReading(0L, "audio")) {
        value = availableStorageProvider(true)
    }
    val availableBytes = remember(entries, queueIds, audioStorage, videoStorage) {
        playlistSheetAvailableStorageBytes(entries, queueIds, audioStorage, videoStorage)
    }
    val estimateBytes = remember(sheet, queueIds) { playlistSheetEstimateBytes(sheet, queueIds) }
    val estimateText = when {
        estimateBytes != null -> localizedStorageSize(estimateBytes)
        // A queued entry has no footprint yet: its size is on its way.
        !queueResolved -> stringResource(Res.string.detail_playlist_download_estimating)
        else -> stringResource(Res.string.detail_size_unknown)
    }
    val enoughSpace = remember(entries, sheet, queueIds, audioStorage, videoStorage) {
        playlistSheetHasEnoughStorage(entries, sheet, queueIds, audioStorage, videoStorage)
    }
    val confirmEnabled = batchIds.isNotEmpty() && !sweepIncomplete && queueResolved && enoughSpace
    // Why Confirm is off, in the order a user meets it — and, once every
    // entry is on the device, what it does instead. A queued entry still
    // resolving explains itself on the storage line, not twice.
    val confirmHint: StringResource? = when {
        sweepIncomplete -> Res.string.detail_playlist_download_loading_all
        batchIds.isEmpty() -> Res.string.detail_playlist_download_none_selected
        savesOnly -> Res.string.detail_playlist_download_all_downloaded
        else -> null
    }
    val confirmLabel = if (savesOnly) {
        stringResource(Res.string.detail_playlist_download_save_copy)
    } else {
        stringResource(Res.string.detail_playlist_download_confirm, queueIds.size)
    }

    // Scrollable as a whole: on a short landscape screen the fixed parts alone
    // outgrow the sheet. The checklist keeps its bounded height, as
    // `scrollable` requires of every lazy list it holds.
    TvSafeSheet(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.detail_playlist_download_sheet_title),
        scrollable = true,
    ) {
        val isTv = LocalJellyPlayUi.current.isTv
        val sideInset = if (isTv) 0.dp else 24.dp
        var advancedExpanded by remember { mutableStateOf(false) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sideInset)
                .padding(bottom = sideInset),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── Storage gate (the movie picker's line, over the batch total) ──
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(Res.string.detail_estimated_size, estimateText),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.detail_available_storage, localizedStorageSize(availableBytes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!enoughSpace) {
                    Text(
                        text = stringResource(Res.string.detail_not_enough_storage),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            // ── Selection bar ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = pluralStringResource(Res.plurals.detail_playlist_download_selected, queueIds.size, queueIds.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onSelectAll) { Text(stringResource(CoreUiRes.string.detail_select_all)) }
                TextButton(onClick = onDeselectAll) { Text(stringResource(CoreUiRes.string.detail_deselect_all)) }
            }

            // ── Entry checklist ──
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(
                    entries,
                    key = { index, entry -> "${entry.item.id}:${entry.playlistItemId}:$index" },
                    contentType = { _, _ -> "playlistDownloadRow" },
                ) { index, entry ->
                    val downloaded = entry.item.id in downloadedIds
                    PlaylistDownloadRow(
                        index = index + 1,
                        entry = entry,
                        imageUrl = posterUrl(entry.item),
                        isDownloaded = downloaded,
                        isSelected = !downloaded && entry.item.id !in sheet.deselectedItemIds,
                        onToggle = onToggle,
                    )
                }
            }
            if (sweepIncomplete) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JellyPlayLoadingIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(Res.string.detail_playlist_download_loading_all),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ── Advanced (quality), the movie picker's block ──
            AdvancedToggleRow(
                expanded = advancedExpanded,
                hint = sheet.quality.displayName,
                onClick = { advancedExpanded = !advancedExpanded },
            )
            AnimatedVisibility(
                visible = advancedExpanded,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                    expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                    shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DownloadQuality.entries.forEach { quality ->
                        PickerChip(
                            label = quality.displayName,
                            selected = quality == sheet.quality,
                            onClick = { onQualityChange(quality) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            confirmHint?.let { hint ->
                Text(
                    text = stringResource(hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ── Actions ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.detail_cancel))
                }
                Spacer(Modifier.size(8.dp))
                Button(onClick = onConfirm, enabled = confirmEnabled) {
                    Text(confirmLabel)
                }
            }
        }
    }
}

/**
 * One checklist row: a downloaded entry is the locked row (tertiary tint,
 * "Downloaded", no toggle); otherwise the row toggles its selection — the
 * check mark leading, the series sheet's locked-row reading.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistDownloadRow(
    index: Int,
    entry: PlaylistEntry,
    imageUrl: String,
    isDownloaded: Boolean,
    isSelected: Boolean,
    onToggle: (itemId: String) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleControl)
    val container = when {
        isDownloaded -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
        isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)
    }
    val item = entry.item
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isDownloaded) 0.6f else 1f)
            .clip(ShapeCache.smooth12)
            .background(container)
            .then(focusState.focusModifier)
            .then(Modifier.tvFocusIndicator(focusState, ShapeCache.smooth12))
            .clickable(interactionSource = interactionSource, indication = null, enabled = !isDownloaded) {
                onToggle(item.id)
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when {
                isDownloaded -> Icon(
                    imageVector = Tabler.Outline.Download,
                    contentDescription = stringResource(CoreUiRes.string.detail_downloaded_status),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                isSelected -> Icon(
                    imageVector = Tabler.Outline.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 48.dp)
                .clip(ShapeCache.smooth8)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (imageUrl.isNotEmpty()) {
                MediaImage(
                    url = imageUrl,
                    contentDescription = null,
                    blurHash = item.blurHashes.primary,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    size = Size(108, 144),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "$index. ${item.name}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = if (isDownloaded) {
                stringResource(CoreUiRes.string.detail_downloaded_status)
            } else {
                remember(item) { formatPlaylistEntrySubtitle(item) }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

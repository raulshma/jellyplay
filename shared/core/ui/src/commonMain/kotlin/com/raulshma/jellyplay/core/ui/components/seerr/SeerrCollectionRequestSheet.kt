package com.raulshma.jellyplay.core.ui.components.seerr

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
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.seerr.CollectionRequestSlot
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.isPickable
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import com.raulshma.jellyplay.core.ui.generated.resources.core_retry
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_loading
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_request
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_select_all
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_available
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_pending
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_processing
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The batch collection-request sheet: one TMDB collection's member movies
 * with the pickable ones pre-picked, a Select-all switch, and the batch
 * request action. Stateless — the slot and every command are the caller's
 * ([com.raulshma.jellyplay.core.data.seerr.SeerrCollectionRequests]).
 * Disabled members (available / pending / processing) are listed with their
 * status but can never be picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeerrCollectionRequestSheet(
    slot: CollectionRequestSlot,
    onToggle: (tmdbId: Int, picked: Boolean) -> Unit,
    onToggleAll: (picked: Boolean) -> Unit,
    onRequest: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
) {
    if (slot == CollectionRequestSlot.Closed) return
    val ready = slot as? CollectionRequestSlot.Ready

    val content: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (slot) {
                is CollectionRequestSlot.Loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    JellyPlayCircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text(
                        text = stringResource(Res.string.core_ui_seerr_collection_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is CollectionRequestSlot.Failed -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = slot.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry, shape = ShapeCache.smooth12) {
                        Text(stringResource(Res.string.core_retry))
                    }
                }
                is CollectionRequestSlot.Ready -> {
                    Text(
                        text = slot.collection.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val allPicked = slot.selection.size == slot.requestable.size && slot.requestable.isNotEmpty()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ShapeCache.smooth12)
                            .focusIndicator()
                            .clickable { onToggleAll(!allPicked) }
                            .padding(vertical = 4.dp),
                    ) {
                        Checkbox(
                            checked = allPicked,
                            onCheckedChange = { onToggleAll(it == true) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(Res.string.core_ui_seerr_collection_select_all),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    slot.collection.parts.forEach { part ->
                        CollectionPartRow(
                            part = part,
                            picked = part.id in slot.selection,
                            pickable = slot.isPickable(part.id),
                            onToggle = { picked -> onToggle(part.id, picked) },
                        )
                    }
                }
                CollectionRequestSlot.Closed -> Unit
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, shape = ShapeCache.smooth12) {
                    Text(stringResource(Res.string.core_cancel))
                }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = onRequest,
                    enabled = ready != null && ready.selection.isNotEmpty(),
                    shape = ShapeCache.smooth12,
                    modifier = Modifier.focusIndicator(),
                ) {
                    Text(
                        stringResource(
                            Res.string.core_ui_seerr_collection_request,
                            ready?.selection?.size ?: 0,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    TvSafeSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        scrollable = true,
        content = content,
    )
}

/** One collection member: poster, title/year, pick controls or its status. */
@Composable
private fun CollectionPartRow(
    part: SeerrSearchItem,
    picked: Boolean,
    pickable: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val statusLabel = collectionDisabledStatusLabelRes(part.mediaInfo?.status)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth12)
            .then(if (pickable) Modifier.focusIndicator() else Modifier)
            .then(if (pickable) Modifier.clickable { onToggle(!picked) } else Modifier)
            .padding(vertical = 4.dp),
    ) {
        if (pickable) {
            Checkbox(
                checked = picked,
                onCheckedChange = onToggle,
                colors = CheckboxDefaults.colors(checkedColor = colorScheme.primary),
            )
        } else {
            Spacer(Modifier.width(48.dp))
        }
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 54.dp)
                .clip(ShapeCache.smooth8)
                .background(colorScheme.onSurface.copy(alpha = 0.1f)),
        ) {
            part.posterUrl?.let { url ->
                MediaImage(
                    url = url,
                    contentDescription = part.displayName,
                    modifier = Modifier.size(width = 36.dp, height = 54.dp),
                    contentScale = ContentScale.Crop,
                    size = rememberDpDecodeSize(36.dp, 54.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = part.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(
                part.year?.toString(),
                statusLabel?.let { stringResource(it) },
            ).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The status label a disabled member carries; pickable statuses read null. */
private fun collectionDisabledStatusLabelRes(status: SeerrMediaStatus?): StringResource? = when (status) {
    SeerrMediaStatus.AVAILABLE -> Res.string.core_ui_seerr_collection_status_available
    SeerrMediaStatus.PENDING -> Res.string.core_ui_seerr_collection_status_pending
    SeerrMediaStatus.PROCESSING -> Res.string.core_ui_seerr_collection_status_processing
    else -> null
}

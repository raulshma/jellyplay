package com.raulshma.jellyplay.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Check
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.MediaSourceType
import com.raulshma.jellyplay.core.model.MediaSourceVersionInfo
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_version_grouping_badge
import com.raulshma.jellyplay.core.ui.generated.resources.core_version_placeholder_badge
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import org.jetbrains.compose.resources.stringResource

/**
 * Shared full-width vertical version option card consumed by both the Details
 * screen's `VersionPickerSheet` and the in-player `PlayerSheet.Version`.
 *
 * Uses full horizontal width so multi-line plugin names (Gelato / AIOStreams)
 * and probed technical spec chips (resolution, video codec, audio, container,
 * size, bitrate) read cleanly on both mobile and TV without horizontal-card
 * truncation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VersionOptionCard(
    info: MediaSourceVersionInfo,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequesterModifier: Modifier = Modifier,
) {
    val focusState = rememberTvFocusState(focusedScale = 1.02f)
    val shape = ShapeCache.smooth16
    val primary = MaterialTheme.colorScheme.primary
    val containerColor = if (selected) {
        primary.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
    }
    val borderColor = if (selected) {
        primary.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    val borderWidth = if (selected) 1.5.dp else 1.dp

    val sourceTypeLabel = when (info.sourceType) {
        MediaSourceType.DEFAULT -> null
        MediaSourceType.GROUPING -> stringResource(Res.string.core_version_grouping_badge)
        MediaSourceType.PLACEHOLDER -> stringResource(Res.string.core_version_placeholder_badge)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusIndicator(focusState, shape)
            .clip(shape)
            .background(containerColor)
            .border(borderWidth, borderColor, shape)
            .then(focusState.focusModifier)
            .then(focusRequesterModifier)
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = info.headline,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            if (info.qualityBadge != null || sourceTypeLabel != null || selected) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    info.qualityBadge?.let { badge ->
                        VersionBadgePill(
                            text = badge,
                            containerColor = primary.copy(alpha = if (selected) 0.24f else 0.16f),
                            contentColor = primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    sourceTypeLabel?.let { label ->
                        VersionBadgePill(
                            text = label,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(primary.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Tabler.Outline.Check,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }

        val detailText = info.detailText
        if (!detailText.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            // Unbounded: plugin descriptors are published as short multi-line
            // listings and are rendered line for line (#237).
            Text(
                text = detailText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (info.specChips.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                info.specChips.forEach { chip ->
                    VersionBadgePill(
                        text = chip,
                        containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun VersionBadgePill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    fontWeight: FontWeight,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = fontWeight,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(ShapeCache.smooth8)
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

package com.raulshma.jellyplay.feature.library.random

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.ChevronDown
import com.composables.icons.tabler.outline.Dice
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.model.RandomPickerConfig
import com.raulshma.jellyplay.core.model.RandomPickerContainerKind
import com.raulshma.jellyplay.core.model.RandomPickerContainerRef
import com.raulshma.jellyplay.core.model.RandomPickerSource
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.SheetSection
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.feature.library.generated.resources.Res
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_current_first_hint
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_filters_title
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_include_movies
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_include_shows
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_kind_collection
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_kind_playlist
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_no_containers
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_pick
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_picking
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_pinned_choose
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_source_current_first
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_source_pinned
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_source_title
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_source_whole_library
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_subtitle
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_title
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_unwatched_only
import org.jetbrains.compose.resources.stringResource

/**
 * The Library-Wide Random Picker's configuration sheet: the source choice
 * (whole library / a pinned Playlist or Collection / the currently viewed
 * container first), the movies-shows-unwatched filters, and the Pick action.
 *
 * Stateless on purpose — the host ([RandomPickerSheetHost]) owns the config
 * flow, the container list and the pick — so the sheet is a plain function of
 * its inputs.
 *
 * @param hasActiveContext whether a Playlist/Collection is currently being
 *   viewed (drives the "current list first" explanatory hint).
 */
@OptIn(
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
fun RandomPickerSheet(
    config: RandomPickerConfig,
    onConfigChange: (RandomPickerConfig) -> Unit,
    containers: List<RandomPickerContainerRef>,
    hasActiveContext: Boolean,
    picking: Boolean,
    error: String?,
    onPick: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Fully expanded on open (V-53): the half-expanded stop left the
    // Filters heading down in the gesture zone with content sliced.
    TvSafeSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        scrollable = true,
    ) {
        SheetHeader(
            title = stringResource(Res.string.random_picker_title),
            icon = Tabler.Outline.Dice,
            subtitle = stringResource(Res.string.random_picker_subtitle),
            onClose = onDismiss,
        )

        SheetSection(title = stringResource(Res.string.random_picker_source_title)) {
            // Radio rows, not wrapping chips (V-53): the three sources are
            // mutually exclusive, and the FlowRow chips wrapped ragged 2+1
            // while reading as toggle filters.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SourceOptionRow(
                    label = stringResource(Res.string.random_picker_source_whole_library),
                    selected = config.source == RandomPickerSource.WHOLE_LIBRARY,
                    onClick = { onConfigChange(config.copy(source = RandomPickerSource.WHOLE_LIBRARY)) },
                )
                SourceOptionRow(
                    label = stringResource(Res.string.random_picker_source_pinned),
                    selected = config.source == RandomPickerSource.PINNED_CONTAINER,
                    onClick = { onConfigChange(config.copy(source = RandomPickerSource.PINNED_CONTAINER)) },
                )
                SourceOptionRow(
                    label = stringResource(Res.string.random_picker_source_current_first),
                    selected = config.source == RandomPickerSource.CURRENT_CONTEXT_FIRST,
                    onClick = { onConfigChange(config.copy(source = RandomPickerSource.CURRENT_CONTEXT_FIRST)) },
                )
            }
            if (config.source == RandomPickerSource.PINNED_CONTAINER ||
                config.source == RandomPickerSource.CURRENT_CONTEXT_FIRST
            ) {
                PinnedContainerPicker(
                    selected = config.pinnedContainer,
                    containers = containers,
                    onSelect = { ref -> onConfigChange(config.copy(pinnedContainer = ref)) },
                )
            }
            if (config.source == RandomPickerSource.CURRENT_CONTEXT_FIRST) {
                Text(
                    text = stringResource(Res.string.random_picker_current_first_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SheetSection(title = stringResource(Res.string.random_picker_filters_title)) {
            ToggleRow(
                label = stringResource(Res.string.random_picker_include_movies),
                checked = config.includeMovies,
                onCheckedChange = { onConfigChange(config.copy(includeMovies = it)) },
            )
            ToggleRow(
                label = stringResource(Res.string.random_picker_include_shows),
                checked = config.includeShows,
                onCheckedChange = { onConfigChange(config.copy(includeShows = it)) },
            )
            ToggleRow(
                label = stringResource(Res.string.random_picker_unwatched_only),
                checked = config.unwatchedOnly,
                onCheckedChange = { onConfigChange(config.copy(unwatchedOnly = it)) },
            )
        }

        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }

        Button(
            colors = primaryButtonColors(),
            onClick = onPick,
            enabled = !picking,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            if (picking) {
                JellyPlayCircularProgressIndicator(modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(12.dp))
            } else {
                Icon(imageVector = Tabler.Outline.Dice, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(if (picking) Res.string.random_picker_picking else Res.string.random_picker_pick))
        }
    }
}

@Composable
private fun SourceOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth12)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                else androidx.compose.ui.graphics.Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        androidx.compose.material3.RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(colors = settingsSwitchColors(), checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * The pinned-container selector: an outlined button opening a scrollable
 * menu of the user's Playlists and Collections (kind-suffixed so same-named
 * lists stay distinguishable).
 */
@Composable
private fun PinnedContainerPicker(
    selected: RandomPickerContainerRef?,
    containers: List<RandomPickerContainerRef>,
    onSelect: (RandomPickerContainerRef?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val chooseLabel = stringResource(Res.string.random_picker_pinned_choose)
    val collectionLabel = stringResource(Res.string.random_picker_kind_collection)
    val playlistLabel = stringResource(Res.string.random_picker_kind_playlist)

    Column(modifier = Modifier.padding(top = 8.dp)) {
        // Full-width selector field with a chevron (V-53): the former
        // wrap-content pill read as a disabled button.
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                selected?.name?.takeIf { it.isNotBlank() } ?: chooseLabel,
                maxLines = 1,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Tabler.Outline.ChevronDown,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        // Items sit DIRECTLY in the DropdownMenu: it measures its content
        // subtree with unbounded height to size the popup and scrolls
        // internally past [heightIn] itself. Nesting a verticalScroll Column
        // in here (the former shape) was measured with infinite max height
        // and crashed the sheet the moment the menu opened.
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            if (containers.isEmpty()) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.random_picker_no_containers), maxLines = 1) },
                    enabled = false,
                    onClick = {},
                )
            } else {
                containers.forEach { ref ->
                    val kindLabel = if (ref.kind == RandomPickerContainerKind.COLLECTION) collectionLabel else playlistLabel
                    DropdownMenuItem(
                        text = { Text("${ref.name} · $kindLabel", maxLines = 1) },
                        trailingIcon = if (selected != null && ref.id == selected.id && ref.kind == selected.kind) {
                            {
                                Icon(
                                    imageVector = Tabler.Outline.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onSelect(ref)
                        },
                    )
                }
            }
        }
    }
}

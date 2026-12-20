package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Plus
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrSeriesType
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_add_confirm
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_free_space
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_min_announced
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_min_in_cinemas
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_min_pre_release
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_min_released
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_minimum_availability
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_monitored
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_quality_profile
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_root_folder
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_search_after_add_movie
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_search_after_add_series
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_season_folder
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_series_type
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_server
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_type_anime
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_type_daily
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_type_standard
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_add_to_radarr
import com.raulshma.jellyplay.feature.details.generated.resources.detail_option_add_to_sonarr
import org.jetbrains.compose.resources.stringResource

/**
 * The Add-to-*arr sheet: server + quality-profile + root-folder
 * pickers over the chosen instance's real vocabulary, the monitored switch,
 * the kind-specific knobs (minimum availability for Radarr; season folders
 * + series type for Sonarr), and the post-add search toggle. All state and
 * verbs ride [ArrAddHolder]; this file only draws [ArrAddUiState].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArrAddSheet(
    state: ArrAddUiState,
    holder: ArrAddHolder,
) {
    val target = state.target ?: return
    val isRadarr = target.kind == ArrServiceKind.RADARR
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    TvSafeSheet(
        onDismissRequest = { holder.dismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            SheetHeader(
                title = stringResource(
                    if (isRadarr) Res.string.detail_option_add_to_radarr else Res.string.detail_option_add_to_sonarr,
                ),
                icon = Tabler.Outline.Plus,
                subtitle = target.title,
                onClose = { holder.dismiss() },
            )

            if (state.isLoading) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    JellyPlayCircularProgressIndicator(modifier = Modifier.size(40.dp))
                }
            } else {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Server picker — one chip per resolved instance.
                    if (state.options.size > 1) {
                        ArrAddFieldLabel(Res.string.detail_arr_server)
                        ChipRow {
                            state.options.forEach { option ->
                                FilterChip(
                                    colors = houseFilterChipColors(),
                                    selected = state.selectedServerId == option.serverId,
                                    onClick = { holder.selectServer(option.serverId) },
                                    label = { Text(option.serverName) },
                                )
                            }
                        }
                    }

                    val selected = state.selectedOptions
                    if (selected != null) {
                        if (selected.qualityProfiles.isNotEmpty()) {
                            ArrAddFieldLabel(Res.string.detail_arr_quality_profile)
                            ChipRow {
                                selected.qualityProfiles.forEach { profile ->
                                    FilterChip(
                                        colors = houseFilterChipColors(),
                                        selected = state.qualityProfileId == profile.id,
                                        onClick = { holder.selectQualityProfile(profile.id) },
                                        label = { Text(profile.name) },
                                    )
                                }
                            }
                        }

                        if (selected.rootFolders.isNotEmpty()) {
                            ArrAddFieldLabel(Res.string.detail_arr_root_folder)
                            ChipRow {
                                selected.rootFolders.forEach { folder ->
                                    val free = folder.freeSpaceBytes?.let {
                                        " · " + stringResource(Res.string.detail_arr_free_space, it.formatBytes())
                                    }.orEmpty()
                                    FilterChip(
                                        colors = houseFilterChipColors(),
                                        selected = state.rootFolderPath == folder.path,
                                        onClick = { holder.selectRootFolder(folder.path) },
                                        label = {
                                            Text(
                                                text = folder.path + free,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (isRadarr) {
                        ArrAddFieldLabel(Res.string.detail_arr_minimum_availability)
                        ChipRow {
                            ArrMinimumAvailability.entries.forEach { availability ->
                                FilterChip(
                                    colors = houseFilterChipColors(),
                                    selected = state.minimumAvailability == availability,
                                    onClick = { holder.setMinimumAvailability(availability) },
                                    label = { Text(stringResource(minimumAvailabilityLabel(availability))) },
                                )
                            }
                        }
                    } else {
                        ArrAddFieldLabel(Res.string.detail_arr_series_type)
                        ChipRow {
                            ArrSeriesType.entries.forEach { seriesType ->
                                FilterChip(
                                    colors = houseFilterChipColors(),
                                    selected = state.seriesType == seriesType,
                                    onClick = { holder.setSeriesType(seriesType) },
                                    label = { Text(stringResource(seriesTypeLabel(seriesType))) },
                                )
                            }
                        }
                        ArrAddSwitchRow(
                            labelRes = Res.string.detail_arr_season_folder,
                            checked = state.seasonFolder,
                            onCheckedChange = holder::setSeasonFolder,
                        )
                    }

                    ArrAddSwitchRow(
                        labelRes = Res.string.detail_arr_monitored,
                        checked = state.monitored,
                        onCheckedChange = holder::setMonitored,
                    )
                    ArrAddSwitchRow(
                        labelRes = if (isRadarr) {
                            Res.string.detail_arr_search_after_add_movie
                        } else {
                            Res.string.detail_arr_search_after_add_series
                        },
                        checked = state.searchAfterAdd,
                        onCheckedChange = holder::setSearchAfterAdd,
                    )

                    state.error?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.labelMedium,
                            color = StatusColors.error,
                        )
                    }

                    FilledTonalButton(
                        onClick = { holder.confirm() },
                        enabled = state.canConfirm,
                        shape = ShapeCache.smooth12,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(Res.string.detail_arr_add_confirm))
                    }
                }
            }
        }
    }
}

private fun minimumAvailabilityLabel(availability: ArrMinimumAvailability): org.jetbrains.compose.resources.StringResource =
    when (availability) {
        ArrMinimumAvailability.ANNOUNCED -> Res.string.detail_arr_min_announced
        ArrMinimumAvailability.IN_CINEMAS -> Res.string.detail_arr_min_in_cinemas
        ArrMinimumAvailability.RELEASED -> Res.string.detail_arr_min_released
        ArrMinimumAvailability.PRE_RELEASE -> Res.string.detail_arr_min_pre_release
    }

private fun seriesTypeLabel(seriesType: ArrSeriesType): org.jetbrains.compose.resources.StringResource =
    when (seriesType) {
        ArrSeriesType.STANDARD -> Res.string.detail_arr_type_standard
        ArrSeriesType.DAILY -> Res.string.detail_arr_type_daily
        ArrSeriesType.ANIME -> Res.string.detail_arr_type_anime
    }

@Composable
private fun ArrAddFieldLabel(labelRes: org.jetbrains.compose.resources.StringResource) {
    Text(
        text = stringResource(labelRes),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
private fun ArrAddSwitchRow(
    labelRes: org.jetbrains.compose.resources.StringResource,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Switch(colors = settingsSwitchColors(), checked = checked, onCheckedChange = onCheckedChange)
    }
}

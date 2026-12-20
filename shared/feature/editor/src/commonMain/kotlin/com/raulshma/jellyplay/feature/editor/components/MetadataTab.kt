package com.raulshma.jellyplay.feature.editor.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.ui.components.ImeAlertDialog
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.jellyPlayExposedDropdownMenu
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.RequestOrRestoreFocus
import com.raulshma.jellyplay.feature.editor.EditorLoadPhase
import com.raulshma.jellyplay.feature.editor.EditorUiEvent
import com.raulshma.jellyplay.feature.editor.EditorViewModel
import com.raulshma.jellyplay.feature.editor.generated.resources.Res
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_action_add
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_action_cancel
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_action_collapse
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_action_edit
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_action_expand
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_action_remove
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_add_new_placeholder
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_add_person
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_date_format_hint
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_day_friday
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_day_monday
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_day_saturday
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_day_sunday
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_day_thursday
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_day_tuesday
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_day_wednesday
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_edit_person
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_air_days
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_air_time
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_community_rating
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_critic_rating
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_custom_rating
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_display_order
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_end_date
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_episode_number
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_must_be_number
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_name
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_official_rating
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_original_title
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_overview
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_premiere_date
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_production_year
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_role
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_runtime_minutes
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_season_number
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_sort_title
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_status
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_tagline
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_title
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_type
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_all_metadata
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_genres
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_name
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_overview
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_parental_rating
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_people
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_production_locations
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_runtime
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_studios
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_field_tags
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_lock_individual_fields
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_order_absolute
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_order_aired
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_order_digital
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_order_dvd
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_order_production
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_role_as_format
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_actor
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_arranger
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_composer
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_conductor
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_director
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_guest_star
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_lyricist
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_producer
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_person_type_writer
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_save
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_dates_numbers
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_external_ids
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_general
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_genres
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_metadata_locking
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_people
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_ratings
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_series_settings
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_studios
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_section_tags
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_status_continuing
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_status_ended
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_status_unreleased
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun MetadataTab(
    viewModel: EditorViewModel,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Load veil: an explicitly-armless phase read — only the Loading arm
    // replaces the tab with the spinner; Ready and Failed fall through to the
    // tab body (a failed load renders whatever content fields survived,
    // exactly as the ex-`isLoading == false` path did).
    if (state.loadPhase is EditorLoadPhase.Loading) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
            LoadingIndicator()
        }
        return
    }

    val mediaType = state.mediaDetail?.item?.mediaType

    // The metadata form value slice (reads and writes go through the same
    // fields).
    val form = state.metadata.value

    val isTv = LocalTvMode.current
    val initialFocus = remember { FocusRequester() }
    RequestOrRestoreFocus(
        focusRequester = if (isTv) initialFocus else null,
        debugKey = "metadata_tab_init",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeader(
            title = stringResource(Res.string.editor_section_general),
            initiallyExpanded = true,
            modifier = Modifier.focusRequester(initialFocus),
        ) {
            OutlinedTextField(
                value = form.name,
                onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(name = it) }) },                label = { Text(stringResource(Res.string.editor_field_title)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = houseTextFieldColors(),
            )
            OutlinedTextField(
                value = form.originalTitle,
                onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(originalTitle = it) }) },                label = { Text(stringResource(Res.string.editor_field_original_title)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = houseTextFieldColors(),
            )
            OutlinedTextField(
                value = form.sortName,
                onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(sortName = it) }) },                label = { Text(stringResource(Res.string.editor_field_sort_title)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = houseTextFieldColors(),
            )
            OutlinedTextField(
                value = form.overview,
                onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(overview = it) }) },                label = { Text(stringResource(Res.string.editor_field_overview)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                maxLines = 8,
                colors = houseTextFieldColors(),
            )
            if (mediaType == MediaType.MOVIE || mediaType == MediaType.SERIES) {
                OutlinedTextField(
                    value = form.tagline,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(tagline = it) }) },                    label = { Text(stringResource(Res.string.editor_field_tagline)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = houseTextFieldColors(),
                )
            }
        }

        SectionHeader(title = stringResource(Res.string.editor_section_ratings)) {
            val communityInvalid = form.communityRating.isNotEmpty() && form.communityRating.toFloatOrNull() == null
            OutlinedTextField(
                value = form.communityRating,
                onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(communityRating = it) }) },                label = { Text(stringResource(Res.string.editor_field_community_rating)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = communityInvalid,
                supportingText = if (communityInvalid) { { Text(stringResource(Res.string.editor_field_must_be_number)) } } else null,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = houseTextFieldColors(),
            )
            if (mediaType == MediaType.MOVIE) {
                val criticInvalid = form.criticRating.isNotEmpty() && form.criticRating.toFloatOrNull() == null
                OutlinedTextField(
                    value = form.criticRating,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(criticRating = it) }) },                    label = { Text(stringResource(Res.string.editor_field_critic_rating)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = criticInvalid,
                    supportingText = if (criticInvalid) { { Text(stringResource(Res.string.editor_field_must_be_number)) } } else null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = houseTextFieldColors(),
                )
            }

            val parentalRatings = state.editorInfo?.parentalRatingOptions ?: emptyList()
            var officialExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = officialExpanded,
                onExpandedChange = { officialExpanded = it },
            ) {
                OutlinedTextField(
                    value = form.officialRating,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(officialRating = it) }) },                    label = { Text(stringResource(Res.string.editor_field_official_rating)) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = officialExpanded) },
                    colors = houseTextFieldColors(),
                )
                jellyPlayExposedDropdownMenu(
                    expanded = officialExpanded,
                    onDismissRequest = { officialExpanded = false },
                ) {
                    parentalRatings.forEach { rating ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(rating.name) },
                            onClick = {
                                viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(officialRating = rating.name) }); officialExpanded = false
                            },
                        )
                    }
                }
            }

            var customExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = customExpanded,
                onExpandedChange = { customExpanded = it },
            ) {
                OutlinedTextField(
                    value = form.customRating,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(customRating = it) }) },                    label = { Text(stringResource(Res.string.editor_field_custom_rating)) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = customExpanded) },
                    colors = houseTextFieldColors(),
                )
                jellyPlayExposedDropdownMenu(
                    expanded = customExpanded,
                    onDismissRequest = { customExpanded = false },
                ) {
                    parentalRatings.forEach { rating ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(rating.name) },
                            onClick = {
                                viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(customRating = rating.name) }); customExpanded = false
                            },
                        )
                    }
                }
            }
        }

        SectionHeader(title = stringResource(Res.string.editor_section_dates_numbers)) {
            val yearInvalid = form.productionYear.isNotEmpty() && form.productionYear.toIntOrNull() == null
            OutlinedTextField(
                value = form.productionYear,
                onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(productionYear = it) }) },                label = { Text(stringResource(Res.string.editor_field_production_year)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = yearInvalid,
                supportingText = if (yearInvalid) { { Text(stringResource(Res.string.editor_field_must_be_number)) } } else null,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = houseTextFieldColors(),
            )
            OutlinedTextField(
                value = form.premiereDate,
                onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(premiereDate = it) }) },                label = { Text(stringResource(Res.string.editor_field_premiere_date)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(stringResource(Res.string.editor_date_format_hint)) },
                colors = houseTextFieldColors(),
            )
            if (mediaType == MediaType.SERIES) {
                OutlinedTextField(
                    value = form.endDate,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(endDate = it) }) },                    label = { Text(stringResource(Res.string.editor_field_end_date)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(stringResource(Res.string.editor_date_format_hint)) },
                    colors = houseTextFieldColors(),
                )
                val runtimeInvalid = form.runtimeMinutes.isNotEmpty() && form.runtimeMinutes.toIntOrNull() == null
                OutlinedTextField(
                    value = form.runtimeMinutes,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(runtimeMinutes = it) }) },                    label = { Text(stringResource(Res.string.editor_field_runtime_minutes)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = runtimeInvalid,
                    supportingText = if (runtimeInvalid) { { Text(stringResource(Res.string.editor_field_must_be_number)) } } else null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = houseTextFieldColors(),
                )
            }
            if (mediaType == MediaType.EPISODE) {
                val indexInvalid = form.indexNumber.isNotEmpty() && form.indexNumber.toIntOrNull() == null
                OutlinedTextField(
                    value = form.indexNumber,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(indexNumber = it) }) },                    label = { Text(stringResource(Res.string.editor_field_episode_number)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = indexInvalid,
                    supportingText = if (indexInvalid) { { Text(stringResource(Res.string.editor_field_must_be_number)) } } else null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = houseTextFieldColors(),
                )
                OutlinedTextField(
                    value = form.parentIndexNumber,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(parentIndexNumber = it) }) },                    label = { Text(stringResource(Res.string.editor_field_season_number)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = houseTextFieldColors(),
                )
            }
        }

        if (mediaType == MediaType.SERIES) {
            SectionHeader(title = stringResource(Res.string.editor_section_series_settings)) {
                val statusLabel = remember { mapOf("Continuing" to Res.string.editor_status_continuing, "Ended" to Res.string.editor_status_ended, "Unreleased" to Res.string.editor_status_unreleased) }
                val displayOrderLabel = remember { mapOf("Aired" to Res.string.editor_order_aired, "Absolute" to Res.string.editor_order_absolute, "DVD" to Res.string.editor_order_dvd, "Digital" to Res.string.editor_order_digital, "Production" to Res.string.editor_order_production) }
                val dayLabel = remember {
                    listOf(
                        "Sunday" to Res.string.editor_day_sunday,
                        "Monday" to Res.string.editor_day_monday,
                        "Tuesday" to Res.string.editor_day_tuesday,
                        "Wednesday" to Res.string.editor_day_wednesday,
                        "Thursday" to Res.string.editor_day_thursday,
                        "Friday" to Res.string.editor_day_friday,
                        "Saturday" to Res.string.editor_day_saturday,
                    )
                }
                var statusExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = statusExpanded,
                    onExpandedChange = { statusExpanded = it },
                ) {
                    OutlinedTextField(
                        value = form.status,
                        onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(status = it) }) },                        label = { Text(stringResource(Res.string.editor_field_status)) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                        colors = houseTextFieldColors(),
                    )
                    jellyPlayExposedDropdownMenu(
                        expanded = statusExpanded,
                        onDismissRequest = { statusExpanded = false },
                    ) {
                        statusLabel.forEach { (status, labelRes) ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(labelRes)) },
                                onClick = {
                                    viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(status = status) }); statusExpanded = false
                                },
                            )
                        }
                    }
                }

                var displayExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = displayExpanded,
                    onExpandedChange = { displayExpanded = it },
                ) {
                    OutlinedTextField(
                        value = form.displayOrder,
                        onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(displayOrder = it) }) },                        label = { Text(stringResource(Res.string.editor_field_display_order)) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = displayExpanded) },
                        colors = houseTextFieldColors(),
                    )
                    jellyPlayExposedDropdownMenu(
                        expanded = displayExpanded,
                        onDismissRequest = { displayExpanded = false },
                    ) {
                        displayOrderLabel.forEach { (order, labelRes) ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(labelRes)) },
                                onClick = {
                                    viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(displayOrder = order) }); displayExpanded = false
                                },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = form.airTime,
                    onValueChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(airTime = it) }) },                    label = { Text(stringResource(Res.string.editor_field_air_time)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = houseTextFieldColors(),
                )

                Text(stringResource(Res.string.editor_field_air_days), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val dayKeys = dayLabel.map { it.first }
                    dayLabel.forEach { (day, labelRes) ->
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = day in form.airDays,
                            onClick = {
                                val newDays = if (day in form.airDays) {
                                    form.airDays - day
                                } else {
                                    (form.airDays + day).sortedBy { dayKeys.indexOf(it) }
                                }
                                viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(airDays = newDays) })                            },
                            label = { Text(stringResource(labelRes).take(3)) },
                        )
                    }
                }
            }
        }

        SectionHeader(title = stringResource(Res.string.editor_section_genres)) {
            EditableChipGroup(
                items = form.genres,
                onAdd = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(genres = (s.genres + it).sortedBy { g -> g.lowercase() }) }) },                onRemove = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(genres = s.genres - it) }) },            )
        }

        SectionHeader(title = stringResource(Res.string.editor_section_tags)) {
            EditableChipGroup(
                items = form.tags,
                onAdd = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(tags = (s.tags + it).sortedBy { t -> t.lowercase() }) }) },                onRemove = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(tags = s.tags - it) }) },            )
        }

        SectionHeader(title = stringResource(Res.string.editor_section_studios)) {
            EditableChipGroup(
                items = form.studios,
                onAdd = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(studios = (s.studios + it).sortedBy { st -> st.lowercase() }) }) },                onRemove = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(studios = s.studios - it) }) },            )
        }

        SectionHeader(title = stringResource(Res.string.editor_section_people)) {
            PeopleEditor(
                people = form.people,
                onAdd = { person -> viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(people = s.people + person) }) },                onRemove = { person -> viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(people = s.people - person) }) },                onUpdate = { old, new -> viewModel.onEvent(EditorUiEvent.UpdateField { s ->
                    s.copy(people = s.people.map { if (it == old) new else it })
                })
                },
            )
        }

        val externalIds = state.editorInfo?.externalIdInfos ?: emptyList()
        if (externalIds.isNotEmpty()) {
            SectionHeader(title = stringResource(Res.string.editor_section_external_ids)) {
                externalIds.forEach { extId ->
                    val currentValue = form.providerIds[extId.key] ?: ""
                    OutlinedTextField(
                        value = currentValue,
                        onValueChange = { newValue ->
                            viewModel.onEvent(EditorUiEvent.UpdateField { s ->
                                s.copy(providerIds = s.providerIds.toMutableMap().apply {
                                    if (newValue.isBlank()) remove(extId.key)
                                    else put(extId.key, newValue)
                                })
                            })
                        },
                        label = { Text(extId.name) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = houseTextFieldColors(),
                    )
                }
            }
        }

        SectionHeader(title = stringResource(Res.string.editor_section_metadata_locking)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(Res.string.editor_lock_all_metadata), modifier = Modifier.weight(1f))
                Switch(
                    colors = settingsSwitchColors(),
                    checked = form.lockData,
                    onCheckedChange = { viewModel.onEvent(EditorUiEvent.UpdateField { s -> s.copy(lockData = it) }) },                )
            }

            if (!form.lockData) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(Res.string.editor_lock_individual_fields), style = MaterialTheme.typography.titleSmall)
                val lockableFields = listOf(
                    "Name" to Res.string.editor_lock_field_name,
                    "Overview" to Res.string.editor_lock_field_overview,
                    "Genres" to Res.string.editor_lock_field_genres,
                    "OfficialRating" to Res.string.editor_lock_field_parental_rating,
                    "Cast" to Res.string.editor_lock_field_people,
                    "ProductionLocations" to Res.string.editor_lock_field_production_locations,
                    "Studios" to Res.string.editor_lock_field_studios,
                    "Tags" to Res.string.editor_lock_field_tags,
                    "Runtime" to Res.string.editor_lock_field_runtime,
                )
                lockableFields.forEach { (key, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Checkbox(
                            checked = key !in form.lockedFields,
                            onCheckedChange = { checked ->
                                viewModel.onEvent(EditorUiEvent.UpdateField { s ->
                                    s.copy(
                                        lockedFields = if (checked) {
                                            s.lockedFields - key
                                        } else {
                                            s.lockedFields + key
                                        }
                                    )
                                })
                            },
                        )
                        Text(stringResource(label), modifier = Modifier.focusIndicator().clickable {
                            val checked = key !in form.lockedFields
                            viewModel.onEvent(EditorUiEvent.UpdateField { s ->
                                s.copy(
                                    lockedFields = if (!checked) {
                                        s.lockedFields - key
                                    } else {
                                        s.lockedFields + key
                                    }
                                )
                            })
                        })
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun SectionHeader(
    title: String,
    initiallyExpanded: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .focusIndicator()
                .clickable { expanded = !expanded }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Tabler.Outline.ChevronUp else Tabler.Outline.ChevronDown,
                contentDescription = if (expanded) stringResource(Res.string.editor_action_collapse) else stringResource(Res.string.editor_action_expand),
            )
        }
        AnimatedVisibility(visible = expanded,
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec())
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditableChipGroup(
    items: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var newEntry by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxWidth()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEach { item ->
                InputChip(
                    selected = false,
                    onClick = { onRemove(item) },
                    label = { Text(item) },
                    trailingIcon = {
                        Icon(
                            Tabler.Outline.X,
                            contentDescription = stringResource(Res.string.editor_action_remove),
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = newEntry,
                onValueChange = { newEntry = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(Res.string.editor_add_new_placeholder)) },
                singleLine = true,
                colors = houseTextFieldColors(),
            )
            IconButton(
                onClick = {
                    if (newEntry.isNotBlank()) {
                        onAdd(newEntry.trim())
                        newEntry = ""
                    }
                },
            ) {
                Icon(Tabler.Outline.Plus, contentDescription = stringResource(Res.string.editor_action_add))
            }
        }
    }
}

@Composable
private fun PeopleEditor(
    people: List<com.raulshma.jellyplay.core.model.EditorPerson>,
    onAdd: (com.raulshma.jellyplay.core.model.EditorPerson) -> Unit,
    onRemove: (com.raulshma.jellyplay.core.model.EditorPerson) -> Unit,
    onUpdate: (old: com.raulshma.jellyplay.core.model.EditorPerson, new: com.raulshma.jellyplay.core.model.EditorPerson) -> Unit,
) {
    var showPersonDialog by remember { mutableStateOf<com.raulshma.jellyplay.core.model.EditorPerson?>(null) }
    var isNewPerson by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        people.forEach { person ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Tabler.Outline.User,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(person.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        person.role?.takeIf { it.isNotBlank() }
                            ?.let { stringResource(Res.string.editor_person_role_as_format, stringResource(personTypeLabelRes(person.type)), it) }
                            ?: stringResource(personTypeLabelRes(person.type)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = {
                    isNewPerson = false
                    showPersonDialog = person
                }) {
                    Icon(Tabler.Outline.ChevronDown, contentDescription = stringResource(Res.string.editor_action_edit))
                }
                IconButton(onClick = { onRemove(person) }) {
                    Icon(Tabler.Outline.Trash, contentDescription = stringResource(Res.string.editor_action_remove), tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        androidx.compose.material3.TextButton(onClick = {
            isNewPerson = true
            showPersonDialog = com.raulshma.jellyplay.core.model.EditorPerson()
        }) {
            Icon(Tabler.Outline.Plus, contentDescription = null)
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(Res.string.editor_add_person))
        }
    }

    showPersonDialog?.let { editingPerson ->
        PersonEditorDialog(
            person = editingPerson,
            isNew = isNewPerson,
            onDismiss = { showPersonDialog = null },
            onConfirm = { person ->
                if (isNewPerson) onAdd(person)
                else onUpdate(editingPerson, person)
                showPersonDialog = null
            },
        )
    }
}

private fun personTypeLabelRes(type: String): StringResource = when (type) {
    "Actor" -> Res.string.editor_person_type_actor
    "Director" -> Res.string.editor_person_type_director
    "Writer" -> Res.string.editor_person_type_writer
    "Producer" -> Res.string.editor_person_type_producer
    "Composer" -> Res.string.editor_person_type_composer
    "GuestStar" -> Res.string.editor_person_type_guest_star
    "Conductor" -> Res.string.editor_person_type_conductor
    "Lyricist" -> Res.string.editor_person_type_lyricist
    "Arranger" -> Res.string.editor_person_type_arranger
    else -> Res.string.editor_person_type_actor
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonEditorDialog(
    person: com.raulshma.jellyplay.core.model.EditorPerson,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (com.raulshma.jellyplay.core.model.EditorPerson) -> Unit,
) {
    var name by remember { mutableStateOf(person.name) }
    var role by remember { mutableStateOf(person.role ?: "") }
    var type by remember { mutableStateOf(person.type) }

    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) stringResource(Res.string.editor_add_person) else stringResource(Res.string.editor_edit_person)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.editor_field_name)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = houseTextFieldColors(),
                )
                val personTypes = listOf("Actor", "Director", "Writer", "Producer", "Composer", "GuestStar", "Conductor", "Lyricist", "Arranger")
                var typeExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = typeExpanded,
                    onExpandedChange = { typeExpanded = it },
                ) {
                    OutlinedTextField(
                        value = type,
                        onValueChange = { type = it },
                        label = { Text(stringResource(Res.string.editor_field_type)) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        colors = houseTextFieldColors(),
                    )
                    jellyPlayExposedDropdownMenu(
                        expanded = typeExpanded,
                        onDismissRequest = { typeExpanded = false },
                    ) {
                        personTypes.forEach { pType ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(personTypeLabelRes(pType))) },
                                onClick = { type = pType; typeExpanded = false },
                            )
                        }
                    }
                }
                if (type in listOf("Actor", "GuestStar")) {
                    OutlinedTextField(
                        value = role,
                        onValueChange = { role = it },
                        label = { Text(stringResource(Res.string.editor_field_role)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = houseTextFieldColors(),
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = {
                    onConfirm(
                        com.raulshma.jellyplay.core.model.EditorPerson(
                            id = person.id.ifBlank { @OptIn(kotlin.uuid.ExperimentalUuidApi::class) kotlin.uuid.Uuid.random().toString() },
                            name = name,
                            role = role.ifBlank { null },
                            type = type,
                            primaryImageTag = person.primaryImageTag,
                        )
                    )
                },
                enabled = name.isNotBlank(),
            ) { Text(stringResource(Res.string.editor_save)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(Res.string.editor_action_cancel)) }
        },
    )
}

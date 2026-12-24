package com.raulshma.jellyplay.feature.requests

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.SeerrRowMedia
import com.raulshma.jellyplay.core.model.SeerrRowSort
import com.raulshma.jellyplay.core.model.TmdbGenres
import com.raulshma.jellyplay.core.model.seerr.SEERR_CAST_ROLE
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrKeywordRef
import com.raulshma.jellyplay.core.model.seerr.SeerrSavedFilter
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_acting
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_apply
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_certifications
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_clear
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_from
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_genres
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_keywords
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_keywords_search_hint
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_languages
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_max
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_min
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_providers
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_roles
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_runtime
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_saved_cap
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_saved_delete_cd
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_saved_empty
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_saved_name_hint
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_saved_save
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_saved_title
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_score
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_search_languages_hint
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_sort
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_sort_newest
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_sort_popularity
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_sort_rating
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_title_filters
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_to
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_votes
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_without_genres
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_without_keywords
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_without_languages
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_discover_year
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_media_movies
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_media_tv
import org.jetbrains.compose.resources.stringResource

/** Cap on languages rendered at once (the search narrows; selected always show). */
private const val LANGUAGE_CHIP_CAP = 60

/**
 * The hub's filter sheet: edits a draft bundle (chips toggle it directly,
 * the numeric fields parse on Apply) and commits it whole. Options come
 * from the VM's lazily loaded lists; crew roles render only on the person
 * feed (the one feed that can check them).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SeerrDiscoverFiltersSheet(
    state: SeerrDiscoverUiState,
    onSearchKeywords: (String) -> Unit,
    onApply: (SeerrDiscoverParams) -> Unit,
    onDismiss: () -> Unit,
) {
    val media = if (state.mediaType == "tv") SeerrRowMedia.TV else SeerrRowMedia.MOVIE
    // Preselect the effective default sort (V-51): a blank stored sortBy
    // matched no chip, so the sheet opened with nothing selected.
    var draft by remember(state.params, state.mediaType) {
        mutableStateOf(
            if (state.params.sortBy.isNullOrBlank()) {
                state.params.copy(sortBy = SeerrRowSort.POPULARITY.apiValueFor(media))
            } else {
                state.params
            },
        )
    }
    var yearFrom by remember(state.params) { mutableStateOf(state.params.yearFrom?.toString().orEmpty()) }
    var yearTo by remember(state.params) { mutableStateOf(state.params.yearTo?.toString().orEmpty()) }
    var scoreMin by remember(state.params) { mutableStateOf(state.params.minVoteAverage.takeIf { it > 0f }?.toString().orEmpty()) }
    var scoreMax by remember(state.params) { mutableStateOf(state.params.maxVoteAverage.takeIf { it > 0f }?.toString().orEmpty()) }
    var votesMin by remember(state.params) { mutableStateOf(state.params.minVoteCount?.toString().orEmpty()) }
    var votesMax by remember(state.params) { mutableStateOf(state.params.maxVoteCount?.toString().orEmpty()) }
    var runtimeMin by remember(state.params) { mutableStateOf(state.params.minRuntimeMinutes?.toString().orEmpty()) }
    var runtimeMax by remember(state.params) { mutableStateOf(state.params.maxRuntimeMinutes?.toString().orEmpty()) }
    var languageQuery by remember { mutableStateOf("") }
    var keywordQuery by remember { mutableStateOf("") }
    var withoutKeywordQuery by remember { mutableStateOf("") }

    TvSafeSheet(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.requests_discover_title_filters),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Sort
            SheetSection(stringResource(Res.string.requests_discover_sort)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeerrRowSort.entries.forEach { sort ->
                        val value = sort.apiValueFor(media)
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = draft.sortBy == value,
                            onClick = { draft = draft.copy(sortBy = value) },
                            label = { Text(sortLabel(sort)) },
                        )
                    }
                }
            }

            // Numeric ranges
            SheetSection(stringResource(Res.string.requests_discover_year)) {
                RangeRow(
                    first = yearFrom, second = yearTo,
                    firstLabel = stringResource(Res.string.requests_discover_from),
                    secondLabel = stringResource(Res.string.requests_discover_to),
                    onFirst = { yearFrom = it }, onSecond = { yearTo = it },
                )
            }
            SheetSection(stringResource(Res.string.requests_discover_score)) {
                RangeRow(
                    first = scoreMin, second = scoreMax,
                    firstLabel = stringResource(Res.string.requests_discover_min),
                    secondLabel = stringResource(Res.string.requests_discover_max),
                    onFirst = { scoreMin = it }, onSecond = { scoreMax = it },
                )
            }
            SheetSection(stringResource(Res.string.requests_discover_votes)) {
                RangeRow(
                    first = votesMin, second = votesMax,
                    firstLabel = stringResource(Res.string.requests_discover_min),
                    secondLabel = stringResource(Res.string.requests_discover_max),
                    onFirst = { votesMin = it }, onSecond = { votesMax = it },
                )
            }
            SheetSection(stringResource(Res.string.requests_discover_runtime)) {
                RangeRow(
                    first = runtimeMin, second = runtimeMax,
                    firstLabel = stringResource(Res.string.requests_discover_min),
                    secondLabel = stringResource(Res.string.requests_discover_max),
                    onFirst = { runtimeMin = it }, onSecond = { runtimeMax = it },
                )
            }

            // Genres (the with-list rides the wire; the without-list is client-side)
            val genreTable = TmdbGenres.forMedia(media)
            SheetSection(stringResource(Res.string.requests_discover_genres)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    genreTable.forEach { genre ->
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = genre.id in draft.genreIds,
                            onClick = {
                                draft = draft.copy(
                                    genreIds = if (genre.id in draft.genreIds) {
                                        draft.genreIds - genre.id
                                    } else {
                                        draft.genreIds + genre.id
                                    },
                                )
                            },
                            label = { Text(genre.name) },
                        )
                    }
                }
            }
            SheetSection(stringResource(Res.string.requests_discover_without_genres)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    genreTable.forEach { genre ->
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = genre.id in draft.withoutGenreIds,
                            onClick = {
                                draft = draft.copy(
                                    withoutGenreIds = if (genre.id in draft.withoutGenreIds) {
                                        draft.withoutGenreIds - genre.id
                                    } else {
                                        draft.withoutGenreIds + genre.id
                                    },
                                )
                            },
                            label = { Text(genre.name) },
                        )
                    }
                }
            }

            // Languages (search narrows the offered list; picks always render)
            SheetSection(stringResource(Res.string.requests_discover_languages)) {
                OutlinedTextField(
                    value = languageQuery,
                    onValueChange = { languageQuery = it },
                    placeholder = { Text(stringResource(Res.string.requests_discover_search_languages_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = houseTextFieldColors(),
                )
                val visible = state.languageOptions
                    .filter { languageQuery.isBlank() || it.name.contains(languageQuery, ignoreCase = true) || it.iso.contains(languageQuery, ignoreCase = true) }
                    .take(LANGUAGE_CHIP_CAP)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    visible.forEach { option ->
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = option.iso in draft.originalLanguages,
                            onClick = {
                                draft = draft.copy(
                                    originalLanguages = if (option.iso in draft.originalLanguages) {
                                        draft.originalLanguages - option.iso
                                    } else {
                                        draft.originalLanguages + option.iso
                                    },
                                )
                            },
                            label = { Text(option.name) },
                        )
                    }
                }
            }
            SheetSection(stringResource(Res.string.requests_discover_without_languages)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.languageOptions
                        .filter { it.iso in draft.withoutOriginalLanguages || languageQuery.isBlank() }
                        .take(LANGUAGE_CHIP_CAP)
                        .forEach { option ->
                            FilterChip(
                                colors = houseFilterChipColors(),
                                selected = option.iso in draft.withoutOriginalLanguages,
                                onClick = {
                                    draft = draft.copy(
                                        withoutOriginalLanguages = if (option.iso in draft.withoutOriginalLanguages) {
                                            draft.withoutOriginalLanguages - option.iso
                                        } else {
                                            draft.withoutOriginalLanguages + option.iso
                                        },
                                    )
                                },
                                label = { Text(option.name) },
                            )
                        }
                }
            }

            // Certifications + providers (scoped by the hub's region inside the VM bundle)
            if (state.certificationOptions.isNotEmpty()) {
                SheetSection(stringResource(Res.string.requests_discover_certifications)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.certificationOptions.forEach { option ->
                            FilterChip(
                                colors = houseFilterChipColors(),
                                selected = option.certification in draft.certifications,
                                onClick = {
                                    draft = draft.copy(
                                        certifications = if (option.certification in draft.certifications) {
                                            draft.certifications - option.certification
                                        } else {
                                            draft.certifications + option.certification
                                        },
                                    )
                                },
                                label = { Text(option.certification) },
                            )
                        }
                    }
                }
            }
            if (state.watchProviderOptions.isNotEmpty()) {
                SheetSection(stringResource(Res.string.requests_discover_providers)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.watchProviderOptions.forEach { option ->
                            FilterChip(
                                colors = houseFilterChipColors(),
                                selected = option.id in draft.watchProviderIds,
                                onClick = {
                                    draft = draft.copy(
                                        watchProviderIds = if (option.id in draft.watchProviderIds) {
                                            draft.watchProviderIds - option.id
                                        } else {
                                            draft.watchProviderIds + option.id
                                        },
                                    )
                                },
                                label = { Text(option.name) },
                            )
                        }
                    }
                }
            }

            // Keywords (search results add; picks render removable)
            SheetSection(stringResource(Res.string.requests_discover_keywords)) {
                KeywordPicker(
                    picked = draft.keywordRefs,
                    query = keywordQuery,
                    results = state.keywordResults,
                    onQueryChange = {
                        keywordQuery = it
                        onSearchKeywords(it)
                    },
                    onToggle = { ref ->
                        draft = draft.copy(
                            keywordRefs = if (draft.keywordRefs.any { it.id == ref.id }) {
                                draft.keywordRefs.filterNot { it.id == ref.id }
                            } else {
                                draft.keywordRefs + ref
                            },
                        )
                    },
                )
            }
            SheetSection(stringResource(Res.string.requests_discover_without_keywords)) {
                KeywordPicker(
                    picked = draft.withoutKeywordRefs,
                    query = withoutKeywordQuery,
                    results = state.keywordResults,
                    onQueryChange = {
                        withoutKeywordQuery = it
                        onSearchKeywords(it)
                    },
                    onToggle = { ref ->
                        draft = draft.copy(
                            withoutKeywordRefs = if (draft.withoutKeywordRefs.any { it.id == ref.id }) {
                                draft.withoutKeywordRefs.filterNot { it.id == ref.id }
                            } else {
                                draft.withoutKeywordRefs + ref
                            },
                        )
                    },
                )
            }

            // Crew roles (person feed only — the one feed that can check them)
            if (state.feed is SeerrDiscoverFeed.Person && state.roleOptions.isNotEmpty()) {
                SheetSection(stringResource(Res.string.requests_discover_roles)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.roleOptions.forEach { role ->
                            FilterChip(
                                colors = houseFilterChipColors(),
                                selected = role in draft.crewRoles,
                                onClick = {
                                    draft = draft.copy(
                                        crewRoles = if (role in draft.crewRoles) {
                                            draft.crewRoles - role
                                        } else {
                                            draft.crewRoles + role
                                        },
                                    )
                                },
                                label = {
                                    Text(
                                        if (role == SEERR_CAST_ROLE) {
                                            stringResource(Res.string.requests_discover_acting)
                                        } else {
                                            role
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { onApply(SeerrDiscoverParams()) },
                ) {
                    Text(stringResource(Res.string.requests_discover_clear))
                }
                Button(
                    colors = primaryButtonColors(),
                    onClick = {
                        onApply(
                            draft.copy(
                                yearFrom = yearFrom.trim().toIntOrNull(),
                                yearTo = yearTo.trim().toIntOrNull(),
                                minVoteAverage = scoreMin.trim().replace(',', '.').toFloatOrNull() ?: 0f,
                                maxVoteAverage = scoreMax.trim().replace(',', '.').toFloatOrNull() ?: 0f,
                                minVoteCount = votesMin.trim().toIntOrNull(),
                                maxVoteCount = votesMax.trim().toIntOrNull(),
                                minRuntimeMinutes = runtimeMin.trim().toIntOrNull(),
                                maxRuntimeMinutes = runtimeMax.trim().toIntOrNull(),
                            ),
                        )
                    },
                ) {
                    Text(stringResource(Res.string.requests_discover_apply))
                }
            }
        }
    }
}

@Composable
private fun SheetSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun RangeRow(
    first: String,
    second: String,
    firstLabel: String,
    secondLabel: String,
    onFirst: (String) -> Unit,
    onSecond: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = first,
            onValueChange = onFirst,
            label = { Text(firstLabel) },
            singleLine = true,
            modifier = Modifier.weight(1f),
            colors = houseTextFieldColors(),
        )
        OutlinedTextField(
            value = second,
            onValueChange = onSecond,
            label = { Text(secondLabel) },
            singleLine = true,
            modifier = Modifier.weight(1f),
            colors = houseTextFieldColors(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeywordPicker(
    picked: List<SeerrKeywordRef>,
    query: String,
    results: List<SeerrKeywordRef>,
    onQueryChange: (String) -> Unit,
    onToggle: (SeerrKeywordRef) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (picked.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                picked.forEach { ref ->
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = true,
                        onClick = { onToggle(ref) },
                        label = { Text(ref.name) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(Res.string.requests_discover_keywords_search_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = houseTextFieldColors(),
        )
        if (results.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                results.take(20).forEach { ref ->
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = picked.any { it.id == ref.id },
                        onClick = { onToggle(ref) },
                        label = { Text(ref.name) },
                    )
                }
            }
        }
    }
}

@Composable
private fun sortLabel(sort: SeerrRowSort): String = when (sort) {
    SeerrRowSort.POPULARITY -> stringResource(Res.string.requests_discover_sort_popularity)
    SeerrRowSort.RATING -> stringResource(Res.string.requests_discover_sort_rating)
    SeerrRowSort.RELEASE_DATE -> stringResource(Res.string.requests_discover_sort_newest)
}

/**
 * The saved-filter profiles sheet: name-and-save the showing bundle, tap a
 * profile to apply it, trash to delete. The cap message renders when the VM
 * refused a save at the store's profile cap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeerrDiscoverSavedSheet(
    state: SeerrDiscoverUiState,
    onSaveCurrent: (String) -> Unit,
    onApply: (SeerrSavedFilter) -> Unit,
    onDelete: (String) -> Unit,
    onClearCapFlag: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    TvSafeSheet(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.requests_discover_saved_title),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (state.atSavedFilterCap) onClearCapFlag()
                    },
                    placeholder = { Text(stringResource(Res.string.requests_discover_saved_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = houseTextFieldColors(),
                )
                Button(
                    colors = primaryButtonColors(),
                    onClick = {
                        onSaveCurrent(name)
                        name = ""
                    },
                    enabled = name.isNotBlank(),
                ) {
                    Text(stringResource(Res.string.requests_discover_saved_save))
                }
            }
            if (state.atSavedFilterCap) {
                Text(
                    stringResource(Res.string.requests_discover_saved_cap),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (state.savedFilters.isEmpty()) {
                Text(
                    stringResource(Res.string.requests_discover_saved_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.savedFilters.forEach { filter ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onApply(filter) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "${filter.name} · " + stringResource(
                                if (filter.mediaType == "tv") {
                                    Res.string.requests_media_tv
                                } else {
                                    Res.string.requests_media_movies
                                },
                            ),
                        )
                    }
                    IconButton(onClick = { onDelete(filter.id) }) {
                        Icon(
                            Tabler.Outline.Trash,
                            contentDescription = stringResource(Res.string.requests_discover_saved_delete_cd),
                        )
                    }
                }
            }
        }
    }
}

package com.raulshma.jellyplay.feature.requests

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowDown
import com.composables.icons.tabler.outline.ArrowUp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSort
import com.raulshma.jellyplay.core.ui.animation.horizontalFadingEdges
import com.raulshma.jellyplay.core.ui.components.SearchField
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_status_open
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_status_resolved
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_cd_sort_direction
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_filter_all
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_filter_approved
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_filter_available
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_filter_failed
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_filter_mine
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_filter_pending
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_filter_processing
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_filter_unavailable
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_media_all
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_media_movies
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_media_tv
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_search_placeholder
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_section_coming_soon
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_section_history
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_section_issues
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_sort_modified
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_sort_recent
import org.jetbrains.compose.resources.stringResource

/**
 * The requests screen's filter bar: the free-text search, the list chips —
 * the request filters, then the moderation sections (Coming Soon, Issues,
 * History) — and under them the options of the list showing
 * ([RequestsBarRow]): media type, sort and "mine" on the request list; media
 * type and "mine" on Coming Soon, which always orders by release; Open /
 * Resolved on Issues; nothing on History.
 *
 * A filter chip reads selected only on the request list — a section leaves
 * every filter unlit — and tapping one lands back on the list under it.
 */
@Composable
fun RequestsFilterBar(
    filters: RequestsFilterState,
    isAdmin: Boolean,
    section: RequestsSection?,
    onSectionChange: (RequestsSection) -> Unit,
    onFilterChange: (SeerrRequestFilter) -> Unit,
    onMediaTypeChange: (String?) -> Unit,
    onSortChange: (SeerrRequestSort) -> Unit,
    onSortDirectionToggle: () -> Unit,
    onMyRequestsToggle: () -> Unit,
    onSearchChange: (String) -> Unit,
    /** Hides the Issues section for an account that may not view issues. */
    showIssuesTab: Boolean = true,
) {
    val currentFilter = filters.filter
    val currentMediaType = filters.mediaType
    val currentSort = filters.sort
    val currentSortDirection = filters.sortDirection
    val showMyRequestsOnly = filters.showMyRequestsOnly
    val searchQuery = filters.searchQuery
    val colorScheme = MaterialTheme.colorScheme
    val filterScrollState = rememberScrollState()
    val optionsScrollState = rememberScrollState()
    val barRow = RequestsBarRow.of(section)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Free-text search. Debounced at the VM layer so each keystroke
        // doesn't fire a request. The issues and the history take no search.
        if (barRow.searchable) {
            SearchField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = stringResource(Res.string.requests_search_placeholder),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalFadingEdges(filterScrollState)
                .horizontalScroll(filterScrollState),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SeerrRequestFilter.entries.forEach { filter ->
                val isSelected = section == null && currentFilter == filter
                FilterChip(
                    selected = isSelected,
                    onClick = { onFilterChange(filter) },
                    modifier = Modifier.focusIndicator(ShapeCache.smoothPill),
                    label = {
                        Text(
                            stringResource(
                                when (filter) {
                                    SeerrRequestFilter.ALL -> Res.string.requests_filter_all
                                    SeerrRequestFilter.PENDING -> Res.string.requests_filter_pending
                                    SeerrRequestFilter.APPROVED -> Res.string.requests_filter_approved
                                    SeerrRequestFilter.PROCESSING -> Res.string.requests_filter_processing
                                    SeerrRequestFilter.AVAILABLE -> Res.string.requests_filter_available
                                    SeerrRequestFilter.UNAVAILABLE -> Res.string.requests_filter_unavailable
                                    SeerrRequestFilter.FAILED -> Res.string.requests_filter_failed
                                }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colorScheme.primary.copy(alpha = 0.2f),
                        selectedLabelColor = colorScheme.primary,
                        containerColor = colorScheme.onSurface.copy(alpha = 0.06f),
                        labelColor = colorScheme.onSurfaceVariant,
                    ),
                    border = null,
                )
            }

            BarDivider()

            SectionChip(
                label = stringResource(Res.string.requests_section_coming_soon),
                selected = section == RequestsSection.ComingSoon,
                onClick = { onSectionChange(RequestsSection.ComingSoon) },
            )
            if (showIssuesTab) {
                SectionChip(
                    label = stringResource(Res.string.requests_section_issues),
                    selected = section is RequestsSection.Issues,
                    onClick = { onSectionChange(RequestsSection.Issues()) },
                )
            }
            SectionChip(
                label = stringResource(Res.string.requests_section_history),
                selected = section == RequestsSection.History,
                onClick = { onSectionChange(RequestsSection.History) },
            )
        }

        if (barRow != RequestsBarRow.NONE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalFadingEdges(optionsScrollState)
                    .horizontalScroll(optionsScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (barRow) {
                    RequestsBarRow.FILTERS, RequestsBarRow.COMING_SOON -> {
                        listOf(null, "movie", "tv").forEach { type ->
                            val label = when (type) {
                                null -> stringResource(Res.string.requests_media_all)
                                "movie" -> stringResource(Res.string.requests_media_movies)
                                else -> stringResource(Res.string.requests_media_tv)
                            }
                            val isSelected = currentMediaType == type
                            FilterChip(
                                selected = isSelected,
                                onClick = { onMediaTypeChange(type) },
                                modifier = Modifier.focusIndicator(ShapeCache.smoothPill),
                                label = {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                // One selected treatment across the whole bar
                                // (V-48): the media-type row previously used
                                // secondaryContainer while the status row used
                                // primary — twin "All" pills, twin colors.
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colorScheme.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = colorScheme.primary,
                                    containerColor = colorScheme.onSurface.copy(alpha = 0.06f),
                                    labelColor = colorScheme.onSurfaceVariant,
                                ),
                                border = null,
                            )
                        }

                        // Coming Soon always orders by release: no sort to offer.
                        if (barRow == RequestsBarRow.FILTERS) {
                            BarDivider()

                            listOf(
                                SeerrRequestSort.ADDED to stringResource(Res.string.requests_sort_recent),
                                SeerrRequestSort.MODIFIED to stringResource(Res.string.requests_sort_modified),
                            ).forEach { (sort, label) ->
                                val isSelected = currentSort == sort
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onSortChange(sort) },
                                    modifier = Modifier.focusIndicator(ShapeCache.smoothPill),
                                    label = {
                                        Text(label, style = MaterialTheme.typography.labelSmall)
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colorScheme.primary.copy(alpha = 0.2f),
                                        selectedLabelColor = colorScheme.primary,
                                        containerColor = colorScheme.onSurface.copy(alpha = 0.06f),
                                        labelColor = colorScheme.onSurfaceVariant,
                                    ),
                                    border = null,
                                )
                            }

                            androidx.compose.material3.IconButton(
                                onClick = onSortDirectionToggle,
                                modifier = Modifier
                                    .size(32.dp)
                                    .focusIndicator(CircleShape),
                            ) {
                                Icon(
                                    if (currentSortDirection == RequestsSortDirection.DESC) Tabler.Outline.ArrowDown else Tabler.Outline.ArrowUp,
                                    contentDescription = stringResource(Res.string.requests_cd_sort_direction),
                                    modifier = Modifier.size(16.dp),
                                    tint = colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (isAdmin) {
                            BarDivider()

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .focusIndicator(ShapeCache.smooth8)
                                    .clip(ShapeCache.smooth8)
                                    .clickable { onMyRequestsToggle() }
                                    .padding(horizontal = 4.dp),
                            ) {
                                Text(
                                    stringResource(Res.string.requests_filter_mine),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (showMyRequestsOnly) colorScheme.primary else colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(4.dp))
                                Switch(
                                    checked = showMyRequestsOnly,
                                    onCheckedChange = { onMyRequestsToggle() },
                                    colors = SwitchDefaults.colors(
                                        checkedTrackColor = colorScheme.primary,
                                    ),
                                    modifier = Modifier.height(24.dp),
                                )
                            }
                        }
                    }

                    RequestsBarRow.ISSUE_TABS -> {
                        val open = (section as? RequestsSection.Issues)?.open ?: true
                        IssueTabChip(
                            label = stringResource(CoreUiRes.string.core_ui_seerr_issue_status_open),
                            selected = open,
                            onClick = { onSectionChange(RequestsSection.Issues(open = true)) },
                        )
                        IssueTabChip(
                            label = stringResource(CoreUiRes.string.core_ui_seerr_issue_status_resolved),
                            selected = !open,
                            onClick = { onSectionChange(RequestsSection.Issues(open = false)) },
                        )
                    }

                    RequestsBarRow.NONE -> Unit
                }
            }
        }

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))
    }
}

/** One moderation section's chip on the list row — the filter chips' own tint. */
@Composable
private fun SectionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.focusIndicator(ShapeCache.smoothPill),
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = colorScheme.primary.copy(alpha = 0.2f),
            selectedLabelColor = colorScheme.primary,
            containerColor = colorScheme.onSurface.copy(alpha = 0.06f),
            labelColor = colorScheme.onSurfaceVariant,
        ),
        border = null,
    )
}

/** The Issues section's Open / Resolved tabs — the options row's secondary tint. */
@Composable
private fun IssueTabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.focusIndicator(ShapeCache.smoothPill),
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = colorScheme.primary.copy(alpha = 0.2f),
            selectedLabelColor = colorScheme.primary,
            containerColor = colorScheme.onSurface.copy(alpha = 0.06f),
            labelColor = colorScheme.onSurfaceVariant,
        ),
        border = null,
    )
}

/** The hairline between two chip groups of a row. */
@Composable
private fun BarDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(20.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    )
}

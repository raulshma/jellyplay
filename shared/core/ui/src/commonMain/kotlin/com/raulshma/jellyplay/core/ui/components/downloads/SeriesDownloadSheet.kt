package com.raulshma.jellyplay.core.ui.components.downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronDown
import com.composables.icons.tabler.outline.ChevronRight
import com.composables.icons.tabler.outline.Download
import com.composables.icons.tabler.outline.Radar
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.components.SeasonEpisodeRowTints
import com.raulshma.jellyplay.core.ui.components.SeasonHeaderRow
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberMultiEpisodeSelectionForDownload
import com.raulshma.jellyplay.core.ui.components.seasonDividerItem
import com.raulshma.jellyplay.core.ui.components.seasonEpisodeItems
import com.raulshma.jellyplay.core.ui.components.seasonHeaderItem
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.detail_cancel
import com.raulshma.jellyplay.core.ui.generated.resources.detail_deselect_all
import com.raulshma.jellyplay.core.ui.generated.resources.detail_download_series_subtitle
import com.raulshma.jellyplay.core.ui.generated.resources.detail_download_series_title
import com.raulshma.jellyplay.core.ui.generated.resources.detail_downloaded_count_format
import com.raulshma.jellyplay.core.ui.generated.resources.detail_downloaded_status
import com.raulshma.jellyplay.core.ui.generated.resources.detail_episode_count
import com.raulshma.jellyplay.core.ui.generated.resources.detail_episodes_selected
import com.raulshma.jellyplay.core.ui.generated.resources.detail_no_episodes_available
import com.raulshma.jellyplay.core.ui.generated.resources.detail_queuing
import com.raulshma.jellyplay.core.ui.generated.resources.detail_select_all
import com.raulshma.jellyplay.core.ui.generated.resources.download_sheet_auto_download
import com.raulshma.jellyplay.core.ui.generated.resources.download_sheet_new_episodes
import com.raulshma.jellyplay.core.ui.generated.resources.download_sheet_policy_ask
import com.raulshma.jellyplay.core.ui.generated.resources.download_sheet_policy_default
import com.raulshma.jellyplay.core.ui.generated.resources.download_sheet_policy_instant
import com.raulshma.jellyplay.core.ui.generated.resources.download_sheet_policy_never
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The host-supplied half of the sheet's auto-download section: the arm
 * content rendered at the top of the expanded section (the detail
 * screen's arm row; null-content on hosts with no arm action, e.g. home)
 * plus an optional one-line summary PREFIX for the collapsed disclosure
 * row (e.g. the armed state), composed ahead of the sheet's own policy
 * label — bundled because the two always travel together from the one
 * host that supplies an arm action.
 */
@Immutable
data class SeriesDownloadAutoSection(
    /** Arm-without-enqueueing content; null renders the policy chips alone. */
    val content: (@Composable () -> Unit)? = null,
    /** Collapsed-summary prefix (e.g. "Armed"); null shows the policy label alone. */
    val summary: String? = null,
)

/**
 * Series download sheet: per-season episode picker for enqueueing downloads.
 * Shared by the media detail screen (its Download button / deep link) and the
 * home quick-action sheet (long-press Download on a series card) — both hosts
 * supply seasons/episodes from their own data seams and execute the batch
 * through their own download intake. Purely presentational; selection state
 * lives in [rememberMultiEpisodeSelectionForDownload].
 *
 * Already-downloaded episodes ([downloadedEpisodeIds]) render as locked rows
 * (tertiary tint, non-selectable) so a partially downloaded series shows what
 * remains.
 *
 * The auto-download controls (the host's [SeriesDownloadAutoSection]
 * arm content plus the new-episode policy chips) live in ONE
 * collapsed-by-default disclosure section under the header — a single
 * compact row naming the section and summarising it (the host's
 * [SeriesDownloadAutoSection.summary] prefix, e.g. the armed state,
 * composed ahead of the selected chip's policy label so neither hides
 * the other) — so the episode picker, the sheet's actual job, owns the
 * screen. Expanding reveals the arm row and the chips exactly as they
 * rendered standalone before.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SeriesDownloadSheet(
    seasons: List<MediaItem>,
    episodes: Map<String, List<MediaItem>>,
    loadingSeasons: Set<String>,
    downloadedEpisodeIds: Set<String>,
    onLoadEpisodes: (seasonId: String) -> Unit,
    isDownloading: Boolean,
    selectedPolicy: AutoDownloadMode?,
    onPolicySelect: (AutoDownloadMode?) -> Unit,
    /** Host's auto-download section bundle (arm content + summary prefix). Null on hosts with no arm action (home) — the section then carries the policy chips alone. */
    autoSection: SeriesDownloadAutoSection? = null,
    onDownload: (selectedEpisodes: Map<String, List<String>>, policy: AutoDownloadMode?) -> Unit,
    onDismiss: () -> Unit,
) {
    val selection = rememberMultiEpisodeSelectionForDownload(seasons, episodes, downloadedEpisodeIds)
    var expandedSeasonId by remember { mutableStateOf<String?>(null) }
    var autoDownloadExpanded by remember { mutableStateOf(false) }

    val totalSelectedCount = selection.totalSelectedCount
    val allSelected = selection.allSelected
    val allSelectableIds = selection.allSelectableIds
    val isLoading = loadingSeasons.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Cap the sheet body so the Cancel/Download actions are always
            // visible without scrolling. The bottom sheet sizes itself to its
            // content; an unbounded column here would let the LazyColumn grow
            // past the sheet and push the action buttons off screen.
            .heightIn(max = 560.dp)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        SheetHeader(
            title = stringResource(Res.string.detail_download_series_title),
            subtitle = stringResource(Res.string.detail_download_series_subtitle),
            icon = Tabler.Outline.Download,
            onClose = onDismiss,
        )

        Spacer(Modifier.height(12.dp))

        // The auto-download section, collapsed by default: one disclosure
        // row (section title + the current policy as its summary) instead
        // of the arm card + policy label + chip row stacked above the
        // picker. Expanding reveals the host's arm content (when supplied)
        // and the new-episode policy (gh-181): chips are Default (no
        // override — follow the global setting) plus the three modes,
        // persisted with the batch by the host's intake call.
        // Summary composition: the host's prefix (e.g. "Armed") ahead of
        // the policy label — neither replaces the other, so an armed
        // series still shows its pending policy collapsed.
        val policyLabel = stringResource(
            when (selectedPolicy) {
                AutoDownloadMode.INSTANT -> Res.string.download_sheet_policy_instant
                AutoDownloadMode.ASK -> Res.string.download_sheet_policy_ask
                AutoDownloadMode.NEVER -> Res.string.download_sheet_policy_never
                else -> Res.string.download_sheet_policy_default
            },
        )
        val policySummary = listOfNotNull(autoSection?.summary, policyLabel).joinToString(" · ")
        AutoDownloadDisclosureHeader(
            summary = policySummary,
            expanded = autoDownloadExpanded,
            onClick = { autoDownloadExpanded = !autoDownloadExpanded },
        )
        AnimatedVisibility(
            visible = autoDownloadExpanded,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
        ) {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                if (autoSection?.content != null) {
                    autoSection.content()
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    text = stringResource(Res.string.download_sheet_new_episodes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PolicyChip(
                        label = stringResource(Res.string.download_sheet_policy_default),
                        selected = selectedPolicy == null,
                        onClick = { onPolicySelect(null) },
                        modifier = Modifier.weight(1f),
                    )
                    PolicyChip(
                        label = stringResource(Res.string.download_sheet_policy_instant),
                        selected = selectedPolicy == AutoDownloadMode.INSTANT,
                        onClick = { onPolicySelect(AutoDownloadMode.INSTANT) },
                        modifier = Modifier.weight(1f),
                    )
                    PolicyChip(
                        label = stringResource(Res.string.download_sheet_policy_ask),
                        selected = selectedPolicy == AutoDownloadMode.ASK,
                        onClick = { onPolicySelect(AutoDownloadMode.ASK) },
                        modifier = Modifier.weight(1f),
                    )
                    PolicyChip(
                        label = stringResource(Res.string.download_sheet_policy_never),
                        selected = selectedPolicy == AutoDownloadMode.NEVER,
                        onClick = { onPolicySelect(AutoDownloadMode.NEVER) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ShapeCache.smoothPill)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilledTonalButton(
                onClick = { selection.toggleSelectAll() },
                enabled = !isLoading,
                shape = ShapeCache.smoothPill,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (allSelected) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (allSelected) MaterialTheme.colorScheme.onErrorContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.weight(1f).focusIndicator(),
            ) {
                Text(if (allSelected) stringResource(Res.string.detail_deselect_all) else stringResource(Res.string.detail_select_all))
            }
        }

        if (totalSelectedCount > 0 && allSelectableIds.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = {
                    totalSelectedCount.toFloat() / allSelectableIds.size.toFloat()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(ShapeCache.smooth4),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(Res.string.detail_episodes_selected, totalSelectedCount, allSelectableIds.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Loading indicator shown while seasons' episodes are still being
        // eager-loaded on open. The select-all button stays disabled until this
        // clears so toggleSelectAll() always sees the complete episode set.
        if (loadingSeasons.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                JellyPlayLoadingIndicator(modifier = Modifier.size(28.dp))
            }
        }

        Spacer(Modifier.height(8.dp))

        // The season header and each expanded season's episode rows are
        // individual keyed items (see [seasonEpisodeItems]) so an expanded
        // 100+ episode season composes only its visible rows instead of one
        // giant unvirtualized item.
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .tvFocusGroupRestorer(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            seasons.forEach { season ->
                val isExpanded = expandedSeasonId == season.id
                val seasonEpisodes = episodes[season.id].orEmpty()
                val isLoadingThis = season.id in loadingSeasons

                seasonHeaderItem(season.id) {
                    val downloadedInSeason = remember(seasonEpisodes, downloadedEpisodeIds) {
                        seasonEpisodes.count { it.id in downloadedEpisodeIds }
                    }
                    val triState = selection.triStateForSeason(season.id)

                    val epCount = season.childCount ?: seasonEpisodes.size
                    val subtitle = if (epCount > 0 || seasonEpisodes.isNotEmpty()) {
                        val count = if (seasonEpisodes.isNotEmpty()) seasonEpisodes.size else epCount
                        val episodesLabel = pluralStringResource(Res.plurals.detail_episode_count, count, count)
                        val downloadedLabel = stringResource(Res.string.detail_downloaded_count_format, downloadedInSeason)
                        buildString {
                            append(episodesLabel)
                            if (downloadedInSeason > 0) {
                                append(" $downloadedLabel")
                            }
                        }
                    } else null

                    SeasonHeaderRow(
                        title = season.name,
                        subtitle = subtitle,
                        triState = triState,
                        isExpanded = isExpanded,
                        expandedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                        onHeaderClick = {
                            val newExpanded = if (isExpanded) null else season.id
                            expandedSeasonId = newExpanded
                            if (newExpanded != null && season.id !in episodes.keys) {
                                onLoadEpisodes(season.id)
                            }
                        },
                        onCheckboxClick = { selection.toggleSeason(season.id) },
                        checkboxEnabled = !isLoading,
                    )
                }

                if (isExpanded) {
                    if (isLoadingThis) {
                        item(key = "season-${season.id}-loading", contentType = "loading") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 48.dp, vertical = 16.dp),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                JellyPlayLoadingIndicator(
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    } else if (seasonEpisodes.isEmpty() && season.id in episodes.keys) {
                        item(key = "season-${season.id}-empty", contentType = "empty") {
                            Text(
                                text = stringResource(Res.string.detail_no_episodes_available),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 48.dp, vertical = 12.dp),
                            )
                        }
                    } else {
                        val selectedInSeason = selection.selectedForSeason(season.id)
                        seasonEpisodeItems(
                            seasonId = season.id,
                            episodes = seasonEpisodes,
                            selected = { episodeId ->
                                episodeId in downloadedEpisodeIds || episodeId in selectedInSeason
                            },
                            tints = { episode ->
                                if (episode.id in downloadedEpisodeIds) {
                                    SeasonEpisodeRowTints(
                                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f),
                                        nameColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        checkboxColors = CheckboxDefaults.colors(
                                            checkedColor = MaterialTheme.colorScheme.tertiary,
                                        ),
                                    )
                                } else {
                                    SeasonEpisodeRowTints(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        nameColor = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            },
                            onToggle = { episodeId -> selection.toggleEpisode(season.id, episodeId) },
                            enabled = { episodeId -> episodeId !in downloadedEpisodeIds },
                            trailingContent = { episode ->
                                if (episode.id in downloadedEpisodeIds) {
                                    Text(
                                        text = stringResource(Res.string.detail_downloaded_status),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            },
                        )
                    }

                    seasonDividerItem(season.id)
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onDismiss,
                shape = ShapeCache.smoothPill,
            ) {
                Text(stringResource(Res.string.detail_cancel))
            }
            Button(
                colors = primaryButtonColors(),
                onClick = { onDownload(selection.toSelectedMap(), selectedPolicy) },
                enabled = totalSelectedCount > 0 && !isDownloading,
                shape = ShapeCache.smoothPill,
            ) {
                if (isDownloading) {
                    JellyPlayLoadingIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Icon(
                    imageVector = Tabler.Outline.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    if (isDownloading) stringResource(Res.string.detail_queuing) else "$totalSelectedCount",
                )
            }
        }
    }
}

/**
 * The collapsed auto-download section's header: radar icon + section title
 * with the current policy (or the host's armed summary) as its one-line
 * hint, chevron swapping right→down on expand — the same disclosure idiom
 * as the download picker's Advanced row, so the two sheets' secondary
 * controls read identically.
 */
@Composable
private fun AutoDownloadDisclosureHeader(
    summary: String,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth12)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .focusIndicator()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Tabler.Outline.Radar,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.download_sheet_auto_download),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Spacer(Modifier.size(8.dp))
        Icon(
            imageVector = if (expanded) Tabler.Outline.ChevronDown else Tabler.Outline.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The policy row's chip: a compact [FilterChip] filling its lane in the row. */
@Composable
private fun PolicyChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        colors = houseFilterChipColors(),
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        },
        modifier = modifier,
    )
}

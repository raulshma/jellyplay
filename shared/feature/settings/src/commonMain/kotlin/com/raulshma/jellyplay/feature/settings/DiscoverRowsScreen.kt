package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape
import com.raulshma.jellyplay.core.designsystem.theme.primaryContainerContentColor
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.DiscoverRowConfig
import com.raulshma.jellyplay.core.model.DiscoverRowSource
import com.raulshma.jellyplay.core.ui.model.mediaTypeDisplayName
import com.raulshma.jellyplay.core.ui.message.asString
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_add_discover_row
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_row_added_days_short
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_row_movies
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_row_premiered_years_short
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_row_tv
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_row_upcoming_short
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_rows
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_rows_helper
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_rows_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_edit_discover_row_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_move_down_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_move_up_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_remove_section_cd

/**
 * Settings → Appearance → Home Screen Layout → Discover Rows: the manage
 * screen for the user's custom discover rows. List order = render order within
 * the home DISCOVER block; per-row toggle, edit (navigates to the editor),
 * delete; templates on the empty state.
 */
@Composable
fun DiscoverRowsScreen(
    onBack: () -> Unit,
    onEditRow: (rowId: String) -> Unit,
    onAddRow: () -> Unit,
    highlightSettingId: String? = null,
    viewModel: DiscoverRowsViewModel = koinViewModel(),
) {
    val rows by viewModel.discoverRowsFlow.collectAsStateWithLifecycle()

    PreferenceScreenScaffold(
        title = stringResource(Res.string.settings_discover_rows),
        onBack = onBack,
        focusTag = "discover_rows_init",
    ) { _ ->
            item {
                SettingsGroup(
                    icon = Tabler.Outline.Compass,
                    title = stringResource(Res.string.settings_discover_rows_title),
                    summary = { stringResource(Res.string.settings_discover_rows_helper) },
                    modifier = Modifier.padding(vertical = 8.dp),
                    initiallyExpanded = true,
                ) {
                    if (rows.isEmpty()) {
                        DiscoverRowTemplatesPresentation(
                            onUseTemplate = { viewModel.addFromTemplate(it) },
                        )
                    } else {
                        val totalCount = rows.size
                        rows.forEachIndexed { index, row ->
                            DiscoverRowListEntry(
                                row = row,
                                position = index + 1,
                                index = index,
                                count = totalCount,
                                onEdit = { onEditRow(row.id) },
                                onToggle = { viewModel.setDiscoverRowEnabled(row.id, it) },
                                onMoveUp = { viewModel.moveDiscoverRow(row.id, up = true) },
                                onMoveDown = { viewModel.moveDiscoverRow(row.id, up = false) },
                                onRemove = { viewModel.removeDiscoverRow(row.id) },
                            )
                        }
                    }

                    AddDiscoverRowRow(
                        index = rows.size,
                        count = rows.size + 1,
                        highlighted = highlightSettingId == "discover_add",
                        onClick = onAddRow,
                    )
                }
            }
    }
}

@Composable
private fun DiscoverRowListEntry(
    row: DiscoverRowConfig,
    position: Int,
    index: Int,
    count: Int,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val shape = LocalThemeAppearance.current.groupedShape(index, count, innerRadius = 0.dp)
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)

    ListItem(
        headlineContent = {
            Text(
                text = row.title.ifBlank { stringResource(Res.string.settings_discover_rows) },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (row.enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
        },
        supportingContent = {
            Text(
                text = "${discoverRowSourceLabel(row.source)} • ${describeDiscoverRow(row)} • #$position",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = position.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = primaryContainerContentColor(base = groupedItemContainerColor()),
                )
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = row.enabled,
                    onCheckedChange = onToggle,
                    colors = settingsSwitchColors(),
                )
                Spacer(Modifier.width(4.dp))
                DiscoverRowIconButton(
                    icon = Tabler.Outline.ChevronUp,
                    contentDescription = stringResource(Res.string.settings_move_up_cd),
                    enabled = position > 1,
                    onClick = onMoveUp,
                )
                DiscoverRowIconButton(
                    icon = Tabler.Outline.ChevronDown,
                    contentDescription = stringResource(Res.string.settings_move_down_cd),
                    enabled = position < count,
                    onClick = onMoveDown,
                )
                DiscoverRowIconButton(
                    icon = Tabler.Outline.Edit,
                    contentDescription = stringResource(Res.string.settings_edit_discover_row_cd),
                    enabled = true,
                    onClick = onEdit,
                )
                DiscoverRowIconButton(
                    icon = Tabler.Outline.X,
                    contentDescription = stringResource(Res.string.settings_remove_section_cd, row.title),
                    enabled = true,
                    onClick = onRemove,
                    isDestructive = true,
                )
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = groupedItemContainerColor(),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusIndicator(tvFocusState, shape)
            .clip(shape)
            .then(tvFocusState.focusModifier)
            .clickable(onClick = onEdit),
    )
}

/**
 * One-line human summary of the row's active filters (the list subtitle).
 * Composable on purpose: every localized bit resolves via [stringResource] /
 * [MediaType.mediaTypeDisplayName] right where it's read, so arbitrary
 * day/year values format correctly per locale instead of relying on a
 * pre-resolved snapshot.
 */
@Composable
internal fun describeDiscoverRow(row: DiscoverRowConfig): String {
    if (row.source == DiscoverRowSource.SEERR) {
        val f = row.seerrFilters
        val media = if (f.media == com.raulshma.jellyplay.core.model.SeerrRowMedia.MOVIE) {
            stringResource(Res.string.settings_discover_row_movies)
        } else {
            stringResource(Res.string.settings_discover_row_tv)
        }
        val bits = mutableListOf(media)
        if (f.genres.isNotEmpty()) bits += f.genres.joinToString("/") { it.name }
        if (f.upcomingOnly) bits += stringResource(Res.string.settings_discover_row_upcoming_short)
        return bits.joinToString(" • ")
    }
    val f = row.filters
    val bits = mutableListOf<String>()
    if (f.mediaTypes.isNotEmpty()) {
        bits += f.mediaTypes.map { it.mediaTypeDisplayName() }.joinToString("/")
    }
    if (f.genres.isNotEmpty()) bits += f.genres.joinToString("/") { it }
    if (f.playedStatus != com.raulshma.jellyplay.core.model.PlayedStatus.ALL) bits += f.playedStatus.displayName
    if (f.minRating > 0f) bits += "★ ${f.minRating}"
    if (row.studios.isNotEmpty()) bits += row.studios.map { it.name }.joinToString("/")
    if (row.people.isNotEmpty()) bits += row.people.map { it.name }.joinToString("/")
    row.addedWithinDays?.let { bits += stringResource(Res.string.settings_discover_row_added_days_short, it) }
    row.premieredWithinYears?.let { bits += stringResource(Res.string.settings_discover_row_premiered_years_short, it) }
    return bits.joinToString(" • ").ifEmpty { f.sortBy.displayName }
}

@Composable
private fun DiscoverRowTemplatesPresentation(
    onUseTemplate: (DiscoverRowConfig) -> Unit,
) {
    // Icon + template pairs — the label renders the template's OWN localized
    // title (resolved per composition below), so a template rename can't
    // drift against a stale list label; the click re-invokes create() so
    // every use adds a row with its own fresh id under that same title.
    val templates = listOf(
        Tabler.Outline.EyeOff to DiscoverRowTemplates.unwatchedMovies,
        Tabler.Outline.Star to DiscoverRowTemplates.highlyRated,
        Tabler.Outline.CalendarPlus to DiscoverRowTemplates.newThisMonth,
        Tabler.Outline.Dice to DiscoverRowTemplates.randomSurprise,
        Tabler.Outline.TrendingUp to DiscoverRowTemplates.trendingSeerr,
    )
    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        templates.forEachIndexed { index, (icon, template) ->
            val shape = LocalThemeAppearance.current.groupedShape(index, templates.size, innerRadius = 0.dp)
            val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
            // Resolved once per composition: the visible label and the title
            // baked into the created config stay identical, whichever locale
            // is active.
            val title = template.title.asString()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .tvFocusIndicator(tvFocusState, shape)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                    .then(tvFocusState.focusModifier)
                    .clickable { onUseTemplate(template.create(title)) }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Icon(
                    Tabler.Outline.Plus,
                    contentDescription = stringResource(Res.string.settings_add_discover_row),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun AddDiscoverRowRow(
    index: Int,
    count: Int,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val shape = LocalThemeAppearance.current.groupedShape(index, count, innerRadius = 0.dp)
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusIndicator(tvFocusState, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f))
            .then(tvFocusState.focusModifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Tabler.Outline.Plus,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = stringResource(Res.string.settings_add_discover_row),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun DiscoverRowIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isDestructive: Boolean = false,
) {
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleProminent)
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(ShapeCache.smooth8)
            .then(if (enabled) tvFocusState.focusModifier else Modifier)
            .then(if (enabled) Modifier.tvFocusIndicator(tvFocusState, ShapeCache.smooth8) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

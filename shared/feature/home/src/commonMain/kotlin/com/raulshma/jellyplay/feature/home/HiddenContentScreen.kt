package com.raulshma.jellyplay.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.size.Size
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronDown
import com.composables.icons.tabler.outline.ChevronUp
import com.composables.icons.tabler.outline.Eye
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.tv.CenteredBringIntoView
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.home.generated.resources.Res
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_collapse_all_cd
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_empty
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_empty_subtitle
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_expand_all_cd
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_expand_series_cd
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_hidden_message
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_restore_cw_cd
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_scope_continuewatching
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_scope_global
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_scope_home
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_scope_nextup
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_scoped_only
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_search_hint
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_section_cast
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_section_movies
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_section_others
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_section_series
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_title
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_undo
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_unhide_all
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_unhide_all_cd
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_unhide_all_message
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_unhide_all_title
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_unhide_cd
import com.raulshma.jellyplay.feature.home.generated.resources.hidden_content_unknown
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Settings → Home → Hidden Content: the unified management screen for every
 * suppression (global + scoped) — Movies / expandable Series / Cast /
 * Others, with search, a Scoped-only filter, per-row unhide behind an
 * 8-second Undo snackbar, and Unhide-all behind a confirmation. Absorbs the
 * former "Hidden from Next Up" manager (same route, same TV focus chassis).
 */
@Composable
fun HiddenContentScreen(
    onBack: () -> Unit,
    viewModel: HiddenContentViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isTv = LocalTvMode.current
    val backgroundColorState = rememberScreenBackgroundColorState()
    val adaptiveInfo = LocalAdaptiveInfo.current

    val focusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = focusRequester,
        itemCount = 1,
        tag = "hidden_content_init",
    )

    val scrollState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showUnhideAllDialog by remember { mutableStateOf(false) }
    val anyExpanded = state.expandedSeriesIds.isNotEmpty()

    // 8-second Undo window: the parked entry shows in the snackbar; acting
    // re-hides, timing out clears the park (the unhide already landed).
    LaunchedEffect(state.pendingUndo) {
        val entry = state.pendingUndo ?: return@LaunchedEffect
        val label = entry.itemId
        val result = snackbarHostState.showSnackbar(
            message = getString(Res.string.hidden_content_hidden_message, label),
            actionLabel = getString(Res.string.hidden_content_undo),
            duration = SnackbarDuration.Long,
            withDismissAction = true,
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoUnhide()
        } else {
            viewModel.clearUndo()
        }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.hidden_content_title),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        actions = {
            if (state.sections.any { it.kind == HiddenSectionKind.SERIES }) {
                IconButton(
                    onClick = { if (anyExpanded) viewModel.collapseAll() else viewModel.expandAll() },
                    modifier = Modifier.focusIndicator(CircleShape),
                ) {
                    Icon(
                        if (anyExpanded) Tabler.Outline.ChevronUp else Tabler.Outline.ChevronDown,
                        contentDescription = stringResource(
                            if (anyExpanded) {
                                Res.string.hidden_content_collapse_all_cd
                            } else {
                                Res.string.hidden_content_expand_all_cd
                            },
                        ),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (state.totalCount > 0) {
                IconButton(
                    onClick = { showUnhideAllDialog = true },
                    modifier = Modifier.focusIndicator(CircleShape),
                ) {
                    Icon(
                        Tabler.Outline.Eye,
                        contentDescription = stringResource(Res.string.hidden_content_unhide_all_cd),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            CenteredBringIntoView {
                LazyColumn(
                    state = scrollState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .tvFocusGroupRestorer()
                        .focusRequester(focusRequester),
                    contentPadding = PaddingValues(
                        start = adaptiveInfo.contentPadding(isTv),
                        end = adaptiveInfo.contentPadding(isTv),
                        bottom = adaptiveInfo.bottomPadding(isTv),
                    ),
                ) {
                    item(key = "hidden-filters") {
                        Column(modifier = Modifier.padding(bottom = 12.dp)) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = { viewModel.setSearchQuery(it) },
                                placeholder = { Text(stringResource(Res.string.hidden_content_search_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = houseTextFieldColors(),
                            )
                            Row(modifier = Modifier.padding(top = 8.dp)) {
                                FilterChip(
                                    colors = houseFilterChipColors(),
                                    selected = state.scopedOnly,
                                    onClick = { viewModel.setScopedOnly(!state.scopedOnly) },
                                    label = { Text(stringResource(Res.string.hidden_content_scoped_only)) },
                                )
                            }
                        }
                    }

                    if (state.sections.isEmpty()) {
                        item(key = "hidden-empty") {
                            HiddenContentEmptyState(
                                loading = state.loading,
                                modifier = Modifier.padding(vertical = 32.dp),
                            )
                        }
                    }

                    state.sections.forEach { section ->
                        item(key = "hidden-section-${section.kind}") {
                            Text(
                                text = stringResource(
                                    when (section.kind) {
                                        HiddenSectionKind.MOVIES -> Res.string.hidden_content_section_movies
                                        HiddenSectionKind.SERIES -> Res.string.hidden_content_section_series
                                        HiddenSectionKind.CAST -> Res.string.hidden_content_section_cast
                                        HiddenSectionKind.OTHERS -> Res.string.hidden_content_section_others
                                    },
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                            )
                        }
                        section.rows.forEachIndexed { index, row ->
                            item(
                                key = "hidden-row-${row.entry.itemId}-${row.entry.scope.wireKey}",
                                contentType = "hiddenRow",
                            ) {
                                HiddenContentRowView(
                                    row = row,
                                    index = index,
                                    count = section.rows.size,
                                    posterUrl = viewModel.posterUrl(row.itemId),
                                    onUnhide = { viewModel.unhide(row.entry) },
                                )
                            }
                        }
                        section.seriesRows.forEachIndexed { index, seriesRow ->
                            val expanded = seriesRow.row.itemId in state.expandedSeriesIds &&
                                seriesRow.children.isNotEmpty()
                            item(
                                key = "hidden-series-${seriesRow.row.entry.itemId}-${seriesRow.row.entry.scope.wireKey}",
                                contentType = "hiddenSeriesRow",
                            ) {
                                HiddenContentRowView(
                                    row = seriesRow.row,
                                    index = index,
                                    count = section.seriesRows.size,
                                    posterUrl = viewModel.posterUrl(seriesRow.row.itemId),
                                    onUnhide = { viewModel.unhide(seriesRow.row.entry) },
                                    expandable = seriesRow.children.isNotEmpty(),
                                    expanded = expanded,
                                    onToggleExpanded = { viewModel.toggleExpanded(seriesRow.row.itemId) },
                                )
                            }
                            if (expanded) {
                                seriesRow.children.forEachIndexed { childIndex, child ->
                                    item(
                                        key = "hidden-child-${child.entry.itemId}-${child.entry.scope.wireKey}",
                                        contentType = "hiddenChildRow",
                                    ) {
                                        HiddenContentRowView(
                                            row = child,
                                            index = childIndex,
                                            count = seriesRow.children.size,
                                            posterUrl = viewModel.posterUrl(child.itemId),
                                            onUnhide = { viewModel.unhide(child.entry) },
                                            indent = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp),
            )
        }
    }

    if (showUnhideAllDialog) {
        ConfirmDialog(
            title = stringResource(Res.string.hidden_content_unhide_all_title),
            message = stringResource(Res.string.hidden_content_unhide_all_message, state.totalCount),
            confirmText = stringResource(Res.string.hidden_content_unhide_all),
            onConfirm = {
                viewModel.unhideAll()
                showUnhideAllDialog = false
            },
            onDismiss = { showUnhideAllDialog = false },
        )
    }
}

/** The "nothing hidden" placeholder for the filtered-empty state. */
@Composable
private fun HiddenContentEmptyState(
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(Res.string.hidden_content_empty),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!loading) {
            Text(
                text = stringResource(Res.string.hidden_content_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** One hidden row: poster, name (+ scope/year support line), unhide action; expandable series rows carry a chevron. */
@Composable
private fun HiddenContentRowView(
    row: HiddenContentRowState,
    index: Int,
    count: Int,
    posterUrl: String,
    onUnhide: () -> Unit,
    expandable: Boolean = false,
    expanded: Boolean = false,
    onToggleExpanded: () -> Unit = {},
    indent: Boolean = false,
) {
    val shape = LocalThemeAppearance.current.groupedShape(index, count, innerRadius = 0.dp)
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    val item = row.item
    val displayName = item?.name?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.hidden_content_unknown)
    val scopeLabel = stringResource(
        when (row.entry.scope) {
            HiddenScope.GLOBAL -> Res.string.hidden_content_scope_global
            HiddenScope.CONTINUE_WATCHING -> Res.string.hidden_content_scope_continuewatching
            HiddenScope.NEXT_UP -> Res.string.hidden_content_scope_nextup
            HiddenScope.HOME -> Res.string.hidden_content_scope_home
        },
    )
    val supportLine = listOfNotNull(item?.year?.toString(), scopeLabel).joinToString(" · ")

    ListItem(
        headlineContent = {
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
        },
        supportingContent = {
            Text(
                text = supportLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Box(
                modifier = Modifier
                    .padding(start = if (indent) 24.dp else 0.dp)
                    .size(width = 42.dp, height = 63.dp)
                    .clip(ShapeCache.smooth8),
            ) {
                MediaImage(
                    url = posterUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    size = Size(128, 192),
                )
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (expandable) {
                    val expandFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleProminent)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .tvFocusIndicator(expandFocusState, ShapeCache.smooth8)
                            .clip(ShapeCache.smooth8)
                            .then(expandFocusState.focusModifier)
                            .clickable(onClick = onToggleExpanded),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (expanded) Tabler.Outline.ChevronUp else Tabler.Outline.ChevronDown,
                            contentDescription = stringResource(
                                Res.string.hidden_content_expand_series_cd,
                                displayName,
                            ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                val unhideFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleProminent)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .tvFocusIndicator(unhideFocusState, ShapeCache.smooth8)
                        .clip(ShapeCache.smooth8)
                        .then(unhideFocusState.focusModifier)
                        .clickable(onClick = onUnhide),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Tabler.Outline.Eye,
                        contentDescription = stringResource(
                            if (row.entry.scope == HiddenScope.CONTINUE_WATCHING) {
                                Res.string.hidden_content_restore_cw_cd
                            } else {
                                Res.string.hidden_content_unhide_cd
                            },
                            displayName,
                        ),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusIndicator(tvFocusState, shape)
            .clip(shape)
            .then(tvFocusState.focusModifier)
            .then(if (expandable) Modifier.clickable(onClick = onToggleExpanded) else Modifier),
    )
}

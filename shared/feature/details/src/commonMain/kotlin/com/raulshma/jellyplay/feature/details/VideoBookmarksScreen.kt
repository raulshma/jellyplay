package com.raulshma.jellyplay.feature.details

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.size.Size
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Bookmark
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.Link
import com.composables.icons.tabler.outline.Pencil
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.VideoBookmark
import com.raulshma.jellyplay.core.model.formatVideoBookmarkTimestamp
import com.raulshma.jellyplay.core.model.parseVideoBookmarkTimestamp
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.tv.CenteredBringIntoView
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_apply_offset
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_cancel
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_clear_selection
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_edit_label
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_edit_time
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_edit_title
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_empty
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_empty_title
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_merge_duplicates
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_offset_hint
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_offset_seconds
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_offset_title
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_orphan_badge
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_play_cd
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_relink_cd
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_relink_hint
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_save
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_search_hint
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_tab_movies
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_tab_others
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_tab_series
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_title
import com.raulshma.jellyplay.feature.details.generated.resources.video_bookmarks_unknown_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Cross-item video-bookmarks library: Movies / Series / Others
 * tabs, search, per-row play/edit/delete, selection-driven batch offset,
 * merge-duplicates, and orphan re-linking via library search. Reached from
 * the detail ⋮ menu; playback jumps land on the exact tick.
 */
@Composable
fun VideoBookmarksScreen(
    onBack: () -> Unit,
    onNavigate: (Route) -> Unit = {},
    viewModel: VideoBookmarksViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current

    val focusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(focusRequester = focusRequester, itemCount = 1, tag = "video_bookmarks_init")
    val scrollState = rememberLazyListState()

    var editTarget by remember { mutableStateOf<VideoBookmark?>(null) }
    var relinkTarget by remember { mutableStateOf<VideoBookmark?>(null) }
    var offsetDialogOpen by remember { mutableStateOf(false) }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.video_bookmarks_title),
        onBack = onBack,
        backgroundColorState = rememberScreenBackgroundColorState(),
        actions = {
            IconButton(
                onClick = onBack,
                modifier = Modifier.focusIndicator(CircleShape),
            ) {
                Icon(Tabler.Outline.Bookmark, contentDescription = null)
            }
        },
    ) { innerPadding ->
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
                item(key = "video-bookmarks-filters") {
                    Column(modifier = Modifier.padding(bottom = 8.dp)) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text(stringResource(Res.string.video_bookmarks_search_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = houseTextFieldColors(),
                        )
                        Row(modifier = Modifier.padding(top = 8.dp)) {
                            VideoBookmarkTab.entries.forEach { tab ->
                                val count = state.rowsByTab[tab].orEmpty().size
                                FilterChip(
                                    colors = houseFilterChipColors(),
                                    selected = state.selectedTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    label = {
                                        Text(
                                            stringResource(
                                                when (tab) {
                                                    VideoBookmarkTab.MOVIES -> Res.string.video_bookmarks_tab_movies
                                                    VideoBookmarkTab.SERIES -> Res.string.video_bookmarks_tab_series
                                                    VideoBookmarkTab.OTHERS -> Res.string.video_bookmarks_tab_others
                                                },
                                            ) + " ($count)",
                                        )
                                    },
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                        }
                        if (state.duplicateGroupCount > 0 || state.selectedIds.isNotEmpty()) {
                            Row(modifier = Modifier.padding(top = 8.dp)) {
                                if (state.duplicateGroupCount > 0) {
                                    TextButton(onClick = { viewModel.mergeAllDuplicates() }) {
                                        Text(stringResource(Res.string.video_bookmarks_merge_duplicates))
                                    }
                                }
                                if (state.selectedIds.isNotEmpty()) {
                                    TextButton(onClick = { offsetDialogOpen = true }) {
                                        Text(stringResource(Res.string.video_bookmarks_offset_seconds))
                                    }
                                    TextButton(onClick = { viewModel.clearSelection() }) {
                                        Text(stringResource(Res.string.video_bookmarks_clear_selection))
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.visibleRows.isEmpty()) {
                    item(key = "video-bookmarks-empty") {
                        // Centered empty state (V-10), matching the other
                        // library empty states instead of bare top-left text.
                        ScreenEmptyState(
                            icon = Tabler.Outline.Bookmark,
                            title = stringResource(Res.string.video_bookmarks_empty_title),
                            description = stringResource(Res.string.video_bookmarks_empty),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                        )
                    }
                } else {
                    items(
                        items = state.visibleRows,
                        key = { row -> row.bookmark.id },
                        contentType = { "videoBookmarkRow" },
                    ) { row ->
                        val bookmark = row.bookmark
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = row.item?.name?.takeIf { it.isNotBlank() }
                                        ?: stringResource(Res.string.video_bookmarks_unknown_title),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Medium,
                                )
                            },
                            supportingContent = {
                                val time = formatVideoBookmarkTimestamp(bookmark.timestampTicks)
                                val text = if (bookmark.label.isNotBlank()) {
                                    "$time · ${bookmark.label}"
                                } else {
                                    time
                                } + if (row.isOrphan) {
                                    " · " + stringResource(Res.string.video_bookmarks_orphan_badge)
                                } else {
                                    ""
                                }
                                Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            leadingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = bookmark.id in state.selectedIds,
                                        onCheckedChange = { viewModel.toggleSelected(bookmark.id) },
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(width = 42.dp, height = 63.dp)
                                            .clip(ShapeCache.smooth8),
                                    ) {
                                        MediaImage(
                                            url = viewModel.posterUrl(bookmark.itemId),
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxSize(),
                                            size = Size(128, 192),
                                        )
                                    }
                                }
                            },
                            trailingContent = {
                                Row {
                                    IconButton(
                                        onClick = {
                                            onNavigate(
                                                Route.VideoPlayer(
                                                    itemId = bookmark.itemId,
                                                    startPositionTicks = bookmark.timestampTicks,
                                                ),
                                            )
                                        },
                                    ) {
                                        Icon(
                                            Tabler.Outline.PlayerPlay,
                                            contentDescription = stringResource(
                                                Res.string.video_bookmarks_play_cd,
                                                formatVideoBookmarkTimestamp(bookmark.timestampTicks),
                                            ),
                                        )
                                    }
                                    if (row.isOrphan) {
                                        IconButton(onClick = { relinkTarget = bookmark }) {
                                            Icon(
                                                Tabler.Outline.Link,
                                                contentDescription = stringResource(Res.string.video_bookmarks_relink_cd),
                                            )
                                        }
                                    }
                                    IconButton(onClick = { editTarget = bookmark }) {
                                        Icon(Tabler.Outline.Pencil, contentDescription = null)
                                    }
                                    IconButton(onClick = { viewModel.deleteBookmark(bookmark.id) }) {
                                        Icon(Tabler.Outline.Trash, contentDescription = null)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onNavigate(
                                        Route.VideoPlayer(
                                            itemId = bookmark.itemId,
                                            startPositionTicks = bookmark.timestampTicks,
                                        ),
                                    )
                                },
                        )
                    }
                }
            }
        }
    }

    editTarget?.let { target ->
        VideoBookmarkEditDialog(
            bookmark = target,
            onDismiss = { editTarget = null },
            onSave = { label, ticks ->
                viewModel.updateBookmark(target, label, ticks)
                editTarget = null
            },
        )
    }

    if (offsetDialogOpen) {
        VideoBookmarkOffsetDialog(
            selectedCount = state.selectedIds.size,
            onDismiss = { offsetDialogOpen = false },
            onApply = { deltaTicks ->
                viewModel.shiftSelected(deltaTicks)
                offsetDialogOpen = false
            },
        )
    }

    relinkTarget?.let { target ->
        VideoBookmarkRelinkDialog(
            onDismiss = { relinkTarget = null },
            search = { query -> viewModel.searchRelinkTargets(query) },
            onPick = { replacement ->
                viewModel.relink(target.id, replacement)
                relinkTarget = null
            },
        )
    }
}

/** Inline edit: label + HH:MM:SS timestamp (invalid shapes keep the dialog open). */
@Composable
private fun VideoBookmarkEditDialog(
    bookmark: VideoBookmark,
    onDismiss: () -> Unit,
    onSave: (label: String, timestampTicks: Long) -> Unit,
) {
    var label by remember(bookmark.id) { mutableStateOf(bookmark.label) }
    var timeText by remember(bookmark.id) { mutableStateOf(formatVideoBookmarkTimestamp(bookmark.timestampTicks)) }
    var invalid by remember(bookmark.id) { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(Res.string.video_bookmarks_edit_title),
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(Res.string.video_bookmarks_edit_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = houseTextFieldColors(),
            )
            OutlinedTextField(
                value = timeText,
                onValueChange = { timeText = it; invalid = false },
                label = { Text(stringResource(Res.string.video_bookmarks_edit_time)) },
                singleLine = true,
                isError = invalid,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = houseTextFieldColors(),
            )
            Row(modifier = Modifier.padding(top = 16.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.video_bookmarks_cancel))
                }
                Button(
                    colors = primaryButtonColors(),
                    onClick = {
                        val parsed = parseVideoBookmarkTimestamp(timeText)
                        if (parsed == null) {
                            invalid = true
                        } else {
                            onSave(label, parsed)
                        }
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Icon(Tabler.Outline.Check, contentDescription = null)
                    Text(stringResource(Res.string.video_bookmarks_save))
                }
            }
        }
    }
}

/** Batch offset: signed seconds input applied to the current selection. */
@Composable
private fun VideoBookmarkOffsetDialog(
    selectedCount: Int,
    onDismiss: () -> Unit,
    onApply: (deltaTicks: Long) -> Unit,
) {
    var secondsText by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(Res.string.video_bookmarks_offset_title, selectedCount),
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(Res.string.video_bookmarks_offset_hint),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
            OutlinedTextField(
                value = secondsText,
                onValueChange = { secondsText = it; invalid = false },
                label = { Text(stringResource(Res.string.video_bookmarks_offset_seconds)) },
                singleLine = true,
                isError = invalid,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = houseTextFieldColors(),
            )
            Row(modifier = Modifier.padding(top = 16.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.video_bookmarks_cancel))
                }
                Button(
                    colors = primaryButtonColors(),
                    onClick = {
                        val seconds = secondsText.trim().toLongOrNull()
                        if (seconds == null) {
                            invalid = true
                        } else {
                            onApply(seconds * 10_000_000L)
                        }
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(stringResource(Res.string.video_bookmarks_apply_offset))
                }
            }
        }
    }
}

/** Orphan recovery: library search → tap the replacement item to re-link. */
@Composable
private fun VideoBookmarkRelinkDialog(
    onDismiss: () -> Unit,
    search: suspend (String) -> List<MediaItem>,
    onPick: (MediaItem) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    LaunchedEffect(query) {
        results = if (query.isBlank()) emptyList() else search(query)
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(Res.string.video_bookmarks_relink_hint),
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(Res.string.video_bookmarks_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = houseTextFieldColors(),
            )
            LazyColumn(modifier = Modifier.padding(top = 8.dp)) {
                items(results, key = { item -> item.id }) { item ->
                    ListItem(
                        headlineContent = {
                            Text(
                                text = item.name ?: item.id,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.clickable { onPick(item) },
                    )
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(Res.string.video_bookmarks_cancel))
            }
        }
    }
}

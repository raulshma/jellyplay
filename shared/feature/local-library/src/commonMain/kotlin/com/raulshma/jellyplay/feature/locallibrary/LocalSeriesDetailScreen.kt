@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Book
import com.composables.icons.tabler.outline.Books
import com.composables.icons.tabler.outline.CircleCheck
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.SortAscending2
import com.composables.icons.tabler.outline.SortDescending2
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.designsystem.theme.flatPanelElevation
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.components.GlassFilterChip
import com.raulshma.jellyplay.core.ui.components.ImeAlertDialog
import com.raulshma.jellyplay.core.ui.components.JellyPlayBackHandler
import com.raulshma.jellyplay.core.ui.components.floatingNavClearanceDp
import com.raulshma.jellyplay.core.ui.feedback.rememberLongPressHaptic
import com.raulshma.jellyplay.core.ui.feedback.rememberSelectionTickHaptic
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.Res
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapter_pages
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapters_empty
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_author_by
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_cancel
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapter_unavailable_hint
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapters_header
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_clear_selection
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_continue
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_continue_chapter
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_format_coming_soon
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_format_folder
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_genres_label
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_all_read
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_all_unread
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_chapter_read_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_chapter_unread_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_all_confirm_message
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_read
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_next_chapter
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_unread
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_read
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_mode
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_mode_inherit
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_mode_ltr
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_mode_vertical
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_mode_gaps
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_mode_manhwa_webtoon
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reading_mode_manga_rtl
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_reindex
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_select
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_select_all
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_selected_count
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_series_not_found
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_series_not_found_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_series_unavailable_banner
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_tags_label
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_show_less
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_show_more
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_ascending_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_descending_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_unavailable
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LocalSeriesDetailScreen(
    seriesId: String,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
    viewModel: LocalSeriesDetailViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isExpandedWindow = adaptiveInfo.windowSizeClass == WindowSizeClass.Expanded

    var pendingMarkAllRead by remember { mutableStateOf<Boolean?>(null) }
    val compactListState = rememberLazyListState()
    val expandedListState = rememberLazyListState()
    val nextChapter = remember(state.series, state.chapters) {
        val loadedSeries = state.series
        if (loadedSeries == null || state.chapters.isEmpty()) {
            null
        } else {
            LocalLibraryFilterPolicy.nextChapterToRead(loadedSeries, state.chapters)
        }
    }
    var jumpToCurrentDone by remember(seriesId) { mutableStateOf(false) }

    LaunchedEffect(seriesId) {
        viewModel.load(seriesId)
    }

    // Resume position: land on the next-unread chapter once (compact list
    // carries header + toolbar items ahead of the chapter rows). Wait for
    // the layout to actually hold the target item: chapters can land in
    // state a frame before the list composes them, and scrollToItem
    // against the empty list clamps to 0 and would strand the jump.
    LaunchedEffect(nextChapter?.id) {
        val target = nextChapter
        if (!jumpToCurrentDone && target != null) {
            val index = state.chapters.indexOfFirst { it.id == target.id }
            if (index >= 0) {
                val listState = if (isExpandedWindow) expandedListState else compactListState
                val listIndex = if (isExpandedWindow) index else index + 2
                snapshotFlow { listState.layoutInfo.totalItemsCount }
                    .first { total -> LocalLibraryFilterPolicy.isJumpTargetLaidOut(total, listIndex) }
                listState.scrollToItem(listIndex)
                jumpToCurrentDone = true
            }
        }
    }

    val resumeChapter = remember(state.series, state.chapters) {
        val loadedSeries = state.series
        if (loadedSeries == null) {
            null
        } else {
            LocalLibraryFilterPolicy.readableResumeChapter(loadedSeries, state.chapters)
        }
    }
    val selectionTick = rememberSelectionTickHaptic()
    val longPressHaptic = rememberLongPressHaptic()
    var chapterHint by remember(seriesId) { mutableStateOf<String?>(null) }
    val unavailableHintText = stringResource(Res.string.local_library_chapter_unavailable_hint)
    LaunchedEffect(chapterHint) {
        if (chapterHint != null) {
            delay(3_000)
            chapterHint = null
        }
    }
    // One tap fold for both window layouts: selection toggles, an
    // unavailable chapter explains itself, anything else opens.
    val onChapterTap: (LocalChapter) -> Unit = { chapter ->
        when {
            state.selectionActive -> {
                selectionTick()
                viewModel.toggleChapterSelection(chapter.id)
            }
            chapter.missing || !chapter.format.isReadable -> chapterHint = unavailableHintText
            else -> onOpenChapter(chapter.id)
        }
    }
    val onChapterLongClick: (LocalChapter) -> Unit = { chapter ->
        longPressHaptic()
        viewModel.toggleChapterSelection(chapter.id)
    }
    val onEnterSelectionMode: () -> Unit = {
        val first = state.chapters.firstOrNull { !it.missing }
        if (first != null) {
            selectionTick()
            viewModel.toggleChapterSelection(first.id)
        }
    }

    JellyPlayBackHandler(enabled = state.selectionActive) { viewModel.clearSelection() }

    val series = state.series
    JellyPlayScreenScaffold(
        title = when {
            state.selectionActive ->
                stringResource(Res.string.local_library_selected_count, state.selectedChapterIds.size)
            series != null -> series.title
            // Blank while loading instead of flashing the generic title;
            // generic only once the series resolved as missing.
            state.seriesResolved -> stringResource(Res.string.local_library_title)
            else -> ""
        },
        // Selection owns the app bar (count + ✕); system back clears via
        // the handler above instead of a second arrow action.
        onBack = if (state.selectionActive) null else onBack,
        actions = {
            if (series != null && state.selectionActive) {
                IconButton(onClick = { viewModel.clearSelection() }) {
                    Icon(
                        imageVector = Tabler.Outline.X,
                        contentDescription = stringResource(Res.string.local_library_clear_selection),
                    )
                }
            } else if (series != null) {
                IconButton(onClick = { viewModel.rescanSeriesRoot() }) {
                    Icon(
                        imageVector = Tabler.Outline.Refresh,
                        contentDescription = stringResource(Res.string.local_library_reindex),
                    )
                }
            }
        },
    ) { paddingValues ->
        if (series == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) {
                if (state.seriesResolved) {
                    ScreenEmptyState(
                        icon = Tabler.Outline.Books,
                        title = stringResource(Res.string.local_library_series_not_found),
                        description = stringResource(Res.string.local_library_series_not_found_desc),
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    JellyPlayCircularProgressIndicator()
                }
            }
            return@JellyPlayScreenScaffold
        }

        val coverPath = remember(series.coverCacheKey) { viewModel.coverPath(series.coverCacheKey) }
        val onOpenNext: () -> Unit = {
            resumeChapter?.let { onOpenChapter(it.id) }
        }

        if (adaptiveInfo.windowSizeClass == WindowSizeClass.Expanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.38f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                ) {
                    LocalSeriesHeaderContent(
                        series = series,
                        coverPath = coverPath,
                        nextChapter = nextChapter,
                        resumeChapter = resumeChapter,
                        selectionActive = state.selectionActive,
                        onReadClick = onOpenNext,
                        readingModeProfile = state.seriesReaderProfile,
                        onSetReadingMode = viewModel::setSeriesReadingMode,
                        onRescanClick = viewModel::rescanSeriesRoot,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(0.62f)
                        .fillMaxHeight(),
                ) {
                    LocalChapterToolbar(
                        chapterCount = state.chapters.size,
                        sortDescending = series.sortDescending,
                        selectionActive = state.selectionActive,
                        selectedCount = state.selectedChapterIds.size,
                        onToggleSort = viewModel::toggleSortOrder,
                        onSelectAll = viewModel::selectAll,
                        onMarkSelectedRead = viewModel::markSelectedRead,
                        onMarkAllRead = { pendingMarkAllRead = it },
                        onEnterSelectionMode = onEnterSelectionMode,
                    )
                    if (chapterHint != null) {
                        Text(
                            text = chapterHint.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    LocalChapterLazyList(
                        chapters = state.chapters,
                        listState = expandedListState,
                        currentChapterId = nextChapter?.id,
                        selectedIds = state.selectedChapterIds,
                        selectionActive = state.selectionActive,
                        onChapterClick = onChapterTap,
                        onChapterLongClick = onChapterLongClick,
                        onToggleSelection = { chapterId ->
                            selectionTick()
                            viewModel.toggleChapterSelection(chapterId)
                        },
                        onToggleRead = { chapter ->
                            viewModel.markChapterRead(chapter.id, !chapter.isRead)
                        },
                        onRescanClick = viewModel::rescanSeriesRoot,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            LazyColumn(
                state = compactListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 12.dp,
                    end = 16.dp,
                    bottom = floatingNavClearanceDp + 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "series_header", contentType = "header") {
                    LocalSeriesHeaderContent(
                        series = series,
                        coverPath = coverPath,
                        nextChapter = nextChapter,
                        resumeChapter = resumeChapter,
                        selectionActive = state.selectionActive,
                        onReadClick = onOpenNext,
                        readingModeProfile = state.seriesReaderProfile,
                        onSetReadingMode = viewModel::setSeriesReadingMode,
                        onRescanClick = viewModel::rescanSeriesRoot,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                item(key = "chapter_toolbar", contentType = "toolbar") {
                    LocalChapterToolbar(
                        chapterCount = state.chapters.size,
                        sortDescending = series.sortDescending,
                        selectionActive = state.selectionActive,
                        selectedCount = state.selectedChapterIds.size,
                        onToggleSort = viewModel::toggleSortOrder,
                        onSelectAll = viewModel::selectAll,
                        onMarkSelectedRead = viewModel::markSelectedRead,
                        onMarkAllRead = { pendingMarkAllRead = it },
                        onEnterSelectionMode = onEnterSelectionMode,
                    )
                }
                if (chapterHint != null) {
                    item(key = "chapter_hint", contentType = "hint") {
                        Text(
                            text = chapterHint.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (state.chapters.isEmpty()) {
                    item(key = "chapters_empty", contentType = "empty") {
                        Column(modifier = Modifier.padding(vertical = 24.dp)) {
                            Text(
                                text = stringResource(Res.string.local_library_chapters_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = viewModel::rescanSeriesRoot) {
                                Text(stringResource(Res.string.local_library_reindex))
                            }
                        }
                    }
                } else {
                    items(
                        items = state.chapters,
                        key = { it.id },
                        contentType = { "chapter_row" },
                    ) { chapter ->
                        LocalChapterRow(
                            chapter = chapter,
                            isCurrent = chapter.id == nextChapter?.id,
                            selected = chapter.id in state.selectedChapterIds,
                            selectionActive = state.selectionActive,
                            onClick = { onChapterTap(chapter) },
                            onLongClick = { onChapterLongClick(chapter) },
                            onToggleSelection = {
                                selectionTick()
                                viewModel.toggleChapterSelection(chapter.id)
                            },
                            onToggleRead = { viewModel.markChapterRead(chapter.id, !chapter.isRead) },
                        )
                    }
                }
            }
        }
    }

    pendingMarkAllRead?.let { markRead ->
        val actionLabel = stringResource(
            if (markRead) Res.string.local_library_mark_all_read else Res.string.local_library_mark_all_unread,
        )
        ImeAlertDialog(
            onDismissRequest = { pendingMarkAllRead = null },
            title = { Text(actionLabel) },
            text = {
                Text(
                    stringResource(
                        Res.string.local_library_mark_all_confirm_message,
                        state.chapters.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingMarkAllRead = null
                        viewModel.markAllRead(markRead)
                    },
                ) {
                    Text(actionLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMarkAllRead = null }) {
                    Text(stringResource(Res.string.local_library_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalSeriesHeaderContent(
    series: LocalSeries,
    coverPath: String?,
    nextChapter: LocalChapter?,
    resumeChapter: LocalChapter?,
    selectionActive: Boolean,
    onReadClick: () -> Unit,
    readingModeProfile: SeriesReaderProfile?,
    onSetReadingMode: (ComicReadingMode?) -> Unit,
    onRescanClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpanded = LocalAdaptiveInfo.current.windowSizeClass == WindowSizeClass.Expanded
    Column(modifier = modifier.fillMaxWidth()) {
        // No headline title here — the scaffold app bar already carries it.
        if (isExpanded) {
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .aspectRatio(0.7f),
            ) {
                LocalCoverBox(
                    coverPath = coverPath,
                    coverFingerprint = series.coverFingerprint,
                    contentDescription = null,
                    shape = MaterialTheme.shapes.medium,
                    decodeWidthPx = 720,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            LocalSeriesMeta(series = series, modifier = Modifier.padding(top = 12.dp))
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .aspectRatio(0.7f),
                ) {
                    LocalCoverBox(
                        coverPath = coverPath,
                        coverFingerprint = series.coverFingerprint,
                        contentDescription = null,
                        shape = MaterialTheme.shapes.medium,
                        decodeWidthPx = 480,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    LocalSeriesMeta(series = series)
                }
            }
        }

        series.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            var summaryExpanded by rememberSaveable(series.id) { mutableStateOf(false) }
            var summaryTruncated by remember(series.id, summary) { mutableStateOf(false) }
            Column {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (summaryExpanded) Int.MAX_VALUE else 10,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { summaryTruncated = it.hasVisualOverflow },
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .animateContentSize(
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        ),
                )
                if (summaryTruncated || summaryExpanded) {
                    TextButton(onClick = { summaryExpanded = !summaryExpanded }) {
                        Text(
                            stringResource(
                                if (summaryExpanded) {
                                    Res.string.local_library_show_less
                                } else {
                                    Res.string.local_library_show_more
                                },
                            ),
                        )
                    }
                }
            }
        }

        if (series.missing) {
            Row(
                modifier = Modifier.padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.local_library_series_unavailable_banner),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRescanClick) {
                    Text(stringResource(Res.string.local_library_reindex))
                }
            }
        }

        // Selection mode owns the screen; the resume CTA and reader-mode
        // shortcuts are meaningless while picking chapters.
        if (!selectionActive) {
            val continueChapter = if (
                series.lastReadAtMs != null &&
                resumeChapter != null &&
                resumeChapter.id == nextChapter?.id
            ) {
                LocalLibraryFilterPolicy.continueChapterLabel(resumeChapter)
            } else {
                null
            }
            Button(
                onClick = onReadClick,
                enabled = resumeChapter != null,
                colors = primaryButtonColors(),
                modifier = Modifier.padding(top = 16.dp),
            ) {
                Icon(
                    imageVector = Tabler.Outline.Book,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (continueChapter != null) {
                        stringResource(Res.string.local_library_continue_chapter, continueChapter)
                    } else if (series.lastReadAtMs != null) {
                        stringResource(Res.string.local_library_continue)
                    } else {
                        stringResource(Res.string.local_library_read)
                    },
                )
            }

            Text(
                text = stringResource(Res.string.local_library_reading_mode),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
            FlowRow(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassFilterChip(
                    label = stringResource(Res.string.local_library_reading_mode_inherit),
                    selected = readingModeProfile?.mode == null,
                    onClick = { onSetReadingMode(null) },
                )
                ComicReadingMode.entries.forEach { mode ->
                    val label = when (mode) {
                        ComicReadingMode.PAGED_RTL -> Res.string.local_library_reading_mode_manga_rtl
                        ComicReadingMode.PAGED_LTR -> Res.string.local_library_reading_mode_ltr
                        ComicReadingMode.PAGED_VERTICAL -> Res.string.local_library_reading_mode_vertical
                        ComicReadingMode.WEBTOON -> Res.string.local_library_reading_mode_manhwa_webtoon
                        ComicReadingMode.WEBTOON_GAPS -> Res.string.local_library_reading_mode_gaps
                    }
                    GlassFilterChip(
                        label = stringResource(label),
                        selected = readingModeProfile?.mode == mode,
                        onClick = { onSetReadingMode(mode) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalSeriesMeta(
    series: LocalSeries,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            series.sourceName?.takeIf { it.isNotBlank() }?.let { source ->
                LocalBadge(text = source)
            }
            if (series.missing) {
                LocalBadge(
                    text = stringResource(Res.string.local_library_unavailable),
                    warning = true,
                )
            }
        }

        // No relative folder path here — it's filesystem structure, and it
        // duplicates the title for folder-based series.
        series.authors?.takeIf { it.isNotBlank() }?.let { authors ->
            Text(
                text = stringResource(Res.string.local_library_author_by, authors),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }

        series.genres?.takeIf { it.isNotBlank() }?.let { genres ->
            Text(
                text = stringResource(Res.string.local_library_genres_label, genres),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        series.tags?.takeIf { it.isNotBlank() }?.let { tags ->
            Text(
                text = stringResource(Res.string.local_library_tags_label, tags),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun LocalChapterToolbar(
    chapterCount: Int,
    sortDescending: Boolean,
    selectionActive: Boolean,
    selectedCount: Int,
    onToggleSort: () -> Unit,
    onSelectAll: () -> Unit,
    onMarkSelectedRead: (Boolean) -> Unit,
    onMarkAllRead: (Boolean) -> Unit,
    onEnterSelectionMode: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.local_library_chapters_header, chapterCount),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onToggleSort) {
                Icon(
                    imageVector = if (sortDescending) {
                        Tabler.Outline.SortDescending2
                    } else {
                        Tabler.Outline.SortAscending2
                    },
                    contentDescription = stringResource(
                        if (sortDescending) {
                            Res.string.local_library_sort_ascending_cd
                        } else {
                            Res.string.local_library_sort_descending_cd
                        },
                    ),
                )
            }
            // Selection entry as a visible button (long-press still works);
            // the app-bar ✕ and system back are the only exits from it.
            if (!selectionActive && chapterCount > 0) {
                TextButton(onClick = onEnterSelectionMode) {
                    Text(stringResource(Res.string.local_library_select))
                }
            }
        }

        AnimatedVisibility(
            visible = selectionActive,
            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                shape = MaterialTheme.shapes.medium,
                colors = settingsGroupCardColors(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.local_library_selected_count, selectedCount),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TextButton(onClick = onSelectAll) {
                            Text(stringResource(Res.string.local_library_select_all))
                        }
                        TextButton(onClick = { onMarkSelectedRead(true) }) {
                            Text(stringResource(Res.string.local_library_mark_read))
                        }
                        TextButton(onClick = { onMarkSelectedRead(false) }) {
                            Text(stringResource(Res.string.local_library_mark_unread))
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = !selectionActive && chapterCount > 0,
            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(onClick = { onMarkAllRead(true) }) {
                    Text(stringResource(Res.string.local_library_mark_all_read))
                }
                TextButton(onClick = { onMarkAllRead(false) }) {
                    Text(stringResource(Res.string.local_library_mark_all_unread))
                }
            }
        }
    }
}

@Composable
private fun LocalChapterLazyList(
    chapters: List<LocalChapter>,
    listState: LazyListState,
    currentChapterId: String?,
    selectedIds: Set<String>,
    selectionActive: Boolean,
    onChapterClick: (LocalChapter) -> Unit,
    onChapterLongClick: (LocalChapter) -> Unit,
    onToggleSelection: (String) -> Unit,
    onToggleRead: (LocalChapter) -> Unit,
    onRescanClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chapters.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
            Column(modifier = Modifier.padding(vertical = 24.dp)) {
                Text(
                    text = stringResource(Res.string.local_library_chapters_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onRescanClick) {
                    Text(stringResource(Res.string.local_library_reindex))
                }
            }
        }
        return
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = floatingNavClearanceDp + 8.dp),
    ) {
        items(
            items = chapters,
            key = { it.id },
            contentType = { "chapter_row" },
        ) { chapter ->
            LocalChapterRow(
                chapter = chapter,
                isCurrent = chapter.id == currentChapterId,
                selected = chapter.id in selectedIds,
                selectionActive = selectionActive,
                onClick = { onChapterClick(chapter) },
                onLongClick = { onChapterLongClick(chapter) },
                onToggleSelection = { onToggleSelection(chapter.id) },
                onToggleRead = { onToggleRead(chapter) },
            )
        }
    }
}

@Composable
private fun LocalChapterRow(
    chapter: LocalChapter,
    isCurrent: Boolean = false,
    selected: Boolean,
    selectionActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelection: () -> Unit,
    onToggleRead: () -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = shape,
        colors = settingsGroupCardColors(),
        border = if (isCurrent) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(0.dp, MaterialTheme.colorScheme.surfaceVariant)
        },
        elevation = CardDefaults.cardElevation(defaultElevation = flatPanelElevation(1.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (selectionActive) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelection() },
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chapter.displayTitle,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    // Read rows dim alongside the filled-tint check icon —
                    // read state must never be colour-only.
                    color = if (chapter.isRead || chapter.missing || !chapter.format.isReadable) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                val formatBadge = chapter.format.extension?.uppercase()
                    ?: stringResource(Res.string.local_library_format_folder)
                val volumeLabel = chapterVolumeLabel(chapter.volumeNumber, chapter.chapterNumber)
                val pagesLabel = if (chapter.pageCount > 0) {
                    stringResource(Res.string.local_library_chapter_pages, chapter.pageCount)
                } else {
                    null
                }
                val unavailableLabel = if (chapter.missing) {
                    stringResource(Res.string.local_library_unavailable)
                } else {
                    null
                }
                val comingSoonLabel = if (!chapter.missing && !chapter.format.isReadable) {
                    stringResource(Res.string.local_library_format_coming_soon)
                } else {
                    null
                }
                val currentLabel = if (isCurrent) {
                    stringResource(Res.string.local_library_next_chapter)
                } else {
                    null
                }
                val fraction = LocalLibraryFilterPolicy.chapterProgressFraction(chapter)
                val percentLabel = if (!chapter.isRead && fraction > 0f) {
                    "${(fraction * 100).roundToInt()}%"
                } else {
                    null
                }
                Text(
                    text = listOfNotNull(
                        currentLabel,
                        volumeLabel,
                        pagesLabel,
                        percentLabel,
                        formatBadge,
                        unavailableLabel,
                        comingSoonLabel,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (!chapter.isRead && fraction > 0f) {
                    JellyPlayLinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    )
                }
            }
            if (!selectionActive) {
                IconButton(
                    onClick = onToggleRead,
                    enabled = !chapter.missing,
                ) {
                    Icon(
                        imageVector = Tabler.Outline.CircleCheck,
                        contentDescription = stringResource(
                            if (chapter.isRead) {
                                Res.string.local_library_mark_chapter_unread_cd
                            } else {
                                Res.string.local_library_mark_chapter_read_cd
                            },
                        ),
                        tint = if (chapter.isRead) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

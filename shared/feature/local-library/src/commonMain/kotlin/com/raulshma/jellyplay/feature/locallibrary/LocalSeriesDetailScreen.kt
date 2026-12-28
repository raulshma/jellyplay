@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowsSort
import com.composables.icons.tabler.outline.Book
import com.composables.icons.tabler.outline.Books
import com.composables.icons.tabler.outline.CircleCheck
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.designsystem.theme.flatPanelElevation
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.Res
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapter_pages
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapters_empty
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapters_header
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_clear_selection
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_continue
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_continue_chapter
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_format_coming_soon
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_format_folder
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_all_read
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_all_unread
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_chapter_read_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_chapter_unread_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_mark_read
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
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_select_all
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_selected_count
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_series_not_found
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_series_not_found_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_series_unavailable_banner
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_ascending_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_descending_cd
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_unavailable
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

    LaunchedEffect(seriesId) {
        viewModel.load(seriesId)
    }

    val series = state.series
    JellyPlayScreenScaffold(
        title = series?.title ?: stringResource(Res.string.local_library_title),
        onBack = {
            if (state.selectionActive) {
                viewModel.clearSelection()
            } else {
                onBack()
            }
        },
        actions = {
            if (series != null) {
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

        val nextChapter = remember(series, state.chapters) {
            LocalLibraryFilterPolicy.nextChapterToRead(series, state.chapters)
        }
        val coverPath = remember(series.coverCacheKey) { viewModel.coverPath(series.coverCacheKey) }
        val onOpenNext: () -> Unit = {
            val target = nextChapter
            if (target != null && !target.missing && target.format.isReadable) {
                onOpenChapter(target.id)
            }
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
                        onReadClick = onOpenNext,
                        readingModeProfile = state.seriesReaderProfile,
                        onSetReadingMode = viewModel::setSeriesReadingMode,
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
                        onClearSelection = viewModel::clearSelection,
                        onMarkSelectedRead = viewModel::markSelectedRead,
                        onMarkAllRead = viewModel::markAllRead,
                    )
                    LocalChapterLazyList(
                        chapters = state.chapters,
                        selectedIds = state.selectedChapterIds,
                        selectionActive = state.selectionActive,
                        onChapterClick = { chapter ->
                            if (state.selectionActive || chapter.missing || !chapter.format.isReadable) {
                                viewModel.toggleChapterSelection(chapter.id)
                            } else {
                                onOpenChapter(chapter.id)
                            }
                        },
                        onChapterLongClick = { chapter ->
                            viewModel.toggleChapterSelection(chapter.id)
                        },
                        onToggleSelection = { chapterId ->
                            viewModel.toggleChapterSelection(chapterId)
                        },
                        onToggleRead = { chapter ->
                            viewModel.markChapterRead(chapter.id, !chapter.isRead)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "series_header", contentType = "header") {
                    LocalSeriesHeaderContent(
                        series = series,
                        coverPath = coverPath,
                        nextChapter = nextChapter,
                        onReadClick = onOpenNext,
                        readingModeProfile = state.seriesReaderProfile,
                        onSetReadingMode = viewModel::setSeriesReadingMode,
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
                        onClearSelection = viewModel::clearSelection,
                        onMarkSelectedRead = viewModel::markSelectedRead,
                        onMarkAllRead = viewModel::markAllRead,
                    )
                }
                if (state.chapters.isEmpty()) {
                    item(key = "chapters_empty", contentType = "empty") {
                        Text(
                            text = stringResource(Res.string.local_library_chapters_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                } else {
                    items(
                        items = state.chapters,
                        key = { it.id },
                        contentType = { "chapter_row" },
                    ) { chapter ->
                        LocalChapterRow(
                            chapter = chapter,
                            selected = chapter.id in state.selectedChapterIds,
                            selectionActive = state.selectionActive,
                            onClick = {
                                if (state.selectionActive || chapter.missing || !chapter.format.isReadable) {
                                    viewModel.toggleChapterSelection(chapter.id)
                                } else {
                                    onOpenChapter(chapter.id)
                                }
                            },
                            onLongClick = { viewModel.toggleChapterSelection(chapter.id) },
                            onToggleSelection = { viewModel.toggleChapterSelection(chapter.id) },
                            onToggleRead = { viewModel.markChapterRead(chapter.id, !chapter.isRead) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalSeriesHeaderContent(
    series: LocalSeries,
    coverPath: String?,
    nextChapter: LocalChapter?,
    onReadClick: () -> Unit,
    readingModeProfile: SeriesReaderProfile?,
    onSetReadingMode: (ComicReadingMode?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .width(180.dp)
                .aspectRatio(0.7f),
        ) {
            LocalCoverBox(
                coverPath = coverPath,
                coverFingerprint = series.coverFingerprint,
                contentDescription = series.title,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Text(
            text = series.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp),
        )

        Row(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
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

        series.relativePath.takeIf { it.isNotBlank() }?.let { path ->
            Text(
                text = path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        series.authors?.takeIf { it.isNotBlank() }?.let { authors ->
            Text(
                text = authors,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }

        series.genres?.takeIf { it.isNotBlank() }?.let { genres ->
            Text(
                text = genres,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        series.tags?.takeIf { it.isNotBlank() }?.let { tags ->
            Text(
                text = tags,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        series.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 10,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        if (series.missing) {
            Text(
                text = stringResource(Res.string.local_library_series_unavailable_banner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        val canOpenNext = nextChapter != null && !nextChapter.missing && nextChapter.format.isReadable
        val continueChapter = if (series.lastReadAtMs != null) {
            LocalLibraryFilterPolicy.continueChapterLabel(nextChapter)
        } else {
            null
        }
        Button(
            onClick = onReadClick,
            enabled = canOpenNext,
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
        Row(
            modifier = Modifier
                .padding(top = 6.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = readingModeProfile?.mode == null,
                onClick = { onSetReadingMode(null) },
                colors = houseFilterChipColors(),
                label = { Text(text = stringResource(Res.string.local_library_reading_mode_inherit)) },
            )
            ComicReadingMode.entries.forEach { mode ->
                val label = when (mode) {
                    ComicReadingMode.PAGED_RTL -> Res.string.local_library_reading_mode_manga_rtl
                    ComicReadingMode.PAGED_LTR -> Res.string.local_library_reading_mode_ltr
                    ComicReadingMode.PAGED_VERTICAL -> Res.string.local_library_reading_mode_vertical
                    ComicReadingMode.WEBTOON -> Res.string.local_library_reading_mode_manhwa_webtoon
                    ComicReadingMode.WEBTOON_GAPS -> Res.string.local_library_reading_mode_gaps
                }
                FilterChip(
                    selected = readingModeProfile?.mode == mode,
                    onClick = { onSetReadingMode(mode) },
                    colors = houseFilterChipColors(),
                    label = { Text(text = stringResource(label)) },
                )
            }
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
    onClearSelection: () -> Unit,
    onMarkSelectedRead: (Boolean) -> Unit,
    onMarkAllRead: (Boolean) -> Unit,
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
                    imageVector = Tabler.Outline.ArrowsSort,
                    contentDescription = stringResource(
                        if (sortDescending) {
                            Res.string.local_library_sort_ascending_cd
                        } else {
                            Res.string.local_library_sort_descending_cd
                        },
                    ),
                )
            }
            if (selectionActive) {
                IconButton(onClick = onClearSelection) {
                    Icon(
                        imageVector = Tabler.Outline.X,
                        contentDescription = stringResource(Res.string.local_library_clear_selection),
                    )
                }
            }
        }

        if (selectionActive) {
            Text(
                text = stringResource(Res.string.local_library_selected_count, selectedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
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
        } else if (chapterCount > 0) {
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
    selectedIds: Set<String>,
    selectionActive: Boolean,
    onChapterClick: (LocalChapter) -> Unit,
    onChapterLongClick: (LocalChapter) -> Unit,
    onToggleSelection: (String) -> Unit,
    onToggleRead: (LocalChapter) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chapters.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
            Text(
                text = stringResource(Res.string.local_library_chapters_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
    ) {
        items(
            items = chapters,
            key = { it.id },
            contentType = { "chapter_row" },
        ) { chapter ->
            LocalChapterRow(
                chapter = chapter,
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
                    color = if (chapter.missing || !chapter.format.isReadable) {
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
                Text(
                    text = listOfNotNull(
                        volumeLabel,
                        pagesLabel,
                        formatBadge,
                        unavailableLabel,
                        comingSoonLabel,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                val fraction = LocalLibraryFilterPolicy.chapterProgressFraction(chapter)
                if (!chapter.isRead && fraction > 0f) {
                    JellyPlayLinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    )
                }
            }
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

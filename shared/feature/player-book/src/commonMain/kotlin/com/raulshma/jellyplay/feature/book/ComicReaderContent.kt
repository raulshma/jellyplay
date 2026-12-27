package com.raulshma.jellyplay.feature.book

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.model.BookSource

/**
 * Mode router for CBZ/CBR chapters with a live [ComicReaderController]: renders
 * [WebtoonReaderContent] when the effective profile's mode is webtoon, otherwise
 * the comic-upgraded [PagedReaderContent]. Sheet admission (`ReaderSheetStack`)
 * and `fitMode` live HERE above the mode branch so toggling Manga/Webtoon from
 * the settings sheet never unmounts the open sheet mid-interaction.
 */
@Composable
internal fun ComicReaderContent(
    state: BookReaderUiState.Ready,
    content: ReadyContent.Paged,
    viewModel: BookReaderViewModel,
    onBack: () -> Unit,
    comicController: ComicReaderController,
    onAdvanceChapter: (BookSource) -> Unit,
    onSeamlessAdvance: (BookSource, SeamlessHandoff) -> Unit,
    onUserActivity: () -> Unit = {},
    isRetained: Boolean = false,
) {
    val profile by comicController.profile.collectAsStateWithLifecycle()
    val metrics by comicController.metrics.collectAsStateWithLifecycle()
    val metricsProbeComplete by comicController.metricsProbeComplete.collectAsStateWithLifecycle()
    val sequence by comicController.sequence.collectAsStateWithLifecycle()
    val seriesKey by comicController.seriesKey.collectAsStateWithLifecycle()
    val preloadState by comicController.preloadState.collectAsStateWithLifecycle()
    val nextChapter by comicController.nextChapter.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()

    val sheets = remember { ReaderSheetStack() }
    var fitMode by remember { mutableStateOf(ReaderFitMode.FIT_WIDTH) }

    if (profile.isWebtoon) {
        WebtoonReaderContent(
            state = state,
            content = content,
            viewModel = viewModel,
            onBack = onBack,
            comicController = comicController,
            comicProfile = profile,
            comicMetrics = metrics,
            metricsProbeComplete = metricsProbeComplete,
            comicSequence = sequence,
            comicPreloadState = preloadState,
            nextChapter = nextChapter,
            onAdvanceChapter = onAdvanceChapter,
            onSeamlessAdvance = onSeamlessAdvance,
            sheets = sheets,
            onUserActivity = onUserActivity,
            isRetained = isRetained,
        )
    } else {
        PagedReaderContent(
            state = state,
            content = content,
            direction = profile.direction,
            viewModel = viewModel,
            onBack = onBack,
            comicController = comicController,
            comicProfile = profile,
            comicMetrics = metrics,
            comicSequence = sequence,
            comicPreloadState = preloadState,
            onAdvanceChapter = onAdvanceChapter,
            comicSheets = sheets,
            comicFitMode = fitMode,
            onUserActivity = onUserActivity,
        )
    }

    if (sheets.showSettings) {
        ComicReaderSettingsSheet(
            profile = profile,
            seriesKey = seriesKey,
            controller = comicController,
            fitMode = if (profile.isWebtoon) null else fitMode,
            onSetFitMode = if (profile.isWebtoon) null else { mode -> fitMode = mode },
            onDismissRequest = { sheets.showSettings = false },
        )
    }
    if (sheets.showBookmarks) {
        BookmarksSheet(
            bookmarks = bookmarks,
            title = state.title,
            onJump = { bookmark ->
                sheets.showBookmarks = false
                viewModel.jumpToBookmark(bookmark)
            },
            onDelete = { bookmark -> viewModel.deleteBookmark(bookmark.id) },
            onDismissRequest = { sheets.showBookmarks = false },
        )
    }
}

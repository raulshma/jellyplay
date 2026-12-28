package com.raulshma.jellyplay.feature.book

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.model.BookSource

/**
 * Mode router for CBZ/CBR chapters with a live [ComicReaderController]: renders
 * [WebtoonReaderContent] when the effective profile's mode is webtoon, otherwise
 * the comic-upgraded [PagedReaderContent]. Sheet admission (`ReaderSheetStack`)
 * and `fitMode` live above the mode branch so toggling Manga/Webtoon from
 * the settings sheet never unmounts the open sheet mid-interaction.
 */
@Composable
internal fun ComicReaderContent(
    state: BookReaderUiState.Ready,
    content: ReadyContent.Paged,
    viewModel: BookReaderViewModel,
    onBack: () -> Unit,
    comicController: ComicReaderController,
    sheets: ReaderSheetStack,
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

    val fitMode = profile.options.fit

    val options = profile.options
    LaunchedEffect(comicController, options.guideSeen) {
        if (!options.guideSeen) {
            kotlinx.coroutines.delay(1800)
            comicController.updateOptions { copy(guideSeen = true) }
        }
    }
    LaunchedEffect(sheets.autoTurning) {
        if (sheets.autoTurning && state.showControls) viewModel.toggleControls()
    }
    Box(
        Modifier.fillMaxSize()
            .then(if (options.fullscreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.systemBars))
            .then(if (!profile.isWebtoon || options.underCutout) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout)),
    ) {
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
                isRetained = isRetained,
                sheets = sheets,
                onUserActivity = onUserActivity,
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
    }

    if (sheets.showSettings) {
        ComicReaderSettingsSheet(
            profile = profile,
            seriesKey = seriesKey,
            controller = comicController,
            fitMode = if (profile.isWebtoon) null else fitMode,
            onDismissRequest = { sheets.showSettings = false },
        )
    }
    sheets.pageActions?.let { page ->
        ComicPageActions(page, state.title, comicController) { sheets.pageActions = null }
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

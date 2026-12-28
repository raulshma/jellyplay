package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Book
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalCoverCache
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataWriteOperations
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.LocalBookKeys
import com.raulshma.jellyplay.core.ui.components.JellyPlayBackHandler
import com.raulshma.jellyplay.feature.book.generated.resources.Res
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_error_cannot_open
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_error_no_path
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_error_unsupported_with_format
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_loading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.mp.KoinPlatform

/**
 * The full-screen book reader: paged books render a pager over rasterized
 * pages (pinch/double-tap zoom, fit modes); reflowable (EPUB) books render
 * the platform WebView host (full typography, live appearance pushes). Both
 * share the auto-hiding chrome (with the brightness veil under it),
 * direction-aware navigation and debounced progress reporting (the VM owns
 * the writes; the screen only feeds events). The renderers live in
 * ReaderContent.kt, the chrome in ReaderChrome.kt, input in ReaderInput.kt
 * and the sheets one file per sheet (…Sheet.kt / ReaderSelection.kt) — this
 * file is the state router plus the boot/error veils: a presentation-only
 * shell (the module pins its decisions, not its compose tree — no UI-test
 * lane here).
 */
@Composable
fun BookReaderScreen(
    itemId: String,
    onBack: () -> Unit,
    /** One-shot deep-link destination (detail "Contents" tap), EPUB href. */
    jumpHref: String? = null,
    /** One-shot deep-link destination, 0-based page (PDF). */
    jumpPage: Int? = null,
    /** Local-library chapter id; null opens [itemId] from Jellyfin. */
    localChapterId: String? = null,
    viewModel: BookReaderViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val direction by viewModel.readingDirection.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    var activeSource by remember(itemId, localChapterId) {
        mutableStateOf(BookSource.fromRoute(itemId, localChapterId))
    }
    val formatCache = remember { mutableStateMapOf<String, BookFormat>() }
    val pagedContent = (uiState as? BookReaderUiState.Ready)?.content as? ReadyContent.Paged
    val matchingPagedFormat = pagedContent
        ?.takeIf { it.bookKey.isBlank() || it.bookKey == activeSource.bookKey }
        ?.format
    val knownFormat = formatCache[activeSource.bookKey] ?: matchingPagedFormat
    SideEffect {
        if (pagedContent != null) {
            val key = pagedContent.bookKey.ifBlank { activeSource.bookKey }
            formatCache[key] = pagedContent.format
        }
    }

    val windowOps = rememberReaderWindowOps()
    DisposableEffect(Unit) {
        windowOps.enter()
        onDispose {
            windowOps.exit()
            viewModel.reportNow()
        }
    }


    // The reader is a full-screen player-class route: the shell's global back
    // handler is skipped while it is open (JellyPlayApp's isFullScreenRoute
    // branch), so it must intercept the system back itself — without this the
    // gesture/button falls through to the Activity and closes the app (the
    // video player's precedent). Open ModalBottomSheets intercept back through
    // their own windows first, so this only fires when the reader is exposed.
    JellyPlayBackHandler(enabled = true, onBack = onBack)

    LaunchedEffect(itemId, jumpHref, jumpPage, localChapterId) {
        viewModel.load(itemId, jumpHref, jumpPage, localChapterId)
    }

    val sessionHandoff = remember { ComicSessionHandoff() }
    DisposableEffect(sessionHandoff) {
        onDispose { sessionHandoff.clear() }
    }
    var seamlessAdvance by remember { mutableStateOf<BookSource?>(null) }
    var retainedChapter by remember { mutableStateOf<RetainedChapter?>(null) }

    // In-screen chapter chaining advances WITHOUT pushing a new Route.BookReader,
    // so Back from any chained chapter returns straight to the prior route.
    // final = false flushes the outgoing chapter's position without latching
    // finalReportFlushed or purging Jellyfin reader caches mid-session.
    val onAdvanceChapter: (BookSource) -> Unit = remember(viewModel) {
        { nextSource ->
            viewModel.reportNow(final = false)
            activeSource = nextSource
            when (nextSource) {
                is BookSource.LocalChapter -> viewModel.load(
                    itemId = LocalBookKeys.forChapter(nextSource.chapterId),
                    jumpHref = null,
                    jumpPage = null,
                    localChapterId = nextSource.chapterId,
                )
                is BookSource.Jellyfin -> viewModel.load(
                    itemId = nextSource.itemId,
                    jumpHref = null,
                    jumpPage = null,
                    localChapterId = null,
                )
            }
        }
    }

    val onSeamlessAdvance: (BookSource, SeamlessHandoff) -> Unit =
        remember(viewModel, sessionHandoff) {
            { nextSource, handoff ->
                sessionHandoff.offer(handoff)
                // Keep `activeSource` on the outgoing chapter until the incoming
                // chapter is Ready so its controller and decoded strip stay mounted
                // (no Loading black flash). The exact scroll position rides the handoff.
                seamlessAdvance = nextSource
                // Always start a seamlessly promoted chapter at page 0: resuming a
                // previously saved position would teleport to the end of a chapter
                // the user had already finished.
                viewModel.reportNow(final = false)
                when (nextSource) {
                    is BookSource.LocalChapter -> viewModel.load(
                        itemId = LocalBookKeys.forChapter(nextSource.chapterId),
                        jumpHref = null,
                        jumpPage = 0,
                        localChapterId = nextSource.chapterId,
                    )
                    is BookSource.Jellyfin -> viewModel.load(
                        itemId = nextSource.itemId,
                        jumpHref = null,
                        jumpPage = 0,
                        localChapterId = null,
                    )
                }
            }
        }

    val koin = remember { runCatching { KoinPlatform.getKoin() }.getOrNull() }
    val sessionOpener = remember(koin) { koin?.getOrNull<ComicSessionOpener>() }
    val tileCacheRegistry = remember(koin) { koin?.getOrNull<ComicTileCacheRegistry>() }
    val sequenceProvider = remember(koin) { koin?.getOrNull<ChapterSequenceProvider>() }
    val metricsRepository = remember(koin) { koin?.getOrNull<LocalPageMetricsRepository>() }
    val coverCache = remember(koin) { koin?.getOrNull<LocalCoverCache>() }
    val localLibraryRepository = remember(koin) { koin?.getOrNull<LocalLibraryRepository>() }
    val detailFeed = remember(koin) { koin?.getOrNull<DetailFeed>() }
    val userDataWriteOperations = remember(koin) { koin?.getOrNull<UserDataWriteOperations>() }

    val readingStatsRepository = remember(koin) { koin?.getOrNull<ReadingStatsRepository>() }
    val statsFlushScope = remember(koin) {
        koin?.getOrNull<CoroutineScope>(DatastoreQualifiers.applicationScope)
    }
    val sessionTracker = remember(readingStatsRepository) {
        readingStatsRepository?.let { ReadingSessionTracker(repository = it) }
    }
    val onReaderUserActivity: () -> Unit = remember(sessionTracker) {
        { sessionTracker?.onUserActivity() }
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    val readyState = uiState as? BookReaderUiState.Ready
    val effectiveFormat: BookFormat? = when (val c = readyState?.content) {
        is ReadyContent.Paged -> c.format
        is ReadyContent.Reflowable -> BookFormat.EPUB
        null -> null
    }

    LaunchedEffect(sessionTracker, activeSource, effectiveFormat, readyState != null) {
        val tracker = sessionTracker ?: return@LaunchedEffect
        val format = effectiveFormat ?: return@LaunchedEffect
        if (readyState == null) return@LaunchedEffect
        // Flush outgoing chapter segments BEFORE resetting state for the new source;
        // both run in this one coroutine so flush-then-start cannot interleave.
        tracker.flush(endNow = true)
        val (seriesKey, seriesTitle) = resolveSessionSeriesMeta(
            source = activeSource,
            fallbackTitle = readyState.title.ifBlank { activeSource.bookKey },
            localLibraryRepository = localLibraryRepository,
            detailFeed = detailFeed,
        )
        tracker.start(source = activeSource, seriesKey = seriesKey, title = seriesTitle, format = format)
        if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            tracker.onLifecyclePaused()
        }
        // Collectors are children of THIS per-chapter effect and start only AFTER
        // tracker.start above: first emission is the chapter's open/resume baseline
        // (never a turn or completion), and a chapter switch cancels stale collectors
        // before the next chapter's baseline is taken.
        coroutineScope {
            if (readyState.content is ReadyContent.Paged) {
                launch {
                    var prevPage: Int? = null
                    viewModel.uiState
                        .mapNotNull { (it as? BookReaderUiState.Ready)?.content as? ReadyContent.Paged }
                        .filter { it.bookKey.isBlank() || it.bookKey == activeSource.bookKey }
                        .map { Triple(it.currentPage, it.pageCount, it.format) }
                        .distinctUntilChangedBy { it.first }
                        .collect { (page, pageCount, pageFormat) ->
                            val previous = prevPage
                            prevPage = page
                            if (previous != null) {
                                val step = pageStatsStep(
                                    prevPage = previous,
                                    page = page,
                                    pageCount = pageCount,
                                    isComic = pageFormat.isComic,
                                )
                                tracker.onUserActivity(pagesTurnedDelta = step.pagesTurnedDelta)
                                if (step.chapterCompleted) tracker.onChapterCompleted()
                            }
                        }
                }
            }
            launch {
                var baselineSeen = false
                viewModel.currentEpubLocation
                    .mapNotNull { it }
                    .map { Triple(it.cfi, it.percent, it.remainingPages) }
                    .distinctUntilChanged()
                    .collect { (_, percent, remainingPages) ->
                        if (!baselineSeen) {
                            baselineSeen = true
                            return@collect
                        }
                        tracker.onUserActivity()
                        if (remainingPages == 0 || percent >= EPUB_COMPLETION_PERCENT) {
                            tracker.onChapterCompleted()
                        }
                    }
            }
        }
    }

    DisposableEffect(lifecycleOwner, sessionTracker, statsFlushScope) {
        val tracker = sessionTracker
        if (tracker == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> tracker.onLifecycleResumed()
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                        tracker.onLifecyclePaused()
                        statsFlushScope?.launch { tracker.flush() }
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                tracker.onLifecyclePaused()
            }
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                tracker.onLifecyclePaused()
                statsFlushScope?.launch { tracker.flush(endNow = true) }
            }
        }
    }

    LaunchedEffect(sessionTracker) {
        val tracker = sessionTracker ?: return@LaunchedEffect
        while (true) {
            delay(TRACKER_CHECKPOINT_INTERVAL_MS)
            tracker.flush()
        }
    }

    val comicFormat = knownFormat?.takeIf { it.isComic }
    val preferences = viewModel.preferences
    // Lives OUTSIDE the uiState `when` branch so a chapter-advance Loading veil
    // never disposes the controller mid-handoff.
    val comicController = remember(
        activeSource,
        comicFormat,
        sessionOpener,
        tileCacheRegistry,
        sequenceProvider,
        preferences,
    ) {
        if (comicFormat == null || sessionOpener == null ||
            tileCacheRegistry == null || sequenceProvider == null
        ) {
            null
        } else {
            val handoff = sessionHandoff.takeFor(activeSource)
            ComicReaderController(
                source = activeSource,
                format = comicFormat,
                preferences = preferences,
                sessionOpener = sessionOpener,
                chapterSequenceProvider = sequenceProvider,
                tileCacheRegistry = tileCacheRegistry,
                metricsRepository = metricsRepository,
                localLibraryRepository = localLibraryRepository,
                detailFeed = detailFeed,
                userDataWriteOperations = userDataWriteOperations,
                coverCache = coverCache,
                initialPreloaded = handoff?.preloaded,
                scrollContinuity = handoff?.continuity,
            )
        }
    }
    val comicSheets = remember(itemId, localChapterId) { ReaderSheetStack() }
    // Observe pauses here even when no chapter renderer is mounted during a handoff.
    DisposableEffect(lifecycleOwner, comicSheets) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) comicSheets.autoTurning = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(readyState != null, comicFormat, uiState is BookReaderUiState.Error) {
        if (uiState is BookReaderUiState.Error || (readyState != null && comicFormat == null)) {
            comicSheets.autoTurning = false
        }
    }
    val comicProfile = comicController?.profile?.collectAsStateWithLifecycle()?.value
    val orientation = comicProfile?.orientationLock ?: prefs.global.orientationLock
    val fullscreen = comicProfile?.options?.fullscreen ?: true
    val brightness = comicProfile?.options?.screenBrightness ?: 0
    val keepScreenOn = prefs.global.keepScreenOn || comicSheets.autoTurning
    LaunchedEffect(windowOps, orientation, keepScreenOn) {
        windowOps.applyPreferences(orientation, keepScreenOn)
    }
    LaunchedEffect(windowOps, fullscreen, brightness) {
        windowOps.applyDisplay(fullscreen, brightness)
    }
    DisposableEffect(comicController) {
        onDispose { comicController?.close() }
    }

    SideEffect {
        val ready = uiState as? BookReaderUiState.Ready
        val controller = comicController
        val readyBookKey = (ready?.content as? ReadyContent.Paged)?.bookKey
        // Only retain matched (state, controller) pairs — retaining a
        // mismatched pair would re-create the lag-frame hazard it prevents.
        if (ready != null && controller != null && !readyBookKey.isNullOrBlank() &&
            controller.sourceBookKey == readyBookKey && retainedChapter?.state !== ready
        ) {
            retainedChapter = RetainedChapter(state = ready, controller = controller)
        }
    }

    val pendingSeamless = seamlessAdvance
    LaunchedEffect(uiState, pendingSeamless) {
        when (val state = uiState) {
            is BookReaderUiState.Ready -> {
                val readyBookKey = (state.content as? ReadyContent.Paged)?.bookKey
                val pending = pendingSeamless
                if (pending != null &&
                    (readyBookKey.isNullOrBlank() || readyBookKey == pending.bookKey)
                ) {
                    activeSource = pending
                    seamlessAdvance = null
                    // A non-paged Ready never creates a comic controller to
                    // consume the handoff; clear it here so the latch cannot strand.
                    if (state.content !is ReadyContent.Paged) sessionHandoff.clear()
                } else if (!readyBookKey.isNullOrBlank() && pending == null && readyBookKey != activeSource.bookKey) {
                    sessionHandoff.clear()
                }
            }
            is BookReaderUiState.Error -> {
                sessionHandoff.clear()
                seamlessAdvance = null
            }
            else -> Unit
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        when (val state = uiState) {
            BookReaderUiState.Idle -> LoadingVeil(BookReaderUiState.Loading())
            is BookReaderUiState.Loading -> {
                val retained = retainedChapter?.takeIf { pendingSeamless != null }
                if (retained != null) {
                    RenderReadyChapter(
                        state = retained.state,
                        activeController = retained.controller,
                        chapterSource = activeSource,
                        comicSheets = comicSheets,
                        viewModel = viewModel,
                        direction = direction,
                        onBack = onBack,
                        onAdvanceChapter = onAdvanceChapter,
                        onSeamlessAdvance = onSeamlessAdvance,
                        onUserActivity = onReaderUserActivity,
                        isRetained = true,
                    )
                } else {
                    LoadingVeil(state)
                }
            }
            is BookReaderUiState.Error -> ErrorVeil(state, onBack)
            is BookReaderUiState.Ready -> {
                // Seamless lag frame: the new chapter's Ready can compose one frame
                // before `activeSource` (and thus its controller) catches up. Never
                // render the new content with the outgoing controller/list state —
                // keep the retained chapter mounted until the switch lands.
                val readyBookKey = (state.content as? ReadyContent.Paged)?.bookKey
                val mismatchedController = comicController != null &&
                    !readyBookKey.isNullOrBlank() &&
                    comicController.sourceBookKey != readyBookKey
                val retained = retainedChapter?.takeIf { mismatchedController && pendingSeamless != null }
                RenderReadyChapter(
                    state = retained?.state ?: state,
                    activeController = retained?.controller ?: comicController,
                    chapterSource = activeSource,
                    comicSheets = comicSheets,
                    viewModel = viewModel,
                    direction = direction,
                    onBack = onBack,
                    onAdvanceChapter = onAdvanceChapter,
                    onSeamlessAdvance = onSeamlessAdvance,
                    onUserActivity = onReaderUserActivity,
                    isRetained = retained != null,
                )
            }
        }
    }
}

/** Last matched (Ready, controller) pair kept mounted across a seamless switch lag. */
private data class RetainedChapter(
    val state: BookReaderUiState.Ready,
    val controller: ComicReaderController?,
)

@Composable
private fun RenderReadyChapter(
    state: BookReaderUiState.Ready,
    activeController: ComicReaderController?,
    chapterSource: BookSource,
    comicSheets: ReaderSheetStack,
    viewModel: BookReaderViewModel,
    direction: ReadingDirection,
    onBack: () -> Unit,
    onAdvanceChapter: (BookSource) -> Unit,
    onSeamlessAdvance: (BookSource, SeamlessHandoff) -> Unit,
    onUserActivity: () -> Unit,
    isRetained: Boolean = false,
) {
    when (val content = state.content) {
        is ReadyContent.Paged -> {
            if (activeController != null && content.format.isComic) {
                key(chapterSource.bookKey) {
                    ComicReaderContent(
                        state = state,
                        content = content,
                        viewModel = viewModel,
                        onBack = onBack,
                        comicController = activeController,
                        sheets = comicSheets,
                        onAdvanceChapter = onAdvanceChapter,
                        onSeamlessAdvance = onSeamlessAdvance,
                        onUserActivity = onUserActivity,
                        isRetained = isRetained,
                    )
                }
            } else {
                PagedReaderContent(
                    state = state,
                    content = content,
                    direction = direction,
                    viewModel = viewModel,
                    onBack = onBack,
                    onUserActivity = onUserActivity,
                )
            }
        }
        is ReadyContent.Reflowable -> ReflowableReaderContent(
            state = state,
            content = content,
            direction = direction,
            viewModel = viewModel,
            onBack = onBack,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingVeil(state: BookReaderUiState.Loading) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (state.progress != null) {
                LinearWavyProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth(0.5f),
                )
            } else {
                LoadingIndicator(modifier = Modifier.size(48.dp))
            }
            Text(
                text = stringResource(Res.string.book_reader_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun ErrorVeil(state: BookReaderUiState.Error, onBack: () -> Unit) {
    val message = when (state.reason) {
        BookReaderUiState.ErrorReason.CannotOpen ->
            stringResource(Res.string.book_reader_error_cannot_open)
        BookReaderUiState.ErrorReason.UnsupportedFormat -> when {
            state.detail != null ->
                stringResource(Res.string.book_reader_error_unsupported_with_format, state.detail)
            else ->
                stringResource(Res.string.book_reader_error_no_path)
        }
    }
    // Player-style transient error: show the reason briefly, then pop back.
    LaunchedEffect(Unit) {
        delay(ERROR_AUTO_BACK_MS)
        onBack()
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(24.dp)
                .background(Color.White.copy(alpha = 0.08f), ShapeCache.smooth12)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Icon(
                imageVector = Tabler.Outline.Book,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
            )
            Text(text = message, style = MaterialTheme.typography.bodyLarge, color = Color.White)
        }
    }
}

private const val TRACKER_CHECKPOINT_INTERVAL_MS = 30_000L
private const val EPUB_COMPLETION_PERCENT = 0.995

private suspend fun resolveSessionSeriesMeta(
    source: BookSource,
    fallbackTitle: String,
    localLibraryRepository: LocalLibraryRepository?,
    detailFeed: DetailFeed?,
): Pair<String?, String> = when (source) {
    is BookSource.LocalChapter -> {
        val chapter = localLibraryRepository?.let { repo ->
            runCatchingRethrowingCancellation { repo.getChapter(source.chapterId) }.getOrNull()
        }
        val series = chapter?.let { ch ->
            localLibraryRepository?.let { repo ->
                runCatchingRethrowingCancellation { repo.getSeries(ch.seriesId) }.getOrNull()
            }
        }
        val seriesKey = chapter?.seriesId?.let { "local:$it" }
        seriesKey to (series?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle)
    }
    is BookSource.Jellyfin -> {
        val detail = detailFeed?.let { feed ->
            runCatchingRethrowingCancellation { feed.getMediaDetail(source.itemId, false).getOrNull() }.getOrNull()
        }
        val item = detail?.item
        val seriesKey = item?.seriesId?.takeIf { it.isNotBlank() }?.let { "jf:$it" }
        seriesKey to (item?.seriesName?.takeIf { it.isNotBlank() } ?: fallbackTitle)
    }
}

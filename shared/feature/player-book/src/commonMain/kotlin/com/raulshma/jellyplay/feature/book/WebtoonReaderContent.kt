package com.raulshma.jellyplay.feature.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import com.raulshma.jellyplay.core.datastore.reader.WideRotation
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.PhotoOff
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens
import com.raulshma.jellyplay.core.designsystem.theme.fadeTweenSpec
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.time.Clock

private const val WEBTOON_MIN_SCALE = 0.5f
private const val WEBTOON_MAX_SCALE = 4f
private const val WEBTOON_DOUBLE_TAP_SCALE = 2f
private const val DEFAULT_PAGE_ASPECT = 0.6667f
private const val WEBTOON_PREFETCH_COALESCE_MS = 60L
private const val WEBTOON_ZOOM_SETTLE_MS = 300L
private const val WEBTOON_COLUMN_MAX_WIDTH_DP = 840
private const val WEBTOON_ACTIVITY_THROTTLE_MS = 10_000L
private const val WEBTOON_MIN_PREFETCH_MARGIN_PX = 512

/** Throttle gate for strip scroll/pan activity pings (pure — pinned by unit tests). */
internal fun webtoonActivityThrottleAllows(
    lastReportMs: Long,
    nowMs: Long,
    throttleMs: Long = WEBTOON_ACTIVITY_THROTTLE_MS,
): Boolean = lastReportMs < 0L || nowMs - lastReportMs >= throttleMs

/** Non-UI timestamp holder: throttling never triggers recomposition. */
private class WebtoonActivityThrottle {
    var lastReportMs: Long = -1L
}

/** Clamps horizontal strip translation to half the overflow of a [scale]× scaled strip of [containerWidthPx]. */
internal fun clampWebtoonPanX(panX: Float, scale: Float, containerWidthPx: Int): Float {
    val maxPan = (scale - 1f).coerceAtLeast(0f) * containerWidthPx.coerceAtLeast(0) / 2f
    return panX.coerceIn(-maxPan, maxPan)
}

/** Column fraction of the viewport width after symmetric `webtoonSidePaddingPct` insets. */
internal fun webtoonColumnWidthFraction(sidePaddingPct: Int, widthPct: Int = 100): Float {
    val clamped = sidePaddingPct.coerceIn(
        ReaderStore.MIN_WEBTOON_SIDE_PADDING_PCT,
        ReaderStore.MAX_WEBTOON_SIDE_PADDING_PCT,
    )
    return (1f - 2f * clamped / 100f).coerceIn(0.3f, 1f) * (widthPct.coerceIn(1, 100) / 100f)
}

/** Neighbor pages to warm when [page] rests: lead next first, then previous, then two further ahead. */
internal fun webtoonNeighborPages(page: Int, pageCount: Int): List<Int> {
    if (pageCount <= 0) return emptyList()
    return listOf(page + 1, page - 1, page + 2, page + 3).filter { it in 0 until pageCount && it != page }
}

/**
 * Slice indexes whose rendered boxes intersect the page-local visible window
 * expanded by [marginPx]. Slice heights derive from [tileAspects] at the
 * measured [pageWidthPx]; empty when the layout is not measured yet or the
 * page is outside the viewport.
 */
internal fun visibleWebtoonTileRange(
    tileAspects: List<Float>,
    pageWidthPx: Int,
    visibleTopPx: Int,
    visibleBottomPx: Int,
    marginPx: Int,
): IntRange {
    if (tileAspects.isEmpty() || pageWidthPx <= 0 || visibleBottomPx < visibleTopPx) return IntRange.EMPTY
    val width = pageWidthPx.toFloat()
    val margin = marginPx.coerceAtLeast(0)
    val top = visibleTopPx.toFloat() - margin
    val bottom = visibleBottomPx.toFloat() + margin
    var cursor = 0f
    var first = -1
    var last = -1
    tileAspects.forEachIndexed { index, aspect ->
        val height = width / aspect.coerceAtLeast(0.05f)
        val tileTop = cursor
        val tileBottom = cursor + height
        if (tileBottom >= top && tileTop <= bottom) {
            if (first < 0) first = index
            last = index
        }
        cursor = tileBottom
    }
    return if (first < 0) IntRange.EMPTY else first..last
}

/**
 * Vertical comic/manhwa strip (ADR-0027 Phase 3, CBZ/CBR only). Container-level
 * pinch/double-tap zoom sits AROUND the [LazyColumn] (never on chrome or the
 * transition card); single-finger vertical drags pass through unimpeded while
 * horizontal drags pan only when zoomed past 1×. Page heights reserve from
 * [LocalPageMetrics] (cropped when `autoCropBorders` is on) so tile decode never
 * shifts layout mid-scroll, and pages report via `derivedStateOf { firstVisibleItemIndex }`
 * minus the previous-chapter banner header offset.
 */
@Composable
internal fun WebtoonReaderContent(
    state: BookReaderUiState.Ready,
    content: ReadyContent.Paged,
    viewModel: BookReaderViewModel,
    onBack: () -> Unit,
    comicController: ComicReaderController,
    comicProfile: EffectiveComicProfile,
    comicMetrics: Map<Int, LocalPageMetrics>,
    metricsProbeComplete: Boolean,
    comicSequence: ChapterSequence,
    comicPreloadState: ChapterPreloadState,
    onAdvanceChapter: (BookSource) -> Unit,
    sheets: ReaderSheetStack,
    onUserActivity: () -> Unit = {},
    nextChapter: PreloadedNextChapter? = null,
    onSeamlessAdvance: (BookSource, PreloadedNextChapter?) -> Unit,
) {
    val maxPage = (content.pageCount - 1).coerceAtLeast(0)
    val previousLink = comicSequence.previous
    val nextLink = comicSequence.next
    val headerCount = if (previousLink != null) 1 else 0
    val liveNext = nextChapter?.takeIf { nextLink != null && it.link.source.bookKey == nextLink.source.bookKey }
    // Honor showChapterTransition: when OFF, liveNext streams directly below the
    // last page with no interstitial card; when ON, show the card between chapters.
    val showTransitionCard = comicProfile.showChapterTransition && nextLink != null
    val nextChapterStartIndex = headerCount + content.pageCount + (if (showTransitionCard) 1 else 0)

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (content.currentPage.coerceIn(0, maxPage) + headerCount),
    )
    val scope = rememberCoroutineScope()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val session by comicController.session.collectAsStateWithLifecycle()
    val sessionReady = session != null
    val bookmarked = remember(bookmarks, state) { viewModel.hasBookmarkAtCurrentPosition() }

    val visibleTileKeysByPage = remember(comicController) { mutableMapOf<String, Set<ComicTileKey>>() }
    val publishProtectedKeys: () -> Unit = remember(comicController) {
        {
            val merged = HashSet<ComicTileKey>()
            for (set in visibleTileKeysByPage.values) merged.addAll(set)
            comicController.setProtectedTileKeys(merged)
        }
    }
    val updateVisibleKeys: (String, Set<ComicTileKey>) -> Unit = remember(comicController) {
        { pageKey, keys ->
            if (keys.isEmpty()) {
                visibleTileKeysByPage.remove(pageKey)
            } else {
                visibleTileKeysByPage[pageKey] = keys
            }
            publishProtectedKeys()
        }
    }
    // Hoisted pruning of off-screen protected keys (avoids per-item DisposableEffect
    // inside LazyColumn per CODING_STANDARDS.md).
    LaunchedEffect(listState, comicController) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapTo(HashSet<Any>()) { it.key } }
            .distinctUntilChanged()
            .collect { activeKeys ->
                if (visibleTileKeysByPage.keys.retainAll(activeKeys)) {
                    publishProtectedKeys()
                }
            }
    }

    val isTv = LocalTvMode.current
    AutoHideControlsEffect(
        state.showControls,
        prefs.controlsAutoHideTimeoutMs(isTv),
        sheets.open,
        onTimeout = viewModel::toggleControls,
    )

    val currentPage by remember(listState, headerCount, content.pageCount) {
        derivedStateOf {
            (listState.firstVisibleItemIndex - headerCount).coerceIn(0, maxPage)
        }
    }

    LaunchedEffect(listState, headerCount, content.pageCount, comicController, nextLink?.source, comicProfile.preloadNextChapter) {
        snapshotFlow { currentPage }
            .distinctUntilChanged()
            .collect { page ->
                viewModel.onPageChanged(page)
                comicController.onPageChanged(page, content.pageCount)
            }
    }

    // Taps, automatic motion and the first-visible-item observer may reach the same
    // boundary in one frame. Transfer the warm session only once per destination.
    val latestOnSeamlessAdvance by rememberUpdatedState(onSeamlessAdvance)
    var advancingTo by remember(content.bookKey) { mutableStateOf<String?>(null) }
    val advanceToChapter: (ChapterLink) -> Unit = remember(comicController) {
        { link ->
            if (advancingTo != link.source.bookKey) {
                advancingTo = link.source.bookKey
                comicController.onChapterTransitionConfirmed()
                val handoff = comicController.takePreloadedNextChapter(link.source)
                latestOnSeamlessAdvance(link.source, handoff)
            }
        }
    }
    LaunchedEffect(listState, nextLink, nextChapterStartIndex, content.bookKey) {
        val next = nextLink ?: return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .collect { firstVisible ->
                if (firstVisible >= nextChapterStartIndex) advanceToChapter(next)
            }
    }

    // Keep reading-session idle timer alive while actively scrolling/panning within one
    // tall strip page (ADR-0027 D16). Throttled + non-reactive holder so frame-rate
    // scroll deltas neither spam tracker writes nor recompose. Gated on
    // `isScrollInProgress` so initial layout/recomposition is never activity.
    val latestOnUserActivity by rememberUpdatedState(onUserActivity)
    val activityThrottle = remember { WebtoonActivityThrottle() }
    LaunchedEffect(listState) {
        snapshotFlow {
            Triple(listState.isScrollInProgress, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }.collect { (scrolling, _, _) ->
            if (scrolling) {
                val nowMs = Clock.System.now().toEpochMilliseconds()
                if (webtoonActivityThrottleAllows(activityThrottle.lastReportMs, nowMs)) {
                    activityThrottle.lastReportMs = nowMs
                    latestOnUserActivity()
                }
            }
        }
    }

    LaunchedEffect(listState, content.currentPage, headerCount, content.pageCount) {
        val targetPage = content.currentPage.coerceIn(0, maxPage)
        val firstVisiblePage = (listState.firstVisibleItemIndex - headerCount).coerceIn(0, maxPage)
        val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            ?: listState.firstVisibleItemIndex
        val lastVisiblePage = (lastVisibleIndex - headerCount).coerceIn(0, maxPage)
        if (!listState.isScrollInProgress && (targetPage < firstVisiblePage || targetPage > lastVisiblePage)) {
            listState.scrollToItem(targetPage + headerCount)
        }
    }

    var doubleTapZoomToken by remember { mutableStateOf(0) }
    LaunchedEffect(currentPage) { doubleTapZoomToken = 0 }

    val options = comicProfile.options
    var visibleScale by remember { mutableFloatStateOf(1f) }
    val colorFilter = remember(comicProfile) { comicProfile.pageFilter() }
    fun turn(forward: Boolean): Boolean {
        val movable = if (forward) listState.canScrollForward else listState.canScrollBackward
        if (!movable) {
            if (forward && nextLink != null) advanceToChapter(nextLink)
            else if (!forward && previousLink != null) onAdvanceChapter(previousLink.source)
            else return false
        } else {
            val distance = listState.layoutInfo.viewportSize.height * if (forward) 0.9f else -0.9f
            scope.launch {
                if (comicProfile.animatedPageTurns) listState.animateScrollBy(distance) else listState.scrollBy(distance)
            }
        }
        return true
    }
    ComicAutoTurn(
        sheets, options.intervalSeconds, state.showControls,
        scroll = { fraction ->
            val height = listState.layoutInfo.viewportSize.height
            if (height > 0 && listState.canScrollForward) {
                listState.dispatchRawDelta(height * fraction)
            }
            height == 0 || listState.canScrollForward
        },
    ) { turn(true) }
    val backgroundColor = readerBackgroundColor(comicProfile.background, MaterialTheme.colorScheme.background)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .readerInput(
                direction = comicProfile.direction,
                onForward = { latestOnUserActivity(); turn(true) },
                onBackward = { latestOnUserActivity(); turn(false) },
                comic = comicProfile,
                onManualKey = { sheets.autoTurning = false },
                onChapterKey = { forward ->
                    val link = comicSequence.neighbor(forward)
                    if (link != null) onAdvanceChapter(link.source)
                },
                onLongPress = if (!options.longPress) null else { point ->
                    val layout = listState.layoutInfo
                    val y = point.y / visibleScale
                    val item = layout.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
                    sheets.pageActions = item?.index?.minus(headerCount)?.takeIf { it in 0..maxPage }
                },
                onBack = onBack,
                onToggleControls = {
                    latestOnUserActivity()
                    sheets.showSettings = false
                    viewModel.toggleControls()
                },
                volumeKeyPaging = comicProfile.volumeKeyPaging,
                onDoubleTap = if (options.stripDoubleTap) ({ latestOnUserActivity(); doubleTapZoomToken++ }) else null,
                preset = comicProfile.tapZonePreset,
                invertTapZones = comicProfile.invertTapZones,
                isTv = isTv,
            ),
    ) {
        val columnFraction = webtoonColumnWidthFraction(comicProfile.webtoonSidePaddingPct, options.stripWidth)
        val surfaceWidthPx = constraints.maxWidth.coerceAtLeast(1)
        val targetWidthPx = (surfaceWidthPx * columnFraction).toInt().coerceAtLeast(320)

        LaunchedEffect(targetWidthPx, comicController) {
            comicController.setPreloadTargetWidth(targetWidthPx)
        }

        // Prefetch neighbor pages continuously as currentPage advances (short coalesce,
        // never gated on scroll stop so rapid scrolling stays ahead of the viewport).
        // Keyed on currentPage + whether metrics exist for the current neighborhood so
        // unrelated background batches/crops never cancel an in-flight prefetch.
        val hasCurrentMetrics = comicMetrics[currentPage] != null
        LaunchedEffect(currentPage, targetWidthPx, sessionReady, content.pageCount, hasCurrentMetrics) {
            if (!sessionReady || content.pageCount <= 0 || !hasCurrentMetrics) return@LaunchedEffect
            delay(WEBTOON_PREFETCH_COALESCE_MS)
            comicController.prefetchNeighbors(
                currentPage = currentPage,
                neighborPages = webtoonNeighborPages(currentPage, content.pageCount),
                targetWidthPx = targetWidthPx,
                webtoon = true,
            )
        }

        WebtoonZoomContainer(
            doubleTapZoomToken = doubleTapZoomToken,
            disableZoomOut = comicProfile.webtoonDisableZoomOut,
            zoomMillis = options.zoomMillis,
            onScaleSettled = { visibleScale = it },
            modifier = Modifier.fillMaxSize().comicTouch(sheets, options.hideDistance) {
                if (state.showControls && !sheets.open) viewModel.toggleControls()
            },
            onUserActivity = latestOnUserActivity,
        ) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(comicProfile.effectiveWebtoonGapDp.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (previousLink != null) {
                    item(key = "webtoon_previous_chapter", contentType = "webtoon_banner") {
                        PreviousChapterBanner(
                            previousTitle = previousLink.title,
                            onOpenPrevious = { onAdvanceChapter(previousLink.source) },
                            modifier = Modifier.padding(16.dp),
                            previousChapterLabel = previousLink.chapterLabel,
                        )
                    }
                }

                items(
                    count = content.pageCount,
                    key = { page -> "webtoon_page_$page" },
                    contentType = { "webtoon_page" },
                ) { pageIndex ->
                    val pageKey = "webtoon_page_$pageIndex"
                    WebtoonColumnFrame(
                        widthPct = options.stripWidth,
                        sidePaddingPct = comicProfile.webtoonSidePaddingPct,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        WebtoonPageItem(
                            profile = comicProfile,
                            pageIndex = pageIndex,
                            pageKey = pageKey,
                            targetSession = session,
                            metrics = comicMetrics[pageIndex],
                            metricsProbeComplete = metricsProbeComplete,
                            autoCropBorders = comicProfile.autoCropBorders,
                            targetWidthPx = targetWidthPx,
                            colorFilter = colorFilter,
                            listState = listState,
                            comicController = comicController,
                            onRequestBorderCrop = { comicController.requestBorderCrops(listOf(pageIndex)) },
                            onVisibleKeysChanged = updateVisibleKeys,
                        )
                    }
                }

                if (showTransitionCard) {
                    val transitionNext = checkNotNull(nextLink)
                    item(key = "webtoon_chapter_transition", contentType = "webtoon_transition") {
                        ChapterTransitionCard(
                            finishedTitle = comicSequence.current?.title ?: state.title,
                            nextTitle = transitionNext.title,
                            onContinue = { advanceToChapter(transitionNext) },
                            modifier = Modifier.padding(16.dp),
                            nextChapterLabel = transitionNext.chapterLabel,
                            preloadState = comicPreloadState,
                        )
                    }
                }

                if (liveNext != null) {
                    items(
                        count = liveNext.session.pageCount,
                        key = { page -> "webtoon_next_page_${liveNext.link.source.bookKey}_$page" },
                        contentType = { "webtoon_page" },
                    ) { pageIndex ->
                        val nextPageKey = "webtoon_next_page_${liveNext.link.source.bookKey}_$pageIndex"
                        WebtoonColumnFrame(
                            widthPct = options.stripWidth,
                            sidePaddingPct = comicProfile.webtoonSidePaddingPct,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            WebtoonPageItem(
                                profile = comicProfile,
                                pageIndex = pageIndex,
                                pageKey = nextPageKey,
                                targetSession = liveNext.session,
                                metrics = liveNext.metrics[pageIndex],
                                metricsProbeComplete = comicPreloadState == ChapterPreloadState.READY,
                                autoCropBorders = comicProfile.autoCropBorders,
                                targetWidthPx = targetWidthPx,
                                colorFilter = colorFilter,
                                listState = listState,
                                comicController = comicController,
                                onRequestBorderCrop = {},
                                onVisibleKeysChanged = updateVisibleKeys,
                            )
                        }
                    }
                }
                // Give a cold chapter (or a very short warm preview) enough scroll
                // range to reach the handoff even when the transition card is off.
                if (nextLink != null) {
                    item(key = "webtoon_next_boundary", contentType = "webtoon_boundary") {
                        Box(
                            Modifier.fillMaxWidth().fillParentMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            androidx.compose.material3.TextButton(onClick = { advanceToChapter(nextLink) }) {
                                androidx.compose.material3.Text(nextLink.title)
                            }
                        }
                    }
                }
            }
        }

        BrightnessDimOverlay(comicProfile.brightnessPct)

        ComicOverlays(comicProfile, state.showControls, currentPage, content.pageCount, currentPage) { page ->
            scope.launch { listState.scrollToItem(page + headerCount) }
        }
        ReaderTopBar(
            state = state,
            bookmarked = bookmarked,
            onToggleBookmark = viewModel::toggleBookmarkAtCurrentPosition,
            onOpenBookmarks = { sheets.showBookmarks = true },
            onOpenSettings = { sheets.showSettings = true },
            onBack = onBack,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        AnimatedVisibility(
            visible = state.showControls,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            WebtoonBottomBar(
                comicActions = {
                    ComicActions(
                        sheets, currentPage, comicSequence, onAdvanceChapter,
                        chapterMarked = ReaderBookmarkCodec.hasChapter(bookmarks, content.bookKey),
                        toggleChapter = { viewModel.toggleBookmarkAtCurrentPosition(wholeChapter = true) },
                    )
                },
                currentPage = currentPage,
                pageCount = content.pageCount,
                brightnessPct = comicProfile.brightnessPct,
                onBrightnessChange = viewModel.preferences::setBrightnessPct,
                onSeekPage = { page ->
                    val target = page.coerceIn(0, maxPage)
                    scope.launch {
                        viewModel.onPageChanged(target)
                        listState.animateScrollToItem(target + headerCount)
                    }
                },
            )
        }

    }
}

/** Readable centered strip column: capped on wide screens, `sidePaddingPct` inset on phones/tablets. */
@Composable
internal fun WebtoonColumnFrame(
    sidePaddingPct: Int,
    widthPct: Int = 100,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = WEBTOON_COLUMN_MAX_WIDTH_DP.dp)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(webtoonColumnWidthFraction(sidePaddingPct, widthPct)),
            ) {
                content()
            }
        }
    }
}

/**
 * Container zoom wrapper around the strip [LazyColumn]: pinch with 2+ fingers
 * scales the canvas, horizontal drags pan only when zoomed (vertical drags are
 * never consumed so strip scrolling stays native), double-tap animates 1× ↔ 2×
 * via the M3 motion scheme, and `webtoonDisableZoomOut` floors scale at 1×.
 */
@Composable
internal fun WebtoonZoomContainer(
    doubleTapZoomToken: Int,
    disableZoomOut: Boolean,
    zoomMillis: Int = LoopMotionTokens.BOOK_DOUBLE_TAP_ZOOM_MILLIS,
    modifier: Modifier = Modifier,
    onScaleSettled: (Float) -> Unit = {},
    onUserActivity: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    val containerWidthPx = remember { mutableIntStateOf(1080) }
    val minScale = if (disableZoomOut) 1f else WEBTOON_MIN_SCALE
    val readerMotionScheme = MaterialTheme.motionScheme
    val latestOnScaleSettled by rememberUpdatedState(onScaleSettled)
    val latestOnUserActivity by rememberUpdatedState(onUserActivity)
    val gestureActivityThrottle = remember { WebtoonActivityThrottle() }

    LaunchedEffect(Unit) {
        snapshotFlow { scale }
            .distinctUntilChanged()
            .collectLatest { settled ->
                delay(WEBTOON_ZOOM_SETTLE_MS)
                latestOnScaleSettled(settled)
            }
    }

    LaunchedEffect(minScale) {
        if (scale < minScale) {
            scale = minScale
            panX = clampWebtoonPanX(panX, scale, containerWidthPx.intValue)
        }
    }

    LaunchedEffect(doubleTapZoomToken, containerWidthPx.intValue) {
        if (doubleTapZoomToken == 0) return@LaunchedEffect
        val target = if (scale > 1.05f) 1f else WEBTOON_DOUBLE_TAP_SCALE
        val animatable = Animatable(scale)
        animatable.animateTo(
            target,
            fadeTweenSpec(readerMotionScheme, zoomMillis, FastOutSlowInEasing),
        ) {
            scale = value.coerceIn(minScale, WEBTOON_MAX_SCALE)
            panX = if (value <= 1f) 0f else clampWebtoonPanX(panX, scale, containerWidthPx.intValue)
        }
        if (target <= 1f) panX = 0f
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { containerWidthPx.intValue = it.width.coerceAtLeast(1) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The list must measure the portion visible through the zoomed layer.
                // Otherwise its scroll range ends before the bottom of the last panel.
                .layout { measurable, constraints ->
                    val height = (constraints.maxHeight / scale).roundToInt().coerceAtLeast(1)
                    val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                    layout(child.width, constraints.maxHeight) { child.place(0, 0) }
                }
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = panX
                }
                .pointerInput(minScale, containerWidthPx.intValue) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val nextScale = (scale * zoomChange).coerceIn(minScale, WEBTOON_MAX_SCALE)
                                    scale = nextScale
                                    panX = clampWebtoonPanX(panX + panChange.x, nextScale, containerWidthPx.intValue)
                                    event.changes.forEach { change -> change.consume() }
                                    val nowMs = Clock.System.now().toEpochMilliseconds()
                                    if (webtoonActivityThrottleAllows(gestureActivityThrottle.lastReportMs, nowMs)) {
                                        gestureActivityThrottle.lastReportMs = nowMs
                                        latestOnUserActivity()
                                    }
                                }
                            } else if (scale > 1.01f) {
                                val change = pressed.first()
                                val delta = change.positionChange()
                                if (abs(delta.x) > abs(delta.y) && delta.x != 0f) {
                                    panX = clampWebtoonPanX(panX + delta.x, scale, containerWidthPx.intValue)
                                    change.consume()
                                    val nowMs = Clock.System.now().toEpochMilliseconds()
                                    if (webtoonActivityThrottleAllows(gestureActivityThrottle.lastReportMs, nowMs)) {
                                        gestureActivityThrottle.lastReportMs = nowMs
                                        latestOnUserActivity()
                                    }
                                }
                            }
                        }
                    }
                },
        ) {
            content()
        }
    }
}

private data class WebtoonPageVisual(
    val tileAspects: List<Float> = emptyList(),
    val tileBitmaps: List<ImageBitmap?> = emptyList(),
    val fullBitmap: ImageBitmap? = null,
    val fullAspect: Float = DEFAULT_PAGE_ASPECT,
    val loading: Boolean = true,
    val failed: Boolean = false,
)

/**
 * One webtoon strip page: exact aspect-ratio placeholder boxes from [metrics]
 * (cropped bounds when [autoCropBorders] and cached crop rect exist) filled
 * progressively by vertical tile spans so layout never jumps. Waits out active
 * flings before decoding high-res tiles and falls back to a single bounded page
 * bitmap when spans are unavailable or a tile fails. Color matrix applies to
 * page bitmaps only.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WebtoonPageItem(
    profile: EffectiveComicProfile,
    pageIndex: Int,
    pageKey: String,
    targetSession: ComicRenderSession?,
    metrics: LocalPageMetrics?,
    metricsProbeComplete: Boolean,
    autoCropBorders: Boolean,
    targetWidthPx: Int,
    colorFilter: ColorFilter?,
    listState: LazyListState,
    comicController: ComicReaderController,
    onRequestBorderCrop: () -> Unit,
    onVisibleKeysChanged: (String, Set<ComicTileKey>) -> Unit,
) {
    val sessionReady = targetSession != null
    val cropRect = remember(metrics, autoCropBorders) {
        metrics?.let { m ->
            if (autoCropBorders) m.effectiveCropRect() else BorderCropRect(0, 0, m.widthPx, m.heightPx)
        }?.takeIf { it.isValid }
    }
    val wide = cropRect != null && isWidePageDimensions(cropRect.width, cropRect.height) &&
        (profile.splitWidePages || profile.rotation != WideRotation.OFF)
    val halves = when {
        !wide -> emptyList()
        !profile.splitWidePages -> listOf(SplitHalf.FULL)
        profile.reverseSplit -> listOf(SplitHalf.RIGHT, SplitHalf.LEFT)
        else -> listOf(SplitHalf.LEFT, SplitHalf.RIGHT)
    }
    var wideImages by remember(pageKey, targetSession, halves, cropRect, targetWidthPx, autoCropBorders) {
        mutableStateOf<List<ImageBitmap?>?>(null)
    }
    var retry by remember(pageKey) { mutableIntStateOf(0) }
    val spans = remember(cropRect, targetWidthPx, wide) {
        if (wide) return@remember emptyList()
        cropRect?.let { c ->
            WebtoonTileMath.tileSpans(c.top, c.width, c.height, targetWidthPx)
        }.orEmpty()
    }
    val initialAspect = cropRect?.let { c ->
        if (c.height > 0) c.width.toFloat() / c.height.toFloat() else DEFAULT_PAGE_ASPECT
    } ?: metrics?.let { m ->
        if (m.heightPx > 0 && m.widthPx > 0) m.widthPx.toFloat() / m.heightPx.toFloat() else DEFAULT_PAGE_ASPECT
    } ?: DEFAULT_PAGE_ASPECT
    val tileAspects = remember(cropRect, spans) {
        if (cropRect != null && spans.isNotEmpty()) {
            spans.map { span ->
                cropRect.width.toFloat() / span.srcHeightPx.coerceAtLeast(1).toFloat()
            }
        } else {
            emptyList()
        }
    }
    val latestOnVisibleKeysChanged by rememberUpdatedState(onVisibleKeysChanged)

    // Seed synchronously from the in-memory tile cache so warm pages/slices
    // draw on frame 1 with zero blank dark flash when scrolling back into view
    // or switching layouts/gaps.
    val initialVisual = remember(
        pageIndex,
        targetSession,
        cropRect,
        spans,
        targetWidthPx,
        autoCropBorders,
        tileAspects,
        initialAspect,
    ) {
        if (tileAspects.isNotEmpty() && cropRect != null && targetSession != null) {
            val warmTiles = spans.map { span ->
                comicController.peekWebtoonTile(
                    pageIndex = pageIndex,
                    span = span,
                    cropLeftPx = cropRect.left,
                    cropWidthPx = cropRect.width,
                    targetWidthPx = targetWidthPx,
                    cropApplied = autoCropBorders,
                    targetSession = targetSession,
                )
            }
            WebtoonPageVisual(
                tileAspects = tileAspects,
                tileBitmaps = warmTiles,
                loading = warmTiles.none { it != null },
            )
        } else {
            val warmFull = if (targetSession != null && metrics != null) {
                comicController.peekPageBitmap(
                    pageIndex = pageIndex,
                    targetWidthPx = targetWidthPx,
                    metrics = metrics,
                    targetSession = targetSession,
                )
            } else {
                null
            }
            WebtoonPageVisual(
                fullBitmap = warmFull,
                fullAspect = fallbackAspect(warmFull, initialAspect),
                loading = warmFull == null,
            )
        }
    }
    // Remember across layout/crop updates on the same (pageIndex, session) so
    // an incoming border-crop update never flashes already-rendered panels black
    // while cropped tiles decode.
    var visual by remember(pageIndex, targetSession) {
        mutableStateOf(initialVisual)
    }
    var pageWidthPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(pageIndex, autoCropBorders, metrics?.cropLeft, sessionReady) {
        if (sessionReady && autoCropBorders && metrics != null && metrics.cropLeft == null) {
            onRequestBorderCrop()
        }
    }

    LaunchedEffect(
        pageIndex,
        pageKey,
        targetSession,
        cropRect,
        spans,
        targetWidthPx,
        autoCropBorders,
        initialAspect,
        metricsProbeComplete,
        halves,
        retry,
    ) {
        val hadRenderedContent = visual.fullBitmap != null || visual.tileBitmaps.any { it != null }
        val newHasWarmContent = initialVisual.fullBitmap != null || initialVisual.tileBitmaps.any { it != null }
        if (!hadRenderedContent || newHasWarmContent) {
            visual = initialVisual
        }
        val activeSession = targetSession ?: return@LaunchedEffect

        if (wide && metrics != null) {
            latestOnVisibleKeysChanged(pageKey, comicController.pageKeys(activeSession, pageIndex, metrics, targetWidthPx, halves))
            wideImages = halves.map { half ->
                runCatchingRethrowingCancellation {
                    comicController.loadPageBitmap(pageIndex, targetWidthPx, half, metrics, activeSession)
                }.getOrNull()
            }
            return@LaunchedEffect
        }
        if (cropRect == null || spans.isEmpty()) {
            // While page metrics have not arrived yet, stay in loading state
            // rather than flashing a broken-image icon; once probing finishes,
            // an omitted unreadable header transitions to PhotoOff.
            if (metrics == null) {
                latestOnVisibleKeysChanged(pageKey, emptySet())
                visual = WebtoonPageVisual(
                    fullAspect = initialAspect,
                    loading = !metricsProbeComplete,
                    failed = metricsProbeComplete,
                )
                return@LaunchedEffect
            }
            latestOnVisibleKeysChanged(pageKey, emptySet())
            val full = initialVisual.fullBitmap ?: runCatchingRethrowingCancellation {
                comicController.loadPageBitmap(
                    pageIndex = pageIndex,
                    targetWidthPx = targetWidthPx,
                    metrics = metrics,
                    targetSession = activeSession,
                )
            }.getOrNull()
            visual = WebtoonPageVisual(
                fullBitmap = full,
                fullAspect = fallbackAspect(full, initialAspect),
                loading = false,
                failed = full == null,
            )
            return@LaunchedEffect
        }

        // Collect BOTH the immediately visible window (decoded first) and the
        // expanded lookahead margin (1.5 viewports ahead/behind). Never gate on scroll
        // stop so cached and fast-decoded tiles appear immediately while scrolling.
        snapshotFlow {
            val info = listState.layoutInfo
            val pageItem = info.visibleItemsInfo.firstOrNull { it.key == pageKey }
            val effectiveWidth = if (pageWidthPx > 0) pageWidthPx else targetWidthPx
            if (pageItem == null || effectiveWidth <= 0) {
                IntRange.EMPTY to IntRange.EMPTY
            } else {
                val localTop = (info.viewportStartOffset - pageItem.offset).coerceAtLeast(0)
                val localBottom = (info.viewportEndOffset - pageItem.offset).coerceAtMost(pageItem.size)
                if (localBottom <= localTop) {
                    IntRange.EMPTY to IntRange.EMPTY
                } else {
                    val viewportH = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(0)
                    val marginPx = maxOf(WEBTOON_MIN_PREFETCH_MARGIN_PX, viewportH * 3 / 2)
                    val visible = visibleWebtoonTileRange(tileAspects, effectiveWidth, localTop, localBottom, 0)
                    val expanded = visibleWebtoonTileRange(tileAspects, effectiveWidth, localTop, localBottom, marginPx)
                    visible to expanded
                }
            }
        }
            .distinctUntilChanged()
            .collectLatest { (visibleRange, expandedRange) ->
                val layoutMatches = visual.tileAspects == tileAspects
                if (!layoutMatches && visual.fullBitmap == null && visual.tileAspects.isNotEmpty() && visual.tileBitmaps.none { it != null }) {
                    visual = initialVisual
                }
                if (visual.tileAspects.isEmpty() && !layoutMatches && visual.fullBitmap != null && visual.failed.not()) {
                    // Sticky fallback after a failed tile decode when layout keys didn't change.
                    latestOnVisibleKeysChanged(pageKey, emptySet())
                    return@collectLatest
                }
                val protected = HashSet<ComicTileKey>()
                for (index in visibleRange) {
                    comicController.webtoonTileKey(
                        pageIndex = pageIndex,
                        span = spans[index],
                        cropLeftPx = cropRect.left,
                        cropWidthPx = cropRect.width,
                        targetWidthPx = targetWidthPx,
                        cropApplied = autoCropBorders,
                        targetSession = activeSession,
                    )?.let(protected::add)
                }
                latestOnVisibleKeysChanged(pageKey, protected)

                if (expandedRange.isEmpty()) {
                    if (layoutMatches && visual.tileBitmaps.any { it != null }) {
                        visual = visual.copy(tileBitmaps = List(spans.size) { null })
                    }
                    return@collectLatest
                }

                // Retain tiles from the current layout when matching, and seed any
                // already-warm tiles from the shared LRU cache synchronously.
                val current = visual
                val bitmaps = MutableList(spans.size) { index ->
                    if (index !in expandedRange) {
                        null
                    } else {
                        (if (layoutMatches) current.tileBitmaps.getOrNull(index) else null)
                            ?: comicController.peekWebtoonTile(
                                pageIndex = pageIndex,
                                span = spans[index],
                                cropLeftPx = cropRect.left,
                                cropWidthPx = cropRect.width,
                                targetWidthPx = targetWidthPx,
                                cropApplied = autoCropBorders,
                                targetSession = activeSession,
                            )
                    }
                }
                if (layoutMatches && bitmaps != current.tileBitmaps) {
                    visual = current.copy(tileBitmaps = bitmaps.toList(), loading = bitmaps.none { it != null })
                }

                // Prioritize slices intersecting the viewport before margin lookahead.
                val decodeOrder = buildList(expandedRange.last - expandedRange.first + 1) {
                    for (i in visibleRange) if (i in expandedRange) add(i)
                    for (i in expandedRange) if (i !in visibleRange) add(i)
                }
                var failed = false
                for (index in decodeOrder) {
                    coroutineContext.ensureActive()
                    if (bitmaps[index] != null) continue
                    val tile = runCatchingRethrowingCancellation {
                        comicController.loadWebtoonTile(
                            pageIndex = pageIndex,
                            span = spans[index],
                            cropLeftPx = cropRect.left,
                            cropWidthPx = cropRect.width,
                            targetWidthPx = targetWidthPx,
                            cropApplied = autoCropBorders,
                            targetSession = activeSession,
                        )
                    }.getOrNull()
                    if (tile == null) {
                        failed = true
                        break
                    }
                    bitmaps[index] = tile
                    // Atomically swap onto the new tile layout once the first new tile lands
                    // so auto-crop updates never flash blank dark.
                    visual = WebtoonPageVisual(
                        tileAspects = tileAspects,
                        tileBitmaps = bitmaps.toList(),
                        loading = false,
                    )
                }
                if (failed) {
                    latestOnVisibleKeysChanged(pageKey, emptySet())
                    val fallback = runCatchingRethrowingCancellation {
                        comicController.loadPageBitmap(
                            pageIndex = pageIndex,
                            targetWidthPx = targetWidthPx,
                            metrics = metrics,
                            targetSession = activeSession,
                        )
                    }.getOrNull()
                    visual = WebtoonPageVisual(
                        fullBitmap = fallback,
                        fullAspect = fallbackAspect(fallback, initialAspect),
                        loading = false,
                        failed = fallback == null,
                    )
                } else if (!layoutMatches || visual.loading) {
                    visual = WebtoonPageVisual(
                        tileAspects = tileAspects,
                        tileBitmaps = bitmaps.toList(),
                        loading = false,
                    )
                }
            }
    }

    if (wide && cropRect != null) {
        WideStripPage(profile, cropRect, halves, wideImages, colorFilter) { retry++ }
        return
    }
    val full = visual.fullBitmap
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { size -> pageWidthPx = size.width.coerceAtLeast(1) },
        contentAlignment = Alignment.Center,
    ) {
        when {
            visual.tileAspects.isNotEmpty() -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    visual.tileAspects.forEachIndexed { index, aspect ->
                        val tile = visual.tileBitmaps.getOrNull(index)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspect.coerceAtLeast(0.05f)),
                        ) {
                            if (tile != null) {
                                Image(
                                    bitmap = tile,
                                    filterQuality = if (profile.options.highQuality) androidx.compose.ui.graphics.FilterQuality.High else androidx.compose.ui.graphics.FilterQuality.Low,
                                    contentDescription = null,
                                    contentScale = ContentScale.FillBounds,
                                    colorFilter = colorFilter,
                                    modifier = Modifier.fillMaxSize().comicTint(profile.options),
                                )
                            }
                        }
                    }
                }
                if (visual.loading && visual.tileBitmaps.none { it != null }) {
                    LoadingIndicator(
                        modifier = Modifier.size(36.dp),
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
            }
            full != null -> Image(
                bitmap = full,
                filterQuality = if (profile.options.highQuality) androidx.compose.ui.graphics.FilterQuality.High else androidx.compose.ui.graphics.FilterQuality.Low,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = colorFilter,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(visual.fullAspect.coerceAtLeast(0.05f))
                    .comicTint(profile.options),
            )
            visual.failed -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(visual.fullAspect.coerceAtLeast(0.05f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Tabler.Outline.PhotoOff,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(48.dp).clickable { retry++ },
                )
            }
            else -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(visual.fullAspect.coerceAtLeast(0.05f)),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator(
                    modifier = Modifier.size(36.dp),
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
    }
}

private fun fallbackAspect(bitmap: ImageBitmap?, fallback: Float): Float =
    bitmap?.let { b ->
        if (b.height > 0 && b.width > 0) b.width.toFloat() / b.height.toFloat() else fallback
    } ?: fallback

/** Keep one lazy item per source page so splitting never changes progress or chapter offsets. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WideStripPage(
    profile: EffectiveComicProfile,
    bounds: BorderCropRect,
    halves: List<SplitHalf>,
    images: List<ImageBitmap?>?,
    filter: ColorFilter?,
    retry: () -> Unit,
) {
    val rotation = if (profile.splitWidePages) WideRotation.OFF else profile.rotation
    val aspect = if (rotation == WideRotation.OFF) bounds.width.toFloat() / halves.size / bounds.height
        else bounds.height.toFloat() / bounds.width
    Column(Modifier.fillMaxWidth()) {
        halves.indices.forEach { index ->
            Box(Modifier.fillMaxWidth().aspectRatio(aspect), contentAlignment = Alignment.Center) {
                val image = images?.get(index)
                when {
                    image != null -> Canvas(Modifier.fillMaxSize().comicTint(profile.options)) {
                        drawComicPage(image, rotation, filter, highQuality = profile.options.highQuality)
                    }
                    images == null -> LoadingIndicator()
                    else -> Icon(Tabler.Outline.PhotoOff, null, Modifier.size(48.dp).clickable(onClick = retry))
                }
            }
        }
    }
}

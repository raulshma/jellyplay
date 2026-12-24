package com.raulshma.jellyplay.feature.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.time.Clock

private const val WEBTOON_MIN_SCALE = 0.5f
private const val WEBTOON_MAX_SCALE = 4f
private const val WEBTOON_DOUBLE_TAP_SCALE = 2f
private const val DEFAULT_PAGE_ASPECT = 0.6667f
private const val WEBTOON_FLING_DEBOUNCE_MS = 220L
private const val WEBTOON_PREFETCH_IDLE_MS = 160L
private const val WEBTOON_ZOOM_SETTLE_MS = 300L
private const val WEBTOON_COLUMN_MAX_WIDTH_DP = 840
private const val WEBTOON_ACTIVITY_THROTTLE_MS = 10_000L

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
internal fun webtoonColumnWidthFraction(sidePaddingPct: Int): Float {
    val clamped = sidePaddingPct.coerceIn(
        ReaderStore.MIN_WEBTOON_SIDE_PADDING_PCT,
        ReaderStore.MAX_WEBTOON_SIDE_PADDING_PCT,
    )
    return (1f - 2f * clamped / 100f).coerceIn(0.3f, 1f)
}

/** Neighbor pages to warm when [page] rests: lead next first, then previous, then one further. */
internal fun webtoonNeighborPages(page: Int, pageCount: Int): List<Int> {
    if (pageCount <= 0) return emptyList()
    return listOf(page + 1, page - 1, page + 2).filter { it in 0 until pageCount && it != page }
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
    comicSequence: ChapterSequence,
    comicPreloadState: ChapterPreloadState,
    onAdvanceChapter: (BookSource) -> Unit,
    sheets: ReaderSheetStack,
    onUserActivity: () -> Unit = {},
) {
    val maxPage = (content.pageCount - 1).coerceAtLeast(0)
    val previousLink = comicSequence.previous
    val nextLink = comicSequence.next
    val headerCount = if (previousLink != null) 1 else 0

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (content.currentPage.coerceIn(0, maxPage) + headerCount),
    )
    val scope = rememberCoroutineScope()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val session by comicController.session.collectAsStateWithLifecycle()
    val sessionReady = session != null
    val bookmarked = remember(bookmarks, state) { viewModel.hasBookmarkAtCurrentPosition() }

    val isTv = LocalTvMode.current
    AutoHideControlsEffect(
        state.showControls,
        prefs.controlsAutoHideTimeoutMs(isTv),
        sheets.open,
        onTimeout = viewModel::toggleControls,
    )

    val currentPage by remember(headerCount, content.pageCount) {
        derivedStateOf {
            (listState.firstVisibleItemIndex - headerCount).coerceIn(0, maxPage)
        }
    }

    LaunchedEffect(listState, content.pageCount, comicController) {
        snapshotFlow { currentPage }
            .distinctUntilChanged()
            .collect { page ->
                viewModel.onPageChanged(page)
                comicController.onPageChanged(page, content.pageCount)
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

    val surfaceWidthHolder = remember { mutableIntStateOf(1080) }
    val columnFraction = webtoonColumnWidthFraction(comicProfile.webtoonSidePaddingPct)
    val targetWidthPx = (surfaceWidthHolder.intValue * columnFraction).toInt().coerceAtLeast(320)

    LaunchedEffect(listState, targetWidthPx, sessionReady, content.pageCount) {
        if (!sessionReady || content.pageCount <= 0) return@LaunchedEffect
        snapshotFlow { currentPage to listState.isScrollInProgress }
            .collectLatest { (page, scrolling) ->
                if (!scrolling) {
                    delay(WEBTOON_PREFETCH_IDLE_MS)
                    comicController.prefetchNeighbors(
                        currentPage = page,
                        neighborPages = webtoonNeighborPages(page, content.pageCount),
                        targetWidthPx = targetWidthPx,
                        webtoon = true,
                    )
                }
            }
    }

    var doubleTapZoomToken by remember { mutableStateOf(0) }
    LaunchedEffect(currentPage) { doubleTapZoomToken = 0 }

    val colorFilter = remember(
        comicProfile.colorFilterPreset,
        comicProfile.colorFilterWarmth,
        comicProfile.colorFilterContrast,
    ) {
        ReaderColorFilterPolicy.colorMatrix(
            comicProfile.colorFilterPreset,
            comicProfile.colorFilterWarmth,
            comicProfile.colorFilterContrast,
        )?.let(ColorFilter::colorMatrix)
    }
    val backgroundColor = readerBackgroundColor(comicProfile.background, MaterialTheme.colorScheme.background)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .onSizeChanged { surfaceWidthHolder.intValue = it.width.coerceAtLeast(1) }
            .readerInput(
                direction = comicProfile.direction,
                onForward = {
                    latestOnUserActivity()
                    scope.launch {
                        listState.animateScrollToItem(((currentPage + 1).coerceAtMost(maxPage)) + headerCount)
                    }
                },
                onBackward = {
                    latestOnUserActivity()
                    scope.launch {
                        listState.animateScrollToItem(((currentPage - 1).coerceAtLeast(0)) + headerCount)
                    }
                },
                onBack = onBack,
                onToggleControls = {
                    latestOnUserActivity()
                    sheets.showSettings = false
                    viewModel.toggleControls()
                },
                volumeKeyPaging = comicProfile.volumeKeyPaging,
                onDoubleTap = {
                    latestOnUserActivity()
                    doubleTapZoomToken++
                },
                preset = comicProfile.tapZonePreset,
                invertTapZones = comicProfile.invertTapZones,
                isTv = isTv,
            ),
    ) {
        WebtoonZoomContainer(
            doubleTapZoomToken = doubleTapZoomToken,
            disableZoomOut = comicProfile.webtoonDisableZoomOut,
            modifier = Modifier.fillMaxSize(),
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
                    WebtoonColumnFrame(
                        sidePaddingPct = comicProfile.webtoonSidePaddingPct,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        WebtoonPageItem(
                            pageIndex = pageIndex,
                            metrics = comicMetrics[pageIndex],
                            autoCropBorders = comicProfile.autoCropBorders,
                            targetWidthPx = targetWidthPx,
                            colorFilter = colorFilter,
                            sessionReady = sessionReady,
                            listState = listState,
                            comicController = comicController,
                            onRequestBorderCrop = { comicController.requestBorderCrops(listOf(pageIndex)) },
                        )
                    }
                }

                if (comicProfile.showChapterTransition && nextLink != null) {
                    val transitionNext = nextLink
                    item(key = "webtoon_chapter_transition", contentType = "webtoon_transition") {
                        ChapterTransitionCard(
                            finishedTitle = comicSequence.current?.title ?: state.title,
                            nextTitle = transitionNext.title,
                            onContinue = {
                                comicController.onChapterTransitionConfirmed()
                                onAdvanceChapter(transitionNext.source)
                            },
                            modifier = Modifier.padding(16.dp),
                            nextChapterLabel = transitionNext.chapterLabel,
                            preloadState = comicPreloadState,
                        )
                    }
                }
            }
        }

        BrightnessDimOverlay(comicProfile.brightnessPct)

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
                modifier = Modifier.fillMaxWidth(webtoonColumnWidthFraction(sidePaddingPct)),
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
            fadeTweenSpec(readerMotionScheme, LoopMotionTokens.BOOK_DOUBLE_TAP_ZOOM_MILLIS, FastOutSlowInEasing),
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
                .graphicsLayer {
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
    pageIndex: Int,
    metrics: LocalPageMetrics?,
    autoCropBorders: Boolean,
    targetWidthPx: Int,
    colorFilter: ColorFilter?,
    sessionReady: Boolean,
    listState: LazyListState,
    comicController: ComicReaderController,
    onRequestBorderCrop: () -> Unit,
) {
    val cropRect = remember(metrics, autoCropBorders) {
        metrics?.let { m ->
            if (autoCropBorders) m.effectiveCropRect() else BorderCropRect(0, 0, m.widthPx, m.heightPx)
        }?.takeIf { it.isValid }
    }
    val spans = remember(cropRect, targetWidthPx) {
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
    val initialVisual = remember(tileAspects, initialAspect) {
        if (tileAspects.isNotEmpty()) {
            WebtoonPageVisual(
                tileAspects = tileAspects,
                tileBitmaps = List(tileAspects.size) { null },
                loading = true,
            )
        } else {
            WebtoonPageVisual(fullAspect = initialAspect, loading = true)
        }
    }
    var visual by remember(
        pageIndex,
        cropRect,
        spans,
        targetWidthPx,
        autoCropBorders,
        initialAspect,
        tileAspects,
    ) {
        mutableStateOf(initialVisual)
    }
    var pageWidthPx by remember { mutableIntStateOf(0) }
    val pageKey = "webtoon_page_$pageIndex"

    LaunchedEffect(pageIndex, autoCropBorders, metrics?.cropLeft, sessionReady) {
        if (sessionReady && autoCropBorders && metrics != null && metrics.cropLeft == null) {
            onRequestBorderCrop()
        }
    }

    LaunchedEffect(
        pageIndex,
        cropRect,
        spans,
        targetWidthPx,
        autoCropBorders,
        sessionReady,
        initialAspect,
    ) {
        // Reset the whole visual (never copy from a stale value) whenever the
        // tile layout changes: a stale value can lack tileAspects, leaving
        // decoded tiles unrendered.
        visual = initialVisual
        if (!sessionReady) return@LaunchedEffect

        if (cropRect == null || spans.isEmpty()) {
            if (listState.isScrollInProgress) {
                withTimeoutOrNull(WEBTOON_FLING_DEBOUNCE_MS) {
                    snapshotFlow { listState.isScrollInProgress }.first { scrolling -> !scrolling }
                }
            }
            val full = runCatchingRethrowingCancellation {
                comicController.loadPageBitmap(pageIndex = pageIndex, targetWidthPx = targetWidthPx)
            }.getOrNull()
            visual = WebtoonPageVisual(
                fullBitmap = full,
                fullAspect = fallbackAspect(full, initialAspect),
                loading = false,
                failed = full == null,
            )
            return@LaunchedEffect
        }

        snapshotFlow {
            val info = listState.layoutInfo
            val pageItem = info.visibleItemsInfo.firstOrNull { it.key == pageKey }
            if (pageItem == null || pageWidthPx <= 0) {
                IntRange.EMPTY
            } else {
                val localTop = (info.viewportStartOffset - pageItem.offset).coerceAtLeast(0)
                val localBottom = (info.viewportEndOffset - pageItem.offset).coerceAtMost(pageItem.size)
                if (localBottom <= localTop) {
                    IntRange.EMPTY
                } else {
                    val marginPx = maxOf(256, (info.viewportEndOffset - info.viewportStartOffset) / 2)
                    visibleWebtoonTileRange(tileAspects, pageWidthPx, localTop, localBottom, marginPx)
                }
            }
        }
            .distinctUntilChanged()
            .collectLatest { range ->
                // Fallback replaced the tile layout; keep it sticky until the
                // layout keys change.
                if (visual.tileAspects.isEmpty()) return@collectLatest
                if (listState.isScrollInProgress) {
                    withTimeoutOrNull(WEBTOON_FLING_DEBOUNCE_MS) {
                        snapshotFlow { listState.isScrollInProgress }.first { scrolling -> !scrolling }
                    }
                }
                if (range.isEmpty()) {
                    val current = visual
                    if (current.tileBitmaps.any { it != null }) {
                        visual = current.copy(tileBitmaps = List(spans.size) { null })
                    }
                    return@collectLatest
                }
                val current = visual
                // Retain only the visible slices plus margin and release the rest
                // before decoding newly visible ones.
                val retained = List(spans.size) { index ->
                    if (index in range) current.tileBitmaps.getOrNull(index) else null
                }
                if (retained != current.tileBitmaps) {
                    visual = current.copy(tileBitmaps = retained)
                }
                val bitmaps = retained.toMutableList()
                var failed = false
                for (index in range) {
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
                        )
                    }.getOrNull()
                    if (tile == null) {
                        failed = true
                        break
                    }
                    bitmaps[index] = tile
                    visual = visual.copy(tileBitmaps = bitmaps.toList())
                }
                if (failed) {
                    val fallback = runCatchingRethrowingCancellation {
                        comicController.loadPageBitmap(pageIndex = pageIndex, targetWidthPx = targetWidthPx)
                    }.getOrNull()
                    visual = WebtoonPageVisual(
                        fullBitmap = fallback,
                        fullAspect = fallbackAspect(fallback, initialAspect),
                        loading = false,
                        failed = fallback == null,
                    )
                } else if (visual.loading) {
                    visual = visual.copy(loading = false)
                }
            }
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
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    colorFilter = colorFilter,
                                    modifier = Modifier.fillMaxSize(),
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
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(visual.fullAspect.coerceAtLeast(0.05f)),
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
                    modifier = Modifier.size(36.dp),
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

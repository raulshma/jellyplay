package com.raulshma.jellyplay.feature.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.PhotoOff
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens
import com.raulshma.jellyplay.core.designsystem.theme.fadeTweenSpec
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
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
private const val WEBTOON_PROMOTE_SETTLE_MS = 90L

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

/** Non-UI holder for the last issued border-crop scan batch. */
private class CropRequestGate {
    var last: List<Int> = emptyList()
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

/** One on-screen webtoon page's measured window and tile geometry. */
internal data class WebtoonPageWindow(
    val pageIndex: Int,
    val targetSession: ComicRenderSession,
    val metrics: LocalPageMetrics?,
    val cropRect: BorderCropRect,
    val spans: List<TileSpan>,
    val tileAspects: List<Float>,
    val isCurrentChapter: Boolean,
    val visibleRange: IntRange,
    val expandedRange: IntRange,
    val halves: List<SplitHalf> = emptyList(),
)

/** Exact cache key for this window's slice at [index], or null when bounds are invalid. */
internal fun WebtoonPageWindow.tileKeyAt(
    index: Int,
    controller: ComicReaderController,
    targetWidthPx: Int,
    cropApplied: Boolean,
): ComicTileKey? = controller.webtoonTileKey(
    pageIndex = pageIndex,
    span = spans[index],
    cropLeftPx = cropRect.left,
    cropWidthPx = cropRect.width,
    targetWidthPx = targetWidthPx,
    cropApplied = cropApplied,
    targetSession = targetSession,
)

/** Page index encoded in a current-chapter strip item key (`webtoon_page_<index>`), else null. */
internal fun webtoonPageIndexFromKey(key: Any?): Int? =
    (key as? String)
        ?.takeIf { it.startsWith("webtoon_page_") }
        ?.substringAfterLast('_')
        ?.toIntOrNull()

/**
 * Current strip page from visible item keys. Key-based (not index arithmetic) so
 * the previous-chapter banner inserting/removing at the head can never shift the
 * reported page mid-scroll; [fallbackPage] (index math) applies pre-measure only.
 */
internal fun webtoonCurrentPage(
    visibleKeys: List<Any?>,
    fallbackPage: Int,
    maxPage: Int,
): Int {
    val fromKeys = visibleKeys.firstOrNull { webtoonPageIndexFromKey(it) != null }
        ?.let { webtoonPageIndexFromKey(it) }
    return (fromKeys ?: fallbackPage).coerceIn(0, maxPage.coerceAtLeast(0))
}

/** Visible current-chapter page indexes parsed from item keys, in layout order. */
internal fun webtoonVisiblePages(visibleKeys: List<Any?>): List<Int> =
    visibleKeys.mapNotNull { webtoonPageIndexFromKey(it) }

/** Item key for a current-chapter strip page. */
internal fun webtoonPageKey(pageIndex: Int): String = "webtoon_page_$pageIndex"

/** Item key for an inline next-chapter strip page. */
internal fun webtoonNextPageKey(bookKey: String, pageIndex: Int): String =
    "webtoon_next_page_${bookKey}_$pageIndex"

/** Page index encoded in an inline next-chapter item key, else null. */
internal fun webtoonNextPageIndexFromKey(key: Any?): Int? =
    (key as? String)
        ?.takeIf { it.startsWith("webtoon_next_page_") }
        ?.substringAfterLast('_')
        ?.toIntOrNull()

/** One visible strip item's placement, for pure promotion-trigger folds. */
internal data class WebtoonItemPlacement(val key: String, val offsetPx: Int, val sizePx: Int)

/**
 * Seamless-promotion trigger: the first inline next-chapter page that owns the
 * top of the viewport (its top is at/above the viewport start and it extends
 * into the viewport). A page merely peeking in at the bottom does not trigger —
 * promotion then lands exactly where the user already is, with no forward yank.
 */
internal fun seamlessNextTriggerPosition(
    visible: List<WebtoonItemPlacement>,
    viewportStartOffset: Int,
): WebtoonScrollContinuity? {
    val topNext = visible.firstOrNull { item ->
        webtoonNextPageIndexFromKey(item.key) != null &&
            item.offsetPx <= viewportStartOffset &&
            item.offsetPx + item.sizePx > viewportStartOffset
    } ?: return null
    val pageIndex = webtoonNextPageIndexFromKey(topNext.key) ?: return null
    return WebtoonScrollContinuity(pageIndex, (viewportStartOffset - topNext.offsetPx).coerceAtLeast(0))
}

private fun LazyListState.nextTriggerPosition(): WebtoonScrollContinuity? {
    val info = layoutInfo
    return seamlessNextTriggerPosition(
        visible = info.visibleItemsInfo.map { WebtoonItemPlacement(it.key.toString(), it.offset, it.size) },
        viewportStartOffset = info.viewportStartOffset,
    )
}

/** Decode order for the hoisted host: every visible slice first, then lookahead slices in scroll order. */
internal fun webtoonDecodeOrder(
    windows: List<WebtoonPageWindow>,
): List<Pair<WebtoonPageWindow, Int>> = buildList {
    for (window in windows) {
        for (index in window.visibleRange) add(window to index)
    }
    for (window in windows) {
        for (index in window.expandedRange) {
            if (index !in window.visibleRange) add(window to index)
        }
    }
}

/**
 * Vertical comic/manhwa strip (ADR-0027 Phase 3, CBZ/CBR only). Container-level
 * pinch/double-tap zoom sits AROUND the [LazyColumn] (never on chrome or the
 * transition card); single-finger vertical drags pass through unimpeded while
 * horizontal drags pan only when zoomed past 1×. Page heights reserve from
 * [LocalPageMetrics] (cropped when `autoCropBorders` is on) so tile decode never
 * shifts layout mid-scroll.
 *
 * ONE host-level observer drives tile requests,
 * viewport protection and border-crop scans (no per-item effects in the
 * scrolling container). Tile decodes live on the screen-lifetime controller
 * scope with in-flight dedup, so fast flings never cancel decodes or blank the
 * viewport; items are pure views over the shared cache. Seamless chapter
 * promotion carries the exact `(page, offset)` viewport position forward.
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
    onSeamlessAdvance: (BookSource, SeamlessHandoff) -> Unit,
    isRetained: Boolean = false,
) {
    val maxPage = (content.pageCount - 1).coerceAtLeast(0)
    val previousLink = comicSequence.previous
    val nextLink = comicSequence.next
    val headerCount = if (previousLink != null) 1 else 0
    val liveNext = nextChapter?.takeIf { nextLink != null && it.link.source.bookKey == nextLink.source.bookKey }
    // Honor showChapterTransition: when OFF, liveNext streams directly below the
    // last page with no interstitial card; when ON, show the card between chapters.
    val showTransitionCard = comicProfile.showChapterTransition && nextLink != null

    val continuity = comicController.scrollContinuity
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = continuity?.pageIndex?.coerceIn(0, maxPage)?.plus(headerCount)
            ?: (content.currentPage.coerceIn(0, maxPage) + headerCount),
        initialFirstVisibleItemScrollOffset = continuity?.scrollOffsetPx?.coerceAtLeast(0) ?: 0,
    )
    val scope = rememberCoroutineScope()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val session by comicController.session.collectAsStateWithLifecycle()
    val sessionReady = session != null
    val bookmarked = remember(bookmarks, state) { viewModel.hasBookmarkAtCurrentPosition() }

    // Per-page tile-ready version bumps; reading a single key in WebtoonPageItem
    // invalidates only that page rather than recomposing the whole strip.
    val tileVersionByPage = remember(comicController) { mutableStateMapOf<String, Int>() }
    val latestSession by rememberUpdatedState(session)
    val latestLiveNext by rememberUpdatedState(liveNext)
    val latestPageCount by rememberUpdatedState(content.pageCount)
    LaunchedEffect(comicController) {
        comicController.tileReadyEvents.collect { key ->
            val currentBookKey = latestSession?.bookKey
            val currentPageKey = if (currentBookKey != null && key.bookKey == currentBookKey && key.pageIndex < latestPageCount) {
                webtoonPageKey(key.pageIndex)
            } else {
                null
            }
            val next = latestLiveNext
            val nextPageKey = if (next != null && key.bookKey == next.session.bookKey && key.pageIndex < next.session.pageCount) {
                webtoonNextPageKey(next.link.source.bookKey, key.pageIndex)
            } else {
                null
            }
            listOfNotNull(currentPageKey, nextPageKey).forEach { pageKey ->
                tileVersionByPage[pageKey] = (tileVersionByPage[pageKey] ?: 0) + 1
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
            webtoonCurrentPage(
                visibleKeys = listState.layoutInfo.visibleItemsInfo.map { it.key },
                fallbackPage = listState.firstVisibleItemIndex - headerCount,
                maxPage = maxPage,
            )
        }
    }

    LaunchedEffect(listState, headerCount, content.pageCount, comicController, nextLink?.source, comicProfile.preloadNextChapter) {
        snapshotFlow { currentPage }
            .distinctUntilChanged()
            .collect { page ->
                // Retained (lag-frame) rendering must not report its pages into
                // the incoming chapter's shared ViewModel/controller.
                if (!isRetained) {
                    viewModel.onPageChanged(page)
                    comicController.onPageChanged(page, content.pageCount)
                }
            }
    }

    // Taps, automatic motion and the first-visible-item observer may reach the same
    // boundary in one frame. Transfer the warm session only once per destination.
    val latestOnSeamlessAdvance by rememberUpdatedState(onSeamlessAdvance)
    var autoAdvancedKey by remember(content.bookKey) { mutableStateOf<String?>(null) }
    val advanceToChapter: (ChapterLink, WebtoonScrollContinuity?) -> Unit = remember(comicController) {
        advance@{ link, scroll ->
            if (autoAdvancedKey == link.source.bookKey) return@advance
            autoAdvancedKey = link.source.bookKey
            comicController.onChapterTransitionConfirmed()
            val preloaded = comicController.takePreloadedNextChapter(link.source)
            latestOnSeamlessAdvance(
                link.source,
                SeamlessHandoff(
                    targetBookKey = link.source.bookKey,
                    preloaded = preloaded,
                    continuity = scroll,
                ),
            )
        }
    }

    // Seamless continuation: the moment a page of the live preloaded
    // next chapter owns the top of the viewport, promote it with the exact page
    // and pixel offset so the new chapter's LazyColumn opens at the same spot.
    LaunchedEffect(listState, liveNext, content.bookKey) {
        val next = liveNext ?: return@LaunchedEffect
        var pendingJob: Job? = null
        snapshotFlow { listState.nextTriggerPosition() }
            .distinctUntilChanged()
            .collect { position ->
                if (position != null && autoAdvancedKey != next.link.source.bookKey) {
                    // Debounce until scroll settles, then recompute at fire time:
                    // momentum during the retained-chapter load lag must not
                    // strand the landing offset behind the user's finger.
                    if (sheets.autoTurning) {
                        advanceToChapter(next.link, position)
                        return@collect
                    }
                    pendingJob?.cancel()
                    pendingJob = launch {
                        while (autoAdvancedKey != next.link.source.bookKey) {
                            delay(WEBTOON_PROMOTE_SETTLE_MS)
                            if (listState.isScrollInProgress) continue
                            val latest = listState.nextTriggerPosition() ?: break
                            advanceToChapter(next.link, latest)
                        }
                    }
                }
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

    var promotionPending by remember(comicController) {
        mutableStateOf(comicController.scrollContinuity != null)
    }
    LaunchedEffect(listState, content.currentPage, headerCount, content.pageCount) {
        // A seamlessly promoted chapter opens at its carried (page, offset), not
        // at the VM's jumpPage=0 baseline; wait for the VM page to catch up before
        // allowing the resume-alignment effect to move the list.
        if (promotionPending) {
            if (content.currentPage == currentPage) {
                promotionPending = false
            } else {
                // Re-anchor while awaiting catch-up: the previous-chapter banner
                // inserting at the head shifts item indexes, and LazyList index
                // anchoring alone does not guarantee the landing spot survives.
                val continuity = comicController.scrollContinuity
                if (continuity != null) {
                    val expectedIndex = continuity.pageIndex.coerceIn(0, maxPage) + headerCount
                    if (listState.firstVisibleItemIndex != expectedIndex) {
                        listState.scrollToItem(
                            expectedIndex,
                            continuity.scrollOffsetPx.coerceAtLeast(0),
                        )
                    }
                }
                return@LaunchedEffect
            }
        }
        val targetPage = content.currentPage.coerceIn(0, maxPage)
        // Key-based visible window: index arithmetic goes stale for a frame while
        // the previous-chapter banner inserts at the head (sequence resolves async).
        val visiblePages = webtoonVisiblePages(listState.layoutInfo.visibleItemsInfo.map { it.key })
        val firstVisiblePage = visiblePages.firstOrNull()
            ?: (listState.firstVisibleItemIndex - headerCount).coerceIn(0, maxPage)
        val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            ?: listState.firstVisibleItemIndex
        val lastVisiblePage = visiblePages.lastOrNull()
            ?: (lastVisibleIndex - headerCount).coerceIn(0, maxPage)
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
            if (forward && nextLink != null) advanceToChapter(nextLink, listState.nextTriggerPosition())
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
    if (!isRetained) ComicAutoTurn(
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
        val cappedSurfaceWidthPx = min(surfaceWidthPx, with(LocalDensity.current) { WEBTOON_COLUMN_MAX_WIDTH_DP.dp.roundToPx() })
        val targetWidthPx = (cappedSurfaceWidthPx * columnFraction).toInt().coerceAtLeast(320)

        LaunchedEffect(targetWidthPx, comicController) {
            comicController.setPreloadTargetWidth(targetWidthPx)
        }

        // Prefetch neighbor pages continuously as currentPage advances (short coalesce,
        // never gated on scroll stop so rapid scrolling stays ahead of the viewport).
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

        val cropRequestGate = remember(comicController) { CropRequestGate() }
        // Tile geometry depends only on (cropRect, targetWidthPx), never on
        // scroll position — cache it across the per-frame window rebuilds.
        val windowGeometryCache = remember(comicController) {
            mutableMapOf<Pair<BorderCropRect, Int>, Pair<List<TileSpan>, List<Float>>>()
        }
        // Hoisted host observation: one collector computes the visible + lookahead slice window
        // across ALL on-screen pages, submits visible slices ahead of margin
        // slices to the screen-lifetime loader, and protects visible tiles from
        // memory-trim eviction. Never cancels in-flight decodes on scroll.
        LaunchedEffect(
            listState,
            comicController,
            session,
            liveNext,
            comicMetrics,
            comicProfile.autoCropBorders,
            comicProfile.splitWidePages,
            comicProfile.reverseSplit,
            comicProfile.rotation,
            targetWidthPx,
            content.pageCount,
        ) {
            snapshotFlow {
                val info = listState.layoutInfo
                val viewportH = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(0)
                val marginPx = maxOf(WEBTOON_MIN_PREFETCH_MARGIN_PX, viewportH * 3 / 2)
                val windows = buildList<WebtoonPageWindow> {
                    for (item in info.visibleItemsInfo) {
                        if (item.contentType != "webtoon_page") continue
                        val nextPageIndex = webtoonNextPageIndexFromKey(item.key)
                        val pageIndex = nextPageIndex ?: webtoonPageIndexFromKey(item.key) ?: continue
                        val isNext = nextPageIndex != null
                        val targetSession = if (isNext) liveNext?.session else session
                        val metrics = if (isNext) liveNext?.metrics?.get(pageIndex) else comicMetrics[pageIndex]
                        if (targetSession == null) continue
                        val cropRect = cropRectFor(metrics, comicProfile.autoCropBorders) ?: continue
                        val halves = comicProfile.stripHalves(cropRect)
                        val (spans, tileAspects) = if (halves.isNotEmpty()) {
                            emptyList<TileSpan>() to emptyList<Float>()
                        } else windowGeometryCache.getOrPut(cropRect to targetWidthPx) {
                            val computedSpans = tileSpansFor(cropRect, targetWidthPx)
                            computedSpans to tileAspectsFor(cropRect, computedSpans)
                        }
                        val localTop = (info.viewportStartOffset - item.offset).coerceAtLeast(0)
                        val localBottom = (info.viewportEndOffset - item.offset).coerceAtMost(item.size)
                        if (localBottom <= localTop) continue
                        add(
                            WebtoonPageWindow(
                                pageIndex = pageIndex,
                                targetSession = targetSession,
                                metrics = metrics,
                                cropRect = cropRect,
                                spans = spans,
                                tileAspects = tileAspects,
                                isCurrentChapter = !isNext,
                                halves = halves,
                                visibleRange = visibleWebtoonTileRange(tileAspects, targetWidthPx, localTop, localBottom, 0),
                                expandedRange = visibleWebtoonTileRange(tileAspects, targetWidthPx, localTop, localBottom, marginPx),
                            ),
                        )
                    }
                }
                windows
            }
                .distinctUntilChanged()
                .collect { windows ->
                    val protected = HashSet<ComicTileKey>()
                    for (window in windows) {
                        if (window.halves.isNotEmpty() && window.metrics != null) {
                            protected += comicController.pageKeys(
                                window.targetSession, window.pageIndex, window.metrics, targetWidthPx, window.halves,
                            )
                        }
                        for (index in window.visibleRange) {
                            window.tileKeyAt(
                                index,
                                comicController,
                                targetWidthPx,
                                comicProfile.autoCropBorders,
                            )?.let(protected::add)
                        }
                    }
                    comicController.setProtectedTileKeys(protected)

                    val cropRequest = windows.asSequence()
                        .filter { it.isCurrentChapter && comicProfile.autoCropBorders && it.metrics?.cropLeft == null }
                        .map { it.pageIndex }
                        .distinct()
                        .toList()
                    if (cropRequest.isEmpty()) {
                        // Scans settled (crops landed or pages left the window):
                        // re-arm so a failed scan retries on window re-entry.
                        cropRequestGate.last = emptyList()
                    } else if (cropRequest != cropRequestGate.last) {
                        cropRequestGate.last = cropRequest
                        comicController.requestBorderCrops(cropRequest)
                    }

                    for ((window, index) in webtoonDecodeOrder(windows)) {
                        val span = window.spans[index]
                        val warm = comicController.peekWebtoonTile(
                            pageIndex = window.pageIndex,
                            span = span,
                            cropLeftPx = window.cropRect.left,
                            cropWidthPx = window.cropRect.width,
                            targetWidthPx = targetWidthPx,
                            cropApplied = comicProfile.autoCropBorders,
                            targetSession = window.targetSession,
                        )
                        if (warm == null) {
                            comicController.submitWebtoonTile(
                                pageIndex = window.pageIndex,
                                span = span,
                                cropLeftPx = window.cropRect.left,
                                cropWidthPx = window.cropRect.width,
                                targetWidthPx = targetWidthPx,
                                cropApplied = comicProfile.autoCropBorders,
                                targetSession = window.targetSession,
                                priority = if (index in window.visibleRange) {
                                    ComicTileLoader.PRIORITY_VISIBLE
                                } else {
                                    ComicTileLoader.PRIORITY_MARGIN
                                },
                            )
                        }
                    }
                    // Pages without tile geometry (e.g. non-region formats) decode
                    // through the same deduped screen-lifetime fallback queue.
                    for (window in windows) {
                        if (window.spans.isNotEmpty() || window.metrics == null) continue
                        for (half in window.halves.ifEmpty { listOf(SplitHalf.FULL) }) {
                            comicController.submitPageBitmap(
                                pageIndex = window.pageIndex,
                                targetWidthPx = targetWidthPx,
                                metrics = window.metrics,
                                targetSession = window.targetSession,
                                priority = ComicTileLoader.PRIORITY_VISIBLE,
                                splitHalf = half,
                            )
                        }
                    }
                }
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
                    key = { page -> webtoonPageKey(page) },
                    contentType = { "webtoon_page" },
                ) { pageIndex ->
                    val pageKey = webtoonPageKey(pageIndex)
                    WebtoonColumnFrame(
                        widthPct = options.stripWidth,
                        sidePaddingPct = comicProfile.webtoonSidePaddingPct,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        WebtoonPageItem(
                            profile = comicProfile,
                            pageIndex = pageIndex,
                            targetSession = session,
                            metrics = comicMetrics[pageIndex],
                            metricsProbeComplete = metricsProbeComplete,
                            autoCropBorders = comicProfile.autoCropBorders,
                            targetWidthPx = targetWidthPx,
                            colorFilter = colorFilter,
                            comicController = comicController,
                            tileVersion = tileVersionByPage[pageKey] ?: 0,
                        )
                    }
                }

                if (showTransitionCard) {
                    val transitionNext = checkNotNull(nextLink)
                    item(key = "webtoon_chapter_transition", contentType = "webtoon_transition") {
                        ChapterTransitionCard(
                            finishedTitle = comicSequence.current?.title ?: state.title,
                            nextTitle = transitionNext.title,
                            onContinue = { advanceToChapter(transitionNext, WebtoonScrollContinuity(0, 0)) },
                            modifier = Modifier.padding(16.dp),
                            nextChapterLabel = transitionNext.chapterLabel,
                            preloadState = comicPreloadState,
                        )
                    }
                }

                if (liveNext != null) {
                    items(
                        count = liveNext.session.pageCount,
                        key = { page -> webtoonNextPageKey(liveNext.link.source.bookKey, page) },
                        contentType = { "webtoon_page" },
                    ) { pageIndex ->
                        val nextPageKey = webtoonNextPageKey(liveNext.link.source.bookKey, pageIndex)
                        WebtoonColumnFrame(
                            widthPct = options.stripWidth,
                            sidePaddingPct = comicProfile.webtoonSidePaddingPct,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            WebtoonPageItem(
                                profile = comicProfile,
                                pageIndex = pageIndex,
                                targetSession = liveNext.session,
                                metrics = liveNext.metrics[pageIndex],
                                metricsProbeComplete = comicPreloadState == ChapterPreloadState.READY,
                                autoCropBorders = comicProfile.autoCropBorders,
                                targetWidthPx = targetWidthPx,
                                colorFilter = colorFilter,
                                comicController = comicController,
                                tileVersion = tileVersionByPage[nextPageKey] ?: 0,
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
                            androidx.compose.material3.TextButton(onClick = { advanceToChapter(nextLink, listState.nextTriggerPosition()) }) {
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

private fun cropRectFor(metrics: LocalPageMetrics?, autoCropBorders: Boolean): BorderCropRect? =
    metrics?.let { m ->
        if (autoCropBorders) m.effectiveCropRect() else BorderCropRect(0, 0, m.widthPx, m.heightPx)
    }?.takeIf { it.isValid }

internal fun EffectiveComicProfile.stripHalves(bounds: BorderCropRect): List<SplitHalf> = when {
    !isWidePageDimensions(bounds.width, bounds.height) -> emptyList()
    splitWidePages && reverseSplit -> listOf(SplitHalf.RIGHT, SplitHalf.LEFT)
    splitWidePages -> listOf(SplitHalf.LEFT, SplitHalf.RIGHT)
    rotation != WideRotation.OFF -> listOf(SplitHalf.FULL)
    else -> emptyList()
}

private fun tileSpansFor(cropRect: BorderCropRect, targetWidthPx: Int): List<TileSpan> =
    WebtoonTileMath.tileSpans(cropRect.top, cropRect.width, cropRect.height, targetWidthPx)

private fun tileAspectsFor(cropRect: BorderCropRect, spans: List<TileSpan>): List<Float> =
    if (spans.isNotEmpty()) {
        spans.map { span -> cropRect.width.toFloat() / span.srcHeightPx.coerceAtLeast(1).toFloat() }
    } else {
        emptyList()
    }

/**
 * Pure view over the shared tile cache: every tile-ready bump re-peeks the
 * page's slices synchronously, so warm pages draw on the first frame with no
 * blank dark flash while fast scrolling or crossing chapter boundaries.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WebtoonPageItem(
    profile: EffectiveComicProfile,
    pageIndex: Int,
    targetSession: ComicRenderSession?,
    metrics: LocalPageMetrics?,
    metricsProbeComplete: Boolean,
    autoCropBorders: Boolean,
    targetWidthPx: Int,
    colorFilter: ColorFilter?,
    comicController: ComicReaderController,
    tileVersion: Int,
) {
    val cropRect = cropRectFor(metrics, autoCropBorders)
    val halves = cropRect?.let(profile::stripHalves).orEmpty()
    if (halves.isNotEmpty() && cropRect != null) {
        val images = remember(pageIndex, targetSession, cropRect, halves, targetWidthPx, autoCropBorders, tileVersion) {
            halves.map { half ->
                targetSession?.let { comicController.peekPageBitmap(pageIndex, targetWidthPx, half, metrics, it) }
            }
        }
        WideStripPage(profile, cropRect, halves, images, colorFilter)
        return
    }
    val spans = remember(cropRect, targetWidthPx) {
        cropRect?.let { tileSpansFor(it, targetWidthPx) }.orEmpty()
    }
    val tileAspects = remember(cropRect, spans) {
        cropRect?.let { tileAspectsFor(it, spans) }.orEmpty()
    }
    val initialAspect = cropRect?.let { c ->
        if (c.height > 0) c.width.toFloat() / c.height.toFloat() else DEFAULT_PAGE_ASPECT
    } ?: metrics?.let { m ->
        if (m.heightPx > 0 && m.widthPx > 0) m.widthPx.toFloat() / m.heightPx.toFloat() else DEFAULT_PAGE_ASPECT
    } ?: DEFAULT_PAGE_ASPECT

    val visual = remember(
        pageIndex,
        targetSession,
        cropRect,
        spans,
        targetWidthPx,
        autoCropBorders,
        tileAspects,
        initialAspect,
        tileVersion,
    ) {
        if (tileAspects.isNotEmpty() && cropRect != null && targetSession != null) {
            val tiles = spans.map { span ->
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
                tileBitmaps = tiles,
                loading = tiles.none { it != null },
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
                failed = metrics == null && metricsProbeComplete,
            )
        }
    }

    val full = visual.fullBitmap
    Box(
        modifier = Modifier.fillMaxWidth(),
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
                    modifier = Modifier.size(48.dp),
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
    images: List<ImageBitmap?>,
    filter: ColorFilter?,
) {
    val rotation = if (profile.splitWidePages) WideRotation.OFF else profile.rotation
    val aspect = if (rotation == WideRotation.OFF) bounds.width.toFloat() / halves.size / bounds.height
        else bounds.height.toFloat() / bounds.width
    Column(Modifier.fillMaxWidth()) {
        halves.indices.forEach { index ->
            Box(Modifier.fillMaxWidth().aspectRatio(aspect), contentAlignment = Alignment.Center) {
                val image = images[index]
                when {
                    image != null -> Canvas(Modifier.fillMaxSize().comicTint(profile.options)) {
                        drawComicPage(image, rotation, filter, highQuality = profile.options.highQuality)
                    }
                    else -> LoadingIndicator()
                }
            }
        }
    }
}

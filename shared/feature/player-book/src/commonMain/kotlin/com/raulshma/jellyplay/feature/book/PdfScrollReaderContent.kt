package com.raulshma.jellyplay.feature.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.PhotoOff
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Clock
import org.koin.mp.KoinPlatform

private const val PDF_DEFAULT_ASPECT = 0.6667f
private const val PDF_SCROLL_GAP_DP = 4
private const val PDF_FLING_DEBOUNCE_MS = 220L
private const val PDF_CROP_SCAN_BATCH = 8

/**
 * Maps a cached [LocalPageMetrics] crop rect (expressed in its reference
 * `widthPx × heightPx` space) into [bitmapWidth] × [bitmapHeight] pixel bounds,
 * or `null` when crop should not be drawn (toggle off, unscanned, full frame,
 * or degenerate bounds).
 */
internal fun pdfCropInBitmap(
    metrics: LocalPageMetrics,
    autoCropBorders: Boolean,
    bitmapWidth: Int,
    bitmapHeight: Int,
): BorderCropRect? {
    if (!autoCropBorders || metrics.widthPx <= 0 || metrics.heightPx <= 0 ||
        bitmapWidth <= 0 || bitmapHeight <= 0
    ) {
        return null
    }
    val ref = metrics.effectiveCropRect()
    if (!ref.isValid || ref.isFullFrame(metrics.widthPx, metrics.heightPx)) return null
    val l = (ref.left.toLong() * bitmapWidth / metrics.widthPx).toInt().coerceIn(0, bitmapWidth - 1)
    val t = (ref.top.toLong() * bitmapHeight / metrics.heightPx).toInt().coerceIn(0, bitmapHeight - 1)
    val r = (ref.right.toLong() * bitmapWidth / metrics.widthPx).toInt().coerceIn(l + 1, bitmapWidth)
    val b = (ref.bottom.toLong() * bitmapHeight / metrics.heightPx).toInt().coerceIn(t + 1, bitmapHeight)
    return if (r > l && b > t) BorderCropRect(l, t, r, b) else null
}

/**
 * Draws [bitmap] either fit-to-bounds (when [crop] is null) or showing only
 * [crop] fit-centered inside `modifier`'s bounds — pure GPU transform, no
 * bitmap copy, [colorFilter] applied to the page pixels only.
 */
@Composable
internal fun PdfBitmapImage(
    bitmap: ImageBitmap,
    crop: BorderCropRect?,
    colorFilter: ColorFilter?,
    modifier: Modifier = Modifier,
) {
    if (crop == null || !crop.isValid) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = colorFilter,
            modifier = modifier,
        )
        return
    }
    Box(modifier = modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.None,
            colorFilter = colorFilter,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = minOf(
                        size.width / crop.width.coerceAtLeast(1).toFloat(),
                        size.height / crop.height.coerceAtLeast(1).toFloat(),
                    )
                    scaleX = scale
                    scaleY = scale
                    translationX = -scale * ((crop.left + crop.width / 2f) - bitmap.width / 2f)
                    translationY = -scale * ((crop.top + crop.height / 2f) - bitmap.height / 2f)
                },
        )
    }
}

/**
 * Pure probe ordering for PDF border-crop scanning: unscanned pages only,
 * nearest to [anchorPage] first (ties broken by ascending page index).
 */
internal fun pdfBorderCropScanOrder(
    pageCount: Int,
    anchorPage: Int,
    scanned: Set<Int>,
): List<Int> {
    if (pageCount <= 0) return emptyList()
    val anchor = anchorPage.coerceIn(0, pageCount - 1)
    return (0 until pageCount)
        .filter { it !in scanned }
        .sortedWith(compareBy({ abs(it - anchor) }, { it }))
}

/**
 * Hoisted PDF border-crop scanner: ONE effect per open PDF (never per card),
 * loads cached `local_page_metrics_cache` rows first, then probes remaining
 * pages in small batches near the visible page first at
 * [BorderCropScanner.DEFAULT_PROBE_MAX_EDGE] with `useCache = false` (probes
 * never enter or evict display-width `pageCache` entries), runs
 * [BorderCropScanner] off `Dispatchers.Default` and persists batches through
 * [LocalPageMetricsRepository.putAll] (storing full-frame rects for unbordered
 * pages so `null` crop always means "unscanned").
 */
@Composable
internal fun rememberPdfBorderCrops(
    viewModel: BookReaderViewModel,
    content: ReadyContent.Paged,
    enabled: Boolean,
): Map<Int, LocalPageMetrics> {
    val koin = remember { runCatching { KoinPlatform.getKoin() }.getOrNull() }
    val repo = remember(koin) { koin?.getOrNull<LocalPageMetricsRepository>() }
    var metricsByPage by remember(content.bookKey, content.sourceFingerprint) {
        mutableStateOf<Map<Int, LocalPageMetrics>>(emptyMap())
    }

    LaunchedEffect(viewModel, content.bookKey, content.sourceFingerprint, content.pageCount, enabled, repo) {
        if (!enabled || content.bookKey.isBlank() || content.pageCount <= 0) return@LaunchedEffect
        val fingerprint = content.sourceFingerprint
        val cached = repo?.let { r ->
            withContext(Dispatchers.IO) {
                runCatchingRethrowingCancellation { r.getForBook(content.bookKey, fingerprint) }.getOrNull()
            }
        }.orEmpty()
        val scanned = cached
            .filter { it.cropLeft != null && it.widthPx > 0 && it.heightPx > 0 }
            .associateBy { it.pageIndex }
            .toMutableMap()
        metricsByPage = scanned.toMap()

        val orderedPages = pdfBorderCropScanOrder(content.pageCount, content.currentPage, scanned.keys)
        for (batchPages in orderedPages.chunked(PDF_CROP_SCAN_BATCH)) {
            yield()
            val batchRows = ArrayList<LocalPageMetrics>(batchPages.size)
            for (pageIndex in batchPages) {
                currentCoroutineContext().ensureActive()
                val probe = runCatchingRethrowingCancellation {
                    viewModel.requestPage(
                        pageIndex = pageIndex,
                        widthPx = BorderCropScanner.DEFAULT_PROBE_MAX_EDGE,
                        useCache = false,
                    )
                }.getOrNull() ?: continue
                val row = withContext(Dispatchers.Default) {
                    runCatchingRethrowingCancellation {
                        buildPdfPageMetricsRow(content.bookKey, fingerprint, pageIndex, probe)
                    }.getOrNull()
                } ?: continue
                batchRows.add(row)
            }
            if (batchRows.isNotEmpty()) {
                if (repo != null) {
                    withContext(Dispatchers.IO) {
                        runCatchingRethrowingCancellation { repo.putAll(batchRows) }
                    }
                }
                metricsByPage = metricsByPage + batchRows.associateBy { it.pageIndex }
            }
        }
    }
    return metricsByPage
}

private fun buildPdfPageMetricsRow(
    bookKey: String,
    fingerprint: String,
    pageIndex: Int,
    probe: ImageBitmap,
): LocalPageMetrics? {
    val pm = probe.toPixelMap()
    val w = pm.width
    val h = pm.height
    if (w <= 0 || h <= 0) return null
    val argb = if (pm.bufferOffset == 0 && pm.buffer.size >= w * h) {
        pm.buffer
    } else {
        IntArray(w * h) { i -> pm[i % w, i / w].toArgb() }
    }
    val detected = BorderCropScanner.detect(argb, w, h, w, h)
    return LocalPageMetrics(
        bookKey = bookKey,
        fingerprint = fingerprint,
        pageIndex = pageIndex,
        widthPx = w,
        heightPx = h,
        cropLeft = detected?.left ?: 0,
        cropTop = detected?.top ?: 0,
        cropRight = detected?.right ?: w,
        cropBottom = detected?.bottom ?: h,
        updatedAtMs = Clock.System.now().toEpochMilliseconds(),
    )
}

/**
 * Continuous vertical PDF strip (`reader_pdf_scroll_mode`): `LazyColumn`
 * wrapped in the shared [WebtoonZoomContainer] (zero duplicated gesture math)
 * with exact-aspect placeholders from [ReadyContent.Paged.pageAspects], zoom
 * settle re-raster capped at [MAX_PAGE_RASTER_SCALE], GPU color filter and
 * cached margin crop. Never auto-marks PDFs read — `viewModel.onPageChanged`
 * only advances position/progress.
 */
@Composable
internal fun PdfScrollReaderContent(
    state: BookReaderUiState.Ready,
    content: ReadyContent.Paged,
    direction: ReadingDirection,
    viewModel: BookReaderViewModel,
    onBack: () -> Unit,
    onUserActivity: () -> Unit = {},
) {
    val maxPage = (content.pageCount - 1).coerceAtLeast(0)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = content.currentPage.coerceIn(0, maxPage),
    )
    val scope = rememberCoroutineScope()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val pdfOutline by viewModel.pdfOutline.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val layout by viewModel.readingLayout.collectAsStateWithLifecycle()
    val sheets = remember { ReaderSheetStack() }
    val bookmarked = remember(bookmarks, state) { viewModel.hasBookmarkAtCurrentPosition() }

    val isTv = LocalTvMode.current
    AutoHideControlsEffect(
        state.showControls,
        prefs.controlsAutoHideTimeoutMs(isTv),
        sheets.open,
        onTimeout = viewModel::toggleControls,
    )

    val currentPage by remember(maxPage) {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, maxPage) }
    }
    val lastSettledPage = remember { mutableIntStateOf(currentPage) }

    val jumpToPage: (Int) -> Unit = remember(scope, listState, maxPage) {
        { page ->
            val target = page.coerceIn(0, maxPage)
            lastSettledPage.intValue = target
            scope.launch { listState.animateScrollToItem(target) }
        }
    }
    val reportAndJump: (Int) -> Unit = remember(viewModel, jumpToPage) {
        { page ->
            viewModel.onPageChanged(page)
            jumpToPage(page)
        }
    }

    LaunchedEffect(listState, content.pageCount) {
        snapshotFlow { currentPage }
            .distinctUntilChanged()
            .collect { page ->
                lastSettledPage.intValue = page
                viewModel.onPageChanged(page)
            }
    }

    LaunchedEffect(listState, content.currentPage, jumpToPage) {
        val target = content.currentPage.coerceIn(0, maxPage)
        if (!listState.isScrollInProgress && target != lastSettledPage.intValue) {
            lastSettledPage.intValue = target
            listState.scrollToItem(target)
        }
    }

    val latestOnUserActivity by rememberUpdatedState(onUserActivity)
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (!scrolling) {
                    delay(PDF_FLING_DEBOUNCE_MS)
                    latestOnUserActivity()
                }
            }
    }

    var surfaceWidthPx by remember { mutableIntStateOf(1080) }
    var surfaceHeightPx by remember { mutableIntStateOf(1920) }
    var settledScale by remember { mutableFloatStateOf(1f) }
    var doubleTapZoomToken by remember { mutableIntStateOf(0) }

    val colorFilter = remember(
        prefs.global.colorFilterPreset,
        prefs.global.colorFilterWarmth,
        prefs.global.colorFilterContrast,
    ) {
        ReaderColorFilterPolicy.colorMatrix(
            prefs.global.colorFilterPreset,
            prefs.global.colorFilterWarmth,
            prefs.global.colorFilterContrast,
        )?.let(ColorFilter::colorMatrix)
    }
    val backgroundColor = readerBackgroundColor(prefs.global.readerBackground, MaterialTheme.colorScheme.background)
    val autoCropBorders = prefs.global.autoCropBorders
    val pageMetrics = rememberPdfBorderCrops(
        viewModel = viewModel,
        content = content,
        enabled = autoCropBorders && content.format == BookFormat.PDF,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .onSizeChanged {
                surfaceWidthPx = it.width.coerceAtLeast(1)
                surfaceHeightPx = it.height.coerceAtLeast(1)
            }
            .readerInput(
                direction = direction,
                onForward = { reportAndJump(currentPage + 1) },
                onBackward = { reportAndJump(currentPage - 1) },
                onBack = onBack,
                onToggleControls = {
                    sheets.showSettings = false
                    viewModel.toggleControls()
                },
                volumeKeyPaging = prefs.global.volumeKeyPaging,
                onDoubleTap = { doubleTapZoomToken++ },
            ),
    ) {
        WebtoonZoomContainer(
            doubleTapZoomToken = doubleTapZoomToken,
            disableZoomOut = true,
            onScaleSettled = { scale -> settledScale = scale },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(PDF_SCROLL_GAP_DP.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    count = content.pageCount,
                    key = { page -> "pdf_scroll_page_$page" },
                    contentType = { "pdf_scroll_page" },
                ) { pageIndex ->
                    PdfScrollPageItem(
                        pageIndex = pageIndex,
                        baseAspect = content.pageAspects[pageIndex] ?: PDF_DEFAULT_ASPECT,
                        metrics = pageMetrics[pageIndex],
                        autoCropBorders = autoCropBorders,
                        targetWidthPx = surfaceWidthPx,
                        targetHeightPx = surfaceHeightPx,
                        settledScale = settledScale,
                        colorFilter = colorFilter,
                        listState = listState,
                        viewModel = viewModel,
                    )
                }
            }
        }

        BrightnessDimOverlay(prefs.global.brightnessPct)

        if (prefs.global.tocRailVisible) {
            val pdfTicks = remember(pdfOutline) { pdfTocTicks(pdfOutline) }
            val pdfTickIndex = remember(pdfTicks, currentPage) {
                pdfCurrentTickIndex(pdfTicks, currentPage)
            }
            ReaderTocRail(
                ticks = pdfTicks,
                currentIndex = pdfTickIndex,
                onJump = { tick ->
                    val page = tick.page ?: return@ReaderTocRail
                    reportAndJump(page)
                },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 4.dp),
            )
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
            PagedBottomBar(
                currentPage = currentPage,
                pageCount = content.pageCount,
                brightnessPct = prefs.global.brightnessPct,
                onBrightnessChange = viewModel.preferences::setBrightnessPct,
                tocVisible = true,
                onOpenToc = { sheets.showToc = true },
                onSeekPage = { page -> reportAndJump(page) },
            )
        }

        if (sheets.showSettings) {
            PagedSettingsSheet(
                direction = direction,
                layout = layout,
                tocAvailable = true,
                fitMode = ReaderFitMode.FIT_WIDTH,
                prefs = prefs,
                preferences = viewModel.preferences,
                onSetDirection = viewModel::setReadingDirection,
                onSetLayout = viewModel::setReadingLayout,
                onSetFitMode = {},
                onBehaviorChange = viewModel.preferences::applyBehavior,
                onOpenToc = { sheets.showSettings = false; sheets.showToc = true },
                onDismissRequest = { sheets.showSettings = false },
            )
        }
        if (sheets.showToc) {
            PdfOutlineSheet(
                nodes = pdfOutline,
                onJump = { page ->
                    sheets.showToc = false
                    reportAndJump(page)
                },
                onDismissRequest = { sheets.showToc = false },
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PdfScrollPageItem(
    pageIndex: Int,
    baseAspect: Float,
    metrics: LocalPageMetrics?,
    autoCropBorders: Boolean,
    targetWidthPx: Int,
    targetHeightPx: Int,
    settledScale: Float,
    colorFilter: ColorFilter?,
    listState: LazyListState,
    viewModel: BookReaderViewModel,
) {
    var bitmap by remember(pageIndex) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(pageIndex) { mutableStateOf(false) }

    LaunchedEffect(pageIndex, targetWidthPx, targetHeightPx, settledScale) {
        if (listState.isScrollInProgress) {
            withTimeoutOrNull(PDF_FLING_DEBOUNCE_MS) {
                snapshotFlow { listState.isScrollInProgress }.first { scrolling -> !scrolling }
            }
        }
        val fresh = viewModel.requestPage(
            pageIndex = pageIndex,
            widthPx = targetWidthPx,
            heightPx = targetHeightPx,
            fitMode = ReaderFitMode.FIT_WIDTH,
            zoom = settledScale.coerceIn(1f, MAX_PAGE_RASTER_SCALE),
        )
        if (fresh != null) {
            bitmap = fresh
            failed = false
        } else if (bitmap == null) {
            failed = true
        }
    }

    val aspect = remember(baseAspect, metrics, autoCropBorders) {
        val m = metrics
        if (autoCropBorders && m != null) {
            val rect = m.effectiveCropRect()
            if (rect.isValid && rect.height > 0) rect.width.toFloat() / rect.height.toFloat() else baseAspect
        } else {
            baseAspect
        }
    }

    WebtoonColumnFrame(sidePaddingPct = 0, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect.coerceAtLeast(0.05f)),
            contentAlignment = Alignment.Center,
        ) {
            val current = bitmap
            val crop = remember(current, metrics, autoCropBorders) {
                if (current == null) null else pdfCropInBitmap(metrics ?: return@remember null, autoCropBorders, current.width, current.height)
            }
            when {
                current != null -> PdfBitmapImage(
                    bitmap = current,
                    crop = crop,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize(),
                )
                failed -> Icon(
                    imageVector = Tabler.Outline.PhotoOff,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(36.dp),
                )
                else -> LoadingIndicator(
                    modifier = Modifier.size(36.dp),
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
    }
}

package com.raulshma.jellyplay.feature.book

import androidx.compose.animation.core.FastOutSlowInEasing

import com.raulshma.jellyplay.core.designsystem.theme.fadeTweenSpec

import com.raulshma.jellyplay.core.designsystem.theme.LoopMotionTokens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.PhotoOff
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.adaptive.rememberAdaptiveInfo
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The paged reader renderer (split from ReaderContent.kt alongside its
 * reflowable sibling so each renderer owns a file; the screen stays a thin
 * state router). The pager steps SLOTS over rasterized pages — one page in
 * SINGLE, a spread in DOUBLE — and keeps the NATIVE direction-aware tap zones
 * ([readerInput]); [ReflowableReaderContent] is the deliberate counterpart
 * (keyboard-only input + JS taps). Both share the chrome (ReaderChrome.kt)
 * and the sheets (one file per sheet — PagedSettingsSheet.kt, PdfOutlineSheet.kt,
 * BookmarksSheet.kt — plus ReaderSelection.kt).
 *
 * Scope note (honest test surface): this file is a presentation-only render
 * shell — state collection, the pager wiring and callback dispatch. Its
 * DECISIONS are pinned elsewhere (SpreadSlots, PagedPagerCoordinator,
 * PageZoomState, the reader input fold, the auto-hide timeout selection);
 * the compose tree itself has no UI-test lane in this module and is accepted
 * as presentation-only.
 */
@Composable
internal fun PagedReaderContent(
    state: BookReaderUiState.Ready,
    content: ReadyContent.Paged,
    direction: ReadingDirection,
    viewModel: BookReaderViewModel,
    onBack: () -> Unit,
    comicController: ComicReaderController? = null,
    comicProfile: EffectiveComicProfile? = null,
    comicMetrics: Map<Int, LocalPageMetrics> = emptyMap(),
    comicSequence: ChapterSequence = EMPTY_CHAPTER_SEQUENCE,
    comicPreloadState: ChapterPreloadState = ChapterPreloadState.IDLE,
    onAdvanceChapter: ((BookSource) -> Unit)? = null,
    comicSheets: ReaderSheetStack? = null,
    comicFitMode: ReaderFitMode? = null,
    onUserActivity: () -> Unit = {},
) {
    // Comic formats upgrade onto the comic pipeline when a controller is supplied;
    // PDF (and legacy callers without a controller) keep the legacy body verbatim.
    if (comicController != null && comicProfile != null && content.format.isComic) {
        ComicPagedReaderBody(
            state = state,
            content = content,
            viewModel = viewModel,
            onBack = onBack,
            comicController = comicController,
            comicProfile = comicProfile,
            comicMetrics = comicMetrics,
            comicSequence = comicSequence,
            comicPreloadState = comicPreloadState,
            onAdvanceChapter = onAdvanceChapter,
            externalSheets = comicSheets,
            externalFitMode = comicFitMode,
        )
        return
    }

    val scope = rememberCoroutineScope()
    var surfaceWidthPx by remember { mutableStateOf(1080) }
    var surfaceHeightPx by remember { mutableStateOf(1920) }
    // Fit mode is a per-SESSION view toggle (settings sheet state): never
    // persisted — reopening a book starts at FIT_WIDTH.
    var fitMode by remember { mutableStateOf(ReaderFitMode.FIT_WIDTH) }
    // Double-tap zoom events reach the CURRENT page's tile through this
    // token (the tap zones own taps; the tile owns the zoom state).
    var doubleTapZoomToken by remember { mutableStateOf(0) }
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val pdfOutline by viewModel.pdfOutline.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    // Same admission holder as the reflowable half (the settings sheet and the two
    // paged sheets are ever raised here); one `open` fold feeds the auto-hide
    // suppression in either body. It sits ABOVE the paged ↔ scroll branch on
    // purpose: a View mode change made from inside the settings sheet swaps the
    // PDF body, and the stack must outlive that swap or the sheet dismisses
    // itself under the finger that toggled it.
    val sheets = remember { ReaderSheetStack() }
    if (content.format == BookFormat.PDF && prefs.global.pdfScrollMode) {
        PdfScrollReaderContent(
            state = state,
            content = content,
            direction = direction,
            viewModel = viewModel,
            onBack = onBack,
            sheets = sheets,
            onUserActivity = onUserActivity,
        )
        return
    }
    val isPdf = content.format == BookFormat.PDF
    val autoCropBorders = isPdf && prefs.global.autoCropBorders
    val pdfPageMetrics = rememberPdfBorderCrops(viewModel = viewModel, content = content, enabled = autoCropBorders)
    val pdfColorFilter = remember(
        isPdf,
        prefs.global.colorFilterPreset,
        prefs.global.colorFilterWarmth,
        prefs.global.colorFilterContrast,
    ) {
        if (!isPdf) {
            null
        } else {
            ReaderColorFilterPolicy.colorMatrix(
                prefs.global.colorFilterPreset,
                prefs.global.colorFilterWarmth,
                prefs.global.colorFilterContrast,
            )?.let(ColorFilter::colorMatrix)
        }
    }
    val pdfBackgroundColor = readerBackgroundColor(prefs.global.readerBackground, MaterialTheme.colorScheme.background)
    // Per-book double-page (spread) mode — the pager steps slots, everything
    // else stays page-based (see SpreadSlots).
    val layout by viewModel.readingLayout.collectAsStateWithLifecycle()
    val brightnessPct = prefs.global.brightnessPct
    val volumeKeyPaging = prefs.global.volumeKeyPaging
    val animatedPageTurns = prefs.global.animatedPageTurns
    val tocRailVisible = prefs.global.tocRailVisible

    // Bookmarks load per item; the current page rides `state` — keying the
    // derived fill on both keeps the icon in step with either changing.
    val bookmarked = remember(bookmarks, state) { viewModel.hasBookmarkAtCurrentPosition() }

    // Page turn while zoomed: the token resets so the newly current tile
    // never consumes a stale double-tap (the outgoing zoomed tile drops its
    // zoom state with its composition — the pager disposes off-screen pages).
    LaunchedEffect(content.currentPage) { doubleTapZoomToken = 0 }

    // Auto-hide the chrome like player controls; suppress while a sheet
    // holds the screen (the settings sheet included — ReaderSheetStack owns
    // every sheet now). The timeout is the pref knob folded through the
    // shared TV doubling (the video player's pref-driven, TV-aware policy —
    // see ReaderPrefsSnapshot.controlsAutoHideTimeoutMs).
    val isTv = LocalTvMode.current
    AutoHideControlsEffect(
        state.showControls,
        prefs.controlsAutoHideTimeoutMs(isTv),
        sheets.open,
        onTimeout = viewModel::toggleControls,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isPdf) Modifier.background(pdfBackgroundColor) else Modifier)
            .onSizeChanged {
                surfaceWidthPx = it.width.coerceAtLeast(1)
                surfaceHeightPx = it.height.coerceAtLeast(1)
            }
            .readerInput(
                direction = direction,
                onForward = viewModel::nextPage,
                onBackward = viewModel::previousPage,
                onBack = onBack,
                // The sheet owner closes its settings sheet on a chrome
                // toggle — the fold toggleControls used to carry as VM state.
                onToggleControls = {
                    sheets.showSettings = false
                    viewModel.toggleControls()
                },
                volumeKeyPaging = volumeKeyPaging,
                onDoubleTap = { doubleTapZoomToken++ },
            ),
    ) {
        // The pager steps SLOTS (one page in SINGLE, a spread in DOUBLE); the
        // VM and every tick/bookmark stay page-based — the mapping happens only
        // at this boundary. Toggling the layout re-keys the state so the pager
        // re-anchors on the current page's slot.
        val slotCount = SpreadSlots.slotCount(content.pageCount, layout)
        val currentSlot = SpreadSlots.slotForPage(content.currentPage, content.pageCount, layout)
        val pagerState = key(layout) {
            rememberPagerState(initialPage = currentSlot) { slotCount }
        }
        // The page-turn protocol lives in the coordinator (PagedPagerCoordinator
        // owns the ordering contract KDoc): settle/swipe reporting installs once,
        // VM-driven paging rides turnTo's guard, rail/slider jumps ride jumpTo.
        val coordinator = rememberPagedPagerCoordinator(
            pagerState = pagerState,
            animated = { prefs.global.animatedPageTurns },
            // Settles report a SLOT; the VM learns the slot's lead page, then
            // the screen warms the neighbor slots' renders — the same
            // requestPage the tiles use, with the same raster parameters, so
            // the next page turn's tile composes from the cache instead of
            // starting its extract+decode cold (a tile that composed first
            // coalesces into the same render inside the VM). Sequential: the
            // PDF back-ends serialize behind their own render lock anyway,
            // and one queued render keeps the decode memory spike to a single
            // page. Runs on the screen scope so nothing outlives the reader;
            // the callback re-arms per recomposition through the
            // coordinator's rememberUpdatedState, so a fit/surface change is
            // visible at the next settle.
            onPageSettled = { slot ->
                viewModel.onPageChanged(SpreadSlots.firstPageOfSlot(slot, content.pageCount, layout))
                scope.launch {
                    val neighbors = buildList {
                        if (slot > 0) addAll(SpreadSlots.pagesOfSlot(slot - 1, content.pageCount, layout))
                        if (slot < slotCount - 1) addAll(SpreadSlots.pagesOfSlot(slot + 1, content.pageCount, layout))
                    }
                    for (page in neighbors) {
                        viewModel.requestPage(page, surfaceWidthPx, surfaceHeightPx, fitMode)
                    }
                }
            },
        )
        LaunchedEffect(coordinator) { coordinator.attach(this) }
        // VM-driven paging (keyboard, slider, tap zones, outline/bookmark
        // jumps): the uiState page is already the truth — the coordinator
        // animates or snaps the pager to it, skipping pages the pager holds
        // or already flies to (which makes the settle round trip idempotent).
        LaunchedEffect(coordinator, content.currentPage, animatedPageTurns, layout) {
            coordinator.turnTo(currentSlot)
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            reverseLayout = direction == ReadingDirection.RTL,
            key = { it },
            // Keep the neighbor slot composed so a page turn renders from the
            // warm cache instead of starting its IO extract+decode cold at
            // the settle (the onboarding pager's posture).
            beyondViewportPageCount = 1,
        ) { slot ->
            val pages = SpreadSlots.pagesOfSlot(slot, content.pageCount, layout)
            when {
                // Spread: two tiles side by side (the lead page on the left in
                // LTR, on the right in RTL — manga's page flow), each rastered
                // to half the surface width.
                pages.size == 2 -> {
                    val arranged = if (direction == ReadingDirection.RTL) pages.reversed() else pages
                    Row(modifier = Modifier.fillMaxSize()) {
                        arranged.forEach { page ->
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                PageTile(
                                    pageIndex = page,
                                    widthPx = surfaceWidthPx / 2,
                                    heightPx = surfaceHeightPx,
                                    fitMode = fitMode,
                                    doubleTapZoomToken = if (page == content.currentPage) doubleTapZoomToken else 0,
                                    viewModel = viewModel,
                                    colorFilter = pdfColorFilter,
                                    cropMetrics = if (isPdf) pdfPageMetrics[page] else null,
                                    autoCropBorders = autoCropBorders,
                                )
                            }
                        }
                    }
                }
                else -> pages.forEach { page ->
                    PageTile(
                        pageIndex = page,
                        widthPx = surfaceWidthPx,
                        heightPx = surfaceHeightPx,
                        fitMode = fitMode,
                        doubleTapZoomToken = if (page == content.currentPage) doubleTapZoomToken else 0,
                        viewModel = viewModel,
                        colorFilter = pdfColorFilter,
                        cropMetrics = if (isPdf) pdfPageMetrics[page] else null,
                        autoCropBorders = autoCropBorders,
                    )
                }
            }
        }

        // Above the pages, under the chrome — controls stay full-brightness.
        BrightnessDimOverlay(brightnessPct)

        // PDF's TOC tick rail: current-outline-neighborhood ticks on the
        // start edge (tap/drag to jump — see ReaderTocRail). Opt-in via the
        // reader controls; other paged formats have no TOC and render
        // nothing.
        if (content.format == BookFormat.PDF && tocRailVisible) {
            val pdfTicks = remember(pdfOutline) { pdfTocTicks(pdfOutline) }
            val pdfTickIndex = remember(pdfTicks, content.currentPage) {
                pdfCurrentTickIndex(pdfTicks, content.currentPage)
            }
            ReaderTocRail(
                ticks = pdfTicks,
                currentIndex = pdfTickIndex,
                onJump = { tick ->
                    val page = tick.page ?: return@ReaderTocRail
                    // Pager-first jump (the coordinator contract's jumpTo
                    // half): the VM learns through the settle collector.
                    scope.launch {
                        coordinator.jumpTo(SpreadSlots.slotForPage(page, content.pageCount, layout))
                    }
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
            // No annotations/sleep entries here: ReaderTopBar gates both on
            // ReadyContent.Reflowable (the single format gate).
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
                currentPage = content.currentPage,
                pageCount = content.pageCount,
                brightnessPct = brightnessPct,
                onBrightnessChange = viewModel.preferences::setBrightnessPct,
                tocVisible = content.format == BookFormat.PDF,
                onOpenToc = { sheets.showToc = true },
                onSeekPage = { page ->
                    // Pager-first jump (the coordinator contract's jumpTo
                    // half): the VM follows through the settle collector.
                    scope.launch {
                        coordinator.jumpTo(SpreadSlots.slotForPage(page, content.pageCount, layout))
                    }
                },
            )
        }

        if (sheets.showSettings) {
            PagedSettingsSheet(
                direction = direction,
                layout = layout,
                tocAvailable = content.format == BookFormat.PDF,
                fitMode = fitMode,
                prefs = prefs,
                preferences = viewModel.preferences,
                onSetDirection = viewModel::setReadingDirection,
                onSetLayout = viewModel::setReadingLayout,
                onSetFitMode = { fitMode = it },
                onBehaviorChange = viewModel.preferences::applyBehavior,
                onOpenToc = { sheets.showSettings = false; sheets.showToc = true },
                onDismissRequest = { sheets.showSettings = false },
            )
        }
        if (sheets.showToc && content.format == BookFormat.PDF) {
            PdfOutlineSheet(
                nodes = pdfOutline,
                onJump = { page ->
                    // VM-first jump (the coordinator contract's turnTo half):
                    // the uiState moves, the sync effect turns the pager.
                    sheets.showToc = false
                    viewModel.onPageChanged(page)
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

/**
 * One pager page. Base render is fit-aware ([ReaderFitMode] via
 * [BookReaderViewModel.requestPage]); interactive zoom is a graphicsLayer
 * transform driven by a custom transform gesture that CLAIMS the gesture
 * only for real zooms — a second finger, or any finger while zoomed — so a
 * single-finger swipe at 1× still reaches the pager and tap zones. Double-tap
 * (routed in from the content tap zones via [doubleTapZoomToken]) toggles
 * 1× ↔ 2.5× with a short animation.
 *
 * Zoom settle → re-raster: once the visual scale stops moving for
 * [ZOOM_SETTLE_MS], the page re-renders at surface width × scale (capped at
 * [MAX_PAGE_RASTER_SCALE]; above the cap the scaled bitmap is kept) and the
 * graphicsLayer scale resets to 1× carrying the sharper bitmap 1:1 — the
 * zoom never visually jumps. A page turn disposes the tile (the pager keeps
 * no off-screen pages), which snaps the next visit back to 1×.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PageTile(
    pageIndex: Int,
    widthPx: Int,
    heightPx: Int,
    fitMode: ReaderFitMode,
    doubleTapZoomToken: Int,
    viewModel: BookReaderViewModel,
    colorFilter: ColorFilter? = null,
    cropMetrics: LocalPageMetrics? = null,
    autoCropBorders: Boolean = false,
) {
    val bitmap = remember(pageIndex, widthPx, heightPx, fitMode) { mutableStateOf<ImageBitmap?>(null) }
    val failed = remember(pageIndex, widthPx, heightPx, fitMode) { mutableStateOf(false) }
    val zoomState = remember(pageIndex) { PageZoomState() }

    // Base raster; a fit/surface change re-renders and resets the zoom.
    LaunchedEffect(pageIndex, widthPx, heightPx, fitMode) {
        zoomState.reset()
        bitmap.value = viewModel.requestPage(pageIndex, widthPx, heightPx, fitMode)
        failed.value = bitmap.value == null
    }

    // Double-tap toggle: 1× ↔ 2.5×, animated; the settle effect below
    // re-rasters once the animation comes to rest. The scheme is captured
    // in composable scope (the effect lambda is not) so the settle
    // collapses under suppression via fadeTweenSpec.
    val readerMotionScheme = MaterialTheme.motionScheme
    LaunchedEffect(doubleTapZoomToken) {
        if (doubleTapZoomToken == 0) return@LaunchedEffect
        val target = if (zoomState.visual > 1.05f) 1f else DOUBLE_TAP_ZOOM_SCALE
        val animatable = Animatable(zoomState.visual)
        animatable.animateTo(target, fadeTweenSpec(readerMotionScheme, LoopMotionTokens.BOOK_DOUBLE_TAP_ZOOM_MILLIS, FastOutSlowInEasing)) {
            zoomState.setVisual(value)
        }
    }

    // Settle → re-raster: snapshotFlow re-emits on every visual-scale change
    // and collectLatest cancels the pending settle when a new value arrives —
    // the same restart-on-new-value semantics the scale-keyed relaunch had,
    // but the subscription is coroutine-side: composition never reads the
    // scale, so pinch frames no longer recompose this scope.
    LaunchedEffect(pageIndex, widthPx, heightPx, fitMode) {
        snapshotFlow { zoomState.visual }
            .collectLatest {
                delay(ZOOM_SETTLE_MS)
                // Pure decide-then-apply: the retarget rule (cap, 0.05 dead-band,
                // base-scale skip) lives in pageRasterTarget, pinned beside the state.
                val target = pageRasterTarget(zoomState.visual, zoomState.raster) ?: return@collectLatest
                val fresh = viewModel.requestPage(pageIndex, widthPx, heightPx, fitMode, target)
                if (fresh == null) return@collectLatest
                bitmap.value = fresh
                zoomState.raster = target
                zoomState.zoom = zoomState.visual / if (target > 1f) target else 1f
                zoomState.clampPan()
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { zoomState.tileSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var tracking = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) break
                        // Claim only real zooms (two fingers, or any
                        // finger while zoomed): a single finger at 1× stays
                        // FREE for the pager's swipe (no consume).
                        if (!tracking && shouldClaimZoomGesture(event.changes.size, zoomState.visual)) {
                            tracking = true
                        }
                        if (!tracking) continue
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        if (zoomChange != 1f || panChange != Offset.Zero) {
                            event.changes.forEach { it.consume() }
                            zoomState.setVisual(
                                (zoomState.visual * zoomChange).coerceIn(1f, MAX_VISUAL_ZOOM_SCALE),
                            )
                            zoomState.pan = Offset(
                                zoomState.pan.x + panChange.x,
                                zoomState.pan.y + panChange.y,
                            )
                            zoomState.clampPan()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val current = bitmap.value
        when {
            current != null -> {
                val crop = cropMetrics?.let {
                    pdfCropInBitmap(it, autoCropBorders, current.width, current.height)
                }
                val zoomModifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomState.zoom
                        scaleY = zoomState.zoom
                        translationX = zoomState.pan.x
                        translationY = zoomState.pan.y
                    }
                if (crop != null) {
                    PdfBitmapImage(
                        bitmap = current,
                        crop = crop,
                        colorFilter = colorFilter,
                        modifier = zoomModifier,
                    )
                } else {
                    Image(
                        bitmap = current,
                        contentDescription = null,
                        // At raster > 1 the re-rastered bitmap displays 1:1 (its
                        // intrinsic pixels carry the zoom); at raster 1 the fitted
                        // bitmap fills the tile as before.
                        contentScale = if (zoomState.raster > 1f) ContentScale.None else ContentScale.Fit,
                        colorFilter = colorFilter,
                        modifier = zoomModifier,
                    )
                }
            }
            // A corrupt archive entry resolves null once — an error tile beats
            // a spinner that can never finish.
            failed.value -> Icon(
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

private const val GUTTER_SHADOW_WIDTH_DP = 24
private const val GUTTER_SHADOW_ALPHA = 0.35f

/** Pager-first neighbors for spread/single pre-decode around the lead page. */
internal fun comicPagedNeighborPages(page: Int, pageCount: Int): List<Int> {
    if (pageCount <= 0) return emptyList()
    return listOf(page + 1, page - 1, page + 2).filter { it in 0 until pageCount && it != page }
}

/** Shared paged tile render width so tile decode and protected-viewport keys never drift. */
internal fun comicBaseTargetWidth(
    metrics: LocalPageMetrics?,
    autoCropBorders: Boolean,
    splitHalf: SplitHalf,
    widthPx: Int,
    heightPx: Int,
    fitMode: ReaderFitMode,
): Int {
    val crop = metrics?.let { m ->
        if (m.widthPx <= 0 || m.heightPx <= 0) null
        else if (autoCropBorders) m.effectiveCropRect()
        else BorderCropRect(0, 0, m.widthPx, m.heightPx)
    }
    val pageW = when {
        crop == null || crop.width <= 0 -> widthPx.toFloat()
        splitHalf != SplitHalf.FULL -> crop.width / 2f
        else -> crop.width.toFloat()
    }
    val pageH = when {
        crop == null || crop.height <= 0 -> heightPx.toFloat()
        else -> crop.height.toFloat()
    }
    return computeRenderWidth(fitMode, widthPx, heightPx, pageW, pageH).coerceAtLeast(1)
}

/**
 * CBZ/CBR pager body over [buildPageSlots] virtual slots (wide splits, cover
 * offset, auto-spread, gutter shadow, GPU color matrix, chapter transition card).
 * Decisions live in the pure policies; the ViewModel only hears real page
 * changes (never the trailing transition slot).
 */
@Composable
private fun ComicPagedReaderBody(
    state: BookReaderUiState.Ready,
    content: ReadyContent.Paged,
    viewModel: BookReaderViewModel,
    onBack: () -> Unit,
    comicController: ComicReaderController,
    comicProfile: EffectiveComicProfile,
    comicMetrics: Map<Int, LocalPageMetrics>,
    comicSequence: ChapterSequence,
    comicPreloadState: ChapterPreloadState,
    onAdvanceChapter: ((BookSource) -> Unit)?,
    externalSheets: ReaderSheetStack?,
    externalFitMode: ReaderFitMode?,
) {
    val scope = rememberCoroutineScope()
    val adaptive = rememberAdaptiveInfo()
    val layoutMode = effectiveLayout(
        autoSpread = comicProfile.autoSpread,
        userLayout = comicProfile.layout,
        isLandscape = adaptive.isLandscape,
        isExpanded = adaptive.windowSizeClass == WindowSizeClass.Expanded,
    )
    val metricsForSlots = remember(comicMetrics, comicProfile.autoCropBorders) {
        comicMetrics.withCropsEnabled(comicProfile.autoCropBorders)
    }
    val slots = remember(
        content.pageCount,
        metricsForSlots,
        layoutMode,
        comicProfile.coverOffset,
        comicProfile.splitWidePages,
        comicProfile.direction,
    ) {
        buildPageSlots(
            pageCount = content.pageCount,
            metricsByPage = metricsForSlots,
            layout = layoutMode,
            coverOffset = comicProfile.coverOffset,
            splitWidePages = comicProfile.splitWidePages,
            direction = comicProfile.direction,
        )
    }
    val slotCount = slots.size
    val currentSlot = slotIndexForPage(slots, content.currentPage).coerceAtLeast(0)
    val nextLink = comicSequence.next
    val showTransitionCard = comicProfile.showChapterTransition && nextLink != null && onAdvanceChapter != null
    val totalPagerPages = slotCount + if (showTransitionCard) 1 else 0
    val latestTotalPagerPages by rememberUpdatedState(totalPagerPages)

    val pagerState = key(layoutMode, comicProfile.coverOffset, comicProfile.splitWidePages, comicProfile.direction) {
        rememberPagerState(
            initialPage = currentSlot.coerceIn(0, (totalPagerPages - 1).coerceAtLeast(0)),
        ) { latestTotalPagerPages }
    }
    val coordinator = rememberPagedPagerCoordinator(
        pagerState = pagerState,
        animated = { comicProfile.animatedPageTurns },
        onPageSettled = { slot ->
            if (slot < slotCount) {
                viewModel.onPageChanged(firstPageOfSlot(slots, slot))
            }
        },
    )
    LaunchedEffect(coordinator) { coordinator.attach(this) }
    LaunchedEffect(coordinator, currentSlot, comicProfile.animatedPageTurns, totalPagerPages) {
        if (currentSlot in 0 until totalPagerPages) {
            coordinator.turnTo(currentSlot)
        }
    }

    var surfaceWidthPx by remember { mutableStateOf(1080) }
    var surfaceHeightPx by remember { mutableStateOf(1920) }
    val localFitMode = remember { mutableStateOf(ReaderFitMode.FIT_WIDTH) }
    val fitMode = externalFitMode ?: localFitMode.value
    var doubleTapZoomToken by remember { mutableStateOf(0) }
    LaunchedEffect(content.currentPage) { doubleTapZoomToken = 0 }

    val session by comicController.session.collectAsStateWithLifecycle()
    val sessionReady = session != null
    LaunchedEffect(content.currentPage, content.pageCount, comicController) {
        comicController.onPageChanged(content.currentPage, content.pageCount)
    }
    LaunchedEffect(content.currentPage, surfaceWidthPx, sessionReady, comicMetrics) {
        if (sessionReady && content.pageCount > 0 && comicMetrics[content.currentPage] != null) {
            comicController.prefetchNeighbors(
                currentPage = content.currentPage,
                neighborPages = comicPagedNeighborPages(content.currentPage, content.pageCount),
                targetWidthPx = surfaceWidthPx,
                webtoon = false,
            )
        }
    }

    val currentSlotCells = slots.getOrNull(currentSlot).orEmpty()
    val protectedTargets = remember(
        currentSlotCells,
        surfaceWidthPx,
        surfaceHeightPx,
        fitMode,
        comicProfile.autoCropBorders,
        comicMetrics,
    ) {
        currentSlotCells.map { cell ->
            val tileWidthPx = if (currentSlotCells.size == 2) surfaceWidthPx / 2 else surfaceWidthPx
            VisibleComicTarget(
                pageIndex = cell.pageIndex,
                targetWidthPx = comicBaseTargetWidth(
                    metrics = comicMetrics[cell.pageIndex],
                    autoCropBorders = comicProfile.autoCropBorders,
                    splitHalf = cell.splitHalf,
                    widthPx = tileWidthPx,
                    heightPx = surfaceHeightPx,
                    fitMode = fitMode,
                ),
                splitHalf = cell.splitHalf,
            )
        }
    }
    LaunchedEffect(protectedTargets, comicController) {
        comicController.setProtectedViewport(protectedTargets)
    }

    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val bookmarked = remember(bookmarks, state) { viewModel.hasBookmarkAtCurrentPosition() }
    val localSheets = remember { ReaderSheetStack() }
    val sheets = externalSheets ?: localSheets
    val isTv = LocalTvMode.current
    AutoHideControlsEffect(
        state.showControls,
        prefs.controlsAutoHideTimeoutMs(isTv),
        sheets.open,
        onTimeout = viewModel::toggleControls,
    )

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
            .onSizeChanged {
                surfaceWidthPx = it.width.coerceAtLeast(1)
                surfaceHeightPx = it.height.coerceAtLeast(1)
            }
            .readerInput(
                direction = comicProfile.direction,
                onForward = {
                    val activeSlot = maxOf(pagerState.currentPage, pagerState.targetPage)
                    when {
                        activeSlot >= slotCount && comicProfile.showChapterTransition && nextLink != null && onAdvanceChapter != null -> {
                            comicController.onChapterTransitionConfirmed()
                            onAdvanceChapter.invoke(nextLink.source)
                        }
                        activeSlot < totalPagerPages - 1 -> scope.launch { coordinator.turnTo(activeSlot + 1) }
                    }
                },
                onBackward = {
                    val activeSlot = minOf(pagerState.currentPage, pagerState.targetPage)
                    if (activeSlot > 0) scope.launch { coordinator.turnTo((activeSlot - 1).coerceAtLeast(0)) }
                },
                onBack = onBack,
                onToggleControls = {
                    sheets.showSettings = false
                    viewModel.toggleControls()
                },
                volumeKeyPaging = comicProfile.volumeKeyPaging,
                onDoubleTap = { doubleTapZoomToken++ },
                preset = comicProfile.tapZonePreset,
                invertTapZones = comicProfile.invertTapZones,
            ),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            reverseLayout = comicProfile.direction == ReadingDirection.RTL,
            key = { it },
            beyondViewportPageCount = 1,
        ) { slot ->
            when {
                slot >= slotCount -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (nextLink != null) {
                            ChapterTransitionCard(
                                finishedTitle = comicSequence.current?.title ?: state.title,
                                nextTitle = nextLink.title,
                                onContinue = {
                                    comicController.onChapterTransitionConfirmed()
                                    onAdvanceChapter?.invoke(nextLink.source)
                                },
                                nextChapterLabel = nextLink.chapterLabel,
                                preloadState = comicPreloadState,
                            )
                        }
                    }
                }
                else -> {
                    val cells = slots.getOrElse(slot) { emptyList() }
                    val tokenForSlot = if (slot == pagerState.currentPage) doubleTapZoomToken else 0
                    if (cells.size == 2) {
                        val arranged = if (comicProfile.direction == ReadingDirection.RTL) cells.reversed() else cells
                        Box(modifier = Modifier.fillMaxSize()) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                arranged.forEach { cell ->
                                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                        ComicPageTile(
                                            pageIndex = cell.pageIndex,
                                            splitHalf = cell.splitHalf,
                                            widthPx = surfaceWidthPx / 2,
                                            heightPx = surfaceHeightPx,
                                            fitMode = fitMode,
                                            autoCropBorders = comicProfile.autoCropBorders,
                                            panToTurnPage = comicProfile.panToTurnPage,
                                            direction = comicProfile.direction,
                                            metrics = comicMetrics[cell.pageIndex],
                                            colorFilter = colorFilter,
                                            sessionReady = sessionReady,
                                            doubleTapZoomToken = tokenForSlot,
                                            comicController = comicController,
                                            onPanToTurn = { decision ->
                                                if (decision == ReaderNavDecision.FORWARD) {
                                                    scope.launch { coordinator.turnTo((slot + 1).coerceAtMost(totalPagerPages - 1)) }
                                                } else if (decision == ReaderNavDecision.BACKWARD) {
                                                    scope.launch { coordinator.turnTo((slot - 1).coerceAtLeast(0)) }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                            if (comicProfile.gutterShadow) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .fillMaxHeight()
                                        .width(GUTTER_SHADOW_WIDTH_DP.dp)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    Color.Transparent,
                                                    Color.Black.copy(alpha = GUTTER_SHADOW_ALPHA),
                                                    Color.Transparent,
                                                ),
                                            ),
                                        ),
                                )
                            }
                        }
                    } else {
                        cells.forEach { cell ->
                            ComicPageTile(
                                pageIndex = cell.pageIndex,
                                splitHalf = cell.splitHalf,
                                widthPx = surfaceWidthPx,
                                heightPx = surfaceHeightPx,
                                fitMode = fitMode,
                                autoCropBorders = comicProfile.autoCropBorders,
                                panToTurnPage = comicProfile.panToTurnPage,
                                direction = comicProfile.direction,
                                metrics = comicMetrics[cell.pageIndex],
                                colorFilter = colorFilter,
                                sessionReady = sessionReady,
                                doubleTapZoomToken = tokenForSlot,
                                comicController = comicController,
                                onPanToTurn = { decision ->
                                    if (decision == ReaderNavDecision.FORWARD) {
                                        scope.launch { coordinator.turnTo((slot + 1).coerceAtMost(totalPagerPages - 1)) }
                                    } else if (decision == ReaderNavDecision.BACKWARD) {
                                        scope.launch { coordinator.turnTo((slot - 1).coerceAtLeast(0)) }
                                    }
                                },
                            )
                        }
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
            PagedBottomBar(
                currentPage = content.currentPage,
                pageCount = content.pageCount,
                brightnessPct = comicProfile.brightnessPct,
                onBrightnessChange = viewModel.preferences::setBrightnessPct,
                onSeekPage = { page ->
                    scope.launch {
                        coordinator.jumpTo(slotIndexForPage(slots, page))
                    }
                },
                tocVisible = false,
            )
        }

    }
}

/**
 * Comic page cell over [ComicReaderController.loadPageBitmap] (region-cropped,
 * wide-split aware). Displays with `ContentScale.Fit` + graphicsLayer scale at
 * all times so a zoom-settle re-decode at higher sample sharpness never shifts
 * the visual scale; color matrix is applied to the bitmap only.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ComicPageTile(
    pageIndex: Int,
    splitHalf: SplitHalf,
    widthPx: Int,
    heightPx: Int,
    fitMode: ReaderFitMode,
    autoCropBorders: Boolean,
    panToTurnPage: Boolean,
    direction: ReadingDirection,
    metrics: LocalPageMetrics?,
    colorFilter: ColorFilter?,
    sessionReady: Boolean,
    doubleTapZoomToken: Int,
    comicController: ComicReaderController,
    onPanToTurn: (ReaderNavDecision) -> Unit,
) {
    val baseTargetWidth = comicBaseTargetWidth(
        metrics = metrics,
        autoCropBorders = autoCropBorders,
        splitHalf = splitHalf,
        widthPx = widthPx,
        heightPx = heightPx,
        fitMode = fitMode,
    )

    val bitmap = remember(pageIndex, splitHalf, widthPx, heightPx, fitMode, autoCropBorders, metrics, sessionReady) {
        val warm = if (sessionReady && metrics != null && metrics.widthPx > 0 && metrics.heightPx > 0) {
            comicController.peekPageBitmap(
                pageIndex = pageIndex,
                targetWidthPx = baseTargetWidth,
                splitHalf = splitHalf,
                metrics = metrics,
            )
        } else {
            null
        }
        mutableStateOf(warm)
    }
    val failed = remember(pageIndex, splitHalf, widthPx, heightPx, fitMode, autoCropBorders, metrics) {
        mutableStateOf(false)
    }
    val currentRaster = remember(pageIndex, splitHalf) { mutableStateOf(1f) }
    val zoomState = remember(pageIndex, splitHalf) { PageZoomState() }

    LaunchedEffect(pageIndex, autoCropBorders, metrics, sessionReady) {
        if (sessionReady && autoCropBorders && metrics != null && metrics.cropLeft == null) {
            comicController.requestBorderCrops(listOf(pageIndex))
        }
    }

    LaunchedEffect(pageIndex, splitHalf, widthPx, heightPx, fitMode, autoCropBorders, baseTargetWidth, sessionReady, metrics) {
        if (!sessionReady) return@LaunchedEffect
        val m = metrics ?: return@LaunchedEffect
        if (m.widthPx <= 0 || m.heightPx <= 0) return@LaunchedEffect
        zoomState.reset()
        currentRaster.value = 1f
        failed.value = false
        if (bitmap.value != null) return@LaunchedEffect
        val decoded = runCatchingRethrowingCancellation {
            comicController.loadPageBitmap(
                pageIndex = pageIndex,
                targetWidthPx = baseTargetWidth,
                splitHalf = splitHalf,
                metrics = m,
            )
        }.getOrNull()
        bitmap.value = decoded
        failed.value = decoded == null
    }

    val readerMotionScheme = MaterialTheme.motionScheme
    LaunchedEffect(doubleTapZoomToken) {
        if (doubleTapZoomToken == 0) return@LaunchedEffect
        val target = if (zoomState.visual > 1.05f) 1f else DOUBLE_TAP_ZOOM_SCALE
        val animatable = Animatable(zoomState.visual)
        animatable.animateTo(
            target,
            fadeTweenSpec(readerMotionScheme, LoopMotionTokens.BOOK_DOUBLE_TAP_ZOOM_MILLIS, FastOutSlowInEasing),
        ) {
            zoomState.setVisual(value)
        }
    }

    LaunchedEffect(pageIndex, splitHalf, baseTargetWidth, autoCropBorders, sessionReady, metrics) {
        val currentMetrics = metrics ?: return@LaunchedEffect
        if (!sessionReady || currentMetrics.widthPx <= 0 || currentMetrics.heightPx <= 0) return@LaunchedEffect
        snapshotFlow { zoomState.visual }
            .collectLatest {
                delay(ZOOM_SETTLE_MS)
                val target = pageRasterTarget(zoomState.visual, currentRaster.value) ?: return@collectLatest
                val fresh = runCatchingRethrowingCancellation {
                    comicController.loadPageBitmap(
                        pageIndex = pageIndex,
                        targetWidthPx = (baseTargetWidth * target).roundToInt().coerceAtLeast(1),
                        splitHalf = splitHalf,
                        metrics = currentMetrics,
                    )
                }.getOrNull() ?: return@collectLatest
                currentRaster.value = target
                bitmap.value = fresh
            }
    }

    val panTurnThresholdPx = with(LocalDensity.current) { 48.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { zoomState.tileSize = it }
            .pointerInput(pageIndex, splitHalf, panToTurnPage, direction, panTurnThresholdPx) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var tracking = false
                    var overscrollX = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) break
                        if (!tracking && shouldClaimZoomGesture(event.changes.size, zoomState.visual)) {
                            tracking = true
                        }
                        if (!tracking) continue
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        if (zoomChange != 1f || panChange != Offset.Zero) {
                            event.changes.forEach { it.consume() }
                            zoomState.setVisual(
                                (zoomState.visual * zoomChange).coerceIn(1f, MAX_VISUAL_ZOOM_SCALE),
                            )
                            val maxPanX = (zoomState.visual - 1f) * zoomState.tileSize.width / 2f
                            val prevPanX = zoomState.pan.x
                            val desiredPanX = prevPanX + panChange.x
                            val clampedPanX = desiredPanX.coerceIn(-maxPanX, maxPanX)
                            zoomState.pan = Offset(
                                clampedPanX,
                                (zoomState.pan.y + panChange.y).let { y ->
                                    val maxY = (zoomState.visual - 1f) * zoomState.tileSize.height / 2f
                                    y.coerceIn(-maxY, maxY)
                                },
                            )
                            if (panToTurnPage && zoomState.visual > 1.01f && zoomChange == 1f) {
                                val edgeDelta = desiredPanX - clampedPanX
                                overscrollX = if (abs(edgeDelta) > 0.5f) overscrollX + edgeDelta else 0f
                                val decision = TapZonePolicy.shouldTurnPageOnEdgeOverscroll(
                                    panX = clampedPanX,
                                    maxPanX = maxPanX,
                                    overscrollPx = overscrollX,
                                    direction = direction,
                                    thresholdPx = panTurnThresholdPx,
                                )
                                if (decision == ReaderNavDecision.FORWARD || decision == ReaderNavDecision.BACKWARD) {
                                    overscrollX = 0f
                                    zoomState.setVisual(1f)
                                    onPanToTurn(decision)
                                }
                            } else {
                                overscrollX = 0f
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val current = bitmap.value
        when {
            current != null -> Image(
                bitmap = current,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomState.zoom
                        scaleY = zoomState.zoom
                        translationX = zoomState.pan.x
                        translationY = zoomState.pan.y
                    },
            )
            failed.value -> Icon(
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

/** Double-tap zoom target and its animation length. */
private const val DOUBLE_TAP_ZOOM_SCALE = 2.5f

/** Stillness window that fires a zoom re-raster. */
private const val ZOOM_SETTLE_MS = 300L

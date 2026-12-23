package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Coordinates the byte-budgeted tile cache, cached/probed page metrics,
 * background [BorderCropScanner] scans (persisted into
 * `local_page_metrics_cache` so crops survive restarts) and a sequential
 * 2-slot neighbor prefetcher (next + previous viewport-worth). One instance
 * per [ComicReaderController] / screen session — the underlying tile cache is
 * the process-wide [ComicTileCacheRegistry] singleton, so preloaded next-
 * chapter tiles and cross-chapter switches hit warm entries.
 */
internal class ComicTileLoader(
    private val tileCache: ByteBudgetedTileCache<ComicTileKey, ImageBitmap>,
    private val metricsRepository: LocalPageMetricsRepository?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val cropScanMutex = Mutex()
    private val prefetchLock = Any()
    private var prefetchJob: Job? = null

    suspend fun cachedMetrics(bookKey: String, fingerprint: String): Map<Int, LocalPageMetrics> {
        val repo = metricsRepository ?: return emptyMap()
        return withContext(ioDispatcher) {
            runCatchingRethrowingCancellation { repo.getForBook(bookKey, fingerprint) }
                .getOrDefault(emptyList())
                .filter { it.widthPx > 0 && it.heightPx > 0 }
                .associateBy { it.pageIndex }
        }
    }

    suspend fun probeMetrics(backend: ComicPageBackend): Map<Int, LocalPageMetrics> =
        withContext(ioDispatcher) {
            runCatchingRethrowingCancellation { backend.probeMetrics() }
                .getOrDefault(emptyList())
                .filter { it.widthPx > 0 && it.heightPx > 0 }
                .associateBy { it.pageIndex }
        }

    /**
     * Returns the page's non-full crop rect when one is known or detected, or
     * null when the page has no croppable border. Persists `(0, 0, width, height)`
     * when no border is found so `NULL` always means "unscanned" and never
     * re-scans the same page (ADR-0027 D11).
     */
    suspend fun ensureBorderCrop(backend: ComicPageBackend, metrics: LocalPageMetrics): BorderCropRect? {
        if (metrics.cropLeft != null && metrics.cropTop != null &&
            metrics.cropRight != null && metrics.cropBottom != null
        ) {
            return nonFullCropOrNull(metrics.effectiveCropRect(), metrics.widthPx, metrics.heightPx)
        }
        cropScanMutex.lock()
        try {
            val repo = metricsRepository
            if (repo != null) {
                val existing = withContext(ioDispatcher) {
                    runCatchingRethrowingCancellation {
                        repo.getForBook(backend.bookKey, backend.fingerprint).firstOrNull { it.pageIndex == metrics.pageIndex }
                    }.getOrNull()
                }
                if (existing?.cropLeft != null) {
                    return nonFullCropOrNull(existing.effectiveCropRect(), existing.widthPx, existing.heightPx)
                }
            }
            val sampled = withContext(ioDispatcher) {
                runCatchingRethrowingCancellation {
                    backend.regionDecoder.decodeSampledArgb(metrics.pageIndex, BorderCropScanner.DEFAULT_PROBE_MAX_EDGE)
                }.getOrNull()
            } ?: return null
            val detected = withContext(defaultDispatcher) {
                BorderCropScanner.detect(sampled, metrics.widthPx, metrics.heightPx)
            }
            if (repo != null) {
                val left = detected?.left ?: 0
                val top = detected?.top ?: 0
                val right = detected?.right ?: metrics.widthPx
                val bottom = detected?.bottom ?: metrics.heightPx
                withContext(ioDispatcher) {
                    runCatchingRethrowingCancellation {
                        repo.updateCropRect(backend.bookKey, metrics.pageIndex, left, top, right, bottom)
                    }
                }
            }
            return detected?.let { nonFullCropOrNull(it, metrics.widthPx, metrics.heightPx) }
        } finally {
            cropScanMutex.unlock()
        }
    }

    /** Decodes (or returns from byte-budgeted cache) one Webtoon tile slice. */
    suspend fun loadWebtoonTile(
        backend: ComicPageBackend,
        pageIndex: Int,
        span: TileSpan,
        cropLeftPx: Int,
        cropWidthPx: Int,
        targetWidthPx: Int,
        cropApplied: Boolean = false,
    ): ImageBitmap? {
        val crop = BorderCropRect(cropLeftPx, span.srcTopPx, cropLeftPx + cropWidthPx, span.srcBottomPx)
        return loadTileForPage(backend, pageIndex, span, crop, targetWidthPx, cropApplied)
    }

    suspend fun loadPageBitmap(
        backend: ComicPageBackend,
        pageIndex: Int,
        targetWidthPx: Int,
        metrics: LocalPageMetrics? = null,
        autoCropBorders: Boolean = false,
        splitHalf: SplitHalf = SplitHalf.FULL,
        maxEdgePx: Int = DEFAULT_MAX_EDGE_PX,
    ): ImageBitmap? {
        if (pageIndex !in 0 until backend.pageCount || targetWidthPx <= 0) return null
        val baseRect = sourceRectFor(metrics, autoCropBorders)
        val srcRect = splitRectForHalf(baseRect, splitHalf)
        if (!srcRect.isValid) return null
        val cropApplied = baseRect != fullRectOf(metrics)
        val key = ComicTileKey(
            bookKey = backend.bookKey,
            pageIndex = pageIndex,
            tileTopPx = srcRect.top,
            tileHeightPx = srcRect.height,
            targetWidthPx = targetWidthPx,
            splitHalf = splitHalf,
            cropApplied = cropApplied,
            tileLeftPx = srcRect.left,
            tileWidthPx = srcRect.width,
        )
        tileCache.get(key)?.let { return it }
        val sample = if (metrics != null) WebtoonTileMath.sampleSizeFor(srcRect.width, targetWidthPx) else 1
        val bitmap = withContext(ioDispatcher) {
            runCatchingRethrowingCancellation { backend.regionDecoder.decodeRegion(pageIndex, srcRect, sample) }.getOrNull()
        } ?: return null
        tileCache.put(key, bitmap)
        return bitmap
    }

    fun scheduleNeighborPrefetch(
        scope: CoroutineScope,
        backend: ComicPageBackend,
        currentPage: Int,
        neighborPages: List<Int>,
        metricsByPage: Map<Int, LocalPageMetrics>,
        targetWidthPx: Int,
        webtoon: Boolean,
        autoCropBorders: Boolean,
    ): Job {
        val job = scope.launch {
            prefetchNeighborsNow(
                backend = backend,
                currentPage = currentPage,
                neighborPages = neighborPages,
                metricsByPage = metricsByPage,
                targetWidthPx = targetWidthPx,
                webtoon = webtoon,
                autoCropBorders = autoCropBorders,
            )
        }
        synchronized(prefetchLock) {
            prefetchJob?.cancel()
            prefetchJob = job
        }
        return job
    }

    /** Sequential 2-slot neighbor prefetch (next + previous viewport-worth). */
    suspend fun prefetchNeighborsNow(
        backend: ComicPageBackend,
        currentPage: Int,
        neighborPages: List<Int>,
        metricsByPage: Map<Int, LocalPageMetrics>,
        targetWidthPx: Int,
        webtoon: Boolean,
        autoCropBorders: Boolean,
    ) {
        val slots = neighborPages
            .filter { it != currentPage && it in 0 until backend.pageCount }
            .distinct()
            .take(NEIGHBOR_SLOTS)
        for (pageIndex in slots) {
            coroutineContext.ensureActive()
            val metrics = metricsByPage[pageIndex]
            if (webtoon && metrics != null) {
                val crop: BorderCropRect = if (autoCropBorders) {
                    metrics.effectiveCropRect()
                } else {
                    BorderCropRect(0, 0, metrics.widthPx, metrics.heightPx)
                }
                val spans = WebtoonTileMath.tileSpans(crop.top, crop.width, crop.height, targetWidthPx)
                for (span in spans.take(WEBTOON_VIEWPORT_TILES)) {
                    coroutineContext.ensureActive()
                    loadTileForPage(backend, pageIndex, span, crop, targetWidthPx, cropApplied = autoCropBorders)
                }
            } else {
                loadPageBitmap(
                    backend = backend,
                    pageIndex = pageIndex,
                    targetWidthPx = targetWidthPx,
                    metrics = metrics,
                    autoCropBorders = autoCropBorders,
                )
            }
        }
    }

    fun cancelNeighborPrefetch() {
        val job = synchronized(prefetchLock) {
            val current = prefetchJob
            prefetchJob = null
            current
        }
        job?.cancel()
    }

    private suspend fun loadTileForPage(
        backend: ComicPageBackend,
        pageIndex: Int,
        span: TileSpan,
        crop: BorderCropRect,
        targetWidthPx: Int,
        cropApplied: Boolean,
    ): ImageBitmap? {
        val srcRect = PageSrcRect(crop.left, span.srcTopPx, crop.left + crop.width, span.srcBottomPx)
        if (!srcRect.isValid) return null
        val key = ComicTileKey(
            bookKey = backend.bookKey,
            pageIndex = pageIndex,
            tileTopPx = srcRect.top,
            tileHeightPx = srcRect.height,
            targetWidthPx = targetWidthPx,
            splitHalf = SplitHalf.FULL,
            cropApplied = cropApplied,
            tileLeftPx = srcRect.left,
            tileWidthPx = srcRect.width,
        )
        tileCache.get(key)?.let { return it }
        val bitmap = withContext(ioDispatcher) {
            runCatchingRethrowingCancellation {
                backend.regionDecoder.decodeRegion(pageIndex, srcRect, span.sampleSize)
            }.getOrNull()
        } ?: return null
        tileCache.put(key, bitmap)
        return bitmap
    }

    companion object {
        const val DEFAULT_MAX_EDGE_PX = 4095
        const val NEIGHBOR_SLOTS = 2
        const val WEBTOON_VIEWPORT_TILES = 2
        private const val UNKNOWN_DIM = 100_000

        internal fun sourceRectFor(metrics: LocalPageMetrics?, autoCropBorders: Boolean): PageSrcRect {
            if (metrics == null || metrics.widthPx <= 0 || metrics.heightPx <= 0) {
                return PageSrcRect(0, 0, UNKNOWN_DIM, UNKNOWN_DIM)
            }
            if (!autoCropBorders) return fullRectOf(metrics)
            val crop = metrics.effectiveCropRect()
            return PageSrcRect(crop.left, crop.top, crop.right, crop.bottom)
        }

        internal fun fullRectOf(metrics: LocalPageMetrics?): PageSrcRect =
            if (metrics == null || metrics.widthPx <= 0 || metrics.heightPx <= 0) {
                PageSrcRect(0, 0, UNKNOWN_DIM, UNKNOWN_DIM)
            } else {
                PageSrcRect(0, 0, metrics.widthPx, metrics.heightPx)
            }

        private fun nonFullCropOrNull(crop: BorderCropRect, widthPx: Int, heightPx: Int): BorderCropRect? =
            crop.takeIf { it.isValid && (it.left != 0 || it.top != 0 || it.right != widthPx || it.bottom != heightPx) }
    }
}

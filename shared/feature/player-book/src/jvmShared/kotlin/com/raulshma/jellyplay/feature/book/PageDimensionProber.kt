package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Intrinsic pixel dimensions read from an image header only. */
data class PageDimensions(val widthPx: Int, val heightPx: Int)

/**
 * Header-only image bounds seam (`inJustDecodeBounds` on Android, `ImageIO`
 * reader header on desktop JVM) — never allocates pixel buffers.
 */
fun interface ImageBoundsDecoder {
    fun readBounds(stream: InputStream): PageDimensions?
}

internal expect fun platformImageBoundsDecoder(): ImageBoundsDecoder

/**
 * Probes intrinsic page dimensions from entry headers and caches them in
 * `local_page_metrics_cache` keyed by `(bookKey, fingerprint)`. Pages whose
 * `(bookKey, fingerprint, pageIndex)` row is already cached are skipped; file
 * changes arrive as a new `fingerprint` and re-probe cleanly.
 */
internal class PageDimensionProber(
    private val metricsRepository: LocalPageMetricsRepository,
    private val boundsDecoder: ImageBoundsDecoder = platformImageBoundsDecoder(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    suspend fun getForBook(bookKey: String, fingerprint: String): List<LocalPageMetrics> =
        withContext(ioDispatcher) { metricsRepository.getForBook(bookKey, fingerprint) }

    /**
     * Returns all cached + newly probed metrics for `source.pageCount` pages,
     * ordered by `pageIndex`. Never throws for an unreadable entry — a page
     * whose header cannot be read is simply omitted from the result.
     * [onBatch] receives each newly probed chunk (e.g. pages 0..31) immediately
     * so visible pages can switch to tiled layout without waiting for the tail
     * of a long chapter.
     */
    suspend fun probeAll(
        bookKey: String,
        fingerprint: String,
        source: PageSource,
        onBatch: (List<LocalPageMetrics>) -> Unit = {},
    ): List<LocalPageMetrics> {
        if (source.pageCount <= 0 || bookKey.isBlank() || fingerprint.isBlank()) return emptyList()
        val cached = runCatchingRethrowingCancellation {
            withContext(ioDispatcher) { metricsRepository.getForBook(bookKey, fingerprint) }
        }.getOrDefault(emptyList()).filter { it.pageIndex in 0 until source.pageCount }
        val cachedIndices = cached.mapTo(HashSet()) { it.pageIndex }
        val missing = (0 until source.pageCount).filterNot { it in cachedIndices }
        if (missing.isEmpty()) return cached.sortedBy { it.pageIndex }

        val probed = withContext(ioDispatcher) {
            missing.chunked(WRITE_BATCH_SIZE).flatMap { batch ->
                val rows = batch.mapNotNull { index -> probeOne(bookKey, fingerprint, source, index) }
                if (rows.isNotEmpty()) {
                    runCatchingRethrowingCancellation { metricsRepository.putAll(rows) }
                    onBatch(rows)
                }
                rows
            }
        }
        return (cached + probed)
            .distinctBy { it.pageIndex }
            .sortedBy { it.pageIndex }
    }

    private fun probeOne(
        bookKey: String,
        fingerprint: String,
        source: PageSource,
        pageIndex: Int,
    ): LocalPageMetrics? = runCatching {
        val headerBytes = source.readHeaderBytes(pageIndex, PageSource.DEFAULT_HEADER_PROBE_BYTES)
        val fromHeader = headerBytes?.let { bytes ->
            ByteArrayInputStream(bytes).use { stream -> boundsDecoder.readBounds(stream) }
        }
        // Only fall back to the full entry stream when the header read hit the cap
        // (smaller byte arrays already contained the entire entry).
        val dims = fromHeader ?: if (headerBytes == null || headerBytes.size >= PageSource.DEFAULT_HEADER_PROBE_BYTES) {
            source.openEntryStream(pageIndex)?.use { stream -> boundsDecoder.readBounds(stream) }
        } else {
            null
        } ?: return@runCatching null
        if (dims.widthPx <= 0 || dims.heightPx <= 0) return@runCatching null
        LocalPageMetrics(
            bookKey = bookKey,
            fingerprint = fingerprint,
            pageIndex = pageIndex,
            widthPx = dims.widthPx,
            heightPx = dims.heightPx,
        )
    }.getOrNull()

    companion object {
        /** Non-cover sample size for the aspect-ratio heuristic (ADR-0027 §5.1). */
        const val DEFAULT_ASPECT_SAMPLE_SIZE = 5
        const val DEFAULT_WEBTOON_RATIO_THRESHOLD = 2.0
        private const val WRITE_BATCH_SIZE = 32

        /**
         * ADR-0027 §5.1 aspect heuristic: median `height / width` over up to
         * [sampleSize] non-cover pages exceeds [threshold] (2.0).
         */
        fun suggestsWebtoonAspect(
            metrics: List<LocalPageMetrics>,
            sampleSize: Int = DEFAULT_ASPECT_SAMPLE_SIZE,
            threshold: Double = DEFAULT_WEBTOON_RATIO_THRESHOLD,
        ): Boolean {
            if (sampleSize <= 0) return false
            val ratios = metrics.asSequence()
                .filter { it.pageIndex > 0 && it.widthPx > 0 && it.heightPx > 0 }
                .sortedBy { it.pageIndex }
                .take(sampleSize)
                .map { it.heightPx.toDouble() / it.widthPx.toDouble() }
                .sorted()
                .toList()
            if (ratios.isEmpty()) return false
            val median = if (ratios.size % 2 == 1) {
                ratios[ratios.size / 2]
            } else {
                (ratios[ratios.size / 2 - 1] + ratios[ratios.size / 2]) / 2.0
            }
            return median > threshold
        }
    }
}

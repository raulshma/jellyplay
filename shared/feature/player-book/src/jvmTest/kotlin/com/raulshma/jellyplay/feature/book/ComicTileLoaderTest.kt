package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

class ComicTileLoaderTest {

    private class FakeDecoder(
        val pageCount: Int = 10,
        val argbByPage: MutableMap<Int, Pair<IntArray, Pair<Int, Int>>> = mutableMapOf(),
    ) : PageRegionDecoder {
        data class RegionCall(val pageIndex: Int, val rect: PageSrcRect, val sampleSize: Int)

        val regionCalls = mutableListOf<RegionCall>()
        var gate: CompletableDeferred<Unit>? = null
        var argbCalls = 0
        var closed = false

        override fun supportsRegionDecode(pageIndex: Int) = true

        override suspend fun decodeRegion(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap? {
            regionCalls.add(RegionCall(pageIndex, srcRect, sampleSize))
            gate?.await()
            return ImageBitmap((srcRect.width / sampleSize).coerceAtLeast(1), (srcRect.height / sampleSize).coerceAtLeast(1))
        }

        override suspend fun decodeFullBounded(pageIndex: Int, maxEdge: Int): ImageBitmap? = ImageBitmap(100, 150)

        override suspend fun decodeSampledArgb(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>? {
            argbCalls++
            return argbByPage[pageIndex]
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeMetricsRepo(
        initial: List<LocalPageMetrics> = emptyList(),
    ) : LocalPageMetricsRepository {
        val rows = initial.toMutableList()
        val cropUpdates = mutableListOf<Triple<String, Int, BorderCropRect>>()

        override suspend fun getForBook(bookKey: String, fingerprint: String): List<LocalPageMetrics> =
            rows.filter { it.bookKey == bookKey && it.fingerprint == fingerprint }

        override suspend fun putAll(rows: List<LocalPageMetrics>) {
            for (row in rows) {
                this.rows.removeAll { it.bookKey == row.bookKey && it.pageIndex == row.pageIndex }
                this.rows.add(row)
            }
        }

        override suspend fun updateCropRect(
            bookKey: String,
            fingerprint: String,
            pageIndex: Int,
            cropLeft: Int?,
            cropTop: Int?,
            cropRight: Int?,
            cropBottom: Int?,
        ) {
            cropUpdates.add(Triple(fingerprint, pageIndex, BorderCropRect(cropLeft ?: -1, cropTop ?: -1, cropRight ?: -1, cropBottom ?: -1)))
            val idx = rows.indexOfFirst { it.bookKey == bookKey && it.pageIndex == pageIndex }
            if (idx >= 0) {
                rows[idx] = rows[idx].copy(
                    cropLeft = cropLeft,
                    cropTop = cropTop,
                    cropRight = cropRight,
                    cropBottom = cropBottom,
                )
            }
        }

        override suspend fun deleteForBook(bookKey: String) {
            rows.removeAll { it.bookKey == bookKey }
        }

        override suspend fun deleteForBooks(bookKeys: List<String>) {
            rows.removeAll { it.bookKey in bookKeys }
        }

        override suspend fun evictOldest(keepCount: Int) = Unit

        override suspend fun clear() = rows.clear()
    }

    private fun backend(
        bookKey: String = "local:ch1",
        fingerprint: String = "fp1",
        pageCount: Int = 10,
        decoder: FakeDecoder = FakeDecoder(pageCount),
        metrics: List<LocalPageMetrics> = emptyList(),
    ): ComicPageBackend = object : ComicPageBackend {
        override val bookKey: String = bookKey
        override val fingerprint: String = fingerprint
        override val pageCount: Int = pageCount
        override val regionDecoder: PageRegionDecoder = decoder
        override suspend fun probeMetrics(): List<LocalPageMetrics> = metrics
    }

    private fun metrics(pageIndex: Int, w: Int = 1000, h: Int = 1500, crop: BorderCropRect? = null) = LocalPageMetrics(
        bookKey = "local:ch1",
        fingerprint = "fp1",
        pageIndex = pageIndex,
        widthPx = w,
        heightPx = h,
        cropLeft = crop?.left,
        cropTop = crop?.top,
        cropRight = crop?.right,
        cropBottom = crop?.bottom,
    )

    private fun borderedArgb(w: Int, h: Int, margin: Int): Pair<IntArray, Pair<Int, Int>> {
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            if (x < margin || x >= w - margin || y < margin || y >= h - margin) 0xFFFFFFFF.toInt() else 0xFF202020.toInt()
        }
        return Pair(pixels, Pair(w, h))
    }

    @Test
    fun `tile math splits only above threshold into balanced spans with power-of-two subsampling`() {
        val small = WebtoonTileMath.tileSpans(0, 1000, 2048, 1000)
        assertEquals(1, small.size)
        assertEquals(0, small[0].srcTopPx)
        assertEquals(2048, small[0].srcBottomPx)

        val tall = WebtoonTileMath.tileSpans(50, 1000, 20_000, 1080)
        assertTrue(tall.size >= 10)
        assertEquals(50, tall.first().srcTopPx)
        assertEquals(20_050, tall.last().srcBottomPx)
        for (i in 1 until tall.size) {
            assertEquals(tall[i - 1].srcBottomPx, tall[i].srcTopPx)
        }
        for (span in tall) {
            val logicalHeight = span.srcHeightPx * 1080.0 / 1000.0
            assertTrue(logicalHeight in 1024.0..1536.0, "logical tile height $logicalHeight outside target band")
        }

        assertEquals(1, WebtoonTileMath.sampleSizeFor(1200, 1080))
        assertEquals(2, WebtoonTileMath.sampleSizeFor(2400, 1080))
        assertEquals(4, WebtoonTileMath.sampleSizeFor(5000, 1080))
        assertEquals(1, WebtoonTileMath.sampleSizeFor(0, 1000))
        assertTrue(WebtoonTileMath.tileSpans(0, 0, 5000, 1000).isEmpty())
    }

    @Test
    fun `splitRectForHalf bisects horizontal extent`() {
        val r = PageSrcRect(100, 20, 500, 320)
        assertEquals(PageSrcRect(100, 20, 300, 320), splitRectForHalf(r, SplitHalf.LEFT))
        assertEquals(PageSrcRect(300, 20, 500, 320), splitRectForHalf(r, SplitHalf.RIGHT))
        assertEquals(r, splitRectForHalf(r, SplitHalf.FULL))
    }

    @Test
    fun `loadWebtoonTile caches by rect and target width`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val loader = ComicTileLoader(cache, null)
        val decoder = FakeDecoder()
        val b = backend(decoder = decoder)
        val span = TileSpan(0, 100, 1100, 1)

        val first = loader.loadWebtoonTile(b, pageIndex = 2, span = span, cropLeftPx = 10, cropWidthPx = 800, targetWidthPx = 800)
        assertNotNull(first)
        val second = loader.loadWebtoonTile(b, pageIndex = 2, span = span, cropLeftPx = 10, cropWidthPx = 800, targetWidthPx = 800)
        assertTrue(first === second)
        assertEquals(1, decoder.regionCalls.size)

        loader.loadWebtoonTile(b, pageIndex = 2, span = span, cropLeftPx = 20, cropWidthPx = 800, targetWidthPx = 800)
        assertEquals(2, decoder.regionCalls.size)
    }

    @Test
    fun `ensureBorderCrop detects persists and never rescans scanned pages`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder()
        decoder.argbByPage[0] = borderedArgb(200, 300, 20)
        decoder.argbByPage[1] = Pair(IntArray(200 * 300) { 0xFFFFFFFF.toInt() }, Pair(200, 300))
        val repo = FakeMetricsRepo(listOf(metrics(0, 1000, 1500), metrics(1, 1000, 1500)))
        val loader = ComicTileLoader(cache, repo)
        val b = backend(decoder = decoder, metrics = repo.rows)

        val crop0 = loader.ensureBorderCrop(b, repo.rows.first { it.pageIndex == 0 })
        assertNotNull(crop0)
        assertEquals(100, crop0.left)
        assertEquals(900, crop0.right)
        assertEquals(1, repo.cropUpdates.size)
        assertEquals("fp1", repo.cropUpdates[0].first)
        assertEquals(BorderCropRect(100, 100, 900, 1400), repo.cropUpdates[0].third)

        // Cached in-memory object with non-null crops short-circuits without decode.
        val cachedRow = repo.rows.first { it.pageIndex == 0 }
        val again = loader.ensureBorderCrop(b, cachedRow)
        assertEquals(crop0, again)
        assertEquals(1, decoder.argbCalls)

        // Uniform white page persists full-frame so a stale NULL row still never re-scans (repo row now non-null).
        val crop1 = loader.ensureBorderCrop(b, repo.rows.first { it.pageIndex == 1 })
        assertNull(crop1)
        assertEquals("fp1", repo.cropUpdates.last().first)
        assertEquals(BorderCropRect(0, 0, 1000, 1500), repo.cropUpdates.last().third)
        assertEquals(2, decoder.argbCalls)

        // Even a caller holding a stale NULL-crop object re-checks repository and skips decoding.
        val staleObject = metrics(1, 1000, 1500)
        assertNull(loader.ensureBorderCrop(b, staleObject))
        assertEquals(2, decoder.argbCalls)
    }

    @Test
    fun `loadPageBitmap applies crop toggle and split halves independently`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder()
        val loader = ComicTileLoader(cache, null)
        val b = backend(decoder = decoder)
        val m = metrics(3, 2000, 1000, crop = BorderCropRect(100, 0, 1900, 1000))

        loader.loadPageBitmap(b, 3, targetWidthPx = 1000, metrics = m, autoCropBorders = true, splitHalf = SplitHalf.LEFT)
        assertEquals(PageSrcRect(100, 0, 1000, 1000), decoder.regionCalls.last().rect)
        assertEquals(1, decoder.regionCalls.last().sampleSize)

        loader.loadPageBitmap(b, 3, targetWidthPx = 1000, metrics = m, autoCropBorders = true, splitHalf = SplitHalf.RIGHT)
        assertEquals(PageSrcRect(1000, 0, 1900, 1000), decoder.regionCalls.last().rect)

        // Uncropped FULL differs in cache key from LEFT half and from cropped FULL.
        loader.loadPageBitmap(b, 3, targetWidthPx = 1000, metrics = m, autoCropBorders = false, splitHalf = SplitHalf.FULL)
        assertEquals(PageSrcRect(0, 0, 2000, 1000), decoder.regionCalls.last().rect)
        val callsBeforeRepeat = decoder.regionCalls.size
        loader.loadPageBitmap(b, 3, targetWidthPx = 1000, metrics = m, autoCropBorders = false, splitHalf = SplitHalf.FULL)
        assertEquals(callsBeforeRepeat, decoder.regionCalls.size)
    }

    @Test
    fun `prefetchNeighborsNow fills next and previous slots sequentially and skips current or invalid pages`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder(pageCount = 6)
        val loader = ComicTileLoader(cache, null)
        val b = backend(pageCount = 6, decoder = decoder)
        val metricsByPage = (0 until 6).associateWith { metrics(it, 1000, 1500) }

        loader.prefetchNeighborsNow(
            backend = b,
            currentPage = 0,
            neighborPages = listOf(1, -1, 1, 0, 2),
            metricsByPage = metricsByPage,
            targetWidthPx = 1000,
            webtoon = false,
            autoCropBorders = false,
        )
        assertEquals(listOf(1, 2), decoder.regionCalls.map { it.pageIndex })

        decoder.regionCalls.clear()
        loader.prefetchNeighborsNow(
            backend = b,
            currentPage = 3,
            neighborPages = listOf(1, 2),
            metricsByPage = metricsByPage,
            targetWidthPx = 1000,
            webtoon = false,
            autoCropBorders = false,
        )
        // Already cached from the previous run -> no new decode needed.
        assertTrue(decoder.regionCalls.isEmpty())
    }

    @Test
    fun `null metrics never decode sentinel rects or touch tile cache`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder()
        val loader = ComicTileLoader(cache, null, ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        val b = backend(decoder = decoder)

        assertNull(loader.loadPageBitmap(b, 2, targetWidthPx = 1000, metrics = null, autoCropBorders = true, splitHalf = SplitHalf.RIGHT))
        assertNull(loader.loadPageBitmap(b, 2, targetWidthPx = 1000, metrics = null, autoCropBorders = false, splitHalf = SplitHalf.LEFT))
        loader.prefetchNeighborsNow(
            backend = b,
            currentPage = 0,
            neighborPages = listOf(1, 2),
            metricsByPage = emptyMap(),
            targetWidthPx = 1000,
            webtoon = false,
            autoCropBorders = true,
        )

        assertTrue(decoder.regionCalls.isEmpty())
        assertEquals(0, cache.entryCount)
        assertEquals(0L, cache.currentBytes)

        // Invalid zero-dimension metrics are likewise never decoded or cached.
        assertNull(loader.loadPageBitmap(b, 2, targetWidthPx = 1000, metrics = metrics(2, 0, 0)))
        assertTrue(decoder.regionCalls.isEmpty())
        assertEquals(0, cache.entryCount)
    }

    @Test
    fun `paged tiles decode once metrics arrive and reload when crops change`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder()
        val loader = ComicTileLoader(cache, null, ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        val b = backend(decoder = decoder)

        assertNull(loader.loadPageBitmap(b, 3, targetWidthPx = 1000, metrics = null))
        assertEquals(0, cache.entryCount)

        val plain = metrics(3, 2000, 1000)
        assertNotNull(loader.loadPageBitmap(b, 3, targetWidthPx = 1000, metrics = plain))
        assertEquals(PageSrcRect(0, 0, 2000, 1000), decoder.regionCalls.single().rect)
        loader.loadPageBitmap(b, 3, targetWidthPx = 1000, metrics = plain)
        assertEquals(1, decoder.regionCalls.size)

        val cropped = metrics(3, 2000, 1000, crop = BorderCropRect(100, 0, 1900, 1000))
        assertNotNull(loader.loadPageBitmap(b, 3, targetWidthPx = 1000, metrics = cropped, autoCropBorders = true))
        assertEquals(PageSrcRect(100, 0, 1900, 1000), decoder.regionCalls.last().rect)
        assertEquals(2, decoder.regionCalls.size)
        assertEquals(2, cache.entryCount)
        val plainKey = loader.pageTileKey(b.bookKey, 3, 1000, plain, false, SplitHalf.FULL)
        assertNotNull(plainKey)
        assertTrue(plainKey.tileWidthPx < 100_000 && plainKey.tileHeightPx < 100_000)
        assertEquals(null, loader.pageTileKey(b.bookKey, 3, 1000, null, false, SplitHalf.FULL))
    }

    @Test
    fun `tile cache keys include source fingerprint for paged and webtoon tiles`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val loader = ComicTileLoader(cache, null, ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        val decoderV1 = FakeDecoder()
        val decoderV2 = FakeDecoder()
        val v1 = backend(decoder = decoderV1, fingerprint = "rev-1")
        val v2 = backend(decoder = decoderV2, fingerprint = "rev-2")
        val m = metrics(3, 2000, 1000)

        assertNotNull(loader.loadPageBitmap(v1, 3, targetWidthPx = 1000, metrics = m))
        assertNotNull(loader.loadPageBitmap(v1, 3, targetWidthPx = 1000, metrics = m))
        assertEquals(1, decoderV1.regionCalls.size, "same fingerprint must hit the tile cache")

        // Replacing the chapter with identical dimensions/mtime-less metrics but a
        // new fingerprint must decode fresh pages instead of serving rev-1 tiles.
        assertNotNull(loader.loadPageBitmap(v2, 3, targetWidthPx = 1000, metrics = m))
        assertEquals(1, decoderV2.regionCalls.size)
        assertEquals(2, cache.entryCount)
        assertEquals(
            "rev-1",
            loader.pageTileKey(v1.bookKey, 3, 1000, m, false, SplitHalf.FULL, fingerprint = v1.fingerprint)?.fingerprint,
        )

        val span = TileSpan(0, 100, 1100, 1)
        val keyV1 = loader.pageTileKey(v1.bookKey, 3, 1000, m, false, SplitHalf.FULL, fingerprint = v1.fingerprint)
        assertNotNull(keyV1)
        assertTrue(keyV1 != keyV1.copy(fingerprint = v2.fingerprint))

        val beforeWebtoonV1 = decoderV1.regionCalls.size
        assertNotNull(loader.loadWebtoonTile(v1, 3, span, cropLeftPx = 0, cropWidthPx = 2000, targetWidthPx = 1000))
        assertNotNull(loader.loadWebtoonTile(v1, 3, span, cropLeftPx = 0, cropWidthPx = 2000, targetWidthPx = 1000))
        assertEquals(beforeWebtoonV1 + 1, decoderV1.regionCalls.size, "same fingerprint webtoon tile must hit the cache")
        val beforeWebtoonV2 = decoderV2.regionCalls.size
        assertNotNull(loader.loadWebtoonTile(v2, 3, span, cropLeftPx = 0, cropWidthPx = 2000, targetWidthPx = 1000))
        assertEquals(
            beforeWebtoonV2 + 1,
            decoderV2.regionCalls.size,
            "webtoon tile under a new fingerprint must decode instead of hitting the old cache entry",
        )
    }

    @Test
    fun `onTrimMemory critical levels keep protected viewport keys and moderate levels trim to half`() {
        val budget = 4L * 1024 * 1024
        val registry = ComicTileCacheRegistry(maxBytes = budget)
        fun key(index: Int) = ComicTileKey("book", index, 0, 100, 100)
        fun fill() {
            registry.clear()
            for (i in 0 until 20) registry.tileCache.put(key(i), ImageBitmap(100, 100))
        }
        val protected = (0 until 3).map(::key).toSet()
        registry.setProtectedKeys(protected)

        for (level in listOf(15, 40, 80)) {
            fill()
            registry.onTrimMemory(level)
            assertEquals(3, registry.tileCache.entryCount)
            protected.forEach { assertNotNull(registry.tileCache.get(it)) }
        }

        for (level in listOf(5, 10, 20)) {
            fill()
            val before = registry.tileCache.currentBytes
            registry.onTrimMemory(level)
            assertTrue(registry.tileCache.currentBytes <= before / 2)
            assertTrue(registry.tileCache.currentBytes <= budget / 2)
            protected.forEach { assertNotNull(registry.tileCache.get(it)) }
        }
    }

    @Test
    fun `loadPageBitmap passes safe sample size for tall webtoon strips`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder()
        val loader = ComicTileLoader(cache, null, ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        val b = backend(decoder = decoder)
        val tallMetrics = metrics(0, 800, 18_000)

        assertNotNull(loader.loadPageBitmap(b, 0, targetWidthPx = 1080, metrics = tallMetrics))
        assertTrue(decoder.regionCalls.last().sampleSize >= 8)
    }

    @Test
    fun `peekWebtoonTile and peekPageBitmap return warm cached bitmaps synchronously`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder()
        val loader = ComicTileLoader(cache, null, ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        val b = backend(decoder = decoder)
        val span = TileSpan(0, 0, 1000, 1)
        val m = metrics(1, 1000, 1500)

        assertNull(loader.peekWebtoonTile(b, 0, span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000))
        val loadedTile = assertNotNull(
            loader.loadWebtoonTile(b, 0, span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000),
        )
        assertTrue(
            loader.peekWebtoonTile(b, 0, span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000) === loadedTile,
        )

        assertNull(loader.peekPageBitmap(b, 1, targetWidthPx = 1000, metrics = m))
        val loadedPage = assertNotNull(loader.loadPageBitmap(b, 1, targetWidthPx = 1000, metrics = m))
        assertTrue(loader.peekPageBitmap(b, 1, targetWidthPx = 1000, metrics = m) === loadedPage)
    }

    @Test
    fun `strip queue caches both halves independently across repeated viewport updates`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder()
        val loader = ComicTileLoader(cache, null, ioDispatcher = Dispatchers.Unconfined)
        val backend = backend(decoder = decoder)
        val page = metrics(0, 2000, 1000)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            repeat(2) {
                for (half in listOf(SplitHalf.RIGHT, SplitHalf.LEFT)) {
                    loader.submitPageBitmap(scope, backend, 0, 1000, page, splitHalf = half)
                    assertNotNull(loader.peekPageBitmap(backend, 0, 1000, page, splitHalf = half))
                }
            }
            assertEquals(listOf(PageSrcRect(1000, 0, 2000, 1000), PageSrcRect(0, 0, 1000, 1000)), decoder.regionCalls.map { it.rect })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `submitWebtoonTile deduplicates overlapping viewport requests and emits ready events`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val decoder = FakeDecoder()
        val loader = ComicTileLoader(cache, null, ioDispatcher = Dispatchers.Unconfined)
        val b = backend(decoder = decoder)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val events = mutableListOf<ComicTileKey>()
            val collector = launch(Dispatchers.Unconfined) {
                loader.tileReadyEvents.take(2).toList(events)
            }
            val span = TileSpan(0, 100, 1100, 1)
            // Overlapping host/lookahead/prefetch requests for the same slice
            // must share one decode and produce one ready event.
            repeat(5) {
                loader.submitWebtoonTile(scope, b, pageIndex = 0, span = span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000)
            }
            loader.submitWebtoonTile(scope, b, pageIndex = 1, span = span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000)
            collector.join()

            assertEquals(2, decoder.regionCalls.size)
            assertEquals(2, events.size)
            assertEquals(0, events[0].pageIndex)
            assertEquals(1, events[1].pageIndex)
            assertNotNull(loader.peekWebtoonTile(b, 0, span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000))
            assertNotNull(loader.peekWebtoonTile(b, 1, span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000))
            Unit
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `cancelling the decode owner does not cancel shared waiters`() = runBlocking {
        val cache = ByteBudgetedTileCache<ComicTileKey, ImageBitmap>(64L * 1024 * 1024) { it.width * it.height * 4L }
        val gate = CompletableDeferred<Unit>()
        val decoder = FakeDecoder().apply { this.gate = gate }
        val loader = ComicTileLoader(cache, null, ioDispatcher = Dispatchers.Unconfined)
        val b = backend(decoder = decoder)
        val span = TileSpan(0, 0, 1000, 1)

        val owner = async(Dispatchers.Unconfined) {
            loader.loadWebtoonTile(b, 0, span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000)
        }
        val waiter = async(Dispatchers.Unconfined) {
            loader.loadWebtoonTile(b, 0, span, cropLeftPx = 0, cropWidthPx = 1000, targetWidthPx = 1000)
        }
        // The owner coroutine (e.g. a superseded neighbor prefetch) dies while
        // the shared decode is gated; the waiter must still receive the tile
        // from the single underlying decode.
        owner.cancel()
        gate.complete(Unit)

        assertNotNull(waiter.await(), "waiter must survive owner cancellation")
        assertEquals(1, decoder.regionCalls.size)
        Unit
    }

    @Test
    fun `visible priority permit is granted ahead of queued margin decodes`() = runBlocking {
        val pool = DecodePermitPool(permits = 1)
        pool.acquire(priority = ComicTileLoader.PRIORITY_MARGIN)
        val margin = async(Dispatchers.Unconfined) { pool.acquire(ComicTileLoader.PRIORITY_MARGIN) }
        val visible = async(Dispatchers.Unconfined) { pool.acquire(ComicTileLoader.PRIORITY_VISIBLE) }

        pool.release()

        assertTrue(visible.isCompleted, "visible tier must win the freed permit")
        assertFalse(margin.isCompleted, "margin tier must keep waiting")
        pool.release()
        visible.await()
        margin.await()
        pool.release()
        Unit
    }
}

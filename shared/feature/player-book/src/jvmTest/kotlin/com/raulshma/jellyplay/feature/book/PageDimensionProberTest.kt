package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PageDimensionProberTest {

    private class InMemoryMetricsRepository : LocalPageMetricsRepository {
        private val rows = mutableListOf<LocalPageMetrics>()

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
        ) = Unit

        override suspend fun deleteForBook(bookKey: String) {
            rows.removeAll { it.bookKey == bookKey }
        }

        override suspend fun deleteForBooks(bookKeys: List<String>) {
            rows.removeAll { it.bookKey in bookKeys }
        }

        override suspend fun evictOldest(keepCount: Int) = Unit

        override suspend fun clear() = rows.clear()
    }

    private class MapPageSource(
        private val entries: Map<Int, ByteArray>,
        override val pageCount: Int = entries.size,
    ) : PageSource {
        override val pageEntryNames: List<String> = (0 until pageCount).map { "page$it.png" }
        override fun readBytes(pageIndex: Int): ByteArray? = entries[pageIndex]
        override fun openEntryStream(pageIndex: Int): InputStream? =
            entries[pageIndex]?.let(::ByteArrayInputStream)
        override fun readComicInfoXml(): ByteArray? = null
        override fun close() = Unit
    }

    private fun imageBytes(format: String, width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try {
            g.color = Color.DARK_GRAY
            g.fillRect(0, 0, width, height)
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        check(ImageIO.write(image, format, out))
        return out.toByteArray()
    }

    private fun metric(bookKey: String, fingerprint: String, pageIndex: Int, w: Int, h: Int) =
        LocalPageMetrics(
            bookKey = bookKey,
            fingerprint = fingerprint,
            pageIndex = pageIndex,
            widthPx = w,
            heightPx = h,
        )

    @Test
    fun `default decoder probes PNG and JPEG headers and skips unreadable entries`() = runTest {
        val repo = InMemoryMetricsRepository()
        val prober = PageDimensionProber(repo, ioDispatcher = UnconfinedTestDispatcher())
        val source = MapPageSource(
            mapOf(
                0 to imageBytes("png", 800, 1200),
                1 to imageBytes("jpg", 640, 960),
                2 to byteArrayOf(1, 2, 3, 4),
            ),
            pageCount = 4,
        )

        val result = prober.probeAll("local:ch1", "fp-a", source)

        assertEquals(listOf(0, 1), result.map { it.pageIndex })
        assertEquals(800 to 1200, result[0].widthPx to result[0].heightPx)
        assertEquals(640 to 960, result[1].widthPx to result[1].heightPx)
        assertEquals(2, repo.getForBook("local:ch1", "fp-a").size)
    }

    @Test
    fun `cached fingerprint rows are skipped and missing pages probed in batches`() = runTest {
        val repo = InMemoryMetricsRepository()
        repo.putAll(
            listOf(
                metric("local:ch2", "fp-1", 0, 100, 200),
                metric("local:ch2", "fp-1", 2, 300, 600),
            ),
        )
        val decodedIndices = CopyOnWriteArrayList<Int>()
        val countingDecoder = ImageBoundsDecoder { stream ->
            val index = stream.read()
            decodedIndices += index
            PageDimensions(index * 10, index * 20)
        }
        val prober = PageDimensionProber(repo, countingDecoder, UnconfinedTestDispatcher())
        val source = MapPageSource((0 until 40).associateWith { byteArrayOf(it.toByte()) })

        val result = prober.probeAll("local:ch2", "fp-1", source)

        assertEquals(40, result.size)
        assertEquals((0 until 40).toList(), result.map { it.pageIndex })
        assertEquals(((0 until 40).toList() - setOf(0, 2)).sorted(), decodedIndices.sorted())
        // Cached rows kept their cached dimensions.
        assertEquals(100, result.first { it.pageIndex == 0 }.widthPx)
        assertEquals(300, result.first { it.pageIndex == 2 }.widthPx)
    }

    @Test
    fun `fingerprint change re-probes every page`() = runTest {
        val repo = InMemoryMetricsRepository()
        repo.putAll((0 until 3).map { metric("local:ch3", "old-fp", it, 100, 200) })
        val decodedIndices = CopyOnWriteArrayList<Int>()
        val decoder = ImageBoundsDecoder { stream ->
            val index = stream.read()
            decodedIndices += index
            PageDimensions(500, 900)
        }
        val prober = PageDimensionProber(repo, decoder, UnconfinedTestDispatcher())

        val result = prober.probeAll("local:ch3", "new-fp", MapPageSource((0 until 3).associateWith { byteArrayOf(it.toByte()) }))

        assertEquals(listOf(0, 1, 2), decodedIndices.sorted())
        assertTrue(result.all { it.fingerprint == "new-fp" && it.widthPx == 500 })
        assertTrue(repo.getForBook("local:ch3", "old-fp").isEmpty(), "stale fingerprint rows must not mix in")
    }

    @Test
    fun `blank keys or empty sources return empty without touching decoder`() = runTest {
        val repo = InMemoryMetricsRepository()
        var calls = 0
        val prober = PageDimensionProber(repo, ImageBoundsDecoder { calls++; PageDimensions(1, 1) }, UnconfinedTestDispatcher())

        assertTrue(prober.probeAll("", "fp", MapPageSource(mapOf(0 to byteArrayOf(1)))).isEmpty())
        assertTrue(prober.probeAll("local:c", "", MapPageSource(mapOf(0 to byteArrayOf(1)))).isEmpty())
        assertTrue(prober.probeAll("local:c", "fp", MapPageSource(emptyMap(), pageCount = 0)).isEmpty())
        assertEquals(0, calls)
    }

    @Test
    fun `suggestsWebtoonAspect uses non-cover median and ignores cover ratio`() {
        val cover = metric("k", "fp", 0, 100, 400)
        val shortPages = (1..5).map { metric("k", "fp", it, 100, 150) }
        assertFalse(PageDimensionProber.suggestsWebtoonAspect(listOf(cover) + shortPages))

        val tallPages = listOf(
            metric("k", "fp", 5, 100, 260),
            metric("k", "fp", 1, 100, 140),
            metric("k", "fp", 3, 100, 220),
            metric("k", "fp", 2, 100, 250),
            metric("k", "fp", 4, 100, 130),
            // Sixth non-cover page is huge but outside the 5-page sample.
            metric("k", "fp", 6, 100, 900),
        )
        assertTrue(PageDimensionProber.suggestsWebtoonAspect(tallPages))

        // Exact threshold median (2.0) is not strictly above threshold.
        val exact = (1..3).map { metric("k", "fp", it, 100, 200) }
        assertFalse(PageDimensionProber.suggestsWebtoonAspect(exact))

        // Only a cover → no non-cover sample → false.
        assertFalse(PageDimensionProber.suggestsWebtoonAspect(listOf(cover)))
    }
}

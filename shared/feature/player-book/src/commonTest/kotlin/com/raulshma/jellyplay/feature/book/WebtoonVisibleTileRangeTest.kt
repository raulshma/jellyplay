package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.ComicInfo
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebtoonVisibleTileRangeTest {

    @Test
    fun `empty or invalid layout yields an empty range`() {
        assertTrue(visibleWebtoonTileRange(emptyList(), 1000, 0, 1000, 0).isEmpty())
        assertTrue(visibleWebtoonTileRange(listOf(0.5f), 0, 0, 1000, 0).isEmpty())
        assertTrue(visibleWebtoonTileRange(listOf(0.5f), -10, 0, 1000, 0).isEmpty())
        assertTrue(visibleWebtoonTileRange(listOf(0.5f), 1000, 500, 400, 0).isEmpty())
    }

    @Test
    fun `intersects only slices inside the visible window`() {
        // width 100, aspect 0.5 => 200px slices at [0,200), [200,400), [400,600).
        val aspects = listOf(0.5f, 0.5f, 0.5f)

        assertEquals(0..0, visibleWebtoonTileRange(aspects, 100, 0, 100, 0))
        assertEquals(1..2, visibleWebtoonTileRange(aspects, 100, 250, 450, 0))
        assertEquals(1..1, visibleWebtoonTileRange(aspects, 100, 250, 350, 0))
        // Touching boundary slices both count as intersecting.
        assertEquals(0..1, visibleWebtoonTileRange(aspects, 100, 200, 200, 0))
        // Entirely before or after the page content.
        assertTrue(visibleWebtoonTileRange(aspects, 100, 700, 800, 0).isEmpty())
    }

    @Test
    fun `margin expands the window symmetrically and clamps negatives`() {
        // width 100, aspect 0.5 => 200px slices at [0,200), [200,400), [400,600).
        val aspects = listOf(0.5f, 0.5f, 0.5f)

        assertEquals(1..1, visibleWebtoonTileRange(aspects, 100, 250, 350, 0))
        // margin 60 => [190, 410] touches all three slices.
        assertEquals(0..2, visibleWebtoonTileRange(aspects, 100, 250, 350, 60))
        // Negative margin behaves like zero rather than shrinking the window.
        assertEquals(1..1, visibleWebtoonTileRange(aspects, 100, 250, 350, -50))
    }

    @Test
    fun `degenerate aspect clamps to avoid infinite slice heights`() {
        val range = visibleWebtoonTileRange(listOf(0f, 0.5f), 100, 0, 100, 0)
        assertEquals(0..0, range)
    }

    @Test
    fun `sampleSizeForRegion clamps tall webtoon pages within safe edge and byte caps`() {
        val tallSample = WebtoonTileMath.sampleSizeForRegion(800, 18_000, targetWidthPx = 1080)
        assertTrue(tallSample >= 8, "expected sampleSize >= 8 for 18000px height, got $tallSample")
        assertTrue((18_000 + tallSample - 1) / tallSample <= WebtoonTileMath.MAX_BITMAP_EDGE_PX)

        assertEquals(1, WebtoonTileMath.sampleSizeForRegion(1000, 1500, targetWidthPx = 1080))

        // 4000x4000x4 = 64 MB > 16 MB; sample 2 => 2000x2000x4 = 16 MB (fits).
        assertEquals(
            2,
            WebtoonTileMath.safeSampleSizeForBounds(
                srcWidthPx = 4000,
                srcHeightPx = 4000,
                requestedSampleSize = 1,
                maxEdgePx = 4095,
                maxBytes = 16L * 1024 * 1024,
            ),
        )
        // With a tighter 8 MB cap, sample 2 (16 MB) still exceeds and raises to 4 (4 MB).
        assertEquals(
            4,
            WebtoonTileMath.safeSampleSizeForBounds(
                srcWidthPx = 4000,
                srcHeightPx = 4000,
                requestedSampleSize = 1,
                maxEdgePx = 4095,
                maxBytes = 8L * 1024 * 1024,
            ),
        )
    }

    @Test
    fun `hoisted decode order prioritizes all visible slices before lookahead slices`() {
        fun session(bookKey: String) = object : ComicRenderSession {
            override val bookKey = bookKey
            override val fingerprint = "fp"
            override val pageCount = 3
            override val regionDecoder: PageRegionDecoder = object : PageRegionDecoder {
                override fun supportsRegionDecode(pageIndex: Int) = true
                override suspend fun decodeRegion(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int) = null
                override suspend fun decodeFullBounded(pageIndex: Int, maxEdge: Int) = null
                override suspend fun decodeSampledArgb(pageIndex: Int, maxEdge: Int) = null
                override fun close() = Unit
            }
            override suspend fun probeMetrics() = emptyList<LocalPageMetrics>()
            override suspend fun readComicInfo(): ComicInfo? = null
            override fun close() = Unit
        }
        fun window(key: String, visible: IntRange, expanded: IntRange) = WebtoonPageWindow(
            pageIndex = key.substringAfterLast('_').toInt(),
            targetSession = session("book"),
            metrics = null,
            cropRect = BorderCropRect(0, 0, 1000, 4000),
            spans = List(6) { TileSpan(it, it * 600, (it + 1) * 600, 1) },
            tileAspects = List(6) { 0.5f },
            isCurrentChapter = true,
            visibleRange = visible,
            expandedRange = expanded,
        )
        val windows = listOf(
            window("webtoon_page_1", 1..2, 0..3),
            window("webtoon_page_2", 0..1, 0..3),
        )
        val order = webtoonDecodeOrder(windows).map { (w, index) -> w.pageIndex to index }

        assertEquals(
            listOf(
                1 to 1,
                1 to 2,
                2 to 0,
                2 to 1,
                1 to 0,
                1 to 3,
                2 to 2,
                2 to 3,
            ),
            order,
        )
    }

    @Test
    fun `page index parses only current-chapter strip keys`() {
        assertEquals(0, webtoonPageIndexFromKey("webtoon_page_0"))
        assertEquals(12, webtoonPageIndexFromKey("webtoon_page_12"))
        // Next-chapter inline items and banners/transitions are not current pages.
        assertNull(webtoonPageIndexFromKey("webtoon_next_page_local:abc_1"))
        assertNull(webtoonPageIndexFromKey("webtoon_previous_chapter"))
        assertNull(webtoonPageIndexFromKey("webtoon_chapter_transition"))
        assertNull(webtoonPageIndexFromKey("webtoon_page_x"))
        assertNull(webtoonPageIndexFromKey(42))
        assertNull(webtoonPageIndexFromKey(null))
    }

    @Test
    fun `current page follows visible keys not head-insertion index drift`() {
        // Regression (Poco pass): the previous-chapter banner inserting at the head
        // shifted firstVisibleItemIndex 0 -> 1 for one frame while headerCount was
        // still 0, so index math reported page 1 and the resume-alignment effect
        // scrollToItem'd to the second page after a seamless promotion to page 0.
        val keysAfterInsert: List<Any?> = listOf("webtoon_previous_chapter", "webtoon_page_0")
        assertEquals(0, webtoonCurrentPage(keysAfterInsert, fallbackPage = 1, maxPage = 1))
        // First visible page key wins when several pages show.
        assertEquals(
            2,
            webtoonCurrentPage(listOf("webtoon_page_2", "webtoon_page_3"), fallbackPage = 0, maxPage = 9),
        )
        // Pre-measure (no keys yet) falls back to index math, clamped to range.
        assertEquals(3, webtoonCurrentPage(emptyList(), fallbackPage = 3, maxPage = 9))
        assertEquals(9, webtoonCurrentPage(emptyList(), fallbackPage = 99, maxPage = 9))
        assertEquals(0, webtoonCurrentPage(emptyList(), fallbackPage = -1, maxPage = 9))
        // Only next-chapter keys visible: current page stays at the fallback.
        assertEquals(
            1,
            webtoonCurrentPage(listOf("webtoon_next_page_local:abc_0"), fallbackPage = 1, maxPage = 2),
        )
    }

    @Test
    fun `visible pages keeps layout order and drops non-page items`() {
        assertEquals(
            listOf(1, 2),
            webtoonVisiblePages(
                listOf(
                    "webtoon_previous_chapter",
                    "webtoon_page_1",
                    "webtoon_page_2",
                    "webtoon_next_page_local:abc_0",
                ),
            ),
        )
        assertTrue(webtoonVisiblePages(listOf("webtoon_chapter_transition")).isEmpty())
        assertTrue(webtoonVisiblePages(emptyList()).isEmpty())
    }

    @Test
    fun `seamless trigger fires only when a next page owns the viewport top`() {
        fun placement(key: String, offset: Int, size: Int) = WebtoonItemPlacement(key, offset, size)
        val next0 = webtoonNextPageKey("local:abc", 0)
        val next1 = webtoonNextPageKey("local:abc", 1)

        // Peeking in at the bottom: no trigger (promotion would yank a screen forward).
        assertNull(seamlessNextTriggerPosition(listOf(placement(next0, 1800, 5000)), viewportStartOffset = 0))
        // Top just reached the viewport start.
        assertEquals(
            WebtoonScrollContinuity(0, 0),
            seamlessNextTriggerPosition(listOf(placement(next0, 0, 5000)), viewportStartOffset = 0),
        )
        // Scrolled deep into the tall page during a fling: exact depth carried.
        assertEquals(
            WebtoonScrollContinuity(0, 2600),
            seamlessNextTriggerPosition(listOf(placement(next0, -2600, 27000)), viewportStartOffset = 0),
        )
        // A later next page owns the top.
        assertEquals(
            WebtoonScrollContinuity(1, 120),
            seamlessNextTriggerPosition(listOf(placement(next1, -120, 4000)), viewportStartOffset = 0),
        )
        // Current-chapter items never trigger.
        assertNull(seamlessNextTriggerPosition(listOf(placement("webtoon_page_2", -100, 5000)), viewportStartOffset = 0))
        // Next page entirely above the viewport does not own the top.
        assertNull(seamlessNextTriggerPosition(listOf(placement(next0, -6000, 5000)), viewportStartOffset = 0))
        // Non-zero viewport start is respected.
        assertEquals(
            WebtoonScrollContinuity(0, 300),
            seamlessNextTriggerPosition(listOf(placement(next0, 700, 9000)), viewportStartOffset = 1000),
        )
        assertNull(seamlessNextTriggerPosition(emptyList(), viewportStartOffset = 0))
    }
}

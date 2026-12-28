package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.AutoSpreadMode
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SplitWidePagesPolicyTest {

    @Test
    fun chapterCardsNeverBecomeSourcePages() {
        val slots = buildPageSlots(
            2, mapOf(0 to page(0, 1500, 700)), ReadingLayout.SINGLE,
            coverOffset = false, splitWidePages = true, direction = ReadingDirection.RTL,
        )
        val pager = ChapterPager(slots.size, previous = true, next = true, showCards = true)
        assertEquals(7, pager.size)
        assertEquals(ChapterPager.Position.OPEN_PREVIOUS, pager.position(0))
        assertEquals(ChapterPager.Position.PREVIOUS_CARD, pager.position(1))
        assertEquals(ChapterPager.Position.NEXT_CARD, pager.position(5))
        assertEquals(ChapterPager.Position.OPEN_NEXT, pager.position(6))
        val readable = (0 until pager.size).filter { pager.position(it) == ChapterPager.Position.PAGE }
        assertEquals(listOf(0, 0, 1), readable.map { firstPageOfSlot(slots, pager.slotIndex(it)) })
        assertEquals(2, pager.pagerIndex(slotIndexForPage(slots, 0)))
        assertEquals(4, pager.pagerIndex(slotIndexForPage(slots, 1)))
    }

    @Test
    fun unavailableChaptersHaveNoHandoffAndHiddenCardsTakeOneSwipe() {
        val standalone = ChapterPager(1, previous = false, next = false, showCards = true)
        assertEquals(1, standalone.size)
        assertEquals(ChapterPager.Position.PAGE, standalone.position(0))
        val first = ChapterPager(2, previous = false, next = true, showCards = false)
        assertEquals(0, first.pagerIndex(0))
        assertEquals(ChapterPager.Position.OPEN_NEXT, first.position(2))
        val last = ChapterPager(2, previous = true, next = false, showCards = false)
        assertEquals(ChapterPager.Position.OPEN_PREVIOUS, last.position(0))
        assertEquals(1, last.pagerIndex(0))
        assertEquals(ChapterPager.Position.PAGE, last.position(last.size - 1))
    }

    private fun page(
        index: Int,
        w: Int = 1000,
        h: Int = 1500,
        crop: BorderCropRect? = null,
    ): LocalPageMetrics = LocalPageMetrics(
        bookKey = "book",
        fingerprint = "fp",
        pageIndex = index,
        widthPx = w,
        heightPx = h,
        cropLeft = crop?.left,
        cropTop = crop?.top,
        cropRight = crop?.right,
        cropBottom = crop?.bottom,
    )

    private fun pagesOf(slots: List<List<VirtualPageSlot>>): List<List<Int>> =
        slots.map { slot -> slot.map { it.pageIndex } }

    @Test
    fun `wide threshold is strict 1 point 2`() {
        assertTrue(isWidePageDimensions(1201, 1000))
        assertFalse(isWidePageDimensions(1200, 1000))
        assertFalse(isWidePageDimensions(1000, 1500))
        assertFalse(isWidePageDimensions(0, 1000))
        assertFalse(isWidePageDimensions(1000, 0))
    }

    @Test
    fun `SINGLE splitWidePages splits wide pages in direction order`() {
        val metrics = mapOf(
            0 to page(0),
            1 to page(1, w = 2400, h = 1500),
            2 to page(2),
        )
        val ltr = buildPageSlots(
            pageCount = 3,
            metricsByPage = metrics,
            layout = ReadingLayout.SINGLE,
            coverOffset = true,
            splitWidePages = true,
            direction = ReadingDirection.LTR,
        )
        assertEquals(
            listOf(
                listOf(VirtualPageSlot(0, SplitHalf.FULL)),
                listOf(VirtualPageSlot(1, SplitHalf.LEFT)),
                listOf(VirtualPageSlot(1, SplitHalf.RIGHT)),
                listOf(VirtualPageSlot(2, SplitHalf.FULL)),
            ),
            ltr,
        )

        val rtl = buildPageSlots(
            pageCount = 3,
            metricsByPage = metrics,
            layout = ReadingLayout.SINGLE,
            coverOffset = true,
            splitWidePages = true,
            direction = ReadingDirection.RTL,
        )
        assertEquals(
            listOf(
                listOf(VirtualPageSlot(0, SplitHalf.FULL)),
                listOf(VirtualPageSlot(1, SplitHalf.RIGHT)),
                listOf(VirtualPageSlot(1, SplitHalf.LEFT)),
                listOf(VirtualPageSlot(2, SplitHalf.FULL)),
            ),
            rtl,
        )
    }

    @Test
    fun `SINGLE with splitWidePages false keeps wide page full`() {
        val slots = buildPageSlots(
            pageCount = 2,
            metricsByPage = mapOf(0 to page(0, 2400, 1500), 1 to page(1)),
            layout = ReadingLayout.SINGLE,
            coverOffset = true,
            splitWidePages = false,
            direction = ReadingDirection.LTR,
        )
        assertEquals(listOf(listOf(0), listOf(1)), pagesOf(slots))
        assertTrue(slots.all { it.size == 1 && it[0].splitHalf == SplitHalf.FULL })
    }

    @Test
    fun `DOUBLE wide pages always get their own full spread slot`() {
        val metrics = mapOf(
            0 to page(0),
            1 to page(1, w = 3000, h = 1500),
            2 to page(2),
            3 to page(3),
            4 to page(4),
        )
        for (splitFlag in listOf(true, false)) {
            val slots = buildPageSlots(
                pageCount = 5,
                metricsByPage = metrics,
                layout = ReadingLayout.DOUBLE,
                coverOffset = true,
                splitWidePages = splitFlag,
                direction = ReadingDirection.RTL,
            )
            assertEquals(listOf(listOf(0), listOf(1), listOf(2, 3), listOf(4)), pagesOf(slots))
            assertTrue(slots.all { it.all { cell -> cell.splitHalf == SplitHalf.FULL } })
        }
    }

    @Test
    fun `DOUBLE wide breaks non-wide run and pairs restart cleanly`() {
        val metrics = mapOf(
            0 to page(0),
            1 to page(1),
            2 to page(2, w = 3000, h = 1500),
            3 to page(3),
            4 to page(4),
            5 to page(5),
        )
        val coverOffsetTrue = buildPageSlots(6, metrics, ReadingLayout.DOUBLE, true, true, ReadingDirection.LTR)
        assertEquals(listOf(listOf(0), listOf(1), listOf(2), listOf(3, 4), listOf(5)), pagesOf(coverOffsetTrue))

        val coverOffsetFalse = buildPageSlots(6, metrics, ReadingLayout.DOUBLE, false, true, ReadingDirection.LTR)
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3, 4), listOf(5)), pagesOf(coverOffsetFalse))
    }

    @Test
    fun `no wide pages matches SpreadSlots for coverOffset true and false`() {
        val metrics = (0 until 10).associateWith { page(it) }
        for (pageCount in 1..8) {
            for (coverOffset in listOf(true, false)) {
                val slots = buildPageSlots(pageCount, metrics, ReadingLayout.DOUBLE, coverOffset, true, ReadingDirection.LTR)
                assertEquals(SpreadSlots.slotCount(pageCount, ReadingLayout.DOUBLE, coverOffset), slots.size)
                for (slot in slots.indices) {
                    assertEquals(
                        SpreadSlots.pagesOfSlot(slot, pageCount, ReadingLayout.DOUBLE, coverOffset),
                        pagesOf(listOf(slots[slot]))[0],
                    )
                }
            }
        }
    }

    @Test
    fun `empty and zero pageCount produce empty slots`() {
        assertTrue(buildPageSlots(0, emptyMap(), ReadingLayout.DOUBLE, true, true, ReadingDirection.LTR).isEmpty())
        assertTrue(buildPageSlots(-3, emptyMap(), ReadingLayout.SINGLE, true, true, ReadingDirection.LTR).isEmpty())
        assertEquals(0, slotIndexForPage(emptyList(), 0))
        assertEquals(0, firstPageOfSlot(emptyList(), 0))
    }

    @Test
    fun `slot helpers map pages and clamp out of range`() {
        val slots = buildPageSlots(
            pageCount = 2,
            metricsByPage = mapOf(1 to page(1, 3000, 1500)),
            layout = ReadingLayout.SINGLE,
            coverOffset = true,
            splitWidePages = true,
            direction = ReadingDirection.LTR,
        )
        assertEquals(0, slotIndexForPage(slots, 0))
        assertEquals(1, slotIndexForPage(slots, 1))
        assertEquals(2, slotIndexForPage(slots, 2))
        assertEquals(0, firstPageOfSlot(slots, 99))
        assertEquals(1, firstPageOfSlot(slots, 1))
        assertEquals(1, firstPageOfSlot(slots, 2))
    }

    @Test
    fun `cached crop dimensions drive wide detection and can be disabled`() {
        val tallWithWideCrop = page(0, w = 2000, h = 3000, crop = BorderCropRect(0, 0, 2000, 1200))
        val metrics = mapOf(0 to tallWithWideCrop)

        val croppedSlots = buildPageSlots(1, metrics, ReadingLayout.SINGLE, true, true, ReadingDirection.LTR)
        assertEquals(2, croppedSlots.size)

        val uncroppedSlots = buildPageSlots(
            1,
            metrics.withCropsEnabled(false),
            ReadingLayout.SINGLE,
            true,
            true,
            ReadingDirection.LTR,
        )
        assertEquals(1, uncroppedSlots.size)

        val invalidCrop = page(0, w = 2000, h = 3000, crop = BorderCropRect(0, 0, 5000, 1000))
        assertEquals(BorderCropRect(0, 0, 2000, 3000), invalidCrop.effectiveCropRect())
    }

    @Test
    fun `effectiveLayout follows autoSpread rules`() {
        assertEquals(
            ReadingLayout.SINGLE,
            effectiveLayout(AutoSpreadMode.OFF, ReadingLayout.SINGLE, isLandscape = true, isExpanded = true),
        )
        assertEquals(
            ReadingLayout.SINGLE,
            effectiveLayout(AutoSpreadMode.OFF, ReadingLayout.SINGLE, isLandscape = true, isExpanded = false),
        )
        assertEquals(
            ReadingLayout.DOUBLE,
            effectiveLayout(AutoSpreadMode.ALWAYS, ReadingLayout.SINGLE, isLandscape = false, isExpanded = false),
        )
        assertEquals(
            ReadingLayout.DOUBLE,
            effectiveLayout(AutoSpreadMode.LANDSCAPE_ONLY, ReadingLayout.SINGLE, isLandscape = true, isExpanded = false),
        )
        assertEquals(
            ReadingLayout.DOUBLE,
            effectiveLayout(AutoSpreadMode.LANDSCAPE_ONLY, ReadingLayout.SINGLE, isLandscape = false, isExpanded = true),
        )
        assertEquals(
            ReadingLayout.SINGLE,
            effectiveLayout(AutoSpreadMode.LANDSCAPE_ONLY, ReadingLayout.SINGLE, isLandscape = false, isExpanded = false),
        )
    }
}

package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.AutoSpreadMode
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.model.LocalPageMetrics

/** Width / height ratio above which a page counts as a landscape spread scan (ADR-0027 §5.4). */
internal const val WIDE_PAGE_ASPECT_RATIO: Double = 1.2

internal enum class SplitHalf { FULL, LEFT, RIGHT }

/** One render cell inside a pager slot; [pageIndex] is the source page it draws from. */
internal data class VirtualPageSlot(
    val pageIndex: Int,
    val splitHalf: SplitHalf = SplitHalf.FULL,
)

/** Effective (possibly border-cropped) bounds of a page in intrinsic source pixels. */
internal fun LocalPageMetrics.effectiveCropRect(): BorderCropRect {
    val l = cropLeft
    val t = cropTop
    val r = cropRight
    val b = cropBottom
    if (l != null && t != null && r != null && b != null &&
        l >= 0 && t >= 0 && r > l && b > t && r <= widthPx && b <= heightPx
    ) {
        return BorderCropRect(l, t, r, b)
    }
    return BorderCropRect(0, 0, widthPx, heightPx)
}

/** Strips cached crop rects from metrics when auto-crop is disabled for the session. */
internal fun Map<Int, LocalPageMetrics>.withCropsEnabled(enabled: Boolean): Map<Int, LocalPageMetrics> =
    if (enabled) this
    else mapValues { (_, m) -> m.copy(cropLeft = null, cropTop = null, cropRight = null, cropBottom = null) }

internal fun isWidePageDimensions(widthPx: Int, heightPx: Int): Boolean =
    widthPx > 0 && heightPx > 0 && widthPx.toDouble() / heightPx.toDouble() > WIDE_PAGE_ASPECT_RATIO

/**
 * Builds virtual pager slots (outer = swipe/scroll positions, inner = 1 or 2
 * cells ordered lead → trailing in reading direction).
 *
 * - `SINGLE` + `splitWidePages` + wide page → two 1-page half slots (`RIGHT`
 *   then `LEFT` in RTL; `LEFT` then `RIGHT` in LTR).
 * - `DOUBLE` + wide page (unconditional — ADR-0027 §5.4) → its own full-width
 *   1-item slot spanning the whole spread, never half a spread.
 * - Non-wide runs in `DOUBLE` pair adjacent pages; with `coverOffset = true`
 *   page 0 renders alone first, with `false` pairing starts at page 0.
 *
 * Wide checks read the effective (cropped) dimensions from [metricsByPage] when
 * a valid non-null crop rect is cached, else full intrinsic `widthPx`/`heightPx`.
 * Call [withCropsEnabled] on [metricsByPage] when auto-crop is toggled off.
 */
internal fun buildPageSlots(
    pageCount: Int,
    metricsByPage: Map<Int, LocalPageMetrics>,
    layout: ReadingLayout,
    coverOffset: Boolean,
    splitWidePages: Boolean,
    direction: ReadingDirection,
    reverseSplit: Boolean = false,
): List<List<VirtualPageSlot>> {
    if (pageCount <= 0) return emptyList()
    val wide = BooleanArray(pageCount) { index ->
        val m = metricsByPage[index]
        if (m != null) {
            val crop = m.effectiveCropRect()
            isWidePageDimensions(crop.width, crop.height)
        } else {
            false
        }
    }

    if (layout == ReadingLayout.SINGLE) {
        val slots = ArrayList<List<VirtualPageSlot>>(pageCount)
        for (p in 0 until pageCount) {
            if (splitWidePages && wide[p]) {
                val firstHalf = if ((direction == ReadingDirection.RTL) != reverseSplit) SplitHalf.RIGHT else SplitHalf.LEFT
                val secondHalf = if ((direction == ReadingDirection.RTL) != reverseSplit) SplitHalf.LEFT else SplitHalf.RIGHT
                slots.add(listOf(VirtualPageSlot(p, firstHalf)))
                slots.add(listOf(VirtualPageSlot(p, secondHalf)))
            } else {
                slots.add(listOf(VirtualPageSlot(p, SplitHalf.FULL)))
            }
        }
        return slots
    }

    val slots = ArrayList<List<VirtualPageSlot>>()
    var index = 0
    while (index < pageCount) {
        if (wide[index]) {
            slots.add(listOf(VirtualPageSlot(index, SplitHalf.FULL)))
            index++
            continue
        }
        val runEnd = run {
            var end = index
            while (end < pageCount && !wide[end]) end++
            end
        }
        var cursor = index
        if (coverOffset && cursor == 0) {
            slots.add(listOf(VirtualPageSlot(0, SplitHalf.FULL)))
            cursor++
        }
        while (cursor < runEnd) {
            val lead = VirtualPageSlot(cursor, SplitHalf.FULL)
            val trailing = cursor + 1
            if (trailing < runEnd) {
                slots.add(listOf(lead, VirtualPageSlot(trailing, SplitHalf.FULL)))
                cursor += 2
            } else {
                slots.add(listOf(lead))
                cursor++
            }
        }
        index = runEnd
    }
    return slots
}

/** Pager slot index that renders [page] (nearest preceding slot when [page] is out of range). */
internal fun slotIndexForPage(slots: List<List<VirtualPageSlot>>, page: Int): Int {
    if (slots.isEmpty()) return 0
    slots.forEachIndexed { slotIndex, cells ->
        if (cells.any { it.pageIndex == page }) return slotIndex
    }
    for (slotIndex in slots.indices.reversed()) {
        val first = slots[slotIndex].firstOrNull()?.pageIndex ?: continue
        if (first <= page) return slotIndex
    }
    return 0
}

internal fun firstPageOfSlot(slots: List<List<VirtualPageSlot>>, slot: Int): Int =
    slots.getOrNull(slot)?.firstOrNull()?.pageIndex ?: 0

/**
 * Pure auto-spread resolution (ADR-0027 §5.4). Explicit user Single/Double
 * choices pin `autoSpread = OFF` on the active profile so they are never
 * clobbered by rotation.
 */
internal fun effectiveLayout(
    autoSpread: AutoSpreadMode,
    userLayout: ReadingLayout,
    isLandscape: Boolean,
    isExpanded: Boolean,
): ReadingLayout = when (autoSpread) {
    AutoSpreadMode.OFF -> userLayout
    AutoSpreadMode.ALWAYS -> ReadingLayout.DOUBLE
    AutoSpreadMode.LANDSCAPE_ONLY -> if (isLandscape || isExpanded) ReadingLayout.DOUBLE else ReadingLayout.SINGLE
}


/** Chapter controls occupy pager positions, but never have a source page or progress value. */
internal data class ChapterPager(
    val pageSlots: Int,
    val previous: Boolean,
    val next: Boolean,
    val showCards: Boolean,
) {
    enum class Position { OPEN_PREVIOUS, PREVIOUS_CARD, PAGE, NEXT_CARD, OPEN_NEXT }

    private val depth = if (showCards) 2 else 1
    private val first = if (previous) depth else 0
    private val end = first + pageSlots
    val size = end + if (next) depth else 0

    fun pagerIndex(slot: Int): Int = first + slot
    fun slotIndex(index: Int): Int = index - first

    fun position(index: Int): Position {
        require(index in 0 until size)
        return when {
            index in first until end -> Position.PAGE
            index < first -> if (index == 0) Position.OPEN_PREVIOUS else Position.PREVIOUS_CARD
            else -> if (index == size - 1) Position.OPEN_NEXT else Position.NEXT_CARD
        }
    }
}

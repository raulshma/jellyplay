package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout

/**
 * Pure page↔slot mapping for the paged reader's double-page (spread) mode.
 *
 * Slots are what the pager steps through; pages stay the universal currency —
 * progress ticks, bookmarks and TOC/page jumps remain page-indexed and the
 * mapping happens only at the pager boundary. With [coverOffset] `true` (the
 * jellyfin-web / standard manga convention): page 0 renders alone, then pages
 * pair up (1,2), (3,4), …; with [coverOffset] `false` pairing starts at page 0
 * — (0,1), (2,3), …. In SINGLE mode every page is its own slot and all
 * functions degenerate to the identity, so callers can use them unconditionally.
 * These mappings apply to plain (non-wide-split) slots; wide-page aware slots
 * are built by [buildPageSlots] in `SplitWidePagesPolicy.kt`.
 */
object SpreadSlots {

    /** Number of pager slots for [pageCount] pages under [layout]. */
    fun slotCount(
        pageCount: Int,
        layout: ReadingLayout,
        coverOffset: Boolean = true,
    ): Int = when (layout) {
        ReadingLayout.SINGLE -> pageCount.coerceAtLeast(0)
        ReadingLayout.DOUBLE ->
            if (pageCount <= 0) 0
            else if (coverOffset) 1 + pageCount / 2
            else (pageCount + 1) / 2
    }

    /** The first page shown in [slot] (the slot's lead page). */
    fun firstPageOfSlot(
        slot: Int,
        pageCount: Int,
        layout: ReadingLayout,
        coverOffset: Boolean = true,
    ): Int = when (layout) {
        ReadingLayout.SINGLE -> slot.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        ReadingLayout.DOUBLE -> {
            val slots = slotCount(pageCount, layout, coverOffset)
            val clamped = slot.coerceIn(0, (slots - 1).coerceAtLeast(0))
            if (coverOffset && clamped > 0) clamped * 2 - 1 else clamped * 2
        }
    }

    /** The pages rendered in [slot] — one or two page indices, in lead→trailing order. */
    fun pagesOfSlot(
        slot: Int,
        pageCount: Int,
        layout: ReadingLayout,
        coverOffset: Boolean = true,
    ): List<Int> = when (layout) {
        ReadingLayout.SINGLE -> {
            if (slot in 0 until pageCount) listOf(slot) else emptyList()
        }
        ReadingLayout.DOUBLE -> {
            val slots = slotCount(pageCount, layout, coverOffset)
            if (slot !in 0 until slots) return emptyList()
            val lead = firstPageOfSlot(slot, pageCount, layout, coverOffset)
            val trailing = lead + 1
            if (coverOffset && slot == 0) listOf(0)
            else if (trailing < pageCount) listOf(lead, trailing)
            else listOf(lead)
        }
    }

    /** The slot [page] lives in. */
    fun slotForPage(
        page: Int,
        pageCount: Int,
        layout: ReadingLayout,
        coverOffset: Boolean = true,
    ): Int = when (layout) {
        ReadingLayout.SINGLE -> page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        ReadingLayout.DOUBLE -> when {
            pageCount <= 0 || page <= 0 -> 0
            !coverOffset -> page / 2
            else -> (page + (page and 1)) / 2
        }
    }
}

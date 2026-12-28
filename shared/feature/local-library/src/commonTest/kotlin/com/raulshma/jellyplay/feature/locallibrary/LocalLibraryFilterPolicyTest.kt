package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.model.BookProgressPolicy
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalSeries
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalLibraryFilterPolicyTest {

    private fun series(
        id: String,
        title: String = id,
        rootId: String = "root-1",
        authors: String? = null,
        sourceName: String? = null,
        chapterCount: Int = 10,
        unreadCount: Int = 10,
        missing: Boolean = false,
        lastReadAtMs: Long? = null,
        lastReadChapterId: String? = null,
    ) = LocalSeries(
        id = id,
        rootId = rootId,
        relativePath = title,
        sourceName = sourceName,
        title = title,
        authors = authors,
        coverCacheKey = null,
        lastReadAtMs = lastReadAtMs,
        lastReadChapterId = lastReadChapterId,
        missing = missing,
        unreadCount = unreadCount,
        chapterCount = chapterCount,
    )

    private fun chapter(
        id: String,
        seriesId: String = "s1",
        sortOrder: Int = 0,
        rawFileName: String = "$id.cbz",
        format: LocalEntryFormat = LocalEntryFormat.CBZ,
        pageCount: Int = 10,
        positionTicks: Long = 0L,
        isRead: Boolean = false,
        missing: Boolean = false,
        volumeNumber: Double? = null,
        chapterNumber: Double? = null,
    ) = LocalChapter(
        id = id,
        seriesId = seriesId,
        relativePath = rawFileName,
        documentUri = "content://fake/$id",
        format = format,
        rawFileName = rawFileName,
        displayTitle = id,
        volumeNumber = volumeNumber,
        chapterNumber = chapterNumber,
        sortOrder = sortOrder,
        pageCount = pageCount,
        positionTicks = positionTicks,
        isRead = isRead,
        missing = missing,
    )

    @Test
    fun statusBuckets_partitionPresentNonEmptySeries_andKeepMissingOnlyInAll() {
        val unread = series("unread", chapterCount = 4, unreadCount = 4)
        val inProgress = series("inProgress", chapterCount = 4, unreadCount = 2)
        val completed = series("completed", chapterCount = 4, unreadCount = 0)
        val empty = series("empty", chapterCount = 0, unreadCount = 0)
        val missingPartial = series("missingPartial", chapterCount = 4, unreadCount = 1, missing = true)
        val missingCompleted = series("missingCompleted", chapterCount = 4, unreadCount = 0, missing = true)
        val all = listOf(unread, inProgress, completed, empty, missingPartial, missingCompleted)

        fun ids(filter: LocalReadingStatusFilter) =
            LocalLibraryFilterPolicy.filterAndSortSeries(
                all,
                LocalLibraryQuery(statusFilter = filter),
            ).map { it.id }.toSet()

        val allIds = ids(LocalReadingStatusFilter.ALL)
        val unreadIds = ids(LocalReadingStatusFilter.UNREAD)
        val inProgressIds = ids(LocalReadingStatusFilter.IN_PROGRESS)
        val completedIds = ids(LocalReadingStatusFilter.COMPLETED)

        assertEquals(all.map { it.id }.toSet(), allIds)
        assertEquals(setOf("unread"), unreadIds)
        assertEquals(setOf("inProgress"), inProgressIds)
        assertEquals(setOf("completed"), completedIds)

        assertTrue((unreadIds intersect inProgressIds).isEmpty())
        assertTrue((unreadIds intersect completedIds).isEmpty())
        assertTrue((inProgressIds intersect completedIds).isEmpty())
        assertEquals(setOf("unread", "inProgress", "completed"), unreadIds + inProgressIds + completedIds)
        assertTrue((unreadIds + inProgressIds + completedIds).isSubsetOf(allIds))
    }

    private fun Set<String>.isSubsetOf(other: Set<String>): Boolean = all { it in other }

    @Test
    fun search_matchesTitleAndAuthors_caseInsensitivelyAndTrimmed() {
        val items = listOf(
            series("a", title = "One Piece", authors = "Eiichiro Oda"),
            series("b", title = "Berserk", authors = "Kentaro Miura"),
            series("c", title = "Solo Leveling", authors = null),
        )

        val byTitle = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(searchText = "  ONE pIeCe  "),
        )
        assertEquals(listOf("a"), byTitle.map { it.id })

        val byAuthor = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(searchText = "miura"),
        )
        assertEquals(listOf("b"), byAuthor.map { it.id })

        val blank = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(searchText = "   "),
        )
        assertEquals(3, blank.size)
    }

    @Test
    fun sourceFilter_requiresExactSource_andCombinesWithStatusAndSearch() {
        val items = listOf(
            series("a", title = "Alpha", sourceName = "MangaPlus", unreadCount = 5, chapterCount = 5),
            series("b", title = "Alpha Beta", sourceName = "Webtoon", unreadCount = 5, chapterCount = 5),
            series("c", title = "Alpha Gamma", sourceName = null, unreadCount = 5, chapterCount = 5),
            series("d", title = "Other", sourceName = "MangaPlus", unreadCount = 5, chapterCount = 5),
        )

        val sourceOnly = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(sourceFilter = "MangaPlus"),
        )
        assertEquals(setOf("a", "d"), sourceOnly.map { it.id }.toSet())

        val combined = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(
                searchText = "alpha",
                statusFilter = LocalReadingStatusFilter.UNREAD,
                sourceFilter = "MangaPlus",
            ),
        )
        assertEquals(listOf("a"), combined.map { it.id })
    }

    @Test
    fun sort_title_isCaseInsensitiveWithDeterministicTiebreak() {
        val items = listOf(
            series("b", title = "beta"),
            series("c", title = "Alpha"),
            series("a", title = "alpha"),
            series("d", title = "Gamma"),
        )
        val sorted = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(sort = LocalLibrarySort.TITLE),
        )
        assertEquals(listOf("c", "a", "b", "d"), sorted.map { it.id })
    }

    @Test
    fun sort_recentlyRead_ordersDescendingWithNullsLastAndTitleTiebreak() {
        val items = listOf(
            series("never", title = "Never", lastReadAtMs = null),
            series("old", title = "Old", lastReadAtMs = 100L),
            series("tieB", title = "Beta", lastReadAtMs = 300L),
            series("tieA", title = "Alpha", lastReadAtMs = 300L),
            series("mid", title = "Mid", lastReadAtMs = 200L),
        )
        val sorted = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(sort = LocalLibrarySort.RECENTLY_READ),
        )
        assertEquals(listOf("tieA", "tieB", "mid", "old", "never"), sorted.map { it.id })
    }

    @Test
    fun sort_recentlyAdded_usesRootAddedAtMsFromQuery() {
        val items = listOf(
            series("r1Series", rootId = "r1", title = "One"),
            series("r3Series", rootId = "r3", title = "Three"),
            series("r2Series", rootId = "r2", title = "Two"),
            series("unknownRoot", rootId = "unknown", title = "Unknown"),
        )
        val sorted = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(
                sort = LocalLibrarySort.RECENTLY_ADDED,
                rootAddedAtMs = mapOf("r1" to 100L, "r2" to 200L, "r3" to 300L),
            ),
        )
        assertEquals(listOf("r3Series", "r2Series", "r1Series", "unknownRoot"), sorted.map { it.id })
    }

    @Test
    fun sort_unreadCount_ordersByUnreadDescendingThenTitle() {
        val items = listOf(
            series("few", title = "Few", unreadCount = 1),
            series("manyB", title = "Beta", unreadCount = 20),
            series("manyA", title = "Alpha", unreadCount = 20),
            series("none", title = "None", unreadCount = 0),
        )
        val sorted = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(sort = LocalLibrarySort.UNREAD_COUNT),
        )
        assertEquals(listOf("manyA", "manyB", "few", "none"), sorted.map { it.id })
    }

    @Test
    fun continueReading_excludesUnreadOnlyAndCompletedAndMissing_ordersAndCaps() {
        val items = listOf(
            series("neverRead", lastReadAtMs = null, unreadCount = 10),
            series("allRead", lastReadAtMs = 500L, unreadCount = 0),
            series("missing", lastReadAtMs = 600L, unreadCount = 5, missing = true),
            series("older", title = "Older", lastReadAtMs = 100L, unreadCount = 5),
            series("newerTieB", title = "Beta", lastReadAtMs = 400L, unreadCount = 5),
            series("newerTieA", title = "Alpha", lastReadAtMs = 400L, unreadCount = 5),
        )
        val result = LocalLibraryFilterPolicy.continueReadingItems(items)
        assertEquals(listOf("newerTieA", "newerTieB", "older"), result.map { it.id })

        assertTrue(LocalLibraryFilterPolicy.continueReadingItems(items, limit = 0).isEmpty())
        assertTrue(LocalLibraryFilterPolicy.continueReadingItems(items, limit = -3).isEmpty())
        assertEquals(1, LocalLibraryFilterPolicy.continueReadingItems(items, limit = 1).size)

        val many = (1..20).map { index ->
            series("s$index", title = "Series $index", lastReadAtMs = index.toLong(), unreadCount = 3)
        }
        assertEquals(12, LocalLibraryFilterPolicy.continueReadingItems(many).size)
    }

    @Test
    fun availableSources_trimsDropsBlankExcludesMissingAndDeduplicates() {
        val items = listOf(
            series("1", sourceName = "  Zeta  "),
            series("2", sourceName = "alpha"),
            series("3", sourceName = "Alpha"),
            series("4", sourceName = "   "),
            series("5", sourceName = null),
            series("6", sourceName = "MissingOnly", missing = true),
        )
        val sources = LocalLibraryFilterPolicy.availableSources(items)
        assertEquals(listOf("alpha", "Zeta"), sources)
    }

    @Test
    fun nextChapterToRead_prioritizesUnreadLastReadChapter_inNarrativeOrder() {
        val target = series("s1", lastReadChapterId = "c2")
        val descInput = listOf(
            chapter("c3", sortOrder = 3),
            chapter("c2", sortOrder = 2, isRead = false),
            chapter("c1", sortOrder = 1, isRead = false),
        )
        val next = LocalLibraryFilterPolicy.nextChapterToRead(target, descInput)
        assertEquals("c2", next?.id)
    }

    @Test
    fun nextChapterToRead_fallsBackToFirstUnreadThenFirstPresent() {
        val chapters = listOf(
            chapter("c3", sortOrder = 3, isRead = false),
            chapter("c1", sortOrder = 1, isRead = true),
            chapter("c2", sortOrder = 2, isRead = false),
        )
        val lastReadAlreadyRead = series("s1", lastReadChapterId = "c1")
        assertEquals("c2", LocalLibraryFilterPolicy.nextChapterToRead(lastReadAlreadyRead, chapters)?.id)

        val lastReadMissing = series("s1", lastReadChapterId = "gone")
        assertEquals("c2", LocalLibraryFilterPolicy.nextChapterToRead(lastReadMissing, chapters)?.id)

        val allRead = listOf(
            chapter("c2", sortOrder = 2, isRead = true),
            chapter("c1", sortOrder = 1, isRead = true),
            chapter("c0Missing", sortOrder = 0, isRead = true, missing = true),
        )
        assertEquals("c1", LocalLibraryFilterPolicy.nextChapterToRead(series("s1"), allRead)?.id)

        val allMissing = listOf(chapter("m1", missing = true))
        assertNull(LocalLibraryFilterPolicy.nextChapterToRead(series("s1"), allMissing))
        assertNull(LocalLibraryFilterPolicy.nextChapterToRead(series("s1"), emptyList()))
    }

    @Test
    fun nextChapterToRead_breaksEqualSortOrderByRawFileName() {
        val chapters = listOf(
            chapter("b", sortOrder = 1, rawFileName = "b.cbz"),
            chapter("a", sortOrder = 1, rawFileName = "a.cbz"),
        )
        assertEquals("a", LocalLibraryFilterPolicy.nextChapterToRead(series("s1"), chapters)?.id)
    }

    @Test
    fun cb7CbtAndRawDirFormats_areReadableAndEligibleNextChaptersWithPageProgress() {
        val chapters = listOf(
            chapter("cb7", sortOrder = 1, format = LocalEntryFormat.CB7, rawFileName = "a.cb7", pageCount = 20, positionTicks = BookProgressPolicy.pageToTicks(5)),
            chapter("cbt", sortOrder = 2, format = LocalEntryFormat.CBT, rawFileName = "b.cbt", pageCount = 20, positionTicks = BookProgressPolicy.pageToTicks(10)),
            chapter("raw", sortOrder = 3, format = LocalEntryFormat.RAW_DIR, rawFileName = "raw", pageCount = 20, positionTicks = BookProgressPolicy.pageToTicks(15)),
        )
        for (ch in chapters) {
            assertTrue(ch.format.isReadable, "${ch.format} must be readable")
        }
        assertEquals("cb7", LocalLibraryFilterPolicy.nextChapterToRead(series("s1"), chapters)?.id)
        assertEquals(0.25f, LocalLibraryFilterPolicy.chapterProgressFraction(chapters[0]))
        assertEquals(0.5f, LocalLibraryFilterPolicy.chapterProgressFraction(chapters[1]))
        assertEquals(0.75f, LocalLibraryFilterPolicy.chapterProgressFraction(chapters[2]))
    }

    @Test
    fun chapterProgressFraction_handlesReadPageAndPercentTicksAndBounds() {
        val readChapter = chapter("r", isRead = true, pageCount = 10, positionTicks = 0L)
        assertEquals(1f, LocalLibraryFilterPolicy.chapterProgressFraction(readChapter))

        val pageChapter = chapter(
            "p",
            format = LocalEntryFormat.CBZ,
            pageCount = 10,
            positionTicks = BookProgressPolicy.pageToTicks(4),
        )
        assertTrue(abs(LocalLibraryFilterPolicy.chapterProgressFraction(pageChapter) - 0.4f) < 0.0001f)

        val zeroPages = chapter("z", format = LocalEntryFormat.PDF, pageCount = 0, positionTicks = 50_000L)
        assertEquals(0f, LocalLibraryFilterPolicy.chapterProgressFraction(zeroPages))

        val overshootPages = chapter("o", format = LocalEntryFormat.CBR, pageCount = 10, positionTicks = 500_000L)
        assertEquals(1f, LocalLibraryFilterPolicy.chapterProgressFraction(overshootPages))

        val epub = chapter(
            "e",
            format = LocalEntryFormat.EPUB,
            positionTicks = BookProgressPolicy.percentToTicks(0.5),
        )
        assertTrue(abs(LocalLibraryFilterPolicy.chapterProgressFraction(epub) - 0.5f) < 0.0001f)
    }

    @Test
    fun seriesReadFraction_computesFromUnreadAndChapterCounts() {
        assertEquals(0f, LocalLibraryFilterPolicy.seriesReadFraction(series("e", chapterCount = 0, unreadCount = 0)))
        val threeQuarters = series("q", chapterCount = 4, unreadCount = 1)
        assertTrue(abs(LocalLibraryFilterPolicy.seriesReadFraction(threeQuarters) - 0.75f) < 0.0001f)
        assertEquals(1f, LocalLibraryFilterPolicy.seriesReadFraction(series("done", chapterCount = 4, unreadCount = 0)))
    }

    @Test
    fun formatDecimalCompact_stripsTrailingZeroOnWholeNumbers() {
        assertEquals("1", LocalLibraryFilterPolicy.formatDecimalCompact(1.0))
        assertEquals("1.5", LocalLibraryFilterPolicy.formatDecimalCompact(1.5))
        assertEquals("12", LocalLibraryFilterPolicy.formatDecimalCompact(12.0))
        assertEquals("0", LocalLibraryFilterPolicy.formatDecimalCompact(0.0))
    }

    @Test
    fun continueChapterLabel_formatsNumberOrNullWhenUnknown() {
        assertEquals("12", LocalLibraryFilterPolicy.continueChapterLabel(chapter("c12", chapterNumber = 12.0)))
        assertEquals("1.5", LocalLibraryFilterPolicy.continueChapterLabel(chapter("c15", chapterNumber = 1.5)))
        assertEquals(null, LocalLibraryFilterPolicy.continueChapterLabel(chapter("cn", chapterNumber = null)))
        assertEquals(null, LocalLibraryFilterPolicy.continueChapterLabel(null))
    }

    @Test
    fun statusCounts_scopedToSearchAndSource_ignoresStatus_missingOnlyInAll() {
        val items = listOf(
            series("a", title = "Alpha", sourceName = "MangaPlus", chapterCount = 4, unreadCount = 4),
            series("b", title = "Beta", sourceName = "MangaPlus", chapterCount = 4, unreadCount = 2),
            series("c", title = "Gamma", sourceName = "MangaPlus", chapterCount = 4, unreadCount = 0),
            series("d", title = "Delta", sourceName = "MangaPlus", chapterCount = 4, unreadCount = 4, missing = true),
            series("e", title = "Alpha Webtoon", sourceName = "Webtoon", chapterCount = 4, unreadCount = 4),
        )
        val counts = LocalLibraryFilterPolicy.statusCounts(
            items,
            LocalLibraryQuery(sourceFilter = "MangaPlus", statusFilter = LocalReadingStatusFilter.UNREAD),
        )
        assertEquals(4, counts[LocalReadingStatusFilter.ALL])
        assertEquals(1, counts[LocalReadingStatusFilter.UNREAD])
        assertEquals(1, counts[LocalReadingStatusFilter.IN_PROGRESS])
        assertEquals(1, counts[LocalReadingStatusFilter.COMPLETED])

        val searched = LocalLibraryFilterPolicy.statusCounts(
            items,
            LocalLibraryQuery(searchText = "alpha", sourceFilter = "MangaPlus"),
        )
        assertEquals(1, searched[LocalReadingStatusFilter.ALL])
        assertEquals(1, searched[LocalReadingStatusFilter.UNREAD])
        assertEquals(0, searched[LocalReadingStatusFilter.IN_PROGRESS])
        assertEquals(0, searched[LocalReadingStatusFilter.COMPLETED])
    }

    @Test
    fun sourceCounts_scopedToSearchAndStatus_ignoresSource_excludesMissing() {
        val items = listOf(
            series("a", sourceName = "MangaPlus", chapterCount = 4, unreadCount = 4),
            series("b", sourceName = "mangaplus", chapterCount = 4, unreadCount = 0),
            series("c", sourceName = "Webtoon", chapterCount = 4, unreadCount = 4),
            series("d", sourceName = "Webtoon", chapterCount = 4, unreadCount = 4, missing = true),
            series("e", sourceName = null, chapterCount = 4, unreadCount = 4),
        )
        val counts = LocalLibraryFilterPolicy.sourceCounts(
            items,
            LocalLibraryQuery(statusFilter = LocalReadingStatusFilter.UNREAD, sourceFilter = "Webtoon"),
        )
        assertEquals(
            listOf(LocalSourceCount("MangaPlus", 1), LocalSourceCount("Webtoon", 1)),
            counts,
        )
    }

    @Test
    fun continueReadingVisible_requiresUnfilteredQuery() {
        assertTrue(LocalLibraryFilterPolicy.continueReadingVisible(LocalLibraryQuery()))
        assertTrue(
            LocalLibraryFilterPolicy.continueReadingVisible(
                LocalLibraryQuery(sort = LocalLibrarySort.UNREAD_COUNT),
            ),
        )
        assertTrue(
            !LocalLibraryFilterPolicy.continueReadingVisible(LocalLibraryQuery(searchText = "x")),
        )
        assertTrue(
            !LocalLibraryFilterPolicy.continueReadingVisible(
                LocalLibraryQuery(statusFilter = LocalReadingStatusFilter.IN_PROGRESS),
            ),
        )
        assertTrue(
            !LocalLibraryFilterPolicy.continueReadingVisible(LocalLibraryQuery(sourceFilter = "Webtoon")),
        )
    }

    @Test
    fun visibleWithoutContinue_excludesRailItemsPreservingOrder() {
        val items = listOf(series("a"), series("b"), series("c"))
        assertEquals(
            listOf("a", "c"),
            LocalLibraryFilterPolicy.visibleWithoutContinue(items, listOf(items[1])).map { it.id },
        )
        assertEquals(items, LocalLibraryFilterPolicy.visibleWithoutContinue(items, emptyList()))
    }

    @Test
    fun groupBySource_sortsSourceFirstThenSort_andSectionsGroupConsecutiveRuns() {
        val items = listOf(
            series("w1", title = "Alpha", sourceName = "Webtoon"),
            series("m2", title = "Zeta", sourceName = "MangaPlus"),
            series("m1", title = "Beta", sourceName = "mangaplus"),
            series("n1", title = "Mid", sourceName = null),
        )
        val sorted = LocalLibraryFilterPolicy.filterAndSortSeries(
            items,
            LocalLibraryQuery(sort = LocalLibrarySort.TITLE, groupBySource = true),
        )
        assertEquals(listOf("m1", "m2", "w1", "n1"), sorted.map { it.id })

        val sections = LocalLibraryFilterPolicy.groupIntoSections(sorted)
        assertEquals(listOf("mangaplus", "Webtoon", null), sections.map { it.sourceName })
        assertEquals(listOf("m1", "m2"), sections[0].series.map { it.id })
        assertEquals(listOf("w1"), sections[1].series.map { it.id })
        assertEquals(listOf("n1"), sections[2].series.map { it.id })
        assertTrue(LocalLibraryFilterPolicy.groupIntoSections(emptyList()).isEmpty())
    }

    @Test
    fun readableResumeChapter_returnsNextUnread_skipsMissing_andFallsBackWhenAllRead() {
        val s = series("s1", unreadCount = 2, chapterCount = 3, lastReadAtMs = 1L, lastReadChapterId = "c1")
        val ch1 = chapter("c1", sortOrder = 1, isRead = true)
        val ch2Missing = chapter("c2", sortOrder = 2, missing = true)
        val ch3 = chapter("c3", sortOrder = 3)
        // Input in display (reversed) order: narrative order is sortOrder asc.
        assertEquals(
            "c3",
            LocalLibraryFilterPolicy.readableResumeChapter(s, listOf(ch3, ch2Missing, ch1))?.id,
        )

        val allRead = series("s1", unreadCount = 0, chapterCount = 2, lastReadAtMs = 1L, lastReadChapterId = "c2")
        val a1 = chapter("c1", sortOrder = 1, isRead = true)
        val a2 = chapter("c2", sortOrder = 2, isRead = true)
        assertEquals("c1", LocalLibraryFilterPolicy.readableResumeChapter(allRead, listOf(a2, a1))?.id)

        assertNull(LocalLibraryFilterPolicy.readableResumeChapter(s, listOf(ch2Missing)))
        assertNull(LocalLibraryFilterPolicy.readableResumeChapter(s, emptyList()))
    }

    @Test
    fun tokenReconcile_unknownOrNullTokensFallBackToDefaults() {
        assertEquals(LocalLibrarySort.TITLE, LocalLibraryFilterPolicy.sortFromToken(null))
        assertEquals(LocalLibrarySort.TITLE, LocalLibraryFilterPolicy.sortFromToken("NOPE"))
        assertEquals(LocalLibrarySort.RECENTLY_READ, LocalLibraryFilterPolicy.sortFromToken("RECENTLY_READ"))
        assertEquals(LocalReadingStatusFilter.ALL, LocalLibraryFilterPolicy.statusFromToken(""))
        assertEquals(
            LocalReadingStatusFilter.IN_PROGRESS,
            LocalLibraryFilterPolicy.statusFromToken("IN_PROGRESS"),
        )
        assertEquals(LocalLibraryViewMode.GRID, LocalLibraryFilterPolicy.viewModeFromToken("MASONRY"))
        assertEquals(LocalLibraryViewMode.LIST, LocalLibraryFilterPolicy.viewModeFromToken("LIST"))
        assertEquals(LocalPosterDensity.MEDIUM, LocalLibraryFilterPolicy.densityFromToken(null))
        assertEquals(LocalPosterDensity.LARGE, LocalLibraryFilterPolicy.densityFromToken("LARGE"))
    }

    @Test
    fun isJumpTargetLaidOut_requiresLayoutPastTargetRow() {
        // Empty/short layouts must not wake the jump: scrollToItem would
        // clamp and strand the resume position.
        assertFalse(LocalLibraryFilterPolicy.isJumpTargetLaidOut(0, 0))
        assertFalse(LocalLibraryFilterPolicy.isJumpTargetLaidOut(5, 5))
        assertTrue(LocalLibraryFilterPolicy.isJumpTargetLaidOut(6, 5))
        assertTrue(LocalLibraryFilterPolicy.isJumpTargetLaidOut(1, 0))
    }
}

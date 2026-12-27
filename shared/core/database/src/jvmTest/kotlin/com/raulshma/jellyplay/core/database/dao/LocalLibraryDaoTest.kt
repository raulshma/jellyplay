package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.entity.BookAnnotationEntity
import com.raulshma.jellyplay.core.database.entity.BookBookmarkEntity
import com.raulshma.jellyplay.core.database.entity.BookTocCacheEntity
import com.raulshma.jellyplay.core.database.entity.LocalChapterEntity
import com.raulshma.jellyplay.core.database.entity.LocalLibraryRootEntity
import com.raulshma.jellyplay.core.database.entity.LocalPageMetricsCacheEntity
import com.raulshma.jellyplay.core.database.entity.LocalSeriesEntity
import com.raulshma.jellyplay.core.database.entity.ReadingSessionEntity
import com.raulshma.jellyplay.core.model.LocalBookKeys
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalLibraryDaoTest {

    private lateinit var database: JellyPlayDatabase
    private lateinit var dao: LocalLibraryDao

    @BeforeTest
    fun setup() {
        database = Room.inMemoryDatabaseBuilder<JellyPlayDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()
        dao = database.localLibraryDao()
    }

    @AfterTest
    fun teardown() {
        database.close()
    }

    private fun root(
        id: String = "r1",
        treeUri: String = "content://tree/$id",
        addedAtMs: Long = 1_000L,
    ) = LocalLibraryRootEntity(
        id = id,
        treeUri = treeUri,
        displayName = "Library $id",
        layoutMode = "AUTO",
        status = "AVAILABLE",
        addedAtMs = addedAtMs,
    )

    private fun series(
        id: String,
        rootId: String = "r1",
        relPath: String = id,
        title: String = "Series $id",
    ) = LocalSeriesEntity(
        id = id,
        rootId = rootId,
        relativePath = relPath,
        title = title,
    )

    private fun chapter(
        id: String,
        seriesId: String = "s1",
        relPath: String = "$id.cbz",
        sortOrder: Int = 0,
        isRead: Boolean = false,
        positionTicks: Long = 0L,
    ) = LocalChapterEntity(
        id = id,
        seriesId = seriesId,
        relativePath = relPath,
        documentUri = "content://doc/$id",
        format = "CBZ",
        rawFileName = "$id.cbz",
        displayTitle = id,
        sortOrder = sortOrder,
        sizeBytes = 100L,
        lastModifiedMs = 50L,
        isRead = isRead,
        positionTicks = positionTicks,
    )

    private suspend fun seedOneRootSeriesTwoChapters() {
        dao.upsertRoot(root())
        dao.upsertSeries(listOf(series("s1")))
        dao.upsertChapters(
            listOf(
                chapter("c1", sortOrder = 0),
                chapter("c2", sortOrder = 1, isRead = true, positionTicks = 50_000L),
            ),
        )
    }

    @Test
    fun `unique indices reject duplicate treeUri and relativePath`() = runTest {
        dao.insertRoot(root("r1", treeUri = "content://tree/same"))
        val dupRoot = runCatching { dao.insertRoot(root("r2", treeUri = "content://tree/same")) }
        assertTrue(dupRoot.isFailure, "unique treeUri must reject second id")

        dao.insertSeries(listOf(series("s1", relPath = "A"), series("s2", relPath = "B")))
        val dupSeries = runCatching {
            dao.insertSeries(listOf(series("s3", relPath = "A")))
        }
        assertTrue(dupSeries.isFailure, "unique (rootId, relativePath) must reject second series id")

        dao.insertChapters(listOf(chapter("c1", seriesId = "s1", relPath = "ch1.cbz")))
        val dupChapter = runCatching {
            dao.insertChapters(listOf(chapter("c9", seriesId = "s1", relPath = "ch1.cbz")))
        }
        assertTrue(dupChapter.isFailure, "unique (seriesId, relativePath) must reject second chapter id")

        // Upsert on the same primary key updates in place instead of failing.
        dao.upsertChapters(listOf(chapter("c1", seriesId = "s1", relPath = "ch1-renamed.cbz")))
        assertEquals("ch1-renamed.cbz", dao.getChapterById("c1")?.relativePath)
    }

    @Test
    fun `detach hides roots and marks rows missing while relink restores them and keeps progress`() = runTest {
        seedOneRootSeriesTwoChapters()
        dao.updateProgress("c1", positionTicks = 20_000L, lastReadAtMs = 777L)

        dao.detachRoot("r1")

        assertTrue(dao.observeRoots().first().isEmpty())
        assertFalse(dao.observeHasConfiguredRoots().first())
        assertTrue(dao.getRootById("r1")!!.detached)
        assertEquals("UNAVAILABLE", dao.getRootById("r1")!!.status)
        assertTrue(dao.getChaptersBySeries("s1").all { it.missing })
        assertTrue(dao.getSeriesById("s1")!!.missing)
        assertEquals(20_000L, dao.getChapterById("c1")!!.positionTicks)
        assertEquals(777L, dao.getChapterById("c1")!!.lastReadAtMs)

        dao.relinkRoot("r1", "Renamed Library", "DOWNLOADS_BY_SOURCE", "AVAILABLE")
        val relinked = dao.getRootById("r1")!!
        assertFalse(relinked.detached)
        assertEquals("Renamed Library", relinked.displayName)
        assertEquals("DOWNLOADS_BY_SOURCE", relinked.layoutMode)
        assertEquals("AVAILABLE", relinked.status)
        assertTrue(dao.observeHasConfiguredRoots().first())
        assertFalse(dao.getSeriesById("s1")!!.missing)
        assertTrue(dao.getChaptersBySeries("s1").none { it.missing })
        assertEquals(20_000L, dao.getChapterById("c1")!!.positionTicks)
    }

    @Test
    fun `markRootUnavailable keeps root attached and marks children missing`() = runTest {
        seedOneRootSeriesTwoChapters()
        dao.markRootUnavailable("r1", "PERMISSION_REVOKED")

        val stored = dao.getRootById("r1")!!
        assertEquals("PERMISSION_REVOKED", stored.status)
        assertFalse(stored.detached)
        assertEquals(listOf("r1"), dao.observeRoots().first().map { it.id })
        assertTrue(dao.getSeriesById("s1")!!.missing)
        assertTrue(dao.getChaptersBySeries("s1").all { it.missing })
    }

    @Test
    fun `markMissingExcept handles sets larger than the SQL bind chunk`() = runTest {
        dao.upsertRoot(root())
        val seriesRows = (0 until 600).map { series("s$it", relPath = "dir$it") }
        dao.upsertSeries(seriesRows)
        val keepSeries = seriesRows.take(550).map { it.id }
        dao.markSeriesMissingExcept("r1", keepSeries)
        val afterSeries = dao.getSeriesByRootId("r1").associateBy { it.id }
        assertTrue(keepSeries.all { !afterSeries[it]!!.missing })
        assertTrue((550 until 600).all { afterSeries["s$it"]!!.missing })

        dao.upsertChapters((0 until 650).map { chapter("c$it", seriesId = "s0", relPath = "ch$it.cbz") })
        val keepChapters = (0 until 600).map { "c$it" }
        dao.markChaptersMissingExcept("s0", keepChapters)
        val afterChapters = dao.getChaptersBySeries("s0").associateBy { it.id }
        assertTrue(keepChapters.all { !afterChapters[it]!!.missing })
        assertTrue((600 until 650).all { afterChapters["c$it"]!!.missing })

        // Other series' chapters are untouched by another series' sweep.
        dao.upsertChapters(listOf(chapter("other-c", seriesId = "s1", relPath = "other.cbz")))
        dao.markChaptersMissingExcept("s0", emptyList())
        assertFalse(dao.getChapterById("other-c")!!.missing)
    }

    @Test
    fun `observeSeriesWithCounts excludes read and missing chapters and detached roots`() = runTest {
        dao.upsertRoot(root("r1", addedAtMs = 1L))
        dao.upsertRoot(root("r2", addedAtMs = 2L))
        dao.upsertSeries(listOf(series("s1", rootId = "r1", title = "alpha"), series("s2", rootId = "r2", title = "Beta")))
        dao.upsertChapters(
            listOf(
                chapter("c1", seriesId = "s1", isRead = false),
                chapter("c2", seriesId = "s1", isRead = true),
                chapter("c3", seriesId = "s1", isRead = false),
                chapter("c4", seriesId = "s2", isRead = false),
            ),
        )
        dao.setChaptersMissing(listOf("c1"), missing = true)

        val rows = dao.observeSeriesWithCounts().first()
        assertEquals(listOf("s1", "s2"), rows.map { it.series.id })
        assertEquals(2, rows[0].chapterCount)
        assertEquals(1, rows[0].unreadCount)

        dao.detachRoot("r2")
        assertEquals(listOf("s1"), dao.observeSeriesWithCounts().first().map { it.series.id })
        assertEquals(1, dao.observeSeriesWithCountsForRoot("r1").first().size)
        assertTrue(dao.observeSeriesWithCountsForRoot("r2").first().isEmpty())
    }

    @Test
    fun `progress read toggles and parent series last read update together`() = runTest {
        seedOneRootSeriesTwoChapters()

        dao.recordChapterProgress(
            chapterId = "c1",
            positionTicks = 42_000L,
            pageCount = 24,
            lastReadAtMs = 9_000L,
            seriesId = "s1",
        )
        val c1 = dao.getChapterById("c1")!!
        assertEquals(42_000L, c1.positionTicks)
        assertEquals(24, c1.pageCount)
        assertEquals(9_000L, c1.lastReadAtMs)
        assertEquals(9_000L, dao.getSeriesById("s1")!!.lastReadAtMs)
        assertEquals("c1", dao.getSeriesById("s1")!!.lastReadChapterId)

        dao.setChaptersRead(listOf("c1", "c2"), isRead = true, readAtMs = 9_500L)
        assertTrue(dao.getChapterById("c1")!!.isRead)
        assertEquals(9_500L, dao.getChapterById("c1")!!.readAtMs)

        dao.setChaptersRead(listOf("c1"), isRead = false, readAtMs = 10_000L)
        assertFalse(dao.getChapterById("c1")!!.isRead)
        assertNull(dao.getChapterById("c1")!!.readAtMs)
    }

    @Test
    fun `option B delete removes rows and local marks without touching Jellyfin marks or reading sessions`() = runTest {
        seedOneRootSeriesTwoChapters()
        val localKey1 = LocalBookKeys.forChapter("c1")
        val localKey2 = LocalBookKeys.forChapter("c2")

        database.bookBookmarkDao().upsert(
            BookBookmarkEntity(itemId = localKey1, positionTicks = 1L, cfi = null, chapterLabel = "c1", createdAt = 1L),
        )
        database.bookBookmarkDao().upsert(
            BookBookmarkEntity(itemId = "jf-book", positionTicks = 2L, cfi = null, chapterLabel = "j", createdAt = 1L),
        )
        database.bookAnnotationDao().upsert(
            BookAnnotationEntity(
                itemId = localKey2, cfi = "cfi", style = "HIGHLIGHT", color = "YELLOW",
                anchorText = "text", note = null, chapterLabel = "c2", createdAt = 1L, updatedAt = 1L,
            ),
        )
        database.bookTocCacheDao().upsert(BookTocCacheEntity(localKey1, "CBZ", 10, "[]", 1L))
        database.bookTocCacheDao().upsert(BookTocCacheEntity("jf-book", "EPUB", 0, "[]", 1L))
        database.localPageMetricsCacheDao().upsertAll(
            listOf(
                LocalPageMetricsCacheEntity(localKey1, "fp", 0, 100, 200, updatedAtMs = 1L),
                LocalPageMetricsCacheEntity("jf-book", "fp", 0, 100, 200, updatedAtMs = 1L),
            ),
        )
        database.readingSessionDao().upsert(
            ReadingSessionEntity(
                id = "sess1", bookKey = localKey1, sourceKind = "LOCAL", seriesKey = "s1",
                titleSnapshot = "Series s1", format = "CBZ", startedAtMs = 1L, endedAtMs = 2L,
                activeDurationMs = 1L, localDayKey = 20261223,
            ),
        )

        val chapterIds = dao.deleteRootAndChildren("r1")
        dao.deleteLocalMarksAndMetrics(chapterIds)

        assertEquals(setOf("c1", "c2"), chapterIds.toSet())
        assertNull(dao.getRootById("r1"))
        assertNull(dao.getSeriesById("s1"))
        assertNull(dao.getChapterById("c1"))
        assertEquals(listOf("jf-book"), database.bookBookmarkDao().getAll().map { it.itemId })
        assertTrue(database.bookAnnotationDao().getAll().isEmpty())
        assertNull(database.bookTocCacheDao().getByItemId(localKey1))
        assertNotNull(database.bookTocCacheDao().getByItemId("jf-book"))
        assertTrue(database.localPageMetricsCacheDao().getForBook(localKey1, "fp").isEmpty())
        assertEquals(1, database.localPageMetricsCacheDao().getForBook("jf-book", "fp").size)
        assertEquals(1L, database.readingSessionDao().observeTotalDurationMs().first())
    }

    @Test
    fun `page metrics cache filters by fingerprint updates crops and evicts oldest`() = runTest {
        val metricsDao = database.localPageMetricsCacheDao()
        metricsDao.upsertAll(
            listOf(
                LocalPageMetricsCacheEntity("bk", "fp1", 0, 100, 150, updatedAtMs = 10L),
                LocalPageMetricsCacheEntity("bk", "fp1", 1, 120, 180, cropLeft = 5, updatedAtMs = 20L),
                LocalPageMetricsCacheEntity("bk-other", "fp1", 0, 10, 10, updatedAtMs = 1L),
            ),
        )

        // A file change (fp2) overwrites page 0's (bookKey, pageIndex) row in place.
        metricsDao.upsertAll(
            listOf(LocalPageMetricsCacheEntity("bk", "fp2", 0, 200, 300, updatedAtMs = 30L)),
        )
        assertEquals(listOf(1), metricsDao.getForBook("bk", "fp1").map { it.pageIndex })
        assertEquals(listOf(0), metricsDao.getForBook("bk", "fp2").map { it.pageIndex })

        metricsDao.updateCropRect("bk", "fp1", 0, 9, 9, 9, 9, updatedAtMs = 90L)
        val untouched = metricsDao.getForBook("bk", "fp2").single()
        assertNull(untouched.cropLeft)

        metricsDao.updateCropRect("bk", "fp2", 0, 1, 2, 3, 4, updatedAtMs = 99L)
        val updated = metricsDao.getForBook("bk", "fp2").single()
        assertEquals(listOf(1, 2, 3, 4), listOf(updated.cropLeft, updated.cropTop, updated.cropRight, updated.cropBottom))
        assertEquals(99L, updated.updatedAtMs)

        metricsDao.deleteOtherFingerprints("bk", "fp1")
        assertTrue(metricsDao.getForBook("bk", "fp2").isEmpty())
        assertEquals(listOf(1), metricsDao.getAllForBook("bk").map { it.pageIndex })

        // Eviction across the whole table keeps only the newest `keepCount` rows.
        metricsDao.upsertAll(
            (2 until 6).map {
                LocalPageMetricsCacheEntity("bk-evict", "fp", it, 10, 10, updatedAtMs = it * 10L)
            },
        )
        // Remaining rows by updatedAtMs: bk:1 (20), bk-evict:2 (20), :3 (30), :4 (40), :5 (50),
        // plus bk-other:0 (1). Top 3 are 50, 40, 30 (all on bk-evict).
        metricsDao.evictOldest(keepCount = 3)
        assertEquals(3, metricsDao.count())
        assertTrue(metricsDao.getAllForBook("bk").isEmpty())
        assertEquals(listOf(3, 4, 5), metricsDao.getAllForBook("bk-evict").map { it.pageIndex })

        metricsDao.deleteForBooks(listOf("bk", "bk-evict", "bk-other"))
        assertEquals(0, metricsDao.count())
    }

    @Test
    fun `reading session queries filter day range sum duration and list active days`() = runTest {
        val sessionDao = database.readingSessionDao()
        suspend fun put(id: String, day: Int, start: Long, duration: Long) {
            sessionDao.upsert(
                ReadingSessionEntity(
                    id = id, bookKey = "bk", sourceKind = "LOCAL", titleSnapshot = id, format = "CBZ",
                    startedAtMs = start, endedAtMs = start + duration, activeDurationMs = duration, localDayKey = day,
                ),
            )
        }
        put("a", 20261220, 10L, 0L)
        put("b", 20261221, 30L, 500L)
        put("c", 20261222, 20L, 1_000L)
        put("d", 20261223, 40L, 2_000L)

        assertEquals(listOf("c", "b"), sessionDao.observeByDayRange(20261221, 20261222).first().map { it.id })
        assertEquals(3_500L, sessionDao.observeTotalDurationMs().first())
        assertEquals(listOf(20261221, 20261222, 20261223), sessionDao.observeActiveDays().first())
        sessionDao.clear()
        assertEquals(0L, sessionDao.observeTotalDurationMs().first())
    }
}

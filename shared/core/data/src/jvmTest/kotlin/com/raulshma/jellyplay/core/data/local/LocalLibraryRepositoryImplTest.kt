package com.raulshma.jellyplay.core.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.raulshma.jellyplay.core.data.repository.PlaybackOutboxRepositoryImpl
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.entity.BookAnnotationEntity
import com.raulshma.jellyplay.core.database.entity.BookBookmarkEntity
import com.raulshma.jellyplay.core.database.entity.BookTocCacheEntity
import com.raulshma.jellyplay.core.database.entity.ReadingSessionEntity
import com.raulshma.jellyplay.core.datastore.reader.PerBookAppearance
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.LocalBookKeys
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalLibraryRoot
import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.model.stableLocalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalLibraryRepositoryImplTest {

    private lateinit var database: JellyPlayDatabase
    private lateinit var clockScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var readerStore: ReaderStore
    private lateinit var coverCache: RecordingCoverCache
    private lateinit var repo: LocalLibraryRepositoryImpl
    private lateinit var metricsRepo: LocalPageMetricsRepositoryImpl
    private var clock = 1_000L
    private val timeSource = EpochMillisSource { clock++; clock }

    private class RecordingCoverCache : LocalCoverCache {
        val deleted = mutableListOf<String>()
        override suspend fun storeCover(seriesId: String, fingerprint: String, rawBytes: ByteArray): String? = "$seriesId.webp"
        override suspend fun deleteCover(seriesId: String) { deleted += seriesId }
        override suspend fun clearAll() = Unit
        override suspend fun cacheSizeBytes(): Long = 0L
    }

    @BeforeTest
    fun setup() {
        database = Room.inMemoryDatabaseBuilder<JellyPlayDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()
        clockScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dir = File(System.getProperty("java.io.tmpdir"), "jellyplay-local-repo-test").apply { mkdirs() }
        dataStore = PreferenceDataStoreFactory.createWithPath(scope = clockScope) {
            File(dir, "reader-${System.nanoTime()}.preferences_pb").absolutePath.toPath()
        }
        readerStore = ReaderStore(dataStore, clockScope)
        coverCache = RecordingCoverCache()
        repo = LocalLibraryRepositoryImpl(database, timeSource, readerStore, coverCache)
        metricsRepo = LocalPageMetricsRepositoryImpl(database.localPageMetricsCacheDao(), timeSource)
    }

    @AfterTest
    fun teardown() {
        clockScope.cancel()
        database.close()
    }

    private suspend fun seedTree(
        treeUri: String = "content://tree/local-a",
        seriesRel: String = "Series",
        chapterNames: List<String> = listOf("01.cbz", "02.cbz"),
    ): Triple<LocalLibraryRoot, LocalSeries, List<LocalChapter>> {
        val root = repo.addOrRelinkRoot(treeUri, "Manga", RootLayoutMode.AUTO)
        val sid = stableLocalId(root.id, seriesRel)
        val s = LocalSeries(
            id = sid,
            rootId = root.id,
            relativePath = seriesRel,
            title = seriesRel,
            coverCacheKey = "existing-cover.webp",
            coverFingerprint = "old-fp",
        )
        val chapters = chapterNames.mapIndexed { i, name ->
            LocalChapter(
                id = stableLocalId(sid, "$seriesRel/$name"),
                seriesId = sid,
                relativePath = "$seriesRel/$name",
                documentUri = "$treeUri/doc/$name",
                format = LocalEntryFormat.CBZ,
                rawFileName = name,
                displayTitle = name.removeSuffix(".cbz"),
                sortOrder = i,
                pageCount = 20,
                sizeBytes = 1_000L,
                lastModifiedMs = 100L,
            )
        }
        repo.upsertScannedRows(root.id, listOf(s), chapters)
        repo.finishRootScan(
            rootId = root.id,
            presentSeriesIds = listOf(sid),
            seenChapterIdsBySeries = mapOf(sid to chapters.map { it.id }),
            status = LocalRootStatus.AVAILABLE,
            indexedAtMs = clock,
            detectedLayout = RootLayoutMode.GENERIC,
        )
        return Triple(repo.getRoot(root.id)!!, repo.getSeries(sid)!!, chapters)
    }

    private suspend fun seedMarksAndPrefs(chapterId: String, jellyfinId: String = "jf-book-1") {
        val bookKey = LocalBookKeys.forChapter(chapterId)
        database.bookBookmarkDao().upsert(BookBookmarkEntity(itemId = bookKey, positionTicks = 10_000L, cfi = null, chapterLabel = "1", createdAt = 100L))
        database.bookBookmarkDao().upsert(BookBookmarkEntity(itemId = jellyfinId, positionTicks = 20_000L, cfi = null, chapterLabel = "J1", createdAt = 100L))
        database.bookAnnotationDao().upsert(
            BookAnnotationEntity(itemId = bookKey, cfi = "c1", style = "HIGHLIGHT", color = "YELLOW", anchorText = "hi", note = null, chapterLabel = "1", createdAt = 1L, updatedAt = 1L),
        )
        database.bookAnnotationDao().upsert(
            BookAnnotationEntity(itemId = jellyfinId, cfi = "c2", style = "HIGHLIGHT", color = "YELLOW", anchorText = "hi", note = null, chapterLabel = "J", createdAt = 1L, updatedAt = 1L),
        )
        database.bookTocCacheDao().upsert(BookTocCacheEntity(itemId = bookKey, format = "CBZ", pageCount = 20, entriesJson = "[]", updatedAt = 1L))
        database.bookTocCacheDao().upsert(BookTocCacheEntity(itemId = jellyfinId, format = "CBZ", pageCount = 10, entriesJson = "[]", updatedAt = 1L))
        metricsRepo.putAll(
            listOf(
                com.raulshma.jellyplay.core.model.LocalPageMetrics(bookKey = bookKey, fingerprint = "fp", pageIndex = 0, widthPx = 800, heightPx = 1200),
                com.raulshma.jellyplay.core.model.LocalPageMetrics(bookKey = jellyfinId, fingerprint = "fp", pageIndex = 0, widthPx = 800, heightPx = 1200),
            ),
        )
        database.readingSessionDao().upsert(
            ReadingSessionEntity(
                id = "sess-${chapterId}",
                bookKey = bookKey,
                sourceKind = "LOCAL",
                seriesKey = null,
                titleSnapshot = "Local Chapter Snapshot",
                format = "CBZ",
                startedAtMs = 100L,
                endedAtMs = 1_100L,
                activeDurationMs = 1_000L,
                localDayKey = 20_000,
                pagesTurned = 4,
            ),
        )
        readerStore.setReadingDirection(bookKey, ReadingDirection.RTL)
        readerStore.setReadingLayout(bookKey, ReadingLayout.DOUBLE)
        readerStore.setPerBookAppearance(bookKey, PerBookAppearance(fontSizePx = 22))
        readerStore.setLastCfi(bookKey, "epubcfi(/6/4)")
    }

    @Test
    fun `option A detaches and option B deletes marks metrics toc prefs covers and leaves others intact`() = runTest {
        val (rootA, seriesA, chaptersA) = seedTree("content://tree/a", "Alpha", listOf("01.cbz", "02.cbz"))
        val (rootB, _, chaptersB) = seedTree("content://tree/b", "Beta", listOf("01.cbz"))
        val chA1 = chaptersA[0]
        val chB1 = chaptersB[0]
        val keyA = LocalBookKeys.forChapter(chA1.id)
        val keyB = LocalBookKeys.forChapter(chB1.id)
        seedMarksAndPrefs(chA1.id)
        seedMarksAndPrefs(chB1.id)
        // Extra Jellyfin-only rows on a book id with no local chapter:
        database.bookBookmarkDao().upsert(BookBookmarkEntity(itemId = "jf-orphan", positionTicks = 1L, cfi = null, chapterLabel = "J", createdAt = 1L))

        repo.updateChapterProgress(chA1.id, 12_345L, 7)
        readerStore.setReaderFontSizePx(19)
        val fontSizeBefore = dataStore.data.first()[intPreferencesKey("reader_font_size_px")]

        // Option A first: nothing user-authored is deleted.
        repo.removeRoot(rootA.id, deleteProgressAndBookmarks = false)
        assertTrue(repo.observeRoots().first().none { it.id == rootA.id })
        assertTrue(repo.observeHasConfiguredRoots().first())
        assertTrue(repo.getActiveRoots().none { it.id == rootA.id })
        assertTrue(repo.getChapter(chA1.id)!!.missing)
        assertEquals(12_345L, repo.getChapter(chA1.id)!!.positionTicks)
        assertEquals(1, database.bookBookmarkDao().countByItemId(keyA))
        assertTrue(dataStore.data.first()[stringPreferencesKey("reader_reading_directions")].orEmpty().contains(keyA))
        assertTrue(coverCache.deleted.isEmpty())

        // Re-attach keeps id, progress, marks and restores missing=0 via relink.
        val relinked = repo.addOrRelinkRoot("content://tree/a", "Manga Relinked", RootLayoutMode.AUTO)
        assertEquals(rootA.id, relinked.id)
        assertFalse(relinked.detached)
        assertEquals(LocalRootStatus.AVAILABLE, relinked.status)
        assertEquals(12_345L, repo.getChapter(chA1.id)!!.positionTicks)
        assertFalse(repo.getChapter(chA1.id)!!.missing)
        assertTrue(repo.observeHasConfiguredRoots().first())

        // Option B now deletes ONLY root A's local marks/prefs/covers.
        repo.removeRoot(rootA.id, deleteProgressAndBookmarks = true)

        assertNull(repo.getRoot(rootA.id))
        assertNull(repo.getSeries(seriesA.id))
        assertNull(repo.getChapter(chA1.id))
        assertNull(repo.getChapter(chaptersA[1].id))
        assertNotNull(repo.getRoot(rootB.id))
        assertNotNull(repo.getChapter(chB1.id))

        // Target local marks/metrics/toc gone; sibling local + Jellyfin survive.
        assertEquals(0, database.bookBookmarkDao().countByItemId(keyA))
        assertEquals(0, database.bookAnnotationDao().countByItemId(keyA))
        assertNull(database.bookTocCacheDao().getByItemId(keyA))
        assertTrue(metricsRepo.getForBook(keyA, "fp").isEmpty())
        assertEquals(1, database.bookBookmarkDao().countByItemId(keyB))
        assertEquals(1, database.bookAnnotationDao().countByItemId(keyB))
        assertNotNull(database.bookTocCacheDao().getByItemId(keyB))
        assertEquals(1, metricsRepo.getForBook(keyB, "fp").size)
        assertEquals(2, database.bookBookmarkDao().countByItemId("jf-book-1"))
        assertEquals(1, database.bookBookmarkDao().countByItemId("jf-orphan"))
        assertNotNull(database.bookTocCacheDao().getByItemId("jf-book-1"))

        // ReaderStore per-book keys for chA1 cleared on all four maps; global pref kept.
        val prefs = dataStore.data.first()
        val directionsRaw = prefs[stringPreferencesKey("reader_reading_directions")].orEmpty()
        val layoutsRaw = prefs[stringPreferencesKey("reader_reading_layouts")].orEmpty()
        val appearanceRaw = prefs[stringPreferencesKey("reader_per_book_appearance")].orEmpty()
        val cfisRaw = prefs[stringPreferencesKey("reader_last_cfis")].orEmpty()
        assertFalse(directionsRaw.contains(keyA))
        assertFalse(layoutsRaw.contains(keyA))
        assertFalse(appearanceRaw.contains(keyA))
        assertFalse(cfisRaw.contains(keyA))
        assertTrue(directionsRaw.contains(keyB))
        assertTrue(layoutsRaw.contains(keyB))
        assertTrue(appearanceRaw.contains(keyB))
        assertTrue(cfisRaw.contains(keyB))
        assertEquals(fontSizeBefore, prefs[intPreferencesKey("reader_font_size_px")])

        // Cover thumbnails deleted only for series A; reading_sessions retained for streak history.
        assertEquals(listOf(seriesA.id), coverCache.deleted)
        val sessions = database.readingSessionDao().observeByDayRange(0, Int.MAX_VALUE).first()
        assertTrue(sessions.any { it.bookKey == keyA && it.titleSnapshot == "Local Chapter Snapshot" })

        // playback_outbox is still completely empty.
        assertTrue(database.playbackOutboxDao().getAll().isEmpty())
    }

    @Test
    fun `progress update touches local tables only and updates series last read pointers`() = runTest {
        val (_, series, chapters) = seedTree()
        val ch = chapters[1]
        val outbox = PlaybackOutboxRepositoryImpl(database.playbackOutboxDao(), timeSource)

        repo.updateChapterProgress(ch.id, 50_000L, 30)

        val updated = repo.getChapter(ch.id)!!
        assertEquals(50_000L, updated.positionTicks)
        assertEquals(30, updated.pageCount)
        assertNotNull(updated.lastReadAtMs)
        val s = repo.getSeries(series.id)!!
        assertEquals(ch.id, s.lastReadChapterId)
        assertEquals(updated.lastReadAtMs, s.lastReadAtMs)

        outbox.enqueueBookProgress(LocalBookKeys.forChapter(ch.id), 50_000L)
        outbox.enqueueProgress(LocalBookKeys.forChapter(ch.id), "s", 50_000L, false, com.raulshma.jellyplay.core.model.PlayMethod.DIRECT_PLAY, null)
        outbox.enqueuePlayedState(LocalBookKeys.forChapter(ch.id), true)
        assertTrue(outbox.drain().isEmpty())

        outbox.enqueueBookProgress("jf-book", 10_000L)
        assertEquals(1, outbox.drain().size)
    }

    @Test
    fun `observeChapters respects sortDescending and setChaptersRead toggles readAtMs and counts`() = runTest {
        val (_, series, chapters) = seedTree(chapterNames = listOf("01.cbz", "02.cbz", "03.cbz"))
        val expectedIds = chapters.map { it.id }
        assertEquals(expectedIds, repo.observeChapters(series.id).first().map { it.id })

        repo.setSeriesSortDescending(series.id, true)
        assertEquals(expectedIds.reversed(), repo.observeChapters(series.id).first().map { it.id })
        repo.setSeriesSortDescending(series.id, false)
        assertEquals(expectedIds, repo.observeChapters(series.id).first().map { it.id })

        repo.setChaptersRead(listOf(chapters[0].id, chapters[1].id), true)
        val readRows = repo.observeChapters(series.id).first().filter { it.isRead }
        assertEquals(2, readRows.size)
        assertTrue(readRows.all { it.readAtMs != null })
        assertEquals(1, repo.getSeries(series.id)!!.unreadCount)
        assertEquals(3, repo.getSeries(series.id)!!.chapterCount)
        val observedS = repo.observeSeries().first().single { it.id == series.id }
        assertEquals(1, observedS.unreadCount)
        assertEquals(3, observedS.chapterCount)

        repo.setChaptersRead(listOf(chapters[0].id), false)
        val unmarked = repo.getChapter(chapters[0].id)!!
        assertFalse(unmarked.isRead)
        assertNull(unmarked.readAtMs)
    }

    @Test
    fun `upsertScannedRows remaps series id by relativePath and preserves progress and covers`() = runTest {
        val (root, series, chapters) = seedTree(chapterNames = listOf("01.cbz", "02.cbz"))
        repo.updateChapterProgress(chapters[0].id, 8_800L, 0)
        repo.setChaptersRead(listOf(chapters[0].id), true)

        // Incoming uses a different series id but the same relativePath; pageCount 0 must keep stored pageCount.
        val incomingS = series.copy(id = "different-incoming-series-id", title = "Renamed Title", coverCacheKey = null, coverFingerprint = null, sortDescending = false)
        val incomingC = chapters[0].copy(seriesId = "different-incoming-series-id", pageCount = 0, positionTicks = 0L, isRead = false)
        val brandNew = chapters[1].copy(id = "brand-new-chapter-id", relativePath = "${series.relativePath}/03.cbz", rawFileName = "03.cbz", sortOrder = 2)
        repo.upsertScannedRows(root.id, listOf(incomingS), listOf(incomingC, brandNew))

        assertNull(repo.getSeries("different-incoming-series-id"))
        val mergedS = repo.getSeries(series.id)!!
        assertEquals("Renamed Title", mergedS.title)
        assertEquals("existing-cover.webp", mergedS.coverCacheKey)
        assertEquals("old-fp", mergedS.coverFingerprint)

        val mergedC = repo.getChapter(chapters[0].id)!!
        assertEquals(series.id, mergedC.seriesId)
        assertEquals(8_800L, mergedC.positionTicks)
        assertTrue(mergedC.isRead)
        assertEquals(20, mergedC.pageCount)
        assertFalse(mergedC.missing)

        val newRow = repo.getChapter("brand-new-chapter-id")!!
        assertEquals(series.id, newRow.seriesId)
        assertFalse(newRow.missing)
    }

    @Test
    fun `clearAllCoverRefs nulls stored cover refs and updateSeriesCover restores them`() = runTest {
        val (_, series, _) = seedTree()
        assertEquals("existing-cover.webp", repo.getSeries(series.id)?.coverCacheKey)
        assertEquals("old-fp", repo.getSeries(series.id)?.coverFingerprint)

        repo.clearAllCoverRefs()

        val cleared = repo.getSeries(series.id)!!
        assertNull(cleared.coverCacheKey)
        assertNull(cleared.coverFingerprint)
        assertEquals(series.title, cleared.title)

        repo.updateSeriesCover(series.id, "${series.id}.webp", "new-fp")
        val restored = repo.getSeries(series.id)!!
        assertEquals("${series.id}.webp", restored.coverCacheKey)
        assertEquals("new-fp", restored.coverFingerprint)
    }
}

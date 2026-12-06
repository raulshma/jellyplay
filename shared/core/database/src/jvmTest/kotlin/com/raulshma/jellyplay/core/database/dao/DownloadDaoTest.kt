package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.entity.DownloadEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.BeforeTest
import kotlin.test.Test

class DownloadDaoTest {

    private lateinit var database: JellyPlayDatabase
    private lateinit var downloadDao: DownloadDao

    @BeforeTest
    fun setup() {
        database = Room.inMemoryDatabaseBuilder<JellyPlayDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()
        downloadDao = database.downloadDao()
    }

    @AfterTest
    fun teardown() {
        database.close()
    }

    private fun createDownload(
        id: String = "dl-1",
        mediaItemId: String = "item-1",
        name: String = "Test Movie",
        status: String = "PENDING",
        mediaType: String = "MOVIE",
        seriesId: String? = null,
        seasonId: String? = null,
        downloadedBytes: Long = 0L,
        totalSizeBytes: Long = 1000L,
        createdAt: Long = System.currentTimeMillis(),
    ) = DownloadEntity(
        id = id,
        mediaItemId = mediaItemId,
        name = name,
        mediaType = mediaType,
        downloadPath = "/downloads/test.mkv",
        downloadUrl = "https://test.example.com/Videos/item-1/stream",
        totalSizeBytes = totalSizeBytes,
        downloadedBytes = downloadedBytes,
        status = status,
        seriesId = seriesId,
        seasonId = seasonId,
        createdAt = createdAt,
    )

    @Test
    fun `insertDownload and getDownloadById`() = runTest {
        val download = createDownload()
        downloadDao.insertDownload(download)

        val result = downloadDao.getDownloadById("dl-1")
        assertNotNull(result)
        assertEquals(result!!.name, "Test Movie")
    }

    @Test
    fun `getDownloadById returns null for non-existent`() = runTest {
        assertNull(downloadDao.getDownloadById("nonexistent"))
    }

    @Test
    fun `getDownloadByMediaItemId finds matching download`() = runTest {
        downloadDao.insertDownload(createDownload(mediaItemId = "item-1"))

        val result = downloadDao.getDownloadByMediaItemId("item-1")
        assertNotNull(result)
    }

    @Test
    fun `getAllDownloads returns all downloads`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", mediaItemId = "item-1"))
        downloadDao.insertDownload(createDownload(id = "dl-2", mediaItemId = "item-2"))

        val downloads = downloadDao.getAllDownloads().first()
        assertEquals(2, downloads.size)
    }

    @Test
    fun `getCompletedAudioDownloads pages completed audio newest first`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", mediaItemId = "item-1", status = "COMPLETED", mediaType = "MUSIC", createdAt = 1000L))
        downloadDao.insertDownload(createDownload(id = "dl-2", mediaItemId = "item-2", status = "COMPLETED", mediaType = "AUDIO", createdAt = 2000L))
        downloadDao.insertDownload(createDownload(id = "dl-3", mediaItemId = "item-3", status = "DOWNLOADING", mediaType = "MUSIC", createdAt = 3000L))
        downloadDao.insertDownload(createDownload(id = "dl-4", mediaItemId = "item-4", status = "COMPLETED", mediaType = "MOVIE", createdAt = 4000L))

        assertEquals(listOf("dl-2"), downloadDao.getCompletedAudioDownloads(limit = 1, offset = 0).map { it.id })
        assertEquals(listOf("dl-1"), downloadDao.getCompletedAudioDownloads(limit = 1, offset = 1).map { it.id })
        assertEquals(emptyList(), downloadDao.getCompletedAudioDownloads(limit = 1, offset = 2))
    }

    @Test
    fun `updateProgress updates bytes and status`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", status = "DOWNLOADING", downloadedBytes = 0L))
        downloadDao.updateProgress("dl-1", 500L, "DOWNLOADING")

        val result = downloadDao.getDownloadById("dl-1")
        assertEquals(500L, result!!.downloadedBytes)
        assertEquals(result.status, "DOWNLOADING")
    }

    @Test
    fun `deleteDownloadById removes download`() = runTest {
        downloadDao.insertDownload(createDownload())
        downloadDao.deleteDownloadById("dl-1")

        assertNull(downloadDao.getDownloadById("dl-1"))
    }

    @Test
    fun `getActiveDownloadCount counts pending queued downloading and paused`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", status = "PENDING"))
        downloadDao.insertDownload(createDownload(id = "dl-2", status = "QUEUED"))
        downloadDao.insertDownload(createDownload(id = "dl-3", status = "DOWNLOADING"))
        downloadDao.insertDownload(createDownload(id = "dl-4", status = "PAUSED"))
        downloadDao.insertDownload(createDownload(id = "dl-5", status = "COMPLETED"))

        val count = downloadDao.getActiveDownloadCount().first()
        assertEquals(4, count)
    }

    @Test
    fun `getCompletedDownloadByMediaItemId returns completed only`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", mediaItemId = "item-1", status = "DOWNLOADING"))

        assertNull(downloadDao.getCompletedDownloadByMediaItemId("item-1"))

        downloadDao.updateProgress("dl-1", 1000L, "COMPLETED")

        assertNotNull(downloadDao.getCompletedDownloadByMediaItemId("item-1"))
    }

    @Test
    fun `getTotalDownloadedBytes sums completed downloads`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", status = "COMPLETED", downloadedBytes = 500L))
        downloadDao.insertDownload(createDownload(id = "dl-2", status = "COMPLETED", downloadedBytes = 300L))
        downloadDao.insertDownload(createDownload(id = "dl-3", status = "DOWNLOADING", downloadedBytes = 200L))

        val total = downloadDao.getTotalDownloadedBytes()
        assertEquals(800L, total)
    }

    // ── Keep-days retention queries (completedAt) ─────────────────────

    @Test
    fun `getCompletedOlderThan returns only completed rows completed before the cutoff`() = runTest {
        downloadDao.insertDownload(createDownload(id = "old", status = "COMPLETED", createdAt = 1_000L).copy(completedAt = 1_500L))
        downloadDao.insertDownload(createDownload(id = "recent", status = "COMPLETED", createdAt = 2_000L).copy(completedAt = 2_500L))
        // In-flight rows never age: not COMPLETED, or completedAt unset (0).
        downloadDao.insertDownload(createDownload(id = "in-flight", status = "DOWNLOADING", createdAt = 100L).copy(completedAt = 0L))
        downloadDao.insertDownload(createDownload(id = "no-stamp", status = "COMPLETED", createdAt = 50L).copy(completedAt = 0L))

        val older = downloadDao.getCompletedOlderThan(cutoffMs = 2_000L)

        assertEquals(listOf("old"), older.map { it.id })
    }

    @Test
    fun `getTotalBytesFor sums totalSizeBytes over exactly the given ids`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", totalSizeBytes = 1_000L))
        downloadDao.insertDownload(createDownload(id = "dl-2", totalSizeBytes = 2_000L))
        downloadDao.insertDownload(createDownload(id = "dl-3", totalSizeBytes = 4_000L))

        assertEquals(3_000L, downloadDao.getTotalBytesFor(listOf("dl-1", "dl-2")))
        // An id outside the table contributes nothing.
        assertEquals(0L, downloadDao.getTotalBytesFor(listOf("missing")))
    }

    @Test
    fun `markCompleted writes status bytes and completedAt in one statement`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", status = "DOWNLOADING", downloadedBytes = 100L, totalSizeBytes = 900L))

        downloadDao.markCompleted(id = "dl-1", bytes = 900L, completedAt = 1_234_567_890L)

        val row = downloadDao.getDownloadById("dl-1")
        assertNotNull(row)
        assertEquals("COMPLETED", row!!.status)
        assertEquals(900L, row.downloadedBytes)
        assertEquals(1_234_567_890L, row.completedAt)
        assertEquals(0L, row.speedBytesPerSec)
    }

    @Test
    fun `markCompleted also clears a stale error message and the retry budget`() = runTest {
        // The completion write folds the former updateErrorMessage(null) +
        // resetRetryCount pair: a row that failed once and then succeeded
        // must not surface as COMPLETED-with-an-error or keep a burned budget.
        downloadDao.insertDownload(createDownload(id = "dl-1", status = "FAILED"))
        downloadDao.updateErrorMessage("dl-1", "Network error")
        downloadDao.incrementRetryCount("dl-1")
        downloadDao.incrementRetryCount("dl-1")

        downloadDao.markCompleted(id = "dl-1", bytes = 1000L, completedAt = 5L)

        val row = downloadDao.getDownloadById("dl-1")!!
        assertEquals("COMPLETED", row.status)
        assertNull(row.errorMessage)
        assertEquals(0, row.retryCount)
    }

    @Test
    fun `priority aggregates answer zero on an empty table and min-max otherwise`() = runTest {
        assertEquals(0, downloadDao.getMaxPriority())
        assertEquals(0, downloadDao.getMinPriority())

        downloadDao.insertDownload(createDownload(id = "dl-1").copy(priority = 3))
        downloadDao.insertDownload(createDownload(id = "dl-2").copy(priority = 7))
        downloadDao.insertDownload(createDownload(id = "dl-3").copy(priority = -4))

        assertEquals(7, downloadDao.getMaxPriority())
        assertEquals(-4, downloadDao.getMinPriority())
    }

    @Test
    fun `download join projection reads only the join columns for the requested items`() = runTest {
        downloadDao.insertDownload(
            createDownload(id = "dl-1", mediaItemId = "item-1", status = "DOWNLOADING", downloadedBytes = 250L, totalSizeBytes = 1000L),
        )
        downloadDao.insertDownload(createDownload(id = "dl-2", mediaItemId = "item-2", status = "COMPLETED", downloadedBytes = 500L, totalSizeBytes = 500L))

        val rows = downloadDao.getDownloadJoinRowsByMediaItemIds(listOf("item-1")).associateBy { it.mediaItemId }

        assertEquals(setOf("item-1"), rows.keys)
        val row = rows.getValue("item-1")
        assertEquals("DOWNLOADING", row.status)
        assertEquals(250L, row.downloadedBytes)
        assertEquals(1000L, row.totalSizeBytes)
        assertEquals("/downloads/test.mkv", row.downloadPath)
        // Reactive twin answers the same projection.
        assertEquals("COMPLETED", downloadDao.getDownloadJoinRowsByMediaItemIdsFlow(listOf("item-2")).first().single().status)
    }

    @Test
    fun `getDownloadsForSeries returns series downloads`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", seriesId = "series-1"))
        downloadDao.insertDownload(createDownload(id = "dl-2", seriesId = "series-2"))
        downloadDao.insertDownload(createDownload(id = "dl-3", seriesId = null))

        val result = downloadDao.getDownloadsForSeries("series-1")
        assertEquals(1, result.size)
        assertEquals(result[0].id, "dl-1")
    }

    @Test
    fun `getDownloadedEpisodeIdsBySeries returns one row per download and excludes null series`() = runTest {
        downloadDao.insertDownload(createDownload(id = "dl-1", mediaItemId = "item-1", seriesId = "series-1"))
        downloadDao.insertDownload(createDownload(id = "dl-2", mediaItemId = "item-2", seriesId = "series-1"))
        downloadDao.insertDownload(createDownload(id = "dl-3", mediaItemId = "item-3", seriesId = "series-2"))
        downloadDao.insertDownload(createDownload(id = "dl-4", mediaItemId = "item-4", seriesId = null))

        val result = downloadDao.getDownloadedEpisodeIdsBySeries()

        // Flat (seriesId, mediaItemId) rows — grouping by series happens in the repository.
        assertEquals(3, result.size)
        val series1Ids = result.filter { it.seriesId == "series-1" }.map { it.mediaItemId }.toSet()
        assertEquals(setOf("item-1", "item-2"), series1Ids)
        val series2Ids = result.filter { it.seriesId == "series-2" }.map { it.mediaItemId }.toSet()
        assertEquals(setOf("item-3"), series2Ids)
        assertTrue(result.none { it.seriesId == null })
    }
}

package com.raulshma.jellyplay.core.data.download

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryAccess
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriterCore
import com.raulshma.jellyplay.core.data.repository.OfflinePlaylistStore
import com.raulshma.jellyplay.core.data.repository.PlaylistEntriesReader
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.database.dao.OfflinePlaylistEntryDao
import com.raulshma.jellyplay.core.database.entity.OfflinePlaylistEntryEntity
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.model.PlaylistEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.mockk.slot
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Pins [PlaylistDownloadCore] — the verb behind `DownloadIntake.startPlaylist`
 * and the ONE writer of a playlist's offline copy. Rows:
 *  - every page is enumerated before anything starts, and the saved list is
 *    every entry in order, whatever came of its download;
 *  - the fan-out is the shared [BatchDownloadCore] (one batch per run) and
 *    each outcome lands in exactly one count — a COMPLETED row handed back by
 *    the dedupe is "already downloaded", any other started row is "queued";
 *  - the copy (the playlist's own row + the saved list) is written after the
 *    fan-out, and only when at least one entry is on the device or queued;
 *  - a batch that cannot start — storage policy, playlist detail, or a page
 *    — fails with nothing written;
 *  - an item listed twice is one download behind two saved positions;
 *  - the page scan ends at the server's total or at an empty page.
 */
class PlaylistDownloadCoreTest {

    private val reader: PlaylistEntriesReader = mockk()
    private val detailFeed: DetailFeed = mockk()
    private val imageUrlProvider: ImageUrlProvider = mockk {
        every { getImageUrlOrNull(any(), any()) } returns "https://srv/poster"
        every { getBackdropUrl(any(), any(), any()) } returns "https://srv/backdrop"
    }
    private val writer: OfflineDownloadWriterCore = mockk {
        coEvery { saveOfflineMetadataForDetail(any(), any(), any()) } just Runs
    }
    private val entryDao: OfflinePlaylistEntryDao = mockk {
        coEvery { replaceAll(any(), any()) } just Runs
    }
    private val downloadBatch: BatchDownloadCore = mockk()
    private val store = OfflinePlaylistStore(entryDao)

    /**
     * A REAL batch over this suite's detail feed — the estimate tests ride
     * the real fan-out (its resolve + permit width); the mock batch above
     * only pins openBatch/startAll.
     */
    private fun realBatch() = BatchDownloadCore(
        resolveDetail = { id -> detailFeed.getMediaDetail(id, force = false).getOrNull() },
        delegate = mockk(relaxed = true),
        downloadsStore = mockk(relaxed = true),
        storagePolicy = mockk(relaxed = true),
    )

    private fun core(batch: BatchDownloadCore = downloadBatch) = PlaylistDownloadCore(
        playlistEntriesReader = reader,
        mediaRepository = MediaRepositoryAccess { detailFeed },
        imageUrlProvider = imageUrlProvider,
        writer = writer,
        offlinePlaylistStore = store,
        downloadBatch = batch,
    )

    private val playlist = MediaItem(id = "pl-1", name = "Road movies", mediaType = MediaType.PLAYLIST)
    private val playlistDetail = MediaDetail(
        item = playlist,
        posterImageTag = "poster-tag",
        backdropImageTag = "backdrop-tag",
    )

    private fun entry(id: String) = PlaylistEntry(
        item = MediaItem(id = id, name = id, mediaType = MediaType.MOVIE),
        playlistItemId = "pli-$id",
    )

    private fun downloadOf(itemId: String, status: DownloadStatus) = DownloadItem(
        id = "dl-$itemId",
        mediaItemId = itemId,
        name = itemId,
        mediaType = MediaType.MOVIE,
        downloadUrl = "https://srv/$itemId",
        downloadPath = "/tmp/dl-$itemId",
        totalSizeBytes = 0,
        downloadedBytes = 0,
        status = status,
    )

    /** An open batch under no storage ceiling, with a per-item outcome table for the fan-out. */
    private fun batchReturning(outcomes: Map<String, BatchItemStart>) {
        coEvery { downloadBatch.openBatch() } returns
            BatchDownloadCore.Batch(qualityMaxBitrate = 8_000_000, budgetHint = null)
        coEvery { downloadBatch.startAll(any(), any()) } answers {
            firstArg<List<MediaItem>>().map { outcomes.getValue(it.id) }
        }
    }

    private fun detailResolves() {
        coEvery { detailFeed.getMediaDetail("pl-1", force = false) } returns Result.success(playlistDetail)
    }

    /** Pages of the entry list keyed by start index, read in page-size steps. */
    private fun pages(vararg pages: Pair<Int, PlaylistEntriesPage>) {
        for ((startIndex, page) in pages) {
            coEvery { reader.getPlaylistEntries("pl-1", startIndex = startIndex, limit = 200) } returns
                Result.success(page)
        }
    }

    private suspend fun savedList(): List<OfflinePlaylistEntryEntity> {
        val slot = slot<List<OfflinePlaylistEntryEntity>>()
        coVerify { entryDao.replaceAll("pl-1", capture(slot)) }
        return slot.captured
    }

    private suspend fun verifyNothingWritten() {
        coVerify(exactly = 0) { writer.saveOfflineMetadataForDetail(any(), any(), any()) }
        coVerify(exactly = 0) { entryDao.replaceAll(any(), any()) }
    }

    @Test
    fun `reads every page, starts each entry once, saves the whole list, and counts`() = runTest {
        val a = entry("a")
        val b = entry("b")
        val c = entry("c")
        val d = entry("d")
        detailResolves()
        // A short first page is not the end: the server's total says one more,
        // and the scan resumes right after the entries it has.
        pages(
            0 to PlaylistEntriesPage(listOf(a, b, c), totalRecordCount = 4),
            3 to PlaylistEntriesPage(listOf(d), totalRecordCount = 4),
        )
        batchReturning(
            mapOf(
                "a" to BatchItemStart.Started(a.item, downloadOf("a", DownloadStatus.PENDING)),
                "b" to BatchItemStart.Started(b.item, downloadOf("b", DownloadStatus.COMPLETED)),
                "c" to BatchItemStart.Unavailable(c.item),
                "d" to BatchItemStart.Started(d.item, downloadOf("d", DownloadStatus.DOWNLOADING)),
            ),
        )

        val result = core().startPlaylist("pl-1").getOrThrow()

        assertEquals(PlaylistDownloadResult(queued = 2, alreadyDownloaded = 1, unavailable = 1), result)
        coVerify(exactly = 1) { reader.getPlaylistEntries("pl-1", startIndex = 0, limit = 200) }
        coVerify(exactly = 1) { reader.getPlaylistEntries("pl-1", startIndex = 3, limit = 200) }
        coVerify(exactly = 1) { downloadBatch.startAll(listOf(a.item, b.item, c.item, d.item), any()) }
        assertEquals(listOf("a", "b", "c", "d"), savedList().map { it.itemId })
    }

    @Test
    fun `the saved list is every entry in order and the copy lands after the fan-out`() = runTest {
        val entries = listOf(entry("a"), entry("b"), entry("c"))
        detailResolves()
        pages(0 to PlaylistEntriesPage(entries, totalRecordCount = 3))
        batchReturning(
            mapOf(
                "a" to BatchItemStart.Started(entries[0].item, downloadOf("a", DownloadStatus.PENDING)),
                "b" to BatchItemStart.Unavailable(entries[1].item),
                "c" to BatchItemStart.Started(entries[2].item, downloadOf("c", DownloadStatus.COMPLETED)),
            ),
        )

        core().startPlaylist("pl-1").getOrThrow()

        // The copy is written last, so a prune mid-batch cannot drop it.
        coVerifyOrder {
            downloadBatch.startAll(any(), any())
            writer.saveOfflineMetadataForDetail(playlistDetail, "https://srv/poster", "https://srv/backdrop")
            entryDao.replaceAll("pl-1", any())
        }
        // Downloaded, unavailable, already on the device: all saved, in order.
        assertEquals(
            listOf("a", "b", "c"),
            savedList().map { it.itemId },
        )
        assertEquals(listOf(0, 1, 2), savedList().map { it.position })
    }

    @Test
    fun `an item listed twice is one download behind two saved positions`() = runTest {
        val twice = entry("twice")
        val other = entry("other")
        detailResolves()
        pages(0 to PlaylistEntriesPage(listOf(twice, other, twice), totalRecordCount = 3))
        batchReturning(
            mapOf(
                "twice" to BatchItemStart.Started(twice.item, downloadOf("twice", DownloadStatus.PENDING)),
                "other" to BatchItemStart.Started(other.item, downloadOf("other", DownloadStatus.PENDING)),
            ),
        )

        val result = core().startPlaylist("pl-1").getOrThrow()

        // Counts are of downloads, not positions.
        assertEquals(PlaylistDownloadResult(queued = 2, alreadyDownloaded = 0, unavailable = 0), result)
        coVerify(exactly = 1) { downloadBatch.startAll(listOf(twice.item, other.item), any()) }
        assertEquals(listOf("twice", "other", "twice"), savedList().map { it.itemId })
    }

    @Test
    fun `the sheet's selection narrows what is queued, never what is saved`() = runTest {
        val a = entry("a")
        val b = entry("b")
        val c = entry("c")
        detailResolves()
        pages(0 to PlaylistEntriesPage(listOf(a, b, c), totalRecordCount = 3))
        batchReturning(
            mapOf(
                "a" to BatchItemStart.Started(a.item, downloadOf("a", DownloadStatus.PENDING)),
                "b" to BatchItemStart.Started(b.item, downloadOf("b", DownloadStatus.PENDING)),
                "c" to BatchItemStart.Unavailable(c.item),
            ),
        )

        val result = core().startPlaylist("pl-1", entryItemIds = setOf("b")).getOrThrow()

        coVerify(exactly = 1) { downloadBatch.startAll(listOf(b.item), any()) }
        assertEquals(PlaylistDownloadResult(queued = 1, alreadyDownloaded = 0, unavailable = 0), result)
        assertEquals(listOf("a", "b", "c"), savedList().map { it.itemId })
    }

    @Test
    fun `the sheet's quality pick is the batch's start quality`() = runTest {
        detailResolves()
        pages(0 to PlaylistEntriesPage(listOf(entry("a")), totalRecordCount = 1))
        coEvery { downloadBatch.openBatch(DownloadQuality.LOW_480P) } returns
            BatchDownloadCore.Batch(qualityMaxBitrate = 1_500_000, budgetHint = null)
        coEvery { downloadBatch.startAll(any(), any()) } returns emptyList()

        core().startPlaylist("pl-1", quality = DownloadQuality.LOW_480P).getOrThrow()

        coVerify(exactly = 1) { downloadBatch.openBatch(DownloadQuality.LOW_480P) }
        coVerify(exactly = 0) { downloadBatch.openBatch(null) }
    }

    @Test
    fun `the estimate resolves each distinct entry once and emits its footprint`() = runTest {
        val twice = entry("twice")
        val other = entry("other")
        val unknown = entry("unknown")
        coEvery { detailFeed.getMediaDetail("twice", force = false) } returns
            Result.success(MediaDetail(item = twice.item, mediaSources = listOf(MediaSource(id = "s", name = "s", size = 7_000L, runTimeTicks = 50L))))
        coEvery { detailFeed.getMediaDetail("other", force = false) } returns
            Result.success(MediaDetail(item = other.item.copy(runTimeTicks = 90L)))
        coEvery { detailFeed.getMediaDetail("unknown", force = false) } returns
            Result.failure(IllegalStateException("offline"))
        val footprints = core(realBatch()).estimate(listOf(twice.item, other.item, twice.item, unknown.item)).toList()

        assertEquals(
            listOf(
                PlaylistItemFootprint("twice", sizeBytes = 7_000L),
                PlaylistItemFootprint("other", sizeBytes = null),
                PlaylistItemFootprint("unknown", sizeBytes = null),
            ).sortedBy { it.itemId },
            footprints.sortedBy { it.itemId },
        )
        coVerify(exactly = 1) { detailFeed.getMediaDetail("twice", force = false) }
    }

    @Test
    fun `a playlist already on the device still refreshes its copy`() = runTest {
        val a = entry("a")
        val b = entry("b")
        detailResolves()
        pages(0 to PlaylistEntriesPage(listOf(a, b), totalRecordCount = 2))
        batchReturning(
            mapOf(
                "a" to BatchItemStart.Started(a.item, downloadOf("a", DownloadStatus.COMPLETED)),
                "b" to BatchItemStart.Started(b.item, downloadOf("b", DownloadStatus.COMPLETED)),
            ),
        )

        val result = core().startPlaylist("pl-1").getOrThrow()

        assertEquals(PlaylistDownloadResult(queued = 0, alreadyDownloaded = 2, unavailable = 0), result)
        coVerify(exactly = 1) { writer.saveOfflineMetadataForDetail(playlistDetail, any(), any()) }
        assertEquals(listOf("a", "b"), savedList().map { it.itemId })
    }

    @Test
    fun `nothing is written when no entry could be queued`() = runTest {
        val a = entry("a")
        val b = entry("b")
        detailResolves()
        pages(0 to PlaylistEntriesPage(listOf(a, b), totalRecordCount = 2))
        batchReturning(
            mapOf(
                "a" to BatchItemStart.Unavailable(a.item),
                "b" to BatchItemStart.Unavailable(b.item),
            ),
        )

        val result = core().startPlaylist("pl-1").getOrThrow()

        assertEquals(PlaylistDownloadResult(queued = 0, alreadyDownloaded = 0, unavailable = 2), result)
        verifyNothingWritten()
    }

    @Test
    fun `a refused storage policy fails the batch before anything is read`() = runTest {
        coEvery { downloadBatch.openBatch() } throws IllegalStateException("Download limit reached")

        val failure = assertFailsWith<IllegalStateException> { core().startPlaylist("pl-1").getOrThrow() }

        assertEquals("Download limit reached", failure.message)
        coVerify(exactly = 0) { reader.getPlaylistEntries(any(), any(), any()) }
        coVerify(exactly = 0) { detailFeed.getMediaDetail(any(), any()) }
        coVerify(exactly = 0) { downloadBatch.startAll(any(), any()) }
        verifyNothingWritten()
    }

    @Test
    fun `a playlist detail that does not resolve fails the batch with nothing written`() = runTest {
        coEvery { downloadBatch.openBatch() } returns
            BatchDownloadCore.Batch(qualityMaxBitrate = 8_000_000, budgetHint = null)
        coEvery { detailFeed.getMediaDetail("pl-1", force = false) } returns
            Result.failure(IllegalStateException("offline"))
        pages(0 to PlaylistEntriesPage(listOf(entry("a")), totalRecordCount = 1))

        val result = core().startPlaylist("pl-1")

        assertTrue(result.isFailure)
        coVerify(exactly = 0) { downloadBatch.startAll(any(), any()) }
        verifyNothingWritten()
    }

    @Test
    fun `a page that fails to fetch fails the batch with nothing written`() = runTest {
        detailResolves()
        // A short page is followed to the total, right after the entries it has.
        pages(0 to PlaylistEntriesPage(listOf(entry("a")), totalRecordCount = 2))
        coEvery { reader.getPlaylistEntries("pl-1", startIndex = 1, limit = 200) } returns
            Result.failure(IllegalStateException("connection lost"))

        val result = core().startPlaylist("pl-1")

        assertTrue(result.isFailure)
        // No half list: the first page's entry is not started either.
        coVerify(exactly = 0) { downloadBatch.startAll(any(), any()) }
        verifyNothingWritten()
    }

    @Test
    fun `an empty page ends the scan even when the server over-reports its total`() = runTest {
        val a = entry("a")
        detailResolves()
        pages(
            0 to PlaylistEntriesPage(listOf(a), totalRecordCount = 1_000),
            1 to PlaylistEntriesPage(emptyList(), totalRecordCount = 1_000),
        )
        batchReturning(mapOf("a" to BatchItemStart.Started(a.item, downloadOf("a", DownloadStatus.PENDING))))

        val result = core().startPlaylist("pl-1").getOrThrow()

        assertEquals(PlaylistDownloadResult(queued = 1, alreadyDownloaded = 0, unavailable = 0), result)
        coVerify(exactly = 2) { reader.getPlaylistEntries(any(), any(), any()) }
        assertEquals(listOf("a"), savedList().map { it.itemId })
    }

    @Test
    fun `a withheld entry never makes the scan read its neighbours twice`() = runTest {
        val a = entry("a")
        val b = entry("b")
        detailResolves()
        // The server sent three rows and the parental rating kept one back:
        // the page carries two and says three. The scan steps by the three.
        pages(0 to PlaylistEntriesPage(listOf(a, b), totalRecordCount = 3, serverPageCount = 3))
        batchReturning(
            mapOf(
                "a" to BatchItemStart.Started(a.item, downloadOf("a", DownloadStatus.PENDING)),
                "b" to BatchItemStart.Started(b.item, downloadOf("b", DownloadStatus.PENDING)),
            ),
        )

        val result = core().startPlaylist("pl-1").getOrThrow()

        assertEquals(PlaylistDownloadResult(queued = 2, alreadyDownloaded = 0, unavailable = 0), result)
        coVerify(exactly = 1) { reader.getPlaylistEntries(any(), any(), any()) }
        assertEquals(listOf("a", "b"), savedList().map { it.itemId })
    }

    @Test
    fun `the playlist row is written with its own artwork urls`() = runTest {
        detailResolves()
        pages(0 to PlaylistEntriesPage(listOf(entry("a")), totalRecordCount = 1))
        batchReturning(
            mapOf("a" to BatchItemStart.Started(entry("a").item, downloadOf("a", DownloadStatus.PENDING))),
        )

        core().startPlaylist("pl-1").getOrThrow()

        coVerify(exactly = 1) {
            imageUrlProvider.getImageUrlOrNull("pl-1", "poster-tag")
            imageUrlProvider.getBackdropUrl("pl-1", 1280, "backdrop-tag")
        }
    }

    @Test
    fun `saveOnly skips batch transfers when retention removes an entry`() = runTest {
        val a = entry("a")
        val b = entry("b")
        detailResolves()
        pages(0 to PlaylistEntriesPage(listOf(a, b), totalRecordCount = 2))
        coEvery { writer.isLocallyAvailable("a") } returns true
        coEvery { writer.isLocallyAvailable("b") } returns false

        val result = core().startPlaylist("pl-1", setOf("a", "b"), DownloadQuality.ORIGINAL, saveOnly = true).getOrThrow()

        assertEquals(PlaylistDownloadResult(queued = 0, alreadyDownloaded = 1, unavailable = 1), result)
        coVerify(exactly = 0) { downloadBatch.openBatch(any()) }
        coVerify(exactly = 0) { downloadBatch.startAll(any(), any()) }
        assertEquals(listOf("a", "b"), savedList().map { it.itemId })
    }

    @Test
    fun `saveOnly writes nothing when no entries remain locally available`() = runTest {
        val a = entry("a")
        detailResolves()
        pages(0 to PlaylistEntriesPage(listOf(a), totalRecordCount = 1))
        coEvery { writer.isLocallyAvailable("a") } returns false

        val result = core().startPlaylist("pl-1", setOf("a"), DownloadQuality.ORIGINAL, saveOnly = true).getOrThrow()

        assertEquals(PlaylistDownloadResult(queued = 0, alreadyDownloaded = 0, unavailable = 1), result)
        coVerify(exactly = 0) { downloadBatch.openBatch(any()) }
        coVerify(exactly = 0) { downloadBatch.startAll(any(), any()) }
        coVerify(exactly = 0) { writer.saveOfflineMetadataForDetail(any(), any(), any()) }
        coVerify(exactly = 0) { entryDao.replaceAll(any(), any()) }
    }

    @Test
    fun `estimate caps concurrent detail reads at four across overlapping page calls`() = runTest {
        val active = java.util.concurrent.atomic.AtomicInteger(0)
        val peak = java.util.concurrent.atomic.AtomicInteger(0)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        coEvery { detailFeed.getMediaDetail(any(), force = false) } coAnswers {
            val now = active.incrementAndGet()
            peak.updateAndGet { maxOf(it, now) }
            gate.await()
            active.decrementAndGet()
            val id = firstArg<String>()
            Result.success(
                MediaDetail(
                    item = MediaItem(id = id, name = id, mediaType = MediaType.MOVIE),
                    mediaSources = listOf(MediaSource(id = "s-$id", name = "src", size = 100L)),
                ),
            )
        }
        // One REAL batch shared by both overlapping collectors: its permit
        // set is the cap (the retired estimatePermits semaphore's job).
        val instance = core(realBatch())
        val page1 = (1..4).map { entry("p1-$it").item }
        val page2 = (1..4).map { entry("p2-$it").item }

        coroutineScope {
            val a1 = launch { instance.estimate(page1).toList() }
            val a2 = launch { instance.estimate(page2).toList() }
            advanceUntilIdle()
            assertEquals(4, peak.get())
            gate.complete(Unit)
            a1.join()
            a2.join()
        }
    }
}

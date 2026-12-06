package com.raulshma.jellyplay.core.data.download

import com.raulshma.jellyplay.core.data.repository.StoragePolicy
import com.raulshma.jellyplay.core.data.util.DownloadDelegate
import com.raulshma.jellyplay.core.data.util.DownloadResult
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsSlice
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.maxBitrate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins [BatchDownloadCore] — the multi-item enqueue fan-out lifted out of
 * `DownloadRepositoryImpl.downloadSeries` so every batch (series, playlist)
 * rides the same ladder instead of a hand-copy. Rows:
 *  - [BatchDownloadCore.openBatch] enforces the storage cap ONCE, stamps the
 *    batch with the preference's max bitrate, and turns the returned
 *    current-bytes into the budget hint (null when neither ceiling is set);
 *  - [BatchDownloadCore.startAll] hands each item the batch quality, bundles
 *    every external subtitle (null selection), and forwards the budget hint;
 *  - the permit set caps in-flight items at four;
 *  - outcomes keep input order regardless of completion order;
 *  - an item that fails to resolve, has no startable source, or throws is
 *    reported [BatchItemStart.Unavailable] without aborting its siblings;
 *  - a CancellationException from an item cancels the caller (never masked
 *    as an Unavailable).
 */
class BatchDownloadCoreTest {

    private val delegate: DownloadDelegate = mockk()
    private val downloadsStore: DownloadsStore = mockk {
        every { downloads } returns MutableStateFlow(
            DownloadsSlice(downloadQuality = DownloadQuality.HIGH_1080P),
        )
    }
    private val storagePolicy: StoragePolicy = mockk()

    private fun core(resolveDetail: suspend (String) -> MediaDetail?) = BatchDownloadCore(
        resolveDetail = resolveDetail,
        delegate = delegate,
        downloadsStore = downloadsStore,
        storagePolicy = storagePolicy,
    )

    /** A batch under no storage ceiling: the policy returns -1 → no budget hint. */
    private suspend fun unlimitedBatch(): BatchDownloadCore.Batch {
        coEvery { storagePolicy.enforce() } returns -1L
        return core { null }.openBatch()
    }

    private fun item(id: String) = MediaItem(id = id, name = id, mediaType = MediaType.EPISODE)

    private fun detailOf(item: MediaItem) = MediaDetail(item = item, mediaSources = emptyList())

    private fun downloadOf(itemId: String) = DownloadItem(
        id = "dl-$itemId",
        mediaItemId = itemId,
        name = itemId,
        mediaType = MediaType.EPISODE,
        downloadUrl = "https://example.com/stream",
        downloadPath = "/tmp/dl-$itemId",
        totalSizeBytes = 0,
        downloadedBytes = 0,
        status = DownloadStatus.PENDING,
    )

    @Test
    fun `openBatch enforces the storage cap once and stamps quality and budget hint`() = runTest {
        coEvery { storagePolicy.enforce() } returns 4_096L

        val batch = core { null }.openBatch()

        assertEquals(DownloadQuality.HIGH_1080P.maxBitrate, batch.qualityMaxBitrate)
        assertEquals(4_096L, batch.budgetHint)
        coVerify(exactly = 1) { storagePolicy.enforce() }
    }

    @Test
    fun `openBatch leaves the budget hint null when neither ceiling is set`() = runTest {
        coEvery { storagePolicy.enforce() } returns -1L

        assertNull(core { null }.openBatch().budgetHint)
    }

    @Test
    fun `openBatch takes the sheet's quality over the stored default`() = runTest {
        coEvery { storagePolicy.enforce() } returns -1L

        val batch = core { null }.openBatch(DownloadQuality.LOW_480P)

        assertEquals(DownloadQuality.LOW_480P.maxBitrate, batch.qualityMaxBitrate)
    }

    @Test
    fun `openBatch lets a reached ceiling throw before any item is touched`() = runTest {
        coEvery { storagePolicy.enforce() } throws IllegalStateException("Download limit reached")
        val core = core { detailOf(item(it)) }

        val refused = runCatching { core.openBatch() }

        assertTrue(refused.isFailure)
        assertTrue(refused.exceptionOrNull() is IllegalStateException)
        coVerify(exactly = 0) { delegate.startOne(any(), any(), any(), any()) }
    }

    @Test
    fun `startAll forwards the batch quality, all subtitles, and the budget hint`() = runTest {
        val episode = item("e1")
        val detail = detailOf(episode)
        val download = downloadOf("e1")
        coEvery { delegate.startOne(detail, DownloadQuality.HIGH_1080P.maxBitrate, null, 4_096L) } returns
            DownloadResult(download, error = null)
        coEvery { storagePolicy.enforce() } returns 4_096L
        val core = core { detail }

        val outcomes = core.startAll(listOf(episode), core.openBatch())

        assertEquals(listOf(BatchItemStart.Started(episode, download)), outcomes)
        coVerify(exactly = 1) { delegate.startOne(detail, DownloadQuality.HIGH_1080P.maxBitrate, null, 4_096L) }
    }

    @Test
    fun `startAll caps in-flight items at four`() = runTest {
        var inFlight = 0
        var maxInFlight = 0
        val core = core {
            inFlight++
            maxInFlight = maxOf(maxInFlight, inFlight)
            delay(10)
            inFlight--
            null
        }
        val items = (1..16).map { item("e$it") }

        val outcomes = core.startAll(items, unlimitedBatch())

        assertEquals(items.map { BatchItemStart.Unavailable(it) }, outcomes)
        assertTrue(maxInFlight > 1, "items never ran concurrently — bound tracking is vacuous")
        assertTrue(maxInFlight <= 4, "max in-flight $maxInFlight exceeded the permit bound 4")
    }

    @Test
    fun `startAll keeps input order regardless of completion order`() = runTest {
        coEvery { delegate.startOne(any(), any(), null, any()) } answers {
            DownloadResult(downloadOf(firstArg<MediaDetail>().item.id), error = null)
        }
        // Earlier items finish last (virtual time).
        val core = core {
            delay((20 - it.removePrefix("e").toInt()).toLong())
            detailOf(item(it))
        }
        val items = (1..9).map { item("e$it") }

        val outcomes = core.startAll(items, unlimitedBatch())

        assertEquals(
            items.map { BatchItemStart.Started(it, downloadOf(it.id)) },
            outcomes,
        )
    }

    @Test
    fun `a failed item is Unavailable and its siblings still start`() = runTest {
        val ok = item("ok")
        val okDetail = detailOf(ok)
        val okDownload = downloadOf("ok")
        coEvery { delegate.startOne(okDetail, any(), null, any()) } returns DownloadResult(okDownload, error = null)
        // No usable media source = startOne yields NO request (null).
        coEvery { delegate.startOne(detailOf(item("no-source")), any(), null, any()) } returns null
        val core = core { id ->
            when (id) {
                "throws" -> error("resolve boom")
                "unresolvable" -> null
                else -> detailOf(item(id))
            }
        }

        val outcomes = core.startAll(
            listOf(item("unresolvable"), ok, item("throws"), item("no-source")),
            unlimitedBatch(),
        )

        assertEquals(
            listOf(
                BatchItemStart.Unavailable(item("unresolvable")),
                BatchItemStart.Started(ok, okDownload),
                BatchItemStart.Unavailable(item("throws")),
                BatchItemStart.Unavailable(item("no-source")),
            ),
            outcomes,
        )
        // Only the two items that resolved reached the delegate.
        coVerify(exactly = 2) { delegate.startOne(any(), any(), null, any()) }
    }

    @Test
    fun `a CancellationException from an item cancels the caller instead of counting as Unavailable`() = runTest {
        val core = core { throw CancellationException("navigated away") }

        val probe = async { core.startAll(listOf(item("e1"), item("e2")), unlimitedBatch()) }
        probe.join()

        assertTrue(probe.isCancelled, "a CancellationException must cancel the caller, not fail it")
    }
}

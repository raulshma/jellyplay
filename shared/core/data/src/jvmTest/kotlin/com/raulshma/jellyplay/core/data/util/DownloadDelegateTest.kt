package com.raulshma.jellyplay.core.data.util

import com.raulshma.jellyplay.core.data.repository.DownloadStartRequest
import com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriter
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PersonInfo
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.TrickplayInfo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.io.File

// V3 downloads conveyor: moved verbatim from the legacy :core:data shim's
// src/test (same package); JUnit4 asserts became kotlin.test and the dropped
// Context ctor param was removed at the move.

/**
 * Exercises the per-item download recipe through its real interface using a
 * hand-rolled fake [OfflineDownloadWriter]. This is the test surface the
 * previous god-interface dependency blocked: the recipe (start → enqueue →
 * bundle poster/backdrop/metadata/trickplay/subtitles/segments) can now be
 * driven end-to-end without mocking the 25-method DownloadRepository.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadDelegateTest {

    /** Records every write call so a test can assert the recipe in order. */
    private class RecordingWriter : OfflineDownloadWriter {
        val calls = mutableListOf<String>()
        // Nullable so the field can default without calling an outer-class
        // member; set explicitly by the test before each case.
        var startResult: Result<DownloadItem>? = null
        // Captures the stream list handed to downloadExternalSubtitles so a test
        // can assert the selectedSubtitleIndices narrowing.
        var recordedSubtitleStreams: List<MediaStream>? = null
        // Controls the subtitle-bundle outcome so a test can simulate failure.
        var subtitleBundleResult: Boolean = true
        var subtitleBundleThrows: Throwable? = null
        // Per-item image throws (keyed by the itemId handed to
        // downloadOfflineImage): "item-1" arms the poster leg, a person id
        // arms only that cast image.
        val imageThrowsByItemId = mutableMapOf<String, Throwable>()
        var trickplayThrows: Throwable? = null
        var segmentsThrows: Throwable? = null
        var markPendingThrows: Throwable? = null
        // Per-image-type result override for downloadOfflineImage: an absent
        // key yields the default local path, an explicit null a failed fetch.
        val imageResults = mutableMapOf<String, String?>()
        // Captures the value object handed to startDownload so tests can pin
        // the single episode-context guard (series linkage non-null only for
        // episodes).
        var lastStartRequest: DownloadStartRequest? = null
            private set
        // Last backdropUrl persisted via saveOfflineMediaDetail/Item.
        var lastSavedBackdrop: String? = null
            private set
        private fun result(): Result<DownloadItem> = startResult!!

        override suspend fun startDownload(request: DownloadStartRequest): Result<DownloadItem> {
            calls += "startDownload(${request.mediaItemId})"
            lastStartRequest = request
            return result()
        }

        override suspend fun saveOfflineMediaItem(
            item: MediaItem,
            imageUrl: String?,
            backdropUrl: String?,
            downloadPath: String?,
        ) {
            calls += "saveOfflineMediaItem(${item.id})"
            lastSavedBackdrop = backdropUrl
        }

        override suspend fun saveOfflineMediaDetail(
            detail: MediaDetail,
            imageUrl: String?,
            backdropUrl: String?,
        ) {
            calls += "saveOfflineMediaDetail(${detail.item.id})"
            lastSavedBackdrop = backdropUrl
        }

        override suspend fun downloadOfflineImage(
            itemId: String,
            imageType: String,
            maxWidth: Int,
            parentDir: File,
            fileName: String,
        ): String? {
            calls += "downloadOfflineImage($itemId,$imageType)"
            imageThrowsByItemId[itemId]?.let { throw it }
            return if (imageType in imageResults) imageResults[imageType] else "/tmp/$fileName"
        }

        override suspend fun downloadTrickplayData(
            itemId: String,
            trickplayInfo: TrickplayInfo,
            downloadPath: String,
        ): Boolean {
            calls += "downloadTrickplayData($itemId)"
            trickplayThrows?.let { throw it }
            return true
        }

        override suspend fun downloadExternalSubtitles(
            itemId: String,
            mediaSourceId: String,
            mediaStreams: List<MediaStream>,
            downloadPath: String,
        ): Boolean {
            recordedSubtitleStreams = mediaStreams
            calls += "downloadExternalSubtitles($itemId)"
            subtitleBundleThrows?.let { throw it }
            return subtitleBundleResult
        }

        override suspend fun downloadMediaSegments(itemId: String, downloadPath: String): Boolean {
            calls += "downloadMediaSegments($itemId)"
            segmentsThrows?.let { throw it }
            return true
        }

        override suspend fun markSubtitlesPending(itemId: String) {
            calls += "markSubtitlesPending($itemId)"
            markPendingThrows?.let { throw it }
        }

        override fun enqueueDownload(downloadId: String) {
            calls += "enqueueDownload($downloadId)"
        }

        // The port's read side — the recipe never reads back, so these are
        // surface-completing no-ops.
        override suspend fun loadLocalSubtitleManifest(
            downloadPath: String,
            itemId: String?,
        ): com.raulshma.jellyplay.core.model.OfflineSubtitleManifest? = null

        override suspend fun loadLocalSegments(itemId: String): List<com.raulshma.jellyplay.core.model.MediaSegment>? = null

        override suspend fun getDownloadFileInventory(itemId: String): com.raulshma.jellyplay.core.model.DownloadFileInventory =
            com.raulshma.jellyplay.core.model.DownloadFileInventory.EMPTY
    }

    private val playbackRepository: PlaybackRepository = mockk()
    private val imageUrlProvider: ImageUrlProvider = mockk()
    private val writer = RecordingWriter().apply { startResult = Result.success(pendingItem()) }

    // V3 downloads conveyor: the moved DownloadDelegate ctor has no Context
    // (it was only ever touched by android.util.Log, now behind the facade).
    private val delegate = DownloadDelegate(
        writer = writer,
        playbackRepository = playbackRepository,
        imageUrlProvider = imageUrlProvider,
    )

    @Test
    fun `executeDownload runs the full bundle recipe when start yields PENDING`() = runTest {
        val request = buildRequest(detailWithStreams = true, withTrickplay = true)
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        val result = delegate.executeDownload(request)

        // The recipe: start → enqueue → poster → backdrop → detail → trickplay
        // → subtitles → segments. Every artifact step runs because startDownload
        // returned PENDING (the signal that the transfer was actually queued).
        assertNotNull(result.downloadItem)
        assertNull(result.error)
        assertEquals(
            listOf(
                "startDownload(item-1)",
                "enqueueDownload(dl-1)",
                "downloadOfflineImage(item-1,Primary)",
                "downloadOfflineImage(item-1,Backdrop)",
                "saveOfflineMediaDetail(item-1)",
                "downloadTrickplayData(item-1)",
                "downloadExternalSubtitles(item-1)",
                "downloadMediaSegments(item-1)",
            ),
            writer.calls,
        )
    }

    @Test
    fun `executeDownload narrows bundled subtitles to the selected indices`() = runTest {
        // selectedSubtitleIndices drops only SUBTITLE streams outside the set;
        // non-subtitle streams (audio/video) always pass through, so the writer
        // — and the manifest it writes — record only the user's pick.
        val streams = listOf(
            MediaStream(index = 1, type = StreamType.SUBTITLE, isExternal = true),
            MediaStream(index = 2, type = StreamType.SUBTITLE, isExternal = true),
            MediaStream(index = 3, type = StreamType.SUBTITLE, isExternal = true),
            MediaStream(index = 4, type = StreamType.AUDIO),
        )
        val request = DownloadRequest(
            mediaItemId = "item-1",
            name = "Test",
            mediaType = MediaType.MOVIE.name,
            mediaSourceId = "src-1",
            downloadUrl = "https://stream",
            imageUrl = "https://img",
            imageBlurHash = null,
            mediaStreams = streams,
            detail = MediaDetail(
                item = MediaItem(id = "item-1", name = "Test", mediaType = MediaType.MOVIE),
                mediaSources = listOf(MediaSource(id = "src-1", name = "Source", container = "mkv")),
            ),
            container = "mkv",
            selectedSubtitleIndices = setOf(2),
        )
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        delegate.executeDownload(request)

        // Subtitle index 2 survives; 1 and 3 are dropped; the audio stream (4)
        // passes through unchanged.
        assertEquals(listOf(2, 4), writer.recordedSubtitleStreams?.map { it.index })
    }

    @Test
    fun `executeDownload marks subtitles pending when the subtitle bundle fails`() = runTest {
        // Without the rollback, the pre-seeded baseline masks the failure and
        // the item plays offline with no subtitles forever (see executeDownload).
        writer.subtitleBundleResult = false
        val request = buildRequest(detailWithStreams = true, withTrickplay = false)
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        delegate.executeDownload(request)

        assertTrue(writer.calls.contains("markSubtitlesPending(item-1)"))
    }

    @Test
    fun `executeDownload marks subtitles pending when the subtitle bundle throws`() = runTest {
        writer.subtitleBundleThrows = RuntimeException("network gone")
        val request = buildRequest(detailWithStreams = true, withTrickplay = false)

        val result = delegate.executeDownload(request)

        // The throw must not abort the recipe nor skip the rollback.
        assertNotNull(result.downloadItem)
        assertTrue(writer.calls.contains("downloadMediaSegments(item-1)"))
        assertTrue(writer.calls.contains("markSubtitlesPending(item-1)"))
    }

    @Test
    fun `executeDownload does not mark subtitles pending on a successful bundle`() = runTest {
        val request = buildRequest(detailWithStreams = true, withTrickplay = false)

        delegate.executeDownload(request)

        assertFalse(writer.calls.contains("markSubtitlesPending(item-1)"))
    }

    // ── CancellationException must propagate out of every bundle leg ──────
    // A cancelled caller (BatchDownloadCore contract: "a cancelled caller
    // cancels the whole map") must never receive a Started DownloadResult.
    // Each leg's writer throws CancellationException exactly as a cancelled
    // suspend writer would; the probe pattern (async + join) is the
    // BatchDownloadCoreTest precedent for asserting CE propagation.

    @Test
    fun `cancellation during the poster image leg propagates out of executeDownload`() = runTest {
        writer.imageThrowsByItemId["item-1"] = CancellationException("cancelled")
        val request = buildRequest(detailWithStreams = false, withTrickplay = false)
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        val probe = async { delegate.executeDownload(request) }
        probe.join()

        assertTrue(probe.isCancelled, "CE from the image leg must cancel the caller")
        assertFalse(writer.calls.contains("saveOfflineMediaDetail(item-1)"))
        assertFalse(writer.calls.contains("downloadMediaSegments(item-1)"))
    }

    @Test
    fun `cancellation during a cast image propagates out of executeDownload`() = runTest {
        writer.imageThrowsByItemId["person-1"] = CancellationException("cancelled")
        val base = buildRequest(detailWithStreams = false, withTrickplay = false)
        val request = base.copy(
            detail = base.detail?.copy(
                people = listOf(PersonInfo(id = "person-1", name = "Actor", type = "Actor", primaryImageTag = "tag-1")),
            ),
        )
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        val probe = async { delegate.executeDownload(request) }
        probe.join()

        assertTrue(probe.isCancelled, "CE from a cast image must cancel the caller")
        assertFalse(writer.calls.contains("saveOfflineMediaDetail(item-1)"))
    }

    @Test
    fun `cancellation during trickplay sync propagates out of executeDownload`() = runTest {
        writer.trickplayThrows = CancellationException("cancelled")
        val request = buildRequest(detailWithStreams = false, withTrickplay = true)
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        val probe = async { delegate.executeDownload(request) }
        probe.join()

        assertTrue(probe.isCancelled, "CE from trickplay sync must cancel the caller")
        assertFalse(writer.calls.contains("downloadMediaSegments(item-1)"))
    }

    @Test
    fun `cancellation during the subtitle bundle propagates out of executeDownload`() = runTest {
        writer.subtitleBundleThrows = CancellationException("cancelled")
        val request = buildRequest(detailWithStreams = true, withTrickplay = false)
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        val probe = async { delegate.executeDownload(request) }
        probe.join()

        assertTrue(probe.isCancelled, "CE from the subtitle bundle must cancel the caller")
        assertFalse(writer.calls.contains("markSubtitlesPending(item-1)"))
        assertFalse(writer.calls.contains("downloadMediaSegments(item-1)"))
    }

    @Test
    fun `cancellation while marking subtitles pending propagates out of executeDownload`() = runTest {
        writer.subtitleBundleResult = false
        writer.markPendingThrows = CancellationException("cancelled")
        val request = buildRequest(detailWithStreams = true, withTrickplay = false)
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        val probe = async { delegate.executeDownload(request) }
        probe.join()

        assertTrue(probe.isCancelled, "CE from markSubtitlesPending must cancel the caller")
        assertFalse(writer.calls.contains("downloadMediaSegments(item-1)"))
    }

    @Test
    fun `cancellation during segment sync propagates out of executeDownload`() = runTest {
        writer.segmentsThrows = CancellationException("cancelled")
        val request = buildRequest(detailWithStreams = false, withTrickplay = false)
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        val probe = async { delegate.executeDownload(request) }
        probe.join()

        assertTrue(probe.isCancelled, "CE from segment sync must cancel the caller")
        assertTrue(writer.calls.contains("downloadMediaSegments(item-1)"))
    }

    @Test
    fun `executeDownload skips the bundle when start returns a non-PENDING item`() = runTest {
        // A non-PENDING result means the item already existed (e.g. already
        // downloaded) — the artifact bundle must NOT re-run, or it would
        // re-fetch images / subtitles for an item that didn't just start.
        writer.startResult = Result.success(
            pendingItem().copy(status = DownloadStatus.COMPLETED),
        )
        val request = buildRequest(detailWithStreams = true, withTrickplay = true)

        val result = delegate.executeDownload(request)

        assertNotNull(result.downloadItem)
        // Only the start happens — no enqueue, no bundle.
        assertEquals(listOf("startDownload(item-1)"), writer.calls)
    }

    @Test
    fun `executeDownload bundles the episode's own backdrop and persists the local artifact`() = runTest {
        // #147 image parity: the online Continue Watching row asks the server
        // for the EPISODE's Backdrop, so the download must fetch the same
        // image as an artifact. Most servers have no episode backdrop — that
        // null case (persist null, no remote-URL fallback) is pinned by the
        // test below.
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"
        val request = buildRequest(
            detailWithStreams = false,
            withTrickplay = false,
            mediaType = MediaType.EPISODE,
        )

        val result = delegate.executeDownload(request)

        assertNotNull(result.downloadItem)
        assertTrue(writer.calls.contains("downloadOfflineImage(item-1,Primary)"))
        assertTrue(writer.calls.contains("downloadOfflineImage(item-1,Backdrop)"))
        assertTrue(writer.calls.contains("saveOfflineMediaDetail(item-1)"))
        assertEquals("/tmp/item-1_backdrop.jpg", writer.lastSavedBackdrop)
    }

    @Test
    fun `executeDownload persists a null episode backdrop when the server has none`() = runTest {
        // A failed/absent episode backdrop must NOT fall back to a dead remote
        // URL (episodes only): the offline home's CW card then falls back to
        // the episode's own primary via the wide card's fallback chain, while
        // the offline detail hero resolves the series backdrop at load time.
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"
        writer.imageResults["Backdrop"] = null
        val request = buildRequest(
            detailWithStreams = false,
            withTrickplay = false,
            mediaType = MediaType.EPISODE,
        )

        val result = delegate.executeDownload(request)

        assertNotNull(result.downloadItem)
        assertTrue(writer.calls.contains("downloadOfflineImage(item-1,Backdrop)"))
        assertTrue(writer.calls.contains("saveOfflineMediaDetail(item-1)"))
        assertNull(writer.lastSavedBackdrop)
    }

    @Test
    fun `executeDownload propagates the startDownload failure verbatim`() = runTest {
        writer.startResult = Result.failure(RuntimeException("disk full"))
        val request = buildRequest(detailWithStreams = false, withTrickplay = false)

        val result = delegate.executeDownload(request)

        assertNull(result.downloadItem)
        assertEquals("disk full", result.error)
        // No enqueue or bundle on failure.
        assertEquals(listOf("startDownload(item-1)"), writer.calls)
    }

    @Test
    fun `executeDownload persists minimal item when request carries no MediaDetail`() = runTest {
        // No detail → the recipe must not leave the download without an offline
        // row; it falls back to a minimal MediaItem stub instead of
        // saveOfflineMediaDetail.
        val request = DownloadRequest(
            mediaItemId = "item-1",
            name = "Test",
            mediaType = MediaType.MOVIE.name,
            mediaSourceId = "src-1",
            downloadUrl = "https://stream",
            imageUrl = "https://img",
            imageBlurHash = null,
        )
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"

        val result = delegate.executeDownload(request)

        assertNotNull(result.downloadItem)
        assertTrue(writer.calls.contains("saveOfflineMediaItem(item-1)"))
        // Detail path not taken.
        assertTrue(!writer.calls.contains("saveOfflineMediaDetail(item-1)"))
    }

    @Test
    fun `startOne returns null when no media source can build a request`() = runTest {
        // MediaDetail with no mediaSources → prepareDownloadRequest yields null
        // → startOne returns null so the caller (intake / series loop) can
        // decide whether that's an error or a skip.
        val detail = MediaDetail(
            item = MediaItem(id = "item-1", name = "Test", mediaType = MediaType.MOVIE),
            mediaSources = emptyList(),
        )

        val result = delegate.startOne(detail)

        assertNull(result)
    }

    @Test
    fun `prepareDownloadRequest uses the book download URL for BOOK items`() = runTest {
        // Books have no streamable media source — the transfer URL must come
        // from getBookDownloadUrl (the direct-download endpoint), never
        // getStreamUrl.
        coEvery { playbackRepository.getBookDownloadUrl("item-1") } returns "https://server/Items/item-1/Download?api_key=tok"
        coEvery { imageUrlProvider.getImageUrl("item-1", 300) } returns "https://img"
        // Real server payload: books carry NO MediaSources — the format only
        // rides detail.path. The fork must precede the source guard.
        val detail = MediaDetail(
            item = MediaItem(id = "item-1", name = "Test", mediaType = MediaType.BOOK),
            mediaSources = emptyList(),
            path = "/books/Some Comic.cbr",
        )

        val request = delegate.prepareDownloadRequest(detail)

        assertNotNull(request)
        assertEquals("https://server/Items/item-1/Download?api_key=tok", request.downloadUrl)
        assertEquals(MediaType.BOOK.name, request.mediaType)
        assertEquals("cbr", request.container)
        assertEquals("item-1", request.mediaSourceId)
        coVerify(exactly = 0) {
            playbackRepository.getStreamUrl(any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `startDownload request carries the series linkage for episodes`() = runTest {
        // The downloads row must link to its parent series/season — without
        // the link, deleteOfflineSeries (WHERE seriesId = :seriesId) finds no
        // rows and orphans episode files behind a deleted series.
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"
        val request = episodeRequest()

        delegate.executeDownload(request)

        val start = writer.lastStartRequest
        assertNotNull(start)
        assertEquals("ser-1", start.seriesId)
        assertEquals("sea-1", start.seasonId)
        assertEquals("Test Series", start.seriesName)
        assertEquals("Season 2", start.seasonName)
        assertEquals(3, start.episodeNumber)
        assertEquals(2, start.seasonNumber)
    }

    @Test
    fun `startDownload request nulls the series linkage for non-episodes even when the detail item carries it`() = runTest {
        // The single episode-context guard: a detail item that happens to
        // carry series fields must NOT leak them into a non-episode's
        // download row.
        coEvery { imageUrlProvider.getBackdropUrl(any(), any()) } returns "https://backdrop"
        val request = episodeRequest().copy(
            mediaType = MediaType.MOVIE.name,
            detail = requestDetail(MediaType.MOVIE),
        )

        delegate.executeDownload(request)

        val start = writer.lastStartRequest
        assertNotNull(start)
        assertNull(start.seriesId)
        assertNull(start.seasonId)
        assertNull(start.seriesName)
        assertNull(start.seasonName)
        assertNull(start.episodeNumber)
        assertNull(start.seasonNumber)
    }

    // --- helpers -------------------------------------------------------------

    /** A detail whose item carries the full series/season linkage context. */
    private fun requestDetail(mediaType: MediaType) = MediaDetail(
        item = MediaItem(
            id = "item-1",
            name = "Test",
            mediaType = mediaType,
            seriesId = "ser-1",
            seasonId = "sea-1",
            seriesName = "Test Series",
            seasonName = "Season 2",
            episodeNumber = 3,
            seasonNumber = 2,
        ),
        mediaSources = listOf(MediaSource(id = "src-1", name = "Source", container = "mkv")),
    )

    private fun episodeRequest(): DownloadRequest {
        val detail = requestDetail(MediaType.EPISODE)
        return DownloadRequest(
            mediaItemId = "item-1",
            name = "Test",
            mediaType = MediaType.EPISODE.name,
            mediaSourceId = "src-1",
            downloadUrl = "https://stream",
            imageUrl = "https://img",
            imageBlurHash = null,
            detail = detail,
            container = "mkv",
        )
    }

    private fun buildRequest(
        detailWithStreams: Boolean,
        withTrickplay: Boolean,
        mediaType: MediaType = MediaType.MOVIE,
    ): DownloadRequest {
        val streams = if (detailWithStreams) {
            listOf(MediaStream(index = 0, type = StreamType.SUBTITLE, isExternal = true))
        } else emptyList()
        val trickplay = if (withTrickplay) {
            TrickplayInfo(
                width = 320, height = 180,
                tileWidth = 10, tileHeight = 10,
                thumbnailCount = 0, interval = 10_000, bandwidth = 0,
            )
        } else null
        // Build the request + detail directly (instead of going through
        // prepareDownloadRequest, which would force mocking getStreamUrl /
        // getImageUrl). executeDownload only touches getBackdropUrl, mocked
        // per-test.
        val detail = MediaDetail(
            item = MediaItem(id = "item-1", name = "Test", mediaType = mediaType),
            mediaSources = listOf(
                MediaSource(
                    id = "src-1",
                    name = "Source",
                    container = "mkv",
                    mediaStreams = streams,
                    trickplayInfo = trickplay,
                ),
            ),
        )
        return DownloadRequest(
            mediaItemId = "item-1",
            name = "Test",
            mediaType = mediaType.name,
            mediaSourceId = "src-1",
            downloadUrl = "https://stream",
            imageUrl = "https://img",
            imageBlurHash = null,
            trickplayInfo = trickplay,
            mediaStreams = streams,
            detail = detail,
            container = "mkv",
        )
    }

    private fun pendingItem(): DownloadItem = DownloadItem(
        id = "dl-1",
        mediaItemId = "item-1",
        name = "Test",
        mediaType = MediaType.MOVIE,
        downloadUrl = "https://stream",
        downloadPath = "/tmp/dl-1/movie.mkv",
        totalSizeBytes = 0,
        downloadedBytes = 0,
        status = DownloadStatus.PENDING,
    )
}

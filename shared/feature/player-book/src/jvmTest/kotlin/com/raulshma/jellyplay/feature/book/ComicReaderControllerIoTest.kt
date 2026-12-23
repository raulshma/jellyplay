package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.datastore.reader.ReaderSlice
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.ComicInfo
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class ComicReaderControllerIoTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `controller open and non suspend close execute session work on ioDispatcher`() = runBlocking {
        val ioThreadName = "comic-test-io"
        val ioExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, ioThreadName) }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val openThreadName = AtomicReference<String?>(null)
        val closeThreadName = AtomicReference<String?>(null)
        val closeCount = AtomicInteger(0)
        val closeLatch = CountDownLatch(1)
        val session = object : ComicRenderSession {
            override val bookKey: String = BookSource.LocalChapter("c1").bookKey
            override val fingerprint: String = "fp1"
            override val pageCount: Int = 4
            override val regionDecoder: PageRegionDecoder = object : PageRegionDecoder {
                override fun supportsRegionDecode(pageIndex: Int) = true
                override suspend fun decodeRegion(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap =
                    ImageBitmap(100, 150)
                override suspend fun decodeFullBounded(pageIndex: Int, maxEdge: Int): ImageBitmap = ImageBitmap(100, 150)
                override suspend fun decodeSampledArgb(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>? = null
                override fun close() = Unit
            }
            override suspend fun probeMetrics(): List<LocalPageMetrics> = listOf(
                LocalPageMetrics(bookKey, fingerprint, 0, 800, 1200),
            )
            override suspend fun readComicInfo(): ComicInfo? = null
            override fun close() {
                closeThreadName.set(Thread.currentThread().name)
                closeCount.incrementAndGet()
                closeLatch.countDown()
            }
        }
        val opener = object : ComicSessionOpener {
            override suspend fun open(source: BookSource, format: BookFormat, onProgress: (Float?) -> Unit): ComicRenderSession {
                openThreadName.set(Thread.currentThread().name)
                return session
            }
        }
        val readerStore: ReaderStore = mockk(relaxed = true)
        every { readerStore.reader } returns MutableStateFlow(ReaderSlice())
        val mainDispatcher = UnconfinedTestDispatcher(mainDispatcherRule.testDispatcher.scheduler)
        val preferences = ReaderPreferences(readerStore, CoroutineScope(mainDispatcher))
        val controller = ComicReaderController(
            source = BookSource.LocalChapter("c1"),
            format = BookFormat.CBZ,
            preferences = preferences,
            sessionOpener = opener,
            chapterSequenceProvider = object : ChapterSequenceProvider {
                override suspend fun resolve(source: BookSource): ChapterSequence = EMPTY_CHAPTER_SEQUENCE
            },
            tileCacheRegistry = ComicTileCacheRegistry(maxBytes = 4L * 1024 * 1024),
            metricsRepository = null,
            localLibraryRepository = null,
            detailFeed = null,
            userDataWriteOperations = null,
            dispatcher = mainDispatcher,
            ioDispatcher = ioDispatcher,
        )

        try {
            withTimeout(5_000) { controller.session.filterNotNull().first() }
            assertTrue(openThreadName.get()?.startsWith(ioThreadName) == true, "open must run on ioDispatcher thread, was ${openThreadName.get()}")
            assertEquals(null, closeThreadName.get())

            controller.close()
            assertNull(controller.session.value)
            assertTrue(closeLatch.await(5, TimeUnit.SECONDS), "session close must run on IO executor")
            assertTrue(closeThreadName.get()?.startsWith(ioThreadName) == true, "close must run on ioDispatcher thread, was ${closeThreadName.get()}")
            assertEquals(1, closeCount.get())
            controller.close()
            assertEquals(1, closeCount.get(), "close is idempotent")
        } finally {
            controller.close()
            ioDispatcher.close()
        }
        Unit
    }

    @Test
    fun `JvmComicSessionOpener open hops to its ioDispatcher`() = runBlocking {
        val ioThreadName = "jvm-opener-io"
        val ioExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, ioThreadName) }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val seenThread = AtomicReference<String?>(null)
        val detailFeed: DetailFeed = mockk()
        coEvery { detailFeed.getMediaDetail(any(), any()) } answers {
            seenThread.set(Thread.currentThread().name)
            Result.failure<MediaDetail>(IOException("stop after recording thread"))
        }

        val opener = JvmComicSessionOpener(
            detailFeed = detailFeed,
            playbackRepository = mockk(relaxed = true),
            playbackIdentity = mockk(relaxed = true),
            contentResolver = mockk(relaxed = true),
            documentOpener = mockk(relaxed = true),
            localLibraryRepository = null,
            metricsRepository = mockk<LocalPageMetricsRepository>(relaxed = true),
            rarEntryReaderFactory = null,
            desktop = true,
            ioDispatcher = ioDispatcher,
            extractionCache = null,
        )
        try {
            val result = opener.open(BookSource.Jellyfin("j1"), BookFormat.CBZ, onProgress = {})
            assertNull(result)
            assertTrue(seenThread.get()?.startsWith(ioThreadName) == true, "open must run on ioDispatcher thread, was ${seenThread.get()}")
        } finally {
            ioDispatcher.close()
        }
        Unit
    }

    @Test
    fun `close during blocking open never leaks or reattaches the late session handle`() = runBlocking {
        val ioExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "comic-race-io") }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val openStarted = CountDownLatch(1)
        val releaseOpen = CountDownLatch(1)
        val closeLatch = CountDownLatch(1)
        val closeCount = AtomicInteger(0)
        val closeThreadName = AtomicReference<String?>(null)
        val session = object : ComicRenderSession {
            override val bookKey: String = BookSource.LocalChapter("c1").bookKey
            override val fingerprint: String = "fp-race"
            override val pageCount: Int = 2
            override val regionDecoder: PageRegionDecoder = object : PageRegionDecoder {
                override fun supportsRegionDecode(pageIndex: Int) = true
                override suspend fun decodeRegion(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap =
                    ImageBitmap(100, 150)
                override suspend fun decodeFullBounded(pageIndex: Int, maxEdge: Int): ImageBitmap = ImageBitmap(100, 150)
                override suspend fun decodeSampledArgb(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>? = null
                override fun close() = Unit
            }
            override suspend fun probeMetrics(): List<LocalPageMetrics> = emptyList()
            override suspend fun readComicInfo(): ComicInfo? = null
            override fun close() {
                closeThreadName.set(Thread.currentThread().name)
                closeCount.incrementAndGet()
                closeLatch.countDown()
            }
        }
        val opener = object : ComicSessionOpener {
            override suspend fun open(source: BookSource, format: BookFormat, onProgress: (Float?) -> Unit): ComicRenderSession {
                openStarted.countDown()
                releaseOpen.await(5, TimeUnit.SECONDS)
                return session
            }
        }
        val readerStore: ReaderStore = mockk(relaxed = true)
        every { readerStore.reader } returns MutableStateFlow(ReaderSlice())
        val mainDispatcher = UnconfinedTestDispatcher(mainDispatcherRule.testDispatcher.scheduler)
        val preferences = ReaderPreferences(readerStore, CoroutineScope(mainDispatcher))
        val controller = ComicReaderController(
            source = BookSource.LocalChapter("c1"),
            format = BookFormat.CBZ,
            preferences = preferences,
            sessionOpener = opener,
            chapterSequenceProvider = object : ChapterSequenceProvider {
                override suspend fun resolve(source: BookSource): ChapterSequence = EMPTY_CHAPTER_SEQUENCE
            },
            tileCacheRegistry = ComicTileCacheRegistry(maxBytes = 4L * 1024 * 1024),
            metricsRepository = null,
            localLibraryRepository = null,
            detailFeed = null,
            userDataWriteOperations = null,
            dispatcher = mainDispatcher,
            ioDispatcher = ioDispatcher,
        )

        try {
            assertTrue(openStarted.await(5, TimeUnit.SECONDS), "initial open must reach blocking opener on IO")
            controller.close()
            assertNull(controller.session.value)
            releaseOpen.countDown()
            assertTrue(closeLatch.await(5, TimeUnit.SECONDS), "late handle from cancelled open must be closed")
            assertEquals(1, closeCount.get(), "late handle closed exactly once")
            assertTrue(closeThreadName.get()?.startsWith("comic-race-io") == true, "late close must run on ioDispatcher thread, was ${closeThreadName.get()}")
            assertNull(controller.session.value, "late handle never attaches after close")
        } finally {
            releaseOpen.countDown()
            controller.close()
            ioDispatcher.close()
        }
        Unit
    }
}

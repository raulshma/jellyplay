package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ImageBitmap
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataWriteOperations
import com.raulshma.jellyplay.core.datastore.reader.AutoSpreadMode
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.datastore.reader.ReaderSlice
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.ComicInfo
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class ComicReaderControllerTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `comic progress fraction counts viewed page one-based and clamps`() {
        assertEquals(0f, comicProgressFraction(0, 0))
        assertEquals(0.1f, comicProgressFraction(0, 10))
        assertEquals(0.95f, comicProgressFraction(94, 100), 0.0001f)
        assertEquals(1f, comicProgressFraction(99, 100))
        assertEquals(1f, comicProgressFraction(120, 100))
    }

    @Test
    fun `aspect heuristic uses non-cover sorted median`() {
        val tallPages = listOf(
            metrics(2, 800, 2400),
            metrics(1, 800, 2200),
            metrics(0, 2000, 1000),
            metrics(3, 800, 2600),
        )
        assertTrue(suggestsWebtoonAspectFromMetrics(tallPages))

        val widePages = listOf(
            metrics(0, 800, 2400),
            metrics(1, 1200, 900),
            metrics(2, 1200, 1000),
            metrics(3, 1200, 1100),
            metrics(4, 1200, 1200),
            metrics(5, 800, 4000),
        )
        assertFalse(suggestsWebtoonAspectFromMetrics(widePages))
        assertFalse(suggestsWebtoonAspectFromMetrics(emptyList()))
    }

    @Test
    fun `explicit layout disables auto spread`() {
        val explicit = SeriesReaderProfile(autoSpread = AutoSpreadMode.LANDSCAPE_ONLY)
            .withExplicitLayout(ReadingLayout.DOUBLE)
        assertEquals(ReadingLayout.DOUBLE, explicit.layout)
        assertEquals(AutoSpreadMode.OFF, explicit.autoSpread)
    }

    @Test
    fun `auto mark policy respects D15 source matrix and threshold`() {
        val on = profile(autoMarkRead = true, thresholdPct = 95)
        val local = BookSource.LocalChapter("ch1")
        val jellySeries = BookSource.Jellyfin("j1")
        val jellySolo = BookSource.Jellyfin("j2")

        assertFalse(shouldAutoMarkComicRead(local, BookFormat.CBZ, on, alreadyMarked = true, isJellyfinSeriesBook = false, isLastPage = true, progressFraction = 1f))
        assertFalse(shouldAutoMarkComicRead(local, BookFormat.EPUB, on, alreadyMarked = false, isJellyfinSeriesBook = true, isLastPage = true, progressFraction = 1f))
        assertFalse(shouldAutoMarkComicRead(local, BookFormat.PDF, on, alreadyMarked = false, isJellyfinSeriesBook = true, isLastPage = true, progressFraction = 1f))
        assertFalse(shouldAutoMarkComicRead(jellySolo, BookFormat.CBZ, on, alreadyMarked = false, isJellyfinSeriesBook = false, isLastPage = true, progressFraction = 1f))

        assertTrue(shouldAutoMarkComicRead(jellySeries, BookFormat.CBR, on, alreadyMarked = false, isJellyfinSeriesBook = true, isLastPage = false, progressFraction = 0.95f))
        assertFalse(shouldAutoMarkComicRead(jellySeries, BookFormat.CBZ, on, alreadyMarked = false, isJellyfinSeriesBook = true, isLastPage = false, progressFraction = 0.949f))
        assertTrue(shouldAutoMarkComicRead(local, BookFormat.CBZ, on, alreadyMarked = false, isJellyfinSeriesBook = false, isLastPage = true, progressFraction = 1f))

        val off = profile(autoMarkRead = false, thresholdPct = 95)
        assertFalse(shouldAutoMarkComicRead(local, BookFormat.CBZ, off, alreadyMarked = false, isJellyfinSeriesBook = false, isLastPage = true, progressFraction = 1f))
    }

    @Test
    fun `preload policy requires threshold pref next link and not yet preloaded`() {
        val enabled = profile(preloadNextChapter = true)
        val next = ChapterLink(BookSource.LocalChapter("next"), "Next")
        assertFalse(shouldPreloadNextChapter(enabled, next, 0.79f, alreadyPreloaded = false))
        assertTrue(shouldPreloadNextChapter(enabled, next, 0.8f, alreadyPreloaded = false))
        assertTrue(shouldPreloadNextChapter(enabled, next, 0.5f, alreadyPreloaded = false, pagesRemaining = 5))
        assertFalse(shouldPreloadNextChapter(enabled, next, 0.5f, alreadyPreloaded = false, pagesRemaining = 6))
        assertFalse(shouldPreloadNextChapter(enabled, next, 0.95f, alreadyPreloaded = true))
        assertFalse(shouldPreloadNextChapter(enabled, null, 0.95f, alreadyPreloaded = false))
        assertFalse(shouldPreloadNextChapter(profile(preloadNextChapter = false), next, 0.95f, alreadyPreloaded = false))
    }

    @Test
    fun `seamless handoff preserves scroll continuity even without a preloaded session`() {
        val handoff = ComicSessionHandoff()
        val continuity = WebtoonScrollContinuity(pageIndex = 2, scrollOffsetPx = 384)
        val next = BookSource.LocalChapter("next")
        handoff.offer(
            SeamlessHandoff(
                targetBookKey = next.bookKey,
                preloaded = null,
                continuity = continuity,
            ),
        )
        // A controller recreated for any other chapter must not consume it.
        assertEquals(null, handoff.takeFor(BookSource.LocalChapter("current")))
        val taken = handoff.takeFor(next)
        assertEquals(continuity, taken?.continuity)
        assertEquals(null, handoff.takeFor(next))
    }

    @Test
    fun `webtoon mode keeps preloaded next chapter live and handoff skips reopening`() = runTest {
        val currentSource = BookSource.LocalChapter("c1")
        val nextSource = BookSource.LocalChapter("c2")
        val currentSession = FakeComicSession(bookKey = currentSource.bookKey, pageCount = 10)
        val nextSession = FakeComicSession(bookKey = nextSource.bookKey, pageCount = 6)
        val multiOpener = object : ComicSessionOpener {
            override suspend fun open(
                source: BookSource,
                format: BookFormat,
                onProgress: (Float?) -> Unit,
            ): ComicRenderSession? = when (source.bookKey) {
                currentSource.bookKey -> currentSession
                nextSource.bookKey -> nextSession
                else -> null
            }
        }
        val nextLink = ChapterLink(nextSource, "Chapter 2")
        val harness = harness(
            localChapterId = "c1",
            sequence = ChapterSequence(current = ChapterLink(currentSource, "Chapter 1"), previous = null, next = nextLink),
            opener = multiOpener,
        )
        coEvery { harness.localRepo.getChapter("c2") } returns localChapter("c2", LocalEntryFormat.CBZ)
        harness.controller.setMode(ProfileScope.GLOBAL, ComicReadingMode.WEBTOON)
        harness.controller.setPreloadNextChapter(true)
        harness.advance()
        harness.controller.onPageChanged(realPageIndex = 8, pageCount = 10)
        harness.advance()

        val preloaded = harness.controller.nextChapter.value
        assertTrue(preloaded != null, "webtoon preload should retain live next chapter")
        assertFalse(nextSession.closed, "retained next session must stay open for inline scrolling")
        assertEquals(6, preloaded.metrics.size)

        val taken = harness.controller.takePreloadedNextChapter(nextSource)
        assertTrue(taken != null && taken.session === nextSession)
        assertEquals(null, harness.controller.nextChapter.value)
        harness.controller.close()
        harness.advance()
        assertFalse(nextSession.closed, "handed-off session belongs to successor controller")

        // Successor controller initialized with preloaded chapter never calls sessionOpener.open.
        val successorOpener = mockk<ComicSessionOpener>()
        val successor = ComicReaderController(
            source = nextSource,
            format = BookFormat.CBZ,
            preferences = harness.preferences,
            sessionOpener = successorOpener,
            chapterSequenceProvider = object : ChapterSequenceProvider {
                override suspend fun resolve(source: BookSource) = EMPTY_CHAPTER_SEQUENCE
            },
            tileCacheRegistry = harness.tileCacheRegistry,
            metricsRepository = null,
            localLibraryRepository = harness.localRepo,
            detailFeed = null,
            userDataWriteOperations = harness.userData,
            dispatcher = harness.testDispatcher,
            ioDispatcher = harness.testDispatcher,
            initialPreloaded = taken,
        )
        harness.advance()
        assertTrue(successor.session.value === nextSession)
        assertEquals(6, successor.metrics.value.size)
        assertTrue(successor.metricsProbeComplete.value)
        coVerify(exactly = 0) { successorOpener.open(any(), any(), any()) }
        successor.close()
        harness.advance()
        assertTrue(nextSession.closed)
    }

    @Test
    fun `6-page chapter preloads immediately and leaving webtoon closes unused live next chapter`() = runTest {
        val currentSource = BookSource.LocalChapter("c1")
        val nextSource = BookSource.LocalChapter("c2")
        val currentSession = FakeComicSession(bookKey = currentSource.bookKey, pageCount = 6)
        val nextSession = FakeComicSession(bookKey = nextSource.bookKey, pageCount = 4)
        val multiOpener = object : ComicSessionOpener {
            override suspend fun open(
                source: BookSource,
                format: BookFormat,
                onProgress: (Float?) -> Unit,
            ): ComicRenderSession? = when (source.bookKey) {
                currentSource.bookKey -> currentSession
                nextSource.bookKey -> nextSession
                else -> null
            }
        }
        val nextLink = ChapterLink(nextSource, "Chapter 2")
        val harness = harness(
            localChapterId = "c1",
            sequence = ChapterSequence(current = ChapterLink(currentSource, "Chapter 1"), previous = null, next = nextLink),
            opener = multiOpener,
        )
        coEvery { harness.localRepo.getChapter("c2") } returns localChapter("c2", LocalEntryFormat.CBZ)
        harness.controller.setMode(ProfileScope.GLOBAL, ComicReadingMode.WEBTOON)
        harness.controller.setPreloadNextChapter(true)
        harness.controller.setPreloadTargetWidth(720)
        harness.advance()

        assertTrue(harness.controller.metricsProbeComplete.value)
        assertTrue(harness.controller.nextChapter.value != null, "6-page chapter has pagesRemaining == 5 and should preload")
        assertFalse(nextSession.closed)

        harness.controller.setMode(ProfileScope.GLOBAL, ComicReadingMode.PAGED_LTR)
        harness.advance()
        assertEquals(null, harness.controller.nextChapter.value)
        assertTrue(nextSession.closed, "leaving webtoon mode should close unused live next session")

        harness.controller.close()
        harness.advance()
    }

    @Test
    fun `scoped layout and mode writes land synchronously and clear empty overrides`() = runTest {
        val harness = harness(localChapterId = "c1")

        harness.controller.setMode(ProfileScope.CHAPTER, ComicReadingMode.PAGED_RTL)
        harness.controller.setLayout(ProfileScope.CHAPTER, ReadingLayout.DOUBLE)
        assertEquals(ComicReadingMode.PAGED_RTL, harness.preferences.snapshot.value.global.chapterOverrides.values.single().mode)
        harness.advance()

        assertEquals(ComicReadingMode.PAGED_RTL, harness.controller.profile.value.mode)
        assertEquals(ReadingLayout.DOUBLE, harness.controller.profile.value.layout)
        assertEquals(AutoSpreadMode.OFF, harness.controller.profile.value.autoSpread)
        assertEquals(AutoSpreadMode.OFF, harness.controller.profile.value.autoSpread)
        assertEquals(BookSource.LocalChapter("c1").bookKey, harness.preferences.snapshot.value.global.chapterOverrides.keys.single())

        harness.controller.setLayout(ProfileScope.SERIES, ReadingLayout.SINGLE)
        val seriesProfile = harness.preferences.snapshot.value.global.seriesProfiles["series-1"]
        assertEquals(ReadingLayout.SINGLE, seriesProfile?.layout)
        assertEquals(AutoSpreadMode.OFF, seriesProfile?.autoSpread)

        harness.controller.setAutoMarkRead(ProfileScope.GLOBAL, false)
        assertEquals(false, harness.preferences.snapshot.value.global.autoMarkRead)
        harness.advance()
        assertFalse(harness.controller.profile.value.autoMarkRead)

        // Threshold is a global-only axis: the controller delegates to
        // preferences (which clamps into 50..100) and the profile fold reads it back.
        harness.controller.setAutoMarkReadThresholdPct(80)
        assertEquals(80, harness.preferences.snapshot.value.global.autoMarkReadThresholdPct)
        harness.advance()
        assertEquals(80, harness.controller.profile.value.autoMarkReadThresholdPct)
        harness.controller.setAutoMarkReadThresholdPct(10)
        assertEquals(ReaderStore.MIN_AUTO_MARK_READ_THRESHOLD_PCT, harness.preferences.snapshot.value.global.autoMarkReadThresholdPct)

        harness.close()
        harness.advance()
    }

    @Test
    fun `local auto mark read fires once per book and never touches Jellyfin user data`() = runTest {
        val harness = harness(localChapterId = "c1", autoMarkDefault = true)
        harness.advance()

        harness.controller.onPageChanged(0, 100)
        harness.advance()
        coVerify(exactly = 0) { harness.localRepo.setChaptersRead(any(), any()) }

        harness.controller.onPageChanged(94, 100)
        harness.advance()
        harness.controller.onPageChanged(99, 100)
        harness.controller.onChapterTransitionConfirmed()
        harness.advance()

        coVerify(exactly = 1) { harness.localRepo.setChaptersRead(listOf("c1"), true) }
        coVerify(exactly = 0) { harness.userData.markPlayed(any()) }
        harness.close()
    }

    @Test
    fun `jellyfin standalone book never auto marks while series book marks once`() = runTest {
        val standalone = harness(jellyfinId = "solo", jellyfinParentId = null, autoMarkDefault = true)
        standalone.advance()
        standalone.controller.onPageChanged(99, 100)
        standalone.controller.onChapterTransitionConfirmed()
        standalone.advance()
        coVerify(exactly = 0) { standalone.userData.markPlayed(any()) }
        standalone.close()

        val inSeries = harness(jellyfinId = "ep5", jellyfinParentId = "series-j", autoMarkDefault = true)
        inSeries.advance()
        inSeries.controller.onPageChanged(99, 100)
        inSeries.controller.onPageChanged(99, 100)
        inSeries.advance()
        coVerify(exactly = 1) { inSeries.userData.markPlayed("ep5") }
        inSeries.close()
    }

    @Test
    fun `series root ComicInfo reading mode is the auto hint and the chapter embedded one only fills in`() = runTest {
        // Root declares RTL, the chapter's embedded file says webtoon: the root wins.
        val rootWins = harness(
            localChapterId = "c1",
            opener = opening(FakeComicSession(bookKey = "book-c1", comicInfo = ComicInfo(web = "Yes"))),
            series = localSeries(comicInfoManga = "YesAndRightToLeft"),
        )
        rootWins.advance()
        assertEquals(ComicReadingMode.PAGED_RTL, rootWins.controller.profile.value.mode)

        // A webtoon root likewise outranks the embedded file.
        val webRoot = harness(
            localChapterId = "c1",
            opener = opening(FakeComicSession(bookKey = "book-c1", comicInfo = ComicInfo(manga = "YesAndRightToLeft"))),
            series = localSeries(comicInfoWeb = true),
        )
        webRoot.advance()
        assertEquals(ComicReadingMode.WEBTOON, webRoot.controller.profile.value.mode)

        // The root names no mode (plain manga or nothing): the embedded file decides.
        val embeddedOnly = harness(
            localChapterId = "c1",
            opener = opening(FakeComicSession(bookKey = "book-c1", comicInfo = ComicInfo(web = "Yes"))),
            series = localSeries(comicInfoManga = "Yes"),
        )
        embeddedOnly.advance()
        assertEquals(ComicReadingMode.WEBTOON, embeddedOnly.controller.profile.value.mode)

        // No metadata anywhere: the global default stands.
        val bare = harness(localChapterId = "c1", series = localSeries())
        bare.advance()
        assertEquals(ReaderSlice().comicMode, bare.controller.profile.value.mode)

        listOf(rootWins, webRoot, embeddedOnly, bare).forEach { it.close() }
    }

    @Test
    fun `preload at eighty percent warms shared tile cache closes temp session and goes READY`() = runTest {
        val nextId = "c2"
        val nextSource = BookSource.LocalChapter(nextId)
        val mainSession = FakeComicSession(bookKey = "book-c1")
        val nextSession = FakeComicSession(bookKey = nextSource.bookKey)
        var nextOpenCount = 0
        val sequence = ChapterSequence(
            current = ChapterLink(BookSource.LocalChapter("c1"), "One"),
            previous = null,
            next = ChapterLink(nextSource, "Two"),
        )
        val sharedCacheRegistry = ComicTileCacheRegistry(maxBytes = 16L * 1024 * 1024)
        val harness = harness(
            localChapterId = "c1",
            sequence = sequence,
            tileCacheRegistry = sharedCacheRegistry,
            opener = object : ComicSessionOpener {
                override suspend fun open(source: BookSource, format: BookFormat, onProgress: (Float?) -> Unit): ComicRenderSession? =
                    if (source == nextSource) {
                        nextOpenCount++
                        nextSession
                    } else {
                        mainSession
                    }
            },
        )
        coEvery { harness.localRepo.getChapter("c2") } returns localChapter("c2", LocalEntryFormat.CBZ)
        harness.advance()

        assertEquals(ChapterPreloadState.IDLE, harness.controller.preloadState.value)
        harness.controller.onPageChanged(78, 100)
        harness.advance()
        assertEquals(0, nextSession.decoder.regionCalls.size)

        harness.controller.onPageChanged(80, 100)
        harness.advance()

        assertEquals(ChapterPreloadState.READY, harness.controller.preloadState.value)
        assertTrue(nextSession.closed)
        assertFalse(mainSession.closed)
        assertTrue(nextSession.decoder.regionCalls.containsAll(listOf(0, 1)))

        harness.controller.onPageChanged(85, 100)
        harness.advance()
        assertEquals(1, nextOpenCount)

        // A fresh session on the same shared cache hits preloaded page bitmaps without decoding.
        val reopenedDecoder = RecordingDecoder()
        val reopened = object : ComicPageBackend {
            override val bookKey: String = nextSource.bookKey
            override val fingerprint: String = nextSession.fingerprint
            override val pageCount: Int = nextSession.pageCount
            override val regionDecoder: PageRegionDecoder = reopenedDecoder
            override suspend fun probeMetrics(): List<LocalPageMetrics> = emptyList()
        }
        val loader = ComicTileLoader(sharedCacheRegistry.tileCache, null, mainDispatcherRule.testDispatcher)
        val cached = loader.loadPageBitmap(
            backend = reopened,
            pageIndex = 0,
            targetWidthPx = 1080,
            metrics = metrics(0, 800, 1200, bookKey = nextSource.bookKey),
        )
        assertTrue(cached != null)
        assertTrue(reopenedDecoder.regionCalls.isEmpty())
        harness.close()
        harness.advance()
    }

    @Test
    fun `preload skips non comic next chapter and resets to IDLE`() = runTest {
        val nextSource = BookSource.LocalChapter("c2-pdf")
        val harness = harness(
            localChapterId = "c1",
            sequence = ChapterSequence(null, null, ChapterLink(nextSource, "PDF next")),
        )
        coEvery { harness.localRepo.getChapter("c2-pdf") } returns localChapter("c2-pdf", LocalEntryFormat.PDF)
        harness.advance()
        harness.controller.onPageChanged(95, 100)
        harness.advance()

        assertEquals(ChapterPreloadState.IDLE, harness.controller.preloadState.value)
        coVerify(exactly = 1) { harness.sessionOpener.open(BookSource.LocalChapter("c1"), any(), any()) }
        harness.close()
        harness.advance()
    }

    @Test
    fun `global mode writes never plant per book direction rows and switch to webtoon`() = runTest {
        val bookKey = BookSource.LocalChapter("c1").bookKey
        val harness = harness(localChapterId = "c1")
        harness.preferences.attach(bookKey)
        harness.advance()

        harness.controller.setMode(ProfileScope.GLOBAL, ComicReadingMode.PAGED_RTL)
        harness.advance()
        assertEquals(ComicReadingMode.PAGED_RTL, harness.controller.profile.value.mode)
        assertTrue(harness.preferences.snapshot.value.global.readingDirections.isEmpty())
        assertFalse(harness.preferences.snapshot.value.directionPinned)

        harness.controller.setMode(ProfileScope.GLOBAL, ComicReadingMode.WEBTOON)
        harness.advance()
        assertEquals(ComicReadingMode.WEBTOON, harness.controller.profile.value.mode)
        assertTrue(harness.preferences.snapshot.value.global.readingDirections.isEmpty())
        coVerify(exactly = 0) { harness.readerStore.setReadingDirection(any(), any()) }
        coVerify { harness.readerStore.setComicMode(ComicReadingMode.WEBTOON) }

        harness.close()
        harness.advance()
    }

    @Test
    fun `global layout writes drive auto spread without per book reading layout rows`() = runTest {
        val bookKey = BookSource.LocalChapter("c1").bookKey
        val harness = harness(localChapterId = "c1")
        harness.preferences.attach(bookKey)
        harness.advance()

        harness.controller.setLayout(ProfileScope.GLOBAL, ReadingLayout.DOUBLE)
        harness.advance()
        assertEquals(AutoSpreadMode.ALWAYS, harness.preferences.snapshot.value.global.autoSpread)
        assertTrue(harness.preferences.snapshot.value.global.readingLayouts.isEmpty())
        var p = harness.controller.profile.value
        assertEquals(ReadingLayout.DOUBLE, effectiveLayout(p.autoSpread, p.layout, isLandscape = false, isExpanded = false))
        assertTrue(p.autoSpread == AutoSpreadMode.ALWAYS || (p.autoSpread == AutoSpreadMode.OFF && p.layout == ReadingLayout.DOUBLE))

        harness.controller.setLayout(ProfileScope.GLOBAL, ReadingLayout.SINGLE)
        harness.advance()
        assertEquals(AutoSpreadMode.OFF, harness.preferences.snapshot.value.global.autoSpread)
        assertTrue(harness.preferences.snapshot.value.global.readingLayouts.isEmpty())
        p = harness.controller.profile.value
        assertEquals(ReadingLayout.SINGLE, effectiveLayout(p.autoSpread, p.layout, isLandscape = false, isExpanded = false))
        assertTrue(p.autoSpread == AutoSpreadMode.OFF && p.layout == ReadingLayout.SINGLE)
        coVerify(exactly = 0) { harness.readerStore.setReadingLayout(any(), any()) }

        harness.close()
        harness.advance()
    }

    @Test
    fun `visible viewport protected keys survive trim and clear on close`() = runTest {
        val source = BookSource.LocalChapter("c1")
        val session = FakeComicSession(bookKey = source.bookKey)
        val registry = ComicTileCacheRegistry(maxBytes = 16L * 1024 * 1024)
        val harness = harness(
            localChapterId = "c1",
            opener = object : ComicSessionOpener {
                override suspend fun open(source: BookSource, format: BookFormat, onProgress: (Float?) -> Unit): ComicRenderSession = session
            },
            tileCacheRegistry = registry,
        )
        harness.advance()
        assertTrue(harness.controller.metrics.value[0] != null)

        harness.controller.loadPageBitmap(pageIndex = 0, targetWidthPx = 400)
        harness.controller.loadPageBitmap(pageIndex = 1, targetWidthPx = 400)
        val visibleKey = ComicTileKey(source.bookKey, 0, 0, 1200, 400, SplitHalf.FULL, false, 0, 800, fingerprint = session.fingerprint)
        val offscreenKey = ComicTileKey(source.bookKey, 1, 0, 1200, 400, SplitHalf.FULL, false, 0, 800, fingerprint = session.fingerprint)
        assertTrue(registry.tileCache.get(visibleKey) != null)
        assertTrue(registry.tileCache.get(offscreenKey) != null)

        harness.controller.setProtectedViewport(listOf(VisibleComicTarget(pageIndex = 0, targetWidthPx = 400)))
        registry.onTrimMemory(15)
        assertTrue(registry.tileCache.get(visibleKey) != null)
        assertTrue(registry.tileCache.get(offscreenKey) == null)

        registry.onTrimMemory(5)
        assertTrue(registry.tileCache.get(visibleKey) != null)

        harness.controller.close()
        assertEquals(null, harness.controller.session.value)
        harness.advance()
        registry.onTrimMemory(15)
        assertTrue(registry.tileCache.get(visibleKey) == null)
    }

    private inner class Harness(
        val controller: ComicReaderController,
        val preferences: ReaderPreferences,
        val readerStore: ReaderStore,
        val tileCacheRegistry: ComicTileCacheRegistry,
        val localRepo: LocalLibraryRepository,
        val userData: UserDataWriteOperations,
        val sessionOpener: ComicSessionOpener,
        val testDispatcher: TestDispatcher,
    ) {
        fun advance() = testDispatcher.scheduler.advanceUntilIdle()
        fun close() = controller.close()
    }

    private fun opening(session: ComicRenderSession): ComicSessionOpener =
        object : ComicSessionOpener {
            override suspend fun open(source: BookSource, format: BookFormat, onProgress: (Float?) -> Unit): ComicRenderSession? = session
        }

    private fun harness(
        localChapterId: String? = null,
        jellyfinId: String? = null,
        jellyfinParentId: String? = null,
        autoMarkDefault: Boolean = false,
        sequence: ChapterSequence = EMPTY_CHAPTER_SEQUENCE,
        opener: ComicSessionOpener? = null,
        series: LocalSeries? = null,
        tileCacheRegistry: ComicTileCacheRegistry = ComicTileCacheRegistry(maxBytes = 16L * 1024 * 1024),
    ): Harness {
        val testDispatcher = StandardTestDispatcher(mainDispatcherRule.testDispatcher.scheduler)
        val slice = MutableStateFlow(ReaderSlice(autoMarkRead = autoMarkDefault, preloadNextChapter = true))
        val readerStore: ReaderStore = mockk(relaxed = true)
        every { readerStore.reader } returns slice

        val localRepo: LocalLibraryRepository = mockk(relaxed = true)
        val localChId = localChapterId ?: "fallback-c"
        coEvery { localRepo.getChapter(localChId) } returns localChapter(localChId, LocalEntryFormat.CBZ)
        series?.let { coEvery { localRepo.getSeries(it.id) } returns it }

        val detailFeed: DetailFeed = mockk(relaxed = true)
        val jId = jellyfinId ?: "fallback-j"
        coEvery { detailFeed.getMediaDetail(jId, force = false) } returns Result.success(
            MediaDetail(
                item = MediaItem(
                    id = jId,
                    name = "Book $jId",
                    mediaType = MediaType.BOOK,
                    container = "cbz",
                    parentId = jellyfinParentId,
                ),
                path = "/books/$jId.cbz",
            ),
        )
        val userData: UserDataWriteOperations = mockk(relaxed = true)
        val sequenceProvider = object : ChapterSequenceProvider {
            override suspend fun resolve(source: BookSource): ChapterSequence = sequence
        }
        val sessionOpener = opener ?: mockk(relaxed = true)
        val source = when {
            localChapterId != null -> BookSource.LocalChapter(localChapterId)
            else -> BookSource.Jellyfin(jellyfinId ?: "fallback-j")
        }
        val format = BookFormat.CBZ
        val preferences = ReaderPreferences(
            store = readerStore,
            scope = CoroutineScope(testDispatcher + SupervisorJob()),
        )
        val controller = ComicReaderController(
            source = source,
            format = format,
            preferences = preferences,
            sessionOpener = sessionOpener,
            chapterSequenceProvider = sequenceProvider,
            tileCacheRegistry = tileCacheRegistry,
            metricsRepository = null,
            localLibraryRepository = localRepo,
            detailFeed = detailFeed,
            userDataWriteOperations = userData,
            dispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
        )
        return Harness(
            controller = controller,
            preferences = preferences,
            readerStore = readerStore,
            tileCacheRegistry = tileCacheRegistry,
            localRepo = localRepo,
            userData = userData,
            sessionOpener = sessionOpener,
            testDispatcher = testDispatcher,
        )
    }

    private class FakeComicSession(
        override val bookKey: String,
        override val pageCount: Int = 10,
        val decoder: RecordingDecoder = RecordingDecoder(),
        val comicInfo: ComicInfo? = null,
    ) : ComicRenderSession {
        override val fingerprint: String = "fp-$bookKey"
        override val regionDecoder: PageRegionDecoder get() = decoder
        var closed = false

        override suspend fun probeMetrics(): List<LocalPageMetrics> =
            (0 until pageCount).map { metrics(it, 800, 1200, bookKey = bookKey) }

        override suspend fun readComicInfo(): ComicInfo? = comicInfo

        override fun close() {
            closed = true
        }
    }

    private class RecordingDecoder : PageRegionDecoder {
        val regionCalls = mutableListOf<Int>()
        override fun supportsRegionDecode(pageIndex: Int): Boolean = true
        override suspend fun decodeRegion(pageIndex: Int, srcRect: PageSrcRect, sampleSize: Int): ImageBitmap {
            regionCalls.add(pageIndex)
            return ImageBitmap((srcRect.width / sampleSize).coerceAtLeast(1), (srcRect.height / sampleSize).coerceAtLeast(1))
        }
        override suspend fun decodeFullBounded(pageIndex: Int, maxEdge: Int): ImageBitmap = ImageBitmap(800, 1200)
        override suspend fun decodeSampledArgb(pageIndex: Int, maxEdge: Int): Pair<IntArray, Pair<Int, Int>>? = null
        override fun close() = Unit
    }

    companion object {
        private fun metrics(
            pageIndex: Int,
            width: Int,
            height: Int,
            bookKey: String = "bk",
        ) = LocalPageMetrics(
            bookKey = bookKey,
            fingerprint = "fp",
            pageIndex = pageIndex,
            widthPx = width,
            heightPx = height,
        )

        private fun localChapter(id: String, format: LocalEntryFormat) = LocalChapter(
            id = id,
            seriesId = "series-1",
            relativePath = "$id.cbz",
            documentUri = "content://doc/$id",
            format = format,
            rawFileName = "$id.cbz",
            displayTitle = "Title $id",
            sortOrder = 1,
        )

        private fun localSeries(
            comicInfoManga: String? = null,
            comicInfoWeb: Boolean = false,
        ) = LocalSeries(
            id = "series-1",
            rootId = "root-1",
            relativePath = "series-1",
            title = "Series 1",
            comicInfoManga = comicInfoManga,
            comicInfoWeb = comicInfoWeb,
        )

        private fun profile(
            autoMarkRead: Boolean = false,
            thresholdPct: Int = 95,
            preloadNextChapter: Boolean = false,
        ) = EffectiveComicProfile(
            mode = ComicReadingMode.PAGED_RTL,
            layout = ReadingLayout.SINGLE,
            autoSpread = AutoSpreadMode.OFF,
            coverOffset = false,
            splitWidePages = false,
            autoCropBorders = false,
            gutterShadow = false,
            background = com.raulshma.jellyplay.core.datastore.reader.ReaderBackground.BLACK,
            colorFilterPreset = com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset.NONE,
            colorFilterWarmth = 0,
            colorFilterContrast = 0,
            tapZonePreset = com.raulshma.jellyplay.core.datastore.reader.TapZonePreset.EDGE,
            invertTapZones = false,
            webtoonSidePaddingPct = 0,
            webtoonGapDp = 0,
            webtoonDisableZoomOut = false,
            autoMarkRead = autoMarkRead,
            panToTurnPage = false,
            volumeKeyPaging = false,
            orientationLock = com.raulshma.jellyplay.core.datastore.reader.OrientationLock.FREE,
            keepScreenOn = false,
            autoMarkReadThresholdPct = thresholdPct,
            showChapterTransition = true,
            preloadNextChapter = preloadNextChapter,
            brightnessPct = 100,
            animatedPageTurns = true,
        )
    }
}

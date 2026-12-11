package com.raulshma.jellyplay.core.data.playback

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.streaming.AdaptiveBitrateSelector
import com.raulshma.jellyplay.core.data.streaming.BandwidthMonitor
import com.raulshma.jellyplay.core.model.AudioBitrateTier
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.NameGuidPair
import com.raulshma.jellyplay.core.model.StreamingQuality
import com.raulshma.jellyplay.core.network.interceptor.BandwidthInterceptor
import com.raulshma.jellyplay.core.testfixtures.FakePlaybackRepository
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Pins [AudioTrackResolutionCore] — the ONE owner of the audio
 * track-resolution ladder the four former hand-written copies (browser,
 * manager play path, crossfader, desktop resolver) re-derived:
 *
 *  - LOCAL_WINS (ported from the former `DesktopAudioSourceResolverTest`,
 *    the desktop case-for-case port of the browser ladder): a usable
 *    on-disk download wins (mapped to the RAW path for mpv, never a
 *    `file:` URI); otherwise the stream URL comes from the shared
 *    [PlaybackRepository.getStreamUrl] overload with EXACTLY the
 *    browser's arguments — `useAudioEndpoint = false`,
 *    `maxBitrate = tier.targetKbps * 1000`, `startTimeTicks =
 *    startPositionMs * 10_000` (0 at position 0), `""` for a missing
 *    source; both probes always run concurrently; detail failure + no
 *    local yields null; local wins even when the detail read failed.
 *  - DETAIL_FIRST (the manager's ladder): a successful detail takes the
 *    stream arm without ever probing local; a failed detail invokes
 *    `onDetailFailure` BEFORE the local probe (the manager's
 *    publish-error-before-probe quirk), then a usable local file maps to
 *    the `localOnlyFallback` arm, else null.
 *
 * Hand-rolled fakes per module convention (no mocking library here):
 * [DetailFeedFake] answers `getMediaDetail` from a scripted [Result];
 * [FakeLocalSource] scripts `resolveLocalSource`; stream-URL recording
 * delegates the unused bulk of [PlaybackRepository] to the shared
 * [FakePlaybackRepository] fixture and captures the six getStreamUrl
 * arguments. A shared event log pins the DETAIL_FIRST ordering.
 */
class AudioTrackResolutionTest {

    private val tempDirs = mutableListOf<Path>()

    @AfterTest
    fun cleanup() {
        tempDirs.forEach { dir -> dir.toFile().deleteRecursively() }
    }

    // ── fakes ─────────────────────────────────────────────────────────────

    /** Scripted [DetailFeed]; `detail` is returned verbatim (failure included). */
    private class DetailFeedFake(
        private val detail: Result<MediaDetail>,
        private val events: MutableList<String>? = null,
    ) : DetailFeed {
        val requestedItemIds = mutableListOf<String>()

        override suspend fun getMediaDetail(itemId: String, force: Boolean): Result<MediaDetail> {
            events?.add("detail")
            requestedItemIds += itemId
            return detail
        }

        override suspend fun getSimilarItems(itemId: String, limit: Int): Result<List<MediaItem>> =
            error("unexpected DetailFeed call: getSimilarItems")
    }

    /** Scripted [PlaybackSourceResolver.resolveLocalSource]; everything else errors. */
    private class FakeLocalSource(
        private val local: ResolvedPlaybackSource.Local?,
        private val events: MutableList<String>? = null,
    ) : PlaybackSourceResolver {
        var askedFor = mutableListOf<String>()

        override suspend fun resolvePlaybackSource(
            itemId: String,
            mediaSourceId: String?,
            startPositionTicks: Long,
        ): ResolvedPlaybackSource? = error("unexpected")

        override suspend fun resolveUsableDownload(itemId: String): DownloadItem? = error("unexpected")

        override suspend fun resolveLocalSource(itemId: String): ResolvedPlaybackSource.Local? {
            events?.add("local")
            askedFor += itemId
            return local
        }

        override suspend fun resolveStartPositionTicks(itemId: String, explicitTicks: Long): Long =
            error("unexpected")
    }

    private data class StreamUrlCall(
        val itemId: String,
        val mediaSourceId: String,
        val startTimeTicks: Long,
        val maxBitrate: Int?,
        val useAudioEndpoint: Boolean,
        val liveStreamId: String?,
    )

    private class RecordingStreamUrlRepository(
        private val base: FakePlaybackRepository = FakePlaybackRepository(),
    ) : PlaybackRepository by base {
        val streamUrlCalls = mutableListOf<StreamUrlCall>()

        override fun getStreamUrl(
            itemId: String,
            mediaSourceId: String,
            startTimeTicks: Long,
            maxBitrate: Int?,
            useAudioEndpoint: Boolean,
            liveStreamId: String?,
        ): String {
            streamUrlCalls += StreamUrlCall(itemId, mediaSourceId, startTimeTicks, maxBitrate, useAudioEndpoint, liveStreamId)
            return "stream://$itemId/$mediaSourceId"
        }
    }

    /** Both bandwidth measurements inert — explicit quality tiers stay deterministic. */
    private fun newBitrateSelector() = AdaptiveBitrateSelector(BandwidthMonitor(), BandwidthInterceptor())

    private fun newCore(
        detail: Result<MediaDetail>,
        local: ResolvedPlaybackSource.Local?,
        quality: StreamingQuality,
        playbackRepository: PlaybackRepository = RecordingStreamUrlRepository(),
        events: MutableList<String>? = null,
    ): AudioTrackResolutionCore = AudioTrackResolutionCore(
        detailFeed = DetailFeedFake(detail, events).also { detailFeed = it },
        playbackRepository = playbackRepository,
        playbackSourceResolver = FakeLocalSource(local, events).also { localSource = it },
        adaptiveBitrateSelector = newBitrateSelector(),
        streamingQualityProvider = { quality },
    )

    private lateinit var detailFeed: DetailFeedFake
    private lateinit var localSource: FakeLocalSource

    // ── fixtures ──────────────────────────────────────────────────────────

    private fun audioItem(
        id: String = "item1",
        name: String = "Song",
        runTimeTicks: Long? = 2_345_678_900L,
        playbackPositionTicks: Long? = 1_250_000L,
        normalizationGain: Float? = -7.5f,
    ) = MediaItem(
        id = id,
        name = name,
        mediaType = MediaType.AUDIO,
        runTimeTicks = runTimeTicks,
        playbackPositionTicks = playbackPositionTicks,
        normalizationGain = normalizationGain,
        albumArtist = "Album Artist",
        artistItems = listOf(NameGuidPair("Track Artist", "artist-2")),
        album = "The Album",
    )

    private fun detailOf(item: MediaItem, vararg sources: MediaSource) =
        Result.success(MediaDetail(item = item, mediaSources = sources.toList()))

    private fun detailFailure() = Result.failure<MediaDetail>(IllegalStateException("server down"))

    private fun downloadFor(path: String) = DownloadItem(
        id = "dl1",
        mediaItemId = "item1",
        name = "Local Song Title",
        mediaType = MediaType.AUDIO,
        downloadPath = path,
        downloadUrl = "http://server/item1/stream",
        totalSizeBytes = 1_000L,
        downloadedBytes = 1_000L,
        status = DownloadStatus.COMPLETED,
        mediaSourceId = "msrc-dl",
    )

    private fun localSourceFor(path: String): ResolvedPlaybackSource.Local =
        ResolvedPlaybackSource.Local(
            itemId = "item1",
            filePath = path,
            uri = "file:$path",
            title = "Local Song Title",
            download = downloadFor(path),
        )

    private fun tempFile(name: String): String =
        Files.createTempDirectory("jellyplay-resolution-test").also { tempDirs.add(it) }
            .resolve(name).toAbsolutePath().toString()

    // ── LOCAL_WINS: local-file path ───────────────────────────────────────

    @Test
    fun usableDownloadWinsAndMapsToTheRawPath() = runTest {
        val filePath = tempFile("track.flac")
        val repo = RecordingStreamUrlRepository()
        val core = newCore(
            detail = detailOf(audioItem()),
            local = localSourceFor(filePath),
            quality = StreamingQuality.HD_720P,
            playbackRepository = repo,
        )

        val resolution = assertIs<AudioTrackResolution.Local>(core.resolve("item1", startPositionMs = 0L))

        assertEquals(filePath, resolution.local.filePath)
        // Detail metadata rides alongside the local arm (the concurrent read).
        assertEquals("Song", resolution.detailTitle)
        assertEquals("Album Artist", resolution.displayArtist)
        assertEquals("Album Artist", resolution.lyricArtistName)
        assertEquals("artist-2", resolution.artistId)
        assertEquals("The Album", resolution.album)
        // download.mediaSourceId, NOT a server source id.
        assertEquals("msrc-dl", resolution.local.download.mediaSourceId)
        assertEquals(2_345_678_900L, resolution.runTimeTicks)
        assertEquals(-7.5f, resolution.normalizationGain)
        assertEquals(1_250_000L, resolution.resumePositionTicks)
        assertFalse(resolution.localOnlyFallback, "LOCAL_WINS never sets the queue-only flag")
        assertFalse(resolution.detailFailed)
        // Both probes ran (the browser/desktop concurrency), no URL built.
        assertEquals(listOf("item1"), detailFeed.requestedItemIds)
        assertEquals(listOf("item1"), localSource.askedFor)
        assertTrue(repo.streamUrlCalls.isEmpty())

        // The desktop mapping: RAW path for mpv, detail title wins.
        val track = resolution.toResolvedAudioTrack()
        assertTrue(track.isLocalFile)
        assertEquals(filePath, track.uri)
        assertFalse(track.uri.startsWith("file:"))
        assertEquals("Song", track.title)
        assertEquals("Album Artist", track.artist)
        assertEquals("artist-2", track.artistId)
        assertEquals("The Album", track.album)
        assertEquals("msrc-dl", track.mediaSourceId)
        assertEquals(234_567L, track.durationMs, "runTimeTicks / 10_000 — the mapping's one division")
        assertEquals(-7.5f, track.normalizationGain)
        assertEquals(1_250_000L, track.resumePositionTicks)
    }

    @Test
    fun localFallsBackToLocalTitleWhenDetailFailed() = runTest {
        val filePath = tempFile("track.mp3")
        val core = newCore(
            detail = detailFailure(),
            local = localSourceFor(filePath),
            quality = StreamingQuality.HD_720P,
        )

        val resolution = assertIs<AudioTrackResolution.Local>(core.resolve("item1", startPositionMs = 0L))

        assertNull(resolution.detailTitle)
        assertEquals("", resolution.displayArtist)
        assertNull(resolution.lyricArtistName)
        assertNull(resolution.artistId)
        assertNull(resolution.album)
        assertNull(resolution.runTimeTicks)
        assertNull(resolution.normalizationGain)
        assertNull(resolution.resumePositionTicks)
        assertTrue(resolution.detailFailed, "the detail read failed alongside the winning local")
        assertFalse(resolution.localOnlyFallback, "the queue-only flag is DETAIL_FIRST-only")

        // detailTitle ?: local.title — the download's own title applies.
        val track = resolution.toResolvedAudioTrack()
        assertEquals("Local Song Title", track.title)
        assertEquals(filePath, track.uri)
        assertEquals(0L, track.durationMs, "no detail → no runtime metadata")
        assertNull(track.normalizationGain)
        assertNull(track.resumePositionTicks)
    }

    // ── LOCAL_WINS: stream-URL path ───────────────────────────────────────

    @Test
    fun noDownloadStreamsViaTheSharedGetStreamUrlOverload() = runTest {
        val repo = RecordingStreamUrlRepository()
        val core = newCore(
            detail = detailOf(audioItem(), MediaSource(id = "src1", name = "main")),
            local = null,
            quality = StreamingQuality.HD_720P,
            playbackRepository = repo,
        )

        val resolution = assertIs<AudioTrackResolution.Stream>(core.resolve("item1", startPositionMs = 1_500L))

        assertEquals("stream://item1/src1", resolution.streamUrl)
        assertEquals("Song", resolution.detailTitle)
        assertEquals("Album Artist", resolution.displayArtist)
        assertEquals("artist-2", resolution.artistId)
        assertEquals("The Album", resolution.album)
        assertEquals("src1", resolution.mediaSourceId)
        assertEquals(2_345_678_900L, resolution.runTimeTicks)
        assertEquals(-7.5f, resolution.normalizationGain)
        assertEquals(1_250_000L, resolution.resumePositionTicks)
        assertFalse(resolution.detailFailed)

        // The exact shared argument table, one call, nothing else:
        val call = repo.streamUrlCalls.single()
        assertEquals("item1", call.itemId)
        assertEquals("src1", call.mediaSourceId)
        assertEquals(15_000_000L, call.startTimeTicks, "1_500 ms × 10_000")
        // HD_720P → MEDIUM (192 kbps) × 1000 — the /Videos/static=true shape.
        assertEquals(AudioBitrateTier.MEDIUM.targetKbps * 1000, call.maxBitrate)
        assertFalse(call.useAudioEndpoint, "never the audio-endpoint URL form")
        assertNull(call.liveStreamId)

        // …and the desktop mapping rides it verbatim.
        val track = resolution.toResolvedAudioTrack()
        assertFalse(track.isLocalFile)
        assertEquals("stream://item1/src1", track.uri)
        assertEquals("Song", track.title)
        assertEquals(234_567L, track.durationMs)
    }

    @Test
    fun zeroStartPositionSendsZeroStartTimeTicks() = runTest {
        val repo = RecordingStreamUrlRepository()
        val core = newCore(
            detail = detailOf(audioItem(), MediaSource(id = "src1", name = "main")),
            local = null,
            quality = StreamingQuality.UHD_4K,
            playbackRepository = repo,
        )

        core.resolve("item1", startPositionMs = 0L)

        val call = repo.streamUrlCalls.single()
        assertEquals(0L, call.startTimeTicks, "position 0 must not request a mid-stream start")
        // UHD_4K → LOSSLESS (1411 kbps) × 1000.
        assertEquals(AudioBitrateTier.LOSSLESS.targetKbps * 1000, call.maxBitrate)
    }

    @Test
    fun detailWithoutMediaSourcesStillBuildsAUrlWithAnEmptySourceId() = runTest {
        val repo = RecordingStreamUrlRepository()
        val core = newCore(
            detail = detailOf(audioItem()), // no mediaSources
            local = null,
            quality = StreamingQuality.LOW_360P,
            playbackRepository = repo,
        )

        val resolution = assertIs<AudioTrackResolution.Stream>(core.resolve("item1", startPositionMs = 0L))

        val call = repo.streamUrlCalls.single()
        assertEquals("", call.mediaSourceId, "source?.id ?: '' — the same string every ladder passed")
        assertNull(resolution.mediaSourceId)
        assertEquals("stream://item1/", resolution.streamUrl)
        assertEquals(AudioBitrateTier.LOW.targetKbps * 1000, call.maxBitrate)
    }

    // ── LOCAL_WINS: failure path ──────────────────────────────────────────

    @Test
    fun detailFailureWithNoLocalYieldsNull() = runTest {
        val repo = RecordingStreamUrlRepository()
        val core = newCore(
            detail = detailFailure(),
            local = null,
            quality = StreamingQuality.HD_720P,
            playbackRepository = repo,
        )

        val resolution = core.resolve("item1", startPositionMs = 0L)

        assertNull(resolution, "both probes failing — the browser's null MediaItem")
        assertTrue(repo.streamUrlCalls.isEmpty(), "no URL may be built for an undetailable item")
    }

    @Test
    fun detailFailureStillYieldsALocalResolutionWhenADownloadExists() = runTest {
        val filePath = tempFile("track.wav")
        val core = newCore(
            detail = detailFailure(),
            local = localSourceFor(filePath),
            quality = StreamingQuality.HD_720P,
        )

        // The local probe wins regardless of the detail outcome.
        val resolution = assertIs<AudioTrackResolution.Local>(core.resolve("item1", startPositionMs = 0L))

        assertEquals(filePath, resolution.local.filePath)
        assertTrue(resolution.detailFailed)
        assertFalse(resolution.localOnlyFallback)
    }

    // ── DETAIL_FIRST ──────────────────────────────────────────────────────

    @Test
    fun detailFirstSuccessStreamsWithoutProbingLocal() = runTest {
        val repo = RecordingStreamUrlRepository()
        val filePath = tempFile("track.flac")
        val core = newCore(
            detail = detailOf(audioItem(), MediaSource(id = "src1", name = "main")),
            local = localSourceFor(filePath), // a usable download exists — must NOT win
            quality = StreamingQuality.HD_720P,
            playbackRepository = repo,
        )
        var failureCalls = 0

        // A successful detail always takes the stream arm.
        val resolution = assertIs<AudioTrackResolution.Stream>(
            core.resolve(
                itemId = "item1",
                precedence = AudioTrackResolutionPrecedence.DETAIL_FIRST,
                onDetailFailure = { failureCalls++ },
            ),
        )

        assertEquals("stream://item1/src1", resolution.streamUrl)
        assertEquals("src1", resolution.mediaSourceId)
        assertEquals("Song", resolution.detailTitle)
        assertFalse(resolution.detailFailed)
        // The local probe never ran, the failure callback never fired, and
        // the (cheap) stream URL was still built the shared way.
        assertTrue(localSource.askedFor.isEmpty())
        assertEquals(0, failureCalls)
        assertEquals(1, repo.streamUrlCalls.size)
        assertEquals(0L, repo.streamUrlCalls.single().startTimeTicks)
        assertFalse(repo.streamUrlCalls.single().useAudioEndpoint)
    }

    @Test
    fun detailFirstFailurePublishesBeforeTheLocalProbeAndFallsBackLocal() = runTest {
        val events = mutableListOf<String>()
        val filePath = tempFile("track.mp3")
        val core = newCore(
            detail = detailFailure(),
            local = localSourceFor(filePath),
            quality = StreamingQuality.HD_720P,
            events = events,
        )
        val failures = mutableListOf<Throwable?>()

        val resolution = assertIs<AudioTrackResolution.Local>(
            core.resolve(
                itemId = "item1",
                precedence = AudioTrackResolutionPrecedence.DETAIL_FIRST,
                onDetailFailure = { throwable ->
                    events += "failure"
                    failures += throwable
                },
            ),
        )

        assertEquals(filePath, resolution.local.filePath)
        assertTrue(resolution.localOnlyFallback, "the queue-only fallback arm")
        assertTrue(resolution.detailFailed)
        assertEquals("msrc-dl", resolution.local.download.mediaSourceId)
        assertNull(resolution.detailTitle)
        assertEquals("", resolution.displayArtist)
        // The manager's publish-error-before-probe quirk, pinned by order:
        // detail read → failure publish → local probe, exactly once each.
        assertEquals(listOf("detail", "failure", "local"), events)
        assertEquals(1, failures.size)
        assertEquals("server down", failures.single()?.message)
    }

    @Test
    fun detailFirstFailureWithNoLocalYieldsNullAfterPublishing() = runTest {
        val events = mutableListOf<String>()
        val repo = RecordingStreamUrlRepository()
        val core = newCore(
            detail = detailFailure(),
            local = null,
            quality = StreamingQuality.HD_720P,
            playbackRepository = repo,
            events = events,
        )
        var failureCalls = 0

        val resolution = core.resolve(
            itemId = "item1",
            precedence = AudioTrackResolutionPrecedence.DETAIL_FIRST,
            onDetailFailure = { events += "failure"; failureCalls++ },
        )

        assertNull(resolution)
        // The failure published before the (fruitless) probe; no URL built.
        assertEquals(listOf("detail", "failure", "local"), events)
        assertEquals(1, failureCalls)
        assertTrue(repo.streamUrlCalls.isEmpty())
    }

}

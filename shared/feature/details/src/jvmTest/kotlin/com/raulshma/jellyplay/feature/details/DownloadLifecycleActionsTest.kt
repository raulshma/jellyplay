package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.download.DownloadIntake
import com.raulshma.jellyplay.core.data.download.PlaylistDownloadResult
import com.raulshma.jellyplay.core.data.download.PlaylistItemFootprint
import com.raulshma.jellyplay.core.data.playback.AdaptiveBitrateManager
import com.raulshma.jellyplay.core.data.repository.DownloadProgress
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.MediaDetailProvider
import com.raulshma.jellyplay.core.data.repository.SeriesDownloadArm
import com.raulshma.jellyplay.core.data.util.DownloadResult
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsSlice
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.math.abs
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_download_series_armed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_details_not_loaded
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_download_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_no_source
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_not_a_series
import com.raulshma.jellyplay.feature.details.generated.resources.detail_error_queue_failed
import org.junit.Rule

/** How far a storage-probe reading may sit from a second live `usableSpace` read (see the test's helper). */
private const val USABLE_SPACE_DRIFT_MARGIN_BYTES = 256L * 1024 * 1024

/**
 * Unit tests for [DownloadLifecycleActions]. The helper owns no schedulers of
 * its own — it launches on the injected [CoroutineScope], so each test passes
 * the [runTest] [TestScope] and flushes via [advanceUntilIdle].
 *
 * Session-seam fixture: one [MutableStateFlow] of [DetailSession] replaces the
 * former 4 provider lambdas; localized strings arrive via the pure
 * [fakeDetailStrings] fake; one-shot messages are captured from the shared
 * flow via [RecordingMessages].
 */
class DownloadLifecycleActionsTest {

    private val downloadIntake: DownloadIntake = mockk(relaxed = true)
    private val downloadsStore: DownloadsStore = mockk(relaxed = true)
    private val adaptiveBitrateManager: AdaptiveBitrateManager = mockk(relaxed = true)
    private val downloadRepository: DownloadRepository = mockk(relaxed = true)
    private val downloadWriter: com.raulshma.jellyplay.core.data.repository.OfflineDownloadWriter = mockk(relaxed = true)
    private val mediaDetailProvider: MediaDetailProvider = mockk(relaxed = true)
    private val policyStore: com.raulshma.jellyplay.core.data.repository.SeriesDownloadPolicyStore = mockk(relaxed = true)
    private val autoDownloadScheduler: com.raulshma.jellyplay.core.data.worker.AutoDownloadScheduler = mockk(relaxed = true)

    private val strings = fakeDetailStrings()
    private val messages = RecordingMessages()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    /**
     * The helper's launch scope. [UnconfinedTestDispatcher] is the faithful
     * double for the production scope (the VM's Main.immediate): launches run
     * eagerly up to their first suspension, so the tests' advanceUntilIdle
     * calls observe the settled state. TestScope/backgroundScope cannot serve
     * here — the progress collector subscribing at construction never completes
     * (hanging runTest on TestScope), and backgroundScope tasks only progress
     * while the test body is suspended, which the advanceUntilIdle-driven
     * bodies never do.
     */
    private fun helperScope(): CoroutineScope = CoroutineScope(UnconfinedTestDispatcher())

    /**
     * Builds a [DownloadLifecycleActions] wired to the relaxed collaborators,
     * with an overridable session flow. Defaults: unmetered connection, an
     * empty [DownloadsSlice] (→ ORIGINAL quality → null maxBitrate), an
     * expandSeason that records calls and returns empty, and an empty live
     * download-progress flow (the progress collector subscribes at construction).
     */
    private fun makeActions(
        scope: CoroutineScope,
        detail: MediaDetail? = null,
        seasons: List<MediaItem> = emptyList(),
        seriesId: String? = null,
        itemId: String? = null,
        expandCalls: MutableList<Pair<String, String>>? = null,
        expandedEpisodes: (String) -> List<MediaItem> = { emptyList() },
        downloadsSlice: DownloadsSlice = DownloadsSlice(),
        unmetered: Boolean = true,
        /** Backing flow of the live-progress collector (tests push ticks into it). */
        activeProgressFlow: MutableStateFlow<Map<String, DownloadProgress>> = MutableStateFlow(emptyMap()),
    ): DownloadLifecycleActions {
        val session = MutableStateFlow(
            DetailSession(
                itemId = itemId ?: detail?.item?.id ?: "item-1",
                seriesId = seriesId,
                detail = detail,
                seasons = seasons,
            ),
        )
        every { downloadsStore.downloads } returns MutableStateFlow(downloadsSlice)
        every { adaptiveBitrateManager.isUnmeteredConnection() } returns unmetered
        every { downloadRepository.getActiveDownloadProgress() } returns activeProgressFlow
        if (expandCalls != null) {
            coEvery { mediaDetailProvider.expandSeason(any(), any()) } coAnswers {
                expandCalls += arg<String>(0) to arg<String>(1)
                expandedEpisodes(arg(1))
            }
        }
        return DownloadLifecycleActions(
            scope = scope,
            session = session,
            messages = messages.flow,
            strings = strings,
            downloadIntake = downloadIntake,
            downloadsStore = downloadsStore,
            adaptiveBitrateManager = adaptiveBitrateManager,
            downloadRepository = downloadRepository,
            downloadWriter = downloadWriter,
            mediaDetailProvider = mediaDetailProvider,
            policyStore = policyStore,
            autoDownloadScheduler = autoDownloadScheduler,
        )
    }

    // region startDownload
    @Test
    fun `startDownload on unmetered connection flips isDownloading true then false and invokes intake`() = runTest {
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source")),
        )
        // Gate the suspend call so we can observe the transient isDownloading=true
        // before the coroutine completes (StateFlow conflates, so a collector
        // could skip the intermediate value — reading .value at the suspend
        // point is deterministic).
        val gate = CompletableDeferred<DownloadResult>()
        coEvery { downloadIntake.start(any(), any(), any()) } coAnswers { gate.await() }

        val h = makeActions(scope = helperScope(), detail = detail)

        h.startDownload()
        advanceUntilIdle() // runs the launch up to the suspended start() call

        assertTrue(h.state.value.isDownloading) // flipped true mid-flight

        gate.complete(DownloadResult(downloadItem = mockk(relaxed = true), error = null))
        advanceUntilIdle() // resumes the launch → isDownloading flips false

        assertFalse(h.state.value.isDownloading)
        coVerify { downloadIntake.start(detail, null, null) } // ORIGINAL quality → null maxBitrate
    }

    @Test
    fun `startDownload cancelled mid-flight emits no error message`() = runTest {
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source")),
        )
        val gate = CompletableDeferred<DownloadResult>()
        coEvery { downloadIntake.start(any(), any(), any()) } coAnswers { gate.await() }
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val h = makeActions(scope = scope, detail = detail)

        h.startDownload()
        advanceUntilIdle()
        assertTrue(h.state.value.isDownloading) // flipped true mid-flight

        // Cancelling the scope mid-download must propagate: no error message
        // is surfaced for a cancellation, and the post-catch settle is skipped.
        scope.cancel()
        advanceUntilIdle()
        gate.complete(DownloadResult(downloadItem = mockk(relaxed = true), error = null))
        advanceUntilIdle()

        assertTrue(messages.recorded.isEmpty(), "cancellation must not surface a download error, was ${messages.recorded}")
        assertTrue(h.state.value.isDownloading, "the non-cancel settle must not run on cancellation")
    }
    // endregion

    // region download picker (quality + external-subtitle selection)
    @Test
    fun `openDownloadPicker seeds pending quality from prefs and resets subtitle selection`() = runTest {
        val h = makeActions(
            scope = helperScope(),
            downloadsSlice = DownloadsSlice(downloadQuality = DownloadQuality.HIGH_1080P),
        )

        h.openDownloadPicker()

        assertTrue(h.state.value.downloadPicker.visible)
        assertEquals(DownloadQuality.HIGH_1080P, h.state.value.downloadPicker.quality)
        assertEquals(SubtitleSelection.All, h.state.value.downloadPicker.subtitleSelection)
    }

    @Test
    fun `setPendingSubtitleSelection replaces the subtitle selection, with All restoring the default`() = runTest {
        val h = makeActions(scope = helperScope())
        h.openDownloadPicker()

        h.setPendingSubtitleSelection(SubtitleSelection.Subset(setOf(2, 4)))
        assertEquals(SubtitleSelection.Subset(setOf(2, 4)), h.state.value.downloadPicker.subtitleSelection)

        h.setPendingSubtitleSelection(SubtitleSelection.All)
        assertEquals(SubtitleSelection.All, h.state.value.downloadPicker.subtitleSelection)
    }

    @Test
    fun `setPendingQuality updates the pending download quality`() = runTest {
        val h = makeActions(scope = helperScope())
        h.openDownloadPicker()

        h.setPendingQuality(DownloadQuality.MEDIUM_720P)

        assertEquals(DownloadQuality.MEDIUM_720P, h.state.value.downloadPicker.quality)
    }

    @Test
    fun `dismissDownloadPicker hides the sheet without clearing the pending selection`() = runTest {
        val h = makeActions(scope = helperScope())
        h.openDownloadPicker()
        h.setPendingSubtitleSelection(SubtitleSelection.Subset(setOf(1)))

        h.dismissDownloadPicker()

        assertFalse(h.state.value.downloadPicker.visible)
        // Pending selection persists so a cellular-confirm follow-up resolves identically.
        assertEquals(SubtitleSelection.Subset(setOf(1)), h.state.value.downloadPicker.subtitleSelection)
    }

    @Test
    fun `startDownload forwards pending quality maxBitrate + subtitle indices to intake and closes the picker`() = runTest {
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source")),
        )
        coEvery { downloadIntake.start(any(), any(), any()) } returns DownloadResult(
            downloadItem = DownloadItem(
                id = "dl-1",
                name = "Movie",
                mediaItemId = "m1",
                mediaType = MediaType.MOVIE,
                downloadUrl = "https://stream",
                downloadPath = "/tmp/dl-1",
                totalSizeBytes = 0,
                downloadedBytes = 0,
                status = DownloadStatus.PENDING,
            ),
            error = null,
        )
        val h = makeActions(scope = helperScope(), detail = detail)

        h.openDownloadPicker()
        h.setPendingQuality(DownloadQuality.HIGH_1080P) // → 8_000_000 bps
        h.setPendingSubtitleSelection(SubtitleSelection.Subset(setOf(3, 5)))
        h.startDownload()
        advanceUntilIdle()

        // downloadPicker.quality drives maxBitrate (NOT prefs.downloadQuality),
        // and the subtitle selection is threaded through to the intake.
        coVerify { downloadIntake.start(detail, 8_000_000, setOf(3, 5)) }
        assertEquals(DetailMessage.DownloadStarted(), messages.recorded.single())
        assertFalse(h.state.value.downloadPicker.visible)
    }
    // endregion

    // region downloadSeries
    @Test
    fun `downloadSeries success emits SeriesDownload with queued count`() = runTest {
        val detail = MediaDetail(
            item = MediaItem(id = "series-1", name = "Series", mediaType = MediaType.SERIES),
        )
        coEvery { downloadIntake.startSeries("series-1", null, any()) } returns
            Result.success(listOf("d1", "d2", "d3"))

        val h = makeActions(scope = helperScope(), detail = detail)

        h.downloadSeries()
        advanceUntilIdle()

        assertEquals(
            listOf(DetailMessage.SeriesDownload(queuedCount = 3, error = null)),
            messages.recorded,
        )
        assertFalse(h.state.value.isDownloadingSeries)
    }

    @Test
    fun `downloadSeries with no loaded session emits details-not-loaded error`() = runTest {
        // Ports the former DetailViewModelTest message-flow test: the no-detail
        // precondition must surface exactly one SeriesDownload error through the
        // shared message channel.
        val h = makeActions(scope = helperScope(), detail = null)

        h.downloadSeries()
        advanceUntilIdle()

        val msg = messages.recorded.filterIsInstance<DetailMessage.SeriesDownload>().single()
        assertEquals(0, msg.queuedCount)
        assertEquals(
            strings.get(Res.string.detail_error_details_not_loaded),
            msg.error,
        )
        coVerify(exactly = 0) { downloadIntake.startSeries(any(), any()) }
    }
    // endregion

    // region playlist download sheet (entry checklist + quality + estimate → the batch verb)
    private fun playlistDetail() =
        MediaDetail(item = MediaItem(id = "pl-1", name = "Playlist", mediaType = MediaType.PLAYLIST))

    private fun plEntry(id: String) =
        PlaylistEntry(MediaItem(id = id, name = id, mediaType = MediaType.MOVIE), playlistItemId = "pli-$id")

    @Test
    fun `openPlaylistDownloadSheet selects every entry at the stored quality and starts the estimate`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns flowOf(PlaylistItemFootprint("a", sizeBytes = 10L))
        val h = makeActions(
            scope = helperScope(),
            detail = playlistDetail(),
            downloadsSlice = DownloadsSlice(downloadQuality = DownloadQuality.LOW_480P),
        )

        h.openPlaylistDownloadSheet(listOf(plEntry("a"), plEntry("b"), plEntry("a")))
        advanceUntilIdle()

        val sheet = h.state.value.playlistSheet
        assertTrue(sheet.visible)
        assertEquals(DownloadQuality.LOW_480P, sheet.quality)
        // Distinct entries, resolved once: one footprint landed, one is still
        // resolving — which is the queue's gate, not a count the sheet keeps.
        coVerify(exactly = 1) { downloadIntake.estimatePlaylist(match { it.map { it.id } == listOf("a", "b") }) }
        assertEquals(listOf(PlaylistItemFootprint("a", sizeBytes = 10L)), sheet.footprints)
        assertFalse(playlistSheetQueueResolved(sheet, queueIds = setOf("a", "b")))
        assertTrue(playlistSheetQueueResolved(sheet, queueIds = setOf("a")))
        assertEquals(setOf("a", "b"), playlistSheetQueueIds(listOf(plEntry("a"), plEntry("b")), sheet.deselectedItemIds, emptySet()))
    }

    @Test
    fun `an entry landing after the sheet opens is estimated, and nothing already on screen is resolved twice`() = runTest {
        // Every ask answers one footprint per item it was given.
        coEvery { downloadIntake.estimatePlaylist(any()) } answers {
            val ids = arg<List<MediaItem>>(0).map { it.id }
            flowOf(*ids.map { PlaylistItemFootprint(it, sizeBytes = 1024L) }.toTypedArray())
        }
        val h = makeActions(scope = helperScope(), detail = playlistDetail())
        // The sweep is still reading: the sheet opens on the first page.
        val live = MutableStateFlow(listOf(plEntry("a")))

        h.openPlaylistDownloadSheet(live.value, liveEntries = live)
        advanceUntilIdle()
        coVerify(exactly = 1) { downloadIntake.estimatePlaylist(match { it.map { it.id } == listOf("a") }) }

        // A later page lands — the first page re-delivered, two rows appended.
        live.value = listOf(plEntry("a"), plEntry("b"), plEntry("c"))
        advanceUntilIdle()

        coVerify(exactly = 1) { downloadIntake.estimatePlaylist(match { it.map { it.id } == listOf("b", "c") }) }
        coVerify(exactly = 2) { downloadIntake.estimatePlaylist(any()) }
        assertEquals(
            listOf("a", "b", "c"),
            h.state.value.playlistSheet.footprints.map { it.itemId },
            "the late page's entries are estimated like the rest",
        )
    }

    @Test
    fun `confirmPlaylistDownload queues the selected entries at the picked quality and dismisses the sheet`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns flowOf(PlaylistItemFootprint("a", sizeBytes = 1L))
        coEvery { downloadIntake.startPlaylist("pl-1", setOf("a"), DownloadQuality.HIGH_1080P, false) } returns
            Result.success(PlaylistDownloadResult(queued = 1, alreadyDownloaded = 0, unavailable = 0))
        val h = makeActions(scope = helperScope(), detail = playlistDetail())
        val entries = listOf(plEntry("a"), plEntry("b"), plEntry("c"))
        h.openPlaylistDownloadSheet(entries)
        h.togglePlaylistEntry("b")
        h.setPlaylistSheetQuality(DownloadQuality.HIGH_1080P)
        advanceUntilIdle()

        // "c" is already on the device: a locked row that never queues.
        h.confirmPlaylistDownload(entries, downloadedIds = setOf("c"))
        advanceUntilIdle()

        coVerify(exactly = 1) { downloadIntake.startPlaylist("pl-1", setOf("a"), DownloadQuality.HIGH_1080P, false) }
        assertFalse(h.state.value.playlistSheet.visible)
        assertFalse(h.state.value.isDownloadingPlaylist)
        assertEquals(
            listOf(DetailMessage.PlaylistDownload(queuedCount = 1, alreadyDownloaded = 0, unavailable = 0, error = null)),
            messages.recorded,
        )
    }

    @Test
    fun `a playlist already on the device confirms with every entry, so the batch saves its offline copy`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns
            flowOf(PlaylistItemFootprint("a", sizeBytes = 1L), PlaylistItemFootprint("b", sizeBytes = 1L))
        coEvery { downloadIntake.startPlaylist("pl-1", setOf("a", "b"), DownloadQuality.ORIGINAL, true) } returns
            Result.success(PlaylistDownloadResult(queued = 0, alreadyDownloaded = 2, unavailable = 0))
        val h = makeActions(scope = helperScope(), detail = playlistDetail())
        val entries = listOf(plEntry("a"), plEntry("b"))
        h.openPlaylistDownloadSheet(entries)
        advanceUntilIdle()

        // Nothing to download, but the batch still runs: it writes the
        // playlist's offline copy, the only way a server-side edit reaches
        // the device.
        h.confirmPlaylistDownload(entries, downloadedIds = setOf("a", "b"))
        advanceUntilIdle()

        coVerify(exactly = 1) { downloadIntake.startPlaylist("pl-1", setOf("a", "b"), DownloadQuality.ORIGINAL, true) }
        assertFalse(h.state.value.playlistSheet.visible)
        assertEquals(
            listOf(DetailMessage.PlaylistDownload(queuedCount = 0, alreadyDownloaded = 2, unavailable = 0, error = null)),
            messages.recorded,
        )
    }

    @Test
    fun `confirm waits for every queued entry's footprint - the metered warning prices what it cannot see yet`() = runTest {
        val footprints = MutableSharedFlow<PlaylistItemFootprint>(extraBufferCapacity = 8)
        coEvery { downloadIntake.estimatePlaylist(any()) } returns footprints
        val h = makeActions(
            scope = helperScope(),
            detail = playlistDetail(),
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 100),
            unmetered = false,
        )
        val entries = listOf(plEntry("a"), plEntry("b"))
        h.openPlaylistDownloadSheet(entries)
        advanceUntilIdle()

        // Metered, and neither queued entry has a footprint: an unresolved
        // entry reads as no bytes, so a confirm now would skip the warning
        // the queue owes. Nothing starts and the sheet stays.
        h.confirmPlaylistDownload(entries, downloadedIds = emptySet())
        advanceUntilIdle()

        assertNull(h.state.value.cellularDownloadWarningMb)
        coVerify(exactly = 0) { downloadIntake.startPlaylist(any(), any(), any(), any()) }
        assertTrue(h.state.value.playlistSheet.visible)
        assertTrue(messages.recorded.isEmpty())

        // Resolved: the same confirm prices the whole queue and parks behind
        // the warning.
        footprints.tryEmit(PlaylistItemFootprint("a", sizeBytes = 300L * 1024 * 1024))
        footprints.tryEmit(PlaylistItemFootprint("b", sizeBytes = 10L * 1024 * 1024))
        advanceUntilIdle()
        h.confirmPlaylistDownload(entries, downloadedIds = emptySet())
        advanceUntilIdle()

        assertEquals(310, h.state.value.cellularDownloadWarningMb)
        coVerify(exactly = 0) { downloadIntake.startPlaylist(any(), any(), any(), any()) }
    }

    @Test
    fun `confirmPlaylistDownload with nothing to queue is a no-op`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns emptyFlow()
        val h = makeActions(scope = helperScope(), detail = playlistDetail())
        val entries = listOf(plEntry("a"), plEntry("b"))
        h.openPlaylistDownloadSheet(entries)
        h.deselectAllPlaylistEntries(entries)
        advanceUntilIdle()

        h.confirmPlaylistDownload(entries, downloadedIds = emptySet())
        advanceUntilIdle()

        coVerify(exactly = 0) { downloadIntake.startPlaylist(any(), any(), any(), any()) }
        assertTrue(messages.recorded.isEmpty())
        assertTrue(h.state.value.playlistSheet.visible)
    }

    @Test
    fun `the queue set skips deselected and downloaded entries and counts an item listed twice once`() {
        val entries = listOf(plEntry("a"), plEntry("b"), plEntry("a"), plEntry("c"))

        assertEquals(
            setOf("a", "c"),
            playlistSheetQueueIds(entries, deselectedItemIds = setOf("b"), downloadedIds = emptySet()),
        )
        assertEquals(
            setOf("b"),
            playlistSheetQueueIds(entries, deselectedItemIds = emptySet(), downloadedIds = setOf("a", "c")),
        )
    }

    @Test
    fun `the batch takes the queue, or every entry once all of them are on the device`() {
        val entries = listOf(plEntry("a"), plEntry("b"), plEntry("c"))
        val allDownloaded = setOf("a", "b", "c")

        // Nothing to queue because every entry is on the device: the batch
        // still gets the whole list — it downloads nothing, and writes the
        // playlist's offline copy.
        assertEquals(
            allDownloaded,
            playlistSheetBatchIds(entries, deselectedItemIds = emptySet(), downloadedIds = allDownloaded),
        )
        assertEquals(setOf("c"), playlistSheetBatchIds(entries, deselectedItemIds = emptySet(), downloadedIds = setOf("a", "b")))
        // An undownloaded entry the user deselected is a selection with
        // nothing in it — not a save.
        assertEquals(
            emptySet(),
            playlistSheetBatchIds(entries, deselectedItemIds = setOf("c"), downloadedIds = setOf("a", "b")),
        )
        assertEquals(emptySet(), playlistSheetBatchIds(entries, deselectedItemIds = allDownloaded, downloadedIds = emptySet()))
        assertEquals(emptySet(), playlistSheetBatchIds(emptyList(), deselectedItemIds = emptySet(), downloadedIds = emptySet()))
    }

    @Test
    fun `the queue is resolved only once every queued entry has a footprint`() {
        val sheet = PlaylistDownloadSheetState(
            footprints = listOf(
                PlaylistItemFootprint("a", sizeBytes = 300L * 1024 * 1024),
                PlaylistItemFootprint("b", sizeBytes = null), // the server withheld its size
            ),
        )

        assertTrue(playlistSheetQueueResolved(sheet, queueIds = setOf("a", "b")), "a null size is a resolved footprint")
        assertFalse(playlistSheetQueueResolved(sheet, queueIds = setOf("b", "c")), "c is still resolving")
        assertTrue(playlistSheetQueueResolved(sheet, queueIds = emptySet()))
    }

    @Test
    fun `the sheet estimate covers only the queued entries and is zero for an empty queue`() {
        val mb = 1024L * 1024
        val sheet = PlaylistDownloadSheetState(
            footprints = listOf(
                PlaylistItemFootprint("a", sizeBytes = 300L * mb),
                PlaylistItemFootprint("b", sizeBytes = 10L * mb),
            ),
        )

        assertEquals(310L * mb, playlistSheetEstimateBytes(sheet, queueIds = setOf("a", "b", "c")))
        assertEquals(10L * mb, playlistSheetEstimateBytes(sheet, queueIds = setOf("b")))
        assertEquals(0L, playlistSheetEstimateBytes(sheet, queueIds = emptySet()), "an empty queue writes nothing")
        // Nothing queued has resolved yet: unknown, not zero.
        assertNull(playlistSheetEstimateBytes(sheet, queueIds = setOf("c")))

        // The quality chip does not move the estimate: a download is the
        // original file at every quality.
        val at1080p = sheet.copy(quality = DownloadQuality.HIGH_1080P)
        assertEquals(310L * mb, playlistSheetEstimateBytes(at1080p, queueIds = setOf("a", "b")))
    }

    @Test
    fun `storage check evaluates audio entries against audio destination volume`() {
        val mb = 1024L * 1024L
        val audioEntry = PlaylistEntry(
            item = MediaItem(id = "a", name = "Track A", mediaType = MediaType.AUDIO),
            playlistItemId = "pli-a",
        )
        val videoEntry = plEntry("v")
        val sheet = PlaylistDownloadSheetState(
            visible = true,
            footprints = listOf(
                PlaylistItemFootprint("a", sizeBytes = 200L * mb),
                PlaylistItemFootprint("v", sizeBytes = 400L * mb),
            ),
        )

        // Audio-only playlist: video volume has 100 MB (too small), audio fallback volume has 500 MB (fits).
        val audio500 = StorageVolumeReading(500L * mb, volumeId = "vol-audio")
        val video100 = StorageVolumeReading(100L * mb, volumeId = "vol-video")
        assertEquals(
            500L * mb,
            playlistSheetAvailableStorageBytes(
                entries = listOf(audioEntry),
                queueIds = setOf("a"),
                audioStorage = audio500,
                videoStorage = video100,
            ),
        )
        assertTrue(
            playlistSheetHasEnoughStorage(
                entries = listOf(audioEntry),
                sheet = sheet,
                queueIds = setOf("a"),
                audioStorage = audio500,
                videoStorage = video100,
            ),
        )

        // Video-only playlist: uses video volume (100 MB < 400 MB -> does not fit).
        assertFalse(
            playlistSheetHasEnoughStorage(
                entries = listOf(videoEntry),
                sheet = sheet,
                queueIds = setOf("v"),
                audioStorage = audio500,
                videoStorage = video100,
            ),
        )

        // Mixed playlist on separate volumes: 200 MB audio <= 300 MB audio, 400 MB video <= 500 MB video -> fits.
        assertTrue(
            playlistSheetHasEnoughStorage(
                entries = listOf(audioEntry, videoEntry),
                sheet = sheet,
                queueIds = setOf("a", "v"),
                audioStorage = StorageVolumeReading(300L * mb, volumeId = "vol-audio"),
                videoStorage = StorageVolumeReading(500L * mb, volumeId = "vol-video"),
            ),
        )

        // Mixed playlist on separate volumes with identical byte readings (500 MB each): checked separately -> fits.
        assertTrue(
            playlistSheetHasEnoughStorage(
                entries = listOf(audioEntry, videoEntry),
                sheet = sheet,
                queueIds = setOf("a", "v"),
                audioStorage = StorageVolumeReading(500L * mb, volumeId = "vol-audio"),
                videoStorage = StorageVolumeReading(500L * mb, volumeId = "vol-video"),
            ),
        )

        // Mixed playlist on same volume (500 MB): 200 MB + 400 MB = 600 MB > 500 MB -> does not fit.
        assertFalse(
            playlistSheetHasEnoughStorage(
                entries = listOf(audioEntry, videoEntry),
                sheet = sheet,
                queueIds = setOf("a", "v"),
                audioStorage = StorageVolumeReading(500L * mb, volumeId = "vol-shared"),
                videoStorage = StorageVolumeReading(500L * mb, volumeId = "vol-shared"),
            ),
        )

        // Mixed playlist on same volume with drifted readings (500 MB vs 499 MB):
        // grouped by volumeId so 200 MB + 400 MB = 600 MB > 499 MB -> does not fit.
        assertFalse(
            playlistSheetHasEnoughStorage(
                entries = listOf(audioEntry, videoEntry),
                sheet = sheet,
                queueIds = setOf("a", "v"),
                audioStorage = StorageVolumeReading(500L * mb, volumeId = "vol-shared"),
                videoStorage = StorageVolumeReading(499L * mb, volumeId = "vol-shared"),
            ),
        )
    }

    @Test
    fun `DesktopDetailStorageProbe falls back to nearest existing ancestor when downloads dir is missing`() = runTest {
        val tempRoot = kotlin.io.path.createTempDirectory("desktop-storage-probe-test")
        try {
            val probe = DesktopDetailStorageProbe(tempRoot)
            val audioMissing = probe.probeVolume(isAudio = true)
            val videoMissing = probe.probeVolume(isAudio = false)

            assertTrue(audioMissing.availableBytes > 0L, "audio probe should not return 0 when downloads dir is missing")
            assertReadsUsableSpaceOf(tempRoot.toFile(), audioMissing.availableBytes)
            assertEquals(audioMissing.volumeId, videoMissing.volumeId)

            val audioDir = tempRoot.resolve("downloads/music").toFile()
            assertTrue(audioDir.mkdirs())
            val audioExisting = probe.probeVolume(isAudio = true)
            assertReadsUsableSpaceOf(audioDir, audioExisting.availableBytes)
            assertEquals(audioMissing.volumeId, audioExisting.volumeId)
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    /**
     * `usableSpace` is a LIVE reading: anything else writing to the volume
     * between the probe's statfs and this second one moves it (tens of KB per
     * second on a busy host, which made the byte-for-byte pin flaky). What the
     * pin protects is that the probe reports the ANCESTOR's usable space — 0,
     * another volume's figure, or the unprivileged `freeSpace` (ext4's
     * reserved blocks) all sit far outside the margin.
     */
    private fun assertReadsUsableSpaceOf(directory: File, reading: Long) {
        val live = directory.usableSpace
        assertTrue(
            abs(reading - live) <= USABLE_SPACE_DRIFT_MARGIN_BYTES,
            "probe read $reading usable bytes but $directory now reports $live " +
                "(drift margin $USABLE_SPACE_DRIFT_MARGIN_BYTES)",
        )
    }

    @Test
    fun `the cellular warning prices only the queued entries`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns flowOf(
            PlaylistItemFootprint("a", sizeBytes = 300L * 1024 * 1024),
            PlaylistItemFootprint("b", sizeBytes = 10L * 1024 * 1024),
        )
        coEvery { downloadIntake.startPlaylist("pl-1", setOf("b"), DownloadQuality.ORIGINAL, false) } returns
            Result.success(PlaylistDownloadResult(queued = 1, alreadyDownloaded = 0, unavailable = 0))
        val h = makeActions(
            scope = helperScope(),
            detail = playlistDetail(),
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 100),
            unmetered = false,
        )
        val entries = listOf(plEntry("a"), plEntry("b"))
        h.openPlaylistDownloadSheet(entries)
        advanceUntilIdle()
        // Deselected: the 300 MB entry. The 10 MB queue is under the threshold.
        h.togglePlaylistEntry("a")

        h.confirmPlaylistDownload(entries, downloadedIds = emptySet())
        advanceUntilIdle()

        assertNull(h.state.value.cellularDownloadWarningMb)
        coVerify(exactly = 1) { downloadIntake.startPlaylist("pl-1", setOf("b"), DownloadQuality.ORIGINAL, false) }
    }

    @Test
    fun `toggling an entry flips its membership and select all clears the deselected set`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns emptyFlow()
        val h = makeActions(scope = helperScope(), detail = playlistDetail())
        h.openPlaylistDownloadSheet(listOf(plEntry("a"), plEntry("b")))

        h.togglePlaylistEntry("a")
        assertEquals(setOf("a"), h.state.value.playlistSheet.deselectedItemIds)
        h.togglePlaylistEntry("a")
        assertEquals(emptySet(), h.state.value.playlistSheet.deselectedItemIds)
        h.deselectAllPlaylistEntries(listOf(plEntry("a"), plEntry("b")))
        assertEquals(setOf("a", "b"), h.state.value.playlistSheet.deselectedItemIds)
        h.selectAllPlaylistEntries()
        assertEquals(emptySet(), h.state.value.playlistSheet.deselectedItemIds)
    }

    @Test
    fun `a metered network parks the batch behind the cellular warning and confirm resumes it`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns
            flowOf(PlaylistItemFootprint("a", sizeBytes = 300L * 1024 * 1024))
        coEvery { downloadIntake.startPlaylist("pl-1", setOf("a"), DownloadQuality.ORIGINAL, false) } returns
            Result.success(PlaylistDownloadResult(queued = 1, alreadyDownloaded = 0, unavailable = 0))
        val h = makeActions(
            scope = helperScope(),
            detail = playlistDetail(),
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 100),
            unmetered = false,
        )
        val entries = listOf(plEntry("a"))
        h.openPlaylistDownloadSheet(entries)
        advanceUntilIdle()

        h.confirmPlaylistDownload(entries, downloadedIds = emptySet())
        advanceUntilIdle()

        assertEquals(300, h.state.value.cellularDownloadWarningMb)
        coVerify(exactly = 0) { downloadIntake.startPlaylist(any(), any(), any(), any()) }

        h.confirmCellularDownload()
        advanceUntilIdle()

        assertNull(h.state.value.cellularDownloadWarningMb)
        coVerify(exactly = 1) { downloadIntake.startPlaylist("pl-1", setOf("a"), DownloadQuality.ORIGINAL, false) }
    }

    @Test
    fun `dismissing the cellular warning drops the parked batch`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns
            flowOf(PlaylistItemFootprint("a", sizeBytes = 300L * 1024 * 1024))
        val h = makeActions(
            scope = helperScope(),
            detail = playlistDetail(),
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 100),
            unmetered = false,
        )
        val entries = listOf(plEntry("a"))
        h.openPlaylistDownloadSheet(entries)
        advanceUntilIdle()
        h.confirmPlaylistDownload(entries, downloadedIds = emptySet())
        advanceUntilIdle()

        h.dismissCellularDownloadWarning()
        // A later single-item confirm must not fire the dropped batch.
        h.confirmCellularDownload()
        advanceUntilIdle()

        coVerify(exactly = 0) { downloadIntake.startPlaylist(any(), any(), any(), any()) }
    }

    @Test
    fun `openPlaylistDownloadSheet without a session or on a non-playlist does nothing`() = runTest {
        val noSession = makeActions(scope = helperScope(), detail = null)
        noSession.openPlaylistDownloadSheet(listOf(plEntry("a")))
        val movie = makeActions(scope = helperScope(), detail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)))
        movie.openPlaylistDownloadSheet(listOf(plEntry("a")))
        val empty = makeActions(scope = helperScope(), detail = playlistDetail())
        empty.openPlaylistDownloadSheet(emptyList())
        advanceUntilIdle()

        assertFalse(noSession.state.value.playlistSheet.visible)
        assertFalse(movie.state.value.playlistSheet.visible)
        assertFalse(empty.state.value.playlistSheet.visible)
        assertTrue(messages.recorded.isEmpty())
    }

    @Test
    fun `a batch that cannot start emits the download-failed error`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns flowOf(PlaylistItemFootprint("a", sizeBytes = 1L))
        // A throwable with no message exercises the strings-fallback path.
        coEvery { downloadIntake.startPlaylist("pl-1", setOf("a"), DownloadQuality.ORIGINAL, false) } returns
            Result.failure(RuntimeException())
        val h = makeActions(scope = helperScope(), detail = playlistDetail())
        val entries = listOf(plEntry("a"))
        h.openPlaylistDownloadSheet(entries)
        advanceUntilIdle()

        h.confirmPlaylistDownload(entries, downloadedIds = emptySet())
        advanceUntilIdle()

        val msg = messages.recorded.filterIsInstance<DetailMessage.PlaylistDownload>().single()
        assertEquals(0, msg.queuedCount)
        assertEquals(0, msg.unavailable)
        assertEquals(strings.get(Res.string.detail_error_download_failed), msg.error)
        assertFalse(h.state.value.isDownloadingPlaylist)
    }

    @Test
    fun `a confirm after the session cleared emits details-not-loaded`() = runTest {
        coEvery { downloadIntake.estimatePlaylist(any()) } returns emptyFlow()
        val h = makeActions(scope = helperScope(), detail = null)
        // The confirm path reads the session itself: no detail → the batch's
        // not-loaded message, nothing queued.
        h.startPlaylistBatch(setOf("a"), DownloadQuality.ORIGINAL)
        advanceUntilIdle()

        val msg = messages.recorded.filterIsInstance<DetailMessage.PlaylistDownload>().single()
        assertEquals(strings.get(Res.string.detail_error_details_not_loaded), msg.error)
        coVerify(exactly = 0) { downloadIntake.startPlaylist(any(), any(), any(), any()) }
    }
    // endregion

    // region prepareDownloadSheetEpisodes
    @Test
    fun `prepareDownloadSheetEpisodes calls expandSeason per season and populates sheet episodes`() = runTest {
        val season1 = MediaItem(id = "s1", name = "Season 1", mediaType = MediaType.SEASON)
        val season2 = MediaItem(id = "s2", name = "Season 2", mediaType = MediaType.SEASON)
        val ep1 = MediaItem(id = "e1", name = "E1", mediaType = MediaType.EPISODE)
        val ep2 = MediaItem(id = "e2", name = "E2", mediaType = MediaType.EPISODE)
        val expandedCalls = mutableListOf<Pair<String, String>>()

        val h = makeActions(
            scope = helperScope(),
            seasons = listOf(season1, season2),
            seriesId = "series-1",
            itemId = "item-1",
            expandCalls = expandedCalls,
            expandedEpisodes = { seasonId ->
                when (seasonId) {
                    "s1" -> listOf(ep1)
                    "s2" -> listOf(ep2)
                    else -> emptyList()
                }
            },
        )

        h.prepareDownloadSheetEpisodes()
        advanceUntilIdle()

        assertEquals(listOf("item-1" to "s1", "item-1" to "s2"), expandedCalls)
        assertEquals(
            mapOf("s1" to listOf(ep1), "s2" to listOf(ep2)),
            h.state.value.downloadSheetEpisodes,
        )
        assertTrue(h.state.value.downloadSheetLoadingSeasons.isEmpty())
    }
    // endregion

    // region seriesPolicy (the download sheet's chip pre-load)
    @Test
    fun `seriesPolicy preloads the stored override and reads a follow-global row as Default`() = runTest {
        val h = makeActions(scope = helperScope(), seriesId = "series-1")
        coEvery { downloadIntake.seriesPolicy("series-1") } returns AutoDownloadMode.ASK
        assertEquals(AutoDownloadMode.ASK, h.seriesPolicy())

        // ADR-0015: the implicit arm's FOLLOW_GLOBAL sentinel DISPLAYS as
        // Default — the sheet has no sentinel chip; toSeriesPolicyChoice
        // folds the null back to Inherit on confirm, so the mapping is
        // display-only.
        coEvery { downloadIntake.seriesPolicy("series-1") } returns AutoDownloadMode.FOLLOW_GLOBAL
        assertNull(h.seriesPolicy())

        // No session series → nothing to pre-load.
        assertNull(makeActions(scope = helperScope(), seriesId = null).seriesPolicy())
    }
    // endregion

    // region resetForNavigation
    @Test
    fun `resetForNavigation clears populated sheet and download state`() = runTest {
        val season1 = MediaItem(id = "s1", name = "Season 1", mediaType = MediaType.SEASON)
        val ep1 = MediaItem(id = "e1", name = "E1", mediaType = MediaType.EPISODE)
        coEvery { downloadRepository.episodeIdsForSeries("series-1") } returns setOf("e1")

        val h = makeActions(
            scope = helperScope(),
            seasons = listOf(season1),
            seriesId = "series-1",
            itemId = "item-1",
            expandCalls = mutableListOf(),
            expandedEpisodes = { listOf(ep1) },
        )

        h.prepareDownloadSheetEpisodes()
        advanceUntilIdle()
        assertTrue(h.state.value.downloadSheetEpisodes.isNotEmpty())

        h.loadDownloadedEpisodeIds()
        advanceUntilIdle()
        assertEquals(setOf("e1"), h.state.value.downloadedEpisodeIds)

        h.resetForNavigation()

        assertEquals(DownloadLifecycleState(), h.state.value)
    }
    // endregion

    @Test
    fun `failed intake dismisses picker without prompting for notifications`() = runTest {
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source")),
        )
        coEvery { downloadIntake.start(any(), any(), any()) } returns DownloadResult(null, "failed")
        val h = makeActions(scope = helperScope(), detail = detail)
        h.openDownloadPicker()
        h.startDownload()
        advanceUntilIdle()

        assertFalse(h.state.value.downloadPicker.visible)
        assertEquals(DetailMessage.Text("failed"), messages.recorded.single())
    }

    // region startDownload — precondition + cellular-warning guards
    @Test
    fun `startDownload with no loaded detail emits details-not-loaded and skips intake`() = runTest {
        val h = makeActions(scope = helperScope(), detail = null)

        h.startDownload()
        advanceUntilIdle()

        assertTrue(messages.recorded.contains(DetailMessage.Text(strings.get(Res.string.detail_error_details_not_loaded))))
        coVerify(exactly = 0) { downloadIntake.start(any(), any(), any()) }
    }

    @Test
    fun `startDownload with no media source emits no-source and skips intake`() = runTest {
        val detail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))
        val h = makeActions(scope = helperScope(), detail = detail)

        h.startDownload()
        advanceUntilIdle()

        assertTrue(messages.recorded.contains(DetailMessage.Text(strings.get(Res.string.detail_error_no_source))))
        coVerify(exactly = 0) { downloadIntake.start(any(), any(), any()) }
    }

    @Test
    fun `startDownload on metered connection over threshold surfaces cellular warning`() = runTest {
        // 60 MB source on a metered link with a 50 MB warning threshold → the
        // download does NOT start; the warning dialog state is surfaced instead.
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source", size = 60L * 1024L * 1024L)),
        )
        val h = makeActions(
            scope = helperScope(),
            detail = detail,
            unmetered = false,
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 50),
        )

        h.startDownload()
        advanceUntilIdle()

        assertEquals(60, h.state.value.cellularDownloadWarningMb)
        assertFalse(h.state.value.isDownloading)
        coVerify(exactly = 0) { downloadIntake.start(any(), any(), any()) }
    }

    @Test
    fun `startDownload on metered connection under threshold proceeds`() = runTest {
        // 40 MB source under a 50 MB threshold on a metered link → no warning,
        // the download starts.
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source", size = 40L * 1024L * 1024L)),
        )
        coEvery { downloadIntake.start(any(), any(), any()) } returns DownloadResult(
            downloadItem = mockk(relaxed = true),
            error = null,
        )
        val h = makeActions(
            scope = helperScope(),
            detail = detail,
            unmetered = false,
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 50),
        )

        h.startDownload()
        advanceUntilIdle()

        assertNull(h.state.value.cellularDownloadWarningMb)
        coVerify { downloadIntake.start(detail, null, null) }
    }

    @Test
    fun `confirmCellularDownload clears the warning and proceeds`() = runTest {
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source", size = 60L * 1024L * 1024L)),
        )
        coEvery { downloadIntake.start(any(), any(), any()) } returns DownloadResult(
            downloadItem = mockk(relaxed = true),
            error = null,
        )
        val h = makeActions(
            scope = helperScope(),
            detail = detail,
            unmetered = false,
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 50),
        )
        h.startDownload()
        advanceUntilIdle()
        assertEquals(60, h.state.value.cellularDownloadWarningMb)

        h.confirmCellularDownload()
        advanceUntilIdle()

        assertNull(h.state.value.cellularDownloadWarningMb)
        coVerify { downloadIntake.start(detail, null, null) }
    }

    @Test
    fun `dismissCellularDownloadWarning clears the warning without downloading`() = runTest {
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source", size = 60L * 1024L * 1024L)),
        )
        val h = makeActions(
            scope = helperScope(),
            detail = detail,
            unmetered = false,
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 50),
        )
        h.startDownload()
        advanceUntilIdle()
        assertEquals(60, h.state.value.cellularDownloadWarningMb)

        h.dismissCellularDownloadWarning()

        assertNull(h.state.value.cellularDownloadWarningMb)
        coVerify(exactly = 0) { downloadIntake.start(any(), any(), any()) }
    }
    // endregion

    // region downloadSeries — eligibility + failure paths
    @Test
    fun `downloadSeries on a non-series emits not-a-series error`() = runTest {
        val movieDetail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))
        val h = makeActions(scope = helperScope(), detail = movieDetail)

        h.downloadSeries()
        advanceUntilIdle()

        val msg = messages.recorded.filterIsInstance<DetailMessage.SeriesDownload>().single()
        assertEquals(0, msg.queuedCount)
        assertEquals(strings.get(Res.string.detail_error_not_a_series), msg.error)
        coVerify(exactly = 0) { downloadIntake.startSeries(any(), any()) }
    }

    @Test
    fun `downloadSeries intake failure emits queue-failed error`() = runTest {
        val seriesDetail = MediaDetail(item = MediaItem(id = "series-1", name = "Series", mediaType = MediaType.SERIES))
        // A throwable with no message exercises the strings-fallback path.
        coEvery { downloadIntake.startSeries("series-1", null, any()) } returns Result.failure(RuntimeException())
        val h = makeActions(scope = helperScope(), detail = seriesDetail)

        h.downloadSeries()
        advanceUntilIdle()

        val msg = messages.recorded.filterIsInstance<DetailMessage.SeriesDownload>().single()
        assertEquals(0, msg.queuedCount)
        assertEquals(strings.get(Res.string.detail_error_queue_failed), msg.error)
        assertFalse(h.state.value.isDownloadingSeries)
    }
    // endregion

    // region armSeries (the sheet's arm-without-enqueueing action)
    @Test
    fun `armSeries writes the manual arm with the series name and never enqueues`() = runTest {
        val seriesDetail = MediaDetail(item = MediaItem(id = "series-1", name = "Series", mediaType = MediaType.SERIES))
        val h = makeActions(scope = helperScope(), detail = seriesDetail)

        h.armSeries()
        advanceUntilIdle()

        // The gh-225 follow-up's manual arm: the store's manualArmSeries verb
        // (insert-if-absent arm + tombstone re-arm) — NO intake call, so
        // nothing is enqueued and the sheet's policy-chip flow stays
        // untouched. The first arm row is a keep-alive term of its own, so
        // the same launch reconciles the schedule (with the global mode and
        // autoArmFromArr off, nothing else schedules the pass this arm rides).
        coVerify(exactly = 1) { policyStore.manualArmSeries("series-1", "Series") }
        coVerify(exactly = 1) { autoDownloadScheduler.sync() }
        coVerify(exactly = 0) { policyStore.armSeries(any(), any()) }
        coVerify(exactly = 0) { downloadIntake.startSeries(any(), any(), any()) }
        assertTrue(
            messages.recorded.contains(DetailMessage.Text(strings.get(Res.string.detail_download_series_armed))),
        )
    }

    @Test
    fun `armSeries on a non-series emits not-a-series and skips the write`() = runTest {
        val movieDetail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))
        val h = makeActions(scope = helperScope(), detail = movieDetail)

        h.armSeries()
        advanceUntilIdle()

        coVerify(exactly = 0) { policyStore.manualArmSeries(any(), any()) }
        coVerify(exactly = 0) { autoDownloadScheduler.sync() }
        assertTrue(
            messages.recorded.contains(DetailMessage.Text(strings.get(Res.string.detail_error_not_a_series))),
        )
    }

    @Test
    fun `armSeries with no loaded session emits details-not-loaded and skips the write`() = runTest {
        val h = makeActions(scope = helperScope(), detail = null)

        h.armSeries()
        advanceUntilIdle()

        coVerify(exactly = 0) { policyStore.manualArmSeries(any(), any()) }
        coVerify(exactly = 0) { autoDownloadScheduler.sync() }
        assertTrue(
            messages.recorded.contains(DetailMessage.Text(strings.get(Res.string.detail_error_details_not_loaded))),
        )
    }

    @Test
    fun `armSeries runs the onArmed callback only after the write lands`() = runTest {
        val seriesDetail = MediaDetail(item = MediaItem(id = "series-1", name = "Series", mediaType = MediaType.SERIES))
        val h = makeActions(scope = helperScope(), detail = seriesDetail)
        val order = mutableListOf<String>()

        coEvery { policyStore.manualArmSeries(any(), any()) } coAnswers {
            order += "write"
            Unit
        }

        h.armSeries {
            // The sheet host's chip re-seed rides this slot: it must observe
            // the landed write (the stored policy read answers post-write).
            order += "onArmed"
        }
        advanceUntilIdle()

        assertEquals(listOf("write", "onArmed"), order)
    }
    // endregion

    // region seriesArmed (the sheet's arm-row state)
    @Test
    fun `seriesArmed mirrors the store's arm rows for the session series`() = runTest {
        val seriesDetail = MediaDetail(item = MediaItem(id = "series-1", name = "Series", mediaType = MediaType.SERIES))
        val armsFlow = MutableStateFlow(
            listOf(SeriesDownloadArm(seriesId = "series-1", mode = AutoDownloadMode.FOLLOW_GLOBAL, seriesName = "Series")),
        )
        every { policyStore.observeArmedSeries() } returns armsFlow
        val h = makeActions(scope = helperScope(), detail = seriesDetail)
        // WhileSubscribed sharing: collect on the test scope to start it, then
        // cancel before the body ends — runTest fails on active children
        // otherwise (the downloads mirror test's mechanics).
        val warmJob = launch { h.seriesArmed.collect { /* warm */ } }
        advanceUntilIdle()

        assertTrue(h.seriesArmed.value)

        // The store re-emits without a live arm for the session series (the
        // zero-rows un-arm rule, or a disarm tombstone on another series) →
        // the row drops back to un-armed.
        armsFlow.value = listOf(
            SeriesDownloadArm(seriesId = "other-series", mode = AutoDownloadMode.NEVER, seriesName = "Other"),
        )
        advanceUntilIdle()

        assertFalse(h.seriesArmed.value)
        warmJob.cancel()
    }

    @Test
    fun `seriesArmed reads a same-id NEVER tombstone as not armed`() = runTest {
        // The deliberate stop must not render as armed: the sheet's row
        // offers the arm action again (which re-arms through manualArmSeries),
        // consistent with the Never chip below it. Keys on the RAW row mode.
        val seriesDetail = MediaDetail(item = MediaItem(id = "series-1", name = "Series", mediaType = MediaType.SERIES))
        val armsFlow = MutableStateFlow(
            listOf(SeriesDownloadArm(seriesId = "series-1", mode = AutoDownloadMode.NEVER, seriesName = "Series")),
        )
        every { policyStore.observeArmedSeries() } returns armsFlow
        val h = makeActions(scope = helperScope(), detail = seriesDetail)
        val warmJob = launch { h.seriesArmed.collect { /* warm */ } }
        advanceUntilIdle()

        assertFalse(h.seriesArmed.value)

        // A manual re-arm flips the tombstone → the row reads armed again.
        armsFlow.value = listOf(
            SeriesDownloadArm(seriesId = "series-1", mode = AutoDownloadMode.FOLLOW_GLOBAL, seriesName = "Series"),
        )
        advanceUntilIdle()

        assertTrue(h.seriesArmed.value)
        warmJob.cancel()
    }

    @Test
    fun `seriesArmed stays false for a non-series session even with arm rows present`() = runTest {
        // The arm row even matches the item's id: only the SERIES-type guard
        // (mirroring armSeries's) keeps the row un-armed.
        val movieDetail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))
        val armsFlow = MutableStateFlow(
            listOf(SeriesDownloadArm(seriesId = "m1", mode = AutoDownloadMode.FOLLOW_GLOBAL, seriesName = "Movie")),
        )
        every { policyStore.observeArmedSeries() } returns armsFlow
        val h = makeActions(scope = helperScope(), detail = movieDetail)
        val warmJob = launch { h.seriesArmed.collect { /* warm */ } }
        advanceUntilIdle()

        assertFalse(h.seriesArmed.value)
        warmJob.cancel()
    }

    @Test
    fun `armSeries from a season page writes the parent series id and name`() = runTest {
        // A SEASON detail resolves to its parent series: the arm must land
        // on the series id (not the season's own id) under the SERIES name,
        // or the armed list would show the season label against a dead id.
        val seasonDetail = MediaDetail(
            item = MediaItem(
                id = "season-1",
                name = "Season 1",
                mediaType = MediaType.SEASON,
                seriesId = "series-1",
                seriesName = "Series",
            ),
        )
        val h = makeActions(scope = helperScope(), detail = seasonDetail)
        coEvery { policyStore.manualArmSeries(any(), any()) } returns Unit

        h.armSeries()
        advanceUntilIdle()

        coVerify(exactly = 1) { policyStore.manualArmSeries("series-1", "Series") }
    }

    @Test
    fun `seriesArmed mirrors the parent series arm row on a season page`() = runTest {
        val seasonDetail = MediaDetail(
            item = MediaItem(
                id = "season-1",
                name = "Season 1",
                mediaType = MediaType.SEASON,
                seriesId = "series-1",
                seriesName = "Series",
            ),
        )
        val armsFlow = MutableStateFlow(
            listOf(SeriesDownloadArm(seriesId = "series-1", mode = AutoDownloadMode.FOLLOW_GLOBAL, seriesName = "Series")),
        )
        every { policyStore.observeArmedSeries() } returns armsFlow
        val h = makeActions(scope = helperScope(), detail = seasonDetail)
        val warmJob = launch { h.seriesArmed.collect { /* warm */ } }
        advanceUntilIdle()

        assertTrue(h.seriesArmed.value)
        warmJob.cancel()
    }
    // endregion

    // region loadDownloadSheetEpisodes — on-demand per-season cache + idempotency
    @Test
    fun `loadDownloadSheetEpisodes expands once and is idempotent for a fetched season`() = runTest {
        val ep1 = MediaItem(id = "e1", name = "E1", mediaType = MediaType.EPISODE)
        val expandCalls = mutableListOf<Pair<String, String>>()
        val h = makeActions(
            scope = helperScope(),
            itemId = "item-1",
            expandCalls = expandCalls,
            expandedEpisodes = { listOf(ep1) },
        )

        h.loadDownloadSheetEpisodes("s1")
        advanceUntilIdle()
        // Second call for the same season is a no-op (already in fetchedSeasonIds).
        h.loadDownloadSheetEpisodes("s1")
        advanceUntilIdle()

        assertEquals(listOf("item-1" to "s1"), expandCalls)
        assertEquals(mapOf("s1" to listOf(ep1)), h.state.value.downloadSheetEpisodes)
    }

    @Test
    fun `loadDownloadSheetEpisodes with a null session is a no-op`() = runTest {
        val actions = DownloadLifecycleActions(
            scope = helperScope(),
            session = MutableStateFlow(null),
            messages = messages.flow,
            strings = strings,
            downloadIntake = downloadIntake,
            downloadsStore = downloadsStore,
            adaptiveBitrateManager = adaptiveBitrateManager,
            downloadRepository = downloadRepository,
            downloadWriter = downloadWriter,
            mediaDetailProvider = mediaDetailProvider,
            policyStore = policyStore,
            autoDownloadScheduler = autoDownloadScheduler,
        )

        actions.loadDownloadSheetEpisodes("s1")
        advanceUntilIdle()

        coVerify(exactly = 0) { mediaDetailProvider.expandSeason(any(), any()) }
    }

    @Test
    fun `resetDownloadSheetState clears the per-season cache so the next load re-expands`() = runTest {
        val ep1 = MediaItem(id = "e1", name = "E1", mediaType = MediaType.EPISODE)
        val expandCalls = mutableListOf<Pair<String, String>>()
        val h = makeActions(
            scope = helperScope(),
            itemId = "item-1",
            expandCalls = expandCalls,
            expandedEpisodes = { listOf(ep1) },
        )

        h.loadDownloadSheetEpisodes("s1")
        advanceUntilIdle()
        h.resetDownloadSheetState()
        h.loadDownloadSheetEpisodes("s1")
        advanceUntilIdle()

        // Reset dropped the fetched-season cache → the season re-expands.
        assertEquals(listOf("item-1" to "s1", "item-1" to "s1"), expandCalls)
    }
    // endregion

    // region download-details sheet inventory (moved from the VM body)
    @Test
    fun `loadDownloadFileInventory loads from the repository into state`() = runTest {
        val inventory = mockk<com.raulshma.jellyplay.core.model.DownloadFileInventory>(relaxed = true)
        coEvery { downloadWriter.getDownloadFileInventory("m1") } returns inventory
        val detail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))
        val h = makeActions(scope = helperScope(), detail = detail)

        h.loadDownloadFileInventory()
        advanceUntilIdle()

        assertEquals(inventory, h.state.value.downloadFileInventory)
        assertFalse(h.state.value.isLoadingDownloadFiles)
    }

    @Test
    fun `clearDownloadFileInventory resets the sheet inventory`() = runTest {
        val detail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))
        val h = makeActions(scope = helperScope(), detail = detail)

        h.clearDownloadFileInventory()

        assertNull(h.state.value.downloadFileInventory)
        assertFalse(h.state.value.isLoadingDownloadFiles)
    }
    // endregion

    // region episode download progress (download-progress flow collection + merge)
    @Test
    fun `in-flight progress rows re-key onto episode ids with their fraction`() = runTest {
        val progressFlow = MutableStateFlow(
            mapOf(
                "d1" to DownloadProgress(
                    id = "d1", downloadedBytes = 250, speedBytesPerSec = 10,
                    mediaItemId = "e1", totalSizeBytes = 1000,
                ),
            ),
        )
        val h = makeActions(scope = helperScope(), activeProgressFlow = progressFlow)
        advanceUntilIdle()

        assertEquals(mapOf("e1" to 0.25f), h.state.value.episodeDownloadProgress)
    }

    @Test
    fun `progress ticks merge in-flight rows and absent rows drop out`() = runTest {
        // Two in-flight rows; a row without the item join and a row with an
        // unknown total (a PENDING row before its size probe) drop out.
        val progressFlow = MutableStateFlow(
            mapOf(
                "d1" to DownloadProgress(
                    id = "d1", downloadedBytes = 100, speedBytesPerSec = 10,
                    mediaItemId = "e1", totalSizeBytes = 400,
                ),
                "d2" to DownloadProgress(
                    id = "d2", downloadedBytes = 100, speedBytesPerSec = 10,
                    mediaItemId = "e2", totalSizeBytes = 200,
                ),
                "d3" to DownloadProgress(
                    id = "d3", downloadedBytes = 50, speedBytesPerSec = 10,
                    mediaItemId = null, totalSizeBytes = 100,
                ),
                "d4" to DownloadProgress(
                    id = "d4", downloadedBytes = 50, speedBytesPerSec = 10,
                    mediaItemId = "e4", totalSizeBytes = 0,
                ),
            ),
        )
        val h = makeActions(scope = helperScope(), activeProgressFlow = progressFlow)
        advanceUntilIdle()
        assertEquals(mapOf("e1" to 0.25f, "e2" to 0.5f), h.state.value.episodeDownloadProgress)

        // d1 completes: its row leaves the in-flight window on the next
        // emission (an "absent" row for the map) while d2 keeps moving.
        progressFlow.value = mapOf(
            "d2" to DownloadProgress(
                id = "d2", downloadedBytes = 200, speedBytesPerSec = 10,
                mediaItemId = "e2", totalSizeBytes = 200,
            ),
        )
        advanceUntilIdle()

        assertEquals(mapOf("e2" to 1f), h.state.value.episodeDownloadProgress)
    }

    @Test
    fun `two in-flight rows for one episode resolve to the latest emission`() = runTest {
        assertEquals(
            mapOf("e1" to 0.75f),
            episodeDownloadProgress(
                listOf(
                    DownloadProgress("d1", 25, 0, mediaItemId = "e1", totalSizeBytes = 100),
                    DownloadProgress("d2", 75, 0, mediaItemId = "e1", totalSizeBytes = 100),
                ),
            ),
        )
    }

    @Test
    fun `episode progress map is empty with no active downloads`() = runTest {
        val h = makeActions(scope = helperScope())
        advanceUntilIdle()

        assertTrue(h.state.value.episodeDownloadProgress.isEmpty())
        // Navigation reset leaves the live projection alone (rows self-remove
        // when their transfer leaves the in-flight window); the default state
        // equality in the resetForNavigation test pins the empty start.
        h.resetForNavigation()
        assertTrue(h.state.value.episodeDownloadProgress.isEmpty())
    }

    @Test
    fun `download progress fraction is null while the total size is unknown`() {
        assertNull(
            DownloadProgress("d1", 50, 0, mediaItemId = "e1", totalSizeBytes = 0).progressFraction,
        )
        assertEquals(
            0.5f,
            DownloadProgress("d1", 50, 0, mediaItemId = "e1", totalSizeBytes = 100).progressFraction,
        )
        // A row overshooting its probe (size raced the completion write) clamps.
        assertEquals(
            1f,
            DownloadProgress("d1", 200, 0, mediaItemId = "e1", totalSizeBytes = 100).progressFraction,
        )
    }
    // endregion

    // region rootState projection
    @Test
    fun `rootState mirrors root fields but excludes the per-tick progress map`() = runTest {
        val progressFlow = MutableStateFlow(
            mapOf(
                "d1" to DownloadProgress(
                    id = "d1", downloadedBytes = 250, speedBytesPerSec = 10,
                    mediaItemId = "e1", totalSizeBytes = 1000,
                ),
            ),
        )
        // Metered link over the warning threshold: startDownload surfaces the
        // cellular warning — a real root-field change — without touching the
        // intake.
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(MediaSource(id = "src-1", name = "Source", size = 60L * 1024L * 1024L)),
        )
        val h = makeActions(
            scope = helperScope(),
            detail = detail,
            unmetered = false,
            downloadsSlice = DownloadsSlice(cellularDownloadSizeWarningMb = 50),
            activeProgressFlow = progressFlow,
        )
        advanceUntilIdle()

        // The full state carries the tick map; the slim projection does not —
        // a ~2 s transfer tick must not reach the screen root's collect.
        assertEquals(mapOf("e1" to 0.25f), h.state.value.episodeDownloadProgress)
        assertEquals(
            DownloadRootState(
                isDownloading = false,
                isDownloadingSeries = false,
                downloadedEpisodeIds = emptySet(),
                downloadPicker = DownloadPickerState(),
                cellularDownloadWarningMb = null,
            ),
            h.rootState.value,
        )

        h.startDownload()
        advanceUntilIdle()
        assertEquals(60, h.rootState.value.cellularDownloadWarningMb)
    }
    // endregion
}

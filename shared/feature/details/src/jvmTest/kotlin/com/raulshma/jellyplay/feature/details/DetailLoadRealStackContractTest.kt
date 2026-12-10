package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.catalogue.EpisodeCatalogue
import com.raulshma.jellyplay.core.data.offline.OfflineModeManager
import com.raulshma.jellyplay.core.data.playback.PlaybackSourceResolver
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.LocalStreamProbe
import com.raulshma.jellyplay.core.data.repository.MediaRepositoryCacheInvalidation
import com.raulshma.jellyplay.core.data.repository.MusicCatalogue
import com.raulshma.jellyplay.core.data.repository.OfflineRepository
import com.raulshma.jellyplay.core.data.repository.UnifiedMediaDetailProviderImpl
import com.raulshma.jellyplay.core.model.DetailOrigin
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.OfflineMediaItem
import com.raulshma.jellyplay.core.model.OfflineMode
import com.raulshma.jellyplay.core.model.RemoteConnectivity
import com.raulshma.jellyplay.core.model.SystemTimeSource
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The detail-read contract between its two REAL halves — the provider
 * (`UnifiedMediaDetailProviderImpl`) and its consumer ([DetailLoadOrchestrator])
 * — wired through [MediaDetailProvider] the way production wires them (the
 * `HomeFeedRealStackContractTest` precedent, ADR-0008; glossary "Real-stack
 * contract suite" and "Content generation").
 *
 * The orchestrator reads NOTHING but `MediaDetailSnapshot.contentGeneration` to
 * tell a re-resolution from an attachment tick, so that contract is split
 * across two suites that each test their half against a double of the other:
 *
 *  - `UnifiedMediaDetailProviderImplTest` pins that the provider mints a
 *    generation per published resolution and keeps it across attachment ticks —
 *    read off snapshots, with no consumer to carry an origin or preserve a
 *    patch.
 *  - [DetailLoadOrchestratorChoreographyTest] pins the latch — against a
 *    hand-fed flow whose generations the test chooses, so nothing there proves
 *    where a real provider's emission lands.
 *
 * The regression this suite answers lived exactly in that gap: a mode flip
 * re-resolves with no refresh tick, was published under the outgoing
 * generation, read as an attachment tick, and the stale origin survived.
 * Neither half could fail alone there — which is the bar for a real-stack
 * suite.
 *
 * Everything else stays a double: the provider's collaborators are the mockk
 * set its own suite builds it with, the orchestrator's are
 * [DetailLoadOrchestratorTestGraph]. Virtual time: the provider's app scope is
 * scheduler-linked like the graph's scope (a SupervisorJob over the test
 * scheduler, NOT a child of the TestScope — the session's parked collectors
 * must not block runTest's completion wait); both halves run on the one
 * scheduler, so `advanceUntilIdle` settles a round trip across the seam.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DetailLoadRealStackContractTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // ── The provider's collaborators (its own suite's construction set) ────

    private val detailFeed: DetailFeed = mockk(relaxed = true)
    private val musicCatalogue: MusicCatalogue = mockk(relaxed = true)
    private val cacheInvalidation: MediaRepositoryCacheInvalidation = mockk(relaxed = true)
    private val offlineRepository: OfflineRepository = mockk(relaxed = true)
    private val downloadRepository: DownloadRepository = mockk(relaxed = true)
    private val episodeCatalogue: EpisodeCatalogue = mockk(relaxed = true)
    private val playbackSourceResolver: PlaybackSourceResolver = mockk(relaxed = true)
    private val offlineModeManager: OfflineModeManager = mockk()
    private val localStreamProbe: LocalStreamProbe = mockk(relaxed = true)

    /** The mode flow the provider both resolves on and attaches from. */
    private val offlineMode = MutableStateFlow(OfflineMode.ONLINE)

    /** The item's download row — the attachment-tick driver. */
    private val downloads = MutableStateFlow<DownloadItem?>(null)

    private var graph: DetailLoadOrchestratorTestGraph? = null
    private var providerScope: CoroutineScope? = null

    @AfterTest
    fun tearDown() {
        graph?.cancel()
        providerScope?.cancel()
    }

    /** The server's view of the item — what an online resolution publishes. */
    private val remoteMovie = MediaDetail(
        item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
        studios = emptyList(),
    )

    /** The downloaded copy — what an offline resolution publishes. */
    private val localMovie = OfflineMediaItem(
        id = "m1",
        name = "Movie",
        mediaType = MediaType.MOVIE,
        posterPath = "/data/offline/m1/poster.jpg",
        downloadPath = "/data/offline/m1/movie.mkv",
        downloadStatus = DownloadStatus.COMPLETED,
        totalSizeBytes = 1_000L,
    )

    private fun downloadingItem(downloadedBytes: Long): DownloadItem = DownloadItem(
        id = "dl-m1",
        mediaItemId = "m1",
        name = "Movie",
        mediaType = MediaType.MOVIE,
        downloadPath = "/data/offline/m1/movie.mkv",
        downloadUrl = "",
        totalSizeBytes = 1_000L,
        downloadedBytes = downloadedBytes,
        status = DownloadStatus.DOWNLOADING,
    )

    /**
     * The real provider over the mockk collaborators, wired behind the
     * orchestrator in place of the graph's strict provider double.
     * [localItem] is the item's offline row — present only where a test
     * resolves locally.
     */
    private fun TestScope.buildGraph(localItem: OfflineMediaItem? = null): DetailLoadOrchestratorTestGraph {
        every { offlineModeManager.offlineMode } returns offlineMode
        coEvery { detailFeed.getMediaDetail("m1", any()) } returns Result.success(remoteMovie)
        every { offlineRepository.getOfflineDetail("m1") } returns MutableStateFlow(localItem)
        every { downloadRepository.getDownloadByMediaItemIdFlow("m1") } returns downloads
        every { offlineRepository.getOfflineSyncState("m1") } returns flowOf(null)

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        providerScope = scope
        return DetailLoadOrchestratorTestGraph(
            this,
            provider = UnifiedMediaDetailProviderImpl(
                detailFeed = detailFeed,
                musicCatalogue = musicCatalogue,
                cacheInvalidation = cacheInvalidation,
                offlineRepository = offlineRepository,
                downloadRepository = downloadRepository,
                downloadWriter = mockk(relaxed = true),
                episodeCatalogue = episodeCatalogue,
                playbackSourceResolver = playbackSourceResolver,
                offlineModeManager = offlineModeManager,
                localStreamProbe = localStreamProbe,
                appScope = scope,
                timeSource = SystemTimeSource(),
            ),
        ).also {
            graph = it
            runCurrent() // the init-block burst collector subscribes
        }
    }

    // ── Pin 1: a mode flip arrives as a new generation ─────────────────────
    //
    // The flip re-resolves with NO refresh tick: the provider's own mode
    // collector runs the resolve and the consumer only observes. The provider
    // must publish it under a FRESH generation — the orchestrator's latch then
    // takes the wholesale branch, which is the only one that writes `origin`.
    // Published under the outgoing generation it reads as an attachment tick:
    // the attachment fields adopt, the remote origin stays, and the ⋮ download
    // gates and the playlist entries read key on the stale flag.

    @Test
    fun modeFlip_withNoRefreshTick_isAdoptedWholesale_originIncluded() =
        runTest(mainDispatcherRule.testDispatcher) {
            val g = buildGraph(localItem = localMovie)
            g.orchestrator.load("m1", refresh = false)
            advanceUntilIdle()
            assertEquals(DetailOrigin.REMOTE, g.orchestrator.state.value.origin)

            offlineMode.value = OfflineMode.OFFLINE_MANUAL
            advanceUntilIdle()

            val flipped = g.orchestrator.state.value
            assertEquals(
                DetailOrigin.LOCAL_OFFLINE_MODE,
                flipped.origin,
                "a re-resolution must arrive as a new generation and adopt the origin, not only the attachment fields",
            )
            assertEquals(RemoteConnectivity.BLOCKED, flipped.detailContext?.connectivity)
            assertFalse(flipped.capabilities.remoteDiscovery)
        }

    // ── Pin 2: a real attachment tick keeps the generation ─────────────────
    //
    // The download row advances. The provider re-emits the SAME content under
    // the SAME generation with the attachment re-read, and the latch takes the
    // attachment branch: the attachment fields adopt, the consumer's optimistic
    // content stays. Either half breaking alone regresses it — the provider
    // stamping attachment ticks as new content, or the latch adopting content
    // on a same-generation tick.

    @Test
    fun attachmentTick_fromTheRealProvider_preservesTheConsumerPatch_andAdoptsTheAttachmentField() =
        runTest(mainDispatcherRule.testDispatcher) {
            val g = buildGraph()
            g.orchestrator.load("m1", refresh = false)
            advanceUntilIdle()
            assertFalse(g.orchestrator.state.value.detail!!.item.isFavorite)
            assertNull(g.orchestrator.state.value.detailContext?.download)

            // The consumer's optimistic write through the narrow update seam —
            // the VM's optimistic user-data patch lands exactly this shape
            // after a successful mutation.
            g.orchestrator.update { state ->
                state.copy(
                    detail = state.detail?.copy(item = state.detail.item.copy(isFavorite = true)),
                )
            }
            assertTrue(g.orchestrator.state.value.detail!!.item.isFavorite)

            downloads.value = downloadingItem(downloadedBytes = 400L)
            advanceUntilIdle()

            val afterTick = g.orchestrator.state.value
            assertTrue(
                afterTick.detail!!.item.isFavorite,
                "an attachment tick must not clobber the consumer's optimistic content",
            )
            val attachment = afterTick.detailContext?.download
            assertEquals(DownloadStatus.DOWNLOADING, attachment?.status)
            assertEquals(400L, attachment?.downloadedBytes)
        }
}

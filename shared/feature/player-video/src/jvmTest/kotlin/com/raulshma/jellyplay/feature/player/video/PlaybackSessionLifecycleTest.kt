package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.OfflinePlaybackFacade
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.datastore.playback.PlaybackStore
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaStreamSelection
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaybackMode
import com.raulshma.jellyplay.core.model.PlayMethod
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.ResolvedPlayback
import com.raulshma.jellyplay.core.model.StreamingQuality
import com.raulshma.jellyplay.core.testfixtures.FakeMediaEngine
import com.raulshma.jellyplay.feature.player.video.engine.EngineError
import com.raulshma.jellyplay.feature.player.video.engine.EnginePlaybackState
import com.raulshma.jellyplay.feature.player.video.engine.MediaEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/**
 * Session-lifecycle behaviors of [PlaybackSession] that its sibling suites
 * do not pin ([PlaybackSessionReportingTest] owns the reporting/persist/
 * release surface; [PlaybackSessionResumeTicksTest] owns the pure resume
 * resolver). This suite covers:
 *
 *  1. `initialize`'s ordered choreography — hook sequence, latch resets,
 *     remote-routing and same-item short-circuit early-returns, the
 *     single-flight load-job cancel, the SyncPlay conditional re-attach, the
 *     disposed-coordinator re-arm, and the process-death play-session-id
 *     restore;
 *  2. the mini-player reclaim BODY ([PlaybackSession.loadReclaimedEngine]);
 *  3. the retry/reload paths ([PlaybackSession.retryWithEngine] /
 *     [PlaybackSession.retryPlayback] / [PlaybackSession.reloadForStreamChange] /
 *     [PlaybackSession.switchMediaSource]) — including that every engine-swap
 *     arm ends in the tracking rebind;
 *  4. the engine-decision fan-out executed session-side (engine errors →
 *     [SessionEvent.ShowError], the FORCE_DIRECT_PLAY fallback chain, ENDED,
 *     and the released-session guards);
 *  5. Cinema Mode sequencing ([PlaybackSession.beginCinemaMode] /
 *     [PlaybackSession.advanceCinemaIntro]) and the intro load's LOAD-slot
 *     choreography (single-flight rapid advances, the external-initialize
 *     cancellation, the post-teardown no-op);
 *  6. the coalesced seek-mirror write on a virtual clock.
 *
 * Conventions match [PlaybackSessionReportingTest]: the session's injected
 * scope is unconfined on the test scheduler (synchronous launches + a virtual
 * clock for the 500 ms seek coalescing), repositories are relaxed mocks,
 * VM-facing seams are recording fakes. The whole construction graph comes
 * from [PlaybackSessionTestGraph] (the session is its own
 * composition root): the session's release scope is built internally
 * ([PlaybackSession.releaseScope]) — the per-test teardown cancels it via
 * that instance, the owner's cancel-after-release ordering.
 *
 * The ui-mirror seams the session used to receive as constructor lambdas are
 * session-derived over the graph's [PlayerStateHandles] now; the suite
 * observes them at their single home (the real handle state): the
 * cinema-intro mirror via `uiState.cinemaIntroState`, the playback-mode
 * mirror via `uiState.uiPrefs.playbackMode` (the test writes the fallback
 * latch's precondition the same way), the playhead seed via
 * `handles.positionMs`, and the pending stream selection through the
 * track-selection helper's consumption semantics (pinned helper-side in
 * [TrackSelectionHelperTest] and order-wise source-side in
 * [PlaybackSessionCompositionTest]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackSessionLifecycleTest {

    private lateinit var graph: PlaybackSessionTestGraph
    private lateinit var session: PlaybackSession
    private lateinit var playerSessionManager: PlayerSessionManager
    private lateinit var sessionStateFlow: MutableStateFlow<PlayerSessionState>
    private lateinit var engine: FakeMediaEngine
    private lateinit var playbackRepository: PlaybackRepository
    private lateinit var offlinePlaybackFacade: OfflinePlaybackFacade
    private lateinit var playbackStore: PlaybackStore
    private lateinit var progressReporter: PlaybackProgressReporter
    private lateinit var mediaSessionController: MediaSessionController
    private lateinit var pipeline: SessionLoadPipeline
    private lateinit var hooks: RecordingHooks
    private lateinit var positionStore: FakePositionStore
    private lateinit var detailFeed: DetailFeed

    private val events = mutableListOf<SessionEvent>()
    private val startedRequests = mutableListOf<LoadRequest>()

    private var wasInSyncPlay = false

    private fun TestScope.buildSession(
        realHooks: Boolean = false,
        currentItemId: String? = null,
        playSessionId: String? = null,
    ) {
        hooks = RecordingHooks(
            routeToRemote = { false },
            reclaimEngine = { null },
            syncPlayProbe = { wasInSyncPlay },
        )
        graph = PlaybackSessionTestGraph(
            testScope = this,
            hooks = hooks,
            initialItem = currentItemId,
            initialPlaySessionId = playSessionId,
            useRealHooks = realHooks,
        )
        session = graph.session
        playerSessionManager = graph.playerSessionManager
        sessionStateFlow = graph.sessionStateFlow
        engine = graph.engine
        playbackRepository = graph.playbackRepository
        offlinePlaybackFacade = graph.offlinePlaybackFacade
        playbackStore = graph.playbackStore
        progressReporter = graph.progressReporter
        mediaSessionController = graph.mediaSessionController
        detailFeed = graph.detailFeed
        positionStore = graph.positionStore
        pipeline = graph.pipeline
        every { pipeline.start(any(), any()) } answers {
            startedRequests += secondArg<LoadRequest>()
            hooks.calls += "startPipeline"
            Job()
        }

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            session.events.collect { events += it }
        }
        testScheduler.runCurrent()
    }

    @AfterTest
    fun tearDown() {
        // Cancel the session's internally-built release scope AFTER its work
        // was verified, then the session scope — the owner's teardown path,
        // as in the VM's onCleared (cancel-after-release ordering).
        if (this::graph.isInitialized) {
            session.releaseScope.cancel()
            graph.sessionScope.cancel()
        }
    }

    private fun request(
        itemId: String = "item-9",
        startPositionTicks: Long = 0L,
        allowCinemaMode: Boolean = true,
    ) = LoadRequest(
        itemId = itemId,
        mediaSourceId = "ms-$itemId",
        startPositionTicks = startPositionTicks,
        allowCinemaMode = allowCinemaMode,
        subtitleStreamIndex = null,
        audioStreamIndex = null,
    )

    // ── 1. initialize choreography ───────────────────────────────────────────

    @Test
    fun initialize_runsHooksInOrder_andStartsThePipeline() = runTest {
        buildSession() // no current item: the outgoing stop-report is a no-op

        session.initialize(
            LoadRequest(
                itemId = "item-9",
                mediaSourceId = "ms-9",
                startPositionTicks = 30_000_000L,
                allowCinemaMode = true,
                subtitleStreamIndex = 2,
                audioStreamIndex = 1,
            ),
        )

        assertEquals(
            listOf(
                "rearmTransports",
                "resetForNewItem",
                "routeToRemotePlaySession",
                "wasInSyncPlay",
                "tryReclaimMiniPlayer",
                "releaseMiniPlayerState",
                "releaseInternalsVmPart",
                "clearTrickplay",
                "startPipeline",
            ),
            hooks.calls,
            "the VM-bound hook order is fixed (B3 split: VM teardown half after the session's)",
        )
        // The pending selection carries the request's stream indices.
        assertEquals(
            listOf(MediaStreamSelection(audioStreamIndex = 1, subtitleStreamIndex = 2)),
            hooks.resetSelections,
        )
        // The session-owned teardown half ran synchronously too.
        verify(exactly = 1) { mediaSessionController.release() }
        verify(exactly = 1) { playerSessionManager.release() }
        // The pipeline receives the ORIGINAL request object, verbatim.
        assertEquals(
            listOf(
                LoadRequest(
                    itemId = "item-9",
                    mediaSourceId = "ms-9",
                    startPositionTicks = 30_000_000L,
                    allowCinemaMode = true,
                    subtitleStreamIndex = 2,
                    audioStreamIndex = 1,
                ),
            ),
            startedRequests.toList(),
        )
        assertFalse(session.released, "initialize clears the released latch")
    }

    @Test
    fun initialize_resetsTheSeekStopAndReleaseLatches() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.advanceTo(30_000L)
        session.seekPersisted(42_000L) // arms the seek latch, fresh within the 3 s window
        session.reportCurrentPlaybackStopped() // latches the Stop dedup for server-1
        session.released = true

        session.initialize(request())

        // The seek latch was dropped: the report position falls back to the
        // engine's (the dropped latch cannot win).
        assertEquals(30_000L, session.getReportPositionMs())
        // The Stop dedup was cleared: the outgoing-session report inside
        // initialize (step 7 — after the reset) went out as a SECOND stop for
        // the same session id, at the ENGINE position — a stale latch would
        // have deduped it against the pre-initialize report.
        coVerify(exactly = 1) {
            playbackRepository.reportPlaybackStopped("item-1", "server-1", 420_000_000L)
        }
        coVerify(exactly = 1) {
            playbackRepository.reportPlaybackStopped("item-1", "server-1", 300_000_000L)
        }
        assertFalse(session.released)
    }

    @Test
    fun initialize_cancelsTheInFlightLoad_latestLoadWins() = runTest {
        buildSession()
        val firstLoad = CompletableDeferred<Unit>()
        val firstJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            firstLoad.await()
        }
        startedRequests.clear()
        hooks.calls.clear()
        every { pipeline.start(any(), any()) } answers {
            startedRequests += secondArg<LoadRequest>()
            firstJob
        }
        session.initialize(request(itemId = "item-1"))
        assertFalse(firstJob.isCancelled)

        // A second initialize (new item) must cancel the first load's job
        // before launching its own — no interleaved network/teardown effects.
        session.initialize(request(itemId = "item-2"))

        assertTrue(firstJob.isCancelled)
        // Both loads reached the pipeline (the first was cancelled after
        // starting); the LATEST request is the one that owns the session.
        assertEquals("item-2", startedRequests.last().itemId)
    }

    @Test
    fun initialize_remoteRoutingEarlyReturn_completesWithoutAnyLoad() = runTest {
        buildSession()
        hooks.routeToRemote = { true }

        val job = session.initialize(request())

        assertTrue(job.isCompleted, "the routing early-return yields a completed no-load job")
        assertEquals(
            listOf("rearmTransports", "resetForNewItem", "routeToRemotePlaySession"),
            hooks.calls,
            "no teardown, no reclaim, no pipeline start may run behind the routing gate",
        )
        assertTrue(startedRequests.isEmpty())
    }

    @Test
    fun initialize_sameItemLiveWithZeroStartPosition_shortCircuits() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.playbackState.value = EnginePlaybackState.READY
        engine.advanceTo(0L)

        val job = session.initialize(request(itemId = "item-1"))

        assertTrue(job.isCompleted)
        assertTrue(startedRequests.isEmpty())
    }

    @Test
    fun initialize_sameItemWithProgress_reloads() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.playbackState.value = EnginePlaybackState.READY
        engine.advanceTo(5_000L)

        session.initialize(request(itemId = "item-1"))

        assertEquals(listOf(request(itemId = "item-1")), startedRequests.toList())
    }

    @Test
    fun initialize_sameItemEnded_reloads() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.playbackState.value = EnginePlaybackState.ENDED

        session.initialize(request(itemId = "item-1"))

        assertEquals(1, startedRequests.size)
    }

    @Test
    fun initialize_sameItemWithAnExplicitStartPosition_reloads() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.playbackState.value = EnginePlaybackState.READY
        engine.advanceTo(0L)

        session.initialize(request(itemId = "item-1", startPositionTicks = 60_000_000L))

        assertEquals(1, startedRequests.size)
    }

    @Test
    fun initialize_stopReportsTheOutgoingSession_beforeTeardown() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.advanceTo(30_000L)

        session.initialize(request(itemId = "item-2"))

        coVerify(exactly = 1) {
            playbackRepository.reportPlaybackStopped("item-1", "server-1", 300_000_000L)
        }
        assertEquals(1, startedRequests.size)
    }

    @Test
    fun initialize_reattachesSyncPlay_onlyWhenItWasActive() = runTest {
        buildSession()
        wasInSyncPlay = true

        session.initialize(request())

        assertTrue(
            hooks.calls.indexOf("reattachSyncPlay") in 0 until hooks.calls.indexOf("startPipeline"),
            "the SyncPlay re-attach rides the load prefix, before the pipeline starts",
        )

        // The negative branch: a non-SyncPlay entry never re-attaches.
        wasInSyncPlay = false
        session.initialize(request(itemId = "item-3"))
        assertEquals(1, hooks.calls.count { it == "reattachSyncPlay" })
    }

    @Test
    fun initialize_afterADisposedCoordinator_reArmsItAndPokesTheVm() = runTest {
        buildSession()
        session.engineEventCoordinator.dispose()
        assertTrue(session.engineEventCoordinator.disposed)

        session.initialize(request())

        assertFalse(
            session.engineEventCoordinator.disposed,
            "the Activity-scoped VM is reused across media — every load re-arms the coordinator",
        )
        // The re-arm's VM-side poke is session-internal now (the shell's
        // onRearmed restarts the session's mirror collectors), so the
        // observable equivalent of the old recording hook fires here: the
        // RE-ARMED coordinator is live — its decisions reach the session's
        // event pipe again.
        engine.errorEmissions.tryEmit(EngineError.Network(null))
        testScheduler.runCurrent()
        assertEquals(
            listOf<SessionEvent>(SessionEvent.ShowError(EngineError.Network(null).message, true, false)),
            events,
            "the re-armed coordinator's decisions still reach the session's event pipe",
        )
    }

    @Test
    fun initialize_restoresTheSavedPlaySessionId_forTheSameItem_only() = runTest {
        buildSession()
        positionStore.savedItemIdValue = "item-9"
        positionStore.savedPlaySessionIdValue = "srv-9"

        session.initialize(request(itemId = "item-9"))
        // The resolver falls back to the local id (the graph's state carries
        // no server-issued id), which the item-loaded verb rebound to the
        // restored one.
        assertEquals("srv-9", session.positionLedger.currentPlaySessionId)

        // A different item must allocate a FRESH local session id.
        session.initialize(request(itemId = "item-8"))
        assertNotEquals("srv-9", session.positionLedger.currentPlaySessionId)
    }

    // ── 2. Mini-player reclaim body ──────────────────────────────────────────

    private fun detail(itemId: String) = MediaDetail(
        item = MediaItem(id = itemId, name = "Reclaimed", mediaType = MediaType.MOVIE),
    )

    @Test
    fun initialize_reclaimGate_bindsTheReclaimedEngine_withoutThePipeline() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        sessionStateFlow.value = sessionStateFlow.value.copy(title = "Mini Title", subtitle = "Sub")
        val reclaimedEngine = FakeMediaEngine()
        hooks.reclaimEngine = { reclaimedEngine }
        coEvery { detailFeed.getMediaDetail("item-1", any()) } returns
            Result.success(detail("item-1"))

        session.initialize(request(itemId = "item-1"))

        assertEquals(
            listOf(
                "rearmTransports",
                "resetForNewItem",
                "routeToRemotePlaySession",
                "wasInSyncPlay",
                "tryReclaimMiniPlayer",
                "onMiniPlayerReclaimed",
                // Post-bind hydration of the reclaimed item (offline-mirror
                // resume state) — part of the reclaim body, still no pipeline.
                "hydrateReclaimedItem",
            ),
            hooks.calls,
            "the reclaim routing skips the full teardown and the pipeline; the veil lifts synchronously",
        )
        assertTrue(startedRequests.isEmpty())
        verify { playerSessionManager.bindReclaimedEngine(reclaimedEngine, "item-1", detail("item-1")) }
        verify(exactly = 1) { mediaSessionController.createForItem("item-1", "Mini Title", "Sub") }
        verify(exactly = 1) { progressReporter.startPositionTracking() }
        verify(exactly = 1) { progressReporter.startProgressReporting() }
        assertTrue("hydrateReclaimedItem" in hooks.calls)
    }

    @Test
    fun initialize_reclaimGate_detailFailure_skipsHydration() = runTest {
        buildSession()
        hooks.reclaimEngine = { FakeMediaEngine() }
        coEvery { detailFeed.getMediaDetail(any(), any()) } returns
            Result.failure(RuntimeException("offline"))

        session.initialize(request(itemId = "item-1"))

        assertTrue(startedRequests.isEmpty())
        assertFalse("hydrateReclaimedItem" in hooks.calls)
        verify(exactly = 0) { playerSessionManager.bindReclaimedEngine(any(), any(), any()) }
    }

    // ── 3. Retry / reload paths ──────────────────────────────────────────────

    @Test
    fun retryWithEngine_resolvesTheBitrate_swapsTheEngine_andPersistsTheChoice() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.advanceTo(12_000L)

        session.retryWithEngine(
            playerType = PlayerType.MPV,
            playbackSpeed = 1.5f,
            streamingQuality = StreamingQuality.AUTO,
        )

        coVerify(exactly = 1) { playbackStore.setPreferredPlayer(PlayerType.MPV) }
        coVerify(exactly = 1) {
            playerSessionManager.reloadWithEngine(PlayerType.MPV, 12_000L, 1.5f, 8_000_000)
        }
        verify(exactly = 1) { progressReporter.cancelJobs() }
        verify(exactly = 1) { mediaSessionController.release() }
        // The reload rebuild: media session + position/progress tracking.
        verify(exactly = 1) { mediaSessionController.createForItem("item-1", "Test Movie", "2024") }
        verify(exactly = 1) { progressReporter.startPositionTracking() }
        verify(exactly = 1) { progressReporter.startProgressReporting() }
    }

    @Test
    fun retryPlayback_keepsTheStoredEngineChoice() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.advanceTo(12_000L)

        session.retryPlayback(
            playbackSpeed = 1.0f,
            streamingQuality = StreamingQuality.AUTO,
            preferredPlayerType = PlayerType.EXO_PLAYER,
        )

        coVerify(exactly = 0) { playbackStore.setPreferredPlayer(any()) }
        coVerify(exactly = 1) {
            playerSessionManager.reloadWithEngine(PlayerType.EXO_PLAYER, 12_000L, 1.0f, 8_000_000)
        }
    }

    @Test
    fun reloadForStreamChange_withoutAnEngine_isNoOp() = runTest {
        buildSession()
        // The session guards on the manager's engine handle, not the flow.
        every { playerSessionManager.engine } returns null

        session.reloadForStreamChange(MediaStreamSelection(audioStreamIndex = 0, subtitleStreamIndex = null))

        // The engine gate short-circuits BEFORE the load coroutine launches:
        // no reload, and (the pending-stream seed being session-internal now,
        // observable helper-side via TrackSelectionHelperTest) no pending
        // selection can have been armed for a reload that never happens —
        // nothing on the session side ran at all.
        coVerify(exactly = 0) { playerSessionManager.reloadForStreamChange(any(), any()) }
    }

    @Test
    fun reloadForStreamChange_delegatesWithTheFreshSeekPosition() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        session.seekPersisted(45_000L)
        val selection = MediaStreamSelection(audioStreamIndex = null, subtitleStreamIndex = 3)

        session.reloadForStreamChange(selection)

        // The pending selection is seeded inside the load coroutine BEFORE
        // the reload (source-pinned by PlaybackSessionCompositionTest; the seed's
        // consumption semantics are pinned helper-side by
        // TrackSelectionHelperTest) so the ladder can restore the pick on the
        // new engine's first track emissions.
        coVerify(exactly = 1) { playerSessionManager.reloadForStreamChange(selection, 45_000L) }
    }

    @Test
    fun reloadForStreamChange_rebindsTrackingOntoTheReplacementEngine() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        session.seekPersisted(45_000L)
        coEvery {
            playerSessionManager.reloadForStreamChange(any(), any())
        } returns resolved(PlayMethod.TRANSCODE)

        session.reloadForStreamChange(MediaStreamSelection(audioStreamIndex = null, subtitleStreamIndex = 3))

        // The re-issue is a URL swap: the manager releases the outgoing engine
        // and loads a replacement, so the tracking job and the media session —
        // both bound to the released instance — must be rebound (the frozen
        // seek bar / stats / auto-skip after a server-origin track pick).
        coVerify(exactly = 1) {
            playerSessionManager.reloadForStreamChange(MediaStreamSelection(null, 3), 45_000L)
        }
        verify(exactly = 1) { mediaSessionController.createForItem("item-1", "Test Movie", "2024") }
        verify(exactly = 1) { progressReporter.startPositionTracking() }
        verify(exactly = 1) { progressReporter.startProgressReporting() }
    }

    @Test
    fun reloadForStreamChange_unplayableReResolve_keepsTheOutgoingEngineTracked() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        coEvery { playerSessionManager.reloadForStreamChange(any(), any()) } returns null

        session.reloadForStreamChange(MediaStreamSelection(audioStreamIndex = null, subtitleStreamIndex = 3))

        // null = the re-resolve never reached the swap: the live engine is
        // still the tracked one, and a rebind would re-arm its error latches.
        verify(exactly = 0) { mediaSessionController.createForItem(any(), any(), any()) }
        verify(exactly = 0) { progressReporter.startPositionTracking() }
        verify(exactly = 0) { progressReporter.startProgressReporting() }
    }

    @Test
    fun switchMediaSource_rebindsTrackingOntoTheReplacementEngine() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        session.seekPersisted(45_000L)
        coEvery { playerSessionManager.switchMediaSource("ms-2", any()) } returns resolved(PlayMethod.DIRECT_PLAY)

        session.switchMediaSource("ms-2")

        // A version switch is the same URL swap as the stream re-issue: the
        // replacement engine takes over playback, so the tracking job and the
        // media session must follow it (the frozen seek bar / stats after a
        // Version-sheet pick — the position pipeline stayed on the released
        // engine on both ExoPlayer and mpv).
        coVerify(exactly = 1) { playerSessionManager.switchMediaSource("ms-2", 45_000L) }
        verify(exactly = 1) { mediaSessionController.createForItem("item-1", "Test Movie", "2024") }
        verify(exactly = 1) { progressReporter.startPositionTracking() }
        verify(exactly = 1) { progressReporter.startProgressReporting() }
    }

    @Test
    fun switchMediaSource_refusedOrUnplayable_keepsTheOutgoingEngineTracked() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        // null covers every no-op: no session / offline / unknown or
        // already-current source, and an unplayable re-resolve.
        coEvery { playerSessionManager.switchMediaSource("ms-2", any()) } returns null

        session.switchMediaSource("ms-2")

        verify(exactly = 0) { mediaSessionController.createForItem(any(), any(), any()) }
        verify(exactly = 0) { progressReporter.startPositionTracking() }
        verify(exactly = 0) { progressReporter.startProgressReporting() }
    }

    // ── 4. Decision fan-out executed session-side ────────────────────────────

    @Test
    fun engineError_surfacesAsAShowErrorEvent_carryingTheRetryVerdict() = runTest {
        buildSession()

        engine.errorEmissions.tryEmit(EngineError.Network(null))
        testScheduler.runCurrent()

        val event = events.single() as SessionEvent.ShowError
        assertEquals(EngineError.Network(null).message, event.error)
        assertTrue(event.retryable)
        assertFalse(event.clearBuffering)
    }

    @Test
    fun engineError_afterRelease_isDropped() = runTest {
        buildSession()
        session.released = true

        engine.errorEmissions.tryEmit(EngineError.Render(null))
        testScheduler.runCurrent()

        assertTrue(events.isEmpty())
    }

    @Test
    fun playbackEnded_emitsTheEvent_untilRelease() = runTest {
        buildSession()

        engine.playbackState.value = EnginePlaybackState.ENDED
        testScheduler.runCurrent()
        assertEquals(listOf<SessionEvent>(SessionEvent.PlaybackEnded), events)

        // After release, the same decision class is dropped (the error path's
        // guard applies to ENDED too).
        session.released = true
        engine.playbackState.value = EnginePlaybackState.IDLE
        testScheduler.runCurrent()
        engine.playbackState.value = EnginePlaybackState.ENDED
        testScheduler.runCurrent()
        assertEquals(1, events.size)
    }

    @Test
    fun watchdogTimeout_usesTheCurrentEnginesPrimingWindow() = runTest {
        buildSession()
        every { playerSessionManager.primingTimeoutMs() } returns 35_000L
        engine.playbackState.value = EnginePlaybackState.BUFFERING
        testScheduler.advanceTimeBy(30_000L)
        assertTrue(events.isEmpty())
        engine.playbackState.value = EnginePlaybackState.READY
        testScheduler.advanceTimeBy(10_000L)
        assertTrue(events.isEmpty())
    }

    @Test
    fun watchdogTimeout_surfacesAShowErrorThatClearsBuffering() = runTest {
        buildSession()

        engine.playbackState.value = EnginePlaybackState.BUFFERING
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(20_000L)
        testScheduler.runCurrent()

        val event = events.single() as SessionEvent.ShowError
        assertEquals(EngineError.Timeout().message, event.error)
        assertTrue(event.retryable)
        assertTrue(event.clearBuffering, "the start-up watchdog must lift the stuck buffering spinner")
    }

    @Test
    fun forcedDirectPlayError_runsTheTranscodeFallbackChain() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")
        engine.advanceTo(15_000L)
        // The coordinator's fallback-latch policy reads the playback-mode
        // mirror live from the ui state now (the session-derived seam).
        graph.uiState.update { it.copy(uiPrefs = it.uiPrefs.copy(playbackMode = PlaybackMode.FORCE_DIRECT_PLAY)) }
        coEvery {
            playerSessionManager.reloadPlayback(any(), any(), any(), any())
        } returns resolved(PlayMethod.TRANSCODE)

        engine.errorEmissions.tryEmit(EngineError.Decoder("h264", null))
        testScheduler.runCurrent()

        // Decision 1: the one-shot fallback notice from the coordinator. The
        // session's injected notice lambda is the identity here (the VM owns
        // the localized template), so the decision carries the raw error text.
        val inform = events.single() as SessionEvent.InformUser
        assertEquals(EngineError.Decoder("h264", null).message, inform.message)

        // Decision 2 executed session-side: persist FORCE_TRANSCODE,
        // stop-report the failed session, and re-resolve at the engine position.
        assertEquals(
            PlaybackMode.FORCE_TRANSCODE,
            graph.uiState.value.uiPrefs.playbackMode,
            "the fallback writes the in-memory playback-mode mirror",
        )
        coVerify(exactly = 1) { playbackStore.setPlaybackMode(PlaybackMode.FORCE_TRANSCODE) }
        coVerify(exactly = 1) {
            playbackRepository.reportPlaybackStopped("item-1", "server-1", 150_000_000L)
        }
        coVerify(exactly = 1) {
            playerSessionManager.reloadPlayback(
                PlaybackMode.FORCE_TRANSCODE,
                StreamingQuality.AUTO,
                15_000L,
                null,
            )
        }
        verify(exactly = 1) { mediaSessionController.createForItem("item-1", "Test Movie", "2024") }
    }

    private fun resolved(playMethod: PlayMethod) = ResolvedPlayback(
        mediaSourceId = "ms-1",
        streamUrl = "https://jellyfin/stream",
        playMethod = playMethod,
        playSessionId = "server-2",
        maxStreamingBitrate = null,
    )

    // ── 5. Cinema Mode sequencing ────────────────────────────────────────────

    private fun intro(id: String, name: String) = MediaItem(
        id = id,
        name = name,
        mediaType = MediaType.EPISODE,
    )

    @Test
    fun beginCinemaMode_publishesTheIntroUiState_andLoadsTheFirstIntro() = runTest {
        buildSession()
        val intros = listOf(intro("intro-1", "Previously On"), intro("intro-2", "Second"))

        session.beginCinemaMode(intros, request(itemId = "main"))

        assertEquals(
            CinemaIntroUiState(title = "Previously On", currentIndex = 1, totalCount = 2),
            graph.uiState.value.cinemaIntroState,
        )
        coVerify(exactly = 1) { playerSessionManager.loadMedia("intro-1", null, 0L) }
    }

    @Test
    fun beginCinemaMode_blankIntroName_fallsBackToTheGenericLabel() = runTest {
        buildSession()

        session.beginCinemaMode(listOf(intro("intro-1", "  ")), request(itemId = "main"))

        assertEquals(
            CinemaIntroUiState(title = "Intro", currentIndex = 1, totalCount = 1),
            graph.uiState.value.cinemaIntroState,
        )
    }

    @Test
    fun beginCinemaMode_rebindsTheMediaSession_andTracking_butSuppressesProgressReporting() = runTest {
        buildSession()

        session.beginCinemaMode(listOf(intro("intro-1", "Previously On")), request(itemId = "main"))

        // The cinema adopt site goes through the same rebind funnel as the
        // reload/reclaim paths: media session created for the INTRO item,
        // position tracking restarted (seek/buffer bars read it)...
        verify(exactly = 1) { mediaSessionController.createForItem("intro-1", "Test Movie", "2024") }
        verify(exactly = 1) { progressReporter.startPositionTracking() }
        // ...but pre-roll intros are not part of the user's library history —
        // the trackProgress=false divergence: no server-side progress
        // reporting may start for them.
        verify(exactly = 0) { progressReporter.startProgressReporting() }
    }

    @Test
    fun advanceCinemaIntro_movesToTheNextIntro() = runTest {
        buildSession()
        val intros = listOf(intro("intro-1", "One"), intro("intro-2", "Two"))
        session.beginCinemaMode(intros, request(itemId = "main"))

        session.advanceCinemaIntro()

        assertEquals(
            CinemaIntroUiState(title = "Two", currentIndex = 2, totalCount = 2),
            graph.uiState.value.cinemaIntroState,
        )
        coVerify(exactly = 1) { playerSessionManager.loadMedia("intro-2", null, 0L) }
        coVerify(exactly = 0) { pipeline.start(any(), any()) }
    }

    @Test
    fun advanceCinemaIntro_exhausted_resumesTheMainFeature_withoutCinema() = runTest {
        buildSession()
        session.beginCinemaMode(listOf(intro("intro-1", "One")), request(itemId = "main"))
        assertEquals(
            CinemaIntroUiState(title = "One", currentIndex = 1, totalCount = 1),
            graph.uiState.value.cinemaIntroState,
        )

        session.advanceCinemaIntro()

        // The intro ui state clears on the exhausted advance (the write pair
        // the old lambda recording pinned as [set("One"), clear]) so the
        // re-entrant load cannot re-enter cinema mode.
        assertNull(graph.uiState.value.cinemaIntroState)
        // Two cancelJobs: the explicit pre-resume cancel, plus the one inside
        // the re-entrant initialize's session teardown half.
        verify(exactly = 2) { progressReporter.cancelJobs() }
        assertEquals(1, startedRequests.size)
        val main = startedRequests.single()
        assertEquals("main", main.itemId)
        assertEquals("ms-main", main.mediaSourceId)
        assertFalse(main.allowCinemaMode, "the resumed main feature must not re-enter cinema mode")
    }

    @Test
    fun advanceCinemaIntro_withoutAnActiveContext_isNoOp() = runTest {
        buildSession()

        session.advanceCinemaIntro()

        assertNull(graph.uiState.value.cinemaIntroState, "no intro state was ever published")
        coVerify(exactly = 0) { playerSessionManager.loadMedia(any<String>(), any(), any(), any()) }
    }

    @Test
    fun advanceCinemaIntro_rapidTaps_singleFlightThroughTheLoadSlot_lastSkipWins() = runTest {
        buildSession()
        // Park every intro load inside `loadMedia` so each advance's
        // cancel-and-replace hits a LIVE body — the race the LOAD slot
        // serializes. The live set drains as cancelled bodies unwind.
        val gates = mapOf(
            "intro-1" to CompletableDeferred<Unit>(),
            "intro-2" to CompletableDeferred<Unit>(),
            "intro-3" to CompletableDeferred<Unit>(),
        )
        val liveLoads = mutableSetOf<String>()
        coEvery { playerSessionManager.loadMedia(any<String>(), any(), any(), any()) } coAnswers {
            val itemId = firstArg<String>()
            liveLoads += itemId
            try {
                gates.getValue(itemId).await()
            } finally {
                liveLoads -= itemId
            }
        }
        val intros = listOf(intro("intro-1", "One"), intro("intro-2", "Two"), intro("intro-3", "Three"))

        session.beginCinemaMode(intros, request(itemId = "main"))
        assertEquals(setOf("intro-1"), liveLoads)
        session.advanceCinemaIntro()
        testScheduler.runCurrent()
        // The intro-1 body was cancelled before the intro-2 body launched —
        // exactly one intro load in flight at a time.
        assertEquals(setOf("intro-2"), liveLoads)
        session.advanceCinemaIntro()
        testScheduler.runCurrent()
        assertEquals(setOf("intro-3"), liveLoads)

        // Land the final body: the final skip's intro is the one that rebinds.
        gates.getValue("intro-3").complete(Unit)
        testScheduler.runCurrent()
        assertEquals(setOf(), liveLoads)
        assertEquals(
            CinemaIntroUiState(title = "Three", currentIndex = 3, totalCount = 3),
            graph.uiState.value.cinemaIntroState,
            "the final landed intro matches the final skip",
        )
        // Each tap loaded its own intro exactly once — no double-launch, no
        // retried stale load.
        coVerify(exactly = 1) { playerSessionManager.loadMedia("intro-1", null, 0L) }
        coVerify(exactly = 1) { playerSessionManager.loadMedia("intro-2", null, 0L) }
        coVerify(exactly = 1) { playerSessionManager.loadMedia("intro-3", null, 0L) }
        // The superseded bodies never reached the rebind: the media session
        // and the position tracking follow only the final intro.
        verify(exactly = 1) { mediaSessionController.createForItem("intro-3", "Test Movie", "2024") }
        verify(exactly = 0) { mediaSessionController.createForItem("intro-1", any(), any()) }
        verify(exactly = 0) { mediaSessionController.createForItem("intro-2", any(), any()) }
        verify(exactly = 1) { progressReporter.startPositionTracking() }
    }

    @Test
    fun externalInitialize_midIntro_cancelsTheIntroBody_andTheMirrorStaysCleared() = runTest {
        // The REAL hooks: this pin is about the teardown half's semantics (the
        // cinema latch clear + the uiState rebuild), which the recording
        // double only order-pins.
        buildSession(realHooks = true)
        var introBodyResumed = false
        val gate = CompletableDeferred<Unit>()
        coEvery { playerSessionManager.loadMedia(any<String>(), any(), any(), any()) } coAnswers {
            gate.await()
            introBodyResumed = true
        }
        session.beginCinemaMode(listOf(intro("intro-1", "Previously On")), request(itemId = "main"))
        // The intro body is parked inside loadMedia: mirror published, context armed.
        assertEquals(
            CinemaIntroUiState(title = "Previously On", currentIndex = 1, totalCount = 1),
            graph.uiState.value.cinemaIntroState,
        )
        assertNotNull(session.cinemaIntroContext)

        // External initialize (the SyncPlay `onLoadItem` shape): the LOAD slot
        // cancel reaches the parked intro body, then the per-item teardown
        // clears the context and the uiState rebuild clears the mirror.
        session.initialize(request(itemId = "incoming", allowCinemaMode = false))

        assertNull(session.cinemaIntroContext)
        assertNull(graph.uiState.value.cinemaIntroState, "the per-item teardown rebuild clears the mirror")

        // Release the parked load: the cancelled body must not resume (the
        // LOAD slot cancel reached it), must not resurrect the mirror, and
        // must not rebind tracking for the intro it was loading — tracking
        // follows only the new item (driven by the pipeline, mocked here).
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(introBodyResumed, "the parked intro body must be cancelled by the external initialize")
        assertNull(graph.uiState.value.cinemaIntroState, "the cancelled intro body must not resurrect the mirror")
        verify(exactly = 0) { mediaSessionController.createForItem("intro-1", any(), any()) }
        verify(exactly = 0) { progressReporter.startPositionTracking() }
    }

    @Test
    fun advanceCinemaIntro_afterTeardown_isNoOp_andLeavesTheMirrorCleared() = runTest {
        // The REAL hooks: the cinema latch clear lives in the session's own
        // releaseInternalsVmPart, which the recording double does not run.
        buildSession(realHooks = true)
        session.beginCinemaMode(listOf(intro("intro-1", "One")), request(itemId = "main"))
        assertEquals(
            CinemaIntroUiState(title = "One", currentIndex = 1, totalCount = 1),
            graph.uiState.value.cinemaIntroState,
        )

        // The full teardown clears the context (the release split's cinema
        // latch clear + the uiState rebuild's implicit mirror clear).
        session.release(vmTeardownAfterInternals = {})
        assertNull(session.cinemaIntroContext)
        assertNull(graph.uiState.value.cinemaIntroState)

        // A skip tap landing after the teardown is inert: no re-entrant
        // main-feature initialize, no load, the mirror stays cleared.
        session.advanceCinemaIntro()

        assertNull(graph.uiState.value.cinemaIntroState)
        coVerify(exactly = 1) { playerSessionManager.loadMedia(any<String>(), any(), any(), any()) }
        coVerify(exactly = 0) { pipeline.start(any(), any()) }
    }

    // ── 6. Playhead seeding + seek coalescing ────────────────────────────────

    @Test
    fun preSeedPlayhead_seedsTheDisplayOnlyForPositiveTicks() = runTest {
        buildSession()

        session.preSeedPlayhead(0L)
        session.preSeedPlayhead(30_000_000L)

        // The zero write must not disturb the display flow (it starts at 0
        // and only the positive seed moves it, ticks → ms).
        assertEquals(3_000L, graph.handles.positionMs.value)
    }

    @Test
    fun seekPersisted_snapshotsImmediately_andCoalescesTheOfflineMirrorWrite() = runTest {
        buildSession(currentItemId = "item-1", playSessionId = "server-1")

        // Two rapid scrub targets within the 500 ms quiet window.
        session.seekPersisted(10_000L)
        session.seekPersisted(20_000L)

        // The process-death snapshot is synchronous per seek...
        assertEquals(
            listOf(10_000L, 20_000L),
            positionStore.persists.map { it.positionMs },
        )
        // ...but the offline DB mirror is coalesced to ONE write (the last
        // target) after the quiet period.
        coVerify(exactly = 0) { offlinePlaybackFacade.recordProgress(any(), any(), any(), any()) }
        testScheduler.advanceTimeBy(600L)
        testScheduler.runCurrent()
        coVerify(exactly = 1) {
            offlinePlaybackFacade.recordProgress("item-1", 200_000_000L, 20.0, false)
        }
    }

    @Test
    fun seekPersisted_withoutACurrentItem_persistsNothing() = runTest {
        buildSession()

        session.seekPersisted(10_000L)

        assertTrue(positionStore.persists.isEmpty())
        coVerify(exactly = 0) { offlinePlaybackFacade.recordProgress(any(), any(), any(), any()) }
    }

    // ── Fakes ────────────────────────────────────────────────────────────────

    /** Records the VM-bound hook invocations the session makes. */
    private class RecordingHooks(
        var routeToRemote: (LoadRequest) -> Boolean,
        var reclaimEngine: (String) -> MediaEngine?,
        // Named differently from the override: a same-named property makes
        // `wasInSyncPlay()` inside the override resolve to the method itself
        // (infinite recursion, StackOverflowError).
        var syncPlayProbe: () -> Boolean,
    ) : SessionLifecycleHooks {
        val calls = mutableListOf<String>()
        val resetSelections = mutableListOf<MediaStreamSelection>()

        override fun rearmTransports() { calls += "rearmTransports" }

        override fun resetForNewItem(selection: MediaStreamSelection) {
            calls += "resetForNewItem"
            resetSelections += selection
        }

        override fun routeToRemotePlaySession(request: LoadRequest): Boolean {
            calls += "routeToRemotePlaySession"
            return routeToRemote(request)
        }

        override fun tryReclaimMiniPlayer(itemId: String): MediaEngine? {
            calls += "tryReclaimMiniPlayer"
            return reclaimEngine(itemId)
        }

        override fun onMiniPlayerReclaimed() { calls += "onMiniPlayerReclaimed" }

        override fun hydrateReclaimedItem(itemId: String, detail: MediaDetail) {
            calls += "hydrateReclaimedItem"
        }

        override fun releaseMiniPlayerState() { calls += "releaseMiniPlayerState" }

        override fun releaseInternalsVmPart() { calls += "releaseInternalsVmPart" }

        override fun clearTrickplay() { calls += "clearTrickplay" }

        override fun reattachSyncPlay() { calls += "reattachSyncPlay" }

        override fun wasInSyncPlay(): Boolean {
            calls += "wasInSyncPlay"
            return syncPlayProbe()
        }
    }

    // [FakePositionStore] is the recording double (player-video jvmTest, per
    // the test-placement rule): records persists and serves settable saved
    // values; the tests below set only the saved*Value fields the resume path
    // reads.
}

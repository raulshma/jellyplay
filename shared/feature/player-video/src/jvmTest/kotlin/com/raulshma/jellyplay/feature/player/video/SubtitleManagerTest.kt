package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.repository.MergedSubtitleSearch
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.SubtitleProviderRepository
import com.raulshma.jellyplay.core.model.CultureInfo
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.RemoteSubtitleInfo
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.subtitle.SubtitleProviderKind
import com.raulshma.jellyplay.core.model.subtitle.SubtitleSearchResult
import com.raulshma.jellyplay.feature.player.video.engine.SubtitleSource
import com.raulshma.jellyplay.feature.player.video.state.ProviderSubtitleSearchState
import com.raulshma.jellyplay.feature.player.video.state.ReadySubtitleHint
import com.raulshma.jellyplay.feature.player.video.state.RemoteSubtitleSearchState
import com.raulshma.jellyplay.feature.player.video.state.SubtitleState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pure-JVM port of the legacy Android test of the same name (the migration
 * dropped the Robolectric harness). Adaptations: the legacy `Context` mock
 * becomes the [SubtitleContentGateway] fake (the KMP seam for SAF reads) and
 * the legacy Hilt `UserMessageBus` becomes a recording
 * [PlayerVideoMessageBus] fake (the KMP one-shot feedback seam); every
 * `io.mockk.verify { userMessageBus… }` becomes an assertion on the recorded
 * emissions. Carries all upstream v0.10.6 additions: the inline Get-tab fetch
 * error state, the offline fetch skip, and the #144 attach-verify /
 * attribution suite.
 *
 * Unit tests for [SubtitleManager] — the in-player subtitle download / search /
 * stream-management state machine. After state ownership moved into the manager
 * the test surface is the manager's [SubtitleState] flow — no
 * [VideoPlayerUiState], no ViewModel. Tests verify state transitions and
 * interaction with [PlaybackRepository] / [DetailFeed], an
 * [UnconfinedTestDispatcher] scope so the collaborator's `scope.launch` blocks
 * run to completion synchronously, and mockk for the repositories. The
 * media-detail refresh coupling is captured via an instrumentation flag on the
 * `onMediaDetailRefreshed` callback.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SubtitleManagerTest {

    /** Records [PlayerVideoMessageBus] emissions — the test's feedback probe. */
    private class RecordingMessageBus : PlayerVideoMessageBus {
        val errors = mutableListOf<String>()
        val infos = mutableListOf<String>()

        override fun info(message: String) {
            infos += message
        }

        override fun error(message: String) {
            errors += message
        }

        override fun info(message: PlayerVideoMessage) {
            infos += message.toString()
        }
        override fun error(message: PlayerVideoMessage) {
            errors += message.toString()
        }
    }

    private val contentGateway = object : SubtitleContentGateway {
        override fun queryFileSizeBytes(uri: String): Long = 0L
        override fun readBytes(uri: String): ByteArray = ByteArray(0)
    }

    private lateinit var playbackRepository: PlaybackRepository
    private lateinit var detailFeed: DetailFeed
    private lateinit var subtitleProviderRepository: SubtitleProviderRepository
    private lateinit var userMessageBus: RecordingMessageBus
    private lateinit var addedSubtitles: MutableList<SubtitleSource>
    private var refreshedDetails: MutableList<MediaDetail> = mutableListOf()
    /** The new-subtitle stream index handed to the VM with each refreshed detail. */
    private var refreshedIndexes: MutableList<Int?> = mutableListOf()
    private var currentDetail: MediaDetail? = null
    private lateinit var manager: SubtitleManager
    private var mediaStreams: List<MediaStream> = emptyList()

    // An unconfined scope makes manager's scope.launch blocks run to completion
    // synchronously, keeping assertions deterministic.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Before
    fun setUp() {
        playbackRepository = mockk(relaxed = true)
        detailFeed = mockk(relaxed = true)
        subtitleProviderRepository = mockk(relaxed = true)
        userMessageBus = RecordingMessageBus()
        addedSubtitles = mutableListOf()
        refreshedDetails.clear()
        refreshedIndexes.clear()
        currentDetail = null
        mediaStreams = emptyList()

        // Default detail stub: the offline snapshot seed reads this on every
        // downloadSubtitle call, so an unstubbed relaxed mock would leak a
        // failing coroutine into the next test. Individual tests override.
        coEvery { detailFeed.getMediaDetail(any(), any()) } returns
            Result.failure(RuntimeException("no detail seeded"))

        manager = SubtitleManager(
            contentGateway = contentGateway,
            playbackRepository = playbackRepository,
            detailFeed = detailFeed,
            subtitleProviderRepository = subtitleProviderRepository,
            streamingSubtitleStore = noOpStreamingSubtitleStore(),
            userMessageBus = userMessageBus,
            scope = scope,
            addExternalSubtitle = { addedSubtitles += it },
            getMediaStreams = { mediaStreams },
            getCurrentItemId = { "item-1" },
            onMediaDetailRefreshed = { refresh ->
                refreshedDetails += refresh.detail
                refreshedIndexes += refresh.newSubtitleStreamIndex
            },
            getCurrentMediaDetail = { currentDetail },
        )
    }

    @Test
    fun loadRemoteSubtitles_populatesListAndClearsLoadingFlag() {
        val subs = listOf(RemoteSubtitleInfo(id = "s1", name = "English"))
        coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.success(subs)

        manager.loadRemoteSubtitles()

        assertTrue(manager.state.value.isLoadingRemoteSubtitles.not())
        assertEquals(subs, manager.state.value.remoteSubtitles)
    }

    @Test
    fun loadRemoteSubtitles_failureYieldsEmptyListAndInlineError() {
        coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.failure(RuntimeException("boom"))

        manager.loadRemoteSubtitles()

        assertTrue(manager.state.value.remoteSubtitles.isEmpty())
        assertFalse(manager.state.value.isLoadingRemoteSubtitles)
        assertEquals("boom", manager.state.value.remoteSubtitlesError)
        assertTrue("inline error, never a global toast", userMessageBus.errors.isEmpty())
    }

    @Test
    fun loadRemoteSubtitles_successClearsPriorError() {
        coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.failure(RuntimeException("boom"))
        manager.loadRemoteSubtitles()
        assertEquals("boom", manager.state.value.remoteSubtitlesError)

        val subs = listOf(RemoteSubtitleInfo(id = "s1", name = "English"))
        coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.success(subs)
        manager.loadRemoteSubtitles()

        assertEquals(subs, manager.state.value.remoteSubtitles)
        assertNull(manager.state.value.remoteSubtitlesError)
    }

    @Test
    fun loadRemoteSubtitles_noCurrentItem_isNoOp() {
        manager = managerWithItemId(null)
        coEvery { playbackRepository.getRemoteSubtitles(any()) } returns Result.success(listOf(RemoteSubtitleInfo(id = "x")))

        manager.loadRemoteSubtitles()

        coVerify(exactly = 0) { playbackRepository.getRemoteSubtitles(any()) }
    }

    @Test
    fun loadRemoteSubtitles_offline_skipsFetchAndToastsNothing() {
        // Offline the server read can never succeed — and its retry chain's
        // late failure used to surface as a global "Could not load subtitle
        // list" toast long after the hub (or even the player) was closed. The
        // fetch must be skipped silently: empty list, no loading flag, no repo
        // call, no toast.
        var offline = true
        manager = managerWithItemId("item-1", isOffline = { offline })
        coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.success(
            listOf(RemoteSubtitleInfo(id = "s1")),
        )

        manager.loadRemoteSubtitles()

        coVerify(exactly = 0) { playbackRepository.getRemoteSubtitles(any()) }
        assertTrue(manager.state.value.remoteSubtitles.isEmpty())
        assertFalse(manager.state.value.isLoadingRemoteSubtitles)
        assertTrue(userMessageBus.errors.isEmpty())
    }

    @Test
    fun loadRemoteSubtitles_offlineSkipClearsStaleError() {
        // A failed online attempt leaves the inline error; the next offline
        // skip must clear it, or the Get tab would show a stale failure for a
        // fetch that was never made.
        coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.failure(RuntimeException("boom"))
        manager.loadRemoteSubtitles()
        assertEquals("boom", manager.state.value.remoteSubtitlesError)

        manager = managerWithItemId("item-1", isOffline = { true })
        manager.loadRemoteSubtitles()

        assertNull(manager.state.value.remoteSubtitlesError)
        assertTrue(manager.state.value.remoteSubtitles.isEmpty())
        assertFalse(manager.state.value.isLoadingRemoteSubtitles)
    }

    @Test
    fun loadRemoteSubtitles_backOnlineAfterOfflineFetchesNormally() {
        // The offline skip must not be sticky: leaving offline mode restores
        // the normal fetch on the next hub open.
        var offline = true
        manager = managerWithItemId("item-1", isOffline = { offline })
        val subs = listOf(RemoteSubtitleInfo(id = "s1", name = "English"))
        coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.success(subs)

        manager.loadRemoteSubtitles()
        assertTrue(manager.state.value.remoteSubtitles.isEmpty())

        offline = false
        manager.loadRemoteSubtitles()

        assertEquals(subs, manager.state.value.remoteSubtitles)
        assertFalse(manager.state.value.isLoadingRemoteSubtitles)
    }

    @Test
    fun searchRemoteSubtitles_successPopulatesResults() {
        val subs = listOf(RemoteSubtitleInfo(id = "os1", name = "OpenSub en"))
        coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.success(subs)

        manager.searchRemoteSubtitles("eng")

        // Sealed adaptation: the former searchedSubtitles + hasSearchedSubtitles
        // / isSearchingSubtitles / subtitleSearchError assertions collapse into
        // the one Done phase (results populated, not searching, no error).
        assertEquals(RemoteSubtitleSearchState.Done(subs), manager.state.value.remoteSubtitleSearch)
    }

    @Test
    fun searchRemoteSubtitles_failureSurfacesErrorDistinctFromEmpty() {
        coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.failure(RuntimeException("rate limited"))

        manager.searchRemoteSubtitles("eng")

        // A failure must surface the error payload (so the UI invites retry) and
        // must NOT claim a search completed with an empty result. Sealed
        // adaptation: the former subtitleSearchError + hasSearchedSubtitles /
        // isSearchingSubtitles / searchedSubtitles assertions collapse into the
        // one Failed phase — structurally distinct from Done(emptyList()).
        assertEquals(RemoteSubtitleSearchState.Failed("rate limited"), manager.state.value.remoteSubtitleSearch)
    }

    @Test
    fun searchAllProviders_usesInMemoryDetailAndDoesNotHitNetwork() {
        // The VM already holds the detail from playback start; search must reuse
        // it rather than re-fetching, so a transient server outage mid-search
        // never reaches getMediaDetail.
        currentDetail = mediaDetail("item-1")
        coEvery { detailFeed.getMediaDetail(any(), any()) } returns Result.failure(RuntimeException("offline"))
        coEvery {
            subtitleProviderRepository.searchAllStreaming(any(), "item-1", "eng", any())
        } returns MergedSubtitleSearch(results = emptyList(), errors = emptyMap())

        manager.searchAllProviders("eng")

        // Network detail fetch never happens when the in-memory snapshot exists.
        coVerify(exactly = 0) { detailFeed.getMediaDetail(any(), any()) }
        // Sealed adaptation: settled-with-empty-results is the Results phase
        // (the former hasSearchedSubtitles + !isSearchingSubtitles pair).
        assertEquals(
            ProviderSubtitleSearchState.Results(emptyList(), emptyMap()),
            manager.state.value.providerSubtitleSearch,
        )
    }

    @Test
    fun searchAllProviders_serverDownStillRunsExternalProvidersAndSurfacesNoItemDetailsError() {
        // No in-memory snapshot (e.g. playback started without one) AND the
        // detail fetch fails. The previous code bailed out with a single
        // "Could not load item details" chip and never queried Wyzie /
        // OpenSubtitles. The fix still calls searchAllStreaming so external
        // providers run; the Jellyfin failure surfaces only as an empty merge,
        // never as a hard abort.
        currentDetail = null
        coEvery { detailFeed.getMediaDetail("item-1", any()) } returns Result.failure(RuntimeException("offline"))
        val wyzieResult = SubtitleSearchResult(
            provider = SubtitleProviderKind.WYZIE,
            id = "w1",
            language = "eng",
            displayName = "Wyzie EN",
        )
        coEvery {
            subtitleProviderRepository.searchAllStreaming(any(), "item-1", "eng", any())
        } returns MergedSubtitleSearch(results = listOf(wyzieResult), errors = emptyMap())

        manager.searchAllProviders("eng")

        // Sealed adaptation: the former providerSearchResults /
        // providerSearchErrors + hasSearchedSubtitles / isSearchingSubtitles
        // assertions collapse into the one Results phase.
        assertEquals(
            ProviderSubtitleSearchState.Results(listOf(wyzieResult), emptyMap()),
            manager.state.value.providerSubtitleSearch,
        )
        // No fatal "Could not load item details" — external results came through.
    }

    @Test
    fun searchAllProviders_streamsPartialResultsToStateMidFlight() {
        // The streaming contract: searchAllStreaming invokes its callback with
        // each provider's results as it resolves. SubtitleManager must push those
        // partials into providerSearchResults immediately — a slow provider can
        // no longer gate a fast one. Here the callback fires once with an
        // OpenSubtitles-only snapshot, then the final return adds Wyzie.
        currentDetail = mediaDetail("item-1")
        val osResult = SubtitleSearchResult(
            provider = SubtitleProviderKind.OPENSUBTITLES,
            id = "os1",
            language = "eng",
            displayName = "OS EN",
        )
        val wyzieResult = SubtitleSearchResult(
            provider = SubtitleProviderKind.WYZIE,
            id = "w1",
            language = "eng",
            displayName = "Wyzie EN",
        )
        coEvery { detailFeed.getMediaDetail(any(), any()) } returns Result.failure(RuntimeException("offline"))
        coEvery {
            subtitleProviderRepository.searchAllStreaming(any(), "item-1", "eng", any())
        } coAnswers {
            @Suppress("UNCHECKED_CAST")
            val callback = args[3] as (MergedSubtitleSearch) -> Unit
            // First provider resolves: emit OpenSubtitles-only partial.
            callback(MergedSubtitleSearch(results = listOf(osResult), errors = emptyMap()))
            // Then the final snapshot includes both.
            MergedSubtitleSearch(results = listOf(osResult, wyzieResult), errors = emptyMap())
        }

        manager.searchAllProviders("eng")

        // Final state reflects the merged snapshot. Sealed adaptation: the
        // former providerSearchResults.size + hasSearchedSubtitles /
        // isSearchingSubtitles assertions collapse into the one Results phase.
        assertEquals(
            ProviderSubtitleSearchState.Results(listOf(osResult, wyzieResult), emptyMap()),
            manager.state.value.providerSubtitleSearch,
        )
    }

    // ─── Two search machines, one Search tab (sealed-state pins) ───────────────
    // The legacy Jellyfin search and the multi-provider search used to write
    // ONE shared isSearchingSubtitles / hasSearchedSubtitles pair, so each
    // machine's start/completion rewrote the other's flags mid-flight. Each
    // machine now owns a sealed phase ([RemoteSubtitleSearchState] /
    // [ProviderSubtitleSearchState]); the sheet renders their fold (the
    // `searchTab*` helpers). The pins below drive the reported interleavings
    // through both machines and assert the folded surface the sheet sees.

    /**
     * Stubs the provider search as PARKED mid-flight: the [partial] lands on
     * the Searching arm, then the merge suspends until the returned gate is
     * completed with the final snapshot (the Unconfined scope resumes inline,
     * so completing the gate settles the machine deterministically).
     */
    private fun parkedProviderSearch(
        partial: MergedSubtitleSearch,
    ): CompletableDeferred<MergedSubtitleSearch> {
        val gate = CompletableDeferred<MergedSubtitleSearch>()
        coEvery {
            subtitleProviderRepository.searchAllStreaming(any(), "item-1", "eng", any())
        } coAnswers {
            @Suppress("UNCHECKED_CAST")
            val callback = args[3] as (MergedSubtitleSearch) -> Unit
            // The first provider resolves: its partial lands on the Searching
            // arm while the machine keeps running.
            callback(partial)
            gate.await()
        }
        return gate
    }

    @Test
    fun searchMachines_legacyCompletedFirst_providerStreamingKeepsSpinnerUpUntilProviderSettles() {
        // Pin (a), ordering 1 of the reported spinner-drop bug: the legacy
        // machine completes FIRST, then the provider machine starts and
        // streams partials. The folded spinner must ride the PROVIDER machine
        // until it settles — the legacy machine's settled Done phase must not
        // read as "everything finished".
        currentDetail = mediaDetail("item-1")
        val providerResult = SubtitleSearchResult(
            provider = SubtitleProviderKind.WYZIE,
            id = "w1",
            language = "eng",
            displayName = "Wyzie EN",
        )
        val legacyResults = listOf(RemoteSubtitleInfo(id = "os1", name = "OpenSub en"))
        coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.success(legacyResults)
        val providerGate = parkedProviderSearch(MergedSubtitleSearch(listOf(providerResult), emptyMap()))

        manager.searchRemoteSubtitles("eng")
        assertEquals(RemoteSubtitleSearchState.Done(legacyResults), manager.state.value.remoteSubtitleSearch)
        manager.searchAllProviders("eng")

        // The provider machine is still streaming: the spinner is up — driven
        // by it alone — and its partial renders.
        assertEquals(
            ProviderSubtitleSearchState.Searching(partialResults = listOf(providerResult)),
            manager.state.value.providerSubtitleSearch,
        )
        assertTrue(manager.state.value.searchTabIsSearching)

        providerGate.complete(MergedSubtitleSearch(listOf(providerResult), emptyMap()))
        // Only the provider machine settling drops the spinner.
        assertEquals(
            ProviderSubtitleSearchState.Results(listOf(providerResult), emptyMap()),
            manager.state.value.providerSubtitleSearch,
        )
        assertFalse(manager.state.value.searchTabIsSearching)
        assertTrue(manager.state.value.searchTabHasSearched)
    }

    @Test
    fun searchMachines_legacyCompletesDuringProviderStreaming_spinnerDoesNotDrop() {
        // Pin (a), ordering 2 — THE reported bug: both machines shared one
        // isSearchingSubtitles flag, so the legacy machine's completion cleared
        // it while the provider machine was still streaming (the sheet's
        // spinner dropped mid-load). With per-machine states the fold keeps the
        // spinner up until the provider machine settles.
        currentDetail = mediaDetail("item-1")
        val providerResult = SubtitleSearchResult(
            provider = SubtitleProviderKind.WYZIE,
            id = "w1",
            language = "eng",
            displayName = "Wyzie EN",
        )
        val legacyResults = listOf(RemoteSubtitleInfo(id = "os1", name = "OpenSub en"))
        coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.success(legacyResults)
        val providerGate = parkedProviderSearch(MergedSubtitleSearch(listOf(providerResult), emptyMap()))

        // The provider search starts, lands its first partial, parks mid-flight.
        manager.searchAllProviders("eng")
        assertTrue(manager.state.value.searchTabIsSearching)

        // The legacy machine completes UNDER the still-streaming provider flow.
        manager.searchRemoteSubtitles("eng")
        assertEquals(RemoteSubtitleSearchState.Done(legacyResults), manager.state.value.remoteSubtitleSearch)

        // The spinner is STILL up — the old shared pair was cleared by the
        // legacy completion exactly here — and the partial still renders.
        assertTrue(manager.state.value.searchTabIsSearching)

        providerGate.complete(MergedSubtitleSearch(listOf(providerResult), emptyMap()))
        // Only the provider machine settling drops the spinner.
        assertFalse(manager.state.value.searchTabIsSearching)
        assertTrue(manager.state.value.searchTabHasSearched)
    }

    @Test
    fun searchMachines_legacyFailsDuringProviderStreaming_providerResultsAndErrorSurfaceUnchanged() {
        // Pin (b): a legacy search failing while the provider search is
        // running must keep the legacy error surface unchanged (the tab's
        // "search failed" retry block, fed by the folded searchError) AND keep
        // showing the streaming provider results. The old shared pair let the
        // legacy failure's flag writes flip the tab's settled branches under
        // the streaming flow.
        currentDetail = mediaDetail("item-1")
        val providerResult = SubtitleSearchResult(
            provider = SubtitleProviderKind.WYZIE,
            id = "w1",
            language = "eng",
            displayName = "Wyzie EN",
        )
        coEvery {
            playbackRepository.searchRemoteSubtitles("item-1", "eng")
        } returns Result.failure(RuntimeException("rate limited"))
        val providerGate = parkedProviderSearch(MergedSubtitleSearch(listOf(providerResult), emptyMap()))

        manager.searchAllProviders("eng")
        manager.searchRemoteSubtitles("eng")

        // The legacy machine failed: its error surface is the Failed payload,
        // its results are empty (a failure is not a settled empty result).
        assertEquals(RemoteSubtitleSearchState.Failed("rate limited"), manager.state.value.remoteSubtitleSearch)
        assertEquals("rate limited", manager.state.value.searchTabLegacyError)
        assertTrue(manager.state.value.searchTabLegacyResults.isEmpty())
        // …while the provider machine keeps streaming untouched.
        assertEquals(listOf(providerResult), manager.state.value.searchTabProviderResults)
        assertTrue(manager.state.value.searchTabIsSearching)

        providerGate.complete(MergedSubtitleSearch(listOf(providerResult), emptyMap()))
        // The provider machine settles unaffected by the legacy failure.
        assertEquals(
            ProviderSubtitleSearchState.Results(listOf(providerResult), emptyMap()),
            manager.state.value.providerSubtitleSearch,
        )
        assertEquals("rate limited", manager.state.value.searchTabLegacyError)
    }

    @Test
    fun searchMachines_staleCompletionCannotClobberTheOtherMachine_regressionRow() {
        // Pin (c): each machine's completion used to write the SHARED
        // isSearching/hasSearched pair, so a settling machine clobbered its
        // sibling's in-flight state. With one sealed phase per machine that
        // clobber is structurally impossible — this pins the reported
        // interleaving as the regression row: the legacy machine completes
        // mid-provider-streaming and the provider machine's phase is
        // byte-identical before and after.
        currentDetail = mediaDetail("item-1")
        val providerResult = SubtitleSearchResult(
            provider = SubtitleProviderKind.WYZIE,
            id = "w1",
            language = "eng",
            displayName = "Wyzie EN",
        )
        val legacyResults = listOf(RemoteSubtitleInfo(id = "os1", name = "OpenSub en"))
        coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.success(legacyResults)
        val providerGate = parkedProviderSearch(MergedSubtitleSearch(listOf(providerResult), emptyMap()))

        manager.searchAllProviders("eng")
        val providerPhaseBeforeLegacyCompletes = manager.state.value.providerSubtitleSearch

        manager.searchRemoteSubtitles("eng")

        assertEquals(providerPhaseBeforeLegacyCompletes, manager.state.value.providerSubtitleSearch)
        assertEquals(RemoteSubtitleSearchState.Done(legacyResults), manager.state.value.remoteSubtitleSearch)

        providerGate.complete(MergedSubtitleSearch(listOf(providerResult), emptyMap()))
        assertEquals(
            ProviderSubtitleSearchState.Results(listOf(providerResult), emptyMap()),
            manager.state.value.providerSubtitleSearch,
        )
    }

    @Test
    fun loadSubtitleCultures_isIdempotentWhenAlreadyPopulated() {
        coEvery { playbackRepository.getSubtitleCultures("item-1") } returns Result.success(listOf(CultureInfo(name = "deu")))
        manager.loadSubtitleCultures()
        assertEquals(listOf(CultureInfo(name = "deu")), manager.state.value.subtitleCultures)

        // A second, different result must NOT re-fetch or replace the populated
        // cultures (idempotent guard).
        coEvery { playbackRepository.getSubtitleCultures("item-1") } returns Result.success(listOf(CultureInfo(name = "eng")))
        manager.loadSubtitleCultures()

        coVerify(exactly = 1) { playbackRepository.getSubtitleCultures(any()) }
        assertEquals(listOf(CultureInfo(name = "deu")), manager.state.value.subtitleCultures)
    }

    @Test
    fun loadSubtitleCultures_populatesOnFirstCall() {
        coEvery { playbackRepository.getSubtitleCultures("item-1") } returns Result.success(listOf(CultureInfo(name = "deu", displayName = "German")))

        manager.loadSubtitleCultures()

        assertEquals(listOf(CultureInfo(name = "deu", displayName = "German")), manager.state.value.subtitleCultures)
    }

    @Test
    fun resetSubtitleManagerState_clearsTheWholeSlice() {
        coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.failure(RuntimeException("err"))
        manager.searchRemoteSubtitles("eng")
        // Sealed adaptation: the former subtitleSearchError assertion — a
        // failed search is the Failed phase, not a settled empty result.
        assertEquals(RemoteSubtitleSearchState.Failed("err"), manager.state.value.remoteSubtitleSearch)

        manager.resetSubtitleManagerState()

        // Sealed adaptation: the former searchedSubtitles / hasSearchedSubtitles
        // / isSearchingSubtitles / subtitleSearchError assertions collapse into
        // the one Idle phase.
        assertEquals(RemoteSubtitleSearchState.Idle, manager.state.value.remoteSubtitleSearch)
        assertTrue(manager.state.value.subtitleCultures.isEmpty())
    }

    @Test
    fun downloadSubtitle_successMarksDownloadedAndRefreshesMediaDetail() =
        runTest(UnconfinedTestDispatcher()) {
            // The downloaded subtitle surfaces as a new SUBTITLE stream on the
            // first cache-busted poll. The FIRST detail read is the offline
            // snapshot seed (pre-download state, no subtitle yet); the poll
            // reads then return the post-download detail.
            val detail = mediaDetailWithSubtitle("item-1", streamIndex = 2, language = "eng")
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            detailFeed.stubDetailReads("item-1", mediaDetail("item-1"), detail)

            val m = managerInScope(this)
            m.downloadSubtitle(
                RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"),
            )

            coVerify(exactly = 1) { playbackRepository.downloadSubtitle("item-1", "s1") }
            // The poll must bypass the stale detail cache on every fetch (the
            // force-read freshness seam).
            io.mockk.coVerify(atLeast = 1) { detailFeed.getMediaDetail("item-1", force = true) }
            assertEquals(listOf(detail), refreshedDetails)
            // The new stream's index rides along so the VM can select it.
            assertEquals(listOf<Int?>(2), refreshedIndexes)
            // The "Use" hints land in state: side-loaded track id + server index.
            assertEquals("external:2", m.state.value.readySubtitles["s1"]?.trackId)
            assertEquals(2, m.state.value.readySubtitles["s1"]?.serverStreamIndex)
            // Success is surfaced to the user.
            assertTrue(userMessageBus.infos.isNotEmpty())
        }

    @Test
    fun downloadSubtitle_lateSurfacing_completesSuccessPathAfterDelayed() =
        runTest(UnconfinedTestDispatcher()) {
            // The server is slow: the fast poll budget exhausts (row flips
            // DELAYED) but the stream surfaces during the slower follow-up
            // phase. The full success path must still run — refresh + hints +
            // DOWNLOADED — so the user never has to leave playback to see the
            // subtitle (the old behaviour stopped at DELAYED).
            val fresh = mediaDetailWithSubtitle("item-1", streamIndex = 2, language = "eng")
            var calls = 0
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            coEvery { detailFeed.getMediaDetail("item-1", any()) } coAnswers {
                calls++
                if (calls <= 8) Result.success(mediaDetail("item-1")) else Result.success(fresh)
            }

            val m = managerInScope(this)
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            advanceUntilIdle()

            assertEquals(
                SubtitleDownloadState.DOWNLOADED,
                m.state.value.downloadingSubtitles["s1"]?.state,
            )
            assertEquals(listOf(fresh), refreshedDetails)
            assertEquals(2, m.state.value.readySubtitles["s1"]?.serverStreamIndex)
            assertTrue(userMessageBus.infos.isNotEmpty())
        }

    @Test
    fun downloadSubtitle_slowPhaseFinalPollIsSpaced_pinsTheBoundedPollSchedule() =
        runTest(UnconfinedTestDispatcher()) {
            // Pins the declared slow-phase delta (SubtitleManager.pollUntilAppeared
            // now riding FetchGovernor.boundedPoll): the former hand loop's
            // `attempt < attempts - 1` guard skipped the pre-poll sleep on the
            // final slow attempt, so the last two polls fired back-to-back
            // (…35s, 35s) despite the phase's "delayMs apart" KDoc contract —
            // the quirk was a defect against that intent, not a pinned timing.
            // boundedPoll spaces every slow poll (DELAYED+5s, +10s, …, +40s):
            // the final poll lands one interval later, and a stream surfacing
            // in that extra window still completes the full success path.
            // Fast phase unchanged: immediate poll, then every 1.5s.
            //
            // Read sequence: 1 pre-download seed + 6 fast polls + 8 slow polls;
            // the fresh detail surfaces ONLY on the very last read (the final
            // slow poll).
            val fresh = mediaDetailWithSubtitle("item-1", streamIndex = 2, language = "eng")
            val pollTimes = mutableListOf<Long>()
            var calls = 0
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            coEvery { detailFeed.getMediaDetail("item-1", any()) } coAnswers {
                calls++
                pollTimes += testScheduler.currentTime
                if (calls <= 14) Result.success(mediaDetail("item-1")) else Result.success(fresh)
            }

            val m = managerInScope(this)
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            advanceUntilIdle()

            // t=0 seed; fast polls 0/1.5/3/4.5/6/7.5s; slow polls every 5s from
            // 12.5s through 47.5s — the final poll is spaced, never back-to-back.
            assertEquals(
                listOf(
                    0L, 0L, 1_500L, 3_000L, 4_500L, 6_000L, 7_500L,
                    12_500L, 17_500L, 22_500L, 27_500L, 32_500L, 37_500L, 42_500L, 47_500L,
                ),
                pollTimes,
            )
            assertEquals(
                SubtitleDownloadState.DOWNLOADED,
                m.state.value.downloadingSubtitles["s1"]?.state,
            )
            assertEquals(listOf(fresh), refreshedDetails)
        }

    @Test
    fun downloadSubtitle_neverAppears_marksDelayedNotFailed() =
        runTest(UnconfinedTestDispatcher()) {
            // The stream never surfaces (server still queued) → soft DELAYED.
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            coEvery { detailFeed.getMediaDetail("item-1", any()) } returns Result.success(mediaDetail("item-1"))

            val m = managerInScope(this)
            m.downloadSubtitle(
                RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"),
            )
            // Advance the virtual clock past the poll loop's inter-attempt delays
            // so it exhausts its budget and lands on DELAYED.
            advanceUntilIdle()

            assertEquals(
                SubtitleDownloadState.DELAYED,
                m.state.value.downloadingSubtitles["s1"]?.state,
            )
            assertTrue(userMessageBus.infos.isNotEmpty())
        }

    @Test
    fun downloadSubtitle_apiFailure_marksFailedAndErrors() =
        runTest(UnconfinedTestDispatcher()) {
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.failure(RuntimeException("network"))

            val m = managerInScope(this)
            m.downloadSubtitle(
                RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"),
            )

            val status = m.state.value.downloadingSubtitles["s1"]
            assertEquals(SubtitleDownloadState.FAILED, status?.state)
            assertEquals("network", status?.errorMessage)
            assertTrue(userMessageBus.errors.isNotEmpty())
        }

    @Test
    fun downloadSubtitle_doesNotMatchPreExistingSameLanguageStream() =
        runTest(UnconfinedTestDispatcher()) {
            // An eng subtitle already exists at index 2 before the download. The
            // post-download detail still only carries that same index-2 stream —
            // no genuinely new stream — so this must NOT short-circuit success;
            // it falls through to DELAYED (guard against a false positive).
            mediaStreams = listOf(
                MediaStream(index = 2, type = StreamType.SUBTITLE, language = "eng"),
            )
            val detail = mediaDetailWithSubtitle("item-1", streamIndex = 2, language = "eng")
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            coEvery { detailFeed.getMediaDetail("item-1", any()) } returns Result.success(detail)

            val m = managerInScope(this)
            m.downloadSubtitle(
                RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"),
            )
            // The detail carries only the pre-existing index-2 stream, so the
            // false-positive guard keeps it from matching → poll must exhaust its
            // budget and land on DELAYED.
            advanceUntilIdle()

            assertEquals(
                SubtitleDownloadState.DELAYED,
                m.state.value.downloadingSubtitles["s1"]?.state,
            )
            // No detail should have been applied since nothing genuinely appeared.
            assertTrue(refreshedDetails.isEmpty())
        }

    @Test
    fun downloadSubtitle_offlineSeedsPreDownloadSnapshot_attributesNewStreamNotSidecar() =
        runTest(UnconfinedTestDispatcher()) {
            // #144 offline scenario: the session plays a download, so the live
            // UI-state stream list is empty. The server already carries a
            // same-language sidecar at index 7; the download lands at index 3
            // (server re-indexed after a deletion — the new sub is NOT the
            // highest index). Without the pre-download seed the poll's plain
            // language match would attribute the SIDECAR (highest index wins);
            // with it, only the genuinely new index qualifies.
            mediaStreams = emptyList()
            val preDownload = mediaDetailWithSubtitles(
                "item-1",
                listOf(stream(index = 7, language = "eng")),
            )
            val postDownload = mediaDetailWithSubtitles(
                "item-1",
                listOf(stream(index = 7, language = "eng"), stream(index = 3, language = "eng")),
            )
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            detailFeed.stubDetailReads("item-1", preDownload, postDownload)

            val m = managerInScope(this)
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            advanceUntilIdle()

            assertEquals(
                SubtitleDownloadState.DOWNLOADED,
                m.state.value.downloadingSubtitles["s1"]?.state,
            )
            assertEquals(3, m.state.value.readySubtitles["s1"]?.serverStreamIndex)
            assertEquals("external:3", m.state.value.readySubtitles["s1"]?.trackId)
            assertEquals(listOf<Int?>(3), refreshedIndexes)
        }

    @Test
    fun downloadSubtitle_attachNeverLands_marksFailedInsteadOfDeadUse() =
        runTest(UnconfinedTestDispatcher()) {
            // #144: the stream surfaces on the server and the side-load is
            // fired, but the engine silently drops it (unmappable codec, failed
            // fetch). The row must NOT flip to a "Use"-able DOWNLOADED — it
            // reports FAILED so the dead button can never strand the user.
            mediaStreams = emptyList()
            val postDownload = mediaDetailWithSubtitle("item-1", streamIndex = 2, language = "eng")
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            detailFeed.stubDetailReads("item-1", mediaDetail("item-1"), postDownload)

            val m = managerInScope(this, isSubtitleTrackAttached = { false })
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            // Burn the bounded attachment wait (virtual time).
            advanceUntilIdle()

            val status = m.state.value.downloadingSubtitles["s1"]
            assertEquals(SubtitleDownloadState.FAILED, status?.state)
            assertTrue(!status?.errorMessage.isNullOrBlank())
            // The attach was still attempted and the hint recorded — a late
            // landing track (or a reload) can still resolve "Use".
            assertEquals(listOf<Int?>(2), refreshedIndexes)
            assertEquals(2, m.state.value.readySubtitles["s1"]?.serverStreamIndex)
            assertTrue(userMessageBus.errors.isNotEmpty())
        }

    @Test
    fun downloadSubtitle_attachLandsLate_marksDownloaded() =
        runTest(UnconfinedTestDispatcher()) {
            // The side-load → track-list republish round-trip is async: the
            // first attachment polls miss, a later one hits. DOWNLOADED must
            // wait for that landing, not fire on the server-side save.
            mediaStreams = emptyList()
            val postDownload = mediaDetailWithSubtitle("item-1", streamIndex = 2, language = "eng")
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            detailFeed.stubDetailReads("item-1", mediaDetail("item-1"), postDownload)
            var attachPolls = 0
            val m = managerInScope(this) {
                attachPolls++
                attachPolls > 3
            }
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            advanceUntilIdle()

            assertEquals(
                SubtitleDownloadState.DOWNLOADED,
                m.state.value.downloadingSubtitles["s1"]?.state,
            )
            assertTrue(userMessageBus.infos.isNotEmpty())
        }

    @Test
    fun downloadSubtitle_retryOfDownloadedId_matchesRecordedStreamIndex() =
        runTest(UnconfinedTestDispatcher()) {
            // Retrying an id downloaded earlier in this session: the stream is
            // already on the server, so the snapshot contains its index and the
            // "genuinely new index" rule can never fire. The recorded hint's
            // index stays attributable — the retry re-completes instead of
            // hanging in DELAYED forever.
            mediaStreams = emptyList()
            val detailWithSub = mediaDetailWithSubtitle("item-1", streamIndex = 2, language = "eng")
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            detailFeed.stubDetailReads("item-1", mediaDetail("item-1"), detailWithSub)

            val m = managerInScope(this)
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            advanceUntilIdle()
            assertEquals(SubtitleDownloadState.DOWNLOADED, m.state.value.downloadingSubtitles["s1"]?.state)

            // Retry: the seed now returns the detail that already carries the
            // stream (every read returns it), snapshot = {2}, prior hint = 2.
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            advanceUntilIdle()

            assertEquals(
                SubtitleDownloadState.DOWNLOADED,
                m.state.value.downloadingSubtitles["s1"]?.state,
            )
            assertEquals(2, m.state.value.readySubtitles["s1"]?.serverStreamIndex)
        }

    @Test
    fun downloadSubtitle_marksStatusForId() =
        runTest(UnconfinedTestDispatcher()) {
            // The stream never appears, so the final state is DELAYED — but the
            // point is that a status entry exists for the id (DOWNLOADING was set
            // synchronously on entry, then transitioned through the poll).
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.success(Unit)
            coEvery { detailFeed.getMediaDetail("item-1", any()) } returns Result.success(mediaDetail("item-1"))

            val m = managerInScope(this)
            m.downloadSubtitle(
                RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"),
            )

            assertTrue(m.state.value.downloadingSubtitles.containsKey("s1"))
        }

    @Test
    fun resetSubtitleManagerState_clearsDownloads() =
        runTest(UnconfinedTestDispatcher()) {
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.failure(RuntimeException("network"))
            val m = managerInScope(this)
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            assertTrue(m.state.value.downloadingSubtitles.isNotEmpty())

            m.resetSubtitleManagerState()

            assertTrue(m.state.value.downloadingSubtitles.isEmpty())
        }

    // ─── Hub-open cascade (openSubtitleHub) ────────────────────────────────────
    // The single command behind the sheet's open: (resetFirst → reset) then
    // the three loads in the screen's historical order. The router's
    // LaunchedEffect is the sheet's only production trigger, so the three
    // loads run exactly once per open (no per-click cascade to double-fetch
    // the server-default list).

    @Test
    fun openSubtitleHub_withReset_cancelsStaleWorkClearsSliceThenLoads() =
        runTest(UnconfinedTestDispatcher()) {
            // Stale in-flight/completed work from a previous hub session: a
            // failed search (inline error), a failed download (status entry),
            // populated cultures — plus a provider emission the reset must
            // clear before the cascade's provider load re-populates it.
            coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.failure(RuntimeException("err"))
            coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.failure(RuntimeException("network"))
            coEvery { playbackRepository.getSubtitleCultures("item-1") } returns Result.success(listOf(CultureInfo(name = "deu")))
            coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.success(
                listOf(RemoteSubtitleInfo(id = "s1", name = "English")),
            )
            every { subtitleProviderRepository.configuredProviders() } returns flowOf(
                setOf(SubtitleProviderKind.JELLYFIN)
            )
            val m = managerInScope(this)
            m.searchRemoteSubtitles("eng")
            m.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
            m.loadSubtitleCultures()
            m.loadConfiguredProviders()
            advanceUntilIdle()
            // Sealed adaptation: the former subtitleSearchError assertion.
            assertEquals(RemoteSubtitleSearchState.Failed("err"), m.state.value.remoteSubtitleSearch)
            assertTrue(m.state.value.downloadingSubtitles.isNotEmpty())

            m.openSubtitleHub(resetFirst = true)

            // The reset cleared the stale slice (cancelled jobs included — a
            // cancelled job cannot write its status back after the clear).
            // Sealed adaptation: the former subtitleSearchError /
            // hasSearchedSubtitles / searchedSubtitles assertions collapse into
            // the one Idle phase.
            assertEquals(RemoteSubtitleSearchState.Idle, m.state.value.remoteSubtitleSearch)
            assertTrue(m.state.value.downloadingSubtitles.isEmpty())
            // …and the cascade then ran the three loads in order: the
            // server-default list fetched, cultures RE-fetched (exactly
            // because the reset emptied them first), providers re-populated.
            assertEquals(listOf(RemoteSubtitleInfo(id = "s1", name = "English")), m.state.value.remoteSubtitles)
            assertEquals(listOf(CultureInfo(name = "deu")), m.state.value.subtitleCultures)
            coVerify(exactly = 2) { playbackRepository.getSubtitleCultures("item-1") }
            assertEquals(setOf(SubtitleProviderKind.JELLYFIN), m.state.value.configuredSubtitleProviders)
        }

    @Test
    fun openSubtitleHub_withoutReset_leavesSearchStateIntact() =
        runTest(UnconfinedTestDispatcher()) {
            // The Tracks-tab / router entries' no-reset contract: prior
            // search results survive the open while the three loads still run.
            val results = listOf(RemoteSubtitleInfo(id = "os1", name = "OpenSub en"))
            coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.success(results)
            coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.success(
                listOf(RemoteSubtitleInfo(id = "s1", name = "English")),
            )
            coEvery { playbackRepository.getSubtitleCultures("item-1") } returns Result.success(listOf(CultureInfo(name = "deu")))
            every { subtitleProviderRepository.configuredProviders() } returns flowOf(emptySet())
            val m = managerInScope(this)
            m.searchRemoteSubtitles("eng")
            advanceUntilIdle()
            // Sealed adaptation: settled search results are the Done phase.
            assertEquals(RemoteSubtitleSearchState.Done(results), m.state.value.remoteSubtitleSearch)

            m.openSubtitleHub(resetFirst = false)

            assertEquals(RemoteSubtitleSearchState.Done(results), m.state.value.remoteSubtitleSearch)
            assertEquals(listOf(RemoteSubtitleInfo(id = "s1", name = "English")), m.state.value.remoteSubtitles)
            assertEquals(listOf(CultureInfo(name = "deu")), m.state.value.subtitleCultures)
        }

    @Test
    fun openSubtitleHub_withoutReset_culturesLoadIsANoOpWhenPopulated() =
        runTest(UnconfinedTestDispatcher()) {
            // Reopening the hub on the same item: the populated-cultures
            // guard makes the cascade's cultures load a no-op — one fetch
            // across both opens.
            coEvery { playbackRepository.getSubtitleCultures("item-1") } returns Result.success(listOf(CultureInfo(name = "deu")))
            coEvery { playbackRepository.getRemoteSubtitles("item-1") } returns Result.success(emptyList())
            every { subtitleProviderRepository.configuredProviders() } returns flowOf(emptySet())
            val m = managerInScope(this)

            m.openSubtitleHub(resetFirst = false)
            m.openSubtitleHub(resetFirst = false)

            coVerify(exactly = 1) { playbackRepository.getSubtitleCultures("item-1") }
            assertEquals(listOf(CultureInfo(name = "deu")), m.state.value.subtitleCultures)
        }

    @Test
    fun openSubtitleHub_offline_skipsRemoteFetchSilently() {
        // The offline skip rides through the cascade unchanged: no server
        // read, empty Get tab, no error toast — while cultures and providers
        // still load (resetFirst = false keeps any prior slice too).
        manager = managerWithItemId("item-1", isOffline = { true })
        coEvery { playbackRepository.getRemoteSubtitles(any()) } returns Result.success(
            listOf(RemoteSubtitleInfo(id = "s1")),
        )
        coEvery { playbackRepository.getSubtitleCultures("item-1") } returns Result.success(listOf(CultureInfo(name = "deu")))
        every { subtitleProviderRepository.configuredProviders() } returns flowOf(emptySet())

        manager.openSubtitleHub(resetFirst = false)

        coVerify(exactly = 0) { playbackRepository.getRemoteSubtitles(any()) }
        assertTrue(manager.state.value.remoteSubtitles.isEmpty())
        assertFalse(manager.state.value.isLoadingRemoteSubtitles)
        assertNull(manager.state.value.remoteSubtitlesError)
        assertEquals(listOf(CultureInfo(name = "deu")), manager.state.value.subtitleCultures)
    }

    // ─── Item-switch semantics ─────────────────────────────────────────────────

    /**
     * The workflow state is per-item: resetForItem clears search/download state
     * (and cancels in-flight jobs) — the explicit form of the implicit reset the
     * former UiState rebuild performed (none of these fields were whitelisted).
     */
    @Test
    fun `resetForItem clears search and download status`() {
        coEvery { playbackRepository.searchRemoteSubtitles("item-1", "eng") } returns Result.failure(RuntimeException("err"))
        coEvery { playbackRepository.downloadSubtitle("item-1", "s1") } returns Result.failure(RuntimeException("network"))
        // A configured-provider emission must also be wiped by the reset.
        every { subtitleProviderRepository.configuredProviders() } returns flowOf(
            setOf(SubtitleProviderKind.JELLYFIN)
        )
        manager.searchRemoteSubtitles("eng")
        manager.downloadSubtitle(RemoteSubtitleInfo(id = "s1", threeLetterISOLanguageName = "eng"))
        manager.loadConfiguredProviders()
        assertTrue(manager.state.value.downloadingSubtitles.isNotEmpty())
        // Sealed adaptation: the former subtitleSearchError assertion.
        assertEquals(RemoteSubtitleSearchState.Failed("err"), manager.state.value.remoteSubtitleSearch)
        assertTrue(manager.state.value.configuredSubtitleProviders.isNotEmpty())

        manager.resetForItem()

        assertEquals(SubtitleState(), manager.state.value)
    }

    /** Prefs seed (the former SettingsProjector projection of the default search language). */
    @Test
    fun `seedDefaultSearchLanguage updates only when different`() {
        assertEquals("eng", manager.state.value.defaultSearchLanguage)

        val before = manager.state.value
        manager.seedDefaultSearchLanguage("eng")
        assertTrue(before === manager.state.value)

        manager.seedDefaultSearchLanguage("spa")
        assertEquals("spa", manager.state.value.defaultSearchLanguage)
    }

    // Note: addLocalSubtitle() is covered by [SubtitleManagerLocalSubtitleTest]
    // in this source set (the contentGateway seam needs no Android Uri).

    private fun managerWithItemId(
        id: String?,
        isOffline: () -> Boolean = { false },
    ): SubtitleManager = SubtitleManager(
        contentGateway = contentGateway,
        playbackRepository = playbackRepository,
        detailFeed = detailFeed,
        subtitleProviderRepository = subtitleProviderRepository,
        streamingSubtitleStore = noOpStreamingSubtitleStore(),
        userMessageBus = userMessageBus,
        scope = scope,
        addExternalSubtitle = { addedSubtitles += it },
        getMediaStreams = { mediaStreams },
        getCurrentItemId = { id },
        onMediaDetailRefreshed = { refresh ->
            refreshedDetails += refresh.detail
            refreshedIndexes += refresh.newSubtitleStreamIndex
        },
        getCurrentMediaDetail = { currentDetail },
        isOffline = isOffline,
    )

    /**
     * A [SubtitleManager] bound to [testScope] so the post-download poll's
     * [kotlinx.coroutines.delay] advances under the test scheduler's virtual
     * time. Shares the same mocked repos + state fixture as [manager].
     * [isSubtitleTrackAttached] models the VM-side track-picker resolution the
     * verify-then-mark flow observes.
     */
    private fun managerInScope(
        testScope: CoroutineScope,
        isSubtitleTrackAttached: (ReadySubtitleHint) -> Boolean = { true },
    ): SubtitleManager = SubtitleManager(
        contentGateway = contentGateway,
        playbackRepository = playbackRepository,
        detailFeed = detailFeed,
        subtitleProviderRepository = subtitleProviderRepository,
        streamingSubtitleStore = noOpStreamingSubtitleStore(),
        userMessageBus = userMessageBus,
        scope = testScope,
        addExternalSubtitle = { addedSubtitles += it },
        getMediaStreams = { mediaStreams },
        getCurrentItemId = { "item-1" },
        onMediaDetailRefreshed = { refresh ->
            refreshedDetails += refresh.detail
            refreshedIndexes += refresh.newSubtitleStreamIndex
        },
        getCurrentMediaDetail = { currentDetail },
        isSubtitleTrackAttached = isSubtitleTrackAttached,
    )

    private fun mediaDetail(id: String): MediaDetail = MediaDetail(
        item = MediaItem(id = id, name = "Movie", mediaType = MediaType.MOVIE),
        mediaSources = emptyList(),
        chapters = emptyList(),
    )

    /** A [MediaDetail] carrying a single subtitle stream (the downloaded one). */
    private fun mediaDetailWithSubtitle(id: String, streamIndex: Int, language: String): MediaDetail =
        mediaDetailWithSubtitles(id, listOf(stream(streamIndex, language)))

    /** A [MediaDetail] carrying several subtitle streams on one source. */
    private fun mediaDetailWithSubtitles(id: String, streams: List<MediaStream>): MediaDetail =
        mediaDetail(id).copy(
            mediaSources = listOf(
                MediaSource(
                    id = "$id-source",
                    name = "Source",
                    mediaStreams = streams,
                ),
            ),
        )

    private fun stream(index: Int, language: String): MediaStream =
        MediaStream(index = index, type = StreamType.SUBTITLE, language = language)
}

package com.raulshma.jellyplay.feature.player.audio

import com.raulshma.jellyplay.core.data.download.TrackDownloadActions
import com.raulshma.jellyplay.core.data.download.TrackDownloadStatusWindow
import com.raulshma.jellyplay.core.data.playback.AudioEffectsManager
import com.raulshma.jellyplay.core.data.playback.AudioPlayerEngine
import com.raulshma.jellyplay.core.data.playback.AudioQueueManager
import com.raulshma.jellyplay.core.data.playback.SleepCountdown
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.PlaylistRepository
import com.raulshma.jellyplay.core.datastore.audio.AudioSlice
import com.raulshma.jellyplay.core.datastore.audio.AudioStore
import com.raulshma.jellyplay.core.datastore.audioeffects.AudioEffectsSlice
import com.raulshma.jellyplay.core.datastore.audioeffects.AudioEffectsStore
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import com.raulshma.jellyplay.core.model.AudioPlayerUiPreferences
import com.raulshma.jellyplay.core.model.DownloadItem
import com.raulshma.jellyplay.core.model.DownloadStatus
import com.raulshma.jellyplay.core.model.LrcLibTrack
import com.raulshma.jellyplay.core.model.LyricsLine
import com.raulshma.jellyplay.core.model.LyricsSource
import com.raulshma.jellyplay.core.model.LyricsWord
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.Playlist
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withContext
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Gap suite for [AudioPlayerViewModel] — the branches its sibling suite
 * ([AudioPlayerViewModelTest]) does not reach:
 *
 *  1. the lyrics-search choreography (isSearching flag, success/failure
 *     results, apply + offset passthrough) and the lyrics-flow mirror into
 *     [AudioPlayerUiState.lyrics] incl. the karaoke derived flag — plus the
 *     position-derived index's dedicated flow (a flip must not copy uiState);
 *  2. the cast happy path (fling the current track at the live position,
 *     pause the local engine);
 *  3. the add-to-playlist picker lifecycle (editable filter, failure, the
 *     dismiss guard while a add is in flight) — read off the
 *     [PlaylistPickerStateHolder] snapshot the VM forwards to;
 *  4. `downloadCurrentTrack`'s three-way routing (completed → re-download via
 *     delete, not-completed → the Koin-injected TrackDownloadActions flip,
 *     no item → no-op) and the current-download mirror. The flip's
 *     resolve→start choreography lives in core:data (DownloadIntake.flipTrack,
 *     pinned there) — the VM only routes;
 *  5. the blurHash LRU cache (one detail fetch per item, including the
 *     negative-result sentinel) and the sleep-timer expiry pause contract;
 *  6. effects persistence sourcing: a toggle persists the value computed from
 *     the manager's StateFlow (AudioEffectsController), NOT the lagging
 *     uiState mirror — the hazard the controller seam fixes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AudioPlayerViewModelGapsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private lateinit var queueManager: AudioQueueManager
    private lateinit var effectsManager: AudioEffectsManager
    private lateinit var engine: AudioPlayerEngine
    private lateinit var projections: PreferenceProjections
    private lateinit var audioStore: AudioStore
    private lateinit var audioEffectsStore: AudioEffectsStore
    private lateinit var detailFeed: DetailFeed
    private lateinit var playlistRepository: PlaylistRepository
    private lateinit var userDataMutator: com.raulshma.jellyplay.core.data.repository.UserDataMutator
    private lateinit var downloads: TrackDownloadStatusWindow
    private lateinit var trackDownloadActions: TrackDownloadActions
    private lateinit var sleepCountdown: SleepCountdown
    private lateinit var cast: AudioPlayerCast

    private lateinit var viewModel: AudioPlayerViewModel

    /** currentPlayingItemId, swappable per test. */
    private val currentItemIdFlow = MutableStateFlow<String?>(null)

    /** Per-item download flows backing getDownloadByMediaItemIdFlow. */
    private val downloadFlows = mutableMapOf<String, MutableStateFlow<DownloadItem?>>()

    // Engine state surfaces — stubbed once, mutable per test.
    private val title = MutableStateFlow("")
    private val artist = MutableStateFlow("")
    private val artistId = MutableStateFlow<String?>(null)
    private val album = MutableStateFlow("")
    private val albumArtUrl = MutableStateFlow("")
    private val isPlaying = MutableStateFlow(false)
    private val currentPosition = MutableStateFlow(0L)
    private val duration = MutableStateFlow(0L)
    private val speed = MutableStateFlow(1.0f)
    private val playbackError = MutableStateFlow<String?>(null)
    private val isLoadingItem = MutableStateFlow(false)
    private val crossfadeDurationMs = MutableStateFlow(0L)
    private val lyrics = MutableStateFlow<List<LyricsLine>>(emptyList())
    private val currentLyricIndex = MutableStateFlow(-1)
    private val lyricsSource = MutableStateFlow(LyricsSource.UNKNOWN)
    private val isFetchingLyrics = MutableStateFlow(false)
    private val lyricsOffsetMs = MutableStateFlow(0L)
    private val queue = MutableStateFlow<List<com.raulshma.jellyplay.core.data.playback.AudioQueueItem>>(emptyList())
    private val queueIndex = MutableStateFlow(-1)
    private val shuffleMode = MutableStateFlow(false)
    private val repeatMode = MutableStateFlow(com.raulshma.jellyplay.core.data.playback.AudioRepeatMode.OFF)

    @BeforeTest
    fun setUp() {
        queueManager = mockk(relaxed = true)
        effectsManager = mockk(relaxed = true)
        engine = mockk(relaxed = true)
        projections = mockk(relaxed = true)
        audioStore = mockk(relaxed = true)
        audioEffectsStore = mockk(relaxed = true)
        detailFeed = mockk(relaxed = true)
        playlistRepository = mockk(relaxed = true)
        userDataMutator = mockk(relaxed = true)
        downloads = mockk<TrackDownloadStatusWindow>(relaxed = true).apply { every { isSupported } returns true }
        trackDownloadActions = mockk(relaxed = true)
        sleepCountdown = mockk<SleepCountdown>(relaxed = true)
        // Real flows for the countdown sources: the uiState projection is
        // ONE combine over all sources, so a relaxed (never-emitting) mock
        // here would block every mirror.
        every { sleepCountdown.isSleepTimerActive } returns MutableStateFlow(false)
        every { sleepCountdown.isEndOfEpisodeMode } returns MutableStateFlow(false)
        cast = mockk(relaxed = true)
        val audioQueueFacade = mockk<com.raulshma.jellyplay.core.data.playback.AudioQueueFacade>(relaxed = true)

        every { projections.audioPlayerUiPreferences } returns MutableStateFlow(AudioPlayerUiPreferences())
        every { audioStore.audio } returns MutableStateFlow(AudioSlice())
        every { audioEffectsStore.audioEffects } returns MutableStateFlow(AudioEffectsSlice())
        // The effects flows the AudioEffectsController persist legs read
        // synchronously — see stubAudioEffectsReadSurface.
        stubAudioEffectsReadSurface(effectsManager)
        every { effectsManager.replayGainMode } returns MutableStateFlow(com.raulshma.jellyplay.core.model.AudioNormalizationMode.NONE)
        every { effectsManager.replayGainPreAmpDb } returns MutableStateFlow(0.0f)
        every { queueManager.currentPlayingItemId } returns currentItemIdFlow
        every { queueManager.queue } returns queue
        every { queueManager.currentIndex } returns queueIndex
        every { queueManager.shuffleMode } returns shuffleMode
        every { queueManager.repeatMode } returns repeatMode
        every { engine.title } returns title
        every { engine.artist } returns artist
        every { engine.artistId } returns artistId
        every { engine.album } returns album
        every { engine.albumArtUrl } returns albumArtUrl
        every { engine.isPlaying } returns isPlaying
        every { engine.currentPosition } returns currentPosition
        every { engine.duration } returns duration
        every { engine.speed } returns speed
        every { engine.playbackError } returns playbackError
        every { engine.isLoadingItem } returns isLoadingItem
        every { engine.crossfadeDurationMs } returns crossfadeDurationMs
        every { engine.lyrics } returns lyrics
        every { engine.currentLyricIndex } returns currentLyricIndex
        every { engine.lyricsSource } returns lyricsSource
        every { engine.isFetchingLyrics } returns isFetchingLyrics
        every { engine.lyricsOffsetMs } returns lyricsOffsetMs
        every { engine.getImageUrl(any()) } returns "https://srv/Items/x/Images/Primary"
        every { engine.undoLastQueueOperation() } returns false
        every {
            downloads.getDownloadsByMediaItemIdsFlow(any())
        } answers {
            // Per-id state flows behind the window's single IN-query read, so
            // per-item state changes propagate to the fake like a live Room
            // invalidation would through getDownloadsByMediaItemIdsFlow.
            val ids = firstArg<List<String>>()
            if (ids.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(
                    ids.map { downloadFlows.getOrPut(it) { MutableStateFlow(null) } },
                ) { rows -> rows.filterNotNull() }
            }
        }

        viewModel = AudioPlayerViewModel(
            queueManager = queueManager,
            effectsManager = effectsManager,
            engine = engine,
            projections = projections,
            audioStore = audioStore,
            audioEffectsStore = audioEffectsStore,
            detailFeed = detailFeed,
            playlistRepository = playlistRepository,
            userDataMutator = userDataMutator,
            downloads = downloads,
            trackDownloadActions = trackDownloadActions,
            sleepCountdown = sleepCountdown,
            cast = cast,
            audioQueueFacade = audioQueueFacade,
        )
    }

    private fun detail(itemId: String, blurHash: String? = "hash-$itemId", isFavorite: Boolean = false) = MediaDetail(
        item = MediaItem(
            id = itemId,
            name = "Song $itemId",
            mediaType = MediaType.AUDIO,
            isFavorite = isFavorite,
            blurHashes = com.raulshma.jellyplay.core.model.ImageBlurHashes(primary = blurHash),
        ),
    )

    private fun downloadItem(id: String, status: DownloadStatus) = DownloadItem(
        id = id,
        mediaItemId = "track-1",
        name = "Song",
        mediaType = MediaType.AUDIO,
        downloadPath = "/tmp/x",
        downloadUrl = "https://srv/x",
        totalSizeBytes = 10L,
        downloadedBytes = 10L,
        status = status,
    )

    // ── 1. Lyrics search / apply / offset + flow mirror ──────────────────────

    @Test
    fun searchLyrics_success_populatesResultsAndClearsSearching() {
        val track = LrcLibTrack(id = 7L, trackName = "Song", artistName = "Artist")
        every { engine.searchLyrics(any(), any()) } answers {
            secondArg<(Result<List<LrcLibTrack>>) -> Unit>()(Result.success(listOf(track)))
        }

        viewModel.onEvent(AudioPlayerUiEvent.SearchLyrics("song"))

        verify { engine.searchLyrics("song", any()) }
        with(viewModel.uiState.value.lyrics) {
            assertEquals(listOf(track), searchResults)
            assertFalse(isSearching, "the flag clears once the callback lands")
        }
    }

    @Test
    fun searchLyrics_failure_leavesResultsEmptyAndClearsSearching() {
        every { engine.searchLyrics(any(), any()) } answers {
            secondArg<(Result<List<LrcLibTrack>>) -> Unit>()(
                Result.failure(RuntimeException("lrclib down")),
            )
        }

        viewModel.onEvent(AudioPlayerUiEvent.SearchLyrics("song"))

        assertTrue(viewModel.uiState.value.lyrics.searchResults.isEmpty())
        assertFalse(viewModel.uiState.value.lyrics.isSearching)
    }

    @Test
    fun applyLyrics_delegatesWithTrackIdAndClearsSearchResults() {
        val track = LrcLibTrack(id = 42L, trackName = "Song", artistName = "Artist")
        every { engine.searchLyrics(any(), any()) } answers {
            secondArg<(Result<List<LrcLibTrack>>) -> Unit>()(Result.success(listOf(track)))
        }
        viewModel.onEvent(AudioPlayerUiEvent.SearchLyrics("song"))
        assertFalse(viewModel.uiState.value.lyrics.searchResults.isEmpty())

        viewModel.onEvent(AudioPlayerUiEvent.ApplyLyrics(track))

        verify { engine.applyLyrics(42L) }
        assertTrue(viewModel.uiState.value.lyrics.searchResults.isEmpty())
    }

    @Test
    fun setLyricsOffset_delegatesToEngine() {
        viewModel.onEvent(AudioPlayerUiEvent.SetLyricsOffset(250L))
        verify { engine.setLyricsOffset(250L) }
    }

    @Test
    fun engineLyricsFlow_mirrorsIntoUiState_andDrivesTheKaraokeFlag() {
        assertFalse(viewModel.uiState.value.lyrics.hasKaraokeLyrics)

        val worded = listOf(
            LyricsLine(
                timeMs = 1_000L,
                text = "hello world",
                words = listOf(LyricsWord(timeMs = 1_000L, text = "hello", durationMs = 300L)),
            ),
        )
        lyrics.value = worded
        currentLyricIndex.value = 0
        lyricsSource.value = LyricsSource.LRCLIB
        isFetchingLyrics.value = true
        lyricsOffsetMs.value = 120L

        with(viewModel.uiState.value.lyrics) {
            assertEquals(worded, lyrics)
            assertEquals(LyricsSource.LRCLIB, lyricsSource)
            assertTrue(isFetchingLyrics)
            assertEquals(120L, lyricsOffsetMs)
            assertTrue(hasKaraokeLyrics, "a word-timed line enables the karaoke view")
        }
        // The index no longer rides uiState (a lyric-line flip must not copy
        // the whole state); it mirrors on the dedicated flow.
        assertEquals(0, viewModel.currentLyricIndex.value)
    }

    @Test
    fun currentLyricIndex_flipsMirrorOnTheDedicatedFlow_withoutUiStateCopy() {
        val before = viewModel.uiState.value

        currentLyricIndex.value = 7

        assertEquals(7, viewModel.currentLyricIndex.value)
        assertSame(before, viewModel.uiState.value, "a lyric-line flip must not re-copy AudioPlayerUiState")
    }

    @Test
    fun getImageUrl_delegatesToEngine() {
        assertEquals("https://srv/Items/x/Images/Primary", viewModel.getImageUrl("x"))
    }

    // ── 2. Cast happy path ───────────────────────────────────────────────────

    @Test
    fun castToDevice_flingsCurrentTrackAtLivePosition_andPausesLocalEngine() {
        currentItemIdFlow.value = "track-1"
        currentPosition.value = 42_000L

        viewModel.onEvent(AudioPlayerUiEvent.CastToDevice)

        verify(exactly = 1) { cast.loadMedia("track-1", 42_000L) }
        verify(exactly = 1) { engine.pause() }
    }

    // ── 3. Add-to-playlist picker ────────────────────────────────────────────

    @Test
    fun openPlaylistPicker_listsEditablePlaylistsOnly() {
        currentItemIdFlow.value = "track-1"
        val editable = Playlist(id = "p1", name = "Mine", canEdit = true)
        val locked = Playlist(id = "p2", name = "Theirs", canEdit = false)
        coEvery { playlistRepository.getPlaylists(any()) } returns Result.success(listOf(editable, locked))

        viewModel.onEvent(AudioPlayerUiEvent.OpenPlaylistPicker)

        val picker = viewModel.playlistPicker.state.value
        assertTrue(picker.visible)
        assertFalse(picker.loading)
        assertEquals(listOf(editable), picker.playlists)
    }

    @Test
    fun openPlaylistPicker_withoutCurrentItem_neverOpens() {
        currentItemIdFlow.value = null

        viewModel.onEvent(AudioPlayerUiEvent.OpenPlaylistPicker)

        assertFalse(viewModel.playlistPicker.state.value.visible)
        coVerify(exactly = 0) { playlistRepository.getPlaylists(any()) }
    }

    @Test
    fun openPlaylistPicker_failure_stopsLoadingWithAnEmptyList() {
        currentItemIdFlow.value = "track-1"
        coEvery { playlistRepository.getPlaylists(any()) } returns Result.failure(RuntimeException("offline"))

        viewModel.onEvent(AudioPlayerUiEvent.OpenPlaylistPicker)

        val picker = viewModel.playlistPicker.state.value
        assertTrue(picker.visible, "the picker still opens on failure")
        assertFalse(picker.loading)
        assertTrue(picker.playlists.isEmpty())
    }

    @Test
    fun addToPlaylist_success_closesPickerAndPostsThePlaylistName() {
        currentItemIdFlow.value = "track-1"
        val playlist = Playlist(id = "p1", name = "Road Trip", canEdit = true)
        coEvery { playlistRepository.addItemsToPlaylist("p1", listOf("track-1")) } returns Result.success(Unit)

        viewModel.onEvent(AudioPlayerUiEvent.AddToPlaylist(playlist))

        with(viewModel.playlistPicker.state.value) {
            assertFalse(adding)
            assertFalse(visible)
            assertTrue(playlists.isEmpty())
            assertEquals("Road Trip", message)
        }
    }

    @Test
    fun addToPlaylist_failure_keepsPickerOpenAndSurfacesTheError() {
        currentItemIdFlow.value = "track-1"
        coEvery { playlistRepository.getPlaylists(limit = 100) } returns Result.success(emptyList())
        viewModel.onEvent(AudioPlayerUiEvent.OpenPlaylistPicker)
        val playlist = Playlist(id = "p1", name = "Road Trip", canEdit = true)
        coEvery { playlistRepository.addItemsToPlaylist(any(), any()) } returns
            Result.failure(RuntimeException("server rejected"))

        viewModel.onEvent(AudioPlayerUiEvent.AddToPlaylist(playlist))

        val picker = viewModel.playlistPicker.state.value
        assertFalse(picker.adding)
        assertTrue(picker.visible, "a failed add leaves the picker open")
        assertEquals("server rejected", picker.message)
    }

    @Test
    fun dismissPlaylistPicker_isGuardedWhileAnAddIsInFlight() {
        currentItemIdFlow.value = "track-1"
        val gate = CompletableDeferred<Unit>()
        coEvery { playlistRepository.getPlaylists(any()) } returns Result.success(emptyList())
        coEvery { playlistRepository.addItemsToPlaylist(any(), any()) } coAnswers {
            gate.await()
            Result.success(Unit)
        }
        viewModel.onEvent(AudioPlayerUiEvent.OpenPlaylistPicker)
        viewModel.onEvent(AudioPlayerUiEvent.AddToPlaylist(Playlist(id = "p1", name = "Road Trip")))

        // The add is in flight: a scrim tap must not close the picker.
        viewModel.onEvent(AudioPlayerUiEvent.DismissPlaylistPicker)
        assertTrue(viewModel.playlistPicker.state.value.visible)

        gate.complete(Unit)
        // The completed add closes the picker itself; a post-add dismiss is a
        // harmless no-op reset.
        assertFalse(viewModel.playlistPicker.state.value.visible)
        viewModel.onEvent(AudioPlayerUiEvent.DismissPlaylistPicker)
        with(viewModel.playlistPicker.state.value) {
            assertFalse(visible)
            assertTrue(playlists.isEmpty())
            assertNull(message)
        }
    }

    @Test
    fun clearMessage_clearsOnlyTheMessage() {
        currentItemIdFlow.value = "track-1"
        coEvery { playlistRepository.addItemsToPlaylist(any(), any()) } returns Result.success(Unit)
        viewModel.onEvent(AudioPlayerUiEvent.AddToPlaylist(Playlist(id = "p1", name = "Road Trip")))
        assertEquals("Road Trip", viewModel.playlistPicker.state.value.message)

        viewModel.playlistPicker.clearMessage()

        assertNull(viewModel.playlistPicker.state.value.message)
    }

    // ── 4. downloadCurrentTrack routing + current-download mirror ────────────

    @Test
    fun downloadCurrentTrack_completedDownload_redownloadsByDeletingFirst() {
        downloadFlows["track-1"] = MutableStateFlow(downloadItem("dl-1", DownloadStatus.COMPLETED))
        currentItemIdFlow.value = "track-1"

        viewModel.onEvent(AudioPlayerUiEvent.DownloadCurrentTrack)

        coVerify(exactly = 1) { downloads.deleteDownload("dl-1", keepSeriesArm = false) }
        coVerify(exactly = 0) { trackDownloadActions.flip(any()) }
    }

    @Test
    fun downloadCurrentTrack_notCompleted_delegatesToTrackDownloadActions() {
        currentItemIdFlow.value = "track-1"
        downloadFlows["track-1"] = MutableStateFlow(downloadItem("dl-1", DownloadStatus.DOWNLOADING))

        viewModel.onEvent(AudioPlayerUiEvent.DownloadCurrentTrack)

        coVerify(exactly = 0) { downloads.deleteDownload(any(), any()) }
        coVerify(exactly = 1) { trackDownloadActions.flip("track-1") }
    }

    @Test
    fun downloadCurrentTrack_withoutCurrentItem_isNoOp() {
        currentItemIdFlow.value = null

        viewModel.onEvent(AudioPlayerUiEvent.DownloadCurrentTrack)

        coVerify(exactly = 0) { downloads.deleteDownload(any(), any()) }
        coVerify(exactly = 0) { trackDownloadActions.flip(any()) }
    }

    @Test
    fun currentDownloadItem_mirror_followsThePlayingItem() {
        // The per-item download flow must exist BEFORE the playing-item switch:
        // the eager collector binds to getDownloadByMediaItemIdFlow("track-1")
        // at the moment the itemId emission lands (getOrPut would otherwise
        // create and bind a permanent null flow).
        downloadFlows["track-1"] = MutableStateFlow(downloadItem("dl-1", DownloadStatus.COMPLETED))
        currentItemIdFlow.value = "track-1"
        assertEquals("dl-1", viewModel.currentDownloadItem.value?.id)

        // Moving to an item without a download clears the mirror (and the
        // previous per-item collector must have been cancelled — the null
        // emission from track-2's flow wins over track-1's stale item).
        currentItemIdFlow.value = "track-2"
        assertEquals(null, viewModel.currentDownloadItem.value)
    }

    // ── 5. BlurHash cache + sleep-timer expiry ──────────────────────────────

    @Test
    fun blurHash_isFetchedOncePerItem_andReusedAcrossReplays() {
        coEvery { detailFeed.getMediaDetail("track-1", any()) } returns
            Result.success(detail("track-1", blurHash = "L6PZfSi_.AyE"))

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-1"))
        assertEquals("L6PZfSi_.AyE", viewModel.uiState.value.albumArtBlurHash)

        // A replay (e.g. after the queue wraps) must not re-fetch the detail.
        viewModel.onEvent(AudioPlayerUiEvent.Play("track-1"))

        coVerify(exactly = 1) { detailFeed.getMediaDetail("track-1", any()) }
        assertEquals("L6PZfSi_.AyE", viewModel.uiState.value.albumArtBlurHash)
    }

    @Test
    fun blurHash_nullResult_isCachedViaTheSentinel_soItStillFetchesOnce() {
        coEvery { detailFeed.getMediaDetail("track-2", any()) } returns
            Result.success(detail("track-2", blurHash = null))

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-2"))
        assertNull(viewModel.uiState.value.albumArtBlurHash)

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-2"))

        coVerify(exactly = 1) { detailFeed.getMediaDetail("track-2", any()) }
    }

    // ── 5b. CurrentTrackDetailHolder landing fences ─────────────────────────

    @Test
    fun lateDetailCompletion_afterSkip_doesNotOverwriteTheNewTrack() {
        val gate1 = CompletableDeferred<Unit>()
        val gate2 = CompletableDeferred<Unit>()
        coEvery { detailFeed.getMediaDetail("track-1", any()) } coAnswers {
            // Non-cooperative fake: ignores the superseding cancellation and
            // returns late — only the holder's post-suspend ensureActive()
            // guard can keep this stale detail from landing at all.
            withContext(NonCancellable) { gate1.await() }
            Result.success(detail("track-1", blurHash = "hash-track-1", isFavorite = true))
        }
        coEvery { detailFeed.getMediaDetail("track-2", any()) } coAnswers {
            gate2.await()
            Result.success(detail("track-2", blurHash = "hash-track-2", isFavorite = false))
        }

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-1"))
        viewModel.onEvent(AudioPlayerUiEvent.Play("track-2"))

        // Track-1's fetch completes late, after the skip superseded it. Its
        // landing must be dropped: uiState still shows neither track's detail
        // (track-2's fetch is still gated, so nothing has legitimately landed).
        gate1.complete(Unit)
        assertNull(
            viewModel.uiState.value.albumArtBlurHash,
            "the late track-1 detail must not land over track-2",
        )
        assertFalse(viewModel.uiState.value.isFavorite)

        // The holder survives the dropped landing: track-2 lands when its
        // fetch completes, and so does the next track after it.
        gate2.complete(Unit)
        assertEquals("hash-track-2", viewModel.uiState.value.albumArtBlurHash)
        assertFalse(viewModel.uiState.value.isFavorite)

        coEvery { detailFeed.getMediaDetail("track-3", any()) } returns
            Result.success(detail("track-3", blurHash = "hash-track-3"))
        viewModel.onEvent(AudioPlayerUiEvent.Play("track-3"))
        assertEquals("hash-track-3", viewModel.uiState.value.albumArtBlurHash)
    }

    @Test
    fun detailFetchedExactlyOnce_whenPrimeAndCurrentItemFlowBothEmitTheSameTrack() {
        coEvery { detailFeed.getMediaDetail("track-1", any()) } returns
            Result.success(detail("track-1", isFavorite = true))
        coEvery { detailFeed.getMediaDetail("track-2", any()) } returns
            Result.success(detail("track-2", isFavorite = true))

        // Imperative prime first (engine.play() never sets the flow
        // synchronously), tracker echo second.
        viewModel.onEvent(AudioPlayerUiEvent.Play("track-1"))
        currentItemIdFlow.value = "track-1"

        // Flow first, prime echo second.
        currentItemIdFlow.value = "track-2"
        viewModel.onEvent(AudioPlayerUiEvent.Play("track-2"))

        coVerify(exactly = 1) { detailFeed.getMediaDetail("track-1", any()) }
        coVerify(exactly = 1) { detailFeed.getMediaDetail("track-2", any()) }
        assertTrue(viewModel.uiState.value.isFavorite)
    }

    @Test
    fun replayAfterSkip_landsCachedDetail_withoutRefetching() {
        coEvery { detailFeed.getMediaDetail("track-1", any()) } returns
            Result.success(detail("track-1", blurHash = "hash-track-1", isFavorite = true))
        coEvery { detailFeed.getMediaDetail("track-2", any()) } returns
            Result.success(detail("track-2", blurHash = "hash-track-2"))

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-1"))
        viewModel.onEvent(AudioPlayerUiEvent.Play("track-2"))
        assertEquals("hash-track-2", viewModel.uiState.value.albumArtBlurHash)
        assertFalse(viewModel.uiState.value.isFavorite)

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-1"))

        coVerify(exactly = 1) { detailFeed.getMediaDetail("track-1", any()) }
        assertEquals("hash-track-1", viewModel.uiState.value.albumArtBlurHash)
        assertTrue(viewModel.uiState.value.isFavorite)
    }

    @Test
    fun replayAfterSkip_nullBlurHashLandsFromTheSentinel_withoutRefetching() {
        coEvery { detailFeed.getMediaDetail("track-null", any()) } returns
            Result.success(detail("track-null", blurHash = null, isFavorite = true))
        coEvery { detailFeed.getMediaDetail("track-2", any()) } returns
            Result.success(detail("track-2", blurHash = "hash-track-2"))

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-null"))
        assertNull(viewModel.uiState.value.albumArtBlurHash)
        assertTrue(viewModel.uiState.value.isFavorite)

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-2"))
        assertEquals("hash-track-2", viewModel.uiState.value.albumArtBlurHash)

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-null"))

        coVerify(exactly = 1) { detailFeed.getMediaDetail("track-null", any()) }
        assertNull(viewModel.uiState.value.albumArtBlurHash)
        assertTrue(viewModel.uiState.value.isFavorite)
    }

    @Test
    fun replayAfterSkip_landsTheToggledFavorite_notThePreToggleFetch() {
        coEvery { detailFeed.getMediaDetail("track-1", any()) } returns
            Result.success(detail("track-1", blurHash = "hash-track-1", isFavorite = false))
        coEvery { detailFeed.getMediaDetail("track-2", any()) } returns
            Result.success(detail("track-2", blurHash = "hash-track-2"))
        coEvery { userDataMutator.setFavorite("track-1") } returns
            Result.success(
                com.raulshma.jellyplay.core.data.repository.AppliedMutation("track-1", favorite = true),
            )

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-1"))
        assertFalse(viewModel.uiState.value.isFavorite)

        // The toggle must reach the holder's favorite cache: a later replay
        // lands from cache and would otherwise resurrect the pre-toggle value.
        currentItemIdFlow.value = "track-1"
        viewModel.onEvent(AudioPlayerUiEvent.ToggleFavorite)
        assertTrue(viewModel.uiState.value.isFavorite)

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-2"))
        assertFalse(viewModel.uiState.value.isFavorite)

        viewModel.onEvent(AudioPlayerUiEvent.Play("track-1"))

        coVerify(exactly = 1) { detailFeed.getMediaDetail("track-1", any()) }
        assertTrue(viewModel.uiState.value.isFavorite)
    }

    @Test
    fun flowOnlyAdvance_fetchesAndLandsDetail_withoutPrime() {
        coEvery { detailFeed.getMediaDetail("track-9", any()) } returns
            Result.success(detail("track-9", blurHash = "hash-track-9", isFavorite = true))

        // Auto-advance: the tracker flow moves, no Play/prime ever fires.
        currentItemIdFlow.value = "track-9"

        coVerify(exactly = 1) { detailFeed.getMediaDetail("track-9", any()) }
        assertEquals("hash-track-9", viewModel.uiState.value.albumArtBlurHash)
        assertTrue(viewModel.uiState.value.isFavorite)

        // Stopping playback resets the favorite (the former favorite
        // collector's null arm).
        currentItemIdFlow.value = null
        assertFalse(viewModel.uiState.value.isFavorite)
    }

    @Test
    fun sleepTimerExpiry_pausesTheEngine_ratherThanToggling() {
        val onExpired = slot<() -> Unit>()
        viewModel.onEvent(AudioPlayerUiEvent.StartSleepTimer(60_000L))
        verify { sleepCountdown.setOnTimerExpired(capture(onExpired)) }

        // Simulate the manager firing after the countdown: the callback must
        // PAUSE — if the user paused manually after arming, a toggle would
        // resume playback, the opposite of the timer's intent.
        onExpired.captured.invoke()

        verify(exactly = 1) { engine.pause() }
        verify(exactly = 0) { engine.togglePlayPause() }
    }

    // ── 6. Effects persistence sources the manager, not the state mirror ──

    @Test
    fun toggleNightMode_persistsTheManagerComputedValue_evenWhenTheMirrorHasNotCaughtUp() {
        val nightMode = MutableStateFlow(false)
        // Swap the flow instance AFTER the controller's collectors subscribed
        // (they captured the stubbed one at construction): the mirror keeps
        // collecting a flow that never flips — dispatch lag, deterministic.
        every { effectsManager.nightModeEnabled } returns nightMode
        every { effectsManager.toggleNightMode() } answers { nightMode.value = !nightMode.value }

        viewModel.onEvent(AudioPlayerUiEvent.ToggleNightMode)

        // The manager flipped synchronously inside the setter and no mirror
        // collector has re-emitted: persisting the mirror would write `false`
        // and silently undo the toggle (the pre-controller behaviour, correct
        // only by dispatch-order luck).
        assertTrue(nightMode.value)
        assertFalse(viewModel.effectsState.value.nightModeEnabled)
        coVerify(exactly = 1) { audioEffectsStore.setNightModeEnabled(true) }
    }

    @Test
    fun queueFlows_mirrorIntoTheUiStateQueueBlock() {
        val item = com.raulshma.jellyplay.core.data.playback.AudioQueueItem(
            id = "t1",
            name = "Song",
            artist = "Artist",
            album = "Album",
            imageUrl = "u",
            mediaSourceId = null,
            durationMs = 1_000L,
        )
        queue.value = listOf(item)
        queueIndex.value = 0
        shuffleMode.value = true
        repeatMode.value = com.raulshma.jellyplay.core.data.playback.AudioRepeatMode.ONE

        with(viewModel.uiState.value.queue) {
            assertEquals(1, queue.size)
            assertEquals(0, currentIndex)
            assertTrue(shuffleMode)
            assertEquals(com.raulshma.jellyplay.core.data.playback.AudioRepeatMode.ONE, repeatMode)
        }
    }

    @Test
    fun engineMetadataFlows_mirrorIntoUiState() {
        title.value = "Song"
        artist.value = "Artist"
        artistId.value = "a-1"
        album.value = "Album"
        albumArtUrl.value = "https://srv/art"
        isPlaying.value = true
        duration.value = 200_000L
        speed.value = 1.5f
        playbackError.value = "decoder died"
        isLoadingItem.value = true
        crossfadeDurationMs.value = 3_000L

        with(viewModel.uiState.value) {
            assertEquals("Song", title)
            assertEquals("Artist", artist)
            assertEquals("a-1", artistId)
            assertEquals("Album", album)
            assertEquals("https://srv/art", albumArtUrl)
            assertTrue(isPlaying)
            assertEquals(200_000L, duration)
            assertEquals(1.5f, speed, 0f)
            assertEquals("decoder died", playbackError)
            assertTrue(isLoading)
            assertEquals(3_000L, crossfadeDurationMs)
        }
    }
}

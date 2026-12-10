package com.raulshma.jellyplay.feature.editor

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.MetadataEditorRepository
import com.raulshma.jellyplay.core.data.repository.MergedSubtitleSearch
import com.raulshma.jellyplay.core.data.repository.SubtitleProviderRepository
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.MetadataEditorInfo
import com.raulshma.jellyplay.core.model.RemoteSubtitleInfo
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.subtitle.SavedSubtitle
import com.raulshma.jellyplay.core.model.subtitle.SubtitleFile
import com.raulshma.jellyplay.core.model.subtitle.SubtitleProviderKind
import com.raulshma.jellyplay.core.model.subtitle.SubtitleQuery
import com.raulshma.jellyplay.core.model.subtitle.SubtitleSearchResult
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.util.Base64
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Pins the subtitle paths of [EditorViewModel] beyond the image upload path
 * covered by [EditorViewModelUploadTest]:
 *
 *  - `uploadSubtitle` / `uploadSubtitleFromFile`: base64-encoded bytes reach the
 *    repository, a success re-polls media detail, a failure surfaces on the
 *    [EditorUiState.actionError] banner channel without a reload.
 *  - `deleteSubtitle`: forwards the stream index, purges the durable local copy
 *    of the removed server stream on success (and only then), and refreshes.
 *  - `searchRemoteSubtitles` / `downloadRemoteSubtitle`: result/error handling,
 *    download success re-polling media detail for the new stream.
 *  - Multi-provider search: `loadConfiguredSubtitleProviders` chip set,
 *    `searchAllSubtitleProviders` query derivation (item ids + language),
 *    streaming partial results, per-kind error map, the Searching phase
 *    raise/settle, and the no-media early return.
 *  - `downloadProviderSubtitle`: external rows saved durably then uploaded to
 *    the server (with attribution on upload success), the "Saved to device
 *    only" note when the upload fails, download-failure surfacing, Jellyfin
 *    rows routed through the server-side download instead of `downloadExternal`,
 *    and the Downloading phase raise/settle (ex-`isDownloadingProviderSubtitle`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelSubtitlesTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var editorRepository: MetadataEditorRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var subtitleProviderRepository: SubtitleProviderRepository

    /** Recording store so the durable save/purge/attribute calls are observable. */
    private lateinit var subtitleStore: RecordingSubtitleStore

    private lateinit var viewModel: EditorViewModel

    private val itemId = "item-1"

    private val subtitleStream = MediaStream(
        index = 2,
        type = StreamType.SUBTITLE,
        codec = "subrip",
        language = "eng",
        isExternal = true,
    )

    private fun subtitleDetail(): MediaDetail = MediaDetail(
        item = MediaItem(id = itemId, name = "Movie", mediaType = MediaType.MOVIE),
        mediaSources = listOf(
            MediaSource(
                id = "ms-1",
                name = "Main",
                mediaStreams = listOf(
                    MediaStream(index = 0, type = StreamType.VIDEO, codec = "h264"),
                    MediaStream(index = 1, type = StreamType.AUDIO, codec = "aac"),
                    subtitleStream,
                ),
            ),
        ),
        providerIds = mapOf("tmdb" to "550"),
    )

    private fun searchResult(provider: SubtitleProviderKind, id: String) = SubtitleSearchResult(
        provider = provider,
        id = id,
        language = "eng",
        displayName = "row $id",
    )

    @BeforeTest
    fun setUp() {
        editorRepository = mockk(relaxed = true)
        authRepository = mockk(relaxed = true)
        subtitleProviderRepository = mockk(relaxed = true)
        subtitleStore = RecordingSubtitleStore()

        every { authRepository.currentUser } returns MutableStateFlow(null)
        // Real flow — the relaxed mock's default Flow ClassCasts in .first()
        // (LibraryViewModelTest trap).
        every {
            subtitleProviderRepository.configuredProviders()
        } returns MutableStateFlow(setOf(SubtitleProviderKind.JELLYFIN, SubtitleProviderKind.WYZIE))

        // Stub every suspend seam the VM may call with real Result values — the
        // relaxed mock's default Result mock ClassCasts inside onSuccess/onFailure.
        coEvery { editorRepository.getMediaDetail(itemId) } returns Result.success(subtitleDetail())
        coEvery { editorRepository.getMetadataEditorInfo(any()) } returns Result.success(MetadataEditorInfo())
        coEvery { editorRepository.getItemImageInfo(any()) } returns Result.success(emptyList())
        coEvery { editorRepository.getRemoteImageProviders(any()) } returns Result.success(emptyList())
        coEvery { editorRepository.uploadSubtitle(any(), any(), any(), any(), any(), any()) } returns Result.success(Unit)
        coEvery { editorRepository.deleteSubtitle(any(), any()) } returns Result.success(Unit)
        coEvery { editorRepository.searchRemoteSubtitles(any(), any()) } returns Result.success(emptyList())
        coEvery { editorRepository.downloadRemoteSubtitle(any(), any()) } returns Result.success(Unit)

        viewModel = EditorViewModel(editorRepository, authRepository, subtitleProviderRepository, subtitleStore)
    }

    @Test
    fun `uploadSubtitle sends base64-encoded bytes and reloads editor data on success`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        val bytes = byteArrayOf(1, 2, 3)

        viewModel.onEvent(EditorUiEvent.UploadSubtitle(bytes, "sub.srt", "ger", isForced = true, isHearingImpaired = false))
        advanceUntilIdle()

        coVerify(exactly = 1) {
            editorRepository.uploadSubtitle(
                itemId,
                Base64.getEncoder().encodeToString(bytes),
                "sub.srt",
                "ger",
                true,
                false,
            )
        }
        // Initial load + the success-triggered reload.
        coVerify(exactly = 2) { editorRepository.getMediaDetail(itemId) }
        assertNull(viewModel.uiState.value.actionError)
    }

    @Test
    fun `uploadSubtitle failure surfaces error without reloading editor data`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        coEvery {
            editorRepository.uploadSubtitle(any(), any(), any(), any(), any(), any())
        } returns Result.failure(RuntimeException("upload boom"))

        viewModel.onEvent(EditorUiEvent.UploadSubtitle(byteArrayOf(1), "sub.srt", "eng", isForced = false, isHearingImpaired = false))
        advanceUntilIdle()

        assertEquals("upload boom", viewModel.uiState.value.actionError)
        coVerify(exactly = 1) { editorRepository.getMediaDetail(itemId) }
    }

    @Test
    fun `uploadSubtitleFromFile reads the picked file's bytes and forwards them with the given file name`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        val bytes = byteArrayOf(4, 5, 6)
        val picked = EditorPickedFile(
            fileName = "picked.srt",
            previewUrl = null,
            readBytes = { bytes },
        )

        viewModel.onEvent(EditorUiEvent.UploadSubtitleFromFile(picked, "given.srt", "fre", isForced = false, isHearingImpaired = true))
        advanceUntilIdle()

        coVerify(exactly = 1) {
            editorRepository.uploadSubtitle(
                itemId,
                Base64.getEncoder().encodeToString(bytes),
                "given.srt",
                "fre",
                false,
                true,
            )
        }
        assertNull(viewModel.uiState.value.actionError)
    }

    @Test
    fun `deleteSubtitle forwards the stream index and purges the local copy on success`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()

        viewModel.onEvent(EditorUiEvent.DeleteSubtitle(2))
        advanceUntilIdle()

        coVerify(exactly = 1) { editorRepository.deleteSubtitle(itemId, 2) }
        // The removed server stream is captured before the delete so the store
        // can attribute-match local copies saved before stream linkage.
        val expectedPurge: List<Triple<String, Int, MediaStream?>> =
            listOf(Triple(itemId, 2, subtitleStream))
        assertEquals(expectedPurge, subtitleStore.purgedCopies)
        // Initial load + the success-triggered reload.
        coVerify(exactly = 2) { editorRepository.getMediaDetail(itemId) }
        assertNull(viewModel.uiState.value.actionError)
    }

    @Test
    fun `deleteSubtitle failure surfaces error and skips the local purge`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        coEvery {
            editorRepository.deleteSubtitle(any(), any())
        } returns Result.failure(RuntimeException("delete boom"))

        viewModel.onEvent(EditorUiEvent.DeleteSubtitle(2))
        advanceUntilIdle()

        assertEquals("delete boom", viewModel.uiState.value.actionError)
        assertTrue(subtitleStore.purgedCopies.isEmpty())
        coVerify(exactly = 1) { editorRepository.getMediaDetail(itemId) }
    }

    @Test
    fun `searchRemoteSubtitles stores server results on success`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        val rows = listOf(
            RemoteSubtitleInfo(id = "remote-1", threeLetterISOLanguageName = "eng", name = "English SRT"),
        )
        coEvery { editorRepository.searchRemoteSubtitles(itemId, "eng") } returns Result.success(rows)

        viewModel.onEvent(EditorUiEvent.SearchRemoteSubtitles("eng"))
        advanceUntilIdle()

        assertEquals(rows, viewModel.uiState.value.remoteSubtitleResults)
        assertNull(viewModel.uiState.value.actionError)
    }

    @Test
    fun `searchRemoteSubtitles failure surfaces error`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        coEvery {
            editorRepository.searchRemoteSubtitles(any(), any())
        } returns Result.failure(RuntimeException("search boom"))

        viewModel.onEvent(EditorUiEvent.SearchRemoteSubtitles("eng"))
        advanceUntilIdle()

        assertEquals("search boom", viewModel.uiState.value.actionError)
        assertTrue(viewModel.uiState.value.remoteSubtitleResults.isEmpty())
    }

    @Test
    fun `downloadRemoteSubtitle success re-polls media detail for the new stream`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()

        viewModel.onEvent(EditorUiEvent.DownloadRemoteSubtitle("remote-1"))
        advanceUntilIdle()

        coVerify(exactly = 1) { editorRepository.downloadRemoteSubtitle(itemId, "remote-1") }
        coVerify(exactly = 2) { editorRepository.getMediaDetail(itemId) }
        assertNull(viewModel.uiState.value.actionError)
    }

    @Test
    fun `downloadRemoteSubtitle failure surfaces error`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        coEvery {
            editorRepository.downloadRemoteSubtitle(any(), any())
        } returns Result.failure(RuntimeException("download boom"))

        viewModel.onEvent(EditorUiEvent.DownloadRemoteSubtitle("remote-1"))
        advanceUntilIdle()

        assertEquals("download boom", viewModel.uiState.value.actionError)
        coVerify(exactly = 1) { editorRepository.getMediaDetail(itemId) }
    }

    @Test
    fun `loadConfiguredSubtitleProviders exposes the configured provider kinds`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadConfiguredSubtitleProviders)
        advanceUntilIdle()

        assertEquals(
            setOf(SubtitleProviderKind.JELLYFIN, SubtitleProviderKind.WYZIE),
            viewModel.uiState.value.configuredSubtitleProviders,
        )
    }

    @Test
    fun `searchAllSubtitleProviders fans out with the item query, streams partials, and drives the searching phase`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        viewModel.onEvent(EditorUiEvent.LoadConfiguredSubtitleProviders)
        advanceUntilIdle()

        val jellyfinRow = searchResult(SubtitleProviderKind.JELLYFIN, "jf-row")
        val wyzieRow = searchResult(SubtitleProviderKind.WYZIE, "wz-row")
        val partial = MergedSubtitleSearch(listOf(jellyfinRow), emptyMap())
        val final = MergedSubtitleSearch(
            listOf(jellyfinRow, wyzieRow),
            mapOf(SubtitleProviderKind.WYZIE to "wyzie quota exceeded"),
        )
        var searchingDuringRepositoryCall = false
        coEvery {
            subtitleProviderRepository.searchAllStreaming(any(), any(), any(), any())
        } coAnswers {
            // The VM raises the Searching phase before fanning out.
            searchingDuringRepositoryCall =
                viewModel.uiState.value.providerSubtitleSearchPhase is ProviderSubtitleSearchPhase.Searching
            arg<(MergedSubtitleSearch) -> Unit>(3)(partial)
            final
        }

        viewModel.onEvent(EditorUiEvent.SearchAllSubtitleProviders("eng"))
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(
            searchingDuringRepositoryCall,
            "Expected the Searching phase raised while the provider fan-out runs",
        )
        assertEquals(ProviderSubtitleSearchPhase.Idle, state.providerSubtitleSearchPhase)
        assertEquals(final.results, state.providerSubtitleResults)
        assertEquals(final.errors, state.providerSubtitleErrors)
        assertEquals(
            setOf(SubtitleProviderKind.JELLYFIN, SubtitleProviderKind.WYZIE),
            state.configuredSubtitleProviders,
        )
        // The query derives from the item's provider ids, with the UI language
        // appended by the VM (SubtitleProviderIds.buildQuery leaves it empty).
        val querySlot = slot<SubtitleQuery>()
        coVerify(exactly = 1) {
            subtitleProviderRepository.searchAllStreaming(capture(querySlot), itemId, "eng", any())
        }
        assertEquals(550, querySlot.captured.tmdbId)
        assertEquals(listOf("eng"), querySlot.captured.languages)
    }

    @Test
    fun `searchAllSubtitleProviders without loaded media does not query providers`() = runTest {
        viewModel.onEvent(EditorUiEvent.SearchAllSubtitleProviders("eng"))
        advanceUntilIdle()

        coVerify(exactly = 0) { subtitleProviderRepository.searchAllStreaming(any(), any(), any(), any()) }
        assertEquals(ProviderSubtitleSearchPhase.Idle, viewModel.uiState.value.providerSubtitleSearchPhase)
    }

    @Test
    fun `downloadProviderSubtitle saves an external subtitle durably and uploads it to the server`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        val bytes = byteArrayOf(1, 2, 3, 4)
        val file = SubtitleFile(bytes, fileName = "ext.srt", format = "srt", language = "eng")
        val row = searchResult(SubtitleProviderKind.WYZIE, "wz-1")
        var downloadingDuringRepositoryCall = false
        coEvery { subtitleProviderRepository.downloadExternal(row) } coAnswers {
            downloadingDuringRepositoryCall =
                viewModel.uiState.value.providerSubtitleDownloadPhase is ProviderSubtitleDownloadPhase.Downloading
            Result.success(file)
        }

        viewModel.onEvent(EditorUiEvent.DownloadProviderSubtitle(row))
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(downloadingDuringRepositoryCall, "Expected the Downloading phase raised during the provider download")
        assertEquals(ProviderSubtitleDownloadPhase.Idle, state.providerSubtitleDownloadPhase)
        assertNull(state.actionError)
        assertEquals(1, subtitleStore.savedSubtitles.size)
        assertEquals(itemId, subtitleStore.attributedItemIds.single())
        coVerify(exactly = 1) {
            editorRepository.uploadSubtitle(
                itemId,
                Base64.getEncoder().encodeToString(bytes),
                "ext.srt",
                "eng",
                false,
                false,
            )
        }
        // Initial load + the upload-success reload.
        coVerify(exactly = 2) { editorRepository.getMediaDetail(itemId) }
    }

    @Test
    fun `downloadProviderSubtitle reports device-only save when the server upload fails`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        val file = SubtitleFile(byteArrayOf(9), fileName = "ext.srt", format = "srt", language = "eng")
        val row = searchResult(SubtitleProviderKind.WYZIE, "wz-2")
        coEvery { subtitleProviderRepository.downloadExternal(row) } returns Result.success(file)
        coEvery {
            editorRepository.uploadSubtitle(any(), any(), any(), any(), any(), any())
        } returns Result.failure(RuntimeException("server offline"))

        viewModel.onEvent(EditorUiEvent.DownloadProviderSubtitle(row))
        advanceUntilIdle()

        // Best-effort upload: the durable local copy backs the subtitle, so the
        // failure is an info note rather than the raw error.
        assertEquals("Saved to device only: server offline", viewModel.uiState.value.actionError)
        assertEquals(ProviderSubtitleDownloadPhase.Idle, viewModel.uiState.value.providerSubtitleDownloadPhase)
        assertTrue(subtitleStore.attributedItemIds.isEmpty())
        coVerify(exactly = 1) { editorRepository.getMediaDetail(itemId) }
    }

    @Test
    fun `downloadProviderSubtitle surfaces provider download failures`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        val row = searchResult(SubtitleProviderKind.OPENSUBTITLES, "os-1")
        coEvery {
            subtitleProviderRepository.downloadExternal(row)
        } returns Result.failure(IllegalStateException("provider down"))

        viewModel.onEvent(EditorUiEvent.DownloadProviderSubtitle(row))
        advanceUntilIdle()

        assertEquals("provider down", viewModel.uiState.value.actionError)
        assertEquals(ProviderSubtitleDownloadPhase.Idle, viewModel.uiState.value.providerSubtitleDownloadPhase)
        assertTrue(subtitleStore.savedSubtitles.isEmpty())
        coVerify(exactly = 0) { editorRepository.uploadSubtitle(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `downloadProviderSubtitle routes Jellyfin rows through the server download path`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()
        val row = SubtitleSearchResult(
            provider = SubtitleProviderKind.JELLYFIN,
            id = "jf-1",
            language = "eng",
            displayName = "Server row",
            jellyfinInfo = RemoteSubtitleInfo(id = "jf-1"),
        )

        viewModel.onEvent(EditorUiEvent.DownloadProviderSubtitle(row))
        advanceUntilIdle()

        coVerify(exactly = 1) { editorRepository.downloadRemoteSubtitle(itemId, "jf-1") }
        coVerify(exactly = 0) { subtitleProviderRepository.downloadExternal(any()) }
        assertNotNull(viewModel.uiState.value.mediaDetail)
    }

    @Test
    fun `loadConfiguredSubtitleProviders failure surfaces on actionError instead of escaping the launch uncaught`() = runTest {
        every {
            subtitleProviderRepository.configuredProviders()
        } returns flow { throw RuntimeException("cfg boom") }

        viewModel.onEvent(EditorUiEvent.LoadConfiguredSubtitleProviders)
        advanceUntilIdle()

        assertEquals("cfg boom", viewModel.uiState.value.actionError)
        assertTrue(viewModel.uiState.value.configuredSubtitleProviders.isEmpty())
    }

    @Test
    fun `a superseded search does not overwrite the newer search results or phase`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()

        val staleGate = CompletableDeferred<Unit>()
        val freshGate = CompletableDeferred<Unit>()
        val staleRow = searchResult(SubtitleProviderKind.WYZIE, "stale-row")
        val freshRow = searchResult(SubtitleProviderKind.WYZIE, "fresh-row")
        val stalePartial = MergedSubtitleSearch(listOf(staleRow), emptyMap())
        val staleFinal = MergedSubtitleSearch(listOf(staleRow), mapOf(SubtitleProviderKind.WYZIE to "stale err"))
        val freshFinal = MergedSubtitleSearch(listOf(freshRow), emptyMap())
        coEvery {
            subtitleProviderRepository.searchAllStreaming(any(), any(), any(), any())
        } coAnswers {
            val onPartial = arg<(MergedSubtitleSearch) -> Unit>(3)
            when (arg<String>(2)) {
                "eng" -> {
                    // Non-cooperative stale fan-out: completes despite the
                    // supersession cancel, then tries to land its partials.
                    withContext(NonCancellable) { staleGate.await() }
                    onPartial(stalePartial)
                    staleFinal
                }
                else -> {
                    freshGate.await()
                    onPartial(freshFinal)
                    freshFinal
                }
            }
        }

        viewModel.onEvent(EditorUiEvent.SearchAllSubtitleProviders("eng"))
        runCurrent()
        assertEquals(ProviderSubtitleSearchPhase.Searching, viewModel.uiState.value.providerSubtitleSearchPhase)

        // The newer search cancels the older job and owns the phase.
        viewModel.onEvent(EditorUiEvent.SearchAllSubtitleProviders("ger"))
        runCurrent()
        assertEquals(ProviderSubtitleSearchPhase.Searching, viewModel.uiState.value.providerSubtitleSearchPhase)

        // The stale fan-out finishes anyway: its partial write is guarded
        // out and its finally must not settle the fresh search's phase.
        staleGate.complete(Unit)
        runCurrent()
        assertEquals(ProviderSubtitleSearchPhase.Searching, viewModel.uiState.value.providerSubtitleSearchPhase)
        assertTrue(
            viewModel.uiState.value.providerSubtitleResults.isEmpty(),
            "the superseded search's partials must not land after cancel",
        )

        freshGate.complete(Unit)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(ProviderSubtitleSearchPhase.Idle, state.providerSubtitleSearchPhase)
        assertEquals(freshFinal.results, state.providerSubtitleResults)
        assertEquals(freshFinal.errors, state.providerSubtitleErrors)
    }

    @Test
    fun `a mutation dispatched while Searching still runs`() = runTest {
        // Pinned: controls stay ENABLED while the search spinner is up, and
        // the folded runMutation handlers carry no loading guard — a
        // delete dispatched mid-search executes (and does not disturb the
        // search phase).
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()

        val gate = CompletableDeferred<Unit>()
        val row = searchResult(SubtitleProviderKind.WYZIE, "slow-row")
        coEvery {
            subtitleProviderRepository.searchAllStreaming(any(), any(), any(), any())
        } coAnswers {
            gate.await()
            MergedSubtitleSearch(listOf(row), emptyMap())
        }

        viewModel.onEvent(EditorUiEvent.SearchAllSubtitleProviders("eng"))
        runCurrent()
        assertEquals(ProviderSubtitleSearchPhase.Searching, viewModel.uiState.value.providerSubtitleSearchPhase)

        viewModel.onEvent(EditorUiEvent.DeleteSubtitle(2))
        advanceUntilIdle()

        coVerify(exactly = 1) { editorRepository.deleteSubtitle(itemId, 2) }
        assertEquals(ProviderSubtitleSearchPhase.Searching, viewModel.uiState.value.providerSubtitleSearchPhase)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(ProviderSubtitleSearchPhase.Idle, viewModel.uiState.value.providerSubtitleSearchPhase)
    }

    @Test
    fun `search throw settles the Searching phase instead of stranding it`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()

        val row = searchResult(SubtitleProviderKind.WYZIE, "partial-row")
        coEvery {
            subtitleProviderRepository.searchAllStreaming(any(), any(), any(), any())
        } coAnswers {
            arg<(MergedSubtitleSearch) -> Unit>(3)(MergedSubtitleSearch(listOf(row), emptyMap()))
            throw RuntimeException("fanout boom")
        }

        viewModel.onEvent(EditorUiEvent.SearchAllSubtitleProviders("eng"))
        advanceUntilIdle()

        // The finally settles the phase; already-streamed partials survive
        // (the throw replaces the final snapshot, not the streamed rows),
        // and the throw surfaces on the banner channel instead of escaping
        // the launch uncaught.
        assertEquals(ProviderSubtitleSearchPhase.Idle, viewModel.uiState.value.providerSubtitleSearchPhase)
        assertEquals(listOf(row), viewModel.uiState.value.providerSubtitleResults)
        assertEquals("fanout boom", viewModel.uiState.value.actionError)
    }

    @Test
    fun `download throw settles the Downloading phase instead of stranding it`() = runTest {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
        advanceUntilIdle()

        val row = searchResult(SubtitleProviderKind.WYZIE, "wz-throw")
        var downloadingDuringRepositoryCall = false
        coEvery { subtitleProviderRepository.downloadExternal(row) } coAnswers {
            downloadingDuringRepositoryCall =
                viewModel.uiState.value.providerSubtitleDownloadPhase is ProviderSubtitleDownloadPhase.Downloading
            throw RuntimeException("download boom")
        }

        viewModel.onEvent(EditorUiEvent.DownloadProviderSubtitle(row))
        advanceUntilIdle()

        assertTrue(downloadingDuringRepositoryCall, "Expected the Downloading phase raised during the provider download")
        assertEquals(ProviderSubtitleDownloadPhase.Idle, viewModel.uiState.value.providerSubtitleDownloadPhase)
        assertEquals("download boom", viewModel.uiState.value.actionError)
        assertTrue(subtitleStore.savedSubtitles.isEmpty())
    }
}

/**
 * Recording [EditorSubtitleStore] that captures the durable lifecycle calls the
 * editor makes (save / purge on server delete / attribution after upload) so
 * the tests can assert on them. The seam swap changed only the parameter
 * shape: the save bundle arrives as one [ProviderSubtitleSave] instead of the
 * StreamingSubtitleStore's flat arg list.
 */
private class RecordingSubtitleStore : EditorSubtitleStore {

    val savedSubtitles = mutableListOf<ProviderSubtitleSave>()
    val attributedItemIds = mutableListOf<String>()
    /** (itemId, deleted stream index, captured deleted stream) per purge. */
    val purgedCopies = mutableListOf<Triple<String, Int, MediaStream?>>()

    override suspend fun save(save: ProviderSubtitleSave) {
        savedSubtitles.add(save)
    }

    override suspend fun attributeUploaded(
        save: ProviderSubtitleSave,
        streamsAfterUpload: List<MediaStream>,
        preUploadExternalIndices: Set<Int>,
    ) {
        attributedItemIds.add(save.itemId)
    }

    override suspend fun purgeDeletedServerStreamCopies(itemId: String, index: Int, deletedStream: MediaStream?) {
        purgedCopies.add(Triple(itemId, index, deletedStream))
    }
}

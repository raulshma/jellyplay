package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.repository.ItemPlaybackPreferenceRepository
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineSlice
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineStore
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitleLanguageStore
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitleSlice
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaStreamSelection
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.TrackType
import com.raulshma.jellyplay.feature.player.video.engine.MediaEngine
import com.raulshma.jellyplay.feature.player.video.engine.MediaTrack
import com.raulshma.jellyplay.feature.player.video.state.ReadySubtitleHint
import com.raulshma.jellyplay.feature.player.video.state.TrackState
import io.mockk.every
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.BeforeTest
import kotlin.test.Test

/**
 * Tests for [TrackSelectionHelper] after state ownership moved into the helper:
 * the test surface is the helper's [TrackState] flow — no
 * [VideoPlayerUiState], no ViewModel. Server `mediaStreams` (session state the
 * helper only reads) enter through a plain variable captured by the
 * `getMediaStreams` lambda.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackSelectionHelperTest {

    private lateinit var engineStore: PlayerEngineStore
    private lateinit var subtitleStore: SubtitleLanguageStore
    private lateinit var engine: MediaEngine
    private lateinit var availableTracks: MutableStateFlow<List<MediaTrack>>
    private var mediaStreams: List<MediaStream> = emptyList()
    private lateinit var helper: TrackSelectionHelper

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @BeforeTest
    fun setUp() {
        engineStore = mockk(relaxed = true)
        subtitleStore = mockk(relaxed = true)
        every { engineStore.playerEngine } returns MutableStateFlow(PlayerEngineSlice())
        every { subtitleStore.subtitle } returns MutableStateFlow(SubtitleSlice())
        engine = mockk(relaxed = true)
        availableTracks = MutableStateFlow(emptyList())
        every { engine.availableTracks } returns availableTracks
        mediaStreams = emptyList()

        helper = TrackSelectionHelper(
            engineStore = engineStore,
            subtitleStore = subtitleStore,
            getEngine = { engine },
            getMediaStreams = { mediaStreams },
            getCurrentItemId = { "item1" },
            getCurrentSeriesId = { null },
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.DIRECT_PLAY },
            onReloadForStreamChange = { },
            playbackPreferenceResolver = noOpResolver(),
            scope = scope,
        )
    }

    /** A resolver backed by a mock repo that always resolves to null (inherit global). */
    private fun noOpResolver(): ItemPlaybackPreferenceResolver {
        val repo = mockk<ItemPlaybackPreferenceRepository>(relaxed = true)
        coEvery { repo.get(any(), any()) } returns null
        return ItemPlaybackPreferenceResolver(repo, { null }, { null }, scope)
    }

    /** A resolver that resolves to [pref] for the series scope. The Unconfined
     *  scope runs [ItemPlaybackPreferenceResolver.refresh] synchronously, so the
     *  cached value is set before this returns. */
    private fun resolverFor(pref: com.raulshma.jellyplay.core.model.ItemPlaybackPreference): ItemPlaybackPreferenceResolver {
        val repo = mockk<ItemPlaybackPreferenceRepository>(relaxed = true)
        coEvery { repo.get(any(), any()) } returns pref
        val resolver = ItemPlaybackPreferenceResolver(repo, { null }, { "series1" }, scope)
        resolver.refresh()
        return resolver
    }

    private fun makeHelper(
        getEngine: () -> MediaEngine? = { engine },
        getCurrentItemId: () -> String? = { "item1" },
        getCurrentSeriesId: () -> String? = { null },
        resolver: ItemPlaybackPreferenceResolver = noOpResolver(),
        getPlayMethod: () -> com.raulshma.jellyplay.core.model.PlayMethod =
            { com.raulshma.jellyplay.core.model.PlayMethod.DIRECT_PLAY },
        onReloadForStreamChange: (MediaStreamSelection) -> Unit = { },
        getRuleContentType: () -> com.raulshma.jellyplay.core.model.RuleContentType =
            { com.raulshma.jellyplay.core.model.RuleContentType.EPISODE },
        getRuleTitles: () -> List<String> = { listOf("Test Series", "Episode 1") },
        findReadySubtitleHint: (String) -> ReadySubtitleHint? = { null },
        onSubtitleSelectionChanged: () -> Unit = {},
    ) = TrackSelectionHelper(
        engineStore = engineStore,
        subtitleStore = subtitleStore,
        getEngine = getEngine,
        getMediaStreams = { mediaStreams },
        getCurrentItemId = getCurrentItemId,
        getCurrentSeriesId = getCurrentSeriesId,
        getPlayMethod = getPlayMethod,
        onReloadForStreamChange = onReloadForStreamChange,
        playbackPreferenceResolver = resolver,
        getRuleContentType = getRuleContentType,
        getRuleTitles = getRuleTitles,
        findReadySubtitleHint = findReadySubtitleHint,
        onSubtitleSelectionChanged = onSubtitleSelectionChanged,
        scope = scope,
    )

    @Test
    fun updateTracksFromEngine_noEngine_returnsEarly() {
        helper = makeHelper(getEngine = { null })
        helper.updateTracksFromEngine()
        assertTrue(helper.state.value.audioTracks.isEmpty())
    }

    @Test
    fun updateTracksFromEngine_emptyTracks_returnsDefaultAndOffOnly() {
        helper.updateTracksFromEngine()

        assertEquals(1, helper.state.value.audioTracks.size)
        assertEquals(helper.state.value.audioTracks[0].label, "Default")
        assertTrue(helper.state.value.audioTracks[0].isSelected)

        // NOTE: production uses "None" for the empty-subtitle placeholder and "Off" for the
        // populated-case header. This test pins the current empty-case behaviour.
        assertEquals(1, helper.state.value.subtitleTracks.size)
        assertEquals(helper.state.value.subtitleTracks[0].label, "None")
        assertTrue(helper.state.value.subtitleTracks[0].isSelected)
    }

    @Test
    fun updateTracksFromEngine_audioTracks_omitsSyntheticDefaultAndMarksEngineAutoSelected() {
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = true),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        val audio = helper.state.value.audioTracks
        assertEquals(2, audio.size) // No duplicate synthetic "Default" row when real tracks exist (#239)
        assertTrue(audio.none { it.index < 0 })
        assertTrue(audio[0].isSelected) // English auto-selected
        assertFalse(audio[1].isSelected)
    }

    @Test
    fun updateTracksFromEngine_audioWithDefaultBadge_showsDefaultOnlyOnRealTrack() {
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.AUDIO, language = "hin", displayTitle = "Hindi - aac", isDefault = true),
            MediaStream(index = 2, type = StreamType.AUDIO, language = "eng", displayTitle = "English - aac", isDefault = false),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "Hindi", "hin", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "English", "eng", TrackType.AUDIO, isSelected = true),
        )
        helper.updateTracksFromEngine()

        val audio = helper.state.value.audioTracks
        assertEquals(2, audio.size)
        assertEquals("Hindi - aac", audio[0].label)
        assertEquals(
            listOf(com.raulshma.jellyplay.feature.player.video.engine.TrackBadge.DEFAULT),
            audio[0].badges,
        )
        assertFalse(audio[0].isSelected)
        assertEquals("English - aac", audio[1].label)
        assertTrue(audio[1].isSelected)
    }

    @Test
    fun updateTracksFromEngine_subtitleTracks_prependsOff() {
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = true),
        )
        helper.updateTracksFromEngine()

        val subs = helper.state.value.subtitleTracks
        assertEquals(2, subs.size)
        assertEquals(subs[0].label, "Off")
        assertTrue(subs[1].isSelected)
    }

    @Test
    fun updateTracksFromEngine_directPlayEmptyEngineSubs_surfacesExternalServerStreams() {
        // #144 direct-play safety net: the side-load chain failed silently and
        // the engine published zero subtitle tracks, but the server lists an
        // external sub. The picker must surface it as a synthetic server row
        // (selecting one runs the selectServerTrack reload → re-side-load)
        // instead of a dead "None".
        mediaStreams = listOf(
            MediaStream(index = 3, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English", isExternal = true),
        )
        availableTracks.value = emptyList()
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.DIRECT_PLAY },
        )

        helper.updateTracksFromEngine()

        val subs = helper.state.value.subtitleTracks
        assertEquals(2, subs.size)
        assertEquals("Off", subs[0].label)
        val synthetic = subs[1]
        assertEquals(TrackSelectionHelper.SERVER_TRACK_INDEX_BASE + 3, synthetic.index)
        assertEquals("English", synthetic.label)
    }

    @Test
    fun updateTracksFromEngine_directPlayEmbeddedOnlyServerStreams_staysNone() {
        // Embedded streams are excluded from the fallback: buildExternalSubtitles
        // skips them on direct play (container demux owns them), so their rows
        // would be dead ends. Empty engine subs + embedded-only server list →
        // the "None" placeholder stays.
        mediaStreams = listOf(
            MediaStream(index = 3, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English", isExternal = false),
        )
        availableTracks.value = emptyList()
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.DIRECT_PLAY },
        )

        helper.updateTracksFromEngine()

        val subs = helper.state.value.subtitleTracks
        assertEquals(1, subs.size)
        assertEquals("None", subs[0].label)
    }

    @Test
    fun updateTracksFromEngine_directPlayWithEngineSubs_doesNotMergeServerStreams() {
        // The fallback is only for a fully-empty engine list: with engine sub
        // tracks present, direct play keeps the engine-tracks-only picker
        // (merging would duplicate container-demuxed/side-loaded tracks).
        mediaStreams = listOf(
            MediaStream(index = 3, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English", isExternal = true),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "Track 1", null, TrackType.SUBTITLE, isSelected = false),
        )
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.DIRECT_PLAY },
        )

        helper.updateTracksFromEngine()

        val subs = helper.state.value.subtitleTracks
        assertEquals(2, subs.size) // Off + the engine track only
        assertEquals("Track 1", subs[1].label)
    }

    @Test
    fun selectAudioTrack_positiveIndex_callsEngineSelectAndUpdatesState() {
        // Populate via the engine (English auto-selected by the "eng"
        // preference, Spanish unselected), then user-select Spanish.
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectAudioTrack(TrackOption(1, "Spanish", "spa", false))

        verify { engine.selectTrack(TrackType.AUDIO, 1) }
        assertFalse(helper.state.value.audioTracks[0].isSelected) // English
        assertTrue(helper.state.value.audioTracks[1].isSelected)   // Spanish
    }

    @Test
    fun selectAudioTrack_negativeIndex_clearsEngineOverrideAndHighlightsRealDefaultTrack() {
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.AUDIO, language = "hin", displayTitle = "Hindi - aac", isDefault = true),
            MediaStream(index = 2, type = StreamType.AUDIO, language = "eng", displayTitle = "English - aac", isDefault = false),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "Hindi", "hin", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "English", "eng", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectAudioTrack(TrackOption(-1, "Default", null, true))

        verify { engine.selectTrack(TrackType.AUDIO, -1) }
        assertTrue(helper.state.value.audioTracks[0].isSelected)  // Hindi [DEFAULT]
        assertFalse(helper.state.value.audioTracks[1].isSelected) // English
    }

    @Test
    fun selectAudioTrack_noEngine_returnsEarly() {
        helper = makeHelper(getEngine = { null })
        helper.selectAudioTrack(TrackOption(1, "Spanish", "spa", false))
        // No crash, no state change beyond initial
        assertTrue(helper.state.value.audioTracks.isEmpty())
    }

    @Test
    fun selectSubtitleTrack_positiveIndex_callsEngineSelectAndUpdatesState() {
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectSubtitleTrack(TrackOption(0, "English", "eng", false))

        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
        assertFalse(helper.state.value.subtitleTracks[0].isSelected) // Off
        assertTrue(helper.state.value.subtitleTracks[1].isSelected)  // English
    }

    @Test
    fun selectSubtitleTrack_negativeIndex_selectsOff() {
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectSubtitleTrack(TrackOption(-1, "Off", null, true))

        verify { engine.selectTrack(TrackType.SUBTITLE, -1) }
        assertTrue(helper.state.value.subtitleTracks[0].isSelected)
        assertFalse(helper.state.value.subtitleTracks[1].isSelected)
    }

    // ─── toggle-with-memory ─────────────────────────────────────────
    // ON→off remembers the active track; off→ON silently restores exactly
    // that track. The latch is session memory beside the other track state.

    @Test
    fun toggleSubtitles_onTurnsOff_andRemembersTheActiveTrack() {
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectSubtitleTrack(TrackOption(1, "Spanish", "spa", false))

        helper.toggleSubtitles()

        verify { engine.selectTrack(TrackType.SUBTITLE, -1) }
        assertTrue(helper.state.value.subtitleTracks[0].isSelected) // Off row
        assertFalse(helper.state.value.subtitleTracks[2].isSelected)
    }

    @Test
    fun toggleSubtitles_offTurnsOn_andRestoresExactlyTheRememberedTrack() {
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectSubtitleTrack(TrackOption(1, "Spanish", "spa", false))
        helper.toggleSubtitles() // off
        io.mockk.clearMocks(engine, answers = false, recordedCalls = true, childMocks = false,
            verificationMarks = false, exclusionRules = false)

        helper.toggleSubtitles() // on again

        // Exactly the remembered Spanish track — not the first track, not the
        // language-preference default.
        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
        assertTrue(helper.state.value.subtitleTracks[0].isSelected.not())
        assertTrue(helper.state.value.subtitleTracks[2].isSelected)
    }

    @Test
    fun toggleSubtitles_staleMemory_noOpsWhenTrackGone() {
        // The latch holds a track the current picker list no longer contains
        // (item switch / re-enumeration): pressing ON must not invent a
        // selection. (The "no memory at all" case is unreachable through the
        // public API — every non-Off selection, auto or manual, seeds the
        // latch — so the policy-level no-memory no-op is pinned in
        // SubtitleTogglePolicyTest.)
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine() // auto-selects English → latch = English
        helper.selectSubtitleTrack(TrackOption(-1, "Off", null, true)) // off

        availableTracks.value = listOf(
            mediaTrack(0, "Spanish", "spa", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        io.mockk.clearMocks(engine, answers = false, recordedCalls = true, childMocks = false,
            verificationMarks = false, exclusionRules = false)

        helper.toggleSubtitles() // on — memory points at English, list has Spanish only

        verify(exactly = 0) { engine.selectTrack(any(), any()) }
    }

    @Test
    fun toggleSubtitles_memorySurvivesTrackListRepublish_andResolvesByLabelWhenReindexed() {
        // The picker list re-publishes (bitrate/mode change) and the engine
        // renumbers: the remembered index is gone, but the same track is
        // resolvable by label+language and still restores.
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectSubtitleTrack(TrackOption(0, "English", "eng", false))
        helper.toggleSubtitles() // off, remembers index 0 "English"

        availableTracks.value = listOf(
            mediaTrack(7, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()

        helper.toggleSubtitles() // on

        verify { engine.selectTrack(TrackType.SUBTITLE, 7) }
    }

    @Test
    fun updateTracksFromEngine_preferredAudioLanguageMatches_autoSelects() {
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(preferredAudioLanguage = "spa"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.AUDIO, 1) }
    }

    @Test
    fun updateTracksFromEngine_noLanguageMatch_fallsBackToDefault() {
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(preferredAudioLanguage = "jpn"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.AUDIO, -1) }
    }

    @Test
    fun updateTracksFromEngine_pendingAudioIndex_selectsByIndex() {
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.AUDIO, displayTitle = "Spanish"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.setPendingStreams(MediaStreamSelection(audioStreamIndex = 1))
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.AUDIO, 1) }
    }

    @Test
    fun updateTracksFromEngine_pendingAudioNegativeOne_selectsDefault() {
        helper.setPendingStreams(MediaStreamSelection(audioStreamIndex = -1))
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.AUDIO, -1) }
    }

    @Test
    fun updateTracksFromEngine_storedSelectionByIndex_resolvesAndSelects() {
        every { engineStore.playerEngine } returns MutableStateFlow(
            PlayerEngineSlice(
                mediaStreamSelections = mapOf("item1" to MediaStreamSelection(audioStreamIndex = 1)),
            ),
        )
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.AUDIO, displayTitle = "Spanish"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.AUDIO, 1) }
    }

    @Test
    fun updateTracksFromEngine_subtitlesForcedOnly_selectsForcedStream() {
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(
                preferredSubtitleLanguage = "eng",
                subtitlesForcedOnly = true,
            ),
        )
        mediaStreams = listOf(
            MediaStream(index = 0, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English", isForced = true),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    @Test
    fun updateTracksFromEngine_reselectsPreviouslyChosenTrackIfBecameUnselected() {
        // First populate, then select track 1, then re-run with it unselected.
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectAudioTrack(TrackOption(1, "Spanish", "spa", false))

        // Now engine reports Spanish unselected; updateTracksFromEngine must re-select it.
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = true),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        // selectTrack(AUDIO, 1) must have been invoked at least once (initial select + reselect)
        verify(atLeast = 1) { engine.selectTrack(TrackType.AUDIO, 1) }
    }

    // ─── Regression: "subtitle flashes then resets" on offline playback ────────
    // Offline playback carries no server mediaStreams (empty). Before the fix,
    // every availableTracks emission re-ran the stored/preference resolution and
    // dropped a held selection back to "Off" because the label lookup against
    // empty streams failed. The held-guard skips that re-resolution.

    @Test
    fun updateTracksFromEngine_subtitleSelectionHeld_survivesReemissionWithEmptyStreams() {
        // Simulate offline: mediaStreams is empty.
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine() // auto-applies a preference selection
        helper.selectSubtitleTrack(TrackOption(0, "English", "eng", false))

        // Reset the mock call recorder; subsequent emissions must NOT flip to Off.
        io.mockk.clearMocks(engine, answers = false)

        helper.updateTracksFromEngine()

        // The held English selection survives — no call to select Off.
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, -1) }
        // The selection itself stays put.
        assertEquals(0, helper.state.value.subtitleTracks.first { it.isSelected }.index)
    }

    @Test
    fun selectSubtitleTrack_offlineUserOverride_persistsEngineIndex() {
        // Offline: empty mediaStreams. resolveMediaStreamIndex previously
        // returned null so the stored selection was lost. Now it persists the
        // engine positional index directly.
        every { engineStore.playerEngine } returns MutableStateFlow(PlayerEngineSlice())
        every { subtitleStore.subtitle } returns MutableStateFlow(SubtitleSlice())
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.selectSubtitleTrack(TrackOption(0, "English", "eng", false))

        // The persisted per-item selection should carry index 0 (engine index),
        // not null — plus the descriptor snapshot of the side-loaded sub.
        coVerify {
            engineStore.setMediaStreamSelection(
                itemId = "item1",
                selection = MediaStreamSelection(
                    audioStreamIndex = null,
                    subtitleStreamIndex = 0,
                    subtitleLabel = "English",
                    subtitleLanguage = "eng",
                ),
            )
        }
    }

    // ─── Offline subtitle restore via the "offline:${index}" id ──────────────
    //
    // The detail screen's local-subtitle selector writes the chosen
    // OfflineSubtitleEntry.index (== the original server stream index) into the
    // per-item subtitleStreamIndex. SessionSubtitleSources.loadOfflineSubtitles
    // stamps id == "offline:${index}" onto each side-loaded SubtitleSource,
    // and both ExoPlayer and mpv propagate that id into MediaTrack.id. The
    // restore path must resolve the stored index to that track — NOT to the
    // engine positional index, which is unrelated to the server index.

    @Test
    fun updateTracksFromEngine_offlineStoredIndex_resolvesByOfflineSubtitleId() {
        // Empty server mediaStreams (offline), stored subtitleStreamIndex = 2
        // (the original server stream index), and two side-loaded subs whose
        // ids encode their server indices. The restore path must pick the
        // offline:2 sub (engine index 1), not the positional-index match.
        every { engineStore.playerEngine } returns MutableStateFlow(
            PlayerEngineSlice(
                mediaStreamSelections = mapOf("item1" to MediaStreamSelection(subtitleStreamIndex = 2)),
            ),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false, id = "offline:0"),
            mediaTrack(1, "Spanish", "spa", TrackType.SUBTITLE, isSelected = false, id = "offline:2"),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
        assertEquals(1, helper.state.value.subtitleTracks.first { it.isSelected }.index)
    }

    @Test
    fun updateTracksFromEngine_offlinePendingIndex_resolvesByOfflineSubtitleId() {
        // Same outcome via the pending route-param path: a pending
        // subtitleStreamIndex threaded from MediaDetailScreen.onPlayClick for a
        // LOCAL origin must resolve to the offline:${pending} sub even with
        // empty server mediaStreams (which previously dropped it silently).
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false, id = "offline:0"),
            mediaTrack(1, "Spanish", "spa", TrackType.SUBTITLE, isSelected = false, id = "offline:2"),
        )
        helper.setPendingStreams(MediaStreamSelection(subtitleStreamIndex = 2))
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
    }

    @Test
    fun updateTracksFromEngine_offlineStoredIndex_fallsBackToPositionalWhenNoId() {
        // Legacy / engine that does not propagate the offline id: the restore
        // path must still fall back to the positional-index match so behaviour
        // does not regress for tracks without the "offline:${index}" id.
        every { engineStore.playerEngine } returns MutableStateFlow(
            PlayerEngineSlice(
                mediaStreamSelections = mapOf("item1" to MediaStreamSelection(subtitleStreamIndex = 0)),
            ),
        )
        availableTracks.value = listOf(
            // No offline: id — synthetic engine ids only.
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false, id = "mpv_sub_1"),
        )
        helper.updateTracksFromEngine()

        // Falls back to positional-index match (subIdx 0 == engine index 0).
        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    @Test
    fun updateTracksFromEngine_autoOffDoesNotLatch_allowsLaterSidecarSelection() {
        // First emission has no subtitle tracks yet (offline sidecar subs load
        // after the first track list). Auto-selection falls through to Off but
        // must NOT latch, so a later emission with a real track can still
        // resolve the language preference.
        availableTracks.value = emptyList()
        helper.updateTracksFromEngine()
        verify { engine.selectTrack(TrackType.SUBTITLE, -1) } // auto Off

        io.mockk.clearMocks(engine, answers = false)

        // Sidecar sub arrives: language matches the default "eng" preference.
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    @Test
    fun reset_clearsSelectedTrackId_soLanguageMatchDrivesNextSelection() {
        // preferredAudioLanguage defaults to "eng" when null; use a non-English-only track set so
        // no language match occurs, engine override clears (-1), and the lone real track stays highlighted.
        availableTracks.value = listOf(
            mediaTrack(0, "Espanol", "spa", TrackType.AUDIO, isSelected = true),
        )
        helper.selectAudioTrack(TrackOption(0, "Espanol", "spa", false))
        helper.reset()

        helper.updateTracksFromEngine()

        // No stored override (mock store is inert) and no "eng" match → engine default (-1),
        // real playing track (Espanol) remains highlighted without a duplicate Default row.
        verify { engine.selectTrack(TrackType.AUDIO, -1) }
        assertEquals(1, helper.state.value.audioTracks.size)
        assertTrue(helper.state.value.audioTracks[0].isSelected)
    }

    @Test
    fun setPendingStreams_storesIndicesForLaterConsumption() {
        helper.setPendingStreams(MediaStreamSelection(subtitleStreamIndex = 2, audioStreamIndex = 3))
        // Indices are consumed inside updateTracksFromEngine; verify no crash and state populated.
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()
        // Pending audio index 3 has no match → real track list populated cleanly without synthetic row
        assertEquals(1, helper.state.value.audioTracks.size)
    }

    @Test
    fun resetAudioSelection_clearsStoredAudioSelection_whenNoItemId_returnsEarly() {
        val noItemId = makeHelper(getCurrentItemId = { null })
        noItemId.resetAudioSelection() // should not throw
    }

    @Test
    fun updateTracksFromEngine_seriesSubtitleDisabled_forcesOffInsteadOfLanguageMatch() {
        // A "subtitles off" series preference must short-circuit the language
        // matcher: even though an "eng" subtitle track exists and the global
        // preferred subtitle language is "eng", the disabled intent wins and
        // Off is selected.
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(preferredSubtitleLanguage = "eng"),
        )
        helper = makeHelper(
            getCurrentSeriesId = { "series1" },
            resolver = resolverFor(
                com.raulshma.jellyplay.core.model.ItemPlaybackPreference(
                    scope = com.raulshma.jellyplay.core.model.PlaybackPrefScope.SERIES,
                    key = "series1",
                    subtitleDisabled = true,
                )
            ),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, -1) }
        // The English track must NOT have been selected by the matcher.
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    // ─── Item-switch semantics ─────────────────────────────────────────────────

    /**
     * Track state is per-item: resetForItem clears the picker lists and the
     * override/preference flags — the explicit form of the implicit reset the
     * former UiState rebuild performed (none of these fields were whitelisted).
     */
    @Test
    fun `resetForItem clears tracks and override flags`() {
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        helper.onStoredSelectionChanged(MediaStreamSelection(audioStreamIndex = 1, subtitleStreamIndex = 1))
        helper.onSeriesPreferenceResolved(
            com.raulshma.jellyplay.core.model.ItemPlaybackPreference(
                scope = com.raulshma.jellyplay.core.model.PlaybackPrefScope.SERIES,
                key = "series1",
                audioLanguage = "eng",
                subtitleDisabled = true,
                dialogueBoostStrength = com.raulshma.jellyplay.core.model.EffectStrength.HIGH,
            )
        )
        assertTrue(helper.state.value.audioTracks.isNotEmpty())
        assertTrue(helper.state.value.hasAudioOverride)
        assertTrue(helper.state.value.hasSeriesAudioPref)

        helper.resetForItem()

        assertEquals(TrackState(), helper.state.value)
    }

    /** The stored per-item override flags derive from the stored stream selection. */
    @Test
    fun `onStoredSelectionChanged reflects override flags`() {
        helper.onStoredSelectionChanged(null)
        assertFalse(helper.state.value.hasAudioOverride)
        assertFalse(helper.state.value.hasSubtitleOverride)

        helper.onStoredSelectionChanged(MediaStreamSelection(audioStreamIndex = 1))
        assertTrue(helper.state.value.hasAudioOverride)
        assertFalse(helper.state.value.hasSubtitleOverride)

        helper.onStoredSelectionChanged(MediaStreamSelection(audioStreamIndex = null, subtitleStreamIndex = 2))
        assertFalse(helper.state.value.hasAudioOverride)
        assertTrue(helper.state.value.hasSubtitleOverride)
    }

    /** The series-pref flags derive from the resolved series-scope preference. */
    @Test
    fun `onSeriesPreferenceResolved reflects series preference flags`() {
        helper.onSeriesPreferenceResolved(null)
        assertEquals(TrackState(), helper.state.value.copy(audioTracks = helper.state.value.audioTracks, subtitleTracks = helper.state.value.subtitleTracks))

        helper.onSeriesPreferenceResolved(
            com.raulshma.jellyplay.core.model.ItemPlaybackPreference(
                scope = com.raulshma.jellyplay.core.model.PlaybackPrefScope.SERIES,
                key = "series1",
                audioLanguage = "eng",
                subtitleDisabled = true,
                dialogueBoostStrength = com.raulshma.jellyplay.core.model.EffectStrength.HIGH,
            )
        )
        val s = helper.state.value
        assertTrue(s.hasSeriesAudioPref)
        assertTrue(s.hasSeriesSubtitlePref)
        assertTrue(s.hasSeriesSubtitleOffPref)
        assertTrue(s.hasSeriesDialogueBoostPref)

        // Item-scope preferences are NOT series prefs.
        helper.onSeriesPreferenceResolved(
            com.raulshma.jellyplay.core.model.ItemPlaybackPreference(
                scope = com.raulshma.jellyplay.core.model.PlaybackPrefScope.ITEM,
                key = "item1",
                audioLanguage = "eng",
            )
        )
        assertFalse(helper.state.value.hasSeriesAudioPref)
    }

    // ─── Regression: force-transcode drops the subtitle selection ─────────────
    //
    // On a transcode the HLS manifest carries no subtitles: the side-loaded
    // engine track only appears on a LATER availableTracks emission. Before the
    // fix, the ladder's first (empty-tracks) run resolved the stored selection
    // to the synthetic server track (label == displayTitle), latched the
    // held-selection guard against it, and no engine track was ever selected —
    // the subtitle never showed. The auto path must no-op on synthetic picks so
    // the next emission re-resolves against the real side-loaded track (via the
    // "external:{index}" id stamped by buildExternalSubtitles).

    @Test
    fun updateTracksFromEngine_transcodeStoredSelection_waitsForSideLoadedTrack() {
        every { engineStore.playerEngine } returns MutableStateFlow(
            PlayerEngineSlice(
                mediaStreamSelections = mapOf("item1" to MediaStreamSelection(subtitleStreamIndex = 3)),
            ),
        )
        mediaStreams = listOf(
            MediaStream(index = 3, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English - Ass"),
        )
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.TRANSCODE },
        )

        // First emission: side-load not materialized yet — only the synthetic
        // server track exists. Nothing may be selected (a synthetic pick
        // selects no engine track), and Off must not be forced either.
        availableTracks.value = emptyList()
        helper.updateTracksFromEngine()
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, any()) }

        // Second emission: the side-loaded ASS arrives with its
        // "external:{server index}" id — the stored selection resolves to it.
        availableTracks.value = listOf(
            mediaTrack(0, "English - Ass", "eng", TrackType.SUBTITLE, isSelected = false, id = "external:3"),
        )
        helper.updateTracksFromEngine()
        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
        assertEquals(0, helper.state.value.subtitleTracks.first { it.isSelected }.index)
    }

    @Test
    fun selectSubtitleTrack_serverTrack_autoPath_isNoOp() {
        var reloadedSub: Int? = null
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.TRANSCODE },
            onReloadForStreamChange = { selection -> reloadedSub = selection.subtitleStreamIndex },
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English - Ass", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        io.mockk.clearMocks(engine, answers = false)

        // The ladder path (isUserOverride=false) hitting a synthetic server
        // track: no engine selection, no reload, no persistence.
        helper.selectSubtitleTrack(TrackOption(100_003, "English - Ass", "eng", false), isUserOverride = false)
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, any()) }
        assertNull(reloadedSub)
        coVerify(exactly = 0) { engineStore.setMediaStreamSelection(any(), any(), any()) }
    }

    @Test
    fun selectSubtitleTrack_serverTrack_userPick_reloadsAndPersists() {
        var reloadedSub: Int? = null
        mediaStreams = listOf(
            MediaStream(index = 3, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English - Ass"),
        )
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.TRANSCODE },
            onReloadForStreamChange = { selection -> reloadedSub = selection.subtitleStreamIndex },
        )
        availableTracks.value = listOf(
            // Label/language deliberately unlike the server stream so the
            // synthetic picker row survives mergeServerStreams' label dedup.
            mediaTrack(0, "Track 1", null, TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()

        helper.selectSubtitleTrack(TrackOption(100_003, "English - Ass", "eng", false), isUserOverride = true)

        // User picks act: session re-POST with the chosen stream index, and the
        // pick persists (with its descriptor snapshot) so the post-reload
        // ladder can revalidate and restore it on the re-side-loaded track.
        assertEquals(3, reloadedSub)
        coVerify {
            engineStore.setMediaStreamSelection(
                itemId = "item1",
                selection = MediaStreamSelection(
                    audioStreamIndex = null,
                    subtitleStreamIndex = 3,
                    subtitleLabel = "English - Ass",
                    subtitleLanguage = "eng",
                ),
            )
        }
        // The picker row shows the optimistic selection.
        assertTrue(helper.state.value.subtitleTracks.first { it.index == 100_003 }.isSelected)
    }

    @Test
    fun selectAudioTrack_serverTrack_userPick_reloadsAndPersists() {
        var reloadedAudio: Int? = null
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.AUDIO, language = "spa", displayTitle = "Spanish"),
        )
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.TRANSCODE },
            onReloadForStreamChange = { selection -> reloadedAudio = selection.audioStreamIndex },
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        helper.selectAudioTrack(TrackOption(100_001, "Spanish", "spa", false), isUserOverride = true)

        assertEquals(1, reloadedAudio)
        coVerify {
            engineStore.setMediaStreamSelection(
                itemId = "item1",
                selection = MediaStreamSelection(
                    audioStreamIndex = 1,
                    subtitleStreamIndex = null,
                    audioLabel = "Spanish",
                    audioLanguage = "spa",
                ),
            )
        }
    }

    @Test
    fun onEngineRecreated_clearsHeldSelection_allowsLadderReResolution() {
        // A held selection survives the engine swap only as a stale engine
        // index: onEngineRecreated drops it so the stored server-stream
        // selection re-resolves on the replacement engine's emissions.
        every { engineStore.playerEngine } returns MutableStateFlow(
            PlayerEngineSlice(
                mediaStreamSelections = mapOf("item1" to MediaStreamSelection(subtitleStreamIndex = 3)),
            ),
        )
        mediaStreams = listOf(
            MediaStream(index = 3, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English - Ass"),
        )
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.TRANSCODE },
        )

        availableTracks.value = listOf(
            mediaTrack(0, "English - Ass", "eng", TrackType.SUBTITLE, isSelected = false, id = "external:3"),
        )
        helper.updateTracksFromEngine()
        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }

        // Engine re-created (mode/quality/stream reload): held state dropped…
        helper.onEngineRecreated()

        // …so the next emission re-applies the stored selection instead of
        // being blocked by the guard.
        io.mockk.clearMocks(engine, answers = false)
        availableTracks.value = listOf(
            mediaTrack(1, "English - Ass", "eng", TrackType.SUBTITLE, isSelected = false, id = "external:3"),
        )
        helper.updateTracksFromEngine()
        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
    }

    // ─── Post-download pending selection ─────────────────────────────────────
    //
    // After an in-player subtitle download the side-load lands asynchronously:
    // the picker list does not contain the new track yet when the download
    // completes. requestSubtitleSelection arms a one-shot intent that resolves
    // immediately when possible, otherwise on the first later emission that
    // carries the track.

    @Test
    fun requestSubtitleSelection_resolvesImmediatelyWhenTrackPresent() {
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
            mediaTrack(1, "Downloaded", "ger", TrackType.SUBTITLE, isSelected = false, id = "external:7"),
        )
        helper.updateTracksFromEngine()
        io.mockk.clearMocks(engine, answers = false)

        helper.requestSubtitleSelection(ReadySubtitleHint(trackId = "external:7", serverStreamIndex = 7))

        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
        assertEquals(1, helper.state.value.subtitleTracks.first { it.isSelected }.index)
    }

    @Test
    fun localPickReplacesHeldSubtitleWithoutPersistingItsEngineIndex() {
        val embedded = mediaTrack(1, "English", "eng", TrackType.SUBTITLE, isSelected = true)
        availableTracks.value = listOf(embedded)
        helper.updateTracksFromEngine()
        helper.selectSubtitleTrack(helper.state.value.subtitleTracks.first { it.index == 1 })
        io.mockk.clearMocks(engineStore, answers = false)

        val id = localSubtitleTrackId(42)
        helper.requestSubtitleSelection(ReadySubtitleHint(trackId = id))
        availableTracks.value = listOf(
            embedded.copy(isSelected = false),
            mediaTrack(3, "Picked", null, TrackType.SUBTITLE, isSelected = true, id = id),
        )
        helper.updateTracksFromEngine()
        helper.updateTracksFromEngine()

        assertEquals(id, helper.state.value.subtitleTracks.single { it.isSelected }.id)
        verify { engine.selectTrack(TrackType.SUBTITLE, 3) }
        coVerify(exactly = 0) { engineStore.setMediaStreamSelection(any(), any(), any()) }
    }

    @Test
    fun requestSubtitleSelection_defersUntilTrackSurfaces() {
        availableTracks.value = emptyList()
        helper.updateTracksFromEngine()
        helper.requestSubtitleSelection(ReadySubtitleHint(trackId = "external:7", serverStreamIndex = 7))
        // The armed intent must not have resolved against the empty list (any
        // selectTrack calls so far are the ladder's own auto-Off).
        io.mockk.clearMocks(engine, answers = false)

        // The side-loaded track arrives on a later emission.
        availableTracks.value = listOf(
            mediaTrack(0, "Downloaded", "ger", TrackType.SUBTITLE, isSelected = false, id = "external:7"),
        )
        helper.updateTracksFromEngine()

        // The pending intent consumed this emission and activated the track…
        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
        // …overriding the ladder's language-miss fallback to Off.
        assertFalse(helper.state.value.subtitleTracks.first { it.index < 0 }.isSelected)
        assertEquals(0, helper.state.value.subtitleTracks.first { it.isSelected }.index)
    }

    @Test
    fun findSubtitleOptionFor_matchesSyntheticTranscodeRowByServerIndex() {
        // Transcode: the new stream is not in the manifest; mergeServerStreams
        // surfaces it as a synthetic row (SERVER_TRACK_INDEX_BASE + stream index).
        mediaStreams = listOf(
            MediaStream(index = 5, type = StreamType.SUBTITLE, language = "ger", displayTitle = "German"),
        )
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.TRANSCODE },
        )
        availableTracks.value = emptyList()
        helper.updateTracksFromEngine()

        val option = helper.findSubtitleOptionFor(ReadySubtitleHint(trackId = "external:5", serverStreamIndex = 5))

        assertEquals(100_005, option?.index)
    }

    @Test
    fun findSubtitleOptionFor_allowSyntheticRowFalse_skipsSyntheticRow() {
        // The auto-armed post-download intent must wait for the real
        // side-loaded track; only an explicit user pick may take the
        // synthetic row (whose selection triggers a session reload).
        mediaStreams = listOf(
            MediaStream(index = 5, type = StreamType.SUBTITLE, language = "ger", displayTitle = "German"),
        )
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.TRANSCODE },
        )
        availableTracks.value = emptyList()
        helper.updateTracksFromEngine()

        val option = helper.findSubtitleOptionFor(
            ReadySubtitleHint(trackId = "external:5", serverStreamIndex = 5),
            allowSyntheticRow = false,
        )

        assertNull(option)
    }

    @Test
    fun requestSubtitleSelection_doesNotConsumeSyntheticTranscodeRow() {
        // Regression pin: consuming the synthetic row from the AUTO intent
        // used to fire onReloadForStreamChange — an unrequested mid-playback
        // session reload merely from completing a download.
        var reloads = 0
        mediaStreams = listOf(
            MediaStream(index = 5, type = StreamType.SUBTITLE, language = "ger", displayTitle = "German"),
        )
        helper = makeHelper(
            getPlayMethod = { com.raulshma.jellyplay.core.model.PlayMethod.TRANSCODE },
            onReloadForStreamChange = { reloads++ },
        )
        availableTracks.value = emptyList()
        helper.updateTracksFromEngine()

        helper.requestSubtitleSelection(ReadySubtitleHint(trackId = "external:5", serverStreamIndex = 5))
        repeat(3) { helper.updateTracksFromEngine() }

        assertEquals(0, reloads)
        // No picker row beyond Off is selected — the side-load simply hasn't landed.
        assertTrue(helper.state.value.subtitleTracks.none { it.isSelected && it.index >= 0 })
    }

    @Test
    fun requestSubtitleSelection_givesUpAfterAttemptCap() {
        availableTracks.value = emptyList()
        helper.updateTracksFromEngine()
        helper.requestSubtitleSelection(ReadySubtitleHint(trackId = "external:9"))

        // More emissions than the cap: each consumes an attempt until the
        // budget is exhausted and the intent drops.
        repeat(TrackSelectionHelper.PENDING_SERVER_SUBTITLE_MAX_ATTEMPTS + 3) {
            helper.updateTracksFromEngine()
        }
        io.mockk.clearMocks(engine, answers = false)

        // Even when the track finally arrives, no hijacking selection happens.
        availableTracks.value = listOf(
            mediaTrack(0, "Late", "ger", TrackType.SUBTITLE, isSelected = false, id = "external:9"),
        )
        helper.updateTracksFromEngine()

        // Only the ladder's own auto-Off ran; the dropped intent did not select.
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    // ─── Downloaded-subtitle "Use" verdicts ──────────────────────────────────
    //
    // The downloaded-subtitle sheet row's "Use" action resolves IN the hub
    // (useDownloadedSubtitle): the three verdicts of UseDownloadedVerdict —
    // not-ready, armed-pending (the SAME pending-arming effect as
    // requestSubtitleSelection), and selected (the SAME sheet-pick selection
    // chain + the cue-preview poke).

    @Test
    fun useDownloadedSubtitle_noReadyHint_returnsNotReady() {
        helper = makeHelper(findReadySubtitleHint = { null })
        availableTracks.value = listOf(
            mediaTrack(1, "Downloaded", "ger", TrackType.SUBTITLE, isSelected = false, id = "external:7"),
        )
        helper.updateTracksFromEngine()
        io.mockk.clearMocks(engine, answers = false)

        val verdict = helper.useDownloadedSubtitle("row-1")

        assertTrue(verdict is UseDownloadedVerdict.NotReady)
        assertEquals("Subtitle not active yet — please try again shortly", verdict.userMessage)
        assertNull(verdict.resolved)
        // Nothing was armed and nothing selected: no engine pick ran.
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, any()) }
    }

    @Test
    fun useDownloadedSubtitle_hintWithoutPickerRow_armsThePendingSelection() {
        availableTracks.value = emptyList()
        helper = makeHelper(
            findReadySubtitleHint = { ReadySubtitleHint(trackId = "external:7", serverStreamIndex = 7) },
        )
        helper.updateTracksFromEngine()
        io.mockk.clearMocks(engine, answers = false)

        val verdict = helper.useDownloadedSubtitle("row-1")

        assertTrue(verdict is UseDownloadedVerdict.ArmedPending)
        assertEquals("Subtitle still loading — it will be selected automatically", verdict.userMessage)
        assertNull(verdict.resolved)
        assertEquals(
            ReadySubtitleHint(trackId = "external:7", serverStreamIndex = 7),
            (verdict as UseDownloadedVerdict.ArmedPending).armedHint,
        )
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, any()) }

        // The arming effect: when the side-load lands on a later emission, the
        // armed intent consumed it and activated the track (the same
        // requestSubtitleSelection semantics, not a dead verdict).
        availableTracks.value = listOf(
            mediaTrack(0, "Downloaded", "ger", TrackType.SUBTITLE, isSelected = false, id = "external:7"),
        )
        helper.updateTracksFromEngine()
        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
        assertEquals(0, helper.state.value.subtitleTracks.first { it.isSelected }.index)
    }

    @Test
    fun useDownloadedSubtitle_rowResolved_runsTheSheetPickChain_andPokesThePreview() {
        availableTracks.value = listOf(
            mediaTrack(1, "Downloaded", "ger", TrackType.SUBTITLE, isSelected = false, id = "external:7"),
        )
        var previewPokes = 0
        helper = makeHelper(
            findReadySubtitleHint = { ReadySubtitleHint(trackId = "external:7", serverStreamIndex = 7) },
            onSubtitleSelectionChanged = { previewPokes++ },
        )
        helper.updateTracksFromEngine()
        io.mockk.clearMocks(engine, answers = false)

        val verdict = helper.useDownloadedSubtitle("row-1")

        assertTrue(verdict is UseDownloadedVerdict.Selected)
        assertEquals("Subtitle selected", verdict.userMessage)
        assertEquals(1, verdict.resolved?.index)
        // The SAME selection chain a sheet pick runs: the engine select…
        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
        // …the picker row's selected flag…
        assertEquals(1, helper.state.value.subtitleTracks.first { it.isSelected }.index)
        // …and the cue-preview poke (the same one a toggle/sheet pick carries).
        assertEquals(1, previewPokes)
    }

    private fun mediaTrack(
        index: Int,
        label: String,
        language: String?,
        type: TrackType,
        isSelected: Boolean,
        id: String = "$index",
    ) = MediaTrack(
        id = id,
        index = index,
        label = label,
        language = language,
        isSelected = isSelected,
        type = type,
    )

    // ─── The rule-engine rung in the restore ladder ────────────────────
    //
    // Rung order under test: per-item/series manual preference > rule engine >
    // global preferred language; the explicit-off intent outranks everything.

    /** Installs [rules] as the persisted rule set on the subtitle store. */
    private fun withRules(rules: com.raulshma.jellyplay.core.model.LanguageRuleSet) {
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(languageRules = rules),
        )
    }

    @Test
    fun updateTracksFromEngine_dubbedAllPreset_subsOffAndDubbedAudioForEpisodes() {
        // Global preference says English subs; the DUBBED_ALL preset outranks it.
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(
                preferredSubtitleLanguage = "eng",
                languageRules = com.raulshma.jellyplay.core.model.LanguageRuleSet(
                    preset = com.raulshma.jellyplay.core.model.TrackSelectionPreset.DUBBED_ALL,
                    audioLanguages = listOf("ger"),
                ),
            ),
        )
        helper = makeHelper()
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.AUDIO, language = "jpn", displayTitle = "Japanese"),
            MediaStream(index = 2, type = StreamType.AUDIO, language = "ger", displayTitle = "German"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "Japanese", "jpn", TrackType.AUDIO, isSelected = false, id = "a0").copy(streamIndex = 1),
            mediaTrack(1, "German", "ger", TrackType.AUDIO, isSelected = false, id = "a1").copy(streamIndex = 2),
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false, id = "s0"),
        )
        helper.updateTracksFromEngine()

        // Dubbed audio selected; English subs forced Off despite the global preference.
        verify { engine.selectTrack(TrackType.AUDIO, 1) }
        verify { engine.selectTrack(TrackType.SUBTITLE, -1) }
    }

    @Test
    fun updateTracksFromEngine_ruleLanguage_outranksGlobalPreferredLanguage() {
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(
                preferredSubtitleLanguage = "eng",
                languageRules = com.raulshma.jellyplay.core.model.LanguageRuleSet(
                    preset = com.raulshma.jellyplay.core.model.TrackSelectionPreset.CUSTOM,
                    subtitleLanguages = listOf("jpn"),
                ),
            ),
        )
        helper = makeHelper()
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
            mediaTrack(1, "Japanese", "jpn", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
    }

    @Test
    fun updateTracksFromEngine_seriesManualPreference_outranksRule() {
        // Series pinned to Spanish audio; the rule set wants Japanese.
        withRules(
            com.raulshma.jellyplay.core.model.LanguageRuleSet(
                preset = com.raulshma.jellyplay.core.model.TrackSelectionPreset.CUSTOM,
                audioLanguages = listOf("jpn"),
            ),
        )
        helper = makeHelper(
            resolver = resolverFor(
                com.raulshma.jellyplay.core.model.ItemPlaybackPreference(
                    scope = com.raulshma.jellyplay.core.model.PlaybackPrefScope.SERIES,
                    key = "series1",
                    audioLanguage = "spa",
                )
            ),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "Japanese", "jpn", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.AUDIO, 1) }
        verify(exactly = 0) { engine.selectTrack(TrackType.AUDIO, 0) }
    }

    @Test
    fun updateTracksFromEngine_seriesDisabled_outranksRuleAndGlobalPreferred() {
        // The explicit series-level "subtitles off" intent is
        // not outranked by the global preferred-language rung NOR by the
        // rules wanting subtitles.
        withRules(
            com.raulshma.jellyplay.core.model.LanguageRuleSet(
                preset = com.raulshma.jellyplay.core.model.TrackSelectionPreset.SUBBED_ALL,
                subtitleLanguages = listOf("eng"),
            ),
        )
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(
                preferredSubtitleLanguage = "eng",
                languageRules = com.raulshma.jellyplay.core.model.LanguageRuleSet(
                    preset = com.raulshma.jellyplay.core.model.TrackSelectionPreset.SUBBED_ALL,
                    subtitleLanguages = listOf("eng"),
                ),
            ),
        )
        helper = makeHelper(
            getCurrentSeriesId = { "series1" },
            resolver = resolverFor(
                com.raulshma.jellyplay.core.model.ItemPlaybackPreference(
                    scope = com.raulshma.jellyplay.core.model.PlaybackPrefScope.SERIES,
                    key = "series1",
                    subtitleDisabled = true,
                )
            ),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, -1) }
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    @Test
    fun updateTracksFromEngine_ruleForcedOnly_selectsForcedStream() {
        withRules(
            com.raulshma.jellyplay.core.model.LanguageRuleSet(
                preset = com.raulshma.jellyplay.core.model.TrackSelectionPreset.CUSTOM,
                subtitleLanguages = listOf("eng"),
                rules = listOf(
                    com.raulshma.jellyplay.core.model.LanguageRule(
                        id = "r1",
                        subtitleLanguages = listOf("eng"),
                        subtitleMode = com.raulshma.jellyplay.core.model.SubtitleTrackMode.FORCED_ONLY,
                    ),
                ),
            ),
        )
        helper = makeHelper()
        mediaStreams = listOf(
            MediaStream(index = 0, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English", isForced = true),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    @Test
    fun updateTracksFromEngine_subtitleAllowList_neverAutoSelectsOutsideLanguages() {
        // Exclusion: the global preference wants English, but the allow-list
        // only admits Japanese — the English track is never auto-selected and
        // nothing else matches, so Off is the outcome (mpv lang_filter parity).
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(
                preferredSubtitleLanguage = "eng",
                languageRules = com.raulshma.jellyplay.core.model.LanguageRuleSet(
                    preset = com.raulshma.jellyplay.core.model.TrackSelectionPreset.CUSTOM,
                    subtitleAllowList = setOf("jpn"),
                ),
            ),
        )
        helper = makeHelper()
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        verify { engine.selectTrack(TrackType.SUBTITLE, -1) }
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, 0) }

        // Inclusion: with the rule set wanting Japanese (an allowed language),
        // the Japanese track is selected while the out-of-list English track
        // that would otherwise match nothing is correctly skipped.
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(
                preferredSubtitleLanguage = "eng",
                languageRules = com.raulshma.jellyplay.core.model.LanguageRuleSet(
                    preset = com.raulshma.jellyplay.core.model.TrackSelectionPreset.CUSTOM,
                    subtitleLanguages = listOf("jpn"),
                    subtitleAllowList = setOf("jpn"),
                ),
            ),
        )
        helper = makeHelper()
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false),
            mediaTrack(1, "Japanese", "jpn", TrackType.SUBTITLE, isSelected = false),
        )
        helper.updateTracksFromEngine()
        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
    }

    @Test
    fun updateTracksFromEngine_inactiveRuleSet_isByteIdenticalPassthrough() {
        // MANUAL/empty rule set: the global preference ladder applies unchanged.
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(
                preferredAudioLanguage = "spa",
                languageRules = com.raulshma.jellyplay.core.model.LanguageRuleSet(),
            ),
        )
        helper = makeHelper()
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.AUDIO, isSelected = false),
            mediaTrack(1, "Spanish", "spa", TrackType.AUDIO, isSelected = false),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.AUDIO, 1) }
    }

    // ─── Stale stored-index revalidation ───────────────────────────────

    private fun storedSubtitleSelection(selection: MediaStreamSelection) {
        every { engineStore.playerEngine } returns MutableStateFlow(
            PlayerEngineSlice(mediaStreamSelections = mapOf("item1" to selection)),
        )
    }

    @Test
    fun updateTracksFromEngine_staleStoredIndex_languageMismatch_demotesToLanguageMatch() {
        // The stored entry recorded index 1 → German. The server re-ordered the
        // streams so index 1 is now English: the descriptor no longer matches,
        // so the index is demoted and the global language rung (eng) applies
        // instead of blindly selecting the now-wrong track.
        storedSubtitleSelection(
            MediaStreamSelection(
                subtitleStreamIndex = 1,
                subtitleLabel = "German",
                subtitleLanguage = "ger",
            ),
        )
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(preferredSubtitleLanguage = "eng"),
        )
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English"),
            MediaStream(index = 2, type = StreamType.SUBTITLE, language = "ger", displayTitle = "German"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false).copy(streamIndex = 1),
            mediaTrack(1, "German", "ger", TrackType.SUBTITLE, isSelected = false).copy(streamIndex = 2),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
        verify(exactly = 0) { engine.selectTrack(TrackType.SUBTITLE, 1) }
    }

    @Test
    fun updateTracksFromEngine_storedIndex_matchingDescriptor_stillSelectsByIndex() {
        // Same entry, same layout: the descriptor validates, index selection applies.
        storedSubtitleSelection(
            MediaStreamSelection(
                subtitleStreamIndex = 2,
                subtitleLabel = "German",
                subtitleLanguage = "ger",
            ),
        )
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English"),
            MediaStream(index = 2, type = StreamType.SUBTITLE, language = "ger", displayTitle = "German"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false).copy(streamIndex = 1),
            mediaTrack(1, "German", "ger", TrackType.SUBTITLE, isSelected = false).copy(streamIndex = 2),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 1) }
    }

    @Test
    fun updateTracksFromEngine_legacyStoredIndex_withoutDescriptors_trustedByTypeOnly() {
        // Back-fill contract: absent descriptor fields keep today's behaviour —
        // the index is trusted as long as it still points at a same-type stream.
        storedSubtitleSelection(MediaStreamSelection(subtitleStreamIndex = 1))
        mediaStreams = listOf(
            MediaStream(index = 1, type = StreamType.SUBTITLE, language = "ger", displayTitle = "German"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "German", "ger", TrackType.SUBTITLE, isSelected = false).copy(streamIndex = 1),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    @Test
    fun updateTracksFromEngine_droppedStoredStream_fallsBackToLanguageMatch() {
        // Transcode re-enumeration dropped stream 1 entirely: the stored index
        // resolves to no stream, the descriptor check passes through (no target
        // to validate), and the stream-index/label match misses → the global
        // language rung picks the surviving track.
        storedSubtitleSelection(
            MediaStreamSelection(
                subtitleStreamIndex = 1,
                subtitleLabel = "German",
                subtitleLanguage = "ger",
            ),
        )
        every { subtitleStore.subtitle } returns MutableStateFlow(
            SubtitleSlice(preferredSubtitleLanguage = "eng"),
        )
        mediaStreams = listOf(
            MediaStream(index = 4, type = StreamType.SUBTITLE, language = "eng", displayTitle = "English"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "English", "eng", TrackType.SUBTITLE, isSelected = false).copy(streamIndex = 4),
        )
        helper.updateTracksFromEngine()

        verify { engine.selectTrack(TrackType.SUBTITLE, 0) }
    }

    @Test
    fun selectSubtitleTrack_userOverride_persistsDescriptorsAlongsideIndex() {
        // The persisted per-item entry snapshots the label + language of
        // the selected stream so a later restore can revalidate the index.
        mediaStreams = listOf(
            MediaStream(index = 3, type = StreamType.SUBTITLE, language = "ger", displayTitle = "German"),
        )
        availableTracks.value = listOf(
            mediaTrack(0, "German", "ger", TrackType.SUBTITLE, isSelected = false).copy(streamIndex = 3),
        )
        helper.updateTracksFromEngine()
        helper.selectSubtitleTrack(
            TrackOption(0, "German", "ger", false).copy(streamIndex = 3),
            isUserOverride = true,
        )

        coVerify {
            engineStore.setMediaStreamSelection(
                itemId = "item1",
                selection = MediaStreamSelection(
                    audioStreamIndex = null,
                    subtitleStreamIndex = 3,
                    subtitleLabel = "German",
                    subtitleLanguage = "ger",
                ),
            )
        }
    }
}

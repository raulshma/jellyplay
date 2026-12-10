package com.raulshma.jellyplay.feature.player.video.subtitle

import com.raulshma.jellyplay.feature.player.video.EmbeddedSubtitleResolution
import com.raulshma.jellyplay.feature.player.video.SubtitlePreviewController
import com.raulshma.jellyplay.feature.player.video.SubtitlePreviewSource
import com.raulshma.jellyplay.feature.player.video.TrackOption
import com.raulshma.jellyplay.feature.player.video.engine.SubtitleSource
import com.raulshma.jellyplay.feature.player.video.engine.TimedCue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubtitleCueParserAndSearchTest {

    // ── Parser: WebVTT / SRT / ASS ───────────────────────────────────────────

    @Test
    fun `parses WebVTT with headers, NOTE blocks, cue settings, tags and entities`() {
        val vtt = """
            WEBVTT

            NOTE This comment should be ignored.

            STYLE
            ::cue { color: white; }

            00:01.500 --> 00:03.250 align:start line:90%
            <v Alice>Hello &amp; <i>welcome</i>!</v>

            01:02:03.400 --> 01:02:05.000
            Line one
            Line &quot;two&quot;
        """.trimIndent()

        val cues = SubtitleCueParser.parseText(vtt, "text/vtt")
        assertEquals(2, cues.size)
        assertEquals(1_500_000L, cues[0].startTimeUs)
        assertEquals(3_250_000L, cues[0].endTimeUs)
        assertEquals("Hello & welcome!", cues[0].text.toString())
        assertEquals(3_723_400_000L, cues[1].startTimeUs)
        assertEquals("Line one\nLine \"two\"", cues[1].text.toString())
    }

    @Test
    fun `parses SRT with UTF-8 BOM, comma millis and formatting tags`() {
        val srt = "\uFEFF" + """
            1
            00:00:10,200 --> 00:00:12,800
            <i>Wait a second!</i>
            {\an8}Don't move.

            2
            00:00:15,000 --> 00:00:17,500
            We are safe now.
        """.trimIndent()

        val cues = SubtitleCueParser.parse(srt.toByteArray(Charsets.UTF_8), "application/x-subrip")
        assertEquals(2, cues.size)
        assertEquals(10_200_000L, cues[0].startTimeUs)
        assertEquals("Wait a second!\nDon't move.", cues[0].text.toString())
        assertEquals("We are safe now.", cues[1].text.toString())
    }

    @Test
    fun `parses ASS dialogue lines, strips override tags and skips vector drawings`() {
        val ass = """
            [Script Info]
            Title: Sample

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:05.50,0:00:08.00,Default,,0,0,0,,{\pos(320,240)}First line\NSecond\hline, with comma
            Dialogue: 0,0:00:09.00,0:00:10.00,Signs,,0,0,0,,{\p1}m 0 0 l 100 0 100 100 0 100{\p0}
            Dialogue: 0,0:00:12.25,0:00:14.75,Default,,0,0,0,,{\i1}After drawing{\i0}
        """.trimIndent()

        val cues = SubtitleCueParser.parseText(ass, "ass")
        assertEquals(2, cues.size)
        assertEquals(5_500_000L, cues[0].startTimeUs)
        assertEquals(8_000_000L, cues[0].endTimeUs)
        assertEquals("First line\nSecond line, with comma", cues[0].text.toString())
        assertEquals(12_250_000L, cues[1].startTimeUs)
        assertEquals("After drawing", cues[1].text.toString())
    }

    // ── Search & Sync Math ───────────────────────────────────────────────────

    @Test
    fun `multi-word AND search ignores accents, case and punctuation`() {
        val cues = listOf(
            TimedCue(1_000_000L, 2_000_000L, "Meet me at the Café — résumé ready!"),
            TimedCue(3_000_000L, 4_000_000L, "Just coffee at the café."),
            TimedCue(5_000_000L, 6_000_000L, "Send the RESUME tomorrow."),
        )

        val both = SubtitleCueSearch.search(cues, "  cafe   RESUME ")
        assertEquals(listOf(0), both.map { it.index })

        val single = SubtitleCueSearch.search(cues, "cafe!")
        assertEquals(listOf(0, 1), single.map { it.index })

        val blank = SubtitleCueSearch.search(cues, "   ")
        assertEquals(listOf(0, 1, 2), blank.map { it.index })
    }

    @Test
    fun `findNearestCueIndex compensates for active subtitle delay`() {
        val cues = listOf(
            TimedCue(10_000_000L, 12_000_000L, "First"),
            TimedCue(20_000_000L, 22_000_000L, "Second"),
            TimedCue(30_000_000L, 32_000_000L, "Third"),
        )
        // With delay = -10_000 ms, playback at 11_000 ms shows the cue at raw 21_000 ms ("Second").
        assertEquals(1, SubtitleCueSearch.findNearestCueIndex(cues, positionMs = 11_000L, currentDelayMs = -10_000L))
        // Without delay, playback at 28_000 ms is nearest to cue 2 (30_000 ms).
        assertEquals(2, SubtitleCueSearch.findNearestCueIndex(cues, positionMs = 28_000L, currentDelayMs = 0L))
    }

    @Test
    fun `computeSyncDelay aligns late and early cues and clamps to plus-minus 30s`() {
        // Heard at 10s, cue appears late at 12s -> shift 2s earlier (-2000 ms).
        val late = SubtitleCueSearch.computeSyncDelay(heardAtMs = 10_000L, cueStartMs = 12_000L)
        assertEquals(-2_000L, late.clampedDelayMs)
        assertFalse(late.wasClamped)

        // Heard at 12s, cue appeared early at 10s -> shift 2s later (+2000 ms).
        val early = SubtitleCueSearch.computeSyncDelay(heardAtMs = 12_000L, cueStartMs = 10_000L)
        assertEquals(2_000L, early.clampedDelayMs)
        assertFalse(early.wasClamped)

        // Way off -> clamped to ±30 000 ms.
        val tooEarly = SubtitleCueSearch.computeSyncDelay(heardAtMs = 90_000L, cueStartMs = 10_000L)
        assertEquals(30_000L, tooEarly.clampedDelayMs)
        assertTrue(tooEarly.wasClamped)

        val tooLate = SubtitleCueSearch.computeSyncDelay(heardAtMs = 10_000L, cueStartMs = 90_000L)
        assertEquals(-30_000L, tooLate.clampedDelayMs)
        assertTrue(tooLate.wasClamped)
    }

    // ── Repository & Embedded VTT Controller ─────────────────────────────────

    @Test
    fun `JellyfinSubtitleCueRepository fetches HTTP VTT, memoizes and rejects image codecs`() = runTest {
        var fetches = 0
        val repo = JellyfinSubtitleCueRepository(
            fetchHttp = { _, _ ->
                fetches++
                "WEBVTT\n\n00:01.000 --> 00:02.000\nFetched line\n".toByteArray()
            },
        )
        val vttSource = SubtitleSource(
            url = "https://jellyfin.invalid/Videos/1/2/Subtitles/3/Stream.vtt?ApiKey=k",
            label = "English",
            language = "eng",
            mimeType = "text/vtt",
            codec = "vtt",
            id = "embedded-3",
        )

        val first = repo.loadCues(vttSource)
        val second = repo.loadCues(vttSource)
        assertNotNull(first)
        assertEquals(1, fetches)
        assertEquals(first, second)

        val pgs = vttSource.copy(url = "https://jellyfin.invalid/pgs", codec = "pgssub", mimeType = null)
        assertNull(repo.loadCues(pgs))

        repo.clearCache()
        assertNotNull(repo.loadCues(vttSource))
        assertEquals(2, fetches)
    }

    @Test
    fun `JellyfinSubtitleCueRepository reads local file sidecars`() = runTest {
        val temp = File.createTempFile("cue-test-", ".srt")
        try {
            temp.writeText("1\n00:00:02,000 --> 00:00:04,000\nLocal sidecar\n")
            val repo = JellyfinSubtitleCueRepository()
            val cues = repo.loadCues(
                SubtitleSource(
                    url = temp.toURI().toString(),
                    label = "Local",
                    language = "eng",
                    mimeType = "application/x-subrip",
                    codec = "srt",
                    id = "local-srt",
                ),
            )
            assertNotNull(cues)
            assertEquals(1, cues.size)
            assertEquals("Local sidecar", cues[0].text.toString())
        } finally {
            temp.delete()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `SubtitlePreviewController loads embedded server VTT and flags image tracks`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        var selected: TrackOption? = TrackOption(index = 0, label = "English (ASS)", language = "eng", isSelected = true, streamIndex = 4)
        var resolution: EmbeddedSubtitleResolution? = EmbeddedSubtitleResolution.TextTrack(
            SubtitleSource(
                url = "https://jf.invalid/Stream.vtt",
                label = "English (ASS)",
                language = "eng",
                mimeType = "text/vtt",
                codec = "vtt",
                id = "embedded-4",
            ),
        )
        val expected = listOf(TimedCue(1_000_000L, 2_000_000L, "Embedded text cue"))

        val controller = SubtitlePreviewController(
            scope = scope,
            loadCues = { _, _ -> expected },
            clearCuesCache = {},
            getExternalSubtitles = { emptyList() },
            getPlaybackHeaders = { emptyMap() },
            getSelectedSubtitleTrack = { selected },
            getEngineCues = { null },
            resolveEmbeddedSubtitleSource = { resolution },
        )

        controller.setSheetVisible(true)
        controller.onTrackSelectionChanged()
        assertEquals(SubtitlePreviewSource.EXTERNAL, controller.state.value.source)
        assertEquals(expected, controller.state.value.cues)
        assertFalse(controller.state.value.isImageSubtitle)
        assertFalse(controller.state.value.isLoading)

        // Switch to PGS image subtitle -> clear cues and flag isImageSubtitle.
        selected = TrackOption(index = 1, label = "English (PGS)", language = "eng", isSelected = true, streamIndex = 5)
        resolution = EmbeddedSubtitleResolution.ImageTrack("pgssub")
        controller.onTrackSelectionChanged()

        assertEquals(SubtitlePreviewSource.NONE, controller.state.value.source)
        assertNull(controller.state.value.cues)
        assertTrue(controller.state.value.isImageSubtitle)
        assertEquals("English (PGS)", controller.state.value.trackLabel)
    }
}

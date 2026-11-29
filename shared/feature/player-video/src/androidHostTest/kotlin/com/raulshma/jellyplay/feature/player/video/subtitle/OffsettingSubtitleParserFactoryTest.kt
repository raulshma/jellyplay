package com.raulshma.jellyplay.feature.player.video.subtitle

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.feature.player.video.engine.CueTrackKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OffsettingSubtitleParserFactoryTest {

    private val sampleSrt = """
        1
        00:00:10,000 --> 00:00:14,000
        First line

        2
        00:00:20,000 --> 00:00:22,500
        Second line
    """.trimIndent().encodeToByteArray()

    private val srtFormat = Format.Builder()
        .setId("side.srt")
        .setSampleMimeType(MimeTypes.APPLICATION_SUBRIP)
        .setLanguage("en")
        .setLabel("English")
        .build()

    @Test
    fun parse_zeroOffset_capturesCueWindowsAndNotifiesBatch() {
        val captured = mutableListOf<Triple<CueTrackKey, Long, Long>>()
        var batchCount = 0
        val factory = OffsettingSubtitleParserFactory(
            delegate = DefaultSubtitleParserFactory(),
            offsetUsProvider = { 0L },
            onCuesParsed = { trackKey, startUs, durationUs, _ ->
                captured += Triple(trackKey, startUs, durationUs)
            },
            onBatchParsed = { batchCount++ },
        )
        val emitted = mutableListOf<CuesWithTiming>()
        val parser = factory.create(srtFormat)
        parser.parse(
            sampleSrt,
            0,
            sampleSrt.size,
            SubtitleParser.OutputOptions.allCues(),
        ) { emitted += it }

        assertEquals(2, emitted.size)
        assertEquals(2, captured.size)
        assertEquals(1, batchCount)
        assertEquals(10_000_000L, captured[0].second)
        assertEquals(4_000_000L, captured[0].third)
        assertEquals("side.srt", captured[0].first.id)
        assertEquals(20_000_000L, captured[1].second)
        assertEquals(2_500_000L, captured[1].third)
    }

    @Test
    fun parse_nonZeroOffset_recordsShiftedStartTimes() {
        val capturedStarts = mutableListOf<Pair<Long, List<Cue>>>()
        val factory = OffsettingSubtitleParserFactory(
            delegate = DefaultSubtitleParserFactory(),
            offsetUsProvider = { 1_500_000L },
            onCuesParsed = { _, startUs, _, cues ->
                capturedStarts += startUs to cues
            },
        )
        val emitted = mutableListOf<CuesWithTiming>()
        factory.create(srtFormat).parse(
            sampleSrt,
            0,
            sampleSrt.size,
            SubtitleParser.OutputOptions.allCues(),
        ) { emitted += it }

        assertEquals(listOf(11_500_000L, 21_500_000L), emitted.map { it.startTimeUs })
        assertEquals(listOf(11_500_000L, 21_500_000L), capturedStarts.map { it.first })
        assertTrue(capturedStarts.all { it.second.isNotEmpty() })
    }

    @Test
    fun parse_whenShouldCaptureTrackReturnsFalse_skipsCaptureWhileDecodingCues() {
        val capturedStarts = mutableListOf<Long>()
        var batchCount = 0
        val factory = OffsettingSubtitleParserFactory(
            delegate = DefaultSubtitleParserFactory(),
            offsetUsProvider = { 0L },
            onCuesParsed = { _, startUs, _, _ -> capturedStarts += startUs },
            onBatchParsed = { batchCount++ },
            shouldCaptureTrack = { false },
        )
        val emitted = mutableListOf<CuesWithTiming>()
        factory.create(srtFormat).parse(
            sampleSrt,
            0,
            sampleSrt.size,
            SubtitleParser.OutputOptions.allCues(),
        ) { emitted += it }

        assertEquals(2, emitted.size)
        assertTrue("Extractor-transcoded tracks must skip parser-level capture", capturedStarts.isEmpty())
        assertEquals(0, batchCount)
    }
}

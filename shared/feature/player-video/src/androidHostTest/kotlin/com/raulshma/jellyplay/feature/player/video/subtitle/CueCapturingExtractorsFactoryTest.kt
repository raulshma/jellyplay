package com.raulshma.jellyplay.feature.player.video.subtitle

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.CueEncoder
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.feature.player.video.engine.CueTrackKey
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class CueCapturingExtractorsFactoryTest {

    @Test
    fun capturesMedia3TranscodedCuesWithContainerTimestampsAndForwardsBytes() {
        val captured = mutableListOf<Triple<CueTrackKey, Long, Long>>()
        val capturedTexts = mutableListOf<String>()
        val forwardedBytes = mutableListOf<ByteArray>()
        val encoded = CueEncoder().encode(
            listOf(Cue.Builder().setText("CAROL E3").build()),
            140_000_000L,
        )

        val downstreamTrackOutput = object : TrackOutput {
            override fun format(format: Format) = Unit

            override fun sampleData(
                input: DataReader,
                length: Int,
                allowEndOfInput: Boolean,
                sampleDataPart: Int,
            ): Int {
                val buf = ByteArray(length)
                val read = input.read(buf, 0, length)
                if (read > 0) forwardedBytes += buf.copyOf(read)
                return read
            }

            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
                val buf = ByteArray(length)
                data.readBytes(buf, 0, length)
                forwardedBytes += buf
            }

            override fun sampleMetadata(
                timeUs: Long,
                flags: Int,
                size: Int,
                offset: Int,
                cryptoData: TrackOutput.CryptoData?,
            ) = Unit
        }

        val downstreamOutput = object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = downstreamTrackOutput
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        }

        val fakeExtractor = object : Extractor {
            private lateinit var output: ExtractorOutput

            override fun sniff(input: ExtractorInput): Boolean = true

            override fun init(output: ExtractorOutput) {
                this.output = output
            }

            override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
                val trackOutput = output.track(2, C.TRACK_TYPE_TEXT)
                trackOutput.format(
                    Format.Builder()
                        .setId("2")
                        .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                        .setCodecs(MimeTypes.APPLICATION_SUBRIP)
                        .setLanguage("en")
                        .setLabel("English [Overlap]")
                        .build(),
                )
                trackOutput.sampleData(ParsableByteArray(encoded), encoded.size, TrackOutput.SAMPLE_DATA_PART_MAIN)
                trackOutput.sampleMetadata(150_000_000L, C.BUFFER_FLAG_KEY_FRAME, encoded.size, 0, null)
                return Extractor.RESULT_END_OF_INPUT
            }

            override fun seek(position: Long, timeUs: Long) = Unit
            override fun release() = Unit
        }

        val factory = CueCapturingExtractorsFactory(
            delegate = ExtractorsFactory { arrayOf(fakeExtractor) },
            onCuesCaptured = { key, startUs, durationUs, cues ->
                captured += Triple(key, startUs, durationUs)
                capturedTexts += cues.mapNotNull { it.text?.toString() }
            },
        )

        val extractor = factory.createExtractors().single()
        extractor.init(downstreamOutput)
        extractor.read(fakeExtractorInput(), PositionHolder())

        assertEquals(1, captured.size)
        val (key, startUs, durationUs) = captured.single()
        assertEquals("2", key.id)
        assertEquals(MimeTypes.APPLICATION_SUBRIP, key.mimeType)
        assertEquals("en", key.language)
        assertEquals("English [Overlap]", key.label)
        assertEquals(150_000_000L, startUs)
        assertEquals(140_000_000L, durationUs)
        assertEquals(listOf("CAROL E3"), capturedTexts)
        assertEquals(encoded.toList(), forwardedBytes.single().toList())
    }

    private fun fakeExtractorInput(): ExtractorInput = object : ExtractorInput {
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT
        override fun readFully(buffer: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean = false
        override fun readFully(buffer: ByteArray, offset: Int, length: Int) = Unit
        override fun skip(length: Int): Int = 0
        override fun skipFully(length: Int, allowEndOfInput: Boolean): Boolean = false
        override fun skipFully(length: Int) = Unit
        override fun peek(buffer: ByteArray, offset: Int, length: Int): Int = 0
        override fun peekFully(buffer: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean = false
        override fun peekFully(buffer: ByteArray, offset: Int, length: Int) = Unit
        override fun advancePeekPosition(length: Int, allowEndOfInput: Boolean): Boolean = false
        override fun advancePeekPosition(length: Int) = Unit
        override fun resetPeekPosition() = Unit
        override fun <E : Throwable?> setRetryPosition(position: Long, e: E) = Unit
        override fun getPeekPosition(): Long = 0L
        override fun getPosition(): Long = 0L
        override fun getLength(): Long = C.LENGTH_UNSET.toLong()
    }
}

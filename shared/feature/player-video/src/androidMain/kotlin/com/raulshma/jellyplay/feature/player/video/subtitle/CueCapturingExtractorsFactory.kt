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
import androidx.media3.extractor.text.CueDecoder
import com.raulshma.jellyplay.feature.player.video.engine.CueTrackKey

/**
 * Wraps an [ExtractorsFactory] to capture `application/x-media3-cues` samples
 * emitted by Media3's `SubtitleTranscodingExtractorOutput` at their final
 * container media timestamps.
 *
 * Container extractors such as `MatroskaExtractor` pass sample-relative
 * timestamps (`0L`, `Format.OFFSET_SAMPLE_RELATIVE`) into `SubtitleParser` and
 * only add the block's media `timeUs` afterward in
 * `SubtitleTranscodingTrackOutput.outputSample`. Capturing at the downstream
 * `TrackOutput` seam preserves the exact `(startTimeUs, durationUs, cues)`
 * timeline for seek-time restoration.
 */
@UnstableApi
internal class CueCapturingExtractorsFactory(
    private val delegate: ExtractorsFactory,
    private val onCuesCaptured: (CueTrackKey, Long, Long, List<Cue>) -> Unit,
    private val onSampleCaptured: ((CueTrackKey) -> Unit)? = null,
    private val onTrackConfigured: ((CueTrackKey) -> Unit)? = null,
) : ExtractorsFactory {

    override fun createExtractors(): Array<Extractor> =
        delegate.createExtractors().map { extractor ->
            CueCapturingExtractor(extractor, onCuesCaptured, onSampleCaptured, onTrackConfigured)
        }.toTypedArray()

    override fun createExtractors(
        uri: android.net.Uri,
        responseHeaders: MutableMap<String, MutableList<String>>,
    ): Array<Extractor> =
        delegate.createExtractors(uri, responseHeaders).map { extractor ->
            CueCapturingExtractor(extractor, onCuesCaptured, onSampleCaptured, onTrackConfigured)
        }.toTypedArray()

    private class CueCapturingExtractor(
        private val delegate: Extractor,
        private val onCuesCaptured: (CueTrackKey, Long, Long, List<Cue>) -> Unit,
        private val onSampleCaptured: ((CueTrackKey) -> Unit)?,
        private val onTrackConfigured: ((CueTrackKey) -> Unit)?,
    ) : Extractor {

        override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

        override fun init(output: ExtractorOutput) {
            delegate.init(
                CueCapturingExtractorOutput(output, onCuesCaptured, onSampleCaptured, onTrackConfigured),
            )
        }

        override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
            delegate.read(input, seekPosition)

        override fun seek(position: Long, timeUs: Long) {
            delegate.seek(position, timeUs)
        }

        override fun release() {
            delegate.release()
        }

        override fun getUnderlyingImplementation(): Extractor =
            delegate.underlyingImplementation
    }

    private class CueCapturingExtractorOutput(
        private val delegate: ExtractorOutput,
        private val onCuesCaptured: (CueTrackKey, Long, Long, List<Cue>) -> Unit,
        private val onSampleCaptured: ((CueTrackKey) -> Unit)?,
        private val onTrackConfigured: ((CueTrackKey) -> Unit)?,
    ) : ExtractorOutput {

        override fun track(id: Int, type: Int): TrackOutput {
            val trackOutput = delegate.track(id, type)
            if (type != C.TRACK_TYPE_TEXT) return trackOutput
            return CueCapturingTrackOutput(trackOutput, onCuesCaptured, onSampleCaptured, onTrackConfigured)
        }

        override fun endTracks() {
            delegate.endTracks()
        }

        override fun seekMap(seekMap: SeekMap) {
            delegate.seekMap(seekMap)
        }
    }

    private class CueCapturingTrackOutput(
        private val delegate: TrackOutput,
        private val onCuesCaptured: (CueTrackKey, Long, Long, List<Cue>) -> Unit,
        private val onSampleCaptured: ((CueTrackKey) -> Unit)?,
        private val onTrackConfigured: ((CueTrackKey) -> Unit)?,
    ) : TrackOutput {

        private val cueDecoder = CueDecoder()
        private var trackKey: CueTrackKey? = null
        private var isTranscodedMedia3Cues = false
        private var sampleData = ByteArray(0)
        private var sampleDataStart = 0
        private var sampleDataEnd = 0

        override fun format(format: Format) {
            isTranscodedMedia3Cues = format.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES
            val configuredKey = if (isTranscodedMedia3Cues) {
                CueTrackKey(
                    id = format.id?.takeIf { it.isNotBlank() },
                    mimeType = (format.codecs ?: format.sampleMimeType)?.takeIf { it.isNotBlank() },
                    language = format.language?.takeIf { it.isNotBlank() },
                    label = format.label?.takeIf { it.isNotBlank() },
                )
            } else {
                null
            }
            trackKey = configuredKey
            if (configuredKey != null) {
                onTrackConfigured?.invoke(configuredKey)
            }
            sampleDataStart = 0
            sampleDataEnd = 0
            delegate.format(format)
        }

        override fun sampleData(
            input: DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int,
        ): Int {
            if (!isTranscodedMedia3Cues) {
                return delegate.sampleData(input, length, allowEndOfInput, sampleDataPart)
            }
            ensureCapacity(length)
            val bytesRead = input.read(sampleData, sampleDataEnd, length)
            if (bytesRead == C.RESULT_END_OF_INPUT) {
                return if (allowEndOfInput) C.RESULT_END_OF_INPUT else throw java.io.EOFException()
            }
            if (bytesRead > 0) {
                // Forward the exact bytes we just read to the downstream TrackOutput.
                delegate.sampleData(ParsableByteArray(sampleData, sampleDataEnd + bytesRead).apply {
                    position = sampleDataEnd
                }, bytesRead, sampleDataPart)
                sampleDataEnd += bytesRead
            }
            return bytesRead
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            if (isTranscodedMedia3Cues && length > 0) {
                ensureCapacity(length)
                val pos = data.position
                data.readBytes(sampleData, sampleDataEnd, length)
                sampleDataEnd += length
                data.position = pos
            }
            delegate.sampleData(data, length, sampleDataPart)
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?,
        ) {
            if (isTranscodedMedia3Cues && size > 0 && timeUs != C.TIME_UNSET) {
                val start = sampleDataEnd - offset - size
                if (start >= 0 && start + size <= sampleDataEnd) {
                    val key = trackKey
                    if (key != null) {
                        runCatching {
                            val decoded = cueDecoder.decode(timeUs, sampleData, start, size)
                            if (decoded.cues.isNotEmpty() && decoded.durationUs > 0L) {
                                onCuesCaptured(key, decoded.startTimeUs, decoded.durationUs, decoded.cues)
                                onSampleCaptured?.invoke(key)
                            }
                        }
                    }
                    sampleDataStart = start + size
                    if (sampleDataStart == sampleDataEnd) {
                        sampleDataStart = 0
                        sampleDataEnd = 0
                    }
                }
            }
            delegate.sampleMetadata(timeUs, flags, size, offset, cryptoData)
        }

        private fun ensureCapacity(additional: Int) {
            if (sampleData.size - sampleDataEnd >= additional) return
            val validSize = sampleDataEnd - sampleDataStart
            val required = maxOf(validSize * 2, validSize + additional)
            val target = if (required <= sampleData.size) sampleData else ByteArray(required)
            if (validSize > 0) {
                sampleData.copyInto(target, destinationOffset = 0, startIndex = sampleDataStart, endIndex = sampleDataEnd)
            }
            sampleDataStart = 0
            sampleDataEnd = validSize
            sampleData = target
        }
    }
}

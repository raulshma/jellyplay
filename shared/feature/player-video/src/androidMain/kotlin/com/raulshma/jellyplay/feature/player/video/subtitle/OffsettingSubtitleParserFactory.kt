package com.raulshma.jellyplay.feature.player.video.subtitle

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.text.Cue
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.SubtitleParser
import com.raulshma.jellyplay.feature.player.video.engine.CueTrackKey

@UnstableApi
internal class OffsettingSubtitleParser(
    private val trackKey: CueTrackKey,
    private val delegate: SubtitleParser,
    private val offsetUsProvider: () -> Long,
    private val onCuesParsed: ((CueTrackKey, Long, Long, List<Cue>) -> Unit)? = null,
    private val onBatchParsed: ((CueTrackKey) -> Unit)? = null,
    private val shouldCaptureTrack: (CueTrackKey) -> Boolean = { true },
) : SubtitleParser {

    override fun getCueReplacementBehavior(): Int = delegate.cueReplacementBehavior

    override fun parse(
        data: ByteArray,
        offset: Int,
        length: Int,
        outputOptions: SubtitleParser.OutputOptions,
        output: Consumer<CuesWithTiming>,
    ) {
        // Read the offset on every parse(). Previously the offset was
        // captured once at create() time, so adjusting the subtitle-delay
        // slider after ExoPlayer.prepare() had no effect on side-loaded subs
        // until the media was reloaded. Reading it here lets the live slider
        // shift subsequent cues without a reload.
        val offsetUs = offsetUsProvider()
        val captureCues = if (shouldCaptureTrack(trackKey)) onCuesParsed else null
        if (offsetUs == 0L && captureCues == null) {
            delegate.parse(data, offset, length, outputOptions, output)
            return
        }
        val adjustedOptions = if (offsetUs != 0L && outputOptions.startTimeUs != C.TIME_UNSET) {
            SubtitleParser.OutputOptions.onlyCuesAfter(outputOptions.startTimeUs - offsetUs)
        } else {
            outputOptions
        }
        var recordedAny = false
        delegate.parse(data, offset, length, adjustedOptions) { cuesWithTiming ->
            val newStartTimeUs = if (cuesWithTiming.startTimeUs != C.TIME_UNSET) {
                cuesWithTiming.startTimeUs + offsetUs
            } else {
                C.TIME_UNSET
            }
            if (captureCues != null && cuesWithTiming.cues.isNotEmpty() && newStartTimeUs != C.TIME_UNSET) {
                captureCues(trackKey, newStartTimeUs, cuesWithTiming.durationUs, cuesWithTiming.cues)
                recordedAny = true
            }
            if (offsetUs == 0L) {
                output.accept(cuesWithTiming)
            } else {
                output.accept(CuesWithTiming(cuesWithTiming.cues, newStartTimeUs, cuesWithTiming.durationUs))
            }
        }
        if (recordedAny) {
            onBatchParsed?.invoke(trackKey)
        }
    }

    override fun reset() {
        delegate.reset()
    }
}

@UnstableApi
internal class OffsettingSubtitleParserFactory(
    private val delegate: SubtitleParser.Factory,
    private val offsetUsProvider: () -> Long,
    private val onCuesParsed: ((CueTrackKey, Long, Long, List<Cue>) -> Unit)? = null,
    private val onBatchParsed: ((CueTrackKey) -> Unit)? = null,
    private val shouldCaptureTrack: (CueTrackKey) -> Boolean = { true },
) : SubtitleParser.Factory {

    override fun supportsFormat(format: Format): Boolean = delegate.supportsFormat(format)

    override fun getCueReplacementBehavior(format: Format): Int =
        delegate.getCueReplacementBehavior(format)

    override fun create(format: Format): SubtitleParser {
        // Always wrap: a previous fast-path returned the bare delegate
        // when the offset was 0 at create() time, but the offset is now read
        // dynamically on each parse() so the delay slider can change it after
        // prepare(). The wrapper's parse() short-circuits when offset == 0 and
        // no cue-window capture callback is attached.
        val trackKey = CueTrackKey(
            id = format.id?.takeIf { it.isNotBlank() },
            mimeType = (format.codecs ?: format.sampleMimeType)?.takeIf { it.isNotBlank() },
            language = format.language?.takeIf { it.isNotBlank() },
            label = format.label?.takeIf { it.isNotBlank() },
        )
        return OffsettingSubtitleParser(
            trackKey = trackKey,
            delegate = delegate.create(format),
            offsetUsProvider = offsetUsProvider,
            onCuesParsed = onCuesParsed,
            onBatchParsed = onBatchParsed,
            shouldCaptureTrack = shouldCaptureTrack,
        )
    }
}

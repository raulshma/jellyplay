package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable

/**
 * Structured, UI-ready presentation of a [MediaSource] for the version pickers
 * (both the Details screen's `VersionPickerSheet` and the in-player
 * `PlayerSheet.Version`). Single owner of multi-line plugin name splitting
 * (Gelato / AIOStreams) and technical spec chip derivation so the two version
 * pickers can never drift apart.
 */
@Immutable
data class MediaSourceVersionInfo(
    /** Primary card title: first non-blank line of [MediaSource.name], else derived fallback. */
    val headline: String,
    /**
     * Secondary body text from lines 2..N of a multi-line [MediaSource.name],
     * line breaks preserved (blank lines dropped) so a plugin descriptor reads
     * as the listing it came from instead of running together. Null for
     * single-line or unnamed sources.
     */
    val detailText: String? = null,
    /**
     * Compact quality badge ("4K HDR10", "HD SDR") derived from
     * [MediaSource.qualityLabel], or null when the source has no video stream
     * or when [headline] already fell back to that quality label.
     */
    val qualityBadge: String? = null,
    /**
     * Ordered technical spec chips derived from probed [MediaSource] metadata
     * (resolution detail when HD-bucketed, video codec, primary audio summary,
     * container, file size, bitrate). Empty for unprobed plugin stubs.
     */
    val specChips: List<String> = emptyList(),
    /** Server classification ([MediaSourceType.DEFAULT] / GROUPING / PLACEHOLDER). */
    val sourceType: MediaSourceType = MediaSourceType.DEFAULT,
)

/**
 * Pure projection of a [MediaSource] into [MediaSourceVersionInfo].
 */
fun MediaSource.toVersionDisplayInfo(): MediaSourceVersionInfo {
    val nameLines = name
        .split('\r', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val quality = qualityLabel()
    val normalizedContainer = container?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
    val hasName = nameLines.isNotEmpty()

    val headline = when {
        hasName -> nameLines.first()
        quality != null -> quality
        normalizedContainer != null -> normalizedContainer
        else -> id
    }
    val detailText = if (nameLines.size > 1) {
        nameLines.drop(1).joinToString("\n")
    } else {
        null
    }
    val effectiveQualityBadge = if (hasName) quality else null
    val containerUsedAsHeadline = !hasName && quality == null && normalizedContainer != null

    val video = videoStream
    val primaryAudio = mediaStreams.firstOrNull { it.type == StreamType.AUDIO && it.isDefault }
        ?: mediaStreams.firstOrNull { it.type == StreamType.AUDIO }
    val sourceSizeBytes = size
    val sourceBitrate = bitrate

    val specChips = buildList {
        // mediaQualityLabel groups 720p..1440p under "HD"; surface the exact
        // vertical resolution bucket so 1080p vs 720p sources stay distinct.
        video?.height?.let { h ->
            when {
                h in 1440..2159 -> add("1440p")
                h in 1000..1439 -> add("1080p")
                h in 720..999 -> add("720p")
            }
        }
        formatVersionVideoCodec(video?.codec)?.let(::add)
        formatVersionAudioSummary(primaryAudio)?.let(::add)
        if (!containerUsedAsHeadline && normalizedContainer != null) {
            add(normalizedContainer)
        }
        sourceSizeBytes?.takeIf { it > 0L }?.let { add(it.formatBytes()) }
        sourceBitrate?.takeIf { it > 0L }?.let { add(it.formatBitrate()) }
    }

    return MediaSourceVersionInfo(
        headline = headline,
        detailText = detailText,
        qualityBadge = effectiveQualityBadge,
        specChips = specChips,
        sourceType = type,
    )
}

private fun formatVersionVideoCodec(codec: String?): String? {
    val key = codec?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    return when (key) {
        "hevc", "h265", "h.265" -> "HEVC"
        "h264", "avc", "h.264" -> "H.264"
        "av1", "av01" -> "AV1"
        "vp9" -> "VP9"
        "vp8" -> "VP8"
        "mpeg4" -> "MPEG-4"
        "mpeg2video", "mpeg2" -> "MPEG-2"
        "vc1" -> "VC-1"
        else -> key.uppercase()
    }
}

private fun formatVersionAudioSummary(audio: MediaStream?): String? {
    if (audio == null) return null
    val codec = formatVersionAudioCodec(audio.codec)
    val channels = audio.channels?.takeIf { it > 0 }?.let { ch ->
        when (ch) {
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> "${ch}ch"
        }
    }
    return listOfNotNull(codec, channels)
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" ")
}

private fun formatVersionAudioCodec(codec: String?): String? {
    val key = codec?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    return when (key) {
        "eac3", "e-ac-3", "ec-3" -> "EAC3"
        "ac3", "ac-3" -> "AC3"
        "truehd", "true-hd" -> "TrueHD"
        "dtshd", "dts-hd" -> "DTS-HD"
        "dts" -> "DTS"
        "aac" -> "AAC"
        "flac" -> "FLAC"
        "opus" -> "Opus"
        "mp3" -> "MP3"
        "pcm" -> "PCM"
        "vorbis" -> "Vorbis"
        else -> key.uppercase()
    }
}

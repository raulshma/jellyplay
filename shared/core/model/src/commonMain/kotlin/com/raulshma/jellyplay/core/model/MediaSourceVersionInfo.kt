package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable

/**
 * Structured, UI-ready presentation of a [MediaSource] for the version pickers
 * (both the Details screen's `VersionPickerSheet` and the in-player
 * `PlayerSheet.Version`). Single owner of multi-line plugin name splitting
 * (Gelato / AIOStreams) so the two version pickers can never drift apart.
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
     * Server classification ([MediaSourceType]). The version cards badge
     * PLACEHOLDER only — see [MediaSourceType] for why GROUPING is not.
     */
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

    return MediaSourceVersionInfo(
        headline = headline,
        detailText = detailText,
        qualityBadge = effectiveQualityBadge,
        sourceType = type,
    )
}

/**
 * Spec caption parts for one version — the title page's preview of the picked
 * version: resolution tier, video codec, audio codec, container. Size and
 * bitrate are deliberately absent: the header already shows them, and the two
 * formatters disagreed on the same file (#237).
 *
 * The tier comes from [resolutionLabelFor] and is omitted for 4K, which the
 * quality pill above the caption already spells out; below that the tier is
 * what the pill's "HD" bucket hides (1440p vs 1080p vs 720p). Pure → directly
 * unit-testable.
 */
fun mediaSpecChips(
    video: MediaStream?,
    audio: MediaStream?,
    container: String?,
): List<String> = buildList {
    resolutionLabelFor(video?.width, video?.height)
        ?.takeIf { it != "4K" }
        ?.let(::add)
    formatVersionVideoCodec(video?.codec)?.let(::add)
    formatVersionAudioCodec(audio?.codec)?.let(::add)
    container?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()?.let(::add)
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

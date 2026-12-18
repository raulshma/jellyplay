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

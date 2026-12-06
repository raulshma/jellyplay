package com.raulshma.jellyplay.feature.player.video

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaSourceVersionInfo
import com.raulshma.jellyplay.core.model.toVersionDisplayInfo

/**
 * One resolved card of the in-player Version sheet — the pure output of
 * [buildPlayerVersionOptions], backed by [MediaSource.toVersionDisplayInfo] so
 * the in-player picker and the details screen's `VersionPickerSheet` share one
 * single version-formatting path.
 */
@Immutable
internal data class PlayerVersionOption(
    /** The media-source id routed to [PlayerSessionManager.switchMediaSource]. */
    val sourceId: String,
    /** Structured presentation (headline, multi-line plugin details, quality, specs, type). */
    val info: MediaSourceVersionInfo,
    val isSelected: Boolean,
)

/**
 * Builds [PlayerVersionOption] cards for the player's Version sheet from the
 * session detail's media sources. Pure → directly unit-testable.
 */
internal fun buildPlayerVersionOptions(
    mediaSources: List<MediaSource>,
    currentSourceId: String?,
): List<PlayerVersionOption> = mediaSources.map { source ->
    PlayerVersionOption(
        sourceId = source.id,
        info = source.toVersionDisplayInfo(),
        isSelected = source.id == currentSourceId,
    )
}

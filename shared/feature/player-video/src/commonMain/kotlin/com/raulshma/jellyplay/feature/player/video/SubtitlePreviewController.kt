package com.raulshma.jellyplay.feature.player.video

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.feature.player.video.engine.SubtitleSource
import com.raulshma.jellyplay.feature.player.video.engine.TimedCue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Cue-preview state for the subtitle-sync & cue-search sheets. Null [cues] +
 * [SubtitlePreviewSource.NONE] means no preview is available (image subs,
 * subtitles off, or offline embedded track without sidecar).
 */
@Immutable
data class SubtitlePreviewState(
    /** Parsed cue list for the active subtitle track (see [SubtitlePreviewSource]). */
    val cues: List<TimedCue>? = null,
    /** Which source populated [cues] — full track (external / server VTT) vs. embedded played range. */
    val source: SubtitlePreviewSource = SubtitlePreviewSource.NONE,
    /** Whether a cue-consuming sheet (AV-sync or Cue Search) is open. */
    val sheetVisible: Boolean = false,
    /** True while cues are actively being fetched and parsed from network or disk. */
    val isLoading: Boolean = false,
    /** True when the active subtitle track is an image codec (PGS/VOBSUB/DVB) with no extractable text. */
    val isImageSubtitle: Boolean = false,
    /** Human-readable label of the currently selected subtitle track, if any. */
    val trackLabel: String? = null,
)

/**
 * Resolution result for an active subtitle track that does not match a
 * side-loaded external [SubtitleSource] (e.g. an embedded container stream).
 */
internal sealed interface EmbeddedSubtitleResolution {
    /** Server-extractable text subtitle track (Jellyfin `/Subtitles/{index}/Stream.vtt`). */
    data class TextTrack(val source: SubtitleSource) : EmbeddedSubtitleResolution

    /** Image-based subtitle track (PGS/VOBSUB/DVB) that cannot produce searchable text cues. */
    data class ImageTrack(val codec: String?) : EmbeddedSubtitleResolution
}

/**
 * Owns the subtitle cue-preview cluster for the AV-sync & "Sync to Heard Line"
 * sheets: resolving the active external or server-extracted embedded text
 * subtitle source, loading its parsed cues, accumulating the engine's embedded
 * cues as offline fallback, and gating the high-frequency cue pump on sheet
 * visibility.
 *
 * All engine/session access is via constructor lambdas so this class stays
 * ViewModel-agnostic; the load seam mirrors
 * [com.raulshma.jellyplay.feature.player.video.subtitle.SubtitlePreviewRepository.loadCues]
 * so tests substitute a plain suspend lambda.
 */
internal class SubtitlePreviewController(
    private val scope: CoroutineScope,
    /** Parses a [SubtitleSource] into cues; null = not text-parseable. */
    private val loadCues: suspend (SubtitleSource, Map<String, String>) -> List<TimedCue>?,
    /** Drops the repository's memoized cue cache (see `SubtitlePreviewRepository.clearCache`). */
    private val clearCuesCache: () -> Unit,
    /** The session's current side-loaded external subtitle sources, or null. */
    private val getExternalSubtitles: () -> List<SubtitleSource>?,
    /** Auth headers for server-served HTTP subtitle URLs, or null. */
    private val getPlaybackHeaders: () -> Map<String, String>?,
    /** The currently selected subtitle [TrackOption], if one with an engine index is selected. */
    private val getSelectedSubtitleTrack: () -> TrackOption?,
    /** The engine's current embedded cue list (non-empty only), or null. */
    private val getEngineCues: () -> List<TimedCue>?,
    /**
     * Resolves an embedded subtitle [TrackOption] into either a server VTT
     * extraction [SubtitleSource] or an image-track marker. Defaults to `{ null }`
     * so tests that do not exercise embedded server extraction need not supply it.
     */
    private val resolveEmbeddedSubtitleSource: (TrackOption) -> EmbeddedSubtitleResolution? = { null },
) {

    private val _state = MutableStateFlow(SubtitlePreviewState())
    val state: StateFlow<SubtitlePreviewState> = _state.asStateFlow()

    /** In-flight cue load; cancelled on track change / reset so a stale result can't overwrite a newer one. */
    private var loadJob: Job? = null

    /**
     * Loads the parsed cue list for the active subtitle track. External
     * side-loaded sources load eagerly; embedded server-extracted VTT streams
     * (`/Subtitles/{index}/Stream.vtt`) only fetch when [allowEmbeddedExtraction]
     * is true (i.e. while the cue-search or AV-sync sheet is actually open) so
     * normal playback never triggers unnecessary server subtitle extraction.
     */
    fun onTrackSelectionChanged(allowEmbeddedExtraction: Boolean = _state.value.sheetVisible) {
        loadJob?.cancel()
        loadJob = scope.launch {
            val selected = getSelectedSubtitleTrack()
            if (selected == null) {
                _state.update {
                    it.copy(
                        cues = null,
                        source = SubtitlePreviewSource.NONE,
                        isLoading = false,
                        isImageSubtitle = false,
                        trackLabel = null,
                    )
                }
                return@launch
            }

            val externalSubs = getExternalSubtitles() ?: emptyList()
            val externalMatch = if (externalSubs.isNotEmpty()) {
                resolveActivePreviewSource(externalSubs, selected)
            } else {
                null
            }

            val resolvedSource: SubtitleSource? = if (externalMatch != null) {
                externalMatch
            } else if (allowEmbeddedExtraction) {
                when (val embedded = resolveEmbeddedSubtitleSource(selected)) {
                    is EmbeddedSubtitleResolution.ImageTrack -> {
                        _state.update {
                            it.copy(
                                cues = null,
                                source = SubtitlePreviewSource.NONE,
                                isLoading = false,
                                isImageSubtitle = true,
                                trackLabel = selected.label,
                            )
                        }
                        return@launch
                    }
                    is EmbeddedSubtitleResolution.TextTrack -> embedded.source
                    null -> null
                }
            } else {
                null
            }

            if (resolvedSource == null) {
                // No parseable external or server-extractable source — clear
                // external precedence so engine-accumulated cues can take over.
                _state.update {
                    it.copy(
                        cues = null,
                        source = SubtitlePreviewSource.NONE,
                        isLoading = false,
                        isImageSubtitle = false,
                        trackLabel = selected.label,
                    )
                }
                return@launch
            }

            _state.update {
                it.copy(
                    isLoading = true,
                    isImageSubtitle = false,
                    trackLabel = selected.label,
                )
            }
            val cues = loadCues(resolvedSource, getPlaybackHeaders() ?: emptyMap())
            _state.update {
                it.copy(
                    cues = cues,
                    source = if (cues != null) SubtitlePreviewSource.EXTERNAL else SubtitlePreviewSource.NONE,
                    isLoading = false,
                    isImageSubtitle = false,
                    trackLabel = selected.label,
                )
            }
        }
    }

    /**
     * Embedded-cue pump entry, fed from the engine's `currentCues` collector.
     * Only wins when no full track source is active — external / server VTT
     * gives the full track in both offset directions; engine accumulation covers
     * the played range only. Gated on [SubtitlePreviewState.sheetVisible].
     */
    fun onEngineCues(engineCues: List<TimedCue>) {
        val s = _state.value
        if (s.source != SubtitlePreviewSource.EXTERNAL && !s.isLoading && !s.isImageSubtitle && s.sheetVisible) {
            val cues = engineCues.takeIf { it.isNotEmpty() }
            if (s.cues == cues && cues != null) return
            _state.update {
                it.copy(
                    cues = cues,
                    source = if (cues != null) SubtitlePreviewSource.EMBEDDED else SubtitlePreviewSource.NONE,
                )
            }
        }
    }

    /**
     * Toggles [SubtitlePreviewState.sheetVisible]. On open, immediately re-syncs
     * embedded engine cues if no full track is loaded yet (and callers opening
     * the cue-search sheet may also invoke [onTrackSelectionChanged] to fetch
     * cues on demand if none are loaded yet).
     */
    fun setSheetVisible(visible: Boolean) {
        _state.update { it.copy(sheetVisible = visible) }
        if (visible && _state.value.source != SubtitlePreviewSource.EXTERNAL && !_state.value.isImageSubtitle) {
            val engineCues = getEngineCues()
            _state.update {
                it.copy(
                    cues = engineCues,
                    source = if (engineCues != null) SubtitlePreviewSource.EMBEDDED else SubtitlePreviewSource.NONE,
                )
            }
        }
    }

    /** Clears the cue preview and drops the repository cache (e.g. when the active subtitle track changes). */
    fun clearCues() {
        loadJob?.cancel()
        loadJob = null
        clearCuesCache()
        _state.update {
            it.copy(
                cues = null,
                source = SubtitlePreviewSource.NONE,
                isLoading = false,
                isImageSubtitle = false,
                trackLabel = null,
            )
        }
    }

    /** Item-switch reset: preview cleared, cache dropped, sheet flag back down. */
    fun resetForItem() {
        clearCues()
        _state.update { it.copy(sheetVisible = false) }
    }

    private fun resolveActivePreviewSource(
        externalSubs: List<SubtitleSource>,
        selected: TrackOption?,
    ): SubtitleSource? {
        if (selected == null) return null
        val byId = selected.id?.let { id -> externalSubs.firstOrNull { it.id == id } }
        if (byId != null) return byId
        return externalSubs.firstOrNull { it.label == selected.label }
    }
}

/**
 * Resolves an embedded subtitle [TrackOption] against the active session's
 * server [com.raulshma.jellyplay.core.model.MediaStream]s into either an
 * image-subtitle marker (PGS/VOBSUB/DVB) or a Jellyfin VTT extraction
 * [SubtitleSource] (`/Videos/{id}/{sourceId}/Subtitles/{index}/Stream.vtt`).
 */
internal fun resolveEmbeddedSubtitleForCuePreview(
    selected: TrackOption,
    session: PlayerSessionState,
    playbackRepository: com.raulshma.jellyplay.core.data.repository.PlaybackRepository,
): EmbeddedSubtitleResolution? {
    val subtitleStreams = session.mediaStreams.filter {
        it.type == com.raulshma.jellyplay.core.model.StreamType.SUBTITLE
    }
    if (subtitleStreams.isEmpty()) return null

    val matchedStream = selected.streamIndex?.let { idx ->
        subtitleStreams.firstOrNull { it.index == idx }
    } ?: subtitleStreams.firstOrNull { stream ->
        val titleMatch = stream.displayTitle?.equals(selected.label, ignoreCase = true) == true ||
            stream.title?.equals(selected.label, ignoreCase = true) == true
        val langMatch = !selected.language.isNullOrBlank() &&
            stream.language?.equals(selected.language, ignoreCase = true) == true
        titleMatch || (langMatch && subtitleStreams.count { it.language.equals(selected.language, ignoreCase = true) } == 1)
    } ?: subtitleStreams.getOrNull(selected.index)
        ?: return null

    if (com.raulshma.jellyplay.feature.player.video.subtitle.JellyfinSubtitleCueRepository.isImageSubtitleCodec(matchedStream.codec)) {
        return EmbeddedSubtitleResolution.ImageTrack(matchedStream.codec)
    }

    if (session.isOffline) return null
    val itemId = session.currentItemId ?: return null
    val mediaSourceId = session.currentMediaSource?.id ?: return null
    val vttUrl = playbackRepository.buildSubtitleDeliveryUrl(
        itemId = itemId,
        mediaSourceId = mediaSourceId,
        index = matchedStream.index,
        codec = "vtt",
    )
    if (vttUrl.isBlank()) return null

    return EmbeddedSubtitleResolution.TextTrack(
        SubtitleSource(
            url = vttUrl,
            label = selected.label,
            language = selected.language ?: matchedStream.language,
            mimeType = "text/vtt",
            codec = "vtt",
            id = "embedded-${matchedStream.index}",
        ),
    )
}

package com.raulshma.jellyplay.core.data.playback

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.streaming.AdaptiveBitrateSelector
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.StreamingQuality
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Which arm of the audio track-resolution ladder wins when both a usable
 * on-disk download and the server detail exist — the ONE knob distinguishing
 * the four former hand-written ladders this module collapses:
 *
 *  - [LOCAL_WINS] — the browser/desktop order: `getMediaDetail` and
 *    `resolveLocalSource` run CONCURRENTLY; a usable local file wins
 *    (carrying the detail's metadata when the detail read succeeded);
 *    otherwise the stream arm. Both probes failing yields null.
 *  - [DETAIL_FIRST] — the Android manager's queue order: the detail read
 *    runs FIRST and alone; success takes the stream arm (the local probe
 *    never runs — even a completed download does not short-circuit a
 *    successful detail); failure publishes through `onDetailFailure`
 *    BEFORE the local probe (the manager's publish-error-before-probe
 *    quirk, preserved), then a usable local file plays as the queue-only
 *    fallback.
 */
enum class AudioTrackResolutionPrecedence {
    LOCAL_WINS,
    DETAIL_FIRST,
}

/**
 * The desktop mapping — the former app-side `DesktopAudioSourceResolver`'s
 * [ResolvedAudioTrack] construction, now a pure derivation over the shared
 * [AudioTrackResolution]:
 *
 *  - `uri` is the local RAW FILE PATH on the local arm (never a `file:`
 *    URI — mpv mis-parses the single-slash form; see [ResolvedAudioTrack]),
 *    else the stream URL — exhaustive over the sealed arms, so no
 *    neither-populated case exists to error on.
 *  - `title` is `detailTitle ?: local.title` on the local arm (the
 *    detail-failed fallback to the download's own title), else the
 *    stream arm's `detailTitle`.
 *  - `durationMs` truncates `runTimeTicks / 10_000` here because the
 *    desktop track shape is ms-denominated; every other adapter derives
 *    its own units (the core never divides — see [AudioTrackResolution]).
 */
fun AudioTrackResolution.toResolvedAudioTrack(): ResolvedAudioTrack = when (this) {
    is AudioTrackResolution.Local -> ResolvedAudioTrack(
        itemId = itemId,
        uri = local.filePath,
        isLocalFile = true,
        title = detailTitle ?: local.title,
        artist = displayArtist,
        artistId = artistId,
        album = album,
        mediaSourceId = local.download.mediaSourceId,
        durationMs = runTimeTicks?.let { it / 10_000 } ?: 0L,
        normalizationGain = normalizationGain,
        resumePositionTicks = resumePositionTicks,
    )
    is AudioTrackResolution.Stream -> ResolvedAudioTrack(
        itemId = itemId,
        uri = streamUrl,
        isLocalFile = false,
        title = detailTitle,
        artist = displayArtist,
        artistId = artistId,
        album = album,
        mediaSourceId = mediaSourceId,
        durationMs = runTimeTicks?.let { it / 10_000 } ?: 0L,
        normalizationGain = normalizationGain,
        resumePositionTicks = resumePositionTicks,
    )
}

/**
 * The ONE owner of the audio track-resolution ladder — the deep module
 * collapsing the four hand-written copies (`AudioLibraryBrowser`
 * buildPlayableMediaItem, `AudioPlaybackManager.resolvePlayTrack`,
 * `AudioCrossfader`'s pre-crossfade resolve, and the former app-side
 * desktop resolver) behind one seam. [AudioTrackResolutionPrecedence] is
 * the only knob; everything else — the concurrent probes, the
 * download-vs-stream fork (via [PlaybackSourceResolver.resolveLocalSource]),
 * and the stream-URL form — is shared.
 *
 * ## The one URL form
 *
 * The stream arm builds its URL through the single shared
 * [PlaybackRepository.getStreamUrl] overload with the browser/desktop
 * arguments: `useAudioEndpoint = false` (the `/Videos/{id}/stream?static=true&…`
 * shape, never a second URL form) and `maxBitrate = tier.targetKbps * 1000`
 * from [AdaptiveBitrateSelector.resolveBitrate] over the persisted
 * [StreamingQuality] preference. The crossfade previously built its URL
 * through `PlaybackSourceResolver`'s default overload (no tier cap) after
 * a SECOND detail fetch; it now rides this same tier-capped form in the
 * core's one fetch — the declared crossfade unification.
 *
 * ## Ticks
 *
 * Like [PlaybackSourceResolver], this module works in ticks and never
 * divides them: [AudioTrackResolution.runTimeTicks] /
 * [AudioTrackResolution.resumePositionTicks] ride raw, and each adapter
 * derives ms/seconds at its boundary. The one conversion INWARD is
 * [resolve]'s [startPositionMs] input — ms, exactly as the desktop seam
 * and the browser ladder accepted it — converted `* 10_000` inside the
 * stream-URL build (0 when at position 0, so position 0 never requests a
 * mid-stream start).
 *
 * ## What stays at the adapters
 *
 * - **MediaItem / artwork shaping** — the browser's local-vs-stream
 *   artwork arms (the stream arm's throw-propagating read), the
 *   crossfader's artwork + secondary-player build: platform UI state, not
 *   resolution.
 * - **The manager's queue choreography** — publish/append/load/report
 *   ride [AudioPlayPath]; only its resolve ladder folds in here.
 * - **Ticks↔ms derivations** (above) and the desktop [ResolvedAudioTrack]
 *   mapping ([toResolvedAudioTrack]).
 */
class AudioTrackResolutionCore(
    /** The detail-read family seam. */
    private val detailFeed: DetailFeed,
    private val playbackRepository: PlaybackRepository,
    private val playbackSourceResolver: PlaybackSourceResolver,
    private val adaptiveBitrateSelector: AdaptiveBitrateSelector,
    private val streamingQualityProvider: suspend () -> StreamingQuality,
) {

    /**
     * Resolves [itemId] under [precedence] — see
     * [AudioTrackResolutionPrecedence] for the two ladders. Returns null
     * when nothing playable exists (LOCAL_WINS: both probes failed;
     * DETAIL_FIRST: the detail failed and no usable local file exists).
     *
     * [onDetailFailure] fires ONLY on the DETAIL_FIRST failure path,
     * BEFORE the local probe (the manager publishes its load error there,
     * in the historical order, and the publish stands even when the local
     * fallback then succeeds). It receives the detail fetch's exception
     * (null only if the Result carried none). LOCAL_WINS never invokes it:
     * the concurrent probes have no publication order to preserve — the
     * crossfade reads [AudioTrackResolution.detailFailed] instead.
     */
    suspend fun resolve(
        itemId: String,
        startPositionMs: Long = 0L,
        precedence: AudioTrackResolutionPrecedence = AudioTrackResolutionPrecedence.LOCAL_WINS,
        onDetailFailure: suspend (Throwable?) -> Unit = {},
    ): AudioTrackResolution? = when (precedence) {
        AudioTrackResolutionPrecedence.LOCAL_WINS -> resolveLocalWins(itemId, startPositionMs)
        AudioTrackResolutionPrecedence.DETAIL_FIRST -> resolveDetailFirst(itemId, startPositionMs, onDetailFailure)
    }

    /**
     * LOCAL_WINS: detail + local run CONCURRENTLY (the browser/desktop
     * semantics — both probes always run, so a detail success is
     * observable even when the local file wins). Local wins; else the
     * stream arm; both failing yields null.
     */
    private suspend fun resolveLocalWins(itemId: String, startPositionMs: Long): AudioTrackResolution? =
        coroutineScope {
            val detailJob = async { detailFeed.getMediaDetail(itemId, force = false).getOrNull() }
            val localJob = async { playbackSourceResolver.resolveLocalSource(itemId) }
            val detail = detailJob.await()
            val local = localJob.await()

            if (local != null) {
                return@coroutineScope localResolution(itemId, detail, local, localOnlyFallback = false)
            }
            if (detail == null) return@coroutineScope null
            streamResolution(itemId, detail, startPositionMs)
        }

    /**
     * DETAIL_FIRST: the detail read runs first and alone. Success takes
     * the stream arm (the URL is built the same shared way — a cheap
     * string the manager adapter may ignore; its engine load re-resolves
     * through the browser ladder exactly as before). Failure invokes
     * [onDetailFailure] BEFORE the local probe, then the queue-only local
     * fallback: local arm with `localOnlyFallback = true`, else null.
     */
    private suspend fun resolveDetailFirst(
        itemId: String,
        startPositionMs: Long,
        onDetailFailure: suspend (Throwable?) -> Unit,
    ): AudioTrackResolution? {
        val detailResult = detailFeed.getMediaDetail(itemId, force = false)
        val detail = detailResult.getOrNull()
        if (detail != null) return streamResolution(itemId, detail, startPositionMs)

        onDetailFailure(detailResult.exceptionOrNull())
        val local = playbackSourceResolver.resolveLocalSource(itemId) ?: return null
        return localResolution(itemId, detail = null, local = local, localOnlyFallback = true)
    }

    /** The local arm: metadata from the detail when one was read, the download's own otherwise. */
    private fun localResolution(
        itemId: String,
        detail: MediaDetail?,
        local: ResolvedPlaybackSource.Local,
        localOnlyFallback: Boolean,
    ): AudioTrackResolution {
        val item = detail?.item
        return AudioTrackResolution.Local(
            itemId = itemId,
            local = local,
            detailTitle = item?.name,
            localOnlyFallback = localOnlyFallback,
            detailFailed = detail == null,
            displayArtist = item?.albumArtist
                ?: item?.artistItems?.firstOrNull()?.name
                ?: "",
            lyricArtistName = item?.albumArtist
                ?: item?.artistItems?.firstOrNull()?.name,
            artistId = item?.artistItems?.firstOrNull()?.id,
            album = item?.album,
            normalizationGain = item?.normalizationGain,
            runTimeTicks = item?.runTimeTicks,
            resumePositionTicks = item?.playbackPositionTicks,
        )
    }

    /** The stream arm: the one tier-capped URL form over the FIRST media source. */
    private suspend fun streamResolution(
        itemId: String,
        detail: MediaDetail,
        startPositionMs: Long,
    ): AudioTrackResolution {
        val source = detail.mediaSources.firstOrNull()
        val tier = adaptiveBitrateSelector.resolveBitrate(streamingQualityProvider())
        val url = playbackRepository.getStreamUrl(
            itemId = itemId,
            mediaSourceId = source?.id ?: "",
            startTimeTicks = if (startPositionMs > 0) startPositionMs * 10_000 else 0L,
            maxBitrate = tier.targetKbps * 1000,
            useAudioEndpoint = false,
        )
        return AudioTrackResolution.Stream(
            itemId = itemId,
            streamUrl = url,
            detailTitle = detail.item.name,
            mediaSourceId = source?.id,
            displayArtist = detail.item.albumArtist
                ?: detail.item.artistItems.firstOrNull()?.name
                ?: "",
            lyricArtistName = detail.item.albumArtist
                ?: detail.item.artistItems.firstOrNull()?.name,
            artistId = detail.item.artistItems.firstOrNull()?.id,
            album = detail.item.album,
            normalizationGain = detail.item.normalizationGain,
            runTimeTicks = detail.item.runTimeTicks,
            resumePositionTicks = detail.item.playbackPositionTicks,
        )
    }
}

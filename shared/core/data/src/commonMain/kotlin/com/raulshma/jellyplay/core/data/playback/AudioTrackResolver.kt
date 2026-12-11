package com.raulshma.jellyplay.core.data.playback

/**
 * One resolved, playable audio track — the JVM twin of what the Android
 * audio path carries inside a media3 `MediaItem` (URI + metadata).
 *
 * [uri] is EITHER an absolute filesystem path ([isLocalFile] = true — see
 * the V2b mpv note in the desktop resolver: single-slash `file:/C:/…` URIs
 * are mis-parsed by mpv, so the raw path is handed over instead of the
 * `Uri.fromFile` string Android uses) or the Jellyfin stream URL
 * ([isLocalFile] = false).
 *
 * Relocated beside the queue chassis (from apps/desktop's
 * DesktopAudioSourceResolver.kt) when `DesktopAudioQueueManager` itself
 * moved into this module's jvmMain: the manager's resolution seam
 * ([AudioTrackResolver]) returns this shape, so the pair travels together.
 * The desktop RESOLVER impl folded into the shared
 * `AudioTrackResolutionCore` (core:data jvmShared) — its
 * [AudioTrackResolution.toResolvedAudioTrack] mapping is the desktop seam.
 */
data class ResolvedAudioTrack(
    val itemId: String,
    val uri: String,
    val isLocalFile: Boolean,
    val title: String,
    val artist: String,
    val artistId: String?,
    val album: String?,
    val mediaSourceId: String?,
    val durationMs: Long,
    val normalizationGain: Float?,
    /** Server-reported resume position (10 kHz ticks), if any. */
    val resumePositionTicks: Long?,
)

/**
 * The resolved answer to "what plays this audio item" — the ONE sealed
 * shape the shared resolution core (`AudioTrackResolutionCore`,
 * core:data jvmShared) hands every adapter, with the detail-derived and
 * local-derived fields carried SEPARATELY so each adapter derives its
 * titles exactly as it did when it owned its own ladder (the browser's
 * `detailTitle ?: local.title`, the desktop track's same fallback, the
 * manager's detail-arm publish).
 *
 * The sealed arms make illegal combinations unrepresentable — there is no
 * "local file AND stream URL", no null local payload on the local arm,
 * and no null stream URL / null detail title on the stream arm, so
 * adapters branch once with an exhaustive `when` instead of reconciling
 * parallel booleans/nullables (and never need `!!`):
 *
 *  - [Local]: a completed on-disk download won. Its media source id is
 *    `local.download.mediaSourceId` (never a server source id). The
 *    detail-derived fields carry whatever the concurrent/sequential
 *    detail read produced — all null/empty when the detail fetch failed
 *    ([detailFailed] = true, [Local.detailTitle] null).
 *    [Local.localOnlyFallback] is true ONLY on the DETAIL_FIRST
 *    detail-failed local arm (the Android manager's queue-only
 *    fallback) — the LOCAL_WINS local arm never sets it, even when the
 *    detail read failed alongside.
 *  - [Stream]: the detail fetch succeeded and the stream URL was built
 *    through the one shared `PlaybackRepository.getStreamUrl` form.
 *    [Stream.mediaSourceId] is the chosen (first) media source's id, or
 *    null when the detail carried no sources. [detailFailed] is always
 *    false here.
 *
 * [detailFailed] is true whenever the detail read failed, on either
 * precedence, on the local arm (the crossfade reads it to preserve its
 * detail-failure skip).
 *
 * Note the crossfade-local delta: within [Local], the crossfader's local
 * probe now runs CONCURRENTLY with its detail read (DB + file checks
 * only, no network) instead of after a detail failure. The outcome is
 * unchanged — a failed detail still skips the crossfade (the [Local]
 * arm arrives with [detailFailed] = true) — only the probe's timing is
 * concurrent now.
 *
 * Ticks are never divided here — [runTimeTicks]/[resumePositionTicks]
 * ride in 10 kHz ticks and each adapter derives its ms/seconds exactly
 * as before (the manager truncates `ticks / 10_000`; its lyrics duration
 * needs the untruncated ticks as a Double).
 */
sealed interface AudioTrackResolution {
    val itemId: String
    val detailFailed: Boolean

    /** `albumArtist ?: artistItems.firstOrNull()?.name ?: ""` — the display coalesce. */
    val displayArtist: String

    /** The same chain WITHOUT the `?: ""` — the nullable lyrics-fetch coalesce. */
    val lyricArtistName: String?
    val artistId: String?
    val album: String?
    val normalizationGain: Float?
    val runTimeTicks: Long?
    val resumePositionTicks: Long?

    /** A completed on-disk download won; [local] is its resolved source. */
    data class Local(
        override val itemId: String,
        val local: ResolvedPlaybackSource.Local,
        /** The detail item's name; null when the detail read failed. */
        val detailTitle: String?,
        val localOnlyFallback: Boolean,
        override val detailFailed: Boolean,
        override val displayArtist: String,
        override val lyricArtistName: String?,
        override val artistId: String?,
        override val album: String?,
        override val normalizationGain: Float?,
        override val runTimeTicks: Long?,
        override val resumePositionTicks: Long?,
    ) : AudioTrackResolution

    /** The detail read succeeded; [streamUrl] is the one tier-capped `useAudioEndpoint = false` URL form over the chosen (first) media source. */
    data class Stream(
        override val itemId: String,
        val streamUrl: String,
        val detailTitle: String,
        val mediaSourceId: String?,
        override val detailFailed: Boolean = false,
        override val displayArtist: String,
        override val lyricArtistName: String?,
        override val artistId: String?,
        override val album: String?,
        override val normalizationGain: Float?,
        override val runTimeTicks: Long?,
        override val resumePositionTicks: Long?,
    ) : AudioTrackResolution
}

/**
 * Per-item stream resolution seam for the desktop audio queue manager
 * (`DesktopAudioQueueManager`, core:data jvmMain). Kept a fun-interface so
 * the queue manager's unit tests can substitute local WAV fixtures without
 * standing up the repository cluster. The production impl is the shared
 * resolution core's `toResolvedAudioTrack` mapping (bound in
 * apps/desktop's `DesktopPlayerModule`) — the same `PlaybackRepository.getStreamUrl`
 * overload + adaptive bitrate tier the Android audio browser builds its
 * media3 `MediaItem`s from.
 */
fun interface AudioTrackResolver {
    suspend fun resolve(itemId: String, startPositionMs: Long): ResolvedAudioTrack?
}

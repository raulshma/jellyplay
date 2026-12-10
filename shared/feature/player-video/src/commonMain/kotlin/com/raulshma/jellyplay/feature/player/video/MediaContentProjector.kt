package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.repository.LyricsRepository
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.datastore.volume.VolumeProfileStore
import com.raulshma.jellyplay.core.model.ChapterInfo
import com.raulshma.jellyplay.core.model.LyricsLine
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaStreamSelection
import com.raulshma.jellyplay.feature.player.video.engine.MediaEngine
import com.raulshma.jellyplay.feature.player.video.state.MediaContentState
import kotlinx.coroutines.CoroutineScope

/**
 * Owns the [MediaContentState] slice's writes — the single writer seam the
 * `EpisodeNavigator.updateEpisodes` shape established. Every site that used
 * to hand-copy `it.copy(media = it.media.copy(…))` inside the ViewModel now
 * routes through one command here: the session-state mirror, the detail
 * apply, the refreshed-detail (subtitle download/upload) path, the resolved
 * stream URL and the companion-lyrics writes.
 *
 * It is also the fold target of the session-state collector's residue
 * (the title/subtitle mirror, the stored-selection seed and the
 * item/series-change choreography) — see [onSessionState].
 *
 * **Owns the detail-application cluster** ([MediaDetailProjection], the
 * former construction-cycle sibling): a fresh or refreshed
 * [MediaDetail] lands here first and fans out through the projection the
 * projector builds inside itself — detail holder → chapters → media slice →
 * episode adoption → companion lyrics → volume memory — so the former
 * projector↔projection mutual construction reference flows ONE way
 * (projection → projector callbacks; the projector is constructed first and
 * hands its own methods down). External consumers reach the cluster through
 * the [applyDetail] / [applyRefreshedDetail] forwarders.
 *
 * Compose-free and ViewModel-free: the slice write flows through the
 * [updateMedia] seam and the VM-bound collaborators stay behind constructor
 * lambdas. [onDetailRefreshed] deliberately owns the refresh ORDER —
 * detail apply → session-manager re-sync → source/stream write →
 * post-stream fan-outs — because that order was previously only implicit in
 * the VM body (see applyMediaDetailAndSourceState's comment): the session
 * manager must re-sync FIRST so mode/quality/stream-index reloads rebuild
 * the side-loaded subtitle set from the refreshed detail, and so the session
 * collector re-publishes the refreshed streams instead of reverting the
 * slice write back to the stale ones; the track rebuild runs LAST so the
 * picker reads the already-refreshed streams. Pinned by
 * [MediaContentProjectorTest]. The cross-controller fan-outs themselves
 * (aspect detection, PiP aspect, track rebuild + the armed subtitle
 * selection, the lyrics repo fetch) stay VM-side, passed in as lambdas.
 *
 * The session-fold seams below follow the [SubtitleStyleController]
 * narrow-mirror pattern (named per concern, never a generic state
 * transformer): they fire from [onSessionState] only, with the exact
 * cadence/order the VM's inline collector had.
 */
internal class MediaContentProjector(
    /** The media-slice write seam (the VM's `_uiState` mirror update). */
    private val updateMedia: ((MediaContentState) -> MediaContentState) -> Unit,
    /** Session-manager re-sync with a refreshed detail ([PlayerSessionManager.applyRefreshedDetail]). */
    private val applyRefreshedDetail: (detail: MediaDetail, attachToEngine: Boolean) -> Unit,
    /** Resolves the playing version's source for a refreshed detail ([PlayerSessionManager.matchedMediaSource]). */
    private val matchMediaSource: (MediaDetail) -> MediaSource?,
    /** Post-stream fan-outs: aspect + PiP mirrors, track rebuild, armed subtitle selection. */
    private val onStreamsRefreshed: (streams: List<MediaStream>, newSubtitleStreamIndex: Int?) -> Unit,
    /** Top-level title/subtitle mirror (the VM's residual uiState write) — EVERY emission, unguarded. */
    private val setTitleSubtitle: (title: String, subtitle: String) -> Unit,
    /** Seeds the track slice's stored-selection flags every emission ([TrackSelectionHelper.onStoredSelectionChanged]). */
    private val onStoredSelectionChanged: (MediaStreamSelection?) -> Unit,
    /** Derives the stored per-item stream selection from the cached aggregate (the SettingsProjector getItemId read pattern). */
    private val getStoredSelection: (itemId: String?) -> MediaStreamSelection?,
    /** Re-resolves the per-item/series playback preferences on an item/series change ([TrackSelectionHelper.refreshPlaybackPreferences]). */
    private val refreshPlaybackPreferences: () -> Unit,
    /** Re-resolves the session's render override for a new item ([RenderControls.onSessionItemChanged]). */
    private val onSessionItemChanged: suspend (itemId: String?, seriesId: String?) -> Unit,
    /** Launches the render poke fire-and-forget on the VM scope — never awaited, exactly like the inline collector's `launch`. */
    private val launchAsync: (block: suspend () -> Unit) -> Unit,
    // ── The owned detail-application cluster's construction inputs ──────────
    //    (passed through to the [MediaDetailProjection] this projector builds;
    //    see the class KDoc for why the cluster lives here).
    private val scope: CoroutineScope,
    private val lyricsRepository: LyricsRepository,
    /** Desktop-only volume memory reads/writes (the session's `stores.volumeProfile`). */
    private val volumeProfileStore: VolumeProfileStore,
    /** Writes the session's `@Volatile` detail holder (the getDetail seam's source). */
    private val setDetail: (MediaDetail) -> Unit,
    /** Chapters are a top-level uiState field — the projection's one direct state write. */
    private val setChapters: (List<ChapterInfo>) -> Unit,
    /** The media slice's artwork URL (the [ArtworkUrls] poster slot — item in, tagged URL out). */
    private val artworkUrl: (item: MediaItem) -> String,
    /** Optional clear-logo & disc art URL resolver for Pause Details. */
    private val resolveDetailArtwork: (detail: MediaDetail) -> PlayerDetailArtwork = { PlayerDetailArtwork() },
    /** The episode-slice adoption ([UpNextController.adoptSeasonOf]). */
    private val adoptSeasonOf: (MediaDetail) -> Unit,
    /** The active engine (volume-memory restore + capture arm). */
    private val getEngine: () -> MediaEngine?,
) {

    /**
     * The owned detail-application cluster (see the class KDoc): constructed
     * with the projector's own fold methods handed down directly — the
     * dependency flows one way, projection → projector.
     */
    private val detailProjection = MediaDetailProjection(
        scope = scope,
        lyricsRepository = lyricsRepository,
        volumeProfileStore = volumeProfileStore,
        setDetail = setDetail,
        setChapters = setChapters,
        onDetail = { detail, url, extraArt -> onDetail(detail, url, extraArt) },
        artworkUrl = artworkUrl,
        resolveDetailArtwork = resolveDetailArtwork,
        adoptSeasonOf = adoptSeasonOf,
        onLyrics = { lines -> onLyrics(lines) },
        onDetailRefreshed = { refresh -> onDetailRefreshed(refresh) },
        getEngine = getEngine,
    )

    /** The collector-fold residue: the last item/series ids seen by [onSessionState] (VM lifetime, never reset per item). */
    private var lastItemId: String? = null
    private var lastSeriesId: String? = null

    /**
     * Full detail apply through the owned projection (slice write + chapters +
     * navigator + lyrics fetch + volume memory) — the load spine's
     * `applyMediaDetail` hook body.
     */
    fun applyDetail(detail: MediaDetail) {
        detailProjection.applyDetail(detail)
    }

    /**
     * The refreshed-detail re-sync through the owned projection — the
     * subtitle download/upload path ([SubtitleManager]'s
     * `onMediaDetailRefreshed` seam).
     */
    fun applyRefreshedDetail(refresh: MediaDetailRefresh) {
        detailProjection.applyRefreshedDetail(refresh)
    }

    /** Mirrors the resolved stream URL once the load spine resolves it. */
    fun onStreamUrl(url: String) {
        updateMedia { it.copy(streamUrl = url) }
    }

    /**
     * Folds ONE session-state emission — the whole body the VM's collector
     * used to run inline, cadence- and order-identical (pinned by
     * [MediaContentProjectorTest]):
     *
     *  1. title/subtitle mirror — EVERY emission, unguarded (they are
     *     top-level uiState fields, so they ride [setTitleSubtitle], not
     *     the media slice);
     *  2. the media-slice mirror below;
     *  3. [onStoredSelectionChanged] — EVERY emission, seeded from
     *     [getStoredSelection] (the per-item override flags live in the
     *     track slice);
     *  4. on an item/series CHANGE only ([lastItemId]/[lastSeriesId] fold
     *     state, VM lifetime — starts null so the first emission fires):
     *     [refreshPlaybackPreferences] FIRST, then the [onSessionItemChanged]
     *     render poke launched fire-and-forget through [launchAsync] (never
     *     awaited — the row fetch + re-resolution + config rebuild are the
     *     controller's choreography).
     *
     * [seriesId] is the caller-derived `mediaDetail?.item?.seriesId` —
     * passed in because the VM's collector derives it for the call.
     */
    fun onSessionState(session: PlayerSessionState, seriesId: String?) {
        val itemId = session.currentItemId
        setTitleSubtitle(session.title, session.subtitle)
        updateMedia { it.copy(
            currentMediaSource = session.currentMediaSource,
            mediaStreams = session.mediaStreams,
            // Every version of the item — the Version sheet's rows (empty for
            // an offline session, whose detail carries no sources).
            mediaSources = session.mediaDetail?.mediaSources ?: emptyList(),
            playMethod = session.playMethodString,
            transcodeReasons = session.transcodeReasons,
            isDirectPlayForced = session.isDirectPlayForced,
            // Mirror the offline-source flag — the "Downloaded" badge's
            // derivation input (stats overlay + playback-info sheet).
            isOfflineSource = session.isOffline,
            // Mirror the session's series id so the per-series
            // "remember subtitle/audio" toggle row renders for episode
            // playback (footer is gated on seriesId != null). The detail
            // apply also sets this on the initial load, but this fires on
            // every session transition (e.g. next-episode autoplay) and
            // must keep it in sync even when the detail refresh lags or is
            // skipped.
            seriesId = seriesId,
        ) }
        onStoredSelectionChanged(getStoredSelection(itemId))
        // Re-resolve per-item/series language preference when the current
        // item or series changes. The cached value feeds the track slice
        // and the series-pref toggles.
        if (itemId != lastItemId || seriesId != lastSeriesId) {
            lastItemId = itemId
            lastSeriesId = seriesId
            refreshPlaybackPreferences()
            launchAsync { onSessionItemChanged(itemId, seriesId) }
        }
    }

    /**
     * Applies a detail's media fields (overview, people, artwork, ratings,
     * genres, logo/disc art, advisory tags, series id).
     * [artworkUrl] is resolved by the caller (the ArtworkUrls resolver is a VM
     * dependency); chapters and the episode-navigator/lyrics fan-outs stay
     * with [applyDetail].
     */
    fun onDetail(
        detail: MediaDetail,
        artworkUrl: String,
        detailArtwork: PlayerDetailArtwork = PlayerDetailArtwork(),
    ) {
        updateMedia { it.copy(
            overview = detail.item.overview ?: "",
            people = detail.people,
            artworkUrl = artworkUrl,
            productionYear = detail.item.year,
            officialRating = detail.item.officialRating?.trim()?.takeIf { r -> r.isNotEmpty() },
            logoImageUrl = detailArtwork.logoUrl,
            discImageUrl = detailArtwork.discUrl,
            communityRating = detail.item.communityRating?.takeIf { r -> r > 0f },
            criticRating = detail.criticRating?.takeIf { r -> r > 0f },
            genres = detail.item.genres.filter { g -> g.isNotBlank() },
            advisoryTags = extractAdvisoryTags(detail),
            seriesId = detail.item.seriesId,
        ) }
    }

    /**
     * The refreshed-detail choreography (subtitle download/upload added a new
     * stream): detail apply → session-manager re-sync → source/stream write →
     * fan-outs, in that order — see the class KDoc for why the session
     * manager goes first and the track rebuild last.
     */
    fun onDetailRefreshed(refresh: MediaDetailRefresh) {
        applyDetail(refresh.detail)
        applyRefreshedDetail(refresh.detail, refresh.attachToEngine)
        // Match the session's source id so multi-version items publish the
        // playing version's streams; offline falls back to the detail's first.
        val source = matchMediaSource(refresh.detail)
        val streams = source?.mediaStreams ?: emptyList()
        updateMedia { it.copy(
            currentMediaSource = source,
            mediaStreams = streams,
        ) }
        onStreamsRefreshed(streams, refresh.newSubtitleStreamIndex)
    }

    /** Writes the companion-lyrics lines (empty clears them — non-audio items). */
    fun onLyrics(lines: List<LyricsLine>) {
        updateMedia { it.copy(lyricsLines = lines) }
    }
}

/** Optional extra artwork URLs resolved from a [MediaDetail] for Pause Details. */
internal data class PlayerDetailArtwork(
    val logoUrl: String? = null,
    val discUrl: String? = null,
)

/**
 * Resolves clear-logo and disc artwork URLs for the playing [detail].
 * Uses explicit server image tags whenever present to avoid unnecessary 404s;
 * episodes without an own logo fall back to their containing series' logo URL.
 */
internal fun resolvePlayerDetailArtwork(
    artworkUrls: ArtworkUrls,
    detail: MediaDetail,
): PlayerDetailArtwork {
    val ownLogoTag = detail.logoImageTag?.takeIf { it.isNotBlank() }
        ?: detail.item.imageTags.logo?.takeIf { it.isNotBlank() }
    val logoUrl = when {
        ownLogoTag != null -> artworkUrls.logoFor(detail.item.id, tag = ownLogoTag)
        !detail.item.seriesId.isNullOrBlank() -> artworkUrls.logoFor(detail.item.seriesId!!)
        else -> ""
    }.takeIf { it.isNotBlank() }

    val discTag = detail.imageInfos
        .firstOrNull { it.imageType.equals("Disc", ignoreCase = true) }
        ?.imageTag
        ?.takeIf { it.isNotBlank() }
    val discUrl = discTag
        ?.let { tag -> artworkUrls.disc(detail.item, tag) }
        ?.takeIf { it.isNotBlank() }

    return PlayerDetailArtwork(logoUrl = logoUrl, discUrl = discUrl)
}

private val ADVISORY_PREFIXES = listOf("advisory:", "warning:", "cw:", "tw:", "content warning:")
private val ADVISORY_KEYWORDS = listOf(
    "violence", "gore", "blood", "language", "profanity", "nudity", "sexual",
    "sex", "drug", "substance", "alcohol", "smoking", "tobacco", "horror",
    "scary", "frightening", "strobe", "flashing", "photosensitive", "suicide",
    "self-harm", "self harm", "mature", "terror", "disturbing", "thematic",
    "crude humor", "mild peril", "peril", "intense",
)

/**
 * Extracts concise content-advisory descriptors from a [MediaDetail]'s tags
 * for the 5-second playback-start advisory card (deduplicated, capped at 4).
 */
internal fun extractAdvisoryTags(detail: MediaDetail): List<String> {
    val candidates = buildList {
        addAll(detail.item.tags)
        addAll(detail.tagItems.map { it.name })
    }
    val seen = LinkedHashSet<String>()
    val result = mutableListOf<String>()
    for (raw in candidates) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) continue
        val lower = trimmed.lowercase()
        val matchedPrefix = ADVISORY_PREFIXES.firstOrNull { lower.startsWith(it) }
        val cleaned = if (matchedPrefix != null) {
            trimmed.substring(matchedPrefix.length).trim()
        } else if (ADVISORY_KEYWORDS.any { kw -> lower.contains(kw) }) {
            trimmed
        } else {
            continue
        }
        if (cleaned.isEmpty()) continue
        val key = cleaned.lowercase()
        if (seen.add(key)) {
            result += cleaned.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
            if (result.size >= 4) break
        }
    }
    return result
}

package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.arr.ArrBridgeExternalServer
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.arr.ArrTitleStatusRow
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSnapshot
import com.raulshma.jellyplay.core.model.seerr.SeerrTitleIssuesState
import com.raulshma.jellyplay.core.model.DetailAssets
import com.raulshma.jellyplay.core.model.DetailCapabilities
import com.raulshma.jellyplay.core.model.DetailContext
import com.raulshma.jellyplay.core.model.DetailOrigin
import com.raulshma.jellyplay.core.model.ElsewhereAvailability
import com.raulshma.jellyplay.core.model.LocalSubtitleOption
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.TmdbReleaseDates
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo
import com.raulshma.jellyplay.core.model.seerr.TmdbReview

/**
 * Single-source-of-truth CONTENT state for the media-detail screen.
 *
 * Every observable screen state lives behind this data class so that:
 *  - Compose sees **atomic snapshots** — a content-load no longer triggers
 *    25+ independent recompositions as separate holders flip in sequence.
 *  - State restoration works against a single serializable object.
 *  - Tests assert against one object instead of mocking dozens of fields.
 *
 * This is deliberately the **content core** only — atomic snapshots of the
 * detail/seasons/episodes tree plus remote-discovery ephemera written solely
 * by the ViewModel body. Per-sheet action state does NOT live here: downloads,
 * playlists, collections, and resync are owned by their action helpers
 * ([DownloadLifecycleActions], [AddToTargetActions] with
 * the playlist and collection adapters, [WatchLaterActions],
 * [ResyncActions]), which publish their own `StateFlow`s and are collected
 * directly by the sheet that needs them (see the `viewModel.downloads` /
 * `viewModel.playlists` / `viewModel.collections` / `viewModel.resync`
 * seams). Re-flattening helper state back into this bag was removed — it
 * re-copied the entire state on every helper tick and froze the bag at 55
 * fields.
 */
@Immutable
data class DetailUiState(
    // Core load state — `detail` drives content visibility; [loadState] drives
    // the loading / refreshing / error overlays (only painted when there is no
    // content yet, per [com.raulshma.jellyplay.feature.details.DetailContent]).
    val detail: MediaDetail? = null,
    // Sealed load state for the core fetch. Default [DetailUiLoadState.Loaded]
    // matches the former all-false default (no loading, no refreshing, no error).
    val loadState: DetailUiLoadState = DetailUiLoadState.Loaded,
    // Whether the signed-in user may run server-side metadata actions (admin).
    // Gates the ⋮ menu's "Refresh metadata" / "Identify" entries (folded from
    // MetadataAdminActions.isAdmin in the VM's init collector — a bag field,
    // not a VM member, per the ownership ratchet).
    val canManageMetadata: Boolean = false,
    // One-shot snackbar feedback for favorite / watched / download actions is
    // surfaced via [DetailViewModel.messages] (SharedFlow<DetailMessage>), not
    // here — see [DetailMessage].
    // ── Unified-provider fields ───────────────────────────────────────────
    // The source origin of the current snapshot (REMOTE / LOCAL_OFFLINE_MODE /
    // LOCAL_REMOTE_FAILURE). Drives source-aware rendering and gates remote-only
    // side effects. Null until the first snapshot lands.
    val origin: DetailOrigin? = null,
    // Carries the attached download, sync state, series aggregate and connectivity.
    // Source of the download-info card and local-management affordances.
    val detailContext: DetailContext? = null,
    // Capability set for the current snapshot (what the UI may offer). Defaults
    // to all-false until a snapshot resolves; the Compose default lives in
    // [Companion.DefaultCapabilities].
    val capabilities: DetailCapabilities = DefaultCapabilities,
    // Local presentation artwork (on-disk poster/backdrop paths + cast portraits)
    // resolved ahead of the server-image fallback for local origins.
    val assets: DetailAssets = DetailAssets(),
    // Manifest-backed external subtitles selectable for local playback.
    val localSubtitles: List<LocalSubtitleOption> = emptyList(),
    // The currently-selected local subtitle stream index (null = none/disabled).
    // Independent from [selectedSubtitleIndex], which is the REMOTE stream index.
    val selectedLocalSubtitleIndex: Int? = null,
    // Series content
    val seasons: List<MediaItem> = emptyList(),
    val episodes: Map<String, List<MediaItem>> = emptyMap(),
    val fetchedSeasonIds: Set<String> = emptySet(),
    // Every episode across [seasons] in canonical playback order. Mirrors the
    // provider snapshot's sortedEpisodes so smart-play resolution and playlist
    // expansion read from the UI state instead of a local catalogue snapshot.
    val sortedEpisodes: List<MediaItem> = emptyList(),
    // Music content
    val albumTracks: List<MediaItem> = emptyList(),
    // Collection content
    val collectionItems: List<MediaItem> = emptyList(),
    // Playlist content (ordered MediaItems paired with playlistItemId for mutations)
    val playlistState: PlaylistEntriesState = PlaylistEntriesState(),
    /** Similar/related items — fetched separately from the core detail so the
     *  screen can render incrementally (title/poster/cast first, similar after). */
    val relatedItems: List<MediaItem> = emptyList(),
    /** Special features / extras (featurettes, deleted scenes, interviews, etc.)
     *  sourced from Jellyfin's `/Items/{id}/SpecialFeatures` endpoint. Tapping an
     *  extra plays it in the video player. Remote-only — empty for a local origin. */
    val specialFeatures: List<MediaItem> = emptyList(),
    /** LOCAL-origin "More like this": on-device titles sharing a genre/studio,
     *  surfaced so a downloaded item isn't a discovery island offline. Empty for
     *  a remote origin (which uses [relatedItems]). */
    val localRelatedItems: List<MediaItem> = emptyList(),
    /** True when the resolved item has an INTRO media segment (intro skip
     *  available). Fetched alongside [relatedItems] so the player's segment cache
     *  is pre-warmed and the detail chip can render before playback. Remote-only. */
    val hasIntroSegment: Boolean = false,
    /** True when the resolved item has an OUTRO (credits) media segment. Paired
     *  with [hasIntroSegment] to drive the detail-side skip chip. Remote-only. */
    val hasCreditSegment: Boolean = false,
    /** Cinema / Digital / Physical release dates from TMDB (`MOVIE` only). */
    val releaseDates: TmdbReleaseDates? = null,
    /** Cross-region TMDB streaming availability ("Where to Watch / Elsewhere"). */
    val elsewhere: ElsewhereAvailability? = null,
    // ── jellyfin-plugin-jellyplay companion sections (ADR 0010) ──
    // All three reset to empty on navigation/refresh (the clearedForReload
    // defaults) and stay empty on ANY plugin failure — silent absence, never
    // an error surface (the plugin contract's gating rule).
    /** Aggregated external ratings (mdblist) for the item's IMDb id, as the
     *  server sent them (source + score entries). Empty = section absent. */
    val pluginRatings: List<com.raulshma.jellyplay.core.model.JellyPlayPluginRating> = emptyList(),
    /** DoesTheDogDie warnings for this title; null = section absent. */
    val contentWarnings: com.raulshma.jellyplay.core.model.DtddWarnings? = null,
    /** The user's tracked DTDD trigger names. */
    val dtddTrackedTriggers: List<String> = emptyList(),
    /** Wikidata detailed awards for this title; empty = section absent. */
    val wikidataAwards: List<com.raulshma.jellyplay.core.model.WikidataAward> = emptyList(),
    /** Chart ribbons for this title; null = no ribbons. */
    val awardRibbons: com.raulshma.jellyplay.core.model.AwardRibbons? = null,
    /** Server-scored "More like this" ([JellyPlayPluginFeatures.Recommendations]),
     *  hydrated into displayable items the shared poster row renders. Empty =
     *  section absent; the stock relatedItems row stays in place beside it. */
    val pluginSimilarItems: List<MediaItem> = emptyList(),
    /** True only when the capabilities handshake said the plugin registered
     *  into the host's similar-items pipeline (Jellyfin 12+ hosts) — there the
     *  stock endpoint returns the SAME scored list, so the stock row is
     *  suppressed to avoid a duplicate. False on pre-12 hosts / older plugins:
     *  the two lists differ and both rows render. */
    val pluginSimilarSuppressesStock: Boolean = false,
    /** Anime filler/mixed/recap badges for the current series' episode numbers
     *  ([JellyPlayPluginFeatures.AnimeMarkers]). Rendered on episode rows in
     *  the seasons section; empty = no badges anywhere. */
    val animeMarkers: Map<Int, AnimeBadgeKind> = emptyMap(),
    /** Per-season TMDB episode scores ([JellyPlayPluginFeatures.Ratings]),
     *  keyed season id → (episode number → ratings). Rendered as compact
     *  score chips on the seasons section's episode rows plus the season
     *  header's average; empty = no scores anywhere. */
    val seasonRatings: Map<String, Map<Int, com.raulshma.jellyplay.core.model.JellyPlayEpisodeScore>> = emptyMap(),
    /** The no-plugin external-ratings strip values (Seerr first, TMDB
     *  fallback), resolved by the `externalRatings` enrichment. [DetailExternalRatings.isEmpty]
     *  = strip absent (pref off / no source resolved — silent absence). */
    val externalRatings: DetailExternalRatings = DetailExternalRatings(),
    /** The plugin dedupe flag — true when the `externalRatings`
     *  enrichment's synchronous [JellyPlayPluginFeatures.Ratings] probe came
     *  back live. Suppresses the external-ratings chips exactly when the plugin ratings row
     *  actually renders (the pluginSimilarSuppressesStock mirror). */
    val externalRatingsSuppressedByPlugin: Boolean = false,
    /** The "More in this collection" franchise rows — up to two BoxSets
     *  containing the loaded item, each hydrated with its members in the
     *  server's default order (the current item filtered out). Empty = section
     *  absent (pref off / remote discovery off / no BoxSet ancestor / empty
     *  hydration — silent absence). */
    val franchiseCollections: List<FranchiseCollection> = emptyList(),
    /** The series' unaired episodes (`GET /Shows/Upcoming` scoped to the
     *  series, `parentId` = the SERIES id). SERIES detail only. Empty = strip
     *  absent (pref off / not a series / no upcoming episodes — silent
     *  absence). */
    val upcomingEpisodes: List<MediaItem> = emptyList(),
    /** The CURRENT series' new-episode notification opt-in — mirrored
     *  from NotificationStore's seriesConfigs by the VM's collector (an
     *  episode resolves to its parent series, a series to itself). Drives the
     *  ⋮ menu entry's checkmark state and the upcoming rows' bell. False = not
     *  opted in / desktop (where the surfaces are hidden anyway). */
    val seriesNotificationsEnabled: Boolean = false,
    /** Whether ambient theme audio is currently playing — the top-bar
     *  mute chip's visibility gate (folded from the theme-music seam's
     *  playing flow). False on desktop (the no-op seam never plays). */
    val themeMusicPlaying: Boolean = false,
    // Spoiler Guard: folded from the repository snapshot + the
    // current session by the VM's combine (the themeMusicPlaying precedent).
    // The toggle entry renders only when [spoilerGuardToggleAvailable].
    /** Whether the current item (or its series) is spoiler-protected for this user. */
    val spoilerGuardEnabled: Boolean = false,
    /** Whether the repository seam is wired (unwired tests park the entry hidden). */
    val spoilerGuardToggleAvailable: Boolean = false,
    /** The disable-confirmation dialog is up (cleared before the write dispatches). */
    val spoilerDisableConfirmPending: Boolean = false,
    // Hidden Content: the global-hide verdict for the current
    // item, folded from the hidden repository snapshot like the spoiler leaf.
    /** Whether the current item is hidden everywhere for this user. */
    val hiddenContentEnabled: Boolean = false,
    /** Whether the hidden seam is wired (the ⋮ entry's gate). */
    val hiddenToggleAvailable: Boolean = false,
    /** The hide-confirmation dialog is up (cleared before the write dispatches). */
    val hiddenHideConfirmPending: Boolean = false,
    /** The franchise rows the user eye-hid, keyed per detail item
     *  (itemId → the hidden collection ids). Session memory: it survives
     *  navigation and pull-to-refresh (a surviving leaf of [clearedForReload])
     *  but not a process restart — cross-launch persistence would need a
     *  store slice, which is a separate change. */
    val hiddenFranchiseCollections: Map<String, Set<String>> = emptyMap(),
    // Smart play (continue-watching / next-up computed target)
    val smartPlayTarget: SmartPlayTarget? = null,
    // Stream selection (audio/subtitle indices persisted across sessions)
    val selectedSubtitleIndex: Int? = null,
    val selectedAudioIndex: Int? = null,
    // Seerr discovery (recommendations / similar / videos / TMDB reviews)
    val seerrRecommendations: List<SeerrSearchItem> = emptyList(),
    val seerrSimilar: List<SeerrSearchItem> = emptyList(),
    /**
     * The first Seerr companion-leg failure of the current load (its
     * user-facing message), or null when no Seerr section failed. Set by
     * the companion load's failure seam (connected fork only) and rendered
     * by the bottom Seerr-error section instead of the sections silently
     * vanishing; reset with the lists at every companion load start.
     */
    val seerrSectionError: String? = null,
    val relatedVideos: List<SeerrRelatedVideo> = emptyList(),
    /**
     * The merged trailer list — server-hosted local trailers wrapped as
     * [TrailerEntry.Local] plus the TMDB/Seerr videos as [TrailerEntry.Remote]
     * — ordered by the `preferLocalTrailers` pref (locals first when on,
     * today's remote-first order when off). Written by the `trailers`
     * enrichment (local fetch) and re-merged by the TMDB videos landing
     * ([DetailViewModel.foldCompanionLanding]); [relatedVideos] stays the raw
     * remote list. Empty until either source resolves.
     */
    val trailers: List<TrailerEntry> = emptyList(),
    /**
     * The resolved stream URL of the item's server ThemeVideo clip —
     * the ambient clip the detail hero prefers over the YouTube embed when
     * the platform can render it (desktop no-ops to the static backdrop).
     * Written by the `themeVideo` enrichment (only while `trailerAutoplay`
     * is on — without it no mount ever reads the URL); null until then and
     * reset on navigation/refresh (not a surviving leaf).
     */
    val themeVideoStreamUrl: String? = null,
    val tmdbReviews: List<TmdbReview> = emptyList(),
    val isSeerrConnected: Boolean = false,
    val isSeerrRecommendationsEnabled: Boolean = false,
    /** The report-issue menu entry's master switch (the `showReportButton` preference). */
    val showSeerrReportButton: Boolean = false,
    /** Badges/tints the report entry with its open-issue count (the `showIssueIndicator` preference). */
    val showSeerrIssueIndicator: Boolean = false,
    /** The per-title issue surface's snapshot (badge + report modal), folded from the VM's holder. */
    val seerrTitleIssues: SeerrTitleIssuesState = SeerrTitleIssuesState(),
    // Seerr request flow (radarr/sonarr picker + result banner) — the holder's
    // single snapshot, folded in as-is so a new holder field never re-adds a
    // mirror here.
    val seerrRequest: SeerrRequestSnapshot = SeerrRequestSnapshot(),
    // Resolved once per series load (in loadItem) so the DetailViewModel's
    // canManageSeries combine stays a pure derivation over snapshot state
    // instead of issuing network I/O on every identity tick.
    val sonarrServersResolved: Boolean = false,
    // *arr menu state, written by the widened arrServerResolve arm:
    // the Radarr twin of the latch above, the retained resolved summary (the
    // admin status dropdown's instance list), and the tracked probes
    // (true/false once probed; null = not probed yet / probe failed).
    val radarrServersResolved: Boolean = false,
    val arrServersSummary: ArrServiceSummary? = null,
    val arrMovieTracked: Boolean? = null,
    val arrSeriesTracked: Boolean? = null,
    // The admin status dropdown's rows (title-status fold + Bazarr instances),
    // loaded lazily on first open via DetailUiEvent.LoadArrTitleStatus.
    val arrTitleStatusRows: List<ArrTitleStatusRow> = emptyList(),
    val arrTitleStatusLoaded: Boolean = false,
    val bazarrBridgeServers: List<ArrBridgeExternalServer> = emptyList(),
    // Live *arr download progress for the current item, folded
    // from the hoisted ArrProgressStore in the VM's combine; null = not downloading.
    val arrProgressFraction: Float? = null,
    /**
     * The direct-queue row's remaining-time text for the current item
     * (server-span string, e.g. "00:12:34"); null when no direct row is
     * downloading. Rides beside [arrProgressFraction] in the chip row.
     */
    val arrProgressTimeLeft: String? = null,
    /** Import-pickup successor for the current item — the screen redirects to it. */
    val arrSuccessorItemId: String? = null,
    // Book-only extras (BOOK media type, null otherwise): the resolved format,
    // the local TOC cache (contents + page count), and the reader marks
    // counts. Written by the VM's loadBookExtras — the cache row comes from
    // the reader's write-through or the local-file probe; null/empty until
    // then and the sections hide.
    val book: BookDetailState? = null,
) {
    /**
     * Everything the detail screen renders for a BOOK item beyond the shared
     * header/actions: resolved file format, cached table of contents and
     * page count (from the reader's write-through or the local-file probe),
     * and the local reader-marks counts.
     */
    @Immutable
    data class BookDetailState(
        val format: com.raulshma.jellyplay.core.model.BookFormat,
        val toc: List<com.raulshma.jellyplay.core.model.BookTocEntry> = emptyList(),
        /** Paged book page count (0 = reflowable/unknown). */
        val pageCount: Int = 0,
        val bookmarkCount: Int = 0,
        val highlightCount: Int = 0,
    )
    /**
     * One franchise row: a BoxSet containing the loaded item plus its
     * members in the server's default order. [members] never contains the
     * loaded item itself (self-filtered by the `franchise` enrichment) and is
     * never empty (empty hydrations drop the row at write time), so the
     * renderer's "More in {name}" row and its "play in order" action always
     * have content behind them.
     */
    @Immutable
    data class FranchiseCollection(
        val id: String,
        val name: String,
        val members: List<MediaItem>,
    )

    /**
     * One entry of the merged trailer list — either a server-hosted
     * local trailer (a playable library [MediaItem]; dispatches to the full
     * player session, the libmpv path on desktop) or a remote TMDB/Seerr
     * video ([SeerrRelatedVideo]; dispatches to the inline YouTube dialog,
     * embed failure falling back to the external URL). The [mergeTrailerEntries]
     * order encodes the `preferLocalTrailers` pref.
     */
    @Immutable
    sealed interface TrailerEntry {
        /** A server-hosted local trailer (parental-filtered by the network wrapper). */
        data class Local(val mediaItem: MediaItem) : TrailerEntry

        /** A remote TMDB/Seerr video (the type the videos leg has always produced). */
        data class Remote(val video: SeerrRelatedVideo) : TrailerEntry
    }

    /**
     * The navigation/refresh reset, declared once (the
     * `VideoPlayerUiState.keepAcrossItems()` precedent): the surviving leaves
     * are exactly the constructor arguments here — everything else resets to
     * its default.
     *
     *  - [keepDetail] `true` models pull-to-refresh: the current [detail]
     *    stays visible under [DetailUiLoadState.Refreshing] while the
     *    provider re-resolves (every subsidiary slice is still cleared so
     *    fresh data replaces it wholesale). `false` models navigation to a
     *    new item: content drops and the [DetailUiLoadState.Loading] veil
     *    paints.
     *  - [isSeerrConnected] / [isSeerrRecommendationsEnabled] /
     *    [seerrRequest] are connection/session-level Seerr leaves, not
     *    per-item content — they survive the reset (and are in any case
     *    re-folded onto the published uiState by the ViewModel's outer
     *    combine; the core flow this reset runs on never writes them).
     *  - [hiddenFranchiseCollections] is session memory (eye-hides keyed
     *    per item): the hide must survive a pull-to-refresh AND navigation
     *    away and back, so it rides the surviving leaves too.
     *
     * Every content family resets wholesale — [sortedEpisodes] included: it
     * is the episodes family's canonical-order sibling, and the former
     * inline reset cleared seasons/episodes/fetchedSeasonIds but not the
     * sorted mirror, so the previous series' episode list survived
     * navigation and could feed smart-play resolution for the next item.
     * Segment availability ([hasIntroSegment] / [hasCreditSegment]) is only
     * re-populated on the REMOTE success path of the ViewModel's remote side
     * effects; it resets here so a navigation to a LOCAL item (or a failed
     * REMOTE fetch) can't leave the prior item's "skip available" chip
     * stale.
     */
    fun clearedForReload(keepDetail: Boolean): DetailUiState = DetailUiState(
        detail = if (keepDetail) detail else null,
        loadState = if (keepDetail) DetailUiLoadState.Refreshing else DetailUiLoadState.Loading,
        isSeerrConnected = isSeerrConnected,
        isSeerrRecommendationsEnabled = isSeerrRecommendationsEnabled,
        showSeerrReportButton = showSeerrReportButton,
        showSeerrIssueIndicator = showSeerrIssueIndicator,
        seerrTitleIssues = seerrTitleIssues,
        seerrRequest = seerrRequest,
        hiddenFranchiseCollections = hiddenFranchiseCollections,
    )

    @Immutable
    data class SmartPlayTarget(
        val episode: MediaItem,
        val label: String,
        val startPositionTicks: Long,
        // Primary image URL for the targeted episode, precomputed in the VM so the
        // Up Next card can render a thumbnail without an image-url dependency.
        val primaryImageUrl: String? = null,
        val labelKind: LabelKind? = null,
    ) {
        val isNextUpOrResume: Boolean
            get() = labelKind == LabelKind.RESUME_EPISODE ||
                labelKind == LabelKind.NEXT_UP_EPISODE ||
                (startPositionTicks > 0L && !episode.isPlayed)
    }

    companion object {
        /**
         * Capability set used before any snapshot resolves and as the Compose
         * default. All-false: nothing remote-only is offered until a snapshot
         * confirms the source. Local-management flags flip on only when a
         * completed download is attached.
         */
        val DefaultCapabilities: DetailCapabilities = DetailCapabilities(
            remoteDiscovery = false,
            remoteStreamSelection = false,
            localSubtitleSelection = false,
            localStreamInfo = false,
            personNavigation = false,
            studioNavigation = false,
            smartPlay = false,
            remoteWorkAllowed = false,
            localDownloadManagement = false,
            tagNavigation = false,
            chapters = false,
        )
    }
}

/**
 * Sealed load state for [DetailUiState.loadState]. Collapses the former
 * `isLoading` / `isRefreshing` / `error` / `isAccessDenied` field soup into a
 * single mutually-exclusive state so the screen renders exactly one overlay
 * treatment. [DetailUiState.detail] stays a separate field and remains the
 * single authority for content visibility — a load state is only surfaced when
 * there is no content yet.
 */
sealed interface DetailUiLoadState {
    /** Full-screen loading — no content yet. */
    data object Loading : DetailUiLoadState
    /** Pull-to-refresh; content stays visible underneath. */
    data object Refreshing : DetailUiLoadState
    data class Error(
        val message: String,
        val accessDenied: Boolean,
        val unavailableOffline: Boolean = false,
    ) : DetailUiLoadState
    /** Load complete (incl. LOCAL_REMOTE_FAILURE origin — rendered silently, by decision). */
    data object Loaded : DetailUiLoadState
}

/**
 * Fetch phases for a playlist's entries on [DetailUiState]. The screen
 * sweeps every page on open, so there is no "loading more" phase: [Loading]
 * lasts the whole sweep (rows already on screen stay rendered while
 * [PlaylistEntriesState.hasMore] still reads true) and [Loaded] lands once,
 * with the last page.
 *
 * [Loading] is therefore also the screen's one read for "this list is not
 * final yet": it holds while a sweep reads and after an optimistic
 * move/remove supersedes one, until the re-sweep that move/remove owes
 * has run ([PlaylistEntriesState.supersedeSweep]).
 */
sealed interface PlaylistEntriesPhase {
    data object Idle : PlaylistEntriesPhase
    data object Loading : PlaylistEntriesPhase
    data object Loaded : PlaylistEntriesPhase
    data class Failed(val message: String?) : PlaylistEntriesPhase
}

/**
 * Ordered entries and lifecycle state for a `MediaType.PLAYLIST` detail
 * screen. The list is swept to the server's total on open; [hasMore] is
 * true only while that sweep is still running (or stopped on a failed page,
 * with [phase] [PlaylistEntriesPhase.Failed]).
 *
 * [totalCount] is the server's, entries the parental rating withholds never
 * join [entries], so a complete sweep can hold fewer rows than the total.
 * That is why [hasMore] reads [phase] and never the two counts against each
 * other.
 *
 * The rows have two kinds of writer — a sweep (the open-time enrichment or
 * the orchestrator's reload/retry), which replaces the list wholesale with
 * the server's view, and an optimistic move/remove, which edits the rows on
 * screen — and [sweepEpoch] keeps them from clobbering each other: a sweep
 * runs on the epoch [openSweep] handed it, a write carrying any other epoch
 * is refused ([landSweep]), and a move/remove bumps the epoch together with
 * its rows ([supersedeSweep]) so a page read against the old rows cannot
 * land. Same-item only: which item is on screen stays the load guard's call.
 */
@Immutable
data class PlaylistEntriesState(
    val entries: List<PlaylistEntry> = emptyList(),
    val totalCount: Int = 0,
    val phase: PlaylistEntriesPhase = PlaylistEntriesPhase.Idle,
    val isMutating: Boolean = false,
    val sweepEpoch: Long = 0,
) {
    /** The list on screen is not the whole of it: a sweep is reading, or stopped short on a failed page. */
    val hasMore: Boolean get() = phase is PlaylistEntriesPhase.Loading || phase is PlaylistEntriesPhase.Failed

    /**
     * Opens a sweep: [PlaylistEntriesPhase.Loading] for its whole run, on the
     * fresh [supersedeSweep] epoch its writes carry.
     */
    fun openSweep(): PlaylistEntriesState =
        supersedeSweep().copy(phase = PlaylistEntriesPhase.Loading)

    /**
     * Supersedes the sweep in flight, if any — a newer sweep opening, or an
     * optimistic move/remove writing the rows locally: the pages that sweep
     * is still reading were read against the old rows. [phase] is left alone,
     * so a move/remove learns whether it owes a re-sweep by reading [phase]
     * BEFORE calling this: [PlaylistEntriesPhase.Loading] there means a sweep
     * was in flight.
     */
    fun supersedeSweep(): PlaylistEntriesState = copy(sweepEpoch = sweepEpoch + 1)

    /**
     * A sweep's write — a page landing, the closing phase — applied only
     * while [epoch] is still the current sweep's. A superseded sweep's write
     * returns this unchanged: its failure is as forbidden as its success.
     */
    fun landSweep(epoch: Long, write: (PlaylistEntriesState) -> PlaylistEntriesState): PlaylistEntriesState =
        if (sweepEpoch != epoch) this else write(this)
}

/**
 * Merges the item's local (server-hosted) trailers with the remote
 * TMDB/Seerr videos into one ordered [DetailUiState.TrailerEntry] list. The
 * `preferLocalTrailers` pref decides only the ORDER — locals first when on;
 * otherwise today's remote-first order with the locals appended. Relative
 * order within each source is preserved. Pure.
 */
internal fun mergeTrailerEntries(
    localTrailers: List<MediaItem>,
    remoteVideos: List<SeerrRelatedVideo>,
    preferLocalTrailers: Boolean,
): List<DetailUiState.TrailerEntry> {
    val locals = localTrailers.map { DetailUiState.TrailerEntry.Local(it) }
    val remotes = remoteVideos.map { DetailUiState.TrailerEntry.Remote(it) }
    return if (preferLocalTrailers) locals + remotes else remotes + locals
}

/**
 * The local entries already carried by a merged [DetailUiState.trailers]
 * list — the re-merge inputs when the TMDB videos leg lands (or is cleared)
 * after the local fetch. Preserves source order. Pure.
 */
internal fun List<DetailUiState.TrailerEntry>.localTrailerItems(): List<MediaItem> =
    filterIsInstance<DetailUiState.TrailerEntry.Local>().map { it.mediaItem }

/**
 * The backdrop autoplay's trailer pick — the merged list's entry the
 * hero mounts, under the `preferLocalTrailers` pref:
 *
 *  - pref ON + a local trailer exists → the FIRST local entry (the later
 *    video-hero batch mounts it; the current YouTube-embed mount cannot play
 *    a local file),
 *  - otherwise → today's remote pick rule over the merged list's remote
 *    entries: a YouTube trailer/teaser first, else any YouTube entry.
 *
 * Null when nothing qualifies (no local under the pref, no YouTube remote —
 * non-YouTube embeds were never mounted). Pure.
 */
internal fun pickBackdropTrailerEntry(
    trailers: List<DetailUiState.TrailerEntry>,
    preferLocalTrailers: Boolean,
): DetailUiState.TrailerEntry? {
    if (preferLocalTrailers) {
        trailers.filterIsInstance<DetailUiState.TrailerEntry.Local>().firstOrNull()?.let { return it }
    }
    val remotes = trailers.filterIsInstance<DetailUiState.TrailerEntry.Remote>()
    return remotes.firstOrNull {
        it.video.site?.lowercase() == "youtube" &&
            (it.video.type?.lowercase() == "trailer" || it.video.type?.lowercase() == "teaser")
    } ?: remotes.firstOrNull { it.video.site?.lowercase() == "youtube" }
}

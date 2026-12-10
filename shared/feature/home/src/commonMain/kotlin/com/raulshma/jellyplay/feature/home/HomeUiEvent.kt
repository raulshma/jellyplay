package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.ContinueWatchingClickBehavior
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.ui.settingssearch.ResolvedSettingsItem

/**
 * Every user intent the home screen can express. [HomeViewModel.onEvent] is
 * the single entry point — the VM exposes no per-action command methods, so
 * new intents are added here (and routed once) rather than as new public
 * members on the VM.
 */
sealed interface HomeUiEvent {
    data object Refresh : HomeUiEvent
    data object PullToRefresh : HomeUiEvent
    data object ToggleOfflineMode : HomeUiEvent
    data object SyncNow : HomeUiEvent
    data class UpdateSearchQuery(val query: String) : HomeUiEvent
    data object ClearSearch : HomeUiEvent
    data class SelectSeerrRequestItem(val item: SeerrSearchItem?) : HomeUiEvent
    data class RequestSeerrMedia(
        val item: SeerrSearchItem,
        val seasons: List<Int>? = null,
        val serverId: Int? = null,
        val profileId: Int? = null,
        val rootFolder: String? = null,
        val tags: List<Int>? = null,
        /** Manual TVDB match (TV only); null lets Seerr resolve it. */
        val tvdbId: Int? = null,
    ) : HomeUiEvent
    data object ClearRequestResult : HomeUiEvent
    data class LoadSeerrServiceDetails(val mediaType: String) : HomeUiEvent
    data class LoadTvSeasons(val tmdbId: Int) : HomeUiEvent
    data object DismissNewsletterBanner : HomeUiEvent

    /**
     * Persists a Continue Watching tap behavior — the ask-continue dialog's
     * "remember this choice" write (the `home_ask_continue_remember` pref)
     * and any future in-screen behavior switch.
     */
    data class SetContinueWatchingClickBehavior(val behavior: ContinueWatchingClickBehavior) : HomeUiEvent

    /** Quick-user switch from the app-bar switcher — see [HomeViewModel.onEvent]. */
    data class SwitchUser(val userId: String) : HomeUiEvent

    /** Quick-action mark played — flips the card optimistically in every section. */
    data class MarkItemPlayed(val item: MediaItem) : HomeUiEvent

    /** Quick-action mark unplayed — the unplayed counterpart of [MarkItemPlayed]. */
    data class MarkItemUnplayed(val item: MediaItem) : HomeUiEvent

    /**
     * Quick-action hide of a resume-row item (Continue Watching / Next Up /
     * Continue Reading — one client-side overlay set; the store write is the
     * same seam the detail ⋮ menu's toggle uses, and the changed prefs
     * snapshot re-filters the rows). Restore lives in settings' Home display
     * row and the detail screen; the set roams via the `cw` sync namespace.
     */
    data class HideFromContinueWatching(val itemId: String) : HomeUiEvent

    /** Quick-action un-hide — the counterpart of [HideFromContinueWatching]. */
    data class ShowFromContinueWatching(val itemId: String) : HomeUiEvent

    /** Quick-action delete of a downloaded (non-series) item. */
    data class DeleteOfflineMedia(val item: MediaItem) : HomeUiEvent

    /** Opens the series download sheet for a series card's quick-action Download. */
    data class RequestSeriesDownload(val series: MediaItem) : HomeUiEvent

    /** Lazily expands one season in the open series download sheet. */
    data class LoadSeriesDownloadEpisodes(val seasonId: String) : HomeUiEvent

    /** Queues the series download sheet's selected episodes and closes it. */
    data class DownloadSeries(
        val selectedEpisodes: Map<String, List<String>>,
        /** Per-series new-episode override from the sheet's policy chips (null = Default). */
        val policy: AutoDownloadMode? = null,
    ) : HomeUiEvent

    /** Closes the series download sheet. */
    data object DismissSeriesDownload : HomeUiEvent

    /** Opens the delete-episodes sheet for a downloaded series card. */
    data class RequestSeriesDelete(val series: MediaItem) : HomeUiEvent

    /** Closes the delete-episodes sheet. */
    data object DismissSeriesDelete : HomeUiEvent

    /** Deletes the selected episodes of the open delete-episodes sheet. */
    data class DeleteOfflineEpisodes(val episodeIds: Set<String>) : HomeUiEvent

    /** Deletes the entire series of the open delete-episodes sheet and closes it. */
    data class DeleteOfflineSeries(val seriesId: String) : HomeUiEvent

    /**
     * Prefetches Seerr service details for a card about to open the request
     * dialog. [onDone] fires when the prefetch settles so the caller can
     * stop the card's shimmer.
     */
    data class PrefetchSeerrDetails(
        val tmdbId: Int,
        val mediaType: String,
        val onDone: () -> Unit = {},
    ) : HomeUiEvent

    /** Deletes one search-history row (undo re-records it). */
    data class DeleteSearchHistoryItem(val id: Long) : HomeUiEvent

    /** Clears the search history (undo re-records the snapshot). */
    data object ClearSearchHistory : HomeUiEvent

    /**
     * A settings search result was tapped from the home search bar. Enables
     * advanced settings first when the target is hidden; navigation itself
     * stays with the caller.
     */
    data class SettingsResultClicked(val item: ResolvedSettingsItem) : HomeUiEvent

    /** Toggles a home section's visibility from the inline section-config sheet. */
    data class SetSectionVisible(val type: HomeSectionType, val visible: Boolean) : HomeUiEvent

    /** Moves a home section up/down from the inline section-config sheet. */
    data class MoveSection(val type: HomeSectionType, val up: Boolean) : HomeUiEvent

    /** Toggles a per-library section (LATEST_MEDIA) from the inline section-config sheet. */
    data class SetLibrarySectionVisible(
        val libraryId: String,
        val type: HomeSectionType,
        val visible: Boolean,
    ) : HomeUiEvent

    /**
     * The dice affordance on a RANDOM-sorted custom discover row: re-rolls
     * that row's items in place (see [HomeRefresher.rollDiscoverRow]).
     */
    data class RollDiscoverRow(val rowId: String) : HomeUiEvent

    /**
     * The edge-pull refresh of ONE section row (by section id): refetches
     * that section's source and swaps it in place (see
     * [HomeRefresher.refreshSectionRow]).
     */
    data class RefreshSection(val sectionId: String) : HomeUiEvent

    /** Prefetches the child-image URLs for the visible photo-folder rows. */
    data class PrefetchPhotoFolderChildUrls(val items: List<MediaItem>) : HomeUiEvent

    /** Resolves pending-sync row metadata while the sync details sheet is open. */
    data class EnsurePendingItemDetails(val itemIds: Collection<String>) : HomeUiEvent

    /**
     * A SERIES card's play affordance was tapped. The VM resolves which
     * episode to start (resume → next unplayed → replay — the smart-play rule)
     * and fires [onResolved] exactly once on the main thread with the outcome;
     * navigation itself stays with the caller. Mirrors [PrefetchSeerrDetails]'s
     * `onDone`. See [SeriesPlayResolution].
     */
    data class PlaySeries(
        val series: MediaItem,
        val onResolved: (SeriesPlayResolution) -> Unit,
    ) : HomeUiEvent

    /**
     * Long-press Download from an online home card. Single-stream items start
     * inline; series and other non-inline types open the detail screen via
     * [onOpenDetail] (`openDownloadSheet` pre-presents the series download
     * sheet there). Same callback-carries-navigation shape as [PlaySeries].
     */
    data class DownloadItem(
        val item: MediaItem,
        val onOpenDetail: (itemId: String, openDownloadSheet: Boolean) -> Unit = { _, _ -> },
    ) : HomeUiEvent

    /**
     * Inline dismiss of one presence chip. The session id lands in the
     * controller's in-memory, session-scoped set (never persisted) AND the
     * row folds the chip out immediately — the next poll re-filters with the
     * same memory.
     */
    data class DismissPresenceChip(val sessionId: String) : HomeUiEvent

    /**
     * Presence chip's "Join" primary action: joins the visible SyncPlay
     * group playing the chip's item (the [HomePresenceChipsController.join]
     * seam over SyncPlayManager). A failure surfaces on the message bus and
     * never navigates; on success [onJoined] fires once with the group's
     * position ticks so the caller can open the player attached to the
     * now-active watch party (the detail screen's create→open-player shape).
     * Navigation itself stays with the caller — the [PlaySeries] shape.
     */
    data class JoinPresenceWatchParty(
        val chip: HomePresenceChip,
        val onJoined: (startPositionTicks: Long) -> Unit,
    ) : HomeUiEvent
}

/**
 * The outcome of [HomeUiEvent.PlaySeries]: either the resolved target episode
 * ([Episode], carrying its resume position in ticks — 0 unless resuming) or a
 * fallback to the series' details screen ([Details]) when nothing was
 * resolvable (catalogue load failure, empty/unavailable series).
 */
sealed interface SeriesPlayResolution {
    /** Play [item] (always an EPISODE) from [startPositionTicks]. */
    data class Episode(val item: MediaItem, val startPositionTicks: Long) : SeriesPlayResolution

    /** Nothing resolvable — open the details screen for [series] instead. */
    data class Details(val series: MediaItem) : SeriesPlayResolution
}

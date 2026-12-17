package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueType

/**
 * Every user intent the media-detail screen can express (the home feature's
 * `HomeUiEvent`/`onEvent` precedent; this module's [ManageSeriesUiEvent] is
 * the in-module template). [DetailViewModel.onEvent] is the single entry
 * point — the VM exposes no per-action command methods, so new intents are
 * added here (and routed once) rather than as new public members on the VM.
 *
 * Two surfaces deliberately stay OFF this funnel (the same carve-out the VM's
 * class KDoc declares):
 * - The eight deep helper seams the screen drives directly —
 *   [DetailViewModel.downloads], [DetailViewModel.playlists],
 *   [DetailViewModel.watchLater], [DetailViewModel.collections],
 *   [DetailViewModel.resync], [DetailViewModel.offline],
 *   [DetailViewModel.watchParty], [DetailViewModel.seerrRequests]. They are
 *   extracted modules with their own command surfaces; wrapping their calls
 *   in events would be shallow pass-throughs.
 * - The read side: the observable flows (uiState, preferences, messages,
 *   canManageSeries, quickActionDownloadedIds), the pure image-URL getters,
 *   the click-time selected-*-index reads, and the storage probe — queries,
 *   not commands.
 */
sealed interface DetailUiEvent {
    /** Navigation can keep loaded entries alive while another screen owns playback and polling. */
    data object Resumed : DetailUiEvent
    data object Paused : DetailUiEvent

    /** Loads (or re-navigates to) the item with [itemId] — screen entry and the error-state Retry. */
    data class LoadItem(val itemId: String) : DetailUiEvent

    /** Pull-to-refresh: re-resolves the current item, keeping the loaded content visible. */
    data object ForceRefresh : DetailUiEvent

    /** The top-bar mute chip — mute/unmute the playing theme + write the per-series memory. */
    data class SetThemeMusicMuted(val muted: Boolean) : DetailUiEvent

    /** On-demand fetch of one not-yet-fetched season's episodes (provider-side merge). */
    data class LoadEpisodesForSeason(val seriesId: String, val seasonId: String) : DetailUiEvent

    /** Selects the REMOTE subtitle stream index (null = none) for the current item. */
    data class SelectSubtitle(val index: Int?) : DetailUiEvent

    /** Selects the REMOTE audio stream index (null = none) for the current item. */
    data class SelectAudio(val index: Int?) : DetailUiEvent

    /** Persists a manifest-backed LOCAL-subtitle selection for the current item (offline playback). */
    data class SelectLocalSubtitle(val index: Int?) : DetailUiEvent

    /** Persists the season-episode sort order app-wide (read back via [DetailViewModel.preferences]). */
    data class SetEpisodesDescending(val descending: Boolean) : DetailUiEvent

    /** Toggles the compact vertical episode list preference (mobile only, persisted app-wide). */
    data class SetCompactEpisodeList(val enabled: Boolean) : DetailUiEvent

    /**
     * Plays the current album's queue starting at [startIndex]. Carried
     * explicitly (no default) so every dispatch site states the entry track
     * it means — the pre-fold fun defaulted it to 0.
     */
    data class PlayAlbum(val startIndex: Int) : DetailUiEvent

    /** Starts a Jellyfin instant mix seeded off the current audio item (fire-and-forget). */
    data object StartInstantMix : DetailUiEvent

    /**
     * Starts an endless radio off the current audio item: instant-mix seed +
     * automatic refills as the queue drains (fire-and-forget).
     */
    data object StartRadio : DetailUiEvent

    /** Toggles favorite on the CURRENT detail item (optimistic; failure emits a snackbar). */
    data object ToggleFavorite : DetailUiEvent

    /** Marks the current item played (the write clears its resume position). */
    data object MarkPlayed : DetailUiEvent

    /** Marks the current item unplayed (the write clears its resume position). */
    data object MarkUnplayed : DetailUiEvent

    /** Marks a row item (related/collection/episode card) played/unplayed without leaving the screen. */
    data class MarkRowItemPlayed(val item: MediaItem, val played: Boolean) : DetailUiEvent

    /** Marks every episode in one season played (confirm-gated at the screen). */
    data class MarkSeasonPlayed(val seasonId: String) : DetailUiEvent

    /** Marks every episode in one season unplayed (confirm-gated at the screen). */
    data class MarkSeasonUnplayed(val seasonId: String) : DetailUiEvent

    /**
     * Long-press Download from a detail row card (related/collection/episode).
     * Single-stream items start inline; series and other richer flows open
     * the target's detail screen via [onOpenDetail] — navigation stays with
     * the caller, the same callback-carries-navigation shape as the home
     * feature's `HomeUiEvent.DownloadItem`.
     */
    data class DownloadRowItem(
        val item: MediaItem,
        val onOpenDetail: (itemId: String) -> Unit,
    ) : DetailUiEvent

    /** Long-press Remove download from a detail row card — deletes the local copy only. */
    data class RemoveRowItemDownload(val item: MediaItem) : DetailUiEvent

    /** Hides the current item's series from the home Next Up row (snackbar confirms). */
    data object HideFromNextUp : DetailUiEvent

    /** Re-includes the current item's series in the home Next Up row (snackbar confirms). */
    data object ShowFromNextUp : DetailUiEvent

    /** Hides the current item from the home Continue Watching row (snackbar confirms). */
    data object HideFromContinueWatching : DetailUiEvent

    /** Re-includes the current item in the home Continue Watching row (snackbar confirms). */
    data object ShowFromContinueWatching : DetailUiEvent

    /** Toggles Spoiler Guard protection for the current item / its series. */
    data object ToggleSpoilerGuard : DetailUiEvent

    /** Confirms turning Spoiler Guard off; [snooze] arms the 15-minute prompt snooze. */
    data class ConfirmSpoilerDisable(val snooze: Boolean) : DetailUiEvent

    /** Dismisses the Spoiler Guard disable confirmation without writing. */
    data object DismissSpoilerDisable : DetailUiEvent

    /** Toggles the global Hidden Content suppression for the current item. */
    data object ToggleHiddenContent : DetailUiEvent

    /** Leaving Soon ⋮ actions. */
    data object KeepLeavingSoon : DetailUiEvent
    data object PostponeLeavingSoon : DetailUiEvent
    data object MarkLeavingSoon : DetailUiEvent
    data object RequestLeavingSoonRemoval : DetailUiEvent

    /** Confirms hiding the current item everywhere; [snooze] arms the 15-minute prompt snooze. */
    data class ConfirmHiddenHide(val snooze: Boolean) : DetailUiEvent

    /** Dismisses the Hidden Content hide confirmation without writing. */
    data object DismissHiddenHide : DetailUiEvent

    /** Silently pins the last-viewed season tab for a series so re-entry reopens on it. */
    data class SetLastViewedSeason(val seriesId: String, val seasonId: String) : DetailUiEvent

    /** Toggles the detail screen's own Up Next section (the ⋮ menu pair). */
    data class SetShowDetailUpNext(val enabled: Boolean) : DetailUiEvent

    /** Re-sweeps the playlist's entries after a load failure (the initial page or a later one). */
    data object RetryPlaylistEntries : DetailUiEvent

    /**
     * Queues [tracks] — the playlist's audio items in the order the screen
     * plays them (the saved order, or Shuffle's permutation), already narrowed
     * to what the offline copy may play — and starts at [startIndex], a
     * position within [tracks].
     */
    data class PlayPlaylistAudio(val tracks: List<MediaItem>, val startIndex: Int) : DetailUiEvent

    /** Reorders [entry] to [newIndex] in the current playlist (optimistic with server rollback). */
    data class MovePlaylistEntry(val entry: PlaylistEntry, val newIndex: Int) : DetailUiEvent

    /** Removes [entry] from the current playlist (optimistic with undo snackbar). */
    data class RemovePlaylistEntry(val entry: PlaylistEntry) : DetailUiEvent

    /** Restores a recently removed item back into the current playlist (Undo action). */
    data class RestorePlaylistEntry(val itemId: String) : DetailUiEvent

    /** Updates the current playlist's name and overview. */
    data class RenamePlaylist(val name: String, val overview: String) : DetailUiEvent

    /** Deletes the current playlist on the server and signals [DetailMessage.PlaylistDeleted]. */
    data object DeletePlaylist : DetailUiEvent

    /**
     * Inline eye-hide: hides one "More in this collection" franchise row
     * for the CURRENT item. Session memory (survives navigation and
     * refresh, not a process restart — see [DetailUiState.hiddenFranchiseCollections]).
     */
    data class HideFranchiseRow(val collectionId: String) : DetailUiEvent

    /**
     * Toggles the CURRENT series' new-episode notification opt-in
     * (NotificationStore's per-series config; an episode resolves to its
     * parent series). The ⋮ menu entry and the upcoming rows' bell both dispatch
     * it; the Android permission prompt fires at the screen seam, not here.
     */
    data class SetSeriesNotifications(val enabled: Boolean) : DetailUiEvent

    // ── Seerr per-title issue surface (report modal + thread) ──────────────

    /** Opens the report modal for the loaded title (and re-reads its reports). */
    data object OpenIssueReport : DetailUiEvent

    /** Dismisses the report modal (or steps back from a thread to the list). */
    data object DismissIssueReport : DetailUiEvent

    /** Files a report against the loaded title; season/episode 0 = the whole title. */
    data class SubmitIssueReport(
        val type: SeerrIssueType,
        val season: Int,
        val episode: Int,
        val message: String,
    ) : DetailUiEvent

    /** Opens [issue]'s thread inside the report modal. */
    data class OpenIssueThread(val issue: SeerrIssue) : DetailUiEvent

    /** Posts [text] on the open thread; blank text posts nothing. */
    data class CommentOnIssue(val text: String) : DetailUiEvent

    /** Resolves/reopens the open thread — posting [comment] first when not blank. */
    data class SetIssueOpen(val open: Boolean, val comment: String = "") : DetailUiEvent

    /** Re-reads the open thread (the thread failure's retry). */
    data object RetryIssueThread : DetailUiEvent

    // ── *arr item-menu surface ───────────────────────────────────

    /** Opens the item-menu release-search sheet for [target] (the holder resolves episode/season tvdb ids). */
    data class OpenItemReleaseSearch(val target: com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget) : DetailUiEvent

    /** Opens the Add-to-*arr sheet for [target]. */
    data class OpenArrAdd(val target: com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget) : DetailUiEvent

    /** Lazily loads the admin status dropdown's rows for the loaded title (first open only). */
    data object LoadArrTitleStatus : DetailUiEvent
}

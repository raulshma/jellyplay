package com.raulshma.jellyplay.feature.newsletter

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.ActivityLogEntry
import com.raulshma.jellyplay.core.model.ItemCounts
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.NewsletterSectionType

/**
 * The newsletter load STATUS — the sealed slot that replaced the former
 * `isLoading` / `isRefreshing` / `error` trio (convention §1).
 *
 * Shape evidence (re-verified against NewsletterViewModel.loadData at
 * migration time): the load is ONE fetch (`getNewsletterData`) whose
 * success arm writes every section field in a single state copy — there
 * is NO per-gate partial publish during the load, so a payload-carrying
 * phase would have been atomicity-safe. The status slot beside the
 * sections is chosen anyway because a [Failed] must coexist with the
 * stale sections: the screen renders the content with an error footer
 * when sections survive a failed reload, and the error face only when
 * they do not — a payload-carrying Failed would have to haul the stale
 * sections along to encode that face. The sections therefore stay
 * beside the phase under every arm, exactly as the former fields
 * coexisted; the phase decides spinner / pull indicator / footer-error /
 * error face (folded with the sections' emptiness, as before).
 */
@Immutable
sealed interface NewsletterLoadPhase {
    /** A cold load is in flight — the full-screen spinner over empty sections, the content over populated ones. */
    data object Loading : NewsletterLoadPhase

    /** A pull-to-refresh is in flight — the pull indicator over the current sections (no error face can show: the start cleared it). */
    data object Refreshing : NewsletterLoadPhase

    /** The last load settled — the content over the sections beside the phase. */
    data object Ready : NewsletterLoadPhase

    /** The last load failed — the error face over empty sections, the content-plus-error-footer over populated ones. */
    data class Failed(val message: String) : NewsletterLoadPhase
}

@Immutable
data class NewsletterUiState(
    val serverName: String = "",
    val recentlyAdded: List<MediaItem> = emptyList(),
    val activityDigest: List<ActivityLogEntry> = emptyList(),
    val libraryStats: ItemCounts? = null,
    val continueWatching: List<MediaItem> = emptyList(),
    val nextUp: List<MediaItem> = emptyList(),
    val curatedPicks: List<MediaItem> = emptyList(),
    val sectionOrder: List<NewsletterSectionType> = NewsletterSectionType.DEFAULT_ORDER,
    val loadPhase: NewsletterLoadPhase = NewsletterLoadPhase.Loading,
    val isAdmin: Boolean = false,
    /** True while a confirmed send is in flight (the admin menu's spinner). */
    val isSending: Boolean = false,
    val pendingSendAction: NewsletterSendAction? = null,
)

enum class NewsletterSendAction { SEND_NOW, SEND_TEST }

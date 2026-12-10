package com.raulshma.jellyplay.core.model.seerr

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/*
 * The issue / quota / collection / TVDB-match read models — the Seerr
 * capabilities the requests page and the request dialog moderate with. Every
 * wire shape decodes in core/network's internal `SeerrWireDtos` and maps here
 * (status ints enum-interpreted, the issue page envelope folded), the same
 * seam as SeerrModels.kt.
 */

// ── issues ───────────────────────────────────────────────────────────────────

/**
 * The issue `issueType` vocabulary (Seerr's numeric column: 1 video, 2 audio,
 * 3 subtitles, 4 other), interpreted at the client seam; unmapped ints fold to
 * [UNKNOWN] — the reference's "unknown" issue group.
 */
@Immutable
@Serializable
enum class SeerrIssueType(val value: Int) {
    UNKNOWN(0),
    VIDEO(1),
    AUDIO(2),
    SUBTITLES(3),
    OTHER(4);

    companion object {
        fun fromValue(value: Int): SeerrIssueType =
            entries.find { it.value == value } ?: UNKNOWN
    }
}

/** The issue `status` column (1 open, 2 resolved); unmapped ints fold to [UNKNOWN]. */
@Immutable
@Serializable
enum class SeerrIssueStatus(val value: Int) {
    UNKNOWN(0),
    OPEN(1),
    RESOLVED(2);

    companion object {
        fun fromValue(value: Int): SeerrIssueStatus =
            entries.find { it.value == value } ?: UNKNOWN
    }
}

/**
 * The media an issue is reported against — Seerr's own media row, which
 * carries the `mediaType` discriminator the request-side [SeerrMediaInfo]
 * lacks (the per-title issue filter reads it).
 */
@Immutable
@Serializable
data class SeerrIssueMedia(
    val id: Int = 0,
    val tmdbId: Int = 0,
    val tvdbId: Int? = null,
    val mediaType: String = "",
    /** Availability, interpreted at the client seam ([SeerrMediaStatus]). */
    val status: SeerrMediaStatus = SeerrMediaStatus.UNKNOWN,
)

@Immutable
@Serializable
data class SeerrIssueComment(
    val id: Int = 0,
    val message: String = "",
    val createdAt: String? = null,
    val user: SeerrUser? = null,
)

/**
 * One reported issue. A fresh report carries its text in `message` (a later
 * Seerr version moved it off the first comment); older rows only have the
 * first comment — [displayMessage] reads both, the reference's
 * `issue.message || firstComment.message` fallback.
 */
@Immutable
@Serializable
data class SeerrIssue(
    val id: Int = 0,
    val issueType: SeerrIssueType = SeerrIssueType.UNKNOWN,
    val status: SeerrIssueStatus = SeerrIssueStatus.UNKNOWN,
    val media: SeerrIssueMedia? = null,
    val createdBy: SeerrUser? = null,
    val comments: List<SeerrIssueComment> = emptyList(),
    val message: String? = null,
    val problemSeason: Int = 0,
    val problemEpisode: Int = 0,
    val createdAt: String? = null,
    val updatedAt: String? = null,
) {
    /** The issue's own description, or the first comment's; null when neither exists. */
    val displayMessage: String?
        get() = message?.takeIf { it.isNotBlank() } ?: comments.firstOrNull()?.message?.takeIf { it.isNotBlank() }

    /** Comments past the first — the "N more" tail the report modal lists under the description. */
    val followUpComments: List<SeerrIssueComment> get() = comments.drop(1)
}

/** One page of the issues list — the same envelope fold as [SeerrRequestPage]. */
@Immutable
@Serializable
data class SeerrIssuePage(
    val items: List<SeerrIssue> = emptyList(),
    /** Total matching issues server-side (the wire `pageInfo.results`). */
    val totalResults: Int = 0,
    /** Total pages server-side (the wire `pageInfo.pages`). */
    val totalPages: Int = 0,
)

/** The `POST /issue` body — the internal Seerr media id, never the TMDB id. */
@Serializable
data class SeerrIssueReportPayload(
    val mediaId: Int,
    val issueType: Int,
    val problemSeason: Int = 0,
    val problemEpisode: Int = 0,
    val message: String = "",
)

/**
 * The title a report is filed against. Seerr tracks TV by series alone, so a
 * season or an episode page reports against its parent series; the season and
 * episode the report names are the form's, not the target's.
 */
@Immutable
@Serializable
data class SeerrIssueTarget(
    val tmdbId: Int,
    val kind: SeerrMediaKind,
)

/**
 * One issue's open thread — the issue plus where its comments stand. The
 * comments arrive with the issue (`GET /issue/{id}`), so one phase covers
 * both the read and the writes that re-read it.
 */
@Immutable
data class IssueThread(
    val issue: SeerrIssue,
    /** Null when idle: the thread shows the comments it has. */
    val phase: IssueThreadPhase? = null,
)

@Immutable
sealed interface IssueThreadPhase {
    /** The comments are being (re)read. */
    data object Refreshing : IssueThreadPhase

    /** A comment or a status change is in flight. */
    data object Sending : IssueThreadPhase

    /** The last comment or status change failed — [message] stays until the next attempt. */
    data class Failed(val message: String) : IssueThreadPhase
}

/** What a detail page knows about the reports filed against its title. */
@Immutable
sealed interface TitleReports {
    /** Nothing to show: no title is bound, or the viewer may not read reports. */
    data object Unavailable : TitleReports

    /** The window of reports is being read. */
    data object Loading : TitleReports

    data class Ready(val issues: List<SeerrIssue> = emptyList()) : TitleReports

    /** The read failed; [message] stays until the next attempt. */
    data class Failed(val message: String) : TitleReports
}

/** A report submission in flight, or the last one's failure; null when idle. */
@Immutable
sealed interface IssueSubmission {
    data object Sending : IssueSubmission

    /** The report was refused — the modal stays open with the form as typed. */
    data class Failed(val message: String) : IssueSubmission
}

/** The report modal's single slot: closed, the title's reports and the form, or one report's thread. */
@Immutable
sealed interface IssueModal {
    data object Closed : IssueModal

    data object Reports : IssueModal

    data class Thread(val thread: IssueThread) : IssueModal
}

/**
 * One detail page's issue surface — the report button's badge and the report
 * modal read the same snapshot.
 */
@Immutable
data class SeerrTitleIssuesState(
    /** The Seerr account viewing; null until it is read. */
    val viewer: SeerrCurrentUser? = null,
    val reports: TitleReports = TitleReports.Unavailable,
    val modal: IssueModal = IssueModal.Closed,
    val submission: IssueSubmission? = null,
    /** How many reports Seerr accepted this visit — the form's reset cue. */
    val acceptedReports: Int = 0,
) {
    /** The report button's open-issue badge; null while there are none or nothing is read. */
    val badge: String?
        get() = (reports as? TitleReports.Ready)
            ?.issues
            ?.count { it.status == SeerrIssueStatus.OPEN }
            ?.takeIf { it > 0 }
            ?.let(::seerrIssueBadge)

    /** The report whose thread the modal is showing; null on the list and when closed. */
    val openIssue: SeerrIssue?
        get() = (modal as? IssueModal.Thread)?.thread?.issue
}

// ── request quota ────────────────────────────────────────────────────────────

/**
 * One side (movie or TV) of the user's rolling-window request quota. `limit`
 * of 0 or below means unlimited. Seerr answers `{movie: null, tv: null}` for
 * admins and users without a quota policy.
 */
@Immutable
@Serializable
data class SeerrQuotaSide(
    val limit: Int = 0,
    val used: Int = 0,
    val remaining: Int = 0,
    val applicablePastPeriodCount: Int = 0,
    /** The rolling window length in days; 0 = no window. */
    val days: Int = 0,
    val restricted: Boolean = false,
    /**
     * When the oldest in-window request rolls off — a client-side enrichment
     * (Seerr's quota response carries no reset time; see
     * [seerrQuotaNextResetAt]).
     */
    val nextResetAt: String? = null,
)

@Immutable
@Serializable
data class SeerrQuota(
    val movie: SeerrQuotaSide? = null,
    val tv: SeerrQuotaSide? = null,
)

// ── collection / TVDB match ──────────────────────────────────────────────────

/**
 * A TMDB collection as Seerr serves it (`GET /collection/{id}`) — the detail
 * page's "part of collection" reference ([SeerrCollection]) expanded to its
 * member movies, which the batch collection request lists.
 */
@Immutable
@Serializable
data class SeerrCollectionDetails(
    val id: Int = 0,
    val name: String = "",
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    /** The member movies, each stamped `mediaType = "movie"` (TMDB omits it on parts). */
    val parts: List<SeerrSearchItem> = emptyList(),
)

/**
 * One Sonarr series candidate for a TV show Seerr could not match to TheTVDB
 * (`GET /service/sonarr/lookup/{tmdbId}`) — the manual TVDB match list.
 */
@Immutable
@Serializable
data class SeerrTvdbCandidate(
    val tvdbId: Int = 0,
    val title: String = "",
    val year: Int? = null,
    val overview: String? = null,
    /** Sonarr's absolute poster URL (`remotePoster`). */
    val posterUrl: String? = null,
)

/**
 * The collection request sheet's single slot: closed, or open for one
 * collection — loading, failed, or ready with its member movies and the ones
 * picked for the batch.
 */
@Immutable
sealed interface CollectionRequestSlot {
    data object Closed : CollectionRequestSlot

    /** The slot while open — always for one collection, read or still loading. */
    sealed interface Open : CollectionRequestSlot {
        val collectionId: Int
    }

    @Immutable
    data class Loading(override val collectionId: Int) : Open

    @Immutable
    data class Failed(override val collectionId: Int, val message: String) : Open

    @Immutable
    data class Ready(
        override val collectionId: Int,
        val collection: SeerrCollectionDetails,
        /** The picked members by TMDB id. */
        val selection: Set<Int> = emptySet(),
    ) : Open {
        /** The members a batch may ask for — disabled rows are listed, not pickable. */
        val requestable: List<SeerrSearchItem> by lazy {
            collection.parts.filter { it.seerrIsCollectionRequestable() }
        }
    }
}

/** The collection the slot is open for; null when closed. */
val CollectionRequestSlot.openCollectionId: Int?
    get() = (this as? CollectionRequestSlot.Open)?.collectionId

/** Whether [tmdbId] names a member the batch may ask for — a disabled member is never picked. */
fun CollectionRequestSlot.Ready.isPickable(tmdbId: Int): Boolean =
    collection.parts.any { it.id == tmdbId && it.seerrIsCollectionRequestable() }

/**
 * The two request-relevant flags of Seerr's main settings: partial (per-season)
 * requests, and whether specials may be requested.
 */
@Immutable
@Serializable
data class SeerrRequestSettings(
    val partialRequestsEnabled: Boolean = false,
    val enableSpecialEpisodes: Boolean = false,
)

// ── edit before approve ──────────────────────────────────────────────────────

/**
 * The advanced options a manager picks in "Approve with options" — the request
 * dialog's server, quality profile, root folder, tags and (administrators
 * only) requester. Every field is optional: null keeps whatever the request
 * asks for now.
 */
@Immutable
@Serializable
data class SeerrApproveOptions(
    val serverId: Int? = null,
    val profileId: Int? = null,
    val rootFolder: String? = null,
    val tags: List<Int>? = null,
    /** TV only — Sonarr's language profile. */
    val languageProfileId: Int? = null,
    /** Reassigns the request to another user — only an administrator may move a request. */
    val userId: Int? = null,
) {
    /** Whether any override is set; an empty set skips the edit and approves as-is. */
    val hasOverrides: Boolean
        get() = serverId != null || profileId != null || rootFolder != null ||
            tags != null || languageProfileId != null || userId != null
}

/**
 * The body of the edit Seerr takes before an approve-with-options — the
 * request's current values with [SeerrApproveOptions] laid over them. Seerr's
 * "edit request" replaces the server, profile, folder and tags wholesale, so
 * the current ones ride along; a null is left out of the wire body.
 */
@Immutable
data class SeerrRequestEdit(
    val mediaType: String,
    val mediaId: Int,
    val serverId: Int? = null,
    val profileId: Int? = null,
    val rootFolder: String? = null,
    /** Always a list: the reference sends `[]` when neither side names tags. */
    val tags: List<Int> = emptyList(),
    /** TV only: the seasons the request asks for, carried over verbatim. */
    val seasons: List<Int>? = null,
    /** TV only — Sonarr's language profile. */
    val languageProfileId: Int? = null,
    /** Who the request is for: the override, else its current requester. */
    val userId: Int? = null,
)

/**
 * The edit-before-approve merge (the reference's `ActOnRequest`): each option
 * overrides the request's current value; a TV request also carries its seasons
 * and language profile, a movie request carries neither.
 *
 * [current] is the request as Seerr serves it (`GET /request/{id}`).
 */
fun seerrEditRequest(current: SeerrRequestItem, options: SeerrApproveOptions): SeerrRequestEdit {
    val isTv = current.type.equals("tv", ignoreCase = true)
    return SeerrRequestEdit(
        mediaType = current.type,
        mediaId = current.media.tmdbId,
        serverId = options.serverId ?: current.serverId,
        profileId = options.profileId ?: current.profileId,
        rootFolder = options.rootFolder ?: current.rootFolder,
        tags = options.tags ?: current.tags ?: emptyList(),
        seasons = if (isTv) current.seasons.map { it.seasonNumber } else null,
        languageProfileId = if (isTv) options.languageProfileId ?: current.languageProfileId else null,
        userId = options.userId ?: current.requestedBy.id.takeIf { it > 0 },
    )
}

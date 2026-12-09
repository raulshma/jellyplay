package com.raulshma.jellyplay.core.model.seerr

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.parseOrNull
import kotlinx.datetime.toLocalDateTime

/*
 * Pure moderation decisions over the Seerr read models — the reference's
 * server-side `GetMediaStatus` / `IsOrphanedRequest` / `IsComingSoonRequest`
 * and its quota reset enrichment, mirrored client-side (JellyPlay has no
 * response-shaping proxy: the plugin's Seerr bridge is a pass-through, so the
 * split is computed where the rows are read).
 */

/** Grace period before an approved request missing from *arr reads as orphaned. */
const val SEERR_ORPHAN_GRACE_MS: Long = 10 * 60_000L

/**
 * The moderation-relevant class of one request row — the reference's
 * `GetMediaStatus` collapsed to the four states the Coming Soon / orphaned
 * split reads. Media availability outranks the request status; media
 * PROCESSING only reads as processing while a download is active — otherwise
 * the row is approved-but-queued ("Approved"). Every other combination
 * (pending, available, deleted, declined, failed, completed) is [OTHER].
 */
enum class SeerrRequestPhase {
    APPROVED,
    PROCESSING,
    PARTIALLY_AVAILABLE,
    OTHER,
}

/** True while Seerr reports a download in flight on either quality column. */
fun SeerrRequestItem.hasActiveDownload(): Boolean =
    media.downloadStatus.isNotEmpty() || media.downloadStatus4k.isNotEmpty()

/** [seerrRequestPhase] over this row's own columns. */
fun SeerrRequestItem.requestPhase(): SeerrRequestPhase =
    seerrRequestPhase(status, media.status, hasActiveDownload())

fun seerrRequestPhase(
    requestStatus: SeerrRequestStatus,
    mediaStatus: SeerrMediaStatus,
    hasActiveDownload: Boolean,
): SeerrRequestPhase = when (mediaStatus) {
    SeerrMediaStatus.PROCESSING ->
        if (hasActiveDownload) SeerrRequestPhase.PROCESSING else SeerrRequestPhase.APPROVED
    SeerrMediaStatus.PARTIALLY_AVAILABLE -> SeerrRequestPhase.PARTIALLY_AVAILABLE
    // Availability unknown: the request status speaks (the reference's fallback).
    SeerrMediaStatus.UNKNOWN ->
        if (requestStatus == SeerrRequestStatus.APPROVED) SeerrRequestPhase.APPROVED else SeerrRequestPhase.OTHER
    SeerrMediaStatus.PENDING, SeerrMediaStatus.AVAILABLE, SeerrMediaStatus.BLOCKLISTED, SeerrMediaStatus.DELETED ->
        SeerrRequestPhase.OTHER
}

/**
 * The time gate of orphan detection: an approved row whose later timestamp
 * (created or updated — a just-approved old request must not be looked up
 * before Seerr has sent it on) is older than [SEERR_ORPHAN_GRACE_MS]. False
 * for every other phase and for an unparseable `createdAt`; an unparseable
 * `updatedAt` is ignored. Only a candidate: the row is orphaned when this
 * holds AND the title is missing from every enabled *arr instance.
 */
fun seerrIsOrphanCandidate(
    phase: SeerrRequestPhase,
    createdAt: String?,
    updatedAt: String?,
    now: Instant,
): Boolean {
    if (phase != SeerrRequestPhase.APPROVED && phase != SeerrRequestPhase.PROCESSING) return false
    val created = seerrInstant(createdAt) ?: return false
    val since = seerrInstant(updatedAt)?.takeIf { it > created } ?: created
    return since.toEpochMilliseconds() < now.toEpochMilliseconds() - SEERR_ORPHAN_GRACE_MS
}

/**
 * What a Coming Soon row is waiting on — the one derivation behind the split
 * ([seerrIsComingSoon]), the date it sorts by ([seerrComingSoonSortDate])
 * and the release line its row shows. A series waits on its next air date; a
 * movie on its premiere, then on its digital release; a film in cinemas with
 * no digital release announced is still coming with nothing left to date
 * ([InTheaters]). Null: nothing ahead.
 */
sealed interface SeerrComingSoonWait {
    /** The date the row sorts by; null only for [InTheaters]. */
    val date: LocalDate?

    /** A series' next air date. */
    data class NextAir(override val date: LocalDate) : SeerrComingSoonWait

    /** A movie not in cinemas yet. */
    data class Premiere(override val date: LocalDate) : SeerrComingSoonWait

    /** In cinemas (or streaming first), the digital release still ahead. */
    data class Digital(override val date: LocalDate) : SeerrComingSoonWait

    /** In cinemas with no digital release announced. */
    data object InTheaters : SeerrComingSoonWait {
        override val date: LocalDate? = null
    }
}

/**
 * Coming soon: approved or processing with a future release date (the
 * reference's `IsComingSoonRequest`) — the request's phase qualifying the
 * release it waits on ([seerrComingSoonWait]). TV needs a future next-air
 * date; a movie a future digital or theatrical date, or a theatrical date
 * with no digital date yet (in cinemas, digital release unannounced).
 *
 * `today` is the UTC calendar date every "future" check compares against.
 */
fun seerrIsComingSoon(
    phase: SeerrRequestPhase,
    type: String,
    nextAirDate: String?,
    digitalReleaseDate: String?,
    theatricalReleaseDate: String?,
    today: LocalDate,
): Boolean {
    seerrComingSoonWait(type, nextAirDate, digitalReleaseDate, theatricalReleaseDate, today) ?: return false
    return if (type.equals("tv", ignoreCase = true)) {
        phase in TV_COMING_SOON_PHASES
    } else {
        phase == SeerrRequestPhase.PROCESSING || phase == SeerrRequestPhase.APPROVED
    }
}

private val TV_COMING_SOON_PHASES = setOf(
    SeerrRequestPhase.PROCESSING,
    SeerrRequestPhase.APPROVED,
    SeerrRequestPhase.PARTIALLY_AVAILABLE,
)

/**
 * The release a Coming Soon row waits on, read against [today]: the TV row's
 * next-air date, or a movie's — its premiere while that is still ahead and
 * not later than the digital release (a tie reads as the premiere), else the
 * digital release; in cinemas with the digital release unannounced, nothing
 * to date.
 */
fun seerrComingSoonWait(
    type: String,
    nextAirDate: String?,
    digitalReleaseDate: String?,
    theatricalReleaseDate: String?,
    today: LocalDate,
): SeerrComingSoonWait? {
    if (type.equals("tv", ignoreCase = true)) {
        return seerrUtcDate(nextAirDate)?.takeIf { it > today }?.let(SeerrComingSoonWait::NextAir)
    }
    val streaming = seerrUtcDate(digitalReleaseDate)?.takeIf { it > today }
    val premiere = seerrUtcDate(theatricalReleaseDate)?.takeIf { it > today }
    return when {
        premiere != null && (streaming == null || premiere <= streaming) -> SeerrComingSoonWait.Premiere(premiere)
        streaming != null -> SeerrComingSoonWait.Digital(streaming)
        digitalReleaseDate.isNullOrEmpty() && !theatricalReleaseDate.isNullOrEmpty() -> SeerrComingSoonWait.InTheaters
        else -> null
    }
}

/**
 * The earliest future release date a Coming Soon row sorts by: the TV row's
 * next-air date, or a movie's earliest future digital/theatrical date. Null
 * sorts last (the reference's `DateTime.MaxValue`).
 */
fun seerrComingSoonSortDate(
    type: String,
    nextAirDate: String?,
    digitalReleaseDate: String?,
    theatricalReleaseDate: String?,
    today: LocalDate,
): LocalDate? = seerrComingSoonWait(type, nextAirDate, digitalReleaseDate, theatricalReleaseDate, today)?.date

/** Which split list one approved/processing row belongs to (see [seerrProcessingSplit]). */
enum class SeerrProcessingSplit {
    /** A future release — listed under Coming Soon, ordered by [seerrComingSoonSortDate]. */
    COMING_SOON,
    /** Everything else that is still queued in *arr. */
    PROCESSING,
    /** Orphaned — absent from *arr, so shown on neither list. */
    HIDDEN,
}

/**
 * The Coming Soon vs Processing split: one Seerr `processing` list divides by
 * release date, and an orphaned row is dropped from both.
 */
fun seerrProcessingSplit(
    isComingSoon: Boolean,
    isOrphaned: Boolean,
): SeerrProcessingSplit = when {
    isOrphaned -> SeerrProcessingSplit.HIDDEN
    isComingSoon -> SeerrProcessingSplit.COMING_SOON
    else -> SeerrProcessingSplit.PROCESSING
}

/**
 * The digital (type 4) release date Seerr's TMDB detail carries for a movie,
 * as `yyyy-MM-dd` — the earliest of the first country that has one: [region],
 * then US, then the others in TMDB's order (the reference's
 * `PickDigitalReleaseDate`).
 */
fun List<SeerrReleaseDateRegion>.seerrDigitalReleaseDate(region: String): String? {
    val ranked = sortedBy { country ->
        when (country.iso31661) {
            region -> 0
            "US" -> 1
            else -> 2
        }
    }
    for (country in ranked) {
        val earliest = country.releaseDates
            .filter { it.type == SeerrReleaseDateType.DIGITAL }
            .mapNotNull { it.releaseDate.takeIf(String::isNotBlank) }
            .minOrNull()
            ?: continue
        return earliest.take(10)
    }
    return null
}

// ── issues ───────────────────────────────────────────────────────────────────

/** How many open issues the report button's badge counts before it reads "9+". */
const val SEERR_ISSUE_BADGE_CAP: Int = 9

/**
 * The reports filed against [target]: the reference's report modal and
 * open-issue indicator read the same window of at most 50 global issue
 * entries and filter it locally by title — older matching reports can be
 * absent. A TMDB id is unique only within its kind (movie 603 and series 603
 * are different titles), so both must match.
 */
fun seerrIssuesForTitle(issues: List<SeerrIssue>, target: SeerrIssueTarget): List<SeerrIssue> =
    issues.filter { issue ->
        val media = issue.media
        media != null &&
            media.tmdbId == target.tmdbId &&
            SeerrMediaKind.fromWire(media.mediaType) == target.kind
    }

/** The report button's open-issue badge: nothing for none, the count up to the cap, "9+" beyond it. */
fun seerrIssueBadge(openCount: Int): String? = when {
    openCount <= 0 -> null
    openCount > SEERR_ISSUE_BADGE_CAP -> "$SEERR_ISSUE_BADGE_CAP+"
    else -> openCount.toString()
}

/**
 * Who may comment on an issue — the reference's rule for the comment box:
 * someone who manages issues, on any report; an ordinary user only on their
 * own report, and only with the create permission.
 */
fun seerrCanCommentOnIssue(issue: SeerrIssue, viewer: SeerrCurrentUser?): Boolean {
    if (viewer == null) return false
    if (viewer.canManageIssues) return true
    val reporter = issue.createdBy?.id ?: return false
    return viewer.canCreateIssues && reporter > 0 && reporter == viewer.id
}

// ── collection requests ──────────────────────────────────────────────────────

/**
 * Whether one collection member can be picked for a batch request: not
 * already available, and not requested or downloading in normal quality —
 * Seerr's media `status` speaks for the normal-quality requests alone. Every
 * other member is pickable, partially available and blocklisted ones included
 * (their requests may still fail upstream).
 */
fun SeerrSearchItem.seerrIsCollectionRequestable(): Boolean = when (mediaInfo?.status) {
    SeerrMediaStatus.AVAILABLE, SeerrMediaStatus.PENDING, SeerrMediaStatus.PROCESSING -> false
    else -> true
}

/** The members a collection request starts with picked: every pickable one. */
fun seerrCollectionDefaultSelection(parts: List<SeerrSearchItem>): Set<Int> =
    parts.asSequence().filter { it.seerrIsCollectionRequestable() }.map { it.id }.toSet()

// ── quota reset ──────────────────────────────────────────────────────────────

/** How long until a quota slot frees, in the unit the copy speaks. */
sealed interface SeerrQuotaReset {
    /** The reset moment has passed. */
    data object Now : SeerrQuotaReset
    data class Minutes(val value: Int) : SeerrQuotaReset
    data class Hours(val value: Int) : SeerrQuotaReset
    data class Days(val value: Int) : SeerrQuotaReset
}

/**
 * [seerrQuotaResetAt] rounded the way the reference's `formatNextReset` does:
 * a sub-hour wait reads in whole minutes (never less than one), under 36
 * hours in whole hours, beyond that in whole days. Null when [resetAt] is
 * blank or unparseable.
 */
fun seerrQuotaResetAt(resetAt: String?, now: Instant): SeerrQuotaReset? {
    val reset = seerrInstant(resetAt) ?: return null
    val deltaMs = reset.toEpochMilliseconds() - now.toEpochMilliseconds()
    if (deltaMs <= 0) return SeerrQuotaReset.Now
    val minutes = roundHalfUp(deltaMs / 60_000.0)
    val hours = roundHalfUp(deltaMs / 3_600_000.0)
    val days = roundHalfUp(deltaMs / 86_400_000.0)
    return when {
        minutes < 60 -> SeerrQuotaReset.Minutes(maxOf(1, minutes.toInt()))
        hours < 36 -> SeerrQuotaReset.Hours(hours.toInt())
        else -> SeerrQuotaReset.Days(days.toInt())
    }
}

/** The reference's `Math.round` (half up); every wait here is positive, so floor(x + 0.5) is exact. */
private fun roundHalfUp(value: Double): Long = (value + 0.5).toLong()

/**
 * Seerr's spent-quota refusal: HTTP 403 whose message reads "… Quota
 * exceeded." (the reference's `isQuotaError`). Every other 403 is a
 * permission denial and keeps its generic error path.
 */
fun seerrIsQuotaExceeded(httpCode: Int?, message: String?): Boolean =
    httpCode == 403 && message != null && QUOTA_EXCEEDED.containsMatchIn(message)

private val QUOTA_EXCEEDED = Regex("quota\\s+exceeded", RegexOption.IGNORE_CASE)

/**
 * Seerr's quota response carries no reset time, so the reference derives one
 * server-side from the user's own recent requests; JellyPlay derives the same
 * value here. The window is the [SeerrQuotaSide.days] trailing days; the
 * oldest request inside it (declined ones excluded — the quota excludes them
 * too) rolls off `days` after it was created. Null for an unlimited side, a
 * side with no usage, no window, or no in-window request.
 *
 * [requests] is the user's oldest-first request page for this media type.
 */
fun seerrQuotaNextResetAt(
    side: SeerrQuotaSide?,
    requests: List<SeerrRequestItem>,
    now: Instant,
): String? {
    if (side == null || side.limit <= 0 || side.used <= 0 || side.days <= 0) return null
    val windowStartMs = now.toEpochMilliseconds() - side.days * 86_400_000L
    val oldest = requests
        .asSequence()
        .filter { it.status != SeerrRequestStatus.DECLINED }
        .mapNotNull { seerrInstant(it.createdAt) }
        .filter { it.toEpochMilliseconds() >= windowStartMs }
        .minOrNull()
        ?: return null
    return Instant.fromEpochMilliseconds(oldest.toEpochMilliseconds() + side.days * 86_400_000L).toString()
}

// ── shared date parsing ──────────────────────────────────────────────────────

/** A Seerr ISO timestamp as an [Instant]; null when blank or unparseable. */
fun seerrInstant(value: String?): Instant? = value?.takeIf { it.isNotBlank() }?.let { Instant.parseOrNull(it) }

/** The UTC calendar date of [now] — the "today" every coming-soon check compares against. */
fun seerrToday(now: Instant): LocalDate = now.toLocalDateTime(TimeZone.UTC).date

/**
 * The UTC calendar date of a Seerr/TMDB date stamp — a bare `yyyy-MM-dd` or a
 * full ISO timestamp; null when blank or unparseable.
 */
fun seerrUtcDate(value: String?): LocalDate? {
    val text = value?.takeIf { it.isNotBlank() } ?: return null
    return if (text.length == 10) {
        LocalDate.parseOrNull(text)
    } else {
        Instant.parseOrNull(text)?.toLocalDateTime(TimeZone.UTC)?.date
    }
}

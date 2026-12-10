package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.seerr.SeerrQuota
import com.raulshma.jellyplay.core.model.seerr.SeerrQuotaSide
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSort
import com.raulshma.jellyplay.core.model.seerr.seerrQuotaNextResetAt
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** The reference's lookback for the reset derivation: the user's 20 oldest requests per side. */
private const val RESET_LOOKBACK_TAKE = 20

/**
 * Reads the user's request quota with its reset times filled in — the
 * reference's server-side `ComputeNextResetAsync`, computed where JellyPlay
 * reads the quota. Seerr's `GET /user/{id}/quota` says how many requests are
 * left but never when a slot frees, so each used side's reset is derived from
 * the user's own requests: the oldest one inside the rolling window rolls off
 * `days` after it was made ([seerrQuotaNextResetAt]).
 *
 * The derivation is best-effort — a failed request read leaves that side's
 * reset unknown rather than failing the whole quota.
 */
class SeerrQuotaReader(
    private val seerrRepository: SeerrRepository,
    private val support: SeerrRequestSupport,
    private val clock: EpochMillisSource,
) {
    suspend fun read(userId: Int): Result<SeerrQuota> {
        val quota = support.getUserQuota(userId).getOrElse { return Result.failure(it) }
        val now = Instant.fromEpochMilliseconds(clock.nowEpochMillis())
        return coroutineScope {
            val movie = async { quota.movie?.let { withNextReset(it, userId, "movie", now) } }
            val tv = async { quota.tv?.let { withNextReset(it, userId, "tv", now) } }
            Result.success(SeerrQuota(movie = movie.await(), tv = tv.await()))
        }
    }

    private suspend fun withNextReset(side: SeerrQuotaSide, userId: Int, mediaType: String, now: Instant): SeerrQuotaSide {
        // An unlimited, unused or windowless side never resets.
        if (side.limit <= 0 || side.used <= 0 || side.days <= 0) return side
        val page = seerrRepository.getRequests(
            take = RESET_LOOKBACK_TAKE,
            skip = 0,
            sort = SeerrRequestSort.ADDED.value,
            sortDirection = "asc",
            requestedBy = userId,
            mediaType = mediaType,
        ).getOrNull() ?: return side
        // Asked as this user, but the bridge may speak with the API key:
        // only the user's own rows count.
        val own = page.items.filter { it.requestedBy.id == userId }
        return side.copy(nextResetAt = seerrQuotaNextResetAt(side, own, now))
    }
}

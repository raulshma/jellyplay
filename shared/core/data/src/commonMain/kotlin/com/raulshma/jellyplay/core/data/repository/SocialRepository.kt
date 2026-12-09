package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.ActivityEntry
import com.raulshma.jellyplay.core.model.HouseholdReviews
import com.raulshma.jellyplay.core.model.UserReview
import kotlinx.coroutines.flow.StateFlow

/**
 * Household social seam (Wave 3.4): shared reviews per item + the activity
 * feed mirror. Stateless reads/writes ride the plugin routes behind the
 * capability gate; the feed mirror is in-memory (refreshed on demand).
 */
interface SocialRepository {
    /** The last pulled activity feed (newest first); empty until the first refresh. */
    val activity: StateFlow<List<ActivityEntry>>

    /** Visible household reviews + average for one item; null = gated off / old plugin. */
    suspend fun getReviews(itemId: String): HouseholdReviews?

    /** Upserts the caller's review; null = gated off or the server rejected it. */
    suspend fun upsertReview(itemId: String, rating: Double?, body: String?): UserReview?

    /** Deletes the caller's own review; true when the server confirmed. */
    suspend fun deleteReview(id: String): Boolean

    /** Admin delete of any author's review. */
    suspend fun adminDeleteReview(id: String): Boolean

    /** Pulls the viewer-filtered feed into [activity]; silent no-op when gated off. */
    suspend fun refreshActivity(limit: Int = 50)
}

/** No-op seam for graphs constructed without the plugin routes. */
object NoopSocialRepository : SocialRepository {
    override val activity: StateFlow<List<ActivityEntry>> =
        kotlinx.coroutines.flow.MutableStateFlow(emptyList())

    override suspend fun getReviews(itemId: String): HouseholdReviews? = null
    override suspend fun upsertReview(itemId: String, rating: Double?, body: String?): UserReview? = null
    override suspend fun deleteReview(id: String): Boolean = false
    override suspend fun adminDeleteReview(id: String): Boolean = false
    override suspend fun refreshActivity(limit: Int) = Unit
}

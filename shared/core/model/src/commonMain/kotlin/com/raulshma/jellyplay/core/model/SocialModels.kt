package com.raulshma.jellyplay.core.model

import kotlinx.serialization.Serializable

/** Review body cap (contract) — longer bodies reject at the server. */
const val USER_REVIEW_MAX_BODY_LENGTH: Int = 2000

/** Rating band (contract): 1.0–5.0 stars in 0.5 steps. */
val USER_REVIEW_RATING_STEPS: List<Double> = (0..8).map { 1.0 + it * 0.5 }

/** One household review (server-visible rows only — filters applied server-side). */
@Serializable
data class UserReview(
    val id: String,
    val userId: String,
    val userName: String = "",
    val itemId: String,
    val rating: Double? = null,
    val body: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** Authored by the viewing user (server-computed — drives the delete affordance). */
    val mine: Boolean = false,
)

/** The reviews face for one item: visible rows + the household average (/10), derived from the rows. */
data class HouseholdReviews(
    val reviews: List<UserReview> = emptyList(),
    val householdAverage: Double? = null,
)

/** Visible household average on the /10 display scale (stars ×2); null when unrated. Mirrors the server fold. */
fun householdAverageOf(reviews: List<UserReview>): Double? {
    val ratings = reviews.mapNotNull { it.rating }
    if (ratings.isEmpty()) return null
    val mean = ratings.sum() / ratings.size
    return kotlin.math.round(mean * 2 * 10) / 10.0
}

/** Rating input validity (client mirror of the server rule; the server still validates). */
fun isValidReviewRating(rating: Double?): Boolean =
    rating == null || (rating in 1.0..5.0 && kotlin.math.abs(rating * 2 - kotlin.math.round(rating * 2)) < 0.0001)

/** Feed sighting kinds (wire spellings are the contract's). */
@Serializable
enum class ActivityKind(val wireKey: String) {
    WATCHED("watched"),
    FAVORITED("favorited"),
    REVIEWED("reviewed"),
    ;

    companion object {
        fun fromWireKey(wireKey: String?): ActivityKind? =
            entries.firstOrNull { it.wireKey == wireKey?.lowercase() }
    }
}

/** One household activity sighting. */
@Serializable
data class ActivityEntry(
    val id: Long,
    val userId: String,
    val userName: String = "",
    val itemId: String,
    val itemName: String = "",
    val kind: ActivityKind,
    val detail: String? = null,
    val ts: Long = 0L,
)

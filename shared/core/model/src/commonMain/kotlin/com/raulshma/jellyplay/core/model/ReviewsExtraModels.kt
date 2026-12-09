package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** AniList reviews + review translation projections (Wave 4.3). */

@Immutable
@Serializable
data class AniListReview(
    val author: String? = null,
    val authorUrl: String? = null,
    val summary: String? = null,
    val body: String = "",
    val score: Int? = null,
    val rating: Int = 0,
    val ratingAmount: Int = 0,
    val createdAt: String? = null,
    val url: String? = null,
)

@Immutable
@Serializable
data class AniListReviews(
    val siteUrl: String? = null,
    val reviews: List<AniListReview> = emptyList(),
)

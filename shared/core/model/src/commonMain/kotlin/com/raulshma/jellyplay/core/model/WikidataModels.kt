package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Wikidata detailed awards + chart ribbons (Wave 4.3). */

@Immutable
@Serializable
data class WikidataAward(
    val award: String,
    val result: String,
    val year: Int? = null,
    val recipients: List<String> = emptyList(),
    val works: List<String> = emptyList(),
)

@Immutable
@Serializable
data class WikidataAwards(
    val cacheKey: String,
    val found: Boolean,
    val awards: List<WikidataAward> = emptyList(),
)

@Immutable
@Serializable
data class AwardRibbons(
    val certifiedFresh: Boolean = false,
    val letterboxdRank: Int? = null,
)

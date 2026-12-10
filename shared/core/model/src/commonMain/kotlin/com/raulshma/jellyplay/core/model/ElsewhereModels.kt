package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProvider
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderRegion
import kotlinx.serialization.Serializable

/**
 * Movie release dates by release type (TMDB `/release_dates` types 3=Cinema,
 * 4=Digital, 5=Physical) resolved for the user's preferred region with fallback.
 */
@Immutable
@Serializable
data class TmdbReleaseDates(
    val cinemaDate: String? = null,
    val digitalDate: String? = null,
    val physicalDate: String? = null,
    val region: String = "US",
) {
    val hasAny: Boolean
        get() = !cinemaDate.isNullOrBlank() || !digitalDate.isNullOrBlank() || !physicalDate.isNullOrBlank()
}

/**
 * Contiguous season range sharing identical streaming providers (e.g.,
 * `"Seasons 1–6"` vs. `"Season 7"`).
 */
@Immutable
data class ElsewhereSeasonGroup(
    val seasonNumbers: List<Int>,
    val providers: List<SeerrWatchProvider>,
    val link: String? = null,
) {
    val rangeLabel: String
        get() = when {
            seasonNumbers.isEmpty() -> ""
            seasonNumbers.size == 1 -> "S${seasonNumbers.first()}"
            else -> "S${seasonNumbers.first()}–${seasonNumbers.last()}"
        }
}

/**
 * Resolved "Elsewhere" streaming-provider availability for a library Movie,
 * Series, or Season detail page.
 */
@Immutable
data class ElsewhereAvailability(
    val activeRegion: String,
    val link: String? = null,
    val providers: List<SeerrWatchProvider> = emptyList(),
    val seasonGroups: List<ElsewhereSeasonGroup> = emptyList(),
    val allRegions: Map<String, SeerrWatchProviderRegion> = emptyMap(),
    val seasonRegions: Map<Int, Map<String, SeerrWatchProviderRegion>> = emptyMap(),
) {
    val availableRegionCodes: List<String>
        get() = allRegions.keys.sorted()
}

/**
 * Pure user/admin configuration for the Elsewhere section on library details.
 */
@Immutable
@Serializable
data class ElsewhereConfig(
    val enabled: Boolean = true,
    val useSeerrRegion: Boolean = true,
    val preferredRegion: String = "US",
    val savedCountries: List<String> = DEFAULT_COUNTRIES,
    val defaultProviders: List<String> = emptyList(),
    val ignoreProvidersRegex: String = "",
    val customNotAvailableMessage: String = "",
) {
    companion object {
        val DEFAULT_COUNTRIES: List<String> = listOf("US", "GB", "CA", "AU", "DE", "FR", "JP", "BR")
    }
}

/**
 * Pure resolution, allowlist/regex filtering, and contiguous per-season
 * provider grouping for Elsewhere on library details.
 */
object ElsewhereResolver {

    /**
     * Filters [providers] by optional case-insensitive [defaultProviders]
     * allowlist and optional [ignoreProvidersRegex] exclusion pattern, keeping
     * distinct provider ids ordered by `displayPriority`.
     */
    fun filterProviders(
        providers: List<SeerrWatchProvider>,
        defaultProviders: List<String> = emptyList(),
        ignoreProvidersRegex: String = "",
    ): List<SeerrWatchProvider> {
        val allowlist = defaultProviders
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        val ignoreRegex = ignoreProvidersRegex
            .trim()
            .takeIf { it.isNotEmpty() }
            ?.let { runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull() }

        // Dedupe by provider id BEFORE the filters so one row per id is
        // tested; a repeated id keeps its best (lowest) display priority.
        val byId = providers
            .filter { it.name.trim().isNotEmpty() }
            .groupBy { it.id }
            .map { (_, same) -> same.minBy { it.displayPriority } }

        return byId
            .filter { provider ->
                val name = provider.name.trim()
                if (ignoreRegex != null && ignoreRegex.containsMatchIn(name)) return@filter false
                if (allowlist.isNotEmpty() && name.lowercase() !in allowlist) return@filter false
                true
            }
            .sortedBy { it.displayPriority }
    }

    /**
     * Groups contiguous seasons (ascending by season number) whose filtered
     * flatrate provider id sets match identically.
     */
    fun groupSeasonProviders(
        seasonRegions: Map<Int, Map<String, SeerrWatchProviderRegion>>,
        regionCode: String,
        defaultProviders: List<String> = emptyList(),
        ignoreProvidersRegex: String = "",
    ): List<ElsewhereSeasonGroup> {
        val normalizedRegion = regionCode.trim().uppercase()
        val sortedSeasons = seasonRegions.keys.filter { it > 0 }.sorted()
        if (sortedSeasons.isEmpty()) return emptyList()

        val groups = mutableListOf<ElsewhereSeasonGroup>()
        var currentSeasons = mutableListOf<Int>()
        var currentKey: List<Int>? = null
        var currentProviders: List<SeerrWatchProvider> = emptyList()
        var currentLink: String? = null

        for (seasonNumber in sortedSeasons) {
            val regionData = seasonRegions[seasonNumber]?.get(normalizedRegion)
            val filtered = filterProviders(
                providers = regionData?.streaming.orEmpty(),
                defaultProviders = defaultProviders,
                ignoreProvidersRegex = ignoreProvidersRegex,
            )
            if (filtered.isEmpty()) continue
            val key = filtered.map { it.id }
            val contiguous = currentSeasons.isNotEmpty() && seasonNumber == currentSeasons.last() + 1
            if (currentKey == key && contiguous) {
                currentSeasons.add(seasonNumber)
            } else {
                if (currentSeasons.isNotEmpty()) {
                    groups += ElsewhereSeasonGroup(
                        seasonNumbers = currentSeasons.toList(),
                        providers = currentProviders,
                        link = currentLink,
                    )
                }
                currentSeasons = mutableListOf(seasonNumber)
                currentKey = key
                currentProviders = filtered
                currentLink = regionData?.link
            }
        }
        if (currentSeasons.isNotEmpty()) {
            groups += ElsewhereSeasonGroup(
                seasonNumbers = currentSeasons.toList(),
                providers = currentProviders,
                link = currentLink,
            )
        }
        return groups
    }

    /**
     * Builds an [ElsewhereAvailability] snapshot for [regionCode] from raw
     * region maps, applying allowlist/ignore filters and per-season grouping.
     */
    fun resolve(
        regionCode: String,
        allRegions: Map<String, SeerrWatchProviderRegion>,
        seasonRegions: Map<Int, Map<String, SeerrWatchProviderRegion>> = emptyMap(),
        config: ElsewhereConfig = ElsewhereConfig(),
    ): ElsewhereAvailability {
        val normalized = regionCode.trim().uppercase().ifEmpty { "US" }
        val entry = allRegions[normalized]
        val filtered = filterProviders(
            providers = entry?.streaming.orEmpty(),
            defaultProviders = config.defaultProviders,
            ignoreProvidersRegex = config.ignoreProvidersRegex,
        )
        val groups = groupSeasonProviders(
            seasonRegions = seasonRegions,
            regionCode = normalized,
            defaultProviders = config.defaultProviders,
            ignoreProvidersRegex = config.ignoreProvidersRegex,
        )
        return ElsewhereAvailability(
            activeRegion = normalized,
            link = entry?.link,
            providers = filtered,
            seasonGroups = groups,
            allRegions = allRegions,
            seasonRegions = seasonRegions,
        )
    }
}

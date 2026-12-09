package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * DoesTheDogDie content warnings (Wave 4.3): server-cached community
 * trigger votes plus the severity fold the detail chips render.
 */

@Immutable
@Serializable
enum class DtddSeverity { RED, ORANGE, YELLOW, NEUTRAL }

/** Severity bands: red ≥90%, orange 75–89%, yellow 50–74%, below = neutral. */
fun dtddSeverity(yesPercent: Int): DtddSeverity = when {
    yesPercent >= 90 -> DtddSeverity.RED
    yesPercent >= 75 -> DtddSeverity.ORANGE
    yesPercent >= 50 -> DtddSeverity.YELLOW
    else -> DtddSeverity.NEUTRAL
}

@Immutable
@Serializable
data class ContentWarning(
    val topicId: Int,
    val name: String,
    val yes: Int,
    val no: Int,
) {
    val yesPercent: Int get() = if (yes + no == 0) 0 else kotlin.math.round(yes * 100.0 / (yes + no)).toInt()
    val severity: DtddSeverity get() = dtddSeverity(yesPercent)
    val totalVotes: Int get() = yes + no
}

@Immutable
@Serializable
data class DtddWarnings(
    val mediaType: String,
    val tmdbId: String,
    val found: Boolean,
    val confirmed: Boolean,
    val name: String? = null,
    val topics: List<ContentWarning> = emptyList(),
)

@Immutable
@Serializable
data class DtddCatalogTopic(
    val id: Int,
    val name: String,
    val category: String = "",
    val group: String = "",
)

/**
 * Tracked triggers not reported for this title (the green chips): tracked
 * names with no matching topic in the warnings payload, case-insensitive.
 */
fun dtddUnreportedTracked(tracked: List<String>, warnings: DtddWarnings?): List<String> {
    if (warnings == null || !warnings.found) return tracked
    val reported = warnings.topics.map { it.name.lowercase() }.toSet()
    return tracked.filter { it.lowercase() !in reported }
}

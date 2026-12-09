package com.raulshma.jellyplay.feature.home

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.SocialRepository
import com.raulshma.jellyplay.core.model.ActivityEntry
import com.raulshma.jellyplay.core.model.wallNowMillis
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Day buckets for the feed headers (epoch-day distance from today). */
@Immutable
enum class ActivityDayBucket { TODAY, YESTERDAY, EARLIER }

/** One day section of the household feed. */
@Immutable
data class ActivityDaySection(
    val bucket: ActivityDayBucket,
    val entries: List<ActivityEntry>,
)

/** The activity screen snapshot. */
@Immutable
data class ActivityFeedUiState(
    val sections: List<ActivityDaySection> = emptyList(),
    val loading: Boolean = false,
)

/**
 * ViewModel for the household Activity Feed (Route.ActivityFeed, a
 * NavDestination): mirrors the social repository's feed flow into
 * Today / Yesterday / Earlier sections.
 */
class ActivityFeedViewModel(
    private val socialRepository: SocialRepository,
) : JellyPlayViewModel() {

    private val _state = MutableStateFlow(ActivityFeedUiState(loading = true))
    val state: StateFlow<ActivityFeedUiState> = _state.asStateFlow()

    init {
        scope.launch { socialRepository.refreshActivity() }
        scope.launch {
            socialRepository.activity.collect { entries ->
                _state.value = ActivityFeedUiState(
                    sections = groupActivityByDay(entries, wallNowMillis()),
                    loading = false,
                )
            }
        }
    }

    /** Re-pulls the feed (pull-to-refresh / retry surface). */
    fun refresh() {
        scope.launch { socialRepository.refreshActivity() }
    }
}

/**
 * The day-grouping fold (pure): bucket by epoch-day distance from [nowMs],
 * newest-first order preserved within and across sections.
 */
fun groupActivityByDay(entries: List<ActivityEntry>, nowMs: Long): List<ActivityDaySection> {
    val today = nowMs / MILLIS_PER_DAY
    val grouped = entries.groupBy { entry ->
        when (val delta = today - entry.ts / MILLIS_PER_DAY) {
            0L -> ActivityDayBucket.TODAY
            1L -> ActivityDayBucket.YESTERDAY
            else -> if (delta > 1) ActivityDayBucket.EARLIER else ActivityDayBucket.TODAY
        }
    }
    return ActivityDayBucket.entries.mapNotNull { bucket ->
        grouped[bucket]?.takeIf { it.isNotEmpty() }?.let { ActivityDaySection(bucket, it) }
    }
}

private const val MILLIS_PER_DAY: Long = 86_400_000L

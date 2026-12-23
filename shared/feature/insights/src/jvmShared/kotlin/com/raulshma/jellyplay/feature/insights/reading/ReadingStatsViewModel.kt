package com.raulshma.jellyplay.feature.insights.reading

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.model.ReadingDayKeys
import com.raulshma.jellyplay.core.model.ReadingStatsSummary
import com.raulshma.jellyplay.core.model.ReadingStreakPolicy
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlin.time.Clock
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

@Immutable
data class ReadingStatsUiState(
    val summary: ReadingStatsSummary = ReadingStatsSummary.Empty,
    val todayDayKey: Int = 0,
    val isLoaded: Boolean = false,
)

/**
 * Cross-source reading stats (ADR-0027 D16): combines install-local `LOCAL`
 * and `JELLYFIN` reading sessions from [ReadingStatsRepository] into one
 * [ReadingStatsSummary] via [ReadingStreakPolicy]. Device-global — never
 * filtered by signed-in server or local folder roots.
 */
class ReadingStatsViewModel(
    repository: ReadingStatsRepository,
    private val todayDayKeyProvider: () -> Int = { ReadingDayKeys.keyFor(Clock.System.now().toEpochMilliseconds()) },
) : JellyPlayViewModel() {

    val uiState: StateFlow<ReadingStatsUiState> = stateIn(
        initial = ReadingStatsUiState(todayDayKey = todayDayKeyProvider()),
        started = SharingStarted.Eagerly,
        flow = repository.observeAll().map { sessions ->
            val todayDayKey = todayDayKeyProvider()
            ReadingStatsUiState(
                summary = ReadingStreakPolicy.summarize(sessions, todayDayKey),
                todayDayKey = todayDayKey,
                isLoaded = true,
            )
        },
    )
}

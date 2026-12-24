package com.raulshma.jellyplay.feature.insights.reading

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.model.ReadingDayKeys
import com.raulshma.jellyplay.core.model.ReadingStatsSummary
import com.raulshma.jellyplay.core.model.ReadingStreakPolicy
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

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
 *
 * [dayTick] re-emits the local day key at every local midnight so today-based
 * KPIs/streaks/heatmap roll over without waiting for a Room write.
 */
class ReadingStatsViewModel(
    repository: ReadingStatsRepository,
    private val todayDayKeyProvider: () -> Int = { ReadingDayKeys.keyFor(Clock.System.now().toEpochMilliseconds()) },
    dayTick: Flow<Int> = defaultLocalMidnightDayTickFlow(todayDayKeyProvider),
) : JellyPlayViewModel() {

    val uiState: StateFlow<ReadingStatsUiState> = stateIn(
        initial = ReadingStatsUiState(todayDayKey = todayDayKeyProvider()),
        started = SharingStarted.Eagerly,
        flow = combine(repository.observeAll(), dayTick) { sessions, todayDayKey ->
            ReadingStatsUiState(
                summary = ReadingStreakPolicy.summarize(sessions, todayDayKey),
                todayDayKey = todayDayKey,
                isLoaded = true,
            )
        },
    )
}

/**
 * Emits the current local day key immediately and again at each local midnight.
 * The timer suspension alone runs on [Dispatchers.Default] so test schedulers
 * draining their own queue never chase an endless chain of future midnights.
 */
private fun defaultLocalMidnightDayTickFlow(todayDayKeyProvider: () -> Int): Flow<Int> = flow {
    while (currentCoroutineContext().isActive) {
        emit(todayDayKeyProvider())
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val waitMs = (ReadingDayKeys.nextDayStartEpochMs(nowMs) - nowMs).coerceAtLeast(1_000L)
        withContext(Dispatchers.Default) { delay(waitMs) }
    }
}

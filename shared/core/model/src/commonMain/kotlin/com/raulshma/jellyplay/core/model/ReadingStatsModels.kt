package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Minimum active reading time in a local day for that day to count toward a streak (ADR-0027 D16). */
const val MIN_STREAK_DAY_DURATION_MS: Long = 60_000L

@Immutable
data class ReadingDayBucket(
    val localDayKey: Int,
    val activeDurationMs: Long,
    val pagesTurned: Int,
    val chaptersCompleted: Int,
)

@Immutable
data class ReadingFormatStat(
    val format: String,
    val activeDurationMs: Long,
    val sessions: Int,
)

@Immutable
data class ReadingSeriesStat(
    val seriesKey: String,
    val titleSnapshot: String,
    val sourceKind: ReadingSourceKind,
    val activeDurationMs: Long,
    val chaptersCompleted: Int,
)

/**
 * Cross-source reading stats snapshot over [ReadingSession] rows.
 *
 * - [weekDurationMs] is ISO week-to-date (Monday of [todayDayKey]'s week through
 *   [todayDayKey] inclusive); [monthDurationMs] is calendar month-to-date (the 1st
 *   through [todayDayKey] inclusive).
 * - [dailyBuckets] carries every local day present in the input (sorted ascending),
 *   including days under [MIN_STREAK_DAY_DURATION_MS] so heatmaps can shade them.
 * - [topSeries] groups by `seriesKey` (falling back to `bookKey` for standalone
 *   books with no series), taking title/source kind from the latest session.
 */
@Immutable
data class ReadingStatsSummary(
    val totalDurationMs: Long,
    val todayDurationMs: Long,
    val weekDurationMs: Long,
    val monthDurationMs: Long,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val totalPagesTurned: Int,
    val totalChaptersCompleted: Int,
    val dailyBuckets: List<ReadingDayBucket>,
    val byFormat: List<ReadingFormatStat>,
    val topSeries: List<ReadingSeriesStat>,
) {
    val isEmpty: Boolean
        get() = totalDurationMs <= 0L && totalPagesTurned == 0 && totalChaptersCompleted == 0

    companion object {
        val Empty: ReadingStatsSummary = ReadingStatsSummary(
            totalDurationMs = 0L,
            todayDurationMs = 0L,
            weekDurationMs = 0L,
            monthDurationMs = 0L,
            currentStreakDays = 0,
            longestStreakDays = 0,
            totalPagesTurned = 0,
            totalChaptersCompleted = 0,
            dailyBuckets = emptyList(),
            byFormat = emptyList(),
            topSeries = emptyList(),
        )
    }
}

/** Local-day (`YYYYMMDD`) epoch-millis helpers backed by [TimeZone] (no `java.time`). */
object ReadingDayKeys {
    fun keyFor(epochMs: Long, timeZone: TimeZone = TimeZone.currentSystemDefault()): Int {
        val date = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(timeZone).date
        return date.year * 10_000 + (date.month.ordinal + 1) * 100 + date.day
    }

    /** Start (epoch ms) of the local calendar day immediately after the day containing [epochMs]. */
    fun nextDayStartEpochMs(epochMs: Long, timeZone: TimeZone = TimeZone.currentSystemDefault()): Long =
        Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(timeZone).date
            .plus(1, DateTimeUnit.DAY)
            .atStartOfDayIn(timeZone)
            .toEpochMilliseconds()
}

/**
 * Pure Gregorian `YYYYMMDD` streak and totals policy (ADR-0027 D16). Uses integer
 * civil-calendar arithmetic only — identical results on Android, JVM and Native.
 */
object ReadingStreakPolicy {

    fun previousDayKey(dayKey: Int): Int = epochDayToDayKey(dayKeyToEpochDay(dayKey) - 1)

    fun nextDayKey(dayKey: Int): Int = epochDayToDayKey(dayKeyToEpochDay(dayKey) + 1)

    /** Monday of the ISO week containing [dayKey]. */
    fun weekStartDayKey(dayKey: Int): Int {
        val epochDay = dayKeyToEpochDay(dayKey)
        val isoDayOfWeek = floorMod(epochDay + 3L, 7L) + 1L
        return epochDayToDayKey(epochDay - (isoDayOfWeek - 1L))
    }

    /** First calendar day (`YYYYMM01`) of the month containing [dayKey]. */
    fun monthStartDayKey(dayKey: Int): Int = dayKey - floorMod(dayKey.toLong(), 100L).toInt() + 1

    /**
     * `(currentStreak, longestStreak)` over days whose active duration is
     * `>= minDurationMs`. The current streak counts backward from [todayDayKey]
     * when today already qualifies, otherwise from yesterday (an in-progress
     * day under the threshold never breaks yesterday's streak).
     */
    fun computeStreaks(
        activeDurationByDay: Map<Int, Long>,
        todayDayKey: Int,
        minDurationMs: Long = MIN_STREAK_DAY_DURATION_MS,
    ): Pair<Int, Int> {
        val qualifyingEpochDays = activeDurationByDay.entries
            .asSequence()
            .filter { (_, ms) -> ms >= minDurationMs }
            .map { (day, _) -> dayKeyToEpochDay(day) }
            .sorted()
            .toList()

        var longest = 0
        var run = 0
        var previousEpochDay: Long? = null
        for (day in qualifyingEpochDays) {
            run = if (previousEpochDay != null && day - previousEpochDay == 1L) run + 1 else 1
            if (run > longest) longest = run
            previousEpochDay = day
        }

        val todayQualifies = (activeDurationByDay[todayDayKey] ?: 0L) >= minDurationMs
        var cursorEpochDay = dayKeyToEpochDay(
            if (todayQualifies) todayDayKey else previousDayKey(todayDayKey),
        )
        var current = 0
        while ((activeDurationByDay[epochDayToDayKey(cursorEpochDay)] ?: 0L) >= minDurationMs) {
            current++
            cursorEpochDay--
        }
        return current to longest
    }

    fun summarize(
        sessions: List<ReadingSession>,
        todayDayKey: Int,
        topSeriesLimit: Int = 10,
    ): ReadingStatsSummary {
        val dailyBuckets = sessions
            .groupBy { it.localDayKey }
            .toSortedMap()
            .map { (dayKey, rows) ->
                ReadingDayBucket(
                    localDayKey = dayKey,
                    activeDurationMs = rows.sumOf { it.activeDurationMs.coerceAtLeast(0L) },
                    pagesTurned = rows.sumOf { it.pagesTurned.coerceAtLeast(0) },
                    chaptersCompleted = rows.count { it.completedChapter },
                )
            }
        val activeDurationByDay = dailyBuckets.associate { it.localDayKey to it.activeDurationMs }
        val weekStart = weekStartDayKey(todayDayKey)
        val monthStart = monthStartDayKey(todayDayKey)
        val (currentStreak, longestStreak) = computeStreaks(activeDurationByDay, todayDayKey)

        val byFormat = sessions
            .groupBy { it.format }
            .map { (format, rows) ->
                ReadingFormatStat(
                    format = format,
                    activeDurationMs = rows.sumOf { it.activeDurationMs.coerceAtLeast(0L) },
                    sessions = rows.size,
                )
            }
            .sortedWith(compareByDescending<ReadingFormatStat> { it.activeDurationMs }.thenBy { it.format })

        val topSeries = sessions
            .groupBy { row -> row.seriesKey?.takeIf { it.isNotBlank() } ?: row.bookKey }
            .map { (key, rows) ->
                val latest = rows.maxWithOrNull(
                    compareBy<ReadingSession> { it.endedAtMs }.thenBy { it.startedAtMs },
                ) ?: rows.first()
                ReadingSeriesStat(
                    seriesKey = key,
                    titleSnapshot = latest.titleSnapshot,
                    sourceKind = latest.sourceKind,
                    activeDurationMs = rows.sumOf { it.activeDurationMs.coerceAtLeast(0L) },
                    chaptersCompleted = rows.count { it.completedChapter },
                )
            }
            .sortedWith(
                compareByDescending<ReadingSeriesStat> { it.activeDurationMs }
                    .thenBy { it.titleSnapshot },
            )
            .take(topSeriesLimit.coerceAtLeast(0))

        return ReadingStatsSummary(
            totalDurationMs = dailyBuckets.sumOf { it.activeDurationMs },
            todayDurationMs = activeDurationByDay[todayDayKey] ?: 0L,
            weekDurationMs = dailyBuckets
                .filter { it.localDayKey in weekStart..todayDayKey }
                .sumOf { it.activeDurationMs },
            monthDurationMs = dailyBuckets
                .filter { it.localDayKey in monthStart..todayDayKey }
                .sumOf { it.activeDurationMs },
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            totalPagesTurned = dailyBuckets.sumOf { it.pagesTurned },
            totalChaptersCompleted = dailyBuckets.sumOf { it.chaptersCompleted },
            dailyBuckets = dailyBuckets,
            byFormat = byFormat,
            topSeries = topSeries,
        )
    }

    private fun floorMod(a: Long, b: Long): Long = ((a % b) + b) % b

    /** Howard Hinnant's civil-from-days (days since 1970-01-01 → `YYYYMMDD`). */
    private fun epochDayToDayKey(epochDay: Long): Int {
        val z = epochDay + 719_468L
        val era = floorDiv(z, 146_097L)
        val doe = z - era * 146_097L
        val yoe = (doe - doe / 1_460L + doe / 36_524L - doe / 146_096L) / 365L
        val y = yoe + era * 400L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val d = doy - (153L * mp + 2L) / 5L + 1L
        val m = mp + if (mp < 10L) 3L else -9L
        val year = y + if (m <= 2L) 1L else 0L
        return (year * 10_000L + m * 100L + d).toInt()
    }

    /** Howard Hinnant's days-from-civil (`YYYYMMDD` → days since 1970-01-01). */
    private fun dayKeyToEpochDay(dayKey: Int): Long {
        val d = (dayKey % 100).toLong()
        val m = ((dayKey / 100) % 100).toLong()
        var y = (dayKey / 10_000).toLong()
        y -= if (m <= 2L) 1L else 0L
        val era = floorDiv(y, 400L)
        val yoe = y - era * 400L
        val doy = (153L * (m + if (m > 2L) -3L else 9L) + 2L) / 5L + d - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146_097L + doe - 719_468L
    }

    private fun floorDiv(a: Long, b: Long): Long {
        val q = a / b
        return if ((a % b != 0L) && ((a xor b) < 0L)) q - 1L else q
    }
}

package com.raulshma.jellyplay.feature.calendar

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.CalendarFirstDayOfWeek
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrMediaType
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.onDay
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Filter applied client-side to the merged calendar stream. Kept in the UI
 * state (not in the repository query) so toggling it is instant — the data is
 * already loaded for the visible window.
 */
enum class CalendarFilter { ALL, MOVIES, SERIES }

/**
 * Combinable filter facets evaluated with [CalendarFilterMatchMode] and per-tag
 * [CalendarTagRule] (`INCLUDE` / `EXCLUDE` / `OFF`).
 */
enum class CalendarFilterTag {
    MOVIE,
    SERIES,
    MONITORED,
    UNMONITORED,
    DOWNLOADED,
    MISSING,
    WATCHLIST,
    WATCHED,
    REQUESTED,
    IN_LIBRARY,
}

enum class CalendarFilterMatchMode {
    OR,
    AND,
    ;

    fun toggle(): CalendarFilterMatchMode = if (this == OR) AND else OR
}

enum class CalendarTagRule {
    OFF,
    INCLUDE,
    EXCLUDE,
    ;

    fun next(): CalendarTagRule = when (this) {
        OFF -> INCLUDE
        INCLUDE -> EXCLUDE
        EXCLUDE -> OFF
    }
}

@Immutable
data class CalendarFilterState(
    val matchMode: CalendarFilterMatchMode = CalendarFilterMatchMode.OR,
    val tagRules: Map<CalendarFilterTag, CalendarTagRule> = emptyMap(),
) {
    fun ruleFor(tag: CalendarFilterTag): CalendarTagRule = tagRules[tag] ?: CalendarTagRule.OFF

    fun cycled(tag: CalendarFilterTag): CalendarFilterState {
        val next = ruleFor(tag).next()
        val updated = if (next == CalendarTagRule.OFF) {
            tagRules - tag
        } else {
            tagRules + (tag to next)
        }
        return copy(tagRules = updated)
    }

    fun cleared(): CalendarFilterState = copy(tagRules = emptyMap())

    val hasActiveRules: Boolean
        get() = tagRules.values.any { it != CalendarTagRule.OFF }
}

/**
 * Per-calendar-row enrichment flags resolved from Jellyfin & Seerr client-side.
 */
@Immutable
data class CalendarItemFlags(
    val isWatchlist: Boolean = false,
    val isWatched: Boolean = false,
    val isRequested: Boolean = false,
    val isInLibrary: Boolean = false,
)

@Immutable
internal data class CalendarFlagsIndex(
    val watchlistTmdbIds: Set<Int> = emptySet(),
    val watchlistTvdbIds: Set<Int> = emptySet(),
    val watchlistTitleKeys: Set<String> = emptySet(),
    val watchedTmdbIds: Set<Int> = emptySet(),
    val watchedTvdbIds: Set<Int> = emptySet(),
    val watchedTitleKeys: Set<String> = emptySet(),
    val inLibraryTmdbIds: Set<Int> = emptySet(),
    val inLibraryTvdbIds: Set<Int> = emptySet(),
    val inLibraryTitleKeys: Set<String> = emptySet(),
    val requestedTmdbIds: Set<Int> = emptySet(),
    val requestedTvdbIds: Set<Int> = emptySet(),
) {
    fun resolve(item: ArrCalendarItem): CalendarItemFlags {
        val tmdb = item.tmdbId
        val tvdb = item.tvdbId
        val titleKey = titleMatchKey(item.mediaType, item.title)
        val inLib = (tmdb != null && tmdb in inLibraryTmdbIds) ||
            (tvdb != null && tvdb in inLibraryTvdbIds) ||
            titleKey in inLibraryTitleKeys
        val watchlist = (tmdb != null && tmdb in watchlistTmdbIds) ||
            (tvdb != null && tvdb in watchlistTvdbIds) ||
            titleKey in watchlistTitleKeys
        val watched = (tmdb != null && tmdb in watchedTmdbIds) ||
            (tvdb != null && tvdb in watchedTvdbIds) ||
            titleKey in watchedTitleKeys
        val requested = (tmdb != null && tmdb in requestedTmdbIds) ||
            (tvdb != null && tvdb in requestedTvdbIds)
        return CalendarItemFlags(
            isWatchlist = watchlist,
            isWatched = watched,
            isRequested = requested,
            isInLibrary = inLib,
        )
    }

    companion object {
        fun normalizeTitle(raw: String): String =
            raw.trim()
                .lowercase()
                .replace(YEAR_SUFFIX_REGEX, "")
                .replace(NON_ALNUM_REGEX, " ")
                .trim()
                .replace(MULTI_SPACE_REGEX, " ")

        fun titleMatchKey(mediaType: ArrMediaType, title: String): String =
            "${mediaType.name}|${normalizeTitle(title)}"

        fun mediaTitleMatchKey(mediaType: MediaType, title: String): String? {
            val mapped = when (mediaType) {
                MediaType.MOVIE -> ArrMediaType.MOVIE
                MediaType.SERIES -> ArrMediaType.SERIES
                else -> return null
            }
            return titleMatchKey(mapped, title)
        }

        private val YEAR_SUFFIX_REGEX = Regex("""\s*\(\d{4}\)\s*$""")
        private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")
    }
}

/**
 * A single day bucket produced by [groupByDay]. Days are returned in ascending
 * [LocalDate] order; items within a day are sorted movies-first then by title.
 */
@Immutable
data class CalendarDay(
    val date: LocalDate,
    val items: List<ArrCalendarItem>,
)

fun matchesFilterTag(
    tag: CalendarFilterTag,
    item: ArrCalendarItem,
    flags: CalendarItemFlags,
): Boolean = when (tag) {
    CalendarFilterTag.MOVIE -> item.mediaType == ArrMediaType.MOVIE
    CalendarFilterTag.SERIES -> item.mediaType == ArrMediaType.SERIES
    CalendarFilterTag.MONITORED -> item.monitored
    CalendarFilterTag.UNMONITORED -> !item.monitored
    CalendarFilterTag.DOWNLOADED -> item.hasFile
    CalendarFilterTag.MISSING -> !item.hasFile
    CalendarFilterTag.WATCHLIST -> flags.isWatchlist
    CalendarFilterTag.WATCHED -> flags.isWatched
    CalendarFilterTag.REQUESTED -> flags.isRequested
    CalendarFilterTag.IN_LIBRARY -> flags.isInLibrary
}

/**
 * Evaluates both the legacy [CalendarFilter] toggle and the combinable OR/AND/NOT
 * [CalendarFilterState] tags against an [ArrCalendarItem] and its resolved [flags].
 */
fun matchesCalendarFilters(
    item: ArrCalendarItem,
    flags: CalendarItemFlags,
    legacyFilter: CalendarFilter,
    filterState: CalendarFilterState,
    includeUnmonitored: Boolean = true,
): Boolean {
    if (!includeUnmonitored && !item.monitored) return false
    when (legacyFilter) {
        CalendarFilter.ALL -> Unit
        CalendarFilter.MOVIES -> if (item.mediaType != ArrMediaType.MOVIE) return false
        CalendarFilter.SERIES -> if (item.mediaType != ArrMediaType.SERIES) return false
    }
    val excludes = filterState.tagRules.entries
        .filter { it.value == CalendarTagRule.EXCLUDE }
        .map { it.key }
    if (excludes.any { matchesFilterTag(it, item, flags) }) return false

    val includes = filterState.tagRules.entries
        .filter { it.value == CalendarTagRule.INCLUDE }
        .map { it.key }
    if (includes.isEmpty()) return true

    return when (filterState.matchMode) {
        CalendarFilterMatchMode.OR -> includes.any { matchesFilterTag(it, item, flags) }
        CalendarFilterMatchMode.AND -> includes.all { matchesFilterTag(it, item, flags) }
    }
}

/**
 * Groups items by their release day, applies [filter] (+ optional combinable [filterState]
 * and [dateRange]), and sorts. Days with no matching items after filtering are omitted.
 */
fun groupByDay(
    items: List<ArrCalendarItem>,
    filter: CalendarFilter,
    filterState: CalendarFilterState = CalendarFilterState(),
    itemFlags: Map<String, CalendarItemFlags> = emptyMap(),
    includeUnmonitored: Boolean = true,
    dateRange: ClosedRange<LocalDate>? = null,
): List<CalendarDay> {
    val filtered = items.filter { item ->
        val flags = itemFlags[item.rowKey()] ?: CalendarItemFlags()
        matchesCalendarFilters(
            item = item,
            flags = flags,
            legacyFilter = filter,
            filterState = filterState,
            includeUnmonitored = includeUnmonitored,
        )
    }
    return filtered
        .mapNotNull { item ->
            val day = item.airDateDay() ?: return@mapNotNull null
            if (dateRange != null && day !in dateRange) return@mapNotNull null
            day to item
        }
        .groupBy({ it.first }, { it.second })
        .map { (date, dayItems) -> CalendarDay(date = date, items = dayItems.sortedWith(dayComparator())) }
        .sortedBy { it.date }
}

/** Movies first (released media surfaces higher), then alphabetical by title. */
private fun dayComparator(): Comparator<ArrCalendarItem> = Comparator { a, b ->
    val typeRank = typeRank(a.mediaType).compareTo(typeRank(b.mediaType))
    if (typeRank != 0) typeRank else a.title.compareTo(b.title, ignoreCase = true)
}

private fun typeRank(mediaType: ArrMediaType): Int = when (mediaType) {
    ArrMediaType.MOVIE -> 0
    ArrMediaType.SERIES -> 1
}

/**
 * Relative-to-today label for a day header, or `null` when the day is outside
 * the ±6-day window.
 */
fun LocalDate.toRelativeLabel(today: LocalDate): String? {
    val days = today.daysUntil(this)
    return when {
        days == 0 -> "Today"
        days == 1 -> "Tomorrow"
        days == -1 -> "Yesterday"
        days in 2..6 -> "In $days days"
        days in -6..-2 -> "${-days} days ago"
        else -> null
    }
}

/** `true` when [date] falls inside the calendar month [month]. */
fun LocalDate.isInMonth(month: YearMonth): Boolean =
    year == month.year && this.month == month.month

fun CalendarFirstDayOfWeek.toDayOfWeek(): DayOfWeek = when (this) {
    CalendarFirstDayOfWeek.SUNDAY -> DayOfWeek.SUNDAY
    CalendarFirstDayOfWeek.MONDAY -> DayOfWeek.MONDAY
    CalendarFirstDayOfWeek.SATURDAY -> DayOfWeek.SATURDAY
}

/** Maps Sunday..Saturday to 0..6 in ISO weekday order starting at Monday=0 (Sunday=6). */
private fun DayOfWeek.zeroBasedMonday(): Int = ordinal

fun orderedWeekdays(firstDayOfWeek: CalendarFirstDayOfWeek): List<DayOfWeek> {
    val all = DayOfWeek.entries
    val startIdx = firstDayOfWeek.toDayOfWeek().zeroBasedMonday()
    return List(7) { offset -> all[(startIdx + offset) % 7] }
}

fun weekdayShortHeader(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "Mon"
    DayOfWeek.TUESDAY -> "Tue"
    DayOfWeek.WEDNESDAY -> "Wed"
    DayOfWeek.THURSDAY -> "Thu"
    DayOfWeek.FRIDAY -> "Fri"
    DayOfWeek.SATURDAY -> "Sat"
    DayOfWeek.SUNDAY -> "Sun"
}

/**
 * Inclusive 7-day window containing [anchorDate], aligned to [firstDayOfWeek].
 */
fun weekWindow(
    anchorDate: LocalDate,
    firstDayOfWeek: CalendarFirstDayOfWeek,
): Pair<LocalDate, LocalDate> {
    val anchorIdx = anchorDate.dayOfWeek.zeroBasedMonday()
    val startIdx = firstDayOfWeek.toDayOfWeek().zeroBasedMonday()
    val offset = (anchorIdx - startIdx + 7) % 7
    val start = anchorDate.minus(DatePeriod(days = offset))
    val end = start.plus(6, DateTimeUnit.DAY)
    return start to end
}

/**
 * Rolling 30-day Agenda window (`[anchorDate, anchorDate + 29 days]`).
 */
fun agendaWindow(anchorDate: LocalDate): Pair<LocalDate, LocalDate> =
    anchorDate to anchorDate.plus(29, DateTimeUnit.DAY)

/**
 * Padded 7-column month grid cells aligned to [firstDayOfWeek].
 * Leading and trailing slots outside [month] are `null`.
 */
fun monthGridCells(
    month: YearMonth,
    firstDayOfWeek: CalendarFirstDayOfWeek,
): List<LocalDate?> {
    val firstOfMonth = month.onDay(1)
    val lastOfMonth = month.lastDay
    val startIdx = firstDayOfWeek.toDayOfWeek().zeroBasedMonday()
    val firstDayIdx = firstOfMonth.dayOfWeek.zeroBasedMonday()
    val leadingNulls = (firstDayIdx - startIdx + 7) % 7
    val totalDays = lastOfMonth.day
    val rawCount = leadingNulls + totalDays
    val trailingNulls = (7 - (rawCount % 7)) % 7
    return buildList(rawCount + trailingNulls) {
        repeat(leadingNulls) { add(null) }
        for (day in 1..totalDays) {
            add(month.onDay(day))
        }
        repeat(trailingNulls) { add(null) }
    }
}

/** Compact episode badge e.g. `"S02E05"` when episode metadata is present. */
fun formatEpisodeTag(item: ArrCalendarItem): String? {
    val s = item.seasonNumber
    val e = item.episodeNumber
    return when {
        s != null && e != null -> "S${s.toString().padStart(2, '0')}E${e.toString().padStart(2, '0')}"
        e != null -> "E${e.toString().padStart(2, '0')}"
        else -> null
    }
}

/**
 * Formats an ISO-8601 `airDateUtc` timestamp into a localized clock string (`"20:30"` vs `"8:30 PM"`),
 * returning `null` when [airDateUtc] is date-only (`"2026-08-15"`).
 */
fun formatAirTimeLabel(
    airDateUtc: String?,
    use24h: Boolean,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String? {
    val raw = airDateUtc?.trim() ?: return null
    if (!raw.contains('T')) return null
    val localTime = runCatching {
        Instant.parse(raw).toLocalDateTime(timeZone).time
    }.getOrElse {
        val timePart = raw.substringAfter('T', "")
        val hour = timePart.take(2).toIntOrNull() ?: return null
        val minute = timePart.drop(3).take(2).toIntOrNull() ?: return null
        return formatHourMinute(hour, minute, use24h)
    }
    return formatHourMinute(localTime.hour, localTime.minute, use24h)
}

private fun formatHourMinute(hour: Int, minute: Int, use24h: Boolean): String {
    val mm = minute.toString().padStart(2, '0')
    return if (use24h) {
        "${hour.toString().padStart(2, '0')}:$mm"
    } else {
        val suffix = if (hour < 12) "AM" else "PM"
        val h12 = when (val mod = hour % 12) {
            0 -> 12
            else -> mod
        }
        "$h12:$mm $suffix"
    }
}

/** Day-of-week + day-of-month label, e.g. "Mon, Jul 14". */
fun LocalDate.toDayHeaderLabel(): String = calendarDayHeaderLabel(this)

/** Full month + year label, e.g. "July 2026". */
fun YearMonth.toMonthYearLabel(): String = calendarMonthYearLabel(this)

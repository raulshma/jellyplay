package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
enum class CalendarViewMode {
    DAY,
    WEEK,
    MONTH,
    AGENDA,
}

@Immutable
@Serializable
enum class CalendarPresentationMode {
    LIST,
    BACKDROP,
    CARDS,
}

@Immutable
@Serializable
enum class CalendarFirstDayOfWeek {
    SUNDAY,
    MONDAY,
    SATURDAY,
}

/**
 * Persisted preferences for the Upcoming Calendar multi-view screen.
 * [timeFormat24h] nullable override falls back to `AppearanceStore.appearance.value.timeUse24h`.
 */
@Immutable
@Serializable
data class CalendarConfig(
    val viewMode: CalendarViewMode = CalendarViewMode.MONTH,
    val presentationMode: CalendarPresentationMode = CalendarPresentationMode.LIST,
    val firstDayOfWeek: CalendarFirstDayOfWeek = CalendarFirstDayOfWeek.MONDAY,
    val timeFormat24h: Boolean? = null,
    val includeUnmonitored: Boolean = true,
)

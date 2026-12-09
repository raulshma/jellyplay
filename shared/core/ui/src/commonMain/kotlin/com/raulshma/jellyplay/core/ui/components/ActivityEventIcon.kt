package com.raulshma.jellyplay.core.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.filled.AlertTriangle
import com.composables.icons.tabler.filled.CalendarEvent
import com.composables.icons.tabler.filled.DeviceDesktop
import com.composables.icons.tabler.filled.Folder
import com.composables.icons.tabler.filled.InfoCircle
import com.composables.icons.tabler.filled.Key
import com.composables.icons.tabler.filled.Lock
import com.composables.icons.tabler.filled.PlayerPlay
import com.composables.icons.tabler.filled.Puzzle
import com.composables.icons.tabler.filled.User
import com.composables.icons.tabler.outline.AlertTriangle
import com.composables.icons.tabler.outline.CalendarEvent
import com.composables.icons.tabler.outline.DeviceDesktop
import com.composables.icons.tabler.outline.Folder
import com.composables.icons.tabler.outline.InfoCircle
import com.composables.icons.tabler.outline.Key
import com.composables.icons.tabler.outline.Lock
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Puzzle
import com.composables.icons.tabler.outline.User
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.model.ActivityEventKind
import com.raulshma.jellyplay.core.model.ActivityLogEntry
import com.raulshma.jellyplay.core.model.ActivityLogSeverity
import com.raulshma.jellyplay.core.model.eventKind

/**
 * The tint of an activity glyph: the entry's own colour family, keyed on its
 * [ActivityEventKind] (the `core:model` fold — never re-derived here) over
 * the scheme's accent roles. A WARNING / ERROR / FATAL severity outranks the
 * kind, so an alert reads as an alert whatever happened — the information the
 * former severity-only dot carried, kept.
 */
@Composable
fun activityEventColor(kind: ActivityEventKind, severity: ActivityLogSeverity): Color = when (severity) {
    ActivityLogSeverity.ERROR,
    ActivityLogSeverity.FATAL -> MaterialTheme.colorScheme.error

    ActivityLogSeverity.WARNING -> StatusColors.warning

    else -> when (kind) {
        ActivityEventKind.LOCKED_OUT,
        ActivityEventKind.FAILED -> MaterialTheme.colorScheme.error

        ActivityEventKind.PLAYBACK -> MaterialTheme.colorScheme.tertiary

        ActivityEventKind.USER,
        ActivityEventKind.DEVICE -> MaterialTheme.colorScheme.secondary

        ActivityEventKind.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant

        ActivityEventKind.SIGN_IN,
        ActivityEventKind.PLUGIN,
        ActivityEventKind.TASK,
        ActivityEventKind.LIBRARY -> MaterialTheme.colorScheme.primary
    }
}

/**
 * An activity-log entry's glyph: the icon of its [ActivityEventKind] in the
 * user's IconStyle ([ScopedIcon] — outline / filled / emoji per the
 * `icon_style` pref), tinted with [activityEventColor] unless [tint] pins it
 * to the caller's container. The single renderer behind every activity
 * surface (the admin recent-activity timeline, the newsletter digest) — a
 * surface mapping entry types to icons of its own is the defect.
 */
@Composable
fun ActivityEventIcon(
    entry: ActivityLogEntry,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) {
    val kind = entry.eventKind()
    ScopedIcon(
        lucide = kind.lucideIcon,
        material = kind.filledIcon,
        emoji = kind.emoji,
        modifier = modifier,
        tint = tint ?: activityEventColor(kind, entry.severity),
    )
}

private val ActivityEventKind.lucideIcon: ImageVector
    get() = when (this) {
        ActivityEventKind.LOCKED_OUT -> Tabler.Outline.Lock
        ActivityEventKind.FAILED -> Tabler.Outline.AlertTriangle
        ActivityEventKind.SIGN_IN -> Tabler.Outline.Key
        ActivityEventKind.PLAYBACK -> Tabler.Outline.PlayerPlay
        ActivityEventKind.USER -> Tabler.Outline.User
        ActivityEventKind.PLUGIN -> Tabler.Outline.Puzzle
        ActivityEventKind.TASK -> Tabler.Outline.CalendarEvent
        ActivityEventKind.DEVICE -> Tabler.Outline.DeviceDesktop
        ActivityEventKind.LIBRARY -> Tabler.Outline.Folder
        ActivityEventKind.SYSTEM -> Tabler.Outline.InfoCircle
    }

private val ActivityEventKind.filledIcon: ImageVector
    get() = when (this) {
        ActivityEventKind.LOCKED_OUT -> Tabler.Filled.Lock
        ActivityEventKind.FAILED -> Tabler.Filled.AlertTriangle
        ActivityEventKind.SIGN_IN -> Tabler.Filled.Key
        ActivityEventKind.PLAYBACK -> Tabler.Filled.PlayerPlay
        ActivityEventKind.USER -> Tabler.Filled.User
        ActivityEventKind.PLUGIN -> Tabler.Filled.Puzzle
        ActivityEventKind.TASK -> Tabler.Filled.CalendarEvent
        ActivityEventKind.DEVICE -> Tabler.Filled.DeviceDesktop
        ActivityEventKind.LIBRARY -> Tabler.Filled.Folder
        ActivityEventKind.SYSTEM -> Tabler.Filled.InfoCircle
    }

private val ActivityEventKind.emoji: String
    get() = when (this) {
        ActivityEventKind.LOCKED_OUT -> "🔒"
        ActivityEventKind.FAILED -> "⚠️"
        ActivityEventKind.SIGN_IN -> "🔑"
        ActivityEventKind.PLAYBACK -> "▶️"
        ActivityEventKind.USER -> "👤"
        ActivityEventKind.PLUGIN -> "🧩"
        ActivityEventKind.TASK -> "🗓️"
        ActivityEventKind.DEVICE -> "🖥️"
        ActivityEventKind.LIBRARY -> "📁"
        ActivityEventKind.SYSTEM -> "ℹ️"
    }

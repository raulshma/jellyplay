package com.raulshma.jellyplay.feature.newsletter

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/**
 * True when [name] is an id fragment rather than a display name — a long
 * all-hex token with at least one digit (Jellyfin's unconfigured-server
 * default). Pure so the eyebrow gate is unit-testable.
 */
internal fun isServerIdLike(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed.length >= 8 &&
        trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } &&
        trimmed.any { it.isDigit() }
}

@Composable
fun NewsletterHeader(
    serverName: String,
    modifier: Modifier = Modifier,
) {
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    val greeting = when (today.dayOfWeek) {
        DayOfWeek.SATURDAY, DayOfWeek.SUNDAY -> "Weekend Digest"
        else -> "Your Daily Digest"
    }

    Column(modifier = modifier.padding(vertical = 8.dp)) {
        // Hash-like names stay hidden (V-60): an unconfigured server's name
        // is its id fragment ("42d39629daa3"), which read as a stray
        // lavender eyebrow above the greeting.
        if (serverName.isNotBlank() && !isServerIdLike(serverName)) {
            Text(
                text = serverName,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(2.dp))
        }
        Text(
            text = greeting,
            style = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = newsletterHeaderDateLabel(today),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

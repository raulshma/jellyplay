package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import com.raulshma.jellyplay.core.designsystem.theme.playerScrimColor
import com.raulshma.jellyplay.core.ui.components.ParentalRatingPalette
import com.raulshma.jellyplay.core.ui.components.LocalColoredRatingsEnabled
import com.raulshma.jellyplay.core.ui.components.ParentalRatingPill
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_advisory_rated
import org.jetbrains.compose.resources.stringResource

/**
 * Netflix-style 5-second playback-start content advisory card shown at the
 * top-start corner of the video surface. Non-interactive (taps fall through to
 * the player gesture layer), colored by [ParentalRatingPalette].
 */
@Composable
internal fun PlaybackAdvisoryCard(
    officialRating: String?,
    advisoryTags: List<String>,
    genres: List<String>,
    modifier: Modifier = Modifier,
) {
    val rating = officialRating?.trim()?.takeIf { it.isNotEmpty() }
    val descriptorLine = remember(advisoryTags, genres) {
        val list = if (advisoryTags.isNotEmpty()) advisoryTags else genres.take(3)
        list.joinToString(separator = " · ")
    }
    if (rating == null && descriptorLine.isEmpty()) return

    // The accent bar and the pill follow the colored-ratings pref together
    // (the pill's `colored` default); off, the bar falls back to the
    // on-scrim ink so the card reads as one neutral piece.
    val coloredRatings = LocalColoredRatingsEnabled.current
    val onScrim = playerOnScrim()
    val accentColor = remember(rating, coloredRatings, onScrim) {
        if (coloredRatings) ParentalRatingPalette.colorsFor(rating).border else onScrim.copy(alpha = 0.6f)
    }

    Surface(
        modifier = modifier.widthIn(max = 380.dp),
        shape = ShapeCache.smooth12,
        color = playerScrimColor().copy(alpha = 0.84f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor),
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (rating != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ParentalRatingPill(rating = rating)
                        Text(
                            text = stringResource(Res.string.player_advisory_rated, rating),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = playerOnScrim(),
                            maxLines = 1,
                        )
                    }
                }
                if (descriptorLine.isNotEmpty()) {
                    Text(
                        text = descriptorLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = playerOnScrim().copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

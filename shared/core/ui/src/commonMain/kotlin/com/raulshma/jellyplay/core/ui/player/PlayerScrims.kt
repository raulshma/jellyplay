package com.raulshma.jellyplay.core.ui.player

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.raulshma.jellyplay.core.designsystem.theme.playerScrimColor

/**
 * Top-of-screen gradient scrim for player chrome (strongest at the top edge).
 * Extracted from :feature:player:video's PlayerControls so the live player
 * can reuse the same look. Must be called from a composable scope.
 */
@Composable
fun Modifier.playerTopScrim(): Modifier {
    val scrim = playerScrimColor()
    return remember(scrim) {
        Modifier.background(
            Brush.verticalGradient(
                // Strengthened (V-34): at 0.6/0.3/0.08 the scrim had already
                // faded to ~0.1 by the subtitle line, so title/subtitle/
                // "Ends at" washed out over bright frames (pale sky, snow).
                colors = listOf(
                    scrim.copy(alpha = 0.78f),
                    scrim.copy(alpha = 0.55f),
                    scrim.copy(alpha = 0.28f),
                    Color.Transparent,
                ),
            ),
        )
    }
}

/**
 * Bottom-of-screen gradient scrim for player chrome (strongest at the bottom edge).
 * Must be called from a composable scope.
 */
@Composable
fun Modifier.playerBottomScrim(): Modifier {
    val scrim = playerScrimColor()
    return remember(scrim) {
        Modifier.background(
            Brush.verticalGradient(
                // Strengthened with the top scrim (V-34/V-37): the seekbar
                // and button row sit in the lower third, where the shipped
                // 0.1 mid-stop left metadata chips and icon discs washed
                // out over bright frames.
                colors = listOf(
                    Color.Transparent,
                    scrim.copy(alpha = 0.18f),
                    scrim.copy(alpha = 0.62f),
                    scrim.copy(alpha = 0.82f),
                ),
            ),
        )
    }
}

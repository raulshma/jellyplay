package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf

import com.raulshma.jellyplay.core.model.ColorStyle

val LocalArtworkColors = compositionLocalOf<ArtworkColors?> { null }

@Composable
fun ArtworkThemeWrapper(
    imageUrl: String?,
    dynamicTheming: Boolean = true,
    darkTheme: Boolean = false,
    oledMode: Boolean = false,
    colorStyle: ColorStyle = ColorStyle.TONAL_SPOT,
    accentColorSwatch: String = "dynamic",
    content: @Composable () -> Unit,
) {
    val colors = if (dynamicTheming && !imageUrl.isNullOrBlank()) rememberArtworkColors(imageUrl) else null
    // Keep one content call site as the seed and palette arrive. Moving the
    // subtree between themed and unthemed branches destroys remembered list
    // state and unregisters shared artwork in the middle of navigation.
    val colorScheme: androidx.compose.material3.ColorScheme? = remember(
        colors, darkTheme, oledMode, colorStyle, accentColorSwatch,
    ) {
        colors?.let {
            ArtworkColorExtractor.generateColorScheme(
                artworkColors = it,
                darkTheme = darkTheme,
                oledMode = oledMode,
                colorStyle = colorStyle,
                accentColorSwatch = accentColorSwatch,
            )
        }
    }

    CompositionLocalProvider(LocalArtworkColors provides colors) {
        MaterialTheme(
            colorScheme = colorScheme ?: MaterialTheme.colorScheme,
            content = content,
        )
    }
}

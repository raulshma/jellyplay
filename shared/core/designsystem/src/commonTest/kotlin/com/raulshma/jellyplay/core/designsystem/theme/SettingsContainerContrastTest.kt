package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Pins the settings-critical contrast pairs for every hand-authored scheme
 * (ADR-0023/0024 variants with fixed palettes), computed the way the
 * settings UI layers them:
 *
 *  - grouped row fill: `surfaceContainerLowest` in light mode,
 *    `surfaceContainerHigh` (solid) in dark — see
 *    `groupedItemContainerColor`;
 *  - group fill: `surfaceContainerLow` — see `settingsGroupContainerColor`;
 *  - picker sheet surface underneath a selected wash: `surface`;
 *  - unchecked switch: thumb `onSurfaceVariant` on track
 *    `surfaceContainerHighest`.
 *
 * Pairs asserted at WCAG AA for text (4.5:1): headline `onSurface`, subtitle /
 * placeholder `onSurfaceVariant` (full strength — placeholders no longer take
 * an alpha), and selected-picker-row ink on `primaryContainer` blended over the
 * surface it actually sits on. The switch thumb is a non-text graphic,
 * asserted at 3:1. These pins exist because several schemes shipped pairs that
 * collapsed to ~1.0–3.3:1 (identical outline/container-highest hexes,
 * translucent-accent containers paired with the accent as their on-color)
 * while the components consuming them looked correct in isolation.
 *
 * The light/dark step is carried from the scheme constructor, never guessed
 * from luminance: that guess is exactly the `LocalIsLightTheme` seam the
 * production resolvers read.
 *
 * Generator-backed variants (Vivid/Sakura/VectorPop/Aurora primaries,
 * Standard Dynamic) derive their roles from seeds/wallpaper and are covered
 * by tone-correct generation, not pinned here.
 */
class SettingsContainerContrastTest {

    private data class SchemeCase(
        val name: String,
        val scheme: ColorScheme,
        val isLight: Boolean,
    )

    private fun groupedRowFill(case: SchemeCase): Color =
        if (case.isLight) case.scheme.surfaceContainerLowest else case.scheme.surfaceContainerHigh

    private fun bestInkRatio(wash: Color, scheme: ColorScheme): Double = maxOf(
        wcagContrastRatio(scheme.onSurface, wash),
        wcagContrastRatio(scheme.onPrimaryContainer, wash),
    )

    private val handSchemes: List<SchemeCase> = listOf(
        SchemeCase("Synthwave/magenta", getSynthwaveColorScheme("magenta"), isLight = false),
        SchemeCase("Synthwave/cyan", getSynthwaveColorScheme("cyan"), isLight = false),
        SchemeCase("Synthwave/violet", getSynthwaveColorScheme("violet"), isLight = false),
        SchemeCase("Synthwave/orange", getSynthwaveColorScheme("orange"), isLight = false),
        SchemeCase("Soothing/ocean-light", getSoothingColorScheme("ocean", isDark = false), isLight = true),
        SchemeCase("Soothing/ocean-dark", getSoothingColorScheme("ocean", isDark = true), isLight = false),
        SchemeCase("Soothing/lavender-light", getSoothingColorScheme("lavender", isDark = false), isLight = true),
        SchemeCase("Soothing/amber-light", getSoothingColorScheme("amber", isDark = false), isLight = true),
        SchemeCase("Monochrome-light", getMonochromeColorScheme(isDark = false), isLight = true),
        SchemeCase("Monochrome-dark", getMonochromeColorScheme(isDark = true), isLight = false),
        SchemeCase("Expressive-light", getExpressiveColorScheme(isDark = false), isLight = true),
        SchemeCase("Expressive-dark", getExpressiveColorScheme(isDark = true), isLight = false),
        SchemeCase("Minimal-light", getMinimalColorScheme(isDark = false), isLight = true),
        SchemeCase("Minimal-dark", getMinimalColorScheme(isDark = true), isLight = false),
    )

    @Test
    fun `settings text pairs meet AA on the grouped row fill`() {
        for (case in handSchemes) {
            val row = groupedRowFill(case)
            assertTrue(
                wcagContrastRatio(case.scheme.onSurface, row) >= 4.5,
                "${case.name}: onSurface on grouped row = ${wcagContrastRatio(case.scheme.onSurface, row)}",
            )
            assertTrue(
                wcagContrastRatio(case.scheme.onSurfaceVariant, row) >= 4.5,
                "${case.name}: onSurfaceVariant (subtitle/placeholder) on grouped row = " +
                    wcagContrastRatio(case.scheme.onSurfaceVariant, row),
            )
        }
    }

    @Test
    fun `container ladder never collapses into the background`() {
        // The row must separate from its immediate backdrop (the group fill).
        // Either the row or the group fill must also differ from the screen
        // background, but which one varies by scheme: Soothing light puts the
        // group on the background color, Monochrome light puts the row on it.
        // What is never allowed is both layers matching the background.
        for (case in handSchemes) {
            val row = groupedRowFill(case)
            val group = case.scheme.surfaceContainerLow
            val background = case.scheme.background
            assertTrue(row != group, "${case.name}: grouped row fill equals the group fill")
            assertTrue(
                row != background || group != background,
                "${case.name}: both the row and group fills equal the screen background",
            )
        }
    }

    @Test
    fun `unchecked switch thumb separates from its track`() {
        for (case in handSchemes) {
            val ratio = wcagContrastRatio(case.scheme.onSurfaceVariant, case.scheme.surfaceContainerHighest)
            assertTrue(ratio >= 3.0, "${case.name}: unchecked thumb vs track = $ratio")
        }
    }

    @Test
    fun `selected picker row text meets AA on the container wash`() {
        // Mirrors primaryContainerContentColor: the higher-contrast ink of
        // onSurface / onPrimaryContainer over the composited wash. The wash is
        // painted over two backdrops — the picker sheet's `surface` and a
        // grouped row fill (position badges, search-result chips) — so both
        // bases must clear AA or the resolver can pick a losing ink on one.
        for (case in handSchemes) {
            val scheme = case.scheme
            val sheetWash = compositeOver(scheme.primaryContainer, scheme.surface)
            assertTrue(
                bestInkRatio(sheetWash, scheme) >= 4.5,
                "${case.name}: best ink on primaryContainer over sheet surface = ${bestInkRatio(sheetWash, scheme)}",
            )
            val groupedWash = compositeOver(scheme.primaryContainer, groupedRowFill(case))
            assertTrue(
                bestInkRatio(groupedWash, scheme) >= 4.5,
                "${case.name}: best ink on primaryContainer over grouped row = ${bestInkRatio(groupedWash, scheme)}",
            )
        }
    }
}

package com.raulshma.jellyplay.feature.onboarding.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.BrightnessHalf
import com.composables.icons.tabler.outline.BrightnessUp
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Moon
import com.composables.icons.tabler.outline.Palette
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsLightTheme
import com.raulshma.jellyplay.core.model.ColorStyle
import com.raulshma.jellyplay.core.model.ContrastLevel
import com.raulshma.jellyplay.core.model.ThemeMode
import com.raulshma.jellyplay.core.ui.components.AccentColorPicker
import com.raulshma.jellyplay.core.ui.components.ColorStylePicker
import com.raulshma.jellyplay.core.ui.components.supportsDynamicColor
import com.raulshma.jellyplay.feature.onboarding.generated.resources.Res
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_contrast
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_contrast_default
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_contrast_high
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_contrast_medium
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_dynamic_theming
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_dynamic_theming_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_home_hero
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_home_hero_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_oled_mode
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_oled_mode_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme_dark
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme_light
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme_scheduled
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme_system
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_performance_enable
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_performance_enable_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_performance_mode
import org.jetbrains.compose.resources.stringResource

@Composable
fun AppearanceStep(
    themeMode: ThemeMode,
    dynamicTheming: Boolean,
    oledMode: Boolean,
    contrastLevel: ContrastLevel,
    accentColorSwatch: String,
    colorStyle: ColorStyle,
    homeHeroEnabled: Boolean,
    performanceMode: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicThemingChange: (Boolean) -> Unit,
    onOledModeChange: (Boolean) -> Unit,
    onContrastLevelChange: (ContrastLevel) -> Unit,
    onAccentColorSwatchChange: (String) -> Unit,
    onColorStyleChange: (ColorStyle) -> Unit,
    onHomeHeroEnabledChange: (Boolean) -> Unit,
    onPerformanceModeChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = OnboardingPageHorizontalPadding,
                top = 12.dp,
                end = OnboardingPageHorizontalPadding,
                bottom = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OnboardingStepScaffold(
            title = stringResource(Res.string.onboarding_appearance_title),
            subtitle = stringResource(Res.string.onboarding_appearance_subtitle),
            icon = Tabler.Outline.Palette,
        ) {
            OnboardingField(label = stringResource(Res.string.onboarding_appearance_theme)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Two-up: four icon cards in one row break long labels mid-word
                    // ("Syst/em", "Sch/edul/ed") at high device density and clip the
                    // selection checkmark. Two per row keeps every label on one line.
                    ThemeMode.entries.chunked(2).forEach { rowModes ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                        ) {
                            rowModes.forEach { mode ->
                                OnboardingOptionCard(
                                    label = mode.label(),
                                    icon = when (mode) {
                                        ThemeMode.SYSTEM -> Tabler.Outline.BrightnessHalf
                                        ThemeMode.LIGHT -> Tabler.Outline.BrightnessUp
                                        ThemeMode.DARK -> Tabler.Outline.Moon
                                        ThemeMode.SCHEDULED -> Tabler.Outline.Clock
                                    },
                                    selected = mode == themeMode,
                                    onClick = { onThemeModeChange(mode) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            OnboardingField(label = stringResource(Res.string.onboarding_appearance_contrast)) {
                OnboardingChoiceChips(
                    options = ContrastLevel.entries,
                    selected = contrastLevel,
                    label = { it.label() },
                    onSelect = onContrastLevelChange,
                )
            }

            AccentColorPicker(
                selectedSwatch = accentColorSwatch,
                isDark = !LocalIsLightTheme.current,
                onSwatchSelected = onAccentColorSwatchChange,
            )

            ColorStylePicker(
                selectedStyle = colorStyle,
                onStyleSelected = onColorStyleChange,
            )

            if (supportsDynamicColor) {
                OnboardingToggleRow(
                    title = stringResource(Res.string.onboarding_appearance_dynamic_theming),
                    subtitle = stringResource(Res.string.onboarding_appearance_dynamic_theming_subtitle),
                    checked = dynamicTheming,
                    onCheckedChange = onDynamicThemingChange,
                )
            }

            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_appearance_oled_mode),
                subtitle = stringResource(Res.string.onboarding_appearance_oled_mode_subtitle),
                checked = oledMode,
                onCheckedChange = onOledModeChange,
            )

            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_appearance_home_hero),
                subtitle = stringResource(Res.string.onboarding_appearance_home_hero_subtitle),
                checked = homeHeroEnabled,
                onCheckedChange = onHomeHeroEnabledChange,
            )

            // Performance used to be its own single-toggle step; it rides this
            // step now so no setting is lost and the wizard stays at 10 pages.
            OnboardingField(label = stringResource(Res.string.onboarding_performance_mode)) {
                OnboardingToggleRow(
                    title = stringResource(Res.string.onboarding_performance_enable),
                    subtitle = stringResource(Res.string.onboarding_performance_enable_subtitle),
                    checked = performanceMode,
                    onCheckedChange = onPerformanceModeChange,
                )
            }
        }
    }
}

@Composable
private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> stringResource(Res.string.onboarding_appearance_theme_system)
    ThemeMode.LIGHT -> stringResource(Res.string.onboarding_appearance_theme_light)
    ThemeMode.DARK -> stringResource(Res.string.onboarding_appearance_theme_dark)
    ThemeMode.SCHEDULED -> stringResource(Res.string.onboarding_appearance_theme_scheduled)
}

@Composable
private fun ContrastLevel.label(): String = when (this) {
    ContrastLevel.DEFAULT -> stringResource(Res.string.onboarding_appearance_contrast_default)
    ContrastLevel.MEDIUM -> stringResource(Res.string.onboarding_appearance_contrast_medium)
    ContrastLevel.HIGH -> stringResource(Res.string.onboarding_appearance_contrast_high)
}

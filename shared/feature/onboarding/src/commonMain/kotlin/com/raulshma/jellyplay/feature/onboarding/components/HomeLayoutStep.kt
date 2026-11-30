package com.raulshma.jellyplay.feature.onboarding.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.LayoutGrid
import com.composables.icons.tabler.outline.Music
import com.composables.icons.tabler.outline.Video
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.feature.onboarding.generated.resources.Res
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_home_mode
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_home_sections
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_mode_music
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_mode_video
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_nav_labels
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_nav_labels_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_home_layout_title
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HomeMode.label(): String = when (this) {
    HomeMode.VIDEO -> stringResource(Res.string.onboarding_home_layout_mode_video)
    HomeMode.MUSIC -> stringResource(Res.string.onboarding_home_layout_mode_music)
}

@Composable
fun HomeLayoutStep(
    homeMode: HomeMode,
    navBarShowLabels: Boolean,
    enabledHomeSectionTypes: Set<HomeSectionType>,
    onHomeModeChange: (HomeMode) -> Unit,
    onNavBarShowLabelsChange: (Boolean) -> Unit,
    onEnabledHomeSectionTypesChange: (Set<HomeSectionType>) -> Unit,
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
            title = stringResource(Res.string.onboarding_home_layout_title),
            subtitle = stringResource(Res.string.onboarding_home_layout_subtitle),
            icon = Tabler.Outline.LayoutGrid,
        ) {
            OnboardingField(label = stringResource(Res.string.onboarding_home_layout_home_mode)) {
                OnboardingChoiceChips(
                    options = HomeMode.entries,
                    selected = homeMode,
                    label = { it.label() },
                    onSelect = onHomeModeChange,
                    icon = {
                        when (it) {
                            HomeMode.VIDEO -> Tabler.Outline.Video
                            HomeMode.MUSIC -> Tabler.Outline.Music
                        }
                    },
                )
            }

            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_home_layout_nav_labels),
                subtitle = stringResource(Res.string.onboarding_home_layout_nav_labels_subtitle),
                checked = navBarShowLabels,
                onCheckedChange = onNavBarShowLabelsChange,
            )

            OnboardingField(label = stringResource(Res.string.onboarding_home_layout_home_sections)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Only CONFIGURABLE types affect the home fetch — the network
                    // constructs no FAVORITES / LIVE_TV / DOWNLOADED / PINNED rows,
                    // so toggling them here was a no-op. Labels come from the
                    // section descriptor (displayName); the previous name-derived
                    // casing produced "Live tv"-style labels that never matched the
                    // settings/home surfaces.
                    HomeSectionType.CONFIGURABLE.forEach { section ->
                        OnboardingToggleRow(
                            title = section.displayName,
                            checked = section in enabledHomeSectionTypes,
                            onCheckedChange = { enabled ->
                                val newSet = if (enabled) enabledHomeSectionTypes + section
                                else enabledHomeSectionTypes - section
                                onEnabledHomeSectionTypesChange(newSet)
                            },
                        )
                    }
                }
            }
        }
    }
}

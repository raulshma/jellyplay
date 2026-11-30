package com.raulshma.jellyplay.feature.onboarding.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.model.OnboardingPreferences
import com.raulshma.jellyplay.core.model.ThemeMode
import com.raulshma.jellyplay.feature.onboarding.OnboardingStep
import com.raulshma.jellyplay.feature.onboarding.generated.resources.Res
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme_dark
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme_light
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme_scheduled
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_appearance_theme_system
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_wifi_only
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_connected
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_edit
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_item_appearance
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_item_downloads
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_item_home
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_item_playback
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_item_seerr
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_item_security
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_item_subtitles
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_not_configured
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_off
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_on
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_pin
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_player
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_seerr
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_subtitle_size
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_theme
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_review_title
import org.jetbrains.compose.resources.stringResource

/**
 * Read-only recap immediately before Completion. Every row's Edit control rides
 * the wizard's one page-turn verb — no second navigation mechanism, no state of
 * its own. The values come straight from the same projection the steps edit.
 */
@Composable
fun ReviewStep(
    preferences: OnboardingPreferences,
    seerrConnected: Boolean,
    onEdit: (OnboardingStep) -> Unit,
    modifier: Modifier = Modifier,
) {
    val onText = stringResource(Res.string.onboarding_review_on)
    val offText = stringResource(Res.string.onboarding_review_off)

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
            title = stringResource(Res.string.onboarding_review_title),
            subtitle = stringResource(Res.string.onboarding_review_subtitle),
            icon = Tabler.Outline.List,
        ) {
            ReviewRow(
                label = stringResource(Res.string.onboarding_review_item_appearance),
                value = "${stringResource(Res.string.onboarding_review_theme)}: ${preferences.themeMode.label()}",
                onEdit = { onEdit(OnboardingStep.APPEARANCE) },
            )
            ReviewRow(
                label = stringResource(Res.string.onboarding_review_item_home),
                value = preferences.homeMode.label(),
                onEdit = { onEdit(OnboardingStep.HOME_LAYOUT) },
            )
            ReviewRow(
                label = stringResource(Res.string.onboarding_review_item_playback),
                value = "${stringResource(Res.string.onboarding_review_player)}: ${preferences.preferredPlayer.displayName}",
                onEdit = { onEdit(OnboardingStep.PLAYBACK) },
            )
            ReviewRow(
                label = stringResource(Res.string.onboarding_review_item_subtitles),
                value = "${stringResource(Res.string.onboarding_review_subtitle_size)}: ${preferences.subtitleStyle.fontSize}",
                onEdit = { onEdit(OnboardingStep.SUBTITLES) },
            )
            ReviewRow(
                label = stringResource(Res.string.onboarding_review_item_downloads),
                value = "${stringResource(Res.string.onboarding_downloads_wifi_only)}: " +
                    if (preferences.wifiOnlyDownloads) onText else offText,
                onEdit = { onEdit(OnboardingStep.DOWNLOADS) },
            )
            ReviewRow(
                label = stringResource(Res.string.onboarding_review_item_security),
                value = "${stringResource(Res.string.onboarding_review_pin)}: " +
                    if (preferences.pinLockEnabled) onText else offText,
                onEdit = { onEdit(OnboardingStep.SECURITY) },
            )
            ReviewRow(
                label = stringResource(Res.string.onboarding_review_item_seerr),
                value = "${stringResource(Res.string.onboarding_review_seerr)}: " +
                    if (seerrConnected) stringResource(Res.string.onboarding_review_connected)
                    else stringResource(Res.string.onboarding_review_not_configured),
                onEdit = { onEdit(OnboardingStep.SEERR) },
            )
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
private fun ReviewRow(
    label: String,
    value: String,
    onEdit: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onEdit) {
            Text(text = stringResource(Res.string.onboarding_review_edit))
        }
    }
}

package com.raulshma.jellyplay.feature.onboarding.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Download
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.feature.onboarding.generated.resources.Res
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_auto_ask
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_auto_instant
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_auto_mode
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_auto_never
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_quality
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_smart
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_smart_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_wifi_only
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_downloads_wifi_only_subtitle
import org.jetbrains.compose.resources.stringResource

// FOLLOW_GLOBAL is a per-series sentinel, never a legal global value
// (DownloadsPreferenceSpecs.AUTO_DOWNLOAD_MODE read rule).
private val AUTO_DOWNLOAD_CHOICES = listOf(
    AutoDownloadMode.NEVER to Res.string.onboarding_downloads_auto_never,
    AutoDownloadMode.INSTANT to Res.string.onboarding_downloads_auto_instant,
    AutoDownloadMode.ASK to Res.string.onboarding_downloads_auto_ask,
)

/**
 * First-run offline setup. Every field here is an existing [DownloadsSlice]
 * key; the wizard only writes through the same store the settings screen uses,
 * so no new preference key or module dependency is introduced.
 */
@Composable
fun DownloadsStep(
    wifiOnlyDownloads: Boolean,
    downloadQuality: DownloadQuality,
    smartDownloadsEnabled: Boolean,
    autoDownloadMode: AutoDownloadMode,
    onWifiOnlyDownloadsChange: (Boolean) -> Unit,
    onDownloadQualityChange: (DownloadQuality) -> Unit,
    onSmartDownloadsChange: (Boolean) -> Unit,
    onAutoDownloadModeChange: (AutoDownloadMode) -> Unit,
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
            title = stringResource(Res.string.onboarding_downloads_title),
            subtitle = stringResource(Res.string.onboarding_downloads_subtitle),
            icon = Tabler.Outline.Download,
        ) {
            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_downloads_wifi_only),
                subtitle = stringResource(Res.string.onboarding_downloads_wifi_only_subtitle),
                checked = wifiOnlyDownloads,
                onCheckedChange = onWifiOnlyDownloadsChange,
            )

            OnboardingField(label = stringResource(Res.string.onboarding_downloads_quality)) {
                OnboardingOptionList(
                    options = DownloadQuality.entries,
                    selected = downloadQuality,
                    label = { it.displayName },
                    onSelect = onDownloadQualityChange,
                )
            }

            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_downloads_smart),
                subtitle = stringResource(Res.string.onboarding_downloads_smart_subtitle),
                checked = smartDownloadsEnabled,
                onCheckedChange = onSmartDownloadsChange,
            )

            OnboardingField(label = stringResource(Res.string.onboarding_downloads_auto_mode)) {
                OnboardingChoiceChips(
                    options = AUTO_DOWNLOAD_CHOICES,
                    selected = AUTO_DOWNLOAD_CHOICES.firstOrNull { it.first == autoDownloadMode },
                    label = { stringResource(it.second) },
                    onSelect = { onAutoDownloadModeChange(it.first) },
                )
            }
        }
    }
}

package com.raulshma.jellyplay.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Mail
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.selectionTileColors
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.feature.home.generated.resources.home_newsletter_subtitle
import com.raulshma.jellyplay.feature.home.generated.resources.home_newsletter_ready
import com.raulshma.jellyplay.feature.home.generated.resources.home_dismiss
import com.raulshma.jellyplay.feature.home.generated.resources.Res

@Composable
fun NewsletterBanner(
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
    val bannerBrush = remember(primaryContainer, tertiaryContainer) {
        Brush.horizontalGradient(
            colors = listOf(primaryContainer, tertiaryContainer)
        )
    }
    val appearance = LocalThemeAppearance.current
    val accentBanner = appearance.chromeExtras.accentBanner
    val compactBanner = appearance.chromeExtras.compactBanner
    val bannerShape = appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smooth20)
    val ink = if (accentBanner) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val panelStroke = appearance.panelHairline()

    // On compact-banner rows the outer vertical padding is symmetric and compact (6dp): with the hero's
    // 16dp bottom inset above and the first section's 8dp top pad + 8dp
    // header top pad below (HomeContentSections), the gaps around the card
    // both total 22dp — the same rhythm at the top and the bottom. Legacy
    // rows keep the shipped 8dp outer pad and 20dp/16dp inner pad instead.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = if (compactBanner) 6.dp else 8.dp)
            // Indicator sits before the clip (unclipped glow), so its shape must match the clip.
            .focusIndicator(bannerShape)
            .clip(bannerShape)
            .then(
                if (accentBanner) {
                    Modifier.background(bannerBrush)
                } else {
                    Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
                },
            )
            .appearanceBorder(panelStroke, bannerShape)
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (compactBanner) 16.dp else 20.dp,
                vertical = if (compactBanner) 12.dp else 16.dp,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compactBanner) 10.dp else 12.dp),
        ) {
            val (tileBg, tileTint) = appearance.selectionTileColors(
                active = true,
                legacyActiveBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                legacyInactiveBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                legacyActiveTint = MaterialTheme.colorScheme.primary,
                legacyInactiveTint = MaterialTheme.colorScheme.primary,
            )
            Box(
                modifier = Modifier
                    .size(if (compactBanner) 36.dp else 40.dp)
                    .clip(appearance.shape(AppearanceShape.SMALL, ShapeCache.smooth12))
                    .background(tileBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Tabler.Outline.Mail,
                    contentDescription = null,
                    tint = tileTint,
                    modifier = Modifier.size(if (compactBanner) 20.dp else 22.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.home_newsletter_ready),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = appearance.typography.screenTitleWeight,
                    ),
                    color = ink,
                )
                Text(
                    text = stringResource(Res.string.home_newsletter_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (accentBanner) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            val dismissShape = appearance.shape(AppearanceShape.EXTRA_SMALL, ShapeCache.smooth8)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .focusIndicator(dismissShape)
                    .clip(dismissShape)
                    .background(
                        if (accentBanner) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    )
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Tabler.Outline.X,
                    contentDescription = stringResource(Res.string.home_dismiss),
                    tint = ink,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

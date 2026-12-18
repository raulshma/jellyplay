package com.raulshma.jellyplay.feature.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronDown
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalIsLightTheme
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.chipBadgeColor
import com.raulshma.jellyplay.core.designsystem.theme.chipContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.chipContentColor
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.ui.components.ExpressiveChipContainer
import com.raulshma.jellyplay.feature.library.generated.resources.Res
import com.raulshma.jellyplay.feature.library.generated.resources.library_filters

/**
 * A chip in the pinned filter row. Shows a [label] and, when the
 * filter has active selections ([selectedCount] > 0), a count badge so the user
 * sees at a glance which filters are applied. A trailing chevron signals it
 * opens a selection sheet. Selected state is implied by a non-zero count or by
 * [highlight] (e.g. for the Sort chip, which is always "set" but reads better
 * highlighted only when it deviates from the default).
 *
 * Shares its visual container (shape morph + press scale + TV focus glow) with
 * the other expressive chips via [ExpressiveChipContainer].
 */
@Composable
fun FilterOptionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedCount: Int = 0,
    highlight: Boolean = false,
) {
    val isActive = selectedCount > 0 || highlight
    val isLight = LocalIsLightTheme.current
    val appearance = LocalThemeAppearance.current
    // Selection fill is the row's chip token (see GlassFilterChip); the
    // count badge follows the same quiet ink on surface-step rows.
    val bgColor = appearance.chipContainerColor(
        selected = isActive,
        legacyUnselected = if (isLight) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.12f),
    )
    val contentColor = appearance.chipContentColor(isActive)
    val badgeColor = appearance.chipBadgeColor(
        selected = isActive,
        legacyInactive = MaterialTheme.colorScheme.primary,
    )

    ExpressiveChipContainer(
        onClick = onClick,
        modifier = modifier,
        containerColor = bgColor,
        forceActive = isActive,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            fontWeight = if (isActive && appearance.chips.emphasizeSelectedWithBold) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
        if (selectedCount > 0) {
            Text(
                text = selectedCount.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(appearance.shape(AppearanceShape.EXTRA_SMALL, CircleShape))
                    .background(badgeColor.copy(alpha = 0.18f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Icon(
            imageVector = Tabler.Outline.ChevronDown,
            contentDescription = stringResource(Res.string.library_filters),
            modifier = Modifier.size(14.dp),
            tint = contentColor,
        )
    }
}

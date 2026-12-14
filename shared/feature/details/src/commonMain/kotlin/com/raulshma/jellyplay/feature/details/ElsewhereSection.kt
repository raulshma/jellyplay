package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronDown
import com.composables.icons.tabler.outline.ChevronUp
import com.composables.icons.tabler.outline.ExternalLink
import com.composables.icons.tabler.outline.World
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.ElsewhereAvailability
import com.raulshma.jellyplay.core.model.ElsewhereConfig
import com.raulshma.jellyplay.core.model.ElsewhereResolver
import com.raulshma.jellyplay.core.model.ElsewhereSeasonGroup
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProvider
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_elsewhere_not_available
import com.raulshma.jellyplay.feature.details.generated.resources.detail_elsewhere_open_justwatch
import com.raulshma.jellyplay.feature.details.generated.resources.detail_elsewhere_search_country
import com.raulshma.jellyplay.feature.details.generated.resources.detail_elsewhere_season_range
import com.raulshma.jellyplay.feature.details.generated.resources.detail_elsewhere_season_single
import com.raulshma.jellyplay.feature.details.generated.resources.detail_elsewhere_title
import org.jetbrains.compose.resources.stringResource

/**
 * Renders cross-region TMDB streaming availability ("Elsewhere" / Where to Watch)
 * on Movie, Series, and Season detail pages:
 *  - interactive country switcher across saved + available regions,
 *  - per-season grouped provider rows when seasons diverge,
 *  - TMDB/JustWatch attribution link + configurable unavailable message.
 */
@Composable
internal fun ElsewhereSection(
    delayIndex: Int,
    elsewhere: ElsewhereAvailability,
    config: ElsewhereConfig,
    bodyContentPad: Dp,
) {
    val uriHandler = LocalUriHandler.current
    var selectedRegion by remember(elsewhere.activeRegion) { mutableStateOf(elsewhere.activeRegion) }
    var countryPickerExpanded by remember { mutableStateOf(false) }
    var countryQuery by remember { mutableStateOf("") }

    val resolved = remember(selectedRegion, elsewhere, config) {
        if (selectedRegion == elsewhere.activeRegion) {
            elsewhere
        } else {
            ElsewhereResolver.resolve(
                regionCode = selectedRegion,
                allRegions = elsewhere.allRegions,
                seasonRegions = elsewhere.seasonRegions,
                config = config,
            )
        }
    }

    val allCountryCodes = remember(elsewhere.allRegions, elsewhere.seasonRegions, config.savedCountries, selectedRegion) {
        val seasonCodes = elsewhere.seasonRegions.values.flatMap { it.keys }
        (config.savedCountries + elsewhere.allRegions.keys + seasonCodes + selectedRegion)
            .map { it.trim().uppercase() }
            .filter { it.length == 2 }
            .distinct()
    }

    val filteredCountryCodes = remember(allCountryCodes, countryQuery) {
        val q = countryQuery.trim()
        if (q.isEmpty()) {
            allCountryCodes.take(24)
        } else {
            allCountryCodes.filter { it.contains(q, ignoreCase = true) }.take(24)
        }
    }

    val regionFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
    val linkFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = bodyContentPad),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(Res.string.detail_elsewhere_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (allCountryCodes.size > 1) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(ShapeCache.smooth16)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                        .then(regionFocusState.focusModifier)
                        .then(Modifier.tvFocusIndicator(regionFocusState, ShapeCache.smooth16))
                        .clickable { countryPickerExpanded = !countryPickerExpanded }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    val flag = getFlagEmoji(selectedRegion)
                    if (flag != null) {
                        Text(text = flag, style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(
                            imageVector = Tabler.Outline.World,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = selectedRegion,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Icon(
                        imageVector = if (countryPickerExpanded) Tabler.Outline.ChevronUp else Tabler.Outline.ChevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            resolved.link?.takeIf { it.isNotBlank() }?.let { link ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(ShapeCache.smooth16)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .then(linkFocusState.focusModifier)
                        .then(Modifier.tvFocusIndicator(linkFocusState, ShapeCache.smooth16))
                        .clickable { runCatching { uriHandler.openUri(link) } }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.detail_elsewhere_open_justwatch),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    )
                    Icon(
                        imageVector = Tabler.Outline.ExternalLink,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }

        AnimatedVisibility(visible = countryPickerExpanded,
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec())
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ShapeCache.smooth12)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = countryQuery,
                    onValueChange = { countryQuery = it },
                    placeholder = { Text(stringResource(Res.string.detail_elsewhere_search_country)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    filteredCountryCodes.forEach { code ->
                        val isSelected = code == selectedRegion
                        val chipFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                        val flag = getFlagEmoji(code)
                        val label = if (flag != null) "$flag $code" else code
                        Box(
                            modifier = Modifier
                                .clip(ShapeCache.smooth16)
                                .background(
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                                    },
                                )
                                .then(chipFocusState.focusModifier)
                                .then(Modifier.tvFocusIndicator(chipFocusState, ShapeCache.smooth16))
                                .clickable {
                                    selectedRegion = code
                                    countryPickerExpanded = false
                                    countryQuery = ""
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }
        }

        when {
            resolved.seasonGroups.size > 1 -> {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    resolved.seasonGroups.forEach { group ->
                        ElsewhereSeasonGroupRow(group = group)
                    }
                }
            }
            resolved.providers.isNotEmpty() -> {
                ElsewhereProviderChipsRow(providers = resolved.providers)
            }
            else -> {
                val message = config.customNotAvailableMessage
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?: stringResource(Res.string.detail_elsewhere_not_available, selectedRegion)
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                )
            }
        }
    }
}

@Composable
private fun ElsewhereSeasonGroupRow(
    group: ElsewhereSeasonGroup,
) {
    val nums = group.seasonNumbers
    val seasonLabel = when {
        nums.isEmpty() -> ""
        nums.size == 1 -> stringResource(Res.string.detail_elsewhere_season_single, nums.first())
        else -> stringResource(Res.string.detail_elsewhere_season_range, nums.first(), nums.last())
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (seasonLabel.isNotEmpty()) {
            Text(
                text = seasonLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        ElsewhereProviderChipsRow(providers = group.providers)
    }
}

@Composable
private fun ElsewhereProviderChipsRow(
    providers: List<SeerrWatchProvider>,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        providers.forEach { provider ->
            ElsewhereProviderBadge(provider = provider)
        }
    }
}

@Composable
private fun ElsewhereProviderBadge(
    provider: SeerrWatchProvider,
) {
    val logoUrl = seerrProviderLogoUrl(provider.logoPath, "")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(ShapeCache.smooth12)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .padding(end = 10.dp, start = if (logoUrl != null) 4.dp else 10.dp, top = 4.dp, bottom = 4.dp),
    ) {
        if (logoUrl != null) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(ShapeCache.smooth8)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
            ) {
                MediaImage(
                    url = logoUrl,
                    contentDescription = provider.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    size = rememberDpDecodeSize(28.dp),
                )
            }
        }
        Text(
            text = provider.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
        )
    }
}

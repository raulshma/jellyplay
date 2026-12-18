package com.raulshma.jellyplay.feature.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.model.AppearanceCustomization
import com.raulshma.jellyplay.core.model.AppearanceScreenPreferences
import com.raulshma.jellyplay.core.model.BorderStylePreference
import com.raulshma.jellyplay.core.model.ChipSelectionPreference
import com.raulshma.jellyplay.core.model.CornerRadiusPreference
import com.raulshma.jellyplay.core.model.ElevationPreference
import com.raulshma.jellyplay.core.model.MonoValuesPreference
import com.raulshma.jellyplay.core.model.MotionStylePreference
import com.raulshma.jellyplay.core.model.PanelStylePreference
import com.raulshma.jellyplay.core.model.PrimaryFillPreference
import com.raulshma.jellyplay.core.model.SpacingScalePreference
import com.raulshma.jellyplay.core.model.TitleWeightPreference
import com.raulshma.jellyplay.core.model.PerformanceLevel
import com.raulshma.jellyplay.core.model.NewsletterSectionType
import com.raulshma.jellyplay.core.ui.components.SettingListItem
import com.raulshma.jellyplay.core.ui.components.SettingToggleItem
import com.raulshma.jellyplay.core.ui.components.SettingsItemList
import com.raulshma.jellyplay.core.ui.model.localizedDisplayName
import com.raulshma.jellyplay.core.ui.reorder.rememberReorderableOrderedList
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_blue_light_filter_summary
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_primary_flat_panel
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_primary_neutral
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_primary_accent
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_title_bold
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_title_medium
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_mono_off
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_mono_on
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_motion_standard
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_motion_instant
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_motion_expressive
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_chip_surface
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_chip_accent
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_elevation_raised
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_elevation_soft
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_elevation_flat
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_spacing_roomy
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_spacing_default
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_spacing_compact
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_panel_legacy
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_panel_flat
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_border_strong
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_border_hairline
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_border_soft
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_border_none
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_corner_roomy
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_corner_standard
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_corner_balanced
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_corner_tight
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_corner_square
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_variant_default
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_customization_summary_default
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_customization_summary_count
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_customization
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_comfort_eye_care
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_day_friday
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_day_monday
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_day_saturday
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_day_sunday
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_day_thursday
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_day_tuesday
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_day_wednesday
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_disabled
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_newsletter_config
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_newsletter_sections_enabled
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_off
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_performance
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_perf_customize
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_perf_customize_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_reduced_motion
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_standard_experience

/**
 * The appearance domain's shared group bodies (ADR-0017's split): the
 * Performance (Reduce Motion + the master-level quick picker / hub deep-link)
 * and Eye care groups — hosted on the Theme & display leaf — and the
 * Newsletter group, hosted on the HUB (the glossary's declared hub
 * exception). The theme group body lives beside its leaf
 * ([ThemeSettingsScreen]); the library-views and detail-screen bodies beside
 * theirs ([LibraryDisplaySettingsScreen]/[DetailDisplaySettingsScreen]).
 */

@Composable
private fun appearancePerformanceSummary(preferences: AppearanceScreenPreferences): String {
    // The master level's face (Standard falls through to the level-less
    // "standard experience" default); reduced motion stays its own term.
    val level = preferences.performanceLevel
        .takeIf { it != PerformanceLevel.STANDARD }
        ?.localizedDisplayName()
    val reducedMotion = if (preferences.reduceMotionEnabled) stringResource(Res.string.settings_reduced_motion) else null
    return listOfNotNull(level, reducedMotion)
        .joinToString(", ")
        .ifEmpty { stringResource(Res.string.settings_standard_experience) }
}

@Composable
private fun appearanceEyeCareSummary(preferences: AppearanceScreenPreferences): String =
    if (preferences.blueLightFilterEnabled) {
        stringResource(Res.string.settings_blue_light_filter_summary, (preferences.blueLightFilterStrength * 100).toInt())
    } else {
        stringResource(Res.string.settings_off)
    }

@Composable
private fun appearanceNewsletterSummary(preferences: AppearanceScreenPreferences): String {
    val enabled = preferences.enabledNewsletterSections
    return if (preferences.newsletterEnabled) {
        stringResource(Res.string.settings_newsletter_sections_enabled, enabled.size, NewsletterSectionType.entries.size)
    } else {
        stringResource(Res.string.settings_disabled)
    }
}

// Legacy java.util.Calendar day-of-week numbers (the persisted
// `newsletterDayOfWeek` vocabulary): SUNDAY=1, MONDAY=2 … SATURDAY=7.
private const val CALENDAR_SUNDAY = 1
private const val CALENDAR_MONDAY = 2
private const val CALENDAR_TUESDAY = 3
private const val CALENDAR_WEDNESDAY = 4
private const val CALENDAR_THURSDAY = 5
private const val CALENDAR_FRIDAY = 6
private const val CALENDAR_SATURDAY = 7

/**
 * The advanced-gated `appearance.performance` group: the master level quick
 * picker + the hub Customize deep-link (both screen-local — the catalog row
 * for the master dial is the Performance hub's) beside the declared Reduce
 * Motion toggle. Hosted on the Theme & display leaf (ADR-0017 — the motion
 * concern's home, kept advanced).
 */
@Composable
internal fun AppearancePerformanceGroup(
    preferences: AppearanceScreenPreferences,
    highlightSettingId: String?,
    viewModel: AppearanceSettingsViewModel,
    onOpenPerformanceHub: () -> Unit,
    activePicker: MutableState<PickerState<*>?>,
) {
    val performanceLevel by viewModel.performanceLevel.collectAsStateWithLifecycle()
    SettingsGroup(
        icon = Tabler.Outline.Bolt,
        title = stringResource(Res.string.settings_performance),
        summary = { appearancePerformanceSummary(preferences) },
        modifier = Modifier.padding(vertical = 8.dp),
        initiallyExpanded = highlightSettingId in SettingsScreenGroups.appearancePerformance.itemIdSet,
    ) {
        // The declared Reduce Motion row plus the TWO screen-local rows (the
        // level quick picker and the Customize deep-link) — the explicit +2.
        val perfTotal =
            rowTotalFor(SettingsScreenGroups.appearancePerformance, RowAdmissionFlags(showAdvanced = true)) + 2
        // The master level quick picker — the repurposed old performance-mode
        // toggle's face. The full dial (per-level descriptions + the granular
        // overrides) lives in the Performance hub; this picker writes the
        // SAME setPerformanceLevel command, so the two faces can never
        // disagree. The search id "performance_mode" stays stable (the hub's
        // level group owns the catalog row).
        val levelTitle = rowTitle(PerformanceRows.PerformanceLevel)
        // The picker's faces resolve outside its plain (non-composable) lambda.
        val levelLabels = PerformanceLevel.entries.associateWith { performanceLevelLabel(it) }
        SettingListItem(
            icon = rowIcon(PerformanceRows.PerformanceLevel),
            title = levelTitle,
            subtitle = performanceLevelLabel(performanceLevel),
            trailingText = performanceLevelLabel(performanceLevel),
            highlighted = highlightSettingId == PerformanceRows.PerformanceLevel.id,
            index = 0, count = perfTotal,
            onClick = {
                activePicker.value = PickerState.List(
                    title = levelTitle,
                    items = PerformanceLevel.entries,
                    label = { levelLabels.getValue(it) },
                    isSelected = { it == performanceLevel },
                    onSelect = { viewModel.edit { scope -> scope.appearance.setPerformanceLevel(it) } },
                )
            },
        )
        // The Customize deep-link: every granular performance row lives in
        // the hub — this screen surfaces only the quick dial.
        SettingListItem(
            icon = Tabler.Outline.Settings,
            title = stringResource(Res.string.settings_perf_customize),
            subtitle = stringResource(Res.string.settings_perf_customize_subtitle),
            trailingText = "",
            highlighted = false,
            index = 1, count = perfTotal,
            onClick = onOpenPerformanceHub,
        )
        SettingToggleItem(
            icon = rowIcon(AppearanceRows.ReduceMotion),
            title = rowTitle(AppearanceRows.ReduceMotion),
            subtitle = rowSubtitle(AppearanceRows.ReduceMotion),
            checked = preferences.reduceMotionEnabled,
            highlighted = highlightSettingId == AppearanceRows.ReduceMotion.id,
            index = 2, count = perfTotal,
            onCheckedChange = { viewModel.edit { scope -> scope.appearance.setReduceMotionEnabled(it) } },
        )
    }
}

/** The advanced-gated `appearance.eyeCare` group. */
@Composable
internal fun AppearanceEyeCareGroup(
    preferences: AppearanceScreenPreferences,
    highlightSettingId: String?,
    viewModel: AppearanceSettingsViewModel,
    onShowStrengthSheet: () -> Unit,
) {
    SettingsGroup(
        icon = Tabler.Outline.Eye,
        title = stringResource(Res.string.settings_comfort_eye_care),
        summary = { appearanceEyeCareSummary(preferences) },
        modifier = Modifier.padding(vertical = 8.dp),
        initiallyExpanded = highlightSettingId in SettingsScreenGroups.appearanceEyeCare.itemIdSet,
    ) {
        // Derived by rowTotalFor from the eye-care declaration (both rows
        // ride the advanced toggle — the structural gate around this group).
        val eyeCareTotal = rowTotalFor(SettingsScreenGroups.appearanceEyeCare, RowAdmissionFlags(showAdvanced = true))
        SettingToggleItem(
            icon = Tabler.Outline.Moon,
            title = rowTitle(AppearanceRows.BlueLightFilter),
            subtitle = rowSubtitle(AppearanceRows.BlueLightFilter),
            checked = preferences.blueLightFilterEnabled,
            highlighted = highlightSettingId == AppearanceRows.BlueLightFilter.id,
            index = 0, count = eyeCareTotal,
            onCheckedChange = { viewModel.edit { scope -> scope.appearance.setBlueLightFilterEnabled(it) } },
        )
        SettingListItem(
            icon = Tabler.Outline.Adjustments,
            title = rowTitle(AppearanceRows.BlueLightStrength),
            subtitle = rowSubtitle(AppearanceRows.BlueLightStrength),
            trailingText = "${(preferences.blueLightFilterStrength * 100).toInt()}%",
            highlighted = highlightSettingId == AppearanceRows.BlueLightStrength.id,
            index = 1, count = eyeCareTotal,
            onClick = onShowStrengthSheet,
        )
    }
}

/** The advanced-gated `appearance.newsletter` group (enable + delivery day + the reorderable per-section rows). */
@Composable
internal fun AppearanceNewsletterGroup(
    preferences: AppearanceScreenPreferences,
    highlightSettingId: String?,
    viewModel: AppearanceSettingsViewModel,
) {
    SettingsGroup(
        icon = Tabler.Outline.Mail,
        title = stringResource(Res.string.settings_newsletter_config),
        summary = { appearanceNewsletterSummary(preferences) },
        modifier = Modifier.padding(vertical = 8.dp),
        initiallyExpanded = highlightSettingId in SettingsScreenGroups.appearanceNewsletter.itemIdSet,
    ) {
        val newsletterSections = rememberReorderableOrderedList(
            storedOrder = preferences.newsletterSectionOrder,
            onPersist = { order -> viewModel.edit { it.notification.setNewsletterSectionOrder(order) } },
        )

        // The two static declared rows (enable + delivery day) plus
        // the runtime-reorderable section rows: the declared
        // newsletter_sections row renders AS those rows, so its admitted
        // slot is replaced by newsletterSections.items.size — but only
        // while the newsletter is enabled (the emission gate below); the
        // disabled total is the two static rows.
        SettingsItemList(
            total = rowTotalFor(SettingsScreenGroups.appearanceNewsletter, RowAdmissionFlags(showAdvanced = true)) -
                1 + if (preferences.newsletterEnabled) newsletterSections.items.size else 0,
        ) {

        SettingToggleItem(
            icon = Tabler.Outline.Mail,
            title = rowTitle(AppearanceRows.NewsletterEnabled),
            subtitle = rowSubtitle(AppearanceRows.NewsletterEnabled),
            checked = preferences.newsletterEnabled,
                        highlighted = highlightSettingId == AppearanceRows.NewsletterEnabled.id,
                        onCheckedChange = { viewModel.edit { scope -> scope.notification.setNewsletterEnabled(it) } }
        )

        // The persisted newsletterDayOfWeek values use java.util.Calendar day
        // numbers (SUNDAY=1 … SATURDAY=7); the literals preserve that wire
        // format.
        val daysOfWeek = listOf(
            CALENDAR_MONDAY to stringResource(Res.string.settings_day_monday),
            CALENDAR_TUESDAY to stringResource(Res.string.settings_day_tuesday),
            CALENDAR_WEDNESDAY to stringResource(Res.string.settings_day_wednesday),
            CALENDAR_THURSDAY to stringResource(Res.string.settings_day_thursday),
            CALENDAR_FRIDAY to stringResource(Res.string.settings_day_friday),
            CALENDAR_SATURDAY to stringResource(Res.string.settings_day_saturday),
            CALENDAR_SUNDAY to stringResource(Res.string.settings_day_sunday),
        )
        val dayLabel = daysOfWeek.find { it.first == preferences.newsletterDayOfWeek }?.second ?: stringResource(Res.string.settings_day_saturday)

        SettingListItem(
            icon = Tabler.Outline.Calendar,
            title = rowTitle(AppearanceRows.NewsletterDeliveryDay),
            subtitle = rowSubtitle(AppearanceRows.NewsletterDeliveryDay),
            trailingText = dayLabel,
            highlighted = highlightSettingId == AppearanceRows.NewsletterDeliveryDay.id,
            onClick = {
                val currentIdx = daysOfWeek.indexOfFirst { it.first == preferences.newsletterDayOfWeek }
                val nextIdx = (currentIdx + 1) % daysOfWeek.size
                viewModel.edit { it.notification.setNewsletterDayOfWeek(daysOfWeek[nextIdx].first) }
            }
        )

        if (preferences.newsletterEnabled) {
            newsletterSections.items.forEachIndexed { index, sectionType ->
                val enabled = sectionType in preferences.enabledNewsletterSections

                // No explicit index/count: the row consumes its
                // SettingsItemList slot after the two static rows.
                // key(sectionType): row identity follows the item (see the
                // home-rows list for why the gesture needs it).
                key(sectionType) {
                    SettingReorderableToggleItem(
                        icon = newsletterSectionIcon(sectionType),
                        title = stringResource(sectionType.labelRes),
                        subtitle = stringResource(sectionType.descriptionRes),
                        checked = enabled,
                        isDragging = newsletterSections.draggingItem == sectionType,
                        anyDragActive = newsletterSections.draggingItem != null,
                        dragTranslationY = { newsletterSections.dragTranslation.value },
                        dragLiftProgress = { newsletterSections.dragLift.value },
                        modifier = Modifier.onSizeChanged { newsletterSections.recordHeight(sectionType, it.height) },
                        onCheckedChange = { checked ->
                            val current = preferences.enabledNewsletterSections.toMutableSet()
                            if (checked) current.add(sectionType) else current.remove(sectionType)
                            viewModel.edit { it.notification.setEnabledNewsletterSections(current) }
                        },
                        onDrag = { delta -> newsletterSections.onDrag(sectionType, delta) },
                        onDragStart = { newsletterSections.onDragStart(sectionType) },
                        onDragEnd = newsletterSections::onDragEnd,
                    )
                }
            }
        }
        }
    }
}

/** One customization picker row: current label trailing, full enum list in the shared picker sheet. */
@Composable
private fun <T> CustomizationPickerRow(
    row: SettingsRow,
    index: Int,
    count: Int,
    highlighted: Boolean,
    entries: List<T>,
    current: T,
    labels: Map<T, String>,
    activePicker: MutableState<PickerState<*>?>,
    onSelect: (T) -> Unit,
) {
    val title = rowTitle(row)
    SettingListItem(
        icon = rowIcon(row),
        title = title,
        subtitle = rowSubtitle(row),
        trailingText = labels.getValue(current),
        highlighted = highlighted,
        index = index,
        count = count,
        onClick = {
            activePicker.value = PickerState.List(
                title = title,
                items = entries,
                label = { labels.getValue(it) },
                isSelected = { it == current },
                onSelect = onSelect,
            )
        },
    )
}

/**
 * The advanced-gated "Advanced customization" group (ADR-0024 amendment):
 * the ten bundle-level characteristics restyled over the active variant
 * row. Every picker writes the whole bundle atomically (copy-and-write);
 * "Variant default" returns that characteristic to the shipped row.
 */
@Composable
internal fun AppearanceCustomizationGroupBody(
    preferences: AppearanceScreenPreferences,
    highlightSettingId: String?,
    viewModel: AppearanceSettingsViewModel,
    activePicker: MutableState<PickerState<*>?>,
) {
    val customization = preferences.appearanceCustomization
    val variantDefaultLabel = stringResource(Res.string.settings_appearance_custom_variant_default)
    SettingsGroup(
        icon = Tabler.Outline.Adjustments,
        title = stringResource(Res.string.settings_appearance_customization),
        summary = {
            val count = customization.customizedFieldCount
            if (count == 0) {
                stringResource(Res.string.settings_appearance_customization_summary_default)
            } else {
                stringResource(Res.string.settings_appearance_customization_summary_count, count)
            }
        },
        modifier = Modifier.padding(vertical = 8.dp),
        initiallyExpanded = highlightSettingId in SettingsScreenGroups.appearanceCustomization.itemIdSet,
    ) {
        val total = rowTotalFor(
            SettingsScreenGroups.appearanceCustomization,
            RowAdmissionFlags(showAdvanced = true),
        )
        fun write(transform: AppearanceCustomization.() -> AppearanceCustomization) {
            viewModel.setAppearanceCustomization(transform(customization))
        }

        CustomizationPickerRow(
            row = AppearanceRows.AppearanceCornerRadius,
            index = 0, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearanceCornerRadius.id,
            entries = CornerRadiusPreference.entries,
            current = customization.cornerRadius,
            labels = mapOf(
                CornerRadiusPreference.VARIANT_DEFAULT to variantDefaultLabel,
                CornerRadiusPreference.SQUARE to stringResource(Res.string.settings_appearance_custom_corner_square),
                CornerRadiusPreference.TIGHT to stringResource(Res.string.settings_appearance_custom_corner_tight),
                CornerRadiusPreference.BALANCED to stringResource(Res.string.settings_appearance_custom_corner_balanced),
                CornerRadiusPreference.STANDARD to stringResource(Res.string.settings_appearance_custom_corner_standard),
                CornerRadiusPreference.ROOMY to stringResource(Res.string.settings_appearance_custom_corner_roomy),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(cornerRadius = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearanceBorderStyle,
            index = 1, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearanceBorderStyle.id,
            entries = BorderStylePreference.entries,
            current = customization.borderStyle,
            labels = mapOf(
                BorderStylePreference.VARIANT_DEFAULT to variantDefaultLabel,
                BorderStylePreference.NONE to stringResource(Res.string.settings_appearance_custom_border_none),
                BorderStylePreference.SOFT to stringResource(Res.string.settings_appearance_custom_border_soft),
                BorderStylePreference.HAIRLINE to stringResource(Res.string.settings_appearance_custom_border_hairline),
                BorderStylePreference.STRONG to stringResource(Res.string.settings_appearance_custom_border_strong),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(borderStyle = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearancePanelStyle,
            index = 2, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearancePanelStyle.id,
            entries = PanelStylePreference.entries,
            current = customization.panelStyle,
            labels = mapOf(
                PanelStylePreference.VARIANT_DEFAULT to variantDefaultLabel,
                PanelStylePreference.FLAT to stringResource(Res.string.settings_appearance_custom_panel_flat),
                PanelStylePreference.LEGACY_CHROME to stringResource(Res.string.settings_appearance_custom_panel_legacy),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(panelStyle = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearanceSpacingScale,
            index = 3, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearanceSpacingScale.id,
            entries = SpacingScalePreference.entries,
            current = customization.spacingScale,
            labels = mapOf(
                SpacingScalePreference.VARIANT_DEFAULT to variantDefaultLabel,
                SpacingScalePreference.COMPACT to stringResource(Res.string.settings_appearance_custom_spacing_compact),
                SpacingScalePreference.DEFAULT to stringResource(Res.string.settings_appearance_custom_spacing_default),
                SpacingScalePreference.ROOMY to stringResource(Res.string.settings_appearance_custom_spacing_roomy),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(spacingScale = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearanceElevation,
            index = 4, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearanceElevation.id,
            entries = ElevationPreference.entries,
            current = customization.elevation,
            labels = mapOf(
                ElevationPreference.VARIANT_DEFAULT to variantDefaultLabel,
                ElevationPreference.FLAT to stringResource(Res.string.settings_appearance_custom_elevation_flat),
                ElevationPreference.SOFT to stringResource(Res.string.settings_appearance_custom_elevation_soft),
                ElevationPreference.RAISED to stringResource(Res.string.settings_appearance_custom_elevation_raised),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(elevation = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearanceChipSelection,
            index = 5, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearanceChipSelection.id,
            entries = ChipSelectionPreference.entries,
            current = customization.chipSelection,
            labels = mapOf(
                ChipSelectionPreference.VARIANT_DEFAULT to variantDefaultLabel,
                ChipSelectionPreference.ACCENT to stringResource(Res.string.settings_appearance_custom_chip_accent),
                ChipSelectionPreference.SURFACE_STEP to stringResource(Res.string.settings_appearance_custom_chip_surface),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(chipSelection = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearanceMotionStyle,
            index = 6, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearanceMotionStyle.id,
            entries = MotionStylePreference.entries,
            current = customization.motionStyle,
            labels = mapOf(
                MotionStylePreference.VARIANT_DEFAULT to variantDefaultLabel,
                MotionStylePreference.INSTANT to stringResource(Res.string.settings_appearance_custom_motion_instant),
                MotionStylePreference.STANDARD to stringResource(Res.string.settings_appearance_custom_motion_standard),
                MotionStylePreference.EXPRESSIVE to stringResource(Res.string.settings_appearance_custom_motion_expressive),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(motionStyle = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearanceMonoValues,
            index = 7, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearanceMonoValues.id,
            entries = MonoValuesPreference.entries,
            current = customization.monoValues,
            labels = mapOf(
                MonoValuesPreference.VARIANT_DEFAULT to variantDefaultLabel,
                MonoValuesPreference.ON to stringResource(Res.string.settings_appearance_custom_mono_on),
                MonoValuesPreference.OFF to stringResource(Res.string.settings_appearance_custom_mono_off),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(monoValues = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearanceTitleWeight,
            index = 8, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearanceTitleWeight.id,
            entries = TitleWeightPreference.entries,
            current = customization.titleWeight,
            labels = mapOf(
                TitleWeightPreference.VARIANT_DEFAULT to variantDefaultLabel,
                TitleWeightPreference.MEDIUM to stringResource(Res.string.settings_appearance_custom_title_medium),
                TitleWeightPreference.BOLD to stringResource(Res.string.settings_appearance_custom_title_bold),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(titleWeight = it) } },
        )
        CustomizationPickerRow(
            row = AppearanceRows.AppearancePrimaryFill,
            index = 9, count = total,
            highlighted = highlightSettingId == AppearanceRows.AppearancePrimaryFill.id,
            entries = PrimaryFillPreference.entries,
            current = customization.primaryFill,
            labels = mapOf(
                PrimaryFillPreference.VARIANT_DEFAULT to variantDefaultLabel,
                PrimaryFillPreference.ACCENT to stringResource(Res.string.settings_appearance_custom_primary_accent),
                PrimaryFillPreference.NEUTRAL to stringResource(Res.string.settings_appearance_custom_primary_neutral),
                PrimaryFillPreference.FLAT_PANEL to stringResource(Res.string.settings_appearance_custom_primary_flat_panel),
            ),
            activePicker = activePicker,
            onSelect = { write { copy(primaryFill = it) } },
        )
    }
}

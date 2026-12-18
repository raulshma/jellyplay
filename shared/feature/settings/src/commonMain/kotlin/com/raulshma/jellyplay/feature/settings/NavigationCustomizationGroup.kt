package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.ui.components.SettingListItem
import com.raulshma.jellyplay.core.ui.components.SettingToggleItem
import com.raulshma.jellyplay.core.ui.components.SettingsItemList

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowBarToDown
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Compass
import com.composables.icons.tabler.outline.Menu2
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.Wand
import com.raulshma.jellyplay.core.model.AppearanceScreenPreferences
import com.raulshma.jellyplay.core.model.BackdropDimLevel
import com.raulshma.jellyplay.core.model.HapticsIntensity
import com.raulshma.jellyplay.core.model.ImageQualityPreset
import com.raulshma.jellyplay.core.model.ListDensity
import com.raulshma.jellyplay.core.model.NavigationCustomizationPreferences
import com.raulshma.jellyplay.core.model.OverscrollStyle
import com.raulshma.jellyplay.core.model.PressEffectStyle
import com.raulshma.jellyplay.core.ui.navigation.NAV_DESTINATION_BY_ROUTE
import com.raulshma.jellyplay.core.ui.navigation.NAV_DESTINATIONS
import com.raulshma.jellyplay.core.ui.navigation.NavPrimarySurface
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.reorder.rememberReorderableOrderedList
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_auto_hide
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_start_tab_default
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_bar_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_customize_shortcuts
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_customize_shortcuts_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_hide_on_scroll
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_hide_on_scroll_off
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_hide_on_scroll_on
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_browse
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_browse_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_home
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_home_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_library
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_library_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_live_tv
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_live_tv_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_search
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_search_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_shortcuts
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_item_shortcuts_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_items_summary_with_scroll
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_pinned

import com.raulshma.jellyplay.core.ui.tv.LocalTvMode

/**
 * Describes a single floating-navigation-bar item for the customization UI.
 *
 * Keys are the stable [Route.navKey] strings that
 * [com.raulshma.jellyplay.core.model.UserPreferences.hiddenNavItems]
 * and [com.raulshma.jellyplay.core.model.UserPreferences.navItemOrder] operate
 * on — the same strings every nav shell compares against via
 * [com.raulshma.jellyplay.core.ui.navigation.applyNavCustomization].
 */
private data class NavItemDescriptor(
    val route: Route,
    val key: String,
    val labelRes: StringResource,
    val icon: ImageVector,
    val subtitleRes: StringResource,
)

// The customizable floating-bar rows, DERIVED from core:ui's NAV_DESTINATIONS
// registry: the customizable-route subset (the video/music top-level union —
// Home, Library, Search, LiveTv, MusicBrowse — plus Shortcuts, i.e. exactly
// the routes the floating bar renders) in registry row order, each row's
// persisted key and icon read from its registry entry.
// The genuinely local facts are the faces the registry does not carry:
// localized label/subtitle resources per route (the "Browse" wording the
// customization row shares with TOP_LEVEL_LABEL_OVERRIDES' music-bar
// divergence). The label/subtitle maps' keys ARE the customizable-route
// enumeration; a route registered in core:ui but absent here simply gets no
// customization row.
private val NAV_ITEM_LABEL_RES: Map<Route, StringResource> = mapOf(
    Route.Home to Res.string.settings_nav_item_home,
    Route.Library to Res.string.settings_nav_item_library,
    Route.Search to Res.string.settings_nav_item_search,
    Route.LiveTv to Res.string.settings_nav_item_live_tv,
    Route.MusicBrowse to Res.string.settings_nav_item_browse,
    Route.Shortcuts to Res.string.settings_nav_item_shortcuts,
)

private val NAV_ITEM_SUBTITLE_RES: Map<Route, StringResource> = mapOf(
    Route.Home to Res.string.settings_nav_item_home_subtitle,
    Route.Library to Res.string.settings_nav_item_library_subtitle,
    Route.Search to Res.string.settings_nav_item_search_subtitle,
    Route.LiveTv to Res.string.settings_nav_item_live_tv_subtitle,
    Route.MusicBrowse to Res.string.settings_nav_item_browse_subtitle,
    Route.Shortcuts to Res.string.settings_nav_item_shortcuts_subtitle,
)

private val NAV_ITEMS: List<NavItemDescriptor> = NAV_DESTINATIONS
    .filter { it.route in NAV_ITEM_LABEL_RES }
    .map { row ->
        NavItemDescriptor(
            route = row.route,
            // row.key is the same string Route.navKey resolves to
            // (NAV_KEYS_BY_ROUTE derives from these rows) — the persisted
            // vocabulary is unchanged.
            key = row.key,
            labelRes = NAV_ITEM_LABEL_RES.getValue(row.route),
            icon = row.icon,
            subtitleRes = NAV_ITEM_SUBTITLE_RES.getValue(row.route),
        )
    }

/**
 * A settings group that lets the user customize the floating navigation bar:
 * toggle individual items on/off and reorder them by drag, plus toggle the
 * hide-on-scroll behavior.
 *
 * Backed by [com.raulshma.jellyplay.core.model.UserPreferences.hiddenNavItems] /
 * [com.raulshma.jellyplay.core.model.UserPreferences.navItemOrder] /
 * hideBottomNavOnScroll, which every nav shell applies through
 * [com.raulshma.jellyplay.core.ui.navigation.applyNavCustomization] — Android
 * floating bar and desktop rail alike.
 */
@Composable
fun NavigationCustomizationGroup(
    preferences: NavigationCustomizationPreferences,
    viewModel: AppearanceSettingsViewModel,
    modifier: Modifier = Modifier,
    onCustomizeShortcuts: () -> Unit = {},
    /** The master haptics switch's direct link: lands on the Library views leaf with the row highlighted. */
    onOpenHapticsSwitch: () -> Unit = {},
    /** The appearance-screen slice — the global interface rows read it (24h clock, press animation, pull-to-refresh). */
    screen: AppearanceScreenPreferences,
    /** The scaffold's picker host state — the start-tab list picker rides it. */
    activePicker: MutableState<PickerState<*>?>,
    /** The leaf's deep-link id: the matching declared row highlights (null = none). */
    highlightSettingId: String? = null,
) {
    val isTv = LocalTvMode.current
    // The row set per form factor derives from the registry's placement
    // descriptor (NavDestination.primarySurfaces): the TV form factor
    // customizes the TV drawer's primary set (NavPrimarySurface.TvDrawer —
    // which adds Shortcuts, the drawer has no overflow), every other form
    // factor customizes the phone bar's (PhoneBar — Shortcuts lives in the ⋮
    // overflow there; the desktop rail, like the phone bar, exposes only the
    // bar vocabulary to this UI). Same stored hidden/order preferences either
    // way; in registry row order both forks.
    val navItems = remember(isTv) {
        val surface = if (isTv) NavPrimarySurface.TvDrawer else NavPrimarySurface.PhoneBar
        NAV_ITEMS.filter { surface in NAV_DESTINATION_BY_ROUTE.getValue(it.route).primarySurfaces }
    }

    SettingsGroup(
        icon = Tabler.Outline.Menu2,
        title = rowTitle(AppearanceRows.NavBarCustomization),
        summary = {
            val visible = navItems.count { it.key !in preferences.hiddenNavItems }
            val scroll = stringResource(
                if (preferences.hideBottomNavOnScroll) Res.string.settings_nav_auto_hide else Res.string.settings_nav_pinned,
            )
            stringResource(Res.string.settings_nav_items_summary_with_scroll, visible, navItems.size, scroll)
        },
        initiallyExpanded = true,
        modifier = modifier,
    ) {
        // hide-on-scroll toggle + the 12 global interface & interaction rows
        // (incl. the master-haptics-switch link row, which owns no knob of
        // its own) + the reorderable nav rows + the customize-shortcuts link
        // row — every emitted row, counted once.
        SettingsItemList(total = navItems.size + 1 + 12 + 1) {
        SettingToggleItem(
            icon = Tabler.Outline.ArrowBarToDown,
            title = rowTitle(AppearanceRows.NavHideOnScroll),
            subtitle = stringResource(
                if (preferences.hideBottomNavOnScroll) Res.string.settings_nav_hide_on_scroll_on else Res.string.settings_nav_hide_on_scroll_off,
            ),
            checked = preferences.hideBottomNavOnScroll,
            highlighted = highlightSettingId == AppearanceRows.NavHideOnScroll.id,
            onCheckedChange = { viewModel.edit { scope -> scope.navigation.setHideBottomNavOnScroll(it) } },
        )

        // ── Global interface & interaction rows ──
        val startTabTitle = rowTitle(AppearanceRows.StartTab)
        val defaultTabLabel = stringResource(Res.string.settings_start_tab_default)
        val startTabLabels = navItems.associateWith { stringResource(it.labelRes) }
        SettingListItem(
            icon = rowIcon(AppearanceRows.StartTab),
            title = startTabTitle,
            subtitle = rowSubtitle(AppearanceRows.StartTab),
            trailingText = preferences.startTab.ifBlank { defaultTabLabel },
            highlighted = highlightSettingId == AppearanceRows.StartTab.id,
            onClick = {
                activePicker.value = PickerState.List(
                    title = startTabTitle,
                    items = navItems,
                    label = { startTabLabels.getValue(it) },
                    isSelected = { it.key == preferences.startTab },
                    onSelect = { viewModel.edit { scope -> scope.navigation.setStartTab(it.key) } },
                )
            },
        )

        SettingToggleItem(
            icon = rowIcon(AppearanceRows.TimeUse24h),
            title = rowTitle(AppearanceRows.TimeUse24h),
            subtitle = rowSubtitle(AppearanceRows.TimeUse24h),
            checked = screen.timeUse24h,
            highlighted = highlightSettingId == AppearanceRows.TimeUse24h.id,
            onCheckedChange = { viewModel.edit { scope -> scope.appearance.setTimeUse24h(it) } },
        )

        SettingToggleItem(
            icon = rowIcon(AppearanceRows.CardPressAnimations),
            title = rowTitle(AppearanceRows.CardPressAnimations),
            subtitle = rowSubtitle(AppearanceRows.CardPressAnimations),
            checked = screen.cardPressAnimations,
            highlighted = highlightSettingId == AppearanceRows.CardPressAnimations.id,
            onCheckedChange = { viewModel.edit { scope -> scope.appearance.setCardPressAnimations(it) } },
        )

        SettingToggleItem(
            icon = rowIcon(AppearanceRows.PullToRefresh),
            title = rowTitle(AppearanceRows.PullToRefresh),
            subtitle = rowSubtitle(AppearanceRows.PullToRefresh),
            checked = screen.pullToRefreshEnabled,
            highlighted = highlightSettingId == AppearanceRows.PullToRefresh.id,
            onCheckedChange = { viewModel.edit { scope -> scope.appearance.setPullToRefreshEnabled(it) } },
        )

        // ── Global chrome rows (appearance-store enums + the flat-cards toggle) ──
        val backdropDimTitle = rowTitle(AppearanceRows.BackdropDim)
        SettingListItem(
            icon = rowIcon(AppearanceRows.BackdropDim),
            title = backdropDimTitle,
            subtitle = rowSubtitle(AppearanceRows.BackdropDim),
            trailingText = screen.appBackdropDim.displayName,
            highlighted = highlightSettingId == AppearanceRows.BackdropDim.id,
            onClick = {
                activePicker.value = PickerState.List(
                    title = backdropDimTitle,
                    items = BackdropDimLevel.entries.toList(),
                    label = { it.displayName },
                    isSelected = { it == screen.appBackdropDim },
                    onSelect = { viewModel.edit { scope -> scope.appearance.setAppBackdropDim(it) } },
                )
            },
        )

        val hapticsIntensityTitle = rowTitle(AppearanceRows.HapticsIntensity)
        SettingListItem(
            icon = rowIcon(AppearanceRows.HapticsIntensity),
            title = hapticsIntensityTitle,
            subtitle = rowSubtitle(AppearanceRows.HapticsIntensity),
            trailingText = screen.hapticsIntensity.displayName,
            highlighted = highlightSettingId == AppearanceRows.HapticsIntensity.id,
            onClick = {
                activePicker.value = PickerState.List(
                    title = hapticsIntensityTitle,
                    items = HapticsIntensity.entries.toList(),
                    label = { it.displayName },
                    isSelected = { it == screen.hapticsIntensity },
                    onSelect = { viewModel.edit { scope -> scope.appearance.setHapticsIntensity(it) } },
                )
            },
        )

        // The master haptics ON/OFF switch lives on the Library views leaf
        // (its single catalog home — the intensity picker beside it here is
        // level-only). This direct link lands there with the row highlighted
        // (the "Customize shortcuts" row's screen-local action-row shape —
        // no duplicate setting, the existing toggle is reused).
        SettingListItem(
            icon = rowIcon(AppearanceRows.HapticsEnabled),
            title = rowTitle(AppearanceRows.HapticsEnabled),
            subtitle = rowSubtitle(AppearanceRows.HapticsEnabled),
            trailingText = "",
            highlighted = false,
            onClick = onOpenHapticsSwitch,
        )

        val imageQualityTitle = rowTitle(AppearanceRows.ImageQuality)
        SettingListItem(
            icon = rowIcon(AppearanceRows.ImageQuality),
            title = imageQualityTitle,
            subtitle = rowSubtitle(AppearanceRows.ImageQuality),
            trailingText = screen.imageQualityPreset.displayName,
            highlighted = highlightSettingId == AppearanceRows.ImageQuality.id,
            onClick = {
                activePicker.value = PickerState.List(
                    title = imageQualityTitle,
                    items = ImageQualityPreset.entries.toList(),
                    label = { it.displayName },
                    isSelected = { it == screen.imageQualityPreset },
                    onSelect = { viewModel.edit { scope -> scope.appearance.setImageQualityPreset(it) } },
                )
            },
        )

        val listDensityTitle = rowTitle(AppearanceRows.ListDensity)
        SettingListItem(
            icon = rowIcon(AppearanceRows.ListDensity),
            title = listDensityTitle,
            subtitle = rowSubtitle(AppearanceRows.ListDensity),
            trailingText = screen.appListDensity.displayName,
            highlighted = highlightSettingId == AppearanceRows.ListDensity.id,
            onClick = {
                activePicker.value = PickerState.List(
                    title = listDensityTitle,
                    items = ListDensity.entries.toList(),
                    label = { it.displayName },
                    isSelected = { it == screen.appListDensity },
                    onSelect = { viewModel.edit { scope -> scope.appearance.setAppListDensity(it) } },
                )
            },
        )


        val pressEffectTitle = rowTitle(AppearanceRows.PressEffect)
        SettingListItem(
            icon = rowIcon(AppearanceRows.PressEffect),
            title = pressEffectTitle,
            subtitle = rowSubtitle(AppearanceRows.PressEffect),
            trailingText = screen.appPressEffect.displayName,
            highlighted = highlightSettingId == AppearanceRows.PressEffect.id,
            onClick = {
                activePicker.value = PickerState.List(
                    title = pressEffectTitle,
                    items = PressEffectStyle.entries.toList(),
                    label = { it.displayName },
                    isSelected = { it == screen.appPressEffect },
                    onSelect = { viewModel.edit { scope -> scope.appearance.setAppPressEffect(it) } },
                )
            },
        )

        SettingToggleItem(
            icon = rowIcon(AppearanceRows.FlatCards),
            title = rowTitle(AppearanceRows.FlatCards),
            subtitle = rowSubtitle(AppearanceRows.FlatCards),
            checked = screen.appFlatCards,
            highlighted = highlightSettingId == AppearanceRows.FlatCards.id,
            onCheckedChange = { viewModel.edit { scope -> scope.appearance.setAppFlatCards(it) } },
        )

        val overscrollTitle = rowTitle(AppearanceRows.Overscroll)
        SettingListItem(
            icon = rowIcon(AppearanceRows.Overscroll),
            title = overscrollTitle,
            subtitle = rowSubtitle(AppearanceRows.Overscroll),
            trailingText = screen.appOverscrollStyle.displayName,
            highlighted = highlightSettingId == AppearanceRows.Overscroll.id,
            onClick = {
                activePicker.value = PickerState.List(
                    title = overscrollTitle,
                    items = OverscrollStyle.entries.toList(),
                    label = { it.displayName },
                    isSelected = { it == screen.appOverscrollStyle },
                    onSelect = { viewModel.edit { scope -> scope.appearance.setAppOverscrollStyle(it) } },
                )
            },
        )

        // ── Reorderable item list ──
        // The shared reorderable-list holder owns the mirror/resync/persist
        // choreography around ReorderState (same shape as the Appearance
        // reorder lists); this site is just content: known nav items for the
        // resolveOrder seed and the persist write.
        val navOrder = rememberReorderableOrderedList(
            storedOrder = preferences.navItemOrder,
            knownOrder = navItems.map { it.key },
            onPersist = { order -> viewModel.edit { it.navigation.setNavItemOrder(order) } },
        )

        Spacer(Modifier.height(8.dp))

        navOrder.items.forEachIndexed { index, key ->
            val descriptor = navItems.first { it.key == key }
            val enabled = key !in preferences.hiddenNavItems
            // No explicit index/count: the row consumes its SettingsItemList
            // slot, so the reorderable block reads as middle rows of the
            // group (square joins), not a rounded subgroup of its own.
            // key(key): row identity follows the item across swaps (see the
            // home-rows list for why the gesture needs it).
            key(key) {
                SettingReorderableToggleItem(
                    icon = descriptor.icon,
                    title = stringResource(descriptor.labelRes),
                    subtitle = stringResource(descriptor.subtitleRes),
                    checked = enabled,
                    isDragging = navOrder.draggingItem == key,
                    anyDragActive = navOrder.draggingItem != null,
                    dragTranslationY = { navOrder.dragTranslation.value },
                    dragLiftProgress = { navOrder.dragLift.value },
                    modifier = Modifier.onSizeChanged { navOrder.recordHeight(key, it.height) },
                    onCheckedChange = { checked ->
                        val current = preferences.hiddenNavItems.toMutableSet()
                        if (checked) current.remove(key) else current.add(key)
                        viewModel.edit { it.navigation.setHiddenNavItems(current) }
                    },
                    onDrag = { delta -> navOrder.onDrag(key, delta) },
                    onDragStart = { navOrder.onDragStart(key) },
                    onDragEnd = navOrder::onDragEnd,
                )
            }
        }

        // The user-shortcuts editor — the sibling customization surface (the
        // home header dock + the overflow menu's pinned shortcuts).
        SettingListItem(
            icon = Tabler.Outline.Wand,
            title = stringResource(Res.string.settings_nav_customize_shortcuts),
            subtitle = stringResource(Res.string.settings_nav_customize_shortcuts_subtitle),
            onClick = onCustomizeShortcuts,
        )
        }
    }
}

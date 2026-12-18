package com.raulshma.jellyplay.feature.settings

import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryPreferenceSpecs
import com.raulshma.jellyplay.core.datastore.spec.PreferenceSearchSpec
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.HomeScreenPreferences
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.ss_cat_home
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.settingssearch.SettingsSearchItem
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_classic_rows
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_configure_libraries
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_configure_libraries_desc
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_anti_spoiler_home
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_anti_spoiler_home_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_continue_watching_tap
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_continue_watching_tap_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_rows
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_discover_rows_helper
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_exclude_active_sessions
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_exclude_active_sessions_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hidden_libraries
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hidden_libraries_brief
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_top_header_on_scroll
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_watched_items
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_watched_items_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_backdrop
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_entry_cards_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_entry_rows_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_focus_backdrop
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_focus_backdrop_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_genre_rail
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_genre_rail_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_mode_music
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_mode_video
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_sections_visible
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_merge_continue_next_up_on
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_clock_on
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_hero_off
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_hero_on
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_sum_badges_on
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_sum_pinned_sections
import org.jetbrains.compose.resources.StringResource
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_video
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_video_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_video_tv
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_video_tv_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_autopush
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_autopush_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_presets
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_presets_brief
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_presence_chips
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_presence_chips_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_stats_card
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_stats_card_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_entry_cards
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_entry_cards_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_entry_display
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_entry_display_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_entry_rows
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_entry_rows_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_trickplay_preview
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_trickplay_preview_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_tuning
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_merge_continue_next_up
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_new_section_announcements
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_new_section_announcements_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_next_up_hidden
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_next_up_hidden_brief
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_next_up_time_window
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_next_up_time_window_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_pinned_home_sections
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_pinned_home_sections_brief
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_rewatching_next_up
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_clock_home
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_external_ratings
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_external_ratings_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_hero_section
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_new_badges
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_new_badges_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_quality_badges
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_quality_badges_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_settings_in_home_search
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_unwatched_badge
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_unwatched_badge_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_watched_checkmark
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_watched_checkmark_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_unhide_continue_watching
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_classic_rows_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_classic_rows_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_clock_home_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_clock_home_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_configure_libraries_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_configure_libraries_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_continue_watching_click_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_continue_watching_click_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_discover_rows_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_discover_rows_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hero_section_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hero_section_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hide_top_header_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hide_top_header_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hide_watched_items_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hide_watched_items_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_backdrop_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_backdrop_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_layout_presets_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_layout_presets_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_mode_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_merge_continue_next_up_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hidden_libraries_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hidden_libraries_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_merge_continue_next_up_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_next_up_hidden_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_next_up_hidden_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_next_up_max_days_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_next_up_max_days_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_next_up_rewatching_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_next_up_rewatching_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_pinned_home_sections_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_pinned_home_sections_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_settings_in_home_search_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_settings_in_home_search_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_show_external_ratings_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_show_external_ratings_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_show_unwatched_badge_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_show_unwatched_badge_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_show_watched_checkmark_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_show_watched_checkmark_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_unhide_cw_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_unhide_cw_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_slideshow_interval
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_slideshow_interval_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_style
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_height
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_height_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_slideshow_interval_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_slideshow_interval_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_style_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_height_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_height_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_always_show_user_switcher
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_always_show_user_switcher_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_ask_continue_remember
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_ask_continue_remember_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_card_corner_radius
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_card_corner_radius_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_card_scale
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_card_scale_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_clock_show_date
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_clock_show_date_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_cw_progress_style
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_cw_progress_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_genre_rail_limit
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_genre_rail_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_greeting
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_greeting_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hide_see_all
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hide_see_all_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_newsletter_banner
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_newsletter_banner_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_opaque_dock
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_opaque_dock_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_presence_chips_limit
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_presence_chips_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_rows_animations
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_rows_animations_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_show_mode_switch
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_show_mode_switch_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_always_show_user_switcher_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_always_show_user_switcher_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_ask_continue_remember_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_ask_continue_remember_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_card_corner_radius_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_card_corner_radius_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_card_scale_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_card_scale_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_clock_show_date_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_clock_show_date_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_cw_progress_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_cw_progress_style_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_genre_rail_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_genre_rail_limit_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_greeting_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_greeting_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hide_see_all_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hide_see_all_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_newsletter_banner_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_newsletter_banner_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_opaque_dock_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_opaque_dock_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_presence_chips_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_presence_chips_limit_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_rows_animations_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_rows_animations_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_show_mode_switch_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_show_mode_switch_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_idle_rotation
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_idle_rotation_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_idle_rotation_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_idle_rotation_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hero_scroll_defer
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hero_scroll_defer_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hero_scroll_defer_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hero_scroll_defer_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_random_start
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_hero_random_start_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_random_start_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_hero_random_start_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_stats_metrics
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_stats_metrics_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_stats_metrics_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_stats_metrics_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_newsletter_window
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_newsletter_window_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_newsletter_window_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_newsletter_window_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_presence_poll
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_presence_poll_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_presence_poll_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_presence_poll_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_refresh_cadence
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_refresh_cadence_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_refresh_cadence_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_refresh_cadence_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_discover_pattern
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_discover_pattern_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_discover_pattern_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_discover_pattern_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_pre_section_order
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_pre_section_order_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_pre_section_order_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_pre_section_order_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_search_results_height
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_search_results_height_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_search_results_height_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_search_results_height_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_my_media_columns
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_my_media_columns_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_my_media_columns_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_my_media_columns_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_new_badge_sections
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_new_badge_sections_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_new_badge_sections_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_new_badge_sections_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_new_badge_days
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_new_badge_days_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_new_badge_days_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_new_badge_days_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_row_unwatched_counters
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_row_unwatched_counters_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_row_unwatched_counters_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_row_unwatched_counters_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_trickplay_peek
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_trickplay_peek_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_trickplay_peek_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_home_trickplay_peek_title

/**
 * The home domain's fused row declarations — the feature-side single home of
 * every home-hub row's presentation, ordering, and capability (the
 * [AppearanceRows] template). Each [SettingsRow] carries the search binding,
 * the screen face and the row identity in one declaration.
 *
 * The SEMANTICS stay two-homed by design: every row is backed by a
 * [HomeDiscoveryPreferenceSpecs] spec entry — the keywords, advanced flag,
 * platform rule and route kind are declared once next to the store — so the
 * rows carry screen faces only. The one exception is `unhide_cw`
 * ([RowAdmission.ContentGated]): it renders only while hidden
 * continue-watching items exist, a content-state condition the admission
 * flags do not carry, so it counts in no total and the screen adds the +1
 * explicitly (the shipped shape). The projection fails fast at catalog init
 * on any row-spec drift; search results, catalog order, group membership and
 * per-gate visibility derive from these declarations.
 */
internal object HomeRows {

    // -- The "Home Display" group's rows (the display toggles, the hero/backdrop/
    //    stats/rail/presence/announcement features, and the CW/Next-Up curation trio),
    //    in catalog order (every row spec-backed). --

    val HomeMode = SettingsRow(
        id = "home_mode",
        icon = Tabler.Outline.Home,
        titleRes = Res.string.settings_home_mode,
        searchTitleRes = Res.string.ss_home_mode_title,
        searchSubtitleRes = Res.string.ss_home_mode_subtitle,
    )

    val HeroSection = SettingsRow(
        id = "hero_section",
        icon = Tabler.Outline.LayersLinked,
        titleRes = Res.string.settings_show_hero_section,
        searchTitleRes = Res.string.ss_hero_section_title,
        searchSubtitleRes = Res.string.ss_hero_section_subtitle,
    )

    /**
     * The hero's render style — rides beside [HeroSection] (the master
     * toggle whose state it qualifies).
     */
    val HomeHeroStyle = SettingsRow(
        id = "home_hero_style",
        icon = Tabler.Outline.LayersLinked,
        titleRes = Res.string.settings_home_hero_style,
        subtitleRes = Res.string.settings_home_hero_style_subtitle,
        searchTitleRes = Res.string.ss_home_hero_style_title,
        searchSubtitleRes = Res.string.ss_home_hero_style_subtitle,
    )

    /**
     * The hero's height scale over the adaptive base — rides beside
     * [HomeHeroStyle] (the presentation it qualifies). Default COMPACT.
     */
    val HomeHeroHeight = SettingsRow(
        id = "home_hero_height",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_home_hero_height,
        subtitleRes = Res.string.settings_home_hero_height_subtitle,
        searchTitleRes = Res.string.ss_home_hero_height_title,
        searchSubtitleRes = Res.string.ss_home_hero_height_subtitle,
    )

    /**
     * The slideshow style's per-slide dwell time — gated
     * [RowAdmission.WhenOn]([HomeHeroStyle.id]): the interval only
     * configures the SLIDESHOW style (the screen feeds
     * "style is slideshow" as the parent's on-state).
     */
    val HomeHeroSlideshowInterval = SettingsRow(
        id = "home_hero_slideshow_interval",
        icon = Tabler.Outline.Clock,
        titleRes = Res.string.settings_home_hero_slideshow_interval,
        subtitleRes = Res.string.settings_home_hero_slideshow_interval_subtitle,
        searchTitleRes = Res.string.ss_home_hero_slideshow_interval_title,
        searchSubtitleRes = Res.string.ss_home_hero_slideshow_interval_subtitle,
        gate = RowAdmission.WhenOn(HomeRows.HomeHeroStyle.id),
    )

    val HomeBackdrop = SettingsRow(
        id = "home_backdrop",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_home_backdrop,
        searchTitleRes = Res.string.ss_home_backdrop_title,
        searchSubtitleRes = Res.string.ss_home_backdrop_subtitle,
    )

    /**
     * Video hero billboard (touch/default form factors): muted looping
     * ThemeVideo → trailer-embed fallback on dwell. Default off. The search
     * title folds to the screen title (the one-key family: the spec's
     * titleKey names the `settings_*` resource — no ss_* twin).
     */
    val HeroVideo = SettingsRow(
        id = "home_hero_video",
        icon = Tabler.Outline.Video,
        titleRes = Res.string.settings_home_hero_video,
        searchSubtitleRes = Res.string.settings_home_hero_video_subtitle,
    )

    /** The video hero's TV form-factor twin — same clip pipeline, separate switch. */
    val HeroVideoTv = SettingsRow(
        id = "home_hero_video_tv",
        icon = Tabler.Outline.DeviceTv,
        titleRes = Res.string.settings_home_hero_video_tv,
        searchSubtitleRes = Res.string.settings_home_hero_video_tv_subtitle,
    )

    /**
     * Focus-driven ambient backdrop (Android TV): the focused card
     * repaints the ambient backdrop. Default off.
     */
    val FocusBackdrop = SettingsRow(
        id = "home_focus_backdrop",
        icon = Tabler.Outline.Focus,
        titleRes = Res.string.settings_home_focus_backdrop,
        searchSubtitleRes = Res.string.settings_home_focus_backdrop_subtitle,
    )

    /** Personal stats card ("Your library week") between hero and the first row. Default off. */
    val StatsCard = SettingsRow(
        id = "home_stats_card",
        icon = Tabler.Outline.ChartBar,
        titleRes = Res.string.settings_home_stats_card,
        searchSubtitleRes = Res.string.settings_home_stats_card_subtitle,
    )

    /** Genre quick-access rail (chips above the first row). Default off. */
    val GenreRail = SettingsRow(
        id = "home_genre_rail",
        icon = Tabler.Outline.Category,
        titleRes = Res.string.settings_home_genre_rail,
        searchSubtitleRes = Res.string.settings_home_genre_rail_subtitle,
    )

    /** Watch-party / presence chips ("Alex is watching Dune — join"). Default off; admin-gated. */
    val PresenceChips = SettingsRow(
        id = "home_presence_chips",
        icon = Tabler.Outline.Users,
        titleRes = Res.string.settings_home_presence_chips,
        searchSubtitleRes = Res.string.settings_home_presence_chips_subtitle,
    )

    /** New-section announcement toast ("New on Home: … — Customize"). Default on. */
    val NewSectionAnnouncements = SettingsRow(
        id = "home_new_section_announcements",
        icon = Tabler.Outline.Speakerphone,
        titleRes = Res.string.settings_new_section_announcements,
        searchSubtitleRes = Res.string.settings_new_section_announcements_subtitle,
    )

    val ClockHome = SettingsRow(
        id = "clock_home",
        icon = Tabler.Outline.Clock,
        titleRes = Res.string.settings_show_clock_home,
        searchTitleRes = Res.string.ss_clock_home_title,
        searchSubtitleRes = Res.string.ss_clock_home_subtitle,
    )

    val HideTopHeader = SettingsRow(
        id = "hide_top_header",
        icon = Tabler.Outline.ArrowBarToDown,
        titleRes = Res.string.settings_hide_top_header_on_scroll,
        searchTitleRes = Res.string.ss_hide_top_header_title,
        searchSubtitleRes = Res.string.ss_hide_top_header_subtitle,
    )

    // -- The home display QoL rows: greeting, see-all, card chrome, clock date,
    //    dock/banner/user-switcher toggles, and the three pickers. --

    val HomeGreeting = SettingsRow(
        id = "home_greeting",
        icon = Tabler.Outline.Sun,
        titleRes = Res.string.settings_home_greeting,
        subtitleRes = Res.string.settings_home_greeting_subtitle,
        searchTitleRes = Res.string.ss_home_greeting_title,
        searchSubtitleRes = Res.string.ss_home_greeting_subtitle,
    )

    val HomeHideSeeAll = SettingsRow(
        id = "home_hide_see_all",
        icon = Tabler.Outline.EyeOff,
        titleRes = Res.string.settings_home_hide_see_all,
        subtitleRes = Res.string.settings_home_hide_see_all_subtitle,
        searchTitleRes = Res.string.ss_home_hide_see_all_title,
        searchSubtitleRes = Res.string.ss_home_hide_see_all_subtitle,
    )

    val HomeCardScale = SettingsRow(
        id = "home_card_scale",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_home_card_scale,
        subtitleRes = Res.string.settings_home_card_scale_subtitle,
        searchTitleRes = Res.string.ss_home_card_scale_title,
        searchSubtitleRes = Res.string.ss_home_card_scale_subtitle,
    )

    val HomeCardCornerRadius = SettingsRow(
        id = "home_card_corner_radius",
        icon = Tabler.Outline.SquareRounded,
        titleRes = Res.string.settings_home_card_corner_radius,
        subtitleRes = Res.string.settings_home_card_corner_radius_subtitle,
        searchTitleRes = Res.string.ss_home_card_corner_radius_title,
        searchSubtitleRes = Res.string.ss_home_card_corner_radius_subtitle,
    )

    val HomeShowModeSwitch = SettingsRow(
        id = "home_show_mode_switch",
        icon = Tabler.Outline.ToggleLeft,
        titleRes = Res.string.settings_home_show_mode_switch,
        subtitleRes = Res.string.settings_home_show_mode_switch_subtitle,
        searchTitleRes = Res.string.ss_home_show_mode_switch_title,
        searchSubtitleRes = Res.string.ss_home_show_mode_switch_subtitle,
    )

    val HomeClockShowDate = SettingsRow(
        id = "home_clock_show_date",
        icon = Tabler.Outline.Calendar,
        titleRes = Res.string.settings_home_clock_show_date,
        subtitleRes = Res.string.settings_home_clock_show_date_subtitle,
        searchTitleRes = Res.string.ss_home_clock_show_date_title,
        searchSubtitleRes = Res.string.ss_home_clock_show_date_subtitle,
    )

    val HomeNewsletterBanner = SettingsRow(
        id = "home_newsletter_banner",
        icon = Tabler.Outline.News,
        titleRes = Res.string.settings_home_newsletter_banner,
        subtitleRes = Res.string.settings_home_newsletter_banner_subtitle,
        searchTitleRes = Res.string.ss_home_newsletter_banner_title,
        searchSubtitleRes = Res.string.ss_home_newsletter_banner_subtitle,
    )

    val HomeAlwaysShowUserSwitcher = SettingsRow(
        id = "home_always_show_user_switcher",
        icon = Tabler.Outline.UserCircle,
        titleRes = Res.string.settings_home_always_show_user_switcher,
        subtitleRes = Res.string.settings_home_always_show_user_switcher_subtitle,
        searchTitleRes = Res.string.ss_home_always_show_user_switcher_title,
        searchSubtitleRes = Res.string.ss_home_always_show_user_switcher_subtitle,
    )

    val HomeCwProgressStyle = SettingsRow(
        id = "home_cw_progress_style",
        icon = Tabler.Outline.Gauge,
        titleRes = Res.string.settings_home_cw_progress_style,
        subtitleRes = Res.string.settings_home_cw_progress_style_subtitle,
        searchTitleRes = Res.string.ss_home_cw_progress_style_title,
        searchSubtitleRes = Res.string.ss_home_cw_progress_style_subtitle,
    )

    val HomePresenceChipsLimit = SettingsRow(
        id = "home_presence_chips_limit",
        icon = Tabler.Outline.Users,
        titleRes = Res.string.settings_home_presence_chips_limit,
        subtitleRes = Res.string.settings_home_presence_chips_limit_subtitle,
        searchTitleRes = Res.string.ss_home_presence_chips_limit_title,
        searchSubtitleRes = Res.string.ss_home_presence_chips_limit_subtitle,
    )

    val HomeGenreRailLimit = SettingsRow(
        id = "home_genre_rail_limit",
        icon = Tabler.Outline.Category,
        titleRes = Res.string.settings_home_genre_rail_limit,
        subtitleRes = Res.string.settings_home_genre_rail_limit_subtitle,
        searchTitleRes = Res.string.ss_home_genre_rail_limit_title,
        searchSubtitleRes = Res.string.ss_home_genre_rail_limit_subtitle,
    )

    val HomeAskContinueRemember = SettingsRow(
        id = "home_ask_continue_remember",
        icon = Tabler.Outline.Checks,
        titleRes = Res.string.settings_home_ask_continue_remember,
        subtitleRes = Res.string.settings_home_ask_continue_remember_subtitle,
        searchTitleRes = Res.string.ss_home_ask_continue_remember_title,
        searchSubtitleRes = Res.string.ss_home_ask_continue_remember_subtitle,
    )

    val HomeRowsAnimations = SettingsRow(
        id = "home_rows_animations",
        icon = Tabler.Outline.Wand,
        titleRes = Res.string.settings_home_rows_animations,
        subtitleRes = Res.string.settings_home_rows_animations_subtitle,
        searchTitleRes = Res.string.ss_home_rows_animations_title,
        searchSubtitleRes = Res.string.ss_home_rows_animations_subtitle,
    )

    val HomeOpaqueDock = SettingsRow(
        id = "home_opaque_dock",
        icon = Tabler.Outline.LayoutNavbar,
        titleRes = Res.string.settings_home_opaque_dock,
        subtitleRes = Res.string.settings_home_opaque_dock_subtitle,
        searchTitleRes = Res.string.ss_home_opaque_dock_title,
        searchSubtitleRes = Res.string.ss_home_opaque_dock_subtitle,
    )

    // -- Home QoL batch 3 rows. --

    val HomeHeroIdleRotation = SettingsRow(
        id = "home_hero_idle_rotation_ms",
        icon = Tabler.Outline.Clock,
        titleRes = Res.string.settings_home_hero_idle_rotation,
        subtitleRes = Res.string.settings_home_hero_idle_rotation_subtitle,
        searchTitleRes = Res.string.ss_home_hero_idle_rotation_title,
        searchSubtitleRes = Res.string.ss_home_hero_idle_rotation_subtitle,
    )

    val HeroScrollDefer = SettingsRow(
        id = "hero_scroll_defer",
        icon = Tabler.Outline.ToggleLeft,
        titleRes = Res.string.settings_hero_scroll_defer,
        subtitleRes = Res.string.settings_hero_scroll_defer_subtitle,
        searchTitleRes = Res.string.ss_hero_scroll_defer_title,
        searchSubtitleRes = Res.string.ss_hero_scroll_defer_subtitle,
    )

    val HomeHeroRandomStart = SettingsRow(
        id = "home_hero_random_start",
        icon = Tabler.Outline.ArrowsShuffle,
        titleRes = Res.string.settings_home_hero_random_start,
        subtitleRes = Res.string.settings_home_hero_random_start_subtitle,
        searchTitleRes = Res.string.ss_home_hero_random_start_title,
        searchSubtitleRes = Res.string.ss_home_hero_random_start_subtitle,
    )

    val HomeStatsMetrics = SettingsRow(
        id = "home_stats_metrics",
        icon = Tabler.Outline.ChartBar,
        titleRes = Res.string.settings_home_stats_metrics,
        subtitleRes = Res.string.settings_home_stats_metrics_subtitle,
        searchTitleRes = Res.string.ss_home_stats_metrics_title,
        searchSubtitleRes = Res.string.ss_home_stats_metrics_subtitle,
    )

    val HomeNewsletterWindow = SettingsRow(
        id = "home_newsletter_window",
        icon = Tabler.Outline.News,
        titleRes = Res.string.settings_home_newsletter_window,
        subtitleRes = Res.string.settings_home_newsletter_window_subtitle,
        searchTitleRes = Res.string.ss_home_newsletter_window_title,
        searchSubtitleRes = Res.string.ss_home_newsletter_window_subtitle,
    )

    val HomePresencePollSeconds = SettingsRow(
        id = "home_presence_poll_seconds",
        icon = Tabler.Outline.Users,
        titleRes = Res.string.settings_home_presence_poll,
        subtitleRes = Res.string.settings_home_presence_poll_subtitle,
        searchTitleRes = Res.string.ss_home_presence_poll_title,
        searchSubtitleRes = Res.string.ss_home_presence_poll_subtitle,
    )

    val HomeRefreshCadence = SettingsRow(
        id = "home_refresh_cadence",
        icon = Tabler.Outline.Refresh,
        titleRes = Res.string.settings_home_refresh_cadence,
        subtitleRes = Res.string.settings_home_refresh_cadence_subtitle,
        searchTitleRes = Res.string.ss_home_refresh_cadence_title,
        searchSubtitleRes = Res.string.ss_home_refresh_cadence_subtitle,
    )

    val HomeDiscoverPattern = SettingsRow(
        id = "home_discover_pattern",
        icon = Tabler.Outline.Compass,
        titleRes = Res.string.settings_home_discover_pattern,
        subtitleRes = Res.string.settings_home_discover_pattern_subtitle,
        searchTitleRes = Res.string.ss_home_discover_pattern_title,
        searchSubtitleRes = Res.string.ss_home_discover_pattern_subtitle,
    )

    val HomePreSectionOrder = SettingsRow(
        id = "home_pre_section_order",
        icon = Tabler.Outline.ArrowsSort,
        titleRes = Res.string.settings_home_pre_section_order,
        subtitleRes = Res.string.settings_home_pre_section_order_subtitle,
        searchTitleRes = Res.string.ss_home_pre_section_order_title,
        searchSubtitleRes = Res.string.ss_home_pre_section_order_subtitle,
    )

    val HomeSearchResultsHeight = SettingsRow(
        id = "home_search_results_height",
        icon = Tabler.Outline.Search,
        titleRes = Res.string.settings_home_search_results_height,
        subtitleRes = Res.string.settings_home_search_results_height_subtitle,
        searchTitleRes = Res.string.ss_home_search_results_height_title,
        searchSubtitleRes = Res.string.ss_home_search_results_height_subtitle,
    )

    val HomeMyMediaColumns = SettingsRow(
        id = "home_my_media_columns",
        icon = Tabler.Outline.LayoutGrid,
        titleRes = Res.string.settings_home_my_media_columns,
        subtitleRes = Res.string.settings_home_my_media_columns_subtitle,
        searchTitleRes = Res.string.ss_home_my_media_columns_title,
        searchSubtitleRes = Res.string.ss_home_my_media_columns_subtitle,
    )

    val HomeNewBadgeSections = SettingsRow(
        id = "home_new_badge_sections",
        icon = Tabler.Outline.Sparkles,
        titleRes = Res.string.settings_home_new_badge_sections,
        subtitleRes = Res.string.settings_home_new_badge_sections_subtitle,
        searchTitleRes = Res.string.ss_home_new_badge_sections_title,
        searchSubtitleRes = Res.string.ss_home_new_badge_sections_subtitle,
    )

    val HomeNewBadgeDays = SettingsRow(
        id = "home_new_badge_days",
        icon = Tabler.Outline.Calendar,
        titleRes = Res.string.settings_home_new_badge_days,
        subtitleRes = Res.string.settings_home_new_badge_days_subtitle,
        searchTitleRes = Res.string.ss_home_new_badge_days_title,
        searchSubtitleRes = Res.string.ss_home_new_badge_days_subtitle,
    )

    val HomeRowUnwatchedCounters = SettingsRow(
        id = "home_row_unwatched_counters",
        icon = Tabler.Outline.Eye,
        titleRes = Res.string.settings_home_row_unwatched_counters,
        subtitleRes = Res.string.settings_home_row_unwatched_counters_subtitle,
        searchTitleRes = Res.string.ss_home_row_unwatched_counters_title,
        searchSubtitleRes = Res.string.ss_home_row_unwatched_counters_subtitle,
    )

    /**
     * The trickplay peek's hold time — rides its TV-only toggle
     * ([RowAdmission.Tv], the same gate [TrickplayPreview] carries; the
     * spec's ANDROID_ONLY tag keeps the search hit off desktop too).
     */
    val HomeTrickplayPeekMs = SettingsRow(
        id = "home_trickplay_peek_ms",
        icon = Tabler.Outline.Movie,
        titleRes = Res.string.settings_home_trickplay_peek,
        subtitleRes = Res.string.settings_home_trickplay_peek_subtitle,
        searchTitleRes = Res.string.ss_home_trickplay_peek_title,
        searchSubtitleRes = Res.string.ss_home_trickplay_peek_subtitle,
        gate = RowAdmission.Tv,
    )

    val SettingsInHomeSearch = SettingsRow(
        id = "settings_in_home_search",
        icon = Tabler.Outline.Adjustments,
        titleRes = Res.string.settings_show_settings_in_home_search,
        searchTitleRes = Res.string.ss_settings_in_home_search_title,
        searchSubtitleRes = Res.string.ss_settings_in_home_search_subtitle,
    )

    val ContinueWatchingClick = SettingsRow(
        id = "continue_watching_click",
        icon = Tabler.Outline.PlayerPlay,
        titleRes = Res.string.settings_continue_watching_tap,
        subtitleRes = Res.string.settings_continue_watching_tap_subtitle,
        searchTitleRes = Res.string.ss_continue_watching_click_title,
        searchSubtitleRes = Res.string.ss_continue_watching_click_subtitle,
    )

    val ClassicRows = SettingsRow(
        id = "classic_rows",
        icon = Tabler.Outline.History,
        titleRes = Res.string.settings_classic_rows,
        searchTitleRes = Res.string.ss_classic_rows_title,
        searchSubtitleRes = Res.string.ss_classic_rows_subtitle,
    )

    val NextUpHidden = SettingsRow(
        id = "next_up_hidden",
        icon = Tabler.Outline.EyeOff,
        titleRes = Res.string.settings_next_up_hidden,
        subtitleRes = Res.string.settings_next_up_hidden_brief,
        searchTitleRes = Res.string.ss_next_up_hidden_title,
        searchSubtitleRes = Res.string.ss_next_up_hidden_subtitle,
    )

    val UnhideCw = SettingsRow(
        id = "unhide_cw",
        icon = Tabler.Outline.Eye,
        titleRes = Res.string.settings_unhide_continue_watching,
        searchTitleRes = Res.string.ss_unhide_cw_title,
        searchSubtitleRes = Res.string.ss_unhide_cw_subtitle,
        gate = RowAdmission.ContentGated,
    )

    /**
     * The hidden-libraries restore surface: libraries hidden from the My Media tiles row (the
     * per-library config sheet's hide action), with per-library and bulk
     * restore behind the Route.MyMediaHidden drill-in.
     */
    val HiddenLibraries = SettingsRow(
        id = "hidden_libraries",
        icon = Tabler.Outline.Folders,
        titleRes = Res.string.settings_hidden_libraries,
        subtitleRes = Res.string.settings_hidden_libraries_brief,
        searchTitleRes = Res.string.ss_hidden_libraries_title,
        searchSubtitleRes = Res.string.ss_hidden_libraries_subtitle,
    )

    // -- The "Continue Watching & Next Up" group's three rows, in catalog order. --

    val MergeContinueNextUp = SettingsRow(
        id = "merge_continue_next_up",
        icon = Tabler.Outline.LayersLinked,
        titleRes = Res.string.settings_merge_continue_next_up,
        searchTitleRes = Res.string.ss_merge_continue_next_up_title,
        searchSubtitleRes = Res.string.ss_merge_continue_next_up_subtitle,
    )

    val NextUpMaxDays = SettingsRow(
        id = "next_up_max_days",
        icon = Tabler.Outline.CalendarTime,
        titleRes = Res.string.settings_next_up_time_window,
        subtitleRes = Res.string.settings_next_up_time_window_subtitle,
        searchTitleRes = Res.string.ss_next_up_max_days_title,
        searchSubtitleRes = Res.string.ss_next_up_max_days_subtitle,
    )

    val NextUpRewatching = SettingsRow(
        id = "next_up_rewatching",
        icon = Tabler.Outline.History,
        titleRes = Res.string.settings_rewatching_next_up,
        searchTitleRes = Res.string.ss_next_up_rewatching_title,
        searchSubtitleRes = Res.string.ss_next_up_rewatching_subtitle,
    )

    /**
     * Active-session-aware Continue Watching: don't offer "continue" for an
     * item currently playing on another device. Default off.
     */
    val ExcludeActiveSessions = SettingsRow(
        id = "home_cw_exclude_active_sessions",
        icon = Tabler.Outline.Ban,
        titleRes = Res.string.settings_exclude_active_sessions,
        searchSubtitleRes = Res.string.settings_exclude_active_sessions_subtitle,
    )

    // -- The "Home Screen Layout" group's four drill-in rows + the
    //    auto-push toggle, in catalog order. --

    val PinnedHomeSections = SettingsRow(
        id = "pinned_home_sections",
        icon = Tabler.Outline.Pinned,
        titleRes = Res.string.settings_pinned_home_sections,
        subtitleRes = Res.string.settings_pinned_home_sections_brief,
        searchTitleRes = Res.string.ss_pinned_home_sections_title,
        searchSubtitleRes = Res.string.ss_pinned_home_sections_subtitle,
    )

    val HomeLayoutPresets = SettingsRow(
        id = "home_layout_presets",
        icon = Tabler.Outline.Bookmarks,
        titleRes = Res.string.settings_home_layout_presets,
        subtitleRes = Res.string.settings_home_layout_presets_brief,
        searchTitleRes = Res.string.ss_home_layout_presets_title,
        searchSubtitleRes = Res.string.ss_home_layout_presets_subtitle,
    )

    val ConfigureLibraries = SettingsRow(
        id = "configure_libraries",
        icon = Tabler.Outline.Folders,
        titleRes = Res.string.settings_configure_libraries,
        subtitleRes = Res.string.settings_configure_libraries_desc,
        searchTitleRes = Res.string.ss_configure_libraries_title,
        searchSubtitleRes = Res.string.ss_configure_libraries_subtitle,
    )

    val DiscoverRows = SettingsRow(
        id = "discover_rows",
        icon = Tabler.Outline.Compass,
        titleRes = Res.string.settings_discover_rows,
        subtitleRes = Res.string.settings_discover_rows_helper,
        searchTitleRes = Res.string.ss_discover_rows_title,
        searchSubtitleRes = Res.string.ss_discover_rows_subtitle,
    )

    /** Layout DisplayPreferences auto-push (after any layout-writing command, debounced). Default off. */
    val LayoutAutopush = SettingsRow(
        id = "home_layout_autopush",
        icon = Tabler.Outline.CloudUpload,
        titleRes = Res.string.settings_home_layout_autopush,
        searchSubtitleRes = Res.string.settings_home_layout_autopush_subtitle,
    )

    // -- The "Cards" group's rows: the card-display quartet plus
    //    the badge/spoiler/trickplay toggles, in catalog order. --

    val ShowUnwatchedBadge = SettingsRow(
        id = "show_unwatched_badge",
        icon = Tabler.Outline.Folder,
        titleRes = Res.string.settings_show_unwatched_badge,
        subtitleRes = Res.string.settings_show_unwatched_badge_subtitle,
        searchTitleRes = Res.string.ss_show_unwatched_badge_title,
        searchSubtitleRes = Res.string.ss_show_unwatched_badge_subtitle,
    )

    val ShowWatchedCheckmark = SettingsRow(
        id = "show_watched_checkmark",
        icon = Tabler.Outline.CircleCheck,
        titleRes = Res.string.settings_show_watched_checkmark,
        subtitleRes = Res.string.settings_show_watched_checkmark_subtitle,
        searchTitleRes = Res.string.ss_show_watched_checkmark_title,
        searchSubtitleRes = Res.string.ss_show_watched_checkmark_subtitle,
    )

    val HideWatchedItems = SettingsRow(
        id = "hide_watched_items",
        icon = Tabler.Outline.EyeOff,
        titleRes = Res.string.settings_hide_watched_items,
        subtitleRes = Res.string.settings_hide_watched_items_subtitle,
        searchTitleRes = Res.string.ss_hide_watched_items_title,
        searchSubtitleRes = Res.string.ss_hide_watched_items_subtitle,
    )

    val ShowExternalRatings = SettingsRow(
        id = "show_external_ratings",
        icon = Tabler.Outline.Star,
        titleRes = Res.string.settings_show_external_ratings,
        subtitleRes = Res.string.settings_show_external_ratings_subtitle,
        searchTitleRes = Res.string.ss_show_external_ratings_title,
        searchSubtitleRes = Res.string.ss_show_external_ratings_subtitle,
    )

    /** Quality badges (4K / HDR / DV / Atmos) on poster + wide cards. Default on. */
    val ShowQualityBadges = SettingsRow(
        id = "show_quality_badges",
        icon = Tabler.Outline.Badge4k,
        titleRes = Res.string.settings_show_quality_badges,
        subtitleRes = Res.string.settings_show_quality_badges_subtitle,
        searchSubtitleRes = Res.string.settings_show_quality_badges_subtitle,
    )

    /** "NEW" badges for items added since the last home visit. Default on. */
    val ShowNewBadges = SettingsRow(
        id = "show_new_badges",
        icon = Tabler.Outline.Sparkles,
        titleRes = Res.string.settings_show_new_badges,
        subtitleRes = Res.string.settings_show_new_badges_subtitle,
        searchSubtitleRes = Res.string.settings_show_new_badges_subtitle,
    )

    /**
     * Trickplay preview on wide (resume/next-up) cards — TV-only v1: the
     * row renders only on the TV form factor ([RowAdmission.Tv]; the spec's
     * ANDROID_ONLY tag keeps the search hit off desktop). Default on.
     */
    val TrickplayPreview = SettingsRow(
        id = "home_trickplay_preview",
        icon = Tabler.Outline.Movie,
        titleRes = Res.string.settings_home_trickplay_preview,
        searchSubtitleRes = Res.string.settings_home_trickplay_preview_subtitle,
        gate = RowAdmission.Tv,
    )

    /** Anti-spoiler home master switch — force-hides watch-state spoilers across home. Default off. */
    val AntiSpoilerHome = SettingsRow(
        id = "anti_spoiler_home",
        icon = Tabler.Outline.EyeOff,
        titleRes = Res.string.settings_anti_spoiler_home,
        subtitleRes = Res.string.settings_anti_spoiler_home_subtitle,
        searchSubtitleRes = Res.string.settings_anti_spoiler_home_subtitle,
    )

    // ── The home hub's composite entrance rows (ADR-0017's home split) ──
    // One residual launcher row per leaf: the row renders on the hub screen
    // and deep-links the leaf route it opens (the appearance hub's
    // entrance-row shape — the route lives on the row). The on-screen
    // subtitle is the leaf's live summary (homeDisplaySummaryParts and
    // siblings, wired at the hub screen); the static subtitleRes here stays
    // the declaration's fallback face and the search face. The order
    // here IS the hub's entrance order.

    /** Home display — the mainstream presentation leaf ([Route.HomeDisplaySettings]). */
    val DisplayEntrance = SettingsRow(
        id = "home_display",
        icon = Tabler.Outline.Home,
        titleRes = Res.string.settings_home_entry_display,
        subtitleRes = Res.string.settings_home_entry_display_subtitle,
        searchSubtitleRes = Res.string.settings_home_entry_display_subtitle,
        keywords = listOf("home", "display", "hero", "clock", "dock", "backdrop", "stats", "greeting"),
        route = Route.HomeDisplaySettings(),
    )

    /** Rows & layout — the home-rows curation leaf ([Route.HomeRowsSettings]). */
    val RowsLayoutEntrance = SettingsRow(
        id = "home_rows_layout",
        icon = Tabler.Outline.LayoutGrid,
        titleRes = Res.string.settings_home_entry_rows,
        subtitleRes = Res.string.settings_home_entry_rows_subtitle,
        searchSubtitleRes = Res.string.settings_home_entry_rows_subtitle,
        keywords = listOf("home", "rows", "layout", "next up", "sections", "hidden", "presets", "pinned"),
        route = Route.HomeRowsSettings(),
    )

    /** Cards & badges — the card-display leaf ([Route.HomeCardsSettings]). */
    val CardsEntrance = SettingsRow(
        id = "home_cards",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_home_entry_cards,
        subtitleRes = Res.string.settings_home_entry_cards_subtitle,
        searchSubtitleRes = Res.string.settings_home_entry_cards_subtitle,
        keywords = listOf("home", "cards", "badges", "ratings", "spoiler", "poster"),
        route = Route.HomeCardsSettings(),
    )

    /**
     * Every fused home row. A computed accessor
     * (not an initializer): the group row lists are top-level vals declared
     * later in this file, and an eager field would turn the
     * object-to-file-facade initialization order into a cycle.
     */
    val all: List<SettingsRow>
        get() = HomeHubRows + HomeTuningRows + HomeDisplayMainRows + HomeNextUpRows +
            HomeLayoutRows + HomeCurationRows + HomeCardsRows
}

// ---------------------------------------------------------------------
// The spec-derived derivation inputs: the searchable semantics live on the
// datastore-side spec declarations where they exist; the ordered row lists
// below are the spine — presentation faces, catalog order, gates.
// ---------------------------------------------------------------------

private val searchRoutes: Map<String, Route> = mapOf(
    HomeDiscoveryPreferenceSpecs.ROUTE_HOME_SETTINGS to Route.HomeSettings(),
    HomeDiscoveryPreferenceSpecs.ROUTE_HOME_DISPLAY_SETTINGS to Route.HomeDisplaySettings(),
    HomeDiscoveryPreferenceSpecs.ROUTE_HOME_ROWS_SETTINGS to Route.HomeRowsSettings(),
    HomeDiscoveryPreferenceSpecs.ROUTE_HOME_CARDS_SETTINGS to Route.HomeCardsSettings(),
    HomeDiscoveryPreferenceSpecs.ROUTE_NEXT_UP_EXCLUDED to Route.NextUpExcluded,
    HomeDiscoveryPreferenceSpecs.ROUTE_MY_MEDIA_HIDDEN to Route.MyMediaHidden,
    HomeDiscoveryPreferenceSpecs.ROUTE_PINNED_HOME_SECTIONS to Route.PinnedHomeSections(),
    HomeDiscoveryPreferenceSpecs.ROUTE_HOME_LAYOUT_PRESETS to Route.HomeLayoutPresets(),
    HomeDiscoveryPreferenceSpecs.ROUTE_LIBRARY_HOME_SECTIONS to Route.LibraryHomeSections(),
    HomeDiscoveryPreferenceSpecs.ROUTE_DISCOVER_ROWS to Route.DiscoverRows(),
)

private val homeSpecEntries: List<PreferenceSearchSpec> = HomeDiscoveryPreferenceSpecs.searchEntries

private val homeCategory = CoreUiRes.string.ss_cat_home

/**
 * The home hub's entrance rows, in hub order (the [HomeRows] entrance
 * declarations' order) — the [Route.HomeSettings] hub's whole entrance group.
 */
internal val HomeHubRows: List<SettingsRow> = listOf(
    HomeRows.DisplayEntrance,
    HomeRows.RowsLayoutEntrance,
    HomeRows.CardsEntrance,
)

/**
 * The hub's advanced-gated Fine-tuning group (ADR-0017's home split): the
 * tuning/fine-tune subset of the former combined display group — the hero
 * pacing/behavior trio, the presence cadence/limit pair, the feed refresh
 * cadence, the genre-rail limit and the search-results height. The rows keep
 * the hub route kind ([HomeDiscoveryPreferenceSpecs.ROUTE_HOME_SETTINGS]),
 * so a search hit lands on the hub and highlights here, and their spec
 * `isAdvanced` flags make the search hits auto-arm the gate (the phase-5
 * parity fix: the group-level derivation and the search faces agree).
 */
internal val HomeTuningRows: List<SettingsRow> = listOf(
    HomeRows.HomeHeroIdleRotation,
    HomeRows.HeroScrollDefer,
    HomeRows.HomeHeroRandomStart,
    HomeRows.HomePresenceChipsLimit,
    HomeRows.HomePresencePollSeconds,
    HomeRows.HomeRefreshCadence,
    HomeRows.HomeSearchResultsHeight,
    HomeRows.HomeGenreRailLimit,
)

/**
 * The Home display leaf's mainstream presentation group (ADR-0017's home
 * split): the former `home.display` group's mainstream rows — the mode/hero/
 * backdrop cluster (with its gates), the clock/dock/chrome toggles, the
 * stats-card and genre-rail/presence features and their presentation picks.
 */
internal val HomeDisplayMainRows: List<SettingsRow> = listOf(
    HomeRows.HomeMode,
    HomeRows.HeroSection,
    HomeRows.HomeHeroStyle,
    HomeRows.HomeHeroHeight,
    HomeRows.HomeHeroSlideshowInterval,
    HomeRows.HeroVideo,
    HomeRows.HeroVideoTv,
    HomeRows.HomeBackdrop,
    HomeRows.FocusBackdrop,
    HomeRows.ClockHome,
    HomeRows.HomeClockShowDate,
    HomeRows.HomeOpaqueDock,
    HomeRows.HideTopHeader,
    HomeRows.HomeGreeting,
    HomeRows.HomeShowModeSwitch,
    HomeRows.HomeAlwaysShowUserSwitcher,
    HomeRows.SettingsInHomeSearch,
    HomeRows.StatsCard,
    HomeRows.HomeStatsMetrics,
    HomeRows.GenreRail,
    HomeRows.PresenceChips,
    HomeRows.NewSectionAnnouncements,
    HomeRows.HomeNewsletterBanner,
    HomeRows.HomeNewsletterWindow,
    HomeRows.HomeDiscoverPattern,
    HomeRows.HomePreSectionOrder,
    HomeRows.HomeMyMediaColumns,
    HomeRows.HomeHideSeeAll,
    HomeRows.ContinueWatchingClick,
)

/**
 * The display leaf's gated row — the slideshow-interval row (its declared
 * WhenOn(home_hero_style) gate; the screen feeds "style is slideshow" as the
 * parent's on-state). Named where the rows are declared so the contract
 * tests' count arithmetic derives from this list instead of restating a
 * hand-counted literal.
 */
internal val HomeDisplayMainGatedRows: List<SettingsRow> = listOf(
    HomeRows.HomeHeroSlideshowInterval,
)

internal val HomeNextUpRows: List<SettingsRow> = listOf(
    HomeRows.MergeContinueNextUp,
    HomeRows.NextUpMaxDays,
    HomeRows.NextUpRewatching,
    HomeRows.HomeCwProgressStyle,
    HomeRows.HomeAskContinueRemember,
    HomeRows.ExcludeActiveSessions,
)

internal val HomeLayoutRows: List<SettingsRow> = listOf(
    HomeRows.PinnedHomeSections,
    HomeRows.HomeLayoutPresets,
    HomeRows.ConfigureLibraries,
    HomeRows.DiscoverRows,
    HomeRows.LayoutAutopush,
)

/**
 * The Rows & layout leaf's curation quartet (ADR-0017's home split): the
 * rows-style toggle and the hidden/exclusion restore trio, moved whole off
 * the former display group. The unhide row rides its [RowAdmission.ContentGated]
 * exception (hidden-CW content state the flags vocabulary does not carry —
 * the screen adds the +1 explicitly).
 */
internal val HomeCurationRows: List<SettingsRow> = listOf(
    HomeRows.ClassicRows,
    HomeRows.NextUpHidden,
    HomeRows.HiddenLibraries,
    HomeRows.UnhideCw,
)

/** The curation group's [RowAdmission.ContentGated] exception — the unhide row ([HomeCurationRows]). */
internal val HomeCurationContentGatedRows: List<SettingsRow> = listOf(
    HomeRows.UnhideCw,
)

/**
 * The Cards & badges leaf's group (ADR-0017's home split): the former cards
 * group's dozen rows (the card-display toggles, the badge cluster, the TV
 * trickplay fork) plus the card-chrome trio moved off the former display
 * group — the same concern, its scattered siblings rejoined.
 */
internal val HomeCardsRows: List<SettingsRow> = listOf(
    HomeRows.ShowUnwatchedBadge,
    HomeRows.ShowWatchedCheckmark,
    HomeRows.HideWatchedItems,
    HomeRows.ShowExternalRatings,
    HomeRows.ShowQualityBadges,
    HomeRows.ShowNewBadges,
    HomeRows.HomeNewBadgeSections,
    HomeRows.HomeNewBadgeDays,
    HomeRows.HomeRowUnwatchedCounters,
    HomeRows.TrickplayPreview,
    HomeRows.HomeTrickplayPeekMs,
    HomeRows.AntiSpoilerHome,
    HomeRows.HomeCardScale,
    HomeRows.HomeCardCornerRadius,
    HomeRows.HomeRowsAnimations,
)

/** The cards group's TV-only trickplay fork — the preview toggle and the peek hold ([RowAdmission.Tv]). */
internal val HomeCardsTvOnlyRows: List<SettingsRow> = listOf(
    HomeRows.TrickplayPreview,
    HomeRows.HomeTrickplayPeekMs,
)

/**
 * The home domain's screen groups (ADR-0017's hub + three leaves) — items AND
 * per-row admissions derive from the row lists above in one act
 * ([List.asRowGroup]), so the declaration is the single home of the groups'
 * order, faces and gates. The former `home.display` group's id retired with
 * the split (the phase-2/3 pattern — ids never renamed to mean something
 * new): its mainstream remainder became `home.displayMain`, its tuning
 * subset the hub's `home.tuning`, and its hidden/restore trio the new
 * `home.curation`; `home.nextUp`/`home.layout`/`home.cards` moved whole
 * (the cards group gaining its card-chrome siblings).
 */
internal val HomeHubGroup =
    HomeHubRows.asRowGroup("home.hub", emptyList(), searchRoutes, homeCategory)

/**
 * The hub's advanced Fine-tuning group WITH its card face: the rendered
 * "Fine-tuning" card is searchable as ONE group-card hit (`home.tuning`)
 * landing on the first member row ([SettingsSearchItemGroup.cardItem]) —
 * the whole group only composes behind the power-user gate, so the hit
 * auto-arms it.
 */
internal val HomeTuningGroup =
    HomeTuningRows.asRowGroup(
        "home.tuning",
        specEntriesFor(HomeTuningRows, homeSpecEntries),
        searchRoutes,
        homeCategory,
        cardTitleRes = Res.string.settings_home_tuning,
        cardSubtitleRes = Res.string.settings_home_title,
        cardKeywords = listOf("fine-tuning", "tuning", "hero", "presence", "refresh", "genre"),
    )

internal val HomeDisplayMainGroup =
    HomeDisplayMainRows.asRowGroup("home.displayMain", specEntriesFor(HomeDisplayMainRows, homeSpecEntries), searchRoutes, homeCategory)

internal val HomeNextUpGroup =
    HomeNextUpRows.asRowGroup("home.nextUp", specEntriesFor(HomeNextUpRows, homeSpecEntries), searchRoutes, homeCategory)

internal val HomeLayoutGroup =
    HomeLayoutRows.asRowGroup("home.layout", specEntriesFor(HomeLayoutRows, homeSpecEntries), searchRoutes, homeCategory)

internal val HomeCurationGroup =
    HomeCurationRows.asRowGroup("home.curation", specEntriesFor(HomeCurationRows, homeSpecEntries), searchRoutes, homeCategory)

internal val HomeCardsGroup =
    HomeCardsRows.asRowGroup("home.cards", specEntriesFor(HomeCardsRows, homeSpecEntries), searchRoutes, homeCategory)

// The catalog projections, kept as named vals — the search/catalog-order
// pins (SpecDerivedSearchItemsTest, SettingsSearchCatalogTest) read these
// lists.

internal val HomeHubSearchItems: List<SettingsSearchItem> = HomeHubGroup.items

internal val HomeTuningSearchItems: List<SettingsSearchItem> = HomeTuningGroup.items

internal val HomeDisplayMainSearchItems: List<SettingsSearchItem> = HomeDisplayMainGroup.items

internal val HomeNextUpSearchItems: List<SettingsSearchItem> = HomeNextUpGroup.items

internal val HomeLayoutSearchItems: List<SettingsSearchItem> = HomeLayoutGroup.items

internal val HomeCurationSearchItems: List<SettingsSearchItem> = HomeCurationGroup.items

internal val HomeCardsSearchItems: List<SettingsSearchItem> = HomeCardsGroup.items

// -- The domain's root-screen entrance declaration --

/** The home domain's root-screen entrance — the ONE ordered declaration that drives both the settings root's `item_home` section emission (icon/title/route id) and its entrance-step index (spliced into [SETTINGS_ENTRANCE_SECTIONS] at this render position). */
internal val HomeEntrance = SettingsEntranceSectionRow(
    key = "item_home",
    rowId = "home",
    icon = Tabler.Outline.Home,
    titleRes = Res.string.settings_home_title,
)

// ── Entrance summaries (ADR-0017 decision 3) ────────────────────────────
// The root Home row's and the home hub's three entrance rows' live subtitles.
// Pure folds over [HomeScreenPreferences] (the `homeScreenPreferences`
// projection — the same slice the home hub and its leaves read), emitting
// [SettingsSummaryPart]s the call sites resolve at composition. Pinned by
// SettingsSummariesTest (exact verdicts).

/** The home mode's summary token (the two-mode vocabulary's own faces). */
internal fun homeModeLabelRes(mode: HomeMode): StringResource = when (mode) {
    HomeMode.VIDEO -> Res.string.settings_home_mode_video
    HomeMode.MUSIC -> Res.string.settings_home_mode_music
}

/**
 * The root Home entrance's summary: the home mode, the hero's on/off state
 * and the visible-sections count ("N of M sections visible" — the root's
 * long-standing live face, kept as the third term).
 */
internal fun homeSummaryParts(preferences: HomeScreenPreferences): List<SettingsSummaryPart> = listOf(
    SettingsSummaryPart.Token(homeModeLabelRes(preferences.homeMode)),
    SettingsSummaryPart.Token(
        if (preferences.homeHeroEnabled) Res.string.settings_show_hero_on else Res.string.settings_show_hero_off,
    ),
    SettingsSummaryPart.Formatted2(
        Res.string.settings_home_sections_visible,
        preferences.enabledHomeSectionTypes.size,
        HomeSectionType.CONFIGURABLE.size,
    ),
)

/** Home display — the home mode, the hero state and the clock chip while on. */
internal fun homeDisplaySummaryParts(preferences: HomeScreenPreferences): List<SettingsSummaryPart> = buildList {
    add(SettingsSummaryPart.Token(homeModeLabelRes(preferences.homeMode)))
    add(
        SettingsSummaryPart.Token(
            if (preferences.homeHeroEnabled) Res.string.settings_show_hero_on else Res.string.settings_show_hero_off,
        ),
    )
    if (preferences.showClockOnHome) add(SettingsSummaryPart.Token(Res.string.settings_show_clock_on))
}

/**
 * Rows & layout — the CW/Next-Up merge while on and the pinned-section count;
 * at the untouched default the entrance's static subtitle carries.
 */
internal fun homeRowsLayoutSummaryParts(preferences: HomeScreenPreferences): List<SettingsSummaryPart> = buildList {
    if (preferences.mergeContinueWatchingAndNextUp) {
        add(SettingsSummaryPart.Token(Res.string.settings_merge_continue_next_up_on))
    }
    val pinnedCount = preferences.pinnedHomeSections.size
    if (pinnedCount > 0) {
        add(SettingsSummaryPart.Plural(Res.plurals.settings_sum_pinned_sections, pinnedCount))
    }
    if (isEmpty()) add(SettingsSummaryPart.Token(Res.string.settings_home_entry_rows_subtitle))
}

/**
 * Cards & badges — how many of the badge quartet are on (unwatched badge,
 * watched checkmark, quality badges, NEW badges); all-off falls back to the
 * entrance's static subtitle.
 */
internal fun homeCardsSummaryParts(preferences: HomeScreenPreferences): List<SettingsSummaryPart> {
    val badgesOn = listOf(
        preferences.showUnwatchedBadge,
        preferences.showWatchedCheckmark,
        preferences.showQualityBadges,
        preferences.showNewBadges,
    ).count { it }
    return if (badgesOn > 0) {
        listOf(SettingsSummaryPart.Plural(Res.plurals.settings_sum_badges_on, badgesOn))
    } else {
        listOf(SettingsSummaryPart.Token(Res.string.settings_home_entry_cards_subtitle))
    }
}

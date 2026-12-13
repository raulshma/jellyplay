package com.raulshma.jellyplay.feature.settings

import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.datastore.appearance.AppearancePreferenceSpecs
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalPreferenceSpecs
import com.raulshma.jellyplay.core.datastore.spec.PreferenceSearchSpec
import com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant
import com.raulshma.jellyplay.core.model.AppearanceScreenPreferences
import com.raulshma.jellyplay.core.model.NavigationCustomizationPreferences
import com.raulshma.jellyplay.core.model.ThemeMode
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_accent_color_subtitle
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_accent_color_title
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_color_style_subtitle
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_color_style_title
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.ss_cat_appearance
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.settingssearch.SettingsSearchItem
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_detail_tuning
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_border_style
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_border_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_chip_selection
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_chip_selection_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_elevation
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_elevation_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_mono_values
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_mono_values_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_motion_style
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_motion_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_panel_style
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_panel_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_primary_fill
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_primary_fill_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_spacing_scale
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_spacing_scale_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_title_weight
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_title_weight_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_border_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_border_style_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_chip_selection_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_chip_selection_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_elevation_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_elevation_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_mono_values_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_mono_values_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_motion_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_motion_style_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_panel_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_panel_style_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_primary_fill_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_primary_fill_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_spacing_scale_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_spacing_scale_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_title_weight_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_title_weight_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_corner_radius_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_appearance_corner_radius_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_corner_radius_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_custom_corner_radius
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_customization_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_customization
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_detail
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_detail_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_library_views
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_media_tags
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_media_tags_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_library_views_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_navigation
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_navigation_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_theme
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_theme_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_auto_hide
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_pinned
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_oled_token
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_sum_detail_confirm_played
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_sum_detail_hide_watched
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_sum_new_badges_off
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_sum_quality_badges_off
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_backdrop_theme_music
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_backdrop_parallax
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_backdrop_parallax_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_backdrop_resolution
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_backdrop_resolution_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_blue_light_filter
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_blue_light_filter_strength
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_blue_light_filter_strength_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_blue_light_filter_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_cast_item_size
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_cast_item_size_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_cast_see_all_limit
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_cast_see_all_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_chapter_card_size
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_chapter_card_size_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_color_blind_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_color_blind_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_compact_episode_list
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_compact_episode_list_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_confirm_mark_played
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_confirm_mark_played_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_episode_overview_preview
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_episode_overview_preview_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_filmography_sort
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_filmography_sort_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_franchise_box_limit
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_franchise_box_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_franchise_member_limit
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_franchise_member_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_contrast
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_date_format
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_date_format_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_dynamic_theming
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_dynamic_theming_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_elsewhere_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_elsewhere_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_enable_newsletter
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_enable_newsletter_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_font_size_app
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_font_size_app_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_handedness
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_handedness_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_haptic_feedback
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_haptic_feedback_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_episode_thumbnails
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_episode_thumbnails_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_search_history
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_watched_episodes
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_watched_episodes_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_hide_search_history_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_layout_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_layout_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_library_view_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_morning_starts_at
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_morning_starts_at_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_bar_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_hide_on_scroll
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_nav_hide_on_scroll_on
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_newsletter_config
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_newsletter_delivery_day
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_promoted_rail_source
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_promoted_rail_source_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_reviews_preview_lines
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_reviews_preview_lines_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_section_order
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_section_order_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_smart_play_priority
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_smart_play_priority_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_stagger_style
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_stagger_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_stream_fallback_language
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_stream_fallback_language_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_newsletter_delivery_day_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_night_starts_at
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_night_starts_at_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_oled_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_oled_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_persist_section_hides
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_persist_section_hides_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_people_grid_density
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_people_grid_density_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_play_theme_music
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_play_theme_music_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_prefer_local_trailers
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_prefer_local_trailers_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_prefer_logos
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_prefer_logos_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_reduce_motion
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_reduce_motion_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_screen_fit
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_screen_fit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_download_progress
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_download_progress_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_episode_stream_badges
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_episode_stream_badges_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_external_links
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_genre_chips
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_genre_chips_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_external_links_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_filmography_roles
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_filmography_roles_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_frequent_costars
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_frequent_costars_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_missing_episodes
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_missing_episodes_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_more_in_collection
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_more_in_collection_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_nav_labels
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_new_badges
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_new_badges_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_promoted_actions_landscape
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_promoted_actions_landscape_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_quality_badges
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_quality_badges_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_reviews
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_reviews_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_share_media
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_share_media_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_tagline
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_tagline_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_trailer_badges
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_trailer_badges_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_upcoming_strip
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_upcoming_strip_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_similar_limit
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_similar_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_season_tabs_artwork
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_season_tabs_artwork_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_skip_chips
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_skip_chips_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_studio_chips
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_studio_chips_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_tag_chips
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_show_tag_chips_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_skip_special_episodes
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_skip_special_episodes_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_theme_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_theme_always_dark
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_theme_always_light
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_theme_follow_system
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_theme_scheduled_label
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_tv_ui_scale
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_tv_ui_scale_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_theme_style
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_overview_collapse_lines
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_overview_collapse_lines_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_theme_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_trailer_preview_on_focus
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_trailer_preview_on_focus_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_upcoming_limit
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_upcoming_limit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_blue_light_filter_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_blue_light_filter_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_blue_light_strength_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_blue_light_strength_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_color_blind_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_color_blind_mode_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_contrast_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_contrast_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_date_format_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_date_format_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_dynamic_theming_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_dynamic_theming_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_font_scale_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_font_scale_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hand_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hand_mode_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_haptics_enabled_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_haptics_enabled_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hide_episode_thumbnails_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hide_episode_thumbnails_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hide_search_history_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_hide_search_history_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_layout_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_library_view_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_library_view_mode_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_nav_bar_customization_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_nav_bar_customization_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_nav_labels_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_nav_labels_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_newsletter_delivery_day_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_newsletter_delivery_day_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_newsletter_enabled_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_newsletter_enabled_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_newsletter_sections_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_oled_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_oled_mode_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_prefer_logos_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_reduce_motion_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_reduce_motion_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_scheduled_end_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_scheduled_end_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_scheduled_start_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_scheduled_start_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_screen_fit_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_tv_ui_scale_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_show_share_media_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_show_share_media_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_skip_specials_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_skip_specials_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_style_accent_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_style_accent_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_theme_mode_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_theme_mode_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_theme_music_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_theme_music_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_theme_scheduler_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_theme_scheduler_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_theme_style_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_awards_badges
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_awards_badges_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_awards_badges_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_awards_badges_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_card_press_animations
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_card_press_animations_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_pull_to_refresh
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_pull_to_refresh_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_start_tab
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_start_tab_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_time_use_24h
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_time_use_24h_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_backdrop_dim
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_backdrop_dim_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_haptics_intensity
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_haptics_intensity_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_image_quality
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_image_quality_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_list_density
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_list_density_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_press_effect
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_press_effect_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_flat_cards
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_flat_cards_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_overscroll
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_overscroll_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_card_press_animations_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_card_press_animations_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_pull_to_refresh_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_pull_to_refresh_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_start_tab_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_start_tab_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_time_use_24h_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_time_use_24h_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_backdrop_dim_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_backdrop_dim_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_haptics_intensity_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_haptics_intensity_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_image_quality_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_image_quality_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_list_density_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_list_density_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_press_effect_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_press_effect_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_flat_cards_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_flat_cards_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_overscroll_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_app_overscroll_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_colored_ratings_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_colored_ratings_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_daily_theme_rotation_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_daily_theme_rotation_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_daily_theme_rotation_today
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_icon_style_title
import com.raulshma.jellyplay.feature.settings.generated.resources.ss_icon_style_subtitle

/**
 * The appearance domain's fused row declarations — the feature-side single
 * home of every appearance row's presentation, ordering, and capability. Each
 * [SettingsRow] carries the search binding, the screen face and the row
 * identity in one declaration: id, title faces, icon, route kind, capability
 * gate ([SettingsRow.gate] — the admission the
 * group totals AND the screen emissions read), and the admission exceptions
 * ([RowAdmission.ContentGated] — the theme-state-gated rows).
 *
 * The SEMANTICS stay two-homed by design: each spec-backed row's keywords,
 * advanced flag, platform rule and route kind live on the datastore-side
 * [PreferenceSearchSpec] ([AppearancePreferenceSpecs.searchEntries], plus the
 * cross-domain experimental toggles the library group renders) — this file is
 * the presentation tier only, and the projection
 * ([List.toSearchItems]/[List.asRowGroup]) fails fast at catalog init on any
 * row↔spec drift. The residual rows (Library/Navigation/Newsletter-store
 * knobs — stores the spec tier does not cover) carry their full hand search
 * faces here, as do the hub's four composite entrance rows (ADR-0017's
 * appearance split: one launcher row per leaf, the playback hub's
 * entrance-row shape).
 *
 * Search results, catalog order, group membership, and per-gate visibility
 * derive from these declarations (`SpecDerivedSearchItemsTest`,
 * `SettingsSearchCatalogTest` pin them); `FusedRowsRatchetTest` guards the
 * fused catalog module-wide (zero records/bindings/ids-holder entries in
 * production source, every group derived).
 */
internal object AppearanceRows {

    // ── Theme group (the screen's first group; catalog order = spec order) ──

    val DateFormat = SettingsRow(
        id = "date_format",
        icon = Tabler.Outline.Calendar,
        titleRes = Res.string.settings_date_format,
        subtitleRes = Res.string.settings_date_format_subtitle,
        searchTitleRes = Res.string.ss_date_format_title,
        searchSubtitleRes = Res.string.ss_date_format_subtitle,
    )

    val FontScale = SettingsRow(
        id = "font_scale",
        icon = Tabler.Outline.TextSize,
        titleRes = Res.string.settings_font_size_app,
        subtitleRes = Res.string.settings_font_size_app_subtitle,
        searchTitleRes = Res.string.ss_font_scale_title,
        searchSubtitleRes = Res.string.ss_font_scale_subtitle,
    )

    val ColorBlindMode = SettingsRow(
        id = "color_blind_mode",
        icon = Tabler.Outline.Eye,
        titleRes = Res.string.settings_color_blind_mode,
        subtitleRes = Res.string.settings_color_blind_mode_subtitle,
        searchTitleRes = Res.string.ss_color_blind_mode_title,
        searchSubtitleRes = Res.string.ss_color_blind_mode_subtitle,
    )

    val HandMode = SettingsRow(
        id = "hand_mode",
        icon = Tabler.Outline.HandClick,
        titleRes = Res.string.settings_handedness,
        subtitleRes = Res.string.settings_handedness_subtitle,
        searchTitleRes = Res.string.ss_hand_mode_title,
        searchSubtitleRes = Res.string.ss_hand_mode_subtitle,
    )

    /**
     * The theme-scheduler highlight-alias row: its screen face IS the
     * theme_mode row (a search deep-link to it highlights through
     * [THEME_HIGHLIGHT_IDS]), so it declares
     * [RowAdmission.ContentGated] — counted by no total (the shipped
     * count never contained it; the security group's `pin_for_player_lock`
     * quirk shape) and gated by no flags vocabulary.
     */
    val ThemeScheduler = SettingsRow(
        id = "theme_scheduler",
        icon = Tabler.Outline.Clock,
        titleRes = Res.string.settings_theme_mode,
        searchTitleRes = Res.string.ss_theme_scheduler_title,
        searchSubtitleRes = Res.string.ss_theme_scheduler_subtitle,
        gate = RowAdmission.ContentGated,
    )

    val ThemeMode = SettingsRow(
        id = "theme_mode",
        icon = Tabler.Outline.Moon,
        titleRes = Res.string.settings_theme_mode,
        searchTitleRes = Res.string.ss_theme_mode_title,
        searchSubtitleRes = Res.string.ss_theme_mode_subtitle,
    )

    /** The search hit restates the row's screen title (the fold: no search title). */
    val ThemeStyle = SettingsRow(
        id = "theme_style",
        icon = Tabler.Outline.Palette,
        titleRes = Res.string.settings_theme_style,
        subtitleRes = Res.string.settings_theme_style_subtitle,
        searchSubtitleRes = Res.string.ss_theme_style_subtitle,
    )

    /**
     * Content-gated: the hand-built VariantAccentPicker (titled per-variant by
     * `core_ui_variant_accent_title` — no single screen title resource) whose
     * emission rides the active variant's accent support.
     */
    val StyleAccent = SettingsRow(
        id = "style_accent",
        icon = Tabler.Outline.Palette,
        searchTitleRes = Res.string.ss_style_accent_title,
        searchSubtitleRes = Res.string.ss_style_accent_subtitle,
        gate = RowAdmission.ContentGated,
    )

    /**
     * Content-gated with a capability leg: the emission rides the standard
     * variant branch AND the `supportsDynamicColor` capability (the screen's
     * `if` reads the same [settingsCapabilities] fact this row's platform tag
     * derives from — one capability fact, two faces).
     */
    val DynamicTheming = SettingsRow(
        id = "dynamic_theming",
        icon = Tabler.Outline.Video,
        titleRes = Res.string.settings_dynamic_theming,
        subtitleRes = Res.string.settings_dynamic_theming_subtitle,
        searchTitleRes = Res.string.ss_dynamic_theming_title,
        searchSubtitleRes = Res.string.ss_dynamic_theming_subtitle,
        platforms = platformsForCapability(settingsCapabilities.supportsDynamicColor),
        gate = RowAdmission.ContentGated,
    )

    /** Content-gated: active dark + the variant's OLED allowance. */
    val OledMode = SettingsRow(
        id = "oled_mode",
        icon = Tabler.Outline.BrightnessHalf,
        titleRes = Res.string.settings_oled_mode,
        subtitleRes = Res.string.settings_oled_mode_subtitle,
        searchTitleRes = Res.string.ss_oled_mode_title,
        searchSubtitleRes = Res.string.ss_oled_mode_subtitle,
        gate = RowAdmission.ContentGated,
    )

    /**
     * The Theme & display leaf's theme-polish trio: colored rating
     * pills, the daily theme rotation and the scoped icon style. All three are
     * spec-backed rows of the one-key family — the screen face IS the `ss_*`
     * search face (one string for the row, the catalog and the plugin
     * dashboard), and the spec's `isAdvanced` tags gate them behind the one
     * power-user toggle, so the emission sits in the screen's advanced block.
     */
    val ColoredRatings = SettingsRow(
        id = "colored_ratings",
        icon = Tabler.Outline.Ticket,
        titleRes = Res.string.ss_colored_ratings_title,
        subtitleRes = Res.string.ss_colored_ratings_subtitle,
        searchSubtitleRes = Res.string.ss_colored_ratings_subtitle,
    )

    val DailyThemeRotation = SettingsRow(
        id = "daily_theme_rotation",
        icon = Tabler.Outline.CalendarEvent,
        titleRes = Res.string.ss_daily_theme_rotation_title,
        subtitleRes = Res.string.ss_daily_theme_rotation_subtitle,
        searchSubtitleRes = Res.string.ss_daily_theme_rotation_subtitle,
    )

    val IconStyle = SettingsRow(
        id = "icon_style",
        icon = Tabler.Outline.MoodSmile,
        titleRes = Res.string.ss_icon_style_title,
        subtitleRes = Res.string.ss_icon_style_subtitle,
        searchSubtitleRes = Res.string.ss_icon_style_subtitle,
    )

    val Contrast = SettingsRow(
        id = "contrast",
        icon = Tabler.Outline.Adjustments,
        titleRes = Res.string.settings_contrast,
        searchTitleRes = Res.string.ss_contrast_title,
        searchSubtitleRes = Res.string.ss_contrast_subtitle,
    )

    // ── RESIDUAL row (LibraryStore — no spec machinery). ────────────────

    val LibraryViewMode = SettingsRow(
        id = "library_view_mode",
        icon = Tabler.Outline.LayoutGrid,
        titleRes = Res.string.settings_library_view_mode,
        searchTitleRes = Res.string.ss_library_view_mode_title,
        searchSubtitleRes = Res.string.ss_library_view_mode_subtitle,
        keywords = listOf("library", "view", "grid", "list", "layout"),
        route = Route.ThemeSettings(),
        isAdvanced = true,
    )

    /**
     * The layout override: advanced AND touch/desktop-only — the one
     * flags-expressible form-factor fork in the group, declared as
     * [RowAdmission.All]([RowAdmission.Advanced], [RowAdmission.NotTv]) so
     * the derived total carries the fork the screen's `if (!isTv)` reads.
     */
    val LayoutMode = SettingsRow(
        id = "layout_mode",
        icon = Tabler.Outline.Devices,
        titleRes = Res.string.settings_layout_mode,
        subtitleRes = Res.string.settings_layout_mode_subtitle,
        searchSubtitleRes = Res.string.ss_layout_mode_subtitle,
        gate = RowAdmission.All(RowAdmission.Advanced, RowAdmission.NotTv),
    )

    /**
     * The TV overscan safe-area calibration: [LayoutMode]'s
     * form-factor twin — TV-only, always visible on TV (calibration must stay
     * reachable without the advanced toggle). Declared [RowAdmission.Tv] so
     * the derived total carries the fork the screen's `if (isTv)` reads; the
     * spec's ANDROID_ONLY platform rule keeps the search hit off desktop.
     */
    val ScreenFit = SettingsRow(
        id = "screen_fit",
        icon = Tabler.Outline.DeviceTv,
        titleRes = Res.string.settings_screen_fit,
        subtitleRes = Res.string.settings_screen_fit_subtitle,
        searchSubtitleRes = Res.string.ss_screen_fit_subtitle,
        gate = RowAdmission.Tv,
    )

    /**
     * The TV shell's UI scale (the density multiplier over the whole TV
     * composition): the overscan calibration's sibling — TV-only, always
     * visible on TV (an oversized 1080p layout is exactly the state that
     * makes settings hard to drive), never behind the advanced toggle.
     * Declared [RowAdmission.Tv] so the screen's `if (isTv)` fork covers it
     * the same way ScreenFit's is.
     */
    val TvUiScale = SettingsRow(
        id = "tv_ui_scale",
        icon = Tabler.Outline.Scale,
        titleRes = Res.string.settings_tv_ui_scale,
        subtitleRes = Res.string.settings_tv_ui_scale_subtitle,
        searchSubtitleRes = Res.string.ss_tv_ui_scale_subtitle,
        gate = RowAdmission.Tv,
    )

    val ThemeMusic = SettingsRow(
        id = "theme_music",
        icon = Tabler.Outline.Music,
        titleRes = Res.string.settings_backdrop_theme_music,
        searchTitleRes = Res.string.ss_theme_music_title,
        searchSubtitleRes = Res.string.ss_theme_music_subtitle,
    )

    // ── RESIDUAL row (NavigationStore — no spec machinery). ─────────────

    // ── RESIDUAL row (NavigationStore — no spec machinery in the feature's
    // projection; the row renders in the THEME group — the show-labels
    // toggle is a theme/display concern, unlike the Navigation leaf's bar
    // customization rows). ──────────────────────────────────────────────

    val NavLabels = SettingsRow(
        id = "nav_labels",
        icon = Tabler.Outline.TextSize,
        titleRes = Res.string.settings_show_nav_labels,
        searchTitleRes = Res.string.ss_nav_labels_title,
        searchSubtitleRes = Res.string.ss_nav_labels_subtitle,
        keywords = listOf("navigation", "labels", "text", "icons", "bottom bar"),
        route = Route.ThemeSettings(),
        isAdvanced = true,
    )

    /** The enum's core_ui_* faces (the fold: search title = screen title). Content-gated: standard-branch row. */
    val AccentColor = SettingsRow(
        id = "accent_color",
        icon = Tabler.Outline.Palette,
        titleRes = CoreUiRes.string.core_ui_accent_color_title,
        searchSubtitleRes = CoreUiRes.string.core_ui_accent_color_subtitle,
        gate = RowAdmission.ContentGated,
    )

    /** The enum's core_ui_* faces (the fold). Content-gated: standard-branch row. */
    val ColorStyle = SettingsRow(
        id = "color_style",
        icon = Tabler.Outline.Palette,
        titleRes = CoreUiRes.string.core_ui_color_style_title,
        searchSubtitleRes = CoreUiRes.string.core_ui_color_style_subtitle,
        gate = RowAdmission.ContentGated,
    )

    /** Content-gated: the SCHEDULED theme-mode pair rides the mode + advanced. */
    val ScheduledStart = SettingsRow(
        id = "scheduled_start",
        icon = Tabler.Outline.Sunrise,
        titleRes = Res.string.settings_night_starts_at,
        subtitleRes = Res.string.settings_night_starts_at_subtitle,
        searchTitleRes = Res.string.ss_scheduled_start_title,
        searchSubtitleRes = Res.string.ss_scheduled_start_subtitle,
        gate = RowAdmission.ContentGated,
    )

    /** Content-gated: the SCHEDULED theme-mode pair rides the mode + advanced. */
    val ScheduledEnd = SettingsRow(
        id = "scheduled_end",
        icon = Tabler.Outline.Sunset,
        titleRes = Res.string.settings_morning_starts_at,
        subtitleRes = Res.string.settings_morning_starts_at_subtitle,
        searchTitleRes = Res.string.ss_scheduled_end_title,
        searchSubtitleRes = Res.string.ss_scheduled_end_subtitle,
        gate = RowAdmission.ContentGated,
    )

    // ── Navigation-customization group (spec-less residual rows) ────────

    val NavBarCustomization = SettingsRow(
        id = "nav_bar_customization",
        icon = Tabler.Outline.LayoutGrid,
        titleRes = Res.string.settings_nav_bar_title,
        searchTitleRes = Res.string.ss_nav_bar_customization_title,
        searchSubtitleRes = Res.string.ss_nav_bar_customization_subtitle,
        keywords = listOf(
            "navigation", "bar", "items", "bottom", "reorder", "hide", "show", "tabs", "home",
            "library", "search", "live tv", "browse", "shortcuts", "customize",
        ),
        route = Route.NavigationDisplaySettings(),
    )

    /** The search hit restates the row's screen title (the fold: no search title). */
    val NavHideOnScroll = SettingsRow(
        id = "nav_hide_on_scroll",
        icon = Tabler.Outline.EyeOff,
        titleRes = Res.string.settings_nav_hide_on_scroll,
        searchSubtitleRes = Res.string.settings_nav_hide_on_scroll_on,
        keywords = listOf("navigation", "hide", "scroll", "auto hide", "bottom bar", "collapsible"),
        route = Route.NavigationDisplaySettings(),
    )

    // ── Global interface & interaction rows (residual grammar — see the
    //    AppearanceNavigationRows doc). ──────────────────────────────────

    val StartTab = SettingsRow(
        id = "start_tab",
        icon = Tabler.Outline.Compass,
        titleRes = Res.string.settings_start_tab,
        subtitleRes = Res.string.settings_start_tab_subtitle,
        searchTitleRes = Res.string.ss_start_tab_title,
        searchSubtitleRes = Res.string.ss_start_tab_subtitle,
        keywords = listOf("start", "launch", "open", "tab", "destination", "home screen", "startup"),
        route = Route.NavigationDisplaySettings(),
    )

    val TimeUse24h = SettingsRow(
        id = "time_use_24h",
        icon = Tabler.Outline.Clock,
        titleRes = Res.string.settings_time_use_24h,
        subtitleRes = Res.string.settings_time_use_24h_subtitle,
        searchTitleRes = Res.string.ss_time_use_24h_title,
        searchSubtitleRes = Res.string.ss_time_use_24h_subtitle,
    )

    val CardPressAnimations = SettingsRow(
        id = "card_press_animations",
        icon = Tabler.Outline.Wand,
        titleRes = Res.string.settings_card_press_animations,
        subtitleRes = Res.string.settings_card_press_animations_subtitle,
        searchTitleRes = Res.string.ss_card_press_animations_title,
        searchSubtitleRes = Res.string.ss_card_press_animations_subtitle,
    )

    val PullToRefresh = SettingsRow(
        id = "pull_to_refresh_enabled",
        icon = Tabler.Outline.Refresh,
        titleRes = Res.string.settings_pull_to_refresh,
        subtitleRes = Res.string.settings_pull_to_refresh_subtitle,
        searchTitleRes = Res.string.ss_pull_to_refresh_title,
        searchSubtitleRes = Res.string.ss_pull_to_refresh_subtitle,
    )

    // The global-chrome rows (spec-backed in AppearancePreferenceSpecs — the
    // settings faces below mirror the same ids the catalog rows derive from;
    // converted-row grammar: semantics live on the spec, the row carries the
    // presentation faces only).
    val BackdropDim = SettingsRow(
        id = "app_backdrop_dim",
        icon = Tabler.Outline.Contrast,
        titleRes = Res.string.settings_backdrop_dim,
        subtitleRes = Res.string.settings_backdrop_dim_subtitle,
        searchTitleRes = Res.string.ss_app_backdrop_dim_title,
        searchSubtitleRes = Res.string.ss_app_backdrop_dim_subtitle,
    )

    val HapticsIntensity = SettingsRow(
        id = "haptics_intensity",
        icon = Tabler.Outline.Activity,
        titleRes = Res.string.settings_haptics_intensity,
        subtitleRes = Res.string.settings_haptics_intensity_subtitle,
        searchTitleRes = Res.string.ss_haptics_intensity_title,
        searchSubtitleRes = Res.string.ss_haptics_intensity_subtitle,
    )

    val ImageQuality = SettingsRow(
        id = "image_quality_preset",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_image_quality,
        subtitleRes = Res.string.settings_image_quality_subtitle,
        searchTitleRes = Res.string.ss_image_quality_title,
        searchSubtitleRes = Res.string.ss_image_quality_subtitle,
    )

    val ListDensity = SettingsRow(
        id = "app_list_density",
        icon = Tabler.Outline.ListNumbers,
        titleRes = Res.string.settings_list_density,
        subtitleRes = Res.string.settings_list_density_subtitle,
        searchTitleRes = Res.string.ss_app_list_density_title,
        searchSubtitleRes = Res.string.ss_app_list_density_subtitle,
    )

    val PressEffect = SettingsRow(
        id = "app_press_effect",
        icon = Tabler.Outline.HandClick,
        titleRes = Res.string.settings_press_effect,
        subtitleRes = Res.string.settings_press_effect_subtitle,
        searchTitleRes = Res.string.ss_app_press_effect_title,
        searchSubtitleRes = Res.string.ss_app_press_effect_subtitle,
    )

    val FlatCards = SettingsRow(
        id = "app_flat_cards",
        icon = Tabler.Outline.Square,
        titleRes = Res.string.settings_flat_cards,
        subtitleRes = Res.string.settings_flat_cards_subtitle,
        searchTitleRes = Res.string.ss_app_flat_cards_title,
        searchSubtitleRes = Res.string.ss_app_flat_cards_subtitle,
    )

    val Overscroll = SettingsRow(
        id = "app_overscroll_style",
        icon = Tabler.Outline.Bolt,
        titleRes = Res.string.settings_overscroll,
        subtitleRes = Res.string.settings_overscroll_subtitle,
        searchTitleRes = Res.string.ss_app_overscroll_title,
        searchSubtitleRes = Res.string.ss_app_overscroll_subtitle,
    )

    // ── Library & Cards group ───────────────────────────────────────────

    // ── RESIDUAL row (LibraryStore — no spec machinery). ────────────────

    val HideEpisodeThumbnails = SettingsRow(
        id = "hide_episode_thumbnails",
        icon = Tabler.Outline.PhotoOff,
        titleRes = Res.string.settings_hide_episode_thumbnails,
        subtitleRes = Res.string.settings_hide_episode_thumbnails_subtitle,
        searchTitleRes = Res.string.ss_hide_episode_thumbnails_title,
        searchSubtitleRes = Res.string.ss_hide_episode_thumbnails_subtitle,
        keywords = listOf("hide", "episode", "thumbnail", "spoiler", "preview"),
        route = Route.LibraryDisplaySettings(),
        isAdvanced = true,
        gate = RowAdmission.Always,
    )

    // ── RESIDUAL rows (HomeDiscoveryStore — the spec machinery lives in the
    // home domain, and the catalog ids are unique): the card-badge
    // toggles ALSO surfaced here (the rows live in Appearance → Library &
    // Cards; Home Settings' Cards group carries the
    // same prefs — these write the SAME store commands, so the two faces can
    // never disagree). The search hit restates the screen faces (the fold;
    // the `settings_*` keys are the shared home strings, not duplicated
    // copy) and the ids are namespaced so the deep-link highlights THIS
    // group's row, not the home hub's.

    /** Quality badges (4K / HDR / DV / Atmos) on poster + wide cards. Default on. */
    val QualityBadges = SettingsRow(
        id = "appearance_quality_badges",
        icon = Tabler.Outline.Badge4k,
        titleRes = Res.string.settings_show_quality_badges,
        subtitleRes = Res.string.settings_show_quality_badges_subtitle,
        searchSubtitleRes = Res.string.settings_show_quality_badges_subtitle,
        keywords = listOf("quality", "badges", "4k", "hdr", "dolby", "vision", "atmos", "card", "resolution"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    /** "NEW" badges for items added since the last home visit. Default on. */
    val NewBadges = SettingsRow(
        id = "appearance_new_badges",
        icon = Tabler.Outline.Sparkles,
        titleRes = Res.string.settings_show_new_badges,
        subtitleRes = Res.string.settings_show_new_badges_subtitle,
        searchSubtitleRes = Res.string.settings_show_new_badges_subtitle,
        keywords = listOf("new", "badge", "arrivals", "added", "visit", "card", "home"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    // ── RESIDUAL row (LibraryStore — no spec machinery); the search hit restates the screen title (the fold). ──

    val CompactEpisodeList = SettingsRow(
        id = "compact_episode_list",
        icon = Tabler.Outline.List,
        titleRes = Res.string.settings_compact_episode_list,
        subtitleRes = Res.string.settings_compact_episode_list_subtitle,
        searchSubtitleRes = Res.string.settings_compact_episode_list_subtitle,
        keywords = listOf("episode", "list", "compact", "vertical", "layout", "rows", "dense"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    // ── RESIDUAL row (LibraryStore — no spec machinery); renders beside
    // [CompactEpisodeList] — the other episode-row display toggle. ───────

    val ShowEpisodeStreamBadges = SettingsRow(
        id = "show_episode_stream_badges",
        icon = Tabler.Outline.Subtitles,
        titleRes = Res.string.settings_show_episode_stream_badges,
        subtitleRes = Res.string.settings_show_episode_stream_badges_subtitle,
        searchSubtitleRes = Res.string.settings_show_episode_stream_badges_subtitle,
        keywords = listOf("episode", "stream", "badge", "subtitle", "audio", "channels", "language"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    // ── RESIDUAL row (LibraryStore — no spec machinery). ────────────────

    val SkipSpecials = SettingsRow(
        id = "skip_specials",
        icon = Tabler.Outline.PlayerSkipForward,
        titleRes = Res.string.settings_skip_special_episodes,
        subtitleRes = Res.string.settings_skip_special_episodes_subtitle,
        searchTitleRes = Res.string.ss_skip_specials_title,
        searchSubtitleRes = Res.string.ss_skip_specials_subtitle,
        keywords = listOf("skip", "special", "episode", "bonus", "exclude"),
        route = Route.LibraryDisplaySettings(),
        isAdvanced = true,
        gate = RowAdmission.Always,
    )

    // ── RESIDUAL row (LibraryStore — no spec machinery). ────────────────

    val ShowMissingEpisodes = SettingsRow(
        id = "show_missing_episodes",
        icon = Tabler.Outline.Eye,
        titleRes = Res.string.settings_show_missing_episodes,
        subtitleRes = Res.string.settings_show_missing_episodes_subtitle,
        searchSubtitleRes = Res.string.settings_show_missing_episodes_subtitle,
        keywords = listOf("missing", "episode", "unaired", "virtual", "placeholder", "season", "show"),
        route = Route.LibraryDisplaySettings(),
        isAdvanced = true,
        gate = RowAdmission.Always,
    )

    // ── RESIDUAL row (LibraryStore — no spec machinery). ────────────────

    val PreferLogos = SettingsRow(
        id = "prefer_logos",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_prefer_logos,
        subtitleRes = Res.string.settings_prefer_logos_subtitle,
        searchSubtitleRes = Res.string.ss_prefer_logos_subtitle,
        keywords = listOf("logo", "clear logo", "title", "artwork", "image", "banner", "details", "prefer"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    // ── RESIDUAL rows (LibraryStore — no spec machinery): the detail-screen
    // display toggles. The search hit restates each
    // row's screen title/subtitle (the fold: no separate ss_* twins). ─────

    val ShowTagline = SettingsRow(
        id = "show_tagline",
        icon = Tabler.Outline.Quote,
        titleRes = Res.string.settings_show_tagline,
        subtitleRes = Res.string.settings_show_tagline_subtitle,
        searchSubtitleRes = Res.string.settings_show_tagline_subtitle,
        keywords = listOf("tagline", "slogan", "title", "details", "subtitle line"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val PlayThemeMusic = SettingsRow(
        id = "play_theme_music",
        icon = Tabler.Outline.Music,
        titleRes = Res.string.settings_play_theme_music,
        subtitleRes = Res.string.settings_play_theme_music_subtitle,
        searchSubtitleRes = Res.string.settings_play_theme_music_subtitle,
        keywords = listOf("theme", "music", "audio", "background", "series", "details", "play"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowExternalLinks = SettingsRow(
        id = "show_external_links",
        icon = Tabler.Outline.Link,
        titleRes = Res.string.settings_show_external_links,
        subtitleRes = Res.string.settings_show_external_links_subtitle,
        searchSubtitleRes = Res.string.settings_show_external_links_subtitle,
        keywords = listOf("external", "links", "imdb", "tmdb", "provider", "buttons", "details"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowReviews = SettingsRow(
        id = "show_reviews",
        icon = Tabler.Outline.Star,
        titleRes = Res.string.settings_show_reviews,
        subtitleRes = Res.string.settings_show_reviews_subtitle,
        searchSubtitleRes = Res.string.settings_show_reviews_subtitle,
        keywords = listOf("reviews", "ratings", "critic", "audience", "tmdb", "details"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    // Spec-backed (appearance store), gated [RowAdmission.Always] — see
    // [HapticsEnabled]. Renders beside [ShowReviews] — the other details-page
    // ratings/awards display toggle.
    val AwardsBadges = SettingsRow(
        id = "awards_badges",
        icon = Tabler.Outline.Star,
        titleRes = Res.string.settings_awards_badges,
        subtitleRes = Res.string.settings_awards_badges_subtitle,
        searchTitleRes = Res.string.ss_awards_badges_title,
        searchSubtitleRes = Res.string.ss_awards_badges_subtitle,
        gate = RowAdmission.Always,
    )

    val PreferLocalTrailers = SettingsRow(
        id = "prefer_local_trailers",
        icon = Tabler.Outline.Movie,
        titleRes = Res.string.settings_prefer_local_trailers,
        subtitleRes = Res.string.settings_prefer_local_trailers_subtitle,
        searchSubtitleRes = Res.string.settings_prefer_local_trailers_subtitle,
        keywords = listOf("trailer", "local", "server", "youtube", "remote", "details", "play"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val TrailerPreviewOnFocus = SettingsRow(
        id = "trailer_preview_on_focus",
        icon = Tabler.Outline.DeviceTv,
        titleRes = Res.string.settings_trailer_preview_on_focus,
        subtitleRes = Res.string.settings_trailer_preview_on_focus_subtitle,
        searchSubtitleRes = Res.string.settings_trailer_preview_on_focus_subtitle,
        keywords = listOf("trailer", "preview", "focus", "tv", "hero", "backdrop", "autoplay"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowPromotedActionsLandscape = SettingsRow(
        id = "show_promoted_actions_landscape",
        icon = Tabler.Outline.PlayerPlay,
        titleRes = Res.string.settings_show_promoted_actions_landscape,
        subtitleRes = Res.string.settings_show_promoted_actions_landscape_subtitle,
        searchSubtitleRes = Res.string.settings_show_promoted_actions_landscape_subtitle,
        keywords = listOf("promoted", "actions", "landscape", "tv", "rail", "menu", "details"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowDownloadProgress = SettingsRow(
        id = "show_download_progress",
        icon = Tabler.Outline.Download,
        titleRes = Res.string.settings_show_download_progress,
        subtitleRes = Res.string.settings_show_download_progress_subtitle,
        searchSubtitleRes = Res.string.settings_show_download_progress_subtitle,
        keywords = listOf("download", "progress", "episode", "bar", "percent", "offline"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowUpcomingStrip = SettingsRow(
        id = "show_upcoming_strip",
        icon = Tabler.Outline.CalendarEvent,
        titleRes = Res.string.settings_show_upcoming_strip,
        subtitleRes = Res.string.settings_show_upcoming_strip_subtitle,
        searchSubtitleRes = Res.string.settings_show_upcoming_strip_subtitle,
        keywords = listOf("upcoming", "airing", "next", "strip", "series", "air date", "details"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowMoreInCollection = SettingsRow(
        id = "show_more_in_collection",
        icon = Tabler.Outline.Stack2,
        titleRes = Res.string.settings_show_more_in_collection,
        subtitleRes = Res.string.settings_show_more_in_collection_subtitle,
        searchSubtitleRes = Res.string.settings_show_more_in_collection_subtitle,
        keywords = listOf("collection", "franchise", "boxset", "more", "movie", "series", "details"),
        route = Route.LibraryDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowFilmographyRoles = SettingsRow(
        id = "show_filmography_roles",
        icon = Tabler.Outline.Users,
        titleRes = Res.string.settings_show_filmography_roles,
        subtitleRes = Res.string.settings_show_filmography_roles_subtitle,
        searchSubtitleRes = Res.string.settings_show_filmography_roles_subtitle,
        keywords = listOf("filmography", "role", "person", "actor", "cast", "grouping"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowFrequentCostars = SettingsRow(
        id = "show_frequent_costars",
        icon = Tabler.Outline.User,
        titleRes = Res.string.settings_show_frequent_costars,
        subtitleRes = Res.string.settings_show_frequent_costars_subtitle,
        searchSubtitleRes = Res.string.settings_show_frequent_costars_subtitle,
        keywords = listOf("costar", "co-star", "person", "actor", "appears with", "cast"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    // ── RESIDUAL rows (LibraryStore — no spec machinery): the detail-screen
    // QoL knobs. Same fold as the detail toggles above: the search hit
    // restates each row's screen title/subtitle (no ss_* twins). ──────────

    val CastItemSize = SettingsRow(
        id = "detail_cast_item_size",
        icon = Tabler.Outline.Users,
        titleRes = Res.string.settings_cast_item_size,
        subtitleRes = Res.string.settings_cast_item_size_subtitle,
        searchSubtitleRes = Res.string.settings_cast_item_size_subtitle,
        keywords = listOf("cast", "rail", "item", "size", "people", "cards", "density", "details", "crew"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val CastSeeAllLimit = SettingsRow(
        id = "detail_cast_see_all_limit",
        icon = Tabler.Outline.List,
        titleRes = Res.string.settings_cast_see_all_limit,
        subtitleRes = Res.string.settings_cast_see_all_limit_subtitle,
        searchSubtitleRes = Res.string.settings_cast_see_all_limit_subtitle,
        keywords = listOf("cast", "see all", "limit", "threshold", "people", "crew", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val BackdropParallax = SettingsRow(
        id = "detail_backdrop_parallax",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_backdrop_parallax,
        subtitleRes = Res.string.settings_backdrop_parallax_subtitle,
        searchSubtitleRes = Res.string.settings_backdrop_parallax_subtitle,
        keywords = listOf("backdrop", "parallax", "scroll", "hero", "background", "motion", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val OverviewCollapseLines = SettingsRow(
        id = "detail_overview_collapse_lines",
        icon = Tabler.Outline.TextSize,
        titleRes = Res.string.settings_overview_collapse_lines,
        subtitleRes = Res.string.settings_overview_collapse_lines_subtitle,
        searchSubtitleRes = Res.string.settings_overview_collapse_lines_subtitle,
        keywords = listOf("overview", "synopsis", "collapse", "lines", "read more", "description", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val HideWatchedEpisodes = SettingsRow(
        id = "detail_hide_watched_episodes",
        icon = Tabler.Outline.EyeOff,
        titleRes = Res.string.settings_hide_watched_episodes,
        subtitleRes = Res.string.settings_hide_watched_episodes_subtitle,
        searchSubtitleRes = Res.string.settings_hide_watched_episodes_subtitle,
        keywords = listOf("hide", "watched", "played", "episodes", "season", "spoiler", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ConfirmMarkPlayed = SettingsRow(
        id = "detail_confirm_mark_played",
        icon = Tabler.Outline.Eye,
        titleRes = Res.string.settings_confirm_mark_played,
        subtitleRes = Res.string.settings_confirm_mark_played_subtitle,
        searchSubtitleRes = Res.string.settings_confirm_mark_played_subtitle,
        keywords = listOf("confirm", "mark", "played", "watched", "dialog", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowStudioChips = SettingsRow(
        id = "detail_show_studio_chips",
        icon = Tabler.Outline.Building,
        titleRes = Res.string.settings_show_studio_chips,
        subtitleRes = Res.string.settings_show_studio_chips_subtitle,
        searchSubtitleRes = Res.string.settings_show_studio_chips_subtitle,
        keywords = listOf("studio", "chips", "network", "company", "details", "header"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowGenreChips = SettingsRow(
        id = "detail_show_genre_chips",
        icon = Tabler.Outline.Tag,
        titleRes = Res.string.settings_show_genre_chips,
        subtitleRes = Res.string.settings_show_genre_chips_subtitle,
        searchSubtitleRes = Res.string.settings_show_genre_chips_subtitle,
        keywords = listOf("genre", "chips", "categories", "details", "header"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowTagChips = SettingsRow(
        id = "detail_show_tag_chips",
        icon = Tabler.Outline.Tag,
        titleRes = Res.string.settings_show_tag_chips,
        subtitleRes = Res.string.settings_show_tag_chips_subtitle,
        searchSubtitleRes = Res.string.settings_show_tag_chips_subtitle,
        keywords = listOf("tag", "chips", "labels", "details", "header"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val ShowSkipChips = SettingsRow(
        id = "detail_show_skip_chips",
        icon = Tabler.Outline.PlayerSkipForward,
        titleRes = Res.string.settings_show_skip_chips,
        subtitleRes = Res.string.settings_show_skip_chips_subtitle,
        searchSubtitleRes = Res.string.settings_show_skip_chips_subtitle,
        keywords = listOf("skip", "intro", "credits", "chips", "segments", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val SeasonTabsArtwork = SettingsRow(
        id = "detail_season_tabs_artwork",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_season_tabs_artwork,
        subtitleRes = Res.string.settings_season_tabs_artwork_subtitle,
        searchSubtitleRes = Res.string.settings_season_tabs_artwork_subtitle,
        keywords = listOf("season", "tab", "artwork", "poster", "thumbnail", "series", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val PeopleGridDensity = SettingsRow(
        id = "detail_people_grid_density",
        icon = Tabler.Outline.LayoutGrid,
        titleRes = Res.string.settings_people_grid_density,
        subtitleRes = Res.string.settings_people_grid_density_subtitle,
        searchSubtitleRes = Res.string.settings_people_grid_density_subtitle,
        keywords = listOf("cast", "crew", "grid", "density", "person", "cards", "size", "columns"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val ShowTrailerBadges = SettingsRow(
        id = "detail_show_trailer_badges",
        icon = Tabler.Outline.Movie,
        titleRes = Res.string.settings_show_trailer_badges,
        subtitleRes = Res.string.settings_show_trailer_badges_subtitle,
        searchSubtitleRes = Res.string.settings_show_trailer_badges_subtitle,
        keywords = listOf("trailer", "badge", "local", "remote", "source", "video", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val PersistSectionHides = SettingsRow(
        id = "detail_persist_section_hides",
        icon = Tabler.Outline.EyeOff,
        titleRes = Res.string.settings_persist_section_hides,
        subtitleRes = Res.string.settings_persist_section_hides_subtitle,
        searchSubtitleRes = Res.string.settings_persist_section_hides_subtitle,
        keywords = listOf("persist", "hidden", "sections", "eye", "hide", "franchise", "remember", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val SimilarLimit = SettingsRow(
        id = "detail_similar_limit",
        icon = Tabler.Outline.Stack2,
        titleRes = Res.string.settings_similar_limit,
        subtitleRes = Res.string.settings_similar_limit_subtitle,
        searchSubtitleRes = Res.string.settings_similar_limit_subtitle,
        keywords = listOf("similar", "more like this", "limit", "row", "recommendations", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val UpcomingLimit = SettingsRow(
        id = "detail_upcoming_limit",
        icon = Tabler.Outline.CalendarEvent,
        titleRes = Res.string.settings_upcoming_limit,
        subtitleRes = Res.string.settings_upcoming_limit_subtitle,
        searchSubtitleRes = Res.string.settings_upcoming_limit_subtitle,
        keywords = listOf("upcoming", "airing next", "limit", "strip", "episodes", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    // ── RESIDUAL rows (LibraryStore — no spec machinery): the detail-screen
    // QoL knobs, batch 2. Same fold as the batch above: the search hit restates
    // each row's screen title/subtitle (no ss_* twins). ───────────────────

    val SectionOrder = SettingsRow(
        id = "detail_section_order",
        icon = Tabler.Outline.LayoutList,
        titleRes = Res.string.settings_section_order,
        subtitleRes = Res.string.settings_section_order_subtitle,
        searchSubtitleRes = Res.string.settings_section_order_subtitle,
        keywords = listOf("section", "order", "reorder", "layout", "details", "arrange", "move"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val StaggerStyle = SettingsRow(
        id = "detail_stagger_style",
        icon = Tabler.Outline.WaveSine,
        titleRes = Res.string.settings_stagger_style,
        subtitleRes = Res.string.settings_stagger_style_subtitle,
        searchSubtitleRes = Res.string.settings_stagger_style_subtitle,
        keywords = listOf("stagger", "animation", "entrance", "speed", "cascade", "motion", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val BackdropResolution = SettingsRow(
        id = "detail_backdrop_resolution",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_backdrop_resolution,
        subtitleRes = Res.string.settings_backdrop_resolution_subtitle,
        searchSubtitleRes = Res.string.settings_backdrop_resolution_subtitle,
        keywords = listOf("backdrop", "resolution", "decode", "720", "1080", "1440", "quality", "hero", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val ChapterCardSize = SettingsRow(
        id = "detail_chapter_card_size",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_chapter_card_size,
        subtitleRes = Res.string.settings_chapter_card_size_subtitle,
        searchSubtitleRes = Res.string.settings_chapter_card_size_subtitle,
        keywords = listOf("chapter", "card", "size", "thumbnail", "row", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val ReviewsPreviewLines = SettingsRow(
        id = "detail_reviews_preview_lines",
        icon = Tabler.Outline.TextSize,
        titleRes = Res.string.settings_reviews_preview_lines,
        subtitleRes = Res.string.settings_reviews_preview_lines_subtitle,
        searchSubtitleRes = Res.string.settings_reviews_preview_lines_subtitle,
        keywords = listOf("review", "preview", "lines", "text", "critic", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val FilmographySort = SettingsRow(
        id = "detail_filmography_sort",
        icon = Tabler.Outline.SortDescending2,
        titleRes = Res.string.settings_filmography_sort,
        subtitleRes = Res.string.settings_filmography_sort_subtitle,
        searchSubtitleRes = Res.string.settings_filmography_sort_subtitle,
        keywords = listOf("filmography", "sort", "order", "person", "actor", "year", "alphabetical"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val FranchiseBoxLimit = SettingsRow(
        id = "detail_franchise_box_limit",
        icon = Tabler.Outline.Stack2,
        titleRes = Res.string.settings_franchise_box_limit,
        subtitleRes = Res.string.settings_franchise_box_limit_subtitle,
        searchSubtitleRes = Res.string.settings_franchise_box_limit_subtitle,
        keywords = listOf("franchise", "collection", "box", "rows", "limit", "more in", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val FranchiseMemberLimit = SettingsRow(
        id = "detail_franchise_member_limit",
        icon = Tabler.Outline.Stack2,
        titleRes = Res.string.settings_franchise_member_limit,
        subtitleRes = Res.string.settings_franchise_member_limit_subtitle,
        searchSubtitleRes = Res.string.settings_franchise_member_limit_subtitle,
        keywords = listOf("franchise", "collection", "members", "limit", "items", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    val SmartPlayPriority = SettingsRow(
        id = "detail_smart_play_priority",
        icon = Tabler.Outline.PlayerPlay,
        titleRes = Res.string.settings_smart_play_priority,
        subtitleRes = Res.string.settings_smart_play_priority_subtitle,
        searchSubtitleRes = Res.string.settings_smart_play_priority_subtitle,
        keywords = listOf("play", "smart", "resume", "next up", "replay", "priority", "dispatch"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val StreamFallbackLanguage = SettingsRow(
        id = "detail_stream_fallback_language",
        icon = Tabler.Outline.WaveSine,
        titleRes = Res.string.settings_stream_fallback_language,
        subtitleRes = Res.string.settings_stream_fallback_language_subtitle,
        searchSubtitleRes = Res.string.settings_stream_fallback_language_subtitle,
        keywords = listOf("stream", "fallback", "language", "audio", "subtitle", "track", "picker"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val PromotedRailSource = SettingsRow(
        id = "detail_promoted_rail_source",
        icon = Tabler.Outline.PlayerPlay,
        titleRes = Res.string.settings_promoted_rail_source,
        subtitleRes = Res.string.settings_promoted_rail_source_subtitle,
        searchSubtitleRes = Res.string.settings_promoted_rail_source_subtitle,
        keywords = listOf("promoted", "rail", "preset", "landscape", "tv", "menu", "actions", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val Elsewhere = SettingsRow(
        id = "elsewhere_config",
        icon = Tabler.Outline.World,
        titleRes = Res.string.settings_elsewhere_title,
        subtitleRes = Res.string.settings_elsewhere_subtitle,
        searchSubtitleRes = Res.string.settings_elsewhere_subtitle,
        keywords = listOf("elsewhere", "streaming", "providers", "watch", "tmdb", "region", "country", "details"),
        route = Route.DetailDisplaySettings(),
        gate = RowAdmission.Always,
    )

    val EpisodeOverviewPreview = SettingsRow(
        id = "detail_episode_overview_preview",
        icon = Tabler.Outline.TextSize,
        titleRes = Res.string.settings_episode_overview_preview,
        subtitleRes = Res.string.settings_episode_overview_preview_subtitle,
        searchSubtitleRes = Res.string.settings_episode_overview_preview_subtitle,
        keywords = listOf("episode", "overview", "preview", "snippet", "synopsis", "season", "details"),
        route = Route.DetailDisplaySettings(),
        isAdvanced = true,
    )

    /**
     * Spec-backed (appearance store), yet gated [RowAdmission.Always]: the
     * "Library & Cards" group predates and outlives the advanced toggle (the
     * shipped always-on behavior — the language high-contrast shipped quirk),
     * so the row's explicit gate overrides its spec's advanced flag.
     */
    val HapticsEnabled = SettingsRow(
        id = "haptics_enabled",
        icon = Tabler.Outline.DeviceMobileVibration,
        titleRes = Res.string.settings_haptic_feedback,
        subtitleRes = Res.string.settings_haptic_feedback_subtitle,
        searchTitleRes = Res.string.ss_haptics_enabled_title,
        searchSubtitleRes = Res.string.ss_haptics_enabled_subtitle,
        gate = RowAdmission.Always,
    )

    /** Spec-backed (experimental store); [RowAdmission.Always] — see [HapticsEnabled]. */
    val ShowShareMedia = SettingsRow(
        id = "show_share_media",
        icon = Tabler.Outline.Share,
        titleRes = Res.string.settings_show_share_media,
        subtitleRes = Res.string.settings_show_share_media_subtitle,
        searchTitleRes = Res.string.ss_show_share_media_title,
        searchSubtitleRes = Res.string.ss_show_share_media_subtitle,
        gate = RowAdmission.Always,
    )

    /** Spec-backed (experimental store); [RowAdmission.Always] — see [HapticsEnabled]. */
    val HideSearchHistory = SettingsRow(
        id = "hide_search_history",
        icon = Tabler.Outline.EyeOff,
        titleRes = Res.string.settings_hide_search_history,
        subtitleRes = Res.string.settings_hide_search_history_subtitle,
        searchTitleRes = Res.string.ss_hide_search_history_title,
        searchSubtitleRes = Res.string.ss_hide_search_history_subtitle,
        gate = RowAdmission.Always,
    )

    // ── Performance group (advanced-gated) ──────────────────────────────

    /**
     * The master performance row ([PerformanceRows.PerformanceLevel], search
     * id `performance_mode`) lives in the Performance hub's level group now —
     * single group membership; the appearance screen's Performance group
     * renders a quick level picker + a Customize deep-link beside the
     * Reduce Motion row below, but the CATALOG row is the hub's.
     */

    val ReduceMotion = SettingsRow(
        id = "reduce_motion",
        icon = Tabler.Outline.Activity,
        titleRes = Res.string.settings_reduce_motion,
        subtitleRes = Res.string.settings_reduce_motion_subtitle,
        searchTitleRes = Res.string.ss_reduce_motion_title,
        searchSubtitleRes = Res.string.ss_reduce_motion_subtitle,
    )

    // ── Advanced customization group (ADR-0024 amendment; advanced-gated) ──

    val AppearanceCornerRadius = SettingsRow(
        id = "appearance_corner_radius",
        icon = Tabler.Outline.Square,
        titleRes = Res.string.settings_appearance_custom_corner_radius,
        subtitleRes = Res.string.settings_appearance_custom_corner_radius_subtitle,
        searchTitleRes = Res.string.ss_appearance_corner_radius_title,
        searchSubtitleRes = Res.string.ss_appearance_corner_radius_subtitle,
    )

    val AppearanceBorderStyle = SettingsRow(
        id = "appearance_border_style",
        icon = Tabler.Outline.LayoutGrid,
        titleRes = Res.string.settings_appearance_custom_border_style,
        subtitleRes = Res.string.settings_appearance_custom_border_style_subtitle,
        searchTitleRes = Res.string.ss_appearance_border_style_title,
        searchSubtitleRes = Res.string.ss_appearance_border_style_subtitle,
    )

    val AppearancePanelStyle = SettingsRow(
        id = "appearance_panel_style",
        icon = Tabler.Outline.LayoutList,
        titleRes = Res.string.settings_appearance_custom_panel_style,
        subtitleRes = Res.string.settings_appearance_custom_panel_style_subtitle,
        searchTitleRes = Res.string.ss_appearance_panel_style_title,
        searchSubtitleRes = Res.string.ss_appearance_panel_style_subtitle,
    )

    val AppearanceSpacingScale = SettingsRow(
        id = "appearance_spacing_scale",
        icon = Tabler.Outline.Adjustments,
        titleRes = Res.string.settings_appearance_custom_spacing_scale,
        subtitleRes = Res.string.settings_appearance_custom_spacing_scale_subtitle,
        searchTitleRes = Res.string.ss_appearance_spacing_scale_title,
        searchSubtitleRes = Res.string.ss_appearance_spacing_scale_subtitle,
    )

    val AppearanceElevation = SettingsRow(
        id = "appearance_elevation",
        icon = Tabler.Outline.Bolt,
        titleRes = Res.string.settings_appearance_custom_elevation,
        subtitleRes = Res.string.settings_appearance_custom_elevation_subtitle,
        searchTitleRes = Res.string.ss_appearance_elevation_title,
        searchSubtitleRes = Res.string.ss_appearance_elevation_subtitle,
    )

    val AppearanceChipSelection = SettingsRow(
        id = "appearance_chip_selection",
        icon = Tabler.Outline.List,
        titleRes = Res.string.settings_appearance_custom_chip_selection,
        subtitleRes = Res.string.settings_appearance_custom_chip_selection_subtitle,
        searchTitleRes = Res.string.ss_appearance_chip_selection_title,
        searchSubtitleRes = Res.string.ss_appearance_chip_selection_subtitle,
    )

    val AppearanceMotionStyle = SettingsRow(
        id = "appearance_motion_style",
        icon = Tabler.Outline.Activity,
        titleRes = Res.string.settings_appearance_custom_motion_style,
        subtitleRes = Res.string.settings_appearance_custom_motion_style_subtitle,
        searchTitleRes = Res.string.ss_appearance_motion_style_title,
        searchSubtitleRes = Res.string.ss_appearance_motion_style_subtitle,
    )

    val AppearanceMonoValues = SettingsRow(
        id = "appearance_mono_values",
        icon = Tabler.Outline.TextSize,
        titleRes = Res.string.settings_appearance_custom_mono_values,
        subtitleRes = Res.string.settings_appearance_custom_mono_values_subtitle,
        searchTitleRes = Res.string.ss_appearance_mono_values_title,
        searchSubtitleRes = Res.string.ss_appearance_mono_values_subtitle,
    )

    val AppearanceTitleWeight = SettingsRow(
        id = "appearance_title_weight",
        icon = Tabler.Outline.Eye,
        titleRes = Res.string.settings_appearance_custom_title_weight,
        subtitleRes = Res.string.settings_appearance_custom_title_weight_subtitle,
        searchTitleRes = Res.string.ss_appearance_title_weight_title,
        searchSubtitleRes = Res.string.ss_appearance_title_weight_subtitle,
    )

    val AppearancePrimaryFill = SettingsRow(
        id = "appearance_primary_fill",
        icon = Tabler.Outline.PlayerPlay,
        titleRes = Res.string.settings_appearance_custom_primary_fill,
        subtitleRes = Res.string.settings_appearance_custom_primary_fill_subtitle,
        searchTitleRes = Res.string.ss_appearance_primary_fill_title,
        searchSubtitleRes = Res.string.ss_appearance_primary_fill_subtitle,
    )

    // ── Eye Care group (advanced-gated) ─────────────────────────────────

    val BlueLightFilter = SettingsRow(
        id = "blue_light_filter",
        icon = Tabler.Outline.Moon,
        titleRes = Res.string.settings_blue_light_filter,
        subtitleRes = Res.string.settings_blue_light_filter_subtitle,
        searchTitleRes = Res.string.ss_blue_light_filter_title,
        searchSubtitleRes = Res.string.ss_blue_light_filter_subtitle,
    )

    val BlueLightStrength = SettingsRow(
        id = "blue_light_strength",
        icon = Tabler.Outline.Adjustments,
        titleRes = Res.string.settings_blue_light_filter_strength,
        subtitleRes = Res.string.settings_blue_light_filter_strength_subtitle,
        searchTitleRes = Res.string.ss_blue_light_strength_title,
        searchSubtitleRes = Res.string.ss_blue_light_strength_subtitle,
    )

    // ── Newsletter group (advanced-gated, spec-less residual rows) ──────

    val NewsletterEnabled = SettingsRow(
        id = "newsletter_enabled",
        icon = Tabler.Outline.Mail,
        titleRes = Res.string.settings_enable_newsletter,
        subtitleRes = Res.string.settings_enable_newsletter_subtitle,
        searchTitleRes = Res.string.ss_newsletter_enabled_title,
        searchSubtitleRes = Res.string.ss_newsletter_enabled_subtitle,
        keywords = listOf("newsletter", "digest", "email", "periodic", "report"),
        route = Route.AppearanceSettings(),
        isAdvanced = true,
    )

    val NewsletterDeliveryDay = SettingsRow(
        id = "newsletter_delivery_day",
        icon = Tabler.Outline.Calendar,
        titleRes = Res.string.settings_newsletter_delivery_day,
        subtitleRes = Res.string.settings_newsletter_delivery_day_subtitle,
        searchTitleRes = Res.string.ss_newsletter_delivery_day_title,
        searchSubtitleRes = Res.string.ss_newsletter_delivery_day_subtitle,
        keywords = listOf("newsletter", "delivery", "day", "schedule", "weekday", "send"),
        route = Route.AppearanceSettings(),
        isAdvanced = true,
    )

    /**
     * No screen title: the declared row renders as the runtime-reorderable
     * per-section rows (the media-segment enum-driven shape), titled by
     * `NewsletterSectionType.labelRes`.
     */
    val NewsletterSections = SettingsRow(
        id = "newsletter_sections",
        icon = Tabler.Outline.Mail,
        searchTitleRes = Res.string.settings_newsletter_config,
        searchSubtitleRes = Res.string.ss_newsletter_sections_subtitle,
        keywords = listOf(
            "newsletter", "sections", "recently added", "activity log", "library stats",
            "continue watching", "next up", "curated picks", "content", "digest",
        ),
        route = Route.AppearanceSettings(),
        isAdvanced = true,
    )

    // ── The appearance hub's composite entrance rows (ADR-0017) ──────────
    // One residual launcher row per leaf: the row renders on the hub screen
    // and deep-links the leaf route it opens (the playback hub's
    // entrance-row shape — the route lives on the row). The on-screen
    // subtitle is the leaf's live summary (appearanceThemeSummaryParts and
    // siblings, wired at the hub screen); the static subtitleRes here stays
    // the declaration's fallback face and the search face. The order
    // here IS the hub's entrance order.

    /** Theme & display — the theme/accessibility leaf ([Route.ThemeSettings]). */
    val ThemeEntrance = SettingsRow(
        id = "appearance_theme",
        icon = Tabler.Outline.Palette,
        titleRes = Res.string.settings_appearance_entry_theme,
        subtitleRes = Res.string.settings_appearance_entry_theme_subtitle,
        searchSubtitleRes = Res.string.settings_appearance_entry_theme_subtitle,
        keywords = listOf("appearance", "theme", "display", "colors", "accent", "accessibility", "eye care", "motion"),
        route = Route.ThemeSettings(),
    )

    /** Library views — the library/card browsing leaf ([Route.LibraryDisplaySettings]). */
    val LibraryViewsEntrance = SettingsRow(
        id = "appearance_library_views",
        icon = Tabler.Outline.LayoutGrid,
        titleRes = Res.string.settings_appearance_entry_library_views,
        subtitleRes = Res.string.settings_appearance_entry_library_views_subtitle,
        searchSubtitleRes = Res.string.settings_appearance_entry_library_views_subtitle,
        keywords = listOf("appearance", "library", "cards", "badges", "episodes", "browsing", "display"),
        route = Route.LibraryDisplaySettings(),
    )

    /** Poster & Media Tags — the extended poster-tags studio leaf ([Route.MediaTagSettings]). */
    val MediaTagsEntrance = SettingsRow(
        id = "appearance_media_tags",
        icon = Tabler.Outline.Tag,
        titleRes = Res.string.settings_appearance_entry_media_tags,
        subtitleRes = Res.string.settings_appearance_entry_media_tags_subtitle,
        searchSubtitleRes = Res.string.settings_appearance_entry_media_tags_subtitle,
        keywords = listOf("appearance", "tags", "badges", "poster", "quality", "ratings", "media tags", "overlays"),
        route = Route.MediaTagSettings(),
    )

    /** Detail screen — the media-detail presentation leaf ([Route.DetailDisplaySettings]). */
    val DetailDisplayEntrance = SettingsRow(
        id = "appearance_detail_screen",
        icon = Tabler.Outline.Photo,
        titleRes = Res.string.settings_appearance_entry_detail,
        subtitleRes = Res.string.settings_appearance_entry_detail_subtitle,
        searchSubtitleRes = Res.string.settings_appearance_entry_detail_subtitle,
        keywords = listOf("appearance", "detail", "cast", "chips", "sections", "layout", "density"),
        route = Route.DetailDisplaySettings(),
    )

    /** Navigation & haptics — the app-chrome leaf ([Route.NavigationDisplaySettings]). */
    val NavigationEntrance = SettingsRow(
        id = "appearance_navigation",
        icon = Tabler.Outline.Menu2,
        titleRes = Res.string.settings_appearance_entry_navigation,
        subtitleRes = Res.string.settings_appearance_entry_navigation_subtitle,
        searchSubtitleRes = Res.string.settings_appearance_entry_navigation_subtitle,
        keywords = listOf("appearance", "navigation", "bottom bar", "haptics", "density", "interaction"),
        route = Route.NavigationDisplaySettings(),
    )

    /**
     * Every fused appearance row. A computed
     * accessor (not an initializer): the group row lists are top-level vals
     * declared later in this file, and an eager field would turn the
     * object↔file-facade initialization order into a cycle.
     */
    val all: List<SettingsRow>
        get() = AppearanceHubRows + AppearanceThemeRows + AppearanceNavigationRows +
            AppearanceLibraryViewsRows + AppearanceDetailRows + AppearanceDetailTuningRows +
            AppearancePerformanceRows + AppearanceEyeCareRows + AppearanceNewsletterRows +
            AppearanceCustomizationRows
}

// ═══════════════════════════════════════════════════════════════════════
// The spec-derived derivation inputs: the appearance domain's searchable
// semantics live on the datastore-side spec declarations — this domain's own
// ([AppearancePreferenceSpecs], whose rows carry the per-leaf route kinds
// ADR-0017's split introduced) plus the cross-domain knobs the library-views
// leaf renders (the experimental share-media / hide-search-history toggles).
// The row lists below are the ordered spine — presentation faces, catalog
// order, gates. (The home-discovery watch-state quartet lives in the home
// cards group.)
// ═══════════════════════════════════════════════════════════════════════

/**
 * The domain's route-kind map (ADR-0017's appearance split): every spec route
 * kind an appearance row's search face can carry binds its leaf `Route` — the
 * kind names the leaf the row's group renders on ([Route.AppearanceSettings]
 * itself is the hub and carries no spec rows; the hub's entrance rows are
 * residuals with hand routes, and the newsletter advanced group's residuals
 * keep hand routes to the hub).
 */
private val searchRoutes: Map<String, Route> = mapOf(
    AppearancePreferenceSpecs.ROUTE_THEME_SETTINGS to Route.ThemeSettings(),
    AppearancePreferenceSpecs.ROUTE_LIBRARY_DISPLAY_SETTINGS to Route.LibraryDisplaySettings(),
    AppearancePreferenceSpecs.ROUTE_MEDIA_TAG_SETTINGS to Route.MediaTagSettings(),
    AppearancePreferenceSpecs.ROUTE_DETAIL_DISPLAY_SETTINGS to Route.DetailDisplaySettings(),
    AppearancePreferenceSpecs.ROUTE_NAVIGATION_DISPLAY_SETTINGS to Route.NavigationDisplaySettings(),
)

private val appearanceSpecEntries: List<PreferenceSearchSpec> =
    AppearancePreferenceSpecs.searchEntries +
        ExperimentalPreferenceSpecs.appearanceSearchEntries

private val appearanceCategory = CoreUiRes.string.ss_cat_appearance

/**
 * The hub's four entrance rows, in hub order (the [AppearanceRows] entrance
 * declarations' order) — the [Route.AppearanceSettings] hub's whole entrance
 * group.
 */
internal val AppearanceHubRows: List<SettingsRow> = listOf(
    AppearanceRows.ThemeEntrance,
    AppearanceRows.LibraryViewsEntrance,
    AppearanceRows.MediaTagsEntrance,
    AppearanceRows.DetailDisplayEntrance,
    AppearanceRows.NavigationEntrance,
)

/** The theme group's 24 rows, in catalog order (= the spec declarations' order). */
internal val AppearanceThemeRows: List<SettingsRow> = listOf(
    AppearanceRows.DateFormat,
    AppearanceRows.FontScale,
    AppearanceRows.ColorBlindMode,
    AppearanceRows.HandMode,
    AppearanceRows.ThemeScheduler,
    AppearanceRows.ThemeMode,
    AppearanceRows.ThemeStyle,
    AppearanceRows.StyleAccent,
    AppearanceRows.DynamicTheming,
    AppearanceRows.OledMode,
    AppearanceRows.ColoredRatings,
    AppearanceRows.DailyThemeRotation,
    AppearanceRows.IconStyle,
    AppearanceRows.Contrast,
    AppearanceRows.LibraryViewMode,
    AppearanceRows.LayoutMode,
    AppearanceRows.ScreenFit,
    AppearanceRows.TvUiScale,
    AppearanceRows.ThemeMusic,
    AppearanceRows.NavLabels,
    AppearanceRows.AccentColor,
    AppearanceRows.ColorStyle,
    AppearanceRows.ScheduledStart,
    AppearanceRows.ScheduledEnd,
)

// ── The theme group's exception sets ─────────────────────────────────────
// The rows the strict admission count ([RowAdmission.ContentGated] — counted
// by no total, the screens add their terms explicitly) and the form-factor
// fork keep out of the derived total, named where the rows are declared so
// the contract tests' count arithmetic derives from these lists instead of
// restating hand-counted literals.

/**
 * The content-gated rows: their emission rides theme state the admission
 * flags vocabulary does not carry (the per-variant accent support, the
 * standard-vs-themed branch, the Android-12 dynamic-color capability, the
 * active-dark + OLED allowance, the SCHEDULED theme mode) — the screens add
 * the rows' content terms explicitly ([appearanceThemeScreenRowTotal]).
 */
internal val AppearanceThemeContentGatedRows: List<SettingsRow> = listOf(
    AppearanceRows.StyleAccent,
    AppearanceRows.DynamicTheming,
    AppearanceRows.OledMode,
    AppearanceRows.AccentColor,
    AppearanceRows.ColorStyle,
    AppearanceRows.ScheduledStart,
    AppearanceRows.ScheduledEnd,
)

/**
 * The highlight-alias row: theme_scheduler's screen face IS the theme_mode
 * row ([THEME_HIGHLIGHT_IDS]) — ContentGated and counted by no total (the
 * shipped quirk shape).
 */
internal val AppearanceThemeHighlightAliasRows: List<SettingsRow> = listOf(
    AppearanceRows.ThemeScheduler,
)

/** The TV-only always-visible pair — [AppearanceRows.LayoutMode]'s form-factor twins ([RowAdmission.Tv]). */
internal val AppearanceThemeTvOnlyRows: List<SettingsRow> = listOf(
    AppearanceRows.ScreenFit,
    AppearanceRows.TvUiScale,
)

/** The SCHEDULED theme-mode start/end pair (content-gated behind the mode + advanced). */
internal val AppearanceThemeScheduledPairRows: List<SettingsRow> = listOf(
    AppearanceRows.ScheduledStart,
    AppearanceRows.ScheduledEnd,
)

/** The standard-variant branch pair — the content term the screen adds for [ThemeVariant.STANDARD]. */
internal val AppearanceThemeStandardBranchRows: List<SettingsRow> = listOf(
    AppearanceRows.AccentColor,
    AppearanceRows.ColorStyle,
)

/**
 * The navigation-customization group's rows — HAND-MAINTAINED residuals: the
 * navigation knobs live in the spec-less NavigationStore until it migrates.
 * The four global interface/interaction rows (start tab, 24h clock, card
 * press animation, pull-to-refresh) ride the same residual grammar — their
 * specs exist in the appearance/navigation domains, but this group's residual
 * rows carry hand search faces. The pass-2 global-chrome seven (backdrop
 * dim, haptics intensity, image quality, list density, press effect, flat
 * cards, overscroll) are spec-backed converted rows — semantics on
 * [AppearancePreferenceSpecs], presentation on the rows.
 */
internal val AppearanceNavigationRows: List<SettingsRow> = listOf(
    AppearanceRows.NavBarCustomization,
    AppearanceRows.NavHideOnScroll,
    AppearanceRows.StartTab,
    AppearanceRows.TimeUse24h,
    AppearanceRows.CardPressAnimations,
    AppearanceRows.PullToRefresh,
    AppearanceRows.BackdropDim,
    AppearanceRows.HapticsIntensity,
    AppearanceRows.ImageQuality,
    AppearanceRows.ListDensity,
    AppearanceRows.PressEffect,
    AppearanceRows.FlatCards,
    AppearanceRows.Overscroll,
)

/**
 * The "Library views" leaf's rows (ADR-0017's split of the former "Library &
 * Cards" group): the library/card browsing toggles — episode lists, the card
 * badges, the display toggles, the appearance haptics toggle and the
 * experimental share-media / hide-search-history toggles (spec-backed) — in
 * the former group's relative order. (The detail-screen rows moved to
 * [AppearanceDetailRows]; the home-discovery watch-state quartet lives in the
 * home cards group.)
 */
internal val AppearanceLibraryViewsRows: List<SettingsRow> = listOf(
    AppearanceRows.HideEpisodeThumbnails,
    AppearanceRows.QualityBadges,
    AppearanceRows.NewBadges,
    AppearanceRows.CompactEpisodeList,
    AppearanceRows.ShowEpisodeStreamBadges,
    AppearanceRows.SkipSpecials,
    AppearanceRows.ShowMissingEpisodes,
    AppearanceRows.PreferLogos,
    AppearanceRows.ShowTagline,
    AppearanceRows.PlayThemeMusic,
    AppearanceRows.HapticsEnabled,
    AppearanceRows.ShowShareMedia,
    AppearanceRows.ShowExternalLinks,
    AppearanceRows.ShowReviews,
    AppearanceRows.AwardsBadges,
    AppearanceRows.PreferLocalTrailers,
    AppearanceRows.TrailerPreviewOnFocus,
    AppearanceRows.ShowPromotedActionsLandscape,
    AppearanceRows.ShowDownloadProgress,
    AppearanceRows.ShowUpcomingStrip,
    AppearanceRows.ShowMoreInCollection,
    AppearanceRows.HideSearchHistory,
)

/**
 * The "Detail screen" leaf's visible rows (ADR-0017's split of the former
 * "Library & Cards" group, narrowed by the phase-5 reclassification): the
 * detail_* behavior/display toggles plus the filmography pair and the
 * section-order editor — everything a mainstream reader touches. The
 * density/limit fine-tuning moved to [AppearanceDetailTuningRows]. The
 * `detail_section_order` header row renders with its reorderable editor rows
 * ([DETAIL_SECTION_ORDER_EDITOR_ROWS], screen-local admissions).
 */
internal val AppearanceDetailRows: List<SettingsRow> = listOf(
    AppearanceRows.ShowFilmographyRoles,
    AppearanceRows.ShowFrequentCostars,
    AppearanceRows.BackdropParallax,
    AppearanceRows.OverviewCollapseLines,
    AppearanceRows.HideWatchedEpisodes,
    AppearanceRows.ConfirmMarkPlayed,
    AppearanceRows.ShowStudioChips,
    AppearanceRows.ShowGenreChips,
    AppearanceRows.ShowTagChips,
    AppearanceRows.ShowSkipChips,
    AppearanceRows.SeasonTabsArtwork,
    AppearanceRows.ShowTrailerBadges,
    AppearanceRows.PersistSectionHides,
    // The detail QoL knobs, batch 2.
    AppearanceRows.SectionOrder,
    AppearanceRows.SmartPlayPriority,
    AppearanceRows.StreamFallbackLanguage,
    AppearanceRows.PromotedRailSource,
    AppearanceRows.Elsewhere,
)

/**
 * The Detail screen leaf's advanced-gated "Density & limits" group (the
 * phase-5 reclassification, ADR-0017 decision 6): the tuning-shaped detail
 * rows — the cast/crew geometry pair, the grid density, the rail/row limits,
 * the decode resolution, the chapter card size, the reviews preview lines,
 * the filmography sort, the franchise limits, the stagger cascade and the
 * episode-overview preview length — moved off the visible group verbatim,
 * whole-group behind the advanced toggle (the trailing-expert-group shape of
 * the Theme leaf). The rows keep their leaf routes and relative catalog
 * order; their residual `isAdvanced` flags make the search hits auto-arm
 * the gate.
 */
internal val AppearanceDetailTuningRows: List<SettingsRow> = listOf(
    AppearanceRows.CastItemSize,
    AppearanceRows.CastSeeAllLimit,
    AppearanceRows.PeopleGridDensity,
    AppearanceRows.SimilarLimit,
    AppearanceRows.UpcomingLimit,
    AppearanceRows.StaggerStyle,
    AppearanceRows.BackdropResolution,
    AppearanceRows.ChapterCardSize,
    AppearanceRows.ReviewsPreviewLines,
    AppearanceRows.FilmographySort,
    AppearanceRows.FranchiseBoxLimit,
    AppearanceRows.FranchiseMemberLimit,
    AppearanceRows.EpisodeOverviewPreview,
)

/**
 * The advanced-gated "Performance" group's rows — the Reduce Motion toggle
 * (spec-backed). The master performance row lives in the Performance hub's
 * level group ([PerformanceLevelRows]); the appearance screen's group body
 * adds its quick level picker + Customize deep-link as screen-local rows
 * beside this one.
 */
internal val AppearancePerformanceRows: List<SettingsRow> = listOf(
    AppearanceRows.ReduceMotion,
)

/** The advanced-gated "Eye Care" group's rows (both spec-backed). */
internal val AppearanceEyeCareRows: List<SettingsRow> = listOf(
    AppearanceRows.BlueLightFilter,
    AppearanceRows.BlueLightStrength,
)

/** The advanced-gated "Newsletter" group's rows — spec-less residuals. */
internal val AppearanceNewsletterRows: List<SettingsRow> = listOf(
    AppearanceRows.NewsletterEnabled,
    AppearanceRows.NewsletterDeliveryDay,
    AppearanceRows.NewsletterSections,
)

/**
 * The newsletter_sections declared row renders as the runtime-reorderable
 * enum rows the screen counts explicitly — the strict count's minus-one.
 */
internal val AppearanceNewsletterRuntimeReorderableRows: List<SettingsRow> = listOf(
    AppearanceRows.NewsletterSections,
)

/**
 * The appearance domain's screen groups (ADR-0017's hub + four leaves) —
 * items AND per-row admissions derive from the row lists above in one act
 * ([List.asRowGroup]), so the declaration is the single home of the groups'
 * order, faces and gates. The hub's entrance group and the newsletter group
 * are all-residual (`emptyList()` spec entries); the leaf groups join their
 * spec-backed rows' entries. Aggregated in [SettingsSearchCatalog] (via
 * [SettingsScreenGroups]); the projection is fail-fast at init on any row↔spec
 * drift.
 */
internal val AppearanceHubGroup =
    AppearanceHubRows.asRowGroup("appearance.hub", emptyList(), searchRoutes, appearanceCategory)

internal val AppearanceThemeGroup =
    AppearanceThemeRows.asRowGroup("appearance.theme", specEntriesFor(AppearanceThemeRows, appearanceSpecEntries), searchRoutes, appearanceCategory)

internal val AppearanceNavigationGroup =
    AppearanceNavigationRows.asRowGroup("appearance.navigation", specEntriesFor(AppearanceNavigationRows, appearanceSpecEntries), searchRoutes, appearanceCategory)

internal val AppearanceLibraryViewsGroup =
    AppearanceLibraryViewsRows.asRowGroup("appearance.libraryViews", specEntriesFor(AppearanceLibraryViewsRows, appearanceSpecEntries), searchRoutes, appearanceCategory)

internal val AppearanceDetailGroup =
    AppearanceDetailRows.asRowGroup("appearance.detail", specEntriesFor(AppearanceDetailRows, appearanceSpecEntries), searchRoutes, appearanceCategory)

/** The Detail leaf's advanced "Density & limits" group WITH its searchable card face (the group-card hit lands on the first member row). */
internal val AppearanceDetailTuningGroup =
    AppearanceDetailTuningRows.asRowGroup(
        "appearance.detailTuning",
        specEntriesFor(AppearanceDetailTuningRows, appearanceSpecEntries),
        searchRoutes,
        appearanceCategory,
        cardTitleRes = Res.string.settings_appearance_detail_tuning,
        cardSubtitleRes = Res.string.settings_appearance_entry_detail,
        cardKeywords = listOf("density", "limits", "grid", "cast", "rail", "stagger", "franchise"),
    )

internal val AppearancePerformanceGroup =
    AppearancePerformanceRows.asRowGroup("appearance.performance", specEntriesFor(AppearancePerformanceRows, appearanceSpecEntries), searchRoutes, appearanceCategory)

internal val AppearanceEyeCareGroup =
    AppearanceEyeCareRows.asRowGroup("appearance.eyeCare", specEntriesFor(AppearanceEyeCareRows, appearanceSpecEntries), searchRoutes, appearanceCategory)

/** The advanced-gated "Advanced customization" group's rows (all ten spec-backed). */
internal val AppearanceCustomizationRows: List<SettingsRow> = listOf(
    AppearanceRows.AppearanceCornerRadius,
    AppearanceRows.AppearanceBorderStyle,
    AppearanceRows.AppearancePanelStyle,
    AppearanceRows.AppearanceSpacingScale,
    AppearanceRows.AppearanceElevation,
    AppearanceRows.AppearanceChipSelection,
    AppearanceRows.AppearanceMotionStyle,
    AppearanceRows.AppearanceMonoValues,
    AppearanceRows.AppearanceTitleWeight,
    AppearanceRows.AppearancePrimaryFill,
)

internal val AppearanceCustomizationGroup = AppearanceCustomizationRows.asRowGroup(
    "appearance.customization",
    specEntriesFor(AppearanceCustomizationRows, appearanceSpecEntries),
    searchRoutes,
    appearanceCategory,
)

/** The hub's advanced Newsletter group WITH its searchable card face (the declared hub exception's card — the group-card hit lands on the first member row). */
internal val AppearanceNewsletterGroup =
    AppearanceNewsletterRows.asRowGroup(
        "appearance.newsletter",
        emptyList(),
        searchRoutes,
        appearanceCategory,
        cardTitleRes = Res.string.settings_newsletter_config,
        cardSubtitleRes = Res.string.settings_appearance_title,
        cardKeywords = listOf("newsletter", "digest", "email", "sections", "delivery", "layout"),
    )

// The catalog projections, kept as named vals — the search/catalog-order pins
// (SpecDerivedSearchItemsTest, SettingsSearchCatalogTest) read these lists.

/** The catalog projection of the hub's entrance group. */
internal val AppearanceHubSearchItems: List<SettingsSearchItem> = AppearanceHubGroup.items

/** The catalog projection of the theme group. */
internal val AppearanceThemeSearchItems: List<SettingsSearchItem> = AppearanceThemeGroup.items

/** The catalog projection of the navigation-customization group. */
internal val AppearanceNavigationSearchItems: List<SettingsSearchItem> = AppearanceNavigationGroup.items

/** The catalog projection of the "Library views" group. */
internal val AppearanceLibraryViewsSearchItems: List<SettingsSearchItem> = AppearanceLibraryViewsGroup.items

/** The catalog projection of the "Detail screen" group. */
internal val AppearanceDetailSearchItems: List<SettingsSearchItem> = AppearanceDetailGroup.items

/** The catalog projection of the Detail leaf's advanced "Density & limits" group. */
internal val AppearanceDetailTuningSearchItems: List<SettingsSearchItem> = AppearanceDetailTuningGroup.items

/** The catalog projection of the performance group. */
internal val AppearancePerformanceSearchItems: List<SettingsSearchItem> = AppearancePerformanceGroup.items

/** The catalog projection of the eye-care group. */
internal val AppearanceEyeCareSearchItems: List<SettingsSearchItem> = AppearanceEyeCareGroup.items

/** The catalog projection of the advanced customization group. */
internal val AppearanceCustomizationSearchItems: List<SettingsSearchItem> = AppearanceCustomizationGroup.items

/** The catalog projection of the newsletter group. */
internal val AppearanceNewsletterSearchItems: List<SettingsSearchItem> = AppearanceNewsletterGroup.items

// ── The domain's root-screen entrance declaration ────────────────────────

/**
 * The appearance domain's root-screen entrance — the ONE ordered declaration
 * that drives BOTH the settings root's `item_appearance` section emission
 * (icon/title/route id) and its entrance-step index (the [section] entry
 * spliced into [SETTINGS_ENTRANCE_SECTIONS] at this domain's render
 * position). A hand-written pair — the literal entry in the sections list
 * plus the hand-written call site — could drift only by failing the
 * SettingsEntranceStepsTest pins; the declaration-driven shape cannot drift
 * at all (both faces read this object). The per-domain shape: each
 * domain declares one of these, splices [section] into the list,
 * consumes the faces at the call site, and adds its key to the guard test's
 * converted set (the regex scanner cannot see declaration-driven call sites).
 */
internal val AppearanceEntrance = SettingsEntranceSectionRow(
    key = "item_appearance",
    rowId = "appearance",
    icon = Tabler.Outline.Palette,
    titleRes = Res.string.settings_appearance,
)

// ── The appearance hub's entrance summaries (ADR-0017 decision 3) ───────
// The hub's four entrance rows' live subtitles. Pure folds over
// [AppearanceScreenPreferences] (the `appearanceScreenPreferences` projection
// — the same slice the hub and its leaves read), emitting
// [SettingsSummaryPart]s the hub screen resolves at composition. Pinned by
// SettingsSummariesTest (exact verdicts). The detail fold NEVER names the
// tuning values — the leaf's 13 tuning rows are slot-gated behind the
// advanced toggle, so presenting them as if visible would lie.

/**
 * Theme & display — the theme mode's localized picker label (the concise
 * "Scheduled" face, not the picker subtitle's hour range), the color variant
 * off Standard, and the OLED marker while on.
 */
internal fun appearanceThemeSummaryParts(preferences: AppearanceScreenPreferences): List<SettingsSummaryPart> = buildList {
    add(
        SettingsSummaryPart.Token(
            when (preferences.themeMode) {
                ThemeMode.SYSTEM -> Res.string.settings_theme_follow_system
                ThemeMode.LIGHT -> Res.string.settings_theme_always_light
                ThemeMode.DARK -> Res.string.settings_theme_always_dark
                ThemeMode.SCHEDULED -> Res.string.settings_theme_scheduled_label
            },
        ),
    )
    val variant = ThemeVariant.fromId(preferences.themeVariant)
    if (variant != ThemeVariant.STANDARD) {
        add(SettingsSummaryPart.Literal(variant.displayName))
    }
    if (preferences.oledMode) add(SettingsSummaryPart.Token(Res.string.settings_oled_token))
}

/**
 * Library views — the card-badge deviations off the shipped on-state; at the
 * defaults the entrance's static subtitle carries.
 */
/** Media tags — the static subtitle carries (the config lives on the leaf's own slice). */
internal fun appearanceMediaTagsSummaryParts(): List<SettingsSummaryPart> = listOf(
    SettingsSummaryPart.Token(Res.string.settings_appearance_entry_media_tags_subtitle),
)

internal fun appearanceLibraryViewsSummaryParts(preferences: AppearanceScreenPreferences): List<SettingsSummaryPart> = buildList {
    if (!preferences.showQualityBadges) {
        add(SettingsSummaryPart.Token(Res.string.settings_sum_quality_badges_off))
    }
    if (!preferences.showNewBadges) {
        add(SettingsSummaryPart.Token(Res.string.settings_sum_new_badges_off))
    }
    if (isEmpty()) add(SettingsSummaryPart.Token(Res.string.settings_appearance_entry_library_views_subtitle))
}

/**
 * Detail screen — the two always-visible behavior toggles' on-state (hide
 * watched, confirm mark-played); at the defaults the static subtitle carries.
 * The leaf's tuning rows are slot-gated advanced content — never named here.
 */
internal fun appearanceDetailSummaryParts(preferences: AppearanceScreenPreferences): List<SettingsSummaryPart> = buildList {
    if (preferences.hideWatchedEpisodes) {
        add(SettingsSummaryPart.Token(Res.string.settings_sum_detail_hide_watched))
    }
    if (preferences.confirmMarkPlayed) {
        add(SettingsSummaryPart.Token(Res.string.settings_sum_detail_confirm_played))
    }
    if (isEmpty()) add(SettingsSummaryPart.Token(Res.string.settings_appearance_entry_detail_subtitle))
}

/**
 * Navigation & haptics — the leaf's hide-on-scroll posture (the one state the
 * navigation-customization group's subtitle leads with). Reads only controls
 * the Navigation Display leaf renders: the nav-bar label style lives on the
 * Theme leaf and the haptics toggle on Library views, so naming them here
 * would summarize sibling screens.
 */
internal fun appearanceNavigationSummaryParts(preferences: NavigationCustomizationPreferences): List<SettingsSummaryPart> =
    listOf(
        SettingsSummaryPart.Token(
            if (preferences.hideBottomNavOnScroll) Res.string.settings_nav_auto_hide else Res.string.settings_nav_pinned,
        ),
    )

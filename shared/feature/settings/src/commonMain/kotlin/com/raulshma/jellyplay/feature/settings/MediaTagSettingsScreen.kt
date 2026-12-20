package com.raulshma.jellyplay.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.DeviceTv
import com.composables.icons.tabler.outline.Movie
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.Tag
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.model.MdbListScaleMode
import com.raulshma.jellyplay.core.model.MediaCardSurface
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaTagAggregation
import com.raulshma.jellyplay.core.model.MediaTagAnchor
import com.raulshma.jellyplay.core.model.MediaTagConditionalRule
import com.raulshma.jellyplay.core.model.MediaTagConfig
import com.raulshma.jellyplay.core.model.MediaTagDensity
import com.raulshma.jellyplay.core.model.MediaTagDistinctMode
import com.raulshma.jellyplay.core.model.MediaTagLayout
import com.raulshma.jellyplay.core.model.MediaTagMinResolution
import com.raulshma.jellyplay.core.model.MediaTagPreset
import com.raulshma.jellyplay.core.model.MediaTagSpacing
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.TagLogo
import com.raulshma.jellyplay.core.model.TagNamedRating
import com.raulshma.jellyplay.core.model.TagStreamFacts
import com.raulshma.jellyplay.core.model.effectiveFor
import com.raulshma.jellyplay.core.model.extractLookLayout
import com.raulshma.jellyplay.core.model.localMediaTagEntry
import com.raulshma.jellyplay.core.model.mediaTagKey
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.LocalMediaTags
import com.raulshma.jellyplay.core.ui.components.MediaTagHostState
import com.raulshma.jellyplay.core.ui.components.SettingToggleItem
import com.raulshma.jellyplay.core.ui.components.cards.MediaTagOverlay
import com.raulshma.jellyplay.core.ui.components.cards.mediaTagLayoutFor
import com.raulshma.jellyplay.core.ui.components.cards.mediaTagOverlayPlacement
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_appearance_entry_media_tags
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_agg_best
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_agg_latest
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_agg_mixed
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_agg_representative
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_agg_shared
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_aggregation
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_bottom_center
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_bottom_end
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_bottom_start
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_center
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_center_end
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_center_start
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_top_center
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_top_end
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_anchor_top_start
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_apply_import
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_color_by_score
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_density
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_density_compact
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_density_full
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_diff_none
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_edge_spacing
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_enabled
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_episode_layout
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_export
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_facets
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_hdr_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_hidden_values
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_hide_sdr
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_import_hint
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_import_invalid
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_language_priority
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_layout
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_layout_bands
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_layout_caption
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_layout_corners
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_layout_minimal
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_layout_summary
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_leaving_hide_watched
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_list_layout
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_locks_hint
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_locks_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_mdb_10
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_mdb_100
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_mdb_5
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_mdb_native
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_mdb_percent
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_mdb_posters
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_min_off
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_min_resolution
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_minimum_score
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_mode_all
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_mode_highest
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_on_continue_watching
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_on_episodes
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_on_movies
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_on_next_up
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_on_seasons
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_on_series
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_overrides_count
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_preset_artwork
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_preset_cinephile
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_preset_kids
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_preset_minimal
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_preview
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_preview_diff
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_rebuild
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_rebuilt
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_refresh_facets
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_rule_add
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_rule_delete_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_rule_genre_hint
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_rules_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_scale
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_admin
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_advanced
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_groups
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_languages
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_layout
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_mdblist
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_portability
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_presets
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_quality
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_section_surfaces
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_age_rating
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_awards
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_custom
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_genres
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_languages
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_logos
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_named_ratings
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_people
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_quality
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_show_status
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_sound_mode
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_spacing
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_spacing_default
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_spacing_roomy
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_spacing_tight
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_strict_language
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_text_overrides
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_transcode_probe
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_transcode_probe_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_user_rating_dash
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_mediatags_video_mode
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The studio's single open-editor slot (the collapsed dialog-state convention). */
private enum class MediaTagEditor { RULES, LOCKS, IMPORT }

/**
 * Poster & Media Tags studio: the `media_tag_config` surface —
 * five layouts with density/scale/spacing/anchor, per-group and per-surface
 * toggles, quality/distinct/aggregation knobs, language priority, MDBList
 * scales, hidden values/text overrides, conditional rules, item locks,
 * presets, the opt-in transcode probe, admin cache faces, and JSON
 * export/import with a diff preview.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MediaTagSettingsScreen(
    onBack: () -> Unit,
    highlightSettingId: String? = null,
    viewModel: MediaTagSettingsViewModel = koinViewModel(),
) {
    val discovered by viewModel.config.collectAsStateWithLifecycle()
    val config = discovered
    val facets by viewModel.facets.collectAsStateWithLifecycle()
    val overrides by viewModel.overrides.collectAsStateWithLifecycle()
    val rebuiltCount by viewModel.rebuildResult.collectAsStateWithLifecycle()

    var openEditor by remember { mutableStateOf<MediaTagEditor?>(null) }
    var ruleGenre by remember { mutableStateOf("") }
    var ruleLayout by remember { mutableStateOf(MediaTagLayout.BANDS) }
    var importText by remember { mutableStateOf("") }
    var importParsed by remember { mutableStateOf<MediaTagConfig?>(null) }
    var importDiff by remember { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(Unit) { viewModel.refreshAdminFaces() }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.settings_appearance_entry_media_tags),
        onBack = onBack,
        actions = {
            IconButton(onClick = { viewModel.refreshAdminFaces() }) {
                Icon(Tabler.Outline.Refresh, contentDescription = stringResource(Res.string.settings_mediatags_refresh_facets))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_enabled),
                subtitle = null,
                checked = config.enabled,
                onCheckedChange = { checked -> viewModel.update { it.copy(enabled = checked) } },
            )

            // Live preview: the sample movie poster + episode thumb re-render
            // through the real MediaTagOverlay as every knob below changes, so
            // layout/density/toggles read as the cards will.
            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_preview))
            MediaTagLivePreview(config)

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_layout))
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_layout),
                options = MediaTagLayout.entries.map { it to layoutLabel(it) },
                selected = config.layout,
                onSelect = { value -> viewModel.update { it.copy(layout = value) } },
            )
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_density),
                options = listOf(
                    MediaTagDensity.FULL to stringResource(Res.string.settings_mediatags_density_full),
                    MediaTagDensity.COMPACT to stringResource(Res.string.settings_mediatags_density_compact),
                ),
                selected = config.density,
                onSelect = { value -> viewModel.update { it.copy(density = value) } },
            )
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_spacing),
                options = listOf(
                    MediaTagSpacing.TIGHT to stringResource(Res.string.settings_mediatags_spacing_tight),
                    MediaTagSpacing.DEFAULT to stringResource(Res.string.settings_mediatags_spacing_default),
                    MediaTagSpacing.ROOMY to stringResource(Res.string.settings_mediatags_spacing_roomy),
                ),
                selected = config.spacing,
                onSelect = { value -> viewModel.update { it.copy(spacing = value) } },
            )
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_anchor),
                options = MediaTagAnchor.entries.map { it to anchorLabel(it) },
                selected = config.anchor,
                onSelect = { value -> viewModel.update { it.copy(anchor = value) } },
            )
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_edge_spacing),
                options = listOf(
                    MediaTagSpacing.TIGHT to stringResource(Res.string.settings_mediatags_spacing_tight),
                    MediaTagSpacing.DEFAULT to stringResource(Res.string.settings_mediatags_spacing_default),
                    MediaTagSpacing.ROOMY to stringResource(Res.string.settings_mediatags_spacing_roomy),
                ),
                selected = config.edgeSpacing,
                onSelect = { value -> viewModel.update { it.copy(edgeSpacing = value) } },
            )
            Text("${stringResource(Res.string.settings_mediatags_scale)}: ${config.scalePercent}%")
            Slider(
                value = config.scalePercent.toFloat(),
                onValueChange = { value ->
                    viewModel.update { it.copy(scalePercent = value.toInt().coerceIn(85, 130)) }
                },
                valueRange = 85f..130f,
                steps = 44,
                modifier = Modifier.fillMaxWidth(),
            )
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_episode_layout),
                options = listOf<MediaTagLayout?>(null) + MediaTagLayout.entries,
                selected = config.episodeLayout,
                labelOf = { it?.let { layout -> layoutLabel(layout) } ?: stringResource(Res.string.settings_mediatags_layout) },
                onSelect = { value -> viewModel.update { it.copy(episodeLayout = value) } },
            )
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_list_layout),
                options = listOf<MediaTagLayout?>(null) + MediaTagLayout.entries,
                selected = config.listLayout,
                labelOf = { it?.let { layout -> layoutLabel(layout) } ?: stringResource(Res.string.settings_mediatags_layout) },
                onSelect = { value -> viewModel.update { it.copy(listLayout = value) } },
            )

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_groups))
            GroupToggle(Res.string.settings_mediatags_show_quality, config.showQuality) { v ->
                viewModel.update { it.copy(showQuality = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_genres, config.showGenres) { v ->
                viewModel.update { it.copy(showGenres = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_languages, config.showLanguages) { v ->
                viewModel.update { it.copy(showLanguages = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_age_rating, config.showAgeRating) { v ->
                viewModel.update { it.copy(showAgeRating = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_named_ratings, config.showNamedRatings) { v ->
                viewModel.update { it.copy(showNamedRatings = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_awards, config.showAwards) { v ->
                viewModel.update { it.copy(showAwards = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_status, config.showStatus) { v ->
                viewModel.update { it.copy(showStatus = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_logos, config.showLogos) { v ->
                viewModel.update { it.copy(showLogos = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_custom, config.showCustomTags) { v ->
                viewModel.update { it.copy(showCustomTags = v) }
            }
            GroupToggle(Res.string.settings_mediatags_show_people, config.showPeopleTags) { v ->
                viewModel.update { it.copy(showPeopleTags = v) }
            }

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_surfaces))
            GroupToggle(Res.string.settings_mediatags_on_movies, config.showOnMovies) { v ->
                viewModel.update { it.copy(showOnMovies = v) }
            }
            GroupToggle(Res.string.settings_mediatags_on_series, config.showOnSeries) { v ->
                viewModel.update { it.copy(showOnSeries = v) }
            }
            GroupToggle(Res.string.settings_mediatags_on_seasons, config.showOnSeasons) { v ->
                viewModel.update { it.copy(showOnSeasons = v) }
            }
            GroupToggle(Res.string.settings_mediatags_on_episodes, config.showOnEpisodes) { v ->
                viewModel.update { it.copy(showOnEpisodes = v) }
            }
            GroupToggle(Res.string.settings_mediatags_on_continue_watching, config.showOnContinueWatching) { v ->
                viewModel.update { it.copy(showOnContinueWatching = v) }
            }
            GroupToggle(Res.string.settings_mediatags_on_next_up, config.showOnNextUp) { v ->
                viewModel.update { it.copy(showOnNextUp = v) }
            }

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_quality))
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_min_resolution),
                options = MediaTagMinResolution.entries.map { it to minResolutionLabel(it) },
                selected = config.minResolution,
                onSelect = { value -> viewModel.update { it.copy(minResolution = value) } },
            )
            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_hide_sdr),
                subtitle = null,
                checked = config.hideSdr,
                onCheckedChange = { checked -> viewModel.update { it.copy(hideSdr = checked) } },
            )
            DistinctModeRow(stringResource(Res.string.settings_mediatags_sound_mode), config.soundMode) { v ->
                viewModel.update { it.copy(soundMode = v) }
            }
            DistinctModeRow(stringResource(Res.string.settings_mediatags_video_mode), config.videoCodecMode) { v ->
                viewModel.update { it.copy(videoCodecMode = v) }
            }
            DistinctModeRow(stringResource(Res.string.settings_mediatags_hdr_mode), config.hdrMode) { v ->
                viewModel.update { it.copy(hdrMode = v) }
            }
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_aggregation),
                options = MediaTagAggregation.entries.map { it to aggregationLabel(it) },
                selected = config.aggregation,
                onSelect = { value -> viewModel.update { it.copy(aggregation = value) } },
            )
            Text("${stringResource(Res.string.settings_mediatags_minimum_score)}: ${config.minimumScore}")
            Slider(
                value = config.minimumScore,
                onValueChange = { value ->
                    viewModel.update { it.copy(minimumScore = (value * 2).toInt().coerceIn(0, 20) / 2f) }
                },
                valueRange = 0f..10f,
                steps = 19,
                modifier = Modifier.fillMaxWidth(),
            )
            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_color_by_score),
                subtitle = null,
                checked = config.colorByScore,
                onCheckedChange = { checked -> viewModel.update { it.copy(colorByScore = checked) } },
            )
            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_user_rating_dash),
                subtitle = null,
                checked = config.showUserRatingDash,
                onCheckedChange = { checked -> viewModel.update { it.copy(showUserRatingDash = checked) } },
            )

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_languages))
            var priorityText by remember(config.languagePriority) {
                mutableStateOf(config.languagePriority.joinToString(","))
            }
            OutlinedTextField(
                value = priorityText,
                onValueChange = { priorityText = it },
                label = { Text(stringResource(Res.string.settings_mediatags_language_priority)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = houseTextFieldColors(),
            )
            OutlinedButton(
                onClick = {
                    val parsed = priorityText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(12)
                    viewModel.update { it.copy(languagePriority = parsed) }
                },
            ) { Text(stringResource(Res.string.settings_mediatags_preview_diff)) }
            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_strict_language),
                subtitle = null,
                checked = config.strictLanguageFilter,
                onCheckedChange = { checked -> viewModel.update { it.copy(strictLanguageFilter = checked) } },
            )

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_mdblist))
            ChipChoiceRow(
                label = stringResource(Res.string.settings_mediatags_layout),
                options = listOf(
                    MdbListScaleMode.NATIVE to stringResource(Res.string.settings_mediatags_mdb_native),
                    MdbListScaleMode.SCALE_100 to stringResource(Res.string.settings_mediatags_mdb_100),
                    MdbListScaleMode.SCALE_10 to stringResource(Res.string.settings_mediatags_mdb_10),
                    MdbListScaleMode.SCALE_5 to stringResource(Res.string.settings_mediatags_mdb_5),
                ),
                selected = config.mdblistScaleMode,
                onSelect = { value -> viewModel.update { it.copy(mdblistScaleMode = value) } },
            )
            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_mdb_percent),
                subtitle = null,
                checked = config.mdblistShowPercent,
                onCheckedChange = { checked -> viewModel.update { it.copy(mdblistShowPercent = checked) } },
            )
            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_mdb_posters),
                subtitle = null,
                checked = config.mdblistScaleOnPosters,
                onCheckedChange = { checked -> viewModel.update { it.copy(mdblistScaleOnPosters = checked) } },
            )

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_advanced))
            var hiddenText by remember(config.hiddenValues) {
                mutableStateOf(config.hiddenValues.joinToString(","))
            }
            OutlinedTextField(
                value = hiddenText,
                onValueChange = { hiddenText = it },
                label = { Text(stringResource(Res.string.settings_mediatags_hidden_values)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = houseTextFieldColors(),
            )
            OutlinedButton(
                onClick = {
                    val parsed = hiddenText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    viewModel.update { it.copy(hiddenValues = parsed) }
                },
            ) { Text(stringResource(Res.string.settings_mediatags_preview_diff)) }
            var overridesText by remember(config.textOverrides) {
                mutableStateOf(config.textOverrides.entries.joinToString("\n") { "${it.key}=${it.value}" })
            }
            OutlinedTextField(
                value = overridesText,
                onValueChange = { overridesText = it },
                label = { Text(stringResource(Res.string.settings_mediatags_text_overrides)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                colors = houseTextFieldColors(),
            )
            OutlinedButton(
                onClick = {
                    val parsed = overridesText.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && it.contains('=') }
                        .associate { line ->
                            val parts = line.split("=", limit = 2)
                            parts[0].trim() to parts[1].trim()
                        }
                    viewModel.update { it.copy(textOverrides = parsed) }
                },
            ) { Text(stringResource(Res.string.settings_mediatags_preview_diff)) }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.settings_mediatags_rules_title),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { openEditor = MediaTagEditor.RULES }) {
                    Text(stringResource(Res.string.settings_mediatags_rule_add))
                }
            }
            config.conditionalRules.forEachIndexed { index, rule ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = buildString {
                            append(rule.genre ?: "")
                            if (rule.libraryId != null) append(" · lib:${rule.libraryId}")
                            rule.layout?.let { append(" → ${it.name}") }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            viewModel.update { current ->
                                current.copy(conditionalRules = current.conditionalRules.filterIndexed { i, _ -> i != index })
                            }
                        },
                    ) {
                        Icon(
                            Tabler.Outline.Trash,
                            contentDescription = stringResource(Res.string.settings_mediatags_rule_delete_cd),
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.settings_mediatags_locks_title),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { openEditor = MediaTagEditor.LOCKS }) {
                    Text(stringResource(Res.string.settings_mediatags_rule_add))
                }
            }
            Text(
                text = stringResource(Res.string.settings_mediatags_locks_hint),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            )

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_presets))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.applyPreset(MediaTagPreset.CINEPHILE) }) {
                    Text(stringResource(Res.string.settings_mediatags_preset_cinephile))
                }
                OutlinedButton(onClick = { viewModel.applyPreset(MediaTagPreset.MINIMAL) }) {
                    Text(stringResource(Res.string.settings_mediatags_preset_minimal))
                }
                OutlinedButton(onClick = { viewModel.applyPreset(MediaTagPreset.KIDS) }) {
                    Text(stringResource(Res.string.settings_mediatags_preset_kids))
                }
                OutlinedButton(onClick = { viewModel.applyPreset(MediaTagPreset.ARTWORK_COLOR) }) {
                    Text(stringResource(Res.string.settings_mediatags_preset_artwork))
                }
            }

            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_transcode_probe),
                subtitle = stringResource(Res.string.settings_mediatags_transcode_probe_subtitle),
                checked = config.transcodeProbeEnabled,
                onCheckedChange = { checked -> viewModel.update { it.copy(transcodeProbeEnabled = checked) } },
            )
            SettingToggleItem(
                icon = Tabler.Outline.Tag,
                title = stringResource(Res.string.settings_mediatags_leaving_hide_watched),
                subtitle = null,
                checked = config.leavingSoonHideWatched,
                onCheckedChange = { checked -> viewModel.update { it.copy(leavingSoonHideWatched = checked) } },
            )

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_admin))
            Text("${stringResource(Res.string.settings_mediatags_facets)}: $facets")
            Text(stringResource(Res.string.settings_mediatags_overrides_count, overrides.size))
            overrides.forEach { override ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${override.scope}:${override.itemId} → ${extractLookLayout(override.lookJson) ?: override.lookJson.take(40)}",
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.deleteOverride(override.itemId, override.scope) }) {
                        Icon(
                            Tabler.Outline.Trash,
                            contentDescription = stringResource(Res.string.settings_mediatags_rule_delete_cd),
                        )
                    }
                }
            }
            OutlinedButton(onClick = { viewModel.rebuild() }) {
                Text(stringResource(Res.string.settings_mediatags_rebuild))
            }
            rebuiltCount?.let { count ->
                Text(stringResource(Res.string.settings_mediatags_rebuilt, count))
            }

            MediaTagSectionTitle(stringResource(Res.string.settings_mediatags_section_portability))
            var showExport by remember { mutableStateOf(false) }
            OutlinedButton(onClick = { showExport = true }) {
                Text(stringResource(Res.string.settings_mediatags_export))
            }
            if (showExport) {
                OutlinedTextField(
                    value = viewModel.exportJson(config),
                    onValueChange = {},
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 12,
                    colors = houseTextFieldColors(),
                )
            }
            OutlinedButton(onClick = { openEditor = MediaTagEditor.IMPORT }) {
                Text(stringResource(Res.string.settings_mediatags_apply_import))
            }
        }
    }

    when (openEditor) {
        MediaTagEditor.RULES -> {
            AlertDialog(
                onDismissRequest = { openEditor = null },
                title = { Text(stringResource(Res.string.settings_mediatags_rules_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ruleGenre,
                            onValueChange = { ruleGenre = it },
                            label = { Text(stringResource(Res.string.settings_mediatags_rule_genre_hint)) },
                            singleLine = true,
                            colors = houseTextFieldColors(),
                        )
                        ChipChoiceRow(
                            label = stringResource(Res.string.settings_mediatags_layout),
                            options = MediaTagLayout.entries.map { it to layoutLabel(it) },
                            selected = ruleLayout,
                            onSelect = { ruleLayout = it },
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val genre = ruleGenre.trim().takeIf { it.isNotEmpty() }
                            viewModel.update { current ->
                                current.copy(
                                    conditionalRules = current.conditionalRules +
                                        MediaTagConditionalRule(genre = genre, layout = ruleLayout),
                                )
                            }
                            ruleGenre = ""
                            openEditor = null
                        },
                    ) { Text(stringResource(Res.string.settings_mediatags_rule_add)) }
                },
                dismissButton = {
                    TextButton(onClick = { openEditor = null }) {
                        Text(stringResource(Res.string.settings_mediatags_preview_diff))
                    }
                },
            )
        }

        MediaTagEditor.LOCKS -> {
            var locksText by remember(config.itemLocks, config.seriesLocks) {
                mutableStateOf(locksToText(config))
            }
            AlertDialog(
                onDismissRequest = { openEditor = null },
                title = { Text(stringResource(Res.string.settings_mediatags_locks_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(Res.string.settings_mediatags_locks_hint))
                        OutlinedTextField(
                            value = locksText,
                            onValueChange = { locksText = it },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            colors = houseTextFieldColors(),
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val (items, series) = parseLocksText(locksText)
                            viewModel.update { it.copy(itemLocks = items, seriesLocks = series) }
                            openEditor = null
                        },
                    ) { Text(stringResource(Res.string.settings_mediatags_apply_import)) }
                },
                dismissButton = {
                    TextButton(onClick = { openEditor = null }) {
                        Text(stringResource(Res.string.settings_mediatags_preview_diff))
                    }
                },
            )
        }

        MediaTagEditor.IMPORT -> {
            AlertDialog(
                onDismissRequest = { openEditor = null },
                title = { Text(stringResource(Res.string.settings_mediatags_section_portability)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = importText,
                            onValueChange = { importText = it },
                            label = { Text(stringResource(Res.string.settings_mediatags_import_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 4,
                            colors = houseTextFieldColors(),
                        )
                        importParsed?.let { parsed ->
                            val diff = importDiff
                            if (diff != null) {
                                Text(
                                    text = if (diff.isEmpty() || diff == listOf("invalid")) {
                                        stringResource(Res.string.settings_mediatags_diff_none)
                                    } else {
                                        diff.joinToString("\n")
                                    },
                                )
                            }
                            if (diff == listOf("invalid")) {
                                Text(stringResource(Res.string.settings_mediatags_import_invalid))
                            }
                        }
                        if (importParsed == null && importText.isNotBlank()) {
                            Text(stringResource(Res.string.settings_mediatags_import_invalid))
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val parsed = viewModel.parseImport(importText)
                            importParsed = parsed
                            importDiff = parsed?.let {
                                mediaTagConfigDiff(
                                    viewModel.exportJson(config),
                                    viewModel.exportJson(it),
                                )
                            }
                        },
                    ) { Text(stringResource(Res.string.settings_mediatags_preview_diff)) }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            importParsed?.let { parsed ->
                                viewModel.update { parsed }
                            }
                            openEditor = null
                        },
                    ) { Text(stringResource(Res.string.settings_mediatags_apply_import)) }
                },
            )
        }

        null -> Unit
    }
}

/**
 * The studio's live preview: a sample movie poster beside a landscape
 * episode thumb, both rendered through the real [MediaTagOverlay] against a
 * synthetic [MediaTagHostState] carrying the in-progress [config] — every
 * layout/density/spacing/group/surface knob on this screen updates the
 * chips here immediately (the episode thumb also exercises the per-shape
 * layout overrides). The "artwork" is a gradient wash with the kind glyph,
 * so the preview never waits on a network image.
 */
@Composable
private fun MediaTagLivePreview(config: MediaTagConfig) {
    val movie = remember {
        MediaItem(
            id = "preview-movie",
            name = "Sample Movie",
            mediaType = MediaType.MOVIE,
            year = 2026,
            communityRating = 8.4f,
            officialRating = "PG-13",
            genres = listOf("Drama", "Sci-Fi"),
            studios = listOf("A24"),
            tags = listOf("Award Winner"),
        )
    }
    val episode = remember {
        MediaItem(
            id = "preview-episode",
            name = "Sample Episode",
            mediaType = MediaType.EPISODE,
            year = 2026,
            officialRating = "TV-MA",
            genres = listOf("Thriller"),
            studios = listOf("A24"),
            tags = listOf("Award Winner"),
            seriesId = "preview-series",
            seriesName = "Sample Series",
            seasonNumber = 2,
            episodeNumber = 7,
        )
    }
    val entries = remember(movie, episode) {
        listOf(movie, episode).associateBy({ mediaTagKey(it.id) }) { item ->
            // Seeded from the local fallback derivation (the same projection a
            // plugin-less card renders), enriched with the server-only groups
            // (named ratings, languages, awards) the preview wants to show.
            localMediaTagEntry(item).copy(
                communityRating = item.communityRating?.toDouble() ?: 9.1,
                namedRatings = listOf(
                    TagNamedRating("community", 8.4, 10),
                    TagNamedRating("rtcritics", 92.0, 100),
                ),
                awards = listOf("Cannes Palme d'Or"),
                logos = listOf(TagLogo("A24", "studio")),
                audioLanguages = listOf("en", "es"),
                partialAudioLanguages = listOf("es"),
                subtitleLanguages = listOf("en", "fr"),
                stream = TagStreamFacts(
                    resolution = "4K",
                    source = "WEB",
                    edition = "Director's Cut",
                    versions = 2,
                    videoCodecs = listOf("HEVC"),
                    hdrFormats = listOf("DV", "HDR10+"),
                    audioCodecs = listOf("ATMOS", "DD+"),
                ),
                status = "Just Added",
            )
        }
    }
    val host = remember(config, entries) {
        MediaTagHostState(entriesById = entries, config = config)
    }
    CompositionLocalProvider(LocalMediaTags provides host) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.width(124.dp)) {
                MediaTagPreviewCard(
                    item = movie,
                    landscape = false,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                )
                Text(
                    text = "${movie.name} · ${movie.year}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                MediaTagPreviewCard(
                    item = episode,
                    landscape = true,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
                Text(
                    text = "${episode.seriesName} · S${episode.seasonNumber} E${episode.episodeNumber}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** One preview card: gradient "artwork" + glyph, with the tag overlay placed as a real card places it. */
@Composable
private fun MediaTagPreviewCard(item: MediaItem, landscape: Boolean, modifier: Modifier = Modifier) {
    val host = LocalMediaTags.current
    val entry = host.entryFor(item)
    val effective = host.config.effectiveFor(entry, item)
    val layout = mediaTagLayoutFor(effective, item, MediaCardSurface.GRID)
    val brush = remember {
        Brush.verticalGradient(
            colors = listOf(
                androidx.compose.ui.graphics.Color(0xFF5B4A8A),
                androidx.compose.ui.graphics.Color(0xFF26324D),
            ),
        )
    }
    Box(modifier = modifier.clip(ShapeCache.smooth12).background(brush)) {
        Icon(
            imageVector = if (landscape) Tabler.Outline.DeviceTv else Tabler.Outline.Movie,
            contentDescription = null,
            tint = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.35f),
            modifier = Modifier.align(Alignment.Center).size(40.dp),
        )
        MediaTagOverlay(
            item = item,
            surface = MediaCardSurface.GRID,
            // Real posters dedupe the community-score restatement (V-01);
            // the preview must agree or it shows chips no card renders.
            dedupeCommunityRating = true,
            modifier = mediaTagOverlayPlacement(effective, layout),
        )
    }
}

@Composable
private fun MediaTagSectionTitle(text: String) {
    Text(
        text = text,
        style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun GroupToggle(titleRes: StringResource, checked: Boolean, onChange: (Boolean) -> Unit) {
    SettingToggleItem(
        icon = Tabler.Outline.Tag,
        title = stringResource(titleRes),
                subtitle = null,
        checked = checked,
        onCheckedChange = onChange,
    )
}

@Composable
private fun <T> ChipChoiceRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (value, text) ->
                FilterChip(
                    colors = houseFilterChipColors(),
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    label = { Text(text) },
                )
            }
        }
    }
}

@Composable
private fun <T> ChipChoiceRow(
    label: String,
    options: List<T>,
    selected: T?,
    labelOf: @Composable (T?) -> String,
    onSelect: (T?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { value ->
                FilterChip(
                    colors = houseFilterChipColors(),
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    label = { Text(labelOf(value)) },
                )
            }
        }
    }
}

@Composable
private fun DistinctModeRow(label: String, selected: MediaTagDistinctMode, onSelect: (MediaTagDistinctMode) -> Unit) {
    ChipChoiceRow(
        label = label,
        options = listOf(
            MediaTagDistinctMode.HIGHEST_ONLY to stringResource(Res.string.settings_mediatags_mode_highest),
            MediaTagDistinctMode.ALL_DISTINCT to stringResource(Res.string.settings_mediatags_mode_all),
        ),
        selected = selected,
        onSelect = onSelect,
    )
}

@Composable
private fun layoutLabel(layout: MediaTagLayout): String = stringResource(
    when (layout) {
        MediaTagLayout.CORNERS -> Res.string.settings_mediatags_layout_corners
        MediaTagLayout.BANDS -> Res.string.settings_mediatags_layout_bands
        MediaTagLayout.CAPTION -> Res.string.settings_mediatags_layout_caption
        MediaTagLayout.SUMMARY -> Res.string.settings_mediatags_layout_summary
        MediaTagLayout.MINIMAL -> Res.string.settings_mediatags_layout_minimal
    },
)

@Composable
private fun anchorLabel(anchor: MediaTagAnchor): String = stringResource(
    when (anchor) {
        MediaTagAnchor.TOP_START -> Res.string.settings_mediatags_anchor_top_start
        MediaTagAnchor.TOP_CENTER -> Res.string.settings_mediatags_anchor_top_center
        MediaTagAnchor.TOP_END -> Res.string.settings_mediatags_anchor_top_end
        MediaTagAnchor.CENTER_START -> Res.string.settings_mediatags_anchor_center_start
        MediaTagAnchor.CENTER -> Res.string.settings_mediatags_anchor_center
        MediaTagAnchor.CENTER_END -> Res.string.settings_mediatags_anchor_center_end
        MediaTagAnchor.BOTTOM_START -> Res.string.settings_mediatags_anchor_bottom_start
        MediaTagAnchor.BOTTOM_CENTER -> Res.string.settings_mediatags_anchor_bottom_center
        MediaTagAnchor.BOTTOM_END -> Res.string.settings_mediatags_anchor_bottom_end
    },
)

@Composable
private fun minResolutionLabel(minimum: MediaTagMinResolution): String = when (minimum) {
    MediaTagMinResolution.OFF -> stringResource(Res.string.settings_mediatags_min_off)
    MediaTagMinResolution.P720 -> "720p"
    MediaTagMinResolution.P1080 -> "1080p"
    MediaTagMinResolution.P4K -> "4K"
}

@Composable
private fun aggregationLabel(aggregation: MediaTagAggregation): String = stringResource(
    when (aggregation) {
        MediaTagAggregation.REPRESENTATIVE -> Res.string.settings_mediatags_agg_representative
        MediaTagAggregation.LATEST -> Res.string.settings_mediatags_agg_latest
        MediaTagAggregation.BEST -> Res.string.settings_mediatags_agg_best
        MediaTagAggregation.SHARED -> Res.string.settings_mediatags_agg_shared
        MediaTagAggregation.MIXED -> Res.string.settings_mediatags_agg_mixed
    },
)

private fun locksToText(config: MediaTagConfig): String = buildList {
    config.itemLocks.forEach { (id, layout) -> add("item:$id=$layout") }
    config.seriesLocks.forEach { (id, layout) -> add("series:$id=$layout") }
}.joinToString("\n")

private fun parseLocksText(text: String): Pair<Map<String, String>, Map<String, String>> {
    val items = mutableMapOf<String, String>()
    val series = mutableMapOf<String, String>()
    for (line in text.lineSequence()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || !trimmed.contains('=')) continue
        val (scopeAndId, layout) = trimmed.split("=", limit = 2)
        val parts = scopeAndId.split(":", limit = 2)
        if (parts.size != 2) continue
        val normalizedLayout = MediaTagLayout.entries
            .firstOrNull { it.name.equals(layout.trim(), ignoreCase = true) }
            ?.name ?: continue
        when (parts[0].trim().lowercase()) {
            "item" -> items[parts[1].trim()] = normalizedLayout
            "series" -> series[parts[1].trim()] = normalizedLayout
        }
    }
    return items to series
}

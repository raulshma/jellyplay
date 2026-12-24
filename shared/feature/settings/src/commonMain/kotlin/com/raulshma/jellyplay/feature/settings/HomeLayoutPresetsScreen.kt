package com.raulshma.jellyplay.feature.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryContainerContentColor
import com.raulshma.jellyplay.core.model.DateFormatPreference
import com.raulshma.jellyplay.core.model.HomeLayoutPreset
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.formatDate
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import com.raulshma.jellyplay.core.ui.generated.resources.core_reset
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.ui.tv.enableMarqueeOnFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_apply
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_cancel
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_presets
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_presets_server_note
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_reset
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_reset_message
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_reset_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_subject
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_home_layout_subject_plain
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_import_paste_description
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_import_preset
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_import_preset_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_layout_presets
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_no_saved_presets
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_actions_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_applied
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_applied_named
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_deleted
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_json
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_name
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_name_exists
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_saved
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_preset_saved_date
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_reset_to_default
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_reset_to_default_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_save
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_save_current_layout
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_save_current_layout_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_saved_presets
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_saved_presets_count
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_saved_presets_summary
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_share_current_layout
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_share_current_layout_subtitle
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_share_home_layout
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_share_preset
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
/**
 * The pass-through highlight id Appearance's home-layout-presets row bakes
 * into `Route.HomeLayoutPresets` to land on this screen's preset list — a
 * screen-local row with no search entry, so it lives here, not in a
 * search-ids holder.
 */
internal const val PRESET_LIST_HIGHLIGHT_ID = "preset_list"

/**
 * The presets screen's ONE sheet/dialog slot — replaces the former
 * `showSaveSheet` + `showImportSheet` booleans, the nullable `actionTarget`
 * preset and the `resetConfirm` boolean: four surfaces that could coexist
 * (two sheets and a dialog stacked, render order deciding the pile). The
 * [Action] arm carries its preset, the former `actionTarget` payload.
 */
internal sealed interface HomeLayoutPresetsSheet {
    data object Save : HomeLayoutPresetsSheet
    data object Import : HomeLayoutPresetsSheet
    data class Action(val preset: HomeLayoutPreset) : HomeLayoutPresetsSheet
    data object ResetConfirm : HomeLayoutPresetsSheet
}

@Composable
fun HomeLayoutPresetsScreen(
    onBack: () -> Unit,
    highlightSettingId: String? = null,
    viewModel: LibraryLayoutViewModel = koinViewModel(),
) {
    val presets by viewModel.homeLayoutPresetsFlow.collectAsStateWithLifecycle()
    val homeLayoutAutopush by viewModel.homeLayoutAutopushFlow.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val bus = LocalUserMessageBus.current
    val platformIntents = rememberPlatformIntents()

    var activeSheet by remember { mutableStateOf<HomeLayoutPresetsSheet?>(null) }

    val shareSubject = stringResource(Res.string.settings_home_layout_subject_plain)
    val shareChooser = stringResource(Res.string.settings_share_home_layout)
    // One-shot toast texts pre-resolved at composable scope (the message bus
    // takes plain Strings). The saved-name one keeps its %1$s placeholder —
    // the name is only known inside the (non-composable) save callback, so
    // the placeholder is substituted there (common stdlib has no
    // String.format; every locale keeps the positional %1$s spec).
    val presetSavedTemplate = stringResource(Res.string.settings_preset_saved)
    val presetAppliedText = stringResource(Res.string.settings_preset_applied)
    val homeLayoutResetText = stringResource(Res.string.settings_home_layout_reset)

    PreferenceScreenScaffold(
        title = stringResource(Res.string.settings_home_layout_presets),
        onBack = onBack,
        focusTag = "home_presets_init",
    ) { _ ->
        item {
            SettingsGroup(
                icon = Tabler.Outline.Bookmarks,
                title = stringResource(Res.string.settings_layout_presets),
                summary = {
                    val presetSummary = if (presets.isEmpty()) {
                        stringResource(Res.string.settings_no_saved_presets)
                    } else {
                        pluralStringResource(Res.plurals.settings_saved_presets_count, presets.size, presets.size)
                    }
                    // The cheap "also on server" state note — the
                    // current layout mirrors to the server while autopush is
                    // on (the full server state lives on the sync controller).
                    if (homeLayoutAutopush) {
                        "$presetSummary, ${stringResource(Res.string.settings_home_layout_presets_server_note)}"
                    } else {
                        presetSummary
                    }
                },
                modifier = Modifier.padding(vertical = 8.dp),
                initiallyExpanded = true,
            ) {
                ActionRow(
                    icon = Tabler.Outline.DeviceFloppy,
                    title = stringResource(Res.string.settings_save_current_layout),
                    subtitle = stringResource(Res.string.settings_save_current_layout_subtitle),
                    index = 0,
                    count = 4,
                    onClick = { activeSheet = HomeLayoutPresetsSheet.Save },
                )
                ActionRow(
                    icon = Tabler.Outline.Download,
                    title = stringResource(Res.string.settings_import_preset),
                    subtitle = stringResource(Res.string.settings_import_preset_subtitle),
                    index = 1,
                    count = 4,
                    onClick = { activeSheet = HomeLayoutPresetsSheet.Import },
                )
                ActionRow(
                    icon = Tabler.Outline.Share,
                    title = stringResource(Res.string.settings_share_current_layout),
                    subtitle = stringResource(Res.string.settings_share_current_layout_subtitle),
                    index = 2,
                    count = 4,
                    onClick = {
                        val json = viewModel.exportCurrentLayoutJson()
                        clipboard.setText(AnnotatedString(json))
                        platformIntents.shareJson(subject = shareSubject, chooserTitle = shareChooser, body = json)
                    },
                )
                ActionRow(
                    icon = Tabler.Outline.Refresh,
                    title = stringResource(Res.string.settings_reset_to_default),
                    subtitle = stringResource(Res.string.settings_reset_to_default_subtitle),
                    index = 3,
                    count = 4,
                    isDestructive = true,
                    onClick = { activeSheet = HomeLayoutPresetsSheet.ResetConfirm },
                )
            }
        }

        if (presets.isNotEmpty()) {
            item {
                SettingsGroup(
                    icon = Tabler.Outline.Bookmarks,
                    title = stringResource(Res.string.settings_saved_presets),
                    summary = { stringResource(Res.string.settings_saved_presets_summary) },
                    modifier = Modifier.padding(vertical = 8.dp),
                    initiallyExpanded = highlightSettingId == PRESET_LIST_HIGHLIGHT_ID,
                ) {
                    val totalCount = presets.size
                    presets.forEachIndexed { index, preset ->
                        PresetRow(
                            preset = preset,
                            index = index,
                            count = totalCount,
                            onClick = { activeSheet = HomeLayoutPresetsSheet.Action(preset) },
                        )
                    }
                }
            }
        }
    }

    // One exhaustive render over the slot: exactly one face can hold the
    // screen. Per-arm handler order (command, then slot clear, then bus
    // message) is preserved from the former separate `if`s; Share notably
    // does NOT close its sheet, as before.
    when (val sheet = activeSheet) {
        HomeLayoutPresetsSheet.Save -> {
            SavePresetSheet(
                existingNames = presets.map { it.name }.toSet(),
                onDismiss = { activeSheet = null },
                onSave = { name ->
                    viewModel.saveCurrentLayoutAsPreset(name)
                    activeSheet = null
                    bus.info(presetSavedTemplate.replace("%1\$s", name))
                },
            )
        }

        HomeLayoutPresetsSheet.Import -> {
            ImportPresetSheet(
                error = viewModel.presetImportError,
                onDismiss = {
                    activeSheet = null
                    viewModel.clearPresetImportError()
                },
                onImport = { raw ->
                    viewModel.importPresetFromJson(raw) { result ->
                        result.onSuccess { (config, name) ->
                            viewModel.applyPreset(config)
                            if (!name.isNullOrBlank()) {
                                viewModel.saveCurrentLayoutAsPreset(name)
                            }
                            activeSheet = null
                            viewModel.clearPresetImportError()
                            bus.info(presetAppliedText)
                        }
                    }
                },
            )
        }

        is HomeLayoutPresetsSheet.Action -> {
            val preset = sheet.preset
            val presetSubject = stringResource(Res.string.settings_home_layout_subject, preset.name)
            val presetChooser = stringResource(Res.string.settings_share_preset, preset.name)
            val appliedNamedText = stringResource(Res.string.settings_preset_applied_named, preset.name)
            val deletedText = stringResource(Res.string.settings_preset_deleted, preset.name)
            PresetActionSheet(
                preset = preset,
                onDismiss = { activeSheet = null },
                onLoad = {
                    viewModel.applyPreset(preset.config)
                    activeSheet = null
                    bus.info(appliedNamedText)
                },
                onShare = {
                    val json = viewModel.exportPresetJson(preset)
                    clipboard.setText(AnnotatedString(json))
                    platformIntents.shareJson(subject = presetSubject, chooserTitle = presetChooser, body = json)
                },
                onDelete = {
                    viewModel.deleteHomeLayoutPreset(preset.id)
                    activeSheet = null
                    bus.info(deletedText)
                },
            )
        }

        HomeLayoutPresetsSheet.ResetConfirm -> {
            ConfirmDialog(
                title = stringResource(Res.string.settings_home_layout_reset_title),
                message = stringResource(Res.string.settings_home_layout_reset_message),
                confirmText = stringResource(CoreUiRes.string.core_reset),
                onConfirm = {
                    viewModel.resetHomeLayout()
                    activeSheet = null
                    bus.info(homeLayoutResetText)
                },
                onDismiss = { activeSheet = null },
                dismissText = stringResource(CoreUiRes.string.core_cancel),
                tone = ConfirmTone.NEUTRAL,
            )
        }

        null -> Unit
    }
}

@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    index: Int,
    count: Int,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = LocalThemeAppearance.current.groupedShape(index, count, innerRadius = 0.dp)
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    val headlineColor = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    androidx.compose.material3.ListItem(
        headlineContent = {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = headlineColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
        },
        supportingContent = {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Icon(
                icon,
                contentDescription = null,
                tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        },
        trailingContent = {
            Icon(
                Tabler.Outline.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        },
        colors = androidx.compose.material3.ListItemDefaults.colors(
            containerColor = groupedItemContainerColor(),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusIndicator(tvFocusState, shape)
            .clip(shape)
            .then(tvFocusState.focusModifier)
            .clickable(onClick = onClick),
    )
}

@Composable
private fun PresetRow(
    preset: HomeLayoutPreset,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    val shape = LocalThemeAppearance.current.groupedShape(index, count, innerRadius = 0.dp)
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    val dateLabel = remember(preset.createdAt) {
        runCatching { formatDate(preset.createdAt, DateFormatPreference.LONG) }
            .getOrDefault("")
    }
    androidx.compose.material3.ListItem(
        headlineContent = {
            Text(
                preset.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused),
            )
        },
        supportingContent = {
            Text(
                stringResource(Res.string.settings_preset_saved_date, dateLabel, preset.config.pinnedHomeSections.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Tabler.Outline.Bookmarks,
                    contentDescription = null,
                    tint = primaryContainerContentColor(base = groupedItemContainerColor()),
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        trailingContent = {
            Icon(
                Tabler.Outline.DotsVertical,
                contentDescription = stringResource(Res.string.settings_preset_actions_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        },
        colors = androidx.compose.material3.ListItemDefaults.colors(
            containerColor = groupedItemContainerColor(),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusIndicator(tvFocusState, shape)
            .clip(shape)
            .then(tvFocusState.focusModifier)
            .clickable(onClick = onClick),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavePresetSheet(
    existingNames: Set<String>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val isDuplicate = name.trim() in existingNames
    val canSave = name.isNotBlank() && !isDuplicate

    TvSafeSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            SheetHeader(title = stringResource(Res.string.settings_save_current_layout), icon = Tabler.Outline.DeviceFloppy)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.settings_preset_name)) },
                singleLine = true,
                isError = isDuplicate,
                supportingText = if (isDuplicate) {
                    { Text(stringResource(Res.string.settings_preset_name_exists)) }
                } else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
                colors = houseTextFieldColors(),
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.settings_cancel)) }
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.Button(
                    colors = primaryButtonColors(),
                    onClick = { onSave(name) },
                    enabled = canSave,
                    shape = ShapeCache.smoothPill,
                ) { Text(stringResource(Res.string.settings_save)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportPresetSheet(
    error: String?,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var raw by remember { mutableStateOf("") }

    TvSafeSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            SheetHeader(title = stringResource(Res.string.settings_import_preset), icon = Tabler.Outline.Download)
            Text(
                stringResource(Res.string.settings_import_paste_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = raw,
                onValueChange = { raw = it },
                label = { Text(stringResource(Res.string.settings_preset_json)) },
                minLines = 4,
                maxLines = 8,
                isError = error != null,
                supportingText = if (error != null) {
                    { Text(error, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                } else null,
                modifier = Modifier.fillMaxWidth(),
                colors = houseTextFieldColors(),
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.settings_cancel)) }
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.Button(
                    colors = primaryButtonColors(),
                    onClick = { onImport(raw) },
                    enabled = raw.isNotBlank(),
                    shape = ShapeCache.smoothPill,
                ) { Text(stringResource(Res.string.settings_apply)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetActionSheet(
    preset: HomeLayoutPreset,
    onDismiss: () -> Unit,
    onLoad: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val actions = remember {
        listOf(
            Triple(Tabler.Outline.DeviceFloppy, "Load", "Apply this preset to your home"),
            Triple(Tabler.Outline.Share, "Share", "Copy / send the preset JSON"),
            Triple(Tabler.Outline.Trash, "Delete", "Remove this preset"),
        )
    }
    TvSafeSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp),
        ) {
            SheetHeader(title = preset.name, icon = Tabler.Outline.DotsVertical)
            LazyColumn {
                items(actions.size, key = { actions[it].second }, contentType = { "preset_action" }) { index ->
                    val (icon, title, subtitle) = actions[index]
                    val isDestructive = title == "Delete"
                    val shape = LocalThemeAppearance.current.groupedShape(index, actions.size, innerRadius = 0.dp)
                    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
                    val headlineColor = if (isDestructive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                            .tvFocusIndicator(tvFocusState, shape)
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                            .then(tvFocusState.focusModifier)
                            .clickable {
                                when (title) {
                                    "Load" -> onLoad()
                                    "Share" -> onShare()
                                    "Delete" -> onDelete()
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (isDestructive) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                title,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = headlineColor,
                            )
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

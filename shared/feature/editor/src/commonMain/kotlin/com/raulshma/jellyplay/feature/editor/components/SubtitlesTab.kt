package com.raulshma.jellyplay.feature.editor.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.chipContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.chipContentColor
import com.raulshma.jellyplay.core.designsystem.theme.glassChipWashColor
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.PendingConfirmation
import com.raulshma.jellyplay.core.model.RemoteSubtitleInfo
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.subtitle.SubtitleProviderKind
import com.raulshma.jellyplay.core.model.subtitle.SubtitleSearchResult
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.components.SubtitleResultMetadata
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.formatIntPattern
import com.raulshma.jellyplay.core.ui.components.formatOneDecimal
import com.raulshma.jellyplay.core.ui.components.jellyPlayExposedDropdownMenu
import com.raulshma.jellyplay.core.ui.harness.harnessClickTarget
import com.raulshma.jellyplay.core.ui.model.localizedDisplayName
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.feature.editor.EditorLoadPhase
import com.raulshma.jellyplay.feature.editor.EditorPickedFile
import com.raulshma.jellyplay.feature.editor.EditorUiEvent
import com.raulshma.jellyplay.feature.editor.EditorViewModel
import com.raulshma.jellyplay.feature.editor.ProviderSubtitleDownloadPhase
import com.raulshma.jellyplay.feature.editor.ProviderSubtitleSearchPhase
import com.raulshma.jellyplay.feature.editor.formatStringPattern
import com.raulshma.jellyplay.feature.editor.generated.resources.Res
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_action_cancel
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_field_language
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_change_file
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_delete_action
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_delete_message
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_delete_title
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_download
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_download_count_format
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_external
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_fallback_title
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_forced
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_forced_subtitle
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_frame_rate_format
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_hearing_impaired
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_label_forced
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_label_hi
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_label_mt
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_no_results
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_none_available
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_perfect_match
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_search
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_search_remote
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_search_title
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_select_file
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_unknown
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_upload
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_subtitles_upload_title
import com.raulshma.jellyplay.feature.editor.rememberSubtitleFilePicker
import org.jetbrains.compose.resources.stringResource

/**
 * The Subtitles tab's ONE sheet slot — replaces the former parallel
 * `showUploadSheet` / `showSearchSheet` booleans. The delete confirmation
 * ([PendingConfirmation]) is already a slot-shaped machine and stays
 * outside; the search/download phases are VM-owned sealed machines.
 */
internal enum class EditorSubtitlesSheet {
    Upload,
    Search,
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SubtitlesTab(
    viewModel: EditorViewModel,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeSheet by remember { mutableStateOf<EditorSubtitlesSheet?>(null) }
    /**
     * Pending subtitle delete ([PendingConfirmation]). Settle arm: clear()
     * after the delete call inside the confirm handler — action-then-clear,
     * as before. The delete is a fire-and-forget VM call, so the machine
     * settles synchronously and the guard's in-flight arm is unreachable
     * here (dismiss/confirm pass `inFlight = false`).
     */
    var pendingDelete by remember { mutableStateOf(PendingConfirmation<MediaStream>()) }

    // Load configured providers once so the search sheet knows whether to show
    // provider filter chips + the merged provider list.
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.onEvent(EditorUiEvent.LoadConfiguredSubtitleProviders) }

    // Load veil: only the Loading arm replaces the tab with the spinner
    // (see MetadataTab's note — the three tabs veil identically).
    if (state.loadPhase is EditorLoadPhase.Loading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            JellyPlayLoadingIndicator()
        }
        return
    }

    val subtitles = state.mediaDetail?.mediaSources
        ?.flatMap { it.mediaStreams }
        ?.filter { it.type == StreamType.SUBTITLE }
        ?: emptyList()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(
                onClick = { activeSheet = EditorSubtitlesSheet.Upload },
                // e2e: click-reach target (harness-gated no-op) — see HarnessClickBridge.
                modifier = Modifier.harnessClickTarget("editor-subtitles-upload"),
            ) {
                Icon(Tabler.Outline.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(Res.string.editor_subtitles_upload))
            }
            FilledTonalButton(onClick = { activeSheet = EditorSubtitlesSheet.Search }) {
                Icon(Tabler.Outline.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(Res.string.editor_subtitles_search_remote))
            }
        }

        if (subtitles.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(Res.string.editor_subtitles_none_available), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().tvFocusGroupRestorer(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(subtitles, key = { it.index }) { subtitle ->
                    ListItem(
                        headlineContent = {
                            Text(
                                subtitle.displayTitle ?: subtitle.title ?: stringResource(Res.string.editor_subtitles_fallback_title, subtitle.index),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            val forcedLabel = stringResource(Res.string.editor_subtitles_forced)
                            val externalLabel = stringResource(Res.string.editor_subtitles_external)
                            val info = buildString {
                                subtitle.language?.let { append(it) }
                                subtitle.codec?.let { append(" • $it") }
                                if (subtitle.isForced) append(" • $forcedLabel")
                                if (subtitle.isExternal) append(" • $externalLabel")
                            }
                            if (info.isNotBlank()) Text(info)
                        },
                        trailingContent = {
                            if (subtitle.isExternal) {
                                IconButton(onClick = { pendingDelete = pendingDelete.hold(subtitle) }) {
                                    Icon(
                                        Tabler.Outline.Trash,
                                        contentDescription = stringResource(Res.string.editor_subtitles_delete_action),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    )
                }
            }
        }
    }

    pendingDelete.item?.let { subtitle ->
        AlertDialog(
            onDismissRequest = { pendingDelete = pendingDelete.dismiss(inFlight = false) },
            title = { Text(stringResource(Res.string.editor_subtitles_delete_title)) },
            text = { Text(stringResource(Res.string.editor_subtitles_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = pendingDelete.confirm(inFlight = false) ?: return@TextButton
                        viewModel.onEvent(EditorUiEvent.DeleteSubtitle(target.index))
                        // Settle: action-then-clear, as before.
                        pendingDelete = pendingDelete.clear()
                    },
                ) { Text(stringResource(Res.string.editor_subtitles_delete_action)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = pendingDelete.dismiss(inFlight = false) }) { Text(stringResource(Res.string.editor_action_cancel)) }
            },
        )
    }

    if (activeSheet == EditorSubtitlesSheet.Upload) {
        SubtitleUploadSheet(
            cultures = state.editorInfo?.cultures ?: emptyList(),
            onDismiss = { activeSheet = null },
            onUploadFile = { file, fileName, language, isForced, isHearingImpaired ->
                viewModel.onEvent(EditorUiEvent.UploadSubtitleFromFile(file, fileName, language, isForced, isHearingImpaired))
                activeSheet = null
            },
        )
    }

    if (activeSheet == EditorSubtitlesSheet.Search) {
        RemoteSubtitleSearchSheet(
            cultures = state.editorInfo?.cultures ?: emptyList(),
            results = state.remoteSubtitleResults,
            onSearch = { language ->
                // configuredSubtitleProviders always includes Jellyfin (server session),
                // so size > 1 means at least one external provider is on. Use the single
                // merged Jellyfin + external search in that case; otherwise the
                // Jellyfin-only path avoids a wasted external round-trip.
                if (state.configuredSubtitleProviders.size > 1) {
                    viewModel.onEvent(EditorUiEvent.SearchAllSubtitleProviders(language))
                } else {
                    viewModel.onEvent(EditorUiEvent.SearchRemoteSubtitles(language))
                }
            },
            onDownload = { subtitleId -> viewModel.onEvent(EditorUiEvent.DownloadRemoteSubtitle(subtitleId)) },
            onDismiss = { activeSheet = null },
            providerResults = state.providerSubtitleResults,
            providerErrors = state.providerSubtitleErrors,
            configuredProviders = state.configuredSubtitleProviders,
            // Two phase reads, not one: the search and download machines are
            // deliberately separate fields (they genuinely overlap mid-search —
            // see ProviderSubtitleSearchPhase), and the sheet consumes them
            // exactly as it consumed the old booleans: Searching drives the
            // section's spinner + visibility, Downloading disables the per-row
            // download buttons.
            isSearchingProviders = state.providerSubtitleSearchPhase is ProviderSubtitleSearchPhase.Searching,
            isDownloadingProvider = state.providerSubtitleDownloadPhase is ProviderSubtitleDownloadPhase.Downloading,
            onDownloadProvider = { viewModel.onEvent(EditorUiEvent.DownloadProviderSubtitle(it)) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubtitleUploadSheet(
    cultures: List<com.raulshma.jellyplay.core.model.CultureInfo>,
    onDismiss: () -> Unit,
    onUploadFile: (EditorPickedFile, String, String?, Boolean, Boolean) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedLanguage by remember { mutableStateOf("") }
    var isForced by remember { mutableStateOf(false) }
    var isHearingImpaired by remember { mutableStateOf(false) }
    val stage = remember { PickedFileStage(nameFallback = "subtitle.srt") }
    stage.picker = rememberSubtitleFilePicker(stage::stage)

    TvSafeSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        // TV sheet hides system bars, so no inset clearance is needed; the
        // phone host applies navigationBars/IME padding once (TvSafeSheet).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = if (LocalTvMode.current) 32.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(Res.string.editor_subtitles_upload_title), style = MaterialTheme.typography.headlineSmall)

            FilledTonalButton(
                onClick = { stage.launchPick() },
                modifier = Modifier
                    .fillMaxWidth()
                    // e2e: click-reach target (harness-gated no-op).
                    .harnessClickTarget("editor-subtitles-select-file"),
            ) {
                Text(if (stage.file != null) stringResource(Res.string.editor_subtitles_change_file, stage.nameOrDefault) else stringResource(Res.string.editor_subtitles_select_file))
            }

            var langExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = langExpanded,
                onExpandedChange = { langExpanded = it },
            ) {
                OutlinedTextField(
                    value = selectedLanguage,
                    onValueChange = { selectedLanguage = it },
                    label = { Text(stringResource(Res.string.editor_field_language)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                        // e2e: click-reach target (harness-gated no-op) — the
                        // confirm button requires a non-blank language.
                        .harnessClickTarget("editor-subtitles-language-field"),
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = langExpanded) },
                    colors = houseTextFieldColors(),
                )
                jellyPlayExposedDropdownMenu(
                    expanded = langExpanded,
                    onDismissRequest = { langExpanded = false },
                ) {
                    cultures.forEach { culture ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("${culture.displayName} (${culture.name})") },
                            onClick = {
                                selectedLanguage = culture.name
                                langExpanded = false
                            },
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isForced, onCheckedChange = { isForced = it })
                Text(stringResource(Res.string.editor_subtitles_forced_subtitle))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isHearingImpaired, onCheckedChange = { isHearingImpaired = it })
                Text(stringResource(Res.string.editor_subtitles_hearing_impaired))
            }

            androidx.compose.material3.Button(
                colors = primaryButtonColors(),
                onClick = {
                    stage.file?.let { file ->
                        onUploadFile(file, stage.nameOrDefault, selectedLanguage, isForced, isHearingImpaired)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    // e2e: click-reach target (harness-gated no-op).
                    .harnessClickTarget(
                        "editor-subtitles-upload-confirm",
                        enabled = stage.canConfirm && selectedLanguage.isNotBlank(),
                    ),
                enabled = stage.canConfirm && selectedLanguage.isNotBlank(),
            ) { Text(stringResource(Res.string.editor_subtitles_upload)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteSubtitleSearchSheet(
    cultures: List<com.raulshma.jellyplay.core.model.CultureInfo>,
    results: List<RemoteSubtitleInfo>,
    onSearch: (String) -> Unit,
    onDownload: (String) -> Unit,
    onDismiss: () -> Unit,
    providerResults: List<SubtitleSearchResult>,
    providerErrors: Map<SubtitleProviderKind, String>,
    configuredProviders: Set<SubtitleProviderKind>,
    isSearchingProviders: Boolean,
    isDownloadingProvider: Boolean,
    onDownloadProvider: (SubtitleSearchResult) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchLanguage by remember { mutableStateOf("en") }
    var hasSearched by remember { mutableStateOf(false) }

    TvSafeSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        // TV sheet hides system bars, so no inset clearance is needed; the
        // phone host applies navigationBars/IME padding once (TvSafeSheet).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = if (LocalTvMode.current) 32.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(Res.string.editor_subtitles_search_title), style = MaterialTheme.typography.headlineSmall)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var langExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = langExpanded,
                    onExpandedChange = { langExpanded = it },
                    modifier = Modifier.weight(1f),
                ) {
                    OutlinedTextField(
                        value = searchLanguage,
                        onValueChange = { searchLanguage = it },
                        label = { Text(stringResource(Res.string.editor_field_language)) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = langExpanded) },
                        colors = houseTextFieldColors(),
                    )
                    jellyPlayExposedDropdownMenu(
                        expanded = langExpanded,
                        onDismissRequest = { langExpanded = false },
                    ) {
                        cultures.forEach { culture ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("${culture.displayName} (${culture.name})") },
                                onClick = {
                                    searchLanguage = culture.name
                                    langExpanded = false
                                },
                            )
                        }
                    }
                }
                FilledTonalButton(
                    onClick = {
                        onSearch(searchLanguage)
                        hasSearched = true
                    },
                ) {
                    Icon(Tabler.Outline.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(Res.string.editor_subtitles_search))
                }
            }

            // When external providers are configured the merged list
            // (ProviderResultsSection) already includes Jellyfin rows, so
            // the Jellyfin-only list is redundant — render exactly one.
            if (configuredProviders.size <= 1) {
                if (hasSearched && results.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(Res.string.editor_subtitles_no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).tvFocusGroupRestorer(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(results, key = { it.id }) { subtitle ->
                            RemoteSubtitleCard(
                                subtitle = subtitle,
                                onDownload = { onDownload(subtitle.id) },
                            )
                        }
                    }
                }
            }
            if (configuredProviders.size > 1) {
                ProviderResultsSection(
                    results = providerResults,
                    errors = providerErrors,
                    isLoading = isSearchingProviders,
                    isDownloading = isDownloadingProvider,
                    onDownload = onDownloadProvider,
                )
            }
        }
    }
}

/**
 * Renders the merged cross-provider subtitle results (Jellyfin + Wyzie +
 * OpenSubtitles) with a provider label per row and per-provider error chips.
 * Only shown when external providers are configured; collapses to nothing
 * otherwise so the Jellyfin-only list stands alone.
 */
@Composable
private fun ProviderResultsSection(
    results: List<SubtitleSearchResult>,
    errors: Map<SubtitleProviderKind, String>,
    isLoading: Boolean,
    isDownloading: Boolean,
    onDownload: (SubtitleSearchResult) -> Unit,
) {
    if (results.isEmpty() && errors.isEmpty() && !isLoading) return
    // Wrap the result rows in a scrollable container: inside the search sheet the
    // parent Column is not itself scrollable, so a long provider result list would
    // overflow the sheet and leave rows unreachable. Nested scroll with a heightIn
    // cap keeps the list tappable while respecting sheet bounds.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (errors.isNotEmpty()) {
            errors.forEach { (_, msg) ->
                Text(
                    msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (isLoading) {
            Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                JellyPlayLoadingIndicator()
            }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).tvFocusGroupRestorer(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(results, key = { it.provider to it.id }) { r ->
            ListItem(
                headlineContent = { Text(r.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Column {
                        r.releaseName?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                        SubtitleResultMetadata(
                            result = r,
                            perfectMatchLabel = stringResource(Res.string.editor_subtitles_perfect_match),
                        )
                        Text(
                            editorProviderLabel(r.provider),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                trailingContent = {
                    FilledTonalButton(
                        onClick = { onDownload(r) },
                        enabled = !isDownloading,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 12.dp, vertical = 0.dp,
                        ),
                    ) {
                        Text(stringResource(Res.string.editor_subtitles_download))
                    }
                },
            )
        }
    }
}

@Composable
private fun editorProviderLabel(kind: SubtitleProviderKind): String = kind.localizedDisplayName()

@Composable
private fun RemoteSubtitleCard(
    subtitle: RemoteSubtitleInfo,
    onDownload: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                subtitle.name ?: stringResource(Res.string.editor_subtitles_unknown),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Column {
                val downloadsFormat = stringResource(Res.string.editor_subtitles_download_count_format)
                val frameRateFormat = stringResource(Res.string.editor_subtitles_frame_rate_format)
                val info = buildString {
                    subtitle.providerName?.let { append(it) }
                    subtitle.format?.let { append(" • $it") }
                    if (subtitle.downloadCount > 0) append(" • ${formatIntPattern(downloadsFormat, subtitle.downloadCount)}")
                    if (subtitle.frameRate != null) append(" • ${formatStringPattern(frameRateFormat, subtitle.frameRate.toString())}")
                    if (subtitle.communityRating != null) append(" • ★ ${formatOneDecimal(subtitle.communityRating!!.toDouble())}")
                }
                if (info.isNotBlank()) Text(info, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (subtitle.isHashMatch) {
                        AssistChip(
                            onClick = {},
                            label = { Text(stringResource(Res.string.editor_subtitles_perfect_match), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(24.dp),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = LocalThemeAppearance.current.chipContainerColor(
                                    selected = false,
                                    legacyUnselected = glassChipWashColor(),
                                ),
                                labelColor = LocalThemeAppearance.current.chipContentColor(selected = false),
                            ),
                        )
                    }
                    if (subtitle.isForced) {
                        AssistChip(
                            onClick = {},
                            label = { Text(stringResource(Res.string.editor_subtitles_label_forced), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(24.dp),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = LocalThemeAppearance.current.chipContainerColor(
                                    selected = false,
                                    legacyUnselected = glassChipWashColor(),
                                ),
                                labelColor = LocalThemeAppearance.current.chipContentColor(selected = false),
                            ),
                        )
                    }
                    if (subtitle.isHearingImpaired) {
                        AssistChip(
                            onClick = {},
                            label = { Text(stringResource(Res.string.editor_subtitles_label_hi), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(24.dp),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = LocalThemeAppearance.current.chipContainerColor(
                                    selected = false,
                                    legacyUnselected = glassChipWashColor(),
                                ),
                                labelColor = LocalThemeAppearance.current.chipContentColor(selected = false),
                            ),
                        )
                    }
                    if (subtitle.isMachineTranslated == true) {
                        AssistChip(
                            onClick = {},
                            label = { Text(stringResource(Res.string.editor_subtitles_label_mt), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(24.dp),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = LocalThemeAppearance.current.chipContainerColor(
                                    selected = false,
                                    legacyUnselected = glassChipWashColor(),
                                ),
                                labelColor = LocalThemeAppearance.current.chipContentColor(selected = false),
                            ),
                        )
                    }
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onDownload) {
                Icon(
                    Tabler.Outline.Download,
                    contentDescription = stringResource(Res.string.editor_subtitles_download),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}

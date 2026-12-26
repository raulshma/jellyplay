package com.raulshma.jellyplay.feature.settings

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Copy
import com.composables.icons.tabler.outline.Download
import com.composables.icons.tabler.outline.FileText
import com.composables.icons.tabler.outline.Folder
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.SearchField
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.logs.LogLineRole
import com.raulshma.jellyplay.core.ui.logs.LogLineSpan
import com.raulshma.jellyplay.core.ui.logs.parseAppLogLineSpans
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_clear
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_clear_confirm
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_clear_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_copy
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_empty
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_empty_description
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_export_failed
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_filter_all
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_filter_error
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_filter_warn
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_open_folder
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_refresh
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_search_placeholder
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_app_logs_title
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_cancel
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_logs_subject
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_send_app_logs
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_send_logs_chooser
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Cross-platform read-only viewer for persistent rotating app logs
 * (`Route.AppLogs`), reachable from `About → Diagnostics → View App Logs`.
 * All parsing lives in `:shared:core:ui`'s [parseAppLogLineSpans]; this
 * composable only maps [LogLineRole] to status tints and renders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLogsScreen(
    onBack: () -> Unit,
    viewModel: AppLogsViewModel = koinViewModel(),
) {
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val platformIntents = rememberPlatformIntents()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val backgroundColorState = rememberScreenBackgroundColorState()
    val listState = rememberLazyListState()
    var showClearConfirm by remember { mutableStateOf(false) }

    val logsSubject = stringResource(Res.string.settings_logs_subject, viewModel.appVersion)
    val sendLogsChooserTitle = stringResource(Res.string.settings_send_logs_chooser)
    val lines = viewModel.filteredLines

    LaunchedEffect(viewModel.refreshToken, viewModel.filter) {
        if (lines.isNotEmpty() && viewModel.query.isBlank()) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.settings_app_logs_title),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        actions = {
            IconButton(onClick = { viewModel.refresh() }) {
                Icon(Tabler.Outline.Refresh, contentDescription = stringResource(Res.string.settings_app_logs_refresh))
            }
            IconButton(
                enabled = lines.isNotEmpty(),
                onClick = {
                    clipboard.setText(AnnotatedString(lines.joinToString("\n")))
                },
            ) {
                Icon(Tabler.Outline.Copy, contentDescription = stringResource(Res.string.settings_app_logs_copy))
            }
            if (settingsCapabilities.supportsLogSharing) {
                IconButton(
                    enabled = !viewModel.isExporting,
                    onClick = {
                        viewModel.exportLogs { ref ->
                            if (ref != null) {
                                platformIntents.shareLogFile(logsSubject, sendLogsChooserTitle, ref)
                            }
                        }
                    },
                ) {
                    if (viewModel.isExporting) {
                        JellyPlayCircularProgressIndicator(modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Tabler.Outline.Download, contentDescription = stringResource(Res.string.settings_send_app_logs))
                    }
                }
            }
            val dirPath = viewModel.logDirectoryPath
            if (settingsCapabilities.supportsOpenLogsFolder && dirPath != null) {
                IconButton(onClick = { platformIntents.openLogsFolder(dirPath) }) {
                    Icon(Tabler.Outline.Folder, contentDescription = stringResource(Res.string.settings_app_logs_open_folder))
                }
            }
            IconButton(
                enabled = viewModel.allLines.isNotEmpty(),
                onClick = { showClearConfirm = true },
            ) {
                Icon(Tabler.Outline.Trash, contentDescription = stringResource(Res.string.settings_app_logs_clear))
            }
        },
    ) {
        val horizontalPad = adaptiveInfo.contentPadding(isTv)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPad),
        ) {
            Spacer(Modifier.height(8.dp))

            SearchField(
                value = viewModel.query,
                onValueChange = { viewModel.updateQuery(it) },
                placeholder = stringResource(Res.string.settings_app_logs_search_placeholder),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = viewModel.filter == AppLogFilter.ALL,
                    onClick = { viewModel.updateFilter(AppLogFilter.ALL) },
                    label = { Text(stringResource(Res.string.settings_app_logs_filter_all)) },
                    colors = houseFilterChipColors(),
                )
                FilterChip(
                    selected = viewModel.filter == AppLogFilter.WARN_PLUS,
                    onClick = { viewModel.updateFilter(AppLogFilter.WARN_PLUS) },
                    label = { Text(stringResource(Res.string.settings_app_logs_filter_warn)) },
                    colors = houseFilterChipColors(),
                )
                FilterChip(
                    selected = viewModel.filter == AppLogFilter.ERROR,
                    onClick = { viewModel.updateFilter(AppLogFilter.ERROR) },
                    label = { Text(stringResource(Res.string.settings_app_logs_filter_error)) },
                    colors = houseFilterChipColors(),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${lines.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (viewModel.exportFailed) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(Res.string.settings_app_logs_export_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(Modifier.height(8.dp))

            when {
                viewModel.loadPhase is AppLogsLoadPhase.Loading && lines.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        JellyPlayLoadingIndicator()
                    }
                }
                lines.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ScreenEmptyState(
                            icon = Tabler.Outline.FileText,
                            title = stringResource(Res.string.settings_app_logs_empty),
                            description = stringResource(Res.string.settings_app_logs_empty_description),
                        )
                    }
                }
                else -> {
                    val monoStyle = LocalThemeAppearance.current.monoStyleOr(
                        MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = adaptiveInfo.bottomPadding(isTv) + 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(
                            items = lines,
                            key = { index, line -> "${index}_${line.hashCode()}" },
                            contentType = { _, _ -> "logLine" },
                        ) { _, line ->
                            val annotated = remember(line) { annotatedAppLogLine(parseAppLogLineSpans(line)) }
                            Text(
                                text = annotated,
                                style = monoStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (isTv) Modifier.focusable() else Modifier)
                                    .padding(vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(Res.string.settings_app_logs_clear_title)) },
            text = { Text(stringResource(Res.string.settings_app_logs_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        viewModel.clearLogs()
                    },
                ) {
                    Text(stringResource(Res.string.settings_app_logs_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(Res.string.settings_cancel))
                }
            },
        )
    }
}

private fun roleColor(role: LogLineRole) = when (role) {
    LogLineRole.ERROR -> StatusColors.error
    LogLineRole.WARNING -> StatusColors.warning
    LogLineRole.INFO -> StatusColors.info
    LogLineRole.DEBUG -> StatusColors.debug
}

private fun annotatedAppLogLine(spans: List<LogLineSpan>): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        val role = span.role
        if (role == null) {
            append(span.text)
        } else {
            withStyle(SpanStyle(color = roleColor(role), fontWeight = FontWeight.Bold)) {
                append(span.text)
            }
        }
    }
}

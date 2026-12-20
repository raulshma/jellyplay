package com.raulshma.jellyplay.core.ui.components.seerr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.chipContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.chipContentColor
import com.raulshma.jellyplay.core.designsystem.theme.fadedOutlineVariantColor
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.seerr.IssueModal
import com.raulshma.jellyplay.core.model.seerr.IssueSubmission
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueType
import com.raulshma.jellyplay.core.model.seerr.SeerrTitleIssuesState
import com.raulshma.jellyplay.core.model.seerr.TitleReports
import com.raulshma.jellyplay.core.model.seerr.seerrCanCommentOnIssue
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_retry
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_episode
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_loading
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_message_hint
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_no_description
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_none
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_report_new
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_reported_by
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_season
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_sending
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_submit
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_unknown_user
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import org.jetbrains.compose.resources.stringResource

/**
 * The per-title issue surface's single host: the report modal (the title's
 * reports plus the new-report form) or one report's thread, driven by
 * [SeerrTitleIssuesState.modal]. Stateless — every command rides a callback
 * into the caller's holder ([com.raulshma.jellyplay.core.data.seerr.SeerrTitleIssues]).
 *
 * The form shows only to an account that may create issues; the list shows
 * whenever reports were read. Thread permissions follow the model's
 * [seerrCanCommentOnIssue] rule; managing (close/reopen) is the viewer's.
 * [defaultSeason]/[defaultEpisode] prefill the form's location fields (the
 * page's own season/episode for season/episode pages).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeerrIssueReportSheet(
    state: SeerrTitleIssuesState,
    title: String,
    isTv: Boolean,
    onReport: (SeerrIssueType, Int, Int, String) -> Unit,
    onOpenIssue: (SeerrIssue) -> Unit,
    onComment: (String) -> Unit,
    onSetOpen: (Boolean) -> Unit,
    /** Retry of the reports read (the list's Failed phase). */
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    /** Retry of the open thread's read/write failure; defaults to [onRetry]. */
    onRetryThread: () -> Unit = onRetry,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    posterUrl: String? = null,
    defaultSeason: Int = 0,
    defaultEpisode: Int = 0,
    onSetOpenWithComment: ((Boolean, String) -> Unit)? = null,
) {
    when (val modal = state.modal) {
        IssueModal.Closed -> Unit
        is IssueModal.Thread -> SeerrIssueThreadSheet(
            thread = modal.thread,
            title = title,
            canComment = seerrCanCommentOnIssue(modal.thread.issue, state.viewer),
            canManage = state.viewer?.canManageIssues == true,
            onComment = onComment,
            onSetOpen = onSetOpen,
            onRetry = onRetryThread,
            onDismiss = onDismiss,
            modifier = modifier,
            subtitle = subtitle,
            posterUrl = posterUrl,
            onSetOpenWithComment = onSetOpenWithComment,
        )
        IssueModal.Reports -> {
            val content: @Composable ColumnScope.() -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ReportHeader(title = title, subtitle = subtitle, posterUrl = posterUrl)
                    HorizontalDivider(color = fadedOutlineVariantColor())
                    ReportsSection(
                        reports = state.reports,
                        onOpenIssue = onOpenIssue,
                        onRetry = onRetry,
                    )
                    if (state.viewer?.canCreateIssues == true) {
                        ReportForm(
                            isTv = isTv,
                            defaultSeason = defaultSeason,
                            defaultEpisode = defaultEpisode,
                            submission = state.submission,
                            formKey = title,
                            onReport = onReport,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
            TvSafeSheet(
                onDismissRequest = onDismiss,
                modifier = modifier,
                scrollable = true,
                content = content,
            )
        }
    }
}

/** The modal's poster + title header, the thread sheet's twin. */
@Composable
private fun ReportHeader(title: String, subtitle: String?, posterUrl: String?) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 72.dp, height = 108.dp)
                .clip(ShapeCache.smooth10)
                .background(colorScheme.onSurface.copy(alpha = 0.1f)),
        ) {
            if (posterUrl != null) {
                MediaImage(
                    url = posterUrl,
                    contentDescription = title,
                    modifier = Modifier.size(width = 72.dp, height = 108.dp),
                    contentScale = ContentScale.Crop,
                    size = rememberDpDecodeSize(72.dp, 108.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The title's reports: loading, failed (with retry), empty, or the clickable rows. */
@Composable
private fun ReportsSection(
    reports: TitleReports,
    onOpenIssue: (SeerrIssue) -> Unit,
    onRetry: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    when (reports) {
        TitleReports.Unavailable -> Unit
        TitleReports.Loading -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            JellyPlayCircularProgressIndicator(modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(Res.string.core_ui_seerr_issue_loading),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
        is TitleReports.Failed -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = reports.message,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry, shape = ShapeCache.smooth12) {
                Text(stringResource(Res.string.core_retry))
            }
        }
        is TitleReports.Ready -> {
            if (reports.issues.isEmpty()) {
                Text(
                    text = stringResource(Res.string.core_ui_seerr_issue_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            reports.issues.forEach { issue ->
                ReportRow(issue = issue, onClick = { onOpenIssue(issue) })
            }
        }
    }
}

/** One report row: status/type chips, its description, and who reported it where. */
@Composable
private fun ReportRow(issue: SeerrIssue, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth12)
            .focusIndicator(ShapeCache.smooth12)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IssueStatusChip(issue)
            Text(
                text = seerrIssueTypeLabel(issue.issueType),
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
            )
            seerrIssueProblemLabel(issue.problemSeason, issue.problemEpisode)?.let { problem ->
                Text(
                    text = problem,
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = issue.displayMessage ?: stringResource(Res.string.core_ui_seerr_issue_no_description),
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(
                Res.string.core_ui_seerr_issue_reported_by,
                issue.createdBy?.username?.takeIf { it.isNotBlank() }
                    ?: stringResource(Res.string.core_ui_seerr_issue_unknown_user),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
        )
    }
}

/** The status chip on a report row — amber while open, green once resolved. */
@Composable
private fun IssueStatusChip(issue: SeerrIssue) {
    val accent = issue.status.accent
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(accent),
    )
    Text(
        text = seerrIssueStatusLabel(issue.status),
        style = MaterialTheme.typography.labelMedium,
        color = accent,
    )
}

/**
 * The new-report form: issue-type chips, the optional season/episode
 * location (TV only; blank reads as the whole title), the description, and
 * submit. [formKey] resets the typed state per title; a refused submission
 * keeps the form as typed with its failure shown.
 */
@Composable
private fun ReportForm(
    isTv: Boolean,
    defaultSeason: Int,
    defaultEpisode: Int,
    submission: IssueSubmission?,
    formKey: String,
    onReport: (SeerrIssueType, Int, Int, String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val sending = submission is IssueSubmission.Sending
    var type by remember(formKey) { mutableStateOf(SeerrIssueType.VIDEO) }
    var seasonText by remember(formKey, defaultSeason) {
        mutableStateOf(defaultSeason.takeIf { it > 0 }?.toString().orEmpty())
    }
    var episodeText by remember(formKey, defaultEpisode) {
        mutableStateOf(defaultEpisode.takeIf { it > 0 }?.toString().orEmpty())
    }
    var message by remember(formKey) { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider(color = fadedOutlineVariantColor())
        Text(
            text = stringResource(Res.string.core_ui_seerr_issue_report_new),
            style = MaterialTheme.typography.labelLarge,
            color = colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                SeerrIssueType.VIDEO,
                SeerrIssueType.AUDIO,
                SeerrIssueType.SUBTITLES,
                SeerrIssueType.OTHER,
            ).forEach { option ->
                FilterChip(
                    selected = type == option,
                    onClick = { type = option },
                    enabled = !sending,
                    label = { Text(seerrIssueTypeLabel(option), style = MaterialTheme.typography.bodySmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LocalThemeAppearance.current.chipContainerColor(
                            selected = true,
                            legacyUnselected = colorScheme.onSurface.copy(alpha = 0.08f),
                            legacySelected = colorScheme.primary.copy(alpha = 0.2f),
                        ),
                        selectedLabelColor = LocalThemeAppearance.current.chipContentColor(
                            selected = true,
                            legacySelectedContent = colorScheme.primary,
                        ),
                        containerColor = LocalThemeAppearance.current.chipContainerColor(
                            selected = false,
                            legacyUnselected = colorScheme.onSurface.copy(alpha = 0.08f),
                            legacySelected = colorScheme.primary.copy(alpha = 0.2f),
                        ),
                        labelColor = colorScheme.onSurfaceVariant,
                    ),
                    border = null,
                )
            }
        }
        if (isTv) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                IssueNumberField(
                    value = seasonText,
                    onValueChange = { seasonText = it.filter(Char::isDigit) },
                    label = stringResource(Res.string.core_ui_seerr_issue_season),
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                )
                IssueNumberField(
                    value = episodeText,
                    onValueChange = { episodeText = it.filter(Char::isDigit) },
                    label = stringResource(Res.string.core_ui_seerr_issue_episode),
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        OutlinedTextField(
            value = message,
            onValueChange = { message = it },
            modifier = Modifier
                .fillMaxWidth()
                .focusIndicator(ShapeCache.smooth12),
            placeholder = { Text(stringResource(Res.string.core_ui_seerr_issue_message_hint)) },
            enabled = !sending,
            minLines = 2,
            maxLines = 5,
            shape = ShapeCache.smooth12,
            colors = houseTextFieldColors(),
            textStyle = MaterialTheme.typography.bodyMedium,
        )
        if (submission is IssueSubmission.Failed) {
            Text(
                text = submission.message,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.error,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (sending) {
                JellyPlayCircularProgressIndicator(modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Button(
                colors = primaryButtonColors(),
                onClick = {
                    onReport(
                        type,
                        seasonText.toIntOrNull() ?: 0,
                        episodeText.toIntOrNull() ?: 0,
                        message.trim(),
                    )
                },
                enabled = !sending && message.isNotBlank(),
                shape = ShapeCache.smooth12,
                modifier = Modifier.focusIndicator(ShapeCache.smooth12),
            ) {
                Text(
                    stringResource(
                        if (sending) Res.string.core_ui_seerr_issue_sending else Res.string.core_ui_seerr_issue_submit,
                    ),
                )
            }
        }
    }
}

/** One numeric location field (season/episode) of the report form. */
@Composable
private fun IssueNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.focusIndicator(ShapeCache.smooth12),
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = ShapeCache.smooth12,
        colors = houseTextFieldColors(),
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

package com.raulshma.jellyplay.core.ui.components.seerr

import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ExternalLink
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.fadedOutlineVariantColor
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.seerr.IssueThread
import com.raulshma.jellyplay.core.model.seerr.IssueThreadPhase
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueComment
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueType
import com.raulshma.jellyplay.core.model.seerr.SeerrUser
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.episodeCode
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.localDateFromIsoTimestamp
import com.raulshma.jellyplay.core.ui.components.shortMonthDayYear
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_retry
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_close
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_comment_hint
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_comment_send
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_comments
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_no_comments
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_no_description
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_reopen
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_reported_by
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_status_open
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_status_resolved
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_status_unknown
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_type_audio
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_type_other
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_type_subtitles
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_type_unknown
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_type_video
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_unknown_user
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_view_media
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_season
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The issue-type label — the one table the thread sheet and every issue row read. */
fun seerrIssueTypeLabelRes(type: SeerrIssueType): StringResource = when (type) {
    SeerrIssueType.VIDEO -> Res.string.core_ui_seerr_issue_type_video
    SeerrIssueType.AUDIO -> Res.string.core_ui_seerr_issue_type_audio
    SeerrIssueType.SUBTITLES -> Res.string.core_ui_seerr_issue_type_subtitles
    SeerrIssueType.OTHER -> Res.string.core_ui_seerr_issue_type_other
    SeerrIssueType.UNKNOWN -> Res.string.core_ui_seerr_issue_type_unknown
}

@Composable
fun seerrIssueTypeLabel(type: SeerrIssueType): String = stringResource(seerrIssueTypeLabelRes(type))

/** The issue-status label; an unmapped status reads as unknown rather than guessing. */
@Composable
fun seerrIssueStatusLabel(status: SeerrIssueStatus): String = stringResource(
    when (status) {
        SeerrIssueStatus.OPEN -> Res.string.core_ui_seerr_issue_status_open
        SeerrIssueStatus.RESOLVED -> Res.string.core_ui_seerr_issue_status_resolved
        SeerrIssueStatus.UNKNOWN -> Res.string.core_ui_seerr_issue_status_unknown
    },
)

/** The status accent: amber while the issue is open, green once resolved. */
val SeerrIssueStatus.accent: Color
    get() = if (this == SeerrIssueStatus.RESOLVED) StatusColors.success else StatusColors.pending

/**
 * Stateless issue thread — one reported issue's description, its comments
 * and the comment box — hosted by [TvSafeSheet]. The lifecycle is the
 * caller's [IssueThread.phase]: a read or a write in flight disables the box
 * and the status button, a failed one shows its message with a retry.
 *
 * [canComment] shows the box (Seerr's create-issue permission),
 * [canManage] the close / reopen button (its manage-issues permission) —
 * orthogonal, so a manager who may not comment still closes issues.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeerrIssueThreadSheet(
    thread: IssueThread,
    title: String,
    canComment: Boolean,
    canManage: Boolean,
    onComment: (String) -> Unit,
    onSetOpen: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    posterUrl: String? = null,
    /** Offers a way through to the media the issue is about; null hides it. */
    onOpenMedia: (() -> Unit)? = null,
    /**
     * The close/reopen WITH the comment draft ("Close with Comment"): when
     * non-null and the draft is not blank, the status button rides the draft
     * through it instead of [onSetOpen]; a blank draft falls back to plain.
     */
    onSetOpenWithComment: ((Boolean, String) -> Unit)? = null,
) {
    val issue = thread.issue
    val phase = thread.phase
    val busy = phase is IssueThreadPhase.Refreshing || phase is IssueThreadPhase.Sending
    val colorScheme = MaterialTheme.colorScheme
    var draft by remember(issue.id) { mutableStateOf("") }

    val content: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IssueChip(seerrIssueStatusLabel(issue.status), issue.status.accent)
                        IssueChip(seerrIssueTypeLabel(issue.issueType), colorScheme.onSurfaceVariant)
                    }
                    val line = listOfNotNull(
                        subtitle,
                        seerrIssueProblemLabel(issue.problemSeason, issue.problemEpisode),
                    ).joinToString(" · ")
                    if (line.isNotEmpty()) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = fadedOutlineVariantColor())

            Text(
                text = issue.displayMessage ?: stringResource(Res.string.core_ui_seerr_issue_no_description),
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurface,
            )
            Text(
                text = listOfNotNull(
                    stringResource(
                        Res.string.core_ui_seerr_issue_reported_by,
                        issue.createdBy.usernameOr(stringResource(Res.string.core_ui_seerr_issue_unknown_user)),
                    ),
                    issueDate(issue.createdAt),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )

            Text(
                text = stringResource(Res.string.core_ui_seerr_issue_comments),
                style = MaterialTheme.typography.labelLarge,
                color = colorScheme.onSurfaceVariant,
            )
            val comments = issue.followUpComments
            if (comments.isEmpty()) {
                Text(
                    text = stringResource(Res.string.core_ui_seerr_issue_no_comments),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            comments.forEach { CommentRow(it) }

            if (phase is IssueThreadPhase.Failed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = phase.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry, shape = ShapeCache.smooth12) {
                        Text(stringResource(Res.string.core_retry))
                    }
                }
            }

            if (canComment) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            stringResource(Res.string.core_ui_seerr_issue_comment_hint),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    enabled = !busy,
                    minLines = 1,
                    maxLines = 4,
                    shape = ShapeCache.smooth12,
                    colors = houseTextFieldColors(),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (canManage) {
                    val open = issue.status == SeerrIssueStatus.OPEN || issue.status == SeerrIssueStatus.UNKNOWN
                    OutlinedButton(
                        onClick = {
                            val target = !open
                            if (onSetOpenWithComment != null && draft.isNotBlank()) {
                                onSetOpenWithComment(target, draft.trim())
                                draft = ""
                            } else {
                                onSetOpen(target)
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .weight(1f)
                            .focusIndicator(),
                        shape = ShapeCache.smooth12,
                    ) {
                        Text(
                            stringResource(
                                if (open) Res.string.core_ui_seerr_issue_close else Res.string.core_ui_seerr_issue_reopen,
                            ),
                        )
                    }
                }
                if (canComment) {
                    Button(
                        colors = primaryButtonColors(),
                        onClick = {
                            onComment(draft)
                            draft = ""
                        },
                        enabled = !busy && draft.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .focusIndicator(),
                        shape = ShapeCache.smooth12,
                    ) {
                        Text(stringResource(Res.string.core_ui_seerr_issue_comment_send))
                    }
                }
            }

            if (onOpenMedia != null) {
                OutlinedButton(
                    onClick = onOpenMedia,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusIndicator(),
                    shape = ShapeCache.smooth12,
                ) {
                    Icon(
                        Tabler.Outline.ExternalLink,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.core_ui_seerr_issue_view_media))
                }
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

/**
 * Where on the title the problem is: an episode (`S1E2`, the one plain
 * `SxxExx` derivation), a season, or null for the whole title (and every
 * movie).
 */
@Composable
fun seerrIssueProblemLabel(problemSeason: Int, problemEpisode: Int): String? = when {
    problemEpisode > 0 -> episodeCode(problemSeason, problemEpisode, padded = false)
    problemSeason > 0 -> stringResource(Res.string.core_ui_seerr_season, problemSeason)
    else -> null
}

/** A user's name; Seerr lists some with nothing but an id. */
private fun SeerrUser?.usernameOr(fallback: String): String =
    this?.username?.takeIf { it.isNotBlank() } ?: fallback

/** One follow-up comment: who wrote it, when, and the text. */
@Composable
private fun CommentRow(comment: SeerrIssueComment) {
    val colorScheme = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(colorScheme.outlineVariant),
        )
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = listOfNotNull(
                    comment.user.usernameOr(stringResource(Res.string.core_ui_seerr_issue_unknown_user)),
                    issueDate(comment.createdAt),
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
            )
            Text(
                text = comment.message,
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun IssueChip(text: String, accent: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = accent,
        modifier = Modifier
            .clip(ShapeCache.smooth8)
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** An ISO stamp as "MMM d, yyyy"; null when it is blank or unparseable. */
private fun issueDate(stamp: String?): String? =
    stamp?.let { localDateFromIsoTimestamp(it) }?.let(::shortMonthDayYear)

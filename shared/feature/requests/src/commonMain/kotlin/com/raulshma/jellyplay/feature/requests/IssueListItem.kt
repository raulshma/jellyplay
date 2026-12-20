package com.raulshma.jellyplay.feature.requests

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.flatPanelElevation
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.ui.components.DotLabel
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.localDateFromIsoTimestamp
import com.raulshma.jellyplay.core.ui.components.seerr.accent
import com.raulshma.jellyplay.core.ui.components.seerr.seerrIssueStatusLabel
import com.raulshma.jellyplay.core.ui.components.seerr.seerrIssueTypeLabel
import com.raulshma.jellyplay.core.ui.components.shortMonthDayYear
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_issue_reported_by
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_issue_comment_count
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_issue_fallback_title
import org.jetbrains.compose.resources.stringResource

/**
 * One row of the Issues tab: the title the issue is reported against, its
 * type and status, the description and who reported it when. Tapping opens
 * the thread (core:ui's `SeerrIssueThreadSheet`, hosted by the screen).
 *
 * [mediaInfo] is the request rows' enrichment, read by the issue's media: it
 * lends the row its title and poster — an issue Seerr has no title for reads
 * "Issue #N" instead of guessing.
 */
@Composable
internal fun IssueListItem(
    issue: SeerrIssue,
    mediaInfo: RequestMediaInfo?,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val kind = remember(issue.media?.mediaType) { SeerrMediaKind.fromWire(issue.media?.mediaType) }
    val title = mediaInfo?.title ?: stringResource(Res.string.requests_issue_fallback_title, issue.id)
    val reportedBy = issue.createdBy?.let { user ->
        (user.username?.takeIf(String::isNotBlank) ?: user.email.takeIf(String::isNotBlank))
            ?.let { stringResource(CoreUiRes.string.core_ui_seerr_issue_reported_by, it) }
    }
    val created = remember(issue.createdAt) {
        issue.createdAt?.let { localDateFromIsoTimestamp(it) }?.let(::shortMonthDayYear)
    }
    // The thread's own count rule: the comments past the description.
    val followUps = issue.followUpComments.size
    val comments = if (followUps > 0) stringResource(Res.string.requests_issue_comment_count, followUps) else null
    val metadata = remember(issue, reportedBy, created, comments) {
        listOfNotNull(reportedBy, created, comments).joinToString(" · ")
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .focusIndicator(ShapeCache.smooth16)
            .clip(ShapeCache.smooth16)
            .clickable(onClick = onClick),
        shape = ShapeCache.smooth16,
        color = groupedItemContainerColor(),
        tonalElevation = flatPanelElevation(1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RequestsRowPoster(posterUrl = mediaInfo?.posterUrl, kind = kind, contentDescription = title)

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colorScheme.onSurface,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = seerrIssueTypeLabel(issue.issueType),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    DotLabel(
                        text = seerrIssueStatusLabel(issue.status),
                        dotColor = issue.status.accent,
                        labelColor = issue.status.accent,
                        fontWeight = FontWeight.Medium,
                    )
                }

                issue.displayMessage?.let { description ->
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (metadata.isNotEmpty()) {
                    Text(
                        text = metadata,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

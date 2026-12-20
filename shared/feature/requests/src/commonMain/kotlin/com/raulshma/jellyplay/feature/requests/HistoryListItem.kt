package com.raulshma.jellyplay.feature.requests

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.flatPanelElevation
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.model.arr.ArrDownloadOutcome
import com.raulshma.jellyplay.core.model.arr.ArrHistoryEntry
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.ui.components.DotLabel
import com.raulshma.jellyplay.feature.requests.generated.resources.Res
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_history_episodes
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_service_radarr
import com.raulshma.jellyplay.feature.requests.generated.resources.requests_service_sonarr
import org.jetbrains.compose.resources.stringResource

/**
 * One row of the History tab: a merged *arr import or failure — how it ended,
 * where in the title it landed, on which service, and when. A static row: the
 * window is a record, nothing here opens or acts.
 *
 * [ArrHistoryEntry.posterPath] is drawn only where it is an absolute URL: the
 * *arr clients return a bare filesystem path for some rows, and that is no
 * image source (the declared skip — no proxy is invented for it).
 */
@Composable
internal fun HistoryListItem(entry: ArrHistoryEntry) {
    val colorScheme = MaterialTheme.colorScheme
    val outcomeColor = historyOutcomeColor(entry.outcome)
    val serviceLabel = stringResource(
        if (entry.service == ArrServiceKind.RADARR) Res.string.requests_service_radarr else Res.string.requests_service_sonarr,
    )
    val formats = rememberRelativeTimeFormats()
    val detail = remember(entry, serviceLabel, formats) {
        listOfNotNull(
            serviceLabel,
            historyEpisodeLabel(entry),
            entry.dateUtc?.let { formatRelativeTime(it, formats) },
        ).joinToString(" · ")
    }
    val importedNote = if (entry.outcome == ArrDownloadOutcome.PARTIAL) {
        stringResource(Res.string.requests_history_episodes, entry.importedCount, entry.episodeCount)
    } else {
        null
    }
    val poster = remember(entry.posterPath) { absoluteHttpUrl(entry.posterPath) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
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
            RequestsRowPoster(
                posterUrl = poster,
                kind = if (entry.service == ArrServiceKind.RADARR) SeerrMediaKind.MOVIE else SeerrMediaKind.TV,
                contentDescription = entry.title,
            )

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colorScheme.onSurface,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    DotLabel(
                        text = stringResource(entry.outcomeLabelRes()),
                        dotColor = outcomeColor,
                        labelColor = outcomeColor,
                        fontWeight = FontWeight.Medium,
                    )
                    historyEpisodeLabel(entry)?.let { episode ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = episode,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }

                entry.episodeTitle?.takeIf(String::isNotBlank)?.let { episodeTitle ->
                    Text(
                        text = episodeTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                importedNote?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = outcomeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** How a history row's outcome reads: imported green, a partial import amber, a failure red. */
internal fun historyOutcomeColor(outcome: ArrDownloadOutcome): Color = when (outcome) {
    ArrDownloadOutcome.IMPORTED -> StatusColors.success
    ArrDownloadOutcome.PARTIAL -> StatusColors.warning
    ArrDownloadOutcome.FAILED -> StatusColors.error
}

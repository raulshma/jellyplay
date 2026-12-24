package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronDown
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.model.DetailOrigin
import com.raulshma.jellyplay.core.model.ExternalUrl
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.arr.ArrBridgeExternalServer
import com.raulshma.jellyplay.core.model.arr.ArrTitleStatus
import com.raulshma.jellyplay.core.model.arr.ArrTitleStatusRow
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.formatBytes
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_downloading_percent
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_downloading_time_left
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_episodes_count
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_open_in
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_status_chip
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_status_downloaded
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_status_missing
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_status_unreachable
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_status_untracked
import org.jetbrains.compose.resources.stringResource

/**
 * The shared external-link chip row, extracted verbatim from the Seerr
 * family's private `ExternalLinksRow` (SeerrDetailScreen) and generalized
 * from Seerr DTO ids to plain [ExternalUrl] links — the core-model
 * label + url pair the media detail already carries. Both families render
 * the same brand-tinted pill vocabulary; the brand tint is derived from the
 * link's host (TMDB / IMDb / TVDb) with a muted neutral fallback for the
 * server's other external urls, so one renderer covers both surfaces.
 *
 * The link list itself is assembled by [buildDetailExternalLinks] on the
 * media side and inline at the Seerr call site (which keeps its exact prior
 * id sources and url construction).
 */
@Composable
internal fun DetailExternalLinksRow(
    links: List<ExternalUrl>,
    modifier: Modifier = Modifier,
    // The Seerr family centers its three brand chips; the media-detail screen
    // overrides this to a start-aligned arrangement matching its chip rows.
    arrangement: Arrangement.Horizontal =
        Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    /** Live *arr download fraction; null renders no chip. */
    downloadProgressFraction: Float? = null,
    /** The direct queue row's remaining-time text; rides beside the percent. */
    downloadTimeLeft: String? = null,
    /**
     * Tier-2 compact detail: render the links as a quiet muted text row
     * (·-separated, still tappable) instead of pill chips, so the row stops
     * competing with the genre chips above it. The download fraction, when
     * present, becomes a leading muted text segment. Default false keeps
     * the chip row every other surface renders.
     */
    demoteToText: Boolean = false,
) {
    if (links.isEmpty() && downloadProgressFraction == null) return
    val uriHandler = LocalUriHandler.current
    // %% renders literally under CMP formatting — the percent sign rides the
    // %2$s arg instead. One fold for both render branches below.
    val downloadingPercent = downloadProgressFraction
        ?.let { (it.coerceIn(0f, 1f) * 100).toInt() }
    val downloadingLabel = downloadingPercent?.let { percent ->
        buildString {
            append(stringResource(Res.string.detail_arr_downloading_percent, percent, "%"))
            downloadTimeLeft?.takeIf { it.isNotBlank() }?.let { timeLeft ->
                append(" · ")
                append(stringResource(Res.string.detail_arr_downloading_time_left, timeLeft))
            }
        }
    }

    if (demoteToText) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            downloadingLabel?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            links.forEachIndexed { index, link ->
                if (index > 0 || downloadProgressFraction != null) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                Text(
                    text = link.name.ifBlank { externalLinkHost(link.url) ?: link.url },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .focusIndicator(ShapeCache.smooth8)
                        .clickable { uriHandler.openUri(link.url) }
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                )
            }
        }
        return
    }

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = arrangement,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        downloadingLabel?.let { label ->
            SuggestionChip(
                onClick = {},
                enabled = false,
                label = {
                    Text(
                        text = label,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    labelColor = MaterialTheme.colorScheme.onSurface,
                ),
                border = null,
            )
        }
        links.forEach { link ->
            SuggestionChip(
                onClick = { uriHandler.openUri(link.url) },
                label = {
                    Text(
                        text = link.name.ifBlank { externalLinkHost(link.url) ?: link.url },
                        fontWeight = FontWeight.Bold,
                    )
                },
                modifier = Modifier.focusIndicator(ShapeCache.smoothPill),
                // Neutral chrome for every host (V-25): the site identity
                // rides the chip NAME; per-brand saturated fills turned the
                // row into a garish rainbow against the muted theme.
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    labelColor = MaterialTheme.colorScheme.onSurface,
                ),
                border = null
            )
        }
    }
}

/**
 * Lowercased url host with `www.` / `api.` prefixes stripped — the dedupe key of
 * [buildDetailExternalLinks]. Null when the url carries no `scheme://`
 * authority (callers then fall back to the whole url as the key, so distinct
 * malformed entries survive and identical ones collapse).
 */
internal fun externalLinkHost(url: String): String? {
    val rest = url.substringAfter("://", "")
    if (rest.isEmpty()) return null
    val host = rest.substringBefore('/').substringBefore('?').lowercase()
    return host
        .removePrefix("www.")
        .removePrefix("api.")
        .ifEmpty { null }
}

/**
 * The media detail's merged external-link list, pure → directly
 * unit-testable (the [resolveTmdbId] pattern):
 *
 * 1. The server's [MediaDetail.externalUrls] first, in server order — they
 *    are already brand-named by the server.
 * 2. A TMDB link constructed from [resolveTmdbId] (which consults the
 *    provider ids first, then scans the external urls).
 * 3. An IMDb link constructed from [resolveImdbId], same resolution order.
 *
 * The merge dedupes by [externalLinkHost], first occurrence wins, so a
 * server-sourced TMDB/IMDb entry always outranks the constructed twin —
 * including the case where the constructed id was itself scanned off that
 * very server url ([resolveTmdbId]'s fallback) and would otherwise appear
 * twice.
 *
 * [mediaType] is the TMDB path segment ("movie" / "tv") for the constructed
 * TMDB url. [tmdbLabel] / [imdbLabel] arrive pre-resolved by the caller —
 * a pure function cannot read string resources (the `bookFormatLabel`
 * convention in the header renderer).
 *
 * The whole [detail] is passed (rather than bare `externalUrls +
 * providerIds`) so the two existing pure resolvers apply unchanged,
 * fallback branches included.
 */
internal fun buildDetailExternalLinks(
    detail: MediaDetail,
    mediaType: String,
    tmdbLabel: String,
    imdbLabel: String,
    letterboxdLabel: String? = null,
    simklLabel: String? = null,
): List<ExternalUrl> {
    val tmdbId = resolveTmdbId(detail)?.takeIf { it > 0 }
    val imdbId = resolveImdbId(detail)
    val merged = buildList {
        addAll(detail.externalUrls)
        if (tmdbId != null) {
            add(
                ExternalUrl(
                    name = tmdbLabel,
                    url = "https://www.themoviedb.org/$mediaType/$tmdbId",
                ),
            )
        }
        imdbId?.let { id ->
            add(
                ExternalUrl(
                    name = imdbLabel,
                    url = "https://www.imdb.com/title/$id",
                ),
            )
        }
        if (letterboxdLabel != null && mediaType == "movie") {
            val letterboxdUrl = when {
                imdbId != null -> "https://letterboxd.com/imdb/$imdbId"
                tmdbId != null -> "https://letterboxd.com/tmdb/$tmdbId"
                else -> null
            }
            letterboxdUrl?.let { add(ExternalUrl(name = letterboxdLabel, url = it)) }
        }
        if (simklLabel != null) {
            val simklUrl = when {
                imdbId != null -> "https://api.simkl.com/redirect?to=simkl&imdb=$imdbId"
                tmdbId != null -> "https://api.simkl.com/redirect?to=simkl&tmdb=$tmdbId&type=$mediaType"
                else -> null
            }
            simklUrl?.let { add(ExternalUrl(name = simklLabel, url = it)) }
        }
    }
    // Dedupe by host, first occurrence wins (server entry > constructed twin).
    val seenHosts = mutableSetOf<String>()
    return merged.filter { link -> seenHosts.add(externalLinkHost(link.url) ?: link.url) }
}

/**
 * The pure admission decision behind the detail screen's external-link row: the
 * preference is on, the origin is not LOCAL (an offline detail would offer
 * chips describing nothing reachable), and the merged list is non-empty.
 * Null origin (snapshot not yet landed — the section never renders then, but
 * stay defensive) counts as remote. Pure → directly unit-testable (the
 * [preferLogoTitleEnabled] pattern).
 */
internal fun detailExternalLinksVisible(
    showExternalLinks: Boolean,
    origin: DetailOrigin?,
    links: List<ExternalUrl>,
): Boolean = showExternalLinks && origin?.isLocal != true && links.isNotEmpty()

/**
 * The admin *arr status dropdown chip: one chip beside the
 * external links opening a per-instance menu — green/amber/gray dot,
 * downloaded/missing standing with episode counts or file size, the
 * path-mapping-folded on-disk path, and a tap-through to the instance's
 * title page. Rows land lazily on first open ([onFirstOpen] fires the
 * title-status load); until then the menu lists the resolved instances
 * as untracked placeholders. Bazarr instances ride the same menu as
 * configured-instance rows linking to their web UI.
 */
@Composable
internal fun ArrStatusDropdownChip(
    servers: List<ArrServerConfig>,
    rows: List<ArrTitleStatusRow>,
    bazarrServers: List<ArrBridgeExternalServer>,
    onFirstOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (servers.isEmpty() && bazarrServers.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    Box(modifier = modifier) {
        SuggestionChip(
            onClick = {
                expanded = true
                onFirstOpen()
            },
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(Res.string.detail_arr_status_chip),
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Tabler.Outline.ChevronDown,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
            },
            modifier = Modifier.focusIndicator(ShapeCache.smoothPill),
            colors = SuggestionChipDefaults.suggestionChipColors(
                containerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            border = null,
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            servers.forEach { server ->
                val row = rows.firstOrNull { it.serverId == server.id }
                val state = row?.state ?: ArrTitleStatus.UNTRACKED
                DropdownMenuItem(
                    text = {
                        ArrStatusRowContent(
                            name = server.name,
                            state = state,
                            downloadedEpisodes = row?.downloadedEpisodes,
                            totalEpisodes = row?.totalEpisodes,
                            fileSizeBytes = row?.fileSizeBytes,
                            path = row?.path,
                        )
                    },
                    leadingIcon = { ArrStatusDot(state) },
                    onClick = {
                        expanded = false
                        val webPath = row?.webPath
                        if (webPath != null) {
                            uriHandler.openUri(server.baseUrl.trimEnd('/') + webPath)
                        }
                    },
                )
            }
            bazarrServers.forEach { bazarr ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = stringResource(Res.string.detail_arr_open_in, "Bazarr"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = bazarr.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    leadingIcon = { ArrStatusDot(ArrTitleStatus.UNTRACKED) },
                    onClick = {
                        expanded = false
                        uriHandler.openUri(bazarr.baseUrl)
                    },
                )
            }
        }
    }
}

@Composable
private fun ArrStatusDot(state: ArrTitleStatus) {
    val color = when (state) {
        ArrTitleStatus.DOWNLOADED -> StatusColors.success
        ArrTitleStatus.MISSING -> StatusColors.pending
        ArrTitleStatus.UNTRACKED, ArrTitleStatus.UNREACHABLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun ArrStatusRowContent(
    name: String,
    state: ArrTitleStatus,
    downloadedEpisodes: Int?,
    totalEpisodes: Int?,
    fileSizeBytes: Long?,
    path: String?,
) {
    val statusText = when (state) {
        ArrTitleStatus.DOWNLOADED -> stringResource(Res.string.detail_arr_status_downloaded)
        ArrTitleStatus.MISSING -> stringResource(Res.string.detail_arr_status_missing)
        ArrTitleStatus.UNTRACKED -> stringResource(Res.string.detail_arr_status_untracked)
        ArrTitleStatus.UNREACHABLE -> stringResource(Res.string.detail_arr_status_unreachable)
    }
    val detailLine = listOfNotNull(
        statusText,
        if (downloadedEpisodes != null && totalEpisodes != null) {
            stringResource(Res.string.detail_arr_episodes_count, downloadedEpisodes, totalEpisodes)
        } else {
            null
        },
        fileSizeBytes?.let { it.formatBytes() },
    ).joinToString(" · ")
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = detailLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        path?.let {
            Text(
                text = it,
                style = LocalThemeAppearance.current.monoStyleOr(
                    MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Building
import com.composables.icons.tabler.outline.CalendarEvent
import com.composables.icons.tabler.outline.Cash
import com.composables.icons.tabler.outline.InfoCircle
import com.composables.icons.tabler.outline.Language
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Trophy
import com.composables.icons.tabler.outline.Wallet
import com.composables.icons.tabler.outline.World
import com.raulshma.jellyplay.core.designsystem.theme.BrandColors
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.isLightColor
import com.raulshma.jellyplay.core.model.seerr.SeerrRatings
import com.raulshma.jellyplay.core.model.seerr.SeerrReleaseDateRegion
import com.raulshma.jellyplay.core.model.seerr.SeerrReleaseDateType
import com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProvider
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.tv.FocusRestoringItemRow
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_budget
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_country
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_currently_streaming_on
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_information
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_language
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_release_date
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_revenue
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_status
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_studios
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_unknown
import com.raulshma.jellyplay.feature.details.generated.resources.detail_seerr_video
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_videos
import org.jetbrains.compose.resources.stringResource

/**
 * The Seerr detail body's information sections: the related-videos row
 * ([VideosSection]), the ratings strip + condensed metadata line
 * ([RatingsRow]/[MediaInfoCondensed], hosted by the screen header), and the
 * media-information panel ([MediaInformationSection] with its label rows,
 * release-date markers and streaming-provider logos).
 *
 * Section-split sibling of `SeerrDetailScreen.kt` (the MediaDetailBody
 * precedent): bodies moved verbatim - [VideosSection], [MediaInfoCondensed]
 * and [MediaInformationSection] widened from `private` to `internal`
 * because their callers ([SeerrDetailBody] / [SeerrDetailContent]) stayed
 * in the screen file; the row-level helpers keep `private` (single in-file
 * consumers) — except the ratings strip, whose plain-value body is `internal`
 * the media-detail family renders the same chip vocabulary; the
 * [SeerrRatings]-taking overload below is the family-local adapter). No
 * behaviour change beyond the deep-linking chips. The video CARD body is the
 * shared [YouTubeVideoCard] (DetailSectionVocabulary) — collapsed with the
 * media family's identical copy; only the row scaffolding stays family-local.
 *
 * [MediaInfoCondensed] / [MediaInformationSection] take the screen's
 * [SeerrDetailView] fold instead of the raw `movieDetail`/`tvDetail` pair:
 * they used to re-derive the union themselves (release date, runtime, genres,
 * status, studios, watch providers) — a third copy of ladders the screen
 * already carried. The precedence lives once in [SeerrDetailView.of].
 */
@Composable
internal fun VideosSection(
    videos: List<SeerrRelatedVideo>,
    onVideoClick: (SeerrRelatedVideo) -> Unit,
) {
    val uniqueVideos = remember(videos) {
        videos.distinctBy { it.key }.filter { !it.key.isNullOrBlank() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(Res.string.detail_section_videos),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        FocusRestoringItemRow(
            items = uniqueVideos,
            key = { it.key!! },
            contentType = { "video" },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) { video ->
            YouTubeVideoCard(
                video = video,
                fallbackLabel = stringResource(Res.string.detail_seerr_video),
                onClick = { onVideoClick(video) },
            )
        }
    }
}

@Composable
private fun RatingsRow(ratings: SeerrRatings?) {
    if (ratings == null) return
    RatingsRow(
        critics = ratings.rt?.criticsScore,
        audience = ratings.rt?.audienceScore,
        imdb = ratings.imdb?.criticsScore ?: ratings.imdb?.rating,
        tmdb = ratings.tmdb?.rating,
        rtUrl = ratings.rt?.url,
        imdbUrl = ratings.imdb?.url,
        tmdbUrl = ratings.tmdb?.url,
    )
}

/**
 * The shared ratings strip, extracted verbatim from the Seerr family's
 * private `RatingsRow` and widened from a [SeerrRatings] payload to PLAIN
 * values — the [DetailExternalRatings] tuple the media-detail family's
 * enrichment resolves (Seerr first, TMDB-only fallback) and the same leg
 * fields the Seerr payload carries, so one renderer covers both surfaces.
 * Chips deep-link to the provider when their source carries a url (the
 * [DetailExternalLinksRow] click vocabulary: [LocalUriHandler] + the TV
 * focus indicator); url-less chips stay plain labels, exactly as before.
 *
 * The chips flow (`FlowRow`) instead of the former hand-rolled scrolling
 * `Row`: with the four short chips either shape renders on one line at every
 * realistic width, and the flow shape lets the strip nest as a group inside
 * the media header's metadata FlowRow and the plugin ratings row's
 * merged FlowRow.
 *
 * Rendering order — RT critics, RT audience, IMDb, TMDB — is the
 * [externalRatingChipSources] contract, pinned by DetailRatingsBlockTest.
 */
@Composable
internal fun RatingsRow(
    critics: Int?,
    audience: Int?,
    imdb: Float?,
    tmdb: Float?,
    modifier: Modifier = Modifier,
    rtUrl: String? = null,
    imdbUrl: String? = null,
    tmdbUrl: String? = null,
    /** The OMDb awards line — rendered as the row's last badge when non-null. */
    awards: String? = null,
) {
    val chips = externalRatingChipSources(
        DetailExternalRatings(
            critics = critics,
            audience = audience,
            imdb = imdb,
            tmdb = tmdb,
            rtUrl = rtUrl,
            imdbUrl = imdbUrl,
            tmdbUrl = tmdbUrl,
        ),
    )
    if (chips.isEmpty() && awards == null) return
    val uriHandler = LocalUriHandler.current

    FlowRow(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        chips.forEach { chip ->
            when {
                // Rotten Tomatoes Critics — a text RT badge in the strip's
                // brand-badge grammar (V-24; the 🍅 emoji clashed with the
                // monochrome iconography everywhere else).
                chip.critics != null -> RatingChip(url = chip.rtUrl) {
                    Box(
                        modifier = Modifier
                            .background(BrandColors.rt, ShapeCache.smooth4)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "RT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = Color.White
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${chip.critics}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Rotten Tomatoes Audience — same RT badge, with an "aud"
                // suffix so the pair never reads as the same score twice.
                chip.audience != null -> RatingChip(url = chip.rtUrl) {
                    Box(
                        modifier = Modifier
                            .background(BrandColors.rt, ShapeCache.smooth4)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "RT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = Color.White
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${chip.audience}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = "aud",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // IMDb
                chip.imdb != null -> RatingChip(url = chip.imdbUrl) {
                    Box(
                        modifier = Modifier
                            .background(BrandColors.imdb, ShapeCache.smooth4)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "IMDb",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = formatRatingOneDecimal(chip.imdb),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // TMDb
                chip.tmdb != null -> RatingChip(url = chip.tmdbUrl) {
                    // The badge background is a fixed mint-green (#90CEA1), which is light in
                    // every theme variant, so the onSurface token (light in dark theme) would be
                    // low-contrast. Derive the text color from the badge's own luminance instead.
                    val tmdbBadgeColor = BrandColors.tmdbBackground
                    val tmdbBadgeText = remember(tmdbBadgeColor) {
                        if (isLightColor(tmdbBadgeColor)) Color.Black else Color.White
                    }
                    Box(
                        modifier = Modifier
                            .background(tmdbBadgeColor, ShapeCache.smooth4)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "TMDB",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = tmdbBadgeText
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    // One-decimal vote, NOT a percent (V-24): as a percent
                    // this chip duplicated the RT critics percent whenever
                    // both landed on 100 ("🍅100% ☆100%").
                    Text(
                        text = formatRatingOneDecimal(chip.tmdb),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // The OMDb awards badge — the row's last chip, truncated to one line
        // (the full line rides the content description for screen readers;
        // a tap without a deep link reads nothing more). Only composed when
        // the plugin's awards leg answered — no empty badge, ever.
        if (awards != null) {
            RatingChip(
                url = null,
                contentDescription = awards,
            ) {
                Icon(
                    imageVector = Tabler.Outline.Trophy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = 4.dp).size(18.dp),
                )
                Text(
                    text = awards,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = AwardsBadgeMaxWidth),
                )
            }
        }
    }
}

/** The awards badge's one-line width cap — long award lists ellipsize inside it. */
private val AwardsBadgeMaxWidth = 220.dp

/**
 * One chip shell of the shared strip: a vertically-centered row that gains the
 * click + TV-focus vocabulary only when it carries a deep link (the
 * [DetailExternalLinksRow] pattern); url-less chips render exactly as the
 * former non-clickable strip did. [contentDescription] (the awards badge's
 * full-text leg) replaces the chip's screen-reader text when set.
 */
@Composable
private fun RatingChip(
    url: String?,
    contentDescription: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val focusState = rememberTvFocusState(focusedScale = 1.05f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .then(
                if (url != null) {
                    Modifier
                        .then(focusState.focusModifier)
                        .then(Modifier.tvFocusIndicator(focusState, ShapeCache.smoothPill))
                        .clickable { uriHandler.openUri(url) }
                } else {
                    Modifier
                },
            )
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
        content = content,
    )
}

@Composable
internal fun MediaInfoCondensed(
    view: SeerrDetailView,
    ratings: SeerrRatings?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RatingsRow(ratings)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val releaseDate = view.releaseDate
            releaseDate?.take(4)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }

            val runtime = view.runtime
            if (runtime != null && runtime > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                    shape = ShapeCache.smooth4
                ) {
                    Text(
                        text = "${runtime}m",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            val genres = view.genres
            if (genres.isNotEmpty()) {
                Text(
                    text = genres.take(2).joinToString(", ") { it.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun MediaInformationSection(
    view: SeerrDetailView,
    streamingRegion: String = "US",
    discoverRegion: String = "US",
    seerrServerUrl: String = "",
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(Res.string.detail_seerr_information),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Column(
            modifier = Modifier
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MediaInfoRow(stringResource(Res.string.detail_seerr_status), view.status ?: stringResource(Res.string.detail_seerr_unknown), Tabler.Outline.InfoCircle)

            val releaseDate = view.releaseDate
            if (view.isMovie) {
                ReleaseDateRow(releaseDate, view.releases, discoverRegion)
            } else {
                MediaInfoRow(stringResource(Res.string.detail_seerr_release_date), releaseDate ?: stringResource(Res.string.detail_seerr_unknown), Tabler.Outline.CalendarEvent)
            }

            if (view.isMovie) {
                view.revenue?.takeIf { it > 0 }?.let {
                    MediaInfoRow(stringResource(Res.string.detail_seerr_revenue), formatUsCurrency(it), Tabler.Outline.Cash)
                }
                view.budget?.takeIf { it > 0 }?.let {
                    MediaInfoRow(stringResource(Res.string.detail_seerr_budget), formatUsCurrency(it), Tabler.Outline.Wallet)
                }
            }

            val language = view.language
            if (language != null) {
                MediaInfoRow(stringResource(Res.string.detail_seerr_language), languageDisplayName(language) ?: language, Tabler.Outline.Language)
            }

            val productionCountries = view.productionCountries
            if (productionCountries.isNotEmpty()) {
                val countryText = productionCountries.joinToString(", ") { country ->
                    val flag = getFlagEmoji(country.iso31661)
                    if (flag != null) "$flag ${country.name}" else country.name
                }
                MediaInfoRow(stringResource(Res.string.detail_seerr_country), countryText, Tabler.Outline.World)
            }

            // The name-mapping moved into SeerrDetailView.of (the studios
            // fold) — the section renders the folded list as-is.
            val studios = view.studios
            if (studios.isNotEmpty()) {
                MediaInfoRow(stringResource(Res.string.detail_seerr_studios), studios.joinToString(", "), Tabler.Outline.Building)
            }

            val watchProviders = view.watchProviders
            val regionProviders = watchProviders.find { it.iso31661 == streamingRegion }
            val streamingProviders = regionProviders?.streaming.orEmpty()
            if (streamingProviders.isNotEmpty()) {
                StreamingProvidersRow(streamingProviders, streamingRegion, seerrServerUrl)
            }
        }
    }
}

@Composable
private fun ReleaseDateRow(
    releaseDate: String?,
    releases: List<SeerrReleaseDateRegion>,
    discoverRegion: String,
) {
    val filteredReleases = remember(releases, discoverRegion) {
        releases
            .find { it.iso31661 == discoverRegion }
            ?.releaseDates
            .orEmpty()
            .filter { it.type in renderedReleaseTypes }
            .distinctBy { it.type }
            .sortedBy { it.type.value }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Tabler.Outline.CalendarEvent,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column {
            Text(
                text = stringResource(Res.string.detail_seerr_release_date),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = releaseDate ?: stringResource(Res.string.detail_seerr_unknown),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                    lineHeight = 20.sp
                )
                if (filteredReleases.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    filteredReleases.forEach { release ->
                        ReleaseTypeIcon(release.type)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseTypeIcon(type: SeerrReleaseDateType) {
    // Mapping table lives in SeerrDetailUtils (releaseTypePresentation);
    // only the Icon shell stays in composition.
    val presentation = releaseTypePresentation(type) ?: return
    Icon(
        imageVector = presentation.icon,
        contentDescription = stringResource(presentation.labelRes),
        modifier = Modifier.size(16.dp),
        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    )
}

@Composable
private fun StreamingProvidersRow(
    providers: List<SeerrWatchProvider>,
    region: String,
    seerrServerUrl: String = "",
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Tabler.Outline.PlayerPlay,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column {
            Text(
                text = stringResource(Res.string.detail_seerr_currently_streaming_on),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                providers.forEach { provider ->
                    // TMDB-shape decoding lives in SeerrDetailUtils
                    // (seerrProviderLogoUrl); only the logo shell composes.
                    val logoUrl = seerrProviderLogoUrl(provider.logoPath, seerrServerUrl)
                    if (logoUrl != null) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(ShapeCache.smooth8)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                        ) {
                            MediaImage(
                                url = logoUrl,
                                contentDescription = provider.name,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                size = rememberDpDecodeSize(32.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaInfoRow(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                lineHeight = 20.sp
            )
        }
    }
}

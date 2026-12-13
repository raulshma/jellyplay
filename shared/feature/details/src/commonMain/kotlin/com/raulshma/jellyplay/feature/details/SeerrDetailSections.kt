package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.filled.Apple
import com.composables.icons.tabler.filled.Star
import com.composables.icons.tabler.outline.Building
import com.composables.icons.tabler.outline.CalendarEvent
import com.composables.icons.tabler.outline.Cash
import com.composables.icons.tabler.outline.InfoCircle
import com.composables.icons.tabler.outline.Language
import com.composables.icons.tabler.outline.NorthStar
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Trophy
import com.composables.icons.tabler.outline.Wallet
import com.composables.icons.tabler.outline.World
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.seerr.SeerrRatings
import com.raulshma.jellyplay.core.ui.animation.horizontalFadingEdges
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
import com.raulshma.jellyplay.feature.details.generated.resources.detail_rating_cd_imdb
import com.raulshma.jellyplay.feature.details.generated.resources.detail_rating_cd_rt_audience
import com.raulshma.jellyplay.feature.details.generated.resources.detail_rating_cd_rt_critics
import com.raulshma.jellyplay.feature.details.generated.resources.detail_rating_cd_tmdb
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
import org.jetbrains.compose.resources.StringResource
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
 * merged FlowRow. The beside-poster placement passes [scrollable]
 * instead: one non-wrapping line in a horizontally scrolling row whose
 * trailing edge fades while chips remain off-screen (the strip must
 * never wrap into a second line inside the narrow identity column, and
 * the fade is the scroll cue).
 *
 * Rendering order — RT critics, RT audience, IMDb, TMDB — is the
 * [externalRatingChipSources] contract, pinned by DetailRatingsBlockTest.
 *
 * Each chip is icon-only: the source's GLYPH (tomato / popcorn / star /
 * north-star — see [RatingSourceIcon]) beside the score, never the source
 * name as visible text, so the compact strip fits the beside-poster
 * identity column on phones. The name + score still ride the chip's
 * content description for screen readers. [compact] (the header / Seerr
 * placements) shrinks the pill one step (padding, glyph, score type); the
 * plugin ratings row passes false so its merged chips keep the
 * TagChip height of the plugin sources beside them.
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
    compact: Boolean = true,
    /**
     * Single-line horizontally scrolling row with fading edges (the
     * beside-poster identity column, where four chips + awards overflow
     * the column width). False keeps the wrapping [FlowRow] (full-width
     * placements and the plugin merge).
     */
    scrollable: Boolean = false,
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

    // Neutral pill chips (the TagChip grammar the plugin ratings row and
    // genre pills already use): a muted source GLYPH beside a bold score on
    // one translucent pill. The former saturated brand-color mini-badges
    // (RT red / IMDb yellow / TMDB mint rectangles) clashed with everything
    // around them — meta row, track pills, genre chips are all neutral —
    // so the source identity rides a monochrome glyph alone (the name
    // survives as the chip's content description). The RT pair separates
    // by glyph (tomato critics / popcorn audience), retiring the muted
    // "aud" suffix the two text chips needed.
    // The chip sequence both row shapes render (a plain lambda: no
    // RowScope/FlowRowScope member is used inside).
    val chipsContent: @Composable () -> Unit = {
        chips.forEach { chip ->
            // The chip plan emits one score per chip, so the source fold is
            // total here; the null arm is unreachable by construction.
            val source = ratingChipSource(chip) ?: return@forEach
            val (url, scoreText, labelRes) = when (source) {
                RatingChipSource.RT_CRITICS -> RatingChipPlan(
                    chip.rtUrl,
                    "${chip.critics}%",
                    Res.string.detail_rating_cd_rt_critics,
                )
                RatingChipSource.RT_AUDIENCE -> RatingChipPlan(
                    chip.rtUrl,
                    "${chip.audience}%",
                    Res.string.detail_rating_cd_rt_audience,
                )
                RatingChipSource.IMDB -> RatingChipPlan(
                    chip.imdbUrl,
                    formatRatingOneDecimal(chip.imdb!!),
                    Res.string.detail_rating_cd_imdb,
                )
                RatingChipSource.TMDB -> RatingChipPlan(
                    chip.tmdbUrl,
                    // One-decimal vote, NOT a percent (V-24): as a percent
                    // this chip duplicated the RT critics percent whenever
                    // both landed on 100 ("🍅100% ☆100%").
                    formatRatingOneDecimal(chip.tmdb!!),
                    Res.string.detail_rating_cd_tmdb,
                )
            }
            RatingChip(
                url = url,
                compact = compact,
                contentDescription = stringResource(labelRes, scoreText),
            ) {
                RatingSourceIcon(source = source, compact = compact)
                RatingScoreText(text = scoreText, compact = compact)
            }
        }

        // The OMDb awards badge — the row's last chip, truncated to one line
        // (the full line rides the content description for screen readers;
        // a tap without a deep link reads nothing more). Only composed when
        // the plugin's awards leg answered — no empty badge, ever.
        if (awards != null) {
            RatingChip(
                url = null,
                compact = compact,
                contentDescription = awards,
            ) {
                Icon(
                    imageVector = Tabler.Outline.Trophy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp),
                )
                Text(
                    text = awards,
                    style = if (compact) {
                        MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    } else {
                        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = AwardsBadgeMaxWidth),
                )
            }
        }
    }
    if (scrollable) {
        // One line, horizontally scrollable: the viewport is the caller's
        // width (fillMaxWidth) and the fading edges cue the overflow —
        // trailing fade while chips remain beyond the right edge,
        // leading fade once scrolled, neither when everything fits
        // (horizontalFadingEdges reads the ScrollState in draw).
        val scrollState = rememberScrollState()
        Row(
            // Fading edges OUTSIDE the scroll: after horizontalScroll the
            // draw bounds would be the content's (the gradient would sit
            // at the content end, offscreen — device-verified hard clip).
            modifier = modifier
                .fillMaxWidth()
                .horizontalFadingEdges(scrollState, length = 24.dp)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chipsContent()
        }
    } else {
        FlowRow(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chipsContent()
        }
    }
}

/** One rating chip's render plan: deep link, score text, a11y label resource. */
private data class RatingChipPlan(
    val url: String?,
    val scoreText: String,
    val labelRes: StringResource,
)

/** The awards badge's one-line width cap — long award lists ellipsize inside it. */
private val AwardsBadgeMaxWidth = 220.dp

/**
 * The muted source GLYPH of a rating pill — the icon-only replacement for
 * the former "RT" / "IMDb" / "TMDB" text labels. RT critics wears the
 * tomato and RT audience the popcorn bucket (the pair's canonical
 * glyphs, so the two scores never read as duplicates); IMDb wears the
 * filled star its ratings are denominated in, TMDB the outline
 * north-star (a four-point star, distinct from IMDb's solid five-point
 * at badge size). All four ride the pill's neutral onSurfaceVariant
 * tint — the saturated brand fills were retired with the text labels.
 * Decorative: the chip's content description carries the source name.
 */
@Composable
private fun RatingSourceIcon(source: RatingChipSource, compact: Boolean) {
    val imageVector = when (source) {
        // Tabler's filled apple is the tomato emoji's silhouette (round
        // fruit, leaf on top) — the hand-drawn tomato variants all read
        // as droplet/flame at badge size on device (Poco pass), so the
        // critics glyph is the shipped fruit instead of a custom one.
        RatingChipSource.RT_CRITICS -> Tabler.Filled.Apple
        RatingChipSource.RT_AUDIENCE -> RtPopcornIcon
        RatingChipSource.IMDB -> Tabler.Filled.Star
        RatingChipSource.TMDB -> Tabler.Outline.NorthStar
    }
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(if (compact) 14.dp else 16.dp),
    )
}

/** The bold score leg of a rating pill (one type step down when compact). */
@Composable
private fun RatingScoreText(text: String, compact: Boolean) {
    Text(
        text = text,
        style = if (compact) {
            MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
        } else {
            MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
        },
        color = MaterialTheme.colorScheme.onSurface,
    )
}


/**
 * Rotten Tomatoes audience glyph: a popcorn bucket — three kernel bumps
 * along the top edge of a tapered trapezoid. Tabler ships no popcorn
 * either; at badge size the solid silhouette (bumps + bucket) is the
 * read, so no stripe cut-outs.
 */
private val RtPopcornIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "RtPopcorn",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            // Bucket — trapezoid narrowing toward the base, carrying most
            // of the glyph's height so the shape reads "bucket" first.
            moveTo(4.8f, 11.5f)
            lineTo(19.2f, 11.5f)
            lineTo(17.2f, 21.8f)
            lineTo(6.8f, 21.8f)
            close()
            // Kernels — three SMALL bumps (circles as cubic arcs) scalloping
            // the bucket's top edge; the centre rides highest. Oversized
            // kernels merged into a dome at badge size (device-verified).
            moveTo(12f, 6.9f)
            curveTo(13.3f, 6.9f, 14.3f, 7.9f, 14.3f, 9.2f)
            curveTo(14.3f, 10.5f, 13.3f, 11.5f, 12f, 11.5f)
            curveTo(10.7f, 11.5f, 9.7f, 10.5f, 9.7f, 9.2f)
            curveTo(9.7f, 7.9f, 10.7f, 6.9f, 12f, 6.9f)
            close()
            moveTo(16.2f, 8.5f)
            curveTo(17.5f, 8.5f, 18.5f, 9.5f, 18.5f, 10.8f)
            curveTo(18.5f, 12.1f, 17.5f, 13.1f, 16.2f, 13.1f)
            curveTo(14.9f, 13.1f, 13.9f, 12.1f, 13.9f, 10.8f)
            curveTo(13.9f, 9.5f, 14.9f, 8.5f, 16.2f, 8.5f)
            close()
            moveTo(7.8f, 8.5f)
            curveTo(9.1f, 8.5f, 10.1f, 9.5f, 10.1f, 10.8f)
            curveTo(10.1f, 12.1f, 9.1f, 13.1f, 7.8f, 13.1f)
            curveTo(6.5f, 13.1f, 5.5f, 12.1f, 5.5f, 10.8f)
            curveTo(5.5f, 9.5f, 6.5f, 8.5f, 7.8f, 8.5f)
            close()
        }
    }.build()
}

/**
 * One chip shell of the shared strip: a neutral pill (clip → translucent
 * onSurface container → TV focus → click → padding, the TagChip chain the
 * plugin ratings row renders through) that gains the click + TV-focus
 * vocabulary only when it carries a deep link (the
 * [DetailExternalLinksRow] pattern); url-less chips render exactly as the
 * former non-clickable strip did. [contentDescription] (the awards badge's
 * full-text leg) replaces the chip's screen-reader text when set.
 */
@Composable
private fun RatingChip(
    url: String?,
    contentDescription: String? = null,
    compact: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val focusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        modifier = Modifier
            .clip(ShapeCache.smooth16)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
            .then(
                if (url != null) {
                    Modifier
                        .then(focusState.focusModifier)
                        .then(Modifier.tvFocusIndicator(focusState, ShapeCache.smooth16))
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
            )
            .padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 4.dp else 6.dp,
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

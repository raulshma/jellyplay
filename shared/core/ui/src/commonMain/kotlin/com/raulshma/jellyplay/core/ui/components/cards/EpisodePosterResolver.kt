package com.raulshma.jellyplay.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType

/**
 * Resolved image inputs for a [PosterCard]. See [rememberEpisodeCardImage].
 *
 * @param aspectRatio aspect ratio of the image [imageUrl] actually points at —
 *   the item's own [MediaItem.posterAspectRatio] when the card shows the item's
 *   Primary, or the typical shape of the series art when an episode falls back
 *   to it (the item's own ratio describes the landscape episode still, not the
 *   portrait poster being shown). Uniform layouts ignore this; the masonry view
 *   uses it to size each card from its image.
 */
@Immutable
data class PosterCardImage(
    val imageUrl: String,
    val fallbackUrls: List<String>,
    val blurHash: String?,
    val showSeriesBadge: Boolean,
    val aspectRatio: Float = 2f / 3f,
    /**
     * True when [imageUrl] is the item's OWN Primary artwork — the exact
     * bitmap the detail destination's poster slot renders (`urls.poster(item)`).
     * False when the card shows series art in the item's place (episode →
     * series poster/backdrop, art-less season → series poster): those cards
     * must NOT pass a `poster_<id>` shared-element key, or the card → detail
     * morph (ADR-0025 decision 6) flies the series artwork into bounds that
     * land on a different image — a blank placeholder flight and an
     * image swap at landing (device pass 2026-12-14 fix verification,
     * Home Upcoming episode card). Gate keys on this field; the morph then
     * falls back to the shared-axis nav transition, never a wrong morph.
     */
    val showsItemOwnPoster: Boolean = false,
)

/**
 * Series-artwork fallback for a season whose own poster isn't available (e.g.
 * a season whose library scan never generated season artwork). Returns the
 * parent series' poster URL (resolved from [item] — the resolver picks the
 * series id and its image tag) when [item] is a season with a
 * [MediaItem.seriesId]; an empty list otherwise. Used by card/list paths that
 * don't go through [rememberEpisodeCardImage] (list rows, thumb card).
 */
fun MediaItem.seriesImageFallback(resolve: (MediaItem) -> String): List<String> =
    if (mediaType == MediaType.SEASON && !seriesId.isNullOrBlank()) {
        listOf(resolve(this))
    } else {
        emptyList()
    }

/**
 * [remember]-wrapped [seriesImageFallback] for the list/thumb card paths. The
 * memo is keyed on the fields that affect the result (the item's type, its
 * [MediaItem.seriesId], and the resolver identity) so a prefetch merge that
 * produces a new item reference doesn't invalidate the fallback list each
 * pass. Returns an empty list for non-seasons, so callers can pass it
 * unconditionally as a `fallbackUrls` arg.
 */
@Composable
fun MediaItem.rememberSeriesImageFallback(seriesPosterResolver: (MediaItem) -> String): List<String> =
    remember(mediaType, seriesId, seriesPosterResolver) { seriesImageFallback(seriesPosterResolver) }

/**
 * Picks the image shown on a poster card. Shared by the home rows and the
 * library grid so episodes and seasons render identically in both.
 *
 * For episodes the item's own Jellyfin "Primary" image is a landscape scene
 * grab (essentially a still from the episode), which reads as a backdrop in a
 * 2:3 poster slot — other Jellyfin clients instead show the parent series'
 * poster. When [item] is an episode with a [MediaItem.seriesId], the fallback
 * chain is: series Primary (poster) → series Backdrop → episode own Primary.
 * A series that has a Backdrop but no Primary (common for brand-new additions
 * whose library scan has not yet generated a poster crop) therefore still
 * renders an identifiable image instead of a blank card. The episode's own
 * primary image is the last-resort fallback so a series with no images at all
 * still renders the episode still. The episode's primary blurhash is dropped
 * (it describes the landscape still, not the portrait poster we now show).
 *
 * For seasons the season's own Primary stays the card image (season covers are
 * proper posters), but the parent series' poster is appended to the URL
 * fallback chain so a season without its own artwork (or whose poster 404s)
 * still shows the show's poster instead of a blank card.
 *
 * The series-name title + S# E# chip ([PosterCard]'s `showEpisodeSeriesBadge`)
 * is forced on for any episode card, since the poster now identifies the show
 * rather than the episode.
 *
 * @param itemImageUrl resolves the item's own primary image URL (e.g.
 *  `viewModel.getImageUrl(item.id)`).
 * @param seriesPosterResolver resolves the series' poster URL FROM [item] —
 *  the resolver picks the series id AND its image tag (e.g.
 *  `artwork::seriesPoster` over [com.raulshma.jellyplay.core.data.util.ArtworkUrls]),
 *  so a re-uploaded series poster mints a new URL on these cards too.
 * @param seriesBackdropResolver resolves a series' backdrop URL by id, used as
 *  the middle fallback when a series has no Primary image. Pass `{ "" }` to
 *  skip the backdrop step. (Id-level by design: the model carries no series
 *  backdrop tag, so there is nothing to thread here.)
 * @param fallbackImageUrls builder-supplied fallbacks (e.g. album art for
 *  music). Empty by default.
 * @param showEpisodeSeriesBadge the caller's default badge preference; ignored
 *  for episodes (always on).
 */
@Composable
fun rememberEpisodeCardImage(
    item: MediaItem,
    itemImageUrl: String,
    seriesPosterResolver: (MediaItem) -> String,
    seriesBackdropResolver: (String) -> String = { "" },
    fallbackImageUrls: List<String> = emptyList(),
    showEpisodeSeriesBadge: Boolean = false,
): PosterCardImage {
    return remember(item, itemImageUrl, seriesPosterResolver, seriesBackdropResolver, showEpisodeSeriesBadge) {
        val isEpisode = item.mediaType == MediaType.EPISODE
        val isSeason = item.mediaType == MediaType.SEASON
        val seriesId = item.seriesId
        val usesSeriesImage = isEpisode || isSeason
        val seriesPoster = if (usesSeriesImage && !seriesId.isNullOrBlank()) {
            seriesPosterResolver(item)
        } else ""
        val seriesBackdrop = if (usesSeriesImage && !seriesId.isNullOrBlank() && seriesPoster.isBlank()) {
            seriesBackdropResolver(seriesId)
        } else ""
        when {
            isEpisode && seriesPoster.isNotBlank() -> PosterCardImage(
                imageUrl = seriesPoster,
                fallbackUrls = if (itemImageUrl.isNotBlank()) listOf(itemImageUrl) + fallbackImageUrls else fallbackImageUrls,
                blurHash = null,
                showSeriesBadge = true,
                aspectRatio = 2f / 3f,
            )
            isEpisode && seriesBackdrop.isNotBlank() -> PosterCardImage(
                // Series has a Backdrop but no Primary (common for freshly-added
                // series whose library scan hasn't generated a poster yet). Use
                // the backdrop as the card image and fall through to the episode
                // still if the backdrop URL also 404s at fetch time.
                imageUrl = seriesBackdrop,
                fallbackUrls = if (itemImageUrl.isNotBlank()) listOf(itemImageUrl) + fallbackImageUrls else fallbackImageUrls,
                blurHash = null,
                showSeriesBadge = true,
                aspectRatio = 16f / 9f,
            )
            isEpisode -> PosterCardImage(
                // No series poster or backdrop available — keep the episode still
                // and still badge it so the card identifies the show by name.
                imageUrl = itemImageUrl,
                fallbackUrls = fallbackImageUrls,
                blurHash = item.blurHashes.primary,
                showSeriesBadge = true,
                aspectRatio = item.posterAspectRatio,
                showsItemOwnPoster = true,
            )
            isSeason && itemImageUrl.isBlank() && seriesPoster.isNotBlank() -> PosterCardImage(
                // No season artwork at all — show the series poster outright.
                imageUrl = seriesPoster,
                fallbackUrls = if (seriesBackdrop.isNotBlank()) listOf(seriesBackdrop) + fallbackImageUrls else fallbackImageUrls,
                blurHash = null,
                showSeriesBadge = false,
            )
            isSeason && itemImageUrl.isBlank() && seriesBackdrop.isNotBlank() -> PosterCardImage(
                imageUrl = seriesBackdrop,
                fallbackUrls = fallbackImageUrls,
                blurHash = null,
                showSeriesBadge = false,
                aspectRatio = 16f / 9f,
            )
            isSeason -> PosterCardImage(
                // Season poster first; the parent series poster/backdrop are the
                // fetch-time fallbacks when the season's own image 404s.
                imageUrl = itemImageUrl,
                fallbackUrls = buildList {
                    if (seriesPoster.isNotBlank()) add(seriesPoster)
                    if (seriesBackdrop.isNotBlank()) add(seriesBackdrop)
                    addAll(fallbackImageUrls)
                },
                blurHash = item.blurHashes.primary,
                showSeriesBadge = false,
                aspectRatio = item.posterAspectRatio,
                showsItemOwnPoster = true,
            )
            else -> PosterCardImage(
                imageUrl = itemImageUrl,
                fallbackUrls = fallbackImageUrls,
                blurHash = item.blurHashes.primary,
                showSeriesBadge = showEpisodeSeriesBadge,
                aspectRatio = item.posterAspectRatio,
                showsItemOwnPoster = true,
            )
        }
    }
}

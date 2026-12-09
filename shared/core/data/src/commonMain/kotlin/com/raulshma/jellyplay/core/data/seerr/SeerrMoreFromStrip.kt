package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrCategorizedDiscover
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.model.TmdbGenres
import com.raulshma.jellyplay.core.model.TmdbNamedRef
import com.raulshma.jellyplay.core.model.seerr.SEERR_PERSON_CATEGORY
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromFeed
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromRow
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromRowKind
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromState
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.network.api.TmdbApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Per-row cap on a "More from…" strip (the discover routes' first page is 20). */
private const val STRIP_ROW_CAP = 20

/**
 * Deep module for one host page's "More from…" strip: bind the feed, read
 * the categorized-discover rows (resolving TMDB ids by name where the page
 * has none), and the collection-person derivations. Not a Koin type: each
 * ViewModel constructs it over its own scope, the [SeerrTitleIssues] shape.
 */
class SeerrMoreFromStrip(
    private val scope: CoroutineScope,
    private val discover: SeerrCategorizedDiscover,
    private val support: SeerrRequestSupport,
    private val tmdb: TmdbApiClient,
) {
    private val _state = MutableStateFlow<SeerrMoreFromState>(SeerrMoreFromState.Hidden)

    /** The strip state — a warm StateFlow (no upstream to idle out, unlike the combine-backed holders). */
    val state: StateFlow<SeerrMoreFromState> = _state.asStateFlow()

    /**
     * Names the feed the page shows and resolves it; re-binding the same
     * feed is a no-op (a recomposition or a section re-configure must not
     * re-read). A bind that resolves to nothing lands [SeerrMoreFromState.Hidden].
     */
    fun bind(feed: SeerrMoreFromFeed) {
        val current = _state.value
        val bound = when (current) {
            is SeerrMoreFromState.Ready -> current.feed
            else -> null
        }
        if (bound == feed) return
        if (current is SeerrMoreFromState.Loading && _feed == feed) return
        _feed = feed
        _state.value = SeerrMoreFromState.Loading
        scope.launch {
            val resolved = runCatching { resolve(feed) }.getOrNull()
            if (_feed != feed) return@launch
            _state.value = resolved ?: SeerrMoreFromState.Hidden
        }
    }

    /** Clears the bound feed (the section/page went away) — back to [SeerrMoreFromState.Hidden]. */
    fun unbind() {
        _feed = null
        _state.value = SeerrMoreFromState.Hidden
    }

    private var _feed: SeerrMoreFromFeed? = null

    private suspend fun resolve(feed: SeerrMoreFromFeed): SeerrMoreFromState.Ready? =
        when (feed) {
            is SeerrMoreFromFeed.Genre -> resolveGenre(feed)
            is SeerrMoreFromFeed.Studio -> resolveStudio(feed)
            is SeerrMoreFromFeed.Tag -> resolveTag(feed)
            is SeerrMoreFromFeed.Person -> resolvePerson(feed)
            is SeerrMoreFromFeed.Collection -> resolveCollection(feed)
        }

    private suspend fun resolveGenre(feed: SeerrMoreFromFeed.Genre): SeerrMoreFromState.Ready? {
        // TMDB genre ids differ per kind (movie Action 28 vs TV Action &
        // Adventure 10759) — resolve the name in each kind's own table.
        val name = feed.name.trim()
        val movieId = TmdbGenres.movie.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
        val tvId = TmdbGenres.tv.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
        val rows = mutableListOf<SeerrMoreFromRow>()
        if (movieId != null) {
            categoryRow("movie", SeerrDiscoverCategory.GENRE, movieId, SeerrMoreFromRowKind.MOVIES)
                ?.let { rows += it }
        }
        if (tvId != null) {
            categoryRow("tv", SeerrDiscoverCategory.GENRE, tvId, SeerrMoreFromRowKind.TV)
                ?.let { rows += it }
        }
        if (rows.isEmpty()) return null
        val presetId = movieId ?: tvId ?: return null
        return SeerrMoreFromState.Ready(
            feed = feed,
            rows = rows,
            seeAllCategory = SeerrDiscoverCategory.GENRE.wire,
            seeAllCategoryId = presetId,
            seeAllMediaType = if (movieId != null) "movie" else "tv",
            seeAllTitle = name,
        )
    }

    private suspend fun resolveStudio(feed: SeerrMoreFromFeed.Studio): SeerrMoreFromState.Ready? {
        val name = feed.name.trim()
        val company = bestMatch(tmdb.searchCompanies(name).getOrDefault(emptyList()), name)
        if (company != null) {
            val rows = listOfNotNull(
                categoryRow("movie", SeerrDiscoverCategory.STUDIO, company.id, SeerrMoreFromRowKind.MOVIES),
                categoryRow("tv", SeerrDiscoverCategory.STUDIO, company.id, SeerrMoreFromRowKind.TV),
            )
            if (rows.isNotEmpty()) {
                return SeerrMoreFromState.Ready(
                    feed = feed,
                    rows = rows,
                    seeAllCategory = SeerrDiscoverCategory.STUDIO.wire,
                    seeAllCategoryId = company.id,
                    seeAllMediaType = "movie",
                    seeAllTitle = name,
                )
            }
        }
        // TV studios are networks on TMDB — the network leg is the fallback.
        val network = bestMatch(tmdb.searchNetworks(name).getOrDefault(emptyList()), name)
            ?: return null
        val tvRow = categoryRow("tv", SeerrDiscoverCategory.NETWORK, network.id, SeerrMoreFromRowKind.TV)
            ?: return null
        return SeerrMoreFromState.Ready(
            feed = feed,
            rows = listOf(tvRow),
            seeAllCategory = SeerrDiscoverCategory.NETWORK.wire,
            seeAllCategoryId = network.id,
            seeAllMediaType = "tv",
            seeAllTitle = name,
        )
    }

    private suspend fun resolveTag(feed: SeerrMoreFromFeed.Tag): SeerrMoreFromState.Ready? {
        val name = feed.name.trim()
        val keywords = discover.searchKeywords(name).getOrDefault(emptyList())
        val keyword = keywords.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: keywords.firstOrNull()
            ?: return null
        val rows = listOfNotNull(
            categoryRow("movie", SeerrDiscoverCategory.KEYWORD, keyword.id, SeerrMoreFromRowKind.MOVIES),
            categoryRow("tv", SeerrDiscoverCategory.KEYWORD, keyword.id, SeerrMoreFromRowKind.TV),
        )
        if (rows.isEmpty()) return null
        return SeerrMoreFromState.Ready(
            feed = feed,
            rows = rows,
            seeAllCategory = SeerrDiscoverCategory.KEYWORD.wire,
            seeAllCategoryId = keyword.id,
            seeAllMediaType = "movie",
            seeAllTitle = keyword.name,
        )
    }

    private suspend fun resolvePerson(feed: SeerrMoreFromFeed.Person): SeerrMoreFromState.Ready? {
        val personId = feed.tmdbId?.takeIf { it > 0 }
            ?: bestMatch(tmdb.searchPeople(feed.name.trim()).getOrDefault(emptyList()), feed.name.trim())?.id
            ?: return null
        val credits = discover.getPersonCredits(personId).getOrNull() ?: return null
        // Cast credits precede crew in the read; a title both acted in and
        // crewed shows once (its cast entry).
        val items = credits.map { it.item }
            .distinctBy { it.id to it.mediaType }
            .take(STRIP_ROW_CAP)
        if (items.isEmpty()) return null
        return SeerrMoreFromState.Ready(
            feed = feed,
            rows = listOf(SeerrMoreFromRow(SeerrMoreFromRowKind.PERSON, items)),
            seeAllCategory = SEERR_PERSON_CATEGORY,
            seeAllCategoryId = personId,
            seeAllMediaType = "movie",
            seeAllTitle = feed.name,
        )
    }

    private suspend fun resolveCollection(feed: SeerrMoreFromFeed.Collection): SeerrMoreFromState.Ready? {
        val collectionId = feed.tmdbCollectionId?.takeIf { it > 0 } ?: return null
        val collection = support.getCollection(collectionId).getOrNull() ?: return null
        val missing = collection.parts.filter { part ->
            part.id !in feed.libraryTmdbIds && !part.isKnownPresent
        }.take(STRIP_ROW_CAP)
        if (missing.isEmpty()) return null
        return SeerrMoreFromState.Ready(
            feed = feed,
            rows = listOf(SeerrMoreFromRow(SeerrMoreFromRowKind.COLLECTION, missing)),
        )
    }

    private suspend fun categoryRow(
        mediaType: String,
        category: SeerrDiscoverCategory,
        id: Int,
        kind: SeerrMoreFromRowKind,
    ): SeerrMoreFromRow? {
        val items = discover.discoverByCategory(mediaType, category, id, 1)
            .getOrDefault(emptyList())
            .take(STRIP_ROW_CAP)
        return if (items.isEmpty()) null else SeerrMoreFromRow(kind, items)
    }

    /** A part Seerr already knows as present or in flight — not "missing". */
    private val SeerrSearchItem.isKnownPresent: Boolean
        get() = when (mediaInfo?.status) {
            SeerrMediaStatus.AVAILABLE,
            SeerrMediaStatus.PARTIALLY_AVAILABLE,
            SeerrMediaStatus.PENDING,
            SeerrMediaStatus.PROCESSING,
            -> true
            else -> false
        }

    companion object {
        /** Exact-name hit first (case-insensitive), else the search's top hit. */
        fun bestMatch(candidates: List<TmdbNamedRef>, name: String): TmdbNamedRef? =
            candidates.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: candidates.firstOrNull()
    }
}

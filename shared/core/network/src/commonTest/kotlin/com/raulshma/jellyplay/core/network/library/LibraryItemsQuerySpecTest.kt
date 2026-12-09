package com.raulshma.jellyplay.core.network.library

import com.raulshma.jellyplay.core.model.ItemKindFilter
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlayedStatus
import com.raulshma.jellyplay.core.model.SortOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the commonMain query-spec builders ([buildMediaItemsQuerySpec] and
 * siblings): the per-endpoint request assembly the library clients now
 * derive their `/Items` queries from. These are the decisions that were
 * previously hand-mirrored in `LibraryApiClientImpl` (SDK enums) — played-status/resumable filter
 * mapping, sort field+order derivation, kind include/exclude resolution,
 * empty-collection omission, the rating floor, paging and field projections —
 * so a value pinned here is a value the adapter puts on the wire.
 */
class LibraryItemsQuerySpecTest {

    // ── buildMediaItemsQuerySpec ──────────────────────────────────────────

    @Test
    fun `default filters parse the default sort and exclude season and episode`() {
        val spec = buildMediaItemsQuerySpec(
            parentId = "lib-1",
            filters = LibraryFilters(),
            studioIds = null,
            startIndex = 0,
            limit = 40,
            searchTerm = null,
            kindFilter = ItemKindFilter(),
        )
        // SortOption.YEAR_DESC default: "ProductionYear,SortName", Descending.
        assertEquals(listOf("ProductionYear", "SortName"), spec.sortBy)
        assertEquals(true, spec.sortOrderDescending)
        assertEquals("lib-1", spec.parentId)
        assertEquals(0, spec.startIndex)
        assertEquals(40, spec.limit)
        assertEquals(true, spec.recursive)
        // No media types requested → kinds unconstrained, both excludes on
        // (includeEpisodes defaults false).
        assertNull(spec.includeKinds)
        assertEquals(listOf("Season", "Episode"), spec.excludeKinds)
        // No played-status/resumable/rating/term dimension active.
        assertNull(spec.itemFilters)
        assertNull(spec.hasSubtitles)
        assertNull(spec.hasTrailer)
        assertNull(spec.minCommunityRating)
        assertNull(spec.searchTerm)
        assertNull(spec.genres)
        assertNull(spec.years)
        assertNull(spec.tags)
        assertNull(spec.studioIds)
        // The library grid renders genres → the genres-extended projection.
        assertEquals(listOf("Overview", "PrimaryImageAspectRatio", "ProviderIds", "Genres"), spec.fields)
    }

    @Test
    fun `played status maps onto IsPlayed and IsUnplayed and composes with IsResumable`() {
        fun filters(status: PlayedStatus, resumable: Boolean? = null) =
            LibraryFilters(playedStatus = status, isResumable = resumable)

        assertEquals(
            listOf("IsPlayed"),
            buildMediaItemsQuerySpec("p", filters(PlayedStatus.PLAYED), null, 0, 10, null, ItemKindFilter())
                .itemFilters,
        )
        assertEquals(
            listOf("IsUnplayed"),
            buildMediaItemsQuerySpec("p", filters(PlayedStatus.UNPLAYED), null, 0, 10, null, ItemKindFilter())
                .itemFilters,
        )
        assertNull(
            buildMediaItemsQuerySpec("p", filters(PlayedStatus.ALL), null, 0, 10, null, ItemKindFilter())
                .itemFilters,
        )
        // IsResumable appends after the status token and stands alone when
        // the status is ALL; an explicit `false` is a stored "off" (no filter).
        assertEquals(
            listOf("IsPlayed", "IsResumable"),
            buildMediaItemsQuerySpec("p", filters(PlayedStatus.PLAYED, resumable = true), null, 0, 10, null, ItemKindFilter())
                .itemFilters,
        )
        assertEquals(
            listOf("IsResumable"),
            buildMediaItemsQuerySpec("p", filters(PlayedStatus.ALL, resumable = true), null, 0, 10, null, ItemKindFilter())
                .itemFilters,
        )
        assertNull(
            buildMediaItemsQuerySpec("p", filters(PlayedStatus.ALL, resumable = false), null, 0, 10, null, ItemKindFilter())
                .itemFilters,
        )
    }

    @Test
    fun `presence filters map onto the hasSubtitles and hasTrailer params only when true`() {
        // Standalone /Items params (not ItemFilter tokens): true = only items
        // with subtitles / a trailer. Either dimension stands alone.
        val both = buildMediaItemsQuerySpec(
            "p",
            LibraryFilters(hasSubtitles = true, hasTrailer = true),
            null, 0, 10, null, ItemKindFilter(),
        )
        assertEquals(true, both.hasSubtitles)
        assertEquals(true, both.hasTrailer)

        val onlySubtitles = buildMediaItemsQuerySpec(
            "p",
            LibraryFilters(hasSubtitles = true),
            null, 0, 10, null, ItemKindFilter(),
        )
        assertEquals(true, onlySubtitles.hasSubtitles)
        assertNull(onlySubtitles.hasTrailer)

        // A stored `false` is the tri-state "off" — omitted, exactly like null.
        val off = buildMediaItemsQuerySpec(
            "p",
            LibraryFilters(hasSubtitles = false, hasTrailer = false),
            null, 0, 10, null, ItemKindFilter(),
        )
        assertNull(off.hasSubtitles)
        assertNull(off.hasTrailer)
        assertNull(buildMediaItemsQuerySpec("p", LibraryFilters(), null, 0, 10, null, ItemKindFilter()).hasSubtitles)
    }

    @Test
    fun `sort order normalizes case-insensitively with an ascending fallback`() {
        fun orderOf(option: SortOption) = buildMediaItemsQuerySpec(
            parentId = null,
            filters = LibraryFilters(sortBy = option),
            studioIds = null,
            startIndex = 0,
            limit = 10,
            searchTerm = null,
            kindFilter = ItemKindFilter(),
        ).sortOrderDescending

        assertEquals(true, orderOf(SortOption.YEAR_DESC))
        assertEquals(false, orderOf(SortOption.SORT_NAME))
        assertEquals(false, orderOf(SortOption.ALBUM))
    }

    @Test
    fun `media types map to include kinds and prune the excludes they cover`() {
        fun spec(filters: LibraryFilters, kindFilter: ItemKindFilter = ItemKindFilter()) =
            buildMediaItemsQuerySpec(null, filters, null, 0, 10, null, kindFilter)

        // Season explicitly included → only Episode excluded; with episodes
        // included too the exclude list empties and the param is omitted
        // (wire-identical on the adapter: the SDK's UrlBuilder emits zero
        // params for an empty collection).
        val withSeason = spec(LibraryFilters(mediaTypes = listOf(MediaType.MOVIE, MediaType.SEASON)))
        assertEquals(listOf("Movie", "Season"), withSeason.includeKinds)
        assertEquals(listOf("Episode"), withSeason.excludeKinds)
        val withEpisodes = spec(
            LibraryFilters(mediaTypes = listOf(MediaType.SEASON, MediaType.EPISODE)),
            kindFilter = ItemKindFilter(includeEpisodes = true),
        )
        assertEquals(listOf("Season", "Episode"), withEpisodes.includeKinds)
        assertNull(withEpisodes.excludeKinds)

        // includeEpisodes keeps Episode out of the excludes without an
        // explicit include (the section-mode shape).
        val episodesAllowed = spec(LibraryFilters(mediaTypes = listOf(MediaType.SERIES)), ItemKindFilter(includeEpisodes = true))
        assertEquals(listOf("Season"), episodesAllowed.excludeKinds)

        // UNKNOWN maps to null ("do not constrain") and an all-UNKNOWN input
        // normalizes to an omitted param.
        assertNull(spec(LibraryFilters(mediaTypes = listOf(MediaType.UNKNOWN))).includeKinds)
        // MUSIC folds to "Audio" (toWireItemKind's contract).
        assertEquals(
            listOf("Audio"),
            spec(LibraryFilters(mediaTypes = listOf(MediaType.MUSIC, MediaType.UNKNOWN))).includeKinds,
        )
    }

    @Test
    fun `name dimensions pass through non-empty and the rating floor drops zero`() {
        val spec = buildMediaItemsQuerySpec(
            parentId = "lib-1",
            filters = LibraryFilters(
                genres = listOf("Sci-Fi", "Drama"),
                years = listOf(1982, 2017),
                tags = listOf("sync"),
                minRating = 7.5f,
            ),
            studioIds = listOf("studio-a", "studio-b"),
            startIndex = 24,
            limit = 24,
            searchTerm = "blade",
            kindFilter = ItemKindFilter(),
        )
        assertEquals(listOf("Sci-Fi", "Drama"), spec.genres)
        assertEquals(listOf(1982, 2017), spec.years)
        assertEquals(listOf("sync"), spec.tags)
        assertEquals(listOf("studio-a", "studio-b"), spec.studioIds)
        assertEquals(7.5, spec.minCommunityRating)
        assertEquals(24, spec.startIndex)
        assertEquals(24, spec.limit)
        assertEquals("blade", spec.searchTerm)

        // The empty/off corners: every dimension omits its parameter.
        val off = buildMediaItemsQuerySpec(
            parentId = null,
            filters = LibraryFilters(genres = emptyList(), years = emptyList(), minRating = 0f),
            studioIds = emptyList(),
            startIndex = 0,
            limit = 10,
            searchTerm = "   ",
            kindFilter = ItemKindFilter(),
        )
        assertNull(off.genres)
        assertNull(off.years)
        assertNull(off.minCommunityRating)
        assertNull(off.studioIds)
        assertNull(off.searchTerm)
    }

    @Test
    fun `an unparseable sort key omits sortBy rather than sending junk`() {
        val spec = buildMediaItemsQuerySpec(
            parentId = null,
            filters = LibraryFilters(sortBy = SortOption.RANDOM), // "Random" parses
            studioIds = null,
            startIndex = 0,
            limit = 10,
            searchTerm = null,
            kindFilter = ItemKindFilter(),
        )
        assertEquals(listOf("Random"), spec.sortBy)

        // parseItemSortList drops unknown tokens; an all-unknown compound key
        // therefore produces no sortBy param at all (both adapters omit it).
        assertEquals(
            emptyList(),
            parseItemSortList("NotARealSortKey,AlsoFake"),
        )
    }

    // ── the list-shaped drill-downs ───────────────────────────────────────

    @Test
    fun `search hints pass the term through verbatim and normalize kinds`() {
        val spec = buildSearchHintsQuerySpec(
            query = "blade",
            mediaTypes = listOf(MediaType.MOVIE, MediaType.UNKNOWN),
            limit = 12,
            startIndex = 0,
        )
        assertEquals("blade", spec.searchTerm)
        assertEquals(listOf("Movie"), spec.includeKinds)
        assertEquals(12, spec.limit)
        assertEquals(0, spec.startIndex)
        assertEquals(true, spec.recursive)
        assertEquals(listOf("Overview", "PrimaryImageAspectRatio", "ProviderIds"), spec.fields)
        assertNull(spec.parentId)
        assertNull(spec.itemFilters)

        // null and empty media types both omit the param; a blank term is
        // still sent verbatim (the caller decides blank-gating — getMediaItems
        // blanks, search does not).
        assertNull(buildSearchHintsQuerySpec("x", null, 5, 0).includeKinds)
        assertNull(buildSearchHintsQuerySpec("x", emptyList(), 5, 0).includeKinds)
        assertEquals("", buildSearchHintsQuerySpec("", null, 5, 0).searchTerm)
    }

    @Test
    fun `favorites pin the IsFavorite filter over optionally narrowed kinds`() {
        val spec = buildFavoritesQuerySpec(
            mediaTypes = listOf(MediaType.MOVIE, MediaType.SERIES),
            limit = 30,
            startIndex = 60,
        )
        assertEquals(listOf("IsFavorite"), spec.itemFilters)
        assertEquals(listOf("Movie", "Series"), spec.includeKinds)
        assertEquals(30, spec.limit)
        assertEquals(60, spec.startIndex)
        assertEquals(true, spec.recursive)
        assertEquals(listOf("Overview", "PrimaryImageAspectRatio", "ProviderIds"), spec.fields)
        assertNull(buildFavoritesQuerySpec(null, 30, 0).includeKinds)
    }

    @Test
    fun `the genre drill-down targets genreIds and projects no fields`() {
        val spec = buildItemsByGenreQuerySpec(
            genreId = "genre-7",
            mediaTypes = listOf(MediaType.MOVIE),
            startIndex = 3,
            limit = 9,
        )
        assertEquals(listOf("genre-7"), spec.genreIds)
        assertEquals(listOf("Movie"), spec.includeKinds)
        assertEquals(3, spec.startIndex)
        assertEquals(9, spec.limit)
        assertEquals(true, spec.recursive)
        // Pre-spec shape kept: the genre drill-down sends NO fields param.
        assertNull(spec.fields)
    }

    @Test
    fun `the studio drill-down targets studioIds with the list projection`() {
        val spec = buildItemsByStudioQuerySpec(
            studioId = "studio-9",
            mediaTypes = null,
            startIndex = 1,
            limit = 2,
        )
        assertEquals(listOf("studio-9"), spec.studioIds)
        assertNull(spec.includeKinds)
        assertEquals(1, spec.startIndex)
        assertEquals(2, spec.limit)
        assertEquals(listOf("Overview", "PrimaryImageAspectRatio", "ProviderIds"), spec.fields)
    }

    // ── the resume rows (getContinueWatching / getContinueReading / NextUp) ──

    @Test
    fun `the resume spec narrows to books only when asked`() {
        val video = buildResumeQuerySpec(limit = 16, kinds = null)
        assertEquals(16, video.limit)
        assertNull(video.includeKinds, "the video resume row sends no kind constraint")
        assertEquals(HOME_ROW_PROJECTION_FIELDS, video.fields, "the home rows project the card-overlay reads")
        assertNull(video.parentId)
        assertNull(video.sortBy)

        val books = buildResumeQuerySpec(limit = 8, kinds = listOf("Book"))
        assertEquals(8, books.limit)
        assertEquals(listOf("Book"), books.includeKinds, "books narrow server-side via includeItemTypes")
        assertEquals(HOME_ROW_PROJECTION_FIELDS, books.fields)
    }

    @Test
    fun `the resume spec carries no classic-rows wire narrowing`() {
        // True 1:1 (#168): the video resume row sends the exact pre-12 wire
        // shape in BOTH modes — the spec has no classic-rows knob; classic
        // rows drop the 12.x Series/Season rollups in the client-side fold
        // (toFilteredResumeRows), never on the wire. Books keep their
        // server-side narrowing.
        val video = buildResumeQuerySpec(limit = 20, kinds = null)

        assertNull(video.includeKinds)
        assertEquals(20, video.limit)
        assertEquals(HOME_ROW_PROJECTION_FIELDS, video.fields)
    }

    @Test
    fun `the resume spec defaults excludeActiveSessions off and threads it when asked`() {
        // Default preserves the legacy wire: the flag rides the request as
        // the server's own default (false), so batch + refresh arms agree
        // even when the pref has never been written.
        assertEquals(false, buildResumeQuerySpec(limit = 20, kinds = null).excludeActiveSessions)

        val excluding = buildResumeQuerySpec(limit = 20, kinds = null, excludeActiveSessions = true)
        assertEquals(true, excluding.excludeActiveSessions, "the toggle must reach the resume query")
    }

    @Test
    fun `the child-image cover probe targets photos newest-first with the aspect-ratio projection`() {
        val spec = buildChildItemImagesQuerySpec(parentId = "folder-1", limit = 12)
        assertEquals("folder-1", spec.parentId)
        assertEquals(listOf("Photo"), spec.includeKinds)
        assertEquals(12, spec.limit)
        assertEquals(listOf("DateCreated"), spec.sortBy)
        assertEquals(true, spec.sortOrderDescending)
        // NOT the list projection — the cover fold reads no Overview.
        assertEquals(listOf("PrimaryImageAspectRatio"), spec.fields)
    }
}

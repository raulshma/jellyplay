package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * One page of media items plus the server's total count. [serverPageCount] is
 * how many rows the server put on THIS page, before any client-side parental
 * filter: the number a pager or chapter-chain sweep advances its start index
 * by. Filtered [items] can be shorter (or empty on an all-rated-out page), so
 * stepping by [items].size would repeat or stop early.
 */
@Immutable
@Serializable
data class SearchResult(
    val items: List<MediaItem>,
    val totalRecordCount: Int,
    val startIndex: Int,
    val serverPageCount: Int = items.size,
)

@Immutable
@Serializable
data class HomeSection(
    val id: String,
    val title: String,
    val type: HomeSectionType,
    val items: List<MediaItem>,
    val seedItem: MediaItem? = null,
    /**
     * For per-library sections (currently LATEST_MEDIA), the Jellyfin library
     * (folder) id backing this row. `null` for every other section type. The
     * home UI uses this to apply per-library visibility overrides via the
     * inline section-config sheet — matching the Settings → Configure Libraries
     * screen semantics. See [HomeSectionType.isConfigurable] and
     * `libraryHomeSectionOverrides` in `AppearanceScreenPreferences`.
     */
    val libraryId: String? = null,
    /**
     * For LATEST_MEDIA sections, the backing library's `collectionType`
     * (e.g. "tvshows", "movies", "music", "boxsets", "books"). Used by the
     * "See All" action to reproduce the same item set the home row showed —
     * mapping collectionType to the right leaf item type and sort (tvshows →
     * episodes by DateAdded; music/boxsets/books/folders →
     * DateLastContentAdded; else DateAdded). `null` for every other section
     * type.
     */
    val collectionType: String? = null,
    /**
     * Items for a SEERR-sourced Discover row (`discover_<rowId>`), rendered
     * with the request-capable TMDB card instead of the poster row. Mutually
     * exclusive with [items] by construction (a row is one source or the
     * other); empty for every non-Seerr section. Additive with a default, so
     * persisted Room snapshots decode unchanged.
     */
    val seerrItems: List<com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem> = emptyList(),
    /**
     * Entries for a PLUGIN_ROW section (`jellyplay_<instanceId>` — the
     * companion server plugin's seasonal row today, admin-defined custom rows
     * once they become listable): the plugin's scraped list resolved against
     * the local library. An entry with a non-null [JellyPlayRowEntry.localItem]
     * renders as a native media card; one without renders as a compact
     * title+year fallback tile. Mutually exclusive with [items] by
     * construction (same one-source-per-row rule as [seerrItems]); empty for
     * every non-plugin section. Additive with a default, so persisted Room
     * snapshots decode unchanged.
     */
    val jellyPlayRowEntries: List<JellyPlayRowEntry> = emptyList(),
)

/**
 * One entry of a plugin-sourced home row — the model-side shape the home
 * fetcher maps the plugin's wire row item (the network layer's
 * JellyPlayRowItem: title/year/ids, kept beside the plugin api client) into:
 * the entry's `localItemId` resolved to the full library [MediaItem] (native
 * card), or left unresolved (compact title+year fallback tile — the row never
 * invents remote-image loading for unmatched entries).
 */
@Immutable
@Serializable
data class JellyPlayRowEntry(
    val title: String,
    val year: String? = null,
    /** The matched library item; null when the plugin matched nothing locally. */
    val localItem: MediaItem? = null,
)

/**
 * Result of a home-sections fetch. [sections] are the rendered rows (empty
 * sections are dropped). [failedSectionTypes] records the section *types*
 * that actually errored (403/500/network), so the UI can surface a partial-
 * failure banner only for real failures — never for sections that legitimately
 * returned zero items (e.g. no Continue Watching history).
 */
@Immutable
@Serializable
data class HomeSectionsResult(
    val sections: List<HomeSection>,
    val failedSectionTypes: Set<HomeSectionType> = emptySet(),
    /**
     * The plugin-curated hero billboards (`jellyplay/hero`), already
     * resolved to full [CuratedHeroEntry]s by the home fetcher (unresolved
     * ids dropped) in the plugin's serve order. Rendered AHEAD of the local
     * hero candidates; empty = gated off / unconfigured / unresolvable — the
     * hero silently falls back to its local pool. Additive with a default, so
     * persisted Room snapshots decode unchanged.
     */
    val curatedHero: List<CuratedHeroEntry> = emptyList(),
)

/**
 * One plugin-curated hero billboard (the companion server plugin's
 * `hero` feature): the curated item id resolved to the full library
 * [MediaItem] (the same batched ids read the plugin rows resolve through, so
 * the candidate carries local art and per-item UserData), plus the optional
 * headline/subhead overrides. A null [headline]/[subhead] renders the item's
 * own metadata exactly as the local hero does.
 */
@Immutable
@Serializable
data class CuratedHeroEntry(
    val item: MediaItem,
    val headline: String? = null,
    val subhead: String? = null,
)

@Immutable
@Serializable
data class RecommendationResult(
    val items: List<MediaItem>,
    val seedItem: MediaItem?,
)

@Immutable
@Serializable
enum class HomeSectionType {
    CONTINUE_WATCHING,
    CONTINUE_READING,
    NEXT_UP,
    /**
     * Unaired episodes across the followed series (`GET /Shows/Upcoming`)
     * — the watch-state-independent complement to Next Up. Renders through the
     * standard poster chassis; cards carry an air-date chip.
     */
    UPCOMING,
    /**
     * The My Media library-tiles row — one non-poster tile per Jellyfin
     * library (jellyfin-web's SmallLibraryTiles). The only non-poster home
     * shape: renders through the [com.raulshma.jellyplay.core.model.home]
     * chassis's tiles arm, items being the libraries mapped to FOLDER-typed
     * [MediaItem]s (id = library id, name = library name) by the assembler.
     */
    MY_MEDIA,
    RECENTLY_ADDED,
    LATEST_MEDIA,
    FAVORITES,
    LIVE_TV,
    DOWNLOADED,
    RECOMMENDATIONS,
    PINNED,
    /**
     * User-configured discover rows (Jellyfin catalog queries and Seerr/TMDB
     * discovery, one [DiscoverRowConfig] per rendered row). Dynamic identity:
     * each row is its own section under `discover_<rowId>` (see
     * [descriptor]); renders nothing while zero rows are enabled.
     */
    DISCOVER,
    /**
     * Rows sourced from the jellyfin-plugin-jellyplay companion server
     * plugin, fetched through the JellyPlayHomeSectionSources
     * home-fetcher leaf (network layer) and gated by the plugin's capability
     * registry — never by user layout config ([isConfigurable] is false, like
     * PINNED: the row appears exactly when the probe says AVAILABLE && the
     * row feature is on, and is silently absent otherwise). Dynamic identity:
     * the seasonal row is `jellyplay_seasonal`, an admin-defined titled row
     * `jellyplay_custom_<title>` (see [descriptor]). Entries ride
     * [HomeSection.jellyPlayRowEntries], not [HomeSection.items].
     */
    PLUGIN_ROW,
    /**
     * Dated removals from the companion plugin's Leaving Soon snapshot
     * (Maintainerr/Reclaimerr) — soonest-first poster row,
     * gated by the `leaving-soon` feature like PLUGIN_ROW but
     * user-configurable like the catalog rows.
     */
    LEAVING_SOON,
    ;

    /**
     * Identity (display strings, configurability, network row id/title) is
     * owned by the [descriptor] — these accessors delegate there so existing
     * consumers keep compiling unchanged.
     */
    val displayName: String get() = descriptor.displayName

    /** See [descriptor]; delegates. */
    val description: String get() = descriptor.description

    /**
     * Whether this section type can be toggled/reordered by the user via the
     * home layout configuration (Settings → Home Screen Layout, or long-press
     * on a home section title). Non-configurable types (FAVORITES, PINNED, …)
     * are driven by other surfaces and never show the configure affordance.
     * Delegates to [descriptor].
     */
    val isConfigurable: Boolean get() = descriptor.isConfigurable

    companion object {
        /**
         * The configurable types in DEFAULT ORDER. Mirrors
         * [HomeSectionDescriptor.isConfigurable] but is spelled out because the
         * list order defines the default home section order — deriving it from
         * `entries` would silently reshuffle defaults. This list stays the
         * wire-safe authority (persisted layouts reference it);
         * [com.raulshma.jellyplay.core.model.home.HomeRowModules.defaultOrder]
         * is its registry-side derivation, pinned equal by HomeRowModulesTest.
         */
        val CONFIGURABLE = listOf(
            CONTINUE_WATCHING,
            CONTINUE_READING,
            NEXT_UP,
            // Upcoming rides beside Next Up (its watch-state
            // complement); My Media follows it. Registry order = default
            // layout order — a persisted order missing either re-inserts it
            // at this default position (the order union).
            UPCOMING,
            MY_MEDIA,
            LATEST_MEDIA,
            RECENTLY_ADDED,
            RECOMMENDATIONS,
            // Appended last: a persisted order missing DISCOVER re-inserts it
            // at this default position (the order union), so existing layouts
            // keep their relative order and gain the new section at the end.
            DISCOVER,
            // Appended after DISCOVER: same order-union re-insertion.
            LEAVING_SOON,
        )
    }
}

/**
 * The kind of source backing a user-pinned home section. Determines which
 * Jellyfin endpoint is queried to populate the row.
 */
@Immutable
@Serializable
enum class PinnedSectionType {
    COLLECTION,
    PLAYLIST,
    FAVORITES,
    GENRE,
    STUDIO,
    ;

    val displayName: String
        get() = when (this) {
            COLLECTION -> "Collection"
            PLAYLIST -> "Playlist"
            FAVORITES -> "Favorites"
            GENRE -> "Genre"
            STUDIO -> "Studio"
        }
}

/**
 * A user-pinned home section. The [id] is a stable composite key
 * ("${type.name}_${sourceId}") used for ordering/keying in the home list and
 * the management screen; [sourceId] is the Jellyfin item id (collection,
 * playlist, genre or studio). FAVORITES uses a sentinel source id.
 */
@Immutable
@Serializable
data class PinnedHomeSection(
    val type: PinnedSectionType,
    val sourceId: String,
    val title: String,
) {
    val id: String get() = "${type.name}_$sourceId"

    companion object {
        const val FAVORITES_SOURCE_ID = "__favorites__"
    }
}

@Immutable
@Serializable
data class LibraryFolder(
    val id: String,
    val name: String,
    val collectionType: String? = null,
    val type: String? = null,
)

@Immutable
@Serializable
data class Genre(
    val id: String,
    val name: String,
)

@Immutable
@Serializable
data class Studio(
    val id: String,
    val name: String,
)

@Immutable
@Serializable
enum class LibraryViewMode {
    GRID,
    LIST,
    THUMB,
    MASONRY,
    ;

    /**
     * The mode the view-cycle tap advances to next: GRID → THUMB → LIST →
     * MASONRY → GRID. Single source of truth so every surface that cycles the
     * library view mode (the library action chip row, the appearance settings
     * picker) stays in the same order.
     */
    val next: LibraryViewMode
        get() = when (this) {
            GRID -> THUMB
            THUMB -> LIST
            LIST -> MASONRY
            MASONRY -> GRID
        }
}

/**
 * Picks a sensible default [LibraryViewMode] for a library folder based on its
 * server-configured [collectionType]. This is the server-driven default — it
 * respects the admin's library-type choice so a music library shows as a list,
 * not the same poster grid as movies. Users can still override per-folder via
 * the toolbar toggle (see [LibraryViewModel.loadViewMode] precedence).
 *
 * - music → LIST (tracks/albums are best browsed as rows)
 * - musicvideos / homevideos / trailers → THUMB (16:9 landscape grid)
 * - movies / tvshows / boxsets / photos / unknown → GRID (poster grid; photo
 *   folders already render as 1:1 squares via PhotoGridCard)
 */
fun LibraryFolder.defaultViewMode(): LibraryViewMode = when (collectionType) {
    "music" -> LibraryViewMode.LIST
    "musicvideos", "homevideos", "trailers" -> LibraryViewMode.THUMB
    else -> LibraryViewMode.GRID
}

/**
 * Client-side grouping key for the library / section grid. When non-NONE, the
 * loaded items are grouped under sticky section headers by this dimension,
 * preserving server sort within each group.
 */
@Immutable
@Serializable
enum class GroupBy {
    NONE,
    NAME,
    TYPE,
    GENRE,
    YEAR,
}

/**
 * Context injected into [com.raulshma.jellyplay.feature.library.LibraryViewModel]
 * when the Library screen is opened from a home-section "See All" action. It
 * scopes the paged query and pre-applies a sort / media-type filter without
 * touching the persisted per-folder library state. `parentId = null` means the
 * global catalog (e.g. a global "Recently Added" row); non-null scopes to a
 * specific library folder (e.g. a per-library "Latest Media" row).
 */
@Immutable
@Serializable
data class LibrarySectionContext(
    val title: String,
    val parentId: String? = null,
    val collectionType: String? = null,
    val sortBy: String? = null,
    val mediaTypes: List<MediaType> = emptyList(),
    // Pre-applied genre/tag filter (by name) for a detail-screen chip deep-link.
    // The library query filters by name, so these carry a single name each.
    val genre: String? = null,
    val tag: String? = null,
)

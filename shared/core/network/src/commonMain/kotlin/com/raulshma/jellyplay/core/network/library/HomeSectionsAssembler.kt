package com.raulshma.jellyplay.core.network.library

import com.raulshma.jellyplay.core.model.HomeSection
import com.raulshma.jellyplay.core.model.HomeSectionQuery
import com.raulshma.jellyplay.core.model.HomeSectionsResult
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.network.NetworkLog
import com.raulshma.jellyplay.core.network.api.ApiException
import com.raulshma.jellyplay.core.model.LibraryFolder
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.RecommendationResult
import com.raulshma.jellyplay.core.model.descriptor
import com.raulshma.jellyplay.core.model.home.ContinueWatchingRowRule

/**
 * Pure assembly of [HomeSectionsResult] from already-fetched sub-call
 * results — the section-building/ordering half of the jvmShared
 * `LibraryApiClientImpl.getHomeSections`, extracted so
 * commonTest can pin it without a server.
 *
 * Emission order (verbatim from the JVM impl):
 * Continue Watching → Continue Reading → Next Up → Upcoming → My Media → one
 * Latest Media row per
 * library (folder order) → Recently Added (inserted right after the LAST
 * Latest Media row) → Recommendations (or the suggestions fallback when it
 * comes back empty) → user-pinned sections appended last. Section *types* that
 * errored are collected in `failedSectionTypes`; a section that legitimately
 * returned zero items is NOT a failure.
 *
 * The fetch-side pieces (concurrency, the TTL sub-call caches, the music
 * folder filter, the pinned-section item resolution) stay in the client —
 * this class only decides what the fetched data turns into.
 */
internal class HomeSectionsAssemblyInputs(
    val query: HomeSectionQuery,
    val continueWatchingResult: Result<List<MediaItem>> = Result.success(emptyList()),
    val continueReadingResult: Result<List<MediaItem>> = Result.success(emptyList()),
    val nextUpResult: Result<List<MediaItem>> = Result.success(emptyList()),
    /** The unaired-episodes sub-call result (empty when disabled/empty). */
    val upcomingResult: Result<List<MediaItem>> = Result.success(emptyList()),
    /** The Leaving Soon snapshot items (empty when disabled/gated off). */
    val leavingSoonResult: Result<List<MediaItem>> = Result.success(emptyList()),
    val foldersResult: Result<List<LibraryFolder>> = Result.success(emptyList()),
    /** Latest-media sub-results in folder order (music folders already filtered out by the caller). */
    val latestPerFolder: List<Pair<LibraryFolder, Result<List<MediaItem>>>> = emptyList(),
    /** Null when the RECOMMENDATIONS section is disabled. */
    val recommendationsResult: Result<RecommendationResult>? = null,
    /**
     * Suggestions fallback for a successful-but-empty recommendations result
     * (the JVM impl calls `getSearchSuggestions(limit = 20)` there). The
     * caller pre-fetches it only when applicable, so assembly stays pure.
     */
    val suggestions: List<MediaItem> = emptyList(),
    val pinnedSections: List<HomeSection> = emptyList(),
    /**
     * User-configured JELLYFIN discover rows, already built as sections by the
     * fetcher (row order preserved). Emitted ahead of the pinned sections so
     * OrderHomeSectionsUseCase's stable sort places the DISCOVER block at the
     * user's configured type position with rows in config order.
     */
    val discoverSections: List<HomeSection> = emptyList(),
    /**
     * Plugin-sourced rows (PLUGIN_ROW — the seasonal row today), already
     * built as sections by the fetcher (empty = gated off / absent — the
     * capability registry is the gate, never the layout config). Emitted
     * after the discover rows and before the user's pinned sections, so the
     * order's stable sort (both types sort last) keeps the curated plugin
     * rows ahead of the pins while inheriting the standard sections' order.
     */
    val pluginRowSections: List<HomeSection> = emptyList(),
    /**
     * The plugin-curated hero billboards, already resolved to entries by
     * the fetcher (empty = gated off / unconfigured / unresolvable). NOT a
     * section — the result carries them beside the rows and the home screen's
     * hero candidate selection merges them ahead of the local pool.
     */
    val curatedHero: List<com.raulshma.jellyplay.core.model.CuratedHeroEntry> = emptyList(),
)

internal class HomeSectionsAssemblyOutput(
    val result: HomeSectionsResult,
    /** First failure seen (input order); the caller throws it when NO section rendered. */
    val firstError: Throwable?,
)

/**
 * The shared state one assembly pass carries between arms: the emitted
 * sections (in emission order), the failed types, the first failure, the
 * Continue Watching id set the CW arm captures (the NEXT_UP and
 * RECENTLY_ADDED arms filter against it) and the latest-media aggregate the
 * fan-out arm accumulates (the RECENTLY_ADDED arm folds it into its row).
 */
internal class HomeRowAssembly(
    val query: HomeSectionQuery,
    val input: HomeSectionsAssemblyInputs,
) {
    val sections = mutableListOf<HomeSection>()
    val failedTypes = mutableSetOf<HomeSectionType>()
    var firstError: Throwable? = null
    var continueWatchingIds: Set<String> = emptySet()
    val latestAggregate = mutableListOf<MediaItem>()

    /** Records the first failure (input order decides which error surfaces). */
    fun recordFailure(error: Throwable, sectionType: HomeSectionType? = null) {
        val statusSuffix = (error as? ApiException)?.httpCode?.let { " (HTTP $it)" } ?: ""
        val sectionLabel = sectionType?.name ?: "UNKNOWN"
        NetworkLog.w(
            "HomeSections",
            "Section $sectionLabel fetch failed$statusSuffix (${error::class.simpleName}): ${error.message}",
            error,
        )
        if (firstError == null) firstError = error
    }
}

/** One per-type assembly arm: reads its sub-results from the pass's [HomeRowAssembly]. */
internal fun interface HomeRowAssembleArm {
    fun assemble(ctx: HomeRowAssembly)
}

/**
 * The per-type assembly arms — the transport-half registry's assembly table
 * (the model [com.raulshma.jellyplay.core.model.home.HomeRowModule] carries
 * the type's identity/gates; these arms carry what the fetched sub-results
 * BECOME). Registered for every type; the rows the network never constructs
 * (FAVORITES, LIVE_TV, DOWNLOADED) carry the inert arm, and the walk order
 * ([HomeRowAssembleArms.emissionOrder]) IS the emission order — the
 * verbatim order the former hand-written pass emitted in.
 */
internal object HomeRowAssembleArms {

    /**
     * The emission order: Continue Watching → Continue Reading → Next Up →
     * Upcoming → My Media → the latest fan-out (one row per
     * library, folder order) → Recently
     * Added (inserted right after the LAST Latest Media row) →
     * Recommendations (or the suggestions fallback) → the discover block →
     * the plugin rows → the user's pinned sections.
     */
    internal val emissionOrder: List<HomeSectionType> = listOf(
        HomeSectionType.CONTINUE_WATCHING,
        HomeSectionType.CONTINUE_READING,
        HomeSectionType.NEXT_UP,
        HomeSectionType.UPCOMING,
        HomeSectionType.MY_MEDIA,
        HomeSectionType.LATEST_MEDIA,
        HomeSectionType.RECENTLY_ADDED,
        HomeSectionType.RECOMMENDATIONS,
        HomeSectionType.DISCOVER,
        HomeSectionType.PLUGIN_ROW,
        HomeSectionType.PINNED,
        HomeSectionType.FAVORITES,
        HomeSectionType.LIVE_TV,
        HomeSectionType.DOWNLOADED,
    )

    private val inert = HomeRowAssembleArm { }

    private val arms: Map<HomeSectionType, HomeRowAssembleArm> = mapOf(

        HomeSectionType.CONTINUE_WATCHING to HomeRowAssembleArm { ctx ->
            if (HomeSectionType.CONTINUE_WATCHING in ctx.query.enabledSections) {
                ctx.input.continueWatchingResult
                    .onSuccess { list ->
                        val filtered = list.excludingHiddenItemIds(ctx.query.hiddenCwItemIds)
                        if (filtered.isNotEmpty()) {
                            ctx.continueWatchingIds = continueWatchingFilterIds(list, ctx.query.hiddenCwItemIds)
                            ctx.sections.add(HomeSectionType.CONTINUE_WATCHING.descriptor.section(filtered))
                        }
                    }
                    .onFailure {
                        ctx.recordFailure(it, HomeSectionType.CONTINUE_WATCHING)
                        ctx.failedTypes.add(HomeSectionType.CONTINUE_WATCHING)
                    }
            }
        },

        HomeSectionType.CONTINUE_READING to HomeRowAssembleArm { ctx ->
            if (HomeSectionType.CONTINUE_READING in ctx.query.enabledSections) {
                ctx.input.continueReadingResult
                    .onSuccess { list ->
                        // Books ride the same per-item "hide from resume rows"
                        // affordance as Continue Watching — one hiddenCwItemIds
                        // set covers both rows.
                        val filtered = list.excludingHiddenItemIds(ctx.query.hiddenCwItemIds)
                        if (filtered.isNotEmpty()) {
                            ctx.sections.add(HomeSectionType.CONTINUE_READING.descriptor.section(filtered))
                        }
                    }
                    .onFailure {
                        ctx.recordFailure(it, HomeSectionType.CONTINUE_READING)
                        ctx.failedTypes.add(HomeSectionType.CONTINUE_READING)
                    }
            }
        },

        HomeSectionType.NEXT_UP to HomeRowAssembleArm { ctx ->
            if (HomeSectionType.NEXT_UP in ctx.query.enabledSections) {
                ctx.input.nextUpResult
                    .onSuccess { list ->
                        // Drop items whose series is in the user's "remove from Next Up" blocklist.
                        val filtered = list.filterNextUpEligible(ctx.continueWatchingIds, ctx.query.nextUpExcludedSeriesIds)
                        if (filtered.isNotEmpty()) {
                            // Title comes from the descriptor ("Next Up") — the
                            // pre-descriptor literal here had drifted to "NextUp".
                            ctx.sections.add(HomeSectionType.NEXT_UP.descriptor.section(filtered))
                        }
                    }
                    .onFailure {
                        ctx.recordFailure(it, HomeSectionType.NEXT_UP)
                        ctx.failedTypes.add(HomeSectionType.NEXT_UP)
                    }
            }
        },

        // Unaired episodes across the followed series — the verbatim
        // sub-call result, no eligibility filters (upcoming is
        // watch-state-blind by definition; the CW-overlap and blocklist rules
        // are Next Up's alone).
        HomeSectionType.UPCOMING to HomeRowAssembleArm { ctx ->
            if (HomeSectionType.UPCOMING in ctx.query.enabledSections) {
                ctx.input.upcomingResult
                    .onSuccess { list ->
                        if (list.isNotEmpty()) {
                            ctx.sections.add(HomeSectionType.UPCOMING.descriptor.section(list))
                        }
                    }
                    .onFailure {
                        ctx.recordFailure(it, HomeSectionType.UPCOMING)
                        ctx.failedTypes.add(HomeSectionType.UPCOMING)
                    }
            }
        },

        // Leaving Soon: the plugin snapshot verbatim (soonest-first,
        // already hide-watched-filtered by the fetcher when the query asks).
        HomeSectionType.LEAVING_SOON to HomeRowAssembleArm { ctx ->
            if (HomeSectionType.LEAVING_SOON in ctx.query.enabledSections) {
                ctx.input.leavingSoonResult
                    .onSuccess { list ->
                        if (list.isNotEmpty()) {
                            ctx.sections.add(HomeSectionType.LEAVING_SOON.descriptor.section(list))
                        }
                    }
                    .onFailure {
                        ctx.recordFailure(it, HomeSectionType.LEAVING_SOON)
                        ctx.failedTypes.add(HomeSectionType.LEAVING_SOON)
                    }
            }
        },

        // The My Media tiles row — the shared folders fetch assembled into
        // tile items, zero port calls of its own. Each library becomes a
        // FOLDER-typed MediaItem (id = library id, name = library name) so the
        // section rides the standard [HomeSection.items] channel; the render
        // side's tiles arm recognizes the type and routes a tap into the
        // library screen. Libraries are dropped client-side by TWO layout
        // facts, never a fetch: the user's hidden-from-My-Media set (the
        // tiles' dedicated inline curation — `myMediaHiddenLibraryIds`) and
        // the per-library override the inline section-config sheet's toggle
        // writes (the same LATEST_MEDIA mechanism, scoped to MY_MEDIA — the
        // tile long-press opens that sheet, so its toggle must move the row).
        // An empty result (all hidden / no libraries / disabled) drops the
        // row. The fetch's failure policy mirrors the shared folders read's:
        // a failed folders fetch surfaces as a partial-load banner for every
        // row it starves.
        HomeSectionType.MY_MEDIA to HomeRowAssembleArm { ctx ->
            if (HomeSectionType.MY_MEDIA in ctx.query.enabledSections) {
                ctx.input.foldersResult
                    .onSuccess { folders ->
                        val tiles = folders.asMyMediaTiles().filterNot { tile ->
                            tile.id in ctx.query.myMediaHiddenLibraryIds ||
                                HomeSectionType.MY_MEDIA in ctx.query.libraryHomeSectionOverrides[tile.id].orEmpty()
                        }
                        if (tiles.isNotEmpty()) {
                            ctx.sections.add(HomeSectionType.MY_MEDIA.descriptor.section(tiles))
                        }
                    }
                    .onFailure {
                        ctx.recordFailure(it, HomeSectionType.MY_MEDIA)
                        ctx.failedTypes.add(HomeSectionType.MY_MEDIA)
                    }
            }
        },

        // The latest fan-out backs TWO rows (the per-library Latest Media
        // sections and the Recently Added aggregate), so its arm owns the
        // shared folders handling and accumulates [HomeRowAssembly.latestAggregate]
        // for the RECENTLY_ADDED arm downstream.
        HomeSectionType.LATEST_MEDIA to HomeRowAssembleArm { ctx ->
            val enabledSections = ctx.query.enabledSections
            val wantsLatestFanOut =
                HomeSectionType.LATEST_MEDIA in enabledSections || HomeSectionType.RECENTLY_ADDED in enabledSections

            if (wantsLatestFanOut) {
                ctx.input.foldersResult
                    .onSuccess {
                        for ((folder, result) in ctx.input.latestPerFolder) {
                            val disabledForFolder = ctx.query.libraryHomeSectionOverrides[folder.id].orEmpty()
                            result.onSuccess { latest ->
                                // Only feed the aggregated Recently Added row from
                                // libraries the user hasn't disabled it for.
                                if (HomeSectionType.RECENTLY_ADDED !in disabledForFolder) {
                                    ctx.latestAggregate.addAll(latest)
                                }
                                val latestEnabledForFolder = HomeSectionType.LATEST_MEDIA in enabledSections &&
                                    HomeSectionType.LATEST_MEDIA !in disabledForFolder
                                if (latest.isNotEmpty() && latestEnabledForFolder) {
                                    val descriptor = HomeSectionType.LATEST_MEDIA.descriptor
                                    ctx.sections.add(
                                        HomeSection(
                                            id = descriptor.idFor(folder.id),
                                            title = descriptor.titleFor(folder.name),
                                            type = HomeSectionType.LATEST_MEDIA,
                                            items = latest,
                                            libraryId = folder.id,
                                            collectionType = folder.collectionType,
                                        ),
                                    )
                                }
                            }.onFailure {
                                // A per-folder Latest Media 403 (e.g. a stale cached
                                // folder list racing with a permission change) should
                                // surface as a partial-load banner, not vanish silently.
                                ctx.recordFailure(it, HomeSectionType.LATEST_MEDIA)
                                if (HomeSectionType.LATEST_MEDIA in enabledSections) {
                                    ctx.failedTypes.add(HomeSectionType.LATEST_MEDIA)
                                }
                            }
                        }
                    }
                    .onFailure {
                        ctx.recordFailure(it, HomeSectionType.LATEST_MEDIA)
                        // The shared folders fetch backs both Latest Media and
                        // Recently Added rows; a failure starves both sections.
                        if (HomeSectionType.LATEST_MEDIA in enabledSections) {
                            ctx.failedTypes.add(HomeSectionType.LATEST_MEDIA)
                        }
                        if (HomeSectionType.RECENTLY_ADDED in enabledSections) {
                            ctx.failedTypes.add(HomeSectionType.RECENTLY_ADDED)
                        }
                    }
            }
        },

        HomeSectionType.RECENTLY_ADDED to HomeRowAssembleArm { ctx ->
            if (HomeSectionType.RECENTLY_ADDED in ctx.query.enabledSections) {
                val recentlyAddedItems = ctx.latestAggregate.distinctByIdExcluding(ctx.continueWatchingIds)
                if (recentlyAddedItems.isNotEmpty()) {
                    val recentlyAddedSection = HomeSectionType.RECENTLY_ADDED.descriptor.section(recentlyAddedItems)
                    val latestMediaLastIndex = ctx.sections.indexOfLast { it.type == HomeSectionType.LATEST_MEDIA }
                    val insertIndex = if (latestMediaLastIndex >= 0) latestMediaLastIndex + 1 else ctx.sections.size
                    ctx.sections.add(insertIndex, recentlyAddedSection)
                }
            }
        },

        HomeSectionType.RECOMMENDATIONS to HomeRowAssembleArm { ctx ->
            ctx.input.recommendationsResult
                ?.onSuccess { result ->
                    if (result.items.isNotEmpty()) {
                        ctx.sections.add(
                            HomeSectionType.RECOMMENDATIONS.descriptor.section(result.items, seedItem = result.seedItem),
                        )
                    } else if (suggestionsFallbackApplies(ctx.input.recommendationsResult) && ctx.input.suggestions.isNotEmpty()) {
                        // Fallback "For You" source when there are no similarity seeds
                        // yet (new user, no watch history): surface favorited/liked
                        // items so the home page still has discovery content. Mirrors
                        // the search "Suggestions" data source. The applies-here rule
                        // is the shared [suggestionsFallbackApplies] — the same
                        // predicate the fetcher's pre-fetch consulted before this
                        // list was ever fetched.
                        ctx.sections.add(HomeSectionType.RECOMMENDATIONS.descriptor.section(ctx.input.suggestions))
                    }
                }
                ?.onFailure {
                    ctx.recordFailure(it, HomeSectionType.RECOMMENDATIONS)
                    ctx.failedTypes.add(HomeSectionType.RECOMMENDATIONS)
                }
        },

        // User-configured discover rows (Jellyfin sources; Seerr rows are
        // spliced in by the feature layer after ordering). Config order
        // within the block — the fetcher emits them already ordered.
        HomeSectionType.DISCOVER to HomeRowAssembleArm { ctx ->
            ctx.input.discoverSections.forEach { section -> ctx.sections.add(section) }
        },

        // Plugin-sourced rows (the companion plugin's seasonal row today) —
        // capability-gated, not layout-driven; ahead of the user's pins.
        HomeSectionType.PLUGIN_ROW to HomeRowAssembleArm { ctx ->
            ctx.input.pluginRowSections.forEach { section -> ctx.sections.add(section) }
        },

        // Append user-pinned sections (collections / playlists / favorites /
        // genres / studios) — always fetched regardless of enabledSections, and
        // placed after the standard sections so the HomeViewModel's ordering
        // logic puts them at the end of the home screen in pin order.
        HomeSectionType.PINNED to HomeRowAssembleArm { ctx ->
            ctx.input.pinnedSections.forEach { section -> ctx.sections.add(section) }
        },
    )

    /** The arm for [type]; the rows the network never constructs get the inert arm. */
    internal fun forType(type: HomeSectionType): HomeRowAssembleArm = arms[type] ?: inert
}

internal fun assembleHomeSections(input: HomeSectionsAssemblyInputs): HomeSectionsAssemblyOutput {
    val ctx = HomeRowAssembly(query = input.query, input = input)
    for (type in HomeRowAssembleArms.emissionOrder) {
        HomeRowAssembleArms.forType(type).assemble(ctx)
    }
    return HomeSectionsAssemblyOutput(
        result = HomeSectionsResult(
            ctx.sections.toList(),
            ctx.failedTypes.toSet(),
            // The curated hero rides beside the rows — never a section.
            ctx.input.curatedHero,
        ),
        firstError = ctx.firstError,
    )
}

/**
 * Whether the suggestions fallback applies to this pass's recommendations
 * result — the ONE copy of the rule both halves of the fallback consume: the
 * fetcher issues the suggestions sub-call only when this reads true (the
 * fallback exists for a successful-but-empty recommendations payload — new
 * user, no watch history), and the RECOMMENDATIONS arm renders the fetched
 * suggestions only when it reads true, so a hand-fed suggestions list can
 * never masquerade as a recommendations row for a recommendations result that
 * earned its own items. The former hand-synced pair (fetch-side predicate,
 * render-side branch) was pinned together by HomeSectionsFetcherTest; this
 * shared function IS that pin — the test now calls it directly. Same
 * shared-predicate shape as [filterNextUpEligible] below.
 */
internal fun suggestionsFallbackApplies(recommendationsResult: Result<RecommendationResult>?): Boolean =
    recommendationsResult?.getOrNull()?.items?.isEmpty() == true

/**
 * The assembler's Next Up eligibility filters — CW-overlap drop (keyed on the
 * HIDDEN-FILTERED Continue Watching id set) plus the "remove from Next Up"
 * series blocklist — shared verbatim with [HomeSectionsFetcher.refreshSection]'s
 * single-row refetch so the two cannot drift. Routes through
 * [com.raulshma.jellyplay.core.model.home.ContinueWatchingRowRule.nextUpEligible],
 * the rule's single owner (the offline Next Up row consumes the same member).
 */
internal fun List<MediaItem>.filterNextUpEligible(
    continueWatchingIds: Set<String>,
    excludedSeriesIds: Set<String>,
): List<MediaItem> =
    ContinueWatchingRowRule.nextUpEligible(this, continueWatchingIds, excludedSeriesIds)

/**
 * The My Media tile mapping — each Jellyfin library folder becomes one
 * FOLDER-typed [MediaItem] (id = library id, name = library name) so the tiles
 * row rides the standard [HomeSection.items] channel. Pure and Compose-free:
 * pinned by [HomeSectionsAssemblerTest], shared verbatim with the render side
 * (the tiles arm keys its routing and artwork on exactly these fields).
 */
internal fun List<LibraryFolder>.asMyMediaTiles(): List<MediaItem> = map { folder ->
    MediaItem(
        id = folder.id,
        name = folder.name,
        mediaType = MediaType.FOLDER,
    )
}


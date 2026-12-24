package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.ChapterInfo
import com.raulshma.jellyplay.core.model.DetailAssets
import com.raulshma.jellyplay.core.model.DetailCapabilities
import com.raulshma.jellyplay.core.model.DetailContext
import com.raulshma.jellyplay.core.model.DetailOrigin
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.JellyPlayPluginRating
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaDetailSnapshot
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.SearchResult
import com.raulshma.jellyplay.core.model.CollectionSummary
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.RemoteConnectivity
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.TmdbReview
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the detail section registry: the registry's order follows the
 * [DetailSectionKind] declaration order, the merged emission
 * (hand fold + module admissions) is byte-identical to the pre-pilot
 * full-admission movie emission, the modules own their admission rows (moved
 * out of DetailSectionAdmission's fold), the plugin ratings module's
 * enrichment arm preserves the fetch it took over, and — the
 * registry-completeness rule (the HomeRowModulesTest mirror) — every
 * [DetailSectionKind] is admitted by EXACTLY ONE of the hand fold and a
 * registered module, so a double admission (a section rendering twice) and a
 * fold row whose kind migrated are both failing tests.
 */
class DetailSectionRegistryTest {

    // ── fixtures ──────────────────────────────────────────────────────────

    private val movieItem = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE)

    private val movieDetail = MediaDetail(
        item = movieItem,
        // Admits CHAPTERS_OR_TOC (the capabilities.chapters && hasChapters
        // conjunction), matching the former full-admission pin.
        chapters = listOf(ChapterInfo(name = "Intro", startPositionTicks = 0L)),
        // A loaded movie carries its media source — MEDIA_INFO's admission
        // is content-aware now (a source-less item admits no slot, so no
        // empty pad reserves a dead band under the action row).
        mediaSources = listOf(
            MediaSource(
                id = "src1",
                name = "Source",
                mediaStreams = listOf(
                    MediaStream(index = 0, type = StreamType.VIDEO),
                    MediaStream(index = 1, type = StreamType.AUDIO),
                ),
            ),
        ),
    )

    private fun allCapabilities() = DetailCapabilities(
        remoteDiscovery = true,
        remoteStreamSelection = true,
        localSubtitleSelection = true,
        localStreamInfo = true,
        personNavigation = true,
        studioNavigation = true,
        smartPlay = true,
        remoteWorkAllowed = true,
        localDownloadManagement = true,
        tagNavigation = true,
        chapters = true,
    )

    private fun state(
        tmdbReviews: List<TmdbReview> = emptyList(),
        pluginRatings: List<JellyPlayPluginRating> = emptyList(),
        showReviews: Boolean = true,
        seerrDataAvailable: Boolean = false,
    ): DetailContentState = DetailContentState(
        core = DetailUiState(
            detail = movieDetail,
            seasons = emptyList(),
            episodes = emptyMap(),
            fetchedSeasonIds = emptySet(),
            selectedSubtitleIndex = null,
            selectedAudioIndex = null,
            loadState = DetailUiLoadState.Loaded,
            albumTracks = emptyList(),
            isSeerrConnected = seerrDataAvailable,
            isSeerrRecommendationsEnabled = seerrDataAvailable,
            origin = DetailOrigin.REMOTE,
            capabilities = allCapabilities(),
            late = DetailLateEnrichments(
                smartPlayTarget = null,
                collectionItems = emptyList(),
                relatedItems = emptyList(),
                relatedVideos = emptyList(),
                seerrRecommendations = if (seerrDataAvailable) listOf(seerrItem(1)) else emptyList(),
                seerrSimilar = if (seerrDataAvailable) listOf(seerrItem(2)) else emptyList(),
                tmdbReviews = tmdbReviews,
                pluginRatings = pluginRatings,
                specialFeatures = if (seerrDataAvailable) {
                    listOf(MediaItem(id = "sf1", name = "Extra", mediaType = MediaType.MOVIE))
                } else {
                    emptyList()
                },
            ),
        ),
        itemId = "m1",
        preferences = DetailPreferences(showReviews = showReviews),
    )

    private fun seerrItem(id: Int) = SeerrSearchItem(id = id, mediaType = "movie")

    /** A REMOTE movie detail snapshot whose discovery is allowed (the arm's gate). */
    private fun armInputs(itemId: String = "m1") = DetailEnrichmentInputs(
        itemId = itemId,
        snapshot = MediaDetailSnapshot(
            detail = MediaDetail(
                item = MediaItem(id = itemId, name = "Movie", mediaType = MediaType.MOVIE),
                // The ratings arm resolves its fetch key from the detail's
                // provider ids (resolveImdbId) — without one the arm's silent
                // absence kicks in before the fake host is ever read.
                providerIds = mapOf("imdb" to "tt1"),
            ),
            context = DetailContext(
                origin = DetailOrigin.REMOTE,
                connectivity = RemoteConnectivity.AVAILABLE,
                download = null,
                syncState = null,
                seriesAggregate = null,
            ),
            capabilities = DetailCapabilities(
                remoteDiscovery = true,
                remoteStreamSelection = true,
                localSubtitleSelection = false,
                localStreamInfo = false,
                personNavigation = true,
                studioNavigation = true,
                smartPlay = true,
                remoteWorkAllowed = true,
                localDownloadManagement = false,
                tagNavigation = true,
                chapters = false,
            ),
            assets = DetailAssets(),
        ),
    )

    /**
     * A fake implementing exactly the PLUGIN_RATINGS module's roles — the
     * shared guard/funnel host plus the ADR 0010 gate and ratings roles —
     * recording the state writes.
     */
    private class FakeHost(
        private val probe: Boolean,
        private val result: Result<List<JellyPlayPluginRating>?>?,
    ) : DetailSectionEnrichmentHost, DetailPluginGateRole, DetailRatingsRoles {
        var written: DetailUiState? = null

        override fun isCurrent(itemId: String): Boolean = true

        override fun updateState(reduce: (DetailUiState) -> DetailUiState): DetailUiState =
            reduce(DetailUiState()).also { written = it }

        override fun detailPreferences(): DetailPreferences = DetailPreferences()

        override suspend fun <T, R> mapConcurrent(
            items: List<T>,
            transform: suspend (T) -> R,
        ): List<R> = items.map { transform(it) }

        override suspend fun pluginFeature(feature: String, itemId: String): Boolean = probe

        override suspend fun mdbListRatings(
            imdbId: String,
        ): Result<List<JellyPlayPluginRating>?>? = result
    }

    // ── registry order ────────────────────────────────────────────────────

    @Test
    fun registry_followsTheEnumDeclarationOrder() {
        // The registry list itself must read in emission order…
        val kinds = DetailSectionRegistry.modules.map { it.kind }
        assertEquals(
            listOf(
                DetailSectionKind.HEADER,
                DetailSectionKind.ACTION_ROW,
                DetailSectionKind.BOOK_READING_CARD,
                DetailSectionKind.MEDIA_INFO,
                DetailSectionKind.OVERVIEW,
                DetailSectionKind.CHAPTERS_OR_TOC,
                DetailSectionKind.ALBUM_TRACKS,
                DetailSectionKind.PLUGIN_RATINGS,
                DetailSectionKind.ELSEWHERE,
                DetailSectionKind.UP_NEXT,
                DetailSectionKind.UPCOMING_EPISODES,
                DetailSectionKind.SEASONS,
                DetailSectionKind.COLLECTION_ITEMS,
                DetailSectionKind.PLAYLIST_ITEMS,
                DetailSectionKind.CAST,
                DetailSectionKind.RELATED_VIDEOS,
                DetailSectionKind.MORE_IN_COLLECTION,
                DetailSectionKind.MORE_LIKE_THIS,
                DetailSectionKind.JELLYPLAY_SIMILAR,
                DetailSectionKind.SEERR_RECOMMENDATIONS,
                DetailSectionKind.SEERR_SIMILAR,
                DetailSectionKind.SPECIAL_FEATURES,
                DetailSectionKind.TMDB_REVIEWS,
                DetailSectionKind.DOWNLOAD_FOOTER,
                DetailSectionKind.SEERR_SECTION_ERROR,
            ),
            kinds,
        )
        // …and the merged emission re-sorts by the enum, so nothing can ever
        // reorder visually regardless of how the list is written.
        val merged = DetailSectionRegistry.admittedSections(
            state = state(),
            detail = movieDetail,
        )
        assertEquals(merged, merged.sortedBy { it.ordinal })
    }

    @Test
    fun mergedAdmission_reproducesThePrePilotEmission_forAfullyLoadedMovie() {
        // A movie with every optional row hydrated: the merged list is the
        // exact emission the pre-pilot fold produced (including the ratings
        // row right after OVERVIEW at slot 3 and reviews at slot 14).
        val full = state(
            tmdbReviews = listOf(TmdbReview(id = "r1", content = "…")),
            pluginRatings = listOf(JellyPlayPluginRating(source = "IMDb", score = 8.1)),
            showReviews = true,
            seerrDataAvailable = true,
        )
        val sections = DetailSectionRegistry.admittedSections(
            state = full,
            detail = movieDetail,
        )
        assertEquals(
            listOf(
                DetailSectionKind.HEADER,
                DetailSectionKind.ACTION_ROW,
                DetailSectionKind.MEDIA_INFO,
                DetailSectionKind.OVERVIEW,
                DetailSectionKind.PLUGIN_RATINGS,
                DetailSectionKind.CHAPTERS_OR_TOC,
                DetailSectionKind.CAST,
                DetailSectionKind.RELATED_VIDEOS,
                DetailSectionKind.MORE_LIKE_THIS,
                DetailSectionKind.SEERR_RECOMMENDATIONS,
                DetailSectionKind.SEERR_SIMILAR,
                DetailSectionKind.SPECIAL_FEATURES,
                DetailSectionKind.TMDB_REVIEWS,
            ),
            sections,
        )
        // The stagger slots are unchanged — the pilot rows render in the exact
        // position/delay they rendered in before the migration.
        assertEquals(
            listOf(0, 1, 2, 3, 3, 4, 8, 9, 10, 11, 12, 13, 14),
            sections.map { it.delayIndex },
        )
    }

    // ── pilot admissions (the fold rows that left DetailSectionAdmission) ──

    @Test
    fun tmdbReviews_admitsOnContent_andTheD9PreferenceGatesTheWholeSlot() {
        val detail = movieDetail
        // No reviews fetched → silent absence (the former hasTmdbReviews row).
        assertFalse(TmdbReviewsSectionModule.isAdmitted(state(), detail))
        // Reviews fetched + pref on → admitted.
        assertTrue(
            TmdbReviewsSectionModule.isAdmitted(
                state(tmdbReviews = listOf(TmdbReview(id = "r1"))),
                detail,
            ),
        )
        // show_reviews off hides the section even with reviews fetched.
        assertFalse(
            TmdbReviewsSectionModule.isAdmitted(
                state(tmdbReviews = listOf(TmdbReview(id = "r1")), showReviews = false),
                detail,
            ),
        )
        // …and the registry reports the same verdict the body consumes.
        assertTrue(
            DetailSectionRegistry.admittedKinds(
                state(tmdbReviews = listOf(TmdbReview(id = "r1"))),
                detail,
            ).contains(DetailSectionKind.TMDB_REVIEWS),
        )
    }

    @Test
    fun pluginRatings_admitsOnlyOnContent() {
        val detail = movieDetail
        // No plugin data → no slot at all (the silent-absence contract).
        assertFalse(PluginRatingsSectionModule.isAdmitted(state(), detail))
        assertTrue(
            PluginRatingsSectionModule.isAdmitted(
                state(pluginRatings = listOf(JellyPlayPluginRating(source = "RT", score = 96.0))),
                detail,
            ),
        )
        assertTrue(
            DetailSectionRegistry.admittedKinds(
                state(pluginRatings = listOf(JellyPlayPluginRating(source = "RT", score = 96.0))),
                detail,
            ).contains(DetailSectionKind.PLUGIN_RATINGS),
        )
    }

    // ── the plugin ratings enrichment arm ─────────────────────────────────

    @Test
    fun pluginRatings_arm_dropsScorelessEntries() = runTest {
        val host = FakeHost(
            probe = true,
            result = Result.success(
                listOf(
                    JellyPlayPluginRating(source = "RT", score = 96.0),
                    JellyPlayPluginRating(source = "MC", score = null),
                ),
            ),
        )
        val enrichment = PluginRatingsSectionModule.enrichments(host, host, host).single()
        assertEquals("pluginRatings", enrichment.name)
        assertTrue(enrichment.gate(armInputs()), "remote discovery allowed → the arm may start")

        enrichment.run(armInputs())

        // Scoreless entries would render an empty chip — dropped at the write.
        assertEquals(
            listOf(JellyPlayPluginRating(source = "RT", score = 96.0)),
            host.written?.late?.pluginRatings,
        )
    }

    @Test
    fun pluginRatings_arm_silentAbsence_onProbeMissUnwiredSeamOrFailedFetch() = runTest {
        val inputs = armInputs()

        // Feature probe false (unwired store / user toggle) → no write.
        val probedOff = FakeHost(probe = false, result = Result.success(emptyList()))
        PluginRatingsSectionModule.enrichments(probedOff, probedOff, probedOff).single().run(inputs)
        assertNull(probedOff.written)

        // Seam unwired (direct-construction tests) → silent absence.
        val unwired = FakeHost(probe = true, result = null)
        PluginRatingsSectionModule.enrichments(unwired, unwired, unwired).single().run(inputs)
        assertNull(unwired.written)

        // Fetch failed → silent absence.
        val failed = FakeHost(probe = true, result = Result.failure(RuntimeException("plugin down")))
        PluginRatingsSectionModule.enrichments(failed, failed, failed).single().run(inputs)
        assertNull(failed.written)
    }

    @Test
    fun pluginRatings_arm_gate_requiresRemoteDiscovery() {
        // A LOCAL origin (or a discovery-capped snapshot) never starts the arm.
        val localInputs = DetailEnrichmentInputs(
            itemId = "m1",
            snapshot = MediaDetailSnapshot(
                detail = MediaDetail(item = movieItem),
                context = DetailContext(
                    origin = DetailOrigin.LOCAL_OFFLINE_MODE,
                    connectivity = RemoteConnectivity.BLOCKED,
                    download = null,
                    syncState = null,
                    seriesAggregate = null,
                ),
                capabilities = DetailCapabilities(
                    remoteDiscovery = false,
                    remoteStreamSelection = false,
                    localSubtitleSelection = true,
                    localStreamInfo = true,
                    personNavigation = false,
                    studioNavigation = false,
                    smartPlay = false,
                    remoteWorkAllowed = false,
                    localDownloadManagement = true,
                    tagNavigation = false,
                    chapters = true,
                ),
                assets = DetailAssets(),
            ),
        )
        val host = FakeHost(probe = true, result = Result.success(emptyList()))
        assertFalse(PluginRatingsSectionModule.enrichments(host, host, host).single().gate(localInputs))
    }

    // ── registry completeness (the HomeRowModulesTest mirror) ─────────────

    /** Offline/local capability set: every remote-only lever off, local levers on. */
    private fun localCapabilities() = DetailCapabilities(
        remoteDiscovery = false,
        remoteStreamSelection = false,
        localSubtitleSelection = true,
        localStreamInfo = true,
        personNavigation = false,
        studioNavigation = false,
        smartPlay = false,
        remoteWorkAllowed = false,
        localDownloadManagement = true,
        tagNavigation = false,
        chapters = true,
    )

    /**
     * The every-media-family admission span: each family × both capability
     * sets x both origins, content present and prefs on. Every kind must be
     * admitted somewhere in the span by its module — a module whose row
     * over-tightened (or a kind that lost its module) renders nothing.
     */
    private fun admissionSpan(): List<Pair<DetailContentState, MediaDetail>> {
        val mediaTypes = listOf(
            MediaType.MOVIE,
            MediaType.SERIES,
            MediaType.EPISODE,
            MediaType.SEASON,
            MediaType.COLLECTION,
            MediaType.PLAYLIST,
            MediaType.BOOK,
            MediaType.ALBUM,
            MediaType.AUDIO,
        )
        return mediaTypes.flatMap { mediaType ->
            listOf(allCapabilities(), localCapabilities()).flatMap { capabilities ->
                listOf(false, true).map { isLocal ->
                    val detail = MediaDetail(
                        item = MediaItem(id = "k1", name = "Item", mediaType = mediaType),
                        chapters = listOf(ChapterInfo(name = "Intro", startPositionTicks = 0L)),
                        // Content present: a loaded source with streams, so
                        // MEDIA_INFO's content-aware admission fires in the
                        // remote/local span rows.
                        mediaSources = listOf(
                            MediaSource(
                                id = "src1",
                                name = "Source",
                                mediaStreams = listOf(
                                    MediaStream(index = 0, type = StreamType.VIDEO),
                                    MediaStream(index = 1, type = StreamType.AUDIO),
                                ),
                            ),
                        ),
                    )
                    val state = DetailContentState(
                        core = DetailUiState(
                            detail = detail,
                            origin = if (isLocal) DetailOrigin.LOCAL_OFFLINE_MODE else DetailOrigin.REMOTE,
                            capabilities = capabilities,
                            albumTracks = listOf(detail.item),
                            isSeerrConnected = true,
                            isSeerrRecommendationsEnabled = true,
                            late = DetailLateEnrichments(
                                book = DetailUiState.BookDetailState(format = BookFormat.EPUB),
                                smartPlayTarget = DetailUiState.SmartPlayTarget(
                                    episode = detail.item,
                                    label = "Play",
                                    startPositionTicks = 0L,
                                ),
                                seerrRecommendations = listOf(
                                    SeerrSearchItem(id = 1, mediaType = "movie"),
                                ),
                                seerrSimilar = listOf(
                                    SeerrSearchItem(id = 2, mediaType = "movie"),
                                ),
                                seerrSectionError = "HTTP 500: boom",
                                specialFeatures = listOf(
                                    MediaItem(id = "sf1", name = "Extra", mediaType = MediaType.MOVIE),
                                ),
                                pluginSimilarItems = listOf(
                                    MediaItem(id = "ps1", name = "P", mediaType = MediaType.MOVIE),
                                ),
                                franchiseCollections = listOf(
                                    DetailUiState.FranchiseCollection(
                                        id = "box1",
                                        name = "Franchise",
                                        members = listOf(detail.item),
                                    ),
                                ),
                                upcomingEpisodes = listOf(
                                    MediaItem(id = "up1", name = "Next", mediaType = MediaType.EPISODE),
                                ),
                                collectionItems = listOf(
                                    MediaItem(id = "ci1", name = "Member", mediaType = MediaType.MOVIE),
                                ),
                                pluginRatings = listOf(
                                    JellyPlayPluginRating(source = "RT", score = 96.0),
                                ),
                                tmdbReviews = listOf(TmdbReview(id = "r1", content = "...")),
                                elsewhere = com.raulshma.jellyplay.core.model.ElsewhereAvailability(
                                    activeRegion = "US",
                                    providers = listOf(com.raulshma.jellyplay.core.model.seerr.SeerrWatchProvider(id = 8, name = "Netflix")),
                                ),
                            ),
                        ),
                        itemId = "k1",
                    )
                    state to detail
                }
            }
        }
    }

    @Test
    fun everySectionKind_isAdmittedByExactlyOneOwner() {
        val span = admissionSpan()
        val moduleKinds = DetailSectionRegistry.modules.map { it.kind }
        // Registry-side disjointness: two modules claiming one kind would
        // render the section twice.
        assertEquals(
            moduleKinds.size,
            moduleKinds.distinct().size,
            "a DetailSectionKind is claimed by two registered modules",
        )
        // Completeness: the registry owns EVERY kind — the former hand fold
        // retired with the last module batch, so a kind without a module
        // renders nothing.
        assertEquals(DetailSectionKind.entries.toSet(), moduleKinds.toSet())

        for (kind in DetailSectionKind.entries) {
            val module = requireNotNull(DetailSectionRegistry.moduleFor(kind))
            val admittedSomewhere = span.any { (state, detail) -> module.isAdmitted(state, detail) }
            assertTrue(
                admittedSomewhere,
                "$kind's module (${module::class.simpleName}) admits nowhere in the span — " +
                    "its admission row over-tightened and the section can never render",
            )
        }
    }
}

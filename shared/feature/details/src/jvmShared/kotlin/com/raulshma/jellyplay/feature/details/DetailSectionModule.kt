package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.filled.Star
import com.composables.icons.tabler.outline.Star
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.data.repository.MediaCatalogueEnrichments
import com.raulshma.jellyplay.core.data.repository.CollectionOperations
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.CollectionSummary
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.ElsewhereAvailability
import com.raulshma.jellyplay.core.model.ElsewhereResolver
import com.raulshma.jellyplay.core.model.JellyPlayEpisodeMarker
import com.raulshma.jellyplay.core.model.JellyPlayEpisodeScore
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.JellyPlayPluginOmdbAwards
import com.raulshma.jellyplay.core.model.JellyPlayPluginRating
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.TagNamedRating
import com.raulshma.jellyplay.core.model.formatNamedRating
import com.raulshma.jellyplay.core.model.mdbListScaleMax
import com.raulshma.jellyplay.core.ui.components.LocalMediaTags
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntriesPage
import com.raulshma.jellyplay.core.model.SearchResult
import com.raulshma.jellyplay.core.model.TmdbReleaseDates
import com.raulshma.jellyplay.core.model.seerr.SeerrRatings
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderRegion
import com.raulshma.jellyplay.core.model.seerr.TmdbDetails
import com.raulshma.jellyplay.core.model.seerr.TmdbReview
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.ScopedIcon
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_reviews_all
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_reviews
import com.raulshma.jellyplay.feature.details.generated.resources.jellyplay_det_ratings_title
import org.jetbrains.compose.resources.stringResource

/**
 * The detail section module (the glossary term): everything one detail section
 * knows about itself — admission (does this media get this section), the
 * optional fetch/enrichment arm, and the renderer — behind one small interface
 * registered in [DetailSectionRegistry]. The Home row module's pattern applied
 * to the section whose inputs restated themselves in four places (state field,
 * content-bag field, admission fold row, hand-wired renderer + enrichment).
 *
 * [DetailSectionKind.delayIndex] stays on the enum (the render order's single
 * source of truth); a module renders into its kind's stagger slot, never
 * restating the index. The event projection a full module would also carry
 * still lives in [DetailContentCallbacks] — a later batch.
 *
 * The migration ran in batches — the two ratings-adjacent pilots
 * ([PluginRatingsSectionModule], [TmdbReviewsSectionModule]), the four
 * collection-family/strip rows ([SpecialFeaturesSectionModule],
 * [CollectionItemsSectionModule], [UpcomingEpisodesSectionModule],
 * [MoreInCollectionSectionModule]), then the final batches that moved the last
 * sections' fold rows and renderer branches verbatim — until every
 * [DetailSectionKind] is module-owned and the former hand fold and renderer
 * `when` retired. The event projection a full module would also carry still
 * lives in [DetailContentCallbacks] — a later batch.
 */
internal interface DetailSectionModule {

    /** The section this module owns; its [DetailSectionKind.delayIndex] is the render slot. */
    val kind: DetailSectionKind

    /**
     * Admission: does this media get this section. Reads the same state
     * surface the former admission fold read, so migrating a section is a
     * verbatim move of its fold row. Media-family gates read [detail]; the
     * render-side content gates (list emptiness inside an admitted slot)
     * stay in [Content]. [showActionButtons]/[showMediaInfo] are the body's
     * portrait-only params (the fold's ACTION_ROW / MEDIA_INFO rows) — only
     * those two modules read them; every other module ignores both.
     */
    fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean = true,
        showMediaInfo: Boolean = true,
    ): Boolean

    /**
     * The renderer slot. [scope] bundles the region params the body's dispatch
     * already holds; a module reads what its region needs. The delayIndex
     * comes from [kind], never restated.
     */
    @Composable
    fun Content(scope: DetailSectionRenderScope)
}

/**
 * The params a section's region renders from — the exact surface the body's
 * dispatch already holds, bundled so a module's
 * [DetailSectionModule.Content] slot takes one parameter and reads what its
 * region needs. [DetailSectionKind.delayIndex] is deliberately absent: it
 * stays on the enum.
 */
@Immutable
internal data class DetailSectionRenderScope(
    val state: DetailContentState,
    val callbacks: DetailContentCallbacks,
    val detail: MediaDetail,
    val item: MediaItem,
    val isLocalOrigin: Boolean,
    val bodyContentPad: Dp,
    val contentFocusRequester: FocusRequester?,
    /**
     * Tier-2 compact-phone header restructure (poster beside title, stream
     * pills under the Play row, demoted external links): set only by the
     * portrait body on compact non-TV widths; every other body/region reads
     * the shipped layout. Default false keeps every other scope untouched.
     */
    val tier2Compact: Boolean = false,
)

/**
 * The shared guard/write-funnel seams every enrichment arm reads, implemented
 * by [DetailViewModel] (thin delegations, no new state). This is the
 * guard/funnel half of the former 29-member mosaic host: everything else was
 * split into the per-family fetch roles below ([DetailRatingsRoles],
 * [DetailSimilarRoles], [DetailPluginRoles], [DetailMediaRoles],
 * [DetailCollectionStripRoles], [DetailAmbientRoles]) plus the ADR 0010 gate
 * role ([DetailPluginGateRole]) — each arm module declares ONLY the roles its
 * body reads, and the registry/enrichment-registry construction sites are the
 * single wiring points that hand them out.
 */
internal interface DetailSectionEnrichmentHost {

    /** The staleness guard's identity check at suspension-point writes ([DetailLoadGuard.isCurrent]). */
    fun isCurrent(itemId: String): Boolean

    /**
     * The single content-state write seam (the `_uiState.update` funnel).
     * Returns the state it wrote, so a caller at a suspension point can tell
     * its own write from a superseder's ([sweepPlaylistEntriesIntoState]).
     */
    fun updateState(reduce: (DetailUiState) -> DetailUiState): DetailUiState

    /**
     * The projected detail-preference snapshot the arms' BODY-pref halves read
     * (the externalRatings convention: the gate lambda stays a pure snapshot
     * read, so a user preference is checked in the body instead).
     */
    fun detailPreferences(): DetailPreferences

    /**
     * The shared bounded-parallel fan-out (the VM's hydration semaphore,
     * [com.raulshma.jellyplay.core.concurrency.mapConcurrentCatching] semantics:
     * order-preserving, per-item failures drop) — the franchise members and
     * plugin-similar hydrations ride it.
     */
    suspend fun <T, R> mapConcurrent(items: List<T>, transform: suspend (T) -> R): List<R>

    /** The published detail state read (suspension-point reads: isSeerrConnected, seasonRatings). */
    fun currentState(): DetailUiState = DetailUiState()
}

/**
 * The ADR 0010 plugin feature gate as its own role (one latched probe per
 * item navigation AND the user's per-feature toggle) — the DetailViewModel's
 * ONE gate seam, kept a role by the ADR's capability-probe contract: plugin
 * gating goes through the status store only, never per-endpoint 404 handling.
 */
internal interface DetailPluginGateRole {

    suspend fun pluginFeature(feature: String, itemId: String): Boolean
}

/**
 * The ratings-family fetch roles: the plugin's mdblist chip row and per-season
 * TMDB scores, the Seerr ratings leg, the direct-TMDB fallback, and the OMDb
 * awards leg with its appearance toggle. Carried by the PLUGIN_RATINGS section
 * arm and the externalRatings / pluginSeasonRatings state arms.
 *
 * Like every batch-3 role these carry DEFAULT bodies with the unwired-seam
 * contract the plugin arms document: an unoverridden role degrades to silent
 * absence (null / empty / false), so a test fake overrides only the roles its
 * arm exercises.
 */
internal interface DetailRatingsRoles {

    /**
     * The mdblist ratings role ([com.raulshma.jellyplay.core.network.api.JellyPlayRatingsRoutes.getMdbListRatings]).
     * Null when the plugin seam is unwired (direct-construction tests) — the
     * arm degrades to silent absence.
     */
    suspend fun mdbListRatings(imdbId: String): Result<List<JellyPlayPluginRating>?>? = null

    /** The Seerr ratings read ([SeerrRepository.getRatings]) — the externalRatings arm's first leg. */
    suspend fun seerrRatings(tmdbId: Int, mediaType: String): Result<SeerrRatings> =
        Result.failure(UnsupportedOperationException("unwired"))

    /** The direct-TMDB details read — the externalRatings fallback leg. Null when the seam is unwired. */
    suspend fun tmdbDetails(tmdbId: Int, mediaType: MediaType): TmdbDetails? = null

    /** The OMDb awards read. Null when the plugin seam is unwired — silent absence. */
    suspend fun omdbAwards(imdbId: String): JellyPlayPluginOmdbAwards? = null

    /** DoesTheDogDie warnings. Null when unwired — silent absence. */
    suspend fun dtddWarnings(mediaType: String, tmdbId: String): com.raulshma.jellyplay.core.model.DtddWarnings? = null

    /** DoesTheDogDie topic catalog (the tracked-triggers picker). Empty when unwired. */
    suspend fun dtddCatalog(): List<com.raulshma.jellyplay.core.model.DtddCatalogTopic> = emptyList()

    /** The user's tracked DTDD trigger names (library slice). Empty when unwired. */
    fun dtddTrackedTriggers(): List<String> = emptyList()

    /** Wikidata title awards. Null when unwired — silent absence. */
    suspend fun wikidataTitleAwards(mediaType: String, tmdbId: String): com.raulshma.jellyplay.core.model.WikidataAwards? = null

    /** Chart ribbons. Null when unwired — silent absence. */
    suspend fun awardRibbons(mediaType: String, tmdbId: String, imdbId: String?): com.raulshma.jellyplay.core.model.AwardRibbons? = null

    /** The appearance toggle for award badges — the externalRatings awards leg. */
    fun awardsBadgesEnabled(): Boolean = false

    /** The per-season TMDB scores. Null when the plugin seam is unwired — silent absence. */
    suspend fun tmdbSeasonRatings(tmdbId: String, seasonNumber: Int): Map<Int, JellyPlayEpisodeScore>? = null

    /** TMDB Cinema/Digital/Physical release dates for a movie. Null when unwired/empty. */
    suspend fun tmdbMovieReleaseDates(tmdbId: Int): TmdbReleaseDates? = null

    /** Direct TMDB watch providers for a movie or TV series across regions. */
    suspend fun tmdbWatchProviders(tmdbId: Int, mediaType: MediaType): Map<String, SeerrWatchProviderRegion>? = null

    /** Direct TMDB watch providers for a specific TV season across regions. */
    suspend fun tmdbSeasonWatchProviders(tmdbId: Int, seasonNumber: Int): Map<String, SeerrWatchProviderRegion>? = null

    /** Optional companion-plugin Elsewhere proxy hook (server cache). */
    suspend fun pluginElsewhere(
        itemId: String,
        tmdbId: Int,
        mediaType: MediaType,
        region: String,
    ): ElsewhereAvailability? = null

    /** Resolves a parent series' TMDB id when a SEASON detail lacks its own TMDB id. */
    suspend fun seriesTmdbId(seriesId: String): Int? = null

    /** Currently configured Seerr streaming region (defaults to `"US"`). */
    fun seerrStreamingRegion(): String = "US"
}

/**
 * The similar/boxset-family fetch roles: the stock server "More like this"
 * read, the LOCAL-origin on-device counterpart, and the BoxSet ancestors the
 * franchise rows enumerate. Carried by the similarItems / localRelatedItems
 * state arms and the MORE_IN_COLLECTION section arm.
 */
internal interface DetailSimilarRoles {

    /** The stock similar read ([DetailFeed.getSimilarItems]) — the similarItems arm. */
    suspend fun similarItems(itemId: String, limit: Int): Result<List<MediaItem>> = Result.success(emptyList())

    /** The on-device related read ([OfflineRepository.getLocalRelated]) — the localRelatedItems arm. */
    suspend fun localRelatedItems(
        currentId: String,
        genres: List<String>,
        studios: List<String>,
        limit: Int,
    ): List<MediaItem> = emptyList()

    /** The BoxSet ancestors read ([MediaCatalogueEnrichments.getBoxSetsContaining]) — the franchise arm's enumerate leg. */
    suspend fun boxSetsContaining(itemId: String): Result<List<CollectionSummary>>
}

/**
 * The plugin data roles behind the ADR 0010 arms that consume plugin PAYLOADS
 * (as opposed to the [DetailPluginGateRole] gate): the scored similar ids and
 * their batched hydration, the pipeline flag, and the anime markers. All
 * default to the plugin contract's silent absence.
 */
internal interface DetailPluginRoles {

    /** The plugin-scored similar ids ([JellyPlayPluginApiRoles.getJellyPlaySimilarItems]). Empty when unwired. */
    suspend fun pluginSimilarIds(itemId: String, limit: Int): List<String> = emptyList()

    /**
     * The batched hydration of the scored similar ids ([LibraryApiClient.getItemsByIds] —
     * ONE `/Items?ids=` read; the row renders poster cards, so list-grade
     * fields suffice) — the pluginSimilarItems arm. Ids the server no longer
     * knows are absent (found-only); the caller restores the requested (score)
     * order. Empty when unwired.
     */
    suspend fun mediaDetailItems(ids: List<String>): List<MediaItem> = emptyList()

    /** The capabilities' server-similar-pipeline flag ([JellyPlayCapabilities.serverSimilarPipeline]). */
    fun serverSimilarPipeline(): Boolean = false

    /** The series-scoped anime markers. Null when the plugin seam is unwired — silent absence. */
    suspend fun animeMarkers(seriesId: String, providerSeriesId: String): List<JellyPlayEpisodeMarker>? = null
}

/**
 * The media/trailer/stream fetch roles: the segments pre-warm, the merged
 * trailer list's local leg, the ambient ThemeVideo clips, and the stream-URL
 * shaper the themeVideo arm plays through.
 */
internal interface DetailMediaRoles {

    /** The media-segments pre-warm ([PlaybackRepository.getMediaSegments]) — the mediaSegments arm. */
    suspend fun mediaSegments(itemId: String): Result<List<MediaSegment>> = Result.success(emptyList())

    /** The server-hosted local trailers ([LibraryApiClient.getLocalTrailers]) — the trailers arm. */
    suspend fun localTrailers(itemId: String): Result<List<MediaItem>> = Result.success(emptyList())

    /** The server ThemeVideo clips ([LibraryApiClient.getThemeVideos]) — the themeVideo arm. */
    suspend fun themeVideoClips(itemId: String): List<MediaItem> = emptyList()

    /** The shaped stream URL ([PlaybackRepository.getStreamUrl]) — the themeVideo arm. Blank by default. */
    fun streamUrl(itemId: String, mediaSourceId: String): String = ""
}

/**
 * The collection-family/strip fetch roles: the item-attached extras, the
 * collection-members page, and the series "Airing next" strip. Carried by the
 * SPECIAL_FEATURES / COLLECTION_ITEMS / UPCOMING_EPISODES section arms and the
 * franchise rows' member hydration.
 */
internal interface DetailCollectionStripRoles {

    /** The item-attached extras read ([LibraryApiClient.getSpecialFeatures]) — the SPECIAL_FEATURES arm. */
    suspend fun specialFeatures(itemId: String): Result<List<MediaItem>>

    /**
     * The collection-members page read ([CollectionOperations.getCollectionItems]) —
     * the COLLECTION_ITEMS arm, and the franchise rows' per-BoxSet members.
     */
    suspend fun collectionItems(collectionId: String, startIndex: Int = 0, limit: Int): Result<SearchResult>

    /** The series "Airing next" strip read ([LibraryApiClient.getUpcoming]) — the UPCOMING_EPISODES arm. */
    suspend fun upcomingEpisodes(parentId: String, limit: Int): Result<List<MediaItem>>

    /** Rich playlist entries page read ([PlaylistEntriesReader.getPlaylistEntries]) — the PLAYLIST_ITEMS arm. */
    suspend fun playlistEntries(
        playlistId: String,
        startIndex: Int = 0,
        limit: Int = PLAYLIST_ITEMS_PAGE_SIZE,
    ): Result<PlaylistEntriesPage> = Result.success(PlaylistEntriesPage(emptyList()))
}

/**
 * The ambient side-effect roles: the arms whose "fetch" is a trigger rather
 * than a state payload — the Sonarr/ARR server resolve
 * that latches the canManageSeries flag, and the Seerr companion discovery
 * trigger. Default no-op/success like the other batch-3 roles.
 */
internal interface DetailAmbientRoles {

    /** The ARR servers resolve ([ArrRepository.resolveServers]) — the arrServerResolve arm. */
    suspend fun resolveArrServers(): Result<ArrServiceSummary> = Result.success(ArrServiceSummary())

    /**
     * The tracked probe for a movie's tmdb id: true = tracked on
     * some instance, false = tracked nowhere, null = unknown (probe failed /
     * seam unwired — the menu leaves both Manage and Add hidden).
     */
    suspend fun probeArrMovieTracked(tmdbId: Int): Boolean? = null

    /** The tracked probe for a series' tvdb id — the [probeArrMovieTracked] twin. */
    suspend fun probeArrSeriesTracked(tvdbId: Int): Boolean? = null

    /** The Seerr companion trigger (the VM's loadSeerrDataIfNeeded) — the seerrDiscovery arm. No-op by default. */
    suspend fun triggerSeerrDiscovery(detail: MediaDetail) {}
}

/**
 * The PLUGIN_RATINGS section module: the companion plugin's
 * aggregated external-ratings row (ADR 0010). Admission is the silent-absence
 * contract (no plugin data → no slot at all); the renderer and the mdblist
 * fetch arm moved verbatim from MediaDetailBodySections.kt and
 * DetailViewModel's declaration list respectively.
 */
internal object PluginRatingsSectionModule : DetailSectionModule {

    override val kind: DetailSectionKind = DetailSectionKind.PLUGIN_RATINGS

    override fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean,
        showMediaInfo: Boolean,
    ): Boolean =
        state.core.late.pluginRatings.isNotEmpty()

    /**
     * The module's arm: the plugin probe + mdblist fetch, verbatim from the
     * former hand-written entry. Declares only the roles it reads — the shared
     * guard/funnel host, the ADR 0010 gate role, and the ratings roles.
     */
    fun enrichments(
        host: DetailSectionEnrichmentHost,
        pluginGate: DetailPluginGateRole,
        ratings: DetailRatingsRoles,
    ): List<DetailEnrichment> = listOf(
        DetailEnrichment(
            name = "pluginRatings",
            // The feature-key gate is a suspend probe, so it lives in the BODY
            // (the gate stays a pure snapshot read); failure/null → the field
            // stays empty → the section is silently absent.
            gate = { it.remoteDiscoveryAllowed },
        ) { inputs ->
            if (!pluginGate.pluginFeature(JellyPlayPluginFeatures.Ratings, inputs.itemId)) return@DetailEnrichment
            val imdbId = resolveImdbId(inputs.detail) ?: return@DetailEnrichment
            val ratingsResult = ratings.mdbListRatings(imdbId)?.getOrNull() ?: return@DetailEnrichment
            if (!host.isCurrent(inputs.itemId)) return@DetailEnrichment
            host.updateState {
                // Scoreless entries would render an empty chip — dropped here so
                // the section's emptiness check matches what it can render.
                it.copy(late = it.late.copy(pluginRatings = ratingsResult.filter { r -> r.score != null }))
            }
        },
    )

    /**
     * One non-clickable chip per source the server sent, rendered verbatim
     * ("Source Score"), plus the no-plugin strip's chips merged into the
     * same FlowRow while the plugin row renders. Silent absence is the
     * plugin contract — there is no error or loading state by design.
     */
    @Composable
    override fun Content(scope: DetailSectionRenderScope) {
        val ratings = scope.state.core.late.pluginRatings
        StaggeredDetailSection(visible = ratings.isNotEmpty(), delayIndex = kind.delayIndex) {
            Column(modifier = Modifier.padding(horizontal = scope.bodyContentPad)) {
                FadingItem {
                    Text(
                        text = stringResource(Res.string.jellyplay_det_ratings_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.semantics { heading() },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.height(10.dp))
                FadingItem {
                    // Chips wrap (the header metadata row's FlowRow shape) — the
                    // source set is small (≤6) and reads as one line on every
                    // width that matters.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // MDBList multi-scale: the studio's scale
                        // preferences format every plugin chip (native scales
                        // pass through; Roger Ebert renders x/4 natively).
                        val mediaTagConfig = LocalMediaTags.current.config
                        ratings.forEach { entry ->
                            val score = entry.score ?: return@forEach
                            val scaled = formatNamedRating(
                                TagNamedRating(entry.source, score, mdbListScaleMax(entry.source)),
                                mediaTagConfig,
                            )
                            TagChip(
                                label = "${entry.source} $scaled",
                                containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                                contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.95f),
                                enabled = false,
                                leadingIcon = {
                                    ScopedIcon(
                                        lucide = Tabler.Outline.Star,
                                        material = Tabler.Filled.Star,
                                        emoji = "⭐",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.95f),
                                    )
                                },
                            )
                        }
                        // The external-ratings chips, after the plugin sources (the merge
                        // order). Suppressed while the probe says the plugin owns
                        // ratings AND this row is rendering — never duplicated.
                        if (
                            externalRatingsMergedIntoPluginRow(
                                hasPluginRatings = ratings.isNotEmpty(),
                                external = scope.state.core.late.externalRatings,
                                externalSuppressedByPlugin = scope.state.core.late.externalRatingsSuppressedByPlugin,
                            )
                        ) {
                            // Non-compact: these chips sit beside the plugin
                            // TagChips above, whose height they keep.
                            RatingsRow(
                                critics = scope.state.core.late.externalRatings.critics,
                                audience = scope.state.core.late.externalRatings.audience,
                                imdb = scope.state.core.late.externalRatings.imdb,
                                tmdb = scope.state.core.late.externalRatings.tmdb,
                                rtUrl = scope.state.core.late.externalRatings.rtUrl,
                                imdbUrl = scope.state.core.late.externalRatings.imdbUrl,
                                tmdbUrl = scope.state.core.late.externalRatings.tmdbUrl,
                                awards = scope.state.core.late.externalRatings.awards,
                                compact = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The TMDB_REVIEWS section module: the TMDB review cards — a
 * preview of [REVIEWS_PREVIEW_COUNT] cards inline plus the "All reviews (N)"
 * jump to Route.Reviews. Fetched regardless of Seerr connection, so admission
 * is content + the the `show_reviews` preference alone.
 */
internal object TmdbReviewsSectionModule : DetailSectionModule {

    override val kind: DetailSectionKind = DetailSectionKind.TMDB_REVIEWS

    override fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean,
        showMediaInfo: Boolean,
    ): Boolean =
        state.preferences.showReviews && state.core.late.tmdbReviews.isNotEmpty()

    // The enrichment arm is deliberately empty: the reviews fetch rides the
    // seerrDiscovery declaration's TmdbCompanion leg — the shared 350ms
    // frame-priority delay, the one-per-navigation idempotency latch, and the
    // shared landings fold — and a reviews-only declaration would fork all
    // three. The fetch arm rejoins this module when that leg decomposes.

    /**
     * The preview slot: [REVIEWS_PREVIEW_COUNT] cards inline (bodies capped at
     * the former 6-line preview), the "All reviews (N)" button when the
     * fetched list hides reviews behind the preview ([tmdbReviewsPreviewSplit]).
     * The card vocabulary is the shared [TmdbReviewCard] — the same renderer
     * the Route.Reviews screen shows uncapped.
     */
    @Composable
    override fun Content(scope: DetailSectionRenderScope) {
        StaggeredDetailSection(
            visible = scope.state.core.late.tmdbReviews.isNotEmpty(),
            delayIndex = kind.delayIndex,
        ) {
            ReviewsSection(
                reviews = scope.state.core.late.tmdbReviews,
                onAllReviews = {
                    scope.callbacks.navigation.onNavigate(
                        com.raulshma.jellyplay.core.ui.navigation.Route.Reviews(scope.state.itemId),
                    )
                },
                // The detail_reviews_preview_lines pref (the shipped 6).
                previewLines = scope.state.preferences.reviewsPreviewLines,
            )
        }
    }
}

/**
 * The reviews section's body: the preview cards + the "All reviews" jump.
 * Moved verbatim from MediaDetailBody.kt (the former private `ReviewsSection`).
 */
@Composable
private fun ReviewsSection(
    reviews: List<TmdbReview>,
    onAllReviews: () -> Unit,
    /** Per-card preview line cap (the detail_reviews_preview_lines pref; the shipped 6). */
    previewLines: Int = 6,
) {
    val bodyContentPad = LocalAdaptiveInfo.current.contentPadding(isTv = LocalTvMode.current)
    val split = remember(reviews) { tmdbReviewsPreviewSplit(reviews) }
    Column(modifier = Modifier.padding(horizontal = bodyContentPad)) {
        FadingItem {
            Text(
                text = stringResource(Res.string.detail_section_reviews),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.semantics { heading() },
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            split.preview.forEach { review ->
                FadingItem {
                    TmdbReviewCard(review = review, contentMaxLines = previewLines)
                }
            }
            split.allCount?.let { allCount ->
                FadingItem {
                    val allReviewsFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                    Text(
                        text = stringResource(Res.string.detail_reviews_all, allCount),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(ShapeCache.smooth16)
                            .then(allReviewsFocusState.focusModifier)
                            .then(Modifier.tvFocusIndicator(allReviewsFocusState, ShapeCache.smooth16))
                            .clickable(onClick = onAllReviews)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * The SPECIAL_FEATURES section module: the special features / extras
 * poster row (remote discovery only). Admission and the fetch arm moved
 * verbatim from DetailSectionAdmission's fold row and DetailViewModel's
 * hand-written entry; the renderer slot routes to the existing
 * [DetailSpecialFeaturesSection] family composable.
 */
internal object SpecialFeaturesSectionModule : DetailSectionModule {

    override val kind: DetailSectionKind = DetailSectionKind.SPECIAL_FEATURES

    override fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean,
        showMediaInfo: Boolean,
    ): Boolean =
        state.core.capabilities.remoteDiscovery && state.core.late.specialFeatures.isNotEmpty()

    /** The module's arm, verbatim from the former hand-written entry (strip roles only). */
    fun enrichments(
        host: DetailSectionEnrichmentHost,
        strip: DetailCollectionStripRoles,
    ): List<DetailEnrichment> = listOf(
        DetailEnrichment(
            name = "specialFeatures",
            gate = { it.remoteDiscoveryAllowed },
        ) { inputs ->
            // Fetch special features / extras (featurettes, deleted scenes, etc.)
            // concurrently so the core detail renders immediately; the result lands
            // in specialFeatures and renders as its own horizontal row.
            strip.specialFeatures(inputs.itemId)
                .onSuccess { extras ->
                    if (!host.isCurrent(inputs.itemId)) return@onSuccess
                    host.updateState { it.copy(late = it.late.copy(specialFeatures = extras)) }
                }
        },
    )

    @Composable
    override fun Content(scope: DetailSectionRenderScope) {
        DetailSpecialFeaturesSection(
            delayIndex = kind.delayIndex,
            state = scope.state,
            callbacks = scope.callbacks,
            bodyContentPad = scope.bodyContentPad,
        )
    }
}

/**
 * The COLLECTION_ITEMS section module: the collection members row.
 * Admission is the media family alone (the empty-members gate is render-side,
 * exactly as the fold row had it); the fetch arm moved verbatim from
 * DetailViewModel's hand-written entry, and the renderer slot routes to the
 * existing [DetailCollectionItemsSection] family composable.
 */
internal object CollectionItemsSectionModule : DetailSectionModule {

    override val kind: DetailSectionKind = DetailSectionKind.COLLECTION_ITEMS

    override fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean,
        showMediaInfo: Boolean,
    ): Boolean =
        detail.item.mediaType == MediaType.COLLECTION

    /** The module's arm, verbatim from the former hand-written entry (strip roles only). */
    fun enrichments(
        host: DetailSectionEnrichmentHost,
        strip: DetailCollectionStripRoles,
    ): List<DetailEnrichment> = listOf(
        DetailEnrichment(
            name = "collectionItems",
            // Collections are remote-only companion content (not part of the
            // snapshot); gated on remoteDiscovery so a local origin never
            // starts it.
            gate = {
                it.remoteDiscoveryAllowed && it.mediaType == MediaType.COLLECTION
            },
        ) { inputs ->
            strip.collectionItems(collectionId = inputs.itemId, limit = 100)
                .onSuccess { result ->
                    if (!host.isCurrent(inputs.itemId)) return@onSuccess
                    host.updateState { it.copy(late = it.late.copy(collectionItems = result.items)) }
                }
        },
    )

    @Composable
    override fun Content(scope: DetailSectionRenderScope) {
        DetailCollectionItemsSection(
            delayIndex = kind.delayIndex,
            state = scope.state,
            callbacks = scope.callbacks,
            bodyContentPad = scope.bodyContentPad,
        )
    }
}

internal const val PLAYLIST_ITEMS_PAGE_SIZE = 200

/**
 * The PLAYLIST_ITEMS section module: ordered playlist entries list for
 * `MediaType.PLAYLIST` items. The enrichment sweeps every page of the rich
 * [PlaylistEntriesPage] rows on open ([sweepPlaylistEntriesIntoState] — rows
 * append as each page lands), so the section, the header's runtime total,
 * Shuffle and the download checklist all read one complete list.
 */
internal object PlaylistItemsSectionModule : DetailSectionModule {

    override val kind: DetailSectionKind = DetailSectionKind.PLAYLIST_ITEMS

    override fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean,
        showMediaInfo: Boolean,
    ): Boolean =
        detail.item.mediaType == MediaType.PLAYLIST

    fun enrichments(
        host: DetailSectionEnrichmentHost,
        strip: DetailCollectionStripRoles,
    ): List<DetailEnrichment> = listOf(
        DetailEnrichment(
            name = "playlistEntries",
            // Both origins: a remote playlist reads the server, a downloaded
            // one its saved entry list — the role picks the read by origin.
            gate = { it.mediaType == MediaType.PLAYLIST && (it.remoteDiscoveryAllowed || it.isLocal) },
        ) { inputs ->
            sweepPlaylistEntriesIntoState(
                write = host::updateState,
                isCurrent = { host.isCurrent(inputs.itemId) },
            ) { startIndex, limit ->
                strip.playlistEntries(playlistId = inputs.itemId, startIndex = startIndex, limit = limit)
            }
        },
    )

    @Composable
    override fun Content(scope: DetailSectionRenderScope) {
        DetailPlaylistItemsSection(
            delayIndex = kind.delayIndex,
            state = scope.state,
            callbacks = scope.callbacks,
            bodyContentPad = scope.bodyContentPad,
        )
    }
}

/**
 * The UPCOMING_EPISODES section module: the "Airing next" strip,
 * SERIES detail only. Admission is content + the `show_upcoming_strip`
 * preference (the fold row's terms — content-driven, NOT media-type-driven;
 * the SERIES-only rule lives on the enrichment's gate). The fetch arm moved
 * verbatim from DetailViewModel's hand-written entry — including the keying
 * rule: the fetch keys on `parentId` = the loaded item id, which inside the
 * SERIES-only gate IS the series id (an EPISODE/SEASON detail's series id
 * differs, and those types are excluded rather than re-keyed). The renderer
 * slot routes to the existing [DetailUpcomingEpisodesSection] family
 * composable.
 */
internal object UpcomingEpisodesSectionModule : DetailSectionModule {

    override val kind: DetailSectionKind = DetailSectionKind.UPCOMING_EPISODES

    override fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean,
        showMediaInfo: Boolean,
    ): Boolean =
        state.preferences.showUpcomingStrip && state.core.late.upcomingEpisodes.isNotEmpty()

    /** The module's arm, verbatim from the former hand-written entry (strip roles only). */
    fun enrichments(
        host: DetailSectionEnrichmentHost,
        strip: DetailCollectionStripRoles,
    ): List<DetailEnrichment> = listOf(
        DetailEnrichment(
            name = "upcoming",
            gate = { it.remoteDiscoveryAllowed && it.mediaType == MediaType.SERIES },
        ) { inputs ->
            // The user-pref half of the gate rides the body (the franchise
            // convention); the strip bound rides the same snapshot (the
            // detail_upcoming_limit pref).
            if (!host.detailPreferences().showUpcomingStrip) return@DetailEnrichment
            strip.upcomingEpisodes(parentId = inputs.itemId, limit = host.detailPreferences().upcomingEpisodesLimit)
                .onSuccess { upcoming ->
                    if (!host.isCurrent(inputs.itemId)) return@onSuccess
                    host.updateState { it.copy(late = it.late.copy(upcomingEpisodes = upcoming)) }
                }
        },
    )

    @Composable
    override fun Content(scope: DetailSectionRenderScope) {
        DetailUpcomingEpisodesSection(
            delayIndex = kind.delayIndex,
            state = scope.state,
            callbacks = scope.callbacks,
            bodyContentPad = scope.bodyContentPad,
        )
    }
}

/**
 * The MORE_IN_COLLECTION section module: the "More in {collection}"
 * franchise rows (BoxSet ancestors + members), declared just before the
 * similar rows and sharing their slot-10 band. Admission counts only VISIBLE
 * rows (a row the user eye-hid is excluded — not just render-side — so a
 * fully hidden row family doesn't leave an empty admitted slot's gap; the
 * fold's `from` projection moved verbatim). The fetch arm moved verbatim from
 * DetailViewModel's hand-written entry — the enumerate-then-hydrate fan-out
 * over [FRANCHISE_MAX_COLLECTIONS] BoxSets, whose constants live beside the
 * row's presentation ([FRANCHISE_MEMBER_LIMIT] included). The renderer slot
 * routes to the existing [DetailMoreInCollectionSection] family composable.
 */
internal object MoreInCollectionSectionModule : DetailSectionModule {

    override val kind: DetailSectionKind = DetailSectionKind.MORE_IN_COLLECTION

    override fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean,
        showMediaInfo: Boolean,
    ): Boolean =
        state.preferences.showMoreInCollection &&
            // The franchise admission counts only VISIBLE rows: a row the user
            // eye-hid is excluded here (not just render-side) so a fully
            // hidden row family doesn't leave an empty admitted slot's gap in
            // the body column.
            state.core.late.franchiseCollections.any { collection ->
                collection.id !in state.core.hiddenFranchiseCollections[state.itemId].orEmpty()
            }

    /**
     * The module's arm, verbatim from the former hand-written entry. Declares
     * the strip roles (per-BoxSet members) plus the similar roles (the
     * BoxSet-ancestor enumerate leg).
     */
    fun enrichments(
        host: DetailSectionEnrichmentHost,
        strip: DetailCollectionStripRoles,
        similar: DetailSimilarRoles,
    ): List<DetailEnrichment> = listOf(
        DetailEnrichment(
            name = "franchise",
            // The "More in this collection" franchise rows. MOVIE/SERIES
            // only — BoxSet ancestry is a film-franchise concept, and the
            // members read is a per-collection page the other families have
            // no use for. Ancestors → up to [FRANCHISE_MAX_COLLECTIONS]
            // BoxSets → each hydrated with its members in the server's
            // default order; rows with no (non-self) members drop out and a
            // wholly empty fold leaves the field empty — silent absence.
            gate = {
                it.remoteDiscoveryAllowed &&
                    (it.mediaType == MediaType.MOVIE || it.mediaType == MediaType.SERIES)
            },
        ) { inputs ->
            // The user-pref half of the gate rides the body: the gate lambda
            // stays a pure snapshot read (the DetailEnrichmentInputs
            // contract), so `showMoreInCollection` is checked here instead —
            // a preference read, not snapshot state (the externalRatings
            // convention).
            if (!host.detailPreferences().showMoreInCollection) return@DetailEnrichment
            // The arm's bounds are the detail_franchise_box_limit /
            // detail_franchise_member_limit prefs (the shipped 2 x 50 are the
            // FRANCHISE_* constants the defaults mirror).
            val franchisePrefs = host.detailPreferences()
            // The franchise read rides the repository's cache (the detail
            // cluster's boxsets-containing member): the enumerate-then-probe
            // fan-out below is the costliest enrichment, so a re-entry inside
            // its TTL window re-serves the row instead of re-probing.
            val boxSets = similar.boxSetsContaining(inputs.itemId)
                .getOrNull()
                ?.take(franchisePrefs.franchiseBoxLimit)
                .orEmpty()
            if (boxSets.isEmpty()) return@DetailEnrichment
            // The shared bounded-parallel members hydration (the
            // pluginSimilarItems idiom): per-BoxSet failures and empty member
            // lists drop out; the source order is preserved
            // (mapConcurrentCatching is order-preserving), so the rows keep
            // the server's default order.
            val rows = host.mapConcurrent(boxSets) { boxSet ->
                val members = strip.collectionItems(collectionId = boxSet.id, limit = franchisePrefs.franchiseMemberLimit)
                    .getOrNull()
                    ?.items
                    // The loaded item never renders inside its own franchise
                    // row (the similarItems enrichment's self-filter).
                    ?.filter { it.id != inputs.itemId }
                    .orEmpty()
                if (members.isEmpty()) {
                    null
                } else {
                    DetailUiState.FranchiseCollection(id = boxSet.id, name = boxSet.name, members = members)
                }
            }.filterNotNull()
            if (rows.isEmpty()) return@DetailEnrichment
            if (!host.isCurrent(inputs.itemId)) return@DetailEnrichment
            host.updateState { it.copy(late = it.late.copy(franchiseCollections = rows)) }
        },
    )

    @Composable
    override fun Content(scope: DetailSectionRenderScope) {
        DetailMoreInCollectionSection(
            delayIndex = kind.delayIndex,
            state = scope.state,
            callbacks = scope.callbacks,
            bodyContentPad = scope.bodyContentPad,
        )
    }
}

/**
 * The ELSEWHERE ("Where to Watch") section module for Movie, Series, and Season
 * details: resolves multi-region streaming providers directly from TMDB (or via
 * the companion plugin proxy when available), grouping matching consecutive
 * series seasons cleanly.
 */
internal object ElsewhereSectionModule : DetailSectionModule {

    override val kind: DetailSectionKind = DetailSectionKind.ELSEWHERE

    override fun isAdmitted(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean,
        showMediaInfo: Boolean,
    ): Boolean {
        val elsewhere = state.core.late.elsewhere ?: return false
        val config = state.preferences.elsewhereConfig
        if (!config.enabled) return false
        val mediaType = detail.item.mediaType
        if (mediaType != MediaType.MOVIE && mediaType != MediaType.SERIES && mediaType != MediaType.SEASON) {
            return false
        }
        return elsewhere.providers.isNotEmpty() ||
            elsewhere.seasonGroups.isNotEmpty() ||
            elsewhere.allRegions.isNotEmpty() ||
            config.customNotAvailableMessage.isNotBlank()
    }

    fun enrichments(
        host: DetailSectionEnrichmentHost,
        ratings: DetailRatingsRoles,
    ) = listOf(
        DetailEnrichment(
            name = "elsewhere",
            gate = {
                it.remoteDiscoveryAllowed && (
                    it.detail.item.mediaType == MediaType.MOVIE ||
                        it.detail.item.mediaType == MediaType.SERIES ||
                        it.detail.item.mediaType == MediaType.SEASON
                    )
            },
        ) { inputs ->
            val config = host.detailPreferences().elsewhereConfig
            if (!config.enabled) return@DetailEnrichment
            val item = inputs.detail.item
            val tmdbMediaType = when (item.mediaType) {
                MediaType.MOVIE -> MediaType.MOVIE
                MediaType.SERIES, MediaType.SEASON -> MediaType.SERIES
                else -> return@DetailEnrichment
            }
            val tmdbId = resolveTmdbId(inputs.detail)?.takeIf { it > 0 }
                ?: if (item.mediaType == MediaType.SEASON) {
                    item.seriesId?.let { ratings.seriesTmdbId(it) }?.takeIf { it > 0 }
                } else {
                    null
                }
                ?: return@DetailEnrichment

            val rawRegion = if (config.useSeerrRegion) {
                ratings.seerrStreamingRegion().ifBlank { config.preferredRegion }
            } else {
                config.preferredRegion
            }
            val activeRegion = rawRegion.trim().uppercase().ifEmpty { "US" }

            val pluginResolved = ratings.pluginElsewhere(inputs.itemId, tmdbId, tmdbMediaType, activeRegion)
            if (pluginResolved != null) {
                if (!host.isCurrent(inputs.itemId)) return@DetailEnrichment
                host.updateState { it.copy(late = it.late.copy(elsewhere = pluginResolved)) }
                return@DetailEnrichment
            }

            val seriesRegions = ratings.tmdbWatchProviders(tmdbId, tmdbMediaType).orEmpty()
            val seasonRegions: Map<Int, Map<String, SeerrWatchProviderRegion>> = when (item.mediaType) {
                MediaType.SERIES -> {
                    val numberedSeasons = inputs.snapshot.seasons
                        .mapNotNull { it.indexNumber?.takeIf { n -> n > 0 } }
                        .distinct()
                        .sorted()
                    if (numberedSeasons.isEmpty()) {
                        emptyMap()
                    } else {
                        host.mapConcurrent(numberedSeasons) { seasonNumber ->
                            ratings.tmdbSeasonWatchProviders(tmdbId, seasonNumber)
                                ?.takeIf { it.isNotEmpty() }
                                ?.let { regions -> seasonNumber to regions }
                        }.filterNotNull().toMap()
                    }
                }
                MediaType.SEASON -> {
                    val seasonNumber = (item.indexNumber ?: item.seasonNumber)?.takeIf { it > 0 }
                    if (seasonNumber != null) {
                        val seasonMap = ratings.tmdbSeasonWatchProviders(tmdbId, seasonNumber).orEmpty()
                        if (seasonMap.isNotEmpty()) mapOf(seasonNumber to seasonMap) else emptyMap()
                    } else {
                        emptyMap()
                    }
                }
                else -> emptyMap()
            }

            val resolvedAllRegions = if (item.mediaType == MediaType.SEASON && seasonRegions.isNotEmpty()) {
                seasonRegions.values.first()
            } else {
                seriesRegions
            }
            if (
                resolvedAllRegions.isEmpty() &&
                seasonRegions.isEmpty() &&
                config.customNotAvailableMessage.isBlank()
            ) {
                return@DetailEnrichment
            }
            val resolved = ElsewhereResolver.resolve(
                regionCode = activeRegion,
                allRegions = resolvedAllRegions,
                seasonRegions = seasonRegions,
                config = config,
            )
            if (!host.isCurrent(inputs.itemId)) return@DetailEnrichment
            host.updateState { it.copy(late = it.late.copy(elsewhere = resolved)) }
        },
    )

    @Composable
    override fun Content(scope: DetailSectionRenderScope) {
        val elsewhere = scope.state.core.late.elsewhere ?: return
        StaggeredDetailSection(visible = true, delayIndex = kind.delayIndex) {
            ElsewhereSection(
                delayIndex = kind.delayIndex,
                elsewhere = elsewhere,
                config = scope.state.preferences.elsewhereConfig,
                bodyContentPad = scope.bodyContentPad,
            )
        }
    }
}

/**
 * The detail section registry: the ordered list of [DetailSectionModule]s —
 * one per [DetailSectionKind] (the completeness pin lives in
 * DetailSectionRegistryTest). [admittedSections] re-sorts the admitted kinds
 * into the enum's declaration order — the body's emission order — so a
 * module's position here can never reorder anything visually.
 */
internal object DetailSectionRegistry {

    val modules: List<DetailSectionModule> = listOf(
        HeaderSectionModule,
        ActionRowSectionModule,
        BookReadingCardSectionModule,
        MediaInfoSectionModule,
        OverviewSectionModule,
        ChaptersOrTocSectionModule,
        AlbumTracksSectionModule,
        PluginRatingsSectionModule,
        ElsewhereSectionModule,
        UpNextSectionModule,
        UpcomingEpisodesSectionModule,
        SeasonsSectionModule,
        CollectionItemsSectionModule,
        PlaylistItemsSectionModule,
        CastSectionModule,
        RelatedVideosSectionModule,
        MoreInCollectionSectionModule,
        MoreLikeThisSectionModule,
        JellyPlaySimilarSectionModule,
        SeerrRecommendationsSectionModule,
        SeerrSimilarSectionModule,
        SpecialFeaturesSectionModule,
        TmdbReviewsSectionModule,
        DownloadFooterSectionModule,
        SeerrSectionErrorSectionModule,
    )

    /** The module owning [kind], or null for a hand-written section. */
    fun moduleFor(kind: DetailSectionKind): DetailSectionModule? =
        modules.firstOrNull { it.kind == kind }

    /**
     * The module-owned admissions for this snapshot, in registry (= enum
     * declaration) order. The fold and the registry own disjoint kinds.
     */
    fun admittedKinds(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean = true,
        showMediaInfo: Boolean = true,
    ): List<DetailSectionKind> =
        modules.filter { it.isAdmitted(state, detail, showActionButtons, showMediaInfo) }.map { it.kind }

    /**
     * The body's full admission — the modules' admitted kinds, re-sorted into
     * [DetailSectionKind] declaration order. Every kind is module-owned (the
     * former hand fold retired with the last module batch), and the sort is
     * the structural pin on "registry modules never reorder the emission".
     * [sectionOrder] then applies the user's stored permutation (the
     * `detail_section_order` pref, split by the projection) — an empty list
     * (the default) keeps the emission byte-identical to the shipped order;
     * [applyDetailSectionOrder] reconciles a stored one (unknown tokens
     * dropped, missing sections appended canonically, the chrome kinds
     * pinned).
     */
    fun admittedSections(
        state: DetailContentState,
        detail: MediaDetail,
        showActionButtons: Boolean = true,
        showMediaInfo: Boolean = true,
        sectionOrder: List<String> = emptyList(),
    ): List<DetailSectionKind> =
        applyDetailSectionOrder(
            admittedKinds(state, detail, showActionButtons, showMediaInfo).sortedBy { it.ordinal },
            sectionOrder,
        )

    /**
     * The modules' enrichment registrations for the ViewModel's fan-out, in
     * registry order. This is the single wiring point for the section arms:
     * each module is handed ONLY the roles its arm reads (the per-family role
     * interfaces above), so a module can never reach a fetch outside its
     * family. The VM splices this list at the exact position the migrated
     * hand-written entries occupied (see DetailViewModel.enrichments).
     */
    fun enrichments(
        host: DetailSectionEnrichmentHost,
        pluginGate: DetailPluginGateRole,
        ratings: DetailRatingsRoles,
        strip: DetailCollectionStripRoles,
        similar: DetailSimilarRoles,
    ): List<DetailEnrichment> =
        PluginRatingsSectionModule.enrichments(host, pluginGate, ratings) +
            ElsewhereSectionModule.enrichments(host, ratings) +
            UpcomingEpisodesSectionModule.enrichments(host, strip) +
            CollectionItemsSectionModule.enrichments(host, strip) +
            PlaylistItemsSectionModule.enrichments(host, strip) +
            MoreInCollectionSectionModule.enrichments(host, strip, similar) +
            SpecialFeaturesSectionModule.enrichments(host, strip)
}

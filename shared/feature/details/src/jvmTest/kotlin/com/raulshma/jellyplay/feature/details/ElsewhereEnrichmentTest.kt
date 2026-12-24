package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.DetailAssets
import com.raulshma.jellyplay.core.model.DetailCapabilities
import com.raulshma.jellyplay.core.model.DetailContext
import com.raulshma.jellyplay.core.model.DetailOrigin
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.ElsewhereAvailability
import com.raulshma.jellyplay.core.model.ElsewhereConfig
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaDetailSnapshot
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.RemoteConnectivity
import com.raulshma.jellyplay.core.model.TmdbReleaseDates
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProvider
import com.raulshma.jellyplay.core.model.seerr.SeerrWatchProviderRegion
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ElsewhereEnrichmentTest {

    private class FakeHost(
        private val prefs: DetailPreferences = DetailPreferences(),
        initialState: DetailUiState = DetailUiState(),
    ) : DetailSectionEnrichmentHost {
        var state: DetailUiState = initialState
            private set

        override fun currentState(): DetailUiState = state

        override fun isCurrent(itemId: String): Boolean = true

        override fun updateState(reduce: (DetailUiState) -> DetailUiState): DetailUiState =
            reduce(state).also { state = it }

        override fun detailPreferences(): DetailPreferences = prefs

        override suspend fun <T, R> mapConcurrent(
            items: List<T>,
            transform: suspend (T) -> R,
        ): List<R> = items.map { transform(it) }
    }

    private fun inputs(
        detail: MediaDetail,
        seasons: List<MediaItem> = emptyList(),
        remoteAllowed: Boolean = true,
    ): DetailEnrichmentInputs {
        val snapshot = MediaDetailSnapshot(
            detail = detail,
            context = DetailContext(
                origin = DetailOrigin.REMOTE,
                connectivity = RemoteConnectivity.AVAILABLE,
                download = null,
                syncState = null,
                seriesAggregate = null,
            ),
            capabilities = DetailCapabilities(
                remoteDiscovery = remoteAllowed,
                remoteStreamSelection = true,
                localSubtitleSelection = false,
                localStreamInfo = false,
                personNavigation = true,
                studioNavigation = true,
                smartPlay = true,
                remoteWorkAllowed = remoteAllowed,
                localDownloadManagement = false,
                tagNavigation = true,
                chapters = false,
            ),
            assets = DetailAssets(),
            seasons = seasons,
        )
        return DetailEnrichmentInputs(
            itemId = detail.item.id,
            snapshot = snapshot,
        )
    }

    @Test
    fun elsewhereSectionModule_resolvesSeriesPerSeasonGroupsAndSyncsSeerrRegion() = runTest {
        val host = FakeHost(
            prefs = DetailPreferences(
                elsewhereConfig = ElsewhereConfig(
                    enabled = true,
                    useSeerrRegion = true,
                    preferredRegion = "US",
                ),
            ),
        )
        val netflix = SeerrWatchProvider(id = 8, name = "Netflix", logoPath = "/n.jpg", displayPriority = 1)
        val hulu = SeerrWatchProvider(id = 15, name = "Hulu", logoPath = "/h.jpg", displayPriority = 2)
        val roles = object : DetailRatingsRoles {
            override fun seerrStreamingRegion(): String = "GB"

            override suspend fun tmdbWatchProviders(
                tmdbId: Int,
                mediaType: MediaType,
            ): Map<String, SeerrWatchProviderRegion> = mapOf(
                "GB" to SeerrWatchProviderRegion(link = "https://tmdb.org/gb", streaming = listOf(netflix)),
            )

            override suspend fun tmdbSeasonWatchProviders(
                tmdbId: Int,
                seasonNumber: Int,
            ): Map<String, SeerrWatchProviderRegion> = when (seasonNumber) {
                1, 2 -> mapOf("GB" to SeerrWatchProviderRegion(streaming = listOf(netflix)))
                3 -> mapOf("GB" to SeerrWatchProviderRegion(streaming = listOf(hulu)))
                else -> emptyMap()
            }
        }

        val detail = MediaDetail(
            item = MediaItem(id = "ser1", name = "Series", mediaType = MediaType.SERIES),
            providerIds = mapOf("tmdb" to "100"),
        )
        val seasons = listOf(
            MediaItem(id = "s1", name = "S1", mediaType = MediaType.SEASON, indexNumber = 1),
            MediaItem(id = "s2", name = "S2", mediaType = MediaType.SEASON, indexNumber = 2),
            MediaItem(id = "s3", name = "S3", mediaType = MediaType.SEASON, indexNumber = 3),
        )
        val arm = ElsewhereSectionModule.enrichments(host, roles).single()
        val inp = inputs(detail, seasons = seasons)
        assertTrue(arm.gate(inp))
        arm.run(inp)

        val resolved = host.state.late.elsewhere
        assertNotNull(resolved)
        assertEquals("GB", resolved.activeRegion)
        assertEquals(2, resolved.seasonGroups.size)
        assertEquals(listOf(1, 2), resolved.seasonGroups[0].seasonNumbers)
        assertEquals(listOf(3), resolved.seasonGroups[1].seasonNumbers)
    }

    @Test
    fun elsewhereSectionModule_forSeason_fallsBackToSeriesTmdbIdAndRespectsPluginHook() = runTest {
        val host = FakeHost()
        val pluginAvailability = ElsewhereAvailability(
            activeRegion = "US",
            providers = listOf(SeerrWatchProvider(id = 9, name = "Prime", displayPriority = 1)),
        )
        val roles = object : DetailRatingsRoles {
            override suspend fun seriesTmdbId(seriesId: String): Int? = if (seriesId == "ser1") 555 else null

            override suspend fun pluginElsewhere(
                itemId: String,
                tmdbId: Int,
                mediaType: MediaType,
                region: String,
            ): ElsewhereAvailability? = if (tmdbId == 555) pluginAvailability else null
        }

        val seasonDetail = MediaDetail(
            item = MediaItem(
                id = "season-2",
                name = "Season 2",
                mediaType = MediaType.SEASON,
                seriesId = "ser1",
                indexNumber = 2,
            ),
        )
        val arm = ElsewhereSectionModule.enrichments(host, roles).single()
        val inp = inputs(seasonDetail)
        assertTrue(arm.gate(inp))
        arm.run(inp)

        assertEquals(pluginAvailability, host.state.late.elsewhere)
    }

    @Test
    fun elsewhereSectionModule_admissionGatesByPreferenceAndContent() {
        val detail = MediaDetail(item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE))
        val populated = ElsewhereAvailability(
            activeRegion = "US",
            providers = listOf(SeerrWatchProvider(id = 8, name = "Netflix")),
        )
        assertFalse(
            ElsewhereSectionModule.isAdmitted(
                DetailContentState(core = DetailUiState(detail = detail, late = DetailLateEnrichments(elsewhere = null)), itemId = "m1"),
                detail,
            ),
        )
        assertTrue(
            ElsewhereSectionModule.isAdmitted(
                DetailContentState(core = DetailUiState(detail = detail, late = DetailLateEnrichments(elsewhere = populated)), itemId = "m1"),
                detail,
            ),
        )
        assertFalse(
            ElsewhereSectionModule.isAdmitted(
                DetailContentState(
                    core = DetailUiState(detail = detail, late = DetailLateEnrichments(elsewhere = populated)),
                    itemId = "m1",
                    preferences = DetailPreferences(elsewhereConfig = ElsewhereConfig(enabled = false)),
                ),
                detail,
            ),
        )
    }

    @Test
    fun movieReleaseDatesEnrichment_populatesDatesForMoviesOnly() = runTest {
        val host = FakeHost()
        val roles = object : DetailRatingsRoles {
            override suspend fun tmdbMovieReleaseDates(tmdbId: Int): TmdbReleaseDates =
                TmdbReleaseDates(cinemaDate = "2026-03-01", digitalDate = "2026-04-15", physicalDate = "2026-05-20")
        }
        val arm = MovieReleaseDatesEnrichmentModule.enrichments(host, roles).single()

        val seriesInp = inputs(
            MediaDetail(item = MediaItem(id = "ser", name = "Series", mediaType = MediaType.SERIES), providerIds = mapOf("tmdb" to "10")),
        )
        assertFalse(arm.gate(seriesInp))
        assertNull(host.state.late.releaseDates)

        val movieInp = inputs(
            MediaDetail(item = MediaItem(id = "mov", name = "Movie", mediaType = MediaType.MOVIE), providerIds = mapOf("tmdb" to "10")),
        )
        assertTrue(arm.gate(movieInp))
        arm.run(movieInp)
        assertEquals(
            TmdbReleaseDates(cinemaDate = "2026-03-01", digitalDate = "2026-04-15", physicalDate = "2026-05-20"),
            host.state.late.releaseDates,
        )
    }
}

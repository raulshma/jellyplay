package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import com.raulshma.jellyplay.core.model.StreamType
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DetailHeaderMetricsTest {

    private fun episode(
        id: String,
        isPlayed: Boolean = false,
        runTimeTicks: Long? = 1_800_000_000L, // 3 minutes in ticks? Wait: 1s = 10M ticks; 30m = 18_000_000_000L
        playbackTicks: Long? = null,
        premiereDate: String? = null,
        seasonId: String? = "s1",
        seasonNumber: Int? = 1,
        isVirtual: Boolean = false,
    ): MediaItem = MediaItem(
        id = id,
        name = "Episode $id",
        mediaType = MediaType.EPISODE,
        isPlayed = isPlayed,
        runTimeTicks = runTimeTicks,
        playbackPositionTicks = playbackTicks,
        premiereDate = premiereDate,
        seasonId = seasonId,
        seasonNumber = seasonNumber,
        isVirtual = isVirtual,
    )

    @Test
    fun resolveDetailWatchProgress_forPartialMovie_computesPercentWatchedAndRemaining() {
        val runtime = 120 * 60 * 10_000_000L
        val watched = 30 * 60 * 10_000_000L
        val detail = MediaDetail(
            item = MediaItem(
                id = "m1",
                name = "Movie",
                mediaType = MediaType.MOVIE,
                runTimeTicks = runtime,
                playbackPositionTicks = watched,
            ),
        )
        val info = resolveDetailWatchProgress(DetailUiState(detail = detail), detail)
        assertNotNull(info)
        assertEquals(25, info.percentInt)
        assertEquals(watched, info.watchedTicks)
        assertEquals(runtime - watched, info.remainingTicks)
        assertEquals(false, info.isContainer)
    }

    @Test
    fun resolveDetailWatchProgress_forSeries_aggregatesLoadedEpisodes() {
        val runtime = 60 * 60 * 10_000_000L
        val detail = MediaDetail(
            item = MediaItem(id = "ser1", name = "Series", mediaType = MediaType.SERIES),
        )
        val state = DetailUiState(
            detail = detail,
            sortedEpisodes = listOf(
                episode("e1", isPlayed = true, runTimeTicks = runtime),
                episode("e2", isPlayed = false, runTimeTicks = runtime, playbackTicks = runtime / 2),
                episode("e3", isVirtual = true, runTimeTicks = runtime),
            ),
        )
        val info = resolveDetailWatchProgress(state, detail)
        assertNotNull(info)
        assertTrue(info.isContainer)
        assertEquals(1, info.watchedCount)
        assertEquals(2, info.totalCount)
        assertEquals(75, info.percentInt)
    }

    @Test
    fun resolveDetailWatchProgress_forPlaylistAndCollection_aggregatesEntries() {
        val runtime = 100 * 10_000_000L
        val playlistDetail = MediaDetail(item = MediaItem(id = "pl1", name = "List", mediaType = MediaType.PLAYLIST))
        val playlistState = DetailUiState(
            detail = playlistDetail,
            playlistState = PlaylistEntriesState(
                entries = listOf(
                    PlaylistEntry(item = episode("e1", isPlayed = true, runTimeTicks = runtime), playlistItemId = "p1"),
                    PlaylistEntry(item = episode("e2", isPlayed = false, runTimeTicks = runtime), playlistItemId = "p2"),
                ),
            ),
        )
        val plProgress = resolveDetailWatchProgress(playlistState, playlistDetail)
        assertNotNull(plProgress)
        assertEquals(50, plProgress.percentInt)
        assertEquals(1, plProgress.watchedCount)
        assertEquals(2, plProgress.totalCount)

        val collectionDetail = MediaDetail(item = MediaItem(id = "col1", name = "Box", mediaType = MediaType.COLLECTION))
        val colState = DetailUiState(
            detail = collectionDetail,
            collectionItems = listOf(
                episode("m1", isPlayed = true, runTimeTicks = runtime),
                episode("m2", isPlayed = true, runTimeTicks = runtime),
                episode("m3", isPlayed = false, runTimeTicks = runtime),
            ),
        )
        val colProgress = resolveDetailWatchProgress(colState, collectionDetail)
        assertNotNull(colProgress)
        assertEquals(66, colProgress.percentInt)
        assertEquals(2, colProgress.watchedCount)
        assertEquals(3, colProgress.totalCount)
    }

    @Test
    fun resolveDetailMediaMetrics_picksSelectedVersionAndBothBitrates() {
        val detail = MediaDetail(
            item = MediaItem(id = "m1", name = "Movie", mediaType = MediaType.MOVIE),
            mediaSources = listOf(
                MediaSource(
                    id = "s1",
                    name = "1080p",
                    size = 1_000_000L,
                    bitrate = 2_000_000L,
                    mediaStreams = listOf(MediaStream(0, StreamType.VIDEO, bitRate = 1_500_000L)),
                ),
                MediaSource(
                    id = "s2",
                    name = "4K",
                    size = 4_000_000_000L,
                    bitrate = 25_000_000L,
                    mediaStreams = listOf(MediaStream(0, StreamType.VIDEO, bitRate = 20_000_000L)),
                ),
            ),
        )
        val metrics = resolveDetailMediaMetrics(detail, selectedVersionId = "s2")
        assertNotNull(metrics)
        assertEquals(4_000_000_000L, metrics.fileSizeBytes)
        assertEquals(20_000_000L, metrics.videoBitrateBps)
        assertEquals(25_000_000L, metrics.totalBitrateBps)
    }

    @Test
    fun resolveDetailAudioLanguages_dedupesIgnoresUndAndMatchesTags() {
        val detail = MediaDetail(
            item = MediaItem(
                id = "m1",
                name = "Movie",
                mediaType = MediaType.MOVIE,
                tags = listOf("Japanese"),
            ),
            mediaSources = listOf(
                MediaSource(
                    id = "s1",
                    name = "Default",
                    mediaStreams = listOf(
                        MediaStream(0, StreamType.VIDEO, language = "eng"),
                        MediaStream(1, StreamType.AUDIO, language = "und"),
                        MediaStream(2, StreamType.AUDIO, language = "jpn"),
                        MediaStream(3, StreamType.AUDIO, language = "JPN"),
                        MediaStream(4, StreamType.AUDIO, language = "eng"),
                    ),
                ),
            ),
        )
        val chips = resolveDetailAudioLanguages(detail, selectedVersionId = null) { code ->
            when (code.lowercase()) {
                "jpn" -> "Japanese"
                "eng" -> "English"
                else -> null
            }
        }
        assertEquals(2, chips.size)
        assertEquals("Japanese", chips[0].displayName)
        assertEquals("Japanese", chips[0].filterTag)
        assertEquals("English", chips[1].displayName)
        assertEquals("English", chips[1].filterTag)
    }

    @Test
    fun resolveSeriesAirDates_computesNextAndLastDatesScopedProperly() {
        val today = LocalDate(2026, 6, 15)
        val seriesItem = MediaItem(id = "ser1", name = "Series", mediaType = MediaType.SERIES)
        val s1Past = episode("e1", premiereDate = "2026-06-01T00:00:00Z", seasonId = "s1", seasonNumber = 1)
        val s1Today = episode("e2", premiereDate = "2026-06-15T00:00:00Z", seasonId = "s1", seasonNumber = 1)
        val s2Next = episode("e3", premiereDate = "2026-06-22T00:00:00Z", seasonId = "s2", seasonNumber = 2, isVirtual = true)
        val s2Later = episode("e4", premiereDate = "2026-06-29T00:00:00Z", seasonId = "s2", seasonNumber = 2, isVirtual = true)

        val seriesDates = resolveSeriesAirDates(
            item = seriesItem,
            upcomingEpisodes = listOf(s2Later, s2Next),
            episodes = mapOf("s1" to listOf(s1Past, s1Today)),
            sortedEpisodes = listOf(s1Past, s1Today),
            today = today,
        )
        assertNotNull(seriesDates)
        assertEquals("2026-06-15", seriesDates.nextAirDate)
        assertEquals("2026-06-15", seriesDates.lastAirDate)

        val season2 = MediaItem(id = "s2", name = "Season 2", mediaType = MediaType.SEASON, seasonNumber = 2)
        val s2Dates = resolveSeriesAirDates(
            item = season2,
            upcomingEpisodes = listOf(s1Today, s2Later, s2Next),
            episodes = mapOf("s1" to listOf(s1Past, s1Today), "s2" to emptyList()),
            sortedEpisodes = listOf(s1Past, s1Today),
            today = today,
        )
        assertNotNull(s2Dates)
        assertEquals("2026-06-22", s2Dates.nextAirDate)
        assertNull(s2Dates.lastAirDate)
    }
}

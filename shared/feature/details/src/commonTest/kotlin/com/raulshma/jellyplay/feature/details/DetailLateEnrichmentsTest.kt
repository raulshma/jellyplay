package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.DetailOrigin
import com.raulshma.jellyplay.core.model.JellyPlayPluginRating
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.seerr.SeerrRelatedVideo
import com.raulshma.jellyplay.core.model.seerr.TmdbReview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Pins the one-value late-enrichment contract:
 *  - Raw remote videos and the merged trailer list move atomically through
 *    the two helpers, so local-first and remote-first arrivals preserve the
 *    other source under the `preferLocalTrailers` order.
 *  - Changing late leaves never changes the root projection (`late` pinned
 *    to defaults), while a real core change reaches it.
 */
class DetailLateEnrichmentsTest {

    private fun movie(id: String) = MediaItem(id = id, name = id, mediaType = MediaType.MOVIE)

    private fun remote(key: String) = SeerrRelatedVideo(
        key = key,
        name = key,
        site = "YouTube",
        type = "Trailer",
    )

    private fun DetailLateEnrichments.trailerKeys(): List<String> =
        trailers.map { entry ->
            when (entry) {
                is DetailUiState.TrailerEntry.Local -> "local:${entry.mediaItem.id}"
                is DetailUiState.TrailerEntry.Remote -> "remote:${entry.video.key}"
            }
        }

    /** The screen root projection: core fields only, late pinned to defaults. */
    private fun DetailUiState.rootProjection(): DetailUiState =
        copy(late = DetailLateEnrichments())

    @Test
    fun changingRawVideosAndMergedTrailers_keepsTheRootProjectionEqual() {
        val state = DetailUiState(
            detail = MediaDetail(item = movie("m1")),
            loadState = DetailUiLoadState.Loaded,
            origin = DetailOrigin.REMOTE,
        )
        val withRemote = state.copy(
            late = state.late.withRelatedVideos(
                remoteVideos = listOf(remote("r1")),
                preferLocalTrailers = false,
            ),
        )
        val withLocal = withRemote.copy(
            late = withRemote.late.withLocalTrailers(
                localTrailers = listOf(movie("l1")),
                preferLocalTrailers = false,
            ),
        )

        assertNotEquals(state.late.relatedVideos, withRemote.late.relatedVideos)
        assertNotEquals(state.late.trailers, withRemote.late.trailers)
        assertNotEquals(withRemote.late.trailers, withLocal.late.trailers)

        assertEquals(state.rootProjection(), withRemote.rootProjection())
        assertEquals(state.rootProjection(), withLocal.rootProjection())
        assertEquals("m1", withLocal.rootProjection().detail?.item?.id)
    }

    @Test
    fun otherLateLandings_keepTheRootProjectionEqual() {
        val state = DetailUiState(
            detail = MediaDetail(item = movie("m1")),
            loadState = DetailUiLoadState.Loaded,
        )
        val landed = state.copy(
            late = state.late.copy(
                tmdbReviews = listOf(TmdbReview(id = "r1", author = "a", content = "c")),
                relatedItems = listOf(movie("rel-1")),
                pluginRatings = listOf(JellyPlayPluginRating(source = "imdb", score = 8.0)),
            ),
        )

        assertNotEquals(state.late, landed.late)
        assertEquals(state.rootProjection(), landed.rootProjection())
    }

    @Test
    fun realCoreChanges_reachTheRootProjection() {
        val state = DetailUiState(
            detail = MediaDetail(item = movie("m1")),
            loadState = DetailUiLoadState.Loaded,
        )
        val lateLanded = state.copy(
            late = state.late.withRelatedVideos(
                remoteVideos = listOf(remote("r1")),
                preferLocalTrailers = false,
            ),
        )
        val reloading = lateLanded.copy(loadState = DetailUiLoadState.Refreshing)
        val otherDetail = lateLanded.copy(detail = MediaDetail(item = movie("m2")))

        assertNotEquals(lateLanded.rootProjection(), reloading.rootProjection())
        assertEquals(DetailUiLoadState.Refreshing, reloading.rootProjection().loadState)
        assertNotEquals(lateLanded.rootProjection(), otherDetail.rootProjection())
        assertEquals("m2", otherDetail.rootProjection().detail?.item?.id)
    }

    @Test
    fun localAndRemoteArrivals_inEitherOrder_preserveBothSourcesAndVisibleOrder() {
        val remotes = listOf(remote("r1"), remote("r2"))
        val locals = listOf(movie("l1"), movie("l2"))

        for (preferLocalTrailers in listOf(false, true)) {
            val expectedKeys = if (preferLocalTrailers) {
                listOf("local:l1", "local:l2", "remote:r1", "remote:r2")
            } else {
                listOf("remote:r1", "remote:r2", "local:l1", "local:l2")
            }
            val remoteFirst = DetailLateEnrichments()
                .withRelatedVideos(remotes, preferLocalTrailers)
                .withLocalTrailers(locals, preferLocalTrailers)
            val localFirst = DetailLateEnrichments()
                .withLocalTrailers(locals, preferLocalTrailers)
                .withRelatedVideos(remotes, preferLocalTrailers)

            for (late in listOf(remoteFirst, localFirst)) {
                assertEquals(remotes, late.relatedVideos)
                assertEquals(locals, late.trailers.localTrailerItems())
                assertEquals(expectedKeys, late.trailerKeys())
            }
            assertEquals(
                remoteFirst,
                localFirst,
                "arrival order must not change the merged late value",
            )
        }
    }

    @Test
    fun clearingRemoteVideos_keepsLocalTrailers_andPreferenceStillReorders() {
        val local = movie("l1")
        val state = DetailLateEnrichments()
            .withLocalTrailers(listOf(local), preferLocalTrailers = false)
            .withRelatedVideos(listOf(remote("r1")), preferLocalTrailers = false)

        val cleared = state.withRelatedVideos(emptyList(), preferLocalTrailers = false)
        assertTrue(cleared.relatedVideos.isEmpty())
        assertEquals(listOf(local), cleared.trailers.localTrailerItems())
        assertEquals(listOf("local:l1"), cleared.trailerKeys())

        val localFirst = state.withLocalTrailers(listOf(local), preferLocalTrailers = true)
        assertEquals(listOf("local:l1", "remote:r1"), localFirst.trailerKeys())
        assertEquals(listOf(remote("r1")), localFirst.relatedVideos)
    }
}

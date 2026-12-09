package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.data.repository.ArrAddOperations
import com.raulshma.jellyplay.core.data.repository.ArrItemReleaseOperations
import com.raulshma.jellyplay.core.data.repository.ArrReleaseCacheUnavailable
import com.raulshma.jellyplay.core.model.arr.ArrAddMovieRequest
import com.raulshma.jellyplay.core.model.arr.ArrMovieResolution
import com.raulshma.jellyplay.core.model.arr.ArrQualityProfileOption
import com.raulshma.jellyplay.core.model.arr.ArrRelease
import com.raulshma.jellyplay.core.model.arr.ArrReleaseTarget
import com.raulshma.jellyplay.core.model.arr.ArrRootFolderOption
import com.raulshma.jellyplay.core.model.arr.ArrServerOptions
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ReleaseSearchPhase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 2.3 holder coverage: the media-keyed release dispatch (movie,
 * episode with holder-resolved series tvdb, cache-miss phase), the grab
 * confirm ack, and the Add holder's pick defaults + confirm routing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ArrDetailHoldersTest {

    private val strings = DetailStrings { _, args -> "msg:${args.joinToString(":")}" }
    private val messages = MutableSharedFlow<DetailMessage>(extraBufferCapacity = 8)

    private fun release() = ArrRelease(guid = "g1", indexerId = 1, title = "Dune.1080p.WEBDL", approved = true)

    @Test
    fun `movie target searches and lands results`() = runTest {
        val ops = mockk<ArrItemReleaseOperations>(relaxed = true)
        coEvery { ops.searchReleasesForMovie(693134) } returns Result.success(listOf(release()))
        coEvery { ops.releaseHistoryStatusesForMovie(693134) } returns Result.success(emptyMap())
        val holder = ItemReleaseSearchHolder(this, ops, { null }, messages, strings)

        holder.open(
            ArrReleaseTarget(ArrServiceKind.RADARR, "Dune", tmdbId = 693134),
        )
        advanceUntilIdle()

        assertEquals(ReleaseSearchPhase.Results, holder.state.value.sheet.phase)
        assertEquals(listOf("g1"), holder.state.value.sheet.releases.map { it.guid })
    }

    @Test
    fun `episode target resolves the series tvdb through the holder seam`() = runTest {
        val ops = mockk<ArrItemReleaseOperations>(relaxed = true)
        coEvery { ops.searchReleasesForEpisode(42, 2, 5) } returns Result.success(listOf(release()))
        coEvery { ops.releaseHistoryStatusesForSeries(42) } returns Result.success(emptyMap())
        val holder = ItemReleaseSearchHolder(this, ops, { 42 }, messages, strings)

        holder.open(
            ArrReleaseTarget(
                ArrServiceKind.SONARR, "Episode Title",
                seriesId = "series-1", seasonNumber = 2, episodeNumber = 5,
            ),
        )
        advanceUntilIdle()

        assertEquals(42, holder.state.value.target?.tvdbId)
        assertEquals(ReleaseSearchPhase.Results, holder.state.value.sheet.phase)
        coVerify { ops.searchReleasesForEpisode(42, 2, 5) }
    }

    @Test
    fun `cache miss failure lands the recoverable phase`() = runTest {
        val ops = mockk<ArrItemReleaseOperations>(relaxed = true)
        coEvery { ops.searchReleasesForMovie(1) } returns Result.failure(ArrReleaseCacheUnavailable("Radarr"))
        val holder = ItemReleaseSearchHolder(this, ops, { null }, messages, strings)

        holder.open(ArrReleaseTarget(ArrServiceKind.RADARR, "Dune", tmdbId = 1))
        advanceUntilIdle()

        assertEquals(ReleaseSearchPhase.CacheMiss, holder.state.value.sheet.phase)
    }

    @Test
    fun `grab confirm acks, closes, and routes by kind`() = runTest {
        val ops = mockk<ArrItemReleaseOperations>(relaxed = true)
        coEvery { ops.searchReleasesForMovie(693134) } returns Result.success(listOf(release()))
        coEvery { ops.releaseHistoryStatusesForMovie(693134) } returns Result.success(emptyMap())
        coEvery { ops.grabReleaseForMovie(693134, any(), false) } returns Result.success(Unit)
        val holder = ItemReleaseSearchHolder(this, ops, { null }, messages, strings)
        holder.open(ArrReleaseTarget(ArrServiceKind.RADARR, "Dune", tmdbId = 693134))
        advanceUntilIdle()

        holder.requestGrab(release())
        holder.confirmGrab()
        advanceUntilIdle()

        coVerify { ops.grabReleaseForMovie(693134, any(), false) }
        assertNull(holder.state.value.target)
    }

    @Test
    fun `add holder defaults picks to the first server and confirms`() = runTest {
        val ops = mockk<ArrAddOperations>(relaxed = true)
        val request = slot<ArrAddMovieRequest>()
        coEvery { ops.serverOptions(ArrServiceKind.RADARR, null) } returns Result.success(
            listOf(
                ArrServerOptions(
                    serverId = "plugin:3",
                    serverName = "Radarr",
                    kind = ArrServiceKind.RADARR,
                    rootFolders = listOf(ArrRootFolderOption("/movies")),
                    qualityProfiles = listOf(ArrQualityProfileOption(4, "HD-1080p")),
                ),
            ),
        )
        val created = ArrMovieResolution("plugin:3", 9, "Dune", monitored = true, hasFile = false)
        coEvery { ops.addMovie(capture(request)) } returns Result.success(created)
        var addedTarget: ArrReleaseTarget? = null
        val holder = ArrAddHolder(this, ops, messages, strings) { addedTarget = it }
        val target = ArrReleaseTarget(ArrServiceKind.RADARR, "Dune", tmdbId = 693134)

        holder.open(target)
        advanceUntilIdle()

        val opened = holder.state.value
        assertEquals("plugin:3", opened.selectedServerId)
        assertEquals(4, opened.qualityProfileId)
        assertEquals("/movies", opened.rootFolderPath)
        assertTrue(opened.canConfirm)

        holder.confirm()
        advanceUntilIdle()

        assertEquals(693134, request.captured.tmdbId)
        assertEquals("plugin:3", request.captured.serverId)
        assertEquals(target, addedTarget)
        assertNull(holder.state.value.target)
    }

    @Test
    fun `add holder reads empty options as the no-servers error`() = runTest {
        val ops = mockk<ArrAddOperations>(relaxed = true)
        coEvery { ops.serverOptions(any(), any()) } returns Result.success(emptyList())
        val holder = ArrAddHolder(this, ops, messages, strings) {}

        holder.open(ArrReleaseTarget(ArrServiceKind.SONARR, "Show", tvdbId = 121361))
        advanceUntilIdle()

        assertEquals(false, holder.state.value.canConfirm)
        assertTrue(holder.state.value.error != null)
    }
}

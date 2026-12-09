package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.data.session.HomeSession
import com.raulshma.jellyplay.core.data.session.SessionCacheRegistry
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.datastore.SeerrSecureCredentialsStore
import com.raulshma.jellyplay.core.model.seerr.SeerrAuthMethod
import com.raulshma.jellyplay.core.model.seerr.SeerrCollectionDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrCredentials
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrIssuePage
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueType
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaRequest
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.model.seerr.SeerrQuota
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSettings
import com.raulshma.jellyplay.core.model.seerr.SeerrTvdbCandidate
import com.raulshma.jellyplay.core.network.api.AuthApiClient
import com.raulshma.jellyplay.core.network.api.TmdbApiClient
import com.raulshma.jellyplay.core.network.seerr.SeerrApiClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The issue and request-support family seams over the repository single: every
 * member rides the session guard and forwards to the client unchanged.
 */
class SeerrRepositoryImplSeamsTest {

    private val seerrApiClient: SeerrApiClient = mockk(relaxed = true)
    private val tmdbApiClient: TmdbApiClient = mockk(relaxed = true)
    private val seerrPreferencesStore: SeerrPreferencesStore = mockk(relaxed = true)
    private val secureCredentialsStore: SeerrSecureCredentialsStore = mockk(relaxed = true)

    private val url = "https://seerr.example.com"
    private val key = SeerrCredentials.ApiKey("test-api-key")
    private val validPrefs = SeerrPreferences(
        enabled = true,
        serverUrl = url,
        authMethod = SeerrAuthMethod.API_KEY,
    )

    // Real HomeSession over a permanently-null session flow + its registry —
    // the same fixture the sibling repository suites build (identity never
    // switches here, so the detail cache keys are stable).
    private val sessionApiClient: AuthApiClient = mockk {
        every { session } returns MutableStateFlow(null)
    }
    private val homeSession = HomeSession(
        sessionApiClient,
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )
    private val sessionCacheRegistry = SessionCacheRegistry(homeSession, CoroutineScope(SupervisorJob()))
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var repository: SeerrRepositoryImpl

    @BeforeTest
    fun setup() {
        every { seerrPreferencesStore.preferences } returns MutableStateFlow(validPrefs)
        every { seerrPreferencesStore.isConnected } returns MutableStateFlow(true)
        every { secureCredentialsStore.getApiKey() } returns "test-api-key"
        every { secureCredentialsStore.getSessionCookie() } returns ""
        repository = SeerrRepositoryImpl(
            seerrApiClient, tmdbApiClient, seerrPreferencesStore, secureCredentialsStore,
            homeSession, sessionCacheRegistry, repoScope,
        )
    }

    private fun rebuildWith(prefs: SeerrPreferences) {
        every { seerrPreferencesStore.preferences } returns MutableStateFlow(prefs)
        repository = SeerrRepositoryImpl(
            seerrApiClient, tmdbApiClient, seerrPreferencesStore, secureCredentialsStore,
            homeSession, sessionCacheRegistry, repoScope,
        )
    }

    // ── the issue family ──────────────────────────────────────────────────────

    @Test
    fun `the issue family forwards every member through the session`() = runTest {
        val issue = SeerrIssue(id = 3)
        coEvery { seerrApiClient.getIssues(any(), any(), any(), any(), any(), any()) } returns Result.success(SeerrIssuePage())
        coEvery { seerrApiClient.getIssue(any(), any(), any()) } returns Result.success(issue)
        coEvery { seerrApiClient.reportIssue(any(), any(), any(), any(), any(), any(), any()) } returns Result.success(issue)
        coEvery { seerrApiClient.commentOnIssue(any(), any(), any(), any()) } returns Result.success(Unit)
        coEvery { seerrApiClient.setIssueStatus(any(), any(), any(), any()) } returns Result.success(Unit)
        val tracker: SeerrIssueTracker = repository

        assertEquals(SeerrIssuePage(), tracker.getIssues(take = 20, skip = 0, filter = "open", sort = "added").getOrThrow())
        assertEquals(issue, tracker.getIssue(3).getOrThrow())
        assertEquals(
            issue,
            tracker.reportIssue(mediaId = 55, issueType = SeerrIssueType.AUDIO, problemSeason = 1, problemEpisode = 2, message = "no sound").getOrThrow(),
        )
        assertEquals(Unit, tracker.commentOnIssue(3, "thanks").getOrThrow())
        assertEquals(Unit, tracker.setIssueStatus(3, open = false).getOrThrow())

        coVerify { seerrApiClient.getIssues(url, key, 20, 0, "open", "added") }
        coVerify { seerrApiClient.getIssue(url, key, 3) }
        coVerify { seerrApiClient.reportIssue(url, key, 55, SeerrIssueType.AUDIO, 1, 2, "no sound") }
        coVerify { seerrApiClient.commentOnIssue(url, key, 3, "thanks") }
        coVerify { seerrApiClient.setIssueStatus(url, key, 3, false) }
    }

    @Test
    fun `the request-support family forwards every member through the session`() = runTest {
        val quota = SeerrQuota()
        val settings = SeerrRequestSettings(partialRequestsEnabled = true)
        val collection = SeerrCollectionDetails(id = 42)
        val candidates = listOf(SeerrTvdbCandidate(tvdbId = 81189, title = "Show"))
        coEvery { seerrApiClient.getUserQuota(any(), any(), any()) } returns Result.success(quota)
        coEvery { seerrApiClient.getRequestSettings(any(), any()) } returns Result.success(settings)
        coEvery { seerrApiClient.getUsers(any(), any(), any()) } returns Result.success(emptyList())
        coEvery { seerrApiClient.getCollection(any(), any(), any()) } returns Result.success(collection)
        coEvery { seerrApiClient.lookupSonarrByTmdb(any(), any(), any()) } returns Result.success(candidates)
        val support: SeerrRequestSupport = repository

        assertEquals(quota, support.getUserQuota(9).getOrThrow())
        assertEquals(settings, support.getRequestSettings().getOrThrow())
        assertEquals(emptyList(), support.getUsers(take = 1000).getOrThrow())
        assertEquals(collection, support.getCollection(42).getOrThrow())
        assertEquals(candidates, support.lookupSonarrByTmdb(1396).getOrThrow())

        coVerify { seerrApiClient.getUserQuota(url, key, 9) }
        coVerify { seerrApiClient.getRequestSettings(url, key) }
        coVerify { seerrApiClient.getUsers(url, key, 1000) }
        coVerify { seerrApiClient.getCollection(url, key, 42) }
        coVerify { seerrApiClient.lookupSonarrByTmdb(url, key, 1396) }
    }

    // ── the widened request members ───────────────────────────────────────────

    @Test
    fun `a request carries the tvdb id pinned for a manual match`() = runTest {
        val request = SeerrMediaRequest(id = 7)
        coEvery { seerrApiClient.requestMedia(any(), any(), "tv", 1396, tvdbId = 81189) } returns Result.success(request)

        val result = repository.requestMedia(tmdbId = 1396, mediaType = "tv", tvdbId = 81189)

        assertEquals(request, result.getOrThrow())
        coVerify { seerrApiClient.requestMedia(url, key, "tv", 1396, tvdbId = 81189) }
    }

    @Test
    fun `an edit carries the language profile and the requester`() = runTest {
        val item = SeerrRequestItem(id = 7)
        coEvery {
            seerrApiClient.editRequest(any(), any(), 7, "tv", 1396, any(), any(), any(), any(), any(), languageProfileId = 6, userId = 12)
        } returns Result.success(item)

        val result = repository.editRequest(
            id = 7, mediaType = "tv", mediaId = 1396, serverId = 3, profileId = 5, rootFolder = "/tv",
            tags = listOf(1), seasons = listOf(1, 2), languageProfileId = 6, userId = 12,
        )

        assertEquals(item, result.getOrThrow())
        coVerify {
            seerrApiClient.editRequest(url, key, 7, "tv", 1396, 3, 5, "/tv", listOf(1), listOf(1, 2), 6, 12)
        }
    }

    // ── the session guard ─────────────────────────────────────────────────────

    @Test
    fun `every seam member fails closed when seerr is not configured`() = runTest {
        rebuildWith(validPrefs.copy(serverUrl = ""))
        val tracker: SeerrIssueTracker = repository
        val support: SeerrRequestSupport = repository

        val results = listOf(
            tracker.getIssues(20, 0, "open", "added"),
            tracker.getIssue(3),
            tracker.reportIssue(55, SeerrIssueType.AUDIO, 1, 2, "no sound"),
            tracker.commentOnIssue(3, "thanks"),
            tracker.setIssueStatus(3, open = false),
            support.getUserQuota(9),
            support.getRequestSettings(),
            support.getUsers(1000),
            support.getCollection(42),
            support.lookupSonarrByTmdb(1396),
            repository.requestMedia(1396, "tv", tvdbId = 81189),
            repository.editRequest(7, "tv", 1396, languageProfileId = 6, userId = 12),
        )

        results.forEach { result ->
            assertTrue(result.isFailure)
            assertEquals("Seerr not configured", result.exceptionOrNull()?.message)
        }
        coVerify(exactly = 0) { seerrApiClient.getIssues(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.getIssue(any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.reportIssue(any(), any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.commentOnIssue(any(), any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.setIssueStatus(any(), any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.getUserQuota(any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.getRequestSettings(any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.getUsers(any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.getCollection(any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.lookupSonarrByTmdb(any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.requestMedia(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { seerrApiClient.editRequest(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }
}

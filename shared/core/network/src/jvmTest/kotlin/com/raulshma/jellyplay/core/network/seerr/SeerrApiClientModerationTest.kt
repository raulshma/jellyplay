package com.raulshma.jellyplay.core.network.seerr

import com.raulshma.jellyplay.core.model.seerr.SeerrCredentials
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueType
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSettings
import com.raulshma.jellyplay.core.model.seerr.SeerrTvdbCandidate
import com.raulshma.jellyplay.core.network.api.ApiException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the moderation members of the Seerr client against a MockWebServer:
 * the route each member hits, the exact bodies the issue routes send, and
 * the wire→model maps (issue status ints, the page envelope fold, TMDB's
 * snake_case collection, the quota's nullable sides).
 */
class SeerrApiClientModerationTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var apiClient: SeerrApiClientImpl
    private lateinit var baseUrl: String
    private val credentials = SeerrCredentials.ApiKey("apikey")

    @BeforeTest
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        apiClient = SeerrApiClientImpl(OkHttpClient())
        baseUrl = mockWebServer.url("/").toString()
    }

    @AfterTest
    fun teardown() {
        mockWebServer.shutdown()
    }

    private fun enqueue(body: String, code: Int = 200) {
        mockWebServer.enqueue(MockResponse().setBody(body).setResponseCode(code))
    }

    private fun takeRequest() = mockWebServer.takeRequest()

    // ── issues ───────────────────────────────────────────────────────────────

    @Test
    fun `getIssues hits the issue list route and folds the envelope`() = runBlocking {
        enqueue(
            """
            {
              "pageInfo": {"pages": 3, "results": 42, "page": 1, "pageSize": 20},
              "results": [
                {
                  "id": 7,
                  "issueType": 2,
                  "problemSeason": 0,
                  "problemEpisode": 0,
                  "status": 2,
                  "createdAt": "2026-01-02T03:04:05.000Z",
                  "updatedAt": "2026-01-03T03:04:05.000Z",
                  "media": {"id": 11, "tmdbId": 550, "tvdbId": null, "mediaType": "movie", "status": 5},
                  "createdBy": {"id": 3, "email": "a@b.c", "username": "alice", "permissions": 4194304},
                  "comments": [
                    {"id": 1, "message": "No dialogue", "createdAt": "2026-01-02T03:04:05.000Z", "user": {"id": 3, "email": "a@b.c", "username": "alice", "permissions": 0}},
                    {"id": 2, "message": "Fixed track", "createdAt": "2026-01-03T03:04:05.000Z", "user": {"id": 4, "email": "m@b.c", "username": "mod", "permissions": 1048576}}
                  ]
                }
              ]
            }
            """.trimIndent(),
        )

        val page = apiClient.getIssues(baseUrl, credentials, take = 50, skip = 10, filter = "all", sort = "modified").getOrThrow()

        val recorded = takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/api/v1/issue?take=50&skip=10&filter=all&sort=modified", recorded.path)
        assertEquals("apikey", recorded.getHeader("X-Api-Key"))

        assertEquals(42, page.totalResults)
        assertEquals(3, page.totalPages)
        val issue = page.items.single()
        assertEquals(7, issue.id)
        assertEquals(SeerrIssueType.AUDIO, issue.issueType)
        assertEquals(SeerrIssueStatus.RESOLVED, issue.status)
        assertEquals(SeerrMediaStatus.AVAILABLE, issue.media?.status)
        assertEquals("movie", issue.media?.mediaType)
        assertEquals(2, issue.comments.size)
        // No message of its own: the first comment is the description, the rest the tail.
        assertNull(issue.message)
        assertEquals("No dialogue", issue.displayMessage)
        assertEquals(listOf(2), issue.followUpComments.map { it.id })
    }

    @Test
    fun `unmapped issue ints fold to unknown`() = runBlocking {
        enqueue("""{"pageInfo": {"pages": 1, "results": 1}, "results": [{"id": 1, "issueType": 9, "status": 42}]}""")

        val issue = apiClient.getIssues(baseUrl, credentials).getOrThrow().items.single()

        assertEquals(SeerrIssueType.UNKNOWN, issue.issueType)
        assertEquals(SeerrIssueStatus.UNKNOWN, issue.status)
        assertNull(issue.displayMessage)
    }

    @Test
    fun `getIssue hits one issue route`() = runBlocking {
        enqueue("""{"id": 7, "issueType": 1, "status": 1, "message": "Stutters"}""")

        val issue = apiClient.getIssue(baseUrl, credentials, 7).getOrThrow()

        assertEquals("/api/v1/issue/7", takeRequest().path)
        assertEquals(SeerrIssueType.VIDEO, issue.issueType)
        assertEquals("Stutters", issue.message)
    }

    @Test
    fun `reportIssue posts every column including the zero and empty ones`() = runBlocking {
        enqueue("""{"id": 9, "issueType": 3, "status": 1, "problemSeason": 2, "problemEpisode": 3}""")

        val issue = apiClient.reportIssue(
            baseUrl,
            credentials,
            mediaId = 4242,
            issueType = SeerrIssueType.SUBTITLES,
            problemSeason = 2,
            problemEpisode = 3,
            message = "",
        ).getOrThrow()

        val recorded = takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/v1/issue", recorded.path)
        assertEquals(
            """{"mediaId":4242,"issueType":3,"problemSeason":2,"problemEpisode":3,"message":""}""",
            recorded.body.readUtf8(),
        )
        assertEquals(9, issue.id)
        assertEquals(SeerrIssueType.SUBTITLES, issue.issueType)
    }

    @Test
    fun `reportIssue defaults send zero season and episode`() = runBlocking {
        enqueue("""{"id": 10, "issueType": 4, "status": 1}""")

        apiClient.reportIssue(baseUrl, credentials, mediaId = 5, issueType = SeerrIssueType.OTHER).getOrThrow()

        assertEquals(
            """{"mediaId":5,"issueType":4,"problemSeason":0,"problemEpisode":0,"message":""}""",
            takeRequest().body.readUtf8(),
        )
    }

    @Test
    fun `commentOnIssue posts the message to the comment route`() = runBlocking {
        enqueue("""{"id": 3, "message": "Still broken"}""", code = 201)

        val result = apiClient.commentOnIssue(baseUrl, credentials, 7, "Still broken")

        assertTrue(result.isSuccess)
        val recorded = takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/v1/issue/7/comment", recorded.path)
        assertEquals("""{"message":"Still broken"}""", recorded.body.readUtf8())
    }

    @Test
    fun `setIssueStatus hits the open or the resolved route`() = runBlocking {
        enqueue("""{"id": 7, "status": 2}""")
        enqueue("""{"id": 7, "status": 1}""")

        apiClient.setIssueStatus(baseUrl, credentials, 7, open = false)
        apiClient.setIssueStatus(baseUrl, credentials, 7, open = true)

        val resolved = takeRequest()
        assertEquals("POST", resolved.method)
        assertEquals("/api/v1/issue/7/resolved", resolved.path)
        val reopened = takeRequest()
        assertEquals("POST", reopened.method)
        assertEquals("/api/v1/issue/7/open", reopened.path)
    }

    @Test
    fun `an issue route failure surfaces the upstream status and message`() = runBlocking {
        // The plugin's Seerr bridge passes the upstream status and body
        // through, so a permission failure arrives with its code intact.
        enqueue("""{"message": "You do not have permission to view issues."}""", code = 403)

        val result = apiClient.getIssues(baseUrl, credentials)

        val error = assertIs<ApiException>(result.exceptionOrNull())
        assertEquals(403, error.httpCode)
        assertEquals("HTTP 403: You do not have permission to view issues.", error.message)
    }

    // ── quota / settings / users ─────────────────────────────────────────────

    @Test
    fun `getUserQuota reads both sides of the user quota route`() = runBlocking {
        enqueue(
            """
            {
              "movie": {"limit": 5, "used": 4, "remaining": 1, "pinned": null, "applicablePastPeriodCount": 4, "days": 7, "restricted": false},
              "tv": {"limit": 0, "used": 2, "remaining": 0, "applicablePastPeriodCount": 2, "days": 0, "restricted": true}
            }
            """.trimIndent(),
        )

        val quota = apiClient.getUserQuota(baseUrl, credentials, userId = 12).getOrThrow()

        assertEquals("/api/v1/user/12/quota", takeRequest().path)
        assertEquals(5, quota.movie?.limit)
        assertEquals(1, quota.movie?.remaining)
        assertEquals(7, quota.movie?.days)
        assertEquals(false, quota.movie?.restricted)
        assertNull(quota.movie?.nextResetAt)
        assertEquals(0, quota.tv?.limit)
        assertEquals(true, quota.tv?.restricted)
    }

    @Test
    fun `getUserQuota keeps admin sides null`() = runBlocking {
        enqueue("""{"movie": null, "tv": null}""")

        val quota = apiClient.getUserQuota(baseUrl, credentials, userId = 1).getOrThrow()

        assertNull(quota.movie)
        assertNull(quota.tv)
    }

    @Test
    fun `getRequestSettings reads the two request flags out of the main settings`() = runBlocking {
        enqueue("""{"apiKey": "secret", "applicationTitle": "Seerr", "partialRequestsEnabled": true, "enableSpecialEpisodes": true, "cacheImages": false}""")

        val settings = apiClient.getRequestSettings(baseUrl, credentials).getOrThrow()

        assertEquals("/api/v1/settings/main", takeRequest().path)
        assertEquals(SeerrRequestSettings(partialRequestsEnabled = true, enableSpecialEpisodes = true), settings)
    }

    @Test
    fun `getUsers reads the user page rows`() = runBlocking {
        enqueue(
            """
            {"pageInfo": {"pages": 1, "results": 2}, "results": [
              {"id": 1, "email": "a@b.c", "username": "alice", "permissions": 2},
              {"id": 2, "email": "b@b.c", "username": "bob", "permissions": 0}
            ]}
            """.trimIndent(),
        )

        val users = apiClient.getUsers(baseUrl, credentials).getOrThrow()

        assertEquals("/api/v1/user?take=1000", takeRequest().path)
        assertEquals(listOf(1, 2), users.map { it.id })
        assertEquals("bob", users[1].username)
    }

    // ── collection / TVDB match ──────────────────────────────────────────────

    @Test
    fun `getCollection decodes TMDB snake_case and stamps parts as movies`() = runBlocking {
        enqueue(
            """
            {
              "id": 726871,
              "name": "The Dark Knight Collection",
              "overview": "Three films.",
              "poster_path": "/collection.jpg",
              "backdrop_path": "/collection_backdrop.jpg",
              "parts": [
                {"id": 272, "title": "Batman Begins", "overview": "A start.", "release_date": "2005-06-10", "poster_path": "/begins.jpg", "adult": false},
                {"id": 155, "title": "The Dark Knight", "overview": "A clown.", "release_date": "2008-07-16", "poster_path": "/knight.jpg", "adult": false}
              ]
            }
            """.trimIndent(),
        )

        val collection = apiClient.getCollection(baseUrl, credentials, 726871).getOrThrow()

        assertEquals("/api/v1/collection/726871", takeRequest().path)
        assertEquals("The Dark Knight Collection", collection.name)
        assertEquals("/collection.jpg", collection.posterPath)
        assertEquals(listOf(272, 155), collection.parts.map { it.id })
        assertEquals(listOf("movie", "movie"), collection.parts.map { it.mediaType })
        assertEquals("2005-06-10", collection.parts[0].releaseDate)
        assertEquals(2008, collection.parts[1].year)
        assertNull(collection.parts[0].mediaInfo)
    }

    @Test
    fun `getCollection also accepts Seerr camelCase spelling`() = runBlocking {
        enqueue("""{"id": 1, "name": "Camel", "posterPath": "/c.jpg", "parts": [{"id": 9, "title": "Nine", "releaseDate": "1999-09-09", "mediaInfo": {"id": 3, "tmdbId": 9, "status": 5}}]}""")

        val collection = apiClient.getCollection(baseUrl, credentials, 1).getOrThrow()

        assertEquals("/c.jpg", collection.posterPath)
        assertEquals("1999-09-09", collection.parts.single().releaseDate)
        assertEquals(SeerrMediaStatus.AVAILABLE, collection.parts.single().mediaInfo?.status)
    }

    @Test
    fun `lookupSonarrByTmdb hits the service lookup and drops unusable rows`() = runBlocking {
        enqueue("""[{"tvdbId": 81189, "title": "Breaking Bad", "year": 2008, "remotePoster": "https://img/bb.jpg"}, {"tvdbId": 0, "title": "Nothing"}]""")

        val candidates = apiClient.lookupSonarrByTmdb(baseUrl, credentials, 1396).getOrThrow()

        assertEquals("/api/v1/service/sonarr/lookup/1396", takeRequest().path)
        assertEquals(
            listOf(
                SeerrTvdbCandidate(tvdbId = 81189, title = "Breaking Bad", year = 2008, posterUrl = "https://img/bb.jpg"),
            ),
            candidates,
        )
    }

    @Test
    fun `lookupSonarrByTmdb fails when Seerr has no Sonarr`() = runBlocking {
        enqueue("""{"message": "Sonarr not configured"}""", code = 404)

        val result = apiClient.lookupSonarrByTmdb(baseUrl, credentials, 1396)

        assertEquals(404, assertIs<ApiException>(result.exceptionOrNull()).httpCode)
    }

    // ── edit request ─────────────────────────────────────────────────────────

    @Test
    fun `editRequest carries the language profile and requester and omits unset overrides`() = runBlocking {
        enqueue("""{"id": 5, "status": 1, "type": "tv", "media": {"id": 1, "tmdbId": 1396}}""")

        apiClient.editRequest(
            baseUrl, credentials, id = 5, mediaType = "tv", mediaId = 1,
            serverId = 1, profileId = 2, rootFolder = null, tags = emptyList(), seasons = listOf(1, 2),
            languageProfileId = 3, userId = 9,
        )

        val recorded = takeRequest()
        assertEquals("PUT", recorded.method)
        assertEquals("/api/v1/request/5", recorded.path)
        assertEquals(
            """{"mediaType":"tv","mediaId":1,"serverId":1,"profileId":2,"tags":[],"seasons":[1,2],"languageProfileId":3,"userId":9}""",
            recorded.body.readUtf8(),
        )
    }

    // ── categorized discover ─────────────────────────────────────────────────

    private val oneResult = """{"page": 1, "totalPages": 1, "totalResults": 1, "results": [{"id": 550, "title": "Fight Club"}]}"""

    @Test
    fun `discoverByCategory spells the movie route plural and the TV network route`() = runBlocking {
        enqueue(oneResult)
        enqueue(oneResult)

        apiClient.discoverByCategory(baseUrl, credentials, "movie", SeerrDiscoverCategory.STUDIO, 174, page = 2)
        apiClient.discoverByCategory(baseUrl, credentials, "tv", SeerrDiscoverCategory.NETWORK, 213)

        assertEquals("/api/v1/discover/movies/studio/174?page=2", takeRequest().path)
        assertEquals("/api/v1/discover/tv/network/213?page=1", takeRequest().path)
    }

    @Test
    fun `getUpcoming spells the upcoming route`() = runBlocking {
        enqueue(oneResult)

        apiClient.getUpcoming(baseUrl, credentials, "movie", page = 3)

        assertEquals("/api/v1/discover/movies/upcoming?page=3", takeRequest().path)
    }

    // ── person credits + filter options (Wave 2.2) ───────────────────────────

    @Test
    fun `person credits hit the combined credits route and map cast then crew`() = runBlocking {
        enqueue(
            """
            {
              "id": 287,
              "cast": [
                {"id": 550, "mediaType": "movie", "title": "Fight Club", "character": "Tyler", "genreIds": [18], "voteAverage": 8.4}
              ],
              "crew": [
                {"id": 551, "media_type": "tv", "name": "Some Show", "job": "Writer", "department": "Writing", "first_air_date": "2020-01-01"}
              ]
            }
            """,
        )

        val credits = apiClient.getPersonCombinedCredits(baseUrl, credentials, personId = 287).getOrThrow()

        assertEquals("/api/v1/person/287/combined_credits", takeRequest().path)
        assertEquals(2, credits.size)
        assertTrue(credits[0].isCast)
        assertEquals("Tyler", credits[0].character)
        assertEquals(listOf(18), credits[0].item.genreIds)
        assertFalse(credits[1].isCast)
        assertEquals("Writing", credits[1].department)
        assertEquals("tv", credits[1].item.mediaType)
        assertEquals("2020-01-01", credits[1].item.firstAirDate)
    }

    @Test
    fun `filter option reads hit their routes and pick the scoped lists`() = runBlocking {
        enqueue("""{"US":[{"certification":"PG","order":2},{"certification":"G","order":1}]}""")
        enqueue("""{"watchProviders":[{"iso_3166_1":"GB","flatrate":[{"id":8,"name":"Netflix","logoPath":"/n.png"}]}]}""")
        enqueue("""[{"iso_639_1":"en","english_name":"English"},{"iso_639_1":"ja","english_name":"Japanese"}]""")
        enqueue("""{"results":[{"id":818,"name":"space opera"}]}""")

        val certifications = apiClient.getCertifications(baseUrl, credentials, "movie", "US").getOrThrow()
        assertEquals("/api/v1/certifications/movie", takeRequest().path)
        assertEquals(listOf("PG", "G"), certifications.map { it.certification })

        val providers = apiClient.getWatchProviderOptions(baseUrl, credentials, "tv", "GB").getOrThrow()
        assertEquals("/api/v1/watchproviders/tv?watchRegion=GB", takeRequest().path)
        assertEquals(listOf(8), providers.map { it.id })

        val languages = apiClient.getDiscoverLanguages(baseUrl, credentials).getOrThrow()
        assertEquals("/api/v1/languages", takeRequest().path)
        assertEquals(listOf("en", "ja"), languages.map { it.iso })
        assertEquals("Japanese", languages[1].name)

        val keywords = apiClient.searchKeywords(baseUrl, credentials, "space opera").getOrThrow()
        assertEquals("/api/v1/search/keyword?query=space+opera", takeRequest().path)
        assertEquals(listOf(818), keywords.map { it.id })
    }
}

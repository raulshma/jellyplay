package com.raulshma.jellyplay.core.network.seerr

import com.raulshma.jellyplay.core.model.seerr.SeerrCredentials
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverCategory
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrKeywordRef
import com.raulshma.jellyplay.core.model.seerr.SeerrTvdbCandidate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the Seerr client's wire string-shaping helpers against the
 * jvmShared `SeerrApiClientImpl` behavior they substitute for: the verbatim
 * `parseErrorMessage` texts, the login Set-Cookie join, the URLEncoder
 * stand-in, the credential→header selection (the OkHttp `withAuth` `when`),
 * the `/api/v1` URL join, and the hand-assembled request/discover paths.
 */
class SeerrWireSupportTest {

    // ── parseErrorMessage (SeerrApiClientImpl.parseErrorMessage) ───────────

    @Test
    fun `seerr error message extracts the quoted message field`() {
        assertEquals(
            "HTTP 401: Unauthorized",
            seerrHttpErrorMessage(401, """{"message":"Unauthorized"}"""),
        )
    }

    @Test
    fun `seerr error message passes non-string message values through raw`() {
        // message?.toString()?.trim('"') — a number keeps its digits, an
        // object keeps its compact JSON (quote-trim is a no-op there).
        assertEquals("HTTP 404: 404", seerrHttpErrorMessage(404, """{"message":404}"""))
        assertEquals(
            """HTTP 500: {"nested":true}""",
            seerrHttpErrorMessage(500, """{"message":{"nested":true}}"""),
        )
    }

    @Test
    fun `seerr error message echoes the body when the message field is blank`() {
        assertEquals(
            """HTTP 401: {"message":""}""",
            seerrHttpErrorMessage(401, """{"message":""}"""),
        )
    }

    @Test
    fun `seerr error message falls back to the first 200 chars for non-JSON bodies`() {
        val body = "oops <html> gateway " + "x".repeat(300)
        assertEquals("HTTP 502: ${body.take(200)}", seerrHttpErrorMessage(502, body))
    }

    @Test
    fun `seerr error message falls back for JSON arrays - not objects`() {
        // `.jsonObject` throws on arrays, same as the JVM catch branch.
        assertEquals("HTTP 404: [1,2]", seerrHttpErrorMessage(404, "[1,2]"))
    }

    @Test
    fun `seerr error message with an empty body degrades to the trailing colon`() {
        // the JVM parse funnel feeds body.orEmpty() on the error path; "" fails
        // JSON parsing, so the JVM text is "HTTP $code: " with nothing after.
        assertEquals("HTTP 403: ", seerrHttpErrorMessage(403, ""))
    }

    // ── Set-Cookie join (executeRequestWithCookie) ──────────────────────────

    @Test
    fun `cookie join strips attributes and joins name-value pairs`() {
        assertEquals(
            "connect.sid=abc123; oid=irrelevant",
            joinSetCookieHeader(
                listOf(
                    "connect.sid=abc123; Path=/; HttpOnly; SameSite=Strict",
                    "oid=irrelevant; Path=/",
                ),
            ),
        )
    }

    @Test
    fun `cookie join of no values is null`() {
        assertNull(joinSetCookieHeader(emptyList()))
    }

    @Test
    fun `cookie join of a single header keeps its value intact`() {
        assertEquals("connect.sid=s%3Axyz.token", joinSetCookieHeader(listOf("connect.sid=s%3Axyz.token; Path=/")))
    }

    // ── urlFormEncode (java.net.URLEncoder UTF-8 semantics) ─────────────────

    @Test
    fun `form encoding passes URLEncoder-safe characters through`() {
        // Alphanumerics plus `.`, `-`, `*`, `_` are safe in URLEncoder.
        assertEquals("2024-01-01", urlFormEncode("2024-01-01"))
        assertEquals("a.b_c*d-e", urlFormEncode("a.b_c*d-e"))
        assertEquals("Abc123", urlFormEncode("Abc123"))
    }

    @Test
    fun `form encoding writes plus for spaces and percent-encodes reserved characters`() {
        assertEquals("star+wars", urlFormEncode("star wars"))
        assertEquals("a%26b%3Dc", urlFormEncode("a&b=c"))
        assertEquals("%2B49", urlFormEncode("+49"))
    }

    @Test
    fun `form encoding percent-encodes non-ASCII as uppercase UTF-8 bytes`() {
        assertEquals("caf%C3%A9", urlFormEncode("café"))
        assertEquals("%E6%97%A5%E6%9C%AC", urlFormEncode("日本"))
    }

    @Test
    fun `form encoding is byte-whole for multi-byte characters`() {
        // Encoding the whole string up front means surrogate pairs become one
        // UTF-8 sequence, never two split surrogate halves.
        assertEquals("%F0%9F%8E%AC", urlFormEncode("\uD83C\uDFAC"))
    }

    // ── withAuth as data (credential → header selection) ────────────────────

    @Test
    fun `api key credentials select the X-Api-Key header`() {
        assertEquals(
            listOf("X-Api-Key" to "my-seerr-key"),
            seerrAuthHeaders(SeerrCredentials.ApiKey("my-seerr-key")),
        )
    }

    @Test
    fun `session cookie credentials select the Cookie header`() {
        assertEquals(
            listOf("Cookie" to "connect.sid=abc"),
            seerrAuthHeaders(SeerrCredentials.SessionCookie("connect.sid=abc")),
        )
    }

    // ── URL join (buildUrl) ─────────────────────────────────────────────────

    @Test
    fun `seerr url join trims the base trailing slash and prefixes the api root`() {
        assertEquals("http://seerr:5055/api/v1/status", seerrApiUrl("http://seerr:5055/", "/status"))
        assertEquals("http://seerr:5055/api/v1/status", seerrApiUrl("http://seerr:5055", "/status"))
        assertEquals(
            "http://host/seerr/api/v1/request/7",
            seerrApiUrl("http://host/seerr///", "/request/7"),
            "a reverse-proxy subpath keeps its inner slashes; only trailing ones are trimmed",
        )
    }

    // ── hand-assembled paths (getRequests + discover) ────────────────────────

    @Test
    fun `requests path carries the six always-present params in JVM order`() {
        assertEquals(
            "/request?take=10&skip=0&filter=pending&sort=added&sortDirection=desc",
            seerrRequestsPath(
                take = 10, skip = 0, filter = "pending", sort = "added",
                sortDirection = "desc", requestedBy = null, mediaType = null, search = null,
            ),
        )
    }

    @Test
    fun `requests path appends optional params in JVM order and encodes search`() {
        assertEquals(
            "/request?take=20&skip=40&filter=all&sort=added&sortDirection=asc&requestedBy=3&mediaType=movie&search=star+wars",
            seerrRequestsPath(
                take = 20, skip = 40, filter = "all", sort = "added", sortDirection = "asc",
                requestedBy = 3, mediaType = "movie", search = "star wars",
            ),
        )
    }

    @Test
    fun `requests path skips a blank search entirely`() {
        // `search?.takeIf { it.isNotBlank() }` — the JVM drops blank searches.
        assertEquals(
            "/request?take=10&skip=0&filter=pending&sort=added&sortDirection=desc",
            seerrRequestsPath(
                take = 10, skip = 0, filter = "pending", sort = "added",
                sortDirection = "desc", requestedBy = null, mediaType = null, search = "   ",
            ),
        )
    }

    @Test
    fun `discover paths always carry page and encode the date filter only when present`() {
        assertEquals("/discover/movies?page=1", seerrDiscoverMoviesPath(1, null))
        assertEquals(
            "/discover/movies?page=2&primaryReleaseDateGte=2024-01-01",
            seerrDiscoverMoviesPath(2, "2024-01-01"),
        )
        assertEquals("/discover/tv?page=1", seerrDiscoverTvPath(1, null))
        assertEquals(
            "/discover/tv?page=3&firstAirDateGte=2023-06-01",
            seerrDiscoverTvPath(3, "2023-06-01"),
        )
    }

    @Test
    fun `discover movies path carries custom row params`() {
        val path = seerrDiscoverMoviesPath(
            page = 2,
            primaryReleaseDateGte = null,
            params = SeerrDiscoverParams(
                genreIds = listOf(28, 12),
                minVoteAverage = 7f,
                sortBy = "popularity.desc",
            ),
        )
        assertEquals("/discover/movies?page=2&genre=28%2C12&voteAverageGte=7.0&sortBy=popularity.desc", path)
    }

    @Test
    fun `discover year window folds into the date bounds`() {
        val path = seerrDiscoverMoviesPath(
            page = 1,
            primaryReleaseDateGte = null,
            params = SeerrDiscoverParams(yearFrom = 1990, yearTo = 1999),
        )
        assertEquals("/discover/movies?page=1&primaryReleaseDateGte=1990-01-01&primaryReleaseDateLte=1999-12-31", path)
    }

    @Test
    fun `discover path carries the hub dimensions in fixed order`() {
        val path = seerrDiscoverTvPath(
            page = 1,
            firstAirDateGte = null,
            params = SeerrDiscoverParams(
                maxVoteAverage = 8.5f,
                minVoteCount = 100,
                maxVoteCount = 5000,
                minRuntimeMinutes = 30,
                maxRuntimeMinutes = 120,
                originalLanguages = listOf("fr", "ja"),
                certifications = listOf("TV-PG", "TV-14"),
                certificationCountry = "US",
                watchProviderIds = listOf(8, 337),
                watchRegion = "GB",
                keywordRefs = listOf(SeerrKeywordRef(818, "space"), SeerrKeywordRef(1, "cult")),
                withoutKeywordRefs = listOf(SeerrKeywordRef(9715, "noir")),
                // Client-side only — never on the wire.
                withoutGenreIds = listOf(27),
                withoutOriginalLanguages = listOf("en"),
                crewRoles = listOf("cast"),
            ),
        )
        assertEquals(
            "/discover/tv?page=1&voteAverageLte=8.5&voteCountGte=100&voteCountLte=5000" +
                "&withRuntimeGte=30&withRuntimeLte=120&language=fr%7Cja" +
                "&certification=TV-PG%7CTV-14&certificationCountry=US" +
                "&watchProviders=8%7C337&watchRegion=GB&keywords=818%2C1&excludeKeywords=9715",
            path,
        )
    }

    @Test
    fun `certifications and providers omit their scope when unscoped`() {
        val path = seerrDiscoverMoviesPath(
            page = 1,
            primaryReleaseDateGte = null,
            params = SeerrDiscoverParams(
                certifications = listOf("PG"),
                watchProviderIds = listOf(8),
            ),
        )
        assertEquals("/discover/movies?page=1&certification=PG&watchProviders=8", path)
    }

    @Test
    fun `hub option paths spell kind region and query`() {
        assertEquals("/person/287/combined_credits", seerrPersonCreditsPath(287))
        assertEquals("/certifications/movie", seerrCertificationsPath("movie"))
        assertEquals("/certifications/tv", seerrCertificationsPath("tv"))
        assertEquals("/certifications/tv", seerrCertificationsPath(""))
        assertEquals(
            "/watchproviders/movies?watchRegion=GB",
            seerrWatchProvidersPath("movie", "GB"),
        )
        assertEquals(
            "/watchproviders/tv?watchRegion=US",
            seerrWatchProvidersPath("tv", "US"),
        )
        assertEquals("/languages", seerrLanguagesPath())
        assertEquals("/search/keyword?query=space+opera", seerrKeywordSearchPath("space opera"))
    }

    @Test
    fun `certifications decode picks the country list`() {
        val payload = arrSeerrWireJson.parseToJsonElement(
            """{"US":[{"certification":"PG","meaning":"Parental guidance","order":2},{"certification":"G","order":1}],"GB":[{"certification":"15","order":4}]}""",
        )
        assertEquals(
            listOf("PG", "G"),
            seerrCertificationsFromPayload(payload, "US").map { it.certification },
        )
        assertEquals(emptyList(), seerrCertificationsFromPayload(payload, "DE"))
        assertEquals(emptyList(), seerrCertificationsFromPayload(arrSeerrWireJson.parseToJsonElement("[]"), "US"))
    }

    @Test
    fun `watch provider decode picks the region flatrate list`() {
        val payload = arrSeerrWireJson.parseToJsonElement(
            """{"watchProviders":[{"iso_3166_1":"AU","flatrate":[{"id":1,"name":"Other"}]},{"iso_3166_1":"GB","flatrate":[{"id":8,"name":"Netflix","logoPath":"/n.png"},{"id":0,"name":"Dropped"}]}]}""",
        )
        val options = seerrWatchProvidersFromPayload(payload, "GB")
        assertEquals(listOf(8), options.map { it.id })
        assertEquals("/n.png", options.single().logoPath)
        assertEquals(emptyList(), seerrWatchProvidersFromPayload(payload, "DE"))
    }

    @Test
    fun `explicit date gte wins over the earlier year bound`() {
        val path = seerrDiscoverTvPath(
            page = 1,
            firstAirDateGte = "2026-01-01",
            params = SeerrDiscoverParams(yearFrom = 2000),
        )
        // 2026-01-01 is later than 2000-01-01, so the explicit bound stands.
        assertEquals("/discover/tv?page=1&firstAirDateGte=2026-01-01", path)
    }

    // ── issues list path (getIssues) ─────────────────────────────────────────

    @Test
    fun `issues path embeds the paging and filter unencoded`() {
        assertEquals("/issue?take=50&skip=20&filter=open&sort=added", seerrIssuesPath(take = 50, skip = 20, filter = "open", sort = "added"))
        assertEquals("/issue?take=10&skip=0&filter=resolved&sort=modified", seerrIssuesPath(take = 10, skip = 0, filter = "resolved", sort = "modified"))
    }

    // ── categorized discover paths (discoverByCategory / getUpcoming) ────────

    @Test
    fun `discover route type is the plural for movies and tv otherwise`() {
        assertEquals("movies", seerrDiscoverRouteType("movie"))
        assertEquals("tv", seerrDiscoverRouteType("tv"))
        // The kind parse is case-insensitive; anything else rides the tv route.
        assertEquals("movies", seerrDiscoverRouteType("Movie"))
        assertEquals("tv", seerrDiscoverRouteType(""))
    }

    @Test
    fun `categorized discover path spells the route and page`() {
        assertEquals("/discover/movies/genre/28?page=1", seerrDiscoverCategoryPath("movies", SeerrDiscoverCategory.GENRE, 28, 1))
        assertEquals("/discover/tv/network/213?page=3", seerrDiscoverCategoryPath("tv", SeerrDiscoverCategory.NETWORK, 213, 3))
        assertEquals("/discover/tv/upcoming?page=2", seerrDiscoverUpcomingPath("tv", 2))
    }

    // ── Sonarr lookup decode (lookupSonarrByTmdb) ────────────────────────────

    private fun lookup(json: String): List<SeerrTvdbCandidate> =
        seerrTvdbCandidatesFromLookup(arrSeerrWireJson.parseToJsonElement(json))

    @Test
    fun `sonarr lookup reads the bare array`() {
        val candidates = lookup(
            """
            [
              {"tvdbId": 81189, "title": "Breaking Bad", "year": 2008, "overview": "A chemistry teacher...", "remotePoster": "https://img/p.jpg"},
              {"tvdbId": 0, "title": "No match", "year": 0}
            ]
            """.trimIndent(),
        )
        // The zero-tvdb row carries nothing to match and is dropped.
        assertEquals(1, candidates.size)
        assertEquals(SeerrTvdbCandidate(tvdbId = 81189, title = "Breaking Bad", year = 2008, overview = "A chemistry teacher...", posterUrl = "https://img/p.jpg"), candidates[0])
    }

    @Test
    fun `sonarr lookup reads the legacy series wrapper`() {
        val candidates = lookup("""{"series": [{"tvdbId": 42, "title": "Wrapped", "year": 0}]}""")
        assertEquals(listOf(SeerrTvdbCandidate(tvdbId = 42, title = "Wrapped")), candidates)
    }

    @Test
    fun `sonarr lookup degrades non-list payloads to empty`() {
        assertEquals(emptyList(), lookup("""{"message": "not found"}"""))
        assertEquals(emptyList(), lookup("404"))
        assertEquals(emptyList(), lookup("""[{"title": "no ids"}, {"tvdbId": -3, "title": "negative"}]"""))
    }
}

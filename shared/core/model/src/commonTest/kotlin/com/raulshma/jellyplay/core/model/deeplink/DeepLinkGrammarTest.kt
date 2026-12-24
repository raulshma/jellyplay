package com.raulshma.jellyplay.core.model.deeplink

import com.raulshma.jellyplay.core.model.deeplink.DeepLinkTarget.Library
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkTarget.Search
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkTarget.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the deep-link grammar: every builder must emit the exact literal the
 * emitters/reader carried before the grammar existed, parsing must reject
 * malformed inputs with null (never a partial target), and every builder must
 * round-trip through [parseLink] to the target it was built for.
 */
class DeepLinkGrammarTest {

    @Test
    fun compactMediaAndPlaybackLinksMatchSdkItemIds() {
        val compact = "D27F3684C285863AC935D847F16548D1"
        val id = "d27f3684-c285-863a-c935-d847f16548d1"
        for (base in listOf("jellyplay://", "https://raulshma.github.io/jellyplay/")) {
            assertEquals(DeepLinkTarget.MediaDetail(id), parseLink("${base}media/$compact"))
            assertEquals(DeepLinkTarget.VideoPlayer(id, 55L), parseLink("${base}play/$compact?ticks=55"))
            assertEquals(DeepLinkTarget.MediaDetail("MixedCase"), parseLink("${base}media/MixedCase"))
        }
    }

    // --- builder literals (relocation, not format change) ---

    @Test
    fun buildersEmitExactLiterals() {
        assertEquals("jellyplay://media/abc123", DeepLinkGrammar.mediaLink("abc123"))
        assertEquals(
            "https://raulshma.github.io/jellyplay/media/abc123",
            DeepLinkGrammar.webMediaLink("abc123"),
        )
        assertEquals("jellyplay://play/abc123", DeepLinkGrammar.playLink("abc123"))
        assertEquals("jellyplay://play/abc123?ticks=50000000", DeepLinkGrammar.playLink("abc123", 50_000_000L))
        assertEquals("jellyplay://audio/track-1", DeepLinkGrammar.audioLink("track-1"))
        assertEquals("jellyplay://person/person-1", DeepLinkGrammar.personLink("person-1"))
        assertEquals("jellyplay://collection/col-1", DeepLinkGrammar.collectionLink("col-1"))
        assertEquals(
            "jellyplay://newsletter/WEEKLY",
            DeepLinkGrammar.newsletterSectionLink("WEEKLY"),
        )
        assertEquals(
            "jellyplay://newsletter/CONTINUE_WATCHING",
            DeepLinkGrammar.continueWatchingLink(),
        )
        assertEquals("jellyplay://seerr/42/tv", DeepLinkGrammar.seerrLink(42, "tv"))
        assertEquals(
            "https://raulshma.github.io/jellyplay/seerr/42/tv",
            DeepLinkGrammar.webSeerrLink(42, "tv"),
        )
        assertEquals("jellyplay://seerr/discover/tv", DeepLinkGrammar.seerrDiscoverLink("tv"))
        assertEquals("jellyplay://search", DeepLinkGrammar.searchLink())
        assertEquals("jellyplay://search?q=dune%20part%202", DeepLinkGrammar.searchLink("dune part 2"))
        assertEquals("https://raulshma.github.io/jellyplay/search", DeepLinkGrammar.webSearchLink())
        assertEquals(
            "https://raulshma.github.io/jellyplay/search?q=dune%20part%202",
            DeepLinkGrammar.webSearchLink("dune part 2"),
        )
        assertEquals("jellyplay://settings", DeepLinkGrammar.settingsLink())
        assertEquals("jellyplay://downloads", DeepLinkGrammar.downloadsLink())
        assertEquals("jellyplay://library", DeepLinkGrammar.libraryLink())
        assertEquals("jellyplay://requests", DeepLinkGrammar.requestsLink())
        assertEquals("jellyplay://upcoming", DeepLinkGrammar.upcomingLink())
        assertEquals("jellyplay://favorites", DeepLinkGrammar.favoritesLink())
        assertEquals("jellyplay://livetv", DeepLinkGrammar.liveTvLink())
        assertEquals("jellyplay://channel/ch-9", DeepLinkGrammar.channelLink("ch-9"))
        assertEquals(
            "jellyplay://syncplay/abc-def-123",
            DeepLinkGrammar.syncPlayJoinLink("abc-def-123"),
        )
    }

    // --- custom-scheme parsing ---

    @Test
    fun customMediaParsesItemId() {
        assertEquals(
            DeepLinkTarget.MediaDetail("abc123"),
            DeepLinkGrammar.parseCustom("media", listOf("abc123")),
        )
    }

    @Test
    fun customMediaWithoutItemIdIsRejected() {
        assertNull(DeepLinkGrammar.parseCustom("media", emptyList()))
        assertNull(DeepLinkGrammar.parseCustom("media", listOf("")))
    }

    @Test
    fun customPlayParsesTicksOrSeconds() {
        assertEquals(
            DeepLinkTarget.VideoPlayer("abc123", 0L),
            DeepLinkGrammar.parseCustom("play", listOf("abc123")),
        )
        assertEquals(
            DeepLinkTarget.VideoPlayer("abc123", 123_456L),
            DeepLinkGrammar.parseCustom("play", listOf("abc123"), mapOf("ticks" to "123456")),
        )
        assertEquals(
            DeepLinkTarget.VideoPlayer("abc123", 900_000_000L),
            DeepLinkGrammar.parseCustom("play", listOf("abc123"), mapOf("t" to "90")),
        )
        assertEquals(
            DeepLinkTarget.VideoPlayer("abc123", 0L),
            DeepLinkGrammar.parseCustom("play", listOf("abc123"), mapOf("t" to "-10")),
        )
        assertNull(DeepLinkGrammar.parseCustom("play", emptyList()))
    }

    @Test
    fun customAudioPersonCollectionChannelRequireIds() {
        assertEquals(DeepLinkTarget.AudioPlayer("a1"), DeepLinkGrammar.parseCustom("audio", listOf("a1")))
        assertNull(DeepLinkGrammar.parseCustom("audio", emptyList()))
        assertEquals(DeepLinkTarget.PersonDetail("p1"), DeepLinkGrammar.parseCustom("person", listOf("p1")))
        assertNull(DeepLinkGrammar.parseCustom("person", emptyList()))
        assertEquals(DeepLinkTarget.CollectionDetail("c1"), DeepLinkGrammar.parseCustom("collection", listOf("c1")))
        assertNull(DeepLinkGrammar.parseCustom("collection", emptyList()))
        assertEquals(DeepLinkTarget.ChannelDetail("ch1"), DeepLinkGrammar.parseCustom("channel", listOf("ch1")))
        assertNull(DeepLinkGrammar.parseCustom("channel", emptyList()))
    }

    @Test
    fun customNewsletterParsesSection() {
        assertEquals(
            DeepLinkTarget.NewsletterSection("CONTINUE_WATCHING"),
            DeepLinkGrammar.parseCustom("newsletter", listOf("CONTINUE_WATCHING")),
        )
    }

    @Test
    fun seerrUsesPathMediaType() {
        assertEquals(
            DeepLinkTarget.SeerrDetail(42, "tv"),
            DeepLinkGrammar.parseCustom("seerr", listOf("42", "tv")),
        )
    }

    @Test
    fun seerrDiscoverParsesPathOrQuery() {
        assertEquals(
            DeepLinkTarget.SeerrDiscover("movie"),
            DeepLinkGrammar.parseCustom("seerr", listOf("discover")),
        )
        assertEquals(
            DeepLinkTarget.SeerrDiscover("tv"),
            DeepLinkGrammar.parseCustom("seerr", listOf("discover", "tv")),
        )
        assertEquals(
            DeepLinkTarget.SeerrDiscover("tv"),
            DeepLinkGrammar.parseCustom("seerr", listOf("discover"), mapOf("type" to "tv")),
        )
    }

    @Test
    fun seerrFallsBackToQueryWhenPathSegmentMissing() {
        assertEquals(
            DeepLinkTarget.SeerrDetail(42, "movie"),
            DeepLinkGrammar.parseCustom("seerr", listOf("42"), mapOf("type" to "movie")),
        )
    }

    @Test
    fun seerrBlankPathSegmentFallsBackToQuery() {
        assertEquals(
            DeepLinkTarget.SeerrDetail(42, "movie"),
            DeepLinkGrammar.parseCustom("seerr", listOf("42", ""), mapOf("type" to "movie")),
        )
    }

    @Test
    fun seerrBlankQueryValueFallsBackToDefault() {
        assertEquals(
            DeepLinkTarget.SeerrDetail(42, "movie"),
            DeepLinkGrammar.parseCustom("seerr", listOf("42"), mapOf("type" to "")),
        )
    }

    @Test
    fun seerrDefaultsToMovieWithoutAnyType() {
        assertEquals(
            DeepLinkTarget.SeerrDetail(42, "movie"),
            DeepLinkGrammar.parseCustom("seerr", listOf("42")),
        )
    }

    @Test
    fun seerrNonNumericOrNonPositiveIdIsRejected() {
        assertNull(DeepLinkGrammar.parseCustom("seerr", listOf("notanumber", "tv")))
        assertNull(DeepLinkGrammar.parseCustom("seerr", listOf("0", "movie")))
        assertNull(DeepLinkGrammar.parseCustom("seerr", listOf("-5", "movie")))
    }

    @Test
    fun seerrMissingIdIsRejected() {
        assertNull(DeepLinkGrammar.parseCustom("seerr", emptyList()))
    }

    @Test
    fun searchParsesQueryParameterOrNull() {
        assertEquals(Search(null), DeepLinkGrammar.parseCustom("search", emptyList()))
        assertEquals(Search(null), DeepLinkGrammar.parseCustom("search", emptyList(), mapOf("q" to "   ")))
        assertEquals(Search("interstellar"), DeepLinkGrammar.parseCustom("search", emptyList(), mapOf("q" to "interstellar")))
        assertEquals(Search("dune"), DeepLinkGrammar.parseCustom("search", emptyList(), mapOf("query" to "dune")))
        assertEquals(Search("primary"), DeepLinkGrammar.parseCustom("search", emptyList(), mapOf("q" to "primary", "query" to "alt")))
    }

    @Test
    fun argumentLessHostsParseToObjects() {
        assertEquals(Search(null), DeepLinkGrammar.parseCustom("search", emptyList()))
        assertEquals(Settings, DeepLinkGrammar.parseCustom("settings", emptyList()))
        assertEquals(DeepLinkTarget.Downloads, DeepLinkGrammar.parseCustom("downloads", emptyList()))
        assertEquals(Library, DeepLinkGrammar.parseCustom("library", emptyList()))
        assertEquals(DeepLinkTarget.Requests, DeepLinkGrammar.parseCustom("requests", emptyList()))
        assertEquals(DeepLinkTarget.UpcomingCalendar, DeepLinkGrammar.parseCustom("upcoming", emptyList()))
        assertEquals(DeepLinkTarget.UpcomingCalendar, DeepLinkGrammar.parseCustom("calendar", emptyList()))
        assertEquals(DeepLinkTarget.Favorites, DeepLinkGrammar.parseCustom("favorites", emptyList()))
        assertEquals(DeepLinkTarget.LiveTv, DeepLinkGrammar.parseCustom("livetv", emptyList()))
    }

    @Test
    fun unknownOrNullHostIsRejected() {
        assertNull(DeepLinkGrammar.parseCustom("unknown", listOf("abc123")))
        assertNull(DeepLinkGrammar.parseCustom(null, listOf("abc123")))
    }

    // --- https-mirror parsing ---

    @Test
    fun webMediaParsesItemId() {
        assertEquals(
            DeepLinkTarget.MediaDetail("abc123"),
            DeepLinkGrammar.parseWeb(listOf("jellyplay", "media", "abc123")),
        )
    }

    @Test
    fun webSeerrParsesDetailAndDiscover() {
        assertEquals(
            DeepLinkTarget.SeerrDetail(42, "tv"),
            DeepLinkGrammar.parseWeb(listOf("jellyplay", "seerr", "42", "tv")),
        )
        assertEquals(
            DeepLinkTarget.SeerrDetail(42, "movie"),
            DeepLinkGrammar.parseWeb(listOf("jellyplay", "seerr", "42")),
        )
        assertEquals(
            DeepLinkTarget.SeerrDiscover("tv"),
            DeepLinkGrammar.parseWeb(listOf("jellyplay", "seerr", "discover", "tv")),
        )
        assertNull(DeepLinkGrammar.parseWeb(listOf("jellyplay", "seerr")))
    }

    @Test
    fun webSearchParsesQueryParameter() {
        assertEquals(
            Search("inception"),
            DeepLinkGrammar.parseWeb(listOf("jellyplay", "search"), mapOf("q" to "inception")),
        )
    }

    @Test
    fun webNewsletterParsesSection() {
        assertEquals(
            DeepLinkTarget.NewsletterSection("CONTINUE_WATCHING"),
            DeepLinkGrammar.parseWeb(listOf("jellyplay", "newsletter", "CONTINUE_WATCHING")),
        )
    }

    @Test
    fun webArgumentLessDestinationsIgnoreTrailingSegment() {
        assertEquals(Search(null), DeepLinkGrammar.parseWeb(listOf("jellyplay", "search")))
        assertEquals(Search(null), DeepLinkGrammar.parseWeb(listOf("jellyplay", "search", "x")))
        assertEquals(Settings, DeepLinkGrammar.parseWeb(listOf("jellyplay", "settings")))
        assertEquals(DeepLinkTarget.Downloads, DeepLinkGrammar.parseWeb(listOf("jellyplay", "downloads")))
        assertEquals(Library, DeepLinkGrammar.parseWeb(listOf("jellyplay", "library")))
        assertEquals(DeepLinkTarget.Requests, DeepLinkGrammar.parseWeb(listOf("jellyplay", "requests")))
        assertEquals(DeepLinkTarget.UpcomingCalendar, DeepLinkGrammar.parseWeb(listOf("jellyplay", "upcoming")))
        assertEquals(DeepLinkTarget.Favorites, DeepLinkGrammar.parseWeb(listOf("jellyplay", "favorites")))
        assertEquals(DeepLinkTarget.LiveTv, DeepLinkGrammar.parseWeb(listOf("jellyplay", "livetv")))
    }

    @Test
    fun webMediaWithoutIdSegmentYieldsEmptyId() {
        // Pinned from the router's historical behaviour: the absent trailing
        // segment becomes an empty item id, leaving rejection to the caller.
        assertEquals(
            DeepLinkTarget.MediaDetail(""),
            DeepLinkGrammar.parseWeb(listOf("jellyplay", "media")),
        )
    }

    @Test
    fun webLinksWithoutPrefixOrTypeAreRejected() {
        assertNull(DeepLinkGrammar.parseWeb(listOf("other", "media", "abc123")))
        assertNull(DeepLinkGrammar.parseWeb(listOf("jellyplay")))
        assertNull(DeepLinkGrammar.parseWeb(emptyList()))
    }

    @Test
    fun webUnknownDestinationTypeIsRejected() {
        assertNull(DeepLinkGrammar.parseWeb(listOf("jellyplay", "unknown", "xyz")))
    }

    // --- build → parse round-trips ---

    @Test
    fun everyBuilderRoundTripsToItsTarget() {
        assertEquals(DeepLinkTarget.MediaDetail("xyz"), parseLink(DeepLinkGrammar.mediaLink("xyz")))
        assertEquals(DeepLinkTarget.MediaDetail("xyz"), parseLink(DeepLinkGrammar.webMediaLink("xyz")))
        assertEquals(DeepLinkTarget.VideoPlayer("xyz", 0L), parseLink(DeepLinkGrammar.playLink("xyz")))
        assertEquals(DeepLinkTarget.VideoPlayer("xyz", 55L), parseLink(DeepLinkGrammar.playLink("xyz", 55L)))
        assertEquals(DeepLinkTarget.AudioPlayer("a1"), parseLink(DeepLinkGrammar.audioLink("a1")))
        assertEquals(DeepLinkTarget.PersonDetail("p1"), parseLink(DeepLinkGrammar.personLink("p1")))
        assertEquals(DeepLinkTarget.CollectionDetail("c1"), parseLink(DeepLinkGrammar.collectionLink("c1")))
        assertEquals(
            DeepLinkTarget.NewsletterSection("CONTINUE_WATCHING"),
            parseLink(DeepLinkGrammar.continueWatchingLink()),
        )
        assertEquals(
            DeepLinkTarget.SeerrDetail(7, "tv"),
            parseLink(DeepLinkGrammar.seerrLink(7, "tv")),
        )
        assertEquals(
            DeepLinkTarget.SeerrDetail(7, "tv"),
            parseLink(DeepLinkGrammar.webSeerrLink(7, "tv")),
        )
        assertEquals(
            DeepLinkTarget.SeerrDiscover("tv"),
            parseLink(DeepLinkGrammar.seerrDiscoverLink("tv")),
        )
        assertEquals(Search(null), parseLink(DeepLinkGrammar.searchLink()))
        assertEquals(Search("dune part 2"), parseLink(DeepLinkGrammar.searchLink("dune part 2")))
        assertEquals(Search(null), parseLink(DeepLinkGrammar.webSearchLink()))
        assertEquals(Search("dune part 2"), parseLink(DeepLinkGrammar.webSearchLink("dune part 2")))
        assertEquals(Settings, parseLink(DeepLinkGrammar.settingsLink()))
        assertEquals(DeepLinkTarget.Downloads, parseLink(DeepLinkGrammar.downloadsLink()))
        assertEquals(Library, parseLink(DeepLinkGrammar.libraryLink()))
        assertEquals(DeepLinkTarget.Requests, parseLink(DeepLinkGrammar.requestsLink()))
        assertEquals(DeepLinkTarget.UpcomingCalendar, parseLink(DeepLinkGrammar.upcomingLink()))
        assertEquals(DeepLinkTarget.Favorites, parseLink(DeepLinkGrammar.favoritesLink()))
        assertEquals(DeepLinkTarget.LiveTv, parseLink(DeepLinkGrammar.liveTvLink()))
        assertEquals(DeepLinkTarget.ChannelDetail("ch-9"), parseLink(DeepLinkGrammar.channelLink("ch-9")))
    }

    @Test
    fun syncPlayJoinSecretRoundTripsToTheGroupId() {
        // The Discord Rich Presence Join secret payload (feature 4.2): the
        // emitted string is the secret; the join handler decodes it back to
        // the group id it was built from.
        assertEquals(
            DeepLinkTarget.SyncPlayJoin("abc-def-123"),
            parseLink(DeepLinkGrammar.syncPlayJoinLink("abc-def-123")),
        )
    }

    @Test
    fun syncPlayJoinWithoutGroupIdIsRejected() {
        assertNull(DeepLinkGrammar.parseCustom("syncplay", emptyList()))
        assertNull(DeepLinkGrammar.parseCustom("syncplay", listOf("")))
    }

    @Test
    fun foreignSchemeDoesNotRoundTrip() {
        assertNull(parseLink("otherapp://media/abc123"))
    }

    @Test
    fun encodedPathSegmentsSplitBeforeDecodingOnce() {
        for (target in listOf(
            { path: String -> DeepLinkGrammar.parseEncodedCustom("media", path, null) },
            { path: String -> DeepLinkGrammar.parseEncodedWeb("/jellyplay/media$path", null) },
        )) {
            assertEquals(DeepLinkTarget.MediaDetail("a/b"), target("/a%2Fb"))
            assertEquals(DeepLinkTarget.MediaDetail("a%2Fb"), target("/a%252Fb"))
            assertEquals(DeepLinkTarget.MediaDetail("C++"), target("/C++"))
            assertEquals(DeepLinkTarget.MediaDetail("a b"), target("/a%20b"))
            assertEquals(DeepLinkTarget.MediaDetail("MixedCase"), target("/MixedCase"))
        }
    }

    @Test
    fun encodedQueryUsesFirstDecodedNameOnceAndKeepsLiteralPlus() {
        assertEquals(Search("one"), DeepLinkGrammar.parseEncodedCustom("search", null, "q=one&q=two"))
        assertEquals(Search("one"), DeepLinkGrammar.parseEncodedCustom("search", null, "%71=one&q=two"))
        assertEquals(Search("dune part 2"), DeepLinkGrammar.parseEncodedCustom("search", null, "q=dune%20part%202"))
        assertEquals(Search("C++"), DeepLinkGrammar.parseEncodedCustom("search", null, "q=C++"))
        assertEquals(Search("a/b"), DeepLinkGrammar.parseEncodedCustom("search", null, "q=a%2Fb"))
        assertEquals(Search("a%2Fb"), DeepLinkGrammar.parseEncodedCustom("search", null, "q=a%252Fb"))
        assertEquals(Search(null), DeepLinkGrammar.parseEncodedCustom("search", null, "q=&q=two"))
        assertEquals(
            DeepLinkTarget.SeerrDiscover("tv"),
            DeepLinkGrammar.parseEncodedCustom("seerr", "/discover", "type=tv"),
        )
        assertEquals(Search("one"), DeepLinkGrammar.parseEncodedWeb("/jellyplay/search", "q=one&q=two"))
        assertEquals(Search("C++"), DeepLinkGrammar.parseEncodedWeb("/jellyplay/search", "q=C++"))
    }

    @Test
    fun malformedOrInvalidUtf8EscapesRejectWithoutThrowing() {
        for (link in listOf(
            { DeepLinkGrammar.parseEncodedCustom("media", "/a%ZZ", null) },
            { DeepLinkGrammar.parseEncodedCustom("media", "/a%2", null) },
            { DeepLinkGrammar.parseEncodedCustom("media", "/a%", null) },
            { DeepLinkGrammar.parseEncodedCustom("media", "/a%FF", null) },
            { DeepLinkGrammar.parseEncodedCustom("search", null, "q=%ZZ") },
            { DeepLinkGrammar.parseEncodedCustom("search", null, "q=ok&q=%ZZ") },
            { DeepLinkGrammar.parseEncodedCustom("search", null, "q=%C3") },
            { DeepLinkGrammar.parseEncodedWeb("/jellyplay/media/a%ZZ", null) },
            { DeepLinkGrammar.parseEncodedWeb("/jellyplay/search", "q=%ZZ") },
        )) {
            assertNull(link())
        }
    }

    @Test
    fun buildersRoundTripThroughProductionDecoding() {
        val query = "C++ / Dune: Part 2"
        assertEquals(Search(query), parseLink(DeepLinkGrammar.searchLink(query)))
        assertEquals(Search(query), parseLink(DeepLinkGrammar.webSearchLink(query)))
        assertEquals(
            DeepLinkTarget.MediaDetail("d27f3684-c285-863a-c935-d847f16548d1"),
            parseLink(DeepLinkGrammar.mediaLink("D27F3684-C285-863A-C935-D847F16548D1")),
        )
    }

    // --- test-local raw splitter: no decoding, production grammar owns that ---

    private data class RawParts(
        val scheme: String,
        val host: String,
        val encodedPath: String?,
        val encodedQuery: String?,
    )

    private fun splitRaw(link: String): RawParts {
        val schemeEnd = link.indexOf("://")
        assertTrue(schemeEnd > 0, "not an absolute hierarchical URI: $link")
        val scheme = link.take(schemeEnd)
        val afterScheme = link.substring(schemeEnd + 3)
        val queryStart = afterScheme.indexOf('?')
        val beforeQuery = if (queryStart >= 0) afterScheme.substring(0, queryStart) else afterScheme
        val rawQuery = if (queryStart >= 0) afterScheme.substring(queryStart + 1) else null
        val slash = beforeQuery.indexOf('/')
        val host = if (slash >= 0) beforeQuery.take(slash) else beforeQuery
        val encodedPath = if (slash >= 0) beforeQuery.substring(slash) else null
        return RawParts(scheme, host, encodedPath, rawQuery)
    }

    private fun parseLink(link: String): DeepLinkTarget? {
        val parts = splitRaw(link)
        return when (parts.scheme) {
            DeepLinkGrammar.SCHEME_CUSTOM -> DeepLinkGrammar.parseEncodedCustom(
                host = parts.host,
                encodedPath = parts.encodedPath,
                encodedQuery = parts.encodedQuery,
            )
            DeepLinkGrammar.SCHEME_HTTPS -> {
                if (parts.host.lowercase() != DeepLinkGrammar.HOST_WEB) return null
                DeepLinkGrammar.parseEncodedWeb(
                    encodedPath = parts.encodedPath,
                    encodedQuery = parts.encodedQuery,
                )
            }
            else -> null
        }
    }
}

package com.raulshma.jellyplay.core.model.deeplink

import com.raulshma.jellyplay.core.model.ServerInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExternalMediaUrlParserTest {

    private val defaultConfig = ExternalUrlConfig(
        allowTmdb = true,
        seerrBaseUrls = listOf("https://seerr.example.com", "https://proxy.example.com/overseerr"),
        jellyfinBaseUrls = listOf("https://jf.example.com:8920"),
    )

    @Test
    fun `parses TMDB movie and tv URLs including title slugs and season tails`() {
        assertEquals(
            DeepLinkTarget.SeerrDetail(550, "movie"),
            ExternalMediaUrlParser.parse("https://www.themoviedb.org/movie/550-fight-club", defaultConfig),
        )
        assertEquals(
            DeepLinkTarget.SeerrDetail(1399, "tv"),
            ExternalMediaUrlParser.parse("https://themoviedb.org/tv/1399-game-of-thrones/season/1", defaultConfig),
        )
        assertEquals(
            DeepLinkTarget.Search("blade runner"),
            ExternalMediaUrlParser.parse("https://www.themoviedb.org/search?query=blade%20runner", defaultConfig),
        )
    }

    @Test
    fun `rejects TMDB URLs when allowTmdb is false`() {
        val disabled = defaultConfig.copy(allowTmdb = false)
        assertNull(ExternalMediaUrlParser.parse("https://www.themoviedb.org/movie/550", disabled))
    }

    @Test
    fun `parses configured Seerr URLs including subpath reverse proxies`() {
        assertEquals(
            DeepLinkTarget.SeerrDetail(603, "movie"),
            ExternalMediaUrlParser.parse("https://seerr.example.com/movie/603", defaultConfig),
        )
        assertEquals(
            DeepLinkTarget.SeerrDetail(94605, "tv"),
            ExternalMediaUrlParser.parse("https://proxy.example.com/overseerr/tv/94605-arcane", defaultConfig),
        )
        assertEquals(
            DeepLinkTarget.SeerrDiscover("tv"),
            ExternalMediaUrlParser.parse("https://seerr.example.com/discover/tv", defaultConfig),
        )
        assertEquals(
            DeepLinkTarget.Requests,
            ExternalMediaUrlParser.parse("https://seerr.example.com/requests", defaultConfig),
        )
        assertEquals(
            DeepLinkTarget.Search("severence"),
            ExternalMediaUrlParser.parse("https://seerr.example.com/search?query=severence", defaultConfig),
        )
    }

    @Test
    fun `parses configured Jellyfin web detail and search fragment URLs`() {
        assertEquals(
            DeepLinkTarget.MediaDetail("abc-123-def"),
            ExternalMediaUrlParser.parse("https://jf.example.com:8920/web/#/details?id=abc-123-def", defaultConfig),
        )
        assertEquals(
            DeepLinkTarget.MediaDetail("abc-123-def"),
            ExternalMediaUrlParser.parse("https://jf.example.com:8920/web/index.html#!/details?id=abc-123-def", defaultConfig),
        )
        assertEquals(
            DeepLinkTarget.Search("interstellar"),
            ExternalMediaUrlParser.parse("https://jf.example.com:8920/web/#/search.html?query=interstellar", defaultConfig),
        )
    }

    @Test
    fun `rejects unconfigured third party URLs and non-http schemes`() {
        assertNull(ExternalMediaUrlParser.parse("https://evil.example.com/movie/550", defaultConfig))
        assertNull(ExternalMediaUrlParser.parse("https://evil.example.com/web/#/details?id=abc", defaultConfig))
        assertNull(ExternalMediaUrlParser.parse("ftp://www.themoviedb.org/movie/550", defaultConfig))
        assertNull(ExternalMediaUrlParser.parse("not a url", defaultConfig))
    }

    @Test
    fun `activeServerExternalUrlConfig scopes Jellyfin hosts to the active server only`() {
        val active = ServerInfo(
            id = "active",
            name = "Active",
            address = "https://jf-active.example.com",
            alternateAddresses = listOf("https://jf-lan.example.com:8096", " "),
        )
        val config = activeServerExternalUrlConfig(
            activeServer = active,
            seerrServerUrl = "https://seerr.example.com",
        )

        assertEquals(
            listOf("https://jf-active.example.com", "https://jf-lan.example.com:8096"),
            config.jellyfinBaseUrls,
        )
        assertEquals(listOf("https://seerr.example.com"), config.seerrBaseUrls)
        assertTrue(config.allowTmdb)

        assertEquals(
            DeepLinkTarget.MediaDetail("item-1"),
            ExternalMediaUrlParser.parse("https://jf-active.example.com/web/#/details?id=item-1", config),
        )
        assertEquals(
            DeepLinkTarget.MediaDetail("item-2"),
            ExternalMediaUrlParser.parse("https://jf-lan.example.com:8096/web/#/details?id=item-2", config),
        )
        // A saved-but-inactive server's address is not in the active config.
        assertNull(
            ExternalMediaUrlParser.parse("https://jf-inactive.example.com/web/#/details?id=item-3", config),
        )
    }

    @Test
    fun `activeServerExternalUrlConfig accepts no Jellyfin hosts without an active server`() {
        val config = activeServerExternalUrlConfig(
            activeServer = null,
            seerrServerUrl = "   ",
            allowTmdb = false,
        )

        assertEquals(emptyList(), config.jellyfinBaseUrls)
        assertEquals(emptyList(), config.seerrBaseUrls)
        assertFalse(config.allowTmdb)
        assertNull(ExternalMediaUrlParser.parse("https://jf.example.com/web/#/details?id=x", config))
        assertNull(ExternalMediaUrlParser.parse("https://www.themoviedb.org/movie/550", config))
    }

    @Test
    fun `normalizeHost extracts lowercase host from URL or bare host`() {
        assertEquals("seerr.example.com", ExternalMediaUrlParser.normalizeHost("https://SEERR.example.com:5055/base"))
        assertEquals("seerr.example.com", ExternalMediaUrlParser.normalizeHost("seerr.example.com"))
        assertNull(ExternalMediaUrlParser.normalizeHost("   "))
    }
}

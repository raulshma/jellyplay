package com.raulshma.jellyplay.deeplink

import com.raulshma.jellyplay.core.model.deeplink.DeepLinkTarget
import com.raulshma.jellyplay.core.model.deeplink.ExternalUrlConfig
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the ACTION_SEND shared-text fold (moved verbatim out of
 * MainViewModel): Jellyfin media URLs win over generic URLs, generic URLs
 * win over plain text, and a blank payload degrades to Empty rather than a
 * blank search. Pure JVM — no Android types in the fold, no Robolectric.
 */
class SharedTextTargetTest {

    @Test
    fun `jellyfin media url resolves to MediaDetail with item id`() {
        assertEquals(
            SharedTextTarget.MediaDetail("0ea7d4b5-a1c2-4e9f-9b3d-1f2a3b4c5d6e"),
            parseSharedText("jellyfin://media/0ea7d4b5-a1c2-4e9f-9b3d-1f2a3b4c5d6e"),
        )
    }

    @Test
    fun `jellyfin url embedded in surrounding text still wins`() {
        assertEquals(
            SharedTextTarget.MediaDetail("abc123"),
            parseSharedText("check this out jellyfin://media/abc123 pretty please"),
        )
    }

    @Test
    fun `jellyfin url beats a generic url in the same payload`() {
        assertEquals(
            SharedTextTarget.MediaDetail("abc123"),
            parseSharedText("https://example.com/watch jellyfin://media/abc123"),
        )
    }

    @Test
    fun `plain https url is searched verbatim`() {
        assertEquals(
            SharedTextTarget.Search("https://example.com/a/b?q=1"),
            parseSharedText("https://example.com/a/b?q=1"),
        )
    }

    @Test
    fun `generic url match stops at whitespace`() {
        assertEquals(
            SharedTextTarget.Search("http://example.com/x"),
            parseSharedText("see http://example.com/x for details"),
        )
    }

    @Test
    fun `plain text becomes the search query`() {
        assertEquals(
            SharedTextTarget.Search("best Dune scenes"),
            parseSharedText("best Dune scenes"),
        )
    }

    @Test
    fun `jellyplay and web mirror links resolve to Target`() {
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.SeerrDetail(550, "movie")),
            parseSharedText("Check this out: jellyplay://seerr/550/movie"),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.Search("dune")),
            parseSharedText("https://raulshma.github.io/jellyplay/search?q=dune"),
        )
    }

    @Test
    fun `jellyplay links use the shared encoded path and query decoding`() {
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.MediaDetail("a/b")),
            parseSharedText("jellyplay://media/a%2Fb"),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.MediaDetail("a%2Fb")),
            parseSharedText("jellyplay://media/a%252Fb"),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.MediaDetail("C++")),
            parseSharedText("jellyplay://media/C++"),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.Search("one")),
            parseSharedText("https://raulshma.github.io/jellyplay/search?q=one&q=two"),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.Search("C++")),
            parseSharedText("https://raulshma.github.io/jellyplay/search?q=C++"),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.Search("dune part 2")),
            parseSharedText("https://raulshma.github.io/jellyplay/search?q=dune%20part%202"),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.Search("a/b")),
            parseSharedText("jellyplay://search?q=a%2Fb"),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.Search("a%2Fb")),
            parseSharedText("jellyplay://search?q=a%252Fb"),
        )
    }

    @Test
    fun `malformed jellyplay escape does not throw and falls through to search`() {
        assertEquals(
            SharedTextTarget.Search("jellyplay://media/a%ZZ"),
            parseSharedText("jellyplay://media/a%ZZ"),
        )
        assertEquals(
            SharedTextTarget.Search("https://raulshma.github.io/jellyplay/search?q=%ZZ"),
            parseSharedText("https://raulshma.github.io/jellyplay/search?q=%ZZ"),
        )
    }

    @Test
    fun `external TMDB and configured Seerr URLs resolve to Target only when allowed`() {
        val config = ExternalUrlConfig(allowTmdb = true, seerrBaseUrls = listOf("https://seerr.example.com"))
        assertEquals(
            SharedTextTarget.Search("https://www.themoviedb.org/movie/550"),
            parseSharedText("https://www.themoviedb.org/movie/550", config, allowExternalWebUrls = false),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.SeerrDetail(550, "movie")),
            parseSharedText("https://www.themoviedb.org/movie/550", config, allowExternalWebUrls = true),
        )
        assertEquals(
            SharedTextTarget.Target(DeepLinkTarget.SeerrDetail(1399, "tv")),
            parseSharedText("https://seerr.example.com/tv/1399", config, allowExternalWebUrls = true),
        )
    }

    @Test
    fun `blank payload degrades to Empty`() {
        assertEquals(SharedTextTarget.Empty, parseSharedText(""))
        assertEquals(SharedTextTarget.Empty, parseSharedText("   \n\t "))
    }
}

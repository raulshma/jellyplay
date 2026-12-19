package com.raulshma.jellyplay.deeplink

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkGrammar
import com.raulshma.jellyplay.core.model.deeplink.ExternalUrlConfig
import com.raulshma.jellyplay.core.model.deeplink.activeServerExternalUrlConfig
import com.raulshma.jellyplay.core.notification.dispatcher.createInternalDeepLinkProof
import com.raulshma.jellyplay.core.ui.navigation.Route
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pins the deep-link router: every supported `jellyplay://` host and its
 * `https://raulshma.github.io/jellyplay/...` equivalent must resolve to the
 * matching [Route], rejected inputs (unknown hosts, malformed ids, foreign
 * schemes/hosts) must yield null rather than a partial route, and every
 * [DeepLinkGrammar] builder must round-trip through [DeepLinkHandler.parse]
 * to the route it was built for — the widgets/notifications/shortcuts jump
 * path depends on that symmetry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DeepLinkHandlerTest {

    private val handler = DeepLinkHandler()

    private fun parse(uri: String): Route? {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        return handler.parse(intent)
    }

    // --- custom scheme: media / newsletter ---

    @Test
    fun `custom media link resolves to MediaDetail with item id`() {
        assertEquals(
            Route.MediaDetail("abc123"),
            parse("jellyplay://media/abc123"),
        )
    }

    @Test
    fun `custom media link without item id is rejected`() {
        assertNull(parse("jellyplay://media"))
    }

    @Test
    fun `custom newsletter link resolves to NewsletterSectionList`() {
        assertEquals(
            Route.NewsletterSectionList("CONTINUE_WATCHING"),
            parse("jellyplay://newsletter/CONTINUE_WATCHING"),
        )
    }

    // --- custom scheme: seerr ---

    @Test
    fun `custom seerr link uses path media type`() {
        assertEquals(
            Route.SeerrDetail(tmdbId = 42, mediaType = "tv"),
            parse("jellyplay://seerr/42/tv"),
        )
    }

    @Test
    fun `seerr type falls back to query parameter when path segment blank`() {
        assertEquals(
            Route.SeerrDetail(tmdbId = 42, mediaType = "movie"),
            parse("jellyplay://seerr/42?type=movie"),
        )
    }

    @Test
    fun `seerr defaults to movie when neither path nor query carry a type`() {
        assertEquals(
            Route.SeerrDetail(tmdbId = 42, mediaType = "movie"),
            parse("jellyplay://seerr/42"),
        )
    }

    @Test
    fun `seerr link with non-numeric tmdb id is rejected`() {
        assertNull(parse("jellyplay://seerr/notanumber/tv"))
    }

    // --- custom scheme: argument-less top-level destinations ---

    @Test
    fun `argument-less hosts resolve to their route objects`() {
        assertEquals(Route.Search, parse("jellyplay://search"))
        assertEquals(Route.Settings, parse("jellyplay://settings"))
        assertEquals(Route.Downloads, parse("jellyplay://downloads"))
        assertEquals(Route.Library, parse("jellyplay://library"))
    }

    // --- rejections ---

    @Test
    fun `unknown host is rejected`() {
        assertNull(parse("jellyplay://unknown"))
    }

    @Test
    fun `missing host is rejected`() {
        assertNull(parse("jellyplay://"))
    }

    @Test
    fun `foreign scheme is rejected`() {
        assertNull(parse("otherapp://media/abc123"))
    }

    @Test
    fun `intent without data is rejected`() {
        assertNull(handler.parse(Intent(Intent.ACTION_VIEW)))
    }

    // --- https scheme ---

    @Test
    fun `web media link resolves to MediaDetail`() {
        assertEquals(
            Route.MediaDetail("abc123"),
            parse("https://raulshma.github.io/jellyplay/media/abc123"),
        )
    }

    @Test
    fun `web newsletter link resolves to NewsletterSectionList`() {
        assertEquals(
            Route.NewsletterSectionList("CONTINUE_WATCHING"),
            parse("https://raulshma.github.io/jellyplay/newsletter/CONTINUE_WATCHING"),
        )
    }

    @Test
    fun `web argument-less destinations ignore the trailing id segment`() {
        assertEquals(Route.Search, parse("https://raulshma.github.io/jellyplay/search"))
        assertEquals(Route.Settings, parse("https://raulshma.github.io/jellyplay/settings"))
        assertEquals(Route.Downloads, parse("https://raulshma.github.io/jellyplay/downloads"))
        assertEquals(Route.Library, parse("https://raulshma.github.io/jellyplay/library"))
    }

    @Test
    fun `web seerr link resolves to SeerrDetail`() {
        assertEquals(
            Route.SeerrDetail(tmdbId = 42, mediaType = "tv"),
            parse("https://raulshma.github.io/jellyplay/seerr/42/tv"),
        )
    }

    @Test
    fun `search link with query resolves Search route and prefill query`() = runTest {
        val res = handler.resolve(Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://search?q=dune%20part%202")))
        assertEquals(DeepLinkResolution(Route.Search, "dune part 2"), res)

        val webRes = handler.resolve(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://raulshma.github.io/jellyplay/search?q=inception")),
        )
        assertEquals(DeepLinkResolution(Route.Search, "inception"), webRes)
    }

    @Test
    fun `encoded path segments decode once without splitting encoded slashes`() {
        assertEquals(Route.MediaDetail("a/b"), parse("jellyplay://media/a%2Fb"))
        assertEquals(Route.MediaDetail("a%2Fb"), parse("jellyplay://media/a%252Fb"))
        assertEquals(Route.MediaDetail("C++"), parse("jellyplay://media/C++"))
        assertEquals(Route.MediaDetail("MixedCase"), parse("jellyplay://media/MixedCase"))
        assertEquals(
            Route.MediaDetail("a/b"),
            parse("https://raulshma.github.io/jellyplay/media/a%2Fb"),
        )
        assertEquals(
            Route.MediaDetail("a%2Fb"),
            parse("https://raulshma.github.io/jellyplay/media/a%252Fb"),
        )
        assertNull(parse("jellyplay://media/a%ZZ"))
        assertNull(parse("https://raulshma.github.io/jellyplay/media/a%ZZ"))
    }

    @Test
    fun `query decoding keeps plus, accepts percent-space, and uses the first duplicate name`() = runTest {
        assertEquals(
            DeepLinkResolution(Route.Search, "one"),
            handler.resolve(Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://search?q=one&q=two"))),
        )
        assertEquals(
            DeepLinkResolution(Route.Search, "C++"),
            handler.resolve(Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://search?q=C++"))),
        )
        assertEquals(
            DeepLinkResolution(Route.Search, "dune part 2"),
            handler.resolve(Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://search?q=dune%20part%202"))),
        )
        assertEquals(
            DeepLinkResolution(Route.Search, "a/b"),
            handler.resolve(Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://search?q=a%2Fb"))),
        )
        assertEquals(
            DeepLinkResolution(Route.Search, "a%2Fb"),
            handler.resolve(Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://search?q=a%252Fb"))),
        )
        assertEquals(
            DeepLinkResolution(Route.Search, "one"),
            handler.resolve(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://raulshma.github.io/jellyplay/search?q=one&q=two")),
            ),
        )
        assertNull(handler.resolve(Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://search?q=%ZZ"))))
    }

    @Test
    fun `play link parses item id and ticks or seconds`() {
        assertEquals(
            Route.VideoPlayer("item-1", startPositionTicks = 900_000_000L),
            parse("jellyplay://play/item-1?t=90"),
        )
    }

    @Test
    fun `disabled deep links reject external links and forged watch next while keeping internal proof working`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val gatedHandler = DeepLinkHandler(
            internalPackageName = context.packageName,
            isDeepLinksEnabled = { false },
            isExternalWebDeepLinksEnabled = { false },
        )

        assertNull(gatedHandler.resolve(Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://media/abc123"))))

        val widgetIntent = Intent(Intent.ACTION_VIEW, Uri.parse("jellyplay://media/abc123"))
            .putExtra(DeepLinkGrammar.EXTRA_INTERNAL_PROOF, createInternalDeepLinkProof(context))
        assertEquals(DeepLinkResolution(Route.MediaDetail("abc123")), gatedHandler.resolve(widgetIntent))

        // The WatchNext action string alone is NOT internal proof: any app can
        // set it on an explicit intent, so a forged WatchNext intent must be
        // rejected while deep links are disabled (real TV WatchNext taps are
        // gated the same way; they resolve again when deep links are enabled).
        val watchNextIntent = Intent(DeepLinkGrammar.ACTION_INTERNAL_WATCH_NEXT, Uri.parse("jellyplay://media/ep-9"))
        assertNull(gatedHandler.resolve(watchNextIntent))
    }

    @Test
    fun `watch next action resolves when deep links are enabled`() = runTest {
        val watchNextIntent = Intent(DeepLinkGrammar.ACTION_INTERNAL_WATCH_NEXT, Uri.parse("jellyplay://media/ep-9"))
        assertEquals(DeepLinkResolution(Route.MediaDetail("ep-9")), handler.resolve(watchNextIntent))
    }

    @Test
    fun `external web URLs resolve only when externalWebDeepLinksEnabled is true`() = runTest {
        val tmdbIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.themoviedb.org/movie/550-fight-club"))
        val seerrIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://seerr.example.com/tv/1399"))
        val config = ExternalUrlConfig(allowTmdb = true, seerrBaseUrls = listOf("https://seerr.example.com"))

        val offHandler = DeepLinkHandler(
            isDeepLinksEnabled = { true },
            isExternalWebDeepLinksEnabled = { false },
            externalUrlConfig = { config },
        )
        assertNull(offHandler.resolve(tmdbIntent))
        assertNull(offHandler.resolve(seerrIntent))

        val onHandler = DeepLinkHandler(
            isDeepLinksEnabled = { true },
            isExternalWebDeepLinksEnabled = { true },
            externalUrlConfig = { config },
        )
        assertEquals(DeepLinkResolution(Route.SeerrDetail(550, "movie")), onHandler.resolve(tmdbIntent))
        assertEquals(DeepLinkResolution(Route.SeerrDetail(1399, "tv")), onHandler.resolve(seerrIntent))
    }

    @Test
    fun `jellyfin web links resolve only for the active server`() = runTest {
        val active = ServerInfo(
            id = "active",
            name = "Active",
            address = "https://jf-active.example.com",
            alternateAddresses = listOf("https://jf-lan.example.com:8096"),
        )
        val handler = DeepLinkHandler(
            isDeepLinksEnabled = { true },
            isExternalWebDeepLinksEnabled = { true },
            externalUrlConfig = {
                activeServerExternalUrlConfig(activeServer = active, seerrServerUrl = null)
            },
        )

        assertEquals(
            DeepLinkResolution(Route.MediaDetail("item-a")),
            handler.resolve(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://jf-active.example.com/web/#/details?id=item-a"),
                ),
            ),
        )
        assertEquals(
            DeepLinkResolution(Route.MediaDetail("item-lan")),
            handler.resolve(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://jf-lan.example.com:8096/web/#/details?id=item-lan"),
                ),
            ),
        )
        assertNull(
            handler.resolve(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://jf-inactive.example.com/web/#/details?id=item-b"),
                ),
            ),
        )
    }

    @Test
    fun `web media link without id segment resolves to empty-id MediaDetail`() {
        // parseHttpsScheme only requires prefix + type for item-bearing
        // routes; the absent trailing segment becomes an empty item id —
        // pinned so the navigation layer's own empty-id guard stays the
        // single rejection point.
        assertEquals(
            Route.MediaDetail(""),
            parse("https://raulshma.github.io/jellyplay/media"),
        )
    }

    @Test
    fun `web link with foreign host is rejected`() {
        assertNull(parse("https://evil.example.com/jellyplay/media/abc123"))
    }

    @Test
    fun `web link missing the jellyplay path prefix is rejected`() {
        assertNull(parse("https://raulshma.github.io/other/media/abc123"))
    }

    @Test
    fun `web link with only the prefix is rejected`() {
        assertNull(parse("https://raulshma.github.io/jellyplay"))
    }

    @Test
    fun `web link with unknown destination type is rejected`() {
        assertNull(parse("https://raulshma.github.io/jellyplay/unknown/xyz"))
    }

    // --- builder round-trips ---

    @Test
    fun `every builder round-trips to its expected route`() {
        assertEquals(
            Route.MediaDetail("xyz"),
            parse(DeepLinkGrammar.mediaLink("xyz")),
        )
        assertEquals(
            Route.MediaDetail("xyz"),
            parse(DeepLinkGrammar.webMediaLink("xyz")),
        )
        assertEquals(
            Route.NewsletterSectionList("CONTINUE_WATCHING"),
            parse(DeepLinkGrammar.continueWatchingLink()),
        )
        assertEquals(
            Route.SeerrDetail(7, "tv"),
            parse(DeepLinkGrammar.seerrLink(7, "tv")),
        )
        assertEquals(Route.Search, parse(DeepLinkGrammar.searchLink()))
        assertEquals(Route.Settings, parse(DeepLinkGrammar.settingsLink()))
        assertEquals(Route.Downloads, parse(DeepLinkGrammar.downloadsLink()))
        assertEquals(Route.Library, parse(DeepLinkGrammar.libraryLink()))
    }
}

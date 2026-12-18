package com.raulshma.jellyplay.core.ui.navigation

import com.raulshma.jellyplay.core.model.deeplink.DeepLinkTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins [DeepLinkTarget.toRoute] — the ONE target→destination table both
 * platform shells consume.
 */
class DeepLinkTargetRouteTest {

    @Test
    fun `media-bearing targets route to their detail and player routes`() {
        assertEquals(
            Route.MediaDetail("abc-123"),
            DeepLinkTarget.MediaDetail("abc-123").toRoute(),
        )
        assertEquals(
            Route.VideoPlayer("abc-123", startPositionTicks = 42_000L),
            DeepLinkTarget.VideoPlayer("abc-123", startPositionTicks = 42_000L).toRoute(),
        )
        assertEquals(
            Route.AudioPlayer("track-1"),
            DeepLinkTarget.AudioPlayer("track-1").toRoute(),
        )
        assertEquals(
            Route.PersonDetail("person-1"),
            DeepLinkTarget.PersonDetail("person-1").toRoute(),
        )
        assertEquals(
            Route.CollectionDetail("col-1"),
            DeepLinkTarget.CollectionDetail("col-1").toRoute(),
        )
        assertEquals(
            Route.NewsletterSectionList("CONTINUE_WATCHING"),
            DeepLinkTarget.NewsletterSection("CONTINUE_WATCHING").toRoute(),
        )
        assertEquals(
            Route.SeerrDetail(tmdbId = 42, mediaType = "tv"),
            DeepLinkTarget.SeerrDetail(tmdbId = 42, mediaType = "tv").toRoute(),
        )
        assertEquals(
            Route.SeerrDiscover(mediaType = "tv"),
            DeepLinkTarget.SeerrDiscover(mediaType = "tv").toRoute(),
        )
        assertEquals(
            Route.ChannelDetail("ch-9"),
            DeepLinkTarget.ChannelDetail("ch-9").toRoute(),
        )
    }

    @Test
    fun `search target routes to Search and preserves optional prefill query`() {
        assertEquals(Route.Search, DeepLinkTarget.Search().toRoute())
        assertEquals(Route.Search, DeepLinkTarget.Search("dune").toRoute())
        assertEquals("dune", DeepLinkTarget.Search("dune").searchPrefillQuery())
        assertNull(DeepLinkTarget.Search(null).searchPrefillQuery())
        assertNull(DeepLinkTarget.Search("   ").searchPrefillQuery())
        assertNull(DeepLinkTarget.Settings.searchPrefillQuery())
    }

    @Test
    fun `argument-less destinations route to their top-level and modal routes`() {
        assertEquals(Route.Settings, DeepLinkTarget.Settings.toRoute())
        assertEquals(Route.Downloads, DeepLinkTarget.Downloads.toRoute())
        assertEquals(Route.Library, DeepLinkTarget.Library.toRoute())
        assertEquals(Route.Requests, DeepLinkTarget.Requests.toRoute())
        assertEquals(Route.UpcomingCalendar, DeepLinkTarget.UpcomingCalendar.toRoute())
        assertEquals(Route.Favorites, DeepLinkTarget.Favorites.toRoute())
        assertEquals(Route.LiveTv, DeepLinkTarget.LiveTv.toRoute())
    }

    @Test
    fun `syncplay join routes nowhere on every shell`() {
        assertNull(DeepLinkTarget.SyncPlayJoin("group-9").toRoute())
    }

    @Test
    fun `a parse miss routes nowhere`() {
        assertNull(null.toRoute())
    }
}

package com.raulshma.jellyplay.core.model.seerr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The issue-report decisions behind a detail page's report button and report
 * modal — the title filter over Seerr's global issue window, the badge, the
 * comment rule — and the batch collection request's pickable members.
 */
class SeerrIssueDecisionsTest {

    // The same TMDB number names a movie and a series: the filter must tell them apart.
    private val movieTarget = SeerrIssueTarget(tmdbId = 603, kind = SeerrMediaKind.MOVIE)
    private val seriesTarget = SeerrIssueTarget(tmdbId = 603, kind = SeerrMediaKind.TV)

    private fun issue(
        id: Int,
        tmdbId: Int = 603,
        mediaType: String = "movie",
        status: SeerrIssueStatus = SeerrIssueStatus.OPEN,
        reporterId: Int = 7,
    ) = SeerrIssue(
        id = id,
        status = status,
        media = SeerrIssueMedia(tmdbId = tmdbId, mediaType = mediaType),
        createdBy = SeerrUser(id = reporterId),
    )

    private fun viewer(permissions: Long = 0L) = SeerrCurrentUser(id = 7, permissions = permissions)

    private fun part(id: Int, status: SeerrMediaStatus?) = SeerrSearchItem(
        id = id,
        mediaType = "movie",
        mediaInfo = status?.let { SeerrMediaInfo(status = it) },
    )

    @Test
    fun `a title's reports match on both the tmdb id and the kind`() {
        val issues = listOf(
            issue(1),
            issue(2, mediaType = "tv"),
            issue(3, tmdbId = 604),
            SeerrIssue(id = 4, createdBy = SeerrUser(id = 7)),
        )

        // The series row shares the movie's number and the report without a
        // media row matches nothing.
        assertEquals(listOf(1), seerrIssuesForTitle(issues, movieTarget).map { it.id })
        assertEquals(listOf(2), seerrIssuesForTitle(issues, seriesTarget).map { it.id })
        assertTrue(seerrIssuesForTitle(issues, SeerrIssueTarget(tmdbId = 999, kind = SeerrMediaKind.MOVIE)).isEmpty())
    }

    @Test
    fun `the badge counts open reports up to nine and reads 9+ beyond`() {
        assertNull(seerrIssueBadge(0))
        assertNull(seerrIssueBadge(-1))
        assertEquals("1", seerrIssueBadge(1))
        assertEquals("9", seerrIssueBadge(9))
        assertEquals("9+", seerrIssueBadge(10))
        assertEquals("9+", seerrIssueBadge(120))
    }

    @Test
    fun `the page's badge counts only the open reports`() {
        val reports = listOf(
            issue(1),
            issue(2, status = SeerrIssueStatus.RESOLVED),
            issue(3),
        )

        assertEquals("2", SeerrTitleIssuesState(reports = TitleReports.Ready(reports)).badge)
        assertNull(SeerrTitleIssuesState(reports = TitleReports.Ready(listOf(issue(2, status = SeerrIssueStatus.RESOLVED)))).badge)
        assertNull(SeerrTitleIssuesState(reports = TitleReports.Loading).badge)
        assertNull(SeerrTitleIssuesState(reports = TitleReports.Failed("offline")).badge)
        assertNull(SeerrTitleIssuesState().badge)
    }

    @Test
    fun `whoever manages issues comments on any report`() {
        val manager = viewer(SeerrCurrentUser.PERMISSION_MANAGE_ISSUES)
        val somebodyElses = issue(1, reporterId = 9)

        assertTrue(seerrCanCommentOnIssue(somebodyElses, manager))
        assertTrue(seerrCanCommentOnIssue(SeerrIssue(id = 2), manager))
        assertTrue(seerrCanCommentOnIssue(somebodyElses, viewer(SeerrCurrentUser.PERMISSION_ADMIN)))
    }

    @Test
    fun `an ordinary user comments only on their own report and only with the create permission`() {
        val own = issue(1, reporterId = 7)
        val somebodyElses = issue(2, reporterId = 9)
        val creator = viewer(SeerrCurrentUser.PERMISSION_CREATE_ISSUES)
        val viewerOnly = viewer(SeerrCurrentUser.PERMISSION_VIEW_ISSUES)

        assertTrue(seerrCanCommentOnIssue(own, creator))
        assertFalse(seerrCanCommentOnIssue(somebodyElses, creator))
        assertFalse(seerrCanCommentOnIssue(own, viewerOnly))
        assertFalse(seerrCanCommentOnIssue(SeerrIssue(id = 3), creator))
        assertFalse(seerrCanCommentOnIssue(own, null))
    }

    @Test
    fun `collection members already available or requested in normal quality are not pickable`() {
        val unpickable = listOf(
            SeerrMediaStatus.AVAILABLE,
            SeerrMediaStatus.PENDING,
            SeerrMediaStatus.PROCESSING,
        )
        val pickable = listOf(
            SeerrMediaStatus.PARTIALLY_AVAILABLE,
            SeerrMediaStatus.BLOCKLISTED,
            SeerrMediaStatus.DELETED,
            SeerrMediaStatus.UNKNOWN,
            null,
        )

        unpickable.forEach { status ->
            assertFalse(part(1, status).seerrIsCollectionRequestable(), "$status")
        }
        pickable.forEach { status ->
            assertTrue(part(1, status).seerrIsCollectionRequestable(), "$status")
        }
    }

    @Test
    fun `a collection request starts with every pickable member picked`() {
        val parts = listOf(
            part(11, SeerrMediaStatus.UNKNOWN),
            part(12, SeerrMediaStatus.AVAILABLE),
            part(13, SeerrMediaStatus.BLOCKLISTED),
            part(14, SeerrMediaStatus.PENDING),
            part(15, null),
        )

        assertEquals(setOf(11, 13, 15), seerrCollectionDefaultSelection(parts))
    }
}

package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.seerr.IssueModal
import com.raulshma.jellyplay.core.model.seerr.IssueSubmission
import com.raulshma.jellyplay.core.model.seerr.SeerrCurrentUser
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueComment
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueMedia
import com.raulshma.jellyplay.core.model.seerr.SeerrIssuePage
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueStatus
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueTarget
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueType
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaInfo
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrTitleIssuesState
import com.raulshma.jellyplay.core.model.seerr.SeerrMovieDetails
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.model.seerr.TitleReports
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrTitleIssuesTest {

    private val tracker: SeerrIssueTracker = mockk(relaxed = true)
    private val repository: SeerrRepository = mockk(relaxed = true)

    /** The repository's stamped account — null until a `getCurrentUser` read fills it. */
    private val account = MutableStateFlow<SeerrCurrentUser?>(null)

    private val movie = SeerrIssueTarget(tmdbId = 603, kind = SeerrMediaKind.MOVIE)
    private val otherMovie = SeerrIssueTarget(tmdbId = 770, kind = SeerrMediaKind.MOVIE)

    /** An account that may view and create reports — the ordinary case. */
    private val viewer = SeerrCurrentUser(
        id = 7,
        permissions = SeerrCurrentUser.PERMISSION_VIEW_ISSUES or SeerrCurrentUser.PERMISSION_CREATE_ISSUES,
    )

    @BeforeTest
    fun setup() {
        every { repository.currentUser } returns account
    }

    private fun TestScope.holder() = SeerrTitleIssues(this, tracker, repository)

    /** A list row filed against [tmdbId]; open, with its own description. */
    private fun report(id: Int, tmdbId: Int = 603, mediaType: String = "movie") = SeerrIssue(
        id = id,
        status = SeerrIssueStatus.OPEN,
        media = SeerrIssueMedia(tmdbId = tmdbId, mediaType = mediaType),
        message = "report $id",
    )

    /** The same report as `GET /issue/{id}` answers it — comments included. */
    private fun threadOf(id: Int, vararg comments: String) =
        report(id).copy(comments = comments.map { SeerrIssueComment(message = it) })

    private fun window(vararg issues: SeerrIssue) = Result.success(SeerrIssuePage(items = issues.toList()))

    private suspend fun SeerrTitleIssues.reportIds(): List<Int> =
        (state.first().reports as? TitleReports.Ready)?.issues.orEmpty().map { it.id }

    @Test
    fun `binding a title reads the account, then its reports out of the global window`() = runTest {
        coEvery { repository.getCurrentUser() } returns Result.success(viewer)
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window(
            report(1),
            report(2),
            report(3, tmdbId = 999),
            // The series sharing the movie's number is another title.
            report(4, mediaType = "tv"),
        )
        val h = holder()

        h.bind(movie)
        advanceUntilIdle()

        val state = h.state.first()
        assertEquals(viewer, state.viewer)
        assertEquals(listOf(1, 2), h.reportIds())
        assertEquals("2", state.badge)
        assertEquals(IssueModal.Closed, state.modal)
    }

    @Test
    fun `the first read shows loading and a refresh keeps the reports on screen`() = runTest {
        account.value = viewer
        val first = CompletableDeferred<Result<SeerrIssuePage>>()
        coEvery { tracker.getIssues(50, 0, "all", "added") } coAnswers { first.await() }
        val h = holder()

        h.bind(movie)
        runCurrent()
        assertEquals(TitleReports.Loading, h.state.first().reports)

        first.complete(window(report(1)))
        advanceUntilIdle()
        assertEquals(listOf(1), h.reportIds())

        // Opening the modal reads again; the list it already has stays until
        // the fresh one lands.
        val second = CompletableDeferred<Result<SeerrIssuePage>>()
        coEvery { tracker.getIssues(50, 0, "all", "added") } coAnswers { second.await() }
        h.openModal()
        runCurrent()
        assertEquals(TitleReports.Ready(listOf(report(1))), h.state.first().reports)

        second.complete(window(report(1), report(2)))
        advanceUntilIdle()
        assertEquals(listOf(1, 2), h.reportIds())
    }

    @Test
    fun `an account that may not view reports reads none`() = runTest {
        account.value = SeerrCurrentUser(id = 7)
        val h = holder()

        h.bind(movie)
        advanceUntilIdle()
        h.openModal()
        advanceUntilIdle()

        coVerify(exactly = 0) { tracker.getIssues(any(), any(), any(), any()) }
        assertEquals(TitleReports.Unavailable, h.state.first().reports)
        assertEquals(IssueModal.Reports, h.state.first().modal)
    }

    @Test
    fun `the account is read once and reused across titles`() = runTest {
        coEvery { repository.getCurrentUser() } returns Result.success(viewer)
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window()
        val h = holder()

        h.bind(movie)
        advanceUntilIdle()
        h.bind(otherMovie)
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.getCurrentUser() }
        assertEquals(viewer, h.state.first().viewer)
    }

    @Test
    fun `opening the modal reads the reports fresh and closing it drops the last submission`() = runTest {
        account.value = viewer
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window(report(1)) andThen window(report(1), report(2))
        val h = holder()
        h.bind(movie)
        advanceUntilIdle()

        h.openModal()
        assertEquals(IssueModal.Reports, h.state.first().modal)
        advanceUntilIdle()
        assertEquals(listOf(1, 2), h.reportIds())

        h.dismissModal()
        assertEquals(IssueModal.Closed, h.state.first().modal)
    }

    @Test
    fun `a report's thread opens over the list and backs out to it before the modal closes`() = runTest {
        account.value = viewer
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window(report(1))
        coEvery { tracker.getIssue(1) } returns Result.success(threadOf(1, "first"))
        val h = holder()
        h.bind(movie)
        advanceUntilIdle()

        h.openModal()
        h.issueThread.open(report(1))
        advanceUntilIdle()

        val modal = h.state.first().modal
        assertIs<IssueModal.Thread>(modal)
        assertEquals(1, h.state.first().openIssue?.id)

        h.dismissModal()
        assertEquals(IssueModal.Reports, h.state.first().modal)

        h.dismissModal()
        assertEquals(IssueModal.Closed, h.state.first().modal)
    }

    @Test
    fun `a comment on a report re-reads the title's reports`() = runTest {
        account.value = viewer
        coEvery { tracker.getIssue(1) } returns Result.success(threadOf(1, "first"))
        coEvery { tracker.commentOnIssue(1, "still broken") } returns Result.success(Unit)
        var reads = 0
        coEvery { tracker.getIssues(50, 0, "all", "added") } answers {
            reads++
            window(report(1))
        }
        val h = holder()

        h.bind(movie)
        advanceUntilIdle()
        h.openModal()
        h.issueThread.open(report(1))
        advanceUntilIdle()

        h.issueThread.comment("still broken")
        advanceUntilIdle()

        // On bind, on open, and after the comment.
        assertEquals(3, reads)
    }

    @Test
    fun `a report is filed against Seerr's media id and closes the modal`() = runTest {
        account.value = viewer
        val gate = CompletableDeferred<Result<SeerrMovieDetails>>()
        coEvery { repository.getMovieDetails(603) } coAnswers { gate.await() }
        coEvery { tracker.reportIssue(42, SeerrIssueType.VIDEO, 0, 0, "stutters") } returns Result.success(report(9))
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window(report(1))
        val h = holder()
        h.bind(movie)
        advanceUntilIdle()
        h.openModal()

        h.report(SeerrIssueType.VIDEO, 0, 0, "stutters")
        runCurrent()
        assertEquals(IssueSubmission.Sending, h.state.first().submission)
        gate.complete(Result.success(SeerrMovieDetails(id = 603, mediaInfo = SeerrMediaInfo(id = 42))))
        advanceUntilIdle()

        val state = h.state.first()
        assertEquals(IssueModal.Closed, state.modal)
        assertNull(state.submission)
        assertEquals(1, state.acceptedReports)
        coVerify(exactly = 1) { tracker.reportIssue(42, SeerrIssueType.VIDEO, 0, 0, "stutters") }
        // On bind, on open, and once more after the accepted report.
        coVerify(exactly = 3) { tracker.getIssues(50, 0, "all", "added") }
    }

    @Test
    fun `a series report carries its season and episode and resolves the series media id`() = runTest {
        account.value = viewer
        coEvery { repository.getTvDetails(603) } returns
            Result.success(SeerrTvDetails(id = 603, mediaInfo = SeerrMediaInfo(id = 43)))
        coEvery { tracker.reportIssue(43, SeerrIssueType.SUBTITLES, 2, 3, "no subs") } returns Result.success(report(9))
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window()
        val h = holder()
        h.bind(SeerrIssueTarget(tmdbId = 603, kind = SeerrMediaKind.TV))
        advanceUntilIdle()

        h.report(SeerrIssueType.SUBTITLES, 2, 3, "no subs")
        advanceUntilIdle()

        coVerify(exactly = 1) { tracker.reportIssue(43, SeerrIssueType.SUBTITLES, 2, 3, "no subs") }
        coVerify(exactly = 0) { repository.getMovieDetails(any()) }
        assertEquals(1, h.state.first().acceptedReports)
    }

    @Test
    fun `a title Seerr cannot link fails the report without posting and keeps the modal`() = runTest {
        account.value = viewer
        coEvery { repository.getMovieDetails(603) } returns Result.success(SeerrMovieDetails(id = 603))
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window()
        val h = holder()
        h.bind(movie)
        advanceUntilIdle()
        h.openModal()

        h.report(SeerrIssueType.AUDIO, 0, 0, "out of sync")
        advanceUntilIdle()

        coVerify(exactly = 0) { tracker.reportIssue(any(), any(), any(), any(), any()) }
        assertEquals(IssueSubmission.Failed("Not linked to Seerr"), h.state.first().submission)
        assertEquals(IssueModal.Reports, h.state.first().modal)
    }

    @Test
    fun `a report Seerr refuses keeps the modal open with its message`() = runTest {
        account.value = viewer
        coEvery { repository.getMovieDetails(603) } returns
            Result.success(SeerrMovieDetails(id = 603, mediaInfo = SeerrMediaInfo(id = 42)))
        coEvery { tracker.reportIssue(42, SeerrIssueType.OTHER, 0, 0, "odd") } returns
            Result.failure(RuntimeException("no permission"))
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window()
        val h = holder()
        h.bind(movie)
        advanceUntilIdle()
        h.openModal()

        h.report(SeerrIssueType.OTHER, 0, 0, "odd")
        advanceUntilIdle()

        assertEquals(IssueSubmission.Failed("no permission"), h.state.first().submission)
        assertEquals(IssueModal.Reports, h.state.first().modal)
    }

    @Test
    fun `a report in flight sends a second one nowhere`() = runTest {
        account.value = viewer
        val gate = CompletableDeferred<Result<SeerrMovieDetails>>()
        coEvery { repository.getMovieDetails(603) } coAnswers { gate.await() }
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window()
        val h = holder()
        h.bind(movie)
        advanceUntilIdle()

        h.report(SeerrIssueType.VIDEO, 0, 0, "first")
        runCurrent()
        h.report(SeerrIssueType.AUDIO, 0, 0, "second")
        runCurrent()

        coVerify(exactly = 1) { repository.getMovieDetails(603) }
        gate.complete(Result.success(SeerrMovieDetails(id = 603, mediaInfo = SeerrMediaInfo(id = 42))))
        coEvery { tracker.reportIssue(42, SeerrIssueType.VIDEO, 0, 0, "first") } returns Result.success(report(9))
        advanceUntilIdle()

        coVerify(exactly = 1) { tracker.reportIssue(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a read landing for a title the page left is dropped`() = runTest {
        account.value = viewer
        val stale = CompletableDeferred<Result<SeerrIssuePage>>()
        coEvery { tracker.getIssues(50, 0, "all", "added") } coAnswers { stale.await() }
        val h = holder()

        h.bind(movie)
        runCurrent()
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window(report(7, tmdbId = 770))
        h.bind(otherMovie)
        advanceUntilIdle()
        assertEquals(listOf(7), h.reportIds())

        stale.complete(window(report(1)))
        advanceUntilIdle()

        assertEquals(listOf(7), h.reportIds())
    }

    @Test
    fun `a failed read surfaces its message and falls back without one`() = runTest {
        account.value = viewer
        val h = holder()

        coEvery { tracker.getIssues(50, 0, "all", "added") } returns Result.failure(RuntimeException("offline"))
        h.bind(movie)
        advanceUntilIdle()
        assertEquals(TitleReports.Failed("offline"), h.state.first().reports)

        coEvery { tracker.getIssues(50, 0, "all", "added") } returns Result.failure(RuntimeException())
        h.openModal()
        advanceUntilIdle()
        assertEquals(TitleReports.Failed("Failed to load issues"), h.state.first().reports)
    }

    @Test
    fun `unbinding closes the modal and commands with no title do nothing`() = runTest {
        account.value = viewer
        coEvery { tracker.getIssues(50, 0, "all", "added") } returns window(report(1))
        coEvery { tracker.getIssue(1) } returns Result.success(threadOf(1))
        val h = holder()
        h.bind(movie)
        advanceUntilIdle()
        h.openModal()
        h.issueThread.open(report(1))
        advanceUntilIdle()

        h.bind(null)

        assertEquals(SeerrTitleIssuesState(viewer = viewer), h.state.first())
        assertNull(h.issueThread.thread.first())

        h.openModal()
        h.report(SeerrIssueType.VIDEO, 0, 0, "nowhere")
        h.dismissModal()
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.getMovieDetails(any()) }
        assertEquals(IssueModal.Closed, h.state.first().modal)
    }
}

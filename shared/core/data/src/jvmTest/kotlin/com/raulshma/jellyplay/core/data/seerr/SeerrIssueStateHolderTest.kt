package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.model.seerr.IssueThreadPhase
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueComment
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrIssueStateHolderTest {

    private val tracker: SeerrIssueTracker = mockk(relaxed = true)

    private var changes = 0

    private fun TestScope.holder() = SeerrIssueStateHolder(this, tracker) { changes++ }

    /** A list row: its own description, no comments until the thread reads them. */
    private fun row(id: Int, status: SeerrIssueStatus = SeerrIssueStatus.OPEN) =
        SeerrIssue(id = id, status = status, message = "description $id")

    /** The same issue as `GET /issue/{id}` answers it — comments included. */
    private fun threadOf(id: Int, vararg comments: String, status: SeerrIssueStatus = SeerrIssueStatus.OPEN) =
        row(id, status).copy(comments = comments.map { SeerrIssueComment(message = it) })

    private suspend fun SeerrIssueStateHolder.phase(): IssueThreadPhase? = thread.first()?.phase

    @Test
    fun `opening a thread reads the issue with its comments`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5, "first", "second"))
        val h = holder()

        assertNull(h.thread.first())
        h.open(row(5))
        advanceUntilIdle()

        val thread = h.thread.first()!!
        assertEquals(5, thread.issue.id)
        assertEquals(listOf("first", "second"), thread.issue.comments.map { it.message })
        assertNull(thread.phase)
        assertEquals(0, changes)
    }

    @Test
    fun `a failed read surfaces the failure and keeps the row's own text`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.failure(RuntimeException("boom"))
        val h = holder()

        h.open(row(5))
        advanceUntilIdle()

        val thread = h.thread.first()!!
        assertEquals(IssueThreadPhase.Failed("boom"), thread.phase)
        assertEquals("description 5", thread.issue.displayMessage)

        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5, "first"))
        h.retry()
        advanceUntilIdle()

        assertNull(h.phase())
        assertEquals("description 5", h.thread.first()!!.issue.displayMessage)
        assertTrue(h.thread.first()!!.issue.comments.isNotEmpty())
    }

    @Test
    fun `a failed read with no message of its own falls back`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.failure(RuntimeException())
        val h = holder()

        h.open(row(5))
        advanceUntilIdle()

        assertEquals(IssueThreadPhase.Failed("Failed to load issue"), h.phase())
    }

    @Test
    fun `a comment is trimmed, posted, announced and re-read`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5))
        coEvery { tracker.commentOnIssue(5, "sounds broken") } returns Result.success(Unit)
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.comment("  sounds broken  ")
        advanceUntilIdle()

        coVerify(exactly = 1) { tracker.commentOnIssue(5, "sounds broken") }
        // The read after the post, on top of the one that opened the thread.
        coVerify(exactly = 2) { tracker.getIssue(5) }
        assertEquals(1, changes)
        assertNull(h.phase())
    }

    @Test
    fun `a blank comment posts nothing`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5))
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.comment("   ")

        coVerify(exactly = 0) { tracker.commentOnIssue(any(), any()) }
        assertEquals(0, changes)
        assertNull(h.phase())
    }

    @Test
    fun `closing an open issue posts resolved and announces it`() = runTest {
        // The thread reads open until the status post lands, resolved after it.
        var resolved = false
        coEvery { tracker.getIssue(5) } answers {
            Result.success(threadOf(5, status = if (resolved) SeerrIssueStatus.RESOLVED else SeerrIssueStatus.OPEN))
        }
        coEvery { tracker.setIssueStatus(5, false) } answers {
            resolved = true
            Result.success(Unit)
        }
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.setOpen(false)
        advanceUntilIdle()

        coVerify(exactly = 1) { tracker.setIssueStatus(5, false) }
        assertEquals(1, changes)
        assertEquals(SeerrIssueStatus.RESOLVED, h.thread.first()!!.issue.status)
    }

    @Test
    fun `a status the issue already has posts nothing`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(
            threadOf(5, status = SeerrIssueStatus.RESOLVED),
        )
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.setOpen(false)
        advanceUntilIdle()

        coVerify(exactly = 0) { tracker.setIssueStatus(any(), any()) }
        assertEquals(0, changes)
        assertNull(h.phase())
    }

    @Test
    fun `closing with a comment posts the comment first, then the status`() = runTest {
        var resolved = false
        coEvery { tracker.getIssue(5) } answers {
            Result.success(threadOf(5, status = if (resolved) SeerrIssueStatus.RESOLVED else SeerrIssueStatus.OPEN))
        }
        coEvery { tracker.commentOnIssue(5, "fixed by the retry") } returns Result.success(Unit)
        coEvery { tracker.setIssueStatus(5, false) } answers {
            resolved = true
            Result.success(Unit)
        }
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.setOpen(false, comment = "  fixed by the retry  ")
        advanceUntilIdle()

        coVerifyOrder {
            tracker.commentOnIssue(5, "fixed by the retry")
            tracker.setIssueStatus(5, false)
        }
        // One command: the host's list reloads once, and the thread re-reads after.
        assertEquals(1, changes)
        assertEquals(SeerrIssueStatus.RESOLVED, h.thread.first()!!.issue.status)
        assertNull(h.phase())
    }

    @Test
    fun `a comment that is refused leaves the issue as it was`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5, "first"))
        coEvery { tracker.commentOnIssue(5, "second") } returns Result.failure(RuntimeException("nope"))
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.setOpen(false, comment = "second")
        advanceUntilIdle()

        coVerify(exactly = 0) { tracker.setIssueStatus(any(), any()) }
        assertEquals(IssueThreadPhase.Failed("nope"), h.phase())
        assertEquals(SeerrIssueStatus.OPEN, h.thread.first()!!.issue.status)
        assertEquals(0, changes)
    }

    @Test
    fun `a blank comment closes the issue with the status alone`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5))
        coEvery { tracker.setIssueStatus(5, false) } returns Result.success(Unit)
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.setOpen(false, comment = "   ")
        advanceUntilIdle()

        coVerify(exactly = 0) { tracker.commentOnIssue(any(), any()) }
        coVerify(exactly = 1) { tracker.setIssueStatus(5, false) }
        assertEquals(1, changes)
    }

    @Test
    fun `a failed command surfaces its message and keeps the comments`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5, "first"))
        coEvery { tracker.commentOnIssue(5, any()) } returns Result.failure(RuntimeException("nope"))
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.comment("second")
        advanceUntilIdle()

        assertEquals(IssueThreadPhase.Failed("nope"), h.phase())
        assertEquals("first", h.thread.first()!!.issue.comments.single().message)
        assertEquals(0, changes)
    }

    @Test
    fun `a failed command with no message falls back`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5))
        coEvery { tracker.commentOnIssue(5, any()) } returns Result.failure(RuntimeException())
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.comment("second")
        advanceUntilIdle()

        assertEquals(IssueThreadPhase.Failed("Comment failed"), h.phase())
    }

    @Test
    fun `a second command while one is in flight is dropped`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5))
        val gate = CompletableDeferred<Unit>()
        coEvery { tracker.commentOnIssue(5, any()) } coAnswers {
            gate.await()
            Result.success(Unit)
        }
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.comment("first")
        runCurrent()
        assertEquals(IssueThreadPhase.Sending, h.phase())

        h.comment("second")
        h.setOpen(false)
        runCurrent()

        gate.complete(Unit)
        advanceUntilIdle()

        coVerify(exactly = 1) { tracker.commentOnIssue(any(), any()) }
        coVerify(exactly = 0) { tracker.setIssueStatus(any(), any()) }
        assertEquals(1, changes)
    }

    @Test
    fun `a command while the comments are still loading is dropped`() = runTest {
        val gate = CompletableDeferred<Result<SeerrIssue>>()
        coEvery { tracker.getIssue(5) } coAnswers { gate.await() }
        val h = holder()

        h.open(row(5))
        runCurrent()
        assertEquals(IssueThreadPhase.Refreshing, h.phase())

        h.comment("first")
        gate.complete(Result.success(threadOf(5)))
        advanceUntilIdle()

        coVerify(exactly = 0) { tracker.commentOnIssue(any(), any()) }
    }

    @Test
    fun `an answer landing after the thread was dismissed never reopens it`() = runTest {
        val gate = CompletableDeferred<Result<SeerrIssue>>()
        coEvery { tracker.getIssue(5) } coAnswers { gate.await() }
        val h = holder()

        h.open(row(5))
        runCurrent()

        h.dismiss()
        gate.complete(Result.success(threadOf(5)))
        advanceUntilIdle()

        assertNull(h.thread.first())
    }

    @Test
    fun `an answer for the issue that was open is dropped once another is showing`() = runTest {
        val gate = CompletableDeferred<Result<SeerrIssue>>()
        coEvery { tracker.getIssue(1) } coAnswers { gate.await() }
        coEvery { tracker.getIssue(2) } returns Result.success(threadOf(2, "current"))
        val h = holder()

        h.open(row(1))
        runCurrent()
        h.open(row(2))
        advanceUntilIdle()

        assertEquals(2, h.thread.first()!!.issue.id)

        gate.complete(Result.success(threadOf(1, "stale")))
        advanceUntilIdle()

        val thread = h.thread.first()!!
        assertEquals(2, thread.issue.id)
        assertEquals(listOf("current"), thread.issue.comments.map { it.message })
        assertNull(thread.phase)
    }

    @Test
    fun `commands with no thread open do nothing`() = runTest {
        val h = holder()

        h.comment("hello")
        h.setOpen(false)
        h.retry()
        advanceUntilIdle()

        coVerify(exactly = 0) { tracker.commentOnIssue(any(), any()) }
        coVerify(exactly = 0) { tracker.setIssueStatus(any(), any()) }
        coVerify(exactly = 0) { tracker.getIssue(any()) }
        assertNull(h.thread.first())
    }

    @Test
    fun `a comment is announced before the thread re-reads`() = runTest {
        coEvery { tracker.getIssue(5) } returns Result.success(threadOf(5))
        coEvery { tracker.commentOnIssue(5, any()) } returns Result.success(Unit)
        val h = holder()
        h.open(row(5))
        advanceUntilIdle()

        h.comment("first")
        advanceUntilIdle()

        coVerifyOrder {
            tracker.commentOnIssue(5, "first")
            tracker.getIssue(5)
        }
    }
}

package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.model.seerr.IssueThread
import com.raulshma.jellyplay.core.model.seerr.IssueThreadPhase
import com.raulshma.jellyplay.core.model.seerr.SeerrIssue
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Deep module for one issue thread: the ONLY state is [thread] (null = closed)
 * and every command drives that thread's [IssueThread.phase], so the comment
 * box, the send button and the admin's close/reopen all read one lifecycle.
 *
 * Answers are tagged with the issue they were asked for: one landing after the
 * thread moved on (dismissed, or another issue opened) is dropped rather than
 * written over the new thread. One read or write runs at a time — a command
 * fired while another is in flight is dropped, not queued.
 *
 * [onChanged] fires once per successful comment or status change — the host
 * reloads the list it opened the thread from.
 *
 * Not a Koin type: each ViewModel constructs it over its own scope, the
 * [SeerrRequestStateHolder] shape.
 */
class SeerrIssueStateHolder(
    private val scope: CoroutineScope,
    private val tracker: SeerrIssueTracker,
    private val onChanged: () -> Unit = {},
) {
    private val _thread = MutableStateFlow<IssueThread?>(null)

    /** The open thread, or null when no thread is showing. */
    val thread: StateFlow<IssueThread?> = _thread.asStateFlow()

    /** Opens the thread for [issue] — the list row — and reads its comments. */
    fun open(issue: SeerrIssue) {
        _thread.value = IssueThread(issue)
        refresh()
    }

    fun dismiss() {
        _thread.value = null
    }

    /** Posts [text] as a comment on the open issue; blank text posts nothing. */
    fun comment(text: String) {
        val message = text.trim()
        if (message.isEmpty()) return
        val id = _thread.value?.issue?.id ?: return
        run(id, failure = "Comment failed") { tracker.commentOnIssue(id, message) }
    }

    /**
     * Resolves (`open = false`) or reopens the open issue — posting [comment]
     * first when it is not blank, the administrator's "Close with Comment". A
     * no-op when the issue already is in that state — the reference posts
     * nothing, and no comment, either.
     */
    fun setOpen(open: Boolean, comment: String = "") {
        val issue = _thread.value?.issue ?: return
        val wanted = if (open) SeerrIssueStatus.OPEN else SeerrIssueStatus.RESOLVED
        if (issue.status == wanted) return
        val text = comment.trim()
        run(issue.id, failure = "Update failed") {
            if (text.isEmpty()) {
                tracker.setIssueStatus(issue.id, open)
            } else {
                // One command: the comment posts first and the status change
                // rides its success — a comment that is refused leaves the
                // issue as it was.
                tracker.commentOnIssue(issue.id, text)
                    .fold(
                        onSuccess = { tracker.setIssueStatus(issue.id, open) },
                        onFailure = { Result.failure(it) },
                    )
            }
        }
    }

    /** Re-reads the open issue — the retry behind a failed thread. */
    fun retry() = refresh()

    private fun refresh() {
        val id = _thread.value?.issue?.id ?: return
        _thread.update { it?.copy(phase = IssueThreadPhase.Refreshing) }
        scope.launch {
            tracker.getIssue(id)
                .onSuccess { loaded -> write(id) { copy(issue = loaded, phase = null) } }
                .onFailure { write(id) { copy(phase = IssueThreadPhase.Failed(it.message ?: "Failed to load issue")) } }
        }
    }

    private fun run(id: Int, failure: String, command: suspend () -> Result<Unit>) {
        if (_thread.value?.phase.isBusy()) return
        _thread.update { it?.copy(phase = IssueThreadPhase.Sending) }
        scope.launch {
            command()
                .onSuccess {
                    if (_thread.value?.issue?.id == id) {
                        onChanged()
                        refresh()
                    }
                }
                .onFailure { write(id) { copy(phase = IssueThreadPhase.Failed(it.message ?: failure)) } }
        }
    }

    /** Folds [transform] into the thread only while it still shows [id]; otherwise the thread is left as it is. */
    private inline fun write(id: Int, transform: IssueThread.() -> IssueThread) {
        _thread.update { current -> if (current?.issue?.id == id) current.transform() else current }
    }
}

private fun IssueThreadPhase?.isBusy(): Boolean =
    this is IssueThreadPhase.Refreshing || this is IssueThreadPhase.Sending

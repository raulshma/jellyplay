package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.seerr.IssueModal
import com.raulshma.jellyplay.core.model.seerr.IssueSubmission
import com.raulshma.jellyplay.core.model.seerr.SeerrCurrentUser
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueTarget
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueType
import com.raulshma.jellyplay.core.model.seerr.SeerrTitleIssuesState
import com.raulshma.jellyplay.core.model.seerr.TitleReports
import com.raulshma.jellyplay.core.model.seerr.pick
import com.raulshma.jellyplay.core.model.seerr.seerrIssuesForTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The reference's issue window: its report modal and open-issue indicator each inspect at most 50 global entries. */
private const val ISSUE_WINDOW = 50

private const val FAILED_TO_LOAD = "Failed to load issues"
private const val REPORT_FAILED = "Report failed"
private const val NOT_LINKED = "Not linked to Seerr"

/**
 * Deep module for one detail page's issue surface: the report button's
 * open-issue badge and the report modal read the same [state]. [bind] names
 * the title the page reports against; the reports, the modal slot, a
 * submission and the page's own [SeerrIssueStateHolder] are everything else.
 *
 * The reports come from the reference's window — at most [ISSUE_WINDOW]
 * global issue entries filtered locally by title — read once per bound title
 * for the badge, again whenever the modal opens, and after every write.
 *
 * Not a Koin type: each ViewModel constructs it over its own scope, the
 * [SeerrRequestStateHolder] shape. [state] stays cold for the same reason the
 * request holder's snapshot does; consumers [stateIn] it on their own scope.
 */
class SeerrTitleIssues(
    private val scope: CoroutineScope,
    private val tracker: SeerrIssueTracker,
    private val seerrRepository: SeerrRepository,
) {
    /** The page's half of the state — what the thread holder below does not own. */
    private data class Core(
        val target: SeerrIssueTarget? = null,
        val viewer: SeerrCurrentUser? = null,
        val reports: TitleReports = TitleReports.Unavailable,
        val modalOpen: Boolean = false,
        val submission: IssueSubmission? = null,
        val acceptedReports: Int = 0,
    )

    private val _core = MutableStateFlow(Core())

    /** One report's thread inside the modal; a comment or a status change re-reads the title's reports. */
    val issueThread = SeerrIssueStateHolder(scope, tracker, onChanged = ::reload)

    val state: Flow<SeerrTitleIssuesState> = combine(_core, issueThread.thread) { core, thread ->
        SeerrTitleIssuesState(
            viewer = core.viewer,
            reports = core.reports,
            modal = when {
                thread != null -> IssueModal.Thread(thread)
                core.modalOpen -> IssueModal.Reports
                else -> IssueModal.Closed
            },
            submission = core.submission,
            acceptedReports = core.acceptedReports,
        )
    }.distinctUntilChanged()

    /** The state `stateIn`'d onto [scope] (idle 5 s after the last subscriber). */
    fun stateIn(scope: CoroutineScope): StateFlow<SeerrTitleIssuesState> =
        state.stateIn(scope, SharingStarted.WhileSubscribed(5_000), SeerrTitleIssuesState())

    /**
     * Names the title the page reports against and reads its reports for the
     * badge; null unbinds. The account is read once per holder — it does not
     * change under a page — and the reports are read only for an account that
     * may view them.
     */
    fun bind(target: SeerrIssueTarget?) {
        if (_core.value.target == target) return
        issueThread.dismiss()
        _core.value = Core(target = target, viewer = _core.value.viewer)
        if (target == null) return
        scope.launch {
            val viewer = _core.value.viewer
                ?: seerrRepository.currentUser.value
                ?: seerrRepository.getCurrentUser().getOrNull()
            if (_core.value.target != target) return@launch
            _core.update { it.copy(viewer = viewer) }
            reload()
        }
    }

    /** Opens the report modal and reads the title's reports fresh. */
    fun openModal() {
        if (_core.value.target == null) return
        issueThread.dismiss()
        _core.update { it.copy(modalOpen = true) }
        reload()
    }

    /** Back from a report's thread to the list; from the list, closes the modal and drops the last submission. */
    fun dismissModal() {
        if (issueThread.thread.value != null) {
            issueThread.dismiss()
            return
        }
        issueThread.dismiss()
        _core.update { it.copy(modalOpen = false, submission = null) }
    }

    /**
     * Files a report against the bound title — [season] and [episode] locate
     * an episode-level problem (0 for none). The modal stays open while the
     * report is sent and, when Seerr refuses it, with the form as typed; it
     * closes once the report is accepted.
     */
    fun report(type: SeerrIssueType, season: Int, episode: Int, message: String) {
        val target = _core.value.target ?: return
        if (_core.value.submission is IssueSubmission.Sending) return
        _core.update { it.copy(submission = IssueSubmission.Sending) }
        scope.launch {
            val mediaId = resolveMediaId(target)
            if (_core.value.target != target) return@launch
            mediaId.fold(
                onFailure = { refused(it.message ?: REPORT_FAILED) },
                onSuccess = { id ->
                    val reported = tracker.reportIssue(id, type, season, episode, message)
                    if (_core.value.target != target) return@launch
                    reported.fold(
                        onSuccess = { accepted() },
                        onFailure = { refused(it.message ?: REPORT_FAILED) },
                    )
                },
            )
        }
    }

    /**
     * Seerr's own media row for the title — the id a report is filed
     * against, never the TMDB id. The detail read creates that row for a
     * title Seerr does not track yet; one it cannot link fails the report.
     */
    private suspend fun resolveMediaId(target: SeerrIssueTarget): Result<Int> {
        val mediaId = target.kind.pick(
            movie = { seerrRepository.getMovieDetails(target.tmdbId).map { it.mediaInfo?.id } },
            tv = { seerrRepository.getTvDetails(target.tmdbId).map { it.mediaInfo?.id } },
        )
        return mediaId.fold(
            onFailure = { Result.failure(it) },
            onSuccess = { id ->
                if (id != null && id > 0) Result.success(id) else Result.failure(IllegalStateException(NOT_LINKED))
            },
        )
    }

    /**
     * Reads the title's reports. Only a first read shows loading — a refresh
     * keeps the reports on screen until the new ones land — and only an
     * account that may view issues reads at all.
     */
    private fun reload() {
        val core = _core.value
        val target = core.target ?: return
        if (core.viewer?.canViewIssues == false) return
        if (core.reports == TitleReports.Unavailable) {
            _core.update { it.copy(reports = TitleReports.Loading) }
        }
        scope.launch {
            val page = tracker.getIssues(ISSUE_WINDOW, 0, "all", "added")
            // A page that moved on while the window was read keeps its own reports.
            if (_core.value.target != target) return@launch
            _core.update {
                it.copy(
                    reports = page.fold(
                        onSuccess = { window -> TitleReports.Ready(seerrIssuesForTitle(window.items, target)) },
                        onFailure = { error -> TitleReports.Failed(error.message ?: FAILED_TO_LOAD) },
                    ),
                )
            }
        }
    }

    private fun refused(message: String) {
        _core.update { it.copy(submission = IssueSubmission.Failed(message)) }
    }

    private fun accepted() {
        _core.update {
            it.copy(modalOpen = false, submission = null, acceptedReports = it.acceptedReports + 1)
        }
        reload()
    }
}

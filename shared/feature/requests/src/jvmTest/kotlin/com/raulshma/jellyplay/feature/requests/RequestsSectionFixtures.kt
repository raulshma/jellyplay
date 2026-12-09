package com.raulshma.jellyplay.feature.requests

import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrIssueTracker
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestSupport
import com.raulshma.jellyplay.core.data.seerr.ArrDownloadHistoryReader
import com.raulshma.jellyplay.core.data.seerr.SeerrProcessingBoardLoader
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestApprover
import com.raulshma.jellyplay.core.data.seerr.SeerrRequestDelegate
import io.mockk.coEvery
import io.mockk.mockk

/**
 * The moderation seams of [RequestsViewModel] for a test that stays on the
 * request list: each relaxed, and the board loader marking nothing orphaned
 * (its `orphanedIds` rides EVERY filtered load, so a strict mock there would
 * throw mid-test). A test that drives a section takes the doubles it needs
 * off the holder and stubs them.
 */
internal class QuietSections {
    val issueTracker: SeerrIssueTracker = mockk(relaxed = true)
    val requestSupport: SeerrRequestSupport = mockk(relaxed = true)
    val requestDelegate: SeerrRequestDelegate = mockk(relaxed = true)
    val requestApprover: SeerrRequestApprover = mockk(relaxed = true)
    val boardLoader: SeerrProcessingBoardLoader = mockk()
    val historyReader: ArrDownloadHistoryReader = mockk(relaxed = true)

    init {
        coEvery { boardLoader.orphanedIds(any()) } returns emptySet()
    }
}

/** The VM over two strict repositories and the quiet [sections] doubles. */
internal fun requestsViewModel(
    seerrRepository: SeerrRepository,
    arrRepository: ArrRepository,
    sections: QuietSections = QuietSections(),
): RequestsViewModel = RequestsViewModel(
    seerrRepository = seerrRepository,
    arrRepository = arrRepository,
    issueTracker = sections.issueTracker,
    requestSupport = sections.requestSupport,
    requestDelegate = sections.requestDelegate,
    requestApprover = sections.requestApprover,
    boardLoader = sections.boardLoader,
    historyReader = sections.historyReader,
)

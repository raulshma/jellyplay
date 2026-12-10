package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.data.repository.ActiveStreamsRepository
import com.raulshma.jellyplay.core.model.LiveSession
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Active streams pill: the probe-once capability gate over
 * [ActiveStreamsRepository.refresh] (null on the first read = endpoint
 * unavailable, hide-forever for the home session; a later null is just an
 * empty tick with the verdict intact), the user-switch re-arm, and the
 * 30 s poll loop moved out of the VM. The poll tests drive an explicit
 * [CoroutineScope] over the test scheduler and cancel it in a `finally` —
 * never `advanceUntilIdle` with the gate open (the parked cadence delay
 * would keep the scheduler busy forever).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeActiveStreamsTest {

    private val repository: ActiveStreamsRepository = mockk(relaxed = true)

    private fun buildController() = HomeActiveStreamsController(repository = repository)

    private fun session(userName: String = "Kai") =
        LiveSession(userName = userName, itemName = "Film", progressPercent = 42)

    private fun stubRefresh(result: List<LiveSession>?) {
        coEvery { repository.refresh() } returns result
    }

    // ── Probe-once capability gate ───────────────────────────────────────

    @Test
    fun firstNull_hidesForeverForTheSession_singleProbe() = runTest {
        stubRefresh(null)
        val controller = buildController()

        assertTrue(controller.refresh(userId = "me").isEmpty())

        // The endpoint comes back (a plugin install lands): the probe-once
        // contract still hides — and the endpoint is never asked again this
        // home session (the short-circuit precedes the network read).
        stubRefresh(listOf(session()))
        assertTrue(controller.refresh(userId = "me").isEmpty())
        assertFalse(controller.isAvailableForSession())
        coVerify(exactly = 1) { repository.refresh() }
    }

    @Test
    fun firstEmptyList_isAvailableVerdict_laterReadsStillRetry() = runTest {
        // An empty-but-non-null first read means the endpoint answered with
        // no live sessions — available, not a probe failure.
        stubRefresh(emptyList())
        val controller = buildController()

        assertTrue(controller.refresh(userId = "me").isEmpty())
        assertTrue(controller.isAvailableForSession())

        stubRefresh(listOf(session()))
        assertEquals(1, controller.refresh(userId = "me").size)
        coVerify(exactly = 2) { repository.refresh() }
    }

    @Test
    fun success_thenLaterNull_emptyTick_verdictSurvivesAndRetries() = runTest {
        stubRefresh(listOf(session("Kai")))
        val controller = buildController()
        assertEquals(listOf("Kai"), controller.refresh(userId = "me").map { it.userName })

        // A later null (transient blip): an empty tick for THAT emission —
        // never the stale sessions kept up — and the probe verdict stays,
        // so the next tick retries the read.
        stubRefresh(null)
        assertTrue(controller.refresh(userId = "me").isEmpty())
        assertTrue(controller.isAvailableForSession())

        stubRefresh(listOf(session("Alex")))
        assertEquals(listOf("Alex"), controller.refresh(userId = "me").map { it.userName })
        coVerify(exactly = 3) { repository.refresh() }
    }

    @Test
    fun userSwitch_reArmsProbe() = runTest {
        stubRefresh(null)
        val controller = buildController()
        assertTrue(controller.refresh(userId = "me").isEmpty())
        assertFalse(controller.isAvailableForSession())

        // A different user's session is a fresh home session for this
        // controller: the probe re-arms (the identity swap underneath the
        // repository changed the answer) and the endpoint answers now.
        stubRefresh(listOf(session()))
        assertEquals(1, controller.refresh(userId = "other").size)
        assertTrue(controller.isAvailableForSession())
        coVerify(exactly = 2) { repository.refresh() }
    }

    // ── Poll (the cadence loop, moved from the VM) ───────────────────────

    @Test
    fun poll_pollsImmediately_thenEvery30s_andStopsWhenTheGateCloses() = runTest {
        stubRefresh(listOf(session()))
        val gate = MutableStateFlow(
            ActiveStreamsGate(userId = "me", online = true, foreground = true),
        )
        val emissions = mutableListOf<List<LiveSession>>()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        try {
            buildController().poll(scope, gate) { emissions.add(it) }

            // The first tick is immediate — and it is the endpoint probe.
            runCurrent()
            assertEquals(1, emissions.size)
            assertEquals(1, emissions.single().size)

            // The 30 s cadence tick.
            advanceTimeBy(30_000)
            runCurrent()
            assertEquals(2, emissions.size)

            // The gate closes (going offline / signed out / backgrounded):
            // an immediate empty emission folds the pill away, the parked
            // loop is cancelled, and the cadence stops polling for good.
            gate.value = ActiveStreamsGate(userId = "me", online = false, foreground = true)
            runCurrent()
            assertEquals(3, emissions.size)
            assertTrue(emissions.last().isEmpty())
            advanceTimeBy(30_000 * 3)
            assertEquals(3, emissions.size)
            coVerify(exactly = 2) { repository.refresh() }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun poll_closedGate_writesEmptyOnce_withoutProbing() = runTest {
        // Signed out / offline / backgrounded from the start: the loop's
        // first (and only) tick is the empty write — the endpoint is never
        // asked, so a later gate flip probes afresh from a controller that
        // never ran.
        stubRefresh(listOf(session()))
        val gate = MutableStateFlow(
            ActiveStreamsGate(userId = null, online = true, foreground = true),
        )
        val emissions = mutableListOf<List<LiveSession>>()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        try {
            buildController().poll(scope, gate) { emissions.add(it) }

            runCurrent()
            assertEquals(listOf(emptyList<LiveSession>()), emissions)
            advanceTimeBy(30_000 * 2)
            assertEquals(1, emissions.size)
            coVerify(exactly = 0) { repository.refresh() }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun poll_probeFailure_gateCloseReopen_doesNotReprobe() = runTest {
        // Hide-forever is a controller field, not a sink-emptiness read:
        // closing and reopening the gate must NOT re-probe after a failed
        // first read (the pre-extraction loop re-probed on reopen because
        // the close had emptied its sink).
        stubRefresh(null)
        val controller = buildController()
        val gate = MutableStateFlow(
            ActiveStreamsGate(userId = "me", online = true, foreground = true),
        )
        val emissions = mutableListOf<List<LiveSession>>()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        try {
            controller.poll(scope, gate) { emissions.add(it) }
            runCurrent()
            assertEquals(1, emissions.size)
            assertTrue(emissions.single().isEmpty())

            gate.value = ActiveStreamsGate(userId = "me", online = false, foreground = true)
            runCurrent()
            assertEquals(2, emissions.size)

            // The endpoint is back — but the failed probe still hides, and
            // reopening the gate never asks again.
            stubRefresh(listOf(session()))
            gate.value = ActiveStreamsGate(userId = "me", online = true, foreground = true)
            runCurrent()
            assertEquals(3, emissions.size)
            assertTrue(emissions.last().isEmpty())
            assertFalse(controller.isAvailableForSession())
            coVerify(exactly = 1) { repository.refresh() }
        } finally {
            scope.cancel()
        }
    }
}

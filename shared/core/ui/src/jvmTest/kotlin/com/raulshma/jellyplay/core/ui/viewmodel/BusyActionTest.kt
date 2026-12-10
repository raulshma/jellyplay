package com.raulshma.jellyplay.core.ui.viewmodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Pins for [runBusyAction], the ONE busy-action runner the feature ViewModels
 * route their mutations through (the busy twin of [loadInto]'s load ladder).
 * Pins what the helper OWNS: the guard sequence (start raises before the
 * action, exactly one arm fires per Result, settle runs last in the finally),
 * the guaranteed settle — success, failure, a throwing action/arm, and
 * cancellation all drop the busy flag, with a throw rethrown AFTER the settle
 * (the wedged-busy defect the runner makes unrepresentable) — and the returned
 * Result leg gate. The per-site arm/settle choreography stays pinned by the
 * feature suites.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BusyActionTest {

    /** Mirrors the UiState fields a folded ladder touches. */
    private data class FakeState(
        val items: List<String> = emptyList(),
        val isBusy: Boolean = false,
        val error: String? = null,
    )

    /** The StateFlowHandle.update / composeState idiom the ViewModels write through. */
    private class FakeScreen(initial: FakeState = FakeState()) {
        var state: FakeState = initial
            private set

        fun update(transform: (FakeState) -> FakeState) {
            state = transform(state)
        }
    }

    // ── Guard sequence ───────────────────────────────────────────────────────

    @Test
    fun start_raises_before_the_action_and_exactly_one_arm_fires_then_settle() = runTest {
        val screen = FakeScreen(FakeState(error = "stale"))
        val events = mutableListOf<String>()
        var stateAtAction: FakeState? = null

        val result = runBusyAction(
            start = {
                events += "start"
                screen.update { it.copy(isBusy = true, error = null) }
            },
            action = {
                events += "action"
                stateAtAction = screen.state
                Result.success(listOf("fresh"))
            },
            onSuccess = { items ->
                events += "onSuccess"
                screen.update { it.copy(items = items) }
            },
            onFailure = { events += "onFailure" },
            settle = { events += "settle" },
        )

        // start ran first (flag up, stale error already cleared while the
        // action was in flight), then exactly one arm, then the settle.
        assertEquals(listOf("start", "action", "onSuccess", "settle"), events)
        assertEquals(FakeState(isBusy = true), stateAtAction)
        // The action's own Result is returned AFTER its arm ran.
        assertTrue(result.isSuccess)
        assertEquals(listOf("fresh"), result.getOrNull())
    }

    @Test
    fun a_failure_result_dispatches_only_the_failure_arm_then_settle() = runTest {
        val screen = FakeScreen(FakeState(items = listOf("prior")))
        val events = mutableListOf<String>()
        val boom = RuntimeException("boom")

        val result = runBusyAction(
            start = { screen.update { it.copy(isBusy = true, error = null) } },
            action = { Result.failure<List<String>>(boom) },
            onSuccess = { events += "onSuccess" },
            onFailure = { e ->
                events += "onFailure"
                screen.update { it.copy(error = e.message) }
            },
            settle = {
                events += "settle"
                screen.update { it.copy(isBusy = false) }
            },
        )

        assertEquals(listOf("onFailure", "settle"), events)
        assertEquals("boom", screen.state.error)
        assertFalse(screen.state.isBusy)
        // The success arm never ran, so the prior payload survives the error.
        assertEquals(listOf("prior"), screen.state.items)
        assertSame(boom, result.exceptionOrNull())
    }

    @Test
    fun the_default_start_and_arms_ride_the_success_path() = runTest {
        // The sync-raise sites: the caller raised before the launch and passes
        // the default start; only the settle is declared.
        val events = mutableListOf<String>()

        val result = runBusyAction(
            action = { Result.success("done") },
            settle = { events += "settle" },
        )

        assertEquals(listOf("settle"), events)
        assertTrue(result.isSuccess)
        assertEquals("done", result.getOrNull())
    }

    // ── Guaranteed settle ────────────────────────────────────────────────────

    @Test
    fun a_throwing_action_settles_then_rethrows_the_same_exception() = runTest {
        val screen = FakeScreen()
        val events = mutableListOf<String>()
        val boom = RuntimeException("kaboom")

        val thrown = assertFailsWith<RuntimeException> {
            runBusyAction<List<String>>(
                start = {
                    events += "start"
                    screen.update { it.copy(isBusy = true) }
                },
                action = {
                    events += "action"
                    throw boom
                },
                onSuccess = { events += "onSuccess" },
                onFailure = { events += "onFailure" },
                settle = {
                    events += "settle"
                    screen.update { it.copy(isBusy = false) }
                },
            )
        }

        // No arm ran, the settle dropped the flag BEFORE the rethrow reached
        // this catch, and the very same exception instance propagated.
        assertSame(boom, thrown)
        assertEquals(listOf("start", "action", "settle"), events)
        assertFalse(screen.state.isBusy)
    }

    @Test
    fun a_throwing_arm_settles_then_rethrows() = runTest {
        val events = mutableListOf<String>()
        val boom = IllegalStateException("arm blew up")

        val thrown = assertFailsWith<IllegalStateException> {
            runBusyAction<String>(
                action = { Result.success("value") },
                onSuccess = {
                    events += "onSuccess"
                    throw boom
                },
                settle = { events += "settle" },
            )
        }

        assertSame(boom, thrown)
        assertEquals(listOf("onSuccess", "settle"), events)
    }

    // ── Cancellation transparency ────────────────────────────────────────────

    @Test
    fun a_cancelled_action_propagates_no_arm_runs_but_settle_does() = runTest {
        val screen = FakeScreen()
        val events = mutableListOf<String>()
        val actionGate = CompletableDeferred<Unit>()
        val job = launch {
            runBusyAction(
                start = {
                    events += "start"
                    screen.update { it.copy(isBusy = true) }
                },
                action = {
                    events += "action"
                    try {
                        actionGate.await()
                    } catch (e: CancellationException) {
                        events += "action-cancelled" // observable, then rethrown
                        throw e
                    }
                    Result.success(listOf("x"))
                },
                onSuccess = { events += "onSuccess" },
                onFailure = { events += "onFailure" },
                settle = {
                    events += "settle"
                    screen.update { it.copy(isBusy = false) }
                },
            )
            events += "after-runner"
        }
        runCurrent() // the runner parks inside the action

        job.cancel() // cancel while the action is in flight
        actionGate.complete(Unit)
        runCurrent()
        job.join()

        // Unlike loadInto (no settle at all), the busy runner's finally DOES
        // settle on cancellation — but no arm runs and the cancellation still
        // propagates (the post-runner continuation never executes).
        assertEquals(listOf("start", "action", "action-cancelled", "settle"), events)
        assertFalse(screen.state.isBusy)
    }
}

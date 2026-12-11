package com.raulshma.jellyplay.feature.calendar

import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Coverage for the calendar feature's one load ladder ([loadInto])
 * — the arms [UpcomingCalendarViewModel.refresh] folds onto. Pins the
 * dispatch contract the folded site relies on: start raises
 * [UpcomingCalendarLoadPhase.Loading] before the fetch and clears the
 * stale [UpcomingCalendarLoadPhase.Failed], exactly one arm fires, the
 * site's success arm is empty by declaration (items arrive through the
 * month collector), and the phase settles in ONE final update after the
 * ladder (Loading folds to Ready; a Failed minted by the failure arm
 * survives the settle). The VM-level arms (failure message, settle,
 * feature gate) are pinned by [UpcomingCalendarViewModelTest].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarLoadTest {

    /** Mirrors the calendar UiState phase the ladder touches. */
    private data class FakeCalendarState(
        val loadPhase: UpcomingCalendarLoadPhase = UpcomingCalendarLoadPhase.Ready,
    )

    private class FakeCalendarScreen(initial: FakeCalendarState = FakeCalendarState()) {
        var state: FakeCalendarState = initial
            private set

        fun update(transform: (FakeCalendarState) -> FakeCalendarState) {
            state = transform(state)
        }
    }

    /** The refresh settle fold the VM site runs after the ladder. */
    private fun FakeCalendarState.settled(): FakeCalendarState = copy(
        loadPhase = if (loadPhase is UpcomingCalendarLoadPhase.Loading) {
            UpcomingCalendarLoadPhase.Ready
        } else {
            loadPhase
        },
    )

    @Test
    fun start_raises_loading_and_clears_the_error_before_the_fetch() = runTest {
        val screen = FakeCalendarScreen(FakeCalendarState(loadPhase = UpcomingCalendarLoadPhase.Failed("old failure")))
        val events = mutableListOf<String>()
        var stateAtFetch: FakeCalendarState? = null

        loadInto(
            start = {
                events += "start"
                screen.update { it.copy(loadPhase = UpcomingCalendarLoadPhase.Loading) }
            },
            fetch = {
                events += "fetch"
                stateAtFetch = screen.state
                Result.success(Unit)
            },
            onSuccess = { events += "onSuccess" },
            onFailure = { events += "onFailure" },
        )
        screen.update { it.settled() }

        assertEquals(listOf("start", "fetch", "onSuccess"), events)
        // The previous failure is gone while the new fetch is in flight.
        assertEquals(FakeCalendarState(loadPhase = UpcomingCalendarLoadPhase.Loading), stateAtFetch)
        assertEquals(UpcomingCalendarLoadPhase.Ready, screen.state.loadPhase)
    }

    @Test
    fun failure_dispatches_only_the_failure_arm() = runTest {
        val screen = FakeCalendarScreen()
        val events = mutableListOf<String>()

        loadInto(
            start = { screen.update { it.copy(loadPhase = UpcomingCalendarLoadPhase.Loading) } },
            fetch = { Result.failure<Unit>(RuntimeException("boom")) },
            onSuccess = { events += "onSuccess" },
            onFailure = { e ->
                events += "onFailure"
                screen.update { it.copy(loadPhase = UpcomingCalendarLoadPhase.Failed(e.message.orEmpty())) }
            },
        )
        screen.update { it.settled() }

        assertEquals(listOf("onFailure"), events)
        // The failure arm's Failed survives the settle fold.
        assertEquals(UpcomingCalendarLoadPhase.Failed("boom"), screen.state.loadPhase)
    }

    @Test
    fun the_ladder_suspends_until_the_fetch_completes_and_neither_arm_runs_early() = runTest {
        val screen = FakeCalendarScreen()
        val fetchGate = CompletableDeferred<Unit>()
        val job = launch {
            loadInto(
                start = { screen.update { it.copy(loadPhase = UpcomingCalendarLoadPhase.Loading) } },
                fetch = {
                    fetchGate.await()
                    Result.success(Unit)
                },
                onSuccess = { },
                onFailure = { e -> screen.update { it.copy(loadPhase = UpcomingCalendarLoadPhase.Failed(e.message.orEmpty())) } },
            )
            screen.update { it.settled() }
        }
        runCurrent() // runs the ladder up to the parked fetch

        // In flight: Loading up, no arm has touched the state further.
        assertEquals(UpcomingCalendarLoadPhase.Loading, screen.state.loadPhase)

        fetchGate.complete(Unit)
        job.join()
        assertEquals(UpcomingCalendarLoadPhase.Ready, screen.state.loadPhase)
    }
}

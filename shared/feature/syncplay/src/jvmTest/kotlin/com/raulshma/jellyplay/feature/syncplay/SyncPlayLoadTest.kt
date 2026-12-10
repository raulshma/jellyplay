package com.raulshma.jellyplay.feature.syncplay

import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Coverage for the syncplay feature's one load ladder ([loadInto])
 * — the arms [SyncPlayViewModel.loadGroups] and
 * [SyncPlayViewModel.joinGroup] fold onto. Pins the dispatch contract the
 * folded sites rely on: start raises the in-flight phase arm (clearing any
 * shown error) before the fetch is issued, exactly one arm fires, the
 * `suspend` success arm completes before the site's final settle, and the
 * flavour start may raise the phase arm plus the join guard together. The
 * VM-level arms (groups projection, message fallbacks, auto-join) are
 * pinned by [SyncPlayViewModelTest].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncPlayLoadTest {

    /** Mirrors the [SyncPlayGroupsPhase] arms the ladders touch. */
    private sealed interface FakePhase {
        data object Loading : FakePhase
        data class Refreshing(val staleGroups: List<String>) : FakePhase
        data class Loaded(val groups: List<String>) : FakePhase
        data class Failed(val message: String?, val staleGroups: List<String> = emptyList()) : FakePhase
    }

    /** Mirrors the group-list UiState fields the ladders touch. */
    private data class FakeSyncPlayState(
        val phase: FakePhase = FakePhase.Loading,
        val isJoining: Boolean = false,
        val isInGroup: Boolean = false,
    ) {
        /** The groups the phase currently holds (Loaded/Refreshing/Failed payload). */
        val groups: List<String>
            get() = when (val p = phase) {
                is FakePhase.Loaded -> p.groups
                is FakePhase.Refreshing -> p.staleGroups
                is FakePhase.Failed -> p.staleGroups
                FakePhase.Loading -> emptyList()
            }
    }

    private class FakeSyncPlayScreen(initial: FakeSyncPlayState = FakeSyncPlayState()) {
        var state: FakeSyncPlayState = initial
            private set

        fun update(transform: (FakeSyncPlayState) -> FakeSyncPlayState) {
            state = transform(state)
        }
    }

    @Test
    fun start_raises_the_flags_and_clears_the_error_before_the_fetch() = runTest {
        val screen = FakeSyncPlayScreen(FakeSyncPlayState(phase = FakePhase.Failed("old failure", listOf("g0"))))
        val events = mutableListOf<String>()
        var stateAtFetch: FakeSyncPlayState? = null

        loadInto(
            start = {
                events += "start"
                screen.update {
                    it.copy(
                        isJoining = true,
                        phase = FakePhase.Refreshing(it.groups),
                    )
                }
            },
            fetch = {
                events += "fetch"
                stateAtFetch = screen.state
                Result.success(Unit)
            },
            onSuccess = {
                events += "onSuccess"
                screen.update { it.copy(isInGroup = true, phase = FakePhase.Loaded(it.groups)) }
            },
            onFailure = { events += "onFailure" },
        )
        screen.update { it.copy(isJoining = false) }

        assertEquals(listOf("start", "fetch", "onSuccess"), events)
        // The flavour start raised the in-flight arm (the stale error is gone
        // — the phase is Refreshing over the retained groups) and the join
        // guard while the fetch is in flight.
        assertEquals(
            FakeSyncPlayState(phase = FakePhase.Refreshing(listOf("g0")), isJoining = true),
            stateAtFetch,
        )
        // The site's ONE final update drops only the guard fact — the arm
        // already settled the phase to Loaded.
        assertEquals(
            FakeSyncPlayState(phase = FakePhase.Loaded(listOf("g0")), isInGroup = true),
            screen.state,
        )
    }

    @Test
    fun failure_dispatches_only_the_failure_arm() = runTest {
        val screen = FakeSyncPlayScreen()
        val events = mutableListOf<String>()

        loadInto(
            start = { screen.update { it.copy(phase = FakePhase.Refreshing(it.groups)) } },
            fetch = { Result.failure<Unit>(RuntimeException("boom")) },
            onSuccess = { events += "onSuccess" },
            onFailure = { e ->
                events += "onFailure"
                screen.update { it.copy(phase = FakePhase.Failed(e.message, it.groups)) }
            },
        )

        assertEquals(listOf("onFailure"), events)
        assertEquals(FakePhase.Failed("boom"), screen.state.phase)
        assertFalse(screen.state.isInGroup)
    }

    @Test
    fun the_suspend_success_arm_completes_before_the_sites_final_settle() = runTest {
        val screen = FakeSyncPlayScreen()
        val armGate = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val job = launch {
            loadInto(
                start = { screen.update { it.copy(phase = FakePhase.Refreshing(it.groups)) } },
                fetch = { Result.success(listOf("g1")) },
                onSuccess = { groups ->
                    armGate.await() // the arm's suspend follow-up (loadCurrentGroup shape)
                    events += "onSuccess"
                    screen.update { it.copy(phase = FakePhase.Loaded(groups)) }
                },
                onFailure = { events += "onFailure" },
            )
            events += "settle"
        }
        runCurrent() // the ladder parks inside the suspend success arm

        // In flight: the in-flight arm is still up (the arm has not published
        // yet), nothing settled.
        assertEquals(FakePhase.Refreshing(emptyList()), screen.state.phase)
        assertTrue(screen.state.groups.isEmpty())

        armGate.complete(Unit)
        job.join()
        assertEquals(listOf("onSuccess", "settle"), events)
        assertEquals(FakePhase.Loaded(listOf("g1")), screen.state.phase)
    }
}

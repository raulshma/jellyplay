package com.raulshma.jellyplay.feature.admin.tasks

import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.model.ScheduledTaskInfo
import com.raulshma.jellyplay.core.model.TaskExecutionInfo
import com.raulshma.jellyplay.core.model.TaskState
import com.raulshma.jellyplay.core.model.TaskTriggerInfo
import com.raulshma.jellyplay.core.network.realtime.StampedList
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Pins the scheduled-tasks screen flow (`ScheduledTasksViewModel`) — the
 * grouping pure logic is covered by ScheduledTaskGroupingTest and is not
 * duplicated here:
 *
 *  - the REST snapshot loads with `isHidden = false` and drives loading/error
 *    state; start/cancel route the task id and re-fetch to paint the new
 *    state before the next WS push;
 *  - each WS push is MERGED onto the REST snapshot by task key: WS wins for
 *    the live fields (state, progress) while the richer REST metadata
 *    (name, description, category, triggers, last-run result) survives a
 *    partial push that omits them — this is what keeps the last-run row and
 *    trigger chips from flickering off;
 *  - hidden tasks are filtered from WS pushes to match the REST fetch.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduledTasksViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var adminRepository: AdminRepository

    /** replay = 1 mirrors the production channel's shareIn(replay = 1). */
    private val wsTasksFlow = MutableSharedFlow<StampedList<ScheduledTaskInfo>>(
        replay = 1,
        extraBufferCapacity = 8,
    )

    // The merge collector unwraps the stamped snapshot's value; the stamp
    // itself does not affect the merge, so test pushes carry a fixed one.
    private fun stamped(value: List<ScheduledTaskInfo>) = StampedList(value, pushedAtMs = 123L)

    private val scanTask = ScheduledTaskInfo(
        id = "task-1",
        key = "RefreshLibrary",
        name = "Scan Media Library",
        state = TaskState.IDLE,
        triggers = listOf(TaskTriggerInfo(type = "Interval", intervalTicks = 1)),
        lastExecutionResult = TaskExecutionInfo(key = "RefreshLibrary", status = "Completed"),
        category = "Library",
        description = "Scans media folders",
    )

    @BeforeTest
    fun setUp() {
        adminRepository = mockk()
        every { adminRepository.scheduledTasks } returns wsTasksFlow
        coEvery { adminRepository.getScheduledTasks(any()) } returns Result.success(listOf(scanTask))
    }

    // ── REST load ──

    @Test
    fun `load populates the task list`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()

        assertEquals(ScheduledTasksLoadPhase.Ready, viewModel.state.loadPhase)
        assertEquals(listOf(scanTask), viewModel.state.tasks)
    }

    @Test
    fun `load failure surfaces the error`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { adminRepository.getScheduledTasks(any()) } returns
            Result.failure(RuntimeException("offline"))

        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()

        assertEquals(ScheduledTasksLoadPhase.Failed("offline"), viewModel.state.loadPhase)
        assertTrue(viewModel.state.tasks.isEmpty())
    }

    @Test
    fun `null-message load failure settles Ready over the list face`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { adminRepository.getScheduledTasks(any()) } returns
            Result.failure(RuntimeException(null as String?))

        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()

        // The former `error = null` fell through to the list face — no
        // Failed arm is minted for a null-message failure.
        assertEquals(ScheduledTasksLoadPhase.Ready, viewModel.state.loadPhase)
    }

    @Test
    fun `null-message refresh failure clears a shown failure to Ready`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { adminRepository.getScheduledTasks(any()) } returns
            Result.failure(RuntimeException("offline"))
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()
        assertEquals(ScheduledTasksLoadPhase.Failed("offline"), viewModel.state.loadPhase)

        // The former failure arm wrote `error = null`, clearing the shown
        // error to the list face.
        coEvery { adminRepository.getScheduledTasks(any()) } returns
            Result.failure(RuntimeException(null as String?))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(ScheduledTasksLoadPhase.Ready, viewModel.state.loadPhase)
    }

    @Test
    fun `refresh settles back to Ready`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(ScheduledTasksLoadPhase.Ready, viewModel.state.loadPhase)
        assertEquals(listOf(scanTask), viewModel.state.tasks)
    }

    @Test
    fun `refresh failure surfaces Failed over the retained list`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()
        coEvery { adminRepository.getScheduledTasks(any()) } returns
            Result.failure(RuntimeException("offline"))

        viewModel.refresh()
        advanceUntilIdle()

        // The former failure arm set error over the visible list (the
        // ErrorScreen replaced it); the status slot beside the retained
        // tasks now carries Failed.
        assertEquals(ScheduledTasksLoadPhase.Failed("offline"), viewModel.state.loadPhase)
        assertEquals(listOf(scanTask), viewModel.state.tasks)
    }

    @Test
    fun `refresh is fire-and-forget - Refreshing settles before the fetch lands (declared)`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = ScheduledTasksViewModel(adminRepository)
            advanceUntilIdle()

            // Park the refresh fetch mid-flight.
            val gate = CompletableDeferred<Result<List<ScheduledTaskInfo>>>()
            coEvery { adminRepository.getScheduledTasks(any()) } coAnswers { gate.await() }

            viewModel.refresh()
            runCurrent()

            // DECLARED timing preserved verbatim (ScheduledTasksLoadPhase
            // KDoc): refresh() launches the fetch fire-and-forget and the
            // phase settles back to Ready BEFORE the fetch lands — the
            // former isRefreshing=false right after the fetchTasks() call.
            assertEquals(ScheduledTasksLoadPhase.Ready, viewModel.state.loadPhase)

            val renamed = scanTask.copy(name = "Renamed scan")
            gate.complete(Result.success(listOf(renamed)))
            advanceUntilIdle()

            assertEquals(listOf(renamed), viewModel.state.tasks)
            assertEquals(ScheduledTasksLoadPhase.Ready, viewModel.state.loadPhase)
        }

    @Test
    fun `a successful refetch does not clear a shown failure`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { adminRepository.getScheduledTasks(any()) } returns
            Result.failure(RuntimeException("offline"))
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()
        assertEquals(ScheduledTasksLoadPhase.Failed("offline"), viewModel.state.loadPhase)

        // startTask's follow-up fetchTasks() success lands the list but —
        // exactly as the former writes did — never clears the shown error.
        coEvery { adminRepository.getScheduledTasks(any()) } returns Result.success(listOf(scanTask))
        coEvery { adminRepository.startTask("task-1") } returns Result.success(Unit)
        viewModel.startTask("task-1")
        advanceUntilIdle()

        assertEquals(listOf(scanTask), viewModel.state.tasks)
        assertEquals(ScheduledTasksLoadPhase.Failed("offline"), viewModel.state.loadPhase)
    }

    // ── start / stop routing ──

    @Test
    fun `startTask routes the id and re-fetches to paint the new state`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()
        coEvery { adminRepository.startTask("task-1") } returns Result.success(Unit)

        viewModel.startTask("task-1")
        advanceUntilIdle()

        coVerify(exactly = 1) { adminRepository.startTask("task-1") }
        // init load + the immediate refresh after start.
        coVerify(exactly = 2) { adminRepository.getScheduledTasks(any()) }
    }

    @Test
    fun `cancelTask routes the id and re-fetches`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()
        coEvery { adminRepository.cancelTask("task-1") } returns Result.success(Unit)

        viewModel.cancelTask("task-1")
        advanceUntilIdle()

        coVerify(exactly = 1) { adminRepository.cancelTask("task-1") }
        coVerify(exactly = 2) { adminRepository.getScheduledTasks(any()) }
    }

    // ── WS merge ──

    @Test
    fun `WS push overlays live fields but keeps richer REST metadata`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()

        // A partial push: live fields present, descriptive fields blank/null.
        val partial = scanTask.copy(
            name = "",
            state = TaskState.RUNNING,
            currentProgressPercentage = 42.0,
            triggers = emptyList(),
            lastExecutionResult = null,
            description = null,
            category = null,
        )
        wsTasksFlow.tryEmit(stamped(listOf(partial)))
        advanceUntilIdle()

        val merged = viewModel.state.tasks.single()
        // The WS merge writes the task list only — the status slot is untouched.
        assertEquals(ScheduledTasksLoadPhase.Ready, viewModel.state.loadPhase)
        assertEquals(TaskState.RUNNING, merged.state)
        assertEquals(42.0, merged.currentProgressPercentage)
        assertEquals("Scan Media Library", merged.name)
        assertEquals(scanTask.triggers, merged.triggers)
        assertNotNull(merged.lastExecutionResult)
        assertEquals("Completed", merged.lastExecutionResult?.status)
        assertEquals("Scans media folders", merged.description)
        assertEquals("Library", merged.category)
    }

    @Test
    fun `WS push values win over the REST snapshot when both are present`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()

        val pushed = scanTask.copy(
            name = "Scan Media Library (renamed)",
            description = "New description",
            currentProgressPercentage = 10.0,
        )
        wsTasksFlow.tryEmit(stamped(listOf(pushed)))
        advanceUntilIdle()

        val merged = viewModel.state.tasks.single()
        assertEquals("Scan Media Library (renamed)", merged.name)
        assertEquals("New description", merged.description)
    }

    @Test
    fun `WS push filters hidden tasks and admits unknown ones`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ScheduledTasksViewModel(adminRepository)
        advanceUntilIdle()

        val hidden = ScheduledTaskInfo(
            id = "task-2",
            key = "SecretCleanup",
            name = "Secret Cleanup",
            state = TaskState.RUNNING,
            isHidden = true,
        )
        val fresh = ScheduledTaskInfo(id = "task-3", key = "OptimizeDatabase", name = "Optimize Database")
        wsTasksFlow.tryEmit(stamped(listOf(hidden, fresh)))
        advanceUntilIdle()

        // Hidden excluded to match the REST isHidden=false fetch; the unknown
        // task passes through as-is.
        assertEquals(listOf("OptimizeDatabase"), viewModel.state.tasks.map { it.key })
    }
}

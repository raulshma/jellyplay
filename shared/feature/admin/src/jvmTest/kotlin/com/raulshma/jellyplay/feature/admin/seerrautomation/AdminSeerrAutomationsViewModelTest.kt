package com.raulshma.jellyplay.feature.admin.seerrautomation

import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrAuditEntry
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrAutomationsRoutes
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.Rule

/**
 * Pins the Seerr automations ladders (`AdminSeerrAutomationsViewModel`),
 * folded onto the shared `loadInto` ladder with the former
 * `getOrNull()` writes preserved per arm: a failure publishes the same
 * clearing settle the old single update did (empty audit / null summary)
 * and drops the loading flag, and `importUsers` still falls through to
 * the nested `refreshAudit()` on either outcome.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminSeerrAutomationsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var routes: JellyPlaySeerrAutomationsRoutes

    private val row = JellyPlaySeerrAuditEntry(jellyfinUserId = "u-1", jellyfinUsername = "alice")

    @BeforeTest
    fun setUp() {
        routes = mockk(relaxed = true)
    }

    private fun TestScope.viewModel(): AdminSeerrAutomationsViewModel {
        coEvery { routes.getSeerrPermissionAudit() } returns Result.success(listOf(row))
        return AdminSeerrAutomationsViewModel(routes).also { advanceUntilIdle() }
    }

    @Test
    fun `init loads the audit rows and settles loading`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()

        assertEquals(listOf(row), viewModel.state.value.audit)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun `refreshAudit failure clears the audit and settles loading`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel()
        coEvery { routes.getSeerrPermissionAudit() } returns
            Result.failure(RuntimeException("plugin offline"))

        viewModel.refreshAudit()
        advanceUntilIdle()

        assertEquals(emptyList(), viewModel.state.value.audit)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun `importUsers success publishes the tally and re-runs the audit`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { routes.importSeerrUsers() } returns Result.success(3)
        val viewModel = viewModel()

        viewModel.importUsers()
        advanceUntilIdle()

        assertEquals("import:3", viewModel.state.value.lastRunSummary)
        assertEquals(listOf(row), viewModel.state.value.audit)
        assertFalse(viewModel.state.value.loading)
        // The init audit plus the import's nested refreshAudit().
        coVerify(exactly = 2) { routes.getSeerrPermissionAudit() }
    }

    @Test
    fun `importUsers failure clears the summary and still re-runs the audit`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { routes.importSeerrUsers() } returns Result.success(2)
        val viewModel = viewModel()
        viewModel.importUsers()
        advanceUntilIdle()
        assertEquals("import:2", viewModel.state.value.lastRunSummary)

        coEvery { routes.importSeerrUsers() } returns Result.failure(RuntimeException("boom"))
        viewModel.importUsers()
        advanceUntilIdle()

        assertNull(viewModel.state.value.lastRunSummary)
        assertFalse(viewModel.state.value.loading)
        // init + one nested refresh per import, failure included.
        coVerify(exactly = 3) { routes.getSeerrPermissionAudit() }
    }

    @Test
    fun `syncWatchlist publishes the tally and a failure clears it`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { routes.syncSeerrWatchlist() } returns Result.success(2 to 1)
        val viewModel = viewModel()

        viewModel.syncWatchlist()
        advanceUntilIdle()
        assertEquals("sync:2/1", viewModel.state.value.lastRunSummary)
        assertFalse(viewModel.state.value.loading)

        coEvery { routes.syncSeerrWatchlist() } returns Result.failure(RuntimeException("boom"))
        viewModel.syncWatchlist()
        advanceUntilIdle()
        assertNull(viewModel.state.value.lastRunSummary)
        assertFalse(viewModel.state.value.loading)
    }
}

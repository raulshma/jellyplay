package com.raulshma.jellyplay.feature.admin.backups

import com.raulshma.jellyplay.core.data.repository.AdminBackupRepository
import com.raulshma.jellyplay.core.data.repository.AdminBackupsSnapshot
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.model.BackupComponentOptions
import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.model.ServerBackup
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Pins the backups screen flow (`AdminBackupsViewModel`) — the list ladder
 * and, chiefly, the restore state machine (fire → poll → recover):
 *
 *  - the snapshot ladder drives loading/error state and carries the
 *    server-version gate (`supportsBackups = false` hides the feature);
 *  - a create refreshes the list (create is synchronous: the response IS the
 *    manifest);
 *  - restore is fire-and-forget 204: the VM flips to Restoring, polls the
 *    health probe (`probeServer` → `GET /System/Info/Public`) against the
 *    current server's address until it answers, re-establishes the session
 *    through `restoreSession()`, refreshes the list, and settles back to
 *    Idle with the one-shot success flag; a fire failure or poll timeout
 *    lands back in Idle with the failure surfaced and never calls
 *    restoreSession.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminBackupsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var backupRepository: AdminBackupRepository
    private lateinit var authRepository: AuthRepository

    private val backup = ServerBackup(
        backupEngineVersion = "1.0.0.0",
        dateCreated = "2026-09-28T10:15:00Z",
        options = BackupComponentOptions(metadata = true, database = true),
        path = "/backups/jf.zip",
        serverVersion = "10.11.2",
    )

    private val serverAddress = "http://server.example:8096"

    @BeforeTest
    fun setUp() {
        backupRepository = mockk()
        authRepository = mockk()
        every { authRepository.currentServer } returns
            MutableStateFlow(ServerInfo(id = "server-1", name = "Jelly", address = serverAddress))
        coEvery { authRepository.restoreSession() } returns Result.success(Unit)
        coEvery { backupRepository.getBackupsSnapshot() } returns
            Result.success(AdminBackupsSnapshot(backups = listOf(backup)))
    }

    // ── List ladder ──

    @Test
    fun `load populates the backups list`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()

        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertTrue(viewModel.state.value.isSupported)
        assertEquals(listOf(backup), viewModel.state.value.backups)
    }

    @Test
    fun `a feature-hidden snapshot leaves the error clear and hides the feature`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { backupRepository.getBackupsSnapshot() } returns
            Result.success(AdminBackupsSnapshot(backups = emptyList(), supportsBackups = false))

        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()

        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertFalse(viewModel.state.value.isSupported)
    }

    @Test
    fun `load failure surfaces the error`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { backupRepository.getBackupsSnapshot() } returns
            Result.failure(RuntimeException("offline"))

        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()

        assertEquals(AdminBackupsLoadPhase.Failed("offline"), viewModel.state.value.loadPhase)
    }

    @Test
    fun `refresh raises Refreshing only from Ready`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)

        // From Ready: Refreshing stands for the whole gated flight.
        val readyGate = CompletableDeferred<Result<AdminBackupsSnapshot>>()
        coEvery { backupRepository.getBackupsSnapshot() } coAnswers { readyGate.await() }
        viewModel.refresh()
        runCurrent()
        assertEquals(AdminBackupsLoadPhase.Refreshing, viewModel.state.value.loadPhase)
        readyGate.complete(Result.success(AdminBackupsSnapshot(backups = listOf(backup))))
        advanceUntilIdle()
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)

        // From Failed: no Refreshing raise — the error face stands for the
        // flight (the Devices fold).
        coEvery { backupRepository.getBackupsSnapshot() } returns
            Result.failure(RuntimeException("offline"))
        viewModel.loadBackups()
        advanceUntilIdle()
        assertEquals(AdminBackupsLoadPhase.Failed("offline"), viewModel.state.value.loadPhase)

        val failedGate = CompletableDeferred<Result<AdminBackupsSnapshot>>()
        coEvery { backupRepository.getBackupsSnapshot() } coAnswers { failedGate.await() }
        viewModel.refresh()
        runCurrent()
        assertEquals(AdminBackupsLoadPhase.Failed("offline"), viewModel.state.value.loadPhase)
        failedGate.complete(Result.success(AdminBackupsSnapshot(backups = listOf(backup))))
        advanceUntilIdle()
        // The shared fetch's success never clears the shown failure.
        assertEquals(AdminBackupsLoadPhase.Failed("offline"), viewModel.state.value.loadPhase)
    }

    @Test
    fun `null-message refresh failure settles Ready and mints no Failed`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()

        coEvery { backupRepository.getBackupsSnapshot() } returns
            Result.failure(RuntimeException(null as String?))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
    }

    @Test
    fun `create start clears a shown failure in flight via errorCleared`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { backupRepository.getBackupsSnapshot() } returns
            Result.failure(RuntimeException("offline"))
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        assertEquals(AdminBackupsLoadPhase.Failed("offline"), viewModel.state.value.loadPhase)

        // Park the create mid-flight: the start fold has already cleared
        // Failed to Ready while isCreating stands.
        val gate = CompletableDeferred<Result<ServerBackup>>()
        coEvery { backupRepository.createBackup(any()) } coAnswers { gate.await() }
        viewModel.createBackup(BackupComponentOptions(metadata = true, database = true))
        runCurrent()

        assertTrue(viewModel.state.value.isCreating)
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)

        coEvery { backupRepository.getBackupsSnapshot() } returns
            Result.success(AdminBackupsSnapshot(backups = listOf(backup)))
        gate.complete(Result.success(backup))
        advanceUntilIdle()
        assertFalse(viewModel.state.value.isCreating)
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
    }

    @Test
    fun `createBackup refreshes the list after the manifest lands`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.createBackup(any()) } returns
            Result.success(backup.copy(path = "/backups/new.zip"))

        viewModel.createBackup(
            BackupComponentOptions(metadata = true, trickplay = false, subtitles = true, database = true),
        )
        advanceUntilIdle()

        coVerify(exactly = 1) {
            backupRepository.createBackup(
                BackupComponentOptions(metadata = true, trickplay = false, subtitles = true, database = true),
            )
        }
        // init load + the post-create refresh.
        coVerify(exactly = 2) { backupRepository.getBackupsSnapshot() }
        assertFalse(viewModel.state.value.isCreating)
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
    }

    // ── Restore state machine (fire → poll → recover) ──

    @Test
    fun `restore stays in Restoring while the probe fails and recovers through restoreSession`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.restoreBackup("jf.zip") } returns Result.success(Unit)
        // Down: the restart window. Then the server answers again.
        coEvery { authRepository.probeServer(serverAddress) } returnsMany
            listOf(
                Result.failure(RuntimeException("down")),
                Result.failure(RuntimeException("still down")),
                Result.success(ServerInfo(id = "server-1", name = "Jelly", address = serverAddress)),
            )

        viewModel.restoreBackup("jf.zip")
        // Mid-poll: the 3 s probe interval has only run its first (failing) probe.
        advanceTimeBy(4_000)
        assertEquals(RestorePhase.Restoring, viewModel.state.value.restorePhase)

        advanceUntilIdle()

        // Exactly three probes against the current server's address — the
        // health-probe reachability check, never the authed client.
        coVerify(exactly = 3) { authRepository.probeServer(serverAddress) }
        coVerify(exactly = 1) { authRepository.restoreSession() }
        // The list refreshed after the reconnect (init load + post-restore).
        coVerify(exactly = 2) { backupRepository.getBackupsSnapshot() }
        // The success feedback is the phase's terminal variant — not a
        // Boolean beside it (v0.11.10 cohort: `Restoring && restoreComplete`
        // is unrepresentable now).
        assertEquals(RestorePhase.Complete, viewModel.state.value.restorePhase)
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
    }

    @Test
    fun `a failed restore fire returns to Idle with the error and never probes`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.restoreBackup("jf.zip") } returns
            Result.failure(RuntimeException("denied"))

        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()

        assertEquals(RestorePhase.Idle, viewModel.state.value.restorePhase)
        assertEquals(AdminBackupsLoadPhase.Failed("denied"), viewModel.state.value.loadPhase)
        coVerify(exactly = 0) { authRepository.probeServer(any()) }
        coVerify(exactly = 0) { authRepository.restoreSession() }
    }

    @Test
    fun `a poll timeout gives up with the error and skips the reconnection`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.restoreBackup("jf.zip") } returns Result.success(Unit)
        coEvery { authRepository.probeServer(serverAddress) } returns
            Result.failure(RuntimeException("down forever"))

        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()

        coVerify(exactly = 60) { authRepository.probeServer(serverAddress) }
        coVerify(exactly = 0) { authRepository.restoreSession() }
        // The unreachable-server feedback is the phase's terminal variant —
        // the screen localizes it; the VM carries no user-facing text.
        assertEquals(RestorePhase.ServerUnreachable, viewModel.state.value.restorePhase)
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
    }

    @Test
    fun `a restore in flight refuses a second fire`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.restoreBackup(any()) } returns Result.success(Unit)
        coEvery { authRepository.probeServer(serverAddress) } returns
            Result.failure(RuntimeException("down"))

        viewModel.restoreBackup("jf.zip")
        advanceTimeBy(4_000)
        assertEquals(RestorePhase.Restoring, viewModel.state.value.restorePhase)

        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRepository.restoreBackup(any()) }
    }

    @Test
    fun `a list reload after the poll timeout clears the unreachable outcome`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.restoreBackup(any()) } returns Result.success(Unit)
        coEvery { authRepository.probeServer(serverAddress) } returns
            Result.failure(RuntimeException("down forever"))

        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()
        assertEquals(RestorePhase.ServerUnreachable, viewModel.state.value.restorePhase)

        // The error screen's retry is this ladder — a successful reload must
        // hand the UI back, not leave the unreachable message owning it.
        viewModel.loadBackups()
        advanceUntilIdle()

        assertEquals(RestorePhase.Idle, viewModel.state.value.restorePhase)
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertTrue(viewModel.state.value.isSupported)
    }

    @Test
    fun `a restore restart from the unreachable outcome is admitted and clears it`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.restoreBackup(any()) } returns Result.success(Unit)
        // First ladder: the server never answers — the 60-probe budget
        // exhausts into the unreachable outcome.
        coEvery { authRepository.probeServer(serverAddress) } returns
            Result.failure(RuntimeException("down forever"))

        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()
        assertEquals(RestorePhase.ServerUnreachable, viewModel.state.value.restorePhase)

        // The user fixes the server and re-fires: the outcome phase must not
        // gate re-entry (legacy: the phase sat at Idle with the flag beside
        // it, so the Idle guard admitted this — the phase variant keeps it).
        coEvery { authRepository.probeServer(serverAddress) } returns
            Result.success(ServerInfo(id = "server-1", name = "Jelly", address = serverAddress))
        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()

        coVerify(exactly = 2) { backupRepository.restoreBackup(any()) }
        assertEquals(RestorePhase.Complete, viewModel.state.value.restorePhase)
    }

    @Test
    fun `the Complete outcome survives a list reload until the next restore`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.restoreBackup(any()) } returns Result.success(Unit)
        coEvery { authRepository.probeServer(serverAddress) } returns
            Result.success(ServerInfo(id = "server-1", name = "Jelly", address = serverAddress))

        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()
        assertEquals(RestorePhase.Complete, viewModel.state.value.restorePhase)

        // A plain list reload (pull-to-refresh path) leaves the success
        // banner standing — legacy `restoreComplete` behavior.
        viewModel.loadBackups()
        advanceUntilIdle()
        assertEquals(RestorePhase.Complete, viewModel.state.value.restorePhase)
    }

    @Test
    fun `a reload in flight clears ServerUnreachable at its start but keeps Complete standing`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = AdminBackupsViewModel(backupRepository, authRepository)
        advanceUntilIdle()
        coEvery { backupRepository.restoreBackup(any()) } returns Result.success(Unit)

        // ServerUnreachable leg: the poll budget exhausts.
        coEvery { authRepository.probeServer(serverAddress) } returns
            Result.failure(RuntimeException("down forever"))
        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()
        assertEquals(RestorePhase.ServerUnreachable, viewModel.state.value.restorePhase)

        // Gated reload: the load START fold clears the unreachable outcome
        // while the reload is still in flight, not only at its settle.
        val unreachableGate = CompletableDeferred<Result<AdminBackupsSnapshot>>()
        coEvery { backupRepository.getBackupsSnapshot() } coAnswers { unreachableGate.await() }
        viewModel.loadBackups()
        advanceUntilIdle()
        assertEquals(AdminBackupsLoadPhase.Loading, viewModel.state.value.loadPhase)
        assertEquals(RestorePhase.Idle, viewModel.state.value.restorePhase, "the load start clears ServerUnreachable immediately")

        unreachableGate.complete(Result.success(AdminBackupsSnapshot(backups = listOf(backup))))
        advanceUntilIdle()
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertEquals(RestorePhase.Idle, viewModel.state.value.restorePhase)

        // Complete leg: a successful restore, then a gated reload keeps
        // the success phase standing for the whole flight.
        coEvery { authRepository.probeServer(serverAddress) } returns
            Result.success(ServerInfo(id = "server-1", name = "Jelly", address = serverAddress))
        coEvery { backupRepository.getBackupsSnapshot() } returns
            Result.success(AdminBackupsSnapshot(backups = listOf(backup)))
        viewModel.restoreBackup("jf.zip")
        advanceUntilIdle()
        assertEquals(RestorePhase.Complete, viewModel.state.value.restorePhase)

        val completeGate = CompletableDeferred<Result<AdminBackupsSnapshot>>()
        coEvery { backupRepository.getBackupsSnapshot() } coAnswers { completeGate.await() }
        viewModel.loadBackups()
        advanceUntilIdle()
        assertEquals(AdminBackupsLoadPhase.Loading, viewModel.state.value.loadPhase)
        assertEquals(RestorePhase.Complete, viewModel.state.value.restorePhase, "Complete deliberately survives the reload flight")

        completeGate.complete(Result.success(AdminBackupsSnapshot(backups = listOf(backup))))
        advanceUntilIdle()
        assertEquals(AdminBackupsLoadPhase.Ready, viewModel.state.value.loadPhase)
        assertEquals(RestorePhase.Complete, viewModel.state.value.restorePhase)
    }
}

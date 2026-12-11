package com.raulshma.jellyplay.feature.admin.users

import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.model.ManagedUser
import com.raulshma.jellyplay.core.model.ManagedUserPolicy
import com.raulshma.jellyplay.core.model.UsersOverview
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.BeforeTest
import kotlin.test.Test
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class UsersViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var adminRepository: AdminRepository

    private val admin = ManagedUser(id = "u-admin", name = "Alice", policy = ManagedUserPolicy(isAdministrator = true))
    private val regular = ManagedUser(id = "u-reg", name = "Cara", policy = ManagedUserPolicy(isAdministrator = false))

    @BeforeTest
    fun setUp() {
        adminRepository = mockk(relaxed = true)
    }

    private fun overview(users: List<ManagedUser>, currentId: String? = "u-admin", adminCount: Int = 1) =
        UsersOverview(users = users, currentUserId = currentId, adminCount = adminCount)

    /** The Loaded payload, or fails the test if the phase is anything else. */
    private fun UsersViewModel.loaded(): UsersLoadPhase.Loaded =
        state.loadPhase as UsersLoadPhase.Loaded

    @Test
    fun `load maps overview into state`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.success(overview(listOf(admin, regular), currentId = "u-admin", adminCount = 1))

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()

        assertEquals(listOf(admin, regular), viewModel.loaded().users)
        assertEquals("u-admin", viewModel.loaded().currentUserId)
        assertEquals(1, viewModel.loaded().adminCount)
    }

    @Test
    fun `createUser reloads and closes dialog`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns Result.success(overview(emptyList(), "me", 0))
        coEvery { adminRepository.createUser(any(), any()) } returns Result.success(admin)

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()
        viewModel.showCreateDialog()
        assertTrue(viewModel.state.showCreateDialog)

        viewModel.createUser("Alice", null)
        advanceUntilIdle()

        coVerify { adminRepository.createUser("Alice", null) }
        assertTrue(!viewModel.state.showCreateDialog)
    }

    @Test
    fun `deleteUser reloads and closes dialog`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.success(overview(listOf(admin, regular), "me", 1))
        coEvery { adminRepository.deleteUser(any()) } returns Result.success(Unit)

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()
        viewModel.showDeleteDialog(regular)
        assertTrue(viewModel.deleteConfirmation.isPending)

        viewModel.deleteUser()
        advanceUntilIdle()

        coVerify { adminRepository.deleteUser("u-reg") }
        assertTrue(!viewModel.deleteConfirmation.isPending)
        assertNull(viewModel.deleteConfirmation.item)
    }

    @Test
    fun `load failure surfaces error`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns Result.failure(RuntimeException("boom"))

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()

        assertEquals(UsersLoadPhase.Failed("boom"), viewModel.state.loadPhase)
    }

    @Test
    fun `refresh raises Refreshing over the stale payload while in flight`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.success(overview(listOf(admin, regular), "u-admin", 1))
        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()

        val gate = CompletableDeferred<Result<UsersOverview>>()
        coEvery { adminRepository.getUsersOverview() } coAnswers { gate.await() }
        viewModel.refresh()
        runCurrent()

        assertEquals(
            UsersLoadPhase.Refreshing(listOf(admin, regular), "u-admin", 1),
            viewModel.state.loadPhase,
        )

        gate.complete(Result.success(overview(listOf(admin), "u-admin", 1)))
        advanceUntilIdle()
        assertEquals(listOf(admin), viewModel.loaded().users)
    }

    @Test
    fun `refresh failure from Loaded settles Failed carrying the stale triple behind the error face`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.success(overview(listOf(admin, regular), "u-admin", 1))
        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()

        coEvery { adminRepository.getUsersOverview() } returns Result.failure(RuntimeException("offline"))
        viewModel.refresh()
        advanceUntilIdle()

        // The former failure arm set error + cleared both flags: the
        // full-screen error replaced the list in view — but HEAD retained
        // the payload fields behind it, so the Failed arm now carries the
        // stale triple (unrendered under the error face).
        assertEquals(
            UsersLoadPhase.Failed("offline", listOf(admin, regular), "u-admin", 1),
            viewModel.state.loadPhase,
        )
    }

    @Test
    fun `refresh from Failed keeps the error face during the refresh, then settles`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns Result.failure(RuntimeException("boom"))
        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()
        assertEquals(UsersLoadPhase.Failed("boom"), viewModel.state.loadPhase)

        val gate = CompletableDeferred<Result<UsersOverview>>()
        coEvery { adminRepository.getUsersOverview() } coAnswers { gate.await() }
        viewModel.refresh()
        runCurrent()

        // Faithful encoding (UsersLoadPhase KDoc): a refresh NEVER raised a
        // phase over a shown error — the ErrorScreen kept replacing the
        // list for the whole refresh, exactly as the former start-arm no-op
        // behaved. No behaviour delta.
        assertEquals(UsersLoadPhase.Failed("boom"), viewModel.state.loadPhase)

        gate.complete(Result.success(overview(listOf(admin), "u-admin", 1)))
        advanceUntilIdle()
        assertEquals(listOf(admin), viewModel.loaded().users)
    }

    @Test
    fun `refresh failure from Failed settles Failed with the new message`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns Result.failure(RuntimeException("boom"))
        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()

        coEvery { adminRepository.getUsersOverview() } returns Result.failure(RuntimeException("still offline"))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(UsersLoadPhase.Failed("still offline"), viewModel.state.loadPhase)
    }

    @Test
    fun `null-message load failure settles Loaded over the retained payload`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.failure(RuntimeException(null as String?))

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()

        // The former `error = null` fell through to the content face — no
        // Failed arm is minted for a null-message failure.
        assertEquals(UsersLoadPhase.Loaded(emptyList(), null, 0), viewModel.state.loadPhase)
    }

    @Test
    fun `null-message refresh failure settles Loaded over the stale payload`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.success(overview(listOf(admin, regular), "u-admin", 1))
        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()

        coEvery { adminRepository.getUsersOverview() } returns
            Result.failure(RuntimeException(null as String?))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            UsersLoadPhase.Loaded(listOf(admin, regular), "u-admin", 1),
            viewModel.state.loadPhase,
        )
    }

    @Test
    fun `triple failure chain - null-message refresh failure from Failed settles Loaded over the retained stale`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.success(overview(listOf(admin, regular), "u-admin", 1))
        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()

        // Loaded → Failed(msg1, stale): HEAD set `error` and left the
        // retained payload fields standing behind the error face.
        coEvery { adminRepository.getUsersOverview() } returns Result.failure(RuntimeException("offline"))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(
            UsersLoadPhase.Failed("offline", listOf(admin, regular), "u-admin", 1),
            viewModel.state.loadPhase,
        )

        // Failed(stale) → refresh fails with NO message → Loaded(stale):
        // HEAD's `error = null` fell through the error rung to the content
        // face over the retained list (the payload the Failed arm carried).
        coEvery { adminRepository.getUsersOverview() } returns
            Result.failure(RuntimeException(null as String?))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(
            UsersLoadPhase.Loaded(listOf(admin, regular), "u-admin", 1),
            viewModel.state.loadPhase,
        )
    }

    @Test
    fun `verb failure during a cold Loading keeps Loading and strands no error`() = runTest {
        // Park the init load in flight so the phase is Loading when the
        // create verb fails (verbFailurePhase's Loading arm).
        val gate = CompletableDeferred<Result<UsersOverview>>()
        coEvery { adminRepository.getUsersOverview() } coAnswers { gate.await() }
        coEvery { adminRepository.createUser(any(), any()) } returns
            Result.failure(RuntimeException("name taken"))

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()
        assertEquals(UsersLoadPhase.Loading, viewModel.state.loadPhase)

        viewModel.createUser("Alice", null)
        advanceUntilIdle()

        // The former parked error sat invisible under the spinner and the
        // in-flight load's settle overwrote it — Loading keeps its phase,
        // so no error face is stranded over the cold load.
        assertEquals(UsersLoadPhase.Loading, viewModel.state.loadPhase)

        gate.complete(Result.success(overview(listOf(admin), "u-admin", 1)))
        advanceUntilIdle()
        assertEquals(listOf(admin), viewModel.loaded().users)
    }

    @Test
    fun `createUser failure keeps dialog open and sets error`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns Result.success(overview(emptyList(), "me", 0))
        coEvery { adminRepository.createUser(any(), any()) } returns Result.failure(RuntimeException("name taken"))

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()
        viewModel.showCreateDialog()

        viewModel.createUser("Alice", null)
        advanceUntilIdle()

        // dialog stays open so user can adjust/retry
        assertTrue(viewModel.state.showCreateDialog)
        // The verb failure rides over the payload the Loaded face held
        // (HEAD's `error =` write left the retained fields standing).
        assertEquals(
            UsersLoadPhase.Failed("name taken", emptyList(), "me", 0),
            viewModel.state.loadPhase,
        )
        // must NOT reload on failure
        coVerify(exactly = 1) { adminRepository.getUsersOverview() } // only the initial load
    }

    @Test
    fun `dismiss during an in-flight delete retains the pending user`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.success(overview(listOf(admin, regular), "me", 1))
        // Park the delete mid-flight so isDeleting stays raised.
        val gate = CompletableDeferred<Unit>()
        coEvery { adminRepository.deleteUser("u-reg") } coAnswers { gate.await(); Result.success(Unit) }

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()
        viewModel.showDeleteDialog(regular)
        viewModel.deleteUser()
        runCurrent() // run the launch until it suspends on the gate
        assertTrue(viewModel.state.isDeleting)

        viewModel.dismissDeleteDialog()

        // The machine refuses a dismiss while in flight — the dialog stays open.
        assertEquals(regular, viewModel.deleteConfirmation.item)
        assertTrue(viewModel.deleteConfirmation.isPending)

        gate.complete(Unit)
        advanceUntilIdle()
        // Settle arm: success-only clear — the delete succeeded, dialog closed.
        assertNull(viewModel.deleteConfirmation.item)
        assertFalse(viewModel.deleteConfirmation.isPending)
    }

    @Test
    fun `a second confirm while a delete is in flight is refused`() = runTest {
        coEvery { adminRepository.getUsersOverview() } returns
            Result.success(overview(listOf(admin, regular), "me", 1))
        val gate = CompletableDeferred<Unit>()
        coEvery { adminRepository.deleteUser("u-reg") } coAnswers { gate.await(); Result.success(Unit) }

        val viewModel = UsersViewModel(adminRepository)
        advanceUntilIdle()
        viewModel.showDeleteDialog(regular)
        viewModel.deleteUser()
        runCurrent()
        assertTrue(viewModel.state.isDeleting)

        viewModel.deleteUser()

        coVerify(exactly = 1) { adminRepository.deleteUser("u-reg") }
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.deleteConfirmation.item)
    }

}

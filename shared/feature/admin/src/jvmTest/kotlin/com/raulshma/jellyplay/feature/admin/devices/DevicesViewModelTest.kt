package com.raulshma.jellyplay.feature.admin.devices

import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.model.DeviceInfo
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Pins the devices admin flow (`DevicesViewModel`):
 *
 *  - load populates the device list and routes failures into the Failed phase;
 *  - refresh failures are silent: back to Loaded(stale), no Failed arm;
 *  - delete requires a selected device (no selection → no repository call)
 *    and closes the dialog + reloads on success;
 *  - rename pre-fills the custom name, persists blank as null (clearing a
 *    server-side name), closes the dialog and reloads.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DevicesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var adminRepository: AdminRepository

    private val phone = DeviceInfo(id = "d-1", name = "Pixel", customName = "My Phone")
    private val tv = DeviceInfo(id = "d-2", name = "Living Room TV")

    @BeforeTest
    fun setUp() {
        adminRepository = mockk(relaxed = true)
    }

    private fun TestScope.loadedViewModel(devices: List<DeviceInfo> = listOf(phone, tv)): DevicesViewModel {
        coEvery { adminRepository.getDevices() } returns Result.success(devices)
        return DevicesViewModel(adminRepository).also { advanceUntilIdle() }
    }

    // ── load / refresh / error ──

    /** The Loaded payload devices, or fails the test if the phase is anything else. */
    private fun DevicesViewModel.loadedDevices(): List<DeviceInfo> =
        (state.loadPhase as DevicesLoadPhase.Loaded).devices

    @Test
    fun `load populates the device list`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()

        assertEquals(listOf("Pixel", "Living Room TV"), viewModel.loadedDevices().map { it.name })
    }

    @Test
    fun `load failure surfaces the error`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException("offline"))

        val viewModel = DevicesViewModel(adminRepository)
        advanceUntilIdle()

        assertEquals(DevicesLoadPhase.Failed("offline"), viewModel.state.loadPhase)
    }

    @Test
    fun `refresh updates the list`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        coEvery { adminRepository.getDevices() } returns
            Result.success(listOf(phone, tv, DeviceInfo(id = "d-3", name = "Tablet")))

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf("Pixel", "Living Room TV", "Tablet"), viewModel.loadedDevices().map { it.name })
    }

    @Test
    fun `refresh failure keeps the stale list silently`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException("offline"))

        viewModel.refresh()
        advanceUntilIdle()

        // The refresh-failure idiom: back to Loaded(stale), no Failed arm.
        assertEquals(DevicesLoadPhase.Loaded(listOf(phone, tv)), viewModel.state.loadPhase)
    }

    @Test
    fun `refresh raises Refreshing over the stale list while in flight`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        val gate = CompletableDeferred<Result<List<DeviceInfo>>>()
        coEvery { adminRepository.getDevices() } coAnswers { gate.await() }

        viewModel.refresh()
        runCurrent()

        assertEquals(DevicesLoadPhase.Refreshing(listOf(phone, tv)), viewModel.state.loadPhase)

        gate.complete(Result.success(listOf(tv)))
        advanceUntilIdle()
        assertEquals(DevicesLoadPhase.Loaded(listOf(tv)), viewModel.state.loadPhase)
    }

    @Test
    fun `refresh failure from a failed load keeps the failure`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException("offline"))
        val viewModel = DevicesViewModel(adminRepository)
        advanceUntilIdle()
        assertEquals(DevicesLoadPhase.Failed("offline"), viewModel.state.loadPhase)

        viewModel.refresh()
        advanceUntilIdle()

        // No Refreshing raise from Failed (the error face never displaced);
        // the failure arm leaves the shown error untouched.
        assertEquals(DevicesLoadPhase.Failed("offline"), viewModel.state.loadPhase)
    }

    @Test
    fun `refresh success from a failed load keeps the error face with the fresh payload as stale`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException("offline"))
        val viewModel = DevicesViewModel(adminRepository)
        advanceUntilIdle()
        assertEquals(DevicesLoadPhase.Failed("offline"), viewModel.state.loadPhase)

        // Preservation (DevicesLoadPhase KDoc): the former refresh success
        // arm wrote the fresh list without clearing the stranded error, and
        // the error rung outranked the content — the error face persisted.
        // Encoded as Failed(oldMessage, stale = fresh).
        coEvery { adminRepository.getDevices() } returns Result.success(listOf(phone))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            DevicesLoadPhase.Failed("offline", staleDevices = listOf(phone)),
            viewModel.state.loadPhase,
        )
    }

    @Test
    fun `refresh failure from a failed load leaves the standing failure entirely unchanged`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException("offline"))
        viewModel.loadDevices()
        advanceUntilIdle()
        assertEquals(
            DevicesLoadPhase.Failed("offline", staleDevices = listOf(phone, tv)),
            viewModel.state.loadPhase,
        )

        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException("still offline"))
        viewModel.refresh()
        advanceUntilIdle()

        // HEAD's refresh failure arm wrote only `isRefreshing = false` —
        // the shown error and its stale payload stand untouched, so the
        // OLD message survives (not "still offline").
        assertEquals(
            DevicesLoadPhase.Failed("offline", staleDevices = listOf(phone, tv)),
            viewModel.state.loadPhase,
        )
    }

    @Test
    fun `null-message load failure settles Loaded over the retained payload`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException(null as String?))

        viewModel.loadDevices()
        advanceUntilIdle()

        // The former `error = null` fell through to the content face (no
        // Failed minted), over the list the load retained.
        assertEquals(DevicesLoadPhase.Loaded(listOf(phone, tv)), viewModel.state.loadPhase)
    }

    @Test
    fun `null-message refresh failure from Failed leaves the standing failure untouched`() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException("offline"))
        val viewModel = DevicesViewModel(adminRepository)
        advanceUntilIdle()
        assertEquals(DevicesLoadPhase.Failed("offline"), viewModel.state.loadPhase)

        coEvery { adminRepository.getDevices() } returns Result.failure(RuntimeException(null as String?))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(DevicesLoadPhase.Failed("offline"), viewModel.state.loadPhase)
    }

    // ── delete flow ──

    @Test
    fun `delete routes to the repository closes the dialog and reloads`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        coEvery { adminRepository.deleteDevice("d-1") } returns Result.success(Unit)

        viewModel.showDeleteDialog(phone)
        assertEquals(phone, viewModel.deleteConfirmation.item)
        assertTrue(viewModel.deleteConfirmation.isPending)

        viewModel.deleteDevice()
        advanceUntilIdle()

        coVerify(exactly = 1) { adminRepository.deleteDevice("d-1") }
        assertFalse(viewModel.deleteConfirmation.isPending)
        assertNull(viewModel.deleteConfirmation.item)
        // deleteDevice ends with a reload.
        coVerify(atLeast = 2) { adminRepository.getDevices() }
    }

    @Test
    fun `delete without a selection is a no-op`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()

        viewModel.deleteDevice()
        advanceUntilIdle()

        coVerify(exactly = 0) { adminRepository.deleteDevice(any()) }
    }

    @Test
    fun `dismissDeleteDialog clears the selection`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        viewModel.showDeleteDialog(phone)

        viewModel.dismissDeleteDialog()

        assertFalse(viewModel.deleteConfirmation.isPending)
        assertNull(viewModel.deleteConfirmation.item)
    }

    @Test
    fun `dismiss during an in-flight delete retains the pending device`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        // Park the delete mid-flight so isDeleting stays raised.
        val gate = CompletableDeferred<Unit>()
        coEvery { adminRepository.deleteDevice("d-1") } coAnswers { gate.await(); Result.success(Unit) }

        viewModel.showDeleteDialog(phone)
        viewModel.deleteDevice()
        runCurrent() // run the launch until it suspends on the gate
        assertTrue(viewModel.state.isDeleting)

        viewModel.dismissDeleteDialog()

        // The machine refuses a dismiss while in flight — the dialog stays open.
        assertEquals(phone, viewModel.deleteConfirmation.item)
        assertTrue(viewModel.deleteConfirmation.isPending)

        gate.complete(Unit)
        advanceUntilIdle()
        // Settle arm: clears on BOTH outcomes.
        assertNull(viewModel.deleteConfirmation.item)
        assertFalse(viewModel.deleteConfirmation.isPending)
    }

    @Test
    fun `a second confirm while a delete is in flight is refused`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        val gate = CompletableDeferred<Unit>()
        coEvery { adminRepository.deleteDevice("d-1") } coAnswers { gate.await(); Result.success(Unit) }

        viewModel.showDeleteDialog(phone)
        viewModel.deleteDevice()
        runCurrent()
        assertTrue(viewModel.state.isDeleting)

        viewModel.deleteDevice()

        coVerify(exactly = 1) { adminRepository.deleteDevice("d-1") }
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.deleteConfirmation.item)
    }

    // ── rename flow ──

    @Test
    fun `rename prefills the custom name and persists edits`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        coEvery { adminRepository.renameDevice(any(), any()) } returns Result.success(Unit)

        viewModel.showEditNameDialog(phone)
        assertTrue(viewModel.state.showEditNameDialog)
        assertEquals("d-1", viewModel.state.editDeviceId)
        assertEquals("My Phone", viewModel.state.editCustomName)

        viewModel.updateEditCustomName("Renamed")
        viewModel.saveDeviceName()
        advanceUntilIdle()

        coVerify(exactly = 1) { adminRepository.renameDevice("d-1", "Renamed") }
        assertFalse(viewModel.state.showEditNameDialog)
        coVerify(atLeast = 2) { adminRepository.getDevices() }
    }

    @Test
    fun `blank custom name persists as null to clear the server-side name`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        coEvery { adminRepository.renameDevice(any(), any()) } returns Result.success(Unit)

        // tv has no custom name → pre-filled blank.
        viewModel.showEditNameDialog(tv)
        assertEquals("", viewModel.state.editCustomName)

        viewModel.saveDeviceName()
        advanceUntilIdle()

        coVerify(exactly = 1) { adminRepository.renameDevice("d-2", null) }
    }

    @Test
    fun `dismissEditNameDialog closes without saving`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedViewModel()
        viewModel.showEditNameDialog(phone)

        viewModel.dismissEditNameDialog()

        assertFalse(viewModel.state.showEditNameDialog)
        coVerify(exactly = 0) { adminRepository.renameDevice(any(), any()) }
    }
}

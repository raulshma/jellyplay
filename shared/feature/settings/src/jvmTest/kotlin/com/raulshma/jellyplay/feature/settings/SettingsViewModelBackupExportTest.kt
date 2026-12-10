package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.datastore.BackupSliceKey
import com.raulshma.jellyplay.core.datastore.PreferencesEditor
import com.raulshma.jellyplay.core.datastore.PreferencesJson
import com.raulshma.jellyplay.core.datastore.SettingsBackup
import com.raulshma.jellyplay.core.datastore.UserPreferencesStore
import com.raulshma.jellyplay.core.datastore.runtime.AppRuntimeState
import com.raulshma.jellyplay.core.datastore.search.SettingsRecentsStore
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.model.SettingsScreenPreferences
import com.raulshma.jellyplay.core.model.UserInfo
import androidx.lifecycle.viewModelScope
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import kotlinx.coroutines.cancel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * Tops up [SettingsViewModel] beyond [SettingsViewModelTest] (which pins the
 * import stage-and-navigate signal): the EXPORT half of the backup/restore
 * pair (v2 envelope written to the [SettingsBackupIo] sink, both failure
 * degradations), the 30-second session auto-refresh loop (virtual-time beat +
 * explicit stop), the single [SettingsViewModel.edit] write command, and the
 * clear/reset delegations.
 *
 * Stores/repositories are mockk'd with real [MutableStateFlow] stubs; the
 * shared MainDispatcherRule fixture installs a StandardTestDispatcher on Main.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelBackupExportTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var settingsBackupIo: SettingsBackupIo
    private lateinit var preferencesStore: UserPreferencesStore
    private lateinit var projections: PreferenceProjections
    private lateinit var authRepository: AuthRepository
    private lateinit var seerrRepository: SeerrRepository
    private lateinit var serverAdminActions: ServerAdminActions
    private lateinit var editor: PreferencesEditor
    private lateinit var recentsStore: SettingsRecentsStore

    private val screenPrefs = MutableStateFlow(SettingsScreenPreferences())
    private val currentServer = MutableStateFlow<ServerInfo?>(null)
    private val currentUser = MutableStateFlow<UserInfo?>(null)
    private val currentServerUsers = MutableStateFlow<List<UserInfo>>(emptyList())
    private val pendingCount = MutableStateFlow(0)
    private val recents = MutableStateFlow<List<String>>(emptyList())

    @BeforeTest
    fun setUp() {
        settingsBackupIo = mockk()
        preferencesStore = mockk(relaxed = true)
        projections = mockk(relaxed = true)
        authRepository = mockk(relaxed = true)
        seerrRepository = mockk(relaxed = true)
        serverAdminActions = mockk<ServerAdminActions>(relaxed = true).apply { every { isSupported } returns true }
        editor = mockk(relaxed = true)
        recentsStore = mockk(relaxed = true)

        every { projections.settingsScreenPreferences } returns screenPrefs
        every { authRepository.currentServer } returns currentServer
        every { authRepository.currentUser } returns currentUser
        every { authRepository.currentServerUsers } returns currentServerUsers
        every { seerrRepository.pendingRequestCount } returns pendingCount
        every { recentsStore.recents } returns recents
    }

    /** Every VM created here; all cancelled in [vmTest]'s finally (see below). */
    private val createdViewModels = mutableListOf<SettingsViewModel>()

    /**
     * runTest wrapper that cancels every created VM in a `finally` INSIDE the
     * coroutine — before runTest's completion drain. The session auto-refresh
     * tests leave a live `while(true)` polling loop behind on a failed
     * assertion; a bare runTest drain then drives that loop's 30-second beat
     * for hundreds of thousands of virtual iterations (a near-permanent hang
     * that also OOMs the worker through mockk's per-invocation bookkeeping).
     */
    private fun vmTest(block: suspend TestScope.() -> Unit): Unit = runTest(mainDispatcherRule.testDispatcher) {
        try {
            block()
        } finally {
            createdViewModels.forEach { it.viewModelScope.cancel() }
            createdViewModels.clear()
        }
    }

    private fun viewModel(): SettingsViewModel {
        val vm = SettingsViewModel(
            settingsBackupIo = settingsBackupIo,
            preferencesStore = preferencesStore,
            projections = projections,
            authRepository = authRepository,
            seerrRepository = seerrRepository,
            serverAdminActions = serverAdminActions,
            editor = editor,
            recentsStore = recentsStore,
        )
        createdViewModels += vm
        return vm
    }

    private suspend fun TestScope.awaitUntil(description: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            advanceUntilIdle()
            if (condition()) break
            assertTrue(
                System.currentTimeMillis() < deadline,
                "$description (timed out waiting for the VM's coroutine)",
            )
            withContext(Dispatchers.IO) { delay(10) }
        }
        advanceUntilIdle()
    }

    private fun adminUser() = UserInfo(
        id = "u1", name = "Admin", serverAddress = "http://x", accessToken = "t", isAdmin = true,
    )

    // ------------------------------------------------------------ export (v2)

    @Test
    fun `exportSettings writes the v2 envelope to the sink and reports success`() = vmTest {
        coEvery { preferencesStore.snapshotForBackup() } returns UserPreferencesStore.SettingsBackupSnapshot(
            slices = mapOf(BackupSliceKey.APPEARANCE to JsonPrimitive("stub-slice")),
            extras = AppRuntimeState(favoriteChannels = setOf("chan-1")),
        )
        var writtenPayload: String? = null
        coEvery { settingsBackupIo.writeExportPayload("backup:out", any()) } answers {
            writtenPayload = arg<String>(1)
            true
        }
        val vm = viewModel()
        advanceUntilIdle()

        vm.exportSettings("backup:out")
        advanceUntilIdle()

        // The outcome is a typed one-shot arm off the buffered channel (the
        // former backupRestoreStatus parked String is retired) — success and
        // failure are distinct variants, not string prefixes.
        assertEquals(SettingsUserMessage.BackupExported, vm.messages.first())

        val decoded = PreferencesJson.import.decodeFromString(
            SettingsBackup.serializer(),
            writtenPayload.orEmpty(),
        )
        assertEquals(SettingsBackup.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(JsonPrimitive("stub-slice"), decoded.slices[BackupSliceKey.APPEARANCE])
        assertEquals(setOf("chan-1"), decoded.extras.favoriteChannels)
        assertEquals("Settings exported successfully", SettingsUserMessage.BackupExported.busText())
    }

    @Test
    fun `exportSettings surfaces a failure when the sink cannot be opened`() = vmTest {
        coEvery { preferencesStore.snapshotForBackup() } returns UserPreferencesStore.SettingsBackupSnapshot(
            slices = emptyMap(),
            extras = AppRuntimeState(),
        )
        coEvery { settingsBackupIo.writeExportPayload("backup:dead", any()) } returns false
        val vm = viewModel()
        advanceUntilIdle()

        vm.exportSettings("backup:dead")
        advanceUntilIdle()

        // The failure arm carries the exception's own message as its reason —
        // the exact payload the former "Export failed: <reason>" string baked
        // in, now type-distinguishable from the success arm.
        assertEquals(
            SettingsUserMessage.BackupExportFailed("Cannot open output stream"),
            vm.messages.first(),
        )
    }

    @Test
    fun `exportSettings surfaces a snapshot failure instead of crashing`() = vmTest {
        coEvery { preferencesStore.snapshotForBackup() } throws RuntimeException("store sealed")
        val vm = viewModel()
        advanceUntilIdle()

        vm.exportSettings("backup:any")
        advanceUntilIdle()

        assertEquals(SettingsUserMessage.BackupExportFailed("store sealed"), vm.messages.first())
    }

    @Test
    fun `exportSettings cancelled mid-snapshot does not report failure`() = vmTest {
        // The snapshot suspends on the gate; cancelling the VM scope there
        // must propagate out of the export — no BackupExportFailed outcome.
        val gate = CompletableDeferred<UserPreferencesStore.SettingsBackupSnapshot>()
        coEvery { preferencesStore.snapshotForBackup() } coAnswers { gate.await() }
        val vm = viewModel()
        advanceUntilIdle()
        vm.exportSettings("backup:any")
        advanceUntilIdle()

        vm.viewModelScope.cancel()
        advanceUntilIdle()
        gate.complete(
            UserPreferencesStore.SettingsBackupSnapshot(slices = emptyMap(), extras = AppRuntimeState()),
        )
        advanceUntilIdle()

        assertNull(
            withTimeoutOrNull(1_000) { vm.messages.first() },
            "a cancelled export must not surface a failure outcome",
        )
    }

    // ------------------------------------------------- session auto-refresh

    @Test
    fun `session auto-refresh polls on the 30-second beat`() = vmTest {
        coEvery { serverAdminActions.getSessions() } returns Result.success(emptyList())
        val vm = viewModel()
        advanceUntilIdle()
        currentUser.value = adminUser()
        advanceUntilIdle()
        coVerify(exactly = 1) { serverAdminActions.getSessions() } // the init load

        // NOTE: no advanceUntilIdle from here on — the polling loop is a
        // self-rescheduling delay, which would spin the idle-advance forever.
        vm.startSessionAutoRefresh()
        advanceTimeBy(30_000)
        runCurrent()
        coVerify(exactly = 2) { serverAdminActions.getSessions() }

        advanceTimeBy(30_000)
        runCurrent()
        coVerify(exactly = 3) { serverAdminActions.getSessions() }
    }

    @Test
    fun `stopSessionAutoRefresh cancels the polling loop`() = vmTest {
        coEvery { serverAdminActions.getSessions() } returns Result.success(emptyList())
        val vm = viewModel()
        advanceUntilIdle()
        currentUser.value = adminUser()
        advanceUntilIdle()

        vm.startSessionAutoRefresh()
        vm.stopSessionAutoRefresh()
        advanceTimeBy(90_000)
        advanceUntilIdle()

        coVerify(exactly = 1) { serverAdminActions.getSessions() } // init load only — no beats
    }

    // ----------------------------------------------------- editor delegations

    @Test
    fun `edit routes store writes through the editor`() = vmTest {
        val vm = viewModel()
        advanceUntilIdle()

        // The screen call sites write through the single edit command
        // (`edit { it.screensaver.setDreamShowTitle(true) }` shape).
        vm.edit { }

        verify(exactly = 1) { editor.edit(any()) }
    }

    @Test
    fun `clearAllPreferences delegates to the editor reset`() = vmTest {
        val vm = viewModel()
        advanceUntilIdle()

        vm.clearAllPreferences()

        verify(exactly = 1) { editor.clearAllPreferences() }
    }

    @Test
    fun `the export outcome is a one-shot — consumed messages never replay to a late collector`() = vmTest {
        coEvery { preferencesStore.snapshotForBackup() } throws RuntimeException("boom")
        val vm = viewModel()
        advanceUntilIdle()
        vm.exportSettings("backup:any")
        advanceUntilIdle()

        // The screen's collector consumes the failure exactly once.
        assertEquals(SettingsUserMessage.BackupExportFailed("boom"), vm.messages.first())

        // A LATE collector (the screen re-entering composition, a restored
        // process) receives NOTHING: the buffered channel never replays — the
        // guarantee the former parked backupRestoreStatus field + its
        // clearBackupRestoreStatus consume dance could not provide.
        val late = mutableListOf<SettingsUserMessage>()
        val lateCollector = launch(start = CoroutineStart.UNDISPATCHED) {
            vm.messages.collect { late += it }
        }
        runCurrent()
        assertTrue(late.isEmpty(), "a consumed one-shot must not replay to a new collector")
        lateCollector.cancel()
    }
}

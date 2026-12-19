package com.raulshma.jellyplay.shell

import android.content.Intent
import com.raulshma.jellyplay.core.data.update.ApkInstallBuilder
import com.raulshma.jellyplay.core.data.update.AppUpdateRepository
import com.raulshma.jellyplay.core.data.update.PendingAppUpdate
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalSlice
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalStore
import com.raulshma.jellyplay.core.model.AppUpdateInfo
import com.raulshma.jellyplay.core.model.UpdateChannel
import com.raulshma.jellyplay.core.model.UpdateDismissPeriod
import com.raulshma.jellyplay.update.UpdateState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pins the update half of the session→update ordering invariant: the
 * launch-time work wired to [SessionCoordinator.start]'s `onSessionRestored`
 * callback lands in [UpdateCoordinator.onSessionRestored], which must restore
 * an already-downloaded APK *without* hitting the network, only fall through
 * to a network check when nothing pending exists, and stay completely quiet
 * when the user turned auto-checks off or dismissed that exact version.
 *
 * The release line is the build's own — [UpdateCoordinator]'s constructor
 * channel (ADR-0026): every check is asked on that one line, and a pending
 * APK is offered only on its own line.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class UpdateCoordinatorTest {

    private val dispatcher = StandardTestDispatcher()

    private val appUpdateRepository = mockk<AppUpdateRepository>(relaxed = true)
    private val experimentalStore = mockk<ExperimentalStore>(relaxed = true)
    private val experimental = MutableStateFlow(ExperimentalSlice())

    private lateinit var coordinator: UpdateCoordinator

    private val pendingInfo = updateInfo(latestVersion = "1.2.3")
    private val pendingApk = File("updates/jellyplay-1.2.3.apk")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { experimentalStore.experimental } returns experimental
        coEvery { appUpdateRepository.getPendingUpdate() } returns null
        coEvery { appUpdateRepository.checkForUpdate() } returns
            Result.success(updateInfo(latestVersion = "1.0.0", isAvailable = false))

        coordinator = coordinatorOn(UpdateChannel.STABLE)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A coordinator on the given build line; the default one is the stable app's. */
    private fun coordinatorOn(channel: UpdateChannel) = UpdateCoordinator(
        appUpdateRepository = appUpdateRepository,
        apkInstallBuilder = ApkInstallBuilder { Intent(Intent.ACTION_VIEW) },
        experimentalStore = experimentalStore,
        channel = channel,
    )

    @Test
    fun `pending APK is restored without hitting the network`() = runTest(dispatcher) {
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(pendingInfo, pendingApk)

        coordinator.onSessionRestored()
        advanceUntilIdle()

        val state = coordinator.updateState.value
        assertTrue(state is UpdateState.Downloaded)
        assertEquals(pendingApk, (state as UpdateState.Downloaded).file)
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate() }
    }

    @Test
    fun `nothing pending falls through to a network check and stays idle when up to date`() = runTest(dispatcher) {
        coordinator.onSessionRestored()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate() }
        assertEquals(UpdateState.Idle, coordinator.updateState.value)
    }

    @Test
    fun `auto-check disabled stays completely quiet`() = runTest(dispatcher) {
        experimental.value = ExperimentalSlice(selfUpdateCheckEnabled = false)

        coordinator.onSessionRestored()
        advanceUntilIdle()

        assertEquals(UpdateState.Idle, coordinator.updateState.value)
        coVerify(exactly = 0) { appUpdateRepository.getPendingUpdate() }
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate() }
    }

    @Test
    fun `recently dismissed pending version falls through to the network check`() = runTest(dispatcher) {
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(pendingInfo, pendingApk)
        experimental.value = ExperimentalSlice(
            dismissedUpdateVersion = "1.2.3",
            dismissedUpdateAtMs = System.currentTimeMillis() - 1_000,
        )

        coordinator.onSessionRestored()
        advanceUntilIdle()

        // The on-disk APK is suppressed for the dismissed version, so the
        // launch-time path must ask the network instead of surfacing it.
        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate() }
        assertEquals(UpdateState.Idle, coordinator.updateState.value)
    }

    @Test
    fun `dismissal older than a shortened window no longer suppresses the pending APK`() = runTest(dispatcher) {
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(pendingInfo, pendingApk)
        // Dismissed 13h ago with a 12h window — outside it (a 24h default
        // window would still suppress), so the pending APK must surface.
        experimental.value = ExperimentalSlice(
            updateDismissPeriod = UpdateDismissPeriod.HOURS_12,
            dismissedUpdateVersion = "1.2.3",
            dismissedUpdateAtMs = System.currentTimeMillis() - 13L * 60 * 60 * 1000,
        )

        coordinator.onSessionRestored()
        advanceUntilIdle()

        val state = coordinator.updateState.value
        assertTrue(state is UpdateState.Downloaded)
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate() }
    }

    @Test
    fun `NEVER dismiss period suppresses the pending APK indefinitely`() = runTest(dispatcher) {
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(pendingInfo, pendingApk)
        // Dismissed long ago; NEVER keeps the version quiet regardless.
        experimental.value = ExperimentalSlice(
            updateDismissPeriod = UpdateDismissPeriod.NEVER,
            dismissedUpdateVersion = "1.2.3",
            dismissedUpdateAtMs = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000,
        )

        coordinator.onSessionRestored()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate() }
        assertEquals(UpdateState.Idle, coordinator.updateState.value)
    }

    @Test
    fun `cancelDownload cancels active download and restores update available state`() = runTest(dispatcher) {
        val info = updateInfo("1.2.3")
        coEvery { appUpdateRepository.downloadUpdate(info, any()) } coAnswers {
            kotlinx.coroutines.awaitCancellation()
        }

        coordinator.startUpdateDownload(info)
        testScheduler.advanceTimeBy(100)

        assertTrue(coordinator.updateState.value is UpdateState.Downloading)

        coordinator.cancelDownload()
        advanceUntilIdle()

        val state = coordinator.updateState.value
        assertTrue(state is UpdateState.UpdateAvailable)
        assertEquals("1.2.3", (state as UpdateState.UpdateAvailable).info.latestVersion)
    }

    @Test
    fun `dismissUpdate cancels active download and transitions to Idle`() = runTest(dispatcher) {
        val info = updateInfo("1.2.3")
        coEvery { appUpdateRepository.downloadUpdate(info, any()) } coAnswers {
            kotlinx.coroutines.awaitCancellation()
        }

        coordinator.startUpdateDownload(info)
        testScheduler.advanceTimeBy(100)

        assertTrue(coordinator.updateState.value is UpdateState.Downloading)

        coordinator.dismissUpdate()
        advanceUntilIdle()

        assertEquals(UpdateState.Idle, coordinator.updateState.value)
    }

    // ── auto-download preference: single-owner projection of the store ─────

    @Test
    fun `selfUpdateDownloadEnabled projects the experimental store, starting at the slice default`() = runTest(dispatcher) {
        // Same first value the former mirror held: false until the store's
        // current value arrives.
        assertEquals(false, coordinator.selfUpdateDownloadEnabled.value)

        // Eager sharing syncs the store's current value once started.
        advanceUntilIdle()
        assertEquals(false, coordinator.selfUpdateDownloadEnabled.value)

        experimental.value = ExperimentalSlice(selfUpdateDownloadEnabled = true)
        advanceUntilIdle()
        assertEquals(true, coordinator.selfUpdateDownloadEnabled.value)
    }

    @Test
    fun `setSelfUpdateDownloadEnabled writes only the store - no optimistic local write`() = runTest(dispatcher) {
        coordinator.selfUpdateDownloadEnabled.value // materialize + warm the projection
        advanceUntilIdle()

        coordinator.setSelfUpdateDownloadEnabled(true)
        advanceUntilIdle()

        coVerify(exactly = 1) { experimentalStore.setSelfUpdateDownloadEnabled(true) }
        // The mock store flow never re-emits on its own, so the projection
        // still holds the store's last value: the toggle round-trips through
        // the store instead of the former second (mirror) writer.
        assertEquals(false, coordinator.selfUpdateDownloadEnabled.value)

        // The store's re-emission — and only that — flips the projection.
        experimental.value = ExperimentalSlice(selfUpdateDownloadEnabled = true)
        advanceUntilIdle()
        assertEquals(true, coordinator.selfUpdateDownloadEnabled.value)
    }

    // ── release channel: the build's line ─────────────────────────────────
    //
    // The channel is a constructor value — the build's release line, handed
    // down from app/build.gradle.kts — so the tests below build a coordinator
    // per line instead of moving a setting. The repository mock is stubbed
    // per channel: `checkForUpdate()` (the STABLE default) in setUp, BETA in
    // the tests that need it — a call with no stub would hand back a relaxed
    // Result, never a real answer.

    @Test
    fun `launch-time check asks the stable build's channel and no other`() = runTest(dispatcher) {
        coordinator.onSessionRestored()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
    }

    @Test
    fun `launch-time check asks the beta build's channel and no other`() = runTest(dispatcher) {
        val betaBuild = coordinatorOn(UpdateChannel.BETA)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1"))

        betaBuild.onSessionRestored()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        val state = betaBuild.updateState.value
        assertTrue(state is UpdateState.UpdateAvailable)
        assertEquals("1.2.3-beta.1", (state as UpdateState.UpdateAvailable).info.latestVersion)
    }

    @Test
    fun `manual check asks the stable build's channel and no other`() = runTest(dispatcher) {
        coordinator.manualCheckForUpdate()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        assertTrue(coordinator.updateState.value is UpdateState.NoUpdate)
    }

    @Test
    fun `manual check asks the beta build's channel and no other`() = runTest(dispatcher) {
        val betaBuild = coordinatorOn(UpdateChannel.BETA)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1"))

        betaBuild.manualCheckForUpdate()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        assertTrue(betaBuild.updateState.value is UpdateState.UpdateAvailable)
    }

    @Test
    fun `a pending beta APK is dropped and discarded on a stable build`() = runTest(dispatcher) {
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(updateInfo(latestVersion = "1.2.3-beta.1"), pendingApk)

        coordinator.onSessionRestored()
        advanceUntilIdle()

        // Never offered; the check falls through to the network, and the
        // file is gone so it cannot resurface on the next check either.
        verify(exactly = 1) { appUpdateRepository.discardPendingUpdate() }
        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        assertEquals(UpdateState.Idle, coordinator.updateState.value)
    }

    @Test
    fun `a pending beta APK is kept on a beta build`() = runTest(dispatcher) {
        val betaBuild = coordinatorOn(UpdateChannel.BETA)
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(updateInfo(latestVersion = "1.2.3-beta.1"), pendingApk)

        betaBuild.onSessionRestored()
        advanceUntilIdle()

        verify(exactly = 0) { appUpdateRepository.discardPendingUpdate() }
        assertTrue(betaBuild.updateState.value is UpdateState.Downloaded)
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
    }

    @Test
    fun `a pending stable APK is dropped and discarded on a beta build`() = runTest(dispatcher) {
        val betaBuild = coordinatorOn(UpdateChannel.BETA)
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(updateInfo(latestVersion = "1.2.3"), pendingApk)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.4-beta.1"))

        betaBuild.onSessionRestored()
        advanceUntilIdle()

        // A stable is not the Beta app's update, so the file is not offered;
        // the check falls through to the beta line, which offers a beta.
        verify(exactly = 1) { appUpdateRepository.discardPendingUpdate() }
        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        assertTrue(betaBuild.updateState.value is UpdateState.UpdateAvailable)
    }

    @Test
    fun `a manual check discards a pending beta APK on a stable build instead of falling back to it`() = runTest(dispatcher) {
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(updateInfo(latestVersion = "1.2.3-beta.1"), pendingApk)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) } returns
            Result.failure(java.io.IOException("offline"))

        coordinator.manualCheckForUpdate()
        advanceUntilIdle()

        // Offline, the pending fallback would have surfaced the on-disk APK;
        // a beta left over from the pre-ADR-0026 opt-in updater must not come
        // back that way on the stable app.
        verify(exactly = 1) { appUpdateRepository.discardPendingUpdate() }
        assertTrue(coordinator.updateState.value is UpdateState.Error)
    }

    @Test
    fun `re-calling start is inert - no second check, an in-flight download keeps going`() = runTest(dispatcher) {
        // start runs again when the ViewModel is rebuilt. The Koin-single
        // coordinator's line cannot have changed under it, so there is
        // nothing for start to re-decide.
        val info = updateInfo("1.2.3")
        coordinator.onSessionRestored()
        advanceUntilIdle()
        coEvery { appUpdateRepository.downloadUpdate(info, any()) } coAnswers {
            kotlinx.coroutines.awaitCancellation()
        }
        coordinator.startUpdateDownload(info)
        testScheduler.advanceTimeBy(100)
        assertTrue(coordinator.updateState.value is UpdateState.Downloading)

        coordinator.start(this)
        advanceUntilIdle()

        assertTrue(coordinator.updateState.value is UpdateState.Downloading)
        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
    }

    private fun updateInfo(latestVersion: String, isAvailable: Boolean = true) = AppUpdateInfo(
        latestVersion = latestVersion,
        htmlUrl = "https://github.com/raulshma/JellyPlay/releases/tag/v$latestVersion",
        releaseNotes = "",
        isUpdateAvailable = isAvailable,
        downloadAssetUrl = "https://github.com/raulshma/JellyPlay/releases/download/v$latestVersion/app.apk",
        downloadAssetName = "app.apk",
        releaseSize = 1L,
    )
}

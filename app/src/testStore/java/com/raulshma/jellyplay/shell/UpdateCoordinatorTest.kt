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
import kotlinx.coroutines.CompletableDeferred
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
 * The beta lane (the store's `self_update_channel`): every check reads the
 * device's release channel, a pending APK is offered only on its own line,
 * and turning "Beta updates" on or off re-runs the launch-time routine. A
 * reactor fires only on a real change — not on the store loading, not on a
 * re-started collector — and an answer lands only on the line it was asked
 * about.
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

        coordinator = UpdateCoordinator(
            appUpdateRepository = appUpdateRepository,
            apkInstallBuilder = ApkInstallBuilder { Intent(Intent.ACTION_VIEW) },
            experimentalStore = experimentalStore,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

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

    // ── release channel: the beta lane ─────────────────────────────────────
    //
    // The repository mock is stubbed per channel: `checkForUpdate()` (the
    // STABLE default) in setUp, BETA in the tests that need it — a call with
    // no stub would hand back a relaxed Result, never a real answer.

    @Test
    fun `launch-time check reads the beta channel when the store holds it`() = runTest(dispatcher) {
        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1"))

        coordinator.onSessionRestored()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        val state = coordinator.updateState.value
        assertTrue(state is UpdateState.UpdateAvailable)
        assertEquals("1.2.3-beta.1", (state as UpdateState.UpdateAvailable).info.latestVersion)
    }

    @Test
    fun `manual check reads the beta channel when the store holds it`() = runTest(dispatcher) {
        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1"))

        coordinator.manualCheckForUpdate()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        assertTrue(coordinator.updateState.value is UpdateState.UpdateAvailable)
    }

    @Test
    fun `a pending beta APK is dropped and discarded on the stable channel`() = runTest(dispatcher) {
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
    fun `a pending beta APK is kept on the beta channel`() = runTest(dispatcher) {
        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(updateInfo(latestVersion = "1.2.3-beta.1"), pendingApk)

        coordinator.onSessionRestored()
        advanceUntilIdle()

        verify(exactly = 0) { appUpdateRepository.discardPendingUpdate() }
        assertTrue(coordinator.updateState.value is UpdateState.Downloaded)
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
    }

    @Test
    fun `a pending stable APK is kept on the beta channel`() = runTest(dispatcher) {
        // The forward path: a beta device is offered the stable as soon as
        // its APK is on disk.
        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        coEvery { appUpdateRepository.getPendingUpdate() } returns PendingAppUpdate(pendingInfo, pendingApk)

        coordinator.onSessionRestored()
        advanceUntilIdle()

        verify(exactly = 0) { appUpdateRepository.discardPendingUpdate() }
        assertTrue(coordinator.updateState.value is UpdateState.Downloaded)
    }

    @Test
    fun `a manual check discards a pending beta APK on the stable channel instead of falling back to it`() = runTest(dispatcher) {
        coEvery { appUpdateRepository.getPendingUpdate() } returns
            PendingAppUpdate(updateInfo(latestVersion = "1.2.3-beta.1"), pendingApk)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) } returns
            Result.failure(java.io.IOException("offline"))

        coordinator.manualCheckForUpdate()
        advanceUntilIdle()

        // Offline, the pending fallback would have surfaced the on-disk APK;
        // a beta must not come back that way once the device left its line.
        verify(exactly = 1) { appUpdateRepository.discardPendingUpdate() }
        assertTrue(coordinator.updateState.value is UpdateState.Error)
    }

    @Test
    fun `turning beta updates on re-runs the launch-time check on the new channel`() = runTest(dispatcher) {
        coordinator.start(this)
        coordinator.onSessionRestored()
        advanceUntilIdle()
        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1"))

        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        val state = coordinator.updateState.value
        assertTrue(state is UpdateState.UpdateAvailable)
        assertEquals("1.2.3-beta.1", (state as UpdateState.UpdateAvailable).info.latestVersion)
    }

    @Test
    fun `leaving the beta channel stops a beta download, clears its sheet, and checks the stable line`() = runTest(dispatcher) {
        val beta = updateInfo(latestVersion = "1.2.3-beta.1")
        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1", isAvailable = false))
        coordinator.start(this)
        coordinator.onSessionRestored()
        advanceUntilIdle()
        coEvery { appUpdateRepository.downloadUpdate(beta, any()) } coAnswers {
            kotlinx.coroutines.awaitCancellation()
        }
        coordinator.startUpdateDownload(beta)
        testScheduler.advanceTimeBy(100)
        assertTrue(coordinator.updateState.value is UpdateState.Downloading)

        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.STABLE)
        advanceUntilIdle()

        // Download cancelled and its sheet dropped (no "available" prompt
        // for a beta either), then the launch-time routine ran once on the
        // stable line — whose stub says up to date.
        assertEquals(UpdateState.Idle, coordinator.updateState.value)
        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
    }

    @Test
    fun `a stable sheet survives turning beta updates on`() = runTest(dispatcher) {
        // A stable is on both release lines: joining the beta channel while a
        // stable update is offered must not take it away, even when the beta
        // line has nothing newer to replace it with.
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) } returns
            Result.success(updateInfo(latestVersion = "1.2.3"))
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1", isAvailable = false))
        coordinator.start(this)
        coordinator.onSessionRestored()
        advanceUntilIdle()
        assertTrue(coordinator.updateState.value is UpdateState.UpdateAvailable)

        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        advanceUntilIdle()

        val state = coordinator.updateState.value
        assertTrue(state is UpdateState.UpdateAvailable)
        assertEquals("1.2.3", (state as UpdateState.UpdateAvailable).info.latestVersion)
    }

    @Test
    fun `a channel emission before session restore is the store loading, not a change`() = runTest(dispatcher) {
        // The slice flow starts at its defaults-shaped seed and then emits
        // the persisted value, so a device that stayed on the beta channel
        // emits BETA once at launch. The launch-time routine reads that
        // channel itself; the reactor must not add a second check for it.
        coordinator.start(this)
        advanceUntilIdle() // the collector is on the seed before the store speaks
        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        advanceUntilIdle()

        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }

        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1", isAvailable = false))
        coordinator.onSessionRestored()
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
    }

    @Test
    fun `re-calling start replaces the channel reactor instead of duplicating it`() = runTest(dispatcher) {
        // start runs again when the ViewModel is rebuilt; one collector.
        coordinator.start(this)
        coordinator.start(this)
        coordinator.onSessionRestored()
        advanceUntilIdle()
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } returns
            Result.success(updateInfo(latestVersion = "1.2.3-beta.1", isAvailable = false))

        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
    }

    @Test
    fun `re-calling start after a restore is not a channel change - an in-flight download keeps going`() = runTest(dispatcher) {
        // ViewModel rebuild: the Koin-single coordinator gets start() again
        // on a line it already decided on. The new collector's opening value
        // is that line, not the user turning "Beta updates".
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

    @Test
    fun `a manual check in flight is asked again on the new release line`() = runTest(dispatcher) {
        // The user asked for a check and then switched lines before the
        // answer came: the spinner must resolve with an answer for the line
        // the device is on now, not hang on a check nobody wants.
        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } coAnswers {
            kotlinx.coroutines.awaitCancellation()
        }
        coordinator.start(this)
        coordinator.manualCheckForUpdate()
        advanceUntilIdle()
        assertEquals(UpdateState.Checking, coordinator.updateState.value)

        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.STABLE)
        advanceUntilIdle()

        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        assertTrue(coordinator.updateState.value is UpdateState.NoUpdate)
    }

    @Test
    fun `a beta answer arriving after the device left the beta channel never lands`() = runTest(dispatcher) {
        // Asked on the beta line; the user turns "Beta updates" off while
        // the answer is in flight; the stable line answers first.
        val betaAnswer = CompletableDeferred<Result<AppUpdateInfo>>()
        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.BETA)
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } coAnswers { betaAnswer.await() }
        coordinator.start(this)
        coordinator.manualCheckForUpdate()
        advanceUntilIdle()
        assertEquals(UpdateState.Checking, coordinator.updateState.value)

        experimental.value = ExperimentalSlice(selfUpdateChannel = UpdateChannel.STABLE)
        advanceUntilIdle()
        assertTrue(coordinator.updateState.value is UpdateState.NoUpdate)

        betaAnswer.complete(Result.success(updateInfo(latestVersion = "1.2.3-beta.1")))
        advanceUntilIdle()

        // A beta is not on the stable line: the late answer offers nothing.
        assertTrue(coordinator.updateState.value is UpdateState.NoUpdate)
    }

    @Test
    fun `a late launch-time beta answer never starts a download on the stable line`() = runTest(dispatcher) {
        // Same race on the silent path, with auto-download on — the way a
        // stale answer would do real work instead of only showing a sheet.
        val beta = updateInfo(latestVersion = "1.2.3-beta.1")
        val betaAnswer = CompletableDeferred<Result<AppUpdateInfo>>()
        experimental.value = ExperimentalSlice(
            selfUpdateChannel = UpdateChannel.BETA,
            selfUpdateDownloadEnabled = true,
        )
        coEvery { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) } coAnswers { betaAnswer.await() }
        coordinator.start(this)
        coordinator.onSessionRestored()
        advanceUntilIdle()

        experimental.value = ExperimentalSlice(
            selfUpdateChannel = UpdateChannel.STABLE,
            selfUpdateDownloadEnabled = true,
        )
        advanceUntilIdle()
        assertEquals(UpdateState.Idle, coordinator.updateState.value)

        betaAnswer.complete(Result.success(beta))
        advanceUntilIdle()

        assertEquals(UpdateState.Idle, coordinator.updateState.value)
        coVerify(exactly = 0) { appUpdateRepository.downloadUpdate(any(), any()) }
    }

    @Test
    fun `a channel change still honors the auto-check toggle`() = runTest(dispatcher) {
        coordinator.start(this)
        coordinator.onSessionRestored()
        advanceUntilIdle()
        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }

        experimental.value = ExperimentalSlice(
            selfUpdateCheckEnabled = false,
            selfUpdateChannel = UpdateChannel.BETA,
        )
        advanceUntilIdle()

        // The change adds nothing on top of the session-restore run: no
        // pending read, no network check, on either line.
        coVerify(exactly = 0) { appUpdateRepository.checkForUpdate(UpdateChannel.BETA) }
        coVerify(exactly = 1) { appUpdateRepository.checkForUpdate(UpdateChannel.STABLE) }
        coVerify(exactly = 1) { appUpdateRepository.getPendingUpdate() }
        assertEquals(UpdateState.Idle, coordinator.updateState.value)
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

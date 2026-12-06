package com.raulshma.jellyplay.update

import com.raulshma.jellyplay.core.model.AppUpdateInfo
import com.raulshma.jellyplay.core.model.UpdateChannel
import com.raulshma.jellyplay.core.model.UpdateDismissPeriod
import com.raulshma.jellyplay.shell.ShellSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM tests for the app-update decision rules split out of `MainViewModel`.
 * No Android, coroutines, or I/O — just the suppression, selection,
 * auto-download, dismiss-version, and main-surface-overlay-gate logic.
 */
class AppUpdateDecisionTest {

    private fun info(
        version: String,
        isUpdateAvailable: Boolean = true,
        downloadAssetUrl: String? = "https://gh/app.apk",
    ) = AppUpdateInfo(
        latestVersion = version,
        htmlUrl = "https://gh",
        releaseNotes = "",
        isUpdateAvailable = isUpdateAvailable,
        downloadAssetUrl = downloadAssetUrl,
        downloadAssetName = "app.apk",
        releaseSize = 1000L,
    )

    // ── isRecentlyDismissed ───────────────────────────────────────────

    @Test
    fun `isRecentlyDismissed true when same version within the default 24h window`() {
        assertTrue(
            AppUpdateDecision.isRecentlyDismissed(
                version = "1.2.3",
                dismissedVersion = "1.2.3",
                dismissedAtMs = 1_000L,
                nowMs = 1_000L + 24L * 60 * 60 * 1000,
            )
        )
    }

    @Test
    fun `isRecentlyDismissed honors a shorter configured window`() {
        val dismissedAtMs = 1_000L
        val twelveHoursMs = 12L * 60 * 60 * 1000

        assertTrue(
            AppUpdateDecision.isRecentlyDismissed(
                version = "1.2.3",
                dismissedVersion = "1.2.3",
                dismissedAtMs = dismissedAtMs,
                nowMs = dismissedAtMs + twelveHoursMs - 1L,
                period = UpdateDismissPeriod.HOURS_12,
            )
        )
        // Outside the 12h window but still inside the default 24h one.
        assertFalse(
            AppUpdateDecision.isRecentlyDismissed(
                version = "1.2.3",
                dismissedVersion = "1.2.3",
                dismissedAtMs = dismissedAtMs,
                nowMs = dismissedAtMs + twelveHoursMs + 1L,
                period = UpdateDismissPeriod.HOURS_12,
            )
        )
    }

    @Test
    fun `isRecentlyDismissed with NEVER suppresses regardless of elapsed time`() {
        assertTrue(
            AppUpdateDecision.isRecentlyDismissed(
                version = "1.2.3",
                dismissedVersion = "1.2.3",
                dismissedAtMs = 1_000L,
                nowMs = 1_000L + 365L * 24 * 60 * 60 * 1000, // a year later
                period = UpdateDismissPeriod.NEVER,
            )
        )
    }

    @Test
    fun `isRecentlyDismissed false when the version differs`() {
        assertFalse(
            AppUpdateDecision.isRecentlyDismissed(
                version = "1.2.4",
                dismissedVersion = "1.2.3",
                dismissedAtMs = 1_000L,
                nowMs = 2_000L,
            )
        )
    }

    @Test
    fun `isRecentlyDismissed false when no version was ever dismissed`() {
        assertFalse(
            AppUpdateDecision.isRecentlyDismissed(
                version = "1.2.3",
                dismissedVersion = null,
                dismissedAtMs = 0L,
                nowMs = 1_000L,
            )
        )
    }

    @Test
    fun `isRecentlyDismissed false after the suppression window elapses`() {
        assertFalse(
            AppUpdateDecision.isRecentlyDismissed(
                version = "1.2.3",
                dismissedVersion = "1.2.3",
                dismissedAtMs = 1_000L,
                nowMs = 1_000L + 24L * 60 * 60 * 1000 + 1L,
            )
        )
    }

    @Test
    fun `isRecentlyDismissed false on negative elapsed (clock skew or future-stamped dismissal)`() {
        assertFalse(
            AppUpdateDecision.isRecentlyDismissed(
                version = "1.2.3",
                dismissedVersion = "1.2.3",
                dismissedAtMs = 5_000L,
                nowMs = 1_000L, // dismissal stamped in the future
            )
        )
    }

    // ── pickUpdateToSurface ─────────────────────────────────────────────────

    @Test
    fun `pickUpdateToSurface returns pending when remote is null`() {
        val pending = info("1.0.0")
        assertEquals(pending, AppUpdateDecision.pickUpdateToSurface(pending = pending, remote = null))
    }

    @Test
    fun `pickUpdateToSurface returns remote when pending is null`() {
        val remote = info("1.0.0")
        assertEquals(remote, AppUpdateDecision.pickUpdateToSurface(pending = null, remote = remote))
    }

    @Test
    fun `pickUpdateToSurface returns null when both are null`() {
        assertNull(AppUpdateDecision.pickUpdateToSurface(pending = null, remote = null))
    }

    @Test
    fun `pickUpdateToSurface prefers the newer remote version`() {
        val pending = info("1.0.0")
        val remote = info("1.1.0")
        assertEquals(remote, AppUpdateDecision.pickUpdateToSurface(pending = pending, remote = remote))
    }

    @Test
    fun `pickUpdateToSurface keeps the pending APK on a version tie so the download is not wasted`() {
        val pending = info("1.1.0")
        val remote = info("1.1.0")
        assertEquals(pending, AppUpdateDecision.pickUpdateToSurface(pending = pending, remote = remote))
    }

    @Test
    fun `pickUpdateToSurface keeps pending when pending is newer`() {
        val pending = info("1.2.0")
        val remote = info("1.1.0")
        assertEquals(pending, AppUpdateDecision.pickUpdateToSurface(pending = pending, remote = remote))
    }

    // ── shouldAutoDownload ────────────────────────────────────────────

    @Test
    fun `shouldAutoDownload true only when enabled and an asset url exists`() {
        assertTrue(AppUpdateDecision.shouldAutoDownload(autoDownloadEnabled = true, info = info("1.0.0")))
    }

    @Test
    fun `shouldAutoDownload false when disabled`() {
        assertFalse(AppUpdateDecision.shouldAutoDownload(autoDownloadEnabled = false, info = info("1.0.0")))
    }

    @Test
    fun `shouldAutoDownload false when no downloadable asset`() {
        assertFalse(
            AppUpdateDecision.shouldAutoDownload(
                autoDownloadEnabled = true,
                info = info("1.0.0", downloadAssetUrl = null),
            )
        )
    }

    // ── dismissedVersion ──────────────────────────────────────────────

    @Test
    fun `dismissedVersion extracts from UpdateAvailable, Downloading, and Downloaded`() {
        assertEquals("1.2.3", AppUpdateDecision.dismissedVersion(UpdateState.UpdateAvailable(info("1.2.3"))))
        assertEquals("1.2.3", AppUpdateDecision.dismissedVersion(UpdateState.Downloading(info("1.2.3"), 0.5f, 500L, 1000L)))
        assertEquals("1.2.3", AppUpdateDecision.dismissedVersion(UpdateState.Downloaded(info("1.2.3"), File("x.apk"))))
    }

    @Test
    fun `dismissedVersion is null for non-dismissible states`() {
        assertNull(AppUpdateDecision.dismissedVersion(UpdateState.Idle))
        assertNull(AppUpdateDecision.dismissedVersion(UpdateState.Checking))
        assertNull(AppUpdateDecision.dismissedVersion(UpdateState.Error("boom")))
        assertNull(AppUpdateDecision.dismissedVersion(UpdateState.NoUpdate(info("1.2.3"))))
    }

    // ── shouldRestorePending ──────────────────────────────────────────

    @Test
    fun `shouldRestorePending offers a stable on either channel`() {
        assertTrue(AppUpdateDecision.shouldRestorePending("1.2.3", UpdateChannel.STABLE))
        assertTrue(AppUpdateDecision.shouldRestorePending("1.2.3", UpdateChannel.BETA))
    }

    @Test
    fun `shouldRestorePending offers a beta on the beta channel only`() {
        assertTrue(AppUpdateDecision.shouldRestorePending("1.2.3-beta.1", UpdateChannel.BETA))
        assertFalse(AppUpdateDecision.shouldRestorePending("1.2.3-beta.1", UpdateChannel.STABLE))
    }

    // ── stateAfterChannelChange ───────────────────────────────────────

    @Test
    fun `stateAfterChannelChange drops a pre-release sheet - offered, downloading, or install-ready`() {
        val beta = info("1.2.3-beta.1")

        assertEquals(
            UpdateState.Idle,
            AppUpdateDecision.stateAfterChannelChange(UpdateState.UpdateAvailable(beta)),
        )
        assertEquals(
            UpdateState.Idle,
            AppUpdateDecision.stateAfterChannelChange(UpdateState.Downloading(beta, 0.5f, 500L, 1000L)),
        )
        assertEquals(
            UpdateState.Idle,
            AppUpdateDecision.stateAfterChannelChange(UpdateState.Downloaded(beta, File("x.apk"))),
        )
    }

    @Test
    fun `stateAfterChannelChange keeps a stable sheet as is - it is on both release lines`() {
        val offered = UpdateState.UpdateAvailable(info("1.2.3"))
        val downloading = UpdateState.Downloading(info("1.2.3"), 0.5f, 500L, 1000L)
        val ready = UpdateState.Downloaded(info("1.2.3"), File("x.apk"))

        assertSame(offered, AppUpdateDecision.stateAfterChannelChange(offered))
        assertSame(downloading, AppUpdateDecision.stateAfterChannelChange(downloading))
        assertSame(ready, AppUpdateDecision.stateAfterChannelChange(ready))
    }

    @Test
    fun `stateAfterChannelChange keeps the states that offer no release`() {
        // "Up to date" (even about a beta), an error, a check in flight, or
        // nothing at all: none of them is a release the device could stop
        // following.
        val noUpdate = UpdateState.NoUpdate(info("1.2.3-beta.1"))
        val error = UpdateState.Error("boom")

        assertSame(UpdateState.Idle, AppUpdateDecision.stateAfterChannelChange(UpdateState.Idle))
        assertSame(UpdateState.Checking, AppUpdateDecision.stateAfterChannelChange(UpdateState.Checking))
        assertSame(noUpdate, AppUpdateDecision.stateAfterChannelChange(noUpdate))
        assertSame(error, AppUpdateDecision.stateAfterChannelChange(error))
    }

    // ── shouldShowOverlay ─────────────────────────────────────────────

    @Test
    fun `shouldShowOverlay false when Idle on both surfaces`() {
        assertFalse(AppUpdateDecision.shouldShowOverlay(UpdateState.Idle, ShellSurface.Main))
        assertFalse(AppUpdateDecision.shouldShowOverlay(UpdateState.Idle, ShellSurface.OnboardingOrAuth))
    }

    @Test
    fun `shouldShowOverlay true on Main for every non-Idle state`() {
        for (state in nonIdleStates()) {
            assertTrue(
                "expected true on Main for $state",
                AppUpdateDecision.shouldShowOverlay(state, ShellSurface.Main),
            )
        }
    }

    @Test
    fun `shouldShowOverlay false on OnboardingOrAuth for every non-Idle state`() {
        // The main-surface-only gate: nothing the update flow can be doing may
        // interrupt the splash, the onboarding wizard, or the signed-out auth
        // host — Checking included (the launch check starts before the session
        // settles).
        for (state in nonIdleStates()) {
            assertFalse(
                "expected false on OnboardingOrAuth for $state",
                AppUpdateDecision.shouldShowOverlay(state, ShellSurface.OnboardingOrAuth),
            )
        }
    }

    @Test
    fun `shouldShowOverlay defers render - gated on OnboardingOrAuth then true once Main is reached with the state still pending`() {
        // The deferred-render pin: an update found mid-onboarding stays in the
        // coordinator's StateFlow untouched (no dismissal, no stamp — the
        // gated sheet is never composed), so the SAME state re-evaluated on
        // Main must show the sheet. The fold is pure, so the surface flip is
        // just a second call with the state unchanged.
        val available = UpdateState.UpdateAvailable(info("1.2.3"))
        assertFalse(AppUpdateDecision.shouldShowOverlay(available, ShellSurface.OnboardingOrAuth))
        assertTrue(AppUpdateDecision.shouldShowOverlay(available, ShellSurface.Main))
    }

    /** Every [UpdateState] variant except Idle — the six states a sheet could render. */
    private fun nonIdleStates(): List<UpdateState> = listOf(
        UpdateState.Checking,
        UpdateState.NoUpdate(info("1.2.3")),
        UpdateState.UpdateAvailable(info("1.2.3")),
        UpdateState.Downloading(info("1.2.3"), 0.5f, 500L, 1000L),
        UpdateState.Downloaded(info("1.2.3"), File("x.apk")),
        UpdateState.Error("boom"),
    )
}

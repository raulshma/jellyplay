package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.model.PlatformKind
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.currentPlatform
import com.raulshma.jellyplay.core.model.platformEngineSupport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the desktop actuals of the settings platform seams — the JVM half of
 * the platform contracts the screens gate on (each KDoc promises specific
 * degradation behavior that until now had no unit coverage):
 *
 *  - [DesktopLogCollector]: log collection is ALWAYS unavailable (null) so the
 *    send-logs share row never reaches the share sheet.
 *  - [DesktopAppMetaProvider]: when the shell-generated
 *    `desktop-build.properties` is absent (settings-module unit tests, IDE
 *    runs) version falls back to "dev", and the build is always release-style
 *    with API-0 SDK placeholders (no Android rows on desktop).
 *  - [DesktopAboutLibrariesJsonSource]: a missing `aboutlibraries.json`
 *    classpath resource degrades to null (the ViewModel's load-error state),
 *    never a throw.
 *  - [supportsDynamicColor]: desktop has no Material You — the dynamic-theming
 *    row stays hidden.
 *  - [DesktopAppLocaleSetter]: applying a locale is a no-op (OS-level on
 *    desktop).
 *  - [DesktopPlatformIntents]: no per-app notification-settings surface, the
 *    share methods are safe no-ops, and a browse through AWT Desktop swallows
 *    any failure (headless CI, malformed URI) instead of crashing the caller.
 */
class DesktopPlatformActualsTest {

    // -------------------------------------------------------- log collector

    @Test
    fun `desktop log collection writes redacted diagnostics bundle`() {
        val logsDir = java.nio.file.Files.createTempDirectory("jellyplay-desktop-log-test").toFile()
        try {
            java.io.File(logsDir, "app.log").writeText("2026-12-25T16:00:00.000Z W/Net: api_key=secret123\n")
            java.io.File(logsDir, "crash-100.log").writeText("Crash Authorization: Bearer tok999\n")
            val staleExport = java.io.File(logsDir, "shared_logs/jellyplay_logs_1.txt").apply {
                parentFile?.mkdirs()
                writeText("stale")
                setLastModified(1_000L)
            }

            val collector = DesktopLogCollector(logsDir)
            val path = collector.collectLogsWithMetadata(
                appVersion = "1.2.3",
                buildType = "Release",
                serverAddress = "https://jelly.example",
                serverVersion = "10.10.2",
                verboseNetworkLogging = true,
            )
            assertTrue(path != null)
            val exported = java.io.File(path).readText()
            assertTrue(exported.contains("JellyPlay 1.2.3 (Release)"))
            assertTrue(exported.contains("Server Version: 10.10.2"))
            assertTrue(exported.contains("Verbose Network Logging: On"))
            assertTrue(exported.contains("crash-100.log"))
            assertTrue(exported.contains("api_key=[redacted]"))
            assertTrue(exported.contains("Authorization: [redacted]"))
            assertFalse(exported.contains("secret123"))
            assertFalse(exported.contains("tok999"))
            assertFalse(staleExport.exists(), "stale exports should be pruned")
        } finally {
            logsDir.deleteRecursively()
        }
    }

    @Test
    fun `bundle writer picks numerically newest same-ms crash and redacts prefixed headers`() {
        val logsDir = java.nio.file.Files.createTempDirectory("jellyplay-bundle-order-test").toFile()
        try {
            java.io.File(logsDir, "crash-1000.log").writeText("older crash")
            java.io.File(logsDir, "crash-1000-1.log").writeText("newer crash")
            val out = LogBundleWriter.writeBundle(
                exportDir = java.io.File(logsDir, "exports"),
                logsDir = logsDir,
                appVersion = "1.2.3",
                buildType = "Release",
                platform = "Test OS",
                serverAddress = "https://jelly.example",
                serverVersion = "10.10.0",
                verboseNetworkLogging = false,
                extraSectionTitle = "Logcat",
                extraLinesProvider = {
                    listOf("12-25 16:00:00.000 I/OkHttp(1): X-Emby-Token: secretHeaderVal")
                },
            )
            val content = out.readText()
            assertTrue(content.contains("crash-1000-1.log"))
            assertFalse(content.contains("secretHeaderVal"))
            assertTrue(content.contains("X-Emby-Token: [redacted]"))
        } finally {
            logsDir.deleteRecursively()
        }
    }

    // ------------------------------------------------------- app meta (jvm)

    @Test
    fun `desktop app meta falls back to dev with release-style placeholders`() {
        val meta = DesktopAppMetaProvider()

        // desktop-build.properties is generated by :apps:desktop's
        // processResources — absent from this module's test classpath, so the
        // documented "dev" fallback applies.
        assertEquals("dev", meta.versionName)
        assertFalse(meta.isDebugBuild, "desktop builds are release-style")
        assertEquals(0, meta.minSdk, "Android SDK rows have no desktop equivalent")
        assertEquals(0, meta.targetSdk)
    }

    // ----------------------------------------------- aboutlibraries source

    @Test
    fun `a missing aboutlibraries classpath resource degrades to null`() {
        val source = DesktopAboutLibrariesJsonSource()

        // The settings module never bundles aboutlibraries.json on the test
        // classpath — the read must return null (→ load-error state), not throw.
        assertNull(source.read())
    }

    // ---------------------------------------------------- dynamic color gate

    @Test
    fun `desktop has no wallpaper-derived dynamic color`() {
        assertFalse(
            settingsCapabilities.supportsDynamicColor,
            "the dynamic-theming row stays hidden on desktop",
        )
    }

    // ------------------------------------------------------ locale setter

    @Test
    fun `desktop locale application is a no-op`() {
        val setter = DesktopAppLocaleSetter()

        setter.setAppLocale("de-DE")
        setter.setAppLocale(null)
    }

    // ------------------------------------------------------ platform intents

    @Test
    fun `desktop has no per-app system notification settings surface`() {
        val intents = DesktopPlatformIntents()

        assertFalse(intents.canOpenSystemNotificationSettings())
        intents.openSystemNotificationSettings() // must be a safe no-op
    }

    @Test
    fun `desktop shares are safe no-ops`() {
        val intents = DesktopPlatformIntents()

        intents.shareLogFile("Logs", "Share logs", "file:///logs.zip")
        intents.shareJson("Preset", "Share preset", "{}")
    }

    @Test
    fun `openUrl swallows a malformed or unopenable target`() {
        val intents = DesktopPlatformIntents()

        // Not a valid URI: AWT Desktop is unavailable (headless) or rejects it —
        // either way the runCatching guard means the caller never sees a throw.
        intents.openUrl("::::not-a-uri")
        assertTrue(true, "reached without an exception")
    }

    // -------------------------------------------- platform / engine support

    @Test
    fun `desktop is the DESKTOP platform with mpv-only engines`() {
        assertEquals(PlatformKind.DESKTOP, currentPlatform)
        assertEquals(listOf(PlayerType.MPV), platformEngineSupport.engines)
        assertEquals(PlayerType.MPV, platformEngineSupport.default)
    }

    // ------------------------------------------------------ capabilities

    @Test
    fun `desktop capabilities hide every row without a desktop backend`() {
        val caps = settingsCapabilities

        assertFalse(caps.supportsDynamicColor)
        assertFalse(caps.supportsNotifications, "no desktop notification backend (NotificationSync no-ops)")
        assertFalse(caps.supportsAppLocaleOverride, "DesktopAppLocaleSetter is a no-op")
        assertFalse(caps.supportsAudioCache, "no desktop audio cache to clear")
        assertFalse(caps.supportsScreenOrientation)
        assertFalse(caps.supportsTouchGestures)
        assertFalse(
            caps.supportsAppLock,
            "the lock gate (AppLockState/PinGateController/AuthChallengeScreen) is Android-only — " +
                "desktop persists PIN state but never challenges, so the PIN rows stay hidden",
        )
        assertFalse(caps.supportsBiometric, "rememberBiometricGate returns null (DesktopBiometricGate)")
        assertFalse(caps.supportsSystemNotificationSettings)
        assertTrue(caps.supportsLogSharing, "desktop now exports rotating app logs and crash reports")
        assertTrue(caps.supportsOpenLogsFolder, "desktop can open the persistent logs folder directly")
        assertFalse(caps.supportsPip, "desktop binds NoOpPipController — the auto-PiP row stays hidden")
    }

    @Test
    fun `desktop is the one platform backing the mpv audio-device rows`() {
        // The inverse of the hides-everything pin above: the audio-device
        // trio is DESKTOP-backed — the desktop composition root binds
        // a real AudioDeviceEnumerator (DesktopAudioDeviceEnumerator over a
        // throwaway idle mpv context), while Android's mpv binding exposes no
        // device-list surface, binds nothing, and the row is structurally
        // absent there. The mirror half of this pin lives where the seam's
        // truth lives: apps/desktop's DesktopPlayerModule binding.
        assertTrue(
            settingsCapabilities.supportsAudioDeviceSelection,
            "desktop mpv backs the audio-device rows",
        )
    }

    @Test
    fun `desktop is the one platform backing the mpv render rows`() {
        // the render rows (shader pack, tone mapping, quality
        // profile, HDR passthrough, tscale) are DESKTOP-backed — the Anime4K
        // extraction surface and the HWND-embed `vo=gpu-next` HDR path have
        // no Android counterpart, so the rows are structurally absent there.
        // Mirror half: apps/desktop's DesktopPlayerModule wiring.
        assertTrue(
            settingsCapabilities.supportsMpvRenderProfiles,
            "desktop mpv backs the render rows",
        )
    }

    @Test
    fun `desktop is the one platform backing per-content-type volume memory`() {
        // the volume-memory toggle is DESKTOP-backed — only there does
        // the app own a volume scalar (mpv's `volume` property; applied at
        // item start by VideoPlayerViewModel's applyVolumeMemory path,
        // captured on user changes through MpvDesktopEngine's
        // onUserVolumeChange hook). Android video volume is deliberately the
        // system STREAM_MUSIC stream and the audio player exposes no volume
        // control, so the row is structurally absent there. Mirror half: the
        // VolumeProfileStore binding in the datastore module and the player
        // feature's DesktopPlayerVideoModule wiring.
        assertTrue(
            settingsCapabilities.supportsVolumeMemory,
            "desktop mpv owns the volume scalar the memory rides on",
        )
    }

    @Test
    fun `desktop is the one platform backing the idle ambient screen`() {
        // the idle "Ready to play" screen is DESKTOP-backed —
        // DesktopIdleMonitor + the DesktopNavScaffold overlay live in the
        // desktop shell only (the window-active premise is AWT-specific and
        // Android already owns idle display through its lock-screen /
        // screensaver story). Mirror half: apps/desktop's DesktopIdleMonitor
        // construction over the ScreensaverStore idle-ambient slice.
        assertTrue(
            settingsCapabilities.supportsIdleAmbientScreen,
            "the desktop shell owns the idle ambient monitor + overlay",
        )
    }

    @Test
    fun `desktop is the one platform backing the Discord presence rows`() {
        // The Discord Rich Presence toggle is DESKTOP-backed — the
        // hand-rolled Discord IPC client + presence service live in
        // apps/desktop (the named-pipe / Unix-socket transport has no
        // Android counterpart). Mirror half: apps/desktop's
        // DiscordPresenceService + its Koin wiring.
        assertTrue(
            settingsCapabilities.supportsDiscordPresence,
            "the desktop shell owns the Discord IPC presence service",
        )
    }

    @Test
    fun `desktop is the one platform backing the shell hook rows`() {
        // The playback-event shell hooks are DESKTOP-backed —
        // DesktopHookRunner executes the configured commands via
        // ProcessBuilder, which has no Android counterpart. Mirror half:
        // apps/desktop's DesktopHookRunner + its Koin wiring.
        assertTrue(
            settingsCapabilities.supportsShellHooks,
            "the desktop shell owns the ProcessBuilder hook runner",
        )
    }

    @Test
    fun `capability flags stay equal to their behavior seams`() {
        // The visibility flag must never outlive the seam's null-ness / query —
        // the pairs are pinned together here so one platform's truth has one
        // review home.
        val intents = DesktopPlatformIntents()
        assertEquals(
            intents.canOpenSystemNotificationSettings(),
            settingsCapabilities.supportsSystemNotificationSettings,
        )
        val logsDir = java.nio.file.Files.createTempDirectory("jellyplay-desktop-log-cap").toFile()
        try {
            val collector = DesktopLogCollector(logsDir)
            assertEquals(
                collector.collectLogs("1.2.3", "Release", "https://jelly.example") != null,
                settingsCapabilities.supportsLogSharing,
            )
        } finally {
            logsDir.deleteRecursively()
        }
        assertEquals(
            desktopBiometricGate != null,
            settingsCapabilities.supportsBiometric,
        )
    }
}

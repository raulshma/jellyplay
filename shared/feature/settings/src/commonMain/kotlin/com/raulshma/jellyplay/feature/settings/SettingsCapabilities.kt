package com.raulshma.jellyplay.feature.settings

/**
 * The one visibility surface for platform-gated settings. Each flag answers
 * "can THIS binary's settings surface offer this row?" — a compile-time
 * platform fact (per the expect/actual seam below), so a hidden row is
 * structurally absent, not rendered-then-disabled.
 *
 * **Ownership rule (the seam split):** capabilities own VISIBILITY; the
 * behavior seams own BEHAVIOR. A flag must exist iff some row's visibility
 * depends on the platform; the [BiometricGate] / [LogCollector] /
 * [PlatformIntents] seams keep doing the actual work.
 * Every flag mirrors a desktop seam's null-ness / query, and those
 * equalities are pinned beside the seam actuals in
 * `DesktopPlatformActualsTest` — one review home for the platform's truth.
 * Android offers the rows its platform APIs can back; `supportsBiometric`
 * is the one with device-level nuance — a device without biometric
 * hardware still nulls the runtime gate, and the screen requires the gate
 * before rendering or counting the row.
 *
 * Deliberately NOT here: TV vs phone (`LocalTvMode` is the runtime form-factor
 * axis and stays in core/ui — platform identity itself is core/model's
 * `currentPlatform`, not a field here), admin gating
 * (server state, not platform), advanced-mode gating (user preference), and
 * per-engine playback capabilities (`EngineCapabilityMatrix` in
 * player-contract) or shipped-engine availability
 * (`platformEngineSupport` in core/model — consumed directly, not duplicated).
 */
internal data class SettingsCapabilities(
    /** Wallpaper-derived (Material You) scheme; Android 12+ only. */
    val supportsDynamicColor: Boolean,
    /** Notification sync/worker backend exists (it is Android-only today). */
    val supportsNotifications: Boolean,
    /** Per-app locale override actually applies (`AppLocaleSetter` no-ops on desktop). */
    val supportsAppLocaleOverride: Boolean,
    /** An audio-cache exists on disk to clear. */
    val supportsAudioCache: Boolean,
    /** A screen orientation can be locked (meaningless on desktop). */
    val supportsScreenOrientation: Boolean,
    /** Touch gestures exist (double-tap seek, gesture indicator). */
    val supportsTouchGestures: Boolean,
    /**
     * The app-lock enforcement stack exists — Android-backed: the lock
     * gate (`AppLockState` / `PinGateController` / `AuthChallengeScreen`)
     * is Android-only, and desktop merely persists PIN state through the
     * shared `SecurityStore` without ever challenging, so its PIN rows
     * would promise enforcement that does not exist. Hides the PIN rows
     * (PIN_LOCK, PIN_FOR_PLAYER_LOCK, AUTO_LOCK_TIMER) on desktop; pinned
     * in `DesktopPlatformActualsTest`.
     */
    val supportsAppLock: Boolean,
    /**
     * Desktop: `rememberBiometricGate() != null` (always false there —
     * pinned in `DesktopPlatformActualsTest`). Android: the platform has
     * biometric APIs; a device without hardware hides the row at runtime
     * via the null gate (the seam owns that), so the flag never
     * over-promises.
     */
    val supportsBiometric: Boolean,
    /** Mirrors `PlatformIntents.canOpenSystemNotificationSettings()`. */
    val supportsSystemNotificationSettings: Boolean,
    /** Mirrors `LogCollector` returning collected logs (null on desktop). */
    val supportsLogSharing: Boolean,
    /**
     * mpv audio-device enumeration exists: the ONLY desktop-backed
     * flag in this surface (every other flag hides Android-backed rows on
     * desktop, this one hides a desktop-backed row on Android). The seam is
     * the real `AudioDeviceEnumerator` binding in the desktop composition
     * root (`DesktopAudioDeviceEnumerator` over a throwaway idle mpv
     * context); Android's mpv binding exposes no device-list surface, no
     * binding exists, and `getOrNull()` resolves null — pinned in
     * `DesktopPlatformActualsTest`.
     */
    val supportsAudioDeviceSelection: Boolean,
    /**
     * The desktop mpv render rows (shader pack, tone mapping,
     * quality profile, HDR passthrough, `tscale`) exist — the twin of
     * [supportsAudioDeviceSelection]: desktop-backed rows hidden on Android,
     * where the Anime4K extraction surface and the HWND-embed `vo=gpu-next`
     * HDR path do not exist. Pinned in `DesktopPlatformActualsTest`.
     */
    val supportsMpvRenderProfiles: Boolean,
    /**
     * Per-content-type volume memory exists — desktop-backed: the
     * app owns mpv's `volume` scalar there (applied at item start, captured
     * on user changes through the `PlaybackVolumePolicy` seam). Android video
     * volume is deliberately the system `STREAM_MUSIC` stream and the audio
     * player exposes no volume control, so the row is structurally absent
     * there. Pinned in `DesktopPlatformActualsTest`.
     */
    val supportsVolumeMemory: Boolean,
    /**
     * The idle "Ready to play" ambient screen exists —
     * desktop-backed: `DesktopIdleMonitor` + the in-scaffold overlay live in
     * the desktop shell only (Android has its own lock-screen/screensaver
     * story, and the window-focus premise is desktop-specific). Hides the
     * idle timeout/toggle rows on Android; pinned in
     * `DesktopPlatformActualsTest`.
     */
    val supportsIdleAmbientScreen: Boolean,
    /**
     * The Discord Rich Presence integration exists (feature 4.2) —
     * desktop-backed: the hand-rolled Discord IPC client + presence service
     * live in the desktop shell only (the named-pipe / Unix-socket transport
     * has no Android counterpart). Hides the presence toggle row on
     * Android; pinned in `DesktopPlatformActualsTest`.
     */
    val supportsDiscordPresence: Boolean,
    /**
     * The playback-event shell hooks exist (feature 4.3) — desktop-backed:
     * `DesktopHookRunner` executes the configured commands via
     * `ProcessBuilder`, which has no Android counterpart. Hides the hook
     * rows on Android; pinned in `DesktopPlatformActualsTest`.
     */
    val supportsShellHooks: Boolean,
    /**
     * System picture-in-picture exists — Android-backed: the dedicated
     * `PlayerActivity` owns auto-enter on Home/recents plus manual PiP entry.
     * Desktop binds `NoOpPipController`
     * (windowing covers it), so the auto-PiP row is structurally absent
     * there. Pinned in `DesktopPlatformActualsTest`.
     */
    val supportsPip: Boolean,
    /**
     * Desktop floating mini-PiP window exists — desktop-backed: `DesktopPipController`
     * hosts an always-on-top frameless aspect-locked mini-window with opt-in focus-loss
     * auto-entry. Hidden on Android where system PiP (`supportsPip`) owns PiP.
     */
    val supportsDesktopMiniPip: Boolean,
    /**
     * The Android beta lane exists — Android-backed: betas are APKs of the
     * store flavors that install over the stable app, delivered by the
     * in-app updater's beta channel. Desktop ships no betas (its
     * pre-releases are the alpha lane, installed outside the app), so a
     * "Beta updates" toggle there would switch nothing. Hides the toggle on
     * desktop; pinned in `DesktopPlatformActualsTest`.
     */
    val supportsBetaUpdates: Boolean,
)

/**
 * The running binary's settings capabilities, with one actual per platform
 * source set: `SettingsCapabilities.android.kt` (full surface; dynamic color
 * is the one runtime read — the OS level) and `SettingsCapabilities.jvm.kt`
 * (visibility flags false wherever the desktop seam no-ops).
 */
internal expect val settingsCapabilities: SettingsCapabilities

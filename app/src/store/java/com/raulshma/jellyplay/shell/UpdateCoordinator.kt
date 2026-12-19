package com.raulshma.jellyplay.shell

import android.content.Intent
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.update.ApkInstallBuilder
import com.raulshma.jellyplay.core.data.update.AppUpdateRepository
import com.raulshma.jellyplay.core.data.update.PendingAppUpdate
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalSlice
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalStore
import com.raulshma.jellyplay.core.model.AppUpdateInfo
import com.raulshma.jellyplay.core.model.UpdateChannel
import com.raulshma.jellyplay.update.AppUpdateDecision
import com.raulshma.jellyplay.update.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Owns the in-app self-update engine behind a small seam: one [updateState]
 * flow the shell renders, plus the check / download / install / dismiss
 * commands the update sheet issues. Dismissal suppression, auto-download
 * policy, and the pending-APK restore on launch are private to this module.
 *
 * The release line it checks is the build's own ([channel]): the stable app
 * follows the stable line, the Beta app the beta line (ADR-0026). Nothing can
 * change it under a running coordinator, so nothing here watches for a change
 * — every check is asked on that one line and every answer lands on it.
 *
 * The store flavor's binding of [AppUpdateCoordinator] — fdroid binds the
 * noop (no GitHub download, no installer intent, no REQUEST_INSTALL_PACKAGES).
 */
class UpdateCoordinator(
    private val appUpdateRepository: AppUpdateRepository,
    private val apkInstallBuilder: ApkInstallBuilder,
    private val experimentalStore: ExperimentalStore,
    private val channel: UpdateChannel,
) : ShellCoordinator(), AppUpdateCoordinator {
    /**
     * In-app self-update state. Observed by the update sheet so a single
     * coordinator instance drives both the launch-time auto-check and any
     * manual check. Stays [UpdateState.Idle] (sheet hidden) until an update is
     * actually found or the user explicitly opens the flow.
     */
    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    override val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private var downloadJob: Job? = null

    /**
     * User's "download updates automatically" preference — a single-owner
     * projection of [ExperimentalStore.experimental]: the store is the only
     * writer, [setSelfUpdateDownloadEnabled] persists through it alone, and
     * this flow derives from the store and nothing else. (Formerly a
     * hand-synced mirror with TWO writers — the launch-time collector and
     * the setter — the exact drift shape MainViewModel's `isGoingOnline`
     * KDoc calls out.) Rides this coordinator's own
     * [ShellCoordinator.commandScope], not the caller's start-scope, because
     * the coordinator is a Koin single that outlives the activity-scoped
     * ViewModel — a caller-scope projection would freeze on ViewModel rebuild.
     * Materialized lazily so constructing the coordinator still never touches
     * the Main dispatcher; `false` initial + eager sharing preserves the
     * former mirror's first-value behavior (`false` until the store's current
     * value arrives, then always the persisted value).
     */
    override val selfUpdateDownloadEnabled: StateFlow<Boolean> by lazy {
        experimentalStore.experimental
            .map { it.selfUpdateDownloadEnabled }
            .stateIn(commandScope, SharingStarted.Eagerly, false)
    }

    /**
     * Shell-start hook (MainViewModel's init starts every coordinator
     * uniformly). Materializes the lazy projection above, which starts its
     * eager sharing and warms it with the store's current value, so the
     * persisted download preference is live before the update sheet first
     * renders. It rides this coordinator's own
     * [ShellCoordinator.commandScope] rather than the caller's start-scope,
     * because the coordinator is a Koin single that outlives the
     * activity-scoped ViewModel — a caller-scope projection would freeze on
     * ViewModel rebuild. [scope] is retained only for that uniform wiring.
     */
    override fun start(scope: CoroutineScope) {
        // Reading `.value` materializes the lazy projection above and starts
        // its eager sharing.
        selfUpdateDownloadEnabled.value
    }

    /**
     * Launch-time hook, called once session restore completes. Best-effort
     * app-update check: first restore any update APK already downloaded but
     * not yet installed (kept on disk across restarts), as long as it belongs
     * to this build's release line; only if there's nothing pending do we hit
     * the network. Gated by the "check for updates automatically" toggle so
     * that off-switch stays the single way to silence update UI on launch —
     * the file itself is still retained for a manual check.
     */
    override fun onSessionRestored() {
        runLaunchUpdateRoutine()
    }

    /**
     * The launch-time routine proper: pending APK if this build's release
     * line offers one, else a network check; nothing at all when auto-checks
     * are off.
     */
    private fun runLaunchUpdateRoutine() {
        commandScope.launch {
            val experimental = experimentalStore.experimental.first()
            if (experimental.selfUpdateCheckEnabled) {
                val pending = pendingUpdate()
                if (pending != null && !isUpdateRecentlyDismissed(pending.info.latestVersion, experimental)) {
                    _updateState.value = UpdateState.Downloaded(pending.info, pending.apkFile)
                } else {
                    checkForAppUpdate(experimental)
                }
            }
        }
    }

    /**
     * Network half of the launch-time auto-check: queries GitHub Releases on
     * the build's release line ([channel]) and stays silent unless an update
     * is actually available — it never surfaces a sheet for an up-to-date
     * result. Callers gate on `selfUpdateCheckEnabled` and pass the
     * already-read [ExperimentalSlice]; when the user's opted into
     * auto-download, an available update begins streaming immediately
     * instead of prompting. Use [manualCheckForUpdate] when the user wants
     * feedback regardless of outcome.
     */
    private fun checkForAppUpdate(experimental: ExperimentalSlice) {
        commandScope.launch {
            val result = appUpdateRepository.checkForUpdate(channel)
            result.onSuccess { info ->
                if (!info.isUpdateAvailable) return@onSuccess // stay Idle.
                // Honor a prior dismissal: if the user dismissed this exact
                // version within the configured suppression window, stay
                // quiet on the launch auto-check.
                if (isUpdateRecentlyDismissed(info.latestVersion, experimental)) return@onSuccess
                surfaceAvailableUpdate(info, experimental, pending = null)
            }
        }
    }

    /**
     * Manual, user-initiated check (from Settings). Always surfaces the
     * result: a sheet for an available update, or a "you're up to date" sheet
     * (with a link to view the current version's release notes) when none is.
     * Bypasses the auto-check preference, but still honors auto-download (an
     * available update begins streaming immediately when enabled).
     */
    override fun manualCheckForUpdate() {
        commandScope.launch {
            _updateState.value = UpdateState.Checking
            val experimental = experimentalStore.experimental.first()
            val pending = pendingUpdate()
            val result = appUpdateRepository.checkForUpdate(channel)
            // Manual checks ignore the dismissal suppression entirely — the
            // user explicitly asked. Always hit the network so a release
            // published *after* the on-disk APK was downloaded can still
            // surface: when both are present, prefer the newer version (ties
            // keep the pending APK so its already-downloaded bytes stay the
            // install path). On network failure fall back to pending.
            val remote = result.getOrNull()
            val surface = AppUpdateDecision.pickUpdateToSurface(pending?.info, remote)
            when {
                // A newer version is available to download.
                surface != null && surface.isUpdateAvailable ->
                    surfaceAvailableUpdate(surface, experimental, pending)
                // Up to date — show the result (with release notes).
                surface != null -> _updateState.value = UpdateState.NoUpdate(surface)
                // Network failed but a pending APK exists — fall back to it.
                pending != null ->
                    _updateState.value = UpdateState.Downloaded(pending.info, pending.apkFile)
                // Network failed, nothing pending.
                else -> _updateState.value =
                    UpdateState.Error(UserErrorMessages.resolve(result, "Update check failed"))
            }
        }
    }

    /**
     * Persists the "download updates automatically" preference (exposed from
     * the update sheet so the toggle takes effect there and in Settings).
     * The store write is the ONLY write — the projection above surfaces the
     * new value when DataStore re-emits, so there is no mirror to keep in
     * step (the former optimistic local write was exactly the second writer
     * the projection removed).
     */
    override fun setSelfUpdateDownloadEnabled(enabled: Boolean) {
        commandScope.launch { experimentalStore.setSelfUpdateDownloadEnabled(enabled) }
    }

    /**
     * Begins streaming the APK for the given update, reporting progress. Wipes
     * any previously-downloaded APK + sidecar first, so this is also the path
     * used by [redownloadUpdate] to overwrite an existing file.
     */
    override fun startUpdateDownload(info: AppUpdateInfo) {
        if (info.downloadAssetUrl == null) return
        downloadJob?.cancel()
        downloadJob = commandScope.launch {
            try {
                _updateState.value = UpdateState.Downloading(info, 0f, 0L, info.releaseSize)
                val result = appUpdateRepository.downloadUpdate(info) { fraction, read, total ->
                    _updateState.value = UpdateState.Downloading(info, fraction, read, total)
                }
                result
                    .onSuccess { file -> _updateState.value = UpdateState.Downloaded(info, file) }
                    .onFailure { _updateState.value = UpdateState.Error(UserErrorMessages.resolve(it, "Download failed")) }
            } finally {
                if (downloadJob == coroutineContext[Job]) {
                    downloadJob = null
                }
            }
        }
    }

    /**
     * Cancels any in-flight download and returns to [UpdateState.UpdateAvailable]
     * so the user stays on the sheet with release notes and action buttons
     * instead of resuming the download in the background.
     */
    override fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        val state = _updateState.value
        if (state is UpdateState.Downloading) {
            _updateState.value = UpdateState.UpdateAvailable(state.info)
        }
    }

    /**
     * Re-downloads the update whose APK is already on disk (and shown as
     * [UpdateState.Downloaded]). Falls back to the current state's info; the
     * repository overwrites the existing file + sidecar via the normal
     * download path.
     */
    override fun redownloadUpdate() {
        val state = _updateState.value
        val info = (state as? UpdateState.Downloaded)?.info
            ?: (state as? UpdateState.UpdateAvailable)?.info
            ?: return
        startUpdateDownload(info)
    }

    /**
     * Builds the system package-installer intent for the APK held by the
     * current [UpdateState.Downloaded] state — the only state whose install
     * button the sheet renders — or null when the state holds no file (the
     * flow moved on between render and click).
     */
    override fun buildInstallIntent(): Intent? =
        (_updateState.value as? UpdateState.Downloaded)?.file
            ?.let { apkInstallBuilder.buildInstallIntent(it) }

    /**
     * Hides the update sheet and cancels any active download. When dismissed
     * from an [UpdateState.UpdateAvailable] prompt, [UpdateState.Downloading]
     * sheet, or an install-ready [UpdateState.Downloaded] sheet, stamps the
     * version + time so the launch-time auto-check / restore stays quiet for
     * the same version for the user's configured dismiss period (Settings →
     * About → "Hide Dismissed Updates For"; default 24h). The downloaded APK
     * (if any) is retained on disk. Manual checks still surface the result
     * regardless of dismissal.
     */
    override fun dismissUpdate() {
        downloadJob?.cancel()
        downloadJob = null
        val dismissedVersion = AppUpdateDecision.dismissedVersion(_updateState.value)
        if (dismissedVersion != null) {
            commandScope.launch {
                experimentalStore.setDismissedUpdate(dismissedVersion)
            }
        }
        _updateState.value = UpdateState.Idle
    }

    /**
     * The downloaded-but-uninstalled APK, offered only when it belongs to
     * this build's release line ([AppUpdateDecision.shouldRestorePending]). A
     * pending file from the other line is discarded on the spot. The one that
     * occurs is a beta found in the stable app: the startup sweep
     * ([AppUpdateRepository.cleanupDownloadedUpdate]) keeps any APK newer
     * than the installed build, so left alone a beta APK — one the
     * pre-ADR-0026 opt-in updater downloaded into the stable app — would
     * resurface on every check. Both readers of the pending file go through
     * here, so the launch-time restore and the manual check cannot drift.
     */
    private suspend fun pendingUpdate(): PendingAppUpdate? {
        val pending = runCatchingRethrowingCancellation { appUpdateRepository.getPendingUpdate() }.getOrNull()
            ?: return null
        if (AppUpdateDecision.shouldRestorePending(pending.info.latestVersion, channel)) return pending
        runCatchingRethrowingCancellation { appUpdateRepository.discardPendingUpdate() }
        return null
    }

    /**
     * Routes an available update to its surfaced state: install-ready when
     * that exact version's APK is already on disk, auto-download (skip the
     * prompt, stream the APK — the sheet surfaces progress/cancel) when
     * enabled, otherwise the [UpdateState.UpdateAvailable] prompt.
     */
    private fun surfaceAvailableUpdate(
        info: AppUpdateInfo,
        experimental: ExperimentalSlice,
        pending: PendingAppUpdate?,
    ) {
        if (pending != null && info.latestVersion == pending.info.latestVersion) {
            _updateState.value = UpdateState.Downloaded(pending.info, pending.apkFile)
        } else if (AppUpdateDecision.shouldAutoDownload(experimental.selfUpdateDownloadEnabled, info)) {
            startUpdateDownload(info)
        } else {
            _updateState.value = UpdateState.UpdateAvailable(info)
        }
    }

    /**
     * True when [version] matches the last dismissed update within its
     * configured suppression window. Centralizes the experimental-slice
     * unpacking and the clock so both launch-time update-check sites apply
     * identical rules.
     */
    private fun isUpdateRecentlyDismissed(version: String, experimental: ExperimentalSlice): Boolean =
        AppUpdateDecision.isRecentlyDismissed(
            version = version,
            dismissedVersion = experimental.dismissedUpdateVersion,
            dismissedAtMs = experimental.dismissedUpdateAtMs,
            nowMs = System.currentTimeMillis(),
            period = experimental.updateDismissPeriod,
        )
}

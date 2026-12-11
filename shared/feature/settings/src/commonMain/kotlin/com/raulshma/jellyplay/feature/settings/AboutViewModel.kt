package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalStore
import com.raulshma.jellyplay.core.model.UpdateChannel
import com.raulshma.jellyplay.core.model.UpdateDismissPeriod
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class AboutViewModel(
    private val appMetaProvider: AppMetaProvider,
    private val logCollector: LogCollector,
    private val serverAdminActions: ServerAdminActions,
    private val authRepository: AuthRepository,
    private val experimentalStore: ExperimentalStore,
) : JellyPlayViewModel() {

    val appVersion: String by lazy {
        appMetaProvider.versionName ?: "1.0"
    }

    val buildType: String by lazy {
        if (appMetaProvider.isDebugBuild) "Debug" else "Release"
    }

    // Min/target SDK info derived at runtime from the platform seam so the About screen
    // never drifts from the actual build configuration in app/build.gradle.kts.
    val minSdkInfo: String get() = "API ${appMetaProvider.minSdk}"
    val targetSdkInfo: String get() = "API ${appMetaProvider.targetSdk}"

    var serverName by composeState<String?>(null)
        private set

    var serverVersion by composeState<String?>(null)
        private set

    var serverAddress by composeState<String?>(null)
        private set

    var isCollectingLogs by composeState(false)
        private set

    var selfUpdateCheckEnabled by composeState(true)
        private set

    var selfUpdateDownloadEnabled by composeState(false)
        private set

    var selfUpdateChannel by composeState(UpdateChannel.DEFAULT)
        private set

    var updateDismissPeriod by composeState(UpdateDismissPeriod.DEFAULT)
        private set

    init {
        loadServerInfo()
        launch {
            experimentalStore.experimental.collect { prefs ->
                selfUpdateCheckEnabled = prefs.selfUpdateCheckEnabled
                selfUpdateDownloadEnabled = prefs.selfUpdateDownloadEnabled
                selfUpdateChannel = prefs.selfUpdateChannel
                updateDismissPeriod = prefs.updateDismissPeriod
            }
        }
    }

    private fun loadServerInfo() {
        launch {
            try {
                val server = authRepository.currentServer.first()
                serverAddress = server?.address
                val systemInfo = if (serverAdminActions.isSupported) serverAdminActions.getSystemInfo().getOrNull() else null
                serverName = systemInfo?.serverName
                serverVersion = systemInfo?.version
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                serverVersion = "Unavailable"
            }
        }
    }

    /** Collects logs and hands the opaque shareable file reference (or null) to [onResult]. */
    fun sendAppLogs(onResult: (String?) -> Unit) {
        launch {
            isCollectingLogs = true
            try {
                val uri = withContext(settingsIoDispatcher) {
                    logCollector.collectLogs(appVersion, buildType, serverAddress)
                }
                onResult(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onResult(null)
            } finally {
                isCollectingLogs = false
            }
        }
    }

    fun updateSelfUpdateCheckPref(enabled: Boolean) {
        launch { experimentalStore.setSelfUpdateCheckEnabled(enabled) }
    }

    fun updateSelfUpdateDownloadPref(enabled: Boolean) {
        launch { experimentalStore.setSelfUpdateDownloadEnabled(enabled) }
    }

    /**
     * Writes the update channel. The screen owns the join confirmation; this
     * is the single writer, and the app shell's update coordinator reacts to
     * the store change (it re-runs its launch-time check on the new line).
     */
    fun updateSelfUpdateChannel(channel: UpdateChannel) {
        launch { experimentalStore.setSelfUpdateChannel(channel) }
    }

    fun updateDismissPeriodPref(period: UpdateDismissPeriod) {
        launch { experimentalStore.setUpdateDismissPeriod(period) }
    }
}

package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalStore
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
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
    private val networkOfflineStore: NetworkOfflineStore? = null,
    private val advancedSettings: AdvancedSettingsGate? = null,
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

    var updateDismissPeriod by composeState(UpdateDismissPeriod.DEFAULT)
        private set

    var verboseNetworkLogging by composeState(false)
        private set

    init {
        loadServerInfo()
        launch {
            experimentalStore.experimental.collect { prefs ->
                selfUpdateCheckEnabled = prefs.selfUpdateCheckEnabled
                selfUpdateDownloadEnabled = prefs.selfUpdateDownloadEnabled
                updateDismissPeriod = prefs.updateDismissPeriod
            }
        }
        networkOfflineStore?.let { store ->
            launch {
                store.networkOffline.collect { prefs ->
                    verboseNetworkLogging = prefs.verboseNetworkLogging
                }
            }
        }
    }

    /** Auto-arms power-user mode and waits for persistence before invoking [onReady]. */
    fun openVerboseNetworkLogging(onReady: () -> Unit) {
        val gate = advancedSettings
        if (gate == null) {
            onReady()
            return
        }
        launch {
            try {
                gate.setShowAdvancedSettings(true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Still navigate so the user reaches Storage settings.
            }
            onReady()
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
                    logCollector.collectLogsWithMetadata(
                        appVersion = appVersion,
                        buildType = buildType,
                        serverAddress = serverAddress,
                        serverVersion = serverVersion,
                        verboseNetworkLogging = verboseNetworkLogging,
                    )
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

    fun updateDismissPeriodPref(period: UpdateDismissPeriod) {
        launch { experimentalStore.setUpdateDismissPeriod(period) }
    }
}

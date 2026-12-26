package com.raulshma.jellyplay.feature.settings

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
import com.raulshma.jellyplay.core.model.log.AppLogRegistry
import com.raulshma.jellyplay.core.ui.logs.LogLineRole
import com.raulshma.jellyplay.core.ui.logs.detectLogLineRole
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Severity filter options for [AppLogsScreen]. */
enum class AppLogFilter {
    ALL,
    WARN_PLUS,
    ERROR,
}

/** Sequential load lifecycle for [AppLogsViewModel] (avoids parallel boolean flags). */
sealed interface AppLogsLoadPhase {
    data object Loading : AppLogsLoadPhase
    data object Ready : AppLogsLoadPhase
}

/**
 * Pure line filter for [AppLogsViewModel]: keeps stack-trace continuation
 * lines (lines where [detectLogLineRole] returns null) grouped with the most
 * recent severity-tagged entry so filtering by `ERROR` preserves stack traces.
 */
internal fun filterAppLogLines(
    lines: List<String>,
    filter: AppLogFilter,
    query: String,
): List<String> {
    val trimmedQuery = query.trim()
    val byLevel = if (filter == AppLogFilter.ALL) {
        lines
    } else {
        buildList(lines.size) {
            var keepContinuation = false
            for (line in lines) {
                val role = detectLogLineRole(line)
                if (role != null) {
                    keepContinuation = when (filter) {
                        AppLogFilter.ALL -> true
                        AppLogFilter.WARN_PLUS -> role == LogLineRole.WARNING || role == LogLineRole.ERROR
                        AppLogFilter.ERROR -> role == LogLineRole.ERROR
                    }
                }
                if (keepContinuation) add(line)
            }
        }
    }
    if (trimmedQuery.isEmpty()) return byLevel
    return byLevel.filter { it.contains(trimmedQuery, ignoreCase = true) }
}

/**
 * ViewModel for the cross-platform read-only local app-log viewer
 * (`Route.AppLogs`), reading a bounded tail from [AppLogRegistry].
 */
class AppLogsViewModel(
    private val logCollector: LogCollector,
    private val appMetaProvider: AppMetaProvider,
    private val authRepository: AuthRepository,
    private val ioDispatcher: CoroutineDispatcher = settingsIoDispatcher,
    private val maxTailLines: Int = DEFAULT_MAX_TAIL_LINES,
    private val serverAdminActions: ServerAdminActions? = null,
    private val networkOfflineStore: NetworkOfflineStore? = null,
) : JellyPlayViewModel() {

    private var refreshJob: Job? = null

    val appVersion: String by lazy {
        appMetaProvider.versionName ?: "1.0"
    }

    var allLines by composeState<List<String>>(emptyList())
        private set

    var filter by composeState(AppLogFilter.ALL)
        private set

    var query by composeState("")
        private set

    var loadPhase by composeState<AppLogsLoadPhase>(AppLogsLoadPhase.Ready)
        private set

    var isExporting by composeState(false)
        private set

    var exportFailed by composeState(false)
        private set

    /** Monotonic counter bumped after each completed tail load so auto-scroll fires even at cap. */
    var refreshToken by composeState(0)
        private set

    val logDirectoryPath: String?
        get() = AppLogRegistry.logDirectoryPath()

    val filteredLines: List<String> by derivedStateOf {
        filterAppLogLines(allLines, filter, query)
    }

    init {
        refresh()
    }

    fun refresh() {
        refreshJob?.cancel()
        val job = launch {
            loadPhase = AppLogsLoadPhase.Loading
            try {
                allLines = withContext(ioDispatcher) {
                    AppLogRegistry.readTail(maxTailLines)
                }
                refreshToken++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                allLines = emptyList()
            } finally {
                if (refreshJob == coroutineContext[Job]) {
                    loadPhase = AppLogsLoadPhase.Ready
                }
            }
        }
        refreshJob = job
    }

    fun updateFilter(newFilter: AppLogFilter) {
        filter = newFilter
    }

    fun updateQuery(newQuery: String) {
        query = newQuery
    }

    fun dismissExportError() {
        exportFailed = false
    }

    fun clearLogs() {
        launch {
            try {
                withContext(ioDispatcher) {
                    AppLogRegistry.clear()
                }
                allLines = emptyList()
                refreshToken++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best-effort clear.
            }
        }
    }

    fun exportLogs(onResult: (String?) -> Unit) {
        if (isExporting) return
        exportFailed = false
        launch {
            isExporting = true
            try {
                val buildType = if (appMetaProvider.isDebugBuild) "Debug" else "Release"
                val serverAddress = authRepository.currentServer.first()?.address
                val serverVersion = try {
                    if (serverAdminActions?.isSupported == true) {
                        serverAdminActions.getSystemInfo().getOrNull()?.version
                    } else {
                        null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                val verboseNetworkLogging = try {
                    networkOfflineStore?.networkOffline?.first()?.verboseNetworkLogging
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                val ref = withContext(ioDispatcher) {
                    logCollector.collectLogsWithMetadata(
                        appVersion = appVersion,
                        buildType = buildType,
                        serverAddress = serverAddress,
                        serverVersion = serverVersion,
                        verboseNetworkLogging = verboseNetworkLogging,
                    )
                }
                if (ref == null) {
                    exportFailed = true
                }
                onResult(ref)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                exportFailed = true
                onResult(null)
            } finally {
                isExporting = false
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_TAIL_LINES: Int = 1_000
    }
}
